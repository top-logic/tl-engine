import { afterAll, afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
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
import {
  FillProvider, React, keyboardEntryProps, register, registerPart, TLChild, TOOLTIP_ATTR, tooltipProps, useFill,
  useFillHost, useFocusTrap, useTLState,
} from 'tl-react-bridge';
import type { TLCellProps } from 'tl-react-bridge';
import TLAdaptiveDetail from './TLAdaptiveDetail';
import TLButton from './TLButton';
import TLDrawer from './TLDrawer';
import TLToolbar from './TLToolbar';
import ButtonPart from './button/ButtonPart';
import DividerPart from './divider/DividerPart';
import MenuTriggerPart from './button/MenuTriggerPart';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

const DETAIL_ID = 'adaptive';

/** The stand-in for the selector and the detail. */
const Content: React.FC<TLCellProps> = ({ controlId }) => <div id={controlId} className="test-content" />;

/** A list filling the height, whose entries take the focus. */
const FillingList: React.FC<TLCellProps> = ({ controlId }) => (
  <div id={controlId} className={useFill(true)}><div className="test-grid" tabIndex={0} {...keyboardEntryProps()} /></div>
);

/** A container that fills as soon as its child does. */
const Container: React.FC<TLCellProps> = ({ controlId }) => {
  const [fillClass, host] = useFillHost();
  return (
    <FillProvider host={host}>
      <div id={controlId} className={`test-container ${fillClass}`}><TLChild control={useTLState().child} /></div>
    </FillProvider>
  );
};

/** A list with a grid taking the focus, a search field and the button of a command. */
const List: React.FC<TLCellProps> = ({ controlId }) => {
  const state = useTLState();
  return (
    <div id={controlId}>
      {state.command ? <TLChild control={state.command} /> : null}
      <input className="test-search" />
      {state.link ? <a className="test-link" href="#x">Link</a> : null}
      {state.grid === false ? null : <div className="test-grid" role={(state.role as string) ?? 'grid'} tabIndex={0}
        {...keyboardEntryProps()} />}
    </div>
  );
};

/** A form taking the focus when it is shown. */
const Form: React.FC<TLCellProps> = ({ controlId }) => {
  const ref = React.useRef<HTMLInputElement>(null);
  React.useEffect(() => ref.current?.focus(), []);
  return <div id={controlId}><input ref={ref} className="test-field" /></div>;
};

/** The place showing one page at a time. */
const Pages: React.FC<TLCellProps> = ({ controlId }) => {
  const state = useTLState();
  return <div id={controlId}><TLChild control={state.page} /></div>;
};

/** Shows a state the server changes. */
const Text: React.FC<TLCellProps> = ({ controlId }) => <div id={controlId}>{useTLState().text as string}</div>;

/** A modal question. */
const Question: React.FC = () => {
  const ref = React.useRef<HTMLDivElement>(null);
  useFocusTrap(true, ref, 'first');
  return <div ref={ref}><button type="button" className="test-yes">Yes</button></div>;
};

function content(controlId: string): Record<string, unknown> {
  return { controlId, module: 'AdaptiveTestContent', state: {} };
}

/** A log file path, longer than a phone is wide. */
const LONG_LABEL = './tmp/app-data/logs/DemoWarningTask_2026_11_10_T_03_24_39_794.log';

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  // The DOM observer of the bridge looks for mounts below a removed element with CSS.escape, which jsdom does not
  // implement. The control IDs of the tests need no escaping.
  if (typeof globalThis.CSS === 'undefined') {
    globalThis.CSS = { escape: (value: string) => value } as unknown as typeof CSS;
  }
  registerPart('Button', ButtonPart);
  registerPart('Divider', DividerPart);
  registerPart('MenuTrigger', MenuTriggerPart);
  register('TLButton', TLButton);
  register('TLToolbar', TLToolbar);
  register('TLDrawer', TLDrawer);
  register('AdaptiveTestContent', Content);
  register('AdaptiveTestFillingList', FillingList);
  register('AdaptiveTestContainer', Container);
  register('AdaptiveTestList', List);
  register('AdaptiveTestQuestion', Question);
  register('AdaptiveTestForm', Form);
  register('AdaptiveTestPages', Pages);
  register('AdaptiveTestText', Text);
  register('TLAdaptiveDetail', TLAdaptiveDetail);
});

afterEach(async () => {
  act(() => unmount(DETAIL_ID));
  findMountPoint(DETAIL_ID)?.remove();
  vi.unstubAllGlobals();
  await settle();
});

afterAll(async () => {
  // The bridge entry adds a tooltip host to the page. It goes while the test environment exists, so that the DOM
  // observer of the bridge does not see its removal by the teardown of the environment.
  document.body.replaceChildren();
  await settle();
});

/** Waits until the DOM observer of the bridge has seen the changes. */
async function settle(): Promise<void> {
  for (let round = 0; round < 5; round++) {
    await new Promise<void>(resolve => setTimeout(resolve, 0));
  }
}

function mountDetail(state: Record<string, unknown>): void {
  const element = document.createElement('div');
  element.setAttribute(MOUNT_ATTRIBUTE, DETAIL_ID);
  document.body.appendChild(element);
  act(() => mount(DETAIL_ID, 'TLAdaptiveDetail', state, 'w', '/ctx'));
}

