import { act, render, screen, waitFor } from "@testing-library/react";
import { useState } from "react";
import userEvent from "@testing-library/user-event";
import { AuthSessionProvider, useAuthSession } from "@/lib/auth-session";
import { apiRequest } from "@/lib/api";
import { getBrowserQueryClient } from "@/lib/query-provider";

const activeUser = {
  id: "8a846b8b-7e11-4a0e-85d8-45e080e942e7",
  fullName: "Nguyen Van A",
  email: "student@example.com",
  status: "ACTIVE",
  roles: ["STUDENT"],
  emailVerifiedAt: "2026-09-17T00:00:00Z",
  createdAt: "2026-09-17T00:00:00Z",
  updatedAt: "2026-09-17T00:00:00Z",
};

function Probe() {
  const { isLoading, user, reloadCurrentUser, logout, refreshSession, getAccessToken } =
    useAuthSession();
  const [token, setToken] = useState<string | null>(null);

  return (
    <div>
      <span data-testid="loading">{String(isLoading)}</span>
      <span data-testid="name">{user?.fullName ?? "Chưa đăng nhập"}</span>
      <span data-testid="token">{token}</span>
      <button type="button" onClick={() => void reloadCurrentUser()}>
        Tải lại
      </button>
      <button type="button" onClick={() => void logout()}>
        Đăng xuất
      </button>
      <button
        type="button"
        onClick={async () => {
          await refreshSession();
          setToken(await getAccessToken());
        }}
      >
        Làm mới token
      </button>
    </div>
  );
}

