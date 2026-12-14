// Edits of a value made in quick succession: each builds on the one before, whenever the field renders and
// whenever the answers of the server arrive. Checked on every control sending the whole value an edit leads to, and
// on those sending the edit itself.
import { afterEach, beforeAll, describe, expect, it, vi } from 'vitest';
import { act } from 'react';

/** The SSE client: the listeners of the controls, and the wait for the events of the answers. */
const sse = vi.hoisted(() => {
  const listeners = new Map<string, Set<(data: Record<string, unknown>) => void>>();
  return {
    listeners,
    /** Held back while not `null`: the events of the answers are still on their way. */
    late: null as Promise<void> | null,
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
    const set = sse.listeners.get(controlId) ?? new Set();
    set.add(listener);
    sse.listeners.set(controlId, set);
  },
  unsubscribe: (controlId: string, listener: (data: Record<string, unknown>) => void) => {
    sse.listeners.get(controlId)?.delete(listener);
  },
}));

vi.mock('../bridge/command-channel', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../bridge/command-channel')>()),
  answeredEventsDelivered: () => sse.late ?? Promise.resolve(),
}));

// The bridge first, as the page loads it: the bridge entry reaches it through modules that the SSE client imports
// as well, and these must see the mocked SSE client.
import { MOUNT_ATTRIBUTE, findMountPoint, mount, unmount } from '../bridge/tl-react-bridge';
import { register, registerPart } from 'tl-react-bridge';
import TLDropdownSelect from './TLDropdownSelect';
import TLChoiceGroup from './TLChoiceGroup';
import TLSegmentedChoice from './TLSegmentedChoice';
import TLOptionChips from './TLOptionChips';
import TLDashboard from './TLDashboard';
import TLColumnSelect from './TLColumnSelect';
import TLValueList from './TLValueList';
import TLImageField from './TLImageField';
import ButtonPart from './button/ButtonPart';
import CheckboxPart from './form/CheckboxPart';
import TextInputPart from './form/TextInputPart';
import ProgressBarPart from './progress/ProgressBarPart';
import ChipPart from './chip/ChipPart';
import BadgePart from './chip/BadgePart';
import FieldValuePart from './form/FieldValuePart';
import SpinnerPart from './progress/SpinnerPart';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

const ID = 'control';

const ALPHA = { value: 'a', label: 'Alpha' };
const BETA = { value: 'b', label: 'Beta' };
const GAMMA = { value: 'c', label: 'Gamma' };
const DELTA = { value: 'd', label: 'Delta' };
const OPTIONS = [ALPHA, BETA, GAMMA, DELTA];

/** The commands the control sent, in the order the server received them. */
let sent: { command: string; args: Record<string, unknown> }[] = [];

/** The answers the server still owes, by the order of their commands. */
let owed: ((body: string) => void)[] = [];

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  if (typeof globalThis.CSS === 'undefined') {
    globalThis.CSS = { escape: (value: string) => value } as unknown as typeof CSS;
  }
  // jsdom lays nothing out.
  Element.prototype.scrollIntoView = () => {};
  globalThis.ResizeObserver ??= class {
    observe() {}
    unobserve() {}
    disconnect() {}
  } as unknown as typeof ResizeObserver;
  registerPart('Button', ButtonPart);
  registerPart('Checkbox', CheckboxPart);
  registerPart('TextInput', TextInputPart);
  registerPart('ProgressBar', ProgressBarPart);
  registerPart('Chip', ChipPart);
  registerPart('Badge', BadgePart);
  registerPart('FieldValue', FieldValuePart);
  registerPart('Spinner', SpinnerPart);
  register('TestTile', ({ controlId }) => <span>{controlId.toUpperCase()}</span>);
  register('TLDropdownSelect', TLDropdownSelect);
  register('TLChoiceGroup', TLChoiceGroup);
  register('TLSegmentedChoice', TLSegmentedChoice);
  register('TLOptionChips', TLOptionChips);
  register('TLDashboard', TLDashboard);
  register('TLColumnSelect', TLColumnSelect);
  register('TLValueList', TLValueList);
  register('TLImageField', TLImageField);
});

afterEach(async () => {
  sse.late = null;
  while (owed.length > 0) {
    await answer();
  }
  act(() => unmount(ID));
  findMountPoint(ID)?.remove();
  vi.unstubAllGlobals();
  await settle();
});

