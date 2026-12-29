// The wire contract of TLFormField, checked against the MUI adapter.

import React from 'react';
import { describe, it, expect, vi, afterEach } from 'vitest';
import { act, screen, cleanup } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { register, replacePart, useFieldLabelProps, fieldInputId, TOOLTIP_ATTR } from 'tl-react-bridge';
import type { TLCellProps, FormFieldStateJson, ChildControlJson, FormLayout } from 'tl-react-bridge';
import FormControlLabel from '@mui/material/FormControlLabel';
import Radio from '@mui/material/Radio';
import MuiFormFieldAdapter from './MuiFormFieldAdapter';
import MuiButtonAdapter from './MuiButtonAdapter';
import MuiCheckboxAdapter from './MuiCheckboxAdapter';
import MuiChipAdapter from './MuiChipAdapter';
import MuiDatePickerAdapter from './MuiDatePickerAdapter';
import MuiDropdownSelectAdapter from './MuiDropdownSelectAdapter';
import MuiFieldValueAdapter from './MuiFieldValueAdapter';
import MuiSegmentedChoiceAdapter from './MuiSegmentedChoiceAdapter';
import MuiSelectAdapter from './MuiSelectAdapter';
import MuiTextInputAdapter from './MuiTextInputAdapter';
import { CONTROL_ID, matchDesktopPointer, mountAdapter, patchState, settle, styleRules } from './wire-test-support';

// The field draws its help button through the part Button, which the MUI module draws as well.
replacePart('Button', MuiButtonAdapter);
replacePart('FieldValue', MuiFieldValueAdapter);
replacePart('Chip', MuiChipAdapter);

/** The component name of the stand-in for the input control of the field. */
const TEST_INPUT = 'MuiFormFieldTestInput';

/** The control ID of the input control. */
const INPUT_CONTROL_ID = 'i1';

/** The ID of the focusable element of the input control. */
const INPUT_ID = INPUT_CONTROL_ID + '-input';

/** The ID of the label text of the field. */
const LABEL_ID = CONTROL_ID + '-label';

/** The label of the help button: the key, as the test stub translates each key to itself. */
const LABEL_HELP = 'js.formField.help';

/** An icon font image in its encoded form. */
const IMAGE_ERROR = 'css:fas fa-circle-exclamation';

/** A form being edited, with the labels above the inputs. */
const EDIT_FORM_TOP: FormLayout = { readOnly: false, resolvedLabelPosition: 'top', insideForm: true };

/** A form showing values only. */
const READ_ONLY_FORM: FormLayout = { readOnly: true, resolvedLabelPosition: 'side', insideForm: true };

/** The stand-in for the input control: a text input associated with the label of the field. */
function TestInput({ controlId }: TLCellProps) {
  const inputId = fieldInputId(controlId);
  const labelProps = useFieldLabelProps(controlId, inputId);
  return (
    <span id={controlId}>
      <input id={inputId} {...labelProps} />
    </span>
  );
}

register(TEST_INPUT, TestInput);

function input(): ChildControlJson {
  return { controlId: INPUT_CONTROL_ID, module: TEST_INPUT, state: {} } as ChildControlJson;
}

function mountField(state: Partial<FormFieldStateJson>, formLayout?: FormLayout) {
  return mountAdapter(MuiFormFieldAdapter, { label: 'Name', field: input(), ...state }, { formLayout });
}

function root(): HTMLElement {
  return document.getElementById(CONTROL_ID)!;
}

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
});