function panes(): HTMLElement[] {
  return [...document.querySelectorAll<HTMLElement>(`#${DETAIL_ID} > .tl-adaptive-detail__content > .tl-adaptive-detail__pane`)];
}

function paneOf(controlId: string): HTMLElement {
  return document.getElementById(controlId)!.closest<HTMLElement>('.tl-adaptive-detail__pane')!;
}

const BREADCRUMB = [{ depth: 0, label: 'Overview' }, { depth: 1, label: LONG_LABEL }];

describe('the content of an adaptive master-detail', () => {
  it('is a bounded region holding its content to the height below the bar', () => {
    mountDetail({ content: content('selector'), parked: null, overlay: null, breadcrumb: null });

    expect(panes()).toHaveLength(1);
    expect(panes()[0].classList).toContain('tl-region');
    expect(panes()[0].querySelector('#selector')).not.toBeNull();
  });

  it('gives the detail a region of its own and keeps the selector covered behind it, as the user left it', () => {
    mountDetail({ content: content('selector'), parked: null, overlay: null, breadcrumb: null });
    const selectorPane = paneOf('selector');
    selectorPane.scrollTop = 1200;

    act(() => sse.deliver(DETAIL_ID, { content: content('detail'), parked: content('selector'), breadcrumb: BREADCRUMB }));

    expect(panes()).toEqual([selectorPane, paneOf('detail')]);
    expect(selectorPane.getAttribute('data-tl-state')).toBe('covered');
    expect(paneOf('detail').getAttribute('data-tl-state')).toBeNull();
    expect(paneOf('detail').scrollTop).toBe(0);
  });

  it('shows the kept selector again in the very element it had, with its scroll position', () => {
    mountDetail({ content: content('selector'), parked: null, overlay: null, breadcrumb: null });
    const selectorPane = paneOf('selector');
    const selectorElement = document.getElementById('selector');
    selectorPane.scrollTop = 1200;
    act(() => sse.deliver(DETAIL_ID, { content: content('detail'), parked: content('selector'), breadcrumb: BREADCRUMB }));

    act(() => sse.deliver(DETAIL_ID, { content: content('selector'), parked: null, breadcrumb: null }));

    expect(panes()).toEqual([selectorPane]);
    expect(document.getElementById('selector')).toBe(selectorElement);
    expect(selectorPane.getAttribute('data-tl-state')).toBeNull();
    expect(selectorPane.scrollTop).toBe(1200);
    expect(document.getElementById('detail')).toBeNull();
  });

  it('hands the focus to the selector displayed again only once it is uncovered and the containers around the element fill', async () => {
    const list = { controlId: 'list', module: 'AdaptiveTestFillingList', state: {} };
    const container = (controlId: string, child: unknown) => ({ controlId, module: 'AdaptiveTestContainer', state: { child } });
    const page = document.createElement('div');
    page.setAttribute(MOUNT_ATTRIBUTE, 'outer');
    document.body.appendChild(page);
    const element = { controlId: DETAIL_ID, module: 'TLAdaptiveDetail', state: { content: list, replacing: true } };
    act(() => mount('outer', 'AdaptiveTestContainer', { child: container('inner', element) }, 'w', '/ctx'));
    const filling = () => document.querySelectorAll('.test-container.tl-fill').length;
    expect(filling()).toBe(2);
    act(() => sse.deliver(DETAIL_ID, { content: content('detail'), parked: list, breadcrumb: BREADCRUMB }));
    expect(filling()).toBe(0);

    // Focusing the selector lays it out: the browser cuts its scroll position off at the height it has then.
    const seen: string[] = [];
    const focus = HTMLElement.prototype.focus;
    vi.spyOn(HTMLElement.prototype, 'focus').mockImplementation(function (this: HTMLElement, options?: FocusOptions) {
      seen.push(`${paneOf('list').getAttribute('data-tl-state') ?? 'uncovered'}, ${filling()} filling`);
      focus.call(this, options);
    });
    try {
      act(() => sse.deliver(DETAIL_ID, { content: list, parked: null, breadcrumb: null }));
      await act(settle);
    } finally {
      vi.restoreAllMocks();
      act(() => unmount('outer'));
      page.remove();
    }
    expect(seen).toEqual(['uncovered, 2 filling']);
  });
});

/** A command the control sent. */
type Sent = { command: string; args: Record<string, unknown> };

/** The commands the control sent. */
let sent: Sent[] = [];

/** Mounts the control with the levels the server sends, and records the commands it sends. */
async function mountLevels(breadcrumb: { depth: number; label: string }[] | null): Promise<HTMLElement> {
  sent = [];
  vi.stubGlobal('fetch', vi.fn(async (_url: string, init?: RequestInit) => {
    const body = JSON.parse(String(init?.body ?? '{}'));
    if (typeof body.command === 'string') {
      sent.push({ command: body.command, args: body.arguments });
    }
    return new Response('{}', { status: 200, headers: { 'Content-Type': 'application/json' } });
  }));
  const element = document.createElement('div');
  element.setAttribute(MOUNT_ATTRIBUTE, DETAIL_ID);
  document.body.appendChild(element);
  await act(async () => mount(DETAIL_ID, 'TLAdaptiveDetail', { content: null, breadcrumb }, 'w', '/ctx'));
  return document.getElementById(DETAIL_ID)!;
}

