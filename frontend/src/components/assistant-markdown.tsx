import { Lexer, type MarkedToken, type Token, type Tokens } from "marked";
import { Fragment, memo, type ReactNode } from "react";
import { isSafeAssistantLink } from "@/lib/assistant-client";

function renderTokens(tokens: Token[]): ReactNode {
  // Only the built-in lexer runs here. No extensions or HTML renderer.
  return tokens.map((token, index) => (
    <Fragment key={index}>{renderToken(token as MarkedToken)}</Fragment>
  ));
}

function renderListItem(item: Tokens.ListItem, index: number) {
  return (
    <li key={index} className="space-y-1">
      {item.task && (item.checked ? "☑ " : "☐ ")}
      {renderTokens(item.tokens)}
    </li>
  );
}

function renderToken(token: MarkedToken): ReactNode {
  switch (token.type) {
    case "paragraph":
      return <p className="whitespace-pre-wrap">{renderTokens(token.tokens)}</p>;
    case "heading": {
      // The chat panel already has an h2.
      const Heading = (["h3", "h4", "h5", "h6"] as const)[token.depth - 1] ?? "h6";
      return (
        <Heading className="font-semibold leading-5 text-heading">
          {renderTokens(token.tokens)}
        </Heading>
      );
    }
    case "strong":
      return <strong className="font-bold text-heading">{renderTokens(token.tokens)}</strong>;
    case "em":
      return <em>{renderTokens(token.tokens)}</em>;
    case "del":
      return <del>{renderTokens(token.tokens)}</del>;
    case "br":
      return <br />;
    case "hr":
      return <hr className="border-[#dce7e2]" />;
    case "blockquote":
      return (
        <blockquote className="space-y-1 border-l-2 border-primary pl-2.5 text-slate-600">
          {renderTokens(token.tokens)}
        </blockquote>
      );
    case "list":
      return token.ordered ? (
        <ol className="list-decimal space-y-1 pl-5" start={token.start === "" ? 1 : token.start}>
          {token.items.map(renderListItem)}
        </ol>
      ) : (
        <ul className="list-disc space-y-1 pl-5 marker:text-primary-dark">
          {token.items.map(renderListItem)}
        </ul>
      );
    case "list_item":
      return renderTokens(token.tokens);
    case "codespan":
      return (
        <code className="inline-block max-w-full rounded bg-[#e2f2ec] px-1 py-0.5 font-mono text-[13px] leading-5 text-heading">
          {token.text}
        </code>
      );
    case "code":
      return (
        <pre
          tabIndex={0}
          aria-label="Đoạn mã"
          className="focus-ring max-w-full overflow-x-auto rounded-lg bg-slate-900 p-3 text-xs leading-5 text-slate-50"
        >
          <code>{token.text}</code>
        </pre>
      );
    case "link": {
      const label = renderTokens(token.tokens);
      if (!isSafeAssistantLink(token.href, "answer")) return label;
      return (
        <a
          href={token.href}
          target={token.href.startsWith("/") ? undefined : "_blank"}
          rel="noopener noreferrer nofollow"
          className="focus-ring rounded-sm font-medium text-[#107956] underline underline-offset-2"
        >
          {label}
        </a>
      );
    }
    case "table":
      return (
        <div
          className="focus-ring max-w-full overflow-x-auto rounded-lg border border-[#dce7e2]"
          role="region"
          aria-label="Bảng dữ liệu"
          tabIndex={0}
        >
          <table className="w-full text-left text-xs leading-5">
            <thead className="bg-[#e2f2ec] text-heading">
              <tr>
                {token.header.map((cell, index) => (
                  <th key={index} className="px-2 py-1 font-semibold" scope="col">
                    {renderTokens(cell.tokens)}
                  </th>
                ))}
              </tr>
            </thead>
            <tbody>
              {token.rows.map((row, index) => (
                <tr key={index} className="border-t border-[#dce7e2]">
                  {row.map((cell, column) => (
                    <td key={column} className="px-2 py-1">
                      {renderTokens(cell.tokens)}
                    </td>
                  ))}
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      );
    case "text":
      return token.tokens ? renderTokens(token.tokens) : token.text;
    case "escape":
    case "html":
    case "image":
      // React escapes literal HTML. Images contribute only alt text, never a network request.
      return token.text;
    case "space":
    case "def":
      return null;
  }
}

function renderAnswer(text: string) {
  try {
    return renderTokens(Lexer.lex(text, { gfm: true, breaks: true }));
  } catch {
    // An excessively nested answer should not make the rest of the conversation unusable.
    return <p className="whitespace-pre-wrap">{text}</p>;
  }
}

export const AssistantMarkdown = memo(function AssistantMarkdown({ text }: { text: string }) {
  return <div className="space-y-2">{renderAnswer(text)}</div>;
});
