"use client";

import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useRef,
  useState,
  type ReactNode,
} from "react";
import { ApiClientError, setUnauthorizedAccessTokenHandler } from "@/lib/api";
import { authApi, currentUserApi } from "@/lib/auth-client";
import { clearQueryClient } from "@/lib/query-provider";
import type { AuthTokenResponse, CurrentUser, LoginRequest } from "@/types/auth";

type InMemorySession = {
  accessToken: string;
  expiresAt: number;
  user: CurrentUser;
};

type AuthSessionState = {
  user: CurrentUser | null;
  isAuthenticated: boolean;
  isLoading: boolean;
  accessToken: string | null;
  login: (request: LoginRequest) => Promise<CurrentUser>;
  logout: () => Promise<void>;
  refreshSession: () => Promise<CurrentUser | null>;
  getAccessToken: () => Promise<string | null>;
  reloadCurrentUser: () => Promise<CurrentUser | null>;
  updateUserAvatar: (avatarUrl: string | null) => void;
};

const REFRESH_SKEW_MS = 30_000;
const AUTH_REFRESH_LOCK_NAME = "edualto.auth.refresh";
const AUTH_BROADCAST_CHANNEL = "edualto.auth.session";

type AuthBroadcastMessage =
  | { type: "SESSION_SYNCED"; response: AuthTokenResponse; syncedAt: number }
  | { type: "SESSION_CLEARED"; syncedAt: number };

type RefreshResult = { response: AuthTokenResponse } | { session: InMemorySession };

let sharedRefreshPromise: Promise<RefreshResult> | null = null;

async function withRefreshLock<T>(task: () => Promise<T>): Promise<T> {
  if (typeof navigator !== "undefined" && typeof navigator.locks?.request === "function") {
    return navigator.locks.request(AUTH_REFRESH_LOCK_NAME, task);
  }
  return task();
}

function getSharedRefresh(task: () => Promise<RefreshResult>): Promise<RefreshResult> {
  if (!sharedRefreshPromise) {
    sharedRefreshPromise = task().finally(() => {
      sharedRefreshPromise = null;
    });
  }
  return sharedRefreshPromise;
}

const AuthSessionContext = createContext<AuthSessionState | null>(null);

