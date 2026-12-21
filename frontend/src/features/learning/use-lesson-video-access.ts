"use client";

import { useEffect, useState } from "react";
import { ApiClientError } from "@/lib/api";
import { useAuthSession } from "@/lib/auth-session";
import { fetchLessonVideoAccess, type LessonVideoAccess } from "@/lib/learning-client";

export function useLessonVideoAccess(lessonId: string) {
  const { getAccessToken } = useAuthSession();
  const [access, setAccess] = useState<LessonVideoAccess | null>(null);
  const [error, setError] = useState("");
  const [loading, setLoading] = useState(true);
  const [revision, setRevision] = useState(0);

  function renew() {
    setRevision((current) => current + 1);
  }

  useEffect(() => {
    let active = true;
    let timer: number | undefined;
    async function load() {
      setLoading(true);
      setError("");
      try {
        const token = await getAccessToken();
        if (!token || !active) throw new Error("Chưa thể xác thực để mở video. Hãy thử lại.");
        const next = await fetchLessonVideoAccess(token, lessonId);
        if (!active) return;
        if (!next.videoUrl.trim()) throw new Error("Bài học này chưa có video được tải lên.");
        setAccess(next);
        const remaining = Date.parse(next.expiresAt) - Date.now();
        if (Number.isFinite(remaining)) {
          timer = window.setTimeout(renew, Math.max(15_000, remaining - 30_000));
        }
      } catch (reason) {
        if (!active) return;
        setError(
          reason instanceof ApiClientError && reason.status === 404
            ? "Bài học này chưa có video được tải lên."
            : reason instanceof ApiClientError && reason.status === 403
              ? "Bạn cần ghi danh khóa học này để xem video."
              : reason instanceof Error
                ? reason.message
                : "Chưa thể mở video. Vui lòng thử lại.",
        );
      } finally {
        if (active) setLoading(false);
      }
    }
    void load();
    return () => {
      active = false;
      window.clearTimeout(timer);
    };
  }, [getAccessToken, lessonId, revision]);

  return { access, error, setError, loading, renew };
}
