// When a field holding a typed value back (state.sendValueOnBlur) sends it, with the inputs of the design system.

import { afterAll, afterEach, beforeAll, describe, expect, it, vi } from 'vitest';
import { act } from 'react';

/** The listener of every mounted control for the updates the server sends, by control ID. */
const listeners = vi.hoisted(() => new Map<string, (state: Record<string, unknown>) => void>());

vi.mock('../bridge/sse-client', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../bridge/sse-client')>()),
  connect: () => {},
  subscribe: (controlId: string, listener: (state: Record<string, unknown>) => void) => {
    listeners.set(controlId, listener);
  },
  unsubscribe: (controlId: string) => {
    listeners.delete(controlId);
  },
}));

// The bridge first, as the page loads it, so that the modules it imports see the mocked SSE client.
import { MOUNT_ATTRIBUTE, findMountPoint, mount, revertPendingInput, unmount } from '../bridge/tl-react-bridge';
import { BACKGROUND_REPORT, CMD_COMMIT, CMD_VALUE_CHANGED, CMD_VALUE_TYPED, VALUE_DEBOUNCE_MS, register, registerPart } from 'tl-react-bridge';
import { enqueueCommand } from '../bridge/command-channel';
import TLTextInput from './TLTextInput';
import TLNumberInput from './TLNumberInput';
import TLPasswordInput from './TLPasswordInput';
import ButtonPart from './button/ButtonPart';
import TextInputPart from './form/TextInputPart';
import FieldValuePart from './form/FieldValuePart';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

const CONTROL_ID = 'field';

/** The component name of the text field. */
const TEXT = 'TLTextInput';

/** The component name of the number field. */
const NUMBER = 'TLNumberInput';

/** The component name of the password field. */
const PASSWORD = 'TLPasswordInput';

/** The argument of {@link CMD_VALUE_CHANGED} holding the value. */
const ARG_VALUE = 'value';

/** A command that was sent, with its arguments. */
interface Sent {
  command: string;
  arguments: Record<string, unknown>;
}

/** The commands sent. */
let sent: Sent[] = [];

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  // The DOM observer of the bridge looks for mounts below a removed element with CSS.escape, which jsdom does not
  // implement. The control IDs of the tests need no escaping.
  if (typeof globalThis.CSS === 'undefined') {
    globalThis.CSS = { escape: (value: string) => value } as unknown as typeof CSS;
  }
  registerPart('Button', ButtonPart);
  registerPart('TextInput', TextInputPart);
  registerPart('FieldValue', FieldValuePart);
  register(TEXT, TLTextInput);
  register(NUMBER, TLNumberInput);
  register(PASSWORD, TLPasswordInput);
});

afterEach(async () => {
  act(() => unmount(CONTROL_ID));
  findMountPoint(CONTROL_ID)?.remove();
  await settle();
  vi.unstubAllGlobals();
});

afterAll(async () => {
  document.body.replaceChildren();
  await settle();
});

/** Mounts the given field component with the given state and returns its input or text area. */
function mountField(component: string, state: Record<string, unknown>): HTMLInputElement | HTMLTextAreaElement {
  sent = [];
  vi.stubGlobal('fetch', vi.fn(async (_url: string, init?: RequestInit) => {
    const body = JSON.parse(String(init?.body ?? '{}'));
    // A command without a control is one of the page: the report of its display class.
    if (body.command !== undefined && body.controlId !== '') {
      sent.push({ command: body.command, arguments: body.arguments ?? {} });
    }
    return new Response('{}', { status: 200, headers: { 'Content-Type': 'application/json' } });
  }));
  const element = document.createElement('div');
  element.setAttribute(MOUNT_ATTRIBUTE, CONTROL_ID);
  document.body.appendChild(element);
  act(() => mount(CONTROL_ID, component, { editable: true, ...state }, 'w', '/ctx'));
  return element.querySelector<HTMLInputElement | HTMLTextAreaElement>('input, textarea')!;
}

