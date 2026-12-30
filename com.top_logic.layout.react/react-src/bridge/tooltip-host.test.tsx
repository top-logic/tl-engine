// The tooltip of an element whose text is cut off by an ellipsis: without a tooltip of its own the element offers its
// full text, with one the full text stands as the first line above it - as long as the text is cut off and the tooltip
// does not name it already, and also when the tooltip is fetched or resolved on demand.
//
// On a touch screen, which has no hover, a tap on an element without an action of its own shows the same tooltip.

import { afterAll, afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
import { act } from 'react';

/** The control the elements under test belong to, which answers the `key:` tooltips. */
const CONTROL_ID = 'c1';

/** The state of the control {@link CONTROL_ID}; replaced to say "the control was updated". */
const controlState = vi.hoisted(() => ({ current: {} as Record<string, unknown> }));

vi.mock('./tl-react-bridge', async (importOriginal) => ({
  ...(await importOriginal<typeof import('./tl-react-bridge')>()),
  isMountedControl: (id: string) => id === CONTROL_ID,
  controlStateSnapshot: (id: string) => (id === CONTROL_ID ? controlState.current : undefined),
}));

vi.mock('./page-context', async (importOriginal) => ({
  ...(await importOriginal<typeof import('./page-context')>()),
  getApiBase: () => '/app/',
}));

import { HOVER_DELAY_MS, TAP_SHOW_MS, TOOLTIP_ATTR, TOOLTIP_WHEN_ATTR, WHEN_TRUNCATED, initTooltipHost } from './tooltip-host';
import type { TooltipResolveDetail } from './tooltip-host';
import type { TooltipData } from './TooltipPopover';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

const LABEL = 'Critical';

const DESCRIPTION = 'Flag for emphasis, without further effect.';

/** A resize observer that never reports: jsdom lays nothing out. */
class NoResizeObserver {
  observe() {}
  unobserve() {}
  disconnect() {}
}

/** The answers of the server to the tooltip keys asked for, by key; a key without answer is refused. */
const answers = new Map<string, TooltipData>();

/** The control the elements under test are placed in. */
let control: HTMLElement;

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  act(() => initTooltipHost());
});

afterAll(() => {
  document.body.replaceChildren();
});

beforeEach(() => {
  vi.useFakeTimers();
  vi.stubGlobal('ResizeObserver', NoResizeObserver);
  vi.stubGlobal('fetch', vi.fn(async (url: string) => {
    const key = new URL(url, 'http://localhost').searchParams.get('key') ?? '';
    const answer = answers.get(key);
    return answer
      ? new Response(JSON.stringify(answer), { status: 200, headers: { 'Content-Type': 'application/json' } })
      : new Response('', { status: 404 });
  }));
  // jsdom's viewport has no size: floating-ui would push every tooltip to the same edge.
  Object.defineProperty(document.documentElement, 'clientWidth', { configurable: true, value: 1000 });
  Object.defineProperty(document.documentElement, 'clientHeight', { configurable: true, value: 800 });
  control = document.createElement('div');
  control.id = CONTROL_ID;
  document.body.append(control);
});

afterEach(async () => {
  // A press closes the tooltip that is open.
  await act(async () => {
    document.body.dispatchEvent(new MouseEvent('pointerdown', { bubbles: true }));
  });
  control.remove();
  answers.clear();
  delete (document.documentElement as { clientWidth?: number }).clientWidth;
  delete (document.documentElement as { clientHeight?: number }).clientHeight;
  vi.useRealTimers();
  vi.unstubAllGlobals();
});

/**
 * A label showing the given text, declaring the given tooltip (none: no declaration), cut off by its ellipsis or
 * fully readable.
 */
function label(text: string, tooltip: string | null, cutOff: boolean): HTMLElement {
  const element = document.createElement('span');
  element.style.textOverflow = 'ellipsis';
  element.style.overflow = 'hidden';
  element.style.whiteSpace = 'nowrap';
  if (tooltip != null) {
    element.setAttribute(TOOLTIP_ATTR, tooltip);
  }
  element.textContent = text;
  // jsdom lays nothing out: the content is as wide as the box, or wider when it is cut off.
  Object.defineProperty(element, 'clientWidth', { configurable: true, value: 40 });
  Object.defineProperty(element, 'scrollWidth', { configurable: true, value: cutOff ? 120 : 40 });
  control.append(element);
  return element;
}

