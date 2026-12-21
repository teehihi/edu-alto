import { render, screen, within } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import { isAssistantSource } from "@/lib/assistant-client";
import { AssistantMarkdown } from "./assistant-markdown";

describe("AssistantMarkdown", () => {
  it("renders Vietnamese emphasis and nested lists below the chat heading", () => {
    render(
      <AssistantMarkdown
        text={
          "# Ôn tập\n\n3. **Vận tốc *trung bình***\n   - Quãng đường\n4. ~~Bỏ qua~~\n\n> Nhớ đổi đơn vị."
        }
      />,
    );

    expect(screen.getByRole("heading", { name: "Ôn tập", level: 3 })).toBeVisible();
    const [ordered, nested] = screen.getAllByRole("list");
    expect(ordered).toHaveAttribute("start", "3");
    expect(within(nested).getByText("Quãng đường")).toBeVisible();
    expect(ordered.querySelector("strong em")).toHaveTextContent("trung bình");
    expect(ordered.querySelector("del")).toHaveTextContent("Bỏ qua");
    expect(screen.getByText("Nhớ đổi đơn vị.").closest("blockquote")).toBeInTheDocument();
  });

  it("preserves plain text, soft breaks, citation markers and escaped punctuation", () => {
    const { container } = render(
      <AssistantMarkdown text={"2 < 3 và 6 > 5 [1]\nA_B và \\*ví dụ\\*."} />,
    );
    expect(container.querySelector("br")).toBeInTheDocument();
    expect(container).toHaveTextContent("2 < 3 và 6 > 5 [1]");
    expect(container).toHaveTextContent("A_B và *ví dụ*.");
    expect(container.querySelector("a, em, strong")).toBeNull();
  });

  it("keeps inline and fenced code literal and independently scrollable", () => {
    const { container } = render(
      <AssistantMarkdown
        text={"Dùng `**x**`\n\n```html\n<a href='/courses'>Khóa học</a>\n  **nội dung**\n```"}
      />,
    );
    expect(container.querySelector("p code")).toHaveTextContent("**x**");
    expect(container.querySelector("pre code")?.textContent).toBe(
      "<a href='/courses'>Khóa học</a>\n  **nội dung**",
    );
    expect(container.querySelector("pre")).toHaveClass("overflow-x-auto");
    expect(container.querySelector("a, strong")).toBeNull();
  });

  it("maps table headings and formatted cells to semantic elements", () => {
    render(
      <AssistantMarkdown text={"| Đại lượng | Đơn vị |\n| --- | --- |\n| **Vận tốc** | m/s |"} />,
    );
    expect(screen.getByRole("columnheader", { name: "Đơn vị" })).toBeInTheDocument();
    expect(screen.getByRole("cell", { name: "Vận tốc" }).querySelector("strong")).toBeVisible();
  });

  it("treats HTML as literal text and never loads images", () => {
    const { container } = render(
      <AssistantMarkdown
        text={
          '<img src="https://images.example.org/icon.png">\n\n![Hình minh họa](https://images.example.org/figure.png)\n\n<script>example()</script>'
        }
      />,
    );
    expect(container).toHaveTextContent("Hình minh họa");
    expect(container.querySelector("img, script, iframe, svg, object")).toBeNull();
  });

  it("keeps local course links and protects external HTTPS links", () => {
    render(
      <AssistantMarkdown
        text={"[Bài học](/learning/courses/123) và [**Tài liệu**](https://example.org/guide)"}
      />,
    );
    expect(screen.getByRole("link", { name: "Bài học" })).toHaveAttribute(
      "href",
      "/learning/courses/123",
    );
    const external = screen.getByRole("link", { name: "Tài liệu" });
    expect(external).toHaveAttribute("href", "https://example.org/guide");
    expect(external).toHaveAttribute("target", "_blank");
    expect(external).toHaveAttribute("rel", expect.stringContaining("noreferrer"));
    expect(external.querySelector("strong")).toBeVisible();
  });

  it.each([
    "javascript:example",
    "data:text/plain,example",
    "//example.org",
    "https://account@example.org/",
    "http://example.org",
    "/courses/\\example.org",
  ])("shows the label without activating an unsafe URL (%s)", (url) => {
    render(<AssistantMarkdown text={`[Đọc thêm](${url})`} />);
    expect(screen.getByText(/Đọc thêm/)).toBeVisible();
    expect(screen.queryByRole("link")).toBeNull();
  });

  it("keeps the source allowlist narrower than inline Markdown links", () => {
    const source = { id: "1", title: "Tham khảo", url: "/courses/vat-ly" };
    expect(isAssistantSource(source)).toBe(true);
    expect(isAssistantSource({ ...source, url: "https://moet.gov.vn/van-ban" })).toBe(true);
    expect(isAssistantSource({ ...source, url: "https://example.org" })).toBe(false);
    expect(isAssistantSource({ ...source, url: "javascript:example" })).toBe(false);
    expect(isAssistantSource({ ...source, title: " " })).toBe(false);
    expect(isAssistantSource(null)).toBe(false);
  });
});
