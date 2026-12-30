/**
 * Showing the selected node of a tree that is displayed, without a gesture of the user on it.
 */
import { React, revealInBox } from 'tl-react-bridge';

/** The first selected node of a tree. */
const SELECTED_NODE = '[role="treeitem"][aria-selected="true"]';

/** What the user does to scroll or to work with the page. */
const USER_INPUT = ['wheel', 'touchstart', 'pointerdown', 'keydown'] as const;

/**
 * Scrolls a tree to its first selected node when the tree is displayed for the first time, and when its search is
 * cleared.
 *
 * What the tree needs for it may arrive later: its container bounds it only after it has been rendered (see
 * {@link useFill}), and the server may select the node in a later update than the one bringing the nodes. The tree
 * therefore keeps showing the node, on each change of its nodes and of its size, until the user does anything on the
 * page. From then on it stays where the user has it. Input before a tree has a size (in a hidden place of the page)
 * does not count.
 *
 * Only the tree itself is scrolled, by as little as needed, and the focus stays where it is. In a flow region, where
 * the tree is as high as its nodes, the column around it is not moved.
 *
 * @param listRef The element of the tree, which scrolls its nodes.
 * @param nodes The displayed nodes, another object whenever they change.
 * @param isFiltered Whether the tree is narrowed to the hits of a search.
 */
export function useRevealSelected(listRef: React.RefObject<HTMLElement | null>, nodes: unknown,
    isFiltered: boolean): void {
  // Whether the selected node is kept in view.
  const isShowingRef = React.useRef(true);
  const wasFilteredRef = React.useRef(isFiltered);

  const reveal = React.useCallback(() => {
    const list = listRef.current;
    const selected = isShowingRef.current && list?.querySelector(SELECTED_NODE);
    if (list && selected && list.clientHeight > 0) {
      revealInBox(list, selected);
    }
  }, [listRef]);

  React.useEffect(() => {
    if (wasFilteredRef.current && !isFiltered) {
      isShowingRef.current = true;
    }
    wasFilteredRef.current = isFiltered;
    reveal();
  }, [nodes, isFiltered, reveal]);

  React.useEffect(() => {
    const list = listRef.current;
    if (!list) {
      return undefined;
    }
    const onInput = () => {
      if (list.clientHeight > 0) {
        isShowingRef.current = false;
      }
    };
    const observer = typeof ResizeObserver === 'undefined' ? null : new ResizeObserver(reveal);
    observer?.observe(list);
    USER_INPUT.forEach(type => document.addEventListener(type, onInput, { capture: true, passive: true }));
    return () => {
      observer?.disconnect();
      USER_INPUT.forEach(type => document.removeEventListener(type, onInput, { capture: true }));
    };
  }, [listRef, reveal]);
}
