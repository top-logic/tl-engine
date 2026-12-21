/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.basic.AssertNoErrorLogListener;
import test.com.top_logic.layout.view.model.CommittedModelChanges;
import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.base.locking.handler.NoTokenHandling;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.form.model.SimpleSelectFieldModel;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.form.ReactCompactFieldControl;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.control.select.ReactDropdownSelectControl;
import com.top_logic.layout.react.state.DropdownSelectState;
import com.top_logic.layout.react.state.FieldState;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.table.AttributeCellEditing;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.mig.html.layout.GlobalModelEventForwarder;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.form.TracingScope;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.util.TLModelUtil;

/**
 * Tests that a field of a {@link FormControl} shows the objects of its value, and the options it
 * offers, with the labels they have now - in the form while they are edited there, in the database
 * otherwise - and in the order of these labels, although the value itself does not change.
 *
 * @see EditedModelDisplay
 */
public class TestDisplayedObjectLabels extends AbstractModelAccessTest {

	private static final String MODULE_NAME = "TestViewComputedField";

	private static final String ORDER_TYPE = MODULE_NAME + ":Order";

	private static final String PART_TYPE = MODULE_NAME + ":Part";

	private static final String PLACE_TYPE = MODULE_NAME + ":Place";

	/** The composition of the parts of an order. */
	private static final String PARTS = "parts";

	/** The {@link #PARTS} of an order whose {@link #PART_NOTE} is not {@link #DONE}, computed. */
	private static final String OPEN_PARTS = "openParts";

	/** An unordered reference of an order to parts. */
	private static final String SPARE_PARTS = "spareParts";

	/** The reference of an order to a place, whose name is computed from its title and its part. */
	private static final String PLACE = "place";

	private static final String PLACE_PART = "part";

	private static final String PLACE_TITLE = "title";

	private static final String PART_NOTE = "note";

	private static final String AMOUNT = "amount";

	/** The reference of a part to another part. */
	private static final String SUCCESSOR = "successor";

	/** The unordered composition of a part. */
	private static final String SUB_PARTS = "subParts";

	private static final String DONE = "done";

	private GlobalModelEventForwarder _scope;

	private ReactContext _context;

	private TLObject _order;

	private TLObject _bolt;

	private TLObject _nut;

	private FormControl _form;

	private final List<ReactControl> _controls = new ArrayList<>();

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_bolt = newObject(PART_TYPE, "Bolt");
		_nut = newObject(PART_TYPE, "Nut");
		_order = newObject(ORDER_TYPE, "order");
		commit(_order, PARTS, List.of(_bolt, _nut));

