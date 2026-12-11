/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.form;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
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
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.button.CommandModel;
import com.top_logic.layout.react.control.table.CellControlFactory;
import com.top_logic.layout.react.control.table.TableViewControl;
import com.top_logic.layout.react.control.table.TransferValueArguments;
import com.top_logic.layout.react.servlet.DeliveryScope;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.element.TableElement;
import com.top_logic.layout.view.form.AttributeRowSetBinding;
import com.top_logic.layout.view.form.BoundFieldModel;
import com.top_logic.layout.view.form.CompositionRowModel;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.form.FormControl;
import com.top_logic.layout.view.form.QueryRowSetBinding;
import com.top_logic.layout.view.form.RowEditPolicy;
import com.top_logic.layout.view.form.RowSetBinding.RemoveMode;
import com.top_logic.layout.view.form.RowSetTableControl;
import com.top_logic.layout.view.form.TLObjectOverlay;
import com.top_logic.layout.view.table.AttributeColumn;
import com.top_logic.layout.view.table.ColumnDeclaration;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLEnumeration;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.table.CellContent;
import com.top_logic.table.Row;
import com.top_logic.table.SelectionMode;
import com.top_logic.table.TableView;
import com.top_logic.util.Resources;

/**
 * Tests the {@link RowSetTableControl#getTransferValuesCommand() transfer of values} of a table
 * whose rows are all edited: where it is offered, how it changes the selection, and how the value
 * of a cell reaches the same column of the selected rows.
 */
public class TestRowSetTableValueTransfer extends AbstractModelAccessTest {

	private static final String TRANSFER_MODULE = "TestViewValueTransfer";

	private static final String ENTRY = TRANSFER_MODULE + ":Entry";

	private static final String TAG = TRANSFER_MODULE + ":Tag";

	private static final String TABLE = "table";

	/** The channel holding the rows of the table. */
	private static final String ENTRIES_CHANNEL = "entries";

	/** The selection channel of the table. */
	private static final String SELECTION_CHANNEL = "selected";

	private static final String TEXT = "text";

	private static final String COUNT = "count";

	private static final String DUE = "due";

	private static final String DONE = "done";

	private static final String PHASE = "phase";

	private static final String GROUP = "group";

	private static final String TAGS = "tags";

	private static final String NOTE = "note";

	/** An attribute that is read-only on an entry that is {@link #DONE}. */
	private static final String REMARK = "remark";

	/** The computed column writing the {@link #NOTE} through its update function. */
	private static final String COMPUTED = "c";

	/** The name of the entry the row condition refuses. */
	private static final String FIXED = "fixed";

	/** The group whose entries do not edit their {@link #NOTE} column. */
	private static final String GROUP_B = "b";

	private static final String GROUP_A = "a";

	private static final String OLD_TEXT = "old";

	/** State key of the rows the table pushes (TableViewControl.ROWS). */
	private static final String ROWS = "rows";

	/** Per-row state key of the position of the row (TableViewControl.ROW_INDEX). */
	private static final String ROW_INDEX = "index";

	/** Per-row state key of the cells transferring their value (TableViewControl.ROW_TRANSFER_CELLS). */
	private static final String ROW_TRANSFER_CELLS = "transferCells";

	/** State key of the number of transfer targets (TableViewControl.TRANSFER_TARGETS). */
	private static final String TRANSFER_TARGETS = "transferTargets";

	private final RecordingErrorSink _messages = new RecordingErrorSink();

	private ReactContext _reactContext;

	private ViewContext _context;

	private DefaultViewChannel _selection;

	private TLObject _tagA1;

	private TLObject _tagA2;

	private TLObject _first;

	private TLObject _second;

	private TLObject _third;

	private TLObject _other;

