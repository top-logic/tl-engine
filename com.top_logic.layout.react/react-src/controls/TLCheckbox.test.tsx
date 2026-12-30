import { afterEach, beforeAll, describe, expect, it, vi } from 'vitest';
import { act } from 'react';

// A box labelled by a control, as a value of a column filter is.

vi.mock('../bridge/sse-client', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../bridge/sse-client')>()),
  connect: () => {},
  subscribe: () => {},
  unsubscribe: () => {},
}));

// The bridge first, as the page loads it, so that the modules it imports see the mocked SSE client.
import { MOUNT_ATTRIBUTE, findMountPoint, mount, unmount } from '../bridge/tl-react-bridge';
import { CMD_VALUE_CHANGED, register, registerPart } from 'tl-react-bridge';
import TLCheckbox from './TLCheckbox';
import TLResourceCell from './TLResourceCell';
import CheckboxPart from './form/CheckboxPart';
import FieldValuePart from './form/FieldValuePart';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

const CONTROL_ID = 'box';

const LABEL_ID = 'name';

let sent: { command: string; args: Record<string, unknown> }[] = [];

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  registerPart('Checkbox', CheckboxPart);
  registerPart('FieldValue', FieldValuePart);
  register('TLResourceCell', TLResourceCell);
  register('TLCheckbox', TLCheckbox);
});

afterEach(() => {
  act(() => unmount(CONTROL_ID));
  findMountPoint(CONTROL_ID)?.remove();
  vi.unstubAllGlobals();
});

function mountBox(state: Record<string, unknown>): HTMLInputElement {
  sent = [];
  vi.stubGlobal('fetch', vi.fn(async (_url: string, init?: RequestInit) => {
    const body = JSON.parse(String(init?.body ?? '{}'));
    if (body.controlId === CONTROL_ID) {
      sent.push({ command: body.command, args: body.arguments });
    }
    return new Response('{}', { status: 200, headers: { 'Content-Type': 'application/json' } });
  }));
  const element = document.createElement('div');
  element.setAttribute(MOUNT_ATTRIBUTE, CONTROL_ID);
  document.body.appendChild(element);
  act(() => mount(CONTROL_ID, 'TLCheckbox', state, 'w', '/ctx'));
  return element.querySelector('input')!;
}

describe('a box labelled by a control', () => {
  const labelContent = { controlId: LABEL_ID, module: 'TLResourceCell', state: { label: 'Berlin', hasLink: false } };

  it('changes its value by a click on the control', async () => {
    const box = mountBox({ value: false, labelContent });

    await act(async () => {
      document.getElementById(LABEL_ID)!.click();
    });

    expect(box.checked).toBe(true);
    expect(sent).toEqual([{ command: CMD_VALUE_CHANGED, args: { value: true } }]);
  });

  it('has a label that wraps', () => {
    const box = mountBox({ value: false, labelContent });
    expect(box.closest('label')!.classList).toContain('tl-choice--wrap');
  });

  it('stands alone without one', () => {
    expect(mountBox({ value: false }).closest('label')).toBeNull();
  });
});
