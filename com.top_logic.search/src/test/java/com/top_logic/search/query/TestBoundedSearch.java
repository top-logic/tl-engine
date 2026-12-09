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
import com.top_logic.model.TLObject;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.search.ObjectIds;
import com.top_logic.search.SearchIndex;
import com.top_logic.search.lucene.IndexFixture;
import com.top_logic.util.model.ModelService;

/**
 * A search is bounded by its cap of candidates, not by the data: it checks no more objects for 200
 * and for 2,000 objects the reader may not read.
 *
 * <p>
 * Project A holds N objects that contain the query word, project B holds 15. The reader may read
 * only the objects of project B.
 * </p>
 */
public class TestBoundedSearch extends BasicTestCase {

	private static final String UNSCOPED = """
		<index max-candidates="60"/>
		""";

	private static Person reader;

	/** What one search did. */
	private record Work(List<String> hits, boolean more, int resolved, int chunksRead) {
		// A plain carrier.
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (reader == null) {
			reader = TestPerson.createPerson("bounded-reader");
		}
	}

	/**
	 * The search checks hit by hit: it stays at or below its cap of candidates for both sizes, shows
	 * only what the reader may read, and says that there may be more.
	 */
	public void testUnscopedSearchStaysBelowItsCap() throws IOException {
		Data small = data(200);
		Work smallWork = search(UNSCOPED, small);
		Data large = data(2_000);
		Work largeWork = search(UNSCOPED, large);

		for (Work work : List.of(smallWork, largeWork)) {
			assertTrue("Resolved " + work.resolved(), work.resolved() <= 60);
			assertTrue(work.more());
		}
		assertTrue(small.b().containsAll(smallWork.hits()));
		assertTrue(large.b().containsAll(largeWork.hits()));
	}

	/** The objects of one size: the word, the readable objects and the ids of project B's statements. */
	private record Data(String word, List<TLObject> readable, List<String> b) {
		// A plain carrier.
	}

	private static int runs;

	private Data data(int n) {
		String word = "omicron" + (++runs) + "x" + n;
		return committed(() -> {
			TLObject a = create(PROJECT, Map.of("name", "A" + n));
			TLObject b = create(PROJECT, Map.of("name", "B" + n));
			for (int i = 0; i < n; i++) {
				create(STATEMENT, Map.of("text", "The " + word + " bearing note " + i + ".", "project", a));
			}
			List<TLObject> readable = new ArrayList<>(List.of(b));
			List<String> ids = new ArrayList<>();
			for (int i = 0; i < 15; i++) {
				TLObject statement = create(STATEMENT, Map.of("text", "A " + word + " bearing remark " + i + ".",
					"project", b));
				readable.add(statement);
				ids.add(ObjectIds.idOf(statement));
			}
			return new Data(word, readable, ids);
		});
	}

	private Work search(String config, Data data) throws IOException {
		Path dir = IndexFixture.tempDir("tl-search-bounded-search");
		SearchIndex index = SearchFixture.start(config, dir);
		try {
			AtomicInteger resolved = new AtomicInteger();
			index.searcher().setResolver((id, security) -> {
				resolved.incrementAndGet();
				return index.searcher().resolveChecked(id, security);
			});
			SearchFixture.Rights rights = new SearchFixture.Rights().read(data.readable());
			Hits hits = SearchFixture.asUser(reader,
				() -> index.search(SearchRequest.of(data.word()).withTypes(Set.of(STATEMENT)), rights));
			return new Work(SearchFixture.ids(hits), hits.moreAvailable(), resolved.get(),
				index.searcher().lastChunksRead());
		} finally {
			index.stop();
			IndexFixture.deleteRecursively(dir);
		}
	}

	/** The knowledge base with the test model and accounts. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(ServiceTestSetup.createSetup(
			new TestSuite(TestBoundedSearch.class), ModelService.Module.INSTANCE,
			SecurityConfigurationService.Module.INSTANCE));
	}

}
