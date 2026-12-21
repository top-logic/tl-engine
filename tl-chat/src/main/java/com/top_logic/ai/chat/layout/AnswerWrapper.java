/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.layout;

/**
 * Takes off what a model puts around an answer that is to be used as it stands, whatever its system
 * prompt forbids: the lead-in, the code fence, the quotation marks.
 *
 * @see InfrastructureAgent
 */
final class AnswerWrapper {

	/** Longest first line still treated as a lead-in rather than as part of the text. */
	private static final int MAX_LEAD_IN_CHARS = 80;

	/** How often wrapper removal is retried; a lead-in plus a fence needs two passes. */
	private static final int MAX_WRAPPER_PASSES = 3;

	/** Quotation-mark pairs stripped when they enclose the whole answer. */
	private static final String[] QUOTE_PAIRS = { "\"\"", "\u201c\u201d", "\u00ab\u00bb", "\u00bb\u00ab", "\u201e\u201c", "''" };

	private AnswerWrapper() {
		// Static utility.
	}

	/**
	 * The given answer without its wrapper; empty for an answer that is only a wrapper, or for
	 * <code>null</code>.
	 *
	 * <p>
	 * Three shapes are removed, each only where it is unambiguous: a lead-in line that announces the
	 * result ("Here is the title:"), a markdown fence around the <em>whole</em> answer, and
	 * one pair of quotation marks around the whole answer. Every rule is deliberately narrow, because
	 * a text may legitimately contain a fenced code block, a colon-terminated line, or
	 * quoted text - only a construct that encloses everything is a wrapper.
	 * </p>
	 */
	static String strip(String text) {
		if (text == null) {
			return "";
		}
		String result = text.strip();
		// Repeated, because a model that adds a lead-in often also fences what follows.
		for (int pass = 0; pass < MAX_WRAPPER_PASSES; pass++) {
			String before = result;
			result = stripLeadIn(result);
			result = stripFence(result);
			result = stripQuotes(result);
			if (result.equals(before)) {
				break;
			}
		}
		return result;
	}

	/**
	 * Drops a first line that only announces the result.
	 *
	 * <p>
	 * Recognised by shape rather than by wording, so it holds in any language: a short line that ends
	 * in a colon and is followed by a blank line and further content. A text whose own first line
	 * ends in a colon (a heading) is kept, because no blank line separates it.
	 * </p>
	 */
	private static String stripLeadIn(String text) {
		int firstBreak = text.indexOf('\n');
		if (firstBreak < 0) {
			return text;
		}
		String firstLine = text.substring(0, firstBreak).strip();
		if (firstLine.length() > MAX_LEAD_IN_CHARS || !firstLine.endsWith(":")) {
			return text;
		}
		String rest = text.substring(firstBreak + 1);
		if (!rest.startsWith("\n") && !rest.startsWith("\r\n")) {
			return text;
		}
		String body = rest.strip();
		return body.isEmpty() ? text : body;
	}

	/** Unwraps a markdown fence that encloses the whole answer. */
	private static String stripFence(String text) {
		if (!text.startsWith("```") || !text.endsWith("```") || text.length() < 7) {
			return text;
		}
		// A single opening and a single closing fence; anything else is content with its own fences.
		if (countFenceLines(text) != 2) {
			return text;
		}
		int firstBreak = text.indexOf('\n');
		if (firstBreak < 0) {
			return text;
		}
		// An empty body is returned as such: the caller rejects an answer that was only a wrapper.
		return text.substring(firstBreak + 1, text.lastIndexOf("```")).strip();
	}

	private static int countFenceLines(String text) {
		int count = 0;
		for (String line : text.split("\n", -1)) {
			if (line.strip().startsWith("```")) {
				count++;
			}
		}
		return count;
	}

	/**
	 * Removes one pair of quotation marks around the whole answer, but only when that pair is the
	 * only one present - otherwise the quotes belong to the text.
	 */
	private static String stripQuotes(String text) {
		for (String pair : QUOTE_PAIRS) {
			char open = pair.charAt(0);
			char close = pair.charAt(1);
			if (text.length() < 2 || text.charAt(0) != open || text.charAt(text.length() - 1) != close) {
				continue;
			}
			// The pair must be the only one in the answer; otherwise the quotes are the text's own.
			// A symmetric pair (") is one character used twice, an asymmetric one two characters once.
			boolean onlyPair = open == close
				? count(text, open) == 2
				: count(text, open) == 1 && count(text, close) == 1;
			if (!onlyPair) {
				continue;
			}
			return text.substring(1, text.length() - 1).strip();
		}
		return text;
	}

	private static int count(String text, char c) {
		int count = 0;
		for (int i = 0; i < text.length(); i++) {
			if (text.charAt(i) == c) {
				count++;
			}
		}
		return count;
	}

}
