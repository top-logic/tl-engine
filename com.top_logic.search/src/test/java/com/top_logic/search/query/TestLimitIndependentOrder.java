/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.query;

import static com.top_logic.search.config.IndexTestModel.*;

import java.nio.file.Path;
import java.util.ArrayList;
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
import com.top_logic.util.model.ModelService;

/**
 * The order of the hits does not depend on the limit: the first n hits are the same objects in the
 * same order for every limit of at least n and without a limit, also when many objects have many
 * chunks that hold the query word and one object holds it once in a short name.
 *
 * <p>
 * The fusion depth is small, so a search without a limit fuses in several rounds.
 * </p>
 */
public class TestLimitIndependentOrder extends BasicTestCase {

	private static final String CONFIG = """
		<index fusion-depth="4">
			<chunking max-chars="120" overlap-sentences="0"/>
		</index>
		""";

	/** A query word no other test uses. */
	private static final String WORD = "quarzolith";

	/** Objects with a long text whose every sentence holds the word. */
	private static final int PAGES = 24;

	/** Sentences of a long text. */
	private static final int SENTENCES = 16;

	private static Person reader;

	private static List<TLObject> pages;

	private static TLObject summit;

	private static List<TLObject> readable;

	private Path _dir;

	private SearchIndex _index;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (reader == null) {
			reader = TestPerson.createPerson("limit-order-reader");
			committed(() -> {
				TLObject project = create(PROJECT, Map.of("name", "Limit order"));
				List<TLObject> made = new ArrayList<>();
				for (int i = 0; i < PAGES; i++) {
					StringBuilder text = new StringBuilder();
					for (int n = 0; n < SENTENCES; n++) {
						text.append("Page ").append(i).append(" says ").append(WORD).append(' ').append(WORD)
							.append(" in sentence ").append(n).append(" of its long help text. ");
					}
					made.add(create(STATEMENT, Map.of("text", text.toString(), "project", project)));
				}
				pages = List.copyOf(made);
				summit = create(INDEXED_CHILD, Map.of("name", "The " + WORD + " summit 2027"));
				made.add(summit);
				made.add(project);
				readable = List.copyOf(made);
				return null;
			});
		}
		_dir = IndexFixture.tempDir("tl-search-limit-order");
		_index = SearchFixture.start(CONFIG, _dir);
	}

	@Override
	protected void tearDown() throws Exception {
		if (_index != null) {
			_index.stop();
			_index = null;
		}
		IndexFixture.deleteRecursively(_dir);
		super.tearDown();
	}

	/** By words, the search without a limit finds every page and the object with the short name. */
	public void testWordsWithoutLimitFindAll() {
		List<String> all = SearchFixture.ids(search(SearchMode.WORDS, SearchRequest.NO_LIMIT));
		assertTrue(all.toString(), all.contains(ObjectIds.idOf(summit)));
		for (TLObject page : pages) {
			assertTrue(all.toString(), all.contains(ObjectIds.idOf(page)));
		}
		assertEquals(PAGES + 1, all.size());
	}

	/** By words, every limit answers the beginning of the answer without a limit. */
	public void testWordsOrderIndependentOfLimit() {
		assertPrefixes(SearchMode.WORDS);
	}

	/** By words and meaning, every limit answers the beginning of the answer without a limit. */
	public void testHybridOrderIndependentOfLimit() {
		List<String> all = assertPrefixes(SearchMode.HYBRID);
		assertTrue(all.toString(), all.contains(ObjectIds.idOf(summit)));
	}

	/** By meaning, every limit answers the beginning of the answer without a limit. */
	public void testMeaningOrderIndependentOfLimit() {
		assertPrefixes(SearchMode.MEANING);
	}

	private List<String> assertPrefixes(SearchMode mode) {
		List<String> all = SearchFixture.ids(search(mode, SearchRequest.NO_LIMIT));
		assertTrue(all.toString(), all.size() > PAGES / 2);
		for (int limit = 1; limit <= all.size() + 1; limit++) {
			List<String> page = SearchFixture.ids(search(mode, limit));
			assertEquals("Limit " + limit + " in mode " + mode, all.subList(0, Math.min(limit, all.size())), page);
		}
		return all;
	}

	private Hits search(SearchMode mode, int limit) {
		SearchFixture.Rights rights = new SearchFixture.Rights().read(readable);
		return SearchFixture.asUser(reader, () -> _index.search(SearchRequest.of(WORD)
			.withTypes(Set.of(STATEMENT, INDEXED_CHILD)).withMode(mode).withLimit(limit), rights));
	}

	/** The knowledge base with the test model and accounts. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(ServiceTestSetup.createSetup(
			new TestSuite(TestLimitIndependentOrder.class), ModelService.Module.INSTANCE,
			SecurityConfigurationService.Module.INSTANCE, LabelProviderService.Module.INSTANCE));
	}

}