		_scope = CommittedModelChanges.modelScope();
		_context = new CommittedModelChanges.ScopedReactContext(_scope);
		_form = new FormControl(_context, _order, "no model", NoTokenHandling.INSTANCE);
		_form.setModelScope(_scope);
		_form.attach();
	}

	@Override
	protected void tearDown() throws Exception {
		try {
			for (ReactControl control : _controls) {
				control.cleanupTree();
			}
			_form.cleanupTree();
		} finally {
			_controls.clear();
			_form = null;
			_context = null;
			_scope = null;
			_order = null;
			_bolt = null;
			_nut = null;
			super.tearDown();
		}
	}

	/**
	 * The tests are about the labels, not about the access rights.
	 */
	@Override
	protected boolean checksSecurity() {
		return false;
	}

	/**
	 * A computed reference shows a new row by the name entered for it, at the place this name has in
	 * the order by label.
	 */
	public void testNewRowNamed() {
		AttributeFieldControl open = field(OPEN_PARTS);
		assertTrue(_form.enterEditMode());
		RowSetTableControl table = table();
		TLObject row = table.addRow(x -> {
			// Named by the user.
		});
		assertEquals(3, values(open).size());

		cell(table, row).setValue("Clamp");
		assertEquals(List.of("Bolt", "Clamp", "Nut"), values(open));
		cell(table, row).setValue("Screw");
		assertEquals(List.of("Bolt", "Nut", "Screw"), values(open));
		assertFalse("Nothing is entered in the computed field.", open.isDirty());

		_form.executeSave();
		assertEquals(List.of("Bolt", "Nut", "Screw"), values(open));
	}

	/** A reference computed from the rows follows a value entered in a row. */
	public void testValueComputedFromRow() {
		AttributeFieldControl open = field(OPEN_PARTS);
		assertTrue(_form.enterEditMode());
		RowSetTableControl table = table();

		cell(table, PART_NOTE, table.session().findRow(_bolt)).setValue(DONE);
		assertEquals(List.of("Nut"), values(open));
		assertFalse(open.isDirty());

		_form.executeCancel();
		assertEquals(List.of("Bolt", "Nut"), values(open));
	}

	/**
	 * The preview of a composition edited in a dialog shows a part by the name entered for it in
	 * another table, and by a name someone else has stored.
	 */
	public void testPreviewOfParts() {
		TLObject washer = newObject(PART_TYPE, "Washer");
		TLObject pin = newObject(PART_TYPE, "Pin");
		commit(_bolt, SUB_PARTS, List.of(washer, pin));
		commit(_order, SPARE_PARTS, List.of(washer));
		assertTrue(_form.enterEditMode());
		RowSetTableControl parts = table();
		RowSetTableControl spare = table(SPARE_PARTS);
		TLObject row = parts.session().findRow(_bolt);
		AttributeCellEditing editing = new AttributeCellEditing(SUB_PARTS, false);
		BoundFieldModel model = editing.createModel(row, parts.session().owner(), parts.session().level());
		ReactCompactFieldControl preview = (ReactCompactFieldControl) editing.createControl(_context, row, model);
		preview.attach();
		_controls.add(preview);
		assertEquals("Pin, Washer", preview.getPreviewText());

		cell(spare, spare.session().findRow(washer)).setValue("Disc");
		assertEquals("Disc, Pin", preview.getPreviewText());
		assertFalse(model.isDirty());

		update(pin, NAME, "Axle");
		assertEquals("Axle, Disc", preview.getPreviewText());

		_form.executeCancel();
	}

	/** A cancelled edit of a displayed object shows its stored label again. */
	public void testRenameCancelled() {
		commit(_order, SPARE_PARTS, List.of(_bolt, _nut));
		AttributeFieldControl open = field(OPEN_PARTS);
		AttributeFieldControl spare = field(SPARE_PARTS);
		assertTrue(_form.enterEditMode());
		RowSetTableControl table = table();

		cell(table, table.session().findRow(_bolt)).setValue("Screw");
		assertEquals(List.of("Nut", "Screw"), values(open));
		assertEquals("An ordinary reference shows the edited object as well.", List.of("Nut", "Screw"), values(spare));
		assertFalse(spare.isDirty());

		_form.executeCancel();
		assertEquals(List.of("Bolt", "Nut"), values(open));
		assertEquals(List.of("Bolt", "Nut"), values(spare));
	}

	/**
	 * While an object is renamed in the table of an unordered reference, the fields show it at the
	 * place of the name entered, and the rows of the table keep their places, a new one behind all
	 * others. The saved rows stand in the order of their names again.
	 */
	public void testRenamedInUnorderedTable() {
		commit(_order, SPARE_PARTS, List.of(_bolt, _nut));
		AttributeFieldControl open = field(OPEN_PARTS);
		assertTrue(_form.enterEditMode());
		RowSetTableControl table = table(SPARE_PARTS);
		assertEquals(List.of("Bolt", "Nut"), rowNames(table));
		assertFalse("Arranging the rows is no input.", _form.isDirty());

		cell(table, table.session().findRow(_bolt)).setValue("Screw");
		assertEquals(List.of("Nut", "Screw"), values(open));
		assertEquals(List.of("Screw", "Nut"), rowNames(table));

		TLObject added = table.addRow(x -> {
			// Named by the user.
		});
		cell(table, added).setValue("Clamp");
		assertEquals(List.of("Screw", "Nut", "Clamp"), rowNames(table));

		_form.executeSave();
		assertEquals(List.of("Nut", "Screw"), values(open));
		assertEquals(List.of("Clamp", "Nut", "Screw"), rowNames(table));
	}

	/**
	 * A display keeping an order by label that remembers the labels it compared arranges the values
	 * by the labels they have now.
	 */
	public void testRememberedLabels() {
		assertTrue(_form.enterEditMode());
		RowSetTableControl table = table();
		SimpleSelectFieldModel model = new SimpleSelectFieldModel(List.of(_bolt, _nut), List.of(), true);
		ReactDropdownSelectControl control = new ReactDropdownSelectControl(_context, model,
			MetaLabelProvider.INSTANCE, AttributeOptions.byLabel(), false);
		control.setModelDisplay(new EditedModelDisplay(AttributeChanges.of(_form), () -> true));
		_controls.add(control);
		control.attach();
		assertEquals(List.of("Bolt", "Nut"), labels(control, FieldState.VALUE__PROP));

		cell(table, table.session().findRow(_bolt)).setValue("Screw");
		assertEquals(List.of("Nut", "Screw"), labels(control, FieldState.VALUE__PROP));
	}

	/** A commit renaming a displayed object is followed in view mode. */
	public void testRenameCommittedInViewMode() {
		checkRenameCommitted();
	}

	/** A commit renaming a displayed object is followed in edit mode. */
	public void testRenameCommittedInEditMode() {
		assertTrue(_form.enterEditMode());
		checkRenameCommitted();
	}

	private void checkRenameCommitted() {
		commit(_order, SPARE_PARTS, List.of(_bolt, _nut));
		AttributeFieldControl open = field(OPEN_PARTS);
		AttributeFieldControl spare = field(SPARE_PARTS);
		assertEquals(List.of("Bolt", "Nut"), values(spare));

		update(_bolt, NAME, "Screw");
		assertEquals(List.of("Nut", "Screw"), values(open));
		assertEquals(List.of("Nut", "Screw"), values(spare));

		update(_nut, NAME, "Washer");
		assertEquals(List.of("Screw", "Washer"), values(open));
		assertEquals(List.of("Screw", "Washer"), values(spare));
	}

	/** An input in the edited object is not replaced by the name stored meanwhile. */
	public void testCommitWhileRenamed() {
		AttributeFieldControl open = field(OPEN_PARTS);
		assertTrue(_form.enterEditMode());
		RowSetTableControl table = table();
		cell(table, table.session().findRow(_bolt)).setValue("Screw");

		update(_bolt, NAME, "Clamp");
		assertEquals(List.of("Nut", "Screw"), values(open));
	}

	/** A read-only cell shows an edited object by the name entered for it. */
	public void testReadOnlyCell() {
		commit(_nut, SUCCESSOR, _bolt);
		assertTrue(_form.enterEditMode());
		RowSetTableControl table = new RowSetTableControl(new DefaultViewContext(_context), _form,
			new AttributeRowSetBinding(PARTS), List.of(), RowEditPolicy.ALL);
		table.setRowEditable(row -> row == table.session().findRow(_bolt));
		table.init();
		table.attach();
		_controls.add(table);
		cell(table, table.session().findRow(_bolt)).setValue("Screw");
		table.getTableControl().refreshData();
		assertEquals(List.of("Screw"), labels(displayed(table), FieldState.VALUE__PROP));
	}

	/**
	 * A control built to show the objects as they are edited, like one in a read-only cell, shows them
	 * so also after a commit has changed something else of the displayed object.
	 */
	public void testControlBuiltInScope() {
		assertTrue(_form.enterEditMode());
		RowSetTableControl table = table();
		cell(table, table.session().findRow(_bolt)).setValue("Screw");

		SimpleSelectFieldModel model = new SimpleSelectFieldModel(_bolt, List.of(), false);
		ReactDropdownSelectControl control;
		try (TracingScope scope = TracingScope.open(null, _form.getValidationModel())) {
			control = new ReactDropdownSelectControl(_context, model, MetaLabelProvider.INSTANCE, null, false);
		}
		_controls.add(control);
		control.attach();
		assertEquals(List.of("Screw"), labels(control, FieldState.VALUE__PROP));

		update(_bolt, AMOUNT, "5");
		assertEquals(List.of("Screw"), labels(control, FieldState.VALUE__PROP));
	}

	/** Deleting a row that the read-only cell of another row shows does not fail the table. */
	public void testRowDeleted() {
		commit(_nut, SUCCESSOR, _bolt);
		assertTrue(_form.enterEditMode());
		RowSetTableControl table = new RowSetTableControl(new DefaultViewContext(_context), _form,
			new AttributeRowSetBinding(PARTS), List.of(), RowEditPolicy.ALL);
		table.setRowEditable(row -> false);
		table.init();
		table.attach();
		_controls.add(table);
		AssertNoErrorLogListener errors = new AssertNoErrorLogListener(false);
		try {
			delete(_bolt);
			_scope.synthesizeModelEvents();
			errors.assertNoErrorLogged("The deletion must not fail the table.");
		} finally {
			errors.deactivate();
		}
	}

	/** The control displaying the objects of a value that is not edited. */
	private static ReactControl displayed(ReactControl control) {
		if (control instanceof ReactDropdownSelectControl select && !select.getFieldModel().isEditable()
			&& !labels(select, FieldState.VALUE__PROP).isEmpty()) {
			return select;
		}
		for (ReactControl child : control.visibleChildren()) {
			ReactControl result = displayed(child);
			if (result != null) {
				return result;
			}
		}
		return null;
	}

	/** A label computed from another object than the displayed one follows that object. */
	public void testLabelOfOtherObject() {
		TLObject place = newPlace();
		commit(_order, PLACE, place);
		AttributeFieldControl field = field(PLACE);
		assertEquals(List.of("Shelf: Bolt"), values(field));

		update(_bolt, NAME, "Screw");
		assertEquals(List.of("Shelf: Screw"), values(field));

		assertTrue(_form.enterEditMode());
		RowSetTableControl table = table();
		cell(table, table.session().findRow(_bolt)).setValue("Clamp");
		assertEquals(List.of("Shelf: Clamp"), values(field));
	}

	/** What is displayed is computed again only when a value it was computed from changes. */
	public void testUnrelatedChange() {
		TLObject place = newPlace();
		ReactControl control = field(PLACE).getChromeControl();
		List<String> shown = new ArrayList<>();
		new EditedModelDisplay(AttributeChanges.of(_form), () -> true)
			.observe(control, () -> MetaLabelProvider.INSTANCE.getLabel(place), shown::add).run();
		assertTrue(_form.enterEditMode());
		RowSetTableControl table = table();
		shown.clear();

		update(_bolt, AMOUNT, "5");
		cell(table, AMOUNT, table.session().findRow(_bolt)).setValue("6");
		assertEquals(List.of(), shown);

		cell(table, table.session().findRow(_bolt)).setValue("Screw");
		assertEquals(List.of("Shelf: Screw"), shown);

		control.detach();
		cell(table, table.session().findRow(_bolt)).setValue("Clamp");
		assertEquals("Not displayed.", 1, shown.size());
		control.attach();
		assertEquals(List.of("Shelf: Screw", "Shelf: Clamp"), shown);
	}

	/** A change made by a commit is not displayed to a user who may not see the value any longer. */
	public void testNotAllowed() {
		boolean[] allowed = { true };
		List<String> shown = new ArrayList<>();
		new EditedModelDisplay(AttributeChanges.of(_form), () -> allowed[0])
			.observe(field(PLACE).getChromeControl(), () -> MetaLabelProvider.INSTANCE.getLabel(_bolt), shown::add)
			.run();
		shown.clear();

		allowed[0] = false;
		update(_bolt, NAME, "Screw");
		assertEquals(List.of(), shown);
	}

	/** A deleted object that is displayed does not fail the display. */
	public void testDisplayedObjectDeleted() {
		commit(_order, SPARE_PARTS, List.of(_bolt, _nut));
		AttributeFieldControl spare = field(SPARE_PARTS);
		AttributeFieldControl open = field(OPEN_PARTS);

		delete(_bolt);
		_scope.synthesizeModelEvents();
		assertEquals(List.of("Nut"), values(open));

		update(_nut, NAME, "Washer");
		assertEquals(List.of("Washer"), values(open));
		assertNotNull(spare.getChromeControl());
	}

	/**
	 * The option list is outdated when an option is renamed in the form or by a commit, and loaded
	 * again with the current labels in their order.
	 */
	public void testOptions() {
		AttributeFieldControl spare = field(SPARE_PARTS);
		assertTrue(_form.enterEditMode());
		RowSetTableControl table = table();
		load(spare);
		assertEquals(List.of("Bolt", "Nut"), options(spare));

		cell(table, table.session().findRow(_bolt)).setValue("Screw");
		assertFalse("Outdated.", loaded(spare));
		load(spare);
		assertEquals(List.of("Nut", "Screw"), options(spare));

		update(_nut, NAME, "Washer");
		assertFalse("Outdated.", loaded(spare));
		load(spare);
		assertEquals(List.of("Screw", "Washer"), options(spare));

		cell(table, AMOUNT, table.session().findRow(_bolt)).setValue("7");
		assertTrue("The options do not show the amount.", loaded(spare));
	}

	private TLObject newPlace() {
		TLObject result;
		try (Transaction tx = kb().beginTransaction()) {
			result = DynamicModelService.getFactoryFor(MODULE_NAME).createObject((TLClass) TLModelUtil.findType(model(), PLACE_TYPE));
			tx.commit();
		}
		commit(result, PLACE_TITLE, "Shelf");
		commit(result, PLACE_PART, _bolt);
		return result;
	}

	private AttributeFieldControl field(String attribute) {
		AttributeFieldControl result =
			new AttributeFieldControl(_context, _form, _form, attribute, null, false, null);
		ReactControl chrome = result.createChromeControl();
		chrome.attach();
		_controls.add(chrome);
		return result;
	}

	private RowSetTableControl table() {
		return table(PARTS);
	}

	private static List<Object> rowNames(RowSetTableControl table) {
		return table.getTableControl().scriptingItems().stream().map(x -> ((TLObject) x.object()).tValueByName(NAME))
			.toList();
	}

	private RowSetTableControl table(String reference) {
		RowSetTableControl result = new RowSetTableControl(new DefaultViewContext(_context), _form,
			new AttributeRowSetBinding(reference), List.of(), RowEditPolicy.ALL);
		result.init();
		result.attach();
		_controls.add(result);
		return result;
	}

	/** The input for the name of the given row. */
	private static FieldModel cell(ReactControl control, TLObject row) {
		return cell(control, NAME, row);
	}

	/** The input for the given attribute of the given row. */
	private static FieldModel cell(ReactControl control, String attribute, TLObject row) {
		if (control instanceof ReactFormFieldControl input && input.getFieldModel() instanceof AttributeFieldModel model
			&& model.getObject() == row && model.getPart().getName().equals(attribute)) {
			return model;
		}
		for (ReactControl child : control.visibleChildren()) {
			FieldModel result = cell(child, attribute, row);
			if (result != null) {
				return result;
			}
		}
		return null;
	}

	private static List<Object> values(AttributeFieldControl field) {
		return labels(field.getInnerControl(), FieldState.VALUE__PROP);
	}

	private static List<Object> options(AttributeFieldControl field) {
		return labels(field.getInnerControl(), DropdownSelectState.OPTIONS__PROP);
	}

	private static void load(AttributeFieldControl field) {
		field.getInnerControl().executeClientCommand(ReactDropdownSelectControl.CMD_LOAD_OPTIONS, Map.of());
		assertTrue(loaded(field));
	}

	private static boolean loaded(AttributeFieldControl field) {
		return Boolean.TRUE.equals(state(field.getInnerControl(), DropdownSelectState.OPTIONS_LOADED__PROP));
	}

	private static List<Object> labels(ReactControl control, String property) {
		List<Object> result = new ArrayList<>();
		for (Object descriptor : (List<?>) state(control, property)) {
			result.add(((Map<?, ?>) descriptor).get(DropdownSelectState.Option.LABEL__PROP));
		}
		return result;
	}

	private static Object state(ReactControl control, String property) {
		return control.scriptingScalarState().get(property);
	}

	/** Commits the given value and delivers the change to the window. */
	private void update(TLObject object, String attribute, Object value) {
		commit(object, attribute, value);
		_scope.synthesizeModelEvents();
	}

	private static void commit(TLObject object, String attribute, Object value) {
		try (Transaction tx = kb().beginTransaction()) {
			object.tUpdateByName(attribute, value);
			tx.commit();
		}
	}

	/**
	 * The test suite, starting the services building the fields and tables.
	 */
	public static Test suite() {
		return suiteWith(TestDisplayedObjectLabels.class, TypeIndex.Module.INSTANCE,
			ThemeFactory.Module.INSTANCE, ResourcesModule.Module.INSTANCE, FieldControlService.Module.INSTANCE,
			LabelProviderService.Module.INSTANCE, ColumnProviderService.Module.INSTANCE,
			SearchBuilder.Module.INSTANCE);
	}

}
