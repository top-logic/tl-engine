// The wire contract of TLChoiceGroup, checked against the MUI adapter.

import { describe, it, expect, vi, afterEach } from 'vitest';
import { screen, cleanup } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { CMD_VALUE_CHANGED, OPTION_TOOLTIP_PREFIX, TOOLTIP_ATTR, fieldLabel, replacePart } from 'tl-react-bridge';
import MuiChoiceGroupAdapter from './MuiChoiceGroupAdapter';
import MuiCheckboxAdapter from './MuiCheckboxAdapter';
import { CONTROL_ID, mountAdapter, patchState, settle } from './wire-test-support';
import type { MountOptions } from './wire-test-support';
import MuiChipAdapter from './MuiChipAdapter';
import MuiFieldValueAdapter from './MuiFieldValueAdapter';

// The checkboxes of a group of several options are drawn by the part Checkbox.
replacePart('Checkbox', MuiCheckboxAdapter);
// The options with a color role and the chosen values of a field that is not editable.
replacePart('Chip', MuiChipAdapter);
replacePart('FieldValue', MuiFieldValueAdapter);

/** Argument of {@link CMD_VALUE_CHANGED}: the values of the chosen options. */
const ARG_VALUE = 'value';

/** The ID of the form field around the group. */
const FIELD_ID = 'f1';

/** The label of the choice of no option. */
const NONE = 'Keine';

const ALPHA = { value: 'a', label: 'Alpha' };
const BETA = { value: 'b', label: 'Beta' };
const GAMMA = { value: 'c', label: 'Gamma' };
const OPTIONS = [ALPHA, BETA, GAMMA];

function mountGroup(state: Record<string, unknown>, options?: MountOptions) {
  return mountAdapter(MuiChoiceGroupAdapter,
    { options: OPTIONS, display: 'radio', emptyOptionLabel: NONE, ...state }, options);
}

function changedTo(...values: string[]) {
  return [CMD_VALUE_CHANGED, { [ARG_VALUE]: values }];
}

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
});

describe('TLChoiceGroup as MUI RadioGroup', () => {
  it('renders a radio per option after the empty option, in a labelled radio group', () => {
    mountGroup({ value: [BETA] }, { fieldLabel: fieldLabel(FIELD_ID, CONTROL_ID, vi.fn()) });

    const group = screen.getByRole('radiogroup');
    expect(group.id).toBe(CONTROL_ID);
    expect(group.getAttribute('aria-labelledby')).toBe(FIELD_ID + '-label');
    expect(screen.getAllByRole('radio').map(radio => radio.closest('label')!.textContent))
      .toEqual([NONE, 'Alpha', 'Beta', 'Gamma']);
    expect(screen.getByRole('radio', { name: 'Beta' })).toHaveProperty('checked', true);
  });

  it('offers the explanation of every option as tooltip of its radio button', () => {
    mountGroup({ value: [] });

    const beta = screen.getByRole('radio', { name: 'Beta' });
    expect(beta.closest(`[${TOOLTIP_ATTR}]`)!.getAttribute(TOOLTIP_ATTR))
      .toBe(`key:${OPTION_TOOLTIP_PREFIX}b`);
    expect(screen.getByRole('radio', { name: NONE }).closest(`[${TOOLTIP_ATTR}]`)).toBeNull();
  });

  it('offers no empty option for a mandatory field and lays the options out in a row', () => {
    mountGroup({ value: [], mandatory: true, orientation: 'horizontal' });

    expect(screen.queryByRole('radio', { name: NONE })).toBeNull();
    expect(screen.getByRole('radiogroup').classList).toContain('MuiFormGroup-row');
  });

  it('sends the chosen option, and the empty choice for the empty option', async () => {
    const sent = mountGroup({ value: [ALPHA] });

    await userEvent.click(screen.getByRole('radio', { name: 'Gamma' }));
    await userEvent.click(screen.getByRole('radio', { name: NONE }));
    await settle();

    expect(sent.mock.calls).toEqual([changedTo('c'), changedTo()]);
  });

  it('moves the choice with the arrow keys', async () => {
    const sent = mountGroup({ value: [ALPHA], mandatory: true });

    screen.getByRole('radio', { name: 'Alpha' }).focus();
    await userEvent.keyboard('{ArrowDown}');
    await settle();

    expect(sent.mock.calls).toEqual([changedTo('b')]);
  });

  it('shows the chosen values while read-only', () => {
    mountGroup({ value: [GAMMA], editable: false });

    expect(screen.queryByRole('radiogroup')).toBeNull();
    expect(document.getElementById(CONTROL_ID)!.textContent).toBe('Gamma');
  });

  it('sends nothing while disabled', async () => {
    const sent = mountGroup({ value: [], editable: false, disabled: true });

    const radio = screen.getByRole('radio', { name: 'Beta' });
    expect(radio).toHaveProperty('disabled', true);
    await userEvent.setup({ pointerEventsCheck: 0 }).click(radio);
    await settle();

    expect(sent).not.toHaveBeenCalled();
  });
});

