import {
  React, useTLState, useTLCommand, useI18N, startPointerDrag, rootClassName, stateAttr, tooltipProps, usePart,
  useStandaloneKeyboardScope, categoryOf, textOn, isInteractiveWithin, isCompositionKey, ICON_PREVIOUS, ICON_NEXT, ICON_ADD, ICON_TIME, ThemeIcon,
  useScrollStrip, useElementHeight, useTokenSwitch,
  keyboardEntryProps,
} from 'tl-react-bridge';
import type { TLCellProps } from 'tl-react-bridge';
import { useEntryKey } from './entryKey';
import { useRevealSelected } from './revealSelected';
import { useRovingFocus } from './useRovingFocus';
import {
  addDays, dayOfMonth, fmt, fromBrowserDay, fullDate, isSameDay, monthOf, monthOfYear, readWall, startOfDay, toBrowserDay,
  wallClock, weekdayOf, writeWallDay, writeWallTime, yearOf,
} from './calendar/wallTime';
import type { UtcOffset } from './calendar/wallTime';
import { layoutWeek, rowsThatFit } from './monthLayout';

const { useState, useRef, useCallback, useMemo, useEffect, useLayoutEffect } = React;

/**
 * Outlook-style calendar view. Renders the {@code events} pushed by the server-side
 * {@code CalendarViewControl} at day / work-week / week / month / year granularity and reports
 * navigation, selection and drag edits back through commands.
 *
 * All days and times are those of the clock in the time zone of the account (calendar/wallTime), whatever the time zone
 * of the browser is: the server sends and receives them in the ISO form without a zone, and tells by the state
 * `utcOffsets` what that clock shows now.
 *
 * Design system: `tl-calendar` (calendar.contract.md). The toolbar is a `tl-toolbar` with the view
 * choice as a `tl-segmented` radio group. The events of a grid - the row of whole days, the time
 * grid, the month - are one list box with one tab stop (useRovingFocus, in the time grid linear):
 * the arrows move through them in the order of time, Enter or Space selects one. An event is drawn
 * in its category (`data-tl-role="category-N"`, categoryOf), in the brand without one, or in the
 * color the server sends with the text readable on it (textOn). The days are buttons named by their
 * full date; today is `aria-current="date"`, every other state of a day a word of `data-tl-state`.
 * The days of the month and of a month of the year (part `MonthGrid`) are one tab stop each, the
 * arrows move from day to day and from week to week, in a month of the year Home and End to the first
 * and last day of the week. In the month the events lie in a layer of their own over the days, so that
 * the list box holds nothing but events.
 * Moving and resizing events is done with the pointer; a new event is also opened by the "+" after the view choice
 * (one hour, today at the next full hour). The time grid opens, changes view and answers "Today" by rolling to now.
 */

const I18N_KEYS = {
  'js.calendar.toolbar': 'Calendar',
  'js.calendar.view': 'View',
  'js.calendar.events': 'Events',
  'js.calendar.today': 'Today',
  'js.calendar.previous': 'Previous',
  'js.calendar.next': 'Next',
  'js.calendar.day': 'Day',
  'js.calendar.workWeek': 'Work week',
  'js.calendar.week': 'Week',
  'js.calendar.month': 'Month',
  'js.calendar.year': 'Year',
  'js.calendar.allDay': 'All day',
  'js.calendar.more': 'more',
  'js.calendar.newEvent': 'New event',
  'js.calendar.newEventTitle': 'Event title',
};

type Granularity = 'DAY' | 'WORK_WEEK' | 'WEEK' | 'MONTH' | 'YEAR';

interface Ev {
  id: string;
  start: number;
  end: number;
  allDay: boolean;
  title: string;
  tooltip?: string;
  category?: string | null;
  color?: string | null;
  movable: boolean;
  resizable: boolean;
  selected: boolean;
  /** Whether the event cannot be selected. */
  locked: boolean;
}

/** The state word of an event that cannot be selected. */
const STATE_LOCKED = 'locked';

/** The state word of a locked event the user can still drag. */
const STATE_MOVABLE = 'movable';

const HOUR_HEIGHT = 44;

/** An event of the time grid narrower than this share of the grid is narrow: its title keeps one line. */
const NARROW_SHARE = 20;

/** Selects the selected events within the scrolled part of the time grid. */
const SELECTED_EVENT = '[role="option"][aria-selected="true"]';

const SNAP_MIN = 15;
const MS_MIN = 60000;
const MS_HOUR = 3600000;

/** How often the current time is read anew. */
const TICK_MS = 60000;

// --- time helpers ---------------------------------------------------------

function minutesOfDay(ms: number): number {
  return (ms - startOfDay(ms)) / MS_MIN;
}

/**
 * The start of the event the "+" opens on the given day: the next full hour where the day is today,
 * else the start of the working day. At 23:00 at the latest, so that the hour ends on the same day.
 */
function newEventStart(day: number, now: number, dayStartHour: number): number {
  const hour = isSameDay(day, now) ? Math.floor(minutesOfDay(now) / 60) + 1 : dayStartHour;
  return day + Math.min(hour, 23) * MS_HOUR;
}

function snap(min: number): number {
  return Math.round(min / SNAP_MIN) * SNAP_MIN;
}

function clamp(v: number, lo: number, hi: number): number {
  return Math.max(lo, Math.min(hi, v));
}

function parseEvents(raw: unknown): Ev[] {
  if (!Array.isArray(raw)) {
    return [];
  }
  return (raw as Record<string, unknown>[]).map((e) => ({
    id: e.id as string,
    start: readWall(e.start as string),
    end: readWall(e.end as string),
    allDay: e.allDay === true,
    title: (e.title as string) ?? '',
    tooltip: e.tooltip as string | undefined,
    category: e.category as string | null | undefined,
    color: e.color as string | null | undefined,
    movable: e.movable === true,
    resizable: e.resizable === true,
    selected: e.selected === true,
    locked: e.locked === true,
  }));
}

// --- paint of an event ---------------------------------------------------

/**
 * How an event is drawn: in its category role, in the brand without one (the block's own rule), or
 * in the color the server sends, with the text readable on it.
 */
interface Paint {
  /** The `data-tl-role` of the event: its category; absent for the brand and for a server color. */
  role?: string;

  /** The color the server sends; absent where none is sent or no readable text exists on it. */
  color?: string;

  /** The text role readable on {@link color} (textOn). */
  text?: string;
}

/**
 * The paint of the given event. A server color stands only where a readable text on it is known;
 * otherwise the event falls back to its category, without one to the brand.
 */
function paintOf(ev: Ev, readable: (color: string) => string | null): Paint {
  if (ev.color) {
    const text = readable(ev.color);
    if (text !== null) {
      return { color: ev.color, text };
    }
  }
  return ev.category ? { role: 'category-' + categoryOf(ev.category) } : {};
}

/** The attributes of a filled event in the given paint; the server color stands inline as data. */
function filledProps(paint: Paint, placement?: React.CSSProperties) {
  return {
    'data-tl-role': paint.role,
    style: paint.color ? { ...placement, background: paint.color, color: paint.text } : placement,
  };
}

/** The attributes of the dot of a chip in the given paint: the surface alone, without text. */
function dotProps(paint: Paint) {
  return {
    'data-tl-role': paint.role,
    style: paint.color ? { background: paint.color } : undefined,
  };
}

// --- shared render context ---------------------------------------------

interface Ctx {
  locale: string;
  firstDayOfWeek: number;
  nonWorkingDays: number[];
  dayStartHour: number;
  dayEndHour: number;
  editable: boolean;
  /** The current time, renewed every minute. */
  now: number;
  /** Reads the current time. */
  clock: () => number;
  events: Ev[];
  send: (command: string, args?: Record<string, unknown>) => void;
  /**
   * Gives an event a new time and reports it to the server (`moveEvent`, or `resizeEvent` where
   * only the end changes). The event shows the new time at once and keeps it until the events of
   * the server arrive; a command the server does not carry out puts it back.
   */
  place: (id: string, start: number, end: number) => void;
  i18n: Record<string, string>;
  paint: (ev: Ev) => Paint;
}

