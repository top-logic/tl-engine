import { React, useTLState, useTLCommand, useI18N, TLChild, FillBarrier, rootClassName, stateAttr, usePart, ICON_CLOSE, useListReorder, reorderState, usePendingValue, moveItem, useTokenPx, activationProps, ActivationButton, ContentTitleProvider, useContentTitle, useElementText } from 'tl-react-bridge';
import type { ActivationAction } from 'tl-react-bridge';
import type { TLCellProps } from 'tl-react-bridge';

const { useCallback, useEffect, useLayoutEffect, useMemo, useRef, useState } = React;

const I18N_KEYS = {
  'js.dashboard.hideTile': 'Hide tile',
  'js.dashboard.tile': 'Tile {0}',
};

/** The space between the tiles, for the grid and its packing alike, while the design system is not loaded. */
const GAP_FALLBACK_PX = 16;

/** The command sending the new order of the shown tiles after the user moved one. */
const REORDER_COMMAND = 'reorder';

/** The argument of {@link REORDER_COMMAND}: the ids of the shown tiles in their new order. */
const ORDER_ARG = 'order';

/** The command running the action of a tile. */
const ACTIVATE_COMMAND = 'activate';

/** The command removing a tile from the dashboard; it can be added again by the dashboard's menu. */
const HIDE_COMMAND = 'hide';

/** The argument of {@link ACTIVATE_COMMAND} and {@link HIDE_COMMAND} naming the tile. */
const TILE_ID_ARG = 'tileId';

interface TileDescriptor {
  id: string;
  width: 'quarter' | 'third' | 'half' | 'two-thirds' | 'full';
  rowSpan: number;
  control: unknown;
  /** The name of the tile, absent for a tile the server knows none for; it is named after the title it displays. */
  label?: string | null;
  /** What the tile runs when activated, absent for a tile that only displays its content. */
  action?: ActivationAction | null;
  /** Whether the tile is withheld from the dashboard; it then carries no control. */
  hidden?: boolean;
}

interface Placement {
  id: string;
  colStart: number;
  colEnd: number;
  rowStart: number;
  rowEnd: number;
}

const WIDTH_FRACTION: Record<TileDescriptor['width'], number> = {
  'quarter': 0.25,
  'third': 1 / 3,
  'half': 0.5,
  'two-thirds': 2 / 3,
  'full': 1.0,
};

const COL_BREAKPOINTS = [1, 2, 3, 4];

/** The tiles a dashboard shows, in their order. */
function shownTiles(state: Record<string, unknown>): TileDescriptor[] {
  return ((state.children as TileDescriptor[]) ?? []).filter(t => t && t.id && !t.hidden);
}

/** The pixel value of a length the server states, such as the minimum column width `16rem`. */
function parseLengthPx(value: string, fontPx: number): number {
  const match = /^([\d.]+)(rem|em|px)?$/.exec(value.trim());
  if (!match) return 16 * fontPx;
  const num = parseFloat(match[1]);
  const unit = match[2] || 'px';
  if (unit === 'rem' || unit === 'em') return num * fontPx;
  return num;
}

function calcMaxColumns(containerWidth: number, minColPx: number): number {
  const raw = Math.max(1, Math.floor(containerWidth / minColPx));
  // Snap to nice numbers so items don't flicker between column counts.
  let snapped = 1;
  for (const b of COL_BREAKPOINTS) {
    if (raw >= b) snapped = b;
  }
  return snapped;
}

function itemSpan(width: TileDescriptor['width'], cols: number): number {
  const frac = WIDTH_FRACTION[width] ?? 1.0;
  return Math.max(1, Math.round(frac * cols));
}

