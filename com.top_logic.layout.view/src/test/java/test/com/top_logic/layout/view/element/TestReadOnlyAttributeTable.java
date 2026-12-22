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
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.button.ReactButtonControl;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.control.layout.ReactFormFieldChromeControl;
import com.top_logic.layout.react.control.overlay.DialogHandle;
import com.top_logic.layout.react.control.overlay.DialogManager;
import com.top_logic.layout.react.control.overlay.DialogResult;
import com.top_logic.layout.react.control.overlay.DialogResultHandler;
import com.top_logic.layout.react.control.select.SelectDisplay;
import com.top_logic.layout.react.control.table.CellControlFactory;
import com.top_logic.layout.react.control.table.TableViewControl;
import com.top_logic.layout.react.dirty.StateHandler;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.element.AttributeTableElement;
import com.top_logic.layout.view.element.FieldElement;
import com.top_logic.layout.view.element.FormElement;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.form.FormControl;
import com.top_logic.layout.view.form.RowSetEditSession;
import com.top_logic.layout.view.form.RowSetTableControl;
import com.top_logic.layout.view.form.SelectControlProvider;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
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
 * Tests a table of the values of an attribute that only displays its rows while the form is edited:
 * an <code>&lt;attribute-table readonly="true"&gt;</code>, a
 * <code>&lt;field readonly="true"&gt;</code> shown as table, and the field of an attribute that may
 * not be edited.
 *
 * <p>
 * The test model is the one of {@link TestAttributeTableRowCommands}: a <code>Plan</code> has an
 * ordered composition of <code>trips</code>, an ordered plain reference <code>favorites</code> to
 * trips, a composition <code>viewedTrips</code> with an attribute view, a reference
 * <code>fixedFavorites</code> that is read-only by its visibility, and a composition
 * <code>lockableTrips</code> that is read-only depending on the name of the plan.
 * </p>
 */
public class TestReadOnlyAttributeTable extends AbstractModelAccessTest {

	private static final String MODULE_NAME = "TestViewRowCommands";

	private static final String PLAN = "Plan";

	private static final String TRIP = "Trip";

	private static final String TRIPS = "trips";

	private static final String FAVORITES = "favorites";

	/** The composition shown by a view holding an editable and a read-only field of it. */
	private static final String VIEWED_TRIPS = "viewedTrips";

	/** Plain reference that is read-only by its visibility and shown as table. */
	private static final String FIXED_FAVORITES = "fixedFavorites";

	/** Composition that is read-only while the name of the plan is {@link #LOCKED}. */
	private static final String LOCKABLE_TRIPS = "lockableTrips";

	private static final String LOCKED = "locked";

	private static final String NOTE = "note";

	private static final String STOP = "Stop";

	/** The composition of a {@link #TRIP}. */
	private static final String STOPS = "stops";

	private static final String FORM = "form";

	private static final String INPUT = "item";

	/** The state of the table saying whether it offers the column selection. */
	private static final String COLUMN_SELECT = "columnSelect";

	/** The view of the detail dialog, with the channels {@link #ROW} and {@link #EDIT_MODE}. */
	private static final String DETAIL_VIEW = "test/attribute-table/detail.view.xml";

	private static final String ROW = "row";

	private static final String EDIT_MODE = "editMode";

	/** The command of a pressed button. */
	private static final String CLICK = "click";

	private static final String READONLY = " " + AttributeTableElement.Config.READONLY + "='true'";

	private static final String NAME_COLUMN = "<" + AttributeTableElement.Config.COLUMNS + "><column attribute='" + NAME
		+ "'/></" + AttributeTableElement.Config.COLUMNS + ">";

	private static final String DETAIL_DIALOG = "<" + AttributeTableElement.Config.DETAIL_DIALOG + " layout='"
		+ DETAIL_VIEW + "' input-channel='" + ROW + "' edit-mode-channel='" + EDIT_MODE + "'/>";

	private RecordingDialogManager _dialogs;

	private ViewContext _context;

	private List<ReactControl> _controls;

	private TLObject _plan;

	/** The form {@link #edit(String)} edits, {@code null} for none. */
	private FormControl _edited;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		SSEUpdateQueue queue = new SSEUpdateQueue();
		_dialogs = new RecordingDialogManager();
		queue.setDialogManager(_dialogs);
		DefaultViewChannel input = new DefaultViewChannel(INPUT);
		_context = new DefaultViewContext(new DefaultReactContext("", "test", queue, new ReactWindowRegistry("test")));
		_context.registerChannel(INPUT, input);
		_controls = new ArrayList<>();

