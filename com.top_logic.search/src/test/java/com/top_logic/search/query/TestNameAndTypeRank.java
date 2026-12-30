/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.query;

import static com.top_logic.search.config.IndexTestModel.*;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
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

import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.search.ObjectIds;
import com.top_logic.search.SearchIndex;
import com.top_logic.search.content.IndexedClass;
import com.top_logic.search.content.IndexedClasses;
import com.top_logic.search.embed.HashingEmbedder;
import com.top_logic.search.lucene.IndexFixture;
import com.top_logic.util.model.ModelService;

/**
 * The name of an object and the name of its type find it, and rank it above objects whose long
 * texts only mention the word; the meaning side without a limit is bounded by the minimum
 * similarity of the embedder.
 *
 * <p>
 * The test model labels the class {@link com.top_logic.search.config.IndexTestModel#INDEXED_CHILD}
 * "Event" in English and "Veranstaltung" in German.
 * </p>
 */
public class TestNameAndTypeRank extends BasicTestCase {

	/** Long texts that mention the word "data" in many forms. */
	private static final int PAGES = 20;

	/**
	 * Short texts holding the word "Daten", more than objects of the labelled type exist in the
	 * index, so the word is more common than the label of the type.
	 */
	private static final int NOTES = 40;

	/** The minimum similarity of the embedder of the test. */
	private static final float MIN_SIMILARITY = 0.1f;

	private static final String CONFIG = """
		<index>
			<chunking max-chars="300" overlap-sentences="0"/>
		</index>
		""";

	private static Person reader;

	private static List<TLObject> pages;

	private static TLObject summit;

	private static List<TLObject> events;

	private static List<TLObject> notes;

	private static List<TLObject> related;

	private static List<TLObject> unrelated;

	private static List<TLObject> readable;

	/** A material whose name, but not its extracted text, holds the word "quasar". */
	private static TLObject quasarAtlas;

	/** A material whose name and long extracted text hold the word "pulsar". */
	private static TLObject pulsarGuide;

	/** A material whose short extracted text holds the word "pulsar" often, but not its name. */
	private static TLObject skyNotes;

	/** Materials whose name joins an article or a name to a word with an apostrophe. */
	private static List<TLObject> joinedNames;

	private Path _dir;

	private SearchIndex _index;

	private HashingEmbedder _embedder;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (reader == null) {
			reader = TestPerson.createPerson("name-rank-reader");
			committed(() -> {
				List<TLObject> all = new ArrayList<>();
				TLObject project = create(PROJECT, Map.of("name", "Name rank"));
				all.add(project);
				List<TLObject> madePages = new ArrayList<>();
				for (int i = 0; i < PAGES; i++) {
					StringBuilder text = new StringBuilder();
					for (int n = 0; n < 12; n++) {
						text.append("The data of the database has a datatype; data is checked in step ").append(n)
							.append(" of page ").append(i).append(". ");
					}
					madePages.add(create(STATEMENT, Map.of("text", text.toString(), "project", project)));
				}
				pages = List.copyOf(madePages);
				summit = create(INDEXED_CHILD, Map.of("name", "Data Summit"));

				List<TLObject> madeEvents = new ArrayList<>();
				madeEvents.add(create(INDEXED_CHILD, Map.of("name", "Nordlicht Forum")));
				madeEvents.add(create(INDEXED_CHILD, Map.of("name", "Elbufer Treffen")));
				events = List.copyOf(madeEvents);
				List<TLObject> madeNotes = new ArrayList<>();
				for (int i = 0; i < NOTES; i++) {
					madeNotes.add(create(STATEMENT, Map.of("text",
						"Die Daten des Lagers werden geprüft, Daten in Schritt " + i + ".", "project", project)));
				}
				notes = List.copyOf(madeNotes);

				related = List.of(
					create(STATEMENT, Map.of("text", "xylophon marimba", "project", project)),
					create(STATEMENT, Map.of("text", "marimba xylophon", "project", project)));
				unrelated = List.of(
					create(STATEMENT, Map.of("text", "quokka wombat", "project", project)),
					create(STATEMENT, Map.of("text", "pelikan flamingo", "project", project)));

				StringBuilder guide = new StringBuilder("The pulsar is observed. ");
				for (int n = 0; n < 8; n++) {
					guide.append("The telescope records the sky of night ").append(n).append(". ");
				}
				quasarAtlas = create(MATERIAL,
					Map.of("name", "Quasar Atlas", "extractedText", "A handbook about telescopes."));
				pulsarGuide = create(MATERIAL, Map.of("name", "Pulsar Guide", "extractedText", guide.toString()));
				skyNotes = create(MATERIAL,
					Map.of("name", "Sky Notes", "extractedText", "Pulsar, pulsar, pulsar."));
				all.add(quasarAtlas);
				all.add(pulsarGuide);
				all.add(skyNotes);
				joinedNames = List.of(
					create(MATERIAL, Map.of("name", "L'échéancier", "extractedText", "First page.")),
					create(MATERIAL, Map.of("name", "L\u2019échéancier", "extractedText", "Second page.")),
					create(MATERIAL, Map.of("name", "O'Neill", "extractedText", "Third page.")));
				all.addAll(joinedNames);

				all.addAll(pages);
				all.add(summit);
				all.addAll(events);
				all.addAll(notes);
				all.addAll(related);
				all.addAll(unrelated);
				readable = List.copyOf(all);
				return null;
			});
		}
		_dir = IndexFixture.tempDir("tl-search-name-rank");
		_embedder = HashingEmbedder.create("hashing", 256, MIN_SIMILARITY);
		_index = SearchFixture.start(CONFIG, _dir, _embedder);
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

