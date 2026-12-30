/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.demo.react;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.base.locking.LockService;
import com.top_logic.basic.json.JSON;
import com.top_logic.basic.util.ResKey;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.basic.ThemeImage;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.button.I18NConstants;
import com.top_logic.layout.react.control.button.MessageButtonType;
import com.top_logic.layout.react.control.button.ReactButtonControl;
import com.top_logic.layout.react.control.overlay.ReactDialogManagerControl;
import com.top_logic.layout.react.servlet.DeliveryScope;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.state.ButtonState;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.command.CommandCliqueService;
import com.top_logic.layout.view.command.OpenDialogAction;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.form.FormControl;
import com.top_logic.layout.view.form.RowSetTableControl;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.Resources;

/**
 * Test of the dialogs of the view <code>demo/constraint-test.view.xml</code>: the button "Close"
 * asks about unsaved input, a row is deleted with the icon the page uses for it, and the reason why
 * several rows cannot be deleted names the refusing one.
 */
@SuppressWarnings("javadoc")
public class TestConstraintTestDialogs extends AbstractSearchExpressionTest {

	private static final String ROWS_DIALOG = "demo/edit-constraint-test-rows.view.xml";

	private static final String ITEM_DIALOG = "demo/edit-constraint-test-item.view.xml";

	private static final String TYPE = "test.constraints:ConstraintTestType";

	private static final String ITEM_TYPE = "test.constraints:ConstraintTestItem";

	private static final String NAME = "name";

	private static final String DELETION_PROTECTED = "deletionProtected";

	private static final Set<String> CLOSE = Set.of("Close", "Schließen");

	private static final ThemeImage DELETE_ICON = ThemeImage.icon("css:bi bi-trash");

	private SSEUpdateQueue _sseQueue;

	private ViewContext _page;

	private ReactDialogManagerControl _dialogs;