/** A label resolving its tooltip on demand with the given answer, as a container answers for its parts. */
function dynamicLabel(cutOff: boolean, resolved: TooltipResolveDetail['resolved']): HTMLElement {
  const element = label(LABEL, 'dynamic', cutOff);
  element.addEventListener('tl-tooltip-resolve', event => {
    (event as CustomEvent<TooltipResolveDetail>).detail.resolved = resolved;
  });
  return element;
}

/** The pointer moves from outside onto the given element. */
function hover(element: Element) {
  element.dispatchEvent(new MouseEvent('pointerover', { bubbles: true }));
}

/** The pointer rests until the tooltip waiting for it has resolved its content and opened. */
async function rest() {
  await act(async () => {
    await vi.advanceTimersByTimeAsync(HOVER_DELAY_MS);
  });
  await act(async () => {
    await vi.advanceTimersByTimeAsync(0);
  });
}

/** The shown tooltip, or null when none is shown. */
function shownTooltip(): HTMLElement | null {
  return document.querySelector<HTMLElement>('[role="tooltip"]');
}

/** The shown tooltip, which must be there. */
function tooltip(): HTMLElement {
  const result = shownTooltip();
  expect(result, 'no tooltip shown').not.toBeNull();
  return result!;
}

/** The full text line of the shown tooltip, or null when it has none. */
function fullTextLine(): string | null {
  return tooltip().querySelector(':scope > .tl-tooltip__full-text')?.textContent ?? null;
}

/** The body of the shown tooltip. */
function body(): string | null {
  return tooltip().querySelector(':scope > .tl-tooltip__body')?.textContent ?? null;
}

describe('a tooltip fetched for a key', () => {
  it('is fetched once while the control stays unchanged', async () => {
    answers.set('kept.tooltip', { text: 'First' });
    const element = label('Status', 'key:kept.tooltip', false);
    hover(element);
    await rest();
    expect(body()).toBe('First');

    await act(async () => {
      document.body.dispatchEvent(new MouseEvent('pointerdown', { bubbles: true }));
    });
    answers.set('kept.tooltip', { text: 'Second' });
    element.dispatchEvent(new MouseEvent('pointerout', { bubbles: true }));
    hover(element);
    await rest();
    expect(body()).toBe('First');
  });

  it('is fetched anew after the control was updated, so it shows the changed content', async () => {
    answers.set('changed.tooltip', { text: 'Nobody works on it.' });
    const element = label('Status', 'key:changed.tooltip', false);
    hover(element);
    await rest();
    expect(body()).toBe('Nobody works on it.');

    await act(async () => {
      document.body.dispatchEvent(new MouseEvent('pointerdown', { bubbles: true }));
    });
    answers.set('changed.tooltip', { text: 'Somebody works on it.' });
    controlState.current = { hasTooltip: true };
    element.dispatchEvent(new MouseEvent('pointerout', { bubbles: true }));
    hover(element);
    await rest();
    expect(body()).toBe('Somebody works on it.');
  });
});

describe('tooltip of a cell repeating its content where it is cut off', () => {
  /** A cell whose content, the given markup, is wider than its box. */
  function cutOffCell(html: string): HTMLElement {
    const cell = label('', 'content', true);
    cell.setAttribute(TOOLTIP_WHEN_ATTR, WHEN_TRUNCATED);
    cell.innerHTML = html;
    return cell;
  }

  it('shows the text standing in an input, not the empty text around it', async () => {
    hover(cutOffCell('<input type="text" value="Freigegeben"><fieldset><legend>\u200B</legend></fieldset>'));
    await rest();
    expect(body()).toBe('Freigegeben');
  });

  it('shows none for an input without text, and never a password', async () => {
    hover(cutOffCell('<input type="text" value=""><legend>\u200B</legend>'));
    await rest();
    expect(shownTooltip()).toBeNull();
    hover(cutOffCell('<input type="password" value="geheim">'));
    await rest();
    expect(shownTooltip()).toBeNull();
  });
});

