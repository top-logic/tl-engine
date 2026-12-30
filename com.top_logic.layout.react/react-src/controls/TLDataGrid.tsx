import { BACKGROUND_COMMAND, React, useTLState, useTLCommand, useI18N, usePart, TLChild, FillBarrier, useFill, rootClassName, stateAttr, writeDragPayload, runningDrag, onDragEnd, afterDragImage, readDragPayload, dragKindAccepted, boundaryAt, flatZoneSplit, dropItemAt, isInteractiveWithin, kindAccepted } from 'tl-react-bridge';
import type { FileDropPlace, TLCellProps, TLDropZone } from 'tl-react-bridge';
import { DropHint, NO_DRAG_IMAGE, keyboardEntryProps, useFileDrop } from 'tl-react-bridge';
import type { DropVerdict, HintAnchor } from 'tl-react-bridge';
import { useOptionSelection, ATTR_OPTION_KEY } from './option-selection';
import { useRovingFocus } from './useRovingFocus';
import { useInputCardNames } from './cardName';
import { useEntryKey } from './entryKey';
import { useRevealSelected } from './revealSelected';

const { useCallback, useEffect, useLayoutEffect, useMemo, useRef, useState } = React;

/** Texts of the grid; the server translates them (I18NConstants, js.dataGrid.*). */
const I18N_KEYS = {
  'js.dataGrid.moved': 'Moved to {0}, position {1} of {2}.',
};

/** The command selecting a card (ReactDataGridControl.CMD_SELECT_CARD). */
const CMD_SELECT_CARD = 'selectCard';

/** The argument of {@link CMD_SELECT_CARD} naming the card (SelectCardArguments.CARD). */
const ARG_CARD = 'card';

/** The argument of {@link CMD_SELECT_CARD} toggling the card (SelectionModifiers.TOGGLE). */
const ARG_TOGGLE = 'toggle';

/** The argument of {@link CMD_SELECT_CARD} extending the selection (SelectionModifiers.RANGE). */
const ARG_RANGE = 'range';

/** The command applying a drop (DropSupport.CMD_DROP). */
const CMD_DROP = 'drop';

/** The command asking whether a drop at the hovered target would be accepted (DropSupport.CMD_DROP_PROBE). */
const CMD_DROP_PROBE = 'dropProbe';

/** Selects the cards of a cell, evaluated on its card list. */
const CARD_SELECTOR = ':scope > [role="option"]';

/** Selects the cards of a cell, evaluated on the cell - a column of a grid without rows. */
const CELL_CARD_SELECTOR = ':scope > .tl-data-grid__cards > [role="option"]';

/** Selects the cards of the grid, evaluated on the grid - not those of a grid inside a card. */
const GRID_CARD_SELECTORS = [
  ':scope > .tl-data-grid__column > .tl-data-grid__cards > [role="option"]',
  ':scope > .tl-data-grid__rows > .tl-data-grid__row > .tl-data-grid__cells > .tl-data-grid__cell'
    + ' > .tl-data-grid__cards > [role="option"]',
];
const GRID_CARD_SELECTOR = GRID_CARD_SELECTORS.join(', ');

/** Selects the selected cards of the grid, evaluated on the grid. */
const SELECTED_CARD = GRID_CARD_SELECTORS.map((selector) => selector + '[aria-selected="true"]').join(', ');

/** The word of `data-tl-state` of a card that cannot be selected. */
const CARD_LOCKED = 'locked';

/** The column sizing making a column as wide as its content (ColumnSizing.CONTENT). */
const SIZING_CONTENT = 'content';

/**
 * The gap between two columns and the bounds of a column sharing the available width, the same as the
 * columns of a grid without rows have in the design system (data-grid.css); the column template of a
 * grid with rows is made of them. Kept equal to the stylesheet by a test of the package
 * (engine-classes.test.mjs).
 */
const COLUMN_GAP = 'var(--tl-space-md)';
const COLUMN_FILL = 'minmax(var(--tl-size-12), var(--tl-size-13))';

/** A card as the server describes it. */
interface CardDescriptor {
  /** Stable key of the card, kept while its object is displayed. */
  key: string;

  /** The control rendering the card. */
  content: unknown;

  /** Whether the card may be dragged; present while cards are draggable at all. */
  draggable?: boolean;

  /** Present on a card that cannot be selected (ReactDataGridControl.CARD_LOCKED). */
  locked?: boolean;
}

/** A column as the server describes it. */
interface ColumnDescriptor {
  /** Stable key of the column, kept while its value is displayed. */
  key: string;

  /** The label displayed in the header. */
  label: string;

  /** The number of cards in the column, over all rows. */
  count: number;

  /** The width of the column in pixels; absent where the column sizing of the grid decides. */
  width?: number;

  /** The cards of the column, in display order; in a grid without rows only. */
  cards?: CardDescriptor[];
}

/** A cell of a row as the server describes it. */
interface CellDescriptor {
  /** Stable key of the cell, kept while its column and its row are displayed. */
  key: string;

  /** The cards of the cell, in display order. */
  cards: CardDescriptor[];
}

/** A row as the server describes it. */
interface RowDescriptor {
  /** Stable key of the row, kept while its value is displayed. */
  key: string;

  /** The label displayed in the header. */
  label: string;

