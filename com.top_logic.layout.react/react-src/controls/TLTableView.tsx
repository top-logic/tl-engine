import { BACKGROUND_COMMAND, BACKGROUND_REPORT, React, isCommandKeyHeld, useTLState, useTLCommand, registerPendingFlush, unregisterPendingFlush, TLChild, useI18N, KeyboardScopeProvider, useKeyboardBinding, writeDragPayload, runningDrag, onDragEnd, afterDragImage, readDragPayload, dragKindAccepted, dragModes, DROP_MODE_ORDERED, flatZoneSplit, treeZoneSplit, dropItemAt, dropZoneAt, startPointerDrag, useFill, useFlowRegion, rootClassName, stateAttr, tokenPx, useTokenPx, useListReorder, reorderState, usePendingValue, usePopover, ThemeIcon, tooltipProps, TOOLTIP_WHEN_CLIPPED, createPortal, isEditorTarget, useFocusAfterRemove, usePart, StateBadge, ICON_SORT_ASC, ICON_SORT_DESC, ICON_FILTER, ICON_GROUP, ICON_SAVE, ICON_CONFIRM, ICON_CANCEL, ICON_TRANSFER, useDisplayClass, separatorMove, separatorStep, movedSize, isInteractiveTarget, isLinkTarget, isOperableTarget, FieldLabelContext, useTableViewPreferences, isCompositionKey, scrollingAncestor, useFocusEntry, useChoiceReplacesSelector, answeredEventsDelivered, nextFocusable } from 'tl-react-bridge';
import { ButtonDefaults, TLControlContext, isContextMenuKey, keyboardEntryProps, useMenuTarget, REPORTS_CONTEXT_MENU, MENU_TARGET_STATE } from 'tl-react-bridge';
import { FOCUSABLE_SELECTOR, editableInRow, focusTargetInRow, tabStopsInRow } from './tableRowFocus';
import type { FileDropPlace, TLCellProps, TLDropZone, TLRunningDrag } from 'tl-react-bridge';
import { DropHint, DROP_MARKER_STATE, NO_DRAG_IMAGE, useFileDrop } from 'tl-react-bridge';
import { fullCount as fullCountOf, fullIndex, shownColumns, shownCount } from './compactColumns';
import { fixedLayout } from './fixedColumns';
import type { HintAnchor, DropVerdict } from 'tl-react-bridge';
import { Menu, MenuItem } from 'tl-react-bridge';
import { SearchField } from './SearchField';
import { useKeepFocus } from './barFocus';
import { useRevealOnDisplay } from './revealSelected';
import { chipFocusTargets } from './chip/chipFocus';
import { TableViewButton } from './table/TableViewOptions';
import { FilterPresets } from './table/FilterPresets';

/**
 * Registers the table's keyboard row-navigation bindings into the enclosing (focus-gated) scope.
 * Rendered inside the table's {@link KeyboardScopeProvider} so the bindings only fire while the
 * table has focus. Navigation is resolved on the server (see {@code moveSelection}); the client
 * only sends the direction plus the Shift (extend) / Ctrl (move-cursor-only) modifiers. Where
 * choosing a row replaces the table by what the row shows, every key moves the cursor alone.
 */
const TableKeyBindings: React.FC<{
  isMulti: boolean;
  cursorIndex: number;
  onMove: (direction: string, extend: boolean, move: boolean) => void;
  onToggle: () => void;
  onSelectAll: () => void;
  onActivate: () => boolean;
  onExpand: (expanded: boolean) => void;
  onGrid: () => boolean;
  inEditor: () => boolean;
  /** Whether rows can be opened and closed (a tree, or grouped rows): the names of the left and right arrows. */
  expandable: boolean;
  /** Moves the cursor row one step; absent while the rows cannot be put into another order. */
  onMoveRow?: (direction: string) => void;
}> = ({ isMulti, cursorIndex, onMove, onToggle, onSelectAll, onActivate, onExpand, onGrid, inEditor, expandable, onMoveRow }) => {
  // The names of the keys in the overview of the keyboard shortcuts; a key that does nothing of its
  // own in this table (Shift and Ctrl in a single selection, or where every key moves the cursor
  // alone) is not listed.
  const choiceReplacesTable = useChoiceReplacesSelector();
  const i18n = useI18N(TABLE_KEY_I18N);
  const name = (key: keyof typeof TABLE_KEY_I18N, when = true) => () => (when ? i18n[key] : null);
  const multi = (key: keyof typeof TABLE_KEY_I18N) => name(key, isMulti);
  const multiMove = (key: keyof typeof TABLE_KEY_I18N) => name(key, isMulti && !choiceReplacesTable);
  // An editor in a cell - a text input, a dropdown, a checkbox, an editable text - keeps every key
  // it answers itself: the grid declines them, so the arrows move the caret or the option and Space
  // and Enter reach the editor.
  const move = (direction: string, extend: boolean, cursorOnly: boolean) => {
    if (inEditor()) {
      return false;
    }
    onMove(direction, extend && !choiceReplacesTable, cursorOnly || choiceReplacesTable);
    return true;
  };
  // Right opens the cursor row of a tree or group, left closes it - as in the tree. Where there is
  // nothing to open or close, the arrows scroll the body sideways (the focus is on the grid, not on
  // the scrolling body). Only while the grid itself has the focus: a dropdown, a checkbox, a chip or
  // a button in the table keeps its arrows.
  useKeyboardBinding('ArrowRight', () => { if (!onGrid()) { return false; } onExpand(true); return true; },
    name(KEY_EXPAND, expandable));
  useKeyboardBinding('ArrowLeft', () => { if (!onGrid()) { return false; } onExpand(false); return true; },
    name(KEY_COLLAPSE, expandable));
  useKeyboardBinding('ArrowUp', () => move(DIR_UP, false, false), name(KEY_ROW_UP));
  useKeyboardBinding('ArrowDown', () => move(DIR_DOWN, false, false), name(KEY_ROW_DOWN));
  useKeyboardBinding('Home', () => move('home', false, false), name(KEY_ROW_FIRST));
  useKeyboardBinding('End', () => move('end', false, false), name(KEY_ROW_LAST));
  useKeyboardBinding('PageUp', () => move('pageUp', false, false), name(KEY_PAGE_UP));
  useKeyboardBinding('PageDown', () => move('pageDown', false, false), name(KEY_PAGE_DOWN));
  // Shift extends the range (multi only); in single selection it behaves like a plain move.
  useKeyboardBinding('Shift+ArrowUp', () => move(DIR_UP, isMulti, false), multiMove(KEY_EXTEND));
  useKeyboardBinding('Shift+ArrowDown', () => move(DIR_DOWN, isMulti, false), multiMove(KEY_EXTEND));
  useKeyboardBinding('Shift+Home', () => move('home', isMulti, false), multiMove(KEY_EXTEND));
  useKeyboardBinding('Shift+End', () => move('end', isMulti, false), multiMove(KEY_EXTEND));
  useKeyboardBinding('Shift+PageUp', () => move('pageUp', isMulti, false), multiMove(KEY_EXTEND));
  useKeyboardBinding('Shift+PageDown', () => move('pageDown', isMulti, false), multiMove(KEY_EXTEND));
  // Ctrl moves the focus cursor without changing the selection (multi only).
  useKeyboardBinding('Ctrl+ArrowUp', () => move(DIR_UP, false, isMulti), multiMove(KEY_CURSOR));
  useKeyboardBinding('Ctrl+ArrowDown', () => move(DIR_DOWN, false, isMulti), multiMove(KEY_CURSOR));
  // Space toggles the cursor row - on the grid only: on a button or a checkbox in the table it is
  // that control's. Ctrl+A selects all (multi only).
  useKeyboardBinding('Space', () => { if (cursorIndex < 0 || !onGrid()) { return false; } onToggle(); return true; },
    name(KEY_TOGGLE, cursorIndex >= 0));
  useKeyboardBinding('Ctrl+A', () => { if (!isMulti || inEditor()) { return false; } onSelectAll(); return true; },
    multi(KEY_SELECT_ALL));
  // Alt+ArrowUp / Alt+ArrowDown move the cursor row before the row above or behind the row below,
  // as dragging it there does - in a table whose rows are dragged into another order, and on the
  // grid only, like the arrows of a reorderable list.
  const moveRow = (direction: string) => {
    if (!onMoveRow || cursorIndex < 0 || !onGrid()) {
      return false;
    }
    onMoveRow(direction);
    return true;
  };
  useKeyboardBinding('Alt+ArrowUp', () => moveRow(DIR_UP), name(KEY_MOVE_ROW, onMoveRow !== undefined));
  useKeyboardBinding('Alt+ArrowDown', () => moveRow(DIR_DOWN), name(KEY_MOVE_ROW, onMoveRow !== undefined));
  // Enter opens the cursor row; it declines when there is nothing to open, so the gesture falls
  // through to an enclosing scope (a dialog's default button).
  useKeyboardBinding('Enter', () => !inEditor() && onActivate(), name(KEY_OPEN, cursorIndex >= 0));
  return null;
};

/** Key of the name of the right arrow in a table whose rows open, also the label of the button opening a row. */
const KEY_EXPAND = 'js.treeView.expand';

/** Key of the name of the left arrow in a table whose rows close, also the label of the button closing a row. */
const KEY_COLLAPSE = 'js.treeView.collapse';

/** Key of the name of Ctrl+A in a table, also the label of the checkbox selecting all rows. */
const KEY_SELECT_ALL = 'js.table.selectAll';

/** Key of the name of the key moving to the previous row in the overview of the keyboard shortcuts. */
const KEY_ROW_UP = 'js.table.key.up';

/** Key of the name of the key moving to the next row in the overview of the keyboard shortcuts. */
const KEY_ROW_DOWN = 'js.table.key.down';

/** Key of the name of the key moving to the first row in the overview of the keyboard shortcuts. */
const KEY_ROW_FIRST = 'js.table.key.first';

/** Key of the name of the key moving to the last row in the overview of the keyboard shortcuts. */
const KEY_ROW_LAST = 'js.table.key.last';

/** Key of the name of the key moving one page up in the overview of the keyboard shortcuts. */
const KEY_PAGE_UP = 'js.table.key.pageUp';

/** Key of the name of the key moving one page down in the overview of the keyboard shortcuts. */
const KEY_PAGE_DOWN = 'js.table.key.pageDown';

/** Key of the name of the keys extending the selection in the overview of the keyboard shortcuts. */
const KEY_EXTEND = 'js.table.key.extend';

/** Key of the name of the keys moving the cursor without selecting in the overview of the keyboard shortcuts. */
const KEY_CURSOR = 'js.table.key.cursor';

/** Key of the name of the key selecting or deselecting the cursor row in the overview of the keyboard shortcuts. */
const KEY_TOGGLE = 'js.table.key.toggle';

/** Key of the name of the key opening the cursor row in the overview of the keyboard shortcuts. */
const KEY_OPEN = 'js.table.key.open';

/** Key of the name of the keys moving the cursor row up or down in the overview of the keyboard shortcuts. */
const KEY_MOVE_ROW = 'js.table.key.moveRow';

/** The names of the keys of a table ({@link TableKeyBindings}) in the overview of the keyboard shortcuts. */
const TABLE_KEY_I18N = {
  [KEY_EXPAND]: 'Expand',
  [KEY_COLLAPSE]: 'Collapse',
  [KEY_SELECT_ALL]: 'Select all rows',
  [KEY_ROW_UP]: 'Previous row',
  [KEY_ROW_DOWN]: 'Next row',
  [KEY_ROW_FIRST]: 'First row',
  [KEY_ROW_LAST]: 'Last row',
  [KEY_PAGE_UP]: 'One page up',
  [KEY_PAGE_DOWN]: 'One page down',
  [KEY_EXTEND]: 'Extend the selection',
  [KEY_CURSOR]: 'Move without selecting',
  [KEY_TOGGLE]: 'Select or deselect the row',
  [KEY_OPEN]: 'Open the row',
  [KEY_MOVE_ROW]: 'Move the row',
};

/** Key of the name of the table in the overview of the keyboard shortcuts. */
const KEY_TABLE_LABEL = 'js.table.label';

const I18N_KEYS = {
  [KEY_TABLE_LABEL]: 'Table',
  [KEY_SELECT_ALL]: 'Select all rows',
  'js.table.selectRow': 'Select this row',
  'js.table.empty': 'No entries',
  'js.table.rows': 'Rows of the table',
  [KEY_EXPAND]: 'Expand',
  [KEY_COLLAPSE]: 'Collapse',
  'js.table.freezeUpTo': 'Freeze up to here',
  'js.table.columnMovedLocked': '{0}, frozen, position {1} of {2}',
  'js.table.columnMovedMovable': '{0}, movable, position {1} of {2}',
  'js.reorder.moved': '{0}, position {1} of {2}',
  'js.table.unfreezeAll': 'Unfreeze all',
  'js.table.groupBy': 'Group by this column',
  'js.table.groupByAlso': 'Additionally group by this column',
  'js.table.ungroupColumn': 'Remove grouping by this column',
  'js.table.unsortColumn': 'Remove sorting by this column',
  'js.table.ungroup': 'Remove grouping',
  'js.table.fitColumn': 'Fit width to content',
  'js.table.grouped': 'The rows are grouped by this column',
  'js.table.groupedLevel': 'The rows are grouped by this column, level {0}',
  'js.table.sortPriority': 'Sort priority',
  'js.table.freezeSplitter': 'Drag to choose the columns that stay in place while scrolling',
  'js.table.filter': 'Filter',
  'js.table.filterActive': 'Filter (active)',
  'js.table.columnWidth': 'Change the width of {0}',
  'js.table.search': 'Search',
  'js.table.searchHint': 'Search the displayed columns',
  'js.table.clearPreset': '{0} – show all rows again',
  'js.table.saveFilter': 'Save this filter',
  'js.table.filterName': 'Filter name',
  'js.table.deleteFilter': 'Delete this filter',
  'js.table.morePresets': '+ {0} more',
  'js.table.cancelSave': 'Do not save',
  'js.table.transferValue': 'Transfer the value to the selected rows ({0})',
  'js.table.transferNoTargets': 'Select the rows to transfer the value to',
};

/**
 * Debounce for sending a typed search term: long enough to coalesce a burst of keystrokes into one
 * round-trip, short enough that the rows follow the typing. Enter sends the term at once.
 */
const SEARCH_DEBOUNCE_MS = 300;

/**
 * How long a mounted table waits for its body to be able to scroll back to the window it showed
 * last. The containers fill within a few renders; a body that still cannot scroll that far then has
 * a shorter scroll range than before.
 */
const RESTORE_TIMEOUT_MS = 1000;

/**
 * Whether the key event ends the edit of a row: a plain Enter or Escape that no input method
 * composes and nothing handled before.
 */
export function rowEditKey(e: React.KeyboardEvent): boolean {
  return (e.key === 'Enter' || e.key === 'Escape') && !e.defaultPrevented && !isCompositionKey(e.nativeEvent)
    && !e.shiftKey && !e.ctrlKey && !e.altKey && !e.metaKey;
}

/**
 * Whether the given table body is bounded by its container, so that its height is a viewport onto
 * the rows rather than the height of all of them.
 *
 * A body that cannot scroll and is taller than the browser window is as high as its canvas: no
 * container of the page bounds it - it is placed in a content-sized container, or the containers
 * fill only a render later (fill.ts) - and a scroller around it scrolls its rows instead (see
 * visiblePart). A body that cannot scroll but fits into the window shows all rows of a short table,
 * which is a viewport as well.
 */
function isBoundedBody(body: HTMLElement): boolean {
  return body.scrollHeight > body.clientHeight || body.clientHeight <= window.innerHeight;
}

/**
 * The part of the rows the given table body shows, as offsets from the top of its rows; null when
 * it shows none - it is hidden or scrolled out of sight.
 *
 * A bounded body (see isBoundedBody) shows what its own scroll position brings into it. A body that
 * is as high as all its rows shows the part that lies within its nearest scrolling ancestor and the
 * browser window.
 */
function visiblePart(body: HTMLElement): { top: number; bottom: number } | null {
  if (body.clientHeight === 0) {
    return null;
  }
  if (isBoundedBody(body)) {
    return { top: body.scrollTop, bottom: body.scrollTop + body.clientHeight };
  }
  const rect = body.getBoundingClientRect();
  const origin = rect.top + body.clientTop;
  let top = Math.max(origin, 0);
  let bottom = Math.min(origin + body.clientHeight, window.innerHeight);
  const scroller = scrollingAncestor(body);
  if (scroller) {
    const scrollerTop = scroller.getBoundingClientRect().top + scroller.clientTop;
    top = Math.max(top, scrollerTop);
    bottom = Math.min(bottom, scrollerTop + scroller.clientHeight);
  }
  return bottom > top ? { top: top - origin, bottom: bottom - origin } : null;
}

/** Focuses an element of a cell as Tab does, which selects the text of an input. */
function focusReached(element: HTMLElement, reveal: boolean): void {
  if (reveal) {
    element.closest('[data-row][data-col]')?.scrollIntoView({ block: 'nearest', inline: 'nearest' });
  }
  element.focus({ preventScroll: true });
  if (element instanceof HTMLInputElement) {
    element.select();
  }
}

interface ColumnState {
  name: string;
  label: string;
  width: number;
  sortable: boolean;
  sortDirection?: 'asc' | 'desc';
  sortPriority?: number;
  filterable?: boolean;
  filterActive?: boolean;
  groupable?: boolean;
  /**
   * Whether the column keeps its place at the end of the table: rendered behind all others, fixed
   * to the right edge while the table scrolls, and beyond the user's arrangement - it can neither
   * be moved, hidden, frozen nor resized.
   */
  pinnedEnd?: boolean;
  /**
   * Whether the user may move the column in the header (drag, Alt + arrow): `false` for a pinned column and for
   * one that is not part of the arrangement, such as the detail column of a form row table. Absent: as long as
   * the column is not pinned.
   */
  reorderable?: boolean;
  /**
   * Whether the column requires a value in the cells the user edits: its heading shows the
   * required mark. Absent for a column that does not.
   */
  required?: boolean;
  /**
   * CSS class put on every cell of the column, its heading included: how the column presents its
   * cells, e.g. a column holding a button instead of text.
   */
  cssClass?: string;
  /**
   * CSS class put on the heading of the column only, not on its data cells: the application's own
   * styling hook for the heading. Absent for none.
   */
  headerClass?: string;
  /**
   * Color role the heading of the column is tinted in, put on the heading as `data-tl-role`; the design
   * system draws it. Absent for none. Independent of {@link headerClass}.
   */
  headerRole?: string;
  /**
   * What the column's label says about itself over and above its text, offered on the heading.
   * Absent for a label that describes itself.
   */
  tooltip?: string;
  /**
   * {@code true} for a column the table leaves out while the window is compact, on a phone; absent
   * for a column shown there as well.
   */
  hideWhenCompact?: boolean;
  /**
   * How the column's cells sit in it, their heading included: `end` for numbers, which the column
   * then aligns at the end so that their digits line up. Absent for the start, the default.
   */
  align?: 'end';
  /**
   * Set when the column aggregates the rows of a group, so that the header row of a group shows
   * that aggregate in it. A group's value runs into the columns in front of the first such column
   * and no further. Absent for a column without one.
   */
  aggregate?: true;
}

