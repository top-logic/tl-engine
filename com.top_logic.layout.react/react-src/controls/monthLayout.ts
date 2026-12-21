/**
 * The events of a week of the calendar's month, placed in rows as many as the week has room for.
 *
 * Events of a whole day or longer are bars over their days, packed into the topmost row in which all their days are
 * free. Timed events are chips on their day, in the topmost rows of their column the bars leave free. A column with more
 * entries than rows gives its last row to "+n more"; every entry that is not shown is counted in each column it
 * covers, so no event of the week disappears without a count.
 */

import type React from 'react';

/** What the layout reads of an event. */
export interface WeekEvent {
  start: number;
  end: number;
  allDay: boolean;
}

/** An event as the month shows it in a week: a filled bar over its days, or a chip on its day. */
export interface MonthEntry<E extends WeekEvent> {
  ev: E;
  bar: boolean;
  placement: React.CSSProperties;
}

/** The "+n more" of a day of a week. */
export interface MoreEntry {
  day: number;
  count: number;
  placement: React.CSSProperties;
}

const MS_DAY = 86400000;

/** The start of the day after the given day start, in local time. */
function nextDay(day: number): number {
  const d = new Date(day);
  d.setDate(d.getDate() + 1);
  return d.getTime();
}

interface Slot<E extends WeekEvent> {
  ev: E;
  bar: boolean;
  from: number;
  toExcl: number;
  row: number;
}

/**
 * Places the events of one week.
 *
 * @param days The starts of the seven days of the week, in order.
 * @param events All events; those outside the week are skipped.
 * @param limit The number of rows the week has room for; at least one is used.
 */
export function layoutWeek<E extends WeekEvent>(days: readonly number[], events: readonly E[], limit: number):
    { entries: MonthEntry<E>[]; more: MoreEntry[] } {
  const rows = Math.max(1, Math.floor(limit));
  const ends = days.map((day, i) => (i + 1 < days.length ? days[i + 1] : nextDay(day)));
  const weekStart = days[0];
  const weekEnd = ends[ends.length - 1];

  // The column of a moment: the day it falls in (from the days, not by division, so a day of 23 or 25 hours counts).
  const columnOf = (ms: number) => {
    let i = 0;
    while (i + 1 < days.length && days[i + 1] <= ms) {
      i++;
    }
    return i;
  };

  const taken: boolean[][] = [];
  const isFree = (row: number, from: number, toExcl: number) => {
    for (let c = from; c < toExcl; c++) {
      if (taken[row]?.[c]) {
        return false;
      }
    }
    return true;
  };
  const take = (row: number, from: number, toExcl: number) => {
    taken[row] ??= [];
    for (let c = from; c < toExcl; c++) {
      taken[row][c] = true;
    }
  };

  const slots: Slot<E>[] = [];

  // Bars: earlier first, of the same start the longer first; each in the topmost row free over all its days.
  const isBar = (ev: E) => ev.allDay || ev.end - ev.start >= MS_DAY;
  events
    .filter((ev) => isBar(ev) && ev.start < weekEnd && Math.max(ev.end, ev.start + 1) > weekStart)
    .sort((a, b) => a.start - b.start || (b.end - b.start) - (a.end - a.start))
    .forEach((ev) => {
      const from = ev.start <= weekStart ? 0 : columnOf(ev.start);
      // The first day not covered; an event of no length still covers its day.
      const last = ev.end >= weekEnd ? days.length - 1 : columnOf(ev.end - 1);
      const toExcl = Math.max(from + 1, last + 1);
      let row = 0;
      while (!isFree(row, from, toExcl)) {
        row++;
      }
      take(row, from, toExcl);
      slots.push({ ev, bar: true, from, toExcl, row });
    });

  // Chips: per day in order of time, each in the topmost row its day leaves free (also above a bar of the day).
  days.forEach((day, ci) => {
    events
      .filter((ev) => !isBar(ev) && ev.start >= day && ev.start < ends[ci])
      .sort((a, b) => a.start - b.start)
      .forEach((ev) => {
        let row = 0;
        while (!isFree(row, ci, ci + 1)) {
          row++;
        }
        take(row, ci, ci + 1);
        slots.push({ ev, bar: false, from: ci, toExcl: ci + 1, row });
      });
  });

  // A column overflows when an entry lies below the last row; then its last row holds "+n more".
  const over = days.map((_, ci) => slots.some((s) => s.from <= ci && ci < s.toExcl && s.row >= rows));
  const covers = (s: Slot<E>, pred: (ci: number) => boolean) => {
    for (let c = s.from; c < s.toExcl; c++) {
      if (pred(c)) {
        return true;
      }
    }
    return false;
  };
  const shown = (s: Slot<E>) => s.row < rows && !(s.row === rows - 1 && covers(s, (c) => over[c]));

  const entries: MonthEntry<E>[] = slots.filter(shown).map((s) => ({
    ev: s.ev,
    bar: s.bar,
    placement: s.bar
      ? { gridColumn: `${s.from + 1} / ${s.toExcl + 1}`, gridRow: s.row + 1 }
      : { gridColumn: s.from + 1, gridRow: s.row + 1 },
  }));
  entries.sort((a, b) => a.ev.start - b.ev.start);

  // Every hidden entry counts in each column it covers: a bar hidden for one column's sake leaves its other columns a
  // free last row, which takes the count there.
  const more: MoreEntry[] = [];
  days.forEach((day, ci) => {
    const count = slots.filter((s) => !shown(s) && s.from <= ci && ci < s.toExcl).length;
    if (count > 0) {
      more.push({ day, count, placement: { gridColumn: ci + 1, gridRow: rows } });
    }
  });
  return { entries, more };
}

/**
 * The rows a week of the month has room for: the height of its overlay below the day number, in rows of entries and
 * their gaps. Null where nothing is laid out (as in a test).
 */
export function rowsThatFit(overlay: HTMLElement): number | null {
  const height = overlay.clientHeight;
  if (height <= 0) {
    return null;
  }
  const style = getComputedStyle(overlay);
  const row = parseFloat(style.gridAutoRows);
  const gap = parseFloat(style.rowGap) || 0;
  const head = parseFloat(style.paddingBlockStart) || 0;
  if (!(row > 0)) {
    return null;
  }
  return Math.floor((height - head + gap) / (row + gap));
}