function timeRange(locale: string, ev: Ev): string {
  const opts: Intl.DateTimeFormatOptions = { hour: 'numeric', minute: '2-digit' };
  return fmt(locale, opts, ev.start) + '–' + fmt(locale, opts, ev.end);
}

/** The name of an event in its list: its time and title, for a whole-day event its title and "all day". */
function eventName(ctx: Ctx, ev: Ev): string {
  return ev.allDay
    ? ev.title + ', ' + ctx.i18n['js.calendar.allDay']
    : timeRange(ctx.locale, ev) + ', ' + ev.title;
}

/**
 * The state words of an event that cannot be selected: `locked`, and `movable` where the user may still
 * drag it - its pointer then says that it is dragged, not that it is selected.
 */
function lockedState(ctx: Ctx, ev: Ev): (string | false)[] {
  return [ev.locked && STATE_LOCKED, ev.locked && ctx.editable && ev.movable && STATE_MOVABLE];
}

/**
 * The attributes and handlers making an event an option of its list box: a click, Enter or Space
 * selects it, unless it is locked.
 */
function optionProps(ctx: Ctx, ev: Ev, tabIndex: number) {
  const select = () => {
    if (!ev.locked) {
      ctx.send('selectEvent', { eventId: ev.id });
    }
  };
  return {
    role: 'option',
    'aria-selected': ev.locked ? undefined : ev.selected,
    'aria-label': eventName(ctx, ev),
    tabIndex,
    ...tooltipProps(ev.tooltip),
    onClick: select,
    onKeyDown: (e: React.KeyboardEvent) => {
      if (e.target === e.currentTarget && (e.key === 'Enter' || e.key === ' ')) {
        e.preventDefault();
        select();
      }
    },
  };
}

// --- Toolbar ------------------------------------------------------------

const GRANULARITIES: { key: Granularity; label: keyof typeof I18N_KEYS }[] = [
  { key: 'DAY', label: 'js.calendar.day' },
  { key: 'WORK_WEEK', label: 'js.calendar.workWeek' },
  { key: 'WEEK', label: 'js.calendar.week' },
  { key: 'MONTH', label: 'js.calendar.month' },
  { key: 'YEAR', label: 'js.calendar.year' },
];

/** The chosen segment of the view choice. */
function chosenSegment(bar: HTMLElement): Element | null {
  return bar.querySelector('[aria-checked="true"]');
}

/**
 * The choice of the view: a radio group of segments. Exactly the chosen segment is in the tab
 * order; the arrows choose the next or previous view, as in every radio group (TLSegmentedChoice).
 * Where the bar scrolls (touch-only devices, choice.css), it keeps the chosen and the focused
 * segment in view, as TLSegmentedChoice does.
 */
const ViewChoice: React.FC<{
  granularity: Granularity;
  i18n: Record<string, string>;
  send: Ctx['send'];
}> = ({ granularity, i18n, send }) => {
  const segmentRefs = useRef<(HTMLButtonElement | null)[]>([]);
  const chosen = GRANULARITIES.findIndex((g) => g.key === granularity);
  const strip = useScrollStrip({ revealKey: chosen, target: chosenSegment, wheel: false });

  const onKeyDown = (e: React.KeyboardEvent) => {
    let step = 0;
    if (e.key === 'ArrowRight' || e.key === 'ArrowDown') {
      step = 1;
    } else if (e.key === 'ArrowLeft' || e.key === 'ArrowUp') {
      step = -1;
    } else {
      return;
    }
    e.preventDefault();
    e.stopPropagation();
    // From the focused segment: a second press goes on from the first, before the server answered it.
    const focused = segmentRefs.current.indexOf(e.target as HTMLButtonElement);
    const from = focused >= 0 ? focused : chosen;
    const next = (from + step + GRANULARITIES.length) % GRANULARITIES.length;
    // Without scrolling: the bar reveals the focused segment by itself, a focus scrolling into view
    // would scroll every ancestor as well.
    segmentRefs.current[next]?.focus({ preventScroll: true });
    send('switchGranularity', { granularity: GRANULARITIES[next].key });
  };

  return (
    <div
      ref={strip.listRef}
      className="tl-segmented"
      role="radiogroup"
      aria-label={i18n['js.calendar.view']}
      onKeyDown={onKeyDown}
      onFocus={(e) => strip.reveal(e.target, true)}
    >
      {GRANULARITIES.map((g, index) => (
        <button
          key={g.key}
          ref={(element) => {
            segmentRefs.current[index] = element;
          }}
          type="button"
          role="radio"
          aria-checked={index === chosen}
          tabIndex={index === (chosen < 0 ? 0 : chosen) ? 0 : -1}
          className="tl-segmented__segment tl-type-label"
          onClick={() => send('switchGranularity', { granularity: g.key })}
        >
          <span className="tl-segmented__label">{i18n[g.label]}</span>
        </button>
      ))}
    </div>
  );
};

const Toolbar: React.FC<{
  title: string;
  granularity: Granularity;
  i18n: Record<string, string>;
  editable: boolean;
  send: Ctx['send'];
  onToday: () => void;
  onNew: () => void;
}> = ({ title, granularity, i18n, editable, send, onToday, onNew }) => {
  const Button = usePart('Button');
  return (
    <div className="tl-toolbar tl-calendar__toolbar" role="toolbar" aria-label={i18n['js.calendar.toolbar']}>
      <div className="tl-toolbar__group">
        <Button
          label={i18n['js.calendar.today']}
          display="label-only"
          appearance="ghost"
          onClick={() => {
            send('navigate', { direction: 'TODAY' });
            onToday();
          }}
        />
        <Button
          label={i18n['js.calendar.previous']}
          image={ICON_PREVIOUS}
          display="icon-only"
          appearance="ghost"
          onClick={() => send('navigate', { direction: 'PREV' })}
        />
        <Button
          label={i18n['js.calendar.next']}
          image={ICON_NEXT}
          display="icon-only"
          appearance="ghost"
          onClick={() => send('navigate', { direction: 'NEXT' })}
        />
      </div>
      <div className="tl-calendar__title tl-type-heading-sm">{title}</div>
      <div className="tl-calendar__actions">
        <ViewChoice granularity={granularity} i18n={i18n} send={send} />
        {editable && (
          <div className="tl-toolbar__group">
            <Button
              label={i18n['js.calendar.newEvent']}
              image={ICON_ADD}
              display="icon-only"
              appearance="ghost"
              onClick={onNew}
            />
          </div>
        )}
      </div>
    </div>
  );
};

// --- Time grid (day / work week / week) --------------------------------

interface Placed {
  ev: Ev;
  topMin: number;
  botMin: number;
  col: number;
  cols: number;
}

/** Column layout for overlapping timed events within a single day. */
function layoutDay(events: Ev[]): Placed[] {
  const sorted = [...events].sort((a, b) => a.start - b.start || b.end - a.end);
  const placed: Placed[] = [];
  let cluster: Placed[] = [];
  let clusterEnd = -1;

  const flush = () => {
    const cols = cluster.reduce((m, p) => Math.max(m, p.col + 1), 0);
    for (const p of cluster) {
      p.cols = cols;
    }
    placed.push(...cluster);
    cluster = [];
    clusterEnd = -1;
  };

  for (const ev of sorted) {
    if (cluster.length > 0 && ev.start >= clusterEnd) {
      flush();
    }
    const used = new Set(cluster.filter((p) => p.ev.end > ev.start).map((p) => p.col));
    let col = 0;
    while (used.has(col)) {
      col++;
    }
    cluster.push({
      ev,
      topMin: minutesOfDay(ev.start),
      botMin: minutesOfDay(ev.start) + Math.max(15, (ev.end - ev.start) / MS_MIN),
      col,
      cols: 1,
    });
    clusterEnd = Math.max(clusterEnd, ev.end);
  }
  if (cluster.length > 0) {
    flush();
  }
  return placed;
}

