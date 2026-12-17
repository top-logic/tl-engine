import { describe, expect, it } from 'vitest';
import { layoutWeek, rowsThatFit } from './monthLayout';
import type { WeekEvent } from './monthLayout';

// The week of Monday, 7 December 2026, in local time.
const DAYS = Array.from({ length: 7 }, (_, i) => new Date(2026, 11, 7 + i).getTime());

interface E extends WeekEvent {
  id: string;
}

/** An event of whole days, from the given day of December to the day before the given end day. */
function days(id: string, from: number, toExcl: number): E {
  return { id, start: new Date(2026, 11, from).getTime(), end: new Date(2026, 11, toExcl).getTime(), allDay: true };
}

/** A timed event of half an hour on the given day of December. */
function at(id: string, day: number, hour: number): E {
  const start = new Date(2026, 11, day, hour).getTime();
  return { id, start, end: start + 1800000, allDay: false };
}

function placed(result: ReturnType<typeof layoutWeek<E>>) {
  return Object.fromEntries(result.entries.map(e => [e.ev.id, [e.placement.gridRow, e.placement.gridColumn]]));
}

function more(result: ReturnType<typeof layoutWeek<E>>) {
  return result.more.map(m => [new Date(m.day).getDate(), m.count, m.placement.gridRow]);
}

describe('layoutWeek', () => {
  it('puts bars that do not overlap into the same row', () => {
    const result = layoutWeek(DAYS, [days('a', 7, 9), days('b', 9, 11), days('c', 8, 10)], 10);
    expect(placed(result)).toEqual({ a: [1, '1 / 3'], b: [1, '3 / 5'], c: [2, '2 / 4'] });
    expect(result.more).toEqual([]);
  });

  it('puts a chip into the topmost row its day leaves free, not below all bars of the week', () => {
    const result = layoutWeek(DAYS, [days('a', 7, 8), days('b', 7, 8), at('t', 10, 9)], 10);
    expect(placed(result).t).toEqual([1, 4]);
    expect(placed(result).a).toEqual([1, '1 / 2']);
    expect(placed(result).b).toEqual([2, '1 / 2']);
  });

  it('shows a fourth bar where there is room and counts it where there is not', () => {
    const four = [days('a', 7, 8), days('b', 7, 8), days('c', 7, 8), days('d', 7, 8)];
    expect(Object.keys(placed(layoutWeek(DAYS, four, 10)))).toEqual(['a', 'b', 'c', 'd']);

    const tight = layoutWeek(DAYS, four, 2);
    expect(Object.keys(placed(tight))).toEqual(['a']);
    expect(more(tight)).toEqual([[7, 3, 2]]);
  });

  it('keeps the entries that do not fit out of the list and counts them in the last row', () => {
    const five = [9, 10, 11, 12, 13].map(hour => at('t' + hour, 9, hour));
    const result = layoutWeek(DAYS, five, 3);
    expect(placed(result)).toEqual({ t9: [1, 3], t10: [2, 3] });
    expect(result.entries).toHaveLength(2);
    expect(more(result)).toEqual([[9, 3, 3]]);
  });

  it('shows all entries of a day when they fit exactly', () => {
    const three = [9, 10, 11].map(hour => at('t' + hour, 9, hour));
    const result = layoutWeek(DAYS, three, 3);
    expect(result.entries).toHaveLength(3);
    expect(result.more).toEqual([]);
  });

  it('counts a bar hidden for one crowded day in every day it covers', () => {
    // a and b come from the week before and fill rows 1 and 2 of the 7th; x lies in row 3 over the 7th and 8th; the
    // 7th has a chip below.
    const events = [days('a', 6, 8), days('b', 6, 8), days('x', 7, 9), at('t', 7, 9)];
    const result = layoutWeek(DAYS, events, 3);
    expect(Object.keys(placed(result)).sort()).toEqual(['a', 'b']);
    expect(more(result)).toEqual([[7, 2, 3], [8, 1, 3]]);
  });

  it('puts a chip into a row its day leaves free above a bar of the day', () => {
    // a comes from the week before and takes row 1 of the 7th; b takes row 2 of the 7th and 8th; row 1 of the 8th is free.
    const result = layoutWeek(DAYS, [days('a', 6, 8), days('b', 7, 9), at('t', 8, 9)], 10);
    expect(placed(result)).toEqual({ a: [1, '1 / 2'], b: [2, '1 / 3'], t: [1, 2] });
  });

  it('gives an all-day event of no length on the first day of the week its day', () => {
    const empty: E = { id: 'z', start: DAYS[0], end: DAYS[0], allDay: true };
    expect(placed(layoutWeek(DAYS, [empty], 10))).toEqual({ z: [1, '1 / 2'] });
  });

  it('gives an all-day event of no length its day', () => {
    const empty: E = { id: 'z', start: new Date(2026, 11, 8).getTime(), end: new Date(2026, 11, 8).getTime(), allDay: true };
    const result = layoutWeek(DAYS, [days('a', 7, 10), empty], 10);
    expect(placed(result)).toEqual({ a: [1, '1 / 4'], z: [2, '2 / 3'] });
  });

  it('clips a bar to the week and leaves events of other weeks out', () => {
    const result = layoutWeek(DAYS, [days('long', 1, 21), days('before', 1, 7), at('next', 14, 9)], 10);
    expect(placed(result)).toEqual({ long: [1, '1 / 8'] });
  });

  it('places a timed event of a day or more as a bar from its start day', () => {
    const trip: E = {
      id: 'trip', start: new Date(2026, 11, 8, 14).getTime(), end: new Date(2026, 11, 10, 10).getTime(), allDay: false,
    };
    expect(placed(layoutWeek(DAYS, [trip], 10))).toEqual({ trip: [1, '2 / 5'] });
  });

  it('uses at least one row', () => {
    const result = layoutWeek(DAYS, [at('a', 7, 9), at('b', 7, 10)], 0);
    expect(result.entries).toEqual([]);
    expect(more(result)).toEqual([[7, 2, 1]]);
  });
});

describe('rowsThatFit', () => {
  function overlay(height: number, rows = '20px', gap = '4px', head = '24px'): HTMLElement {
    const el = document.createElement('div');
    Object.defineProperty(el, 'clientHeight', { value: height });
    el.style.gridAutoRows = rows;
    el.style.rowGap = gap;
    el.style.paddingBlockStart = head;
    document.body.appendChild(el);
    return el;
  }

  it('counts the rows and gaps below the day number', () => {
    // 116 - 24 = 92: four rows of 20 with three gaps of 4 take 92.
    expect(rowsThatFit(overlay(116))).toBe(4);
    expect(rowsThatFit(overlay(115))).toBe(3);
    expect(rowsThatFit(overlay(66))).toBe(1);
  });

  it('measures nothing without layout', () => {
    expect(rowsThatFit(overlay(0))).toBeNull();
    expect(rowsThatFit(overlay(100, 'auto'))).toBeNull();
  });
});