	private TLObject _fixed;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_messages.shown().clear();
		_reactContext = new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
		_context = new DefaultViewContext(_reactContext).withErrorSink(_messages);
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			_tagA1 = newTag("a1", GROUP_A);
			_tagA2 = newTag("a2", GROUP_A);
			// The only option of the entries of the other group.
			newTag("b1", GROUP_B);
			_first = newEntry("first", GROUP_A);
			_second = newEntry("second", GROUP_A);
			_third = newEntry("third", GROUP_A);
			_other = newEntry("other", GROUP_B);
			_fixed = newEntry(FIXED, GROUP_A);
			tx.commit();
		}
		DefaultViewChannel entries = new DefaultViewChannel(ENTRIES_CHANNEL);
		entries.set(List.of(_first, _second, _third, _other, _fixed));
		_context.registerChannel(ENTRIES_CHANNEL, entries);
		_selection = new DefaultViewChannel(SELECTION_CHANNEL);
		_context.registerChannel(SELECTION_CHANNEL, _selection);
	}

	@Override
	protected void tearDown() throws Exception {
		_reactContext = null;
		_context = null;
		_selection = null;
		_tagA1 = _tagA2 = null;
		_first = _second = _third = _other = _fixed = null;
		super.tearDown();
	}

	/**
	 * The tests run as the super-user, so that only the table and the model decide.
	 */
	@Override
	protected Person initialUser() {
		return _root;
	}

	/**
	 * (a) A table editing all its rows in a form offers the transfer in edit mode, a composition
	 * table as well; a table in view mode, one editing the selected row only and one editing its
	 * rows without a form do not.
	 */
	public void testOffered() throws Exception {
		FormControl form = newForm();
		RowSetTableControl table = table(form, "ALL", "SINGLE");
		CommandModel command = table.getTransferValuesCommand();
		assertFalse("Not offered in view mode.", command.isVisible());
		assertTrue(form.enterEditMode());
		assertTrue(command.isVisible());
		assertTrue(command.isToggle());
		assertFalse(command.isActive());

		FormControl compositionForm = newForm();
		RowSetTableControl composition = new RowSetTableControl(new DefaultViewContext(_reactContext),
			compositionForm, new AttributeRowSetBinding(STEPS), List.of(), RowEditPolicy.ALL);
		composition.init();
		assertTrue(compositionForm.enterEditMode());
		assertTrue("A composition table offers it.", composition.getTransferValuesCommand().isVisible());

		FormControl selectedForm = newForm();
		RowSetTableControl selected = table(selectedForm, "SELECTED", "SINGLE");
		assertTrue(selectedForm.enterEditMode());
		assertFalse("Not where only the selected row is edited.", selected.getTransferValuesCommand().isVisible());

		RowSetTableControl rowByRow = RowSetTableControl.forTable(new DefaultViewContext(_reactContext),
			NoTokenHandling.INSTANCE,
			new QueryRowSetBinding(() -> List.of(_first, _second), entryType(), List.of(), RemoveMode.NONE),
			List.of(column("<column attribute='" + NAME + "'/>")), RowEditPolicy.ALL);
		rowByRow.init();
		assertFalse("Not without a form.", rowByRow.getTransferValuesCommand().isVisible());
	}

	/**
	 * (b) Switched on, a table selecting a single row selects several, decoupled from its
	 * selection channel; switched off, it selects a single row again - the one selected before -,
	 * and its channel holds that row.
	 */
	public void testSelectionInSingleSelectionTable() throws Exception {
		FormControl form = newForm();
		RowSetTableControl table = table(form, "ALL", "SINGLE");
		assertTrue(form.enterEditMode());
		TableViewControl<TLObject> control = table.getTableControl();

		control.selectRows(List.of(row(table, _first).key()));
		Object before = _selection.get();
		assertSame(row(table, _first).data(), before);

		interaction(() -> table.getTransferValuesCommand().executeCommand(_reactContext));
		assertTrue(table.getTransferValuesCommand().isActive());
		assertEquals(SelectionMode.MULTI, control.getSelectionMode());

		select(table, _second, _third, _other);
		assertEquals(3, control.getSelectedKeys().size());
		assertSame("The channel keeps the row selected before.", before, _selection.get());

		interaction(() -> table.getTransferValuesCommand().executeCommand(_reactContext));
		assertFalse(table.getTransferValuesCommand().isActive());
		assertEquals(SelectionMode.SINGLE, control.getSelectionMode());
		assertEquals(Set.of(row(table, _first).key()), control.getSelectedKeys());
		assertSame("A single valid object again.", before, _selection.get());

		// The table follows its channel again.
		control.selectRows(List.of(row(table, _second).key()));
		assertSame(row(table, _second).data(), _selection.get());
	}

	/**
	 * (b) A table selecting several rows also selects the rows selected before the transfer when
	 * it is switched off; while it is on, the removal of the selected rows removes the rows
	 * selected in the table.
	 */
	public void testSelectionInMultiSelectionTable() throws Exception {
		FormControl form = newForm();
		RowSetTableControl table = table(form, "ALL", "MULTI");
		assertTrue(form.enterEditMode());
		TableViewControl<TLObject> control = table.getTableControl();
		select(table, _first, _second);
		Object before = _selection.get();

		interaction(() -> table.getTransferValuesCommand().executeCommand(_reactContext));
		select(table, _third);
		assertSame(before, _selection.get());
		assertTrue(table.getRemoveSelectedRowsCommand().isExecutable());
		interaction(() -> table.getRemoveSelectedRowsCommand().executeCommand(_reactContext));
		assertNull("The row selected in the table is removed.", table.session().findRow(_third));
		assertNotNull(table.session().findRow(_first));

		interaction(() -> table.getTransferValuesCommand().executeCommand(_reactContext));
		assertEquals(Set.of(row(table, _first).key(), row(table, _second).key()), control.getSelectedKeys());
		assertEquals(before, _selection.get());
	}

	/**
	 * (c) The value of a cell reaches the same column of the selected rows the filter lets pass,
	 * for every kind of field and for a computed column with an update; the other rows keep their
	 * values.
	 */
	public void testTransferEachKind() throws Exception {
		FormControl form = newForm();
		RowSetTableControl table = table(form, "ALL", "SINGLE");
		assertTrue(form.enterEditMode());
		switchOn(table);

		Date due = new Date(1_000_000_000_000L);
		TLObject phase = ((TLEnumeration) TLModelUtil.findType(TRANSFER_MODULE + ":Phase")).getClassifier("review");
		assertNotNull(phase);
		Map<String, Object> values = Map.of(
			TEXT, "new",
			COUNT, Long.valueOf(7),
			DUE, due,
			DONE, Boolean.TRUE,
			PHASE, phase,
			TAGS, List.of(_tagA1, _tagA2),
			COMPUTED, "computed");
		for (Map.Entry<String, Object> entry : values.entrySet()) {
			interaction(() -> cellModel(table, _first, entry.getKey()).setValue(entry.getValue()));
		}

		// The third row is selected, but hidden by the filter, which lets the first and the second
		// row pass.
		select(table, _second, _third);
		table.getTableControl().search("s");
		assertEquals(2, table.getTableControl().getView().rowCount());

		for (String column : values.keySet()) {
			_messages.shown().clear();
			transfer(table, _first, column);
			assertEquals(column, List.of(info(1, 0)), _messages.shown());
		}

		TLObject second = edited(table, _second);
		assertEquals("new", second.tValueByName(TEXT));
		assertEquals(Long.valueOf(7), second.tValueByName(COUNT));
		assertEquals(due, second.tValueByName(DUE));
		assertEquals(Boolean.TRUE, second.tValueByName(DONE));
		assertEquals(phase, second.tValueByName(PHASE));
		assertEquals(Set.of(_tagA1, _tagA2), new HashSet<>((Collection<?>) second.tValueByName(TAGS)));
		assertEquals("computed", second.tValueByName(NOTE));

		TLObject third = edited(table, _third);
		assertEquals("Filtered away.", OLD_TEXT, third.tValueByName(TEXT));
		assertNull(third.tValueByName(NOTE));
		assertEquals("Not selected.", OLD_TEXT, edited(table, _other).tValueByName(TEXT));
		assertTrue("Cells of other rows show the transferred value.",
			"new".equals(cellModel(table, _second, TEXT).getValue()));
	}

	/**
	 * (d) A cell the row condition or the condition of its column refuses keeps its value and is
	 * counted as skipped.
	 */
	public void testRefusedCellsSkipped() throws Exception {
		FormControl form = newForm();
		RowSetTableControl table = table(form, "ALL", "SINGLE");
		assertTrue(form.enterEditMode());
		switchOn(table);

		interaction(() -> cellModel(table, _first, TEXT).setValue("new"));
		interaction(() -> cellModel(table, _first, NOTE).setValue("noted"));
		select(table, _second, _fixed, _other);

		transfer(table, _first, TEXT);
		assertEquals(List.of(info(2, 1)), _messages.shown());
		assertEquals("new", edited(table, _second).tValueByName(TEXT));
		assertEquals("new", edited(table, _other).tValueByName(TEXT));
		assertEquals("The row condition refuses the row.", OLD_TEXT, edited(table, _fixed).tValueByName(TEXT));

		_messages.shown().clear();
		transfer(table, _first, NOTE);
		assertEquals(List.of(info(1, 2)), _messages.shown());
		assertEquals("noted", edited(table, _second).tValueByName(NOTE));
		assertNull("The column refuses the row.", edited(table, _other).tValueByName(NOTE));
	}

	/**
	 * (e) A value that is not among the options of a row is not set there and counted as skipped.
	 */
	public void testValueNotAmongOptions() throws Exception {
		FormControl form = newForm();
		RowSetTableControl table = table(form, "ALL", "SINGLE");
		assertTrue(form.enterEditMode());
		switchOn(table);

		interaction(() -> cellModel(table, _first, TAGS).setValue(List.of(_tagA1)));
		select(table, _second, _other);

		transfer(table, _first, TAGS);
		assertEquals(List.of(info(1, 1)), _messages.shown());
		assertEquals(List.of(_tagA1), new ArrayList<>((Collection<?>) edited(table, _second).tValueByName(TAGS)));
		assertTrue("The options of the other group do not hold the tag.",
			((Collection<?>) edited(table, _other).tValueByName(TAGS)).isEmpty());
	}

	/**
	 * (f) A transferred value the row does not accept is set, and the cell of the row shows the
	 * error.
	 */
	public void testValidationOfTarget() throws Exception {
		FormControl form = newForm();
		RowSetTableControl table = table(form, "ALL", "SINGLE");
		assertTrue(form.enterEditMode());
		switchOn(table);

		interaction(() -> cellModel(table, _first, TEXT).setValue(null));
		select(table, _second);

		transfer(table, _first, TEXT);
		assertNull(edited(table, _second).tValueByName(TEXT));
		BoundFieldModel target = cellModel(table, _second, TEXT);
		assertTrue("The mandatory value is missing.", target.hasError());
		assertTrue("The error is shown.", target.isRevealed());
	}

	/**
	 * (g) Cancelling the form discards the transferred values, saving the form stores them.
	 */
	public void testCancelAndSave() throws Exception {
		FormControl form = newForm();
		RowSetTableControl table = table(form, "ALL", "SINGLE");
		assertTrue(form.enterEditMode());
		switchOn(table);
		interaction(() -> cellModel(table, _first, COUNT).setValue(Long.valueOf(3)));
		select(table, _second, _third);
		transfer(table, _first, COUNT);
		interaction(form::executeCancel);
		assertNull(_second.tValueByName(COUNT));
		assertNull(_third.tValueByName(COUNT));

		assertTrue(form.enterEditMode());
		switchOn(table);
		interaction(() -> cellModel(table, _first, COUNT).setValue(Long.valueOf(4)));
		select(table, _second, _third);
		transfer(table, _first, COUNT);
		interaction(form::executeSave);
		assertEquals(Long.valueOf(4), _first.tValueByName(COUNT));
		assertEquals(Long.valueOf(4), _second.tValueByName(COUNT));
		assertEquals(Long.valueOf(4), _third.tValueByName(COUNT));
	}

	/**
	 * (h) Leaving edit mode switches the transfer off.
	 */
	public void testEndsWithEditMode() throws Exception {
		FormControl form = newForm();
		RowSetTableControl table = table(form, "ALL", "SINGLE");
		assertTrue(form.enterEditMode());
		switchOn(table);
		select(table, _second, _third);

		interaction(form::executeCancel);
		assertFalse(table.getTransferValuesCommand().isActive());
		assertEquals(SelectionMode.SINGLE, table.getTableControl().getSelectionMode());

		assertTrue(form.enterEditMode());
		assertFalse("Not stored.", table.getTransferValuesCommand().isActive());
		assertEquals(SelectionMode.SINGLE, table.getTableControl().getSelectionMode());
	}

	/**
	 * (i) Without a selected row other than the row of the cell, the transfer changes nothing.
	 */
	public void testWithoutTargets() throws Exception {
		FormControl form = newForm();
		RowSetTableControl table = table(form, "ALL", "SINGLE");
		assertTrue(form.enterEditMode());
		switchOn(table);
		interaction(() -> cellModel(table, _first, TEXT).setValue("new"));

		transfer(table, _first, TEXT);
		select(table, _first);
		transfer(table, _first, TEXT);

		assertEquals(List.of(), _messages.shown());
		assertEquals(OLD_TEXT, edited(table, _second).tValueByName(TEXT));
	}

	/**
	 * (j) Switched on, the client learns which cells transfer their value - the cells that can be
	 * edited - and to how many selected rows; switched off, neither.
	 */
	public void testCellsOfferingTransfer() throws Exception {
		FormControl form = newForm();
		RowSetTableControl table = table(form, "ALL", "SINGLE");
		assertTrue(form.enterEditMode());
		assertNull(clientRow(table, _first).get(ROW_TRANSFER_CELLS));

		switchOn(table);
		select(table, _second, _third);
		assertEquals(2, ((Number) clientState(table).get(TRANSFER_TARGETS)).intValue());
		List<?> first = (List<?>) clientRow(table, _first).get(ROW_TRANSFER_CELLS);
		assertTrue(first.containsAll(List.of(NAME, TEXT, COUNT, DUE, DONE, PHASE, TAGS, NOTE)));
		List<?> other = (List<?>) clientRow(table, _other).get(ROW_TRANSFER_CELLS);
		assertTrue(other.contains(TEXT));
		assertFalse("The column refuses the row.", other.contains(NOTE));
		assertNull("The row condition refuses the row.", clientRow(table, _fixed).get(ROW_TRANSFER_CELLS));

		interaction(() -> table.getTransferValuesCommand().executeCommand(_reactContext));
		assertNull(clientState(table).get(TRANSFER_TARGETS));
		assertNull(clientRow(table, _first).get(ROW_TRANSFER_CELLS));
	}

	/**
	 * (k) An edit in a row that changes which of its cells can be edited - by the condition of a
	 * column, the dynamic mode of an attribute or the row condition - tells the client at once which cells of the row transfer
	 * their value; a filter tells it at once how many selected rows remain targets.
	 */
	public void testTransferFollowsEditAndFilter() throws Exception {
		FormControl form = newForm();
		RowSetTableControl table = table(form, "ALL", "SINGLE");
		assertTrue(form.enterEditMode());
		switchOn(table);
		assertFalse(((List<?>) clientRow(table, _other).get(ROW_TRANSFER_CELLS)).contains(NOTE));

		interaction(() -> edited(table, _other).tUpdateByName(GROUP, GROUP_A));
		assertTrue("The column condition admits the row now.",
			((List<?>) clientRow(table, _other).get(ROW_TRANSFER_CELLS)).contains(NOTE));

		assertTrue(((List<?>) clientRow(table, _second).get(ROW_TRANSFER_CELLS)).contains(REMARK));
		interaction(() -> cellModel(table, _second, DONE).setValue(Boolean.TRUE));
		assertFalse("The dynamic mode of the attribute makes it read-only now.",
			((List<?>) clientRow(table, _second).get(ROW_TRANSFER_CELLS)).contains(REMARK));

		interaction(() -> cellModel(table, _first, NAME).setValue(FIXED));
		assertNull("The row condition refuses the row now.", clientRow(table, _first).get(ROW_TRANSFER_CELLS));

		select(table, _second, _third);
		assertEquals(2, ((Number) clientState(table).get(TRANSFER_TARGETS)).intValue());
		interaction(() -> table.getTableControl().search("third"));
		assertEquals("The filter hides a target.", 1,
			((Number) clientState(table).get(TRANSFER_TARGETS)).intValue());
		interaction(() -> table.getTableControl().search(""));
		assertEquals(2, ((Number) clientState(table).get(TRANSFER_TARGETS)).intValue());
	}

	/**
	 * (l) The rows selected when the transfer is switched on are its targets: in a table selecting
	 * several rows, and in a table selecting a single row, to which the user adds further rows.
	 */
	public void testRowsSelectedBeforeSwitchingOn() throws Exception {
		FormControl form = newForm();
		RowSetTableControl table = table(form, "ALL", "MULTI");
		assertTrue(form.enterEditMode());
		interaction(() -> cellModel(table, _first, TEXT).setValue("new"));
		select(table, _second, _third);

		switchOn(table);
		assertEquals(2, ((Number) clientState(table).get(TRANSFER_TARGETS)).intValue());
		transfer(table, _first, TEXT);
		assertEquals(List.of(info(2, 0)), _messages.shown());
		assertEquals("new", edited(table, _second).tValueByName(TEXT));
		assertEquals("new", edited(table, _third).tValueByName(TEXT));

		_messages.shown().clear();
		FormControl singleForm = newForm();
		RowSetTableControl single = table(singleForm, "ALL", "SINGLE");
		assertTrue(singleForm.enterEditMode());
		interaction(() -> cellModel(single, _first, COUNT).setValue(Long.valueOf(5)));
		select(single, _second);

		switchOn(single);
		assertEquals(1, ((Number) clientState(single).get(TRANSFER_TARGETS)).intValue());
		select(single, _second, _third);
		transfer(single, _first, COUNT);
		assertEquals(List.of(info(2, 0)), _messages.shown());
		assertEquals(Long.valueOf(5), edited(single, _second).tValueByName(COUNT));
		assertEquals(Long.valueOf(5), edited(single, _third).tValueByName(COUNT));
	}

	/**
	 * (m) A row selected before the form enters edit mode is a target of the transfer as well.
	 */
	public void testRowSelectedBeforeEditMode() throws Exception {
		FormControl form = newForm();
		RowSetTableControl table = table(form, "ALL", "SINGLE", "");
		select(table, _second);
		assertTrue(form.enterEditMode());

		switchOn(table);
		TableViewControl<TLObject> control = table.getTableControl();
		// The user adds a row to the selection, the row selected before stays selected.
		List<Object> keys = new ArrayList<>(control.getSelectedKeys());
		keys.add(row(table, _third).key());
		control.selectRows(keys);
		assertEquals(2, ((Number) clientState(table).get(TRANSFER_TARGETS)).intValue());
		interaction(() -> cellModel(table, _first, TEXT).setValue("new"));
		transfer(table, _first, TEXT);
		assertEquals(List.of(info(2, 0)), _messages.shown());
		assertEquals("new", edited(table, _second).tValueByName(TEXT));
		assertEquals("new", edited(table, _third).tValueByName(TEXT));
	}

	/** The state the table pushed to the client for the row of the given entry. */
	private static Map<?, ?> clientRow(RowSetTableControl table, TLObject entry) {
		TableView<TLObject> view = table.getTableControl().getView();
		int index = view.rows(0, view.rowCount()).indexOf(row(table, entry));
		for (Object rowState : (List<?>) clientState(table).get(ROWS)) {
			if (((Map<?, ?>) rowState).get(ROW_INDEX) instanceof Number number && number.intValue() == index) {
				return (Map<?, ?>) rowState;
			}
		}
		throw new AssertionError("No state for row " + entry.tValueByName(NAME));
	}

	/** The state the table pushed to the client. */
	private static Map<?, ?> clientState(RowSetTableControl table) {
		String json = table.getTableControl().stateAsJSON();
		try {
			return (Map<?, ?>) JSON.fromString(json);
		} catch (JSON.ParseException ex) {
			throw new AssertionError("Not the JSON state of a control: " + json, ex);
		}
	}

	private void switchOn(RowSetTableControl table) {
		interaction(() -> table.getTransferValuesCommand().executeCommand(_reactContext));
		assertTrue(table.getTransferValuesCommand().isActive());
	}

	/**
	 * Sends the client's command transferring the value of the given cell.
	 */
	private void transfer(RowSetTableControl table, TLObject entry, String column) {
		TableViewControl<TLObject> control = table.getTableControl();
		// The row of the cell is displayed: the filter of a test lets it pass.
		TableView<TLObject> view = control.getView();
		int index = view.rows(0, view.rowCount()).indexOf(row(table, entry));
		assertTrue(index >= 0);
		interaction(() -> control.executeClientCommand(TableViewControl.CMD_TRANSFER_VALUE,
			Map.of(TransferValueArguments.ROW_ID, control.rowIdAt(index), TransferValueArguments.COLUMN, column)));
	}

	private void select(RowSetTableControl table, TLObject... entries) {
		List<Object> keys = new ArrayList<>();
		for (TLObject entry : entries) {
			keys.add(row(table, entry).key());
		}
		table.getTableControl().selectRows(keys);
	}

	private static String info(int set, int skipped) {
		ResKey message =
			com.top_logic.layout.view.I18NConstants.TABLE_VALUES_TRANSFERRED__SET_SKIPPED.fill(set, skipped);
		return "info: " + Resources.getInstance().getString(message);
	}

	/**
	 * The row object (the buffer) the given entry is edited in.
	 */
	private static TLObject edited(RowSetTableControl table, TLObject entry) {
		TLObject result = table.session().findRow(entry);
		assertNotNull(result);
		return result;
	}

	/**
	 * The field model the given cell is edited with, once the cell is displayed, {@code null} if it
	 * is not edited.
	 */
	private BoundFieldModel cellModel(RowSetTableControl table, TLObject entry, String column) {
		Row<TLObject> row = row(table, entry);
		CellContent cell = table.getTableControl().getView().cell(row, column);
		if (cell instanceof CellContent.Raw raw && raw.payload() instanceof CellControlFactory factory) {
			factory.create(_reactContext);
		}
		CompositionRowModel rowModel = table.session().findRowModel(row.data());
		assertNotNull(rowModel);
		return rowModel.getColumnModel(column);
	}

	/**
	 * The row of the given entry among all rows of the table, also one a filter hides.
	 */
	private static Row<TLObject> row(RowSetTableControl table, TLObject entry) {
		for (Row<TLObject> row : table.getTableControl().getView().allRows()) {
			if (row.data() == entry
				|| (row.data() instanceof TLObjectOverlay overlay && overlay.getBase() == entry)) {
				return row;
			}
		}
		throw new AssertionError("No row for " + entry.tValueByName(NAME));
	}

	/**
	 * Builds a table over the entries in a form over the project: the given row edit and selection
	 * mode, a row condition refusing the entry named {@link #FIXED}, a column of each kind and a
	 * note column the entries of group {@link #GROUP_B} do not edit.
	 */
	private RowSetTableControl table(FormControl form, String rowEdit, String selectionMode)
			throws ConfigurationException {
		return table(form, rowEdit, selectionMode, " selection='" + SELECTION_CHANNEL + "'");
	}

	/**
	 * Builds the table of {@link #table(FormControl, String, String)} with the given attribute
	 * binding its selection, empty for a table without a selection channel.
	 */
	private RowSetTableControl table(FormControl form, String rowEdit, String selectionMode, String selection)
			throws ConfigurationException {
		String entry = "`" + ENTRY + "#";
		TableElement element = table("<table inputs='" + ENTRIES_CHANNEL + "' rows='$" + ENTRIES_CHANNEL + "'"
			+ " row-edit='" + rowEdit + "' on-remove='DELETE' selection-mode='" + selectionMode + "'"
			+ selection + ">"
			+ "<row-editable>$row.get(" + entry + NAME + "`) != '" + FIXED + "'</row-editable>"
			+ "<columns>"
			+ "<column attribute='" + NAME + "'/>"
			+ "<column attribute='" + TEXT + "'/>"
			+ "<column attribute='" + COUNT + "'/>"
			+ "<column attribute='" + DUE + "'/>"
			+ "<column attribute='" + DONE + "'/>"
			+ "<column attribute='" + PHASE + "'/>"
			+ "<column attribute='" + TAGS + "'/>"
			+ "<column attribute='" + NOTE + "'>"
			+ "<can-update>$row.get(" + entry + GROUP + "`) != '" + GROUP_B + "'</can-update>"
			+ "</column>"
			+ "<column attribute='" + REMARK + "'/>"
			+ "<computed-column name='" + COMPUTED + "' type='tl.core:String'"
			+ " value=\"$row.get(" + entry + NOTE + "`)\" update=\"$row.set(" + entry + NOTE + "`, $value)\"/>"
			+ "</columns></table>");
		_context.setFormModel(form);
		return (RowSetTableControl) element.createControl(_context);
	}

	/** The column declaration read from the given column tag. */
	private static ColumnDeclaration column(String xml) throws ConfigurationException {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestRowSetTableValueTransfer.class);
		ConfigurationReader reader = new ConfigurationReader(context, Collections.singletonMap("column",
			TypedConfiguration.getConfigurationDescriptor(AttributeColumn.Config.class)));
		reader.setSource(CharacterContents.newContent(xml));
		ColumnDeclaration result =
			(ColumnDeclaration) context.getInstance((PolymorphicConfiguration<?>) reader.read());
		context.checkErrors();
		return result;
	}

	private FormControl newForm() {
		return new FormControl(_reactContext, _project, "no model", NoTokenHandling.INSTANCE);
	}

	/**
	 * Runs the given change as an interaction of the client does: the work it schedules for the
	 * completed interaction runs when it has completed.
	 */
	private static void interaction(Runnable change) {
		DeliveryScope.enter();
		try {
			change.run();
		} finally {
			DeliveryScope.exit();
		}
	}

	private static TLClass entryType() {
		return (TLClass) TLModelUtil.findType(ENTRY);
	}

	private static TLObject newEntry(String name, String group) {
		TLObject result = DynamicModelService.getFactoryFor(TRANSFER_MODULE).createObject(entryType());
		result.tUpdateByName(NAME, name);
		result.tUpdateByName(TEXT, OLD_TEXT);
		result.tUpdateByName(GROUP, group);
		return result;
	}

	private static TLObject newTag(String name, String group) {
		TLObject result =
			DynamicModelService.getFactoryFor(TRANSFER_MODULE).createObject((TLClass) TLModelUtil.findType(TAG));
		result.tUpdateByName(NAME, name);
		result.tUpdateByName(GROUP, group);
		return result;
	}

	private static TableElement table(String xml) throws ConfigurationException {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestRowSetTableValueTransfer.class);
		ConfigurationReader reader = new ConfigurationReader(context,
			Collections.singletonMap(TABLE, TypedConfiguration.getConfigurationDescriptor(TableElement.Config.class)));
		reader.setSource(CharacterContents.newContent(xml));
		TableElement result = (TableElement) context.getInstance((PolymorphicConfiguration<?>) reader.read());
		context.checkErrors();
		return result;
	}

	/**
	 * The test suite, starting the theme and resources the table needs for its icons, the services
	 * building its columns and their cells, and the scripting the conditions are computed with.
	 */
	public static Test suite() {
		return suiteWith(TestRowSetTableValueTransfer.class, ThemeFactory.Module.INSTANCE,
			ResourcesModule.Module.INSTANCE, FieldControlService.Module.INSTANCE,
			ColumnProviderService.Module.INSTANCE, LabelProviderService.Module.INSTANCE,
			SearchBuilder.Module.INSTANCE);
	}

}
