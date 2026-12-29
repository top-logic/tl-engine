import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
import React, { act, useState } from 'react';
import { createRoot } from 'react-dom/client';
import type { Root } from 'react-dom/client';

// The TopLogic drawing of the part TimeBands: which bands it has, and how the pointer, the wheel and
// the keyboard choose a time on them.

vi.mock('../../bridge/sse-client', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../../bridge/sse-client')>()),
  connect: () => {},
  subscribe: () => {},
  unsubscribe: () => {},
}));

// The bridge first, as the page loads it, so that the modules it imports see the mocked SSE client.
import '../../bridge/tl-react-bridge';
import type { TimeBandsPartProps, TimeOfDay } from 'tl-react-bridge';
import TimeBandsPart, { SETTLE_MS } from './TimeBandsPart';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

const LABELS = { time: 'Time', hours: 'Hours', minutes: 'Minutes', seconds: 'Seconds', period: 'AM/PM' };

/** The height of an entry in the simulated layout. */
const ENTRY_HEIGHT = 20;

/** Where an endless band rests: the middle of its tape of 120 entries. */
const REST = 60 * ENTRY_HEIGHT;

let container: HTMLDivElement;
let root: Root;

/** The times reported, the last one being shown. */
let reported: TimeOfDay[];

/** Gives the drawn bands a time from outside. */
let give: (value: TimeOfDay | null) => void;

/** How the bands were asked to scroll. */
let scrolled: ScrollToOptions[];

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
});

beforeEach(() => {
  vi.useFakeTimers();
  reported = [];
  scrolled = [];
  // jsdom lays nothing out: the entries stand below each other in their order, and a scroll arrives at once.
  Object.defineProperty(HTMLElement.prototype, 'offsetTop', {
    configurable: true,
    get(this: HTMLElement) {
      return Number(this.style.order || Array.from(this.parentElement?.children ?? []).indexOf(this)) * ENTRY_HEIGHT;
    },
  });
  Element.prototype.scrollTo = function scrollTo(this: Element, options?: ScrollToOptions | number) {
    scrolled.push(options as ScrollToOptions);
    this.scrollTop = (options as ScrollToOptions).top!;
    this.dispatchEvent(new Event('scroll'));
  };
  container = document.createElement('div');
  document.body.appendChild(container);
  root = createRoot(container);
});

afterEach(() => {
  act(() => root.unmount());
  container.remove();
  Reflect.deleteProperty(HTMLElement.prototype, 'offsetTop');
  Reflect.deleteProperty(Element.prototype, 'scrollTo');
  vi.unstubAllGlobals();
  vi.useRealTimers();
});

function time(hours: number, minutes: number, seconds = 0): TimeOfDay {
  return { hours, minutes, seconds };
}

/** Draws the bands with the given time; they show each time they report. */
function draw(initial: TimeOfDay | null, props: Partial<TimeBandsPartProps> = {}): void {
  const Holder = () => {
    const [value, setValue] = useState(initial);
    give = setValue;
    const onChange = (next: TimeOfDay) => {
      reported.push(next);
      setValue(next);
    };
    return (
      <TimeBandsPart
        value={value}
        start={time(0, 0)}
        hourCycle="h23"
        locale="en-US"
        labels={LABELS}
        onChange={onChange}
        {...props}
      />
    );
  };
  act(() => root.render(<Holder />));
}

function bands(): HTMLElement[] {
  return Array.from(container.querySelectorAll<HTMLElement>('[role="listbox"]'));
}

function band(label: string): HTMLElement {
  return bands().find(element => element.getAttribute('aria-label') === label)!;
}

function entries(label: string): HTMLElement[] {
  return Array.from(band(label).querySelectorAll<HTMLElement>('[role="option"]'));
}

/** The texts of the entries the bands name as the one in their middle. */
function middle(): (string | null)[] {
  return bands().map(element => document.getElementById(element.getAttribute('aria-activedescendant')!)!.textContent);
}

