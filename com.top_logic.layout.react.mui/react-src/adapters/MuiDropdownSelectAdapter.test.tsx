// The wire contract of TLDropdownSelect, checked against the MUI adapter.

import { describe, it, expect, vi, afterEach } from 'vitest';
import { screen, cleanup, within, fireEvent } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { ANCHORED_OVERLAY_ATTR, CMD_VALUE_CHANGED, MENU_TRIGGER_ATTR, OPTION_TOOLTIP_PREFIX, TOOLTIP_ATTR, fieldLabel, register, replacePart } from 'tl-react-bridge';
import { deDE } from '@mui/material/locale';
import MuiDropdownSelectAdapter from './MuiDropdownSelectAdapter';
import { CONTROL_ID, mountAdapter, patchState, settle, styleRules } from './wire-test-support';
import type { MountOptions } from './wire-test-support';
import MuiChipAdapter from './MuiChipAdapter';
import { clearI18NCache } from '../../../com.top_logic.layout.react/react-src/bridge/i18n';
import MuiFieldValueAdapter from './MuiFieldValueAdapter';
import MuiButtonAdapter from './MuiButtonAdapter';

// The chosen options, the options with a color role and the chosen values of a field that is not editable.
replacePart('Chip', MuiChipAdapter);
replacePart('FieldValue', MuiFieldValueAdapter);
// The button of the shape `button`.
replacePart('Button', MuiButtonAdapter);

/** Command asking the server for the options. */
const CMD_LOAD_OPTIONS = 'loadOptions';

/** Command following the link of a displayed value. */
const CMD_GOTO = 'goto';

/** Argument of {@link CMD_GOTO}: the value of the option. */
const ARG_OPTION = 'option';

/** Argument of {@link CMD_VALUE_CHANGED}: the values of the chosen options. */
const ARG_VALUE = 'value';

/** Command entering a text of the user's own. */
const CMD_ENTER_TEXT = 'enterText';

/** Argument of {@link CMD_ENTER_TEXT}: the text. */
const ARG_TEXT = 'text';

/** The key of the label of the entry taking the typed text, which the test translations answer with. */
const KEY_USE_TEXT = 'js.dropdownSelect.useText';

/** The ID of the input inside the control. */
const INPUT_ID = CONTROL_ID + '-input';

/** The ID of the form field around the select. */
const FIELD_ID = 'f1';

const ALPHA = { value: 'a', label: 'Alpha' };
const BETA = { value: 'b', label: 'Beta', colorRole: 'error', image: 'css:fa-solid fa-star' };
const GAMMA = { value: 'c', label: 'Gamma' };
const OPTIONS = [ALPHA, BETA, GAMMA];

function mountDropdown(state: Record<string, unknown>, options?: MountOptions) {
  return mountAdapter(MuiDropdownSelectAdapter, state, options);
}

function changedTo(...values: string[]) {
  return [CMD_VALUE_CHANGED, { [ARG_VALUE]: values }];
}

function entered(text: string) {
  return [CMD_ENTER_TEXT, { [ARG_TEXT]: text }];
}

/** Opens the list of the field and returns it. */
async function openList() {
  await userEvent.click(screen.getByRole('button', { name: 'Open' }));
  return screen.findByRole('listbox');
}

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
  document.documentElement.lang = '';
});

