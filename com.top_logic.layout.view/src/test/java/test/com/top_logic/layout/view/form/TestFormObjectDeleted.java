/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.form;

import java.util.List;
import java.util.function.Consumer;

import junit.framework.Test;

import test.com.top_logic.basic.AssertNoErrorLogListener;
import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.base.locking.handler.NoTokenHandling;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.form.AttributeFieldControl;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.form.FormControl;
import com.top_logic.layout.view.form.FormModel;
import com.top_logic.layout.view.form.ObjectFieldsControl;
import com.top_logic.layout.view.form.TLObjectOverlay;
import com.top_logic.mig.html.layout.GlobalModelEventForwarder;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.util.Resources;

/**
 * Tests storing a {@link FormControl} whose object, or the object an {@link ObjectFieldsControl} in it
 * edits, was deleted elsewhere: this never looks like a successful save, and the user is told once
 * when input is lost.
 */
@SuppressWarnings("javadoc")
public class TestFormObjectDeleted extends AbstractModelAccessTest {

	private static final String OBJECT_FIELDS_MODULE = "TestViewObjectFields";

	private static final String DETAIL = "detail";

	private static final ResKey REJECTED = com.top_logic.layout.view.command.I18NConstants.ERROR_FORM_HAS_VALIDATION_ERRORS;

	/** The ways to store a form. */
	private static final List<Consumer<FormControl>> STORES =
		List.of(FormControl::executeSave, FormControl::executeApply, FormControl::executeStoreState);

	private RecordingErrorSink _messages;

	private ReactContext _reactContext;

	/** Delivers the changes committed to the knowledge base to the displayed controls. */
	private GlobalModelEventForwarder _scope;

	private TLObject _holder;

	private TLObject _detail;

