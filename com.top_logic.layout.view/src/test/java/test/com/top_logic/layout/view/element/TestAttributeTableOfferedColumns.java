/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.element;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.base.locking.LockService;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.table.CellControlFactory;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.element.AttributeTableElement;
import com.top_logic.layout.view.element.FieldElement;
import com.top_logic.layout.view.element.FormElement;
import com.top_logic.layout.view.form.BoundFieldModel;
import com.top_logic.layout.view.form.CompositionRowModel;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.form.FormControl;
import com.top_logic.layout.view.form.RowSetTableControl;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.layout.view.table.OfferColumnsConfig;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.table.ColumnOption;
import com.top_logic.table.CellContent;
import com.top_logic.table.ColumnView;
import com.top_logic.table.Row;
import com.top_logic.table.TableView;

/**
 * Tests the columns an <code>&lt;attribute-table&gt;</code> offers in its column selection besides
 * the ones it displays, and that the columns the user chose are kept for the table.
 *
 * <p>
 * The test model <code>TestViewOfferedColumns</code> has an <code>Order</code> with the
 * compositions <code>lines</code> and <code>extraLines</code> and the reference
 * <code>favorites</code>, all of <code>Line</code>s. A line has ten attributes, of which
 * <code>internalNote</code> is hidden; its main properties are <code>name</code> and
 * <code>sku</code>.
 * </p>
 */
public class TestAttributeTableOfferedColumns extends AbstractModelAccessTest {

	private static final String MODULE_NAME = "TestViewOfferedColumns";

	private static final String ORDER = "Order";

	private static final String LINE = "Line";

	private static final String LINES = "lines";

	private static final String EXTRA_LINES = "extraLines";

	private static final String FAVORITES = "favorites";

	private static final String SKU = "sku";

	private static final String QUANTITY = "quantity";

	private static final String PRICE = "price";

	private static final String NOTE = "note";

	private static final String VARIANT = "variant";

	private static final String COLOR = "color";

	private static final String SIZE = "size";

	private static final String WEIGHT = "weight";

	private static final String INTERNAL_NOTE = "internalNote";

	private static final String FORM = "form";

	private static final String INPUT = "item";

	/** The columns a table over lines declaring four of them displays. */
	private static final String FOUR_COLUMNS = column(NAME) + column(QUANTITY) + column(PRICE) + column(NOTE);

	private DefaultViewChannel _input;

	private ViewContext _context;

	private List<ReactControl> _controls;

	private TLObject _order;

	private TLObject _line;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_input = new DefaultViewChannel(INPUT);
		_context = new DefaultViewContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")));
		_context.registerChannel(INPUT, _input);
		_controls = new ArrayList<>();

