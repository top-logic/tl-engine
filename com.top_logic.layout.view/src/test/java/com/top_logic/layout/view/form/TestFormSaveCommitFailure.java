/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.layout.view.form.RecordingScope;
import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.base.locking.handler.NoTokenHandling;
import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.element.meta.MetaElementUtil;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.service.UpdateEvent;
import com.top_logic.knowledge.service.event.CommitChecker;
import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.command.LeaveEditModeAction;
import com.top_logic.layout.view.command.StoreFormStateAction;
import com.top_logic.layout.view.command.ViewAction;
import com.top_logic.layout.view.command.WithTransactionAction;
import com.top_logic.layout.view.form.RowSetBinding.RemoveMode;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.impl.TransientObjectFactory;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests that a form keeps its input as unsaved changes when the transaction storing it is not
 * committed: when the commit of the form's own save is refused, when the commit of an outer
 * transaction the form state was stored in is refused, and when that outer transaction is rolled
 * back.
 *
 * <p>
 * Each case is tested for a plain attribute of the form's object, for a field of a referenced
 * object ({@link ObjectFieldsControl}) and for a table over a composition of the form's object
 * with a changed and a new row ({@link RowSetEditSession}). A commit is refused by a
 * {@link CommitChecker}, the way the model refuses a change that violates the check of a value.
 * </p>
 */
public class TestFormSaveCommitFailure extends AbstractModelAccessTest {

	/** The message of a commit refused by the model. */
	private static final ResKey COMMIT_REFUSED = com.top_logic.util.model.I18NConstants.CONSTRAINTS_VIOLATED;

	private static final ResKey UNSAVED_CHANGES =
		com.top_logic.layout.view.command.I18NConstants.ERROR_FORM_HAS_UNSAVED_CHANGES;

	private static final String STORE_FORM_STATE = "store-form-state";

	private static final String WITH_TRANSACTION = "with-transaction";

	private static final String STORE_IN_TRANSACTION =
		"<" + WITH_TRANSACTION + "><" + STORE_FORM_STATE + "/></" + WITH_TRANSACTION + ">";

	private static final String LEAVE_EDIT_MODE = "<" + LeaveEditModeAction.Config.TAG_NAME + "/>";

	private static final String OBJECT_FIELDS_MODULE = "TestViewObjectFields";

	private static final String HOLDER = OBJECT_FIELDS_MODULE + ":Holder";

	private static final String DETAIL_TYPE = OBJECT_FIELDS_MODULE + ":Detail";

	/** The reference of a holder to its detail. */
	private static final String DETAIL = "detail";

	/** Name of the {@link #PROJECT} reference to a {@link #TASK}, which is no composition. */
	private static final String MAIN_TASK = "mainTask";

	private static final String CHANGED_PROJECT = "changed project";

	private static final String CHANGED_TASK = "changed task";

	private static final String CHANGED_DETAIL = "changed detail";

	private static final String NEW_TASK = "new task";

	private static final String STORED_PROJECT = "project";

	private static final String STORED_TASK = "task";

	private static final String STORED_DETAIL = "detail";

	/** Refuses every commit while registered, see {@link #refuseCommits()}. */
	private final CommitChecker _refusal = new CommitChecker() {
		@Override
		public void checkCommit(UpdateEvent event) {
			for (KnowledgeItem created : event.getCreatedObjects().values()) {
				recordAttempt(created.getWrapper());
			}
			throw new TopLogicException(COMMIT_REFUSED);
		}
	};

	/** The tasks created by saves that were not committed since the last check. */
	private final List<TLObject> _attempted = new ArrayList<>();

	private boolean _refusing;

	/** The tasks stored before the save under test. */
	private final List<TLObject> _committedTasks = new ArrayList<>();

	private ReactContext _reactContext;

	private TLObject _holder;

	private TLObject _detail;

	/**
	 * How a test stores the state of a form.
	 */
	private enum Save {

		/** The form saves itself and commits the transaction it opens. */
		OWN_COMMIT {
			@Override
			void store(TestFormSaveCommitFailure test, FormControl form) {
				form.executeSave();
			}

			@Override
			void storeAndLeave(FormControl form) {
				form.executeSave();
			}
		},

		/** The form state is stored in the transaction of an action chain, which commits it. */
		OUTER_COMMIT {
			@Override
			void store(TestFormSaveCommitFailure test, FormControl form) throws ConfigurationException {
				action(STORE_IN_TRANSACTION).execute(viewContext(form), form.getCurrentObject());
			}

			@Override
			void storeAndLeave(FormControl form) throws ConfigurationException {
				DefaultViewContext context = viewContext(form);
				action(STORE_IN_TRANSACTION).execute(context, form.getCurrentObject());
				action(LEAVE_EDIT_MODE).execute(context, form.getCurrentObject());
			}
		},

		/**
		 * The form state is stored in an outer transaction that is rolled back without an error
		 * afterwards.
		 */
		OUTER_ROLLBACK {
			@Override
			void store(TestFormSaveCommitFailure test, FormControl form) {
				try (Transaction tx = kb().beginTransaction()) {
					form.executeStoreState();
					test.recordAttemptedTasks();
					// Leaving the outer transaction without commit rolls it back.
				}
			}

			@Override
			void storeAndLeave(FormControl form) throws ConfigurationException {
				OUTER_COMMIT.storeAndLeave(form);
			}

			@Override
			boolean reportsRefusal() {
				return false;
			}
		};

		/**
		 * Stores the state of the given form in a transaction that is not committed while
		 * {@link TestFormSaveCommitFailure#refuseCommits() commits are refused}.
		 */
		abstract void store(TestFormSaveCommitFailure test, FormControl form) throws ConfigurationException;

		/**
		 * Stores the state of the given form and leaves its edit mode, as the save of a form does.
		 */
		abstract void storeAndLeave(FormControl form) throws ConfigurationException;