/** The positions of the items of the given groups in one sequence: the position of each group's first item. */
function offsetsOf(groups: readonly unknown[][]): number[] {
  const offsets: number[] = [];
  let next = 0;
  for (const group of groups) {
    offsets.push(next);
    next += group.length;
  }
  return offsets;
}

/** Selects the events of the time grid, evaluated on its list box. */
const TIMED_OPTIONS = ':scope > .tl-calendar__column > [role="option"]';

/** Selects the events of the row of whole days, evaluated on its list box. */
const ALL_DAY_OPTIONS = ':scope > [role="option"]';

/** Selects the events of the month, evaluated on its list box. */
const MONTH_OPTIONS = ':scope > .tl-calendar__overlay > [role="option"]';

/** Selects the day numbers of the month, evaluated on its days. */
const MONTH_DAYS = ':scope > .tl-calendar__day > .tl-calendar__day-number';

/** What the lines of an event title depend on, in px: the padding of the event, the line of its time below the title, the line of its title. */
interface ClampMeasures {
  padding: number;
  time: number;
  line: number;
}

/**
 * The measures of the title clamp, read from the first event the time grid shows (the same rules style them all); null
 * where there is none or a measure is not a length (jsdom, no design system).
 */
function readClampMeasures(root: HTMLElement | null): ClampMeasures | null {
  const event = root?.querySelector<HTMLElement>('.tl-calendar__column > [role="option"]');
  const time = event?.querySelector<HTMLElement>('.tl-calendar__event-time');
  const title = event?.querySelector<HTMLElement>('.tl-calendar__event-title');
  if (!event || !time || !title) {
    return null;
  }
  const box = getComputedStyle(event);
  const measures = {
    padding: parseFloat(box.paddingTop) + parseFloat(box.paddingBottom),
    time: parseFloat(getComputedStyle(time).lineHeight),
    line: parseFloat(getComputedStyle(title).lineHeight),
  };
  return Number.isFinite(measures.padding) && Number.isFinite(measures.time) && measures.line > 0 ? measures : null;
}

/** The line clamp of a title in an event of the given height; none where no whole line fits or nothing is measured. */
function clampStyle(measures: ClampMeasures | null, height: number, narrow: boolean): React.CSSProperties | undefined {
  if (measures === null || narrow) {
    return undefined;
  }
  const lines = Math.floor((height - measures.padding - measures.time) / measures.line);
  return lines >= 1 ? { WebkitLineClamp: lines } : undefined;
}

const sameMeasures = (a: ClampMeasures | null, b: ClampMeasures | null) =>
  a === b || (a !== null && b !== null && a.padding === b.padding && a.time === b.time && a.line === b.line);

type TimeDrag =
  | { mode: 'move'; id: string; grabMin: number; dur: number; dayStart: number; startMin: number; origStartMs: number }
  | { mode: 'resize'; id: string; dayStart: number; startMin: number; endMin: number; origEndMs: number }
  | { mode: 'create'; dayStart: number; fromMin: number; toMin: number };

/** A slot the user selected but has not confirmed yet. It exists in the browser only. */
type PendingCreate = { start: number; end: number; allDay: boolean };

/**
 * Title input of an event that is not created yet: Enter creates it with the entered title,
 * Escape drops the stub without contacting the server. Leaving the input, e.g. by a press elsewhere,
 * creates the event if a title is entered and drops the stub otherwise. A press on the stub beside
 * the input keeps it: it neither reaches the grid below nor takes the focus from the input.
 *
 * Escape reaches the stub through the keyboard dispatcher: while the stub exists, a scope of its
 * own binds Escape to dropping the stub - and to nothing else, so a window around the calendar
 * stays open.
 */
const CreateStub: React.FC<{
  placeholder: string;
  style?: React.CSSProperties;
  onCommit: (title: string) => void;
  onDiscard: () => void;
  onLeave: () => void;
  onTitle: (title: string) => void;
}> = ({ placeholder, style, onCommit, onDiscard, onLeave, onTitle }) => {
  // Enter both commits and blurs the input: whichever event arrives first decides.
  const settled = useRef(false);
  const settle = (end: () => void) => {
    if (settled.current) {
      return;
    }
    settled.current = true;
    end();
  };
  const inputRef = useRef<HTMLTextAreaElement>(null);
  useStandaloneKeyboardScope(true, {
    ESCAPE: () => {
      settle(onDiscard);
      return true;
    },
  });
  return (
    <div
      className="tl-calendar__event tl-type-label"
      data-tl-state="preview"
      style={style}
      onPointerDown={(e) => {
        e.stopPropagation();
        e.preventDefault();
        inputRef.current?.focus();
      }}
      onMouseDown={(e) => e.preventDefault()}
      onClick={(e) => e.stopPropagation()}
    >
      {/* A text area: a long title wraps in the box of the event instead of scrolling out of it. */}
      <textarea
        ref={inputRef}
        className="tl-field tl-calendar__create tl-type-label"
        rows={1}
        autoFocus
        placeholder={placeholder}
        aria-label={placeholder}
        onPointerDown={(e) => e.stopPropagation()}
        onMouseDown={(e) => e.stopPropagation()}
        onClick={(e) => e.stopPropagation()}
        onChange={(e) => onTitle(e.currentTarget.value)}
        onKeyDown={(e) => {
          if (e.key === 'Escape') {
            // The dispatcher's: the binding of the stub drops it (see above).
            return;
          }
          e.stopPropagation();
          // The Enter that ends a composition is the input method's: the title is not finished yet.
          if (e.key === 'Enter' && !isCompositionKey(e.nativeEvent)) {
            // The title is one line: Enter commits it, it never adds a line break.
            e.preventDefault();
            const title = e.currentTarget.value;
            settle(() => onCommit(title));
          }
        }}
        onBlur={() => settle(onLeave)}
      />
    </div>
  );
};

/**
 * The slot a grid currently offers for creation, and the ways to end that state: committing it with a
 * title, discarding it, or leaving it - which commits it if a title is entered. Each ends the slot
 * once: an end reaching a slot already ended, e.g. the blur of the input removed by it, does nothing.
 */
const usePendingCreate = (send: Ctx['send'], events: Ev[]) => {
  const [pending, setPending] = useState<PendingCreate | null>(null);
  // Counts the slots opened: a field is new for each, so that a second "+" gives an empty field.
  const [serial, setSerial] = useState(0);
  // Read through refs so that ending does not have to be re-created per keystroke.
  const pendingRef = useRef<PendingCreate | null>(null);
  pendingRef.current = pending;
  const titleRef = useRef('');
  const open = useCallback((slot: PendingCreate) => {
    pendingRef.current = slot;
    titleRef.current = '';
    setPending(slot);
    setSerial((n) => n + 1);
  }, []);
  const end = useCallback(
    (title: string | null) => {
      const slot = pendingRef.current;
      pendingRef.current = null;
      titleRef.current = '';
      if (slot && title !== null) {
        send('createSlot', { ...slot, start: writeWallTime(slot.start), end: writeWallTime(slot.end), title });
      }
      setPending(null);
    },
    [send]
  );
  // A title committed with Enter: the new event takes the focus once the server has selected it, so that the keyboard
  // keeps its place where the field goes away. The server sends the new event first and selects it after, so the ids
  // known at the commit tell it from the event still selected; a focus moved elsewhere in the meantime ends the wait.
  const eventsRef = useRef(events);
  eventsRef.current = events;
  const known = useRef<Set<string> | null>(null);
  const commit = useCallback((title: string) => {
    known.current = new Set(eventsRef.current.map((ev) => ev.id));
    end(title);
  }, [end]);
  const takeCreated = useCallback((): Ev | null => {
    const ids = known.current;
    if (!ids) {
      return null;
    }
    if (document.activeElement !== null && document.activeElement !== document.body) {
      known.current = null;
      return null;
    }
    const ev = eventsRef.current.find((e) => e.selected && !ids.has(e.id)) ?? null;
    if (ev) {
      known.current = null;
    }
    return ev;
  }, []);
  const discard = useCallback(() => end(null), [end]);
  const leave = useCallback(() => end(titleRef.current.trim() === '' ? null : titleRef.current), [end]);
  const setTitle = useCallback((title: string) => {
    titleRef.current = title;
  }, []);
  return { pending, serial, open, commit, discard, leave, setTitle, takeCreated };
};

