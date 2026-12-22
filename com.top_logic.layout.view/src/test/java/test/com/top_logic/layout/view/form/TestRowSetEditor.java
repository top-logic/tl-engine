/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.form;

import java.util.ArrayList;
import java.util.List;

import junit.framework.Test;

import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.base.locking.handler.NoTokenHandling;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.layout.ReactStackControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.form.AttributeRowSetBinding;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.form.FormControl;
import com.top_logic.layout.view.form.FormModel;
import com.top_logic.layout.view.form.RowSetEditor;
import com.top_logic.layout.view.form.TLObjectOverlay;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.util.TLContextManager;

/**
 * Tests that a {@link RowSetEditor} edits the rows of a form object for a presentation that is a
 * control of its own kind - here a {@link ReactStackControl} - following the edit mode of the form.
 */
@SuppressWarnings("javadoc")
public class TestRowSetEditor extends AbstractModelAccessTest {

	private FormControl _form;

	private ReactStackControl _stack;

	private Recorder _presentation;

	private RowSetEditor _editor;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		ReactContext context =
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
		TLContextManager.inPersonContext(_responsible, () -> {
			_form = new FormControl(context, _project, "no model", NoTokenHandling.INSTANCE);
			_stack = new ReactStackControl(context, List.of());
			_presentation = new Recorder();
			_editor = new RowSetEditor(_stack, _presentation, _form, new AttributeRowSetBinding(TASKS));
			_editor.init();
		});
	}

	@Override
	protected Person initialUser() {
		return _responsible;
	}

	@Override
	protected void tearDown() throws Exception {
		_editor = null;
		_presentation = null;
		_stack = null;
		_form = null;
		super.tearDown();
	}

	/**
	 * Outside edit mode, the stored rows are displayed read-only and no session runs.
	 */
	public void testViewMode() {
		assertEquals(List.of(_task), _presentation._rows);
		assertFalse(_presentation._editMode);
		assertNull(_editor.session());
		assertFalse(_editor.isEditable());
	}

	/**
	 * Entering edit mode starts a session whose rows are displayed editable; a row added through
	 * the editor is announced as a change of the rows and saved with the form.
	 */
	public void testEditAndSave() {
		assertTrue(_form.enterEditMode());

		assertNotNull(_editor.session());
		assertTrue(_presentation._editMode);
		assertTrue(_editor.isEditable());
		assertEquals(1, _presentation._rows.size());
		assertTrue(_presentation._rows.get(0) instanceof TLObjectOverlay);
		assertTrue("The form state change is announced.", _presentation._formStateChanges > 0);

		int refreshes = _presentation._refreshes;
		TLObject added = _editor.addRow(task -> task.tUpdateByName(NAME, "added"));
		assertNotNull(added);
		assertEquals(refreshes + 1, _presentation._refreshes);
		assertEquals(2, _editor.session().currentRows().size());

		_form.executeSave();

		assertNull(_editor.session());
		assertFalse(_presentation._editMode);
		List<?> tasks = (List<?>) _project.tValueByName(TASKS);
		assertEquals(2, tasks.size());
		assertEquals("added", ((TLObject) tasks.get(1)).tValueByName(NAME));
	}

	/**
	 * A value written into the editing buffer of the form object is announced with that buffer.
	 */
	public void testOwnerValueWritten() {
		assertTrue(_form.enterEditMode());
		TLObject owner = _editor.ownerObject();
		assertTrue(owner instanceof TLObjectOverlay);

		owner.tUpdateByName(NAME, "renamed");

		assertTrue("The change of the object holding the rows is announced.",
			_presentation._writtenBuffers.contains(owner));
	}

	/**
	 * Cancelling the edit ends the session and displays the stored rows again.
	 */
	public void testCancel() {
		assertTrue(_form.enterEditMode());
		_editor.addRow(null);

		_form.executeCancel();

		assertNull(_editor.session());
		assertFalse(_presentation._editMode);
		assertEquals(List.of(_task), _presentation._rows);
		assertTrue("The cleared validation state is displayed.", _presentation._errorUpdates > 0);
	}

	/**
	 * A disposed control no longer follows the form.
	 */
	public void testDisposedWithControl() {
		_stack.cleanupTree();
		int builds = _presentation._builds;

		assertTrue(_form.enterEditMode());

		assertNull(_editor.session());
		assertEquals(builds, _presentation._builds);
	}

	/**
	 * {@link RowSetEditor.Presentation} recording the calls of the editor.
	 */
	private static class Recorder implements RowSetEditor.Presentation {

		List<? extends TLObject> _rows = List.of();

		boolean _editMode;

		int _builds;

		int _refreshes;

		int _formStateChanges;

		int _errorUpdates;

		final List<TLObject> _writtenBuffers = new ArrayList<>();

		@Override
		public void buildContent(List<? extends TLObject> rows, boolean editMode) {
			_rows = new ArrayList<>(rows);
			_editMode = editMode;
			_builds++;
		}

		@Override
		public void refreshRows() {
			_refreshes++;
		}

		@Override
		public void formStateChanged(FormModel source) {
			_formStateChanges++;
		}

		@Override
		public void valueWritten(TLObject buffer, TLStructuredTypePart part) {
			_writtenBuffers.add(buffer);
		}

		@Override
		public void updateErrorDisplay() {
			_errorUpdates++;
		}
	}

	/**
	 * The test suite, starting the services creating the columns and the fields of the cells.
	 */
	public static Test suite() {
		return suiteWith(TestRowSetEditor.class, FieldControlService.Module.INSTANCE,
			ColumnProviderService.Module.INSTANCE);
	}

}
