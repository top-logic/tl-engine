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

  /** The ID of the node carrying the cursor or, with a gap, of the one that has left it. */
  id: string | null;
}

/** What the nodes displayed now mean for the keyboard navigation. */
export interface TreeCursor extends CursorPlace {
  /**
   * The ID of the first selected node if it has been selected since the nodes were displayed last,
   * `null` otherwise. A node displayed again that was selected when it was hidden is none.
   */
  newlySelected: string | null;
}

/** The place of the cursor as the server knows it: where the user has moved it, or the node the server has selected. */
export interface ServerCursor {
  /** The ID of the node. */
  node: string;

  /** Differs each time the server selects a node, and stays when the user moves the cursor. */
  revision: number;

  /** While the node is not displayed: the {@link CursorPlace.gap} it has left. */
  gap?: number;
}

/**
 * The ID of the node the cursor was moved to last: by the user, or by the server selecting a node, which happens
 * once for each revision of the given cursor; `null` before. A tree that begins to be displayed takes over the
 * cursor the server knows: it was displayed at another place before.
 *
 * @returns The ID, and the function moving the cursor for the user.
 */
export function useCursorNode(serverCursor: ServerCursor | null): [string | null, (id: string) => void] {
  const [cursorId, setCursorId] = React.useState<string | null>(serverCursor?.node ?? null);
  const revision = serverCursor?.revision ?? 0;
  const [takenRevision, setTakenRevision] = React.useState(revision);
  if (serverCursor && revision !== takenRevision) {
    setTakenRevision(revision);
    setCursorId(serverCursor.node);
  }
  return [cursorId, setCursorId];
}

/** The nodes as displayed last, with the place of the cursor among them. */
interface Displayed {
  ids: string[];
  /** The selected nodes, and the ones that were selected when they were hidden. */
  selected: ReadonlySet<string>;
  place: CursorPlace;
}

/** The nodes as another display of the tree has left them, with the cursor at a gap; `null` without a gap. */
function displayedElsewhere(nodes: readonly CursorNode[], serverCursor: ServerCursor | null): Displayed | null {
  const gap = serverCursor?.gap;
  return serverCursor === null || gap === undefined ? null : {
    ids: nodes.map(node => node.id),
    selected: new Set(selectedIds(nodes)),
    place: { index: -1, gap, id: serverCursor.node },
  };
}

function selectedIds(nodes: readonly CursorNode[]): string[] {
  return nodes.filter(node => node.selected).map(node => node.id);
}

/** Finds the place of the cursor among the given nodes, see {@link useTreeCursor}. */
function locate(nodes: readonly CursorNode[], cursorId: string | null, displayed: Displayed | null): CursorPlace {
  const at = (id: string | undefined) => nodes.findIndex(node => node.id === id);
  const cursor = cursorId === null ? -1 : at(cursorId);
  if (cursor >= 0) {
    return { index: cursor, gap: -1, id: cursorId };
  }
  const isPlaced = displayed !== null && (displayed.place.index >= 0 || displayed.place.gap >= 0);
  if (!isPlaced || selectedIds(nodes).some(id => !displayed.selected.has(id))) {
    const selected = nodes.findIndex(node => node.selected);
    return { index: selected, gap: -1, id: selected < 0 ? null : nodes[selected].id };
  }
  const { ids, place } = displayed;
  const { id } = place;
  const same = id === null ? -1 : at(id);
  if (same >= 0) {
    return { index: same, gap: -1, id };
  }
  const former = place.index >= 0 ? place.index : place.gap;
  for (let n = former; n < ids.length; n++) {
    const behind = at(ids[n]);
    if (behind >= 0) return { index: -1, gap: behind, id };
  }
  for (let n = former - 1; n >= 0; n--) {
    const before = at(ids[n]);
    if (before >= 0) return { index: -1, gap: before + 1, id };
  }
  return { index: -1, gap: 0, id };
}

/**
 * The place of the keyboard cursor of a tree: the node with the given ID; without one, the selected
 * node, so that the keys take up a selection made elsewhere. When the node leaves the tree - it is
 * deleted, or its parent is collapsed -, the place is the gap it leaves, until another node is selected or
 * the node is displayed again. A tree that begins to be displayed starts at the gap the server knows.
 */
export function useTreeCursor(nodes: readonly CursorNode[], cursorId: string | null,
    serverCursor: ServerCursor | null): TreeCursor {
  const [initial] = React.useState(() => displayedElsewhere(nodes, serverCursor));
  const displayedRef = React.useRef<Displayed | null>(null);
  const cursor = React.useMemo(() => {
    const first = nodes.find(node => node.selected)?.id ?? null;
    const known = first !== null && displayedRef.current?.selected.has(first);
    return { ...locate(nodes, cursorId, displayedRef.current ?? initial), newlySelected: known ? null : first };
  }, [nodes, cursorId]);
  React.useEffect(() => {
    const ids = nodes.map(node => node.id);
    const visible = new Set(ids);
    const hidden = [...displayedRef.current?.selected ?? []].filter(id => !visible.has(id));
    displayedRef.current = { ids, selected: new Set([...selectedIds(nodes), ...hidden]), place: cursor };
  }, [nodes, cursor]);
  return cursor;
}