  /** The number of cards in the row. */
  count: number;

  /** The cells of the row, in the order of the columns. */
  cells: CellDescriptor[];
}

/**
 * A cell of the grid as the client handles it: a list box of cards and a drop target. In a grid
 * without rows, the cell of a column is the column itself.
 */
interface GridCell {
  /** The key a drop on the cell names it by: the key of the cell, or of the column without rows. */
  key: string;

  /** The label the cell is announced with: that of its column, with rows also that of its row. */
  label: string;

  /** The label of the row of the cell, `null` in a grid without rows. */
  rowLabel: string | null;

  /** The cards of the cell, in display order. */
  cards: CardDescriptor[];
}

/**
 * Where a drop is made relative to the card it names: before or after it, or `none` for a drop on
 * the cell beside its cards.
 */
type CardPosition = 'before' | 'after' | 'none';

/**
 * The zone a drop at a position is reported in: the upper part of the card it is made before, the
 * lower part of the card it is made after, none on the cell beside its cards.
 */
const ZONE_OF_POSITION: Record<CardPosition, TLDropZone> = {
  before: 'upper',
  after: 'lower',
  none: 'none',
};

/** Where a drop is made: beside a card, or on a cell. */
interface DropTarget {
  /** Key of the card the drop is made beside, or of the cell for a drop appending to it. */
  target: string;

  /** Where the drop is made relative to the card, `none` for a drop on the cell. */
  position: CardPosition;
}

/** Where a running drag hovers the grid. */
interface DropState extends DropTarget {
  /** Key of the hovered cell. */
  cell: string;

  /** Identifier of the probe asking about this target, `null` for a drag not started here. */
  probe: string | null;
}

/**
 * The place between two cards nearest to the pointer, wherever it is in the given cell - on a card or
 * in the gap between two, or below the last one -, `null` in a cell without cards.
 */
function cardBoundaryAt(clientY: number, cell: Element): DropTarget | null {
  const boundary = boundaryAt(clientY, Array.from(cell.querySelectorAll(CELL_CARD_SELECTOR)));
  const key = boundary?.item.getAttribute(ATTR_OPTION_KEY);
  return boundary && key ? { target: key, position: boundary.side } : null;
}

/**
 * Where files are dropped: at the card boundary nearest to the pointer, if one of the given drop modes
 * inserts among the cards, otherwise on the cell as a whole. No item where the pointer is beside the
 * cells or the modes take the grid as a whole.
 */
function filePlaceAt(event: React.DragEvent, modes: readonly string[]): FileDropPlace {
  const zoneSplit = flatZoneSplit(modes);
  const cell = zoneSplit === 'none' ? null : dropItemAt(event, '[data-drop-cell]', '.tl-data-grid');
  const key = cell?.dataset.dropCell;
  if (!cell || !key) {
    return { key: null, zone: 'none' };
  }
  if (zoneSplit === 'whole') {
    return { key, zone: 'middle' };
  }
  const { target, position } = cardBoundaryAt(event.clientY, cell) ?? { target: key, position: 'none' };
  return { key: target, zone: ZONE_OF_POSITION[position] };
}

/** The direction Alt + arrow moves a card in. */
type MoveDirection = 'up' | 'down' | 'left' | 'right';

/** The direction the given key moves a card in together with Alt, `null` for a key moving none. */
function moveOf(key: string): MoveDirection | null {
  switch (key) {
    case 'ArrowUp':
      return 'up';
    case 'ArrowDown':
      return 'down';
    case 'ArrowLeft':
      return 'left';
    case 'ArrowRight':
      return 'right';
    default:
      return null;
  }
}

/**
 * Where Alt + arrow moves the given cards of a cell, named as a drag dropping them there names it
 * - the server resolves it like any drop (ReactDataGridControl.cellOf).
 *
 * Down is after the card following the last of them, up before the card preceding the first of them.
 * Where there is none, the cards go on into the cell of the same column in the next or previous row:
 * down before its first card, up to its end. Left and right lead into the neighbouring cell of the
 * row, before the card standing there at the position of the moved card, or at the cell's end where
 * there is none. A grid that does not reorder its cells takes a drop on a cell as a whole only, as the
 * pointer makes it: every direction then names the neighbouring cell.
 *
 * @param grid The cells of the grid, by row and column.
 * @param rowIndex The position of the row the cards are in.
 * @param columnIndex The position of the cell the cards are in, within its row.
 * @param cardIndex The position of the card the key was pressed on, within its cell.
 * @param moved The keys of the moved cards, in display order.
 * @param direction The direction of the move.
 * @param reorder Whether the grid reorders its cells.
 * @returns The drop target, `null` where the cards cannot move in that direction.
 */
