/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tracker.jira;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.commonmark.node.BlockQuote;
import org.commonmark.node.BulletList;
import org.commonmark.node.Code;
import org.commonmark.node.Emphasis;
import org.commonmark.node.FencedCodeBlock;
import org.commonmark.node.HardLineBreak;
import org.commonmark.node.Heading;
import org.commonmark.node.HtmlBlock;
import org.commonmark.node.HtmlInline;
import org.commonmark.node.Image;
import org.commonmark.node.IndentedCodeBlock;
import org.commonmark.node.Link;
import org.commonmark.node.ListItem;
import org.commonmark.node.Node;
import org.commonmark.node.OrderedList;
import org.commonmark.node.Paragraph;
import org.commonmark.node.SoftLineBreak;
import org.commonmark.node.StrongEmphasis;
import org.commonmark.node.Text;
import org.commonmark.node.ThematicBreak;
import org.commonmark.parser.Parser;

/**
 * Conversion of Markdown from and to the Atlassian Document Format (ADF) of the descriptions and
 * comments of Jira Cloud.
 *
 * <p>
 * Markdown is read by the parser of the library {@code commonmark-java}; its paragraphs, headings,
 * bullet and ordered lists, code blocks, quotes, thematic breaks, emphasis, strong emphasis, inline
 * code and links become the ADF nodes and marks of the same meaning. A line break within a
 * paragraph is kept as a hard break, so the text reads in Jira as it was written; an image becomes
 * its description, HTML its text. Jira refuses a document with a node or a mark in a place the format
 * does not allow: a heading in a list or a quote becomes strong text, a quote in them its content, a
 * thematic break in them is left out, and inline code keeps no mark but a link.
 * </p>
 *
 * <p>
 * ADF is written back as Markdown of the same subset, plus strike-through ({@code ~~}); the blocks
 * of an item of a list are separated by a line break, as in a tight list. A node of
 * another kind - e.g. a table, a panel, a mention or an emoji - degrades to its text: its content,
 * or the text, URL or short name of its attributes; a node without text, e.g. an attached image, is
 * left out. Nothing the format of Jira Cloud may hold makes the conversion fail.
 * </p>
 */
final class AdfMarkdown {

	/** Member of an ADF node: its kind. */
	static final String TYPE = "type";

	/** Member of an ADF node: its child nodes. */
	static final String CONTENT = "content";

	/** Member of an ADF text node: its text. */
	static final String TEXT = "text";

	/** Member of an ADF node: its attributes. */
	static final String ATTRS = "attrs";

	/** Member of an ADF text node: its marks. */
	static final String MARKS = "marks";

	/** Member of an ADF document: the version of the format. */
	static final String VERSION = "version";

	/** Attribute of a heading: its level. */
	static final String ATTR_LEVEL = "level";

	/** Attribute of an ordered list: its first number. */
	static final String ATTR_ORDER = "order";

	/** Attribute of a code block: its language. */
	static final String ATTR_LANGUAGE = "language";

	/** Attribute of a link: its target. */
	static final String ATTR_HREF = "href";

	/** Attribute of a card or a link: its target. */
	static final String ATTR_URL = "url";

	/** Attribute of an emoji: its name. */
	static final String ATTR_SHORT_NAME = "shortName";

	/** The node of a document. */
	static final String DOC = "doc";

	/** The node of a paragraph. */
	static final String PARAGRAPH = "paragraph";

	/** The node of a heading. */
	static final String HEADING = "heading";

	/** The node of a bullet list. */
	static final String BULLET_LIST = "bulletList";

	/** The node of an ordered list. */
	static final String ORDERED_LIST = "orderedList";

	/** The node of an item of a list. */
	static final String LIST_ITEM = "listItem";

	/** The node of a code block. */
	static final String CODE_BLOCK = "codeBlock";

	/** The node of a quote. */
	static final String BLOCKQUOTE = "blockquote";

	/** The node of a thematic break. */
	static final String RULE = "rule";

	/** The node of a text. */
	static final String TEXT_NODE = "text";

	/** The node of a line break. */
	static final String HARD_BREAK = "hardBreak";

	/** The mark of emphasis. */
	static final String MARK_EM = "em";

