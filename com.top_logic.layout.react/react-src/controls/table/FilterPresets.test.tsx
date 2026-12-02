import { afterAll, afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
import { act } from 'react';
import { createRoot } from 'react-dom/client';
import type { Root } from 'react-dom/client';
import { React, registerPart } from 'tl-react-bridge';
import ButtonPart from '../button/ButtonPart';
import ChipPart from '../chip/ChipPart';
import { FilterPresets } from './FilterPresets';
import type { FilterPreset } from './FilterPresets';

// The presets of the filter bar under a long name: the chip of the preset in force names it in its tooltip, an
// entry of the menu names it in its tooltip, and the remove action of an entry deletes it.

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

/** The class the design system bounds the width of a preset by. */
const PRESET_CLASS = 'tl-table__preset';

/** The attribute the tooltip of an element stands in, as `text:` followed by the text. */
const TOOLTIP = 'data-tooltip';

const CLEAR_TEXT = '{0} - show all rows again';
const DELETE_LABEL = 'Delete this filter';

/** A name of 300 characters. */
const LONG_NAME = 'Long filter name '.repeat(18).slice(0, 300);

/** The width the stubbed layout gives the filter bar; a chip is wider than half of it. */
const BAR_WIDTH = 300;
const CHIP_WIDTH = 200;

let container: HTMLDivElement;
let root: Root;
let originalRect: typeof Element.prototype.getBoundingClientRect;
let originalClientRects: typeof Element.prototype.getClientRects;

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  registerPart('Button', ButtonPart);
  registerPart('Chip', ChipPart);
  originalRect = Element.prototype.getBoundingClientRect;
  originalClientRects = Element.prototype.getClientRects;
  // jsdom lays nothing out; the menu only roves over and focuses entries that are rendered.
  Element.prototype.getClientRects = function () {
    return [{}] as unknown as DOMRectList;
  };
});

afterAll(() => {
  Element.prototype.getBoundingClientRect = originalRect;
  Element.prototype.getClientRects = originalClientRects;
});

beforeEach(() => {
  container = document.createElement('div');
  container.className = 'tl-table__filter-bar';
  document.body.appendChild(container);
  root = createRoot(container);
});

afterEach(() => {
  act(() => root.unmount());
  container.remove();
  Element.prototype.getBoundingClientRect = originalRect;
  document.body.replaceChildren();
});

/** Lays the filter bar out so narrow that no chip fits beside the chip of the menu: every preset is in the menu. */
function layOutNarrow(): void {
  Element.prototype.getBoundingClientRect = function (this: Element) {
    const width = this.classList.contains('tl-table__filter-bar') ? BAR_WIDTH
      : this.hasAttribute('data-tl-preset') || this.classList.contains('tl-table__more') ? CHIP_WIDTH : 0;
    return { x: 0, y: 0, top: 0, left: 0, right: width, bottom: 0, width, height: 0, toJSON: () => ({}) } as DOMRect;
  };
}

function render(presets: FilterPreset[], activeId: string, onDelete = vi.fn(), onToggle = vi.fn()): void {
  act(() => root.render(
    <FilterPresets
      presets={presets}
      activeId={activeId}
      densityKey="0"
      chipAttr="data-tl-deletable"
      moreText="+ {0} more"
      clearText={CLEAR_TEXT}
      deleteLabel={DELETE_LABEL}
      onToggle={onToggle}
      onDelete={onDelete}
    />,
  ));
}

const PRESETS: FilterPreset[] = [
  { id: 'long', label: LONG_NAME, deletable: true },
  { id: 'declared', label: 'Open', deletable: false },
  { id: 'other', label: 'Mine', deletable: true },
];

describe('FilterPresets', () => {
  it('names the preset in force in the tooltip of its chip, beside withdrawing it', () => {
    render(PRESETS, 'long');

    const chip = container.querySelector<HTMLElement>('[data-tl-preset="long"]')!;
    expect(chip.classList.contains(PRESET_CLASS)).toBe(true);
    const toggle = chip.querySelector('[aria-pressed="true"]')!;
    expect(toggle.getAttribute(TOOLTIP)).toBe(`text:${CLEAR_TEXT.replace('{0}', LONG_NAME)}`);
  });

  it('names a preset not in force in the tooltip of its chip', () => {
    render(PRESETS, 'long');

    const chip = container.querySelector<HTMLElement>('[data-tl-preset="declared"]')!;
    expect(chip.classList.contains(PRESET_CLASS)).toBe(true);
    expect(chip.getAttribute(TOOLTIP)).toBe('text:Open');
  });

  it('bounds the entries of the menu, names a preset in the tooltip of its entry, and deletes it by its cross', () => {
    layOutNarrow();
    const onDelete = vi.fn();
    render(PRESETS, '', onDelete);
    expect(container.querySelectorAll('[data-tl-preset]')).toHaveLength(0);

    act(() => container.querySelector<HTMLElement>('.tl-table__more')!.click());

    const menu = document.querySelector<HTMLElement>('[role="menu"]')!;
    expect(menu).not.toBeNull();
    const entries = Array.from(menu.querySelectorAll<HTMLElement>('.tl-menu__item'));
    expect(entries.map((entry) => entry.getAttribute(TOOLTIP))).toEqual(
      [`text:${LONG_NAME}`, 'text:Open', 'text:Mine']);

    // A deletable preset: the row of entry and cross is bounded; a declared one: the entry itself.
    const longRow = menu.querySelector<HTMLElement>(`[role="group"][aria-label="${LONG_NAME}"]`)!;
    expect(longRow.classList.contains(PRESET_CLASS)).toBe(true);
    expect(entries[1].classList.contains(PRESET_CLASS)).toBe(true);

    const cross = longRow.querySelector<HTMLElement>(`[aria-label="${DELETE_LABEL}"]`)!;
    act(() => cross.click());
    expect(onDelete).toHaveBeenCalledTimes(1);
    expect(onDelete.mock.calls[0][0]).toBe('long');
  });
});
