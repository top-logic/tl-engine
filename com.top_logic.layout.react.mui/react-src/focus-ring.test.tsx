// The keyboard focus of the MUI components: MUI removes the outline of its buttons, the theme of the
// page gives the focused one the focus ring of the design system.

import { describe, it, expect, afterEach } from 'vitest';
import { act, cleanup, render } from '@testing-library/react';
import { React } from 'tl-react-bridge';
import type { ThemeOptions } from '@mui/material/styles';
import Button from '@mui/material/Button';
import IconButton from '@mui/material/IconButton';
import ListItemButton from '@mui/material/ListItemButton';
import ToggleButton from '@mui/material/ToggleButton';
import { createMuiRoot, createPageThemes } from './MuiRoot';
import { styleRules } from './adapters/wire-test-support';

/** The class MUI gives a component that shows the keyboard focus. */
const FOCUS_CLASS = 'Mui-focusVisible';

/** The outline properties of a ring. */
const RING_PROPERTIES = ['outline-style', 'outline-width', 'outline-color', 'outline-offset'];

/** The focus ring of the design system, as values of the {@link RING_PROPERTIES}. */
const RING = ['solid', 'var(--tl-focus-width)', 'var(--tl-focus-ring)', 'var(--tl-focus-offset)'];

afterEach(cleanup);

/** Renders the given button with the given theme options and gives it the keyboard focus. */
function focused(button: React.ReactElement, options: ThemeOptions = {}): HTMLElement {
  const Root = createMuiRoot(createPageThemes(options));
  const { container } = render(<Root>{button}</Root>);
  const element = container.firstElementChild as HTMLElement;
  act(() => element.focus());
  expect(element.classList).toContain(FOCUS_CLASS);
  return element;
}

/** The values the rules for the keyboard focus of the given element end up with for the {@link RING_PROPERTIES}. */
function ring(element: HTMLElement): string[] {
  const rules = styleRules().filter(rule => {
    try {
      return rule.selectorText.includes(FOCUS_CLASS) && element.matches(rule.selectorText);
    } catch {
      // A vendor pseudo element jsdom does not know.
      return false;
    }
  });
  return RING_PROPERTIES.map(property =>
    rules.map(rule => rule.style.getPropertyValue(property)).filter(Boolean).pop() ?? '');
}

describe('the keyboard focus of an MUI component', () => {
  it.each([
    ['a button showing its icon alone', <IconButton>x</IconButton>],
    ['a button without a surface', <Button variant="text">x</Button>],
    ['an outlined button', <Button variant="outlined">x</Button>],
    ['a contained button', <Button variant="contained">x</Button>],
    ['a toggle button', <ToggleButton value="on">x</ToggleButton>],
  ])('has the ring of the design system: %s', (_name, button) => {
    expect(ring(focused(button))).toEqual(RING);
  });

  it('has the ring inside an entry of a list, which spans its container', () => {
    expect(ring(focused(<ListItemButton>x</ListItemButton>)))
      .toEqual([...RING.slice(0, 3), 'calc(-1 * var(--tl-focus-width))']);
  });

  it('has the ring of the theme of the application', () => {
    const own = focused(<IconButton>x</IconButton>, { focusVisible: { outlineColor: 'red', outlineWidth: 5 } });
    expect(ring(own)).toEqual(['solid', '5px', 'red', '2px']);
  });

  it('has no ring where the theme of the application turns it off', () => {
    expect(ring(focused(<IconButton>x</IconButton>, { focusVisible: false }))).toEqual(['', '', '', '']);
  });
});