function computeLayout(tiles: TileDescriptor[], cols: number): Placement[] {
  const safeCols = Math.max(1, cols);
  const occupied: Record<number, Record<number, boolean>> = {};
  const isOccupied = (r: number, c: number) => !!(occupied[r] && occupied[r][c]);
  const mark = (r: number, c: number) => {
    if (!occupied[r]) occupied[r] = {};
    occupied[r][c] = true;
  };

  const placements: Placement[] = [];
  let curRow = 0;
  let curCol = 0;

  const stretchLastInRow = (row: number) => {
    let last: Placement | null = null;
    for (const p of placements) if (p.rowStart === row) last = p;
    if (!last) return;
    let newEnd = last.colEnd;
    while (newEnd < safeCols && !isOccupied(row, newEnd)) newEnd++;
    if (newEnd !== last.colEnd) {
      for (let r = last.rowStart; r < last.rowEnd; r++) {
        for (let c = last.colEnd; c < newEnd; c++) mark(r, c);
      }
      last.colEnd = newEnd;
    }
  };

  for (const t of tiles) {
    const rowSpan = Math.max(1, t.rowSpan || 1);
    let span = Math.min(itemSpan(t.width, safeCols), safeCols);

    while (isOccupied(curRow, curCol)) {
      curCol++;
      if (curCol >= safeCols) { curCol = 0; curRow++; }
    }

    let freeInRow = 0;
    for (let c = curCol; c < safeCols; c++) {
      if (!isOccupied(curRow, c)) freeInRow++;
      else break;
    }

    if (span > freeInRow) {
      stretchLastInRow(curRow);
      curCol = 0;
      curRow++;
      while (isOccupied(curRow, curCol)) {
        curCol++;
        if (curCol >= safeCols) { curCol = 0; curRow++; }
      }
      freeInRow = 0;
      for (let c = curCol; c < safeCols; c++) {
        if (!isOccupied(curRow, c)) freeInRow++;
        else break;
      }
      span = Math.min(span, freeInRow);
    }

    const colStart = curCol;
    const colEnd = curCol + span;
    const rowStart = curRow;
    const rowEnd = curRow + rowSpan;
    placements.push({ id: t.id, colStart, colEnd, rowStart, rowEnd });
    for (let r = rowStart; r < rowEnd; r++) {
      for (let c = colStart; c < colEnd; c++) mark(r, c);
    }
    curCol = colEnd;
    if (curCol >= safeCols) { curCol = 0; curRow++; }
  }

  stretchLastInRow(curRow);

  // Fill row-span gaps: extend neighbors downward.
  let maxRow = 0;
  for (const p of placements) if (p.rowEnd > maxRow) maxRow = p.rowEnd;
  for (let r = 1; r < maxRow; r++) {
    for (let c = 0; c < safeCols; c++) {
      if (isOccupied(r, c)) continue;
      const above = placements.find(p => p.rowEnd === r && p.colStart <= c && c < p.colEnd);
      if (!above) continue;
      above.rowEnd = r + 1;
      for (let cc = above.colStart; cc < above.colEnd; cc++) mark(r, cc);
    }
  }

  return placements;
}

/** Properties of {@link TileContent}. */
interface TileContentProps {
  tileId: string;
  /** What activating the tile offers, absent for a tile that only displays its content. */
  action?: ActivationAction | null;
  activate: () => void;
  /** Whether the dashboard is rearranged: the action is not offered, and the tile is announced while it is moved. */
  editMode: boolean;
  /** Told the title the content displays while the dashboard is rearranged, `null` once there is none. */
  onTitle: (tileId: string, title: string | null) => void;
  /** The content. */
  children: React.ReactNode;
}

/**
 * The content of a tile with the button of its action, which is named after the title the content displays while the
 * tile has no name of its own (useContentTitle). A title appearing or going renders the button, not the content.
 */
const TileContent: React.FC<TileContentProps> = ({ tileId, action, activate, editMode, onTitle, children }) => {
  const contentRef = useRef<HTMLDivElement>(null);
  const [title, titleHost] = useContentTitle(contentRef);

  // The name of a tile being moved is part of a sentence, so it is needed as text; only then the title is observed.
  const titleText = useElementText(editMode ? title : null);
  useEffect(() => {
    onTitle(tileId, titleText);
    return () => onTitle(tileId, null);
  }, [onTitle, tileId, titleText]);

  return (
    <>
      {action && (
        // While the tiles are rearranged there is no button: the dashboard offers no action then.
        <ActivationButton action={action} activate={activate} enabled={!editMode} titleId={title?.id} />
      )}
      <div ref={contentRef} className="tl-overlay__base">
        <ContentTitleProvider host={titleHost}>{children}</ContentTitleProvider>
      </div>
    </>
  );
};

