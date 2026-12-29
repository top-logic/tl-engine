import { afterAll, afterEach, beforeAll, describe, expect, it, vi } from 'vitest';
import { act } from 'react';

/**
 * The SSE listeners subscribed by the bridge, by control ID: delivering an event to a control calls
 * its listeners like the SSE client does with a patch of the server.
 */
const sse = vi.hoisted(() => {
  const listeners = new Map<string, Set<(data: Record<string, unknown>) => void>>();
  return {
    listeners,
    deliver(controlId: string, data: Record<string, unknown>): void {
      for (const listener of listeners.get(controlId) ?? []) {
        listener(data);
      }
    },
  };
});

vi.mock('../bridge/sse-client', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../bridge/sse-client')>()),
  connect: () => {},
  subscribe: (controlId: string, listener: (data: Record<string, unknown>) => void) => {
    let set = sse.listeners.get(controlId);
    if (!set) {
      set = new Set();
      sse.listeners.set(controlId, set);
    }
    set.add(listener);
  },
  unsubscribe: (controlId: string, listener: (data: Record<string, unknown>) => void) => {
    const set = sse.listeners.get(controlId);
    set?.delete(listener);
    if (set?.size === 0) {
      sse.listeners.delete(controlId);
    }
  },
}));

// The bridge first, as the page loads it: the bridge entry reaches it through modules that the SSE client imports
// as well, and these must see the mocked SSE client.
import { MOUNT_ATTRIBUTE, findMountPoint, mount, unmount } from '../bridge/tl-react-bridge';
import { register, registerPart } from 'tl-react-bridge';
import TLDropdownSelect from './TLDropdownSelect';
import { APPLE_PLATFORM_NAME, WINDOWS_PLATFORM_NAME, setPlatform } from '../bridge/platform-testing';
import ButtonPart from './button/ButtonPart';
import TextInputPart from './form/TextInputPart';
import ProgressBarPart from './progress/ProgressBarPart';
import ChipPart from './chip/ChipPart';
import FieldValuePart from './form/FieldValuePart';
import { ARG_TEXT, CMD_ENTER_TEXT, ANCHORED_OVERLAY_ATTR, OPTION_TOOLTIP_PREFIX, TOOLTIP_ATTR } from 'tl-react-bridge';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

/** A command the select sent: its name and its arguments. */
type Sent = { command: string; args: Record<string, unknown> };

const SELECT_ID = 'select';

/** The command transmitting the chosen options. */
const CMD_VALUE_CHANGED = 'valueChanged';

const ALPHA = { value: 'a', label: 'Alpha' };
const ALPINE = { value: 'p', label: 'Alpine' };
const BETA = { value: 'b', label: 'Beta' };
const OPTIONS = [ALPHA, ALPINE, BETA];

let sent: Sent[] = [];

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  // The DOM observer of the bridge looks for mounts below a removed element with CSS.escape, which jsdom does not
  // implement. The control IDs of the tests need no escaping.
  if (typeof globalThis.CSS === 'undefined') {
    globalThis.CSS = { escape: (value: string) => value } as unknown as typeof CSS;
  }
  // jsdom lays nothing out.
  Element.prototype.scrollIntoView = () => {};
  registerPart('Button', ButtonPart);
  registerPart('TextInput', TextInputPart);
  registerPart('ProgressBar', ProgressBarPart);
  registerPart('Chip', ChipPart);
  registerPart('FieldValue', FieldValuePart);
  register('TLDropdownSelect', TLDropdownSelect);
});

afterEach(async () => {
  act(() => unmount(SELECT_ID));
  findMountPoint(SELECT_ID)?.remove();
  vi.unstubAllGlobals();
  await settle();
});

afterAll(async () => {
  document.body.replaceChildren();
  await settle();
});

/** Mounts the select with the given state, its options loaded, and records the commands it sends. */
function mountSelect(state: Record<string, unknown>): void {
  sent = [];
  vi.stubGlobal('fetch', vi.fn(async (_url: string, init?: RequestInit) => {
    const body = JSON.parse(String(init?.body ?? '{}'));
    if (body.controlId === SELECT_ID) {
      sent.push({ command: body.command, args: body.arguments });
    }
    return new Response('{}', { status: 200, headers: { 'Content-Type': 'application/json' } });
  }));
  const element = document.createElement('div');
  element.setAttribute(MOUNT_ATTRIBUTE, SELECT_ID);
  document.body.appendChild(element);
  act(() => mount(SELECT_ID, 'TLDropdownSelect',
    { value: [], optionsLoaded: true, options: OPTIONS, ...state }, 'w', '/ctx'));
}

/**
 * Waits until the command channel has handed all queued commands to fetch, and the translations the
 * select asked for have arrived.
 */
async function settle(): Promise<void> {
  await act(async () => {
    for (let round = 0; round < 5; round++) {
      await new Promise<void>(resolve => setTimeout(resolve, 0));
    }
  });
}

function field(): HTMLElement {
  return document.getElementById(SELECT_ID)!.querySelector<HTMLElement>('[role="combobox"]')
    ?? document.getElementById(SELECT_ID)!;
}

function search(): HTMLInputElement | null {
  return document.querySelector<HTMLInputElement>('.tl-select__search-group input');
}

/** The clear button beside the arrow of the field, or `null` where it offers none. */
function clearButton(): HTMLButtonElement | null {
  return document.getElementById(SELECT_ID)!.querySelector<HTMLButtonElement>('.tl-select__controls button');
}

/** Opens the list with a click on the field. */
function open(): void {
  act(() => field().click());
}

/** Types the given text into the search field, as the user does. */
function type(text: string): void {
  const input = search()!;
  const setter = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value')!.set!;
  act(() => {
    setter.call(input, text);
    input.dispatchEvent(new Event('input', { bubbles: true }));
  });
}

function key(name: string): void {
  act(() => {
    search()!.dispatchEvent(new KeyboardEvent('keydown', { key: name, bubbles: true, cancelable: true }));
  });
}

/** The labels of the rows of the open list. */
function rows(): string[] {
  return [...document.querySelectorAll('.tl-select__list [role="option"]')].map(row => row.textContent ?? '');
}

function highlighted(): string | null {
  return document.querySelector('.tl-select__list [data-tl-state="highlighted"]')?.textContent ?? null;
}

function entered(text: string): Sent {
  return { command: CMD_ENTER_TEXT, args: { [ARG_TEXT]: text } };
}