/** Mounts the control with a server that answers a command only when {@link answer} is called. */
async function show(module: string, state: Record<string, unknown>): Promise<void> {
  sent = [];
  owed = [];
  vi.stubGlobal('fetch', vi.fn((_url: string, init?: RequestInit) => {
    const body = JSON.parse(String(init?.body ?? '{}'));
    if (body.controlId !== ID) {
      return Promise.resolve(new Response('{}', { status: 200 }));
    }
    sent.push({ command: body.command, args: body.arguments });
    return new Promise<Response>((resolve) => owed.push((text) => resolve(new Response(text, { status: 200 }))));
  }));
  const element = document.createElement('div');
  element.setAttribute(MOUNT_ATTRIBUTE, ID);
  document.body.appendChild(element);
  act(() => mount(ID, module, state, 'w', '/ctx'));
  await settle();
}

async function settle(): Promise<void> {
  await act(async () => {
    for (let round = 0; round < 5; round++) {
      await new Promise<void>(resolve => setTimeout(resolve, 0));
    }
  });
}

/** Brings the given state, as an event of the server. */
function deliver(state: Record<string, unknown>): void {
  act(() => sse.deliver(ID, state));
}

/** Answers the oldest unanswered command; the state it led to is brought before, as the server does. */
async function answer(state?: Record<string, unknown>, success = true): Promise<void> {
  if (state) deliver(state);
  owed.shift()!(JSON.stringify({ success }));
  await settle();
}

/** The values of the commands sent. */
function values(): unknown[] {
  return sent.map(({ args }) => args.value);
}

/** Presses the button or the checkbox of the given name. */
async function press(label: string): Promise<void> {
  const root = document.getElementById(ID)!;
  const target = [...root.querySelectorAll<HTMLElement>('button, label')]
    .find(element => element.textContent!.trim() === label || element.getAttribute('aria-label') === label)!;
  act(() => (target.querySelector('input') ?? target).click());
  await settle();
}

describe.each(['TLChoiceGroup', 'TLSegmentedChoice', 'TLOptionChips'])('the choice of several options in %s', (module) => {
  const STATE = { value: [ALPHA], options: OPTIONS, optionsLoaded: true, multiSelect: true };

  /** The options shown as chosen. */
  function chosen(): string[] {
    const root = document.getElementById(ID)!;
    return OPTIONS.map(option => option.label).filter(label => [...root.querySelectorAll<HTMLElement>('button, label')]
      .some(element => element.textContent!.trim() === label
        && (element.getAttribute('aria-pressed') === 'true' || element.querySelector('input')?.checked === true)));
  }

  it('keeps an unanswered edit when the field renders again before the next one', async () => {
    await show(module, STATE);
    await press('Beta');
    deliver({ hasWarnings: true });
    await press('Gamma');

    await answer({ value: [ALPHA, BETA] });
    expect(values()).toEqual([['a', 'b'], ['a', 'b', 'c']]);
  });

  it('shows an edit at once, also when the field renders again before the server has answered', async () => {
    await show(module, STATE);
    await press('Beta');
    expect(chosen()).toEqual(['Alpha', 'Beta']);
    deliver({ hasWarnings: true });
    expect(chosen()).toEqual(['Alpha', 'Beta']);
  });

  it('keeps every edit when the answer to the first arrives before the second is answered', async () => {
    await show(module, STATE);
    await press('Beta');
    await press('Gamma');
    await answer({ value: [ALPHA, BETA] });
    await press('Delta');

    await answer({ value: [ALPHA, BETA, GAMMA] });
    expect(values()).toEqual([['a', 'b'], ['a', 'b', 'c'], ['a', 'b', 'c', 'd']]);
    expect(chosen()).toEqual(['Alpha', 'Beta', 'Gamma', 'Delta']);
  });

  it('returns to the value of the server when an edit is refused', async () => {
    await show(module, STATE);
    await press('Beta');
    expect(chosen()).toEqual(['Alpha', 'Beta']);
    await answer(undefined, false);
    expect(chosen()).toEqual(['Alpha']);
    await press('Gamma');

    expect(values()).toEqual([['a', 'b'], ['a', 'c']]);
  });

  it('keeps an answered edit until the event bringing its value has arrived', async () => {
    await show(module, STATE);
    let arrive = () => {};
    sse.late = new Promise<void>(resolve => { arrive = resolve; });
    await press('Beta');
    await answer();
    expect(chosen()).toEqual(['Alpha', 'Beta']);
    await press('Gamma');
    expect(values()).toEqual([['a', 'b'], ['a', 'b', 'c']]);

    deliver({ value: [ALPHA, BETA] });
    arrive();
    await answer({ value: [ALPHA, BETA, GAMMA] });
    expect(chosen()).toEqual(['Alpha', 'Beta', 'Gamma']);
  });
});

