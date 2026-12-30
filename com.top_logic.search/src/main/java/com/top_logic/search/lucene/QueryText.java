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
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.lucene.analysis.standard.StandardAnalyzer;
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
 * <p>
 * The apostrophes of the words are prepared like those of the texts in the index, see
 * {@link Apostrophes}: <code>l'échéancier</code> is the word <code>échéancier</code>. A phrase stays as
 * written, the {@link IndexSchema#analyzer() analyzer} prepares it.
 * </p>
 *
 * @param words
 *        The text outside the phrases, its apostrophes prepared. An article or pronoun with an
 *        apostrophe at the end, whose word is not typed yet, is left out unless it is all there is.
 * @param phrases
 *        The phrases, in the order of the text, each without its quotes; a phrase without a word is
 *        left out.
 * @param phrasePositions
 *        Per phrase, its position in {@link #words()}: every word before the phrase {@link Word#end() ends}
 *        there or earlier, every word behind the phrase ends later.
 * @param endsWithWords
 *        Whether the text ends with a word outside quotes, so that this word is the one the user
 *        typed last.
 */
public record QueryText(String words, List<String> phrases, List<Integer> phrasePositions, boolean endsWithWords) {

	/** The character that begins and ends a phrase. */
	public static final char QUOTE = '"';

	/** A word of the user's text: letters and digits. */
	static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}]+");

	/**
	 * Splits the given text into phrases and words.
	 */
	public static QueryText parse(String text) {
		if (text == null) {
			return new QueryText("", List.of(), List.of(), false);
		}
		StringBuilder words = new StringBuilder();
		List<String> phrases = new ArrayList<>();
		List<Integer> positions = new ArrayList<>();
		int pos = 0;
		while (true) {
			int open = text.indexOf(QUOTE, pos);
			int close = open < 0 ? -1 : text.indexOf(QUOTE, open + 1);
			if (close < 0) {
				break;
			}
			words.append(Apostrophes.withoutOpenArticle(Apostrophes.prepare(text.substring(pos, open)))).append(' ');
			String phrase = text.substring(open + 1, close);
			if (hasWord(phrase)) {
				phrases.add(phrase);
				positions.add(Integer.valueOf(words.length()));
			}
			pos = close + 1;
		}
		String rest = Apostrophes.prepare(text.substring(pos));
		String complete = Apostrophes.withoutOpenArticle(rest);
		if (!phrases.isEmpty() || hasWord(words) || hasWord(complete)) {
			rest = complete;
		}
		words.append(rest);
		return new QueryText(words.toString(), List.copyOf(phrases), List.copyOf(positions), hasWord(rest));
	}

	private static boolean hasWord(CharSequence text) {
		return WORD.matcher(text).find();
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
	 * @param splitOff
	 *        Whether the word is a single letter that an apostrophe separates from a longer part of the
	 *        same written word, e.g. the <code>O</code> of <code>O'Neill</code>. Such a word is no
	 *        reason to find a text where one word suffices.
	 */
	record Word(String text, String joined, int end, boolean splitOff) {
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
		Set<Integer> splitOff = Apostrophes.splitOffLetters(words);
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
					boolean letter = splitOff.contains(Integer.valueOf(parts.start()));
					result.add(whole ? new Word(parts.group(), null, parts.end(), letter)
						: new Word(parts.group(), words.substring(start, end), end, letter));
					found = parts.find();
				}
			}
		} catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
		while (found) {
			result.add(new Word(parts.group(), null, parts.end(),
				splitOff.contains(Integer.valueOf(parts.start()))));
			found = parts.find();
		}
		return result;
	}

	/**
	 * The positions in the given {@link Word#text() word} where the terms end that the index splits it into:
	 * one per character in a script without spaces, one per
	 * {@link StandardAnalyzer#DEFAULT_MAX_TOKEN_LENGTH} characters in an overlong word, otherwise only the end
	 * of the word.
	 */
	static List<Integer> termEnds(String word) {
		List<Integer> result = new ArrayList<>();
		try (StandardTokenizer tokens = new StandardTokenizer()) {
			tokens.setReader(new StringReader(word));
			OffsetAttribute offset = tokens.addAttribute(OffsetAttribute.class);
			tokens.reset();
			while (tokens.incrementToken()) {
				result.add(Integer.valueOf(offset.endOffset()));
			}
		} catch (IOException ex) {
			throw new UncheckedIOException(ex);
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