	/** By words, the object named "Data Summit" comes before every long text about data. */
	public void testNameRanksFirstByWords() {
		List<String> found = ids(search("data", SearchMode.WORDS, Set.of(STATEMENT, INDEXED_CHILD)));
		assertEquals(found.toString(), ObjectIds.idOf(summit), found.get(0));
		assertTrue(found.toString(), found.containsAll(ids(pages)));
	}

	/** By words and meaning, the object named "Data Summit" comes first as well. */
	public void testNameRanksFirstHybrid() {
		List<String> found = ids(search("data", SearchMode.HYBRID, Set.of(STATEMENT, INDEXED_CHILD)));
		assertEquals(found.toString(), ObjectIds.idOf(summit), found.get(0));
	}

	/** The first letters of the name still find the object, first. */
	public void testBeginningOfNameFindsIt() {
		List<String> found = ids(search("Dat", SearchMode.WORDS, Set.of(STATEMENT, INDEXED_CHILD)));
		assertEquals(found.toString(), ObjectIds.idOf(summit), found.get(0));
	}

	/**
	 * The label of the type finds its objects: the query of a German reader names the type in
	 * German, the one of an English reader in English, together with a word that only the texts of
	 * other objects hold, and the objects of the type come first.
	 */
	public void testTypeLabelFindsObjects() {
		List<String> found = ids(search(SearchRequest.of("Veranstaltungen zum Thema Daten")
			.withTypes(Set.of(STATEMENT, INDEXED_CHILD)).withMode(SearchMode.WORDS), Locale.GERMAN));
		assertOrder(found, events, notes);
		List<String> english = ids(search(SearchRequest.of("events about Daten")
			.withTypes(Set.of(STATEMENT, INDEXED_CHILD)).withMode(SearchMode.WORDS), Locale.ENGLISH));
		assertOrder(english, events, notes);
	}

	/**
	 * The embedded text starts with the label of the type in the default language and the label of
	 * the object.
	 */
	public void testEmbeddedTextHasTypeAndName() {
		IndexedClass type = IndexedClasses.of(ModelService.getApplicationModel(), x -> false)
			.forClass((TLClass) TLModelUtil.findType(INDEXED_CHILD));
		String heading = type.defaultTypeLabel() + ": " + MetaLabelProvider.INSTANCE.getLabel(summit) + "\n\n";
		assertTrue(_embedder.embedded().toString(),
			_embedder.embedded().stream().anyMatch(text -> text.startsWith(heading)));
	}

	/**
	 * An object without a name contributes no label: its embedded text starts with the label of the type only,
	 * and the text displayed instead of its name does not find it.
	 */
	public void testObjectWithoutNameHasNoLabel() {
		TLObject unnamed = related.get(0);
		assertEquals(Map.of(), IndexedClass.labels(unnamed));
		assertFalse(IndexedClass.labels(summit).isEmpty());

		IndexedClass type = IndexedClasses.of(ModelService.getApplicationModel(), x -> false)
			.forClass((TLClass) TLModelUtil.findType(STATEMENT));
		String text = type.defaultTypeLabel() + "\n\nxylophon marimba";
		assertTrue(_embedder.embedded().toString(), _embedder.embedded().contains(text));

		for (Locale locale : List.of(Locale.GERMAN, Locale.ENGLISH)) {
			String displayed = SearchFixture.asUser(reader, () -> ThreadContextManager.getSubSession()
				.withLocale(locale, () -> MetaLabelProvider.INSTANCE.getLabel(unnamed)));
			String firstWord = displayed.substring(0, displayed.indexOf(' '));
			assertEquals(displayed, List.of(), ids(search(SearchRequest.of(firstWord)
				.withTypes(Set.of(STATEMENT)).withMode(SearchMode.WORDS), locale)));
		}
	}

