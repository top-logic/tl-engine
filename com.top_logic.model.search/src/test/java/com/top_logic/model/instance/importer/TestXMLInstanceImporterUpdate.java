/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.instance.importer;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.AssertProtocol;
import test.com.top_logic.basic.ThreadContextSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.basic.i18n.log.BufferingI18NLog;
import com.top_logic.basic.io.binary.ClassRelativeBinaryContent;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.logging.Level;
import com.top_logic.element.meta.MetaElementUtil;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.instance.importer.resolver.AccountResolver;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.model.ModelService;

/**
 * Tests importing an object description again with {@link XMLInstanceImporter}, with and without
 * {@link XMLInstanceImporter#setUpdateExisting(boolean) updating} the existing objects.
 *
 * <p>
 * In the test model, projects and their milestones are identified by name, tasks have no resolver.
 * </p>
 */
@SuppressWarnings("javadoc")
public class TestXMLInstanceImporterUpdate extends AbstractSearchExpressionTest {

	private static final String MODULE = "testInstanceImportUpdate";

	private static final String PROJECT = "Project";

	private static final String MILESTONE = "Milestone";

	private static final String SPECIAL_MILESTONE = "SpecialMilestone";

	private static final String TASK = "Task";

	private int _nextId = 1;

	private BufferingI18NLog _log;

	private XMLInstanceImporter _importer;

	@Override
	protected void tearDown() throws Exception {
		try (Transaction tx = begin()) {
			for (String type : List.of(PROJECT, MILESTONE, TASK)) {
				for (TLObject object : all(type)) {
					if (object.tValid()) {
						object.tDelete();
					}
				}
			}
			tx.commit();
		}
		super.tearDown();
	}

	public void testUpdateTopLevel() throws Exception {
		String file = project("P", value("note", "from file"));
		TLObject project = importNew(file).get(0);
		set(project, "note", "changed");

		assertEquals(list(project), importUpdate(file));

		assertEquals("from file", project.tValueByName("note"));
		assertEquals(list(project), all(PROJECT));
	}

	public void testNoUpdateByDefault() throws Exception {
		String file = project("P", value("note", "from file"), milestones(milestone("M", value("note", "from file"))));
		TLObject project = importNew(file).get(0);
		TLObject milestone = children(project, "milestones").get(0);
		set(project, "note", "changed");
		set(milestone, "note", "changed");

		assertEquals(list(project), importNew(file));

		assertEquals("changed", project.tValueByName("note"));
		assertEquals("changed", milestone.tValueByName("note"));
		assertEquals(list(milestone), project.tValueByName("milestones"));
		assertEquals(list(milestone), all(MILESTONE));
	}

	public void testMissingAndEmptyAttributes() throws Exception {
		TLObject project = importNew(project("P", value("note", "note"), value("budget", "42"),
			milestones(milestone("M")))).get(0);
		TLObject milestone = children(project, "milestones").get(0);

		importUpdate(project("P"));
		assertEquals("note", project.tValueByName("note"));
		assertEquals(42, ((Number) project.tValueByName("budget")).intValue());
		assertEquals(list(milestone), project.tValueByName("milestones"));

		importUpdate(project("P", value("note", ""), attribute("budget"), attribute("milestones")));
		assertNull(project.tValueByName("note"));
		assertNull(project.tValueByName("budget"));
		assertEquals(list(), project.tValueByName("milestones"));
		assertDeleted(MILESTONE, milestone);
	}

	public void testTopLevelObjectsNotInFileStay() throws Exception {
		TLObject other = importNew(project("Other")).get(0);

		importUpdate(project("P"));

		assertTrue(other.tValid());
		assertEquals(2, all(PROJECT).size());
	}

	/**
	 * The children of two owners have the same names. One is renamed (keeping its ID), one
	 * removed, one added and one left unchanged.
	 */
	public void testCompositionChildren() throws Exception {
		List<TLObject> projects = importNew(
			project("P1", milestones(milestone("A"), milestone("B"), milestone("C"))),
			project("P2", milestones(milestone("A"), milestone("B"), milestone("C"))));
		TLObject p1 = projects.get(0);
		TLObject p2 = projects.get(1);
		List<TLObject> before1 = children(p1, "milestones");
		List<TLObject> before2 = children(p2, "milestones");

		importUpdate(project("P1", milestones(
			milestone("D"),
			milestone("C", value("note", "updated")),
			object(MILESTONE, "A", value("name", "A2")))));

		List<TLObject> after1 = children(p1, "milestones");
		assertEquals(3, after1.size());
		assertFalse(before1.contains(after1.get(0)));
		assertEquals("D", after1.get(0).tValueByName("name"));
		assertSame(before1.get(2), after1.get(1));
		assertEquals("updated", after1.get(1).tValueByName("note"));
		assertSame(before1.get(0), after1.get(2));
		assertEquals("A2", after1.get(2).tValueByName("name"));
		assertDeleted(MILESTONE, before1.get(1));

		assertEquals(before2, p2.tValueByName("milestones"));
		assertEquals(list("A", "B", "C"), names(before2));
		assertNull(before2.get(2).tValueByName("note"));
		assertEquals(6, all(MILESTONE).size());
	}