		/**
		 * Whether {@link #store(TestFormSaveCommitFailure, FormControl)} fails with
		 * {@link TestFormSaveCommitFailure#COMMIT_REFUSED} when the transaction is not committed.
		 */
		boolean reportsRefusal() {
			return true;
		}
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_reactContext = reactContext();
		_committedTasks.add(_task);
		_holder = newObject(HOLDER, "holder");
		_detail = newObject(DETAIL_TYPE, STORED_DETAIL);
		try (Transaction tx = kb().beginTransaction()) {
			_holder.tUpdateByName(DETAIL, _detail);
			tx.commit();
		}
	}

	@Override
	protected void tearDown() throws Exception {
		acceptCommits();
		// A task that is no part of the project is not deleted with it.
		try (Transaction tx = kb().beginTransaction()) {
			for (TLObject task : taskInstances()) {
				if (task.tContainer() == null) {
					task.tDelete();
				}
			}
			tx.commit();
		}
		_attempted.clear();
		_committedTasks.clear();
		_reactContext = null;
		_holder = null;
		_detail = null;
		super.tearDown();
	}

	/**
	 * The tests are about the edit session, not about the access rights.
	 */
	@Override
	protected boolean checksSecurity() {
		return false;
	}

	// -- A plain attribute of the form's object --

	/**
	 * The form keeps the value of a plain attribute when the commit of its own save is refused.
	 */
	public void testFieldOwnCommitRefused() throws ConfigurationException {
		checkField(Save.OWN_COMMIT);
	}

	/**
	 * The form keeps the value of a plain attribute when the commit of the outer transaction is
	 * refused.
	 */
	public void testFieldOuterCommitRefused() throws ConfigurationException {
		checkField(Save.OUTER_COMMIT);
	}

	/**
	 * The form keeps the value of a plain attribute when the outer transaction is rolled back.
	 */
	public void testFieldOuterTransactionRolledBack() throws ConfigurationException {
		checkField(Save.OUTER_ROLLBACK);
	}

	private void checkField(Save save) throws ConfigurationException {
		TLStructuredTypePart name = part(PROJECT, NAME);
		FormControl form = newForm(_project);
		assertTrue(form.enterEditMode());
		TLObjectOverlay overlay = form.getOverlay();
		overlay.tUpdate(name, CHANGED_PROJECT);

		Runnable inputKept = () -> {
			assertTrue("The form stays in edit mode.", form.isEditMode());
			assertTrue("The form holds its input as unsaved changes.", form.isDirty());
			assertSame("The edit session goes on.", overlay, form.getOverlay());
			assertTrue(overlay.isChanged(name));
			assertEquals(CHANGED_PROJECT, overlay.tValue(name));
			assertEquals("Nothing is stored.", STORED_PROJECT, _project.tValue(name));
			assertLeaveRefused(form);
		};

		refuseCommits();
		storeWithoutCommit(save, form);
		inputKept.run();

		// The cause persists: the second save fails like the first one.
		storeWithoutCommit(save, form);
		inputKept.run();

		acceptCommits();
		save.storeAndLeave(form);

		assertFalse(form.isEditMode());
		assertFalse(form.isDirty());
		assertFalse("The buffer is empty after the commit.", overlay.isChanged(name));
		assertEquals(CHANGED_PROJECT, _project.tValue(name));
	}

	// -- A field of a referenced object --

	/**
	 * The form keeps the value entered for a referenced object when the commit of its own save is
	 * refused.
	 */
	public void testObjectFieldsOwnCommitRefused() throws ConfigurationException {
		checkObjectFields(Save.OWN_COMMIT);
	}

	/**
	 * The form keeps the value entered for a referenced object when the commit of the outer
	 * transaction is refused.
	 */
	public void testObjectFieldsOuterCommitRefused() throws ConfigurationException {
		checkObjectFields(Save.OUTER_COMMIT);
	}

	/**
	 * The form keeps the value entered for a referenced object when the outer transaction is rolled
	 * back.
	 */
	public void testObjectFieldsOuterTransactionRolledBack() throws ConfigurationException {
		checkObjectFields(Save.OUTER_ROLLBACK);
	}

	private void checkObjectFields(Save save) throws ConfigurationException {
		checkObjectFields(save, _holder);
	}

	/**
	 * A form over a new (transient) object stores in no transaction of its own. The fields of a
	 * stored object it refers to are stored in a transaction nevertheless, and the form keeps its
	 * edit session and their input when the commit of its own save is refused.
	 */
	public void testObjectFieldsOfNewObjectOwnCommitRefused() throws ConfigurationException {
		checkObjectFields(Save.OWN_COMMIT, newHolder());
	}

	/**
	 * A form over a new (transient) object keeps its edit session and the input for a stored object
	 * it refers to when the commit of the outer transaction is refused.
	 */
	public void testObjectFieldsOfNewObjectOuterCommitRefused() throws ConfigurationException {
		checkObjectFields(Save.OUTER_COMMIT, newHolder());
	}

	/**
	 * A form over a new (transient) object keeps its edit session and the input for a stored object
	 * it refers to when the outer transaction is rolled back.
	 */
	public void testObjectFieldsOfNewObjectOuterTransactionRolledBack() throws ConfigurationException {
		checkObjectFields(Save.OUTER_ROLLBACK, newHolder());
	}

	/**
	 * A new (transient) holder referring to the stored detail.
	 */
	private TLObject newHolder() {
		TLObject result = TransientObjectFactory.INSTANCE.createObject((TLClass) _holder.tType());
		result.tUpdateByName(DETAIL, _detail);
		return result;
	}

