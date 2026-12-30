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
import com.top_logic.search.lucene.QueryText;
import com.top_logic.util.model.ModelService;

/**
 * A {@link QueryText phrase} in double quotes finds only the objects holding its words one after
 * the other in this order, by words and by meaning; the words outside quotes keep their rules.
 */
public class TestPhraseSearch extends BasicTestCase {

	private static final String CONFIG = """
		<index/>
		""";

	private static Person reader;

	private static TLObject inOrder;

	private static TLObject reversed;

	private static TLObject longer;

	private static TLObject split;

	/** Texts with the French article before the last word, one per kind of apostrophe. */
	private static List<TLObject> schedules;

	/** A text with the words of {@link #schedules}, but another one between them. */
	private static TLObject otherSchedule;

	private static List<TLObject> all;

	private Path _dir;

	private SearchIndex _index;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (reader == null) {
			reader = TestPerson.createPerson("phrase-reader");
			committed(() -> {
				inOrder = create(STATEMENT, Map.of("title", "Kiwano Brombeere"));
				reversed = create(STATEMENT, Map.of("title", "Brombeere Kiwano"));
				longer = create(STATEMENT, Map.of("title", "Notes",
					"text", "The garden of the Kiwano Brombeere grows near the wall."));
				split = create(STATEMENT, Map.of("title", "Kiwano", "text", "Brombeere"));
				schedules = List.of(
					create(STATEMENT, Map.of("title", "voir l'échéancier")),
					create(STATEMENT, Map.of("title", "voir l\u2019échéancier")));
				otherSchedule = create(STATEMENT, Map.of("title", "voir votre échéancier"));
				return null;
			});
			all = List.of(inOrder, reversed, longer, split, schedules.get(0), schedules.get(1), otherSchedule);
		}
		_dir = IndexFixture.tempDir("tl-search-phrase");
		_index = SearchFixture.start(CONFIG, _dir);
	}

	@Override
	protected void tearDown() throws Exception {
		_index.stop();
		IndexFixture.deleteRecursively(_dir);
		super.tearDown();
	}

	/**
	 * The phrase finds the texts holding its words in this order, also inside a longer text, but
	 * not the reversed order and not the words in different attributes.
	 */
	public void testPhraseInOrder() {
		for (SearchMode mode : SearchMode.values()) {
			assertEquals(mode.name(), Set.of(id(inOrder), id(longer)),
				found(SearchRequest.of("\"Kiwano Brombeere\"").withMode(mode)));
		}
	}

	/**
	 * The reversed phrase finds only the reversed text.
	 */
	public void testReversedPhrase() {
		for (SearchMode mode : SearchMode.values()) {
			assertEquals(mode.name(), Set.of(id(reversed)),
				found(SearchRequest.of("\"Brombeere Kiwano\"").withMode(mode)));
		}
	}

	/**
	 * The words of a phrase match only as whole words: neither the end of one word and the
	 * beginning of the next nor the beginning of its last word matches.
	 */
	public void testPartialWordsDoNotMatch() {
		assertEquals(Set.of(), found(SearchRequest.of("\"wano Brom\"")));
		assertEquals(Set.of(), found(SearchRequest.of("\"Kiwano Brom\"")));
	}

	/**
	 * Requiring all words requires the phrase as well.
	 */
	public void testPhraseWithAllWords() {
		assertEquals(Set.of(id(longer)),
			found(SearchRequest.of("garden \"Kiwano Brombeere\"").withMatch(WordMatch.ALL_WORDS)));
		assertEquals(Set.of(id(inOrder), id(longer)),
			found(SearchRequest.of("\"Kiwano Brombeere\"").withMatch(WordMatch.ALL_WORDS)));
	}

	/**
	 * A word outside quotes does not widen a search beyond the objects holding the phrase.
	 */
	public void testWordBesidePhrase() {
		assertEquals(Set.of(id(inOrder), id(longer)),
			found(SearchRequest.of("Notes \"Kiwano Brombeere\"").withMode(SearchMode.WORDS)));
	}

	/**
	 * Without quotes, the words find every object holding one of them, in any order.
	 */
	public void testUnquotedUnchanged() {
		assertEquals(Set.of(id(inOrder), id(reversed), id(longer), id(split)),
			found(SearchRequest.of("Kiwano Brombeere").withMode(SearchMode.WORDS)));
		assertEquals(Set.of(id(inOrder), id(reversed), id(longer), id(split)),
			found(SearchRequest.of("Kiwano Bromb").withMode(SearchMode.WORDS)));
		assertEquals(Set.of(id(inOrder), id(reversed), id(longer), id(split)),
			found(SearchRequest.of("Brombeere Kiwano").withMatch(WordMatch.ALL_WORDS)));
	}

	/**
	 * A quote without a closing quote quotes nothing, so a text being typed searches its words.
	 */
	public void testUnclosedQuoteSearchesWords() {
		assertEquals(Set.of(id(inOrder), id(reversed), id(longer), id(split)),
			found(SearchRequest.of("\"Brombeere Kiw").withMatch(WordMatch.ALL_WORDS)));
	}

	/**
	 * A phrase finds its words with either apostrophe, and with and without the article.
	 */
	public void testPhraseWithApostrophe() {
		Set<String> expected = Set.of(id(schedules.get(0)), id(schedules.get(1)));
		for (String phrase : List.of("voir l'échéancier", "voir l\u2019échéancier", "voir échéancier")) {
			assertEquals(phrase, expected, found(SearchRequest.of('"' + phrase + '"')));
			assertEquals(phrase, expected,
				found(SearchRequest.of('"' + phrase + '"').withMatch(WordMatch.ALL_WORDS)));
		}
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
			new TestSuite(TestPhraseSearch.class), ModelService.Module.INSTANCE,
			SecurityConfigurationService.Module.INSTANCE, LabelProviderService.Module.INSTANCE));
	}

}
