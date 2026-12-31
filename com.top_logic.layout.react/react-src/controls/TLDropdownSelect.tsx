import { BACKGROUND_COMMAND, React, useTLState, useTLCommand, useI18N, anchoredOverlayOf, optionTooltipProps, useCloseOnOutsidePress, usePopover, useMergeRefs, useChoiceValue, rootClassName, createPortal, useFieldLabelProps, useFieldOffersReset, ThemeIcon, useListReorder, reorderState, filterOptions, labelMatches, useListMarking, markGestureOf, isListCursorKey, moveListCursor, listPageSize, usePointerMoved, useFocusAfterRemove, usePart, OptionValues, valueBlocks, ValuesLead, ValuesBreak, ICON_HANDLE, ICON_SEARCH, ICON_LIST_OPEN, ICON_LIST_CLOSED, ICON_CONFIRM,
  ICON_ADD, isCompositionKey, popupAnchorOf, useButtonDefaults, useStandaloneKeyboardScope } from 'tl-react-bridge';
import type { TLCellProps, DropdownSelectStateJson, ReorderItemProps, ReorderHandleProps, ColorRole, MarkGesture } from 'tl-react-bridge';
import {
  ARG_OPTION,
  CMD_GOTO,
  OptionLabel,
} from './selectOptions';
import type { OptionDescriptor } from './selectOptions';
import { chipFocusTargets } from './chip/chipFocus';
import { fieldStateAttrs, showsValueOnly } from './form/fieldState';
import { ClearButton, offersClearByModel } from './form/ClearButton';
import { findTypeAheadMatch, isTypeAheadKey, useTypeAhead } from './typeAhead';
import { optionBlocks } from './optionGroups';
import { useButtonPresentation } from './button/useButtonPresentation';

const { useState, useCallback, useRef, useEffect, useMemo } = React;

// -- Sub-components --

/** The attribute marking the chip of a chosen value, by which the focus finds a chip after a removal. */
const VALUE_CHIP_ATTR = 'data-tl-value-chip';

/** The elements of the open list that take the focus on a press: the search field, buttons, the chips of the values. */
const FOCUS_TAKING = 'input, textarea, button, a[href], [tabindex], [draggable="true"]';

/**
 * Keeps the focus where it is - in the search field, or on the field - on a press of the open list
 * outside of an element taking the focus: an option, the heading of a group, a status line. The keys
 * of the list (Escape, the arrow keys, Enter) are taken there, so the press must not move the focus
 * to the page, where no key would reach the list any more.
 */
function keepFocus(e: React.MouseEvent): void {
  if (!(e.target as HTMLElement).closest(FOCUS_TAKING)) e.preventDefault();
}

/** Whether the given element is a button, e.g. the remove button of a chip or the clear button. */
function isButton(element: HTMLElement): boolean {
  return element.tagName === 'BUTTON' || element.getAttribute('role') === 'button';
}

/**
 * Renders a selected value of a multi-valued field as the part `Chip` of the value's color role
 * (neutral without one), holding the drag handle - the part `Button` - and removable while the
 * field is editable. The chip is the element that is dragged and carries the design system's state
 * of the reordering in `data-tl-state`.
 */
function ValueChip({
  option,
  removable,
  onRemove,
  removeLabel,
  reorderable,
  itemProps,
  handleProps,
  dragState,
}: {
  option: OptionDescriptor;
  removable: boolean;
  onRemove: (value: string, removed: Element) => void;
  removeLabel: string;
  reorderable: boolean;
  itemProps?: ReorderItemProps;
  handleProps?: ReorderHandleProps;
  dragState?: string;
}) {
  const Chip = usePart('Chip');
  const Button = usePart('Button');
  const handleRemove = useCallback(
    (e: React.SyntheticEvent<HTMLElement>) => {
      e.stopPropagation();
      onRemove(option.value, e.currentTarget);
    },
    [onRemove, option.value]
  );

  return (
    <Chip
      label={option.label}
      icon={option.image}
      colorRole={(option.colorRole || undefined) as ColorRole | undefined}
      onRemove={removable ? handleRemove : undefined}
      removeLabel={removeLabel}
      handle={reorderable && (
        <Button
          label={handleProps?.['aria-label']}
          image={ICON_HANDLE}
          display="icon-only"
          appearance="ghost"
          small
          className="tl-select__drag-handle"
          onClick={(e) => e.stopPropagation()}
          {...handleProps}
        />
      )}
      dragSource={itemProps}
      data-tl-state={dragState}
      {...{ [VALUE_CHIP_ATTR]: true }}
      {...optionTooltipProps(option)}
    />
  );
}

/**
 * Renders a single option row in the dropdown, with match highlighting.
 *
 * <p>The chosen option of a single select and a marked option of a multi select are
 * `aria-selected="true"` and carry a check mark at the end of the row; all other rows are
 * `aria-selected="false"`. The keyboard position is independent of that:
 * `data-tl-state="highlighted"`, mirrored in the search field's `aria-activedescendant`. The match
 * takes the strong variant of the type style it stands in: the label style inside a pill, the body
 * style otherwise.</p>
 */
function OptionRow({
  option,
  selected,
  highlighted,
  searchTerm,
  onSelect,
  onHover,
  id,
}: {
  option: OptionDescriptor;
  selected: boolean;
  highlighted: boolean;
  searchTerm: string;
  onSelect: (value: string, gesture: MarkGesture | null) => void;
  onHover: (e: React.MouseEvent) => void;
  id: string;
}) {
  const handleClick = useCallback(
    (e: React.MouseEvent) => onSelect(option.value, markGestureOf(e)),
    [onSelect, option.value]
  );
  const labelContent = useMemo(() => {
    // The term the filter matches (filterOptions trims it): blanks around it mark nothing.
    const term = searchTerm.trim();
    if (!term) return option.label;
    const idx = option.label.toLowerCase().indexOf(term.toLowerCase());
    if (idx < 0) return option.label;
    const matchClass = option.colorRole ? 'tl-type-label-strong' : 'tl-type-body-strong';
    return (
      <>
        {option.label.substring(0, idx)}
        <span className={matchClass}>{option.label.substring(idx, idx + term.length)}</span>
        {option.label.substring(idx + term.length)}
      </>
    );
  }, [option.label, option.colorRole, searchTerm]);

  return (
    <div
      id={id}
      role="option"
      aria-selected={selected}
      data-tl-state={highlighted ? 'highlighted' : undefined}
      className="tl-select__option"
      onClick={handleClick}
      onMouseMove={onHover}
      {...optionTooltipProps(option)}
    >
      <OptionLabel option={option} label={labelContent} />
      {selected && <ThemeIcon encoded={ICON_CONFIRM} className="tl-icon-sm tl-select__option-check" />}
    </div>
  );
}

