import { afterAll, afterEach, beforeAll, describe, expect, it, vi } from 'vitest';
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
import ButtonPart from './button/ButtonPart';
import TLCalendar from './TLCalendar';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

/** A command the calendar sent: its name and its arguments. */
type Sent = { command: string; args: Record<string, unknown> };

const CALENDAR_ID = 'days-calendar';

let sent: Sent[] = [];

// Here, 2026-03-29 has 23 hours and 2026-10-25 has 25.
vi.stubEnv('TZ', 'Europe/Berlin');

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  if (typeof globalThis.CSS === 'undefined') {
    globalThis.CSS = { escape: (value: string) => value } as unknown as typeof CSS;
  }
  Element.prototype.scrollIntoView = () => {};
  registerPart('Button', ButtonPart);
  registerPart('MonthGrid', () => null);
  register('TLCalendar', TLCalendar);
});

afterEach(() => {
  act(() => unmount(CALENDAR_ID));
  findMountPoint(CALENDAR_ID)?.remove();
  vi.unstubAllGlobals();
});

afterAll(() => {
  vi.unstubAllEnvs();
  document.body.replaceChildren();
});

/** Midnight of the given day of 2026; the month counts from 1. */
const midnight = (month: number, day: number) => new Date(2026, month - 1, day).getTime();

type Whole = { id: string; start: number; end: number };

/** Mounts a calendar starting at the given time with the given all-day events. */
function mountCalendar(granularity: 'WEEK' | 'MONTH', rangeStart: number, events: Whole[]): void {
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
    granularity, title: 'T', rangeStart, rangeEnd: rangeStart, anchor: rangeStart, now: rangeStart,
    firstDayOfWeek: 1, dayStartHour: 8, dayEndHour: 18, nonWorkingDays: [], locale: 'en', editable: true,
    events: events.map((event) => ({
      ...event, title: event.id, allDay: true, movable: true, resizable: false, selected: false,
    })),
  }, 'w', '/ctx'));
}

/** Creates an event by a click on the given cell and the given title. */
function createIn(cell: Element, title: string): void {
  act(() => { cell.dispatchEvent(new MouseEvent('click', { bubbles: true })); });
  const field = document.querySelector<HTMLTextAreaElement>('textarea.tl-calendar__create')!;
  expect(field).toBeTruthy();
  act(() => {
    field.value = title;
    field.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', bubbles: true, cancelable: true }));
  });
}

const argsOf = (command: string) => sent.filter((s) => s.command === command).map((s) => s.args);

// The weeks from Monday to the Sunday on which the clocks change.
describe.each([['23', 3, 23], ['25', 10, 19]] as const)('a day of %s hours', (_hours, month, monday) => {
  const sunday = midnight(month, monday + 6);
  const next = new Date(2026, month - 1, monday + 7).getTime();

  it('is created as this day in the week', async () => {
    mountCalendar('WEEK', midnight(month, monday), []);
    createIn(document.querySelectorAll('.tl-calendar__all-day-cell')[6], 'Holiday');
    await vi.waitFor(() => expect(argsOf('createSlot')).toMatchObject([{ start: sunday, end: next, allDay: true }]));
  });

  it('is created as this day in the month', async () => {
    mountCalendar('MONTH', midnight(month, monday), []);
    createIn(document.querySelectorAll('.tl-calendar__day')[6], 'Holiday');
    await vi.waitFor(() => expect(argsOf('createSlot')).toMatchObject([{ start: sunday, end: next, allDay: true }]));
  });

  it('shows only its own events in the week', () => {
    const after = new Date(2026, month - 1, monday + 8).getTime();
    // The week starts on the Sunday, as for an English user.
    mountCalendar('WEEK', sunday, [{ id: 'sunday', start: sunday, end: next }, { id: 'monday', start: next, end: after }]);
    const titles = [...document.querySelectorAll('.tl-calendar__all-day [role="option"]')].map((e) => e.textContent);
    expect(titles).toEqual(['sunday', 'monday']);
  });

  it('is passed by an event moved in the month', async () => {
    const start = midnight(month, monday + 4);
    mountCalendar('MONTH', midnight(month, monday), [{ id: 'trip', start, end: midnight(month, monday + 5) }]);
    const drop = new Event('drop', { bubbles: true, cancelable: true });
    Object.assign(drop, { dataTransfer: { getData: () => 'trip' } });
    act(() => { document.querySelectorAll('.tl-calendar__day')[6].dispatchEvent(drop); });
    await vi.waitFor(() => expect(argsOf('moveEvent')).toMatchObject([{ eventId: 'trip', start: sunday, end: next }]));
  });
});