export function AuthSessionProvider({ children }: { children: ReactNode }) {
  const [session, setSession] = useState<InMemorySession | null>(null);
  const [isLoading, setIsLoading] = useState(true);
  const [refreshUnavailable, setRefreshUnavailable] = useState(false);
  const previousTokenRef = useRef<string | null>(null);
  const mountedRef = useRef(true);
  const sessionRef = useRef<InMemorySession | null>(null);
  const sessionVersionRef = useRef(0);
  const refreshPromiseRef = useRef<Promise<InMemorySession | null> | null>(null);
  const channelRef = useRef<BroadcastChannel | null>(null);
  const lastCrossTabSyncAtRef = useRef(0);

  const clearSession = useCallback(() => {
    sessionVersionRef.current++;
    sessionRef.current = null;
    previousTokenRef.current = null;
    if (mountedRef.current) {
      setSession(null);
      setRefreshUnavailable(false);
    }
    clearQueryClient();
  }, []);

  const saveSession = useCallback(
    (response: AuthTokenResponse, issuedAt = Date.now()): InMemorySession => {
      if (sessionRef.current && sessionRef.current.user.id !== response.user.id) {
        sessionVersionRef.current++;
        previousTokenRef.current = null;
        clearQueryClient();
      } else if (sessionRef.current && sessionRef.current.accessToken !== response.accessToken) {
        // Only replay a late 401 for the preceding token of this same account.
        previousTokenRef.current = sessionRef.current.accessToken;
      }
      const nextSession: InMemorySession = {
        accessToken: response.accessToken,
        expiresAt: issuedAt + response.expiresInSeconds * 1000,
        user: response.user,
      };
      sessionRef.current = nextSession;
      if (mountedRef.current) {
        setSession(nextSession);
        setRefreshUnavailable(false);
      }
      return nextSession;
    },
    [],
  );

  useEffect(() => {
    mountedRef.current = true;
    return () => {
      mountedRef.current = false;
    };
  }, []);

  const postAuthBroadcast = useCallback((message: AuthBroadcastMessage) => {
    try {
      if (channelRef.current) {
        channelRef.current.postMessage(message);
        return;
      }

      // Only a sign-out notification may cross tabs through persistent storage.
      if (message.type === "SESSION_CLEARED") {
        const key = `${AUTH_BROADCAST_CHANNEL}.logout`;
        window.localStorage.setItem(key, String(message.syncedAt));
        window.localStorage.removeItem(key);
      }
    } catch {
      // Ignore closed channel/storage races during tab teardown.
    }
  }, []);

  const handleAuthBroadcast = useCallback(
    (message: AuthBroadcastMessage | null) => {
      if (!message || message.syncedAt <= lastCrossTabSyncAtRef.current) {
        return;
      }
      lastCrossTabSyncAtRef.current = message.syncedAt;
      if (message.type === "SESSION_SYNCED") {
        saveSession(message.response, message.syncedAt);
      } else {
        clearSession();
      }
    },
    [clearSession, saveSession],
  );

  useEffect(() => {
    let channel: BroadcastChannel | null = null;
    if (typeof BroadcastChannel !== "undefined") {
      channel = new BroadcastChannel(AUTH_BROADCAST_CHANNEL);
      channelRef.current = channel;
      channel.onmessage = (event: MessageEvent<AuthBroadcastMessage>) => {
        handleAuthBroadcast(event.data);
      };
    }

    const handleStorage = (event: StorageEvent) => {
      if (event.key === `${AUTH_BROADCAST_CHANNEL}.logout` && event.newValue) {
        const syncedAt = Number(event.newValue);
        if (Number.isFinite(syncedAt)) handleAuthBroadcast({ type: "SESSION_CLEARED", syncedAt });
      }
    };
    window.addEventListener("storage", handleStorage);

    return () => {
      if (channelRef.current === channel) {
        channelRef.current = null;
      }
      channel?.close();
      window.removeEventListener("storage", handleStorage);
    };
  }, [handleAuthBroadcast]);

  const refreshStoredSession = useCallback(async (): Promise<InMemorySession | null> => {
    if (!refreshPromiseRef.current) {
      const version = sessionVersionRef.current;
      const requestedSession = sessionRef.current;
      refreshPromiseRef.current = getSharedRefresh(() =>
        withRefreshLock(async () => {
          const syncedSession = sessionRef.current;
          if (
            syncedSession?.accessToken !== requestedSession?.accessToken &&
            syncedSession &&
            syncedSession.expiresAt > Date.now() + REFRESH_SKEW_MS
          ) {
            return { session: syncedSession };
          }
          return { response: await authApi.refresh() };
        }),
      )
        .then((result) => {
          if (!mountedRef.current || version !== sessionVersionRef.current) {
            return null;
          }
          if (
            sessionRef.current &&
            sessionRef.current.accessToken !== requestedSession?.accessToken
          ) {
            return sessionRef.current;
          }
          if ("session" in result) {
            return result.session;
          }
          const nextSession = saveSession(result.response);
          const syncedAt = Date.now();
          lastCrossTabSyncAtRef.current = syncedAt;
          postAuthBroadcast({ type: "SESSION_SYNCED", response: result.response, syncedAt });
          return nextSession;
        })
        .catch((error: unknown) => {
          if (!mountedRef.current || version !== sessionVersionRef.current) return null;
          if (sessionRef.current?.accessToken !== requestedSession?.accessToken) {
            return sessionRef.current;
          }
          if (isRefreshRejected(error)) {
            // A stale cookie in this tab must never sign out another tab that already rotated it.
            clearSession();
          } else {
            setRefreshUnavailable(true);
          }
          return null;
        })
        .finally(() => {
          refreshPromiseRef.current = null;
        });
    }

    return refreshPromiseRef.current;
  }, [clearSession, postAuthBroadcast, saveSession]);

  useEffect(() => {
    const handler = async (rejectedToken: string) => {
      const current = sessionRef.current;
      if (!current) return null;
      if (current.accessToken !== rejectedToken) {
        return previousTokenRef.current === rejectedToken ? current.accessToken : null;
      }

      const refreshed = await refreshStoredSession();
      if (!refreshed && sessionRef.current === current) {
        throw new ApiClientError(503, {
          code: "SESSION_REFRESH_UNAVAILABLE",
          message: "Chưa thể làm mới phiên đăng nhập. Vui lòng thử lại.",
          details: [],
        });
      }
      return refreshed?.user.id === current.user.id ? refreshed.accessToken : null;
    };
    setUnauthorizedAccessTokenHandler(handler);

    return () => setUnauthorizedAccessTokenHandler(null, handler);
  }, [refreshStoredSession]);

  useEffect(() => {
    void refreshStoredSession().finally(() => {
      if (mountedRef.current) setIsLoading(false);
    });
  }, [refreshStoredSession]);

  useEffect(() => {
    if (!refreshUnavailable) return;
    const retry = () => void refreshStoredSession();
    window.addEventListener("online", retry);
    return () => window.removeEventListener("online", retry);
  }, [refreshStoredSession, refreshUnavailable]);

  const getAccessToken = useCallback(async () => {
    const current = sessionRef.current;
    if (!current) {
      return null;
    }
    if (current.expiresAt > Date.now() + REFRESH_SKEW_MS) {
      return current.accessToken;
    }
    const refreshed = await refreshStoredSession();
    if (refreshed) return refreshed.user.id === current.user.id ? refreshed.accessToken : null;
    // During the expiry skew a temporarily unavailable refresh need not waste a valid JWT.
    return sessionRef.current === current && current.expiresAt > Date.now()
      ? current.accessToken
      : null;
  }, [refreshStoredSession]);

  const reloadCurrentUser = useCallback(async () => {
    const version = sessionVersionRef.current;
    const token = await getAccessToken();
    if (!token) {
      return null;
    }

    try {
      const user = await currentUserApi.getCurrentUser(token);
      setSession((current) => {
        if (!mountedRef.current || !current || version !== sessionVersionRef.current)
          return current;
        const next = { ...current, user };
        sessionRef.current = next;
        return next;
      });
      return user;
    } catch {
      return null;
    }
  }, [getAccessToken]);

  const login = useCallback(
    async (request: LoginRequest) => {
      const version = ++sessionVersionRef.current;
      await refreshPromiseRef.current;
      const response = await withRefreshLock(() => authApi.login(request));
      if (version === sessionVersionRef.current) {
        saveSession(response);
        const syncedAt = Date.now();
        lastCrossTabSyncAtRef.current = syncedAt;
        postAuthBroadcast({ type: "SESSION_SYNCED", response, syncedAt });
      }
      return response.user;
    },
    [postAuthBroadcast, saveSession],
  );

  const logout = useCallback(async () => {
    clearSession();
    const syncedAt = Date.now();
    lastCrossTabSyncAtRef.current = syncedAt;
    postAuthBroadcast({ type: "SESSION_CLEARED", syncedAt });
    try {
      await refreshPromiseRef.current;
      await withRefreshLock(() => authApi.logout());
    } catch {
      // Local cleanup is complete; logout must not expose token state through errors.
    }
  }, [clearSession, postAuthBroadcast]);

  const refreshSession = useCallback(async () => {
    const refreshed = await refreshStoredSession();
    return refreshed?.user ?? null;
  }, [refreshStoredSession]);

  const updateUserAvatar = useCallback((avatarUrl: string | null) => {
    setSession((current) => {
      if (!mountedRef.current || !current) return null;
      const next = { ...current, user: { ...current.user, avatarUrl } };
      sessionRef.current = next;
      return next;
    });
  }, []);

  const value = useMemo<AuthSessionState>(
    () => ({
      user: session?.user ?? null,
      isAuthenticated: Boolean(session),
      isLoading: isLoading || (refreshUnavailable && !session),
      accessToken: session?.accessToken ?? null,
      login,
      logout,
      refreshSession,
      getAccessToken,
      reloadCurrentUser,
      updateUserAvatar,
    }),
    [
      getAccessToken,
      isLoading,
      refreshUnavailable,
      login,
      logout,
      refreshSession,
      reloadCurrentUser,
      session,
      updateUserAvatar,
    ],
  );

  return (
    <AuthSessionContext.Provider value={value}>
      {refreshUnavailable && (
        <div
          role="status"
          className="fixed inset-x-0 bottom-4 z-50 mx-auto flex w-fit max-w-[95vw] items-center gap-3 rounded-xl border bg-white p-3 text-sm text-slate-800 shadow-lg"
        >
          Chưa thể kết nối để làm mới phiên đăng nhập.
          <button
            type="button"
            className="shrink-0 font-semibold text-primary underline"
            onClick={() => void refreshStoredSession()}
          >
            Thử lại
          </button>
        </div>
      )}
      {children}
    </AuthSessionContext.Provider>
  );
}

export function useAuthSession() {
  const context = useContext(AuthSessionContext);
  if (!context) {
    throw new Error("useAuthSession must be used inside AuthSessionProvider");
  }
  return context;
}

function isRefreshRejected(error: unknown): boolean {
  return error instanceof ApiClientError && error.status === 401;
}
