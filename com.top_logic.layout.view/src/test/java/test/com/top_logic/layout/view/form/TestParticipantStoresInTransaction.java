/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.form;

import junit.framework.Test;

import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.base.locking.handler.NoTokenHandling;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.service.UpdateEvent;
import com.top_logic.knowledge.service.event.CommitChecker;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.form.FormControl;
import com.top_logic.layout.view.form.FormModel;
import com.top_logic.layout.view.form.FormModelListener;
import com.top_logic.layout.view.form.FormParticipant;
import com.top_logic.layout.view.form.TLObjectOverlay;
import com.top_logic.model.TLObject;
import com.top_logic.model.impl.TransientObjectFactory;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests that a {@link FormParticipant} of another package, which stores a persistent object in a
 * transaction of its own, keeps a form over a new (transient) object in its edit session until the
 * outermost transaction is committed, see {@link FormControl#joinStore(Transaction)}.
 */
public class TestParticipantStoresInTransaction extends AbstractModelAccessTest {

	private static final ResKey COMMIT_REFUSED = com.top_logic.util.model.I18NConstants.CONSTRAINTS_VIOLATED;

	private static final ResKey UNSAVED_CHANGES =
		com.top_logic.layout.view.command.I18NConstants.ERROR_FORM_HAS_UNSAVED_CHANGES;

	private static final String STORED_TASK = "task";

	private static final String CHANGED_TASK = "changed task";

	private static final String NEW_PROJECT = "new project";

	/** Refuses every commit while registered. */
	private final CommitChecker _refusal = new CommitChecker() {
		@Override
		public void checkCommit(UpdateEvent event) {
			throw new TopLogicException(COMMIT_REFUSED);
		}
	};

	private FormControl _form;

	private StoringParticipant _participant;

	private TLObjectOverlay _overlay;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		TLObject newProject = TransientObjectFactory.INSTANCE.createObject(type(PROJECT));
		_form = new FormControl(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")), newProject,
			"no model", NoTokenHandling.INSTANCE);
		_participant = new StoringParticipant(_form, _task);
		_form.addFormModelListener(_participant);
		assertTrue(_form.enterEditMode());
		_overlay = _form.getOverlay();
		_overlay.tUpdateByName(NAME, NEW_PROJECT);
		_participant.buffer().tUpdateByName(NAME, CHANGED_TASK);
	}

	@Override
	protected void tearDown() throws Exception {
		kb().removeCommitChecker(_refusal);
		_form = null;
		_participant = null;
		_overlay = null;
		super.tearDown();
	}

	/**
	 * The test is about the edit session, not about the access rights.
	 */
	@Override
	protected boolean checksSecurity() {
		return false;
	}

	/**
	 * The commit of the outer transaction is refused: the form goes on with its edit session and
	 * the input of the participant.
	 */
	public void testOuterCommitRefused() {
		kb().addCommitChecker(_refusal);
		try {
			try (Transaction tx = kb().beginTransaction()) {
				_form.executeStoreState();
				assertInputKept(CHANGED_TASK);
				tx.commit();
			}
			fail("A refused commit must be reported.");
		} catch (TopLogicException ex) {
			assertEquals(COMMIT_REFUSED, ex.getErrorKey());
		}
		kb().removeCommitChecker(_refusal);

		assertInputKept(STORED_TASK);

		storeAndCommit();
	}

	/**
	 * The outer transaction is rolled back: the form goes on with its edit session and the input of
	 * the participant.
	 */
	public void testOuterTransactionRolledBack() {
		try (Transaction tx = kb().beginTransaction()) {
			_form.executeStoreState();
			assertInputKept(CHANGED_TASK);
			// Leaving the outer transaction without commit rolls it back.
		}

		assertInputKept(STORED_TASK);

		storeAndCommit();
	}

	/**
	 * The outer transaction is committed: the form continues in a fresh edit session.
	 */
	public void testOuterTransactionCommitted() {
		storeAndCommit();
	}

	/**
	 * The transaction of the participant is the outermost one: the form continues in a fresh edit
	 * session when the store returns.
	 */
	public void testOwnTransactionCommitted() {
		_form.executeStoreState();

		assertContinued();
	}

	private void storeAndCommit() {
		try (Transaction tx = kb().beginTransaction()) {
			_form.executeStoreState();
			assertInputKept(CHANGED_TASK);
			tx.commit();
		}

		assertContinued();
	}

	/**
	 * Asserts that the form is in the edit session the test started, with the input of the
	 * participant as unsaved change.
	 *
	 * @param visibleName
	 *        The name the task has in the current transaction.
	 */
	private void assertInputKept(String visibleName) {
		assertTrue(_form.isEditMode());
		assertSame("The edit session goes on.", _overlay, _form.getOverlay());
		assertEquals(NEW_PROJECT, _overlay.tValueByName(NAME));
		assertEquals(CHANGED_TASK, _participant.buffer().tValueByName(NAME));
		assertEquals(visibleName, _task.tValueByName(NAME));
		assertTrue(_form.isDirty());
		try {
			_form.leaveEditMode();
			fail("A form with unsaved changes must not leave the edit mode.");
		} catch (TopLogicException ex) {
			assertEquals(UNSAVED_CHANGES, ex.getErrorKey());
		}
		assertTrue(_form.isEditMode());
	}

	/**
	 * Asserts that the input of the participant is stored and the form continued in a fresh edit
	 * session.
	 */
	private void assertContinued() {
		assertEquals(CHANGED_TASK, _task.tValueByName(NAME));
		assertTrue(_form.isEditMode());
		assertNotSame("A fresh edit session started.", _overlay, _form.getOverlay());
		assertEquals(NEW_PROJECT, _form.getOverlay().tValueByName(NAME));
		assertFalse(_participant.buffer().isDirty());
		assertFalse(_form.isDirty());
		_form.leaveEditMode();
		assertFalse(_form.isEditMode());
	}

	/**
	 * {@link FormParticipant} editing a stored object in a buffer of its own, which it stores in a
	 * transaction of its own.
	 */
	private static class StoringParticipant implements FormParticipant, FormModelListener {

		private final FormControl _form;

		private final TLObject _edited;

		private final TLObjectOverlay _buffer;

		StoringParticipant(FormControl form, TLObject edited) {
			_form = form;
			_edited = edited;
			_buffer = new TLObjectOverlay(edited);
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
		public void persist(Transaction tx) {
			// Stored by applyState(), which also runs for a form over a new object.
		}

		@Override
		public void applyState() {
			if (!_buffer.isDirty()) {
				return;
			}
			try (Transaction tx = _edited.tKnowledgeBase().beginTransaction()) {
				_form.bufferSave().store(_buffer);
				tx.afterCommit(changes -> _buffer.reset());
				_form.joinStore(tx);
				tx.commit();
			}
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
		return suite(TestParticipantStoresInTransaction.class);
	}

}
