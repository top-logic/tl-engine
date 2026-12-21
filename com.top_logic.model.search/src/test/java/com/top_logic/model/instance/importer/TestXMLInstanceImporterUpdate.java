/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.instance.importer;

import java.nio.charset.StandardCharsets;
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
import com.top_logic.basic.i18n.log.I18NLog;
import com.top_logic.basic.io.StreamUtilities;
import com.top_logic.basic.io.binary.BinaryDataSource;
import com.top_logic.basic.io.binary.ClassRelativeBinaryContent;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.logging.Level;
import com.top_logic.basic.util.ResKey;
import com.top_logic.element.meta.MetaElementUtil;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.KnowledgeBaseException;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLPrimitive;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.factory.TLFactory;
import com.top_logic.model.impl.TransientObjectFactory;
import com.top_logic.model.instance.exporter.ResolverByColumnAttribute;
import com.top_logic.model.instance.exporter.XMLInstanceExporter;
import com.top_logic.model.instance.importer.resolver.AccountResolver;
import com.top_logic.model.instance.importer.resolver.InstanceResolver;
import com.top_logic.model.instance.importer.schema.ObjectsConf;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.error.TopLogicException;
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

	private static final String TEAM = "Team";

	private int _nextId = 1;

	private BufferingI18NLog _log;

	private XMLInstanceImporter _importer;

	@Override
	protected void tearDown() throws Exception {
		try (Transaction tx = begin()) {
			for (String type : List.of(PROJECT, MILESTONE, TASK, TEAM)) {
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
		String file = project("P", attribute("tasks", task("t1", "T1")));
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

	/**
	 * Without update: references from new objects, before and after the description of an existing
	 * object, lead to its parts. The names of the parts are only unique within their owner.
	 */
	public void testReferenceIntoExistingObject() throws Exception {
		Person root = PersonManager.getManager().getRoot();
		String steps = attribute("steps", milestone("A"));
		List<TLObject> before = importNew(
			project("P1", milestones(milestone("A", steps), milestone("B"))),
			project("P2", milestones(milestone("A", steps), milestone("B"))));
		TLObject p1 = before.get(0);
		List<TLObject> milestones = children(p1, "milestones");
		TLObject step = children(milestones.get(0), "steps").get(0);
		int cntMilestones = all(MILESTONE).size();
		long revision = p1.tHandle().getLastUpdate();

		List<TLObject> result = importNew(
			project("Before", attribute("related", ref("s"), ref("a"))),
			project("P1", value("note", "from file"),
				attribute("account", "<global-ref kind='" + AccountResolver.KIND + "' id='" + root.getName()
					+ "' local-id='root'/>"),
				milestones(
					identified("b", "B", value("note", "from file")),
					identified("a", "A", attribute("steps", identified("s", "A"), identified("new", "New"))))),
			project("After", attribute("related", ref("a"), ref("b"), ref("s")), attribute("account", ref("root"))));

		assertEquals(list(step, milestones.get(0)), result.get(0).tValueByName("related"));
		assertSame(p1, result.get(1));
		assertEquals(list(milestones.get(0), milestones.get(1), step), result.get(2).tValueByName("related"));
		assertSame(root, result.get(2).tValueByName("account"));

		assertNull(p1.tValueByName("note"));
		assertNull(p1.tValueByName("account"));
		assertNull(milestones.get(1).tValueByName("note"));
		assertEquals(milestones, p1.tValueByName("milestones"));
		assertEquals(list(step), milestones.get(0).tValueByName("steps"));
		for (TLObject object : List.of(p1, milestones.get(0), milestones.get(1), step)) {
			assertEquals(revision, object.tHandle().getLastUpdate());
		}
		assertEquals(cntMilestones, all(MILESTONE).size());
	}

	/** An object described in a reference that is no composition is found by its global ID. */
	public void testReferenceToObjectInPlainReferenceOfExistingObject() throws Exception {
		List<TLObject> before = importNew(project("P1", milestones(milestone("A"))), project("P2"));
		TLObject milestone = children(before.get(0), "milestones").get(0);

		List<TLObject> result = importNew(
			project("P2", attribute("related", identified("a", "A"))),
			project("Q", attribute("related", ref("a"))));

		assertEquals(list(milestone), result.get(1).tValueByName("related"));
		assertEquals(list(), before.get(1).tValueByName("related"));
		assertEquals(1, all(MILESTONE).size());
	}

	public void testExistingObjectDescribedTwice() throws Exception {
		TLObject project = importNew(project("P", milestones(milestone("A"), milestone("B")))).get(0);

		List<TLObject> result = importNew(
			project("P", milestones(identified("a", "A"))),
			project("P", milestones(identified("a2", "A"), identified("b", "B"))),
			project("Q", attribute("related", ref("b"), ref("a"))),
			project("R", attribute("related", ref("a2"))));

		List<TLObject> milestones = children(project, "milestones");
		assertEquals(list(milestones.get(1), milestones.get(0)), result.get(2).tValueByName("related"));
		assertEquals(list(milestones.get(0)), result.get(3).tValueByName("related"));
	}

	public void testTransientReferenceIntoExistingObject() throws Exception {
		TLObject project = importNew(project("P", milestones(milestone("A")))).get(0);

		setUpImporter(false, TransientObjectFactory.INSTANCE);
		List<TLObject> result = _importer.importInstances(load(objects(
			project("P", milestones(identified("a", "A"))),
			project("Q", attribute("related", ref("a"))))));

		assertEquals(messages().toString(), 0, _log.getEntries().size());
		assertSame(project, result.get(0));
		assertTrue(result.get(1).tTransient());
		assertEquals(project.tValueByName("milestones"), result.get(1).tValueByName("related"));
		assertEquals(list(project), all(PROJECT));
	}

	/** A reference to a part that the existing object does not have names the reason. */
	public void testReferenceToMissingPart() throws Exception {
		importNew(
			project("P", milestones(milestone("A"), milestone("Twice"), milestone("Twice")),
				attribute("tasks", task("t", "T"))),
			project("Other", milestones(milestone("Moved"))));

		assertNoCounterpart(MILESTONE, "B", milestones(identified("x", "B")));
		assertNoCounterpart(MILESTONE, "Moved", milestones(identified("x", "Moved")));
		assertNoCounterpart(MILESTONE, "Twice", milestones(identified("x", "Twice")));
		assertNoCounterpart(MILESTONE, "A", milestones(identified("x", "A"), identified("y", "A")));
		assertNoCounterpart(MILESTONE, "C", milestones(milestone("B", attribute("steps", identified("x", "C")))));
		assertNoCounterpart(MILESTONE, "Unknown", attribute("related", identified("x", "Unknown")));
		assertNoCounterpart(TASK, null, attribute("tasks", task("x", "T")));
	}

	private void assertNoCounterpart(String type, String globalId, String attribute) throws Exception {
		TLObject project = projectNamed("P");
		Object milestones = project.tValueByName("milestones");
		Object tasks = project.tValueByName("tasks");
		int cntMilestones = all(MILESTONE).size();
		int cntTasks = all(TASK).size();
		long revision = project.tHandle().getLastUpdate();

		String reference = attribute(type.equals(TASK) ? "mainTask" : "related", ref("x"));
		for (boolean refFirst : new boolean[] { true, false }) {
			String skipped = project("P", value("note", "from file"), attribute);
			String referrer = project("Q", reference);

			setUpImporter(false, ModelService.getInstance().getFactory());
			try (Transaction tx = begin()) {
				_importer.importInstances(
					load(refFirst ? objects(referrer, skipped) : objects(skipped, referrer)));

				List<BufferingI18NLog.Entry> errors =
					_log.getEntries().stream().filter(e -> e.getLevel() == Level.ERROR).toList();
				assertEquals(messages().toString(), 1, errors.size());
				ResKey message = errors.get(0).getMessage();
				assertEquals(globalId == null
					? com.top_logic.model.instance.importer.I18NConstants.NO_COUNTERPART_IN_EXISTING_OBJECT__REF_LOC_TYPE_OBJLOC
					: com.top_logic.model.instance.importer.I18NConstants.NO_COUNTERPART_IN_EXISTING_OBJECT__REF_LOC_TYPE_ID_OBJLOC,
					message.plain());
				Object[] arguments = message.arguments();
				assertEquals("x", arguments[0]);
				assertEquals(MODULE + ":" + type, arguments[2]);
				if (globalId != null) {
					assertEquals(globalId, arguments[3]);
				}
				// Nothing is replaced, so there is no warning about it.
				assertFalse(messages().toString(), _log.getEntries().stream().anyMatch(
					e -> com.top_logic.model.instance.importer.I18NConstants.AMBIGUOUS_CHILD__OWNER_ATTR_TYPE_ID_LOC
						.equals(e.getMessage().plain())));

				// Committed only to check what the import has done.
				tx.commit();
			}

			assertNull(project.tValueByName("note"));
			assertEquals(milestones, project.tValueByName("milestones"));
			assertEquals(tasks, project.tValueByName("tasks"));
			assertEquals(revision, project.tHandle().getLastUpdate());
			assertEquals(cntMilestones, all(MILESTONE).size());
			assertEquals(cntTasks, all(TASK).size());
			delete(projectNamed("Q"));
		}
	}

	public void testUnknownReference() throws Exception {
		importNew(project("P"));

		setUpImporter(false, TransientObjectFactory.INSTANCE);
		_importer.importInstances(load(objects(project("P"), project("Q", attribute("related", ref("x"))))));

		assertEquals(messages().toString(), 1, _log.getEntries().size());
		assertEquals(com.top_logic.model.instance.importer.I18NConstants.UNRESOLVED_REFERENCE__ID_LOC,
			_log.getEntries().get(0).getMessage().plain());
	}

	/** Content that nobody refers to is neither looked up nor reported, even if it is missing. */
	public void testUnreferencedContentIsNotResolved() throws Exception {
		importNew(project("P", milestones(milestone("Twice"), milestone("Twice"))));

		setUpImporter(false, ModelService.getInstance().getFactory());
		_importer.addResolver(MODULE + ":" + MILESTONE, new InstanceResolver() {
			@Override
			public TLObject resolve(I18NLog log, Object context, String kind, String id) {
				throw new AssertionError("Must not look up: " + id);
			}

			@Override
			public String buildId(TLObject obj) {
				throw new AssertionError("Must not identify: " + obj);
			}
		});
		try (Transaction tx = begin()) {
			_importer.importInstances(load(objects(
				project("P",
					milestones(milestone("Twice"), identified("b", "B", attribute("next", ref("b")))),
					attribute("tasks", task("t", "T")),
					attribute("mainTask", ref("t")),
					attribute("related", globalRef("Missing"), ref("b"), ref("unknown"))),
				project("Q"))));
			tx.commit();
		}

		assertEquals(messages().toString(), 0, _log.getEntries().size());
	}

	/** A top-level reference delivers the existing part, or nothing, if there is none. */
	public void testTopLevelReferenceIntoExistingObject() throws Exception {
		TLObject project = importNew(project("P", milestones(milestone("A")), attribute("tasks", task("t", "T")))).get(0);

		List<TLObject> result = importNew(
			project("P", milestones(identified("a", "A"), identified("b", "B")), attribute("tasks", task("t", "T"))),
			ref("a"), ref("b"), ref("t"));

		assertEquals(list(project, children(project, "milestones").get(0), null, null), result);
		assertEquals(messages().toString(), 0, _log.getEntries().size());
	}

	/** Without update: a new owner gets its own parts, the existing ones stay where they are. */
	public void testNewOwnerDoesNotTakePartsOfExistingObject() throws Exception {
		TLObject p1 = importNew(project("P1", milestones(milestone("A", value("note", "old"))),
			attribute("closing", milestone("End")))).get(0);
		TLObject oldPart = children(p1, "milestones").get(0);
		TLObject oldClosing = (TLObject) p1.tValueByName("closing");

		List<TLObject> result = importNew(
			project("Q", attribute("related", ref("a"), ref("end"))),
			project("P2", milestones(identified("a", "A", value("note", "new"))),
				attribute("closing", identified("end", "End"))));

		assertEquals(messages().toString(), 0, _log.getEntries().size());
		assertEquals(list(oldPart), p1.tValueByName("milestones"));
		assertSame(oldClosing, p1.tValueByName("closing"));
		assertEquals("old", oldPart.tValueByName("note"));

		TLObject newPart = children(result.get(1), "milestones").get(0);
		TLObject newClosing = (TLObject) result.get(1).tValueByName("closing");
		assertNotSame(oldPart, newPart);
		assertNotSame(oldClosing, newClosing);
		assertEquals("new", newPart.tValueByName("note"));
		assertEquals(list(newPart, newClosing), result.get(0).tValueByName("related"));
		assertEquals(4, all(MILESTONE).size());
	}

	/** An object that is part of nothing becomes part of a new owner. */
	public void testNewOwnerTakesFreeObject() throws Exception {
		TLObject free = importNew(milestone("A")).get(0);

		TLObject project = importNew(project("P", milestones(milestone("A")))).get(0);

		assertEquals(list(free), project.tValueByName("milestones"));
		assertEquals(list(free), all(MILESTONE));
	}

	/**
	 * Owners in the same file do not share parts, also if the resolver finds objects of the running
	 * import, and if the value of the first owner is not stored yet.
	 */
	public void testSamePartInSeveralNewOwners() throws Exception {
		for (boolean delayed : new boolean[] { false, true }) {
			String suffix = delayed ? "-delayed" : "";
			String part = "A" + suffix;
			setUpImporter(false, ModelService.getInstance().getFactory());
			_importer.addResolver(MODULE + ":" + MILESTONE, new InstanceResolver() {
				@Override
				public TLObject resolve(I18NLog log, Object context, String kind, String id) {
					return _importer.getAllImportedObjects().stream()
						.filter(o -> o.tType() == type(MILESTONE) && id.equals(buildId(o))).findFirst().orElse(null);
				}

				@Override
				public String buildId(TLObject obj) {
					return (String) obj.tValueByName("name");
				}
			});
			List<TLObject> result;
			try (Transaction tx = begin()) {
				result = _importer.importInstances(load(objects(
					project("P1" + suffix, delayed ? milestones(milestone(part), ref("c")) : milestones(milestone(part))),
					project("P2" + suffix, milestones(milestone(part), milestone(part))),
					identified("c", "C" + suffix))));
				tx.commit();
			}

			assertEquals(messages().toString(), 0, _log.getEntries().size());
			assertEquals(delayed ? list(part, "C" + suffix) : list(part), names(children(result.get(0), "milestones")));
			List<TLObject> second = children(result.get(1), "milestones");
			assertEquals(list(part, part), names(second));
			assertNotSame(second.get(0), second.get(1));
			assertFalse(second.contains(children(result.get(0), "milestones").get(0)));
		}
	}

	public void testTransientOwnerGetsOwnParts() throws Exception {
		TLObject p1 = importNew(project("P1", milestones(milestone("A")))).get(0);
		TLObject oldPart = children(p1, "milestones").get(0);

		setUpImporter(false, TransientObjectFactory.INSTANCE);
		TLObject p2 = _importer.importInstances(load(objects(project("P2", milestones(milestone("A")))))).get(0);

		assertEquals(messages().toString(), 0, _log.getEntries().size());
		TLObject newPart = children(p2, "milestones").get(0);
		assertNotSame(oldPart, newPart);
		assertTrue(newPart.tTransient());
		assertEquals(list(oldPart), p1.tValueByName("milestones"));
	}

	/** The name of a group is unique in the database: no second group can be created. */
	public void testPartWithUniqueDatabaseKey() throws Exception {
		String group = "TestXMLInstanceImporterUpdate";
		TLObject team = runTeamImport("T1", group);
		assertEquals(messages().toString(), 0, _log.getEntries().size());
		Object groups = team.tValueByName("groups");

		try {
			runTeamImport("T2", group);
			fail("Must not create a second group.");
		} catch (KnowledgeBaseException ex) {
			// The database refuses the group the import has reported.
		}

		assertEquals(messages().toString(), 1, _log.getEntries().size());
		BufferingI18NLog.Entry entry = _log.getEntries().get(0);
		assertEquals(Level.ERROR, entry.getLevel());
		assertEquals(com.top_logic.model.instance.importer.I18NConstants.KEY_OF_PART_NOT_UNIQUE__TYPE_ID_LOC_OWNER,
			entry.getMessage().plain());
		assertEquals("tl.accounts:Group", entry.getMessage().arguments()[0]);
		assertEquals(group, entry.getMessage().arguments()[1]);
		assertEquals(groups, team.tValueByName("groups"));
		assertEquals(list(team), all(TEAM));
	}

	private TLObject runTeamImport(String team, String group) throws Exception {
		setUpImporter(false, ModelService.getInstance().getFactory());
		TLStructuredTypePart name = (TLStructuredTypePart) TLModelUtil.findPart(model(), "tl.accounts:Group#name");
		_importer.addResolver("tl.accounts:Group",
			new ResolverByColumnAttribute(name, (TLPrimitive) name.getType(), "Group", "name"));
		try (Transaction tx = begin()) {
			TLObject result = _importer.importInstances(load(objects(
				"<object type='" + MODULE + ":" + TEAM + "'>" + value("name", team)
					+ attribute("groups", "<object type='tl.accounts:Group' global-id='" + group + "'>"
						+ value("name", group) + "</object>")
					+ "</object>"))).get(0);
			tx.commit();
			return result;
		}
	}

	/** A reference in a composition must not add an object to a second container. */
	public void testReferenceToPartOfOtherObject() throws Exception {
		importNew(project("P1", milestones(milestone("A"))));

		for (TLFactory factory : List.of(ModelService.getInstance().getFactory(), TransientObjectFactory.INSTANCE)) {
			assertOtherContainer(false, factory, "A", "P2", "P1", project("P2", milestones(globalRef("A"))));
			assertOtherContainer(false, factory, "A", "P2", "P1",
				project("P1", milestones(identified("a", "A"))), project("P2", milestones(ref("a"))));
			assertOtherContainer(false, factory, "A", "P2", "P1",
				project("P2", attribute("closing", ref("a"))), project("P1", milestones(identified("a", "A"))));

			// Both owners are new.
			assertOtherContainer(false, factory, "N", "P3", "P2",
				identified("n", "N"), project("P2", milestones(ref("n"))), project("P3", milestones(ref("n"))));
			assertOtherContainer(false, factory, "N", "P2", "P3",
				project("P2", milestones(ref("n"))), project("P3", milestones(identified("n", "N"))));
			assertOtherContainer(false, factory, "N", "P2", "P2",
				project("P2", milestones(identified("n", "N")), attribute("closing", ref("n"))));
		}

		TLFactory factory = ModelService.getInstance().getFactory();
		assertOtherContainer(true, factory, "A", "P2", "P1", project("P2", milestones(globalRef("A"))));
		assertOtherContainer(true, factory, "A", "P2", "P1",
			project("P2", milestones(globalRef("A"))), project("P1", milestones(milestone("A"))));
		assertOtherContainer(true, factory, "A", "P2", "P1",
			project("P1", milestones(identified("a", "A"))), project("P2", milestones(ref("a"))));
		// Removed from its container, but added to two others.
		assertOtherContainer(true, factory, "A", "P3", "P2", project("P1", attribute("milestones")),
			project("P2", milestones(globalRef("A"))), project("P3", milestones(globalRef("A"))));
	}

	private void assertOtherContainer(boolean update, TLFactory factory, String part, String newOwner,
			String currentOwner, String... objects) throws Exception {
		setUpImporter(update, factory);
		try (Transaction tx = begin()) {
			_importer.importInstances(load(objects(objects)));
			// Not committed.
		}

		assertEquals(messages().toString(), 1, _log.getEntries().size());
		BufferingI18NLog.Entry entry = _log.getEntries().get(0);
		assertEquals(Level.ERROR, entry.getLevel());
		assertEquals(com.top_logic.model.instance.importer.I18NConstants.PART_HAS_OTHER_CONTAINER__OBJ_TYPE_LOC_OWNER_CURRENT,
			entry.getMessage().plain());
		Object[] arguments = entry.getMessage().arguments();
		assertEquals(part, arguments[0]);
		assertEquals(MODULE + ":" + MILESTONE, arguments[1]);
		assertTrue(arguments[2].toString(), arguments[2].toString().contains("import.xml"));
		assertEquals(newOwner, arguments[3]);
		assertEquals(currentOwner, arguments[4]);
	}

	/** An object is moved by a local reference, if it is removed from its container. */
	public void testMoveByLocalReference() throws Exception {
		TLObject p1 = importNew(project("P1", milestones(milestone("A"), milestone("B")))).get(0);
		List<TLObject> before = children(p1, "milestones");

		List<TLObject> result = importUpdate(
			project("P2", milestones(ref("a"))),
			identified("a", "A"),
			project("P1", attribute("closing", globalRef("B")), attribute("milestones")));

		assertEquals(list(before.get(0)), result.get(0).tValueByName("milestones"));
		assertEquals(list(), p1.tValueByName("milestones"));
		assertSame(before.get(1), p1.tValueByName("closing"));
		assertEquals(2, all(MILESTONE).size());
	}

	/** An object would be deleted together with its container, although it is referenced elsewhere. */
	public void testReferenceToPartOfDeletedObject() throws Exception {
		importNew(project("P1", milestones(milestone("A", attribute("steps", milestone("S"))))));

		assertOtherContainer(true, ModelService.getInstance().getFactory(), "S", "P2", "A",
			project("P1", attribute("milestones")), project("P2", milestones(globalRef("S"))));
	}

	public void testTopLevelForwardsReference() throws Exception {
		List<TLObject> result = importNew(ref("a"), project("P", milestones(identified("a", "A"))));

		assertEquals(children(result.get(1), "milestones").get(0), result.get(0));
	}

	public void testUnknownTopLevelReference() throws Exception {
		setUpImporter(false, TransientObjectFactory.INSTANCE);
		List<TLObject> result = _importer.importInstances(load(objects(ref("x"), project("P"))));

		assertNull(result.get(0));
		assertNotNull(result.get(1));
		assertEquals(messages().toString(), 1, _log.getEntries().size());
		assertEquals(com.top_logic.model.instance.importer.I18NConstants.UNRESOLVED_REFERENCE__ID_LOC,
			_log.getEntries().get(0).getMessage().plain());
	}

	/** An object is exported with its values, also if it is referenced before its container. */
	public void testExportReferenceBeforePart() throws Exception {
		importNew(
			project("P", milestones(
				identified("a", "A", value("note", "note A"), attribute("next", ref("b"))),
				identified("b", "B", value("note", "note B"), attribute("next", ref("a"))))),
			project("Q", attribute("related", ref("b"), ref("a"))));

		String xml = export(projectNamed("Q"), projectNamed("P"));
		assertTrue(xml, xml.contains("note A"));
		assertTrue(xml, xml.contains("note B"));
		assertFalse(xml, xml.contains("<global-ref"));

		// Referencing object is created while the referenced parts exist.
		TLObject project = projectNamed("P");
		List<TLObject> milestones = children(project, "milestones");
		delete(projectNamed("Q"));
		importXml(false, xml);
		assertEquals(milestones, project.tValueByName("milestones"));
		assertExported();

		set(milestones.get(0), "note", "changed");
		importXml(true, xml);
		assertEquals(milestones, project.tValueByName("milestones"));
		assertExported();

		importXml(false, xml);
		assertExported();

		delete(projectNamed("P"));
		delete(projectNamed("Q"));
		assertEquals(list(), all(MILESTONE));
		importXml(false, xml);
		assertExported();
	}

	private static void assertExported() {
		List<TLObject> milestones = children(projectNamed("P"), "milestones");
		assertEquals(list("A", "B"), names(milestones));
		TLObject a = milestones.get(0);
		TLObject b = milestones.get(1);
		assertEquals("note A", a.tValueByName("note"));
		assertEquals("note B", b.tValueByName("note"));
		assertSame(b, a.tValueByName("next"));
		assertSame(a, b.tValueByName("next"));
		assertEquals(list(b, a), projectNamed("Q").tValueByName("related"));
		assertEquals(2, all(PROJECT).size());
		assertEquals(2, all(MILESTONE).size());
	}

	/** Objects that are not part of the export are written as global reference once. */
	public void testExportOnlyReferencedObject() throws Exception {
		importNew(
			project("P", milestones(identified("a", "A"), identified("b", "B"))),
			project("Q", attribute("related", ref("a"), ref("b")), milestones(milestone("C", attribute("next", ref("a"))))));

		String xml = export(projectNamed("Q"));
		assertEquals(
			"<object id=1 global-id=Q type=Project>"
				+ "<attribute name=name value=Q/><attribute name=note value=/><attribute name=budget value=/>"
				+ "<attribute name=account/>"
				+ "<attribute name=related><global-ref id=A kind=Milestone local-id=2/>"
				+ "<global-ref id=B kind=Milestone local-id=3/></attribute>"
				+ "<attribute name=milestones><object id=4 global-id=C type=Milestone>"
				+ "<attribute name=name value=C/><attribute name=note value=/>"
				+ "<attribute name=next><ref id=2/></attribute><attribute name=steps/></object></attribute>"
				+ "<attribute name=closing/><attribute name=mainTask/><attribute name=tasks/></object>",
			normalize(xml));
	}

	public void testExportReferencedObjectWithoutResolver() throws Exception {
		importNew(
			project("P", attribute("mainTask", ref("t")), attribute("tasks", task("t", "T"))),
			project("Q", attribute("mainTask", ref("t"))));

		try {
			export(projectNamed("Q"));
			fail("Must report the task that is not part of the export.");
		} catch (TopLogicException ex) {
			assertEquals(
				com.top_logic.model.instance.exporter.I18NConstants.REFERENCED_OBJECT_NOT_INCLUDED__TYPE_ATTR,
				ex.getErrorKey().plain());
		}

		String xml = export(projectNamed("Q"), projectNamed("P"));
		assertTrue(xml, xml.contains("value=\"T\""));
	}

	private static String export(TLObject... objects) throws Exception {
		BinaryDataSource data = new XMLInstanceExporter().exportInstances("export.objects.xml", List.of(objects));
		return new String(StreamUtilities.readStreamContents(data.toData()), StandardCharsets.UTF_8);
	}

	/** The objects of the given file without white space, quotes and module name. */
	private static String normalize(String xml) {
		String contents = xml.substring(xml.indexOf("<object "), xml.lastIndexOf("</objects>"));
		return contents.replaceAll(">\\s+<", "><").replaceAll("\\s+", " ").replaceAll(" ?(/?>)", "$1")
			.replace("\"", "").replace(MODULE + ":", "").trim();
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
		return importXml(update, objects(objects));
	}

	private List<TLObject> importXml(boolean update, String xml) throws Exception {
		setUpImporter(update, ModelService.getInstance().getFactory());
		try (Transaction tx = begin()) {
			List<TLObject> result = _importer.importInstances(load(xml));
			assertFalse(messages().toString(), _log.hasErrors());
			tx.commit();
			return result;
		}
	}

	private void setUpImporter(boolean update, TLFactory factory) {
		_log = new BufferingI18NLog();
		_importer = new XMLInstanceImporter(model(), factory);
		_importer.setLog(_log);
		_importer.addResolver(AccountResolver.KIND, new AccountResolver());
		_importer.setUpdateExisting(update);
	}

	private static ObjectsConf load(String xml) throws Exception {
		return XMLInstanceImporter.loadConfig(CharacterContents.newContent(xml, "import.xml"));
	}

	private static String objects(String... objects) {
		return "<objects>" + String.join("", objects) + "</objects>";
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

	private static String task(String id, String name) {
		return "<object id='" + id + "' type='" + MODULE + ":" + TASK + "'>" + value("name", name) + "</object>";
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