	private void checkObjectFields(Save save, TLObject holder) throws ConfigurationException {
		FormControl form = newForm(holder);
		ObjectFieldsControl nested = new ObjectFieldsControl(_reactContext, form, DETAIL, false, null);
		AttributeFieldControl detailName =
			new AttributeFieldControl(_reactContext, nested, form, NAME, null, false, null);
		detailName.createChromeControl();
		assertTrue(form.enterEditMode());
		fieldModel(detailName).setValue(CHANGED_DETAIL);
		TLObjectOverlay buffer = (TLObjectOverlay) nested.getCurrentObject();
		TLStructuredTypePart name = _detail.tType().getPartOrFail(NAME);

		Runnable inputKept = () -> {
			assertTrue("The form stays in edit mode.", form.isEditMode());
			assertTrue("The form holds its input as unsaved changes.", form.isDirty());
			assertTrue("The referenced object holds its input as unsaved changes.", nested.isDirty());
			assertSame("The edit session goes on.", buffer, nested.getCurrentObject());
			assertTrue(buffer.isChanged(name));
			assertEquals(CHANGED_DETAIL, buffer.tValue(name));
			assertEquals(CHANGED_DETAIL, fieldModel(detailName).getValue());
			assertEquals("Nothing is stored.", STORED_DETAIL, _detail.tValue(name));
			assertLeaveRefused(form);
		};

		refuseCommits();
		storeWithoutCommit(save, form);
		inputKept.run();

		storeWithoutCommit(save, form);
		inputKept.run();

		acceptCommits();
		save.storeAndLeave(form);

		assertFalse(form.isEditMode());
		assertFalse(form.isDirty());
		assertFalse("The buffer is empty after the commit.", buffer.isChanged(name));
		assertEquals(CHANGED_DETAIL, _detail.tValue(name));
	}

	// -- A table over a composition of the form's object --

	/**
	 * The form keeps the changed and the new row of a table when the commit of its own save is
	 * refused, and creates the new row once when the commit succeeds.
	 */
	public void testRowsOwnCommitRefused() throws ConfigurationException {
		checkRows(Save.OWN_COMMIT);
	}

	/**
	 * The form keeps the changed and the new row of a table when the commit of the outer
	 * transaction is refused, and creates the new row once when the commit succeeds.
	 */
	public void testRowsOuterCommitRefused() throws ConfigurationException {
		checkRows(Save.OUTER_COMMIT);
	}

	/**
	 * The form keeps the changed and the new row of a table when the outer transaction is rolled
	 * back, and creates the new row once when the commit succeeds.
	 */
	public void testRowsOuterTransactionRolledBack() throws ConfigurationException {
		checkRows(Save.OUTER_ROLLBACK);
	}

	private void checkRows(Save save) throws ConfigurationException {
		TLStructuredTypePart tasksPart = part(PROJECT, TASKS);
		FormControl form = newForm(_project);
		CompositionControl tasks = new CompositionControl(_reactContext, form);
		tasks.init();
		assertTrue(form.enterEditMode());
		TLObjectOverlay overlay = form.getOverlay();
		RowSetEditSession session = tasks.session();
		TLObject changedRow = session.findRow(_task);
		changedRow.tUpdateByName(NAME, CHANGED_TASK);
		TLObject newRow = tasks.addRow(row -> row.tUpdateByName(NAME, NEW_TASK));
		assertNotNull(newRow);
		List<TLObject> rows = List.of(changedRow, newRow);

		Runnable inputKept = () -> {
			assertTrue("The form stays in edit mode.", form.isEditMode());
			assertTrue("The form holds its input as unsaved changes.", form.isDirty());
			assertSame("The edit session of the form goes on.", overlay, form.getOverlay());
			assertSame("The edit session of the table goes on.", session, tasks.session());
			assertTrue(session.isRunning());
			assertTrue("The table holds its input as unsaved changes.", session.isDirty());
			assertEquals(rows, session.currentRows());
			assertSame(changedRow, session.currentRows().get(0));
			assertSame(newRow, session.currentRows().get(1));
			assertEquals(CHANGED_TASK, changedRow.tValueByName(NAME));
			assertTrue("The changed row keeps its change.", session.isRowDirty(changedRow));
			assertTrue("The new row is still a new object.", EditLevel.isNew(newRow));
			assertTrue(((TLObjectOverlay) newRow).getBase().tTransient());
			assertEquals(NEW_TASK, newRow.tValueByName(NAME));
			assertNull("No row is saved.", session.savedObject(newRow));
			assertEquals("The buffer of the form holds the rows as the table edits them.", rows,
				overlay.tValue(tasksPart));
			assertAttemptTakenBack();
			assertLeaveRefused(form);
		};

		refuseCommits();
		storeWithoutCommit(save, form);
		inputKept.run();

		storeWithoutCommit(save, form);
		inputKept.run();

		acceptCommits();
		save.storeAndLeave(form);

		assertFalse(form.isEditMode());
		assertFalse(form.isDirty());
		List<?> stored = (List<?>) _project.tValue(tasksPart);
		assertEquals("The new row is created once.", 2, stored.size());
		assertSame(_task, stored.get(0));
		TLObject created = (TLObject) stored.get(1);
		assertFalse(created.tTransient());
		assertEquals(NEW_TASK, created.tValueByName(NAME));
		assertEquals(CHANGED_TASK, _task.tValueByName(NAME));
		assertEquals("No row was left behind by a save that was not committed.", 2, taskInstances().size());
		assertSame("The new row is saved as the created object.", created, session.savedObject(newRow));
	}

	// -- The committed save --

