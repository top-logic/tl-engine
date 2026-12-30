/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.lucene;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import junit.framework.TestCase;

import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.analysis.TokenStream;
import org.apache.lucene.analysis.tokenattributes.CharTermAttribute;
import org.apache.lucene.analysis.tokenattributes.OffsetAttribute;

/**
 * How {@link QueryText} splits a search text into phrases and words, and that the index splits its
 * texts the same way.
 */
public class TestQueryText extends TestCase {

	/** A text without quotes is words only, its last word the one typed last. */
	public void testWordsOnly() {
		QueryText text = QueryText.parse("pump valve");
		assertEquals("pump valve", text.words());
		assertEquals(List.of(), text.phrases());
		assertTrue(text.endsWithWords());
	}

	/** A quoted part is a phrase; the words around it stay words. */
	public void testPhraseBetweenWords() {
		QueryText text = QueryText.parse("red \"pump housing\" valve");
		assertEquals(List.of("pump housing"), text.phrases());
		assertEquals(List.of("red", "valve"), List.of(text.words().trim().split("\\s+")));
		assertTrue(text.endsWithWords());
	}

	/** A text that ends with a phrase has no last word typed outside quotes. */
	public void testEndsWithPhrase() {
		QueryText text = QueryText.parse("red \"pump housing\"");
		assertEquals(List.of("pump housing"), text.phrases());
		assertFalse(text.endsWithWords());
	}

	/** Several phrases, in the order of the text. */
	public void testSeveralPhrases() {
		assertEquals(List.of("a b", "c d"), QueryText.parse("\"a b\" \"c d\"").phrases());
	}

	/** A quote without a closing quote quotes nothing. */
	public void testUnclosedQuote() {
		QueryText text = QueryText.parse("\"a b\" \"pump hou");
		assertEquals(List.of("a b"), text.phrases());
		assertTrue(text.words().contains("pump hou"));
		assertTrue(text.endsWithWords());
	}

	/** A phrase without a word is no phrase. */
	public void testEmptyPhrase() {
		QueryText text = QueryText.parse("pump \"\" \" - \"");
		assertEquals(List.of(), text.phrases());
		assertFalse(text.hasPhrases());
	}

	/** An article or pronoun before an apostrophe is dropped, whichever character is the apostrophe. */
	public void testArticleIsDropped() {
		for (String apostrophe : List.of("'", "\u2019", "\u2018", "\u02BC", "\uFF07", "\u00B4", "`")) {
			assertWords("l" + apostrophe + "échéancier", "échéancier");
			assertWords("dell" + apostrophe + "acqua", "acqua");
		}
		assertWords("L'ÉCHÉANCIER", "ÉCHÉANCIER");
		assertWords("voir l'échéancier d'assurance", "voir", "échéancier", "assurance");
		assertWords("lorsqu'il", "il");
		assertWords("s'l'acqua", "acqua");
		assertWords("l'11 novembre", "11", "novembre");
		assertWords("(l'avion)", "avion");
		assertWords("fin.L'avion", "fin", "avion");
		assertWords("l'e\u0301cole", "e", "cole");
	}

	/** Only at the beginning of a word an article is one. */
	public void testArticleInsideAWordIsAWord() {
		assertWords("aujourd'hui", "aujourd", "hui");
		assertWords("rock'n'roll", "rock", "n", "roll");
	}

	/** The possessive ending is dropped, also behind a word that is an article elsewhere. */
	public void testPossessiveIsDropped() {
		assertWords("the company's report", "the", "company", "report");
		assertWords("COMPANY\u2019S", "COMPANY");
		assertWords("all's well", "all", "well");
		assertWords("geht's", "geht");
		assertWords("l'avion's", "avion");
	}

	/** Every other apostrophe between letters separates two words. */
	public void testApostropheSeparatesWords() {
		assertWords("O'Neill", "O", "Neill");
		assertWords("l'O'Neill", "O", "Neill");
		assertWords("don't", "don", "t");
		assertWords("O'Neill's", "O", "Neill");
	}

	/** A single letter next to an apostrophe is split off only where the written word has a longer part. */
	public void testSplitOffLetters() {
		assertEquals(List.of("O"), splitOff("O'Neill"));
		assertEquals(List.of("O"), splitOff("l\u2019O\u2019Neill"));
		assertEquals(List.of("t"), splitOff("don't"));
		assertEquals(List.of("n"), splitOff("rock'n'roll"));
		assertEquals(List.of("t", "O"), splitOff("t don't O O'Neill-x"));
		assertEquals(List.of("e"), splitOff("e\u0301'Neill"));
		assertEquals(List.of(), splitOff("I'm"));
		assertEquals(List.of(), splitOff("O'N company"));
		assertEquals(List.of(), splitOff("they'll aujourd'hui O Neill l'avion 'c' x-ray 1'000"));
	}

	private static List<String> splitOff(String text) {
		return QueryText.parse(text).splitWords().stream().filter(QueryText.Word::splitOff).map(QueryText.Word::text)
			.toList();
	}

