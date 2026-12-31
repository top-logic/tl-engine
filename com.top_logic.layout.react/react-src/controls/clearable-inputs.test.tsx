import { afterAll, afterEach, beforeAll, describe, expect, it, vi } from 'vitest';
import { act } from 'react';

// A text - in a single line or in a text area -, a password and a number are emptied by deleting
// what is typed: their inputs offer the clear button only where the field asks for it
// (state.clearable).

/** Hands a state patch of the server to the mounted control. */
let receivePatch: (patch: Record<string, unknown>) => void = () => {};

vi.mock('../bridge/sse-client', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../bridge/sse-client')>()),
  connect: () => {},
  subscribe: (_controlId: string, listener: (patch: Record<string, unknown>) => void) => { receivePatch = listener; },
  unsubscribe: () => {},
}));

// The bridge first, as the page loads it, so that the modules it imports see the mocked SSE client.
import { MOUNT_ATTRIBUTE, findMountPoint, mount, unmount } from '../bridge/tl-react-bridge';
import { CMD_VALUE_CHANGED, TLChild, register, registerPart, useTLState } from 'tl-react-bridge';
import type { ChildControlJson, TLCellProps } from 'tl-react-bridge';
import TLTextInput from './TLTextInput';
import TLNumberInput from './TLNumberInput';
import TLPasswordInput from './TLPasswordInput';
import TLDatePicker from './TLDatePicker';
import TLDropdownSelect from './TLDropdownSelect';
import TLFormField from './TLFormField';
import ButtonPart from './button/ButtonPart';
import TextInputPart from './form/TextInputPart';
import FieldValuePart from './form/FieldValuePart';
import MenuTriggerPart from './button/MenuTriggerPart';
import ProgressBarPart from './progress/ProgressBarPart';
import ChipPart from './chip/ChipPart';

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

/** The component name of the date field. */
const DATE = 'TLDatePicker';

/** The component name of the field choosing options. */
const SELECT = 'TLDropdownSelect';

/** The component name of the frame around the input of a form or a table cell. */
const FORM_FIELD = 'TLFormField';

/** The component name of {@link NestingInput}. */
const NESTING = 'NestingTestInput';

/** The stand-in for an input composed of further inputs, such as a list of values. */
function NestingInput({ controlId }: TLCellProps) {
  const state = useTLState<{ entry: ChildControlJson }>();
  return <span id={controlId}><TLChild control={state.entry} /></span>;
}

/** The argument of {@link CMD_VALUE_CHANGED} holding the value. */
const ARG_VALUE = 'value';

/** A command the mounted control sent, with its arguments. */
interface Sent {
  command: string;
  arguments: Record<string, unknown>;
}