	private AssertNoErrorLogListener _log;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		// What fails after a commit or an interaction is logged only.
		_log = new AssertNoErrorLogListener(false);
	}

	@Override
	protected void tearDown() throws Exception {
		_log.deactivate();
		super.tearDown();
	}

	@Override
	protected void runTest() throws Throwable {
		super.runTest();
		_log.assertNoErrorLogged("Following the deletion.");
	}

	/** Creates the objects and the context of one form. */
	private void init() {
		_messages = new RecordingErrorSink();
		_scope = GlobalModelEventForwarder.createForWindow();
		_reactContext = new DefaultViewContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")))
				.withErrorSink(_messages);
		_holder = newObject(OBJECT_FIELDS_MODULE + ":Holder", "holder");
		_detail = newObject(OBJECT_FIELDS_MODULE + ":Detail", "detail");
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			_holder.tUpdateByName(DETAIL, _detail);
			tx.commit();
		}
	}

	@Override
	protected boolean checksSecurity() {
		return false;
	}

	/**
	 * Input for a deleted object is lost, which is told once.
	 */
	public void testChanged() {
		for (Consumer<FormControl> store : STORES) {
			init();
			FormControl form = newForm();
			AttributeFieldControl name = field(form, NAME);
			assertTrue(form.enterEditMode());
			fieldModel(name).setValue("changed");
			delete(_holder);

			store.accept(form);
			assertEnded(form, List.of(inputLost()));
			store.accept(form);
			assertEnded(form, List.of(inputLost()));
		}
	}

	/**
	 * Without input, the edit just ends.
	 */
	public void testUnchanged() {
		for (Consumer<FormControl> store : STORES) {
			init();
			FormControl form = newForm();
			AttributeFieldControl name = field(form, NAME);
			assertTrue(form.enterEditMode());
			// Changed and changed back.
			fieldModel(name).setValue("changed");
			fieldModel(name).setValue("holder");
			delete(_holder);

			store.accept(form);
			assertEnded(form, List.of());
		}
	}

	/**
	 * A value written by no field of the form, e.g. by a listener, is input as well.
	 */
	public void testChangedWithoutField() {
		for (Consumer<FormControl> store : STORES) {
			init();
			FormControl form = newForm();
			assertTrue(form.enterEditMode());
			form.getOverlay().tUpdateByName(NAME, "changed");
			delete(_holder);

			store.accept(form);
			assertEnded(form, List.of(inputLost()));
		}
	}

	/**
	 * An input entered or rejected only after the deletion is lost as well.
	 */
	public void testInputAfterDeletion() {
		for (boolean rejected : new boolean[] { false, true }) {
			for (Consumer<FormControl> store : STORES) {
				init();
				FormControl form = newForm();
				AttributeFieldControl name = field(form, NAME);
				assertTrue(form.enterEditMode());
				delete(_holder);
				if (rejected) {
					fieldModel(name).setError(REJECTED);
				} else {
					fieldModel(name).setValue("changed");
				}

				store.accept(form);
				assertEnded(form, List.of(inputLost()));
			}
		}
	}

	/**
	 * Within the transaction deleting the object, the edit goes on until the commit; a rollback
	 * keeps the input.
	 */
	public void testDeletedInOpenTransaction() {
		for (boolean commit : new boolean[] { false, true }) {
			init();
			FormControl form = newForm();
			AttributeFieldControl name = field(form, NAME);
			assertTrue(form.enterEditMode());
			fieldModel(name).setValue("changed");

			Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE);
			try {
				_holder.tDelete();
				assertNull(form.executeStoreState());
				assertNull(form.executeStoreState());
				assertTrue(form.isEditMode());
				assertEquals(List.of(), _messages.shown());
				if (commit) {
					tx.commit();
				}
			} finally {
				tx.rollback();
			}

			if (commit) {
				assertEnded(form, List.of(inputLost()));
			} else {
				assertTrue(form.isDirty());
				form.executeSave();
				assertFalse(form.isEditMode());
				assertEquals(List.of(), _messages.shown());
				assertEquals("changed", _holder.tValueByName(NAME));
			}
		}
	}

	/**
	 * The form is saved when the object edited along with its object was deleted; input for that
	 * object is lost, which is told once.
	 */
	public void testReferencedObjectDeleted() {
		for (String input : new String[] { null, "changed" }) {
			init();
			FormControl form = newForm();
			AttributeFieldControl name = field(form, NAME);
			ObjectFieldsControl nested = new ObjectFieldsControl(_reactContext, form, DETAIL, false, null);
			AttributeFieldControl detailName = field(nested, NAME);
			assertTrue(form.enterEditMode());
			fieldModel(name).setValue("new holder");
			if (input != null) {
				fieldModel(detailName).setValue(input);
			}
			delete(_detail);

			form.executeSave();
			assertFalse(form.isEditMode());
			assertEquals("new holder", _holder.tValueByName(NAME));
			assertEquals(input == null ? List.of() : List.of(inputLost()), _messages.shown());
		}
	}

	private void assertEnded(FormControl form, List<String> messages) {
		assertFalse(form.isEditMode());
		assertFalse(form.isDirty());
		assertNull("The deleted object is not displayed as if it was saved.", form.getCurrentObject());
		assertEquals(messages, _messages.shown());
	}

	private static String inputLost() {
		return "info: " + Resources.getInstance()
			.getString(com.top_logic.layout.view.I18NConstants.INPUT_LOST_OBJECT_DELETED);
	}

	/**
	 * A changed part in a composition of the form object was deleted: the save stores the rest.
	 */
	public void testPartOfComposition() {
		for (Consumer<FormControl> store : STORES) {
			for (boolean changed : new boolean[] { false, true }) {
				init();
				TLObject deleted = newObject(qualified(ITEM), "deleted");
				TLObject kept = newObject(qualified(ITEM), "kept");
				_holder = newObject(qualified(STEP), "step");
				try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
					_holder.tUpdateByName(ITEMS, List.of(deleted, kept));
					tx.commit();
				}
				FormControl form = newForm();
				assertTrue(form.enterEditMode());
				TLObjectOverlay deletedPart = new TLObjectOverlay(deleted);
				if (changed) {
					deletedPart.tUpdateByName(NAME, "changed");
				}
				TLObjectOverlay keptPart = new TLObjectOverlay(kept);
				keptPart.tUpdateByName(NAME, "kept1");
				form.getOverlay().tUpdateByName(ITEMS, List.of(deletedPart, keptPart));
				form.getOverlay().tUpdateByName(NAME, "step1");
				delete(deleted);

				store.accept(form);
				assertEquals("step1", _holder.tValueByName(NAME));
				assertEquals(List.of(kept), _holder.tValueByName(ITEMS));
				assertEquals("kept1", kept.tValueByName(NAME));
				assertEquals(changed ? List.of(inputLost()) : List.of(), _messages.shown());
			}
		}
	}

	/** What the user enters into a field. */
	private enum Input {
		/** Nothing. */
		NONE,

		/** A value. */
		CHANGED,

		/** An input the field rejects, with no value changed. */
		REJECTED;

		void enter(AttributeFieldControl field) {
			switch (this) {
				case NONE:
					break;
				case CHANGED:
					fieldModel(field).setValue("changed");
					break;
				case REJECTED:
					fieldModel(field).setError(TestFormObjectDeleted.REJECTED);
					break;
			}
		}

		List<String> messages() {
			return this == NONE ? List.of() : List.of(inputLost());
		}
	}

	/**
	 * The form learns about the deletion by the model event: input is lost, which is told once, also
	 * when a save follows.
	 */
	public void testEvent() {
		for (Input input : Input.values()) {
			init();
			FormControl form = displayedForm();
			AttributeFieldControl name = field(form, NAME);
			assertTrue(form.enterEditMode());
			input.enter(name);
			delete(_holder);
			assertTrue(form.isEditMode());

			_scope.synthesizeModelEvents();
			assertEnded(form, input.messages());
			form.executeSave();
			_scope.synthesizeModelEvents();
			assertEnded(form, input.messages());
		}
	}

	/** The event reaching the form after a save that found the object deleted adds no message. */
	public void testEventAfterSave() {
		init();
		FormControl form = displayedForm();
		AttributeFieldControl name = field(form, NAME);
		assertTrue(form.enterEditMode());
		Input.CHANGED.enter(name);
		delete(_holder);

		form.executeSave();
		_scope.synthesizeModelEvents();
		assertEnded(form, List.of(inputLost()));
	}

	public void testEventInViewMode() {
		init();
		FormControl form = displayedForm();
		field(form, NAME);
		delete(_holder);

		_scope.synthesizeModelEvents();
		assertEnded(form, List.of());
	}

	/** A form hidden with its input is told about the deletion when it is displayed again. */
	public void testCatchUp() {
		for (Input input : Input.values()) {
			init();
			FormControl form = displayedForm();
			AttributeFieldControl name = field(form, NAME);
			assertTrue(form.enterEditMode());
			input.enter(name);
			form.detach();
			delete(_holder);
			_scope.synthesizeModelEvents();
			assertEquals(List.of(), _messages.shown());

			form.attach();
			assertEnded(form, input.messages());
		}
	}

	/** A form that is hidden in the interaction that deleted its object. */
	public void testHiddenAfterDeletion() {
		for (Input input : Input.values()) {
			init();
			FormControl form = displayedForm();
			AttributeFieldControl name = field(form, NAME);
			assertTrue(form.enterEditMode());
			input.enter(name);
			delete(_holder);

			form.detach();
			assertFalse(form.isEditMode());
			assertEquals(input.messages(), _messages.shown());
			form.attach();
			assertEnded(form, input.messages());
		}
	}

	/**
	 * The input of the form changes to another object, or none, before the event arrives - e.g.
	 * because the selection of a table leaves the deleted object.
	 */
	public void testObjectSwitchedAfterDeletion() {
		for (Input input : Input.values()) {
			for (boolean other : new boolean[] { false, true }) {
				init();
				DefaultViewChannel channel = new DefaultViewChannel("input");
				channel.set(_holder);
				FormControl form = displayedForm();
				form.setInputChannel(channel);
				AttributeFieldControl name = field(form, NAME);
				assertTrue(form.enterEditMode());
				input.enter(name);
				TLObject next = other ? newObject(OBJECT_FIELDS_MODULE + ":Holder", "other") : null;
				delete(_holder);

				channel.set(next);
				_scope.synthesizeModelEvents();
				assertEquals(next, form.getCurrentObject());
				assertEquals(input.messages(), _messages.shown());
			}
		}
	}

	/** Who cancels the edit is not told about the input, also when the object is deleted. */
	public void testDiscarded() {
		for (boolean deleted : new boolean[] { false, true }) {
			init();
			FormControl form = displayedForm();
			AttributeFieldControl name = field(form, NAME);
			assertTrue(form.enterEditMode());
			Input.CHANGED.enter(name);
			if (deleted) {
				delete(_holder);
			}
			form.executeCancel();
			_scope.synthesizeModelEvents();
			assertEquals(List.of(), _messages.shown());
		}
	}

	/** Input stored by the transaction that deletes the object is not lost, e.g. of a task finished. */
	public void testStoredBeforeDeletion() {
		for (boolean detach : new boolean[] { false, true }) {
			init();
			FormControl form = displayedForm();
			AttributeFieldControl name = field(form, NAME);
			assertTrue(form.enterEditMode());
			Input.CHANGED.enter(name);
			try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
				assertNotNull(form.executeStoreState());
				_holder.tDelete();
				tx.commit();
			}

			if (detach) {
				form.detach();
				form.attach();
			}
			_scope.synthesizeModelEvents();
			assertEnded(form, List.of());
		}
	}

	/** A rolled back deletion reaches no form. */
	public void testEventAfterRollback() {
		init();
		FormControl form = displayedForm();
		AttributeFieldControl name = field(form, NAME);
		assertTrue(form.enterEditMode());
		Input.CHANGED.enter(name);
		Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE);
		_holder.tDelete();
		tx.rollback();

		_scope.synthesizeModelEvents();
		assertTrue(form.isDirty());
		assertEquals(List.of(), _messages.shown());
	}

	/**
	 * The object edited along with the object of the form is deleted: input for it is lost, the
	 * form goes on with the rest.
	 */
	public void testEventForReferencedObject() {
		for (Input input : Input.values()) {
			for (boolean formFirst : new boolean[] { false, true }) {
				init();
				FormControl form = newForm();
				form.setModelScope(_scope);
				AttributeFieldControl name = field(form, NAME);
				ObjectFieldsControl nested = new ObjectFieldsControl(_reactContext, form, DETAIL, false, _scope);
				AttributeFieldControl detailName = field(nested, NAME);
				display(form, nested, formFirst);
				assertTrue(form.enterEditMode());
				Input.CHANGED.enter(name);
				input.enter(detailName);
				delete(_detail);

				_scope.synthesizeModelEvents();
				assertTrue(form.isDirty());
				assertNull(nested.getDisplayedObject());
				assertEquals(input.messages(), _messages.shown());

				form.executeSave();
				assertFalse(form.isEditMode());
				assertEquals("changed", _holder.tValueByName(NAME));
				assertEquals(input.messages(), _messages.shown());
			}
		}
	}

	/** The fields are hidden while their object is deleted, and displayed again. */
	public void testCatchUpForReferencedObject() {
		for (Input input : Input.values()) {
			init();
			FormControl form = newForm();
			form.setModelScope(_scope);
			ObjectFieldsControl nested = new ObjectFieldsControl(_reactContext, form, DETAIL, false, _scope);
			AttributeFieldControl detailName = field(nested, NAME);
			display(form, nested, true);
			assertTrue(form.enterEditMode());
			input.enter(detailName);
			nested.detach();
			delete(_detail);

			nested.attach();
			_scope.synthesizeModelEvents();
			assertTrue(form.isEditMode());
			assertEquals(input.messages(), _messages.shown());
		}
	}

	/** The reference pointing to another object is no deletion: the edited object stays with its input. */
	public void testReferenceChanged() {
		init();
		FormControl form = newForm();
		form.setModelScope(_scope);
		ObjectFieldsControl nested = new ObjectFieldsControl(_reactContext, form, DETAIL, false, _scope);
		AttributeFieldControl detailName = field(nested, NAME);
		display(form, nested, true);
		assertTrue(form.enterEditMode());
		Input.CHANGED.enter(detailName);
		TLObject other = newObject(OBJECT_FIELDS_MODULE + ":Detail", "other");
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			_holder.tUpdateByName(DETAIL, other);
			tx.commit();
		}

		_scope.synthesizeModelEvents();
		assertEquals(_detail, nested.getDisplayedObject());
		assertEquals(List.of(), _messages.shown());

		// Once it is deleted, its input is lost, which is reported once.
		delete(_detail);
		_scope.synthesizeModelEvents();
		assertEquals(other, nested.getDisplayedObject());
		assertEquals(Input.CHANGED.messages(), _messages.shown());
	}

	/**
	 * The object of the form is deleted together with the one edited along: one message, wherever
	 * the input was, and in whatever order the controls learn about it.
	 */
	public void testAllDeleted() {
		for (boolean formFirst : new boolean[] { false, true }) {
			for (Input input : Input.values()) {
				for (Input detailInput : Input.values()) {
					for (boolean event : new boolean[] { false, true }) {
						init();
						FormControl form = newForm();
						form.setModelScope(_scope);
						AttributeFieldControl name = field(form, NAME);
						ObjectFieldsControl nested =
							new ObjectFieldsControl(_reactContext, form, DETAIL, false, _scope);
						AttributeFieldControl detailName = field(nested, NAME);
						display(form, nested, formFirst);
						assertTrue(form.enterEditMode());
						input.enter(name);
						detailInput.enter(detailName);
						try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
							_detail.tDelete();
							_holder.tDelete();
							tx.commit();
						}

						if (event) {
							_scope.synthesizeModelEvents();
						}
						form.executeSave();
						_scope.synthesizeModelEvents();
						assertEnded(form, input == Input.NONE ? detailInput.messages() : input.messages());
						assertNull(nested.getDisplayedObject());
					}
				}
			}
		}
	}

	private static void display(FormControl form, ObjectFieldsControl nested, boolean formFirst) {
		if (formFirst) {
			form.attach();
			nested.attach();
		} else {
			nested.attach();
			form.attach();
		}
	}

	/** A form that is displayed and observes its object. */
	private FormControl displayedForm() {
		FormControl form = newForm();
		form.setModelScope(_scope);
		form.attach();
		return form;
	}

	private FormControl newForm() {
		return new FormControl(_reactContext, _holder, "no model", NoTokenHandling.INSTANCE);
	}

	private AttributeFieldControl field(FormModel form, String attribute) {
		AttributeFieldControl result =
			new AttributeFieldControl(_reactContext, form, form.getFormControl(), attribute, null, false, null);
		result.createChromeControl();
		return result;
	}

	private static AbstractFieldModel fieldModel(AttributeFieldControl field) {
		return (AbstractFieldModel) ((ReactFormFieldControl) field.getInnerControl()).getFieldModel();
	}

	/**
	 * The test suite, starting the services building the fields.
	 */
	public static Test suite() {
		return suiteWith(TestFormObjectDeleted.class, TypeIndex.Module.INSTANCE,
			ThemeFactory.Module.INSTANCE, ResourcesModule.Module.INSTANCE, FieldControlService.Module.INSTANCE,
			LabelProviderService.Module.INSTANCE, SearchBuilder.Module.INSTANCE);
	}

}
