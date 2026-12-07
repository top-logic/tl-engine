import React, { act } from 'react';
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';

/**
 * The SSE listeners subscribed by the bridge, by control ID. Delivering an event to a control
 * calls its listeners like the SSE client does.
 */
const sse = vi.hoisted(() => {
  const listeners = new Map<string, Set<(data: Record<string, unknown>) => void>>();
  return {
    listeners,
    deliver(controlId: string, data: Record<string, unknown>): void {
      for (const listener of listeners.get(controlId) ?? []) {
        listener(data);
      }
    },
  };
});

vi.mock('./sse-client', async (importOriginal) => ({
  ...(await importOriginal<typeof import('./sse-client')>()),
  connect: () => {},
  subscribe: (controlId: string, listener: (data: Record<string, unknown>) => void) => {
    let set = sse.listeners.get(controlId);
    if (!set) {
      set = new Set();
      sse.listeners.set(controlId, set);
    }
    set.add(listener);
  },
  unsubscribe: (controlId: string, listener: (data: Record<string, unknown>) => void) => {
    const set = sse.listeners.get(controlId);
    set?.delete(listener);
    if (set?.size === 0) {
      sse.listeners.delete(controlId);
    }
  },
}));

import { MOUNT_ATTRIBUTE, findMountPoint, mount, unmount } from './tl-react-bridge';
import { register } from './registry';
import TLChild from './TLChild';
import { FOCUS_STATE, focusTargetProps, useFocusEntry } from './focus-request';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

/** Fresh control IDs, so that the module-global registries of one test do not leak into another. */
let serial = 0;
function nextId(prefix: string): string {
  return prefix + (++serial);
}

/** A form with a button before its two fields. */
const TestForm: React.FC<{ controlId: string; state: Record<string, unknown> }> = ({ controlId }) => (
  <div id={controlId}>
    <button type="button" className="action">Action</button>
    <input className="first" defaultValue="" />
    <input className="second" defaultValue="" />
  </div>
);

/** A composer with a search field before its message field, which it marks as focus target. */
const TestComposer: React.FC<{ controlId: string; state: Record<string, unknown> }> = ({ controlId, state }) => (
  <div id={controlId}>
    <input className="search" defaultValue="" />
    <textarea className="message" defaultValue={String(state.draft ?? '')} {...focusTargetProps} />
  </div>
);

/**
 * A grid of two rows with a field each, naming the field of its selected row as focus entry, after
 * the fields given as `before`.
 */
const TestGridForm: React.FC<{ controlId: string; state: Record<string, unknown> }> = ({ controlId, state }) => {
  const gridRef = React.useRef<HTMLDivElement>(null);
  useFocusEntry(() => gridRef.current,
    () => (state.selected ? gridRef.current!.querySelector<HTMLElement>('.' + String(state.selected)) : null));
  return (
    <div id={controlId}>
      {state.before ? <input className="before" defaultValue="" /> : null}
      <div ref={gridRef}>
        <input className="row1" defaultValue="" />
        <input className="row2" defaultValue="" />
      </div>
    </div>
  );
};

/** A list of buttons, without any form field. */
const TestButtons: React.FC<{ controlId: string; state: Record<string, unknown> }> = ({ controlId }) => (
  <div id={controlId}>
    <button type="button" className="only">Only</button>
  </div>
);

/** A parent rendering its child. */
const TestFrame: React.FC<{ controlId: string; state: Record<string, unknown> }> = ({ controlId, state }) => (
  <div id={controlId}>
    <TLChild control={state.child} />
  </div>
);

const mounted: string[] = [];

/** Mounts the given component with the given state as top-level control. */
function mountControl(module: string, state: Record<string, unknown>): string {
  const id = nextId('root');
  const element = document.createElement('div');
  element.setAttribute(MOUNT_ATTRIBUTE, id);
  document.body.appendChild(element);
  act(() => mount(id, module, state, 'w', '/ctx'));
  mounted.push(id);
  return id;
}

/** Mounts a frame around a child control of the given component with the given state. */
function mountChild(module: string, state: Record<string, unknown>): string {
  const child = nextId('child');
  mountControl('TestFrame', { child: { controlId: child, module, state } });
  return child;
}

