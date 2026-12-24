/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.lucene;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * A search text the user wrote, split into its quoted phrases and the words outside quotes.
 *
 * <p>
 * A part between two {@link #QUOTE quotes} is a phrase: it matches a text only where its words occur
 * there one after the other, in this order, each as a whole word. A quote without a closing partner
 * quotes nothing, so a text the user is still typing searches its words until the quote is closed.
 * </p>
 *
 * @param words
 *        The text outside the phrases.
 * @param phrases
 *        The phrases, in the order of the text, each without its quotes; a phrase without a word is
 *        left out.
 * @param endsWithWords
 *        Whether the text ends with a word outside quotes, so that this word is the one the user
 *        typed last.
 */
public record QueryText(String words, List<String> phrases, boolean endsWithWords) {

	/** The character that begins and ends a phrase. */
	public static final char QUOTE = '"';

	/** A word of the user's text: letters and digits. */
	static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}]+");

	/**
	 * Splits the given text into phrases and words.
	 */
	public static QueryText parse(String text) {
		if (text == null) {
			return new QueryText("", List.of(), false);
		}
		StringBuilder words = new StringBuilder();
		List<String> phrases = new ArrayList<>();
		int pos = 0;
		while (true) {
			int open = text.indexOf(QUOTE, pos);
			int close = open < 0 ? -1 : text.indexOf(QUOTE, open + 1);
			if (close < 0) {
				break;
			}
			words.append(text, pos, open).append(' ');
			String phrase = text.substring(open + 1, close);
			if (WORD.matcher(phrase).find()) {
				phrases.add(phrase);
			}
			pos = close + 1;
		}
		String rest = text.substring(pos);
		words.append(rest);
		return new QueryText(words.toString(), List.copyOf(phrases), WORD.matcher(rest).find());
	}

	/**
	 * Whether the text holds a phrase.
	 */
	public boolean hasPhrases() {
		return !phrases.isEmpty();
	}

}
