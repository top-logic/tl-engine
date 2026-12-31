/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.element;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.layout.react.control.CommandFailures;
import test.com.top_logic.layout.view.command.ArgumentsProbe;
import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.base.locking.LockService;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.json.JSON;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.button.ReactButtonControl;
import com.top_logic.layout.react.control.form.ReactCompactFieldControl;
import com.top_logic.layout.react.control.form.ReactCompactFieldControl.EditorSession;
import com.top_logic.layout.react.control.table.CellContentReactAdapter;
import com.top_logic.layout.react.control.table.CellControlFactory;
import com.top_logic.layout.react.control.table.MoveRowArguments;
import com.top_logic.layout.react.control.table.SelectRowArguments;
import com.top_logic.layout.react.control.table.TableViewControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.command.GenericViewCommand;
import com.top_logic.layout.view.element.AttributeTableElement;
import com.top_logic.layout.view.element.FormElement;
import com.top_logic.layout.view.form.CompositionEditing;
import com.top_logic.layout.view.form.DialogCellModel;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.form.FormControl;
import com.top_logic.layout.view.form.RowSetEditSession;
import com.top_logic.layout.view.form.RowSetTableControl;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.annotate.ui.TLRowObject;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.table.CellContent;
import com.top_logic.table.ColumnOption;
import com.top_logic.table.ColumnView;
import com.top_logic.table.Row;
import com.top_logic.table.SelectionMode;
import com.top_logic.table.TableView;

/**
 * Tests the row commands of an <code>&lt;attribute-table&gt;</code> - adding, removing, reordering
 * and copying a row - and their {@link TLRowObject} switches.
 *
 * <p>
 * The test model <code>TestViewRowCommands</code> has a <code>Plan</code> with compositions of
 * <code>Trip</code>s: <code>trips</code> (ordered), <code>tripSet</code> (unordered),
 * <code>mainTrip</code> (single-valued), and one ordered composition per switch of
 * {@link TLRowObject} turned off (<code>noCreate</code>, <code>noDelete</code>, <code>noSort</code>,
 * <code>noCopy</code>, and <code>noActions</code> without copy and delete). The plain reference
 * <code>favorites</code> points to trips. A trip has a mandatory <code>name</code>, a <code>note</code>, a
 * composition of <code>stops</code> and a reference to <code>travelers</code>.
 * </p>
 */
public class TestAttributeTableRowCommands extends AbstractModelAccessTest {

	private static final String MODULE_NAME = "TestViewRowCommands";

	private static final String PLAN = "Plan";

	private static final String TRIP = "Trip";

	private static final String STOP = "Stop";

	private static final String TRAVELER = "Traveler";

	private static final String TRIPS = "trips";

	private static final String TRIP_SET = "tripSet";

	private static final String MAIN_TRIP = "mainTrip";

	private static final String NO_CREATE = "noCreate";

	private static final String NO_DELETE = "noDelete";

	private static final String NO_SORT = "noSort";

	private static final String NO_COPY = "noCopy";

	private static final String NO_ACTIONS = "noActions";

	private static final String FAVORITES = "favorites";

	private static final String NOTE = "note";

	private static final String STOPS = "stops";

	private static final String TRAVELERS = "travelers";

	private static final String FORM = "form";

	private static final String INPUT = "item";

	/** The state of the table saying whether it offers the column selection. */
	private static final String COLUMN_SELECT = "columnSelect";

	/** The state of the table holding its columns. */
	private static final String COLUMNS = "columns";

	/** The state of a column saying whether it is pinned to the end of the table. */
	private static final String PINNED_END = "pinnedEnd";

	private DefaultViewChannel _input;

	private ViewContext _context;

	private List<ReactControl> _controls;

	private TLObject _plan;

	private TLObject _traveler;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_input = new DefaultViewChannel(INPUT);
		_context = new DefaultViewContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")));
		_context.registerChannel(INPUT, _input);
		_controls = new ArrayList<>();

