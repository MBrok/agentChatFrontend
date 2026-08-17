import ReactMarkdown from 'react-markdown'
import remarkGfm from 'remark-gfm'

/**
 * Renders assistant output as Markdown.
 *
 * No `rehype-raw`, deliberately: react-markdown ignores embedded HTML unless
 * you opt in, and model output is not content this app should trust with the
 * ability to inject markup into its own origin. Anything that looks like a tag
 * is shown as text.
 *
 * GFM is on for tables, strikethrough and task lists, which models emit
 * constantly and which look broken without it.
 */
export function Markdown({ children }: { children: string }) {
  return (
    <div className="md">
      <ReactMarkdown
        remarkPlugins={[remarkGfm]}
        components={{
          // Links out of a chat should not hijack the app's tab, and an
          // untrusted target must not get a handle on window.opener.
          a: ({ children: text, ...props }) => (
            <a {...props} target="_blank" rel="noreferrer noopener">
              {text}
            </a>
          ),
          // Wrapped so a wide table scrolls inside the bubble instead of
          // stretching it — the phone frame has no width to spare.
          table: ({ children: rows }) => (
            <div className="md-scroll">
              <table>{rows}</table>
            </div>
          ),
        }}
      >
        {children}
      </ReactMarkdown>
    </div>
  )
}
