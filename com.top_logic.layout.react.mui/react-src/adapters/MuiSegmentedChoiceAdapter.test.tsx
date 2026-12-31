// The wire contract of TLSegmentedChoice, checked against the MUI adapter.

import { describe, it, expect, vi, afterEach, beforeAll, afterAll, beforeEach } from 'vitest';
import { screen, cleanup, act } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { CMD_VALUE_CHANGED, OPTION_TOOLTIP_PREFIX, TOOLTIP_ATTR, fieldLabel, replacePart } from 'tl-react-bridge';
import MuiSegmentedChoiceAdapter from './MuiSegmentedChoiceAdapter';
import { CONTROL_ID, mountAdapter, patchState, settle, styleRules } from './wire-test-support';
import type { MountOptions } from './wire-test-support';
import MuiChipAdapter from './MuiChipAdapter';
import MuiFieldValueAdapter from './MuiFieldValueAdapter';

// The options with a color role and the chosen values of a field that is not editable.
replacePart('Chip', MuiChipAdapter);
replacePart('FieldValue', MuiFieldValueAdapter);

/** Argument of {@link CMD_VALUE_CHANGED}: the values of the chosen options. */
const ARG_VALUE = 'value';

/** The ID of the form field around the bar. */
const FIELD_ID = 'f1';

const ALPHA = { value: 'a', label: 'Alpha' };
const BETA = { value: 'b', label: 'Beta' };
const OPTIONS = [ALPHA, BETA];

function mountSegmented(state: Record<string, unknown>, options?: MountOptions) {
  return mountAdapter(MuiSegmentedChoiceAdapter, { options: OPTIONS, display: 'segmented', ...state }, options);
}

function changedTo(...values: string[]) {
  return [CMD_VALUE_CHANGED, { [ARG_VALUE]: values }];
}

/** The segment of the given option: a radio in a field choosing one, a toggle in one choosing several. */
function segment(name: string) {
  return screen.queryByRole('radio', { name }) ?? screen.getByRole('button', { name });
}

/** The element around the segments. */
function bar() {
  return document.getElementById(CONTROL_ID)!;
}

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
});

describe('TLSegmentedChoice as MUI ToggleButtonGroup', () => {
  it('renders a checked radio for the chosen option, in a labelled radio group', () => {
    mountSegmented({ value: [BETA] }, { fieldLabel: fieldLabel(FIELD_ID, CONTROL_ID, vi.fn()) });

    const group = screen.getByRole('radiogroup');
    expect(group.id).toBe(CONTROL_ID);
    expect(group.classList).toContain('MuiToggleButtonGroup-root');
    expect(group.getAttribute('aria-labelledby')).toBe(FIELD_ID + '-label');
    expect(segment('Beta').getAttribute('aria-checked')).toBe('true');
    expect(segment('Alpha').getAttribute('aria-checked')).toBe('false');
    expect(segment('Beta').hasAttribute('aria-pressed')).toBe(false);
  });

  it('offers the explanation of every option as tooltip of its segment', () => {
    mountSegmented({ value: [] });

    expect(segment('Alpha').getAttribute(TOOLTIP_ATTR)).toBe(`key:${OPTION_TOOLTIP_PREFIX}a`);
    expect(segment('Beta').getAttribute(TOOLTIP_ATTR)).toBe(`key:${OPTION_TOOLTIP_PREFIX}b`);
  });

  it('chooses one option, and clears it on a second press of a field that is not mandatory', async () => {
    const sent = mountSegmented({ value: [] });

    await userEvent.click(segment('Alpha'));
    await userEvent.click(segment('Alpha'));
    await settle();

    expect(sent.mock.calls).toEqual([changedTo('a'), changedTo()]);
  });

  it('toggles the options of a multi-valued field', async () => {
    const sent = mountSegmented({ value: [ALPHA], multiSelect: true });

    await userEvent.click(segment('Beta'));
    await settle();

    expect(sent.mock.calls).toEqual([changedTo('a', 'b')]);
  });

  it('is pressed from the keyboard', async () => {
    const sent = mountSegmented({ value: [] });

    await userEvent.tab();
    expect(document.activeElement).toBe(segment('Alpha'));
    await userEvent.keyboard(' ');
    await settle();

    expect(sent.mock.calls).toEqual([changedTo('a')]);
  });

  it('is one tab stop whose arrow keys move the choice, where it takes one option', async () => {
    const sent = mountSegmented({ value: [ALPHA] });

    expect([segment('Alpha').tabIndex, segment('Beta').tabIndex]).toEqual([0, -1]);
    await userEvent.tab();
    await userEvent.keyboard('{ArrowRight}');
    await settle();
    expect(document.activeElement).toBe(segment('Beta'));
    await userEvent.keyboard('{ArrowRight}');
    await settle();

    expect(document.activeElement).toBe(segment('Alpha'));
    expect(sent.mock.calls).toEqual([changedTo('b'), changedTo('a')]);
  });

  it('has a tab stop per toggle where it takes several options, the arrow keys changing no value', async () => {
    const sent = mountSegmented({ value: [ALPHA], multiSelect: true });

    expect([segment('Alpha').tabIndex, segment('Beta').tabIndex]).toEqual([0, 0]);
    await userEvent.tab();
    await userEvent.keyboard('{ArrowRight}');
    await settle();

    expect(sent).not.toHaveBeenCalled();
  });

  it('shows the chosen values while read-only', () => {
    mountSegmented({ value: [ALPHA], editable: false });

    expect(screen.queryByRole('radiogroup')).toBeNull();
    expect(document.getElementById(CONTROL_ID)!.textContent).toBe('Alpha');
  });

  it('sends nothing while disabled', async () => {
    const sent = mountSegmented({ value: [], editable: false, disabled: true });

    await userEvent.setup({ pointerEventsCheck: 0 }).click(segment('Alpha'));
    await settle();

    expect(sent).not.toHaveBeenCalled();
  });
});

