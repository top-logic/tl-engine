import { afterAll, afterEach, beforeAll, describe, expect, it, vi } from 'vitest';
import { act } from 'react';

/** The SSE listeners subscribed by the bridge, by control ID. */
const sseListeners = vi.hoisted(() => new Map<string, Set<(data: Record<string, unknown>) => void>>());

vi.mock('../bridge/sse-client', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../bridge/sse-client')>()),
  connect: () => {},
  subscribe: (controlId: string, listener: (data: Record<string, unknown>) => void) => {
    sseListeners.set(controlId, (sseListeners.get(controlId) ?? new Set()).add(listener));
  },
  unsubscribe: (controlId: string, listener: (data: Record<string, unknown>) => void) => {
    sseListeners.get(controlId)?.delete(listener);
  },
}));

// The bridge first, as the page loads it: the bridge entry reaches it through modules that the SSE client imports
// as well, and these must see the mocked SSE client.
import { MOUNT_ATTRIBUTE, findMountPoint, mount, unmount } from '../bridge/tl-react-bridge';
import { React, register, registerPart, SurfaceProvider, TLChild, TOOLTIP_ATTR, useButtonDefaults } from 'tl-react-bridge';
import type { TLCellProps } from 'tl-react-bridge';
import TLPanel from './TLPanel';
import TLStack from './TLStack';
import ButtonPart from './button/ButtonPart';
import CardPart from './card/CardPart';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

const PANEL_ID = 'panel';

/** The explanation of what the panel shows. */
const EXPLANATION = 'The people who contributed.';

/** The name of the help and info icon for assistive technology, the fallback of its translation. */
const HELP_NAME = 'Help';

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  // The DOM observer of the bridge looks for mounts below a removed element with CSS.escape, which jsdom does not
  // implement. The control IDs of the tests need no escaping.
  if (typeof globalThis.CSS === 'undefined') {
    globalThis.CSS = { escape: (value: string) => value } as unknown as typeof CSS;
  }
  register('TLPanel', TLPanel);
  register('TLStack', TLStack);
  register('HeadChild', HeadChild);
  register('CountingChild', CountingChild);
  registerPart('Button', ButtonPart);
  registerPart('Card', CardPart);
  // The panel fetches the labels of its buttons; the server answers with none.
  vi.stubGlobal('fetch', vi.fn(async () =>
    new Response('{}', { status: 200, headers: { 'Content-Type': 'application/json' } })));
});

afterEach(async () => {
  act(() => unmount(PANEL_ID));
  findMountPoint(PANEL_ID)?.remove();
  await settle();
});

afterAll(async () => {
  // The bridge entry adds a tooltip host to the page. It goes while the test environment exists, so that the DOM
  // observer of the bridge does not see its removal by the teardown of the environment.
  document.body.replaceChildren();
  await settle();
});

/** Lets the DOM observer of the bridge and the translations the panel asked for settle. */
async function settle(): Promise<void> {
  await act(async () => {
    for (let round = 0; round < 5; round++) {
      await new Promise<void>(resolve => setTimeout(resolve, 0));
    }
  });
}

/** A child of the head, showing the defaults its container gives to buttons. */
const HeadChild: React.FC<TLCellProps> = ({ controlId }) => {
  const defaults = useButtonDefaults();
  return <span id={controlId} data-appearance={defaults.appearance} data-small={String(defaults.small)}>{controlId}</span>;
};

/** The descriptor of a {@link HeadChild} with the given ID. */
function headChild(controlId: string): Record<string, unknown> {
  return { controlId, module: 'HeadChild', state: {} };
}

/** Content of the panel with a state of its own, which is lost when the content is mounted anew. */
const CountingChild: React.FC<TLCellProps> = ({ controlId }) => {
  const [count, setCount] = React.useState(0);
  return <button id={controlId} onClick={() => setCount(n => n + 1)}>{count}</button>;
};

/** Patches the state of the mounted panel, as the server does. */
function patchPanel(patch: Record<string, unknown>): void {
  act(() => sseListeners.get(PANEL_ID)!.forEach(listener => listener(patch)));
}

