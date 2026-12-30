// The wire contract of TLWindow, checked against the MUI adapter.

import { describe, it, expect, vi, afterEach, beforeEach } from 'vitest';
import { screen, cleanup, act, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import React from 'react';
import { register, replacePart, useButtonDefaults } from 'tl-react-bridge';
import type { TLCellProps, ChildControlJson, DisplayClass, WindowStateJson } from 'tl-react-bridge';
import TLButton from '../../../com.top_logic.layout.react/react-src/controls/TLButton';
import TLToolbar from '../../../com.top_logic.layout.react/react-src/controls/TLToolbar';
import MuiButtonAdapter from './MuiButtonAdapter';
import MuiDividerAdapter from './MuiDividerAdapter';
import MuiMenuTriggerAdapter from './MuiMenuTriggerAdapter';
import MuiWindowAdapter from './MuiWindowAdapter';
import { SAFE_AREA_PROBE_ATTR } from './window-frame';
import { CONTROL_ID, childControl, mountAdapter, settle } from './wire-test-support';

/** Command closing the window. */
const CMD_CLOSE = 'close';

/** Command reporting the size the user gave the window. */
const CMD_RESIZE = 'resize';

/** Command making the server forget that size. */
const CMD_RESET_SIZE = 'resetSize';

/** The labels of the title-bar buttons: the keys, as the test stub translates each key to itself. */
const LABEL_CLOSE = 'js.window.close';
const LABEL_MAXIMIZE = 'js.window.maximize';
const LABEL_RESTORE = 'js.window.restore';

/** The ID of the pointer driving a gesture. */
const POINTER = 1;


/** The component name of a stand-in showing the appearance its container gives its buttons. */
const DEFAULTS_PROBE = 'MuiButtonDefaultsProbeWindow';

register(DEFAULTS_PROBE, ({ controlId }: TLCellProps) => <span id={controlId}>{useButtonDefaults().appearance}</span>);

/** A control showing the appearance its container gives its buttons. */
function defaultsProbe(controlId: string): ChildControlJson {
  return { controlId, module: DEFAULTS_PROBE, state: {} } as ChildControlJson;
}

replacePart('Button', MuiButtonAdapter);
replacePart('Divider', MuiDividerAdapter);
replacePart('MenuTrigger', MuiMenuTriggerAdapter);
register('TLButton', TLButton);
register('TLToolbar', TLToolbar);

/** The toolbar of a footer with a button for each label, collapsing from its leading end. */
function footerToolbar(...labels: string[]): ChildControlJson {
  const items = labels.map((label, index) => ({
    controlId: `button-${index}`,
    module: 'TLButton',
    state: { label, image: 'css:bi bi-star', displayMode: 'icon-label' },
  }));
  return {
    controlId: 'footer',
    module: 'TLToolbar',
    state: { overflow: 'leading', groups: [{ name: 'actions', display: 'inline', items }] },
  } as ChildControlJson;
}

function mountWindow(state: Partial<WindowStateJson>, outer?: () => void, displayClass?: DisplayClass) {
  return mountAdapter(MuiWindowAdapter, {
    title: 'Bearbeiten',
    child: childControl('body', 'Name', true),
    ...state,
  }, { displayClass, ...(outer ? { outer: { gesture: 'ESCAPE', onGesture: outer } } : {}) });
}

function windowElement(): HTMLElement {
  return document.getElementById(CONTROL_ID)!;
}

/** Asserts that the window fills the browser window. */
function expectFullscreen() {
  const { position, top, right, bottom, left, width, height, maxWidth, maxHeight } = windowElement().style;
  expect({ position, top, right, bottom, left, width, height, maxWidth, maxHeight }).toEqual({
    position: 'absolute', top: '0px', right: '0px', bottom: '0px', left: '0px',
    width: '', height: '', maxWidth: 'none', maxHeight: 'none',
  });
}

function pressEscape() {
  (document.activeElement ?? document.body).dispatchEvent(
    new KeyboardEvent('keydown', { key: 'Escape', bubbles: true, cancelable: true }));
}

/**
 * Dispatches a pointer event of the main button at the given point (jsdom has no PointerEvent: a
 * mouse event of the pointer type, carrying the pointer ID).
 */
function pointer(target: Element, type: string, x: number, y: number) {
  const event = new MouseEvent(type, { bubbles: true, cancelable: true, button: 0, clientX: x, clientY: y });
  Object.defineProperty(event, 'pointerId', { value: POINTER });
  act(() => {
    target.dispatchEvent(event);
  });
}

/** Drags the given handle by the given distance with the main button. */
function drag(handle: Element, dx: number, dy: number) {
  pointer(handle, 'pointerdown', 0, 0);
  pointer(handle, 'pointermove', dx, dy);
  pointer(handle, 'pointerup', dx, dy);
}

/** The size of a phone in landscape, and the maximum width its stylesheet gives a window there. */
const SCREEN_WIDTH = 844;
const SCREEN_HEIGHT = 390;
const MAX_WIDTH = 750;

/** The safe area beside the Dynamic Island and the rounded corners, on each side in landscape. */
const SIDE_INSET = (SCREEN_WIDTH - MAX_WIDTH) / 2;

/** The safe areas at the edges of the screen, in pixels. */
interface SafeArea {
  top: number;
  right: number;
  bottom: number;
  left: number;
}

/**
 * A browser window of the given size, whose stylesheet gives the window the given maximum width,
 * on a screen with the given safe areas: the values that CSS computes from env(), which jsdom
 * cannot.
 */
function onScreen(width: number, height: number, maxWidth: number, area: SafeArea) {
  vi.stubGlobal('innerWidth', width);
  vi.stubGlobal('innerHeight', height);
  const computed = window.getComputedStyle.bind(window);
  vi.stubGlobal('getComputedStyle', (element: Element, pseudo?: string | null) => {
    const style = computed(element, pseudo);
    const values: Record<string, string> = element === windowElement() ? { maxWidth: maxWidth + 'px' }
      : element.hasAttribute(SAFE_AREA_PROBE_ATTR) ? {
        paddingTop: area.top + 'px', paddingRight: area.right + 'px',
        paddingBottom: area.bottom + 'px', paddingLeft: area.left + 'px',
      }
      : {};
    return new Proxy(style, {
      get: (target, property) => {
        if (typeof property === 'string' && property in values) {
          return values[property];
        }
        const value = (target as unknown as Record<string | symbol, unknown>)[property];
        return typeof value === 'function' ? value.bind(target) : value;
      },
    });
  });
}

/** A phone in landscape: the safe areas lie at the sides and at the bottom. */
function onPhoneInLandscape() {
  onScreen(SCREEN_WIDTH, SCREEN_HEIGHT, MAX_WIDTH, { top: 0, right: SIDE_INSET, bottom: 21, left: SIDE_INSET });
}

/** A browser window of a desktop: no safe areas, the stylesheet keeps 16 pixels free on each side. */
function onDesktop() {
  onScreen(1280, 800, 1280 - 2 * 16, { top: 0, right: 0, bottom: 0, left: 0 });
}

/** Gives the window the given size of its layout box, which jsdom does not compute. */
function laidOut(x: number, y: number, width: number, height: number) {
  vi.spyOn(windowElement(), 'getBoundingClientRect').mockReturnValue(new DOMRect(x, y, width, height));
  Object.defineProperty(windowElement(), 'offsetWidth', { configurable: true, value: width });
  Object.defineProperty(windowElement(), 'offsetHeight', { configurable: true, value: height });
}

beforeEach(() => {
  // jsdom implements no pointer capture, which a drag gesture of the bridge relies on.
  HTMLElement.prototype.setPointerCapture = () => {};
  HTMLElement.prototype.releasePointerCapture = () => {};
  HTMLElement.prototype.hasPointerCapture = () => false;
});

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

describe('TLWindow as MUI dialog surface', () => {
  it('gives the buttons of its footer the secondary look, as TLWindow does', () => {
    mountWindow({ footer: defaultsProbe('footer-probe') });

    expect(document.getElementById('footer-probe')!.textContent).toBe('secondary');
  });

  it('shows that its content goes on below', () => {
    mountWindow({});
    const body = windowElement().querySelector<HTMLElement>('.MuiDialogContent-root.tl-scroll-area')!;
    body.style.overflowY = 'auto';
    for (const [name, value] of Object.entries({ clientHeight: 100, scrollHeight: 300, scrollTop: 0 })) {
      Object.defineProperty(body, name, { value, configurable: true });
    }
    expect(body.getAttribute('data-tl-state')).toBeNull();
    body.dispatchEvent(new Event('scroll'));
    expect(body.getAttribute('data-tl-state')).toBe('more-below');
  });

  it('keeps the labels of the buttons of a narrow footer, and moves the leading ones into the overflow menu', () => {
    const width = vi.spyOn(Element.prototype, 'getBoundingClientRect').mockImplementation(function (this: Element) {
      const px = this.classList.contains('tl-toolbar') ? 250
        : this.hasAttribute('data-tlunit') ? (this.textContent ? 100 : 32) : 0;
      return { x: 0, y: 0, top: 0, left: 0, right: px, bottom: 0, width: px, height: 0, toJSON: () => ({}) } as DOMRect;
    });
    vi.stubGlobal('ResizeObserver', class { observe() {} unobserve() {} disconnect() {} });
    try {
      mountWindow({ footer: footerToolbar('Analysieren', 'Verdichten', 'Schließen') });

      const footer = windowElement().querySelector('.MuiDialogActions-root')!;
      const shown = Array.from(footer.querySelectorAll('[data-tlunit] button'), shownButton => shownButton.textContent);
      expect(shown).toEqual(['Verdichten', 'Schließen']);
    } finally {
      width.mockRestore();
    }
  });

  it('renders a Paper named by its title, with the content in DialogContent and the footer in DialogActions', () => {
    mountWindow({
      cssClass: 'my-window',
      toolbar: childControl('tools', 'Werkzeuge'),
      footer: childControl('footer', 'Speichern'),
    });

    const dialog = screen.getByRole('dialog', { name: 'Bearbeiten' });
    expect(dialog.id).toBe(CONTROL_ID);
    expect(dialog.getAttribute('aria-modal')).toBe('true');
    expect(dialog.classList).toContain('MuiPaper-root');
    expect(dialog.classList).toContain('my-window');
    expect(dialog.querySelector('.MuiDialogTitle-root #tools')?.textContent).toBe('Werkzeuge');
    expect(dialog.querySelector('.MuiDialogContent-root #body')?.textContent).toBe('Name');
    expect(dialog.querySelector('.MuiDialogActions-root #footer')?.textContent).toBe('Speichern');
  });

  it('takes the configured width, and the remembered size while it fits', () => {
    mountWindow({ width: '40rem', customWidth: 500, customHeight: 300 });

    expect(windowElement().style.width).toBe('500px');
    expect(windowElement().style.minHeight).toBe('300px');
    cleanup();

    mountWindow({ width: '40rem', customWidth: 5000, customHeight: 300 });
    expect(windowElement().style.width).toBe('40rem');
  });

  it('moves the focus to the first field of its content', () => {
    // The focus trap takes only a field that is rendered, which jsdom, laying out nothing, denies.
    vi.spyOn(Element.prototype, 'getClientRects').mockReturnValue([new DOMRect()] as unknown as DOMRectList);
    mountWindow({});

    expect(document.activeElement).toBe(screen.getByRole('textbox', { name: 'Name' }));
  });

  it('sends close for its close button and for Escape', async () => {
    const sent = mountWindow({});

    await userEvent.click(screen.getByRole('button', { name: LABEL_CLOSE }));
    pressEscape();
    await settle();

    expect(sent.mock.calls).toEqual([[CMD_CLOSE, {}], [CMD_CLOSE, {}]]);
  });

  it('cannot be closed while not closable, and keeps Escape from the page behind', async () => {
    const outer = vi.fn();
    const sent = mountWindow({ closable: false }, outer);

    const close = screen.getByRole('button', { name: LABEL_CLOSE });
    expect(close).toHaveProperty('disabled', true);
    await userEvent.setup({ pointerEventsCheck: 0 }).click(close);
    pressEscape();
    await settle();

    expect(sent).not.toHaveBeenCalled();
    expect(outer).not.toHaveBeenCalled();
  });

  it('offers neither maximizing nor resizing unless resizable', () => {
    mountWindow({});

    expect(screen.queryByRole('button', { name: LABEL_MAXIMIZE })).toBeNull();
    expect(windowElement().querySelector('[data-resize]')).toBeNull();
  });

  it('maximizes a resizable window and restores it', async () => {
    const sent = mountWindow({ resizable: true, width: '40rem' });

    await userEvent.click(screen.getByRole('button', { name: LABEL_MAXIMIZE }));
    expectFullscreen();
    expect(windowElement().querySelector('[data-resize]')).toBeNull();

    await userEvent.click(screen.getByRole('button', { name: LABEL_RESTORE }));
    expect(windowElement().style.width).toBe('40rem');
    await settle();

    // Maximizing is the client's alone.
    expect(sent).not.toHaveBeenCalled();
  });

  it('sends resize with the size the user dragged the window to', async () => {
    const sent = mountWindow({ resizable: true });

    // A centered window grows to both sides: twice the distance moved.
    drag(windowElement().querySelector('[data-resize="se"]')!, 150, 120);
    await settle();

    expect(sent.mock.calls).toEqual([[CMD_RESIZE, { width: 300, height: 240 }]]);
    expect(windowElement().style.width).toBe('300px');
  });

  it('sends resetSize for a double click on a resize handle', async () => {
    const sent = mountWindow({ resizable: true, customWidth: 500, customHeight: 300 });

    await userEvent.dblClick(windowElement().querySelector('[data-resize="e"]')!);
    await settle();

    expect(sent.mock.calls).toEqual([[CMD_RESET_SIZE, {}]]);
  });

  it('moves by its title bar without telling the server', async () => {
    const sent = mountWindow({});

    drag(within(windowElement()).getByText('Bearbeiten'), 40, 30);
    await settle();

    expect(windowElement().style.position).toBe('absolute');
    expect(sent).not.toHaveBeenCalled();
  });

  it('keeps its place and its height limit when a move starts', async () => {
    mountWindow({});
    // The centered window as the browser lays it out.
    vi.spyOn(windowElement(), 'getBoundingClientRect').mockReturnValue(new DOMRect(100, 90, 640, 720));

    drag(within(windowElement()).getByText('Bearbeiten'), 1, 0);

    expect(windowElement().style.left).toBe('101px');
    expect(windowElement().style.top).toBe('90px');
    expect(windowElement().style.maxHeight).toBe('');
    expect(getComputedStyle(windowElement()).maxHeight).toBe('80vh');
    expect(windowElement().style.height).toBe('');
  });

  it('keeps out of the safe areas when it is resized to the edge', async () => {
    mountWindow({ resizable: true });
    onPhoneInLandscape();
    // The centered window as the browser lays it out.
    laidOut(172, 50, 500, 290);

    drag(windowElement().querySelector('[data-resize="e"]')!, 400, 0);

    expect(windowElement().style.width).toBe(MAX_WIDTH + 'px');
    expect(windowElement().style.left).toBe(SIDE_INSET + 'px');
  });

  it('keeps out of the safe areas at the sides when it is moved to the edge', async () => {
    mountWindow({});
    onPhoneInLandscape();
    laidOut(172, 50, 500, 290);

    drag(within(windowElement()).getByText('Bearbeiten'), -400, 0);
    expect(windowElement().style.left).toBe(SIDE_INSET + 'px');

    drag(within(windowElement()).getByText('Bearbeiten'), 800, 0);
    expect(windowElement().style.left).toBe((SCREEN_WIDTH - SIDE_INSET - 500) + 'px');
  });

  it('keeps out of the safe areas at the top and the bottom when it is moved to the edge', async () => {
    mountWindow({});
    // A phone in portrait: the Dynamic Island at the top, the home indicator at the bottom.
    onScreen(390, 844, 390 - 2 * 16, { top: 59, right: 0, bottom: 34, left: 0 });
    laidOut(20, 300, 350, 200);

    drag(within(windowElement()).getByText('Bearbeiten'), 0, -400);
    expect(windowElement().style.top).toBe('59px');

    drag(within(windowElement()).getByText('Bearbeiten'), 0, 900);
    expect(windowElement().style.top).toBe((844 - 34 - 200) + 'px');
  });

  it('moves up to the edges of a desktop browser window', async () => {
    mountWindow({});
    onDesktop();
    laidOut(390, 250, 500, 290);

    drag(within(windowElement()).getByText('Bearbeiten'), -1000, -1000);

    expect(windowElement().style.left).toBe('0px');
    expect(windowElement().style.top).toBe('0px');
  });

  it('shows that files can be dropped on it, once they are over the window', () => {
    mountWindow({ fileDrops: [{ mode: 'control', accept: null, multiple: true }] } as Partial<WindowStateJson>);
    expect(windowElement().getAttribute('data-tl-state')).toBeNull();

    const over = new MouseEvent('dragover', { bubbles: true, cancelable: true });
    Object.defineProperty(over, 'dataTransfer', {
      value: { types: ['Files'], items: [{ kind: 'file', type: 'image/png' }], files: [], dropEffect: 'move' },
    });
    act(() => {
      within(windowElement()).getByText('Bearbeiten').dispatchEvent(over);
    });

    expect(over.defaultPrevented).toBe(true);
    expect(windowElement().getAttribute('data-tl-state')).toContain('drop-possible');
  });

  it('renders nothing while hidden', () => {
    mountWindow({ hidden: true });

    expect(screen.queryByRole('dialog')).toBeNull();
  });
});

describe('TLWindow as MUI Paper in the compact display class', () => {
  it('fills the browser window whatever size it is given', () => {
    mountWindow({ width: '1200px', height: '75%', customWidth: 500, customHeight: 300 }, undefined, 'compact');

    expectFullscreen();
    expect(windowElement().style.minHeight).toBe('');
  });

  it('can be neither maximized, resized nor moved', async () => {
    const sent = mountWindow({ resizable: true }, undefined, 'compact');

    expect(screen.queryByRole('button', { name: LABEL_MAXIMIZE })).toBeNull();
    expect(windowElement().querySelector('[data-resize]')).toBeNull();
    const title = within(windowElement()).getByText('Bearbeiten');
    await userEvent.dblClick(title);
    drag(title, 40, 30);
    await settle();

    expectFullscreen();
    expect(sent).not.toHaveBeenCalled();
  });

  it('is closed by its close button', async () => {
    const sent = mountWindow({}, undefined, 'compact');

    await userEvent.click(screen.getByRole('button', { name: LABEL_CLOSE }));
    await settle();

    expect(sent.mock.calls).toEqual([[CMD_CLOSE, {}]]);
  });

  it('takes its size in the regular display class', () => {
    mountWindow({ width: '40rem' }, undefined, 'regular');

    expect(windowElement().style.width).toBe('40rem');
  });
});
