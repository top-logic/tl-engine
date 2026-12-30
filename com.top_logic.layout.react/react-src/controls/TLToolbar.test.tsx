import { afterEach, beforeAll, describe, expect, it, vi } from 'vitest';
import { act } from 'react';

vi.mock('../bridge/sse-client', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../bridge/sse-client')>()),
  connect: () => {},
  subscribe: () => {},
  unsubscribe: () => {},
}));

// The bridge first, as the page loads it.
import { MOUNT_ATTRIBUTE, findMountPoint, mount, unmount } from '../bridge/tl-react-bridge';
import { React, register, registerPart, TLChild, ToolbarKeepsLabels, useTLState } from 'tl-react-bridge';
import type { TLCellProps } from 'tl-react-bridge';
import TLToolbar, { COMPACT_WIDTH_PROPERTY } from './TLToolbar';
import TLButton from './TLButton';
import ButtonPart from './button/ButtonPart';
import DividerPart from './divider/DividerPart';
import MenuTriggerPart from './button/MenuTriggerPart';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

const ROOT_ID = 'root';

/** The width of a button showing its label, and of one showing its icon alone, in px. */
const LABELLED = 100;
const ICON_ONLY = 32;

/** The width the host grants the toolbar, in px. */
let available = 0;

/** Holds a toolbar, in a button bar that keeps the labels of its buttons or in a plain container. */
const TestBar: React.FC<TLCellProps> = () => {
  const state = useTLState<{ toolbar: unknown; keepLabels: boolean }>();
  return (
    <ToolbarKeepsLabels.Provider value={state.keepLabels}>
      <div className="tl-button-bar">
        <TLChild control={state.toolbar} />
      </div>
    </ToolbarKeepsLabels.Provider>
  );
};

/** No layout in jsdom: the toolbar is as wide as granted, a unit as wide as its button shows it. */
class InertResizeObserver {
  observe(): void {}
  unobserve(): void {}
  disconnect(): void {}
}

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  vi.stubGlobal('ResizeObserver', InertResizeObserver);
  registerPart('Button', ButtonPart);
  registerPart('Divider', DividerPart);
  registerPart('MenuTrigger', MenuTriggerPart);
  register('TLButton', TLButton);
  register('TLToolbar', TLToolbar);
  register('TestBar', TestBar);
  Element.prototype.getBoundingClientRect = function (this: Element) {
    let width = 0;
    if (this.classList.contains('tl-toolbar')) {
      width = available;
    } else if (this.hasAttribute('data-tlunit')) {
      width = this.querySelector('.tl-button__label') ? LABELLED : ICON_ONLY;
    }
    return { x: 0, y: 0, top: 0, left: 0, right: width, bottom: 0, width, height: 0, toJSON: () => ({}) } as DOMRect;
  };
});

afterEach(() => {
  act(() => unmount(ROOT_ID));
  findMountPoint(ROOT_ID)?.remove();
  document.body.replaceChildren();
});

/** A button control with a label and an icon. */
function button(controlId: string, label: string, state: Record<string, unknown> = {}) {
  return { controlId, module: 'TLButton', state: { label, image: 'css:bi bi-star', displayMode: 'icon-label', ...state } };
}

/** Mounts the footer of a dialog: Analyze (destructive), Compact and Close, collapsing from its leading end. */
function mountFooter(width: number, keepLabels: boolean): void {
  available = width;
  const element = document.createElement('div');
  element.setAttribute(MOUNT_ATTRIBUTE, ROOT_ID);
  document.body.appendChild(element);
  const toolbar = {
    controlId: 'footer',
    module: 'TLToolbar',
    state: {
      overflow: 'leading',
      groups: [{
        name: 'actions',
        display: 'inline',
        items: [button('analyze', 'Analyze', { tone: 'danger' }), button('compact', 'Compact'), button('close', 'Close')],
      }],
    },
  };
  act(() => mount(ROOT_ID, 'TestBar', { toolbar, keepLabels }, 'w', '/ctx'));
}

/** The labels of the buttons shown in the bar itself, not in its overflow menu. */
function shownLabels(): Array<string | null> {
  const bar = document.querySelector('.tl-toolbar')!;
  return [...bar.querySelectorAll<HTMLElement>('[data-tlunit] .tl-button')]
    .map(b => b.querySelector('.tl-button__label')?.textContent ?? null);
}

/** The entries of the overflow menu, which stays mounted while closed. */
function menuEntries(): HTMLElement[] {
  return [...document.querySelectorAll<HTMLElement>('.tl-popover.tl-menu .tl-menu__item')];
}

describe('TLToolbar in a button bar', () => {
  it('shows every button with its label where the bar has room', () => {
    mountFooter(400, true);
    expect(shownLabels()).toEqual(['Analyze', 'Compact', 'Close']);
    expect(document.querySelector('.tl-toolbar')!.hasAttribute('data-tl-compact')).toBe(false);
    expect(menuEntries()).toEqual([]);
  });

  it('keeps the labels where the bar is narrow, and moves the leading button into the overflow menu', () => {
    mountFooter(250, true);
    expect(shownLabels()).toEqual(['Compact', 'Close']);
    expect(document.querySelector('.tl-toolbar')!.hasAttribute('data-tl-compact')).toBe(false);
    const entries = menuEntries();
    expect(entries.map(entry => entry.textContent)).toEqual(['Analyze']);
    // The destructive entry stays marked as such in the menu.
    expect(entries[0].classList.contains('tl-menu__item--danger')).toBe(true);
  });

  it('drops the labels first where the toolbar does not stand in a button bar', () => {
    mountFooter(250, false);
    expect(shownLabels()).toEqual([null, null, null]);
    expect(document.querySelector('.tl-toolbar')!.hasAttribute('data-tl-compact')).toBe(true);
  });

  it('tells its host the width of its icons, whatever it shows', () => {
    const host = () => document.querySelector<HTMLElement>('.tl-button-bar')!;
    mountFooter(1000, false);
    expect(host().style.getPropertyValue(COMPACT_WIDTH_PROPERTY)).toBe(`${3 * ICON_ONLY}px`);
    act(() => unmount(ROOT_ID));
    findMountPoint(ROOT_ID)?.remove();

    mountFooter(ICON_ONLY, false);
    expect(host().style.getPropertyValue(COMPACT_WIDTH_PROPERTY)).toBe(`${3 * ICON_ONLY}px`);
  });
});