/** The commands sent to the server, taken from the requests of the bridge. */
function sentCommands(): string[] {
  return vi.mocked(fetch).mock.calls
    .map(call => call[1]?.body)
    .filter((body): body is string => typeof body === 'string');
}

/** Mounts a panel around an empty column, with the given state. */
async function mountPanel(state: Record<string, unknown>): Promise<void> {
  const element = document.createElement('div');
  element.setAttribute(MOUNT_ATTRIBUTE, PANEL_ID);
  document.body.appendChild(element);
  act(() => mount(PANEL_ID, 'TLPanel', {
    child: { controlId: 'body', module: 'TLStack', state: { children: [] } },
    ...state,
  }, 'w', '/ctx'));
  await settle();
}

function root(): HTMLElement {
  return document.querySelector<HTMLElement>('.tl-panel')!;
}

/** The attributes of the element besides its classes, by name. */
function attributesOf(element: HTMLElement): Record<string, string> {
  return Object.fromEntries(Array.from(element.attributes)
    .filter(attribute => attribute.name !== 'class')
    .map(attribute => [attribute.name, attribute.value]));
}

/** The classes of the children of the element, in their order. */
function childClasses(element: HTMLElement): string[] {
  return Array.from(element.children).map(child => child.className);
}

function title(): HTMLElement | null {
  return root().querySelector<HTMLElement>('.tl-titlebar__title');
}

function helpText(): HTMLElement | null {
  return root().querySelector<HTMLElement>('.tl-panel__help-text');
}

