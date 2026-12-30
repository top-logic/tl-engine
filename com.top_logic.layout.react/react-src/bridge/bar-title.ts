/**
 * The title of an application bar is readable or not shown: a stump of a few letters says nothing and takes room the
 * way back and the buttons need. How little is too little is a token of the design system; whether a bar grants it is
 * measured here, for every component drawing such a bar.
 */
import React from 'react';
import { tokenPx } from './token-px';

/** The custom property of the design system naming the least width a cut title is shown in. */
const TITLE_READABLE = '--tl-size-app-bar-title-readable';

/** A computed length in px; 0 for a keyword (`auto`, `content`). */
function px(value: string): number {
  return parseFloat(value) || 0;
}

/**
 * The width an area of the bar holds on to when the title asks for room. An area that grows into free room holds its
 * flex basis (beyond it, it only takes what the title leaves), or its minimum if it starts from nothing; any other
 * area holds its width.
 */
function heldWidth(area: HTMLElement): number {
  const style = getComputedStyle(area);
  const width = area.getBoundingClientRect().width;
  if (px(style.flexGrow) > 0) {
    const basis = px(style.flexBasis);
    return basis > 0 ? Math.min(width, basis) : px(style.minWidth);
  }
  return width;
}

/**
 * Whether the title of a bar is to be hidden: shown, when the bar cuts it below its readable minimum (a title
 * shorter than that minimum counts with its own width); hidden, as long as the room the other areas leave is less
 * than that. It counts the minimum the other areas hold, not the widths they grew to in the freed room, so the
 * decision does not flip back and forth.
 *
 * @param bar The flex container laying out the title and the other areas.
 * @param heading The title, a child of the bar.
 * @param hidden Whether the title is hidden now.
 */
export function barTitleHidden(bar: HTMLElement, heading: HTMLElement, hidden: boolean): boolean {
  const natural = heading.scrollWidth;
  const need = Math.min(tokenPx(bar, TITLE_READABLE, 0), natural);
  if (!hidden) {
    const width = heading.clientWidth;
    return natural > width + 0.5 && width < need - 0.5;
  }
  const others = Array.from(bar.children).filter((child): child is HTMLElement =>
    child !== heading && child instanceof HTMLElement && getComputedStyle(child).display !== 'none'
      && getComputedStyle(child).position !== 'absolute');
  const barStyle = getComputedStyle(bar);
  const room = bar.clientWidth - px(barStyle.paddingLeft) - px(barStyle.paddingRight)
    - others.reduce((sum, area) => sum + heldWidth(area), 0) - px(barStyle.columnGap) * others.length;
  return room < need;
}

/** The elements to measure, and whether the title is to be hidden, see {@link useBarTitleHidden}. */
export interface BarTitle<B extends HTMLElement> {
  /** For the flex container laying out the title and the other areas. */
  barRef: React.RefObject<B | null>;
  /** For the title, a child of the bar. */
  titleRef: React.RefObject<HTMLHeadingElement | null>;
  /** Whether the title is to be hidden visually, taking no room; it stays the heading for assistive technology. */
  titleHidden: boolean;
}

/**
 * Whether the title of an application bar has too little room to be read ({@link barTitleHidden}), measured whenever
 * the bar or one of its areas changes its size.
 *
 * A hidden title keeps its text in one line (`white-space: nowrap`), by which it is measured, and is taken out of the
 * layout with `position: absolute`.
 *
 * @param content What the bar shows: the areas are measured anew when one of these values changes.
 */
export function useBarTitleHidden<B extends HTMLElement>(content: React.DependencyList): BarTitle<B> {
  const barRef = React.useRef<B>(null);
  const titleRef = React.useRef<HTMLHeadingElement>(null);
  const [titleHidden, setTitleHidden] = React.useState(false);

  React.useLayoutEffect(() => {
    const bar = barRef.current;
    const heading = titleRef.current;
    if (!bar || !heading || typeof ResizeObserver === 'undefined') {
      return undefined;
    }
    const measure = () => setTitleHidden(hidden => barTitleHidden(bar, heading, hidden));
    measure();
    const observer = new ResizeObserver(measure);
    observer.observe(bar);
    Array.from(bar.children).forEach(child => observer.observe(child));
    return () => observer.disconnect();
  }, content);

  return { barRef, titleRef, titleHidden };
}
