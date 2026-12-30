import { describe, expect, it } from 'vitest';
import { visiblePieces } from './visible-text';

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
