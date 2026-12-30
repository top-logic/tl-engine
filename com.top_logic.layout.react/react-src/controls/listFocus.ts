import { focusIfLost, isBehindTrap, isEditorTarget, tabStops } from 'tl-react-bridge';

/** The elements showing the objects of a list, which the arrow keys work in: a table, a tree, a card grid. */
const LIST_SELECTOR = ['grid', 'treegrid', 'tree', 'listbox'].map(role => `[role="${role}"]`).join(',');

/**
 * The element in the region of a list where the keyboard continues: its table or tree, otherwise the first stop of the
 * Tab key that is neither a command of a toolbar nor an input, which would open the keyboard of a phone over the list;
 * `null` for none.
 */
function focusInList(pane: HTMLElement): HTMLElement | null {
  const stops = tabStops(pane).filter(stop => !isEditorTarget(stop) && !stop.closest('[role="toolbar"]'));
  return stops.find(stop => stop.closest(LIST_SELECTOR)) ?? stops[0] ?? null;
}

/**
 * The element taking the focus in a region that is displayed again: the one that had it last, otherwise the table or
 * tree (see {@link focusInList}), and the region itself if it has nothing that takes the focus.
 *
 * @param pane The region, `null` for none.
 * @param last The element in the region that had the focus last, if any.
 */
export function returnFocus(pane: HTMLElement | null, last: HTMLElement | undefined): HTMLElement | null {
  // Not into an input: that would open the keyboard of a phone over the list.
  if (last?.isConnected && !isEditorTarget(last)) return last;
  const target = pane && focusInList(pane);
  if (target) return target;
  if (pane && !pane.hasAttribute('tabindex')) pane.setAttribute('tabindex', '-1');
  return pane;
}

/** How long {@link focusWhileSettling} follows the changes of the page, in ms. */
const SETTLE_MS = 500;

/**
 * Hands a lost focus to the given element, like {@link focusIfLost}, and goes on doing so while the page settles: the
 * element is asked for again with every frame, for one drawn by a control whose update reaches the page a moment later.
 * As soon as the user has put the focus elsewhere, it stays there.
 *
 * @returns A function giving the hand-over up.
 */
export function focusWhileSettling(
  target: () => HTMLElement | null, isLost: (active: Element) => boolean): () => void {
  const deadline = Date.now() + SETTLE_MS;
  let placed: Element | null = null;
  let frame = 0;
  let stop = () => {};
  const attempt = () => {
    stop();
    stop = focusIfLost(target, active => active === placed || isLost(active));
    const element = target();
    if (element && document.activeElement === element) placed = element;
    // Behind a modal surface, the hand-over waits for the surface.
    if (Date.now() < deadline && !(element && isBehindTrap(element))) frame = requestAnimationFrame(attempt);
  };
  attempt();
  return () => {
    cancelAnimationFrame(frame);
    stop();
  };
}
