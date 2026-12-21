import {
  apiBlobRequest,
  apiRequest,
  ApiClientError,
  setUnauthorizedAccessTokenHandler,
} from "./api";

describe("apiRequest", () => {
  afterEach(() => {
    vi.unstubAllGlobals();
    setUnauthorizedAccessTokenHandler(null);
  });

  it("returns a Vietnamese error when the network is unavailable", async () => {
    vi.stubGlobal("fetch", vi.fn().mockRejectedValue(new TypeError("Failed to fetch")));
    await expect(apiRequest("/courses")).rejects.toMatchObject({
      name: "ApiClientError",
      code: "NETWORK_ERROR",
      status: 0,
      message: "Không thể kết nối đến máy chủ. Vui lòng kiểm tra kết nối mạng hoặc thử lại sau.",
    });
  });

  it("preserves cancellation so callers can ignore aborted requests", async () => {
    const controller = new AbortController();
    controller.abort();
    const error = new DOMException("Request aborted", "AbortError");
    vi.stubGlobal("fetch", vi.fn().mockRejectedValue(error));
    await expect(apiRequest("/courses", { signal: controller.signal })).rejects.toBe(error);
  });

  it("preserves backend validation details", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue(
        new Response(
          JSON.stringify({
            success: false,
            error: {
              code: "VALIDATION_ERROR",
              message: "Dữ liệu không hợp lệ",
              details: [{ field: "email", message: "Email không hợp lệ" }],
            },
          }),
          { status: 400 },
        ),
      ),
    );
    const request = apiRequest("/auth/register", { method: "POST", body: {} });
    await expect(request).rejects.toBeInstanceOf(ApiClientError);
    await expect(request).rejects.toMatchObject({
      status: 400,
      details: [{ field: "email", message: "Email không hợp lệ" }],
    });
  });

  it("retries a binary request once after a coordinated 401 refresh", async () => {
    const fetchMock = vi
      .fn()
      .mockResolvedValueOnce(
        new Response(
          JSON.stringify({
            success: false,
            error: { code: "UNAUTHORIZED", message: "Phiên đăng nhập không hợp lệ", details: [] },
          }),
          { status: 401 },
        ),
      )
      .mockResolvedValueOnce(new Response(new Uint8Array([1, 2, 3]), { status: 200 }));
    const refreshMock = vi.fn().mockResolvedValue("fresh-token");
    vi.stubGlobal("fetch", fetchMock);
    setUnauthorizedAccessTokenHandler(refreshMock);

    const result = await apiBlobRequest("/certificates/1/pdf", { accessToken: "expired-token" });

    expect([...new Uint8Array(await result.arrayBuffer())]).toEqual([1, 2, 3]);
    expect(refreshMock).toHaveBeenCalledWith("expired-token");
    expect(fetchMock).toHaveBeenCalledTimes(2);
    expect(fetchMock.mock.calls[1][1].headers.get("Authorization")).toBe("Bearer fresh-token");
  });

  it.each([403, 429, 500])("does not refresh a %i response", async (status) => {
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(new Response(null, { status })));
    const refresh = vi.fn();
    setUnauthorizedAccessTokenHandler(refresh);
    await expect(apiRequest("/me", { accessToken: "current" })).rejects.toMatchObject({ status });
    expect(refresh).not.toHaveBeenCalled();
  });

  it("surfaces a second real 401 and does not repeat a mutation again", async () => {
    const refresh = vi.fn().mockResolvedValue("renewed");
    const fetchMock = vi.fn(async () => new Response(null, { status: 401 }));
    setUnauthorizedAccessTokenHandler(refresh);
    vi.stubGlobal("fetch", fetchMock);
    await expect(
      apiRequest("/lessons/demo/complete", { method: "POST", accessToken: "expired" }),
    ).rejects.toMatchObject({ status: 401 });
    expect(refresh).toHaveBeenCalledTimes(1);
    expect(fetchMock).toHaveBeenCalledTimes(2);
  });
});