	/**
	 * Within the outer transaction the form state was stored in, the form holds its input as
	 * unsaved changes and refuses to leave the edit mode; after the commit, its buffer is empty and
	 * it leaves the edit mode.
	 */
	public void testLeaveEditModeAfterOuterCommit() {
		TLStructuredTypePart name = part(PROJECT, NAME);
		FormControl form = newForm(_project);
		assertTrue(form.enterEditMode());
		TLObjectOverlay overlay = form.getOverlay();
		overlay.tUpdate(name, CHANGED_PROJECT);

		try (Transaction tx = kb().beginTransaction()) {
			form.executeStoreState();

			assertTrue("The input is unsaved until the commit.", form.isDirty());
			assertTrue(overlay.isChanged(name));
			assertLeaveRefused(form);

			tx.commit();
		}

		assertFalse(form.isDirty());
		assertFalse("The buffer is empty after the commit.", overlay.isChanged(name));
		assertEquals(CHANGED_PROJECT, _project.tValue(name));
		form.leaveEditMode();
		assertFalse(form.isEditMode());
	}

	/**
	 * Input stored in an outer transaction stays unsaved for as long as that transaction is open,
	 * whatever is announced to the form meanwhile: a further change of a field that is taken back
	 * again, an update of the dirty state, or a change of the form's object reported by the model.
	 * When the transaction is rolled back, the buffers alone tell what is unsaved.
	 */
	public void testUncommittedStoreBoundToTransaction() {
		TLStructuredTypePart name = part(PROJECT, NAME);
		TLStructuredTypePart secret = part(PROJECT, SECRET);
		RecordingScope scope = new RecordingScope();
		FormControl form = newForm(_project);
		form.setModelScope(scope);
		form.attach();
		assertTrue(form.enterEditMode());
		TLObjectOverlay overlay = form.getOverlay();
		overlay.tUpdate(name, CHANGED_PROJECT);

		try (Transaction tx = kb().beginTransaction()) {
			form.executeStoreState();
			assertFalse("The base object holds the value within the transaction.", overlay.isDirty());
			assertTrue(form.isDirty());

			overlay.tUpdate(secret, "entered");
			overlay.revert(secret);
			assertFalse(overlay.isDirty());
			assertLeaveRefused(form);

			form.updateDirtyState();
			assertLeaveRefused(form);

			assertFalse(scope.listeners(_project).isEmpty());
			scope.reportUpdate(_project);
			assertLeaveRefused(form);
			assertTrue(form.isDirty());
			// Leaving the outer transaction without commit rolls it back.
		}

		assertTrue("The buffer holds the input the rollback took out of the object.", form.isDirty());
		assertEquals(STORED_PROJECT, _project.tValue(name));

		// Nothing but the buffer marks the form as holding unsaved changes after the rollback.
		overlay.reset();
		assertFalse(form.isDirty());
		form.leaveEditMode();
		assertFalse(form.isEditMode());
	}

	/**
	 * A save of the form within an outer transaction leaves the edit mode when that transaction is
	 * committed, not before.
	 */
	public void testSaveInOuterTransactionCommitted() {
		TLStructuredTypePart name = part(PROJECT, NAME);
		FormControl form = newForm(_project);
		assertTrue(form.enterEditMode());
		TLObjectOverlay overlay = form.getOverlay();
		overlay.tUpdate(name, CHANGED_PROJECT);

		try (Transaction tx = kb().beginTransaction()) {
			form.executeSave();

			assertTrue("The form stays in edit mode until the commit.", form.isEditMode());
			assertSame(overlay, form.getOverlay());
			assertTrue(form.isDirty());
			assertLeaveRefused(form);

			tx.commit();
		}

		assertFalse(form.isEditMode());
		assertFalse(form.isDirty());
		assertEquals(CHANGED_PROJECT, _project.tValue(name));
	}

	/**
	 * A save of the form within an outer transaction that is rolled back, or whose commit is
	 * refused, keeps the form in edit mode with its input; the next save stores it and leaves the
	 * edit mode.
	 */
	public void testSaveInOuterTransactionNotCommitted() {
		TLStructuredTypePart name = part(PROJECT, NAME);
		FormControl form = newForm(_project);
		assertTrue(form.enterEditMode());
		TLObjectOverlay overlay = form.getOverlay();
		overlay.tUpdate(name, CHANGED_PROJECT);

		Runnable inputKept = () -> {
			assertTrue(form.isEditMode());
			assertSame(overlay, form.getOverlay());
			assertTrue(form.isDirty());
			assertEquals(CHANGED_PROJECT, overlay.tValue(name));
			assertEquals(STORED_PROJECT, _project.tValue(name));
			assertLeaveRefused(form);
		};

		try (Transaction tx = kb().beginTransaction()) {
			form.executeSave();
			// Leaving the outer transaction without commit rolls it back.
		}
		inputKept.run();

		refuseCommits();
		assertFails(COMMIT_REFUSED, () -> {
			try (Transaction tx = kb().beginTransaction()) {
				form.executeSave();
				tx.commit();
			}
		});
		inputKept.run();

		acceptCommits();
		form.executeSave();

		assertFalse(form.isEditMode());
		assertEquals(CHANGED_PROJECT, _project.tValue(name));
	}

	/**
	 * A save of a form without unsaved changes leaves the edit mode at once, also within an outer
	 * transaction.
	 */
	public void testSaveWithoutChangesLeavesEditMode() {
		FormControl form = newForm(_project);
		assertTrue(form.enterEditMode());

		try (Transaction tx = kb().beginTransaction()) {
			form.executeSave();
			assertFalse(form.isEditMode());
			tx.commit();
		}
		assertFalse(form.isEditMode());
	}

	/**
	 * Input that was not committed and that the user takes back afterwards is no unsaved change: the
	 * form is clean and leaves the edit mode without storing anything.
	 */
	public void testInputTakenBackAfterRollback() {
		TLStructuredTypePart name = part(PROJECT, NAME);
		FormControl form = newForm(_project);
		assertTrue(form.enterEditMode());
		form.getOverlay().tUpdate(name, CHANGED_PROJECT);

		try (Transaction tx = kb().beginTransaction()) {
			form.executeStoreState();
			// Leaving the outer transaction without commit rolls it back.
		}
		assertTrue(form.isDirty());

		form.getOverlay().tUpdate(name, STORED_PROJECT);

		assertFalse(form.isDirty());
		form.leaveEditMode();
		assertFalse(form.isEditMode());
		assertEquals(STORED_PROJECT, _project.tValue(name));
	}

