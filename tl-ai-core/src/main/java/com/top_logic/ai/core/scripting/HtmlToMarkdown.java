/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.scripting;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;

/**
 * Converts HTML to <i>Markdown</i>, for a model to read.
 *
 * <p>
 * Kept are headings (as {@code #} headings), paragraphs, line breaks, emphasis, inline code and
 * code blocks, links, images, nested ordered and unordered lists, block quotes, tables (as
 * <i>GitHub Flavored Markdown</i> pipe tables) and horizontal rules. Every other element is reduced
 * to its text; scripts, styles and other elements without readable text are dropped. Attributes
 * other than link and image addresses, the start of an ordered list, and the alignment of a table
 * column are dropped.
 * </p>
 *
 * <p>
 * A link whose text is its address is written as the bare address. Characters of the text that
 * <i>Markdown</i> would take for markup are escaped.
 * </p>
 */
public final class HtmlToMarkdown {

	/**
	 * Elements without text a reader needs.
	 */
	private static final Set<String> DROPPED = Set.of("script", "style", "noscript", "template", "head", "title",
		"iframe", "object", "embed", "svg", "canvas", "select", "textarea");

	/**
	 * Elements that start a block of their own.
	 */
	private static final Set<String> BLOCKS = Set.of("address", "article", "aside", "blockquote", "body", "caption",
		"center", "dd", "details", "dialog", "div", "dl", "dt", "fieldset", "figcaption", "figure", "footer", "form",
		"h1", "h2", "h3", "h4", "h5", "h6", "header", "hgroup", "hr", "html", "legend", "li", "main", "menu", "nav",
		"ol", "p", "pre", "section", "summary", "table", "tbody", "td", "tfoot", "th", "thead", "tr", "ul");

	private static final Pattern SPACES = Pattern.compile(" {2,}");

	private static final Pattern BACKTICKS = Pattern.compile("`+");

	private static final Pattern TEXT_ALIGN = Pattern.compile("text-align\\s*:\\s*(\\w+)");

	/**
	 * A language name an info string of a code fence can hold: no space, no backtick.
	 */
	private static final Pattern LANGUAGE = Pattern.compile("[\\w+#.-]+");

	/**
	 * A line start that <i>Markdown</i> would read as a heading, block quote, list item or the
	 * underline of a heading.
	 */
	private static final Pattern BLOCK_START =
		Pattern.compile("^(?:#{1,6}(?=\\s|$)|>|[-+](?=\\s|$)|=+\\s*$|-+\\s*$|\\d{1,9}(?=[.)](?:\\s|$)))");

	private HtmlToMarkdown() {
		// Static utility.
	}

	/**
	 * Converts the given HTML document or fragment to <i>Markdown</i>.
	 *
	 * @param html
	 *        The HTML source.
	 * @return The content of its body as <i>Markdown</i>.
	 */
	public static String convert(String html) {
		return convert(Jsoup.parse(html).body());
	}

	/**
	 * Converts the content of the given element to <i>Markdown</i>.
	 *
	 * <p>
	 * Link and image addresses are written as they stand in the element; a caller that needs
	 * absolute addresses resolves them before.
	 * </p>
	 *
	 * @param root
	 *        The element whose content to convert.
	 * @return The content as <i>Markdown</i>.
	 */
	public static String convert(Element root) {
		return blocks(root, false).strip();
	}

	/**
	 * The content of the given element as a sequence of blocks, separated by blank lines.
	 *
	 * @param inListItem
	 *        Whether the container is a list item: a list nested into it follows the item's text
	 *        on the next line, so that the outer list stays tight.
	 */
	private static String blocks(Element container, boolean inListItem) {
		StringBuilder result = new StringBuilder();
		StringBuilder inline = new StringBuilder();
		for (Node child : container.childNodes()) {
			if (child instanceof Element element && isBlock(element)) {
				appendBlock(result, paragraph(inline), false);
				inline.setLength(0);
				appendBlock(result, block(element), inListItem && isList(element));
			} else {
				inline(inline, child);
			}
		}
		appendBlock(result, paragraph(inline), false);
		return result.toString();
	}

	private static void appendBlock(StringBuilder result, String block, boolean tight) {
		if (block.isBlank()) {
			return;
		}
		if (result.length() > 0) {
			result.append(tight ? "\n" : "\n\n");
		}
		result.append(block);
	}