describe('TLDropdownSelect as MUI Autocomplete', () => {
  it('shows the chosen option in its input, labelled by the form field', () => {
    const setInputId = vi.fn();
    mountDropdown({ value: [ALPHA], cssClass: 'my-class' },
      { fieldLabel: fieldLabel(FIELD_ID, CONTROL_ID, setInputId) });

    const input = screen.getByRole('combobox') as HTMLInputElement;
    expect(input.id).toBe(INPUT_ID);
    expect(input.value).toBe('Alpha');
    expect(input.getAttribute('aria-labelledby')).toBe(FIELD_ID + '-label');
    expect(setInputId).toHaveBeenCalledWith(INPUT_ID);
    expect(document.getElementById(CONTROL_ID)!.querySelector('.MuiAutocomplete-root.my-class')).not.toBeNull();
  });

  it('asks for its options when opened, shows the loading state, then the options', async () => {
    const sent = mountDropdown({ value: [ALPHA] });

    await userEvent.click(screen.getByRole('button', { name: 'Open' }));
    await settle();
    expect(sent.mock.calls).toEqual([[CMD_LOAD_OPTIONS, {}]]);
    expect(screen.getByText('Loading…')).toBeTruthy();

    patchState({ optionsLoaded: true, options: OPTIONS });
    const list = await screen.findByRole('listbox');
    expect(within(list).getAllByRole('option').map(option => option.textContent)).toEqual(['Alpha', 'Beta', 'Gamma']);
    expect(list.closest(`[${ANCHORED_OVERLAY_ATTR}]`)).not.toBeNull();
  });

  it('offers the explanation of every option of the list and every chip as tooltip, the list naming the field', async () => {
    mountDropdown({ value: [ALPHA], multiSelect: true, optionsLoaded: true, options: OPTIONS });

    const list = await openList();
    expect(within(list).getAllByRole('option').map(option => option.getAttribute(TOOLTIP_ATTR)))
      .toEqual([`key:${OPTION_TOOLTIP_PREFIX}b`, `key:${OPTION_TOOLTIP_PREFIX}c`]);
    expect(list.closest(`[${ANCHORED_OVERLAY_ATTR}]`)!.getAttribute(ANCHORED_OVERLAY_ATTR)).toBe(CONTROL_ID);
    const chip = document.getElementById(CONTROL_ID)!.querySelector(`[${TOOLTIP_ATTR}]`)!;
    expect(chip.textContent).toBe('Alpha');
    expect(chip.getAttribute(TOOLTIP_ATTR)).toBe(`key:${OPTION_TOOLTIP_PREFIX}a`);
  });

  it('does not ask again for options it has', async () => {
    const sent = mountDropdown({ value: [], optionsLoaded: true, options: OPTIONS });

    await openList();
    await settle();

    expect(sent).not.toHaveBeenCalled();
  });

  it('sends the value of the chosen option', async () => {
    const sent = mountDropdown({ value: [ALPHA], optionsLoaded: true, options: OPTIONS });

    const list = await openList();
    await userEvent.click(within(list).getByRole('option', { name: 'Gamma' }));
    await settle();

    expect(sent.mock.calls).toEqual([changedTo('c')]);
  });

  it('lists the chosen option of a single-valued field among the options, marked as selected', async () => {
    mountDropdown({ value: [BETA], optionsLoaded: true, options: OPTIONS });

    const list = await openList();
    const options = within(list).getAllByRole('option');
    expect(options.map(option => option.textContent)).toEqual(['Alpha', 'Beta', 'Gamma']);
    expect(options.map(option => option.getAttribute('aria-selected'))).toEqual(['false', 'true', 'false']);
  });

  it('sends nothing when the chosen option of a single-valued field is chosen again', async () => {
    const sent = mountDropdown({ value: [ALPHA], optionsLoaded: true, options: OPTIONS });

    const list = await openList();
    await userEvent.click(within(list).getByRole('option', { name: 'Alpha' }));
    await settle();

    expect(sent).not.toHaveBeenCalled();
  });

  it('leaves the chosen options of a multi-valued field out of the list', async () => {
    mountDropdown({ value: [BETA], multiSelect: true, optionsLoaded: true, options: OPTIONS });

    const list = await openList();
    expect(within(list).getAllByRole('option').map(option => option.textContent)).toEqual(['Alpha', 'Gamma']);
  });

  it('draws an option with a color role as a chip of that role with its icon', async () => {
    mountDropdown({ value: [], optionsLoaded: true, options: OPTIONS });

    const list = await openList();
    const beta = within(list).getByRole('option', { name: 'Beta' });
    expect(beta.querySelector('.MuiChip-colorError i.fa-star')).not.toBeNull();
  });

  it('sends the empty choice from its clear button, which a mandatory field lacks', async () => {
    const sent = mountDropdown({ value: [ALPHA], emptyOptionLabel: 'Keine Auswahl' });

    // MUI shows the clear button while the field is pointed at or focused; a hidden element has no
    // accessible name, so it is found by its title.
    await userEvent.setup({ pointerEventsCheck: 0 }).click(screen.getByTitle('Clear'));
    await settle();
    expect(sent.mock.calls).toEqual([changedTo()]);
    expect((screen.getByRole('combobox') as HTMLInputElement).placeholder).toBe('Keine Auswahl');

    cleanup();
    mountDropdown({ value: [ALPHA], mandatory: true });
    expect(screen.queryByTitle('Clear')).toBeNull();
  });

  it('shows the chosen options of a multi-valued field as chips and appends a new one', async () => {
    const sent = mountDropdown({ value: [ALPHA, BETA], multiSelect: true, optionsLoaded: true, options: OPTIONS });

    const root = document.getElementById(CONTROL_ID)!;
    expect(Array.from(root.querySelectorAll('.MuiChip-label')).map(chip => chip.textContent)).toEqual(['Alpha', 'Beta']);

    const list = await openList();
    expect(within(list).getAllByRole('option').map(option => option.textContent)).toEqual(['Gamma']);
    await userEvent.click(within(list).getByRole('option', { name: 'Gamma' }));
    await settle();

    expect(sent.mock.calls).toEqual([changedTo('a', 'b', 'c')]);
  });

  it('removes a chosen option of a multi-valued field with the button of its chip', async () => {
    const sent = mountDropdown({ value: [ALPHA, BETA], multiSelect: true });

    const chip = document.getElementById(CONTROL_ID)!.querySelectorAll('.MuiChip-root')[0];
    await userEvent.click(chip.querySelector('.MuiChip-deleteIcon')!);
    await settle();

    expect(sent.mock.calls).toEqual([changedTo('b')]);
  });

  it('shows the chosen options in little room as one line and removes one by choosing it again in the list', async () => {
    const sent = mountDropdown(
      { value: [ALPHA, GAMMA], multiSelect: true, compact: true, optionsLoaded: true, options: OPTIONS });

    const root = document.getElementById(CONTROL_ID)!;
    expect(root.querySelector('.tl-select__values--line')!.textContent).toBe('Alpha, Gamma');
    expect(root.querySelector('.MuiChip-root')).toBeNull();

    const list = await openList();
    expect(within(list).getAllByRole('option').map(option => [option.textContent, option.getAttribute('aria-selected')]))
      .toEqual([['Alpha', 'true'], ['Beta', 'false'], ['Gamma', 'true']]);
    await userEvent.click(within(list).getByRole('option', { name: 'Alpha' }));
    await settle();

    expect(sent.mock.calls).toEqual([changedTo('c')]);
  });

  it('keeps the chips of the chosen options out of the tab order', async () => {
    mountDropdown({ value: [ALPHA, BETA], multiSelect: true });

    const chips = Array.from(document.getElementById(CONTROL_ID)!.querySelectorAll('.MuiChip-root'));
    expect(chips).toHaveLength(2);
    chips.forEach(chip => expect(chip.getAttribute('tabindex')).toBe('-1'));
    await userEvent.tab();
    expect(chips).not.toContain(document.activeElement);
    expect(document.activeElement!.tagName).toBe('INPUT');
  });

  it('names its loading state in the page language', async () => {
    document.documentElement.lang = 'de';
    mountDropdown({ value: [] });

    await userEvent.click(screen.getByRole('button', { name: deDE.components!.MuiAutocomplete!.defaultProps!.openText }));

    expect(screen.getByText(deDE.components!.MuiAutocomplete!.defaultProps!.loadingText as string)).toBeTruthy();
  });

  it('shows the chosen options while read-only, following a link with goto', async () => {
    const sent = mountDropdown({ value: [{ ...ALPHA, link: true }, BETA], editable: false });

    expect(screen.queryByRole('combobox')).toBeNull();
    await userEvent.click(screen.getByRole('link', { name: 'Alpha' }));
    await settle();

    expect(sent.mock.calls).toEqual([[CMD_GOTO, { [ARG_OPTION]: 'a' }]]);
    expect(document.getElementById(CONTROL_ID)!.textContent).toContain('Beta');
  });

  it('opens nothing and sends nothing while disabled', async () => {
    const sent = mountDropdown({ value: [ALPHA], editable: false, disabled: true });

    expect((screen.getByRole('combobox') as HTMLInputElement).disabled).toBe(true);
    await userEvent.setup({ pointerEventsCheck: 0 }).click(screen.getByRole('combobox'));
    await settle();

    expect(screen.queryByRole('listbox')).toBeNull();
    expect(sent).not.toHaveBeenCalled();
  });
});