describe('tooltip of a cut-off element', () => {
  it('a cut-off element with a tooltip of its own shows its full text above the tooltip', async () => {
    hover(label(LABEL, 'text:' + DESCRIPTION, true));
    await rest();

    const line = tooltip().querySelector(':scope > .tl-tooltip__full-text');
    expect(line?.textContent).toBe(LABEL);
    expect(line?.classList).toContain('tl-type-label-strong');
    // The full text is the first line, the tooltip of the element follows it.
    expect(tooltip().firstElementChild).toBe(line);
    expect(body()).toBe(DESCRIPTION);
  });

  it('a tooltip closes when the pointer leaves the window to the document, as Firefox reports it', async () => {
    const element = label(LABEL, 'text:' + DESCRIPTION, false);
    hover(element);
    await rest();
    const failed = vi.fn((event: ErrorEvent) => event.preventDefault());
    window.addEventListener('error', failed);
    element.dispatchEvent(new MouseEvent('pointerout', { bubbles: true, relatedTarget: document }));
    window.removeEventListener('error', failed);
    await act(async () => {
      await vi.advanceTimersByTimeAsync(5000);
    });

    expect(failed).not.toHaveBeenCalled();
    expect(document.querySelector('[role="tooltip"]')).toBeNull();
  });

  it('an element that is not cut off shows only its own tooltip', async () => {
    hover(label(LABEL, 'text:' + DESCRIPTION, false));
    await rest();

    expect(fullTextLine()).toBeNull();
    expect(body()).toBe(DESCRIPTION);
  });

  it('a cut-off element without a tooltip of its own shows its full text as the tooltip', async () => {
    hover(label(LABEL, null, true));
    await rest();

    expect(fullTextLine()).toBeNull();
    expect(body()).toBe(LABEL);
  });

  it('an element that is neither cut off nor declares a tooltip shows none', async () => {
    hover(label(LABEL, null, false));
    await rest();

    expect(shownTooltip()).toBeNull();
  });

  it('a tooltip saying the full text shows it once', async () => {
    hover(label(LABEL, 'text:' + LABEL, true));
    await rest();

    expect(fullTextLine()).toBeNull();
    expect(body()).toBe(LABEL);
  });

  it('a tooltip naming the full text within its text shows it once', async () => {
    hover(label(LABEL, 'text:' + LABEL + ' - ' + DESCRIPTION, true));
    await rest();

    expect(fullTextLine()).toBeNull();
    expect(body()).toBe(LABEL + ' - ' + DESCRIPTION);
  });

  it('a tooltip whose caption is the full text shows it once', async () => {
    hover(dynamicLabel(true, { inline: { caption: LABEL, text: DESCRIPTION } }));
    await rest();

    expect(fullTextLine()).toBeNull();
    expect(tooltip().querySelector('.tl-tooltip__caption')?.textContent).toBe(LABEL);
    expect(body()).toBe(DESCRIPTION);
  });

  it('a tooltip fetched for a key gets the full text above it once it is resolved', async () => {
    answers.set('critical.tooltip', { text: DESCRIPTION });
    hover(label(LABEL, 'key:critical.tooltip', true));
    await rest();

    expect(fullTextLine()).toBe(LABEL);
    expect(body()).toBe(DESCRIPTION);
  });

  it('a tooltip resolved on demand gets the full text above it', async () => {
    hover(dynamicLabel(true, { inline: { html: '<p>' + DESCRIPTION + '</p>' } }));
    await rest();

    expect(fullTextLine()).toBe(LABEL);
    expect(body()).toBe(DESCRIPTION);
  });

  it('text for screen readers only is no part of the full text', async () => {
    const element = label(LABEL, 'text:' + DESCRIPTION, true);
    const hidden = document.createElement('span');
    hidden.className = 'tl-visually-hidden';
    hidden.textContent = 'required';
    element.append(hidden);
    hover(element);
    await rest();

    expect(fullTextLine()).toBe(LABEL);
    expect(body()).toBe(DESCRIPTION);
  });

  it('a cut-off element whose key resolves to nothing shows its full text', async () => {
    hover(label(LABEL, 'key:unknown.tooltip', true));
    await rest();

    expect(fullTextLine()).toBeNull();
    expect(body()).toBe(LABEL);
  });

  it('a cut-off element whose host declines to answer shows its full text', async () => {
    hover(dynamicLabel(true, null));
    await rest();

    expect(fullTextLine()).toBeNull();
    expect(body()).toBe(LABEL);
  });

  it('an element that is not cut off and whose tooltip resolves to nothing shows none', async () => {
    hover(label(LABEL, 'key:unknown.tooltip', false));
    await rest();
    expect(shownTooltip()).toBeNull();

    hover(dynamicLabel(false, null));
    await rest();
    expect(shownTooltip()).toBeNull();
  });
});

