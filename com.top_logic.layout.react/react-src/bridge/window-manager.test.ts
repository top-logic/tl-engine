import { afterEach, describe, expect, it, vi } from 'vitest';

/** The parameter naming the window; spelled out to check the wire name. */
const WINDOW_PARAM = 'tl-window';

/** A window name in the form the server creates one. */
const WINDOW_ID = 'v0123456789abcdef';

/** Loads the module afresh, for a page of the application at the context path "/ctx". */
async function load(): Promise<typeof import('./window-manager')> {
  document.body.dataset.contextPath = '/ctx';
  vi.resetModules();
  return import('./window-manager');
}

describe('a window opened by the server', () => {
  afterEach(() => {
    delete document.body.dataset.contextPath;
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
  });

  it('is loaded under the view application with its name as parameter', async () => {
    const { windowUrl } = await load();

    expect(windowUrl(WINDOW_ID)).toBe(`/ctx/view/?${WINDOW_PARAM}=${WINDOW_ID}`);
  });

  it('is opened under that URL and with its name', async () => {
    const { handleWindowOpen } = await load();
    vi.stubGlobal('fetch', vi.fn(() => new Promise(() => {})));
    // A blocked popup: the page keeps no window it would have to poll.
    const open = vi.spyOn(window, 'open').mockReturnValue(null);

    handleWindowOpen({
      targetWindowId: 'v00000000000000ff', windowId: WINDOW_ID, width: 400, height: 300, title: 'T',
      resizable: true,
    });

    expect(open).toHaveBeenCalledOnce();
    expect(open.mock.calls[0][0]).toBe(`/ctx/view/?${WINDOW_PARAM}=${WINDOW_ID}`);
    expect(open.mock.calls[0][1]).toBe(WINDOW_ID);
  });
});