describe('TLChoiceGroup of several options as MUI checkboxes', () => {
  it('renders a checkbox per option in a labelled group, without an empty option', () => {
    mountGroup({ value: [ALPHA, GAMMA], multiSelect: true },
      { fieldLabel: fieldLabel(FIELD_ID, CONTROL_ID, vi.fn()) });

    const group = screen.getByRole('group');
    expect(group.id).toBe(CONTROL_ID);
    expect(group.getAttribute('aria-labelledby')).toBe(FIELD_ID + '-label');
    expect(screen.getAllByRole('checkbox').map(box => (box as HTMLInputElement).checked)).toEqual([true, false, true]);
    // Each option is the label of an MUI checkbox drawn by the part.
    const alpha = screen.getByRole('checkbox', { name: 'Alpha' });
    expect(alpha.closest('.MuiCheckbox-root')).not.toBeNull();
    expect(alpha.closest('label')!.classList).toContain('MuiFormControlLabel-root');
    expect(group.contains(alpha)).toBe(true);
  });

  it('offers the explanation of every option as tooltip of its checkbox and its label', () => {
    mountGroup({ value: [], multiSelect: true });

    const alpha = screen.getByRole('checkbox', { name: 'Alpha' });
    expect(alpha.closest(`[${TOOLTIP_ATTR}]`)!.getAttribute(TOOLTIP_ATTR)).toBe(`key:${OPTION_TOOLTIP_PREFIX}a`);
    const text = screen.getByText('Alpha');
    expect(text.closest(`[${TOOLTIP_ATTR}]`)!.getAttribute(TOOLTIP_ATTR)).toBe(`key:${OPTION_TOOLTIP_PREFIX}a`);
  });

  it('toggles the options, also before the server answers', async () => {
    const sent = mountGroup({ value: [ALPHA], multiSelect: true });

    await userEvent.click(screen.getByRole('checkbox', { name: 'Beta' }));
    await userEvent.click(screen.getByRole('checkbox', { name: 'Alpha' }));
    await settle();

    expect(sent.mock.calls).toEqual([changedTo('a', 'b'), changedTo('b')]);
  });

  /** The labels of the checked boxes. */
  function checked(): string[] {
    return screen.getAllByRole('checkbox').filter(box => (box as HTMLInputElement).checked)
      .map(box => box.closest('label')!.textContent!);
  }

  it('keeps every edit when the answer to the first arrives before the second is answered', async () => {
    const sent = mountGroup({ value: [], multiSelect: true });
    const answers: (() => void)[] = [];
    const record = vi.mocked(fetch).getMockImplementation()!;
    vi.stubGlobal('fetch', vi.fn(async (url: string, init?: RequestInit) => {
      // The server answers without the state the commands lead to, which the test brings.
      const { controlId, command, arguments: args } = JSON.parse(String(init?.body ?? '{}'));
      if (controlId !== CONTROL_ID) return record(url, init);
      sent(command, args);
      await new Promise<void>(resolve => answers.push(resolve));
      return new Response('{}', { status: 200 });
    }));

    await userEvent.click(screen.getByRole('checkbox', { name: 'Alpha' }));
    await userEvent.click(screen.getByRole('checkbox', { name: 'Beta' }));
    await settle();
    patchState({ value: [ALPHA] });
    answers.shift()!();
    await settle();
    expect(checked()).toEqual(['Alpha', 'Beta']);

    await userEvent.click(screen.getByRole('checkbox', { name: 'Gamma' }));
    await settle();
    patchState({ value: [ALPHA, BETA] });
    answers.shift()!();
    await settle();
    expect(sent.mock.calls).toEqual([changedTo('a'), changedTo('a', 'b'), changedTo('a', 'b', 'c')]);

    // The server refuses the last edit: its answer brings no value, and the one before applies.
    answers.shift()!();
    await settle();
    expect(checked()).toEqual(['Alpha', 'Beta']);
  });

  it('marks every checkbox of an invalid field', () => {
    mountGroup({ value: [], multiSelect: true, hasError: true });

    const boxes = screen.getAllByRole('checkbox');
    expect(boxes.every(box => box.getAttribute('aria-invalid') === 'true')).toBe(true);
    expect(boxes.every(box => box.closest('.MuiCheckbox-root')!.classList.contains('MuiCheckbox-colorError'))).toBe(true);
    // The group itself takes no aria-invalid.
    expect(screen.getByRole('group').hasAttribute('aria-invalid')).toBe(false);
  });

  it('colors every checkbox of a questionable field, without marking it invalid', () => {
    mountGroup({ value: [], multiSelect: true, hasWarnings: true });

    const boxes = screen.getAllByRole('checkbox');
    expect(boxes.some(box => box.hasAttribute('aria-invalid'))).toBe(false);
    expect(boxes.every(box => box.closest('.MuiCheckbox-root')!.classList.contains('MuiCheckbox-colorWarning'))).toBe(true);
  });

  it('sends nothing while disabled', async () => {
    const sent = mountGroup({ value: [ALPHA], multiSelect: true, editable: false, disabled: true });

    const boxes = screen.getAllByRole('checkbox') as HTMLInputElement[];
    expect(boxes.every(box => box.disabled)).toBe(true);
    await userEvent.setup({ pointerEventsCheck: 0 }).click(boxes[1]);
    await settle();

    expect(sent).not.toHaveBeenCalled();
  });
});

