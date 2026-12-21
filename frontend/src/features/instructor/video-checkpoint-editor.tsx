"use client";

import { CircleHelp, Plus, Trash2, X } from "lucide-react";
import { useEffect, useRef, useState, type FormEvent } from "react";
import { Button } from "@/components/ui/button";
import { ApiClientError } from "@/lib/api";
import { useAuthSession } from "@/lib/auth-session";
import {
  fetchInstructorCheckpoints,
  saveInstructorCheckpoints,
  type InstructorVideoCheckpoint,
} from "@/lib/instructor-video-checkpoints";
import type { Lesson } from "@/types/course-structure";

type Draft = Omit<InstructorVideoCheckpoint, "atSecond"> & { key: number; time: string };
type Props = {
  courseId: string;
  lesson: Pick<Lesson, "id" | "title" | "videoDurationSeconds">;
  onClose: (saved: boolean) => void;
  embedded?: boolean;
};

function timestamp(second: number) {
  return `${String(Math.floor(second / 60)).padStart(2, "0")}:${String(second % 60).padStart(2, "0")}`;
}

function parseTimestamp(value: string): number | null {
  const input = value.trim();
  const match = /^(?:(\d{1,5}):(\d{1,2})|(\d{1,6}))$/.exec(input);
  if (!match) return null;
  if (match[3]) return Number(match[3]);
  const seconds = Number(match[2]);
  if (seconds > 59) return null;
  return Number(match[1]) * 60 + seconds;
}

function timeError(row: Draft, rows: Draft[], duration: number | null, index: number) {
  const atSecond = parseTimestamp(row.time);
  if (atSecond === null || !row.time.trim())
    return "Nhập theo dạng phút:giây (ví dụ 01:30) hoặc số giây.";
  if (atSecond < 1) return "Mốc phải lớn hơn 00:00.";
  if (atSecond > 86400) return "Mốc không được vượt quá 24 giờ.";
  if (duration && atSecond >= duration) return "Mốc phải nằm trước khi video kết thúc.";
  if (
    rows.some((item, itemIndex) => itemIndex !== index && parseTimestamp(item.time) === atSecond)
  ) {
    return "trùng mốc thời gian với một câu hỏi khác.";
  }
  return "";
}

function validate(rows: Draft[], duration: number | null) {
  const checkpoints: InstructorVideoCheckpoint[] = [];
  const times = new Set<number>();
  for (const [index, row] of rows.entries()) {
    const label = `Câu ${index + 1}`;
    const atSecond = parseTimestamp(row.time) ?? -1;
    const rowError = timeError(row, rows, duration, index);
    if (rowError) {
      return {
        error: `${label}: ${rowError}`,
      };
    }
    if (times.has(atSecond)) return { error: `${label}: Mốc này trùng với một câu hỏi khác.` };
    times.add(atSecond);
    const options = row.options.map((value) => value.trim());
    if (!row.prompt.trim() || options.some((value) => !value)) {
      return { error: `Hãy nhập đủ câu hỏi và các phương án ở câu ${index + 1}.` };
    }
    if (new Set(options.map((value) => value.toLocaleLowerCase("vi"))).size !== options.length) {
      return { error: `${label} có các phương án trùng nhau.` };
    }
    if (row.correctIndex < 0 || row.correctIndex >= options.length) {
      return { error: `Hãy chọn đáp án đúng cho câu ${index + 1}.` };
    }
    checkpoints.push({
      atSecond,
      prompt: row.prompt.trim(),
      options,
      correctIndex: row.correctIndex,
    });
  }
  return { checkpoints: checkpoints.sort((a, b) => a.atSecond - b.atSecond) };
}

const field =
  "focus-ring h-10 min-w-0 w-full rounded-lg border border-slate-300 bg-white px-3 text-sm text-heading placeholder:text-slate-400";
const iconButton =
  "focus-ring inline-flex size-9 shrink-0 items-center justify-center rounded-lg text-muted hover:bg-rose-50 hover:text-rose-700 active:bg-rose-100 disabled:cursor-not-allowed disabled:opacity-40";

