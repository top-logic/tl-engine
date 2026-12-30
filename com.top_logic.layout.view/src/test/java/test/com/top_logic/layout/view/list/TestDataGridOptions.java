/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.list;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.layout.view.element.AbstractSelectableTest;

import com.top_logic.basic.json.JSON;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.datagrid.ColumnSizing;
import com.top_logic.layout.react.control.datagrid.ReactDataGridControl;
import com.top_logic.layout.react.control.identity.ProjectionMode;
import com.top_logic.layout.view.list.DataGridElement;
import com.top_logic.layout.view.list.I18NConstants;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests the options of a {@code <data-grid>} deciding how its headers and columns are displayed:
 * {@link DataGridElement.Config#getShowCounts()},
 * {@link DataGridElement.Config#getShowColumnHeaders()},
 * {@link DataGridElement.Config#getShowRowHeaders()},
 * {@link DataGridElement.Config#getColumnWidth()} and
 * {@link DataGridElement.Config#getColumnSizing()}.
 */
public class TestDataGridOptions extends AbstractSelectableTest {

	private static final String WITH_ROWS = "rows='[\"r1\", \"r2\"]' row='\"r1\"'";

	/** A grid of the columns "a", "b" and "c" with further attributes and further content. */
	private static final String GRID = """
		<view>
			<data-grid column='"b"' columns='["a", "b", "c"]' inputs="locked as width" items='["i"]' %s>
				%s
				<card><text input="element"/></card>
			</data-grid>
		</view>
		""";

	/** Without the options, a grid shows its headers with counts and shares the width. */
	public void testDefaults() throws Exception {
		for (String rows : List.of("", WITH_ROWS)) {
			ReactControl grid = attachedControl(GRID.formatted(rows, ""));
			assertOptions(grid, true, true, true, ColumnSizing.FILL);
			assertEquals(Arrays.asList(null, null, null), widths(grid));
			dispose(grid);
		}
	}

	/** Each switch reaches the client on its own. */
	public void testSwitches() throws Exception {
		for (String rows : List.of("", WITH_ROWS)) {
			assertDisplayed(rows + " show-counts='false'", false, true, true, ColumnSizing.FILL);
			assertDisplayed(rows + " show-column-headers='false'", true, false, true, ColumnSizing.FILL);
			assertDisplayed(rows + " show-row-headers='false'", true, true, false, ColumnSizing.FILL);
			assertDisplayed(rows + " column-sizing='content'", true, true, true, ColumnSizing.CONTENT);
		}
	}

	private void assertDisplayed(String attributes, boolean counts, boolean columnHeaders, boolean rowHeaders,
			ColumnSizing sizing) throws Exception {
		ReactControl grid = attachedControl(GRID.formatted(attributes, ""));
		assertOptions(grid, counts, columnHeaders, rowHeaders, sizing);
		dispose(grid);
	}

	/** A column has the computed width; a column the function computes nothing for has none. */
	public void testColumnWidth() throws Exception {
		for (String rows : List.of("", WITH_ROWS)) {
			ReactControl grid = attachedControl(GRID.formatted(rows,
				"<column-width>if($column == 'a', 80, if($column == 'b', 120.5, null))</column-width>"));
			assertEquals(Arrays.asList(80.0, 120.5, null), widths(grid));
			dispose(grid);
		}
	}

	/** The width function sees the column value by the name the grid gives it. */
	public void testColumnAs() throws Exception {
		ReactControl grid = attachedControl(GRID.formatted("column-as='lane'",
			"<column-width>if($lane == 'c', 40, null)</column-width>"));
		assertEquals(Arrays.asList(null, null, 40.0), widths(grid));
		dispose(grid);
	}

	/** A left-out column takes its width along. */
	public void testHiddenColumn() throws Exception {
		ReactControl grid = attachedControl(GRID.formatted(WITH_ROWS + " hide-empty-columns='true'",
			"<column-width>if($column == 'a', 80, if($column == 'b', 120, null))</column-width>"));
		assertEquals(List.of(120.0), widths(grid));
		dispose(grid);
	}

	/** A new value of an input computes the widths anew. */
	public void testInputChange() throws Exception {
		for (String rows : List.of("", WITH_ROWS)) {
			_locked.set(100);
			ReactControl grid = attachedControl(GRID.formatted(rows,
				"<column-width>if($column == 'a', $width, null)</column-width>"));
			assertEquals(Arrays.asList(100.0, null, null), widths(grid));

			_locked.set(200);
			assertEquals(Arrays.asList(200.0, null, null), widths(grid));

			_locked.set(null);
			assertEquals(Arrays.asList(null, null, null), widths(grid));
			dispose(grid);
		}
	}

	/** A result that is no positive number is reported naming the column. */
	public void testInvalidWidth() throws Exception {
		for (String result : List.of("0", "-5", "'wide'", "true")) {
			try {
				attachedControl(GRID.formatted("",
					"<column-label>'Label ' + $column</column-label>"
						+ "<column-width>if($column == 'b', " + result + ", null)</column-width>"));
				fail("Not a width: " + result);
			} catch (TopLogicException ex) {
				assertEquals(I18NConstants.ERROR_INVALID_COLUMN_WIDTH__COLUMN_WIDTH, ex.getErrorKey().plain());
				assertEquals("Label b", ex.getErrorKey().arguments()[0]);
			}
		}
	}

	/** An invalid width computed for a new input value leaves the displayed grid as it is. */
	public void testInvalidWidthOnInputChange() throws Exception {
		_locked.set(100);
		ReactControl grid = attachedControl(GRID.formatted("",
			"<column-width>if($column == 'a', $width, null)</column-width>"));
		try {
			_locked.set(-1);
			fail("Not a width.");
		} catch (TopLogicException ex) {
			assertEquals(I18NConstants.ERROR_INVALID_COLUMN_WIDTH__COLUMN_WIDTH, ex.getErrorKey().plain());
		}
		assertEquals(Arrays.asList(100.0, null, null), widths(grid));
		dispose(grid);
	}

	/**
	 * The headless projection names columns and rows also where their headers are not displayed, and
	 * says nothing about how they are drawn.
	 */
	public void testProjectionWithoutHeaders() throws Exception {
		ReactControl plain = attachedControl(GRID.formatted(WITH_ROWS, ""));
		ReactControl hidden = attachedControl(GRID.formatted(WITH_ROWS
			+ " show-counts='false' show-column-headers='false' show-row-headers='false' column-sizing='content'",
			"<column-width>50</column-width>"));
		assertEquals(projection(plain), projection(hidden));
		dispose(plain);
		dispose(hidden);
	}

	/** The headless projection of the grid without the IDs, which are allocated per control. */
	private static String projection(ReactControl grid) {
		return String.valueOf(grid.scriptingScalarState(ProjectionMode.KEY)).replaceAll("id=v\\d+", "id");
	}

	private static void assertOptions(ReactControl grid, boolean counts, boolean columnHeaders, boolean rowHeaders,
			ColumnSizing sizing) throws Exception {
		Map<?, ?> state = state(grid);
		assertEquals(counts, state.get(ReactDataGridControl.SHOW_COUNTS));
		assertEquals(columnHeaders, state.get(ReactDataGridControl.SHOW_COLUMN_HEADERS));
		assertEquals(rowHeaders, state.get(ReactDataGridControl.SHOW_ROW_HEADERS));
		assertEquals(sizing.getExternalName(), state.get(ReactDataGridControl.COLUMN_SIZING));
	}

	/** The widths of the displayed columns, {@code null} for a column without one. */
	private static List<Double> widths(ReactControl grid) throws Exception {
		List<Double> result = new ArrayList<>();
		for (Object column : (List<?>) state(grid).get(ReactDataGridControl.COLUMNS)) {
			Number width = (Number) ((Map<?, ?>) column).get(ReactDataGridControl.COLUMN_WIDTH);
			result.add(width == null ? null : Double.valueOf(width.doubleValue()));
		}
		return result;
	}

	private static Map<?, ?> state(ReactControl grid) throws Exception {
		return (Map<?, ?>) JSON.fromString(grid.stateAsJSON());
	}

	/** The test suite. */
	public static Test suite() {
		return selectableSuite(TestDataGridOptions.class);
	}

}
