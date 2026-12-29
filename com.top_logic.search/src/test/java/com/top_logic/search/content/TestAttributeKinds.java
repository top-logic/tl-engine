/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.content;

import static com.top_logic.search.config.IndexTestModel.*;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.basic.time.TimeZones;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.mig.html.HTMLFormatter;
import com.top_logic.model.TLObject;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.search.ObjectIds;
import com.top_logic.search.SearchIndex;
import com.top_logic.search.embed.HashingEmbedder;
import com.top_logic.search.lucene.IndexFixture;
import com.top_logic.search.lucene.StoredChunk;
import com.top_logic.search.query.Hit;
import com.top_logic.search.query.Hits;
import com.top_logic.search.query.SearchFixture;
import com.top_logic.search.query.SearchMode;
import com.top_logic.search.query.SearchRequest;
import com.top_logic.util.model.ModelService;

/**
 * The kind of an attribute's value decides, without any configuration, whether the attribute is a
 * filter of the search and whether its text is embedded: enumeration, reference and truth values
 * are filters, only text-like values are embedded, all values are found by their words.
 */
public class TestAttributeKinds extends BasicTestCase {

	private static final String CONFIG = """
		<index/>
		""";

	/** A number found nowhere else. */
	private static final Integer BUDGET = 9137531;

	private static final Date DUE = new Date(1_700_000_000_000L);

	private static Person reader;

	private static TLObject project;

	private static TLObject other;

	private static TLObject risk;

	private static TLObject requirement;

	private static List<TLObject> all;

	private Path _dir;

	private HashingEmbedder _embedder;

