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
import java.util.Random;
import java.util.Set;

import junit.framework.TestCase;

import org.apache.lucene.search.Query;

/**
 * Words and meaning in one query: each side finds what the other cannot, the filter applies to both,
 * and an object is replaced and deleted with all its chunks.
 */
public class TestHybridQuery extends TestCase {

	/** The filter attribute the objects are grouped by. */
	private static final String GROUP = "group";

	private static final int DIMENSIONS = 32;

	private Path _dir;

	private IndexGeneration _index;

	private float[] _query;

	private Random _random;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_dir = IndexFixture.tempDir("tl-search-hybrid");
		_index = IndexGeneration.open(_dir);
		_random = new Random(11);
		_query = Vectors.normalized(IndexFixture.gauss(_random, DIMENSIONS, 1));
		// 200 objects of filler in group A, far from the query and without its words.
		for (int i = 0; i < 200; i++) {
			put("Noise:" + i, "A", "The coffee machine on floor " + i + " is broken again.", away());
		}
	}

	@Override
	protected void tearDown() throws Exception {
		_index.close();
		IndexFixture.deleteRecursively(_dir);
		super.tearDown();
	}

	/**
	 * One object only the words find, one only the meaning finds: the fused page holds both.
	 */
	public void testBothSidesContribute() throws IOException {
		put("Words:1", "A", "Die Grundplatte ist aus Aluminium.", away());
		put("Meaning:1", "A", "Anodised base plate.", near(0.05));

		List<HybridSearch.ObjectHit> hits = search("Grundplatte", IndexFilter.NONE);

		HybridSearch.ObjectHit words = find(hits, "Words:1");
		HybridSearch.ObjectHit meaning = find(hits, "Meaning:1");
		assertNotNull("The word side finds the object with the word.", words);
		assertNotNull("The meaning side finds the object near the query.", meaning);
		assertTrue(words.wordRank() == 1 && words.meaningRank() != 1);
		assertTrue(meaning.meaningRank() == 1 && meaning.wordRank() == 0);
		assertTrue(meaning.cosine() > 0.9f);
		assertTrue("Both are on the first page.", hits.indexOf(words) < 10 && hits.indexOf(meaning) < 10);
	}

	/**
	 * The meaning side answers what is near the query, not the nearest of what is far: with a floor,
	 * the far filler is not found by meaning, and the search is done.
	 */
	public void testFarChunksAreNotFoundByMeaning() throws IOException {
		put("Meaning:1", "A", "Anodised base plate.", near(0.05));

		HybridSearch.Result open = meaningOnly(0f);
		HybridSearch.Result floored = meaningOnly(0.5f);

		assertTrue("Without a floor, the far filler fills the page.", open.hits().size() > 1);
		assertEquals(List.of("Meaning:1"), floored.hits().stream().map(HybridSearch.ObjectHit::object).toList());
		assertTrue("Nothing deeper is nearer, so the search is done.", floored.exhausted());
	}

	/**
	 * The near chunks are found among many equally far ones, wherever they are in the vector graph: with
	 * and without a filter, the search compares all vectors.
	 */
	public void testNearChunksAreFoundAmongEquallyFarOnes() throws IOException {
		int far = 900;
		int dimensions = 256;
		float[] query = new float[dimensions];
		query[0] = 1;
		IndexFilter filter = group(Set.of("A"));
		for (int seed = 0; seed < 10; seed++) {
			Path dir = IndexFixture.tempDir("tl-search-near");
			try (IndexGeneration index = IndexGeneration.open(dir)) {
				Random random = new Random(seed);
				int near = random.nextInt(far);
				for (int i = 0; i < far; i++) {
					index.replace("Far:" + i, List.of(IndexFixture.chunk("Far:" + i, 0, List.of(),
						Map.of(GROUP, List.of("A")), "far " + i, sparse(random, dimensions, 0))));
					if (i == near) {
						index.replace("Near:1", List.of(IndexFixture.chunk("Near:1", 0, List.of(),
							Map.of(GROUP, List.of("A")), "near", sparse(random, dimensions, 2))));
					}
				}
				index.refresh();
				for (IndexFilter restriction : List.of(filter, IndexFilter.NONE)) {
					HybridSearch.Result result = index.search(searcher -> HybridSearch.search(searcher,
						new HybridSearch.Request(null, query, restriction, 50, 2_000, 4, Rrf.DEFAULT, 0.1f)));
					assertEquals("Seed " + seed + ", filter " + restriction, List.of("Near:1"), objects(result.hits()));
					assertTrue("All vectors are compared, so the search is done.", result.exhausted());
				}
			} finally {
				IndexFixture.deleteRecursively(dir);
			}
		}
	}

	/** A normalized vector with a few components, and the given value in the first dimension. */
	private static float[] sparse(Random random, int dimensions, float first) {
		float[] result = new float[dimensions];
		for (int n = 0; n < 6; n++) {
			result[1 + random.nextInt(dimensions - 1)] += random.nextBoolean() ? 1 : -1;
		}
		result[1 + random.nextInt(dimensions - 1)] += 0.5f;
		result[0] = first;
		return Vectors.normalized(result);
	}

	/**
	 * A word the index keeps with its punctuation is found first as it is written, by its beginning and,
	 * where all words are required, as each of its parts; a part alone is found, too.
	 */
	public void testWordWithPunctuation() throws IOException {
		_index.replace("P:1", List.of(chunk("P:1", 0, "text", "Release 8.0.12 of the module")));
		_index.replace("P:2", List.of(chunk("P:2", 0, "text", "See quarterly.report for foo_bar")));
		_index.replace("P:3", List.of(chunk("P:3", 0, "text", "The quarterly result")));
		_index.refresh();

		assertEquals("P:1", objects(words("8.0.12", true)).get(0));
		assertEquals("P:1", objects(words("8.0.1", false)).get(0));
		assertEquals(List.of("P:2"), objects(words("foo_bar", true)));
		assertEquals(Set.of("P:2", "P:3"), Set.copyOf(objects(words("quarterly.report", true))));
		assertEquals(Set.of("P:1"), covering("module 8.0.12", true).keySet());
	}

	/**
	 * A word is found with and without the article an apostrophe joins to it, whichever form the text
	 * and the query have and whichever apostrophe they use.
	 */
	public void testArticleWithApostrophe() throws IOException {
		putTexts("voir l'échéancier", "un échéancier", "voir l\u2019échéancier", "une pénalité", "l'avion",
			"dell'acqua");
		Set<String> schedules = Set.of("T:0", "T:1", "T:2");

		assertEquals(List.of("T:3"), objects(words("pénalité", true)));
		for (String query : List.of("échéancier", "l'échéancier", "l\u2019échéancier", "L'ÉCHÉANCIER", "d'échéancier")) {
			assertEquals(query, schedules, Set.copyOf(objects(words(query, true))));
			assertEquals(query, schedules, covering(query, true).keySet());
		}
		assertEquals(List.of("T:5"), objects(words("acqua", true)));
		assertEquals(List.of("T:5"), objects(words("dell\u2019acqua", true)));
	}

	/** While typing, the article changes nothing, neither alone nor before the beginning of a word. */
	public void testArticleWhileTyping() throws IOException {
		putTexts("voir l'échéancier", "voir échéancier", "l'avion");

		for (String query : List.of("voir", "voir l'", "voir l'é", "voir l'éch", "voir l\u2019échéancier")) {
			assertEquals(query, Set.of("T:0", "T:1"), covering(query, false).keySet());
		}
		assertEquals(Set.of("T:0", "T:1"), Set.copyOf(objects(words("l'éch", false))));
		assertEquals(List.of(), objects(words("l'éch", true)));
	}

	/** The words an apostrophe separates are found together and alone, a possessive form by its word. */
	public void testOtherApostrophes() throws IOException {
		putTexts("Mr. O'Neill", "Mr. O\u2019Neill", "the company's report", "the company report", "1'000 parts",
			"1\u2019000 parts", "geht's gut");

		assertEquals(Set.of("T:0", "T:1"), Set.copyOf(objects(words("Neill", true))));
		for (String query : List.of("O'Neill", "O\u2019Neill")) {
			assertEquals(query, Set.of("T:0", "T:1"), covering(query, true).keySet());
		}
		for (String query : List.of("company", "company's", "company\u2019s", "\"company's report\"")) {
			assertEquals(query, Set.of("T:2", "T:3"), Set.copyOf(objects(words(query, true))));
		}
		for (String query : List.of("1'000", "1\u2019000")) {
			assertEquals(query, Set.of("T:4", "T:5"), covering(query, true).keySet());
		}
		for (String query : List.of("geht", "geht's", "geht\u2019s")) {
			assertEquals(query, List.of("T:6"), objects(words(query, true)));
		}
	}

	/**
	 * Where one word suffices, a single letter an apostrophe splits off a longer part finds no text on
	 * its own, neither exactly nor as the beginning of a word.
	 */
	public void testSplitOffLetterFindsNothingAlone() throws IOException {
		putTexts("Mr. O'Neill", "Mr. Neill", "Mr. O'Brien", "I don't", "I can't", "a t junction", "rock'n'roll", "n values",
			"tea room", "don");

		for (boolean exact : new boolean[] { true, false }) {
			assertEquals(Set.of("T:0", "T:1"), Set.copyOf(objects(words("O'Neill", exact))));
			assertEquals(Set.of("T:3", "T:9"), Set.copyOf(objects(words("don't", exact))));
			assertEquals(Set.of("T:3", "T:9"), Set.copyOf(objects(words("don\u2019t", exact))));
			assertEquals(List.of("T:6"), objects(words("rock'n'roll", exact)));
			assertEquals(Set.of("T:0", "T:1", "T:3", "T:9"), Set.copyOf(objects(words("O'Neill don't", exact))));
		}
		assertEquals(Set.of("T:0", "T:1"), Set.copyOf(objects(words("O'Nei", false))));

		assertEquals("The letter raises the rank.", "T:0", objects(words("O'Neill", true)).get(0));
		assertEquals("The letter raises the rank.", "T:3", objects(words("don't", true)).get(0));
	}

	/** All words still require the letter an apostrophe splits off. */
	public void testAllWordsRequiresSplitOffLetter() throws IOException {
		putTexts("Mr. O'Neill", "Mr. Neill", "Mr. O'Brien", "I don't", "don");

		assertEquals(Set.of("T:0"), covering("O'Neill", true).keySet());
		assertEquals(Set.of("T:3"), covering("don't", true).keySet());
	}

	/** A letter finds texts where it is a word of its own or where there is nothing else to search. */
	public void testSingleLetterStillFinds() throws IOException {
		putTexts("Mr. O'Brien", "x'y", "vitamin k", "that'd");

		assertEquals(Set.of("T:0"), Set.copyOf(objects(words("O Neill", true))));
		assertEquals(Set.of("T:2"), Set.copyOf(objects(words("k", true))));
		assertEquals(Set.of("T:0", "T:1"), Set.copyOf(objects(words("O'x", true))));
		assertEquals("The longer part is a stop word.", Set.of("T:3"), Set.copyOf(objects(words("that'd", true))));
	}

	/** The meaning side finds a text by its vector alone; the split off letter gives it no word rank. */
	public void testSplitOffLetterInHybridSearch() throws IOException {
		put("Name:1", "A", "Mr. O'Neill", away());
		put("Near:1", "A", "Mr. O'Brien", near(0.05));

		List<HybridSearch.ObjectHit> hits = search("O'Neill", IndexFilter.NONE);

		assertEquals(1, find(hits, "Name:1").wordRank());
		assertEquals(1, find(hits, "Near:1").meaningRank());
		assertEquals(0, find(hits, "Near:1").wordRank());
	}

	/** A split off letter does not make two texts similar. */
	public void testLikeQueryIgnoresSplitOffLetter() throws IOException {
		putTexts("Mr. O'Neill", "Neill", "O'Brien", "can't");
		List<HybridSearch.ObjectHit> hits = _index.search(searcher -> HybridSearch.search(searcher,
			new HybridSearch.Request(HybridSearch.like(searcher, _index.analyzer(), List.of("O'Neill don't")), null,
				IndexFilter.NONE, 10, 2_000, 4, Rrf.DEFAULT, 0f)).hits());
		assertEquals(Set.of("T:0", "T:1"), Set.copyOf(objects(hits)));
	}

	/** A text with an article is like one with the same word without it. */
	public void testLikeQueryWithArticle() throws IOException {
		putTexts("l'échéancier", "un échéancier", "l'avion");
		List<HybridSearch.ObjectHit> hits = _index.search(searcher -> HybridSearch.search(searcher,
			new HybridSearch.Request(HybridSearch.like(searcher, _index.analyzer(), List.of("d\u2019échéancier")), null,
				IndexFilter.NONE, 10, 2_000, 4, Rrf.DEFAULT, 0f)).hits());
		assertEquals(Set.of("T:0", "T:1"), Set.copyOf(objects(hits)));
	}

	/** Adds one object <code>T:n</code> per text. */
	private void putTexts(String... texts) throws IOException {
		for (int n = 0; n < texts.length; n++) {
			_index.replace("T:" + n, List.of(chunk("T:" + n, 0, "text", texts[n])));
		}
		_index.refresh();
	}

	/**
	 * An object both sides find ranks above objects only one side finds.
	 */
	public void testAgreementRanksFirst() throws IOException {
		put("Words:1", "A", "Grundplatte aus Stahl.", away());
		put("Both:1", "A", "Grundplatte, eloxiert.", near(0.1));

		List<HybridSearch.ObjectHit> hits = search("Grundplatte", IndexFilter.NONE);

		assertEquals("Both:1", hits.get(0).object());
	}

	/**
	 * The filter applies inside both sides: an object of another group is found by neither, however
	 * well it matches.
	 */
	public void testFilterAppliesToBothSides() throws IOException {
		put("Mine:1", "A", "Grundplatte.", near(0.3));
		put("Other:1", "B", "Grundplatte Grundplatte.", near(0.01));
		put("Other:2", "B", "Something else.", near(0.01));

		List<HybridSearch.ObjectHit> unfiltered = search("Grundplatte", IndexFilter.NONE);
		assertNotNull(find(unfiltered, "Other:1"));
		assertNotNull(find(unfiltered, "Other:2"));

		List<HybridSearch.ObjectHit> filtered = search("Grundplatte", group(Set.of("A")));
		assertNull(find(filtered, "Other:1"));
		assertNull(find(filtered, "Other:2"));
		assertEquals("Mine:1", filtered.get(0).object());

		assertTrue("A filter without a value finds nothing.", search("Grundplatte", group(Set.of())).isEmpty());
	}

	/**
	 * A plural finds its singular through the English field, a German inflection through the German
	 * field.
	 */
	public void testBothLanguagesAreAnalysed() throws IOException {
		put("English:1", "A", "The quality of the welds is checked.", away());
		put("German:1", "A", "Die Lieferzeit beträgt zwölf Wochen.", away());

		assertEquals("English:1", search("qualities", IndexFilter.NONE, null).get(0).object());
		assertEquals("German:1", search("Lieferzeiten", IndexFilter.NONE, null).get(0).object());
	}

	/**
	 * A text that shares only a function word with the query is not found by words, whichever
	 * language the function word is of: every text is in the German and in the English field.
	 */
	public void testStopWordsOfBothLanguagesFindNothing() throws IOException {
		put("English:1", "A", "Bikes are rented at the station.", away());
		put("German:1", "A", "Die Lieferzeit beträgt zwölf Wochen.", away());

		assertTrue(search("When does the canteen close at lunchtime?", IndexFilter.NONE, null).isEmpty());
		assertTrue(search("Wo ist die Messe?", IndexFilter.NONE, null).isEmpty());
	}

	/** The last word of the query finds a word it begins. */
	public void testLastWordFindsByItsBeginning() throws IOException {
		putTickets();

		List<String> found = objects(search("Tick", IndexFilter.NONE, null));
		assertTrue(found.toString(), found.contains("Ticket:1"));
		assertTrue(found.toString(), found.contains("System:1"));
	}

	/** A text with the whole word ranks before a text with a longer word it begins. */
	public void testWholeWordRanksBeforeLongerWord() throws IOException {
		putTickets();

		List<String> found = objects(search("Ticket", IndexFilter.NONE, null));
		assertTrue(found.toString(), found.indexOf("Ticket:1") >= 0);
		assertTrue(found.toString(), found.indexOf("Ticket:1") < found.indexOf("System:1"));
	}

	/** Only the beginning of a word is a prefix: the middle of a word finds nothing. */
	public void testMiddleOfAWordFindsNothing() throws IOException {
		putTickets();

		assertEquals(List.of(), objects(search("icket", IndexFilter.NONE, null)));
	}

	/** A word before the last one matches only as a whole word. */
	public void testEarlierWordMatchesOnlyWhole() throws IOException {
		putTickets();

		assertEquals(List.of(), objects(search("Tick Quorx", IndexFilter.NONE, null)));
		assertEquals(List.of("Ticket:1"), objects(search("Ticket Quorx", IndexFilter.NONE, null)));
	}

	/** With all words, an object holding only one of two words is not found. */
	public void testAllWordsRequiresEveryWord() throws IOException {
		putTickets();

		assertEquals(Set.of("Ticket:1", "System:1"), Set.copyOf(objects(words("Ticket mail", false))));
		assertEquals(Set.of(), covering("Ticket mail", false).keySet());
		assertEquals(Set.of("System:1"), covering("Ticketsystem mail", false).keySet());
	}

	/** With all words, the last word still matches as the beginning of a word unless exact. */
	public void testAllWordsLastWordAsBeginning() throws IOException {
		putTickets();

		assertEquals(Set.of("System:1"), covering("mail Ticketsys", false).keySet());
		assertEquals(Set.of(), covering("mail Ticketsys", true).keySet());
	}

	/**
	 * All words count across the chunks of an object, and the attributes holding each word are
	 * reported.
	 */
	public void testAllWordsAcrossChunks() throws IOException {
		putTickets();
		_index.replace("Order:1", List.of(
			chunk("Order:1", 0, "title", "Quorx delivery"),
			chunk("Order:1", 1, "text", "Arrives by mail.")));
		_index.refresh();

		Map<String, List<Set<String>>> covered = covering("Quorx mail", false);
		assertEquals(Set.of("Order:1"), covered.keySet());
		assertEquals(Set.of(Set.of("title"), Set.of("text")), Set.copyOf(covered.get("Order:1")));
	}

	/** An exact match does not find a longer word by its beginning. */
	public void testExactFindsOnlyWholeWords() throws IOException {
		putTickets();

		assertEquals(List.of(), objects(words("Tick", true)));
		assertEquals(List.of("Ticket:1"), objects(words("Ticket", true)));
	}

	private void putTickets() throws IOException {
		put("Ticket:1", "A", "Each Ticket is answered within a day.", away());
		put("System:1", "A", "The Ticketsystem sends a mail.", away());
	}

	private static List<String> objects(List<HybridSearch.ObjectHit> hits) {
		return hits.stream().map(HybridSearch.ObjectHit::object).toList();
	}

	/**
	 * A replace exchanges all chunks of an object, a delete removes all of them, and the best chunk
	 * of a hit carries its locator.
	 */
	public void testReplaceAndDeleteWholeObjects() throws IOException {
		_index.replace("Doc:1", List.of(
			IndexFixture.chunk("Doc:1", 0, List.of(), Map.of(GROUP, List.of("A")), "first page about pumps", away()),
			IndexFixture.chunk("Doc:1", 1, List.of(), Map.of(GROUP, List.of("A")), "second page about valves", away())));
		_index.refresh();
		assertEquals(2, _index.chunksOf("Doc:1").size());
		HybridSearch.ObjectHit valves = search("valves", IndexFilter.NONE, null).get(0);
		assertEquals(1, valves.chunk().locator().chunk());
		assertEquals("Doc:1#text#1", valves.chunk().chunkId());

		_index.replace("Doc:1",
			List.of(IndexFixture.chunk("Doc:1", 0, List.of(), Map.of(GROUP, List.of("A")), "only compressors", away())));
		_index.refresh();
		assertEquals(1, _index.chunksOf("Doc:1").size());
		assertTrue(search("valves", IndexFilter.NONE, null).isEmpty());

		_index.delete("Doc:1");
		_index.refresh();
		assertTrue(_index.chunksOf("Doc:1").isEmpty());
		assertTrue(search("compressors", IndexFilter.NONE, null).isEmpty());
	}

	/**
	 * "Like these texts" finds the object with the same characteristic words and leaves out an
	 * excluded one.
	 */
	public void testLikeQuery() throws IOException {
		put("Seed:1", "A", "Hydraulic pump with pressure relief valve.", away());
		put("Twin:1", "A", "A hydraulic pump needs a relief valve for the pressure.", away());
		List<HybridSearch.ObjectHit> hits = _index.search(searcher -> {
			Query like = HybridSearch.like(searcher, _index.analyzer(),
				List.of("Hydraulic pump with pressure relief valve."));
			return HybridSearch.search(searcher, new HybridSearch.Request(like, null,
				IndexFilter.NONE.excluding(Set.of("Seed:1")), 10, 2_000, 4, Rrf.DEFAULT, 0f)).hits();
		});
		assertEquals("Twin:1", hits.get(0).object());
		assertNull(find(hits, "Seed:1"));
	}

	private static IndexFilter group(Set<String> groups) {
		return new IndexFilter(Set.of(), Map.of(GROUP, groups), Set.of());
	}

	private void put(String object, String group, String text, float[] vector) throws IOException {
		_index.replace(object, List.of(IndexFixture.chunk(object, 0, List.of(), Map.of(GROUP, List.of(group)), text,
			vector)));
		_index.refresh();
	}

	private List<HybridSearch.ObjectHit> search(String words, IndexFilter filter) throws IOException {
		return search(words, filter, _query);
	}

	private List<HybridSearch.ObjectHit> search(String words, IndexFilter filter, float[] vector) throws IOException {
		return _index.search(searcher -> new ArrayList<>(HybridSearch.search(searcher, new HybridSearch.Request(
			HybridSearch.words(_index.analyzer(), words), vector, filter, 50, 2_000, 4, Rrf.DEFAULT, 0f)).hits()));
	}

	private List<HybridSearch.ObjectHit> words(String words, boolean exact) throws IOException {
		return _index.search(searcher -> new ArrayList<>(HybridSearch.search(searcher, new HybridSearch.Request(
			HybridSearch.words(_index.analyzer(), words, exact), null, IndexFilter.NONE, 50, 2_000, 4,
			Rrf.DEFAULT, 0f)).hits()));
	}

	private Map<String, List<Set<String>>> covering(String words, boolean exact) throws IOException {
		return _index.search(searcher -> AllWords.attributes(searcher,
			HybridSearch.wordClauses(_index.analyzer(), words, exact), null));
	}

	private static ChunkDocument chunk(String object, int number, String attribute, String text) {
		return new ChunkDocument(object, attribute, new Locator(number, 0, text.length(), 0), List.of(), Map.of(), Map.of(),
			Map.of(), 1,
			text, List.of(), null, null, null);
	}

	private HybridSearch.Result meaningOnly(float minSimilarity) throws IOException {
		return _index.search(searcher -> HybridSearch.search(searcher,
			new HybridSearch.Request(null, _query, IndexFilter.NONE, 50, 2_000, 4, Rrf.DEFAULT, minSimilarity)));
	}

	/** A vector close to the query: the smaller the noise, the closer. */
	private float[] near(double noise) {
		return IndexFixture.plus(_query, IndexFixture.gauss(_random, DIMENSIONS, noise));
	}

	/** A vector pointing away from the query. */
	private float[] away() {
		float[] opposite = new float[DIMENSIONS];
		for (int i = 0; i < DIMENSIONS; i++) {
			opposite[i] = -_query[i];
		}
		return IndexFixture.plus(opposite, IndexFixture.gauss(_random, DIMENSIONS, 0.2));
	}

	private static HybridSearch.ObjectHit find(List<HybridSearch.ObjectHit> hits, String object) {
		for (HybridSearch.ObjectHit hit : hits) {
			if (hit.object().equals(object)) {
				return hit;
			}
		}
		return null;
	}

}
