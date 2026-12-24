/**
 * Adapts the document an embedded frame shows - a viewer of a library that runs in a frame of the same
 * origin (the PDF.js viewer of TLPdfViewer) and is adapted by a style sheet of the engine instead of a
 * change of its files: the style sheet, and the size of an element of the viewer that the style sheet
 * places other content by.
 */

/** Attribute marking the style sheet link added by {@link addFrameStyleSheet}. */
export const FRAME_STYLE_ATTRIBUTE = 'data-tl-frame-style';

/**
 * Adds a link to the style sheet at the given address to the document of the frame, unless it holds
 * that link already. Does nothing while the frame shows no document that can be reached (not yet
 * parsed, or of another origin).
 *
 * <p>A frame loading another document starts without the link, so the caller adds it on every load of
 * the frame. Calling it more often is harmless.</p>
 */
export function addFrameStyleSheet(frame: HTMLIFrameElement | null, href: string): void {
  let doc: Document | null = null;
  try {
    doc = frame?.contentDocument ?? null;
  } catch {
    // A document of another origin cannot be styled.
    return;
  }
  if (doc == null || doc.documentElement == null) {
    return;
  }
  const present = Array.from(doc.querySelectorAll<HTMLLinkElement>(`link[${FRAME_STYLE_ATTRIBUTE}]`))
    .some(link => link.getAttribute('href') === href);
  if (present) {
    return;
  }
  const link = doc.createElement('link');
  link.rel = 'stylesheet';
  link.href = href;
  link.setAttribute(FRAME_STYLE_ATTRIBUTE, '');
  (doc.head ?? doc.documentElement).appendChild(link);
}

/** Attribute marking the root of a frame document whose element {@link followBlockSize} observes, with the property it writes. */
export const FRAME_SIZE_ATTRIBUTE = 'data-tl-frame-size';

/**
 * Writes the block size (the height, in a horizontal writing mode) of an element of the frame's document
 * to a custom property of that document's root, in pixels, and again whenever it changes - for a viewer
 * that places its content below a bar through a property holding the bar's height, where the bar may
 * grow (the toolbar of the PDF.js viewer wrapping into a second row).
 *
 * <p>Does nothing while the frame shows no document that can be reached, or one without such an
 * element. The observer belongs to the window of the frame and ends with its document; a frame loading
 * another document starts without it, so the caller calls this on every load of the frame. Calling it
 * more often is harmless.</p>
 *
 * @param frame The frame whose document holds the element.
 * @param selector The selector of the element in the frame's document.
 * @param property The custom property set on the root of the frame's document.
 */
export function followBlockSize(frame: HTMLIFrameElement | null, selector: string, property: string): void {
  let doc: Document | null = null;
  let win: (Window & { ResizeObserver?: typeof ResizeObserver }) | null = null;
  try {
    doc = frame?.contentDocument ?? null;
    win = frame?.contentWindow ?? null;
  } catch {
    // A document of another origin cannot be observed.
    return;
  }
  const root = doc?.documentElement;
  const element = doc?.querySelector<HTMLElement>(selector);
  const Observer = win?.ResizeObserver;
  if (root == null || element == null || Observer == null) {
    return;
  }
  const marks = (root.getAttribute(FRAME_SIZE_ATTRIBUTE) ?? '').split(' ').filter(mark => mark !== '');
  if (marks.includes(property)) {
    return;
  }
  root.setAttribute(FRAME_SIZE_ATTRIBUTE, [...marks, property].join(' '));
  const write = () => root.style.setProperty(property, element.getBoundingClientRect().height + 'px');
  new Observer(write).observe(element);
  write();
}