function keyboardDrop(
  grid: readonly (readonly GridCell[])[],
  rowIndex: number,
  columnIndex: number,
  cardIndex: number,
  moved: readonly string[],
  direction: MoveDirection,
  reorder: boolean,
): DropTarget | null {
  const cards = grid[rowIndex][columnIndex].cards;
  // The place in the neighbouring cell: before its card with the given index, or its end.
  const into = (cell: GridCell | undefined, index: number): DropTarget | null => {
    if (!cell) {
      return null;
    }
    const card = reorder ? cell.cards[index] : undefined;
    return card ? { target: card.key, position: 'before' } : { target: cell.key, position: 'none' };
  };
  switch (direction) {
    case 'down': {
      const next = reorder && cards[cards.findIndex((card) => card.key === moved[moved.length - 1]) + 1];
      return next ? { target: next.key, position: 'after' } : into(grid[rowIndex + 1]?.[columnIndex], 0);
    }
    case 'up': {
      const previous = reorder && cards[cards.findIndex((card) => card.key === moved[0]) - 1];
      const above = grid[rowIndex - 1]?.[columnIndex];
      return previous ? { target: previous.key, position: 'before' } : into(above, above?.cards.length ?? 0);
    }
    case 'left':
      return into(grid[rowIndex][columnIndex - 1], cardIndex);
    case 'right':
      return into(grid[rowIndex][columnIndex + 1], cardIndex);
  }
}

/**
 * The column template (`grid-template-columns`) all rows of a grid with rows share: a track per
 * column, a track for the gap between two of them, and a last track taking the width the columns
 * leave, so that the header of a row spans the whole width. The gaps are tracks because a gap of the
 * grid would also stand before the last track.
 */
function columnTemplate(columns: readonly ColumnDescriptor[], sizing: string): string {
  const tracks = columns.map((column) => (column.width != null
    ? `${column.width}px`
    : (sizing === SIZING_CONTENT ? 'max-content' : COLUMN_FILL)));
  return [tracks.join(` ${COLUMN_GAP} `), 'minmax(0, 1fr)'].filter(Boolean).join(' ');
}

/** The place of the column with the given index in the {@link columnTemplate}. */
function columnPlace(index: number): React.CSSProperties {
  return { gridColumn: 2 * index + 1 };
}

/** Fills the placeholders {0}, {1}, ... of a translated text. */
function format(template: string, ...args: string[]): string {
  return template.replace(/\{(\d+)\}/g, (placeholder, index: string) => args[Number(index)] ?? placeholder);
}

/** A cell of the grid, see {@link GridCellView}. */
interface GridCellProps {
  cell: GridCell;

  /**
   * The cell is a column of a grid without rows, with the header of the column: a `section` named
   * by the header. Otherwise it is a cell of a row, below the headers of its column and its row.
   */
  header?: React.ReactNode;

  /** How wide the column of a grid without rows is: a modifier of its class, and its width. */
  sizing?: { modifier: string; style?: React.CSSProperties };

  /** The place of the cell of a grid with rows in its row. */
  place?: React.CSSProperties;

  /** The IDs of the labels naming the card list. */
  labelledBy: string;

  /** Whether the keyboard enters the grid in this cell. */
  isEntry: boolean;

  /** The keys of the selected cards. */
  selected: ReadonlySet<string>;

  /** Whether several cards may be selected. */
  multiSelect: boolean;

  /** Whether cards are dragged. */
  dragEnabled: boolean;

  /** Selects the card with the given key. */
  select: (key: string, toggle: boolean, range: boolean) => void;

  /** The `data-tl-state` of the cell in the running drag. */
  cellState: string | undefined;

  /** The `data-tl-state` of the given card: whether it is locked, and its state in the running drag. */
  cardState: (card: CardDescriptor) => string | undefined;

  onCardDragStart: (card: CardDescriptor, event: React.DragEvent) => void;

  onCardDragEnd: () => void;

  onCellDragOver: (cell: GridCell, event: React.DragEvent) => void;

  onCellDrop: (cell: GridCell, event: React.DragEvent) => void;

  /**
   * Handles a key pressed in the card list of the cell that moves a card (Alt + arrow); whether
   * it was such a key, which then does not move the focus.
   */
  onMoveKey: (cell: GridCell, event: React.KeyboardEvent) => boolean;
}

/**
 * Scrolls a card that has the keyboard focus into view, at the nearest edge of each scroll area
 * around it; the scroll padding of the grid's scroll areas (data-grid.css) keeps its focus ring in
 * view. Chrome does not scroll a partly visible element on focus.
 *
 * A card focused by the pointer is left where it is: a press scrolling the grid would move another
 * card under the pointer before a drag begins there.
 */
function revealFocusedCard(card: Element) {
  if (card.matches(':focus-visible')) {
    card.scrollIntoView?.({ block: 'nearest', inline: 'nearest' });
  }
}

/** The elements of all cards of the grid with the given root. */
function cardElements(root: Element | null): HTMLElement[] {
  return Array.from(root?.querySelectorAll<HTMLElement>(GRID_CARD_SELECTOR) ?? []);
}

/**
 * A cell of the grid - a column of a grid without rows: its cards as the options of a list box -
 * one tab stop, the arrow keys moving the focus among the cards (useRovingFocus), the selection as
 * among any options (useOptionSelection). A card is named by its content, one that consists of inputs
 * by their labels and values and by the row (useInputCardNames).
 */
