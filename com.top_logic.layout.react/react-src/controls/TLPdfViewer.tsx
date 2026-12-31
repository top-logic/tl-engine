import { React, useTLState, useTLDataUrl, useI18N, useFill, rootClassName } from 'tl-react-bridge';
import type { TLCellProps } from 'tl-react-bridge';
import { addFrameStyleSheet, followBlockSize } from './frame-style';

/** Name of the event PDF.js dispatches on the embedding page before it reads its options. */
const WEBVIEWERLOADED = 'webviewerloaded';

/** PDF.js option selecting the annotation editor mode the viewer starts with. */
const ANNOTATION_EDITOR_MODE = 'annotationEditorMode';

/** Value of {@link ANNOTATION_EDITOR_MODE} that disables the annotation editors (PDF.js {@code AnnotationEditorType.DISABLE}). */
const ANNOTATION_EDITOR_DISABLE = -1;

/** PDF.js option holding the language of the viewer, by default the one of the browser. */
const LOCALE_PROPERTIES = 'localeProperties';

/** The part of the PDF.js viewer window that is accessed when the viewer has loaded. */
interface PdfJsWindow {
  PDFViewerApplicationOptions?: {
    set(name: string, value: unknown): void;
  };
}

/**
 * The style sheet of the engine for the viewer (relative to the context path), which adapts PDF.js -
 * e.g. its toolbar to a device used by finger - without a change of the files of the library.
 */
const VIEWER_STYLE_SHEET = 'style/pdfjs-viewer.css';

/** The toolbar of the PDF.js viewer, which wraps into a second row on a narrow touch screen. */
const VIEWER_TOOLBAR = '#toolbarContainer';

/**
 * The custom property of the viewer's document holding the height of {@link VIEWER_TOOLBAR}, read by
 * the style sheet {@link VIEWER_STYLE_SHEET} to place the pages and the side bar below the toolbar.
 */
const TOOLBAR_HEIGHT_PROPERTY = '--engine-toolbar-height';

/** Adapts the viewer in the given frame: the style sheet of the engine and the height of its toolbar. */
function adaptViewer(frame: HTMLIFrameElement | null, styleSheet: string): void {
  addFrameStyleSheet(frame, styleSheet);
  followBlockSize(frame, VIEWER_TOOLBAR, TOOLBAR_HEIGHT_PROPERTY);
}

const I18N_KEYS = {
  'js.pdfViewer.title': 'PDF document',
  'js.pdfViewer.noDocument': 'No document available',
};

/**
 * Displays a PDF document inline using the bundled Mozilla PDF.js viewer.
 *
 * The PDF bytes are served by {@code ReactPdfViewerControl} from the {@code /react-api/data}
 * endpoint. Rather than relying on the browser's native PDF handling (which many browsers are
 * configured to download instead of render), the document is shown through {@code
 * html/pdfjs/web/viewer.html}, which renders to a canvas regardless of browser settings - the same
 * approach as the legacy {@code DisplayPDFControl}.
 *
 * Takes part in the fill contract: the viewer spans the height its container offers, so that the
 * document is read in the space the surrounding panel has rather than in a fixed-height frame.
 *
 * The viewer's {@code file} parameter points back at the (same-origin, session-authenticated) data
 * endpoint; a {@code rev} parameter carries {@code dataRevision} so a replaced document is re-fetched
 * rather than served from cache.
 *
 * Unless the state property {@code editable} is set, the document is only displayed: when PDF.js
 * announces its start with the event {@code webviewerloaded} on the embedding page, the viewer of this
 * control's own frame is configured without annotation editors, so that its toolbar offers no tools to
 * highlight, write, draw or add images. Paging, zoom, search, sidebar, print and download remain.
 *
 * At the same moment, the viewer is given the language of the page (`<html lang>`), so that its toolbar
 * speaks the language of the user rather than the one of the browser.
 *
 * The viewer's frame is of the same origin, so the control adds the engine's style sheet for the viewer
 * ({@link VIEWER_STYLE_SHEET}) to the document of the frame: as soon as PDF.js announces its start, so
 * that the viewer is not drawn first without it, and again whenever the frame has loaded a document.
 */
const TLPdfViewer: React.FC<TLCellProps> = ({ controlId }) => {
  const state = useTLState();
  const dataUrl = useTLDataUrl();

  const hasPdf = !!state.hasPdf;
  const dataRevision: number = (state.dataRevision as number) ?? 0;
  const editable = !!state.editable;

  const frameRef = React.useRef<HTMLIFrameElement>(null);

  // The data URL has the form "<contextPath>/react-api/data?controlId=...&windowName=...".
  // Derive the context path from it so the PDF.js viewer can be addressed without extra config.
  const apiMarker = 'react-api/';
  const markerIndex = dataUrl.indexOf(apiMarker);
  const contextBase = markerIndex >= 0 ? dataUrl.slice(0, markerIndex) : dataUrl;
  const styleSheet = contextBase + VIEWER_STYLE_SHEET;

  // PDF.js dispatches 'webviewerloaded' on the document of the embedding page each time the frame
  // loads a viewer (also after a document change reloads the frame); its options are still open then.
  React.useEffect(() => {
    const onViewerLoaded = (event: Event) => {
      const source = (event as CustomEvent<{ source?: unknown }>).detail?.source;
      const frame = frameRef.current;
      if (frame == null || source == null || source !== frame.contentWindow) {
        return;
      }
      adaptViewer(frame, styleSheet);
      const options = (source as PdfJsWindow).PDFViewerApplicationOptions;
      const lang = document.documentElement.lang;
      if (lang) {
        options?.set(LOCALE_PROPERTIES, { lang });
      }
      if (!editable) {
        options?.set(ANNOTATION_EDITOR_MODE, ANNOTATION_EDITOR_DISABLE);
      }
    };
    document.addEventListener(WEBVIEWERLOADED, onViewerLoaded);
    return () => document.removeEventListener(WEBVIEWERLOADED, onViewerLoaded);
  }, [editable, styleSheet]);

  const t = useI18N(I18N_KEYS);
  const fillClass = useFill(true);

  // Bust caches when the document is replaced so PDF.js loads the current revision.
  const fileUrl = dataUrl + '&rev=' + dataRevision;
  const viewerUrl = contextBase + 'html/pdfjs/web/viewer.html?file=' + encodeURIComponent(fileUrl);

  if (!hasPdf) {
    return (
      <div id={controlId} className={rootClassName(state, 'tl-media', fillClass)}>
        <div className="tl-status">{t['js.pdfViewer.noDocument']}</div>
      </div>
    );
  }

  return (
    <div id={controlId} className={rootClassName(state, 'tl-media', fillClass)}>
      <iframe
        ref={frameRef}
        className="tl-media__frame"
        src={viewerUrl}
        title={t['js.pdfViewer.title']}
        onLoad={() => adaptViewer(frameRef.current, styleSheet)}
      />
    </div>
  );
};

export default TLPdfViewer;