describe('a select accepting free entry', () => {
  it('enters a text naming no option with Enter, closing the list of a single-valued field', async () => {
    mountSelect({ freeEntry: true });
    open();
    type(' Gamma ');
    expect(highlighted()).toBeNull();
    key('Enter');
    await settle();

    expect(sent).toEqual([entered('Gamma')]);
    expect(search()).toBeNull();
  });

  it('enters a text contained in a single option label as text rather than choosing that option', async () => {
    mountSelect({ freeEntry: true });
    open();
    type('Bet');
    expect(rows()).toEqual(['Beta', 'Use "Bet"']);
    expect(highlighted()).toBeNull();
    key('Enter');
    await settle();

    expect(sent).toEqual([entered('Bet')]);
  });

  it('chooses the highlighted option with Enter', async () => {
    mountSelect({ freeEntry: true });
    open();
    type('Alp');
    key('ArrowDown');
    key('ArrowDown');
    expect(highlighted()).toBe('Alpine');
    key('Enter');
    await settle();

    expect(sent).toEqual([{ command: CMD_VALUE_CHANGED, args: { value: ['p'] } }]);
  });

  it('highlights the option a text names exactly and hides the entry taking the text', async () => {
    mountSelect({ freeEntry: true });
    open();
    type('alpha');
    expect(rows()).toEqual(['Alpha']);
    expect(highlighted()).toBe('Alpha');
    key('Enter');
    await settle();

    expect(sent).toEqual([{ command: CMD_VALUE_CHANGED, args: { value: ['a'] } }]);
  });

  it('offers the entry taking the text at the end of the list, reached with the arrow keys and clickable', async () => {
    mountSelect({ freeEntry: true });
    open();
    type('Al');
    expect(rows()).toEqual(['Alpha', 'Alpine', 'Use "Al"']);
    key('ArrowDown');
    key('ArrowDown');
    key('ArrowDown');
    expect(highlighted()).toBe('Use "Al"');
    act(() => (document.querySelector('.tl-select__list [data-tl-state="highlighted"]') as HTMLElement).click());
    await settle();

    expect(sent).toEqual([entered('Al')]);
  });

  it('keeps the list of a multi-valued field open for the next entry, the search cleared', async () => {
    mountSelect({ freeEntry: true, multiSelect: true });
    open();
    type('Gamma');
    key('Enter');
    await settle();

    expect(sent).toEqual([entered('Gamma')]);
    expect(search()?.value).toBe('');
  });

  it('asks again for the options the server drops while the list stays open', async () => {
    mountSelect({ freeEntry: true, multiSelect: true });
    open();
    type('Gamma');
    key('Enter');
    act(() => sse.deliver(SELECT_ID, { value: [{ value: 'g', label: 'Gamma' }], optionsLoaded: false }));
    await settle();

    expect(sent).toEqual([entered('Gamma'), { command: 'loadOptions', args: {} }]);
    expect(search()).not.toBeNull();
  });

  it('enters the typed text when the list is left with Tab', async () => {
    mountSelect({ freeEntry: true });
    open();
    type('Gamma');
    key('Tab');
    await settle();

    expect(sent).toEqual([entered('Gamma')]);
  });

  it('enters the typed text on a press outside', async () => {
    mountSelect({ freeEntry: true });
    open();
    type('Gamma');
    act(() => {
      document.body.dispatchEvent(new MouseEvent('pointerdown', { bubbles: true, cancelable: true }));
    });
    await settle();

    expect(sent).toEqual([entered('Gamma')]);
    expect(search()).toBeNull();
  });

  it('drops the typed text on Escape', async () => {
    mountSelect({ freeEntry: true });
    open();
    type('Gamma');
    key('Escape');
    await settle();

    expect(sent).toEqual([]);
    expect(search()).toBeNull();
  });

  it('has a search field even where the field asks for none', () => {
    mountSelect({ freeEntry: true, noFilter: true });
    open();

    expect(search()).not.toBeNull();
  });
});

describe('a select without free entry', () => {
  it('neither offers nor enters a typed text', async () => {
    mountSelect({});
    open();
    type('Gamma');
    expect(rows()).toEqual([]);
    key('Enter');
    key('Tab');
    await settle();

    expect(sent).toEqual([]);
  });

  it('highlights the single option the search leaves', async () => {
    mountSelect({});
    open();
    type('Bet');
    expect(highlighted()).toBe('Beta');
    key('Enter');
    await settle();

    expect(sent).toEqual([{ command: CMD_VALUE_CHANGED, args: { value: ['b'] } }]);
  });

  it('chooses nothing with the Enter that ends an input method composition; the next Enter does', async () => {
    mountSelect({});
    open();
    // The search typed with an input method (#30487), which reports the Enter that ends the
    // composition with the key code 229.
    type('Bet');
    expect(highlighted()).toBe('Beta');
    act(() => {
      search()!.dispatchEvent(new KeyboardEvent('keydown',
        { key: 'Enter', keyCode: 229, isComposing: true, bubbles: true, cancelable: true }));
    });
    await settle();

    expect(sent).toEqual([]);
    expect(highlighted()).toBe('Beta');

    key('Enter');
    await settle();

    expect(sent).toEqual([{ command: CMD_VALUE_CHANGED, args: { value: ['b'] } }]);
  });
});

describe('the clear button of a select', () => {
  it('empties an optional field with a value', async () => {
    mountSelect({ value: [ALPHA], editable: true, mandatory: false });

    expect(clearButton()).not.toBeNull();
    act(() => clearButton()!.click());
    await settle();

    expect(sent).toEqual([{ command: CMD_VALUE_CHANGED, args: { value: [] } }]);
  });

  it('is not offered for a mandatory field', async () => {
    mountSelect({ value: [ALPHA], editable: true, mandatory: true });
    await settle();
    expect(field().getAttribute('role')).toBe('combobox');
    expect(clearButton()).toBeNull();
  });

  it('is not offered for an empty field', async () => {
    mountSelect({ value: [], editable: true });
    await settle();
    expect(clearButton()).toBeNull();
  });

  it('is not offered for a disabled field', async () => {
    mountSelect({ value: [ALPHA], editable: false, disabled: true });
    await settle();
    expect(field().getAttribute('role')).toBe('combobox');
    expect(clearButton()).toBeNull();
  });
});

/** The tooltip declaration of the given option. */
function optionTooltip(optionValue: string): string {
  return `key:${OPTION_TOOLTIP_PREFIX}${optionValue}`;
}

