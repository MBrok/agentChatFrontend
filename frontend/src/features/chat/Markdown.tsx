import { isValidElement, type ReactNode } from 'react'
import ReactMarkdown from 'react-markdown'
import remarkGfm from 'remark-gfm'
import remarkMath from 'remark-math'
import { TexMath } from './TexMath'

/**
 * Renders assistant output as Markdown.
 *
 * No `rehype-raw`, deliberately: react-markdown ignores embedded HTML unless
 * you opt in, and model output is not content this app should trust with the
 * ability to inject markup into its own origin. Anything that looks like a tag
 * is shown as text.
 *
 * GFM is on for tables, strikethrough and task lists, which models emit
 * constantly and which look broken without it. remark-math adds `$…$` and
 * `$$…$$`; it only marks the spans, and TexMath decides what to do with them.
 */
export function Markdown({ children }: { children: string }) {
  return (
    <div className="md">
      <ReactMarkdown
        remarkPlugins={[remarkGfm, remarkMath]}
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
          // Display maths arrives wrapped in <pre>, like a fenced code block.
          // It needs none of the code-block chrome.
          pre: ({ node: _node, children: inner, ...props }) =>
            isDisplayMath(inner) ? <>{inner}</> : <pre {...props}>{inner}</pre>,
          code: ({ node: _node, className, children: text, ...props }) => {
            const kind = mathKind(className)
            if (!kind) {
              return (
                <code className={className} {...props}>
                  {text}
                </code>
              )
            }
            const tex = String(text)
            const fence = kind === 'display' ? '$$' : '$'
            const source = fence + tex + fence
            // Not maths after all — put the dollars back and move on.
            if (!looksLikeTex(tex)) return <>{source}</>
            return <TexMath tex={tex} display={kind === 'display'} source={source} />
          },
        }}
      >
        {children}
      </ReactMarkdown>
    </div>
  )
}

/**
 * Decides whether `$…$` is really maths.
 *
 * remark-math treats every dollar pair as a formula, so "das kostet $5 bis $10"
 * becomes maths and the sentence falls apart. Actual TeX carries a command or an
 * operator; a short bare token is allowed too, because a single variable like $n$
 * is the one plain form that genuinely occurs.
 */
function looksLikeTex(source: string): boolean {
  if (/[\\^_{}]/.test(source)) return true
  const trimmed = source.trim()
  return trimmed.length > 0 && trimmed.length <= 3 && !/\s/.test(trimmed)
}

/** remark-math marks its spans with these classes and nothing else does. */
function mathKind(className?: string): 'inline' | 'display' | null {
  if (!className) return null
  if (className.includes('math-display')) return 'display'
  if (className.includes('math-inline')) return 'inline'
  return null
}

function isDisplayMath(children: ReactNode): boolean {
  return (
    isValidElement<{ className?: string }>(children) &&
    (children.props.className ?? '').includes('math-display')
  )
}