export function VideoCheckpointEditor({ courseId, lesson, onClose, embedded = false }: Props) {
  const { getAccessToken } = useAuthSession();
  const dialog = useRef<HTMLDialogElement>(null);
  const nextKey = useRef(0);
  const savedRows = useRef<Draft[]>([]);
  const [rows, setRows] = useState<Draft[]>([]);
  const [loaded, setLoaded] = useState(false);
  const [dirty, setDirty] = useState(false);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState("");
  const [savedNotice, setSavedNotice] = useState(false);
  const [reload, setReload] = useState(0);

  useEffect(() => {
    if (embedded) return;
    const modal = dialog.current;
    modal?.showModal();
    return () => modal?.close();
  }, [embedded]);

  useEffect(() => {
    const controller = new AbortController();
    const { signal } = controller;
    async function load() {
      try {
        const token = await getAccessToken();
        if (!token || signal.aborted) throw new Error();
        const questions = await fetchInstructorCheckpoints(courseId, lesson.id, token, signal);
        if (signal.aborted) return;
        savedRows.current = questions.map(({ atSecond, options, prompt, correctIndex }, key) => ({
          key,
          time: timestamp(atSecond),
          options,
          prompt,
          correctIndex,
        }));
        setRows(savedRows.current);
        nextKey.current = questions.length;
        setLoaded(true);
      } catch {
        if (!signal.aborted) setError("Chưa thể tải câu hỏi của video này. Hãy thử lại.");
      }
    }
    void load();
    return () => controller.abort();
  }, [courseId, lesson.id, getAccessToken, reload]);

  function change(next: Draft[]) {
    setRows(next);
    setDirty(true);
    setSavedNotice(false);
    setError("");
  }

  function patch(key: number, fields: Partial<Draft>) {
    change(rows.map((row) => (row.key === key ? { ...row, ...fields } : row)));
  }

  async function save(event?: FormEvent) {
    event?.preventDefault();
    if (!loaded || saving || !dirty) return;
    const result = validate(rows, lesson.videoDurationSeconds);
    if (!result.checkpoints) return setError(result.error);
    setSaving(true);
    setError("");
    try {
      const token = await getAccessToken();
      if (!token) throw new Error();
      await saveInstructorCheckpoints(courseId, lesson.id, result.checkpoints, token);
      if (embedded) {
        setDirty(false);
        nextKey.current = result.checkpoints.length;
        savedRows.current = result.checkpoints.map(
          ({ atSecond, options, prompt, correctIndex }, key) => ({
            key,
            time: timestamp(atSecond),
            options,
            prompt,
            correctIndex,
          }),
        );
        setRows(savedRows.current);
        setSavedNotice(true);
      } else {
        onClose(true);
      }
    } catch (reason) {
      setError(
        reason instanceof ApiClientError ? reason.message : "Chưa lưu được câu hỏi. Hãy thử lại.",
      );
    } finally {
      setSaving(false);
    }
  }

  const content = (
    <>
      <header className="flex items-start justify-between gap-3 border-b border-slate-200 px-4 py-4 sm:px-6">
        <div className="min-w-0">
          <h2
            id="video-questions-heading"
            className="flex items-center gap-2 text-lg font-semibold text-heading"
          >
            <CircleHelp className="size-5 text-primary" aria-hidden="true" /> Câu hỏi trong video
          </h2>
          <p className="mt-1 truncate text-sm text-muted">{lesson.title}</p>
        </div>
        {!embedded ? (
          <button
            type="button"
            className={iconButton}
            onClick={() => onClose(false)}
            disabled={saving}
            aria-label="Đóng"
          >
            <X className="size-5" aria-hidden="true" />
          </button>
        ) : null}
      </header>
      <div className="min-h-0 space-y-4 overflow-y-auto px-4 py-5 sm:px-6">
        <p className="text-sm leading-6 text-slate-600">
          Video sẽ tạm dừng tại mỗi mốc. Học viên có thể thử lại đến khi trả lời đúng.
          {lesson.videoDurationSeconds
            ? ` Thời lượng đã khai báo ${timestamp(lesson.videoDurationSeconds)}.`
            : ""}
        </p>
        {!loaded && !error && (
          <p role="status" className="text-sm text-muted">
            Đang tải câu hỏi…
          </p>
        )}
        {loaded && rows.length === 0 && (
          <p className="rounded-lg border border-dashed border-slate-300 p-4 text-sm text-muted">
            {dirty
              ? "Lưu danh sách trống sẽ gỡ các câu hỏi và điều kiện trả lời của bài này."
              : "Bài học chưa có câu hỏi. Video sẽ phát liên tục."}
          </p>
        )}
        {rows.map((row, index) => (
          <fieldset
            key={row.key}
            disabled={saving}
            className="min-w-0 space-y-3 rounded-xl border border-slate-200 bg-slate-50 p-3 sm:p-4"
          >
            <legend className="px-1 text-sm font-semibold text-heading">Câu {index + 1}</legend>
            <div className="flex items-start justify-between gap-2">
              <div className="min-w-0 flex-1">
                <label
                  className="text-sm font-medium text-slate-700"
                  htmlFor={`video-time-${row.key}`}
                >
                  Mốc video
                </label>
                <input
                  id={`video-time-${row.key}`}
                  className={`${field} max-w-28 tabular-nums`}
                  value={row.time}
                  placeholder="01:30"
                  inputMode="text"
                  maxLength={8}
                  onChange={(e) => patch(row.key, { time: e.target.value })}
                  onBlur={(e) => {
                    const seconds = parseTimestamp(e.target.value);
                    if (seconds !== null && seconds >= 1 && seconds <= 86400) {
                      const normalized = timestamp(seconds);
                      if (normalized !== row.time) patch(row.key, { time: normalized });
                    }
                  }}
                />
                <p className="mt-1 text-xs font-normal text-muted">
                  {lesson.videoDurationSeconds
                    ? `Thời lượng video: ${timestamp(lesson.videoDurationSeconds)}`
                    : "Nhập phút:giây, ví dụ 01:30; hoặc số giây."}
                </p>
                {timeError(row, rows, lesson.videoDurationSeconds, index) ? (
                  <p className="mt-1 text-xs font-medium text-rose-700" role="status">
                    {timeError(row, rows, lesson.videoDurationSeconds, index)}
                  </p>
                ) : null}
              </div>
              <button
                className={iconButton}
                type="button"
                aria-label={`Xóa câu ${index + 1}`}
                onClick={() => change(rows.filter((item) => item.key !== row.key))}
              >
                <Trash2 className="size-4" aria-hidden="true" />
              </button>
            </div>
            <label className="block text-sm font-medium text-slate-700">
              Nội dung câu hỏi
              <textarea
                className={`${field} mt-1.5 min-h-20 py-2 font-normal`}
                value={row.prompt}
                maxLength={500}
                rows={2}
                onChange={(e) => patch(row.key, { prompt: e.target.value })}
              />
            </label>
            <p className="text-xs text-muted">Nhập các phương án rồi chọn một đáp án đúng.</p>
            {row.options.map((option, i) => (
              <div
                key={i}
                className={`flex items-center gap-2 rounded-lg border p-1.5 transition-colors ${row.correctIndex === i ? "border-primary/40 bg-emerald-50" : "border-transparent"}`}
              >
                <label
                  htmlFor={`correct-${row.key}-${i}`}
                  className="flex min-h-10 shrink-0 cursor-pointer items-center gap-1.5 rounded-md px-1.5 text-xs font-medium text-slate-600"
                >
                  <input
                    id={`correct-${row.key}-${i}`}
                    type="radio"
                    className="focus-ring size-4 shrink-0 appearance-none rounded-full border-2 border-[#98a2b3] bg-white bg-center bg-no-repeat transition-colors checked:border-primary hover:border-primary forced-colors:appearance-auto"
                    style={{
                      backgroundImage:
                        row.correctIndex === i
                          ? "radial-gradient(circle, #20b486 0 38%, transparent 42%)"
                          : undefined,
                    }}
                    name={`correct-${row.key}`}
                    checked={row.correctIndex === i}
                    aria-label={`Chọn phương án ${i + 1} làm đáp án đúng`}
                    onChange={() => patch(row.key, { correctIndex: i })}
                  />
                  <span className={row.correctIndex === i ? "text-primary" : "text-slate-500"}>
                    {row.correctIndex === i ? "Đáp án đúng" : "Chọn đúng"}
                  </span>
                </label>
                <input
                  className={`${field} flex-1`}
                  aria-label={`Phương án ${i + 1}`}
                  placeholder={`Phương án ${i + 1}`}
                  value={option}
                  maxLength={300}
                  onChange={(e) =>
                    patch(row.key, {
                      options: row.options.map((item, j) => (j === i ? e.target.value : item)),
                    })
                  }
                />
                {row.options.length > 2 && (
                  <button
                    className={iconButton}
                    type="button"
                    aria-label={`Xóa phương án ${i + 1}`}
                    onClick={() =>
                      patch(row.key, {
                        options: row.options.filter((_, j) => i !== j),
                        correctIndex:
                          row.correctIndex === i
                            ? -1
                            : row.correctIndex > i
                              ? row.correctIndex - 1
                              : row.correctIndex,
                      })
                    }
                  >
                    <X className="size-4" aria-hidden="true" />
                  </button>
                )}
              </div>
            ))}
            {row.options.length < 6 && (
              <Button
                type="button"
                variant="ghost"
                size="sm"
                onClick={() => patch(row.key, { options: [...row.options, ""] })}
              >
                <Plus className="size-4" aria-hidden="true" /> Thêm phương án
              </Button>
            )}
          </fieldset>
        ))}
        {loaded && rows.length < 100 && (
          <Button
            type="button"
            variant="outline"
            size="sm"
            disabled={saving}
            onClick={() =>
              change([
                ...rows,
                {
                  key: nextKey.current++,
                  time: "",
                  prompt: "",
                  options: ["", ""],
                  correctIndex: -1,
                },
              ])
            }
          >
            <Plus className="size-4" aria-hidden="true" /> Thêm câu hỏi
          </Button>
        )}
      </div>
      <footer className="space-y-3 border-t border-slate-200 px-4 py-4 sm:px-6">
        {savedNotice && (
          <p role="status" className="text-sm text-emerald-800">
            Đã lưu câu hỏi trong video.
          </p>
        )}
        {error && (
          <p role="alert" className="text-sm text-rose-700">
            {error}
          </p>
        )}
        <div className="flex flex-wrap items-center justify-end gap-2">
          <Button
            type="button"
            variant="ghost"
            size="sm"
            disabled={saving || (embedded && !dirty)}
            onClick={() => {
              if (!embedded) return onClose(false);
              setRows(savedRows.current);
              setDirty(false);
              setError("");
              setSavedNotice(false);
            }}
          >
            {embedded ? "Bỏ thay đổi" : "Hủy"}
          </Button>
          {!loaded && error ? (
            <Button
              type="button"
              size="sm"
              onClick={() => {
                setError("");
                setReload((value) => value + 1);
              }}
            >
              Tải lại
            </Button>
          ) : (
            <Button
              type={embedded ? "button" : "submit"}
              size="sm"
              loading={saving}
              disabled={!loaded || !dirty}
              onClick={embedded ? () => void save() : undefined}
            >
              {saving ? "Đang lưu…" : dirty && !rows.length ? "Gỡ câu hỏi" : "Duyệt và lưu"}
            </Button>
          )}
        </div>
      </footer>
    </>
  );

  if (embedded) {
    return (
      <section
        aria-labelledby="video-questions-heading"
        className="max-w-[680px] space-y-4 rounded-xl border border-emerald-100 bg-emerald-50/30 p-4 sm:p-5"
      >
        {content}
      </section>
    );
  }

  return (
    <dialog
      ref={dialog}
      aria-labelledby="video-questions-heading"
      className="m-auto w-[min(42rem,95vw)] max-w-none overflow-hidden rounded-xl bg-white shadow-xl backdrop:bg-heading/50"
      onCancel={(event) => {
        event.preventDefault();
        if (!saving) onClose(false);
      }}
    >
      <form onSubmit={save} className="flex max-h-[90dvh] flex-col">
        {content}
      </form>
    </dialog>
  );
}
