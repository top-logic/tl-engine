/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.basic.AssertNoErrorLogListener;
import test.com.top_logic.layout.view.model.CommittedModelChanges;
import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.base.locking.LockService;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.ScriptingItem;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.servlet.DeliveryScope;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.mig.html.layout.GlobalModelEventForwarder;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.listen.impl.ModelChangeSummary;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.util.TLModelUtil;

/**
 * Tests that a table in a form that is only displayed shows the changes stored elsewhere - in
 * another window, say -: the values of its cells, the computed ones among them, and its rows.
 *
 * <p>
 * An order has a composition of {@link #POSITIONS} and computes its {@link #LARGE} ones. The changes
 * are committed to the knowledge base and delivered as the scope of a browser window delivers them.
 * </p>
 */
public class TestFormTableFollowsCommits extends AbstractModelAccessTest {

	private static final String MODULE_NAME = "TestViewEditInDialog";

	private static final String POSITION_TYPE = MODULE_NAME + ":Position";

	/** The composition of an order. */
	private static final String POSITIONS = "positions";

	/** Computed: the {@link #POSITIONS} with a {@link #QUANTITY} of at least two. */
	private static final String LARGE = "large";

	private static final String QUANTITY = "quantity";

	private static final String PRICE = "price";

	/** Computed: {@link #QUANTITY} times {@link #PRICE}. */
	private static final String AMOUNT = "amount";

	/** Computed for a position from the {@link #AMOUNT} of all {@link #POSITIONS} of its order. */
	private static final String ORDER_TOTAL = "orderTotal";

	/** The reference of a position to its order. */
	private static final String ORDER_REF = "order";

	private static final List<String> COLUMN_NAMES = List.of(NAME, AMOUNT, ORDER_TOTAL);

	private static final String COLUMNS = "<columns><column attribute='name'/><column attribute='amount'/>"
		+ "<column attribute='orderTotal'/></columns>";

	private static final String POSITIONS_TABLE = attributeTable(POSITIONS);

	private static final String LARGE_TABLE = attributeTable(LARGE);

	private static final String POSITIONS_OF_ORDER =
		"$order.get(`" + MODULE_NAME + ":Order#" + POSITIONS + "`)";

	private static final String LARGE_OF_ORDER = "$order.get(`" + MODULE_NAME + ":Order#" + LARGE + "`)";

	private final List<ReactControl> _controls = new ArrayList<>();

	private GlobalModelEventForwarder _scope;

	private ViewContext _context;

	private DefaultViewChannel _input;

	private TLObject _order;

	private TLObject _first;

	private TLObject _second;

	private AssertNoErrorLogListener _errors;

	private static String attributeTable(String attribute) {
		return "<attribute-table attribute='" + attribute + "'>" + COLUMNS + "</attribute-table>";
	}

	private static String table(String rows) {
		return "<table inputs='order' rows='" + rows + "' types='" + POSITION_TYPE + "' row-edit='ALL'>" + COLUMNS
			+ "</table>";
	}

	private static String treeTable(String rows) {
		return "<tree-table inputs='order' root='\"root\"' types='" + POSITION_TYPE
			+ "' row-edit='ALL' children='if($node == \"root\", " + rows + ", [])'>" + COLUMNS + "</tree-table>";
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_order = newOrder("order");
		_first = newPosition(_order, "first", 2, 10);
		_second = newPosition(_order, "second", 1, 5);
		commit(_order, POSITIONS, List.of(_first, _second));

		_scope = CommittedModelChanges.modelScope();
		_context = new DefaultViewContext(new CommittedModelChanges.ScopedReactContext(_scope));
		_input = new DefaultViewChannel(ORDER_REF);
		_input.set(_order);
		_context.registerChannel(ORDER_REF, _input);
		_errors = new AssertNoErrorLogListener(false);
	}

	@Override
	protected void tearDown() throws Exception {
		_errors.deactivate();
		_controls.forEach(ReactControl::cleanupTree);
		_controls.clear();
		_errors = null;
		_context = null;
		_input = null;
		_scope = null;
		super.tearDown();
	}