describe('TLDropdownSelect accepting free entry as MUI Autocomplete', () => {
  it('enters a typed text with Enter', async () => {
    const sent = mountDropdown({ value: [ALPHA], freeEntry: true, optionsLoaded: true, options: OPTIONS });

    const input = screen.getByRole('combobox');
    await userEvent.clear(input);
    await userEvent.type(input, ' Delta {Enter}');
    await settle();

    expect(sent.mock.calls).toEqual([entered('Delta')]);
  });

  it('chooses the highlighted option with Enter', async () => {
    const sent = mountDropdown({ value: [], freeEntry: true, optionsLoaded: true, options: OPTIONS });

    const input = screen.getByRole('combobox');
    await userEvent.type(input, 'Gam{ArrowDown}{Enter}');
    await settle();

    expect(sent.mock.calls).toEqual([changedTo('c')]);
  });

  it('offers the entry taking a text that names no option, and enters the text from it', async () => {
    const sent = mountDropdown({ value: [], multiSelect: true, freeEntry: true, optionsLoaded: true, options: OPTIONS });

    await userEvent.type(screen.getByRole('combobox'), 'Al');
    const list = await screen.findByRole('listbox');
    expect(within(list).getAllByRole('option').map(option => option.textContent)).toEqual(['Alpha', KEY_USE_TEXT]);
    await userEvent.click(within(list).getByRole('option', { name: KEY_USE_TEXT }));
    await settle();

    expect(sent.mock.calls).toEqual([entered('Al')]);
  });

  it('offers no entry taking a text that names an option', async () => {
    mountDropdown({ value: [], freeEntry: true, optionsLoaded: true, options: OPTIONS });

    await userEvent.type(screen.getByRole('combobox'), 'alpha');
    const list = await screen.findByRole('listbox');
    expect(within(list).getAllByRole('option').map(option => option.textContent)).toEqual(['Alpha']);
  });

  it('enters a typed text when the field is left', async () => {
    const sent = mountDropdown({ value: [], freeEntry: true, optionsLoaded: true, options: OPTIONS });

    await userEvent.type(screen.getByRole('combobox'), 'Delta');
    await userEvent.tab();
    await settle();

    expect(sent.mock.calls).toEqual([entered('Delta')]);
  });

  it('drops a typed text on Escape', async () => {
    const sent = mountDropdown({ value: [], freeEntry: true, optionsLoaded: true, options: OPTIONS });

    const input = screen.getByRole('combobox') as HTMLInputElement;
    await userEvent.type(input, 'Delta{Escape}');
    expect(input.value).toBe('');
    await userEvent.tab();
    await settle();

    expect(sent).not.toHaveBeenCalled();
  });

  it('enters nothing without free entry', async () => {
    const sent = mountDropdown({ value: [], optionsLoaded: true, options: OPTIONS });

    const input = screen.getByRole('combobox');
    await userEvent.type(input, 'Delta{Enter}');
    await userEvent.tab();
    await settle();

    expect(sent).not.toHaveBeenCalled();
    expect(screen.queryByRole('option', { name: KEY_USE_TEXT })).toBeNull();
  });
});

