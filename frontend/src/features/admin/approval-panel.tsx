"use client";

import { useCallback, useEffect, useState } from "react";
import { Button } from "@/components/ui/button";
import { useAuth } from "@/features/auth/auth-client";
import { ApiClientError, apiRequest } from "@/lib/api";

type ApprovalItem = {
  id: string;
  name?: string;
  email?: string;
  expertise?: string;
  title?: string;
  description?: string;
  instructorId?: string;
};

export function ApprovalPanel({
  kind,
  onReviewed,
}: {
  kind: "instructors" | "courses";
  onReviewed?: () => Promise<void>;
}) {
  const { getAccessToken } = useAuth();
  const [items, setItems] = useState<ApprovalItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const load = useCallback(async () => {
    try {
      const token = await getAccessToken();
      if (!token) return;
      setItems(
        await apiRequest<ApprovalItem[]>(`/admin/approvals/${kind}`, { accessToken: token }),
      );
      setError(null);
    } catch (cause) {
      setError(
        cause instanceof ApiClientError ? cause.message : "Không thể tải danh sách chờ duyệt.",
      );
    } finally {
      setLoading(false);
    }
  }, [getAccessToken, kind]);
  useEffect(() => {
    const timer = window.setTimeout(() => void load(), 0);
    return () => window.clearTimeout(timer);
  }, [load]);
  async function review(id: string, action: "approve" | "reject") {
    setBusy(id);
    try {
      const token = await getAccessToken();
      if (!token) throw new Error();
      await apiRequest<void>(`/admin/approvals/${kind}/${id}/${action}`, {
        method: "POST",
        accessToken: token,
      });
      await Promise.all([load(), onReviewed?.()]);
    } catch (cause) {
      setError(
        cause instanceof ApiClientError
          ? cause.message
          : "Không thể xử lý yêu cầu. Vui lòng thử lại.",
      );
    } finally {
      setBusy(null);
    }
  }
  return (
    <section
      className="rounded-2xl border border-slate-200 bg-white p-5 shadow-xs"
      aria-labelledby={`approval-${kind}`}
    >
      <h3 id={`approval-${kind}`} className="text-lg font-semibold text-heading">
        {kind === "courses" ? "Khóa học chờ duyệt" : "Giảng viên chờ duyệt"}
      </h3>
      {error ? (
        <p role="alert" className="mt-3 text-sm text-red-700">
          {error}
        </p>
      ) : null}
      {loading ? <p className="mt-3 text-sm text-muted">Đang tải...</p> : null}
      {!loading && items.length === 0 ? (
        <p className="mt-3 text-sm text-muted">Không có yêu cầu chờ duyệt.</p>
      ) : null}
      <ul className="mt-3 divide-y divide-slate-100">
        {items.map((item) => (
          <li key={item.id} className="flex flex-wrap items-center justify-between gap-3 py-3">
            <div className="min-w-0">
              <p className="font-medium text-heading">{item.name ?? item.title}</p>
              <p className="text-sm text-muted">
                {item.email ?? `Mã giảng viên: ${item.instructorId}`}
              </p>
              {item.expertise ? (
                <p className="text-sm text-muted">Chuyên môn: {item.expertise}</p>
              ) : null}
              {item.description ? (
                <p className="mt-1 whitespace-pre-wrap text-sm text-muted">{item.description}</p>
              ) : null}
            </div>
            <div className="flex gap-2">
              <Button
                size="sm"
                disabled={busy !== null}
                onClick={() => void review(item.id, "approve")}
              >
                Phê duyệt
              </Button>
              <Button
                size="sm"
                variant="outline"
                disabled={busy !== null}
                onClick={() => void review(item.id, "reject")}
              >
                Từ chối
              </Button>
            </div>
          </li>
        ))}
      </ul>
    </section>
  );
}