/** The controls in the bar above the detail that a user can press. */
function barButtons(root: HTMLElement): HTMLButtonElement[] {
  return [...root.querySelectorAll<HTMLButtonElement>('.tl-adaptive-detail__bar button')];
}

/** Waits until the given command was sent, and answers its arguments. */
async function sentCommand(command: string): Promise<Record<string, unknown>> {
  let found: Sent | undefined;
  await vi.waitFor(() => {
    found = sent.find((entry) => entry.command === command);
    expect(found).toBeDefined();
  });
  return found!.args;
}

const LONG_NAME = 'Scope with a name that is much too long for the width of a phone';

describe('the bar of the compact drill-in', () => {
  it('shows one arrow back to the previous level beside the name of the shown object, and goes there', async () => {
    const root = await mountLevels([
      { depth: 0, label: 'Overview' },
      { depth: 1, label: LONG_NAME },
      { depth: 2, label: 'Milestone 1' },
    ]);

    const buttons = barButtons(root);
    expect(buttons).toHaveLength(1);
    // The arrow has no text; the bar names the shown object, none of the levels above it.
    expect(buttons[0].textContent).toBe('');
    expect(root.querySelector('.tl-adaptive-detail__bar')!.textContent).toBe('Milestone 1');

    act(() => buttons[0].click());
    expect(await sentCommand('navigate')).toEqual({ depth: 1 });
  });

  it('holds a long name in one element with its full text, which the ellipsis cuts off as a whole', async () => {
    const root = await mountLevels([
      { depth: 0, label: 'Overview' },
      { depth: 1, label: LONG_LABEL },
    ]);

    // The tooltip of cut-off text shows the full name only if one element holds all the text of the title.
    const name = root.querySelector<HTMLElement>('.tl-adaptive-detail__bar h2')!;
    expect(name.textContent).toBe(LONG_LABEL);
    expect(name.children).toHaveLength(0);
  });

  it('is read by a screen reader as the way back to the previous level', async () => {
    const root = await mountLevels([
      { depth: 0, label: 'Overview' },
      { depth: 1, label: LONG_NAME },
      { depth: 2, label: 'Milestone 1' },
    ]);

    const back = barButtons(root)[0];
    expect(back.getAttribute('aria-label')).toBe('Back to ' + LONG_NAME);
    expect(back.getAttribute(TOOLTIP_ATTR)).toBe(tooltipProps('Back to ' + LONG_NAME)[TOOLTIP_ATTR]);
  });

  it('leads back to the first level from the first detail', async () => {
    const root = await mountLevels([
      { depth: 0, label: 'Overview' },
      { depth: 1, label: LONG_NAME },
    ]);

    const buttons = barButtons(root);
    expect(buttons).toHaveLength(1);
    expect(buttons[0].getAttribute('aria-label')).toBe('Back to Overview');
    expect(root.querySelector('.tl-adaptive-detail__bar')!.textContent).toBe(LONG_NAME);

    act(() => buttons[0].click());
    expect(await sentCommand('navigate')).toEqual({ depth: 0 });
  });

  it('is not shown while nothing is selected', async () => {
    const root = await mountLevels(null);

    expect(root.querySelector('.tl-adaptive-detail__bar')).toBeNull();
  });
});

/** The control of a button for the given command. */
function button(controlId: string, label: string, state: Record<string, unknown> = {}): Record<string, unknown> {
  return { controlId, module: 'TLButton', state: { label, ...state } };
}

/** The control of a toolbar with one group for each of the given lists of buttons. */
function toolbar(...groups: Record<string, unknown>[][]): Record<string, unknown> {
  return {
    controlId: 'commands',
    module: 'TLToolbar',
    state: { overflow: 'trailing', groups: groups.map((items, i) => ({ name: 'g' + i, display: 'inline', items })) },
  };
}

/** The list, with a button of its own for the command of the given key. */
function list(keyGesture?: string): Record<string, unknown> {
  return {
    controlId: 'selector',
    module: 'AdaptiveTestList',
    state: { command: keyGesture ? button('delete-in-list', 'Delete', { keyGesture }) : null },
  };
}

const LEVELS = [{ depth: 0, label: 'Overview' }, { depth: 1, label: 'Milestone 1' }];

/** The state showing the detail of a selected object. */
function shown(commands: unknown = toolbar([button('delete', 'Delete')])): Record<string, unknown> {
  return { content: content('detail'), parked: list(), breadcrumb: LEVELS, toolbar: commands };
}

/** The state showing the list again. */
const BACK = { content: list(), parked: null, breadcrumb: null, toolbar: null };

