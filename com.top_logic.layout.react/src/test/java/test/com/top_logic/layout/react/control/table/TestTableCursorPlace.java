/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.react.control.table;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.table.ExpandArguments;
import com.top_logic.layout.react.control.table.MoveSelectionArguments;
import com.top_logic.layout.react.control.table.SelectRowArguments;
import com.top_logic.layout.react.control.table.SortArguments;
import com.top_logic.layout.react.control.table.TableViewControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.table.Column;
import com.top_logic.table.Selection;
import com.top_logic.table.SelectionMode;
import com.top_logic.table.SortSpec;
import com.top_logic.table.TableViewState;
import com.top_logic.table.TreeStructure;
import com.top_logic.table.impl.DefaultColumn;
import com.top_logic.table.impl.DefaultTableView;
import com.top_logic.table.impl.ListRowSource;
import com.top_logic.table.impl.TreeRowSource;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests that the keyboard cursor and the range anchor of a {@link TableViewControl} stay on their
 * rows when the user sorts, filters, groups, expands or collapses, and that the arrow keys continue
 * at the gap while the cursor row is not displayed.
 */
public class TestTableCursorPlace extends TestCase {

	/** The column showing the row object itself. */
	private static final String COLUMN_VALUE = "value";

	/** The column showing the last character of the row object, to group by. */
	private static final String COLUMN_DIGIT = "digit";

	/** State key of the keyboard cursor row index. */
	private static final String CURSOR_INDEX = "cursorIndex";

	/** State key of the id of the keyboard cursor row. */
	private static final String CURSOR_ID = "cursorId";

	/** State key of the first row of the viewport. */
	private static final String SCROLL_START = "scrollStart";

	/** No row has the cursor. */
	private static final int NONE = -1;

	/** How many rows the flat table has: more than are sent to the client at once. */
	private static final int ROW_COUNT = 200;

	/** How many rows a group has when grouping by {@link #COLUMN_DIGIT}, its header included. */
	private static final int GROUP_SIZE = ROW_COUNT / 10 + 1;

	private static final String A = "a";

	private static final String A1 = "a1";

	private static final String A2 = "a2";

	private static final String B = "b";

	private static final String B1 = "b1";

	private static final String C = "c";

	/** A control whose client state the test reads. */
	private static final class TestTable extends TableViewControl<String> {

		TestTable(ReactContext context, com.top_logic.table.TableView<String> view, boolean treeMode) {
			super(context, view, treeMode);
		}

		Object clientState(String key) {
			return getState(key);
		}
	}

	private ReactContext _context;