/** The number of the next pointer; each gesture is a pointer of its own, as in the browser. */
let nextPointerId = 1;

/** The events of one pointer of the given type on the given element, in the order the browser sends them. */
function pointer(type: string, pointerType: string, pointerId: number): PointerEvent {
  return new PointerEvent(type, { bubbles: true, pointerType, pointerId, isPrimary: true });
}

/** Waits until a tooltip opening at once has resolved its content and opened. */
async function settle() {
  await act(async () => {
    await vi.advanceTimersByTimeAsync(0);
  });
}

/**
 * A finger taps the given element: it touches the element and is lifted without moving. The browser sends the touch
 * the pointer events of a pointer that arrives, presses, is lifted and leaves, then the click.
 */
async function tap(element: Element, holdMs: number = 0) {
  const id = nextPointerId++;
  await act(async () => {
    element.dispatchEvent(pointer('pointerover', 'touch', id));
    element.dispatchEvent(pointer('pointerdown', 'touch', id));
  });
  if (holdMs > 0) {
    await act(async () => {
      await vi.advanceTimersByTimeAsync(holdMs);
    });
  }
  await act(async () => {
    element.dispatchEvent(pointer('pointerup', 'touch', id));
    element.dispatchEvent(pointer('pointerout', 'touch', id));
    element.dispatchEvent(new MouseEvent('click', { bubbles: true }));
  });
  await settle();
}

/** A finger touches the given part of a shown tooltip and is lifted again. */
async function touchInside(element: Element) {
  const id = nextPointerId++;
  await act(async () => {
    element.dispatchEvent(pointer('pointerover', 'touch', id));
    element.dispatchEvent(pointer('pointerdown', 'touch', id));
    element.dispatchEvent(pointer('pointerup', 'touch', id));
    element.dispatchEvent(pointer('pointerout', 'touch', id));
  });
}

/** A mouse clicks the given element: it presses and releases the button on it. */
async function click(element: Element) {
  const id = nextPointerId++;
  await act(async () => {
    element.dispatchEvent(pointer('pointerdown', 'mouse', id));
    element.dispatchEvent(pointer('pointerup', 'mouse', id));
    element.dispatchEvent(new MouseEvent('click', { bubbles: true }));
  });
  await settle();
}

/** An icon without text in the given element, as a status mark shows one. */
function icon(parent: Element): HTMLElement {
  const element = document.createElement('i');
  element.className = 'bi bi-lock';
  parent.append(element);
  return element;
}

