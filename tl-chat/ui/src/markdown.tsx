import {
  React,
  anchoredOverlayProps,
  createPortal,
  firstFocusable,
  getContextPath,
  LINK_REL,
  LINK_TARGET,
  markInvisibleText,
  openOutsideInOwnTab,
  unmarkedText,
  usePart,
  usePopover,
  useStandaloneKeyboardScope,
  useTLDataUrl,
  VisibleText,
  visibleString,
} from 'tl-react-bridge'
import DOMPurify from 'dompurify'
import { Marked, marked } from 'marked'
import { archivedPageHref, screenshotHref } from './api'
import { excerptFields, kindIcon, sourceDetail, sourceHref, sourceOrigin } from './citations'
import { loadNothing, NO_LOADING } from './foreign-content'
import { highlight, languageLabel } from './highlight'
import { ImagePreview, previewHook, previewOf, previewTarget, type PreviewImage } from './image-preview'
import type { bundle } from './i18n'
import type { CitationRender } from './extensions'
import type { ChatMessage, Citation } from './types'
import { CHAT_POPUP_CLASS } from './popup'

const { memo, useCallback, useEffect, useLayoutEffect, useMemo, useRef, useState } = React

type Labels = ReturnType<typeof bundle>

/**
 * Above this many characters in the *unfinished* block the answer is shown as plain text while it
 * streams.
 *
 * What is re-parsed on every flush is the tail behind the last block boundary (#510), so that is
 * what the ceiling is about: one block that large is a code fence or a paragraph nobody closed, and
 * for those the split can do nothing. An answer that is merely long streams as markdown, however
 * long it gets, and the moment it finishes it renders as markdown like every other one.
 */
const LIVE_MARKDOWN_LIMIT = 60_000

/** What takes the focus with Tab, in the order of the document. */
const TABBABLE = 'a[href], button:not([disabled]), input:not([disabled]):not([type=hidden]), select:not([disabled]), ' +
  'textarea:not([disabled]), [tabindex]:not([tabindex="-1"])'

/**
 * The element Tab goes on to after `element`, outside `skip`: the popover of a marker stands in the body, after
 * everything else, and leaving it forwards goes on after its marker rather than at the end of the page.
 */
function tabbableAfter(element: HTMLElement, skip: HTMLElement | null): HTMLElement | null {
  for (const candidate of document.querySelectorAll<HTMLElement>(TABBABLE)) {
    if (skip?.contains(candidate)) continue
    if (!(element.compareDocumentPosition(candidate) & Node.DOCUMENT_POSITION_FOLLOWING)) continue
    if (element.contains(candidate) || candidate.getClientRects().length === 0) continue
    return candidate
  }
  return null
}

const renderer = new marked.Renderer()

/** The attribute of the place in a code block's head that the copy button is rendered into. */
const CODE_COPY_SLOT = 'data-code-copy'

/** The attribute of the place after a cited sentence that its marker is rendered into; its value is the number. */
const CITE_SLOT = 'data-cite-slot'

/**
 * A code block with its language named and a place for its copy button, highlighted at parse time.
 *
 * Built here rather than by walking the DOM afterwards: the markup is produced once per parse and
 * sanitized with everything else, so nothing re-decorates a node React may have replaced. The copy
 * button itself is a part, which `Markdown` renders into the place (see `answerSlots`).
 */
renderer.code = ({ text, lang }) => {
  const language = (lang ?? '').trim().split(/\s+/)[0]
  const { html, used } = highlight(text, language)
  const label = languageLabel(used || language)
  return (
    '<figure class="code-block">' +
    '<figcaption class="code-head">' +
    `<span class="code-lang">${escapeHtml(label)}</span>` +
    `<span class="code-copy" ${CODE_COPY_SLOT}></span>` +
    '</figcaption>' +
    `<pre><code class="hljs${used ? ` language-${escapeHtml(used)}` : ''}">${html}</code></pre>` +
    '</figure>'
  )
}

function escapeHtml(text: string): string {
  return text
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
}

/**
 * What the citation renderer needs while `marked` parses, parked here for the length of one parse.
 *
 * `marked`'s renderer is a plain function with no access to the component's props. The value is
 * therefore set immediately before `marked.parse()` and read by the renderer during that same
 * synchronous call, so two `Markdown` instances can never see each other's map - which they could
 * when it was set during render and read later from inside a `useMemo`.
 */
let citationIds = new Map<number, string>()

marked.use({
  extensions: [
    {
      name: 'citation',
      level: 'inline',
      start(src: string) {
        // The space before a marker belongs to the marker: cut the text token in front of it, so
        // the tokenizer below can swallow it and leave no line-break opportunity behind.
        const found = /[ \t]*\[\d+\]/.exec(src)
        return found ? found.index : undefined
      },
      tokenizer(src: string) {
        const match = /^[ \t]*\[(\d+)\]/.exec(src)
        if (!match) return undefined
        // Only a number this message actually cites becomes a chip. Everything else in brackets is
        // the author's own text - an array index, a footnote marker - and stays as written.
        if (!citationIds.has(Number(match[1]))) return undefined
        return { type: 'citation', raw: match[0], index: match[1] }
      },
      renderer(token) {
        const n = Number((token as { index?: string }).index)
        // The place of the marker, a small number after the sentence; `Markdown` renders the marker
        // into it (see `answerSlots`). No whitespace in front of it - the tokenizer ate it - so there
        // is no break opportunity between the word and its marker, and the gap is the place's margin.
        return `<span class="cite-slot" ${CITE_SLOT}="${n}"></span>`
      },
    },
  ],
})

