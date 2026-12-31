import { afterAll, afterEach, beforeAll, describe, expect, it, vi } from 'vitest';
import { act } from 'react';

// The PDF viewer shows the annotation tools of PDF.js only when it is editable.

vi.mock('../bridge/sse-client', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../bridge/sse-client')>()),
  connect: () => {},
  subscribe: () => {},
  unsubscribe: () => {},
}));

// The bridge first, as the page loads it, so that the modules it imports see the mocked SSE client.
import { MOUNT_ATTRIBUTE, findMountPoint, mount, unmount } from '../bridge/tl-react-bridge';
import { register } from 'tl-react-bridge';
import TLPdfViewer from './TLPdfViewer';
import { FRAME_STYLE_ATTRIBUTE } from './frame-style';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

const CONTROL_ID = 'pdf';

/** The event PDF.js dispatches on the embedding page when its viewer starts. */
const WEBVIEWERLOADED = 'webviewerloaded';

/** The PDF.js option that selects the annotation editor mode. */
const ANNOTATION_EDITOR_MODE = 'annotationEditorMode';

/** The PDF.js option holding the language of the viewer. */
const LOCALE_PROPERTIES = 'localeProperties';

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  register('TLPdfViewer', TLPdfViewer);
});

afterEach(() => {
  act(() => unmount(CONTROL_ID));
  findMountPoint(CONTROL_ID)?.remove();
  vi.unstubAllGlobals();
});

afterAll(() => {
  document.body.replaceChildren();
});

/** Mounts a viewer showing a document with the given state and answers its frame. */
function mountViewer(state: Record<string, unknown>): HTMLIFrameElement {
  vi.stubGlobal('fetch', vi.fn(async () =>
    new Response('{}', { status: 200, headers: { 'Content-Type': 'application/json' } })));
  const element = document.createElement('div');
  element.setAttribute(MOUNT_ATTRIBUTE, CONTROL_ID);
  document.body.appendChild(element);
  act(() => mount(CONTROL_ID, 'TLPdfViewer', { hasPdf: true, dataRevision: 0, ...state }, 'w', '/ctx'));
  const frame = element.querySelector('iframe')!;
  // jsdom loads no viewer into the frame: give it the empty document a loaded viewer page has.
  replaceDocument(frame);
  return frame;
}

/** Replaces the document of the frame by an empty one, as loading another document does. */
function replaceDocument(frame: HTMLIFrameElement): void {
  const doc = frame.contentDocument!;
  doc.open();
  doc.write('<!DOCTYPE html><html><head></head><body></body></html>');
  doc.close();
}

/**
 * Gives the window the options store of a PDF.js viewer and announces the viewer's start from it,
 * as PDF.js does. Answers the options set during the announcement.
 */
function announceViewer(source: Window): Map<string, unknown> {
  const options = new Map<string, unknown>();
  (source as unknown as Record<string, unknown>).PDFViewerApplicationOptions = {
    set: (name: string, value: unknown) => options.set(name, value),
  };
  document.dispatchEvent(new CustomEvent(WEBVIEWERLOADED, {
    bubbles: true,
    cancelable: true,
    detail: { source },
  }));
  return options;
}

/** A window of another frame on the page. */
function foreignWindow(): Window {
  const frame = document.createElement('iframe');
  document.body.appendChild(frame);
  return frame.contentWindow!;
}

describe('a PDF viewer', () => {
  it('disables the annotation editors of the viewer in its own frame by default', () => {
    const frame = mountViewer({});

    const options = announceViewer(frame.contentWindow!);

    expect(options.get(ANNOTATION_EDITOR_MODE)).toBe(-1);
  });

  it('disables the annotation editors again when a replaced document reloads the viewer', () => {
    const frame = mountViewer({});
    announceViewer(frame.contentWindow!);

    act(() => mount(CONTROL_ID, 'TLPdfViewer', { hasPdf: true, dataRevision: 1 }, 'w', '/ctx'));
    const reloaded = findMountPoint(CONTROL_ID)!.querySelector('iframe')!;
    const options = announceViewer(reloaded.contentWindow!);

    expect(options.get(ANNOTATION_EDITOR_MODE)).toBe(-1);
  });

  it('keeps the annotation editors when it is editable', () => {
    const frame = mountViewer({ editable: true });

    const options = announceViewer(frame.contentWindow!);

    expect(options.has(ANNOTATION_EDITOR_MODE)).toBe(false);
  });

  it('ignores the start of a viewer in another frame', () => {
    mountViewer({});

    const options = announceViewer(foreignWindow());

    expect(options.has(ANNOTATION_EDITOR_MODE)).toBe(false);
  });

  it('gives the viewer the language of the page', () => {
    document.documentElement.lang = 'de';
    try {
      const options = announceViewer(mountViewer({}).contentWindow!);

      expect(options.get(LOCALE_PROPERTIES)).toEqual({ lang: 'de' });
    } finally {
      document.documentElement.removeAttribute('lang');
    }
  });

  it('leaves the language to the viewer on a page that names none', () => {
    const options = announceViewer(mountViewer({}).contentWindow!);

    expect(options.has(LOCALE_PROPERTIES)).toBe(false);
  });

  it('stops listening when it is removed', () => {
    const frame = mountViewer({});
    const source = frame.contentWindow!;

    act(() => unmount(CONTROL_ID));
    const options = announceViewer(source);

    expect(options.has(ANNOTATION_EDITOR_MODE)).toBe(false);
  });
});

