/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.query;

import static com.top_logic.search.config.IndexTestModel.*;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.model.TLObject;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.search.ObjectIds;
import com.top_logic.search.SearchIndex;
import com.top_logic.search.lucene.IndexFixture;
import com.top_logic.util.model.ModelService;

/**
 * A search text that is longer than the index can evaluate finds objects by its beginning, and requires
 * of them only the words and phrases it searches for.
 */
public class TestLongSearchText extends BasicTestCase {

	private static final String CONFIG = """
		<index/>
		""";

	private static Person reader;

	/** Holds the first word of the search texts. */
	private static TLObject first;

	/** Holds the first 550 words of the search texts. */
	private static TLObject most;

	/** Holds a word of 5000 characters. */
	private static TLObject longWord;

	/** Holds a word behind a long chain of articles with an apostrophe in its text, behind a short one in its title. */
	private static TLObject articles;

	private static List<TLObject> all;

	private Path _dir;

	private SearchIndex _index;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (reader == null) {
			reader = TestPerson.createPerson("long-text-reader");
			committed(() -> {
				first = create(STATEMENT, Map.of("title", "Item", "text", words(1)));
				most = create(STATEMENT, Map.of("title", "Item", "text", words(550)));
				longWord = create(STATEMENT, Map.of("title", "Item", "text", longWord()));
				articles = create(STATEMENT, Map.of("title", "l'".repeat(100) + "helicopter", "text", chain() + "avion"));
				return null;
			});
			all = List.of(first, most, longWord, articles);
		}
		_dir = IndexFixture.tempDir("tl-search-long-text");
		_index = SearchFixture.start(CONFIG, _dir);
	}

	@Override
	protected void tearDown() throws Exception {
		_index.stop();
		IndexFixture.deleteRecursively(_dir);
		super.tearDown();
	}

	/** One of the evaluated words suffices. */
	public void testAnyWord() {
		assertEquals(Set.of(id(first), id(most)),
			found(SearchRequest.of(words(600)).withMode(SearchMode.WORDS)));
		assertTrue(found(SearchRequest.of(words(600))).containsAll(Set.of(id(first), id(most))));
	}

	/** An object that lacks only words that are not evaluated holds all words. */
	public void testAllWords() {
		assertEquals(Set.of(id(most)),
			found(SearchRequest.of(words(600)).withMatch(WordMatch.ALL_WORDS)));
		assertEquals(Set.of(id(most)),
			found(SearchRequest.of(words(600)).withMatch(new WordMatch(true, true))));
	}

	/** The same with a restriction to an attribute. */
	public void testAttributes() {
		SearchRequest request = SearchRequest.of(words(600)).withMode(SearchMode.WORDS)
			.withAttributes(Map.of(STATEMENT, Set.of("text")));
		assertEquals(Set.of(id(first), id(most)), found(request));
		assertEquals(Set.of(id(most)), found(request.withMatch(WordMatch.ALL_WORDS)));
	}

	/** A phrase that is not evaluated is not required, one at the start of the text is. */
	public void testPhrase() {
		String phrase = "\"" + words(2) + "\"";
		assertEquals(Set.of(id(most)),
			found(SearchRequest.of(phrase + " " + words(600)).withMode(SearchMode.WORDS)));
		assertEquals(Set.of(id(first), id(most)),
			found(SearchRequest.of(words(600) + " \"no such phrase\"").withMode(SearchMode.WORDS)));
	}

	/** A very long word finds the text that holds it. */
	public void testLongWord() {
		for (WordMatch match : List.of(WordMatch.ANY_WORD, WordMatch.ALL_WORDS)) {
			assertEquals(Set.of(id(longWord)),
				found(SearchRequest.of(longWord()).withMode(SearchMode.WORDS).withMatch(match)));
		}
	}

	/** An object with a long chain of apostrophes is in the index and found by a text with such a chain. */
	public void testChainOfApostrophes() {
		for (String text : List.of("avion", chain() + "avion", "helicopter")) {
			assertEquals(Set.of(id(articles)), found(SearchRequest.of(text).withMode(SearchMode.WORDS)));
		}
	}

	private static String chain() {
		return "l'".repeat(20_000);
	}

	private static String longWord() {
		return "abcdefghij".repeat(500);
	}

	private static String words(int count) {
		return IntStream.range(0, count)
			.mapToObj(n -> "word" + (char) ('a' + n / 26) + (char) ('a' + n % 26) + "x")
			.collect(Collectors.joining(" "));
	}

	private Set<String> found(SearchRequest request) {
		SearchFixture.Rights rights = new SearchFixture.Rights().read(all);
		return Set.copyOf(SearchFixture.ids(
			SearchFixture.asUser(reader, () -> _index.search(request.withLimit(50), rights))));
	}

	private static String id(TLObject object) {
		return ObjectIds.idOf(object);
	}

	/** The knowledge base with the test model and accounts. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(ServiceTestSetup.createSetup(
			new TestSuite(TestLongSearchText.class), ModelService.Module.INSTANCE,
			SecurityConfigurationService.Module.INSTANCE, LabelProviderService.Module.INSTANCE));
	}

}