describe('the values the user arranges in TLDropdownSelect', () => {
  const STATE = {
    value: [ALPHA, BETA, GAMMA], options: OPTIONS, optionsLoaded: true, multiSelect: true, customOrder: true,
  };

  function chips(): string[] {
    return [...document.querySelectorAll(`[id="${ID}"] .tl-pill__label`)].map(label => label.textContent!);
  }

  /** Moves the named value one place on with Alt + arrow on its handle. */
  async function moveOn(label: string): Promise<void> {
    const handle = document.querySelectorAll<HTMLElement>(`[id="${ID}"] .tl-select__drag-handle`)[chips().indexOf(label)];
    act(() => handle.focus());
    act(() => {
      handle.dispatchEvent(new KeyboardEvent('keydown', { key: 'ArrowRight', altKey: true, bubbles: true, cancelable: true }));
    });
    await settle();
  }

  async function remove(label: string): Promise<void> {
    const chip = document.querySelectorAll<HTMLElement>(`[id="${ID}"] .tl-select__chip`)[chips().indexOf(label)];
    act(() => chip.querySelector<HTMLElement>('button:not(.tl-select__drag-handle)')!.click());
    await settle();
  }

  it('keeps a move when another value is removed before the server has answered', async () => {
    await show('TLDropdownSelect', STATE);
    await moveOn('Alpha');
    deliver({ hasWarnings: true });
    await remove('Gamma');

    await answer({ value: [BETA, ALPHA, GAMMA] });
    expect(values()).toEqual([['b', 'a', 'c'], ['b', 'a']]);
    expect(chips()).toEqual(['Beta', 'Alpha']);
  });

  it('returns to the order of the server when a move is refused', async () => {
    await show('TLDropdownSelect', STATE);
    await moveOn('Alpha');
    await answer(undefined, false);
    expect(chips()).toEqual(['Alpha', 'Beta', 'Gamma']);
    await remove('Gamma');

    expect(values()).toEqual([['b', 'a', 'c'], ['a', 'b']]);
  });

  it('keeps a text entered as a value, which only the server knows, in the edit following it', async () => {
    await show('TLDropdownSelect', { ...STATE, value: [ALPHA, BETA], freeEntry: true });
    act(() => document.getElementById(ID)!.click());
    const search = document.querySelector<HTMLInputElement>('.tl-select__popup input')!;
    act(() => {
      Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value')!.set!.call(search, 'Omega');
      search.dispatchEvent(new Event('input', { bubbles: true }));
    });
    act(() => {
      search.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', bubbles: true, cancelable: true }));
    });
    await remove('Alpha');
    expect(sent.map(({ command }) => command)).toEqual(['enterText']);

    await answer({ value: [ALPHA, BETA, { value: 'o', label: 'Omega' }] });
    expect(sent[1]).toEqual({ command: 'valueChanged', args: { value: ['b', 'o'] } });
  });
});

describe('the order of the tiles of TLDashboard', () => {
  const TILES = ['x', 'y', 'z'].map(id => ({ id, label: id.toUpperCase(), width: 1, rowSpan: 1, control: { controlId: id, module: 'TestTile', state: {} } }));

  function tile(label: string): HTMLElement {
    return [...document.querySelectorAll<HTMLElement>(`[id="${ID}"] .tl-dashboard__tile`)]
      .find(element => element.textContent!.includes(label))!;
  }

  function moveTile(label: string, key: string): void {
    act(() => tile(label).focus());
    act(() => {
      tile(label).dispatchEvent(new KeyboardEvent('keydown', { key, altKey: true, bubbles: true, cancelable: true }));
    });
  }

  it('keeps the move of a tile when another one is moved before the server has answered', async () => {
    await show('TLDashboard', { children: TILES, editMode: true });
    moveTile('X', 'ArrowRight');
    await settle();
    deliver({ editMode: true });
    moveTile('Z', 'ArrowLeft');
    await settle();

    await answer({ children: [TILES[1], TILES[0], TILES[2]] });
    expect(sent.map(({ args }) => args.order)).toEqual([['y', 'x', 'z'], ['y', 'z', 'x']]);
  });
});