	/**
	 * After the commit of the outer transaction the form state was stored in, the form goes on in an
	 * edit session without unsaved changes: the table shows the stored rows, and the session that
	 * was stored tells the object its new row was saved as.
	 */
	public void testRowsStoredByOuterCommit() throws ConfigurationException {
		FormControl form = newForm(_project);
		CompositionControl tasks = new CompositionControl(_reactContext, form);
		tasks.init();
		assertTrue(form.enterEditMode());
		TLObjectOverlay overlay = form.getOverlay();
		RowSetEditSession session = tasks.session();
		TLObject newRow = tasks.addRow(row -> row.tUpdateByName(NAME, NEW_TASK));

		try (Transaction tx = kb().beginTransaction()) {
			form.executeStoreState();

			assertTrue("The input is unsaved until the commit.", form.isDirty());
			assertSame(overlay, form.getOverlay());
			assertSame(session, tasks.session());
			assertNull(session.savedObject(newRow));
			assertLeaveRefused(form);

			tx.commit();
		}

		assertTrue(form.isEditMode());
		assertFalse(form.isDirty());
		assertNotSame("A fresh edit session started.", overlay, form.getOverlay());
		assertFalse(form.getOverlay().isDirty());
		RowSetEditSession fresh = tasks.session();
		assertNotSame(session, fresh);
		assertFalse(fresh.isDirty());
		List<?> stored = (List<?>) _project.tValueByName(TASKS);
		assertEquals(2, stored.size());
		assertEquals(2, fresh.currentRows().size());
		for (TLObject row : fresh.currentRows()) {
			assertFalse("The fresh session holds stored rows only.", EditLevel.isNew(row));
		}
		assertSame(stored.get(1), session.savedObject(newRow));

		form.leaveEditMode();
		assertFalse(form.isEditMode());
	}

	// -- Storing twice in one transaction --

	/**
	 * A form whose state is stored twice within one outer transaction creates each of its new
	 * objects once: the new row of its table, and a new object a plain reference points to. The
	 * second store writes what the user changed after the first one.
	 */
	public void testStoredTwiceThenCommitted() {
		checkStoredTwice(true);
	}

	/**
	 * A form whose state is stored twice within one outer transaction that is rolled back stores
	 * nothing and keeps all input; the next save creates each new object once.
	 */
	public void testStoredTwiceThenRolledBack() {
		checkStoredTwice(false);
	}

	private void checkStoredTwice(boolean commit) {
		TLStructuredTypePart name = part(PROJECT, NAME);
		FormControl form = newForm(_project);
		CompositionControl tasks = new CompositionControl(_reactContext, form);
		tasks.init();
		assertTrue(form.enterEditMode());
		TLObjectOverlay overlay = form.getOverlay();
		RowSetEditSession session = tasks.session();
		TLObject newRow = tasks.addRow(row -> row.tUpdateByName(NAME, NEW_TASK));
		TLObject newMain = TransientObjectFactory.INSTANCE.createObject(type(TASK));
		newMain.tUpdateByName(NAME, "main task");
		overlay.tUpdateByName(MAIN_TASK, newMain);

		try (Transaction tx = kb().beginTransaction()) {
			form.executeStoreState();
			List<?> first = (List<?>) _project.tValueByName(TASKS);
			Object firstMain = _project.tValueByName(MAIN_TASK);
			assertEquals(2, first.size());
			assertSame("The edit session goes on within the transaction.", overlay, form.getOverlay());

			overlay.tUpdate(name, CHANGED_PROJECT);
			newRow.tUpdateByName(NAME, CHANGED_TASK);
			form.executeStoreState();

			assertEquals("The second store writes the objects the first one created.", first,
				_project.tValueByName(TASKS));
			assertSame(firstMain, _project.tValueByName(MAIN_TASK));
			assertEquals(CHANGED_TASK, ((TLObject) first.get(1)).tValueByName(NAME));
			assertEquals(CHANGED_PROJECT, _project.tValue(name));
			assertSame(overlay, form.getOverlay());
			assertLeaveRefused(form);
			recordAttemptedTasks();
			if (commit) {
				tx.commit();
			}
		}

		if (commit) {
			assertEquals(2, _attempted.size());
			for (TLObject created : _attempted) {
				assertTrue(created.tValid());
			}
			assertNotSame("A fresh edit session started.", overlay, form.getOverlay());
			assertFalse(form.isDirty());
		} else {
			assertEquals(2, _attempted.size());
			for (TLObject created : _attempted) {
				assertFalse("The objects created by the stores are gone with the transaction.", created.tValid());
			}
			assertEquals(List.of(_task), _project.tValueByName(TASKS));
			assertNull(_project.tValueByName(MAIN_TASK));
			assertEquals(STORED_PROJECT, _project.tValue(name));
			assertSame("The edit session goes on.", overlay, form.getOverlay());
			assertSame(session, tasks.session());
			assertTrue(form.isDirty());
			assertTrue("The new row is still a new object.", EditLevel.isNew(newRow));
			assertEquals(List.of(session.findRow(_task), newRow), session.currentRows());
			assertSame(newMain, overlay.tValueByName(MAIN_TASK));
			assertEquals(CHANGED_PROJECT, overlay.tValue(name));
			assertLeaveRefused(form);

			form.executeSave();
			assertFalse(form.isEditMode());
		}

		List<?> stored = (List<?>) _project.tValueByName(TASKS);
		assertEquals(2, stored.size());
		assertSame(_task, stored.get(0));
		TLObject storedRow = (TLObject) stored.get(1);
		assertEquals(CHANGED_TASK, storedRow.tValueByName(NAME));
		TLObject storedMain = (TLObject) _project.tValueByName(MAIN_TASK);
		assertEquals("main task", storedMain.tValueByName(NAME));
		assertEquals(CHANGED_PROJECT, _project.tValue(name));
		assertEquals("Each new object exists once.", Set.of(_task, storedRow, storedMain),
			Set.copyOf(taskInstances()));
		assertEquals(3, taskInstances().size());
	}

