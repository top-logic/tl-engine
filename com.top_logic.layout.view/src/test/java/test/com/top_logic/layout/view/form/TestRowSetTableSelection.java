/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.form;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.base.locking.handler.NoTokenHandling;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.json.JSON;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.element.meta.MetaElementUtil;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.table.TableViewControl;
import com.top_logic.layout.react.servlet.DeliveryScope;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.state.ChildControl;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.command.GenericViewCommand;
import com.top_logic.layout.view.element.TableElement;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.form.FormControl;
import com.top_logic.layout.view.form.RowSetTableControl;
import com.top_logic.layout.view.form.TLObjectOverlay;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.table.Row;
import com.top_logic.table.SortColumn;
import com.top_logic.table.SortSpec;

/**
 * Tests the channels of the selection and of the displayed rows of a flat table editing its rows in
 * a form: they hold the stored objects of the rows in view and in edit mode, and no new row until
 * it is saved.
 *
 * <p>
 * A buffer equals the object it edits, so the tests compare instances.
 * </p>
 */
@SuppressWarnings("javadoc")
public class TestRowSetTableSelection extends AbstractModelAccessTest {

	private static final String TABLE = "table";

	private static final String SELECTED = "selected";

	private static final String DISPLAYED = "displayed";

	/** The name of the items a {@link #selectableTable(String, String)} does not let select. */
	private static final String LOCKED = "locked";

	private DefaultViewContext _context;

	private ReactContext _reactContext;

	private DefaultViewChannel _selected;

	private DefaultViewChannel _displayed;

	private FormControl _form;

	private TLObject _x;

	private TLObject _y;

