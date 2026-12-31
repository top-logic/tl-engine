import {
  BACKGROUND_COMMAND, React, useTLCommand, getRegisteredComponent, useFieldLabelProps, useFieldOffersReset, fieldInputId, rootClassName, anchoredOverlayOf, useI18N, usePart,
  OptionValues, valueBlocks, ValuesLead, ValuesBreak, GROUP_SEPARATOR_CLASS, labelMatches, optionTooltipProps, useListMarking, markGestureOf, usePointerMoved, isCompositionKey, ThemeIcon, ICON_CONFIRM,
  ICON_ADD, useButtonDefaults, popupAnchorOf, useTLState, usePopover, useMergeRefs, useCloseOnOutsidePress, createPortal,
} from 'tl-react-bridge';
import type { TLCellProps, ColorRole, DropdownSelectStateJson, OptionGroups } from 'tl-react-bridge';
import Autocomplete, { autocompleteClasses, createFilterOptions } from '@mui/material/Autocomplete';
import type { AutocompleteRenderGroupParams } from '@mui/material/Autocomplete';
import type {
  AutocompleteChangeReason, AutocompleteCloseReason, AutocompleteHighlightChangeReason, AutocompleteInputChangeReason,
  FilterOptionsState,
} from '@mui/material/useAutocomplete';
import Box from '@mui/material/Box';
import ListSubheader from '@mui/material/ListSubheader';
import Paper from '@mui/material/Paper';
import type { PaperProps } from '@mui/material/Paper';
import type { PopperProps } from '@mui/material/Popper';
import Typography from '@mui/material/Typography';
import TextField from '@mui/material/TextField';
import { OptionContent, useChoice } from './choice';
import type { OptionDescriptor } from './choice';
import { FIELD_ROOT_STYLE, fieldAriaProps, fieldColor, showsValueOnly } from './field';

const { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState } = React;

/** The module name of the TopLogic component this adapter replaces. */
const MODULE_DROPDOWN_SELECT = 'TLDropdownSelect';

/** Command asking the server for the options, answered by a state with optionsLoaded set. */
const CMD_LOAD_OPTIONS = 'loadOptions';

/** The key of the name of the button removing a chosen option, `{0}` standing for its label. */
const KEY_REMOVE_CHIP = 'js.dropdownSelect.removeChip';

/** The key of the label of the entry taking the typed text, `{0}` standing for the text. */
const KEY_USE_TEXT = 'js.dropdownSelect.useText';

/** The key of the line counting the marked options, `{0}` standing for their number. */
const KEY_MARKED = 'js.dropdownSelect.marked';

/** The key of the name of the input filtering the options. */
const KEY_FILTER_LABEL = 'js.dropdownSelect.filterLabel';

/** The key of the placeholder of the input filtering the options. */
const KEY_FILTER = 'js.dropdownSelect.filterPlaceholder';

/** The texts of the field, by key, with their English defaults. */
const I18N_KEYS = {
  [KEY_REMOVE_CHIP]: 'Remove {0}', [KEY_USE_TEXT]: 'Use "{0}"', [KEY_MARKED]: '{0} marked', [KEY_FILTER]: 'Filter\u2026',
  [KEY_FILTER_LABEL]: 'Filter options',
};

/** The value of `display` asking for a button that opens the list instead of a field showing the value. */
const DISPLAY_BUTTON = 'button';

/** The size class of the design system for the check mark of a marked option. */
const ICON_CLASS = 'tl-icon-sm';

/** The style of the check mark at the end of a marked option. */
const CHECK_STYLE = { marginInlineStart: 'auto', display: 'inline-flex' } as const;

/** The style of the line counting the marked options, set off from the options like MUI's own lines of the list. */
const MARKED_LINE_SX = { px: 2, py: 1, color: 'text.secondary' } as const;

/** The line counting the marked options, for the surface of the list; `null` while none is marked. */
const MarkedLine = createContext<string | null>(null);

