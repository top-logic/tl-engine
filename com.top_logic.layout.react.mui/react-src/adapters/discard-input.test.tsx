// Escape in a field showing a rejected input, with the inputs and the field drawn by Material UI.

import { describe, it, expect, vi, afterEach } from 'vitest';
import { cleanup, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { register, replacePart, CMD_VALUE_CHANGED, VALUE_DEBOUNCE_MS } from 'tl-react-bridge';
import type { ChildControlJson } from 'tl-react-bridge';
import TLTextInput from '../../../com.top_logic.layout.react/react-src/controls/TLTextInput';
import TLNumberInput from '../../../com.top_logic.layout.react/react-src/controls/TLNumberInput';
import TLCheckbox from '../../../com.top_logic.layout.react/react-src/controls/TLCheckbox';
import MuiFormFieldAdapter from './MuiFormFieldAdapter';
import MuiDropdownSelectAdapter from './MuiDropdownSelectAdapter';
import MuiDatePickerAdapter from './MuiDatePickerAdapter';
import MuiTextInputAdapter from './MuiTextInputAdapter';
import MuiCheckboxAdapter from './MuiCheckboxAdapter';
import MuiButtonAdapter from './MuiButtonAdapter';
import MuiChipAdapter from './MuiChipAdapter';
import MuiFieldValueAdapter from './MuiFieldValueAdapter';
import { CONTROL_ID, matchDesktopPointer, mountAdapter, patchState, settle } from './wire-test-support';

replacePart('TextInput', MuiTextInputAdapter);
replacePart('Checkbox', MuiCheckboxAdapter);
replacePart('Button', MuiButtonAdapter);
replacePart('Chip', MuiChipAdapter);
replacePart('FieldValue', MuiFieldValueAdapter);

const CMD_DISCARD_INPUT = 'discardInput';

const TEXT = 'DiscardTestText';
const NUMBER = 'DiscardTestNumber';
const CHECKBOX = 'DiscardTestCheckbox';
const SELECT = 'DiscardTestSelect';
const DATE = 'DiscardTestDate';

register(TEXT, TLTextInput);
register(NUMBER, TLNumberInput);
register(CHECKBOX, TLCheckbox);
register(SELECT, MuiDropdownSelectAdapter);
register(DATE, MuiDatePickerAdapter);

const ALPHA = { value: 'a', label: 'Alpha' };
const BETA = { value: 'b', label: 'Beta' };
const CHOICE = { value: [ALPHA], optionsLoaded: true, options: [ALPHA, BETA], editable: true };

/** The state of a cell showing a rejected input. */
const REJECTED = { compact: true, error: 'Rejected.', discardInput: true };

/** The number of fields mounted so far: the bridge keeps the state of a control by its ID, so each input has its own. */
let mounted = 0;

/** Mounts a field around the given input; the gesture Escape the field declines reaches `outer`. */
function mountField(module: string, inputState: Record<string, unknown>, state: Record<string, unknown> = REJECTED) {
  const outer = vi.fn();
  const field = { controlId: 'input' + (++mounted), module, state: inputState } as ChildControlJson;
  const sent = mountAdapter(MuiFormFieldAdapter, { label: 'Value', field, ...state },
    { outer: { gesture: 'Escape', onGesture: outer } });
  return { sent, outer };
}

function root(): HTMLElement {
  return document.getElementById(CONTROL_ID)!;
}

/** Moves the focus into the input of the field. */
async function enter(): Promise<Element> {
  await userEvent.tab();
  expect(root().querySelector('.tl-form-field__input')!.contains(document.activeElement)).toBe(true);
  return document.activeElement!;
}

async function escape(): Promise<void> {
  await userEvent.keyboard('{Escape}');
  await settle();
}

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
});

describe('Escape in an MUI field with a rejected input', () => {
  it.each([
    [TEXT, { value: 'a b', hasError: true }],
    [NUMBER, { value: 'abc', hasError: true }],
    [CHECKBOX, { value: true, hasError: true }],
    [SELECT, { ...CHOICE, hasError: true }],
    [SELECT, { ...CHOICE, hasError: true, multiSelect: true, compact: true }],
    [SELECT, { ...CHOICE, hasError: true, value: [], freeEntry: true, rejectedText: 'Gamma' }],
    [DATE, { value: '2020-01-01', inputType: 'date', hasError: true }],
  ])('discards the input of a %s in the state %j', async (module, state) => {
    const { sent, outer } = mountField(module, state);
    matchDesktopPointer();
    await settle();
    const focused = await enter();

    await escape();
    expect(sent).toHaveBeenCalledWith(CMD_DISCARD_INPUT, {});
    patchState({ error: null, discardInput: false });
    await settle();
    expect(document.activeElement).toBe(focused);
    expect(outer).not.toHaveBeenCalled();

    // The key is spent, the next one is left to what is around the field.
    await escape();
    expect(sent).toHaveBeenCalledTimes(1);
    expect(outer).toHaveBeenCalledTimes(1);
  });

  it('closes the open list of a choice first', async () => {
    const { sent } = mountField(SELECT, { ...CHOICE, hasError: true });
    await enter();
    await userEvent.keyboard('{ArrowDown}');
    expect(screen.queryByRole('listbox')).not.toBeNull();

    await escape();
    expect(screen.queryByRole('listbox')).toBeNull();
    expect(sent).not.toHaveBeenCalled();

    await escape();
    expect(sent.mock.calls).toEqual([[CMD_DISCARD_INPUT, {}]]);
  });

  it('drops what was typed since', async () => {
    const { sent } = mountField(TEXT, { value: 'a b', hasError: true });
    await enter();
    await userEvent.keyboard('c');

    await escape();
    await new Promise(resolve => setTimeout(resolve, VALUE_DEBOUNCE_MS + 50));
    await settle();
    expect(sent.mock.calls.map(([command]) => command)).not.toContain(CMD_VALUE_CHANGED);
    expect(sent.mock.calls).toEqual([[CMD_DISCARD_INPUT, {}]]);
  });

  it('leaves the key to what is around a field without a rejected input', async () => {
    const { sent, outer } = mountField(TEXT, { value: '' }, { compact: true, error: 'Required.' });
    await enter();

    await escape();
    expect(outer).toHaveBeenCalledTimes(1);
    expect(sent).not.toHaveBeenCalled();
  });
});
