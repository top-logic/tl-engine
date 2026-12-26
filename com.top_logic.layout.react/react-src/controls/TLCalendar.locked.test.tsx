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

const CALENDAR_ID = 'locked-calendar';

/** The command selecting an event (CalendarViewControl.CMD_SELECT_EVENT). */
const SELECT_EVENT = 'selectEvent';

const DAY = 24 * 60 * 60 * 1000;

let sent: Sent[] = [];

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  if (typeof globalThis.CSS === 'undefined') {
    globalThis.CSS = { escape: (value: string) => value } as unknown as typeof CSS;
  }
  // jsdom lays nothing out and knows no pointer capture.
  Element.prototype.scrollIntoView = () => {};
  Element.prototype.setPointerCapture = () => {};
  Element.prototype.releasePointerCapture = () => {};
  Element.prototype.hasPointerCapture = () => false;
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
  document.body.replaceChildren();
});

/** Mounts a calendar with an open and a locked event at noon and the same as whole-day events, on Wednesday. */
function mountCalendar(granularity: 'WEEK' | 'MONTH', editable = false): void {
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
  // The events lie in the first week of the month grid, which starts on a Sunday.
  const rangeStart = new Date(2026, 1, 1).getTime();
  const day = new Date(2026, 1, 4).getTime();
  const noon = new Date(2026, 1, 4, 12).getTime();
  const event = (id: string, allDay: boolean, locked: boolean) => ({
    id, allDay, title: id, start: allDay ? day : noon, end: allDay ? day + DAY : noon + 3600000,
    movable: editable, resizable: false, selected: false, ...(locked ? { locked: true } : {}),
  });
  const element = document.createElement('div');
  element.setAttribute(MOUNT_ATTRIBUTE, CALENDAR_ID);
  document.body.appendChild(element);
  act(() => mount(CALENDAR_ID, 'TLCalendar', {
    granularity, title: 'T', rangeStart, rangeEnd: rangeStart + (granularity === 'WEEK' ? 7 : 42) * DAY,
    anchor: day, now: day, firstDayOfWeek: 0, dayStartHour: 8, dayEndHour: 18, nonWorkingDays: [], locale: 'en',
    editable,
    events: [event('open', false, false), event('closed', false, true),
      event('open-day', true, false), event('closed-day', true, true)],
  }, 'w', '/ctx'));
}

/** The event with the given title. */
function eventOf(title: string): HTMLElement {
  const element = [...document.querySelectorAll<HTMLElement>('[role="option"]')]
    .find((option) => (option.querySelector('.tl-calendar__event-title') ?? option).textContent === title);
  expect(element, 'event ' + title).toBeTruthy();
  return element!;
}

const words = (element: HTMLElement) => (element.getAttribute('data-tl-state') ?? '').split(' ');

const eventIds = () => sent.filter((s) => s.command === SELECT_EVENT).map((s) => s.args.eventId);

describe.each(['WEEK', 'MONTH'] as const)('an event that cannot be selected, in the view %s', (granularity) => {
  it('announces no selection state', () => {
    mountCalendar(granularity);
    for (const [title, locked] of [['open', false], ['closed', true], ['open-day', false], ['closed-day', true]] as const) {
      expect(eventOf(title).getAttribute('aria-selected'), title).toBe(locked ? null : 'false');
      expect(words(eventOf(title)).includes('locked'), title).toBe(locked);
    }
  });

  it('ignores click, Enter and Space, which select any other event', async () => {
    mountCalendar(granularity);
    for (const title of ['closed', 'closed-day', 'open', 'open-day']) {
      act(() => {
        eventOf(title).click();
        for (const key of ['Enter', ' ']) {
          eventOf(title).dispatchEvent(new KeyboardEvent('keydown', { key, bubbles: true, cancelable: true }));
        }
      });
    }
    await vi.waitFor(() => expect(sent.length).toBeGreaterThanOrEqual(6));
    expect(eventIds()).toEqual(['open', 'open', 'open', 'open-day', 'open-day', 'open-day']);
  });

  it('says that it can be moved', () => {
    mountCalendar(granularity, true);
    expect(words(eventOf('closed')).includes('movable')).toBe(true);
    expect(words(eventOf('open')).includes('movable')).toBe(false);
  });
});

it('a press on a movable locked event of the time grid does not select it', async () => {
  mountCalendar('WEEK', true);
  for (const title of ['closed', 'open']) {
    act(() => {
      const at = { bubbles: true, cancelable: true, button: 0, pointerId: 1, isPrimary: true, clientX: 5, clientY: 5 };
      eventOf(title).dispatchEvent(new PointerEvent('pointerdown', at));
      (document.querySelector('.tl-calendar__columns') ?? window).dispatchEvent(new PointerEvent('pointerup', at));
    });
  }
  await vi.waitFor(() => expect(eventIds()).toEqual(['open']));
});
