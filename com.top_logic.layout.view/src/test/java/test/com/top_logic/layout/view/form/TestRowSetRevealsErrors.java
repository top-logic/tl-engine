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
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.layout.ReactStackControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.form.AttributeRowSetBinding;
import com.top_logic.layout.view.form.CompositionFieldModel;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.form.FormControl;
import com.top_logic.layout.view.form.RowSetEditSession;
import com.top_logic.layout.view.form.RowSetEditor;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.util.TLModelUtil;

/**
 * Tests that adding and removing rows of a {@link RowSetEditSession} reveals the errors of the
 * constraints of the row set at its {@link CompositionFieldModel}, as an input in a field reveals
 * the errors of the field.
 *
 * <p>
 * The holder (<code>TestViewCompositionCheck.model.xml</code>) has a composition of {@link #PARTS}
 * with at most two parts and a constraint rejecting an empty composition.
 * </p>
 */
public class TestRowSetRevealsErrors extends AbstractModelAccessTest {

	private static final String HOLDER = "TestViewCompositionCheck:Holder";

	private static final String PART = "TestViewCompositionCheck:Part";

	private static final String PARTS = "parts";

	private TLObject _holder;

	private FormControl _form;

	private RowSetEditor _editor;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			_holder = create(HOLDER);
			_holder.tUpdateByName(PARTS, List.of(create(PART)));
			tx.commit();
		}
		DefaultReactContext context =
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
		_form = new FormControl(context, _holder, "no model", NoTokenHandling.INSTANCE);
		_editor = new RowSetEditor(new ReactStackControl(context, List.of()), new NoPresentation(), _form,
			new AttributeRowSetBinding(PARTS));
		_editor.init();
	}

	@Override
	protected void tearDown() throws Exception {
		_editor = null;
		_form = null;
		_holder = null;
		super.tearDown();
	}

	/**
	 * The tests are about the checks, not about the access rights.
	 */
	@Override
	protected boolean checksSecurity() {
		return false;
	}

	/**
	 * Before any change of the rows no error is shown; removing the last row shows the error of the
	 * constraint at once; cancelling the edit hides it again.
	 */
	public void testRemoveRevealsError() {
		assertTrue(_form.enterEditMode());
		CompositionFieldModel rows = _editor.fieldModel();
		assertFalse(rows.isRevealed());
		assertNull(rows.getError());

		_editor.removeRow(_editor.session().currentRows().get(0));

		assertTrue(rows.isRevealed());
		assertNotNull("The emptied composition shows its error.", rows.getError());

		_form.executeCancel();
		assertTrue(_form.enterEditMode());
		assertNull("A new edit shows no error.", _editor.fieldModel().getError());
		assertFalse(_editor.fieldModel().isRevealed());
	}

	/**
	 * Adding a row beyond the maximum number of rows shows the error at once; removing it again
	 * clears the error.
	 */
	public void testAddRevealsError() {
		assertTrue(_form.enterEditMode());
		CompositionFieldModel rows = _editor.fieldModel();

		assertNotNull(_editor.addRow(null));
		assertTrue(rows.isRevealed());
		assertNull("Two parts are allowed.", rows.getError());

		TLObject third = _editor.addRow(null);
		assertNotNull(third);
		assertNotNull("A third part is too many.", rows.getError());

		_editor.removeRow(third);
		assertNull(rows.getError());
	}

	private static TLObject create(String typeName) {
		TLClass type = (TLClass) TLModelUtil.findType(model(), typeName);
		return DynamicModelService.getFactoryFor(type.getModule().getName()).createObject(type);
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
	 * The test suite, starting the services creating the fields and compiling the scripts of the
	 * model.
	 */
	public static Test suite() {
		return suiteWith(TestRowSetRevealsErrors.class, ThemeFactory.Module.INSTANCE,
			ResourcesModule.Module.INSTANCE, FieldControlService.Module.INSTANCE,
			ColumnProviderService.Module.INSTANCE, LabelProviderService.Module.INSTANCE,
			SearchBuilder.Module.INSTANCE);
	}

}