const TimeGrid: React.FC<{
  ctx: Ctx;
  rangeStart: number;
  granularity: Granularity;
  todayTick: number;
  wantNew: boolean;
  onNewDone: () => void;
}> = ({
  ctx,
  rangeStart,
  granularity,
  todayTick,
  wantNew,
  onNewDone,
}) => {
  const { events, locale, nonWorkingDays, dayStartHour, dayEndHour, now, send, editable, i18n } = ctx;

  const days = useMemo(() => {
    const count = granularity === 'DAY' ? 1 : 7;
    const all: number[] = [];
    for (let i = 0; i < count; i++) {
      const d = addDays(rangeStart, i);
      if (granularity === 'WORK_WEEK' && nonWorkingDays.includes(weekdayOf(d))) {
        continue;
      }
      all.push(d);
    }
    return all;
  }, [rangeStart, granularity, nonWorkingDays]);

  const create = usePendingCreate(send, events);

  // The "+": the field for an hour on today if it is shown, else on the first day shown.
  useEffect(() => {
    if (!wantNew) {
      return;
    }
    const clock = ctx.clock();
    const day = days.find((d) => isSameDay(d, clock)) ?? days[0];
    if (day !== undefined) {
      const start = newEventStart(day, clock, dayStartHour);
      create.open({ start, end: start + MS_HOUR, allDay: false });
      const scroll = scrollRef.current;
      const top = (minutesOfDay(start) / 60) * HOUR_HEIGHT;
      // Rolled only where the hour is out of sight.
      if (!scroll || scroll.clientHeight === 0 || top < scroll.scrollTop
        || top + HOUR_HEIGHT > scroll.scrollTop + scroll.clientHeight) {
        scrollToMinute(minutesOfDay(start), 1 / 3);
      }
    }
    onNewDone();
  }, [wantNew]);

  const colsRef = useRef<HTMLDivElement>(null);
  const scrollRef = useRef<HTMLDivElement>(null);
  const gridRef = useRef<HTMLDivElement>(null);
  useLayoutEffect(() => {
    if (create.takeCreated()) {
      gridRef.current?.querySelector<HTMLElement>('[role="option"][aria-selected="true"]')?.focus();
    }
  }, [events]);

  // Where the grid opens may leave the selected event out of view, e.g. when it is built anew at another width.
  const showSelected = useRevealSelected(scrollRef, events, { selected: SELECTED_EVENT });

  // Rolls the grid so that the given minute of the day lies at the given share of its height from the top. Where the
  // grid cannot scroll yet (no height, or its styles not applied on the first load of a page), the wish waits for the
  // next change of its height.
  const height = useElementHeight(scrollRef);
  const wish = useRef<{ min: number; share: number } | null>(null);
  const applyWish = () => {
    const scroll = scrollRef.current;
    if (scroll && wish.current && scroll.clientHeight > 0 && scroll.scrollHeight > scroll.clientHeight) {
      scroll.scrollTop = Math.max(0, (wish.current.min / 60) * HOUR_HEIGHT - wish.current.share * scroll.clientHeight);
      wish.current = null;
      showSelected();
    }
  };
  const scrollToMinute = (min: number, share: number) => {
    wish.current = { min, share };
    applyWish();
  };
  useLayoutEffect(applyWish, [height]);
  const timedListRef = useRef<HTMLDivElement>(null);
  const allDayListRef = useRef<HTMLDivElement>(null);
  const [drag, setDrag] = useState<TimeDrag | null>(null);
  const dragRef = useRef<TimeDrag | null>(null);
  // The event a click of the pointer gesture just selected; its click event, if it reaches the
  // event at all, selects nothing a second time.
  const clickedRef = useRef<string | null>(null);
  dragRef.current = drag;

  const pointerToDayMin = useCallback(
    (clientX: number, clientY: number): { dayIndex: number; min: number } => {
      const el = colsRef.current;
      if (!el) {
        return { dayIndex: 0, min: 0 };
      }
      const rect = el.getBoundingClientRect();
      const colW = rect.width / days.length;
      const dayIndex = clamp(Math.floor((clientX - rect.left) / colW), 0, days.length - 1);
      const y = clientY - rect.top + el.scrollTop;
      const min = clamp((y / HOUR_HEIGHT) * 60, 0, 24 * 60);
      return { dayIndex, min };
    },
    [days.length]
  );

  // The gesture that edits the grid: moving an event, dragging its lower edge, or pulling a new
  // slot open. The handlers are installed once, when the gesture starts, and read the drag from
  // dragRef, which every render keeps current - so they always act on the state the grid shows.
  const beginDrag = (e: React.PointerEvent, initial: TimeDrag, cursor?: string) => {
    e.preventDefault();
    create.leave();
    dragRef.current = initial;
    setDrag(initial);

    startPointerDrag(e, {
      cursor,
      // The gesture is captured to the grid, not to the event bar it started on: an event dragged
      // into another day is rendered in that day's column, and a capture on the bar would end with
      // the bar the drag leaves behind.
      captureOn: colsRef.current,

      onMove: (ev) => {
        const d = dragRef.current;
        if (!d) {
          return;
        }
        const { dayIndex, min } = pointerToDayMin(ev.clientX, ev.clientY);
        if (d.mode === 'move') {
          setDrag({ ...d, dayStart: days[dayIndex], startMin: clamp(snap(min - d.grabMin), 0, 24 * 60 - Math.max(0, d.dur)) });
        } else if (d.mode === 'resize') {
          setDrag({ ...d, endMin: clamp(snap(min), d.startMin + SNAP_MIN, 24 * 60) });
        } else {
          setDrag({ ...d, toMin: clamp(snap(min), 0, 24 * 60) });
        }
      },

      onEnd: (_, dragged) => {
        const d = dragRef.current;
        dragRef.current = null;
        setDrag(null);
        if (!d) {
          return;
        }
        if (!dragged && d.mode !== 'create') {
          // A click on the event: it selects it here, since the capture on the grid aims the
          // browser's click at the grid, not at the event.
          clickedRef.current = d.id;
          setTimeout(() => { clickedRef.current = null; });
          if (!events.find((ev) => ev.id === d.id)?.locked) {
            send('selectEvent', { eventId: d.id });
          }
          return;
        }
        if (d.mode === 'move') {
          const start = d.dayStart + d.startMin * MS_MIN;
          // Only a real move (pointer actually shifted the event) writes back; a plain click falls
          // through to selection without a no-op transaction.
          if (start !== d.origStartMs) {
            ctx.place(d.id, start, start + d.dur * MS_MIN);
          }
        } else if (d.mode === 'resize') {
          const end = d.dayStart + d.endMin * MS_MIN;
          if (end !== d.origEndMs) {
            ctx.place(d.id, events.find((ev) => ev.id === d.id)!.start, end);
          }
        } else {
          const from = Math.min(d.fromMin, d.toMin);
          const to = Math.max(d.fromMin, d.toMin);
          if (to - from >= SNAP_MIN) {
            create.open({ start: d.dayStart + from * MS_MIN, end: d.dayStart + to * MS_MIN, allDay: false });
          }
        }
      },

      onCancel: () => {
        // The pointer went away without a release, e.g. because a native gesture took the pointer
        // over. Nothing is written back and the grid shows the event where it was.
        dragRef.current = null;
        setDrag(null);
      },
    });
  };

  const startMove = (e: React.PointerEvent, ev: Ev, dayStart: number) => {
    if (!editable || !ev.movable) {
      return;
    }
    e.stopPropagation();
    const { min } = pointerToDayMin(e.clientX, e.clientY);
    const dur = (ev.end - ev.start) / MS_MIN;
    beginDrag(e, {
      mode: 'move', id: ev.id, grabMin: min - minutesOfDay(ev.start), dur, dayStart,
      startMin: minutesOfDay(ev.start), origStartMs: ev.start,
    }, ev.locked ? 'grabbing' : 'pointer');
  };

  const startResize = (e: React.PointerEvent, ev: Ev, dayStart: number) => {
    if (!editable || !ev.resizable) {
      return;
    }
    e.stopPropagation();
    beginDrag(e, {
      mode: 'resize', id: ev.id, dayStart, startMin: minutesOfDay(ev.start),
      endMin: minutesOfDay(ev.end), origEndMs: ev.end,
    }, 'ns-resize');
  };

  const startCreate = (e: React.PointerEvent, dayStart: number) => {
    if (!editable || e.button !== 0) {
      return;
    }
    const { min } = pointerToDayMin(e.clientX, e.clientY);
    beginDrag(e, { mode: 'create', dayStart, fromMin: snap(min), toMin: snap(min) });
  };

  const hours = Array.from({ length: 24 }, (_, h) => h);

  // A dragged event is laid out at its dragged position, so its bar follows the pointer across
  // day columns instead of staying in the column it started in.
  const displayEvents = useMemo(() => {
    if (drag === null || !('id' in drag)) {
      return events;
    }
    const d = drag;
    return events.map((ev) => {
      if (ev.id !== d.id) {
        return ev;
      }
      if (d.mode === 'move') {
        const start = d.dayStart + d.startMin * MS_MIN;
        return { ...ev, start, end: start + d.dur * MS_MIN };
      }
      return { ...ev, end: d.dayStart + d.endMin * MS_MIN };
    });
  }, [events, drag]);

  const timedByDay = useMemo(() => {
    return days.map((day) =>
      layoutDay(
        displayEvents.filter((ev) => !ev.allDay && ev.start < addDays(day, 1) && ev.end > day)
      )
    );
  }, [days, displayEvents]);

  const allDayByDay = useMemo(() => {
    return days.map((day) => displayEvents.filter((ev) => ev.allDay && ev.start < addDays(day, 1) && ev.end > day));
  }, [days, displayEvents]);

  // The title of an event ends on a whole line (U94): the lines that fit beside the time, from the measures of the
  // tokens, read again when density, theme or the first event change.
  const hasTimed = timedByDay.some((day) => day.length > 0);
  const clampMeasures = useTokenSwitch<ClampMeasures | null>(
    () => readClampMeasures(colsRef.current), null, sameMeasures, [hasTimed], colsRef);

  // Rolls to now where today is shown, else to the start of the working day or to the first event if that is earlier:
  // when the grid opens, when the view changes and - where today is shown - after "Today", not when paging.
  const handledTick = useRef(todayTick);
  const handledGranularity = useRef<Granularity | null>(null);
  useLayoutEffect(() => {
    const clock = ctx.clock();
    const todayShown = days.some((d) => isSameDay(d, clock));
    if ((handledTick.current === todayTick || !todayShown) && handledGranularity.current === granularity) {
      return;
    }
    handledTick.current = todayTick;
    handledGranularity.current = granularity;
    if (todayShown) {
      scrollToMinute(minutesOfDay(clock), 1 / 3);
    } else {
      const first = timedByDay.flat().reduce((min, p) => Math.min(min, p.topMin), dayStartHour * 60);
      scrollToMinute(first, 0);
    }
  }, [todayTick, rangeStart, granularity]);

  // Each list box holds its events day after day, a day's in the order of time (layoutDay): the
  // order the arrows follow.
  const timedOffsets = offsetsOf(timedByDay);
  const timedOrder = timedByDay.flat();
  const timedRoving = useRovingFocus(
    timedListRef, TIMED_OPTIONS, timedOrder.length, timedOrder.findIndex((p) => p.ev.selected), { linear: true });
  // The keyboard enters the grid in the list of the selected event, or of the one selected last.
  const entryId = useEntryKey(events.find((ev) => ev.selected)?.id, (id) => events.some((ev) => ev.id === id));
  const entry = events.find((ev) => ev.id === entryId);

  const allDayOffsets = offsetsOf(allDayByDay);
  const allDayOrder = allDayByDay.flat();
  const allDayRoving = useRovingFocus(
    allDayListRef, ALL_DAY_OPTIONS, allDayOrder.length, allDayOrder.findIndex((ev) => ev.selected), { linear: true });

  const columnsTemplate = `repeat(${days.length}, 1fr)`;
  // The day of the field for a new event: of the row of whole days, of the time grid; -1 for none.
  const allDayStub = create.pending && create.pending.allDay ? days.indexOf(create.pending.start) : -1;
  const timedStub = create.pending && !create.pending.allDay ? days.indexOf(startOfDay(create.pending.start)) : -1;

  const workTop = dayStartHour * HOUR_HEIGHT;
  const workBot = dayEndHour * HOUR_HEIGHT;

  return (
    <div ref={gridRef} className="tl-calendar__time-grid">
      <div className="tl-calendar__head">
        <div className="tl-calendar__gutter" />
        {days.map((day) => {
          const weekend = nonWorkingDays.includes(weekdayOf(day));
          const today = isSameDay(day, now);
          return (
            <button
              key={day}
              type="button"
              className="tl-calendar__day-head"
              aria-label={fullDate(locale, day)}
              aria-current={today ? 'date' : undefined}
              data-tl-state={stateAttr(weekend && 'nonworking')}
              onClick={() => send('goto', { date: writeWallDay(day), granularity: 'DAY' })}
            >
              <span className="tl-calendar__weekday tl-type-label">{fmt(locale, { weekday: 'short' }, day)}</span>
              <span className="tl-calendar__day-number tl-type-heading-sm">{dayOfMonth(day)}</span>
            </button>
          );
        })}
      </div>

      <div className="tl-calendar__all-day">
        <div className="tl-calendar__gutter tl-calendar__all-day-label tl-type-label">{i18n['js.calendar.allDay']}</div>
        {/* One grid for the whole row: the cells as a layer underneath, the events and the field for a new event
            placed in it by day and row, so that the list box holds nothing but events. */}
        <div className="tl-calendar__all-day-days" style={{ gridTemplateColumns: columnsTemplate }}>
          <div className="tl-calendar__layer" style={{ gridTemplateColumns: columnsTemplate }}>
            {days.map((day) => (
              <div
                key={day}
                className="tl-calendar__all-day-cell"
                onClick={() => {
                  if (editable) {
                    create.open({ start: day, end: addDays(day, 1), allDay: true });
                  }
                }}
              />
            ))}
          </div>
          {allDayStub >= 0 && (
            <CreateStub
              key={create.serial}
              placeholder={i18n['js.calendar.newEventTitle']}
              style={{ gridColumn: allDayStub + 1, gridRow: 1 }}
              onCommit={create.commit}
              onDiscard={create.discard}
              onLeave={create.leave}
              onTitle={create.setTitle}
            />
          )}
          <div
            ref={allDayListRef}
            {...keyboardEntryProps(!entry || entry.allDay)}
            className="tl-calendar__events"
            role="listbox"
            aria-label={i18n['js.calendar.events'] + ', ' + i18n['js.calendar.allDay']}
            onKeyDown={allDayRoving.onKeyDown}
            onFocus={allDayRoving.onFocus}
          >
            {days.flatMap((day, di) => allDayByDay[di].map((ev, k) => (
              <div
                key={day + ':' + ev.id}
                className="tl-calendar__event tl-type-label"
                data-tl-state={stateAttr(ev.locked && STATE_LOCKED)}
                {...filledProps(ctx.paint(ev), { gridColumn: di + 1, gridRow: k + 1 + (di === allDayStub ? 1 : 0) })}
                {...optionProps(ctx, ev, allDayRoving.tabIndexOf(allDayOffsets[di] + k))}
              >
                {ev.title}
              </div>
            )))}
          </div>
        </div>
      </div>

      <div className="tl-calendar__scroll" ref={scrollRef}>
        <div className="tl-calendar__time-body" style={{ height: 24 * HOUR_HEIGHT }}>
          <div className="tl-calendar__hours">
            {hours.map((h) => (
              <div key={h} className="tl-calendar__hour tl-type-label" style={{ top: h * HOUR_HEIGHT }}>
                {h === 0 ? '' : fmt(locale, { hour: 'numeric' }, rangeStart + h * MS_HOUR)}
              </div>
            ))}
          </div>
          <div className="tl-calendar__columns" ref={colsRef} style={{ gridTemplateColumns: columnsTemplate }}>
            <div
              ref={timedListRef}
              {...keyboardEntryProps(!entry || !entry.allDay)}
              className="tl-calendar__events"
              role="listbox"
              aria-label={i18n['js.calendar.events']}
              onKeyDown={timedRoving.onKeyDown}
              onFocus={timedRoving.onFocus}
            >
              {days.map((day, di) => {
                const weekend = nonWorkingDays.includes(weekdayOf(day));
                const preview = drag && (('dayStart' in drag && drag.dayStart === day) || false) ? drag : null;
                return (
                  <div
                    key={day}
                    className="tl-calendar__column"
                    data-tl-state={stateAttr(weekend && 'nonworking')}
                    onPointerDown={(e) => startCreate(e, day)}
                  >
                    {/* The working time lies under the hour lines; a non-working day has none. */}
                    {!weekend && (
                      <div className="tl-calendar__work" style={{ top: workTop, height: workBot - workTop }} />
                    )}
                    {hours.map((h) => (
                      <div key={h} className="tl-calendar__hour-line" style={{ top: h * HOUR_HEIGHT }} />
                    ))}

                    {isSameDay(day, now) && (
                      <div className="tl-calendar__now" style={{ top: (minutesOfDay(now) / 60) * HOUR_HEIGHT }} />
                    )}

                    {timedByDay[di].map((p, k) => {
                      const dragging = drag !== null && 'id' in drag && drag.id === p.ev.id;
                      const top = (p.topMin / 60) * HOUR_HEIGHT;
                      const height = ((p.botMin - p.topMin) / 60) * HOUR_HEIGHT;
                      const widthPct = 100 / p.cols;
                      // Narrower than a twentieth of the grid (in a week: three events side by side), a
                      // wrapped title would break inside its words: it keeps one line, cut off with an ellipsis.
                      const narrow = p.cols * days.length > NARROW_SHARE;
                      return (
                        <div
                          key={p.ev.id}
                          className="tl-calendar__event tl-type-label"
                          data-tl-state={stateAttr(dragging && 'dragging', narrow && 'narrow', ...lockedState(ctx, p.ev))}
                          {...filledProps(ctx.paint(p.ev), {
                            top,
                            height,
                            left: `${p.col * widthPct}%`,
                            width: `calc(${widthPct}% - 2px)`,
                          })}
                          {...optionProps(ctx, p.ev, timedRoving.tabIndexOf(timedOffsets[di] + k))}
                          onClick={() => {
                            // Selected already by the pointer gesture it ends (see beginDrag).
                            if (!p.ev.locked && clickedRef.current !== p.ev.id) {
                              send('selectEvent', { eventId: p.ev.id });
                            }
                          }}
                          onPointerDown={(e) => startMove(e, p.ev, day)}
                        >
                          {/* What it is about first, the time below it: the grid shows the time already (as macOS). */}
                          <span
                            className="tl-calendar__event-title tl-type-label-strong"
                            style={clampStyle(clampMeasures, height, narrow)}
                          >
                            {p.ev.title}
                          </span>
                          <span className="tl-calendar__event-time tl-type-label">
                            <ThemeIcon encoded={ICON_TIME} className="tl-icon-glyph" />
                            {timeRange(locale, p.ev)}
                          </span>
                          {editable && p.ev.resizable && (
                            <span className="tl-calendar__resize" onPointerDown={(e) => startResize(e, p.ev, day)} />
                          )}
                        </div>
                      );
                    })}

                    {preview && preview.mode === 'create' && (
                      <div
                        className="tl-calendar__event"
                        data-tl-state="preview"
                        style={{
                          top: (Math.min(preview.fromMin, preview.toMin) / 60) * HOUR_HEIGHT,
                          height: (Math.abs(preview.toMin - preview.fromMin) / 60) * HOUR_HEIGHT,
                          left: 0,
                          width: 'calc(100% - 2px)',
                        }}
                      />
                    )}
                  </div>
                );
              })}
            </div>
            {/* The field for a new event, in a layer of its own over the columns: not in the list box. */}
            {timedStub >= 0 && create.pending && (
              <div className="tl-calendar__layer" style={{ gridTemplateColumns: columnsTemplate }}>
                <div className="tl-calendar__lane" style={{ gridColumn: timedStub + 1 }}>
                  <CreateStub
                    key={create.serial}
                    placeholder={i18n['js.calendar.newEventTitle']}
                    style={{
                      top: (minutesOfDay(create.pending.start) / 60) * HOUR_HEIGHT,
                      height: ((create.pending.end - create.pending.start) / MS_MIN / 60) * HOUR_HEIGHT,
                      left: 0,
                      width: 'calc(100% - 2px)',
                    }}
                    onCommit={create.commit}
                    onDiscard={create.discard}
                    onLeave={create.leave}
                    onTitle={create.setTitle}
                  />
                </div>
              </div>
            )}
          </div>
        </div>
      </div>
    </div>
  );
};

