import { describe, expect, test } from 'vitest';
// The scripts that the parser of the server is tested with.
import specificationText from '../../../com.top_logic.model.search/src/test/java/test/com/top_logic/model/search/expr/parser/SearchExpressionSpec.txt?raw';
import { tlscriptLanguage } from './tlscript-lang';

interface Example {
  name: string;
  script: string;
}

interface Node {
  name: string;
  text: string;
}

/** Splits the specification in the same way as TestSearchExpressionParser. */
function specification(): Example[] {
  return specificationText.split(/=====\s*/).map((example) => example.trim())
    .filter((example) => example.length > 0)
    .map((example) => {
      const nameEnd = example.indexOf('\n');
      return {
        name: example.substring(0, nameEnd),
        script: example.substring(nameEnd + 1).split(/-----\s*/)[0].trim(),
      };
    });
}

const EXAMPLES = specification();

/** The nodes of the given script, `⚠` for a place that cannot be read. */
function nodes(script: string): Node[] {
  const result: Node[] = [];
  tlscriptLanguage.parser.parse(script).iterate({
    enter: (node) => {
      result.push({ name: node.type.isError ? '⚠' : node.name, text: script.substring(node.from, node.to) });
    },
  });
  return result;
}

function errors(script: string): Node[] {
  return nodes(script).filter((node) => node.name === '⚠');
}

/** The texts of the nodes with the given name. */
function texts(name: string, script: string): string[] {
  return nodes(script).filter((node) => node.name === name).map((node) => node.text);
}

describe('The grammar of the editor', () => {
  test.each(EXAMPLES)('reads: $name', ({ script }) => {
    expect(errors(script)).toEqual([]);
  });

  test('has no construct without an example', () => {
    const seen = new Set(EXAMPLES.flatMap(({ script }) => nodes(script).map((node) => node.name)));
    const unseen = tlscriptLanguage.parser.nodeSet.types
      .filter((type) => type.name !== '' && !type.isError && !seen.has(type.name))
      .map((type) => type.name);

    expect(unseen).toEqual([]);
  });

  test.each([
    '1 2', '[1, 2', '{ }', 'f(a b)', '$x.size', 'switch ($x) { 1: 2 }', '1 /* a', '{{{<b>}}', '1e-', '01',
  ])('marks the mistake in: %s', (script) => {
    expect(errors(script)).not.toEqual([]);
  });
});

describe('Comments', () => {
  test.each([
    ['1 //', ['//']],
    ['1 // a', ['// a']],
    ['// a\r\n1 // b', ['// a', '// b']],
    ['1 // /* a', ['// /* a']],
  ])('to the end of the line in: %s', (script, expected) => {
    expect(texts('LineComment', script)).toEqual(expected);
    expect(texts('Number', script)).toEqual(['1']);
  });

  test.each([
    ['/* a */ 1 /* b */', ['/* a */', '/* b */']],
    ['/* a *//* b */1', ['/* a */', '/* b */']],
    ['/***/ 1', ['/***/']],
    ['/** a **/ 1 /**/', ['/** a **/', '/**/']],
    ['/* // * / \n */ 1', ['/* // * / \n */']],
  ])('in a block in: %s', (script, expected) => {
    expect(texts('BlockComment', script)).toEqual(expected);
    expect(texts('Number', script)).toEqual(['1']);
  });

  test('are no comments in texts', () => {
    const script = '{{{<a href="http://a/*">// {"/* b */" // c\n}</a><!-- /* --->}}}';

    expect(errors(script)).toEqual([]);
    expect(texts('LineComment', script)).toEqual(['// c']);
    expect(texts('BlockComment', script)).toEqual([]);
    expect(texts('XmlComment', script)).toEqual(['<!-- /* --->']);
  });
});

describe('Numbers', () => {
  test.each(['0', '42', '1_000', '1_2_3', '0.5', '1.50', '1e10', '1e-10', '1E+3', '2.5e-07', '0e0'])(
    'in one piece: %s', (number) => {
      expect(texts('Number', `$x-${number}+$y`)).toEqual([number]);
      expect(errors(`$x-${number}+$y`)).toEqual([]);
    });

  test('are not found in a difference of a variable and a number', () => {
    expect(texts('Number', '$e-1')).toEqual(['1']);
    expect(texts('Variable', '$e-1')).toEqual(['$e']);
  });
});