/** The texts of the five entries the band shows, from top to bottom. */
function shown(label: string): (string | null)[] {
  const tape = Array.from(band(label).children) as HTMLElement[];
  tape.sort((one, other) => Number(one.style.order) - Number(other.style.order));
  const at = Math.round(band(label).scrollTop / ENTRY_HEIGHT);
  return [-2, -1, 0, 1, 2].map(offset => tape[at + offset]?.textContent ?? null);
}

/** The texts of the chosen entries. */
function chosen(): (string | null)[] {
  return Array.from(container.querySelectorAll('[aria-selected="true"]')).map(element => element.textContent);
}

/** Lets the bands come to rest. */
function rest(): void {
  act(() => {
    vi.advanceTimersByTime(3 * SETTLE_MS);
  });
}

function press(label: string, ...keys: string[]): void {
  for (const key of keys) {
    act(() => {
      band(label).dispatchEvent(new KeyboardEvent('keydown', { key, bubbles: true, cancelable: true }));
    });
  }
}

/** Turns the wheel over the band; answers whether the page is kept from scrolling. */
function wheel(label: string, deltaY: number, init: WheelEventInit = {}): boolean {
  const event = new WheelEvent('wheel', { deltaY, bubbles: true, cancelable: true, ...init });
  act(() => {
    band(label).dispatchEvent(event);
  });
  return event.defaultPrevented;
}

/** Scrolls the band to the given position as the browser does under a finger. */
function scroll(label: string, top: number): void {
  act(() => {
    band(label).scrollTop = top;
    band(label).dispatchEvent(new Event('scroll'));
  });
}

function touch(label: string, type: 'touchstart' | 'touchend'): void {
  act(() => {
    band(label).dispatchEvent(new Event(type, { bubbles: true }));
  });
}

describe('the bands of a time', () => {
  it('are a named group of named list boxes, each naming the entry in its middle', () => {
    draw(time(7, 5));

    expect(container.querySelector('[role="group"]')!.getAttribute('aria-label')).toBe('Time');
    expect(bands().map(element => element.getAttribute('aria-label'))).toEqual(['Hours', 'Minutes']);
    expect(bands().every(element => element.tabIndex === 0)).toBe(true);
    expect(entries('Hours').map(element => element.textContent)).toEqual(
      Array.from({ length: 24 }, (_, hour) => String(hour).padStart(2, '0')));
    expect(entries('Minutes')).toHaveLength(60);
    expect(middle()).toEqual(['07', '05']);
    // The base styles draw the focus ring of a band on its entry marked as the cursor.
    expect(Array.from(container.querySelectorAll('[data-tl-state~="cursor"]')).map(element => element.textContent)).toEqual(['07', '05']);
    expect(chosen()).toEqual(['07', '05']);
    expect(band('Hours').scrollTop).toBe(REST);
    expect(shown('Hours')).toEqual(['05', '06', '07', '08', '09']);
  });

  it('repeat their entries on an endless tape, the repetitions being no options', () => {
    draw(time(0, 0));

    expect(band('Minutes').children).toHaveLength(120);
    expect(band('Hours').children).toHaveLength(120);
    expect(band('Minutes').querySelectorAll('[aria-hidden="true"]')).toHaveLength(60);
    expect(shown('Hours')).toEqual(['22', '23', '00', '01', '02']);
    expect(shown('Minutes')).toEqual(['58', '59', '00', '01', '02']);
  });

  it('have seconds only where they can be chosen', () => {
    draw(time(14, 30, 15));
    expect(band('Seconds')).toBeUndefined();

    act(() => root.unmount());
    root = createRoot(container);
    draw(time(14, 30, 15), { seconds: true });
    expect(middle()).toEqual(['14', '30', '15']);
    press('Seconds', 'ArrowDown');
    rest();
    expect(reported).toEqual([time(14, 30, 16)]);
  });

  it('stand at the start without a time, choosing nothing', () => {
    draw(null, { start: time(9, 0) });
    rest();

    expect(middle()).toEqual(['09', '00']);
    expect(band('Hours').scrollTop).toBe(REST);
    expect(chosen()).toEqual([]);
    expect(container.querySelector('.tl-time-bands')!.getAttribute('data-tl-state')).toBe('empty');
    expect(reported).toEqual([]);
  });
});

