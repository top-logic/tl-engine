import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
import { act } from 'react';

/** The listeners of the state updates of the mounted controls, by control ID. */
const updates = new Map<string, (patch: Record<string, unknown>) => void>();

vi.mock('../bridge/sse-client', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../bridge/sse-client')>()),
  connect: () => {},
  subscribe: (controlId: string, listener: (patch: Record<string, unknown>) => void) => updates.set(controlId, listener),
  unsubscribe: (controlId: string) => updates.delete(controlId),
}));

// The bridge first, as the page loads it.
import { MOUNT_ATTRIBUTE, findMountPoint, mount, unmount } from '../bridge/tl-react-bridge';
import { React, register, useFocusTrap } from 'tl-react-bridge';
import type { TLCellProps } from 'tl-react-bridge';
import TLDialog from './TLDialog';
import TLDialogManager from './TLDialogManager';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

const MANAGER_ID = 'dialogs';

/** A question whose button has the ID of the question, with the focus of a window. */
const Question: React.FC<TLCellProps> = ({ controlId }) => {
  const ref = React.useRef<HTMLDivElement>(null);
  useFocusTrap(true, ref, 'first');
  return <div ref={ref}><button key={controlId} id={controlId} type="button">Yes</button></div>;
};

function question(controlId: string): Record<string, unknown> {
  return { controlId, module: 'DialogTestQuestion', state: {} };
}

function dialog(controlId: string, child: Record<string, unknown>): Record<string, unknown> {
  return { controlId, module: 'TLDialog', state: { open: true, closeOnBackdrop: false, child } };
}

function update(controlId: string, patch: Record<string, unknown>): void {
  act(() => updates.get(controlId)!(patch));
}

function dialogs(): Element[] {
  return Array.from(document.querySelectorAll('.tl-dialog'));
}

let opener: HTMLButtonElement;

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  // jsdom does not implement CSS.escape. The control IDs of the tests need no escaping.
  if (typeof globalThis.CSS === 'undefined') {
    globalThis.CSS = { escape: (value: string) => value } as unknown as typeof CSS;
  }
  register('TLDialog', TLDialog);
  register('TLDialogManager', TLDialogManager);
  register('DialogTestQuestion', Question);
  // jsdom has no layout, but the focus goes only to an element that is displayed.
  HTMLElement.prototype.getClientRects = () => [{}] as unknown as DOMRectList;
});

beforeEach(() => {
  // Every dialog that closes fades out, as the design system says.
  const computed = window.getComputedStyle.bind(window);
  vi.stubGlobal('getComputedStyle', (element: Element, pseudo?: string | null) => {
    const style = computed(element, pseudo);
    style.animationName = 'fade';
    style.animationDuration = '1s';
    return style;
  });
  opener = document.createElement('button');
  document.body.appendChild(opener);
  opener.focus();
  const element = document.createElement('div');
  element.setAttribute(MOUNT_ATTRIBUTE, MANAGER_ID);
  document.body.appendChild(element);
  act(() => mount(MANAGER_ID, 'TLDialogManager', { dialogs: [] }, 'w', '/ctx'));
  update(MANAGER_ID, { dialogs: [dialog('d1', question('q1'))] });
});

afterEach(() => {
  act(() => unmount(MANAGER_ID));
  findMountPoint(MANAGER_ID)?.remove();
  opener.remove();
  vi.unstubAllGlobals();
});

describe('a question replacing an open one', () => {
  it('leaves a single dialog on the page when it is shown in the same dialog', () => {
    update('d1', { child: question('q2') });
    update(MANAGER_ID, { dialogs: [dialog('d1', question('q2'))] });

    expect(dialogs()).toHaveLength(1);
    expect(document.getElementById('q1')).toBeNull();
    expect(document.getElementById('q2')).not.toBeNull();
  });

  it('takes the focus, and gives it back to the opener when it is answered', () => {
    expect(document.activeElement?.id).toBe('q1');

    update('d1', { child: question('q2') });
    expect(document.activeElement?.id).toBe('q2');

    update(MANAGER_ID, { dialogs: [] });
    expect(document.activeElement).toBe(opener);
  });

  it('would stand beside the former one in a dialog of its own, which fades out', () => {
    update(MANAGER_ID, { dialogs: [dialog('d2', question('q2'))] });

    expect(dialogs()).toHaveLength(2);
  });
});
