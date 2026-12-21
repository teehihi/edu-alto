"use client";

import Link from "next/link";
import { NotebookPen } from "lucide-react";
import { useState, type FormEvent } from "react";
import { useAuthSession } from "@/lib/auth-session";
import { createLearningNote } from "@/lib/learning-client";

export function videoTimestamp(second: number) {
  return `${Math.floor(second / 60)}:${String(Math.floor(second % 60)).padStart(2, "0")}`;
}

export function VideoTimestampNote({
  lessonId,
  capture,
}: {
  lessonId: string;
  capture: () => number;
}) {
  const { getAccessToken } = useAuthSession();
  const [second, setSecond] = useState<number | null>(null);
  const [saved, setSaved] = useState<number | null>(null);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState("");

  async function save(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (second === null || saving) return;
    const form = new FormData(event.currentTarget);
    const title = String(form.get("title") ?? "").trim();
    const content = String(form.get("content") ?? "").trim();
    if (!title || !content) {
      setError("Hãy nhập tiêu đề và nội dung ghi chú.");
      return;
    }
    setSaving(true);
    setError("");
    try {
      const token = await getAccessToken();
      if (!token) throw new Error();
      await createLearningNote(token, { title, content, lessonId, videoSecond: second });
      setSaved(second);
      setSecond(null);
    } catch {
      setError("Chưa thể lưu ghi chú. Hãy thử lại.");
    } finally {
      setSaving(false);
    }
  }

  if (second === null) {
    return (
      <div className="flex flex-wrap items-center gap-x-4 gap-y-1">
        <button
          type="button"
          className="focus-ring inline-flex min-h-10 items-center gap-2 rounded-lg bg-[#e8f9f3] px-3 font-semibold text-[#087a5b] transition hover:bg-[#d4f3e8]"
          onClick={() => {
            setSecond(Math.floor(capture()));
            setSaved(null);
            setError("");
          }}
        >
          <NotebookPen aria-hidden="true" className="size-4" /> Thêm ghi chú
        </button>
        {saved !== null && (
          <span role="status" className="text-[#087a5b]">
            Đã lưu ghi chú tại {videoTimestamp(saved)}.{" "}
            <Link className="focus-ring font-semibold underline" href="/learning/notes">
              Xem ghi chú
            </Link>
          </span>
        )}
      </div>
    );
  }

  return (
    <form
      onSubmit={save}
      className="grid w-full gap-3 rounded-xl border border-slate-200 bg-slate-50 p-4"
    >
      <p className="font-semibold text-heading">Ghi chú riêng tại {videoTimestamp(second)}</p>
      <label className="grid gap-1">
        Tiêu đề
        <input
          name="title"
          required
          maxLength={120}
          className="focus-ring h-10 min-w-0 rounded-lg border bg-white px-3"
        />
      </label>
      <label className="grid gap-1">
        Nội dung
        <textarea
          name="content"
          required
          maxLength={5000}
          rows={3}
          className="focus-ring min-w-0 rounded-lg border bg-white p-3"
        />
      </label>
      <div className="flex gap-3">
        <button
          type="submit"
          disabled={saving}
          className="focus-ring rounded-lg bg-[#087a5b] px-4 py-2 font-semibold text-white hover:bg-[#06644b] disabled:opacity-60"
        >
          {saving ? "Đang lưu…" : "Lưu ghi chú"}
        </button>
        <button
          type="button"
          disabled={saving}
          className="focus-ring px-2 font-semibold"
          onClick={() => setSecond(null)}
        >
          Hủy
        </button>
      </div>
      {error && (
        <p role="alert" className="text-rose-700">
          {error}
        </p>
      )}
    </form>
  );
}
