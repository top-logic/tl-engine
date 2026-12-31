/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.react.control.table;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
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
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.common.ReactTextControl;
import com.top_logic.layout.react.control.table.CellControlFactory;
import com.top_logic.layout.react.control.table.ScrollArguments;
import com.top_logic.layout.react.control.table.SearchArguments;
import com.top_logic.layout.react.control.table.TableViewControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.table.CellContent;
import com.top_logic.table.Column;
import com.top_logic.table.Row;
import com.top_logic.table.Selection;
import com.top_logic.table.SelectionMode;
import com.top_logic.table.SortSpec;
import com.top_logic.table.TableView;
import com.top_logic.table.TableViewState;
import com.top_logic.table.impl.DefaultColumn;
import com.top_logic.table.impl.DefaultTableView;
import com.top_logic.table.impl.DelegatingColumn;
import com.top_logic.table.impl.ListRowSource;

/**
 * Tests the window of rows a {@link TableViewControl} sends for the viewport its client reports.
 */
public class TestTableViewport extends TestCase {

	/** The name of the first column. */
	private static final String COLUMN_NAME = "name";

	/** The name of a column that may keep the controls of its cells. */
	private static final String COLUMN_INPUT = "input";

	/** State key of the rows sent. */
	private static final String ROWS = "rows";

	/** State key of the index of the first row sent. */
	private static final String VIEWPORT_START = "viewportStart";

	/** State key of the first row of the viewport. */
	private static final String SCROLL_START = "scrollStart";

	/** Client state key of the number of rows in the window the body showed last. */
	private static final String SCROLL_ROWS = "scrollRows";

	/** The client's command reporting the rows the viewport shows. */
	private static final String CMD_SCROLL = "scroll";

	/** The rows sent before and after the viewport. */
	private static final int PREFETCH_ROWS = 20;

	/** The number of rows of the table, more than a viewport may show. */
	private static final int ROW_COUNT = 5000;

	/** A control exposing what it pushed to the client. */
	private static final class TestTable extends TableViewControl<String> {

		TestTable(ReactContext context, TableView<String> view) {
			super(context, view, false);
		}

		Object clientState(String key) {
			return getState(key);
		}
	}

	private SSEUpdateQueue _queue;