	/** The mark of strong emphasis. */
	static final String MARK_STRONG = "strong";

	/** The mark of inline code. */
	static final String MARK_CODE = "code";

	/** The mark of a link. */
	static final String MARK_LINK = "link";

	/** The mark of struck-through text. */
	static final String MARK_STRIKE = "strike";

	/** The version of the ADF documents written. */
	static final int ADF_VERSION = 1;

	private static final Parser PARSER = Parser.builder().build();

	private static final String FENCE = "```";

	private AdfMarkdown() {
		// Static operations only.
	}

	/**
	 * The ADF document of the given Markdown.
	 *
	 * @param markdown
	 *        The Markdown, {@code null} for an empty document.
	 * @return The document as JSON value: maps, lists, strings and numbers.
	 */
	public static Map<String, Object> toAdf(String markdown) {
		Node document = PARSER.parse(markdown == null ? "" : markdown);
		Map<String, Object> result = new LinkedHashMap<>();
		result.put(TYPE, DOC);
		result.put(VERSION, Integer.valueOf(ADF_VERSION));
		result.put(CONTENT, blocks(document));
		return result;
	}

	private static List<Object> blocks(Node parent) {
		List<Object> result = new ArrayList<>();
		for (Node node = parent.getFirstChild(); node != null; node = node.getNext()) {
			result.add(block(node));
		}
		return result;
	}

	/**
	 * The blocks of a quote or of an item of a list, which may contain paragraphs, lists and code only.
	 */
	private static List<Object> nestedBlocks(Node parent) {
		List<Object> result = new ArrayList<>();
		for (Node node = parent.getFirstChild(); node != null; node = node.getNext()) {
			if (node instanceof BlockQuote) {
				result.addAll(nestedBlocks(node));
			} else if (node instanceof Heading) {
				result.add(node(PARAGRAPH, inlines(node, List.of(Map.of(TYPE, MARK_STRONG)))));
			} else if (!(node instanceof ThematicBreak)) {
				result.add(block(node));
			}
		}
		return result;
	}

	/**
	 * The given blocks with a paragraph first, if there are none or the first one is a list.
	 */
	private static List<Object> startingWithText(List<Object> blocks) {
		if (blocks.isEmpty() || List.of(BULLET_LIST, ORDERED_LIST).contains(type(blocks.get(0)))) {
			blocks.add(0, node(PARAGRAPH, List.of()));
		}
		return blocks;
	}

	private static Map<String, Object> block(Node node) {
		if (node instanceof Paragraph) {
			return node(PARAGRAPH, inlines(node, List.of()));
		}
		if (node instanceof Heading heading) {
			Map<String, Object> result = node(HEADING, inlines(node, List.of()));
			result.put(ATTRS, Map.of(ATTR_LEVEL, Integer.valueOf(heading.getLevel())));
			return result;
		}
		if (node instanceof BulletList) {
			return node(BULLET_LIST, items(node));
		}
		if (node instanceof OrderedList list) {
			Map<String, Object> result = node(ORDERED_LIST, items(node));
			Integer start = list.getMarkerStartNumber();
			if (start != null && start.intValue() != 1) {
				result.put(ATTRS, Map.of(ATTR_ORDER, start));
			}
			return result;
		}
		if (node instanceof FencedCodeBlock code) {
			return codeBlock(code.getInfo(), code.getLiteral());
		}
		if (node instanceof IndentedCodeBlock code) {
			return codeBlock(null, code.getLiteral());
		}
		if (node instanceof BlockQuote) {
			List<Object> content = nestedBlocks(node);
			return node(BLOCKQUOTE, content.isEmpty() ? startingWithText(content) : content);
		}
		if (node instanceof ThematicBreak) {
			return Map.of(TYPE, RULE);
		}
		if (node instanceof HtmlBlock html) {
			return node(PARAGRAPH, texts(stripEnd(html.getLiteral()), List.of()));
		}
		// A block of an extension: its inline content as paragraph.
		return node(PARAGRAPH, inlines(node, List.of()));
	}

	private static List<Object> items(Node list) {
		List<Object> result = new ArrayList<>();
		for (Node item = list.getFirstChild(); item != null; item = item.getNext()) {
			if (item instanceof ListItem) {
				result.add(node(LIST_ITEM, startingWithText(nestedBlocks(item))));
			}
		}
		return result;
	}