describe('the commands in the bar of the compact drill-in', () => {
  it('stand behind the link back', () => {
    mountDetail(shown());

    const bar = document.querySelector('.tl-adaptive-detail__bar')!;
    expect([...bar.children].map(child => child.classList[child.classList.length - 1]))
      .toEqual(['tl-head-bar__start', 'tl-head-bar__title', 'tl-head-bar__end']);
    expect(bar.querySelector('.tl-adaptive-detail__commands .tl-toolbar')!.textContent).toBe('Delete');
  });

  it('have no toolbar when there are none', () => {
    mountDetail(shown(null));

    expect(document.querySelector('.tl-adaptive-detail__commands')).toBeNull();
    expect(document.querySelector('[role=toolbar]')).toBeNull();
  });

  it('have no toolbar while all of them are hidden for the shown object', () => {
    mountDetail(shown(toolbar([button('delete', 'Delete', { hidden: true })], [button('copy', 'Copy', { hidden: true })])));
    const commands = document.querySelector('.tl-adaptive-detail__commands')!;
    expect(commands.childElementCount).toBe(0);

    act(() => sse.deliver('copy', { hidden: false }));
    expect(commands.textContent).toBe('Copy');
    expect(commands.querySelector('.tl-toolbar__separator')).toBeNull();

    act(() => sse.deliver('delete', { hidden: false }));
    expect(commands.querySelectorAll('.tl-toolbar__separator')).toHaveLength(1);
  });

  it('show a disabled command as disabled', () => {
    mountDetail(shown(toolbar([button('delete', 'Delete', { disabled: true })])));
    const shownButton = document.querySelector('.tl-adaptive-detail__commands button')!;
    expect(shownButton.hasAttribute('disabled') || shownButton.getAttribute('aria-disabled') === 'true').toBe(true);
  });

  it('run once by their key, although the hidden list has a button with the same key', async () => {
    await mountLevels(null);
    act(() => sse.deliver(DETAIL_ID, {
      ...shown(toolbar([button('delete', 'Delete', { keyGesture: 'Ctrl+D' })])),
      parked: list('Ctrl+D'),
    }));
    expect(document.getElementById('delete-in-list')).not.toBeNull();

    act(() => {
      document.body.dispatchEvent(new KeyboardEvent('keydown', { key: 'd', ctrlKey: true, bubbles: true, cancelable: true }));
    });
    await sentCommand('click');
    await settle();
    expect(sent.filter(entry => entry.command === 'click')).toHaveLength(1);
  });
});