	/** Objects created by the test. */
	private final List<TLObject> _objects = new ArrayList<>();

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_sseQueue = new SSEUpdateQueue();
		_page = new DefaultViewContext(
			new DefaultReactContext("", "test", _sseQueue, new ReactWindowRegistry("test")));
		_dialogs = new ReactDialogManagerControl(_page);
	}

	@Override
	protected void tearDown() throws Exception {
		_dialogs.cleanupTree();
		_sseQueue.shutdown();
		inTransaction(() -> _objects.forEach(object -> object.tUpdateByName(DELETION_PROTECTED, false)));
		inTransaction(() -> _objects.forEach(TLObject::tDelete));
		_objects.clear();
		super.tearDown();
	}

	public void testCloseAsksAboutEditedRow() throws Exception {
		TLObject object = constraintObject();
		open(ROWS_DIALOG, Map.of());
		RowSetTableControl table = find(RowSetTableControl.class);
		TLObject row = table.session().findRow(object);
		interaction(() -> table.getTableControl().selectRows(List.of(row)));
		interaction(() -> row.tUpdateByName(NAME, "changed"));
		assertTrue(table.getRowEdit().isDirty());

		checkAsks();
		assertEquals("object", object.tValueByName(NAME));
	}

	public void testCloseAsksAboutEditedForm() throws Exception {
		TLObject item = newObject(ITEM_TYPE, "item");
		open(ITEM_DIALOG, Map.of("editedItem", item));
		FormControl form = find(FormControl.class);
		if (!form.isEditMode()) {
			interaction(() -> form.enterEditMode());
		}
		interaction(() -> form.getOverlay().tUpdateByName(NAME, "changed"));
		assertTrue(form.isDirty());

		checkAsks();
		assertEquals("item", item.tValueByName(NAME));
	}

	public void testCloseWithoutInput() throws Exception {
		constraintObject();
		open(ROWS_DIALOG, Map.of());
		click(dialog(0), CLOSE);
		assertEquals(0, openDialogs());
	}

	public void testDeleteIcon() throws Exception {
		constraintObject();
		open(ROWS_DIALOG, Map.of());
		String state = find(RowSetTableControl.class).getTableControl().stateAsJSON();
		assertTrue(state, state.contains(DELETE_ICON.toEncodedForm()));
		assertFalse(state, state.contains("fa-trash"));
	}

	private static Set<String> labels(ResKey key) {
		return Set.of(Resources.getInstance().getString(key));
	}

	private TLObject constraintObject() {
		return constraintObject("object", false);
	}

	private TLObject constraintObject(String name, boolean deletionProtected) {
		inTransaction(() -> {
			TLObject result = create(TYPE);
			result.tUpdateByName(NAME, name);
			result.tUpdateByName(DELETION_PROTECTED, deletionProtected);
			// Required by the constraints of the type.
			for (String text : List.of("mandatorySizedString", "sizedString", "minSizedString")) {
				result.tUpdateByName(text, "some text");
			}
			for (String unique : List.of("uniqueName", "codeInCategory")) {
				result.tUpdateByName(unique, name);
			}
			TLObject item = create(ITEM_TYPE);
			item.tUpdateByName(NAME, "part");
			result.tUpdateByName("items", List.of(item));
			_objects.add(result);
		});
		return _objects.get(_objects.size() - 1);
	}

	private static void inTransaction(Runnable change) {
		try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			change.run();
			tx.commit();
		}
	}

	private static TLObject create(String typeName) {
		TLClass type = (TLClass) TLModelUtil.findType(typeName);
		return DynamicModelService.getFactoryFor(type.getModule().getName()).createObject(type);
	}

	/** The constraint of the type gives its reason as text, which has no resource key. */
	public void testReasonNamesRow() throws Exception {
		TLObject free = constraintObject();
		TLObject refusing = constraintObject("refusing", true);
		open(ROWS_DIALOG, Map.of());
		RowSetTableControl table = find(RowSetTableControl.class);
		TLObject refusingRow = table.session().findRow(refusing);

		interaction(() -> table.getTableControl().selectRows(List.of(refusingRow)));
		String reason = table.getRemoveSelectedRowsCommand().getTooltip();
		assertFalse(reason, reason.contains("refusing"));

		interaction(() -> table.getTableControl().selectRows(List.of(table.session().findRow(free), refusingRow)));
		assertEquals("refusing: " + reason, table.getRemoveSelectedRowsCommand().getTooltip());
	}

	/** Closing asks first; cancelling keeps the dialog, discarding closes it. */
	private void checkAsks() throws Exception {
		click(dialog(0), CLOSE);
		assertEquals("The user is asked on top of the dialog.", 2, openDialogs());

		click(dialog(1), labels(MessageButtonType.CANCEL.getButtonLabelKey()));
		assertEquals("The dialog stays open.", 1, openDialogs());

		click(dialog(0), CLOSE);
		assertEquals(2, openDialogs());
		click(dialog(1), labels(I18NConstants.BUTTON_DISCARD));
		assertEquals(0, openDialogs());
	}

	private void open(String view, Map<String, ?> channels) {
		interaction(() -> OpenDialogAction.openDialog(_page, ViewLoader.fullPath(view), false, channels, List.of()));
		assertEquals(1, openDialogs());
		interaction(() -> {
			dialog(0).attach();
			// Displays the content.
			dialog(0).stateAsJSON();
		});
	}

	private int openDialogs() {
		return _dialogs.displayedChildren().size();
	}

	private ReactControl dialog(int index) {
		return _dialogs.displayedChildren().get(index);
	}

	private void click(ReactControl root, Set<String> expected) throws Exception {
		List<Object> labels = new ArrayList<>();
		for (ReactButtonControl button : findAll(root, ReactButtonControl.class)) {
			Object buttonLabel = ((Map<?, ?>) JSON.fromString(button.stateAsJSON())).get(ButtonState.LABEL__PROP);
			labels.add(buttonLabel);
			if (expected.contains(buttonLabel)) {
				interaction(() -> button.executeClientCommand(ReactButtonControl.CMD_CLICK, Map.of()));
				return;
			}
		}
		fail("No button " + expected + ", only: " + labels);
	}

	private <T> T find(Class<T> type) {
		List<T> result = findAll(dialog(0), type);
		assertEquals(1, result.size());
		return result.get(0);
	}

	private static <T> List<T> findAll(ReactControl root, Class<T> type) {
		List<T> result = new ArrayList<>();
		collect(root, type, result);
		return result;
	}

	private static <T> void collect(ReactControl control, Class<T> type, List<T> result) {
		if (type.isInstance(control)) {
			result.add(type.cast(control));
		}
		for (ReactControl child : control.displayedChildren()) {
			collect(child, type, result);
		}
	}

	private static void interaction(Runnable action) {
		DeliveryScope.enter();
		try {
			action.run();
		} finally {
			DeliveryScope.exit();
		}
	}

	public static Test suite() {
		return suite(TestConstraintTestDialogs.class, ColumnProviderService.Module.INSTANCE,
			FieldControlService.Module.INSTANCE, LockService.Module.INSTANCE, CommandCliqueService.Module.INSTANCE,
			ThemeFactory.Module.INSTANCE);
	}

}