/** The surface of the list: MUI's paper, ending with the line counting the marked options while there are any. */
function ListPaper({ children, ...props }: PaperProps) {
  const markedLine = useContext(MarkedLine);
  return (
    <Paper {...props}>
      {children}
      {markedLine !== null && (
        // A press on the line keeps the focus in the input, as one on the list does.
        <Typography variant="body2" role="status" aria-live="polite" sx={MARKED_LINE_SX}
          onMouseDown={event => event.preventDefault()}>
          {markedLine}
        </Typography>
      )}
    </Paper>
  );
}

/** The ID MUI gives the list of the Autocomplete with the given ID. */
function listboxIdOf(autocompleteId: string): string {
  return `${autocompleteId}-listbox`;
}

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

/**
 * The style of a field showing its chosen options as chips: each group of chips starts a line of its own, the text
 * separating it from the group before is hidden, as in the chips of TLDropdownSelect.
 */
const CHIPS_SX = {
  [`& .${autocompleteClasses.inputRoot} > .${GROUP_SEPARATOR_CLASS}`]: { flexBasis: '100%', height: 0, overflow: 'hidden' },
} as const;

/** The style of the heading of a group of options: it stays in view while its options are scrolled, as MUI's own. */
const GROUP_LABEL_SX = { top: -8, backgroundColor: 'background.paper' } as const;

/** The style of the options below the heading of their group: indented, as MUI does it. */
const GROUP_OPTIONS_SX = { p: 0, [`& .${autocompleteClasses.option}`]: { pl: 3 } } as const;

/** The given options or values, those of a group next to each other in the order of the groups. */
function groupByGroup(options: OptionDescriptor[], groups: OptionGroups): OptionDescriptor[] {
  return valueBlocks(options, groups)?.flatMap(block => block.entries.map(entry => entry.option)) ?? options;
}

/**
 * The properties of an `Autocomplete` showing its options under the headings of their groups; none
 * where the options are not grouped.
 *
 * <p>As in TLDropdownSelect, the options below a heading are a `group` named by it, the heading is no
 * option, and the options belonging to no group and the entry taking the typed text stand in the list
 * without group. The options must be listed group by group, as the server sends them; a group whose
 * options the typed text filters out has no heading.</p>
 *
 * @param inputId the ID of the `Autocomplete`
 * @param groups the groups of the state
 */
function groupProps(inputId: string, groups: OptionGroups) {
  if (!groups || groups.length === 0) return {};
  return {
    groupBy: (option: ListOption) => (option.entryText !== undefined ? ENTRY_KEY : String(option.group ?? null)),
    renderGroup: ({ key, group, children }: AutocompleteRenderGroupParams) => {
      const label = groups[Number(group)]?.label;
      if (!label) return <React.Fragment key={key}>{children}</React.Fragment>;
      const headingId = `${inputId}-group-${group}`;
      return (
        <li key={key} role="group" aria-labelledby={headingId}>
          <ListSubheader component="div" id={headingId} role="presentation" className={autocompleteClasses.groupLabel}
            sx={GROUP_LABEL_SX}>
            {label}
          </ListSubheader>
          <Box component="ul" role="presentation" className={autocompleteClasses.groupUl} sx={GROUP_OPTIONS_SX}>
            {children}
          </Box>
        </li>
      );
    },
  };
}

/** Whether two options name the same object; a typed text (free solo value) names none. */
function sameOption(option: ListOption, value: ListOption | string): boolean {
  return typeof value !== 'string' && option.value === value.value;
}

/**
 * The surface the button of the shape `button` opens: MUI's paper, placed by the bridge's popover
 * placement at the button, in the layer of the design system's popovers, at least as wide as a popover.
 */
const BUTTON_SURFACE_SX = {
  zIndex: 'var(--tl-layer-popover)', minWidth: 'var(--tl-size-popover-min)', p: 1, outline: 'none',
} as const;

/**
 * The list of the `Autocomplete` in the surface of the button: in the flow of the surface, with no
 * popper and no width of its own - the props placing a popper at its anchor are left out.
 */
function InlineList({ className, role, children }: PopperProps) {
  return <div className={className} role={role}>{children as React.ReactNode}</div>;
}