	// -- The edit session that was stored ends within the transaction --

	/**
	 * Input stored in an outer transaction is unsaved input of the edit session that stored it
	 * only: after the session was cancelled within the transaction, the form reports no unsaved
	 * changes, and a new edit session is clean and can be left.
	 */
	public void testUncommittedStoreEndsWithEditSession() {
		TLStructuredTypePart name = part(PROJECT, NAME);
		ViewChannel dirty = new DefaultViewChannel("dirty");
		FormControl form = newForm(_project);
		form.setDirtyChannel(dirty);
		assertTrue(form.enterEditMode());
		form.getOverlay().tUpdate(name, CHANGED_PROJECT);

		try (Transaction tx = kb().beginTransaction()) {
			form.executeStoreState();
			assertTrue(form.isDirty());
			assertEquals(Boolean.TRUE, dirty.get());

			form.executeCancel();
			assertFalse(form.isEditMode());
			assertFalse(form.isDirty());
			assertEquals(Boolean.FALSE, dirty.get());

			assertTrue(form.enterEditMode());
			assertFalse("The new edit session holds no input.", form.isDirty());
			assertEquals(Boolean.FALSE, dirty.get());
			form.leaveEditMode();
			assertFalse(form.isEditMode());

			// A further edit session, whose input is not touched by the end of the transaction.
			assertTrue(form.enterEditMode());
			form.getOverlay().tUpdateByName(SECRET, "entered");
			form.updateDirtyState();
			assertEquals(Boolean.TRUE, dirty.get());
			TLObjectOverlay later = form.getOverlay();

			tx.commit();

			assertSame(later, form.getOverlay());
			assertEquals("entered", later.tValueByName(SECRET));
		}
		assertTrue(form.isEditMode());
		assertTrue(form.isDirty());
		assertEquals(Boolean.TRUE, dirty.get());
		assertEquals(CHANGED_PROJECT, _project.tValue(name));
	}

	/**
	 * When the outer transaction is rolled back, the form publishes the dirty state its buffers
	 * tell: clean, when the user took the input back within the transaction.
	 */
	public void testDirtyStatePublishedAfterRollback() {
		TLStructuredTypePart name = part(PROJECT, NAME);
		ViewChannel dirty = new DefaultViewChannel("dirty");
		FormControl form = newForm(_project);
		form.setDirtyChannel(dirty);
		assertTrue(form.enterEditMode());
		TLObjectOverlay overlay = form.getOverlay();
		overlay.tUpdate(name, CHANGED_PROJECT);
		form.updateDirtyState();
		assertEquals(Boolean.TRUE, dirty.get());

		try (Transaction tx = kb().beginTransaction()) {
			form.executeStoreState();
			overlay.reset();
			form.updateDirtyState();
			assertEquals("The stored input is unsaved until the commit.", Boolean.TRUE, dirty.get());
			// Leaving the outer transaction without commit rolls it back.
		}

		assertEquals(Boolean.FALSE, dirty.get());
		assertFalse(form.isDirty());
		assertEquals(STORED_PROJECT, _project.tValue(name));
	}

	// -- A refused commit ends the uncommitted store --

	/**
	 * After the commit of the form's own save was refused, nothing but the buffer marks the form as
	 * holding unsaved changes.
	 */
	public void testOwnCommitRefusedLeavesBufferOnly() throws ConfigurationException {
		checkRefusalLeavesBufferOnly(Save.OWN_COMMIT);
	}

	/**
	 * After the commit of the outer transaction was refused, nothing but the buffer marks the form
	 * as holding unsaved changes.
	 */
	public void testOuterCommitRefusedLeavesBufferOnly() throws ConfigurationException {
		checkRefusalLeavesBufferOnly(Save.OUTER_COMMIT);
	}

	private void checkRefusalLeavesBufferOnly(Save save) throws ConfigurationException {
		TLStructuredTypePart name = part(PROJECT, NAME);
		FormControl form = newForm(_project);
		assertTrue(form.enterEditMode());
		TLObjectOverlay overlay = form.getOverlay();
		overlay.tUpdate(name, CHANGED_PROJECT);

		refuseCommits();
		storeWithoutCommit(save, form);
		assertTrue(form.isDirty());
		assertSame(overlay, form.getOverlay());

		// The user takes the input back.
		overlay.tUpdate(name, STORED_PROJECT);

		assertFalse(form.isDirty());
		form.leaveEditMode();
		assertFalse(form.isEditMode());
		acceptCommits();
		assertEquals(STORED_PROJECT, _project.tValue(name));
	}

	// -- Removed and reordered rows --

	/**
	 * A row removed from the table of a form and a row added to it survive the refused commit of
	 * the form's own save as edited; the retry deletes the removed row and stores the rows in the
	 * edited order.
	 */
	public void testRemovedRowOwnCommitRefused() throws ConfigurationException {
		checkRemovedRow(Save.OWN_COMMIT);
	}

	/**
	 * A row removed from the table of a form and a row added to it survive the refused commit of
	 * the outer transaction as edited; the retry deletes the removed row and stores the rows in
	 * the edited order.
	 */
	public void testRemovedRowOuterCommitRefused() throws ConfigurationException {
		checkRemovedRow(Save.OUTER_COMMIT);
	}

