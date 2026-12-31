import dayjs from 'dayjs';
import type { Dayjs } from 'dayjs';
import utc from 'dayjs/plugin/utc';
import { AdapterDayjs } from '@mui/x-date-pickers/AdapterDayjs';
import { wallClock } from 'tl-react-bridge';
import type { UtcOffsetJson } from 'tl-react-bridge';

dayjs.extend(utc);

/** The type declarations of the plugin leave out the form with a locale, which it accepts like dayjs itself. */
const parseUtc = dayjs.utc as unknown as typeof dayjs;

/** The time zone of the pickers: a dayjs value holds what a clock on the wall shows, counted as if it showed UTC. */
export const WALL_TIMEZONE = 'UTC';

/** The dayjs value of an ISO form without a zone. The time zone of the browser plays no part: every time exists. */
export function wallDate(iso: string): Dayjs {
  return dayjs.utc(iso);
}

/**
 * The date adapter of a picker that takes for now what a clock shows in the time zone of the given offsets (see
 * wallClock): it marks this day as today, and an empty field starts from this day and time.
 */
export function wallClockAdapter(offsets: readonly UtcOffsetJson[]): typeof AdapterDayjs {
  return class extends AdapterDayjs {
    constructor(options?: ConstructorParameters<typeof AdapterDayjs>[0]) {
      super(options);
      const create = this.date;
      this.date = (value => value === undefined
        ? dayjs.utc(wallClock(offsets, Date.now())).locale(this.getCurrentLocaleCode())
        : create(value, WALL_TIMEZONE)) as typeof create;
      this.parse = (text, format) => text === '' ? null : parseUtc(text, format, this.locale, true);
    }
  };
}