/**
 * The shape `button` of a field choosing one option (`display`): a button showing an icon
 * (`buttonImage`, else the icon for adding an entry), drawn by the part `Button` with the field's label
 * as its accessible name - as its tooltip beside the icon alone, or as its text where
 * `buttonLabelShown` asks for it and the container has room for it. It never shows the value; picking
 * an option is the action the button stands for, which the server carries out on the value.
 *
 * <p>The button opens a surface below it (the bridge's popover placement, MUI's paper) holding an
 * `Autocomplete` whose list stands open in the surface, its input focused: typing filters the options,
 * the arrow keys move MUI's highlight, Enter or a click picks. While the options are not loaded,
 * opening sends `loadOptions` and the list shows MUI's loading state. The picked option is sent as
 * the value of the field and closes the surface. A field accepting free entry takes a typed text as
 * the field does (Enter, the entry taking the text). Escape closes the surface and returns the focus to the button; a press
 * outside closes it. A field that is not editable or disabled disables the button.</p>
 *
 * <p>As the entry of a menu, the button closes the menu and opens the surface at the button of the menu, which also
 * takes the focus when the surface closes (see {@link popupAnchorOf}).</p>
 */
function MuiSelectButton({ controlId }: TLCellProps) {
  const { state, value, options, choose, enterText } = useChoice();
  const sendCommand = useTLCommand();
  const labelProps = useFieldLabelProps(controlId, controlId);
  const defaults = useButtonDefaults();
  const i18n = useI18N(I18N_KEYS);
  const Button = usePart('Button');
  const [open, setOpen] = useState(false);
  const buttonRef = useRef<HTMLElement | null>(null);
  const anchor = () => buttonRef.current && popupAnchorOf(buttonRef.current);
  const surfaceRef = useRef<HTMLDivElement | null>(null);
  const { setFloating, style } = usePopover({ open, anchor: anchor() });
  const setSurface = useMergeRefs<HTMLDivElement>([surfaceRef, setFloating]);

  // A compact toolbar shows the icon only, a menu shows every entry with its label.
  const labelShown = defaults.appearance === 'menu-item' || (state.buttonLabelShown === true && !defaults.iconOnly);
  const freeEntry = state.freeEntry === true;
  const optionsLoaded = state.optionsLoaded === true;
  const disabled = state.disabled === true || state.editable === false;
  const inputId = fieldInputId(controlId);

  useCloseOnOutsidePress(open, [buttonRef, surfaceRef], () => setOpen(false));

  // The open list asks for its options while it has none: on opening, and when the server drops them
  // while the list stands open.
  useEffect(() => {
    if (open && !optionsLoaded) {
      sendCommand(CMD_LOAD_OPTIONS, {}, BACKGROUND_COMMAND);
    }
  }, [open, optionsLoaded, sendCommand]);

  // In an effect, after a menu closing with the choice of its entry has given back the focus.
  useEffect(() => {
    if (open) document.getElementById(inputId)?.focus();
  }, [open, inputId]);

  /** Closes the surface and returns the focus to the button, or to the one of the menu it is an entry of. */
  const close = useCallback(() => {
    setOpen(false);
    anchor()?.focus();
  }, []);

  if (state.hidden === true) {
    return null;
  }

  /** The options the typed text leaves, followed by the entry taking the text, where offered. */
  const filterOptions = (candidates: ListOption[], filterState: FilterOptionsState<ListOption>) => {
    const filtered = defaultFilter(candidates, filterState);
    const text = filterState.inputValue.trim();
    if (freeEntry && optionsLoaded && text !== ''
      && !options.some(option => labelMatches(option, text)) && !value.some(option => labelMatches(option, text))) {
      filtered.push({ value: ENTRY_KEY, label: i18n[KEY_USE_TEXT].replace('{0}', text), entryText: text });
    }
    return filtered;
  };

  const handleChange = (_event: React.SyntheticEvent, picked: ListOption | string | null) => {
    if (picked === null) return;
    if (typeof picked === 'string' || picked.entryText !== undefined) {
      enterText(typeof picked === 'string' ? picked : picked.entryText!);
    } else {
      choose([picked]);
    }
    close();
  };

  const handleClose = (_event: React.SyntheticEvent, reason: AutocompleteCloseReason) => {
    if (reason === 'escape') close();
  };

  const surface = open ? (
    <Paper ref={setSurface} elevation={8} style={style} sx={BUTTON_SURFACE_SX} {...anchoredOverlayOf(controlId)}>
      <Autocomplete<ListOption, false, false, boolean>
        id={inputId}
        open
        value={null}
        options={optionsLoaded ? options : []}
        loading={!optionsLoaded}
        onChange={handleChange}
        onClose={handleClose}
        disablePortal
        disableListWrap
        freeSolo={freeEntry}
        filterOptions={filterOptions}
        {...groupProps(inputId, state.groups)}
        isOptionEqualToValue={sameOption}
        getOptionLabel={option => (typeof option === 'string' ? option : option.entryText ?? option.label)}
        getOptionKey={option => (typeof option === 'string' ? option : option.value)}
        renderOption={({ key, ...props }, option) => (
          <li key={key} {...props} {...(option.entryText === undefined ? optionTooltipProps(option) : {})}>
            <OptionContent option={option} />
          </li>
        )}
        size="small"
        slots={{ popper: InlineList }}
        renderInput={params => (
          <TextField
            {...params}
            placeholder={i18n[KEY_FILTER]}
            slotProps={{
              ...params.slotProps,
              htmlInput: { ...params.slotProps.htmlInput, ...labelProps, 'aria-label': i18n[KEY_FILTER_LABEL] },
            }}
          />
        )}
      />
    </Paper>
  ) : null;

  return (
    <>
      <Button
        ref={buttonRef}
        id={controlId}
        label={state.label || undefined}
        image={state.buttonImage || ICON_ADD}
        display={labelShown ? 'icon-label' : 'icon-only'}
        appearance={defaults.appearance ?? 'secondary'}
        small={state.compact === true}
        disabled={disabled}
        className={rootClassName(state) || undefined}
        {...labelProps}
        aria-haspopup="listbox"
        aria-expanded={open}
        onClick={() => setOpen(!open && !disabled)}
      />
      {surface && createPortal(surface, document.body)}
    </>
  );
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
 * <p>In the list of a field choosing several, options are marked and then taken together, with the
 * gestures of TLDropdownSelect (see useListMarking): Ctrl or Cmd + click toggles the mark of an
 * option, Shift + click marks the range from the anchor to the clicked option, Shift + an arrow key
 * marks the range from the option highlighted when Shift was first pressed (going back unmarks what
 * that range had marked), Ctrl + Space toggles the mark of the highlighted option. Marking sends
 * nothing and keeps the list open and the typed text. The arrow keys, PageUp, PageDown, Home and End
 * alone move MUI's highlight, which stops at the first and the last option (`disableListWrap`) and
 * follows the pointer only when the pointer is moved (see usePointerMoved); a
 * plain click takes just the clicked option, the marks staying; once options have been marked, a
 * pick keeps the list open until it is closed, and taking options keeps the scroll position of the
 * list. A marked option is `aria-selected` with MUI's look of a selected option and a check mark
 * at its end, so that in little room it differs from a chosen one, which is never marked. The marks
 * survive a change of the typed text, and a line at the end of the list counts them, the ones
 * filtered out included. Enter takes the marked options in the order of the options with one
 * `valueChanged`, clears the marks and the typed text and keeps the list open; Escape drops the
 * marks, and only once there are none closes the list; closing the list otherwise - leaving the
 * field, the button of the list - takes them. A field choosing one option marks nothing.</p>
 *
 * <p>A field that is not mandatory offers MUI's clear button, which sends the empty choice, unless the
 * form field around it offers to reset the value ({@link useFieldOffersReset}); while nothing is chosen, emptyOptionLabel is the placeholder. An option → its icon and label, the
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
 * <p>Grouped options (`groups`) stand in the list under the headings of their groups (see
 * {@link groupProps}): the keyboard, the marks and the filter pass over the headings, a group without
 * a listed option has none. The chips of the chosen options stand group by group as well, each group
 * after its heading, and so do the values shown as one line of text and those of a field that is
 * not editable.</p>
 *
 * <p>Not reproduced: reordering the chosen options by drag and drop (customOrder) - the MUI chips
 * cannot be dragged, the order is the one in which the options were chosen -, and a list without
 * filter input (noFilter), whose type-ahead the `Autocomplete` does not offer: it always filters.
 * Not used: label, errorMessage, tooltip, placeholder, nullable, submitOnEnter, orientation.</p>
 *
 * <p>The shape `button` (display) is drawn by {@link MuiSelectButton}: a button opening the same
 * searchable list. A button of a field choosing several options marks options and takes them
 * together, which {@link MuiSelectButton} does not reproduce: it is rendered by the TopLogic
 * component registered for the module, whose parts - the button, the search field - are drawn with
 * Material UI where this module replaces them.</p>
 */
const MuiDropdownSelectAdapter: React.FC<TLCellProps> = (props) => {
  const state = useTLState<Partial<DropdownSelectStateJson>>();
  if (state.display !== DISPLAY_BUTTON) {
    return <MuiDropdownSelectField {...props} />;
  }
  if (state.multiSelect === true) {
    const Registered = getRegisteredComponent(MODULE_DROPDOWN_SELECT);
    return Registered === undefined ? null : <Registered {...props} />;
  }
  return <MuiSelectButton {...props} />;
};

/** The shape of a choice field that shows the value in a field, its options in a list opening below it. */
const MuiDropdownSelectField: React.FC<TLCellProps> = ({ controlId }) => {
  const { state, value, options, choose, add, rejectedText, enterText, goto } = useChoice();
  const sendCommand = useTLCommand();
  const inputId = fieldInputId(controlId);
  const labelProps = useFieldLabelProps(controlId, inputId);
  const offersReset = useFieldOffersReset(controlId);
  // The chosen options as they are shown: group by group, so that MUI's keys move through the chips as they stand.
  const shownValue = useMemo(() => groupByGroup(value, state.groups), [value, state.groups]);
  const [open, setOpen] = useState(false);
  // The text in the input, and the one the user typed and has not taken yet, null while there is none.
  const [inputText, setInputText] = useState<string | undefined>(undefined);
  const typedRef = useRef<string | null>(null);
  const i18n = useI18N(I18N_KEYS);
  const Chip = usePart('Chip');

  const multiSelect = state.multiSelect === true;
  const singleLine = multiSelect && state.compact === true;
  const markable = multiSelect && state.disabled !== true && state.editable !== false;

  // The text MUI filters the options by, as MUI reports it.
  const [filterText, setFilterText] = useState('');
  // The option under MUI's highlight that can be marked, null for none.
  const cursorRef = useRef<string | null>(null);
  const pointerMoved = usePointerMoved();

  // The options that can be marked, in the order of the list: those the typed text leaves, without
  // the chosen ones, which a single-line field lists as well.
  const markableKeys = useMemo(() => {
    if (!markable) return [];
    const unchosen = options.filter(option => !value.some(chosen => chosen.value === option.value));
    return defaultFilter(unchosen, { inputValue: filterText, getOptionLabel: option => option.label })
      .map(option => option.value);
  }, [markable, options, value, filterText]);
  const marking = useListMarking(markableKeys);

  // Whether options have been marked since the list opened. From then on until it closes, a pick
  // keeps the list open (disableCloseOnSelect). The flag stays when the marks are dropped or taken:
  // MUI re-synchronizes its highlight whenever disableCloseOnSelect turns off while the list is open,
  // and resets the scroll position of the list on the way.
  const [collecting, setCollecting] = useState(false);
  useEffect(() => {
    if (marking.count > 0) setCollecting(true);
  }, [marking.count]);

  // The scroll position of the list to keep across a change of the value made while options are
  // marked, null without one. When the value changes, the options it takes leave the list, and MUI
  // re-synchronizes its highlight with the value: finding no chosen option among the listed ones, it
  // resets the highlight and with it the scroll position of the list to the top. A user collecting
  // options in several batches keeps their place: the position is restored after MUI's effects,
  // which run before those of this component.
  const keptScrollRef = useRef<number | null>(null);
  useEffect(() => {
    const kept = keptScrollRef.current;
    if (kept === null) return;
    keptScrollRef.current = null;
    const listbox = document.getElementById(listboxIdOf(inputId));
    if (listbox !== null) listbox.scrollTop = kept;
  });

  /** Notes the scroll position of the list, to be kept across the change of the value that follows. */
  const keepScroll = () => {
    keptScrollRef.current = document.getElementById(listboxIdOf(inputId))?.scrollTop ?? null;
  };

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
    return <OptionValues id={controlId} className={rootClassName(state)} value={value} groups={state.groups}
      onGoto={goto} />;
  }

  const optionsLoaded = state.optionsLoaded === true;
  const hasError = state.hasError === true;
  const freeEntry = state.freeEntry === true;

  /** Sends the given text as a free entry; a blank one only withdraws a refused text. */
  const sendText = (text: string) => {
    typedRef.current = null;
    enterText(text);
  };

  const handleInputChange = (_event: React.SyntheticEvent, text: string, reason: AutocompleteInputChangeReason) => {
    setFilterText(text);
    // The highlight starts anew in the options the text leaves.
    if (reason === 'input') cursorRef.current = null;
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

  /** Takes the marked options, in the order of the options, with one change of the value. */
  const takeMarked = () => {
    keepScroll();
    add(options.filter(option => marking.isMarked(option.value)));
    marking.clear();
  };

  const handleClose = (_event: React.SyntheticEvent, reason: AutocompleteCloseReason) => {
    setOpen(false);
    setCollecting(false);
    // Escape with marks only drops them (see handleKeyDown); closing the list otherwise takes them.
    if (reason !== 'escape') takeMarked();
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
    setCollecting(false);
    marking.clear();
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
    // While the list stays open after the pick, it keeps its place.
    if (collecting || marking.count > 0) keepScroll();
    choose(chosen as OptionDescriptor[]);
    // A chosen option is no longer marked; the other marks stay.
    marking.retain(key => !chosen.some(option => typeof option !== 'string' && option.value === key));
  };

  /** The key of the given option if it can be marked, else `null`. */
  const markableKey = (option: ListOption | null): string | null =>
    option !== null && markableKeys.includes(option.value) ? option.value : null;

  /** MUI moved its highlight: moved by the keyboard with Shift, it marks the range. */
  const handleHighlightChange = (
    event: React.SyntheticEvent | null, option: ListOption | null, reason: AutocompleteHighlightChangeReason,
  ) => {
    const to = markableKey(option);
    if (markable && reason === 'keyboard') {
      marking.move(cursorRef.current, to, (event as React.KeyboardEvent | null)?.shiftKey === true);
    }
    cursorRef.current = to;
  };

  /**
   * The keys of the open list of a field choosing several that MUI must not handle itself: Ctrl +
   * Space marks, Enter takes the marks, Escape drops them.
   */
  const handleKeyDown = (event: React.KeyboardEvent<HTMLDivElement> & { defaultMuiPrevented?: boolean }) => {
    if (!markable || !open || isCompositionKey(event.nativeEvent)) return;
    if (event.key === ' ' && event.ctrlKey && cursorRef.current !== null) {
      marking.toggle(cursorRef.current);
    } else if (event.key === 'Enter' && marking.count > 0) {
      // The value changes, which empties MUI's input.
      takeMarked();
    } else if (event.key === 'Escape' && marking.count > 0) {
      marking.clear();
      event.stopPropagation();
    } else {
      return;
    }
    event.defaultMuiPrevented = true;
    event.preventDefault();
  };

  // The list of a single-line field holds every chosen option, also one the server no longer offers.
  const listed = singleLine
    ? groupByGroup([...value.filter(chosen => !options.some(option => sameOption(option, chosen))), ...options],
      state.groups)
    : options;

  const markedLine = marking.count > 0 ? i18n[KEY_MARKED].replace('{0}', String(marking.count)) : null;

  return (
    <MarkedLine.Provider value={markedLine}>
      <span id={controlId} style={FIELD_ROOT_STYLE} onBlur={handleBlur}>
        <Autocomplete<ListOption, boolean, boolean, boolean>
          id={inputId}
          multiple={multiSelect}
          value={multiSelect ? shownValue : value[0] ?? null}
          options={optionsLoaded ? listed : []}
          open={open}
          onOpen={handleOpen}
          onClose={handleClose}
          loading={open && !optionsLoaded}
          onChange={handleChange}
          onHighlightChange={handleHighlightChange}
          onKeyDown={handleKeyDown}
          disableCloseOnSelect={collecting || marking.count > 0}
          disableListWrap
          freeSolo={freeEntry}
          clearOnBlur
          inputValue={freeEntry ? inputText ?? valueText : undefined}
          onInputChange={handleInputChange}
          filterOptions={filterOptions}
          {...groupProps(inputId, state.groups)}
          filterSelectedOptions={multiSelect && !singleLine}
          disableClearable={state.mandatory === true || offersReset}
          disabled={state.disabled === true}
          isOptionEqualToValue={sameOption}
          getOptionLabel={option => (typeof option === 'string' ? option : option.entryText ?? option.label)}
          getOptionKey={option => (typeof option === 'string' ? option : option.value)}
          renderOption={({ key, onClick, onMouseMove, ...props }, option) => {
            const marked = marking.marked.has(option.value);
            return (
              <li key={key} {...props} {...(option.entryText === undefined ? optionTooltipProps(option) : {})}
                aria-selected={marked || props['aria-selected']}
                // MUI's highlight follows the pointer only when the pointer itself is moved, not when
                // the list scrolls under it.
                onMouseMove={event => {
                  if (pointerMoved(event)) onMouseMove?.(event);
                }}
                onClick={event => {
                  const gesture = markGestureOf(event);
                  if (gesture !== null && markableKey(option) !== null) {
                    marking.click(option.value, gesture, cursorRef.current);
                  } else {
                    onClick?.(event);
                    // MUI keeps the list open after a click with Ctrl or Cmd; a field choosing one closes
                    // it after any click, as after a plain one.
                    if (!multiSelect) setOpen(false);
                  }
                }}>
                <OptionContent option={option} />
                {marked && <span style={CHECK_STYLE}><ThemeIcon encoded={ICON_CONFIRM} className={ICON_CLASS} /></span>}
              </li>
            );
          }}
          renderValue={singleLine ? chosen => (
            <OptionValues value={chosen as OptionDescriptor[]} groups={state.groups} singleLine />
          ) : multiSelect
            ? (chosen, getItemProps) => {
              const renderChip = (option: OptionDescriptor, index: number) => {
                const { className, disabled, tabIndex, onDelete, 'data-item-index': itemIndex } = getItemProps({ index });
                return (
                  <Chip key={option.value} className={className} disabled={disabled} tabIndex={tabIndex}
                    data-item-index={itemIndex}
                    label={option.label} icon={option.image}
                    colorRole={(option.colorRole || undefined) as ColorRole | undefined} onRemove={onDelete}
                    removeLabel={i18n[KEY_REMOVE_CHIP].replace('{0}', option.label)}
                    {...optionTooltipProps(option)} />
                );
              };
              const chips = chosen as OptionDescriptor[];
              return valueBlocks(chips, state.groups)?.map((block, n) => (
                <React.Fragment key={block.group}>
                  {n > 0 && <ValuesBreak />}
                  {block.entries.map(({ option, index }, k) => (k === 0
                    ? <ValuesLead key={option.value} label={block.label}>{renderChip(option, index)}</ValuesLead>
                    : renderChip(option, index)))}
                </React.Fragment>
              )) ?? chips.map(renderChip);
            }
            : undefined}
          sx={singleLine ? SINGLE_LINE_SX : CHIPS_SX}
          size="small"
          fullWidth
          className={rootClassName(state)}
          slots={{ paper: ListPaper }}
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
    </MarkedLine.Provider>
  );
};

export default MuiDropdownSelectAdapter;