describe('A free entry the server has refused in the MUI Autocomplete', () => {
  const REFUSED = { freeEntry: true, hasError: true, rejectedText: 'abc', optionsLoaded: true, options: OPTIONS };

  function shown(): string {
    return (screen.getByRole('combobox') as HTMLInputElement).value;
  }

  it('stays in the input in place of the value, also when the field is mounted anew', () => {
    mountDropdown({ ...REFUSED, value: [ALPHA] });
    expect(shown()).toBe('abc');
    expect(screen.getByRole('combobox').getAttribute('aria-invalid')).toBe('true');
  });

  it('returns into the input the user has left', async () => {
    mountDropdown({ value: [ALPHA], freeEntry: true, optionsLoaded: true, options: OPTIONS });
    const input = screen.getByRole('combobox');
    await userEvent.clear(input);
    await userEvent.type(input, 'abc');
    await userEvent.tab();
    await settle();
    patchState({ rejectedText: 'abc', hasError: true });
    await settle();

    expect(shown()).toBe('abc');
  });

  it('is kept and not sent again when the field is only visited', async () => {
    const sent = mountDropdown({ ...REFUSED, value: [ALPHA] });
    await userEvent.click(screen.getByRole('combobox'));
    await userEvent.tab();
    await settle();

    expect(shown()).toBe('abc');
    expect(sent).not.toHaveBeenCalled();
  });

  it('is replaced by the corrected text', async () => {
    const sent = mountDropdown({ ...REFUSED, value: [ALPHA] });
    const input = screen.getByRole('combobox');
    await userEvent.clear(input);
    await userEvent.type(input, 'Delta');
    await userEvent.tab();
    await settle();
    expect(sent.mock.calls).toEqual([entered('Delta')]);

    patchState({ value: [{ value: 'd', label: 'Delta' }], rejectedText: null, hasError: false });
    await settle();
    expect(shown()).toBe('Delta');
  });

  it('is withdrawn by emptying the input, which shows the value again', async () => {
    const sent = mountDropdown({ ...REFUSED, value: [ALPHA] });
    await userEvent.clear(screen.getByRole('combobox'));
    await userEvent.tab();
    await settle();
    expect(sent.mock.calls).toEqual([entered('')]);

    patchState({ rejectedText: null, hasError: false });
    await settle();
    expect(shown()).toBe('Alpha');
  });

  it('is withdrawn by the clear button of a field without a value', async () => {
    const sent = mountDropdown({ ...REFUSED, value: [] });
    await userEvent.setup({ pointerEventsCheck: 0 }).click(screen.getByTitle('Clear'));
    await settle();

    expect(sent.mock.calls).toEqual([entered('')]);
  });

  it('is replaced by the option chosen, also by the one the field still holds', async () => {
    // The state holds the chosen options and those to choose from as objects of their own.
    const sent = mountDropdown({ ...REFUSED, value: [{ ...ALPHA }] });
    const input = screen.getByRole('combobox');
    await userEvent.clear(input);
    await userEvent.type(input, 'Alpha');
    await userEvent.click(within(await screen.findByRole('listbox')).getByRole('option', { name: 'Alpha' }));
    await settle();

    expect(sent.mock.calls).toEqual([changedTo('a')]);
  });

  it('stands in the input of a multi-valued field beside its chips', () => {
    mountDropdown({ ...REFUSED, value: [ALPHA], multiSelect: true });
    expect(shown()).toBe('abc');
    expect(screen.getByText('Alpha')).not.toBeNull();
  });
});