	/**
	 * A row removed from the table of a form and a row added to it survive the rollback of the
	 * outer transaction as edited; the retry deletes the removed row and stores the rows in the
	 * edited order.
	 */
	public void testRemovedRowOuterTransactionRolledBack() throws ConfigurationException {
		checkRemovedRow(Save.OUTER_ROLLBACK);
	}

	private void checkRemovedRow(Save save) throws ConfigurationException {
		TLObject second = newTask("second");
		TLObject third = newTask("third");
		List<TLObject> storedBefore = List.of(_task, second, third);
		try (Transaction tx = kb().beginTransaction()) {
			_project.tUpdateByName(TASKS, storedBefore);
			tx.commit();
		}
		_committedTasks.addAll(List.of(second, third));

		FormControl form = newForm(_project);
		CompositionControl tasks = new CompositionControl(_reactContext, form);
		tasks.init();
		assertTrue(form.enterEditMode());
		RowSetEditSession session = tasks.session();
		tasks.removeRow(session.findRow(second));
		TLObject newRow = tasks.addRow(row -> row.tUpdateByName(NAME, NEW_TASK));
		List<TLObject> edited = List.of(session.findRow(_task), session.findRow(third), newRow);
		assertEquals(edited, session.currentRows());

		refuseCommits();
		for (int attempt = 0; attempt < 2; attempt++) {
			storeWithoutCommit(save, form);

			assertTrue("The removed row is still stored.", second.tValid());
			assertEquals(storedBefore, _project.tValueByName(TASKS));
			assertSame(session, tasks.session());
			assertEquals("The table holds the rows as edited.", edited, session.currentRows());
			assertTrue(session.isRemoved(second));
			assertTrue(form.isDirty());
			assertLeaveRefused(form);
		}

		acceptCommits();
		save.storeAndLeave(form);

		assertFalse(form.isEditMode());
		assertFalse("The removed row is deleted.", second.tValid());
		List<?> stored = (List<?>) _project.tValueByName(TASKS);
		assertEquals(3, stored.size());
		assertSame(_task, stored.get(0));
		assertSame(third, stored.get(1));
		assertEquals(NEW_TASK, ((TLObject) stored.get(2)).tValueByName(NAME));
		assertEquals(Set.copyOf(stored), Set.copyOf(taskInstances()));
		assertEquals(3, taskInstances().size());
	}

	/**
	 * Parts removed from and reordered in a composition of the form's buffer survive a refused
	 * commit as edited; the retry deletes the removed part once and stores the edited order.
	 */
	public void testReorderedPartsCommitRefused() throws ConfigurationException {
		TLStructuredTypePart tasksPart = part(PROJECT, TASKS);
		TLObject second = newTask("second");
		TLObject third = newTask("third");
		List<TLObject> storedBefore = List.of(_task, second, third);
		try (Transaction tx = kb().beginTransaction()) {
			_project.tUpdateByName(TASKS, storedBefore);
			tx.commit();
		}
		FormControl form = newForm(_project);
		assertTrue(form.enterEditMode());
		TLObjectOverlay overlay = form.getOverlay();
		List<TLObject> edited = List.of(third, _task);
		overlay.tUpdate(tasksPart, edited);

		refuseCommits();
		for (Save save : List.of(Save.OWN_COMMIT, Save.OUTER_COMMIT, Save.OUTER_ROLLBACK)) {
			storeWithoutCommit(save, form);

			assertTrue("The removed part is still stored.", second.tValid());
			assertEquals(storedBefore, _project.tValue(tasksPart));
			assertSame(overlay, form.getOverlay());
			assertEquals(edited, overlay.tValue(tasksPart));
			assertLeaveRefused(form);
		}

		acceptCommits();
		form.executeSave();

		assertFalse(form.isEditMode());
		assertFalse("The removed part is deleted.", second.tValid());
		assertEquals(edited, _project.tValue(tasksPart));
		assertEquals(2, taskInstances().size());
	}

	private static TLObject newTask(String name) {
		TLObject result;
		try (Transaction tx = kb().beginTransaction()) {
			result = DynamicModelService.getFactoryFor(MODULE).createObject(type(TASK));
			result.tUpdateByName(NAME, name);
			tx.commit();
		}
		return result;
	}

	// -- A table editing its rows without a form --

	/**
	 * A table that saves its rows one by one keeps the input of a changed and of a new row when the
	 * commit is refused, and saves each of them once when the commit succeeds.
	 */
	public void testRowSavedWithoutForm() {
		RowSetEditSession session = new RowSetEditSession(
			RowSetOwner.ofTable(() -> {
				// No display.
			}, () -> {
				// No display.
			}),
			new QueryRowSetBinding(() -> List.of(_task), type(TASK), List.of(type(TASK)), RemoveMode.NONE));
		session.start();
		TLObject changedRow = session.findRow(_task);
		changedRow.tUpdateByName(NAME, CHANGED_TASK);
		TLObject newRow = session.addRow(row -> row.tUpdateByName(NAME, NEW_TASK));
		assertNotNull(newRow);

		refuseCommits();
		for (int attempt = 0; attempt < 2; attempt++) {
			assertFails(COMMIT_REFUSED, () -> session.saveRow(changedRow, null));
			assertFails(COMMIT_REFUSED, () -> session.saveRow(newRow, null));

			assertTrue(session.isRowDirty(changedRow));
			assertEquals(CHANGED_TASK, changedRow.tValueByName(NAME));
			assertEquals(STORED_TASK, _task.tValueByName(NAME));
			assertTrue("The new row is still a new object.", EditLevel.isNew(newRow));
			assertEquals(NEW_TASK, newRow.tValueByName(NAME));
			assertNull("No row is saved.", session.savedObject(newRow));
			assertEquals(List.of(_task), taskInstances());
		}

		acceptCommits();
		assertSame(_task, session.saveRow(changedRow, null));
		TLObject created = session.saveRow(newRow, null);

		assertEquals(CHANGED_TASK, _task.tValueByName(NAME));
		assertFalse(created.tTransient());
		assertEquals(NEW_TASK, created.tValueByName(NAME));
		assertSame(created, session.savedObject(newRow));
		assertEquals(2, taskInstances().size());
		session.end();
	}

