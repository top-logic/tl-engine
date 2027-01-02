import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
import React, { act, useState } from 'react';
import { createRoot } from 'react-dom/client';
import type { Root } from 'react-dom/client';

// The TopLogic drawing of the part MonthGrid: the names and the order of its days, their states, and
// the keyboard within the month and into the neighboring ones.

vi.mock('../../bridge/sse-client', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../../bridge/sse-client')>()),
  connect: () => {},
  subscribe: () => {},
  unsubscribe: () => {},
}));

// The bridge first, as the page loads it, so that the modules it imports see the mocked SSE client.
import '../../bridge/tl-react-bridge';
import { registerPart } from 'tl-react-bridge';
import type { MonthGridPartProps } from 'tl-react-bridge';
import ButtonPart from '../button/ButtonPart';
import MonthGridPart from './MonthGridPart';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

const MONDAY = 1;
const SUNDAY = 0;

/** The month June 2026, whose first day is a Monday. */
const JUNE = new Date(2026, 5, 1).getTime();

/** The current day of the tests. */
const TODAY = new Date(2026, 5, 10, 15, 30).getTime();

function day(year: number, month: number, date: number): number {
  return new Date(year, month - 1, date).getTime();
}

let container: HTMLDivElement;
let root: Root;

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  registerPart('Button', ButtonPart);
});

beforeEach(() => {
  container = document.createElement('div');
  document.body.appendChild(container);
  root = createRoot(container);
  // jsdom lays nothing out: the days lie in rows of seven, as the style places them.
  vi.spyOn(HTMLElement.prototype, 'getBoundingClientRect').mockImplementation(function (this: HTMLElement) {
    const index = days().indexOf(this);
    return index < 0 ? new DOMRect() : new DOMRect((index % 7) * 30, Math.floor(index / 7) * 30, 24, 24);
  });
});

afterEach(() => {
  act(() => root.unmount());
  container.remove();
  vi.restoreAllMocks();
});

const PROPS: MonthGridPartProps = {
  month: JUNE, locale: 'de-DE', firstDayOfWeek: MONDAY, today: TODAY, onSelectDay: () => {},
};

function draw(props: Partial<MonthGridPartProps> = {}): void {
  act(() => root.render(<MonthGridPart {...PROPS} {...props} />));
}

/** Draws a grid that shows the months it asks for. */
function drawPaging(props: Partial<MonthGridPartProps> = {}): void {
  const Paging = () => {
    const [month, setMonth] = useState(JUNE);
    return (
      <MonthGridPart {...PROPS} month={month} onShowMonth={setMonth} previousLabel="Zurück" nextLabel="Weiter" {...props} />
    );
  };
  act(() => root.render(<Paging />));
}

function grid(): HTMLElement {
  return container.querySelector<HTMLElement>('[role="group"]')!;
}

function days(): HTMLElement[] {
  return Array.from(container.querySelectorAll<HTMLElement>('.tl-calendar__mini-day'));
}

function weekdays(): string[] {
  return Array.from(container.querySelectorAll('.tl-calendar__mini-weekday'), element => element.textContent!);
}

function dayNamed(name: string): HTMLElement {
  return days().find(element => element.getAttribute('aria-label') === name)!;
}

function button(name: string): HTMLElement {
  return container.querySelector<HTMLElement>(`button[aria-label="${name}"]`)!;
}

function tabStops(): (string | null)[] {
  return days().filter(element => element.tabIndex === 0).map(element => element.getAttribute('aria-label'));
}

function focusedName(): string | null {
  return document.activeElement!.getAttribute('aria-label');
}

function focus(name: string): void {
  act(() => dayNamed(name).focus());
}

function press(key: string): void {
  act(() => {
    document.activeElement!.dispatchEvent(new KeyboardEvent('keydown', { key, bubbles: true, cancelable: true }));
  });
}

