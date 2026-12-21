"use client";

import { useEffect, useRef, useState, type FormEvent } from "react";
import { useAuthSession } from "@/lib/auth-session";
import { answerVideoCheckpoint, type VideoCheckpoint } from "@/lib/learning-client";
import { videoTimestamp } from "./video-timestamp-note";

type Props = {
  lessonId: string;
  question: VideoCheckpoint;
  onCorrect: (answer: VideoCheckpoint) => void;
  onUnavailable: () => void;
};

export function VideoCheckpointQuestion({ lessonId, question, onCorrect, onUnavailable }: Props) {
  const { getAccessToken } = useAuthSession();
  const [selected, setSelected] = useState<number | null>(null);
  const [pending, setPending] = useState(false);
  const [incorrect, setIncorrect] = useState(question.answered && !question.answeredCorrect);
  const heading = useRef<HTMLLegendElement>(null);
  const request = useRef<AbortController | null>(null);

  useEffect(() => {
    heading.current?.focus();
    return () => request.current?.abort();
  }, []);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (pending || selected === null) return;
    setPending(true);
    const controller = new AbortController();
    request.current = controller;
    const timeout = window.setTimeout(() => controller.abort(), 10_000);
    try {
      const token = await getAccessToken();
      if (!token || controller.signal.aborted) throw new Error();
      const result = await answerVideoCheckpoint(
        token,
        lessonId,
        question.id,
        selected,
        controller.signal,
      );
      if (result.answeredCorrect) onCorrect(result);
      else setIncorrect(true);
    } catch {
      // The video remains watchable offline. Only the server can grant completion.
      onUnavailable();
    } finally {
      window.clearTimeout(timeout);
      setPending(false);
    }
  }

  return (
    <form
      onSubmit={submit}
      className="border-b border-[#bde7d9] bg-[#f0fbf7] px-4 py-5 text-sm sm:px-6"
    >
      <p className="mb-2 font-semibold text-[#087a5b]">
        Câu hỏi tại {videoTimestamp(question.atSecond)}
      </p>
      <fieldset disabled={pending}>
        <legend
          ref={heading}
          tabIndex={-1}
          className="mb-3 break-words text-base font-semibold text-heading"
        >
          {question.prompt}
        </legend>
        <div className="grid gap-2 sm:grid-cols-2">
          {question.options.map((option, index) => (
            <label
              key={option}
              className="flex min-h-11 cursor-pointer items-center gap-3 rounded-lg border border-slate-200 bg-white p-3 hover:border-primary has-checked:border-primary has-checked:bg-[#e0f6ef]"
            >
              <input
                type="radio"
                name="answer"
                className="focus-ring size-4 shrink-0 appearance-none rounded-full border-2 border-[#98a2b3] bg-white bg-center bg-no-repeat transition-colors checked:border-primary hover:border-primary forced-colors:appearance-auto"
                style={{
                  backgroundImage:
                    selected === index
                      ? "radial-gradient(circle, #20b486 0 38%, transparent 42%)"
                      : undefined,
                }}
                checked={selected === index}
                onChange={() => {
                  setSelected(index);
                  setIncorrect(false);
                }}
              />
              <span className="min-w-0 break-words">{option}</span>
            </label>
          ))}
        </div>
      </fieldset>
      <div className="mt-3 flex flex-wrap items-center gap-3">
        <button
          type="submit"
          disabled={selected === null || pending}
          className="focus-ring rounded-lg bg-[#087a5b] px-4 py-2.5 font-semibold text-white hover:bg-[#06644b] disabled:cursor-not-allowed disabled:opacity-60"
        >
          {pending ? "Đang kiểm tra…" : "Trả lời và tiếp tục"}
        </button>
        {incorrect && (
          <p role="alert" className="text-rose-700">
            Chưa đúng. Hãy chọn lại đáp án.
          </p>
        )}
      </div>
    </form>
  );
}
