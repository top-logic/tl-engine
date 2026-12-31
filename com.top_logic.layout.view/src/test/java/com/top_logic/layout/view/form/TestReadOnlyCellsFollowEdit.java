/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.layout.react.control.CommandFailures;
import test.com.top_logic.layout.view.model.CommittedModelChanges;
import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.base.locking.handler.NoTokenHandling;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.ScriptingItem;
import com.top_logic.layout.react.control.form.FieldValueArguments;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.control.layout.ReactFormFieldChromeControl;
import com.top_logic.layout.react.servlet.DeliveryScope;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.table.AttributeColumn;
import com.top_logic.layout.view.table.ColumnDeclaration;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.mig.html.layout.GlobalModelEventForwarder;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.table.CellContent;
import com.top_logic.table.Column;
import com.top_logic.table.GroupSpec;
import com.top_logic.table.SortSpec;
import com.top_logic.table.impl.DefaultColumn;

/**
 * Tests that the read-only cells of rows being edited follow the values they are built from, while
 * the inputs beside them, and the cells no changed value was read for, keep their controls.
 */
public class TestReadOnlyCellsFollowEdit extends AbstractModelAccessTest {

	private static final String MODULE_NAME = "TestViewComputedField";

	private static final String PART_TYPE = MODULE_NAME + ":Part";

	private static final String PARTS = "parts";

	/** An unordered reference of an order to parts. */
	private static final String SPARE_PARTS = "spareParts";

	/** A further composition of an order, whose parts are edited in a table of their own. */
	private static final String EXTRAS = "extras";

	private static final String AMOUNT = "amount";

	private static final String NOTE = "note";

	/** A number, for an input that can be rejected. */
	private static final String PRICE = "price";

	/** The reference of a part to another part. */
	private static final String SUCCESSOR = "successor";

	/** The reference of a part to its order. */
	private static final String ORDER = "order";

	/**
	 * Computed from the {@link #NOTE} of the part, the {@link #AMOUNT} of its {@link #SUCCESSOR} and
	 * the name of its {@link #ORDER}.
	 */
	private static final String SUMMARY = "summary";

	/** An unordered reference of a part to parts. */
	private static final String RELATED = "related";

	/** An unordered composition of a part. */
	private static final String SUB_PARTS = "subParts";

	/** A column of the table that is none of its data columns, showing the {@link #NOTE}. */
	private static final String TRAILING = "trailing";

	/** The columns of the table, in their order. */
	private static final List<String> COLUMNS = List.of(NAME, AMOUNT, NOTE, SUCCESSOR, SUMMARY, RELATED, SUB_PARTS, PRICE, TRAILING);

	private static final String MARKED = "marked";

	/** The tag a column declaration is read from. */
	private static final String COLUMN = "column";

	private GlobalModelEventForwarder _scope;

	private ReactContext _context;

	private TLObject _order;

	private TLObject _bolt;

	private TLObject _nut;

	private FormControl _form;

	private RowSetTableControl _table;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_bolt = newObject(PART_TYPE, "Bolt");
		_nut = newObject(PART_TYPE, "Nut");
		_order = newObject(MODULE_NAME + ":Order", "house");
		commit(_order, PARTS, List.of(_bolt, _nut));
		commit(_bolt, SUCCESSOR, _nut);
		commit(_bolt, ORDER, _order);
		commit(_bolt, NOTE, "b");
		commit(_nut, NOTE, "c");
		commit(_nut, AMOUNT, "1");

