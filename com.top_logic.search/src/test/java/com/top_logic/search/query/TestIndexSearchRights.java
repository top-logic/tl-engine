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

import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.model.TLObject;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.search.ObjectIds;
import com.top_logic.search.SearchIndex;
import com.top_logic.search.lucene.IndexFixture;
import com.top_logic.util.model.ModelService;

/**
 * What a search shows is what the reader may read: only readable objects, no chunk of an attribute
 * the reader may not read, and no search in a system context.
 */
public class TestIndexSearchRights extends BasicTestCase {

	private static final String CONFIG = """
		<index/>
		""";

	private static Person alice;

	private static Person bob;

	private static TLObject aliceProject;

	private static TLObject bobProject;

	private static TLObject shared;

	private static TLObject alicePump;

	private static TLObject aliceTwin;

	private static TLObject bobPump;

	private static TLObject sharedPump;

	private static List<TLObject> all;

	private Path _dir;

	private SearchIndex _index;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (alice == null) {
			alice = TestPerson.createPerson("rights-alice");
			bob = TestPerson.createPerson("rights-bob");
			committed(() -> {
				aliceProject = create(PROJECT, Map.of("name", "rights-alice"));
				bobProject = create(PROJECT, Map.of("name", "rights-bob"));
				shared = create(PROJECT, Map.of("name", "shared"));
				alicePump = create(STATEMENT, Map.of("title", "Rho pump", "text",
					"The rho pump needs a pressure relief valve.", "secret", "Omega budget of the rho pump.",
					"project", aliceProject));
				aliceTwin = create(STATEMENT, Map.of("title", "Rho pump", "text",
					"The rho pump needs a pressure relief valve, or it fails.", "project", aliceProject));
				bobPump = create(STATEMENT, Map.of("text", "The rho pump of bob needs a pressure relief valve.",
					"project", bobProject));
				sharedPump = create(STATEMENT, Map.of("text", "Shared rho pump notes.", "project", shared));
				return null;
			});
			all = List.of(aliceProject, bobProject, shared, alicePump, aliceTwin, bobPump, sharedPump);
		}
		_dir = IndexFixture.tempDir("tl-search-rights");
		_index = SearchFixture.start(CONFIG, _dir);
	}

	@Override
	protected void tearDown() throws Exception {
		_index.stop();
		IndexFixture.deleteRecursively(_dir);
		super.tearDown();
	}

	/** A query without a word finds nothing, by meaning neither. */
	public void testBlankQueryFindsNothing() {
		Hits hits = SearchFixture.asUser(alice,
			() -> _index.search(SearchRequest.of("  ").withMode(SearchMode.MEANING), new SearchFixture.Rights().read(all)));
		assertEquals(List.of(), hits.hits());
		assertEquals("The query has no word to search for.", hits.notice());
	}

	/** An object the reader may not read is no hit, whatever of its text matches. */
	public void testUnreadableObjectIsNoHit() {
		SearchFixture.Rights withoutPump =
			new SearchFixture.Rights().read(List.of(aliceProject, shared, aliceTwin, sharedPump));
		List<String> hits = SearchFixture.ids(SearchFixture.asUser(alice,
			() -> _index.search(SearchRequest.of("rho pump pressure relief valve"), withoutPump)));
		assertFalse(hits.contains(id(alicePump)));
		assertTrue(hits.contains(id(aliceTwin)));
	}

	/**
	 * A chunk of an attribute the reader may not read is never shown: the object found only by its
	 * secret is no hit, while its readable text still finds it.
	 */
	public void testHiddenAttributeIsNotShown() {
		SearchFixture.Rights noSecret = new SearchFixture.Rights().read(all).hide("secret");
		SearchFixture.Rights withSecret = new SearchFixture.Rights().read(all);

		Hits hidden = SearchFixture.asUser(alice, () -> _index.search(SearchRequest.of("omega budget"), noSecret));
		for (Hit hit : hidden.hits()) {
			assertFalse("The secret is never shown: " + hit.text(), hit.text().contains("Omega"));
		}
		Hits shown = SearchFixture.asUser(alice, () -> _index.search(SearchRequest.of("omega budget"), withSecret));
		assertEquals(id(alicePump), shown.hits().get(0).id());
		assertEquals("secret", shown.hits().get(0).part());

		Hits byText = SearchFixture.asUser(alice,
			() -> _index.search(SearchRequest.of("pressure relief valve").withMode(SearchMode.WORDS), noSecret));
		assertTrue(SearchFixture.ids(byText).contains(id(alicePump)));
	}

	/**
	 * The text of an attribute is shown only to a reader of this attribute: without the right to
	 * read the title no hit comes from it, with the right the title finds its object.
	 */
	public void testTextNeedsItsAttribute() {
		SearchFixture.Rights noTitle = new SearchFixture.Rights().read(all).hide("title");
		Hits hidden = SearchFixture.asUser(alice,
			() -> _index.search(SearchRequest.of("Rho pump").withMode(SearchMode.WORDS), noTitle));
		for (Hit hit : hidden.hits()) {
			assertFalse(hit.part().equals("title"));
		}
		Hits shown = SearchFixture.asUser(alice, () -> _index.search(
			SearchRequest.of("Rho pump").withMode(SearchMode.WORDS), new SearchFixture.Rights().read(all)));
		boolean byTitle = false;
		for (Hit hit : shown.hits()) {
			byTitle |= hit.id().equals(id(alicePump)) && hit.part().equals("title");
		}
		assertTrue("The title finds its object.", byTitle);
	}

	/**
	 * In a system context the engine allows every read, so a search there is refused - even with
	 * rights that would allow everything.
	 */
	public void testSystemContextIsRefused() throws InterruptedException {
		SearchFixture.Rights everything = new SearchFixture.Rights().read(all);
		assertTrue("A search in a system context must be refused.",
			inSystemContext(() -> _index.search(SearchRequest.of("rho pump"), everything)));
		assertTrue("A similarity search in a system context must be refused.",
			inSystemContext(() -> _index.similar(alicePump, SearchRequest.of(null), everything)));
	}

	/** Whether the search, run on a thread of its own in a system context, is refused. */
	private static boolean inSystemContext(java.util.function.Supplier<Hits> search) throws InterruptedException {
		java.util.concurrent.atomic.AtomicBoolean refused = new java.util.concurrent.atomic.AtomicBoolean();
		Thread thread = new Thread(() -> ThreadContext.inSystemContext(TestIndexSearchRights.class, () -> {
			try {
				search.get();
			} catch (SearchRefusedException ex) {
				refused.set(true);
			}
		}));
		thread.start();
		thread.join(60_000);
		return refused.get();
	}

	/**
	 * "Similar to this object" ranks the object's twin before the readable objects that share less
	 * of its text, finds neither the object itself nor what the reader may not read; an object the
	 * reader may not read cannot be the start of a search.
	 */
	public void testSimilar() {
		SearchFixture.Rights alicesOwn =
			new SearchFixture.Rights().read(List.of(aliceProject, alicePump, aliceTwin, shared, sharedPump));
		Hits hits = SearchFixture.asUser(alice, () -> _index.similar(alicePump, SearchRequest.of(null), alicesOwn));
		List<String> ids = SearchFixture.ids(hits);
		int twin = ids.indexOf(id(aliceTwin));
		assertTrue(ids.toString(), twin >= 0);
		for (TLObject other : List.of(sharedPump, shared)) {
			int index = ids.indexOf(id(other));
			assertTrue(ids.toString(), index < 0 || twin < index);
		}
		assertFalse(ids.contains(id(alicePump)));
		assertFalse(ids.contains(id(bobPump)));

		try {
			SearchFixture.asUser(alice, () -> _index.similar(bobPump, SearchRequest.of(null), alicesOwn));
			fail("An object the reader may not read cannot be the start of a search.");
		} catch (IllegalArgumentException ex) {
			// Expected: reported like an object that does not exist.
		}
	}

	/**
	 * With all words, the words count across the attributes of an object, but only from attributes
	 * the reader may read.
	 */
	public void testAllWordsAcrossReadableAttributes() {
		SearchFixture.Rights withSecret = new SearchFixture.Rights().read(all);
		SearchFixture.Rights noSecret = new SearchFixture.Rights().read(all).hide("secret");
		SearchRequest omegaValve = SearchRequest.of("omega valve").withMatch(WordMatch.ALL_WORDS);

		assertEquals(List.of(id(alicePump)), SearchFixture.ids(SearchFixture.asUser(alice,
			() -> _index.search(omegaValve, withSecret))));
		assertEquals(List.of(), SearchFixture.ids(SearchFixture.asUser(alice,
			() -> _index.search(omegaValve, noSecret))));
	}

	/**
	 * With all words and an attribute restriction, the words must occur in the allowed attributes.
	 */
	public void testAllWordsInAllowedAttributes() {
		SearchFixture.Rights rights = new SearchFixture.Rights().read(all);
		Map<String, Set<String>> textOnly = Map.of(STATEMENT, Set.of("text"));

		assertEquals(List.of(), SearchFixture.ids(SearchFixture.asUser(alice, () -> _index.search(
			SearchRequest.of("omega valve").withMatch(WordMatch.ALL_WORDS).withAttributes(textOnly), rights))));
		assertTrue(SearchFixture.ids(SearchFixture.asUser(alice, () -> _index.search(
			SearchRequest.of("pump valve").withMatch(WordMatch.ALL_WORDS).withAttributes(textOnly), rights)))
			.contains(id(alicePump)));
	}

	/**
	 * All words keep the ranking of the words: the objects come in the order a search for one of the
	 * words ranks them.
	 */
	public void testAllWordsKeepRanking() {
		SearchFixture.Rights rights = new SearchFixture.Rights().read(all);
		SearchRequest anyWord = SearchRequest.of("pump valve").withMode(SearchMode.WORDS).withLimit(50);

		List<String> any = SearchFixture.ids(SearchFixture.asUser(alice, () -> _index.search(anyWord, rights)));
		List<String> every = SearchFixture.ids(SearchFixture.asUser(alice,
			() -> _index.search(anyWord.withMatch(WordMatch.ALL_WORDS), rights)));
		assertTrue(any.toString(), any.contains(id(sharedPump)));
		assertEquals(Set.of(id(alicePump), id(aliceTwin), id(bobPump)), Set.copyOf(every));
		assertEquals(any.stream().filter(every::contains).toList(), every);
	}

	private static String id(TLObject object) {
		return ObjectIds.idOf(object);
	}

	/** The knowledge base with the test model and accounts. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(ServiceTestSetup.createSetup(
			new TestSuite(TestIndexSearchRights.class), ModelService.Module.INSTANCE,
			SecurityConfigurationService.Module.INSTANCE, LabelProviderService.Module.INSTANCE));
	}

}
