/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.build.maven.translate;

import java.io.IOException;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;

import org.commonmark.Extension;
import org.commonmark.ext.gfm.tables.TableCell;
import org.commonmark.ext.gfm.tables.TablesExtension;
import org.commonmark.ext.heading.anchor.HeadingAnchorExtension;
import org.commonmark.node.AbstractVisitor;
import org.commonmark.node.CustomNode;
import org.commonmark.node.Heading;
import org.commonmark.node.Image;
import org.commonmark.node.Link;
import org.commonmark.node.Node;
import org.commonmark.node.Paragraph;
import org.commonmark.node.SoftLineBreak;
import org.commonmark.node.SourceSpan;
import org.commonmark.node.Text;
import org.commonmark.parser.IncludeSourceSpans;
import org.commonmark.parser.Parser;
import org.commonmark.renderer.html.HtmlRenderer;
import org.w3c.dom.Element;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;

/**
 * A Markdown page split into the units of text a translation service translates, and reassembled
 * from their translations.
 *
 * <p>
 * The page starts with an optional front matter block between two {@value #FRONT_MATTER_DELIMITER}
 * lines with one <code>key: value</code> entry per line. Of the front matter, only the value of
 * {@value #DESCRIPTION_KEY} is translated. The Markdown body is parsed with commonmark (with GFM
 * tables); each paragraph, heading and table cell is a {@link #getUnits() unit}. Everything outside
 * the units (block structure, list and quote markers, code blocks, HTML blocks, link reference
 * definitions) stays as it is.
 * </p>
 *
 * <p>
 * A unit is an XML fragment for a translation service with XML tag handling: its text is the
 * Markdown source of the unit's plain text, an inline element enclosing translatable text (emphasis,
 * link text, image alt text) is a {@value #WRAPPER_TAG} element whose markup (e.g. the
 * <code>](target)</code> of a link) is kept aside, and all other inline source (inline code, inline
 * HTML, autolinks) is an empty {@value #ATOMIC_TAG} element standing for its source. Each element
 * carries its index in the attribute {@value #INDEX_ATTRIBUTE}. A line break inside a paragraph
 * (with the container markers of the next line) is a plain line break of the text, so that it
 * never splits an inline element: a translation service moves text around an element, e.g. puts
 * the quotation marks of the target language around it, and would cut an emphasis spanning two
 * lines into pieces.
 * </p>
 *
 * <p>
 * The translation of a unit is turned back into Markdown by replacing each element with the source
 * it stands for, so that the page keeps its structure except for the translated text. A translated
 * paragraph becomes a single line, since a line of the translation starting with e.g. a
 * <code>-</code> would start a list. A translation service may split an inline element into several
 * elements of the same index (e.g. an emphasis around two words that are no longer next to each
 * other in the translation); each of them gets the markup of the source element.
 * </p>
 */
public class MarkdownTranslation {

	/** Delimiter line of the front matter block. */
	public static final String FRONT_MATTER_DELIMITER = "---";

	/** The front matter key whose value is translated. */
	public static final String DESCRIPTION_KEY = "description";

	/** Separator of key and value in a front matter line. */
	public static final char KEY_SEPARATOR = ':';

	/** XML element of an inline element whose content is translated. */
	public static final String WRAPPER_TAG = "s";

	/** Empty XML element standing for source that is not translated. */
	public static final String ATOMIC_TAG = "x";

	/** XML attribute with the index of a {@link #WRAPPER_TAG} or {@link #ATOMIC_TAG}. */
	public static final String INDEX_ATTRIBUTE = "i";

	/**
	 * Anchor mapping for {@link #assemble(List, List, UnaryOperator, List)} that keeps the anchor of
	 * each link.
	 */
	public static final UnaryOperator<String> KEEP_ANCHORS = destination -> null;

	private static final String ANCHOR_SEPARATOR = "#";

	private static final Pattern ANCHOR = Pattern.compile("<h[1-6] id=\"([^\"]*)\"");

	private static final String RESULT_ROOT = "r";

	/** A line break inside the text of a unit. */
	private static final String LINE_BREAK = "\n";

	/** What a line break of a translated unit becomes in the page. */
	private static final String TRANSLATED_LINE_BREAK = " ";

