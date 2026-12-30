/**
 * Where the keyboard enters a display of objects - a table, a tree, a list, a board: the display marks the place, and
 * whoever gives the focus to a region holding such a display reads the mark. A region is the list of a master-detail
 * that is displayed again, or the frame of a stack.
 */
import { isDisplayed } from './bar-focus';
import { isEditorTarget } from './editor-target';
import { tabStops } from './focus-trap';

/** The attribute {@link keyboardEntry} reads {@link keyboardEntryProps} from. */
export const KEYBOARD_ENTRY_ATTR = 'data-tl-keyboard-entry';

/** What takes the focus without an attribute of its own. */
const NATIVELY_FOCUSABLE = 'button:not(:disabled), a[href]';

/**
 * Marks an element of a display as the place the keyboard enters the display at.
 *
 * The element takes the focus itself where it can. Otherwise its first stop of the Tab key does: the option of a list
 * box that holds the roving tab stop, not a button in an option before it. A display whose objects are tab stops of their own marks the one the user
 * continues at.
 *
 * @param isEntry Whether the element is the place, for a display that decides among several.
 */
export function keyboardEntryProps(isEntry = true): { [KEYBOARD_ENTRY_ATTR]?: '' } {
  return isEntry ? { [KEYBOARD_ENTRY_ATTR]: '' } : {};
}

/**
 * The element taking the focus in the first display of the region that says where the keyboard enters it; `null` where
 * none does, or none has anything that takes the focus. Never an input, which would open the keyboard of a phone.
 */
export function keyboardEntry(region: HTMLElement): HTMLElement | null {
  for (const marked of region.querySelectorAll<HTMLElement>(`[${KEYBOARD_ENTRY_ATTR}]`)) {
    if (!isDisplayed(marked) || marked.closest('[inert]')) continue;
    if (marked.hasAttribute('tabindex') || marked.matches(NATIVELY_FOCUSABLE)) return marked;
    const stops = tabStops(marked).filter(element => !isEditorTarget(element));
    const stop = stops.find(element => !isInPassedItem(element, marked)) ?? stops[0];
    if (stop) return stop;
  }
  return null;
}

/** Whether the stop is content of an item of the display, e.g. a button in a card, that is not its tab stop itself. */
function isInPassedItem(stop: HTMLElement, display: HTMLElement): boolean {
  const item = stop.parentElement?.closest('[tabindex="-1"]');
  return !!item && item !== display && display.contains(item);
}
