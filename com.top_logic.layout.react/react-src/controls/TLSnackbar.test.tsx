import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
import { act } from 'react';

/** The SSE listener of the control under test: called with a patch, as the SSE client does. */
const sse = vi.hoisted(() => ({ listeners: new Set<(data: Record<string, unknown>) => void>() }));

vi.mock('../bridge/sse-client', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../bridge/sse-client')>()),
  connect: () => {},
  subscribe: (_controlId: string, listener: (data: Record<string, unknown>) => void) => {
    sse.listeners.add(listener);
  },
  unsubscribe: (_controlId: string, listener: (data: Record<string, unknown>) => void) => {
    sse.listeners.delete(listener);
  },
}));

// The bridge first, as the page loads it: the bridge entry reaches it through modules that the SSE client imports
// as well, and these must see the mocked SSE client.
import { MOUNT_ATTRIBUTE, findMountPoint, mount, unmount } from '../bridge/tl-react-bridge';
import { register, registerPart, RELEASE_GRACE_MS } from 'tl-react-bridge';
import TLSnackbar from './TLSnackbar';
import ButtonPart from './button/ButtonPart';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

const ROOT_ID = 'snackbar';

/** The display time of the messages of the tests. */
const DURATION_MS = 3000;

/** Longer than the fade-out before a dismiss is sent. */
const FADEOUT_MS = 200;

/** The generations of the messages dismissed, in the order of the commands sent. */
let dismissed: unknown[] = [];

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  if (typeof globalThis.CSS === 'undefined') {
    globalThis.CSS = { escape: (value: string) => value } as unknown as typeof CSS;
  }
  registerPart('Button', ButtonPart);
  register('TLSnackbar', TLSnackbar);
});

beforeEach(() => {
  vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout', 'Date'] });
  dismissed = [];
  vi.stubGlobal('fetch', vi.fn(async (_url: string, init?: RequestInit) => {
    const body = JSON.parse(String(init?.body ?? '{}'));
    if (body.command === 'dismiss') {
      dismissed.push(body.arguments.generation);
    }
    return new Response('{}', { status: 200, headers: { 'Content-Type': 'application/json' } });
  }));
});

afterEach(() => {
  act(() => unmount(ROOT_ID));
  findMountPoint(ROOT_ID)?.remove();
  vi.restoreAllMocks();
  vi.unstubAllGlobals();
  vi.useRealTimers();
});

function show(state: Record<string, unknown> = {}): void {
  const element = document.createElement('div');
  element.setAttribute(MOUNT_ATTRIBUTE, ROOT_ID);
  document.body.appendChild(element);
  act(() => mount(ROOT_ID, 'TLSnackbar',
    { visible: true, message: 'First', variant: 'error', duration: DURATION_MS, generation: 1, ...state }, 'w', '/ctx'));
}

/** Delivers a state patch, as the server does after a dismiss or for a new message. */
function patch(state: Record<string, unknown>): void {
  act(() => sse.listeners.forEach(listener => listener(state)));
}

/** Lets the time pass and the commands sent meanwhile reach the server. */
async function pass(ms: number): Promise<void> {
  await act(async () => {
    await vi.advanceTimersByTimeAsync(ms);
  });
}

function snackbar(): HTMLElement | null {
  return document.querySelector<HTMLElement>('.tl-snackbar');
}

function text(): HTMLElement {
  return snackbar()!.querySelector<HTMLElement>('.tl-alert__message')!;
}

function closeButton(): HTMLButtonElement {
  return snackbar()!.querySelector('button')!;
}

/**
 * The pointer enters the given element from outside, or leaves it: React derives its enter and leave events from
 * these. A browser reports a tap by the mouse events of the same names as well, after those of the pointer.
 */
function movePointer(kind: 'over' | 'out', element: Element, pointerType: string): void {
  const init = { bubbles: true, relatedTarget: document.body };
  const pointer = new MouseEvent(`pointer${kind}`, init);
  Object.defineProperty(pointer, 'pointerType', { value: pointerType });
  act(() => {
    element.dispatchEvent(pointer);
    element.dispatchEvent(new MouseEvent(`mouse${kind}`, init));
  });
}

function pointAt(element: Element, pointerType = 'mouse'): void {
  movePointer('over', element, pointerType);
}

