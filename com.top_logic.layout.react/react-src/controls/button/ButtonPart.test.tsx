import { act } from 'react';
import { createRoot } from 'react-dom/client';
import type { Root } from 'react-dom/client';
import { afterAll, afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
import { React } from 'tl-react-bridge';
import ButtonPart from './ButtonPart';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

let container: HTMLDivElement;
let root: Root;

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
});

afterAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = false;
});

beforeEach(() => {
  container = document.createElement('div');
  document.body.appendChild(container);
  root = createRoot(container);
});

afterEach(() => {
  act(() => root.unmount());
  container.remove();
});

describe('a busy button (ButtonPart)', () => {
  it('keeps the focus, is read as disabled and busy, and drops a press', () => {
    const press = vi.fn();
    const draw = (busy: boolean) => act(() => root.render(<ButtonPart label="Upload" display="label-only" appearance="secondary" busy={busy} onClick={press} />));

    draw(false);
    const button = container.querySelector('button')!;
    button.focus();

    // A disabled button would lose the focus to the page; a busy one stays focusable.
    draw(true);
    expect(button.disabled).toBe(false);
    expect(button.getAttribute('aria-disabled')).toBe('true');
    expect(button.getAttribute('aria-busy')).toBe('true');
    expect(document.activeElement).toBe(button);
    act(() => button.click());
    expect(press).not.toHaveBeenCalled();

    draw(false);
    expect(button.hasAttribute('aria-disabled')).toBe(false);
    expect(button.hasAttribute('aria-busy')).toBe(false);
    act(() => button.click());
    expect(press).toHaveBeenCalledTimes(1);
  });
});

describe('a menu entry with a key (ButtonPart)', () => {
  it('shows the key at the end of the entry, hidden from its name, and announces it', () => {
    act(() => root.render(<ButtonPart label="Archive" display="label-only" appearance="menu-item" keyGesture="F8" keyHint={true} />));

    const entry = container.querySelector('button')!;
    const key = entry.querySelector('.tl-menu__value')!;
    expect(key.textContent).toBe('F8');
    expect(key.getAttribute('aria-hidden')).toBe('true');
    expect(entry.getAttribute('aria-keyshortcuts')).toBe('F8');
    expect(entry.getAttribute('data-tooltip')).toBe('text:Archive');
  });

  it('shows no key it is not to show', () => {
    act(() => root.render(<ButtonPart label="Archive" display="label-only" appearance="menu-item" keyGesture="ENTER" />));

    expect(container.querySelector('.tl-menu__value')).toBeNull();
  });

  it('shows the key of a button in its tooltip, not beside its label', () => {
    act(() => root.render(<ButtonPart label="Archive" display="label-only" appearance="secondary" keyGesture="F8" keyHint={true} />));

    const button = container.querySelector('button')!;
    expect(button.querySelector('.tl-menu__value')).toBeNull();
    expect(button.getAttribute('data-tooltip')).toBe('text:Archive (F8)');
    expect(button.hasAttribute('keyhint')).toBe(false);
  });
});