describe('TLFormField as MUI FormControl', () => {
  it('keeps the structure of the form grid around an MUI label and the input', () => {
    mountField({ labelPosition: 'top', fullLine: true, cssClass: 'my-field' });

    const field = root();
    expect(field.classList).toContain('MuiFormControl-root');
    expect(field.classList).toContain('tl-form-field');
    expect(field.classList).toContain('tl-form-field--top');
    expect(field.classList).toContain('tl-form-field--full');
    expect(field.classList).toContain('my-field');
    expect(getComputedStyle(field).display).toBe('grid');
    const labelPart = field.querySelector(':scope > .tl-form-field__label')!;
    expect(labelPart.querySelector('label.MuiFormLabel-root')!.textContent).toBe('Name');
    expect(field.querySelector(':scope > .tl-form-field__input > #' + INPUT_CONTROL_ID)).not.toBeNull();
  });

  it('shows nothing of an invisible field, keeping its input mounted', () => {
    mountField({ visible: false });
    expect(getComputedStyle(root()).display).toBe('none');
    expect(document.getElementById(INPUT_ID)).not.toBeNull();

    patchState({ visible: true });
    expect(getComputedStyle(root()).display).toBe('grid');
    patchState({ visible: false });
    expect(getComputedStyle(root()).display).toBe('none');
  });

  it('associates the label with the focusable element of the input', () => {
    mountField({});

    const label = document.getElementById(LABEL_ID)!;
    expect(label.getAttribute('for')).toBe(INPUT_ID);
    const box = screen.getByRole('textbox');
    expect(box.getAttribute('aria-labelledby')).toBe(LABEL_ID);
    expect(screen.getByLabelText('Name')).toBe(box);
  });

  it('marks a required field with the MUI asterisk', () => {
    mountField({ required: true });

    expect(root().querySelector('.MuiFormLabel-asterisk')).not.toBeNull();
  });

  it('shows the error with its icon as an MUI helper text describing the input', () => {
    mountField({ error: 'Pflichtfeld', errorIcon: IMAGE_ERROR, warnings: ['Kurz'] });

    const message = screen.getByRole('alert');
    expect(message.classList).toContain('MuiFormHelperText-root');
    expect(message.classList).toContain('Mui-error');
    expect(message.textContent).toBe('Pflichtfeld');
    expect(message.querySelector('i.fa-circle-exclamation')).not.toBeNull();
    expect(message.parentElement!.classList).toContain('tl-form-field__message');
    expect(screen.getByRole('textbox').getAttribute('aria-describedby')).toBe(message.id);
    // An error displaces the warnings.
    expect(screen.queryByText('Kurz')).toBeNull();
  });

  it('shows each warning while there is no error', () => {
    mountField({ warnings: ['Kurz', 'Alt'] });

    const describedBy = screen.getByRole('textbox').getAttribute('aria-describedby')!.split(' ');
    expect(describedBy.map(id => document.getElementById(id)!.textContent)).toEqual(['Kurz', 'Alt']);
  });

  it('toggles the help text with its button', async () => {
    mountField({ helpText: 'Der volle Name.' });
    // The name of the button is translated once the field shows it.
    await settle();

    const help = document.getElementById(CONTROL_ID + '-help')!;
    expect(help.parentElement!.hidden).toBe(true);
    const button = screen.getByRole('button', { name: LABEL_HELP });
    expect(button.classList).toContain('MuiIconButton-root');
    expect(button.classList).toContain('tl-form-field__help');
    expect(button.getAttribute('aria-controls')).toBe(help.id);
    expect(button.getAttribute('aria-expanded')).toBe('false');

    await userEvent.click(button);

    expect(help.parentElement!.hidden).toBe(false);
    expect(button.getAttribute('aria-expanded')).toBe('true');
    expect(screen.getByRole('textbox').getAttribute('aria-describedby')).toBe(help.id);
  });

  it('offers the explanation, not its name, as tooltip of the help button', () => {
    mountField({ helpText: 'Der volle Name.', tooltipText: 'Der volle Name.' });

    const button = screen.getByRole('button', { name: LABEL_HELP });
    expect(button.getAttribute(TOOLTIP_ATTR)).toBe('text:Der volle Name.');
  });

  it('shows the explanation of a hidden label through an info icon beside the input', async () => {
    mountField({ labelPosition: 'hidden', helpText: 'Der volle Name.', tooltipText: 'Der volle Name.' });

    const button = screen.getByRole('button', { name: LABEL_HELP });
    expect(button.parentElement!.classList).toContain('tl-form-field__info');
    expect(button.parentElement!.parentElement!.classList).toContain('tl-form-field__input--explained');
    expect(button.getAttribute(TOOLTIP_ATTR)).toBe('text:Der volle Name.');
    const help = document.getElementById(CONTROL_ID + '-help')!;
    expect(button.getAttribute('aria-controls')).toBe(help.id);

    await userEvent.click(button);

    expect(help.parentElement!.hidden).toBe(false);
  });

  it('shows the info icon of a hidden label in a read-only form as image', () => {
    mountField({ labelPosition: 'hidden', helpText: 'Der volle Name.', tooltipText: 'Der volle Name.' },
      READ_ONLY_FORM);

    const icon = screen.getByRole('img', { name: LABEL_HELP });
    expect(icon.getAttribute(TOOLTIP_ATTR)).toBe('text:Der volle Name.');
    expect(screen.queryByRole('button', { name: LABEL_HELP })).toBeNull();
  });

  it('shows no info icon for a hidden label without explanation', () => {
    mountField({ labelPosition: 'hidden' });

    expect(root().querySelector('.tl-form-field__info')).toBeNull();
  });

  it('offers the description as tooltip of the label, a rich tooltip first', () => {
    mountField({ tooltipText: 'Wie man heißt.' });
    expect(document.getElementById(LABEL_ID)!.getAttribute(TOOLTIP_ATTR)).toBe('text:Wie man heißt.');

    patchState({ hasTooltip: true });
    expect(document.getElementById(LABEL_ID)!.getAttribute(TOOLTIP_ATTR)).toBe('key:tooltip');
  });

  it('marks a changed value', () => {
    mountField({ dirty: true });

    expect(root().getAttribute('data-tl-state')).toBe('dirty');
    expect(root().querySelector('.tl-form-field__dirty')).not.toBeNull();
  });

  it('keeps a hidden label off the screen, still naming the input', () => {
    mountField({ labelPosition: 'hidden' });

    expect(root().classList).toContain('tl-form-field--hidden');
    expect(root().querySelector('.tl-form-field__label')).toBeNull();
    expect(document.getElementById(LABEL_ID)!.classList).toContain('tl-visually-hidden');
    expect(screen.getByLabelText('Name')).toBe(screen.getByRole('textbox'));
  });

  it('keeps the input mounted while the field is not visible', () => {
    mountField({ visible: false });

    expect(root().hidden).toBe(true);
    expect(document.getElementById(INPUT_ID)).not.toBeNull();
  });

  it('shows no required mark, messages or help in a read-only form', () => {
    mountField({ required: true, error: 'Pflichtfeld', warnings: ['Kurz'], helpText: 'Hilfe' }, READ_ONLY_FORM);

    expect(root().querySelector('.MuiFormLabel-asterisk')).toBeNull();
    expect(screen.queryByRole('alert')).toBeNull();
    expect(screen.queryByText('Kurz')).toBeNull();
    expect(screen.queryByRole('button')).toBeNull();
    expect(screen.getByRole('textbox').hasAttribute('aria-describedby')).toBe(false);
  });

  it('shows required mark, messages and help in a form being edited', () => {
    mountField({ required: true, error: 'Pflichtfeld', helpText: 'Hilfe' }, EDIT_FORM_TOP);

    expect(root().querySelector('.MuiFormLabel-asterisk')).not.toBeNull();
    expect(screen.getByRole('alert').textContent).toBe('Pflichtfeld');
    expect(screen.getByRole('button', { name: LABEL_HELP })).not.toBeNull();
  });

  it('puts its label where the form layout puts the labels of its fields', () => {
    mountField({}, EDIT_FORM_TOP);
    expect(root().classList).toContain('tl-form-field--top');
    cleanup();

    mountField({});
    expect(root().classList).toContain('tl-form-field--side');
  });

  it('puts its label where its own label position says, whatever the form layout says', () => {
    mountField({ labelPosition: 'after' }, EDIT_FORM_TOP);

    expect(root().classList).toContain('tl-form-field--after');
    expect(root().classList).not.toContain('tl-form-field--top');
  });

  it('names no input without a label', () => {
    mountField({ label: '' });

    expect(screen.getByRole('textbox').hasAttribute('aria-labelledby')).toBe(false);
  });

  it('offers to reset an entered value with the part Button and sends resetValue (#30131)', async () => {
    const sent = mountField({ resetLabel: 'Zurücksetzen' }, EDIT_FORM_TOP);

    const button = screen.getByRole('button', { name: 'Zurücksetzen' });
    expect(button.classList).toContain('tl-form-field__reset');
    expect(button.closest('.tl-form-field__input')!.classList).toContain('tl-form-field__input--resettable');

    await userEvent.click(button);
    await settle();

    expect(sent.mock.calls).toEqual([['resetValue', {}]]);
  });

  it('hands the focus of the vanishing reset button to the input', async () => {
    mountField({ resetLabel: 'Zurücksetzen' }, EDIT_FORM_TOP);
    await userEvent.click(screen.getByRole('button', { name: 'Zurücksetzen' }));
    patchState({ resetLabel: null });
    await settle();

    expect(screen.queryByRole('button', { name: 'Zurücksetzen' })).toBeNull();
    expect(document.activeElement).toBe(screen.getByRole('textbox'));
  });

  it('offers no reset without an entered value or in a read-only form', () => {
    mountField({}, EDIT_FORM_TOP);
    expect(screen.queryByRole('button', { name: 'Zurücksetzen' })).toBeNull();
    cleanup();

    mountField({ resetLabel: 'Zurücksetzen' }, READ_ONLY_FORM);
    expect(screen.queryByRole('button', { name: 'Zurücksetzen' })).toBeNull();
  });
});