const GridCellView: React.FC<GridCellProps> = ({
  cell, header, sizing, place, labelledBy, isEntry, selected, multiSelect, dragEnabled, select, cellState, cardState,
  onCardDragStart, onCardDragEnd, onCellDragOver, onCellDrop, onMoveKey,
}) => {
  const listRef = useRef<HTMLDivElement | null>(null);
  const cards = cell.cards;

  const firstSelected = cards.findIndex((card) => selected.has(card.key));
  const roving = useRovingFocus(listRef, CARD_SELECTOR, cards.length, firstSelected, { linear: true });
  const selection = useOptionSelection(listRef, select, multiSelect);
  useInputCardNames(listRef, cell.rowLabel);

  const handleFocus = (event: React.FocusEvent) => {
    roving.onFocus(event);
    if ((event.target as Element).parentElement === listRef.current) {
      revealFocusedCard(event.target as Element);
    }
  };

  const handleKeyDown = (event: React.KeyboardEvent) => {
    // Alt + arrow moves the card instead of the focus.
    if (!onMoveKey(cell, event)) {
      roving.onKeyDown(event);
    }
  };

  const list = (
    <FillBarrier>
      <div ref={listRef} className="tl-data-grid__cards" role="listbox" {...keyboardEntryProps(isEntry)}
        aria-labelledby={labelledBy}
        aria-multiselectable={multiSelect || undefined}
        onKeyDown={handleKeyDown} onFocus={handleFocus}>
        {cards.map((card, index) => {
          const isSelected = selected.has(card.key);
          const draggable = dragEnabled && card.draggable !== false;
          return (
            <div
              key={card.key}
              {...selection.optionProps(card.key, isSelected, card.locked === true)}
              tabIndex={roving.tabIndexOf(index)}
              className="tl-item tl-data-grid__card"
              draggable={draggable}
              data-tl-state={cardState(card)}
              onDragStart={draggable ? (event) => onCardDragStart(card, event) : undefined}
              onDragEnd={draggable ? onCardDragEnd : undefined}
            >
              <TLChild control={card.content} />
              {isSelected && <span className="tl-item__check" aria-hidden="true" />}
            </div>
          );
        })}
      </div>
    </FillBarrier>
  );

  const dropHandlers = {
    onDragOver: (event: React.DragEvent) => onCellDragOver(cell, event),
    onDrop: (event: React.DragEvent) => onCellDrop(cell, event),
  };
  if (header !== undefined) {
    return (
      <section className={'tl-data-grid__column' + (sizing?.modifier ?? '')} style={sizing?.style}
        aria-labelledby={labelledBy} data-tl-state={cellState}
        data-drop-cell={cell.key} {...dropHandlers}>
        {header}
        {list}
      </section>
    );
  }
  return (
    <div className="tl-data-grid__cell" style={place} data-tl-state={cellState} data-drop-cell={cell.key}
      {...dropHandlers}>
      {list}
    </div>
  );
};

/** The header of a column or a row, see {@link GridHeader}. */
interface GridHeaderProps {
  className: string;

  /**
   * The class of an element around the label and the number of cards, which stays in view while the
   * header scrolls; without it they stand in the header itself.
   */
  titleClass?: string;

  /** The ID the cells and rows refer to the label by. */
  labelId: string;

  label: string;

  /** The number of cards, `null` for a header without it. */
  count: number | null;

  /** Whether the header is displayed. */
  visible: boolean;

  /** The place of the header of a column in a grid with rows. */
  place?: React.CSSProperties;
}

/**
 * The header of a column or a row: its label and the number of its cards. Of a header that is not
 * displayed, the label stays in the document, visually hidden: the cells and rows are named by it.
 */
const GridHeader: React.FC<GridHeaderProps> = ({
  className, titleClass, labelId, label, count, visible, place,
}) => {
  const Badge = usePart('Badge');
  if (!visible) {
    return <span id={labelId} className="tl-visually-hidden">{label}</span>;
  }
  const title = (
    <>
      <span id={labelId} className="tl-data-grid__label">{label}</span>
      {count !== null && <Badge content={String(count)} />}
    </>
  );
  return (
    <header className={className + ' tl-type-body-strong'} style={place}>
      {titleClass ? <div className={titleClass}>{title}</div> : title}
    </header>
  );
};

