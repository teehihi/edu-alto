import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import type { ReactNode } from "react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { LearningLessonPage } from "./learning-lesson-page";
import * as learningClient from "@/lib/learning-client";

const getAccessToken = vi.fn().mockResolvedValue("student-token");
const mockRouter = vi.hoisted(() => ({ replace: vi.fn(), push: vi.fn() }));

vi.mock("next/navigation", () => ({
  useRouter: () => mockRouter,
  useSearchParams: () => new URLSearchParams("courseId=course-1"),
}));

vi.mock("@/components/layout/app-header", () => ({ AppHeader: () => <div /> }));
vi.mock("@/features/learning/learning-workspace-shell", () => ({
  LearningWorkspaceShell: ({ children }: { children: ReactNode }) => <div>{children}</div>,
}));
vi.mock("@/lib/auth-session", () => ({
  useAuthSession: () => ({
    user: { id: "student-1" },
    isLoading: false,
    getAccessToken,
  }),
}));
vi.mock("@/features/learning/learning-quiz-content", () => ({
  LearningQuizContent: () => <div>Quiz</div>,
}));

describe("LearningLessonPage video playback", () => {
  beforeEach(() => {
    vi.restoreAllMocks();
    window.localStorage.clear();
    vi.spyOn(learningClient, "fetchVideoCheckpoints").mockResolvedValue([]);
    vi.spyOn(HTMLMediaElement.prototype, "pause").mockImplementation(() => undefined);
    vi.spyOn(HTMLMediaElement.prototype, "play").mockResolvedValue(undefined);
    getAccessToken.mockResolvedValue("student-token");
    vi.spyOn(learningClient, "fetchLearningLesson").mockResolvedValue({
      id: "lesson-video-1",
      courseId: "course-1",
      sectionId: "section-1",
      title: "Giới thiệu bài học video",
      lessonType: "VIDEO",
      content: "Nội dung bổ sung cho video.",
      description: null,
      objectives: [],
      attachments: [],
    });
    vi.spyOn(learningClient, "fetchSavedLessons").mockResolvedValue({
      data: [],
      meta: { page: 0, size: 20, totalElements: 0, totalPages: 0 },
    });
    vi.spyOn(learningClient, "fetchLessonVideoAccess").mockResolvedValue({
      lessonId: "lesson-video-1",
      videoUrl: "https://media.example/video-1?signature=one",
      expiresAt: new Date(Date.now() + 10 * 60_000).toISOString(),
    });
    vi.spyOn(learningClient, "recordLearningActivity").mockResolvedValue(undefined);
  });

  it("loads the authenticated signed playback URL into a responsive video player", async () => {
    render(<LearningLessonPage lessonId="lesson-video-1" />);

    const player = await screen.findByLabelText("Video bài học: Giới thiệu bài học video");
    expect(player).toHaveAttribute("src", "https://media.example/video-1?signature=one");
    expect(learningClient.fetchLessonVideoAccess).toHaveBeenCalledWith(
      "student-token",
      "lesson-video-1",
    );
  });

  it("offers a retry if the signed link cannot be renewed and recovers with a fresh URL", async () => {
    const user = userEvent.setup();
    vi.mocked(learningClient.fetchLessonVideoAccess)
      .mockReset()
      .mockRejectedValueOnce(new Error("Kết nối bị gián đoạn"))
      .mockResolvedValue({
        lessonId: "lesson-video-1",
        videoUrl: "https://media.example/video-1?signature=fresh",
        expiresAt: new Date(Date.now() + 10 * 60_000).toISOString(),
      });
    render(<LearningLessonPage lessonId="lesson-video-1" />);

    expect(await screen.findByRole("alert")).toHaveTextContent("Kết nối bị gián đoạn");
    const retryButtonName = /^(Tải lại video|Làm mới liên kết)$/;
    await waitFor(() =>
      expect(screen.getByRole("button", { name: retryButtonName })).toBeEnabled(),
    );
    await user.click(screen.getByRole("button", { name: retryButtonName }));

    await waitFor(() => {
      expect(screen.getByLabelText("Video bài học: Giới thiệu bài học video")).toHaveAttribute(
        "src",
        "https://media.example/video-1?signature=fresh",
      );
    });
  });

  it("accumulates video watch time and flushes telemetry on pause and unmount without spurious flushes", async () => {
    const { unmount } = render(<LearningLessonPage lessonId="lesson-video-1" />);

    const player = (await screen.findByLabelText(
      "Video bài học: Giới thiệu bài học video",
    )) as HTMLVideoElement;

    // LESSON_VIEWED was already emitted when the lesson loaded
    await waitFor(() => {
      expect(learningClient.recordLearningActivity).toHaveBeenCalledWith(
        "student-token",
        expect.objectContaining({
          courseId: "course-1",
          sectionId: "section-1",
          lessonId: "lesson-video-1",
          activityType: "LESSON_VIEWED",
          metadata: JSON.stringify({ lesson_type: "VIDEO" }),
        }),
      );
    });

    // Simulate playback deltas (total 8 seconds across 3 ticks)
    player.currentTime = 0;
    fireEvent.play(player);
    player.currentTime = 4;
    fireEvent.timeUpdate(player);
    player.currentTime = 8;
    fireEvent.timeUpdate(player);

    // Pause flushes 8s of watch time
    fireEvent.pause(player);
    await waitFor(() => {
      expect(learningClient.recordLearningActivity).toHaveBeenCalledTimes(2);
    });
    expect(learningClient.recordLearningActivity).toHaveBeenCalledWith(
      "student-token",
      expect.objectContaining({
        courseId: "course-1",
        sectionId: "section-1",
        lessonId: "lesson-video-1",
        activityType: "VIDEO_WATCHED",
        metadata: JSON.stringify({ duration_seconds: 8, position_seconds: 8 }),
      }),
      undefined,
    );

    // Accumulate another 6s and unmount -> flushes with keepalive: true
    fireEvent.play(player);
    player.currentTime = 11;
    fireEvent.timeUpdate(player);
    player.currentTime = 14;
    fireEvent.timeUpdate(player);
    unmount();

    await waitFor(() => {
      expect(learningClient.recordLearningActivity).toHaveBeenCalledTimes(3);
    });
    expect(learningClient.recordLearningActivity).toHaveBeenLastCalledWith(
      "student-token",
      expect.objectContaining({
        activityType: "VIDEO_WATCHED",
        metadata: JSON.stringify({ duration_seconds: 6, position_seconds: 14 }),
      }),
      { keepalive: true },
    );
  });

  it("tracks TEXT reading time and attachment download telemetry", async () => {
    const user = userEvent.setup();
    let nowMs = 1_000_000;
    vi.spyOn(Date, "now").mockImplementation(() => nowMs);
    vi.spyOn(learningClient, "fetchLearningLesson").mockResolvedValue({
      id: "lesson-text-1",
      courseId: "course-1",
      sectionId: "section-1",
      title: "Bài đọc kiến trúc",
      lessonType: "TEXT",
      content: "Nội dung chi tiết bài đọc.",
      description: null,
      objectives: [],
      attachments: [
        {
          id: "att-1",
          fileName: "slide-bai-1.pdf",
          contentType: "application/pdf",
          contentLength: 1024,
          visibleToStudents: true,
        },
      ],
    });
    vi.spyOn(learningClient, "fetchLessonResourceDownload").mockResolvedValue({
      attachmentId: "att-1",
      downloadUrl: "https://media.example/slide-bai-1.pdf",
      expiresAt: new Date(Date.now() + 600_000).toISOString(),
    });
    vi.spyOn(learningClient, "triggerResourceDownload").mockImplementation(() => undefined);

    const { unmount } = render(<LearningLessonPage lessonId="lesson-text-1" />);

    const downloadBtn = await screen.findByRole("button", { name: "Tải xuống" });
    await waitFor(() => {
      expect(learningClient.recordLearningActivity).toHaveBeenCalledWith(
        "student-token",
        expect.objectContaining({
          lessonId: "lesson-text-1",
          activityType: "LESSON_VIEWED",
          metadata: JSON.stringify({ lesson_type: "TEXT" }),
        }),
      );
    });

    await user.click(downloadBtn);
    await waitFor(() => {
      expect(learningClient.recordLearningActivity).toHaveBeenCalledWith(
        "student-token",
        expect.objectContaining({
          lessonId: "lesson-text-1",
          activityType: "RESOURCE_DOWNLOADED",
          metadata: JSON.stringify({
            attachment_id: "att-1",
            file_name: "slide-bai-1.pdf",
          }),
        }),
      );
    });

    // Advance 12 seconds of active visible reading and unmount
    nowMs += 12_000;
    unmount();

    await waitFor(() => {
      expect(learningClient.recordLearningActivity).toHaveBeenLastCalledWith(
        "student-token",
        expect.objectContaining({
          lessonId: "lesson-text-1",
          activityType: "LESSON_VIEWED",
          metadata: JSON.stringify({
            lesson_type: "TEXT",
            reading_time_seconds: 12,
          }),
        }),
        { keepalive: true },
      );
    });
  });

  it("keeps legacy saved lessons out of the learning page", async () => {
    vi.spyOn(learningClient, "fetchSavedLessons").mockRejectedValue(new Error("500"));

    render(<LearningLessonPage lessonId="lesson-video-1" />);

    expect(
      await screen.findByRole("heading", { level: 1, name: "Giới thiệu bài học video" }),
    ).toBeInTheDocument();
    expect(learningClient.fetchSavedLessons).not.toHaveBeenCalled();
    expect(screen.queryByText("Lưu bài học")).not.toBeInTheDocument();
  });

  it("saves a personal timestamp note without changing lesson completion", async () => {
    const user = userEvent.setup();
    const createNote = vi.spyOn(learningClient, "createLearningNote").mockResolvedValue({
      id: "note-1",
      title: "Ôn lại",
      content: "Điểm quan trọng",
      lessonId: "lesson-video-1",
      videoSecond: 3,
      createdAt: "2026-12-20T00:00:00Z",
      updatedAt: "2026-12-20T00:00:00Z",
    });

    render(<LearningLessonPage lessonId="lesson-video-1" />);
    const player = (await screen.findByLabelText(
      "Video bài học: Giới thiệu bài học video",
    )) as HTMLVideoElement;
    fireEvent.play(player);
    player.currentTime = 3;
    fireEvent.timeUpdate(player);
    await user.click(screen.getByRole("button", { name: "Thêm ghi chú" }));
    player.currentTime = 4;
    await user.type(screen.getByLabelText("Tiêu đề"), "Ôn lại");
    await user.type(screen.getByLabelText("Nội dung"), "Điểm quan trọng");
    await user.click(screen.getByRole("button", { name: "Lưu ghi chú" }));

    await waitFor(() => {
      expect(createNote).toHaveBeenCalledWith("student-token", {
        title: "Ôn lại",
        content: "Điểm quan trọng",
        lessonId: "lesson-video-1",
        videoSecond: 3,
      });
    });
    expect(screen.getByText(/Đã lưu ghi chú tại 0:03/i)).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Đánh dấu hoàn thành" })).toBeInTheDocument();
  });
  it("pauses on a hidden document and rejects forward seeks without suppressing rewind", async () => {
    render(<LearningLessonPage lessonId="lesson-video-1" />);
    const player = (await screen.findByLabelText(/Video bài học/)) as HTMLVideoElement;
    fireEvent.loadedMetadata(player);
    fireEvent.play(player);
    player.currentTime = 3;
    fireEvent.timeUpdate(player);
    player.currentTime = 50;
    fireEvent.seeking(player);
    expect(player.currentTime).toBe(3);
    expect(screen.getByText(/Bạn có thể tua lại đến 0:03/)).toBeVisible();
    player.currentTime = 1;
    fireEvent.seeking(player);
    expect(player.currentTime).toBe(1);
    const visibility = vi.spyOn(document, "visibilityState", "get").mockReturnValue("hidden");
    fireEvent(document, new Event("visibilitychange"));
    expect(player.pause).toHaveBeenCalled();
    visibility.mockReturnValue("visible");
    fireEvent(document, new Event("visibilitychange"));
    expect(player.play).not.toHaveBeenCalled();
    visibility.mockRestore();
  });

  it("checks the answer on the server, keeps an incorrect prompt open, then resumes", async () => {
    const question = {
      id: "cp",
      atSecond: 2,
      prompt: "Hãy chọn số chẵn",
      options: ["3", "4"],
      answered: false,
      answeredCorrect: false,
    };
    vi.mocked(learningClient.fetchVideoCheckpoints).mockResolvedValue([question]);
    const submit = vi
      .spyOn(learningClient, "answerVideoCheckpoint")
      .mockResolvedValueOnce({ ...question, answered: true })
      .mockResolvedValueOnce({ ...question, answered: true, answeredCorrect: true });
    render(<LearningLessonPage lessonId="lesson-video-1" />);
    const player = (await screen.findByLabelText(/Video bài học/)) as HTMLVideoElement;
    await screen.findByText(/Câu hỏi tiếp theo/);
    fireEvent.play(player);
    player.currentTime = 2.1;
    fireEvent.timeUpdate(player);
    expect(player.pause).toHaveBeenCalled();
    expect(player.currentTime).toBe(2);
    await userEvent.click(screen.getByRole("radio", { name: "3" }));
    await userEvent.click(screen.getByRole("button", { name: "Trả lời và tiếp tục" }));
    expect(await screen.findByText(/Chưa đúng/)).toBeVisible();
    expect(player.play).not.toHaveBeenCalled();
    await userEvent.click(screen.getByRole("radio", { name: "4" }));
    await userEvent.click(screen.getByRole("button", { name: "Trả lời và tiếp tục" }));
    expect(submit).toHaveBeenLastCalledWith(
      "student-token",
      "lesson-video-1",
      "cp",
      1,
      expect.any(AbortSignal),
    );
    expect(player.play).toHaveBeenCalledTimes(1);
    expect(screen.queryByRole("radio")).not.toBeInTheDocument();
  });

  it("plays while checkpoints load, catches up and stays paused after an answer in a hidden tab", async () => {
    const question = {
      id: "cp-late",
      atSecond: 2,
      prompt: "Chọn số chẵn",
      options: ["3", "4"],
      answered: false,
      answeredCorrect: false,
    };
    let resolveQuestions!: (rows: (typeof question)[]) => void;
    vi.mocked(learningClient.fetchVideoCheckpoints).mockReturnValueOnce(
      new Promise((resolve) => {
        resolveQuestions = resolve;
      }),
    );
    vi.spyOn(learningClient, "answerVideoCheckpoint").mockResolvedValue({
      ...question,
      answered: true,
      answeredCorrect: true,
    });
    render(<LearningLessonPage lessonId="lesson-video-1" />);
    const video = (await screen.findByLabelText(/Video bài học/)) as HTMLVideoElement;
    fireEvent.loadedMetadata(video);
    fireEvent.play(video);
    video.currentTime = 3;
    fireEvent.timeUpdate(video);
    expect(video.pause).not.toHaveBeenCalled();
    resolveQuestions([question]);
    const option = await screen.findByRole("radio", { name: "4" });
    expect(video.currentTime).toBe(2);
    expect(video.pause).toHaveBeenCalled();
    await userEvent.click(option);
    const hidden = vi.spyOn(document, "hidden", "get").mockReturnValue(true);
    try {
      await userEvent.click(screen.getByRole("button", { name: "Trả lời và tiếp tục" }));
      expect(await screen.findByText(/Câu trả lời đã được lưu/)).toBeVisible();
      expect(video.play).not.toHaveBeenCalled();
    } finally {
      hidden.mockRestore();
    }
  });

  it("keeps the video usable during a checkpoint outage and lets the learner retry", async () => {
    vi.mocked(learningClient.fetchVideoCheckpoints).mockRejectedValueOnce(new Error("offline"));
    render(<LearningLessonPage lessonId="lesson-video-1" />);
    expect(await screen.findByLabelText(/Video bài học/)).toBeVisible();
    await userEvent.click(await screen.findByRole("button", { name: "Tải lại câu hỏi" }));
    await waitFor(() => expect(learningClient.fetchVideoCheckpoints).toHaveBeenCalledTimes(2));
    expect(screen.queryByText(/Chưa kết nối được với phần câu hỏi/)).not.toBeInTheDocument();
  });
});