	private TestTable _table;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		List<String> items = new ArrayList<>(ROW_COUNT);
		for (int n = 0; n < ROW_COUNT; n++) {
			items.add("row " + n);
		}
		List<Column<String, ?>> columns =
			List.of(DefaultColumn.<String, String> builder(COLUMN_NAME, item -> item).build());
		_queue = new SSEUpdateQueue();
		_table = table(columns, new ListRowSource<>(items, columns));
	}

	private TestTable table(List<Column<String, ?>> columns, ListRowSource<String> source) {
		TableViewState state = DefaultTableView.initialState(columns, SortSpec.NONE, List.of());
		state.setSelection(Selection.none(SelectionMode.MULTI));
		ReactContext context = new DefaultReactContext("", "test", _queue, new ReactWindowRegistry("test"));
		TestTable result = new TestTable(context, new DefaultTableView<>(columns, source, state));
		result.attach();
		return result;
	}

	/**
	 * Tests that the rows of a viewport fitting into a table body are sent with the prefetched rows
	 * around them.
	 */
	public void testSendsViewportWithPrefetch() {
		scroll(1000, 19);
		assertEquals(1000 - PREFETCH_ROWS, _table.clientState(VIEWPORT_START));
		assertEquals(19 + 2 * PREFETCH_ROWS, rows().size());
	}

	/**
	 * Tests that a viewport as high as all rows - reported by a body no container bounds - sends no
	 * more than {@link TableViewControl#MAX_VIEWPORT_ROWS} rows plus the prefetched ones, also with
	 * the updates following it.
	 */
	public void testLimitsViewport() {
		scroll(0, ROW_COUNT);
		assertEquals(TableViewControl.MAX_VIEWPORT_ROWS + PREFETCH_ROWS, rows().size());

		scroll(1000, ROW_COUNT);
		assertEquals(TableViewControl.MAX_VIEWPORT_ROWS + 2 * PREFETCH_ROWS, rows().size());

		_table.executeClientCommand(TableViewControl.CMD_SEARCH, Map.of(SearchArguments.TERM, "row"));
		assertTrue(rows().size() <= TableViewControl.MAX_VIEWPORT_ROWS + 2 * PREFETCH_ROWS);
	}

	/**
	 * Tests that the state names the window the body showed last, for a body mounted again.
	 */
	public void testNamesShownWindow() {
		scroll(40, 12);
		assertEquals(40, _table.clientState(SCROLL_START));
		assertEquals(12, _table.clientState(SCROLL_ROWS));
	}

	/**
	 * Tests that a negative start is taken as the first row and an empty viewport as one row.
	 */
	public void testNormalizesInvalidViewport() {
		scroll(-5, 0);
		assertEquals(0, _table.clientState(SCROLL_START));
		assertEquals(1 + PREFETCH_ROWS, rows().size());
	}

	/**
	 * Tests that {@link TableViewControl#rebuildCells(Map)} replaces the named cells only, and leaves
	 * rows without cells and unknown columns alone.
	 */
	public void testRebuildCells() {
		List<ReactControl> before = cells();
		_table.rebuildCells(Map.of("row 1", List.of(COLUMN_NAME), "row 2", List.of("unknown"),
			"row " + (ROW_COUNT - 1), List.of(COLUMN_NAME), "unknown", List.of(COLUMN_NAME)));
		List<ReactControl> after = cells();
		assertEquals(before.size(), after.size());
		for (int n = 0; n < before.size(); n++) {
			assertEquals("row " + n, n == 1, before.get(n) != after.get(n));
		}
		assertTrue(_table.stateAsJSON().contains(after.get(1).getID()));
		assertFalse(_table.stateAsJSON().contains('"' + before.get(1).getID() + '"'));
	}

	/**
	 * Tests that a refresh keeps the cells their column updates, with the tooltip and the styling
	 * computed again, and builds all others again.
	 */
	public void testRefreshKeepsUpdatedCells() {
		Set<String> kept = new HashSet<>(Set.of("a", "b"));
		Set<String> failing = new HashSet<>();
		Map<String, Object> displays = new HashMap<>();
		String[] version = { "1" };
		Column<String, String> name = DefaultColumn.<String, String> builder(COLUMN_NAME, item -> item).build();
		List<Column<String, ?>> columns = List.of(name,
			new DelegatingColumn<>(DefaultColumn.<String, String> builder(COLUMN_INPUT, item -> item).build()) {
				@Override
				public CellContent renderCell(String row) {
					return CellContent.withTooltip(super.renderCell(row), row + version[0]);
				}

				@Override
				public String cssClass(String row) {
					return "class" + version[0];
				}

				@Override
				public boolean updateCell(String row, Object display) {
					if (failing.contains(row)) {
						throw new IllegalStateException("Cannot update.");
					}
					displays.put(row, display);
					return kept.contains(row);
				}
			});
		ListRowSource<String> source = new ListRowSource<>(new ArrayList<>(List.of("a", "b", "c")), columns);
		TestTable table = table(columns, source);
		Map<String, ReactControl> before = controls(table);

		version[0] = "2";
		kept.remove("b");
		source.setElements(List.of("c", "b", "a"));
		table.refreshData();

		Map<String, ReactControl> after = controls(table);
		assertEquals(Set.of("a", "b", "c"), displays.keySet());
		assertSame(before.get("a/" + COLUMN_INPUT), displays.get("a"));
		before.forEach((cell, control) -> {
			boolean stays = cell.equals("a/" + COLUMN_INPUT);
			assertEquals(cell, stays, after.get(cell) == control);
			assertEquals(cell, stays, _queue.getControl(control.getID()) != null);
		});
		for (Object row : (List<?>) table.clientState(ROWS)) {
			Map<?, ?> state = (Map<?, ?>) row;
			assertEquals("In the order of the columns.", List.of(COLUMN_NAME, COLUMN_INPUT),
				List.copyOf(((Map<?, ?>) state.get("cells")).keySet()));
			assertTrue(((Map<?, ?>) state.get("tooltips")).get(COLUMN_INPUT).toString().endsWith("2"));
			assertEquals(Map.of(COLUMN_INPUT, "class2"), state.get("cellClasses"));
		}

		// A failure leaves no disposed cell behind: the next refresh updates the cells.
		failing.add("a");
		try {
			table.refreshData();
			fail("The failure must be reported.");
		} catch (IllegalStateException ex) {
			assertEquals("Cannot update.", ex.getMessage());
		}
		failing.clear();
		table.refreshData();
		assertSame(after.get("a/" + COLUMN_INPUT), controls(table).get("a/" + COLUMN_INPUT));
		Map<String, ReactControl> rebuilt = controls(table);
		assertEquals(after.keySet(), rebuilt.keySet());
		after.forEach((cell, control) -> assertEquals(cell, cell.equals("a/" + COLUMN_INPUT), rebuilt.get(cell) == control));

		// The cells of a hidden column and of a row that is gone are disposed.
		ReactControl hidden = rebuilt.get("a/" + COLUMN_NAME);
		table.getView().setColumnOrder(List.of(COLUMN_INPUT));
		table.refreshData();
		assertSame(rebuilt.get("a/" + COLUMN_INPUT), controls(table).get("a/" + COLUMN_INPUT));
		assertNull(_queue.getControl(hidden.getID()));
		source.setElements(List.of("b"));
		table.refreshData();
		assertNull(_queue.getControl(rebuilt.get("a/" + COLUMN_INPUT).getID()));
	}

	/**
	 * Tests that a cell keeps the control its content updates, however the cell is built again, and
	 * that the control is disposed when it does not.
	 */
	public void testKeepsControlUpdatedByContent() {
		Set<Object> refused = new HashSet<>();
		int[] updates = { 0 };
		Column<String, String> name = DefaultColumn.<String, String> builder(COLUMN_NAME, item -> item)
			.renderer(item -> new CellContent.Raw(new CellControlFactory() {
				@Override
				public ReactControl create(ReactContext context) {
					return new ReactTextControl(context, item);
				}

				@Override
				public boolean update(ReactControl display) {
					updates[0]++;
					return !refused.contains(item);
				}
			}))
			.build();
		List<Column<String, ?>> columns = List.of(name);
		TestTable table = table(columns, new ListRowSource<>(new ArrayList<>(List.of("a", "b")), columns));
		Map<String, ReactControl> before = controls(table);
		assertEquals("There is nothing to update.", 0, updates[0]);

		table.refreshData();
		table.invalidateRowCells(List.of("a", "b"));
		table.rebuildCells(Map.of("a", List.of(COLUMN_NAME)));
		assertEquals(5, updates[0]);
		assertEquals(before, controls(table));

		refused.add("a");
		table.refreshData();
		Map<String, ReactControl> after = controls(table);
		ReactControl replaced = before.get("a/" + COLUMN_NAME);
		assertNotSame(replaced, after.get("a/" + COLUMN_NAME));
		assertNull(_queue.getControl(replaced.getID()));
		assertSame(before.get("b/" + COLUMN_NAME), after.get("b/" + COLUMN_NAME));
	}

	/** The controls of the cells, by row and column. */
	private static Map<String, ReactControl> controls(TestTable table) {
		Map<String, ReactControl> result = new HashMap<>();
		List<Row<String>> rows = table.getView().rows(0, table.getView().rowCount());
		for (int n = 0; n < rows.size(); n++) {
			Map<?, ?> cells = (Map<?, ?>) ((Map<?, ?>) ((List<?>) table.clientState(ROWS)).get(n)).get("cells");
			String row = rows.get(n).data();
			cells.forEach((column, control) -> result.put(row + "/" + column, (ReactControl) control));
		}
		return result;
	}

	private List<ReactControl> cells() {
		return _table.scriptingItems().stream().map(item -> item.controls().get(0)).toList();
	}

	private void scroll(int start, int count) {
		_table.executeClientCommand(CMD_SCROLL,
			Map.of(ScrollArguments.START, Integer.valueOf(start), ScrollArguments.COUNT, Integer.valueOf(count)));
	}

	private List<?> rows() {
		return (List<?>) _table.clientState(ROWS);
	}

	/** Suite requiring the resources the table builds its texts from. */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestTableViewport.class,
				ThreadContextManager.Module.INSTANCE, ResourcesModule.Module.INSTANCE));
	}

}
