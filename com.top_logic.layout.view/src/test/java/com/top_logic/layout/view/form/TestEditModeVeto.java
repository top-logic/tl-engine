/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.List;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.layout.view.form.TestFormLocking;
import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.base.locking.LockService;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.control.overlay.DirtyConfirmDialogControl;
import com.top_logic.layout.react.dirty.ChannelVetoException;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.VetoFixture;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.element.FormElement;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.config.SearchBuilder;

/**
 * A form while another form with unsaved input depends on its
 * {@link FormElement.Config#getEditMode() edit-mode channel}: mode, lock, input and channel agree
 * after every answer, for the object of the form and for a further one edited in its
 * {@code <object-fields>}.
 */
public class TestEditModeVeto extends AbstractModelAccessTest {

	private static final String INPUT = "item";

	private static final String FURTHER = "further";

	private static final String EDIT_MODE = "editMode";

	private static final String CHANGED = "changed";

	private VetoFixture _window;

	private DefaultViewChannel _input;

	private ViewChannel _editMode;

	private FormControl _form;

	private String _stored;

	/** The further object edited in the form. */
	private TLObject _further;

	/** The value the channel refuses to take, {@code null} for none. */
	private Boolean _refused;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_window = new VetoFixture();
		_window.form.executeDiscard();
		_input = new DefaultViewChannel(INPUT);
		_input.set(_project);
		_editMode = _window.channel(EDIT_MODE, Boolean.FALSE);
		_window.context.registerChannel(INPUT, _input);
		_window.context.registerChannel(EDIT_MODE, _editMode);
		_further = newObject(qualified(PROJECT), FURTHER);
		DefaultViewChannel further = new DefaultViewChannel(FURTHER);
		further.set(_further);
		_window.context.registerChannel(FURTHER, further);
		FormElement.Config config = (FormElement.Config) TypedConfiguration.parse("form", FormElement.Config.class,
			CharacterContents.newContent("<form input='" + INPUT + "' editMode='" + EDIT_MODE + "'>"
				+ "<object-fields inputs='" + FURTHER + "' object='$" + FURTHER + "'><field attribute='" + NAME
				+ "'/></object-fields></form>"));
		DefaultInstantiationContext problems = new DefaultInstantiationContext(TestEditModeVeto.class);
		FormElement element = (FormElement) problems.getInstance(config);
		problems.checkErrors();
		_form = (FormControl) element.createControl(_window.context);
		_form.attach();
		_stored = (String) _project.tValueByName(NAME);
	}

	@Override
	protected void tearDown() throws Exception {
		_refused = null;
		_window.refuseFinally = false;
		_window.form.executeDiscard();
		_form.cleanupTree();
		super.tearDown();
	}

	@Override
	protected Person initialUser() {
		return _root;
	}

	/** Editing asks: the object is neither locked nor edited before the answer. */
	public void testEditAsks() {
		_window.form.edit();

		_form.executeCommand(FormControl.CMD_EDIT, Map.of());
		assertTrue("The user is asked.", _window.dialogs.isOpen());
		assertViewed();
		_window.dialogs.cancel();
		assertViewed();

		_form.executeCommand(FormControl.CMD_EDIT, Map.of());
		_window.dialogs.discard();
		assertEdited(false);
		assertEquals(2, _window.dialogs.opened());
	}

	/** An edit refused for good leaves the form in view mode, without the lock. */
	public void testRefusedEdit() {
		_window.refuseFinally = true;
		assertRefused(FormControl.CMD_EDIT);
		assertViewed();

		_window.refuseFinally = false;
		_form.executeCommand(FormControl.CMD_EDIT, Map.of());
		assertEdited(false);
	}

	/** A refusal nobody could foresee releases the lock just taken. */
	public void testEditRefusedAtTheWrite() {
		refuseWriting(Boolean.TRUE);
		assertRefused(FormControl.CMD_EDIT);
		assertViewed();
	}

	/** Cancelling asks: the input and the lock are kept until the answer. */
	public void testCancelAsks() {
		editAndChange();
		_window.form.edit();

		_form.executeCommand(FormControl.CMD_CANCEL, Map.of());
		assertEdited(true);
		_window.dialogs.cancel();
		assertEdited(true);

		_form.executeCommand(FormControl.CMD_CANCEL, Map.of());
		_window.dialogs.discard();
		assertViewed();
		assertStored(false);
	}

	/** Cancelling that is refused for good keeps the input and the lock. */
	public void testRefusedCancel() {
		editAndChange();
		_window.refuseFinally = true;
		assertRefused(FormControl.CMD_CANCEL);
		assertEdited(true);
	}

	/** Saving asks before anything is stored; one answer saves and leaves the edit mode. */
	public void testSaveAsks() {
		editAndChange();
		_window.form.edit();

		_form.executeCommand(FormControl.CMD_SAVE, Map.of());
		assertEdited(true);
		assertStored(false);
		_window.dialogs.cancel();
		assertEdited(true);
		assertStored(false);

		_form.executeCommand(FormControl.CMD_SAVE, Map.of());
		_window.dialogs.discard();
		assertViewed();
		assertStored(true);
	}

	/** Saving that is refused for good stores nothing. */
	public void testRefusedSave() {
		editAndChange();
		_window.refuseFinally = true;
		assertRefused(FormControl.CMD_SAVE);
		assertEdited(true);
		assertStored(false);
	}

	/** What is stored stays stored: refused at the write, the form goes on editing the stored object. */
	public void testSaveRefusedAtTheWrite() {
		editAndChange();
		refuseWriting(Boolean.FALSE);
		assertRefused(FormControl.CMD_SAVE);
		assertStored(true);
		assertEdited(false);
	}

	/** Leaving the edit mode without changes asks as well. */
	public void testLeaveAsks() {
		_form.enterEditMode();
		_window.form.edit();
		try {
			_form.leaveEditMode();
			fail("The user is asked.");
		} catch (ChannelVetoException ex) {
			DirtyConfirmDialogControl.openDialog(_window.context, ex);
		}
		assertEdited(false);
		_window.dialogs.discard();
		assertViewed();
	}

	/** Switching the object asks once about both forms, before the object changes. */
	public void testObjectSwitchAsksOnce() {
		_form.enterEditMode();
		_window.form.edit();

		assertFalse("The other form objects to the switch.", _input.dirtyHandlers().isEmpty());
		_window.form.executeDiscard();
		_input.set(_otherProject);
		assertFalse(_form.isEditMode());
		assertEquals(Boolean.FALSE, _editMode.get());
		assertNotLocked(_project, _further);
	}

	/**
	 * A form no longer displayed gives its lock back, whoever objects; displayed again, it goes on
	 * editing.
	 */
	public void testHiddenForm() {
		_form.enterEditMode();
		_window.form.edit();

		_form.detach();
		assertFalse(_form.isEditMode());
		assertNotLocked(_project, _further);

		_form.attach();
		assertEdited(false);
		assertEquals("Nothing to ask.", 0, _window.dialogs.opened());
	}

	/** A deleted object is gone: the form ends its edit, and the channel follows with the answer. */
	public void testDeletedObject() {
		_form.enterEditMode();
		_window.form.edit();

		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			_project.tDelete();
			tx.commit();
		}
		_form.executeCommand(FormControl.CMD_SAVE, Map.of());
		assertFalse(_form.isEditMode());
		assertNull(_form.getCurrentObject());
		assertNotLocked(_further);
		assertTrue("The user is asked.", _window.dialogs.isOpen());
		_window.dialogs.discard();
		assertEquals(Boolean.FALSE, _editMode.get());
	}

	private void editAndChange() {
		_form.executeCommand(FormControl.CMD_EDIT, Map.of());
		_form.getOverlay().tUpdateByName(NAME, CHANGED);
		furtherFields().getCurrentObject().tUpdateByName(NAME, CHANGED);
		assertEdited(true);
	}

	/** Lets the channel refuse the given value without announcing it before. */
	private void refuseWriting(Boolean value) {
		_refused = value;
		_editMode.addVetoListener(new ViewChannel.VetoListener() {
			@Override
			public List<StateHandler> checkVeto(ViewChannel sender, Object oldValue, Object newValue) {
				if (newValue.equals(_refused)) {
					throw new VetoFixture.Refused();
				}
				return List.of();
			}

			@Override
			public List<StateHandler> checkDirty(ViewChannel sender) {
				return List.of();
			}
		});
	}

	private void assertRefused(String command) {
		try {
			_form.executeCommand(command, Map.of());
			fail("The refusal is the failure of the command.");
		} catch (VetoFixture.Refused ex) {
			// Expected.
		}
	}

	private void assertViewed() {
		assertFalse("View mode.", _form.isEditMode());
		assertEquals(Boolean.FALSE, _editMode.get());
		assertNotLocked(_project, _further);
	}

	private void assertEdited(boolean dirty) {
		assertTrue("Edit mode.", _form.isEditMode());
		assertEquals(Boolean.TRUE, _editMode.get());
		assertEquals("Unsaved input.", dirty, _form.isDirty());
		assertTrue("Both objects are edited.", furtherFields().isEditMode());
		TestFormLocking.assertLocked(_project);
		TestFormLocking.assertLocked(_further);
	}

	private static void assertNotLocked(TLObject... objects) {
		for (TLObject object : objects) {
			TestFormLocking.assertNotLocked(object);
		}
	}

	private void assertStored(boolean changed) {
		assertEquals(changed ? CHANGED : _stored, _project.tValueByName(NAME));
		assertEquals(changed ? CHANGED : FURTHER, _further.tValueByName(NAME));
	}

	private ObjectFieldsControl furtherFields() {
		return (ObjectFieldsControl) _form.visibleChildren().stream()
			.filter(ObjectFieldsControl.class::isInstance).findFirst().get();
	}

	/** The model and the services of the view layer. */
	public static Test suite() {
		return suiteWith(TestEditModeVeto.class, TypeIndex.Module.INSTANCE, ThemeFactory.Module.INSTANCE,
			ResourcesModule.Module.INSTANCE, FieldControlService.Module.INSTANCE, LabelProviderService.Module.INSTANCE,
			SearchBuilder.Module.INSTANCE, LockService.Module.INSTANCE);
	}
}