/**
 * Renders the entry of the list taking the typed text as the value of a field accepting free entry,
 * labelled with the text ("Use "xyz""). It is an option of the list like the others: reachable with
 * the arrow keys, highlighted as they are, and activated by a click or Enter.
 */
function EntryRow({
  label,
  highlighted,
  onActivate,
  onHover,
  id,
}: {
  label: string;
  highlighted: boolean;
  onActivate: () => void;
  onHover: (e: React.MouseEvent) => void;
  id: string;
}) {
  return (
    <div
      id={id}
      role="option"
      aria-selected={false}
      data-tl-state={highlighted ? 'highlighted' : undefined}
      className="tl-select__option"
      onClick={onActivate}
      onMouseMove={onHover}
    >
      <span>{label}</span>
    </div>
  );
}

// -- Main component --

/**
 * A select field whose options open in a searchable list below it.
 *
 * Design system: the field is `tl-field tl-select` with `role="combobox"`, its state carried as
 * attributes (see fieldStateAttrs), open as `aria-expanded`, switched off as `aria-disabled`. A
 * chosen value with a color role is the part `Chip` of that role; the values of a multi-valued field
 * are chips (part `Chip`), removable while the field is editable. The list floats in `tl-select__popup`, positioned from the field, its layer the design
 * system's. The focus stays on the field or the search field; the keyboard highlight is
 * `data-tl-state="highlighted"` on the option and `aria-activedescendant` on the search field. A
 * read-only field shows its values in `tl-select__values`. A disabled field renders the field as
 * an inactive one (`aria-disabled`, out of the tab order) that opens no list and offers neither the
 * clear button nor the removal and reordering of chips (see showsValueOnly).
 *
 * Every option of the list, every chip of a chosen value and the single chosen value offer the
 * explanation of their option as tooltip (see optionTooltipProps), which the server answers. The
 * list is portaled out of the field and names the field as the control it belongs to (see
 * anchoredOverlayOf), so that its options reach the field with their tooltips.
 *
 * The list of a single select holds all options, the chosen one checked; opening it puts the
 * keyboard highlight on the chosen option and scrolls it into view, like a native select, and
 * choosing the chosen option again just closes the list. The list of a multi select holds only the
 * options not chosen, the chosen ones being chips in the field. Opened with ArrowDown or ArrowUp, a
 * list without a chosen option starts the highlight on its first or its last option, so that the
 * key that opened the list already reaches an option.
 *
 * In the list of a multi select, options are marked and then taken together (see useListMarking).
 * Marking leaves the field's value as it is: a marked option stays in the list, `aria-selected` and
 * checked, and the listbox is `aria-multiselectable`. Ctrl or Cmd + click toggles the mark of an
 * option, keeping the list open and the search; Shift + click marks the listed options from the
 * anchor - the option toggled last or where the last range started, else the highlighted one - to
 * the clicked one. The arrow keys, PageUp, PageDown, Home and End move the highlight only (see
 * moveListCursor: it stops at the first and the last option, and Home and End stay with the text of
 * a field accepting free entry); with Shift they mark the range from where the highlight stood when
 * Shift was first pressed to where it is, and going back unmarks what that range had marked. The
 * pointer takes the highlight when it is moved, not when the list scrolls under it (see
 * usePointerMoved). Ctrl + Space toggles the mark of the highlighted option, and so does Space
 * alone in a list without a search field while no type-ahead is going on. The marks survive a change
 * of the search, so that the options of several searches are collected; a status line below the
 * list counts them, the ones filtered out included. Enter takes all marked options in the order of
 * the options with one change of the value, clears marks and search, and keeps the list open (a field
 * drawn as a button closes it); Escape
 * drops the marks, and only once there are none closes the list; leaving the list - a press
 * outside, Tab, a click on the field - takes them. A marked option the server no longer offers is
 * dropped. A plain click still takes just the clicked option, the marks staying; a field drawn as a
 * button closes its list instead (see below). A single select
 * marks nothing: a click with a modifier chooses like a plain one.
 *
 * A multi select in little room (`compact`), in a table cell for instance, is a single line high:
 * the field shows the chosen values as one text ending with an ellipsis (see OptionValues), and the
 * chips stand at the top of the open list, where all of them can be removed and reordered.
 * Shift + Tab leads from the search field - without one, from the field - to the last chip, Tab
 * through the chips and back; leaving them otherwise closes the list, as Escape does.
 *
 * Where the server asks for no filter (`noFilter`), the open list has no search field: the focus
 * stays on the field, which then carries the `aria-activedescendant`, and the list is operated by
 * the keyboard alone. Besides the arrow keys, Enter and Escape, typing the beginning of a label moves
 * to the option it starts (type-ahead, see useTypeAhead); on the closed field, typing opens the list
 * and moves there.
 *
 * A field accepting free entry (`freeEntry`) also takes a text of the user's own, sent with
 * {@link CMD_ENTER_TEXT}; it always has the search field, whatever `noFilter` says, since the text
 * is typed there. While the trimmed text names no option and no chosen value (see labelMatches), the
 * list ends with an entry taking the text ("Use "xyz""), reached with the arrow keys like an option.
 * While searching, the highlight starts on the option the text names exactly, if any, and on no
 * option otherwise - a single option merely containing the text is not highlighted, so that Enter
 * does not replace the text by it. Enter takes the highlighted option, or the text if no option is
 * highlighted. Closing the list by leaving it - a press outside, Tab, a click on the field - takes a
 * non-blank text as well; Escape closes the list and drops the text. Once the text is taken, the
 * search is cleared; a single-valued field closes its list, a multi-valued one keeps it open for
 * the next entry. A text the server refuses (e.g. one that is no valid value, `rejectedText`) stays:
 * a single-valued field shows it in place of its value, a multi-valued one after its chips - in
 * little room in place of them -, and opening the list puts it into the search field for correction.
 * Leaving the emptied search field withdraws it.
 *
 * Grouped options (see optionBlocks) stand in the list under the headings of their groups: each
 * group a `tl-select__group` of role `group` named by its heading `tl-select__group-label`, which
 * is no option - the keyboard highlight, the type-ahead and the marks pass over it. The group of the
 * options belonging to no group comes last, its options without heading and without group element.
 * The search narrows the options and leaves out the heading of a group without a remaining option;
 * the entry taking a typed text follows all groups.
 * The chips of the chosen values stand group by group as well (valueBlocks), each group after its
 * heading `tl-select__values-heading` - heading and first chip in one unit that does not break
 * (ValuesLead) -, two groups separated by `tl-select__values-break`, as in the
 * read-only list; options and values name their groups in one list (`groups` of the state), so a chip
 * of an option just chosen stands in its group at once. In a field keeping the order the user gives,
 * a chip moves within its group only, by dragging and by Alt + arrow alike. The compact field shows
 * the values on one line in the same groups.
 *
 * In the shape `button` (`display`), the field is a button showing an icon (`buttonImage`, else the
 * icon for adding an entry), drawn by the part `Button` with the field's `label` as its accessible
 * name: as its tooltip beside the icon alone, or, where `buttonLabelShown` asks for it, as its text, like
 * a command button of a toolbar. The button announces the list (`aria-haspopup`, `aria-expanded`,
 * `aria-controls`) and names it by its label. It never shows the value: picking an option is the action
 * the button stands for, which the server carries out on the value, e.g. adding rows to a table.
 * The button opens the same list as the field, anchored at the button and as wide as its content
 * needs, at least the minimum width of a popover (`tl-popover`); filter, keyboard, marking and free
 * entry are those of the field, except that every choice closes the list and returns the focus to the
 * button: a plain click on an option - or Enter on the highlighted one - takes it together with the
 * marked options, Enter with marked options takes them, so that several objects are added in one go.
 * Backspace in the empty search removes nothing. A field that is not editable or disabled disables
 * the button.
 *
 * As the entry of a menu - the overflow menu of a toolbar without room for the button -, the button closes the menu
 * and opens the list at the button of the menu, which also takes the focus when the list closes (see
 * popupAnchorOf). The arrow keys on the entry move between the entries of the menu; the list always has its
 * search field, which has the focus the hidden entry cannot take.
 */
