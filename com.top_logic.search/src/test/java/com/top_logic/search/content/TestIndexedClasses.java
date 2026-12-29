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
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import junit.framework.Test;
import junit.framework.TestSuite;

import org.apache.lucene.index.StoredFields;
import org.apache.lucene.search.Query;
import org.apache.lucene.search.ScoreDoc;
import org.apache.lucene.search.TopDocs;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.base.security.util.Password;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.search.ObjectIds;
import com.top_logic.search.SearchIndex;
import com.top_logic.search.lucene.IndexFixture;
import com.top_logic.search.lucene.IndexSchema;
import com.top_logic.search.query.Hit;
import com.top_logic.search.query.Hits;
import com.top_logic.search.query.SearchFixture;
import com.top_logic.search.query.SearchMode;
import com.top_logic.search.query.SearchRequest;
import com.top_logic.tool.boundsec.wrap.Group;
import com.top_logic.util.model.ModelService;

/**
 * The model alone decides which objects the index holds and which of their attributes it searches:
 * the annotation {@code fulltext-relevant} at an attribute, a class and a module, and the classes the
 * access configuration declares internal.
 *
 * <p>
 * The index of each test is built over the whole knowledge base of the test setup, so the engine's
 * own technical objects are in it as they are in an application.
 * </p>
 */
public class TestIndexedClasses extends BasicTestCase {

	/** Modules of the engine whose objects are no application data. */
	private static final Set<String> TECHNICAL_MODULES = Set.of("tl.model", "tl.changelog", "tl.search", "tl.units",
		"tl.core", "tl.imagegallery", "SecurityStructure", "mandatorStructure");

	private static Person reader;

	private Path _dir;

	private SearchIndex _index;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (reader == null) {
			reader = TestPerson.createPerson("indexed-classes-reader");
		}
		_dir = IndexFixture.tempDir("tl-search-classes");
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

	/** A class without any annotation is indexed with all its attributes, and its objects are found. */
	public void testClassWithoutAnnotationIsFound() throws IOException {
		TLObject material = committed(() -> create(MATERIAL, Map.of("name", "Quokka gasket")));
		start();

		assertNotNull(_index.types().forClass(type(MATERIAL)));
		assertEquals(List.of(id(material)), search("Quokka", material));
	}

	/** An attribute annotated as not relevant contributes nothing: a word only there finds nothing. */
	public void testExcludedAttributeContributesNothing() throws IOException {
		TLObject statement =
			committed(() -> create(STATEMENT, Map.of("text", "A plain statement.", "note", "Wombat remark.")));
		start();

		IndexedClass indexed = _index.types().forClass(type(STATEMENT));
		assertNull(indexed.part("note"));
		assertNotNull(indexed.part("text"));
		assertEquals(List.of(), search("Wombat", statement));
	}

	/**
	 * A class annotated as not relevant and its specializations are not indexed; a specialization
	 * annotated as relevant is.
	 */
	public void testClassAnnotation() throws IOException {
		TLObject[] objects = committed(() -> new TLObject[] {
			create(UNINDEXED, Map.of("name", "Numbat one")),
			create(UNINDEXED_CHILD, Map.of("name", "Numbat two")),
			create(INDEXED_CHILD, Map.of("name", "Numbat three")),
		});
		start();

		assertNull(_index.types().forClass(type(UNINDEXED)));
		assertNull(_index.types().forClass(type(UNINDEXED_CHILD)));
		assertNotNull(_index.types().forClass(type(INDEXED_CHILD)));
		assertEquals(List.of(id(objects[2])), search("Numbat", objects));
	}

	/**
	 * The annotation of a module is the default of its classes: a class without annotation of its own
	 * is not indexed, a class annotated as relevant is.
	 */
	public void testModuleAnnotation() throws IOException {
		TLObject[] objects = committed(() -> new TLObject[] {
			create(OFF, Map.of("name", "Dingo off")),
			create(ON, Map.of("name", "Dingo on")),
		});
		start();

		assertNull(_index.types().forClass(type(OFF)));
		assertNotNull(_index.types().forClass(type(ON)));
		assertEquals(List.of(id(objects[1])), search("Dingo", objects));
	}

	/**
	 * Abstract attributes a class inherits without overriding them hold no values: they are neither
	 * text nor filter, and the objects are found by their other attributes.
	 */
	public void testInheritedAbstractAttributesAreSkipped() throws IOException {
		TLObject object = committed(() -> create(INHERITING_CHILD, Map.of("name", "Kowari inheriting")));
		start();

		IndexedClass indexed = _index.types().forClass(type(INHERITING_CHILD));
		assertNotNull(indexed.part("name"));
		assertNull(indexed.part("code"));
		assertNull(indexed.filter("owner"));
		assertEquals(List.of(id(object)), search("Kowari", object));
	}

