import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
import React, { act, useState } from 'react';
import { createRoot } from 'react-dom/client';
import type { Root } from 'react-dom/client';

// The TopLogic drawing of the part TimeFields: which fields it has, and how typing and the arrows
// change the time.

vi.mock('../../bridge/sse-client', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../../bridge/sse-client')>()),
  connect: () => {},
  subscribe: () => {},
  unsubscribe: () => {},
}));

// The bridge first, as the page loads it, so that the modules it imports see the mocked SSE client.
import '../../bridge/tl-react-bridge';
import { registerPart } from 'tl-react-bridge';
import type { TimeFieldsPartProps, TimeOfDay } from 'tl-react-bridge';
import TextInputPart from '../form/TextInputPart';
import TimeFieldsPart from './TimeFieldsPart';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

const LABELS = { time: 'Time', hours: 'Hour', minutes: 'Minute', seconds: 'Second', period: 'AM/PM' };

let container: HTMLDivElement;
let root: Root;

/** The times reported, the last one being shown. */
let reported: TimeOfDay[];

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  registerPart('TextInput', TextInputPart);
});

beforeEach(() => {
  reported = [];
  container = document.createElement('div');
  document.body.appendChild(container);
  root = createRoot(container);
});

afterEach(() => {
  act(() => root.unmount());
  container.remove();
});

function time(hours: number, minutes: number, seconds = 0): TimeOfDay {
  return { hours, minutes, seconds };
}

/** Draws the fields with the given time; they show each time they report. */
function draw(initial: TimeOfDay | null, props: Partial<TimeFieldsPartProps> = {}): void {
  const Holder = () => {
    const [value, setValue] = useState(initial);
    const onChange = (next: TimeOfDay) => {
      reported.push(next);
      setValue(next);
    };
    return <TimeFieldsPart value={value} hourCycle="h23" locale="en-US" labels={LABELS} onChange={onChange} {...props} />;
  };
  act(() => root.render(<Holder />));
}

function fields(): HTMLInputElement[] {
  return Array.from(container.querySelectorAll<HTMLInputElement>('[role="spinbutton"]'));
}

function field(label: string): HTMLInputElement {
  return fields().find(element => element.getAttribute('aria-label') === label)!;
}

function shown(): string[] {
  return fields().map(element => element.value);
}

function halves(): HTMLElement[] {
  return Array.from(container.querySelectorAll<HTMLElement>('[role="radio"]'));
}

function chosenHalf(): string | undefined {
  return halves().find(element => element.getAttribute('aria-checked') === 'true')?.textContent ?? undefined;
}

function press(element: HTMLElement, key: string): void {
  act(() => {
    element.focus();
    element.dispatchEvent(new KeyboardEvent('keydown', { key, bubbles: true, cancelable: true }));
  });
}

/** Enters the given text in place of the one the field holds. */
function type(element: HTMLInputElement, text: string): void {
  act(() => {
    element.focus();
    Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value')!.set!.call(element, text);
    element.dispatchEvent(new Event('input', { bubbles: true }));
  });
}

describe('the fields of a time', () => {
  it('are a named group of named spin buttons', () => {
    draw(time(7, 5));

    const group = container.querySelector('[role="group"]')!;
    expect(group.getAttribute('aria-label')).toBe('Time');
    expect(shown()).toEqual(['07', '05']);
    expect(field('Hour').getAttribute('aria-valuenow')).toBe('7');
    expect(field('Hour').getAttribute('aria-valuemin')).toBe('0');
    expect(field('Hour').getAttribute('aria-valuemax')).toBe('23');
  });

  it('have a second only where it can be entered', () => {
    draw(time(14, 30, 15));
    expect(field('Second')).toBeUndefined();

    draw(time(14, 30, 15), { seconds: true });
    expect(field('Second').value).toBe('15');
  });

  it('have the half of the day only on a 12-hour clock', () => {
    draw(time(14, 30));
    expect(halves()).toHaveLength(0);

    draw(time(14, 30), { hourCycle: 'h12' });
    expect(halves().map(element => element.textContent)).toEqual(['AM', 'PM']);
    expect(chosenHalf()).toBe('PM');
    expect(shown()).toEqual(['2', '30']);
  });

  it('are empty without a time', () => {
    draw(null, { hourCycle: 'h12' });

    expect(shown()).toEqual(['', '']);
    expect(field('Hour').hasAttribute('aria-valuenow')).toBe(false);
    expect(chosenHalf()).toBeUndefined();
  });
});

describe('the arrows in a field', () => {
  it('go on at the other end of the range and leave the other numbers', () => {
    draw(time(23, 59, 59), { seconds: true });

    press(field('Hour'), 'ArrowUp');
    press(field('Minute'), 'ArrowUp');
    press(field('Second'), 'ArrowUp');
    expect(reported).toEqual([time(0, 59, 59), time(0, 0, 59), time(0, 0, 0)]);

    press(field('Hour'), 'ArrowDown');
    press(field('Minute'), 'ArrowDown');
    expect(reported.slice(3)).toEqual([time(23, 0, 0), time(23, 59, 0)]);
  });

  it('count from 1 to 12 on a 12-hour clock within the half of the day', () => {
    draw(time(23, 0), { hourCycle: 'h12' });
    const hour = field('Hour');

    press(hour, 'ArrowUp');
    expect([hour.value, chosenHalf()]).toEqual(['12', 'PM']);
    press(hour, 'ArrowUp');
    expect([hour.value, chosenHalf()]).toEqual(['1', 'PM']);
    press(hour, 'ArrowDown');

    expect(reported).toEqual([time(12, 0), time(13, 0), time(12, 0)]);
  });

  it('start an empty time at midnight', () => {
    draw(null);

    press(field('Minute'), 'ArrowDown');

    expect(reported).toEqual([time(0, 59)]);
  });
});

describe('typing in a field', () => {
  it('reports each number at once and keeps the text until the field is left', () => {
    draw(time(8, 30));
    const hour = field('Hour');

    type(hour, '1');
    expect(hour.value).toBe('1');
    type(hour, '14');
    expect(reported).toEqual([time(1, 30), time(14, 30)]);

    type(hour, '9');
    act(() => hour.blur());
    expect(hour.value).toBe('09');
  });

  it('does not accept what is no number of the field', () => {
    draw(time(8, 30));

    type(field('Hour'), '24');
    type(field('Minute'), '60');
    type(field('Minute'), 'x');

    expect(reported).toEqual([]);
    expect(shown()).toEqual(['08', '30']);
  });

  it('keeps the time while the field is empty, and shows it again when it is left', () => {
    draw(time(8, 30));
    const minute = field('Minute');

    type(minute, '');
    expect(minute.value).toBe('');
    act(() => minute.blur());

    expect(reported).toEqual([]);
    expect(minute.value).toBe('30');
  });

  it('reads 12 on a 12-hour clock as the first hour of the half of the day, and no 0', () => {
    draw(time(9, 0), { hourCycle: 'h12' });

    type(field('Hour'), '0');
    type(field('Hour'), '12');
    type(field('Hour'), '13');

    expect(reported).toEqual([time(0, 0)]);
  });
});

describe('the half of the day', () => {
  it('moves the hour by twelve, by a click and by the arrows', () => {
    draw(time(0, 15), { hourCycle: 'h12' });

    act(() => halves()[1].click());
    expect(chosenHalf()).toBe('PM');
    press(halves()[1], 'ArrowLeft');
    expect(document.activeElement).toBe(halves()[0]);
    act(() => halves()[0].click());

    expect(reported).toEqual([time(12, 15), time(0, 15)]);
  });
});