const TLDropdownSelect: React.FC<TLCellProps> = ({ controlId }) => {
  const state = useTLState<Partial<DropdownSelectStateJson>>();
  const labelProps = useFieldLabelProps(controlId, controlId);
  const offersReset = useFieldOffersReset(controlId);
  const sendCommand = useTLCommand();

  // Server state
  const { value, current, choose, add, move, rejectedText, enterText } = useChoiceValue();
  const multiSelect = state.multiSelect === true;
  const customOrder = state.customOrder === true;
  const disabled = state.disabled === true;
  const editable = state.editable !== false;
  const optionsLoaded = state.optionsLoaded === true;
  const allOptions = (state.options ?? []) as OptionDescriptor[];
  const emptyOptionLabel = state.emptyOptionLabel ?? '';
  const freeEntry = state.freeEntry === true;
  // A button that opens the list instead of a field showing the value.
  const buttonDisplay = state.display === 'button';
  // The field, or the button opening the list.
  const containerRef = useRef<HTMLElement | null>(null);
  // Where the list stands and the focus returns to: the button of the menu for an entry of a menu.
  const anchor = () => containerRef.current && popupAnchorOf(containerRef.current);
  const inMenu = useButtonDefaults().appearance === 'menu-item';
  // The text of a free entry is typed into the search field, so free entry always has one; so has the list opened from
  // a menu, whose hidden entry cannot have the focus.
  const noFilter = state.noFilter === true && !freeEntry && !inMenu;

  // Drag-and-drop is enabled only for custom-order multi-select editable fields
  const dragEnabled = customOrder && multiSelect && !disabled && editable && !buttonDisplay;

  // In little room the chips of the chosen values stand in the open list instead of the field.
  const chipsInList = multiSelect && state.compact === true && value.length > 0 && !buttonDisplay;

  // I18N for client-side labels
  const i18n = useI18N({
    'js.dropdownSelect.nothingFound': 'Nothing found',
    'js.dropdownSelect.filterPlaceholder': 'Filter\u2026',
    'js.dropdownSelect.filterLabel': 'Filter options',
    'js.dropdownSelect.clear': 'Clear selection',
    'js.dropdownSelect.removeChip': 'Remove {0}',
    'js.dropdownSelect.loading': 'Loading\u2026',
    'js.dropdownSelect.error': 'Failed to load options. Retry',
    'js.dropdownSelect.useText': 'Use "{0}"',
    'js.dropdownSelect.marked': '{0} marked',
  });

  const nothingFoundLabel = i18n['js.dropdownSelect.nothingFound'];
  const Button = usePart('Button');
  const TextInput = usePart('TextInput');
  const ProgressBar = usePart('ProgressBar');
  const buttonPresentation = useButtonPresentation({
    image: state.buttonImage || ICON_ADD,
    displayMode: state.buttonLabelShown === true ? 'icon-label' : 'icon-only',
  });

  /** Format remove-chip label by replacing {0} with the option label. */
  const removeChipLabel = useCallback(
    (label: string) => i18n['js.dropdownSelect.removeChip'].replace('{0}', label),
    [i18n]
  );

  // Local state
  const [isOpen, setIsOpen] = useState(false);
  const [searchTerm, setSearchTerm] = useState('');
  const [highlightedIndex, setHighlightedIndex] = useState(-1);
  // The pointer takes the highlight only when it is moved itself, not when the list scrolls under it.
  const pointerMoved = usePointerMoved();
  const [loadError, setLoadError] = useState(false);

  // Refs
  const searchRef = useRef<HTMLInputElement>(null);
  const dropdownRef = useRef<HTMLDivElement>(null);
  const listChipsRef = useRef<HTMLDivElement>(null);
  /** Whether the user has typed into the search field since it was filled or cleared by the field. */
  const typedRef = useRef(false);
  /**
   * The arrow key that opened the list, until the list has its options: the highlight then starts
   * on the first option (ArrowDown) or on the last one (ArrowUp), see the highlight a list starts with.
   */
  const openedByArrowRef = useRef<'ArrowDown' | 'ArrowUp' | null>(null);

  // Type-ahead in a list without a search field. A prefix typed before the options have arrived
  // waits for them in pendingPrefixRef.
  const typeAhead = useTypeAhead();
  const pendingPrefixRef = useRef<string | null>(null);

  /** Fills the search field with the given text, which is nothing the user has typed. */
  const presetSearch = useCallback((text: string) => {
    typedRef.current = false;
    setSearchTerm(text);
  }, []);

  const handleSearch = useCallback((text: string) => {
    typedRef.current = true;
    setSearchTerm(text);
  }, []);

  /** Takes the typed text of a free entry when the user leaves the open list. */
  const takeTextOnLeave = useCallback(() => {
    if (freeEntry && typedRef.current) enterText(searchTerm);
  }, [freeEntry, enterText, searchTerm]);

  // A refused text is put into the search field when the list is opened, and when the refusal arrives
  // while the list of a multi-valued field is still open.
  useEffect(() => {
    if (isOpen && rejectedText !== null && !typedRef.current) presetSearch(rejectedText);
  }, [isOpen, rejectedText, presetSearch]);

  // Derived: selected value IDs for fast lookup
  const selectedIds = useMemo(
    () => new Set(value.map((v) => v.value)),
    [value]
  );

  // Derived: the options of the list, narrowed by the search (filterOptions, shared with the column
  // selection). A single select lists all options, a multi select only those not chosen.
  const filteredOptions = useMemo(
    () => filterOptions(multiSelect ? allOptions.filter((o) => !selectedIds.has(o.value)) : allOptions, searchTerm),
    [allOptions, multiSelect, selectedIds, searchTerm]
  );

  // The marks of the options of a multi select, kept by option value across searches. Only an open,
  // editable list marks; a single select never does.
  const markable = multiSelect && !disabled && editable;
  const listedKeys = useMemo(() => filteredOptions.map((o) => o.value), [filteredOptions]);

  // The listed options in the blocks of their groups, null where the options are not grouped. A
  // group without a listed option has no block, so the search hides its heading with its options.
  const optionGroups = useMemo(() => optionBlocks(filteredOptions, state.groups), [filteredOptions, state.groups]);
  const marking = useListMarking(listedKeys);

  // Derived: the text a free entry takes, and whether the list offers the entry taking it - not for a
  // text naming an option or a chosen value, which the server would choose instead.
  const entryText = freeEntry ? searchTerm.trim() : '';
  const offerEntry = entryText !== '' && optionsLoaded
    && !allOptions.some((o) => labelMatches(o, entryText))
    && !value.some((v) => labelMatches(v, entryText));
  // The entry taking the text follows the options; the keyboard moves through both.
  const entryIndex = filteredOptions.length;
  const rowCount = filteredOptions.length + (offerEntry ? 1 : 0);

  // Derived: the position of the chosen option of a single select in the list, -1 if not listed.
  const chosenIndex = useMemo(
    () => (multiSelect ? -1 : filteredOptions.findIndex((o) => selectedIds.has(o.value))),
    [multiSelect, filteredOptions, selectedIds]
  );

  // The highlight a list starts with: while searching, the single result if there is exactly one -
  // with free entry only the option the text names exactly, so that Enter takes a text that merely
  // occurs in a label as the text; otherwise the chosen option of a single select (none in a multi
  // select). Opened by an arrow key, the list starts on the chosen option, else on its first option
  // (ArrowDown) or its last one (ArrowUp), like a native select. Set on opening, once the options are
  // there, and whenever the search changes.
  const exactIndex = useMemo(
    () => (freeEntry ? filteredOptions.findIndex((o) => labelMatches(o, searchTerm)) : -1),
    [freeEntry, filteredOptions, searchTerm]
  );
  useEffect(() => {
    if (searchTerm) {
      if (freeEntry) {
        setHighlightedIndex(exactIndex);
      } else {
        setHighlightedIndex(filteredOptions.length === 1 ? 0 : -1);
      }
    } else {
      const arrow = openedByArrowRef.current;
      if (arrow && isOpen && filteredOptions.length > 0) {
        openedByArrowRef.current = null;
        setHighlightedIndex(chosenIndex >= 0 ? chosenIndex : arrow === 'ArrowDown' ? 0 : filteredOptions.length - 1);
      } else {
        setHighlightedIndex(chosenIndex);
      }
    }
  }, [isOpen, filteredOptions.length, searchTerm, chosenIndex, freeEntry, exactIndex]);

  // A prefix typed while the options were loading moves to its option once they are there.
  useEffect(() => {
    const prefix = pendingPrefixRef.current;
    if (prefix === null || !isOpen || !optionsLoaded) return;
    pendingPrefixRef.current = null;
    const match = findTypeAheadMatch(filteredOptions.map((o) => o.label), prefix, -1);
    if (match >= 0) setHighlightedIndex(match);
  }, [isOpen, optionsLoaded, filteredOptions]);

  // Focus search input when dropdown is open and options are loaded (with free entry at once, its
  // search field being there while the options load).
  // Re-runs on value changes to restore focus after SSE state updates; a focus within the chips of
  // the list stays there, e.g. on the handle of a chip just moved.
  useEffect(() => {
    if (listChipsRef.current?.contains(document.activeElement)) return;
    if (isOpen && (optionsLoaded || freeEntry) && searchRef.current) {
      searchRef.current.focus();
    }
  }, [isOpen, optionsLoaded, freeEntry, value]);

  // A chip vanishes with its focused remove button: the focus goes to the neighbour (same place, else
  // the one before), see chipFocusTargets; without any to the field.
  const noteRemoval = useFocusAfterRemove(
    value,
    () => chipFocusTargets(chipsInList ? listChipsRef.current : containerRef.current, VALUE_CHIP_ATTR),
    () => containerRef.current,
  );

  /**
   * Takes the marked options together with the chosen ones, with one change of the value: in the
   * order of all options, those no longer offered or already chosen left out. Drops the marks.
   */
  const takeMarked = useCallback(() => {
    add(allOptions.filter((o) => marking.isMarked(o.value)));
    marking.clear();
  }, [allOptions, marking, add]);

  /** Takes what the user leaves the open list with: the marked options, then the typed text of a free entry. */
  const takeOnLeave = useCallback(() => {
    takeMarked();
    takeTextOnLeave();
  }, [takeMarked, takeTextOnLeave]);

  // Close the dropdown on a press outside the control and its (portalled) list, taking the marked
  // options and the text of a free entry.
  useCloseOnOutsidePress(isOpen, [containerRef, dropdownRef], () => {
    takeOnLeave();
    setIsOpen(false);
    presetSearch('');
  });

  // The popup is placed at the field, or the anchor of the button, by the one popover placement (flipped, shifted,
  // following scroll and resize); its width is the field's.
  const { setFloating, style: popoverStyle } = usePopover({ open: isOpen, anchor: anchor() });
  const popupRef = useMergeRefs<HTMLDivElement>([dropdownRef, setFloating]);

  // -- Handlers --

  const openDropdown = useCallback(() => {
    if (disabled || !editable) return;
    openedByArrowRef.current = null;
    setIsOpen(true);
    presetSearch('');
    setHighlightedIndex(-1);
    setLoadError(false);
    marking.clear();
  }, [disabled, editable, presetSearch, marking]);

  // The open list asks for its options while it has none: on opening, and when the server drops
  // them while the list stands open (after a free entry, whose value the options then include).
  useEffect(() => {
    if (!isOpen || optionsLoaded) return;
    // The list shows a loading state of its own until the options arrive.
    sendCommand('loadOptions', {}, BACKGROUND_COMMAND).catch(() => setLoadError(true));
  }, [isOpen, optionsLoaded, sendCommand]);

  const closeDropdown = useCallback(() => {
    openedByArrowRef.current = null;
    setIsOpen(false);
    presetSearch('');
    setHighlightedIndex(-1);
    marking.clear();
    anchor()?.focus();
  }, [presetSearch, marking]);

  // Opened from a menu, the list has the focus only once its search field has it, with the options: Escape closes it
  // before that as well.
  useStandaloneKeyboardScope(isOpen && inMenu, { ESCAPE: closeDropdown });

  const selectOption = useCallback(
    (optionValue: string) => {
      const opt = allOptions.find((o) => o.value === optionValue);
      if (!opt) return;
      if (multiSelect) {
        if (buttonDisplay) {
          // The button is a command: the click takes the option, with the marked ones, and is done.
          add(allOptions.filter((o) => o.value === optionValue || marking.isMarked(o.value)));
          closeDropdown();
          return;
        }
        choose([...current(), opt]);
        // The option is chosen now; the other marks stay.
        marking.retain((key) => key !== optionValue);
        presetSearch('');
        setHighlightedIndex(-1);
        return;
      }
      // The chosen option replaces a refused text, too.
      if (current()[0]?.value !== optionValue || rejectedText !== null) {
        choose([opt]);
      }
      closeDropdown();
    },
    [buttonDisplay, multiSelect, allOptions, add, choose, current, marking, closeDropdown, presetSearch, rejectedText]
  );

  /**
   * A click on an option: with Ctrl or Cmd it toggles the option's mark, with Shift it marks the range
   * up to the option, starting at the anchor, else at the highlighted option; otherwise, and always in
   * a single select, it chooses the option.
   */
  const handleOptionClick = useCallback(
    (optionValue: string, gesture: MarkGesture | null) => {
      if (markable && gesture !== null) {
        marking.click(optionValue, gesture, filteredOptions[highlightedIndex]?.value ?? null);
      } else {
        selectOption(optionValue);
      }
    },
    [markable, marking, filteredOptions, highlightedIndex, selectOption]
  );

  /**
   * Takes the marked options with Enter; the list stays open for the next search, as after choosing one option. The
   * list of a field drawn as a button closes, as after choosing one option there.
   */
  const takeMarkedAndContinue = useCallback(() => {
    takeMarked();
    if (buttonDisplay) {
      closeDropdown();
      return;
    }
    presetSearch('');
    setHighlightedIndex(-1);
  }, [takeMarked, buttonDisplay, closeDropdown, presetSearch]);

  /**
   * Takes the typed text as a free entry: a single-valued field and a field drawn as a button close
   * their list, a multi-valued one keeps it open for the next entry, with the search cleared.
   */
  const takeText = useCallback(() => {
    enterText(searchTerm);
    if (!multiSelect || buttonDisplay) {
      closeDropdown();
    } else {
      presetSearch('');
      setHighlightedIndex(-1);
    }
  }, [enterText, searchTerm, multiSelect, buttonDisplay, closeDropdown, presetSearch]);

  const removeOption = useCallback(
    (optionValue: string, removed: Element | null = null) => {
      noteRemoval(current().findIndex((v) => v.value === optionValue), removed);
      choose(current().filter((v) => v.value !== optionValue));
    },
    [choose, current, noteRemoval]
  );

  // A click anywhere on the field toggles the list. Clicks inside the list bubble up here as well,
  // since React propagates events through the portal; only clicks on the field itself count.
  const handleFieldClick = useCallback(
    (e: React.MouseEvent) => {
      if (!containerRef.current?.contains(e.target as Node)) return;
      if (isOpen) {
        takeOnLeave();
        closeDropdown();
      } else {
        openDropdown();
      }
    },
    [isOpen, openDropdown, closeDropdown, takeOnLeave]
  );

  const clearAll = useCallback(
    (e: React.MouseEvent) => {
      e.stopPropagation();
      choose([]);
      closeDropdown();
    },
    [choose, closeDropdown]
  );

  /** Leads to the place the given option is displayed at. */
  const goto = useCallback(
    (optionValue: string) => {
      sendCommand(CMD_GOTO, { [ARG_OPTION]: optionValue });
    },
    [sendCommand]
  );

  /**
   * Takes a typed character into the type-ahead prefix and moves to the option it starts, opening
   * the list first if it is closed.
   */
  const typeAheadKey = useCallback(
    (ch: string) => {
      const prefix = typeAhead.type(ch);
      if (!isOpen || !optionsLoaded) {
        pendingPrefixRef.current = prefix;
        if (!isOpen) openDropdown();
        return;
      }
      const match = findTypeAheadMatch(filteredOptions.map((o) => o.label), prefix, highlightedIndex);
      if (match >= 0) setHighlightedIndex(match);
    },
    [typeAhead, isOpen, optionsLoaded, openDropdown, filteredOptions, highlightedIndex]
  );

  const handleKeyDown = useCallback(
    (e: React.KeyboardEvent) => {
      // The keys of a composition in the filter choose in the list of the input method, not in this one.
      if (isCompositionKey(e.nativeEvent)) return;

      // A button within the field (chip remove, clear) takes its own keys; the button opening the list
      // is the field itself.
      const target = e.target as HTMLElement;
      const childButton = isButton(target) && target !== containerRef.current;

      if (noFilter && isTypeAheadKey(e, typeAhead.typing()) && !childButton) {
        e.preventDefault();
        e.stopPropagation();
        if (!disabled && editable) typeAheadKey(e.key);
        return;
      }

      if (!isOpen) {
        // The keys on the entry of a menu are the menu's.
        if (inMenu) return;
        if (e.key === 'ArrowDown' || e.key === 'ArrowUp' || e.key === 'Enter' || e.key === ' ') {
          // Let Enter/Space activate a focused child button (chip remove, clear); the button opening
          // the list opens it with its click.
          if (childButton || (buttonDisplay && (e.key === 'Enter' || e.key === ' '))) return;
          e.preventDefault();
          e.stopPropagation();
          openDropdown();
          openedByArrowRef.current = e.key === 'ArrowDown' || e.key === 'ArrowUp' ? e.key : null;
        }
        return;
      }

      // Home and End stay with the text of a field accepting free entry, where the text is the value.
      if (isListCursorKey(e.key) && !(freeEntry && (e.key === 'Home' || e.key === 'End'))) {
        e.preventDefault();
        e.stopPropagation();
        const list = dropdownRef.current?.querySelector<HTMLElement>('[role="listbox"]') ?? null;
        const pageSize = listPageSize(list, list?.querySelector<HTMLElement>('[role="option"]') ?? null);
        const next = moveListCursor(e.key, highlightedIndex, rowCount, pageSize);
        setHighlightedIndex(next);
        // The entry taking a typed text is no option and is never marked.
        marking.move(filteredOptions[highlightedIndex]?.value ?? null, filteredOptions[next]?.value ?? null,
          markable && e.shiftKey);
        return;
      }

      switch (e.key) {
        case ' ':
          // Ctrl + Space toggles the mark of the highlighted option; without a search field, where
          // Space types nothing, Space alone does (a Space within a type-ahead prefix is taken above).
          if (markable && (e.ctrlKey || (noFilter && !e.metaKey && !e.altKey))
            && highlightedIndex >= 0 && highlightedIndex < filteredOptions.length
            && !childButton) {
            e.preventDefault();
            e.stopPropagation();
            marking.toggle(filteredOptions[highlightedIndex].value);
          }
          break;
        case 'Enter':
          e.preventDefault();
          e.stopPropagation();
          if (markable && marking.count > 0) {
            takeMarkedAndContinue();
          } else if (highlightedIndex >= 0 && highlightedIndex < filteredOptions.length) {
            selectOption(filteredOptions[highlightedIndex].value);
          } else if (entryText !== '') {
            // The entry taking the text, or no option highlighted.
            takeText();
          }
          break;
        case 'Escape':
          e.preventDefault();
          e.stopPropagation();
          if (marking.count > 0) {
            marking.clear();
          } else {
            closeDropdown();
          }
          break;
        case 'Tab':
          if (e.shiftKey && chipsInList) {
            const targets = chipFocusTargets(listChipsRef.current, VALUE_CHIP_ATTR);
            if (targets.length > 0) {
              e.preventDefault();
              e.stopPropagation();
              targets[targets.length - 1].focus();
              break;
            }
          }
          takeOnLeave();
          closeDropdown();
          // Let Tab propagate naturally for focus management.
          break;
        case 'Backspace':
          // The chosen objects of a field drawn as a button are not shown in it: nothing to remove.
          if (searchTerm === '' && multiSelect && value.length > 0 && !buttonDisplay) {
            removeOption(value[value.length - 1].value);
          }
          break;
      }
    },
    [
      noFilter,
      freeEntry,
      inMenu,
      buttonDisplay,
      typeAhead,
      disabled,
      editable,
      typeAheadKey,
      isOpen,
      openDropdown,
      closeDropdown,
      filteredOptions,
      rowCount,
      highlightedIndex,
      selectOption,
      entryText,
      takeText,
      takeOnLeave,
      markable,
      marking,
      takeMarkedAndContinue,
      searchTerm,
      multiSelect,
      value,
      removeOption,
      chipsInList,
      buttonDisplay,
    ]
  );

  /**
   * The keys in the chips standing in the list: Escape drops the marks, or closes the list if there
   * are none; Tab where it leads out of the list takes the marked options and closes the list, which
   * then moves on from the field.
   */
  const handleListChipsKeyDown = useCallback(
    (e: React.KeyboardEvent<HTMLElement>) => {
      if (e.key === 'Escape') {
        e.preventDefault();
        e.stopPropagation();
        if (marking.count > 0) {
          marking.clear();
        } else {
          closeDropdown();
        }
      } else if (e.key === 'Tab') {
        const buttons = e.currentTarget.querySelectorAll('button');
        const leaves = e.shiftKey
          ? e.target === buttons[0]
          : e.target === buttons[buttons.length - 1] && searchRef.current === null;
        if (leaves) {
          takeOnLeave();
          closeDropdown();
        }
      }
    },
    [marking, closeDropdown, takeOnLeave]
  );

  const handleRetry = useCallback(
    async (e: React.MouseEvent) => {
      e.preventDefault();
      setLoadError(false);
      try {
        await sendCommand('loadOptions', {}, BACKGROUND_COMMAND);
      } catch {
        setLoadError(true);
      }
    },
    [sendCommand]
  );

  // -- Reordering the chips: the common gesture (useListReorder), along the row of chips --

  // Where the options are grouped, the chips stand group by group (valueBlocks): the reordering
  // addresses a chip by its position among the shown chips (chipOrder maps it to its position in the
  // value) and moves it within its group only.
  const chipBlocks = useMemo(() => (multiSelect ? valueBlocks(value, state.groups) : null), [multiSelect, value, state.groups]);
  const chipOrder = useMemo(
    () => (chipBlocks ? chipBlocks.flatMap((block) => block.entries.map((entry) => entry.index)) : null),
    [chipBlocks]
  );
  const chipGroup = useMemo(
    () => (chipBlocks ? chipBlocks.flatMap((block) => block.entries.map(() => block.group)) : null),
    [chipBlocks]
  );
  /** The position in the value of the chip shown at the given position. */
  const valueIndex = (shown: number) => (chipOrder ? chipOrder[shown] : shown);

  /**
   * Moves the chip shown at position `from` to the shown position `to`, within its group: in the value
   * it moves right before or after the chip it is moved over, the order of the chips of other groups
   * being of no concern for the group.
   */
  const moveChip = useCallback((from: number, to: number) => {
    if (!chipOrder) {
      move(from, to);
      return;
    }
    const source = chipOrder[from];
    const target = chipOrder[to];
    if (from === to || source === target) return;
    // Forward, the chip lands after the one moved over, backward before it.
    const after = to > from;
    const position = after ? (source < target ? target : target + 1) : (source < target ? target - 1 : target);
    move(source, position);
  }, [chipOrder, move]);

  // The chips are keyed by value: after Alt + arrow the focus stays on the handle of the moved chip.
  const reorder = useListReorder({
    axis: 'horizontal',
    wraps: true,
    onMove: moveChip,
    enabled: dragEnabled,
    count: value.length,
    accepts: chipGroup ? (from, to) => chipGroup[from] === chipGroup[to] : undefined,
    labelOf: (i) => value[valueIndex(i)]?.label ?? '',
    keyOf: (i) => value[valueIndex(i)]?.value ?? String(i),
  });

  // Scroll highlighted option into view
  useEffect(() => {
    if (highlightedIndex < 0 || !dropdownRef.current) return;
    const optionEl = dropdownRef.current.querySelector(
      `[id="${controlId}-opt-${highlightedIndex}"]`
    );
    if (optionEl) {
      // The first option of a group brings the heading of the group along.
      const heading = optionEl.previousElementSibling;
      if (heading?.classList.contains('tl-select__group-label')) heading.scrollIntoView({ block: 'nearest' });
      optionEl.scrollIntoView({ block: 'nearest' });
    }
  }, [highlightedIndex, controlId]);

  // -- Read-only rendering: an empty selection renders nothing (the "empty option" label is an edit
  // affordance and would mislead in a read-only display) --

  if (!buttonDisplay && showsValueOnly(state)) {
    return <OptionValues id={controlId} className={rootClassName(state)} value={value} groups={state.groups} onGoto={goto} />;
  }

  // -- Editable or disabled rendering --

  const showClearButton = offersClearByModel(state, value.length > 0 || rejectedText !== null, offersReset);
  const listboxId = `${controlId}-listbox`;

  /** The chip of the given value, shown at the given position among the chips. */
  const renderChip = (v: OptionDescriptor, idx: number) => (
    <ValueChip
      key={v.value}
      option={v}
      removable={!disabled}
      onRemove={removeOption}
      removeLabel={removeChipLabel(v.label)}
      reorderable={dragEnabled}
      itemProps={dragEnabled ? reorder.itemProps(idx) : undefined}
      handleProps={dragEnabled ? reorder.handleProps(idx) : undefined}
      dragState={dragEnabled ? reorderState(reorder.itemState(idx)) : undefined}
    />
  );

  // Grouped, the chips of a group follow the heading of the group, as the values do in the read-only
  // list; heading, chips and break stay children of the row of chips, which wraps.
  let shownChips = 0;
  const chips = multiSelect && (chipBlocks
    ? chipBlocks.map((block, n) => (
      <React.Fragment key={block.group}>
        {n > 0 && <ValuesBreak />}
        {block.entries.map(({ option }, k) => (k === 0
          ? <ValuesLead key={option.value} label={block.label}>{renderChip(option, shownChips++)}</ValuesLead>
          : renderChip(option, shownChips++)))}
      </React.Fragment>
    ))
    : value.map(renderChip));

  /** The refused text of a free entry, as the field shows a single value. */
  const rejected = rejectedText === null ? null : (
    <span className="tl-select__value"><span className="tl-field-value__text">{rejectedText}</span></span>
  );

  // The position is usePopover's (see above); layer, surface and shadow are the design system's
  // (tl-popover), the inner layout is tl-select__popup's.
  /** Renders the option at the given position of the listed options. */
  const renderOption = (opt: OptionDescriptor, idx: number) => (
    <OptionRow
      key={opt.value}
      id={`${controlId}-opt-${idx}`}
      option={opt}
      selected={multiSelect ? marking.marked.has(opt.value) : selectedIds.has(opt.value)}
      highlighted={idx === highlightedIndex}
      searchTerm={searchTerm}
      onSelect={handleOptionClick}
      onHover={(e) => { if (pointerMoved(e)) setHighlightedIndex(idx); }}
    />
  );

  const dropdownContent = isOpen ? (
    <div
      ref={popupRef}
      className="tl-popover tl-select__popup"
      // A list opened from a button takes the width of its content, the button being no measure for it.
      style={buttonDisplay ? popoverStyle : { ...popoverStyle, width: containerRef.current?.getBoundingClientRect().width }}
      onMouseDown={keepFocus}
      {...anchoredOverlayOf(controlId)}
    >
      {/* The chosen values, where the field has no room for their chips; named like the field */}
      {chipsInList && (
        <div
          ref={listChipsRef}
          {...labelProps}
          role="group"
          className="tl-select__chosen"
          data-tl-axis="horizontal"
          onKeyDown={handleListChipsKeyDown}
          {...reorder.containerProps}
        >
          {chips}
        </div>
      )}

      {/* Search field - shown when options are loaded (with free entry at once), unless the field
          asks for none */}
      {!noFilter && (optionsLoaded || loadError || freeEntry) && (
        <div className="tl-select__search-group">
          <TextInput
            ref={searchRef}
            icon={ICON_SEARCH}
            value={searchTerm}
            onChange={handleSearch}
            onKeyDown={handleKeyDown}
            placeholder={i18n['js.dropdownSelect.filterPlaceholder']}
            // Named for what it does, not by the hint of its placeholder, which vanishes on typing.
            aria-label={i18n['js.dropdownSelect.filterLabel']}
            aria-activedescendant={
              highlightedIndex >= 0
                ? `${controlId}-opt-${highlightedIndex}`
                : undefined
            }
            aria-controls={listboxId}
          />
        </div>
      )}

      {/* Loading, error and empty states - a line of the popup, not an option of the list */}
      {!optionsLoaded && !loadError && (
        <div className="tl-status tl-type-body">
          <ProgressBar label={i18n['js.dropdownSelect.loading']} />
        </div>
      )}
      {loadError && (
        <div className="tl-status tl-type-body" role="alert">
          <Button
            label={i18n['js.dropdownSelect.error']}
            display="label-only"
            appearance="link"
            onClick={handleRetry}
          />
        </div>
      )}
      {optionsLoaded && filteredOptions.length === 0 && !offerEntry && (
        <div className="tl-status tl-type-body">
          {nothingFoundLabel}
        </div>
      )}

      {/* Option list, named by the field's label like the field itself, or by the button opening it */}
      <div
        id={listboxId}
        {...labelProps}
        aria-label={buttonDisplay && state.label ? state.label : undefined}
        role="listbox"
        aria-multiselectable={multiSelect || undefined}
        className="tl-select__list tl-type-body"
      >
        {optionsLoaded && (optionGroups
          ? optionGroups.map((block) => {
            const rows = block.entries.map(({ option, index }) => renderOption(option, index));
            if (!block.label) return <React.Fragment key={block.key}>{rows}</React.Fragment>;
            const headingId = `${controlId}-group-${block.key}`;
            return (
              <div key={block.key} role="group" aria-labelledby={headingId} className="tl-select__group">
                <div id={headingId} role="presentation" className="tl-select__group-label tl-type-label">
                  {block.label}
                </div>
                {rows}
              </div>
            );
          })
          : filteredOptions.map((opt, idx) => renderOption(opt, idx)))}
        {offerEntry && (
          <EntryRow
            id={`${controlId}-opt-${entryIndex}`}
            label={i18n['js.dropdownSelect.useText'].replace('{0}', entryText)}
            highlighted={highlightedIndex === entryIndex}
            onActivate={takeText}
            onHover={(e) => { if (pointerMoved(e)) setHighlightedIndex(entryIndex); }}
          />
        )}
      </div>

      {/* The number of marked options, the ones the search hides included - a line of the popup */}
      {marking.count > 0 && (
        <div className="tl-status tl-type-body" role="status" aria-live="polite">
          {i18n['js.dropdownSelect.marked'].replace('{0}', String(marking.count))}
        </div>
      )}
    </div>
  ) : null;

  if (buttonDisplay) {
    return (
      <>
        <Button
          ref={containerRef}
          id={controlId}
          label={state.label || undefined}
          image={state.buttonImage || ICON_ADD}
          display={buttonPresentation.display}
          appearance={buttonPresentation.appearance}
          small={state.compact === true}
          disabled={disabled || !editable}
          className={rootClassName(state) || undefined}
          {...labelProps}
          aria-haspopup="listbox"
          aria-expanded={isOpen}
          aria-controls={isOpen ? listboxId : undefined}
          aria-activedescendant={
            noFilter && isOpen && highlightedIndex >= 0 ? `${controlId}-opt-${highlightedIndex}` : undefined
          }
          onClick={handleFieldClick}
          onKeyDown={handleKeyDown}
        />
        {dropdownContent && createPortal(dropdownContent, document.body)}
      </>
    );
  }

  return (
    <>
      <div
        id={controlId}
        {...labelProps}
        ref={containerRef as React.RefObject<HTMLDivElement>}
        className={rootClassName(state, 'tl-field tl-select tl-type-body')}
        role="combobox"
        {...fieldStateAttrs(state)}
        aria-expanded={isOpen}
        aria-haspopup="listbox"
        aria-controls={isOpen ? listboxId : undefined}
        aria-activedescendant={
          noFilter && isOpen && highlightedIndex >= 0 ? `${controlId}-opt-${highlightedIndex}` : undefined
        }
        aria-disabled={disabled || undefined}
        tabIndex={disabled ? -1 : 0}
        onClick={handleFieldClick}
        onKeyDown={handleKeyDown}
      >
        {chipsInList && rejectedText === null ? <OptionValues value={value} groups={state.groups} singleLine /> : (
          <span className="tl-select__values" data-tl-axis={multiSelect ? 'horizontal' : undefined} {...reorder.containerProps}>
            {rejectedText !== null && (!multiSelect || chipsInList) ? rejected : value.length === 0 ? (
              rejected ?? <span className="tl-select__placeholder">{emptyOptionLabel}</span>
            ) : !multiSelect ? (
              // A single value is shown as it is. A chip sets one entry off from the next and
              // carries the button removing just that one; with a single value there is nothing to
              // set it off from, and removing it is what the clear button beside the arrow does. A
              // value with a color role is a pill of that role, as it is in the list, its text in
              // tl-pill__label; a value without one has its text in tl-field-value__text.
              <span className="tl-select__value" {...optionTooltipProps(value[0])}>
                <OptionLabel option={value[0]} labelClassName="tl-field-value__text" />
              </span>
            ) : <>{chips}{rejected}</>}
          </span>
        )}
        <span className="tl-select__controls">
          {showClearButton && (
            <ClearButton label={i18n['js.dropdownSelect.clear']} onClick={clearAll} />
          )}
          <span className="tl-select__arrow" aria-hidden="true">
            <ThemeIcon
              encoded={isOpen ? ICON_LIST_OPEN : ICON_LIST_CLOSED}
              className="tl-icon-sm"
            />
          </span>
        </span>
      </div>

      {dragEnabled && reorder.announcer}
      {dropdownContent && createPortal(dropdownContent, document.body)}
    </>
  );
};

export default TLDropdownSelect;
