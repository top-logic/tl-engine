/**
 * Times as a clock on the wall shows them, without a time zone. The server names a day (`2026-12-24`) or a time
 * (`2026-12-24T14:30:00`) in the time zone of the account of the user, and the client only counts with it.
 *
 * Such a time is held in milliseconds, counted as if the clock showed UTC. The time zone of the browser plays no part:
 * every day has 24 hours, and no hour is skipped or exists twice. What a time stands for that does not exist or exists
 * twice in the time zone of the account, the server decides.
 */
import * as browserDays from './days';
import { readIso, writeDay as writeBrowserDay } from './isoPointInTime';

export const MS_DAY = 86400000;

const DAY_FORM = 'yyyy-MM-dd';

const TIME_FORM = 'yyyy-MM-ddTHH:mm:ss';

/** The time the given ISO form of a day or of a time without a zone denotes; a day by its start. */
export function readWall(text: string): number {
  return Date.parse(text.length > DAY_FORM.length ? text + 'Z' : text);
}

/** The ISO form of the day of the given time. */
export function writeWallDay(ms: number): string {
  return new Date(ms).toISOString().slice(0, DAY_FORM.length);
}

/** The ISO form of the given time. */
export function writeWallTime(ms: number): string {
  return new Date(ms).toISOString().slice(0, TIME_FORM.length);
}

/** The start of the day of the given time. */
export function startOfDay(ms: number): number {
  return Math.floor(ms / MS_DAY) * MS_DAY;
}

/** The time of day of the given time, the given number of days later. */
export function addDays(ms: number, n: number): number {
  return ms + n * MS_DAY;
}

/** Whether both times are on the same day. */
export function isSameDay(a: number, b: number): boolean {
  return startOfDay(a) === startOfDay(b);
}

/** The day of the week, from 0 (Sunday) to 6 (Saturday). */
export function weekdayOf(ms: number): number {
  return new Date(ms).getUTCDay();
}

/** The number of the day in its month. */
export function dayOfMonth(ms: number): number {
  return new Date(ms).getUTCDate();
}

/** The month in its year, from 0 (January). */
export function monthOf(ms: number): number {
  return new Date(ms).getUTCMonth();
}

export function yearOf(ms: number): number {
  return new Date(ms).getUTCFullYear();
}

/** The first day of the given month (from 0) of the year of the given time. */
export function monthOfYear(ms: number, month: number): number {
  const d = new Date(startOfDay(ms));
  d.setUTCMonth(month, 1);
  return d.getTime();
}

/** The given time, written in the given language. */
export function fmt(locale: string, options: Intl.DateTimeFormatOptions, ms: number): string {
  return browserDays.fmt(locale, { ...options, timeZone: 'UTC' }, ms);
}

/** The full date of a day, the name of the button standing for it. */
export function fullDate(locale: string, day: number): string {
  return browserDays.fullDate(locale, toBrowserDay(day));
}

/** The start of the same date on the calendar of the browser, as the parts showing days expect it. */
export function toBrowserDay(ms: number): number {
  return readIso('date', writeWallDay(ms))!.day!;
}

/** The day of the date the given time has on the calendar of the browser. */
export function fromBrowserDay(ms: number): number {
  return readWall(writeBrowserDay(ms));
}

/** The offset of a time zone from UTC in milliseconds, from the given point in time on; the first one has none. */
export interface UtcOffset {
  offset: number;
  from?: number;
}

/** What a clock on the wall shows at the given point in time, in the time zone of the given offsets. */
export function wallClock(offsets: readonly UtcOffset[], instant: number): number {
  let offset = 0;
  for (const entry of offsets) {
    if (entry.from === undefined || entry.from <= instant) {
      offset = entry.offset;
    }
  }
  return instant + offset;
}