/** One of the filter criteria the table offers under a name, displayed as a chip in the filter bar. */
interface NamedFilterState {
  id: string;
  label: string;
  deletable: boolean;
  /** The CSS class of the filter's chip, active or not; absent: none. */
  cssClass?: string;
  /**
   * The number of data rows the filter selects on its own - the rows a click on its chip shows,
   * whatever the table is filtered by now; absent for a filter that is not counted.
   */
  count?: number;
}

interface RowState {
  /**
   * The id the server displays the row under; every command on the row names it by this id. The
   * row keeps it while it is displayed, also when the rows are sorted or filtered anew.
   */
  id: string;
  /** The position of the row among the displayed rows, what the rows are laid out by. */
  index: number;
  cells: Record<string, unknown>;
  /**
   * The tooltip of the cells that say more than they display, by column name. A cell named here
   * offers this text; the others offer their own text while it does not fit.
   */
  tooltips?: Record<string, string>;
  /** The CSS class the row's element carries in addition to its own classes; absent for none. */
  cssClass?: string;
  /**
   * The CSS class of the cells that are marked, by column name. A cell named here carries it in
   * addition to its column's class; the others carry the column's class only.
   */
  cellClasses?: Record<string, string>;
  /**
   * The color role the row is tinted in (`error`, `brand`, `category-1`, ...), which the design
   * system draws from `data-tl-role`; absent for none. Independent of {@link cssClass}.
   */
  colorRole?: string;
  /**
   * The color role of the cells that are marked, by column name. A cell named here is tinted in
   * its own role instead of the row's. Independent of {@link cellClasses}.
   */
  cellRoles?: Record<string, string>;
  treeDepth?: number;
  expandable?: boolean;
  expanded?: boolean;
  /** Present exactly on a group header row: how many rows the group holds. */
  groupCount?: number;
  /** Whether the row may be dragged; present while the table's rows are draggable at all. */
  draggable?: boolean;
  /**
   * `true` for a row that cannot be selected (TableViewControl.ROW_LOCKED), absent for every other
   * row. Such a row has no checkbox; a click on it moves the keyboard cursor only.
   */
  locked?: boolean;
  /**
   * The columns whose cells of the row transfer their value to the selected rows; present only
   * while the table transfers values. Such a cell carries the transfer button behind its content.
   */
  transferCells?: string[];
}

/** The selection of a table that has no row selected, shared so that it keeps its identity. */
const NO_ROWS: number[] = [];

/** The argument of a command on a row naming the row by its {@link RowState.id}. */
const ARG_ROW_ID = 'rowId';

/** Command telling the enclosing context menu the row it is requested on (TableViewControl.CMD_CONTEXT_MENU). */
const CMD_CONTEXT_MENU = 'contextMenu';

/** Command moving the keyboard cursor, resolved on the server relative to the cursor row. */
const CMD_MOVE_SELECTION = 'moveSelection';

/**
 * Command moving the cursor row before the row above or behind the row below it
 * (TableViewControl.CMD_MOVE_ROW), in the direction {@link DIR_UP} or {@link DIR_DOWN}.
 */
const CMD_MOVE_ROW = 'moveRow';

/** Direction of a {@link CMD_MOVE_SELECTION} to the previous row. */
const DIR_UP = 'up';

/** Direction of a {@link CMD_MOVE_SELECTION} to the next row. */
const DIR_DOWN = 'down';

/** Command asking the server whether a drop at the hovered target would be accepted. */
const CMD_DROP_PROBE = 'dropProbe';

/** Command applying a drop (DropSupport.CMD_DROP). */
const CMD_DROP = 'drop';

/** Command selecting a row (TableViewControl.CMD_SELECT), naming it by {@link ARG_ROW_ID}. */
const CMD_SELECT = 'select';

/** Argument of a {@link CMD_SELECT} telling whether the row is toggled into the selection. */
const ARG_CTRL_KEY = 'ctrlKey';

/** Argument of a {@link CMD_SELECT} telling whether the selection is extended up to the row. */
const ARG_SHIFT_KEY = 'shiftKey';

/**
 * Command of the header checkbox and of Ctrl+A (TableViewControl.CMD_SELECT_ALL), selecting or
 * deselecting as {@link ARG_SELECTED} says.
 */
const CMD_SELECT_ALL = 'selectAll';

/**
 * Command selecting the subtree of a row, or deselecting the row and every row below it
 * (TableViewControl.CMD_SELECT_SUBTREE), naming the row by {@link ARG_ROW_ID}.
 */
const CMD_SELECT_SUBTREE = 'selectSubtree';

/** Argument of {@link CMD_SELECT_ALL} and {@link CMD_SELECT_SUBTREE}: select (`true`) or deselect. */
const ARG_SELECTED = 'selected';

/**
 * State key (TableViewControl.SUBTREE_SELECTION) of how completely the subtrees of the rows sent are
 * selected, in a table selecting several rows of a tree: an entry per row, naming it by
 * {@link SUBTREE_INDEX}. Absent in every other table.
 */
const STATE_SUBTREE_SELECTION = 'subtreeSelection';

/** Key of an entry of {@link STATE_SUBTREE_SELECTION}: the index of its row. */
const SUBTREE_INDEX = 'index';

/**
 * Key of an entry of {@link STATE_SUBTREE_SELECTION}: how completely the rows of the subtree below
 * the row are selected, which decides what its checkbox shows (see checkboxDrawing) and what a click
 * on it sends (see checkboxCommand).
 */
const SUBTREE_DESCENDANTS = 'descendants';

/** Value of a selection state ({@link SUBTREE_DESCENDANTS}, selectAllState): nothing selected. */
const SELECTION_NONE = 'none';

/** Value of a selection state: some, but not all selected. */
const SELECTION_SOME = 'some';

/** Value of a selection state: all selected. */
const SELECTION_ALL = 'all';

/** An entry of {@link STATE_SUBTREE_SELECTION}. */
type SubtreeState = Record<string, unknown>;

/** The subtree states of a table without them, shared so that it keeps its identity. */
const NO_SUBTREES: SubtreeState[] = [];

/** What the checkbox of a row shows: the props of the part `Checkbox` drawing it. */
export interface CheckboxDrawing {
  checked: boolean;
  indeterminate: boolean;
  outlined: boolean;
}

/**
 * What the checkbox of a row shows.
 *
 * In a table selecting subtrees the box shows two facts. Its mark tells about the row: a tick where
 * the row is selected, a dash where it is not but some row below it is. Its fill tells about the
 * rows below it: the box is filled where all of them are selected, else outlined. A row with no
 * rows below it counts all of them as selected exactly while it is selected itself, so its box is
 * an ordinary filled or empty one. Everywhere else the box shows whether the row is selected.
 *
 * @param selected Whether the row is selected itself.
 * @param subtree The entry of {@link STATE_SUBTREE_SELECTION} of the row, absent outside a table
 *   selecting subtrees.
 */
export function checkboxDrawing(selected: boolean, subtree: SubtreeState | undefined): CheckboxDrawing {
  if (subtree === undefined) {
    return { checked: selected, indeterminate: false, outlined: false };
  }
  const descendants = subtree[SUBTREE_DESCENDANTS];
  const below = descendants === SELECTION_SOME || descendants === SELECTION_ALL;
  return {
    checked: selected,
    indeterminate: !selected && below,
    outlined: (selected || below) && descendants !== SELECTION_ALL,
  };
}

/**
 * The command a click on the checkbox of a row sends, and its arguments besides the row.
 *
 * In a table selecting subtrees the click cycles through selecting the row, its subtree,
 * deselecting the row and its subtree: with some of the rows below it selected, it toggles the row;
 * with none, it selects the row - or its subtree where the row is selected already; with all, it
 * deselects the row - or its subtree where the row is not selected. Everywhere else it toggles the
 * row.
 *
 * @param selected Whether the row is selected itself.
 * @param subtree The entry of {@link STATE_SUBTREE_SELECTION} of the row, absent outside a table
 *   selecting subtrees.
 */
export function checkboxCommand(selected: boolean, subtree: SubtreeState | undefined):
    { command: string; args: Record<string, unknown> } {
  const descendants = subtree?.[SUBTREE_DESCENDANTS];
  if (descendants === SELECTION_NONE && selected) {
    return { command: CMD_SELECT_SUBTREE, args: { [ARG_SELECTED]: true } };
  }
  if (descendants === SELECTION_ALL && !selected) {
    return { command: CMD_SELECT_SUBTREE, args: { [ARG_SELECTED]: false } };
  }
  return { command: CMD_SELECT, args: { [ARG_CTRL_KEY]: true, [ARG_SHIFT_KEY]: false } };
}

/** Command sorting the rows (TableViewControl.CMD_SORT) by a column. */
const CMD_SORT = 'sort';

/** The mode of {@link CMD_SORT} removing the column from the sort order (SortArguments.MODE_REMOVE). */
const SORT_MODE_REMOVE = 'remove';

/** Command grouping the rows (TableViewControl.CMD_GROUP) by the columns {@link ARG_COLUMNS} names. */
const CMD_GROUP = 'group';

/** Argument of a {@link CMD_GROUP}: the grouping columns, outermost group level first, empty for none. */
const ARG_COLUMNS = 'columns';

/**
 * State key (TableViewControl.GROUPING) holding the columns the rows are grouped by, outermost
 * group level first, empty when they are not grouped.
 */
const STATE_GROUPING = 'grouping';

/** The grouping of a table whose rows are not grouped, shared so that it keeps its identity. */
const NO_GROUPING: string[] = [];

/** The columns the rows are grouped by, outermost group level first. */
function groupingOf(state: Record<string, unknown>): string[] {
  return (state[STATE_GROUPING] as string[] | undefined) ?? NO_GROUPING;
}

/**
 * State key (TableViewControl.SELECT_ON_EDITOR_FOCUS) telling whether the focus of a control in a
 * cell selects the row the control stands in.
 */
const SELECT_ON_EDITOR_FOCUS = 'selectOnEditorFocus';

/**
 * State key (TableViewControl.EDIT_ON_SELECT) telling whether a row is edited by selecting it, so that
 * Tab at the end of a row selects the next one.
 */
const EDIT_ON_SELECT = 'editOnSelect';

/** The element taking the focus in a row that is shown now or will be, see TLTableView. */
interface PendingFocus {
  /** The index of the row. */
  index: number;

  /** The column whose editor takes the focus, absent for the first editor or, with `last`, the last stop. */
  col?: string;

  last?: boolean;

  /** Whether the server asked for the focus. */
  requested?: boolean;

  /** Whether the cell taking the focus is scrolled into view. */
  reveal?: boolean;

  /**
   * What Tab waits for: `edit` for the row to show its editors after it was selected, `rows` for the server
   * to send the row. Absent for a focus that Tab did not ask for.
   */
  tab?: 'edit' | 'rows';

  /** With `tab: 'edit'`: whether the table shows everything the selection of the row led to. */
  settled?: boolean;
}

/** Where Tab goes from the end of a row, see TLTableView. */
type TabTarget =
  /** To an element of a row on the page. */
  | { kind: 'stop'; element: HTMLElement }
  /** To the editors a row shows once it is selected; without an id, the server has not sent the row. */
  | { kind: 'edit'; index: number; id?: string }
  /** On in the rows the server has not sent. */
  | { kind: 'rows'; index: number }
  /** Out of the table. */
  | { kind: 'out' };

/**
 * State key (TableViewControl.ROW_EDIT_KEYS) telling whether Enter and Escape in an editor of a row
 * save the row and discard its changes.
 */
const ROW_EDIT_KEYS = 'rowEditKeys';

/**
 * State key (TableViewControl.FOCUS_REQUEST) of the server's last request to move the focus to a row:
 * its number, the index of the row, whether the row shows an editor, and the column of the editor.
 */
const FOCUS_REQUEST = 'focusRequest';

/** A request of the server to move the focus to a row, see {@link FOCUS_REQUEST}. */
interface FocusRequest {
  id: number;
  index: number;
  editor: boolean;
  col?: string;
}

/**
 * The focus requests already answered, by table and number: a table mounted again (when its tab is
 * shown again, say) does not take the focus a second time for the request it still holds.
 */
const answeredFocusRequests = new Set<string>();

/** Argument (CommitRowArguments.COLUMN) naming the column of the editor a row edit key was pressed in. */
const ARG_COLUMN = 'column';

/** Command (TableViewControl.CMD_COMMIT_ROW) saving the row of the editor Enter was pressed in. */
const CMD_COMMIT_ROW = 'commitRow';

/** Command (TableViewControl.CMD_DISCARD_ROW) discarding the changes of the row of the editor Escape was pressed in. */
const CMD_DISCARD_ROW = 'discardRow';

/**
 * Command (TableViewControl.CMD_TRANSFER_VALUE) transferring the value of a cell, named by
 * {@link ARG_ROW_ID} and {@link ARG_COLUMN}, to the selected rows.
 */
const CMD_TRANSFER_VALUE = 'transferValue';

/**
 * State key (TableViewControl.TRANSFER_TARGETS) of how many selected rows the filter lets pass;
 * present only while the table transfers values.
 */
const TRANSFER_TARGETS = 'transferTargets';

/**
 * Which row an event points at and the zone within it, split as the given drop modes need, or no row
 * where the pointer is beside the rows or the rows have no zones.
 *
 * @param treeZones Whether a row is split like a node of a tree.
 */
function placeAt(event: React.DragEvent, modes: readonly string[], treeZones: boolean): FileDropPlace {
  const zoneSplit = treeZones ? treeZoneSplit(modes) : flatZoneSplit(modes);
  if (zoneSplit !== 'none') {
    const rowElement = dropItemAt(event, '.tl-table__row', '.tl-table');
    const key = rowElement?.dataset.dropRow;
    if (rowElement && key) {
      return { key, zone: dropZoneAt(event.clientY, rowElement, zoneSplit) };
    }
  }
  return { key: null, zone: 'none' };
}

/** Where a running drag hovers the table: a row and the zone within it, or beside the rows. */
interface DropState {
  /** The hovered row, `null` beside the rows. */
  row: string | null;
  zone: TLDropZone;
  /** Identifier of the probe asking about this target, `null` for a drag not started here. */
  probe: string | null;
}

const MIN_COL_WIDTH = 50;

/**
 * The width the column needs for the content it shows right now: its heading and the cells of the
 * rows currently rendered, whichever is widest.
 *
 * The cells on screen are clipped to the column width and their text wraps inside it, so neither
 * their layout width nor their scroll width tells how much room the content wants. Each cell is
 * therefore measured as a copy sized to its content, in a container that is part of the table and
 * hence inherits its fonts. The copies keep the cells' classes and inline styles, so the padding
 * and the border they are measured with are the ones on screen, and a single layout pass covers
 * the whole column.
 *
 * @param root The table's root element.
 * @param columnName Name of the column to measure.
 * @returns The width in whole pixels, or 0 when the column renders nothing.
 */
const measureColumnContentWidth = (root: HTMLElement, columnName: string): number => {
  const cells = Array.from(
    root.querySelectorAll<HTMLElement>('.tl-table__header-cell, .tl-table__cell'))
    // A cell spanning several columns (the value of a group) belongs to no one of them.
    .filter((cell) => cell.dataset.col === columnName && !cell.hasAttribute('aria-colspan'));
  if (cells.length === 0) {
    return 0;
  }

  const box = document.createElement('div');
  box.style.cssText =
    'position:absolute;top:0;left:0;height:0;overflow:hidden;visibility:hidden;pointer-events:none';
  root.appendChild(box);
  try {
    const copies = cells.map((cell) => {
      const copy = cell.cloneNode(true) as HTMLElement;
      // The handle sits at the cell border and is no content; the ids would be duplicates while
      // the copy is in the document.
      copy.querySelectorAll('.tl-table__resize').forEach((handle) => handle.remove());
      copy.querySelectorAll('[id]').forEach((element) => element.removeAttribute('id'));
      // Measured as revealed: a hidden funnel takes no width (table.css), but it opens up under the
      // pointer, and a fitted heading would then lose its end to the ellipsis.
      if (copy.classList.contains('tl-table__header-cell')) {
        copy.dataset.tlState = ((copy.dataset.tlState ?? '') + ' filtered').trim();
      }
      copy.style.position = 'static';
      copy.style.flex = 'none';
      copy.style.width = 'max-content';
      copy.style.minWidth = '0';
      copy.style.maxWidth = 'none';
      box.appendChild(copy);
      return copy;
    });
    // No copy is the last child of the box: the last cell of a row goes without its right border,
    // and a copy measured as one would come out that border short.
    box.appendChild(document.createElement('div'));
    return Math.ceil(copies.reduce((widest, copy) => Math.max(widest, copy.getBoundingClientRect().width), 0));
  } finally {
    box.remove();
  }
};

/**
 * The attribute marking the chip of a named filter that can be deleted, by which the focus finds the
 * neighbour of a deleted one.
 */
const FILTER_CHIP_ATTR = 'data-tl-filter-chip';

/** The id of the element holding the label of the given column of the table with the given id. */
function columnLabelId(tableId: string, column: string): string {
  return `${tableId}-column-${encodeURIComponent(column)}`;
}

/** A label association that has no `label` element to connect to the input. */
const NO_LABEL_ELEMENT = () => {};

/**
 * The content of a cell, or nothing for a column the row has no control for yet. An input that is the
 * content - e.g. the read-only box of a yes/no value, which has no text of its own - is named by the
 * label of the column.
 */
function CellContent({ control, labelId }: { control: unknown; labelId: string }) {
  const contentId = (control as { controlId?: string } | undefined)?.controlId;
  const label = React.useMemo(
    () => (contentId === undefined ? null : { controlId: contentId, labelId, setInputId: NO_LABEL_ELEMENT }),
    [contentId, labelId]);
  if (!control) {
    return null;
  }
  return (
    <FieldLabelContext.Provider value={label}>
      <TLChild control={control} />
    </FieldLabelContext.Provider>
  );
}

/**
 * React table component with virtual scrolling, server-driven cell controls,
 * multi-selection with checkbox column, and column resize.
 *
 * The table takes part in the fill contract (see {@link useFill}) and fills: its body only
 * renders the rows its viewport shows, so the table needs a height bounded by its container rather
 * than one following its rows. Its containers fill in turn, up to the next bounded region. In a flow
 * region (the column of a stacked split panel, see FlowRegion) the table does not fill: it is as high
 * as all its rows, and the body renders the rows the scrolling column around it shows (see
 * visiblePart). A table the server marks with `naturalHeight` - one among the fields of a form - behaves so wherever
 * it stands.
 *
 * The headings arrange the columns: dragging a heading or Alt + Left / Right sends `columnMove`, which sets the
 * place and the freezing in one step. A drop behind the last frozen column freezes the dragged one, a drop in front
 * of the first movable column releases it (the headings of the target block are highlighted, `drop-target`), and
 * Alt + arrow at the freeze line changes the block and keeps the place. A column that is not `reorderable` has
 * neither gesture.
 */