		_order = newObject(qualifiedType(ORDER), "order");
		TLClass lineType = (TLClass) TLModelUtil.findType(model(), qualifiedType(LINE));
		try (Transaction tx = kb().beginTransaction()) {
			_line = DynamicModelService.getFactoryFor(MODULE_NAME).createObject(lineType, _order);
			_line.tUpdateByName(NAME, "first");
			_order.tUpdateByName(LINES, List.of(_line));
			TLObject extra = DynamicModelService.getFactoryFor(MODULE_NAME).createObject(lineType, _order);
			extra.tUpdateByName(NAME, "extra");
			_order.tUpdateByName(EXTRA_LINES, List.of(extra));
			_order.tUpdateByName(FAVORITES, List.of(_line));
			tx.commit();
		}
		_input.set(_order);
	}

	@Override
	protected void tearDown() throws Exception {
		for (ReactControl control : _controls) {
			// The arrangement a test chose is not seen by the next one.
			RowSetTableControl table = find(control, RowSetTableControl.class);
			if (table != null && table.getTableControl() != null) {
				table.getTableControl().getView().resetToDefaults();
			}
			control.cleanupTree();
		}
		_controls = null;
		_context = null;
		_input = null;
		_order = null;
		_line = null;
		super.tearDown();
	}

	@Override
	protected boolean checksSecurity() {
		return true;
	}

	@Override
	protected Person initialUser() {
		return _root;
	}

	/**
	 * A table declaring four of the attributes displays them and offers the five others that are
	 * not hidden, starting hidden; the hidden attribute is neither displayed nor offered.
	 */
	public void testDeclaredColumnsOfferTheRest() throws Exception {
		RowSetTableControl table = table(attributeTable(LINES, "", FOUR_COLUMNS));

		assertEquals(List.of(NAME, QUANTITY, PRICE, NOTE), displayed(table));
		assertEquals(List.of(SKU, VARIANT, COLOR, SIZE, WEIGHT), offered(table));
		assertFalse(options(table).contains(INTERNAL_NOTE));
	}

	/**
	 * A table declaring no columns displays the main properties of the row type and offers the
	 * rest.
	 */
	public void testMainColumnsAndOffer() throws Exception {
		RowSetTableControl table = table(attributeTable(LINES, "", null));

		assertEquals(List.of(NAME, SKU), displayed(table));
		assertEquals(List.of(QUANTITY, PRICE, NOTE, VARIANT, COLOR, SIZE, WEIGHT), offered(table));
	}

	/**
	 * With <code>offer-columns="false"</code>, the table has its declared columns only.
	 */
	public void testOfferSwitchedOff() throws Exception {
		RowSetTableControl table =
			table(attributeTable(LINES, " " + OfferColumnsConfig.OFFER_COLUMNS + "='false'", FOUR_COLUMNS));

		assertEquals(List.of(NAME, QUANTITY, PRICE, NOTE), displayed(table));
		assertEquals(List.of(), offered(table));
	}

	/**
	 * A column declared with <code>exists-if="false"</code> covers its attribute: it is neither
	 * displayed nor offered.
	 */
	public void testColumnThatDoesNotExist() throws Exception {
		RowSetTableControl table = table(attributeTable(LINES, "",
			column(NAME) + "<column attribute='" + COLOR + "' exists-if='false'/>"));

		assertEquals(List.of(NAME), displayed(table));
		assertFalse(options(table).contains(COLOR));
		assertTrue(options(table).contains(SIZE));
	}

	/**
	 * An offered column the user shows stays displayed when the form is edited, offers an input
	 * there whose value is saved with the form, and stays displayed after saving.
	 */
	public void testOfferedColumnEditedAndSaved() throws Exception {
		FormControl form = display(attributeTable(LINES, "", FOUR_COLUMNS));
		RowSetTableControl table = find(form, RowSetTableControl.class);
		table.getTableControl().getView().setColumnVisible(COLOR, true);
		assertTrue(displayed(table).contains(COLOR));

		assertTrue(form.enterEditMode());
		assertTrue("The choice of the user survives the switch to edit mode.", displayed(table).contains(COLOR));
		BoundFieldModel cell = cell(table, COLOR);
		assertNotNull("The offered column is edited as a declared one.", cell);
		assertTrue(cell.isEditable());
		cell.setValue("red");

		form.executeSave();
		assertEquals("red", _line.tValueByName(COLOR));
		assertTrue("The choice of the user survives saving.", displayed(table).contains(COLOR));
	}

	/**
	 * A column declared with <code>visible="false" readonly="true"</code> is offered, and offers no
	 * input once it is shown.
	 */
	public void testOfferedReadOnlyColumn() throws Exception {
		FormControl form = display(attributeTable(LINES, "",
			column(NAME) + "<column attribute='" + PRICE + "' visible='false' readonly='true'/>"));
		RowSetTableControl table = find(form, RowSetTableControl.class);
		assertTrue(offered(table).contains(PRICE));
		table.getTableControl().getView().setColumnVisible(PRICE, true);

		assertTrue(form.enterEditMode());
		assertTrue(displayed(table).contains(PRICE));
		assertNull("A read-only column offers no input.", cell(table, PRICE));
		assertNotNull(cell(table, NAME));
	}

	/**
	 * The table of a reference that is no composition offers the other attributes as well; as its
	 * declared columns, they offer no input, since the rows are chosen, not edited.
	 */
	public void testReferenceOffersReadOnlyColumns() throws Exception {
		FormControl form = display(attributeTable(FAVORITES, "", FOUR_COLUMNS));
		RowSetTableControl table = find(form, RowSetTableControl.class);
		assertEquals(List.of(SKU, VARIANT, COLOR, SIZE, WEIGHT), offered(table));
		table.getTableControl().getView().setColumnVisible(COLOR, true);

		assertTrue(form.enterEditMode());
		assertTrue(displayed(table).contains(COLOR));
		assertNull("The rows of a reference are not edited.", cell(table, COLOR));
	}

	/**
	 * A declared column the user hides in edit mode stays hidden when the edit is cancelled, and in
	 * a new display of the same table.
	 */
	public void testHiddenColumnKept() throws Exception {
		FormControl form = display(attributeTable(LINES, "", FOUR_COLUMNS));
		RowSetTableControl table = find(form, RowSetTableControl.class);
		assertTrue(form.enterEditMode());
		table.getTableControl().getView().setColumnVisible(NOTE, false);
		assertFalse(displayed(table).contains(NOTE));

		form.executeCancel();
		assertFalse("The choice of the user survives cancelling.", displayed(table).contains(NOTE));
		assertTrue(displayed(table).contains(NAME));

		RowSetTableControl again = table(attributeTable(LINES, "", FOUR_COLUMNS));
		assertFalse("A new display of the table keeps the choice.", displayed(again).contains(NOTE));
	}

	/**
	 * The tables of two attributes keep the choices of the user apart, even when they declare the
	 * same columns.
	 */
	public void testTablesOfTwoAttributesApart() throws Exception {
		RowSetTableControl lines = table(attributeTable(LINES, "", FOUR_COLUMNS));
		lines.getTableControl().getView().setColumnVisible(COLOR, true);

		RowSetTableControl extraLines = table(attributeTable(EXTRA_LINES, "", FOUR_COLUMNS));
		assertFalse(displayed(extraLines).contains(COLOR));
		assertTrue(displayed(table(attributeTable(LINES, "", FOUR_COLUMNS))).contains(COLOR));
	}

	/**
	 * The table an attribute is shown in as its field and an <code>&lt;attribute-table&gt;</code> of
	 * the attribute declaring no columns are the same table: they share the choice of the user. A
	 * table of the attribute declaring columns of its own has a choice of its own.
	 */
	public void testFieldSharesWithUndeclaredTable() throws Exception {
		RowSetTableControl field = table(form("<" + FieldElement.Config.TAG_NAME + " "
			+ FieldElement.Config.ATTRIBUTE + "='" + LINES + "'/>"));
		field.getTableControl().getView().setColumnVisible(COLOR, true);

		assertTrue(displayed(table(attributeTable(LINES, "", null))).contains(COLOR));
		assertFalse(displayed(table(attributeTable(LINES, "", FOUR_COLUMNS))).contains(COLOR));
	}

	private static String column(String attribute) {
		return "<column attribute='" + attribute + "'/>";
	}

	private static String attributeTable(String attribute, String moreAttributes, String columns) {
		String start = "<" + AttributeTableElement.Config.TAG_NAME + " " + AttributeTableElement.Config.ATTRIBUTE
			+ "='" + attribute + "'" + moreAttributes;
		String table = columns == null ? start + "/>"
			: start + "><" + AttributeTableElement.Config.COLUMNS + ">" + columns + "</"
				+ AttributeTableElement.Config.COLUMNS + "></" + AttributeTableElement.Config.TAG_NAME + ">";
		return form(table);
	}

	private static String form(String content) {
		return "<" + FORM + " input='" + INPUT + "'>" + content + "</" + FORM + ">";
	}

	private RowSetTableControl table(String xml) throws ConfigurationException {
		return find(display(xml), RowSetTableControl.class);
	}

	/** The data columns displayed, in display order. */
	private static List<String> displayed(RowSetTableControl table) {
		List<String> result = new ArrayList<>();
		for (ColumnView column : table.getTableControl().getView().columns()) {
			if (!column.name().startsWith("_")) {
				result.add(column.name());
			}
		}
		return result;
	}

	/** The columns the selection offers that are not displayed, in the order offered. */
	private static List<String> offered(RowSetTableControl table) {
		List<String> result = new ArrayList<>();
		for (ColumnOption option : table.getTableControl().getView().columnOptions()) {
			if (!option.visible()) {
				result.add(option.name());
			}
		}
		return result;
	}

	/** The names of all columns of the column selection. */
	private static Set<String> options(RowSetTableControl table) {
		Set<String> result = new java.util.LinkedHashSet<>();
		for (ColumnOption option : table.getTableControl().getView().columnOptions()) {
			result.add(option.name());
		}
		return result;
	}

	/**
	 * The model of the input of the cell of the given column in the only row of the table,
	 * {@code null} for a cell offering none.
	 */
	private BoundFieldModel cell(RowSetTableControl table, String column) {
		TableView<TLObject> view = table.getTableControl().getView();
		assertEquals("The table shows the one line of the order.", 1, view.rowCount());
		Row<TLObject> row = view.rows(0, 1).get(0);
		// Displaying the cell builds its input.
		CellContent cell = view.cell(row, column);
		if (cell instanceof CellContent.Raw raw && raw.payload() instanceof CellControlFactory factory) {
			_controls.add(factory.create(_context));
		}
		CompositionRowModel rowModel = table.session().findRowModel((TLObject) row.key());
		return rowModel == null ? null : rowModel.getColumnModels().get(column);
	}

	private FormControl display(String xml) throws ConfigurationException {
		FormControl result = (FormControl) formElement(xml).createControl(_context);
		_controls.add(result);
		result.attach();
		return result;
	}

	private static <T extends ReactControl> T find(ReactControl control, Class<T> type) {
		if (type.isInstance(control)) {
			return type.cast(control);
		}
		for (ReactControl child : control.displayedChildren()) {
			T result = find(child, type);
			if (result != null) {
				return result;
			}
		}
		return null;
	}

	private static FormElement formElement(String xml) throws ConfigurationException {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestAttributeTableOfferedColumns.class);
		ConfigurationReader reader = new ConfigurationReader(context,
			Collections.singletonMap(FORM, TypedConfiguration.getConfigurationDescriptor(FormElement.Config.class)));
		reader.setSource(CharacterContents.newContent(xml));
		FormElement.Config config = (FormElement.Config) reader.read();
		context.checkErrors();
		FormElement result = (FormElement) context.getInstance(config);
		context.checkErrors();
		return result;
	}

	private static String qualifiedType(String name) {
		return MODULE_NAME + TLModelUtil.QUALIFIED_NAME_SEPARATOR + name;
	}

	/**
	 * The test suite, starting the services building the fields and locking the edited objects.
	 */
	public static Test suite() {
		return suiteWith(TestAttributeTableOfferedColumns.class, TypeIndex.Module.INSTANCE,
			ThemeFactory.Module.INSTANCE, ResourcesModule.Module.INSTANCE, FieldControlService.Module.INSTANCE,
			LabelProviderService.Module.INSTANCE, SearchBuilder.Module.INSTANCE, LockService.Module.INSTANCE,
			ColumnProviderService.Module.INSTANCE);
	}

}
