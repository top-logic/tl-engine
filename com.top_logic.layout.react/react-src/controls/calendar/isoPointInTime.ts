/**
 * The ISO form a field for a date, a time of day or both exchanges with the server, read into and
 * written from what the popover of the field shows: a day and a time of day.
 */
import type { DatePickerStateJson, TimeOfDay } from 'tl-react-bridge';
import { startOfDay } from './days';

/** The part of a point in time a field edits. */
export type PointInTimeKind = NonNullable<DatePickerStateJson['inputType']>;

/** What a field edits, taken apart. A part the field does not edit, or that is not known, is `null`. */
export interface PointInTime {
  /** The start of the day on the local calendar of the browser. */
  day: number | null;

  time: TimeOfDay | null;
}

const DAY_FORM = /^(\d{4,})-(\d\d)-(\d\d)$/;

const TIME_FORM = /^(\d\d):(\d\d)(?::(\d\d))?$/;

/** The letter between the day and the time of day. */
const TIME_SEPARATOR = 'T';

/** Whether a field of the given kind edits a day. */
export function hasDay(kind: PointInTimeKind): boolean {
  return kind !== 'time';
}

/** Whether a field of the given kind edits a time of day. */
export function hasTime(kind: PointInTimeKind): boolean {
  return kind !== 'date';
}

function readDay(text: string): number | null {
  const match = DAY_FORM.exec(text);
  if (match === null) {
    return null;
  }
  const [year, month, dayOfMonth] = match.slice(1).map(Number);
  const day = new Date(2000, 0, 1);
  // Not the constructor: it takes a year below 100 for one of the 20th century.
  day.setFullYear(year, month - 1, dayOfMonth);
  const exists = day.getMonth() === month - 1 && day.getDate() === dayOfMonth;
  return exists ? startOfDay(day.getTime()) : null;
}

function readTime(text: string): TimeOfDay | null {
  const match = TIME_FORM.exec(text);
  if (match === null) {
    return null;
  }
  const [hours, minutes, seconds] = [match[1], match[2], match[3] ?? '0'].map(Number);
  return hours < 24 && minutes < 60 && seconds < 60 ? { hours, minutes, seconds } : null;
}

/**
 * The point in time the given text denotes in the ISO form of the given kind, `null` for a text in
 * any other form.
 */
export function readIso(kind: PointInTimeKind, text: string): PointInTime | null {
  const [first, second, ...rest] = text.split(TIME_SEPARATOR);
  if (rest.length > 0 || (second !== undefined) !== (kind === 'datetime-local')) {
    return null;
  }
  const day = hasDay(kind) ? readDay(first) : null;
  const time = hasTime(kind) ? readTime(second ?? first) : null;
  return (hasDay(kind) && day === null) || (hasTime(kind) && time === null) ? null : { day, time };
}

const digits = (number: number, count = 2) => String(number).padStart(count, '0');

/** The ISO form of the given day. */
export function writeDay(ms: number): string {
  const day = new Date(ms);
  return `${digits(day.getFullYear(), 4)}-${digits(day.getMonth() + 1)}-${digits(day.getDate())}`;
}

/** The ISO form of the given time of day, with its seconds only where asked for. */
export function writeTime(time: TimeOfDay, seconds: boolean): string {
  return `${digits(time.hours)}:${digits(time.minutes)}` + (seconds ? `:${digits(time.seconds)}` : '');
}

/** The ISO form of the given day with the given time of day. */
export function writeDayTime(day: number, time: TimeOfDay, seconds: boolean): string {
  return writeDay(day) + TIME_SEPARATOR + writeTime(time, seconds);
}
