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
import java.util.function.Consumer;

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
import com.top_logic.element.meta.MetaElementUtil;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.button.CommandModel;
import com.top_logic.layout.react.control.form.ReactCompactFieldControl.EditorSession;
import com.top_logic.layout.react.control.overlay.ContextMenuTarget;
import com.top_logic.layout.react.control.overlay.ContextMenuTargetSink;
import com.top_logic.layout.react.control.table.CellControlFactory;
import com.top_logic.layout.react.control.table.RowContextMenuArguments;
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
import com.top_logic.layout.view.form.CompositionEditing;
import com.top_logic.layout.view.form.CompositionRowModel;
import com.top_logic.layout.view.form.DialogCellModel;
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

	private static final String PART = TRANSFER_MODULE + ":Part";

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

	/**
	 * The composition of {@link #PART}s of an entry, which the entries of group {@link #GROUP_B} do
	 * not edit.
	 */
	private static final String PARTS = "parts";

	/** The single-valued composition of a {@link #PART} of an entry. */
	private static final String MAIN_PART = "mainPart";

	/** The composition of {@link #PART}s of a part. */
	private static final String SUBPARTS = "subparts";

	/** The name of the part of the first entry. */
	private static final String PART_NAME = "p1";

	/** The name of the part nested in the part of the first entry. */
	private static final String SUBPART_NAME = "s1";

	/** The name of the part the second entry holds before a transfer. */
	private static final String FORMER_PART_NAME = "former";

	private static final String EDITED_NAME = "edited";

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

	/** The part of the {@link #_first} entry. */
	private TLObject _part;

	/** The part nested in {@link #_part}. */
	private TLObject _subpart;

	/** The part of the {@link #_second} entry. */
	private TLObject _formerPart;

	/** The single-valued part of the {@link #_first} entry. */
	private TLObject _mainPart;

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
			_subpart = newPart(SUBPART_NAME);
			_part = newPart(PART_NAME, _subpart);
			_first.tUpdateByName(PARTS, List.of(_part));
			_mainPart = newPart("main", newPart("main sub"));
			_first.tUpdateByName(MAIN_PART, _mainPart);
			_formerPart = newPart(FORMER_PART_NAME);
			_second.tUpdateByName(PARTS, List.of(_formerPart));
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
		_part = _subpart = _formerPart = _mainPart = null;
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
	 * (a) A table without rows has nothing to transfer: the command is disabled until a row is added.
	 */
	public void testDisabledWithoutRows() throws Exception {
		FormControl form = newForm();
		RowSetTableControl table = new RowSetTableControl(new DefaultViewContext(_reactContext),
			form, new AttributeRowSetBinding(STEPS), List.of(), RowEditPolicy.ALL);
		table.init();
		assertTrue(form.enterEditMode());
		interaction(() -> List.copyOf(table.session().currentRows()).forEach(table::removeRow));
		CommandModel command = table.getTransferValuesCommand();
		assertTrue(command.isVisible());
		assertFalse(command.isExecutable());
		assertEquals("The reason.", label(com.top_logic.layout.view.I18NConstants.ERROR_TABLE_HAS_NO_ROWS),
			command.getTooltip());

		boolean[] announced = new boolean[1];
		command.addStateChangeListener(() -> announced[0] = true);
		interaction(table::addRow);
		assertTrue(command.isExecutable());
		assertEquals("What it does.", label(com.top_logic.layout.view.I18NConstants.TABLE_TRANSFER_VALUES.tooltip()),
			command.getTooltip());
		assertTrue("The button follows.", announced[0]);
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
		assertSame(_first, before);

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
		assertSame(_second, _selection.get());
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
	 * A context menu opened on a row acts on the stored object of the row, not on the one the row
	 * edits, with and without a selection channel being bound.
	 */
	public void testContextMenuTarget() throws Exception {
		List<ContextMenuTarget> reported = new ArrayList<>();
		_context = _context.withScope(ContextMenuTargetSink.class, reported::add);
		FormControl form = newForm();
		RowSetTableControl table = table(form, "ALL", "MULTI");
		assertTrue(form.enterEditMode());
		select(table, _first, _second);

		requestMenu(table, _first);
		assertEquals(new ContextMenuTarget(_first, Set.of(_first, _second)), reported.get(0));
		requestMenu(table, _third);
		assertEquals(ContextMenuTarget.only(_third), reported.get(1));

		switchOn(table);
		requestMenu(table, _first);
		assertEquals("While values are transferred, the selection is not that of the channel.",
			ContextMenuTarget.only(_first), reported.get(2));

		FormControl otherForm = newForm();
		RowSetTableControl unbound = table(otherForm, "ALL", "MULTI", "");
		assertTrue(otherForm.enterEditMode());
		requestMenu(unbound, _second);
		assertEquals(ContextMenuTarget.only(_second), reported.get(3));
	}

	/** Asks for a context menu on the row of the given entry, as the client does. */
	private void requestMenu(RowSetTableControl table, TLObject entry) {
		TableViewControl<TLObject> control = table.getTableControl();
		TableView<TLObject> view = control.getView();
		int index = view.rows(0, view.rowCount()).indexOf(row(table, entry));
		interaction(() -> control.executeClientCommand(TableViewControl.CMD_CONTEXT_MENU,
			Map.of(RowContextMenuArguments.ROW_ID, control.rowIdAt(index))));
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
		assertTrue(first.containsAll(List.of(NAME, TEXT, COUNT, DUE, DONE, PHASE, TAGS, NOTE, PARTS, MAIN_PART)));
		List<?> other = (List<?>) clientRow(table, _other).get(ROW_TRANSFER_CELLS);
		assertTrue(other.contains(TEXT));
		assertTrue(other.contains(MAIN_PART));
		assertFalse("The column refuses the row.", other.contains(NOTE));
		assertFalse("The column refuses the row.", other.contains(PARTS));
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

	/**
	 * (n) The parts of a composition reach the selected rows as copies: each row gets copies of
	 * its own, which are new objects with the values of the parts and replace the parts of the
	 * row; the row of the cell keeps its parts. The cell and the form show the change.
	 */
	public void testTransferComposition() throws Exception {
		FormControl form = newForm();
		RowSetTableControl table = table(form, "ALL", "SINGLE");
		assertTrue(form.enterEditMode());
		switchOn(table);
		select(table, _second, _third);

		transfer(table, _first, PARTS);
		assertEquals(List.of(info(2, 0)), _messages.shown());

		TLObject secondCopy = single(edited(table, _second).tValueByName(PARTS));
		TLObject thirdCopy = single(edited(table, _third).tValueByName(PARTS));
		assertCopy(_part, secondCopy);
		assertCopy(_part, thirdCopy);
		assertNotSame("Each row gets copies of its own.", secondCopy, thirdCopy);
		assertNotSame("The former part is replaced.", _formerPart, secondCopy);
		assertEquals(List.of(_part), resolved(edited(table, _first).tValueByName(PARTS)));
		assertEquals(List.of(_formerPart), _second.tValueByName(PARTS));

		BoundFieldModel cell = cellModel(table, _second, PARTS);
		assertEquals("The cell shows the copies.", List.of(secondCopy), cell.getValue());
		assertTrue(cell.isDirty());
		assertTrue(form.isDirty());
	}

	/**
	 * (o) The parts nested in a transferred part are copied as well.
	 */
	public void testTransferNestedParts() throws Exception {
		FormControl form = newForm();
		RowSetTableControl table = table(form, "ALL", "SINGLE");
		assertTrue(form.enterEditMode());
		switchOn(table);
		select(table, _second, _third);

		transfer(table, _first, PARTS);

		TLObject secondSub = single(single(edited(table, _second).tValueByName(PARTS)).tValueByName(SUBPARTS));
		TLObject thirdSub = single(single(edited(table, _third).tValueByName(PARTS)).tValueByName(SUBPARTS));
		assertCopy(_subpart, secondSub);
		assertCopy(_subpart, thirdSub);
		assertNotSame(secondSub, thirdSub);
		assertEquals(List.of(_subpart), _part.tValueByName(SUBPARTS));
	}

	/**
	 * (p) A part changed in the dialog of the cell, but not saved yet, is copied as it is edited.
	 */
	public void testTransferEditedParts() throws Exception {
		FormControl form = newForm();
		RowSetTableControl table = table(form, "ALL", "SINGLE");
		assertTrue(form.enterEditMode());
		switchOn(table);
		editInDialog(cellModel(table, _first, PARTS), parts -> single(parts).tUpdateByName(NAME, EDITED_NAME));
		select(table, _second);

		transfer(table, _first, PARTS);

		TLObject copy = single(edited(table, _second).tValueByName(PARTS));
		assertEquals(EDITED_NAME, copy.tValueByName(NAME));
		assertEquals("Not saved.", PART_NAME, _part.tValueByName(NAME));
	}

	/**
	 * (q) A copied part edited in the dialog of the row it was transferred to changes the copy
	 * only, not the part it was copied from.
	 */
	public void testEditCopiedPart() throws Exception {
		FormControl form = newForm();
		RowSetTableControl table = table(form, "ALL", "SINGLE");
		assertTrue(form.enterEditMode());
		switchOn(table);
		select(table, _second);
		transfer(table, _first, PARTS);

		editInDialog(cellModel(table, _second, PARTS), parts -> single(parts).tUpdateByName(NAME, EDITED_NAME));

		TLObject copy = single(edited(table, _second).tValueByName(PARTS));
		assertEquals(EDITED_NAME, copy.tValueByName(NAME));
		TLObject source = single(edited(table, _first).tValueByName(PARTS));
		assertEquals(PART_NAME, source.tValueByName(NAME));
		assertEquals(PART_NAME, _part.tValueByName(NAME));

		interaction(form::executeSave);
		TLObject stored = single(_second.tValueByName(PARTS));
		assertEquals(EDITED_NAME, stored.tValueByName(NAME));
		assertEquals(PART_NAME, _part.tValueByName(NAME));
	}

	/**
	 * (r) Saving the form stores the copies as parts of the rows they were transferred to, with
	 * their nested parts, and deletes the former parts of these rows; the parts copied stay with
	 * their row.
	 */
	public void testSaveTransferredParts() throws Exception {
		FormControl form = newForm();
		RowSetTableControl table = table(form, "ALL", "SINGLE");
		assertTrue(form.enterEditMode());
		switchOn(table);
		select(table, _second);
		transfer(table, _first, PARTS);

		interaction(form::executeSave);

		TLObject stored = single(_second.tValueByName(PARTS));
		assertFalse(stored.tTransient());
		assertCopy(_part, stored);
		TLObject storedSub = single(stored.tValueByName(SUBPARTS));
		assertFalse(storedSub.tTransient());
		assertCopy(_subpart, storedSub);
		assertFalse("The former part is deleted.", _formerPart.tValid());
		assertEquals(List.of(_part), _first.tValueByName(PARTS));
		assertEquals(List.of(_subpart), _part.tValueByName(SUBPARTS));
		assertEquals(PART_NAME, _part.tValueByName(NAME));
	}

	/**
	 * (s) Cancelling the form discards the copies: nothing is stored, the rows keep their parts.
	 */
	public void testCancelTransferredParts() throws Exception {
		int partsBefore = MetaElementUtil.getAllDirectInstancesOf(partType(), TLObject.class).size();
		FormControl form = newForm();
		RowSetTableControl table = table(form, "ALL", "SINGLE");
		assertTrue(form.enterEditMode());
		switchOn(table);
		select(table, _second, _third);
		transfer(table, _first, PARTS);

		interaction(form::executeCancel);

		assertEquals(List.of(_formerPart), _second.tValueByName(PARTS));
		assertTrue(_formerPart.tValid());
		assertEquals(List.of(), _third.tValueByName(PARTS));
		assertEquals(partsBefore, MetaElementUtil.getAllDirectInstancesOf(partType(), TLObject.class).size());

		// Saved after the cancel, the form stores nothing of the transfer.
		assertTrue(form.enterEditMode());
		interaction(form::executeSave);
		assertEquals(List.of(_formerPart), _second.tValueByName(PARTS));
		assertEquals(partsBefore, MetaElementUtil.getAllDirectInstancesOf(partType(), TLObject.class).size());
	}

	/**
	 * (t) A composition without parts empties the composition of the rows it is transferred to.
	 */
	public void testTransferEmptyComposition() throws Exception {
		FormControl form = newForm();
		RowSetTableControl table = table(form, "ALL", "SINGLE");
		assertTrue(form.enterEditMode());
		switchOn(table);
		select(table, _second);

		transfer(table, _third, PARTS);
		assertEquals(List.of(info(1, 0)), _messages.shown());
		assertEquals(List.of(), new ArrayList<>((Collection<?>) edited(table, _second).tValueByName(PARTS)));

		interaction(form::executeSave);
		assertEquals(List.of(), _second.tValueByName(PARTS));
		assertFalse(_formerPart.tValid());
	}

	/**
	 * (u) The part of a single-valued composition reaches the selected rows as a copy, nested
	 * parts included, and is stored with the form.
	 */
	public void testTransferSingleComposition() throws Exception {
		FormControl form = newForm();
		RowSetTableControl table = table(form, "ALL", "SINGLE");
		assertTrue(form.enterEditMode());
		switchOn(table);
		select(table, _second, _third);

		transfer(table, _first, MAIN_PART);
		assertEquals(List.of(info(2, 0)), _messages.shown());
		TLObject secondCopy = (TLObject) edited(table, _second).tValueByName(MAIN_PART);
		TLObject thirdCopy = (TLObject) edited(table, _third).tValueByName(MAIN_PART);
		assertCopy(_mainPart, secondCopy);
		assertCopy(_mainPart, thirdCopy);
		assertNotSame(secondCopy, thirdCopy);
		TLObject mainSub = single(_mainPart.tValueByName(SUBPARTS));
		assertCopy(mainSub, single(secondCopy.tValueByName(SUBPARTS)));

		interaction(form::executeSave);
		TLObject stored = (TLObject) _second.tValueByName(MAIN_PART);
		assertFalse(stored.tTransient());
		assertCopy(_mainPart, stored);
		assertSame(_mainPart, _first.tValueByName(MAIN_PART));
	}

	/**
	 * (v) The composition cell of a row that the row condition or the condition of the column
	 * refuses keeps its parts and is counted as skipped.
	 */
	public void testRefusedCompositionSkipped() throws Exception {
		FormControl form = newForm();
		RowSetTableControl table = table(form, "ALL", "SINGLE");
		assertTrue(form.enterEditMode());
		switchOn(table);
		select(table, _second, _fixed, _other);

		transfer(table, _first, PARTS);
		assertEquals(List.of(info(1, 2)), _messages.shown());
		assertCopy(_part, single(edited(table, _second).tValueByName(PARTS)));
		assertEquals(List.of(), edited(table, _fixed).tValueByName(PARTS));
		assertEquals(List.of(), edited(table, _other).tValueByName(PARTS));
	}

	/**
	 * (w) In a table whose rows are parts of each other, a part edited in its own row is copied
	 * as it is edited, also where it is nested in the transferred part.
	 */
	public void testTransferPartsEditedAsRows() throws Exception {
		TLObject container;
		TLObject child;
		TLObject grandchild;
		TLObject target;
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			grandchild = newPart("grandchild");
			child = newPart("child", grandchild);
			container = newPart("container", child);
			target = newPart("target");
			tx.commit();
		}
		List<TLObject> rows = List.of(container, child, grandchild, target);
		FormControl form = newForm();
		RowSetTableControl table = new RowSetTableControl(_context, form,
			new QueryRowSetBinding(() -> rows, partType(), List.of(), RemoveMode.NONE),
			List.of(column("<column attribute='" + NAME + "'/>"), column("<column attribute='" + SUBPARTS + "'/>")),
			RowEditPolicy.ALL);
		table.init();
		assertTrue(form.enterEditMode());
		switchOn(table);
		interaction(() -> cellModel(table, child, NAME).setValue("child edited"));
		interaction(() -> cellModel(table, grandchild, NAME).setValue("grandchild edited"));
		select(table, target);

		transfer(table, container, SUBPARTS);

		TLObject childCopy = single(edited(table, target).tValueByName(SUBPARTS));
		assertEquals("child edited", childCopy.tValueByName(NAME));
		TLObject grandchildCopy = single(childCopy.tValueByName(SUBPARTS));
		assertNotSame(grandchild, grandchildCopy);
		assertEquals("grandchild edited", grandchildCopy.tValueByName(NAME));
	}

	/**
	 * Edits the parts of the given composition cell in its dialog and confirms the dialog.
	 */
	private void editInDialog(BoundFieldModel cell, Consumer<List<TLObject>> edit) {
		DialogCellModel composition = (DialogCellModel) cell;
		EditorSession dialog = new CompositionEditing(composition).open(composition, true);
		RowSetTableControl dialogTable = (RowSetTableControl) dialog.createEditor(_reactContext, () -> {
			// No dialog to close.
		});
		interaction(() -> edit.accept(dialogTable.session().currentRows()));
		interaction(() -> assertTrue(dialog.apply()));
	}

	/**
	 * Checks that the given object is a copy of the given part: another object with the same name.
	 */
	private static void assertCopy(TLObject part, TLObject copy) {
		assertNotNull(copy);
		assertNotSame(part, copy);
		assertFalse("Not the part itself.", copy.equals(part));
		assertEquals(part.tValueByName(NAME), copy.tValueByName(NAME));
	}

	/** The single object in the given value, a collection. */
	private static TLObject single(Object value) {
		Collection<?> collection = (Collection<?>) value;
		assertEquals(1, collection.size());
		return (TLObject) collection.iterator().next();
	}

	/** The given objects with each overlay replaced by the object it edits. */
	private static List<Object> resolved(Object value) {
		List<Object> result = new ArrayList<>();
		for (Object element : (Collection<?>) value) {
			result.add(element instanceof TLObjectOverlay overlay ? overlay.getBase() : element);
		}
		return result;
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
			+ "<column attribute='" + PARTS + "'>"
			+ "<can-update>$row.get(" + entry + GROUP + "`) != '" + GROUP_B + "'</can-update>"
			+ "</column>"
			+ "<column attribute='" + MAIN_PART + "'/>"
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

	private static TLObject newPart(String name, TLObject... subparts) {
		TLObject result = DynamicModelService.getFactoryFor(TRANSFER_MODULE).createObject(partType());
		result.tUpdateByName(NAME, name);
		result.tUpdateByName(SUBPARTS, List.of(subparts));
		return result;
	}

	private static TLClass partType() {
		return (TLClass) TLModelUtil.findType(PART);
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

	private static String label(ResKey key) {
		return Resources.getInstance().getString(key);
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
