// @vitest-environment jsdom
import { describe, expect, it } from 'vitest';
import { markInvisibleText, unmarkedText, visiblePieces, visibleString } from './visible-text';

/** The text as the reader sees it, the invisible characters named in brackets. */
function shown(text: string): string {
  return visiblePieces(text)
    .map((piece) => ('text' in piece ? piece.text : `[${piece.invisible}]`))
    .join('');
}

describe('visiblePieces', () => {
  it('names the characters that show nothing where they stand', () => {
    expect(shown('a\u200Bb')).toBe('a[U+200B]b');
    expect(shown('safe\u202Egnp.exe')).toBe('safe[U+202E]gnp.exe');
    expect(shown('\u{E0041}x\u2028\u3164\u0007\u00AD')).toBe('[U+E0041]x[U+2028][U+3164][U+0007][U+00AD]');
    // A carriage return alone lets a line overwrite its start in other places.
    expect(shown('a\rb')).toBe('a[U+000D]b');
  });

  it('leaves what is visible as it is', () => {
    for (const text of ['', 'Größe: 5 €', 'one\ntwo\tthree', 'one\r\ntwo', 'עברית العربية', '👩🏽‍💻 ❤️ 👍']) {
      expect(shown(text)).toBe(text);
    }
  });

  it('names a joiner that joins no emoji', () => {
    expect(shown('pass\u200Dword 👍\u200D')).toBe('pass[U+200D]word 👍[U+200D]');
    expect(shown('a\uFE0F')).toBe('a[U+FE0F]');
  });
});

describe('visibleString', () => {
  it('names the characters in a text', () => {
    expect(visibleString('a\u202Eb')).toBe('aU+202Eb');
    expect(visibleString('Größe')).toBe('Größe');
  });
});

describe('markInvisibleText', () => {
  function element(html: string): HTMLElement {
    const result = document.createElement('div');
    result.innerHTML = html;
    return result;
  }

  it('names the characters in every text below the node, and gives the text back', () => {
    const root = element('<p>a\u202Eb <a href="#">\u200Bc</a></p><code>d\u{E0041}</code>');
    const before = root.textContent;
    markInvisibleText(root);
    expect(root.textContent).toBe('aU+202Eb U+200BcdU+E0041');
    expect(root.querySelectorAll('.tl-invisible-character')).toHaveLength(3);
    expect(root.querySelector('a')!.textContent).toBe('U+200Bc');
    expect(unmarkedText(root)).toBe(before);
    // Reading the text back leaves the page alone.
    expect(root.querySelectorAll('.tl-invisible-character')).toHaveLength(3);
  });

  it('leaves a text that only looks like a name', () => {
    const root = element('<p>U+202E</p>');
    markInvisibleText(root);
    expect(root.innerHTML).toBe('<p>U+202E</p>');
    expect(unmarkedText(root)).toBe('U+202E');
  });
});
