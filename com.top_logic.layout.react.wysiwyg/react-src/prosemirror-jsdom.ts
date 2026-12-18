// Layout answers for ProseMirror (the rich text editor) in a test under jsdom.
//
// jsdom lays nothing out and gives a range no boxes. ProseMirror reads the boxes of a range to scroll
// the selection into view, also when a press sets the selection; an empty box list answers that there
// is nothing to scroll to.
//
// The setup of the tests of this module (see vitest.config.ts), and of every module whose tests render
// the editor (they import this file into their own setup).

const emptyRect = () => new DOMRect(0, 0, 0, 0);
Range.prototype.getBoundingClientRect ??= emptyRect;
Range.prototype.getClientRects ??= () => {
  const rects: DOMRect[] = [];
  return Object.assign(rects, { item: (index: number) => rects[index] ?? null }) as unknown as DOMRectList;
};
