/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.react.control.table;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.identity.ProjectionMode;
import com.top_logic.layout.react.control.table.ActivateRowArguments;
import com.top_logic.layout.react.control.table.ExpandArguments;
import com.top_logic.layout.react.control.table.MoveSelectionArguments;
import com.top_logic.layout.react.control.table.SelectAllArguments;
import com.top_logic.layout.react.control.table.SelectRowArguments;
import com.top_logic.layout.react.control.table.SelectSubtreeArguments;
import com.top_logic.layout.react.control.table.TableViewControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.table.Column;
import com.top_logic.table.RowSource;
import com.top_logic.table.Selection;
import com.top_logic.table.SelectionMode;
import com.top_logic.table.SortSpec;
import com.top_logic.table.SubtreeSelection;
import com.top_logic.table.TableView;
import com.top_logic.table.TableViewState;
import com.top_logic.table.TreeStructure;
import com.top_logic.table.impl.DefaultColumn;
import com.top_logic.table.impl.DefaultTableView;
import com.top_logic.table.impl.ListRowSource;
import com.top_logic.table.impl.TreeRowSource;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests that a row the {@link TableViewControl#setSelectable(Predicate) selectable condition}
 * refuses is part of no selection, whichever way the selection is made, and cannot be activated.
 */
public class TestTableLockedRows extends TestCase {

	/** The name of the single column, showing the row object itself. */
	private static final String COLUMN_VALUE = "value";

	/** The name of the column the tests group by: the first letter of the row. */
	private static final String COLUMN_GROUP = "group";

	/** State key of the client's row list. */
	private static final String ROWS = "rows";

	/** Row entry holding the position of the row. */
	private static final String ROW_INDEX = "index";

	/** Row entry holding the controls of the cells. */
	private static final String ROW_CELLS = "cells";

	/** Row entry marking a row that cannot be selected. */
	private static final String ROW_LOCKED = "locked";

	/** State key of the indexes of the selected rows among the rows sent. */
	private static final String SELECTED_ROWS = "selectedRows";

	/** State key of what the header checkbox shows. */
	private static final String SELECT_ALL_STATE = "selectAllState";

	/** {@link #SELECT_ALL_STATE} while no selectable row is selected. */
	private static final String NONE = "none";

	/** {@link #SELECT_ALL_STATE} while some selectable rows are selected. */
	private static final String SOME = "some";

	/** {@link #SELECT_ALL_STATE} while all selectable rows are selected. */
	private static final String ALL = "all";

	/** State key of the keyboard cursor row index. */
	private static final String CURSOR_INDEX = "cursorIndex";

	/** Direction of a keyboard move to the next row. */
	private static final String DOWN = "down";

	/** Direction of a keyboard move to the previous row. */
	private static final String UP = "up";

	/** The rows of the flat table. */
	private static final List<String> FLAT = List.of("a0", "a1", "a2", "a3", "b4");

	/** The children of the inner nodes of the tree with the roots {@code a} and {@code b}. */
	private static final Map<String, List<String>> CHILDREN = Map.of(
		"a", List.of("a1", "a2"),
		"a1", List.of("a11", "a12"));

	/** A control whose client state the test reads. */
	private static final class TestTable extends TableViewControl<String> {

		TestTable(ReactContext context, TableView<String> view, boolean tree) {
			super(context, view, tree);
		}

		Object clientState(String key) {
			return getState(key);
		}
	}

	/** The rows the condition refuses; changing it changes the answers of the condition. */
	private final Set<String> _locked = new HashSet<>();

	private DefaultTableView<String> _view;

	private TestTable _table;

	/** The selections the listener was told about, in notification order. */
	private final List<Set<Object>> _notified = new ArrayList<>();

	/** What the listener refuses the next change with, {@code null} for nothing. */
	private RuntimeException _refusal;

	/** The rows handed to the activation handler. */
	private final List<String> _activated = new ArrayList<>();

	// -- Clicks --

	/** A plain, a {@code Ctrl} and a {@code Shift} click on a locked row only move the cursor. */
	public void testClickLeavesTheSelection() {
		for (SelectionMode mode : SelectionMode.values()) {
			flat(mode, "a2");
			click(0);
			_notified.clear();

			for (boolean ctrl : new boolean[] { false, true }) {
				for (boolean shift : new boolean[] { false, true }) {
					click(2, ctrl, shift);

					assertSelected("a0");
					assertCursor(2);
				}
			}
			assertEquals("No selection change.", List.of(), _notified);

			click(3);
			assertSelected("a3");
			assertEquals(List.of(Set.of("a3")), _notified);
		}
	}

	/** A range leaves out the locked rows in it. */
	public void testShiftClickSkipsLockedRows() {
		flat(SelectionMode.MULTI, "a2");

		click(1);
		click(4, false, true);

		assertSelected("a1", "a3", "b4");
	}

	/** A click on a locked row leaves the anchor: the next range starts at the row selected last. */
	public void testRangeAfterAClickOnALockedRow() {
		flat(SelectionMode.MULTI, "a2");

		click(0);
		click(2);
		click(3, false, true);

		assertSelected("a0", "a1", "a3");
	}

	/** A change refused after a click on a locked row restores the cursor to that row. */
	public void testRefusalAfterAClickOnALockedRow() {
		flat(SelectionMode.MULTI, "a2");
		click(0);
		click(2);

		clickRefused(3);

		assertSelected("a0");
		assertCursor(2);
	}

	// -- Keyboard --

	/** An arrow key moves onto a locked row with an empty selection, and on from there. */
	public void testPlainMove() {
		for (SelectionMode mode : SelectionMode.values()) {
			flat(mode, "a2");
			click(1);

			move(DOWN, false, false);
			assertSelected();
			assertCursor(2);

			move(DOWN, false, false);
			assertSelected("a3");
		}
	}

	/** Extending a range by the keyboard passes a locked row without selecting it. */
	public void testExtendingMove() {
		flat(SelectionMode.MULTI, "a2");
		click(1);

		move(DOWN, true, false);
		assertSelected("a1");

		move(DOWN, true, false);
		assertSelected("a1", "a3");
	}

	/** A range starting at the locked cursor row leaves that row out. */
	public void testExtendingFromALockedRow() {
		flat(SelectionMode.MULTI, "a2");
		click(2);

		move(UP, true, false);

		assertSelected("a1");
	}

	/** Moving the cursor alone onto a locked row leaves the selection, and tells no listener. */
	public void testCursorMove() {
		for (SelectionMode mode : SelectionMode.values()) {
			flat(mode, "a2");
			click(1);
			_notified.clear();

			move(DOWN, false, true);
			assertSelected("a1");
			assertCursor(2);

			move(DOWN, false, true);
			assertSelected("a1");
			assertCursor(3);
			assertTrue(_notified.isEmpty());
		}
	}

	// -- Select all --

	/** Select all takes the selectable rows, and the header then shows that all are selected. */
	public void testSelectAll() {
		flat(SelectionMode.MULTI, "a2");
		assertSelectAllState(NONE);

		selectAll(true);
		assertSelected("a0", "a1", "a3", "b4");
		assertSelectAllState(ALL);

		click(0, true, false);
		assertSelectAllState(SOME);

		selectAll(false);
		assertSelected();
		assertSelectAllState(NONE);
	}

	/** The header counts the selectable rows the filter lets pass. */
	public void testSelectAllStateFollowsTheFilter() {
		flat(SelectionMode.MULTI, "a2");
		click(4);
		assertSelectAllState(SOME);

		_table.search("b4");
		assertSelectAllState(ALL);

		_table.search("a");
		assertSelectAllState(NONE);

		selectAll(true);
		assertSelected("a0", "a1", "a3", "b4");
		assertSelectAllState(ALL);
	}

	/** With every row locked, select all selects nothing and the header stays empty. */
	public void testSelectAllWithoutSelectableRows() {
		flat(SelectionMode.MULTI, FLAT.toArray(new String[0]));

		selectAll(true);

		assertSelected();
		assertSelectAllState(NONE);
	}

	/** Select all reaches the selectable members of a collapsed group. */
	public void testSelectAllInCollapsedGroups() {
		flat(SelectionMode.MULTI, "a2");
		_table.setGroupedColumns(List.of(COLUMN_GROUP));
		expand(0, false);

		selectAll(true);

		assertSelected("a0", "a1", "a3", "b4");
		assertSelectAllState(ALL);
	}

	// -- Tree --

	/** In a tree, a click on a locked row leaves the selection, in both modes. */
	public void testClickInATree() {
		for (SelectionMode mode : SelectionMode.values()) {
			tree(mode, "a1");
			expand(0, true);
			click(0);

			click(1);
			assertSelected("a");

			click(2);
			assertSelected("a2");
		}
	}

	/** Select all skips a locked parent row, but selects the rows below it, collapsed or not. */
	public void testSelectAllInATree() {
		tree(SelectionMode.MULTI, "a1");

		selectAll(true);
		assertSelected("a", "a11", "a12", "a2", "b");
		assertSelectAllState(ALL);

		click(1, true, false);
		assertSelectAllState(SOME);
	}

	/** Selecting a subtree skips the locked rows in it and reaches the rows below them. */
	public void testSelectSubtree() {
		tree(SelectionMode.MULTI, "a1", "a2");

		selectSubtree(0, true);
		assertSelected("a", "a11", "a12");

		selectSubtree(0, false);
		assertSelected();
	}

	/** The subtree gesture belongs to the checkbox, which a locked row does not have. */
	public void testSelectSubtreeOfALockedRow() {
		tree(SelectionMode.MULTI, "a");
		click(1);
		_notified.clear();

		selectSubtree(0, true);

		assertSelected("b");
		assertEquals(List.of(), _notified);
	}

	/** The condition adds to the rules of the subtree selection. */
	public void testConditionAndSubtreeRules() {
		tree(SelectionMode.MULTI, "a11");
		_table.setSubtreeSelection(new SubtreeSelection<>(row -> !row.equals("a2"), null));

		selectSubtree(0, true);

		assertSelected("a", "a1", "a12");
		assertSelectAllState(SOME);
	}

	// -- Selection by the server --

	/** A selection made by the server leaves locked rows out. */
	public void testProgrammaticSelection() {
		for (SelectionMode mode : SelectionMode.values()) {
			flat(mode, "a2");
			_table.selectRow("a1");
			assertSelected("a1");

			_table.selectRow("a2");
			assertSelected();
			assertEquals(List.of(Set.of("a1"), Set.of()), _notified);
		}

		flat(SelectionMode.MULTI, "a2");
		_table.selectRows(List.of("a1", "a2", "a3"));
		assertSelected("a1", "a3");
	}

	/** A hidden row is selected by the server only if it is not locked. */
	public void testProgrammaticSelectionOfHiddenRows() {
		flat(SelectionMode.MULTI, "a2");
		_table.search("b4");
		_table.selectRows(List.of("a1", "a2"));
		assertSelected("a1");

		tree(SelectionMode.MULTI, "a11");
		_table.selectRows(List.of("a11", "a12"));
		assertSelected("a12");
	}

	/** Going over to a single selection keeps a selectable row, and the condition stays in effect. */
	public void testSelectionModeChange() {
		flat(SelectionMode.MULTI, "a0");
		selectAll(true);

		_table.setSelectionMode(SelectionMode.SINGLE);
		assertSelected("a1");

		click(0);
		assertSelected("a1");
	}

	// -- Activation --

	/** A locked row is not activated: neither selected, nor handed to the handler. */
	public void testActivation() {
		for (SelectionMode mode : SelectionMode.values()) {
			flat(mode, "a2");
			click(0);
			_notified.clear();

			activate(2);
			_table.activate("a2");
			assertSelected("a0");
			assertEquals(List.of(), _notified);
			assertEquals(List.of(), _activated);

			activate(1);
			_table.activate("a3");
			assertEquals(List.of("a1", "a3"), _activated);
			assertSelected("a3");
		}
	}

	// -- Changes --

	/**
	 * A selected row that is locked after a change of the data silently leaves the selection, whether
	 * it is displayed or not.
	 */
	public void testDataChangeLocksARow() {
		for (boolean hidden : new boolean[] { false, true }) {
			flat(SelectionMode.MULTI);
			_table.selectRows(List.of("a1", "a2"));
			if (hidden) {
				_table.search("b4");
			}
			_notified.clear();

			_locked.add("a2");
			_table.refreshData();

			assertSelected("a1");
			assertEquals("Dropped without a notification.", List.of(), _notified);
			_table.search("");
			assertLocked(2);
		}
	}

	/** A selected row below a collapsed one is dropped when it is locked. */
	public void testDataChangeLocksACollapsedRow() {
		tree(SelectionMode.MULTI);
		_table.selectRows(List.of("a11", "a12"));

		_locked.add("a11");
		_table.refreshData();

		assertSelected("a12");
	}

	/** A changed condition drops the rows it refuses, and frees the ones it accepts. */
	public void testChangedCondition() {
		for (SelectionMode mode : SelectionMode.values()) {
			flat(mode, "a2");
			click(1);
			_notified.clear();

			_table.setSelectable(row -> !row.equals("a1"));
			assertSelected();
			assertEquals(List.of(), _notified);
			assertLocked(1);

			click(2);
			assertSelected("a2");

			_table.setSelectable(null);
			assertSelected("a2");
			assertLocked();
			click(1);
			assertSelected("a1");
		}
	}

	/** A changed condition drops hidden selected rows as well. */
	public void testChangedConditionDropsHiddenRows() {
		flat(SelectionMode.MULTI);
		_table.selectRows(List.of("a1", "a2"));
		_table.search("b4");

		_table.setSelectable(row -> !row.equals("a1"));

		assertSelected("a2");
	}

	/** The header follows a changed condition. */
	public void testSelectAllStateFollowsTheCondition() {
		flat(SelectionMode.MULTI);
		_table.selectRows(List.of("a0", "a1"));
		assertSelectAllState(SOME);

		_table.setSelectable(row -> row.compareTo("a2") < 0);
		assertSelectAllState(ALL);

		_table.setSelectable(null);
		assertSelectAllState(SOME);
	}

	/** Repainting the rows asks the condition again and keeps the cells. */
	public void testRepaintAsksTheConditionAgain() {
		flat(SelectionMode.MULTI, "a2");
		click(1);
		Object cells = clientRows().get(1).get(ROW_CELLS);

		_locked.clear();
		_locked.add("a1");
		_table.repaintRows();

		assertSelected();
		assertLocked(1);
		assertEquals(cells, clientRows().get(1).get(ROW_CELLS));
	}

	/** A refused selection change does not bring back a row that was locked in the meantime. */
	public void testRefusalDoesNotRestoreALockedRow() {
		flat(SelectionMode.MULTI);
		_table.selectRows(List.of("a0", "a1"));
		_locked.add("a1");
		_table.repaintRows();

		clickRefused(3);

		assertSelected("a0");
	}

	/** The projection for agents tells which rows are locked. */
	public void testProjection() {
		flat(SelectionMode.MULTI, "a2");

		List<?> rows = (List<?>) _table.scriptingScalarState(ProjectionMode.AGENT).get(ROWS);

		assertEquals(Boolean.TRUE, ((Map<?, ?>) rows.get(2)).get(ROW_LOCKED));
		assertFalse(((Map<?, ?>) rows.get(1)).containsKey(ROW_LOCKED));
	}

	// -- Fixture --

	private void flat(SelectionMode mode, String... locked) {
		create(mode, new ListRowSource<>(FLAT, columns()), false, locked);
	}

	private void tree(SelectionMode mode, String... locked) {
		create(mode, new TreeRowSource<>(new TreeStructure<String, String>() {
			@Override
			public List<String> roots() {
				return List.of("a", "b");
			}

			@Override
			public List<String> children(String node) {
				return CHILDREN.getOrDefault(node, List.of());
			}

			@Override
			public boolean isLeaf(String node) {
				return !CHILDREN.containsKey(node);
			}

			@Override
			public String businessObject(String node) {
				return node;
			}
		}, columns()), true, locked);
	}

	private void create(SelectionMode mode, RowSource<String> rows, boolean tree, String... locked) {
		_locked.clear();
		_locked.addAll(List.of(locked));
		_notified.clear();
		_activated.clear();
		_refusal = null;

		ReactContext context =
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
		TableViewState state = DefaultTableView.initialState(columns(), SortSpec.NONE, List.of());
		state.setSelection(Selection.none(mode));
		_view = new DefaultTableView<>(columns(), rows, state);
		_table = new TestTable(context, _view, tree);
		_table.setSelectable(row -> !_locked.contains(row));
		_table.setActivationHandler(_activated::add);
		_table.addSelectionListener(selected -> {
			if (_refusal != null) {
				throw _refusal;
			}
			_notified.add(new LinkedHashSet<>(selected));
		});
	}

	private void click(int index) {
		click(index, false, false);
	}

	private void click(int index, boolean ctrl, boolean shift) {
		_table.executeClientCommand(TableViewControl.CMD_SELECT, Map.of(
			SelectRowArguments.ROW_ID, _table.rowIdAt(index),
			SelectRowArguments.CTRL_KEY, Boolean.valueOf(ctrl),
			SelectRowArguments.SHIFT_KEY, Boolean.valueOf(shift)));
	}

	/** Clicks a row while the listener refuses the change. */
	private void clickRefused(int index) {
		_refusal = new TopLogicException(ResKey.text("refused"));
		try {
			click(index);
		} catch (TopLogicException ex) {
			assertSame(_refusal, ex);
			return;
		}
		fail("Expected the refusal.");
	}

	private void move(String direction, boolean extend, boolean move) {
		_table.executeClientCommand(TableViewControl.CMD_MOVE_SELECTION, Map.of(
			MoveSelectionArguments.DIRECTION, direction,
			MoveSelectionArguments.EXTEND, Boolean.valueOf(extend),
			MoveSelectionArguments.MOVE, Boolean.valueOf(move)));
	}

	private void selectAll(boolean selected) {
		_table.executeClientCommand(TableViewControl.CMD_SELECT_ALL,
			Map.of(SelectAllArguments.SELECTED, Boolean.valueOf(selected)));
	}

	private void selectSubtree(int index, boolean selected) {
		_table.executeClientCommand(TableViewControl.CMD_SELECT_SUBTREE, Map.of(
			SelectSubtreeArguments.ROW_ID, _table.rowIdAt(index),
			SelectSubtreeArguments.SELECTED, Boolean.valueOf(selected)));
	}

	private void activate(int index) {
		_table.executeClientCommand(TableViewControl.CMD_ACTIVATE,
			Map.of(ActivateRowArguments.ROW_ID, _table.rowIdAt(index)));
	}

	private void expand(int index, boolean expanded) {
		_table.executeClientCommand(TableViewControl.CMD_EXPAND, Map.of(
			ExpandArguments.ROW_ID, _table.rowIdAt(index),
			ExpandArguments.EXPANDED, Boolean.valueOf(expanded)));
	}

	/** Checks the selection of the control, of its view, and of the client. */
	private void assertSelected(String... expected) {
		Set<Object> keys = Set.of((Object[]) expected);
		assertEquals(keys, _table.getSelectedKeys());
		assertEquals(keys, _view.state().getSelection().keys());

		List<Integer> indexes = new ArrayList<>();
		for (int n = 0; n < _view.rowCount(); n++) {
			if (keys.contains(_view.rows(n, n + 1).get(0).key())) {
				indexes.add(Integer.valueOf(n));
			}
		}
		assertEquals(indexes, _table.clientState(SELECTED_ROWS));
	}

	private void assertCursor(int index) {
		assertEquals(Integer.valueOf(index), _table.clientState(CURSOR_INDEX));
	}

	private void assertSelectAllState(String expected) {
		assertEquals(expected, _table.clientState(SELECT_ALL_STATE));
	}

	/** Checks which rows the client was told are locked. */
	private void assertLocked(int... indexes) {
		List<Object> expected = new ArrayList<>();
		for (int index : indexes) {
			expected.add(Integer.valueOf(index));
		}
		List<Object> locked = new ArrayList<>();
		for (Map<String, Object> row : clientRows()) {
			if (row.containsKey(ROW_LOCKED)) {
				assertEquals(Boolean.TRUE, row.get(ROW_LOCKED));
				locked.add(row.get(ROW_INDEX));
			}
		}
		assertEquals(expected, locked);
	}

	/** The rows as pushed to the client. */
	@SuppressWarnings("unchecked")
	private List<Map<String, Object>> clientRows() {
		return (List<Map<String, Object>>) _table.clientState(ROWS);
	}

	/** The row object itself, and its first letter to group by. */
	private static List<Column<String, ?>> columns() {
		return List.of(
			DefaultColumn.<String, String> builder(COLUMN_VALUE, row -> row).build(),
			DefaultColumn.<String, String> builder(COLUMN_GROUP, row -> row.substring(0, 1)).build());
	}

	/** Suite requiring the resources the table builds its column headers from. */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestTableLockedRows.class,
				ThreadContextManager.Module.INSTANCE, ResourcesModule.Module.INSTANCE));
	}

}
