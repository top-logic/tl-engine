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
    key('ArrowUp');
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
