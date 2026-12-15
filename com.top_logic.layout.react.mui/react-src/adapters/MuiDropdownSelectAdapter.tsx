import {
  BACKGROUND_COMMAND, React, useTLCommand, useFieldLabelProps, fieldInputId, rootClassName, anchoredOverlayOf, useI18N, usePart,
  OptionValues, labelMatches, optionTooltipProps,
} from 'tl-react-bridge';
import type { TLCellProps, ColorRole } from 'tl-react-bridge';
import Autocomplete, { createFilterOptions } from '@mui/material/Autocomplete';
import type {
  AutocompleteChangeReason, AutocompleteInputChangeReason, FilterOptionsState,
} from '@mui/material/useAutocomplete';
import TextField from '@mui/material/TextField';
import { OptionContent, useChoice } from './choice';
import type { OptionDescriptor } from './choice';
import { FIELD_ROOT_STYLE, fieldAriaProps, fieldColor, showsValueOnly } from './field';

const { useEffect, useRef, useState } = React;

/** Command asking the server for the options, answered by a state with optionsLoaded set. */
const CMD_LOAD_OPTIONS = 'loadOptions';

/** The key of the name of the button removing a chosen option, `{0}` standing for its label. */
const KEY_REMOVE_CHIP = 'js.dropdownSelect.removeChip';

/** The key of the label of the entry taking the typed text, `{0}` standing for the text. */
const KEY_USE_TEXT = 'js.dropdownSelect.useText';

/** The texts of the field, by key, with their English defaults. */
const I18N_KEYS = { [KEY_REMOVE_CHIP]: 'Remove {0}', [KEY_USE_TEXT]: 'Use "{0}"' };

/** The key of the entry taking the typed text, which no option of the server has. */
const ENTRY_KEY = '\u0000entry';

/**
 * An option of the list: an option of the server, or the entry taking the typed text of a field
 * accepting free entry, which carries that text in {@link ListOption#entryText}.
 */
interface ListOption extends OptionDescriptor {
  /** The typed text the entry takes; absent for an option of the server. */
  entryText?: string;
}

/** The style of a field showing the chosen options in a single line: its input stays beside them. */
const SINGLE_LINE_SX = { '& .MuiAutocomplete-inputRoot': { flexWrap: 'nowrap' } } as const;

/** MUI's filter of the options by the typed text, as the adapter uses it without free entry. */
const defaultFilter = createFilterOptions<ListOption>();

/** Whether two options name the same object; a typed text (free solo value) names none. */
function sameOption(option: ListOption, value: ListOption | string): boolean {
  return typeof value !== 'string' && option.value === value.value;
}

/**
 * Renders the state of a TopLogic choice field whose options open in a list (module name
 * `TLDropdownSelect`, `DropdownSelectState`) with the MUI `Autocomplete`.
 *
 * <p>The list opens on demand. While the options are not loaded (optionsLoaded), opening sends
 * `loadOptions` and the list shows MUI's loading state until the server's answer brings the
 * options. The options are filtered by the text typed, on the client, as TLDropdownSelect does. The
 * list of a field choosing one option holds all options, MUI marking the chosen one; the list of a
 * field choosing several (multiSelect) leaves the chosen options out. Choosing sends `valueChanged`
 * with the values of the chosen options (see {@link useChoice}), choosing the chosen option again
 * sends nothing; a field choosing several shows them as chips drawn by the part `Chip`, each with
 * a button removing it, a new one appended at the end.</p>
 *
 * <p>A field choosing several in little room (compact), in a table cell for instance, shows the chosen
 * options as one line of text ending with an ellipsis ({@link OptionValues}). Its list holds them as
 * well, marked by MUI as chosen, and choosing one of them again removes it.</p>
 *
 * <p>A field that is not mandatory offers MUI's clear button, which sends the empty choice; while
 * nothing is chosen, emptyOptionLabel is the placeholder. An option → its icon and label, the
 * part `Chip` of its color role where it has one ({@link OptionContent}); a chip of a chosen option
 * takes the icon and the color role of its option.</p>
 *
 * <p>The list is portaled to the document body; its popper carries {@link anchoredOverlayOf} the
 * field, so that the focus trap of a dialog around the field lets the focus into it and the
 * tooltips of its options reach the field. Every option of the list and every chip of a chosen
 * option offers the explanation of its option as tooltip (see optionTooltipProps). The control ID is on the
 * element around the `Autocomplete`, its input carries {@link fieldInputId} and is labelled by the
 * surrounding form field. hasError → `error` and `aria-invalid`, hasWarnings → color `warning`,
 * mandatory → `aria-required`; a field that is not editable shows the chosen values
 * ({@link OptionValues}); disabled → `disabled`; hidden → nothing is rendered. MUI's texts
 * (no options, loading, clear) come from the theme locale of the page language.</p>
 *
 * <p>A field accepting free entry (freeEntry) is MUI's `freeSolo`: Enter on a typed text that no
 * highlighted option takes, the entry taking the text (`Use "xyz"`, offered at the end of the list
 * while the text names no option and no chosen value, see labelMatches), and leaving the field with
 * a typed text send `enterText` with the trimmed text; Escape drops the typed text. The server
 * chooses the option the text names, or the value it makes of the text. A text it refuses
 * (rejectedText) stays in the input until the user corrects or empties it, chooses an option or
 * presses the clear button. Without free entry, typing only filters.</p>
 *
 * <p>Not reproduced: reordering the chosen options by drag and drop (customOrder) - the MUI chips
 * cannot be dragged, the order is the one in which the options were chosen -, and a list without
 * filter input (noFilter), whose type-ahead the `Autocomplete` does not offer: it always filters.
 * Not used: label, errorMessage, tooltip, placeholder, nullable, submitOnEnter, orientation.</p>
 */