function pointAway(element: Element, pointerType = 'mouse'): void {
  movePointer('out', element, pointerType);
}

describe('the display time', () => {
  it('ends with a dismiss naming the message', async () => {
    show();
    await pass(DURATION_MS - 1);
    expect(snackbar()!.dataset.tlState).toBeUndefined();
    await pass(1);
    expect(snackbar()!.dataset.tlState).toBe('exiting');
    await pass(FADEOUT_MS);
    expect(dismissed).toEqual([1]);
    // Faded out until the server answers: the message does not flash up again.
    expect(snackbar()!.dataset.tlState).toBe('exiting');
  });

  it('zero keeps the message', async () => {
    show({ duration: 0 });
    await pass(600_000);
    expect(dismissed).toEqual([]);
  });

  it('stands still while the message is pointed at', async () => {
    show();
    pointAt(text());
    await pass(60_000);
    expect(dismissed).toEqual([]);
    pointAway(text());
    await pass(RELEASE_GRACE_MS + FADEOUT_MS);
    expect(dismissed).toEqual([1]);
  });

  it.each(['touch', 'pen'])('goes on under a %s, which does not leave the message', async (pointerType) => {
    show();
    pointAt(text(), pointerType);
    await pass(DURATION_MS + FADEOUT_MS);
    expect(dismissed).toEqual([1]);
  });

  it('stands still while the focus is within the message', async () => {
    show();
    act(() => closeButton().focus());
    // The pointer passing over the message does not end what the focus holds.
    pointAt(text());
    pointAway(text());
    await pass(60_000);
    expect(dismissed).toEqual([]);
    act(() => closeButton().blur());
    await pass(RELEASE_GRACE_MS + FADEOUT_MS);
    expect(dismissed).toEqual([1]);
  });

  it('is not shortened by a pointer passing over the message', async () => {
    show();
    pointAt(text());
    await pass(100);
    pointAway(text());
    await pass(DURATION_MS - 101);
    expect(snackbar()!.dataset.tlState).toBeUndefined();
    await pass(1 + FADEOUT_MS);
    expect(dismissed).toEqual([1]);
  });
});

describe('a message closed by its button', () => {
  it('is dismissed once, also when the button is pressed again', async () => {
    show();
    act(() => closeButton().click());
    act(() => closeButton().click());
    await pass(DURATION_MS + FADEOUT_MS);
    expect(dismissed).toEqual([1]);
  });

  it('does not keep a later message on the screen', async () => {
    show();
    // The element goes away under the pointer: the browser reports no leave.
    pointAt(closeButton());
    act(() => closeButton().focus());
    act(() => closeButton().click());
    await pass(FADEOUT_MS);
    patch({ visible: false });
    expect(snackbar()).toBeNull();

    await pass(1000);
    patch({ visible: true, message: 'Second', generation: 2 });
    expect(text().textContent).toBe('Second');
    await pass(DURATION_MS + FADEOUT_MS);
    expect(dismissed).toEqual([1, 2]);
  });

  it('does not keep the message waiting behind it on the screen', async () => {
    show();
    pointAt(closeButton());
    act(() => closeButton().click());
    await pass(FADEOUT_MS);
    patch({ message: 'Second', generation: 2 });
    expect(snackbar()!.dataset.tlState).toBeUndefined();
    await pass(DURATION_MS + FADEOUT_MS);
    expect(dismissed).toEqual([1, 2]);
  });
});

describe('a message higher than the window', () => {
  function layout(scrollHeight: number, clientHeight: number): void {
    vi.spyOn(Element.prototype, 'scrollHeight', 'get').mockReturnValue(scrollHeight);
    vi.spyOn(Element.prototype, 'clientHeight', 'get').mockReturnValue(clientHeight);
  }

  it('is a tab stop with a name', () => {
    layout(900, 400);
    show({ content: '<ul><li>Reason</li></ul>' });
    expect(text().tabIndex).toBe(0);
    expect(text().getAttribute('role')).toBe('group');
    expect(text().getAttribute('aria-label')).toBe('Message');
  });

  it('is none while all of it fits', () => {
    layout(400, 400);
    show();
    expect(text().hasAttribute('tabindex')).toBe(false);
    expect(text().hasAttribute('aria-label')).toBe(false);
  });
});