marked.setOptions({ gfm: true, breaks: true, renderer })

/**
 * The address of a link to a page of this application whose first slash the model left out
 * (`my-app/view/…` for `/my-app/view/…`); `null` for any other link. As it stands, such a link would
 * lead to a page below the current one, which does not exist.
 */
export function applicationHref(contextPath: string, target: string): string | null {
  return contextPath.length > 1 && `/${target}`.startsWith(`${contextPath}/`) ? `/${target}` : null
}

/**
 * Parses one answer and filters the result.
 *
 * The text is model output, and a model writes down what `webFetch` and the tool results put in
 * front of it, so the markup `marked` produces from it is attacker-controlled. `DOMPurify` drops
 * everything a browser could act on - scripts, event handlers, `javascript:` targets - and is the
 * only thing standing between that text and the page: every route into the answer's container
 * below goes through here. Nothing that is left makes the browser ask another server by itself: a
 * picture of another server becomes a link (`loadNothing`). The places this file writes for the copy
 * button of a code block and for the marker of a citation are empty `span`s with `data-` attributes,
 * which the filter keeps; the buttons are parts that `Markdown` renders into them.
 *
 * Every picture that survives the filter becomes a thumbnail opening in full size (`previewHook`),
 * marked after the filter so that nothing the hook adds can be smuggled in by the text.
 *
 * A picture whose address ends in the reference of a screenshot (`/screenshot/<id>`, what
 * `browserScreenshot` tells the model to write) is read from the chat element under `dataUrl`
 * (`screenshotHref`): the reference is no address the application serves. So is a link to such a
 * reference or to the reference of an archived copy (`/archived-page/<handle>`, `archivedPageHref`),
 * which the model may write as well. Without `dataUrl` both are left as written.
 *
 * A link that leads out of the application opens in a tab of its own (`openOutsideInOwnTab`); the
 * filter drops a target the text brings.
 *
 * Every invisible character of the text is named where it stands, in links and code as well
 * (`markInvisibleText`): one that turns the writing direction would change how the answer reads.
 */
export function renderMarkdown(text: string, labels: Labels, citations?: Citation[], dataUrl = ''): string {
  // Set here rather than during render: the parse below is the only reader, and it runs
  // synchronously on the next line.
  citationIds = new Map((citations ?? []).map((item) => [item.index, item.id]))
  const raw = marked.parse(text || '') as string
  const thumbnail = previewHook(labels)
  const served = new Set<string>()
  const preview = (node: Element) => {
    if (node.nodeName === 'IMG') {
      const src = screenshotHref(dataUrl, node.getAttribute('src') ?? '')
      if (src) {
        node.setAttribute('src', src)
        served.add(src)
      }
    } else if (node.nodeName === 'A') {
      const target = node.getAttribute('href') ?? ''
      const href = screenshotHref(dataUrl, target) ?? archivedPageHref(dataUrl, target) ?? applicationHref(getContextPath(), target)
      if (href) node.setAttribute('href', href)
      openOutsideInOwnTab(node)
    }
    const tooltip = node.getAttribute('title')
    if (tooltip) node.setAttribute('title', visibleString(tooltip))
    thumbnail(node)
    loadNothing(node, (src) => served.has(src))
  }
  DOMPurify.addHook('afterSanitizeAttributes', preview)
  try {
    return withVisibleText(DOMPurify.sanitize(raw, NO_LOADING))
  } finally {
    DOMPurify.removeHook('afterSanitizeAttributes', preview)
  }
}

/**
 * Whether a service may send the user to the address: `https`, or `http` on this computer. Must match
 * `ElicitationRequest#isAllowedAddress`.
 */
export function isServiceAddress(url: string): boolean {
  try {
    const { protocol, hostname } = new URL(url)
    return protocol === 'https:' || (protocol === 'http:' && hostname === 'localhost')
  } catch {
    return false
  }
}

/** A parser of its own for {@link renderServiceText}: raw HTML and pictures are the characters they are written with. */
const serviceMarked = new Marked({
  gfm: true,
  breaks: true,
  renderer: {
    html: ({ raw }) => escapeHtml(raw),
    image: ({ raw }) => escapeHtml(raw),
  },
})

/** What {@link renderServiceText} lets through: text and its structure, nothing the browser loads by itself. */
const SERVICE_TEXT = {
  ALLOWED_TAGS: [
    'a', 'blockquote', 'br', 'code', 'del', 'em', 'h1', 'h2', 'h3', 'h4', 'h5', 'h6', 'hr', 'li', 'ol', 'p', 'pre',
    'strong', 'table', 'tbody', 'td', 'th', 'thead', 'tr', 'ul',
  ],
  ALLOWED_ATTR: ['href', 'start'],
  ALLOW_DATA_ATTR: false,
  ALLOW_ARIA_ATTR: false,
}

