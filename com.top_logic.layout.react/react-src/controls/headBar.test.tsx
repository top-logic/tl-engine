import { afterAll, afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
import { act } from 'react';

/** The SSE listeners subscribed by the bridge, by control ID. */
const sse = vi.hoisted(() => {
  const listeners = new Map<string, Set<(data: Record<string, unknown>) => void>>();
  return {
    listeners,
    deliver(controlId: string, data: Record<string, unknown>): void {
      for (const listener of listeners.get(controlId) ?? []) listener(data);
    },
  };
});

vi.mock('../bridge/sse-client', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../bridge/sse-client')>()),
  connect: () => {},
  subscribe: (controlId: string, listener: (data: Record<string, unknown>) => void) => {
    sse.listeners.set(controlId, (sse.listeners.get(controlId) ?? new Set()).add(listener));
  },
  unsubscribe: (controlId: string, listener: (data: Record<string, unknown>) => void) => {
    sse.listeners.get(controlId)?.delete(listener);
  },
}));

// The bridge first, as the page loads it: the bridge entry reaches it through modules that the SSE client imports
// as well, and these must see the mocked SSE client.
import { MOUNT_ATTRIBUTE, findMountPoint, mount, unmount } from '../bridge/tl-react-bridge';
import {
  DisplayClassProvider, HeadBar, HeadOffer, React, register, registerPart, TLChild, TOOLTIP_ATTR, useHeadBar, useTLState,
} from 'tl-react-bridge';
import type { TLCellProps } from 'tl-react-bridge';
import TLAdaptiveDetail from './TLAdaptiveDetail';
import TLButton from './TLButton';
import TLPanel from './TLPanel';
import TLSplitPanel from './TLSplitPanel';
import TLStack from './TLStack';
import TLToolbar from './TLToolbar';
import ButtonPart from './button/ButtonPart';
import MenuTriggerPart from './button/MenuTriggerPart';
import CardPart from './card/CardPart';
import DividerPart from './divider/DividerPart';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

const ROOT_ID = 'root';
const DETAIL_ID = 'adaptive';

type Control = Record<string, unknown>;

/** Content with a state of its own, which is lost when it is mounted anew. */
const Counter: React.FC<TLCellProps> = ({ controlId }) => {
  const [count, setCount] = React.useState(0);
  return <button id={controlId} className="test-counter" onClick={() => setCount(n => n + 1)}>{count}</button>;
};

/** An element that knows nothing of heads, e.g. a tab bar, around the given content. */
const Unknown: React.FC<TLCellProps> = ({ controlId }) =>
  <div id={controlId}><TLChild control={useTLState().child} /></div>;

/** The page on a phone, with a head around its content where the state asks for one, as the chat dock has it. */
const Page: React.FC<TLCellProps> = ({ controlId }) => {
  const state = useTLState();
  const bar = useHeadBar();
  const content = state.content as { controlId: string };
  const framed = state.framed === true;
  return (
    <div id={controlId}>
      <DisplayClassProvider value={state.regular === true ? 'regular' : 'compact'}>
        {framed && <HeadBar bar={bar} className="test-frame" title="Frame" end={<button className="test-close">x</button>} />}
        <HeadOffer head={framed ? bar.head : null} to={content.controlId}><TLChild control={content} /></HeadOffer>
      </DisplayClassProvider>
    </div>
  );
};

const counter: Control = { controlId: 'counter', module: 'HeadTestCounter', state: {} };

function toolbar(controlId: string, ...labels: string[]): Control {
  const items = labels.map(label => ({ controlId: 'b-' + label, module: 'TLButton', state: { label } }));
  return { controlId, module: 'TLToolbar', state: { groups: [{ name: 'g', display: 'inline', items }] } };
}

function panel(state: Control = {}, controlId = 'panel'): Control {
  return {
    controlId, module: 'TLPanel',
    state: { title: 'Currency', toolbar: toolbar(controlId + '-tools', 'Edit'), child: counter, ...state },
  };
}

function stack(children: Control[], state: Control = {}, controlId = 'stack'): Control {
  return { controlId, module: 'TLStack', state: { children, ...state } };
}

function split(panes: { control: Control; collapsed?: boolean }[], orientation = 'horizontal'): Control {
  return {
    controlId: 'split', module: 'TLSplitPanel', state: {
      orientation, resizable: false,
      children: panes.map(pane => ({ size: 50, unit: '%', minSize: 0, scrolling: 'auto', collapsed: false, ...pane })),
    },
  };
}

function unknown(child: Control): Control {
  return { controlId: 'unknown', module: 'HeadTestUnknown', state: { child } };
}

const LEVELS = [{ depth: 0, label: 'Currencies' }, { depth: 1, label: 'Euro' }];

/** The state of the master-detail showing the given detail in place of the list. */
function shown(detail: Control): Control {
  return {
    content: detail, parked: stack([], {}, 'selector'), replacing: true, overlay: null, breadcrumb: LEVELS,
    toolbar: toolbar('list-tools', 'Delete'),
  };
}

function detail(content: Control): Control {
  return { controlId: DETAIL_ID, module: 'TLAdaptiveDetail', state: shown(content) };
}

