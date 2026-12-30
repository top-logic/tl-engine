/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.layout.view.form.RowSetProbe;
import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.base.locking.handler.NoTokenHandling;
import com.top_logic.element.meta.MetaElementUtil;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.model.TLObject;
import com.top_logic.model.impl.TransientObjectFactory;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests that a save moves a part that it takes out of one composition and adds to another one:
 * the part is neither deleted, nor is the right to delete it asked, whichever buffer is stored
 * first. A part no other composition of the save holds is still deleted.
 *
 * <p>
 * The compositions of the module {@value #MOVE_MODULE} cover the storages of a composition: in a
 * link table, and in the row of the part.
 * </p>
 *
 * <p>
 * No role may delete a report, which makes the reports tell a move from a delete.
 * </p>
 */
public class TestMoveBetweenCompositions extends AbstractModelAccessTest {

	/** Module whose compositions use the different storages. */
	private static final String MOVE_MODULE = "TestViewCompositionMove";

	private static final String HOLDER = MOVE_MODULE + TLModelUtil.QUALIFIED_NAME_SEPARATOR + "Holder";

	private static final String LINK_PART = MOVE_MODULE + TLModelUtil.QUALIFIED_NAME_SEPARATOR + "LinkPart";

	private static final String ROW_PART = MOVE_MODULE + TLModelUtil.QUALIFIED_NAME_SEPARATOR + "RowPart";

	/** Compositions of a holder stored in link tables. */
	private static final List<String> LINK_COMPOSITIONS = List.of("linkList", "linkSet", "linkSingle", "linkOther");

	/** Compositions of a holder stored in the row of the part. */
	private static final List<String> ROW_COMPOSITIONS = List.of("rowList", "rowSet", "rowSingle", "rowOther");

	private static final String REPORT = "Report";

	private static final String REPORTS = "reports";

	/** Composition of tasks of a project. */
	private static final String OPEN_TASKS = "openTasks";

	/** Another composition of tasks of a project. */
	private static final String CLOSED_TASKS = "closedTasks";

	/** The project's report, which nobody may delete. */
	private TLObject _report;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_report = newPart(_project, REPORTS, REPORT);
	}

	@Override
	protected void tearDown() throws Exception {
		_report = null;
		super.tearDown();
	}

	// -- The storages of a composition --

	/**
	 * A part moves from each composition of an object to each composition of another one, and to each
	 * other composition of the same object, stored in link tables.
	 */
	public void testMoveInLinkTables() {
		checkMoves(LINK_COMPOSITIONS, LINK_PART);
	}

	/**
	 * A part moves from each composition of an object to each composition of another one, and to each
	 * other composition of the same object, stored in the row of the part.
	 */
	public void testMoveInPartRows() {
		checkMoves(ROW_COMPOSITIONS, ROW_PART);
	}

	private void checkMoves(List<String> compositions, String partType) {
		becomeUser(_root);
		for (String from : compositions) {
			for (String to : compositions) {
				for (boolean sourceFirst : new boolean[] { true, false }) {
					checkMove(partType, from, to, sourceFirst);
					if (!from.equals(to)) {
						checkMoveWithinObject(partType, from, to);
					}
				}
			}
		}
	}

	private void checkMove(String partType, String from, String to, boolean sourceFirst) {
		String message = from + " -> " + to + (sourceFirst ? ", source first" : ", target first");
		TLObject source = newObject(HOLDER, "source");
		TLObject target = newObject(HOLDER, "target");
		TLObject part = newObject(partType, "part");
		put(source, from, part);

		EditLevel level = new EditLevel();
		TLObject sourceBuffer = level.buffer(source);
		TLObject targetBuffer = level.buffer(target);
		sourceBuffer.tUpdateByName(from, value(source, from, List.of()));
		targetBuffer.tUpdateByName(to, value(target, to, List.of(part)));
		storeEach(sourceFirst ? List.of(sourceBuffer, targetBuffer) : List.of(targetBuffer, sourceBuffer));

		assertHeld(message, part, target, to);
		assertEquals(message, List.of(), contents(source, from));
	}

	private void checkMoveWithinObject(String partType, String from, String to) {
		String message = "within an object: " + from + " -> " + to;
		TLObject holder = newObject(HOLDER, "holder");
		TLObject part = newObject(partType, "part");
		put(holder, from, part);

		TLObject buffer = new EditLevel().buffer(holder);
		buffer.tUpdateByName(to, value(holder, to, List.of(part)));
		buffer.tUpdateByName(from, value(holder, from, List.of()));
		storeEach(List.of(buffer));

		assertHeld(message, part, holder, to);
		assertEquals(message, List.of(), contents(holder, from));
	}

	/**
	 * Two objects swap the single part each of them holds.
	 */
	public void testSwap() {
		becomeUser(_root);
		checkSwap("linkSingle", LINK_PART);
		checkSwap("rowSingle", ROW_PART);
	}

	private void checkSwap(String composition, String partType) {
		TLObject first = newObject(HOLDER, "first");
		TLObject second = newObject(HOLDER, "second");
		TLObject part1 = newObject(partType, "part 1");
		TLObject part2 = newObject(partType, "part 2");
		put(first, composition, part1);
		put(second, composition, part2);

		EditLevel level = new EditLevel();
		TLObject firstBuffer = level.buffer(first);
		TLObject secondBuffer = level.buffer(second);
		firstBuffer.tUpdateByName(composition, part2);
		secondBuffer.tUpdateByName(composition, part1);
		storeEach(List.of(firstBuffer, secondBuffer));

		assertHeld(composition, part2, first, composition);
		assertHeld(composition, part1, second, composition);
	}

	/**
	 * A single part that is replaced by a moved one is deleted, held by no composition anymore.
	 */
	public void testReplacedPartDeleted() {
		becomeUser(_root);
		TLObject source = newObject(HOLDER, "source");
		TLObject target = newObject(HOLDER, "target");
		TLObject moved = newObject(LINK_PART, "moved");
		TLObject replaced = newObject(LINK_PART, "replaced");
		put(source, "linkList", moved);
		put(target, "linkSingle", replaced);

		EditLevel level = new EditLevel();
		TLObject sourceBuffer = level.buffer(source);
		TLObject targetBuffer = level.buffer(target);
		sourceBuffer.tUpdateByName("linkList", List.of());
		targetBuffer.tUpdateByName("linkSingle", moved);
		storeEach(List.of(targetBuffer, sourceBuffer));

		assertHeld("moved", moved, target, "linkSingle");
		assertFalse(replaced.tValid());
	}

	// -- The parts of a save and its objects --

	/**
	 * A part moves into an object created by the same save, whichever buffer is stored first.
	 */
	public void testMoveIntoNewObject() {
		becomeUser(_responsible);
		for (boolean sourceFirst : new boolean[] { true, false }) {
			TLObject report = _report;
			EditLevel level = new EditLevel();
			TLObject source = new TLObjectOverlay(_project);
			source.tUpdateByName(REPORTS, List.of());
			TLObject target = new TLObjectOverlay(_project);
			TLObject newTask = level.create(type(TASK), _project);
			newTask.tUpdateByName(NAME, "new");
			newTask.tUpdateByName(REPORTS, List.of(report));
			target.tUpdateByName(TASKS, List.of(_task, newTask));

			storeEach(sourceFirst ? List.of(source, target) : List.of(target, source));

			TLObject created = (TLObject) ((List<?>) _project.tValueByName(TASKS)).get(1);
			assertHeld("new container", report, created, REPORTS);
			assertEquals(List.of(), _project.tValueByName(REPORTS));

			// Back to the state before.
			TLObject task = level.buffer(created);
			task.tUpdateByName(REPORTS, List.of());
			TLObject project = level.buffer(_project);
			project.tUpdateByName(REPORTS, List.of(report));
			project.tUpdateByName(TASKS, List.of(_task));
			storeEach(List.of(project, task));
			assertHeld("back", report, _project, REPORTS);
			assertFalse("The task is taken out and deleted.", created.tValid());
		}
	}

	/**
	 * The composition added to may hold the part through the buffer editing it, whose changes are
	 * stored as well.
	 */
	public void testMoveOfEditedPart() {
		becomeUser(_responsible);
		EditLevel level = new EditLevel();
		TLObject reportBuffer = level.buffer(_report);
		reportBuffer.tUpdateByName(NAME, "changed");
		TLObject project = level.buffer(_project);
		TLObject task = level.buffer(_task);
		project.tUpdateByName(REPORTS, List.of());
		task.tUpdateByName(REPORTS, List.of(reportBuffer));
		storeEach(List.of(project, task));

		assertHeld("edited part", _report, _task, REPORTS);
		assertEquals("changed", _report.tValueByName(NAME));
	}

	/**
	 * A part leaves a container that the same save deletes: it survives the delete.
	 */
	public void testMoveOutOfDeletedContainer() {
		TLObject taskReport = newPart(_task, REPORTS, REPORT);
		becomeUser(_responsible);
		EditLevel level = new EditLevel();
		TLObject project = level.buffer(_project);
		project.tUpdateByName(TASKS, List.of());
		project.tUpdateByName(REPORTS, List.of(_report, taskReport));
		storeEach(List.of(project));

		assertFalse(_task.tValid());
		assertHeld("part of a deleted container", taskReport, _project, REPORTS);
		assertEquals(List.of(_report, taskReport), _project.tValueByName(REPORTS));
	}

	/**
	 * A part whose place among the parts of a changed composition stays is not taken for a moved one.
	 */
	public void testOrderChanged() {
		becomeUser(_root);
		TLObject holder = newObject(HOLDER, "holder");
		TLObject part1 = newObject(ROW_PART, "part 1");
		TLObject part2 = newObject(ROW_PART, "part 2");
		TLObject part3 = newObject(ROW_PART, "part 3");
		put(holder, "rowList", part1, part2, part3);

		TLObject buffer = new EditLevel().buffer(holder);
		buffer.tUpdateByName("rowList", List.of(part3, part1));
		BufferSave save = new BufferSave();
		save.add(List.of(buffer), null, null);
		assertNull(save.place(part1));
		storeEach(List.of(buffer));

		assertEquals(List.of(part3, part1), contents(holder, "rowList"));
		assertFalse(part2.tValid());
	}

	// -- Rights --

	/**
	 * A part taken out and held nowhere needs the right to delete it, a moved one does not. The
	 * check before the save tells them apart as well.
	 */
	public void testNoDeleteRight() {
		becomeUser(_responsible);
		EditLevel level = new EditLevel();
		TLObject project = level.buffer(_project);
		project.tUpdateByName(REPORTS, List.of());
		assertStoreFails(List.of(project));
		assertCheckFails(List.of(project));
		assertHeld("refused", _report, _project, REPORTS);

		TLObject task = level.buffer(_task);
		task.tUpdateByName(REPORTS, List.of(_report));
		check(List.of(project, task));
		storeEach(List.of(project, task));
		assertHeld("moved", _report, _task, REPORTS);
	}

	/**
	 * The right to write the composition the part is taken out of is needed, whether its buffer
	 * takes the part out or only the other composition holds it.
	 */
	public void testNoWriteRightOnSource() {
		TLObject stepA = newPart(_project, STEPS, STEP);
		TLObject item = newPart(stepA, LOCKED_ITEMS, ITEM);
		becomeUser(_responsible);
		EditLevel level = new EditLevel();
		TLObject target = level.buffer(stepA);
		target.tUpdateByName(ITEMS, List.of(item));
		assertCheckFails(List.of(target));
		assertStoreFails(List.of(target));

		TLObject source = new TLObjectOverlay(stepA);
		source.tUpdateByName(LOCKED_ITEMS, List.of());
		assertStoreFails(List.of(target, source));
		assertStoreFails(List.of(source, target));
		assertHeld("refused", item, stepA, LOCKED_ITEMS);
	}

	/**
	 * The right to write the composition the part is added to is needed.
	 */
	public void testNoWriteRightOnTarget() {
		TLObject stepA = newPart(_project, STEPS, STEP);
		TLObject item = newPart(stepA, ITEMS, ITEM);
		becomeUser(_responsible);
		TLObject buffer = new EditLevel().buffer(stepA);
		buffer.tUpdateByName(ITEMS, List.of());
		buffer.tUpdateByName(LOCKED_ITEMS, List.of(item));
		assertCheckFails(List.of(buffer));
		assertStoreFails(List.of(buffer));
		assertHeld("refused", item, stepA, ITEMS);
	}

	/**
	 * An approval rule refusing to modify the container refuses to move a part out of it, also when
	 * no buffer takes the part out.
	 */
	public void testSourceVetoed() {
		TLObject frozen = newOwnProject(FROZEN);
		becomeUser(_responsible);
		TLObject target = new EditLevel().buffer(frozen);
		target.tUpdateByName(REPORTS, List.of(_report));
		assertVetoed("The project is frozen.", () -> check(List.of(target)));

		becomeUser(_root);
		TLObject report = newPart(frozen, REPORTS, REPORT);
		becomeUser(_responsible);
		TLObject task = new EditLevel().buffer(_task);
		task.tUpdateByName(REPORTS, List.of(report));
		assertVetoed("The project is frozen.", () -> check(List.of(task)));
		assertVetoed("The project is frozen.", () -> {
			try (Transaction tx = kb().beginTransaction()) {
				BufferSave.save(task);
				tx.commit();
			}
		});
		assertHeld("refused", report, frozen, REPORTS);
	}

	// -- The save of a form --

	/**
	 * A row taken out of a table of the form and added to a composition of the form's object by the
	 * form itself is moved, although nobody may delete it.
	 */
	public void testRowMovedToFormObject() {
		TLObject taskReport = newPart(_task, REPORTS, REPORT);
		becomeUser(_responsible);
		FormControl form = newForm(_project);
		RowSetProbe tasks = new RowSetProbe(reactContext(), form, TASKS);
		tasks.init();
		RowSetProbe reports = new RowSetProbe(reactContext(), form, REPORTS);
		reports.init();
		assertTrue(form.enterEditMode());

		TLObject taskRow = tasks.session().findRow(_task);
		taskRow.tUpdateByName(REPORTS, List.of(taskReport, _report));
		reports.removeRow(reports.session().findRow(_report));
		taskRow.tUpdateByName(REPORTS, List.of(taskReport, _report));
		form.executeSave();

		assertFalse(form.isEditMode());
		assertHeld("moved to a row", _report, _task, REPORTS);
		assertEquals(List.of(), _project.tValueByName(REPORTS));
		assertEquals(List.of(taskReport, _report), _task.tValueByName(REPORTS));

		// And back, out of a row that the save deletes.
		assertTrue(form.enterEditMode());
		form.getOverlay().tUpdateByName(REPORTS, List.of(_report, taskReport));
		tasks.removeRow(tasks.session().findRow(_task));
		form.executeSave();

		assertFalse(form.isEditMode());
		assertFalse(_task.tValid());
		assertEquals(List.of(_report, taskReport), _project.tValueByName(REPORTS));
	}

	/**
	 * A new row that is taken out of its table and added to another composition of the save is
	 * created there, and only there.
	 */
	public void testNewObjectMoved() {
		becomeUser(_responsible);
		FormControl form = newForm(_project);
		RowSetProbe tasks = new RowSetProbe(reactContext(), form, TASKS);
		tasks.init();
		RowSetProbe reports = new RowSetProbe(reactContext(), form, REPORTS);
		reports.init();
		assertTrue(form.enterEditMode());
		TLObject newReport = reports.addRowOfType(type(REPORT));
		newReport.tUpdateByName(NAME, "new report");

		tasks.session().findRow(_task).tUpdateByName(REPORTS, List.of(newReport));
		form.getOverlay().tUpdateByName(REPORTS, List.of(_report));
		form.executeSave();

		assertFalse(form.isEditMode());
		assertEquals(List.of(_report), _project.tValueByName(REPORTS));
		TLObject created = (TLObject) ((List<?>) _task.tValueByName(REPORTS)).get(0);
		assertEquals("new report", created.tValueByName(NAME));
		assertHeld("new", created, _task, REPORTS);
		assertEquals(Set.of(_report, created),
			Set.copyOf(MetaElementUtil.getAllDirectInstancesOf(type(REPORT), TLObject.class)));
	}

	/**
	 * A new row that the form's object takes out of the composition of the table and adds to another
	 * one of its compositions stays there.
	 */
	public void testNewObjectMovedWithinFormObject() {
		becomeUser(_responsible);
		FormControl form = newForm(_project);
		RowSetProbe openTasks = new RowSetProbe(reactContext(), form, OPEN_TASKS);
		openTasks.init();
		assertTrue(form.enterEditMode());
		TLObject newTask = openTasks.addRowOfType(type(TASK));
		newTask.tUpdateByName(NAME, "new task");

		form.getOverlay().tUpdateByName(CLOSED_TASKS, List.of(newTask));
		form.getOverlay().tUpdateByName(OPEN_TASKS, List.of());
		assertEquals(List.of(), openTasks.session().currentRows());
		form.executeSave();

		assertFalse(form.isEditMode());
		assertEquals(List.of(), _project.tValueByName(OPEN_TASKS));
		TLObject created = (TLObject) ((List<?>) _project.tValueByName(CLOSED_TASKS)).get(0);
		assertEquals("new task", created.tValueByName(NAME));
		assertHeld("new", created, _project, CLOSED_TASKS);
	}

	/**
	 * Stored objects that are edited with the rows of a new object swap their parts: none of them is
	 * deleted, whichever of the objects is stored first.
	 */
	public void testSwapInFormOfNewObject() {
		TLObject taskReport = newPart(_task, REPORTS, REPORT);
		becomeUser(_responsible);
		FormControl form = newForm(TransientObjectFactory.INSTANCE.createObject(type(PROJECT)));
		RowSetProbe tasks = new RowSetProbe(reactContext(), form, TASKS);
		tasks.init();
		assertTrue(form.enterEditMode());
		tasks.session().editObject(_project).tUpdateByName(REPORTS, List.of(taskReport));
		tasks.session().editObject(_task).tUpdateByName(REPORTS, List.of(_report));
		form.executeStoreState();

		assertHeld("to the task", _report, _task, REPORTS);
		assertHeld("to the project", taskReport, _project, REPORTS);
	}

	/**
	 * A part taken out is deleted when all announced buffers are stored, or when the save ends
	 * without storing one of them.
	 */
	public void testAnnouncedBufferNotStored() {
		becomeUser(_root);
		TLObject source = newObject(HOLDER, "source");
		TLObject other = newObject(HOLDER, "other");
		TLObject part = newObject(LINK_PART, "part");
		put(source, "linkList", part);
		EditLevel level = new EditLevel();
		TLObject sourceBuffer = level.buffer(source);
		TLObject otherBuffer = level.buffer(other);
		sourceBuffer.tUpdateByName("linkList", List.of());
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			BufferSave save = new BufferSave();
			save.add(List.of(sourceBuffer, otherBuffer), null, null);
			save.store(sourceBuffer);
			assertTrue("The other buffer may still hold the part.", part.tValid());
			save.finish();
			assertFalse(part.tValid());
			tx.commit();
		}
	}

	// -- Helpers --

	/**
	 * Stores the buffers as the parts of a form do it: all are announced, then each is stored on its
	 * own.
	 */
	private static void storeEach(List<? extends TLObject> buffers) {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			BufferSave save = new BufferSave();
			for (TLObject buffer : buffers) {
				save.add(List.of(buffer), null, null);
			}
			for (TLObject buffer : buffers) {
				save.store(buffer);
			}
			tx.commit();
		}
	}

	/** Checks the buffers as a form does it before it saves. */
	private static void check(List<? extends TLObject> buffers) {
		BufferSave save = new BufferSave();
		save.add(buffers, null, null);
		for (TLObject buffer : buffers) {
			save.checkApply(List.of(buffer));
		}
	}

	private static void assertStoreFails(List<? extends TLObject> buffers) {
		assertRefused(() -> storeEach(buffers));
	}

	private static void assertCheckFails(List<? extends TLObject> buffers) {
		assertRefused(() -> check(buffers));
	}

	private static void assertRefused(Runnable action) {
		try {
			action.run();
		} catch (TopLogicException ex) {
			return;
		}
		fail("Expected the change to be refused.");
	}

	private static void assertHeld(String message, TLObject part, TLObject container, String composition) {
		assertTrue(message, part.tValid());
		assertTrue(message, contents(container, composition).contains(part));
		assertEquals(message, container, part.tContainer());
		assertEquals(message, container.tType().getPart(composition), part.tContainerReference());
	}

	private static List<?> contents(TLObject container, String composition) {
		Object value = container.tValueByName(composition);
		return value == null ? List.of() : value instanceof Collection<?> elements ? List.copyOf(elements)
			: List.of(value);
	}

	/** The given parts as value of the given composition. */
	private static Object value(TLObject container, String composition, List<TLObject> parts) {
		var part = container.tType().getPart(composition);
		if (!part.isMultiple()) {
			return parts.isEmpty() ? null : parts.get(0);
		}
		return part.isOrdered() ? parts : new LinkedHashSet<>(parts);
	}

	private static void put(TLObject container, String composition, TLObject... parts) {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			container.tUpdateByName(composition, value(container, composition, List.of(parts)));
			tx.commit();
		}
	}

	private static FormControl newForm(TLObject object) {
		return new FormControl(reactContext(), object, "no model", NoTokenHandling.INSTANCE);
	}

	private static ReactContext reactContext() {
		return new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
	}

	/**
	 * The test suite.
	 */
	public static Test suite() {
		return suite(TestMoveBetweenCompositions.class);
	}

}