	/** An apostrophe between digits separates nothing. */
	public void testApostropheBetweenDigits() {
		for (String text : List.of("1'000", "1\u2019000")) {
			List<QueryText.Word> words = QueryText.parse(text).splitWords();
			assertEquals(List.of("1", "000"), words.stream().map(QueryText.Word::text).toList());
			assertEquals(List.of("1'000", "1'000"), words.stream().map(QueryText.Word::joined).toList());
		}
	}

	/** An apostrophe as quotation mark belongs to no word, and a quoted letter is no article. */
	public void testApostropheAsQuotationMark() {
		assertWords("'word'", "word");
		assertWords("\u2018two words\u2019", "two", "words");
		assertWords("'l'avion'", "avion");
		assertWords("Hans' Auto", "Hans", "Auto");
		assertWords("option 'c' is", "option", "c", "is");
		assertWords("option 'c'", "option", "c");
	}

	/**
	 * An article the user has typed the word of not yet is not searched, unless there is nothing else
	 * to search.
	 */
	public void testArticleWithoutWord() {
		assertWords("voir l'", "voir");
		assertWords("voir l\u2019 ", "voir");
		assertWords("l'", "l");
		assertWords("\"voir avion\" l'");
		assertFalse(QueryText.parse("\"voir avion\" l'").endsWithWords());
		assertWords("l'\"avion\" voir", "voir");
	}

	/** Phrases keep their apostrophes: the analyzer prepares them. */
	public void testPhraseWithApostrophe() {
		assertEquals(List.of("voir l'échéancier"), QueryText.parse("\"voir l'échéancier\"").phrases());
	}

	/** The index splits a text into the words a search for this text looks for. */
	public void testIndexSplitsLikeQuery() throws IOException {
		List<String> texts = new ArrayList<>(List.of("voir l'échéancier", "dell\u2019acqua", "L'ÉCHÉANCIER",
			"O'Neill", "company's", "all's well", "1'000 l'11", "1\u2019000", "5\u00B430", "'word' 'c' word'", "geht's Hans' don't",
			"rock'n'roll", "aujourd'hui", "l'd'avion", "report.pdf 8.0.12", "fin.L'avion"));
		String[] parts = { "l", "s", "dell", "x", "é", "S", "1", "23", "'", "'", "\u2019", "\u2018", "\u02BC", "`", "\u00B4",
			" ", ".", "-" };
		Random random = new Random(31033);
		for (int n = 0; n < 5000; n++) {
			StringBuilder text = new StringBuilder();
			for (int i = random.nextInt(10); i >= 0; i--) {
				text.append(parts[random.nextInt(parts.length)]);
			}
			// An article without a word is the one thing only a query drops.
			texts.add(text.append(" end").toString());
		}
		Analyzer analyzer = IndexSchema.analyzer();
		for (String text : texts) {
			for (String field : List.of(IndexSchema.TEXT_DE, IndexSchema.TEXT_EN, IndexSchema.labelField("de"),
				IndexSchema.typeLabelField("fr"))) {
				List<String> searched = new ArrayList<>();
				int end = -1;
				for (QueryText.Word word : QueryText.parse(text).splitWords()) {
					if (word.end() != end) {
						searched.addAll(terms(analyzer, field, word.joined() == null ? word.text() : word.joined()));
					}
					end = word.end();
				}
				assertEquals(field + ": " + text, terms(analyzer, field, text), searched);
			}
		}
	}

	/** The positions of the words of the index refer to the original text. */
	public void testPositionsReferToOriginalText() throws IOException {
		String text = "voir l\u2019échéancier d'l'assurance company's 1\u2019000 O'Neill fin";
		List<String> words = new ArrayList<>();
		try (TokenStream tokens = IndexSchema.analyzer().tokenStream(IndexSchema.TEXT_EN, text)) {
			OffsetAttribute offset = tokens.addAttribute(OffsetAttribute.class);
			tokens.reset();
			while (tokens.incrementToken()) {
				words.add(text.substring(offset.startOffset(), offset.endOffset()));
			}
			tokens.end();
			assertEquals(text.length(), offset.endOffset());
		}
		assertEquals(List.of("voir", "échéancier", "assurance", "company", "1\u2019000", "O", "Neill", "fin"), words);
	}

	/** The value of a filter field stays as it is. */
	public void testFilterFieldsAreUnchanged() throws IOException {
		assertEquals(List.of("l\u2019avion"),
			terms(IndexSchema.analyzer(), IndexSchema.keywordField("kind"), "l\u2019avion"));
	}

	private static List<String> terms(Analyzer analyzer, String field, String text) throws IOException {
		List<String> result = new ArrayList<>();
		try (TokenStream tokens = analyzer.tokenStream(field, text)) {
			CharTermAttribute term = tokens.addAttribute(CharTermAttribute.class);
			tokens.reset();
			while (tokens.incrementToken()) {
				result.add(term.toString());
			}
			tokens.end();
		}
		return result;
	}

	private static void assertWords(String text, String... words) {
		assertEquals(text, List.of(words),
			QueryText.parse(text).splitWords().stream().map(QueryText.Word::text).toList());
	}

}
