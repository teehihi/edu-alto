"use client";

import { useCallback, useEffect, useImperativeHandle, useRef, useState, type Ref } from "react";
import { CirclePlay, RefreshCw } from "lucide-react";
import { useAuthSession } from "@/lib/auth-session";
import {
  fetchVideoCheckpoints,
  type LessonContent,
  type VideoCheckpoint,
} from "@/lib/learning-client";
import type { useLearningTelemetry } from "./use-learning-telemetry";
import { useLessonVideoAccess } from "./use-lesson-video-access";
import { VideoCheckpointQuestion } from "./video-checkpoint-question";
import { LessonVideoControls } from "./lesson-video-controls";
import { VideoTimestampNote, videoTimestamp } from "./video-timestamp-note";

export type LessonVideoHandle = { seek: (seconds: number) => void };

type Props = {
  ref?: Ref<LessonVideoHandle>;
  lesson: Pick<LessonContent, "id" | "title">;
  completed: boolean;
  telemetry: ReturnType<typeof useLearningTelemetry>;
  initialTime?: string | null;
  onPosition?: (time: number) => void;
};

type PlaybackPosition = { position: number; furthest: number };

// Resume data is a convenience on this browser. It is never sent as completion evidence.
function readPosition(key: string): PlaybackPosition {
  try {
    const stored = JSON.parse(
      window.localStorage.getItem(key) ?? "null",
    ) as PlaybackPosition | null;
    if (
      stored &&
      Number.isFinite(stored.position) &&
      Number.isFinite(stored.furthest) &&
      stored.position >= 0 &&
      stored.furthest >= stored.position
    )
      return stored;
  } catch {
    // Storage is optional, including in private browsing.
  }
  return { position: 0, furthest: 0 };
}

function writePosition(key: string, state: PlaybackPosition) {
  try {
    window.localStorage.setItem(key, JSON.stringify(state));
  } catch {
    // Keep playing when storage is unavailable.
  }
}

