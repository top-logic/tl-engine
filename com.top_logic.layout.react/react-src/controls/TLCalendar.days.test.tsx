import { afterAll, afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
import { act } from 'react';

vi.mock('../bridge/sse-client', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../bridge/sse-client')>()),
  connect: () => {},
  subscribe: () => {},
  unsubscribe: () => {},
}));

// The bridge first, as the page loads it: the bridge entry reaches it through modules that the SSE client imports
// as well, and these must see the mocked SSE client.
import { MOUNT_ATTRIBUTE, findMountPoint, mount, unmount } from '../bridge/tl-react-bridge';
import { register, registerPart } from 'tl-react-bridge';
import type { UtcOffsetJson } from 'tl-react-bridge';
import ButtonPart from './button/ButtonPart';
import MonthGridPart from './calendar/MonthGridPart';
import TLCalendar from './TLCalendar';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

/** A command the calendar sent: its name and its arguments. */
type Sent = { command: string; args: Record<string, unknown> };

const CALENDAR_ID = 'days-calendar';

let sent: Sent[] = [];

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  if (typeof globalThis.CSS === 'undefined') {
    globalThis.CSS = { escape: (value: string) => value } as unknown as typeof CSS;
  }
  Element.prototype.scrollIntoView = () => {};
  // jsdom captures no pointer.
  Element.prototype.setPointerCapture = () => {};
  Element.prototype.hasPointerCapture = () => false;
  registerPart('Button', ButtonPart);
  registerPart('MonthGrid', MonthGridPart);
  register('TLCalendar', TLCalendar);
});

afterEach(() => {
  act(() => unmount(CALENDAR_ID));
  findMountPoint(CALENDAR_ID)?.remove();
  vi.unstubAllGlobals();
  vi.unstubAllEnvs();
  vi.useRealTimers();
});

afterAll(() => {
  document.body.replaceChildren();
});

type Event = { id: string; start: string; end: string; allDay?: boolean };

const HOUR = 3600000;

/** Of the time zone of the account, Europe/Berlin: summer time starts on 2026-03-29 and ends on 2026-10-25. */
const BERLIN: UtcOffsetJson[] = [
  { offset: HOUR },
  { offset: 2 * HOUR, from: Date.UTC(2026, 2, 29, 1) },
  { offset: HOUR, from: Date.UTC(2026, 9, 25, 1) },
];

/** The height of an hour in the grid (`HOUR_HEIGHT` of the calendar). */
const HOUR_HEIGHT = 44;

/** Mounts a calendar starting at the given day with the given events. */
function mountCalendar(granularity: 'DAY' | 'WEEK' | 'MONTH' | 'YEAR', rangeStart: string, events: Event[],
    anchor = rangeStart): void {
  sent = [];
  vi.stubGlobal('ResizeObserver', class {
    observe(): void {}
    unobserve(): void {}
    disconnect(): void {}
  });
  vi.stubGlobal('fetch', vi.fn(async (_url: string, init?: RequestInit) => {
    const body = JSON.parse(String(init?.body ?? '{}'));
    if (body.controlId === CALENDAR_ID) {
      sent.push({ command: body.command, args: body.arguments });
    }
    return new Response('{}', { status: 200, headers: { 'Content-Type': 'application/json' } });
  }));
  const element = document.createElement('div');
  element.setAttribute(MOUNT_ATTRIBUTE, CALENDAR_ID);
  document.body.appendChild(element);
  act(() => mount(CALENDAR_ID, 'TLCalendar', {
    granularity, title: 'T', rangeStart, rangeEnd: rangeStart, anchor, utcOffsets: BERLIN,
    firstDayOfWeek: 1, dayStartHour: 8, dayEndHour: 18, nonWorkingDays: [], locale: 'en', editable: true,
    events: events.map((event) => ({
      allDay: false, ...event, title: event.id, movable: true, resizable: true, selected: false,
    })),
  }, 'w', '/ctx'));
}

