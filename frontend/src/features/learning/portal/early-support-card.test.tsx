import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it, vi } from "vitest";
import { EarlySupportCard } from "./early-support-card";
import type { EarlySupportSuggestion } from "@/lib/student-early-support-client";

const suggestion: EarlySupportSuggestion = {
  courseId: "course-1",
  courseTitle: "React thực chiến",
  lessonId: "lesson-3",
  lessonTitle: "Component và props",
  actionHref: "/learning/courses/course-1?lesson=lesson-3",
  completedLessons: 1,
  totalLessons: 3,
  daysInactive: 4,
  hasActivity: true,
  remindedAt: null,
};

const defaultProps = {
  loading: false,
  suggestion,
  emailOptOut: false,
  onEmailOptOutChange: vi.fn().mockResolvedValue(undefined),
};

describe("EarlySupportCard", () => {
  it("shows evidence from real activity and links to the server-provided lesson", () => {
    render(<EarlySupportCard {...defaultProps} />);

    expect(screen.getByRole("heading", { name: "Gợi ý tiếp tục học" })).toBeInTheDocument();
    expect(screen.getByText(/đã hoàn thành 1\/3 bài/i)).toBeInTheDocument();
    expect(screen.getByText(/cách đây 4 ngày/i)).toBeInTheDocument();
    expect(screen.getByRole("link", { name: /Tiếp tục: Component và props/i })).toHaveAttribute(
      "href",
      "/learning/courses/course-1?lesson=lesson-3",
    );
  });

  it("keeps the email preference available when there is no suggestion", async () => {
    const onEmailOptOutChange = vi.fn().mockResolvedValue(undefined);
    const user = userEvent.setup();
    render(
      <EarlySupportCard
        {...defaultProps}
        suggestion={null}
        emailOptOut={true}
        onEmailOptOutChange={onEmailOptOutChange}
      />,
    );

    expect(screen.getByText(/Hiện chưa có gợi ý cần ưu tiên\./)).toBeInTheDocument();
    const checkbox = screen.getByRole("checkbox", { name: "Nhận nhắc học qua email" });
    expect(checkbox).not.toBeChecked();

    await user.click(checkbox);
    expect(onEmailOptOutChange).toHaveBeenCalledWith(false);
  });

  it("shows a start CTA without an inactivity claim for a learner with no activity", () => {
    render(
      <EarlySupportCard {...defaultProps} suggestion={{ ...suggestion, hasActivity: false }} />,
    );

    expect(screen.queryByText(/cách đây 4 ngày/i)).not.toBeInTheDocument();
    expect(screen.getByRole("link", { name: /Bắt đầu: Component và props/i })).toBeInTheDocument();
    expect(screen.getByText(/đã đăng ký khóa học/i)).toBeInTheDocument();
  });

  it("rejects unsafe action URLs instead of creating an external link", () => {
    render(
      <EarlySupportCard
        {...defaultProps}
        suggestion={{ ...suggestion, actionHref: "https://example.com/phishing" }}
      />,
    );

    expect(screen.queryByRole("link", { name: /Tiếp tục:/i })).not.toBeInTheDocument();
    expect(screen.getByText("Chưa có liên kết bài học hợp lệ để mở.")).toBeInTheDocument();
  });
});