describe('the focus after the way back', () => {
  beforeEach(() => {
    // jsdom lays nothing out, so that no element would be visible.
    vi.spyOn(Element.prototype, 'getClientRects').mockReturnValue([new DOMRect()] as unknown as DOMRectList);
  });
  afterEach(() => {
    vi.restoreAllMocks();
  });

  const grid = () => document.querySelector<HTMLElement>('.test-grid')!;

  /** Shows the list, puts the focus into it, and shows the detail of a selected object. */
  function drillIn(focused: string | null): void {
    mountDetail({ content: list(), parked: null, overlay: null, breadcrumb: null });
    if (focused) {
      act(() => document.querySelector<HTMLElement>(focused)!.focus());
    }
    act(() => sse.deliver(DETAIL_ID, shown()));
  }

  it('is where it was in the list, when the button that had it is gone', () => {
    drillIn('.test-grid');
    act(() => document.querySelector<HTMLElement>('.tl-adaptive-detail__commands button')!.focus());

    act(() => sse.deliver(DETAIL_ID, BACK));

    expect(document.activeElement).toBe(grid());
  });

  it('is in the grid of the list, not in an input', () => {
    drillIn('.test-search');
    act(() => document.querySelector<HTMLElement>('.tl-adaptive-detail__back')!.focus());

    act(() => sse.deliver(DETAIL_ID, BACK));

    expect(document.activeElement).toBe(grid());
  });

  it.each(['grid', 'treegrid', 'tree'])('is in the %s of the list when the page was shown with the drawer open', (role) => {
    closeDrawerShownOpen({ role, link: true, command: toolbar([button('new', 'New')]) });

    expect(document.activeElement).toBe(grid());
  });

  it('is on what else takes it in a list without a grid, neither a command nor an input', () => {
    closeDrawerShownOpen({ grid: false, link: true, command: toolbar([button('new', 'New')]) });

    expect(document.activeElement).toBe(document.querySelector('.test-link'));
  });

  it('is on the region of a list that has nothing to take it', () => {
    closeDrawerShownOpen({ grid: false, command: toolbar([button('new', 'New')]) });

    expect(document.activeElement).toBe(paneOf('selector'));
  });

  /** Shows the page with the drawer open over a list of the given state, and closes the drawer. */
  function closeDrawerShownOpen(listState: Record<string, unknown>): void {
    mountDetail({
      content: { controlId: 'selector', module: 'AdaptiveTestList', state: listState },
      parked: null,
      overlay: { controlId: 'drawer', module: 'TLDrawer', state: { open: true, title: 'Ticket 1', anchor: 'container' } },
      breadcrumb: null,
    });
    act(() => sse.deliver('drawer', { open: false }));
  }

  it('stays where the user has put it meanwhile', () => {
    const elsewhere = document.body.appendChild(document.createElement('button'));
    drillIn('.test-grid');
    act(() => elsewhere.focus());

    act(() => sse.deliver(DETAIL_ID, BACK));

    expect(document.activeElement).toBe(elsewhere);
    elsewhere.remove();
  });

  it('waits for the question that covers the list', async () => {
    drillIn('.test-grid');
    act(() => document.querySelector<HTMLElement>('.tl-adaptive-detail__commands button')!.focus());
    const element = document.createElement('div');
    element.setAttribute(MOUNT_ATTRIBUTE, 'question');
    document.body.appendChild(element);
    act(() => mount('question', 'AdaptiveTestQuestion', {}, 'w', '/ctx'));
    const inQuestion = document.activeElement;
    expect(element.contains(inQuestion)).toBe(true);

    act(() => sse.deliver(DETAIL_ID, BACK));
    expect(document.activeElement).toBe(inQuestion);

    act(() => unmount('question'));
    element.remove();
    await settle();
    expect(document.activeElement).toBe(grid());
  });

  it('is in the list when the drawer over it closes and the element it was opened from is gone', () => {
    const drawer = { controlId: 'drawer', module: 'TLDrawer', state: { open: false, anchor: 'container' } };
    mountDetail({ content: list(), parked: null, overlay: drawer, breadcrumb: null });
    const row = grid().parentElement!.appendChild(document.createElement('button'));
    act(() => row.focus());
    act(() => sse.deliver('drawer', { open: true, title: 'Milestone 1', toolbar: toolbar([button('delete', 'Delete')]) }));
    act(() => document.querySelector<HTMLElement>('.tl-titlebar__actions button')!.focus());

    row.remove();
    act(() => sse.deliver('drawer', { open: false, toolbar: null }));

    expect(document.activeElement).toBe(grid());
  });

  it('is in the list of the level before, when the link back stays for the levels above', () => {
    mountNested();
    openInner('.test-grid');
    const link = document.querySelector<HTMLElement>('.tl-adaptive-detail__back')!;
    act(() => link.focus());

    act(() => {
      sse.deliver('inner', { content: list(), parked: null });
      sse.deliver(DETAIL_ID, { breadcrumb: LEVELS });
    });

    expect(link.isConnected).toBe(true);
    expect(document.activeElement).toBe(grid());
  });

  it('is in the list of the level before, when the toolbar of the bar has taken it from the command that deleted the object', async () => {
    mountNested();
    openInner('.test-grid');
    act(() => sse.deliver(DETAIL_ID, { toolbar: toolbar([button('delete-inner', 'Delete sensor')]) }));
    act(() => document.querySelector<HTMLElement>('.tl-adaptive-detail__commands button')!.focus());

    act(() => sse.deliver('commands', { groups: [{ name: 'g0', display: 'inline', items: [button('delete-outer', 'Delete')] }] }));
    await act(settle);
    expect(document.activeElement).toBe(document.querySelector('.tl-adaptive-detail__commands .tl-toolbar'));

    act(() => {
      sse.deliver('inner', { content: list(), parked: null });
      sse.deliver(DETAIL_ID, { breadcrumb: LEVELS });
    });
    expect(document.activeElement).toBe(grid());
  });

  it('is left alone when the width changes', () => {
    drillIn('.test-grid');
    act(() => (document.activeElement as HTMLElement).blur());

    act(() => sse.deliver(DETAIL_ID, { ...BACK, content: content('split') }));

    expect(document.activeElement).toBe(document.body);
  });
});

/** Shows the detail of the outer level, a nested element showing its list. */
function mountNested(): void {
  mountDetail({
    content: { controlId: 'inner', module: 'TLAdaptiveDetail', state: { content: list(), parked: null } },
    parked: content('sites'), breadcrumb: LEVELS, toolbar: null,
  });
}

/** Opens the detail of the nested element while the given element has the focus. */
function openInner(focused: string): void {
  act(() => document.querySelector<HTMLElement>(focused)!.focus());
  act(() => {
    sse.deliver('inner', { content: content('sensor'), parked: list() });
    sse.deliver(DETAIL_ID, { breadcrumb: [...LEVELS, { depth: 2, label: 'Sensor 1' }] });
  });
}

