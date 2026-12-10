/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.engine;

import static com.top_logic.search.config.IndexTestModel.*;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.base.services.SearchFactory;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.dsa.util.MimeTypes;
import com.top_logic.element.meta.query.FulltextFilter;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.searching.QueryConfig;
import com.top_logic.knowledge.searching.SearchResultSet;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.wrap.WebFolder;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.model.TLObject;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.search.SearchIndexService;
import com.top_logic.search.query.SearchFixture;
import com.top_logic.search.query.SearchRequest;
import com.top_logic.util.model.ModelService;

/**
 * The full-text filter of the search ({@link FulltextFilter}) and the search service
 * ({@link SearchFactory}) over the {@link IndexSearchEngine}.
 */
public class TestFulltextFilter extends BasicTestCase {

	/** A query word no other test uses. */
	private static final String WORD = "Kumquatfilter";

	/** More matching objects than one page of the index holds. */
	private static final int MATCHING = SearchRequest.MAX_LIMIT + 10;

	private static List<TLObject> matching;

	private static List<TLObject> others;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (matching == null) {
			committed(() -> {
				TLObject project = create(PROJECT, Map.of("name", "Full-text filter"));
				matching = new ArrayList<>();
				for (int i = 0; i < MATCHING; i++) {
					matching.add(create(STATEMENT, Map.of("text", "Note " + i + " on the " + WORD + ".",
						"project", project)));
				}
				others = new ArrayList<>();
				for (int i = 0; i < 5; i++) {
					others.add(create(STATEMENT, Map.of("text", "Note " + i + " on something else.",
						"project", project)));
				}
				return null;
			});
		}
		SearchFixture.await(SearchIndexService.getInstance().index());
	}

	/**
	 * The filter keeps every object of the list the text finds, more than one page of the index.
	 */
	public void testFilterKeepsEveryMatch() {
		assertEquals(Set.copyOf(matching), filter(anyWord(WORD, false)));
	}

	/**
	 * The negated filter keeps the objects the text does not find.
	 */
	public void testNegatedFilter() {
		assertEquals(Set.copyOf(others), filter(anyWord(WORD, true)));
	}

	/**
	 * With all words, an object must hold every word; with one of them, one word suffices.
	 */
	public void testAllWordsAndAnyWord() {
		Set<Object> all = new HashSet<>(matching);
		all.addAll(others);
		assertEquals(all, filter(anyWord("Kumquatfilter something", false)));
		assertEquals(Set.of(), filter(new FulltextFilter("Kumquatfilter something", FulltextFilter.MODE_AND,
			!FulltextFilter.EXACT_MATCH, false, true)));
		assertEquals(Set.copyOf(matching), filter(new FulltextFilter("Note Kumquatfilter", FulltextFilter.MODE_AND,
			!FulltextFilter.EXACT_MATCH, false, true)));
	}

	/**
	 * With all words, the words may occur in different attributes of an object.
	 */
	public void testAllWordsAcrossAttributes() {
		TLObject statement = committed(() -> create(STATEMENT,
			Map.of("title", "Kumquatfilter review", "text", "Signed by Zaunkönig.")));
		SearchFixture.await(SearchIndexService.getInstance().index());
		try {
			List<TLObject> candidates = new ArrayList<>(others);
			candidates.add(statement);
			FulltextFilter filter = new FulltextFilter("Kumquatfilter Zaunkönig", FulltextFilter.MODE_AND,
				FulltextFilter.EXACT_MATCH, false, true);
			assertEquals(Set.of(statement), SearchFixture.asUser(PersonManager.getManager().getRoot(),
				() -> new HashSet<Object>(filter.filter(candidates))));
		} finally {
			committed(() -> {
				statement.tDelete();
				return null;
			});
		}
	}

	/**
	 * A word that occurs only in a document of a folder counts for the object holding the folder;
	 * the negated filter removes that object.
	 */
	public void testDocumentCountsForFolderHolder() {
		TLObject dossier = committed(() -> {
			WebFolder folder =
				WebFolder.createFolder(PersistencyLayer.getKnowledgeBase(), "filter-files", "repository://");
			byte[] content = "The Kumquatdossier lists the large flying reptiles.".getBytes(StandardCharsets.UTF_8);
			folder.createOrUpdateDocument("reptiles.txt",
				BinaryDataFactory.createBinaryData(content, "text/plain", "reptiles.txt"));
			return create(DOSSIER, Map.of("name", "Dossier of the filter", "files", folder));
		});
		SearchFixture.await(SearchIndexService.getInstance().index());
		try {
			assertEquals(Set.of(dossier), filterWithDossier(dossier, new FulltextFilter("Kumquatdossier reptiles",
				FulltextFilter.MODE_AND, FulltextFilter.EXACT_MATCH, false, true)));
			assertEquals(Set.copyOf(others), filterWithDossier(dossier, new FulltextFilter("Kumquatdossier",
				!FulltextFilter.MODE_AND, !FulltextFilter.EXACT_MATCH, true, true)));
		} finally {
			committed(() -> {
				dossier.tDelete();
				return null;
			});
		}
	}

	private static Set<Object> filterWithDossier(TLObject dossier, FulltextFilter filter) {
		List<TLObject> candidates = new ArrayList<>(others);
		candidates.add(dossier);
		return SearchFixture.asUser(PersonManager.getManager().getRoot(),
			() -> new HashSet<Object>(filter.filter(candidates)));
	}

	/**
	 * Unless exact, the last word also finds a word it begins.
	 */
	public void testExactAndPrefix() {
		assertEquals(Set.copyOf(matching), filter(anyWord("Kumquatfil", false)));
		assertEquals(Set.of(), filter(new FulltextFilter("Kumquatfil", !FulltextFilter.MODE_AND,
			FulltextFilter.EXACT_MATCH, false, true)));
		assertEquals(Set.copyOf(matching), filter(new FulltextFilter(WORD, !FulltextFilter.MODE_AND,
			FulltextFilter.EXACT_MATCH, false, true)));
	}

	/**
	 * The options survive the value map a stored query is saved in.
	 */
	public void testValueMapRoundTrip() {
		FulltextFilter stored = new FulltextFilter("Note Kumquatfil", FulltextFilter.MODE_AND,
			FulltextFilter.EXACT_MATCH, false, true);
		FulltextFilter loaded = new FulltextFilter(stored.getValueMap());
		assertEquals("Note Kumquatfil", loaded.getPattern());
		assertTrue(loaded.getMode());
		assertTrue(loaded.getExactMatch());
		assertEquals(Set.of(), filter(loaded));
	}

	/**
	 * A limited search answers the best objects and tells that more are available; the next page
	 * excludes the objects read before.
	 */
	public void testPages() {
		QueryConfig query = new QueryConfig();
		query.setText(WORD);
		query.setLimit(10);
		SearchResultSet first = search(query);
		assertEquals(10, first.getResultObjects().size());
		assertTrue(first.isMoreAvailable());

		List<TLObject> read = objects(first);
		query.setExcluded(read);
		query.setLimit(MATCHING);
		SearchResultSet rest = search(query);
		Set<TLObject> all = new HashSet<>(read);
		all.addAll(objects(rest));
		assertEquals(SearchRequest.MAX_LIMIT + 10, all.size());
		assertEquals(Set.copyOf(matching), all);
	}

	private static FulltextFilter anyWord(String text, boolean negate) {
		return new FulltextFilter(text, !FulltextFilter.MODE_AND, !FulltextFilter.EXACT_MATCH, negate, true);
	}

	private static Set<Object> filter(FulltextFilter filter) {
		List<TLObject> candidates = new ArrayList<>(matching);
		candidates.addAll(others);
		return SearchFixture.asUser(PersonManager.getManager().getRoot(),
			() -> new HashSet<Object>(filter.filter(candidates)));
	}

	private static SearchResultSet search(QueryConfig query) {
		return SearchFixture.asUser(PersonManager.getManager().getRoot(),
			() -> SearchFactory.getSearchService().search(query));
	}

	private static List<TLObject> objects(SearchResultSet result) {
		List<TLObject> objects = new ArrayList<>();
		for (Object item : result.getResultObjects()) {
			objects.add(((KnowledgeItem) item).getWrapper());
		}
		return objects;
	}

	/** The knowledge base with the test model, accounts and the search service. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(SearchFixture.withEmptyServiceIndex(
			ServiceTestSetup.createSetup(new TestSuite(TestFulltextFilter.class), ModelService.Module.INSTANCE,
			SecurityConfigurationService.Module.INSTANCE, MimeTypes.Module.INSTANCE,
			SearchIndexService.Module.INSTANCE, SearchFactory.Module.INSTANCE)));
	}

}