/**
 * The text of a service outside of the application (an MCP server) as markup.
 *
 * Nobody but the service vouches for the text. So it holds no pictures and nothing else that the
 * browser loads without a click, raw HTML stays the text it is, and a link leads only to an address
 * the service may name ({@link isServiceAddress}), in a tab of its own and with the address as its
 * tooltip. Every invisible character is named, as in an answer.
 */
export function renderServiceText(text: string): string {
  const links = (node: Element) => {
    if (node.nodeName !== 'A') return
    const target = node.getAttribute('href') ?? ''
    if (!isServiceAddress(target)) {
      node.removeAttribute('href')
      return
    }
    node.setAttribute('title', visibleString(target))
    node.setAttribute('target', LINK_TARGET)
    node.setAttribute('rel', LINK_REL)
  }
  DOMPurify.addHook('afterSanitizeAttributes', links)
  try {
    return withVisibleText(DOMPurify.sanitize(serviceMarked.parse(text || '') as string, SERVICE_TEXT))
  } finally {
    DOMPurify.removeHook('afterSanitizeAttributes', links)
  }
}

/** The given markup with the invisible characters of its texts named. */
function withVisibleText(html: string): string {
  // The filter writes such a character as it is, never as an entity, so the markup without one is done.
  if (visibleString(html) === html) return html
  const template = document.createElement('template')
  template.innerHTML = html
  markInvisibleText(template.content)
  return template.innerHTML
}

/**
 * What a block of an answer is, as far as splitting the answer in two is concerned.
 *
 * Only the two distinctions `merges` needs; everything else is `text`. A fenced code block is
 * `text` - two of them side by side are two blocks, and what keeps a boundary out of the *inside*
 * of a fence is the scanner in `stablePrefixEnd`, not a kind - and so are a heading, a table and a
 * quotation.
 */
type BlockKind = 'text' | 'list' | 'html'

/**
 * Where a block starts in the source, what it is, how far it is indented, and whether its first
 * line is still being written.
 *
 * A block's kind is read from its first line, so a line the stream has not finished has no settled
 * kind yet: `2` is a paragraph and `2.` is a list. Such a block is no boundary, which is what makes
 * the boundary move forwards only - see `stablePrefixEnd`.
 */
type Block = { at: number; kind: BlockKind; indent: number; open: boolean }

/**
 * Whether two neighbouring blocks are one block when they are read together - which is what a
 * boundary between them would render as two.
 *
 * Put to `marked` as a matrix over every block shape an answer is made of, three pairs come back
 * merged, and only three: two lists (a blank line between items makes one *loose* list, not two
 * lists), a list and an indented block behind it (which is the item's own content), and two
 * indented code blocks (one code block with a blank line in it). Two quotations and two tables are
 * not among them. Raw HTML is, whichever side it is on: an unbalanced block is closed at the end of
 * each half by the sanitizer, so the second half lands outside the element instead of inside it.
 * `markdown.test.ts` puts the same matrix to this function.
 */
function merges(before: Block, after: Block): boolean {
  // Anything indented can be the content of the list item or the code block in front of it - which
  // is also both indented-code cases, an indented code block never starting at the left margin.
  if (after.indent > 0) return true
  if (before.kind === 'html' || after.kind === 'html') return true
  return before.kind === 'list' && after.kind === 'list'
}