describe('Marking options of a multi-valued field in the MUI Autocomplete', () => {
  /** The key of the line counting the marked options. */
  const KEY_MARKED = 'js.dropdownSelect.marked';

  const DELTA = { value: 'd', label: 'Delta' };
  const EPSILON = { value: 'e', label: 'Epsilon' };
  const MANY = { multiSelect: true, optionsLoaded: true, options: [ALPHA, BETA, GAMMA, DELTA, EPSILON] };

  // The texts of the next test are fetched anew, not taken from the ones given here.
  afterEach(() => clearI18NCache());

  function mountMarking(state: Record<string, unknown>) {
    return mountDropdown(state, { translations: { [KEY_MARKED]: '{0} marked' } });
  }

  function input(): HTMLInputElement {
    return screen.getByRole('combobox') as HTMLInputElement;
  }

  function option(label: string): HTMLElement {
    return within(screen.getByRole('listbox')).getByRole('option', { name: label });
  }

  /** The labels of the marked options of the open list. */
  function marked(): string[] {
    return within(screen.getByRole('listbox')).getAllByRole('option')
      .filter(row => row.getAttribute('aria-selected') === 'true').map(row => row.textContent ?? '');
  }

  /** The line counting the marked options, `null` without one; MUI's own status of the list is empty. */
  function countLine(): string | null {
    return screen.queryAllByRole('status').map(line => line.textContent).find(text => text) ?? null;
  }

  /** Clicks the option of the given label holding the given modifier key (e.g. `{Control>}`). */
  async function clickWith(modifier: string, label: string) {
    const user = userEvent.setup();
    await user.keyboard(modifier);
    await user.click(option(label));
    await user.keyboard(modifier.replace('{', '{/').replace('>', ''));
  }

  // Ctrl is the command key of the platform (isCommandKeyHeld); the test environment is no Apple platform.
  it('toggles a mark with Ctrl + click, sending nothing and keeping the list and the typed text', async () => {
    const sent = mountMarking(MANY);
    await userEvent.type(input(), 'a');
    await clickWith('{Control>}', 'Alpha');
    await clickWith('{Control>}', 'Gamma');
    await settle();

    expect(sent).not.toHaveBeenCalled();
    expect(marked()).toEqual(['Alpha', 'Gamma']);
    expect(input().value).toBe('a');
    expect(countLine()).toBe('2 marked');

    await clickWith('{Control>}', 'Alpha');
    expect(marked()).toEqual(['Gamma']);
  });

  it('marks the range from the option toggled last to the one clicked with Shift', async () => {
    const sent = mountMarking(MANY);
    await openList();
    await clickWith('{Control>}', 'Delta');
    await clickWith('{Shift>}', 'Beta');
    await settle();

    expect(sent).not.toHaveBeenCalled();
    expect(marked()).toEqual(['Beta', 'Gamma', 'Delta']);
  });

  it('marks a range with Shift + arrow keys, and unmarks what the range marked when it shrinks', async () => {
    mountMarking(MANY);
    await openList();
    await userEvent.keyboard('{ArrowDown}{ArrowDown}');
    await userEvent.keyboard('{Shift>}{ArrowDown}{/Shift}');
    expect(marked()).toEqual(['Beta', 'Gamma']);
    await userEvent.keyboard('{Shift>}{ArrowDown}{ArrowUp}{ArrowUp}{/Shift}');
    expect(marked()).toEqual(['Beta']);

    // The arrow keys alone move the highlight and leave the marks; a new range starts at the highlight.
    await userEvent.keyboard('{ArrowDown}{ArrowDown}{Shift>}{ArrowDown}{/Shift}');
    expect(marked()).toEqual(['Beta', 'Delta', 'Epsilon']);
  });

  it('toggles the mark of the highlighted option with Ctrl + Space', async () => {
    mountMarking(MANY);
    await openList();
    await userEvent.keyboard('{ArrowDown}{Control>} {/Control}');
    expect(marked()).toEqual(['Alpha']);
    await userEvent.keyboard('{Control>} {/Control}');
    expect(marked()).toEqual([]);
  });

  it('takes all marked options with Enter in one change, after the chosen ones in the order of the options', async () => {
    const sent = mountMarking({ ...MANY, value: [GAMMA] });
    await userEvent.type(input(), 'l');
    await clickWith('{Control>}', 'Delta');
    await clickWith('{Control>}', 'Alpha');
    await userEvent.keyboard('{Enter}');
    await settle();

    expect(sent.mock.calls).toEqual([changedTo('c', 'a', 'd')]);
    expect(input().value).toBe('');
    expect(screen.getByRole('listbox')).not.toBeNull();
    expect(countLine()).toBeNull();
  });

  it('keeps the marks while the typed text changes, counting the hidden ones, and takes them all', async () => {
    const sent = mountMarking(MANY);
    await userEvent.type(input(), 'Al');
    await clickWith('{Control>}', 'Alpha');
    // Typing on without a click into the input, which MUI takes as closing the list.
    await userEvent.keyboard('{Backspace}{Backspace}Eps');
    await clickWith('{Control>}', 'Epsilon');
    expect(within(screen.getByRole('listbox')).getAllByRole('option').map(row => row.textContent)).toEqual(['Epsilon']);
    expect(countLine()).toBe('2 marked');

    await userEvent.keyboard('{Enter}');
    await settle();
    expect(sent.mock.calls).toEqual([changedTo('a', 'e')]);
  });

  it('drops the marks with Escape, and closes the list with the next one', async () => {
    const sent = mountMarking(MANY);
    await openList();
    await clickWith('{Control>}', 'Alpha');
    await userEvent.keyboard('{Escape}');
    expect(marked()).toEqual([]);
    expect(screen.queryByRole('listbox')).not.toBeNull();

    await userEvent.keyboard('{Escape}');
    await settle();
    expect(screen.queryByRole('listbox')).toBeNull();
    expect(sent).not.toHaveBeenCalled();
  });

  it('takes the marked options when the field is left', async () => {
    const sent = mountMarking(MANY);
    await openList();
    await clickWith('{Control>}', 'Gamma');
    await clickWith('{Control>}', 'Alpha');
    await userEvent.tab();
    await settle();

    expect(sent.mock.calls).toEqual([changedTo('a', 'c')]);
    expect(screen.queryByRole('listbox')).toBeNull();
  });

  it('takes the marked options when the list is closed by its button', async () => {
    const sent = mountMarking(MANY);
    await openList();
    await clickWith('{Control>}', 'Beta');
    await userEvent.click(screen.getByRole('button', { name: 'Close' }));
    await settle();

    expect(sent.mock.calls).toEqual([changedTo('b')]);
  });

  it('takes the marks and the typed text of a free entry when the field is left', async () => {
    const sent = mountMarking({ ...MANY, freeEntry: true });
    await userEvent.type(input(), 'a');
    await clickWith('{Control>}', 'Alpha');
    await userEvent.type(input(), 'Zeta');
    await userEvent.tab();
    await settle();

    expect(sent.mock.calls).toEqual([changedTo('a'), entered('aZeta')]);
  });

  it('takes only the option clicked without a modifier, the marks staying and the list open', async () => {
    const sent = mountMarking(MANY);
    await openList();
    await clickWith('{Control>}', 'Alpha');
    await userEvent.click(option('Beta'));
    await settle();

    expect(sent.mock.calls).toEqual([changedTo('b')]);
    expect(marked()).toEqual(['Alpha']);
    expect(countLine()).toBe('1 marked');
  });

  it('marks only the options not chosen in little room, with a check mark the chosen ones lack', async () => {
    const sent = mountMarking({ ...MANY, compact: true, value: [ALPHA] });
    await openList();
    await clickWith('{Control>}', 'Beta');
    const check = (label: string) => option(label).querySelector('.fa-check') !== null;
    expect([check('Alpha'), check('Beta')]).toEqual([false, true]);
    expect(marked()).toEqual(['Alpha', 'Beta']);

    // A chosen option is no option to mark: Ctrl + click removes it, as a click does.
    await clickWith('{Control>}', 'Alpha');
    await settle();
    expect(sent.mock.calls).toEqual([changedTo()]);
  });
});

