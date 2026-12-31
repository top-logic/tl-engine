import type { UtcOffsetJson } from '../state/control-state';

/**
 * What a clock on the wall shows at the given point in time, in the time zone of the given offsets (see
 * UtcOffsets.java): in milliseconds, counted as if the clock showed UTC. So it is read with the UTC getters of a
 * `Date` and written with `timeZone: 'UTC'`. The time zone of the browser plays no part.
 *
 * @param offsets
 *        The offsets of the time zone as the server sends them, sorted by the point in time from which on they apply.
 */
export function wallClock(offsets: readonly UtcOffsetJson[], instant: number): number {
  let offset = 0;
  for (const entry of offsets) {
    if (entry.from === undefined || entry.from <= instant) {
      offset = entry.offset;
    }
  }
  return instant + offset;
}
