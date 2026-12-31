/*
 * Keeps HTML the editor's schema has no node, mark, or attribute for.
 *
 * The editor parses a text into the nodes and marks of its schema and writes the text anew from
 * them. Whatever the schema has no place for would get lost on the way: an element of unknown
 * type, an attribute of a known element. This extension gives all of it a place, so that a text
 * keeps its markup when it is edited in the formatted view:
 *
 * - Every attribute of a known element that the element's own extension does not handle (a class,
 *   a style, a data attribute, an id, ...) is kept with the node or mark and written again.
 * - An element of unknown type stays an element of that type: a block that holds blocks (e.g. a
 *   <div> around paragraphs) or a block that holds text (e.g. a <div> with text), each with
 *   editable content, and an inline element with text (e.g. a <span class> or a <sup>) as a mark
 *   on the text. Such an element is also kept within code and in a code block, and where it stands
 *   in or directly next to an element of the same type.
 * - Code and the code block take no formatting. Formatting a stored text has in them or around them
 *   (a bold word, a link, a colored span) is kept as if it were of unknown type: it stays what it is,
 *   and is no formatting to the commands of the editor. So are the attributes of the code in a code
 *   block. Where formatting covers code and other text, it stays ordinary formatting outside of the
 *   code, so that the text is written with one element for each part. A kept link does not grow when
 *   text is typed behind it.
 * - What cannot be edited safely or without changing its structure is kept as an opaque piece of
 *   source: an element that would act in the page (a script, an embedded frame, an event handler
 *   attribute, a script address), an element whose content mixes text with blocks, and an empty
 *   inline element. The editor shows its source and writes it back unchanged.
 *
 * Content pasted from the clipboard is parsed without this extension, so that pasting from another
 * application brings formatting the editor offers, not the markup of that application. Only the
 * elements that look like code (see {@link CODE_LIKE_TAGS}) are kept like code itself, without
 * their attributes.
 */
import { Extension, Mark, Node, getExtensionField, resolveExtensions } from '@tiptap/react';
import type { AnyExtension, Attribute, Editor } from '@tiptap/react';
import Code from '@tiptap/extension-code';
import CodeBlock from '@tiptap/extension-code-block';
import { isAllowedUri } from '@tiptap/extension-link';
import { DOMParser as PMDOMParser } from '@tiptap/pm/model';
import type { DOMOutputSpec, Schema, TagParseRule } from '@tiptap/pm/model';
import { Plugin, PluginKey } from '@tiptap/pm/state';

/** Name of the attribute holding the kept HTML attributes of a node or mark. */
export const HTML_ATTRIBUTES = 'htmlAttributes';

/** Name of the attribute holding the element type of an element of unknown type. */
const TAG = 'tag';

/** Name of the attribute holding the source of an opaque piece of HTML. */
const SOURCE = 'source';

/**
 * Name of the attribute telling elements of the same type apart that wrap the same or adjacent
 * text, see {@link occurrence}.
 */
const OCCURRENCE = 'occurrence';

/** Name of the attribute of a code block holding the kept HTML attributes of the code in it. */
const CODE_ATTRIBUTES = 'codeAttributes';

/** Node holding an element of unknown type whose content is blocks. */
export const HTML_BLOCK = 'htmlBlock';

/** Node holding an element of unknown type whose content is text. */
export const HTML_TEXT_BLOCK = 'htmlTextBlock';

/** Mark for an inline element of unknown type around text, enclosing the formatting of the text. */
export const HTML_INLINE = 'htmlInline';

/** Mark for an inline element of unknown type around text, standing within formatting of the text. */
export const HTML_INLINE_INNER = 'htmlInlineInner';

/** Mark for a link in code, kept as it is stored. */
export const HTML_LINK = 'htmlLink';

/** Mark for the formatting around code. */
export const HTML_AROUND_CODE = 'htmlAroundCode';

/** Mark for the formatting around code if a link is part of it. */
export const HTML_LINK_AROUND_CODE = 'htmlLinkAroundCode';

/** Name of the attribute holding the elements around code, from the outermost to the innermost. */
const ELEMENTS = 'elements';

/** An element around code, see {@link ELEMENTS}. */
interface KeptElement {
  tag: string;
  attributes: Record<string, string> | null;
  occurrence: string;
}

/** Node holding an opaque piece of HTML in place of a block. */
export const HTML_SOURCE_BLOCK = 'htmlSourceBlock';

/** Node holding an opaque piece of HTML within text. */
export const HTML_SOURCE_INLINE = 'htmlSourceInline';

/**
 * Element standing for an opaque piece of HTML in the text the editor writes, replaced by the
 * source it holds in {@link restoreHtmlSources}. It also carries such a piece through the clipboard
 * when it is copied within the editor.
 */
const SOURCE_ELEMENT = 'tl-html-source';

