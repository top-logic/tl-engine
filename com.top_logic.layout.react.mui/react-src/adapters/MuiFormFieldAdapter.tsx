import {
  React, useTLState, useTLCommand, TLChild, ThemeIcon, FieldLabelContext, FieldResetContext, fieldLabel, focusFieldInput, rootClassName,
  useFormLayout, usePart, TOOLTIP_ATTR, FieldExplanation, explanationTooltip, useFocusAfterRemove,
  firstFocusable, CompactFieldMessages, useDiscardInput,
} from 'tl-react-bridge';
import type { TLCellProps, FormFieldStateJson } from 'tl-react-bridge';
import FormControl from '@mui/material/FormControl';
import FormLabel from '@mui/material/FormLabel';
import FormHelperText from '@mui/material/FormHelperText';
import type { SxProps, Theme } from '@mui/material/styles';

const { useCallback, useMemo, useRef, useState } = React;

/** The icon of the button resetting the field to its inherited value (the one TLFormField uses). */
const RESET_ICON = 'css:fa-solid fa-rotate-left';

/** The command removing the value entered in the field, see `FormFieldStateJson.resetLabel`. */
const CMD_RESET = 'resetValue';

/** Size class of the design system for the icons of the field. */
const ICON_CLASS = 'tl-icon-sm';

/**
 * The root of the field keeps the grid of the design system's `tl-form-field`: FormControl brings
 * `inline-flex`, which would take precedence over the class, since the MUI styles come later. It would
 * also take precedence over the `hidden` attribute of an invisible field.
 */
const ROOT_SX = { display: 'grid', '&[hidden]': { display: 'none' } } as const;

/**
 * The height of an input in a table cell, the one the design system gives a field there (table.css):
 * lower than the row by the inset of a field in a cell on both sides, so that neither the input nor
 * its marker is cut off.
 */
const CELL_INPUT_HEIGHT = 'calc(var(--tl-size-row) - 2 * var(--tl-space-cell-inset))';

/** The input part of a compact field, ahead of the styles MUI nests into its composed inputs. */
const COMPACT_INPUT = '&.tl-form-field--compact > .tl-form-field__input';

/** The box of an input in a single line: text, number, selection, date. A text area keeps its lines. */
const COMPACT_BOX = `${COMPACT_INPUT} :is(.MuiInputBase-root, .MuiPickersInputBase-root):not(.MuiInputBase-multiline)`;

/** Leaves the height of an input to the box around it. */
const NO_BLOCK_PADDING = { paddingTop: 0, paddingBottom: 0 } as const;

/**
 * The inputs of a compact field in the {@link CELL_INPUT_HEIGHT}: MUI makes them as high as their
 * padding asks for, also with the size `small`.
 */
const COMPACT_INPUT_SX = {
  [COMPACT_BOX]: { height: CELL_INPUT_HEIGHT, minHeight: 0, ...NO_BLOCK_PADDING },
  [`${COMPACT_BOX} :is(.MuiInputBase-input, .MuiPickersInputBase-sectionsContainer)`]: { ...NO_BLOCK_PADDING },
  // The buttons in the box (clear, open) would cover its border.
  [`${COMPACT_BOX} .MuiIconButton-root`]: {
    maxHeight: `calc(${CELL_INPUT_HEIGHT} - 2 * var(--tl-border-width-sm))`, ...NO_BLOCK_PADDING,
  },
  [`${COMPACT_INPUT} :is(.MuiCheckbox-root, .MuiRadio-root)`]: {
    width: CELL_INPUT_HEIGHT, height: CELL_INPUT_HEIGHT, padding: 0,
  },
  [`${COMPACT_INPUT} .MuiToggleButton-root`]: { height: CELL_INPUT_HEIGHT, ...NO_BLOCK_PADDING },
  // The track takes its height from the padding of the switch, the thumb its place from its own.
  [`${COMPACT_INPUT} .MuiSwitch-root`]: { height: CELL_INPUT_HEIGHT, ...NO_BLOCK_PADDING, alignItems: 'center' },
  [`${COMPACT_INPUT} .MuiSwitch-track`]: { height: '50%' },
  [`${COMPACT_INPUT} .MuiSwitch-switchBase`]: { height: '100%', ...NO_BLOCK_PADDING },
} as const;