describe('a multi select in little room', () => {
  const COMPACT = { multiSelect: true, compact: true, value: [ALPHA, BETA] };

  /** The labels of the chips within the given element. */
  function chipLabels(root: ParentNode | null): string[] {
    return [...(root?.querySelectorAll('.tl-select__chip .tl-pill__label') ?? [])].map(label => label.textContent ?? '');
  }

  function listChips(): HTMLElement | null {
    return document.querySelector<HTMLElement>('.tl-select__popup .tl-select__chosen');
  }

  /** Dispatches a key press at the focused element; false if its default action is prevented. */
  function press(name: string, modifiers: KeyboardEventInit = {}): boolean {
    let proceeds = true;
    act(() => {
      proceeds = document.activeElement!.dispatchEvent(
        new KeyboardEvent('keydown', { key: name, bubbles: true, cancelable: true, ...modifiers }));
    });
    return proceeds;
  }

  /** The state after the server has taken the given value. */
  function deliverValue(value: unknown[]): void {
    act(() => sse.deliver(SELECT_ID, { value }));
  }

  it('shows all values as a single line of text in the field, and as chips in the open list', () => {
    mountSelect(COMPACT);
    expect(field().querySelector('.tl-select__values--line')!.textContent).toBe('Alpha, Beta');
    expect(chipLabels(field())).toEqual([]);

    open();
    expect(chipLabels(field())).toEqual([]);
    expect(chipLabels(listChips())).toEqual(['Alpha', 'Beta']);
    expect(rows()).toEqual(['Alpine']);
  });

  it('shows the values of a field with room as chips in the field only', () => {
    mountSelect({ ...COMPACT, compact: false });
    open();
    expect(chipLabels(field())).toEqual(['Alpha', 'Beta']);
    expect(field().querySelector('.tl-select__values--line')).toBeNull();
    expect(listChips()).toBeNull();
  });

  it('removes a value with its chip in the list, which stays open', async () => {
    mountSelect(COMPACT);
    open();
    act(() => listChips()!.querySelector<HTMLElement>('button')!.click());
    await settle();
    expect(sent).toEqual([{ command: CMD_VALUE_CHANGED, args: { value: ['b'] } }]);

    deliverValue([BETA]);
    expect(chipLabels(listChips())).toEqual(['Beta']);
    expect(document.activeElement).toBe(search());
  });

  it.each(['ArrowRight', 'ArrowDown'])('moves a value with Alt + %s on its handle in the list, which keeps the focus', async (arrow) => {
    mountSelect({ ...COMPACT, customOrder: true });
    open();
    const handle = listChips()!.querySelector<HTMLElement>('.tl-select__drag-handle')!;
    act(() => handle.focus());
    press(arrow, { altKey: true });
    await settle();
    expect(sent).toEqual([{ command: CMD_VALUE_CHANGED, args: { value: ['b', 'a'] } }]);

    deliverValue([BETA, ALPHA]);
    expect(chipLabels(listChips())).toEqual(['Beta', 'Alpha']);
    expect(document.activeElement).toBe(listChips()!.querySelectorAll('.tl-select__drag-handle')[1]);
  });

  it('reaches the chips with Shift + Tab, and closes the list with Escape', () => {
    mountSelect(COMPACT);
    open();
    expect(document.activeElement).toBe(search());
    expect(press('Tab', { shiftKey: true })).toBe(false);
    expect(document.activeElement).toBe(listChips()!.querySelectorAll('button')[1]);

    press('Escape');
    expect(listChips()).toBeNull();
    expect(document.activeElement).toBe(field());
  });

  it('closes the list where Tab leads out of the chips', () => {
    mountSelect({ ...COMPACT, noFilter: true });
    open();
    act(() => field().focus());
    press('Tab', { shiftKey: true });
    expect(document.activeElement).toBe(listChips()!.querySelectorAll('button')[1]);

    expect(press('Tab')).toBe(true);
    expect(listChips()).toBeNull();
    expect(document.activeElement).toBe(field());
  });

  it('shows the values of a disabled field in the line, too', () => {
    mountSelect({ ...COMPACT, disabled: true });
    expect(field().textContent).toBe('Alpha, Beta');
    open();
    expect(listChips()).toBeNull();
  });
});

describe('a free entry the server has refused', () => {
  const REFUSED = { freeEntry: true, hasError: true, rejectedText: 'abc' };

  /** The text of the closed field. */
  function shown(): string {
    return document.getElementById(SELECT_ID)!.querySelector('.tl-select__values')!.textContent ?? '';
  }

  function pressOutside(): void {
    act(() => {
      document.body.dispatchEvent(new MouseEvent('pointerdown', { bubbles: true, cancelable: true }));
    });
  }

  it('stays in the field in place of its value, also when the field is mounted anew', () => {
    mountSelect({ ...REFUSED, value: [ALPHA] });
    expect(shown()).toBe('abc');
  });

  it('follows the chosen options of a multi-valued field', () => {
    mountSelect({ ...REFUSED, value: [ALPHA], multiSelect: true });
    expect(shown()).toContain('Alpha');
    expect(shown()).toContain('abc');
  });

  it('takes the place of the options of a multi-valued field in little room', () => {
    mountSelect({ ...REFUSED, value: [ALPHA], multiSelect: true, compact: true });
    expect(shown()).toBe('abc');
  });

  it('is in the search field of the opened list for correction', async () => {
    mountSelect({ ...REFUSED, value: [ALPHA] });
    open();
    expect(search()!.value).toBe('abc');
    type('12');
    key('Enter');
    await settle();

    expect(sent).toEqual([entered('12')]);
  });

  it('is not sent again by leaving the list without an edit', async () => {
    mountSelect({ ...REFUSED, value: [ALPHA] });
    open();
    pressOutside();
    await settle();

    expect(sent).toEqual([]);
    expect(shown()).toBe('abc');
  });

  it('is withdrawn by emptying the search field', async () => {
    mountSelect({ ...REFUSED, value: [ALPHA] });
    open();
    type('');
    pressOutside();
    await settle();
    expect(sent).toEqual([entered('')]);

    act(() => sse.deliver(SELECT_ID, { rejectedText: null, hasError: false }));
    expect(shown()).toBe('Alpha');
  });

  it('is replaced by the option chosen, also by the one the field still holds', async () => {
    mountSelect({ ...REFUSED, value: [ALPHA] });
    open();
    type('alpha');
    key('Enter');
    await settle();

    expect(sent).toEqual([{ command: CMD_VALUE_CHANGED, args: { value: ['a'] } }]);
  });

  it('is removed by the clear button of a field without a value', async () => {
    mountSelect({ ...REFUSED, editable: true, mandatory: false });
    act(() => clearButton()!.click());
    await settle();

    expect(sent).toEqual([{ command: CMD_VALUE_CHANGED, args: { value: [] } }]);
  });

  it('returns into the search field of the list still open', async () => {
    mountSelect({ freeEntry: true, multiSelect: true });
    open();
    type('abc');
    key('Enter');
    await settle();
    expect(search()!.value).toBe('');

    act(() => sse.deliver(SELECT_ID, { rejectedText: 'abc', hasError: true }));
    await settle();
    expect(search()!.value).toBe('abc');
  });
});

describe('a value with nothing to show', () => {
  it('is left out of the values of a read-only field with its separator', () => {
    const unnamed = { value: 'u', label: '' };
    mountSelect({ value: [unnamed, ALPHA, unnamed, BETA], multiSelect: true, editable: false });

    expect(document.getElementById(SELECT_ID)!.textContent).toBe('Alpha, Beta');
  });
});