	private static Map<String, Object> codeBlock(String info, String literal) {
		String text = literal == null ? "" : literal;
		if (text.endsWith("\n")) {
			text = text.substring(0, text.length() - 1);
		}
		Map<String, Object> result = node(CODE_BLOCK, text.isEmpty() ? List.of() : List.of(text(text, List.of())));
		String language = info == null ? "" : info.strip();
		int space = language.indexOf(' ');
		if (space >= 0) {
			language = language.substring(0, space);
		}
		if (!language.isEmpty()) {
			result.put(ATTRS, Map.of(ATTR_LANGUAGE, language));
		}
		return result;
	}

	private static List<Object> inlines(Node parent, List<Object> marks) {
		List<Object> result = new ArrayList<>();
		for (Node node = parent.getFirstChild(); node != null; node = node.getNext()) {
			inline(node, marks, result);
		}
		return result;
	}

	private static void inline(Node node, List<Object> marks, List<Object> out) {
		if (node instanceof Text text) {
			out.addAll(texts(text.getLiteral(), marks));
		} else if (node instanceof Code code) {
			List<Object> links = marks.stream().filter(mark -> MARK_LINK.equals(type(mark))).toList();
			out.addAll(texts(code.getLiteral(), with(links, Map.of(TYPE, MARK_CODE))));
		} else if (node instanceof Emphasis) {
			out.addAll(inlines(node, with(marks, Map.of(TYPE, MARK_EM))));
		} else if (node instanceof StrongEmphasis) {
			out.addAll(inlines(node, with(marks, Map.of(TYPE, MARK_STRONG))));
		} else if (node instanceof Link link) {
			out.addAll(inlines(node,
				with(marks, Map.of(TYPE, MARK_LINK, ATTRS, Map.of(ATTR_HREF, link.getDestination())))));
		} else if (node instanceof Image) {
			out.addAll(inlines(node, marks));
		} else if (node instanceof SoftLineBreak || node instanceof HardLineBreak) {
			out.add(Map.of(TYPE, HARD_BREAK));
		} else if (node instanceof HtmlInline html) {
			out.addAll(texts(html.getLiteral(), marks));
		} else {
			out.addAll(inlines(node, marks));
		}
	}

	private static List<Object> with(List<Object> marks, Map<String, Object> mark) {
		if (marks.contains(mark)) {
			return marks;
		}
		List<Object> result = new ArrayList<>(marks);
		result.add(mark);
		return result;
	}

	private static List<Object> texts(String text, List<Object> marks) {
		if (text == null || text.isEmpty()) {
			// ADF has no empty text node.
			return List.of();
		}
		return List.of(text(text, marks));
	}

	private static Map<String, Object> text(String text, List<Object> marks) {
		Map<String, Object> result = new LinkedHashMap<>();
		result.put(TYPE, TEXT_NODE);
		result.put(TEXT, text);
		if (!marks.isEmpty()) {
			result.put(MARKS, List.copyOf(marks));
		}
		return result;
	}

	private static Map<String, Object> node(String type, List<Object> content) {
		Map<String, Object> result = new LinkedHashMap<>();
		result.put(TYPE, type);
		result.put(CONTENT, content);
		return result;
	}

	private static String stripEnd(String text) {
		return text == null ? "" : text.stripTrailing();
	}

	/**
	 * The Markdown of the given ADF document.
	 *
	 * @param adf
	 *        The document as JSON value (maps and lists), {@code null} for none; a plain string is
	 *        taken as it is.
	 * @return The Markdown, empty for no document.
	 */
	public static String toMarkdown(Object adf) {
		if (adf == null) {
			return "";
		}
		if (adf instanceof String text) {
			return text;
		}
		StringBuilder out = new StringBuilder();
		blocks(out, children(adf), "");
		return out.toString().stripTrailing();
	}

	/**
	 * Writes the given blocks, separated by an empty line, each line starting with the given prefix.
	 */
	private static void blocks(StringBuilder out, List<?> blocks, String prefix) {
		blocks(out, blocks, prefix, false);
	}