	/** The tests are about the changes, not about the access rights. */
	@Override
	protected boolean checksSecurity() {
		return false;
	}

	@Override
	protected Person initialUser() {
		return _root;
	}

	/** The cells of a changed row, in the table of a composition. */
	public void testCells() throws Exception {
		checkCells(POSITIONS_TABLE);
	}

	/** The cells of a changed row, in a table whose rows a query computes. */
	public void testCellsOfTable() throws Exception {
		checkCells(table(POSITIONS_OF_ORDER));
	}

	/** The cells of a changed row, in a tree table. */
	public void testCellsOfTreeTable() throws Exception {
		checkCells(treeTable(POSITIONS_OF_ORDER));
	}

	private void checkCells(String table) throws Exception {
		displayForm(table);
		assertRow(_first, "first", 20, 25);

		update(_first, NAME, "changed");
		assertRow(_first, "changed", 20, 25);

		update(_first, QUANTITY, Double.valueOf(3));
		assertRow(_first, "changed", 30, 35);
		assertRow(_second, "second", 5, 35);
		_errors.assertNoErrorLogged("Delivering a change must not fail.");
	}

	/** A cell computed from an object that is no row, in the table of a computed reference. */
	public void testCellReadingOtherObject() throws Exception {
		checkCellReadingOtherObject(LARGE_TABLE);
	}

	/** A cell computed from an object that is no row, in a table whose rows a query computes. */
	public void testCellReadingOtherObjectOfTable() throws Exception {
		checkCellReadingOtherObject(table(LARGE_OF_ORDER));
	}

	/** A cell computed from an object that is no row, in a tree table. */
	public void testCellReadingOtherObjectOfTreeTable() throws Exception {
		checkCellReadingOtherObject(treeTable(LARGE_OF_ORDER));
	}

	private void checkCellReadingOtherObject(String table) throws Exception {
		displayForm(table);
		assertEquals(List.of(_first), rows());
		List<ReactControl> before = cells(_first);

		update(_second, NAME, "not read");
		assertEquals("Nothing displayed has changed.", before, cells(_first));

		update(_second, PRICE, Double.valueOf(7));
		assertRow(_first, "first", 20, 27);

		update(_second, PRICE, Double.valueOf(8));
		assertRow(_first, "first", 20, 28);
		_errors.assertNoErrorLogged("Delivering a change must not fail.");
	}

	/** Rows added to and deleted from a composition. */
	public void testRows() throws Exception {
		displayForm(POSITIONS_TABLE);

		TLObject third = newPosition(_order, "third", 4, 1);
		update(_order, POSITIONS, List.of(_first, _second, third));
		assertEquals(List.of(_first, _second, third), rows());
		assertRow(third, "third", 4, 29);

		update(third, NAME, "changed");
		assertRow(third, "changed", 4, 29);

		delete(_first);
		deliver();
		assertEquals(List.of(_second, third), rows());
		assertRow(third, "changed", 4, 9);
		_errors.assertNoErrorLogged("Delivering a change must not fail.");
	}

	/** The rows of a computed reference, which change without a change of the object holding them. */
	public void testComputedRows() throws Exception {
		displayForm(LARGE_TABLE);
		assertEquals(List.of(_first), rows());

		update(_second, QUANTITY, Double.valueOf(2));
		assertEquals(List.of(_first, _second), rows());
		assertRow(_second, "second", 10, 30);

		update(_first, QUANTITY, Double.valueOf(1));
		assertEquals(List.of(_second), rows());
	}

	/** The fields of a referenced object, and a table in them. */
	public void testObjectFields() throws Exception {
		_input.set(_first);
		FormControl form = displayForm("<object-fields attribute='order'><field attribute='total'/>" + LARGE_TABLE
			+ "</object-fields>");
		assertEquals(Double.valueOf(25), shown(form, "total"));

		update(_second, PRICE, Double.valueOf(7));
		assertEquals(Double.valueOf(27), shown(form, "total"));
		assertRow(_first, "first", 20, 27);

		update(_second, QUANTITY, Double.valueOf(2));
		assertEquals(Double.valueOf(34), shown(form, "total"));
		assertEquals(List.of(_first, _second), rows());
	}