describe('a tap on a touch screen', () => {
  it('shows the tooltip of an element without an action at once, the same element as hovering shows', async () => {
    const element = label(LABEL, 'text:' + DESCRIPTION, false);
    await tap(element);

    expect(body()).toBe(DESCRIPTION);
    expect(tooltip().closest('#tl-tooltip-host')).not.toBeNull();
  });

  it('keeps the tooltip after the finger is lifted', async () => {
    await tap(label(LABEL, 'text:' + DESCRIPTION, false));
    await act(async () => {
      await vi.advanceTimersByTimeAsync(TAP_SHOW_MS - 1);
    });

    expect(body()).toBe(DESCRIPTION);
  });

  it('shows the nearest tooltip outward of the tapped element', async () => {
    const status = document.createElement('span');
    status.setAttribute(TOOLTIP_ATTR, 'text:' + DESCRIPTION);
    control.append(status);
    await tap(icon(status));

    expect(body()).toBe(DESCRIPTION);
  });

  it('shows the full text of a cut-off text', async () => {
    await tap(label(LABEL, null, true));

    expect(fullTextLine()).toBeNull();
    expect(body()).toBe(LABEL);
  });

  it('shows the full text of a cut-off text above its own tooltip', async () => {
    await tap(label(LABEL, 'text:' + DESCRIPTION, true));

    expect(fullTextLine()).toBe(LABEL);
    expect(body()).toBe(DESCRIPTION);
  });

  it('shows a tooltip fetched for a key', async () => {
    answers.set('lock.tooltip', { text: DESCRIPTION });
    await tap(label(LABEL, 'key:lock.tooltip', false));

    expect(body()).toBe(DESCRIPTION);
  });

  it('shows nothing on an element without a tooltip', async () => {
    await tap(label(LABEL, null, false));

    expect(shownTooltip()).toBeNull();
  });

  it('shows no tooltip on a button, a link or a field', async () => {
    for (const tag of ['button', 'a', 'input']) {
      const element = document.createElement(tag);
      element.setAttribute(TOOLTIP_ATTR, 'text:' + DESCRIPTION);
      control.append(element);
      await tap(element);
      expect(shownTooltip(), tag).toBeNull();
    }
  });

  it('shows no tooltip on the icon of a button', async () => {
    const button = document.createElement('button');
    button.setAttribute(TOOLTIP_ATTR, 'text:' + DESCRIPTION);
    control.append(button);
    await tap(icon(button));

    expect(shownTooltip()).toBeNull();
  });

  it('shows the tooltip of a disabled button, which says why it cannot be pressed', async () => {
    const button = document.createElement('button');
    button.disabled = true;
    button.setAttribute(TOOLTIP_ATTR, 'text:' + DESCRIPTION);
    control.append(button);
    await tap(icon(button));

    expect(body()).toBe(DESCRIPTION);
  });

  it('shows the tooltip of an element with a role that acts while it is disabled or read-only', async () => {
    for (const [role, state] of [['button', 'aria-disabled'], ['checkbox', 'aria-readonly']]) {
      const element = label(LABEL, 'text:' + DESCRIPTION, false);
      element.setAttribute('role', role);
      element.setAttribute(state, 'true');
      await tap(element);
      expect(body(), role).toBe(DESCRIPTION);
      await tap(document.body);
    }
  });

  it('shows the tooltip of a disabled entry of a menu or a list', async () => {
    for (const [holder, entry] of [['menu', 'menuitem'], ['listbox', 'option']]) {
      const surface = document.createElement('div');
      surface.setAttribute('role', holder);
      control.append(surface);
      const element = document.createElement('button');
      element.setAttribute('role', entry);
      element.disabled = true;
      element.setAttribute(TOOLTIP_ATTR, 'text:' + DESCRIPTION);
      surface.append(element);
      await tap(icon(element));
      expect(body(), holder).toBe(DESCRIPTION);
      await tap(document.body);

      element.disabled = false;
      await tap(icon(element));
      expect(shownTooltip(), holder).toBeNull();
    }
  });

  it('selects a row on a tap on a disabled checkbox in it, without a tooltip', async () => {
    const row = document.createElement('div');
    row.setAttribute('role', 'row');
    row.setAttribute('aria-selected', 'false');
    control.append(row);
    const checkbox = document.createElement('input');
    checkbox.type = 'checkbox';
    checkbox.disabled = true;
    checkbox.setAttribute(TOOLTIP_ATTR, 'text:' + DESCRIPTION);
    row.append(checkbox);
    await tap(checkbox);

    expect(shownTooltip()).toBeNull();
  });

  it('shows no tooltip on an element with a role that acts', async () => {
    for (const role of ['button', 'menuitem', 'option', 'tab', 'checkbox', 'switch', 'treeitem']) {
      const element = label(LABEL, 'text:' + DESCRIPTION, false);
      element.setAttribute('role', role);
      await tap(element);
      expect(shownTooltip(), role).toBeNull();
    }
  });

  it('shows no tooltip on the label of a field, which focuses the field', async () => {
    const caption = document.createElement('label');
    caption.htmlFor = 'name-field';
    caption.setAttribute(TOOLTIP_ATTR, 'text:' + DESCRIPTION);
    caption.textContent = LABEL;
    control.append(caption);
    await tap(caption);

    expect(shownTooltip()).toBeNull();
  });

  it('shows no tooltip on editable content or the summary of a disclosure', async () => {
    for (const [tag, editable] of [['div', ''], ['div', 'plaintext-only'], ['summary', null]] as const) {
      const element = document.createElement(tag);
      if (editable != null) element.setAttribute('contenteditable', editable);
      element.setAttribute(TOOLTIP_ATTR, 'text:' + DESCRIPTION);
      element.textContent = LABEL;
      control.append(element);
      await tap(element);
      expect(shownTooltip(), tag + ' ' + editable).toBeNull();
    }
  });

  it('shows the tooltip of content that is explicitly not editable', async () => {
    const element = label(LABEL, 'text:' + DESCRIPTION, false);
    element.setAttribute('contenteditable', 'false');
    await tap(element);

    expect(body()).toBe(DESCRIPTION);
  });

  it('shows no tooltip on a cut-off text in a row that a tap selects', async () => {
    const row = document.createElement('div');
    row.setAttribute('role', 'row');
    row.setAttribute('aria-selected', 'false');
    control.append(row);
    const cell = label(LABEL, null, true);
    row.append(cell);
    await tap(cell);

    expect(shownTooltip()).toBeNull();
  });

  it('shows no tooltip on an element that shows the hand cursor of a click', async () => {
    const tile = label(LABEL, 'text:' + DESCRIPTION, false);
    tile.style.cursor = 'pointer';
    await tap(tile);

    expect(shownTooltip()).toBeNull();
  });

  it('shows no tooltip when the finger scrolls instead of tapping', async () => {
    const element = label(LABEL, 'text:' + DESCRIPTION, false);
    await act(async () => {
      element.dispatchEvent(pointer('pointerdown', 'touch', 900));
      element.dispatchEvent(pointer('pointercancel', 'touch', 900));
      element.dispatchEvent(pointer('pointerup', 'touch', 900));
    });
    await settle();

    expect(shownTooltip()).toBeNull();
  });

  it('shows no tooltip when the finger moved away before it was lifted', async () => {
    const element = label(LABEL, 'text:' + DESCRIPTION, false);
    const at = (type: string, clientX: number) =>
      new PointerEvent(type, { bubbles: true, pointerType: 'touch', pointerId: 901, isPrimary: true, clientX, clientY: 10 });
    await act(async () => {
      element.dispatchEvent(at('pointerdown', 10));
      element.dispatchEvent(at('pointerup', 40));
    });
    await settle();

    expect(shownTooltip()).toBeNull();
  });

  it('shows no tooltip after a long press', async () => {
    await tap(label(LABEL, 'text:' + DESCRIPTION, false), 1000);

    expect(shownTooltip()).toBeNull();
  });
});

