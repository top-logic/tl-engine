import { afterAll, afterEach, beforeAll, describe, expect, it, vi } from 'vitest';
import { act } from 'react';

/** The SSE listeners subscribed by the bridge, by control ID. */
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
    const set = sse.listeners.get(controlId) ?? new Set();
    sse.listeners.set(controlId, set.add(listener));
  },
  unsubscribe: (controlId: string, listener: (data: Record<string, unknown>) => void) => {
    sse.listeners.get(controlId)?.delete(listener);
  },
}));

// The bridge first, as the page loads it.
import { MOUNT_ATTRIBUTE, findMountPoint, mount, unmount } from '../bridge/tl-react-bridge';
import { React, register, registerPart, useDisplayed } from 'tl-react-bridge';
import type { TLCellProps } from 'tl-react-bridge';
import TLAccordion from './TLAccordion';
import TLAdaptiveDetail from './TLAdaptiveDetail';
import TLDeckPane from './TLDeckPane';
import TLDrawer from './TLDrawer';
import TLFloatingAction from './TLFloatingAction';
import TLFormField from './TLFormField';
import TLFormGroup from './TLFormGroup';
import TLPanel from './TLPanel';
import TLSideRail from './TLSideRail';
import TLSideRailSections from './TLSideRailSections';
import TLSplitPanel from './TLSplitPanel';
import TLStack from './TLStack';
import TLTileStack from './TLTileStack';
import TLToolbar from './TLToolbar';
import ButtonPart from './button/ButtonPart';
import CardPart from './card/CardPart';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

const ROOT_ID = 'root';

const PROBE_ID = 'probe';

/** How often the probe was mounted. */
let mounts = 0;

/** A control telling whether it is displayed. */
const Probe: React.FC<TLCellProps> = ({ controlId }) => {
  const displayed = useDisplayed();
  React.useEffect(() => { mounts++; }, []);
  return <div id={controlId} data-displayed={String(displayed)} />;
};

const PROBE = { controlId: PROBE_ID, module: 'Probe', state: {} };

const OTHER = { controlId: 'other', module: 'TLStack', state: { children: [] } };

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  if (typeof globalThis.CSS === 'undefined') {
    globalThis.CSS = { escape: (value: string) => value } as unknown as typeof CSS;
  }
  vi.stubGlobal('ResizeObserver', class {
    observe(): void {}
    unobserve(): void {}
    disconnect(): void {}
  });
  vi.stubGlobal('fetch', vi.fn(async () =>
    new Response('{}', { status: 200, headers: { 'Content-Type': 'application/json' } })));
  registerPart('Button', ButtonPart);
  registerPart('Card', CardPart);
  registerPart('Divider', () => <hr />);
  registerPart('DisclosureToggle', ({ label, onClick }) => <button aria-label={label} onClick={onClick} />);
  registerPart('MenuTrigger', ({ ref, label, onClick }) =>
    <button ref={ref} className="trigger" onClick={onClick}>{label}</button>);
  register('Probe', Probe);
  for (const [name, component] of Object.entries({
    TLAccordion, TLAdaptiveDetail, TLDeckPane, TLDrawer, TLFloatingAction, TLFormField, TLFormGroup, TLPanel,
    TLSideRail, TLSideRailSections, TLSplitPanel, TLStack, TLTileStack, TLToolbar,
  })) {
    register(name, component);
  }
});

afterEach(async () => {
  act(() => unmount(ROOT_ID));
  findMountPoint(ROOT_ID)?.remove();
  await settle();
});

afterAll(async () => {
  document.body.replaceChildren();
  await settle();
});

async function settle(): Promise<void> {
  for (let round = 0; round < 5; round++) {
    await new Promise<void>(resolve => setTimeout(resolve, 0));
  }
}

function mountRoot(module: string, state: Record<string, unknown>): void {
  mounts = 0;
  const element = document.createElement('div');
  element.setAttribute(MOUNT_ATTRIBUTE, ROOT_ID);
  document.body.appendChild(element);
  act(() => mount(ROOT_ID, module, state, 'w', '/ctx'));
}

function displayed(): string | null {
  return document.getElementById(PROBE_ID)!.getAttribute('data-displayed');
}

