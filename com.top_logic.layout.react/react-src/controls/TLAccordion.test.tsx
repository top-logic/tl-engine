// TLAccordion when sections disappear: the focus, and an accordion without any section.

import { describe, it, expect, vi, afterEach, beforeAll } from 'vitest';
import { act } from 'react';

/** The listeners the controls subscribed, by control ID. */
const listeners = vi.hoisted(() => new Map<string, (patch: Record<string, unknown>) => void>());

vi.mock('../bridge/sse-client', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../bridge/sse-client')>()),
  connect: () => {},
  subscribe: (id: string, listener: (patch: Record<string, unknown>) => void) => { listeners.set(id, listener); },
  unsubscribe: (id: string) => { listeners.delete(id); },
}));

// The bridge first, as the page loads it: these modules must see the mocked SSE client.
import { MOUNT_ATTRIBUTE, findMountPoint, mount, unmount } from '../bridge/tl-react-bridge';
import { React, register } from 'tl-react-bridge';
import TLAccordion from './TLAccordion';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

const ROOT_ID = 'accordion';

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  register('TLAccordion', TLAccordion);
  register('TestInput', () => <input />);
});

afterEach(() => {
  act(() => unmount(ROOT_ID));
  findMountPoint(ROOT_ID)?.remove();
});

function draw(state: Record<string, unknown>): HTMLElement {
  const element = document.createElement('div');
  element.setAttribute(MOUNT_ATTRIBUTE, ROOT_ID);
  document.body.appendChild(element);
  act(() => mount(ROOT_ID, 'TLAccordion', state, 'w', '/ctx'));
  return element;
}

describe('the focus when a section disappears', () => {
  const section = (id: string, hidden = false) => ({
    id, label: id, hidden, expanded: true, content: { controlId: `content-${id}`, module: 'TestInput', state: {} },
  });

  /** Takes over a change of the sections, and waits for the hand-over of the focus. */
  const receive = async (sections: unknown[]) => {
    act(() => listeners.get(ROOT_ID)!({ sections }));
    await act(() => new Promise<void>(resolve => setTimeout(resolve, 0)));
  };

  it('goes to the header of the section at its place, else to the last one', async () => {
    const root = draw({ sections: [section('a'), section('b'), section('c')] });
    const headers = () => root.querySelectorAll<HTMLElement>('.tl-accordion__trigger');
    act(() => headers()[1].focus());

    await receive([section('a'), section('b', true), section('c')]);
    expect(document.activeElement).toBe(headers()[1]);
    expect(document.activeElement!.textContent).toBe('c');

    await receive([section('a'), section('b', true), section('c', true)]);
    expect(document.activeElement).toBe(headers()[0]);
  });

  it('goes from the content of the section to a header', async () => {
    const root = draw({ sections: [section('a'), section('b')] });
    act(() => root.querySelector('input')!.focus());

    await receive([section('a', true), section('b')]);
    expect(document.activeElement).toBe(root.querySelector('.tl-accordion__trigger'));
  });
});

describe('an accordion whose sections are all hidden', () => {
  it('displays nothing, not even its border', () => {
    const section = (hidden: boolean) => ({ id: 'a', label: 'a', hidden });
    const root = draw({ sections: [section(true)] }).firstElementChild as HTMLElement;
    expect(root.hidden).toBe(true);

    act(() => listeners.get(ROOT_ID)!({ sections: [section(false)] }));
    expect(root.hidden).toBe(false);
  });
});