	/** All children are matched before the first one is modified. */
	public void testSwapNames() throws Exception {
		TLObject project = importNew(project("P", milestones(milestone("A"), milestone("B")))).get(0);
		List<TLObject> before = children(project, "milestones");

		importUpdate(project("P", milestones(
			object(MILESTONE, "A", value("name", "B")),
			object(MILESTONE, "B", value("name", "A")))));

		assertEquals(before, project.tValueByName("milestones"));
		assertEquals(list("B", "A"), names(before));
	}

	public void testSingleValuedComposition() throws Exception {
		TLObject project = importNew(project("P", attribute("closing", milestone("A")))).get(0);
		TLObject closing = (TLObject) project.tValueByName("closing");

		importUpdate(project("P", attribute("closing", milestone("A", value("note", "updated")))));
		assertSame(closing, project.tValueByName("closing"));
		assertEquals("updated", closing.tValueByName("note"));

		importUpdate(project("P", attribute("closing", milestone("B"))));
		TLObject replacement = (TLObject) project.tValueByName("closing");
		assertEquals("B", replacement.tValueByName("name"));
		assertDeleted(MILESTONE, closing);

		importUpdate(project("P", attribute("closing")));
		assertNull(project.tValueByName("closing"));
		assertDeleted(MILESTONE, replacement);
	}

	public void testNestedCompositions() throws Exception {
		TLObject project = importNew(project("P", milestones(
			milestone("A", attribute("steps", milestone("A"), milestone("B"))),
			milestone("B", attribute("steps", milestone("A")))))).get(0);
		List<TLObject> milestones = children(project, "milestones");
		List<TLObject> stepsA = children(milestones.get(0), "steps");
		List<TLObject> stepsB = children(milestones.get(1), "steps");

		importUpdate(project("P", milestones(
			milestone("A", attribute("steps", milestone("C"), milestone("A", value("note", "updated")))))));

		assertEquals(list(milestones.get(0)), project.tValueByName("milestones"));
		List<TLObject> newSteps = children(milestones.get(0), "steps");
		assertEquals(list("C", "A"), names(newSteps));
		assertSame(stepsA.get(0), newSteps.get(1));
		assertEquals("updated", stepsA.get(0).tValueByName("note"));
		assertDeleted(MILESTONE, stepsA.get(1));
		// Deleted together with its owner.
		assertDeleted(MILESTONE, milestones.get(1));
		assertDeleted(MILESTONE, stepsB.get(0));
		assertEquals(3, all(MILESTONE).size());
	}

	/** A child of a subtype is found by the resolver its type inherits. */
	public void testChildOfSubtype() throws Exception {
		TLObject project = importNew(project("P", milestones(
			object(SPECIAL_MILESTONE, "A", value("name", "A")), milestone("A")))).get(0);
		List<TLObject> before = children(project, "milestones");

		importUpdate(project("P", milestones(
			milestone("A", value("note", "plain")),
			object(SPECIAL_MILESTONE, "A", value("note", "special")))));

		assertEquals(list(before.get(1), before.get(0)), project.tValueByName("milestones"));
		assertEquals("special", before.get(0).tValueByName("note"));
		assertEquals("plain", before.get(1).tValueByName("note"));
	}

	/** The type of an object cannot be changed: a child described with another type is replaced. */
	public void testChangedChildType() throws Exception {
		TLObject project = importNew(project("P", milestones(milestone("A")))).get(0);
		TLObject before = children(project, "milestones").get(0);

		importUpdate(project("P", milestones(object(SPECIAL_MILESTONE, "A", value("name", "A")))));

		TLObject after = children(project, "milestones").get(0);
		assertEquals(type(SPECIAL_MILESTONE), after.tType());
		assertDeleted(MILESTONE, before);
	}

	public void testChildrenWithoutResolverAreReplaced() throws Exception {
		String file = project("P", attribute("tasks", "<object id='t1' type='" + MODULE + ":" + TASK + "'>"
			+ value("name", "T1") + "</object>"));
		TLObject project = importNew(file).get(0);
		TLObject before = children(project, "tasks").get(0);

		importUpdate(file);

		List<TLObject> after = children(project, "tasks");
		assertEquals(list("T1"), names(after));
		assertNotSame(before, after.get(0));
		assertDeleted(TASK, before);
		assertEquals(after, all(TASK));
	}

