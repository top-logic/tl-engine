/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.form;

import java.util.List;
import java.util.function.Consumer;

import junit.framework.Test;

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
import com.top_logic.layout.view.form.AttributeFieldControl;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.form.FormControl;
import com.top_logic.layout.view.form.FormModel;
import com.top_logic.layout.view.form.ObjectFieldsControl;
import com.top_logic.layout.view.form.TLObjectOverlay;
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

	private TLObject _holder;

	private TLObject _detail;

	/** Creates the objects and the context of one form. */
	private void init() {
		_messages = new RecordingErrorSink();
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
