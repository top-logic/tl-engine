import { describe, expect, it } from 'vitest';
import { wallClock } from './wall-clock';

const HOUR = 3600000;

const MARCH = Date.UTC(2026, 2, 29, 1);

const OCTOBER = Date.UTC(2026, 9, 25, 1);

/** Berlin with its changes of 2026. */
const BERLIN = [{ offset: HOUR }, { offset: 2 * HOUR, from: MARCH }, { offset: HOUR, from: OCTOBER }];

const read = (instant: number) => new Date(wallClock(BERLIN, instant)).toISOString();

describe('wallClock', () => {
  it('applies the offset of the point in time, before and after each change', () => {
    expect(read(MARCH - 1)).toBe('2026-03-29T01:59:59.999Z');
    expect(read(MARCH)).toBe('2026-03-29T03:00:00.000Z');
    expect(read(OCTOBER - 1)).toBe('2026-10-25T02:59:59.999Z');
    expect(read(OCTOBER)).toBe('2026-10-25T02:00:00.000Z');
  });

  it('shows UTC without offsets', () => {
    expect(wallClock([], MARCH)).toBe(MARCH);
  });
});