	// -- Fixture --

	/**
	 * Stores the state of the given form while the transaction is not committed, and checks how
	 * the failure is reported.
	 */
	private void storeWithoutCommit(Save save, FormControl form) throws ConfigurationException {
		if (!save.reportsRefusal()) {
			save.store(this, form);
			return;
		}
		try {
			save.store(this, form);
		} catch (TopLogicException ex) {
			assertEquals(COMMIT_REFUSED, ex.getErrorKey());
			return;
		}
		fail("A refused commit must be reported.");
	}

	/**
	 * Asserts that the given form refuses to leave the edit mode because it holds unsaved changes,
	 * as it does when the user cancels or leaves it.
	 */
	private static void assertLeaveRefused(FormControl form) {
		assertFails(UNSAVED_CHANGES, form::leaveEditMode);
		assertTrue(form.isEditMode());
	}

	private static void assertFails(ResKey expected, Runnable action) {
		try {
			action.run();
		} catch (TopLogicException ex) {
			assertEquals(expected, ex.getErrorKey());
			return;
		}
		fail("Expected the operation to be refused with '" + expected + "'.");
	}

	/**
	 * Asserts that the last save created a task within its transaction, that this task is gone
	 * with the transaction, and that the project and its task are as they were stored.
	 */
	private void assertAttemptTakenBack() {
		assertFalse("The save created the new row in its transaction.", _attempted.isEmpty());
		for (TLObject created : _attempted) {
			assertFalse("The row created by the save is gone with the transaction.", created.tValid());
		}
		_attempted.clear();
		assertEquals(List.of(_task), _project.tValueByName(TASKS));
		assertEquals(List.of(_task), taskInstances());
		assertEquals(STORED_TASK, _task.tValueByName(NAME));
	}

	/**
	 * Records the tasks of the project that exist only within the current transaction.
	 */
	void recordAttemptedTasks() {
		for (Object task : (List<?>) _project.tValueByName(TASKS)) {
			recordAttempt((TLObject) task);
		}
		recordAttempt((TLObject) _project.tValueByName(MAIN_TASK));
	}

	void recordAttempt(TLObject object) {
		if (object != null && object.tType() == type(TASK) && !_committedTasks.contains(object)
			&& !_attempted.contains(object)) {
			_attempted.add(object);
		}
	}

	/**
	 * Makes the knowledge base refuse every commit, until {@link #acceptCommits()}.
	 */
	private void refuseCommits() {
		if (!_refusing) {
			kb().addCommitChecker(_refusal);
			_refusing = true;
		}
	}

	private void acceptCommits() {
		if (_refusing) {
			kb().removeCommitChecker(_refusal);
			_refusing = false;
		}
	}

	private FormControl newForm(TLObject object) {
		return new FormControl(_reactContext, object, "no model", NoTokenHandling.INSTANCE);
	}

	private static List<TLObject> taskInstances() {
		return MetaElementUtil.getAllDirectInstancesOf(type(TASK), TLObject.class);
	}

	private static AbstractFieldModel fieldModel(AttributeFieldControl field) {
		return (AbstractFieldModel) ((ReactFormFieldControl) field.getInnerControl()).getFieldModel();
	}

	private static DefaultViewContext viewContext(FormControl form) {
		DefaultViewContext result = new DefaultViewContext(reactContext());
		result.setFormModel(form);
		return result;
	}

	private static ReactContext reactContext() {
		return new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
	}

	private static ViewAction action(String xml) throws ConfigurationException {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestFormSaveCommitFailure.class);
		Map<String, ConfigurationDescriptor> descriptors = new HashMap<>();
		descriptors.put(STORE_FORM_STATE, TypedConfiguration.getConfigurationDescriptor(StoreFormStateAction.Config.class));
		descriptors.put(WITH_TRANSACTION, TypedConfiguration.getConfigurationDescriptor(WithTransactionAction.Config.class));
		descriptors.put(LeaveEditModeAction.Config.TAG_NAME,
			TypedConfiguration.getConfigurationDescriptor(LeaveEditModeAction.Config.class));
		ConfigurationReader reader = new ConfigurationReader(context, descriptors);
		reader.setSource(CharacterContents.newContent(xml));
		@SuppressWarnings("unchecked")
		PolymorphicConfiguration<? extends ViewAction> config =
			(PolymorphicConfiguration<? extends ViewAction>) reader.read();
		ViewAction result = context.getInstance(config);
		context.checkErrors();
		return result;
	}

	/**
	 * {@link AbstractCompositionControl} over the tasks of the form object, without a presentation.
	 */
	private static class CompositionControl extends AbstractCompositionControl {

		CompositionControl(ReactContext context, FormControl form) {
			super(context, form, TASKS, "TLPanel");
		}

		@Override
		protected void buildContent(List<? extends TLObject> rows, boolean editMode) {
			// No presentation.
		}

		@Override
		protected void refreshRows() {
			// No presentation.
		}
	}

	/**
	 * The test suite, starting the services building the fields and the scripting the model
	 * computes with.
	 */
	public static Test suite() {
		return suiteWith(TestFormSaveCommitFailure.class, TypeIndex.Module.INSTANCE,
			ThemeFactory.Module.INSTANCE, ResourcesModule.Module.INSTANCE, FieldControlService.Module.INSTANCE,
			LabelProviderService.Module.INSTANCE, SearchBuilder.Module.INSTANCE);
	}

}