describe('a tooltip shown by a tap', () => {
  it('closes after a few seconds', async () => {
    await tap(label(LABEL, 'text:' + DESCRIPTION, false));
    expect(shownTooltip()).not.toBeNull();

    await act(async () => {
      await vi.advanceTimersByTimeAsync(TAP_SHOW_MS);
    });
    expect(shownTooltip()).toBeNull();
  });

  it('closes on the next tap anywhere', async () => {
    await tap(label(LABEL, 'text:' + DESCRIPTION, false));
    expect(shownTooltip()).not.toBeNull();

    await tap(document.body);
    expect(shownTooltip()).toBeNull();
  });

  it('closes on the next tap on the same element', async () => {
    const element = label(LABEL, 'text:' + DESCRIPTION, false);
    await tap(element);
    expect(shownTooltip()).not.toBeNull();

    await tap(element);
    expect(shownTooltip()).toBeNull();
  });

  it('gives way to the tooltip of the next element tapped', async () => {
    await tap(label(LABEL, 'text:' + DESCRIPTION, false));
    await tap(label('Other', 'text:Second', false));

    expect(body()).toBe('Second');
  });

  it('closes when the page scrolls', async () => {
    await tap(label(LABEL, 'text:' + DESCRIPTION, false));
    expect(shownTooltip()).not.toBeNull();

    await act(async () => {
      control.dispatchEvent(new Event('scroll'));
    });
    expect(shownTooltip()).toBeNull();
  });

  it('keeps its close rules when the finger touches a passive one', async () => {
    await tap(label(LABEL, 'text:' + DESCRIPTION, false));
    await touchInside(tooltip());

    await act(async () => {
      await vi.advanceTimersByTimeAsync(TAP_SHOW_MS);
    });
    expect(shownTooltip()).toBeNull();
  });

  it('stays open while the finger works in an interactive one, and closes on the next tap outside', async () => {
    answers.set('help.tooltip', { text: DESCRIPTION, interactive: true });
    await tap(label(LABEL, 'key:help.tooltip', false));
    await act(async () => {
      await vi.advanceTimersByTimeAsync(TAP_SHOW_MS - 1000);
    });

    // A touch is no pointer resting on it: lifting the finger off it does not close it either.
    await touchInside(tooltip());
    await act(async () => {
      await vi.advanceTimersByTimeAsync(2 * TAP_SHOW_MS);
    });
    expect(body()).toBe(DESCRIPTION);

    await tap(document.body);
    expect(shownTooltip()).toBeNull();
  });

  it('stays open while the focus is in an interactive one', async () => {
    answers.set('links.tooltip', { html: '<a href="#more">More</a>', interactive: true });
    await tap(label(LABEL, 'key:links.tooltip', false));

    await act(async () => {
      tooltip().querySelector<HTMLElement>('a')!.focus();
    });
    await act(async () => {
      await vi.advanceTimersByTimeAsync(2 * TAP_SHOW_MS);
    });
    expect(shownTooltip()).not.toBeNull();
  });

  it('closes when the document scrolls', async () => {
    await tap(label(LABEL, 'text:' + DESCRIPTION, false));

    await act(async () => {
      document.dispatchEvent(new Event('scroll'));
    });
    expect(shownTooltip()).toBeNull();
  });

  it('stays when a container beside the tapped element scrolls', async () => {
    const other = document.createElement('div');
    control.append(other);
    await tap(label(LABEL, 'text:' + DESCRIPTION, false));

    await act(async () => {
      other.dispatchEvent(new Event('scroll'));
    });
    expect(body()).toBe(DESCRIPTION);
  });
});

