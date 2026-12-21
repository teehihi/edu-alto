import { render, screen } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import { StudentTopicInsights } from "./student-topic-insights";
import type { StudentTopicInsight } from "@/lib/student-analytics-client";

vi.mock("@/lib/auth-session", () => ({
  useAuthSession: () => ({
    getAccessToken: vi.fn().mockResolvedValue("test-token"),
  }),
}));

vi.mock("@/lib/student-analytics-client", async (importOriginal) => {
  const actual = await importOriginal<typeof import("@/lib/student-analytics-client")>();
  return {
    ...actual,
    fetchTopicAdviceAvailability: vi.fn().mockResolvedValue({ available: false }),
  };
});

function topic(overrides: Partial<StudentTopicInsight> = {}): StudentTopicInsight {
  return {
    courseId: "course-1",
    courseTitle: "Vật lý cơ bản",
    sectionId: "section-1",
    topic: "Động học",
    correctAnswers: 4,
    incorrectAnswers: 2,
    attempts: 6,
    distinctQuestions: 1,
    latestCorrectAnswers: 1,
    activeDays: 2,
    completedLessons: 5,
    lessonCount: 5,
    status: "INSUFFICIENT_DATA",
    statusLabel: "Chưa đủ dữ liệu",
    evidenceSummary: "Chưa đủ mẫu để nhận xét.",
    ...overrides,
  };
}

describe("StudentTopicInsights", () => {
  it("separates lesson progress from distinct-question evidence and calculates missing questions", () => {
    render(<StudentTopicInsights topics={[topic({ distinctQuestions: 1 })]} />);

    expect(screen.getByText("Đã học 5/5 bài")).toBeInTheDocument();
    expect(screen.getByText("Đã trả lời 1/3 câu khác nhau")).toBeInTheDocument();
    expect(screen.getByText(/còn thiếu 2 câu/i)).toBeInTheDocument();
    expect(screen.getByText("Mở khóa học")).toBeInTheDocument();
    expect(screen.queryByText(/6\/3/)).not.toBeInTheDocument();
  });

  it("shows evidence and keeps the compact calculation explanation closed by default", () => {
    render(
      <StudentTopicInsights
        topics={[
          topic({
            distinctQuestions: 4,
            latestCorrectAnswers: 3,
            status: "DEVELOPING",
            statusLabel: "Đang hình thành",
            evidenceSummary: "Có 3/4 câu đúng ở lần gần nhất.",
          }),
        ]}
      />,
    );

    expect(screen.getByText("Đang hình thành")).toBeInTheDocument();
    expect(screen.getByText("Có 3/4 câu đúng ở lần gần nhất.")).toBeInTheDocument();
    expect(screen.getByText("Cách tính").parentElement).not.toHaveAttribute("open");
  });

  it("only links to practice when a permitted lesson target is present", () => {
    render(
      <StudentTopicInsights
        topics={[
          topic({
            sectionId: "section-with-lesson",
            status: "STRENGTH",
            statusLabel: "Điểm mạnh",
            distinctQuestions: 4,
            lessonId: "lesson-7",
            canAccessLesson: true,
          } as StudentTopicInsight & { lessonId: string; canAccessLesson: boolean }),
          topic({
            sectionId: "section-without-permission",
            topic: "Nhiệt học",
            status: "WEAKNESS",
            statusLabel: "Cần ôn",
            distinctQuestions: 4,
            lessonId: "lesson-private",
            canAccessLesson: false,
          } as StudentTopicInsight & { lessonId: string; canAccessLesson: boolean }),
        ]}
      />,
    );

    expect(screen.getByRole("link", { name: /Tiếp tục luyện tập: Động học/i })).toHaveAttribute(
      "href",
      "/learning/lessons/lesson-7",
    );
    expect(screen.getByRole("link", { name: /Mở khóa học: Nhiệt học/i })).toHaveAttribute(
      "href",
      "/learning/courses/course-1",
    );
  });
});