const TLTableView: React.FC<TLCellProps> = ({ controlId }) => {
  const state = useTLState();
  // A table among the fields of a form (naturalHeight) is as high as all its rows, as in a flow region, whatever
  // region it stands in: the form scrolls, and a short table leaves no blank space below its rows.
  const naturalHeight = state.naturalHeight === true;
  const fillClass = useFill(!naturalHeight, true);
  // In a flow region the table spans its container as it does filling it: the design system draws it flush.
  const flowing = useFlowRegion() || naturalHeight;
  const sendCommand = useTLCommand();
  const i18n = useI18N(I18N_KEYS);
  const Button = usePart('Button');
  const DisclosureToggle = usePart('DisclosureToggle');
  const Checkbox = usePart('Checkbox');
  const TextInput = usePart('TextInput');
  const Skeleton = usePart('Skeleton');
  const rootRef = React.useRef<HTMLDivElement>(null);
  // The grid (role=grid) holds the keyboard focus and points at the cursor row with
  // aria-activedescendant; the body inside it only scrolls.
  const gridRef = React.useRef<HTMLDivElement>(null);
  const frameRef = React.useRef<HTMLDivElement>(null);
  // A deleted row takes its button along, a saved one its editors: the grid keeps the focus.
  const keepFocus = useKeepFocus(controlId, gridRef, () => gridRef.current);
  // Whether the keyboard focus is on the grid itself, not on a control within it (Left, Right, Space).
  const isGridFocused = React.useCallback(() => document.activeElement === gridRef.current, []);
  // Whether the keyboard focus is in an editor within the grid - a cell's input, dropdown, checkbox
  // or editable text, the heading's checkbox: the grid leaves it its keys.
  const isEditorFocused = React.useCallback(() => {
    const active = document.activeElement;
    return !!active && active !== gridRef.current && !!gridRef.current?.contains(active)
      && isEditorTarget(active);
  }, []);

  const allColumns = (state.columns as ColumnState[]) ?? [];
  // The columns displayed: in the compact display without the ones a phone can do without. The
  // server counts all of them - in a column's target position and in the frozen columns - so these
  // counts are translated, see compactColumns.
  const compact = useDisplayClass() === 'compact';
  const columns = React.useMemo(() => shownColumns(allColumns, compact), [allColumns, compact]);
  /** How many of all columns the first given number of displayed columns reach. */
  const fullCount = React.useCallback((count: number) => fullCountOf(allColumns, columns, count),
    [allColumns, columns]);
  const totalRowCount = (state.totalRowCount as number) ?? 0;
  const rows = (state.rows as RowState[]) ?? [];
  /** The first row of the window the body showed last, unlike the start of the rows sent. */
  const scrollStart = (state.scrollStart as number) ?? 0;
  // The rows the body showed last, when this body is displayed.
  const shownRowsRef = React.useRef({ start: scrollStart, count: (state.scrollRows as number) ?? 0 });
  // The client measures what the design system says (3b §3): a row is size-row high, so the table
  // follows the density (36 px normal, 24 px compact). The server knows no height. The grid is
  // rendered from the first layout on, so the token is read where the rows inherit it.
  // The look of the table - stripes, column lines - is the person's, the same for every table of the page. The
  // density is the page's, set in the user menu, and reaches the table through the tokens.
  const { striped: viewStriped, columnLines: viewColumnLines } = useTableViewPreferences();
  const rowHeight = useTokenPx(gridRef, '--tl-size-row', 36);
  const selectionMode = (state.selectionMode as string) ?? 'single';
  /**
   * What the select-all checkbox shows, decided by the server from how many of the rows the
   * select-all acts on - the rows the filter lets pass, collapsed group members included - are
   * selected: `none`, `some` or `all`.
   */
  const selectAllState = (state.selectAllState as string) ?? SELECTION_NONE;
  const cursorIndex = (state.cursorIndex as number) ?? -1;
  /** The id of the row at the cursor, empty when no row has keyboard focus. */
  const cursorId = (state.cursorId as string) ?? '';
  const reportsContextMenu = state[REPORTS_CONTEXT_MENU] === true;
  const { openedOn: menuOpenedOn, announce: announceMenuTarget } = useMenuTarget();
  /**
   * The indexes of the selected rows among the rows sent. The selection is a state of its own, not a
   * flag of each row, so a change of it reaches the client without the rows.
   */
  const selectedRows = (state.selectedRows as number[] | undefined) ?? NO_ROWS;
  const selectedIndexes = React.useMemo(() => new Set(selectedRows), [selectedRows]);
  const isSelected = (row: RowState) => selectedIndexes.has(row.index);
  /**
   * How completely the subtrees of the rows sent are selected, by row index; empty unless the table
   * selects several rows of a tree.
   */
  const subtreeStates = (state[STATE_SUBTREE_SELECTION] as SubtreeState[] | undefined) ?? NO_SUBTREES;
  const subtreeByIndex = React.useMemo(
    () => new Map(subtreeStates.map(entry => [entry[SUBTREE_INDEX] as number, entry])),
    [subtreeStates]);

  // The button behind the content of a cell transferring its value to the selected rows other than
  // the row of the cell; a cell that does not transfer its value keeps no room for it.
  const transferButton = (row: RowState, column: string) => {
    if (!row.transferCells?.includes(column)) {
      return null;
    }
    const targets = transferTargets - (isSelected(row) ? 1 : 0);
    return (
      <span className="tl-table__transfer">
        <Button
          label={targets > 0
            ? i18n['js.table.transferValue'].replace('{0}', () => String(targets))
            : i18n['js.table.transferNoTargets']}
          image={ICON_TRANSFER}
          display="icon-only"
          appearance="ghost"
          small
          disabled={targets <= 0}
          onClick={() => sendCommand(CMD_TRANSFER_VALUE, { [ARG_ROW_ID]: row.id, [ARG_COLUMN]: column })}
        />
      </span>
    );
  };
  // The frozen columns the user chose. Where the table is too narrow for them, fewer are shown frozen
  // (frozenColumnCount below); the menus and the gestures of the user work on this count.
  const configuredFrozenCount = shownCount(allColumns, columns, (state.frozenColumnCount as number) ?? 0);
  const treeMode = (state.treeMode as boolean) ?? false;
  /** The columns the rows are grouped by, outermost group level first, empty when they are not grouped. */
  const grouping = groupingOf(state);
  // What the commands of the user lead to; the rows and the headings follow the grouping the server has applied.
  const { value: chosenGrouping, edit: editGrouping } = usePendingValue(groupingOf);
  const columnSelect = (state.columnSelect as boolean) ?? false;
  /** Whether the table keeps its state (columns, order, widths, sorting): the arrangement can then be reset. */
  const canReset = (state.viewOptions as boolean) ?? false;
  const filterBar = (state.filterBar as boolean) ?? false;
  const namedFilters = (state.namedFilters as NamedFilterState[]) ?? [];
  const activeNamedFilter = (state.activeNamedFilter as string) ?? '';
  const serverSearch = (state.search as string) ?? '';
  const filterSaving = (state.filterSaving as boolean) ?? false;
  const dragEnabled = (state.dragEnabled as boolean) ?? false;
  const dragKind = (state.dragKind as string | null) ?? undefined;
  const dropAcceptsAny = (state.dropAcceptsAny as boolean) ?? false;
  const dropAccepts = (state.dropAccepts as string[]) ?? [];
  const dropModes = (state.dropModes as string[]) ?? [];
  const dropModesByKind = (state.dropModesByKind as Record<string, string[]>) ?? {};
  // Rows forming a tree are split as tree nodes: an insertion has a middle part going into the row.
  const dropTreeZones = (state.dropTreeZones as boolean) ?? false;
  const dropVerdicts = (state.dropVerdicts as Record<string, DropVerdict>) ?? {};
  /** How many rows the table has (of how many, while filtered); empty while it shows no count. */
  const rowCount = (state.rowCount as string) ?? '';
  /** How many rows are selected; empty while nothing is or the table selects a single row only. */
  const rowCountSelected = (state.rowCountSelected as string) ?? '';
  // Where choosing a row replaces the table by what the row shows, neither the keys moving the cursor nor the focus of
  // an editor choose one.
  const choiceReplacesTable = useChoiceReplacesSelector();
  const selectOnEditorFocus = ((state[SELECT_ON_EDITOR_FOCUS] as boolean) ?? false) && !choiceReplacesTable;
  // Nor does Tab, which goes on in the rows without selecting them there.
  const editOnSelect = ((state[EDIT_ON_SELECT] as boolean) ?? false) && !choiceReplacesTable;
  const rowEditKeys = (state[ROW_EDIT_KEYS] as boolean) ?? false;
  const transferTargets = (state[TRANSFER_TARGETS] as number | undefined) ?? 0;

  const sortedColumnCount = React.useMemo(
    () => columns.filter((c) => c.sortPriority && c.sortPriority > 0).length,
    [columns]
  );

  const isMulti = selectionMode === 'multi';
  // The selection column is as wide as the heading is high under a mouse (size-bar); a tree level
  // indents by the width of its toggle (size-control-sm), so a child stands under its parent's
  // label; the column button is a control-sized square.
  const checkboxWidth = useTokenPx(gridRef, '--tl-size-bar', 40);
  const treeIndentWidth = useTokenPx(gridRef, '--tl-size-control-sm', 24);
  const columnsButtonWidth = useTokenPx(gridRef, '--tl-size-control', 32);
  const treegrid = treeMode || grouping.length > 0;
  const rowId = (index: number) => `${controlId}-row-${index}`;

  const headerRef = React.useRef<HTMLDivElement>(null);
  const scrollContainerRef = React.useRef<HTMLDivElement>(null);
  const scrollTimeoutRef = React.useRef<number | null>(null);

  // Whether the pointer pressed on the body and has not been released yet.
  const bodyPressRef = React.useRef(false);

  // Hands a focus that landed on the body on to the grid. A focus a press put there moves on only
  // once the press is over (released, or ended as a drag): Chromium starts no drag from a press
  // during which the focus moved away from where the press put it, so no row could be dragged.
  const bodyFocusToGrid = React.useCallback(() => {
    if (document.activeElement === scrollContainerRef.current) {
      gridRef.current?.focus({ preventScroll: true });
    }
  }, []);

  const handleBodyPress = React.useCallback(() => {
    bodyPressRef.current = true;
    const pressOver = () => {
      window.removeEventListener('pointerup', pressOver, true);
      window.removeEventListener('dragend', pressOver, true);
      bodyPressRef.current = false;
      bodyFocusToGrid();
    };
    window.addEventListener('pointerup', pressOver, true);
    window.addEventListener('dragend', pressOver, true);
  }, [bodyFocusToGrid]);

  // Whether the body scrolls - its rows or its columns do not fit. A body that scrolls is a tab stop
  // of its own, with a name: the keyboard reaches what lies outside of it, its arrows scroll it (WCAG
  // 2.1.1, axe scrollable-region-focusable), while the grid's arrows move the cursor.
  const [bodyScrolls, setBodyScrolls] = React.useState(false);
  const bodyScrollsRef = React.useRef(false);
  bodyScrollsRef.current = bodyScrolls;
  const measureBodyScrolls = React.useCallback(() => {
    const body = scrollContainerRef.current;
    setBodyScrolls(body !== null
      && (body.scrollWidth > body.clientWidth || body.scrollHeight > body.clientHeight));
  }, []);
  // After every render - rows and columns change what the body holds; its own size, see the
  // observer of the body below.
  React.useLayoutEffect(measureBodyScrolls);

  // A focus the keyboard put on a body that scrolls stays there; any other goes on to the grid.
  const handleBodyFocus = React.useCallback(() => {
    if (!bodyPressRef.current && !bodyScrollsRef.current) {
      bodyFocusToGrid();
    }
  }, [bodyFocusToGrid]);

  // A cell whose editable input should receive the caret once the server has re-rendered its row
  // as editable. Set on a selecting cell-click (edit the clicked cell) and on Tab-wrap to a
  // neighbouring row; consumed by the focus effect below. Addressed by row index (stable across
  // virtual scrolling) rather than the transient row id. With reveal, the cell that takes the focus
  // is brought into view, horizontally as well: Tab-wrap lands on a cell that may lie outside the
  // visible part, whereas a clicked cell is on screen.
  const pendingFocusRef = React.useRef<PendingFocus | null>(null);
  // Counts the selections by Tab whose consequences have arrived, for the focus effect to look again.
  const [settledTabs, tabSettled] = React.useReducer((count: number) => count + 1, 0);

  // A focus request of the server becomes the pending focus, answered by the effect below once the
  // row is shown: the server changed the rows on behalf of the user (saved or added a row) and moves
  // the focus to where the user continues.
  const focusRequest = state[FOCUS_REQUEST] as FocusRequest | undefined;
  React.useEffect(() => {
    if (!focusRequest) {
      return;
    }
    const key = controlId + ':' + focusRequest.id;
    if (answeredFocusRequests.has(key)) {
      return;
    }
    answeredFocusRequests.add(key);
    if (focusRequest.editor) {
      pendingFocusRef.current = { index: focusRequest.index, col: focusRequest.col, requested: true };
    } else {
      pendingFocusRef.current = null;
      gridRef.current?.focus({ preventScroll: true });
    }
  }, [focusRequest, controlId]);

  // A focus entering the table by its first field - a form asked to take the focus whose fields
  // start with this table - goes to where the user edits: the first editor of the selected row,
  // without a selection the first editor shown.
  useFocusEntry(() => gridRef.current, () => {
    const body = scrollContainerRef.current;
    if (!body) {
      return null;
    }
    const editorOf = (candidates: RowState[]) => {
      for (const row of candidates) {
        const editor = focusTargetInRow(body, row.id);
        if (editor) {
          return editor;
        }
      }
      return null;
    };
    return editorOf(rows.filter(isSelected)) ?? editorOf(rows);
  });

  // -- Resize state --
  const [columnWidthOverrides, setColumnWidthOverrides] = React.useState<Record<string, number>>({});
  const resizeRef = React.useRef<{ column: string; startX: number; startWidth: number } | null>(null);
  const justResizedRef = React.useRef(false);

  // -- Column reordering: the common gesture (useListReorder, halves along the row of headings), across the
  //    freeze line as well: the frozen columns are the first ones, so one position can belong to either block, and
  //    the side of a drop (or the step at the line) decides which; the server sets position and freezing in one
  //    command. --
  const isReorderable = (col: ColumnState | undefined) => col !== undefined && (col.reorderable ?? !col.pinnedEnd);
  // The frozen block never reaches into the pinned columns at the end.
  const frozenBlock = Math.min(configuredFrozenCount, columns.reduce((n, col) => (col.pinnedEnd ? n : n + 1), 0));
  // Leading columns outside the arrangement (a detail column) count into the frozen block whenever anything is
  // frozen; the first movable column is the one behind them.
  let leadingFixed = 0;
  while (leadingFixed < columns.length && !columns[leadingFixed].pinnedEnd && !isReorderable(columns[leadingFixed])) {
    leadingFixed++;
  }
  const lockAt = Math.max(frozenBlock, leadingFixed);
  // The number of columns the user arranges: the total of a position in an announcement.
  const arranged = columns.filter(isReorderable).length;
  // The server counts all columns; a compact display leaves some out, so the place is translated.
  const sendColumnMove = (index: number, targetIndex: number, locked: boolean) =>
    sendCommand('columnMove',
      { column: columns[index].name, targetIndex: fullIndex(allColumns, columns, targetIndex), locked, visible: true });
  const columnReorder = useListReorder({
    axis: 'horizontal',
    count: columns.length,
    // A drop at the column's own place still says which block it goes to: behind the last frozen column and in
    // front of the first movable one is the same place.
    reportUnmoved: true,
    labelOf: (i) => columns[i].label,
    keyOf: (i) => columns[i].name,
    onMove: (from, to, target) => {
      const locked = target !== undefined ? target.index < frozenBlock : from < frozenBlock;
      if (to === from && locked === from < frozenBlock) {
        return;
      }
      sendColumnMove(from, to, locked);
    },
    onStep: (index, direction) => {
      // Positions count the columns the column selection lists, as it does there ("position 2 of 34"): a detail
      // column in front and a pinned column at the end are no positions. Every step is made here, so that the
      // announcement counts the same way at the freeze line and within a block.
      const positionAt = (place: number) => columns.slice(0, place + 1).filter(isReorderable).length;
      // Function replacements: a label with "$&" must reach the announcement literally.
      const text = (key: string, place: number) => i18n[key].replace('{0}', () => columns[index].label)
        .replace('{1}', () => String(positionAt(place))).replace('{2}', () => String(arranged));
      // At the freeze line the step changes the block and keeps the place.
      if (direction < 0 && index === lockAt) {
        sendColumnMove(index, index, true);
        return { to: index, announcement: text('js.table.columnMovedLocked', index) };
      }
      if (direction > 0 && index === frozenBlock - 1 && index >= leadingFixed) {
        sendColumnMove(index, index, false);
        return { to: index, announcement: text('js.table.columnMovedMovable', index) };
      }
      // No place behind a pinned column, none beside a column outside the arrangement.
      const to = index + direction;
      if (!isReorderable(columns[to])) {
        return null;
      }
      sendColumnMove(index, to, index < frozenBlock);
      return { to, announcement: text('js.reorder.moved', to) };
    },
  });
  // The block a drop would put the dragged column into, while that differs from its own: its headings show it.
  const dragFrom = columnReorder.dragIndex;
  const dropInto = dragFrom !== null && columnReorder.dropTarget !== null
    && (columnReorder.dropTarget.index < frozenBlock) !== (dragFrom < frozenBlock)
    ? columnReorder.dropTarget.index < frozenBlock : null;
  const columnDragging = columnReorder.dragIndex !== null;

  // -- Row drop state: where an accepted drag currently hovers, or null while none does. A null row
  //    means the drag hovers the table itself rather than one of its rows. --
  const [dropState, setDropState] = React.useState<DropState | null>(null);

  // -- Drop probes sent for the running drag, by probe identifier: each target is asked once per
  //    drag. Reset when a probe of another drag is sent. --
  const probesRef = React.useRef<{ drag: string; sent: Set<string> } | null>(null);

  // The verdict on the hovered target: undefined while no verdict has arrived, which counts as
  // accepted until the server says otherwise.
  const dropVerdict: DropVerdict | undefined = dropState?.probe ? dropVerdicts[dropState.probe] : undefined;
  const dropRefused = dropVerdict !== undefined && !dropVerdict.accepted;

  // -- The rows a drag started here carries, faded by drag.css (data-tl-state~="dragging") while it
  //    runs: the grabbed row, or the whole selection when the grabbed row is part of it. --
  const [draggedRow, setDraggedRow] = React.useState<{ id: string; selection: boolean } | null>(null);
  // The grabbed row may scroll out of the rendered window and take its dragend handler with it.
  React.useEffect(() => (draggedRow ? onDragEnd(() => setDraggedRow(null)) : undefined), [draggedRow]);

  // The marker of the drop accepted at the hovered place. Until the verdict on a newly hovered place
  // arrives, the marker of the place hovered before stays, so the marker does not flicker.
  const lastAcceptedRef = React.useRef<DropVerdict | null>(null);
  if (dropState === null || dropRefused) {
    lastAcceptedRef.current = null;
  } else if (dropVerdict !== undefined) {
    lastAcceptedRef.current = dropVerdict;
  }
  const dropMarker = lastAcceptedRef.current?.marker;
  const dropMarkerKey = lastAcceptedRef.current?.markerKey;

  // A drag hovering this table may end without any event reaching it: a refused drop is not
  // dispatched here, and the source's dragend reaches the source's control only.
  const dragHovers = dropState !== null;
  React.useEffect(() => {
    if (!dragHovers) {
      return undefined;
    }
    return onDragEnd(() => setDropState(null));
  }, [dragHovers]);

  // -- Where the hint on a refused target stands - at the pointer, beside the drag image - and the
  //    hint's way to follow it: dragover fires continuously, and only the hint re-renders for each
  //    move, not the table. --
  const hintAnchorRef = React.useRef<HintAnchor>({ x: 0, y: 0, height: 0 });
  const hintMoveRef = React.useRef<((at: HintAnchor) => void) | null>(null);

  // -- Column context menu state --
  // At the pointer (right-click) or at the heading cell (keyboard).
  const [contextMenu, setContextMenu] = React.useState<
    ({ x: number; y: number } | { element: HTMLElement }) & { colIdx: number }
  | null>(null);

  // -- Frozen column splitter state: the boundary the running drag would drop the frozen area at. --
  const [frozenPreview, setFrozenPreview] = React.useState<{ x: number; count: number } | null>(null);

  // Width of the body's vertical scrollbar. The header has none, so its viewport is that much wider
  // than the body's - and its scroll range that much shorter. Scrolled to the right end, the header
  // would stop before the body does and the headings would sit beside the wrong columns; the header
  // therefore ends with a reserve of this width. Measured rather than assumed: it depends on the
  // platform, and it is zero for an overlay scrollbar or a table short enough not to scroll.
  const [scrollbarWidth, setScrollbarWidth] = React.useState(0);

  // The width the body shows of the columns, which the fixed columns must leave room in (see fixedColumns).
  const [viewWidth, setViewWidth] = React.useState(0);

  /** Re-measures whether columns run underneath the column button, see {@link columnsCovered}. */
  const measureCoveredRef = React.useRef<() => void>(() => {});

  React.useEffect(() => {
    const body = scrollContainerRef.current;
    if (!body) {
      return;
    }
    const measure = () => {
      const width = body.offsetWidth - body.clientWidth;
      setScrollbarWidth((previous) => (previous === width ? previous : width));
      const shown = body.clientWidth;
      setViewWidth((previous) => (previous === shown ? previous : shown));
    };
    measure();
    const observer = new ResizeObserver(measure);
    observer.observe(body);
    return () => observer.disconnect();
  }, []);


  // Clear overrides when server pushes updated columns (resize confirmed).
  React.useEffect(() => {
    if (!resizeRef.current) {
      setColumnWidthOverrides({});
    }
  }, [columns]);

  const getColWidth = React.useCallback((col: ColumnState): number => {
    return columnWidthOverrides[col.name] ?? col.width;
  }, [columnWidthOverrides]);

  // The selection column sticks to the start while the user froze columns, also where the table is too
  // narrow to show them frozen.
  const selectionFixedWidth = isMulti && configuredFrozenCount > 0 ? checkboxWidth : 0;

  // The fixed columns shown fixed in the width of the table: in a narrow one, frozen and pinned columns
  // are released so that the columns between them stay reachable.
  const fixed = React.useMemo(
    () => fixedLayout(columns.map((col) => ({ width: getColWidth(col), pinnedEnd: col.pinnedEnd })),
      configuredFrozenCount, selectionFixedWidth, viewWidth),
    [columns, getColWidth, configuredFrozenCount, selectionFixedWidth, viewWidth]);
  const frozenColumnCount = fixed.frozenCount;

  const frozenOffsets = React.useMemo(() => {
    const offsets: number[] = [];
    let left = selectionFixedWidth;
    for (let i = 0; i < frozenColumnCount && i < columns.length; i++) {
      offsets.push(left);
      left += getColWidth(columns[i]);
    }
    return offsets;
  }, [columns, frozenColumnCount, selectionFixedWidth, getColWidth]);

  // The index of the last column the user arranges - the one that grows into the space left over,
  // since the pinned columns keep their width. -1 while every column is pinned.
  const lastUnpinnedIdx = React.useMemo(
    () => columns.reduce((last, col, i) => (col.pinnedEnd ? last : i), -1),
    [columns]);

  // The first column shown pinned: the pinned columns a narrow table releases scroll with the others.
  const firstShownPinIdx = lastUnpinnedIdx + 1 + fixed.releasedPins;

  // How far the right edge of a pinned cell stays from the right edge of the table: the widths of
  // the pinned columns behind it. The reserve the row ends with is added where the cells are
  // rendered - it differs between the header and the body.
  const pinnedOffsets = React.useMemo(() => {
    const offsets = columns.map(() => 0);
    let right = 0;
    for (let i = columns.length - 1; i >= firstShownPinIdx; i--) {
      if (!columns[i].pinnedEnd) {
        continue;
      }
      offsets[i] = right;
      right += getColWidth(columns[i]);
    }
    return offsets;
  }, [columns, getColWidth, firstShownPinIdx]);

  // Where the frozen area ends, measured from the left edge of the table: the frozen cells stick to
  // that edge, so this is a fixed position independent of the horizontal scroll offset.
  const frozenWidth = React.useMemo(() => {
    let width = selectionFixedWidth;
    for (let i = 0; i < frozenColumnCount && i < columns.length; i++) {
      width += getColWidth(columns[i]);
    }
    return width;
  }, [columns, frozenColumnCount, selectionFixedWidth, getColWidth]);

  // The width of the columns shown pinned, which cover the end of the scrolled area.
  const pinnedWidth = React.useMemo(
    () => columns.reduce((width, col, i) => (col.pinnedEnd && i >= firstShownPinIdx ? width + getColWidth(col) : width), 0),
    [columns, getColWidth, firstShownPinIdx]);

  const totalHeight = totalRowCount * rowHeight;

  // -- Resize handlers --
  const resizeAutoScrollRef = React.useRef<number | null>(null);

  const handleResizeStart = React.useCallback((columnName: string, colWidth: number, event: React.PointerEvent,
    resizedHeading?: Element | null) => {
    // The default of the press is prevented, which keeps the heading - a drag source for column
    // reordering - from starting that drag on the resize handle, and the text selection with it.
    event.preventDefault();
    event.stopPropagation();
    // The rendered width, not the configured one: the last column grows into the space the others
    // leave over, and starting from its configured width would snap it back the moment the drag
    // begins. The handle sits in the heading whose width is wanted; the start of the grip in the
    // following heading names it.
    const heading = resizedHeading ?? (event.currentTarget as HTMLElement).parentElement;
    const startWidth = heading ? Math.round(heading.getBoundingClientRect().width) : colWidth;
    resizeRef.current = { column: columnName, startX: event.clientX, startWidth };

    // Track latest pointer position and cumulative auto-scroll offset.
    let lastClientX = event.clientX;
    let autoScrollOffset = 0;

    // Whole pixels: the server takes an integer width, and pointer coordinates as well as scroll
    // positions are fractional under browser zoom and fractional display scaling. Rounding here as
    // well as at the end of the drag shows exactly the width the drag reports.
    const widthAt = (clientX: number, info: { startX: number; startWidth: number }) =>
      Math.round(Math.max(MIN_COL_WIDTH, info.startWidth + (clientX - info.startX) + autoScrollOffset));

    const updateWidth = () => {
      const info = resizeRef.current;
      if (!info) return;
      setColumnWidthOverrides((prev) => ({ ...prev, [info.column]: widthAt(lastClientX, info) }));
    };

    const stopAutoScroll = () => {
      if (resizeAutoScrollRef.current !== null) {
        cancelAnimationFrame(resizeAutoScrollRef.current);
        resizeAutoScrollRef.current = null;
      }
    };

    const autoScroll = () => {
      const body = scrollContainerRef.current;
      const header = headerRef.current;
      if (!body || !resizeRef.current) return;
      const rect = body.getBoundingClientRect();
      const threshold = 40;
      const speed = 8;
      const prevScrollLeft = body.scrollLeft;
      if (lastClientX > rect.right - threshold) {
        body.scrollLeft += speed;
      } else if (lastClientX < rect.left + threshold) {
        body.scrollLeft = Math.max(0, body.scrollLeft - speed);
      }
      const actualDelta = body.scrollLeft - prevScrollLeft;
      if (actualDelta !== 0) {
        if (header) header.scrollLeft = body.scrollLeft;
        // Widen/narrow the column by the scroll amount so the resize
        // continues even when the pointer is stuck at the screen edge.
        autoScrollOffset += actualDelta;
        updateWidth();
      }
      resizeAutoScrollRef.current = requestAnimationFrame(autoScroll);
    };
    resizeAutoScrollRef.current = requestAnimationFrame(autoScroll);

    startPointerDrag(event, {
      cursor: 'col-resize',

      onMove: (e) => {
        lastClientX = e.clientX;
        updateWidth();
      },

      onEnd: (e, dragged) => {
        stopAutoScroll();
        const info = resizeRef.current;
        resizeRef.current = null;
        if (info && dragged) {
          const finalWidth = widthAt(e.clientX, info);
          sendCommand('columnResize', { column: info.column, width: finalWidth });
          justResizedRef.current = true;
          requestAnimationFrame(() => { justResizedRef.current = false; });
        }
        // A press that stayed where it was reports no width: it is a click on the handle, and the
        // double click it may belong to fits the column to its content (see onDoubleClick).
      },

      onCancel: () => {
        stopAutoScroll();
        const info = resizeRef.current;
        if (info) {
          // Nothing is reported, so the column shows the width it had when the drag began again.
          setColumnWidthOverrides((prev) => ({ ...prev, [info.column]: info.startWidth }));
          resizeRef.current = null;
        }
      },
    });
  }, [sendCommand]);

  // Give the column the width its content needs, from the header context menu and from a double
  // click on the resize handle. Applied like the end of a resize drag: the override shows the new
  // width at once, the command keeps it.
  const fitColumnToContent = React.useCallback((columnName: string) => {
    const root = rootRef.current;
    if (!root) {
      return;
    }
    const width = Math.max(MIN_COL_WIDTH, measureColumnContentWidth(root, columnName));
    setColumnWidthOverrides((prev) => ({ ...prev, [columnName]: width }));
    sendCommand('columnResize', { column: columnName, width });
  }, [sendCommand]);

  // The width handle takes the keyboard like any separator (bridge/separator.ts): the arrows widen and narrow the
  // column by one step, Home narrows it to the minimum. A column has no maximum, so End fits it to its content - what a
  // double click on the handle does - and reports it at once. The arrows reach the server when the key is released.
  const keyResizeRef = React.useRef<{ column: string; width: number } | null>(null);

  const handleResizeKeyDown = React.useCallback((columnName: string, colWidth: number, event: React.KeyboardEvent<HTMLElement>) => {
    // Alt + arrow moves the column: it goes on to the heading cell.
    if (event.altKey) {
      return;
    }
    const handle = event.currentTarget;
    const move = separatorMove(event.key, 'vertical', handle);
    if (!move) {
      return;
    }
    // The table's own keyboard (cursor, selection) does not see the key.
    event.preventDefault();
    event.stopPropagation();
    if (move.to === 'max') {
      keyResizeRef.current = null;
      fitColumnToContent(columnName);
      return;
    }
    const from = keyResizeRef.current?.column === columnName ? keyResizeRef.current.width : colWidth;
    const width = movedSize(from, move, MIN_COL_WIDTH, Number.MAX_SAFE_INTEGER, separatorStep(handle));
    keyResizeRef.current = { column: columnName, width };
    setColumnWidthOverrides((prev) => ({ ...prev, [columnName]: width }));
  }, [fitColumnToContent]);

  const handleResizeKeyUp = React.useCallback(() => {
    const info = keyResizeRef.current;
    keyResizeRef.current = null;
    if (info) {
      sendCommand('columnResize', { column: info.column, width: info.width });
    }
  }, [sendCommand]);

  // -- The rows the body shows right now, by index: what the server has not sent of them yet is drawn
  //    as a skeleton row, and the grid is aria-busy until it has. Updated when the range changes, not
  //    on every scrolled pixel. For a body as high as all its rows, the rows it shows are those within
  //    the scroller around it (see visiblePart). --
  const [windowRange, setWindowRange] = React.useState<{ first: number; last: number }>({ first: 0, last: -1 });
  const measureWindow = React.useCallback(() => {
    const body = scrollContainerRef.current;
    if (!body || rowHeight <= 0) return;
    const part = visiblePart(body);
    const first = part ? Math.floor(part.top / rowHeight) : 0;
    const last = part ? Math.min(totalRowCount - 1, Math.ceil(part.bottom / rowHeight) - 1) : -1;
    setWindowRange((p) => (p.first === first && p.last === last ? p : { first, last }));
  }, [rowHeight, totalRowCount]);

  // The viewport the body reports to the server: the first row it shows and how many rows fit into
  // the part of it that is visible, null while no part is.
  const viewportOf = React.useCallback((body: HTMLElement): { start: number; count: number } | null => {
    const part = rowHeight > 0 ? visiblePart(body) : null;
    if (!part) return null;
    const start = Math.floor(part.top / rowHeight);
    return { start, count: Math.ceil(part.bottom / rowHeight) - start };
  }, [rowHeight]);

  // The viewport last reported with a scroll command, null before the body reported one.
  const reportedViewportRef = React.useRef<{ start: number; count: number } | null>(null);
  React.useLayoutEffect(measureWindow, [measureWindow]);

  // Reports the viewport with a scroll command once the body comes to rest, debounced. A scroll of
  // the body itself always reports it; a change of what the body shows by other means - a resize, a
  // scroller around it scrolling - only when the viewport differs from the one reported last.
  const reportForcedRef = React.useRef(false);
  const scheduleReport = React.useCallback((force: boolean) => {
    reportForcedRef.current = reportForcedRef.current || force;
    if (scrollTimeoutRef.current !== null) {
      clearTimeout(scrollTimeoutRef.current);
    }
    scrollTimeoutRef.current = window.setTimeout(() => {
      scrollTimeoutRef.current = null;
      const forced = reportForcedRef.current;
      reportForcedRef.current = false;
      const container = scrollContainerRef.current;
      if (!container) return;
      const viewport = viewportOf(container);
      if (!viewport) return;
      const reported = reportedViewportRef.current;
      if (!forced && reported && reported.start === viewport.start && reported.count === viewport.count) return;
      reportedViewportRef.current = viewport;
      // Asks for the rows the user scrolled to, in the background: the table shows skeleton rows until they arrive.
      sendCommand('scroll', viewport, BACKGROUND_REPORT);
    }, 80);
  }, [sendCommand, viewportOf]);

  // A table that is removed reports no viewport any more.
  React.useEffect(() => () => {
    if (scrollTimeoutRef.current !== null) {
      clearTimeout(scrollTimeoutRef.current);
      scrollTimeoutRef.current = null;
    }
  }, []);

  // The header scrolls by itself only when the browser brings a focused header control into view (Tab to
  // a sort or filter button beyond the edge); the body follows, and its scroll event aligns both again.
  const handleHeaderScroll = React.useCallback(() => {
    const header = headerRef.current;
    const body = scrollContainerRef.current;
    if (header && body && body.scrollLeft !== header.scrollLeft) {
      body.scrollLeft = header.scrollLeft;
    }
  }, []);

  // -- Scroll handler --
  /** The scroll position of the body at the row height in force, for a switch of the density. */
  const scrollTopRef = React.useRef(0);
  const handleScroll = React.useCallback(() => {
    // Sync header horizontal scroll immediately.
    if (headerRef.current && scrollContainerRef.current) {
      headerRef.current.scrollLeft = scrollContainerRef.current.scrollLeft;
    }
    if (scrollContainerRef.current) {
      scrollTopRef.current = scrollContainerRef.current.scrollTop;
    }
    measureWindow();
    measureCoveredRef.current();
    scheduleReport(true);
  }, [scheduleReport, measureWindow]);

  // A body as high as all its rows shows other rows when a scroller around it scrolls. Scroll events
  // do not bubble: the listener captures them on the document, and leaves those of the body itself
  // to its own handler. A bounded body is not concerned.
  React.useEffect(() => {
    const onScroll = (event: Event) => {
      const body = scrollContainerRef.current;
      if (!body || event.target === body || isBoundedBody(body)) return;
      measureWindow();
      scheduleReport(false);
    };
    document.addEventListener('scroll', onScroll, { capture: true, passive: true });
    return () => document.removeEventListener('scroll', onScroll, { capture: true });
  }, [measureWindow, scheduleReport]);

  // A density switch changes the row height: the rows the server sends for the viewport change with
  // it. Not for the first measurement - useTokenPx starts from its fallback (36) and reaches the
  // token's value (24 in compact density) one render later; a scroll command then would only repeat
  // the window the server already sent. A height the hook has not caught up with yet is skipped, the
  // first one that matches the token is recorded without a command.
  //
  // A body scrolling itself keeps its first visible row: its scroll position is scaled by the new row
  // height over the old one. It is done before the browser paints the rows at the new height, from the
  // position the body had at the old height (the browser may already have cut it down to the lower
  // height of all rows).
  const reportedRowHeightRef = React.useRef<number | null>(null);
  React.useLayoutEffect(() => {
    if (rowHeight !== tokenPx(gridRef.current, '--tl-size-row', 36)) {
      return;
    }
    const previous = reportedRowHeightRef.current;
    reportedRowHeightRef.current = rowHeight;
    if (previous === null || previous === rowHeight) {
      return;
    }
    const body = scrollContainerRef.current;
    if (body) {
      if (isBoundedBody(body)) {
        body.scrollTop = Math.round(scrollTopRef.current * rowHeight / previous);
      }
      handleScroll();
    }
  }, [rowHeight]);

  // -- Sort handler: click or Enter on the label sorts by the column; with Shift it adds a level to the
  //    sort order. --
  const handleSort = React.useCallback((columnName: string, currentDirection: string | undefined, event: { shiftKey: boolean }) => {
    if (justResizedRef.current) return;
    let newDirection: string;
    if (!currentDirection || currentDirection === 'desc') {
      newDirection = 'asc';
    } else {
      newDirection = 'desc';
    }
    const mode = event.shiftKey ? 'add' : 'replace';
    sendCommand(CMD_SORT, { column: columnName, direction: newDirection, mode });
  }, [sendCommand]);

  // -- Row drag-and-drop handlers --

  /**
   * Starts a row drag. The payload names the row by its id and says whether the row was selected -
   * the server then drags the whole selection, which may reach beyond the rendered row window.
   */
  const handleRowDragStart = React.useCallback((row: RowState, selected: boolean, event: React.DragEvent) => {
    if (isInteractiveTarget(event.target)) {
      // A drag begun on a cell's input belongs to that input (selecting its text), not to the row.
      event.preventDefault();
      return;
    }
    writeDragPayload(event, {
      source: controlId,
      keys: [row.id],
      selection: selected,
      kind: dragKind,
    });
    const dragged = { id: row.id, selection: selected };
    // A drag cancelled before the image was taken has already ended: no row stays marked dragging.
    afterDragImage(() => { if (runningDrag()) setDraggedRow(dragged); });
  }, [controlId, dragKind]);

  // Files dragged from outside the browser, by operations of their own.
  const fileDrop = useFileDrop((event, modes) => placeAt(event, modes, dropTreeZones));

  /** Where a dragged object is, see {@link placeAt}, by the drop modes announced for its kind. */
  const dropTargetAt = React.useCallback(
    (event: React.DragEvent): { row: string | null; zone: TLDropZone } => {
      const { key, zone } = placeAt(event, dragModes(event.dataTransfer, dropModes, dropModesByKind), dropTreeZones);
      return { row: key, zone };
    }, [dropModes, dropModesByKind, dropTreeZones]);

  const handleRootDragOver = React.useCallback((event: React.DragEvent) => {
    if (columnDragging) {
      event.preventDefault();
      // Auto-scroll horizontally during column drag.
      const body = scrollContainerRef.current;
      const header = headerRef.current;
      if (!body) return;
      const rect = body.getBoundingClientRect();
      const threshold = 40;
      const speed = 8;
      if (event.clientX < rect.left + threshold) {
        body.scrollLeft = Math.max(0, body.scrollLeft - speed);
      } else if (event.clientX > rect.right - threshold) {
        body.scrollLeft += speed;
      }
      if (header) header.scrollLeft = body.scrollLeft;
      return;
    }
    // Coarse acceptance from the payload's kind alone: during a drag the payload itself is
    // unreadable, and the kind is what the table declares its accepted drags against. Whether this
    // particular drop is possible is the server's answer, given once it arrives.
    if (!dragKindAccepted(event.dataTransfer, dropAcceptsAny, dropAccepts)) {
      return;
    }
    const drag = runningDrag();
    // The browser draws the drag image around the pointer; the hint stands beside it.
    const image = drag?.image ?? NO_DRAG_IMAGE;
    hintAnchorRef.current = { x: event.clientX, y: event.clientY + image.top, height: image.bottom - image.top };
    hintMoveRef.current?.(hintAnchorRef.current);
    const target = dropTargetAt(event);
    let probe: string | null = null;
    if (drag) {
      // The payload is unreadable here, but a drag started in this document is known: ask the
      // server once per drag and target whether a drop there would be accepted.
      probe = drag.id + '|' + (target.row ?? '') + '|' + target.zone;
      let probes = probesRef.current;
      if (!probes || probes.drag !== drag.id) {
        probes = { drag: drag.id, sent: new Set() };
        probesRef.current = probes;
      }
      if (!probes.sent.has(probe)) {
        probes.sent.add(probe);
        const args: Record<string, unknown> = {
          source: drag.payload.source,
          keys: drag.payload.keys,
          selection: drag.payload.selection,
          zone: target.zone,
          drag: drag.id,
          probe,
        };
        if (target.row) {
          args.targetKey = target.row;
        }
        void sendCommand(CMD_DROP_PROBE, args, BACKGROUND_COMMAND);
      }
    }
    setDropState((previous) =>
      previous && previous.row === target.row && previous.zone === target.zone
          && previous.probe === probe
        ? previous
        : { ...target, probe });
    const verdict = probe ? dropVerdicts[probe] : undefined;
    if (verdict && !verdict.accepted) {
      // Refused: leaving the default in place makes the target refuse the drop.
      event.dataTransfer.dropEffect = 'none';
      return;
    }
    event.preventDefault();
    event.dataTransfer.dropEffect = 'move';
  }, [columnDragging, dropAcceptsAny, dropAccepts, dropTargetAt, dropVerdicts, sendCommand]);

  const handleRootDragLeave = React.useCallback((event: React.DragEvent) => {
    // Moving among the table's own descendants fires a leave on each one left behind; only leaving
    // the table itself ends the highlight.
    if (!event.currentTarget.contains(event.relatedTarget as Node | null)) {
      setDropState(null);
    }
  }, []);

  const handleRootDrop = React.useCallback((event: React.DragEvent) => {
    if (!dragKindAccepted(event.dataTransfer, dropAcceptsAny, dropAccepts)) {
      // Not a row drag: a column heading released anywhere in the table lands where its mark shows
      // (useListReorder).
      if (columnDragging) columnReorder.containerProps.onDrop?.(event);
      return;
    }
    event.preventDefault();
    event.stopPropagation();
    const payload = readDragPayload(event.dataTransfer);
    const target = dropTargetAt(event);
    setDropState(null);
    if (payload) {
      const args: Record<string, unknown> = {
        source: payload.source,
        keys: payload.keys,
        selection: payload.selection,
        zone: target.zone,
      };
      if (target.row) {
        // Named only for a drop on a row; a drop beside the rows names none.
        args.targetKey = target.row;
      }
      sendCommand(CMD_DROP, args);
    }
  }, [columnDragging, columnReorder.containerProps, dropAcceptsAny, dropAccepts, dropTargetAt, sendCommand]);

  // -- Selection handlers --
  const handleRowClick = React.useCallback((row: RowState, event: React.MouseEvent) => {
    // A click that concluded a text-selection drag inside the row copies text,
    // it does not change the row selection.
    const selection = window.getSelection();
    if (selection && !selection.isCollapsed && event.currentTarget.contains(selection.anchorNode)) {
      return;
    }
    // A click on a link is the link's alone, whatever key is held: an address opens as the browser
    // opens it, and an object link leads away, maybe to a display without this table.
    if (isLinkTarget(event.target)) {
      return;
    }
    // Give the grid keyboard focus so the table's keyboard scope becomes active - except when
    // the click landed in an interactive cell element (e.g. a text input of an editable cell),
    // which must keep the focus to stay editable.
    if (!isInteractiveTarget(event.target)) {
      gridRef.current?.focus({ preventScroll: true });
      // A plain selecting click enters the clicked cell for editing: once the row re-renders
      // editable, the focus effect moves the caret into that column's input.
      if (!isCommandKeyHeld(event) && !event.shiftKey) {
        const col = (event.target as Element)?.closest?.('[data-col]')?.getAttribute('data-col');
        pendingFocusRef.current = { index: row.index, col: col ?? undefined };
      }
    }
    // Operating a control inside a cell - a button, a checkbox, an input - is not a selection
    // gesture: the click belongs to the control. Selecting the row anyway would not only change
    // the selection the user did not ask to change; the server's re-render of the row would also
    // overwrite the value the control is sending at the same moment, and the edit would be lost.
    // A control that cannot be operated - the read-only checkbox of a row not yet editable - does
    // nothing with the click, which then selects the row as a click on its text would.
    // Where the focus of a control selects its row (see handleRowFocus), that focus has already
    // decided what a click on the control selects, also with a modifier key held.
    if (isOperableTarget(event.target) && (selectOnEditorFocus || (!isCommandKeyHeld(event) && !event.shiftKey))) {
      return;
    }
    sendCommand('select', {
      [ARG_ROW_ID]: row.id,
      ctrlKey: isCommandKeyHeld(event),
      shiftKey: event.shiftKey,
    });
  }, [sendCommand, selectOnEditorFocus]);

  // Where every row is edited at once, the row the user works in is the row the row commands act on:
  // a control of a cell taking the focus - by a click or by Tab - selects its row. The selection
  // touches neither the focus nor the control, whose pending value the command channel sends ahead of
  // the selection. Only the cells count; the box of the selection cell toggles the row on its own. A link
  // focused by a press is about to be followed, so only one reached by Tab selects its row.
  const handleRowFocus = React.useCallback((row: RowState, event: React.FocusEvent) => {
    if (!selectOnEditorFocus || selectedIndexes.has(row.index)) {
      return;
    }
    const target = event.target;
    if (!isOperableTarget(target) || !(target instanceof Element) || !target.closest('[data-col]')) {
      return;
    }
    if (isLinkTarget(target) && !target.matches(':focus-visible')) {
      return;
    }
    sendCommand(CMD_SELECT, { [ARG_ROW_ID]: row.id, [ARG_CTRL_KEY]: false, [ARG_SHIFT_KEY]: false });
  }, [selectOnEditorFocus, selectedIndexes, sendCommand]);

  // A double-click opens the row: the server selects it and runs what the view configured for an
  // activation. A double-click inside an interactive cell element belongs to that element
  // (selecting a word in a text input), so it opens nothing.
  const handleRowActivate = React.useCallback((row: RowState, event: React.MouseEvent) => {
    if (isInteractiveTarget(event.target)) {
      return;
    }
    // The click that preceded this double-click already toggled the group, and a group row has
    // nothing to open beyond that.
    if (row.groupCount != null) {
      return;
    }
    sendCommand('activate', { [ARG_ROW_ID]: row.id });
  }, [sendCommand]);

  // -- Keyboard navigation (server-resolved; see moveSelection) --
  const handleMove = React.useCallback((direction: string, extend: boolean, move: boolean) => {
    sendCommand(CMD_MOVE_SELECTION, { direction, extend, move });
  }, [sendCommand]);

  // The rows can be put into another order by the keyboard where they can be by the mouse: the table drags its rows
  // and takes their kind back in an ordered drop (before or behind a row).
  const rowsReorderable = dragEnabled && dragKind !== undefined
    && (dropAcceptsAny || dropAccepts.includes(dragKind))
    && (dropModesByKind[dragKind] ?? dropModes).includes(DROP_MODE_ORDERED);
  const handleMoveRow = React.useCallback((direction: string) => {
    sendCommand(CMD_MOVE_ROW, { direction });
  }, [sendCommand]);

  const cursorLocked = rows.some((row) => row.index === cursorIndex && row.locked);
  const handleToggleCursor = React.useCallback(() => {
    if (!cursorId || cursorLocked) {
      return;
    }
    sendCommand('select', { [ARG_ROW_ID]: cursorId, ctrlKey: isMulti, shiftKey: false });
  }, [sendCommand, cursorId, cursorLocked, isMulti]);

  const handleSelectAllRows = React.useCallback(() => {
    sendCommand(CMD_SELECT_ALL, { [ARG_SELECTED]: true });
  }, [sendCommand]);

  // Enter opens the row carrying the keyboard cursor. Declined (false) when no row does, or when
  // the focus sits in a cell element that answers Enter itself (a text input, an action button).
  const handleActivateCursor = React.useCallback(() => {
    if (!cursorId) {
      return false;
    }
    const active = document.activeElement as Element | null;
    if (active?.closest?.(FOCUSABLE_SELECTOR)) {
      return false;
    }
    sendCommand('activate', { [ARG_ROW_ID]: cursorId });
    return true;
  }, [sendCommand, cursorId]);

  // Predicate for the focus-gated table scope: active only while focus is within this table.
  const isTableFocused = React.useCallback(
    () => !!rootRef.current && rootRef.current.contains(document.activeElement),
    []
  );

  // Keep the keyboard cursor row visible as it moves through the virtualized body. A body as high as
  // all its rows does not scroll itself: the scroller around it brings the row into view. Only the
  // vertical position changes: a row is wider than the visible part of a table whose columns do not
  // fit, and the horizontal position stays where the user has scrolled it.
  const revealRow = React.useCallback((index: number) => {
    const el = scrollContainerRef.current;
    if (!el) {
      return;
    }
    const rowTop = index * rowHeight;
    const rowBottom = rowTop + rowHeight;
    if (isBoundedBody(el)) {
      if (rowTop < el.scrollTop) {
        el.scrollTop = rowTop;
      } else if (rowBottom > el.scrollTop + el.clientHeight) {
        el.scrollTop = rowBottom - el.clientHeight;
      }
      return;
    }
    // The scroller moves by where the row lies in it, whether the server has sent the row or not.
    const scroller = scrollingAncestor(el);
    if (!scroller) {
      return;
    }
    const top = el.getBoundingClientRect().top + el.clientTop + rowTop
      - (scroller.getBoundingClientRect().top + scroller.clientTop);
    if (top < 0) {
      scroller.scrollTop += top;
    } else if (top + rowHeight > scroller.clientHeight) {
      scroller.scrollTop += top + rowHeight - scroller.clientHeight;
    }
  }, [rowHeight]);
  const revealCursorRow = React.useCallback(() => {
    if (cursorIndex >= 0) {
      revealRow(cursorIndex);
    }
  }, [revealRow, cursorIndex]);

  // The table scrolls when the user is at another row, not when their row is at another place - after
  // sorting, say, or when it is displayed again after a filter was removed. A server giving the row the
  // focus has it shown wherever it is. The first display is the matter of revealSelectedRow below, which
  // leaves the page around the table where it is.
  const focusRequestId = focusRequest?.id;
  const revealedRef = React.useRef({ cursorId: '', rowHeight, focusRequestId });
  const isDisplayedRef = React.useRef(false);
  React.useEffect(() => {
    // The display begins once the row height is the token's, see the density switch above.
    const isFirst = !isDisplayedRef.current;
    if (rowHeight === tokenPx(gridRef.current, '--tl-size-row', 36)) {
      isDisplayedRef.current = true;
    }
    if (cursorIndex < 0) {
      return;
    }
    const last = revealedRef.current;
    revealedRef.current = { cursorId, rowHeight, focusRequestId };
    if (cursorId && cursorId === last.cursorId && rowHeight === last.rowHeight
        && focusRequestId === last.focusRequestId) {
      return;
    }
    if (isFirst && focusRequestId === undefined) {
      return;
    }
    revealCursorRow();
  }, [revealCursorRow, cursorIndex, cursorId, rowHeight, focusRequestId]);

  // Where Tab goes from the given row on, itself included: rows without anything to stop at are passed.
  const tabTarget = React.useCallback((from: number, forward: boolean): TabTarget => {
    const body = scrollContainerRef.current;
    const step = forward ? 1 : -1;
    for (let index = from; body && index >= 0 && index < totalRowCount; index += step) {
      const row = rows.find((r) => r.index === index);
      if (!row) {
        // The step from the cursor row is the keyboard's "next row", which the server resolves.
        return editOnSelect && index === cursorIndex + step && cursorIndex >= 0
          ? { kind: 'edit', index } : { kind: 'rows', index };
      }
      const stops = tabStopsInRow(body, row.id);
      if (editOnSelect && row.groupCount == null && !row.locked && !editableInRow(body, row.id)) {
        return { kind: 'edit', index, id: row.id };
      }
      if (stops.length > 0) {
        return { kind: 'stop', element: forward ? stops[0] : stops[stops.length - 1] };
      }
    }
    return { kind: 'out' };
  }, [rows, totalRowCount, cursorIndex, editOnSelect]);

  // Selects the row whose editors Tab goes to, or brings rows into view that the server has not sent yet, and
  // leaves the rest to the focus effect below. Answers false for a target reached without waiting, and where
  // the rows cannot be brought into view.
  const awaitTabTarget = React.useCallback((target: TabTarget, forward: boolean): boolean => {
    if (target.kind === 'rows') {
      revealRow(target.index);
      const body = scrollContainerRef.current;
      const part = body && visiblePart(body);
      const top = target.index * rowHeight;
      if (!part || top + rowHeight <= part.top || top >= part.bottom) {
        return false;
      }
      pendingFocusRef.current = { index: target.index, last: !forward, reveal: true, tab: 'rows' };
      return true;
    }
    if (target.kind !== 'edit') {
      return false;
    }
    const pending: PendingFocus = { index: target.index, last: !forward, reveal: true, tab: 'edit' };
    pendingFocusRef.current = pending;
    const answer = cursorIndex >= 0 && target.index === cursorIndex + (forward ? 1 : -1)
      ? sendCommand(CMD_MOVE_SELECTION, { direction: forward ? DIR_DOWN : DIR_UP, extend: false, move: false })
      : sendCommand(CMD_SELECT, { [ARG_ROW_ID]: target.id, ctrlKey: false, shiftKey: false });
    void answer.then(async (result) => {
      if (result === undefined || result.success === false) {
        // The row the focus is in is not left: its input is to be corrected first.
        if (pendingFocusRef.current === pending) {
          pendingFocusRef.current = null;
        }
        return;
      }
      await answeredEventsDelivered();
      pending.settled = true;
      tabSettled();
    });
    return true;
  }, [revealRow, rowHeight, cursorIndex, sendCommand]);

  // Moves the focus to where Tab goes from the given row on, when the browser cannot do it any more: the row the
  // key was pressed in is left already.
  const continueTab = React.useCallback((from: number, forward: boolean) => {
    const target = tabTarget(from, forward);
    if (awaitTabTarget(target, forward)) {
      return;
    }
    if (target.kind === 'stop') {
      focusReached(target.element, true);
      return;
    }
    const body = scrollContainerRef.current;
    if (body) {
      // Backward, a body that scrolls is a stop itself.
      (!forward && bodyScrollsRef.current ? body : nextFocusable(body, forward))?.focus();
    }
  }, [tabTarget, awaitTabTarget]);

  // Once a row has re-rendered as editable (selected via cell-click or reached via Tab-wrap), move
  // the caret into the intended cell. Runs on every server state update; a no-op until the target
  // row is both rendered and editable, so it naturally waits out the select round-trip.
  React.useEffect(() => {
    const pending = pendingFocusRef.current;
    const body = scrollContainerRef.current;
    if (!pending || !body) {
      return;
    }
    const row = rows.find((r) => r.index === pending.index);
    if (!row) {
      return;
    }
    // The row has to be editable first; until then this is a no-op and waits out the select
    // round-trip. Once it is, the request is answered - successfully or not. Tab waits only for what
    // it asked for: a row that stays without editors when it is selected - it is locked by another
    // user, or a group -, and one that was only to be sent, are left by their stops or passed.
    const editable = editableInRow(body, row.id);
    const passing = pending.tab === 'rows'
      || (!editable && pending.tab === 'edit' && pending.settled === true && cursorIndex === row.index);
    if (!editable && !passing) {
      return;
    }
    pendingFocusRef.current = null;
    // A click that opened a control of its own (a dropdown's option list, a date picker) has moved
    // the focus out of the table on purpose; taking it back would close what was just opened. The
    // clicked row has given the focus to the grid, which holds the body. A focus the server asked for
    // is taken from wherever it is - the button of the command that changed the rows, say.
    const active = document.activeElement;
    if (!pending.requested && active && active !== document.body && !gridRef.current?.contains(active)) {
      return;
    }
    if (passing) {
      const forward = !pending.last;
      const stops = tabStopsInRow(body, row.id);
      if (pending.tab === 'edit' && stops.length > 0) {
        focusReached(forward ? stops[0] : stops[stops.length - 1], true);
      } else {
        continueTab(pending.tab === 'edit' ? row.index + (forward ? 1 : -1) : row.index, forward);
      }
      return;
    }
    const input = focusTargetInRow(body, row.id, { col: pending.col, last: pending.last });
    if (!input) {
      return;
    }
    // A cell reached by Tab-wrap or requested by the server may lie outside the visible part: it is
    // brought into view - the cell, not the row, which is wider than the visible part of a table whose
    // columns do not fit. The scroll padding of the body keeps it clear of the frozen and the pinned
    // columns. A clicked cell is on screen: scrolling to it could only move the viewport away from
    // where the user is looking.
    focusReached(input, !!pending.reveal || !!pending.requested);
  }, [rows, selectedRows, cursorIndex, focusRequest, settledTabs, continueTab]);

  // The user goes on by something else than what Tab is still on the way to. What is typed after Tab into a row being
  // selected is meant for that row and stops nothing.
  const stopTabbing = React.useCallback((e: React.PointerEvent | React.KeyboardEvent) => {
    const tab = pendingFocusRef.current?.tab;
    if (tab === 'rows' || (tab === 'edit' && !('key' in e))) {
      pendingFocusRef.current = null;
    }
  }, []);

  // Tab at the end of a row, Shift+Tab at its start. Where the browser finds the next stop - in a row on the page,
  // or out of the table behind the last row - it moves the focus. The table does it where a row is edited by
  // selecting it, and where the next row has not been sent yet: the focus follows once the row is there.
  const handleBodyKeyDown = React.useCallback((e: React.KeyboardEvent) => {
    if (rowEditKeys && rowEditKey(e)) {
      // Enter saves the row of the editor, Escape discards its changes - in an editor of a row only,
      // and not while an input method composes a character. A multi-line editor keeps Enter.
      const active = e.target instanceof Element ? e.target : null;
      const cell = active && isEditorTarget(active) ? active.closest<HTMLElement>('[data-row][data-col]') : null;
      if (cell && !(e.key === 'Enter' && active instanceof HTMLTextAreaElement)) {
        e.preventDefault();
        e.stopPropagation();
        sendCommand(e.key === 'Enter' ? CMD_COMMIT_ROW : CMD_DISCARD_ROW,
          { [ARG_ROW_ID]: cell.dataset.row!, [ARG_COLUMN]: cell.dataset.col! });
        return;
      }
    }
    if (e.key !== 'Tab') {
      return;
    }
    const body = scrollContainerRef.current;
    const active = document.activeElement as HTMLElement | null;
    if (!body || !active || !body.contains(active)) {
      return;
    }
    const cell = active.closest<HTMLElement>('[data-row][data-col]');
    if (!cell) {
      return;
    }
    const rowId = cell.dataset.row!;
    const row = rows.find((r) => r.id === rowId);
    if (!row) {
      return;
    }
    const stops = tabStopsInRow(body, rowId);
    const forward = !e.shiftKey;
    if (active !== (forward ? stops[stops.length - 1] : stops[0])) {
      // Still room to move within the row: let native Tab handle it.
      return;
    }
    const pending = pendingFocusRef.current;
    if (pending?.tab === 'edit' && !pending.settled) {
      // A key held down waits for the row it has selected.
      e.preventDefault();
      return;
    }
    if (awaitTabTarget(tabTarget(row.index + (forward ? 1 : -1), forward), forward)) {
      e.preventDefault();
    }
  }, [rows, tabTarget, awaitTabTarget, sendCommand, rowEditKeys]);

  const handleCheckboxClick = React.useCallback((row: RowState) => {
    // The box is no stop of its own (tabindex -1): the keyboard stays with the grid, whose cursor
    // follows the selection.
    gridRef.current?.focus({ preventScroll: true });
    const { command, args } = checkboxCommand(selectedIndexes.has(row.index), subtreeByIndex.get(row.index));
    sendCommand(command, { [ARG_ROW_ID]: row.id, ...args });
  }, [sendCommand, selectedIndexes, subtreeByIndex]);

  const handleSelectAll = React.useCallback(() => {
    sendCommand(CMD_SELECT_ALL, { [ARG_SELECTED]: selectAllState !== SELECTION_ALL });
  }, [sendCommand, selectAllState]);

  // -- Expand handler --
  const handleExpand = React.useCallback((row: RowState, expanded: boolean, event: React.MouseEvent) => {
    event.stopPropagation();
    sendCommand('expand', { [ARG_ROW_ID]: row.id, expanded });
  }, [sendCommand]);

  // Right and left at the cursor: open or close its tree or group row; where there is nothing to open
  // or close, scroll the body sideways by a control's width.
  const handleExpandCursor = React.useCallback((expanded: boolean) => {
    const row = rows.find((r) => r.index === cursorIndex);
    if (row?.expandable && row.expanded !== expanded) {
      sendCommand('expand', { [ARG_ROW_ID]: row.id, expanded });
      return;
    }
    const body = scrollContainerRef.current;
    if (body) {
      body.scrollLeft += expanded ? columnsButtonWidth : -columnsButtonWidth;
    }
  }, [rows, cursorIndex, sendCommand, columnsButtonWidth]);

  // -- Context menu enclosing the table --

  // The menu is told the row it is requested on, and gets the event itself afterwards. A group row stands for no
  // object, so the menu opens on it as on the empty area. Without such a menu, nothing is sent.
  const menuTargetKey = (id: string) => controlId + ':' + id;
  const reportMenuRow = (id: string, at: { x: number; y: number }) => {
    if (rows.find((r) => r.id === id)?.groupCount != null) {
      return;
    }
    announceMenuTarget(menuTargetKey(id), at);
    sendCommand(CMD_CONTEXT_MENU, { [ARG_ROW_ID]: id });
  };

  const handleRowContextMenu = (row: RowState, event: React.MouseEvent) => {
    // An event of something portaled out of the row reaches it through the React tree only.
    if (reportsContextMenu && event.currentTarget.contains(event.target as Node)) {
      reportMenuRow(row.id, { x: event.clientX, y: event.clientY });
    }
  };

  // The key asks for the menu of the row the focus is in, or of the cursor row while the grid has the focus. That
  // row may be scrolled away: it is brought back first, and the menu stands where it lies.
  const handleContextKey = (event: React.KeyboardEvent) => {
    const target = event.target as Element;
    const body = scrollContainerRef.current;
    if (!reportsContextMenu || !isContextMenuKey(event) || !body) {
      return;
    }
    const focused = body.contains(target) ? target.closest<HTMLElement>('[data-drop-row]') : null;
    if (focused) {
      const r = focused.getBoundingClientRect();
      reportMenuRow(focused.dataset.dropRow!, { x: Math.max(r.left, body.getBoundingClientRect().left), y: r.bottom });
    } else if (cursorId && (target === event.currentTarget || target === body)) {
      revealCursorRow();
      const r = body.getBoundingClientRect();
      reportMenuRow(cursorId, { x: r.left, y: r.top + body.clientTop + (cursorIndex + 1) * rowHeight - body.scrollTop });
    }
  };

  // -- Column context menu handlers --

  // Whether an event reaching a heading is a request for the menu of its column. An event of something portaled out
  // of the heading (the popover of the view) reaches the heading through the React tree only: it is not the
  // heading's. Nor is one of the gear a pinned last heading carries (`tl-table__columns`): the gear belongs to the
  // table, not to that column.
  const isHeadingEvent = (event: React.SyntheticEvent): boolean => {
    const target = event.target as Node;
    if (!event.currentTarget.contains(target)) {
      return false;
    }
    const element = target instanceof Element ? target : target.parentElement;
    return !element?.closest('.tl-table__columns');
  };

  const handleColumnContextMenu = (colIdx: number, event: React.MouseEvent) => {
    if (!isHeadingEvent(event)) {
      return;
    }
    event.preventDefault();
    // A column offering nothing keeps no request: one standing would open by itself as soon as the column offers
    // something (a freezing or grouping changed elsewhere).
    if (columnMenuEntries(colIdx).length === 0) {
      return;
    }
    // The heading has a menu of its own: one enclosing the table stays closed.
    event.stopPropagation();
    setContextMenu({ x: event.clientX, y: event.clientY, colIdx });
  };

  // The keyboard reaches the same menu as the pointer, hanging off the heading cell itself: it stays with the
  // column when the table scrolls, and the focus returns to what had it (sort button, funnel or resizer) on
  // closing. The cell takes no focus, so the key arrives from one of those by bubbling.
  const handleColumnContextKey = (colIdx: number, event: React.KeyboardEvent) => {
    if (!isContextMenuKey(event) || !isHeadingEvent(event)) {
      return;
    }
    event.preventDefault();
    event.stopPropagation();
    if (columnMenuEntries(colIdx).length === 0) {
      return;
    }
    setContextMenu({ element: event.currentTarget as HTMLElement, colIdx });
  };

  // The entries of the menu of a column, computed once: the menu renders this list and opens only when it is not
  // empty (an empty box would open otherwise), so what is shown and whether it opens cannot drift apart.
  const columnMenuEntries = (colIdx: number): Array<{ key: string; label: string; onSelect: () => void }> => {
    const column = columns[colIdx];
    const entries: Array<{ key: string; label: string; onSelect: () => void }> = [];
    if (colIdx + 1 !== configuredFrozenCount && !column?.pinnedEnd) {
      entries.push({ key: 'freezeUpTo', label: i18n['js.table.freezeUpTo'], onSelect: handleFreezeUpTo });
    }
    if (configuredFrozenCount > 0) {
      entries.push({ key: 'unfreezeAll', label: i18n['js.table.unfreezeAll'], onSelect: handleUnfreezeAll });
    }
    if (column && !column.pinnedEnd) {
      entries.push({
        key: 'fitColumn', label: i18n['js.table.fitColumn'],
        onSelect: () => { fitColumnToContent(column.name); setContextMenu(null); },
      });
    }
    // A click on the heading only switches the direction, so the sort by a column is removed here: the column alone
    // leaves the sort order; without a column left, the rows stand in the order the table is defined with.
    if (column?.sortDirection) {
      entries.push({
        key: 'unsortColumn', label: i18n['js.table.unsortColumn'],
        onSelect: () => { sendCommand(CMD_SORT, { column: column.name, mode: SORT_MODE_REMOVE }); setContextMenu(null); },
      });
    }
    // Grouping by a further column adds it as the innermost group level; removing the grouping by a column removes
    // its level alone, the other levels stay.
    if (column?.groupable && !chosenGrouping.includes(column.name)) {
      entries.push({
        key: 'groupBy', label: i18n[chosenGrouping.length > 0 ? 'js.table.groupByAlso' : 'js.table.groupBy'],
        onSelect: () => handleGroup((columns) => [...columns.filter((name) => name !== column.name), column.name]),
      });
    }
    if (column && chosenGrouping.includes(column.name)) {
      entries.push({
        key: 'ungroupColumn', label: i18n['js.table.ungroupColumn'],
        onSelect: () => handleGroup((columns) => columns.filter((name) => name !== column.name)),
      });
    }
    if (chosenGrouping.length > 0) {
      entries.push({ key: 'ungroup', label: i18n['js.table.ungroup'], onSelect: () => handleGroup(() => NO_GROUPING) });
    }
    return entries;
  };

  const handleFreezeUpTo = React.useCallback(() => {
    if (!contextMenu) return;
    sendCommand('setFrozenColumnCount', { count: fullCount(contextMenu.colIdx + 1) });
    setContextMenu(null);
  }, [contextMenu, sendCommand, fullCount]);

  const handleUnfreezeAll = React.useCallback(() => {
    sendCommand('setFrozenColumnCount', { count: 0 });
    setContextMenu(null);
  }, [sendCommand]);

  /** Changes the columns the rows are grouped by, outermost group level first; none shows them ungrouped. */
  const handleGroup = React.useCallback((change: (columns: string[]) => string[]) => {
    editGrouping(CMD_GROUP, change, (columns) => ({ [ARG_COLUMNS]: columns }));
    setContextMenu(null);
  }, [editGrouping]);

  // -- Frozen column splitter: drag the boundary of the frozen area onto another column border. --
  const handleFrozenSplitStart = React.useCallback((event: React.PointerEvent) => {
    event.preventDefault();
    event.stopPropagation();
    const area = frameRef.current;
    const header = headerRef.current;
    if (!area || !header) {
      return;
    }

    // The boundary snaps to a column border that is on screen right now. Measuring the rendered
    // header cells covers the frozen columns (sticky, at their fixed offsets) and the scrolled ones
    // alike, and it keeps the frozen area from growing wider than the visible table: a border that
    // has scrolled out of view is no candidate.
    const areaWidth = area.clientWidth;
    const options: { x: number; count: number }[] = [{ x: 0, count: 0 }];
    header.querySelectorAll<HTMLElement>('[data-col-idx]').forEach((cell) => {
      const colIdx = Number(cell.dataset.colIdx);
      if (columns[colIdx]?.pinnedEnd) {
        // A pinned column is fixed to the other edge: the frozen area never reaches it.
        return;
      }
      const x = cell.getBoundingClientRect().right - area.getBoundingClientRect().left;
      if (x > 0 && x <= areaWidth) {
        options.push({ x, count: colIdx + 1 });
      }
    });

    let target = { x: frozenWidth, count: configuredFrozenCount };
    startPointerDrag(event, {
      cursor: 'col-resize',

      onMove: (e) => {
        const x = e.clientX - area.getBoundingClientRect().left;
        target = options.reduce(
          (best, option) => (Math.abs(option.x - x) < Math.abs(best.x - x) ? option : best), options[0]);
        setFrozenPreview(target);
      },

      onEnd: () => {
        setFrozenPreview(null);
        if (target.count !== configuredFrozenCount) {
          sendCommand('setFrozenColumnCount', { count: fullCount(target.count) });
        }
      },

      onCancel: () => {
        // The boundary the preview shows is not reported: the frozen area stays as it is.
        setFrozenPreview(null);
      },
    });
  }, [columns, frozenWidth, configuredFrozenCount, sendCommand, fullCount]);

  // -- Filter handler: open the server-side filter dialog for a column. --
  const handleOpenFilter = React.useCallback((columnName: string, event: React.MouseEvent) => {
    event.stopPropagation();
    event.preventDefault();
    sendCommand('openFilter', { column: columnName });
  }, [sendCommand]);

  // -- Columns: the gear opens the popover of the columns of this table; its entries are these commands. --
  // The server builds the column selection (`columnSelection`, a child control) when the popover opens and releases it
  // when the popover closes. Every gesture in it changes the table at once.
  const handleOpenColumns = React.useCallback(() => {
    sendCommand('openColumns', {});
  }, [sendCommand]);
  const handleCloseColumns = React.useCallback(() => {
    sendCommand('closeColumns', {});
  }, [sendCommand]);
  const handleResetView = React.useCallback(() => {
    sendCommand('resetView', {});
  }, [sendCommand]);
  // The gear is there where the popover has something to offer: the column selection or the reset.
  const hasViewButton = columnSelect || canReset;
  const viewButton = (inCell: boolean) => hasViewButton && (
    <TableViewButton
      inCell={inCell}
      canReset={canReset}
      columnSelect={columnSelect}
      columnSelection={state.columnSelection ?? null}
      onColumns={handleOpenColumns}
      onColumnsClose={handleCloseColumns}
      onReset={handleResetView}
    />
  );

  // -- Filter bar: named filters, the cross-column search, saving the current criteria. --

  // The typed term is held locally while a send is pending: the input stays responsive between
  // round-trips, and the echoed server state cannot move the caret while the user is still typing.
  const [searchDraft, setSearchDraft] = React.useState(serverSearch);
  // The term typed and not yet sent; null when nothing waits.
  const searchPendingRef = React.useRef<string | null>(null);
  const searchTimeoutRef = React.useRef<number | null>(null);
  const flushSearchRef = React.useRef<() => Promise<void>>(() => Promise.resolve());
  // Identity-stable wrapper for the command channel: while a term waits, every action command
  // (also of other controls) sends it first, so a click on a preset chip or a sort header within
  // the pause cannot overtake the search - the same mechanism the debounced form fields use.
  const stableFlushSearchRef = React.useRef<() => Promise<void>>(() => flushSearchRef.current());

  React.useEffect(() => {
    if (searchPendingRef.current === null) {
      setSearchDraft(serverSearch);
    }
  }, [serverSearch]);

  const searchControl = React.useContext(TLControlContext);

  const sendSearch = React.useCallback((term: string): Promise<void> => {
    if (searchTimeoutRef.current !== null) {
      clearTimeout(searchTimeoutRef.current);
      searchTimeoutRef.current = null;
    }
    unregisterPendingFlush(stableFlushSearchRef.current);
    searchPendingRef.current = null;
    // Noted in the state like the value of a field, so that a term the server refuses is replaced by the one it holds.
    searchControl?.store.applyPatch({ search: term });
    return sendCommand('search', { term }).then(() => undefined);
  }, [sendCommand, searchControl]);

  // Sends the waiting term, if any: on leaving the field, before another command, and on unmount.
  flushSearchRef.current = () => {
    const pending = searchPendingRef.current;
    return pending === null ? Promise.resolve() : sendSearch(pending);
  };

  // A table that goes away within the pause still sends what was typed instead of dropping it.
  React.useEffect(() => () => { void flushSearchRef.current(); }, []);

  const handleSearchChange = React.useCallback((term: string) => {
    setSearchDraft(term);
    searchPendingRef.current = term;
    registerPendingFlush(stableFlushSearchRef.current);
    if (searchTimeoutRef.current !== null) {
      clearTimeout(searchTimeoutRef.current);
    }
    searchTimeoutRef.current = window.setTimeout(() => { void flushSearchRef.current(); }, SEARCH_DEBOUNCE_MS);
  }, []);

  const handleSearchBlur = React.useCallback(() => { void flushSearchRef.current(); }, []);

  const handleSearchKeyDown = React.useCallback((event: React.KeyboardEvent<HTMLInputElement | HTMLTextAreaElement>) => {
    // The Enter that ends a composition is the input method's: the term is not finished yet.
    if (event.key === 'Enter' && !isCompositionKey(event.nativeEvent)) {
      // Sends the term without waiting out the pause; the scope default must not also fire.
      event.preventDefault();
      sendSearch(event.currentTarget.value);
    }
  }, [sendSearch]);

  // Clicking a chip applies its criteria; clicking the active one withdraws them, so the chip
  // reads as a switch rather than as a command that can only be undone elsewhere.
  const handleNamedFilter = React.useCallback((id: string) => {
    if (id === activeNamedFilter) {
      sendCommand('clearFilter', {});
    } else {
      sendCommand('applyNamedFilter', { id });
    }
  }, [activeNamedFilter, sendCommand]);

  // The name being typed for a filter to save; null while the save affordance is a plain button.
  const [saveName, setSaveName] = React.useState<string | null>(null);
  const searchInputRef = React.useRef<HTMLInputElement>(null);
  const filterBarRef = React.useRef<HTMLDivElement>(null);

  // A deleted filter's chip vanishes with its focused remove button once the server has dropped it:
  // the focus goes to the neighbour's remove button (same place, else the one before), without any
  // to the search, else to the grid - the same hand-over as the select's chips.
  const noteFilterRemoval = useFocusAfterRemove(
    namedFilters,
    () => chipFocusTargets(filterBarRef.current, FILTER_CHIP_ATTR),
    () => searchInputRef.current ?? gridRef.current,
  );

  const handleDeleteNamedFilter = React.useCallback((id: string, event: React.SyntheticEvent<HTMLElement>) => {
    event.stopPropagation();
    const removable = namedFilters.filter((named) => named.deletable);
    noteFilterRemoval(removable.findIndex((named) => named.id === id), event.currentTarget);
    sendCommand('deleteNamedFilter', { id });
  }, [namedFilters, noteFilterRemoval, sendCommand]);
  const saveButtonRef = React.useRef<HTMLButtonElement>(null);
  // Whether closing the save form took the focus with it: the form's input and buttons vanish.
  const saveFocusReturnRef = React.useRef(false);

  // Closes the save form and hands the focus back to the button that opened it (WCAG 2.4.3).
  const closeSaveForm = React.useCallback(() => {
    saveFocusReturnRef.current = true;
    setSaveName(null);
  }, []);

  // Once the form is gone, the focus goes to the save button, or to the grid where the table offers
  // no saving any more; it must not fall to the document body.
  React.useLayoutEffect(() => {
    if (saveName !== null || !saveFocusReturnRef.current) {
      return;
    }
    saveFocusReturnRef.current = false;
    (saveButtonRef.current ?? gridRef.current)?.focus();
  }, [saveName, filterSaving]);

  const handleSaveSubmit = React.useCallback(() => {
    const name = (saveName ?? '').trim();
    if (!name) {
      return;
    }
    sendCommand('saveNamedFilter', { filterName: name });
    closeSaveForm();
  }, [saveName, sendCommand, closeSaveForm]);

  const handleSaveKeyDown = React.useCallback((event: React.KeyboardEvent<HTMLInputElement | HTMLTextAreaElement>) => {
    // The keys of a composition are the input method's: Enter ends it, Escape cancels it.
    if (isCompositionKey(event.nativeEvent)) {
      return;
    }
    if (event.key === 'Enter') {
      event.preventDefault();
      handleSaveSubmit();
    } else if (event.key === 'Escape') {
      // Stops the enclosing dialog/window from reading the Escape as "close me".
      event.preventDefault();
      closeSaveForm();
    }
  }, [handleSaveSubmit, closeSaveForm]);

  // -- Computed values --
  const tableWidth = columns.reduce((sum, col) => sum + getColWidth(col), 0)
    + (isMulti ? checkboxWidth : 0);

  // A table ending in a pinned column has a heading without a label there, so the column button
  // goes into that heading: it then needs no room of its own, and the pinned column reaches the
  // right edge of the table.
  const cogInHeaderCell = columns.length > 0 && !!columns[columns.length - 1].pinnedEnd;

  // Without such a heading, both the header row and the body end this much behind the last column,
  // keeping the column button clear of it: otherwise the button covers the last column's funnel as
  // soon as the columns fill the available width, and that filter cannot be opened at all. The
  // button is a control-sized square (size-control); the reserve applies to the body as well so that
  // scrolling to the right end frees the funnel there, too.
  // Kept as padding rather than width: the cells live in the content box, so the reserve widens the
  // scroll range without offering the last cell space to grow into and without a sticky cell -
  // confined to the content box - ever reaching underneath the button. The design system sizes every
  // box as border-box, so a minimum width given for a row includes its padding: it must add the
  // reserve to the width of the columns, or a table wider than its viewport loses the reserve.
  const buttonReserve = !cogInHeaderCell && hasViewButton ? columnsButtonWidth : 0;

  // Whether columns run on underneath the column button: the table is wider than its header and
  // not scrolled to its right end. The header then fades out in front of the button, so the column
  // cut off there reads as scrolled out of view rather than as a heading the button covers by
  // mistake.
  const [columnsCovered, setColumnsCovered] = React.useState(false);
  const measureCovered = React.useCallback(() => {
    const header = headerRef.current;
    if (!header || buttonReserve === 0) {
      setColumnsCovered(false);
      return;
    }
    const columnsEnd = tableWidth - header.scrollLeft;
    const covered = columnsEnd > header.clientWidth - buttonReserve + 0.5;
    setColumnsCovered((previous) => (previous === covered ? previous : covered));
  }, [tableWidth, buttonReserve]);
  measureCoveredRef.current = measureCovered;
  // Measured again whenever what it depends on changes - a column resize changes the table width
  // with every pointer move - while the observer of the header's size stays one for the table's
  // lifetime, reaching the current measurement through the ref.
  React.useLayoutEffect(() => {
    measureCovered();
  }, [measureCovered]);
  React.useLayoutEffect(() => {
    const header = headerRef.current;
    if (!header) {
      return;
    }
    const observer = new ResizeObserver(() => measureCoveredRef.current());
    observer.observe(header);
    return () => observer.disconnect();
  }, []);

  const allSelected = selectAllState === SELECTION_ALL;
  const someSelected = selectAllState === SELECTION_SOME;

  // The cursor row as the grid's active descendant: only while it is rendered - the body renders
  // exactly the rows the server sent - and within the visible part of the body; otherwise the grid
  // keeps the ring itself (base.css). A reference to a row that is not there, or scrolled out of
  // sight, would hide the focus (WCAG 2.4.7).
  const cursorRendered = cursorIndex >= 0
    && cursorIndex >= windowRange.first && cursorIndex <= windowRange.last
    && rows.some((r) => r.index === cursorIndex);

  // The rows of the visible window the server has not sent yet: skeleton rows of row height.
  const sentIndexes = new Set(rows.map((r) => r.index));
  const missing: number[] = [];
  for (let i = windowRange.first; i <= windowRange.last; i++) {
    if (!sentIndexes.has(i)) missing.push(i);
  }

  // The server keeps the window of the body that showed the table last, also when the page is
  // reloaded or the table mounted again: the body then starts at the top, while the server sends the
  // rows it scrolled to before. The body scrolls back to the first row of that window once the row
  // height is the token's (see the density switch above) and the body can scroll that far: the
  // containers fill only a render after the table reports filling (fill.ts), so on its first layout
  // the body is as high as its rows and cannot scroll at all. A body that does not get there within
  // RESTORE_TIMEOUT_MS - the scroll range has shrunk - scrolls as far as it can. Should the rows sent
  // still not cover what the body shows, the body reports its window, which no scroll event does when
  // the position stays.
  //
  // Afterwards, a change of the body's height reports the viewport again as soon as it differs from
  // the one reported last: the server keeps sending the rows of the viewport reported last with
  // every update, so a viewport measured before the body was bounded would otherwise stay the
  // window of the table. The command goes through the debounce of the scroll handler, so a resize
  // sends one when it comes to rest.
  const scrollRestoredRef = React.useRef(false);
  const restoreTimedOutRef = React.useRef(false);
  const restoreScrollRef = React.useRef<() => void>(() => {});

  // The window kept by the server begins with a whole row, and this body may be lower than the one before: the
  // selected row that was in view is shown again. One the user had scrolled away from stays out of view.
  const revealSelectedRow = () => {
    const body = scrollContainerRef.current;
    const { start, count } = shownRowsRef.current;
    const wasShown = (index: number) => index >= start && index < start + count;
    const index = selectedIndexes.has(cursorIndex) && wasShown(cursorIndex) ? cursorIndex : selectedRows.find(wasShown);
    if (body && scrollRestoredRef.current && isBoundedBody(body) && index !== undefined) {
      revealRow(index);
    }
  };
  const entries = React.useMemo(() => ({}), [rows, selectedRows]);
  const showSelectedRow = useRevealOnDisplay(scrollContainerRef, entries, revealSelectedRow);

  restoreScrollRef.current = () => {
    const body = scrollContainerRef.current;
    if (scrollRestoredRef.current) {
      // The body changed its height: the window measured before is stale.
      measureWindow();
      scheduleReport(false);
      return;
    }
    if (!body || rowHeight !== tokenPx(gridRef.current, '--tl-size-row', 36)) {
      return;
    }
    const target = Math.min(scrollStart, Math.max(0, totalRowCount - 1)) * rowHeight;
    const range = body.scrollHeight - body.clientHeight;
    if (target > range && !restoreTimedOutRef.current) {
      return;
    }
    scrollRestoredRef.current = true;
    if (target > 0) {
      body.scrollTop = Math.min(target, Math.max(0, range));
    }
    showSelectedRow();
    measureWindow();
    const viewport = viewportOf(body);
    if (viewport) {
      const last = Math.min(totalRowCount, viewport.start + viewport.count);
      for (let i = viewport.start; i < last; i++) {
        if (!sentIndexes.has(i)) {
          scheduleReport(true);
          return;
        }
      }
    }
    // The rows sent cover the body: the server's window serves as the one reported. A body that
    // shows no rows yet reports its viewport once it does.
    reportedViewportRef.current = viewport;
  };
  React.useLayoutEffect(() => {
    if (!scrollRestoredRef.current) {
      restoreScrollRef.current();
    }
  });
  React.useEffect(() => {
    const body = scrollContainerRef.current;
    if (!body) {
      return;
    }
    // The body gets its height from the containers filling, without a render of the table.
    const observer = new ResizeObserver(() => {
      restoreScrollRef.current();
      measureBodyScrolls();
    });
    observer.observe(body);
    const timeout = window.setTimeout(() => {
      restoreTimedOutRef.current = true;
      restoreScrollRef.current();
    }, RESTORE_TIMEOUT_MS);
    return () => {
      observer.disconnect();
      clearTimeout(timeout);
    };
  }, []);

  // Where a cell sits relative to the scrolling area: frozen at the start, pinned at the end. A state
  // of its location (data-tl-state), not of the user's handling of it.
  const placeOf = (colIdx: number) => {
    const col = columns[colIdx];
    const isFrozen = colIdx < frozenColumnCount;
    const isPinned = !!col.pinnedEnd && colIdx >= firstShownPinIdx;
    return {
      isFrozen,
      isPinned,
      words: [
        isFrozen && 'frozen',
        colIdx === frozenColumnCount - 1 && 'frozen-last',
        isPinned && 'pinned',
        isPinned && colIdx === firstShownPinIdx && 'pinned-first',
      ],
    };
  };

  // The width a cell takes: the last column the user arranges takes the space left over, in the
  // heading exactly as in the rows; the configured width is the flex basis, so cell and heading are
  // the same width whatever either of them holds.
  const widthStyle = (colIdx: number, w: number, isFrozen: boolean): React.CSSProperties =>
    colIdx === lastUnpinnedIdx && !isFrozen ? { flex: `1 0 ${w}px`, minWidth: w } : { width: w, minWidth: w };

  // How far the value of a group runs along its header row, as the end (exclusive) of the columns
  // its cell covers, and their width together. The cell of the first column spans itself and the
  // columns after it that are not pinned and aggregate nothing - it stops in front of the first
  // column that shows an aggregate in the group row, as text runs on into empty cells of a
  // spreadsheet. The same for every group row, so it is computed from the columns, not per row.
  // With frozen columns the cell ends with them: it sticks to the start with them, and a sticky cell
  // nearly as wide as the row scrolls away with it instead (the group value vanished), while an
  // aggregate behind it would slide underneath.
  const groupSpan = (() => {
    let end = Math.min(1, columns.length);
    const limit = frozenColumnCount > 0 ? Math.min(frozenColumnCount, columns.length) : columns.length;
    while (end > 0 && end < limit && !columns[end].pinnedEnd && !columns[end].aggregate) {
      end++;
    }
    let width = 0;
    for (let i = 0; i < end; i++) {
      width += getColWidth(columns[i]);
    }
    return { end, width };
  })();

  // The sort order as the heading announces it. WAI-ARIA knows no levels: aria-sort names the first
  // level only, and only there (APG sortable table); every other heading leaves it out.
  const ariaSort = (col: ColumnState): 'ascending' | 'descending' | undefined => {
    if (!col.sortable || !col.sortDirection || (col.sortPriority ?? 1) > 1) return undefined;
    return col.sortDirection === 'asc' ? 'ascending' : 'descending';
  };

  // The marker the server's verdict names, at the row it names; a refusal at the hovered row.
  const dropWord = (row: RowState) => {
    if (!dropState) return fileDrop.itemState(row.id);
    if (dropRefused) return dropState.row === row.id ? 'drop-refused' : undefined;
    return dropMarker && dropMarker !== 'control' && dropMarkerKey === row.id ? DROP_MARKER_STATE[dropMarker] : undefined;
  };
  const draggedWord = (row: RowState) =>
    draggedRow && (row.id === draggedRow.id || (draggedRow.selection && isSelected(row))) ? 'dragging' : undefined;

  return (
    <KeyboardScopeProvider active={isTableFocused} label={i18n[KEY_TABLE_LABEL]}>
    <TableKeyBindings
      isMulti={isMulti}
      cursorIndex={cursorIndex}
      onMove={handleMove}
      onToggle={handleToggleCursor}
      onSelectAll={handleSelectAllRows}
      onActivate={handleActivateCursor}
      onExpand={handleExpandCursor}
      onGrid={isGridFocused}
      inEditor={isEditorFocused}
      expandable={treeMode || grouping.length > 0}
      onMoveRow={rowsReorderable ? handleMoveRow : undefined}
    />
    <div ref={rootRef} id={controlId}
      className={rootClassName(state, 'tl-table', fillClass)}
      // The look of the table the person chose in the user menu: its stripes and column lines. The package styles by
      // these attributes; the density comes from the page and reaches the row height (useTokenPx above).
      data-tl-striped={viewStriped ? '' : undefined}
      data-tl-column-lines={viewColumnLines ? '' : undefined}
      data-tl-state={stateAttr(flowing && 'flowing', dropState && (dropRefused
          ? dropState.row === null && 'drop-refused'
          : dropMarker === 'control' && 'drop-onto'), fileDrop.rootState)}
      aria-busy={fileDrop.busy || undefined}
      onDragOver={(event) => {
        fileDrop.onDragOver(event);
        handleRootDragOver(event);
      }}
      onDragLeave={(event) => {
        fileDrop.onDragLeave(event);
        handleRootDragLeave(event);
      }}
      onDrop={(event) => {
        fileDrop.onDrop(event);
        handleRootDrop(event);
      }}
    >
      {fileDrop.overlay}
      {/* Why the target under the running drag refuses it: a tl-popover in the document body, so that
          neither the table's scrolling nor its clipping can hide it. */}
      {dropRefused && dropVerdict?.reason && (
        <DropHint reason={dropVerdict.reason} start={hintAnchorRef.current} moveRef={hintMoveRef} />
      )}
      {/* Filter bar above the headings: the named criteria as removable chips, the cross-column
          search, and saving the current criteria under a name. Outside both scrollers, so it
          neither scrolls with the columns nor takes part in the header/body width alignment. */}
      {filterBar && (
        <div ref={filterBarRef} className="tl-table__filter-bar">
          {namedFilters.length > 0 && (
            <FilterPresets
              presets={namedFilters}
              activeId={activeNamedFilter}
              densityKey={String(rowHeight)}
              chipAttr={FILTER_CHIP_ATTR}
              moreText={i18n['js.table.morePresets']}
              clearText={i18n['js.table.clearPreset']}
              deleteLabel={i18n['js.table.deleteFilter']}
              onToggle={handleNamedFilter}
              onDelete={handleDeleteNamedFilter}
            />
          )}
          {/* The search and its buttons after it wrap only as a whole. */}
          <div className="tl-table__search-group">
          <SearchField
            className="tl-table__search"
            tooltip={i18n['js.table.searchHint']}
            label={i18n['js.table.searchHint']}
            placeholder={i18n['js.table.search']}
            inputRef={searchInputRef}
            value={searchDraft}
            onChange={handleSearchChange}
            onClear={() => {
              setSearchDraft('');
              sendSearch('');
            }}
            onKeyDown={handleSearchKeyDown}
            onBlur={handleSearchBlur}
          />
          {filterSaving && (saveName === null ? (
            <Button
              ref={saveButtonRef}
              label={i18n['js.table.saveFilter']}
              image={ICON_SAVE}
              display="icon-only"
              appearance="ghost"
              onClick={() => setSaveName('')}
            />
          ) : (
            <span className="tl-table__save">
              <TextInput
                autoFocus
                placeholder={i18n['js.table.filterName']}
                aria-label={i18n['js.table.filterName']}
                value={saveName}
                onChange={setSaveName}
                onKeyDown={handleSaveKeyDown}
              />
              <Button
                label={i18n['js.table.saveFilter']}
                image={ICON_CONFIRM}
                display="icon-only"
                appearance="ghost"
                disabled={!saveName.trim()}
                onClick={handleSaveSubmit}
              />
              <Button
                label={i18n['js.table.cancelSave']}
                image={ICON_CANCEL}
                display="icon-only"
                appearance="ghost"
                onClick={closeSaveForm}
              />
            </span>
          ))}
          </div>
        </div>
      )}

      {/* The frame holds the grid and what lies over it without being a cell: the column selection
          above the body's vertical scrollbar, the grip of the frozen area and its preview. */}
      <div className="tl-table__frame" ref={frameRef}>
      <div
        ref={gridRef}
        className="tl-table__grid"
        role={treegrid ? 'treegrid' : 'grid'}
        // Heading plus rows; an empty table counts its status row (aria-rowindex 2).
        aria-rowcount={Math.max(totalRowCount, 1) + 1}
        aria-colcount={columns.length + (isMulti ? 1 : 0)}
        aria-multiselectable={isMulti || undefined}
        aria-busy={missing.length > 0 || undefined}
        aria-activedescendant={cursorRendered ? rowId(cursorIndex) : undefined}
        tabIndex={0}
        {...keyboardEntryProps()}
        onKeyDown={handleContextKey}
        onKeyDownCapture={stopTabbing}
        onPointerDownCapture={stopTabbing}
        {...keepFocus}
      >
      <div className="tl-table__header" ref={headerRef} role="rowgroup" onScroll={handleHeaderScroll}
        data-tl-state={stateAttr(columnsCovered && 'covered')}>
        {/* Fills the header even when the columns are narrower: a cell sticking to the right edge
            cannot leave its row, so a row ending with the last column would hold the pinned cells
            back from that edge. The reserve is padding, which a sticky cell never enters. */}
        <div className="tl-table__header-row tl-type-label-strong" role="row" aria-rowindex={1}
          data-tl-axis="horizontal" {...columnReorder.containerProps}
          style={{ minWidth: tableWidth + buttonReserve + scrollbarWidth, paddingRight: buttonReserve + scrollbarWidth }}>
          {isMulti && (
            <div role="columnheader"
              className="tl-table__header-cell tl-table__select"
              data-tl-state={stateAttr(configuredFrozenCount > 0 && 'frozen', dropInto === true && frozenBlock > 0 && 'drop-target')}
              style={{ width: checkboxWidth, minWidth: checkboxWidth, ...(configuredFrozenCount > 0 ? { left: 0 } : {}) }}
            >
              <Checkbox
                small
                aria-label={i18n[KEY_SELECT_ALL]}
                checked={allSelected}
                indeterminate={someSelected}
                onChange={handleSelectAll}
              />
            </div>
          )}
          {columns.map((col, colIdx) => {
            const w = getColWidth(col);
            const { isFrozen, isPinned, words } = placeOf(colIdx);
            // On a touch screen the grip of the column before reaches into the start of this heading, where
            // no control sits (tl-table__resize-lead): only between two columns that scroll together, so
            // that the grip always stands at the border of the column it resizes.
            const before = colIdx > 0 ? columns[colIdx - 1] : null;
            const leadOf = before != null && !isPinned && !placeOf(colIdx - 1).isPinned
              && placeOf(colIdx - 1).isFrozen === isFrozen ? before : null;
            const movable = isReorderable(col);
            // Alt + arrow works from the sort button, the filter button or the width handle (it rises to the cell).
            // The hook's label would replace the name of the sort button ("Move B" for "B"), so it is left out.
            const { ref: moveRef, 'aria-label': _moveLabel, onKeyDown: moveKey, ...moveHandle }
              = movable ? columnReorder.handleProps(colIdx) : {} as ReturnType<typeof columnReorder.handleProps>;
            const sortIcon = col.sortDirection === 'asc' ? ICON_SORT_ASC : ICON_SORT_DESC;
            // A label cut off by its ellipsis offers its full text by itself (tooltip host, master
            // #29752); only a tooltip the column declares is set here.
            const label = (
              <>
                <span id={columnLabelId(controlId, col.name)} className="tl-table__label tl-type-overline" {...tooltipProps(col.tooltip)}>{col.label}</span>
                {col.required && <span className="tl-table__required" aria-hidden="true">*</span>}
              </>
            );
            const filterLabel = col.filterActive ? i18n['js.table.filterActive'] : i18n['js.table.filter'];
            return (
              <div
                key={col.name}
                role="columnheader"
                aria-sort={ariaSort(col)}
                className={'tl-table__header-cell' + (col.cssClass ? ' ' + col.cssClass : '')
                  + (col.headerClass ? ' ' + col.headerClass : '')}
                data-col={col.name}
                data-tl-role={col.headerRole}
                data-col-idx={colIdx}
                data-tl-align={col.align}
                data-tl-state={stateAttr(...words, col.filterActive && 'filtered',
                  reorderState(columnReorder.itemState(colIdx)),
                  dropInto !== null && !isPinned && (colIdx < frozenBlock) === dropInto && 'drop-target')}
                style={{
                  ...widthStyle(colIdx, w, isFrozen),
                  ...(isFrozen ? { left: frozenOffsets[colIdx] } : {}),
                  // The header ends with the reserve the body's scrollbar and, where it is not in a
                  // heading, the column button take; its cells stick that much further from the right
                  // edge than the body's - which puts a heading above its column at every scroll position.
                  ...(isPinned ? { right: pinnedOffsets[colIdx] + buttonReserve + scrollbarWidth } : {}),
                }}
                {...(movable ? columnReorder.itemProps(colIdx) : {})}
                // After a step the focus returns to the element Alt + arrow was pressed on (sort button, filter, width
                // handle); the handle registered here takes it where that element is gone - the sort button, or the
                // cell itself without one.
                ref={movable && !col.sortable ? moveRef : undefined}
                tabIndex={movable && !col.sortable ? -1 : undefined}
                aria-describedby={col.sortable ? undefined : moveHandle['aria-describedby']}
                onContextMenu={(e) => handleColumnContextMenu(colIdx, e)}
                onKeyDown={(e) => {
                  handleColumnContextKey(colIdx, e);
                  if (!e.defaultPrevented) {
                    moveKey?.(e);
                  }
                }}
              >
                {col.sortable ? (
                  <button
                    type="button"
                    className="tl-table__sort"
                    ref={moveRef}
                    aria-describedby={moveHandle['aria-describedby']}
                    onClick={(e) => handleSort(col.name, col.sortDirection, e)}
                    onKeyDown={(e) => {
                      // Enter sorts here, with Shift as a further level: a keyboard click carries no Shift
                      // in every browser.
                      if (e.key === 'Enter') {
                        e.preventDefault();
                        handleSort(col.name, col.sortDirection, e);
                      }
                    }}
                  >
                    {label}
                    {col.sortDirection && <ThemeIcon encoded={sortIcon} className="tl-table__mark tl-icon-sm" />}
                    {col.sortDirection && sortedColumnCount > 1 && col.sortPriority != null && col.sortPriority > 0 && (
                      // Beside the label the badge is read with it: "<label>, Sort priority: 2".
                      <StateBadge badge={{
                        content: String(col.sortPriority),
                        label: i18n['js.table.sortPriority'],
                      }} alone={false} />
                    )}
                  </button>
                ) : label}
                {grouping.includes(col.name) && (() => {
                  // Grouped by several columns, the mark carries the number of the column's group level after
                  // its symbol, the outermost one 1; symbol and number together carry the tooltip naming the level.
                  const level = grouping.length > 1 ? String(grouping.indexOf(col.name) + 1) : undefined;
                  return (
                    <span className="tl-table__mark" {...tooltipProps(level
                      ? i18n['js.table.groupedLevel'].replace('{0}', level)
                      : i18n['js.table.grouped'])}>
                      <ThemeIcon encoded={ICON_GROUP} className="tl-icon-sm" />
                      {level && <StateBadge badge={{ content: level }} alone />}
                    </span>
                  );
                })()}
                {col.filterable && (
                  // One glyph; an active filter is the column's state (data-tl-state~="filtered",
                  // drawn in the link color, #29999) and the button's name says so as well.
                  <Button
                    label={filterLabel}
                    image={ICON_FILTER}
                    display="icon-only"
                    appearance="ghost"
                    small
                    className="tl-table__filter tl-reveal-on-hover"
                    onMouseDown={(e) => e.stopPropagation()}
                    onClick={(e) => handleOpenFilter(col.name, e)}
                  />
                )}
                {cogInHeaderCell && colIdx === columns.length - 1 && (
                  viewButton(true)
                )}
                {leadOf && (
                  <div
                    className="tl-table__resize-lead"
                    aria-hidden="true"
                    onPointerDown={(e) => handleResizeStart(leadOf.name, getColWidth(leadOf), e,
                      e.currentTarget.parentElement?.previousElementSibling)}
                    onClick={(e) => e.stopPropagation()}
                    onDoubleClick={(e) => {
                      e.stopPropagation();
                      fitColumnToContent(leadOf.name);
                    }}
                  />
                )}
                {!isPinned && (
                  <div
                    className="tl-table__resize"
                    role="separator"
                    aria-orientation="vertical"
                    aria-label={i18n['js.table.columnWidth'].replace('{0}', () => col.label)}
                    aria-describedby={movable ? moveHandle['aria-describedby'] : undefined}
                    tabIndex={0}
                    aria-valuenow={w}
                    aria-valuemin={MIN_COL_WIDTH}
                    aria-valuemax={Math.max(w, scrollContainerRef.current?.clientWidth ?? w)}
                    onKeyDown={(e) => handleResizeKeyDown(col.name, w, e)}
                    onKeyUp={handleResizeKeyUp}
                    onPointerDown={(e) => handleResizeStart(col.name, w, e)}
                    onClick={(e) => e.stopPropagation()}
                    onDoubleClick={(e) => {
                      e.stopPropagation();
                      fitColumnToContent(col.name);
                    }}
                  />
                )}
              </div>
            );
          })}
        </div>
      </div>
      {/* The viewport does not scroll: it draws the ring of the focused body above the rows, which
          would cover an outline of the body itself. */}
      <div className="tl-table__viewport">
      {/* Scrollable body. While everything fits, the focus stays on the grid: tabIndex -1, else
          Chromium makes a scrolling element a tab stop of its own. While it scrolls, it is one
          (bodyScrolls). */}
      <div
        ref={scrollContainerRef}
        className="tl-table__body tl-type-body"
        role="rowgroup"
        tabIndex={bodyScrolls ? 0 : -1}
        aria-label={bodyScrolls ? i18n['js.table.rows'] : undefined}
        // The frozen columns cover the start of the scrolled area, the pinned ones its end: a cell
        // scrolled into view - by Tab, or when the table reveals it - stops beside them, not beneath
        // them, so that what it shows at its edge, such as the icon of an error, is visible.
        style={{
          ...(frozenWidth > 0 ? { scrollPaddingInlineStart: frozenWidth } : {}),
          ...(pinnedWidth > 0 ? { scrollPaddingInlineEnd: pinnedWidth + buttonReserve } : {}),
        }}
        // A press on the body or a part of it that takes no focus - the empty area below the rows,
        // the selection cell beside its box - focuses the body (it carries a tabindex); the focus
        // belongs to the grid, which holds the keyboard and shows the ring.
        onPointerDown={handleBodyPress}
        onFocus={(e) => {
          if (e.target === e.currentTarget) {
            handleBodyFocus();
          }
        }}
        onScroll={handleScroll}
        onKeyDown={handleBodyKeyDown}
      >
        {totalRowCount === 0 && (
          <div role="row" aria-rowindex={2} aria-level={treegrid ? 1 : undefined}>
            <div role="gridcell" className="tl-status">{i18n['js.table.empty']}</div>
          </div>
        )}
        {/* Spacer for virtual scrolling. Fills the body when the columns are narrower than it, so
            the rows reach the right edge and a cell pinned there lands on it; the reserve is
            padding, so it widens the scroll range without taking any cell along. */}
        <div className="tl-table__canvas" style={{ height: totalHeight, minWidth: tableWidth + buttonReserve, paddingRight: buttonReserve }}>
          {missing.map((index) => (
            <div key={'skeleton-' + index} className="tl-table__placeholder" aria-hidden="true"
              style={{ position: 'absolute', top: index * rowHeight, height: rowHeight, left: 0, right: 0 }}>
              <Skeleton shape="text" />
            </div>
          ))}
          {/* Icon buttons in a body row are small; the head and foot keep the size of their own. */}
          <ButtonDefaults small>{rows.map((row) => (
            <div
              key={row.id}
              id={rowId(row.index)}
              role="row"
              aria-rowindex={row.index + 2}
              // Without the attribute, a row of a grid is one that cannot be selected.
              aria-selected={row.locked ? undefined : isSelected(row)}
              aria-level={treegrid ? (row.treeDepth ?? 0) + 1 : undefined}
              aria-expanded={treegrid && row.expandable ? !!row.expanded : undefined}
              data-drop-row={row.id}
              draggable={dragEnabled && row.draggable !== false}
              className={'tl-table__row' + (row.cssClass ? ' ' + row.cssClass : '')}
              // The selection wins over a highlight: a selected row carries no role.
              data-tl-role={isSelected(row) ? undefined : row.colorRole}
              // `even` comes from the row's index, not its place in the DOM: the rows are virtualized, so the
              // stripes stay put while the window scrolls.
              data-tl-state={stateAttr(row.index === cursorIndex && 'cursor', row.groupCount != null && 'group',
                row.locked && 'locked', row.index % 2 === 0 && 'even', draggedWord(row), dropWord(row),
                menuOpenedOn === menuTargetKey(row.id) && MENU_TARGET_STATE)}
              style={{
                position: 'absolute',
                top: row.index * rowHeight,
                height: rowHeight,
                // Spans the spacer, hence the body, so a pinned cell reaches its right edge. The
                // cells stop in front of the reserve, exactly as the header's do.
                left: 0,
                right: 0,
                paddingRight: buttonReserve,
              }}
              onMouseDown={(e) => {
                // Suppress the text selection the browser would start as a side
                // effect of row-selection gestures (shift/ctrl range or toggle,
                // double-click); plain click-and-drag still selects cell text, and
                // interactive cell elements keep their own mouse handling (e.g.
                // double-click word selection in a text input).
                if ((e.shiftKey || isCommandKeyHeld(e) || e.detail > 1) && !isInteractiveTarget(e.target)) {
                  e.preventDefault();
                }
                // Opening a context menu changes no selection: the press asking for it - the right button, or
                // Ctrl with the left one where Ctrl is no command key - gives an editor of another row no focus,
                // which would select that row.
                if (reportsContextMenu && selectOnEditorFocus && !isSelected(row)
                  && (e.button === 2 || (e.ctrlKey && !isCommandKeyHeld(e)))) {
                  e.preventDefault();
                }
              }}
              onContextMenu={(e) => handleRowContextMenu(row, e)}
              onClick={(e) => handleRowClick(row, e)}
              onFocus={(e) => handleRowFocus(row, e)}
              onDragStart={dragEnabled && row.draggable !== false ? (e) => handleRowDragStart(row, isSelected(row), e) : undefined}
              onDragEnd={dragEnabled && row.draggable !== false ? () => { setDropState(null); setDraggedRow(null); } : undefined}
              onDoubleClick={(e) => handleRowActivate(row, e)}
            >
              {isMulti && (
                <div role="gridcell"
                  className="tl-table__cell tl-table__select"
                  data-tl-state={stateAttr(configuredFrozenCount > 0 && 'frozen')}
                  style={{ width: checkboxWidth, minWidth: checkboxWidth, ...(configuredFrozenCount > 0 ? { left: 0 } : {}) }}
                  onClick={(e) => e.stopPropagation()}>
                  {row.groupCount == null && !row.locked && (
                    // Space at the cursor selects; the box is no stop of its own in the tab order.
                    <Checkbox
                      small
                      aria-label={i18n['js.table.selectRow']}
                      {...checkboxDrawing(isSelected(row), subtreeByIndex.get(row.index))}
                      onChange={() => handleCheckboxClick(row)}
                      tabIndex={-1}
                    />
                  )}
                </div>
              )}
              {columns.map((col, colIdx) => {
                // The value of a group runs into the cells its first cell spans; they are not drawn.
                const spans = row.groupCount != null && groupSpan.end > 1;
                if (spans && colIdx > 0 && colIdx < groupSpan.end) {
                  return null;
                }
                const spanning = spans && colIdx === 0;
                const w = spanning ? groupSpan.width : getColWidth(col);
                const { isFrozen, isPinned, words } = placeOf(colIdx);
                const rowCellClass = row.cellClasses?.[col.name];
                const isTreeColumn = treeMode && colIdx === 0;
                const treeDepth = row.treeDepth ?? 0;
                // What the cell says: the tooltip of its content where it has one, its own text while
                // the column is too narrow to read it otherwise. In the tree column the declaration
                // sits on the value, so the toggle and the group size stay out of it.
                const cellTooltip = row.tooltips?.[col.name];
                const cellTooltipProps = cellTooltip ? tooltipProps(cellTooltip) : TOOLTIP_WHEN_CLIPPED;
                const toggleLabel = row.expanded ? i18n[KEY_COLLAPSE] : i18n[KEY_EXPAND];
                return (
                  <div
                    key={col.name}
                    role="gridcell"
                    aria-colspan={spanning ? groupSpan.end : undefined}
                    className={'tl-table__cell' + (row.groupCount != null ? ' tl-type-body-strong' : '') + (col.cssClass ? ' ' + col.cssClass : '')
                      + (rowCellClass ? ' ' + rowCellClass : '')}
                    data-row={row.id}
                    data-col={col.name}
                    data-tl-align={col.align}
                    data-tl-state={stateAttr(...words)}
                    data-tl-role={isSelected(row) ? undefined : row.cellRoles?.[col.name]}
                    {...(isTreeColumn ? {} : cellTooltipProps)}
                    style={{
                      // A cell spanning up to the last column the user arranges takes the space left
                      // over, frozen or not.
                      ...(spanning && groupSpan.end - 1 === lastUnpinnedIdx
                        ? { flex: `1 0 ${w}px`, minWidth: w }
                        : widthStyle(colIdx, w, isFrozen)),
                      ...(isFrozen ? { left: frozenOffsets[colIdx] } : {}),
                      ...(isPinned ? { right: pinnedOffsets[colIdx] + buttonReserve } : {}),
                    }}
                  >
                    {isTreeColumn ? (
                      <div className="tl-table__tree" style={{ paddingInlineStart: treeDepth * treeIndentWidth }}>
                        {row.expandable ? (
                          // The toggle opens its own row, so it points at no other element. A press
                          // keeps the focus where it is - on the grid, whose ring stays at the cursor.
                          <DisclosureToggle
                            expanded={!!row.expanded}
                            label={toggleLabel}
                            tabIndex={-1}
                            onMouseDown={(e) => e.preventDefault()}
                            onClick={(e) => handleExpand(row, !row.expanded, e)}
                          />
                        ) : (
                          <span className="tl-table__spacer" />
                        )}
                        {/* A row that predates the current columns has no control for a newly shown
                            column yet - leave that cell empty rather than tearing down the table. */}
                        <span className="tl-table__value" {...cellTooltipProps}>
                          <CellContent control={row.cells[col.name]} labelId={columnLabelId(controlId, col.name)} />
                        </span>
                        {transferButton(row, col.name)}
                        {row.groupCount != null && (
                          <span className="tl-table__count tl-type-label">({row.groupCount})</span>
                        )}
                      </div>
                    ) : (
                      <>
                        <CellContent control={row.cells[col.name]} labelId={columnLabelId(controlId, col.name)} />
                        {transferButton(row, col.name)}
                      </>
                    )}
                  </div>
                );
              })}
            </div>
          ))}</ButtonDefaults>
        </div>
      </div>
      </div>
      </div>

        {/* Grip on the boundary of the frozen columns, confined to the heading: a grip running down
            the body would swallow the clicks on the cells behind it. */}
        <div
          className="tl-table__freeze"
          role="separator"
          aria-orientation="vertical"
          aria-label={i18n['js.table.freezeSplitter']}
          style={{ left: frozenWidth }}
          {...tooltipProps(i18n['js.table.freezeSplitter'])}
          onPointerDown={handleFrozenSplitStart}
        />
        {!cogInHeaderCell && viewButton(false)}
        {/* Where the frozen area would end if the grip were dropped now, over heading and rows. */}
        {frozenPreview && (
          <div className="tl-table__freeze-preview" style={{ left: frozenPreview.x }} />
        )}
      </div>

      {/* The row count below the rows, outside the scroller, so it stays in view wherever the rows
          are scrolled to. A live region, so a screen reader hears the count a filter leaves. */}
      {rowCount !== '' && (
        <div className="tl-table__footer tl-type-label" role="status" aria-live="polite">
          <span className="tl-table__row-count">{rowCount}</span>
          {rowCountSelected !== '' && (
            <span className="tl-table__selection-count">{rowCountSelected}</span>
          )}
        </div>
      )}

      {/* The hint of the heading's Alt + arrow and the live region announcing a step. */}
      {columnReorder.announcer}

      {/* Column context menu; a column that offers nothing (a pinned one, no grouping) opens none. */}
      {(() => {
        const entries = contextMenu ? columnMenuEntries(contextMenu.colIdx) : [];
        return (
          <Menu open={!!contextMenu && entries.length > 0}
            anchor={contextMenu ? ('element' in contextMenu ? contextMenu.element : { x: contextMenu.x, y: contextMenu.y }) : null}
            onClose={() => setContextMenu(null)}>
            {entries.map(e => <MenuItem key={e.key} label={e.label} onSelect={e.onSelect} />)}
          </Menu>
        );
      })()}
    </div>
    </KeyboardScopeProvider>
  );
};

export default TLTableView;