describe('the explanation of an option', () => {
  it('is declared as tooltip of every row of the list, but not of the entry taking a text', () => {
    mountSelect({ freeEntry: true });
    open();
    type('Al');

    const declared = [...document.querySelectorAll('.tl-select__list [role="option"]')]
      .map(row => row.getAttribute(TOOLTIP_ATTR));
    expect(declared).toEqual([optionTooltip('a'), optionTooltip('p'), null]);
  });

  it('is declared as tooltip of the chips of a multi-valued field and of the single chosen value', () => {
    mountSelect({ value: [ALPHA, BETA], multiSelect: true });
    const chips = [...document.getElementById(SELECT_ID)!.querySelectorAll('[data-tl-value-chip]')];
    expect(chips.map(chip => chip.getAttribute(TOOLTIP_ATTR))).toEqual([optionTooltip('a'), optionTooltip('b')]);
    act(() => unmount(SELECT_ID));
    document.getElementById(SELECT_ID)?.remove();

    mountSelect({ value: [BETA] });
    expect(document.querySelector('.tl-select__value')!.getAttribute(TOOLTIP_ATTR)).toBe(optionTooltip('b'));
  });

  it('of a row of the list, which is portaled out of the field, is fetched from the field', async () => {
    mountSelect({});
    const commandFetch = globalThis.fetch;
    const tooltipUrls: string[] = [];
    vi.stubGlobal('fetch', vi.fn(async (url: string, init?: RequestInit) => {
      if (String(url).includes('react-api/tooltip')) {
        tooltipUrls.push(String(url));
        return new Response(JSON.stringify({ html: '<span class="explained">explained</span>' }),
          { status: 200, headers: { 'Content-Type': 'application/json' } });
      }
      return commandFetch(url, init);
    }));
    open();

    const row = document.querySelector<HTMLElement>(`.tl-select__list [${TOOLTIP_ATTR}="${optionTooltip('b')}"]`)!;
    expect(document.getElementById(SELECT_ID)!.contains(row)).toBe(false);
    expect(row.closest(`[${ANCHORED_OVERLAY_ATTR}]`)!.getAttribute(ANCHORED_OVERLAY_ATTR)).toBe(SELECT_ID);

    act(() => {
      row.dispatchEvent(new MouseEvent('pointerover', { bubbles: true }));
    });
    expect(tooltipUrls).toHaveLength(1);
    const params = new URL(tooltipUrls[0], 'http://host').searchParams;
    expect(params.get('controlId')).toBe(SELECT_ID);
    expect(params.get('key')).toBe(OPTION_TOOLTIP_PREFIX + 'b');

    // The tooltip opens after the hover delay, rendered by the tooltip host outside of the field.
    await vi.waitFor(() => {
      expect(document.querySelector('#tl-tooltip-host .explained')).not.toBeNull();
    }, { timeout: 3000, interval: 50 });

    act(() => {
      row.dispatchEvent(new MouseEvent('pointerout', { bubbles: true }));
    });
  });
});

describe('marking options of a multi select', () => {
  const GAMMA = { value: 'g', label: 'Gamma' };
  const DELTA = { value: 'd', label: 'Delta' };
  const MANY = { multiSelect: true, options: [ALPHA, ALPINE, BETA, GAMMA, DELTA] };

  function row(label: string): HTMLElement {
    return [...document.querySelectorAll<HTMLElement>('.tl-select__list [role="option"]')]
      .find(r => r.textContent === label)!;
  }

  /** Clicks the row of the given label with the given modifier keys. */
  function clickRow(label: string, modifiers: MouseEventInit = {}): void {
    act(() => {
      row(label).dispatchEvent(new MouseEvent('click', { bubbles: true, cancelable: true, ...modifiers }));
    });
  }

  /** Presses a key with modifiers at the given element, the search field by default. */
  function keyWith(name: string, modifiers: KeyboardEventInit, target: HTMLElement = search()!): void {
    act(() => {
      target.dispatchEvent(new KeyboardEvent('keydown', { key: name, bubbles: true, cancelable: true, ...modifiers }));
    });
  }

  /** The labels of the marked rows of the open list. */
  function markedRows(): string[] {
    return [...document.querySelectorAll('.tl-select__list [role="option"][aria-selected="true"]')]
      .map(r => r.textContent ?? '');
  }

  /** The line counting the marked options, `null` without one. */
  function countLine(): string | null {
    return document.querySelector('.tl-select__popup [role="status"]')?.textContent ?? null;
  }

  function listbox(): HTMLElement | null {
    return document.querySelector<HTMLElement>('.tl-select__list');
  }

  function pressOutside(): void {
    act(() => {
      document.body.dispatchEvent(new MouseEvent('pointerdown', { bubbles: true, cancelable: true }));
    });
  }

  function changed(...values: string[]): Sent {
    return { command: CMD_VALUE_CHANGED, args: { value: values } };
  }

  it('toggles a mark with Ctrl + click, sending nothing and keeping the list and its search', async () => {
    mountSelect(MANY);
    open();
    expect(listbox()!.getAttribute('aria-multiselectable')).toBe('true');
    type('Al');
    clickRow('Alpha', { ctrlKey: true });
    clickRow('Alpine', { ctrlKey: true });
    await settle();

    expect(sent).toEqual([]);
    expect(markedRows()).toEqual(['Alpha', 'Alpine']);
    expect(search()!.value).toBe('Al');
    expect(countLine()).toBe('2 marked');

    clickRow('Alpha', { ctrlKey: true });
    expect(markedRows()).toEqual(['Alpine']);
  });

  it.each([
    ['an Apple platform', APPLE_PLATFORM_NAME, 'metaKey', 'ctrlKey'],
    ['another platform', WINDOWS_PLATFORM_NAME, 'ctrlKey', 'metaKey'],
  ])('toggles a mark with a click holding the command key of %s, not the other key', async (_, platform, commandKey, otherKey) => {
    setPlatform(platform);
    try {
      mountSelect(MANY);
      open();
      clickRow('Alpha', { [commandKey]: true });
      await settle();

      expect(sent).toEqual([]);
      expect(markedRows()).toEqual(['Alpha']);

      // The other key makes a plain click, which chooses the option.
      clickRow('Beta', { [otherKey]: true });
      await settle();

      expect(sent).not.toEqual([]);
      expect(markedRows()).not.toContain('Beta');
    } finally {
      setPlatform(null);
    }
  });

  it('marks the range from the option toggled last to the one clicked with Shift', async () => {
    mountSelect(MANY);
    open();
    clickRow('Delta', { ctrlKey: true });
    clickRow('Alpine', { shiftKey: true });
    await settle();

    expect(sent).toEqual([]);
    expect(markedRows()).toEqual(['Alpine', 'Beta', 'Gamma', 'Delta']);
  });

  it('marks a range with Shift + arrow keys, and unmarks what the range marked when it shrinks', () => {
    mountSelect(MANY);
    open();
    key('ArrowDown');
    key('ArrowDown');
    key('ArrowDown');
    expect(highlighted()).toBe('Beta');

    keyWith('ArrowDown', { shiftKey: true });
    expect(markedRows()).toEqual(['Beta', 'Gamma']);
    keyWith('ArrowUp', { shiftKey: true });
    expect(markedRows()).toEqual(['Beta']);
    keyWith('ArrowUp', { shiftKey: true });
    expect(markedRows()).toEqual(['Alpine', 'Beta']);

    // The arrow keys alone move the highlight and leave the marks.
    key('ArrowDown');
    key('ArrowDown');
    expect(highlighted()).toBe('Gamma');
    expect(markedRows()).toEqual(['Alpine', 'Beta']);

    // A new range starts at the highlight, on top of the marks.
    keyWith('ArrowDown', { shiftKey: true });
    expect(markedRows()).toEqual(['Alpine', 'Beta', 'Gamma', 'Delta']);
  });

  it('toggles the mark of the highlighted option with Ctrl + Space; Space alone types into the search', () => {
    mountSelect(MANY);
    open();
    key('ArrowDown');
    keyWith(' ', { ctrlKey: true });
    expect(markedRows()).toEqual(['Alpha']);

    key(' ');
    expect(markedRows()).toEqual(['Alpha']);

    keyWith(' ', { ctrlKey: true });
    expect(markedRows()).toEqual([]);
  });

  it('toggles the mark of the highlighted option with Space alone in a list without a search field', () => {
    mountSelect({ ...MANY, noFilter: true });
    open();
    act(() => field().focus());
    keyWith('ArrowDown', {}, field());
    keyWith('ArrowDown', {}, field());
    keyWith(' ', {}, field());
    expect(markedRows()).toEqual(['Alpine']);
    expect(listbox()).not.toBeNull();
  });

  it('takes all marked options with Enter in one change, after the chosen ones in the order of the options', async () => {
    mountSelect({ ...MANY, value: [BETA] });
    open();
    clickRow('Gamma', { ctrlKey: true });
    clickRow('Alpha', { ctrlKey: true });
    key('Enter');
    await settle();

    expect(sent).toEqual([changed('b', 'a', 'g')]);
    expect(search()?.value).toBe('');
    expect(markedRows()).toEqual([]);
    expect(countLine()).toBeNull();
  });

  it('keeps the marks while the search changes, counting the hidden ones, and takes them all', async () => {
    mountSelect(MANY);
    open();
    type('Al');
    clickRow('Alpine', { ctrlKey: true });
    type('Ga');
    clickRow('Gamma', { ctrlKey: true });
    expect(rows()).toEqual(['Gamma']);
    expect(countLine()).toBe('2 marked');

    type('');
    expect(markedRows()).toEqual(['Alpine', 'Gamma']);
    key('Enter');
    await settle();

    expect(sent).toEqual([changed('p', 'g')]);
  });

  it('drops the marks with Escape, and closes the list with the next one', async () => {
    mountSelect(MANY);
    open();
    clickRow('Alpha', { ctrlKey: true });
    key('Escape');
    expect(markedRows()).toEqual([]);
    expect(listbox()).not.toBeNull();

    key('Escape');
    await settle();
    expect(listbox()).toBeNull();
    expect(sent).toEqual([]);
  });

  it('takes the marked options on a press outside', async () => {
    mountSelect(MANY);
    open();
    clickRow('Beta', { ctrlKey: true });
    clickRow('Alpha', { ctrlKey: true });
    pressOutside();
    await settle();

    expect(sent).toEqual([changed('a', 'b')]);
    expect(listbox()).toBeNull();
  });

  it('takes the marked options when the list is left with Tab or closed by a click on the field', async () => {
    mountSelect(MANY);
    open();
    clickRow('Beta', { ctrlKey: true });
    key('Tab');
    await settle();
    expect(sent).toEqual([changed('b')]);

    act(() => sse.deliver(SELECT_ID, { value: [BETA] }));
    open();
    clickRow('Delta', { ctrlKey: true });
    open();
    await settle();
    expect(sent).toEqual([changed('b'), changed('b', 'd')]);
    expect(listbox()).toBeNull();
  });

  it('takes the marks and the typed text of a free entry when the list is left', async () => {
    mountSelect({ ...MANY, freeEntry: true });
    open();
    clickRow('Alpha', { ctrlKey: true });
    type('Zeta');
    pressOutside();
    await settle();

    expect(sent).toEqual([changed('a'), entered('Zeta')]);
  });

  it('drops a mark of an option the server no longer offers', async () => {
    mountSelect(MANY);
    open();
    clickRow('Alpha', { ctrlKey: true });
    clickRow('Delta', { ctrlKey: true });
    act(() => sse.deliver(SELECT_ID, { options: [ALPHA, ALPINE, BETA, GAMMA] }));
    key('Enter');
    await settle();

    expect(sent).toEqual([changed('a')]);
  });

  it('takes only the option clicked without a modifier, the marks staying', async () => {
    mountSelect(MANY);
    open();
    clickRow('Alpha', { ctrlKey: true });
    clickRow('Beta');
    await settle();

    expect(sent).toEqual([changed('b')]);
    expect(markedRows()).toEqual(['Alpha']);
    expect(countLine()).toBe('1 marked');
  });
});

