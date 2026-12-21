import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { LearningQuizContent } from "./learning-quiz-content";

const { fetchQuizMock, startQuizMock, submitQuizMock } = vi.hoisted(() => ({
  fetchQuizMock: vi.fn(),
  startQuizMock: vi.fn(),
  submitQuizMock: vi.fn(),
}));

vi.mock("@/lib/learning-client", () => ({
  fetchLearningQuiz: fetchQuizMock,
  startLearningQuiz: startQuizMock,
  submitLearningQuiz: submitQuizMock,
}));

const quiz = {
  id: "quiz-1",
  lessonId: "lesson-1",
  lessonTitle: "Kiểm tra cơ bản",
  passingScore: 70,
  questionCount: 1,
  questionsPerAttempt: 0,
  durationMinutes: 0,
  questions: [],
};

const session = {
  id: "session-1",
  quizId: "quiz-1",
  startedAt: "2026-10-12T10:00:00Z",
  expiresAt: null,
  passingScore: 70,
  questions: [
    {
      id: "question-1",
      prompt: "Thành phần nào tạo giao diện?",
      position: 1,
      options: [
        { id: "option-a", label: "React", position: 1 },
        { id: "option-b", label: "PostgreSQL", position: 2 },
      ],
    },
  ],
};

describe("LearningQuizContent", () => {
  const getAccessToken = vi.fn().mockResolvedValue("access-token");

  afterEach(() => {
    Reflect.deleteProperty(HTMLDialogElement.prototype, "showModal");
    Reflect.deleteProperty(HTMLDialogElement.prototype, "close");
  });

  beforeEach(() => {
    // jsdom does not yet implement native modal dialogs.
    HTMLDialogElement.prototype.showModal = function () {
      this.open = true;
    };
    HTMLDialogElement.prototype.close = function () {
      this.open = false;
    };

    vi.unstubAllGlobals();
    vi.clearAllMocks();
    submitQuizMock.mockReset();
    window.localStorage.clear();
    vi.stubGlobal("matchMedia", vi.fn().mockReturnValue({ matches: false }));
    vi.stubGlobal("scrollTo", vi.fn());
    getAccessToken.mockResolvedValue("access-token");
    fetchQuizMock.mockResolvedValue(quiz);
    startQuizMock.mockResolvedValue(session);
  });

  it("opens only the rules, cancels without a session and starts only on confirmation", async () => {
    const user = userEvent.setup();
    fetchQuizMock.mockResolvedValueOnce({
      ...quiz,
      durationMinutes: 15,
      questionCount: 8,
      questionsPerAttempt: 5,
    });
    render(<LearningQuizContent lessonId="lesson-1" getAccessToken={getAccessToken} />);
    const open = await screen.findByRole("button", { name: "Bắt đầu làm bài" });
    await user.click(open);
    const dialog = screen.getByRole("dialog", { name: "Thể lệ bài kiểm tra" });
    expect(dialog).toHaveTextContent(quiz.lessonTitle);
    expect(within(dialog).getByText("5")).toBeVisible();
    expect(dialog).toHaveTextContent("15 phút");
    expect(dialog).toHaveTextContent("70%");
    expect(dialog).toHaveTextContent("Tab bị ẩn");
    expect(dialog).toHaveTextContent("Cửa sổ mất tiêu điểm");
    expect(dialog).toHaveTextContent("không tự trừ điểm");
    fireEvent.blur(window);
    await user.click(within(dialog).getByRole("button", { name: "Hủy" }));
    expect(screen.queryByRole("dialog")).toBeNull();
    expect(screen.queryByRole("group")).toBeNull();
    expect(startQuizMock).not.toHaveBeenCalled();
    expect(submitQuizMock).not.toHaveBeenCalled();
    expect(window.localStorage.length).toBe(0);
    await user.click(open);
    await user.click(within(dialog).getByRole("button", { name: "Bắt đầu" }));
    expect(await screen.findByRole("radio", { name: "React" })).toBeVisible();
    expect(startQuizMock).toHaveBeenCalledOnce();
    expect(startQuizMock).toHaveBeenCalledWith("access-token", "lesson-1");
    expect(
      JSON.parse(window.localStorage.getItem("edualto:quiz-draft:current-session:lesson-1")!)
        .activityEvents,
    ).toEqual([]);
  });

  it("resumes the same saved answers and server deadline after confirmation", async () => {
    const user = userEvent.setup();
    const key = "edualto:quiz-draft:current-session:lesson-1";
    window.localStorage.setItem(
      key,
      JSON.stringify({
        quizId: quiz.id,
        sessionId: session.id,
        answers: { "question-1": "option-a" },
        activityEvents: [],
      }),
    );
    startQuizMock.mockResolvedValueOnce({
      ...session,
      expiresAt: new Date(Date.now() + 93000).toISOString(),
    });
    fetchQuizMock.mockResolvedValueOnce({ ...quiz, durationMinutes: 15 });
    render(<LearningQuizContent lessonId="lesson-1" getAccessToken={getAccessToken} />);
    await user.click(await screen.findByRole("button", { name: "Tiếp tục bài kiểm tra" }));
    expect(startQuizMock).not.toHaveBeenCalled();
    const dialog = screen.getByRole("dialog");
    expect(dialog).toHaveTextContent("thời hạn ban đầu");
    await user.click(within(dialog).getByRole("button", { name: "Tiếp tục" }));
    expect(await screen.findByRole("radio", { name: "React" })).toBeChecked();
    expect(await screen.findByText(/^01:[23][0-9]$/)).toBeVisible();
    expect(startQuizMock).toHaveBeenCalledOnce();
    fireEvent.blur(window);
    await waitFor(() =>
      expect(JSON.parse(window.localStorage.getItem(key)!).activityEvents[0]?.eventType).toBe(
        "WINDOW_BLUR",
      ),
    );
  });

  it("shows the calendar deadline separately from the attempt time limit", async () => {
    const dueAt = "2026-01-03T02:30:00Z";
    fetchQuizMock.mockResolvedValueOnce({ ...quiz, dueAt, durationMinutes: 30 });
    render(<LearningQuizContent lessonId="lesson-1" getAccessToken={getAccessToken} />);

    const user = userEvent.setup();
    const start = await screen.findByRole("button", { name: "Bắt đầu làm bài" });
    expect(start).toBeEnabled();
    await user.click(start);
    const dialog = within(screen.getByRole("dialog", { name: "Thể lệ bài kiểm tra" }));
    expect(dialog.getByText(/Hạn nộp:/).querySelector("time")).toHaveAttribute("datetime", dueAt);
    expect(dialog.getByText("30 phút")).toBeInTheDocument();
  });

  it("starts the quiz and confirms a submission with unanswered questions", async () => {
    submitQuizMock.mockResolvedValueOnce({
      id: "attempt-1",
      quizId: "quiz-1",
      score: 0,
      correctAnswers: 0,
      totalQuestions: 1,
      passed: false,
      submittedAt: "2026-09-30T10:00:00Z",
      activityEventCount: 0,
      review: [],
    });
    const user = userEvent.setup();
    render(<LearningQuizContent lessonId="lesson-1" getAccessToken={getAccessToken} />);

    await user.click(await screen.findByRole("button", { name: "Bắt đầu làm bài" }));
    await user.click(within(screen.getByRole("dialog")).getByRole("button", { name: "Bắt đầu" }));
    expect(await screen.findByRole("group", { name: /Câu 1/ })).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Nộp bài kiểm tra" }));

    expect(await screen.findByRole("dialog")).toHaveTextContent("Còn 1 câu chưa trả lời");
    await user.click(screen.getByRole("button", { name: "Vẫn nộp" }));
    expect(submitQuizMock).toHaveBeenCalledWith("access-token", "lesson-1", "session-1", [], []);
    expect(await screen.findByText("Chưa đạt điểm yêu cầu")).toBeInTheDocument();
  });

  it("submits the selected option and displays the score and pass state", async () => {
    submitQuizMock.mockResolvedValueOnce({
      id: "attempt-1",
      quizId: "quiz-1",
      score: 100,
      correctAnswers: 1,
      totalQuestions: 1,
      passed: true,
      submittedAt: "2026-09-30T10:00:00Z",
      activityEventCount: 0,
      review: [],
    });
    const onPassed = vi.fn();
    const user = userEvent.setup();
    render(
      <LearningQuizContent
        lessonId="lesson-1"
        getAccessToken={getAccessToken}
        onPassed={onPassed}
      />,
    );

    await user.click(await screen.findByRole("button", { name: "Bắt đầu làm bài" }));
    await user.click(within(screen.getByRole("dialog")).getByRole("button", { name: "Bắt đầu" }));
    await user.click(await screen.findByRole("radio", { name: "React" }));
    await user.click(screen.getByRole("button", { name: "Nộp bài kiểm tra" }));

    expect(submitQuizMock).toHaveBeenCalledWith(
      "access-token",
      "lesson-1",
      "session-1",
      [{ questionId: "question-1", optionId: "option-a" }],
      [],
    );
    expect(await screen.findByText("Đạt yêu cầu")).toBeInTheDocument();
    expect(screen.getByText("100")).toBeInTheDocument();
    await waitFor(() => {
      expect(window.scrollTo).toHaveBeenCalledWith({ top: 0, behavior: "smooth" });
    });
    expect(onPassed).toHaveBeenCalledOnce();
  });

  it("keeps the chosen answer when renewal fails and submits the same attempt after recovery", async () => {
    const user = userEvent.setup();
    render(<LearningQuizContent lessonId="lesson-1" getAccessToken={getAccessToken} />);
    await user.click(await screen.findByRole("button", { name: "Bắt đầu làm bài" }));
    await user.click(within(screen.getByRole("dialog")).getByRole("button", { name: "Bắt đầu" }));
    await user.click(await screen.findByRole("radio", { name: "React" }));
    getAccessToken.mockResolvedValueOnce(null);
    await user.click(screen.getByRole("button", { name: "Nộp bài kiểm tra" }));
    expect(await screen.findByText(/Chưa thể xác thực phiên làm bài/)).toBeVisible();
    expect(screen.getByRole("radio", { name: "React" })).toBeChecked();
    expect(submitQuizMock).not.toHaveBeenCalled();
    getAccessToken.mockResolvedValueOnce("renewed");
    submitQuizMock.mockResolvedValueOnce({
      id: "attempt-1",
      quizId: "quiz-1",
      score: 100,
      correctAnswers: 1,
      totalQuestions: 1,
      passed: true,
      submittedAt: "2026-09-30T10:00:00Z",
      activityEventCount: 0,
      review: [],
    });
    await user.click(screen.getByRole("button", { name: "Nộp bài kiểm tra" }));
    expect(await screen.findByText("Đạt yêu cầu")).toBeVisible();
    expect(startQuizMock).toHaveBeenCalledOnce();
    expect(submitQuizMock).toHaveBeenCalledOnce();
    expect(submitQuizMock).toHaveBeenCalledWith(
      "renewed",
      "lesson-1",
      "session-1",
      [{ questionId: "question-1", optionId: "option-a" }],
      [],
    );
  });

  it("offers retry when the quiz cannot be loaded", async () => {
    fetchQuizMock.mockRejectedValueOnce(new Error("Mạng không ổn định."));
    const user = userEvent.setup();
    render(<LearningQuizContent lessonId="lesson-1" getAccessToken={getAccessToken} />);

    expect(await screen.findByRole("alert")).toHaveTextContent("Mạng không ổn định.");
    await user.click(screen.getByRole("button", { name: "Thử tải lại" }));
    expect(await screen.findByRole("button", { name: "Bắt đầu làm bài" })).toBeInTheDocument();
  });
});
