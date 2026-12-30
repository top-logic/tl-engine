/**
 * Where the keyboard navigation of a tree continues, over changes of its nodes.
 */
import { React } from 'tl-react-bridge';

/** What the cursor needs to know of a node. */
interface CursorNode {
  id: string;
  selected: boolean;
}

/** The place of the cursor in the list of the visible nodes. */
export interface CursorPlace {
  /** The index of the node carrying the cursor, `-1` for none. */
  index: number;

  /**
   * After the node carrying the cursor has left the tree: the index of the node behind the gap, the
   * number of nodes for a gap at the end; `-1` without a gap. The arrow keys continue there: down at the
   * node that moved up into the gap, up at the node before.
   */
  gap: number;
}

/** The nodes as displayed last, with the place of the cursor among them. */
interface Displayed {
  ids: string[];
  selected: string[];
  place: CursorPlace;
}

function selectedIds(nodes: readonly CursorNode[]): string[] {
  return nodes.filter(node => node.selected).map(node => node.id);
}

/** Finds the place of the cursor among the given nodes, see {@link useTreeCursor}. */
function locate(nodes: readonly CursorNode[], cursorId: string | null, displayed: Displayed | null): CursorPlace {
  const at = (id: string | undefined) => nodes.findIndex(node => node.id === id);
  const cursor = cursorId === null ? -1 : at(cursorId);
  if (cursor >= 0) {
    return { index: cursor, gap: -1 };
  }
  const isPlaced = displayed !== null && (displayed.place.index >= 0 || displayed.place.gap >= 0);
  if (!isPlaced || selectedIds(nodes).some(id => !displayed.selected.includes(id))) {
    return { index: nodes.findIndex(node => node.selected), gap: -1 };
  }
  const { ids, place } = displayed;
  if (place.index >= 0) {
    const same = at(ids[place.index]);
    if (same >= 0) {
      return { index: same, gap: -1 };
    }
  }
  const former = place.index >= 0 ? place.index : place.gap;
  for (let n = former; n < ids.length; n++) {
    const behind = at(ids[n]);
    if (behind >= 0) return { index: -1, gap: behind };
  }
  for (let n = former - 1; n >= 0; n--) {
    const before = at(ids[n]);
    if (before >= 0) return { index: -1, gap: before + 1 };
  }
  return { index: -1, gap: 0 };
}

/**
 * The place of the keyboard cursor of a tree: the node with the given ID; without one, the selected
 * node, so that the keys take up a selection made elsewhere. When the node leaves the tree - it is
 * deleted, or its parent is collapsed -, the place is the gap it leaves, until another node is selected.
 */
export function useTreeCursor(nodes: readonly CursorNode[], cursorId: string | null): CursorPlace {
  const displayedRef = React.useRef<Displayed | null>(null);
  const place = React.useMemo(() => locate(nodes, cursorId, displayedRef.current), [nodes, cursorId]);
  React.useEffect(() => {
    displayedRef.current = { ids: nodes.map(node => node.id), selected: selectedIds(nodes), place };
  }, [nodes, place]);
  return place;
}