describe('the grouping of TLColumnSelect', () => {
  const ENTRIES = ['a', 'b', 'c'].map(name => ({ name, label: name.toUpperCase(), visible: true, locked: false, groupable: true }));

  it('keeps a column grouped when another one is grouped before the server has answered', async () => {
    await show('TLColumnSelect', { entries: ENTRIES, grouping: [], revision: 0 });
    /** The button grouping by the first column the rows are not grouped by. */
    const groupNext = () => [...document.querySelectorAll<HTMLElement>(`[id="${ID}"] button`)]
      .find(button => button.getAttribute('aria-pressed') === 'false')!;
    act(() => groupNext().click());
    act(() => groupNext().click());
    await settle();

    await answer({ grouping: ['a'], revision: 1 });
    expect(sent.map(({ args }) => args.columns)).toEqual([['a'], ['a', 'b']]);
  });
});

/** A control listing values the user removes and moves, as the tests of both such controls see it. */
interface ListControl {
  module: string;

  /** The state of the control listing the values of the given keys. */
  stateOf(keys: string[]): Record<string, unknown>;

  /** Brings the values up for editing, once the control is shown. */
  open(): void;

  /** The element of each value, in the order shown. */
  rows(): HTMLElement[];

  /** The key of the value an element shows. */
  keyOf(row: HTMLElement): string;

  /** The key moving a value one place back and on. */
  back: string;
  on: string;
}

const VALUE_LIST: ListControl = {
  module: 'TLValueList',
  stateOf: keys => ({ elements: keys.map(key => ({ controlId: key, module: 'TestTile', state: {} })) }),
  open: () => {},
  rows: () => [...document.querySelectorAll<HTMLElement>('.tl-value-list__row')],
  keyOf: row => row.querySelector('.tl-value-list__item')!.textContent!.toLowerCase(),
  back: 'ArrowUp',
  on: 'ArrowDown',
};

const IMAGES: ListControl = {
  module: 'TLImageField',
  stateOf: keys => ({ images: keys.map(key => ({ key, name: key + '.png' })), multiple: true }),
  open: () => act(() => [...document.querySelectorAll('button')]
    .find(button => button.textContent!.trim() === 'Manage images')!.click()),
  rows: () => [...document.querySelectorAll<HTMLElement>('.tl-image-editor__tile')],
  keyOf: row => new URL(row.querySelector('img')!.getAttribute('src')!, 'http://host/').searchParams.get('key')!,
  back: 'ArrowLeft',
  on: 'ArrowRight',
};

