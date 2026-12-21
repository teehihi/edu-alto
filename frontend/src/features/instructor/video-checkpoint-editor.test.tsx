import { cleanup, render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { VideoCheckpointEditor } from "./video-checkpoint-editor";
import {
  fetchInstructorCheckpoints,
  saveInstructorCheckpoints,
} from "@/lib/instructor-video-checkpoints";

const getAccessToken = vi.hoisted(() => vi.fn());
vi.mock("@/lib/auth-session", () => ({ useAuthSession: () => ({ getAccessToken }) }));
vi.mock("@/lib/instructor-video-checkpoints", () => ({
  fetchInstructorCheckpoints: vi.fn(),
  saveInstructorCheckpoints: vi.fn(),
}));

const lesson = { id: "v1", title: "Chuyển động đều", videoDurationSeconds: 180 };
const saved = { atSecond: 90, prompt: "Đơn vị vận tốc?", options: ["m", "m/s"], correctIndex: 1 };

function open() {
  const onClose = vi.fn();
  render(<VideoCheckpointEditor lesson={lesson} courseId="c1" onClose={onClose} />);
  return { onClose, user: userEvent.setup() };
}

describe("VideoCheckpointEditor", () => {
  beforeEach(() => {
    vi.resetAllMocks();
    getAccessToken.mockResolvedValue("session");
    vi.mocked(fetchInstructorCheckpoints).mockResolvedValue([saved]);
    vi.mocked(saveInstructorCheckpoints).mockResolvedValue([]);
    // JSDOM lacks the native dialog methods used to move focus into a modal.
    Object.defineProperties(HTMLDialogElement.prototype, {
      showModal: {
        configurable: true,
        value(this: HTMLDialogElement) {
          this.open = true;
        },
      },
      close: {
        configurable: true,
        value(this: HTMLDialogElement) {
          this.open = false;
        },
      },
    });
  });
  afterEach(() => {
    cleanup();
    Reflect.deleteProperty(HTMLDialogElement.prototype, "showModal");
    Reflect.deleteProperty(HTMLDialogElement.prototype, "close");
    vi.restoreAllMocks();
  });

  it("only saves reviewed questions, sorts them by timestamp and preserves previous answers", async () => {
    const { user, onClose } = open();
    await user.click(await screen.findByRole("button", { name: "Thêm câu hỏi" }));
    const group = within(screen.getByRole("group", { name: "Câu 2" }));
    await user.type(group.getByLabelText(/Mốc video/), "0:45");
    await user.type(group.getByLabelText("Nội dung câu hỏi"), "  Quãng đường?  ");
    await user.type(group.getByLabelText("Phương án 1"), "m");
    await user.type(group.getByLabelText("Phương án 2"), "kg");
    const submit = screen.getByRole("button", { name: "Duyệt và lưu" });
    await user.click(submit);
    expect(screen.getByRole("alert")).toHaveTextContent("Hãy chọn đáp án đúng");
    expect(saveInstructorCheckpoints).not.toHaveBeenCalled();
    await user.click(group.getByRole("radio", { name: /phương án 1/ }));
    await user.click(submit);
    await waitFor(() => expect(onClose).toHaveBeenCalledWith(true));
    expect(saveInstructorCheckpoints).toHaveBeenCalledWith(
      "c1",
      "v1",
      [{ atSecond: 45, prompt: "Quãng đường?", options: ["m", "kg"], correctIndex: 0 }, saved],
      "session",
    );
  });

  it("rejects out-of-range and duplicate times without sending a write", async () => {
    const { user } = open();
    await user.click(await screen.findByRole("button", { name: "Thêm câu hỏi" }));
    const time = screen.getAllByLabelText(/Mốc video/)[1];
    const submit = screen.getByRole("button", { name: "Duyệt và lưu" });
    await user.type(time, "3:00");
    await user.click(submit);
    expect(screen.getByRole("alert")).toHaveTextContent("trước khi video kết thúc");
    await user.clear(time);
    await user.type(time, "90");
    await user.click(submit);
    expect(screen.getByRole("alert")).toHaveTextContent("trùng mốc");
    expect(saveInstructorCheckpoints).not.toHaveBeenCalled();
  });

  it("keeps drafts on network errors and only clears all questions after explicit confirmation", async () => {
    vi.mocked(fetchInstructorCheckpoints).mockRejectedValueOnce(new Error());
    vi.mocked(saveInstructorCheckpoints).mockRejectedValueOnce(new Error());
    const { user, onClose } = open();
    await user.click(await screen.findByRole("button", { name: "Tải lại" }));
    const prompt = await screen.findByLabelText("Nội dung câu hỏi");
    await user.type(prompt, " (SI)");
    await user.click(screen.getByRole("button", { name: "Duyệt và lưu" }));
    expect(await screen.findByRole("alert")).toHaveTextContent("Chưa lưu được");
    expect(prompt).toHaveValue(saved.prompt + " (SI)");
    expect(onClose).not.toHaveBeenCalled();
    await user.click(screen.getByRole("button", { name: "Xóa câu 1" }));
    expect(saveInstructorCheckpoints).toHaveBeenCalledTimes(1);
    await user.click(screen.getByRole("button", { name: "Gỡ câu hỏi" }));
    expect(saveInstructorCheckpoints).toHaveBeenLastCalledWith("c1", "v1", [], "session");
    expect(onClose).toHaveBeenCalledWith(true);
  });
});
