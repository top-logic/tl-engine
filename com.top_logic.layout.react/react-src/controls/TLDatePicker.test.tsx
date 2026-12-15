import { afterAll, afterEach, beforeAll, describe, expect, it, vi } from 'vitest';
import { act } from 'react';

// A typed date is held back until the field is left or Enter is pressed and goes to the server as
// typed (tickets #30197, #29595); a choice in the popover is sent at once in ISO form.

/** The receivers of the state updates of the server, by the ID of their control. */
const updates = new Map<string, (patch: Record<string, unknown>) => void>();

vi.mock('../bridge/sse-client', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../bridge/sse-client')>()),
  connect: () => {},
  subscribe: (controlId: string, listener: (patch: Record<string, unknown>) => void) => updates.set(controlId, listener),
  unsubscribe: (controlId: string) => updates.delete(controlId),
}));

// The bridge first, as the page loads it, so that the modules it imports see the mocked SSE client.
import { MOUNT_ATTRIBUTE, findMountPoint, mount, unmount } from '../bridge/tl-react-bridge';
import { CMD_COMMIT, CMD_VALUE_CHANGED, register, registerPart } from 'tl-react-bridge';
import TLDatePicker from './TLDatePicker';
import { addBinding, createScope, registerScope } from '../bridge/keyboard-dispatcher';
import { writeDay } from './calendar/isoPointInTime';
import FieldValuePart from './form/FieldValuePart';
import ButtonPart from './button/ButtonPart';
import MenuTriggerPart from './button/MenuTriggerPart';
import TextInputPart from './form/TextInputPart';
import MonthGridPart from './calendar/MonthGridPart';
import TimeBandsPart, { SETTLE_MS } from './calendar/TimeBandsPart';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

const CONTROL_ID = 'date';

/** The argument of {@link CMD_VALUE_CHANGED} holding the ISO form of the value. */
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
  registerPart('FieldValue', FieldValuePart);
  registerPart('Button', ButtonPart);
  registerPart('MenuTrigger', MenuTriggerPart);
  registerPart('TextInput', TextInputPart);
  registerPart('MonthGrid', MonthGridPart);
  registerPart('TimeBands', TimeBandsPart);
  register('TLDatePicker', TLDatePicker);
});

afterEach(async () => {
  // A value still held back is sent on unmount, still to the stubbed fetch.
  await removeField();
  vi.unstubAllGlobals();
});

afterAll(async () => {
  document.body.replaceChildren();
  await settle();
});

/** Mounts a date field with the given state and returns its input. */
function mountDate(state: Record<string, unknown>): HTMLInputElement {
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
  act(() => mount(CONTROL_ID, 'TLDatePicker', { sendValueOnBlur: true, ...state }, 'w', '/ctx'));
  return element.querySelector('input')!;
}

/**
 * Removes the mounted field and waits until the DOM observer has seen it, which else takes a field
 * mounted under the same ID for the removed one.
 */
async function removeField(): Promise<void> {
  act(() => unmount(CONTROL_ID));
  findMountPoint(CONTROL_ID)?.remove();
  await settle();
}

/** Waits until the command channel has handed all queued commands to fetch. */
async function settle(): Promise<void> {
  await act(async () => {
    for (let round = 0; round < 5; round++) {
      await new Promise<void>(resolve => setTimeout(resolve, 0));
    }
  });
}

/** Sets the value of the input as the browser does and reports the change to React. */
function change(input: HTMLInputElement, value: string): void {
  const setter = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value')!.set!;
  act(() => {
    setter.call(input, value);
    input.dispatchEvent(new Event('input', { bubbles: true }));
  });
}

/** Sends the given state from the server to the mounted field. */
function answer(patch: Record<string, unknown>): void {
  act(() => updates.get(CONTROL_ID)!(patch));
}

/** Presses the given key on the element; answers whether its default action was prevented. */
function press(element: Element, key: string, init: KeyboardEventInit = {}): boolean {
  let prevented = false;
  act(() => {
    prevented = !element.dispatchEvent(new KeyboardEvent('keydown', { key, bubbles: true, cancelable: true, ...init }));
  });
  return prevented;
}

function focus(element: HTMLElement): void {
  act(() => element.focus());
}

function blur(element: HTMLElement): void {
  act(() => element.blur());
}

function click(element: HTMLElement): void {
  act(() => element.click());
}

/** A press beside everything, as the browser reports it. */
function pressOutside(): void {
  act(() => {
    document.body.dispatchEvent(new Event('pointerdown', { bubbles: true }));
  });
}