const MuiDropdownSelectAdapter: React.FC<TLCellProps> = ({ controlId }) => {
  const { state, value, options, choose, rejectedText, enterText, goto } = useChoice();
  const sendCommand = useTLCommand();
  const inputId = fieldInputId(controlId);
  const labelProps = useFieldLabelProps(controlId, inputId);
  const [open, setOpen] = useState(false);
  // The text in the input, and the one the user typed and has not taken yet, null while there is none.
  const [inputText, setInputText] = useState<string | undefined>(undefined);
  const typedRef = useRef<string | null>(null);
  const i18n = useI18N(I18N_KEYS);
  const Chip = usePart('Chip');

  const multiSelect = state.multiSelect === true;

  /**
   * The text shown in the input while nothing is typed: the refused text, else the label of a single
   * chosen option.
   */
  const valueText = rejectedText ?? (multiSelect ? '' : value[0]?.label ?? '');
  const valueTextRef = useRef(valueText);
  valueTextRef.current = valueText;

  // The refused text arrives after the input was left, and goes with the answer to its correction.
  useEffect(() => {
    if (typedRef.current === null) setInputText(valueTextRef.current);
  }, [rejectedText]);

  if (state.hidden === true) {
    return null;
  }
  if (showsValueOnly(state)) {
    return <OptionValues id={controlId} className={rootClassName(state)} value={value} onGoto={goto} />;
  }

  const singleLine = multiSelect && state.compact === true;
  const optionsLoaded = state.optionsLoaded === true;
  const hasError = state.hasError === true;
  const freeEntry = state.freeEntry === true;

  /** Sends the given text as a free entry; a blank one only withdraws a refused text. */
  const sendText = (text: string) => {
    typedRef.current = null;
    enterText(text);
  };

  const handleInputChange = (_event: React.SyntheticEvent, text: string, reason: AutocompleteInputChangeReason) => {
    // Leaving the field and a value set by the server bring back the text of the field.
    setInputText(rejectedText !== null && (reason === 'blur' || reason === 'reset') ? rejectedText : text);
    if (reason === 'input') {
      typedRef.current = text;
    } else if (reason !== 'blur') {
      // The input shows a chosen value or is cleared: nothing typed is pending.
      typedRef.current = null;
      if (reason === 'clear' && value.length === 0) {
        // There is no choice to empty, which MUI would report as a change.
        enterText('');
      }
    }
  };

  /** Leaving the field takes a pending typed text as free entry. */
  const handleBlur = () => {
    if (freeEntry && typedRef.current !== null) {
      sendText(typedRef.current);
    }
  };

  const handleClose = (_event: React.SyntheticEvent, reason: string) => {
    setOpen(false);
    if (reason === 'escape' && freeEntry) {
      typedRef.current = null;
      setInputText(valueText);
    }
  };

  /** The options the typed text leaves, followed by the entry taking the text, where offered. */
  const filterOptions = (listed: ListOption[], filterState: FilterOptionsState<ListOption>) => {
    const filtered = defaultFilter(listed, filterState);
    const text = filterState.inputValue.trim();
    if (freeEntry && optionsLoaded && text !== '' && text !== valueText
      && !options.some(option => labelMatches(option, text)) && !value.some(option => labelMatches(option, text))) {
      filtered.push({ value: ENTRY_KEY, label: i18n[KEY_USE_TEXT].replace('{0}', text), entryText: text });
    }
    return filtered;
  };

  const handleOpen = () => {
    setOpen(true);
    if (!optionsLoaded) {
      // In the background: the list shows a loading state of its own while the options are on their way.
      sendCommand(CMD_LOAD_OPTIONS, {}, BACKGROUND_COMMAND);
    }
  };

  const handleChange = (
    event: React.SyntheticEvent,
    newValue: ListOption | string | (ListOption | string)[] | null,
    reason: AutocompleteChangeReason,
  ) => {
    if (reason === 'clear' && event.type === 'change') {
      // MUI's free solo clears the value of a single-valued field when its input is emptied by
      // typing; the field keeps its value until a text is entered or the clear button is pressed.
      return;
    }
    const chosen = newValue === null ? [] : Array.isArray(newValue) ? newValue : [newValue];
    // A typed text (MUI's free solo value) or the entry taking it is entered as text; it is the
    // last element, MUI appending it to the chosen options of a multi-valued field.
    const entered = chosen.find(option => typeof option === 'string' || option.entryText !== undefined);
    if (entered !== undefined) {
      sendText(typeof entered === 'string' ? entered : entered.entryText!);
      setInputText(valueText);
      return;
    }
    typedRef.current = null;
    choose(chosen as OptionDescriptor[]);
  };

  // The list of a single-line field holds every chosen option, also one the server no longer offers.
  const listed = singleLine
    ? [...value.filter(chosen => !options.some(option => sameOption(option, chosen))), ...options]
    : options;

  return (
    <span id={controlId} style={FIELD_ROOT_STYLE} onBlur={handleBlur}>
      <Autocomplete<ListOption, boolean, boolean, boolean>
        id={inputId}
        multiple={multiSelect}
        value={multiSelect ? value : value[0] ?? null}
        options={optionsLoaded ? listed : []}
        open={open}
        onOpen={handleOpen}
        onClose={handleClose}
        loading={open && !optionsLoaded}
        onChange={handleChange}
        freeSolo={freeEntry}
        clearOnBlur
        inputValue={freeEntry ? inputText ?? valueText : undefined}
        onInputChange={handleInputChange}
        filterOptions={filterOptions}
        filterSelectedOptions={multiSelect && !singleLine}
        disableClearable={state.mandatory === true}
        disabled={state.disabled === true}
        isOptionEqualToValue={sameOption}
        getOptionLabel={option => (typeof option === 'string' ? option : option.entryText ?? option.label)}
        getOptionKey={option => (typeof option === 'string' ? option : option.value)}
        renderOption={({ key, ...props }, option) => (
          <li key={key} {...props} {...(option.entryText === undefined ? optionTooltipProps(option) : {})}>
            <OptionContent option={option} />
          </li>
        )}
        renderValue={singleLine ? chosen => <OptionValues value={chosen as OptionDescriptor[]} singleLine /> : multiSelect
          ? (chosen, getItemProps) => (chosen as OptionDescriptor[]).map((option, index) => {
            const { className, disabled, tabIndex, onDelete, 'data-item-index': itemIndex } = getItemProps({ index });
            return (
              <Chip key={option.value} className={className} disabled={disabled} tabIndex={tabIndex}
                data-item-index={itemIndex}
                label={option.label} icon={option.image}
                colorRole={(option.colorRole || undefined) as ColorRole | undefined} onRemove={onDelete}
                removeLabel={i18n[KEY_REMOVE_CHIP].replace('{0}', option.label)}
                {...optionTooltipProps(option)} />
            );
          })
          : undefined}
        sx={singleLine ? SINGLE_LINE_SX : undefined}
        size="small"
        fullWidth
        className={rootClassName(state)}
        slotProps={{ popper: { ...anchoredOverlayOf(controlId) } }}
        renderInput={params => (
          <TextField
            {...params}
            error={hasError}
            color={fieldColor(state)}
            placeholder={value.length === 0 ? state.emptyOptionLabel : undefined}
            slotProps={{
              ...params.slotProps,
              htmlInput: { ...params.slotProps.htmlInput, ...labelProps, ...fieldAriaProps(state) },
            }}
          />
        )}
      />
    </span>
  );
};

export default MuiDropdownSelectAdapter;