describe('a single select clicked with a modifier', () => {
  it.each([{ ctrlKey: true }, { shiftKey: true }])('chooses and closes as with a plain click (%o)', async (modifiers) => {
    mountSelect({});
    open();
    expect(document.querySelector('.tl-select__list')!.hasAttribute('aria-multiselectable')).toBe(false);
    act(() => {
      [...document.querySelectorAll<HTMLElement>('.tl-select__list [role="option"]')]
        .find(r => r.textContent === 'Beta')!
        .dispatchEvent(new MouseEvent('click', { bubbles: true, cancelable: true, ...modifiers }));
    });
    await settle();

    expect(sent).toEqual([{ command: CMD_VALUE_CHANGED, args: { value: ['b'] } }]);
    expect(document.querySelector('.tl-select__list')).toBeNull();
  });

  it('marks nothing with Ctrl + Space and Shift + arrow keys', () => {
    mountSelect({});
    open();
    act(() => {
      search()!.dispatchEvent(new KeyboardEvent('keydown', { key: 'ArrowDown', shiftKey: true, bubbles: true, cancelable: true }));
      search()!.dispatchEvent(new KeyboardEvent('keydown', { key: ' ', ctrlKey: true, bubbles: true, cancelable: true }));
    });
    expect(document.querySelectorAll('.tl-select__list [aria-selected="true"]')).toHaveLength(0);
    expect(document.querySelector('.tl-select__popup [role="status"]')).toBeNull();
  });
});

describe('a multi select that cannot be edited', () => {
  it.each([{ disabled: true }, { editable: false }])('opens no list to mark in (%o)', (state) => {
    mountSelect({ multiSelect: true, value: [ALPHA], ...state });
    act(() => (document.getElementById(SELECT_ID) as HTMLElement).click());
    expect(document.querySelector('.tl-select__list')).toBeNull();
  });
});