/** A compact field in a table cell. */
const CELL_FIELD = '.tl-table__cell &.tl-form-field--compact';

/** The states of a cell in use on every device: the focus is in it, or a list or calendar opened from it is shown. */
const CELL_IN_USE = ':focus-within, :has('
  + '.MuiInputBase-root [aria-expanded="true"], .MuiPickersInputBase-root [aria-expanded="true"])';

/**
 * A compact field in a table cell at rest: neither the pointer nor the focus is in the cell, and no
 * list or calendar opened from it is shown. It is the state in which the design system hides the
 * tools of its own inputs (table.css).
 */
const CELL_FIELD_AT_REST = `.tl-table__cell:not(:hover, ${CELL_IN_USE}) &.tl-form-field--compact`;

/**
 * The state of rest on a device that cannot hover, where a tap reports the pointer as hovering before it
 * hits: the focus alone brings the tools, and only after the press on the input that gives it the focus.
 * A tool appearing before would stand under the finger and take the tap from the value.
 */
const TOUCH_CELL_FIELD_AT_REST = `.tl-table__cell:is(:not(${CELL_IN_USE}), `
  + ':active:not(:has(button:active))) &.tl-form-field--compact';

/** The single line box in the field, a descendant of the field's root. */
const LINE_BOX = ':is(.MuiInputBase-root, .MuiPickersInputBase-root):not(.MuiInputBase-multiline)';

/** The place of the buttons at the end of a box. */
const BOX_END = ':is(.MuiInputAdornment-positionEnd, .MuiAutocomplete-endAdornment)';

/** The distance of a value from the border of its box, so that it stands as the values read beside it do. */
const CELL_VALUE_INSET = 'calc(var(--tl-space-control-x) - var(--tl-space-cell-inset))';

/** How far the box reaches into the padding of the cell, the one the design system leaves beside a field. */
const CELL_BOX_OVERHANG = 'calc(var(--tl-space-cell-inset) - var(--tl-space-control-x))';

/** The width of a button in the box: its icon and a little room around it. */
const CELL_TOOL_WIDTH = 'var(--tl-size-icon-md)';

/** How far the marker of a message reaches over the end of the box: half its width. */
const CELL_MARKER_OVERLAP = 'calc(var(--tl-size-icon-sm) / 2)';

/** The size of the icon MUI draws a box or a radio button with. */
const CHOICE_ICON_SIZE = '1.5rem';

/**
 * The margin of a box or a radio button in a table cell that places its frame where a value starts:
 * the touch area, as wide as the input is high ({@link CELL_INPUT_HEIGHT}), surrounds the icon
 * evenly, and the frame stands inside the icon by the given part of its size.
 */
function choiceMargin(frameInset: number): string {
  return `calc((${CHOICE_ICON_SIZE} - ${CELL_INPUT_HEIGHT}) / 2 - ${CHOICE_ICON_SIZE} / ${frameInset})`;
}

/** Takes the width from a tool, which Tab still reaches. */
const NO_WIDTH = { width: 0, minWidth: 0, margin: 0, paddingInline: 0, borderWidth: 0, overflow: 'hidden' } as const;

/** The input of a table cell in the given state of rest: its tools leave their room to the value. */
function cellAtRestSx(atRest: string) {
  return {
    // Named like the rules giving the tools their room, which it takes precedence over.
    [`${atRest} ${LINE_BOX}:is(.MuiInputBase-root, .MuiPickersInputBase-root)`]: { paddingInlineEnd: CELL_VALUE_INSET },
    [`${atRest} :is(${BOX_END} .MuiIconButton-root, .MuiSelect-icon)`]: NO_WIDTH,
    // The empty input behind several chosen values is where the next one is typed.
    [`${atRest} .tl-select__values ~ .MuiInputBase-input`]: { width: 0, minWidth: 0, flexGrow: 0 },
  };
}

/**
 * The inputs of a compact field in a table cell: the value has the width of the cell. A button that
 * is only a tool of the input - clear, open the list, the calendar or the editor - takes room from
 * it only while the cell is not at rest; the value keeps its start.
 *
 * <p>The box stands in the cell as a field of the design system does, and its text has the size of
 * the text in the table. A date leaves room for a single button, no wider than its icon: the clear
 * button of the picker is left out, since the Delete key empties the sections of the field (all of
 * them after Ctrl+A).</p>
 */