function mountPage(content: Control, state: Control = {}): void {
  const element = document.createElement('div');
  element.setAttribute(MOUNT_ATTRIBUTE, ROOT_ID);
  document.body.appendChild(element);
  act(() => mount(ROOT_ID, 'HeadTestPage', { content, ...state }, 'w', '/ctx'));
}

/** The heads on the page: the shared bars and the title bars of panels. */
function heads(): HTMLElement[] {
  return [...document.querySelectorAll<HTMLElement>('.tl-head-bar, .tl-titlebar')];
}

/** The titles in the head. */
function titles(head: HTMLElement): string[] {
  return [...head.querySelectorAll('h2')].map(title => title.textContent ?? '');
}

/** The names of the buttons in the head, in their order. */
function buttons(head: HTMLElement): string[] {
  return [...head.querySelectorAll('button')].map(button => button.getAttribute('aria-label') ?? button.textContent ?? '');
}

async function settle(): Promise<void> {
  await act(async () => {
    for (let round = 0; round < 5; round++) await new Promise<void>(resolve => setTimeout(resolve, 0));
  });
}

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  if (typeof globalThis.CSS === 'undefined') {
    globalThis.CSS = { escape: (value: string) => value } as unknown as typeof CSS;
  }
  registerPart('Button', ButtonPart);
  registerPart('Card', CardPart);
  registerPart('Divider', DividerPart);
  registerPart('MenuTrigger', MenuTriggerPart);
  register('TLAdaptiveDetail', TLAdaptiveDetail);
  register('TLButton', TLButton);
  register('TLPanel', TLPanel);
  register('TLSplitPanel', TLSplitPanel);
  register('TLStack', TLStack);
  register('TLToolbar', TLToolbar);
  register('HeadTestCounter', Counter);
  register('HeadTestUnknown', Unknown);
  register('HeadTestPage', Page);
});

beforeEach(() => {
  vi.stubGlobal('fetch', vi.fn(async () =>
    new Response('{}', { status: 200, headers: { 'Content-Type': 'application/json' } })));
});

afterEach(async () => {
  act(() => unmount(ROOT_ID));
  findMountPoint(ROOT_ID)?.remove();
  await settle();
  vi.unstubAllGlobals();
});

afterAll(async () => {
  document.body.replaceChildren();
  await settle();
});

describe('the head of a panel that is the detail on a phone', () => {
  it('stands in the bar: one arrow, one title, the commands of the detail before those of the list', () => {
    mountPage(detail(panel({ explanation: 'What is paid with.' })));

    expect(heads()).toHaveLength(1);
    expect(titles(heads()[0])).toEqual(['Currency']);
    expect(buttons(heads()[0])).toEqual(['Back to Currencies', 'Edit', 'Delete']);
    expect(heads()[0].querySelector('h2')!.getAttribute(TOOLTIP_ATTR)).toContain('What is paid with.');
  });

  it('takes free content along', () => {
    mountPage(detail(panel({
      title: null, titleContent: { ...counter, controlId: 'at-title' }, headerContent: { ...counter, controlId: 'at-end' },
    })));

    expect(heads()).toHaveLength(1);
    // Free content at the title is the title.
    expect(titles(heads()[0])).toEqual([]);
    expect(heads()[0].querySelector('.tl-head-bar__title #at-title')).not.toBeNull();
    expect(heads()[0].querySelector('.tl-head-bar__end #at-end')).not.toBeNull();
  });

  it('leaves the name of the object as title where the panel has none', () => {
    mountPage(detail(panel({ title: null })));

    expect(titles(heads()[0])).toEqual(['Euro']);
    expect(buttons(heads()[0])).toEqual(['Back to Currencies', 'Edit', 'Delete']);
  });

  it('is found through a column, a panel without head and the first of stacked panes', () => {
    mountPage(detail(stack([
      stack([], { hidden: true }, 'gone'),
      { controlId: 'plain', module: 'TLPanel', state: { child: split([
        { control: panel() }, { control: panel({ title: 'Second' }, 'second') },
      ]) } },
    ])));

    expect(heads().map(titles)).toEqual([['Currency'], ['Second']]);
    expect(heads()[0].classList).toContain('tl-head-bar');
  });

  it('is found in the only open pane beside a collapsed one', () => {
    mountPage(detail(split([{ control: panel() }, { control: unknown(counter), collapsed: true }])));

    expect(heads().map(titles)).toEqual([['Currency']]);
  });

  it.each([
    ['in an element that knows nothing of heads', unknown(panel())],
    ['as a card', panel({ appearance: 'card' })],
    ['with a width of its own', panel({ width: '20rem' })],
    ['in a row', stack([panel()], { direction: 'row' })],
    ['as an item', stack([panel()], { itemClass: 'test-item' })],
    ['in the middle of the height', stack([panel()], { fill: true, justify: 'center' })],
  ])('stays with the panel %s, and the bar names the object', (_place, content) => {
    mountPage(detail(content));

    expect(heads().map(titles)).toEqual([['Euro'], ['Currency']]);
  });

  it('offers no minimizing; a minimized panel keeps its head until it is opened', () => {
    mountPage(detail(panel({ showMinimize: true })));
    expect(buttons(heads()[0])).toEqual(['Back to Currencies', 'Edit', 'Delete']);

    act(() => sse.deliver('panel', { expansionState: 'MINIMIZED' }));
    expect(heads().map(titles)).toEqual([['Euro'], ['Currency']]);
    expect(buttons(heads()[1])).toContain('Restore');

    act(() => sse.deliver('panel', { expansionState: 'NORMALIZED' }));
    expect(heads().map(titles)).toEqual([['Currency']]);
  });

  it('has no head for minimizing alone', () => {
    mountPage(detail(panel({ title: null, toolbar: null, showMinimize: true })));

    expect(heads().map(titles)).toEqual([['Euro']]);
  });

  it('is handed over and taken back without mounting the content anew', () => {
    mountPage(detail(panel()));
    const content = document.querySelector<HTMLButtonElement>('.test-counter')!;
    act(() => content.click());

    act(() => sse.deliver('panel', { expansionState: 'MAXIMIZED', showMaximize: true }));
    expect(heads()).toHaveLength(2);
    act(() => sse.deliver('panel', { expansionState: 'NORMALIZED' }));
    expect(heads()).toHaveLength(1);

    expect(document.querySelector('.test-counter')).toBe(content);
    expect(content.textContent).toBe('1');
  });

  it('follows a change of the title', () => {
    mountPage(detail(panel()));

    act(() => sse.deliver('panel', { title: 'Yen' }));
    expect(titles(heads()[0])).toEqual(['Yen']);
  });
});

