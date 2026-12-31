/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.table;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Stream;

import junit.framework.Test;

import test.com.top_logic.layout.view.form.RecordingErrorSink;
import test.com.top_logic.layout.view.form.RecordingScope;
import test.com.top_logic.layout.view.form.TestFormLocking;
import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.base.locking.LockService;
import com.top_logic.base.locking.handler.DefaultLockHandler;
import com.top_logic.base.locking.token.Token;
import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.json.JSON;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.button.ReactButtonControl;
import com.top_logic.layout.react.control.form.FieldValueArguments;
import com.top_logic.layout.react.control.form.ReactCheckboxControl;
import com.top_logic.layout.react.control.form.ReactCompactFieldControl;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.control.form.ReactNumberInputControl;
import com.top_logic.layout.react.control.form.ReactTextInputControl;
import com.top_logic.layout.react.control.layout.ReactFormFieldChromeControl;
import com.top_logic.layout.react.control.layout.ReactStackControl;
import com.top_logic.layout.react.control.overlay.DialogHandle;
import com.top_logic.layout.react.control.overlay.DialogManager;
import com.top_logic.layout.react.control.overlay.DialogResult;
import com.top_logic.layout.react.control.overlay.DialogResultHandler;
import com.top_logic.layout.react.control.select.ReactDropdownSelectControl;
import com.top_logic.layout.react.control.table.CellControlFactory;
import com.top_logic.layout.react.control.table.ExpandArguments;
import com.top_logic.layout.react.control.table.SearchArguments;
import com.top_logic.layout.react.control.table.SortArguments;
import com.top_logic.layout.react.control.table.TableViewControl;
import com.top_logic.layout.react.dirty.StateHandler;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.state.DropdownSelectState;
import com.top_logic.layout.react.state.FieldState;
import com.top_logic.layout.react.state.FormFieldState;
import com.top_logic.layout.react.state.TypingFieldState;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.I18NConstants;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.element.TableElement;
import com.top_logic.layout.view.element.TreeTableElement;
import com.top_logic.layout.view.form.BoundFieldModel;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.form.FormControl;
import com.top_logic.layout.view.form.FunctionFieldModel;
import com.top_logic.model.TLObject;
import com.top_logic.model.listen.ModelScope;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.table.CellContent;
import com.top_logic.table.Column;
import com.top_logic.table.Row;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests that a cell edited in place keeps a value a constraint of the model rejects and shows the
 * reason as its error, whatever kind of input the value is entered with.
 */
@SuppressWarnings("javadoc")
public class TestInPlaceRejection extends AbstractModelAccessTest {

	private static final String TABLE = "table";

	private static final String TREE_TABLE = "tree-table";

	/** The channel of the objects the table has a row for. */
	private static final String ENTRIES_CHANNEL = "entries";

	/** The type with the constraints, see <code>TestViewRejectedValue.model.xml</code>. */
	private static final String ENTRY = "TestViewRejectedValue:Entry";

	/** Rejects a text containing a blank. */
	private static final String TEXT = "text";

	/** Rejects a number above 100. */
	private static final String AMOUNT = "amount";

	/** Rejects {@code true}. */
	private static final String FLAG = "flag";

	/** Rejects the object itself. */
	private static final String PARTNER = "partner";

	/** Rejects the object itself among others. */
	private static final String FRIENDS = "friends";

	/** The column editing the {@link #TEXT} in a dialog. */
	private static final String LONG_TEXT = "longText";

	private static final String NAME = "name";

	/** The {@link #NAME} of an object whose cells are not edited. */
	private static final String FROZEN = "frozen";

	/** State property of a table holding its rows. */
	private static final String ROWS = "rows";

	/** Property of a row holding its cells by the names of their columns. */
	private static final String CELLS = "cells";

	/** Property of a cell holding the ID of its control. */
	private static final String CONTROL_ID = "controlId";

	private static final String STRING = "tl.core:String";

	private SSEUpdateQueue _queue;

	private RecordingDialogManager _dialogs;

	private ViewChannel _entries;

	private RecordingErrorSink _messages;

	private ViewContext _context;

	private List<ReactControl> _controls;

	private TLObject _entry;

