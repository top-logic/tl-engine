/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.lucene;

import java.io.IOException;
import java.io.Reader;
import java.io.StringReader;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.apache.lucene.analysis.CharFilter;
import org.apache.lucene.analysis.fr.FrenchAnalyzer;
import org.apache.lucene.analysis.pattern.PatternReplaceCharFilter;

/**
 * Prepares the apostrophes of a text before it is split into words, for the texts of the index and
 * for the search text alike.
 *
 * <ul>
 * <li>An article or pronoun with an apostrophe at the beginning of a word is dropped, also several of
 * them: <code>l'échéancier</code> is <code>échéancier</code>, <code>dell'acqua</code> is
 * <code>acqua</code>.</li>
 * <li>The <code>'s</code> at the end of a word is dropped: <code>company's</code> is
 * <code>company</code>. This goes before the rule for articles, so <code>all's</code> is
 * <code>all</code>.</li>
 * <li>Every other apostrophe between letters separates two words: <code>O'Neill</code> is
 * <code>O</code> and <code>Neill</code>.</li>
 * <li>An apostrophe between digits stays, as in <code>1'000</code>, and one at the beginning or the
 * end of a word is a quotation mark that the tokenizer drops.</li>
 * </ul>
 *
 * <p>
 * The typographic apostrophe U+2019 and the characters written in its place (U+2018, U+02BC, U+FF07)
 * equal <code>'</code> everywhere. The acute accent U+00B4 and the backtick equal it only next to a
 * letter: between digits they separate two numbers.
 * </p>
 */
final class Apostrophes {

	/**
	 * The elided articles and pronouns of Italian; those of French are
	 * {@link FrenchAnalyzer#DEFAULT_ARTICLES}.
	 */
	private static final List<String> ITALIAN_ARTICLES = List.of("c", "l", "all", "dall", "dell", "nell", "sull",
		"coll", "pell", "gl", "agl", "dagl", "degl", "negl", "sugl", "un", "m", "t", "s", "v", "d");

	/** A character that always means an apostrophe but is not <code>'</code>. */
	private static final Pattern VARIANT = Pattern.compile("[\u2019\u2018\u02BC\uFF07]");

	/** An apostrophe, after every {@link #VARIANT} is replaced. */
	private static final String APOSTROPHE = "['\u00B4`]";

	private static final String LETTER = "[\\p{L}\\p{M}]";

	private static final String WORD_CHAR = "[\\p{L}\\p{M}\\p{N}]";

	/** The position before a word: neither inside a word nor behind an apostrophe inside of it. */
	private static final String WORD_START = "(?<![\\p{L}\\p{M}\\p{N}_])(?<!" + WORD_CHAR + APOSTROPHE + ")";

	/** The <code>'s</code> at the end of a word. */
	private static final String POSSESSIVE = APOSTROPHE + "s(?!" + WORD_CHAR + ")";

	/** One of the articles and pronouns, without its apostrophe. */
	private static final String ARTICLE = articles();

	/**
	 * What an apostrophe joins to a word without being a part of its meaning.
	 *
	 * <p>
	 * The repetition is possessive: Java matches a greedy one by a recursion per article, which a long chain
	 * of articles does not survive.
	 * </p>
	 */
	private static final Pattern DROPPED = Pattern.compile(
		// The articles before a word.
		WORD_START + "(?:" + ARTICLE + "(?!" + POSSESSIVE + ")" + APOSTROPHE + "(?=" + WORD_CHAR + "))++"
			+ "|(?<=" + WORD_CHAR + ")" + POSSESSIVE,
		Pattern.CASE_INSENSITIVE);

	/** An apostrophe within a word, but not between digits. */
	private static final Pattern INNER = Pattern.compile(
		"(?<=" + LETTER + ")" + APOSTROPHE + "(?=" + WORD_CHAR + ")"
			+ "|(?<=" + WORD_CHAR + ")" + APOSTROPHE + "(?=" + LETTER + ")");

	/** An article at the end of a text whose word is not typed yet; in quotation marks it is a word. */
	private static final Pattern OPEN_ARTICLE =
		Pattern.compile("(?<!" + APOSTROPHE + ")" + WORD_START + ARTICLE + APOSTROPHE + "\\s*\\z",
			Pattern.CASE_INSENSITIVE);

