"use client";

import { useEffect, useRef, useState } from "react";
import { X } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Skeleton } from "@/components/ui/skeleton";
import {
  fetchEarlySupportPreview,
  sendEarlySupportReminder,
  type EarlySupportPreview,
  type InstructorAtRiskStudent,
  type InstructorEarlySupport,
} from "@/lib/instructor-analytics-client";

type EarlySupportDialogProps = {
  accessToken: string;
  student: InstructorAtRiskStudent;
  onClose: () => void;
  onSupportSent: (support: InstructorEarlySupport) => void;
};

const supportStatusCopy: Record<InstructorEarlySupport["status"], string> = {
  NOT_SENT: "Chưa nhắc",
  REMINDED: "Đã nhắc",
  RETURNED: "Đã quay lại học",
};

const supportEmailCopy: Record<InstructorEarlySupport["emailStatus"], string> = {
  UNAVAILABLE: "Email chưa bật hoặc không khả dụng",
  READY: "Chưa gửi email",
  QUEUED: "Email đang xếp hàng",
  SENT: "Email đã gửi",
  FAILED: "Gửi email thất bại",
};

function formatSupportDate(value: string | null): string | null {
  if (!value) return null;
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return null;
  return date.toLocaleString("vi-VN", { dateStyle: "short", timeStyle: "short" });
}

function isCooldownActive(support: InstructorEarlySupport): boolean {
  if (!support.nextAllowedAt) return false;
  const nextAllowed = Date.parse(support.nextAllowedAt);
  return Number.isFinite(nextAllowed) && nextAllowed > Date.now();
}

