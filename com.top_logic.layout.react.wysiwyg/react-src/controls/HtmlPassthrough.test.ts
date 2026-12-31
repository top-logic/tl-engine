import { afterEach, describe, expect, it } from 'vitest';
import { Editor } from '@tiptap/core';
import StarterKit from '@tiptap/starter-kit';
import { Color, TextStyle } from '@tiptap/extension-text-style';
import { HtmlPassthrough, restoreHtmlSources } from './HtmlPassthrough';
import { ObjectLink } from './ObjectLink';

/** A text with every element that looks like code, as another system writes it. */
const CONTENT = '<p>The method <tt>getValue()</tt> returns <b>null</b>.</p>'
  + '<p>Press <kbd class="key">Ctrl+S</kbd>, the log says <samp>saved</samp>.</p>'
  + '<ul><li><p>See <tt>a <em>b</em> c</tt></p></li></ul>';

/** The same text as the editor writes it: its own bold is <strong>. */
const WRITTEN = CONTENT.replace('<b>null</b>', '<strong>null</strong>');

describe('HtmlPassthrough', () => {
  let editor: Editor | null = null;

  afterEach(() => {
    editor?.destroy();
    editor = null;
  });

  function open(html: string): Editor {
    editor = new Editor({
      extensions: [
        HtmlPassthrough,
        StarterKit.configure({ link: false, code: false, codeBlock: false, trailingNode: false }),
        ObjectLink, TextStyle, Color,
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

  it('pastes no other element of unknown type', () => {
    expect(paste('<p>a <sup>b</sup> <span class="z">c</span></p>')).toBe('<p>a b c</p>');
  });
});
