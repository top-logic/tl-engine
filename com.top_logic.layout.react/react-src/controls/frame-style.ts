/**
 * Adds a style sheet of the engine to the document an embedded frame shows - for a viewer of a library
 * that runs in a frame of the same origin (the PDF.js viewer of TLPdfViewer) and is adapted by a style
 * sheet instead of a change of its files.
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
