"use client";

import { Maximize2, Minimize2, Pause, Play, Volume2, VolumeX } from "lucide-react";

type LessonVideoControlsProps = {
  currentTime: number;
  duration: number;
  seekLimit: number;
  playing: boolean;
  muted: boolean;
  volume: number;
  checkpointAt: number | null;
  questionOpen: boolean;
  onTogglePlay: () => void;
  onSeek: (seconds: number) => void;
  onToggleMute: () => void;
  onVolumeChange: (volume: number) => void;
  onToggleFullscreen: () => void;
  isFullscreen: boolean;
};

export function LessonVideoControls({
  currentTime,
  duration,
  seekLimit,
  playing,
  muted,
  volume,
  checkpointAt,
  questionOpen,
  onTogglePlay,
  onSeek,
  onToggleMute,
  onVolumeChange,
  onToggleFullscreen,
  isFullscreen,
}: LessonVideoControlsProps) {
  const safeDuration = Number.isFinite(duration) && duration > 0 ? duration : 0;
  const safeCurrentTime = clamp(currentTime, 0, safeDuration || Number.MAX_SAFE_INTEGER);
  const safeSeekLimit = clamp(seekLimit, 0, safeDuration || Number.MAX_SAFE_INTEGER);
  const progressMax = safeDuration || 1;

  return (
    <div className="space-y-2 bg-[#10352f] px-3 py-2.5 text-white sm:px-4">
      <div className="flex items-center gap-2">
        <input
          type="range"
          min={0}
          max={progressMax}
          step={0.1}
          value={clamp(safeCurrentTime, 0, safeSeekLimit || progressMax)}
          aria-label="Tiến trình video"
          aria-valuetext={`${formatTimestamp(safeCurrentTime)} trên ${formatTimestamp(safeDuration)}`}
          onChange={(event) => onSeek(Number(event.currentTarget.value))}
          className="h-2 min-w-0 flex-1 accent-[#20b486]"
        />
        {checkpointAt !== null && !questionOpen && (
          <span className="hidden shrink-0 text-[11px] text-emerald-100 sm:inline">
            Câu hỏi {formatTimestamp(checkpointAt)}
          </span>
        )}
      </div>

      <div className="flex flex-wrap items-center gap-2">
        <button
          type="button"
          className="focus-ring inline-flex min-h-9 items-center gap-1.5 rounded-lg px-2 text-xs font-semibold hover:bg-white/10 disabled:cursor-not-allowed disabled:opacity-50"
          onClick={onTogglePlay}
          disabled={questionOpen || safeDuration === 0}
          aria-label={playing ? "Tạm dừng video" : "Phát video"}
        >
          {playing ? (
            <Pause className="size-4" aria-hidden="true" />
          ) : (
            <Play className="size-4" aria-hidden="true" />
          )}
          <span className="hidden sm:inline">{playing ? "Tạm dừng" : "Phát"}</span>
        </button>
        <span className="text-xs tabular-nums text-emerald-50" aria-live="off">
          {formatTimestamp(safeCurrentTime)} / {formatTimestamp(safeDuration)}
        </span>

        <div className="ml-auto flex items-center gap-1">
          <button
            type="button"
            className="focus-ring inline-flex min-h-9 items-center justify-center rounded-lg px-2 hover:bg-white/10"
            onClick={onToggleMute}
            aria-label={muted ? "Bật âm thanh" : "Tắt âm thanh"}
          >
            {muted ? (
              <VolumeX className="size-4" aria-hidden="true" />
            ) : (
              <Volume2 className="size-4" aria-hidden="true" />
            )}
          </button>
          <input
            type="range"
            min={0}
            max={1}
            step={0.05}
            value={muted ? 0 : volume}
            aria-label="Âm lượng"
            onChange={(event) => onVolumeChange(Number(event.currentTarget.value))}
            className="hidden h-2 w-20 accent-[#20b486] sm:block"
          />
          <button
            type="button"
            className="focus-ring inline-flex min-h-9 items-center justify-center rounded-lg px-2 hover:bg-white/10"
            onClick={onToggleFullscreen}
            aria-label={isFullscreen ? "Thoát toàn màn hình" : "Toàn màn hình"}
          >
            {isFullscreen ? (
              <Minimize2 className="size-4" aria-hidden="true" />
            ) : (
              <Maximize2 className="size-4" aria-hidden="true" />
            )}
          </button>
        </div>
      </div>
    </div>
  );
}

function clamp(value: number, min: number, max: number): number {
  if (!Number.isFinite(value)) return min;
  return Math.max(min, Math.min(value, max));
}

function formatTimestamp(second: number): string {
  return `${Math.floor(second / 60)}:${String(Math.floor(second % 60)).padStart(2, "0")}`;
}