describe('a click', () => {
  it('chooses a visible entry at once', () => {
    draw(time(14, 30));
    act(() => entries('Hours')[16].click());

    expect(reported).toEqual([time(16, 30)]);
    expect(shown('Hours')).toEqual(['14', '15', '16', '17', '18']);
    rest();
    expect(reported).toHaveLength(1);
    expect(band('Hours').scrollTop).toBe(REST);
  });

  it('chooses the entry in the middle where none is chosen', () => {
    draw(null, { start: time(9, 0) });
    act(() => entries('Hours')[9].click());

    expect(reported).toEqual([time(9, 0)]);
    expect(chosen()).toEqual(['09', '00']);
  });
});

describe('the wheel', () => {
  it('moves one entry for a notch and reports only the one the band comes to rest on', () => {
    draw(time(14, 30));

    expect(wheel('Minutes', 120)).toBe(true);
    wheel('Minutes', 120);
    wheel('Minutes', 3, { deltaMode: WheelEvent.DOM_DELTA_LINE });
    expect(middle()).toEqual(['14', '33']);
    expect(reported).toEqual([]);

    rest();
    expect(reported).toEqual([time(14, 33)]);
  });

  it('follows the small steps of a touchpad and comes to rest on the nearest entry', () => {
    draw(time(14, 30));

    for (let turn = 0; turn < 4; turn++) {
      wheel('Hours', -8);
    }
    expect(band('Hours').scrollTop).toBe(REST - 32);
    act(() => band('Hours').dispatchEvent(new Event('scroll')) as unknown as void);
    rest();

    expect(band('Hours').scrollTop).toBe(REST);
    expect(shown('Hours')).toEqual(['10', '11', '12', '13', '14']);
    expect(reported).toEqual([time(12, 30)]);
  });

  it('goes on from the entry the band is on its way to, not from where the band is', () => {
    // A scroll that takes its time: the band stays where it is while it is asked to move.
    Element.prototype.scrollTo = function scrollTo(this: Element, options?: ScrollToOptions | number) {
      scrolled.push(options as ScrollToOptions);
    };
    draw(time(14, 30));

    wheel('Minutes', 120);
    expect(shown('Minutes')[2]).toBe('30');
    wheel('Minutes', 120);
    // The second notch starts where the first one led to.
    expect(shown('Minutes')[2]).toBe('31');
    expect(middle()).toEqual(['14', '32']);

    // A small step in between loses none of the notches.
    wheel('Minutes', 8);
    expect(shown('Minutes')[2]).toBe('32');
    expect(band('Minutes').scrollTop % ENTRY_HEIGHT).toBe(8);
    act(() => band('Minutes').dispatchEvent(new Event('scroll')) as unknown as void);
    expect(middle()).toEqual(['14', '32']);

    rest();
    expect(reported).toEqual([time(14, 32)]);
  });

  it('goes on behind the last entry with the first one, and leaves zooming to the browser', () => {
    draw(time(23, 59));

    expect(wheel('Hours', 120)).toBe(true);
    expect(wheel('Hours', -120, { ctrlKey: true })).toBe(false);
    rest();
    expect(shown('Hours')).toEqual(['22', '23', '00', '01', '02']);
    // The hour stays as it is when the minutes pass the full hour.
    wheel('Minutes', 120);
    wheel('Minutes', 120);
    rest();
    wheel('Minutes', -120);
    wheel('Minutes', -120);
    wheel('Minutes', -120);
    rest();

    expect(shown('Minutes')).toEqual(['56', '57', '58', '59', '00']);
    expect(reported).toEqual([time(0, 59), time(0, 1), time(0, 58)]);
  });

  it('turns an endless band as far as the user likes', () => {
    draw(time(14, 30));

    // More notches than the tape has entries.
    for (let notch = 0; notch < 128; notch++) {
      wheel('Hours', 120);
    }
    rest();

    expect(shown('Hours')).toEqual(['20', '21', '22', '23', '00']);
    expect(band('Hours').scrollTop).toBe(REST);
    expect(reported).toEqual([time(22, 30)]);
  });

  it('stops at the ends of the band of the halves of the day', () => {
    draw(time(14, 30), { hourCycle: 'h12' });

    expect(wheel('AM/PM', 120)).toBe(true);
    rest();
    expect(middle()).toEqual(['2', '30', 'PM']);
    expect(shown('AM/PM')).toEqual([null, 'AM', 'PM', null, null]);
    expect(reported).toEqual([]);
  });
});