describe('The scroll position of the list of a multi-valued field in the MUI Autocomplete', () => {
  const MANY = {
    value: [], multiSelect: true, optionsLoaded: true,
    options: [ALPHA, BETA, GAMMA, { value: 'd', label: 'Delta' }, { value: 'e', label: 'Epsilon' }],
  };

  /**
   * The list, whose scroll position jsdom does not keep: it gets a position of its own, which the
   * test sets and reads, and which MUI's reset of the scroll position writes.
   */
  function scrolledList(): HTMLElement {
    const list = screen.getByRole('listbox');
    let position = 0;
    Object.defineProperty(list, 'scrollTop', {
      configurable: true,
      get: () => position,
      set: (scrolled: number) => { position = scrolled; },
    });
    list.scrollTop = 120;
    return list;
  }

  async function clickWith(modifier: string, label: string) {
    const user = userEvent.setup();
    await user.keyboard(modifier);
    await user.click(within(screen.getByRole('listbox')).getByRole('option', { name: label }));
    await user.keyboard(modifier.replace('{', '{/').replace('>', ''));
  }

  it('stays where it is when Escape drops the marks', async () => {
    mountDropdown(MANY);
    await openList();
    const list = scrolledList();
    await clickWith('{Control>}', 'Gamma');
    await userEvent.keyboard('{Escape}');
    await settle();

    expect(screen.getByRole('listbox')).toBe(list);
    expect(list.scrollTop).toBe(120);
  });

  it('stays where it is when Enter takes the marked options', async () => {
    const sent = mountDropdown(MANY);
    await openList();
    const list = scrolledList();
    await clickWith('{Control>}', 'Gamma');
    await clickWith('{Control>}', 'Delta');
    await userEvent.keyboard('{Enter}');
    await settle();

    expect(sent.mock.calls).toEqual([changedTo('c', 'd')]);
    expect(screen.getByRole('listbox')).toBe(list);
    expect(list.scrollTop).toBe(120);
  });

  it('stays where it is when a click takes one option while others are marked', async () => {
    const sent = mountDropdown(MANY);
    await openList();
    const list = scrolledList();
    await clickWith('{Control>}', 'Gamma');
    await userEvent.click(within(list).getByRole('option', { name: 'Delta' }));
    await settle();

    expect(sent.mock.calls).toEqual([changedTo('d')]);
    expect(screen.getByRole('listbox')).toBe(list);
    expect(list.scrollTop).toBe(120);
  });

  it('stays where it is when a click takes an option after the marks were dropped', async () => {
    const sent = mountDropdown(MANY);
    await openList();
    const list = scrolledList();
    await clickWith('{Control>}', 'Gamma');
    await userEvent.keyboard('{Escape}');
    await userEvent.click(within(list).getByRole('option', { name: 'Delta' }));
    await settle();

    expect(sent.mock.calls).toEqual([changedTo('d')]);
    expect(screen.getByRole('listbox')).toBe(list);
    expect(list.scrollTop).toBe(120);
  });
});

describe('A single-valued field in the MUI Autocomplete marks nothing', () => {
  it.each(['Shift', 'Control', 'Meta'])('chooses the option clicked with %s and closes the list', async (modifier) => {
    const sent = mountDropdown({ value: [], optionsLoaded: true, options: OPTIONS });
    const list = await openList();
    const user = userEvent.setup();
    await user.keyboard(`{${modifier}>}`);
    await user.click(within(list).getByRole('option', { name: 'Gamma' }));
    await user.keyboard(`{/${modifier}}`);
    await settle();

    expect(sent.mock.calls).toEqual([changedTo('c')]);
    expect(screen.queryByRole('listbox')).toBeNull();
  });

  it('neither marks with Ctrl + Space nor with Shift + arrow keys', async () => {
    mountDropdown({ value: [], optionsLoaded: true, options: OPTIONS });
    await openList();
    await userEvent.keyboard('{Shift>}{ArrowDown}{ArrowDown}{/Shift}{Control>} {/Control}');

    const list = screen.getByRole('listbox');
    expect(within(list).getAllByRole('option').filter(row => row.getAttribute('aria-selected') === 'true')).toEqual([]);
    expect(screen.queryAllByRole('status').filter(line => line.textContent)).toEqual([]);
  });
});

