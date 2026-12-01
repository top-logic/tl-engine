import React from 'react';
import { useScrollStrip } from './scroll-strip';

/** Attribute on the tab list while tabs are hidden before its visible part: the design system fades that edge out. */
export const MORE_START_ATTR = 'data-tl-more-start';

/** Attribute on the tab list while tabs are hidden after its visible part: the design system fades that edge out. */
export const MORE_END_ATTR = 'data-tl-more-end';

/** The selected tab inside the tab list. */
function selectedTab(list: HTMLElement): Element | null {
  return list.querySelector('[role="tab"][aria-selected="true"]');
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
 * The strip of a tab bar (tl-tabs__strip) around the tab list.
 *
 * <p>The tab list scrolls horizontally by itself when the tabs are wider than the strip: by
 * swiping, and by the mouse wheel and the trackpad sideways ({@link useScrollStrip}); the wheel never
 * selects a tab. While tabs are hidden before or after the visible part, the list carries
 * {@link MORE_START_ATTR} or {@link MORE_END_ATTR}, and the design system fades that edge out. The
 * selected tab is kept in view inside the list only.</p>
 */
export function TabStrip({ selected, onKeyDown, 'aria-label': ariaLabel, children }: TabStripProps) {
  const strip = useScrollStrip({ revealKey: selected, target: selectedTab });
  const more = {
    [MORE_START_ATTR]: strip.canScrollStart ? '' : undefined,
    [MORE_END_ATTR]: strip.canScrollEnd ? '' : undefined,
  };

  return (
    <div className="tl-tabs__strip">
      <div ref={strip.listRef} className="tl-tabs__list" role="tablist" aria-label={ariaLabel} onKeyDown={onKeyDown}
        {...more}>
        {children}
      </div>
    </div>
  );
}
