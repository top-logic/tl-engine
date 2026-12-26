import React, { createContext, useCallback, useContext, useMemo, useRef, useState } from 'react';

/**
 * State key telling a control displaying objects that a context menu encloses it which is to be told the
 * element it is opened on (ContextMenuSupport.REPORTS_CONTEXT_MENU on the server). Without it the control
 * leaves the gesture to the browser.
 */
export const REPORTS_CONTEXT_MENU = 'reportsContextMenu';

/** Word of `data-tl-state` marking the element an open context menu belongs to (menu.css). */
export const MENU_TARGET_STATE = 'menu-target';

/** A point of the viewport. */
export interface MenuPoint {
  x: number;
  y: number;
}

/** What the content of a context menu and the menu tell each other about the element it is opened on. */
export interface MenuTargetValue {
  /** Key of the element the open menu was requested on, `null` while the menu is closed or belongs to no element. */
  openedOn: string | null;
  /**
   * Names the element the running event requests the menu for, before the event reaches the menu.
   *
   * @param key - Unique on the page, e.g. the id of the control with the one of its element.
   * @param at - Where the menu stands when it is requested by the keyboard; without it, the menu stands below
   *   the active descendant of the focused element or below that element itself.
   */
  announce: (key: string, at?: MenuPoint) => void;
}

/** Outside every context menu: no element is marked and nobody listens. */
const NO_MENU: MenuTargetValue = Object.freeze({ openedOn: null, announce: () => {} });

const MenuTargetContext = createContext<MenuTargetValue>(NO_MENU);

/**
 * The element the innermost enclosing context menu is opened on. A control displaying objects announces the
 * element the user asks the menu for, and gives the element named by `openedOn` the state word
 * {@link MENU_TARGET_STATE}.
 */
export function useMenuTarget(): MenuTargetValue {
  return useContext(MenuTargetContext);
}

/** What a region opening a context menu over its content does about the element it is opened on. */
export interface MenuTargetRegion {
  /** Forgets what an earlier event announced; called when an event enters the region (capture phase). */
  reset: () => void;
  /** Takes over the announced element as the one the menu is opened on, and answers where the menu is to stand. */
  open: () => MenuPoint | undefined;
  /** Makes the element known to the content of the region. */
  provide: (content: React.ReactNode) => React.ReactElement;
}

/**
 * The part of a region opening a context menu over its content.
 *
 * @param menuOpen - Whether the menu of the region is open: its element is marked only as long.
 */
export function useMenuTargetRegion(menuOpen: boolean): MenuTargetRegion {
  const announced = useRef<{ key: string; at?: MenuPoint } | null>(null);
  const [opened, setOpened] = useState<string | null>(null);
  const announce = useCallback((key: string, at?: MenuPoint) => { announced.current = { key, at }; }, []);
  const reset = useCallback(() => { announced.current = null; }, []);
  const open = useCallback(() => {
    const current = announced.current;
    announced.current = null;
    setOpened(current?.key ?? null);
    return current?.at;
  }, []);
  const openedOn = menuOpen ? opened : null;
  const value = useMemo(() => ({ openedOn, announce }), [openedOn, announce]);
  const provide = (content: React.ReactNode) => React.createElement(MenuTargetContext.Provider, { value }, content);
  return { reset, open, provide };
}