describe('the days of a month', () => {
  it('start each week with the given day', () => {
    draw({ firstDayOfWeek: MONDAY });
    expect(weekdays()).toEqual(['M', 'D', 'M', 'D', 'F', 'S', 'S']);
    expect(days()[0].getAttribute('aria-label')).toBe('Montag, 1. Juni 2026');

    draw({ firstDayOfWeek: SUNDAY });
    expect(weekdays()).toEqual(['S', 'M', 'D', 'M', 'D', 'F', 'S']);
    expect(days()[0].getAttribute('aria-label')).toBe('Sonntag, 31. Mai 2026');
    expect(days()[0].getAttribute('data-tl-state')).toBe('other');
  });

  it('are named in the given language', () => {
    draw({ locale: 'de-DE' });
    expect(grid().getAttribute('aria-label')).toBe('Juni 2026');

    draw({ locale: 'en-US' });
    expect(grid().getAttribute('aria-label')).toBe('June 2026');
    expect(days()[0].getAttribute('aria-label')).toBe('Monday, June 1, 2026');
  });

  it('show today and marks, and no selection where there is none', () => {
    draw({ markedDays: new Set([day(2026, 6, 10)]) });

    const today = dayNamed('Mittwoch, 10. Juni 2026');
    expect(today.getAttribute('aria-current')).toBe('date');
    expect(today.getAttribute('data-tl-state')).toBe('event');
    expect(dayNamed('Samstag, 13. Juni 2026').hasAttribute('data-tl-state')).toBe(false);
    expect(days().some(element => element.hasAttribute('aria-pressed'))).toBe(false);
    expect(tabStops()).toEqual(['Mittwoch, 10. Juni 2026']);
  });

  it('mark the selected day, which is the tab stop', () => {
    draw({ selectedDay: new Date(2026, 5, 17, 14, 30).getTime() });

    const pressed = days().filter(element => element.getAttribute('aria-pressed') === 'true');
    expect(pressed.map(element => element.getAttribute('aria-label'))).toEqual(['Mittwoch, 17. Juni 2026']);
    expect(days()[0].getAttribute('aria-pressed')).toBe('false');
    expect(tabStops()).toEqual(['Mittwoch, 17. Juni 2026']);
  });

  it('have the first of the month as tab stop in a month without today and selection', () => {
    draw({ month: day(2026, 9, 15), selectedDay: null });

    expect(tabStops()).toEqual(['Dienstag, 1. September 2026']);
  });

  it('report the start of the day picked', () => {
    const onSelectDay = vi.fn();
    draw({ onSelectDay });

    act(() => dayNamed('Mittwoch, 17. Juni 2026').click());

    expect(onSelectDay.mock.calls).toEqual([[day(2026, 6, 17)]]);
  });
});

describe('the keyboard in a month', () => {
  it('moves by a day and by a week', () => {
    draw();
    focus('Mittwoch, 10. Juni 2026');

    press('ArrowRight');
    expect(focusedName()).toBe('Donnerstag, 11. Juni 2026');
    press('ArrowDown');
    expect(focusedName()).toBe('Donnerstag, 18. Juni 2026');
    press('ArrowLeft');
    expect(focusedName()).toBe('Mittwoch, 17. Juni 2026');
    press('ArrowUp');
    expect(focusedName()).toBe('Mittwoch, 10. Juni 2026');
    expect(tabStops()).toEqual(['Mittwoch, 10. Juni 2026']);
  });

  it('moves to the first and the last day of the week with Home and End', () => {
    draw({ month: day(2026, 4, 1) });
    focus('Mittwoch, 15. April 2026');

    press('Home');
    expect(focusedName()).toBe('Montag, 13. April 2026');
    press('Home');
    expect(focusedName()).toBe('Montag, 13. April 2026');
    press('End');
    expect(focusedName()).toBe('Sonntag, 19. April 2026');
    expect(tabStops()).toEqual(['Sonntag, 19. April 2026']);
  });

  it('starts the week of Home and End with the given day', () => {
    draw({ month: day(2026, 4, 1), firstDayOfWeek: SUNDAY });
    focus('Mittwoch, 15. April 2026');

    press('Home');
    expect(focusedName()).toBe('Sonntag, 12. April 2026');
    press('End');
    expect(focusedName()).toBe('Samstag, 18. April 2026');
  });

  it('leaves Enter to the button of the day, which picks it', () => {
    draw();
    focus('Mittwoch, 10. Juni 2026');

    const enter = new KeyboardEvent('keydown', { key: 'Enter', bubbles: true, cancelable: true });
    act(() => { document.activeElement!.dispatchEvent(enter); });

    // The browser presses a focused button on Enter unless the key is consumed; jsdom does not.
    expect(document.activeElement!.tagName).toBe('BUTTON');
    expect(enter.defaultPrevented).toBe(false);
  });

  it('stays within a month that does not page', () => {
    draw();
    focus('Montag, 1. Juni 2026');

    press('ArrowLeft');
    press('ArrowUp');
    press('PageUp');

    expect(focusedName()).toBe('Montag, 1. Juni 2026');
    expect(grid().getAttribute('aria-label')).toBe('Juni 2026');
  });
});