		_plan = newObject(qualifiedType(PLAN), "plan");
		try (Transaction tx = kb().beginTransaction()) {
			List<TLObject> trips = List.of(trip("alpha"), trip("beta"));
			_plan.tUpdateByName(TRIPS, trips);
			_plan.tUpdateByName(FAVORITES, trips);
			_plan.tUpdateByName(FIXED_FAVORITES, trips);
			_plan.tUpdateByName(LOCKABLE_TRIPS, List.of(trip("alpha"), trip("beta")));
			_plan.tUpdateByName(VIEWED_TRIPS, List.of(trip("alpha"), trip("beta")));
			tx.commit();
		}
		input.set(_plan);
	}

	private TLObject trip(String name) {
		TLClass type = (TLClass) TLModelUtil.findType(model(), qualifiedType(TRIP));
		TLObject trip = DynamicModelService.getFactoryFor(MODULE_NAME).createObject(type, _plan);
		trip.tUpdateByName(NAME, name);
		return trip;
	}

	@Override
	protected void tearDown() throws Exception {
		for (ReactControl control : _controls) {
			control.cleanupTree();
		}
		_controls = null;
		_context = null;
		_dialogs = null;
		_plan = null;
		_edited = null;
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

	// -- What the table offers --

	/**
	 * A read-only table of a composition shows its parts, but offers no change of them.
	 */
	public void testComposition() throws Exception {
		RowSetTableControl table = edit(table(TRIPS, READONLY, NAME_COLUMN));

		assertDisplayOnly(table);
	}

	/**
	 * A read-only table of a plain reference shows its values, but offers no change of them.
	 */
	public void testReference() throws Exception {
		RowSetTableControl table = edit(table(FAVORITES, READONLY, NAME_COLUMN));

		assertDisplayOnly(table);
	}

	/**
	 * Without <code>readonly</code>, the same tables offer to change their rows.
	 */
	public void testEditableWithoutReadonly() throws Exception {
		RowSetTableControl trips = edit(table(TRIPS, "", NAME_COLUMN));
		assertTrue(trips.session().isEditable());
		assertTrue(trips.getAddRowCommand().isVisible());
		assertTrue(trips.offersSelectedRowsRemoval());
		assertTrue(trips.getTransferValuesCommand().isVisible());
		assertTrue(hasColumn(trips, RowSetTableControl.COLUMN_DELETE));
		assertTrue(hasColumn(trips, RowSetTableControl.COLUMN_COPY));
		assertTrue(trips.getTableControl().isDragEnabled());
		assertTrue(isInput(trips, 0));

		RowSetTableControl favorites = edit(table(FAVORITES, "", NAME_COLUMN));
		assertTrue(favorites.offersRowChoice());
		assertTrue(favorites.offersSelectedRowsRemoval());
		assertTrue(hasColumn(favorites, RowSetTableControl.COLUMN_DELETE));
		assertTrue(favorites.getTableControl().isDragEnabled());
	}

	private void assertDisplayOnly(RowSetTableControl table) throws Exception {
		assertFalse(table.isHidden());
		assertShows(table, "alpha", "beta");
		assertFalse("Add", table.getAddRowCommand().isVisible());
		assertFalse("Choose", table.offersRowChoice());
		assertNull(table.addRow());
		assertFalse("Remove selected", table.offersSelectedRowsRemoval());
		assertFalse("Remove", hasColumn(table, RowSetTableControl.COLUMN_DELETE));
		assertFalse("Copy", hasColumn(table, RowSetTableControl.COLUMN_COPY));
		assertFalse("Reorder", table.getTableControl().isDragEnabled());
		assertFalse("Transfer values", table.getTransferValuesCommand().isVisible());
		assertFalse("Input", isInput(table, 0));

		Map<?, ?> state = (Map<?, ?>) JSON.fromString(table.getTableControl().stateAsJSON());
		assertEquals(Boolean.TRUE, state.get(COLUMN_SELECT));
		assertTrue("The column selection offers the other attributes.", offeredColumns(table).contains(NOTE));
		assertTrue("The table stays sortable.", column(table, NAME).sortable());
	}

	/**
	 * The detail dialog of a read-only table opens its row for display, the one of an editable
	 * table for edit.
	 */
	public void testDetailDialog() throws Exception {
		assertEquals(Boolean.FALSE, editModeOfDetail(edit(table(TRIPS, READONLY, NAME_COLUMN + DETAIL_DIALOG))));
		assertEquals(Boolean.TRUE, editModeOfDetail(edit(table(TRIPS, "", NAME_COLUMN + DETAIL_DIALOG))));
	}

	/**
	 * The dialog of a cell showing the parts of a row displays the parts only in a read-only table,
	 * and edits them in an editable one.
	 */
	public void testDialogOfParts() throws Exception {
		try (Transaction tx = kb().beginTransaction()) {
			for (Object trip : SearchExpression.asList(_plan.tValueByName(TRIPS))) {
				TLClass type = (TLClass) TLModelUtil.findType(model(), qualifiedType(STOP));
				TLObject stop = DynamicModelService.getFactoryFor(MODULE_NAME).createObject(type, (TLObject) trip);
				stop.tUpdateByName(NAME, "stop");
				((TLObject) trip).tUpdateByName(STOPS, List.of(stop));
			}
			tx.commit();
		}
		String columns = "<" + AttributeTableElement.Config.COLUMNS + "><column attribute='" + NAME
			+ "'/><column attribute='" + STOPS + "'/></" + AttributeTableElement.Config.COLUMNS + ">";

		ReactControl display = openParts(edit(table(TRIPS, READONLY, columns)));
		assertEquals("The dialog is closed only.", 1, dialogActions(display).size());
		for (RowSetTableControl parts : tables(display)) {
			assertFalse(parts.session().isEditable());
			assertFalse(parts.getAddRowCommand().isVisible());
			assertFalse(hasColumn(parts, RowSetTableControl.COLUMN_COPY));
			assertFalse(hasColumn(parts, RowSetTableControl.COLUMN_DELETE));
		}

		ReactControl editor = openParts(edit(table(TRIPS, "", columns)));
		assertEquals("The edit is confirmed or cancelled.", 2, dialogActions(editor).size());
		RowSetTableControl parts = tables(editor).get(0);
		assertTrue(parts.getAddRowCommand().isVisible());
		assertTrue(hasColumn(parts, RowSetTableControl.COLUMN_COPY));
	}

	/** Opens the dialog of the {@link #STOPS} of the first row, as the button of its cell does. */
	private ReactControl openParts(RowSetTableControl table) {
		_dialogs._opened = null;
		List<ReactButtonControl> buttons = dialogActions(cellControl(table, 0, STOPS));
		assertEquals(1, buttons.size());
		buttons.get(0).executeCommand(CLICK, Map.of());
		assertNotNull(_dialogs._opened);
		return _dialogs._opened;
	}

	/** The buttons below the given control, without those of the tables it shows. */
	private static List<ReactButtonControl> dialogActions(ReactControl control) {
		List<ReactButtonControl> result = new ArrayList<>();
		collectActions(control, result);
		return result;
	}

	private static void collectActions(ReactControl control, List<ReactButtonControl> result) {
		if (control instanceof RowSetTableControl || control instanceof TableViewControl) {
			return;
		}
		if (control instanceof ReactButtonControl button) {
			result.add(button);
			return;
		}
		for (ReactControl child : control.displayedChildren()) {
			collectActions(child, result);
		}
	}

	/**
	 * The column the user shows in a read-only table while the form is edited is displayed without
	 * input, and stays displayed when the edit ends and in another display of the table.
	 */
	public void testColumnChoice() throws Exception {
		FormControl form = display(table(TRIPS, READONLY, NAME_COLUMN));
		assertTrue(form.enterEditMode());
		RowSetTableControl table = tables(form).get(0);
		table.getTableControl().getView().setColumnVisible(NOTE, true);
		assertTrue(hasColumn(table, NOTE));
		assertFalse(isInput(table, 0, NOTE));

		form.executeCancel();
		assertTrue(hasColumn(tables(form).get(0), NOTE));
		assertTrue(hasColumn(edit(table(TRIPS, READONLY, NAME_COLUMN)), NOTE));
	}

	private Object editModeOfDetail(RowSetTableControl table) {
		((ReactButtonControl) cellControl(table, 0, RowSetTableControl.COLUMN_DETAIL)).executeCommand(CLICK, Map.of());
		ReactControl dialog = _dialogs._opened;
		assertNotNull(dialog);
		return ((ViewContext) dialog.getReactContext()).resolveChannel(new ChannelRef(EDIT_MODE)).get();
	}

	// -- Following the edit --

	/**
	 * A read-only table follows an editable one of the same composition.
	 */
	public void testFollowsComposition() throws Exception {
		assertFollows(table(TRIPS, READONLY, NAME_COLUMN));
	}

	/**
	 * A read-only field shown as table follows an editable table of the same composition.
	 */
	public void testFieldFollowsComposition() throws Exception {
		assertFollows(field(TRIPS, ""));
	}

	/**
	 * A read-only field without frame follows an editable table as well.
	 */
	public void testBareFieldFollowsComposition() throws Exception {
		assertFollows(field(TRIPS, " " + FieldElement.Config.FRAME + "='false'"));
	}

	private void assertFollows(String readOnlyTable) throws ConfigurationException {
		assertFollows(TRIPS, table(TRIPS, "", NAME_COLUMN) + readOnlyTable);
	}

	/**
	 * A read-only field of a composition inside the view of the composition follows the editable one
	 * beside it.
	 */
	public void testFieldInsideAttributeView() throws Exception {
		assertFollows(VIEWED_TRIPS, fieldOf(VIEWED_TRIPS));
	}

	/**
	 * Checks a form showing an editable table of the given composition, followed by a read-only one.
	 */
	private void assertFollows(String composition, String content) throws ConfigurationException {
		FormControl form = display(content);
		assertTrue(form.enterEditMode());
		RowSetTableControl editable = tables(form).get(0);
		RowSetTableControl follower = tables(form).get(1);
		assertShows(follower, "alpha", "beta");
		assertFalse(isInput(follower, 0));

		TLObject added = editable.addRow(row -> row.tUpdateByName(NAME, "gamma"));
		assertNotNull(added);
		assertShows(follower, "alpha", "beta", "gamma");

		editable.removeRow(editable.session().currentRows().get(1));
		assertShows(follower, "alpha", "gamma");

		editable.session().moveRows(List.of(added), editable.session().currentRows().get(0));
		assertShows(follower, "gamma", "alpha");

		TLObject copy = editable.copyRow(added);
		assertNotNull(copy);
		assertShows(follower, "gamma", "gamma", "alpha");
		assertFalse("The follower does not copy.", hasColumn(follower, RowSetTableControl.COLUMN_COPY));
		assertNull(follower.copyRow(follower.session().currentRows().get(0)));
		editable.removeRow(copy);
		assertShows(follower, "gamma", "alpha");

		TLObject alpha = editable.session().currentRows().get(1);
		assertTrue(isInput(editable, 1));
		editable.session().findRowModel(alpha).getColumnModel(NAME).setValue("changed");
		assertShows(follower, "gamma", "changed");

		form.executeCancel();
		assertShows(tables(form).get(1), "alpha", "beta");

		assertTrue(form.enterEditMode());
		RowSetTableControl again = tables(form).get(0);
		assertNotNull(again.addRow(row -> row.tUpdateByName(NAME, "delta")));
		form.executeSave();
		assertFalse(form.isEditMode());
		assertShows(tables(form).get(1), "alpha", "beta", "delta");
		assertEquals(List.of("alpha", "beta", "delta"), stored(composition));
	}

	/**
	 * A read-only table of a plain reference follows an editable one of the same reference and an
	 * edit of its values in another table.
	 */
	public void testFollowsReference() throws Exception {
		assertReferenceFollows(table(FAVORITES, READONLY, NAME_COLUMN));
	}

	/**
	 * A read-only field of a plain reference shown as table follows the same edits.
	 */
	public void testFieldFollowsReference() throws Exception {
		assertReferenceFollows("<" + FieldElement.Config.TAG_NAME + " " + FieldElement.Config.ATTRIBUTE + "='"
			+ FAVORITES + "'" + READONLY + "><" + FieldElement.Config.INPUT_CONTROL + " class='"
			+ SelectControlProvider.class.getName() + "' " + SelectControlProvider.Config.DISPLAY + "='"
			+ SelectDisplay.TABLE.getExternalName() + "'/></" + FieldElement.Config.TAG_NAME + ">");
	}

	/**
	 * A read-only table follows a value replacing all rows at once, and leaves that value as it is.
	 */
	public void testFollowsReplacedValue() throws Exception {
		FormControl form = display(table(FAVORITES, READONLY, NAME_COLUMN) + table(TRIPS, "", NAME_COLUMN));
		assertTrue(form.enterEditMode());
		TLObject gamma = tables(form).get(1).addRow(row -> row.tUpdateByName(NAME, "gamma"));

		form.getCurrentObject().tUpdateByName(FAVORITES, List.of(gamma));

		assertShows(tables(form).get(0), "gamma");
		assertEquals(1, SearchExpression.asList(form.getCurrentObject().tValueByName(FAVORITES)).size());
		form.executeSave();
		assertEquals(List.of("gamma"), stored(FAVORITES));
	}

	private void assertReferenceFollows(String readOnlyTable) throws ConfigurationException {
		FormControl form =
			display(table(TRIPS, "", NAME_COLUMN) + table(FAVORITES, "", NAME_COLUMN) + readOnlyTable);
		assertTrue(form.enterEditMode());
		RowSetTableControl trips = tables(form).get(0);
		RowSetTableControl favorites = tables(form).get(1);
		RowSetTableControl follower = tables(form).get(2);

		favorites.removeRow(favorites.session().currentRows().get(1));
		assertShows(follower, "alpha");

		assertTrue(isInput(trips, 0));
		trips.session().findRowModel(trips.session().currentRows().get(0)).getColumnModel(NAME).setValue("changed");
		assertShows(follower, "changed");

		form.executeCancel();
		assertShows(tables(form).get(2), "alpha", "beta");
	}

	/**
	 * The field of a reference that is read-only by its visibility follows a changed value and an
	 * edit of its rows elsewhere in the form, as an <code>&lt;attribute-table&gt;</code> does.
	 */
	public void testReadOnlyByVisibility() throws Exception {
		FormControl form = display(table(TRIPS, "", NAME_COLUMN) + table(FIXED_FAVORITES, "", NAME_COLUMN)
			+ fieldOf(FIXED_FAVORITES));
		assertTrue(form.enterEditMode());
		RowSetTableControl trips = tables(form).get(0);
		TLObject beta = trips.session().currentRows().get(1);
		assertTrue(isInput(trips, 1));
		trips.session().findRowModel(beta).getColumnModel(NAME).setValue("changed");
		for (int n = 1; n <= 2; n++) {
			assertShows(tables(form).get(n), "alpha", "changed");
		}

		form.getCurrentObject().tUpdateByName(FIXED_FAVORITES, List.of(beta));
		for (int n = 1; n <= 2; n++) {
			RowSetTableControl table = tables(form).get(n);
			assertShows(table, "changed");
			assertFalse(table.session().isEditable());
			assertFalse(isInput(table, 0));
			assertFalse(table.offersRowChoice());
			assertFalse(hasColumn(table, RowSetTableControl.COLUMN_DELETE));
		}

		form.executeCancel();
		assertShows(tables(form).get(2), "alpha", "beta");
	}

	/**
	 * The field of a composition becoming read-only during the edit by its dynamic mode keeps the
	 * changes entered and follows further ones, and is edited again afterwards.
	 */
	public void testDynamicallyReadOnly() throws Exception {
		FormControl form = display(fieldOf(LOCKABLE_TRIPS));
		assertTrue(form.enterEditMode());
		RowSetTableControl table = tables(form).get(0);
		RowSetEditSession session = table.session();
		TLObject alpha = session.currentRows().get(0);
		assertTrue(isInput(table, 0));
		session.findRowModel(alpha).getColumnModel(NAME).setValue("changed");
		TLObject gamma = table.addRow(row -> row.tUpdateByName(NAME, "gamma"));
		assertNotNull(gamma);

		rename(form, LOCKED);
		assertSame("The table stays.", table, tables(form).get(0));
		assertSame("The edit goes on.", session, table.session());
		assertFalse(session.isEditable());
		assertShows(table, "changed", "beta", "gamma");
		assertFalse(isInput(table, 0));
		assertFalse(table.getAddRowCommand().isVisible());
		assertFalse(hasColumn(table, RowSetTableControl.COLUMN_DELETE));

		form.getCurrentObject().tUpdateByName(LOCKABLE_TRIPS, List.of(gamma, alpha));
		assertShows(table, "gamma", "changed");

		rename(form, "open");
		assertSame(session, table.session());
		assertTrue(session.isEditable());
		assertShows(table, "gamma", "changed");
		assertTrue(isInput(table, 0));

		form.executeSave();
		assertEquals(List.of("gamma", "changed"), stored(LOCKABLE_TRIPS));
	}

	/**
	 * The field of a composition that is read-only when the edit starts follows changes, and is
	 * edited once its dynamic mode allows it.
	 */
	public void testDynamicallyEditable() throws Exception {
		try (Transaction tx = kb().beginTransaction()) {
			_plan.tUpdateByName(NAME, LOCKED);
			tx.commit();
		}
		FormControl form = display(fieldOf(LOCKABLE_TRIPS));
		assertTrue(form.enterEditMode());
		RowSetTableControl table = tables(form).get(0);
		assertFalse(isInput(table, 0));
		form.getCurrentObject().tUpdateByName(LOCKABLE_TRIPS, List.of(table.session().currentRows().get(1)));
		assertShows(table, "beta");

		rename(form, "open");
		assertShows(table, "beta");
		assertTrue(isInput(table, 0));
		form.executeSave();
		assertEquals(List.of("beta"), stored(LOCKABLE_TRIPS));
	}

	/** Changes the name of the edited plan, which the mode of {@link #LOCKABLE_TRIPS} depends on. */
	private static void rename(FormControl form, String name) {
		form.getCurrentObject().tUpdateByName(NAME, name);
	}

	/**
	 * Saving a form with read-only tables keeps the rows as they are.
	 */
	public void testSaveKeepsRows() throws Exception {
		FormControl form = display("<" + FieldElement.Config.TAG_NAME + " " + FieldElement.Config.ATTRIBUTE + "='"
			+ NAME + "'/>" + table(TRIPS, READONLY, NAME_COLUMN) + table(FAVORITES, READONLY, NAME_COLUMN));
		assertTrue(form.enterEditMode());
		assertFalse(form.isDirty());
		form.getCurrentObject().tUpdateByName(NAME, "renamed");

		form.executeSave();

		assertFalse(form.isEditMode());
		assertEquals("renamed", _plan.tValueByName(NAME));
		assertEquals(List.of("alpha", "beta"), stored(TRIPS));
		assertEquals(List.of("alpha", "beta"), stored(FAVORITES));
	}

	// -- Helpers --

	/** The names the cells of the given table show, row by row. */
	private void assertShows(RowSetTableControl table, String... names) {
		TableView<TLObject> view = table.getTableControl().getView();
		assertEquals("Rows of " + List.of(names), names.length, view.rowCount());
		for (int n = 0; n < names.length; n++) {
			ReactControl cell = cellControl(table, n, NAME);
			String shown = cell != null ? cell.stateAsJSON() : String.valueOf(cell(table, n, NAME));
			assertTrue(names[n] + " shown in " + shown, shown.contains(names[n]));
		}
	}

	private static CellContent cell(RowSetTableControl table, int index, String column) {
		TableView<TLObject> view = table.getTableControl().getView();
		Row<TLObject> row = view.rows(index, index + 1).get(0);
		return view.cell(row, column);
	}

	/** The control of the given cell, {@code null} for a cell displaying a plain text. */
	private ReactControl cellControl(RowSetTableControl table, int index, String column) {
		if (cell(table, index, column) instanceof CellContent.Raw raw
			&& raw.payload() instanceof CellControlFactory factory) {
			ReactControl result = factory.create(_context);
			_controls.add(result);
			return result;
		}
		return null;
	}

	/** Whether the name of the given row is entered in its cell. */
	private boolean isInput(RowSetTableControl table, int index) {
		return isInput(table, index, NAME);
	}

	/** Whether the value of the given cell is entered in it. */
	private boolean isInput(RowSetTableControl table, int index, String column) {
		ReactControl control = cellControl(table, index, column);
		if (control instanceof ReactFormFieldChromeControl chrome) {
			control = chrome.getField();
		}
		return control instanceof ReactFormFieldControl input && input.getFieldModel().isEditable();
	}

	private List<String> stored(String attribute) {
		List<String> result = new ArrayList<>();
		for (Object trip : SearchExpression.asList(_plan.tValueByName(attribute))) {
			result.add((String) ((TLObject) trip).tValueByName(NAME));
		}
		return result;
	}

	private static List<String> offeredColumns(RowSetTableControl table) {
		List<String> result = new ArrayList<>();
		for (ColumnOption option : table.getTableControl().getView().columnOptions()) {
			if (!option.visible()) {
				result.add(option.name());
			}
		}
		return result;
	}

	private static ColumnView column(RowSetTableControl table, String name) {
		for (ColumnView column : table.getTableControl().getView().columns()) {
			if (column.name().equals(name)) {
				return column;
			}
		}
		return null;
	}

	private static boolean hasColumn(RowSetTableControl table, String name) {
		return column(table, name) != null;
	}

	private static String table(String attribute, String attributes, String content) {
		return "<" + AttributeTableElement.Config.TAG_NAME + " " + AttributeTableElement.Config.ATTRIBUTE + "='"
			+ attribute + "'" + attributes + ">" + content + "</" + AttributeTableElement.Config.TAG_NAME + ">";
	}

	/** A field of the given attribute, declaring nothing else. */
	private static String fieldOf(String attribute) {
		return "<" + FieldElement.Config.TAG_NAME + " " + FieldElement.Config.ATTRIBUTE + "='" + attribute + "'/>";
	}

	/** A read-only field of the given attribute. */
	private static String field(String attribute, String attributes) {
		return "<" + FieldElement.Config.TAG_NAME + " " + FieldElement.Config.ATTRIBUTE + "='" + attribute + "' "
			+ FieldElement.Config.READONLY + "='true'" + attributes + "/>";
	}

	/**
	 * The only table of an edited form with the given content, selecting several rows. The form
	 * edited before is cancelled, as it locks the same plan.
	 */
	private RowSetTableControl edit(String content) throws ConfigurationException {
		if (_edited != null) {
			_edited.executeCancel();
		}
		_edited = display(content);
		tables(_edited).get(0).setSelectionMode(SelectionMode.MULTI);
		assertTrue(_edited.enterEditMode());
		return tables(_edited).get(0);
	}

	private FormControl display(String content) throws ConfigurationException {
		FormControl result = (FormControl) formElement(
			"<" + FORM + " input='" + INPUT + "'>" + content + "</" + FORM + ">").createControl(_context);
		_controls.add(result);
		result.attach();
		return result;
	}

	/** The tables below the given control, in display order. */
	private static List<RowSetTableControl> tables(ReactControl control) {
		List<RowSetTableControl> result = new ArrayList<>();
		collectTables(control, result);
		return result;
	}

	private static void collectTables(ReactControl control, List<RowSetTableControl> result) {
		if (control instanceof RowSetTableControl table) {
			result.add(table);
			return;
		}
		for (ReactControl child : control.displayedChildren()) {
			collectTables(child, result);
		}
	}

	private static FormElement formElement(String xml) throws ConfigurationException {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestReadOnlyAttributeTable.class);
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
	 * A {@link DialogManager} holding the dialog opened last.
	 */
	private static final class RecordingDialogManager implements DialogManager {

		ReactControl _opened;

		@Override
		public DialogHandle openDialog(boolean closeOnBackdrop, ReactControl child,
				DialogResultHandler<Void> handler) {
			_opened = child;
			return null;
		}

		@Override
		public void closeTopDialog(DialogResult<Void> result) {
			_opened = null;
		}

		@Override
		public void closeDialogsAbove(DialogHandle dialog) {
			// Not used.
		}

		@Override
		public List<StateHandler> dirtyHandlers() {
			return List.of();
		}

		@Override
		public void closeAllDialogs(DialogResult<Void> result) {
			_opened = null;
		}
	}

	/**
	 * The test suite, starting the services building the fields and locking the edited objects.
	 */
	public static Test suite() {
		return suiteWith(TestReadOnlyAttributeTable.class, TypeIndex.Module.INSTANCE,
			ThemeFactory.Module.INSTANCE, ResourcesModule.Module.INSTANCE, FieldControlService.Module.INSTANCE,
			LabelProviderService.Module.INSTANCE, SearchBuilder.Module.INSTANCE, LockService.Module.INSTANCE,
			ColumnProviderService.Module.INSTANCE);
	}

}