	/** Changes made while the table is not displayed are shown when it is displayed again. */
	public void testDisplayedAgain() throws Exception {
		displayForm(LARGE_TABLE);
		ReactControl root = _controls.get(0);
		interaction(root::detach);
		update(_second, PRICE, Double.valueOf(7));
		interaction(root::attach);
		assertRow(_first, "first", 20, 27);

		interaction(root::detach);
		update(_second, QUANTITY, Double.valueOf(2));
		interaction(root::attach);
		assertEquals(List.of(_first, _second), rows());
	}

	/** The rows and the inputs of an edited table stay; the stored state is displayed afterwards. */
	public void testEditKeepsInput() throws Exception {
		FormControl form = displayForm(POSITIONS_TABLE);
		assertTrue(form.enterEditMode());
		TLObject row = table().session().findRow(_first);
		interaction(() -> table().session().attributeModel(row, row.tType().getPart(NAME)).setValue("entered"));

		TLObject third = newPosition(_order, "third", 4, 1);
		commit(_first, NAME, "elsewhere");
		update(_order, POSITIONS, List.of(_first, _second, third));
		assertEquals("entered", row.tValueByName(NAME));
		assertSame(row, table().session().findRow(_first));
		assertEquals("The rows stay while they are edited.", 2, rows().size());
		assertTrue(form.isDirty());

		interaction(form::executeCancel);
		assertEquals(List.of(_first, _second, third), rows());
		assertRow(_first, "elsewhere", 20, 29);

		update(_second, PRICE, Double.valueOf(7));
		assertRow(_first, "elsewhere", 20, 31);
	}

	/** The table follows the rows of the object the form displays, and only those. */
	public void testOtherObject() throws Exception {
		TLObject otherOrder = newOrder("other");
		TLObject other = newPosition(otherOrder, "of other", 3, 1);
		commit(otherOrder, POSITIONS, List.of(other));
		displayForm(LARGE_TABLE);
		deliver();

		interaction(() -> _input.set(otherOrder));
		assertEquals(List.of(other), rows());
		List<ReactControl> before = cells(other);
		update(_second, QUANTITY, Double.valueOf(2));
		assertEquals(List.of(other), rows());
		assertEquals(before, cells(other));

		update(other, PRICE, Double.valueOf(2));
		assertRow(other, "of other", 6, 6);

		RowSetTableControl table = table();
		interaction(() -> _input.set(null));
		update(other, PRICE, Double.valueOf(3));
		assertEquals(List.of(), table.getTableControl().scriptingItems());
		_errors.assertNoErrorLogged("Delivering a change must not fail.");
	}

	/** A removed table observes nothing. */
	public void testRemoved() throws Exception {
		displayForm(POSITIONS_TABLE);
		RowSetTableControl table = table();
		ModelChangeSummary change = new ModelChangeSummary(Set.of(_first.tId()), Set.of());
		assertTrue(_scope.isAffectedBy(change));

		_controls.remove(0).cleanupTree();
		assertFalse(_scope.isAffectedBy(change));
		assertNull(table.getTableControl());
		update(_first, NAME, "changed");
		_errors.assertNoErrorLogged("Delivering a change must not fail.");
	}

	private void assertRow(TLObject row, String name, int amount, int orderTotal) {
		List<ReactControl> cells = cells(row);
		assertShows(name, cells.get(0));
		assertShows(Integer.toString(amount), cells.get(1));
		assertShows(Integer.toString(orderTotal), cells.get(2));
	}

	private static void assertShows(String text, ReactControl cell) {
		String state = cell.stateAsJSON();
		assertTrue(text + " in " + state, state.contains("\"" + text));
	}

	/** The rows sent to the client. */
	private List<Object> rows() {
		return table().getTableControl().scriptingItems().stream().map(ScriptingItem::object).toList();
	}

