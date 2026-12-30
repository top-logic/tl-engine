import { afterAll, afterEach, beforeAll, describe, expect, it, vi } from 'vitest';
import { act } from 'react';

/** The SSE listeners subscribed by the bridge, by control ID: a patch of the server is delivered to them. */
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

vi.mock('../bridge/sse-client', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../bridge/sse-client')>()),
  connect: () => {},
  subscribe: (controlId: string, listener: (data: Record<string, unknown>) => void) => {
    sse.listeners.set(controlId, (sse.listeners.get(controlId) ?? new Set()).add(listener));
  },
  unsubscribe: (controlId: string, listener: (data: Record<string, unknown>) => void) => {
    sse.listeners.get(controlId)?.delete(listener);
  },
}));

// The bridge first, as the page loads it: the bridge entry reaches it through modules that the SSE client imports
// as well, and these must see the mocked SSE client.
import { MOUNT_ATTRIBUTE, findMountPoint, mount, unmount } from '../bridge/tl-react-bridge';
import { register, registerPart, VALUE_DEBOUNCE_MS } from 'tl-react-bridge';
import TLFormField from './TLFormField';
import TLTextInput from './TLTextInput';
import TLNumberInput from './TLNumberInput';
import TLDatePicker from './TLDatePicker';
import MenuTriggerPart from './button/MenuTriggerPart';
import TLCheckbox from './TLCheckbox';
import TLDropdownSelect from './TLDropdownSelect';
import ButtonPart from './button/ButtonPart';
import TextInputPart from './form/TextInputPart';
import CheckboxPart from './form/CheckboxPart';
import FieldValuePart from './form/FieldValuePart';
import ChipPart from './chip/ChipPart';
import ProgressBarPart from './progress/ProgressBarPart';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

/** A command a control sent: the control, the name and the arguments. */
type Sent = [controlId: string, command: string, args: Record<string, unknown>];

const FIELD_ID = 'field';

const INPUT_ID = 'input';

const CMD_DISCARD_INPUT = 'discardInput';

const DISCARDED: Sent = [FIELD_ID, CMD_DISCARD_INPUT, {}];

/** The state of a cell showing a rejected input. */
const REJECTED = { compact: true, error: 'Rejected.', discardInput: true };

const ALPHA = { value: 'a', label: 'Alpha' };

const BETA = { value: 'b', label: 'Beta' };

const SELECT = { value: [ALPHA], optionsLoaded: true, options: [ALPHA, BETA] };

/** Each kind of input: its component, its state with a rejected value, the stored value, its text if it has another one. */
const INPUTS: [module: string, state: Record<string, unknown>, stored: unknown, text?: string][] = [
  ['TLTextInput', { value: 'a b' }, 'ab'],
  ['TLNumberInput', { value: 'abc' }, '7'],
  ['TLDatePicker', { value: '31.02.2021', inputType: 'date' }, '2021-01-01', '01.01.2021'],
  ['TLCheckbox', { value: true }, false],
  ['TLDropdownSelect', SELECT, [BETA]],
  ['TLDropdownSelect', { ...SELECT, multiSelect: true, compact: true }, [BETA]],
  ['TLDropdownSelect', { ...SELECT, value: [], freeEntry: true, rejectedText: 'Gamma' }, [BETA]],
];

let sent: Sent[] = [];

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  // The DOM observer of the bridge looks for mounts below a removed element with CSS.escape, which jsdom does not
  // implement. The control IDs of the tests need no escaping.
  if (typeof globalThis.CSS === 'undefined') {
    globalThis.CSS = { escape: (value: string) => value } as unknown as typeof CSS;
  }
  // jsdom lays nothing out.
  Element.prototype.scrollIntoView = () => {};
  register('TLFormField', TLFormField);
  register('TLTextInput', TLTextInput);
  register('TLNumberInput', TLNumberInput);
  register('TLDatePicker', TLDatePicker);
  register('TLCheckbox', TLCheckbox);
  register('TLDropdownSelect', TLDropdownSelect);
  registerPart('Button', ButtonPart);
  registerPart('TextInput', TextInputPart);
  registerPart('Checkbox', CheckboxPart);
  registerPart('FieldValue', FieldValuePart);
  registerPart('Chip', ChipPart);
  registerPart('MenuTrigger', MenuTriggerPart);
  registerPart('ProgressBar', ProgressBarPart);
});

