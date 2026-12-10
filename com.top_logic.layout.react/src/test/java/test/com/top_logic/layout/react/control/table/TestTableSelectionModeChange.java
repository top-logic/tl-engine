/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.react.control.table;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResourcesModule;

import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.table.TableViewControl;
import com.top_logic.layout.react.control.table.TransferValueArguments;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.table.Column;
import com.top_logic.table.Selection;
import com.top_logic.table.SelectionMode;
import com.top_logic.table.impl.DefaultColumn;
import com.top_logic.table.impl.DefaultTableView;
import com.top_logic.table.impl.ListRowSource;

/**
 * Tests {@link TableViewControl#setSelectionMode(SelectionMode)} and the
 * {@link TableViewControl#setValueTransferHandler(TableViewControl.ValueTransferHandler) transfer
 * of values}: the state telling the client which cells transfer their value and to how many rows,
 * and the command {@link TableViewControl#CMD_TRANSFER_VALUE}.
 */
public class TestTableSelectionModeChange extends TestCase {

	private static final String COLUMN_VALUE = "value";

	private static final String SELECTION_MODE = "selectionMode";

	private static final String ROWS = "rows";

	private static final String ROW_INDEX = "index";

	private static final String ROW_TRANSFER_CELLS = "transferCells";

	private static final String TRANSFER_TARGETS = "transferTargets";

	private static final String A = "a";

	private static final String B = "b";

	private static final String C = "c";

	/** A control exposing what it pushed to the client. */
	private static final class TestTable extends TableViewControl<String> {

		TestTable(ReactContext context, com.top_logic.table.TableView<String> view) {
			super(context, view, false);
		}

		Object clientState(String key) {
			return getState(key);
		}
	}

	private DefaultTableView<String> _view;

	private TestTable _table;

	private List<Set<Object>> _notified;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		ReactContext context = new DefaultReactContext("", "test", new SSEUpdateQueue(),
			new ReactWindowRegistry("test"));
		List<Column<String, ?>> columns = List.of(DefaultColumn.<String, String> builder(COLUMN_VALUE, s -> s).build());
		_view = DefaultTableView.create(columns, new ListRowSource<>(new ArrayList<>(List.of(A, B, C)), columns));
		_view.state().setSelection(Selection.none(SelectionMode.SINGLE));
		_table = new TestTable(context, _view);
		_notified = new ArrayList<>();
		_table.addSelectionListener(keys -> _notified.add(new LinkedHashSet<>(keys)));
	}

	/**
	 * A table switched to a multiple selection selects several rows and tells the client; switched
	 * back, it keeps the first selected row and tells the listeners.
	 */
	public void testSwitchMode() {
		assertEquals(SelectionMode.SINGLE, _table.getSelectionMode());
		_table.selectRow(B);

		_table.setSelectionMode(SelectionMode.MULTI);
		assertEquals(SelectionMode.MULTI, _table.getSelectionMode());
		assertEquals(SelectionMode.MULTI.getExternalName(), _table.clientState(SELECTION_MODE));
		assertEquals(Set.of(B), _table.getSelectedKeys());
		assertEquals(SelectionMode.MULTI, _view.state().getSelection().mode());

		_table.selectRows(List.of(B, C));
		_notified.clear();

		_table.setSelectionMode(SelectionMode.SINGLE);
		assertEquals(SelectionMode.SINGLE.getExternalName(), _table.clientState(SELECTION_MODE));
		assertEquals(Set.of(B), _table.getSelectedKeys());
		assertEquals(List.of(Set.of(B)), _notified);
		assertEquals(SelectionMode.SINGLE, _view.state().getSelection().mode());
	}

	/**
	 * The transfer command reaches the handler with the row and the column of the cell; without a
	 * handler it does nothing.
	 */
	public void testTransferValueCommand() {
		List<String> transferred = new ArrayList<>();
		_table.executeClientCommand(TableViewControl.CMD_TRANSFER_VALUE, arguments(1));
		assertEquals(List.of(), transferred);

		_table.setValueTransferHandler(new RecordingHandler(transferred, Set.of(B)));
		_table.executeClientCommand(TableViewControl.CMD_TRANSFER_VALUE, arguments(1));
		assertEquals(List.of(B + "/" + COLUMN_VALUE), transferred);
	}

	/**
	 * While a handler is set, the rows name the cells offering the transfer and the table tells
	 * how many selected rows the filter lets pass; without a handler, neither is sent.
	 */
	public void testTransferState() {
		_table.setSelectionMode(SelectionMode.MULTI);
		_table.selectRows(List.of(A, C));
		assertNull(_table.clientState(TRANSFER_TARGETS));
		assertFalse(rowState(1).containsKey(ROW_TRANSFER_CELLS));

		_table.setValueTransferHandler(new RecordingHandler(new ArrayList<>(), Set.of(B, C)));
		assertEquals(Integer.valueOf(2), _table.clientState(TRANSFER_TARGETS));
		assertFalse("A offers no transfer.", rowState(0).containsKey(ROW_TRANSFER_CELLS));
		assertEquals(List.of(COLUMN_VALUE), rowState(1).get(ROW_TRANSFER_CELLS));
		assertEquals(List.of(COLUMN_VALUE), rowState(2).get(ROW_TRANSFER_CELLS));

		_table.selectRows(List.of(C));
		assertEquals(Integer.valueOf(1), _table.clientState(TRANSFER_TARGETS));

		_table.setValueTransferHandler(null);
		assertNull(_table.clientState(TRANSFER_TARGETS));
		assertFalse(rowState(1).containsKey(ROW_TRANSFER_CELLS));
	}

	/** The state the table pushed to the client for the row with the given index. */
	private Map<String, Object> rowState(int index) {
		@SuppressWarnings("unchecked")
		List<Map<String, Object>> rows = (List<Map<String, Object>>) _table.clientState(ROWS);
		for (Map<String, Object> rowState : rows) {
			if (Integer.valueOf(index).equals(rowState.get(ROW_INDEX))) {
				return rowState;
			}
		}
		throw new AssertionError("No state for row " + index + ".");
	}

	/** Offers the transfer in the cells of the given rows and records the transfers. */
	private static final class RecordingHandler implements TableViewControl.ValueTransferHandler<String> {

		private final List<String> _transferred;

		private final Set<String> _offering;

		RecordingHandler(List<String> transferred, Set<String> offering) {
			_transferred = transferred;
			_offering = offering;
		}

		@Override
		public boolean offersTransfer(String row, String column) {
			return _offering.contains(row);
		}

		@Override
		public void transferValue(String row, String column) {
			_transferred.add(row + "/" + column);
		}
	}

	private Map<String, Object> arguments(int rowIndex) {
		return Map.of(TransferValueArguments.ROW_ID, _table.rowIdAt(rowIndex),
			TransferValueArguments.COLUMN, COLUMN_VALUE);
	}

	/** Suite requiring the resources the table builds its column headers from. */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestTableSelectionModeChange.class,
				ThreadContextManager.Module.INSTANCE, ResourcesModule.Module.INSTANCE));
	}

}