describe('a mouse', () => {
  it('shows the tooltip after resting on the element, not at once', async () => {
    const element = label(LABEL, 'text:' + DESCRIPTION, false);
    await act(async () => {
      element.dispatchEvent(pointer('pointerover', 'mouse', nextPointerId++));
    });
    await act(async () => {
      await vi.advanceTimersByTimeAsync(HOVER_DELAY_MS - 1);
    });
    expect(shownTooltip()).toBeNull();

    await rest();
    expect(body()).toBe(DESCRIPTION);
  });

  it('shows no tooltip on a click', async () => {
    await click(label(LABEL, 'text:' + DESCRIPTION, false));

    expect(shownTooltip()).toBeNull();
  });

  it('keeps a hover tooltip while the page scrolls', async () => {
    const element = label(LABEL, 'text:' + DESCRIPTION, false);
    hover(element);
    await rest();
    await act(async () => {
      control.dispatchEvent(new Event('scroll'));
    });

    expect(body()).toBe(DESCRIPTION);
  });
});

describe('a tooltip still loading', () => {
  // Each test asks for a key of its own: a fetched tooltip is cached for its control.

  /** Lets the server answer the next tooltip request only when the returned function is called. */
  function answerLater(answer: TooltipData): () => Promise<void> {
    let respond: (response: Response) => void = () => {};
    vi.stubGlobal('fetch', vi.fn(() => new Promise<Response>(resolve => { respond = resolve; })));
    return async () => {
      await act(async () => {
        respond(new Response(JSON.stringify(answer), { status: 200, headers: { 'Content-Type': 'application/json' } }));
        await vi.advanceTimersByTimeAsync(0);
      });
    };
  }

  it('does not open after the next tap has closed it', async () => {
    const respond = answerLater({ text: DESCRIPTION });
    await tap(label(LABEL, 'key:slow1.tooltip', false));
    expect(shownTooltip()).toBeNull();

    await tap(document.body);
    await respond();

    expect(shownTooltip()).toBeNull();
  });

  it('does not open after the page has scrolled', async () => {
    const respond = answerLater({ text: DESCRIPTION });
    await tap(label(LABEL, 'key:slow4.tooltip', false));

    await act(async () => {
      control.dispatchEvent(new Event('scroll'));
    });
    await respond();

    expect(shownTooltip()).toBeNull();
  });

  it('does not replace the tooltip of a later tap, nor keep it open longer', async () => {
    const respond = answerLater({ text: DESCRIPTION });
    await tap(label(LABEL, 'key:slow2.tooltip', false));
    await tap(label('Other', 'text:Second', false));
    expect(body()).toBe('Second');

    await respond();
    expect(body()).toBe('Second');

    await act(async () => {
      await vi.advanceTimersByTimeAsync(TAP_SHOW_MS);
    });
    expect(shownTooltip()).toBeNull();
  });

  it('does not open after the mouse has left the element', async () => {
    const respond = answerLater({ text: DESCRIPTION });
    const element = label(LABEL, 'key:slow3.tooltip', false);
    hover(element);
    await act(async () => {
      await vi.advanceTimersByTimeAsync(HOVER_DELAY_MS);
    });
    element.dispatchEvent(new MouseEvent('pointerout', { bubbles: true }));
    await act(async () => {
      await vi.advanceTimersByTimeAsync(1000);
    });

    await respond();
    expect(shownTooltip()).toBeNull();
  });
});