	@Override
	protected Person initialUser() {
		// Bypasses the model access rights: the tests are about the selection.
		return _root;
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_reactContext =
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
		_context = new DefaultViewContext(_reactContext);
		_selected = new DefaultViewChannel(SELECTED);
		_context.registerChannel(SELECTED, _selected);
		_displayed = new DefaultViewChannel(DISPLAYED);
		_context.registerChannel(DISPLAYED, _displayed);
		_form = new FormControl(_reactContext, _project, "no model", NoTokenHandling.INSTANCE);
		_context.setFormModel(_form);
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			_x = newItem("x");
			_y = newItem("y");
			tx.commit();
		}
	}

	@Override
	protected void tearDown() throws Exception {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			for (TLObject item : items()) {
				if (item.tValid() && item.tContainer() == null) {
					item.tDelete();
				}
			}
			tx.commit();
		}
		super.tearDown();
	}

	/**
	 * A row selected in view mode stays selected in edit mode and after a cancelled edit, and the
	 * channel holds its stored object throughout.
	 */
	public void testSelectedBeforeEditAndCancelled() throws Exception {
		RowSetTableControl table = table("SELECTED", "single");
		table.getTableControl().selectRow(_x);
		assertSame(_x, _selected.get());

		assertTrue(_form.enterEditMode());
		assertSame(_x, _selected.get());
		assertSelected(table, row(table, _x));

		row(table, _x).tUpdateByName(NAME, "x1");
		_form.executeCancel();
		assertSame(_x, _selected.get());
		assertSelected(table, _x);
	}

	/**
	 * A row selected in edit mode is on the channel as its stored object, before and after the save.
	 */
	public void testSelectedDuringEditAndSaved() throws Exception {
		RowSetTableControl table = table("SELECTED", "single");
		assertTrue(_form.enterEditMode());

		table.getTableControl().selectRow(row(table, _y));
		assertSame(_y, _selected.get());

		row(table, _y).tUpdateByName(NAME, "y1");
		_form.executeSave();
		assertSame(_y, _selected.get());
		assertEquals("y1", _y.tValueByName(NAME));
		assertSelected(table, _y);
	}

	/**
	 * A new row is selected in the table only; saving the form puts its stored object on the
	 * channel.
	 */
	public void testNewRowSaved() throws Exception {
		RowSetTableControl table = table("SELECTED", "single");
		assertTrue(_form.enterEditMode());
		table.getTableControl().selectRow(row(table, _x));

		TLObject added = table.addRow();
		assertNull(_selected.get());
		assertSelected(table, added);

		added.tUpdateByName(NAME, "added");
		_form.executeSave();
		TLObject stored = item("added");
		assertSame(stored, _selected.get());
		assertSelected(table, stored);
	}

	/**
	 * A new row discarded with the form leaves nothing selected.
	 */
	public void testNewRowCancelled() throws Exception {
		RowSetTableControl table = table("SELECTED", "single");
		assertTrue(_form.enterEditMode());
		TLObject added = table.addRow();
		assertSelected(table, added);

		_form.executeCancel();
		assertNull(_selected.get());
		assertSelected(table);
	}

	/**
	 * Of several selected rows, the channel names the stored ones; the new row joins them when it is
	 * saved.
	 */
	public void testNewRowAmongSeveral() throws Exception {
		RowSetTableControl table = table("ALL", "multi");
		assertTrue(_form.enterEditMode());
		TLObject added = table.addRow();
		table.getTableControl().selectRows(List.of(row(table, _x), added));
		assertSame(_x, _selected.get());
		assertSelected(table, row(table, _x), added);

		added.tUpdateByName(NAME, "added");
		_form.executeSave();
		TLObject stored = item("added");
		assertInstances((Set<?>) _selected.get(), _x, stored);
		assertSelected(table, _x, stored);
	}

	/**
	 * A selection another writer makes while a new row is edited is not replaced by the new row when
	 * the form is saved.
	 */
	public void testOtherSelectionKeptOnSave() throws Exception {
		RowSetTableControl table = table("ALL", "single");
		assertTrue(_form.enterEditMode());
		TLObject added = table.addRow();
		added.tUpdateByName(NAME, "added");
		_selected.set(_y);
		assertSelected(table, row(table, _y));

		_form.executeSave();
		assertSame(_y, _selected.get());
		assertSelected(table, _y);
	}

	/**
	 * While the form is edited, a stored object or a buffer written to the channel selects its row,
	 * and clearing the channel clears the selection.
	 */
	public void testChannelSelectsEditedRow() throws Exception {
		RowSetTableControl table = table("ALL", "single");
		assertTrue(_form.enterEditMode());

		_selected.set(_x);
		assertSelected(table, row(table, _x));
		_selected.set(null);
		assertSelected(table);
		_selected.set(new TLObjectOverlay(_y));
		assertSelected(table, row(table, _y));
	}

	/**
	 * The displayed rows are on their channel as the stored objects, in display order, in view and
	 * in edit mode; a new row joins them when it is saved.
	 */
	public void testDisplayedRows() throws Exception {
		RowSetTableControl table = table("ALL", "single");
		assertDisplayed(_x, _y);

		assertTrue(_form.enterEditMode());
		assertDisplayed(_x, _y);
		sortDescending(table);
		assertDisplayed(_y, _x);

		TLObject added = table.addRow();
		added.tUpdateByName(NAME, "z");
		assertEquals(3, table.getTableControl().getView().rowCount());
		sortDescending(table);
		assertDisplayed(_y, _x);

		_form.executeSave();
		sortDescending(table);
		assertDisplayed(item("z"), _y, _x);
	}

	/**
	 * A removed row leaves the displayed rows at once, and is back when the form is cancelled; a
	 * new row that is discarded never was among them.
	 */
	public void testDisplayedRowsCancelled() throws Exception {
		RowSetTableControl table = table("ALL", "single");
		assertTrue(_form.enterEditMode());
		table.addRow();
		table.removeRow(row(table, _x));
		assertDisplayed(_y);

		_form.executeCancel();
		assertDisplayed(_x, _y);
	}

	/**
	 * A removed selected row leaves the selection channel at once, and stays off it when the form is
	 * cancelled and the row is back.
	 */
	public void testSelectedRowRemovedAndCancelled() throws Exception {
		for (String policy : List.of("ALL", "SELECTED")) {
			RowSetTableControl table = table(policy, "single");
			assertTrue(_form.enterEditMode());
			table.getTableControl().selectRow(row(table, _x));
			assertSame(_x, _selected.get());

			table.removeRow(row(table, _x));
			assertNull(_selected.get());
			assertSelected(table);

			_form.executeCancel();
			assertNull(_selected.get());
			assertSelected(table);
			assertDisplayed(_x, _y);
		}
	}

	/**
	 * A removed selected row stays off the selection channel when the form is saved.
	 */
	public void testSelectedRowRemovedAndSaved() throws Exception {
		RowSetTableControl table = table("ALL", "single");
		assertTrue(_form.enterEditMode());
		table.getTableControl().selectRow(row(table, _x));

		table.removeRow(row(table, _x));
		assertNull(_selected.get());

		_form.executeSave();
		assertFalse(_x.tValid());
		assertNull(_selected.get());
		assertSelected(table);
		assertDisplayed(_y);
	}

	/**
	 * When one of several selected rows is removed, the channel names the other stored ones, and a
	 * new row stays selected; without any selected row left, there is nothing to remove.
	 */
	public void testOneOfSeveralRemoved() throws Exception {
		RowSetTableControl table = table("ALL", "multi");
		assertTrue(_form.enterEditMode());
		TLObject added = table.addRow();
		table.getTableControl().selectRows(List.of(row(table, _x), row(table, _y), added));
		assertInstances((Set<?>) _selected.get(), _x, _y);

		table.removeRow(row(table, _x));
		assertSame(_y, _selected.get());
		assertSelected(table, row(table, _y), added);

		table.removeRow(added);
		assertSame(_y, _selected.get());
		assertSelected(table, row(table, _y));

		assertTrue(table.getRemoveSelectedRowsCommand().isExecutable());
		table.getRemoveSelectedRowsCommand().executeCommand(_reactContext);
		assertNull(_selected.get());
		assertSelected(table);
		assertFalse(table.getRemoveSelectedRowsCommand().isExecutable());
	}

	/**
	 * Removing a row that is not selected leaves the selection alone.
	 */
	public void testUnselectedRowRemoved() throws Exception {
		RowSetTableControl table = table("ALL", "single");
		assertTrue(_form.enterEditMode());
		table.getTableControl().selectRow(row(table, _y));
		int[] notifications = { 0 };
		_selected.addListener((sender, oldValue, newValue) -> notifications[0]++);

		table.removeRow(row(table, _x));
		assertSame(_y, _selected.get());
		assertSelected(table, row(table, _y));
		assertEquals(0, notifications[0]);
	}

	/**
	 * A removed row the channel names while values are transferred leaves the channel at once; the
	 * rows selected for the transfer are not published.
	 */
	public void testSelectedRowRemovedDuringValueTransfer() throws Exception {
		RowSetTableControl table = table("ALL", "multi");
		assertTrue(_form.enterEditMode());
		table.getTableControl().selectRows(List.of(row(table, _x), row(table, _y)));
		table.getTransferValuesCommand().executeCommand(_reactContext);
		assertTrue(table.getTransferValuesCommand().isActive());

		table.removeRow(row(table, _x));
		assertSame(_y, _selected.get());

		table.getTransferValuesCommand().executeCommand(_reactContext);
		assertSame(_y, _selected.get());
		assertSelected(table, row(table, _y));
	}

	/**
	 * Without unsaved changes, a locked row is not selected, neither in view nor in edit mode, and
	 * its object is taken off the channel.
	 */
	public void testLockedRow() throws Exception {
		for (String policy : List.of("ALL", "SELECTED")) {
			RowSetTableControl table = selectableTable(policy, "multi");
			setName(_y, LOCKED);
			_selected.set(Set.of(_x, _y));
			assertSame(_x, _selected.get());
			assertSelected(table, _x);

			assertTrue(_form.enterEditMode());
			assertSelected(table, row(table, _x));
			_selected.set(Set.of(_x, _y));
			assertSame(_x, _selected.get());
			table.getTableControl().selectRow(row(table, _y));
			assertNull(_selected.get());
			assertSelected(table);
			_form.executeCancel();
			setName(_y, "y");
		}
	}

	/**
	 * A new row can be selected until it is saved, whatever the condition says; then it is locked.
	 */
	public void testNewRowSelectableUntilSaved() throws Exception {
		for (String policy : List.of("ALL", "SELECTED")) {
			for (String name : List.of(LOCKED, "added-" + policy)) {
				RowSetTableControl table = selectableTable(policy, "single");
				assertTrue(_form.enterEditMode());
				TLObject added = table.addRow();
				assertSelected(table, added);
				interaction(() -> added.tUpdateByName(NAME, name));
				assertSelected(table, added);
				table.getTableControl().selectRow(row(table, _x));
				table.getTableControl().selectRow(added);
				assertSelected(table, added);

				_form.executeSave();
				TLObject stored = item(name);
				if (name.equals(LOCKED)) {
					assertNull(_selected.get());
					assertSelected(table);
					table.getTableControl().selectRow(stored);
					assertSelected(table);
				} else {
					assertSame(stored, _selected.get());
					assertSelected(table, stored);
				}
				_selected.set(null);
			}
		}
	}

	/**
	 * Where all rows are edited, an edited value locking the selected row takes it out of the
	 * selection and off the channel, and unlocking it lets it be selected again.
	 */
	public void testEditedValueLocksRow() throws Exception {
		RowSetTableControl table = selectableTable("ALL", "multi");
		assertTrue(_form.enterEditMode());
		table.getTableControl().selectRows(List.of(row(table, _x), row(table, _y)));
		assertTrue(table.getRemoveSelectedRowsCommand().isExecutable());

		interaction(() -> row(table, _x).tUpdateByName(NAME, LOCKED));
		assertSame(_y, _selected.get());
		assertSelected(table, row(table, _y));

		interaction(() -> row(table, _y).tUpdateByName(NAME, LOCKED));
		assertNull(_selected.get());
		assertSelected(table);
		assertFalse("Nothing is selected.", table.getRemoveSelectedRowsCommand().isExecutable());

		interaction(() -> row(table, _x).tUpdateByName(NAME, "x1"));
		table.getTableControl().selectRow(row(table, _x));
		assertSame(_x, _selected.get());
	}

	/**
	 * Where only the selected row is edited, a row with unsaved changes stays selected, so that its
	 * edit can be completed; it is locked once it is saved.
	 */
	public void testRowWithUnsavedChangesStaysSelected() throws Exception {
		RowSetTableControl table = selectableTable("SELECTED", "single");
		assertTrue(_form.enterEditMode());
		table.getTableControl().selectRow(row(table, _x));

		interaction(() -> row(table, _x).tUpdateByName(NAME, LOCKED));
		assertSame(_x, _selected.get());
		assertSelected(table, row(table, _x));

		_form.executeSave();
		assertNull(_selected.get());
		assertSelected(table);
	}

	/**
	 * A row locked while values are transferred is no target of the transfer, leaves the channel at
	 * once and is not selected again afterwards.
	 */
	public void testRowLockedDuringValueTransfer() throws Exception {
		RowSetTableControl table = selectableTable("ALL", "multi");
		assertTrue(_form.enterEditMode());
		table.getTableControl().selectRows(List.of(row(table, _x), row(table, _y)));
		table.getTransferValuesCommand().executeCommand(_reactContext);

		interaction(() -> row(table, _x).tUpdateByName(NAME, LOCKED));
		assertSame(_y, _selected.get());
		assertSelected(table, row(table, _y));

		table.getTransferValuesCommand().executeCommand(_reactContext);
		assertSame(_y, _selected.get());
		assertSelected(table, row(table, _y));
	}

	/**
	 * A copied row is selected, although its values lock it, until it is saved.
	 */
	public void testCopySelectableUntilSaved() throws Exception {
		for (String policy : List.of("ALL", "SELECTED")) {
			setName(_y, LOCKED);
			RowSetTableControl table = selectableTable(policy, "single");
			assertTrue(_form.enterEditMode());
			TLObject copy = table.copyRow(row(table, _y));
			assertNotNull(copy);
			assertSelected(table, copy);

			_form.executeSave();
			assertNull(_selected.get());
			assertSelected(table);
		}
	}

	/**
	 * A change of an input the condition reads locks the selected row in view and in edit mode, and
	 * unlocks another one; the activation button of the rows follows.
	 */
	public void testInputLocksRow() throws Exception {
		DefaultViewChannel locked = new DefaultViewChannel(LOCKED);
		_context.registerChannel(LOCKED, locked);
		for (String policy : List.of("ALL", "SELECTED")) {
			for (boolean edit : new boolean[] { false, true }) {
				locked.set(null);
				_selected.set(null);
				RowSetTableControl table = table(policy, "multi",
					"<inputs><input channel='" + LOCKED + "'/></inputs>"
						+ "<selectable>$row.get(`" + qualified(ITEM) + "#" + NAME + "`) != $" + LOCKED + "</selectable>"
						+ "<on-activate class='" + GenericViewCommand.class.getName() + "'/>");
				table.attach();
				try {
					if (edit) {
						assertTrue(_form.enterEditMode());
					}
					TableViewControl<TLObject> control = table.getTableControl();
					control.selectRows(control.getView().allRows().stream().map(Row::key).toList());
					assertEquals(Set.of(_x, _y), _selected.get());
					assertTrue(offersActivation(control, "x"));

					interaction(() -> locked.set("x"));
					assertSame(_y, _selected.get());
					assertEquals(1, control.getSelectedKeys().size());
					assertFalse(offersActivation(control, "x"));
					assertTrue(offersActivation(control, "y"));

					interaction(() -> locked.set("y"));
					assertNull(_selected.get());
					assertEquals(Set.of(), control.getSelectedKeys());
					assertTrue(offersActivation(control, "x"));
					assertFalse(offersActivation(control, "y"));
					if (edit) {
						_form.executeCancel();
					}
				} finally {
					table.detach();
				}
			}
		}
	}

	/**
	 * The class and the color role of the rows follow the inputs they read, in view and in edit
	 * mode, without a cell being built again. An input leaving their results as they are changes
	 * nothing.
	 */
	public void testInputStylesRows() throws Exception {
		DefaultViewChannel marked = new DefaultViewChannel("marked");
		_context.registerChannel("marked", marked);
		String name = "$row.get(`" + qualified(ITEM) + "#" + NAME + "`)";
		Map<String, String> functions = Map.of(
			"cssClass", "<row-class>if(" + name + " == $marked, 'my-marked', null)</row-class>",
			"colorRole", "<row-role>if(" + name + " == $marked, 'warning', null)</row-role>");
		for (Map.Entry<String, String> function : functions.entrySet()) {
			for (String policy : List.of("ALL", "SELECTED")) {
				for (boolean edit : new boolean[] { false, true }) {
					marked.set(null);
					RowSetTableControl table = table(policy, "multi",
						"<inputs><input channel='marked'/></inputs>" + function.getValue());
					table.attach();
					try {
						if (edit) {
							assertTrue(_form.enterEditMode());
						}
						TableViewControl<TLObject> control = table.getTableControl();
						Object cells = rowState(control, "x").get("cells");
						assertNull(rowState(control, "x").get(function.getKey()));

						interaction(() -> marked.set("x"));
						String context = function.getKey() + ", " + policy + ", edit=" + edit;
						assertNotNull(context, rowState(control, "x").get(function.getKey()));
						assertNull(context, rowState(control, "y").get(function.getKey()));
						assertSame("The table stays.", control, table.getTableControl());
						assertEquals("The cells stay.", cells, rowState(control, "x").get("cells"));

						interaction(() -> marked.set("nothing"));
						assertNull(context, rowState(control, "x").get(function.getKey()));
						if (edit) {
							_form.executeCancel();
						}
					} finally {
						table.detach();
					}
				}
			}
		}
	}

	/**
	 * What the client receives of the row of the item with the given name.
	 *
	 * @implNote The keys of the state are private to the {@link TableViewControl}.
	 */
	private static Map<?, ?> rowState(TableViewControl<TLObject> control, String name) throws Exception {
		List<Row<TLObject>> rows = control.getView().rows(0, control.getView().rowCount());
		int index = 0;
		while (!name.equals(rows.get(index).data().tValueByName(NAME))) {
			index++;
		}
		Map<?, ?> state = (Map<?, ?>) JSON.fromString(control.stateAsJSON());
		return (Map<?, ?>) ((List<?>) state.get("rows")).get(index);
	}

	/** Whether the row of the item with the given name has a button in the last column. */
	private static boolean offersActivation(TableViewControl<TLObject> control, String name) throws Exception {
		Map<?, ?> cells = (Map<?, ?>) rowState(control, name).get("cells");
		String column = control.getView().columns().get(control.getView().columns().size() - 1).name();
		Map<?, ?> cell = (Map<?, ?>) cells.get(column);
		return "TLButton".equals(cell.get(ChildControl.MODULE__PROP));
	}

	private static void interaction(Runnable change) {
		DeliveryScope.enter();
		try {
			change.run();
		} finally {
			DeliveryScope.exit();
		}
	}

	private void setName(TLObject item, String name) {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			item.tUpdateByName(NAME, name);
			tx.commit();
		}
	}

	private static void sortDescending(RowSetTableControl table) {
		table.getTableControl().getView().sort(new SortSpec(List.of(new SortColumn(NAME, false))));
	}

	/** Asserts that exactly the given objects are on the channel of the displayed rows: these instances. */
	private void assertDisplayed(TLObject... rows) {
		List<?> displayed = (List<?>) _displayed.get();
		assertEquals(List.of(rows), displayed);
		for (int n = 0; n < rows.length; n++) {
			assertSame(rows[n], displayed.get(n));
		}
	}

	private static TLObject row(RowSetTableControl table, TLObject stored) {
		TLObject result = table.session().findRow(stored);
		assertNotNull(result);
		return result;
	}

	private static void assertSelected(RowSetTableControl table, TLObject... rows) {
		TableViewControl<TLObject> control = table.getTableControl();
		assertInstances(control.getSelectedKeys(), rows);
	}

	private static void assertInstances(Set<?> actual, TLObject... expected) {
		assertEquals(expected.length, actual.size());
		for (TLObject object : expected) {
			assertTrue("Missing: " + object, actual.stream().anyMatch(element -> element == object));
		}
	}

	private static List<TLObject> items() {
		return new ArrayList<>(MetaElementUtil.getAllInstancesOf(type(ITEM), TLObject.class));
	}

	private static TLObject item(String name) {
		return items().stream().filter(item -> name.equals(item.tValueByName(NAME))).findFirst().orElseThrow();
	}

	private static TLObject newItem(String name) {
		TLObject result = DynamicModelService.getFactoryFor(MODULE).createObject(type(ITEM));
		result.tUpdateByName(NAME, name);
		return result;
	}

	/** A table over all items in the {@link #_form}, creating items. */
	private RowSetTableControl table(String rowEdit, String selectionMode) throws ConfigurationException {
		return table(rowEdit, selectionMode, "");
	}

	/** A {@link #table(String, String)} whose items named {@link #LOCKED} cannot be selected. */
	private RowSetTableControl selectableTable(String rowEdit, String selectionMode) throws ConfigurationException {
		return table(rowEdit, selectionMode,
			"<selectable>$row.get(`" + qualified(ITEM) + "#" + NAME + "`) != '" + LOCKED + "'</selectable>");
	}

	private RowSetTableControl table(String rowEdit, String selectionMode, String elements)
			throws ConfigurationException {
		String xml = "<" + TABLE + " rows='all(`" + qualified(ITEM) + "`)' types='" + qualified(ITEM) + "'"
			+ " create-type='" + qualified(ITEM) + "' on-remove='DELETE' row-edit='" + rowEdit + "'"
			+ " selection='" + SELECTED + "' displayed-rows='" + DISPLAYED + "'"
			+ " selection-mode='" + selectionMode + "'>" + elements
			+ "<columns><column attribute='" + NAME + "'/></columns></" + TABLE + ">";
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestRowSetTableSelection.class);
		ConfigurationReader reader = new ConfigurationReader(context,
			Collections.singletonMap(TABLE, TypedConfiguration.getConfigurationDescriptor(TableElement.Config.class)));
		reader.setSource(CharacterContents.newContent(xml));
		TableElement element = (TableElement) context.getInstance((PolymorphicConfiguration<?>) reader.read());
		context.checkErrors();
		return (RowSetTableControl) element.createControl(_context);
	}

	/**
	 * The test suite, starting the services building the columns of a table and their cells.
	 */
	public static Test suite() {
		return suiteWith(TestRowSetTableSelection.class, ThemeFactory.Module.INSTANCE,
			ResourcesModule.Module.INSTANCE, FieldControlService.Module.INSTANCE,
			ColumnProviderService.Module.INSTANCE, LabelProviderService.Module.INSTANCE,
			SearchBuilder.Module.INSTANCE);
	}

}
