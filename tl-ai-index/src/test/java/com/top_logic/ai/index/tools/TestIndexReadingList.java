/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.index.tools;

import static com.top_logic.search.config.IndexTestModel.*;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.core.citation.Finding;
import com.top_logic.ai.core.citation.ReadingList;
import com.top_logic.ai.core.citation.ReadingListBinding;
import com.top_logic.ai.tool.api.ReadSource;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.model.TLObject;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.search.ObjectIds;
import com.top_logic.search.SearchIndex;
import com.top_logic.search.lucene.IndexFixture;
import com.top_logic.search.query.SearchFixture;
import com.top_logic.search.query.SearchMode;
import com.top_logic.search.query.SearchRequest;
import com.top_logic.util.model.ModelService;

/**
 * The hits of a search land on the reading list of the run, with a text a quote can be checked
 * against.
 */
public class TestIndexReadingList extends BasicTestCase {

	private static final String CONFIG = """
		<index/>
		""";

	/** Each hit lands on the reading list with the text shown; a second chunk of it is kept as well. */
	public void testHitsAreOnTheReadingList() throws Exception {
		Person reader = TestPerson.createPerson("reading-list-user");
		TLObject[] made = committed(() -> {
			TLObject project = create(PROJECT, Map.of("name", "Reading list"));
			TLObject pump = create(STATEMENT, Map.of("title", "Sigma pump", "text",
				"The sigma pump needs a pressure relief valve.", "secret", "Tau budget of the sigma pump.",
				"project", project));
			return new TLObject[] { project, pump };
		});
		ReadingList list = new ReadingList();
		Path dir = IndexFixture.tempDir("tl-ai-index-reading-list");
		SearchIndex index = SearchFixture.start(CONFIG, dir);
		try {
			SearchFixture.Rights everything = new SearchFixture.Rights().read(List.of(made));
			SearchFixture.asUser(reader, () -> {
				try (ReadingListBinding.Binding binding = ReadingListBinding.bind(list)) {
					IndexReadingList.register(index.search(
						SearchRequest.of("sigma pressure relief valve").withMode(SearchMode.WORDS), everything));
					IndexReadingList.register(
						index.search(SearchRequest.of("tau budget").withMode(SearchMode.WORDS), everything));
				}
				return null;
			});
		} finally {
			index.stop();
			IndexFixture.deleteRecursively(dir);
		}

		ReadSource source = list.find(ObjectIds.idOf(made[1]));
		assertNotNull(source);
		assertTrue(source.text(), source.text().contains("The sigma pump needs a pressure relief valve."));
		assertTrue(source.text(), source.text().contains("Tau budget of the sigma pump."));
		assertTrue("A quote from a text shown passes the citation check.",
			Finding.occursIn(source.text(), "The sigma pump needs a pressure relief valve."));
		assertFalse(Finding.occursIn(source.text(), "The base plate is made of steel."));
	}

	/** Outside a run nothing is bound and the hits pass unchanged. */
	public void testNothingIsRecordedOutsideARun() throws Exception {
		Person reader = TestPerson.createPerson("reading-list-none");
		Path dir = IndexFixture.tempDir("tl-ai-index-reading-list");
		SearchIndex index = SearchFixture.start(CONFIG, dir);
		try {
			assertNull(ReadingListBinding.current());
			assertNotNull(SearchFixture.asUser(reader, () -> IndexReadingList.register(
				index.search(SearchRequest.of("sigma").withMode(SearchMode.WORDS), new SearchFixture.Rights()))));
		} finally {
			index.stop();
			IndexFixture.deleteRecursively(dir);
		}
	}

	/** The knowledge base with the test model and accounts. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(ServiceTestSetup.createSetup(
			new TestSuite(TestIndexReadingList.class), ModelService.Module.INSTANCE,
			SecurityConfigurationService.Module.INSTANCE, LabelProviderService.Module.INSTANCE));
	}

}