function changedTo(value: string | null): Sent {
  return { command: CMD_VALUE_CHANGED, arguments: { [ARG_VALUE]: value } };
}

const COMMITTED: Sent = { command: CMD_COMMIT, arguments: {} };

function button(label: string): HTMLButtonElement | null {
  return document.getElementById(CONTROL_ID)!.querySelector<HTMLButtonElement>(`button[aria-label="${label}"]`);
}

const clearButton = () => button('Clear the input');

const trigger = () => document.getElementById(CONTROL_ID)!.querySelector<HTMLButtonElement>('button[aria-haspopup="dialog"]');

const popover = () => document.querySelector<HTMLElement>('[role="dialog"]');

async function openPopover(): Promise<HTMLElement> {
  click(trigger()!);
  await settle();
  return popover()!;
}

const inPopover = <T extends HTMLElement>(selector: string) => popover()!.querySelector<T>(selector);

const day = (name: string) => inPopover<HTMLButtonElement>(`button[aria-label="${name}"]`)!;

const band = (name: string) => inPopover<HTMLElement>(`[role="listbox"][aria-label="${name}"]`)!;

const entry = (name: string, text: string) =>
  Array.from(band(name).querySelectorAll<HTMLElement>('[role="option"]')).find(element => element.textContent === text)!;

/** The entry in the middle of the band. */
const middle = (name: string) => document.getElementById(band(name).getAttribute('aria-activedescendant')!)!.textContent;

/** Waits until the bands have come to rest and the commands are handed to fetch. */
async function rest(): Promise<void> {
  await act(() => new Promise<void>(resolve => setTimeout(resolve, SETTLE_MS + 50)));
  await settle();
}

const DATE = { inputType: 'date', value: '2026-06-01', displayValue: '01.06.2026', locale: 'de-DE', firstDayOfWeek: 1 };

const TIME = { inputType: 'time', value: '14:30', displayValue: '14:30', precision: 'minutes', locale: 'de-DE', hourCycle: 'h23' };

const DATE_TIME = {
  ...TIME, inputType: 'datetime-local', value: '2026-06-01T14:30', displayValue: '01.06.2026 14:30', firstDayOfWeek: 1,
};

describe('TLDatePicker typing', () => {
  it('shows the value as the server writes it in a text input', () => {
    const input = mountDate(DATE);
    expect(input.type).toBe('text');
    expect(input.value).toBe('01.06.2026');
  });

  it('sends nothing while a date is typed, and the text when the field is left', async () => {
    const input = mountDate(DATE);
    focus(input);
    change(input, '1.6');
    change(input, '1.6.27');
    await settle();

    expect(sent).toEqual([]);
    expect(input.value).toBe('1.6.27');

    blur(input);
    await settle();

    expect(sent).toEqual([changedTo('1.6.27')]);
    expect(input.value).toBe('1.6.27');

    answer({ value: '2027-06-01', displayValue: '01.06.2027' });
    expect(input.value).toBe('01.06.2027');
  });

  it('sends the typed text on Enter, without commitEdits', async () => {
    const input = mountDate({ ...DATE, value: null, displayValue: null });
    focus(input);
    change(input, '1.6.27');
    press(input, 'Enter');
    await settle();

    expect(sent).toEqual([changedTo('1.6.27')]);
  });

  it('commits the typed text once on Enter and blur with commitEdits', async () => {
    const input = mountDate({ ...DATE, commitEdits: true });
    focus(input);
    change(input, '1.6.27');
    press(input, 'Enter');
    blur(input);
    await settle();

    expect(sent).toEqual([changedTo('1.6.27'), COMMITTED]);
  });

  it('keeps a typed ISO form while it is typed and shows the written text afterwards', async () => {
    const input = mountDate(DATE);
    focus(input);
    change(input, '2027-03-01');
    expect(input.value).toBe('2027-03-01');

    blur(input);
    await settle();
    answer({ displayValue: '01.03.2027' });
    expect(input.value).toBe('01.03.2027');
  });

  it('sends no value for an emptied field', async () => {
    const input = mountDate(DATE);
    focus(input);
    change(input, ' ');
    blur(input);
    await settle();

    expect(sent).toEqual([changedTo(null)]);
  });

  it('keeps a rejected text with its error', async () => {
    const input = mountDate(DATE);
    focus(input);
    change(input, '31.02.2026');
    blur(input);
    await settle();
    answer({ hasError: true, errorMessage: 'No date' });

    expect(input.value).toBe('31.02.2026');
    expect(input.getAttribute('aria-invalid')).toBe('true');

    // The popover starts without a day and changes neither the text nor the error.
    await openPopover();
    expect(inPopover('button[aria-pressed="true"]')).toBeNull();
    expect(input.value).toBe('31.02.2026');
    expect(input.getAttribute('aria-invalid')).toBe('true');
    expect(sent).toEqual([changedTo('31.02.2026')]);
  });

  it('shows a rejected text in a field built again', () => {
    const input = mountDate({ ...DATE, value: 'abc', displayValue: 'abc', hasError: true });
    expect(input.value).toBe('abc');
    expect(input.getAttribute('aria-invalid')).toBe('true');
  });

  it('shows the placeholder only as such', () => {
    const input = mountDate({ ...DATE, value: null, displayValue: null, placeholder: '24.12.2026' });
    expect(input.value).toBe('');
    expect(input.placeholder).toBe('24.12.2026');
  });
});

