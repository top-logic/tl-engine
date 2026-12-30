/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.lucene;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import junit.framework.TestCase;

import org.apache.lucene.search.IndexSearcher;
import org.apache.lucene.search.Query;

import com.top_logic.search.lucene.HybridSearch.Languages;
import com.top_logic.search.lucene.HybridSearch.WordWeights;

/**
 * A search text of any length finds its words: {@link HybridSearch} evaluates as many of its words and
 * phrases from the start as a query of the library may hold.
 */
public class TestLongQuery extends TestCase {

	private static final String TYPE = "my.module:MyType";

	private static final String TITLE = "title";

	private static final Languages NO_LABELS = Languages.NONE;

	private static final Languages TWO = new Languages("de", List.of("de", "en"));

	private static final Languages FIVE = new Languages("de", List.of("de", "en", "fr", "it", "es"));

	private static final List<Languages> ALL_LANGUAGES = List.of(NO_LABELS, TWO, FIVE);

	/** A filter by the attributes of a type: an object is found by the texts of its title only. */
	private static final IndexFilter BY_ATTRIBUTE =
		new IndexFilter(Set.of(TYPE), Map.of(), Map.of(TYPE, Set.of(TITLE)), Set.of());

	private static final List<IndexFilter> ALL_FILTERS = List.of(IndexFilter.NONE, BY_ATTRIBUTE);

	private Path _dir;