afterEach(async () => {
  act(() => unmount(FIELD_ID));
  findMountPoint(FIELD_ID)?.remove();
  document.body.querySelectorAll('[data-test-outside]').forEach(element => element.remove());
  await settle();
  vi.unstubAllGlobals();
});

afterAll(async () => {
  document.body.replaceChildren();
  await settle();
});

/** Waits until the command channel has handed all queued commands to fetch. */
async function settle(delay = 0): Promise<void> {
  await act(async () => {
    await new Promise<void>(resolve => setTimeout(resolve, delay));
    for (let round = 0; round < 5; round++) {
      await new Promise<void>(resolve => setTimeout(resolve, 0));
    }
  });
}

/** Mounts a field with the given state around the given input, and records the commands sent. */
async function mountField(state: Record<string, unknown>, module: string, inputState: Record<string, unknown>) {
  sent = [];
  vi.stubGlobal('fetch', vi.fn(async (_url: string, init?: RequestInit) => {
    const body = JSON.parse(String(init?.body ?? '{}'));
    // A command without a control is one of the page: the report of its display class.
    if (body.command !== undefined && body.controlId !== '') {
      sent.push([body.controlId, body.command, body.arguments]);
    }
    return new Response('{}', { status: 200, headers: { 'Content-Type': 'application/json' } });
  }));
  const element = document.createElement('div');
  element.setAttribute(MOUNT_ATTRIBUTE, FIELD_ID);
  document.body.appendChild(element);
  act(() => mount(FIELD_ID, 'TLFormField', {
    label: 'Value', field: { controlId: INPUT_ID, module, state: inputState }, ...state,
  }, 'w', '/ctx'));
  await settle();
}

async function patch(controlId: string, state: Record<string, unknown>): Promise<void> {
  act(() => sse.deliver(controlId, state));
  await settle();
}

function root(): HTMLElement {
  return document.getElementById(FIELD_ID)!;
}

/** The element of the input taking the focus. */
function input(): HTMLElement {
  return root().querySelector<HTMLElement>('.tl-form-field__input input, .tl-form-field__input [role="combobox"]')!;
}

function marker(): HTMLButtonElement {
  return root().querySelector<HTMLButtonElement>('.tl-form-field__marker')!;
}

/** Types the given text into the text input, as the user does. */
function type(text: string): void {
  const setter = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value')!.set!;
  act(() => {
    setter.call(input(), text);
    input().dispatchEvent(new Event('input', { bubbles: true }));
  });
}

/** Presses Escape where the focus is, and answers whether something handled the key. */
async function escape(): Promise<boolean> {
  const event = new KeyboardEvent('keydown', { key: 'Escape', bubbles: true, cancelable: true });
  act(() => { document.activeElement!.dispatchEvent(event); });
  await settle();
  return event.defaultPrevented;
}