describe('a head around the master-detail', () => {
  it('takes the head of the list, and beside a detail the arrow as well', () => {
    const list = panel({ title: 'Currencies', toolbar: toolbar('new-tools', 'New') }, 'list');
    mountPage({
      controlId: DETAIL_ID, module: 'TLAdaptiveDetail',
      state: { content: list, parked: null, replacing: true, overlay: null, breadcrumb: null, toolbar: null },
    }, { framed: true });
    expect(heads().map(titles)).toEqual([['Currencies']]);
    expect(buttons(heads()[0])).toEqual(['New', 'x']);
    const listContent = document.querySelector('.test-counter');

    act(() => sse.deliver(DETAIL_ID, { ...shown(panel({ child: null })), parked: list }));
    // The list is only covered: it has its own head there, not a share in the one shown.
    const visible = () => heads().filter(head => !head.closest('[data-tl-state~="covered"]'));
    expect(visible().map(titles)).toEqual([['Currency']]);
    expect(buttons(visible()[0])).toEqual(['Back to Currencies', 'Edit', 'Delete', 'x']);

    act(() => sse.deliver(DETAIL_ID, { content: list, parked: null, breadcrumb: null, toolbar: null }));
    expect(heads().map(titles)).toEqual([['Currencies']]);
    expect(document.querySelector('.test-counter')).toBe(listContent);
  });

  it('shows the name of the object where the detail keeps its head, and its own name where nothing gives a title', () => {
    mountPage(detail(unknown(panel())), { framed: true });
    expect(heads().map(titles)).toEqual([['Euro'], ['Currency']]);

    act(() => sse.deliver(ROOT_ID, { content: unknown(panel({}, 'other')) }));
    expect(heads().map(titles)).toEqual([['Frame'], ['Currency']]);
  });

  it('gives the focus to the arrow when the detail opens, from a command of the list in the head', async () => {
    const list = panel({ title: 'Currencies', toolbar: toolbar('new-tools', 'New') }, 'list');
    mountPage({
      controlId: DETAIL_ID, module: 'TLAdaptiveDetail',
      state: { content: list, parked: null, replacing: true, overlay: null, breadcrumb: null, toolbar: null },
    }, { framed: true });
    act(() => heads()[0].querySelector<HTMLButtonElement>('button')!.focus());

    act(() => sse.deliver(DETAIL_ID, { ...shown(panel({ child: null })), parked: list }));
    await settle();
    expect(document.activeElement?.getAttribute('aria-label')).toBe('Back to Currencies');
  });

  it('moves the focus from a command to the arrow in the head when the commands begin to work on another object', async () => {
    mountPage(detail(panel()), { framed: true });
    const remove = [...heads()[0].querySelectorAll('button')].find(button => button.textContent === 'Delete')!;
    act(() => remove.focus());

    act(() => sse.deliver(DETAIL_ID, { subject: 1 }));
    await settle();
    expect(document.activeElement?.getAttribute('aria-label')).toBe('Back to Currencies');
  });
});

describe('a panel beside a list in a wide window', () => {
  it('keeps its head', () => {
    mountPage({
      controlId: DETAIL_ID, module: 'TLAdaptiveDetail',
      state: { content: panel({ showMinimize: true }), parked: null, overlay: null, breadcrumb: null, toolbar: null },
    }, { regular: true });

    expect(heads()).toHaveLength(1);
    expect(heads()[0].classList).toContain('tl-titlebar');
    expect(buttons(heads()[0])).toEqual(['Edit', 'Minimize']);
  });
});
