/**
 * The way from an entry of a menu to the button opening the menu. A menu that closes when one of its entries is
 * chosen, but keeps the entries mounted (the overflow menu of a toolbar), names its button by
 * {@link MENU_TRIGGER_ATTR}: whatever the entry opens - the list of a select, a menu the server answers with - cannot
 * stand at the entry, which has no box in the closed menu and takes no focus. It stands at the button instead.
 */

/** The attribute on the surface of a menu holding the ID of the button that opens it. */
export const MENU_TRIGGER_ATTR = 'data-tl-menu-trigger';

/**
 * The element a surface opened by the given one stands at, and that takes the focus when the surface closes: the
 * button of the menu the element is an entry of (see {@link MENU_TRIGGER_ATTR}), otherwise the element itself.
 */
export function popupAnchorOf(element: HTMLElement): HTMLElement {
  const triggerId = element.closest(`[${MENU_TRIGGER_ATTR}]`)?.getAttribute(MENU_TRIGGER_ATTR);
  return (triggerId ? document.getElementById(triggerId) : null) ?? element;
}

/**
 * The element a menu stands at that the server opens at the element with the given ID: that element, or, while it is
 * hidden in a closed menu, the button of that menu (see {@link popupAnchorOf}).
 */
export function displayedAnchor(id: string): HTMLElement | null {
  const element = document.getElementById(id);
  return element !== null && element.closest('[hidden]') !== null ? popupAnchorOf(element) : element;
}