describe('the explanation of a panel', () => {
  it('is the tooltip of the title, without icon while the content is not edited', async () => {
    await mountPanel({ title: 'Contributors', explanation: EXPLANATION });

    expect(title()!.getAttribute(TOOLTIP_ATTR)).toBe(`text:${EXPLANATION}`);
    expect(root().querySelector('.tl-titlebar__explanation')).toBeNull();
    expect(root().querySelector('.tl-panel__info')).toBeNull();
    expect(helpText()).toBeNull();
  });

  it('is offered by a help icon beside the title in edit mode, which discloses it as help text', async () => {
    await mountPanel({ title: 'Contributors', explanation: EXPLANATION, explanationHelp: true });

    expect(title()!.getAttribute(TOOLTIP_ATTR)).toBe(`text:${EXPLANATION}`);
    const help = root().querySelector<HTMLElement>('.tl-titlebar__explanation > .tl-titlebar__help')!;
    expect(help.tagName).toBe('BUTTON');
    expect(help.getAttribute(TOOLTIP_ATTR)).toBe(`text:${EXPLANATION}`);
    expect(help.getAttribute('aria-label')).toBe(HELP_NAME);
    expect(help.getAttribute('aria-expanded')).toBe('false');
    expect(help.getAttribute('aria-controls')).toBe(helpText()!.id);
    expect(helpText()!.hidden).toBe(true);

    act(() => help.click());

    expect(helpText()!.hidden).toBe(false);
    expect(helpText()!.textContent).toBe(EXPLANATION);
    expect(help.getAttribute('aria-expanded')).toBe('true');
  });

  it('is shown through an info icon beside the content of a panel without title', async () => {
    await mountPanel({ explanation: EXPLANATION });

    expect(root().querySelector('.tl-titlebar')).toBeNull();
    const row = root().querySelector<HTMLElement>(':scope > .tl-panel__explained')!;
    expect(row.querySelector(':scope > .tl-panel__body')).not.toBeNull();
    const icon = row.querySelector<HTMLElement>(':scope > .tl-panel__info > .tl-panel__help')!;
    expect(icon.getAttribute('role')).toBe('img');
    expect(icon.getAttribute(TOOLTIP_ATTR)).toBe(`text:${EXPLANATION}`);
    expect(icon.getAttribute('aria-label')).toBe(HELP_NAME);
  });

  it('is shown through an info icon in the head of a panel without title but with a toolbar', async () => {
    await mountPanel({
      explanation: EXPLANATION,
      explanationHelp: true,
      toolbar: { controlId: 'toolbar', module: 'TLStack', state: { children: [] } },
    });

    expect(root().querySelector('.tl-titlebar__title')).toBeNull();
    expect(root().querySelector(':scope > .tl-panel__explained')!.childElementCount).toBe(1);
    expect(root().querySelector('.tl-panel__info')).toBeNull();
    const head = root().querySelector<HTMLElement>(':scope > .tl-titlebar')!;
    const info = head.querySelector<HTMLElement>(':scope > .tl-titlebar__explanation')!;
    expect(info.nextElementSibling!.classList.contains('tl-titlebar__actions')).toBe(true);
    const icon = info.querySelector<HTMLElement>(':scope > .tl-titlebar__help')!;
    expect(icon.getAttribute(TOOLTIP_ATTR)).toBe(`text:${EXPLANATION}`);
    expect(helpText()!.hidden).toBe(true);

    act(() => icon.click());

    expect(helpText()!.hidden).toBe(false);
  });

  it('discloses the help text from the info icon of a panel without title in edit mode', async () => {
    await mountPanel({ explanation: EXPLANATION, explanationHelp: true });

    const icon = root().querySelector<HTMLElement>('.tl-panel__info > .tl-panel__help')!;
    expect(icon.tagName).toBe('BUTTON');
    expect(helpText()!.hidden).toBe(true);

    act(() => icon.click());

    expect(helpText()!.hidden).toBe(false);
  });

  it('keeps the content mounted when the head of a panel without title appears and disappears', async () => {
    const toolbar = { controlId: 'toolbar', module: 'TLStack', state: { children: [] } };
    await mountPanel({ explanation: EXPLANATION, child: { controlId: 'counting', module: 'CountingChild', state: {} } });
    const content = document.getElementById('counting')!;
    act(() => content.click());

    patchPanel({ toolbar });
    expect(root().querySelector(':scope > .tl-titlebar > .tl-titlebar__explanation > .tl-titlebar__help')).not.toBeNull();
    expect(root().querySelector('.tl-panel__info')).toBeNull();
    expect(document.getElementById('counting')!.textContent).toBe('1');
    act(() => document.getElementById('counting')!.click());

    patchPanel({ toolbar: null });
    expect(root().querySelector(':scope > .tl-titlebar')).toBeNull();
    expect(root().querySelector(':scope > .tl-panel__explained > .tl-panel__info > .tl-panel__help')).not.toBeNull();
    expect(document.getElementById('counting')!.textContent).toBe('2');
    expect(document.getElementById('counting')).toBe(content);
  });

  it('keeps the content mounted when a panel without title is offered maximizing it', async () => {
    await mountPanel({ explanation: EXPLANATION, child: { controlId: 'counting', module: 'CountingChild', state: {} } });
    const content = document.getElementById('counting')!;

    patchPanel({ showMaximize: true });
    patchPanel({ expansionState: 'MAXIMIZED' });
    patchPanel({ expansionState: 'NORMALIZED' });

    expect(document.getElementById('counting')).toBe(content);
  });

  it('leaves the head alone of a minimized panel without title', async () => {
    await mountPanel({ explanation: EXPLANATION, showMinimize: true, expansionState: 'MINIMIZED' });

    expect(Array.from(root().children).map(child => child.className)).toEqual(['tl-titlebar']);
  });

  it('needs no element around the content of a panel with a title', async () => {
    await mountPanel({ title: 'Contributors', explanation: EXPLANATION });

    expect(root().querySelector(':scope > .tl-panel__body')).not.toBeNull();
  });

  it('is absent without explanation', async () => {
    await mountPanel({ title: 'Contributors', explanationHelp: true });

    expect(title()!.hasAttribute(TOOLTIP_ATTR)).toBe(false);
    expect(root().querySelector('.tl-titlebar__explanation')).toBeNull();
    expect(root().querySelector('.tl-panel__explained')).toBeNull();
    expect(root().querySelector('.tl-panel__info')).toBeNull();
    expect(helpText()).toBeNull();
  });
});

/** The name of the button maximizing the panel, the fallback of its translation. */
const MAXIMIZE_NAME = 'Maximize';

/** The name of the button restoring a maximized panel, the fallback of its translation. */
const RESTORE_NAME = 'Restore';