describe('a drag', () => {
  /** A drag starts at the given element. */
  async function startDrag(source: Element) {
    await act(async () => {
      source.dispatchEvent(new MouseEvent('dragstart', { bubbles: true, cancelable: true }));
    });
  }

  /** The pointer moves over the given element. */
  function move(element: Element, pointerType = 'mouse') {
    const event = new MouseEvent('pointermove', { bubbles: true });
    Object.defineProperty(event, 'pointerType', { value: pointerType });
    element.dispatchEvent(event);
  }

  it('closes the open tooltip', async () => {
    const source = label(LABEL, 'text:Source', false);
    hover(source);
    await rest();
    expect(body()).toBe('Source');

    await startDrag(source);
    expect(shownTooltip()).toBeNull();
  });

  it('drops the tooltip waiting to open', async () => {
    const source = label(LABEL, 'text:Source', false);
    hover(source);

    await startDrag(source);
    await rest();
    expect(shownTooltip()).toBeNull();
  });

  it('shows no tooltip for an element reported under the pointer before the pointer moves again', async () => {
    const source = label(LABEL, 'text:Source', false);
    await startDrag(source);
    hover(source);
    await rest();
    expect(shownTooltip()).toBeNull();

    source.dispatchEvent(new MouseEvent('dragend', { bubbles: true }));
    hover(source);
    await rest();
    expect(shownTooltip()).toBeNull();
  });

  it('is over with the next move, which shows the tooltip of the element the pointer is on', async () => {
    const source = label(LABEL, 'text:Source', false);
    const target = label('Target', 'text:Target', false);
    await startDrag(source);
    source.dispatchEvent(new MouseEvent('dragend', { bubbles: true }));

    hover(target);
    move(target);
    await rest();
    expect(body()).toBe('Target');
  });

  it('is not over with the move of a finger, which plays the drag itself', async () => {
    const source = label(LABEL, 'text:Source', false);
    await startDrag(source);
    move(source, 'touch');
    hover(source);
    await rest();
    expect(shownTooltip()).toBeNull();
  });
});
