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