/** Makes the window one of the given display class. */
function displayClass(compact: boolean): void {
  vi.stubGlobal('matchMedia', (query: string) => ({
    matches: compact, media: query, addEventListener: () => {}, removeEventListener: () => {},
  }));
}

function headButton(name: string): HTMLElement | null {
  return root().querySelector<HTMLElement>(`.tl-titlebar__buttons [aria-label="${name}"]`);
}

describe('maximizing a panel', () => {
  afterEach(() => displayClass(false));

  it('is offered in the regular display class', async () => {
    displayClass(false);
    await mountPanel({ title: 'Preview', showMaximize: true });

    expect(headButton(MAXIMIZE_NAME)).not.toBeNull();
  });

  it('is not offered in the compact display class, where the panel fills the screen anyway', async () => {
    displayClass(true);
    await mountPanel({ title: 'Preview', showMaximize: true });

    expect(headButton(MAXIMIZE_NAME)).toBeNull();
    expect(root().querySelector('.tl-titlebar__buttons')).toBeNull();
  });

  it('can be undone in the compact display class', async () => {
    displayClass(true);
    await mountPanel({ title: 'Preview', showMaximize: true, expansionState: 'MAXIMIZED' });

    expect(headButton(RESTORE_NAME)).not.toBeNull();
  });
});

/** The name of the button opening the panel in a window of its own, the fallback of its translation. */
const POP_OUT_NAME = 'Open in a window of its own';

/** The name of the button bringing the panel back to the main window, the fallback of its translation. */
const DOCK_NAME = 'Bring back to the main window';

describe('opening a panel in a window of its own', () => {
  afterEach(() => displayClass(false));

  it('is offered in the regular display class', async () => {
    displayClass(false);
    await mountPanel({ title: 'Preview', showPopOut: true });

    expect(headButton(POP_OUT_NAME)).not.toBeNull();
  });

  it('is not offered in the compact display class, where a window would cover the application', async () => {
    displayClass(true);
    await mountPanel({ title: 'Preview', showPopOut: true });

    expect(headButton(POP_OUT_NAME)).toBeNull();
  });

  it('is not offered while the panel is minimized', async () => {
    displayClass(false);
    await mountPanel({ title: 'Preview', showPopOut: true, showMinimize: true, expansionState: 'MINIMIZED' });

    expect(headButton(POP_OUT_NAME)).toBeNull();
  });

  it('is undone by the button of the panel in its window', async () => {
    displayClass(false);
    await mountPanel({ title: 'Preview', showDock: true });

    expect(headButton(DOCK_NAME)).not.toBeNull();
    expect(headButton(POP_OUT_NAME)).toBeNull();
  });

  it('renders a panel whose content is gone without failing', async () => {
    displayClass(false);
    await mountPanel({ title: 'Preview', showPopOut: true, child: null });

    expect(title()?.textContent).toBe('Preview');
  });

  it('leaves no trace of the panel in its place', async () => {
    displayClass(false);
    await mountPanel({ title: 'Preview', showPopOut: true, expansionState: 'HIDDEN' });

    expect(document.querySelector('.tl-panel')).toBeNull();
  });
});

/** The command restoring and maximizing a panel. */
const TOGGLE_MAXIMIZE = 'toggleMaximize';

/** The command opening and minimizing a panel. */
const TOGGLE_MINIMIZE = 'toggleMinimize';

function head(): HTMLElement | null {
  return root().querySelector<HTMLElement>(':scope > .tl-titlebar');
}

function doubleClick(element: Element): void {
  act(() => {
    element.dispatchEvent(new MouseEvent('dblclick', { bubbles: true }));
  });
}

