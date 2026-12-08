import React, { useCallback, useRef } from 'react';
import { useI18N } from './i18n';
import { ThemeIcon } from './ThemeIcon';
import { ICON_NEXT, ICON_PREVIOUS } from './icons';
import { tooltipProps } from './tooltip-host';
import { EDGE_END, EDGE_START, isRightToLeft, useScrollStrip } from './scroll-strip';
import type { StripEdge, StripInsets } from './scroll-strip';

/** I18N key of the label of the button scrolling to the tabs before the visible ones. */
export const SCROLL_START_KEY = 'js.tabs.scrollStart';

/** I18N key of the label of the button scrolling to the tabs after the visible ones. */
export const SCROLL_END_KEY = 'js.tabs.scrollEnd';

/** Texts of the scroll buttons; the server translates them (I18NConstants). */
const I18N_KEYS = {
  [SCROLL_START_KEY]: 'Show previous tabs',
  [SCROLL_END_KEY]: 'Show next tabs',
};

/** The classes of a scroll button: a small ghost icon button of the design system, on the surface of a button over a surface (tl-overlay__action). */
const SCROLL_BUTTON_CLASS = 'tl-button tl-button--icon tl-button--sm tl-button--ghost';

/** The selected tab inside the tab list. */
function selectedTab(list: HTMLElement): Element | null {
  return list.querySelector('[role="tab"][aria-selected="true"]');
}

/**
 * The width the given overlay covers at its end of the given tab list: none while it is hidden. The
 * end {@link EDGE_START} is the left one, from right to left the right one.
 */
function coveredWidth(list: HTMLElement, overlay: HTMLElement | null, edge: StripEdge): number {
  if (!overlay || overlay.hidden) {
    return 0;
  }
  const listBox = list.getBoundingClientRect();
  const box = overlay.getBoundingClientRect();
  const atLeft = (edge === EDGE_START) !== isRightToLeft(list);
  return Math.max(0, atLeft ? box.right - listBox.left : listBox.right - box.left);
}

/** Keeps the focus where it is: a scroll button is a pointer affordance, never a focus target. */
function keepFocus(e: React.MouseEvent): void {
  e.preventDefault();
}

/** Props of {@link TabStrip}. */
export interface TabStripProps {
  /** The ID of the selected tab; each change scrolls the selected tab into view inside the strip. */
  selected: string;

  /** The key handler of the tab list, see {@link useTabList}. */
  onKeyDown: (e: React.KeyboardEvent) => void;

  /** The accessible name of the tab list. */
  'aria-label'?: string;

  /** The tab buttons. */
  children: React.ReactNode;
}

/**
 * The strip of a tab bar (tl-tabs__strip): the tab list with a scroll button laid over each end.
 *
 * <p>The tab list scrolls horizontally by itself when the tabs are wider than the strip: by
 * swiping, by the mouse wheel and the trackpad sideways ({@link useScrollStrip}; the wheel never
 * selects a tab), and by the scroll buttons. A scroll button lies over its end of the tab list and
 * takes no space of its own; it is there only while tabs are hidden in its direction and may cover
 * a part of a tab scrolled out. Scrolled fully to an end, the button of that end is hidden and the
 * first or last tab is free. A press scrolls by about the visible width
 * ({@link ScrollStrip.scrollPage}).</p>
 *
 * <p>The selected tab is kept in view inside the list only, clear of the buttons.</p>
 */
export function TabStrip({ selected, onKeyDown, 'aria-label': ariaLabel, children }: TabStripProps) {
  const i18n = useI18N(I18N_KEYS);
  const startRef = useRef<HTMLDivElement>(null);
  const endRef = useRef<HTMLDivElement>(null);
  const insets = useCallback((list: HTMLElement): StripInsets => ({
    start: coveredWidth(list, startRef.current, EDGE_START),
    end: coveredWidth(list, endRef.current, EDGE_END),
  }), []);
  const strip = useScrollStrip({ revealKey: selected, target: selectedTab, insets });

  const button = (edge: StripEdge, shown: boolean, labelKey: string, icon: string,
    ref: React.RefObject<HTMLDivElement | null>) => (
    <div ref={ref} className="tl-overlay__action tl-tabs__scroll" data-tl-edge={edge} hidden={!shown}>
      <button
        type="button"
        className={SCROLL_BUTTON_CLASS}
        tabIndex={-1}
        aria-label={i18n[labelKey]}
        {...tooltipProps(i18n[labelKey])}
        onMouseDown={keepFocus}
        onClick={() => strip.scrollPage(edge)}
      >
        <ThemeIcon encoded={icon} className="tl-icon-sm" />
      </button>
    </div>
  );

  return (
    <div className="tl-tabs__strip">
      <div ref={strip.listRef} className="tl-tabs__list" role="tablist" aria-label={ariaLabel} onKeyDown={onKeyDown}>
        {children}
      </div>
      {button(EDGE_START, strip.canScrollStart, SCROLL_START_KEY, ICON_PREVIOUS, startRef)}
      {button(EDGE_END, strip.canScrollEnd, SCROLL_END_KEY, ICON_NEXT, endRef)}
    </div>
  );
}
