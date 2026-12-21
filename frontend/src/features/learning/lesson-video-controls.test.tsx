import { fireEvent, render, screen } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import { LessonVideoControls } from "./lesson-video-controls";

const defaultProps = {
  currentTime: 12,
  duration: 120,
  seekLimit: 30,
  playing: true,
  muted: false,
  volume: 0.7,
  checkpointAt: 30,
  questionOpen: false,
  onTogglePlay: vi.fn(),
  onSeek: vi.fn(),
  onToggleMute: vi.fn(),
  onVolumeChange: vi.fn(),
  onToggleFullscreen: vi.fn(),
  isFullscreen: false,
};

describe("LessonVideoControls", () => {
  it("shows Vietnamese playback controls and checkpoint timing", () => {
    render(<LessonVideoControls {...defaultProps} />);

    expect(screen.getByRole("button", { name: "Tạm dừng video" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Tắt âm thanh" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Toàn màn hình" })).toBeInTheDocument();
    expect(screen.getByText("Câu hỏi 0:30")).toBeInTheDocument();
    expect(screen.getByText("0:12 / 2:00")).toBeInTheDocument();
  });

  it("delegates play, seek, volume, mute and fullscreen actions", () => {
    render(<LessonVideoControls {...defaultProps} />);

    fireEvent.click(screen.getByRole("button", { name: "Tạm dừng video" }));
    fireEvent.click(screen.getByRole("button", { name: "Tắt âm thanh" }));
    fireEvent.click(screen.getByRole("button", { name: "Toàn màn hình" }));
    fireEvent.change(screen.getByRole("slider", { name: "Tiến trình video" }), {
      target: { value: "18" },
    });
    fireEvent.change(screen.getByRole("slider", { name: "Âm lượng" }), {
      target: { value: "0.4" },
    });

    expect(defaultProps.onTogglePlay).toHaveBeenCalledTimes(1);
    expect(defaultProps.onToggleMute).toHaveBeenCalledTimes(1);
    expect(defaultProps.onToggleFullscreen).toHaveBeenCalledTimes(1);
    expect(defaultProps.onSeek).toHaveBeenCalledWith(18);
    expect(defaultProps.onVolumeChange).toHaveBeenCalledWith(0.4);
  });

  it("disables playback while a checkpoint question is open", () => {
    render(<LessonVideoControls {...defaultProps} questionOpen />);

    expect(screen.getByRole("button", { name: "Tạm dừng video" })).toBeDisabled();
    expect(screen.queryByText("Câu hỏi 0:30")).not.toBeInTheDocument();
  });
});