	private static final List<Extension> EXTENSIONS =
		List.of(TablesExtension.create(), HeadingAnchorExtension.create());

	private static final Parser PARSER =
		Parser.builder().extensions(EXTENSIONS).includeSourceSpans(IncludeSourceSpans.BLOCKS_AND_INLINES).build();

	private final String _content;

	private final String _lineSeparator;

	/** Start of the body behind the front matter block, -1 if there is no front matter. */
	private int _frontMatterEnd = -1;

	/** Start of the closing delimiter line of the front matter, -1 if there is none. */
	private int _closingDelimiter = -1;

	private final List<Unit> _units = new ArrayList<>();

	private final List<Piece> _pieces = new ArrayList<>();

	private final List<Range> _removals = new ArrayList<>();

	private final List<String> _linkDestinations = new ArrayList<>();

	/**
	 * The source of the first line break of the unit being built, <code>null</code> if it has none
	 * so far.
	 */
	private String _lineBreak;

	/**
	 * Creates a {@link MarkdownTranslation} of the given page.
	 *
	 * @param content
	 *        The Markdown source of the page.
	 * @param ignoredKeys
	 *        Front matter keys whose lines are left out of the reassembled page.
	 */
	public MarkdownTranslation(String content, Set<String> ignoredKeys) {
		_content = content;
		_lineSeparator = content.contains("\r\n") ? "\r\n" : "\n";
		int bodyStart = parseFrontMatter(ignoredKeys);
		parseBody(bodyStart);
	}

	/**
	 * The line separator of the page.
	 */
	public String getLineSeparator() {
		return _lineSeparator;
	}

	/**
	 * The XML fragments to translate, in the order of the page.
	 *
	 * <p>
	 * A fragment that contains no letter outside of its elements is not a unit, since there is
	 * nothing to translate.
	 * </p>
	 */
	public List<String> getUnits() {
		List<String> result = new ArrayList<>(_units.size());
		for (Unit unit : _units) {
			result.add(unit._xml);
		}
		return result;
	}

	/**
	 * The destinations of all links of the page, in the order of the page.
	 */
	public List<String> getLinkDestinations() {
		return Collections.unmodifiableList(_linkDestinations);
	}

	/**
	 * The page with the given translations of its {@link #getUnits() units}.
	 *
	 * @param translations
	 *        For each unit, its translation, or <code>null</code> to keep the unit's source text.
	 * @param frontMatterLines
	 *        Lines (without separator) added at the end of the front matter. If the page has no
	 *        front matter and lines are given, a front matter block is created.
	 * @param anchorMapping
	 *        Gives the section anchor a link to the given destination uses in the result, or
	 *        <code>null</code> to keep the anchor of the destination.
	 * @param problems
	 *        Receives a message for each translation that does not match its unit and is therefore
	 *        replaced by the source of the unit.
	 * @return The translated page.
	 */
	public String assemble(List<String> translations, List<String> frontMatterLines,
			UnaryOperator<String> anchorMapping, List<String> problems) {
		List<Range> replacements = new ArrayList<>(_removals);
		for (int n = 0; n < _units.size(); n++) {
			Unit unit = _units.get(n);
			String translation = n < translations.size() ? translations.get(n) : null;
			String text;
			if (translation == null) {
				text = unit.source(this, anchorMapping);
			} else {
				try {
					text = unit.markdown(this, translation, anchorMapping, TRANSLATED_LINE_BREAK);
				} catch (IllegalArgumentException ex) {
					problems.add(ex.getMessage() + ": " + translation);
					text = unit.source(this, anchorMapping);
				}
			}
			replacements.add(new Range(unit._start, unit._end, text));
		}

		StringBuilder addedLines = new StringBuilder();
		for (String line : frontMatterLines) {
			addedLines.append(line).append(_lineSeparator);
		}
		if (addedLines.length() > 0) {
			if (_closingDelimiter >= 0) {
				replacements.add(new Range(_closingDelimiter, _closingDelimiter, addedLines.toString()));
			} else {
				replacements.add(new Range(0, 0,
					FRONT_MATTER_DELIMITER + _lineSeparator + addedLines + FRONT_MATTER_DELIMITER + _lineSeparator
						+ _lineSeparator));
			}
		}

		replacements.sort((r1, r2) -> Integer.compare(r1._start, r2._start));
		StringBuilder result = new StringBuilder();
		int pos = 0;
		for (Range range : replacements) {
			result.append(_content, pos, range._start);
			result.append(range._text);
			pos = range._end;
		}
		result.append(_content, pos, _content.length());
		return result.toString();
	}

