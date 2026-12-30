import { afterEach, describe, expect, it, vi } from 'vitest';
import { barTitleHidden } from './bar-title';

describe('the title of a bar', () => {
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
    children.style.flexGrow = '1';
    children.style.flexBasis = '164px';
    root.append(heading, children, size(document.createElement('div'), 156));
    document.body.append(root);
    return { root, heading };
  }

  afterEach(() => { document.body.innerHTML = ''; });

  it('is hidden when the bar cuts it below its readable minimum', () => {
    const { root, heading } = bar(18, 120);
    expect(barTitleHidden(root, heading, false)).toBe(true);
  });

  it('stays shown when it is cut but readable, or whole though short', () => {
    const cut = bar(60, 120);
    expect(barTitleHidden(cut.root, cut.heading, false)).toBe(false);
    document.body.innerHTML = '';
    const short = bar(30, 30);
    expect(barTitleHidden(short.root, short.heading, false)).toBe(false);
  });

  it('is hidden when the bar cuts it within its first word, and shown with a cut behind that word', () => {
    // jsdom lays out no text: the first word is 78 px wide, the ellipsis counts with the font size.
    const range = { setStart: () => {}, setEnd: () => {}, getBoundingClientRect: () => ({ width: 78 }) };
    const createRange = vi.spyOn(document, 'createRange').mockReturnValue(range as unknown as Range);
    try {
      const hiddenAt = (width: number) => {
        document.body.innerHTML = '';
        const { root, heading } = bar(width, 160);
        root.style.setProperty('--tl-size-app-bar-title-min', '96px');
        heading.textContent = 'Example Application';
        heading.style.fontSize = '16px';
        return barTitleHidden(root, heading, false);
      };
      expect(hiddenAt(72)).toBe(true);
      expect(hiddenAt(94)).toBe(false);
      // A long word is telling from the width on that a title keeps.
      range.getBoundingClientRect = () => ({ width: 140 });
      expect(hiddenAt(94)).toBe(true);
      expect(hiddenAt(96)).toBe(false);
    } finally {
      createRange.mockRestore();
    }
  });

  it('stays hidden while the room beside the other areas is short, and shows again once it suffices', () => {
    // 320 - 24 padding - 74 children - 156 end - 2 gaps = 50 px: room for the readable minimum.
    const wide = bar(1, 120);
    expect(barTitleHidden(wide.root, wide.heading, true)).toBe(false);
    document.body.innerHTML = '';
    // A wider end leaves 30 px: the title stays hidden.
    const narrow = bar(1, 120);
    size(narrow.root.lastElementChild as HTMLElement, 176);
    expect(barTitleHidden(narrow.root, narrow.heading, true)).toBe(true);
  });

  it('counts the room a negative margin gives back, and no room of an automatic margin', () => {
    // An end wider by 10 px leaves 40 px; a negative margin gives 8 px of them back.
    const { root, heading } = bar(1, 120);
    size(root.lastElementChild as HTMLElement, 166);
    expect(barTitleHidden(root, heading, true)).toBe(true);
    (root.children[1] as HTMLElement).style.marginLeft = '-4px';
    (root.children[1] as HTMLElement).style.marginRight = '-4px';
    // The browser computes an automatic margin as the free room it takes.
    (root.lastElementChild as HTMLElement).style.marginLeft = '40px';
    expect(barTitleHidden(root, heading, true)).toBe(false);
  });

  it('counts an area growing from nothing with its minimum, and one that does not grow with its width', () => {
    const { root, heading } = bar(1, 120);
    const actions = size(document.createElement('div'), 200);
    actions.style.flexGrow = '1';
    actions.style.flexBasis = '0px';
    actions.style.minWidth = '32px';
    root.append(actions);
    size(root.children[2] as HTMLElement, 100);
    // 320 - 24 padding - 74 children - 100 end - 32 actions - 3 gaps = 66 px.
    expect(barTitleHidden(root, heading, true)).toBe(false);

    actions.style.flexGrow = '0';
    expect(barTitleHidden(root, heading, true)).toBe(true);
  });
});