describe('the highlight of the open list', () => {
  const LETTERS = 'ABCDEFGHIJKLMNOPQRSTUVWXYZ'.split('').map(letter => ({ value: letter, label: `Option ${letter}` }));
  const MANY = { multiSelect: true, options: LETTERS };

  function keyWith(name: string, modifiers: KeyboardEventInit): void {
    act(() => {
      search()!.dispatchEvent(new KeyboardEvent('keydown', { key: name, bubbles: true, cancelable: true, ...modifiers }));
    });
  }

  function row(label: string): HTMLElement {
    return [...document.querySelectorAll<HTMLElement>('.tl-select__list [role="option"]')]
      .find(r => r.textContent === label)!;
  }

  function pointAt(label: string, clientX: number, clientY: number): void {
    act(() => {
      row(label).dispatchEvent(new MouseEvent('mousemove', { bubbles: true, clientX, clientY }));
    });
  }

  function markedRows(): string[] {
    return [...document.querySelectorAll('.tl-select__list [role="option"][aria-selected="true"]')]
      .map(r => r.textContent ?? '');
  }

  it('stops at the first and at the last option instead of wrapping around', () => {
    mountSelect(MANY);
    open();
    key('ArrowDown');
    expect(highlighted()).toBe('Option A');
    key('ArrowUp');
    expect(highlighted()).toBe('Option A');

    key('End');
    expect(highlighted()).toBe('Option Z');
    key('ArrowDown');
    expect(highlighted()).toBe('Option Z');
    key('Home');
    expect(highlighted()).toBe('Option A');
  });

  it('moves by a page with PageDown and PageUp, stopping at the ends', () => {
    mountSelect(MANY);
    open();
    key('ArrowDown');
    // The rows of the test DOM have no height: the page is the default of ten rows.
    key('PageDown');
    expect(highlighted()).toBe('Option K');
    key('PageDown');
    key('PageDown');
    expect(highlighted()).toBe('Option Z');
    key('PageUp');
    expect(highlighted()).toBe('Option P');
    key('PageUp');
    key('PageUp');
    expect(highlighted()).toBe('Option A');
  });

  it('marks the range a page key or End passes with Shift', () => {
    mountSelect(MANY);
    open();
    key('End');
    key('ArrowUp');
    key('ArrowUp');
    keyWith('End', { shiftKey: true });
    expect(markedRows()).toEqual(['Option X', 'Option Y', 'Option Z']);
    keyWith('PageUp', { shiftKey: true });
    // The range shrinks back to where Shift was pressed and grows to the other side.
    expect(markedRows().length).toBe(9);
    expect(markedRows()[0]).toBe('Option P');
    expect(markedRows()[8]).toBe('Option X');
  });

  it('leaves Home and End to the text of a field accepting free entry', () => {
    mountSelect({ ...MANY, freeEntry: true });
    open();
    key('ArrowDown');
    key('ArrowDown');
    key('End');
    expect(highlighted()).toBe('Option B');
    key('Home');
    expect(highlighted()).toBe('Option B');
  });

  it.each([
    ['ArrowDown', 'Option A'],
    ['ArrowUp', 'Option Z'],
  ])('starts on the first or the last option when %s opens the list', (arrow, expected) => {
    mountSelect(MANY);
    act(() => field().dispatchEvent(new KeyboardEvent('keydown', { key: arrow, bubbles: true, cancelable: true })));
    expect(highlighted()).toBe(expected);
    key('ArrowDown');
    expect(highlighted()).toBe(arrow === 'ArrowDown' ? 'Option B' : 'Option Z');
  });

  it('starts on the chosen option of a single select when an arrow key opens the list', () => {
    mountSelect({ options: LETTERS, value: [{ value: 'C', label: 'Option C' }] });
    act(() => field().dispatchEvent(new KeyboardEvent('keydown', { key: 'ArrowDown', bubbles: true, cancelable: true })));
    expect(highlighted()).toBe('Option C');
  });

  it('starts on no option when a click opens the list of a multi select', () => {
    mountSelect(MANY);
    open();
    expect(highlighted()).toBeNull();
  });

  it('follows the pointer when it is moved, not when the list is moved under it', () => {
    mountSelect(MANY);
    open();
    // The pointer rests over an option while the list opens.
    pointAt('Option E', 100, 100);
    expect(highlighted()).toBeNull();

    key('ArrowDown');
    key('ArrowDown');
    expect(highlighted()).toBe('Option B');
    // The list scrolled: another option arrives under the resting pointer.
    pointAt('Option H', 100, 100);
    expect(highlighted()).toBe('Option B');

    pointAt('Option H', 100, 103);
    expect(highlighted()).toBe('Option H');
  });
});

describe('grouped options', () => {
  /** Alpha and Alpine in the group "Greek", Beta in the group "Latin", Gamma in the trailing group without heading. */
  const GROUPED = {
    groups: [{ label: 'Greek' }, { label: 'Latin' }, {}],
    options: [
      { ...ALPHA, group: 0 },
      { ...ALPINE, group: 0 },
      { ...BETA, group: 1 },
      { value: 'g', label: 'Gamma', group: 2 },
    ],
  };

  /** The headings and the option labels of the open list, in the order shown; headings in brackets. */
  function listed(): string[] {
    const list = document.querySelector('.tl-select__list')!;
    return [...list.querySelectorAll('.tl-select__group-label, [role="option"]')].map(
      (e) => (e.classList.contains('tl-select__group-label') ? `[${e.textContent}]` : e.textContent ?? ''));
  }

  it('shows a heading above the options of each named group, none above the trailing group', () => {
    mountSelect(GROUPED);
    open();
    expect(listed()).toEqual(['[Greek]', 'Alpha', 'Alpine', '[Latin]', 'Beta', 'Gamma']);

    const groups = [...document.querySelectorAll<HTMLElement>('.tl-select__list [role="group"]')];
    expect(groups).toHaveLength(2);
    const heading = document.getElementById(groups[0].getAttribute('aria-labelledby')!)!;
    expect(heading.textContent).toBe('Greek');
    expect(heading.getAttribute('role')).toBe('presentation');
    expect(groups[0].querySelectorAll('[role="option"]')).toHaveLength(2);
  });

  it('moves the highlight over the headings with the arrow keys, Home and End', () => {
    mountSelect(GROUPED);
    open();
    key('ArrowDown');
    expect(highlighted()).toBe('Alpha');
    key('ArrowDown');
    key('ArrowDown');
    expect(highlighted()).toBe('Beta');
    key('ArrowDown');
    expect(highlighted()).toBe('Gamma');
    key('Home');
    expect(highlighted()).toBe('Alpha');
    key('End');
    expect(highlighted()).toBe('Gamma');
  });

  it('hides the heading of a group the search leaves no option of', () => {
    mountSelect(GROUPED);
    open();
    type('Bet');
    expect(listed()).toEqual(['[Latin]', 'Beta']);
    type('a');
    expect(listed()).toEqual(['[Greek]', 'Alpha', 'Alpine', '[Latin]', 'Beta', 'Gamma']);
  });

  it('chooses an option of a group with Enter', async () => {
    mountSelect(GROUPED);
    open();
    type('Bet');
    key('Enter');
    await settle();

    expect(sent).toEqual([{ command: CMD_VALUE_CHANGED, args: { value: ['b'] } }]);
  });

  it('offers the entry taking a typed text after all groups', () => {
    mountSelect({ ...GROUPED, freeEntry: true });
    open();
    type('Al');
    expect(listed()).toEqual(['[Greek]', 'Alpha', 'Alpine', 'Use "Al"']);
  });

  it('lists the options without headings where the options are not grouped', () => {
    mountSelect({});
    open();
    expect(document.querySelector('.tl-select__group-label')).toBeNull();
    expect(document.querySelector('.tl-select__list [role="group"]')).toBeNull();
    expect(rows()).toEqual(['Alpha', 'Alpine', 'Beta']);
  });
});

