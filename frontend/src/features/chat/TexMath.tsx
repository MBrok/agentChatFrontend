import { useEffect, useState } from 'react'

type Katex = (typeof import('katex'))['default']

let loaded: Katex | null = null
let loading: Promise<Katex> | null = null

/** One import for the whole app, however many formulas are on screen. */
function loadKatex(): Promise<Katex> {
  const started =
    loading ??
    Promise.all([
      import('katex'),
      // The stylesheet carries the maths fonts. Pulling it in here rather than
      // at the top of the module keeps both out of the initial bundle for the
      // many conversations that never contain a formula.
      import('katex/dist/katex.min.css'),
    ]).then(([mod]) => {
      loaded = mod.default
      return loaded
    })
  loading = started
  return started
}

/**
 * Renders a single piece of TeX.
 *
 * KaTeX is fetched on demand — it is the largest dependency in the app, and
 * most chats need none of it. Until it arrives, and if it never arrives, the
 * source is shown as the model wrote it, which stays readable either way.
 */
export function TexMath({
  tex,
  display,
  source,
}: {
  tex: string
  display: boolean
  /** The original `$…$` text, shown whenever the formula cannot be rendered. */
  source: string
}) {
  const [katex, setKatex] = useState<Katex | null>(loaded)

  useEffect(() => {
    if (katex) return
    let cancelled = false
    loadKatex()
      .then((k) => {
        if (!cancelled) setKatex(k)
      })
      .catch(() => {
        // Nothing to do: the source text below is already a usable fallback.
      })
    return () => {
      cancelled = true
    }
  }, [katex])

  if (!katex) {
    return <span className="tex-source">{source}</span>
  }

  let html: string
  try {
    html = katex.renderToString(tex, {
      displayMode: display,
      throwOnError: true,
      strict: 'ignore',
      output: 'html',
      // `trust` stays at its default of false. That is what disables \href,
      // \url and \includegraphics — the commands that would otherwise let a
      // model put a URL of its choosing into the page. The markup below is
      // KaTeX's own output, not model text passed through.
    })
  } catch {
    // Half-written TeX arrives constantly while a response streams, and a
    // model can simply get it wrong. Either should read as the text it is,
    // not as a red error box in the middle of an answer.
    return <span className="tex-source">{source}</span>
  }

  return display ? (
    <div className="tex-display" dangerouslySetInnerHTML={{ __html: html }} />
  ) : (
    <span dangerouslySetInnerHTML={{ __html: html }} />
  )
}