	/**
	 * The value of the given key in the front matter of the given page.
	 *
	 * @return The value, <code>null</code> if the page has no front matter or the front matter has
	 *         no such key.
	 */
	public static String getFrontMatterValue(String content, String key) {
		List<String> lines = content.lines().toList();
		if (lines.isEmpty() || !lines.get(0).strip().equals(FRONT_MATTER_DELIMITER)) {
			return null;
		}
		for (int n = 1; n < lines.size(); n++) {
			String line = lines.get(n);
			if (line.strip().equals(FRONT_MATTER_DELIMITER)) {
				break;
			}
			int colon = line.indexOf(KEY_SEPARATOR);
			if (colon > 0 && line.substring(0, colon).strip().equals(key)) {
				return line.substring(colon + 1).strip();
			}
		}
		return null;
	}

	/**
	 * The anchors of the headings of the given page, in the order of the page, as the help viewer
	 * renders them.
	 */
	public static List<String> getAnchors(String content) {
		MarkdownTranslation page = new MarkdownTranslation(content, Collections.emptySet());
		String body = content.substring(Math.max(0, page._frontMatterEnd));
		String html = HtmlRenderer.builder().extensions(EXTENSIONS).escapeHtml(true).build()
			.render(Parser.builder().extensions(EXTENSIONS).build().parse(body));
		List<String> result = new ArrayList<>();
		Matcher matcher = ANCHOR.matcher(html);
		while (matcher.find()) {
			result.add(matcher.group(1));
		}
		return result;
	}

	/**
	 * Reads the front matter, creates the unit of its description.
	 *
	 * @return The start of the Markdown body.
	 */
	private int parseFrontMatter(Set<String> ignoredKeys) {
		int lineStart = 0;
		int lineEnd = lineEnd(lineStart);
		if (!_content.substring(lineStart, lineEnd).strip().equals(FRONT_MATTER_DELIMITER)) {
			return 0;
		}
		lineStart = nextLine(lineEnd);
		while (lineStart < _content.length()) {
			lineEnd = lineEnd(lineStart);
			String line = _content.substring(lineStart, lineEnd);
			if (line.strip().equals(FRONT_MATTER_DELIMITER)) {
				_closingDelimiter = lineStart;
				_frontMatterEnd = nextLine(lineEnd);
				return _frontMatterEnd;
			}
			int colon = line.indexOf(KEY_SEPARATOR);
			if (colon > 0) {
				String key = line.substring(0, colon).strip();
				if (ignoredKeys.contains(key)) {
					_removals.add(new Range(lineStart, nextLine(lineEnd), ""));
				} else if (key.equals(DESCRIPTION_KEY)) {
					String value = line.substring(colon + 1);
					int valueStart = lineStart + colon + 1 + (value.length() - value.stripLeading().length());
					int valueEnd = lineStart + colon + 1 + value.stripTrailing().length();
					if (valueStart < valueEnd) {
						String text = _content.substring(valueStart, valueEnd);
						if (containsLetter(text)) {
							_units.add(new PlainUnit(valueStart, valueEnd, escape(text)));
						}
					}
				}
			}
			lineStart = nextLine(lineEnd);
		}
		// No closing delimiter: not a front matter block.
		_units.clear();
		_removals.clear();
		_closingDelimiter = -1;
		return 0;
	}

	private int lineEnd(int start) {
		int end = _content.indexOf('\n', start);
		if (end < 0) {
			return _content.length();
		}
		return end > start && _content.charAt(end - 1) == '\r' ? end - 1 : end;
	}

	private int nextLine(int lineEnd) {
		int next = _content.indexOf('\n', lineEnd);
		return next < 0 ? _content.length() : next + 1;
	}