describe('the focus of a command when the detail shows another object', () => {
  beforeEach(() => {
    vi.spyOn(Element.prototype, 'getClientRects').mockReturnValue([new DOMRect()] as unknown as DOMRectList);
  });
  afterEach(() => {
    vi.restoreAllMocks();
  });

  const link = () => document.querySelector<HTMLElement>('.tl-adaptive-detail__back')!;
  const command = () => document.querySelector<HTMLElement>('.tl-adaptive-detail__commands button')!;
  const bar = () => document.querySelector<HTMLElement>('.tl-adaptive-detail__commands .tl-toolbar')!;

  /** Shows the detail of an object, with the focus on its command. */
  function showFocused(): void {
    mountDetail(shown());
    act(() => command().focus());
  }

  /** Opens a question over the page, and answers how it is closed. */
  function ask(): () => void {
    const element = document.createElement('div');
    element.setAttribute(MOUNT_ATTRIBUTE, 'question');
    document.body.appendChild(element);
    act(() => mount('question', 'AdaptiveTestQuestion', {}, 'w', '/ctx'));
    expect(element.contains(document.activeElement)).toBe(true);
    return () => {
      act(() => unmount('question'));
      element.remove();
    };
  }

  it('goes to the link back', async () => {
    showFocused();

    act(() => sse.deliver(DETAIL_ID, { subject: 1 }));
    await act(settle);
    expect(document.activeElement).toBe(link());

    act(() => command().focus());
    act(() => sse.deliver(DETAIL_ID, { subject: 2 }));
    await act(settle);
    expect(document.activeElement).toBe(link());
  });

  it.each([
    ['before', true],
    ['after', false],
  ])('goes to the link back when the object changes %s the question of the command closes', async (_name, isChangeFirst) => {
    showFocused();
    const close = ask();

    if (isChangeFirst) {
      const inQuestion = document.activeElement;
      act(() => sse.deliver(DETAIL_ID, { subject: 1 }));
      await act(settle);
      expect(document.activeElement).toBe(inQuestion);
      close();
    } else {
      close();
      await act(settle);
      expect(document.activeElement).toBe(command());
      act(() => sse.deliver(DETAIL_ID, { subject: 1 }));
    }
    await act(settle);

    expect(document.activeElement).toBe(link());
  });

  it('goes to the link back when the command is disabled for the other object, or all of them are gone', async () => {
    showFocused();
    act(() => {
      sse.deliver('delete', { disabled: true });
      sse.deliver(DETAIL_ID, { subject: 1 });
    });
    await act(settle);
    expect(document.activeElement).toBe(link());

    act(() => sse.deliver('delete', { disabled: false }));
    act(() => command().focus());
    act(() => sse.deliver('delete', { disabled: true }));
    await act(settle);
    expect(document.activeElement).toBe(bar());
    act(() => sse.deliver(DETAIL_ID, { subject: 2 }));
    await act(settle);
    expect(document.activeElement).toBe(link());

    act(() => sse.deliver('delete', { disabled: false }));
    act(() => command().focus());
    act(() => sse.deliver(DETAIL_ID, { subject: 3, toolbar: null }));
    await act(settle);
    expect(document.activeElement).toBe(link());
  });

  it('stays at the toolbar while the object is the same', async () => {
    showFocused();
    act(() => sse.deliver(DETAIL_ID, { breadcrumb: [LEVELS[0], { depth: 1, label: 'Renamed' }] }));
    await act(settle);
    expect(document.activeElement).toBe(command());

    act(() => sse.deliver('delete', { disabled: true }));
    await act(settle);
    expect(document.activeElement).toBe(bar());
  });

  it('goes to the link back when the last command disappears for the same object', async () => {
    showFocused();

    act(() => sse.deliver(DETAIL_ID, { toolbar: null }));
    await act(settle);

    expect(document.activeElement).toBe(link());
  });

  it('stays where the user or the command has put it', async () => {
    mountDetail({ ...shown(), content: { controlId: 'form', module: 'AdaptiveTestForm', state: {} } });
    const field = document.querySelector<HTMLElement>('.test-field')!;
    act(() => command().focus());
    act(() => field.focus());
    act(() => sse.deliver(DETAIL_ID, { subject: 1 }));
    await act(settle);
    expect(document.activeElement).toBe(field);

    act(() => command().focus());
    act(() => command().blur());
    act(() => sse.deliver(DETAIL_ID, { subject: 2 }));
    await act(settle);
    expect(document.activeElement).toBe(document.body);
  });

  it('goes to the close button in the head of the drawer', async () => {
    const drawer = {
      controlId: 'drawer', module: 'TLDrawer',
      state: { open: true, anchor: 'container', title: 'Milestone 1', toolbar: toolbar([button('delete', 'Delete')]) },
    };
    mountDetail({ content: list(), parked: null, overlay: drawer, breadcrumb: null });
    const inHead = () => document.querySelector<HTMLElement>('.tl-titlebar__actions button')!;
    const closeButton = () => document.querySelector<HTMLElement>('.tl-titlebar')!.lastElementChild;
    act(() => inHead().focus());
    act(() => sse.deliver(DETAIL_ID, { subject: 1 }));
    await act(settle);
    expect(document.activeElement).toBe(closeButton());

    act(() => inHead().focus());
    const close = ask();
    act(() => sse.deliver(DETAIL_ID, { subject: 2 }));
    close();
    await act(settle);
    expect(document.activeElement).toBe(closeButton());

    const grid = document.querySelector<HTMLElement>('.test-grid')!;
    act(() => grid.focus());
    act(() => sse.deliver(DETAIL_ID, { subject: 3 }));
    await act(settle);
    expect(document.activeElement).toBe(grid);
  });
});