// --- Month view ---------------------------------------------------------

/** The rows of a week of the month where none can be measured (no layout, as in a test). */
const MONTH_ROWS_FALLBACK = 4;

const MonthView: React.FC<{
  ctx: Ctx;
  rangeStart: number;
  anchorMonth: number;
  wantNew: boolean;
  onNewDone: () => void;
}> = ({ ctx, rangeStart, anchorMonth, wantNew, onNewDone }) => {
  const { events, locale, nonWorkingDays, send, editable, now, i18n } = ctx;

  const create = usePendingCreate(send, events);
  const daysRef = useRef<HTMLDivElement>(null);
  const listRef = useRef<HTMLDivElement>(null);

  // The rows of a week, measured before the first paint and again whenever the month changes its size.
  const [rows, setRows] = useState(MONTH_ROWS_FALLBACK);
  useLayoutEffect(() => {
    const list = listRef.current;
    const overlay = list?.querySelector<HTMLElement>(':scope > .tl-calendar__overlay');
    if (!list || !overlay) {
      return;
    }
    const update = () => {
      const measured = rowsThatFit(overlay);
      if (measured !== null) {
        setRows(measured);
      }
    };
    update();
    if (typeof ResizeObserver === 'undefined') {
      return;
    }
    const observer = new ResizeObserver(update);
    observer.observe(list);
    return () => observer.disconnect();
  }, []);

  // The event dragged from this month, and the day it is dragged over.
  const [dragged, setDragged] = useState<string | null>(null);
  const [dropDay, setDropDay] = useState<number | null>(null);

  const weeks = useMemo(() => {
    const w: number[][] = [];
    for (let i = 0; i < 6; i++) {
      const row: number[] = [];
      for (let j = 0; j < 7; j++) {
        row.push(addDays(rangeStart, i * 7 + j));
      }
      w.push(row);
    }
    return w;
  }, [rangeStart]);

  // The events of each week, packed into the rows it has room for; what does not fit is counted in "+n more". In the
  // list box they stand in the order of time, the order the arrows follow.
  const layout = useMemo(() => weeks.map((row) => layoutWeek(row, events, rows)), [weeks, events, rows]);

  // The event that has the focus. Where a change of size hides it, the focus goes to the "+n more" of its day instead of
  // falling to the page.
  const focusedId = useRef<string | null>(null);
  const moreRef = useRef<HTMLDivElement>(null);
  useLayoutEffect(() => {
    // An event created by Enter takes the focus as well: where the day has no row for it, its "+n more" does.
    const created = create.takeCreated();
    if (created) {
      focusedId.current = created.id;
    }
    const id = focusedId.current;
    if (id === null || document.activeElement !== document.body) {
      return;
    }
    focusedId.current = null;
    const ev = events.find((e) => e.id === id);
    if (!ev) {
      return;
    }
    if (layout.some((week) => week.entries.some((entry) => entry.ev.id === id))) {
      if (created) {
        listRef.current?.querySelector<HTMLElement>('[role="option"][aria-selected="true"]')?.focus();
      }
      return;
    }
    const i = layout.flatMap((week) => week.more)
      .findIndex(({ day }) => ev.start < addDays(day, 1) && Math.max(ev.end, ev.start + 1) > day);
    moreRef.current?.querySelectorAll<HTMLElement>('.tl-calendar__more')[i]?.focus();
  }, [layout]);

  const offsets = offsetsOf(layout.map((week) => week.entries));
  const order = layout.flatMap((week) => week.entries);
  const roving = useRovingFocus(listRef, MONTH_OPTIONS, order.length, order.findIndex((entry) => entry.ev.selected));

  // The keyboard enters the month at its events, one without any at its days.
  const hasEvents = order.length > 0;

  // The tab stop of the days: today where it is shown, else the first of the month.
  const days = weeks.flat();
  const todayIndex = days.findIndex((day) => isSameDay(day, now));
  const firstIndex = days.findIndex((day) =>
    dayOfMonth(day) === 1 && monthOf(day) === monthOf(anchorMonth));
  const dayRoving = useRovingFocus(daysRef, MONTH_DAYS, days.length, todayIndex >= 0 ? todayIndex : firstIndex);

  // The "+": the field for an hour on today if it lies in the month, else on the first of the month.
  useEffect(() => {
    if (!wantNew) {
      return;
    }
    const clock = ctx.clock();
    const inAnchorMonth = (day: number) => monthOf(day) === monthOf(anchorMonth);
    const day = days.find((d) => isSameDay(d, clock) && inAnchorMonth(d)) ?? days[firstIndex];
    const start = newEventStart(day, clock, ctx.dayStartHour);
    create.open({ start, end: start + MS_HOUR, allDay: false });
    onNewDone();
  }, [wantNew]);

  const draggedEvent = dragged === null ? undefined : events.find((ev) => ev.id === dragged);

  const startDrag = (e: React.DragEvent, ev: Ev) => {
    e.dataTransfer.setData('text/plain', ev.id);
    setDragged(ev.id);
  };

  const endDrag = () => {
    setDragged(null);
    setDropDay(null);
  };

  const onDragOverDay = (e: React.DragEvent, day: number) => {
    e.preventDefault();
    // Marked only for an event of this month that may be moved: the drop moves nothing else.
    if (editable && draggedEvent?.movable && dropDay !== day) {
      setDropDay(day);
    }
  };

  const onDragLeaveDay = (e: React.DragEvent, day: number) => {
    if (!e.currentTarget.contains(e.relatedTarget as Node | null) && dropDay === day) {
      setDropDay(null);
    }
  };

  const onDropDay = (e: React.DragEvent, day: number) => {
    e.preventDefault();
    // Ended here as well: the event may move to another week before its drag end arrives.
    endDrag();
    const id = e.dataTransfer.getData('text/plain');
    const ev = events.find((x) => x.id === id);
    if (!ev || !editable || !ev.movable) {
      return;
    }
    const delta = day - startOfDay(ev.start);
    if (delta !== 0) {
      ctx.place(id, ev.start + delta, ev.end + delta);
    }
  };

  // The overlay of a week: its own rows below the day number, the entries placed inline.
  const overlay = (ri: number, children: React.ReactNode) => (
    <div key={ri} className="tl-calendar__overlay">{children}</div>
  );

  return (
    <div className="tl-calendar__month">
      <div className="tl-calendar__month-head">
        {weeks[0].map((day) => (
          <div key={day} className="tl-calendar__month-weekday tl-type-label">{fmt(locale, { weekday: 'short' }, day)}</div>
        ))}
      </div>
      <div className="tl-calendar__month-body">
        {/* The days: full-height cells with borders, backgrounds and day numbers; one tab stop. */}
        <div
          ref={daysRef}
          {...keyboardEntryProps(!hasEvents)}
          className="tl-calendar__days"
          role="group"
          aria-label={fmt(locale, { month: 'long', year: 'numeric' }, anchorMonth)}
          onKeyDown={dayRoving.onKeyDown}
          onFocus={dayRoving.onFocus}
        >
          {days.map((day, index) => {
            const inMonth = monthOf(day) === monthOf(anchorMonth);
            const weekend = nonWorkingDays.includes(weekdayOf(day));
            const today = isSameDay(day, now);
            return (
              <div
                key={day}
                className="tl-calendar__day"
                data-tl-state={stateAttr(!inMonth && 'other', weekend && 'nonworking', dropDay === day && 'drop-onto')}
                onDragOver={(e) => onDragOverDay(e, day)}
                onDragLeave={(e) => onDragLeaveDay(e, day)}
                onDrop={(e) => onDropDay(e, day)}
                onClick={(e) => {
                  if (editable && !isInteractiveWithin(e.target, e.currentTarget)) {
                    create.open({ start: day, end: addDays(day, 1), allDay: true });
                  }
                }}
              >
                <button
                  type="button"
                  className="tl-calendar__day-number tl-type-heading-sm"
                  aria-label={fullDate(locale, day)}
                  aria-current={today ? 'date' : undefined}
                  tabIndex={dayRoving.tabIndexOf(index)}
                  onClick={() => send('goto', { date: writeWallDay(day), granularity: 'DAY' })}
                >
                  {dayOfMonth(day)}
                </button>
                {create.pending && startOfDay(create.pending.start) === day && (
                  <CreateStub
                    key={create.serial}
                    placeholder={i18n['js.calendar.newEventTitle']}
                    onCommit={create.commit}
                    onDiscard={create.discard}
                    onLeave={create.leave}
                    onTitle={create.setTitle}
                  />
                )}
              </div>
            );
          })}
        </div>
        {/* The events over the days: multi-day bars and per-day timed chips, one list box. */}
        <div
          ref={listRef}
          {...keyboardEntryProps(hasEvents)}
          className="tl-calendar__layer"
          role="listbox"
          aria-label={i18n['js.calendar.events']}
          onKeyDown={roving.onKeyDown}
          onFocus={roving.onFocus}
          onBlur={(e) => {
            if (e.relatedTarget) {
              focusedId.current = null;
            }
          }}
        >
          {layout.map((week, ri) => overlay(ri, week.entries.map(({ ev, bar, placement }, k) => {
            const paint = ctx.paint(ev);
            const common = {
              ...optionProps(ctx, ev, roving.tabIndexOf(offsets[ri] + k)),
              'data-tl-state': stateAttr(dragged === ev.id && 'dragging', ...lockedState(ctx, ev)),
              draggable: editable && ev.movable,
              onDragStart: (e: React.DragEvent) => startDrag(e, ev),
              onDragEnd: endDrag,
              onFocus: () => { focusedId.current = ev.id; },
            };
            return bar ? (
              <div key={ev.id} className="tl-calendar__event tl-type-label" {...filledProps(paint, placement)} {...common}>
                {ev.title}
              </div>
            ) : (
              <div key={ev.id} className="tl-calendar__chip tl-type-label" style={placement} {...common}>
                <span className="tl-calendar__chip-dot" {...dotProps(paint)} />
                {/* The title first, the time to the right (as macOS): what it is about matters more. */}
                <span className="tl-calendar__event-title tl-type-label">{ev.title}</span>
                <span className="tl-calendar__event-time tl-type-label">
                  {fmt(locale, { hour: 'numeric', minute: '2-digit' }, ev.start)}
                </span>
              </div>
            );
          })))}
        </div>
        {/* The "+n more" of the days with a hidden event, in the last row of the week. */}
        <div ref={moreRef} className="tl-calendar__layer">
          {layout.map((week, ri) => overlay(ri, week.more.map(({ day, count, placement }) => {
            const text = '+' + count + ' ' + i18n['js.calendar.more'];
            return (
              <button
                key={'more-' + day}
                type="button"
                className="tl-calendar__more tl-type-label"
                style={placement}
                aria-label={text + ', ' + fullDate(locale, day)}
                onClick={() => send('goto', { date: writeWallDay(day), granularity: 'DAY' })}
              >
                {text}
              </button>
            );
          })))}
        </div>
      </div>
    </div>
  );
};