	public void testAmbiguousExistingChildren() throws Exception {
		TLObject project = importNew(project("P", milestones(milestone("A"), milestone("A"), milestone("B")))).get(0);
		List<TLObject> before = children(project, "milestones");

		runImport(true, project("P", milestones(milestone("A"), milestone("B"))));

		assertAmbiguityWarning();
		List<TLObject> after = children(project, "milestones");
		assertEquals(list("A", "B"), names(after));
		assertFalse(before.contains(after.get(0)));
		assertSame(before.get(2), after.get(1));
		assertDeleted(MILESTONE, before.get(0));
		assertDeleted(MILESTONE, before.get(1));
	}

	public void testAmbiguousChildrenInFile() throws Exception {
		TLObject project = importNew(project("P", milestones(milestone("A"), milestone("B")))).get(0);
		List<TLObject> before = children(project, "milestones");

		runImport(true, project("P", milestones(milestone("A"), milestone("B"), milestone("A"))));

		assertAmbiguityWarning();
		List<TLObject> after = children(project, "milestones");
		assertEquals(list("A", "B", "A"), names(after));
		assertFalse(before.contains(after.get(0)));
		assertSame(before.get(1), after.get(1));
		assertFalse(before.contains(after.get(2)));
		assertNotSame(after.get(0), after.get(2));
		assertDeleted(MILESTONE, before.get(0));
	}

	/** References by local ID, forwards and backwards, lead to the updated objects. */
	public void testLocalReferencesToUpdatedObjects() throws Exception {
		TLObject project = importNew(project("P", milestones(milestone("A"), milestone("B")))).get(0);
		List<TLObject> before = children(project, "milestones");

		importUpdate(
			project("Q", attribute("related", ref("b"), ref("a"))),
			project("P", milestones(
				identified("a", "A", attribute("next", ref("b"))),
				identified("b", "B", attribute("next", ref("a"))))));

		assertEquals(before, project.tValueByName("milestones"));
		assertSame(before.get(1), before.get(0).tValueByName("next"));
		assertSame(before.get(0), before.get(1).tValueByName("next"));
		assertEquals(list(before.get(1), before.get(0)), projectNamed("Q").tValueByName("related"));
	}

	public void testGlobalReferenceToChild() throws Exception {
		TLObject project = importNew(project("P", milestones(milestone("A")))).get(0);
		TLObject child = children(project, "milestones").get(0);

		importUpdate(
			project("P", milestones(milestone("A"))),
			project("Q", attribute("related", globalRef("A"))));

		assertEquals(list(child), projectNamed("Q").tValueByName("related"));
	}

	/** A removed child can be resolved until the end of the import, but is deleted then. */
	public void testGlobalReferenceToRemovedChild() throws Exception {
		TLObject project = importNew(project("P", milestones(milestone("A")))).get(0);
		TLObject child = children(project, "milestones").get(0);

		importUpdate(
			project("P", attribute("milestones")),
			project("Q", attribute("related", globalRef("A"))));

		assertDeleted(MILESTONE, child);
		assertEquals(list(), projectNamed("Q").tValueByName("related"));
	}

	public void testMovedChildIsKept() throws Exception {
		for (boolean sourceFirst : new boolean[] { true, false }) {
			String source = sourceFirst ? "P1" : "P2";
			String target = sourceFirst ? "P2" : "P1";
			if (sourceFirst) {
				importNew(project("P1", milestones(milestone("A"), milestone("B"))), project("P2"));
			}
			TLObject child = children(projectNamed(source), "milestones").get(0);
			assertEquals("A", child.tValueByName("name"));

			importUpdate(
				project("P1", sourceFirst ? attribute("milestones") : milestones(globalRef("A"))),
				project("P2", sourceFirst ? milestones(globalRef("A")) : attribute("milestones")));

			assertTrue(child.tValid());
			assertEquals(list(child), projectNamed(target).tValueByName("milestones"));
			assertEquals(list(), projectNamed(source).tValueByName("milestones"));
			assertEquals(list(child), all(MILESTONE));
		}
	}