// Both learning routes mount this component with a stable key for the account and lesson.
// The supported media adapter is HTMLVideoElement for signed MP4 and WebM URLs.
export function LessonVideoPlayer({
  ref,
  lesson,
  completed,
  telemetry,
  initialTime,
  onPosition,
}: Props) {
  const { user, getAccessToken } = useAuthSession();
  const { access, error, setError, loading, renew } = useLessonVideoAccess(lesson.id);
  const storageKey = `edualto.playback.${user?.id}.${lesson.id}`;
  const playerShell = useRef<HTMLDivElement>(null);
  const player = useRef<HTMLVideoElement>(null);
  const playback = useRef<PlaybackPosition>({ position: 0, furthest: 0 });
  const playingRef = useRef(false);
  const resumeAfterAnswer = useRef(false);
  const autoRetried = useRef(false);
  const initialized = useRef(false);
  const lastWrite = useRef(0);
  const [notice, setNotice] = useState("");
  const [questions, setQuestions] = useState<VideoCheckpoint[]>([]);
  const [questionError, setQuestionError] = useState(false);
  const [requestId, setRequestId] = useState(0);
  const [prompt, setPrompt] = useState<VideoCheckpoint | null>(null);
  const [duration, setDuration] = useState(0);
  const [currentTime, setCurrentTime] = useState(0);
  const [furthestTime, setFurthestTime] = useState(0);
  const [playing, setPlaying] = useState(false);
  const [muted, setMuted] = useState(false);
  const [volume, setVolume] = useState(1);
  const [isFullscreen, setIsFullscreen] = useState(false);
  const next = questions.find((question) => !question.answeredCorrect);
  const { trackVideoPlay, trackVideoTimeUpdate, trackVideoPause, trackVideoEnded } = telemetry;

  const questionsUnavailable = useCallback(() => {
    setPrompt(null);
    setQuestions([]);
    setQuestionError(true);
  }, []);

  useEffect(() => {
    const controller = new AbortController();
    let active = true;
    const timer = window.setTimeout(() => {
      controller.abort();
      if (active) questionsUnavailable();
    }, 10_000);
    async function load() {
      try {
        const token = await getAccessToken();
        if (!token || controller.signal.aborted) throw new Error();
        const rows = await fetchVideoCheckpoints(token, lesson.id, controller.signal);
        if (active && !controller.signal.aborted) {
          setQuestions(rows);
          setQuestionError(false);
        }
      } catch {
        if (active) questionsUnavailable();
      } finally {
        window.clearTimeout(timer);
      }
    }
    void load();
    return () => {
      active = false;
      window.clearTimeout(timer);
      controller.abort();
    };
  }, [getAccessToken, lesson.id, questionsUnavailable, requestId]);

  useEffect(() => {
    const suspend = () => {
      if (document.visibilityState === "hidden") {
        playingRef.current = false;
        player.current?.pause();
        if (initialized.current) writePosition(storageKey, playback.current);
      }
    };
    document.addEventListener("visibilitychange", suspend);
    return () => {
      document.removeEventListener("visibilitychange", suspend);
      if (initialized.current) writePosition(storageKey, playback.current);
    };
  }, [storageKey]);

  useEffect(() => {
    const updateFullscreenState = () => {
      setIsFullscreen(document.fullscreenElement === playerShell.current);
    };
    document.addEventListener("fullscreenchange", updateFullscreenState);
    return () => document.removeEventListener("fullscreenchange", updateFullscreenState);
  }, []);

  const pauseForQuestion = useCallback(
    (video: HTMLVideoElement, question: VideoCheckpoint) => {
      playingRef.current = false;
      setPlaying(false);
      video.pause();
      if (document.fullscreenElement === playerShell.current && document.exitFullscreen) {
        void document.exitFullscreen().catch(() => undefined);
      }
      const second = Math.min(question.atSecond, video.duration || question.atSecond);
      if (Math.abs(video.currentTime - second) > 0.05) video.currentTime = second;
      playback.current.position = second;
      playback.current.furthest = Math.max(playback.current.furthest, second);
      setFurthestTime(playback.current.furthest);
      writePosition(storageKey, playback.current);
      setPrompt(question);
      onPosition?.(second);
    },
    [onPosition, playerShell, storageKey],
  );

  // A slow checkpoint request never blocks signed-link playback. Catch up once it resolves.
  useEffect(() => {
    const video = player.current;
    if (video && next && !prompt && (video.currentTime >= next.atSecond || video.ended)) {
      pauseForQuestion(video, next);
    }
  }, [next, pauseForQuestion, prompt]);

  const seek = useCallback(
    (video: HTMLVideoElement, seconds: number) => {
      if (!Number.isFinite(seconds)) return;
      const limit = Math.min(
        completed ? Infinity : playback.current.furthest,
        next?.atSecond ?? Infinity,
        video.duration || Infinity,
      );
      const target = Math.max(0, Math.min(seconds, limit));
      if (seconds > target + 0.1) {
        setNotice(
          `Bạn có thể tua lại đến ${videoTimestamp(target)}. Hãy xem tiếp để mở các đoạn sau.`,
        );
      }
      if (Math.abs(video.currentTime - target) > 0.05) video.currentTime = target;
      playback.current.position = target;
      playback.current.furthest = Math.max(playback.current.furthest, target);
      setFurthestTime(playback.current.furthest);
      setCurrentTime(target);
      onPosition?.(target);
      // A seek starts a new telemetry sample. It never contributes the skipped interval.
      trackVideoPlay(target);
      if (!prompt && next && target >= next.atSecond) pauseForQuestion(video, next);
    },
    [completed, next, onPosition, pauseForQuestion, prompt, trackVideoPlay],
  );

  useImperativeHandle(
    ref,
    () => ({
      seek(seconds) {
        const video = player.current;
        if (!video) return;
        seek(video, seconds);
        video.scrollIntoView({ behavior: "smooth", block: "center" });
        if (!prompt && !document.hidden) void video.play().catch(() => undefined);
      },
    }),
    [prompt, seek],
  );

  function metadataLoaded(video: HTMLVideoElement) {
    setDuration(Number.isFinite(video.duration) ? video.duration : 0);
    setCurrentTime(video.currentTime);
    let start = playback.current.position;
    if (!initialized.current) {
      initialized.current = true;
      playback.current = readPosition(storageKey);
      start =
        initialTime && /^\d+$/.test(initialTime) ? Number(initialTime) : playback.current.position;
      if (!initialTime && start >= video.duration - 0.1 && !next) start = 0;
    }
    seek(video, start);
    if (playingRef.current && !prompt && !document.hidden) {
      void video.play().catch(() => {
        playingRef.current = false;
      });
    }
  }

  function update(video: HTMLVideoElement) {
    if (video.seeking || !playingRef.current || prompt || document.hidden) return;
    const time = video.currentTime;
    setCurrentTime(time);
    const state = playback.current;
    if (!completed && time > state.furthest + 5) {
      seek(video, time);
      return;
    }
    if (next && time >= next.atSecond) {
      trackVideoTimeUpdate(next.atSecond);
      pauseForQuestion(video, next);
      return;
    }
    if (autoRetried.current && time > state.position) autoRetried.current = false;
    state.position = time;
    state.furthest = Math.max(state.furthest, time);
    setFurthestTime(state.furthest);
    if (Date.now() - lastWrite.current >= 2000) {
      writePosition(storageKey, state);
      lastWrite.current = Date.now();
    }
    onPosition?.(time);
    trackVideoTimeUpdate(time);
  }

  function continueAfterAnswer(answer: VideoCheckpoint) {
    setQuestions((rows) => rows.map((row) => (row.id === answer.id ? answer : row)));
    resumeAfterAnswer.current = true;
    setPrompt(null);
    setNotice("Chính xác. Câu trả lời đã được lưu.");
  }

  function togglePlay() {
    const video = player.current;
    if (!video || prompt || !duration) return;
    if (video.paused) {
      void video
        .play()
        .catch(() => setNotice("Không thể phát video. Hãy kiểm tra quyền phát của trình duyệt."));
    } else {
      video.pause();
    }
  }

  function toggleMute() {
    const video = player.current;
    if (!video) return;
    const nextMuted = !video.muted;
    video.muted = nextMuted;
    setMuted(nextMuted);
  }

  function changeVolume(nextVolume: number) {
    const video = player.current;
    if (!video || !Number.isFinite(nextVolume)) return;
    video.volume = Math.max(0, Math.min(nextVolume, 1));
    video.muted = nextVolume === 0;
    setVolume(video.volume);
    setMuted(video.muted);
  }

  async function toggleFullscreen() {
    const shell = playerShell.current;
    if (!shell) return;
    try {
      if (document.fullscreenElement === shell) {
        await document.exitFullscreen();
      } else if (shell.requestFullscreen) {
        await shell.requestFullscreen();
      }
    } catch {
      setNotice("Trình duyệt không hỗ trợ chế độ toàn màn hình cho video này.");
    }
  }

  // Wait for the new onPlay handler. An immediate play() can still see the old question
  // and pause again before React has removed the prompt.
  useEffect(() => {
    if (prompt || !resumeAfterAnswer.current) return;
    resumeAfterAnswer.current = false;
    const video = player.current;
    if (video && !document.hidden && !video.ended) {
      void video.play().catch(() => setNotice("Đã lưu câu trả lời. Nhấn phát để tiếp tục."));
    }
  }, [prompt]);

  return (
    <>
      <div ref={playerShell} className="bg-[#101a2c]">
        {access ? (
          <video
            key={access.videoUrl}
            ref={player}
            controls={false}
            playsInline
            preload="metadata"
            src={access.videoUrl}
            aria-label={`Video bài học: ${lesson.title}`}
            className="mx-auto aspect-video max-h-[72vh] w-full bg-black"
            onLoadedMetadata={(event) => metadataLoaded(event.currentTarget)}
            onSeeking={(event) => seek(event.currentTarget, event.currentTarget.currentTime)}
            onPlay={(event) => {
              if (prompt || document.hidden) {
                event.currentTarget.pause();
                return;
              }
              setNotice("");
              playingRef.current = true;
              setPlaying(true);
              trackVideoPlay(event.currentTarget.currentTime);
            }}
            onPause={() => {
              playingRef.current = false;
              setPlaying(false);
              if (initialized.current) writePosition(storageKey, playback.current);
              trackVideoPause();
            }}
            onTimeUpdate={(event) => update(event.currentTarget)}
            onDurationChange={(event) => {
              setDuration(
                Number.isFinite(event.currentTarget.duration) ? event.currentTarget.duration : 0,
              );
            }}
            onVolumeChange={(event) => {
              setMuted(event.currentTarget.muted);
              setVolume(event.currentTarget.volume);
            }}
            onEnded={(event) => {
              playingRef.current = false;
              setPlaying(false);
              trackVideoEnded();
              // If the teacher later changes the video length, the question remains reachable.
              if (next && !prompt) pauseForQuestion(event.currentTarget, next);
            }}
            onError={() => {
              if (autoRetried.current)
                setError("Video bị gián đoạn. Hãy làm mới liên kết để xem tiếp.");
              else {
                autoRetried.current = true;
                renew();
              }
            }}
          />
        ) : (
          <div className="grid aspect-video place-items-center px-5 text-center text-white">
            <div>
              <CirclePlay aria-hidden="true" className="mx-auto mb-3 size-10 text-white/80" />
              {loading ? "Đang tải video…" : "Video chưa sẵn sàng"}
            </div>
          </div>
        )}
        {access && (
          <LessonVideoControls
            currentTime={currentTime}
            duration={duration}
            seekLimit={Math.min(
              completed ? duration || Infinity : furthestTime,
              next?.atSecond ?? Infinity,
              duration || Infinity,
            )}
            playing={playing}
            muted={muted}
            volume={volume}
            checkpointAt={next?.atSecond ?? null}
            questionOpen={Boolean(prompt)}
            onTogglePlay={togglePlay}
            onSeek={(seconds) => {
              const video = player.current;
              if (video) seek(video, seconds);
            }}
            onToggleMute={toggleMute}
            onVolumeChange={changeVolume}
            onToggleFullscreen={() => void toggleFullscreen()}
            isFullscreen={isFullscreen}
          />
        )}
      </div>
      {prompt && (
        <VideoCheckpointQuestion
          key={prompt.id}
          question={prompt}
          lessonId={lesson.id}
          onCorrect={continueAfterAnswer}
          onUnavailable={questionsUnavailable}
        />
      )}
      <div className="space-y-2 border-b border-slate-100 bg-white px-4 py-3 text-sm text-slate-600 sm:px-5">
        {error && (
          <p role="alert" className="text-rose-700">
            {error}
          </p>
        )}
        {questionError && (
          <div
            role="status"
            className="flex flex-wrap items-center gap-2 rounded-lg bg-amber-50 p-3 text-amber-900"
          >
            Chưa kết nối được với phần câu hỏi. Bạn vẫn có thể xem video. Hãy tải lại câu hỏi trước
            khi hoàn thành bài.
            <button
              type="button"
              className="focus-ring font-semibold underline"
              onClick={() => {
                setQuestionError(false);
                setRequestId((value) => value + 1);
              }}
            >
              Tải lại câu hỏi
            </button>
          </div>
        )}
        {notice && <p role="status">{notice}</p>}
        <div className="flex flex-wrap items-center justify-between gap-2">
          {access && (
            <VideoTimestampNote
              lessonId={lesson.id}
              capture={() => {
                const video = player.current;
                video?.pause();
                return video?.currentTime ?? playback.current.position;
              }}
            />
          )}
          {next && !prompt && (
            <span className="text-xs font-medium">
              Câu hỏi tiếp theo · {videoTimestamp(next.atSecond)}
            </span>
          )}
          <button
            type="button"
            disabled={loading}
            onClick={() => {
              autoRetried.current = false;
              renew();
            }}
            className="focus-ring inline-flex min-h-10 items-center gap-2 rounded-lg px-2 font-medium hover:bg-slate-100 disabled:opacity-50"
          >
            <RefreshCw aria-hidden="true" className="size-4" />
            {loading ? "Đang tải…" : error ? "Tải lại video" : "Làm mới liên kết"}
          </button>
        </div>
      </div>
    </>
  );
}