	/** Replaces what is {@link #DROPPED}: no word on either side grows together with the other. */
	private static final char SPACE = ' ';

	/**
	 * Replaces an {@link #INNER} apostrophe: the unit separator, which separates words like a space, but
	 * shows that they are parts of one written word.
	 */
	private static final String SEPARATOR = "\u001F";

	/**
	 * A written word with the parts its apostrophes separate, or a word without such an apostrophe.
	 *
	 * <p>
	 * It matches at the beginning of every word, so that no part of a word is read twice. The repetitions are
	 * possessive for the same reason as in {@link #DROPPED}.
	 * </p>
	 */
	private static final Pattern PARTS =
		Pattern.compile(WORD_CHAR + "++(?:" + SEPARATOR + WORD_CHAR + "++)*+");

	private static final Pattern SINGLE_LETTER = Pattern.compile("\\p{L}\\p{M}*");

	private static final Pattern SINGLE_CHAR = Pattern.compile("[\\p{L}\\p{N}]\\p{M}*");

	private Apostrophes() {
		// Static utility.
	}

	/** The articles and pronouns, the longest first. */
	private static String articles() {
		return Stream.concat(
			FrenchAnalyzer.DEFAULT_ARTICLES.stream().map(article -> new String((char[]) article)),
			ITALIAN_ARTICLES.stream())
			.distinct()
			.sorted(Comparator.comparingInt(String::length).reversed().thenComparing(Comparator.naturalOrder()))
			.collect(Collectors.joining("|", "(?:", ")"));
	}

	/**
	 * The given text with its apostrophes prepared.
	 *
	 * @return A {@link CharFilter}, so the positions of the words refer to the given text.
	 */
	static CharFilter filter(Reader text) {
		Reader uniform = new PatternReplaceCharFilter(VARIANT, "'", text);
		return new PatternReplaceCharFilter(INNER, SEPARATOR, new PatternReplaceCharFilter(DROPPED, String.valueOf(SPACE), uniform));
	}

	/**
	 * The given part of a search text, prepared like a text of the index by {@link #filter(Reader)}.
	 */
	static String prepare(String text) {
		StringWriter result = new StringWriter();
		try (Reader filtered = filter(new StringReader(text))) {
			filtered.transferTo(result);
		} catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
		return result.toString();
	}

	/**
	 * The given {@link #prepare(String) prepared} part of a search text without an article at its end, as
	 * in <code>voir l'</code>: the word of the article is not typed yet, and the index holds no article.
	 */
	static String withoutOpenArticle(String prepared) {
		return OPEN_ARTICLE.matcher(prepared).replaceFirst("");
	}

	/**
	 * The positions of the single letters that an apostrophe separates from a longer part of the same
	 * written word, e.g. of the <code>O</code> in <code>O'Neill</code> and the <code>t</code> in
	 * <code>don't</code>.
	 *
	 * <p>
	 * Such a letter tells nothing about a text without the longer part. The letters of a word without a
	 * longer part, as in <code>I'm</code>, are not among them.
	 * </p>
	 *
	 * @param prepared
	 *        A {@link #prepare(String) prepared} text.
	 */
	static Set<Integer> splitOffLetters(String prepared) {
		Set<Integer> result = new HashSet<>();
		Matcher words = PARTS.matcher(prepared);
		while (words.find()) {
			String[] parts = words.group().split(SEPARATOR);
			if (parts.length == 1) {
				continue;
			}
			if (Stream.of(parts).allMatch(part -> SINGLE_CHAR.matcher(part).matches())) {
				continue;
			}
			int start = words.start();
			for (String part : parts) {
				if (SINGLE_LETTER.matcher(part).matches()) {
					result.add(Integer.valueOf(start));
				}
				start += part.length() + SEPARATOR.length();
			}
		}
		return result;
	}

	/**
	 * The {@link #prepare(String) prepared} form of the given text without its
	 * {@link #splitOffLetters(String) split off letters}.
	 */
	static String withoutSplitOffLetters(String text) {
		StringBuilder result = new StringBuilder(prepare(text));
		for (Integer letter : splitOffLetters(result.toString())) {
			int start = letter.intValue();
			// A combining mark left over belongs to no word.
			for (int end = start + Character.charCount(result.codePointAt(start)); start < end; start++) {
				result.setCharAt(start, SPACE);
			}
		}
		return result.toString();
	}

}