function query(controlId: string, selector: string): Element {
  return document.getElementById(controlId)!.querySelector(selector)!;
}

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  // The DOM observer of the bridge looks for mounts below a removed element with CSS.escape, which
  // jsdom does not implement. The control IDs of the tests need no escaping.
  if (typeof globalThis.CSS === 'undefined') {
    globalThis.CSS = { escape: (value: string) => value } as unknown as typeof CSS;
  }
  register('TestForm', TestForm);
  register('TestComposer', TestComposer);
  register('TestButtons', TestButtons);
  register('TestGridForm', TestGridForm);
  register('TestFrame', TestFrame);
});

beforeEach(() => {
  // jsdom lays nothing out; every element counts as shown.
  vi.spyOn(Element.prototype, 'getClientRects').mockReturnValue([new DOMRect()] as unknown as DOMRectList);
  (document.activeElement as HTMLElement | null)?.blur?.();
});

afterEach(async () => {
  for (const id of mounted.splice(0)) {
    act(() => unmount(id));
    findMountPoint(id)?.remove();
  }
  vi.restoreAllMocks();
  // Lets the DOM observer of the bridge see the removals while the test environment exists.
  await Promise.resolve();
});

describe('a focus request of the server', () => {
  it('focuses nothing without a request', () => {
    mountChild('TestForm', {});
    expect(document.activeElement).toBe(document.body);
  });

  it('focuses the first form field of a child control', () => {
    const child = mountChild('TestForm', {});
    act(() => sse.deliver(child, { [FOCUS_STATE]: 1 }));
    expect(document.activeElement).toBe(query(child, '.first'));
  });

  it('focuses the first form field of a top-level control', () => {
    const root = mountControl('TestForm', {});
    act(() => sse.deliver(root, { [FOCUS_STATE]: 1 }));
    expect(document.activeElement).toBe(query(root, '.first'));
  });

  it('focuses a control that is rendered with the request', () => {
    const child = mountChild('TestForm', { [FOCUS_STATE]: 1 });
    expect(document.activeElement).toBe(query(child, '.first'));
  });

  it('focuses the marked target instead of the first field, with the caret at the end', () => {
    const child = mountChild('TestComposer', { draft: 'Kept draft' });
    act(() => sse.deliver(child, { [FOCUS_STATE]: 1 }));

    const message = query(child, '.message') as HTMLTextAreaElement;
    expect(document.activeElement).toBe(message);
    expect(message.value).toBe('Kept draft');
    expect(message.selectionStart).toBe('Kept draft'.length);
    expect(message.selectionEnd).toBe('Kept draft'.length);
  });

  it('focuses the entry of the component its first form field lies in', () => {
    const child = mountChild('TestGridForm', { selected: 'row2' });
    act(() => sse.deliver(child, { [FOCUS_STATE]: 1 }));
    expect(document.activeElement).toBe(query(child, '.row2'));
  });

  it('follows the entry the component names when the request arrives', () => {
    const child = mountChild('TestGridForm', { selected: 'row2' });
    act(() => sse.deliver(child, { selected: 'row1', [FOCUS_STATE]: 1 }));
    expect(document.activeElement).toBe(query(child, '.row1'));
  });

  it('focuses a form field in front of a component naming an entry', () => {
    const child = mountChild('TestGridForm', { before: true, selected: 'row2' });
    act(() => sse.deliver(child, { [FOCUS_STATE]: 1 }));
    expect(document.activeElement).toBe(query(child, '.before'));
  });

  it('focuses the first form field of a component naming no entry', () => {
    const child = mountChild('TestGridForm', {});
    act(() => sse.deliver(child, { [FOCUS_STATE]: 1 }));
    expect(document.activeElement).toBe(query(child, '.row1'));
  });

  it('focuses the first focusable element of a control without form field', () => {
    const child = mountChild('TestButtons', {});
    act(() => sse.deliver(child, { [FOCUS_STATE]: 1 }));
    expect(document.activeElement).toBe(query(child, '.only'));
  });

  it('focuses again for a second request', () => {
    const child = mountChild('TestForm', {});
    act(() => sse.deliver(child, { [FOCUS_STATE]: 1 }));
    expect(document.activeElement).toBe(query(child, '.first'));

    (query(child, '.second') as HTMLElement).focus();
    act(() => sse.deliver(child, { [FOCUS_STATE]: 2 }));
    expect(document.activeElement).toBe(query(child, '.first'));
  });

  it('does not focus again for a request it has answered', () => {
    const child = mountChild('TestForm', {});
    act(() => sse.deliver(child, { [FOCUS_STATE]: 1 }));

    (query(child, '.second') as HTMLElement).focus();
    act(() => sse.deliver(child, { other: 'change' }));
    expect(document.activeElement).toBe(query(child, '.second'));
  });
});
