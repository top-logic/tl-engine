import { describe, expect, it } from 'vitest';
import { fixedLayout } from './fixedColumns';

/** Columns of the given widths; a width given as a string is a column pinned to the end. */
function columns(...widths: Array<number | string>) {
  return widths.map(width => typeof width === 'string'
    ? { width: Number(width), pinnedEnd: true }
    : { width });
}

describe('fixedLayout', () => {
  it('keeps every fixed column while they take at most half the width', () => {
    expect(fixedLayout(columns(220, 150, 150, '48', '48'), 1, 40, 1600))
      .toEqual({ frozenCount: 1, releasedPins: 0 });
  });

  it('releases nothing while the width is not known', () => {
    expect(fixedLayout(columns(220, 150, '48', '48', '48'), 1, 40, 0))
      .toEqual({ frozenCount: 1, releasedPins: 0 });
  });

  it('releases the frozen columns first, the last one first', () => {
    // A phone: selection 40, a frozen name of 220 and three commands of 48 cover 404 of 390 pixels.
    expect(fixedLayout(columns(220, 150, 150, '48', '48', '48'), 1, 40, 390))
      .toEqual({ frozenCount: 0, releasedPins: 0 });
    expect(fixedLayout(columns(100, 100, 150, 150), 2, 0, 300))
      .toEqual({ frozenCount: 1, releasedPins: 0 });
  });

  it('releases the pinned columns next, the first one first, but keeps the last one', () => {
    expect(fixedLayout(columns(220, 150, '48', '48', '48'), 1, 40, 200))
      .toEqual({ frozenCount: 0, releasedPins: 2 });
    expect(fixedLayout(columns(220, 150, '48', '48', '48'), 1, 40, 280))
      .toEqual({ frozenCount: 0, releasedPins: 1 });
  });

  it('never counts pinned columns as frozen', () => {
    expect(fixedLayout(columns(100, '48'), 5, 0, 1000))
      .toEqual({ frozenCount: 1, releasedPins: 0 });
  });
});