/** Waits until the command channel has handed all queued commands to fetch. */
async function settle(): Promise<void> {
  await act(async () => {
    for (let round = 0; round < 5; round++) {
      await new Promise<void>(resolve => setTimeout(resolve, 0));
    }
  });
}

/** Types the given text, as the user does. */
function type(input: HTMLInputElement | HTMLTextAreaElement, text: string): void {
  const setter = Object.getOwnPropertyDescriptor(Object.getPrototypeOf(input), 'value')!.set!;
  act(() => {
    input.focus();
    setter.call(input, text);
    input.dispatchEvent(new Event('input', { bubbles: true }));
  });
}

/** Delivers another value of the field, as the server sends it. */
function serverValue(value: string | null): void {
  act(() => listeners.get(CONTROL_ID)!({ value }));
}

async function pressEnter(input: HTMLElement): Promise<void> {
  act(() => { input.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', bubbles: true, cancelable: true })); });
  await settle();
}

async function leave(input: HTMLElement): Promise<void> {
  act(() => input.blur());
  await settle();
}

/** A typing pause longer than the debounce. */
async function pause(): Promise<void> {
  await act(async () => {
    await new Promise<void>(resolve => setTimeout(resolve, VALUE_DEBOUNCE_MS + 100));
  });
  await settle();
}

function changedTo(value: string): Sent {
  return { command: CMD_VALUE_CHANGED, arguments: { [ARG_VALUE]: value } };
}

/** The state of a field holding a typed value back until the edit is finished. */
const HELD = { value: '61', sendValueOnBlur: true };

describe.each([TEXT, NUMBER, PASSWORD])('a %s holding the typed value back', component => {
  it('sends nothing in a typing pause, the value with Enter, and not again when it is left', async () => {
    const input = mountField(component, HELD);
    type(input, '62');
    await pause();
    expect(sent).toEqual([]);

    await pressEnter(input);
    expect(sent).toEqual([changedTo('62')]);
    await leave(input);
    expect(sent).toEqual([changedTo('62')]);
  });

  it('sends the value when it is left', async () => {
    const input = mountField(component, HELD);
    type(input, '62');
    await leave(input);
    expect(sent).toEqual([changedTo('62')]);
  });

  it('sends nothing without a change', async () => {
    const input = mountField(component, HELD);
    act(() => input.focus());
    await pressEnter(input);
    await leave(input);
    expect(sent).toEqual([]);
  });

  it('sends the value before the command of another control', async () => {
    const input = mountField(component, HELD);
    type(input, '62');
    void enqueueCommand('/ctx/command', { controlId: 'toolbar', command: 'click', windowName: 'w', arguments: {} });
    await settle();
    expect(sent).toEqual([changedTo('62'), { command: 'click', arguments: {} }]);
  });
});

describe.each([TEXT, NUMBER, PASSWORD])('a %s the server sends another value while it is edited', component => {
  it('keeps the typed value and the focus, and sends the value once', async () => {
    const input = mountField(component, HELD);
    type(input, '62');
    serverValue('70');
    expect(input.value).toBe('62');
    expect(document.activeElement).toBe(input);

    await leave(input);
    expect(sent).toEqual([changedTo('62')]);
    expect(input.value).toBe('62');
  });

  it('shows the value of the server when nothing was typed, and sends nothing', async () => {
    const input = mountField(component, HELD);
    act(() => input.focus());
    serverValue('70');
    expect(input.value).toBe('70');
    await leave(input);
    expect(sent).toEqual([]);
  });

  it.each([
    ['before typing is finished', ['62', '6'], '61'],
    ['after typing it back', ['62', '61'], ''],
  ])('does not overwrite it with the value the edit started with, sent %s', async (_case, before, after) => {
    const input = mountField(component, HELD);
    before.forEach(text => type(input, text));
    serverValue('70');
    if (after !== '') {
      type(input, after);
    }
    expect(input.value).toBe('61');

    await leave(input);
    expect(sent).toEqual([]);
    expect(input.value).toBe('70');
  });

  it('shows it when the typed value is dropped, also after typing on', async () => {
    const input = mountField(component, HELD);
    type(input, '6');
    serverValue('70');
    type(input, '62');
    act(() => revertPendingInput(CONTROL_ID));
    expect(input.value).toBe('70');
    await leave(input);
    expect(sent).toEqual([]);
  });

  it('does not take an emptied input for a change of a field without a value', async () => {
    const input = mountField(component, { ...HELD, value: null });
    type(input, '6');
    serverValue('70');
    type(input, '');
    await leave(input);
    expect(sent).toEqual([]);
    expect(input.value).toBe('70');
  });
});

describe('a text area holding the typed value back', () => {
  it('keeps Enter as text and sends the value when it is left', async () => {
    const input = mountField(TEXT, { ...HELD, multiline: true, rows: 3 });
    type(input, '62');
    await pressEnter(input);
    expect(sent).toEqual([]);
    await leave(input);
    expect(sent).toEqual([changedTo('62')]);
  });
});

/** A pause shorter than the default, so that the tests see that the field keeps to its own. */
const TYPING_PAUSE_MS = 60;

/** The state of a field that in addition reports what is typed so far. */
const REPORTING = { ...HELD, sendWhileTyping: true, debounceMs: TYPING_PAUSE_MS };

/** A typing pause longer than the one of the field reporting what is typed. */
async function typingPause(): Promise<void> {
  await act(async () => {
    await new Promise<void>(resolve => setTimeout(resolve, TYPING_PAUSE_MS + 40));
  });
  await settle();
}

function typedSoFar(value: string | null): Sent {
  return { command: CMD_VALUE_TYPED, arguments: { [ARG_VALUE]: value } };
}

describe('a number field reporting what is typed so far', () => {
  it('reports once per pause, keeps the text, and sends the value when it is left', async () => {
    const input = mountField(NUMBER, REPORTING);
    type(input, '1');
    type(input, '12');
    type(input, '12,');
    expect(sent).toEqual([]);
    await typingPause();
    expect(sent).toEqual([typedSoFar('12,')]);
    expect(input.value).toBe('12,');

    type(input, '12,5');
    await typingPause();
    await leave(input);
    expect(sent).toEqual([typedSoFar('12,'), typedSoFar('12,5'), changedTo('12,5')]);
  });

  it('reports an emptied field as no value', async () => {
    const input = mountField(NUMBER, REPORTING);
    type(input, '');
    await typingPause();
    expect(sent).toEqual([typedSoFar(null)]);
  });

  it.each([
    ['Enter', pressEnter],
    ['leaving', leave],
  ])('reports nothing any more after %s, which sends value and commit', async (_case, finish) => {
    const input = mountField(NUMBER, { ...REPORTING, commitEdits: true });
    type(input, '62');
    await finish(input);
    await typingPause();
    expect(sent).toEqual([changedTo('62'), { command: CMD_COMMIT, arguments: {} }]);
  });

  it('sends the value before the command of another control', async () => {
    const input = mountField(NUMBER, REPORTING);
    type(input, '62');
    await typingPause();
    type(input, '623');
    void enqueueCommand('/ctx/command', { controlId: 'toolbar', command: 'click', windowName: 'w', arguments: {} });
    await typingPause();
    expect(sent).toEqual([typedSoFar('62'), changedTo('623'), { command: 'click', arguments: {} }]);
  });

  it('reports what is typed before a background command, which does not finish the edit', async () => {
    const input = mountField(NUMBER, REPORTING);
    type(input, '62,');
    void enqueueCommand('/ctx/command', { controlId: 'table', command: 'scroll', windowName: 'w', arguments: {} },
      BACKGROUND_REPORT);
    await typingPause();
    expect(sent).toEqual([typedSoFar('62,'), { command: 'scroll', arguments: {} }]);
    expect(input.value).toBe('62,');

    void enqueueCommand('/ctx/command', { controlId: 'table', command: 'scroll', windowName: 'w', arguments: {} },
      BACKGROUND_REPORT);
    await leave(input);
    expect(sent.slice(2)).toEqual([{ command: 'scroll', arguments: {} }, changedTo('62,')]);
  });

  it('keeps the text when the server sends a value, and sends the text typed last', async () => {
    const input = mountField(NUMBER, REPORTING);
    type(input, '500');
    await typingPause();
    serverValue('100,00');
    expect(input.value).toBe('500');
    await leave(input);
    expect(sent).toEqual([typedSoFar('500'), changedTo('500')]);
  });

  it('sends a text typed back to the one before the edit, also if the server has sent a value', async () => {
    const input = mountField(NUMBER, REPORTING);
    type(input, '62');
    await typingPause();
    serverValue('62,00');
    type(input, '61');
    await typingPause();
    await leave(input);
    expect(sent).toEqual([typedSoFar('62'), typedSoFar('61'), changedTo('61')]);
  });

  it('does not report a text typed back before anything was reported', async () => {
    const input = mountField(NUMBER, REPORTING);
    type(input, '62');
    serverValue('70');
    type(input, '61');
    await typingPause();
    await leave(input);
    expect(sent).toEqual([]);
    expect(input.value).toBe('70');
  });

  it('sends the former text again when a reported input is dropped', async () => {
    const input = mountField(NUMBER, REPORTING);
    type(input, '62');
    await typingPause();
    type(input, '623');
    act(() => revertPendingInput(CONTROL_ID));
    expect(input.value).toBe('61');
    await typingPause();
    await leave(input);
    expect(sent).toEqual([typedSoFar('62'), changedTo('61')]);
  });

  it('sends nothing when an input is dropped before it was reported', async () => {
    const input = mountField(NUMBER, REPORTING);
    type(input, '62');
    act(() => revertPendingInput(CONTROL_ID));
    await typingPause();
    expect(input.value).toBe('61');
    expect(sent).toEqual([]);
  });

  it('sends the text when it is removed while typing', async () => {
    const input = mountField(NUMBER, REPORTING);
    type(input, '62');
    act(() => unmount(CONTROL_ID));
    await typingPause();
    expect(sent).toEqual([changedTo('62')]);
  });

  it('sends the value before a background command without being asked to report', async () => {
    const input = mountField(NUMBER, HELD);
    type(input, '62');
    void enqueueCommand('/ctx/command', { controlId: 'table', command: 'scroll', windowName: 'w', arguments: {} },
      BACKGROUND_REPORT);
    await settle();
    expect(sent).toEqual([changedTo('62'), { command: 'scroll', arguments: {} }]);
  });

  it('ignores the pause without being asked to report', async () => {
    const input = mountField(NUMBER, { ...HELD, debounceMs: TYPING_PAUSE_MS });
    type(input, '62');
    await typingPause();
    expect(sent).toEqual([]);
  });
});

describe.each([TEXT, NUMBER])('a %s that stops being editable while the user types', component => {
  it.each([
    ['together', [{ editable: false, value: '70' }]],
    ['one after the other', [{ editable: false }, { value: '70' }]],
  ])('drops the text, editability and value sent %s', async (_case, patches) => {
    const input = mountField(component, REPORTING);
    type(input, '62');
    patches.forEach(patch => act(() => listeners.get(CONTROL_ID)!(patch)));
    await typingPause();
    void enqueueCommand('/ctx/command', { controlId: 'toolbar', command: 'click', windowName: 'w', arguments: {} });
    await settle();
    expect(sent).toEqual([{ command: 'click', arguments: {} }]);

    act(() => listeners.get(CONTROL_ID)!({ editable: true }));
    const again = findMountPoint(CONTROL_ID)!.querySelector<HTMLInputElement>('input')!;
    expect(again.value).toBe('70');
  });
});