const CELL_INPUT_SX = {
  [`${CELL_FIELD}:has(${LINE_BOX})`]: { marginInlineStart: CELL_BOX_OVERHANG, width: 'auto', flex: '1 1 auto', minWidth: 0 },
  // The marker of a message needs the room beside the box.
  [`${CELL_FIELD}:has(${LINE_BOX}):not(:has(> .tl-form-field__marker))`]: { marginInlineEnd: CELL_BOX_OVERHANG },
  [`${CELL_FIELD} ${LINE_BOX}`]: {
    fontSize: 'var(--tl-font-size-body)', paddingInline: CELL_VALUE_INSET,
  },
  // The buttons stand at the border of the box, off the frame of a focused one.
  [`${CELL_FIELD} ${LINE_BOX}:has(.MuiInputAdornment-positionEnd .MuiIconButton-root)`]: {
    paddingInlineEnd: 'var(--tl-border-width-md)',
  },
  [`${CELL_FIELD} ${LINE_BOX} :is(.MuiInputBase-input, .MuiPickersInputBase-sectionsContainer)`]: {
    paddingInline: 0, textAlign: 'inherit',
  },
  [`${CELL_FIELD} ${BOX_END}`]: { marginInline: 0, right: 0 },
  // A unit behind a number is part of the value and keeps its distance.
  [`${CELL_FIELD} .MuiInputBase-root .MuiInputAdornment-positionEnd`]: { marginInlineStart: 'var(--tl-space-2xs)' },
  [`${CELL_FIELD} ${BOX_END} .MuiIconButton-root`]: { width: CELL_TOOL_WIDTH, margin: 0, paddingInline: 0 },
  [`${CELL_FIELD} ${BOX_END} .MuiSvgIcon-root`]: { fontSize: 'var(--tl-size-icon-sm)' },
  [`${CELL_FIELD} :is(.MuiAutocomplete-inputRoot:has(.MuiAutocomplete-popupIndicator), .MuiInputBase-root:has(.MuiSelect-icon))`]: {
    paddingInlineEnd: CELL_TOOL_WIDTH,
  },
  [`${CELL_FIELD} .MuiSelect-icon`]: { right: 0 },
  [`${CELL_FIELD} .MuiAutocomplete-inputRoot:has(.MuiAutocomplete-clearIndicator)`]: {
    paddingInlineEnd: `calc(2 * ${CELL_TOOL_WIDTH})`,
  },
  [`${CELL_FIELD} .MuiPickersInputBase-root .MuiIconButton-root`]: { width: 'var(--tl-size-icon-sm)' },
  [`${CELL_FIELD} .MuiPickersInputBase-root .clearButton`]: { display: 'none' },
  // The half of the marker reaching over the box covers no button opening or emptying a choice.
  [`${CELL_FIELD}:has(> .tl-form-field__marker) .MuiAutocomplete-endAdornment`]: { right: CELL_MARKER_OVERLAP },
  [`${CELL_FIELD}:has(> .tl-form-field__marker) .MuiAutocomplete-inputRoot:has(.MuiAutocomplete-popupIndicator)`]: {
    paddingInlineEnd: `calc(${CELL_TOOL_WIDTH} + ${CELL_MARKER_OVERLAP})`,
  },
  [`${CELL_FIELD}:has(> .tl-form-field__marker) .MuiAutocomplete-inputRoot:has(.MuiAutocomplete-clearIndicator)`]: {
    paddingInlineEnd: `calc(2 * ${CELL_TOOL_WIDTH} + ${CELL_MARKER_OVERLAP})`,
  },

  // The box and the radio button stand where the read-only one does, with and without a label. A
  // switch keeps the width and the edge it has when read.
  [`${CELL_FIELD} .MuiCheckbox-root`]: { marginInlineStart: choiceMargin(8) },
  [`${CELL_FIELD} .MuiRadio-root`]: { marginInlineStart: choiceMargin(12) },
  [`${CELL_FIELD} .MuiFormControlLabel-root`]: { marginInlineStart: 0 },

  '@media (hover: hover)': {
    ...cellAtRestSx(CELL_FIELD_AT_REST),
    [`${CELL_FIELD_AT_REST} .tl-compact-field__opener`]: NO_WIDTH,
  },
  // The opener of a compact field stays: that field takes no focus of its own which would bring it.
  '@media (hover: none)': cellAtRestSx(TOUCH_CELL_FIELD_AT_REST),
} as const;

