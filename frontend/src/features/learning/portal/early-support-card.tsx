"use client";

import Link from "next/link";
import { ArrowRight, Bell, BookOpenCheck, Mail } from "lucide-react";
import type { EarlySupportSuggestion } from "@/lib/student-early-support-client";

type EarlySupportCardProps = {
  loading: boolean;
  suggestion: EarlySupportSuggestion | null;
  emailOptOut: boolean | null;
  emailPreferenceError?: string | null;
  onEmailOptOutChange: (emailOptOut: boolean) => Promise<void>;
  onRetry?: () => void;
  savingEmailPreference?: boolean;
};

export function EarlySupportCard({
  loading,
  suggestion,
  emailOptOut,
  emailPreferenceError = null,
  onEmailOptOutChange,
  onRetry,
  savingEmailPreference = false,
}: EarlySupportCardProps) {
  if (loading) {
    return (
      <section
        aria-label="Đang tải hỗ trợ học tập"
        className="rounded-2xl border border-emerald-100 bg-gradient-to-r from-emerald-50/80 via-white to-white p-4 shadow-xs sm:p-5"
      >
        <div className="animate-pulse space-y-3">
          <div className="h-4 w-44 rounded bg-emerald-100" />
          <div className="h-3 w-2/3 rounded bg-slate-100" />
          <div className="h-9 w-48 rounded-xl bg-slate-100" />
        </div>
      </section>
    );
  }

  const hasSuggestion = Boolean(suggestion);
  const hasActivity = Boolean(suggestion?.hasActivity);
  const safeActionHref =
    suggestion && isInternalHref(suggestion.actionHref) ? suggestion.actionHref : null;

  return (
    <section
      id="early-support-email"
      aria-labelledby="early-support-title"
      className="rounded-2xl border border-emerald-100 bg-gradient-to-r from-emerald-50/80 via-white to-white p-4 shadow-xs sm:p-5"
    >
      <div className="flex flex-col gap-4 sm:flex-row sm:items-start sm:justify-between">
        <div className="flex min-w-0 items-start gap-3">
          <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-xl bg-emerald-100 text-primary">
            {hasSuggestion ? (
              <BookOpenCheck className="h-5 w-5" aria-hidden="true" />
            ) : (
              <Bell className="h-5 w-5" aria-hidden="true" />
            )}
          </div>
          <div className="min-w-0">
            <h2 id="early-support-title" className="text-sm font-bold text-heading">
              {hasSuggestion
                ? hasActivity
                  ? "Gợi ý tiếp tục học"
                  : "Bắt đầu bài học đầu tiên"
                : "Giữ nhịp học của bạn"}
            </h2>
            {hasSuggestion && suggestion ? (
              <>
                <p className="mt-1 text-xs leading-5 text-muted">
                  {hasActivity ? (
                    <>
                      Bạn đã hoàn thành {formatCount(suggestion.completedLessons)}/
                      {formatCount(suggestion.totalLessons)} bài trong khóa học “
                      {suggestion.courseTitle}”.
                      {suggestion.daysInactive > 0
                        ? ` Lần học gần nhất cách đây ${formatCount(suggestion.daysInactive)} ngày.`
                        : " Tiếp tục hôm nay để giữ tiến độ."}
                    </>
                  ) : (
                    <>
                      Bạn đã đăng ký khóa học “{suggestion.courseTitle}” nhưng chưa bắt đầu học.
                      <span className="block mt-0.5">
                        Lộ trình hiện có {formatCount(suggestion.totalLessons)} bài học.
                      </span>
                    </>
                  )}
                </p>
                {safeActionHref ? (
                  <Link
                    href={safeActionHref}
                    className="focus-ring mt-3 inline-flex min-h-9 items-center gap-2 rounded-xl bg-primary px-3.5 py-2 text-xs font-semibold text-white shadow-xs transition hover:bg-primary-dark active:scale-[0.98]"
                  >
                    <span>
                      {hasActivity ? "Tiếp tục" : "Bắt đầu"}: {suggestion.lessonTitle}
                    </span>
                    <ArrowRight className="h-3.5 w-3.5 shrink-0" aria-hidden="true" />
                  </Link>
                ) : (
                  <p className="mt-3 text-xs text-muted">Chưa có liên kết bài học hợp lệ để mở.</p>
                )}
              </>
            ) : (
              <p className="mt-1 text-xs leading-5 text-muted">
                Hiện chưa có gợi ý cần ưu tiên. Bạn có thể chọn nhận nhắc học nhẹ nhàng qua email.
              </p>
            )}
          </div>
        </div>

        <div className="shrink-0 rounded-xl border border-slate-200/80 bg-white/80 p-3 sm:min-w-64">
          <div className="flex items-start gap-2.5">
            <Mail className="mt-0.5 h-4 w-4 shrink-0 text-primary" aria-hidden="true" />
            <div className="min-w-0">
              <label className="flex cursor-pointer items-start gap-2 text-xs font-semibold text-heading">
                <input
                  type="checkbox"
                  checked={emailOptOut === false}
                  disabled={emailOptOut === null || savingEmailPreference}
                  onChange={(event) => {
                    const nextOptOut = !event.target.checked;
                    void onEmailOptOutChange(nextOptOut);
                  }}
                  className="mt-0.5 h-4 w-4 rounded border-slate-300 text-primary accent-primary focus:ring-2 focus:ring-primary focus:ring-offset-0"
                />
                <span>Nhận nhắc học qua email</span>
              </label>
              <p className="mt-1 pl-6 text-[11px] leading-4 text-muted">
                Nhắc khi lâu chưa học hoặc sắp tới hạn. Tắt email không tắt thông báo trong ứng
                dụng.
              </p>
              {savingEmailPreference && (
                <p className="mt-1 pl-6 text-[11px] text-primary" role="status">
                  Đang lưu…
                </p>
              )}
              {emailPreferenceError && (
                <p className="mt-1 pl-6 text-[11px] text-red-600" role="alert">
                  {emailPreferenceError}
                </p>
              )}
            </div>
          </div>
        </div>
      </div>

      {emailOptOut === null && onRetry && (
        <div className="mt-3 flex flex-wrap items-center gap-2 border-t border-emerald-100 pt-3 text-xs text-muted">
          <span>Chưa tải được cài đặt nhắc học.</span>
          <button
            type="button"
            onClick={onRetry}
            className="focus-ring rounded-lg px-2 py-1 font-semibold text-primary hover:bg-emerald-50"
          >
            Thử lại
          </button>
        </div>
      )}
    </section>
  );
}

function isInternalHref(value: unknown): value is string {
  return (
    typeof value === "string" &&
    value.startsWith("/") &&
    !value.startsWith("//") &&
    Array.from(value).every((character) => {
      const code = character.charCodeAt(0);
      return code >= 32 && code !== 127 && character !== "\\";
    })
  );
}

function formatCount(value: number): string {
  return Number.isFinite(value) && value >= 0 ? String(Math.floor(value)) : "0";
}