describe('TLDatePicker popover of a date', () => {
  it('shows the month of the value in the language of the application', async () => {
    mountDate(DATE);
    expect(trigger()!.getAttribute('aria-expanded')).toBe('false');
    const dialog = await openPopover();

    expect(trigger()!.getAttribute('aria-expanded')).toBe('true');
    expect(dialog.getAttribute('aria-label')).toBe('Choose a date');
    expect(dialog.textContent).toContain('Juni 2026');
    expect(dialog.querySelector('.tl-calendar__mini-weekday')!.textContent).toBe('M');
    expect(dialog.querySelector('.tl-time-bands')).toBeNull();
    expect(document.activeElement).toBe(day('Montag, 1. Juni 2026'));
    // Portaled to the body: no cell and no dialog around the field clips it.
    expect(dialog.parentElement).toBe(document.body);
  });

  it('sends a chosen day at once, closes and gives the focus to the input', async () => {
    const input = mountDate({ ...DATE, commitEdits: true });
    await openPopover();
    click(day('Montag, 15. Juni 2026'));

    expect(popover()).toBeNull();
    expect(document.activeElement).toBe(input);
    await settle();
    expect(sent).toEqual([changedTo('2026-06-15'), COMMITTED]);

    // Until the server has written the day, the field shows no ISO form.
    expect(input.value).toBe('01.06.2026');
    answer({ displayValue: '15.06.2026' });
    expect(input.value).toBe('15.06.2026');

    blur(input);
    await settle();
    expect(sent).toHaveLength(2);
  });

  it('sends nothing for the day the field already holds', async () => {
    mountDate(DATE);
    await openPopover();
    click(day('Montag, 1. Juni 2026'));
    await settle();

    expect(popover()).toBeNull();
    expect(sent).toEqual([]);
  });

  it('opens from the input with Alt+ArrowDown and is operated with the keyboard', async () => {
    const input = mountDate(DATE);
    focus(input);
    expect(press(input, 'ArrowDown')).toBe(false);
    await settle();
    expect(popover()).toBeNull();

    expect(press(input, 'ArrowDown', { altKey: true })).toBe(true);
    await settle();
    press(document.activeElement!, 'ArrowRight');
    expect(document.activeElement).toBe(day('Dienstag, 2. Juni 2026'));
    press(document.activeElement!, 'PageDown');
    expect(popover()!.textContent).toContain('Juli 2026');
    expect(document.activeElement).toBe(day('Donnerstag, 2. Juli 2026'));
    press(document.activeElement!, 'Home');
    expect(document.activeElement).toBe(day('Montag, 29. Juni 2026'));
    expect(sent).toEqual([]);
  });

  it('closes on Escape without a change and gives the focus to the input, leaving the dialog around it open', async () => {
    const outer = vi.fn(() => true);
    const scope = createScope(() => true, true);
    addBinding(scope, 'ESCAPE', outer);
    const remove = registerScope(scope);
    try {
      const input = mountDate(DATE);
      await openPopover();
      press(document.activeElement!, 'PageDown');
      press(document.activeElement!, 'Escape');

      expect(popover()).toBeNull();
      expect(outer).not.toHaveBeenCalled();
      expect(document.activeElement).toBe(input);
      await settle();
      expect(sent).toEqual([]);
      expect(input.value).toBe('01.06.2026');

      press(input, 'Escape');
      expect(outer).toHaveBeenCalledTimes(1);
    } finally {
      remove();
    }
  });

  it('closes on a press outside, and stays closed on the click of its button', async () => {
    mountDate(DATE);
    await openPopover();
    pressOutside();
    expect(popover()).toBeNull();

    await openPopover();
    act(() => {
      trigger()!.dispatchEvent(new Event('pointerdown', { bubbles: true }));
    });
    act(() => {
      trigger()!.dispatchEvent(new MouseEvent('click', { bubbles: true, detail: 1 }));
    });
    await settle();
    expect(popover()).toBeNull();
  });

  it('sends a typed text before it opens and starts from its value', async () => {
    const input = mountDate(DATE);
    focus(input);
    change(input, '24.12.26');
    press(input, 'ArrowDown', { altKey: true });
    await settle();

    expect(sent).toEqual([changedTo('24.12.26')]);
    expect(input.value).toBe('24.12.26');
    expect(popover()).not.toBeNull();

    // The answer arrives while the popover is open.
    answer({ value: '2026-12-24', displayValue: '24.12.2026' });
    expect(input.value).toBe('24.12.2026');
    expect(popover()!.textContent).toContain('Dezember 2026');
    expect(day('Donnerstag, 24. Dezember 2026').getAttribute('aria-pressed')).toBe('true');
  });

  it('waits with opening until the typed text is answered, also when the button is pressed', async () => {
    const input = mountDate(DATE);
    let respond: () => void = () => {};
    vi.stubGlobal('fetch', vi.fn(() => new Promise<Response>(resolve => {
      respond = () => resolve(new Response('{}', { status: 200, headers: { 'Content-Type': 'application/json' } }));
    })));
    focus(input);
    change(input, '24.12.26');
    blur(input);
    click(trigger()!);
    await settle();
    expect(popover()).toBeNull();

    respond();
    await settle();
    expect(popover()).not.toBeNull();
  });

  it('closes when the field is no longer editable and does not come back', async () => {
    mountDate(DATE);
    await openPopover();
    answer({ editable: false });
    expect(popover()).toBeNull();
    answer({ editable: true });
    expect(popover()).toBeNull();
  });
});