/** Attribute of a {@link SOURCE_ELEMENT} holding the source. */
const SOURCE_ATTRIBUTE = 'data-source';

/** Attribute of a {@link SOURCE_ELEMENT} marking a piece of HTML within text. */
const INLINE_ATTRIBUTE = 'data-inline';

/** Priority of the rule taking an element that acts in the page as opaque source, before all others. */
const SOURCE_PRIORITY = 1000;

/**
 * Priority of the rule taking what a code block has no place for as opaque source, before the rules
 * of all known elements.
 */
const CODE_BLOCK_SOURCE_PRIORITY = 210;

/** Priority of the rule keeping the formatting around code, before the rules of the code itself. */
const AROUND_CODE_PRIORITY = 220;

/** Priority of the rule keeping formatting in a code block, before the rules of all known elements. */
const CODE_BLOCK_FORMATTING_PRIORITY = 200;

/**
 * Priority of the rule keeping formatting in code within text, before the rules of the formatting
 * itself, but after those of elements that stand in code as a whole (the chip of a mention, the
 * placeholder of a masked link).
 */
const CODE_FORMATTING_PRIORITY = 90;

/** Priority of the rules for elements of unknown type, after all rules of known elements. */
const UNKNOWN_PRIORITY = 1;

/**
 * Elements that act in the page when displayed - run a script, load a document, play media, take
 * input - and are therefore never displayed in the editor, but kept as opaque source.
 */
const ACTIVE_TAGS = new Set([
  'script', 'noscript', 'style', 'link', 'meta', 'base', 'template', 'iframe', 'frame', 'frameset',
  'object', 'embed', 'applet', 'portal', 'form', 'input', 'button', 'select', 'option', 'optgroup',
  'textarea', 'video', 'audio', 'source', 'track', 'canvas', 'svg', 'math',
]);

/**
 * Elements that only structure a known element and are written by it again, e.g. the body of a
 * table. They are not taken for elements of unknown type.
 */
const STRUCTURE_TAGS = new Set([
  'html', 'head', 'body', 'title', 'tbody', 'thead', 'tfoot', 'colgroup', 'col', SOURCE_ELEMENT,
]);

/** Elements that are blocks, i.e. that do not stand within a line of text. */
const BLOCK_TAGS = new Set([
  'address', 'article', 'aside', 'blockquote', 'center', 'dd', 'details', 'dialog', 'dir', 'div',
  'dl', 'dt', 'fieldset', 'figcaption', 'figure', 'footer', 'form', 'h1', 'h2', 'h3', 'h4', 'h5',
  'h6', 'header', 'hgroup', 'hr', 'li', 'main', 'menu', 'nav', 'ol', 'p', 'pre', 'section',
  'summary', 'table', 'ul', 'iframe', 'video', 'audio', 'canvas', 'object', 'embed', 'script',
  'style', 'noscript', 'template', 'svg', 'math',
]);

/** Elements whose content may be blocks, so that a block element within them is a block. */
const CONTAINER_TAGS = new Set([
  'body', 'dl', 'address', 'article', 'aside', 'blockquote', 'center', 'dd', 'details', 'dialog', 'div',
  'fieldset', 'figure', 'footer', 'form', 'header', 'li', 'main', 'nav', 'section', 'td', 'th',
]);

/** Elements the editor reads as formatting of the text, besides a span with a style. */
const FORMATTING_TAGS = new Set(['a', 'b', 'code', 'del', 'em', 'i', 's', 'strike', 'strong', 'u']);

/** Element type of a link. */
const LINK_TAG = 'a';

/** The attributes a pasted link has in the editor. */
const LINK_ATTRIBUTES = new Set(['href', 'target', 'rel', 'class', 'title']);

/** The elements taking no formatting: code within text, and the code block. */
const CODE_ELEMENTS = 'code, pre';

/** Selector of the elements standing within text that a code block has no place for as such. */
const NO_CODE_BLOCK_CONTENT = 'img, span[data-masked]';

/** Inline elements of unknown type that look like code and are pasted like code. */
const CODE_LIKE_TAGS = new Set(['kbd', 'samp', 'tt']);

/** Element type names that can be written as an element of their own. */
const TAG_NAME = /^[a-z][a-z0-9-]*$/;

/** Attributes holding an address, which must not name a script. */
const SCRIPT_URL = /^\s*(javascript|vbscript|data\s*:\s*text\/html)\s*:?/i;

/**
 * Style properties the formatting marks of the editor take from any element (bold, italic,
 * underline, strike). They are formatting of the content then, not a style the element keeps.
 */
const FORMATTING_STYLES: Record<string, (value: string) => boolean> = {
  'font-weight': (value) => /^(bold(er)?|normal|[4-9]\d{2,})$/.test(value),
  'font-style': (value) => /^(italic|normal)$/.test(value),
  'text-decoration': (value) => /underline|line-through/.test(value),
  'text-decoration-line': (value) => /underline|line-through/.test(value),
};