export function EarlySupportDialog({
  accessToken,
  student,
  onClose,
  onSupportSent,
}: EarlySupportDialogProps) {
  const [preview, setPreview] = useState<EarlySupportPreview | null>(null);
  const [loading, setLoading] = useState(true);
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const dialogRef = useRef<HTMLDivElement>(null);
  const requestIdRef = useRef(0);

  useEffect(() => {
    dialogRef.current?.focus();
    const handleKeyDown = (event: KeyboardEvent) => {
      if (event.key === "Escape" && !submitting) onClose();
    };
    window.addEventListener("keydown", handleKeyDown);
    return () => window.removeEventListener("keydown", handleKeyDown);
  }, [onClose, submitting]);

  useEffect(() => {
    const requestId = ++requestIdRef.current;
    setLoading(true);
    setPreview(null);
    setError(null);
    void fetchEarlySupportPreview(accessToken, student.courseId, student.studentId)
      .then((nextPreview) => {
        if (requestId === requestIdRef.current) setPreview(nextPreview);
      })
      .catch(() => {
        if (requestId === requestIdRef.current) {
          setError("Không thể tạo bản xem trước. Vui lòng thử lại sau.");
        }
      })
      .finally(() => {
        if (requestId === requestIdRef.current) setLoading(false);
      });
  }, [accessToken, student.courseId, student.studentId]);

  const handleSend = async () => {
    if (!preview || submitting || !preview.support.canSend) return;
    setSubmitting(true);
    setError(null);
    try {
      const support = await sendEarlySupportReminder(
        accessToken,
        student.courseId,
        student.studentId,
        preview.previewId,
      );
      setPreview((current) => (current ? { ...current, support } : current));
      onSupportSent(support);
    } catch {
      setError("Không thể gửi lời nhắc. Chưa ghi nhận trạng thái đã nhắc; vui lòng thử lại.");
    } finally {
      setSubmitting(false);
    }
  };

  const cooldownActive = preview ? isCooldownActive(preview.support) : false;

  return (
    <div
      className="fixed inset-0 z-50 flex items-end justify-center bg-slate-950/40 p-0 sm:items-center sm:p-4"
      role="presentation"
      onMouseDown={(event) => {
        if (event.target === event.currentTarget && !submitting) onClose();
      }}
    >
      <div
        ref={dialogRef}
        role="dialog"
        aria-modal="true"
        aria-labelledby="early-support-title"
        tabIndex={-1}
        className="max-h-[90vh] w-full overflow-y-auto rounded-t-2xl bg-white p-5 shadow-2xl outline-none sm:max-w-xl sm:rounded-2xl sm:p-6"
      >
        <div className="flex items-start justify-between gap-4">
          <div>
            <p className="text-xs font-semibold uppercase tracking-wide text-primary">Hỗ trợ sớm</p>
            <h2 id="early-support-title" className="mt-1 text-lg font-semibold text-heading">
              Xem trước lời nhắc cho {student.studentName}
            </h2>
            <p className="mt-1 text-sm text-muted">{student.courseTitle}</p>
          </div>
          <button
            type="button"
            onClick={onClose}
            disabled={submitting}
            aria-label="Đóng xem trước hỗ trợ"
            className="focus-ring rounded-md p-1.5 text-slate-500 hover:bg-slate-100 hover:text-slate-900 disabled:opacity-50"
          >
            <X className="size-5" aria-hidden="true" />
          </button>
        </div>

        {loading ? (
          <div className="mt-6 space-y-3" aria-label="Đang tạo bản xem trước">
            <Skeleton className="h-5 w-2/3" />
            <Skeleton className="h-28 w-full" />
          </div>
        ) : error && !preview ? (
          <div
            role="alert"
            className="mt-6 rounded-lg border border-rose-200 bg-rose-50 p-4 text-sm text-rose-800"
          >
            {error}
          </div>
        ) : preview ? (
          <div className="mt-5 space-y-4">
            <div className="rounded-lg border border-slate-200 bg-slate-50 p-4">
              <p className="text-xs font-semibold text-muted">Bài học liên quan</p>
              <p className="mt-1 text-sm font-medium text-slate-900">{preview.lessonTitle}</p>
            </div>
            <div>
              <p className="text-xs font-semibold text-slate-700">Tiêu đề</p>
              <p className="mt-1 rounded-lg border border-slate-200 px-3 py-2 text-sm text-slate-900">
                {preview.subject}
              </p>
            </div>
            <div>
              <p className="text-xs font-semibold text-slate-700">Nội dung lời nhắc</p>
              <p className="mt-1 whitespace-pre-wrap rounded-lg border border-slate-200 px-3 py-2 text-sm leading-6 text-slate-700">
                {preview.message}
              </p>
            </div>
            <div className="rounded-lg border border-slate-200 p-3 text-xs text-muted">
              <p className="font-semibold text-slate-700">
                Trạng thái: {supportStatusCopy[preview.support.status]}
              </p>
              <p className="mt-1">{supportEmailCopy[preview.support.emailStatus]}</p>
              <p className="mt-1">Mỗi khóa chỉ gửi một lời nhắc trong 7 ngày.</p>
              {preview.support.nextAllowedAt ? (
                <p className="mt-1">
                  Có thể nhắc lại sau{" "}
                  {formatSupportDate(preview.support.nextAllowedAt) ?? "thời điểm được phép"}.
                </p>
              ) : null}
            </div>
            {error ? (
              <p role="alert" className="text-sm text-rose-700">
                {error}
              </p>
            ) : null}
            <div className="flex flex-col-reverse gap-2 sm:flex-row sm:justify-end">
              <Button
                type="button"
                variant="outline"
                size="sm"
                onClick={onClose}
                disabled={submitting}
              >
                Để sau
              </Button>
              <Button
                type="button"
                size="sm"
                onClick={() => void handleSend()}
                loading={submitting}
                disabled={!preview.support.canSend}
                title={
                  preview.support.canSend
                    ? undefined
                    : cooldownActive
                      ? "Mỗi khóa chỉ gửi một lời nhắc trong 7 ngày"
                      : "Học viên hiện không cần thêm lời nhắc"
                }
              >
                {preview.support.canSend
                  ? "Duyệt và gửi lời nhắc"
                  : cooldownActive
                    ? "Chưa đến thời điểm nhắc lại"
                    : "Không cần gửi lời nhắc"}
              </Button>
            </div>
          </div>
        ) : null}
      </div>
    </div>
  );
}