	private void parseBody(int bodyStart) {
		Node document = PARSER.parse(_content.substring(bodyStart));
		document.accept(new AbstractVisitor() {
			@Override
			public void visit(Paragraph paragraph) {
				addUnit(paragraph, bodyStart);
			}

			@Override
			public void visit(Heading heading) {
				addUnit(heading, bodyStart);
			}

			@Override
			public void visit(CustomNode node) {
				if (node instanceof TableCell) {
					addUnit(node, bodyStart);
				} else {
					visitChildren(node);
				}
			}
		});
	}

	private void addUnit(Node block, int offset) {
		// Collect the links of the inline content.
		block.accept(new AbstractVisitor() {
			@Override
			public void visit(Link link) {
				_linkDestinations.add(link.getDestination());
				visitChildren(link);
			}
		});

		Range region = childRegion(block, offset);
		if (region == null) {
			return;
		}
		int firstPiece = _pieces.size();
		_lineBreak = null;
		StringBuilder xml = new StringBuilder();
		appendChildren(xml, block, region._start, region._end, offset);
		if (!containsLetter(stripTags(xml.toString()))) {
			while (_pieces.size() > firstPiece) {
				_pieces.remove(_pieces.size() - 1);
			}
			return;
		}
		_units.add(new MarkdownUnit(region._start, region._end, xml.toString(), _lineBreak));
	}

	/**
	 * Appends the XML of the children of the given node, which cover the given source region.
	 */
	private void appendChildren(StringBuilder xml, Node parent, int start, int end, int offset) {
		int pos = start;
		boolean lineBreak = false;
		for (Node child = parent.getFirstChild(); child != null; child = child.getNext()) {
			if (child instanceof SoftLineBreak) {
				lineBreak = true;
				continue;
			}
			Range childRange = region(child, offset);
			if (childRange == null) {
				continue;
			}
			if (childRange._start > pos) {
				String gap = _content.substring(pos, childRange._start);
				if (lineBreak) {
					appendLineBreak(xml, gap);
				} else {
					appendAtomic(xml, gap);
				}
			}
			lineBreak = false;
			appendNode(xml, child, childRange, offset);
			pos = Math.max(pos, childRange._end);
		}
		if (pos < end) {
			appendAtomic(xml, _content.substring(pos, end));
		}
	}

	private void appendNode(StringBuilder xml, Node node, Range range, int offset) {
		String source = _content.substring(range._start, range._end);
		if (node instanceof Text) {
			xml.append(escape(source));
			return;
		}
		Range inner = node.getFirstChild() == null ? null : childRegion(node, offset);
		if (inner == null || isAutolink(node, source)) {
			appendAtomic(xml, source);
			return;
		}
		int index = _pieces.size();
		String destination = node instanceof Link link ? link.getDestination() : null;
		_pieces.add(new Piece(_content.substring(range._start, inner._start),
			_content.substring(inner._end, range._end), destination));
		xml.append('<').append(WRAPPER_TAG).append(' ').append(INDEX_ATTRIBUTE).append("=\"").append(index)
			.append("\">");
		appendChildren(xml, node, inner._start, inner._end, offset);
		xml.append("</").append(WRAPPER_TAG).append('>');
	}

	private static boolean isAutolink(Node node, String source) {
		return (node instanceof Link || node instanceof Image) && source.startsWith("<");
	}

	/**
	 * Appends a line break whose source (the line separator and the container markers of the next
	 * line) is the given one.
	 */
	private void appendLineBreak(StringBuilder xml, String source) {
		if (_lineBreak == null) {
			_lineBreak = source;
		}
		xml.append(LINE_BREAK);
	}

	private void appendAtomic(StringBuilder xml, String source) {
		int index = _pieces.size();
		_pieces.add(new Piece(source, null, null));
		xml.append('<').append(ATOMIC_TAG).append(' ').append(INDEX_ATTRIBUTE).append("=\"").append(index)
			.append("\"/>");
	}

	/**
	 * The source region covered by the children of the given node, <code>null</code> if no child
	 * has a source position.
	 */
	private Range childRegion(Node node, int offset) {
		int start = Integer.MAX_VALUE;
		int end = -1;
		for (Node child = node.getFirstChild(); child != null; child = child.getNext()) {
			Range range = region(child, offset);
			if (range != null) {
				start = Math.min(start, range._start);
				end = Math.max(end, range._end);
			}
		}
		return end < 0 ? null : new Range(start, end, null);
	}