describe('the chips of a multi select with grouped options', () => {
  const GAMMA = { value: 'g', label: 'Gamma' };

  /** Alpha and Alpine in the group "Greek", Beta in the group "Latin", Gamma in the trailing group without heading. */
  const GROUPED = {
    multiSelect: true,
    groups: [{ label: 'Greek' }, { label: 'Latin' }, {}],
    options: [
      { ...ALPHA, group: 0 },
      { ...ALPINE, group: 0 },
      { ...BETA, group: 1 },
      { ...GAMMA, group: 2 },
    ],
  };

  /** The row of chips in the field: headings as they read, a break as "|", a chip by its label. */
  function chipRow(): string[] {
    const values = field().querySelector('.tl-select__values')!;
    const items = [...values.children].flatMap((e) =>
      (e.classList.contains('tl-select__values-lead') ? [...e.children] : [e]));
    return items.map((e) => {
      if (e.classList.contains('tl-select__values-heading')) return e.textContent ?? '';
      if (e.classList.contains('tl-select__values-break')) return '|';
      return e.querySelector('.tl-pill__label')?.textContent ?? '?';
    });
  }

  /** Dispatches a key press at the focused element. */
  function press(name: string, modifiers: KeyboardEventInit = {}): void {
    act(() => {
      document.activeElement!.dispatchEvent(
        new KeyboardEvent('keydown', { key: name, bubbles: true, cancelable: true, ...modifiers }));
    });
  }

  /** Focuses the drag handle of the chip with the given label. */
  function focusHandle(label: string): void {
    const chip = [...field().querySelectorAll<HTMLElement>('.tl-select__chip')]
      .find((e) => e.querySelector('.tl-pill__label')?.textContent === label)!;
    act(() => chip.querySelector<HTMLElement>('.tl-select__drag-handle')!.focus());
  }

  it('stand group by group, each group after its heading, the chips without group last', () => {
    mountSelect({ ...GROUPED, value: [{ ...BETA, group: 1 }, { ...GAMMA, group: 2 }, { ...ALPHA, group: 0 }] });
    expect(chipRow()).toEqual(['Greek: ', 'Alpha', '|', 'Latin: ', 'Beta', '|', 'Gamma']);
  });

  it('keep each heading together with the first chip of its group', () => {
    mountSelect({ ...GROUPED, value: [{ ...BETA, group: 1 }, { ...GAMMA, group: 2 }, { ...ALPHA, group: 0 }, { ...ALPINE, group: 0 }] });
    const leads = [...field().querySelectorAll('.tl-select__values > .tl-select__values-lead')];
    expect(leads.map((lead) => [...lead.children].map((e) =>
      (e.classList.contains('tl-select__values-heading') ? e.textContent : e.querySelector('.tl-pill__label')?.textContent))))
      .toEqual([['Greek: ', 'Alpha'], ['Latin: ', 'Beta']]);
    // The chips after the first and the chips without group stand on their own.
    expect(field().querySelectorAll('.tl-select__values > .tl-select__chip')).toHaveLength(2);
  });

  it('stand in a row without headings where the options are not grouped', () => {
    mountSelect({ multiSelect: true, value: [BETA, ALPHA] });
    expect(chipRow()).toEqual(['Beta', 'Alpha']);
  });

  it('show an option just chosen in its group before the server answers', async () => {
    mountSelect({ ...GROUPED, value: [{ ...BETA, group: 1 }] });
    open();
    act(() => [...document.querySelectorAll<HTMLElement>('.tl-select__list [role="option"]')]
      .find((row) => row.textContent === 'Alpha')!.click());

    expect(chipRow()).toEqual(['Greek: ', 'Alpha', '|', 'Latin: ', 'Beta']);
    await settle();
    expect(sent).toEqual([{ command: CMD_VALUE_CHANGED, args: { value: ['b', 'a'] } }]);
  });

  it('remove a value with the button of its chip', async () => {
    mountSelect({ ...GROUPED, value: [{ ...BETA, group: 1 }, { ...ALPHA, group: 0 }] });
    const alpha = [...field().querySelectorAll<HTMLElement>('.tl-select__chip')]
      .find((e) => e.querySelector('.tl-pill__label')?.textContent === 'Alpha')!;
    act(() => alpha.querySelector<HTMLElement>('button:not(.tl-select__drag-handle)')!.click());
    await settle();

    expect(sent).toEqual([{ command: CMD_VALUE_CHANGED, args: { value: ['b'] } }]);
  });

  it('move within their group in a field keeping the order of the user', async () => {
    const value = [{ ...ALPHA, group: 0 }, { ...BETA, group: 1 }, { ...ALPINE, group: 0 }];
    mountSelect({ ...GROUPED, customOrder: true, value });
    expect(chipRow()).toEqual(['Greek: ', 'Alpha', 'Alpine', '|', 'Latin: ', 'Beta']);

    focusHandle('Alpha');
    press('ArrowRight', { altKey: true });
    await settle();
    expect(sent).toEqual([{ command: CMD_VALUE_CHANGED, args: { value: ['b', 'p', 'a'] } }]);
  });

  it('move back within their group in a field keeping the order of the user', async () => {
    const value = [{ ...ALPHA, group: 0 }, { ...BETA, group: 1 }, { ...ALPINE, group: 0 }];
    mountSelect({ ...GROUPED, customOrder: true, value });

    focusHandle('Alpine');
    press('ArrowLeft', { altKey: true });
    await settle();
    expect(sent).toEqual([{ command: CMD_VALUE_CHANGED, args: { value: ['p', 'a', 'b'] } }]);
  });

  it('do not move into another group', async () => {
    const value = [{ ...ALPHA, group: 0 }, { ...BETA, group: 1 }, { ...ALPINE, group: 0 }];
    mountSelect({ ...GROUPED, customOrder: true, value });

    focusHandle('Alpine');
    press('ArrowRight', { altKey: true });
    focusHandle('Beta');
    press('ArrowLeft', { altKey: true });
    await settle();
    expect(sent).toEqual([]);
  });

  it('show the values of the compact field on one line in their groups', () => {
    mountSelect({ ...GROUPED, compact: true, value: [{ ...BETA, group: 1 }, { ...ALPHA, group: 0 }] });
    expect(field().querySelector('.tl-select__values--line')!.textContent).toBe('Greek: Alpha; Latin: Beta');
  });
});

describe('the focus of an open list', () => {
  const GROUPED = {
    multiSelect: true,
    groups: [{ label: 'Greek' }, { label: 'Latin' }],
    options: [{ ...ALPHA, group: 0 }, { ...ALPINE, group: 0 }, { ...BETA, group: 1 }],
  };

  /** Presses the mouse on the given element; whether the press keeps the focus where it is. */
  function pressKeepsFocus(target: Element): boolean {
    const event = new MouseEvent('mousedown', { bubbles: true, cancelable: true });
    act(() => { target.dispatchEvent(event); });
    return event.defaultPrevented;
  }

  it.each([
    ['grouped', GROUPED],
    ['not grouped', { multiSelect: true }],
  ])('stays in the search field on a press of an option (%s)', (_name, state) => {
    mountSelect(state);
    open();
    const option = document.querySelector('.tl-select__list [role="option"]')!;
    expect(pressKeepsFocus(option)).toBe(true);
    expect(pressKeepsFocus(search()!)).toBe(false);
  });

  it('stays in the search field on a press of the heading of a group', () => {
    mountSelect(GROUPED);
    open();
    expect(pressKeepsFocus(document.querySelector('.tl-select__group-label')!)).toBe(true);
  });

  it.each([
    ['grouped', GROUPED],
    ['not grouped', { multiSelect: true }],
  ])('closes with Escape after an option is chosen by a click (%s)', (_name, state) => {
    mountSelect(state);
    open();
    const alpha = [...document.querySelectorAll<HTMLElement>('.tl-select__list [role="option"]')]
      .find((row) => row.textContent === 'Alpha')!;
    pressKeepsFocus(alpha);
    act(() => alpha.click());
    expect(document.querySelector('.tl-select__popup')).not.toBeNull();
    expect(document.activeElement).toBe(search());

    key('Escape');
    expect(document.querySelector('.tl-select__popup')).toBeNull();
  });
});