/**
 * A grid of cards in columns and, optionally, rows.
 *
 * State:
 * - columns: ColumnDescriptor[] - the columns, in display order
 * - rows: RowDescriptor[] - the rows, in display order; empty for a grid without rows, whose
 *   columns hold the cards
 * - showCounts, showColumnHeaders, showRowHeaders: boolean - whether the headers show the number of
 *   cards, and whether the headers of the columns and rows are displayed; without the state they are
 * - columnSizing: "fill" | "content" - whether the columns without a width of their own share the
 *   available width or are as wide as their content
 * - selected: string[] - the keys of the selected cards
 * - multiSelect: boolean - whether several cards may be selected
 * - dragEnabled: boolean, dragKind: string | null - whether cards are dragged, and the kind of such a
 *   drag (none without a kind)
 * - dropAcceptsAny: boolean, dropAccepts: string[] - whether a drop on a cell is accepted of any
 *   drag, and otherwise the kinds a drop is accepted of
 * - reorder: boolean - whether a drop within a cell reorders it
 * - dropVerdicts: Record<string, DropVerdict> - the answers to the probes of the running drag
 * - fileDrops, fileDropVerdicts - the same for files dragged from outside the browser (useFileDrop)
 *
 * Without rows, the columns are placed side by side and scroll horizontally where they do not fit;
 * each column scrolls its cards vertically. With rows, the headers of the columns stand once on
 * top, and each row below them is a header across the grid above the row's cells, one per column;
 * the rows scroll as a whole. The headers and the cells of all rows share the columns of one grid
 * ({@link columnTemplate}), so that they stand on top of each other also where a column is as wide as
 * its content. The cards of a cell - a column without rows - are the options of a
 * list box with one tab stop; the arrow keys move the focus among them. A card is selected by a
 * click or by Enter / Space while it has the focus; a click on an interactive element inside the
 * card is left to that element. With `Ctrl` (or `Cmd`) the card is toggled instead, with `Shift`
 * the selection is extended up to it; a long press on a touch screen toggles as well, where several
 * cards may be selected. A locked card takes the focus, but none of these gestures selects it; it is
 * dragged and moved like any other.
 *
 * Cards are dragged with the drag payload every drag source of the bridge writes, so they can be
 * dropped on any control accepting their type, and a cell accepts what such a control drags.
 * Dragging a selected card drags all selected cards, in display order: the rows from top to bottom,
 * within a row the cells from left to right.
 * While the grid reorders its cells, a drop is made at the card boundary nearest to the pointer
 * - on a card or in the gap between two - and an insertion line shows where; otherwise a drop is
 * made on the cell as a whole, and the cell a dragged card already is in accepts no drop. A
 * cell the server refuses a drop on shows the reason next to the pointer.
 *
 * Alt + arrow moves the focused card - with the other selected cards of its cell, where it is
 * selected - by the drop a drag would make, and only where the pointer could drag the card and drop
 * it on the grid. Up and down move it by one place within its cell, while the grid reorders its cells,
 * and from the first or last place - on a grid not reordering its cells from any - into the cell of its
 * column in the previous or next row; left and right move it into the neighbouring cell of its row, at
 * the same position or at its end. A grid not reordering its cells takes the card onto the cell as a
 * whole, as a drop there is made. Once the new state shows the card at its new place, it has the focus,
 * and its place is announced; a move the server refuses leaves the focus where it is. The announcement
 * is emptied when the next move or a drop is made. A card dropped by
 * the pointer has the focus at its new place as well, where the focus was on it or in it before.
 *
 * The grid always fills the height its container offers, and each card list is a fill barrier.
 */