		_plan = newObject(qualifiedType(PLAN), "plan");
		_traveler = newObject(qualifiedType(TRAVELER), "traveler");
		try (Transaction tx = kb().beginTransaction()) {
			for (String composition : List.of(TRIPS, TRIP_SET, NO_CREATE, NO_DELETE, NO_SORT, NO_COPY, NO_ACTIONS)) {
				_plan.tUpdateByName(composition, List.of(trip("a"), trip("b")));
			}
			_plan.tUpdateByName(MAIN_TRIP, trip("main"));
			List<?> trips = SearchExpression.asList(_plan.tValueByName(TRIPS));
			_plan.tUpdateByName(FAVORITES, trips);
			tx.commit();
		}
		_input.set(_plan);
	}

	/** A new trip of the given name, with one stop and the traveler. */
	private TLObject trip(String name) {
		TLObject trip = create(TRIP, _plan);
		trip.tUpdateByName(NAME, name);
		TLObject stop = create(STOP, trip);
		stop.tUpdateByName(NAME, name + "-stop");
		trip.tUpdateByName(STOPS, List.of(stop));
		trip.tUpdateByName(TRAVELERS, List.of(_traveler));
		return trip;
	}

	private TLObject create(String type, TLObject container) {
		TLClass tlType = (TLClass) TLModelUtil.findType(model(), qualifiedType(type));
		return DynamicModelService.getFactoryFor(MODULE_NAME).createObject(tlType, container);
	}

	@Override
	protected void tearDown() throws Exception {
		for (ReactControl control : _controls) {
			control.cleanupTree();
		}
		_controls = null;
		_context = null;
		_input = null;
		_plan = null;
		_traveler = null;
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

	// -- TLRowObject switches --

	/**
	 * Without the annotation, a composition offers to add, remove, reorder and copy rows.
	 */
	public void testAllCommandsWithoutAnnotation() throws Exception {
		RowSetTableControl table = edit(TRIPS);

		assertCommands(table, true, true, true, true);
	}

	/**
	 * With <code>creatable="false"</code>, no row is added; the other commands remain.
	 */
	public void testNotCreatable() throws Exception {
		RowSetTableControl table = edit(NO_CREATE);

		assertCommands(table, false, true, true, true);
		assertNull("No row is added through the session either.", table.session().addRow(null));
	}

	/**
	 * With <code>deletable="false"</code>, no row is removed, neither by the column nor by the
	 * command removing the selected rows; the other commands remain.
	 */
	public void testNotDeletable() throws Exception {
		RowSetTableControl table = edit(NO_DELETE);

		assertCommands(table, true, false, true, true);
	}

	/**
	 * With <code>sortable="false"</code>, the rows are neither dragged nor moved by the keyboard;
	 * the other commands remain.
	 */
	public void testNotSortable() throws Exception {
		RowSetTableControl table = edit(NO_SORT);
		assertCommands(table, true, true, false, true);

		TableViewControl<TLObject> control = table.getTableControl();
		control.attach();
		control.executeClientCommand(TableViewControl.CMD_SELECT, Map.of(
			SelectRowArguments.ROW_ID, control.rowIdAt(1),
			SelectRowArguments.CTRL_KEY, Boolean.FALSE,
			SelectRowArguments.SHIFT_KEY, Boolean.FALSE));
		assertNotNull("The keyboard does not move the row.",
			CommandFailures.outcome(() -> control.executeClientCommand(TableViewControl.CMD_MOVE_ROW,
				Map.of(MoveRowArguments.DIRECTION, MoveRowArguments.UP))));
		assertEquals(List.of("a", "b"), names(table.session().currentRows()));
		assertFalse(table.session().moveRows(List.of(table.session().currentRows().get(1)),
			table.session().currentRows().get(0)));
	}

	/**
	 * With <code>copyable="false"</code>, no row is copied; the other commands remain.
	 */
	public void testNotCopyable() throws Exception {
		RowSetTableControl table = edit(NO_COPY);

		assertCommands(table, true, true, true, false);
		assertNull(table.copyRow(table.session().currentRows().get(0)));
	}

	/**
	 * The table of a plain reference chooses, removes and reorders its rows, and copies none.
	 */
	public void testReferenceWithoutAnnotation() throws Exception {
		RowSetTableControl table = edit(FAVORITES);

		assertTrue(table.offersRowChoice());
		assertTrue(hasColumn(table, RowSetTableControl.COLUMN_DELETE));
		assertTrue(table.getTableControl().isDragEnabled());
		assertFalse(table.offersRowCopy());
		assertFalse(hasColumn(table, RowSetTableControl.COLUMN_COPY));
	}

	/**
	 * Without an action column at its end, the edited table still offers the column selection,
	 * with the attributes of the rows it does not display.
	 */
	public void testColumnSelectionWithoutActionColumn() throws Exception {
		FormControl form = display(NO_ACTIONS, "<column attribute='" + NAME + "'/>");
		assertTrue(form.enterEditMode());
		RowSetTableControl table = find(form, RowSetTableControl.class);
		assertFalse(hasColumn(table, RowSetTableControl.COLUMN_DELETE));
		assertFalse(hasColumn(table, RowSetTableControl.COLUMN_COPY));

		Map<?, ?> state = (Map<?, ?>) JSON.fromString(table.getTableControl().stateAsJSON());
		assertEquals(Boolean.TRUE, state.get(COLUMN_SELECT));
		List<?> columns = (List<?>) state.get(COLUMNS);
		Map<?, ?> last = (Map<?, ?>) columns.get(columns.size() - 1);
		assertNotSame("The column selection is offered beside the table, not in the heading of an action column.",
			Boolean.TRUE, last.get(PINNED_END));

		List<String> offered = new ArrayList<>();
		for (ColumnOption option : table.getTableControl().getView().columnOptions()) {
			if (!option.visible()) {
				offered.add(option.name());
			}
		}
		assertTrue(offered.contains(NOTE));
	}

	private void assertCommands(RowSetTableControl table, boolean add, boolean remove, boolean reorder,
			boolean copy) {
		assertEquals("Add", add, table.getAddRowCommand().isVisible());
		assertEquals("Remove", remove, hasColumn(table, RowSetTableControl.COLUMN_DELETE));
		assertEquals("Remove selected", remove, table.offersSelectedRowsRemoval());
		assertEquals("Reorder", reorder, table.getTableControl().isDragEnabled());
		assertEquals("Reorder", reorder, table.session().offersReorder());
		assertEquals("Copy", copy, hasColumn(table, RowSetTableControl.COLUMN_COPY));
		assertEquals("Copy", copy, table.session().offersCopy(table.session().currentRows().get(0)));
	}

	// -- Commands on the values of cells --

	/**
	 * The values of a column with a command run it with the object of their row, also while the rows
	 * are edited; only a cell showing an input has no button.
	 */
	public void testCellCommands() throws Exception {
		ArgumentsProbe.reset();
		String command = "<on-activate class='" + GenericViewCommand.class.getName() + "'><action class='"
			+ ArgumentsProbe.class.getName() + "'/></on-activate>";
		FormControl form = display(TRIPS, "<column attribute='" + NAME + "'>" + command + "</column>"
			+ "<computed-column name='fixed' type='tl.core:String'><value>\"v\"</value>" + command
			+ "</computed-column>");
		RowSetTableControl table = find(form, RowSetTableControl.class);
		assertTrue(cellControl(table, NAME) instanceof ReactButtonControl);

		assertTrue(form.enterEditMode());
		table = find(form, RowSetTableControl.class);
		assertFalse("The edited cell shows its input.", cellControl(table, NAME) instanceof ReactButtonControl);
		ReactControl button = cellControl(table, "fixed");
		assertTrue(button instanceof ReactButtonControl);

		button.executeClientCommand(ReactButtonControl.CMD_CLICK, Map.of());
		assertEquals(1, ArgumentsProbe.SEEN.size());
		assertEquals("v", ArgumentsProbe.SEEN.get(0).value());
		assertSame("The command sees the edited row.", table.session().currentRows().get(0),
			ArgumentsProbe.SEEN.get(0).get("row"));
		assertTrue("The press selects nothing.", table.getTableControl().getSelectedKeys().isEmpty());
		ArgumentsProbe.reset();
	}

	/** The control in the first row of the given column. */
	private ReactControl cellControl(RowSetTableControl table, String column) {
		TableView<TLObject> view = table.getTableControl().getView();
		return CellContentReactAdapter.toControl(_context, view.cell(view.allRows().get(0), column));
	}

	// -- Copying a row --

	/**
	 * The copy holds the stored and the entered values of the row; a part of the row is copied as
	 * an object of its own, a reference points to the same object. After saving, both rows exist.
	 */
	public void testCopyCarriesValuesAndIsSaved() throws Exception {
		FormControl form = display(TRIPS);
		assertTrue(form.enterEditMode());
		RowSetTableControl table = find(form, RowSetTableControl.class);
		RowSetEditSession session = table.session();
		TLObject source = session.currentRows().get(0);
		TLObject sourceStop = single(source.tValueByName(STOPS));
		source.tUpdateByName(NOTE, "entered");

		TLObject copy = table.copyRow(source);

		assertNotNull(copy);
		assertEquals("The copy stands directly after its source.", 1, session.currentRows().indexOf(copy));
		assertEquals("a", copy.tValueByName(NAME));
		assertEquals("entered", copy.tValueByName(NOTE));
		TLObject copiedStop = single(copy.tValueByName(STOPS));
		assertNotSame(sourceStop, copiedStop);
		assertEquals("a-stop", copiedStop.tValueByName(NAME));
		assertEquals(List.of(_traveler), SearchExpression.asList(copy.tValueByName(TRAVELERS)));

		form.executeSave();
		List<TLObject> trips = stored(TRIPS);
		assertEquals(List.of("a", "a", "b"), names(trips));
		assertEquals("entered", trips.get(0).tValueByName(NOTE));
		assertEquals("entered", trips.get(1).tValueByName(NOTE));
		TLObject storedStop = single(trips.get(1).tValueByName(STOPS));
		assertNotSame(single(trips.get(0).tValueByName(STOPS)), storedStop);
		assertEquals("a-stop", storedStop.tValueByName(NAME));
		assertSame(trips.get(1), storedStop.tContainer());
		assertEquals(List.of(_traveler), SearchExpression.asList(trips.get(1).tValueByName(TRAVELERS)));
	}

	/**
	 * The copy of a row holds no object that was deleted elsewhere, neither a part of the row nor
	 * an object it refers to, although the values entered in the row still name it.
	 */
	public void testCopyWithoutDeletedObjects() throws Exception {
		FormControl form = display(TRIPS);
		assertTrue(form.enterEditMode());
		RowSetTableControl table = find(form, RowSetTableControl.class);
		TLObject source = table.session().currentRows().get(0);
		TLObject stop = single(source.tValueByName(STOPS));
		TLObject deletedStop;
		TLObject deletedTraveler = newObject(qualifiedType(TRAVELER), "deleted");
		try (Transaction tx = kb().beginTransaction()) {
			deletedStop = create(STOP, _plan);
			deletedStop.tUpdateByName(NAME, "deleted");
			tx.commit();
		}
		source.tUpdateByName(STOPS, List.of(deletedStop, stop));
		source.tUpdateByName(TRAVELERS, List.of(deletedTraveler, _traveler));
		delete(deletedStop);
		delete(deletedTraveler);

		TLObject copy = table.copyRow(source);

		assertNotNull(copy);
		assertEquals("a-stop", single(copy.tValueByName(STOPS)).tValueByName(NAME));
		assertEquals(List.of(_traveler), SearchExpression.asList(copy.tValueByName(TRAVELERS)));
	}

	/**
	 * Cancelling the edit drops the copy.
	 */
	public void testCopyCancelled() throws Exception {
		FormControl form = display(TRIPS);
		assertTrue(form.enterEditMode());
		RowSetTableControl table = find(form, RowSetTableControl.class);
		assertNotNull(table.copyRow(table.session().currentRows().get(0)));
		assertEquals(3, table.session().currentRows().size());

		form.executeCancel();
		assertEquals(List.of("a", "b"), names(stored(TRIPS)));
	}

	/**
	 * Removing a copy again leaves the row after it as it is: it can still be edited, its errors are
	 * reported, and a change of it is saved.
	 */
	public void testCopyRemoved() throws Exception {
		FormControl form = display(TRIPS);
		assertTrue(form.enterEditMode());
		RowSetTableControl table = find(form, RowSetTableControl.class);
		RowSetEditSession session = table.session();
		TLObject copy = table.copyRow(session.currentRows().get(0));
		assertNotNull(session.findRowModel(copy));

		table.removeRow(copy);

		TLObject last = session.currentRows().get(1);
		assertNull(session.findRowModel(copy));
		assertNotNull("The row is still edited.", session.findRowModel(last));
		last.tUpdateByName(NAME, null);
		assertFalse(session.checkValid());
		last.tUpdateByName(NAME, "changed");
		assertTrue(session.checkValid());
		form.executeSave();
		assertEquals(List.of("a", "changed"), names(stored(TRIPS)));
	}

	/**
	 * In an unordered composition, the copy is added at the end.
	 */
	public void testCopyAppendedToUnorderedRows() throws Exception {
		RowSetTableControl table = edit(TRIP_SET);
		List<TLObject> rows = table.session().currentRows();
		TLObject first = rows.get(0);

		TLObject copy = table.copyRow(first);

		assertEquals(rows.size(), table.session().currentRows().indexOf(copy));
		assertEquals(first.tValueByName(NAME), copy.tValueByName(NAME));
	}

	/**
	 * A single-valued composition offers no copy of its value.
	 */
	public void testSingleValuedOffersNoCopy() throws Exception {
		RowSetTableControl table = edit(MAIN_TRIP);

		assertFalse(table.offersRowCopy());
		assertFalse(hasColumn(table, RowSetTableControl.COLUMN_COPY));
		assertNull(table.copyRow(table.session().currentRows().get(0)));
	}

	/**
	 * A new row that is not saved yet is copied as well.
	 */
	public void testCopyNewRow() throws Exception {
		FormControl form = display(TRIPS);
		assertTrue(form.enterEditMode());
		RowSetTableControl table = find(form, RowSetTableControl.class);
		TLObject added = table.addRow();
		added.tUpdateByName(NAME, "new");

		TLObject copy = table.copyRow(added);

		assertNotNull(copy);
		assertEquals("new", copy.tValueByName(NAME));
		form.executeSave();
		assertEquals(List.of("a", "b", "new", "new"), names(stored(TRIPS)));
	}

	/**
	 * A copy missing a mandatory value is reported like any new row.
	 */
	public void testCopyMandatoryChecked() throws Exception {
		RowSetTableControl table = edit(TRIPS);
		RowSetEditSession session = table.session();
		TLObject source = session.currentRows().get(0);
		source.tUpdateByName(NAME, null);
		TLObject copy = table.copyRow(source);
		source.tUpdateByName(NAME, "a");

		assertFalse("The mandatory name of the copy is checked.", session.checkValid());
		copy.tUpdateByName(NAME, "copy");
		assertTrue(session.checkValid());
	}

	/**
	 * A part of a copy edited in the dialog of its composition keeps the change: reopened, the
	 * dialog shows it, and the save stores it, while the part of the source keeps its value.
	 */
	public void testPartOfCopyEditedInDialog() throws Exception {
		FormControl form = display(TRIPS, "<column attribute='" + NAME + "'/><column attribute='" + STOPS + "'/>");
		assertTrue(form.enterEditMode());
		RowSetTableControl table = find(form, RowSetTableControl.class);
		TLObject copy = table.copyRow(table.session().currentRows().get(0));

		editFirstPart(table, copy, "changed");

		assertEquals("Reopened, the dialog shows the change.", List.of("changed"), partNames(table, copy));
		form.executeSave();
		List<TLObject> trips = stored(TRIPS);
		assertEquals("a-stop", single(trips.get(0).tValueByName(STOPS)).tValueByName(NAME));
		assertEquals("changed", single(trips.get(1).tValueByName(STOPS)).tValueByName(NAME));
	}

	/**
	 * A part added to a new row and edited in a second opening of the dialog keeps the change.
	 */
	public void testPartOfNewRowEditedInDialog() throws Exception {
		FormControl form = display(TRIPS, "<column attribute='" + NAME + "'/><column attribute='" + STOPS + "'/>");
		assertTrue(form.enterEditMode());
		RowSetTableControl table = find(form, RowSetTableControl.class);
		TLObject added = table.addRow();
		added.tUpdateByName(NAME, "new");
		EditorSession adding = openParts(table, added);
		partsOf(adding).session().addRow(stop -> stop.tUpdateByName(NAME, "first"));
		assertTrue(adding.apply());

		editFirstPart(table, added, "changed");

		assertEquals(List.of("changed"), partNames(table, added));
		form.executeSave();
		assertEquals("changed", single(stored(TRIPS).get(2).tValueByName(STOPS)).tValueByName(NAME));
	}

	/** Changes the name of the first part of the given row in the dialog of its composition. */
	private void editFirstPart(RowSetTableControl table, TLObject row, String name) {
		EditorSession editing = openParts(table, row);
		partsOf(editing).session().currentRows().get(0).tUpdateByName(NAME, name);
		assertTrue(editing.apply());
	}

	/** The names of the parts of the given row, as the dialog of its composition shows them. */
	private List<String> partNames(RowSetTableControl table, TLObject row) {
		EditorSession viewing = openParts(table, row);
		List<String> result = names(partsOf(viewing).session().currentRows());
		viewing.revert();
		return result;
	}

	/** Opens the dialog of the stops of the given row, as the button of its cell does. */
	private EditorSession openParts(RowSetTableControl table, TLObject row) {
		TableView<TLObject> view = table.getTableControl().getView();
		for (Row<TLObject> candidate : view.rows(0, view.rowCount())) {
			if (candidate.data() == row) {
				CellContent cell = view.cell(candidate, STOPS);
				ReactControl control = ((CellControlFactory) ((CellContent.Raw) cell).payload()).create(_context);
				_controls.add(control);
				FieldModel model = find(control, ReactCompactFieldControl.class).getFieldModel();
				EditorSession result = new CompositionEditing((DialogCellModel) model).open(model, true);
				_controls.add(result.createEditor(_context, () -> {
					// No dialog to close.
				}));
				return result;
			}
		}
		throw new AssertionError("No row " + row);
	}

	/** The table of the parts in the given dialog. */
	private RowSetTableControl partsOf(EditorSession editing) {
		return find(_controls.get(_controls.size() - 1), RowSetTableControl.class);
	}

	// -- Helpers --

	private List<TLObject> stored(String composition) {
		List<TLObject> result = new ArrayList<>();
		for (Object trip : SearchExpression.asList(_plan.tValueByName(composition))) {
			result.add((TLObject) trip);
		}
		return result;
	}

	private static List<String> names(List<? extends TLObject> objects) {
		List<String> result = new ArrayList<>();
		for (TLObject object : objects) {
			result.add((String) object.tValueByName(NAME));
		}
		return result;
	}

	private static TLObject single(Object value) {
		List<?> list = SearchExpression.asList(value);
		assertEquals(1, list.size());
		return (TLObject) list.get(0);
	}

	private static boolean hasColumn(RowSetTableControl table, String name) {
		for (ColumnView column : table.getTableControl().getView().columns()) {
			if (column.name().equals(name)) {
				return true;
			}
		}
		return false;
	}

	/** The table of the given attribute of the plan, in edit mode, selecting several rows. */
	private RowSetTableControl edit(String attribute) throws ConfigurationException {
		FormControl form = display(attribute);
		find(form, RowSetTableControl.class).setSelectionMode(SelectionMode.MULTI);
		assertTrue(form.enterEditMode());
		return find(form, RowSetTableControl.class);
	}

	private FormControl display(String attribute) throws ConfigurationException {
		return display(attribute, null);
	}

	/** A form with the table of the given attribute of the plan, declaring the given columns. */
	private FormControl display(String attribute, String columns) throws ConfigurationException {
		String start = "<" + AttributeTableElement.Config.TAG_NAME + " " + AttributeTableElement.Config.ATTRIBUTE
			+ "='" + attribute + "'";
		String table = columns == null ? start + "/>"
			: start + "><" + AttributeTableElement.Config.COLUMNS + ">" + columns + "</"
				+ AttributeTableElement.Config.COLUMNS + "></" + AttributeTableElement.Config.TAG_NAME + ">";
		String xml = "<" + FORM + " input='" + INPUT + "'>" + table + "</" + FORM + ">";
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
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestAttributeTableRowCommands.class);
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
		return suiteWith(TestAttributeTableRowCommands.class, TypeIndex.Module.INSTANCE,
			ThemeFactory.Module.INSTANCE, ResourcesModule.Module.INSTANCE, FieldControlService.Module.INSTANCE,
			LabelProviderService.Module.INSTANCE, SearchBuilder.Module.INSTANCE, LockService.Module.INSTANCE,
			ColumnProviderService.Module.INSTANCE);
	}

}