describe('a finger', () => {
  it('chooses once it has left the band and the band stands still', () => {
    draw(time(14, 30));

    touch('Hours', 'touchstart');
    expect(band('Hours').getAttribute('data-tl-state')).toBe('touched');
    scroll('Hours', REST + ENTRY_HEIGHT);
    scroll('Hours', REST + 3 * ENTRY_HEIGHT + 4);
    rest();
    expect(reported).toEqual([]);

    touch('Hours', 'touchend');
    scroll('Hours', REST + 4 * ENTRY_HEIGHT + 2);
    rest();
    expect(reported).toEqual([time(18, 30)]);
    expect(band('Hours').scrollTop).toBe(REST);
    expect(shown('Hours')).toEqual(['16', '17', '18', '19', '20']);
    expect(band('Hours').hasAttribute('data-tl-state')).toBe(false);
  });

  it('rolls an endless band on over the end of its tape', () => {
    draw(time(14, 30));

    touch('Minutes', 'touchstart');
    for (let entry = 1; entry <= 150; entry++) {
      // The tape is turned under the finger: the band is scrolled back by as much as it is turned.
      scroll('Minutes', band('Minutes').scrollTop + ENTRY_HEIGHT);
    }
    touch('Minutes', 'touchend');
    rest();

    expect(shown('Minutes')).toEqual(['58', '59', '00', '01', '02']);
    expect(reported).toEqual([time(14, 0)]);
  });

  it('touching the band without moving it chooses nothing', () => {
    draw(null);
    touch('Hours', 'touchstart');
    touch('Hours', 'touchend');
    rest();

    expect(reported).toEqual([]);
  });
});

describe('a drag with the mouse', () => {
  beforeEach(() => {
    HTMLElement.prototype.setPointerCapture = () => {};
    HTMLElement.prototype.hasPointerCapture = () => false;
  });

  function pointer(element: Element, type: string, clientY: number): void {
    const event = new MouseEvent(type, { bubbles: true, cancelable: true, clientY, button: 0 });
    Object.defineProperties(event, { pointerId: { value: 1 }, pointerType: { value: 'mouse' } });
    act(() => {
      element.dispatchEvent(event);
    });
  }

  it('moves the band along and chooses on the release, not the entry under the pointer', () => {
    draw(time(14, 30));
    const pressed = entries('Hours')[14];

    pointer(pressed, 'pointerdown', 100);
    pointer(pressed, 'pointermove', 100 - 2 * ENTRY_HEIGHT - 3);
    act(() => {
      band('Hours').dispatchEvent(new Event('scroll'));
    });
    expect(band('Hours').scrollTop).toBe(REST + 2 * ENTRY_HEIGHT + 3);
    rest();
    expect(reported).toEqual([]);

    pointer(pressed, 'pointerup', 57);
    act(() => pressed.click());
    rest();
    expect(reported).toEqual([time(16, 30)]);
    expect(band('Hours').scrollTop).toBe(REST);
  });

  it('that stays on its entry is a click', () => {
    draw(time(14, 30));
    const pressed = entries('Hours')[13];
    pointer(pressed, 'pointerdown', 100);
    pointer(pressed, 'pointermove', 104);
    pointer(pressed, 'pointerup', 104);
    act(() => pressed.click());

    expect(reported).toEqual([time(13, 30)]);
  });
});