	private TestTable _table;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_context = new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));

		List<String> elements = new ArrayList<>();
		for (int n = 0; n < ROW_COUNT; n++) {
			elements.add(name(n));
		}
		_table = new TestTable(_context,
			new DefaultTableView<>(columns(), new ListRowSource<>(elements, columns()), multiSelection()), false);
	}

	/** Tests that the cursor is on its row after sorting, without scrolling to it. */
	public void testSort() {
		click(name(3));
		Object cursorId = _table.clientState(CURSOR_ID);

		sort("desc");

		assertCursor(196);
		assertEquals("The client recognizes the row.", cursorId, _table.clientState(CURSOR_ID));
		assertEquals("The table does not scroll.", Integer.valueOf(0), _table.clientState(SCROLL_START));
		assertSelected(name(3));
		move("down");
		assertSelected(name(2));
	}

	/** Tests that a range is extended from the row it started at after sorting. */
	public void testRangeAfterSorting() {
		click(name(3));
		extend("down");
		extend("down");
		assertSelected(name(3), name(4), name(5));

		sort("desc");
		assertSelected(name(3), name(4), name(5));

		extend("down");
		assertSelected(name(3), name(4));
	}

	/** Tests that a refused step after sorting leaves the cursor on its row. */
	public void testRefusedStepAfterSorting() {
		click(name(3));
		sort("desc");
		RuntimeException refusal = new TopLogicException(ResKey.text("refused"));
		_table.addSelectionListener(selectedKeys -> {
			throw refusal;
		});

		try {
			move("down");
			fail("Expected the refusal.");
		} catch (TopLogicException ex) {
			assertSame(refusal, ex);
		}
		assertCursor(196);
	}

	/** Tests that the cursor is on its row while a filter hides rows before it. */
	public void testFilterKeepingTheRow() {
		click(name(155));

		_table.search("r15");

		assertCursor(5);
		move("up");
		assertSelected(name(154));
	}

	/**
	 * Tests that the arrow keys continue between the neighbours of a row the filter hides, also of one
	 * that is not among the rows the client was sent.
	 */
	public void testFilterHidingTheRow() {
		for (int row : new int[] { 3, 100 }) {
			for (String direction : List.of("down", "up")) {
				_table.search("");
				click(name(row));

				_table.search(row == 3 ? "r00" : "9");
				if (row == 3) {
					assertCursor(3);
					_table.search("9");
				}

				assertCursor(NONE);
				assertSelected(name(row));
				move(direction);
				if (row == 3) {
					assertSelected(name(9));
				} else {
					assertSelected("down".equals(direction) ? name(109) : name(99));
				}
			}
		}
	}

	/** Tests that the cursor and the anchor return to their rows when the filter is removed. */
	public void testRemovingTheFilter() {
		click(name(3));
		extend("down");

		_table.search("r15");
		sort("desc");
		assertCursor(NONE);

		_table.search("");
		assertCursor(195);
		assertEquals("The table does not scroll.", Integer.valueOf(0), _table.clientState(SCROLL_START));
		extend("up");
		assertSelected(name(3), name(4), name(5));
	}

	/** Tests that the hidden row does not take the cursor back after the user has moved on. */
	public void testMovingOnWhileTheRowIsHidden() {
		click(name(3));
		_table.search("r15");
		move("down");
		assertSelected(name(150));

		_table.search("");

		assertCursor(150);
	}

	/** Tests that the cursor is on its row after grouping and ungrouping. */
	public void testGrouping() {
		click(name(7));
		ctrlClick(name(13));

		group(COLUMN_DIGIT);

		assertCursor(3 * GROUP_SIZE + 2);
		assertSelected(name(7), name(13));

		group();

		assertCursor(13);
		assertSelected(name(7), name(13));
		move("down");
		assertSelected(name(14));
	}

	/** Tests that the arrow keys continue at the place of a group header after ungrouping. */
	public void testUngroupingWithTheCursorOnAHeader() {
		group(COLUMN_DIGIT);
		int header = 3 * GROUP_SIZE;
		select(header, false);
		assertCursor(header);
		select(header, false);
		assertCursor(header);

		group();

		assertCursor(NONE);
		move("down");
		assertSelected(name(3));
	}

	/** Tests that the arrow keys continue around a collapsed group whose member had the cursor. */
	public void testCollapsingTheGroupOfTheRow() {
		group(COLUMN_DIGIT);
		click(name(13));
		int header = 3 * GROUP_SIZE;

		expand(header, false);
		assertCursor(NONE);
		assertSelected(name(13));
		expand(header, true);
		assertCursor(header + 2);

		expand(header, false);
		move("up");
		assertCursor(header);

		expand(header, true);
		click(name(13));
		expand(header, false);
		move("down");
		assertCursor(header + 1);
	}

	/** Tests that the cursor is on its row when a group above it is collapsed. */
	public void testCollapsingAGroupAbove() {
		group(COLUMN_DIGIT);
		click(name(13));

		expand(0, false);

		assertCursor(2 * GROUP_SIZE + 1 + 2);
		move("down");
		assertSelected(name(23));
	}

	/** Tests that the cursor of a tree table is on its row when rows above it come and go. */
	public void testTreeTable() {
		_table = treeTable();
		click(B);
		assertCursor(1);

		_table.expandRows(List.of(A));
		assertCursor(3);
		expand(0, false);
		assertCursor(1);
		assertSelected(B);

		sort("desc");
		assertCursor(1);
		_table.expandRows(List.of(A));
		click(A);
		assertCursor(2);
		sort("asc");
		assertCursor(0);
	}

	/** Tests that the arrow keys continue around a collapsed row whose child had the cursor. */
	public void testCollapsingTheParentInATreeTable() {
		for (String direction : List.of("down", "up")) {
			_table = treeTable();
			_table.expandRows(List.of(A));
			click(A2);

			expand(0, false);
			assertCursor(NONE);
			assertSelected(A2);
			expand(0, true);
			assertCursor(2);

			expand(0, false);
			move(direction);
			assertSelected("down".equals(direction) ? B : A);
		}
	}

	private TestTable treeTable() {
		Map<String, List<String>> children = Map.of(A, List.of(A1, A2), B, List.of(B1));
		TreeStructure<String, String> structure = new TreeStructure<>() {
			@Override
			public List<String> roots() {
				return List.of(A, B, C);
			}

			@Override
			public List<String> children(String node) {
				return children.getOrDefault(node, List.of());
			}

			@Override
			public boolean isLeaf(String node) {
				return children(node).isEmpty();
			}

			@Override
			public String businessObject(String node) {
				return node;
			}
		};
		return new TestTable(_context,
			new DefaultTableView<>(columns(), new TreeRowSource<>(structure, columns()), multiSelection()), true);
	}

	private static TableViewState multiSelection() {
		TableViewState state = DefaultTableView.initialState(columns(), SortSpec.NONE, List.of());
		state.setSelection(Selection.none(SelectionMode.MULTI));
		return state;
	}

	private void sort(String direction) {
		_table.executeClientCommand(TableViewControl.CMD_SORT,
			Map.of(SortArguments.COLUMN, COLUMN_VALUE, SortArguments.DIRECTION, direction));
	}

	private void group(String... columns) {
		_table.setGroupedColumns(List.of(columns));
	}

	private void expand(int rowIndex, boolean expanded) {
		_table.executeClientCommand(TableViewControl.CMD_EXPAND, Map.of(
			ExpandArguments.ROW_ID, _table.rowIdAt(rowIndex),
			ExpandArguments.EXPANDED, Boolean.valueOf(expanded)));
	}

	private void click(String row) {
		select(indexOf(row), false);
	}

	private void ctrlClick(String row) {
		select(indexOf(row), true);
	}

	private void select(int rowIndex, boolean ctrl) {
		_table.executeClientCommand(TableViewControl.CMD_SELECT, Map.of(
			SelectRowArguments.ROW_ID, _table.rowIdAt(rowIndex),
			SelectRowArguments.CTRL_KEY, Boolean.valueOf(ctrl)));
	}

	private int indexOf(String row) {
		var rows = _table.getView().rows(0, _table.getView().rowCount());
		for (int n = 0; n < rows.size(); n++) {
			if (row.equals(rows.get(n).data())) {
				return n;
			}
		}
		throw new AssertionError("Not displayed: " + row);
	}

	private void move(String direction) {
		_table.executeClientCommand(TableViewControl.CMD_MOVE_SELECTION,
			Map.of(MoveSelectionArguments.DIRECTION, direction));
	}

	private void extend(String direction) {
		_table.executeClientCommand(TableViewControl.CMD_MOVE_SELECTION,
			Map.of(MoveSelectionArguments.DIRECTION, direction, MoveSelectionArguments.EXTEND, Boolean.TRUE));
	}

	private void assertCursor(int rowIndex) {
		assertEquals(Integer.valueOf(rowIndex), _table.clientState(CURSOR_INDEX));
	}

	/** Checks that exactly the given rows are selected. */
	private void assertSelected(String... rows) {
		Set<Object> data = new HashSet<>(_table.getView().containedData(_table.getSelectedKeys()).values());
		assertEquals(Set.<Object> of((Object[]) rows), data);
	}

	private static String name(int n) {
		return String.format("r%03d", Integer.valueOf(n));
	}

	private static List<Column<String, ?>> columns() {
		return List.of(
			DefaultColumn.<String, String> builder(COLUMN_VALUE, row -> row).sort(() -> Comparator.naturalOrder())
				.build(),
			DefaultColumn.<String, String> builder(COLUMN_DIGIT, row -> row.substring(row.length() - 1)).build());
	}

	/** Suite requiring the resources the table builds its column headers from. */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestTableCursorPlace.class,
				ThreadContextManager.Module.INSTANCE, ResourcesModule.Module.INSTANCE));
	}

}
