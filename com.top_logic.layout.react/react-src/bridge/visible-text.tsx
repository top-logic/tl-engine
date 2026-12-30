import React from 'react';

/**
 * Characters without a picture of their own: controls, format characters (among them those that turn
 * the writing direction and those of zero width), separators of lines and paragraphs, private and
 * unassigned characters, blank letters and variation selectors. The line break and the tab show
 * themselves in a `<pre>`; a line break written as CR LF is one.
 */
const INVISIBLE =
  /\r\n|(?![\n\t])[\p{Cc}\p{Cf}\p{Cn}\p{Co}\p{Cs}\p{Zl}\p{Zp}\u034F\u115F\u1160\u17B4\u17B5\u2800\u3164\uFFA0\uFE00-\uFE0F\u{E0100}-\u{E01EF}]/gu;

/** The joiners inside of an emoji, which the emoji itself shows. */
const EMOJI = /\p{Extended_Pictographic}[\uFE0F\p{EMod}]*(?:\u200D\p{Extended_Pictographic}[\uFE0F\p{EMod}]*)*/gu;

/** A piece of a text: as it stands, or the code of an invisible character. */
export type TextPiece = { text: string } | { invisible: string };

/** The text cut at its invisible characters, each named by its code such as `U+202E`. */
export function visiblePieces(text: string): TextPiece[] {
  const emojis = [...text.matchAll(EMOJI)].map((match) => [match.index, match.index + match[0].length]);
  const pieces: TextPiece[] = [];
  let start = 0;
  let emoji = 0;
  for (const match of text.matchAll(INVISIBLE)) {
    if (match[0] === '\r\n') continue;
    while (emoji < emojis.length && emojis[emoji][1] <= match.index) emoji++;
    if (emoji < emojis.length && emojis[emoji][0] <= match.index) continue;
    if (match.index > start) pieces.push({ text: text.slice(start, match.index) });
    const code = match[0].codePointAt(0)!.toString(16).toUpperCase().padStart(4, '0');
    pieces.push({ invisible: `U+${code}` });
    start = match.index + match[0].length;
  }
  if (start < text.length) pieces.push({ text: text.slice(start) });
  return pieces;
}

/**
 * A text from outside the application, or one somebody is about to approve: plain text in which every
 * invisible character is named where it stands. Nothing the text holds can hide, and no character
 * turns the direction of what follows.
 */
export function VisibleText({ text }: { text: string }) {
  return (
    <>
      {visiblePieces(text).map((piece, index) =>
        'text' in piece ? (
          piece.text
        ) : (
          <span key={index} className="tl-invisible-character">
            {piece.invisible}
          </span>
        ),
      )}
    </>
  );
}