// --- Year grid ----------------------------------------------------------

/**
 * The year: its months, each drawn by the part `MonthGrid` with the days of its events marked. The
 * name of a month leads to the month, a day to the day.
 */
const YearGrid: React.FC<{ ctx: Ctx; rangeStart: number }> = ({ ctx, rangeStart }) => {
  const { events, locale, firstDayOfWeek, now, send } = ctx;
  const MonthGrid = usePart('MonthGrid');

  const eventDays = useMemo(() => {
    const s = new Set<number>();
    for (const ev of events) {
      let d = startOfDay(ev.start);
      const end = ev.end;
      while (d < end) {
        s.add(toBrowserDay(d));
        d = addDays(d, 1);
      }
    }
    return s;
  }, [events]);

  // The part reads its days on the calendar of the browser.
  const months = Array.from({ length: 12 }, (_, m) => toBrowserDay(monthOfYear(rangeStart, m)));

  return (
    <div className="tl-calendar__year" {...keyboardEntryProps()}>
      {months.map((monthStart) => (
        <MonthGrid
          key={monthStart}
          month={monthStart}
          locale={locale}
          firstDayOfWeek={firstDayOfWeek}
          today={toBrowserDay(now)}
          markedDays={eventDays}
          onSelectDay={(day) => send('goto', { date: writeWallDay(fromBrowserDay(day)), granularity: 'DAY' })}
          onSelectMonth={(month) => send('goto', { date: writeWallDay(fromBrowserDay(month)), granularity: 'MONTH' })}
        />
      ))}
    </div>
  );
};