const TLDashboard: React.FC<TLCellProps> = ({ controlId }) => {
  const state = useTLState();
  const sendCommand = useTLCommand();

  const minColWidth = (state.minColWidth as string) ?? '16rem';
  const rowHeight = (state.rowHeight as string) ?? '16rem';
  // A withheld tile is left out of the grid, which closes the gap.
  const { value: tiles, edit: editTiles } = usePendingValue(shownTiles);

  const containerRef = useRef<HTMLDivElement>(null);
  // Unknown until the dashboard is measured. No tile is rendered before, so that its content is laid out once, for
  // the size it is shown in.
  const [cols, setCols] = useState<number | null>(null);
  const editMode = state.editMode === true;

  // The space between the tiles is the design system's, read where the grid is drawn.
  const gap = useTokenPx(containerRef, '--tl-space-md', GAP_FALLBACK_PX);

  // Compute the column count before the first paint, and again on resize.
  useLayoutEffect(() => {
    const el = containerRef.current;
    if (!el) return;
    const fontPx = parseFloat(getComputedStyle(document.documentElement).fontSize) || 16;
    const minPx = parseLengthPx(minColWidth, fontPx);
    const update = () => setCols(calcMaxColumns(el.clientWidth, minPx));
    update();
    const ro = new ResizeObserver(update);
    ro.observe(el);
    return () => ro.disconnect();
  }, [minColWidth]);

  const placements = useMemo(() => (cols === null ? [] : computeLayout(tiles, cols)), [tiles, cols]);
  const placementById = useMemo(() => {
    const m: Record<string, Placement> = {};
    for (const p of placements) m[p.id] = p;
    return m;
  }, [placements]);

  const i18n = useI18N(I18N_KEYS);
  const Button = usePart('Button');

  // --- Moving tiles (edit mode only): the common gesture, along the row of tiles ---

  /** Sends the order of the tiles after the tile at {@code from} moved to {@code to}. */
  const moveTile = useCallback((from: number, to: number) => {
    editTiles(REORDER_COMMAND, moveItem(tiles, from, to, t => t.id), moved => ({ [ORDER_ARG]: moved.map(t => t.id) }));
  }, [tiles, editTiles]);

  // The titles the tiles display, by tile id, while the dashboard is rearranged.
  const [titles, setTitles] = useState<Record<string, string | null>>({});
  const noteTitle = useCallback((tileId: string, title: string | null) => {
    setTitles(known => ((known[tileId] ?? null) === title ? known : { ...known, [tileId]: title }));
  }, []);

  const reorder = useListReorder({
    axis: 'horizontal',
    wraps: true,
    onMove: moveTile,
    enabled: editMode,
    handle: false,
    count: tiles.length,
    // A tile is announced under its name, else under the title it displays, a tile without both by its position.
    labelOf: index => tiles[index]?.label || titles[tiles[index]?.id] || i18n['js.dashboard.tile'].replace('{0}', String(index + 1)),
    keyOf: index => tiles[index]?.id ?? String(index),
  });

  // --- Activation ---

  const activateTile = useCallback((tileId: string) => {
    sendCommand(ACTIVATE_COMMAND, { [TILE_ID_ARG]: tileId });
  }, [sendCommand]);

  // --- Hiding ---

  const hideTile = useCallback((tileId: string) => {
    sendCommand(HIDE_COMMAND, { [TILE_ID_ARG]: tileId });
  }, [sendCommand]);

  /**
   * A press on the hide button must not begin moving the tile it sits in: the tile is draggable in
   * edit mode, and a drag would start from the button as from any other point of the tile.
   */
  const preventDrag = useCallback((e: React.DragEvent<HTMLDivElement>) => {
    e.preventDefault();
    e.stopPropagation();
  }, []);

  // Columns, row height and gap are data of the packing; the design system has no form for them.
  const gridStyle: React.CSSProperties = {
    display: 'grid',
    gridTemplateColumns: `repeat(${cols ?? 1}, 1fr)`,
    gridAutoRows: rowHeight,
    gap: `${gap}px`,
  };

  return (
    <div
      id={controlId}
      ref={containerRef}
      className={rootClassName(state, 'tl-dashboard', 'tl-inset')}
      data-tl-state={stateAttr(editMode && 'edit')}
    >
      <div className="tl-dashboard__grid" data-tl-axis="horizontal" style={gridStyle} {...reorder.containerProps}>
        {tiles.map((tile, index) => {
          const p = placementById[tile.id];
          if (!p) return null;
          const style: React.CSSProperties = {
            gridColumn: `${p.colStart + 1} / ${p.colEnd + 1}`,
            gridRow: `${p.rowStart + 1} / ${p.rowEnd + 1}`,
          };
          const action = tile.action;
          const activation = activationProps(action, () => activateTile(tile.id), 'click', !editMode);
          return (
            // While the dashboard is rearranged, the tile is what the keyboard moves: focusable, named and
            // described by the reorder gesture, Alt + arrow key moves it one place.
            // A press anywhere on the tile activates it - except while the dashboard is rearranged, while the
            // action is refused, and where the press landed on content answering it itself (activationProps).
            <div
              key={tile.id}
              {...activation}
              className={['tl-card tl-dashboard__tile tl-overlay tl-overlay--fill', activation.className]
                .filter(Boolean).join(' ')}
              style={style}
              data-tl-state={reorderState(reorder.itemState(index))}
              tabIndex={editMode ? 0 : undefined}
              // A group, so that the name the reorder gesture gives it is allowed (a generic div takes none).
              role={editMode ? 'group' : undefined}
              {...reorder.itemProps(index)}
              {...reorder.handleProps(index)}
            >
              <TileContent tileId={tile.id} action={action} activate={() => activateTile(tile.id)} editMode={editMode}
                onTitle={noteTitle}>
                <FillBarrier>
                  <TLChild control={tile.control} />
                </FillBarrier>
              </TileContent>
              {editMode && (
                // Takes the pointer from the content, so that a press moves the tile.
                <div className="tl-overlay__layer tl-overlay__layer--fill">
                  <div className="tl-dashboard__cover" />
                </div>
              )}
              {editMode && (
                // After the cover, so that it lies above it and is the one thing in a tile being
                // rearranged that answers the pointer instead of starting a move.
                <div className="tl-overlay__layer tl-overlay__layer--top-right">
                  <div className="tl-overlay__action" draggable onDragStart={preventDrag}>
                    <Button
                      label={i18n['js.dashboard.hideTile']}
                      image={ICON_CLOSE}
                      display="icon-only"
                      appearance="ghost"
                      small
                      onClick={() => hideTile(tile.id)}
                    />
                  </div>
                </div>
              )}
            </div>
          );
        })}
      </div>
      {reorder.announcer}
    </div>
  );
};

export default TLDashboard;
