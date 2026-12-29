/**
 * Days on the local calendar of the browser, each given by a time in milliseconds, with their names
 * in a given language.
 */

/** The start of the day of the given time. */
export function startOfDay(ms: number): number {
  const d = new Date(ms);
  d.setHours(0, 0, 0, 0);
  return d.getTime();
}

/** The time of day of the given time, the given number of days later. */
export function addDays(ms: number, n: number): number {
  const d = new Date(ms);
  d.setDate(d.getDate() + n);
  return d.getTime();
}

/** The first day of the month the given number of months after the month of the given time. */
export function startOfMonth(ms: number, offset = 0): number {
  const d = new Date(ms);
  d.setHours(0, 0, 0, 0);
  d.setMonth(d.getMonth() + offset, 1);
  return d.getTime();
}

/**
 * The day the given number of months after the given one, the last of its month where that month is
 * shorter.
 */
export function addMonths(day: number, offset: number): number {
  const first = startOfMonth(day, offset);
  const last = addDays(startOfMonth(first, 1), -1);
  return Math.min(addDays(first, new Date(day).getDate() - 1), last);
}

/** Whether both times are on the same day. */
export function isSameDay(a: number, b: number): boolean {
  return startOfDay(a) === startOfDay(b);
}

/** Whether both times are in the same month of the same year. */
export function isSameMonth(a: number, b: number): boolean {
  return startOfMonth(a) === startOfMonth(b);
}

/** The given time, written in the given language. */
export function fmt(locale: string, options: Intl.DateTimeFormatOptions, ms: number): string {
  return new Intl.DateTimeFormat(locale, options).format(new Date(ms));
}

/** The full date of a day, the name of the button standing for it. */
export function fullDate(locale: string, day: number): string {
  return fmt(locale, { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' }, day);
}
