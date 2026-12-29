/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.form;

import java.util.List;

import junit.framework.Test;

import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.base.locking.handler.NoTokenHandling;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.CommandErrors;
import com.top_logic.layout.react.control.layout.ReactStackControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.form.AttributeRowSetBinding;
import com.top_logic.layout.view.form.BoundFieldModel;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.form.FormControl;
import com.top_logic.layout.view.form.RowSetEditSession;
import com.top_logic.layout.view.form.RowSetEditor;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.util.Resources;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests the field model {@link RowSetEditSession#attributeModel(TLObject, TLStructuredTypePart)}
 * offers for an attribute of a row shown in a field of its own: it writes into the buffer of the
 * row, shows the errors and the mandatory state of the attribute, makes the form dirty, and is
 * dropped with the edit.
 */
public class TestRowSetAttributeModel extends AbstractModelAccessTest {

	private static final String STORED_NAME = "stored";

	private static final String RENAMED = "renamed";

	private TLObject _item;

	private FormControl _form;

	private RowSetEditor _editor;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		TLObject step;
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			step = DynamicModelService.getFactoryFor(MODULE).createObject(type(STEP));
			step.tUpdateByName(NAME, "step");
			_item = DynamicModelService.getFactoryFor(MODULE).createObject(type(ITEM));
			_item.tUpdateByName(NAME, STORED_NAME);
			step.tUpdateByName(ITEMS, List.of(_item));
			_project.tUpdateByName(STEPS, List.of(step));
			tx.commit();
		}
		DefaultReactContext context =
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
		TLContextManager.inPersonContext(_responsible, () -> {
			_form = new FormControl(context, step, "no model", NoTokenHandling.INSTANCE);
			_editor = new RowSetEditor(new ReactStackControl(context, List.of()), new NoPresentation(), _form,
				new AttributeRowSetBinding(ITEMS));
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
		_form = null;
		_item = null;
		super.tearDown();
	}

	/**
	 * Outside edit mode no attribute is edited.
	 */
	public void testNoModelOutsideEditMode() {
		assertNull(_editor.attributeModel(_item, namePart()));
	}

	/**
	 * The model holds the value of the row, writes an input into the buffer of the row and makes the
	 * form dirty; the row keeps its model.
	 */
	public void testWritesIntoRow() {
		assertTrue(_form.enterEditMode());
		TLObject row = row();
		BoundFieldModel name = _editor.attributeModel(row, namePart());
		assertNotNull(name);
		assertEquals(STORED_NAME, name.getValue());
		assertSame("The row keeps its model.", name, _editor.attributeModel(row, namePart()));
		assertFalse(_form.isDirty());

		name.setValue(RENAMED);

		assertEquals(RENAMED, row.tValueByName(NAME));
		assertTrue(name.isDirty());
		assertTrue(_form.isDirty());
		assertEquals("Nothing is stored before the save.", STORED_NAME, _item.tValueByName(NAME));

		_form.executeSave();
		assertEquals(RENAMED, _item.tValueByName(NAME));
	}

	/**
	 * The model of a mandatory attribute is mandatory and shows the error of an empty value at once
	 * after the input; the save is refused naming the attribute, and a corrected value
	 * clears the error.
	 */
	public void testShowsErrors() {
		assertTrue(_form.enterEditMode());
		BoundFieldModel name = _editor.attributeModel(row(), namePart());
		assertTrue(name.isMandatory());
		assertNull(name.getError());

		name.setValue(null);

		assertTrue("The input reveals the error.", name.isRevealed());
		assertNotNull(name.getError());
		try {
			_form.executeSave();
			fail("A row with an empty mandatory attribute must not be saved.");
		} catch (TopLogicException ex) {
			String messages = messages(ex);
			assertTrue(messages, messages.contains(MetaLabelProvider.INSTANCE.getLabel(namePart())));
		}
		assertTrue(_form.isEditMode());

		name.setValue(RENAMED);
		assertNull(name.getError());
		_form.executeSave();
		assertEquals(RENAMED, _item.tValueByName(NAME));
	}

	/**
	 * A new row gets a model of its own, whose value is saved with the new row.
	 */
	public void testNewRow() {
		assertTrue(_form.enterEditMode());
		TLObject added = _editor.addRow(null);
		BoundFieldModel name = _editor.attributeModel(added, namePart());
		assertNotNull(name);
		assertTrue(name.isMandatory());

		name.setValue("added");

		_form.executeSave();
		List<?> items = (List<?>) _editor.ownerObject().tValueByName(ITEMS);
		assertEquals(2, items.size());
		assertEquals("added", ((TLObject) items.get(1)).tValueByName(NAME));
	}

	/**
	 * Cancelling the edit drops the input and the model.
	 */
	public void testCancel() {
		assertTrue(_form.enterEditMode());
		BoundFieldModel name = _editor.attributeModel(row(), namePart());
		name.setValue(RENAMED);

		_form.executeCancel();

		assertFalse(_form.isDirty());
		assertEquals(STORED_NAME, _item.tValueByName(NAME));
		assertNull(_editor.session());

		assertTrue(_form.enterEditMode());
		BoundFieldModel fresh = _editor.attributeModel(row(), namePart());
		assertNotSame(name, fresh);
		assertEquals(STORED_NAME, fresh.getValue());
	}

	/**
	 * A removed row loses its model.
	 */
	public void testRemovedRow() {
		assertTrue(_form.enterEditMode());
		TLObject row = row();
		assertNotNull(_editor.attributeModel(row, namePart()));

		_editor.removeRow(row);

		assertNull(_editor.attributeModel(row, namePart()));
	}

	private TLObject row() {
		return _editor.session().currentRows().get(0);
	}

	private static TLStructuredTypePart namePart() {
		return type(ITEM).getPartOrFail(NAME);
	}

	/** The messages of the refusal as the user reads them, one per line. */
	private static String messages(TopLogicException refusal) {
		StringBuilder result = new StringBuilder();
		for (ResKey message : CommandErrors.messages(refusal)) {
			result.append(Resources.getInstance().getString(message)).append('\n');
		}
		return result.toString();
	}

	/**
	 * {@link RowSetEditor.Presentation} showing nothing.
	 */
	private static class NoPresentation implements RowSetEditor.Presentation {

		@Override
		public void buildContent(List<? extends TLObject> rows, boolean editMode) {
			// Nothing to show.
		}

		@Override
		public void refreshRows() {
			// Nothing to show.
		}
	}

	/**
	 * The test suite, starting the services creating the fields and the labels of the values.
	 */
	public static Test suite() {
		return suiteWith(TestRowSetAttributeModel.class, ThemeFactory.Module.INSTANCE,
			ResourcesModule.Module.INSTANCE, FieldControlService.Module.INSTANCE,
			ColumnProviderService.Module.INSTANCE, LabelProviderService.Module.INSTANCE,
			SearchBuilder.Module.INSTANCE);
	}

}
