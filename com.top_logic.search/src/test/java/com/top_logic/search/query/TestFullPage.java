/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.query;

import static com.top_logic.search.config.IndexTestModel.*;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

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
 * A page is full whenever the reader may read enough hits, however far back they rank: the search
 * goes on behind {@code max-candidates} until the page is full or the index has nothing more.
 *
 * <p>
 * Each case has {@link #FRONT} statements with a short text that rank first and that the reader may
 * not read, and a few statements behind them whose long text ranks them strictly lower (the word
 * search weighs a word in a long text less). The search runs on words only, so the order does not
 * depend on vectors.
 * </p>
 */
public class TestFullPage extends BasicTestCase {

	private static final int MAX_CANDIDATES = 60;

	private static final String CONFIG = "<index max-candidates=\"" + MAX_CANDIDATES + "\"/>";

	/** Statements in front, more than five rounds of {@link #MAX_CANDIDATES}. */
	private static final int FRONT = 320;

	private static final int LIMIT = 5;

	/** Words that make a text long, none of them the query word. */
	private static final String FILLER =
		" alpha beta gamma delta epsilon zeta eta theta iota kappa lambda mu nu xi pi rho sigma tau"
			+ " upsilon phi chi psi omega";

	private static Person reader;

	private static int runs;

	private Path _dir;

	private SearchIndex _index;

	/** How often the search resolved an object to check it. */
	private AtomicInteger _resolved;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (reader == null) {
			reader = TestPerson.createPerson("full-page-reader");
		}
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

	/**
	 * Of several hundred matching objects the reader may read only the last-ranked one: the page holds
	 * exactly this object, every object was checked once, and the index was read deeper than one
	 * round.
	 */
	public void testOnlyTheLastRankedIsReadable() throws IOException {
		Data data = data(1);
		Hits hits = search(data, data.back());

		assertEquals(ids(data.back()), SearchFixture.ids(hits));
		assertFalse(hits.moreAvailable());
		assertEquals(FRONT + 1, _resolved.get());
		assertTrue("Read " + _index.searcher().lastChunksRead(),
			_index.searcher().lastChunksRead() > MAX_CANDIDATES);
	}

	/**
	 * The reader may read one object more than a page holds, all far back: the page is full and says
	 * that there is more.
	 */
	public void testPageOfFarBackHitsIsFull() throws IOException {
		Data data = data(LIMIT + 1);
		Hits hits = search(data, data.back());

		List<String> found = SearchFixture.ids(hits);
		assertEquals(found.toString(), LIMIT, found.size());
		assertTrue(found.toString(), new HashSet<>(ids(data.back())).containsAll(found));
		assertTrue(hits.moreAvailable());
	}

	/**
	 * A reader without any read right gets an empty page: the search checks every matching object
	 * once and ends.
	 */
	public void testReaderWithoutRightsGetsAnEmptyPage() throws IOException {
		Data data = data(LIMIT + 1);
		Hits hits = search(data, List.of());

		assertEquals(List.of(), hits.hits());
		assertFalse(hits.moreAvailable());
		assertEquals(FRONT + LIMIT + 1, _resolved.get());
	}

	/** The objects of one case: its query word and the statements behind the front. */
	private record Data(String word, List<TLObject> back) {
		// A plain carrier.
	}

	private static Data data(int backCount) {
		String word = "omicron" + (++runs) + "page";
		return committed(() -> {
			TLObject project = create(PROJECT, Map.of("name", "Full page " + runs));
			for (int i = 0; i < FRONT; i++) {
				create(STATEMENT, Map.of("text", "The " + word + " note.", "project", project));
			}
			List<TLObject> back = new ArrayList<>();
			for (int i = 0; i < backCount; i++) {
				back.add(create(STATEMENT,
					Map.of("text", "A " + word + " remark" + FILLER + FILLER + ".", "project", project)));
			}
			return new Data(word, back);
		});
	}

	private Hits search(Data data, List<TLObject> readable) throws IOException {
		_dir = IndexFixture.tempDir("tl-search-full-page");
		_index = SearchFixture.start(CONFIG, _dir);
		_resolved = new AtomicInteger();
		IndexSearch searcher = _index.searcher();
		searcher.setResolver((id, security) -> {
			_resolved.incrementAndGet();
			return searcher.resolveChecked(id, security);
		});
		SearchFixture.Rights rights = new SearchFixture.Rights().read(readable);
		return SearchFixture.asUser(reader, () -> _index.search(SearchRequest.of(data.word())
			.withTypes(Set.of(STATEMENT)).withMode(SearchMode.WORDS).withLimit(LIMIT), rights));
	}

	private static List<String> ids(List<TLObject> objects) {
		return objects.stream().map(ObjectIds::idOf).toList();
	}

	/** The knowledge base with the test model and accounts. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(ServiceTestSetup.createSetup(
			new TestSuite(TestFullPage.class), ModelService.Module.INSTANCE,
			SecurityConfigurationService.Module.INSTANCE, LabelProviderService.Module.INSTANCE));
	}

}