describe('the keyboard', () => {
  it('moves by one, by a page and to the first and the last entry, and reports where the band comes to rest', () => {
    draw(time(14, 30));

    press('Minutes', 'ArrowDown', 'ArrowDown', 'ArrowUp');
    expect(middle()).toEqual(['14', '31']);
    expect(reported).toEqual([]);
    rest();
    press('Minutes', 'PageDown');
    rest();
    press('Minutes', 'PageUp');
    rest();
    press('Minutes', 'End');
    rest();
    press('Minutes', 'ArrowDown');
    rest();
    press('Minutes', 'PageUp');
    rest();
    press('Minutes', 'Home');
    rest();

    expect(reported.map(({ minutes }) => minutes)).toEqual([31, 41, 31, 59, 0, 50, 0]);
    expect(reported.every(({ hours }) => hours === 14)).toBe(true);
  });

  it('chooses the entry in the middle with Space and Enter', () => {
    draw(null, { start: time(9, 0) });
    press('Hours', ' ');
    expect(reported).toEqual([time(9, 0)]);

    press('Minutes', 'ArrowDown', 'Enter');
    expect(reported).toEqual([time(9, 0), time(9, 1)]);
    rest();
    expect(reported).toHaveLength(2);
  });

  it('chooses what the band is moving to when it is left or closed', () => {
    draw(time(14, 30));
    act(() => band('Hours').focus());
    press('Hours', 'ArrowDown');
    act(() => band('Minutes').focus());
    expect(reported).toEqual([time(15, 30)]);

    press('Minutes', 'ArrowDown');
    act(() => root.render(null));
    expect(reported).toEqual([time(15, 30), time(15, 31)]);
  });

  it('keeps the choice of one band while another still moves', () => {
    draw(time(14, 30));
    press('Hours', 'ArrowDown');
    press('Minutes', 'ArrowDown');
    rest();

    expect(reported[reported.length - 1]).toEqual(time(15, 31));
    expect(middle()).toEqual(['15', '31']);
  });
});

describe('a 12-hour clock', () => {
  it('starts each half of the day with 12 and has a band for the halves', () => {
    draw(time(0, 15), { hourCycle: 'h12' });

    expect(entries('Hours').map(element => element.textContent)).toEqual(
      ['12', '1', '2', '3', '4', '5', '6', '7', '8', '9', '10', '11']);
    expect(entries('AM/PM').map(element => element.textContent)).toEqual(['AM', 'PM']);
    expect(shown('Hours')).toEqual(['10', '11', '12', '1', '2']);
    expect(middle()).toEqual(['12', '15', 'AM']);

    act(() => entries('AM/PM')[1].click());
    act(() => entries('Hours')[2].click());
    press('AM/PM', 'ArrowUp');
    rest();
    expect(reported).toEqual([time(12, 15), time(14, 15), time(2, 15)]);
  });
});

describe('a time from outside', () => {
  it('moves the bands without a report, also one that is moving', () => {
    draw(time(14, 30));
    press('Hours', 'ArrowDown');
    act(() => give(time(8, 45)));
    rest();

    expect(middle()).toEqual(['08', '45']);
    expect(band('Hours').scrollTop).toBe(REST);
    expect(scrolled.every(({ behavior }) => behavior === 'smooth')).toBe(true);
    expect(reported).toEqual([]);

    act(() => give(null));
    rest();
    expect(middle()).toEqual(['00', '00']);
    expect(chosen()).toEqual([]);
    expect(reported).toEqual([]);
  });

  it('stays chosen when something else scrolls a band', () => {
    draw(time(14, 30));
    rest();
    scroll('Hours', REST + 3 * ENTRY_HEIGHT);
    rest();

    expect(middle()).toEqual(['14', '30']);
    expect(band('Hours').scrollTop).toBe(REST);
    expect(reported).toEqual([]);
  });
});

it('does not animate where the user asks for reduced motion', () => {
  vi.stubGlobal('matchMedia', (query: string) => ({ matches: query.includes('prefers-reduced-motion') }));
  draw(time(14, 30));
  press('Hours', 'ArrowDown');
  rest();

  expect(scrolled).toEqual([]);
  expect(band('Hours').scrollTop).toBe(REST);
  expect(reported).toEqual([time(15, 30)]);
});