	/**
	 * Whether the element is written as a block: a block element, or an inline element wrapping
	 * one, as a <code>&lt;span&gt;</code> around paragraphs. A link stays inline, it cannot be kept
	 * otherwise.
	 */
	private static boolean isBlock(Element element) {
		String name = element.normalName();
		if (BLOCKS.contains(name)) {
			return true;
		}
		return !name.equals("a") && !DROPPED.contains(name) && containsBlock(element);
	}

	private static boolean containsBlock(Element element) {
		for (Element child : element.children()) {
			if (BLOCKS.contains(child.normalName()) || containsBlock(child)) {
				return true;
			}
		}
		return false;
	}

	private static boolean isList(Element element) {
		String name = element.normalName();
		return name.equals("ul") || name.equals("ol") || name.equals("menu");
	}

	private static String block(Element element) {
		String name = element.normalName();
		switch (name) {
			case "h1", "h2", "h3", "h4", "h5", "h6":
				return heading(element, name.charAt(1) - '0');
			case "pre":
				return codeBlock(element);
			case "blockquote":
				return prefixLines(blocks(element, false), "> ", ">");
			case "ul", "ol", "menu":
				return list(element);
			case "table":
				return table(element);
			case "hr":
				return "---";
			default:
				return blocks(element, false);
		}
	}

	private static String heading(Element element, int level) {
		String text = singleLine(inlineOf(element));
		return text.isEmpty() ? "" : "#".repeat(level) + " " + text;
	}

	private static String codeBlock(Element pre) {
		String text = pre.wholeText().stripTrailing();
		if (text.isBlank()) {
			return "";
		}
		Element code = pre.childrenSize() == 1 && pre.child(0).normalName().equals("code") ? pre.child(0) : pre;
		String fence = "`".repeat(Math.max(3, longestRun(text) + 1));
		return fence + language(code) + "\n" + text + "\n" + fence;
	}

	/**
	 * The language of a code block from its class, as <code>class="language-java"</code>.
	 */
	private static String language(Element code) {
		for (String cssClass : code.classNames()) {
			String language;
			if (cssClass.startsWith("language-")) {
				language = cssClass.substring("language-".length());
			} else if (cssClass.startsWith("lang-")) {
				language = cssClass.substring("lang-".length());
			} else {
				continue;
			}
			return LANGUAGE.matcher(language).matches() ? language : "";
		}
		return "";
	}

	private static String list(Element list) {
		boolean ordered = list.normalName().equals("ol");
		int number = ordered ? start(list) : 0;
		StringBuilder result = new StringBuilder();
		String indent = "";
		for (Element item : list.children()) {
			String content;
			if (item.normalName().equals("li")) {
				String marker = ordered ? (number++) + ". " : "* ";
				indent = " ".repeat(marker.length());
				content = blocks(item, true);
				content = content.isBlank() ? marker.strip() : marker + prefixLines(content, indent, "").substring(indent.length());
			} else if (isList(item)) {
				// A list directly inside a list, written by many pages instead of one in the item: it
				// belongs to the item before.
				content = prefixLines(list(item), indent, "");
			} else {
				continue;
			}
			if (!content.isBlank()) {
				if (result.length() > 0) {
					result.append('\n');
				}
				result.append(content);
			}
		}
		return result.toString();
	}

	private static int start(Element list) {
		try {
			return Integer.parseInt(list.attr("start").strip());
		} catch (NumberFormatException ex) {
			return 1;
		}
	}

	private static String table(Element table) {
		List<Element> rows = new ArrayList<>();
		String caption = "";
		for (Element child : table.children()) {
			switch (child.normalName()) {
				case "caption":
					caption = blocks(child, false);
					break;
				case "thead", "tbody", "tfoot":
					for (Element row : child.children()) {
						if (row.normalName().equals("tr")) {
							rows.add(row);
						}
					}
					break;
				case "tr":
					rows.add(child);
					break;
				default:
					break;
			}
		}

		List<List<String>> cells = new ArrayList<>();
		List<String> alignments = new ArrayList<>();
		int columns = 0;
		for (Element row : rows) {
			List<String> rowCells = new ArrayList<>();
			for (Element cell : row.children()) {
				String name = cell.normalName();
				if (!name.equals("td") && !name.equals("th")) {
					continue;
				}
				if (cells.isEmpty()) {
					alignments.add(alignment(cell));
				}
				rowCells.add(cell(cell));
				for (int n = 1, span = span(cell); n < span; n++) {
					if (cells.isEmpty()) {
						alignments.add("---");
					}
					rowCells.add("");
				}
			}
			cells.add(rowCells);
			columns = Math.max(columns, rowCells.size());
		}
		if (columns == 0) {
			return caption;
		}

		StringBuilder result = new StringBuilder();
		if (!caption.isBlank()) {
			result.append(caption).append("\n\n");
		}
		for (int index = 0; index < cells.size(); index++) {
			appendRow(result, cells.get(index), columns);
			if (index == 0) {
				result.append('\n');
				while (alignments.size() < columns) {
					alignments.add("---");
				}
				result.append('|');
				for (String alignment : alignments) {
					result.append(alignment).append('|');
				}
			}
			if (index < cells.size() - 1) {
				result.append('\n');
			}
		}
		return result.toString();
	}

