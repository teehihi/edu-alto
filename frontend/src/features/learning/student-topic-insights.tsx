"use client";

import Link from "next/link";
import { ArrowUpRight, ChevronDown, Sparkles } from "lucide-react";
import { useEffect, useRef, useState } from "react";
import { useAuthSession } from "@/lib/auth-session";
import { cn } from "@/lib/cn";
import {
  fetchTopicAdviceAvailability,
  requestTopicAdvice,
  type StudentTopicAdvice,
  type StudentTopicInsight,
} from "@/lib/student-analytics-client";

const labels = {
  STRENGTH: "bg-emerald-50 text-emerald-800",
  WEAKNESS: "bg-amber-50 text-amber-900",
  DEVELOPING: "bg-blue-50 text-blue-800",
  INSUFFICIENT_DATA: "bg-slate-100 text-slate-600",
};

type TopicLearningTarget = StudentTopicInsight & {
  lessonId?: string | null;
  lessonTitle?: string | null;
  canAccessLesson?: boolean;
};

function OptionalAdvice() {
  const { getAccessToken } = useAuthSession();
  const [available, setAvailable] = useState(false);
  const [pending, setPending] = useState(false);
  const [result, setResult] = useState<StudentTopicAdvice | null>(null);
  const [error, setError] = useState(false);
  const request = useRef<AbortController | null>(null);

  useEffect(() => {
    const controller = new AbortController();
    const { signal } = controller;
    async function check() {
      try {
        const token = await getAccessToken();
        if (!token || signal.aborted) return;
        const response = await fetchTopicAdviceAvailability(token, signal);
        if (!signal.aborted) setAvailable(response.available);
      } catch {
        // Optional interpretation never blocks the learner's evidence.
      }
    }
    void check();
    return () => {
      controller.abort();
      request.current?.abort();
    };
  }, [getAccessToken]);

  async function suggest() {
    if (pending) return;
    const controller = new AbortController();
    request.current = controller;
    setPending(true);
    setError(false);
    try {
      const token = await getAccessToken();
      if (!token || controller.signal.aborted) throw new Error();
      const advice = await requestTopicAdvice(token, controller.signal);
      if (!controller.signal.aborted) setResult(advice);
    } catch {
      if (!controller.signal.aborted) setError(true);
    } finally {
      if (!controller.signal.aborted) setPending(false);
    }
  }

  if (!available) return null;
  return (
    <div className="mt-4 rounded-xl bg-[#f5fbf9] p-4">
      {result ? (
        <div role="status">
          <p className="text-sm font-semibold text-emerald-900">
            {result.generated ? "Gợi ý từ AI" : "Gợi ý ôn tập cơ bản · AI tạm thời chưa khả dụng"}
          </p>
          <p className="mt-1 whitespace-pre-line break-words text-sm leading-6 text-slate-700">
            {result.advice}
          </p>
        </div>
      ) : (
        <div className="flex flex-wrap items-center justify-between gap-3">
          <p className="max-w-xl text-xs leading-5 text-slate-600">
            Khi bạn chọn nhận gợi ý, AI chỉ nhận số liệu tổng hợp của tối đa 8 chủ đề đủ dữ liệu.
            Tên, bài làm và nội dung ghi chú được giữ riêng.
          </p>
          <button
            type="button"
            onClick={() => void suggest()}
            disabled={pending}
            className="focus-ring inline-flex min-h-10 shrink-0 items-center gap-2 rounded-lg bg-[#087a5b] px-4 text-sm font-semibold text-white hover:bg-[#06644b] disabled:opacity-60"
          >
            <Sparkles aria-hidden="true" className="size-4" />
            {pending ? "Đang lấy gợi ý…" : "Nhận gợi ý từ AI"}
          </button>
          {error && (
            <span role="alert" className="text-xs text-rose-700">
              Chưa tải được gợi ý. Bạn vẫn có thể xem số liệu ở trên.
            </span>
          )}
        </div>
      )}
    </div>
  );
}

