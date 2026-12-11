/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.html;

import java.util.Set;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;
import org.jsoup.select.NodeFilter;
import org.jsoup.select.NodeTraversor;

import com.top_logic.basic.StringServices;
import com.top_logic.basic.util.RegExpUtil;
import com.top_logic.mig.html.HTMLConstants;

/**
 * The text an HTML fragment shows, where a line of text stands for it, e.g. in the preview of a
 * {@link ReactHtmlControl} that has no room.
 */
public class HtmlText {

	/**
	 * The HTML elements that display content without containing any text.
	 */
	private static final Set<String> CONTENT_ELEMENTS =
		Set.of("img", "picture", "video", "audio", "iframe", "object", "embed", "svg", "canvas", "hr", "input");

	private HtmlText() {
		// Only static members.
	}

	/**
	 * The first line of the given HTML fragment, see {@link #firstLine(Element)}.
	 *
	 * @param html
	 *        The HTML fragment, or {@code null}.
	 * @return The text of the first line, the empty string where there is none.
	 */
	public static String firstLine(String html) {
		if (html == null || html.isBlank()) {
			return "";
		}
		return firstLine(Jsoup.parseBodyFragment(html).body());
	}

	/**
	 * The first line of the given HTML: the text of its first block - a paragraph, a heading, a
	 * list item, a table cell - that holds more than white space, a line break ending a line as
	 * well. The markup is dropped, character references are resolved, and each run of white space
	 * is reduced to a single space.
	 *
	 * <p>
	 * The way the first line of a multi-line text stands for it. A block holding only an image has
	 * no text and is passed over. The text after the first line is not looked at.
	 * </p>
	 *
	 * @param body
	 *        The element holding the HTML.
	 * @return The text of the first line, the empty string where there is none.
	 */
	public static String firstLine(Element body) {
		FirstLine firstLine = new FirstLine();
		NodeTraversor.filter(firstLine, body);
		return firstLine.result();
	}

	/**
	 * Whether the given HTML fragment displays nothing: it holds neither text other than white
	 * space nor an element showing content of its own, such as an image.
	 *
	 * <p>
	 * What an editor leaves behind when its content is deleted - an empty paragraph, a line break -
	 * is thereby empty, too.
	 * </p>
	 *
	 * @param html
	 *        The HTML fragment, or {@code null}.
	 */
	public static boolean isEmpty(String html) {
		if (html == null || html.isBlank()) {
			return true;
		}
		Element body = Jsoup.parseBodyFragment(html).body();
		if (!firstLine(body).isEmpty()) {
			return false;
		}
		for (Element element : body.getAllElements()) {
			if (CONTENT_ELEMENTS.contains(element.normalName())) {
				return false;
			}
		}
		return true;
	}

	/**
	 * Collects the text of the HTML nodes it visits up to the end of the first line holding more
	 * than white space, and stops the visit there.
	 */
	private static final class FirstLine implements NodeFilter {

		private final StringBuilder _line = new StringBuilder();

		private String _result;

		@Override
		public FilterResult head(Node node, int depth) {
			if (node instanceof TextNode textNode) {
				_line.append(textNode.text());
				return FilterResult.CONTINUE;
			}
			return endsLine(node) && endLine() ? FilterResult.STOP : FilterResult.CONTINUE;
		}

		@Override
		public FilterResult tail(Node node, int depth) {
			return endsLine(node) && endLine() ? FilterResult.STOP : FilterResult.CONTINUE;
		}

		/**
		 * Whether the given node begins or ends a line: a block, or a line break.
		 */
		private static boolean endsLine(Node node) {
			return node instanceof Element element
				&& (element.isBlock() || HTMLConstants.BR.equals(element.normalName()));
		}

		/**
		 * Ends the current line.
		 *
		 * @return Whether the line holds text, which is then the result.
		 */
		private boolean endLine() {
			String line = singleLine(_line.toString());
			_line.setLength(0);
			if (line.isEmpty()) {
				return false;
			}
			_result = line;
			return true;
		}

		/**
		 * The first line holding text, the empty string if there is none.
		 */
		String result() {
			if (_result == null) {
				// The text after the last block, if any.
				endLine();
			}
			return _result == null ? "" : _result;
		}
	}

	/**
	 * The given text with each run of white space, also of non-breaking space, reduced to a single
	 * space, and without white space at its ends.
	 */
	private static String singleLine(String text) {
		return StringServices.normalizeWhiteSpace(RegExpUtil.normalizeWhitespace(text));
	}

}