describe('the focus when the width crosses the threshold', () => {
  beforeEach(() => {
    vi.spyOn(Element.prototype, 'getClientRects').mockReturnValue([new DOMRect()] as unknown as DOMRectList);
  });
  afterEach(() => {
    vi.restoreAllMocks();
    document.querySelector('.test-elsewhere')?.remove();
  });

  const byClass = (name: string) => document.querySelector<HTMLElement>('.' + name)!;
  const focus = (name: string) => act(() => byClass(name).focus());
  /** A list built anew: another control. */
  const rebuilt = { ...list(), controlId: 'rebuilt' };
  const drawer = {
    controlId: 'drawer', module: 'TLDrawer',
    state: { open: true, anchor: 'container', title: 'Milestone 1', toolbar: toolbar([button('delete', 'Delete')]) },
  };
  const WIDE = { content: rebuilt, parked: null, overlay: null, breadcrumb: null, toolbar: null };
  const PHONE = { ...shown(), parked: rebuilt, overlay: null };

  function elsewhere(): HTMLElement {
    const result = document.body.appendChild(document.createElement('button'));
    result.className = 'test-elsewhere';
    act(() => result.focus());
    return result;
  }

  it.each([
    ['link back', 'tl-adaptive-detail__back'],
    ['command', 'tl-button:not(.tl-adaptive-detail__back)'],
  ])('goes from the %s to the list that is shown', (_name, former) => {
    mountDetail(shown());
    focus(former);
    act(() => sse.deliver(DETAIL_ID, WIDE));
    expect(document.activeElement).toBe(byClass('test-grid'));
  });

  it('goes from the search field of the list to the table of the list built anew', () => {
    mountDetail({ content: list(), parked: null, overlay: null, breadcrumb: null });
    focus('test-search');
    act(() => sse.deliver(DETAIL_ID, WIDE));
    expect(document.activeElement).toBe(byClass('test-grid'));
  });

  it('goes to the link back where only the detail is shown', () => {
    mountDetail({ content: list(), parked: null, overlay: null, breadcrumb: null });
    focus('test-grid');
    act(() => sse.deliver(DETAIL_ID, PHONE));
    expect(document.activeElement).toBe(byClass('tl-adaptive-detail__back'));
  });

  it('goes to the close button of the drawer, and from there to the link back', () => {
    mountDetail(shown());
    focus('tl-adaptive-detail__back');
    act(() => sse.deliver(DETAIL_ID, { ...WIDE, overlay: drawer }));
    expect(document.activeElement).toBe(byClass('tl-titlebar').lastElementChild);

    act(() => sse.deliver(DETAIL_ID, { ...PHONE, parked: list() }));
    expect(document.activeElement).toBe(byClass('tl-adaptive-detail__back'));
  });

  describe('and the list and the detail are taken along', () => {
    const phone = shown();
    const taken = { ...drawer, state: { ...drawer.state, child: phone.content } };
    const wide = { ...WIDE, content: phone.parked, overlay: taken };

    it('goes to the close button of the drawer, and from there to the link back', () => {
      mountDetail(phone);
      focus('tl-adaptive-detail__back');
      act(() => sse.deliver(DETAIL_ID, wide));
      expect(document.activeElement).toBe(byClass('tl-titlebar').lastElementChild);
      act(() => sse.deliver(DETAIL_ID, { ...phone, overlay: null }));
      expect(document.activeElement).toBe(byClass('tl-adaptive-detail__back'));
    });

    it('stays elsewhere', () => {
      mountDetail(phone);
      const outside = elsewhere();
      act(() => sse.deliver(DETAIL_ID, wide));
      expect.soft(document.activeElement, 'wide').toBe(outside);
      act(() => outside.focus());
      act(() => sse.deliver(DETAIL_ID, { ...phone, overlay: null }));
      expect.soft(document.activeElement, 'phone').toBe(outside);
    });

    it('is not taken when nothing had it', () => {
      mountDetail(phone);
      act(() => sse.deliver(DETAIL_ID, wide));
      expect.soft(document.activeElement, 'wide').toBe(document.body);
      act(() => (document.activeElement as HTMLElement).blur());
      act(() => sse.deliver(DETAIL_ID, { ...phone, overlay: null }));
      expect.soft(document.activeElement, 'phone').toBe(document.body);
    });

    it.each(['drawer', 'container inside'])('shows them with their state from the %s, and later changes arrive', (display) => {
      // The server sends the present state of what it moves.
      const moving = (text: string) => ({ controlId: 'moving', module: 'AdaptiveTestText', state: { text } });
      const narrow = (text: string) => ({ ...phone, content: moving(text), overlay: null });
      const broad = (text: string) => display === 'drawer'
        ? { ...wide, overlay: { ...drawer, state: { ...drawer.state, child: moving(text) } } }
        : { ...WIDE, content: { controlId: 'pages', module: 'AdaptiveTestPages', state: { page: moving(text) } } };
      const text = () => document.getElementById('moving')!.textContent;
      mountDetail(narrow('first'));
      let n = 0;
      for (const place of [broad, narrow, broad, narrow]) {
        n++;
        act(() => sse.deliver(DETAIL_ID, place('moved ' + n)));
        expect(text()).toBe('moved ' + n);
        act(() => sse.deliver('moving', { text: 'changed ' + n }));
        expect(text()).toBe('changed ' + n);
        expect(document.querySelectorAll('#moving')).toHaveLength(1);
      }
    });
  });

  it('stays elsewhere, also when an open drawer comes and goes', () => {
    mountDetail(shown());
    const outside = elsewhere();
    act(() => sse.deliver(DETAIL_ID, { ...WIDE, overlay: drawer }));
    expect(document.activeElement).toBe(outside);
    act(() => sse.deliver(DETAIL_ID, { ...PHONE, parked: list() }));
    expect(document.activeElement).toBe(outside);
    act(() => sse.deliver(DETAIL_ID, WIDE));
    expect(document.activeElement).toBe(outside);
  });

  it('is not taken when nothing had it', () => {
    mountDetail({ content: list(), parked: null, overlay: null, breadcrumb: null });
    act(() => sse.deliver(DETAIL_ID, PHONE));
    expect(document.activeElement).toBe(document.body);
    act(() => sse.deliver(DETAIL_ID, { ...WIDE, content: list(), overlay: drawer }));
    expect(document.activeElement).toBe(document.body);
  });

  it('waits for the question that covers the element', async () => {
    mountDetail(shown());
    focus('tl-adaptive-detail__back');
    const element = document.createElement('div');
    element.setAttribute(MOUNT_ATTRIBUTE, 'question');
    document.body.appendChild(element);
    act(() => mount('question', 'AdaptiveTestQuestion', {}, 'w', '/ctx'));
    const inQuestion = document.activeElement;
    act(() => sse.deliver(DETAIL_ID, { ...WIDE, overlay: drawer }));
    expect(document.activeElement).toBe(inQuestion);

    act(() => unmount('question'));
    element.remove();
    await act(settle);
    expect(document.activeElement).toBe(byClass('tl-titlebar').lastElementChild);
  });
});