/** Creates an event by a click on the given cell and the given title. */
function createIn(cell: Element, title: string): void {
  act(() => { cell.dispatchEvent(new MouseEvent('click', { bubbles: true })); });
  enterTitle(title);
}

function enterTitle(title: string): void {
  const field = document.querySelector<HTMLTextAreaElement>('textarea.tl-calendar__create')!;
  expect(field).toBeTruthy();
  act(() => {
    field.value = title;
    field.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', bubbles: true, cancelable: true }));
  });
}

/** Drops the event with the given ID on the day at the given position of the month. */
function dropOn(position: number, id: string): void {
  const drop = new Event('drop', { bubbles: true, cancelable: true });
  Object.assign(drop, { dataTransfer: { getData: () => id } });
  act(() => { document.querySelectorAll('.tl-calendar__day')[position].dispatchEvent(drop); });
}

/** Drags the given element of the time grid, columns of 100 pixels, from one position (column, hour) to another. */
function drag(element: Element, from: [number, number], to: [number, number]): void {
  const columns = document.querySelector('.tl-calendar__columns')!;
  const count = columns.querySelectorAll('.tl-calendar__column').length;
  vi.spyOn(columns, 'getBoundingClientRect').mockReturnValue(new DOMRect(0, 0, count * 100, 24 * HOUR_HEIGHT));
  const pointer = (type: string, [column, hour]: [number, number]) => new PointerEvent(type, {
    bubbles: true, cancelable: true, button: 0, buttons: 1, pointerId: 1, isPrimary: true,
    clientX: column * 100 + 50, clientY: hour * HOUR_HEIGHT,
  });
  act(() => { element.dispatchEvent(pointer('pointerdown', from)); });
  act(() => { columns.dispatchEvent(pointer('pointermove', to)); });
  act(() => { columns.dispatchEvent(pointer('pointerup', to)); });
}

const argsOf = (command: string) => sent.filter((s) => s.command === command).map((s) => s.args);

const names = (selector: string) => [...document.querySelectorAll(selector)].map((e) => e.getAttribute('aria-label'));

const NOW = '.tl-calendar__now';

/** The full name of the day whose column in the time grid holds the given element. */
function dayOf(element: Element): string | null {
  const column = element.closest('.tl-calendar__column')!;
  return names('.tl-calendar__day-head')[[...column.parentElement!.children].indexOf(column)];
}

