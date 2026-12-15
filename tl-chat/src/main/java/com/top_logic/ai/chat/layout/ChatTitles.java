/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.layout;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.top_logic.util.Resources;

/**
 * The titles a chat gets without a person naming it: the {@link #provisional(String) provisional} one
 * taken from its first message, and the one a model {@link #formulated(String) formulated}.
 *
 * @see ChatTitleService
 */
public final class ChatTitles {

	/** Length of a title taken from a message, before it is cut. */
	private static final int MAX_PROVISIONAL = 72;

	/** Length up to which the answer of a model is taken for a title. */
	private static final int MAX_FORMULATED = 80;

	/** What marks a text that goes on. */
	private static final String ELLIPSIS = "\u2026";

	/** What a page put in front of the message when it was sent; no words of the user. */
	private static final Pattern CONTEXT_PREFIX = Pattern.compile("^<context>.*?</context>\\n?", Pattern.DOTALL);

	/** A reference of the composer within a message, as {@code ui/src/reference.ts} writes it. */
	private static final Pattern QUOTE = Pattern.compile("<quote\\s+([^>]*?)>.*?</quote>", Pattern.DOTALL);

	/** An attribute of a {@link #QUOTE}. */
	private static final Pattern ATTRIBUTE = Pattern.compile("([a-zA-Z-]+)=\"([^\"]*)\"");

	/** Attribute of a {@link #QUOTE}: what the source is called. */
	private static final String QUOTE_LABEL = "label";

	/** Attribute of a {@link #QUOTE}: the identifier of the source. */
	private static final String QUOTE_REF = "ref";

	/** Attribute of a {@link #QUOTE}: the place within the source. */
	private static final String QUOTE_LOCATION = "location";

	/** The marks of a Markdown heading. */
	private static final Pattern HEADING = Pattern.compile("^#{1,6}\\s+");

	/** A line that is emphasized or set as code as a whole. */
	private static final Pattern EMPHASIS = Pattern.compile("^(\\*{1,3}|_{1,3}|`)([^*_`]+)\\1$");

	/** The full stops at the end of a line. */
	private static final Pattern FULL_STOP = Pattern.compile("[.\u3002]+$");

	private ChatTitles() {
		// Static utility.
	}

	/**
	 * The title of a chat named after its first message: the start of what the user wrote, a
	 * reference in it standing as the name of its source.
	 *
	 * @param message
	 *        The first message as it was sent. Without words, as when it consists of files only, the
	 *        title says so in the language of the session.
	 */
	public static String provisional(String message) {
		String plain = singleLine(withoutReferences(withoutContext(message)));
		if (plain.isEmpty()) {
			return Resources.getInstance().getString(I18NConstants.TITLE_ATTACHMENT_ONLY);
		}
		return shorten(plain, MAX_PROVISIONAL, ELLIPSIS);
	}

	/**
	 * The title in the answer of a model that was asked for one.
	 *
	 * @return The first line of the answer, without quotation marks, Markdown and full stop;
	 *         <code>null</code> when there is none that can be a title - the answer is blank, or so
	 *         long that it is something else.
	 */
	static String formulated(String answer) {
		String line = AnswerWrapper.strip(answer).lines().findFirst().orElse("");
		String before;
		do {
			before = line;
			line = AnswerWrapper.strip(line);
			line = HEADING.matcher(line).replaceFirst("");
			line = EMPHASIS.matcher(line).replaceFirst("$2");
			line = FULL_STOP.matcher(line).replaceFirst("").strip();
		} while (!line.equals(before));
		line = singleLine(line);
		// A line ending in a colon announces a title instead of being one.
		return line.isEmpty() || line.length() > MAX_FORMULATED || line.endsWith(":") ? null : line;
	}

	/** The message without what the page put in front of it. */
	static String withoutContext(String message) {
		return message == null ? "" : CONTEXT_PREFIX.matcher(message).replaceFirst("");
	}

	/**
	 * The start of the given text, followed by the mark when something was cut off.
	 */
	static String shorten(String text, int maxLength, String mark) {
		if (text.length() <= maxLength) {
			return text;
		}
		// Never in the middle of a character that takes two code units.
		int end = Character.isHighSurrogate(text.charAt(maxLength - 1)) ? maxLength - 1 : maxLength;
		return text.substring(0, end) + mark;
	}

	private static String withoutReferences(String message) {
		return QUOTE.matcher(message).replaceAll(quote -> Matcher.quoteReplacement(summary(quote.group(1))));
	}

	/** What a reference reads as in a line of plain words, as {@code referenceSummary} in the browser. */
	private static String summary(String attributes) {
		String label = null;
		String ref = "";
		String location = "";
		Matcher matcher = ATTRIBUTE.matcher(attributes);
		while (matcher.find()) {
			String value = unescape(matcher.group(2));
			switch (matcher.group(1)) {
				case QUOTE_LABEL -> label = value;
				case QUOTE_REF -> ref = value;
				case QUOTE_LOCATION -> location = value.strip();
				default -> {
					// Says nothing to a reader.
				}
			}
		}
		String name = label == null ? ref : label;
		return location.isEmpty() ? name : name + " " + location;
	}

	private static String unescape(String value) {
		return value.replace("&quot;", "\"").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&");
	}

	private static String singleLine(String text) {
		return text.strip().replaceAll("\\s+", " ");
	}

}