describe.each([VALUE_LIST, IMAGES])('the values removed and moved in $module', (control) => {
  const { module, stateOf, rows, keyOf, back, on } = control;

  /** The keys of the values the server holds. */
  let held: string[] = [];

  /** The number of commands the server has received. */
  let received = 0;

  async function showList(keys: string[]): Promise<void> {
    held = keys;
    received = 0;
    await show(module, { editable: true, ordered: true, ...stateOf(keys) });
    control.open();
  }

  /** The keys of the values shown. */
  const shown = () => rows().map(keyOf);

  const rowOf = (key: string) => rows().find(row => keyOf(row) === key)!;

  const buttonsOf = (key: string) => [...rowOf(key).querySelectorAll<HTMLElement>('button')];

  const removeButtonOf = (key: string) => buttonsOf(key).slice(-1)[0];

  async function remove(key: string): Promise<void> {
    const button = removeButtonOf(key);
    act(() => button.focus());
    act(() => button.click());
    await settle();
  }

  async function move(key: string, arrow: string): Promise<void> {
    const handle = buttonsOf(key).find(button => button.getAttribute('aria-describedby') !== null)!;
    act(() => handle.focus());
    act(() => {
      handle.dispatchEvent(new KeyboardEvent('keydown', { key: arrow, altKey: true, bubbles: true, cancelable: true }));
    });
    await settle();
  }

  /** Lets the server carry out the oldest unanswered command - or drop it - and answer it. */
  async function carryOut(accepted = true): Promise<void> {
    const { command, args } = sent[received++];
    const index = args.key !== undefined ? held.indexOf(args.key as string) : args.index as number;
    if (accepted && index >= 0 && index < held.length) {
      held = [...held];
      const [value] = held.splice(index, 1);
      if (command.startsWith('move')) {
        held.splice(args.targetIndex as number, 0, value);
      }
    }
    await answer(stateOf(held));
  }

  it('shows a removal and a move at once', async () => {
    await showList(['a', 'b', 'c']);
    await move('a', on);
    expect(shown()).toEqual(['b', 'a', 'c']);
    await remove('b');
    expect(shown()).toEqual(['a', 'c']);
  });

  it('removes each of two values, the second before the server has answered the first', async () => {
    await showList(['a', 'b', 'c']);
    const second = removeButtonOf('b');
    await remove('a');
    act(() => second.click());
    await settle();
    await carryOut();
    await carryOut();

    expect(held).toEqual(['c']);
    expect(shown()).toEqual(['c']);
  });

  it('moves the value the user moves, whatever was moved and removed before', async () => {
    await showList(['a', 'b', 'c', 'd']);
    await remove('a');
    await move('d', back);
    await carryOut();
    await carryOut();

    expect(held).toEqual(['b', 'd', 'c']);
    expect(shown()).toEqual(['b', 'd', 'c']);
  });

  it('works on the value the user works on where the server dropped the edit before', async () => {
    await showList(['a', 'b', 'c', 'd']);
    await remove('a');
    await move('c', back);
    await remove('d');
    await carryOut(false);
    await carryOut();
    await carryOut();

    expect([...held].sort()).toEqual(['a', 'b', 'c']);
    expect(shown()).toEqual(held);
  });

  it('works on the value the user works on where the list has changed on the server', async () => {
    await showList(['a', 'b', 'c']);
    held = ['x', 'a', 'b', 'c'];
    await move('b', back);
    await carryOut();
    expect(held).toEqual(['b', 'x', 'a', 'c']);

    held = ['y', 'b', 'x', 'a', 'c'];
    await remove('b');
    await carryOut();
    expect(held).toEqual(['y', 'x', 'a', 'c']);

    held = ['c'];
    await remove('a');
    await carryOut();
    expect(held).toEqual(['c']);
    expect(shown()).toEqual(['c']);
  });

  it('shows the list of the server again when an edit is refused', async () => {
    await showList(['a', 'b', 'c']);
    await remove('a');
    expect(shown()).toEqual(['b', 'c']);
    await answer(undefined, false);
    expect(shown()).toEqual(['a', 'b', 'c']);
  });

  it('shows an edit until the event bringing its result has arrived', async () => {
    await showList(['a', 'b', 'c']);
    let arrive = () => {};
    sse.late = new Promise<void>(resolve => { arrive = resolve; });
    await remove('a');
    await answer();
    expect(shown()).toEqual(['b', 'c']);
    deliver(stateOf(['b', 'c']));
    arrive();
    await settle();
    expect(shown()).toEqual(['b', 'c']);
  });

  it('hands the focus to the remove button of the neighbour of a removed value', async () => {
    await showList(['a', 'b', 'c']);
    await remove('b');
    expect(document.activeElement).toBe(removeButtonOf('c'));
    await carryOut();
    expect(document.activeElement).toBe(removeButtonOf('c'));
    await remove('c');
    expect(document.activeElement).toBe(removeButtonOf('a'));
  });
});

describe('a value added in TLValueList', () => {
  it('stays when another one is removed before the server has answered', async () => {
    const { stateOf, rows, keyOf } = VALUE_LIST;
    await show('TLValueList', { editable: true, ...stateOf(['a', 'b']) });
    await press('Add a value');
    act(() => rows()[0].querySelector('button')!.click());
    await settle();
    expect(rows().map(keyOf)).toEqual(['b']);

    await answer(stateOf(['a', 'b', 'n']));
    expect(sent.map(({ command }) => command)).toEqual(['addElement', 'removeElement']);
    expect(sent[1].args).toEqual({ key: 'a' });
    await answer(stateOf(['b', 'n']));
    expect(rows().map(keyOf)).toEqual(['b', 'n']);
  });
});