	/**
	 * Writes the given blocks, each line starting with the given prefix.
	 *
	 * @param tight
	 *        Whether the blocks are separated by a line break only, as the blocks of an item of a
	 *        tight list; otherwise by an empty line.
	 */
	private static void blocks(StringBuilder out, List<?> blocks, String prefix, boolean tight) {
		boolean first = true;
		for (Object block : blocks) {
			int before = out.length();
			if (!first) {
				out.append('\n');
				if (!tight) {
					out.append(prefix.stripTrailing()).append('\n');
				}
			}
			int start = out.length();
			block(out, block, prefix);
			if (out.length() == start) {
				// Nothing written: no separator either.
				out.setLength(before);
			} else {
				first = false;
			}
		}
	}

	private static void block(StringBuilder out, Object node, String prefix) {
		String type = type(node);
		switch (type) {
			case PARAGRAPH:
				line(out, prefix, escapeStart(inline(children(node))));
				break;
			case HEADING: {
				int level = Math.max(1, Math.min(6, number(attr(node, ATTR_LEVEL), 1)));
				line(out, prefix, "#".repeat(level) + " " + inline(children(node)));
				break;
			}
			case BULLET_LIST:
				list(out, node, prefix, false);
				break;
			case ORDERED_LIST:
				list(out, node, prefix, true);
				break;
			case CODE_BLOCK: {
				Object language = attr(node, ATTR_LANGUAGE);
				StringBuilder code = new StringBuilder();
				for (Object child : children(node)) {
					code.append(textOf(child));
				}
				line(out, prefix, FENCE + (language == null ? "" : language.toString()) + "\n" + code + "\n" + FENCE);
				break;
			}
			case BLOCKQUOTE:
				blocks(out, children(node), prefix + "> ");
				break;
			case RULE:
				line(out, prefix, "---");
				break;
			case TEXT_NODE:
			case HARD_BREAK:
				line(out, prefix, inline(List.of(node)));
				break;
			default:
				unknownBlock(out, node, prefix);
				break;
		}
	}

	/**
	 * A block of another kind: its block content as blocks, its inline content as paragraph, or
	 * the text of its attributes.
	 */
	private static void unknownBlock(StringBuilder out, Object node, String prefix) {
		List<?> children = children(node);
		if (children.isEmpty()) {
			String text = attributeText(node);
			if (text != null) {
				line(out, prefix, text);
			}
			return;
		}
		if (children.stream().allMatch(AdfMarkdown::isInline)) {
			line(out, prefix, inline(children));
		} else {
			blocks(out, children, prefix);
		}
	}

	private static boolean isInline(Object node) {
		String type = type(node);
		return TEXT_NODE.equals(type) || HARD_BREAK.equals(type) || children(node).isEmpty() && attributeText(node) != null;
	}

	private static void list(StringBuilder out, Object list, String prefix, boolean ordered) {
		int number = ordered ? number(attr(list, ATTR_ORDER), 1) : 0;
		boolean first = true;
		for (Object item : children(list)) {
			String marker = ordered ? number++ + ". " : "- ";
			String indent = " ".repeat(marker.length());
			if (!first) {
				out.append('\n');
			}
			first = false;
			StringBuilder content = new StringBuilder();
			List<?> blocks = LIST_ITEM.equals(type(item)) ? children(item) : List.of(item);
			blocks(content, blocks, "", true);
			String[] lines = content.toString().split("\n", -1);
			for (int n = 0; n < lines.length; n++) {
				out.append(prefix);
				if (n == 0) {
					out.append(marker).append(lines[n]);
				} else if (!lines[n].isEmpty()) {
					out.append(indent).append(lines[n]);
				}
				if (n < lines.length - 1) {
					out.append('\n');
				}
			}
		}
	}

	/**
	 * Writes the given text, each of its lines starting with the given prefix.
	 */
	private static void line(StringBuilder out, String prefix, String text) {
		if (text.isEmpty()) {
			return;
		}
		String[] lines = text.split("\n", -1);
		for (int n = 0; n < lines.length; n++) {
			out.append(prefix).append(lines[n]);
			if (n < lines.length - 1) {
				out.append('\n');
			}
		}
	}