describe('the focus when the detail opens', () => {
  const link = () => document.querySelector<HTMLElement>('.tl-adaptive-detail__back');

  function mountList(): void {
    mountDetail({ content: list(), parked: null, overlay: null, breadcrumb: null });
  }

  it('is on the link back when it was in the list', () => {
    mountList();
    act(() => document.querySelector<HTMLElement>('.test-grid')!.focus());

    act(() => sse.deliver(DETAIL_ID, shown()));

    expect(document.activeElement).toBe(link());
  });

  it('is on the link back in the bar of the outermost element when a nested detail opens', () => {
    mountNested();
    openInner('.test-grid');

    expect(link()!.getAttribute('aria-label')).toBe('Back to Milestone 1');
    expect(document.activeElement).toBe(link());
  });

  it('stays in a field of the detail that has taken it', () => {
    mountList();
    act(() => sse.deliver(DETAIL_ID, {
      ...shown(), content: { controlId: 'form', module: 'AdaptiveTestForm', state: {} },
    }));

    expect(document.activeElement).toBe(document.querySelector('.test-field'));
  });

  it('stays outside the element', () => {
    const elsewhere = document.body.appendChild(document.createElement('button'));
    mountList();
    act(() => elsewhere.focus());

    act(() => sse.deliver(DETAIL_ID, shown()));

    expect(document.activeElement).toBe(elsewhere);
    elsewhere.remove();
  });

  it('returns to the menu a command was started from after its question, not to the link back', async () => {
    mountList();
    act(() => document.querySelector<HTMLElement>('.test-grid')!.focus());
    act(() => sse.deliver(DETAIL_ID, shown({
      controlId: 'commands',
      module: 'TLToolbar',
      state: { groups: [{ name: 'More', display: 'menu', items: [button('copy', 'Copy'), button('delete', 'Delete')] }] },
    })));
    expect(document.activeElement).toBe(link());
    const trigger = document.querySelector<HTMLElement>('.tl-adaptive-detail__commands [aria-haspopup]')!;

    act(() => {
      trigger.dispatchEvent(new MouseEvent('mousedown', { bubbles: true, cancelable: true }));
      trigger.click();
    });
    act(() => document.getElementById('delete')!.click());
    const element = document.createElement('div');
    element.setAttribute(MOUNT_ATTRIBUTE, 'question');
    document.body.appendChild(element);
    act(() => mount('question', 'AdaptiveTestQuestion', {}, 'w', '/ctx'));
    expect(element.contains(document.activeElement)).toBe(true);
    act(() => unmount('question'));
    element.remove();
    await act(settle);

    expect(document.activeElement).toBe(trigger);
  });

  it('is not on a command of another page that opens with its detail in place of this one', () => {
    // React keeps the elements of a page for the same components of the page shown instead.
    const page = (id: string, command: string) => ({
      controlId: id,
      module: 'TLAdaptiveDetail',
      state: {
        content: content(id + '-detail'), parked: content(id + '-list'), breadcrumb: LEVELS,
        toolbar: { ...toolbar([button(id + '-command', command)]), controlId: id + '-toolbar' },
      },
    });
    const element = document.createElement('div');
    element.setAttribute(MOUNT_ATTRIBUTE, DETAIL_ID);
    document.body.appendChild(element);
    act(() => mount(DETAIL_ID, 'AdaptiveTestPages', { page: page('board', 'Show in ticket list') }, 'w', '/ctx'));
    const command = document.querySelector<HTMLElement>('.tl-adaptive-detail__commands button')!;
    act(() => command.focus());

    act(() => sse.deliver(DETAIL_ID, { page: page('tickets', 'Delete') }));

    expect(document.querySelector('.tl-adaptive-detail__commands')!.textContent).toBe('Delete');
    expect(command.isConnected).toBe(false);
    expect(document.activeElement).toBe(link());
  });
});