/**
 * Style properties a node or mark takes as attributes of its own, by node or mark type, e.g. the
 * text color of a styled span.
 */
const OWN_STYLES: Record<string, string[]> = {
  textStyle: ['color', 'background-color', 'font-family', 'font-size', 'line-height'],
};

/** Whether the given attribute would act in the page: an event handler or a script address. */
function isActiveAttribute(name: string, value: string): boolean {
  return name.startsWith('on') || name === 'srcdoc' || SCRIPT_URL.test(value)
    || (name === 'style' && /javascript:|expression\s*\(/i.test(value));
}

/** Whether the given element acts in the page and must not be displayed in the editor. */
function isActive(element: HTMLElement): boolean {
  if (ACTIVE_TAGS.has(element.localName)) {
    return true;
  }
  for (const attribute of Array.from(element.attributes)) {
    if (isActiveAttribute(attribute.name.toLowerCase(), attribute.value)) {
      return true;
    }
  }
  return false;
}

/** Whether the given element is a block. */
function isBlock(element: Element): boolean {
  if (BLOCK_TAGS.has(element.localName)) {
    return true;
  }
  return Array.from(element.children).some(isBlock);
}

/** Elements whose content is text, so that an element within them stands within a line. */
const TEXT_TAGS = new Set(['p', 'h1', 'h2', 'h3', 'h4', 'h5', 'h6', 'pre']);

/** Whether the given element stands where a block may stand. */
function inBlockContext(element: Element): boolean {
  const parent = element.parentElement;
  if (parent == null || CONTAINER_TAGS.has(parent.localName)) {
    return true;
  }
  return !TEXT_TAGS.has(parent.localName) && Array.from(parent.children).some(isBlock);
}

/** Whether the content of the given element mixes text with blocks. */
function mixesTextWithBlocks(element: Element): boolean {
  const hasBlocks = Array.from(element.children).some(isBlock);
  return hasBlocks && Array.from(element.childNodes).some(
    (child) => child.nodeType === 3 && (child.textContent || '').trim() !== '');
}

/** Whether the given element is of unknown type and can be written as an element of its own. */
function isUnknown(element: HTMLElement): boolean {
  return !STRUCTURE_TAGS.has(element.localName) && TAG_NAME.test(element.localName) && !isActive(element);
}

/** Whether the given element is one that takes no formatting, or stands in such an element. */
function inCode(element: Element): boolean {
  return element.closest(CODE_ELEMENTS) != null;
}

/** Whether the given anchor in the text of an editor is a kept one in or around code, no link of the editor. */
export function isKeptLink(anchor: Element): boolean {
  return inCode(anchor) || anchor.querySelector(CODE_ELEMENTS) != null;
}

/** The code element around the whole content of the given code block, null if there is none. */
function codeOfBlock(pre: Element): HTMLElement | null {
  const code = pre.firstElementChild;
  return code != null && code.localName === 'code' && pre.childElementCount === 1
    && (pre.textContent || '').trim() === (code.textContent || '').trim() ? code as HTMLElement : null;
}

/**
 * The given style without the properties the node or mark of the given type takes as formatting or
 * as attributes of its own, or null if nothing is left.
 */
function keptStyle(type: string, style: string): string | null {
  const own = OWN_STYLES[type] || [];
  const kept = style.split(';').map((declaration) => declaration.trim()).filter((declaration) => {
    if (declaration === '') {
      return false;
    }
    const colon = declaration.indexOf(':');
    if (colon < 0) {
      return true;
    }
    const property = declaration.substring(0, colon).trim().toLowerCase();
    const value = declaration.substring(colon + 1).trim().toLowerCase();
    if (own.includes(property)) {
      return false;
    }
    const formatting = FORMATTING_STYLES[property];
    return !(formatting && formatting(value));
  });
  return kept.length === 0 ? null : kept.join('; ');
}

/**
 * The attributes of the given element that the node or mark of the given type does not handle
 * itself, or null if there are none. The style is kept as a whole where no formatting is taken.
 */
function keptAttributes(type: string, element: HTMLElement, handled: Set<string>, wholeStyle = inCode(element)): Record<string, string> | null {
  const result: Record<string, string> = {};
  let any = false;
  for (const attribute of Array.from(element.attributes)) {
    const name = attribute.name;
    if (handled.has(name) || isActiveAttribute(name.toLowerCase(), attribute.value)) {
      continue;
    }
    const value = name === 'style' && !wholeStyle ? keptStyle(type, attribute.value) : attribute.value;
    if (value == null) {
      continue;
    }
    result[name] = value;
    any = true;
  }
  return any ? result : null;
}

/** The attribute definitions of a node or mark holding the kept attributes of its element. */
function keptAttributesSpec(type: string, handled: Set<string>) {
  return {
    [HTML_ATTRIBUTES]: {
      default: null,
      keepOnSplit: true,
      parseHTML: (element: HTMLElement) => keptAttributes(type, element, handled),
      renderHTML: (attributes: Record<string, unknown>) =>
        (attributes[HTML_ATTRIBUTES] as Record<string, string> | null) || {},
    },
  };
}

/** The attribute definitions of an element of unknown type. */
function unknownElementAttributes(type: string) {
  return {
    [TAG]: {
      default: 'div',
      rendered: false,
      parseHTML: (element: HTMLElement) => element.localName,
    },
    [HTML_ATTRIBUTES]: {
      default: null,
      rendered: false,
      parseHTML: (element: HTMLElement) => keptAttributes(type, element, new Set()),
    },
  };
}

/** The attribute definitions of an opaque piece of HTML. */
function sourceAttributes() {
  return {
    [SOURCE]: {
      default: '',
      rendered: false,
      parseHTML: (element: HTMLElement) => element.localName === SOURCE_ELEMENT
        ? element.getAttribute(SOURCE_ATTRIBUTE) || ''
        : element.outerHTML,
    },
  };
}

/** Rule reading a {@link SOURCE_ELEMENT}, which stands for an opaque piece of HTML. */
function sourceElementRule(inline: boolean): TagParseRule {
  return {
    tag: SOURCE_ELEMENT,
    priority: SOURCE_PRIORITY,
    getAttrs: (element: HTMLElement) => element.hasAttribute(INLINE_ATTRIBUTE) === inline ? {} : false,
  };
}

/** Writes an opaque piece of HTML as the {@link SOURCE_ELEMENT} standing for it. */
function renderSource(source: string, inline: boolean) {
  const attributes: Record<string, string> = { [SOURCE_ATTRIBUTE]: source };
  if (inline) {
    attributes[INLINE_ATTRIBUTE] = '';
  }
  return [SOURCE_ELEMENT, attributes] as [string, Record<string, string>];
}

/** Displays an opaque piece of HTML in the editor as its source. */
function sourceView(inline: boolean) {
  return ({ node }: { node: { attrs: Record<string, unknown> } }) => {
    const dom = document.createElement(inline ? 'span' : 'div');
    dom.className = 'tl-rich-text__markup tl-type-code' + (inline ? ' tl-rich-text__markup--inline' : '');
    dom.contentEditable = 'false';
    dom.textContent = String(node.attrs[SOURCE] || '');
    return { dom };
  };
}

/**
 * Replaces each element standing for an opaque piece of HTML in the given text by the source it
 * holds.
 */
export function restoreHtmlSources(html: string): string {
  if (html.indexOf(SOURCE_ELEMENT) < 0) {
    return html;
  }
  const pattern = new RegExp('<' + SOURCE_ELEMENT + ' ' + SOURCE_ATTRIBUTE + '="([^"]*)"[^>]*></' + SOURCE_ELEMENT + '>', 'g');
  return html.replace(pattern, (_match, source: string) => source
    .replace(/&quot;/g, '"')
    .replace(/&lt;/g, '<')
    .replace(/&gt;/g, '>')
    .replace(/&nbsp;/g, ' ')
    .replace(/&amp;/g, '&'));
}

/** Block element of unknown type holding blocks, e.g. a <div> around paragraphs. */
const HtmlBlock = Node.create({
  name: HTML_BLOCK,
  group: 'block',
  content: 'block+',
  defining: true,

  addAttributes() {
    return unknownElementAttributes(HTML_BLOCK);
  },

  parseHTML() {
    return [{
      tag: '*',
      priority: UNKNOWN_PRIORITY,
      getAttrs: (element: HTMLElement) => isUnknown(element) && isBlock(element) && inBlockContext(element)
        && Array.from(element.children).some(isBlock) && !mixesTextWithBlocks(element) ? {} : false,
    }];
  },

  renderHTML({ node }) {
    return [node.attrs[TAG], node.attrs[HTML_ATTRIBUTES] || {}, 0];
  },
});

/** Block element of unknown type holding text, e.g. a <div> with text. */
const HtmlTextBlock = Node.create({
  name: HTML_TEXT_BLOCK,
  group: 'block',
  content: 'inline*',
  defining: true,

  addAttributes() {
    return unknownElementAttributes(HTML_TEXT_BLOCK);
  },

  parseHTML() {
    return [{
      tag: '*',
      priority: UNKNOWN_PRIORITY,
      getAttrs: (element: HTMLElement) => isUnknown(element) && BLOCK_TAGS.has(element.localName)
        && inBlockContext(element) && !Array.from(element.children).some(isBlock) ? {} : false,
    }];
  },

  renderHTML({ node }) {
    return [node.attrs[TAG], node.attrs[HTML_ATTRIBUTES] || {}, 0];
  },
});

/** Whether the given element is the styled text of the editor, see TextStyle. */
function isStyledText(element: Element): boolean {
  return element.localName === 'span' && element.hasAttribute('style');
}

/** Whether the given element is the code element around the content of a code block. */
function isCodeOfBlock(element: Element): boolean {
  const parent = element.parentElement;
  return parent != null && parent.localName === 'pre' && codeOfBlock(parent) === element;
}

/** Whether the given inline element stands within formatting of the text. */
function inFormatting(element: Element): boolean {
  for (let outer = element.parentElement; outer != null && !BLOCK_TAGS.has(outer.localName); outer = outer.parentElement) {
    if ((FORMATTING_TAGS.has(outer.localName) || isStyledText(outer)) && !isCodeOfBlock(outer)) {
      return true;
    }
  }
  return false;
}

/**
 * Tells the given inline element apart from those of the same type it stands in or directly next to.
 *
 * Equal marks on the same or on adjacent text are one mark to the editor, so that the elements of
 * `<kbd><kbd>Ctrl</kbd><kbd>S</kbd></kbd>` would become a single one. The value is the number of
 * enclosing elements of the same type, and which of two alternating values the element has in a row
 * of adjacent ones.
 */
function occurrence(element: Element): string {
  let depth = 0;
  for (let outer = element.parentElement; outer != null && !BLOCK_TAGS.has(outer.localName); outer = outer.parentElement) {
    if (outer.localName === element.localName) {
      depth++;
    }
  }
  let index = 0;
  for (let before = element.previousSibling; before != null && before.nodeName === element.nodeName; before = before.previousSibling) {
    index++;
  }
  return depth + '.' + (index % 2);
}

/** Whether a link of the editor can have the given address. */
function isLinkAddress(href: string | null | undefined): boolean {
  return !!href && !!isAllowedUri(href);
}

/** Whether the editor reads the given element, standing outside of code, as formatting of the text. */
function isFormatting(element: HTMLElement): boolean {
  switch (element.localName) {
    case 'code':
      return false;
    case LINK_TAG:
      return isLinkAddress(element.getAttribute('href'));
    case 'b':
      return element.style.fontWeight !== 'normal';
    default:
      return FORMATTING_TAGS.has(element.localName) || isStyledText(element);
  }
}

/** Whether the given element has content, and all of it stands in code. */
function holdsOnlyCode(element: Element): boolean {
  return element.childNodes.length > 0 && Array.from(element.childNodes).every((child) => child.nodeType === 1
    ? (child as Element).matches(CODE_ELEMENTS) || holdsOnlyCode(child as Element)
    : child.nodeType !== 3 || child.textContent === '');
}

/**
 * Whether the given element of unknown type is kept with the formatting around code: it stands
 * between the formatting and the code.
 */
function isKeptAroundCode(element: HTMLElement): boolean {
  return isUnknown(element) && !isBlock(element) && !isFormatting(element) && inFormatting(element) && !inCode(element)
    && holdsOnlyCode(element);
}

/** The formatting the style of the given element gives its content, or null if there is none. */
function formattingStyle(element: HTMLElement): string | null {
  const formatting = (element.getAttribute('style') || '').split(';').map((declaration) => declaration.trim())
    .filter((declaration) => {
      const [property, value] = declaration.split(':', 2).map((part) => part.trim().toLowerCase());
      return value !== undefined && value !== 'normal' && FORMATTING_STYLES[property]?.(value)
        && !isActiveAttribute('style', declaration);
    });
  return formatting.length === 0 ? null : formatting.join('; ');
}

/**
 * The elements around the given code that code cannot take as formatting, from the outermost to the
 * innermost.
 */
function elementsAroundCode(code: HTMLElement): KeptElement[] {
  const result: KeptElement[] = [];
  for (let outer = code.parentElement; outer != null && !outer.hasAttribute('contenteditable'); outer = outer.parentElement) {
    if (isFormatting(outer) || isKeptAroundCode(outer)) {
      result.unshift({
        tag: outer.localName,
        attributes: keptAttributes(HTML_AROUND_CODE, outer, new Set(), true),
        occurrence: occurrence(outer),
      });
      continue;
    }
    // The style of any other element is formatting of its content, see keptStyle().
    const style = formattingStyle(outer);
    if (style != null) {
      result.unshift({ tag: 'span', attributes: { style }, occurrence: '' });
    }
  }
  return result;
}

/** Whether a link is among the given elements. */
function hasLink(elements: KeptElement[]): boolean {
  return elements.some((element) => element.tag === LINK_TAG);
}

/** The rule reading an inline element of unknown type, for those within formatting or for the others. */
function inlineRule(inner: boolean): TagParseRule {
  return {
    tag: '*',
    priority: UNKNOWN_PRIORITY,
    getAttrs: (element: HTMLElement) => isUnknown(element) && !isBlock(element) && !isStyledText(element)
      && (element.textContent || '') !== '' && inFormatting(element) === inner && !isKeptAroundCode(element) ? {} : false,
  };
}

/**
 * The rule keeping formatting in a code block or in code within text, for formatting the given
 * condition holds for.
 */
function formattingInCodeRule(condition: (element: Element) => boolean, inBlock: boolean): TagParseRule {
  return {
    tag: '*',
    priority: inBlock ? CODE_BLOCK_FORMATTING_PRIORITY : CODE_FORMATTING_PRIORITY,
    getAttrs: (element: HTMLElement) => {
      const parent = element.parentElement;
      if (parent == null || !inCode(parent) || (parent.closest('pre') != null) !== inBlock) {
        return false;
      }
      return (FORMATTING_TAGS.has(element.localName) || isStyledText(element)) && !isActive(element) && !isBlock(element)
        && codeOfBlock(parent) !== element && (element.textContent || '') !== '' && condition(element)
        ? {} : false;
    },
  };
}

/** Whether the given formatting is a link. */
function isLink(element: Element): boolean {
  return element.localName === LINK_TAG;
}

/** Whether the given formatting is no link and stands within no other formatting. */
function isOuterFormatting(element: Element): boolean {
  return !isLink(element) && !inFormatting(element);
}

/** Whether the given formatting is no link and stands within other formatting. */
function isInnerFormatting(element: Element): boolean {
  return !isLink(element) && inFormatting(element);
}

/** Inline element of unknown type around text, e.g. a <span class> or a <sup>. */
const HtmlInline = Mark.create({
  name: HTML_INLINE,

  // Several such elements may wrap the same text.
  excludes: '',

  addAttributes() {
    return {
      ...unknownElementAttributes(this.name),
      [OCCURRENCE]: {
        default: '',
        rendered: false,
        parseHTML: occurrence,
      },
    };
  },

  parseHTML() {
    return [formattingInCodeRule(isOuterFormatting, true), formattingInCodeRule(isOuterFormatting, false), inlineRule(false)];
  },

  renderHTML({ mark }) {
    return [mark.attrs[TAG], mark.attrs[HTML_ATTRIBUTES] || {}, 0];
  },
});

/**
 * Inline element of unknown type within formatting of the text, e.g. the <kbd> in
 * `<code>press <kbd>S</kbd> now</code>`.
 *
 * The marks on a text are written in the order of their extensions. This one is the last, so that
 * the formatting around the element stays in one piece.
 */
const HtmlInlineInner = HtmlInline.extend({
  name: HTML_INLINE_INNER,
  priority: 1,

  parseHTML() {
    return [formattingInCodeRule(isInnerFormatting, true), formattingInCodeRule(isInnerFormatting, false), inlineRule(true)];
  },
});

/** Link in code. It encloses the formatting of its text, as a link of the editor does. */
const HtmlLink = HtmlInline.extend({
  name: HTML_LINK,
  priority: 2,
  inclusive: false,

  parseHTML() {
    return [formattingInCodeRule(isLink, true), formattingInCodeRule(isLink, false)];
  },
});

/** The rule reading the formatting around code, with a link among it or without. */
function aroundCodeRule(link: boolean): TagParseRule {
  return {
    tag: CODE_ELEMENTS,
    priority: AROUND_CODE_PRIORITY,
    // The code itself is read by its own rule.
    consuming: false,
    getAttrs: (element: HTMLElement) => {
      if (element.parentElement == null || inCode(element.parentElement)) {
        return false;
      }
      const elements = elementsAroundCode(element);
      return elements.length > 0 && hasLink(elements) === link ? { [ELEMENTS]: elements } : false;
    },
  };
}

/** The formatting around code, which takes none itself. */
const HtmlAroundCode = Mark.create({
  name: HTML_AROUND_CODE,
  excludes: '',

  addAttributes() {
    return { [ELEMENTS]: { default: [], rendered: false, parseHTML: () => null } };
  },

  parseHTML() {
    return [aroundCodeRule(false)];
  },

  renderHTML({ mark }) {
    return (mark.attrs[ELEMENTS] as KeptElement[])
      .reduceRight<unknown>((content, { tag, attributes }) => [tag, attributes || {}, content], 0) as DOMOutputSpec;
  },
});

/** The formatting around code with a link among it. */
const HtmlLinkAroundCode = HtmlAroundCode.extend({
  name: HTML_LINK_AROUND_CODE,
  inclusive: false,

  parseHTML() {
    return [aroundCodeRule(true)];
  },
});

/** The marks for inline elements of unknown type. */
const UNKNOWN_MARKS = [HTML_INLINE, HTML_INLINE_INNER];

/** The marks for the formatting around code. */
const AROUND_CODE_MARKS = [HTML_AROUND_CODE, HTML_LINK_AROUND_CODE];

/** The marks for everything kept in a line of text. */
const INLINE_MARKS = [...UNKNOWN_MARKS, HTML_LINK, ...AROUND_CODE_MARKS];

/** The names of all marks of the given editor. */
function markNames(editor: Editor | undefined): string[] {
  return resolveExtensions(editor?.options.extensions || [])
    .filter((extension) => extension.type === 'mark')
    .map((extension) => extension.name);
}

/** Code within text: takes no other formatting, but keeps the elements of unknown type in and around it. */
const HtmlCode = Code.extend({
  excludes() {
    return markNames(this.editor).filter((name) => !INLINE_MARKS.includes(name)).join(' ');
  },
});

/**
 * Code block: takes no formatting, but keeps the inline elements of unknown type in it, also as
 * opaque source, and the attributes of the code element around its content.
 */
const HtmlCodeBlock = CodeBlock.extend({
  content: '(text | ' + HTML_SOURCE_INLINE + ')*',
  marks: INLINE_MARKS.join(' '),

  addAttributes() {
    const { language, ...others } = (this.parent?.() || {}) as Record<string, Attribute>;
    return {
      ...others,
      language: {
        ...language,
        parseHTML: (element: HTMLElement) => codeOfBlock(element) != null ? language?.parseHTML?.(element) : null,
      },
      [CODE_ATTRIBUTES]: {
        default: null,
        rendered: false,
        parseHTML: (element: HTMLElement) => {
          const code = codeOfBlock(element);
          return code == null ? null : keptAttributes(this.name, code, new Set());
        },
      },
    };
  },

  renderHTML({ node, HTMLAttributes }) {
    const kept = node.attrs[CODE_ATTRIBUTES] as Record<string, string> | null;
    const language = node.attrs.language ? this.options.languageClassPrefix + node.attrs.language : null;
    return ['pre', HTMLAttributes, ['code', kept?.class ? kept : { ...kept, class: language }, 0]];
  },
});

/**
 * Opaque piece of HTML in place of a block: an element that acts in the page, or an element of
 * unknown type whose content mixes text with blocks.
 */
const HtmlSourceBlock = Node.create({
  name: HTML_SOURCE_BLOCK,
  group: 'block',
  atom: true,
  selectable: true,

  addAttributes() {
    return sourceAttributes();
  },

  parseHTML() {
    return [
      sourceElementRule(false),
      {
        tag: '*',
        priority: SOURCE_PRIORITY,
        getAttrs: (element: HTMLElement) => !STRUCTURE_TAGS.has(element.localName) && isActive(element)
          && isBlock(element) && inBlockContext(element) ? {} : false,
      },
      {
        tag: '*',
        priority: UNKNOWN_PRIORITY,
        getAttrs: (element: HTMLElement) => isUnknown(element) && isBlock(element) && inBlockContext(element)
          && mixesTextWithBlocks(element) ? {} : false,
      },
    ];
  },

  renderHTML({ node }) {
    return renderSource(String(node.attrs[SOURCE]), false);
  },

  addNodeView() {
    return sourceView(false);
  },
});

/**
 * Opaque piece of HTML within text: an element that acts in the page, an empty inline element of
 * unknown type, or an element of unknown type that cannot be written as an element of its own.
 */
const HtmlSourceInline = Node.create({
  name: HTML_SOURCE_INLINE,
  group: 'inline',
  inline: true,
  atom: true,
  selectable: true,

  addAttributes() {
    return sourceAttributes();
  },

  parseHTML() {
    return [
      sourceElementRule(true),
      {
        tag: '*',
        priority: SOURCE_PRIORITY,
        getAttrs: (element: HTMLElement) => !STRUCTURE_TAGS.has(element.localName) && isActive(element)
          && !(isBlock(element) && inBlockContext(element)) ? {} : false,
      },
      {
        tag: NO_CODE_BLOCK_CONTENT,
        priority: CODE_BLOCK_SOURCE_PRIORITY,
        getAttrs: (element: HTMLElement) => element.closest('pre') != null ? {} : false,
      },
      {
        tag: '*',
        priority: UNKNOWN_PRIORITY,
        getAttrs: (element: HTMLElement) => !STRUCTURE_TAGS.has(element.localName) && !isActive(element)
          && ((!TAG_NAME.test(element.localName)) || (!isBlock(element) && (element.textContent || '') === ''))
          ? {} : false,
      },
    ];
  },

  renderHTML({ node }) {
    return renderSource(String(node.attrs[SOURCE]), true);
  },

  addNodeView() {
    return sourceView(true);
  },
});

/** The node and mark types of this extension, which hold their element's attributes themselves. */
const OWN_TYPES = new Set([HTML_BLOCK, HTML_TEXT_BLOCK, ...INLINE_MARKS, HTML_SOURCE_BLOCK, HTML_SOURCE_INLINE]);

/** Types without an element of their own. */
const ELEMENTLESS_TYPES = new Set(['doc', 'text']);

/** Whether the given rule is one of this extension's rules for elements of unknown type. */
function isPassthroughRule(rule: { tag?: string }): boolean {
  return rule.tag === '*' || rule.tag === NO_CODE_BLOCK_CONTENT;
}

/** The rule reading a pasted element that looks like code. */
function codeLikeClipboardRule(rule: TagParseRule): TagParseRule {
  const inner = rule.mark === HTML_INLINE_INNER;
  return {
    ...rule,
    getAttrs: (element: HTMLElement) => CODE_LIKE_TAGS.has(element.localName) && !isBlock(element)
      && inFormatting(element) === inner
      ? { [TAG]: element.localName, [OCCURRENCE]: occurrence(element) } : false,
  };
}

/**
 * The rule reading the formatting around pasted code. A pasted link has the attributes it has
 * elsewhere, the other formatting has none. The styles another application writes to all its content
 * are not taken.
 */
function aroundCodeClipboardRule(rule: TagParseRule): TagParseRule {
  return {
    ...rule,
    tag: 'code',
    getAttrs: (element: HTMLElement) => {
      const attrs = rule.getAttrs?.(element);
      const elements = ((attrs || {}) as Record<string, KeptElement[]>)[ELEMENTS]
        ?.filter(({ tag, attributes }) => tag === LINK_TAG ? isLinkAddress(attributes?.href) : FORMATTING_TAGS.has(tag))
        .map((kept) => ({
          ...kept,
          attributes: kept.tag !== LINK_TAG ? null : Object.fromEntries(
            Object.entries(kept.attributes || {}).filter(([name]) => LINK_ATTRIBUTES.has(name))),
        }));
      return elements && elements.length > 0 ? { [ELEMENTS]: elements } : false;
    },
  };
}

/**
 * The parser for content pasted from the clipboard: the parser of the schema without the rules for
 * elements of unknown type, except those that look like code, and without keeping attributes.
 */
function clipboardParser(schema: Schema): PMDOMParser {
  const rules = PMDOMParser.fromSchema(schema).rules
    .filter((rule) => !isPassthroughRule(rule as { tag?: string }) || UNKNOWN_MARKS.includes(rule.mark || ''))
    .map((rule) => {
      const tagRule = rule as TagParseRule;
      if (isPassthroughRule(tagRule)) {
        return codeLikeClipboardRule(tagRule);
      }
      if (AROUND_CODE_MARKS.includes(tagRule.mark || '')) {
        return aroundCodeClipboardRule(tagRule);
      }
      if (!tagRule.tag || !tagRule.getAttrs) {
        return rule;
      }
      const getAttrs = tagRule.getAttrs;
      return {
        ...tagRule,
        getAttrs: (element: HTMLElement) => {
          const attrs = getAttrs(element);
          if (attrs && typeof attrs === 'object') {
            const { [HTML_ATTRIBUTES]: _dropped, [CODE_ATTRIBUTES]: _droppedOfCode, ...rest } = attrs;
            return rest;
          }
          return attrs;
        },
      };
    });
  return new PMDOMParser(schema, rules);
}

/** The names of the attributes the given node or mark extension defines itself. */
function ownAttributeNames(extension: AnyExtension): Set<string> {
  const addAttributes = getExtensionField<() => Record<string, unknown>>(extension, 'addAttributes', {
    name: extension.name,
    options: extension.options,
    storage: extension.storage,
  });
  return new Set(addAttributes ? Object.keys(addAttributes() || {}) : []);
}

/**
 * Keeps the HTML the editor's schema has no place for, see the description of this file.
 *
 * Must come before the extensions of the formatting it is combined with, so that an element of
 * unknown type encloses the formatting of its content. Brings code within text and the code block,
 * which must not be added by another extension (e.g. the starter kit).
 */
export const HtmlPassthrough = Extension.create({
  name: 'htmlPassthrough',

  addExtensions() {
    return [
      HtmlBlock, HtmlTextBlock, HtmlInline, HtmlAroundCode, HtmlLinkAroundCode, HtmlLink, HtmlInlineInner,
      HtmlSourceBlock, HtmlSourceInline, HtmlCode, HtmlCodeBlock,
    ];
  },

  addGlobalAttributes() {
    // An attribute of the element of a known node or mark is kept unless the node or mark
    // handles it itself. Global attributes are written before the node's own, so that what the
    // node writes itself (e.g. a style property) wins.
    return (this.extensions as AnyExtension[])
      .filter((extension) => !OWN_TYPES.has(extension.name) && !ELEMENTLESS_TYPES.has(extension.name))
      .map((extension) => ({
        types: [extension.name],
        attributes: keptAttributesSpec(extension.name, ownAttributeNames(extension)),
      }));
  },

  addProseMirrorPlugins() {
    return [new Plugin({
      key: new PluginKey('htmlPassthroughClipboard'),
      props: {
        clipboardParser: clipboardParser(this.editor.schema),
      },
    })];
  },
});