describe('a select in the shape of a button', () => {
  const BUTTON = { display: 'button', label: 'Add entry' };

  /** The button opening the list. */
  function trigger(): HTMLButtonElement {
    return document.getElementById(SELECT_ID) as HTMLButtonElement;
  }

  it('is a button named by the label of the field, showing the icon for adding and no value', () => {
    mountSelect({ ...BUTTON, value: [ALPHA] });

    const button = trigger();
    expect(button.tagName).toBe('BUTTON');
    expect(button.getAttribute('aria-label')).toBe('Add entry');
    expect(button.getAttribute('aria-haspopup')).toBe('listbox');
    expect(button.getAttribute('aria-expanded')).toBe('false');
    expect(button.querySelector('.fa-plus')).not.toBeNull();
    expect(button.textContent).not.toContain('Alpha');
  });

  it('shows the icon the server sends', () => {
    mountSelect({ ...BUTTON, buttonImage: 'css:fa-solid fa-file-circle-plus' });

    expect(trigger().querySelector('.fa-file-circle-plus')).not.toBeNull();
    expect(trigger().querySelector('.fa-plus')).toBeNull();
  });

  it('opens the list with its filter focused, picks with the keyboard, and closes', async () => {
    mountSelect(BUTTON);
    act(() => trigger().click());

    expect(trigger().getAttribute('aria-expanded')).toBe('true');
    expect(document.activeElement).toBe(search());
    expect(rows()).toEqual(['Alpha', 'Alpine', 'Beta']);
    type('Bet');
    expect(rows()).toEqual(['Beta']);
    key('Enter');
    await settle();

    expect(sent).toEqual([{ command: CMD_VALUE_CHANGED, args: { value: ['b'] } }]);
    expect(search()).toBeNull();
    expect(document.activeElement).toBe(trigger());
  });

  it('loads the options when the list opens', async () => {
    mountSelect({ ...BUTTON, optionsLoaded: false, options: [] });
    act(() => trigger().click());
    await settle();

    expect(sent).toEqual([{ command: 'loadOptions', args: {} }]);
  });

  it('gives the list a width of its own instead of the width of the button', () => {
    mountSelect(BUTTON);
    act(() => trigger().click());

    const popup = document.querySelector<HTMLElement>('.tl-select__popup')!;
    expect(popup.style.width).toBe('');
  });

  it('closes the list with Escape, returning the focus to the button', () => {
    mountSelect(BUTTON);
    act(() => trigger().click());
    key('Escape');

    expect(search()).toBeNull();
    expect(document.activeElement).toBe(trigger());
  });

  it('is disabled while the field is not editable', () => {
    mountSelect({ ...BUTTON, editable: false, value: [ALPHA] });

    expect(trigger().tagName).toBe('BUTTON');
    expect(trigger().disabled).toBe(true);
    act(() => trigger().click());
    expect(search()).toBeNull();
  });
});

describe('a multi select in the shape of a button showing its label', () => {
  const TRIGGER = { display: 'button', label: 'Add', buttonLabelShown: true, multiSelect: true };

  function button(): HTMLElement {
    return document.getElementById(SELECT_ID)!;
  }

  it('shows the label instead of its value and announces the list it opens', () => {
    mountSelect({ ...TRIGGER, value: [ALPHA] });
    expect(button().tagName).toBe('BUTTON');
    expect(button().textContent).toContain('Add');
    expect(button().textContent).not.toContain('Alpha');
    expect(button().getAttribute('aria-haspopup')).toBe('listbox');
    expect(button().getAttribute('aria-expanded')).toBe('false');
  });

  it('opens the list of the options not chosen, named by its label', () => {
    mountSelect({ ...TRIGGER, value: [ALPHA] });
    act(() => button().click());
    expect(button().getAttribute('aria-expanded')).toBe('true');
    const list = document.getElementById(button().getAttribute('aria-controls')!)!;
    expect(list.getAttribute('role')).toBe('listbox');
    expect(list.getAttribute('aria-label')).toBe('Add');
    expect(rows()).toEqual(['Alpine', 'Beta']);
  });

  function option(label: string): HTMLElement {
    return [...document.querySelectorAll<HTMLElement>('.tl-select__list [role="option"]')]
      .find(row => row.textContent === label)!;
  }

  it('takes the option chosen with Enter, closes the list and returns the focus to the button', async () => {
    mountSelect(TRIGGER);
    act(() => button().click());
    type('Bet');
    key('Enter');
    await settle();
    expect(sent).toEqual([{ command: CMD_VALUE_CHANGED, args: { value: ['b'] } }]);
    expect(document.querySelector('.tl-select__list')).toBeNull();
    expect(document.activeElement).toBe(button());
  });

  it('returns the focus to the button when Escape closes the list', () => {
    mountSelect(TRIGGER);
    act(() => button().click());
    key('Escape');
    expect(document.querySelector('.tl-select__list')).toBeNull();
    expect(document.activeElement).toBe(button());
  });

  it.each(['ArrowDown', 'ArrowUp'])('opens the list with the key %o on the button', (name) => {
    mountSelect(TRIGGER);
    act(() => button().focus());
    act(() => {
      button().dispatchEvent(new KeyboardEvent('keydown', { key: name, bubbles: true, cancelable: true }));
    });
    expect(button().getAttribute('aria-expanded')).toBe('true');
    expect(document.querySelector('.tl-select__list')).not.toBeNull();
  });

  it('shows its icon beside the label', () => {
    mountSelect({ ...TRIGGER, buttonImage: 'css:fa-solid fa-file-circle-plus' });
    expect(button().querySelector('.fa-file-circle-plus')).not.toBeNull();
    expect(button().textContent).toContain('Add');
  });

  it('takes the option of a plain click and closes the list, as a command adding one object', async () => {
    mountSelect({ ...TRIGGER, value: [ALPHA] });
    act(() => button().click());
    act(() => option('Beta').click());
    await settle();
    expect(sent).toEqual([{ command: CMD_VALUE_CHANGED, args: { value: ['a', 'b'] } }]);
    expect(document.querySelector('.tl-select__list')).toBeNull();
    expect(document.activeElement).toBe(button());
  });

  it('takes the marked options together with the one of a plain click and closes the list', async () => {
    mountSelect(TRIGGER);
    act(() => button().click());
    act(() => option('Alpha').dispatchEvent(new MouseEvent('click', { bubbles: true, ctrlKey: true })));
    await settle();
    expect(sent).toEqual([]);
    expect(document.querySelector('.tl-select__list')).not.toBeNull();

    act(() => option('Beta').click());
    await settle();
    expect(sent).toEqual([{ command: CMD_VALUE_CHANGED, args: { value: ['a', 'b'] } }]);
    expect(document.querySelector('.tl-select__list')).toBeNull();
  });

  it('takes the marked options with Enter and closes the list', async () => {
    mountSelect(TRIGGER);
    act(() => button().click());
    act(() => option('Alpha').dispatchEvent(new MouseEvent('click', { bubbles: true, ctrlKey: true })));
    act(() => option('Beta').dispatchEvent(new MouseEvent('click', { bubbles: true, shiftKey: true })));
    key('Enter');
    await settle();
    expect(sent).toEqual([{ command: CMD_VALUE_CHANGED, args: { value: ['a', 'p', 'b'] } }]);
    expect(document.querySelector('.tl-select__list')).toBeNull();
    expect(document.activeElement).toBe(button());
  });

  it('removes nothing with Backspace in the empty search', async () => {
    mountSelect({ ...TRIGGER, value: [ALPHA] });
    act(() => button().click());
    key('Backspace');
    await settle();
    expect(sent).toEqual([]);
  });
});