describe('Escape in a field with a rejected input', () => {
  it.each(INPUTS)('discards the input of a %s in the state %j', async (module, state, stored, text) => {
    await mountField(REJECTED, module, { editable: true, hasError: true, ...state });
    const focused = input();
    act(() => focused.focus());
    expect(document.activeElement).toBe(focused);

    expect(await escape()).toBe(true);
    expect(sent).toEqual([DISCARDED]);

    await patch(INPUT_ID, { value: stored, displayValue: text, hasError: false, rejectedText: null });
    await patch(FIELD_ID, { error: null, discardInput: false });
    expect(document.activeElement).toBe(focused);
    const shown = focused instanceof HTMLInputElement
      ? (focused.type === 'checkbox' ? focused.checked : focused.value) : focused.textContent;
    expect(shown).toEqual(Array.isArray(stored) ? expect.stringContaining('Beta') : text ?? stored);

    // The key is spent, the next one is not the field's.
    expect(await escape()).toBe(false);
    expect(sent).toEqual([DISCARDED]);
  });

  it('drops what was typed into a date since', async () => {
    await mountField(REJECTED, 'TLDatePicker', {
      value: '31.02.2021', inputType: 'date', hasError: true, commitEdits: true, sendValueOnBlur: true,
    });
    act(() => input().focus());
    type('31.02.20');

    expect(await escape()).toBe(true);
    expect((input() as HTMLInputElement).value).toBe('31.02.2021');
    await patch(INPUT_ID, { value: '2021-01-01', displayValue: '01.01.2021', hasError: false });
    expect((input() as HTMLInputElement).value).toBe('01.01.2021');

    act(() => input().blur());
    await settle();
    expect(sent).toEqual([DISCARDED]);
  });

  it('drops what was typed since', async () => {
    await mountField(REJECTED, 'TLTextInput', { value: 'a b', hasError: true, commitEdits: true });
    act(() => input().focus());
    type('abc');

    expect(await escape()).toBe(true);
    expect((input() as HTMLInputElement).value).toBe('a b');
    await patch(INPUT_ID, { value: 'ab' });
    expect((input() as HTMLInputElement).value).toBe('ab');

    await settle(VALUE_DEBOUNCE_MS + 50);
    act(() => input().blur());
    await settle();
    expect(sent).toEqual([DISCARDED]);
  });

  it('closes the open list of the field first', async () => {
    await mountField(REJECTED, 'TLDropdownSelect', SELECT);
    act(() => input().focus());
    act(() => input().click());
    await settle();
    expect(document.querySelector('.tl-select__list')).not.toBeNull();

    expect(await escape()).toBe(true);
    expect(document.querySelector('.tl-select__list')).toBeNull();
    expect(sent).toEqual([]);

    expect(root().contains(document.activeElement)).toBe(true);
    expect(await escape()).toBe(true);
    expect(sent).toEqual([DISCARDED]);
  });

  it('closes a popover first that was open before the input was rejected', async () => {
    await mountField({ compact: true, warnings: ['Unusual.'] }, 'TLTextInput', { value: 'a b' });
    act(() => marker().focus());
    act(() => marker().click());
    await patch(FIELD_ID, REJECTED);
    expect(document.querySelector('.tl-form-field__messages')).not.toBeNull();

    expect(await escape()).toBe(true);
    expect(document.querySelector('.tl-form-field__messages')).toBeNull();
    expect(sent).toEqual([]);
  });

  it('keeps the focus in the field when the marker of the error has it', async () => {
    await mountField(REJECTED, 'TLTextInput', { value: 'a b', hasError: true });
    const next = document.createElement('button');
    next.setAttribute('data-test-outside', '');
    document.body.appendChild(next);
    act(() => input().focus());
    act(() => marker().focus());

    expect(await escape()).toBe(true);
    await patch(FIELD_ID, { error: null, discardInput: false });
    expect(sent).toEqual([DISCARDED]);
    expect(document.activeElement).toBe(input());
  });
});

describe('Escape', () => {
  it('is not handled by a field without a rejected input to discard', async () => {
    await mountField({ compact: true, error: 'Required.' }, 'TLTextInput', { value: '' });
    act(() => input().focus());

    expect(await escape()).toBe(false);
    expect(sent).toEqual([]);
  });

  it('is not handled by a field without the focus', async () => {
    await mountField(REJECTED, 'TLTextInput', { value: 'a b' });
    const outside = document.createElement('button');
    outside.setAttribute('data-test-outside', '');
    document.body.appendChild(outside);
    act(() => outside.focus());

    expect(await escape()).toBe(false);
    expect(sent).toEqual([]);
  });
});