describe('A compact TLFormField as MUI FormControl', () => {
  const ERROR = 'Keine Zahl';

  function marker(): HTMLButtonElement | null {
    return root().querySelector<HTMLButtonElement>(':scope > .tl-form-field__marker');
  }

  /** Mounts the field with an element of the tab order behind it, which is returned. */
  function mountBeforeInput(state: Partial<FormFieldStateJson>): HTMLInputElement {
    // jsdom lays nothing out: every element is visible.
    vi.spyOn(Element.prototype, 'getClientRects').mockReturnValue([new DOMRect()] as unknown as DOMRectList);
    mountField(state, EDIT_FORM_TOP);
    const after = document.createElement('input');
    after.setAttribute('aria-label', 'after');
    root().after(after);
    return after;
  }

  afterEach(() => vi.restoreAllMocks());

  it('shows the error as a marker describing the input, without a row in the field', async () => {
    mountField({ compact: true, error: ERROR, errorIcon: IMAGE_ERROR, warnings: ['Ungewöhnlich'] }, EDIT_FORM_TOP);
    await settle();

    expect(root().classList).toContain('tl-form-field--compact');
    expect(root().classList).toContain('tl-form-field--hidden');
    expect(root().querySelector('.tl-form-field__message')).toBeNull();
    const button = marker()!;
    expect(button.classList).toContain('MuiIconButton-root');
    expect(button.getAttribute('aria-label')).toBe('js.formField.showError');
    expect(button.getAttribute(TOOLTIP_ATTR)).toBe('text:' + ERROR);
    expect(button.tabIndex).toBe(0);
    expect(getComputedStyle(button).position).toBe('absolute');
    const message = screen.getByRole('alert');
    expect(message.classList).toContain('tl-visually-hidden');
    expect(message.textContent).toBe(ERROR);
    expect(document.getElementById(INPUT_ID)!.getAttribute('aria-describedby')).toBe(message.id);
  });

  it('shows the warnings as a marker while there is no error', () => {
    mountField({ compact: true, warnings: ['Eins', 'Zwei'] }, EDIT_FORM_TOP);

    expect(marker()!.getAttribute('data-tl-state')).toBe('warning');
    expect(marker()!.getAttribute(TOOLTIP_ATTR)).toBe('text:Eins\nZwei');
    expect(document.getElementById(INPUT_ID)!.getAttribute('aria-describedby')!.split(' ')).toHaveLength(2);
  });

  it('opens the messages with a press of the marker and closes them with Escape', async () => {
    mountField({ compact: true, error: ERROR, errorIcon: IMAGE_ERROR }, EDIT_FORM_TOP);

    await userEvent.click(marker()!);
    const messages = document.querySelector('.tl-form-field__messages')!;
    expect(messages.textContent).toBe(ERROR);
    expect(marker()!.getAttribute('aria-controls')).toBe(messages.id);
    await userEvent.keyboard('{Escape}');
    expect(document.querySelector('.tl-form-field__messages')).toBeNull();
  });

  it('shows neither label, marks nor help, and no marker without a message or in a read-only form', () => {
    mountField({ compact: true, required: true, dirty: true, helpText: 'Hilfe' }, EDIT_FORM_TOP);
    expect(root().querySelector('.tl-form-field__label')).toBeNull();
    expect(root().querySelector('.tl-form-field__help')).toBeNull();
    expect(root().querySelector('.tl-form-field__help-text')).toBeNull();
    expect(screen.getByRole('textbox', { name: 'Name' })).not.toBeNull();
    expect(marker()).toBeNull();
    cleanup();

    mountField({ compact: true, error: ERROR }, READ_ONLY_FORM);
    expect(marker()).toBeNull();
    expect(screen.queryByRole('alert')).toBeNull();
  });

  it('hands the focus on to what follows the field when the marker vanishes after Tab', async () => {
    const after = mountBeforeInput({ compact: true, error: ERROR, errorIcon: IMAGE_ERROR });
    await userEvent.click(document.getElementById(INPUT_ID)!);
    await userEvent.tab();
    expect(document.activeElement).toBe(marker());
    patchState({ error: null });
    await settle();

    expect(marker()).toBeNull();
    expect(document.activeElement).toBe(after);
  });

  it('hands the focus to the input when it came to the marker from behind', async () => {
    const after = mountBeforeInput({ compact: true, error: ERROR, errorIcon: IMAGE_ERROR });
    act(() => after.focus());
    await userEvent.tab({ shift: true });
    expect(document.activeElement).toBe(marker());
    patchState({ error: null });
    await settle();

    expect(document.activeElement).toBe(document.getElementById(INPUT_ID));
  });

  it('keeps the message row of a field that is not compact, without a marker', () => {
    mountField({ error: ERROR, errorIcon: IMAGE_ERROR }, EDIT_FORM_TOP);

    expect(root().classList).not.toContain('tl-form-field--compact');
    expect(marker()).toBeNull();
    expect(screen.getByRole('alert').closest('.tl-form-field__message')).not.toBeNull();
  });
});