	private IndexGeneration _index;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_dir = IndexFixture.tempDir("tl-search-long");
		_index = IndexGeneration.open(_dir);
	}

	@Override
	protected void tearDown() throws Exception {
		_index.close();
		IndexFixture.deleteRecursively(_dir);
		super.tearDown();
	}

	/** Far more different words than a query may hold find the objects with one of the first words. */
	public void testManyWords() throws IOException {
		put("First:1", "about " + word(0));
		put("Early:1", "about " + word(40));
		put("Other:1", "about something else");
		String text = words(0, 300);

		for (Languages languages : ALL_LANGUAGES) {
			for (IndexFilter filter : ALL_FILTERS) {
				for (boolean exact : new boolean[] { true, false }) {
					assertEquals(Set.of("First:1", "Early:1"), found(text, exact, languages, filter));
				}
			}
		}
	}

	/**
	 * With all words required, an object needs the evaluated words only: the one with all words is found,
	 * and so is one that lacks the last words of the text.
	 */
	public void testManyRequiredWords() throws IOException {
		put("All:1", words(0, 600));
		put("Most:1", words(0, 550));
		put("Few:1", words(0, 10));
		String text = words(0, 600);

		for (Languages languages : ALL_LANGUAGES) {
			for (IndexFilter filter : ALL_FILTERS) {
				for (boolean exact : new boolean[] { true, false }) {
					Set<String> required = covering(text, exact, languages, filter);
					assertEquals(Set.of("All:1", "Most:1"), required);
					assertTrue(found(text, exact, languages, filter).containsAll(required));
				}
			}
		}
	}

	/** A word is evaluated once, however often the text repeats it, in upper or lower case. */
	public void testRepeatedWordDisplacesNoOther() throws IOException {
		put("Pump:1", "a pump");
		put("Valve:1", "a valve");
		put("Both:1", "a pump and a valve");
		String text = "pump Pump ".repeat(500) + "valve";

		for (Languages languages : ALL_LANGUAGES) {
			for (IndexFilter filter : ALL_FILTERS) {
				assertEquals(Set.of("Pump:1", "Valve:1", "Both:1"), found(text, true, languages, filter));
				assertEquals(Set.of("Both:1"), covering(text, true, languages, filter));
			}
		}
	}

	/**
	 * A letter that finds nothing where an apostrophe splits it off finds a text where the search text also
	 * has it as a word of its own, in either order.
	 */
	public void testRepeatedSplitOffLetter() throws IOException {
		put("Letter:1", "O negative");
		put("Name:1", "Mr. Neill");

		assertEquals(Set.of("Name:1"), found("O'Neill", true, TWO, IndexFilter.NONE));
		assertEquals(Set.of("Name:1", "Letter:1"), found("O'Neill O", true, TWO, IndexFilter.NONE));
		assertEquals(Set.of("Name:1", "Letter:1"), found("O O'Neill", true, TWO, IndexFilter.NONE));
	}

	/** Many different phrases, and one phrase repeated many times. */
	public void testManyPhrases() throws IOException {
		put("First:1", "see " + word(0) + " " + word(1));
		put("Reversed:1", "see " + word(1) + " " + word(0));
		String phrases = IntStream.range(0, 1500).mapToObj(n -> phrase(n, n + 2)).collect(Collectors.joining(" "));
		String repeated = (phrase(0, 2) + " ").repeat(1500) + "see";

		for (IndexFilter filter : ALL_FILTERS) {
			assertEquals(Set.of("First:1"), found(phrases, false, TWO, filter));
			assertEquals(Set.of("First:1", "Reversed:1"), found(repeated, true, TWO, filter));
			assertEquals(Set.of("First:1"), covering(repeated, true, TWO, filter));
		}
	}

	/** A phrase of one word is required, also when the text has the word outside quotes as well. */
	public void testWordRepeatedAsPhrase() {
		assertEquals(1, phraseClauses("pump \"pump\"").size());
		assertEquals(1, phraseClauses("\"pump\" pump").size());
	}

	/** A phrase of any length is one condition. */
	public void testLongPhrase() throws IOException {
		put("All:1", words(0, 2000));
		put("Most:1", words(0, 1999));

		assertEquals(Set.of("All:1"), found(phrase(0, 2000), true, TWO, IndexFilter.NONE));
	}

	/**
	 * Words and phrases are taken in the order of the text: a phrase before many words is evaluated, one
	 * behind them is not.
	 */
	public void testPhraseAmongManyWords() throws IOException {
		put("Phrase:1", "the pump housing");
		String phrase = "\"pump housing\"";

		assertEquals(Set.of("Phrase:1"), found(phrase + " " + words(0, 600), true, TWO, IndexFilter.NONE));
		assertEquals(Set.of(), found(words(0, 600) + " " + phrase, true, TWO, IndexFilter.NONE));
		assertEquals(1, phraseClauses(phrase + " " + words(0, 600)).size());
		assertEquals(0, phraseClauses(words(0, 600) + " " + phrase).size());
		assertEquals(1, phraseClauses(words(0, 20) + " " + phrase).size());
	}

	/** A word too long for the index finds the text that holds it, alone and behind other words. */
	public void testLongWord() throws IOException {
		String longWord = "abcdefghij".repeat(500);
		put("Long:1", "code " + longWord);
		put("Pump:1", "a pump");

		for (Languages languages : ALL_LANGUAGES) {
			for (IndexFilter filter : ALL_FILTERS) {
				for (boolean exact : new boolean[] { true, false }) {
					assertEquals(Set.of("Long:1"), found(longWord, exact, languages, filter));
					assertEquals(Set.of("Long:1"), covering(longWord, exact, languages, filter));
					assertEquals(Set.of("Long:1", "Pump:1"), found("pump " + longWord, exact, languages, filter));
				}
			}
		}
	}

	/** The longest beginning of a word that is searched has the length of the longest word of the index. */
	public void testBeginningUpToLongestWord() throws IOException {
		// Three bytes per character.
		String thai = "\u0E01".repeat(255);
		put("Latin:1", "x".repeat(255));
		put("Thai:1", thai);

		assertEquals(Set.of("Latin:1"), found("x".repeat(254), false, TWO, IndexFilter.NONE));
		assertEquals(Set.of("Latin:1"), found("x".repeat(255), false, TWO, IndexFilter.NONE));
		assertEquals(Set.of("Thai:1"), found(thai.substring(1), false, TWO, IndexFilter.NONE));
		assertEquals(Set.of("Thai:1"), found(thai, false, TWO, IndexFilter.NONE));
	}

	/** A text without spaces, of which the index holds each character as a word, is evaluated from its start. */
	public void testManyWordsWithoutSpaces() throws IOException {
		StringBuilder text = new StringBuilder();
		for (int n = 0; n < 1500; n++) {
			text.append((char) ('\u4E00' + n));
		}
		put("First:1", text.substring(0, 1));
		put("Pump:1", "a pump");

		for (Languages languages : ALL_LANGUAGES) {
			for (IndexFilter filter : ALL_FILTERS) {
				assertEquals(Set.of("First:1"), found(text.toString(), false, languages, filter));
				assertEquals(Set.of("First:1"), covering(text.toString(), false, languages, filter));
				assertEquals(Set.of("First:1", "Pump:1"), found("pump " + text, false, languages, filter));
			}
		}
	}

	/**
	 * The last word is the beginning of many words of the index: each of them is a condition of its own, on
	 * every field. The words before it are still all evaluated.
	 */
	public void testLastWordBeginsManyWords() throws IOException {
		String many = IntStream.range(0, 80).mapToObj(n -> "press" + letters(n)).collect(Collectors.joining(" "));
		String files = IntStream.range(0, 80).mapToObj(n -> "report.pdf" + letters(n)).collect(Collectors.joining(" "));
		_index.replace("Many:1", List.of(new ChunkDocument("Many:1", TITLE, new Locator(0, 0, many.length(), 0),
			List.of(TYPE), Map.of(), labels(many + " " + files), labels(many + " " + files), 1, many + " " + files,
			List.of(), null, null, null)));
		_index.refresh();
		put("Late:1", "about " + word(100));

		for (Languages languages : ALL_LANGUAGES) {
			for (IndexFilter filter : ALL_FILTERS) {
				assertEquals(Set.of("Many:1"), found("press", false, languages, filter));
				assertEquals(Set.of("Many:1"), found("report.pdf", false, languages, filter));
			}
		}
		for (IndexFilter filter : ALL_FILTERS) {
			assertTrue(found(words(0, 101) + " press", false, TWO, filter).contains("Late:1"));
		}
	}

	/** The filter of the request takes its share of the conditions of the query. */
	public void testManyWordsWithLargeFilter() throws IOException {
		put("First:1", "about " + word(0));
		Map<String, Set<String>> attributes = IntStream.range(0, 200).boxed()
			.collect(Collectors.toMap(n -> "my.module:Type" + n, n -> Set.of(TITLE)));
		IndexFilter filter = new IndexFilter(Set.of(), Map.of(), attributes, Set.of("Excluded:1"));

		assertEquals(Set.of("First:1"), found(words(0, 300), false, TWO, filter));
		assertEquals(Set.of("First:1"),
			found(words(0, 300), false, TWO, filter, filter.restrictedTo(Set.of("First:1"))));
	}

	/** As many words as fit are evaluated: the limit of the library is used, not a lower one. */
	public void testLimitIsUsed() throws IOException {
		put("Late:1", "about " + word(159));

		assertEquals(Set.of("Late:1"), found(words(0, 160), true, TWO, IndexFilter.NONE));
		assertEquals("The limit holds for the whole JVM and stays unchanged.", 1024,
			IndexSearcher.getMaxClauseCount());
	}

	/**
	 * A text of any structure is split into words in a time that grows with its length only: 100000 characters
	 * take some hundredths of a second. The limit is far above that, but far below a quadratic time.
	 */
	public void testLongTextIsSplitFast() {
		for (String unit : List.of("x", " ", "'", "1", "1'", "_", "l'", "l' ", "a'", "ab'", "O'Neill ", "x.", "\"",
			"\"a\" ", "e\u0301", "\u4E00", "\uD840\uDC00")) {
			String text = unit.repeat(100_000 / unit.length()) + "z";
			long start = System.nanoTime();
			QueryText.parse(text).splitWords();
			Apostrophes.withoutSplitOffLetters(text);
			long seconds = (System.nanoTime() - start) / 1_000_000_000;
			assertTrue("Repeated " + unit + ": " + seconds + " s", seconds < 10);
		}
	}

	/** A chain of any number of articles is dropped, one of other words is split into all of them. */
	public void testLongChainOfApostrophes() {
		int length = 50_000;
		assertEquals(List.of("avion"), split("l'".repeat(length) + "avion"));
		assertEquals(List.of("avion"), split("lorsqu\u2019".repeat(length) + "avion"));
		assertEquals(length + 1, split("a'".repeat(length) + "avion").size());
		assertEquals(length + 1, split("ab'".repeat(length) + "avion").size());
	}

	private static List<String> split(String text) {
		return QueryText.parse(text).splitWords().stream().map(QueryText.Word::text).toList();
	}

	/** A text with such a chain is indexed, found by its words and compared with others. */
	public void testChainOfApostrophesInIndex() throws IOException {
		String articles = "l'".repeat(20_000) + "avion";
		String letters = "a'".repeat(20_000) + "pump";
		put("Articles:1", articles);
		put("Letters:1", letters);

		assertEquals(Set.of("Articles:1"), found("avion", true, TWO, IndexFilter.NONE));
		assertEquals(Set.of("Articles:1"), found(articles, true, TWO, IndexFilter.NONE));
		assertEquals(Set.of("Letters:1"), found("pump", true, TWO, IndexFilter.NONE));
		assertEquals(Set.of("Letters:1"), found(letters, true, TWO, IndexFilter.NONE));
		assertEquals(Set.of("Letters:1"), _index.search(searcher -> objects(HybridSearch.search(searcher,
			request(HybridSearch.like(searcher, _index.analyzer(), List.of(letters)), IndexFilter.NONE)))));
	}

	/**
	 * The last word stands for the most frequent words it begins, not for the first ones in the alphabet;
	 * equally frequent ones are taken in the order of the alphabet.
	 */
	public void testLastWordBeginsMostFrequentWords() throws IOException {
		for (int n = 0; n < 60; n++) {
			put("Rare:" + n, "press" + letters(n) + "q");
		}
		for (int n = 0; n < 3; n++) {
			put("Frequent:" + n, "pressurex");
		}

		Set<String> expected = IntStream.range(0, 49).mapToObj(n -> "Rare:" + n).collect(Collectors.toSet());
		expected.addAll(Set.of("Frequent:0", "Frequent:1", "Frequent:2"));
		Query words =
			HybridSearch.words(_index.analyzer(), "press", false, WordWeights.DEFAULT, TWO, IndexFilter.NONE);
		HybridSearch.Request request =
			new HybridSearch.Request(words, null, IndexFilter.NONE, 200, 2_000, 4, Rrf.DEFAULT, 0f);
		assertEquals(expected, _index.search(searcher -> objects(HybridSearch.search(searcher, request))));
	}

	/** Characteristic words of long texts, also of a very long word. */
	public void testLikeLongTexts() throws IOException {
		put("First:1", words(0, 20));

		String text = words(0, 3000) + " " + "x".repeat(5000);
		assertEquals(Set.of("First:1"), _index.search(searcher -> objects(HybridSearch.search(searcher,
			request(HybridSearch.like(searcher, _index.analyzer(), List.of(text, words(0, 20))), IndexFilter.NONE)))));
	}

	private static String phrase(int from, int to) {
		return '"' + words(from, to) + '"';
	}

	private static String words(int from, int to) {
		return IntStream.range(from, to).mapToObj(TestLongQuery::word).collect(Collectors.joining(" "));
	}

	/** A word of its own for each number, without a common stem. */
	private static String word(int n) {
		return "word" + letters(n) + "x";
	}

	private static String letters(int n) {
		return "" + (char) ('a' + n / 676) + (char) ('a' + n / 26 % 26) + (char) ('a' + n % 26);
	}

	private static Map<String, List<String>> labels(String label) {
		return FIVE.all().stream().collect(Collectors.toMap(language -> language, language -> List.of(label)));
	}

	private void put(String object, String text) throws IOException {
		_index.replace(object, List.of(new ChunkDocument(object, TITLE, new Locator(0, 0, text.length(), 0),
			List.of(TYPE), Map.of(), Map.of(), Map.of(), 1, text, List.of(), null, null, null)));
		_index.refresh();
	}

	private Set<String> found(String text, boolean exact, Languages languages, IndexFilter filter)
			throws IOException {
		return found(text, exact, languages, filter, filter);
	}

	private Set<String> found(String text, boolean exact, Languages languages, IndexFilter filter,
			IndexFilter searched) throws IOException {
		Query words = HybridSearch.words(_index.analyzer(), text, exact, WordWeights.DEFAULT, languages,
			filter);
		return _index.search(searcher -> objects(HybridSearch.search(searcher, request(words, searched))));
	}

	private static HybridSearch.Request request(Query words, IndexFilter filter) {
		return new HybridSearch.Request(words, null, filter, 50, 2_000, 4, Rrf.DEFAULT, 0f);
	}

	private static Set<String> objects(HybridSearch.Result result) {
		return result.hits().stream().map(HybridSearch.ObjectHit::object).collect(Collectors.toSet());
	}

	private Set<String> covering(String text, boolean exact, Languages languages, IndexFilter filter)
			throws IOException {
		List<Query> clauses = new ArrayList<>(HybridSearch.wordClauses(_index.analyzer(), text, exact,
			WordWeights.DEFAULT, languages, filter));
		return _index.search(searcher -> AllWords.attributes(searcher, clauses, filter.toQuery())).keySet();
	}

	private List<Query> phraseClauses(String text) {
		return HybridSearch.phraseClauses(_index.analyzer(), text, true, WordWeights.DEFAULT, TWO, IndexFilter.NONE);
	}

}