	private SearchIndex _index;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (reader == null) {
			reader = TestPerson.createPerson("attribute-kinds-reader");
			committed(() -> {
				project = create(PROJECT, Map.of("name", "Kinds project"));
				other = create(PROJECT, Map.of("name", "Kinds other"));
				risk = create(STATEMENT, Map.of("text", "The xenon valve may leak.", "kind", kind("RISK"),
					"hiddenKind", kind("RISK"), "project", project, "related", List.of(project, other),
					"urgent", Boolean.TRUE, "budget", BUDGET, "due", DUE));
				requirement = create(STATEMENT, Map.of("text", "The xenon valve must hold ten bar.", "kind",
					kind("REQUIREMENT"), "project", other, "related", List.of(other), "urgent", Boolean.FALSE,
					"amount", 12500000.0));
				return null;
			});
			all = List.of(project, other, risk, requirement);
		}
		_dir = IndexFixture.tempDir("tl-search-kinds");
		_embedder = HashingEmbedder.create(64);
		_index = SearchFixture.start(CONFIG, _dir, _embedder);
	}

	@Override
	protected void tearDown() throws Exception {
		_index.stop();
		IndexFixture.deleteRecursively(_dir);
		super.tearDown();
	}

	/** An enumeration attribute is a filter by the name of its value, without configuration. */
	public void testEnumerationFilter() {
		assertEquals(List.of(id(risk)), search(Map.of("kind", Set.of("RISK")), readAll()));
		assertEquals(List.of(id(requirement)), search(Map.of("kind", Set.of("REQUIREMENT")), readAll()));
	}

	/** A reference is a filter by the identifier of the referenced object, also with several values. */
	public void testReferenceFilter() {
		assertEquals(List.of(id(risk)), search(Map.of("project", Set.of(id(project))), readAll()));
		assertEquals(Set.of(id(risk), id(requirement)),
			Set.copyOf(search(Map.of("related", Set.of(id(other))), readAll())));
	}

	/** A truth value is a filter by its text. */
	public void testBooleanFilter() {
		assertEquals(List.of(id(risk)), search(Map.of("urgent", Set.of("true")), readAll()));
		assertEquals(List.of(id(requirement)), search(Map.of("urgent", Set.of("false")), readAll()));
	}

	/** A filter applies only for a reader of its attribute; otherwise it would tell its value. */
	public void testFilterNeedsItsAttribute() {
		SearchFixture.Rights withoutKind = readAll().hide("kind");
		assertEquals(List.of(), search(Map.of("kind", Set.of("RISK")), withoutKind));
		assertEquals(List.of(id(risk)), search(Map.of("project", Set.of(id(project))), withoutKind));
	}

	/**
	 * An attribute excluded from the full text contributes no words, but is a filter all the same; a
	 * filter by an attribute the class does not have finds nothing.
	 */
	public void testExcludedAttributeIsStillAFilter() throws IOException {
		assertNull(_index.types().forObject(risk).part("hiddenKind"));
		for (StoredChunk chunk : _index.sync().withServing(serving -> serving.index().chunksOf(id(risk)))) {
			assertFalse(chunk.attribute().equals("hiddenKind"));
		}
		assertNotNull(_index.types().forObject(risk).filter("hiddenKind"));
		assertEquals(List.of(id(risk)), search(Map.of("hiddenKind", Set.of("RISK")), readAll()));
		assertEquals(List.of(), search(Map.of("noSuchAttribute", Set.of("RISK")), readAll()));
	}

	/** A truth value is a filter, although its type keeps it out of the full text. */
	public void testBooleanIsFilterNotText() {
		assertNull(_index.types().forObject(risk).part("urgent"));
		assertNotNull(_index.types().forObject(risk).filter("urgent"));
	}

	/** The type of an object is a filter like any other reference, but no text. */
	public void testTypeIsFilterNotText() {
		assertNull(_index.types().forObject(risk).part("tType"));
		assertEquals(List.of(id(risk)), search(Map.of("tType", Set.of(id(risk.tType()))), new SearchFixture.Rights()
			.read(List.of(risk))));
	}

	/**
	 * The embedder gets the text of a string attribute, not the text of a number, a date or a
	 * reference: their chunks have no vector.
	 */
	public void testOnlyTextIsEmbedded() throws IOException {
		Set<String> embedded = Set.of("text");
		Set<String> wordsOnly = Set.of("budget", "due", "kind", "project", "related");
		List<String> seen = new ArrayList<>();
		for (StoredChunk chunk : _index.sync().withServing(serving -> serving.index().chunksOf(id(risk)))) {
			seen.add(chunk.attribute());
			if (embedded.contains(chunk.attribute())) {
				assertNotNull("Embedded: " + chunk.attribute(), chunk.textHash());
			}
			if (wordsOnly.contains(chunk.attribute())) {
				assertNull("Words only: " + chunk.attribute(), chunk.textHash());
			}
		}
		assertTrue(seen.toString(), seen.containsAll(embedded));
		assertTrue(seen.toString(), seen.containsAll(wordsOnly));

		List<String> texts = _embedder.embedded();
		String typeLabel = _index.types().forObject(risk).defaultTypeLabel();
		assertTrue(texts.toString(), texts.contains(typeLabel + "\n\n" + "The xenon valve may leak."));
		String budget = MetaLabelProvider.INSTANCE.getLabel(BUDGET);
		for (String text : texts) {
			assertFalse(text, text.contains(budget));
			assertFalse(text, text.contains(BUDGET.toString()));
		}
	}

	/**
	 * A number, with or without the grouping of any language, and the label of a referenced object still
	 * find the object by their words.
	 */
	public void testWordsOfNotEmbeddedValues() {
		assertEquals(List.of(id(risk)), words(MetaLabelProvider.INSTANCE.getLabel(BUDGET)));
		assertEquals(List.of(id(risk)), words("9137531"));
		assertEquals(List.of(id(risk)), words("9.137.531"));
		assertEquals(List.of(id(risk)), words("9,137,531"));
		assertEquals(List.of(id(requirement)), words("12500000"));
		assertEquals(List.of(id(requirement)), words("12.500.000"));
		assertEquals(List.of(id(requirement)), words("12,500,000"));
		String projectLabel = MetaLabelProvider.INSTANCE.getLabel(project);
		assertTrue(projectLabel, words(projectLabel).contains(id(risk)));
	}

	/** A hit shows a number and a date once, not in the format of every language it is found by. */
	public void testHitShowsOneSpelling() throws IOException {
		Map<String, String> texts = new HashMap<>();
		for (StoredChunk chunk : _index.sync().withServing(serving -> serving.index().chunksOf(id(risk)))) {
			texts.put(chunk.attribute(), chunk.text());
		}
		assertEquals("9137531", texts.get("budget"));
		Locale defaultLocale = ResourcesModule.getInstance().getDefaultLocale();
		assertEquals(HTMLFormatter.getInstance(TimeZones.defaultUserTimeZone(), defaultLocale).formatDate(DUE),
			texts.get("due"));
		for (Locale locale : ResourcesModule.getInstance().getSupportedLocales()) {
			String format = HTMLFormatter.getInstance(TimeZones.defaultUserTimeZone(), locale).formatDate(DUE);
			assertTrue(format, words(format).contains(id(risk)));
		}
	}

	private SearchFixture.Rights readAll() {
		return new SearchFixture.Rights().read(all);
	}

	private List<String> search(Map<String, Set<String>> filters, SearchFixture.Rights rights) {
		return ids(SearchFixture.asUser(reader, () -> _index.search(
			SearchRequest.of("xenon valve").withMode(SearchMode.WORDS).withFilters(filters), rights)));
	}

	private List<String> words(String query) {
		return ids(SearchFixture.asUser(reader,
			() -> _index.search(SearchRequest.of(query).withMode(SearchMode.WORDS), readAll())));
	}

	private static List<String> ids(Hits hits) {
		List<String> result = new ArrayList<>();
		for (Hit hit : hits.hits()) {
			if (!result.contains(hit.id())) {
				result.add(hit.id());
			}
		}
		return result;
	}

	private static String id(TLObject object) {
		return ObjectIds.idOf(object);
	}

	/** The knowledge base with the test model, its access configuration and accounts. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(ServiceTestSetup.createSetup(
			new TestSuite(TestAttributeKinds.class), ModelService.Module.INSTANCE,
			SecurityConfigurationService.Module.INSTANCE, LabelProviderService.Module.INSTANCE));
	}

}
