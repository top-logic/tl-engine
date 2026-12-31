// The wire contract of TLDatePicker, checked against the MUI adapter.

import { describe, it, expect, vi, afterEach } from 'vitest';
import { screen, cleanup, fireEvent, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { ANCHORED_OVERLAY_ATTR, CMD_COMMIT, CMD_VALUE_CHANGED, fieldLabel, replacePart } from 'tl-react-bridge';
import type { DatePickerStateJson } from 'tl-react-bridge';
import MuiDatePickerAdapter, { fromIso, toIso } from './MuiDatePickerAdapter';
import { CONTROL_ID, matchDesktopPointer, mountAdapter, settle } from './wire-test-support';
import type { MountOptions } from './wire-test-support';
import MuiFieldValueAdapter from './MuiFieldValueAdapter';

// The value of a field that is not editable is drawn by the part FieldValue.
replacePart('FieldValue', MuiFieldValueAdapter);

/** The argument of {@link CMD_VALUE_CHANGED} holding the ISO form of the value. */
const ARG_VALUE = 'value';

/** The ID of the hidden input of the picker field, which the label of the form field refers to. */
const INPUT_ID = CONTROL_ID + '-input';

/** The ID of the form field around the picker. */
const FIELD_ID = 'f1';

/** Mounts a date field with the typing behaviour the server gives it (sendValueOnBlur). */
function mountDate(state: Partial<DatePickerStateJson>, options?: MountOptions) {
  matchDesktopPointer();
  const sent = mountAdapter(MuiDatePickerAdapter, { sendValueOnBlur: true, ...state }, options);
  const outside = document.createElement('button');
  outside.textContent = OUTSIDE;
  document.body.appendChild(outside);
  return sent;
}

/** The text of a button outside the field, which the focus moves to when the field is left. */
const OUTSIDE = 'outside';

/** Leaves the field: the focus moves to a button outside it. */
async function leave() {
  await userEvent.click(screen.getByRole('button', { name: OUTSIDE }));
  await settle();
}

const COMMITTED = [CMD_COMMIT, {}];

/**
 * Presses Enter in the focused section. Only the key event: user-event would also type a line
 * break into the editable section, where a browser reports a paragraph inserted that the picker
 * field ignores.
 */
async function pressEnter() {
  fireEvent.keyDown(document.activeElement!, { key: 'Enter' });
  await settle();
}

function changedTo(value: string | null) {
  return [CMD_VALUE_CHANGED, { [ARG_VALUE]: value }];
}

/** Steps the section of the picker field with the given name one up, from the keyboard. */
async function stepUp(section: string) {
  await userEvent.click(screen.getByRole('spinbutton', { name: section }));
  await userEvent.keyboard('{ArrowUp}');
  await settle();
}

afterEach(() => {
  cleanup();
  document.body.replaceChildren();
  vi.unstubAllGlobals();
  vi.unstubAllEnvs();
  vi.useRealTimers();
  document.documentElement.lang = '';
});

describe('ISO form of a TLDatePicker value', () => {
  it('reads and writes a date', () => {
    const date = fromIso('date', '2026-06-01')!;
    expect([date.year(), date.month(), date.date(), date.hour()]).toEqual([2026, 5, 1, 0]);
    expect(toIso('date', 'minutes', date)).toBe('2026-06-01');
    expect(toIso('date', 'seconds', date)).toBe('2026-06-01');
  });

  it('reads and writes a time of day', () => {
    const time = fromIso('time', '14:30')!;
    expect([time.hour(), time.minute()]).toEqual([14, 30]);
    expect(toIso('time', 'minutes', time)).toBe('14:30');
  });

  it('reads a local date-time without a zone and writes it to the minute', () => {
    const dateTime = fromIso('datetime-local', '2026-06-01T14:30:15')!;
    expect([dateTime.date(), dateTime.hour(), dateTime.minute()]).toEqual([1, 14, 30]);
    expect(toIso('datetime-local', 'minutes', dateTime)).toBe('2026-06-01T14:30');
  });

  it('reads and writes a time of day to the second for the precision of seconds', () => {
    const time = fromIso('time', '14:30:15')!;
    expect([time.hour(), time.minute(), time.second()]).toEqual([14, 30, 15]);
    expect(toIso('time', 'seconds', time)).toBe('14:30:15');
    expect(toIso('time', 'minutes', time)).toBe('14:30');
  });

  it('writes a local date-time to the second for the precision of seconds', () => {
    const dateTime = fromIso('datetime-local', '2026-06-01T14:30:15')!;
    expect(dateTime.second()).toBe(15);
    expect(toIso('datetime-local', 'seconds', dateTime)).toBe('2026-06-01T14:30:15');
  });

  it('reads no value and an invalid text as null', () => {
    expect(fromIso('date', undefined)).toBeNull();
    expect(fromIso('date', '')).toBeNull();
    expect(fromIso('date', 'kein Datum')).toBeNull();
    expect(toIso('date', 'minutes', null)).toBeNull();
  });
});

describe('TLDatePicker as MUI X picker', () => {
  it('renders a date field in the format of the page language, labelled by the form field', () => {
    document.documentElement.lang = 'de';
    const setInputId = vi.fn();
    mountDate({ value: '2026-06-01', inputType: 'date', cssClass: 'my-class' },
      { fieldLabel: fieldLabel(FIELD_ID, CONTROL_ID, setInputId) });

    const input = document.getElementById(INPUT_ID) as HTMLInputElement;
    expect(input.value).toBe('01.06.2026');
    expect(setInputId).toHaveBeenCalledWith(INPUT_ID);
    const group = screen.getByRole('group');
    expect(group.getAttribute('aria-labelledby')).toBe(FIELD_ID + '-label');
    expect(document.getElementById(CONTROL_ID)!.querySelector('.my-class')).not.toBeNull();
  });

  it('names its sections and its button in the page language', () => {
    document.documentElement.lang = 'de';
    mountDate({ value: '2026-06-01', inputType: 'date' });

    expect(screen.getByRole('spinbutton', { name: 'Tag' })).toBeTruthy();
    expect(screen.queryByRole('spinbutton', { name: 'Day' })).toBeNull();
    expect(screen.getByRole('button', { name: /Datum auswählen/ })).toBeTruthy();
  });

  it('sends the ISO form of a changed date', async () => {
    const sent = mountDate({ value: '2026-06-01', inputType: 'date' });

    await stepUp('Day');
    await leave();

    expect(sent.mock.calls).toEqual([changedTo('2026-06-02')]);
  });

  it('sends the ISO form of a changed time of day', async () => {
    const sent = mountDate({ value: '14:30', inputType: 'time' });

    await stepUp('Minutes');
    await leave();

    expect(sent.mock.calls).toEqual([changedTo('14:31')]);
  });

  it('edits the seconds of a time of day with the precision of seconds', async () => {
    const sent = mountDate({ value: '14:30:15', inputType: 'time', precision: 'seconds' });

    await stepUp('Seconds');
    await leave();

    expect(sent.mock.calls).toEqual([changedTo('14:30:16')]);
  });

  it('has no seconds section for the precision of minutes', () => {
    mountDate({ value: '14:30', inputType: 'time', precision: 'minutes' });

    expect(screen.getByRole('spinbutton', { name: 'Minutes' })).toBeTruthy();
    expect(screen.queryByRole('spinbutton', { name: 'Seconds' })).toBeNull();
  });

  it('edits the seconds of a date-time with the precision of seconds', async () => {
    const sent = mountDate({ value: '2026-06-01T14:30:15', inputType: 'datetime-local', precision: 'seconds' });

    await stepUp('Seconds');
    await leave();

    expect(sent.mock.calls).toEqual([changedTo('2026-06-01T14:30:16')]);
  });

  it('sends the ISO form of a changed date-time', async () => {
    const sent = mountDate({ value: '2026-06-01T14:30', inputType: 'datetime-local' });

    await stepUp('Day');
    await leave();

    expect(sent.mock.calls).toEqual([changedTo('2026-06-02T14:30')]);
  });

  it('sends null when the field is emptied', async () => {
    const sent = mountDate({ value: '2026-06-01', inputType: 'date' });

    await userEvent.click(screen.getByRole('spinbutton', { name: 'Day' }));
    await userEvent.keyboard('{Control>}a{/Control}{Backspace}');
    await settle();

    expect(sent).not.toHaveBeenCalled();

    await leave();

    expect(sent.mock.calls).toEqual([changedTo(null)]);
  });

  it('holds a typed value back until the field is left (#30197)', async () => {
    const sent = mountDate({ value: '2026-06-01', inputType: 'date' });

    await stepUp('Day');
    await stepUp('Month');

    expect(sent).not.toHaveBeenCalled();

    await leave();

    expect(sent.mock.calls).toEqual([changedTo('2026-07-02')]);
  });

  it('sends a typed value on Enter, and a commit after it with commitEdits', async () => {
    const sent = mountDate({ value: '2026-06-01', inputType: 'date', commitEdits: true });

    await stepUp('Day');
    await pressEnter();

    expect(sent.mock.calls).toEqual([changedTo('2026-06-02'), COMMITTED]);

    await leave();

    expect(sent.mock.calls).toEqual([changedTo('2026-06-02'), COMMITTED]);
  });

  it('sends nothing on the Enter that ends an input method composition; the next Enter does', async () => {
    const sent = mountDate({ value: '2026-06-01', inputType: 'date', commitEdits: true });

    await stepUp('Day');
    // The key code an input method reports for the Enter that ends its composition (#30487).
    fireEvent.keyDown(document.activeElement!, { key: 'Enter', keyCode: 229, isComposing: true });
    await settle();

    expect(sent).not.toHaveBeenCalled();

    await pressEnter();

    expect(sent.mock.calls).toEqual([changedTo('2026-06-02'), COMMITTED]);
  });

  it('sends a day chosen in the popup at once', async () => {
    const sent = mountDate({ value: '2026-06-01', inputType: 'date', commitEdits: true });

    await userEvent.click(screen.getByRole('button', { name: /Choose date/ }));
    await userEvent.click(await screen.findByRole('gridcell', { name: '15' }));
    await settle();

    expect(sent.mock.calls).toEqual([changedTo('2026-06-15'), COMMITTED]);
  });

  it('sends nothing for incomplete sections when left and shows the stored value again', async () => {
    const sent = mountDate({ value: '2026-06-01', inputType: 'date' });

    await stepUp('Day');
    await userEvent.keyboard('{Backspace}');
    await settle();
    await leave();

    expect(sent).not.toHaveBeenCalled();
    expect((document.getElementById(INPUT_ID) as HTMLInputElement).value).toBe('06/01/2026');
  });

  it('sends nothing for sections typed into an empty field but incomplete, and empties them', async () => {
    const sent = mountDate({ value: null, inputType: 'date' });

    await userEvent.click(screen.getByRole('spinbutton', { name: 'Day' }));
    await userEvent.keyboard('15');
    await settle();
    await leave();

    expect(sent).not.toHaveBeenCalled();
    expect((document.getElementById(INPUT_ID) as HTMLInputElement).value).toBe('');
  });

  it('sends nothing for incomplete sections on Enter and shows the stored value again', async () => {
    const sent = mountDate({ value: '2026-06-01', inputType: 'date', commitEdits: true });

    await userEvent.click(screen.getByRole('spinbutton', { name: 'Day' }));
    await userEvent.keyboard('{Backspace}');
    await settle();
    await pressEnter();

    expect(sent).not.toHaveBeenCalled();
    expect((document.getElementById(INPUT_ID) as HTMLInputElement).value).toBe('06/01/2026');
  });

  it('marks its popup as an overlay anchored to the field', async () => {
    mountDate({ value: '2026-06-01', inputType: 'date' });

    await userEvent.click(screen.getByRole('button', { name: /Choose date/ }));

    const popup = await screen.findByRole('dialog');
    expect(popup.closest(`[${ANCHORED_OVERLAY_ATTR}]`)).not.toBeNull();
  });

  it('shows the display value as text while read-only', () => {
    mountDate({ value: '2026-06-01', displayValue: '01.06.2026', editable: false });

    expect(screen.queryByRole('group')).toBeNull();
    const shown = document.getElementById(CONTROL_ID)!;
    expect(shown.textContent).toBe('01.06.2026');
    expect(shown.classList).toContain('MuiTypography-body2');
    expect(shown.classList).not.toContain('tl-field-value');
  });

  it('sends nothing while disabled', async () => {
    const sent = mountDate({ value: '2026-06-01', inputType: 'date', editable: false, disabled: true });

    await userEvent.setup({ pointerEventsCheck: 0 }).click(screen.getByRole('spinbutton', { name: 'Day' }));
    await userEvent.keyboard('{ArrowUp}');
    await settle();

    expect(sent).not.toHaveBeenCalled();
  });

  it('shows the placeholder of an empty field as helper text describing it (#30131)', () => {
    mountDate({ value: null, placeholder: '01.06.2026' });

    const hint = screen.getByText('01.06.2026');
    expect(hint.classList).toContain('MuiFormHelperText-root');
    expect(document.querySelector(`[aria-describedby~="${hint.id}"]`)).not.toBeNull();
  });

  it('shows no helper text for a value', () => {
    mountDate({ value: '2026-06-01', placeholder: '01.06.2026' });

    expect(screen.queryByText('01.06.2026')).toBeNull();
  });
});

const HOUR = 3600000;

// What the picker takes for now is the time in the time zone the field edits in.
describe.each([
  { zone: 'Kiritimati', offsets: [{ offset: 14 * HOUR }], browser: 'Pacific/Honolulu', now: '2026-07-31T23:20:15Z',
    today: '2026-08-01' },
  { zone: 'Honolulu', offsets: [{ offset: -10 * HOUR }], browser: 'Pacific/Kiritimati', now: '2026-08-01T05:20:15Z',
    today: '2026-07-31' },
  { zone: 'Berlin after the change to summer time', browser: 'America/New_York', now: '2026-03-29T01:00:15Z',
    offsets: [{ offset: HOUR }, { offset: 2 * HOUR, from: Date.UTC(2026, 2, 29, 1) }],
    today: '2026-03-29' },
])('TLDatePicker as MUI X picker in the time zone of $zone, in a browser in $browser', clock => {
  const mountEmpty = (inputType: DatePickerStateJson.InputType) => {
    vi.stubEnv('TZ', clock.browser);
    vi.useFakeTimers({ toFake: ['Date'], now: Date.parse(clock.now) });
    document.documentElement.lang = 'de';
    return mountDate({ value: null, inputType, utcOffsets: clock.offsets });
  };

  const open = async () => {
    await userEvent.click(document.getElementById(CONTROL_ID)!.querySelector('button')!);
    await settle();
  };

  const today = () => document.querySelector<HTMLElement>('[aria-current="date"]')!;

  it('marks today and sends it when it is chosen', async () => {
    const sent = mountEmpty('date');
    await open();
    expect(today().textContent).toBe(String(Number(clock.today.slice(-2))));

    await userEvent.click(today());
    await settle();
    expect(sent.mock.calls).toEqual([changedTo(clock.today)]);
  });

  it('gives a chosen time the current day', async () => {
    const sent = mountEmpty('datetime-local');
    await open();
    const [hours] = screen.getAllByRole('listbox');
    await userEvent.click(within(hours).getAllByRole('option')[7]);
    await userEvent.keyboard('{Escape}');
    await settle();
    await leave();
    expect(sent.mock.calls).toEqual([changedTo(`${clock.today}T07:00`)]);
  });
});

describe('a time that is skipped in the time zone of the browser', () => {
  it('is shown and kept', async () => {
    vi.stubEnv('TZ', 'Europe/Berlin');
    document.documentElement.lang = 'de';
    const sent = mountDate({ value: '2026-03-29T02:30', inputType: 'datetime-local', utcOffsets: [{ offset: 5.5 * HOUR }] });
    expect((document.getElementById(INPUT_ID) as HTMLInputElement).value).toBe('29.03.2026 02:30');

    await userEvent.click(screen.getAllByRole('spinbutton')[4]);
    await userEvent.keyboard('{ArrowUp}');
    await settle();
    await leave();
    expect(sent.mock.calls).toEqual([changedTo('2026-03-29T02:31')]);
  });
});

describe('the clear button of TLDatePicker as MUI X picker', () => {
  /** The clear button of the picker field, or `null` where it offers none. */
  function clearButton(): HTMLElement | null {
    return document.getElementById(CONTROL_ID)!.querySelector<HTMLElement>('button.clearButton');
  }

  it('sends no value at once for an optional field', async () => {
    const sent = mountDate({ value: '2026-06-01', inputType: 'date', mandatory: false });

    await userEvent.click(clearButton()!);
    await settle();

    expect(sent.mock.calls).toEqual([changedTo(null)]);
    expect((document.getElementById(INPUT_ID) as HTMLInputElement).value).toBe('');
    expect(clearButton()).toBeNull();
  });

  it('commits the cleared value with commitEdits, once', async () => {
    const sent = mountDate({ value: '2026-06-01', inputType: 'date', commitEdits: true });

    await userEvent.click(clearButton()!);
    await settle();
    await leave();

    expect(sent.mock.calls).toEqual([changedTo(null), COMMITTED]);
  });

  it('is offered for a time of day and for a date with a time of day', () => {
    mountDate({ value: '14:30', inputType: 'time' });
    expect(clearButton()).not.toBeNull();
    cleanup();
    document.body.replaceChildren();

    mountDate({ value: '2026-06-01T14:30', inputType: 'datetime-local' });
    expect(clearButton()).not.toBeNull();
  });

  it('is not offered for a mandatory field', () => {
    mountDate({ value: '2026-06-01', inputType: 'date', mandatory: true });
    expect(clearButton()).toBeNull();
  });

  it('is not offered for an empty field', () => {
    mountDate({ value: null, inputType: 'date' });
    expect(clearButton()).toBeNull();
  });

  it('is not offered for a read-only or a disabled field', () => {
    mountDate({ value: '2026-06-01', displayValue: '01.06.2026', editable: false });
    expect(document.querySelector('button.clearButton')).toBeNull();
    cleanup();
    document.body.replaceChildren();

    mountDate({ value: '2026-06-01', inputType: 'date', editable: false, disabled: true });
    expect(clearButton()).toBeNull();
  });
});
