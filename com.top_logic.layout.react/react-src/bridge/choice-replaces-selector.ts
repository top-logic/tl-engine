/**
 * Whether choosing an entry of a selector - a tree, a table - replaces the selector by what the entry shows.
 *
 * Where a selector and the detail of its selection are both visible, the selection follows the keyboard cursor: the
 * arrow keys leaf through the details. Where the detail takes the place of the selector, that would hide the selector at
 * the first press of an arrow key. The container that exchanges the two says so with {@link ChoiceReplacesSelector};
 * a selector asks {@link useChoiceReplacesSelector} and lets the keys that move its cursor move the cursor alone then,
 * so that only Enter and Space choose.
 */
import { createContext, useContext } from 'react';

const ChoiceReplacesSelectorContext = createContext(false);

/**
 * Tells the selectors inside whether choosing an entry replaces them. The innermost statement holds: a container says
 * `true` around a selector it exchanges for the detail, and `false` around a detail and around a surface of its own
 * (a popover).
 */
export const ChoiceReplacesSelector = ChoiceReplacesSelectorContext.Provider;

/** Whether choosing an entry of the calling selector replaces the selector, see {@link ChoiceReplacesSelector}. */
export function useChoiceReplacesSelector(): boolean {
  return useContext(ChoiceReplacesSelectorContext);
}