	/** Whether a child was moved is decided after the values with forwards references are stored. */
	public void testChildMovedByDelayedAssignmentIsKept() throws Exception {
		TLObject source = importNew(project("P1", milestones(milestone("A")))).get(0);
		TLObject child = children(source, "milestones").get(0);

		List<TLObject> result = importUpdate(
			project("P1", attribute("milestones")),
			project("P2", milestones(ref("c"), globalRef("A"))),
			identified("c", "C"));

		assertTrue(child.tValid());
		assertEquals(list(), source.tValueByName("milestones"));
		assertEquals(list(result.get(2), child), result.get(1).tValueByName("milestones"));
	}

	public void testReferencedAccountIsUnchanged() throws Exception {
		Person root = PersonManager.getManager().getRoot();
		long revision = root.tHandle().getLastUpdate();
		String file = project("P", attribute("account",
			"<global-ref kind='" + AccountResolver.KIND + "' id='" + root.getName() + "'/>"));
		TLObject project = importNew(file).get(0);

		importUpdate(file);

		assertSame(root, project.tValueByName("account"));
		assertEquals(revision, root.tHandle().getLastUpdate());
	}

	/**
	 * Without update: a forwards reference within a composition delays storing the value, but each
	 * described child is created only once.
	 */
	public void testForwardsReferenceInComposition() throws Exception {
		List<TLObject> result = importNew(
			project("P", milestones(identified("a", "A"), identified("b", "B"), ref("c"), identified("d", "D"))),
			identified("c", "C"));

		List<TLObject> children = children(result.get(0), "milestones");
		assertEquals(list("A", "B", "C", "D"), names(children));
		assertEquals(4, all(MILESTONE).size());
		assertEquals(toSet(children), toSet(all(MILESTONE)));

		assertSame(children.get(0), _importer.getObject("a"));
		assertSame(children.get(1), _importer.getObject("b"));
		assertSame(children.get(2), result.get(1));
		assertSame(children.get(3), _importer.getObject("d"));
	}

	/**
	 * Children described before and after a forwards reference can be referenced from an object
	 * whose own value is delayed, too.
	 */
	public void testReferenceToChildrenOfDelayedComposition() throws Exception {
		List<TLObject> result = importNew(
			project("Q", attribute("related", ref("d"), ref("a"))),
			project("P", milestones(identified("a", "A"), ref("c"), identified("d", "D"))),
			identified("c", "C"));

		List<TLObject> children = children(result.get(1), "milestones");
		assertEquals(list("A", "C", "D"), names(children));
		assertEquals(list(children.get(2), children.get(0)), result.get(0).tValueByName("related"));
	}

	/** The local ID of an object is optional, with and without update. */
	public void testObjectsWithoutId() throws Exception {
		String file = withoutId(PROJECT, "P", milestones(withoutId(MILESTONE, "A")));
		TLObject project = importNew(file).get(0);
		List<TLObject> milestones = children(project, "milestones");
		assertEquals("P", project.tValueByName("name"));
		assertEquals(list("A"), names(milestones));

		assertEquals(list(project), importUpdate(
			withoutId(PROJECT, "P", value("note", "updated"),
				milestones(withoutId(MILESTONE, "A", value("note", "updated")), withoutId(MILESTONE, "B")))));

		assertEquals("updated", project.tValueByName("note"));
		assertEquals("updated", milestones.get(0).tValueByName("note"));
		assertEquals(list("A", "B"), names(children(project, "milestones")));
		assertSame(milestones.get(0), children(project, "milestones").get(0));
	}

	private List<TLObject> importNew(String... objects) throws Exception {
		return importWithoutProblems(false, objects);
	}

	private List<TLObject> importUpdate(String... objects) throws Exception {
		return importWithoutProblems(true, objects);
	}

	private List<TLObject> importWithoutProblems(boolean update, String... objects) throws Exception {
		List<TLObject> result = runImport(update, objects);
		assertFalse(messages().toString(), _log.hasEntries(Level.WARN));
		return result;
	}

	private List<TLObject> runImport(boolean update, String... objects) throws Exception {
		_log = new BufferingI18NLog();
		_importer = new XMLInstanceImporter(model(), ModelService.getInstance().getFactory());
		_importer.setLog(_log);
		_importer.addResolver(AccountResolver.KIND, new AccountResolver());
		_importer.setUpdateExisting(update);

		String xml = "<objects>" + String.join("", objects) + "</objects>";
		try (Transaction tx = begin()) {
			List<TLObject> result =
				_importer.importInstances(XMLInstanceImporter.loadConfig(CharacterContents.newContent(xml, "import.xml")));
			assertFalse(messages().toString(), _log.hasErrors());
			tx.commit();
			return result;
		}
	}

	private List<String> messages() {
		return _log.getEntries().stream().map(e -> e.getMessage() + ": " + e.getProblem()).toList();
	}