// The browser of a user need not be in the time zone of the account. In Havana, a change to summer time skips midnight.
describe.each([
  'Europe/Berlin', 'America/Los_Angeles', 'Pacific/Kiritimati', 'Asia/Kolkata', 'America/Havana',
])('in a browser in %s', (browser) => {
  beforeEach(() => {
    vi.stubEnv('TZ', browser);
    expect(new Intl.DateTimeFormat().resolvedOptions().timeZone.replace('Calcutta', 'Kolkata')).toBe(browser);
  });

  // The weeks from Monday to the Sunday on which the clocks of the account, or of a browser in Havana, change.
  describe.each([
    ['2026-03-02', '2026-03-06', '2026-03-07', '2026-03-08', '2026-03-09', '2026-03-10'],
    ['2026-03-23', '2026-03-27', '2026-03-28', '2026-03-29', '2026-03-30', '2026-03-31'],
    ['2026-10-19', '2026-10-23', '2026-10-24', '2026-10-25', '2026-10-26', '2026-10-27'],
  ])('the week of %s', (monday, friday, saturday, sunday, next, after) => {
    const start = (day: string) => day + 'T00:00:00';

    it.each([['WEEK', '.tl-calendar__all-day-cell'], ['MONTH', '.tl-calendar__day']] as const)(
      'creates an all-day event on its day in the view %s', async (view, cell) => {
        mountCalendar(view, monday, []);
        createIn(document.querySelectorAll(cell)[6], 'Holiday');
        await vi.waitFor(() => expect(argsOf('createSlot'))
          .toMatchObject([{ start: start(sunday), end: start(next), allDay: true }]));
      });

    it('shows an all-day event on its day only', () => {
      // The week starts on the Sunday, as for an English user.
      mountCalendar('WEEK', sunday, [
        { id: 'sunday', start: start(sunday), end: start(next), allDay: true },
        { id: 'monday', start: start(next), end: start(after), allDay: true },
      ]);
      const placed = [...document.querySelectorAll<HTMLElement>('.tl-calendar__all-day [role="option"]')]
        .map((e) => [e.textContent, e.style.gridColumn]);
      expect(placed).toEqual([['sunday', '1'], ['monday', '2']]);
    });

    it('moves events in the month by days, the time of day unchanged', async () => {
      mountCalendar('MONTH', monday, [
        { id: 'trip', start: start(friday), end: start(saturday), allDay: true },
        { id: 'talk', start: friday + 'T14:30:00', end: friday + 'T16:00:00' },
      ]);
      dropOn(6, 'trip');
      dropOn(6, 'talk');
      await vi.waitFor(() => expect(argsOf('moveEvent')).toMatchObject([
        { eventId: 'trip', start: start(sunday), end: start(next) },
        { eventId: 'talk', start: sunday + 'T14:30:00', end: sunday + 'T16:00:00' },
      ]));
    });

    it('shows, moves and resizes an event at its hour', async () => {
      mountCalendar('WEEK', monday, [{ id: 'talk', start: saturday + 'T14:30:00', end: saturday + 'T16:00:00' }]);
      const talk = () => document.querySelector<HTMLElement>('.tl-calendar__columns [role="option"]')!;
      expect(talk().style.top).toBe(14.5 * HOUR_HEIGHT + 'px');
      expect(talk().style.height).toBe(1.5 * HOUR_HEIGHT + 'px');
      expect(talk().getAttribute('aria-label')).toMatch(/2:30.*4:00/);
      expect(document.querySelectorAll('.tl-calendar__column')[5].contains(talk())).toBe(true);

      drag(talk(), [5, 15], [6, 3]);
      await vi.waitFor(() => expect(argsOf('moveEvent'))
        .toMatchObject([{ eventId: 'talk', start: sunday + 'T02:30:00', end: sunday + 'T04:00:00' }]));

      await vi.waitFor(() => expect(document.querySelector('.tl-calendar__resize')).toBeTruthy());
      drag(document.querySelector('.tl-calendar__resize')!, [6, 4], [6, 5]);
      await vi.waitFor(() => expect(argsOf('resizeEvent')).toMatchObject([{ eventId: 'talk', end: sunday + 'T05:00:00' }]));
    });

    it('creates an event at the hour it is drawn at', async () => {
      mountCalendar('WEEK', monday, []);
      drag(document.querySelectorAll('.tl-calendar__column')[6], [6, 2], [6, 3.5]);
      enterTitle('Night');
      await vi.waitFor(() => expect(argsOf('createSlot'))
        .toMatchObject([{ start: sunday + 'T02:00:00', end: sunday + 'T03:30:00', allDay: false }]));
    });

    it('goes to the day clicked', async () => {
      mountCalendar('WEEK', monday, []);
      act(() => { document.querySelectorAll<HTMLElement>('.tl-calendar__day-head')[6].click(); });
      await vi.waitFor(() => expect(argsOf('goto')).toEqual([{ date: sunday, granularity: 'DAY' }]));
    });
  });

  it('marks and opens the days of a year', async () => {
    vi.useFakeTimers({ toFake: ['Date'], now: Date.UTC(2026, 5, 9, 22, 30) });
    mountCalendar('YEAR', '2026-01-01', [
      { id: 'holiday', start: '2026-03-08T00:00:00', end: '2026-03-10T00:00:00', allDay: true },
      { id: 'late', start: '2026-12-31T23:00:00', end: '2027-01-01T00:00:00' },
    ]);
    const months = [...document.querySelectorAll('.tl-calendar__mini')];
    const named = (month: number, day: string) => months[month].querySelector<HTMLElement>(`[aria-label="${day}"]`)!;
    const marked = (month: number) => [...months[month].querySelectorAll('.tl-calendar__mini-day')]
      .filter((e) => (e.getAttribute('data-tl-state') ?? '').split(' ').includes('event')).map((e) => e.getAttribute('aria-label'));

    expect(marked(2)).toEqual(['Sunday, March 8, 2026', 'Monday, March 9, 2026']);
    expect(marked(11)).toEqual(['Thursday, December 31, 2026']);
    expect(months[5].querySelector('[aria-current="date"]')!.getAttribute('aria-label')).toBe('Wednesday, June 10, 2026');

    act(() => named(2, 'Sunday, March 8, 2026').click());
    act(() => months[9].querySelector<HTMLElement>('.tl-calendar__mini-title')!.click());
    await vi.waitFor(() => expect(argsOf('goto')).toEqual([
      { date: '2026-03-08', granularity: 'DAY' }, { date: '2026-10-01', granularity: 'MONTH' },
    ]));
  });

  it.each([
    ['before midnight', Date.UTC(2026, 6, 14, 21, 30), 'Tuesday, July 14, 2026', 23.5],
    ['after midnight', Date.UTC(2026, 6, 14, 22, 30), 'Wednesday, July 15, 2026', 0.5],
    ['before summer time', Date.UTC(2026, 2, 29, 0, 30), 'Sunday, March 29, 2026', 1.5],
    ['after its start', Date.UTC(2026, 2, 29, 1, 30), 'Sunday, March 29, 2026', 3.5],
    ['before its end', Date.UTC(2026, 9, 25, 0, 30), 'Sunday, October 25, 2026', 2.5],
    ['after its end', Date.UTC(2026, 9, 25, 1, 30), 'Sunday, October 25, 2026', 2.5],
  ])('shows the current time of the account %s', (_name, instant, today, hour) => {
    vi.useFakeTimers({ toFake: ['Date'], now: instant });
    mountCalendar('WEEK', { 2: '2026-03-23', 6: '2026-07-13', 9: '2026-10-19' }[new Date(instant).getUTCMonth()]!, []);
    expect(names('.tl-calendar__day-head[aria-current="date"]')).toEqual([today]);
    const line = document.querySelector<HTMLElement>(NOW)!;
    expect(dayOf(line)).toBe(today);
    expect(line.style.top).toBe(hour * HOUR_HEIGHT + 'px');
  });

  it('moves the line of the current time on, over a clock change and over midnight', () => {
    vi.useFakeTimers({ toFake: ['Date', 'setInterval', 'clearInterval'], now: Date.UTC(2026, 2, 29, 0, 59, 30) });
    mountCalendar('WEEK', '2026-03-29', []);
    const line = () => document.querySelector<HTMLElement>(NOW)!;
    expect(parseFloat(line().style.top)).toBeCloseTo((1 + 59.5 / 60) * HOUR_HEIGHT);

    act(() => { vi.advanceTimersByTime(60000); });
    expect(parseFloat(line().style.top)).toBeCloseTo((3 + 0.5 / 60) * HOUR_HEIGHT);

    act(() => { vi.advanceTimersByTime(21 * HOUR); });
    expect(names('.tl-calendar__day-head[aria-current="date"]')).toEqual(['Monday, March 30, 2026']);
    expect(dayOf(line())).toBe('Monday, March 30, 2026');
    expect(parseFloat(line().style.top)).toBeCloseTo((0.5 / 60) * HOUR_HEIGHT);
  });

  it('opens a new event at the next hour of the account', async () => {
    vi.useFakeTimers({ toFake: ['Date'], now: Date.UTC(2026, 6, 15, 7, 20) });
    mountCalendar('WEEK', '2026-07-13', []);
    act(() => { document.querySelector<HTMLElement>('.tl-calendar__actions > .tl-toolbar__group button')!.click(); });
    enterTitle('Soon');
    await vi.waitFor(() => expect(argsOf('createSlot'))
      .toMatchObject([{ start: '2026-07-15T10:00:00', end: '2026-07-15T11:00:00', allDay: false }]));
  });
});