// --- Root component -----------------------------------------------------

/**
 * The clock in the time zone of the account: the current time, renewed every minute, and a function reading it at once.
 */
function useWallClock(offsets: UtcOffset[] | undefined): { now: number; clock: () => number } {
  const [, setTick] = useState(0);
  useEffect(() => {
    const h = window.setInterval(() => setTick((n) => n + 1), TICK_MS);
    return () => window.clearInterval(h);
  }, []);
  const clock = () => wallClock(offsets ?? [], Date.now());
  return { now: clock(), clock };
}

const TLCalendar: React.FC<TLCellProps> = ({ controlId }) => {
  const state = useTLState();
  const send = useTLCommand();
  const i18n = useI18N(I18N_KEYS);

  const granularity = (state.granularity as Granularity) ?? 'WEEK';
  const { now, clock: readClock } = useWallClock(state.utcOffsets as UtcOffset[] | undefined);
  const rangeStart = state.rangeStart ? readWall(state.rangeStart as string) : startOfDay(now);
  const anchor = state.anchor ? readWall(state.anchor as string) : rangeStart;
  const title = (state.title as string) ?? '';

  // The "+" was pressed and the grid has not opened the field yet; a year first has to go to the month.
  const [wantNew, setWantNew] = useState(false);
  // Counts the presses of "Today": a time grid showing today rolls to now for each.
  const [todayTick, setTodayTick] = useState(0);
  const onNewDone = useCallback(() => setWantNew(false), []);
  // Children first: a month the "+" of the year brought in has taken the wish before it is dropped here.
  useEffect(() => setWantNew(false), [rangeStart, granularity]);
  const onNew = () => {
    setWantNew(true);
    if (granularity === 'YEAR') {
      const clock = readClock();
      const date = yearOf(clock) === yearOf(rangeStart) ? clock : rangeStart;
      send('goto', { date: writeWallDay(date), granularity: 'MONTH' });
    }
  };

  // The text readable on a server color, asked once per color and rendering: the candidates are
  // read from the theme in force, which may have changed since the last one.
  const readable = new Map<string, string | null>();
  const readableOn = (color: string) => {
    if (!readable.has(color)) {
      readable.set(color, textOn(color));
    }
    return readable.get(color)!;
  };

  // The times given by a drag that the server has not answered yet, by event id. Its events end
  // them: a new list of events is the answer to every move before it.
  const [placed, setPlaced] = useState<Record<string, { start: number; end: number }>>({});
  useEffect(() => setPlaced({}), [state.events]);
  const unplace = (id: string) => setPlaced(({ [id]: _, ...rest }) => rest);
  // The same list until an event changes: the minute going by must not look like a change of the events.
  const events = useMemo(
    () => parseEvents(state.events).map((ev) => (placed[ev.id] ? { ...ev, ...placed[ev.id] } : ev)),
    [state.events, placed]);
  const place = (id: string, start: number, end: number) => {
    const ev = events.find((x) => x.id === id);
    if (!ev) {
      return;
    }
    setPlaced((current) => ({ ...current, [id]: { start, end } }));
    const answer = start === ev.start
      ? send('resizeEvent', { eventId: id, end: writeWallTime(end) })
      : send('moveEvent', { eventId: id, start: writeWallTime(start), end: writeWallTime(end) });
    void answer.then((result) => {
      if (!result || result.success === false) {
        unplace(id);
      }
    });
  };

  const ctx: Ctx = {
    locale: (state.locale as string) ?? 'en',
    firstDayOfWeek: (state.firstDayOfWeek as number) ?? 0,
    nonWorkingDays: (state.nonWorkingDays as number[]) ?? [0, 6],
    dayStartHour: (state.dayStartHour as number) ?? 8,
    dayEndHour: (state.dayEndHour as number) ?? 18,
    editable: state.editable !== false,
    now,
    clock: readClock,
    events,
    send,
    place,
    i18n,
    paint: (ev) => paintOf(ev, readableOn),
  };

  return (
    <div id={controlId} className={rootClassName(state, 'tl-calendar')}>
      <Toolbar
        title={title}
        granularity={granularity}
        i18n={i18n}
        editable={ctx.editable}
        send={send}
        onToday={() => setTodayTick((n) => n + 1)}
        onNew={onNew}
      />
      <div className="tl-calendar__body">
        {granularity === 'MONTH' ? (
          <MonthView
            key={rangeStart}
            ctx={ctx}
            rangeStart={rangeStart}
            anchorMonth={anchor}
            wantNew={wantNew}
            onNewDone={onNewDone}
          />
        ) : granularity === 'YEAR' ? (
          <YearGrid ctx={ctx} rangeStart={rangeStart} />
        ) : (
          <TimeGrid
            ctx={ctx}
            rangeStart={rangeStart}
            granularity={granularity}
            todayTick={todayTick}
            wantNew={wantNew}
            onNewDone={onNewDone}
          />
        )}
      </div>
    </div>
  );
};

export default TLCalendar;