/** A state holding the probe, the patch that stops displaying it, and the one that displays it again. */
type Row = [name: string, module: string, state: Record<string, unknown>, hide: Record<string, unknown>,
  show: Record<string, unknown>];

/** The containers hiding a part of theirs by a state of their own. */
const PARTS: Row[] = [
  ((section) => ['the section of an accordion', 'TLAccordion',
    section(true), section(false), section(true)] as Row)(
    (expanded: boolean) => ({ sections: [{ id: 's', label: 'S', expanded, content: PROBE }] })),
  ((section) => ['the section of a side rail', 'TLSideRailSections',
    section(true), section(false), section(true)] as Row)(
    (expanded: boolean) => ({ sections: [{ name: 's', label: 'S', expanded, content: PROBE }] })),
  ['the column of a side rail', 'TLSideRail', { sections: [], open: true, body: PROBE }, { open: false }, { open: true }],
  ['the body of a form group', 'TLFormGroup', { children: [PROBE] }, { collapsed: true }, { collapsed: false }],
  ['a form field', 'TLFormField', { label: 'F', field: PROBE }, { visible: false }, { visible: true }],
  ['a drawer', 'TLDrawer', { open: true, child: PROBE }, { open: false }, { open: true }],
  ['a frame of a tile stack', 'TLTileStack', { frames: [PROBE], activeIndex: 0 },
    { frames: [PROBE, OTHER], activeIndex: 1 }, { frames: [PROBE], activeIndex: 0 }],
  ['the selector of an adaptive detail', 'TLAdaptiveDetail', { content: PROBE },
    { content: OTHER, parked: PROBE }, { content: PROBE, parked: null }],
];

/** The containers hidden as a whole by the state every control carries. */
const WHOLE: Row[] = ([
  ['a stack', 'TLStack', { children: [PROBE] }],
  ['a deck', 'TLDeckPane', { activeChild: PROBE }],
  ['a panel', 'TLPanel', { title: 'P', child: PROBE }],
  ['a form group as a whole', 'TLFormGroup', { children: [PROBE] }],
  ['a split panel', 'TLSplitPanel', { orientation: 'horizontal', children: [{ control: PROBE, size: 1, unit: '%' }] }],
] as [string, string, Record<string, unknown>][]).map(
  ([name, module, state]) => [name, module, state, { hidden: true }, { hidden: false }]);

describe('content a container keeps mounted', () => {
  it.each([...PARTS, ...WHOLE])('knows whether it is displayed: %s', (_name, module, state, hide, show) => {
    mountRoot(module, state);
    expect(displayed()).toBe('true');

    act(() => sse.deliver(ROOT_ID, hide));
    expect(displayed()).toBe('false');

    act(() => sse.deliver(ROOT_ID, show));
    expect(displayed()).toBe('true');
    expect(mounts).toBe(1);
  });

  it('is not displayed in a displayed container within one that is not', () => {
    mountRoot('TLStack', {
      children: [{ controlId: 'outer', module: 'TLStack', state: {
        hidden: true, children: [{ controlId: 'inner', module: 'TLPanel', state: { child: PROBE } }],
      } }],
    });
    expect(displayed()).toBe('false');

    act(() => sse.deliver('outer', { hidden: false }));
    expect(displayed()).toBe('true');

    act(() => sse.deliver(PROBE_ID, { hidden: true }));
    expect(displayed()).toBe('false');
  });

  it('is displayed in a menu of a toolbar while the menu is open', () => {
    mountRoot('TLToolbar', {
      groups: [{ name: 'more', display: 'menu', label: 'More', items: [PROBE, OTHER] }],
    });
    expect(displayed()).toBe('false');

    act(() => document.querySelector<HTMLElement>('.trigger')!.click());
    expect(displayed()).toBe('true');
  });

  it('is displayed in a floating action while its actions are shown', () => {
    mountRoot('TLPanel', {
      child: { controlId: 'fab', module: 'TLFloatingAction', state: { triggerLabel: 'Add', actions: [PROBE, OTHER] } },
    });
    expect(displayed()).toBe('false');

    act(() => document.querySelector<HTMLElement>('.tl-fab__main button')!.click());
    expect(displayed()).toBe('true');
  });
});