describe('the style sheet of the engine for the viewer', () => {
  /** The links to the engine's style sheet in the document the frame shows. */
  function styleLinks(frame: HTMLIFrameElement): string[] {
    return Array.from(frame.contentDocument!.querySelectorAll(`link[${FRAME_STYLE_ATTRIBUTE}]`))
      .map(link => link.getAttribute('href')!);
  }

  it('is added to the document of the frame once the frame has loaded, and only once', () => {
    const frame = mountViewer({});
    expect(styleLinks(frame)).toEqual([]);

    frame.dispatchEvent(new Event('load'));
    frame.dispatchEvent(new Event('load'));

    expect(styleLinks(frame)).toHaveLength(1);
    expect(styleLinks(frame)[0]).toMatch(/style\/pdfjs-viewer\.css$/);
  });

  it('is added again when the frame has loaded another document', () => {
    const frame = mountViewer({});
    frame.dispatchEvent(new Event('load'));

    replaceDocument(frame);
    expect(styleLinks(frame)).toEqual([]);
    frame.dispatchEvent(new Event('load'));

    expect(styleLinks(frame)).toHaveLength(1);
  });

  it('is added as soon as the viewer starts, also in an editable viewer', () => {
    const frame = mountViewer({ editable: true });

    announceViewer(frame.contentWindow!);

    expect(styleLinks(frame)).toHaveLength(1);
  });

  it('is not added to the viewer of another frame', () => {
    mountViewer({});
    const foreign = foreignWindow();

    announceViewer(foreign);

    expect(foreign.document.querySelectorAll(`link[${FRAME_STYLE_ATTRIBUTE}]`)).toHaveLength(0);
  });
});

describe('the height of the viewer toolbar', () => {
  /** The property of the viewer's document holding the height of its toolbar (TLPdfViewer). */
  const TOOLBAR_HEIGHT_PROPERTY = '--engine-toolbar-height';

  /**
   * Gives the frame's document the toolbar of a PDF.js viewer of the given height and its window a
   * ResizeObserver, which jsdom lacks. Answers a function changing the height and reporting the change.
   */
  function viewerToolbar(frame: HTMLIFrameElement, height: number): (newHeight: number) => void {
    const doc = frame.contentDocument!;
    const toolbar = doc.createElement('div');
    toolbar.id = 'toolbarContainer';
    doc.body.appendChild(toolbar);
    let current = height;
    toolbar.getBoundingClientRect = () => ({ height: current } as DOMRect);
    const callbacks: (() => void)[] = [];
    (frame.contentWindow as unknown as Record<string, unknown>).ResizeObserver = class {
      constructor(callback: () => void) { callbacks.push(callback); }
      observe(): void {}
      disconnect(): void {}
    };
    return (newHeight: number) => {
      current = newHeight;
      callbacks.forEach(callback => callback());
    };
  }

  function written(frame: HTMLIFrameElement): string {
    return frame.contentDocument!.documentElement.style.getPropertyValue(TOOLBAR_HEIGHT_PROPERTY);
  }

  it('is written to the root of the viewer and follows the toolbar wrapping into a second row', () => {
    const frame = mountViewer({ editable: true });
    const resize = viewerToolbar(frame, 48);

    announceViewer(frame.contentWindow!);
    expect(written(frame)).toBe('48px');

    resize(93);
    expect(written(frame)).toBe('93px');
  });

  it('is observed once, however often the viewer is announced and the frame loaded', () => {
    const frame = mountViewer({});
    viewerToolbar(frame, 48);
    let observers = 0;
    const Observer = (frame.contentWindow as unknown as { ResizeObserver: new (callback: () => void) => unknown })
      .ResizeObserver;
    (frame.contentWindow as unknown as Record<string, unknown>).ResizeObserver = class extends (Observer as never as
      new (callback: () => void) => object) {
      constructor(callback: () => void) { super(callback); observers++; }
    };

    announceViewer(frame.contentWindow!);
    frame.dispatchEvent(new Event('load'));
    frame.dispatchEvent(new Event('load'));

    expect(observers).toBe(1);
  });

  it('is observed again in the document of a reloaded viewer', () => {
    const frame = mountViewer({});
    viewerToolbar(frame, 48);
    frame.dispatchEvent(new Event('load'));

    replaceDocument(frame);
    viewerToolbar(frame, 93);
    frame.dispatchEvent(new Event('load'));

    expect(written(frame)).toBe('93px');
  });
});