/**
 * The root of a compact field, the frame of the marker standing for its messages. The marker is
 * drawn by the part `Button` and sits on the top end corner, half of it beyond the end of the field,
 * where it covers nothing of the input; a table cell keeps that room free.
 */
const COMPACT_ROOT_SX: SxProps<Theme> = {
  ...ROOT_SX,
  ...COMPACT_INPUT_SX,
  ...CELL_INPUT_SX,
  position: 'relative',
  '& > .tl-form-field__marker': {
    position: 'absolute',
    insetBlockStart: 0,
    insetInlineEnd: 0,
    translate: '50% 0',
    width: 'var(--tl-size-icon-sm)',
    height: 'var(--tl-size-icon-sm)',
    minWidth: 0,
    minHeight: 0,
    p: 0,
    borderRadius: '50%',
    bgcolor: 'var(--tl-surface-field)',
  },
  '& > .tl-form-field__marker:hover': { bgcolor: 'var(--tl-surface-interactive-hover)' },
  '& > .tl-form-field__marker .tl-icon-md': { fontSize: 'var(--tl-size-icon-sm)' },
  '& > .tl-form-field__marker[data-tl-state="error"]': { color: 'error.main' },
  '& > .tl-form-field__marker[data-tl-state="warning"]': { color: 'warning.main' },
};

/** A message (error, warning, help text) as a row: its icon in front of its text. */
const MESSAGE_SX = { display: 'flex', alignItems: 'flex-start', gap: 0.5, m: 0 } as const;

/** A warning: a message in the warning color. */
const WARNING_SX = { ...MESSAGE_SX, color: 'warning.main' } as const;

/**
 * Renders the state of a TopLogic form field (module name `TLFormField`) with the MUI
 * `FormControl`, `FormLabel` and `FormHelperText`, the input control rendered through
 * {@link TLChild} inside.
 *
 * <p>The field keeps the element structure and the classes of the design system's form field,
 * which place label, input and messages in its grid and the field in the grid of the form layout:
 * the root `tl-form-field` with the modifier of the label position (`--side`, `--top`, `--after`,
 * `--hidden`) and `--full`, and the parts `__label`, `__input`, `__message` and `__help-text`. The
 * MUI components are rendered inside these parts; the root is the `FormControl` itself, kept a
 * grid.</p>
 *
 * <p>Mapping from the control state:</p>
 * <ul>
 * <li>label → `FormLabel` referring to the focusable element of the input (`htmlFor`), whose
 *     click focuses an input HTML does not activate from a label ({@link focusFieldInput});
 *     tooltipText or hasTooltip → the tooltip of the label;</li>
 * <li>required → `required` of the `FormLabel` (its asterisk);</li>
 * <li>error → a `FormHelperText` with `error`, announced as an alert, with errorIcon in front;
 *     the `FormLabel` takes the error color as well;</li>
 * <li>warnings (while there is no error) → one `FormHelperText` per warning, announced politely,
 *     with warningIcon in front;</li>
 * <li>helpText → the help icon beside the label (FieldExplanation), as TLFormField draws it,
 *     toggling a `FormHelperText` below the input; its tooltip is the explanation of the field
 *     (hasTooltip, tooltipText, else the help text);</li>
 * <li>dirty → the dot of the design system beside the label;</li>
 * <li>labelPosition → the modifier class; `hidden` keeps the label off the screen, still naming
 *     the input, and shows the explanation of the field through the info icon beside the input
 *     (FieldExplanation), as TLFormField draws it; fullLine → `tl-form-field--full`;</li>
 * <li>visible `false` → the `hidden` attribute: the input control stays mounted and keeps
 *     receiving its updates;</li>
 * <li>resetLabel → the part `Button` at the end of the input, as TLFormField draws it, sending
 *     `resetValue`: it removes the value entered in a field that inherits one;</li>
 * <li>field → the input control, given the label association through
 *     {@link FieldLabelContext} exactly as TLFormField gives it: the label names the input, the
 *     error, each warning and the shown help text describe it;</li>
 * <li>compact → `tl-form-field--compact`: the field takes no room beside or below its input, as in
 *     a table cell. Its label is hidden, it shows neither marks nor help, and a marker stands for
 *     the error or the warnings ({@link CompactFieldMessages}), as TLFormField draws it. Its input
 *     has the height of a field in a table cell, whatever its kind;</li>
 * <li>discardInput → Escape in the field discards the rejected input, as in TLFormField
 *     ({@link useDiscardInput});</li>
 * <li>the configured CSS class → className of the root.</li>
 * </ul>
 *
 * <p>Whether the enclosing form is read-only and the label position of a field that states none
 * come from the form layout ({@link useFormLayout}), as in TLFormField: a read-only form shows no
 * required mark, messages or help.</p>
 */