	private TLObject _other;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_entry = newObject(ENTRY, "first");
		_other = newObject(ENTRY, "second");
		_messages = new RecordingErrorSink();
		_queue = new SSEUpdateQueue();
		_dialogs = new RecordingDialogManager();
		_queue.setDialogManager(_dialogs);
		ModelScope scope = new RecordingScope();
		_context = new DefaultViewContext(
			new DefaultReactContext("", "test", _queue, new ReactWindowRegistry("test")) {
				@Override
				public ModelScope getModelScope() {
					return scope;
				}
			}).withErrorSink(_messages);
		_entries = new DefaultViewChannel(ENTRIES_CHANNEL);
		_entries.set(List.of(_entry, _other));
		_context.registerChannel(ENTRIES_CHANNEL, _entries);
		_controls = new ArrayList<>();
	}

	@Override
	protected Person initialUser() {
		// Bypasses the model access rights: the tests are about the constraints.
		return _root;
	}

	@Override
	protected void tearDown() throws Exception {
		for (ReactControl control : _controls) {
			control.cleanupTree();
		}
		_controls = null;
		_context = null;
		_entries = null;
		_dialogs = null;
		_queue = null;
		_messages = null;
		_entry = null;
		_other = null;
		super.tearDown();
	}

	/** What is typed into a cell is sent only when the edit is finished, not in a typing pause. */
	public void testTypedValueHeldBack() throws Exception {
		assertHeldBack(cell(TEXT));
		assertHeldBack(cell(AMOUNT));

		// The dialog has buttons of its own, its input reports as that of a form.
		TableViewControl<Object> table = displayedTable();
		click(opener(compact(table, _entry)));
		assertNotEquals(Boolean.TRUE, state(dialogInput()).get(TypingFieldState.SEND_VALUE_ON_BLUR__PROP));
	}

	/** The input within a control composed of several is reached as well. */
	public void testTypedValueOfAWrappedInputHeldBack() {
		ColumnType type = ColumnType.of(TLModelUtil.findType(model(), STRING), false);
		ValueCellEditing editing = new ValueCellEditing(type, row -> "stored", (row, entered) -> {
			// Not written by this test.
		}, row -> true) {
			@Override
			public ReactControl createControl(ReactContext context, Object row, BoundFieldModel model) {
				return new ReactStackControl(context, List.of(super.createControl(context, row, model)));
			}
		};
		ReactFormFieldChromeControl cell = create(
			new ColumnSetup(TEXT, I18NConstants.CELL_VALUE_NOT_SAVED, type, row -> "stored", null,
				ColumnBinding.TYPE_DERIVED, 0, editing, null, null, false)
					.buildInPlaceColumn(row -> fail("Nothing was written."),
						DefaultLockHandler.newInstance(Token.DEFAULT_OPERATION), null, new CellRejections(null),
						new CellCommands(null))
					.renderCell(_entry));
		assertTrue(cell.getField() instanceof ReactStackControl);
		assertHeldBack(descendants(cell, ReactTextInputControl.class).get(0));
	}

	private static void assertHeldBack(ReactFormFieldControl input) {
		assertEquals(Boolean.TRUE, state(input).get(TypingFieldState.SEND_VALUE_ON_BLUR__PROP));
	}

	/** A rejected text stays until a valid one is entered. */
	public void testText() throws Exception {
		ReactTextInputControl field = (ReactTextInputControl) cell(TEXT);
		enter(field, "ab");
		assertAccepted(field, TEXT, "ab", "ab");

		enter(field, "a b");
		assertRejected(field, TEXT, "ab", "a b", "No blank allowed.");

		// Rejected again: another text, and the same one.
		enter(field, "a b c");
		assertRejected(field, TEXT, "ab", "a b c", "No blank allowed.");
		enter(field, "a b c");
		assertRejected(field, TEXT, "ab", "a b c", "No blank allowed.");

		enter(field, "abc");
		assertAccepted(field, TEXT, "abc", "abc");

		// The stored value withdraws the rejected one.
		enter(field, "a b");
		assertRejected(field, TEXT, "abc", "a b", "No blank allowed.");
		enter(field, "abc");
		assertAccepted(field, TEXT, "abc", "abc");
	}

	/** A rejected number stays, also where a text that is no number follows. */
	public void testNumber() throws Exception {
		ReactNumberInputControl field = (ReactNumberInputControl) cell(AMOUNT);
		enter(field, "7");
		assertAccepted(field, AMOUNT, 7L, "7");

		enter(field, "500");
		assertRejected(field, AMOUNT, 7L, "500", "At most 100.");

		enter(field, "abc");
		assertEquals("abc", state(field).get(FieldState.VALUE__PROP));
		assertNotNull(field.getFieldModel().getInputError());
		assertFalse(errorText(field).contains("At most 100."));

		enter(field, "500");
		assertRejected(field, AMOUNT, 7L, "500", "At most 100.");

		enter(field, "8");
		assertAccepted(field, AMOUNT, 8L, "8");
	}

	/** A box whose state is rejected stays in that state. */
	public void testCheckbox() throws Exception {
		ReactCheckboxControl field = (ReactCheckboxControl) cell(FLAG);
		enter(field, false);
		assertAccepted(field, FLAG, false, false);

		enter(field, true);
		assertRejected(field, FLAG, false, true, "Must not be set.");

		enter(field, false);
		assertAccepted(field, FLAG, false, false);
	}

	/** A rejected choice stays chosen. */
	public void testChoice() throws Exception {
		ReactDropdownSelectControl field = (ReactDropdownSelectControl) cell(PARTNER);
		field.executeClientCommand(ReactDropdownSelectControl.CMD_LOAD_OPTIONS, Map.of());

		choose(field, "second");
		assertChosen(field, "second");
		assertSame(_other, _entry.tValueByName(PARTNER));
		assertNoError(field);

		choose(field, "first");
		assertChosen(field, "first");
		assertSame("The rejected choice is not stored.", _other, _entry.tValueByName(PARTNER));
		assertError(field, PARTNER, "Not its own partner.");

		choose(field, "second");
		assertChosen(field, "second");
		assertSame(_other, _entry.tValueByName(PARTNER));
		assertNoError(field);
	}

	/** Discarding the rejected input shows the stored value. */
	public void testDiscard() throws Exception {
		ReactFormFieldControl text = cell(TEXT);
		enter(text, "ab");
		enter(text, "a b");
		text.getFieldModel().discardRejectedInput();
		assertAccepted(text, TEXT, "ab", "ab");

		ReactFormFieldControl amount = cell(AMOUNT);
		enter(amount, "7");
		enter(amount, "500");
		enter(amount, "abc");
		amount.getFieldModel().discardRejectedInput();
		assertAccepted(amount, AMOUNT, 7L, "7");
	}

	/** A rejected choice of several objects stays, and Escape takes it back. */
	public void testMultipleChoice() throws Exception {
		TableViewControl<Object> table = displayedTable();
		ReactDropdownSelectControl field = (ReactDropdownSelectControl) input(table, _entry, FRIENDS);
		field.executeClientCommand(ReactDropdownSelectControl.CMD_LOAD_OPTIONS, Map.of());

		choose(field, "second");
		assertEquals(List.of(_other), List.copyOf((Collection<?>) _entry.tValueByName(FRIENDS)));

		field = (ReactDropdownSelectControl) input(table, _entry, FRIENDS);
		field.executeClientCommand(ReactDropdownSelectControl.CMD_LOAD_OPTIONS, Map.of());
		choose(field, "second", "first");
		assertChosen(field, "first", "second");
		assertEquals(List.of(_other), List.copyOf((Collection<?>) _entry.tValueByName(FRIENDS)));
		assertError(field, FRIENDS, "Not its own friend.");

		enter(input(table, _other, TEXT), "valid");
		field = (ReactDropdownSelectControl) input(table, _entry, FRIENDS);
		assertChosen(field, "first", "second");
		assertError(field, FRIENDS, "Not its own friend.");

		escape(table, _entry, FRIENDS);
		assertChosen(field, "second");
		assertNoError(field);
	}

	/** A text rejected when the dialog it is edited in is confirmed stays in the cell. */
	public void testLongText() throws Exception {
		TableViewControl<Object> table = displayedTable();
		enter(input(table, _entry, TEXT), "ab");

		confirmInDialog(compact(table, _entry), "a b");
		assertLongText(table, "a b", true);
		assertEquals("ab", _entry.tValueByName(TEXT));

		enter(input(table, _other, TEXT), "valid");
		assertLongText(table, "a b", true);

		// The dialog offers the rejected text for correction.
		click(opener(compact(table, _entry)));
		assertEquals("a b", state(dialogInput()).get(FieldState.VALUE__PROP));
		click(dialogButtons().get(0));
		assertLongText(table, "a b", true);

		escape(table, _entry, LONG_TEXT);
		assertLongText(table, "ab", false);

		confirmInDialog(compact(table, _entry), "a b");
		confirmInDialog(compact(table, _entry), "abc");
		assertLongText(table, "abc", false);
		assertEquals("abc", _entry.tValueByName(TEXT));
	}

	/**
	 * The input of a cell stays while another cell is written, so that what the user enters meanwhile
	 * arrives.
	 */
	public void testInputKept() throws Exception {
		TableViewControl<Object> table = displayedTable();
		ReactFormFieldControl edited = input(table, _entry, TEXT);
		ReactFormFieldControl written = input(table, _other, AMOUNT);

		enter(written, "5");
		assertSame(edited, input(table, _entry, TEXT));
		assertSame("The written cell keeps the focus as well.", written, input(table, _other, AMOUNT));
		assertEquals("5", state(written).get(FieldState.VALUE__PROP));

		enter(edited, "ab");
		assertAccepted(input(table, _entry, TEXT), TEXT, "ab", "ab");

		table.executeClientCommand(TableViewControl.CMD_SORT,
			Map.of(SortArguments.COLUMN, NAME, SortArguments.DIRECTION, "desc"));
		_entries.set(List.of(newObject(ENTRY, "third"), _other, _entry));
		assertSame(edited, input(table, _entry, TEXT));
	}

	/** A kept input shows what was stored by someone else. */
	public void testKeptInputShowsStoredValue() throws Exception {
		TableViewControl<Object> table = displayedTable();
		ReactFormFieldControl text = input(table, _entry, TEXT);
		ReactFormFieldControl amount = input(table, _entry, AMOUNT);
		ReactFormFieldControl flag = input(table, _entry, FLAG);
		ReactDropdownSelectControl partner = (ReactDropdownSelectControl) input(table, _entry, PARTNER);
		enter(text, "ab");

		store(_entry, TEXT, "foreign");
		store(_entry, AMOUNT, 9L);
		store(_entry, FLAG, false);
		store(_entry, PARTNER, _other);
		table.refreshData();

		assertSame(text, input(table, _entry, TEXT));
		assertAccepted(text, TEXT, "foreign", "foreign");
		assertSame(amount, input(table, _entry, AMOUNT));
		assertAccepted(amount, AMOUNT, 9L, "9");
		assertSame(flag, input(table, _entry, FLAG));
		assertAccepted(flag, FLAG, false, false);
		assertSame(partner, input(table, _entry, PARTNER));
		assertChosen(partner, "second");
	}

	/**
	 * An input is updated without writing anything: with the value and the options of the object its
	 * row is represented by now, which the next input is written to.
	 */
	public void testInputFollowsReplacedRow() {
		Map<Object, Object> written = new HashMap<>();
		List<Object> reported = new ArrayList<>();
		ColumnType type = ColumnType.of(TLModelUtil.findType(model(), ENTRY), false);
		Column<Object, ?> column = inPlaceColumn(type, written::put, reported::add,
			new ValueCellEditing.Options(row -> (List<?>) ((Map<?, ?>) row).get(FRIENDS), true),
			new CellRejections(row -> ((Map<?, ?>) row).get(NAME)));
		Map<String, Object> row = Map.of(NAME, "a", TEXT, _entry, FRIENDS, List.of(_entry));
		ReactFormFieldChromeControl cell = create(column.renderCell(row));
		cell.attach();
		ReactDropdownSelectControl field = (ReactDropdownSelectControl) input(cell);
		field.executeClientCommand(ReactDropdownSelectControl.CMD_LOAD_OPTIONS, Map.of());
		assertChosen(field, "first");

		Map<String, Object> same = Map.of(NAME, "a", TEXT, _other, FRIENDS, List.of(_entry, _other));
		assertTrue(column.updateCell(same, cell));
		assertEquals(Map.of(), written);
		assertChosen(field, "second");

		field.executeClientCommand(ReactDropdownSelectControl.CMD_LOAD_OPTIONS, Map.of());
		assertEquals(2, ((List<?>) state(field).get(DropdownSelectState.OPTIONS__PROP)).size());
		choose(field, "first");
		assertEquals(Map.of(same, _entry), written);
		assertEquals(List.of(same), reported);
	}

	/** A cell is not updated but built again where it must show something else than the input. */
	public void testCellNotUpdated() throws Exception {
		ColumnType type = ColumnType.of(TLModelUtil.findType(model(), ENTRY), false);
		Column<Object, ?> column = inPlaceColumn(type, (row, value) -> {
			throw new TopLogicException(I18NConstants.CELL_VALUE_NOT_SAVED);
		}, row -> fail("Nothing was written."), new ValueCellEditing.Options(row -> List.of(_entry, _other), true),
			new CellRejections(null));
		Map<String, Object> row = Map.of(TEXT, _entry);
		ReactFormFieldChromeControl cell = create(column.renderCell(row));
		assertTrue(column.updateCell(row, cell));

		assertFalse("Not readable.", column.updateCell(Map.of(TEXT, ColumnProviderService.UNREADABLE), cell));
		assertFalse("Not the input.", column.updateCell(row, input(cell)));

		TLObject deletedRow = newObject(ENTRY, "third");
		delete(deletedRow);
		assertFalse("A deleted object is not read.", column.updateCell(deletedRow, cell));

		ReactDropdownSelectControl field = (ReactDropdownSelectControl) input(cell);
		field.executeClientCommand(ReactDropdownSelectControl.CMD_LOAD_OPTIONS, Map.of());
		choose(field, "second");
		assertTrue("The rejected choice stays.", column.updateCell(row, cell));
		assertChosen(field, "second");
		delete(_other);
		assertFalse("The rejected choice is gone.", column.updateCell(row, cell));
	}

	/** A column editing the {@link #TEXT} entry of its rows, which are maps. */
	private static Column<Object, ?> inPlaceColumn(ColumnType type, BiConsumer<Object, Object> update,
			Consumer<Object> written, ValueCellEditing.Options options, CellRejections rejections) {
		Function<Object, Object> value = row -> ((Map<?, ?>) row).get(TEXT);
		ValueCellEditing editing = new ValueCellEditing(type, value, (row, entered) -> update.accept(row, entered),
			row -> true, options);
		return new ColumnSetup(TEXT, I18NConstants.CELL_VALUE_NOT_SAVED, type, value, null,
			ColumnBinding.TYPE_DERIVED, 0, editing, null, null, false)
				.buildInPlaceColumn(written, DefaultLockHandler.newInstance(Token.DEFAULT_OPERATION), null, rejections,
					new CellCommands(null));
	}

	/** A rejected input the object holds by now is no longer rejected. */
	public void testRejectedValueStoredMeanwhile() {
		Object[] stored = { "stored" };
		FunctionFieldModel model = new FunctionFieldModel(_entry, object -> stored[0], (object, value) -> {
			throw new TopLogicException(I18NConstants.CELL_VALUE_NOT_SAVED);
		});
		model.setRejectionReason(failure -> I18NConstants.CELL_VALUE_NOT_SAVED);
		model.setValue("rejected");
		model.rebind(_entry);
		assertEquals("rejected", model.getValue());
		assertNotNull(model.getInputError());

		stored[0] = "rejected";
		model.rebind(_entry);
		assertNull(model.getInputError());
		assertNull(model.getRejection());
		stored[0] = "other";
		model.rebind(_entry);
		assertEquals("other", model.getValue());
	}

	/** A cell the user may no longer write is built again, and the cells of a row that is gone are disposed. */
	public void testInputNotKept() throws Exception {
		TableViewControl<Object> table = displayedTable();
		ReactFormFieldControl text = input(table, _entry, TEXT);
		ReactFormFieldControl other = input(table, _other, TEXT);

		store(_entry, NAME, FROZEN);
		table.refreshData();
		assertNull("Disposed.", _queue.getControl(text.getID()));
		assertSame(other, _queue.getControl(other.getID()));

		_entries.set(List.of(_entry));
		assertNull("Disposed.", _queue.getControl(other.getID()));

		store(_entry, NAME, "first");
		table.refreshData();
		enter(input(table, _entry, TEXT), "ab");
		assertAccepted(input(table, _entry, TEXT), TEXT, "ab", "ab");
	}

	/** Writing another cell leaves the rejected inputs in their cells. */
	public void testOtherCellWritten() throws Exception {
		TableViewControl<Object> table = displayedTable();
		enter(input(table, _entry, TEXT), "ab");
		enter(input(table, _entry, TEXT), "a b");
		enter(input(table, _entry, FLAG), true);
		enter(input(table, _entry, AMOUNT), "abc");
		ReactFormFieldControl before = input(table, _entry, TEXT);

		// In the same row, and in another one.
		enter(input(table, _other, AMOUNT), "5");
		enter(input(table, _other, TEXT), "valid");

		ReactFormFieldControl text = input(table, _entry, TEXT);
		assertSame("The input stays.", before, text);
		assertRejected(text, TEXT, "ab", "a b", "No blank allowed.");
		assertRejected(input(table, _entry, FLAG), FLAG, _entry.tValueByName(FLAG), true, "Must not be set.");
		assertNotParsed(input(table, _entry, AMOUNT));
		assertNoError(input(table, _other, TEXT));
		assertNoError(input(table, _other, FLAG));
		assertNoError(input(table, _other, AMOUNT));

		// The rebuilt cell goes on as the one before.
		enter(text, "abc");
		assertAccepted(input(table, _entry, TEXT), TEXT, "abc", "abc");
		assertNotParsed(input(table, _entry, AMOUNT));
		enter(input(table, _entry, AMOUNT), "500");
		enter(input(table, _entry, AMOUNT), "abc");
		enter(input(table, _other, TEXT), "other");
		assertNotParsed(input(table, _entry, AMOUNT));
		enter(input(table, _entry, AMOUNT), "8");
		assertAccepted(input(table, _entry, AMOUNT), AMOUNT, 8L, "8");
	}

	/** The cell of every kind of input shows its stored value after Escape, also after a rebuild. */
	public void testEscape() throws Exception {
		TableViewControl<Object> table = displayedTable();
		enter(input(table, _entry, TEXT), "ab");
		enter(input(table, _entry, AMOUNT), "7");
		enter(input(table, _entry, FLAG), false);
		ReactFormFieldChromeControl cell = cell(table, _entry, TEXT);
		assertFalse("Nothing to discard.", discardable(cell));
		assertFalse(cell.scriptingCommandState(ReactFormFieldChromeControl.DISCARD_INPUT_COMMAND).isExecutable());

		enter(input(table, _entry, TEXT), "a b");
		enter(input(table, _entry, AMOUNT), "500");
		enter(input(table, _entry, AMOUNT), "abc");
		enter(input(table, _entry, FLAG), true);
		assertTrue(cell.scriptingCommandState(ReactFormFieldChromeControl.DISCARD_INPUT_COMMAND).isExecutable());

		escape(table, _entry, TEXT);
		assertSame("The cell stays, and with it the focus.", cell, cell(table, _entry, TEXT));
		assertAccepted(input(table, _entry, TEXT), TEXT, "ab", "ab");

		enter(input(table, _other, TEXT), "valid");
		assertAccepted(input(table, _entry, TEXT), TEXT, "ab", "ab");

		escape(table, _entry, AMOUNT);
		escape(table, _entry, FLAG);
		assertAccepted(input(table, _entry, AMOUNT), AMOUNT, 7L, "7");
		assertAccepted(input(table, _entry, FLAG), FLAG, false, false);

		enter(input(table, _other, TEXT), "other");
		assertAccepted(input(table, _entry, AMOUNT), AMOUNT, 7L, "7");
		assertAccepted(input(table, _entry, FLAG), FLAG, false, false);
	}

	/** A rejected input belongs to its row, wherever the row is displayed. */
	public void testRejectionFollowsTheRow() throws Exception {
		TableViewControl<Object> table = displayedTable();
		enter(input(table, _entry, TEXT), "a b");
		enter(input(table, _entry, AMOUNT), "abc");

		table.executeClientCommand(TableViewControl.CMD_SORT,
			Map.of(SortArguments.COLUMN, NAME, SortArguments.DIRECTION, "desc"));
		assertEquals(List.of(_other, _entry), displayedRows(table));
		assertRejected(input(table, _entry, TEXT), TEXT, null, "a b", "No blank allowed.");
		assertNotParsed(input(table, _entry, AMOUNT));
		assertNoError(input(table, _other, TEXT));

		TLObject added = newObject(ENTRY, "third");
		_entries.set(List.of(added, _entry, _other));
		assertEquals(List.of(added, _other, _entry), displayedRows(table));
		assertRejected(input(table, _entry, TEXT), TEXT, null, "a b", "No blank allowed.");
		assertNoError(input(table, added, TEXT));
		assertNoError(input(table, _other, TEXT));

		// Filtered out and back again, with the cells of the row gone meanwhile.
		table.executeClientCommand(TableViewControl.CMD_SEARCH, Map.of(SearchArguments.TERM, "third"));
		assertEquals(List.of(added), displayedRows(table));
		_entries.set(List.of(added, _other, _entry));
		table.executeClientCommand(TableViewControl.CMD_SEARCH, Map.of(SearchArguments.TERM, ""));
		assertRejected(input(table, _entry, TEXT), TEXT, null, "a b", "No blank allowed.");
		assertNotParsed(input(table, _entry, AMOUNT));
	}

	/** The rejected inputs of a row that is gone are forgotten. */
	public void testRowGone() throws Exception {
		TableViewControl<Object> table = displayedTable();
		enter(input(table, _entry, TEXT), "a b");
		enter(input(table, _entry, AMOUNT), "abc");

		_entries.set(List.of(_other));
		_entries.set(List.of(_entry, _other));

		assertAccepted(input(table, _entry, TEXT), TEXT, null, null);
		assertNoError(input(table, _entry, AMOUNT));
	}

	/** In a tree, the rejected input of a row stays also while the row is below a collapsed one. */
	public void testTree() throws Exception {
		checkTree(true);
		checkTree(false);
	}

	private void checkTree(boolean finite) throws Exception {
		TLObject child = newObject(ENTRY, "child");
		store(_entry, FRIENDS, List.of(child));
		_entries.set(List.of(_entry, _other));
		TableViewControl<Object> table = tree(finite);
		assertEquals(List.of(_entry, child, _other), displayedRows(table));
		enter(input(table, child, TEXT), "a b");
		enter(input(table, _other, TEXT), "a b");
		enter(input(table, _entry, TEXT), "valid");
		assertEquals("a b", state(input(table, child, TEXT)).get(FieldState.VALUE__PROP));

		expand(table, _entry, false);
		assertEquals(List.of(_entry, _other), displayedRows(table));
		enter(input(table, _entry, TEXT), "other");
		expand(table, _entry, true);
		assertEquals("a b", state(input(table, child, TEXT)).get(FieldState.VALUE__PROP));

		_entries.set(List.of(_entry));
		_entries.set(List.of(_other, _entry));
		assertEquals(List.of(_other, _entry, child), displayedRows(table));
		assertEquals("a b", state(input(table, child, TEXT)).get(FieldState.VALUE__PROP));
		assertNoError(input(table, _other, TEXT));
	}

	private static void expand(TableViewControl<Object> table, TLObject row, boolean expanded) {
		Map<?, ?> displayed =
			(Map<?, ?>) ((List<?>) state(table).get(ROWS)).get(displayedRows(table).indexOf(row));
		table.executeClientCommand(TableViewControl.CMD_EXPAND,
			Map.of(ExpandArguments.ROW_ID, displayed.get("id"), ExpandArguments.EXPANDED, expanded));
	}

	/** What is remembered of the rejected inputs. */
	public void testForgotten() throws Exception {
		CellRejections rejections = new CellRejections(null);
		TLObject deleted = newObject(ENTRY, "third");
		for (TLObject row : List.of(_entry, _other, deleted)) {
			FunctionFieldModel model = rejectingModel(row, "stored");
			rejections.follow(TEXT, row, model);
			assertEquals("Only a rejected input is remembered.", row == _entry, rejections.isEmpty());
			model.setValue("rejected");
			assertFalse(rejections.isEmpty());
		}

		delete(deleted);
		rejections.retainRows(keys -> {
			assertEquals("A deleted row is not asked for.", Set.of(_entry, _other), keys);
			return Set.of(_entry);
		});
		rejections.retainRows(keys -> {
			assertEquals(Set.of(_entry), keys);
			return keys;
		});

		FunctionFieldModel rebuilt = rejectingModel(_entry, "stored");
		rejections.follow(TEXT, _entry, rebuilt);
		assertEquals("rejected", rebuilt.getValue());
		rebuilt.discardRejectedInput();
		assertTrue(rejections.isEmpty());
		rejections.retainRows(keys -> {
			throw new AssertionError("Nothing to look for.");
		});
	}

	/** A row computed anew with each update takes its rejected input along by its key. */
	public void testRowKey() {
		CellRejections rejections = new CellRejections(row -> ((Map<?, ?>) row).get(NAME));
		Map<String, String> row = Map.of(NAME, "a", AMOUNT, "1");
		FunctionFieldModel model = rejectingModel(row, "stored");
		rejections.follow(TEXT, row, model);
		model.setValue("rejected");

		Map<String, String> same = Map.of(NAME, "a", AMOUNT, "2");
		rejections.retainRows(keys -> Set.of(rejections.key(same)));
		FunctionFieldModel rebuilt = rejectingModel(same, "stored");
		rejections.follow(TEXT, same, rebuilt);
		assertEquals("rejected", rebuilt.getValue());
	}

	/** A value stored by someone else replaces the rejected one only if it is the same. */
	public void testStoredBySomeoneElse() throws Exception {
		TableViewControl<Object> table = displayedTable();
		enter(input(table, _entry, TEXT), "a b");

		store(_entry, TEXT, "foreign");
		enter(input(table, _other, AMOUNT), "1");
		assertRejected(input(table, _entry, TEXT), TEXT, "foreign", "a b", "No blank allowed.");
		escape(table, _entry, TEXT);
		assertAccepted(input(table, _entry, TEXT), TEXT, "foreign", "foreign");

		CellRejections rejections = new CellRejections(null);
		FunctionFieldModel model = rejectingModel(_entry, "stored");
		rejections.follow(TEXT, _entry, model);
		model.setValue("rejected");
		FunctionFieldModel rebuilt = rejectingModel(_entry, "rejected");
		rejections.follow(TEXT, _entry, rebuilt);
		assertNull(rebuilt.getInputError());
		assertEquals("rejected", rebuilt.getValue());
		assertTrue(rejections.isEmpty());
	}

	/** The rejected input ends when the user may no longer write the cell. */
	public void testNoLongerWritable() throws Exception {
		TableViewControl<Object> table = displayedTable();
		enter(input(table, _entry, TEXT), "a b");

		store(_entry, NAME, FROZEN);
		enter(input(table, _other, TEXT), "valid");
		assertFalse("The cell is not edited.", state(table).toString().contains("a b"));

		store(_entry, NAME, "first");
		enter(input(table, _other, TEXT), "other");
		assertAccepted(input(table, _entry, TEXT), TEXT, null, null);
	}

	/** The rejected input is not shown to a user who lost the right to read the value. */
	public void testNoLongerReadable() {
		Object[] value = { "stored" };
		ColumnType type = ColumnType.of(TLModelUtil.findType(model(), STRING), false);
		ValueCellEditing editing = new ValueCellEditing(type, row -> value[0], (row, entered) -> {
			throw new TopLogicException(I18NConstants.CELL_VALUE_NOT_SAVED);
		}, row -> true);
		CellRejections rejections = new CellRejections(null);
		Column<Object, ?> column = new ColumnSetup(TEXT, I18NConstants.CELL_VALUE_NOT_SAVED, type, row -> value[0],
			null, ColumnBinding.TYPE_DERIVED, 0, editing, null, null, false)
				.buildInPlaceColumn(row -> fail("Nothing was written."),
					DefaultLockHandler.newInstance(Token.DEFAULT_OPERATION), null, rejections,
					new CellCommands(null));
		enter(input(create(column.renderCell(_entry))), "rejected");
		assertEquals("rejected", state(input(create(column.renderCell(_entry)))).get(FieldState.VALUE__PROP));

		value[0] = ColumnProviderService.UNREADABLE;
		column.renderCell(_entry);
		assertTrue(rejections.isEmpty());

		value[0] = "stored";
		assertEquals("stored", state(input(create(column.renderCell(_entry)))).get(FieldState.VALUE__PROP));
	}

	/** While someone else holds the lock, the cell shows the stored value, also after a rejection. */
	public void testLockedAfterRejection() throws Exception {
		ReactFormFieldControl field = cell(TEXT);
		enter(field, "ab");
		enter(field, "a b");

		FormControl form = new FormControl(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")), _entry,
			"no model", DefaultLockHandler.newInstance(Token.DEFAULT_OPERATION));
		_controls.add(form);
		assertTrue(form.enterEditMode());

		assertEquals("a b", state(field).get(FieldState.VALUE__PROP));

		enter(field, "abc");

		assertEquals("ab", _entry.tValueByName(TEXT));
		assertEquals("ab", state(field).get(FieldState.VALUE__PROP));
		assertNoErrorState(field);
		assertEquals(List.of(TestFormLocking.lockConflictInfo(I18NConstants.CELL_VALUE_NOT_SAVED, _entry)),
			_messages.shown());
	}

	/** An internal error is no rejection: it is thrown, and the cell shows the stored value. */
	public void testInternalError() throws Exception {
		IllegalStateException internalError = new IllegalStateException("Broken invariant.");
		TopLogicException rejection = new TopLogicException(I18NConstants.CELL_VALUE_NOT_SAVED);
		ColumnType type = ColumnType.of(TLModelUtil.findType(model(), STRING), false);
		ValueCellEditing editing = new ValueCellEditing(type, row -> "stored", (row, value) -> {
			throw "rejected".equals(value) ? rejection : internalError;
		}, row -> true);
		BoundFieldModel model = editing.createInPlaceModel(_context, _entry,
			DefaultLockHandler.newInstance(Token.DEFAULT_OPERATION), null, () -> fail("Nothing was written."));

		assertThrown(internalError, model);

		model.setValue("rejected");
		assertEquals("rejected", model.getValue());
		assertEquals(I18NConstants.CELL_VALUE_NOT_SAVED, model.getInputError());

		assertThrown(internalError, model);
	}

	private void assertThrown(RuntimeException expected, BoundFieldModel model) {
		try {
			model.setValue("entered");
		} catch (RuntimeException ex) {
			assertSame(expected, ex);
			assertEquals("stored", model.getValue());
			assertNull(model.getInputError());
			TestFormLocking.assertNotLocked(_entry);
			return;
		}
		fail("The failure must be reported.");
	}

	private void assertRejected(ReactFormFieldControl field, String attribute, Object stored, Object shown,
			String reason) {
		assertEquals("The rejected value is not stored.", stored, _entry.tValueByName(attribute));
		assertEquals("The rejected value stays.", shown, state(field).get(FieldState.VALUE__PROP));
		assertError(field, attribute, reason);
	}

	private void assertError(ReactFormFieldControl field, String attribute, String reason) {
		assertEquals(Boolean.TRUE, state(field).get(FieldState.HAS_ERROR__PROP));
		assertTrue(field.getFieldModel().isDirty());
		String error = errorText(field);
		assertEquals(error, state(field).get(FieldState.ERROR_MESSAGE__PROP));
		assertTrue("Names the attribute: " + error, error.toLowerCase(Locale.ROOT).contains('"' + attribute + '"'));
		assertTrue("Gives the reason: " + error, error.contains(reason));
		assertEquals("The error of the cell is the only message.", List.of(), _messages.shown());
		TestFormLocking.assertNotLocked(_entry);
	}

	private void assertAccepted(ReactFormFieldControl field, String attribute, Object stored, Object shown) {
		assertEquals(stored, _entry.tValueByName(attribute));
		assertEquals(shown, state(field).get(FieldState.VALUE__PROP));
		assertNoError(field);
	}

	private void assertNoError(ReactFormFieldControl field) {
		assertNoErrorState(field);
		assertEquals(List.of(), _messages.shown());
	}

	private void assertNoErrorState(ReactFormFieldControl field) {
		assertNull(field.getFieldModel().getInputError());
		assertNull(field.getFieldModel().getRejectedInput());
		assertEquals(Boolean.FALSE, state(field).get(FieldState.HAS_ERROR__PROP));
	}

	private static String errorText(ReactFormFieldControl field) {
		return Resources.getInstance().getString(field.getFieldModel().getInputError());
	}

	/** The input is a text that is no number. */
	private void assertNotParsed(ReactFormFieldControl field) {
		assertEquals("abc", state(field).get(FieldState.VALUE__PROP));
		assertEquals(Boolean.TRUE, state(field).get(FieldState.HAS_ERROR__PROP));
		assertEquals("abc", field.getFieldModel().getRejectedInput());
	}

	private void assertLongText(TableViewControl<Object> table, String shown, boolean rejected) {
		ReactFormFieldChromeControl cell = cell(table, _entry, LONG_TEXT);
		assertEquals(shown, compact(table, _entry).getPreviewText());
		assertEquals(rejected, state(cell).get(FormFieldState.ERROR__PROP) != null);
		assertEquals(rejected, discardable(cell));
		assertEquals(List.of(), _messages.shown());
	}

	/** The labels of the options the field shows as chosen. */
	private static void assertChosen(ReactDropdownSelectControl field, String... labels) {
		List<?> value = (List<?>) state(field).get(FieldState.VALUE__PROP);
		assertEquals(List.of(labels), value.stream()
			.map(option -> ((Map<?, ?>) option).get(DropdownSelectState.Option.LABEL__PROP)).toList());
	}

	private static void choose(ReactDropdownSelectControl field, String... labels) {
		List<?> options = (List<?>) state(field).get(DropdownSelectState.OPTIONS__PROP);
		enter(field, Stream.of(labels).map(label -> options.stream().map(option -> (Map<?, ?>) option)
			.filter(option -> label.equals(option.get(DropdownSelectState.Option.LABEL__PROP))).findFirst().get()
			.get(DropdownSelectState.Option.VALUE__PROP)).toList());
	}

	private static void enter(ReactFormFieldControl field, Object value) {
		field.executeClientCommand(ReactFormFieldControl.CMD_VALUE_CHANGED, Map.of(FieldValueArguments.VALUE, value));
	}

	@SuppressWarnings("unchecked")
	private static Map<String, Object> state(ReactControl control) {
		try {
			return (Map<String, Object>) JSON.fromString(control.stateAsJSON());
		} catch (JSON.ParseException ex) {
			throw new AssertionError(ex);
		}
	}

	/** Presses Escape in the given cell. */
	private void escape(TableViewControl<Object> table, TLObject row, String column) {
		ReactFormFieldChromeControl cell = cell(table, row, column);
		assertTrue("Escape is the cell's.", discardable(cell));
		cell.executeClientCommand(ReactFormFieldChromeControl.DISCARD_INPUT_COMMAND, Map.of());
		assertFalse("Escape is no longer the cell's.", discardable(cell));
		assertNull(state(cell).get(FormFieldState.ERROR__PROP));
	}

	private static boolean discardable(ReactFormFieldChromeControl cell) {
		return Boolean.TRUE.equals(state(cell).get(FormFieldState.DISCARD_INPUT__PROP));
	}

	private void store(TLObject object, String attribute, Object value) {
		try (Transaction tx = kb().beginTransaction()) {
			object.tUpdateByName(attribute, value);
			tx.commit();
		}
	}

	/** A field whose object holds the given value and which rejects every other one. */
	private static FunctionFieldModel rejectingModel(Object row, Object stored) {
		FunctionFieldModel result = new FunctionFieldModel(row, object -> stored, (object, value) -> {
			throw new TopLogicException(I18NConstants.CELL_VALUE_NOT_SAVED);
		});
		result.setRejectionReason(failure -> I18NConstants.CELL_VALUE_NOT_SAVED);
		return result;
	}

	private void confirmInDialog(ReactCompactFieldControl field, String text) {
		click(opener(field));
		enter(dialogInput(), text);
		click(dialogButtons().get(1));
		assertNull("The dialog is closed.", _dialogs._open);
	}

	private static ReactButtonControl opener(ReactCompactFieldControl field) {
		return descendants(field, ReactButtonControl.class).get(0);
	}

	private ReactTextInputControl dialogInput() {
		return descendants(_dialogs._open, ReactTextInputControl.class).get(0);
	}

	/** Cancel and OK. */
	private List<ReactButtonControl> dialogButtons() {
		return descendants(_dialogs._open, ReactButtonControl.class);
	}

	private static void click(ReactButtonControl button) {
		button.executeClientCommand(ReactButtonControl.CMD_CLICK, Map.of());
	}

	private static <T> List<T> descendants(ReactControl root, Class<T> type) {
		if (type.isInstance(root)) {
			return List.of(type.cast(root));
		}
		return root.displayedChildren().stream().flatMap(child -> descendants(child, type).stream()).toList();
	}

	/** The input of a cell of the entry in the column editing the given attribute. */
	private ReactFormFieldControl cell(String attribute) throws ConfigurationException {
		return input(create(table().getView().column(attribute).renderCell(_entry)));
	}

	private ReactFormFieldChromeControl create(CellContent content) {
		ReactControl control = ((CellControlFactory) ((CellContent.Raw) content).payload()).create(_context);
		_controls.add(control);
		return (ReactFormFieldChromeControl) control;
	}

	private static ReactFormFieldControl input(ReactFormFieldChromeControl cell) {
		return (ReactFormFieldControl) cell.getField();
	}

	private ReactFormFieldControl input(TableViewControl<Object> table, TLObject row, String column) {
		return input(cell(table, row, column));
	}

	private ReactCompactFieldControl compact(TableViewControl<Object> table, TLObject row) {
		return (ReactCompactFieldControl) cell(table, row, LONG_TEXT).getField();
	}

	/** The cell the given table displays now. */
	private ReactFormFieldChromeControl cell(TableViewControl<Object> table, TLObject row, String column) {
		List<?> rows = (List<?>) state(table).get(ROWS);
		Map<?, ?> cells = (Map<?, ?>) ((Map<?, ?>) rows.get(displayedRows(table).indexOf(row))).get(CELLS);
		String id = (String) ((Map<?, ?>) cells.get(column)).get(CONTROL_ID);
		return (ReactFormFieldChromeControl) _queue.getControl(id);
	}

	private static List<Object> displayedRows(TableViewControl<Object> table) {
		return table.getView().rows(0, table.getView().rowCount()).stream().<Object> map(Row::data).toList();
	}

	/** The {@link #table()}, displayed. */
	private TableViewControl<Object> displayedTable() throws ConfigurationException {
		TableViewControl<Object> result = table();
		result.attach();
		return result;
	}

	/** A tree table edited in place: the entries, and below each its {@link #FRIENDS}. */
	private TableViewControl<Object> tree(boolean finite) throws ConfigurationException {
		String xml = "<tree-table inputs='" + ENTRIES_CHANNEL + "' edit-in-place='true' canExpandAll='" + finite + "'>"
			+ "<root>'root'</root>"
			+ "<children>if($node == 'root', $" + ENTRIES_CHANNEL + ", $node.get(`" + ENTRY + "#" + FRIENDS
			+ "`))</children>"
			+ "<columns>" + column(TEXT, TEXT, STRING, "", "") + "</columns></tree-table>";
		TableViewControl<Object> result = create(xml, TREE_TABLE, TreeTableElement.Config.class);
		result.attach();
		return result;
	}

	/** A table edited in place, with a column for each constrained attribute. */
	private TableViewControl<Object> table() throws ConfigurationException {
		String xml = "<table inputs='" + ENTRIES_CHANNEL + "' rows='$" + ENTRIES_CHANNEL + "' edit-in-place='true'>"
			+ "<columns>"
			+ "<computed-column name='" + NAME + "' type='" + STRING + "'>"
			+ "<value>$row.get(`" + ENTRY + "#" + NAME + "`)</value></computed-column>"
			+ column(TEXT, TEXT, STRING, "", "")
			+ column(LONG_TEXT, TEXT, STRING, "", "<annotations><multi-line value='true'/></annotations>")
			+ column(AMOUNT, AMOUNT, "tl.core:Long", "", "")
			+ column(FLAG, FLAG, "tl.core:Boolean", "", "")
			+ column(PARTNER, PARTNER, ENTRY, "", "")
			+ column(FRIENDS, FRIENDS, ENTRY, "multiple='true'", "")
			+ "</columns></table>";
		return create(xml, TABLE, TableElement.Config.class);
	}

	private TableViewControl<Object> create(String xml, String tag, Class<? extends UIElement.Config> configType)
			throws ConfigurationException {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestInPlaceRejection.class);
		ConfigurationDescriptor descriptor = TypedConfiguration.getConfigurationDescriptor(configType);
		ConfigurationReader reader = new ConfigurationReader(context, Collections.singletonMap(tag, descriptor));
		reader.setSource(CharacterContents.newContent(xml));
		UIElement element = context.getInstance((UIElement.Config) reader.read());
		context.checkErrors();
		@SuppressWarnings("unchecked")
		TableViewControl<Object> result = (TableViewControl<Object>) element.createControl(_context);
		_controls.add(result);
		return result;
	}

	private static String column(String name, String attribute, String type, String properties, String content) {
		String part = "`" + ENTRY + "#" + attribute + "`";
		return "<computed-column name='" + name + "' type='" + type + "' " + properties + ">"
			+ content
			+ "<value>$row.get(" + part + ")</value>"
			+ "<can-update>$row.get(`" + ENTRY + "#" + NAME + "`) != '" + FROZEN + "'</can-update>"
			+ "<update>$row.set(" + part + ", $value)</update>"
			+ "</computed-column>";
	}

	/** Holds the dialog that is open. */
	private static final class RecordingDialogManager implements DialogManager {

		ReactControl _open;

		@Override
		public DialogHandle openDialog(boolean closeOnBackdrop, ReactControl child,
				DialogResultHandler<Void> handler) {
			_open = child;
			return null;
		}

		@Override
		public void closeTopDialog(DialogResult<Void> result) {
			_open = null;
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
			_open = null;
		}
	}

	/**
	 * The test suite, starting the services building the columns of a table and their cells.
	 */
	public static Test suite() {
		return suiteWith(TestInPlaceRejection.class, LockService.Module.INSTANCE, ThemeFactory.Module.INSTANCE,
			ResourcesModule.Module.INSTANCE, FieldControlService.Module.INSTANCE,
			ColumnProviderService.Module.INSTANCE, LabelProviderService.Module.INSTANCE,
			SearchBuilder.Module.INSTANCE);
	}

}