/** The commands sent by the mounted control. */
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
  registerPart('MenuTrigger', MenuTriggerPart);
  registerPart('ProgressBar', ProgressBarPart);
  registerPart('Chip', ChipPart);
  register(NESTING, NestingInput);
  register(DATE, TLDatePicker);
  register(SELECT, TLDropdownSelect);
  register(FORM_FIELD, TLFormField);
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
    if (body.controlId === CONTROL_ID) {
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

/** Mounts the given field and checks that it shows its input without a clear button. */
async function expectNoClearButton(component: string, state: Record<string, unknown>): Promise<void> {
  const input = mountField(component, state);
  await settle();
  expect(input.isConnected).toBe(true);
  expect(clearButton()).toBeNull();
}

/** The clear button of the mounted field, or `null` where it offers none. */
function clearButton(): HTMLButtonElement | null {
  return document.getElementById(CONTROL_ID)!.querySelector<HTMLButtonElement>('button');
}

describe('the clear button of a number field', () => {
  it('sends no value at once and hands the focus back to the input', async () => {
    const input = mountField(NUMBER, { value: '12,50', clearable: true, sendValueOnBlur: true });

    act(() => clearButton()!.click());
    await settle();

    expect(sent).toEqual([{ command: CMD_VALUE_CHANGED, arguments: { [ARG_VALUE]: null } }]);
    expect(input.value).toBe('');
    expect(document.activeElement).toBe(input);
    expect(clearButton()).toBeNull();
  });

  it('is not offered where the field does not ask for it, also when it is optional', async () => {
    await expectNoClearButton(NUMBER, { value: '12,50', mandatory: false });
  });

  it('is not offered for an empty field', async () => {
    await expectNoClearButton(NUMBER, { value: '', clearable: true });
  });

  it('is not offered for a disabled field', async () => {
    await expectNoClearButton(NUMBER, { value: '12,50', clearable: true, editable: false, disabled: true });
  });

  it('is not offered for a read-only field', async () => {
    mountField(NUMBER, { value: '12,50', clearable: true, editable: false });
    await settle();
    expect(document.getElementById(CONTROL_ID)!.textContent).toBe('12,50');
    expect(clearButton()).toBeNull();
  });
});

describe('the clear button of a text field', () => {
  it('sends the empty text at once', async () => {
    const input = mountField(TEXT, { value: 'abc', clearable: true });

    act(() => clearButton()!.click());
    await settle();

    expect(sent).toEqual([{ command: CMD_VALUE_CHANGED, arguments: { [ARG_VALUE]: '' } }]);
    expect(input.value).toBe('');
  });

  it('is not offered where the field does not ask for it, also when it is optional', async () => {
    await expectNoClearButton(TEXT, { value: 'abc', mandatory: false });
  });

  it('is not offered for an empty field', async () => {
    await expectNoClearButton(TEXT, { value: '', clearable: true });
  });

  it('is not offered for a disabled field', async () => {
    await expectNoClearButton(TEXT, { value: 'abc', clearable: true, editable: false, disabled: true });
  });
});

describe('the clear button of a text area', () => {
  it('sends the empty text at once and hands the focus back to the text area', async () => {
    const area = mountField(TEXT, { value: 'eins\nzwei', multiline: true, rows: 3, clearable: true });
    expect(area.tagName).toBe('TEXTAREA');

    act(() => clearButton()!.click());
    await settle();

    expect(sent).toEqual([{ command: CMD_VALUE_CHANGED, arguments: { [ARG_VALUE]: '' } }]);
    expect(area.value).toBe('');
    expect(document.activeElement).toBe(area);
    expect(clearButton()).toBeNull();
  });

  it('is not offered where the field does not ask for it', async () => {
    await expectNoClearButton(TEXT, { value: 'eins', multiline: true });
  });

  it('is not offered for an empty field', async () => {
    await expectNoClearButton(TEXT, { value: '', multiline: true, clearable: true });
  });

  it('is not offered for a read-only field', async () => {
    mountField(TEXT, { value: 'eins', multiline: true, clearable: true, editable: false });
    await settle();
    expect(document.getElementById(CONTROL_ID)!.textContent).toContain('eins');
    expect(clearButton()).toBeNull();
  });
});

describe('the clear button of a password field', () => {
  it('sends the empty password at once and hands the focus back to the input', async () => {
    const input = mountField(PASSWORD, { value: 'geheim', clearable: true });
    expect(input.type).toBe('password');

    act(() => clearButton()!.click());
    await settle();

    expect(sent).toEqual([{ command: CMD_VALUE_CHANGED, arguments: { [ARG_VALUE]: '' } }]);
    expect(input.value).toBe('');
    expect(document.activeElement).toBe(input);
    expect(clearButton()).toBeNull();
  });

  it('is not offered where the field does not ask for it', async () => {
    await expectNoClearButton(PASSWORD, { value: 'geheim' });
  });

  it('is not offered for an empty field', async () => {
    await expectNoClearButton(PASSWORD, { value: '', clearable: true });
  });

  it('is not offered for a disabled field', async () => {
    await expectNoClearButton(PASSWORD, { value: 'geheim', clearable: true, editable: false, disabled: true });
  });

  it('is not offered for a read-only field', async () => {
    mountField(PASSWORD, { value: 'geheim', clearable: true, editable: false });
    await settle();
    expect(document.getElementById(CONTROL_ID)!.querySelector('input')).toBeNull();
    expect(clearButton()).toBeNull();
  });
});

describe('a number field the server answers while the user types', () => {
  /** Enters a text as the browser does. */
  function enter(input: HTMLInputElement, text: string): void {
    act(() => {
      Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value')!.set!.call(input, text);
      input.dispatchEvent(new Event('input', { bubbles: true }));
    });
  }

  function mountNumber(): HTMLInputElement {
    const input = mountField(NUMBER, { value: '10,00', sendValueOnBlur: true }) as HTMLInputElement;
    act(() => input.focus());
    return input;
  }

  it('shows the text of the server for the value sent', async () => {
    const input = mountNumber();
    enter(input, '10');
    act(() => input.blur());
    await settle();
    act(() => receivePatch({ value: '10,00' }));

    expect(input.value).toBe('10,00');
  });

  it('keeps the text typed meanwhile and the focus, and sends that text', async () => {
    const input = mountNumber();
    enter(input, '12');
    act(() => receivePatch({ value: '10,00' }));

    expect(input.value).toBe('12');
    expect(document.activeElement).toBe(input);

    act(() => input.blur());
    await settle();
    expect(sent).toEqual([{ command: CMD_VALUE_CHANGED, arguments: { [ARG_VALUE]: '12' } }]);
    act(() => receivePatch({ mandatory: true }));
    expect(input.value).toBe('12');
  });

  it('shows the value of the server when the field is no longer edited', () => {
    const input = mountNumber();
    enter(input, '12');
    act(() => receivePatch({ value: '10,00', editable: false }));

    expect(document.getElementById(CONTROL_ID)!.textContent).toBe('10,00');
  });
});

/** What a password field shows in place of a password that is set. */
const MASK = '\u2022'.repeat(8);

/** Types the given text into the focused input, as the user does. */
function type(input: HTMLInputElement | HTMLTextAreaElement, text: string): void {
  const setter = Object.getOwnPropertyDescriptor(Object.getPrototypeOf(input), 'value')!.set!;
  act(() => {
    setter.call(input, text);
    input.dispatchEvent(new Event('input', { bubbles: true }));
  });
}

/** The input of the mounted field, as it is rendered now. */
function currentInput(): HTMLInputElement {
  return document.getElementById(CONTROL_ID)!.querySelector<HTMLInputElement>('input')!;
}

describe('the read-only display of a password field', () => {
  it('shows a mask for a password that is set, not the password', async () => {
    mountField(PASSWORD, { value: 'secret', editable: false });
    await settle();
    expect(document.getElementById(CONTROL_ID)!.textContent).toBe(MASK);
  });

  it('shows a mask for a concealed password', async () => {
    mountField(PASSWORD, { value: null, concealed: true, editable: false });
    await settle();
    expect(document.getElementById(CONTROL_ID)!.textContent).toBe(MASK);
  });

  it('shows nothing for a password that is not set', async () => {
    mountField(PASSWORD, { value: null, editable: false });
    await settle();
    expect(document.getElementById(CONTROL_ID)!.textContent).toBe('');
  });
});

describe('the markup of a password field', () => {
  it('never holds the password, whether the server sends it or the user types it', async () => {
    const input = mountField(PASSWORD, { value: 'geheim', clearable: true });
    await settle();
    expect(input.value).toBe('geheim');
    expect(document.body.innerHTML).not.toContain('geheim');

    act(() => input.focus());
    type(input, 'neu-123');
    await settle();
    expect(input.value).toBe('neu-123');
    expect(document.body.innerHTML).not.toContain('neu-123');

    act(() => receivePatch({ mandatory: true }));
    act(() => input.blur());
    await settle();
    expect(input.value).toBe('neu-123');
    expect(document.body.innerHTML).not.toContain('neu-123');
  });

  it('is left without the password when the server takes it back', async () => {
    const input = mountField(PASSWORD, { value: 'geheim' });
    await settle();
    act(() => receivePatch({ value: '' }));
    await settle();
    expect(input.value).toBe('');
    expect(currentInput()).toBe(input);
    expect(input.hasAttribute('value')).toBe(false);
  });

  it('never holds a password typed into a concealing field', async () => {
    mountField(PASSWORD, { value: null, concealed: true, sendValueOnBlur: true });
    act(() => currentInput().focus());
    type(currentInput(), 'neu-123');
    act(() => currentInput().blur());
    await settle();
    expect(currentInput().value).toBe('neu-123');
    expect(document.body.innerHTML).not.toContain('neu-123');
  });
});

describe('a concealed password', () => {
  const CONCEALED = { value: null, concealed: true, sendValueOnBlur: true };

  it('shows the mask in its input', async () => {
    const input = mountField(PASSWORD, CONCEALED);
    await settle();
    expect(input.value).toBe(MASK);
  });

  it('is emptied by focusing the input', async () => {
    mountField(PASSWORD, CONCEALED);
    act(() => currentInput().focus());
    await settle();
    expect(currentInput().value).toBe('');
  });

  it('is kept when the input is left without typing', async () => {
    mountField(PASSWORD, CONCEALED);
    act(() => currentInput().focus());
    act(() => currentInput().blur());
    await settle();
    expect(sent).toEqual([]);
    expect(currentInput().value).toBe(MASK);
  });

  it('is kept when what is typed is deleted again before leaving the input', async () => {
    mountField(PASSWORD, CONCEALED);
    act(() => currentInput().focus());
    type(currentInput(), 'ne');
    type(currentInput(), '');
    act(() => currentInput().blur());
    await settle();
    expect(sent).toEqual([]);
    expect(currentInput().value).toBe(MASK);
  });

  it('is replaced as a whole by the password typed, sent when the input is left', async () => {
    mountField(PASSWORD, CONCEALED);
    act(() => currentInput().focus());
    type(currentInput(), 'neu-123');
    await settle();
    expect(sent).toEqual([]);

    act(() => currentInput().blur());
    await settle();
    expect(sent).toEqual([{ command: CMD_VALUE_CHANGED, arguments: { [ARG_VALUE]: 'neu-123' } }]);
    expect(currentInput().value).toBe('neu-123');
  });

  it('keeps showing the typed password, which focusing the input again does not empty', async () => {
    mountField(PASSWORD, CONCEALED);
    act(() => currentInput().focus());
    type(currentInput(), 'neu-123');
    act(() => currentInput().blur());
    await settle();

    act(() => currentInput().focus());
    await settle();
    expect(currentInput().value).toBe('neu-123');
  });

  it('is removed by the clear button', async () => {
    mountField(PASSWORD, CONCEALED);
    act(() => clearButton()!.click());
    await settle();
    expect(sent).toEqual([{ command: CMD_VALUE_CHANGED, arguments: { [ARG_VALUE]: '' } }]);

    act(() => receivePatch({ value: null, concealed: false }));
    act(() => currentInput().blur());
    await settle();
    expect(currentInput().value).toBe('');
  });

  it('keeps showing the typed password when the state is sent anew', async () => {
    mountField(PASSWORD, CONCEALED);
    act(() => currentInput().focus());
    type(currentInput(), 'neu-123');
    act(() => currentInput().blur());
    await settle();

    act(() => receivePatch({ value: null, concealed: true }));
    await settle();
    expect(currentInput().value).toBe('neu-123');
  });

  it('keeps showing the password typed where none was set when the state is sent anew', async () => {
    mountField(PASSWORD, { value: null, concealed: false, sendValueOnBlur: true });
    act(() => currentInput().focus());
    type(currentInput(), 'neu-123');
    await settle();

    act(() => receivePatch({ value: null, concealed: true }));
    await settle();
    expect(currentInput().value).toBe('neu-123');
  });

  it('drops the typed password when the edit mode ends', async () => {
    mountField(PASSWORD, CONCEALED);
    act(() => currentInput().focus());
    type(currentInput(), 'neu-123');
    act(() => currentInput().blur());
    await settle();

    act(() => receivePatch({ editable: false }));
    act(() => receivePatch({ editable: true, value: null, concealed: true }));
    await settle();
    expect(currentInput().value).toBe(MASK);
  });

  it('offers no clear button where a password is required', async () => {
    await expectNoClearButton(PASSWORD, { ...CONCEALED, mandatory: true });
  });
});

describe('an input whose field offers to reset the value', () => {
  /** Each input with a clear button of its own, in a state in which it offers it. */
  const INPUTS: [string, Record<string, unknown>][] = [
    [TEXT, { value: 'own', clearable: true }],
    [NUMBER, { value: '12', clearable: true }],
    [PASSWORD, { value: 'secret', clearable: true }],
    [PASSWORD, { value: '', concealed: true, clearable: true }],
    [DATE, { value: '2026-06-01', displayValue: '01.06.2026' }],
    [SELECT, { value: [{ value: 'a', label: 'A' }] }],
  ];

  /** The names of the buttons in the frame around the given input. */
  function buttonNames(module: string, state: Record<string, unknown>, field: Record<string, unknown>): (string | null)[] {
    mountField(FORM_FIELD, {
      label: 'Field', field: { controlId: 'field-input-control', module, state: { editable: true, ...state } }, ...field,
    });
    return Array.from(document.getElementById(CONTROL_ID)!.querySelectorAll('button'), button => button.getAttribute('aria-label'));
  }

  const RESET = 'Reset';

  for (const compact of [false, true]) {
    for (const [module, state] of INPUTS) {
      it(`leaves the clear button of ${module} out${state.concealed ? ' (concealed)' : ''}${compact ? ' in a table cell' : ''}`, async () => {
        const inherited = buttonNames(module, state, { compact });
        await settle();
        act(() => unmount(CONTROL_ID));
        findMountPoint(CONTROL_ID)?.remove();
        await settle();
        const own = buttonNames(module, state, { compact, resetLabel: RESET });
        await settle();

        const clear = inherited.filter(name => !own.includes(name));
        expect(clear).toHaveLength(1);
        expect(own).toEqual([...inherited.filter(name => name !== clear[0]), RESET]);
      });
    }
  }

  it('leaves the clear button of an input nested in the one that is reset', async () => {
    const entry = { controlId: 'nested-input-control', module: TEXT, state: { value: 'own', clearable: true, editable: true } };
    const names = buttonNames(NESTING, { entry }, { resetLabel: RESET });
    await settle();

    expect(names).toHaveLength(2);
    expect(names[1]).toBe(RESET);
  });
});