	/**
	 * The source region of the given node, <code>null</code> if it has no source position.
	 */
	private static Range region(Node node, int offset) {
		int start = Integer.MAX_VALUE;
		int end = -1;
		for (SourceSpan span : node.getSourceSpans()) {
			start = Math.min(start, span.getInputIndex());
			end = Math.max(end, span.getInputIndex() + span.getLength());
		}
		return end < 0 || end <= start ? null : new Range(offset + start, offset + end, null);
	}

	private static String escape(String text) {
		StringBuilder result = new StringBuilder(text.length());
		for (int n = 0; n < text.length(); n++) {
			char ch = text.charAt(n);
			switch (ch) {
				case '<' -> result.append("&lt;");
				case '>' -> result.append("&gt;");
				case '&' -> result.append("&amp;");
				default -> result.append(ch);
			}
		}
		return result.toString();
	}

	private static String stripTags(String xml) {
		return xml.replaceAll("<[^>]*>", "");
	}

	private static boolean containsLetter(String text) {
		for (int n = 0; n < text.length(); n++) {
			if (Character.isLetter(text.charAt(n))) {
				return true;
			}
		}
		return false;
	}

	private static Element parse(String xml) {
		try {
			DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
			factory.setExpandEntityReferences(false);
			factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
			DocumentBuilder builder = factory.newDocumentBuilder();
			builder.setErrorHandler(null);
			return builder.parse(new InputSource(new StringReader(
				"<" + RESULT_ROOT + ">" + xml + "</" + RESULT_ROOT + ">"))).getDocumentElement();
		} catch (SAXException | IOException ex) {
			throw new IllegalArgumentException("Translation is no well-formed XML", ex);
		} catch (ParserConfigurationException ex) {
			throw new IllegalStateException(ex);
		}
	}

	/**
	 * A region of the source, optionally with its replacement text.
	 */
	private static final class Range {
		final int _start;

		final int _end;

		final String _text;

		Range(int start, int end, String text) {
			_start = start;
			_end = end;
			_text = text;
		}
	}

	/**
	 * Source kept aside for an element of a unit.
	 *
	 * <p>
	 * For a {@link MarkdownTranslation#ATOMIC_TAG}, the prefix is the whole source. For a
	 * {@link MarkdownTranslation#WRAPPER_TAG}, prefix and suffix enclose the translated content.
	 * </p>
	 */
	private static final class Piece {
		final String _prefix;

		final String _suffix;

		final String _destination;

		Piece(String prefix, String suffix, String destination) {
			_prefix = prefix;
			_suffix = suffix;
			_destination = destination;
		}

		boolean isWrapper() {
			return _suffix != null;
		}

		String suffix(UnaryOperator<String> anchorMapping) {
			if (_destination == null) {
				return _suffix;
			}
			int anchorStart = _destination.indexOf(ANCHOR_SEPARATOR);
			if (anchorStart < 0) {
				return _suffix;
			}
			String anchor = _destination.substring(anchorStart + 1);
			String mapped = anchorMapping.apply(_destination);
			if (mapped == null || mapped.equals(anchor)) {
				return _suffix;
			}
			String search = ANCHOR_SEPARATOR + anchor;
			int pos = _suffix.indexOf(search);
			if (pos < 0) {
				return _suffix;
			}
			return _suffix.substring(0, pos) + ANCHOR_SEPARATOR + mapped + _suffix.substring(pos + search.length());
		}
	}

	/**
	 * A part of the page that is translated.
	 */
	private static abstract class Unit {
		final int _start;

		final int _end;

		final String _xml;

		Unit(int start, int end, String xml) {
			_start = start;
			_end = end;
			_xml = xml;
		}

		/**
		 * The Markdown source of this unit itself, with the anchors of its links mapped.
		 */
		String source(MarkdownTranslation page, UnaryOperator<String> anchorMapping) {
			return markdown(page, _xml, anchorMapping, null);
		}

		/**
		 * The Markdown source of the given translation of this unit.
		 *
		 * @param lineBreak
		 *        The text replacing a line break of the translation, <code>null</code> for the
		 *        source of the line break.
		 * @throws IllegalArgumentException
		 *         If the translation does not match this unit.
		 */
		abstract String markdown(MarkdownTranslation page, String xml, UnaryOperator<String> anchorMapping,
				String lineBreak);
	}

