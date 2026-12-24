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
import { React, register } from 'tl-react-bridge';
import TLAppBar, { titleHidden } from './TLAppBar';
import TLSlot from './TLSlot';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

const ROOT_ID = 'bar';

/** The width the content of the children needs, and the width their box has, in px. */
let contentWidth = 0;
let boxWidth = 0;

/** The callbacks of the resize observers, called to report a change of the layout. */
const observers: Array<() => void> = [];

/** An input standing in the children of the bar, as a jump field does. */
const TestField: React.FC = () => <input aria-label="Jump to" />;

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  register('TLAppBar', TLAppBar);
  register('TestField', TestField);
  register('TLSlot', TLSlot);
  vi.stubGlobal('ResizeObserver', class {
    constructor(callback: () => void) {
      observers.push(callback);
    }
    observe(): void {}
    disconnect(): void {}
  });
  Object.defineProperty(HTMLElement.prototype, 'scrollWidth', {
    configurable: true,
    get(this: HTMLElement) { return this.classList.contains('tl-app-bar__children') ? contentWidth : 0; },
  });
  Object.defineProperty(HTMLElement.prototype, 'clientWidth', {
    configurable: true,
    get(this: HTMLElement) { return this.classList.contains('tl-app-bar__children') ? boxWidth : 0; },
  });
});

afterEach(() => {
  act(() => unmount(ROOT_ID));
  findMountPoint(ROOT_ID)?.remove();
  observers.length = 0;
});

function mountBar(): HTMLElement {
  const element = document.createElement('div');
  element.setAttribute(MOUNT_ATTRIBUTE, ROOT_ID);
  document.body.appendChild(element);
  act(() => mount(ROOT_ID, 'TLAppBar', {
    title: 'Demo',
    children: [{ controlId: 'field', module: 'TestField', state: {} }],
  }, 'w', '/ctx'));
  return element.querySelector<HTMLElement>('.tl-app-bar__children')!;
}

/** Reports a change of the layout to the observers, as the browser does after a resize. */
function relayout(content: number, box: number): void {
  contentWidth = content;
  boxWidth = box;
  act(() => observers.forEach(callback => callback()));
}

describe('the children of the app bar', () => {
  it('are shown while their content fits their box', () => {
    contentWidth = 160;
    boxWidth = 200;
    const children = mountBar();

    expect(children.getAttribute('data-tl-state')).toBeNull();
    expect(children.hasAttribute('inert')).toBe(false);
  });

  it('are hidden as a whole and unreachable when the bar is too narrow for their content', () => {
    contentWidth = 160;
    boxWidth = 200;
    const children = mountBar();

    relayout(160, 8);

    expect(children.getAttribute('data-tl-state')).toBe('clipped');
    expect(children.hasAttribute('inert')).toBe(true);
  });

  it('come back when the bar is wide enough again', () => {
    contentWidth = 160;
    boxWidth = 8;
    const children = mountBar();
    expect(children.getAttribute('data-tl-state')).toBe('clipped');

    relayout(160, 170);

    expect(children.getAttribute('data-tl-state')).toBeNull();
    expect(children.hasAttribute('inert')).toBe(false);
  });

  it('hold an element without any content while a slot routed into them has no contribution', () => {
    // The design system hides children whose elements are all :empty and lets the title give way
    // (app-bar.css): decided from the content, never from a measured size.
    contentWidth = 0;
    boxWidth = 0;
    const element = document.createElement('div');
    element.setAttribute(MOUNT_ATTRIBUTE, ROOT_ID);
    document.body.appendChild(element);
    act(() => mount(ROOT_ID, 'TLAppBar', {
      title: 'Demo',
      children: [{ controlId: 'slot', module: 'TLSlot', state: { slotName: 'appbar-content', children: [] } }],
    }, 'w', '/ctx'));
    const children = element.querySelector<HTMLElement>('.tl-app-bar__children')!;

    expect(Array.from(children.children).every(child => child.matches(':empty'))).toBe(true);
    expect(children.getAttribute('data-tl-state')).toBeNull();
  });
});

describe('the title of the app bar', () => {
  /** Gives an element the widths the browser would lay out. */
  function size(element: HTMLElement, width: number, scroll = width): HTMLElement {
    Object.defineProperty(element, 'clientWidth', { configurable: true, value: width });
    Object.defineProperty(element, 'scrollWidth', { configurable: true, value: scroll });
    element.getBoundingClientRect = () => ({ width, height: 0, x: 0, y: 0, left: 0, top: 0, right: width, bottom: 0,
      toJSON: () => ({}) }) as DOMRect;
    return element;
  }

  /** A bar 320 px wide with 12 px padding and 8 px gaps: a back link of 74 px, an end of 156 px, and the title. */
  function bar(titleWidth: number, titleText: number): { root: HTMLElement; heading: HTMLElement } {
    const root = size(document.createElement('header'), 320);
    root.style.setProperty('--tl-size-app-bar-title-readable', '48px');
    root.style.paddingLeft = '12px';
    root.style.paddingRight = '12px';
    root.style.columnGap = '8px';
    const heading = size(document.createElement('h1'), titleWidth, titleText);
    const children = size(document.createElement('div'), 74);
    children.className = 'tl-app-bar__children';
    children.style.flexBasis = '164px';
    root.append(heading, children, size(document.createElement('div'), 156));
    document.body.append(root);
    return { root, heading };
  }

  afterEach(() => { document.body.innerHTML = ''; });

  it('is hidden when the bar cuts it below its readable minimum', () => {
    const { root, heading } = bar(18, 120);
    expect(titleHidden(root, heading, false)).toBe(true);
  });

  it('stays shown when it is cut but readable, or whole though short', () => {
    const cut = bar(60, 120);
    expect(titleHidden(cut.root, cut.heading, false)).toBe(false);
    document.body.innerHTML = '';
    const short = bar(30, 30);
    expect(titleHidden(short.root, short.heading, false)).toBe(false);
  });

  it('stays hidden while the room beside the other areas is short, and shows again once it suffices', () => {
    // 320 - 24 padding - 74 children - 156 end - 2 gaps = 50 px: room for the readable minimum.
    const wide = bar(1, 120);
    expect(titleHidden(wide.root, wide.heading, true)).toBe(false);
    document.body.innerHTML = '';
    // A wider end leaves 30 px: the title stays hidden.
    const narrow = bar(1, 120);
    size(narrow.root.lastElementChild as HTMLElement, 176);
    expect(titleHidden(narrow.root, narrow.heading, true)).toBe(true);
  });
});