	/** The controls of the cells sent to the client, in the order of the {@link #COLUMN_NAMES}. */
	private List<ReactControl> cells(TLObject row) {
		for (ScriptingItem item : table().getTableControl().scriptingItems()) {
			if (item.object() == row) {
				return List.copyOf(item.controls().subList(0, COLUMN_NAMES.size()));
			}
		}
		throw new AssertionError("Not displayed: " + row);
	}

	private RowSetTableControl table() {
		return single(_controls.get(0), RowSetTableControl.class);
	}

	private static Object shown(FormControl form, String attribute) {
		List<ReactControl> fields = new ArrayList<>();
		collect(form, ReactFormFieldControl.class, fields);
		for (ReactControl control : fields) {
			if (((ReactFormFieldControl) control)
				.getFieldModel() instanceof AttributeFieldModel model
				&& model.getPart().getName().equals(attribute)) {
				return model.getValue();
			}
		}
		throw new AssertionError("No field for " + attribute);
	}

	private FormControl displayForm(String content) throws ConfigurationException {
		String xml = "<view><form input='order'>" + content + "</form></view>";
		ViewElement.Config config = ViewLoader.parseConfig(
			List.of(CharacterContents.newContent(xml, "TestFormTableFollowsCommits.view.xml")));
		DefaultInstantiationContext instantiation = new DefaultInstantiationContext(TestFormTableFollowsCommits.class);
		UIElement element = (UIElement) instantiation.getInstance(config.getContent());
		instantiation.checkErrors();
		ReactControl result = (ReactControl) element.createControl(_context);
		_controls.add(result);
		interaction(result::attach);
		return single(result, FormControl.class);
	}

	private static <T> T single(ReactControl root, Class<T> type) {
		List<ReactControl> result = new ArrayList<>();
		collect(root, type, result);
		assertEquals(1, result.size());
		return type.cast(result.get(0));
	}

	private static void collect(ReactControl control, Class<?> type, List<ReactControl> result) {
		if (type.isInstance(control)) {
			result.add(control);
			return;
		}
		for (ReactControl child : control.visibleChildren()) {
			collect(child, type, result);
		}
	}

	private static TLObject newOrder(String name) {
		return newObject("Order", null, name);
	}

	private static TLObject newPosition(TLObject order, String name, double quantity, double price) {
		TLObject result = newObject("Position", order, name);
		try (Transaction tx = kb().beginTransaction()) {
			result.tUpdateByName(ORDER_REF, order);
			result.tUpdateByName(QUANTITY, Double.valueOf(quantity));
			result.tUpdateByName(PRICE, Double.valueOf(price));
			tx.commit();
		}
		return result;
	}

	private static TLObject newObject(String type, TLObject container, String name) {
		TLClass modelType = (TLClass) TLModelUtil.findType(model(), MODULE_NAME + ":" + type);
		try (Transaction tx = kb().beginTransaction()) {
			TLObject result = DynamicModelService.getFactoryFor(MODULE_NAME).createObject(modelType, container);
			result.tUpdateByName(NAME, name);
			tx.commit();
			return result;
		}
	}

	/** Commits the given value and delivers the change to the window. */
	private void update(TLObject object, String attribute, Object value) {
		commit(object, attribute, value);
		deliver();
	}

	private static void commit(TLObject object, String attribute, Object value) {
		try (Transaction tx = kb().beginTransaction()) {
			object.tUpdateByName(attribute, value);
			tx.commit();
		}
	}

	private void deliver() {
		interaction(_scope::synthesizeModelEvents);
	}

	/** Performs an action as a request of the client does. */
	private static void interaction(Runnable action) {
		DeliveryScope.enter();
		try {
			action.run();
		} finally {
			DeliveryScope.exit();
		}
	}

	/** The suite with the services building the fields and locking the edited objects. */
	public static Test suite() {
		return suiteWith(TestFormTableFollowsCommits.class, TypeIndex.Module.INSTANCE,
			ThemeFactory.Module.INSTANCE, ResourcesModule.Module.INSTANCE, FieldControlService.Module.INSTANCE,
			LabelProviderService.Module.INSTANCE, SearchBuilder.Module.INSTANCE, LockService.Module.INSTANCE,
			ColumnProviderService.Module.INSTANCE);
	}

}