describe('the header content of a panel', () => {
  it('stands between the title area and the toolbar', async () => {
    displayClass(false);
    await mountPanel({
      title: 'Preview',
      titleContent: headChild('title-content'),
      headerContent: headChild('header-content'),
      toolbar: headChild('toolbar'),
      showMaximize: true,
    });

    expect([...head()!.children].map(child => child.classList[0])).toEqual([
      'tl-titlebar__title', 'tl-titlebar__content', 'tl-titlebar__trailing', 'tl-titlebar__actions',
      'tl-titlebar__buttons',
    ]);
    const content = document.getElementById('header-content')!;
    expect(content.parentElement!.classList).toContain('tl-titlebar__trailing');
    expect(content.dataset.appearance).toBe('ghost');
    expect(content.dataset.small).toBe('true');
  });

  it('alone gives the panel a head, without a title', async () => {
    await mountPanel({ headerContent: headChild('header-content') });

    expect([...head()!.children].map(child => child.className)).toEqual(['tl-titlebar__trailing']);
  });

  it('is absent with the head when the panel has nothing to show there', async () => {
    await mountPanel({});

    expect(head()).toBeNull();
  });

  it('keeps a double click, which maximizes on the title', async () => {
    displayClass(false);
    await mountPanel({ title: 'Preview', headerContent: headChild('header-content'), showMaximize: true });
    vi.mocked(fetch).mockClear();

    doubleClick(document.getElementById('header-content')!);
    await settle();
    expect(sentCommands().filter(body => body.includes(TOGGLE_MAXIMIZE))).toEqual([]);

    doubleClick(title()!);
    await settle();
    expect(sentCommands().filter(body => body.includes(TOGGLE_MAXIMIZE))).toHaveLength(1);
  });

  it('keeps a click, which opens a minimized panel on the title', async () => {
    await mountPanel({
      title: 'Preview', headerContent: headChild('header-content'), showMinimize: true, expansionState: 'MINIMIZED',
    });
    vi.mocked(fetch).mockClear();

    act(() => document.getElementById('header-content')!.click());
    await settle();
    expect(sentCommands().filter(body => body.includes(TOGGLE_MINIMIZE))).toEqual([]);

    act(() => title()!.click());
    await settle();
    expect(sentCommands().filter(body => body.includes(TOGGLE_MINIMIZE))).toHaveLength(1);
  });
});

describe('the appearance of a panel', () => {
  it.each(['card', 'elevated-card'])('%s draws it as a card', async appearance => {
    await mountPanel({ title: 'Preview', appearance });

    expect(root().classList).toContain('tl-card');
  });

  it('carries everything the panel has on its root on the card', async () => {
    const state = {
      title: 'Preview', expansionState: 'MAXIMIZED', fill: true, fullLine: true, hoverActions: true, cssClass: 'mine',
    };
    await mountPanel({ ...state, appearance: 'default' });
    const plain = { classes: [...root().classList], attributes: attributesOf(root()), parts: childClasses(root()) };
    act(() => unmount(PANEL_ID));
    findMountPoint(PANEL_ID)?.remove();
    await settle();
    await mountPanel({ ...state, appearance: 'card' });

    expect([...root().classList].sort()).toEqual([...plain.classes, 'tl-card'].sort());
    expect(attributesOf(root())).toEqual(plain.attributes);
    expect(plain.attributes).toEqual({ id: PANEL_ID, 'data-tl-state': 'maximized' });
    expect(childClasses(root())).toEqual(plain.parts);
  });

  it('gives the part Card the level it lies on', async () => {
    const inner = { controlId: 'inner', module: 'TLPanel', state: { title: 'Inner', appearance: 'card' } };
    await mountPanel({ title: 'Outer', appearance: 'card', child: inner });

    expect(root().classList).not.toContain('tl-card--nested');
    expect(document.getElementById('inner')!.classList).toContain('tl-card--nested');
  });

  it('in a dialog: the surface of the dialog, never the nested step', async () => {
    const card = { controlId: 'inner', module: 'TLPanel', state: { title: 'Inner', appearance: 'card' } };
    register('TestDialogSurface', () => (
      <SurfaceProvider value={{ level: 'overlay', inset: 'page' }}><TLChild control={card} /></SurfaceProvider>
    ));
    await mountPanel({ title: 'Outer', child: { controlId: 'dialog', module: 'TestDialogSurface', state: {} } });

    const classes = document.getElementById('inner')!.classList;
    expect(classes).toContain('tl-card--overlay');
    expect(classes).not.toContain('tl-card--nested');
  });

  it('default draws no card', async () => {
    await mountPanel({ title: 'Preview', appearance: 'default' });

    expect(root().classList).not.toContain('tl-card');
  });
});