describe('The highlight of the list of the MUI Autocomplete', () => {
  const MANY = { multiSelect: true, value: [], optionsLoaded: true, options: OPTIONS };

  function highlighted(): string | null {
    return screen.getByRole('listbox').querySelector('[role="option"].Mui-focused')?.textContent ?? null;
  }

  it('stops at the first and at the last option instead of wrapping around', async () => {
    mountDropdown(MANY);
    await openList();
    await userEvent.keyboard('{ArrowDown}{ArrowUp}');
    expect(highlighted()).toBe('Alpha');
    await userEvent.keyboard('{End}');
    expect(highlighted()).toBe('Gamma');
    await userEvent.keyboard('{ArrowDown}');
    expect(highlighted()).toBe('Gamma');
    await userEvent.keyboard('{Home}');
    expect(highlighted()).toBe('Alpha');
  });

  it('follows the pointer when it is moved, not when the list is moved under it', async () => {
    mountDropdown(MANY);
    const list = await openList();
    const gamma = within(list).getByRole('option', { name: 'Gamma' });
    // The pointer rests over an option.
    fireEvent.mouseMove(gamma, { clientX: 100, clientY: 100 });
    await userEvent.keyboard('{ArrowDown}');
    expect(highlighted()).toBe('Alpha');

    // The list scrolled under the resting pointer.
    fireEvent.mouseMove(gamma, { clientX: 100, clientY: 100 });
    expect(highlighted()).toBe('Alpha');

    fireEvent.mouseMove(gamma, { clientX: 100, clientY: 103 });
    expect(highlighted()).toBe('Gamma');
  });
});

describe('TLDropdownSelect in the shape of a button, as MUI', () => {
  const BUTTON = { display: 'button', label: 'Add entry' };

  it('is a button named by the label of the field, showing the icon for adding and no value', () => {
    mountDropdown({ ...BUTTON, value: [ALPHA] });

    const button = screen.getByRole('button', { name: 'Add entry' });
    expect(button.getAttribute('aria-haspopup')).toBe('listbox');
    expect(button.getAttribute('aria-expanded')).toBe('false');
    expect(button.querySelector('.fa-plus')).not.toBeNull();
    expect(button.textContent).not.toContain('Alpha');
    expect(screen.queryByRole('combobox')).toBeNull();
  });

  it('shows the icon the server sends', () => {
    mountDropdown({ ...BUTTON, buttonImage: 'css:fa-solid fa-file-circle-plus' });

    expect(screen.getByRole('button', { name: 'Add entry' }).querySelector('.fa-file-circle-plus')).not.toBeNull();
  });

  it('asks for its options when opened, then picks one by typing and Enter', async () => {
    const sent = mountDropdown(BUTTON);

    await userEvent.click(screen.getByRole('button', { name: 'Add entry' }));
    await settle();
    expect(sent.mock.calls).toEqual([[CMD_LOAD_OPTIONS, {}]]);

    patchState({ optionsLoaded: true, options: OPTIONS });
    const list = await screen.findByRole('listbox');
    expect(within(list).getAllByRole('option').map(option => option.textContent)).toEqual(['Alpha', 'Beta', 'Gamma']);
    expect(list.closest(`[${ANCHORED_OVERLAY_ATTR}]`)!.getAttribute(ANCHORED_OVERLAY_ATTR)).toBe(CONTROL_ID);
    const input = screen.getByRole('combobox');
    expect(document.activeElement).toBe(input);

    await userEvent.keyboard('Gam');
    await userEvent.keyboard('{ArrowDown}{Enter}');
    await settle();
    expect(sent.mock.calls.slice(1)).toEqual([changedTo('c')]);
    expect(screen.queryByRole('listbox')).toBeNull();
    expect(document.activeElement).toBe(screen.getByRole('button', { name: 'Add entry' }));
  });

  it('closes with Escape, returning the focus to the button', async () => {
    mountDropdown({ ...BUTTON, optionsLoaded: true, options: OPTIONS });

    await userEvent.click(screen.getByRole('button', { name: 'Add entry' }));
    await screen.findByRole('listbox');
    await userEvent.keyboard('{Escape}');

    expect(screen.queryByRole('listbox')).toBeNull();
    expect(document.activeElement).toBe(screen.getByRole('button', { name: 'Add entry' }));
  });

  it('gives the focus to the button of the menu it is an entry of', async () => {
    const menuButton = document.createElement('button');
    menuButton.id = 'menu-button';
    document.body.appendChild(menuButton);
    mountDropdown({ ...BUTTON, optionsLoaded: true, options: OPTIONS }, { buttonDefaults: { appearance: 'menu-item' } });
    document.getElementById(CONTROL_ID)!.parentElement!.setAttribute(MENU_TRIGGER_ATTR, menuButton.id);

    await userEvent.click(screen.getByText('Add entry'));
    await screen.findByRole('listbox');
    expect(document.activeElement).toBe(screen.getByRole('combobox'));
    await userEvent.keyboard('{Escape}');

    expect(screen.queryByRole('listbox')).toBeNull();
    expect(document.activeElement).toBe(menuButton);
    menuButton.remove();
  });

  it('is disabled while the field is not editable', () => {
    mountDropdown({ ...BUTTON, editable: false, value: [ALPHA] });

    expect((screen.getByRole('button', { name: 'Add entry' }) as HTMLButtonElement).disabled).toBe(true);
  });

  it('shows its label beside the icon where the server asks for it', () => {
    mountDropdown({ ...BUTTON, buttonLabelShown: true });

    const button = screen.getByRole('button', { name: 'Add entry' });
    expect(button.textContent).toContain('Add entry');
    expect(button.querySelector('.fa-plus')).not.toBeNull();
  });

  it('is rendered by the TopLogic component registered for the module where it chooses several options', () => {
    register('TLDropdownSelect', ({ controlId }) => <span data-testid="registered">{controlId}</span>);
    mountDropdown({ ...BUTTON, value: [], options: OPTIONS, optionsLoaded: true, multiSelect: true });
    expect(screen.getByTestId('registered').textContent).toBe(CONTROL_ID);
    expect(screen.queryByRole('button')).toBeNull();
  });
});