	private static void appendRow(StringBuilder result, List<String> cells, int columns) {
		result.append('|');
		for (int column = 0; column < columns; column++) {
			String cell = column < cells.size() ? cells.get(column) : "";
			result.append(' ').append(cell).append(" |");
		}
	}

	private static String cell(Element cell) {
		return singleLine(blocks(cell, false)).replace("|", "\\|");
	}

	private static int span(Element cell) {
		try {
			return Math.max(1, Integer.parseInt(cell.attr("colspan").strip()));
		} catch (NumberFormatException ex) {
			return 1;
		}
	}

	/**
	 * The delimiter of a column in the separator row of a table, from the alignment of its header
	 * cell.
	 */
	private static String alignment(Element cell) {
		String align = cell.attr("align").strip().toLowerCase(Locale.ROOT);
		if (align.isEmpty()) {
			Matcher style = TEXT_ALIGN.matcher(cell.attr("style").toLowerCase(Locale.ROOT));
			if (style.find()) {
				align = style.group(1);
			}
		}
		switch (align) {
			case "left":
				return ":---";
			case "right":
				return "---:";
			case "center":
				return ":---:";
			default:
				return "---";
		}
	}

	/**
	 * Writes the inline content of the given node. A line break is written as a newline, which
	 * {@link #paragraph(CharSequence)} turns into a <i>Markdown</i> line break.
	 */
	private static void inline(StringBuilder out, Node node) {
		if (node instanceof TextNode text) {
			out.append(escape(text.text()));
			return;
		}
		if (!(node instanceof Element element)) {
			return;
		}
		String name = element.normalName();
		if (DROPPED.contains(name)) {
			return;
		}
		switch (name) {
			case "br":
				out.append('\n');
				break;
			case "strong", "b":
				wrap(out, inlineOf(element), "**");
				break;
			case "em", "i":
				wrap(out, inlineOf(element), "*");
				break;
			case "code", "kbd", "samp", "tt":
				out.append(codeSpan(element.text()));
				break;
			case "a":
				link(out, element);
				break;
			case "img":
				image(out, element);
				break;
			default:
				boolean block = BLOCKS.contains(name);
				if (block) {
					out.append(' ');
				}
				for (Node child : element.childNodes()) {
					inline(out, child);
				}
				if (block) {
					out.append(' ');
				}
				break;
		}
	}

	private static String inlineOf(Element element) {
		StringBuilder buffer = new StringBuilder();
		for (Node child : element.childNodes()) {
			inline(buffer, child);
		}
		return buffer.toString();
	}

	/**
	 * Wraps the content into the given emphasis marker. Spaces at its ends are moved outside,
	 * where <i>Markdown</i> requires them.
	 */
	private static void wrap(StringBuilder out, String content, String marker) {
		String text = content.strip();
		if (text.isEmpty()) {
			out.append(content);
			return;
		}
		int start = content.indexOf(text);
		out.append(content, 0, start);
		out.append(marker).append(text).append(marker);
		out.append(content, start + text.length(), content.length());
	}

	private static String codeSpan(String code) {
		if (code.isEmpty()) {
			return "";
		}
		String fence = "`".repeat(longestRun(code) + 1);
		String pad = code.startsWith("`") || code.endsWith("`") ? " " : "";
		return fence + pad + code + pad + fence;
	}

	private static int longestRun(String text) {
		int longest = 0;
		Matcher run = BACKTICKS.matcher(text);
		while (run.find()) {
			longest = Math.max(longest, run.end() - run.start());
		}
		return longest;
	}

	private static void link(StringBuilder out, Element link) {
		String content = inlineOf(link);
		String text = singleLine(content);
		String href = link.attr("href").strip();
		if (text.isEmpty()) {
			return;
		}
		if (href.isEmpty()) {
			out.append(text);
			return;
		}
		int start = content.indexOf(content.strip());
		out.append(content, 0, start);
		String plain = link.text();
		if (isBareAddress(plain, href)) {
			out.append(plain);
		} else {
			out.append('[').append(text).append("](").append(destination(href)).append(')');
		}
		out.append(content, start + content.strip().length(), content.length());
	}

