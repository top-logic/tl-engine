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
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.model.TLObject;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.search.ObjectIds;
import com.top_logic.search.SearchIndex;
import com.top_logic.search.content.IndexedClass;
import com.top_logic.search.embed.HashingEmbedder;
import com.top_logic.search.lucene.IndexFixture;
import com.top_logic.util.model.ModelService;

/**
 * The labels of an object are indexed in every language of the application, and a label in the
 * language of the reader counts more than one in another language.
 *
 * <p>
 * The pages are labelled with German compounds and inflections of "Daten" and with English titles
 * holding the word "data", other pages the other way round; the event is labelled "Hamburg Data
 * Summit 2027" in both languages.
 * </p>
 */
public class TestWordForms extends BasicTestCase {

	/** German and English titles of the pages. */
	private static final String[][] TITLES = {
		{ "Datentypen", "Data types" },
		{ "Binärdaten", "Binary data" },
		{ "Daten-Modellierung", "Data modeling" },
		{ "Automatische Datenmigration", "Automatic data migration" },
		{ "Konstruktion von Binärdaten", "Binary data construction" },
	};

	/**
	 * German and English titles of pages whose German title holds the word "data" and is longer than
	 * the title of the event, so that "data" is as common among the German labels as among the
	 * English ones.
	 */
	private static final String[][] GERMAN_DATA_TITLES = {
		{ "Data-Schulung für neue Mitarbeiter im Team", "Training for new staff" },
		{ "Data-Katalog aller Tabellen der Abteilung Einkauf", "Catalog of purchasing" },
		{ "Data-Import aus Altsystemen und externen Quellen", "Import from old systems" },
		{ "Data-Export für Berichte, Prüfer und Behörden", "Export for auditors" },
		{ "Data-Pipeline zwischen Lager, Vertrieb und Buchhaltung", "Pipeline for accounting" },
	};

	/**
	 * German and English titles of further pages without the word "data", so that the word is rare
	 * among the labels, as in an application.
	 */
	private static final String[][] OTHER_TITLES = {
		{ "Benutzerverwaltung", "User management" },
		{ "Rollen und Rechte", "Roles and rights" },
		{ "Ansichten", "Views" },
		{ "Formulare", "Forms" },
		{ "Tabellen", "Tables" },
		{ "Diagramme", "Charts" },
		{ "Berichte", "Reports" },
		{ "Arbeitsabläufe", "Workflows" },
	};

	/** The pages per title. */
	private static final int COPIES = 3;

	private static final String CONFIG = """
		<index>
			<chunking max-chars="300" overlap-sentences="0"/>
		</index>
		""";

	private static Person reader;

	private static TLObject summit;

	private static List<TLObject> pages;

	private static List<TLObject> readable;

	private Path _dir;

	private SearchIndex _index;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (reader == null) {
			reader = TestPerson.createPerson("word-form-reader");
			committed(() -> {
				List<TLObject> madePages = new ArrayList<>();
				for (String[] title : TITLES) {
					for (int n = 0; n < COPIES; n++) {
						madePages.add(create(PAGE, Map.of("title", title(title[0], title[1]), "content",
							"Die Daten der Anwendung werden in Datentypen beschrieben. Binärdaten und Daten des Modells "
								+ "werden bei der Datenmigration übernommen, Seite " + n + ".")));
					}
				}
				pages = List.copyOf(madePages);
				List<TLObject> others = new ArrayList<>();
				for (String[] title : GERMAN_DATA_TITLES) {
					for (int n = 0; n < COPIES; n++) {
						others.add(create(PAGE, Map.of("title", title(title[0], title[1]), "content",
							"Die Abteilung pflegt ihre Unterlagen, Seite " + n + ".")));
					}
				}
				for (String[] title : OTHER_TITLES) {
					for (int n = 0; n < COPIES; n++) {
						others.add(create(PAGE, Map.of("title", title(title[0], title[1]), "content",
							"Die Anwendung zeigt Objekte in Ansichten an, Seite " + n + ".")));
					}
				}
				summit = create(PAGE, Map.of("title", title("Hamburg Data Summit 2027", "Hamburg Data Summit 2027"),
					"content", "Eine Konferenz in Hamburg über Datenbanken und Analysen."));
				List<TLObject> all = new ArrayList<>(pages);
				all.addAll(others);
				all.add(summit);
				readable = List.copyOf(all);
				return null;
			});
		}
		_dir = IndexFixture.tempDir("tl-search-word-forms");
		_index = SearchFixture.start(CONFIG, _dir, HashingEmbedder.create("hashing", 256, 0.1f));
	}

	private static ResKey title(String german, String english) {
		return ResKey.builder().add(Locale.GERMAN, german).add(Locale.ENGLISH, english).build();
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
	 * The labels of an object are computed in every language of the application, whatever the
	 * locale of the indexing thread.
	 */
	public void testLabelsInEveryLanguage() {
		Map<String, List<String>> expected = Map.of("de", List.of("Datentypen"), "en", List.of("Data types"));
		for (Locale locale : List.of(Locale.GERMAN, Locale.ENGLISH)) {
			Map<String, List<String>> labels = SearchFixture.asUser(reader,
				() -> ThreadContextManager.getSubSession().withLocale(locale, () -> IndexedClass.labels(pages.get(0))));
			assertEquals(locale.toString(), expected, labels);
		}
	}

	/** By words, a German reader finds the object whose German label holds "data" first. */
	public void testOwnLanguageFirstByWords() {
		List<String> found = ids(search("data", SearchMode.WORDS, Locale.GERMAN));
		assertEquals(found.toString(), ObjectIds.idOf(summit), found.get(0));
	}

	/** By words and meaning, a German reader finds it first as well. */
	public void testOwnLanguageFirstHybrid() {
		List<String> found = ids(search("data", SearchMode.HYBRID, Locale.GERMAN));
		assertEquals(found.toString(), ObjectIds.idOf(summit), found.get(0));
	}

	/**
	 * For an English reader, the English labels of the pages count fully: a page whose short English
	 * label holds "data" comes first, before the event with its longer label.
	 */
	public void testEnglishLabelCountsForEnglishReader() {
		List<String> english = ids(search("data", SearchMode.WORDS, Locale.ENGLISH));
		assertTrue(english.toString(), ids(pages).contains(english.get(0)));
		assertTrue(english.toString(),
			english.indexOf(ObjectIds.idOf(pages.get(0))) < english.indexOf(ObjectIds.idOf(summit)));
	}

	private Hits search(String query, SearchMode mode, Locale locale) {
		SearchFixture.Rights rights = new SearchFixture.Rights().read(readable);
		SearchRequest request = SearchRequest.of(query).withTypes(Set.of(PAGE)).withMode(mode);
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
			new TestSuite(TestWordForms.class), ModelService.Module.INSTANCE,
			SecurityConfigurationService.Module.INSTANCE, LabelProviderService.Module.INSTANCE));
	}

}