	/**
	 * A unit of plain text without Markdown syntax.
	 */
	private static final class PlainUnit extends Unit {

		PlainUnit(int start, int end, String xml) {
			super(start, end, xml);
		}

		@Override
		String markdown(MarkdownTranslation page, String xml, UnaryOperator<String> anchorMapping,
				String lineBreak) {
			return parse(xml).getTextContent().replaceAll("\\s*[\\r\\n]+\\s*", " ").strip();
		}
	}

	/**
	 * A unit of Markdown inline content.
	 */
	private static final class MarkdownUnit extends Unit {

		/**
		 * The source of a line break of this unit, <code>null</code> if it has none.
		 */
		private final String _lineBreak;

		MarkdownUnit(int start, int end, String xml, String lineBreak) {
			super(start, end, xml);
			_lineBreak = lineBreak;
		}

		@Override
		String markdown(MarkdownTranslation page, String xml, UnaryOperator<String> anchorMapping,
				String lineBreak) {
			Element root = parse(xml);
			Set<Integer> expected = indexes(parse(_xml));
			Set<Integer> found = new HashSet<>();
			StringBuilder result = new StringBuilder();
			String lineBreakText = lineBreak != null ? lineBreak : _lineBreak != null ? _lineBreak : LINE_BREAK;
			append(page, result, root, found, anchorMapping, lineBreakText);
			if (!found.equals(expected)) {
				throw new IllegalArgumentException("Markup of the translation does not match its source");
			}
			return result.toString();
		}

		private static Set<Integer> indexes(Element root) {
			Set<Integer> result = new HashSet<>();
			collectIndexes(root, result);
			return result;
		}

		private static void collectIndexes(Element element, Set<Integer> result) {
			for (org.w3c.dom.Node child = element.getFirstChild(); child != null; child = child.getNextSibling()) {
				if (child instanceof Element childElement) {
					result.add(Integer.valueOf(childElement.getAttribute(INDEX_ATTRIBUTE)));
					collectIndexes(childElement, result);
				}
			}
		}

		private static void append(MarkdownTranslation page, StringBuilder result, Element element,
				Set<Integer> found, UnaryOperator<String> anchorMapping, String lineBreak) {
			for (org.w3c.dom.Node child = element.getFirstChild(); child != null; child = child.getNextSibling()) {
				if (child instanceof Element childElement) {
					Piece piece = piece(page, childElement, found);
					result.append(piece._prefix);
					if (piece.isWrapper()) {
						append(page, result, childElement, found, anchorMapping, lineBreak);
						result.append(piece.suffix(anchorMapping));
					}
				} else if (child.getNodeType() == org.w3c.dom.Node.TEXT_NODE
					|| child.getNodeType() == org.w3c.dom.Node.CDATA_SECTION_NODE) {
					result.append(child.getNodeValue().replace(LINE_BREAK, lineBreak));
				}
			}
		}

		private static Piece piece(MarkdownTranslation page, Element element, Set<Integer> found) {
			int index;
			try {
				index = Integer.parseInt(element.getAttribute(INDEX_ATTRIBUTE));
			} catch (NumberFormatException ex) {
				throw new IllegalArgumentException("Element without index in translation: " + element.getTagName());
			}
			if (index < 0 || index >= page._pieces.size()) {
				throw new IllegalArgumentException("Unexpected element index in translation: " + index);
			}
			Piece piece = page._pieces.get(index);
			boolean wrapper = element.getTagName().equals(WRAPPER_TAG);
			if (!found.add(index) && !wrapper) {
				// An inline element enclosing text may be split, the source an atomic element
				// stands for must not be duplicated.
				throw new IllegalArgumentException("Duplicate element index in translation: " + index);
			}
			if (wrapper != piece.isWrapper()) {
				throw new IllegalArgumentException("Element of wrong kind in translation: " + index);
			}
			if (!wrapper && element.getFirstChild() != null) {
				throw new IllegalArgumentException("Text inside an atomic element of the translation: " + index);
			}
			return piece;
		}
	}

}
