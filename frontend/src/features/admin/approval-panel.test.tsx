import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, expect, it, vi } from "vitest";
import { ApprovalPanel } from "./approval-panel";
import { apiRequest } from "@/lib/api";

vi.mock("@/features/auth/auth-client", () => ({
  useAuth: () => ({ getAccessToken: getToken }),
}));
const getToken = vi.fn(async () => "token");
vi.mock("@/lib/api", async (importOriginal) => ({
  ...(await importOriginal<typeof import("@/lib/api")>()),
  apiRequest: vi.fn(),
}));

beforeEach(() => {
  vi.clearAllMocks();
});

it("approves a pending course and refreshes the list", async () => {
  const user = userEvent.setup();
  vi.mocked(apiRequest)
    .mockResolvedValueOnce([{ id: "course-1", title: "Khóa học mới" }])
    .mockResolvedValueOnce(undefined)
    .mockResolvedValueOnce([]);
  render(<ApprovalPanel kind="courses" />);
  await user.click(await screen.findByRole("button", { name: "Phê duyệt" }));
  await waitFor(() =>
    expect(apiRequest).toHaveBeenCalledWith("/admin/approvals/courses/course-1/approve", {
      method: "POST",
      accessToken: "token",
    }),
  );
  expect(await screen.findByText("Không có yêu cầu chờ duyệt.")).toBeInTheDocument();
});

it("requires a reason when rejecting an instructor and sends it", async () => {
  const user = userEvent.setup();
  vi.mocked(apiRequest)
    .mockResolvedValueOnce([{ id: "instructor-1", name: "Giảng viên", email: "gv@example.com" }])
    .mockResolvedValueOnce(undefined)
    .mockResolvedValueOnce([]);
  render(<ApprovalPanel kind="instructors" />);
  await user.click(await screen.findByRole("button", { name: "Từ chối" }));
  const confirm = screen.getByRole("button", { name: "Xác nhận từ chối" });
  expect(confirm).toBeDisabled();
  await user.type(screen.getByLabelText("Lý do từ chối"), "Thiếu thông tin");
  await user.click(confirm);
  await waitFor(() =>
    expect(apiRequest).toHaveBeenCalledWith("/admin/approvals/instructors/instructor-1/reject", {
      method: "POST",
      accessToken: "token",
      body: { reason: "Thiếu thông tin" },
    }),
  );
});