const MuiFormFieldAdapter: React.FC<TLCellProps> = ({ controlId }) => {
  const state = useTLState<Partial<FormFieldStateJson>>();
  const formLayout = useFormLayout();
  const Button = usePart('Button');
  const sendCommand = useTLCommand();

  const field = state.field;
  const fieldControlId = field?.controlId;
  const readOnly = formLayout.readOnly;
  const labelPos = state.labelPosition ?? formLayout.resolvedLabelPosition;
  const compact = state.compact === true;
  const labelHidden = compact || labelPos === 'hidden';

  const label = state.label ?? '';
  const error = state.error ?? null;
  const warnings = state.warnings ?? null;
  const helpText = state.helpText ?? null;
  const dirty = state.dirty === true;
  const visible = state.visible !== false;
  const resetLabel = readOnly ? null : (state.resetLabel ?? null);

  const [helpVisible, setHelpVisible] = useState(false);
  const toggleHelp = useCallback(() => setHelpVisible(shown => !shown), []);

  // Messages, help and the required mark belong to editing: a read-only form shows values only.
  // An error displaces the warnings.
  const showError = !readOnly && error != null;
  const showWarnings = !readOnly && error == null && warnings != null && warnings.length > 0;
  const showHelp = !readOnly && !compact && !!helpText;
  const required = !readOnly && state.required === true;
  const errorId = `${controlId}-error`;
  const warningId = (index: number) => `${controlId}-warning-${index}`;
  const helpTextId = `${controlId}-help`;
  const warningCount = showWarnings ? warnings.length : 0;
  const describedBy = [
    showError ? errorId : '',
    ...Array.from({ length: warningCount }, (_, index) => warningId(index)),
    showHelp && helpVisible ? helpTextId : '',
  ].filter(Boolean).join(' ') || undefined;

  // The id of the focusable element of the input control, as the control reports it.
  const [inputId, setInputId] = useState<string | null>(null);

  // A field without label text has nothing to name its input with.
  const hasLabel = label !== '';
  const association = useMemo(
    () => (fieldControlId === undefined || !hasLabel
      ? null : fieldLabel(controlId, fieldControlId, setInputId, describedBy)),
    [controlId, fieldControlId, hasLabel, describedBy],
  );

  // The button vanishes with the value it removes: the focus goes to the input.
  const rootRef = useRef<HTMLDivElement | null>(null);
  const focusTarget = () => (inputId === null ? null : document.getElementById(inputId))
    ?? (rootRef.current === null ? null : firstFocusable(rootRef.current));
  useDiscardInput({ active: !readOnly && state.discardInput === true, fieldControlId, rootRef, focusTarget });
  const noteReset = useFocusAfterRemove(resetLabel === null, () => null, focusTarget);
  const reset = useCallback((event: React.MouseEvent) => {
    noteReset(0, event.currentTarget);
    void sendCommand(CMD_RESET);
  }, [noteReset, sendCommand]);

  const handleLabelClick = useCallback((event: React.MouseEvent) => {
    if (inputId !== null) {
      focusFieldInput(event, inputId);
    }
  }, [inputId]);

  const hasTooltip = state.hasTooltip === true;
  const labelExplanation = explanationTooltip(hasTooltip, state.tooltipText);
  const labelTooltip: Record<string, string> = labelExplanation === null ? {} : { [TOOLTIP_ATTR]: labelExplanation };
  const explanation = explanationTooltip(hasTooltip, state.tooltipText, helpText);
  const showInfo = labelHidden && !compact && explanation !== null;

  const messages = showError ? [{ id: errorId, text: error }]
    : showWarnings ? warnings.map((text, index) => ({ id: warningId(index), text })) : [];

  const className = rootClassName(
    state,
    'tl-form-field',
    `tl-form-field--${labelHidden ? 'hidden' : labelPos}`,
    compact && 'tl-form-field--compact',
    state.fullLine === true && 'tl-form-field--full',
  );

  return (
    <FormControl id={controlId} ref={rootRef} component="div" className={className}
      sx={compact ? COMPACT_ROOT_SX : ROOT_SX}
      data-tl-state={dirty ? 'dirty' : undefined} hidden={!visible || undefined}>
      {!labelHidden && (
        <div className="tl-form-field__label">
          <FormLabel id={association?.labelId} htmlFor={inputId ?? undefined} onClick={handleLabelClick}
            required={required} error={showError} focused={false} {...labelTooltip}>
            {label}
          </FormLabel>
          {dirty && <span className="tl-form-field__dirty" aria-hidden="true" />}
          {showHelp && explanation !== null && (
            <FieldExplanation tooltip={explanation} className="tl-form-field__help"
              helpId={helpTextId} helpVisible={helpVisible} onToggleHelp={toggleHelp} />
          )}
        </div>
      )}
      {labelHidden && association !== null && (
        <label id={association.labelId} htmlFor={inputId ?? undefined} className="tl-visually-hidden">{label}</label>
      )}
      <div className={'tl-form-field__input'
        + (resetLabel !== null ? ' tl-form-field__input--resettable' : '')
        + (showInfo ? ' tl-form-field__input--explained' : '')}>
        <FieldLabelContext.Provider value={association}>
          <FieldResetContext.Provider value={resetLabel === null ? null : fieldControlId ?? null}>
            <TLChild control={field} />
          </FieldResetContext.Provider>
        </FieldLabelContext.Provider>
        {resetLabel !== null && (
          <Button label={resetLabel} image={RESET_ICON} display="icon-only" appearance="ghost" small
            className="tl-form-field__reset" onClick={reset} />
        )}
        {showInfo && (
          <span className="tl-form-field__info">
            <FieldExplanation tooltip={explanation} className="tl-form-field__help"
              helpId={showHelp ? helpTextId : undefined} helpVisible={helpVisible} onToggleHelp={toggleHelp} />
          </span>
        )}
      </div>
      {compact && (
        <CompactFieldMessages controlId={controlId} kind={showError ? 'error' : 'warning'} messages={messages}
          icon={showError ? state.errorIcon : state.warningIcon} rootRef={rootRef} focusTarget={focusTarget} />
      )}
      {!compact && showError && (
        <div className="tl-form-field__message">
          <FormHelperText id={errorId} component="div" role="alert" error variant="standard" sx={MESSAGE_SX}>
            {typeof state.errorIcon === 'string' && <ThemeIcon encoded={state.errorIcon} className={ICON_CLASS} />}
            <span>{error}</span>
          </FormHelperText>
        </div>
      )}
      {!compact && showWarnings && warnings.map((message, index) => (
        <div key={index} className="tl-form-field__message">
          <FormHelperText id={warningId(index)} component="div" aria-live="polite" variant="standard"
            sx={WARNING_SX}>
            {typeof state.warningIcon === 'string' && <ThemeIcon encoded={state.warningIcon} className={ICON_CLASS} />}
            <span>{message}</span>
          </FormHelperText>
        </div>
      ))}
      {showHelp && (
        <div className="tl-form-field__help-text" hidden={!helpVisible}>
          <FormHelperText id={helpTextId} component="div" variant="standard" sx={MESSAGE_SX}>{helpText}</FormHelperText>
        </div>
      )}
    </FormControl>
  );
};

export default MuiFormFieldAdapter;