	/**
	 * Whether the text of a link is its web or mail address, so that the address alone says
	 * everything. Other text is no address <i>Markdown</i> links by itself, and is written escaped
	 * in a link.
	 */
	private static boolean isBareAddress(String text, String href) {
		if (text.isEmpty() || text.chars().anyMatch(Character::isWhitespace)) {
			return false;
		}
		if (("mailto:" + text).equals(href)) {
			return true;
		}
		String scheme = text.toLowerCase(Locale.ROOT);
		return text.equals(href) && (scheme.startsWith("https://") || scheme.startsWith("http://"));
	}

	private static void image(StringBuilder out, Element image) {
		String alt = escape(image.attr("alt").strip());
		String src = image.attr("src").strip();
		if (src.isEmpty()) {
			out.append(alt);
			return;
		}
		out.append("![").append(alt).append("](").append(destination(src)).append(')');
	}

	/**
	 * The address as a link destination: characters that would end it or escape its end are
	 * percent-encoded.
	 */
	private static String destination(String url) {
		StringBuilder result = new StringBuilder(url.length());
		for (int n = 0, cnt = url.length(); n < cnt; n++) {
			char ch = url.charAt(n);
			switch (ch) {
				case ' ' -> result.append("%20");
				case '(' -> result.append("%28");
				case ')' -> result.append("%29");
				case '<' -> result.append("%3C");
				case '>' -> result.append("%3E");
				case '\\' -> result.append("%5C");
				default -> {
					if (ch < ' ' || ch == 0x7F) {
						result.append('%').append(Character.forDigit(ch >> 4, 16)).append(Character.forDigit(ch & 0xF, 16));
					} else {
						result.append(ch);
					}
				}
			}
		}
		return result.toString();
	}

	/**
	 * The inline content of a paragraph: spaces collapsed, lines trimmed, a single newline as a
	 * <i>Markdown</i> line break, several as a paragraph break.
	 */
	private static String paragraph(CharSequence inline) {
		StringBuilder result = new StringBuilder();
		boolean blank = false;
		for (String raw : inline.toString().split("\n", -1)) {
			String line = SPACES.matcher(raw).replaceAll(" ").strip();
			if (line.isEmpty()) {
				blank = result.length() > 0;
				continue;
			}
			if (result.length() > 0) {
				result.append(blank ? "\n\n" : "  \n");
			}
			blank = false;
			result.append(escapeBlockStart(line));
		}
		return result.toString();
	}

	private static String singleLine(String markdown) {
		return SPACES.matcher(markdown.replace('\n', ' ')).replaceAll(" ").strip();
	}

	private static String escapeBlockStart(String line) {
		Matcher start = BLOCK_START.matcher(line);
		if (!start.find()) {
			return line;
		}
		if (Character.isDigit(line.charAt(0))) {
			// Only the delimiter after the number makes it a list item.
			return line.substring(0, start.end()) + "\\" + line.substring(start.end());
		}
		return "\\" + line;
	}

	/**
	 * The text with every character escaped that <i>Markdown</i> reads as inline markup. An
	 * underscore inside a word is no markup and stays as it is, a single tilde neither: only two or
	 * more strike text through or start a code fence.
	 */
	private static String escape(String text) {
		StringBuilder result = new StringBuilder(text.length());
		for (int n = 0, cnt = text.length(); n < cnt; n++) {
			char ch = text.charAt(n);
			switch (ch) {
				case '\\', '*', '`', '[', ']', '<':
					result.append('\\');
					break;
				case '_':
					boolean inWord = n > 0 && n < cnt - 1
						&& Character.isLetterOrDigit(text.charAt(n - 1))
						&& Character.isLetterOrDigit(text.charAt(n + 1));
					if (!inWord) {
						result.append('\\');
					}
					break;
				case '~':
					boolean inRun = (n > 0 && text.charAt(n - 1) == '~') || (n < cnt - 1 && text.charAt(n + 1) == '~');
					if (inRun) {
						result.append('\\');
					}
					break;
				default:
					break;
			}
			result.append(ch);
		}
		return result.toString();
	}

	/**
	 * Puts the prefix before every line, and the given prefix of an empty line before an empty one.
	 */
	private static String prefixLines(String text, String prefix, String emptyPrefix) {
		StringBuilder result = new StringBuilder();
		for (String line : text.split("\n", -1)) {
			if (result.length() > 0) {
				result.append('\n');
			}
			result.append(line.isEmpty() ? emptyPrefix : prefix + line);
		}
		return result.toString();
	}

}
