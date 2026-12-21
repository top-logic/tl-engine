import { describe, it, expect } from 'vitest';
import { entryList } from './TooltipPopover';

function box(element: Element, width: number) {
  element.getBoundingClientRect = () => new DOMRect(0, 0, width, 20);
}

describe('entryList', () => {
  function option(listWidth: number, entryWidth: number) {
    const list = document.createElement('div');
    list.setAttribute('role', 'listbox');
    const entry = document.createElement('div');
    list.appendChild(entry);
    box(list, listWidth);
    box(entry, entryWidth);
    return { list, entry };
  }

  it('takes a single-column list of options as the list of its entries', () => {
    const { list, entry } = option(200, 200);
    expect(entryList(entry)).toBe(list);
  });

  it('does not take a grid of options', () => {
    expect(entryList(option(200, 40).entry)).toBeNull();
  });

  it('does not take a list of options without a box of its own', () => {
    expect(entryList(option(0, 120).entry)).toBeNull();
  });
});