describe('TLDatePicker popover of a date with a time of day', () => {
  it('keeps the time of day of a chosen day and stays open', async () => {
    mountDate(DATE_TIME);
    await openPopover();
    click(day('Montag, 15. Juni 2026'));
    await settle();

    expect(sent).toEqual([changedTo('2026-06-15T14:30')]);
    expect(popover()).not.toBeNull();
    expect(day('Montag, 15. Juni 2026').getAttribute('aria-pressed')).toBe('true');
    expect(middle('Hours')).toBe('14');
  });

  it('shows the month of a chosen day of the neighboring month and keeps the focus on it', async () => {
    mountDate(DATE_TIME);
    await openPopover();
    const chosen = day('Mittwoch, 1. Juli 2026');
    focus(chosen);
    click(chosen);
    await settle();

    expect(popover()!.textContent).toContain('Juli 2026');
    expect(document.activeElement).toBe(day('Mittwoch, 1. Juli 2026'));
  });

  it('keeps the day of a changed time', async () => {
    mountDate(DATE_TIME);
    await openPopover();
    press(band('Hours'), 'ArrowDown');
    await rest();
    press(band('Minutes'), 'ArrowUp');
    await rest();

    expect(sent).toEqual([changedTo('2026-06-01T15:30'), changedTo('2026-06-01T15:29')]);
  });

  it('counts on from the last choice while an earlier one is being answered', async () => {
    mountDate(DATE_TIME);
    await openPopover();
    click(entry('Hours', '15'));
    click(entry('Hours', '16'));
    // The late answer to the first choice.
    answer({ value: '2026-06-01T15:30', displayValue: '01.06.2026 15:30' });
    expect(middle('Hours')).toBe('16');
    press(band('Hours'), 'ArrowDown');
    await rest();

    expect(sent[sent.length - 1]).toEqual(changedTo('2026-06-01T17:30'));
  });

  it('starts an empty field at midnight, and today for a time', async () => {
    const empty = { ...DATE_TIME, value: null, displayValue: null };
    mountDate(empty);
    await openPopover();
    click(inPopover('button[aria-current="date"]')!);
    await settle();
    const today = writeDay(Date.now());
    expect(sent).toEqual([changedTo(`${today}T00:00`)]);

    await removeField();
    mountDate(empty);
    await openPopover();
    expect(middle('Hours')).toBe('00');
    click(entry('Hours', '09'));
    await settle();
    expect(sent).toEqual([changedTo(`${today}T09:00`)]);
  });

  it('closes on Enter in a band, without pressing the default button of a dialog', async () => {
    const input = mountDate(DATE_TIME);
    await openPopover();
    focus(band('Minutes'));
    press(band('Minutes'), 'ArrowDown');
    expect(press(band('Minutes'), 'Enter')).toBe(true);
    await settle();

    expect(popover()).toBeNull();
    expect(document.activeElement).toBe(input);
    expect(sent).toEqual([changedTo('2026-06-01T14:31')]);
  });

  it('sends the number a band is moving to when Escape closes the popover', async () => {
    mountDate(DATE_TIME);
    await openPopover();
    focus(band('Hours'));
    press(band('Hours'), 'ArrowDown');
    press(band('Hours'), 'Escape');
    await settle();

    expect(popover()).toBeNull();
    expect(sent).toEqual([changedTo('2026-06-01T15:30')]);
  });
});

