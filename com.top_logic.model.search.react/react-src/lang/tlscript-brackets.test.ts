import { describe, expect, test } from 'vitest';
import { matchBrackets } from '../../../com.top_logic.layout.react.codeedit/node_modules/@codemirror/language';
import { EditorState } from '../../../com.top_logic.layout.react.codeedit/node_modules/@codemirror/state';
import { tlscript } from './tlscript-lang';

/** Asserts that the brackets between the given positions find each other. */
function expectPair(script: string, open: string, close: string) {
  const state = EditorState.create({ doc: script, extensions: [tlscript()] });
  const start = { from: script.indexOf(open), to: script.indexOf(open) + open.length };
  const end = { from: script.lastIndexOf(close), to: script.lastIndexOf(close) + close.length };

  expect(matchBrackets(state, start.from, 1)).toEqual({ start, end, matched: true });
  expect(matchBrackets(state, end.to, -1)).toEqual({ start: end, end: start, matched: true });
}

describe('The partner of a bracket', () => {
  const HTML = '{{{<b class="x">{1 + 1}</b> text}}}';

  test.each([
    ['of HTML', HTML, '{{{', '}}}'],
    ['of HTML at the end of a block', '{ {{{{$x}}}} }', '{ ', ' }'],
    ['of a resource key', '#("(a"@en, tooltip: {")"@en})', '#(', ')'],
    ['of the suffixes of a resource key', '#(tooltip: {"a"@en})', '{', '}'],
    ['of a call', 'f(1, (2))', '(', ')'],
    ['of an application', '$f(g(1))', '(', ')'],
    ['of a list', '[1, [2]]', '[', ']'],
    ['of an index', '$x[$y[0]]', '[', ']'],
    ['of a dictionary', '{"a": {"b": 1}}', '{', '}'],
    ['of a switch', 'switch ($x) { 1: {2}; }', '{', '}'],
    ['of a script in HTML', '{{{<script type="text/tlscript">1</script>}}}', '<script type="text/tlscript">', '</script>'],
  ])('%s', (_name, script, open, close) => {
    expectPair(script, open.trim(), close.trim());
  });

  test('of an embedded expression in HTML', () => {
    const state = EditorState.create({ doc: HTML, extensions: [tlscript()] });
    const start = { from: HTML.indexOf('{1'), to: HTML.indexOf('{1') + 1 };
    const end = { from: HTML.indexOf('</b>') - 1, to: HTML.indexOf('</b>') };

    expect(matchBrackets(state, start.from, 1)).toEqual({ start, end, matched: true });
    expect(matchBrackets(state, end.to, -1)).toEqual({ start: end, end: start, matched: true });
  });

  test('is missing for one that is not closed', () => {
    const state = EditorState.create({ doc: '[1, (2]', extensions: [tlscript()] });

    expect(matchBrackets(state, 4, 1)?.matched).toBe(false);
  });
});
