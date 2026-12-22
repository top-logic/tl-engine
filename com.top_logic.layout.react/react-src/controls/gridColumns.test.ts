import { describe, expect, it } from 'vitest';
import { responsiveColumns } from './gridColumns';

const GAP = 'var(--tl-space-md)';

describe('responsiveColumns', () => {
  it('places as many columns as fit without an upper bound', () => {
    expect(responsiveColumns('auto-fit', '16rem', null, GAP))
      .toBe('repeat(auto-fit, minmax(min(16rem, 100%), 1fr))');
  });

  it('raises the column minimum to the share of one of the greatest number of columns', () => {
    expect(responsiveColumns('auto-fit', '16rem', 3, GAP)).toBe(
      'repeat(auto-fit, minmax(max(min(16rem, 100%), calc((100% - 2 * var(--tl-space-md)) / 3)), 1fr))');
  });

  it('keeps the columns without item on demand', () => {
    expect(responsiveColumns('auto-fill', '64rem', 1, GAP)).toBe(
      'repeat(auto-fill, minmax(max(min(64rem, 100%), calc((100% - 0 * var(--tl-space-md)) / 1)), 1fr))');
  });
});