describe("AuthSessionProvider", () => {
  beforeEach(() => {
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
  });

  it("restores session via refresh cookie on mount, then handles 401 + retry on reloadCurrentUser", async () => {
    const fetchMock = vi
      .fn()
      // 1st call: POST /auth/refresh on mount (cookie sent automatically by browser)
      .mockResolvedValueOnce(
        jsonResponse(200, {
          success: true,
          data: {
            tokenType: "Bearer",
            accessToken: "restored-access-token",
            expiresInSeconds: 900,
            user: activeUser,
          },
          meta: null,
        }),
      )
      // 2nd call: GET /me — returns 401 (access token expired)
      .mockResolvedValueOnce(
        jsonResponse(401, {
          success: false,
          error: { code: "UNAUTHORIZED", message: "Phiên đăng nhập không hợp lệ", details: [] },
        }),
      )
      // 3rd call: POST /auth/refresh — rotation via cookie
      .mockResolvedValueOnce(
        jsonResponse(200, {
          success: true,
          data: {
            tokenType: "Bearer",
            accessToken: "new-access-token",
            expiresInSeconds: 900,
            user: activeUser,
          },
          meta: null,
        }),
      )
      // 4th call: GET /me — success with new name
      .mockResolvedValueOnce(
        jsonResponse(200, {
          success: true,
          data: { ...activeUser, fullName: "Nguyen Van B" },
          meta: null,
        }),
      );
    vi.stubGlobal("fetch", fetchMock);

    render(
      <AuthSessionProvider>
        <Probe />
      </AuthSessionProvider>,
    );

    // Wait for mount refresh to complete
    await waitFor(() => expect(screen.getByTestId("loading")).toHaveTextContent("false"));
    expect(screen.getByTestId("name")).toHaveTextContent("Nguyen Van A");

    // Click reload — triggers 401 → refresh → retry
    await userEvent.click(screen.getByRole("button", { name: "Tải lại" }));

    await waitFor(() => expect(screen.getByTestId("name")).toHaveTextContent("Nguyen Van B"));

    // Verify: mount refresh call has no body (cookie-based)
    expect(fetchMock).toHaveBeenNthCalledWith(
      1,
      "http://localhost:8080/api/v1/auth/refresh",
      expect.objectContaining({
        method: "POST",
        credentials: "include",
      }),
    );

    // Verify: no localStorage was used
    expect(window.localStorage.getItem("edualto.auth.session")).toBeNull();
  });

  it("shows unauthenticated state when refresh cookie is missing (no session)", async () => {
    const fetchMock = vi
      .fn()
      // POST /auth/refresh fails — no cookie
      .mockResolvedValueOnce(
        jsonResponse(401, {
          success: false,
          error: { code: "UNAUTHORIZED", message: "Phiên đăng nhập không hợp lệ", details: [] },
        }),
      );
    vi.stubGlobal("fetch", fetchMock);

    render(
      <AuthSessionProvider>
        <Probe />
      </AuthSessionProvider>,
    );

    await waitFor(() => expect(screen.getByTestId("loading")).toHaveTextContent("false"));
    expect(screen.getByTestId("name")).toHaveTextContent("Chưa đăng nhập");
  });

  it("uses the rotated token immediately within the same callback", async () => {
    vi.stubGlobal(
      "fetch",
      vi
        .fn()
        .mockResolvedValueOnce(tokenResponse("old-token"))
        .mockResolvedValueOnce(tokenResponse("new-token")),
    );
    render(
      <AuthSessionProvider>
        <Probe />
      </AuthSessionProvider>,
    );
    await waitFor(() => expect(screen.getByTestId("loading")).toHaveTextContent("false"));
    await userEvent.click(screen.getByRole("button", { name: "Làm mới token" }));
    await waitFor(() => expect(screen.getByTestId("token")).toHaveTextContent("new-token"));
  });

  it("keeps the active session when refresh is temporarily unavailable", async () => {
    const fetchMock = vi
      .fn()
      .mockResolvedValueOnce(tokenResponse("active-token"))
      .mockRejectedValueOnce(new TypeError("Failed to fetch"));
    vi.stubGlobal("fetch", fetchMock);

    render(
      <AuthSessionProvider>
        <Probe />
      </AuthSessionProvider>,
    );
    await waitFor(() => expect(screen.getByTestId("loading")).toHaveTextContent("false"));

    await userEvent.click(screen.getByRole("button", { name: "Làm mới token" }));

    await waitFor(() => expect(screen.getByTestId("name")).toHaveTextContent("Nguyen Van A"));
    expect(screen.getByTestId("token")).toHaveTextContent("active-token");
  });

  it("clears the session when the refresh cookie is rejected", async () => {
    const fetchMock = vi
      .fn()
      .mockResolvedValueOnce(tokenResponse("active-token"))
      .mockResolvedValueOnce(
        jsonResponse(401, {
          success: false,
          error: {
            code: "INVALID_REFRESH_TOKEN",
            message: "Phiên đăng nhập không hợp lệ",
            details: [],
          },
        }),
      );
    vi.stubGlobal("fetch", fetchMock);

    render(
      <AuthSessionProvider>
        <Probe />
      </AuthSessionProvider>,
    );
    await waitFor(() => expect(screen.getByTestId("loading")).toHaveTextContent("false"));

    await userEvent.click(screen.getByRole("button", { name: "Làm mới token" }));

    await waitFor(() => expect(screen.getByTestId("name")).toHaveTextContent("Chưa đăng nhập"));
  });

  it("does not restore a session when an in-flight refresh finishes after logout", async () => {
    let resolveRefresh!: (response: Response) => void;
    const refresh = new Promise<Response>((resolve) => {
      resolveRefresh = resolve;
    });
    const fetchMock = vi
      .fn()
      .mockReturnValueOnce(refresh)
      .mockResolvedValueOnce(jsonResponse(200, { success: true, data: {} }));
    vi.stubGlobal("fetch", fetchMock);
    render(
      <AuthSessionProvider>
        <Probe />
      </AuthSessionProvider>,
    );
    await userEvent.click(screen.getByRole("button", { name: "Đăng xuất" }));
    await act(async () => {
      resolveRefresh(tokenResponse("late-token"));
    });
    await waitFor(() => expect(screen.getByTestId("loading")).toHaveTextContent("false"));
    expect(screen.getByTestId("name")).toHaveTextContent("Chưa đăng nhập");
    expect(fetchMock).toHaveBeenLastCalledWith(
      "http://localhost:8080/api/v1/auth/logout",
      expect.objectContaining({ method: "POST" }),
    );
  });

  it("serializes cross-tab refresh calls through navigator.locks when BroadcastChannel is unavailable", async () => {
    let lockTail = Promise.resolve();
    const requestMock = vi.fn(
      (_name: string, callback: () => Promise<unknown>) =>
        new Promise((resolve, reject) => {
          lockTail = lockTail
            .then(() => callback())
            .then(resolve, reject)
            .catch(() => undefined);
        }),
    );
    vi.stubGlobal("BroadcastChannel", undefined);
    Object.defineProperty(navigator, "locks", {
      configurable: true,
      value: { request: requestMock },
    });

    let inFlightRefresh = 0;
    let maxConcurrentRefresh = 0;
    let callCount = 0;
    const fetchMock = vi.fn(async () => {
      inFlightRefresh++;
      maxConcurrentRefresh = Math.max(maxConcurrentRefresh, inFlightRefresh);
      await new Promise((resolve) => setTimeout(resolve, 15));
      inFlightRefresh--;
      callCount++;
      return tokenResponse(`rotated-token-${callCount}`);
    });
    vi.stubGlobal("fetch", fetchMock);

    try {
      render(
        <>
          <AuthSessionProvider>
            <Probe />
          </AuthSessionProvider>
          <AuthSessionProvider>
            <Probe />
          </AuthSessionProvider>
        </>,
      );

      await waitFor(() =>
        expect(screen.getAllByTestId("loading").every((node) => node.textContent === "false")).toBe(
          true,
        ),
      );

      // Same-tab providers share one refresh promise; the lock remains available for truly
      // separate tabs while this avoids rotating the same httpOnly cookie twice.
      expect(requestMock).toHaveBeenCalledTimes(1);
      expect(requestMock).toHaveBeenNthCalledWith(1, "edualto.auth.refresh", expect.any(Function));
      expect(fetchMock).toHaveBeenCalledTimes(1);
      expect(maxConcurrentRefresh).toBe(1);
    } finally {
      Reflect.deleteProperty(navigator, "locks");
    }
  });

  it("shares refreshed session and logout state across tabs when BroadcastChannel is available", async () => {
    class MockBroadcastChannel {
      private static channels = new Map<string, Set<MockBroadcastChannel>>();
      private readonly name: string;
      onmessage: ((event: MessageEvent) => void) | null = null;

      constructor(name: string) {
        this.name = name;
        const peers = MockBroadcastChannel.channels.get(name) ?? new Set();
        peers.add(this);
        MockBroadcastChannel.channels.set(name, peers);
      }

      postMessage(data: unknown) {
        const peers = MockBroadcastChannel.channels.get(this.name);
        if (!peers) return;
        for (const peer of peers) {
          if (peer !== this && peer.onmessage) {
            peer.onmessage(new MessageEvent("message", { data }));
          }
        }
      }

      close() {
        MockBroadcastChannel.channels.get(this.name)?.delete(this);
      }
    }

    let lockTail = Promise.resolve();
    const requestMock = vi.fn(
      (_name: string, callback: () => Promise<unknown>) =>
        new Promise((resolve, reject) => {
          lockTail = lockTail
            .then(() => callback())
            .then(resolve, reject)
            .catch(() => undefined);
        }),
    );
    vi.stubGlobal("BroadcastChannel", MockBroadcastChannel);
    Object.defineProperty(navigator, "locks", {
      configurable: true,
      value: { request: requestMock },
    });

    const fetchMock = vi
      .fn()
      .mockImplementationOnce(async () => {
        await new Promise((resolve) => setTimeout(resolve, 10));
        return tokenResponse("shared-token");
      })
      .mockResolvedValueOnce(jsonResponse(200, { success: true, data: {} }));
    vi.stubGlobal("fetch", fetchMock);

    try {
      render(
        <>
          <AuthSessionProvider>
            <Probe />
          </AuthSessionProvider>
          <AuthSessionProvider>
            <Probe />
          </AuthSessionProvider>
        </>,
      );

      await waitFor(() =>
        expect(screen.getAllByTestId("loading").every((node) => node.textContent === "false")).toBe(
          true,
        ),
      );
      expect(screen.getAllByTestId("name").map((n) => n.textContent)).toEqual([
        "Nguyen Van A",
        "Nguyen Van A",
      ]);
      expect(fetchMock).toHaveBeenCalledTimes(1);

      await userEvent.click(screen.getAllByRole("button", { name: "Đăng xuất" })[0]);
      await waitFor(() =>
        expect(screen.getAllByTestId("name").map((n) => n.textContent)).toEqual([
          "Chưa đăng nhập",
          "Chưa đăng nhập",
        ]),
      );
    } finally {
      Reflect.deleteProperty(navigator, "locks");
    }
  });

  it.each([403, 503])(
    "holds the route on bootstrap %i and retries without writing a token to storage",
    async (status) => {
      const storage = vi.spyOn(Storage.prototype, "setItem");
      vi.stubGlobal("BroadcastChannel", undefined);
      vi.stubGlobal(
        "fetch",
        vi
          .fn()
          .mockResolvedValueOnce(jsonResponse(status, {}))
          .mockResolvedValueOnce(tokenResponse("private-access")),
      );
      render(
        <AuthSessionProvider>
          <Probe />
        </AuthSessionProvider>,
      );
      await screen.findByText(/Chưa thể kết nối để làm mới phiên/);
      expect(screen.getByTestId("loading")).toHaveTextContent("true");
      await userEvent.click(screen.getByRole("button", { name: "Thử lại" }));
      await waitFor(() => expect(screen.getByTestId("name")).toHaveTextContent("Nguyen Van A"));
      expect(screen.getByTestId("loading")).toHaveTextContent("false");
      expect(storage).not.toHaveBeenCalled();
    },
  );

  it("releases a stalled refresh so bootstrap can be retried without signing out", async () => {
    const fetchMock = vi
      .fn()
      .mockImplementationOnce(
        (_url: string, { signal }: RequestInit) =>
          new Promise<Response>((_resolve, reject) => {
            signal?.addEventListener(
              "abort",
              () => reject(new DOMException("Timeout", "AbortError")),
              { once: true },
            );
          }),
      )
      .mockResolvedValueOnce(tokenResponse("recovered"));
    vi.stubGlobal("fetch", fetchMock);
    vi.useFakeTimers();
    try {
      render(
        <AuthSessionProvider>
          <Probe />
        </AuthSessionProvider>,
      );
      await act(async () => {
        await vi.advanceTimersByTimeAsync(15_000);
      });
      expect(screen.getByTestId("loading")).toHaveTextContent("true");
      expect(screen.getByRole("button", { name: "Thử lại" })).toBeVisible();
    } finally {
      vi.useRealTimers();
    }
    await userEvent.click(screen.getByRole("button", { name: "Thử lại" }));
    expect(await screen.findByText("Nguyen Van A")).toBeVisible();
    expect(fetchMock).toHaveBeenCalledTimes(2);
  });

  it("coordinates concurrent 401s and refuses to replay an unrelated token", async () => {
    let refreshes = 0;
    const fetchMock = vi.fn(async (url: string, options: RequestInit) => {
      if (url.endsWith("/auth/refresh")) {
        refreshes++;
        return tokenResponse(refreshes === 1 ? "expired" : "renewed");
      }
      const bearer = new Headers(options.headers).get("Authorization");
      return bearer === "Bearer renewed"
        ? jsonResponse(200, { success: true, data: "ok" })
        : jsonResponse(401, {});
    });
    vi.stubGlobal("fetch", fetchMock);
    render(
      <AuthSessionProvider>
        <Probe />
      </AuthSessionProvider>,
    );
    await waitFor(() => expect(screen.getByTestId("loading")).toHaveTextContent("false"));
    await act(async () => {
      const calls = Array.from({ length: 8 }, () => apiRequest("/me", { accessToken: "expired" }));
      expect(await Promise.all(calls)).toEqual(Array(8).fill("ok"));
      await expect(apiRequest("/me", { accessToken: "unrelated" })).rejects.toMatchObject({
        status: 401,
      });
    });
    expect(refreshes).toBe(2);
    expect(fetchMock).toHaveBeenCalledTimes(19);
  });

  it.each([403, 429, 503])(
    "reports a temporary refresh failure on %i without replaying or signing out",
    async (status) => {
      const fetchMock = vi
        .fn()
        .mockResolvedValueOnce(tokenResponse("expired"))
        .mockResolvedValueOnce(jsonResponse(401, {}))
        .mockResolvedValueOnce(jsonResponse(status, {}))
        .mockResolvedValueOnce(tokenResponse("reconnected"));
      vi.stubGlobal("fetch", fetchMock);
      render(
        <AuthSessionProvider>
          <Probe />
        </AuthSessionProvider>,
      );
      await screen.findByText("Nguyen Van A");
      await act(async () => {
        await expect(apiRequest("/me", { accessToken: "expired" })).rejects.toMatchObject({
          status: 503,
          code: "SESSION_REFRESH_UNAVAILABLE",
        });
      });
      expect(fetchMock).toHaveBeenCalledTimes(3);
      expect(screen.getByTestId("name")).toHaveTextContent("Nguyen Van A");
      expect(screen.getByRole("button", { name: "Thử lại" })).toBeVisible();
      await act(async () => {
        window.dispatchEvent(new Event("online"));
      });
      await waitFor(() => expect(screen.queryByRole("status")).toBeNull());
      expect(fetchMock).toHaveBeenCalledTimes(4);
      expect(screen.getByTestId("name")).toHaveTextContent("Nguyen Van A");
    },
  );

  it("never retries a write under an account that replaced the rejected session", async () => {
    const other = { ...activeUser, id: "other", fullName: "Other student" };
    const fetchMock = vi
      .fn()
      .mockResolvedValueOnce(tokenResponse("first-user"))
      .mockResolvedValueOnce(jsonResponse(401, {}))
      .mockResolvedValueOnce(
        jsonResponse(200, {
          success: true,
          data: {
            tokenType: "Bearer",
            accessToken: "second-user",
            expiresInSeconds: 900,
            user: other,
          },
          meta: null,
        }),
      );
    vi.stubGlobal("fetch", fetchMock);
    render(
      <AuthSessionProvider>
        <Probe />
      </AuthSessionProvider>,
    );
    await screen.findByText("Nguyen Van A");
    await act(async () => {
      await expect(
        apiRequest("/lessons/example/complete", {
          method: "POST",
          accessToken: "first-user",
        }),
      ).rejects.toMatchObject({ status: 401 });
    });
    expect(fetchMock).toHaveBeenCalledTimes(3);
    expect(screen.getByTestId("name")).toHaveTextContent("Other student");
  });

  it("clears the React Query cache on logout", async () => {
    const fetchMock = vi
      .fn()
      .mockResolvedValueOnce(tokenResponse("active-token"))
      .mockResolvedValueOnce(jsonResponse(200, { success: true, data: {} }));
    vi.stubGlobal("fetch", fetchMock);

    const queryClient = getBrowserQueryClient();
    queryClient.setQueryData(["learning", "enrollments", activeUser.id], [{ id: "en-1" }]);
    expect(queryClient.getQueryCache().getAll()).toHaveLength(1);

    render(
      <AuthSessionProvider>
        <Probe />
      </AuthSessionProvider>,
    );

    await waitFor(() => expect(screen.getByTestId("loading")).toHaveTextContent("false"));
    await userEvent.click(screen.getByRole("button", { name: "Đăng xuất" }));

    await waitFor(() => expect(screen.getByTestId("name")).toHaveTextContent("Chưa đăng nhập"));
    expect(queryClient.getQueryCache().getAll()).toHaveLength(0);
    expect(getBrowserQueryClient().getQueryCache().getAll()).toHaveLength(0);
  });
});

function tokenResponse(accessToken: string) {
  return jsonResponse(200, {
    success: true,
    data: { tokenType: "Bearer", accessToken, expiresInSeconds: 900, user: activeUser },
    meta: null,
  });
}

function jsonResponse(status: number, body: unknown) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "Content-Type": "application/json" },
  });
}