	private static String inline(List<?> nodes) {
		StringBuilder out = new StringBuilder();
		for (Object node : nodes) {
			String type = type(node);
			if (TEXT_NODE.equals(type)) {
				out.append(marked(textOf(node), member(node, MARKS)));
			} else if (HARD_BREAK.equals(type)) {
				out.append('\n');
			} else {
				List<?> children = children(node);
				if (!children.isEmpty()) {
					out.append(inline(children));
				} else {
					String text = attributeText(node);
					if (text != null) {
						out.append(escape(text));
					}
				}
			}
		}
		return out.toString();
	}

	private static String marked(String text, Object marks) {
		List<?> list = marks instanceof List<?> all ? all : List.of();
		boolean code = list.stream().anyMatch(mark -> MARK_CODE.equals(type(mark)));
		String result = code ? codeSpan(text) : escape(text);
		for (Object mark : list) {
			switch (type(mark)) {
				case MARK_STRONG:
					result = "**" + result + "**";
					break;
				case MARK_EM:
					result = "*" + result + "*";
					break;
				case MARK_STRIKE:
					result = "~~" + result + "~~";
					break;
				case MARK_LINK: {
					Object href = attr(mark, ATTR_HREF);
					if (href != null) {
						result = "[" + result + "](" + href + ")";
					}
					break;
				}
				default:
					break;
			}
		}
		return result;
	}

	private static String codeSpan(String text) {
		String fence = "`";
		while (text.contains(fence)) {
			fence += "`";
		}
		boolean pad = text.startsWith("`") || text.endsWith("`");
		return fence + (pad ? " " + text + " " : text) + fence;
	}

	/**
	 * Escapes the characters of a text that Markdown would read as markup: backslashes, emphasis
	 * stars, code ticks and brackets everywhere, an underscore at the edge of a word.
	 */
	static String escape(String text) {
		StringBuilder out = new StringBuilder(text.length());
		for (int n = 0; n < text.length(); n++) {
			char c = text.charAt(n);
			switch (c) {
				case '\\':
				case '*':
				case '`':
				case '[':
				case ']':
					out.append('\\').append(c);
					break;
				case '_': {
					boolean inWord = n > 0 && Character.isLetterOrDigit(text.charAt(n - 1)) && n + 1 < text.length()
						&& Character.isLetterOrDigit(text.charAt(n + 1));
					if (!inWord) {
						out.append('\\');
					}
					out.append(c);
					break;
				}
				default:
					out.append(c);
			}
		}
		return out.toString();
	}

	/**
	 * Escapes the start of a paragraph that Markdown would read as the start of another block.
	 */
	private static String escapeStart(String text) {
		if (text.matches("(?s)#{1,6}(\\s.*)?") || text.startsWith(">") || text.startsWith("- ")
			|| text.startsWith("+ ") || text.matches("(?s)\\d+[.)] .*")) {
			int digits = 0;
			while (digits < text.length() && Character.isDigit(text.charAt(digits))) {
				digits++;
			}
			return text.substring(0, digits) + "\\" + text.substring(digits);
		}
		return text;
	}

	/**
	 * The text the attributes of a node without content stand for: of a mention, a status, a date,
	 * an emoji, a card.
	 */
	private static String attributeText(Object node) {
		for (String name : List.of(TEXT, ATTR_SHORT_NAME, ATTR_URL)) {
			Object value = attr(node, name);
			if (value != null && !value.toString().isEmpty()) {
				return value.toString();
			}
		}
		return null;
	}

	private static String textOf(Object node) {
		Object text = member(node, TEXT);
		return text == null ? "" : text.toString();
	}

	private static String type(Object node) {
		Object type = member(node, TYPE);
		return type == null ? "" : type.toString();
	}

	private static List<?> children(Object node) {
		Object content = member(node, CONTENT);
		return content instanceof List<?> list ? list : List.of();
	}

	private static Object attr(Object node, String name) {
		return member(member(node, ATTRS), name);
	}

	private static Object member(Object node, String name) {
		return node instanceof Map<?, ?> map ? map.get(name) : null;
	}

	private static int number(Object value, int fallback) {
		if (value instanceof Number number) {
			return number.intValue();
		}
		if (value != null) {
			try {
				return Integer.parseInt(value.toString());
			} catch (NumberFormatException ex) {
				return fallback;
			}
		}
		return fallback;
	}

}
