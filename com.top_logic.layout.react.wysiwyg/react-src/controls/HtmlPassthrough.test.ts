import { afterEach, describe, expect, it } from 'vitest';
import { Editor } from '@tiptap/core';
import StarterKit from '@tiptap/starter-kit';
import Image from '@tiptap/extension-image';
import { Color, TextStyle } from '@tiptap/extension-text-style';
import { HtmlPassthrough, restoreHtmlSources } from './HtmlPassthrough';
import { FollowObjectLinks, MaskedObjectLink, ObjectLink } from './ObjectLink';
import { ObjectMention } from './mentions';

/** A text with every element that looks like code, as another system writes it. */
const CONTENT = '<p>The method <tt>getValue()</tt> returns <b>null</b>.</p>'
  + '<p>Press <kbd class="key">Ctrl+S</kbd>, the log says <samp>saved</samp>.</p>'
  + '<ul><li><p>See <tt>a <em>b</em> c</tt></p></li></ul>';

/** The same text as the editor writes it: its own bold is <strong>. */
const WRITTEN = CONTENT.replace('<b>null</b>', '<strong>null</strong>');

describe('HtmlPassthrough', () => {
  let editor: Editor | null = null;

  /** The destinations of the object links followed. */
  const followed: string[] = [];

  afterEach(() => {
    editor?.destroy();
    editor = null;
  });

  function open(html: string): Editor {
    editor = new Editor({
      extensions: [
        HtmlPassthrough,
        StarterKit.configure({ link: false, code: false, codeBlock: false, trailingNode: false }),
        ObjectLink, ObjectMention, MaskedObjectLink, Image.configure({ allowBase64: true, inline: true }), TextStyle, Color,
        FollowObjectLinks.configure({ follow: (href: string) => followed.push(href) }),
      ],
      content: html,
    });
    return editor;
  }

  it('keeps tt, kbd and samp of a text', () => {
    expect(open(CONTENT).getHTML()).toBe(WRITTEN);
  });

  it('keeps tt, kbd and samp when text is added at another place', () => {
    const ed = open(CONTENT);
    ed.commands.insertContentAt(1, 'Note: ');
    expect(ed.getHTML()).toBe(WRITTEN.replace('The method', 'Note: The method'));
  });

  it('shows tt, kbd and samp as elements of the writing surface', () => {
    const surface = open(CONTENT).view.dom;
    expect(Array.from(surface.querySelectorAll('tt, kbd, samp'), (element) => element.localName))
      .toEqual(['tt', 'kbd', 'samp', 'tt']);
  });

  /** Nested and adjacent inline markup, each written back as it was read. */
  const NESTED = {
    'equal elements in each other': '<p><kbd><kbd>Ctrl</kbd>+<kbd>S</kbd></kbd></p>',
    'equal elements next to each other': '<p><kbd><kbd>Ctrl</kbd><kbd>S</kbd></kbd> <kbd>A</kbd><kbd>B</kbd><kbd>C</kbd></p>',
    'equal elements of any type': '<p><sup><sup>x</sup></sup> <span class="a"><span class="a">b</span></span></p>',
    'different elements in either order': '<p><samp><kbd>x</kbd></samp> <kbd><samp>y</samp></kbd></p>',
    'an element in code': '<p><code>a <kbd>x</kbd> <span class="k">b</span> c</code></p>',
    'code in an element': '<p><tt>a <code>x</code> b</tt></p>',
    'an element in other formatting': '<p><strong>a <tt>x</tt> b</strong></p>',
    'elements in a code block': '<pre><code>int <tt>x</tt> = <span class="k">1</span>;\n  <kbd><kbd>a</kbd></kbd></code></pre>',
    'an empty element in a code block': '<pre><code>a<span id="x"></span>b</code></pre>',
  };

  for (const [name, html] of Object.entries(NESTED)) {
    it('keeps ' + name, () => {
      expect(restoreHtmlSources(open(html).getHTML())).toBe(html);
    });
  }

  /** Formatting in code and in code blocks, which take none, each written back as it was read. */
  const IN_CODE = {
    'formatting in a code block': '<pre><code>a <strong>b</strong> <em class="z">c</em> <u>d</u> <s>e</s> <b>f <i>g</i></b></code></pre>',
    'formatting in code': '<p><code>a <strong>b</strong> <em>c</em> <b>d</b> <s>e</s></code></p>',
    'links in a code block': '<pre><code><a href="https://example.com">x</a> <a class="tlObject" href="?t=1">y</a></code></pre>',
    'links in code': '<p><code>a <a href="https://example.com">x</a> <a class="tlObject" href="?t=1">y</a></code></p>',
    'styles in a code block': '<pre style="font-weight: bold;"><code><span style="color: red; font-weight: bold;">a</span> <strong style="color: red;">b</strong></code></pre>',
    'styles in code': '<p><code style="font-weight: bold;">a <span class="k" style="color: red;">b</span></code></p>',
    'code in a code block': '<pre><code>a <code>b</code></code></pre>',
    'the attributes of the code of a block': '<pre class="p"><code class="hljs java" data-x="1">int x;</code></pre>',
    'the language of a code block': '<pre><code class="language-java">int x;</code></pre>',
    'the language among other classes': '<pre><code class="hljs language-java">int x;</code></pre>',
    'highlighted code': '<pre><code class="hljs java"><span class="hljs-keyword">int</span> <a class="tlObject" href="?t=1"><span class="hljs-title">x</span></a>;\n<strong>y</strong></code></pre>',
    'a mention in a code block': '<pre><code>a <a class="tlObject" data-mention="@" href="?t=1">b</a> c</code></pre>',
    'a masked link in a code block': '<pre><code>a <span data-masked="token">*****</span> c</code></pre>',
    'an image in a code block': '<pre><code>a <img src="data:image/gif;base64,R0"> c</code></pre>',
  };

  for (const [name, html] of Object.entries(IN_CODE)) {
    it('keeps ' + name, () => {
      expect(restoreHtmlSources(open(html).getHTML())).toBe(html);
    });
  }

  /** Formatting around code, written back as it was read. */
  const AROUND_CODE = {
    'a link around code': '<p><a href="https://example.com"><code>x</code></a></p>',
    'an object link around code': '<p>See <a class="tlObject" href="?t=1"><code>x</code></a>.</p>',
    'bold around code': '<p><strong><code>x</code></strong></p>',
    'nested formatting around code': '<p><strong><em><a href="https://example.com" title="t"><code>x</code></a></em></strong> <s><u><code>y</code></u></s></p>',
    'a colored span around code': '<p><span style="color: red;"><code>x</code></span></p>',
    'formatting around code next to equal formatting': '<p><b><code>x</code></b><b><code>y</code></b></p>',
    'unknown elements around code': '<p><strong><kbd><code>x</code></kbd></strong> <kbd><em><code>y</code></em></kbd></p>',
    'formatting around code in a list item': '<ul><li><p><strong><code>x</code></strong></p></li></ul>',
    'formatting around code in a heading': '<h2><a href="https://example.com"><code>x</code></a></h2>',
    'a link with an empty address around code': '<p><a href=""><code>x</code></a></p>',
    'an anchor without address around code': '<p><a name="n"><code>x</code></a></p>',
  };

  for (const [name, html] of Object.entries(AROUND_CODE)) {
    it('keeps ' + name, () => {
      expect(open(html).getHTML()).toBe(html);
    });
  }

  /** Texts written with the formatting around code in pieces, none of it lost. */
  const SPLIT_AROUND_CODE = [
    ['<p><strong>a <code>x</code> b</strong></p>',
      '<p><strong>a </strong><strong><code>x</code></strong><strong> b</strong></p>'],
    ['<p><em>a <code>x</code></em> <u><code>y</code> b</u> <s>c <code>z</code></s></p>',
      '<p><em>a </em><em><code>x</code></em> <u><code>y</code></u><u> b</u> <s>c </s><s><code>z</code></s></p>'],
    ['<p><span style="color: red;">a <code>x</code></span></p>',
      '<p><span style="color: red;">a </span><span style="color: red;"><code>x</code></span></p>'],
    ['<p><a class="tlObject" href="?t=1">a <code>x</code></a></p>',
      '<p><a class="tlObject" href="?t=1">a </a><a class="tlObject" href="?t=1"><code>x</code></a></p>'],
    ['<p style="font-weight: bold">a <code>x</code></p>',
      '<p><strong>a </strong><span style="font-weight: bold;"><code>x</code></span></p>'],
    ['<p><strong><kbd>a <code>x</code></kbd></strong></p>',
      '<p><strong><kbd>a </kbd></strong><strong><code><kbd>x</kbd></code></strong></p>'],
    ['<strong><pre>x</pre></strong>', '<pre><code><strong>x</strong></code></pre>'],
  ];

  for (const [html, written] of SPLIT_AROUND_CODE) {
    it('loses no formatting around code in ' + html, () => {
      expect(open(html).getHTML()).toBe(written);
      expect(open(written).getHTML()).toBe(written);
    });
  }

  it('leaves the formatting outside of code editable and that around code alone', () => {
    const ed = open('<p><strong>a <code>x</code> b</strong></p>');
    ed.chain().selectAll().unsetBold().unsetLink().run();
    expect(ed.getHTML()).toBe('<p>a <strong><code>x</code></strong> b</p>');
  });

  it('grows no kept link by typing behind it', () => {
    for (const [html, text, written] of [
      ['<pre><code>a <a href="#x">b</a></code></pre>', 'b', '<pre><code>a <a href="#x">b</a>X</code></pre>'],
      ['<pre><code><a href="#x">b</a> c</code></pre>', 'b', '<pre><code><a href="#x">b</a>X c</code></pre>'],
      ['<p><code>a <a href="#x">b</a></code></p>', 'b', '<p><code>a <a href="#x">b</a>X</code></p>'],
      ['<p><a href="#x"><code>b</code></a></p>', 'b', '<p><a href="#x"><code>b</code></a><code>X</code></p>'],
    ]) {
      const ed = open(html);
      ed.commands.setTextSelection(before(ed, text) + 1);
      ed.view.dispatch(ed.state.tr.insertText('X'));
      expect(ed.getHTML()).toBe(written);
    }
  });

  it('grows kept elements that are no link by typing at their end', () => {
    const ed = open('<p><kbd>b</kbd></p><pre><code><strong>c</strong></code></pre>');
    for (const text of ['b', 'c']) {
      ed.commands.setTextSelection(before(ed, text) + 1);
      ed.view.dispatch(ed.state.tr.insertText('X'));
    }
    expect(ed.getHTML()).toBe('<p><kbd>bX</kbd></p><pre><code><strong>cX</strong></code></pre>');
  });

  it('reads its own output of a code block without code element unchanged', () => {
    const written = open('<pre>a <b>b <i>c</i></b> <code>d</code></pre>').getHTML();
    expect(written).toBe('<pre><code>a <b>b <i>c</i></b> <code>d</code></code></pre>');
    expect(open(written).getHTML()).toBe(written);
  });

  /** The position right before the given text in the given editor. */
  function before(ed: Editor, text: string): number {
    let found = -1;
    ed.state.doc.descendants((node, pos) => {
      if (found < 0 && node.isText && node.text!.includes(text)) {
        found = pos + node.text!.indexOf(text);
      }
    });
    return found;
  }

  it('keeps formatting of a code block when text is typed in it and beside it', () => {
    const ed = open('<pre><code class="hljs">a <strong>bold</strong> z</code></pre>');
    ed.view.dispatch(ed.state.tr.insertText('X', before(ed, 'old')));
    ed.view.dispatch(ed.state.tr.insertText('Y', before(ed, 'a ')));
    ed.view.dispatch(ed.state.tr.insertText('Z', before(ed, 'z')));
    expect(ed.getHTML()).toBe('<pre><code class="hljs">Ya <strong>bXold</strong> Zz</code></pre>');
  });

  it('keeps formatting of a code block when lines are split and joined', () => {
    const html = '<pre><code class="hljs">a <strong>bold</strong> z</code></pre>';
    const ed = open(html);
    const middle = before(ed, 'ld');
    ed.commands.setTextSelection(middle);
    ed.commands.enter();
    expect(ed.getHTML()).toBe('<pre><code class="hljs">a <strong>bo\nld</strong> z</code></pre>');
    ed.commands.deleteRange({ from: middle, to: middle + 1 });
    expect(ed.getHTML()).toBe(html);
    ed.commands.setTextSelection(before(ed, 'bold'));
    ed.commands.enter();
    expect(ed.getHTML()).toBe('<pre><code class="hljs">a \n<strong>bold</strong> z</code></pre>');
  });

  it('keeps formatting of code when its paragraph is split and joined', () => {
    const html = '<p>x <code>a <strong>bold</strong> z</code></p>';
    const ed = open(html);
    ed.commands.setTextSelection(before(ed, 'ld'));
    ed.commands.splitBlock();
    expect(ed.getHTML()).toBe('<p>x <code>a <strong>bo</strong></code></p><p><code><strong>ld</strong> z</code></p>');
    ed.commands.joinBackward();
    expect(ed.getHTML()).toBe(html);
  });

  it('offers no formatting for a code block with kept formatting', () => {
    const html = '<pre><code>a <strong>b</strong> <a class="tlObject" href="?t=1">c</a></code></pre>';
    const ed = open(html);
    ed.commands.selectAll();
    expect(ed.isActive('bold')).toBe(false);
    expect(ed.isActive('link')).toBe(false);
    ed.commands.toggleBold();
    ed.commands.setLink({ href: 'https://example.com' });
    ed.commands.setColor('red');
    expect(ed.getHTML()).toBe(html);
  });

  it('follows no kept link in code', () => {
    const ed = open('<p><a class="tlObject" href="?t=1">a</a> <code><a class="tlObject" href="?t=2">b</a></code></p>'
      + '<pre><code><a class="tlObject" href="?t=3">c</a></code></pre><p><a class="tlObject" href="?t=4"><code>d</code></a></p>');
    followed.length = 0;
    for (const anchor of Array.from(ed.view.dom.querySelectorAll('a'))) {
      anchor.dispatchEvent(new MouseEvent('click', { bubbles: true, cancelable: true, ctrlKey: true }));
    }
    expect(followed).toEqual(['?t=1']);
  });

  it('keeps nested markup when text is typed in it', () => {
    const ed = open('<p><kbd><kbd>Ctrl</kbd>+<kbd>S</kbd></kbd></p>');
    ed.view.dispatch(ed.state.tr.insertText('X', 3));
    expect(ed.getHTML()).toBe('<p><kbd><kbd>CtXrl</kbd>+<kbd>S</kbd></kbd></p>');
  });

  it('lets code take no other formatting', () => {
    const ed = open('<p><strong><a href="#x">a</a></strong> <tt>b</tt> <span style="color: red;">c</span></p>');
    ed.chain().selectAll().toggleCode().run();
    expect(ed.getHTML()).toBe('<p><code>a </code><tt><code>b</code></tt><code> c</code></p>');
    ed.chain().selectAll().toggleBold().run();
    expect(ed.getHTML()).not.toContain('<strong>');
    ed.chain().selectAll().toggleCode().run();
    expect(ed.getHTML()).toBe('<p>a <tt>b</tt> c</p>');
  });

  it('turns a paragraph into a code block and back', () => {
    const ed = open('<p>a <strong>b</strong> <tt>c</tt></p>');
    ed.commands.toggleCodeBlock();
    expect(ed.getHTML()).toBe('<pre><code>a b <tt>c</tt></code></pre>');
    ed.chain().selectAll().toggleBold().run();
    expect(ed.getHTML()).toBe('<pre><code>a b <tt>c</tt></code></pre>');
    ed.commands.toggleCodeBlock();
    expect(ed.getHTML()).toBe('<p>a b <tt>c</tt></p>');
    ed.commands.undo();
    expect(ed.getHTML()).toBe('<p>a <strong>b</strong> <tt>c</tt></p>');
  });

  /** The text of an editor into which the given content of the clipboard was pasted. */
  function paste(html: string): string {
    const ed = open('<p></p>');
    ed.view.pasteHTML(html, new Event('paste') as ClipboardEvent);
    return ed.getHTML();
  }

  it('pastes kbd, samp and tt like code', () => {
    expect(paste('<p>a <code class="z">b</code> <kbd class="z">c</kbd> <samp onclick="x()">d</samp> <tt>e</tt></p>'))
      .toBe('<p>a <code>b</code> <kbd>c</kbd> <samp>d</samp> <tt>e</tt></p>');
  });

  it('pastes nested kbd, samp and tt', () => {
    const nested = '<p><kbd><kbd>Ctrl</kbd>+<kbd>S</kbd></kbd> <code>a <tt>b</tt></code></p>';
    expect(paste(nested)).toBe(nested);
  });

  it('pastes no formatting into code and code blocks', () => {
    expect(paste('<pre><code class="hljs">a <b>b</b> <a href="#x">c</a> <kbd>d</kbd></code></pre>'))
      .toBe('<pre><code>a b c <kbd>d</kbd></code></pre>');
    expect(paste('<p><code>a <b>b</b> <a href="#x">c</a></code> d</p>')).toBe('<p><code>a b c</code> d</p>');
  });

  it('pastes links and formatting around code', () => {
    expect(paste('<p><a href="https://example.com" class="tlObject" style="color: red" onclick="x()"><code>a</code></a> <b><code>b</code></b></p>'))
      .toBe('<p><a href="https://example.com" class="tlObject"><code>a</code></a> <b><code>b</code></b></p>');
    for (const address of ['href="javascript:x()"', 'href="data:text/html,x"', 'name="n"']) {
      expect(paste(`<p><a ${address}><code>a</code></a></p>`)).toBe('<p><code>a</code></p>');
      expect(paste(`<p><b><a ${address}><code>a</code></a></b></p>`)).toBe('<p><b><code>a</code></b></p>');
    }
  });

  it('pastes no other element of unknown type', () => {
    expect(paste('<p>a <sup>b</sup> <span class="z">c</span></p>')).toBe('<p>a b c</p>');
  });
});