/** Two options below "Greek", two below "Latin", one belonging to no group. */
const GROUPS = [{ label: 'Greek' }, { label: 'Latin' }, {}];
const GREEK_A = { value: 'a', label: 'Alpha', group: 0 };
const GREEK_B = { value: 'b', label: 'Beta', group: 0 };
const LATIN_L = { value: 'l', label: 'Lima', group: 1 };
const LATIN_M = { value: 'm', label: 'Mike', group: 1 };
const LOOSE = { value: 'x', label: 'Other', group: 2 };
const GROUPED = [GREEK_A, GREEK_B, LATIN_L, LATIN_M, LOOSE];

describe('TLDropdownSelect with grouped options as MUI Autocomplete', () => {
  const mountGrouped = (state: Record<string, unknown>, options?: MountOptions) =>
    mountDropdown({ options: GROUPED, optionsLoaded: true, groups: GROUPS, value: [], ...state }, options);

  /** The groups named by a heading, each with its options, and the options outside of them. */
  const listed = (list: HTMLElement) => ({
    groups: within(list).queryAllByRole('group').map(group => [
      document.getElementById(group.getAttribute('aria-labelledby')!)!.textContent,
      ...within(group).getAllByRole('option').map(option => option.textContent)]),
    loose: within(list).queryAllByRole('option').filter(option => !option.closest('[role=group]'))
      .map(option => option.textContent),
  });

  it('lists the options below the headings of their groups', async () => {
    mountGrouped({ multiSelect: true });

    expect(listed(await openList()))
      .toEqual({ groups: [['Greek', 'Alpha', 'Beta'], ['Latin', 'Lima', 'Mike']], loose: ['Other'] });
  });

  it('passes over the headings with the arrow keys', async () => {
    const sent = mountGrouped({ multiSelect: true });
    await openList();

    await userEvent.keyboard('{ArrowDown}{ArrowDown}{ArrowDown}{Enter}');
    await settle();

    expect(sent.mock.calls).toEqual([changedTo('l')]);
  });

  it('hides the heading of a group the typed text leaves without options, the entry standing in no group', async () => {
    mountGrouped({ multiSelect: true, freeEntry: true });

    await userEvent.type(screen.getByRole('combobox'), 'mik');

    const list = screen.getByRole('listbox');
    expect(listed(list).groups).toEqual([['Latin', 'Mike']]);
    expect(listed(list).loose).toHaveLength(1);
  });

  it('shows the chips group by group after the headings, removing the one clicked', async () => {
    const sent = mountGrouped({ multiSelect: true, value: [LATIN_L, GREEK_B] });
    const field = document.getElementById(CONTROL_ID)!;

    expect(Array.from(field.querySelectorAll('.tl-select__values-heading')).map(e => e.textContent))
      .toEqual(['Greek: ', 'Latin: ']);
    expect(Array.from(field.querySelectorAll('.MuiChip-root')).map(e => e.textContent)).toEqual(['Beta', 'Lima']);
    // The groups stand in lines of their own, without the text separating them in a single line.
    const separator = field.querySelector('.tl-select__values-break')!;
    const { style } = styleRules().find(rule => rule.selectorText.endsWith('.tl-select__values-break')
      && separator.matches(rule.selectorText))!;
    expect(['flex-basis', 'height', 'overflow'].map(name => style.getPropertyValue(name))).toEqual(['100%', '0', 'hidden']);
    await userEvent.click(field.querySelector('.MuiChip-root .MuiChip-deleteIcon')!);
    await settle();

    expect(sent.mock.calls).toEqual([changedTo('l')]);
  });

  it('keeps the stored order when an option is added to values shown group by group', async () => {
    const sent = mountGrouped({ multiSelect: true, value: [LATIN_L, GREEK_B] });
    await openList();

    await userEvent.click(screen.getByRole('option', { name: 'Alpha' }));
    await settle();

    expect(sent.mock.calls).toEqual([changedTo('l', 'b', 'a')]);
  });

  it('shows the values group by group while read-only', () => {
    mountGrouped({ multiSelect: true, value: [GREEK_A, LATIN_L], editable: false });

    expect(document.getElementById(CONTROL_ID)!.textContent).toBe('Greek: Alpha; Latin: Lima');
  });

  it('lists the groups in the shape of a button', async () => {
    mountGrouped({ display: 'button', label: 'Add' });

    await userEvent.click(screen.getByRole('button', { name: 'Add' }));

    expect(listed(await screen.findByRole('listbox')).groups)
      .toEqual([['Greek', 'Alpha', 'Beta'], ['Latin', 'Lima', 'Mike']]);
  });
});
