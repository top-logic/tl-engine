import { act } from 'react';
import { createRoot } from 'react-dom/client';
import type { Root } from 'react-dom/client';
import { afterAll, afterEach, beforeAll, beforeEach, describe, expect, it } from 'vitest';
import { React } from 'tl-react-bridge';
import CheckboxPart from './CheckboxPart';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

/** The class of an outlined box in the design system. */
const OUTLINED_CLASS = 'tl-checkbox--outlined';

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

function box(): HTMLInputElement {
  return container.querySelector('input')!;
}

describe('an outlined box (CheckboxPart)', () => {
  it('carries the outlined class beside the box class, ticked or indeterminate', () => {
    act(() => root.render(<CheckboxPart aria-label="Row" checked outlined />));
    expect(box().classList.contains('tl-checkbox')).toBe(true);
    expect(box().classList.contains(OUTLINED_CLASS)).toBe(true);
    expect(box().checked).toBe(true);

    act(() => root.render(<CheckboxPart aria-label="Row" checked={false} indeterminate outlined />));
    expect(box().classList.contains(OUTLINED_CLASS)).toBe(true);
    expect(box().indeterminate).toBe(true);
  });

  it('is drawn filled without the prop', () => {
    act(() => root.render(<CheckboxPart aria-label="Row" checked />));
    expect(box().classList.contains(OUTLINED_CLASS)).toBe(false);
  });

  it('ignores the prop for a switch', () => {
    act(() => root.render(<CheckboxPart aria-label="Row" checked outlined display="switch" />));
    expect(box().classList.contains('tl-checkbox--switch')).toBe(true);
    expect(box().classList.contains(OUTLINED_CLASS)).toBe(false);
  });

  it('puts the outlined class on the box, not on the label around it', () => {
    act(() => root.render(<CheckboxPart checked outlined label="Row" className="x" />));
    expect(box().classList.contains(OUTLINED_CLASS)).toBe(true);
    expect(container.querySelector('label')!.classList.contains(OUTLINED_CLASS)).toBe(false);
    expect(container.querySelector('label')!.classList.contains('x')).toBe(true);
  });
});