/** Two options below "Greek", one below "Latin", one belonging to no group. */
const GROUPS = [{ label: 'Greek' }, { label: 'Latin' }, {}];
const GROUPED = [
  { ...ALPHA, group: 0 }, { ...BETA, group: 0 }, { value: 'l', label: 'Lambda', group: 1 },
  { value: 'x', label: 'Other', group: 2 },
];

describe('TLSegmentedChoice with grouped options as MUI ToggleButtonGroups', () => {
  it('shows a bar per group below its heading, the group named by the heading', () => {
    mountSegmented({ options: GROUPED, groups: GROUPS, value: [GROUPED[2]], multiSelect: true });

    expect(bar().getAttribute('role')).toBe('group');
    const texts = (name: string) => Array.from(screen.getByRole('group', { name }).querySelectorAll('button'))
      .map(button => button.textContent);
    expect(texts('Greek')).toEqual(['Alpha', 'Beta']);
    expect(texts('Latin')).toEqual(['Lambda']);
    expect(document.querySelectorAll('.MuiToggleButtonGroup-root')).toHaveLength(3);
    expect(Array.from(bar().querySelectorAll('.tl-option-groups__label')).map(e => e.textContent))
      .toEqual(['Greek', 'Latin']);
    expect(segment('Lambda').getAttribute('aria-pressed')).toBe('true');
  });

  it('is one radio group across all bars: one tab stop, the arrow keys lead into the next group', async () => {
    const sent = mountSegmented({ options: GROUPED, groups: GROUPS, value: [GROUPED[1]] });

    expect(screen.getAllByRole('radiogroup')).toEqual([bar()]);
    expect(screen.getAllByRole('radio').map(radio => radio.tabIndex)).toEqual([-1, 0, -1, -1]);
    await userEvent.tab();
    await userEvent.keyboard('{ArrowRight}');
    await settle();

    expect(document.activeElement).toBe(segment('Lambda'));
    expect(sent.mock.calls).toEqual([changedTo('l')]);
  });

  it('shows the chosen values group by group while read-only', () => {
    mountSegmented({ options: [], groups: GROUPS, value: [GROUPED[0], GROUPED[2]], multiSelect: true, editable: false });

    expect(Array.from(bar().querySelectorAll('.tl-select__values-heading')).map(e => e.textContent))
      .toEqual(['Greek: ', 'Latin: ']);
  });
});

/** The options of a bar wider than its frame. */
const MANY = ['a', 'b', 'c', 'd', 'e'].map(value => ({ value, label: 'Option ' + value }));

/**
 * A layout for jsdom, which has none: the group shows 200px of its segments, each segment is
 * {@link SEGMENT_WIDTH} wide, side by side from the start of the group. This is the group on a
 * touch-only device, where the segments do not shrink and the group scrolls.
 */
const SEGMENT_WIDTH = 100;
const GROUP_WIDTH = 200;