describe('a grid showing other months', () => {
  it('names the month with its year between the buttons to its neighbors', () => {
    drawPaging();
    const name = () => container.querySelector('.tl-calendar__mini-name')!.textContent;
    expect(name()).toBe('Juni 2026');

    act(() => button('Weiter').click());
    expect(name()).toBe('Juli 2026');
    expect(grid().getAttribute('aria-label')).toBe('Juli 2026');

    act(() => button('Zurück').click());
    act(() => button('Zurück').click());
    expect(name()).toBe('Mai 2026');
  });

  it('follows an arrow leading beyond the days shown', () => {
    drawPaging();
    focus('Montag, 1. Juni 2026');

    press('ArrowLeft');
    expect(grid().getAttribute('aria-label')).toBe('Mai 2026');
    expect(focusedName()).toBe('Sonntag, 31. Mai 2026');
    expect(tabStops()).toEqual(['Sonntag, 31. Mai 2026']);

    press('ArrowRight');
    expect(focusedName()).toBe('Montag, 1. Juni 2026');
  });

  it('follows Home and End into the days shown of the neighboring month', () => {
    drawPaging();
    act(() => button('Zurück').click());
    act(() => button('Zurück').click());
    expect(grid().getAttribute('aria-label')).toBe('April 2026');
    focus('Mittwoch, 1. April 2026');

    press('Home');
    expect(focusedName()).toBe('Montag, 30. März 2026');
    focus('Donnerstag, 30. April 2026');
    press('End');
    expect(focusedName()).toBe('Sonntag, 3. Mai 2026');
    expect(grid().getAttribute('aria-label')).toBe('April 2026');
  });

  it('moves by a month with PageUp and PageDown, to the last day of a shorter month', () => {
    drawPaging({});
    focus('Dienstag, 30. Juni 2026');

    press('PageDown');
    expect(focusedName()).toBe('Donnerstag, 30. Juli 2026');

    press('ArrowRight');
    press('PageUp');
    expect(grid().getAttribute('aria-label')).toBe('Juni 2026');
    expect(focusedName()).toBe('Dienstag, 30. Juni 2026');
  });

  it('moves by a month from a day of the neighboring month into the month shown', () => {
    drawPaging();
    focus('Mittwoch, 1. Juli 2026');

    press('PageUp');

    expect(grid().getAttribute('aria-label')).toBe('Juni 2026');
    expect(focusedName()).toBe('Montag, 1. Juni 2026');
  });
});

// In Paraguay, summer time started on 1 October 2017 at midnight.
it('marks and reports the days of a month whose first day has no midnight', () => {
  vi.stubEnv('TZ', 'America/Asuncion');
  try {
    const first = day(2017, 10, 1);
    expect(new Date(first).getHours()).toBe(1);
    const second = day(2017, 10, 2);
    const onSelectDay = vi.fn();
    draw({ month: first, today: first, markedDays: new Set([first, second]), onSelectDay });
    const marked = days().filter(e => (e.getAttribute('data-tl-state') ?? '').split(' ').includes('event'));
    expect(marked.map(e => e.textContent)).toEqual(['1', '2']);
    act(() => marked[1].click());
    expect(onSelectDay).toHaveBeenCalledWith(second);
  } finally {
    vi.unstubAllEnvs();
  }
});
