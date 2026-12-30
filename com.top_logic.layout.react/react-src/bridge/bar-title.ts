/**
 * The title of an application bar is readable or not shown: a stump of a few letters says nothing and takes room the
 * way back and the buttons need. How little is too little is a token of the design system; whether a bar grants it is
 * measured here, for every component drawing such a bar.
 */
import React from 'react';
import { tokenPx } from './token-px';

/** The custom property of the design system naming the least width a cut title is shown in. */
const TITLE_READABLE = '--tl-size-app-bar-title-readable';

/** The custom property of the design system naming the width a title keeps before it is cut further. */
const TITLE_MIN = '--tl-size-app-bar-title-min';

/**
 * The width a cut title needs to be read: that of its first word with the ellipsis behind it, since a part of a word
 * is a stump in every font. At least {@link TITLE_READABLE}, and for a long word no more than {@link TITLE_MIN}, a
 * width in which a part of it is telling. A title shorter than that needs its own width.
 */
function readableWidth(bar: HTMLElement, heading: HTMLElement): number {
  const least = tokenPx(bar, TITLE_READABLE, 0);
  const most = Math.max(least, tokenPx(bar, TITLE_MIN, least));
  // An ellipsis is at most as wide as the font is high.
  const word = firstWordWidth(heading) + px(getComputedStyle(heading).fontSize);
  return Math.min(heading.scrollWidth, Math.max(least, Math.min(word, most)));
}

/** The width of the first word of a title, however little of it is shown; 0 in a DOM without layout. */
function firstWordWidth(heading: HTMLElement): number {
  const text = heading.firstChild;
  const word = text instanceof Text ? /\S+/.exec(text.data) : null;
  if (!word) {
    return 0;
  }
  const range = document.createRange();
  range.setStart(text!, word.index);
  range.setEnd(text!, word.index + word[0].length);
  return range.getBoundingClientRect?.().width ?? 0;
}

/** A computed length in px; 0 for a keyword (`auto`, `content`). */
function px(value: string): number {
  return parseFloat(value) || 0;
}

/**
 * The width an area of the bar holds on to when the title asks for room. An area that grows into free room holds its
 * flex basis (beyond it, it only takes what the title leaves), or its minimum if it starts from nothing; any other
 * area holds its width. A negative margin gives room back; a positive one may be `auto`, which holds none.
 */
function heldWidth(area: HTMLElement): number {
  const style = getComputedStyle(area);
  const width = area.getBoundingClientRect().width;
  const margins = Math.min(0, px(style.marginLeft)) + Math.min(0, px(style.marginRight));
  if (px(style.flexGrow) > 0) {
    const basis = px(style.flexBasis);
    return margins + (basis > 0 ? Math.min(width, basis) : px(style.minWidth));
  }
  return margins + width;
}

/**
 * Whether the title of a bar is to be hidden: shown, when the bar cuts it below its {@link readableWidth readable
 * width}; hidden, as long as the room the other areas leave is less
 * than that. It counts the minimum the other areas hold, not the widths they grew to in the freed room, so the
 * decision does not flip back and forth.
 *
 * @param bar The flex container laying out the title and the other areas.
 * @param heading The title, a child of the bar.
 * @param hidden Whether the title is hidden now.
 */
export function barTitleHidden(bar: HTMLElement, heading: HTMLElement, hidden: boolean): boolean {
  const natural = heading.scrollWidth;
  const need = readableWidth(bar, heading);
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
  return room < need - 0.5;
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