	private void assertAmbiguityWarning() {
		assertEquals(messages().toString(), 1, _log.getEntries().size());
		BufferingI18NLog.Entry entry = _log.getEntries().get(0);
		assertEquals(Level.WARN, entry.getLevel());
		assertEquals(com.top_logic.model.instance.importer.I18NConstants.AMBIGUOUS_CHILD__OWNER_ATTR_TYPE_ID_LOC,
			entry.getMessage().plain());
		Object[] arguments = entry.getMessage().arguments();
		assertEquals(MODULE + ":Project#milestones", arguments[1]);
		assertEquals(MODULE + ":" + MILESTONE, arguments[2]);
		assertEquals("A", arguments[3]);
	}

	private void assertDeleted(String type, TLObject object) {
		assertFalse("Not deleted.", object.tValid());
		for (TLObject other : all(type)) {
			assertFalse("Still in the database.", other.tId().equals(object.tId()));
		}
	}

	private static void set(TLObject object, String attribute, Object value) {
		try (Transaction tx = begin()) {
			object.tUpdateByName(attribute, value);
			tx.commit();
		}
	}

	private static Transaction begin() {
		return kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE);
	}

	private static TLClass type(String name) {
		return (TLClass) TLModelUtil.findType(model(), MODULE + ":" + name);
	}

	/** All committed objects of the given type and its subtypes. */
	private static List<TLObject> all(String type) {
		return MetaElementUtil.getAllInstancesOf(type(type), TLObject.class);
	}

	private static TLObject projectNamed(String name) {
		return all(PROJECT).stream().filter(p -> name.equals(p.tValueByName("name"))).findFirst().get();
	}

	private static List<TLObject> children(TLObject owner, String attribute) {
		List<TLObject> result = new ArrayList<>();
		for (Object child : (Collection<?>) owner.tValueByName(attribute)) {
			result.add((TLObject) child);
		}
		return result;
	}

	private static List<Object> names(List<TLObject> objects) {
		return objects.stream().map(o -> o.tValueByName("name")).toList();
	}

	private String project(String name, String... attributes) {
		return object(PROJECT, name, value("name", name) + String.join("", attributes));
	}

	private String milestone(String name, String... attributes) {
		return object(MILESTONE, name, value("name", name) + String.join("", attributes));
	}

	private String object(String type, String globalId, String... attributes) {
		return object("id" + _nextId++, type, globalId, String.join("", attributes));
	}

	/** A milestone that can be referenced by the given local ID. */
	private static String identified(String id, String name, String... attributes) {
		return object(id, MILESTONE, name, value("name", name) + String.join("", attributes));
	}

	private static String withoutId(String type, String name, String... attributes) {
		return "<object type='" + MODULE + ":" + type + "' global-id='" + name + "'>" + value("name", name)
			+ String.join("", attributes) + "</object>";
	}

	private static String object(String id, String type, String globalId, String contents) {
		return "<object id='" + id + "' type='" + MODULE + ":" + type + "' global-id='" + globalId + "'>" + contents
			+ "</object>";
	}

	private static String milestones(String... milestones) {
		return attribute("milestones", milestones);
	}

	private static String attribute(String name, String... values) {
		return "<attribute name='" + name + "'>" + String.join("", values) + "</attribute>";
	}

	private static String value(String name, String value) {
		return "<attribute name='" + name + "' value='" + value + "'/>";
	}

	private static String ref(String id) {
		return "<ref id='" + id + "'/>";
	}

	private static String globalRef(String milestone) {
		return "<global-ref kind='" + MODULE + ":" + MILESTONE + "' id='" + milestone + "'/>";
	}

	/**
	 * Adds the test model to the application model.
	 */
	private static Test setupModel(Test test) {
		return new ThreadContextSetup(test) {
			@Override
			protected void doSetUp() throws Exception {
				try (Transaction tx =
					PersistencyLayer.getKnowledgeBase().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
					DynamicModelService.extendModel(new AssertProtocol(), ModelService.getApplicationModel(),
						ModelService.getInstance().getFactory(),
						ClassRelativeBinaryContent.withSuffix(TestXMLInstanceImporterUpdate.class, "model.xml"));
					tx.commit();
				}
			}

			@Override
			protected void doTearDown() throws Exception {
				// The model stays in the knowledge base of the test.
			}
		};
	}

	public static Test suite() {
		return KBSetup.getSingleKBTest(TestXMLInstanceImporterUpdate.class,
			ServiceTestSetup.createStarterFactoryForModules(
				(testCase, suiteName) -> {
					TestSuite suite = new TestSuite(testCase);
					suite.setName(suiteName);
					return setupModel(suite);
				},
				getModules()));
	}

}