describe('TLDatePicker popover of a time of day', () => {
  it('has no days and starts at the hour', async () => {
    mountDate(TIME);
    const dialog = await openPopover();

    expect(dialog.getAttribute('aria-label')).toBe('Choose a time');
    expect(dialog.querySelector('.tl-calendar__mini')).toBeNull();
    expect(dialog.querySelectorAll('[role="listbox"]')).toHaveLength(2);
    expect(dialog.querySelector('input')).toBeNull();
    expect(document.activeElement).toBe(band('Hours'));

    press(band('Hours'), 'ArrowDown');
    await rest();
    expect(sent).toEqual([changedTo('15:30')]);
    expect(popover()).not.toBeNull();
  });

  it('stands at the hour it is now without a value and stores nothing until one is chosen', async () => {
    mountDate({ ...TIME, value: null, displayValue: null });
    await openPopover();
    const hour = String(new Date().getHours()).padStart(2, '0');
    expect([middle('Hours'), middle('Minutes')]).toEqual([hour, '00']);
    await rest();
    press(band('Hours'), 'Escape');
    await settle();
    expect(sent).toEqual([]);

    await openPopover();
    focus(band('Hours'));
    press(band('Hours'), 'Enter');
    await settle();
    expect(popover()).toBeNull();
    expect(sent).toEqual([changedTo(`${hour}:00`)]);
  });

  it('edits and sends the seconds of a field with their precision', async () => {
    mountDate({ ...TIME, value: '14:30:15', displayValue: '14:30:15', precision: 'seconds' });
    await openPopover();
    press(band('Seconds'), 'ArrowDown');
    await rest();

    expect(sent).toEqual([changedTo('14:30:16')]);
  });

  it('counts to twelve with the half of the day where the format of the field does', async () => {
    mountDate({ ...TIME, displayValue: '2:30 PM', hourCycle: 'h12', locale: 'en-US' });
    await openPopover();
    expect(middle('Hours')).toBe('2');

    expect(middle('AM/PM')).toBe('PM');
    click(entry('AM/PM', 'AM'));
    await settle();
    expect(sent).toEqual([changedTo('02:30')]);
  });
});

describe('TLDatePicker clear button', () => {
  it('empties an optional field at once and hands the focus back to the input', async () => {
    const input = mountDate({ ...DATE, editable: true, mandatory: false });
    click(clearButton()!);
    await settle();

    expect(sent).toEqual([changedTo(null)]);
    expect(input.value).toBe('');
    expect(document.activeElement).toBe(input);
    expect(clearButton()).toBeNull();
  });

  it('commits the cleared value with commitEdits', async () => {
    mountDate({ ...DATE, commitEdits: true });
    click(clearButton()!);
    await settle();

    expect(sent).toEqual([changedTo(null), COMMITTED]);
  });

  it('is offered for every kind of field', async () => {
    for (const state of [DATE, TIME, DATE_TIME]) {
      mountDate(state);
      expect(clearButton()).not.toBeNull();
      await removeField();
    }
  });

  it('is not offered for a mandatory or an empty field, which still open their popover', async () => {
    for (const state of [{ ...DATE, mandatory: true }, { ...DATE, value: null, displayValue: null }]) {
      mountDate(state);
      expect(clearButton()).toBeNull();
      expect(trigger()).not.toBeNull();
      await removeField();
    }
  });

  it('is offered by neither a read-only nor a disabled field, and neither opens a popover', async () => {
    mountDate({ ...DATE, editable: false });
    const root = document.getElementById(CONTROL_ID)!;
    expect(root.textContent).toBe('01.06.2026');
    expect(document.querySelector('input')).toBeNull();
    expect(document.querySelector('button')).toBeNull();
    await removeField();

    const input = mountDate({ ...DATE, editable: false, disabled: true });
    expect(input.disabled).toBe(true);
    expect(document.querySelector('button')).toBeNull();
  });
});