	/** A class the access configuration declares internal is not indexed. */
	public void testInternalClassIsNotIndexed() throws IOException {
		TLObject internal = committed(() -> create(INTERNAL, Map.of("name", "Echidna internal")));
		start();

		assertTrue(SecurityConfigurationService.Module.INSTANCE.getImplementationInstance()
			.isInternal(type(INTERNAL)));
		assertNull(_index.types().forClass(type(INTERNAL)));
		assertEquals(List.of(), search("Echidna", internal));
	}

	/** A password is never found, its object is found by its other attributes. */
	public void testPasswordIsNotFound() throws IOException {
		TLObject credential = committed(
			() -> create(CREDENTIAL, Map.of("name", "Bilby login", "password", new Password("platypus"))));
		start();

		assertEquals(List.of(), search("platypus", credential));
		assertEquals(List.of(id(credential)), search("Bilby", credential));
	}

	/** The type of an object is no text of the index. */
	public void testTypeIsNoText() throws IOException {
		start();

		for (IndexedClass indexed : _index.types().all()) {
			assertNull(TLModelUtil.qualifiedName(indexed.type()), indexed.part("tType"));
		}
		assertTrue(chunkAttributes().contains("name"));
		assertFalse(chunkAttributes().contains("tType"));
	}

	/**
	 * The labels of a class in every language of the application are part of the description of the
	 * indexed classes, and so of the fingerprint of the index: a changed translation builds the index
	 * anew.
	 */
	public void testTypeLabelsAreInTheFingerprint() throws IOException {
		start();

		IndexedClass event = _index.types().forClass((TLClass) TLModelUtil.findType(INDEXED_CHILD));
		assertEquals(Map.of("en", List.of("Event"), "de", List.of("Veranstaltung")), event.typeLabels());
		String description = _index.types().describe();
		assertTrue(description, description.contains("Event"));
		assertTrue(description, description.contains("Veranstaltung"));
	}

	/**
	 * After a build over the knowledge base of the test setup, no chunk is of a technical object of
	 * the engine; an account is found by its name, a group is not.
	 */
	public void testTechnicalObjectsAreNotIndexed() throws IOException {
		Person person = TestPerson.createPerson("quoll-account");
		Group group = committed(() -> Group.createGroup("quoll-group"));
		start();

		Set<String> modules = chunkModules();
		for (String technical : TECHNICAL_MODULES) {
			assertFalse("No chunk of module " + technical + ": " + modules, modules.contains(technical));
		}
		assertTrue(modules.contains("tl.accounts"));
		assertNull(_index.types().forClass((TLClass) group.tType()));
		assertEquals(List.of(id(person)), search("quoll", person, group));
	}

	private void start() throws IOException {
		_index = SearchFixture.start("<index/>", _dir);
	}

	/**
	 * The ids of the hits of a word search for the given words, by a reader who may read the given
	 * objects.
	 */
	private List<String> search(String words, TLObject... readable) {
		SearchFixture.Rights rights = new SearchFixture.Rights().read(List.of(readable));
		Hits hits = SearchFixture.asUser(reader,
			() -> _index.search(SearchRequest.of(words).withMode(SearchMode.WORDS), rights));
		List<String> result = new ArrayList<>();
		for (Hit hit : hits.hits()) {
			if (!result.contains(hit.id())) {
				result.add(hit.id());
			}
		}
		return result;
	}

	/**
	 * The modules of the classes of all objects with a chunk in the index.
	 */
	private Set<String> chunkModules() throws IOException {
		Set<String> result = new TreeSet<>();
		for (String id : storedValues(IndexSchema.OBJECT)) {
			TLObject object = ObjectIds.resolve(PersistencyLayer.getKnowledgeBase(), id);
			if (object != null) {
				result.add(object.tType().getModule().getName());
			}
		}
		return result;
	}

	/**
	 * The names of the attributes of all chunks in the index.
	 */
	private Set<String> chunkAttributes() throws IOException {
		return storedValues(IndexSchema.ATTRIBUTE);
	}

	private Set<String> storedValues(String field) throws IOException {
		return _index.sync().withServing(serving -> serving.index().search(searcher -> {
			Set<String> result = new TreeSet<>();
			Query all = IndexSchema.chunks();
			int count = searcher.count(all);
			if (count == 0) {
				return result;
			}
			TopDocs docs = searcher.search(all, count);
			StoredFields fields = searcher.storedFields();
			for (ScoreDoc doc : docs.scoreDocs) {
				result.add(fields.document(doc.doc).get(field));
			}
			return result;
		}));
	}

	private static TLClass type(String name) {
		return (TLClass) TLModelUtil.findType(name);
	}

	private static String id(TLObject object) {
		return ObjectIds.idOf(object);
	}

	/** The knowledge base with the test model, its access configuration and accounts. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(ServiceTestSetup.createSetup(
			new TestSuite(TestIndexedClasses.class), ModelService.Module.INSTANCE,
			SecurityConfigurationService.Module.INSTANCE, LabelProviderService.Module.INSTANCE));
	}

}
