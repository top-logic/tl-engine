/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.lucene;

import java.io.IOException;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.lucene.analysis.standard.StandardTokenizer;
import org.apache.lucene.analysis.tokenattributes.OffsetAttribute;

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
	 * A word of the user's text.
	 *
	 * @param text
	 *        The letters and digits of the word.
	 * @param joined
	 *        The longer word of the index the word is a part of, e.g. <code>8.0.0</code> for each of its
	 *        numbers; <code>null</code> when the index holds the word on its own.
	 * @param end
	 *        The position in the text where the word, or the longer word it is a part of, ends.
	 */
	record Word(String text, String joined, int end) {
		// Pure data.
	}

	/**
	 * The words outside quotes, in the order of the text.
	 *
	 * <p>
	 * The index keeps some words with a punctuation character between letters or digits as one word:
	 * <code>9.137.531</code>, <code>report.pdf</code>. Each part of such a word is a word of its own, so
	 * that it also finds the part alone, and knows the {@link Word#joined() whole word}.
	 * </p>
	 */
	List<Word> splitWords() {
		List<Word> result = new ArrayList<>();
		Matcher parts = WORD.matcher(words);
		boolean found = parts.find();
		try (StandardTokenizer tokens = new StandardTokenizer()) {
			tokens.setReader(new StringReader(words));
			OffsetAttribute offset = tokens.addAttribute(OffsetAttribute.class);
			tokens.reset();
			while (found && tokens.incrementToken()) {
				int start = offset.startOffset();
				int end = offset.endOffset();
				while (found && parts.start() < end) {
					boolean inside = start <= parts.start() && parts.end() <= end;
					boolean whole = !inside || parts.end() - parts.start() == end - start;
					result.add(whole ? new Word(parts.group(), null, parts.end())
						: new Word(parts.group(), words.substring(start, end), end));
					found = parts.find();
				}
			}
		} catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
		while (found) {
			result.add(new Word(parts.group(), null, parts.end()));
			found = parts.find();
		}
		return result;
	}

	/**
	 * Whether the text holds a phrase.
	 */
	public boolean hasPhrases() {
		return !phrases.isEmpty();
	}

}
