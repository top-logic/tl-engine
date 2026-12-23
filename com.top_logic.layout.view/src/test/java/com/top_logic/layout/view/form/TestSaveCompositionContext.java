/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import test.com.top_logic.layout.view.form.RowSetProbe;

import com.top_logic.base.locking.handler.NoTokenHandling;
import com.top_logic.element.meta.MetaElementUtil;
import com.top_logic.element.model.copy.I18NConstants;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.model.TLObject;

/**
 * Tests that a new object that is a part of a composition and the value of another reference at
 * once is created once and as part of its container, whichever part of a save reaches it first:
 * the table holding it as new row, or a buffer referring to it.
 *
 * <p>
 * The user of the tests may create a task as part of a project, but not on its own: a task created
 * without its container is refused.
 * </p>
 */
public class TestSaveCompositionContext extends AbstractModelAccessTest {

	/** Name of the {@link #PROJECT} reference to a {@link #TASK}, which is no composition. */
	private static final String MAIN_TASK = "mainTask";

	private static final String REPORTS = "reports";

	private static final String REPORT = "Report";

	private static final String NEW_TASK = "new task";

	/** Entry of the order of stores for the participant referring to the new row. */
	private static final String REFERRING = "referring";

	/** Entry of the order of stores for the table holding the new row. */
	private static final String TABLE = "table";

	@Override
	protected Person initialUser() {
		return _responsible;
	}

	// -- The parts of one save --

	/**
	 * The buffer referring to the new object is stored before the buffer holding it as part.
	 */
	public void testReferenceStoredBeforeComposition() {
		checkSharedSave(true);
	}

	/**
	 * The buffer holding the new object as part is stored before the buffer referring to it.
	 */
	public void testCompositionStoredBeforeReference() {
		checkSharedSave(false);
	}

	private void checkSharedSave(boolean referenceFirst) {
		TLObject[] buffers = referringAndHolding();
		TLObject referring = buffers[0];
		TLObject holding = buffers[1];

		try (Transaction tx = kb().beginTransaction()) {
			BufferSave save = new BufferSave();
			if (referenceFirst) {
				save.add(List.of(referring), null, null);
				save.add(List.of(holding), null, null);
				save.store(referring);
				save.store(holding);
			} else {
				save.add(List.of(holding), null, null);
				save.add(List.of(referring), null, null);
				save.store(holding);
				save.store(referring);
			}
			tx.commit();
		}

		assertStoredOnceInProject();
	}

	/**
	 * Two buffers of the project: the first refers to a new task, the second holds that task as
	 * part.
	 */
	private TLObject[] referringAndHolding() {
		EditLevel level = new EditLevel();
		TLObject holding = level.buffer(_project);
		TLObject newTask = level.create(type(TASK), _project);
		newTask.tUpdateByName(NAME, NEW_TASK);
		holding.tUpdateByName(TASKS, List.of(_task, newTask));
		TLObject referring = new TLObjectOverlay(_project);
		referring.tUpdateByName(MAIN_TASK, newTask);
		return new TLObject[] { referring, holding };
	}

	/**
	 * A new object that only a reference reaches is created on its own, which the user of the tests
	 * may not do: this is what tells a task created as part of its container from one created
	 * without it.
	 */
	public void testCreationWithoutContainerRefused() {
		EditLevel level = new EditLevel();
		TLObject project = level.buffer(_project);
		TLObject newTask = level.create(type(TASK), null);
		project.tUpdateByName(MAIN_TASK, newTask);

		assertRefused(I18NConstants.ERROR_PERSIST_PERMISSION_DENIED__TYPE, () -> {
			try (Transaction tx = kb().beginTransaction()) {
				BufferSave.save(project);
				tx.commit();
			}
		});
		assertEquals(List.of(_task), taskInstances());
	}

	/**
	 * A composition that is announced only after its new part was created without it is refused:
	 * the part is not stored outside its container.
	 */
	public void testCompositionAnnouncedTooLate() {
		becomeUser(_root);
		TLObject[] buffers = referringAndHolding();

		try (Transaction tx = kb().beginTransaction()) {
			BufferSave save = new BufferSave();
			save.store(buffers[0]);
			try {
				save.store(buffers[1]);
				fail("A part created without its container must be refused.");
			} catch (IllegalStateException ex) {
				// Expected.
			}
			// Leaving the transaction without commit rolls it back.
		}
		assertEquals(List.of(_task), taskInstances());
	}