/** The code fence a line opens or closes, if it is one. */
function fenceRun(line: string): { char: string; len: number; rest: string } | null {
  const found = /^ {0,3}(`{3,}|~{3,})(.*)$/.exec(line)
  return found ? { char: found[1][0], len: found[1].length, rest: found[2] } : null
}

/** What kind of block a line opens, and how far it is indented. */
function classify(line: string): { kind: BlockKind; indent: number } {
  const lead = /^[ \t]*/.exec(line)?.[0] ?? ''
  const indent = lead.replace(/\t/g, '    ').length
  const body = line.slice(lead.length)
  if (/^(?:[-*+]|\d{1,9}[.)])(?:[ \t]|$)/.test(body)) return { kind: 'list', indent }
  if (body.startsWith('<')) return { kind: 'html', indent }
  return { kind: 'text', indent }
}

/** A line that defines a link label - which a block anywhere else in the answer may use. */
const LINK_DEFINITION = /^ {0,3}\[[^\]\n]+\]:/

/**
 * Where the finished part of a streamed answer ends.
 *
 * An answer is append-only until its last delta, so everything in front of the last block boundary
 * is final and has to be rendered only once. A boundary is a blank line outside a code fence, and
 * only one the answer can be parsed across:
 *
 * - the blocks on either side of it must not be blocks that are one block when read together
 *   (`merges`, which is also where the indented case is),
 * - its first line must be finished, or its kind is not settled yet,
 * - and no line may define a link label, which blocks on both sides read.
 *
 * Every one of those reads lines the stream has already finished, and what a line says never
 * changes afterwards, so the boundary of a growing answer only ever moves forwards. A link
 * definition is the exception, and the only one: it turns text written earlier into a link, so an
 * answer that writes one is rendered again from the start.
 *
 * Returns 0 when there is no such boundary; the answer is then rendered whole, as it always was.
 */
export function stablePrefixEnd(text: string): number {
  const blocks: Block[] = []
  let fence: { char: string; len: number } | null = null
  let opens = true
  let at = 0
  for (;;) {
    const brk = text.indexOf('\n', at)
    const end = brk < 0 ? text.length : brk
    const line = text.slice(at, end)
    if (fence) {
      const run = fenceRun(line)
      if (run && run.char === fence.char && run.len >= fence.len && run.rest.trim() === '') fence = null
    } else if (line.trim() === '') {
      opens = true
    } else {
      if (LINK_DEFINITION.test(line)) return 0
      if (opens) {
        blocks.push({ at, ...classify(line), open: brk < 0 })
        opens = false
      }
      const run = fenceRun(line)
      if (run) fence = { char: run.char, len: run.len }
    }
    if (brk < 0) break
    at = brk + 1
  }
  for (let i = blocks.length - 1; i > 0; i--) {
    if (blocks[i].open) continue
    if (merges(blocks[i - 1], blocks[i])) continue
    return blocks[i].at
  }
  return 0
}

/**
 * What a container holds, so the next update can extend it instead of rebuilding it.
 *
 * The answer's nodes are not React's: the whole point is that a delta must not hand React a new
 * string for the whole answer, so what is in the container is tracked here instead.
 */
type Rendered = {
  /** The element the rest of this record describes; a different one starts over. */
  el: HTMLElement | null
  /** Whether the container holds one render of the whole answer rather than a prefix and a tail. */
  whole: boolean
  /** The markdown of the committed prefix - the blocks whose nodes are final. */
  source: string
  /** The HTML that prefix produced. */
  html: string
  /** How many of the container's children the prefix produced; everything after them is the tail. */
  count: number
  /** The HTML the tail produced, so an unchanged tail is not written again. */
  tail: string
  /** The labels the content was rendered with; new ones invalidate all of it. */
  labels: Labels | null
  /** The citation markers the content was rendered with, as `index:id` pairs. */
  cites: string
}

/**
 * The box the answer is written into, rendered exactly once.
 *
 * React is given the first render of the answer, so the markup carries it before any effect has run
 * - a component rendered to a string on a server has no other chance - and is then told to leave
 * the element alone for good. The comparator is what says that: without it React re-applies
 * `dangerouslySetInnerHTML` on every render of the parent and wipes the nodes `applyStreamed` put
 * there, which is not something a React version is obliged to spare us.
 */
const Surface = memo(
  function Surface({ html, forward }: { html: string; forward: React.RefObject<HTMLDivElement | null> }) {
    return <div className="md" ref={forward} dangerouslySetInnerHTML={{ __html: html }} />
  },
  () => true,
)

/**
 * The places in the answer that buttons are rendered into, in the order of the document: the copy
 * button of a code block and the marker of a citation.
 *
 * The answer's markup is written by hand (`applyWhole`, `applyStreamed`), so the buttons cannot be
 * part of it: `Markdown` renders each one as a part through a portal into its place, and asks for
 * the places again after every write.
 */
function answerSlots(el: HTMLElement): HTMLElement[] {
  return Array.from(el.querySelectorAll<HTMLElement>(`[${CODE_COPY_SLOT}], [${CITE_SLOT}]`))
}

/** Whether two lists hold the same elements in the same order. */
function sameElements(a: readonly Element[], b: readonly Element[]): boolean {
  return a.length === b.length && a.every((element, at) => element === b[at])
}

/** A React key per place, so that the portal into a place stays the same for as long as the place does. */
const slotKeys = new WeakMap<Element, string>()
let nextSlotKey = 0
function slotKey(slot: Element): string {
  let key = slotKeys.get(slot)
  if (key === undefined) {
    key = `slot-${nextSlotKey++}`
    slotKeys.set(slot, key)
  }
  return key
}

/** The nodes `html` parses to, as a fragment that inserts in one DOM mutation. */
function fragmentOf(html: string): DocumentFragment {
  const template = document.createElement('template')
  template.innerHTML = html
  return template.content
}

/**
 * Writes the finished answer, rendered in one piece.
 *
 * The two halves the stream left behind are expected to say exactly this, and then nothing is
 * written. That check is what makes the split safe: an answer whose halves ever parsed differently
 * from the whole is corrected here, once, the moment it is finished.
 */
function applyWhole(el: HTMLElement, state: Rendered, html: string, labels: Labels, cites: string) {
  if (
    state.el !== el ||
    state.labels !== labels ||
    state.cites !== cites ||
    state.html + state.tail !== html
  ) {
    el.innerHTML = html
  }
  state.el = el
  state.whole = true
  state.source = ''
  state.html = ''
  state.count = 0
  state.tail = html
  state.labels = labels
  state.cites = cites
}

/**
 * Extends a streamed answer: the blocks that are finished are written once and then left alone,
 * and only the unfinished tail behind them is replaced.
 */
function applyStreamed(
  el: HTMLElement,
  state: Rendered,
  prefix: string,
  tail: string,
  labels: Labels,
  citations: Citation[] | undefined,
  cites: string,
  dataUrl: string,
) {
  if (
    state.el !== el ||
    state.whole ||
    state.labels !== labels ||
    state.cites !== cites ||
    // A regenerated answer is not an extension of the one before it.
    !prefix.startsWith(state.source) ||
    // Nothing but this function may write the container, but if something did, the record is not a
    // description of it any more and the committed nodes are rebuilt rather than half-replaced.
    el.childNodes.length < state.count
  ) {
    el.replaceChildren()
    state.el = el
    state.whole = false
    state.source = ''
    state.html = ''
    state.count = 0
    state.tail = ''
    state.labels = labels
    state.cites = cites
  }
  if (prefix.length > state.source.length) {
    const added = renderMarkdown(prefix.slice(state.source.length), labels, citations, dataUrl)
    const fragment = fragmentOf(added)
    const count = fragment.childNodes.length
    el.insertBefore(fragment, el.childNodes[state.count] ?? null)
    state.source = prefix
    state.html += added
    state.count += count
  }
  const html = renderMarkdown(tail, labels, citations, dataUrl)
  if (html === state.tail) return
  if (el.childNodes.length > state.count) {
    // One mutation for the whole tail rather than one per node.
    const range = document.createRange()
    range.setStart(el, state.count)
    range.setEnd(el, el.childNodes.length)
    range.deleteContents()
  }
  el.appendChild(fragmentOf(html))
  state.tail = html
}

/**
 * Renders markdown, sanitized.
 *
 * While `streaming` is set, the source is an unfinished document: an open fence or list is normal,
 * and the parser handles it, so the same rendering path is used and the reader sees formatted text
 * as it arrives rather than raw markup that reflows once at the end. What it is *not* is a new
 * document per delta: the finished blocks are written once and the unfinished tail behind them is
 * the only thing a delta touches - see `stablePrefixEnd` and `applyStreamed`.
 */
export function Markdown({
  text,
  streaming,
  labels,
  citations,
  message,
  renderAnnotation,
  onOpenSource,
}: {
  text: string
  streaming?: boolean
  labels: Labels
  citations?: Citation[]
  message?: ChatMessage
  renderAnnotation?: CitationRender
  /** Overrides what a click on a marker does; the default asks the host, then the web. */
  onOpenSource?: (citation: Citation) => void
}) {
  const container = useRef<HTMLDivElement>(null)
  /** Where the chat element serves the screenshots the answer shows. */
  const dataUrl = useTLDataUrl()
  const Button = usePart('Button')
  const CopyButton = usePart('CopyButton')
  /**
   * The places the copy buttons and the markers are rendered into (see `answerSlots`). A new list is
   * stored only when the places changed, which a delta does only while its tail holds one: the tail
   * is written anew, and its places with it.
   */
  const [slots, setSlots] = useState<HTMLElement[]>([])
  const shownSlots = useRef<HTMLElement[]>([])
  const takeSlots = useCallback((found: HTMLElement[]) => {
    if (sameElements(shownSlots.current, found)) return
    shownSlots.current = found
    setSlots(found)
  }, [])
  /** The marker the pointer or the focus is on: what the popover describes. */
  const [open, setOpen] = useState<number | null>(null)
  /** The marker whose source was actually opened - the host's node is mounted for it. */
  const [activated, setActivated] = useState<number | null>(null)
  /** The picture shown in full size, opened from one of the answer's thumbnails. */
  const [preview, setPreview] = useState<PreviewImage | null>(null)
  /** The marker element the popover stands at. */
  const [marker, setMarker] = useState<HTMLElement | null>(null)
  /** The popover, once rendered. */
  const surface = useRef<HTMLDivElement | null>(null)
  /** Set while the popover gives the focus back to its marker, which must not open it again. */
  const returningFocus = useRef(false)
  /**
   * Where the answer's finished blocks end while it streams.
   *
   * Everything in front of it is written into the container once; only the tail behind it is
   * re-rendered per delta, so the DOM mutations of a delta stop growing with the answer (#510).
   */
  const boundary = useMemo(() => (streaming === true ? stablePrefixEnd(text) : 0), [streaming, text])
  /** Kept as strings, so an unchanged half compares equal however often the component renders. */
  const prefixSource = text.slice(0, boundary)
  const tailSource = text.slice(boundary)
  const plain = streaming === true && tailSource.length > LIVE_MARKDOWN_LIMIT
  /**
   * What decides the markup besides the text: a marker's number and the id behind it, and where the
   * screenshots are read from.
   */
  const citeKey = useMemo(
    () => [dataUrl, ...(citations ?? []).map((item) => `${item.index}:${item.id}`)].join(','),
    [citations, dataUrl],
  )
  /** The finished answer in one piece - see `applyWhole`; `null` for as long as it streams. */
  const wholeHtml = useMemo(
    () => (streaming === true ? null : renderMarkdown(text, labels, citations, dataUrl)),
    [streaming, text, labels, citations, dataUrl],
  )
  /**
   * The answer as the container is first given it.
   *
   * React writes this once, when the element is created, and never again - what it compares the
   * value against never changes - so `applyWhole` and `applyStreamed` own the container from the
   * first layout effect on. It is here because the markup has to carry the answer before any effect
   * has run: rendered on a server, or read by a host that renders this component to a string, an
   * empty box is not the answer.
   */
  const initial = useRef<string | null>(null)
  if (initial.current === null) initial.current = plain ? '' : renderMarkdown(text, labels, citations, dataUrl)
  /** What the container holds, so a delta extends it instead of rebuilding it. */
  const rendered = useRef<Rendered>({
    el: null,
    // What React wrote is one render of the whole text, and it is all tail: whichever of the two
    // writers runs first therefore finds the container already saying what it was about to say.
    whole: false,
    source: '',
    html: '',
    count: 0,
    tail: initial.current,
    labels,
    cites: citeKey,
  })

  // The answer is written into the container by hand rather than through `dangerouslySetInnerHTML`:
  // React hands the DOM the whole string again whenever it changes, and a delta changes it, which is
  // the rebuild #510 measured. The container's children stay exactly what one render of the whole
  // text produces, so `.md > *:first-child` / `:last-child` and the streaming caret on the last
  // block see the same DOM as before.
  useLayoutEffect(() => {
    const el = container.current
    if (!el || plain) {
      takeSlots([])
      return
    }
    // The first effect of a mounted component adopts what React wrote from `initial`, rather than
    // writing the same answer a second time.
    if (rendered.current.el === null) rendered.current.el = el
    if (wholeHtml != null) applyWhole(el, rendered.current, wholeHtml, labels, citeKey)
    else applyStreamed(el, rendered.current, prefixSource, tailSource, labels, citations, citeKey, dataUrl)
    // Before the paint: a place written anew gets its button in the same frame.
    takeSlots(answerSlots(el))
  }, [citations, citeKey, dataUrl, labels, plain, prefixSource, tailSource, takeSlots, wholeHtml])

  const find = useCallback(
    (marker: number | null) =>
      marker == null ? undefined : (citations ?? []).find((item) => item.index === marker),
    [citations],
  )

  const show = useCallback((index: number, el: HTMLElement) => {
    setMarker(el)
    setOpen(index)
  }, [])
  const close = useCallback(() => setOpen(null), [])

  /** What a click on a marker does: hand the source to the host, or open the web page. */
  const openSource = useCallback(
    (marker: number) => {
      const source = find(marker)
      if (!source) return
      if (onOpenSource) {
        onOpenSource(source)
        return
      }
      // The host decides what "open" means for its own kinds. When it has nothing for this one it
      // returns nothing, and a web source falls back to its page.
      if (renderAnnotation && message && renderAnnotation(marker, source, message)) {
        setActivated(marker)
        return
      }
      const href = sourceHref(source)
      if (href) window.open(href, '_blank', 'noopener,noreferrer')
    },
    [find, message, onOpenSource, renderAnnotation],
  )

  // One delegated set of listeners rather than one per marker: the blocks are replaced on every
  // parse, so nothing may be bound to a node React will throw away.
  useEffect(() => {
    const el = container.current
    if (!el) return
    const marker = (event: Event) =>
      (event.target as HTMLElement | null)?.closest<HTMLButtonElement>('[data-citation-index]') ?? null

    const onOver = (event: MouseEvent) => {
      const hit = marker(event)
      if (hit) show(Number(hit.dataset.citationIndex), hit)
    }
    const onFocus = (event: FocusEvent) => {
      const hit = marker(event)
      if (!hit) return
      if (returningFocus.current) {
        returningFocus.current = false
        return
      }
      show(Number(hit.dataset.citationIndex), hit)
    }
    // Leaving the marker for its popover keeps it open; leaving both closes it.
    const onOut = (event: FocusEvent) => {
      if (!marker(event)) return
      const to = event.relatedTarget as Node | null
      if (to && surface.current?.contains(to)) return
      close()
    }
    // Tab from the marker goes into its popover, which stands in the body, far from the marker in the tab order.
    const onKey = (event: KeyboardEvent) => {
      if (event.key !== 'Tab' || event.shiftKey || !marker(event) || !surface.current) return
      const first = firstFocusable(surface.current)
      if (!first) return
      event.preventDefault()
      first.focus()
    }
    el.addEventListener('mouseover', onOver)
    el.addEventListener('focusin', onFocus)
    el.addEventListener('focusout', onOut)
    el.addEventListener('keydown', onKey)
    return () => {
      el.removeEventListener('mouseover', onOver)
      el.removeEventListener('focusin', onFocus)
      el.removeEventListener('focusout', onOut)
      el.removeEventListener('keydown', onKey)
    }
  }, [close, show])

  /** Gives the focus back to the marker, without opening the popover again. */
  const focusMarker = useCallback(() => {
    if (!marker?.isConnected) return
    returningFocus.current = true
    marker.focus()
    returningFocus.current = false
  }, [marker])

  // Escape closes the popover, like every other overlay in the chat. The focus that was in it, or on the marker,
  // goes to the marker; one elsewhere (the pointer opened the popover) stays where it is.
  useStandaloneKeyboardScope(open != null, {
    ESCAPE: () => {
      const active = document.activeElement
      const focused = active != null && (active === marker || surface.current?.contains(active) === true)
      close()
      if (focused) focusMarker()
    },
  })

  /**
   * The popover stands at its marker, placed by the bridge (`usePopover`): below it, or above where the room below is
   * short - the last answer sits right over the composer (#495). The pointer leaving marker and popover closes it,
   * unless the keyboard is working in it.
   */
  const { setFloating, style: popoverStyle } = usePopover({
    open: open != null,
    anchor: marker,
    placement: 'bottom-start',
    hover: {
      onOpenChange: (next) => {
        if (next) return
        const active = document.activeElement
        if (active != null && (active === marker || surface.current?.contains(active))) return
        close()
      },
    },
  })
  const setSurface = useCallback(
    (el: HTMLDivElement | null) => {
      surface.current = el
      setFloating(el)
    },
    [setFloating],
  )

  /** Tab and Shift+Tab at the ends of the popover go on from its marker, as if the popover stood right after it. */
  const onSurfaceKey = useCallback(
    (event: React.KeyboardEvent) => {
      const el = surface.current
      if (event.key !== 'Tab' || !el || !marker) return
      const inside = Array.from(el.querySelectorAll<HTMLElement>(TABBABLE)).filter(
        (item) => item.getClientRects().length > 0,
      )
      if (event.shiftKey && document.activeElement === inside[0]) {
        event.preventDefault()
        focusMarker()
      } else if (!event.shiftKey && document.activeElement === inside[inside.length - 1]) {
        event.preventDefault()
        const next = tabbableAfter(marker, el)
        close()
        next?.focus()
      }
    },
    [close, focusMarker, marker],
  )

  /** The focus leaving the popover for anything but its marker closes it. */
  const onSurfaceBlur = useCallback(
    (event: React.FocusEvent) => {
      const to = event.relatedTarget as Node | null
      if (to == null || to === marker || surface.current?.contains(to)) return
      close()
    },
    [close, marker],
  )

  /** Whether anything can actually open this source: a host node, or a web address. */
  const canOpen = useCallback(
    (source: Citation) => {
      if (onOpenSource) return true
      if (renderAnnotation && message && renderAnnotation(source.index, source, message)) return true
      return Boolean(sourceHref(source))
    },
    [message, onOpenSource, renderAnnotation],
  )

  const closePreview = useCallback(() => setPreview(null), [])
  /**
   * A click on a thumbnail, or Enter or Space on it, opens it in full size.
   *
   * React's own handlers on the wrapper rather than listeners an effect attaches: they reach the
   * answer's markup however it was written into the container, and they are in place with the
   * first render.
   */
  const onPreviewClick = useCallback((event: React.MouseEvent) => {
    const image = previewTarget(event.nativeEvent)
    if (!image) return
    event.preventDefault()
    setPreview(previewOf(image))
  }, [])
  const onPreviewKey = useCallback((event: React.KeyboardEvent) => {
    if (event.key !== 'Enter' && event.key !== ' ') return
    const image = previewTarget(event.nativeEvent)
    if (!image) return
    event.preventDefault()
    setPreview(previewOf(image))
  }, [])
  /** The thumbnail the open preview came from, which gets the focus back once the dialog is gone. */
  const previewTrigger = useRef<HTMLElement | null>(null)
  useEffect(() => {
    if (preview) {
      previewTrigger.current = preview.trigger
      return
    }
    const trigger = previewTrigger.current
    previewTrigger.current = null
    // Only when the answer still shows it: a streamed answer may have rebuilt the block since.
    if (trigger?.isConnected) trigger.focus()
  }, [preview])

  const hovered = find(open)
  const opened = find(activated)
  const hostNode =
    opened && message && renderAnnotation
      ? renderAnnotation(opened.index, opened, message)
      : null

  if (plain) {
    return (
      <div className="md md-plain" ref={container}>
        <VisibleText text={text} />
      </div>
    )
  }
  return (
    <div className="md-wrap" onClick={onPreviewClick} onKeyDown={onPreviewKey}>
      <Surface html={initial.current} forward={container} />
      {slots.map((slot) => {
        if (slot.hasAttribute(CODE_COPY_SLOT)) {
          // What is copied is the code itself, not the names of its invisible characters.
          const block = slot.closest('.code-block')?.querySelector('code')
          const code = block ? unmarkedText(block) : ''
          return createPortal(
            <CopyButton
              text={code}
              label={labels.copyCode}
              copiedLabel={labels.copied}
              failedLabel={labels.copyFailed}
            />,
            slot,
            slotKey(slot),
          )
        }
        const index = Number(slot.getAttribute(CITE_SLOT))
        const citation = find(index)
        if (!citation) return null
        // The marker is the anchor of the popover and what the listeners above find by its number.
        return createPortal(
          <Button
            label={String(index)}
            display="label-only"
            appearance="link"
            aria-label={labels.citationMarker(index)}
            data-citation-index={index}
            data-citation-id={citation.id}
            onClick={() => openSource(index)}
          />,
          slot,
          slotKey(slot),
        )
      })}
      {hovered
        ? createPortal(
            <div
              ref={setSurface}
              className={`tl-popover tl-popover--content ${CHAT_POPUP_CLASS}`}
              style={popoverStyle}
              onKeyDown={onSurfaceKey}
              onBlur={onSurfaceBlur}
              {...anchoredOverlayProps}
            >
              <SourcePopover
                citation={hovered}
                labels={labels}
                canOpen={canOpen(hovered)}
                onOpen={() => openSource(hovered.index)}
              />
            </div>,
            document.body,
          )
        : null}
      {hostNode}
      {preview ? <ImagePreview image={preview} labels={labels} onClose={closePreview} /> : null}
    </div>
  )
}

/**
 * What a marker says when the reader looks at it: the source, where it comes from, and the sentence
 * the fact rests on - inside the window of the source it was read in.
 */
export function SourcePopover({
  citation,
  labels,
  onOpen,
  canOpen = true,
}: {
  citation: Citation
  labels: Labels
  onOpen: () => void
  /** False when nothing in this application can open the source; the action is then not offered. */
  canOpen?: boolean
}) {
  const Button = usePart('Button')
  const passage = citation.passage ?? ''
  const detail = sourceDetail(citation)
  const fields = excerptFields(citation.excerpt ?? '', passage)
  const archive = archivedPageHref(useTLDataUrl(), citation.archiveUrl)
  return (
    <div className="cite-popover" role="dialog" aria-label={citation.label || citation.id}>
      <div className="cite-popover-head">
        <span className="source-icon" aria-hidden="true">
          {kindIcon(citation.kind)}
        </span>
        <span className="cite-popover-heading">
          <span className="cite-popover-title">
            <VisibleText text={citation.label || citation.id} />
          </span>
          <span className="cite-popover-origin">
            <VisibleText text={sourceOrigin(citation)} />
            {detail ? (
              <span className="cite-popover-detail">
                <VisibleText text={detail} />
              </span>
            ) : null}
          </span>
        </span>
      </div>
      {fields ? (
        // A structured source has fields, not a sentence: shown as the record it is rather than as
        // a run of grey lines nothing can be highlighted in.
        <dl className="cite-popover-fields">
          {fields.map((field, at) => (
            <div className="cite-popover-field" key={`${field.name}-${at}`}>
              <dt>
                <VisibleText text={field.name} />
              </dt>
              <dd>
                <VisibleText text={field.value} />
              </dd>
            </div>
          ))}
        </dl>
      ) : citation.excerpt ? (
        <p className="cite-popover-excerpt">
          <Excerpt excerpt={citation.excerpt} passage={passage} />
        </p>
      ) : null}
      {canOpen || archive ? (
        <div className="cite-popover-actions">
          {canOpen ? (
            // The label carries its own arrow ("Quelle öffnen →"); nothing is added to it here.
            <Button label={labels.openSource} display="label-only" appearance="link" onClick={onOpen} />
          ) : null}
          {archive ? (
            // What the page said when the agent read it - the live page may have changed since.
            <a
              className="cite-popover-archive"
              href={archive}
              target={LINK_TARGET}
              rel={LINK_REL}
            >
              {labels.archivedCopy(citation.archivedAt ?? '')}
            </a>
          ) : null}
        </div>
      ) : null}
    </div>
  )
}

/**
 * Collapses whitespace runs to one space and lowercases, keeping a map from each normalized
 * character back to its index in the original text. The trailing entry is the original length, so a
 * match that ends at the last character still has an end boundary.
 */
function normalizeWithMap(text: string): { norm: string; map: number[] } {
  let norm = ''
  const map: number[] = []
  let prevSpace = false
  for (let i = 0; i < text.length; i++) {
    const ch = text[i]
    if (/\s/.test(ch)) {
      if (norm.length > 0 && !prevSpace) {
        norm += ' '
        map.push(i)
        prevSpace = true
      }
      continue
    }
    norm += ch.toLowerCase()
    map.push(i)
    prevSpace = false
  }
  map.push(text.length)
  return { norm, map }
}

/**
 * The excerpt with the cited sentence marked inside it.
 *
 * The match is tolerant: the server's verbatim passage and the excerpt window it was cut from can
 * differ in whitespace or case, and an exact substring search then silently found nothing and showed
 * no highlight. We match on a whitespace-collapsed, lowercased form, then highlight the corresponding
 * slice of the original text. A genuinely absent passage still degrades to the plain excerpt.
 */
function Excerpt({ excerpt, passage }: { excerpt: string; passage: string }) {
  const needle = passage.replace(/\s+/g, ' ').trim().toLowerCase()
  if (!needle) return <VisibleText text={excerpt} />
  const { norm, map } = normalizeWithMap(excerpt)
  const at = norm.indexOf(needle)
  if (at < 0) return <VisibleText text={excerpt} />
  const start = map[at]
  const end = map[at + needle.length] ?? excerpt.length
  return (
    <>
      <VisibleText text={excerpt.slice(0, start)} />
      <mark className="cite-passage">
        <VisibleText text={excerpt.slice(start, end)} />
      </mark>
      <VisibleText text={excerpt.slice(end)} />
    </>
  )
}

// Where a source says it comes from lives beside the citation model, so that `sources.tsx` and this
// file do not import each other. Re-exported because it has always been part of this module's API.
export { sourceOrigin } from './citations'