const TLDataGrid: React.FC<TLCellProps> = ({ controlId }) => {
  const state = useTLState();
  const sendCommand = useTLCommand();
  const fillClass = useFill(true);
  const i18n = useI18N(I18N_KEYS);

  const columns = (state.columns as ColumnDescriptor[]) ?? [];
  const rows = (state.rows as RowDescriptor[] | undefined) ?? [];
  // A grid with rows keeps the cards in its rows, not in its columns - also while it shows no row.
  const hasRows = rows.length > 0 || columns.some((column) => column.cards === undefined);
  const selected = useMemo(() => new Set((state.selected as string[] | null) ?? []), [state.selected]);
  const multiSelect = state.multiSelect === true;
  const dragEnabled = state.dragEnabled === true;
  const dragKind = (state.dragKind as string | null) ?? undefined;
  const dropAcceptsAny = (state.dropAcceptsAny as boolean) ?? false;
  const dropAccepts = (state.dropAccepts as string[]) ?? [];
  const reorder = state.reorder === true;
  const showCounts = state.showCounts !== false;
  const showColumnHeaders = state.showColumnHeaders !== false;
  const showRowHeaders = state.showRowHeaders !== false;
  const columnSizing = (state.columnSizing as string | undefined) ?? 'fill';
  const dropVerdicts = (state.dropVerdicts as Record<string, DropVerdict>) ?? {};

  // The cells of the grid, by row and column; without rows, a single row of the columns.
  const grid: GridCell[][] = useMemo(() => (hasRows
    ? rows.map((row) => row.cells.map((cell, index) => ({
      key: cell.key,
      label: columns[index] ? columns[index].label + ', ' + row.label : row.label,
      rowLabel: row.label,
      cards: cell.cards,
    })))
    : [columns.map((column) => ({ key: column.key, label: column.label, rowLabel: null, cards: column.cards ?? [] }))]),
  [columns, rows, hasRows]);

  // The keyboard enters the grid in the cell of the selected card, or of the one selected last.
  const cellOf = (key: string) => grid.flat().find((cell) => cell.cards.some((card) => card.key === key));
  const entryCard = useEntryKey([...selected].find((key) => cellOf(key)), (key) => cellOf(key) !== undefined);
  const entryCell = entryCard === undefined ? undefined : cellOf(entryCard)?.key;

  const select = useCallback(
    (card: string, toggle: boolean, range: boolean) => {
      void sendCommand(CMD_SELECT_CARD, { [ARG_CARD]: card, [ARG_TOGGLE]: toggle, [ARG_RANGE]: range });
    },
    [sendCommand],
  );

  // -- Where an accepted drag currently hovers, or null while none does. --
  const [dropState, setDropState] = useState<DropState | null>(null);

  // -- Drop probes sent for the running drag: each target is asked once per drag. --
  const probesRef = useRef<{ drag: string; sent: Set<string> } | null>(null);

  const dropVerdict: DropVerdict | undefined = dropState?.probe ? dropVerdicts[dropState.probe] : undefined;
  const dropRefused = dropVerdict !== undefined && !dropVerdict.accepted;

  // A drag hovering the grid may end without any event reaching it: a refused drop is not
  // dispatched here, and the source's dragend reaches the source's control only.
  const dragHovers = dropState !== null;
  useEffect(() => {
    if (!dragHovers) {
      return undefined;
    }
    return onDragEnd(() => setDropState(null));
  }, [dragHovers]);

  // -- The cards dragged from this grid, marked once the browser has taken the drag image. --
  const [dragged, setDragged] = useState<ReadonlySet<string> | null>(null);
  useEffect(() => (dragged ? onDragEnd(() => setDragged(null)) : undefined), [dragged]);

  // -- Where the hint on a refused cell stands - at the pointer, beside the drag image - and the
  //    hint's way to follow it: dragover fires continuously, and only the hint re-renders for each
  //    move, not the grid. --
  const hintAnchorRef = useRef<HintAnchor>({ x: 0, y: 0, height: 0 });
  const hintMoveRef = useRef<((at: HintAnchor) => void) | null>(null);

  const handleCardDragStart = useCallback((card: CardDescriptor, event: React.DragEvent) => {
    if (isInteractiveWithin(event.target, event.currentTarget)) {
      // A drag begun on an input or a link inside the card belongs to that element. The card itself,
      // an option, counts as interactive by its role, but it is what is dragged.
      event.preventDefault();
      return;
    }
    // A selected card takes the other selected cards along, in display order.
    const keys = selected.has(card.key)
      ? grid.flat().flatMap((cell) => cell.cards.map((c) => c.key).filter((key) => selected.has(key)))
      : [card.key];
    writeDragPayload(event, { source: controlId, keys, selection: false, kind: dragKind });
    const marked = new Set(keys);
    // A drag cancelled before the image was taken has already ended: no card stays marked dragging.
    afterDragImage(() => {
      if (runningDrag()) {
        setDragged(marked);
      }
    });
  }, [controlId, dragKind, grid, selected]);

  const handleCardDragEnd = useCallback(() => {
    setDropState(null);
    setDragged(null);
  }, []);

  /**
   * The target a drag event over the given cell points at, or `null` where the cell accepts no
   * drop of the running drag.
   */
  const dropTargetAt = useCallback(
    (cell: GridCell, event: React.DragEvent): DropTarget | null => {
      const drag = runningDrag();
      const withinCell = drag !== null && drag.payload.source === controlId
        && drag.payload.keys.every((key) => cell.cards.some((card) => card.key === key));
      if (withinCell && !reorder) {
        return null;
      }
      if (reorder) {
        const boundary = cardBoundaryAt(event.clientY, event.currentTarget);
        if (boundary) {
          return boundary;
        }
      }
      return { target: cell.key, position: 'none' };
    }, [controlId, reorder]);

  const handleCellDragOver = useCallback((cell: GridCell, event: React.DragEvent) => {
    // Coarse acceptance from the payload's kind alone; whether this particular drop is possible
    // is the server's answer, given once it arrives.
    if (!dragKindAccepted(event.dataTransfer, dropAcceptsAny, dropAccepts)) {
      return;
    }
    const target = dropTargetAt(cell, event);
    if (target === null) {
      setDropState(null);
      return;
    }
    const drag = runningDrag();
    // The browser draws the drag image around the pointer; the hint stands beside it.
    const image = drag?.image ?? NO_DRAG_IMAGE;
    hintAnchorRef.current = { x: event.clientX, y: event.clientY + image.top, height: image.bottom - image.top };
    hintMoveRef.current?.(hintAnchorRef.current);
    let probe: string | null = null;
    if (drag) {
      probe = drag.id + '|' + target.target + '|' + target.position;
      let probes = probesRef.current;
      if (!probes || probes.drag !== drag.id) {
        probes = { drag: drag.id, sent: new Set() };
        probesRef.current = probes;
      }
      if (!probes.sent.has(probe)) {
        probes.sent.add(probe);
        void sendCommand(CMD_DROP_PROBE, {
          source: drag.payload.source,
          keys: drag.payload.keys,
          selection: drag.payload.selection,
          targetKey: target.target,
          zone: ZONE_OF_POSITION[target.position],
          drag: drag.id,
          probe,
        }, BACKGROUND_COMMAND);
      }
    }
    setDropState((previous) =>
      previous && previous.cell === cell.key && previous.target === target.target
          && previous.position === target.position && previous.probe === probe
        ? previous
        : { cell: cell.key, ...target, probe });
    const verdict = probe ? dropVerdicts[probe] : undefined;
    if (verdict && !verdict.accepted) {
      // Refused: leaving the default in place makes the target refuse the drop.
      event.dataTransfer.dropEffect = 'none';
      return;
    }
    event.preventDefault();
    event.dataTransfer.dropEffect = 'move';
  }, [dropAcceptsAny, dropAccepts, dropTargetAt, dropVerdicts, sendCommand]);

  // -- After a move by the keyboard, or a drop of the card that had the focus, the focus follows the
  //    moved card. Its element is keyed by the card, so React moves it - within the cell - or creates
  //    it anew - in another cell - once the new state arrives, and the browser drops the focus of a
  //    node it moves. The card, where it stood then, and whether its new place is announced; null while
  //    no move is pending. --
  const rootRef = useRef<HTMLDivElement | null>(null);
  const pendingMoveRef = useRef<{ key: string; cell: string; index: number; announce: boolean } | null>(null);

  // The place of the card moved last by the keyboard. The next move or drop empties it: the place may
  // be outdated then, and a place announced twice in a row would be no change to announce.
  const [announcement, setAnnouncement] = useState('');

  const handleCellDrop = useCallback((cell: GridCell, event: React.DragEvent) => {
    if (!dragKindAccepted(event.dataTransfer, dropAcceptsAny, dropAccepts)) {
      return;
    }
    const target = dropTargetAt(cell, event);
    setDropState(null);
    if (target === null) {
      return;
    }
    event.preventDefault();
    event.stopPropagation();
    const payload = readDragPayload(event.dataTransfer);
    if (payload) {
      pendingMoveRef.current = null;
      setAnnouncement('');
      if (payload.source === controlId) {
        const focused = cardElements(rootRef.current).find((card) => card.contains(document.activeElement))
          ?.getAttribute(ATTR_OPTION_KEY);
        const from = grid.flat().find((c) => c.cards.some((card) => card.key === focused));
        if (focused && from && payload.keys.includes(focused)) {
          pendingMoveRef.current = {
            key: focused,
            cell: from.key,
            index: from.cards.findIndex((card) => card.key === focused),
            announce: false,
          };
        }
      }
      void sendCommand(CMD_DROP, {
        source: payload.source,
        keys: payload.keys,
        selection: payload.selection,
        targetKey: target.target,
        zone: ZONE_OF_POSITION[target.position],
      });
    }
  }, [grid, controlId, dropAcceptsAny, dropAccepts, dropTargetAt, sendCommand]);

  const handleRootDragLeave = useCallback((event: React.DragEvent) => {
    // Moving among the grid's own descendants fires a leave on each one left behind; only leaving
    // the grid itself ends the highlight.
    if (!event.currentTarget.contains(event.relatedTarget as Node | null)) {
      setDropState(null);
    }
  }, []);

  // Without rows each column scrolls its cards and the grid the columns; with rows a box in the grid scrolls both.
  const revealed = useMemo(() => ({}), [grid, selected]);
  useRevealSelected(rootRef, revealed, { selected: SELECTED_CARD, sideways: true });

  // Files dragged from outside the browser, by operations of their own.
  const fileDrop = useFileDrop(filePlaceAt);

  const movedText = i18n['js.dataGrid.moved'];

  useLayoutEffect(() => {
    const pending = pendingMoveRef.current;
    if (pending === null) {
      return;
    }
    const cell = grid.flat().find((c) => c.cards.some((card) => card.key === pending.key));
    const index = cell ? cell.cards.findIndex((card) => card.key === pending.key) : -1;
    const element = cardElements(rootRef.current)
      .find((card) => card.getAttribute(ATTR_OPTION_KEY) === pending.key);
    // The card is gone, or the user went on before the new state arrived: the focus is not the
    // grid's to take back.
    const active = document.activeElement;
    if (!cell || !element || (active !== null && active !== document.body && !element.contains(active))) {
      pendingMoveRef.current = null;
      return;
    }
    if (cell.key === pending.cell && index === pending.index) {
      return;
    }
    pendingMoveRef.current = null;
    if (!pending.announce) {
      // The user sees where the card was dropped: it is not scrolled. An element in a card that was
      // moved within its cell still has the focus.
      if (!element.contains(active)) {
        element.focus({ preventScroll: true });
      }
      return;
    }
    element.focus();
    // A card moved within its cell keeps the focus without a focus event.
    revealFocusedCard(element);
    setAnnouncement(format(movedText, cell.label, String(index + 1), String(cell.cards.length)));
  }, [grid, movedText]);

  const handleMoveKey = useCallback((cell: GridCell, event: React.KeyboardEvent): boolean => {
    const direction = moveOf(event.key);
    if (!event.altKey || direction === null) {
      return false;
    }
    // Only a key pressed on a card itself moves it; one pressed in an element inside a card is that
    // element's.
    const target = event.target as Element;
    const index = target.parentElement === event.currentTarget
      ? cell.cards.findIndex((card) => card.key === target.getAttribute(ATTR_OPTION_KEY))
      : -1;
    // Without rows there is no cell above or below: up and down move a card among those of its cell only.
    const immovable = (direction === 'up' || direction === 'down') && !reorder && grid.length < 2;
    if (index < 0 || !dragEnabled || immovable || event.ctrlKey || event.metaKey || event.shiftKey) {
      return true;
    }
    const card = cell.cards[index];
    // The keyboard moves a card only where the pointer could: drag the card, and drop it on this grid.
    if (card.draggable === false || !kindAccepted(dragKind, dropAcceptsAny, dropAccepts)) {
      return true;
    }
    // The grid takes Alt + arrow over from the page: no scrolling, no step in the browser history.
    event.preventDefault();
    event.stopPropagation();
    // A selected card takes the other selected cards of its cell along, in display order.
    const moved = selected.has(card.key)
      ? cell.cards.map((c) => c.key).filter((key) => selected.has(key))
      : [card.key];
    const row = grid.findIndex((cells) => cells.some((c) => c.key === cell.key));
    const drop = keyboardDrop(grid, row, grid[row].findIndex((c) => c.key === cell.key), index, moved,
      direction, reorder);
    if (drop === null) {
      return true;
    }
    pendingMoveRef.current = { key: card.key, cell: cell.key, index, announce: true };
    setAnnouncement('');
    // The drop a drag of these cards would make there: the keys, not the selection, as in a drag.
    void sendCommand(CMD_DROP, {
      source: controlId,
      keys: moved,
      selection: false,
      targetKey: drop.target,
      zone: ZONE_OF_POSITION[drop.position],
    });
    return true;
  }, [grid, controlId, dragEnabled, dragKind, dropAcceptsAny, dropAccepts, reorder, selected, sendCommand]);

  /** The cell view of the given cell. */
  const renderCell = (
    cell: GridCell,
    labelledBy: string,
    layout: Pick<GridCellProps, 'header' | 'sizing' | 'place'>,
  ) => {
    const hovered = dropState !== null && dropState.cell === cell.key ? dropState : null;
    // The cell under the drag is marked as the target whenever it takes the drop, or as refusing
    // it; where the card lands beside another one, the insertion line at that card shows it in
    // addition.
    const cellState = hovered === null
      ? fileDrop.itemState(cell.key)
      : (dropRefused ? 'drop-refused' : 'drop-onto');
    const line = hovered !== null && !dropRefused && hovered.position !== 'none' ? hovered : null;
    return (
      <GridCellView
        key={cell.key}
        cell={cell}
        {...layout}
        labelledBy={labelledBy}
        isEntry={entryCell === undefined || entryCell === cell.key}
        selected={selected}
        multiSelect={multiSelect}
        dragEnabled={dragEnabled}
        select={select}
        cellState={cellState}
        cardState={(card) => stateAttr(
          card.locked === true && CARD_LOCKED,
          dragged !== null && dragged.has(card.key) && 'dragging',
          line !== null && line.target === card.key && (line.position === 'before' ? 'drop-before' : 'drop-after'),
          dropState === null && fileDrop.itemState(card.key),
        )}
        onCardDragStart={handleCardDragStart}
        onCardDragEnd={handleCardDragEnd}
        onCellDragOver={handleCellDragOver}
        onCellDrop={handleCellDrop}
        onMoveKey={handleMoveKey}
      />
    );
  };

  const labelId = (key: string) => `${controlId}-${key}`;

  const columnHeader = (column: ColumnDescriptor, place?: React.CSSProperties) => (
    <GridHeader key={column.key} className="tl-data-grid__header" labelId={labelId(column.key)}
      label={column.label} count={showCounts ? column.count : null} visible={showColumnHeaders} place={place} />
  );

  /** How wide the given column of a grid without rows is. */
  const sizingOf = (column: ColumnDescriptor): GridCellProps['sizing'] => {
    if (column.width != null) {
      return { modifier: ' tl-data-grid__column--fixed', style: { width: column.width } };
    }
    return columnSizing === SIZING_CONTENT ? { modifier: ' tl-data-grid__column--content' } : undefined;
  };

  return (
    <div id={controlId} ref={rootRef} className={rootClassName(state, 'tl-data-grid', fillClass)}
      data-tl-state={fileDrop.rootState}
      aria-busy={fileDrop.busy || undefined}
      onDragOver={fileDrop.onDragOver}
      onDragLeave={(event) => {
        fileDrop.onDragLeave(event);
        handleRootDragLeave(event);
      }}
      onDrop={fileDrop.onDrop}>
      {fileDrop.overlay}
      {/* Why the cell under the running drag refuses it: a tl-popover in the document body, so
          that neither the grid's scrolling nor its clipping can hide it. */}
      {dropRefused && dropVerdict?.reason && (
        <DropHint reason={dropVerdict.reason} start={hintAnchorRef.current} moveRef={hintMoveRef} />
      )}
      {hasRows ? (
        <div className="tl-data-grid__rows" style={{ gridTemplateColumns: columnTemplate(columns, columnSizing) }}>
          {showColumnHeaders ? (
            <div className="tl-data-grid__heads">
              {columns.map((column, c) => columnHeader(column, columnPlace(c)))}
            </div>
          ) : columns.map((column) => columnHeader(column))}
          {rows.map((row, r) => (
            <section key={row.key} className="tl-data-grid__row" aria-labelledby={labelId(row.key)}>
              <GridHeader className="tl-data-grid__row-header" titleClass="tl-data-grid__row-title"
                labelId={labelId(row.key)} label={row.label}
                count={showCounts ? row.count : null} visible={showRowHeaders} />
              <div className="tl-data-grid__cells">
                {grid[r].map((cell, c) => renderCell(cell,
                  columns[c] ? labelId(columns[c].key) + ' ' + labelId(row.key) : labelId(row.key),
                  { place: columnPlace(c) }))}
              </div>
            </section>
          ))}
        </div>
      ) : columns.map((column, c) => renderCell(grid[0][c], labelId(column.key),
        { header: columnHeader(column), sizing: sizingOf(column) }))}
      <div className="tl-data-grid__live tl-visually-hidden" role="status">{announcement}</div>
    </div>
  );
};

export default TLDataGrid;