	/**
	 * A new part is not created in a container whose approval rule refuses it: the store gives the
	 * reason of the rule.
	 */
	public void testCreationInVetoedContainerRefused() {
		assertPartRefused("The project is completed.", COMPLETED);
		assertPartRefused("The project is frozen.", FROZEN);
	}

	private void assertPartRefused(String reason, String projectName) {
		rename(_project, projectName);
		EditLevel level = new EditLevel();
		TLObject project = level.buffer(_project);
		project.tUpdateByName(TASKS, List.of(_task, level.create(type(TASK), _project)));

		assertVetoed(reason, () -> store(new BufferSave(), project));
		assertEquals(List.of(_task), taskInstances());
	}

	/**
	 * The parts of an object the same save creates are created, whatever an approval rule says about
	 * the state the object gets.
	 */
	public void testPartsOfNewContainerNotVetoed() {
		becomeUser(_root);
		EditLevel level = new EditLevel();
		TLObject project = level.buffer(_project);
		TLObject newTask = level.create(type(TASK), _project);
		newTask.tUpdateByName(NAME, LOCKED_TASK);
		newTask.tUpdateByName(REPORTS, List.of(level.create(type(REPORT), newTask)));
		project.tUpdateByName(TASKS, List.of(_task, newTask));
		// Another part of the save adds a part to the container after its values were written.
		TLObject later = new TLObjectOverlay(((TLObjectOverlay) newTask).getBase());

		try (Transaction tx = kb().beginTransaction()) {
			BufferSave save = new BufferSave();
			save.store(project);
			later.tUpdateByName(REPORTS,
				concat((List<?>) newTask.tValueByName(REPORTS), level.create(type(REPORT), later)));
			save.store(later);
			tx.commit();
		}
		TLObject stored = (TLObject) ((List<?>) _project.tValueByName(TASKS)).get(1);
		assertEquals(LOCKED_TASK, stored.tValueByName(NAME));
		assertEquals(2, ((List<?>) stored.tValueByName(REPORTS)).size());

		// Once stored, the state of the container counts.
		TLObject buffer = level.buffer(stored);
		buffer.tUpdateByName(REPORTS,
			concat((List<?>) stored.tValueByName(REPORTS), level.create(type(REPORT), stored)));
		assertVetoed("The task is locked.", () -> store(new BufferSave(), buffer));
	}

	/**
	 * A stored object is not modified against an approval rule, while the values of an object the
	 * save creates are written, whatever state they give it.
	 */
	public void testWriteVetoed() {
		becomeUser(_root);
		EditLevel level = new EditLevel();
		TLObject newProject = level.create(type(PROJECT), null);
		newProject.tUpdateByName(NAME, FROZEN);
		TLObject stored;
		try (Transaction tx = kb().beginTransaction()) {
			stored = BufferSave.save(newProject);
			tx.commit();
		}
		assertEquals(FROZEN, stored.tValueByName(NAME));

		TLObject buffer = level.buffer(stored);
		buffer.tUpdateByName(NAME, "changed");
		assertVetoed("The project is frozen.", () -> BufferSave.save(buffer));
		assertEquals(FROZEN, stored.tValueByName(NAME));

		try (Transaction tx = kb().beginTransaction()) {
			stored.tDelete();
			tx.commit();
		}
	}

	private static List<Object> concat(List<?> values, Object value) {
		List<Object> result = new ArrayList<>(values);
		result.add(value);
		return result;
	}

	private static void store(BufferSave save, TLObject buffer) {
		try (Transaction tx = kb().beginTransaction()) {
			save.store(buffer);
			tx.commit();
		}
	}

	// -- The save of a form --

	/**
	 * A new row of a table of the form that a reference of the form's object points to is stored
	 * once, as part of the form's object, and the reference points to it.
	 */
	public void testFormReferenceToNewRow() {
		FormControl form = newForm(_project);
		TasksControl tasks = new TasksControl(form);
		tasks.init();
		assertTrue(form.enterEditMode());
		TLObject newRow = tasks.addRow(row -> row.tUpdateByName(NAME, NEW_TASK));
		assertNotNull(newRow);
		form.getOverlay().tUpdateByName(MAIN_TASK, newRow);

		form.executeSave();

		assertFalse(form.isEditMode());
		assertStoredOnceInProject();
	}