export function StudentTopicInsights({ topics }: { topics: StudentTopicInsight[] }) {
  const [expanded, setExpanded] = useState(false);
  const visible = expanded ? topics : topics.slice(0, 4);

  return (
    <section className="portal-card" aria-labelledby="insights-title">
      <h2 id="insights-title" className="text-sm font-semibold text-heading">
        Điểm mạnh và phần cần ôn theo chủ đề
      </h2>
      <p className="mt-1 text-xs leading-5 text-muted">
        Mỗi chủ đề là một chương. Nhận xét dựa trên lần trả lời gần nhất của từng câu trong toàn bộ
        quá trình học và chỉ dùng để tự ôn tập.
      </p>
      <div className="mt-4 grid gap-2">
        {visible.map((topic, index) => (
          <TopicInsightRow key={topic.sectionId} topic={topic} index={index} />
        ))}
      </div>
      {topics.length > 4 && (
        <button
          type="button"
          className="focus-ring mt-3 inline-flex min-h-9 items-center gap-1 text-sm font-medium text-emerald-800"
          aria-expanded={expanded}
          onClick={() => setExpanded((value) => !value)}
        >
          {expanded ? "Thu gọn" : `Xem tất cả ${topics.length} chủ đề`}
          <ChevronDown aria-hidden="true" className={cn("size-4", expanded && "rotate-180")} />
        </button>
      )}
      <details className="mt-3 text-xs leading-5 text-muted">
        <summary className="focus-ring w-fit cursor-pointer font-medium">Cách tính</summary>
        <p className="mt-1">
          Từ 80% câu đúng là điểm mạnh. Từ 50% trở xuống là phần cần củng cố. Các kết quả còn lại
          đang hình thành. Số ngày hoạt động và tiến độ chỉ bổ sung bối cảnh. Nhận xét và gợi ý
          không ảnh hưởng điểm hay chứng chỉ.
        </p>
      </details>
      {topics.some((topic) => topic.distinctQuestions >= 3) && <OptionalAdvice />}
    </section>
  );
}

function TopicInsightRow({ topic, index }: { topic: StudentTopicInsight; index: number }) {
  const target = topic as TopicLearningTarget;
  const canContinuePractice = Boolean(target.lessonId && target.canAccessLesson === true);
  const actionHref = canContinuePractice
    ? `/learning/lessons/${encodeURIComponent(target.lessonId as string)}`
    : `/learning/courses/${encodeURIComponent(topic.courseId)}`;
  const actionLabel = canContinuePractice ? "Tiếp tục luyện tập" : "Mở khóa học";
  const missingQuestions = Math.max(0, 3 - topic.distinctQuestions);

  return (
    <article className="min-w-0 rounded-xl border border-slate-200 p-3 sm:p-4">
      <div className="flex flex-col gap-3 sm:flex-row sm:items-start sm:justify-between">
        <div className="min-w-0 flex-1">
          <div className="flex flex-wrap items-start justify-between gap-2">
            <h3 className="min-w-0 break-words text-sm font-semibold text-heading">
              Chủ đề {index + 1} · {topic.topic}
            </h3>
            <span
              className={cn("rounded-full px-2.5 py-1 text-xs font-semibold", labels[topic.status])}
            >
              {topic.statusLabel}
            </span>
          </div>
          <p className="mt-1 break-words text-xs text-muted">{topic.courseTitle}</p>
          <div className="mt-3 flex flex-wrap gap-x-4 gap-y-1 text-xs leading-5 text-muted">
            <span>
              Đã học {topic.completedLessons}/{topic.lessonCount} bài
            </span>
            <span>Đã trả lời {Math.min(topic.distinctQuestions, 3)}/3 câu khác nhau</span>
          </div>
          {topic.status === "INSUFFICIENT_DATA" ? (
            <p className="mt-2 text-sm font-medium text-slate-800">
              Cần trả lời ít nhất 3 câu khác nhau để nhận xét (còn thiếu {missingQuestions} câu).
            </p>
          ) : (
            <>
              <p className="mt-2 text-sm font-medium text-slate-800">
                Đúng {topic.latestCorrectAnswers}/{topic.distinctQuestions} câu ở lần trả lời gần
                nhất
              </p>
              <p className="mt-1 text-sm leading-5 text-slate-700">{topic.evidenceSummary}</p>
            </>
          )}
          <p className="mt-1 text-xs leading-5 text-muted">
            {topic.correctAnswers} lượt đúng · {topic.incorrectAnswers} lượt sai · {topic.attempts}{" "}
            lần làm bài · {topic.activeDays} ngày có hoạt động
          </p>
        </div>
        <Link
          href={actionHref}
          className="focus-ring inline-flex min-h-9 shrink-0 items-center justify-center gap-1 self-start rounded-lg border border-emerald-200 px-3 text-xs font-semibold text-emerald-800 hover:bg-emerald-50"
          aria-label={`${actionLabel}: ${topic.topic}`}
        >
          {actionLabel}
          <ArrowUpRight className="size-3.5" aria-hidden="true" />
        </Link>
      </div>
    </article>
  );
}