describe('TLSegmentedChoice as MUI ToggleButtonGroup wider than its frame', () => {
  const offsets = new WeakMap<Element, number>();
  const isGroup = (e: Element) => e.classList.contains('MuiToggleButtonGroup-root');
  const isSegment = (e: Element) => e.classList.contains('MuiToggleButton-root');

  /** The offsets the group was scrolled to by the shared scroll logic (useScrollStrip), in order. */
  const scrolls: (number | undefined)[] = [];

  const saved: [string, PropertyDescriptor | undefined][] = [];
  function stub(name: string, descriptor: PropertyDescriptor): void {
    saved.push([name, Object.getOwnPropertyDescriptor(Element.prototype, name)]);
    Object.defineProperty(Element.prototype, name, { configurable: true, ...descriptor });
  }

  beforeAll(() => {
    stub('clientWidth', { get(this: Element) { return isGroup(this) ? GROUP_WIDTH : 0; } });
    stub('scrollWidth', { get(this: Element) { return isGroup(this) ? this.children.length * SEGMENT_WIDTH : 0; } });
    stub('scrollLeft', {
      get(this: Element) { return offsets.get(this) ?? 0; },
      set(this: Element, value: number) { offsets.set(this, value); },
    });
    stub('scrollTo', {
      value(this: Element, options: ScrollToOptions) {
        scrolls.push(options.left);
        this.scrollLeft = options.left ?? 0;
      },
    });
    stub('getBoundingClientRect', {
      value(this: Element) {
        let left = 0;
        let width = 0;
        if (isGroup(this)) {
          width = GROUP_WIDTH;
        } else if (isSegment(this)) {
          const group = this.parentElement!;
          left = Array.from(group.children).indexOf(this) * SEGMENT_WIDTH - group.scrollLeft;
          width = SEGMENT_WIDTH;
        }
        return { left, right: left + width, top: 0, bottom: 0, width, height: 0, x: left, y: 0, toJSON: () => ({}) };
      },
    });
  });

  beforeEach(() => {
    scrolls.length = 0;
  });

  afterAll(() => {
    for (const [name, descriptor] of saved.reverse()) {
      if (descriptor) {
        Object.defineProperty(Element.prototype, name, descriptor);
      } else {
        delete (Element.prototype as unknown as Record<string, unknown>)[name];
      }
    }
  });

  const scrolledTo = () => [...scrolls];

  it('scrolls and keeps the labels whole on a touch-only device only', () => {
    mountAdapter(MuiSegmentedChoiceAdapter, { options: MANY, display: 'segmented', value: [] });
    const group = bar();

    const touchOnly = (rule: CSSStyleRule) => rule.parentRule instanceof CSSMediaRule
      && rule.parentRule.conditionText === '(hover: none) and (pointer: coarse)';
    // jsdom cannot match some selectors of MUI (`::-moz-focus-inner`): such a rule does not apply here.
    const applies = (element: Element, rule: CSSStyleRule) => {
      try {
        return element.matches(rule.selectorText);
      } catch {
        return false;
      }
    };
    const rulesOf = (element: Element) => styleRules().filter(rule => applies(element, rule));
    const set = (rules: CSSStyleRule[], property: string) => rules.map(rule => rule.style.getPropertyValue(property))
      .filter(value => value !== '');

    expect(set(rulesOf(group).filter(touchOnly), 'overflow-x')).toEqual(['auto']);
    expect(set(rulesOf(segment('Option a')).filter(touchOnly), 'flex-shrink')).toEqual(['0']);
    expect(set(rulesOf(segment('Option a')).filter(touchOnly), 'white-space')).toEqual(['nowrap']);
    // With a mouse: the layout of MUI as before.
    expect(set(rulesOf(group).filter(rule => !touchOnly(rule)), 'overflow-x')).toEqual([]);
    expect(set(rulesOf(segment('Option a')).filter(rule => !touchOnly(rule)), 'flex-shrink')).toEqual([]);
  });

  it('shows the chosen segment when it appears, and follows a change', () => {
    mountAdapter(MuiSegmentedChoiceAdapter, { options: MANY, display: 'segmented', value: [MANY[3]] });
    // Segment 3 spans 300 to 400: the group shows 200 to 400.
    expect(scrolledTo()).toEqual([200]);

    patchState({ value: [MANY[0]] });

    expect(scrolledTo()).toEqual([200, 0]);
  });

  it('shows a segment that gets the focus', () => {
    mountAdapter(MuiSegmentedChoiceAdapter, { options: MANY, display: 'segmented', value: [], multiSelect: true });

    act(() => segment('Option e').focus());

    expect(scrolledTo()).toEqual([300]);
  });

  it('shows a tapped segment that gets no focus, as in iOS Safari', () => {
    mountAdapter(MuiSegmentedChoiceAdapter, { options: MANY, display: 'segmented', value: [], multiSelect: true });

    // iOS Safari gives a tapped button no focus: only the click is there.
    act(() => segment('Option e').click());

    expect(document.activeElement).not.toBe(segment('Option e'));
    expect(scrolledTo()).toEqual([300]);
  });

  it('of several values stays where a change is made', () => {
    mountAdapter(MuiSegmentedChoiceAdapter,
      { options: MANY, display: 'segmented', value: [MANY[2]], multiSelect: true });
    expect(scrolledTo()).toEqual([100]);

    act(() => { screen.getByRole('group').scrollLeft = 300; });
    patchState({ value: [MANY[2], MANY[4]] });

    expect(scrolledTo()).toEqual([100]);
  });
});