	/**
	 * A participant of the form that refers to the new row of a table and stores before the table
	 * does not create the row outside its container: the row is stored once, as part of the form's
	 * object.
	 */
	public void testParticipantReferenceStoredBeforeTable() {
		List<String> order = new ArrayList<>();
		FormControl form = newForm(_project);
		ReferringParticipant referring = new ReferringParticipant(form, _project, order);
		form.addFormModelListener(referring);
		TasksControl tasks = new TasksControl(form, new AttributeRowSetBinding(TASKS) {
			@Override
			public void commit(TLObject owner, List<TLObject> persistedRows, List<TLObject> originalRows) {
				order.add(TABLE);
				super.commit(owner, persistedRows, originalRows);
			}
		});
		tasks.init();
		assertTrue(form.enterEditMode());
		TLObject newRow = tasks.addRow(row -> row.tUpdateByName(NAME, NEW_TASK));
		assertNotNull(newRow);
		referring.buffer().tUpdateByName(MAIN_TASK, newRow);

		form.executeSave();

		assertFalse(form.isEditMode());
		assertEquals("The participant referring to the row stored first.", List.of(REFERRING, TABLE), order);
		assertStoredOnceInProject();
	}

	/**
	 * Asserts that the new task was created once, as part of {@link #_project}, and that the
	 * project refers to it as its main task.
	 */
	private void assertStoredOnceInProject() {
		List<?> tasks = (List<?>) _project.tValueByName(TASKS);
		assertEquals(2, tasks.size());
		assertSame(_task, tasks.get(0));
		TLObject created = (TLObject) tasks.get(1);
		assertFalse(created.tTransient());
		assertEquals(NEW_TASK, created.tValueByName(NAME));
		assertSame("The new task is a part of its container.", _project, created.tContainer());
		assertSame("The reference points to the stored task.", created, _project.tValueByName(MAIN_TASK));
		assertEquals("The new task is created once.", Set.of(_task, created), Set.copyOf(taskInstances()));
	}

	private static List<TLObject> taskInstances() {
		return MetaElementUtil.getAllDirectInstancesOf(type(TASK), TLObject.class);
	}

	private static FormControl newForm(TLObject object) {
		return new FormControl(reactContext(), object, "no model", NoTokenHandling.INSTANCE);
	}

	private static ReactContext reactContext() {
		return new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
	}

	/**
	 * {@link RowSetProbe} over the tasks of the form object, without a
	 * presentation.
	 */
	private static class TasksControl extends RowSetProbe {

		TasksControl(FormControl form) {
			this(form, new AttributeRowSetBinding(TASKS));
		}

		TasksControl(FormControl form, RowSetBinding binding) {
			super(reactContext(), form, binding);
		}
	}

	/**
	 * {@link FormParticipant} editing another object in a buffer of its own, which it stores through
	 * the save of the form.
	 */
	private static class ReferringParticipant implements FormParticipant, FormModelListener {

		private final FormControl _form;

		private final TLObjectOverlay _buffer;

		private final List<String> _order;

		ReferringParticipant(FormControl form, TLObject edited, List<String> order) {
			_form = form;
			_buffer = new TLObjectOverlay(edited);
			_order = order;
		}

		TLObjectOverlay buffer() {
			return _buffer;
		}

		@Override
		public void onFormStateChanged(FormModel source) {
			if (source.isEditMode()) {
				_form.registerParticipant(this);
			}
		}

		@Override
		public boolean validate() {
			return true;
		}

		@Override
		public void announceBuffers(BufferSave save) {
			save.add(List.of(_buffer), null, null);
		}

		@Override
		public void persist(Transaction tx) {
			_order.add(REFERRING);
			_form.bufferSave().store(_buffer);
		}

		@Override
		public void cancel() {
			_buffer.reset();
		}

		@Override
		public void revealAll() {
			// No validation errors to reveal.
		}

		@Override
		public boolean isDirty() {
			return _buffer.isDirty();
		}
	}

	/**
	 * The test suite.
	 */
	public static Test suite() {
		return suite(TestSaveCompositionContext.class);
	}

}