	/**
	 * By meaning and without a limit, the search answers only the objects at least as near as the
	 * minimum similarity of the embedder.
	 */
	public void testMeaningWithoutLimitIsBounded() {
		Hits hits = search("xylophon marimba", SearchMode.MEANING, Set.of(STATEMENT));
		Set<String> found = new HashSet<>(ids(hits));
		assertTrue(found + " " + hits.notice(), found.containsAll(ids(related)));
		for (TLObject other : unrelated) {
			assertFalse(found.toString(), found.contains(ObjectIds.idOf(other)));
		}
		for (TLObject page : pages) {
			assertFalse(found.toString(), found.contains(ObjectIds.idOf(page)));
		}
	}

	/**
	 * An object whose type is restricted to some attributes is not found by its label or the label
	 * of its type alone.
	 */
	public void testRestrictedTypeNotFoundByLabel() {
		assertEquals(List.of(ObjectIds.idOf(quasarAtlas)),
			ids(search(SearchRequest.of("quasar").withTypes(Set.of(MATERIAL)).withMode(SearchMode.WORDS))));

		Map<String, Set<String>> textOnly = Map.of(MATERIAL, Set.of("extractedText"));
		for (WordMatch match : List.of(WordMatch.ANY_WORD, WordMatch.ALL_WORDS)) {
			assertEquals(match.toString(), List.of(), ids(search(SearchRequest.of("quasar")
				.withTypes(Set.of(MATERIAL)).withMode(SearchMode.WORDS).withMatch(match).withAttributes(textOnly))));
			assertEquals(match.toString(), List.of(), ids(search(SearchRequest.of("material")
				.withTypes(Set.of(MATERIAL)).withMode(SearchMode.WORDS).withMatch(match).withAttributes(textOnly))));
		}
	}

	/**
	 * A word in an allowed attribute finds an object of a restricted type, and its match in the
	 * label still counts: the material named by the word comes before the one whose short text
	 * repeats it.
	 */
	public void testRestrictedTypeFoundByTextWithLabelBoost() {
		Map<String, Set<String>> textOnly = Map.of(MATERIAL, Set.of("extractedText"));
		for (WordMatch match : List.of(WordMatch.ANY_WORD, WordMatch.ALL_WORDS)) {
			List<String> found = ids(search(SearchRequest.of("pulsar").withTypes(Set.of(MATERIAL))
				.withMode(SearchMode.WORDS).withMatch(match).withAttributes(textOnly)));
			assertEquals(match.toString(), List.of(ObjectIds.idOf(pulsarGuide), ObjectIds.idOf(skyNotes)), found);
		}
	}

	/** The word behind an apostrophe in a label finds the object. */
	public void testNameWithApostrophe() {
		Set<String> schedules = Set.copyOf(ids(joinedNames.subList(0, 2)));
		for (String query : List.of("échéancier", "l'échéancier", "l\u2019échéancier", "d'éch")) {
			assertEquals(query, schedules,
				Set.copyOf(ids(search(query, SearchMode.WORDS, Set.of(MATERIAL)))));
		}
		assertEquals(ids(joinedNames.subList(2, 3)), ids(search("Neill", SearchMode.WORDS, Set.of(MATERIAL))));
	}

	private static void assertOrder(List<String> found, List<TLObject> first, List<TLObject> second) {
		List<String> firstIds = ids(first);
		List<String> secondIds = ids(second);
		assertTrue(found.toString(), found.containsAll(firstIds));
		int lastFirst = firstIds.stream().mapToInt(found::indexOf).max().getAsInt();
		for (String id : secondIds) {
			int index = found.indexOf(id);
			assertTrue("Object " + id + " at " + index + " before an object of the type: " + found,
				index < 0 || index > lastFirst);
		}
	}

	private Hits search(String query, SearchMode mode, Set<String> types) {
		return search(SearchRequest.of(query).withTypes(types).withMode(mode));
	}

	private Hits search(SearchRequest request) {
		SearchFixture.Rights rights = new SearchFixture.Rights().read(readable);
		return SearchFixture.asUser(reader, () -> _index.search(request, rights));
	}

	private Hits search(SearchRequest request, Locale locale) {
		SearchFixture.Rights rights = new SearchFixture.Rights().read(readable);
		return SearchFixture.asUser(reader,
			() -> ThreadContextManager.getSubSession().withLocale(locale, () -> _index.search(request, rights)));
	}

	private static List<String> ids(Hits hits) {
		return SearchFixture.ids(hits);
	}

	private static List<String> ids(List<TLObject> objects) {
		return objects.stream().map(ObjectIds::idOf).toList();
	}

	/** The knowledge base with the test model and accounts. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(ServiceTestSetup.createSetup(
			new TestSuite(TestNameAndTypeRank.class), ModelService.Module.INSTANCE,
			SecurityConfigurationService.Module.INSTANCE, LabelProviderService.Module.INSTANCE));
	}

}