describe('The input of a compact TLFormField', () => {
  /** The height of a field in a table cell, as the design system states it (table.css). */
  const CELL_HEIGHT = 'calc(var(--tl-size-row) - 2 * var(--tl-space-cell-inset))';

  const NO_PADDING = { 'padding-top': expect.stringMatching(/^0(px)?$/), 'padding-bottom': expect.stringMatching(/^0(px)?$/) };

  const OPTION = { value: 'a', label: 'Alpha' };

  /** The components drawing a part, as controls of their own. */
  register('CellText', () => <MuiTextInputAdapter value="10,00" action={<MuiButtonAdapter label="x" appearance="ghost" small display="icon-only" image="css:fa-solid fa-x" />} />);
  register('CellTextArea', () => <MuiTextInputAdapter value="a" multiline />);
  register('CellCheckbox', () => <MuiCheckboxAdapter checked />);
  register('CellLabelledCheckbox', () => <MuiCheckboxAdapter checked label="Aktiv" />);
  register('CellRadio', () => <FormControlLabel label="Eins" control={<Radio />} />);
  register('CellSwitch', () => <MuiCheckboxAdapter checked display="switch" />);
  register('CellDate', MuiDatePickerAdapter);
  register('CellDropdown', MuiDropdownSelectAdapter);
  register('CellSelect', MuiSelectAdapter);
  register('CellSegments', MuiSegmentedChoiceAdapter);

  /**
   * What the compact field sets on the given element in its input. The rules are read themselves:
   * jsdom lets the later rule win, not the more specific one.
   */
  function compactStyle(selector: string): Record<string, string> {
    const element = root().querySelector(selector)!;
    const result: Record<string, string> = {};
    for (const rule of styleRules()) {
      if (rule.selectorText.includes('.tl-form-field--compact') && element.matches(rule.selectorText)) {
        for (const property of ['height', 'max-height', 'padding-top', 'padding-bottom']) {
          const value = rule.style.getPropertyValue(property)
            || (property.startsWith('padding') ? rule.style.getPropertyValue('padding') : '');
          if (value !== '') {
            result[property] = value;
          }
        }
      }
    }
    return result;
  }

  function mountInput(module: string, state: Record<string, unknown>, compact: boolean) {
    matchDesktopPointer();
    mountField({ compact, field: { controlId: INPUT_CONTROL_ID, module, state } as ChildControlJson }, EDIT_FORM_TOP);
  }

  const INPUTS: [string, Record<string, unknown>, string][] = [
    ['CellText', {}, '.MuiInputBase-root'],
    ['CellDate', { value: '2026-06-01', inputType: 'date' }, '.MuiPickersInputBase-root'],
    ['CellDropdown', { value: [OPTION], options: [OPTION], optionsLoaded: true, editable: true }, '.MuiInputBase-root'],
    ['CellSelect', { value: 'a', options: [OPTION] }, '.MuiInputBase-root'],
    ['CellSegments', { value: [OPTION], options: [OPTION], optionsLoaded: true }, '.MuiToggleButton-root'],
    ['CellCheckbox', {}, '.MuiCheckbox-root'],
    ['CellSwitch', {}, '.MuiSwitch-root'],
  ];

  it.each(INPUTS)('%s has the height of a field in a table cell', (module, state, box) => {
    mountInput(module, state, true);
    expect(compactStyle(box).height).toBe(CELL_HEIGHT);
    expect(compactStyle(box)).toMatchObject(NO_PADDING);
    const inner = '.MuiInputBase-input, .MuiPickersInputBase-sectionsContainer';
    if (root().querySelector(inner) !== null) {
      expect(compactStyle(inner)).toMatchObject(NO_PADDING);
    }
    cleanup();

    mountInput(module, state, false);
    expect(compactStyle(box)).toEqual({});
  });

  it('keeps the buttons in a box off its border', () => {
    mountInput('CellText', {}, true);
    expect(compactStyle('.MuiIconButton-root')['max-height']).toContain('var(--tl-border-width-sm)');
  });

  /**
   * What the field sets on the given element in a table cell for the given property, by the most
   * specific rule: those of the cell at rest name more conditions than those of the cell.
   */
  function cellStyle(selector: string, property: string): string {
    const element = root().querySelector(selector)!;
    const values = styleRules()
      .filter(rule => rule.selectorText.includes('.tl-table__cell') && element.matches(rule.selectorText))
      .filter(rule => rule.style.getPropertyValue(property) !== '')
      .sort((a, b) => Number(a.selectorText.includes(':hover')) - Number(b.selectorText.includes(':hover')))
      .map(rule => rule.style.getPropertyValue(property));
    return values[values.length - 1] ?? '';
  }

  const CLEARABLE_CHOICE = { value: [OPTION], options: [OPTION], optionsLoaded: true, editable: true };

  /** The rules of the cell in the media block with the given condition that take the width from a tool. */
  function hidingRules(condition: string): string[] {
    return styleRules()
      .filter(rule => rule.parentRule instanceof CSSMediaRule && rule.parentRule.conditionText === condition)
      .filter(rule => rule.selectorText.includes('.tl-table__cell') && rule.style.getPropertyValue('width').startsWith('0'))
      .map(rule => rule.selectorText);
  }

  it('brings the tools by pointing at the cell only where the device can hover', () => {
    mountInput('CellDropdown', CLEARABLE_CHOICE, true);

    const hovering = hidingRules('(hover: hover)');
    expect(hovering.some(selector => selector.includes('.MuiIconButton-root'))).toBe(true);
    expect(hovering.every(selector => selector.includes(':hover'))).toBe(true);

    const touching = hidingRules('(hover: none)');
    expect(touching.some(selector => selector.includes('.MuiIconButton-root'))).toBe(true);
    expect(touching.some(selector => selector.includes(':hover'))).toBe(false);
    // The press that gives the focus does not bring them either.
    expect(touching.every(selector => selector.includes(':active'))).toBe(true);
  });

  it.each([
    ['CellDate', { value: '2026-06-01', inputType: 'date' }, '.clearButton'],
    ['CellDropdown', CLEARABLE_CHOICE, '.MuiAutocomplete-clearIndicator'],
  ])('%s has no clear button while the field offers to reset the value', (module, state, clear) => {
    for (const compact of [false, true]) {
      mountInput(module, state, compact);
      expect(root().querySelector(clear)).not.toBeNull();
      patchState({ resetLabel: 'Zurücksetzen' });
      expect(root().querySelector(clear)).toBeNull();
      expect(root().querySelector('.tl-form-field__reset')).not.toBeNull();
      cleanup();
    }
  });

  const TOOLS: [string, Record<string, unknown>, string, string][] = [
    ['CellText', {}, '.MuiIconButton-root', 'var(--tl-size-icon-md)'],
    ['CellDate', { value: '2026-06-01', inputType: 'date' }, '.MuiIconButton-edgeEnd', 'var(--tl-size-icon-sm)'],
    ['CellDropdown', CLEARABLE_CHOICE, '.MuiAutocomplete-popupIndicator', 'var(--tl-size-icon-md)'],
    ['CellDropdown', CLEARABLE_CHOICE, '.MuiAutocomplete-clearIndicator', 'var(--tl-size-icon-md)'],
  ];

  it.each(TOOLS)('%s gives its value the width of the cell at rest, and its tools their room with the focus', (module, state, tool, toolWidth) => {
    mountInput(module, state, true);
    expect(cellStyle(tool, 'width')).toBe('');

    root().parentElement!.classList.add('tl-table__cell');
    expect(cellStyle(tool, 'width')).toMatch(/^0(px)?$/);
    // Tab still reaches it.
    expect(cellStyle(tool, 'display')).toBe('');

    act(() => root().querySelector<HTMLElement>('input, [role="spinbutton"], button')!.focus());
    expect(cellStyle(tool, 'width')).toBe(toolWidth);
  });

  it.each([
    ['CellCheckbox', '.MuiCheckbox-root', '1.5rem / 8'],
    ['CellLabelledCheckbox', '.MuiCheckbox-root', '1.5rem / 8'],
    ['CellRadio', '.MuiRadio-root', '1.5rem / 12'],
  ])('%s starts where the values of its column do', (module, box, frameInset) => {
    mountInput(module, {}, true);
    expect(cellStyle(box, 'margin-inline-start')).toBe('');
    root().parentElement!.classList.add('tl-table__cell');
    expect(cellStyle(box, 'margin-inline-start')).toContain(frameInset);
    if (root().querySelector('.MuiFormControlLabel-root') !== null) {
      expect(cellStyle('.MuiFormControlLabel-root', 'margin-inline-start')).toMatch(/^0(px)?$/);
    }
  });

  it('leaves a switch in a table cell at the edge it has when read', () => {
    mountInput('CellSwitch', {}, true);
    root().parentElement!.classList.add('tl-table__cell');
    for (const property of ['margin-inline-start', 'margin-left', 'padding-inline', 'padding-left', 'width']) {
      expect(cellStyle('.MuiSwitch-root', property)).toBe('');
    }
  });

  it('leaves out the clear button of a date in a table cell, beside which no room is left for the date', () => {
    mountInput('CellDate', { value: '2026-06-01', inputType: 'date' }, true);
    expect(cellStyle('.clearButton', 'display')).toBe('');
    root().parentElement!.classList.add('tl-table__cell');
    expect(cellStyle('.clearButton', 'display')).toBe('none');
  });

  it('keeps the lines of a text area', () => {
    mountInput('CellTextArea', {}, true);
    expect(compactStyle('.MuiInputBase-root')).toEqual({});
  });
});