		_scope = CommittedModelChanges.modelScope();
		_context = new CommittedModelChanges.ScopedReactContext(_scope);
		_form = new FormControl(_context, _order, "no model", NoTokenHandling.INSTANCE);
		_form.setModelScope(_scope);
		_form.attach();
		_table = createTable();
		_table.init();
		_table.attach();
	}

	private RowSetTableControl createTable() throws ConfigurationException {
		RowSetTableControl result = new RowSetTableControl(new DefaultViewContext(_context), _form, new AttributeRowSetBinding(PARTS),
			List.of(column("<column attribute='name'/>"),
				column("<column attribute='amount' aggregate=\"'total ' + $members.map(p -> $p.get(`" + PART_TYPE
					+ "#amount`)).filter(a -> $a != null).sort().join()\"/>"),
				column("<column attribute='note' aggregate=\"$members.map(p -> $p.get(`" + PART_TYPE
					+ "#note`)).sort().join()\"/>"),
				column("<column attribute='successor' readonly='true' cell-class=\"$value.get(`" + PART_TYPE
					+ "#amount`) == '7' ? '" + MARKED + "' : null\"/>"),
				column("<column attribute='summary' readonly='true'/>"),
				column("<column attribute='related' readonly='true'/>"),
				column("<column attribute='subParts' readonly='true'/>"),
				column("<column attribute='price'/>")),
			RowEditPolicy.ALL);
		Column<TLObject, ?> trailing = DefaultColumn.<TLObject, TLObject> builder(TRAILING, row -> row)
			.renderer(row -> CellContent.text("trailing " + row.tValueByName(NOTE))).build();
		result.setTrailingColumns(List.of(trailing));
		result.setDefaultSort(SortSpec.ascending(SUMMARY));
		return result;
	}

	@Override
	protected void tearDown() throws Exception {
		try {
			_table.cleanupTree();
			_form.cleanupTree();
		} finally {
			_table = null;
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
	 * The tests are about the values, not about the access rights.
	 */
	@Override
	protected boolean checksSecurity() {
		return false;
	}

	/** A computed cell follows an input in its own row, and only the cells reading it are built again. */
	public void testInputInSameRow() {
		edit();
		List<ReactControl> bolt = cells(_bolt);
		List<ReactControl> nut = cells(_nut);
		assertShows(_bolt, SUMMARY, "note b, successor 1, order house");

		input(_bolt, NOTE).setValue("z");
		assertShows(_bolt, SUMMARY, "note z, successor 1, order house");
		assertShows(_bolt, TRAILING, "trailing z");
		assertRebuilt(bolt, _bolt, SUMMARY, TRAILING);
		assertRebuilt(nut, _nut);
	}

	/**
	 * A text that is no number stays in its cell: the rows sent to the client again name it together
	 * with the error, and so do the cells built anew. Correcting it changes no control of its row.
	 */
	public void testRejectedInput() {
		commit(_bolt, PRICE, Double.valueOf(19.5));
		edit();
		List<ReactControl> bolt = cells(_bolt);
		ReactFormFieldControl price = priceInput();
		enter(price, "abc");
		assertEquals(Double.valueOf(19.5), input(_bolt, PRICE).getValue());
		assertTrue(_form.isDirty());
		assertShows(_bolt, PRICE, "\"value\":\"abc\"");
		assertShows(_bolt, PRICE, "\"hasError\":true");
		assertRebuilt(bolt, _bolt);

		_table.getTableControl().invalidateRowCells(List.of(row(_bolt)));
		assertNotSame(price, priceInput());
		assertShows(_bolt, PRICE, "\"value\":\"abc\"");
		assertNotNull("A form with a rejected input is not stored.", CommandFailures.outcome(_form::executeSave));

		bolt = cells(_bolt);
		List<ReactControl> nut = cells(_nut);
		price = priceInput();
		enter(price, "10");
		assertRebuilt(bolt, _bolt);
		assertRebuilt(nut, _nut);
		assertSame(price, priceInput());
		assertFalse(_table.getTableControl().stateAsJSON().contains("abc"));
		assertEquals(Double.valueOf(10), input(_bolt, PRICE).getValue());

		enter(price, "abc");
		_form.executeCancel();
		edit();
		assertFalse(_table.getTableControl().stateAsJSON().contains("abc"));
	}

	private static void enter(ReactFormFieldControl input, String text) {
		input.executeCommand(ReactFormFieldControl.CMD_VALUE_CHANGED, Map.of(FieldValueArguments.VALUE, text));
	}

	/** The input in the cell showing the {@link #PRICE} of the {@link #_bolt}. */
	private ReactFormFieldControl priceInput() {
		ReactControl cell = cells(_bolt).get(COLUMNS.indexOf(PRICE));
		return (ReactFormFieldControl) ((ReactFormFieldChromeControl) cell).getField();
	}

	/** A computed cell follows an input in another row. */
	public void testInputInOtherRow() {
		edit();
		List<ReactControl> bolt = cells(_bolt);
		List<ReactControl> nut = cells(_nut);

		input(_nut, AMOUNT).setValue("5");
		assertShows(_bolt, SUMMARY, "successor 5");
		assertRebuilt(bolt, _bolt, SUMMARY);
		assertRebuilt(nut, _nut);
	}

	/**
	 * The header of a group shows the subtotals of the values entered in its rows and the name
	 * entered for the object the rows are grouped by, and only the cells changed are built again.
	 */
	public void testGroupHeader() throws ConfigurationException {
		commit(_nut, SUCCESSOR, _nut);
		group(SUCCESSOR);
		edit();
		List<ReactControl> before = header();
		assertHeaderShows(NAME, "Nut");
		assertHeaderShows(AMOUNT, "total 1");
		assertHeaderShows(NOTE, "b, c");

		input(_bolt, AMOUNT).setValue("3");
		assertHeaderShows(AMOUNT, "total 1, 3");
		List<ReactControl> after = header();
		for (int n = 0; n < before.size(); n++) {
			assertEquals(COLUMNS.get(n).equals(AMOUNT), before.get(n) != after.get(n));
		}

		update(_nut, NOTE, "d");
		assertHeaderShows(NOTE, "b, d");

		input(_nut, NAME).setValue("Screw");
		assertHeaderShows(NAME, "Screw");

		_form.executeCancel();
		assertHeaderShows(NAME, "Nut");
		assertHeaderShows(AMOUNT, "total 1");
	}

	/** Shows the rows grouped by the values in the given column. */
	private void group(String column) throws ConfigurationException {
		_table.cleanupTree();
		_table = createTable();
		_table.setGrouping(columns -> new GroupSpec(List.of(column)));
		_table.init();
		_table.attach();
	}

	/** The cells of the header of the only group. */
	private List<ReactControl> header() {
		List<ScriptingItem> headers =
			_table.getTableControl().scriptingItems().stream().filter(item -> item.object() == null).toList();
		assertEquals(1, headers.size());
		return headers.get(0).controls().subList(0, COLUMNS.size());
	}

	private void assertHeaderShows(String column, String text) {
		String state = header().get(COLUMNS.indexOf(column)).stateAsJSON();
		assertTrue(state, state.contains('"' + text + '"'));
		assertTrue("Sent to the client.", _table.getTableControl().stateAsJSON().contains(text));
	}

	/** A cell showing a reference follows the name entered for the referenced object. */
	public void testReferenceLabel() {
		edit();
		List<ReactControl> bolt = cells(_bolt);
		assertShows(_bolt, SUCCESSOR, "Nut");

		input(_nut, NAME).setValue("Screw");
		assertShows(_bolt, SUCCESSOR, "Screw");
		assertRebuilt(bolt, _bolt, SUCCESSOR);
	}

	/**
	 * Cells showing the objects of an unordered reference and the parts of an unordered composition
	 * follow the names of these objects and stand in the order of the names they have now, whether a
	 * name is entered or stored.
	 */
	public void testOrderOfLabels() {
		TLObject cap = newObject(PART_TYPE, "Cap");
		TLObject rim = newObject(PART_TYPE, "Rim");
		commit(_bolt, RELATED, List.of(_nut, cap));
		commit(_bolt, SUB_PARTS, List.of(newObject(PART_TYPE, "Disk"), rim));
		edit();
		List<ReactControl> bolt = cells(_bolt);
		assertShowsInOrder(_bolt, RELATED, "Cap", "Nut");
		assertShowsInOrder(_bolt, SUB_PARTS, "Disk", "Rim");

		input(_nut, NAME).setValue("Anchor");
		assertShowsInOrder(_bolt, RELATED, "Anchor", "Cap");
		assertRebuilt(bolt, _bolt, SUCCESSOR, RELATED);

		bolt = cells(_bolt);
		update(cap, NAME, "Aglet");
		assertShowsInOrder(_bolt, RELATED, "Aglet", "Anchor");
		assertRebuilt(bolt, _bolt, RELATED);

		bolt = cells(_bolt);
		update(rim, NAME, "Axle");
		assertShowsInOrder(_bolt, SUB_PARTS, "Axle", "Disk");
		assertRebuilt(bolt, _bolt, SUB_PARTS);
	}

	/** A computed cell follows an input in a field of the form holding the table. */
	public void testInputInForm() {
		AttributeFieldControl field = new AttributeFieldControl(_context, _form, _form, NAME, null, false, null);
		ReactControl chrome = field.createChromeControl();
		chrome.attach();
		try {
			edit();
			List<ReactControl> bolt = cells(_bolt);
			((ReactFormFieldControl) field.getInnerControl()).getFieldModel().setValue("garage");
			assertShows(_bolt, SUMMARY, "order garage");
			assertRebuilt(bolt, _bolt, SUMMARY);
		} finally {
			chrome.cleanupTree();
		}
	}

	/**
	 * A computed cell follows an input in another table of the form, also one made while its own
	 * table was not displayed.
	 */
	public void testInputInOtherTable() {
		TLObject washer = newObject(PART_TYPE, "Washer");
		commit(_order, EXTRAS, List.of(washer));
		commit(_bolt, SUCCESSOR, washer);
		RowSetTableControl spareParts = new RowSetTableControl(new DefaultViewContext(_context), _form,
			new AttributeRowSetBinding(EXTRAS), List.of(), RowEditPolicy.ALL);
		spareParts.init();
		spareParts.attach();
		try {
			edit();
			List<ReactControl> bolt = cells(_bolt);
			RowSetEditSession session = spareParts.session();
			BoundFieldModel amount = session.findRowModel(session.findRow(washer)).getColumnModel(AMOUNT);

			amount.setValue("5");
			assertShows(_bolt, SUMMARY, "successor 5");
			assertRebuilt(bolt, _bolt, SUMMARY);

			_table.detach();
			amount.setValue("6");
			_table.attach();
			assertShows(_bolt, SUMMARY, "successor 6");
			assertRebuilt(bolt, _bolt, SUMMARY);
		} finally {
			spareParts.cleanupTree();
		}
	}

	/** A change of a value no cell has read, whether entered or stored, builds nothing again. */
	public void testNothingRead() {
		edit();
		List<ReactControl> bolt = cells(_bolt);
		List<ReactControl> nut = cells(_nut);

		input(_bolt, AMOUNT).setValue("5");
		input(_bolt, NAME).setValue("Screw");
		update(_bolt, AMOUNT, "6");
		update(_order, SPARE_PARTS, List.of(_nut));
		assertRebuilt(bolt, _bolt);
		assertRebuilt(nut, _nut);
	}

	/** A read-only cell follows a value stored by someone else, unless it is being edited here. */
	public void testCommit() {
		edit();
		List<ReactControl> bolt = cells(_bolt);

		update(_nut, AMOUNT, "5");
		assertShows(_bolt, SUMMARY, "successor 5");
		assertRebuilt(bolt, _bolt, SUMMARY);

		input(_nut, AMOUNT).setValue("6");
		bolt = cells(_bolt);
		update(_nut, AMOUNT, "8");
		assertShows(_bolt, SUMMARY, "successor 6");
		assertRebuilt(bolt, _bolt);
	}

	/** The rows keep their places while the value they are sorted by changes. */
	public void testOrderStays() {
		edit();
		assertEquals(List.of("Bolt", "Nut"), names());
		input(_bolt, NOTE).setValue("z");
		assertShows(_bolt, SUMMARY, "note z");
		assertEquals(List.of("Bolt", "Nut"), names());
	}

	/** The CSS class of a cell follows a value of another row only the class is computed from. */
	public void testStylingOfOtherRow() {
		edit();
		List<ReactControl> bolt = cells(_bolt);
		assertFalse(_table.getTableControl().stateAsJSON().contains(MARKED));
		input(_nut, AMOUNT).setValue("7");
		assertTrue(_table.getTableControl().stateAsJSON().contains(MARKED));
		assertRebuilt(bolt, _bolt, SUMMARY);
		input(_nut, AMOUNT).setValue("8");
		assertFalse(_table.getTableControl().stateAsJSON().contains(MARKED));
	}

	/** Within an interaction, the cells are built again once, when it completes. */
	public void testOncePerInteraction() {
		edit();
		List<ReactControl> bolt = cells(_bolt);
		DeliveryScope.enter();
		try {
			input(_bolt, NOTE).setValue("y");
			input(_nut, AMOUNT).setValue("5");
			assertRebuilt(bolt, _bolt);
		} finally {
			DeliveryScope.exit();
		}
		assertShows(_bolt, SUMMARY, "note y, successor 5");
		assertRebuilt(bolt, _bolt, SUMMARY, TRAILING);
	}

	/** A table displayed again shows what was entered and stored meanwhile. */
	public void testDisplayedAgain() {
		edit();
		List<ReactControl> bolt = cells(_bolt);
		_table.detach();
		commit(_order, NAME, "garage");
		_scope.synthesizeModelEvents();
		_table.attach();
		assertShows(_bolt, SUMMARY, "order garage");
		assertRebuilt(bolt, _bolt, SUMMARY);
	}

	/** The cells of a table that is not edited follow what is stored, and stay where nothing changes. */
	public void testViewMode() {
		update(_nut, AMOUNT, "5");
		assertShows(_bolt, SUMMARY, "successor 5");

		List<ReactControl> bolt = cells(_bolt);
		update(newObject(PART_TYPE, "Foreign"), AMOUNT, "7");
		assertRebuilt(bolt, _bolt);
	}

	private void edit() {
		assertTrue(_form.enterEditMode());
	}

	private BoundFieldModel input(TLObject part, String column) {
		BoundFieldModel result = _table.session().findRowModel(row(part)).getColumnModel(column);
		assertNotNull("Not edited: " + column, result);
		return result;
	}

	private TLObject row(TLObject part) {
		return _table.session() == null ? part : _table.session().findRow(part);
	}

	/** The controls of the cells of the given part, in the order of the {@link #COLUMNS}. */
	private List<ReactControl> cells(TLObject part) {
		for (ScriptingItem item : _table.getTableControl().scriptingItems()) {
			if (item.object() == row(part)) {
				return item.controls().subList(0, COLUMNS.size());
			}
		}
		throw new AssertionError("Not displayed: " + part);
	}

	private List<Object> names() {
		return _table.getTableControl().scriptingItems().stream().map(x -> ((TLObject) x.object()).tValueByName(NAME))
			.toList();
	}

	private void assertShows(TLObject part, String column, String text) {
		String state = cells(part).get(COLUMNS.indexOf(column)).stateAsJSON();
		assertTrue(state, state.contains(text));
		assertTrue("Sent to the client.", _table.getTableControl().stateAsJSON().contains(text));
	}

	private void assertShowsInOrder(TLObject part, String column, String first, String second) {
		assertShows(part, column, first);
		assertShows(part, column, second);
		String state = cells(part).get(COLUMNS.indexOf(column)).stateAsJSON();
		assertTrue(state, state.indexOf(first) < state.indexOf(second));
	}

	/** Checks that exactly the cells in the given columns have other controls than before. */
	private void assertRebuilt(List<ReactControl> before, TLObject part, String... columns) {
		List<ReactControl> now = cells(part);
		for (String column : COLUMNS) {
			int index = COLUMNS.indexOf(column);
			assertEquals(column, List.of(columns).contains(column), before.get(index) != now.get(index));
		}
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

	/** The column declaration read from the given {@value #COLUMN} tag. */
	private static ColumnDeclaration column(String xml) throws ConfigurationException {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestReadOnlyCellsFollowEdit.class);
		ConfigurationReader reader = new ConfigurationReader(context, Collections.singletonMap(COLUMN,
			TypedConfiguration.getConfigurationDescriptor(AttributeColumn.Config.class)));
		reader.setSource(CharacterContents.newContent(xml));
		ColumnDeclaration result =
			(ColumnDeclaration) context.getInstance((PolymorphicConfiguration<?>) reader.read());
		context.checkErrors();
		return result;
	}

	/**
	 * The test suite, starting the services building the fields and tables.
	 */
	public static Test suite() {
		return suiteWith(TestReadOnlyCellsFollowEdit.class, TypeIndex.Module.INSTANCE,
			ThemeFactory.Module.INSTANCE, ResourcesModule.Module.INSTANCE, FieldControlService.Module.INSTANCE,
			LabelProviderService.Module.INSTANCE, ColumnProviderService.Module.INSTANCE,
			SearchBuilder.Module.INSTANCE);
	}

}