/** Two options below "Greek", one below "Latin", one belonging to no group. */
const GROUPS = [{ label: 'Greek' }, { label: 'Latin' }, {}];
const GROUPED = [
  { value: 'a', label: 'Alpha', group: 0 }, { value: 'b', label: 'Beta', group: 0 },
  { value: 'l', label: 'Lambda', group: 1 }, { value: 'x', label: 'Other', group: 2 },
];

describe('TLChoiceGroup with grouped options as MUI', () => {
  /** The labels of the options in the group of the given heading. */
  const labelsIn = (name: string) =>
    Array.from(screen.getByRole('group', { name }).querySelectorAll('label')).map(label => label.textContent);

  it('shows the checkboxes below the headings of their groups', () => {
    mountGroup({ options: GROUPED, groups: GROUPS, value: [GROUPED[2]], multiSelect: true });

    expect(labelsIn('Greek')).toEqual(['Alpha', 'Beta']);
    expect(labelsIn('Latin')).toEqual(['Lambda']);
    expect(document.querySelectorAll('.tl-option-groups__group')).toHaveLength(3);
    expect((screen.getByRole('checkbox', { name: 'Lambda' }) as HTMLInputElement).checked).toBe(true);
  });

  it('shows the radios in blocks after the one of no option, all of one name', () => {
    mountGroup({ options: GROUPED, groups: GROUPS, value: [] });

    expect(labelsIn('Greek')).toEqual(['Alpha', 'Beta']);
    const radios = screen.getAllByRole('radio') as HTMLInputElement[];
    expect(radios).toHaveLength(5);
    expect(new Set(radios.map(radio => radio.name)).size).toBe(1);
    expect(document.querySelector('.tl-option-groups__group')!.contains(radios[0])).toBe(true);
    expect(document.querySelector('.tl-option-groups__group')!.contains(radios[1])).toBe(false);
  });

  it('shows the chosen values group by group while read-only', () => {
    mountGroup({ options: [], groups: GROUPS, value: [GROUPED[0], GROUPED[2]], multiSelect: true, editable: false });

    expect(Array.from(document.querySelectorAll('.tl-select__values-heading')).map(e => e.textContent))
      .toEqual(['Greek: ', 'Latin: ']);
  });
});
