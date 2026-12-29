/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.table;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import junit.framework.TestCase;

import com.top_logic.basic.util.ResKey;
import com.top_logic.model.annotate.ui.ValueColor;
import com.top_logic.table.CellContent;
import com.top_logic.table.Column;
import com.top_logic.table.ColumnAlignment;
import com.top_logic.table.ColumnFilter;
import com.top_logic.table.ColumnOption;
import com.top_logic.table.ColumnView;
import com.top_logic.table.FilterInput;
import com.top_logic.table.FilterCodec;
import com.top_logic.table.FilterState;
import com.top_logic.table.GroupSpec;
import com.top_logic.table.NamedFilter;
import com.top_logic.table.NamedFilterStore;
import com.top_logic.table.ColumnFilterState;
import com.top_logic.table.Row;
import com.top_logic.table.RowKind;
import com.top_logic.table.Sort;
import com.top_logic.table.SortColumn;
import com.top_logic.table.SortDirection;
import com.top_logic.table.SortSpec;
import com.top_logic.table.TableId;
import com.top_logic.table.TableView;
import com.top_logic.table.TableViewListener;
import com.top_logic.table.TableViewState;
import com.top_logic.table.ViewStateStore;
import com.top_logic.table.filter.ComparableColumnFilter;
import com.top_logic.table.filter.RangeFilterState;
import com.top_logic.table.filter.TextColumnFilter;
import com.top_logic.table.filter.TextFilterState;
import com.top_logic.table.filter.TextMatchMode;
import com.top_logic.table.impl.DefaultColumn;
import com.top_logic.table.impl.DefaultTableView;
import com.top_logic.table.impl.DelegatingColumn;
import com.top_logic.table.impl.ListRowSource;
import com.top_logic.table.impl.NamedFilterCodec;
import com.top_logic.table.impl.TableViewStateCodec;
import com.top_logic.table.impl.TransientViewStateStore;

/**
 * Test for {@link DefaultTableView}: column descriptors, cell rendering and the command
 * surface (sort, filter, reorder, visibility) over an in-memory {@link ListRowSource}.
 */
public class TestDefaultTableView extends TestCase {

	private record Person(String name, int age) {
		// Test fixture.
	}

	private record Contains(String needle) implements FilterState {
		@Override
		public boolean isEmpty() {
			return needle.isEmpty();
		}
	}

	/** An in-memory {@link ViewStateStore} routing through the JSON codec, like the real store. */
	private static final class MapViewStateStore implements ViewStateStore {
		private final java.util.Map<String, java.util.Map<String, Object>> _data = new java.util.HashMap<>();

		@Override
		public TableViewState load(TableId id, com.top_logic.table.FilterCodec filters) {
			java.util.Map<String, Object> json = _data.get(id.value());
			if (json == null) {
				return null;
			}
			TableViewState state = new TableViewState();
			TableViewStateCodec.readInto(state, json, filters);
			return state;
		}

		@Override
		public void save(TableId id, TableViewState state, com.top_logic.table.FilterCodec filters) {
			_data.put(id.value(), TableViewStateCodec.toJson(state, filters));
		}
	}

	private List<Column<Person, ?>> personColumns() {
		Column<Person, String> name = DefaultColumn.<Person, String> builder("name", Person::name)
			.sort(() -> Comparator.naturalOrder())
			.filter(new ColumnFilter<>() {
				@Override
				public FilterInput input() {
					return new FilterInput.Text();
				}

				@Override
				public Predicate<String> predicate(FilterState state) {
					return value -> value != null && value.contains(((Contains) state).needle());
				}
			})
			.width(200)
			.build();
		Column<Person, Integer> age = DefaultColumn.<Person, Integer> builder("age", Person::age)
			.sort(() -> Comparator.naturalOrder())
			.alignment(ColumnAlignment.END)
			.build();
		return List.of(name, age);
	}

	private List<Person> people() {
		return List.of(
			new Person("Charlie", 30),
			new Person("alice", 25),
			new Person("Bob", 40));
	}

	private TableView<Person> newView() {
		List<Column<Person, ?>> columns = personColumns();
		return DefaultTableView.create(columns, new ListRowSource<>(people(), columns));
	}

	private TableView<Person> newView(ViewStateStore store, TableId id) {
		List<Column<Person, ?>> columns = personColumns();
		return DefaultTableView.create(columns, new ListRowSource<>(people(), columns), store, id);
	}

	private List<String> names(TableView<Person> view) {
		return view.rows(0, view.rowCount()).stream().map(r -> r.data().name()).toList();
	}

	public void testColumnsDescriptor() {
		List<ColumnView> columns = newView().columns();
		assertEquals(2, columns.size());
		ColumnView name = columns.get(0);
		assertEquals("name", name.name());
		assertEquals(200, name.width());
		assertTrue(name.sortable());
		assertTrue(name.filterable());
		assertNull(name.sortDirection());
		assertEquals(0, name.sortPriority());
	}

	/** The view of a column carries the alignment the column reports, the start by default. */
	public void testColumnViewCarriesTheAlignment() {
		List<ColumnView> columns = newView().columns();

		assertEquals(ColumnAlignment.START, columns.get(0).alignment());
		assertEquals(ColumnAlignment.END, columns.get(1).alignment());
	}

	/** The view of a column tells whether the column aggregates the rows of a group. */
	public void testColumnViewCarriesWhetherTheColumnAggregates() {
		List<Column<Person, ?>> columns = List.of(
			DefaultColumn.<Person, String> builder("name", Person::name).build(),
			DefaultColumn.<Person, Integer> builder("age", Person::age)
				.aggregate(group -> CellContent.text(String.valueOf(group.size())))
				.build());
		TableView<Person> view = DefaultTableView.create(columns, new ListRowSource<>(people(), columns));

		assertFalse(view.columns().get(0).aggregates());
		assertTrue(view.columns().get(1).aggregates());
	}

	public void testCellRendering() {
		TableView<Person> view = newView();
		Row<Person> first = view.rows(0, 1).get(0);
		CellContent content = view.cell(first, "name");
		assertTrue(content instanceof CellContent.Text);
		assertEquals("Charlie", ((CellContent.Text) content).text());
	}

	public void testSortCommandUpdatesRowsAndHeader() {
		TableView<Person> view = newView();
		view.sort(SortSpec.ascending("name"));
		assertEquals(List.of("Bob", "Charlie", "alice"), names(view));

		ColumnView name = view.columns().get(0);
		assertEquals(SortDirection.ASC, name.sortDirection());
		assertEquals(1, name.sortPriority());
	}

	/**
	 * A view over people with a sortable "team" column that is empty for some of them, and holds
	 * a {@link Sort#isTrailing(Object) trailing} value (starting with "#") for others.
	 */
	private TableView<Person> newViewWithEmptyCells() {
		Map<String, String> teams =
			Map.of("Charlie", "red", "Bob", "blue", "Dave", "green", "Eve", "#b", "Frank", "#a");
		Sort<String> teamSort = new Sort<>() {
			@Override
			public Comparator<String> comparator() {
				return Comparator.naturalOrder();
			}

			@Override
			public boolean isTrailing(String value) {
				return value.startsWith("#");
			}
		};
		List<Column<Person, ?>> columns = List.of(
			DefaultColumn.<Person, String> builder("name", Person::name)
				.sort(() -> Comparator.naturalOrder())
				.build(),
			DefaultColumn.<Person, String> builder("team", p -> teams.get(p.name()))
				.sort(teamSort)
				.build());
		List<Person> rows = List.of(
			new Person("Charlie", 30),
			new Person("alice", 25),
			new Person("Eve", 35),
			new Person("Bob", 40),
			new Person("Frank", 45),
			new Person("Dave", 20));
		return DefaultTableView.create(columns, new ListRowSource<>(rows, columns));
	}

	public void testEmptyCellsSortLastAscending() {
		TableView<Person> view = newViewWithEmptyCells();
		view.sort(new SortSpec(List.of(new SortColumn("team", true), new SortColumn("name", true))));
		assertEquals("Values ascending, then trailing values ascending, then empty cells.",
			List.of("Bob", "Dave", "Charlie", "Frank", "Eve", "alice"), names(view));
	}

	public void testEmptyCellsSortLastDescending() {
		TableView<Person> view = newViewWithEmptyCells();
		view.sort(new SortSpec(List.of(new SortColumn("team", false), new SortColumn("name", true))));
		assertEquals("Values descending, then trailing values still ascending, then empty cells.",
			List.of("Charlie", "Dave", "Bob", "Frank", "Eve", "alice"), names(view));
	}

	public void testEmptyGroupLastInBothDirections() {
		TableView<Person> view = newViewWithEmptyCells();
		view.group(new GroupSpec(List.of("team")));

		view.sort(new SortSpec(List.of(new SortColumn("team", true))));
		assertEquals(Arrays.asList("blue", "green", "red", "#a", "#b", null), groupValues(view));

		view.sort(new SortSpec(List.of(new SortColumn("team", false))));
		assertEquals(Arrays.asList("red", "green", "blue", "#a", "#b", null), groupValues(view));
	}

	public void testFilterCommand() {
		TableView<Person> view = newView();
		view.filter("name", new Contains("li"));
		assertEquals(List.of("Charlie", "alice"), names(view));

		// Clearing with an empty state restores all rows.
		view.filter("name", new Contains(""));
		assertEquals(3, view.rowCount());
	}

	public void testInvertedFilterAcceptsNonMatching() {
		TableView<Person> view = newView();
		// "Charlie" and "alice" contain "li"; inverting keeps exactly the rest.
		view.filter("name", ColumnFilterState.invert(new Contains("li")));
		assertEquals(List.of("Bob"), names(view));
	}

	public void testFilterPersistedAndRestored() {
		ViewStateStore store = new MapViewStateStore();
		TableId id = new TableId("t-filter");

		List<Column<Person, ?>> columns1 = textFilterColumns();
		TableView<Person> view1 =
			DefaultTableView.create(columns1, new ListRowSource<>(people(), columns1), store, id);
		view1.filter("name", TextFilterState.contains("li"));
		assertEquals(List.of("Charlie", "alice"), names(view1));

		// A fresh view over the same store restores the persisted filter (and re-applies it).
		List<Column<Person, ?>> columns2 = textFilterColumns();
		TableView<Person> view2 =
			DefaultTableView.create(columns2, new ListRowSource<>(people(), columns2), store, id);
		assertEquals(List.of("Charlie", "alice"), names(view2));
	}

	public void testSearchCommand() {
		TableView<Person> view = newView();
		view.search(TextFilterState.contains("li"));
		assertEquals(List.of("Charlie", "alice"), names(view));

		// Clearing with an empty term restores all rows.
		view.search(TextFilterState.contains(""));
		assertEquals(3, view.rowCount());

		view.search(TextFilterState.contains("li"));
		assertEquals(2, view.rowCount());

		// So does clearing with no term at all.
		view.search(null);
		assertEquals(3, view.rowCount());
	}

	public void testSearchLooksIntoEveryDisplayedColumn() {
		TableView<Person> view = newView();
		// "30" is the age of Charlie, found in the age column although the names hold no digit.
		view.search(TextFilterState.contains("30"));
		assertEquals(List.of("Charlie"), names(view));
	}

	public void testSearchAndColumnFilterIntersect() {
		TableView<Person> view = newView();
		// Column filter: name contains "li" -> Charlie, alice. Search: "30" -> Charlie.
		view.filter("name", new Contains("li"));
		view.search(TextFilterState.contains("30"));
		assertEquals("Intersection of the column filter and the search, not their union.",
			List.of("Charlie"), names(view));
	}

	public void testColumnFilterKeepsTheSearchInEffect() {
		TableView<Person> view = newView();
		view.search(TextFilterState.contains("li"));
		assertEquals(List.of("Charlie", "alice"), names(view));

		// Filtering afterwards narrows the searched rows further instead of replacing the search.
		view.filter("name", new Contains("a"));
		assertEquals(List.of("Charlie", "alice"), names(view));
		view.filter("name", new Contains("C"));
		assertEquals(List.of("Charlie"), names(view));

		// Clearing the filter leaves the search in effect.
		view.filter("name", new Contains(""));
		assertEquals(List.of("Charlie", "alice"), names(view));
	}

	public void testSearchExaminesOnlyDisplayedColumns() {
		TableView<Person> view = newView();
		view.search(TextFilterState.contains("30"));
		assertEquals(List.of("Charlie"), names(view));

		view.setColumnVisible("age", false);
		assertEquals("The only column holding the term is hidden, so nothing is found any more.",
			List.of(), names(view));

		view.setColumnVisible("age", true);
		assertEquals("Showing the column again brings the match back.", List.of("Charlie"), names(view));
	}

	public void testSearchScopeFollowsColumnSelection() {
		TableView<Person> view = newView();
		view.search(TextFilterState.contains("30"));
		view.setColumnOrder(List.of("name"));
		assertEquals("The age column is deselected, so its text is not searched.", List.of(), names(view));

		view.setColumnOrder(List.of("age", "name"));
		assertEquals(List.of("Charlie"), names(view));
	}

	public void testSearchPersistedAndRestored() {
		ViewStateStore store = new MapViewStateStore();
		TableId id = new TableId("t-search");

		TableView<Person> view1 = newView(store, id);
		view1.search(new TextFilterState("LI", false, TextMatchMode.CONTAINS));
		assertEquals(List.of("Charlie", "alice"), names(view1));

		// A fresh view over the same store restores the persisted search (and re-applies it).
		TableView<Person> view2 = newView(store, id);
		assertEquals("restored search re-applied to rows", List.of("Charlie", "alice"), names(view2));
		assertEquals("LI", view2.state().getSearch().pattern());
	}

	public void testStateReflectsSearch() {
		TableView<Person> view = newView();
		TextFilterState term = TextFilterState.contains("li");
		view.search(term);
		assertEquals(term, view.state().getSearch());

		view.search(TextFilterState.contains(""));
		assertNull("An empty term is no search.", view.state().getSearch());
	}

	private List<Column<Person, ?>> textFilterColumns() {
		Column<Person, String> name = DefaultColumn.<Person, String> builder("name", Person::name)
			.filter(TextColumnFilter.forStrings())
			.width(200)
			.build();
		Column<Person, Integer> age = DefaultColumn.<Person, Integer> builder("age", Person::age).build();
		return List.of(name, age);
	}

	public void testMoveColumn() {
		TableView<Person> view = newView();
		view.moveColumn("age", 0);
		assertEquals(List.of("age", "name"),
			view.columns().stream().map(ColumnView::name).toList());
	}

	public void testColumnVisibility() {
		TableView<Person> view = newView();
		view.setColumnVisible("age", false);
		assertEquals(List.of("name"),
			view.columns().stream().map(ColumnView::name).toList());
	}

	public void testColumnOptionsOfferHiddenColumnsLast() {
		TableView<Person> view = newView();
		view.setColumnVisible("age", false);

		List<ColumnOption> options = view.columnOptions();
		assertEquals(List.of("name", "age"), options.stream().map(ColumnOption::name).toList());
		assertTrue(options.get(0).visible());
		assertFalse("A hidden column is still offered as an option.", options.get(1).visible());
	}

	public void testColumnOptionsFollowDisplayOrder() {
		TableView<Person> view = newView();
		view.moveColumn("age", 0);
		assertEquals(List.of("age", "name"), view.columnOptions().stream().map(ColumnOption::name).toList());
	}

	public void testSetColumnOrderAppliesSelectionAndOrder() {
		TableView<Person> view = newView();
		view.setColumnOrder(List.of("age"));
		assertEquals(List.of("age"), view.columns().stream().map(ColumnView::name).toList());

		// The dropped column comes back through the same command, in the requested position.
		view.setColumnOrder(List.of("name", "age"));
		assertEquals(List.of("name", "age"), view.columns().stream().map(ColumnView::name).toList());
	}

	public void testSetColumnOrderIgnoresUnknownAndRepeatedColumns() {
		TableView<Person> view = newView();
		view.setColumnOrder(List.of("age", "missing", "age", "name"));
		assertEquals(List.of("age", "name"), view.columns().stream().map(ColumnView::name).toList());
	}

	public void testSetColumnOrderShrinksFrozenPrefix() {
		TableView<Person> view = newView();
		view.setFrozenColumnCount(2);
		view.setColumnOrder(List.of("name"));
		assertEquals("The frozen prefix cannot reach beyond the remaining columns.", 1, view.frozenColumnCount());
	}

	public void testResetRestoresDeclarationOrder() {
		TableView<Person> view = newView();
		view.setColumnOrder(List.of("age"));
		view.resetToDefaults();
		assertEquals(List.of("name", "age"), view.columns().stream().map(ColumnView::name).toList());
	}

	public void testColumnSelectionPersistedAndRestored() {
		ViewStateStore store = new MapViewStateStore();
		TableId id = new TableId("t-columns");

		TableView<Person> view1 = newView(store, id);
		view1.setColumnOrder(List.of("age"));

		TableView<Person> view2 = newView(store, id);
		// The hidden column is restored as an option, not as a displayed column.
		assertEquals(List.of("age"), view2.columns().stream().map(ColumnView::name).toList());
		assertEquals(List.of("age", "name"), view2.columnOptions().stream().map(ColumnOption::name).toList());
	}

	private TableView<Person> newViewOffering(String hiddenColumn, ViewStateStore store, TableId id) {
		List<Column<Person, ?>> columns = personColumns();
		return DefaultTableView.create(columns, new ListRowSource<>(people(), columns), store, id,
			SortSpec.NONE, List.of(hiddenColumn));
	}

	public void testColumnHiddenByDefaultIsOfferedNotDisplayed() {
		TableView<Person> view = newViewOffering("age", null, null);
		assertEquals(List.of("name"), view.columns().stream().map(ColumnView::name).toList());

		List<ColumnOption> options = view.columnOptions();
		assertEquals(List.of("name", "age"), options.stream().map(ColumnOption::name).toList());
		assertFalse(options.get(1).visible());

		view.setColumnOrder(List.of("age", "name"));
		view.resetToDefaults();
		assertEquals("Resetting must not show what the table only offers.", List.of("name"),
			view.columns().stream().map(ColumnView::name).toList());
	}

	public void testColumnHiddenByDefaultStaysHiddenOnRestore() {
		ViewStateStore store = new MapViewStateStore();
		TableId id = new TableId("t-offered");

		// A personalization that predates the offered column: it knows neither of its display nor of
		// its exclusion.
		TableViewState persisted = new TableViewState();
		persisted.setColumnOrder(List.of("name"));
		store.save(id, persisted, com.top_logic.table.FilterCodec.NONE);

		TableView<Person> view = newViewOffering("age", store, id);
		assertEquals("An offered column must not appear as a newly added one.", List.of("name"),
			view.columns().stream().map(ColumnView::name).toList());
		assertEquals(List.of("name", "age"), view.columnOptions().stream().map(ColumnOption::name).toList());
	}

	public void testColumnHiddenByDefaultCanBeSelected() {
		ViewStateStore store = new MapViewStateStore();
		TableId id = new TableId("t-select-offered");

		TableView<Person> view1 = newViewOffering("age", store, id);
		view1.setColumnOrder(List.of("age", "name"));
		assertEquals(List.of("age", "name"), view1.columns().stream().map(ColumnView::name).toList());

		// The choice outlives the session, even though the column is hidden by default.
		TableView<Person> view2 = newViewOffering("age", store, id);
		assertEquals(List.of("age", "name"), view2.columns().stream().map(ColumnView::name).toList());
	}

	/** A table whose last column is an action column the user cannot decide about. */
	private TableView<Person> newViewWithActionColumn() {
		List<Column<Person, ?>> columns = new ArrayList<>(personColumns());
		columns.add(DefaultColumn.<Person, Person> builder("_delete", row -> row)
			.label(ResKey.text(""))
			.selectable(false)
			.build());
		return DefaultTableView.create(columns, new ListRowSource<>(people(), columns));
	}

	public void testActionColumnIsNoOption() {
		TableView<Person> view = newViewWithActionColumn();
		assertEquals(List.of("name", "age", "_delete"), view.columns().stream().map(ColumnView::name).toList());
		assertEquals("A column holding a button has no label to offer.", List.of("name", "age"),
			view.columnOptions().stream().map(ColumnOption::name).toList());
	}

	public void testActionColumnKeepsItsPlace() {
		TableView<Person> view = newViewWithActionColumn();
		// The column selection knows nothing about the action column, so it cannot list it.
		view.setColumnOrder(List.of("age", "name"));
		assertEquals(List.of("age", "name", "_delete"), view.columns().stream().map(ColumnView::name).toList());
		assertFalse("Hiding an action column would take away its action for good.",
			view.state().getHiddenColumns().contains("_delete"));

		// Also when the selection drops a column.
		view.setColumnOrder(List.of("name"));
		assertEquals(List.of("name", "_delete"), view.columns().stream().map(ColumnView::name).toList());
	}

	public void testTrailingActionColumnStaysLast() {
		List<Column<Person, ?>> columns = new ArrayList<>(personColumns());
		columns.add(DefaultColumn.<Person, Person> builder("extra", row -> row).selectable(true).build());
		columns.add(DefaultColumn.<Person, Person> builder("_delete", row -> row)
			.label(ResKey.text(""))
			.selectable(false)
			.build());
		TableView<Person> view = DefaultTableView.create(columns, new ListRowSource<>(people(), columns));
		view.setColumnOrder(List.of("name", "age"));
		assertEquals(List.of("name", "age", "_delete"), view.columns().stream().map(ColumnView::name).toList());

		// Switching a further column on must not push the action column to the left of it.
		view.setColumnOrder(List.of("name", "age", "extra"));
		assertEquals(List.of("name", "age", "extra", "_delete"),
			view.columns().stream().map(ColumnView::name).toList());
	}

	public void testLeadingActionColumnStaysFirst() {
		List<Column<Person, ?>> columns = new java.util.ArrayList<>();
		columns.add(DefaultColumn.<Person, Person> builder("_detail", row -> row)
			.label(ResKey.text(""))
			.selectable(false)
			.build());
		columns.addAll(personColumns());
		TableView<Person> view = DefaultTableView.create(columns, new ListRowSource<>(people(), columns));
		view.setColumnOrder(List.of("age", "name"));
		assertEquals(List.of("_detail", "age", "name"), view.columns().stream().map(ColumnView::name).toList());
	}

	public void testConfiguredFrozenCountIsTheInitialState() {
		List<Column<Person, ?>> columns = personColumns();
		TableViewState initial = DefaultTableView.initialState(columns, SortSpec.NONE, List.of());
		initial.setFrozenCount(1);
		TableView<Person> view =
			new DefaultTableView<>(columns, new ListRowSource<>(people(), columns), initial, null, null, List.of());
		assertEquals(1, view.frozenColumnCount());
	}

	private TableView<Person> newFrozenView(ViewStateStore store, TableId id, int configuredFrozen) {
		List<Column<Person, ?>> columns = personColumns();
		TableViewState initial = DefaultTableView.initialState(columns, SortSpec.NONE, List.of());
		initial.setFrozenCount(configuredFrozen);
		return new DefaultTableView<>(columns, new ListRowSource<>(people(), columns), initial, store, id,
			List.of());
	}

	private static boolean storesFrozenCount(ViewStateStore store, TableId id) {
		return store.load(id, FilterCodec.NONE).isFrozenCountPersonal();
	}

	/**
	 * A stored state without a frozen count of the user keeps the configured count.
	 */
	public void testStoredStateWithoutFrozenCountKeepsConfigured() {
		ViewStateStore store = new MapViewStateStore();
		TableId id = new TableId("t-frozen-absent");

		newFrozenView(store, id, 1).sort(SortSpec.ascending("name"));
		assertFalse("The configured count is no choice of the user.", storesFrozenCount(store, id));

		assertEquals(1, newFrozenView(store, id, 1).frozenColumnCount());
	}

	/**
	 * A frozen count the user chose is stored and restored, also a deliberate unfreeze.
	 */
	public void testPersonalFrozenCountPersistedAndRestored() {
		ViewStateStore store = new MapViewStateStore();
		TableId id = new TableId("t-frozen-personal");

		newFrozenView(store, id, 1).setFrozenColumnCount(0);
		assertTrue(storesFrozenCount(store, id));
		assertEquals(0, newFrozenView(store, id, 1).frozenColumnCount());

		newFrozenView(store, id, 1).setFrozenColumnCount(2);
		assertEquals(2, newFrozenView(store, id, 1).frozenColumnCount());
	}

	/**
	 * Setting the frozen count back to the configured one removes it from the stored state.
	 */
	public void testFrozenCountBackToConfiguredIsNotStored() {
		ViewStateStore store = new MapViewStateStore();
		TableId id = new TableId("t-frozen-back");

		TableView<Person> view = newFrozenView(store, id, 1);
		view.setFrozenColumnCount(2);
		assertTrue(storesFrozenCount(store, id));

		view.setFrozenColumnCount(1);
		assertFalse(storesFrozenCount(store, id));
	}

	/**
	 * Resetting the arrangement drops the frozen count of the user.
	 */
	public void testResetDropsPersonalFrozenCount() {
		ViewStateStore store = new MapViewStateStore();
		TableId id = new TableId("t-frozen-reset");

		TableView<Person> view = newFrozenView(store, id, 1);
		view.setFrozenColumnCount(0);
		view.resetToDefaults();
		assertFalse(storesFrozenCount(store, id));
		assertEquals(1, view.frozenColumnCount());
	}

	/**
	 * A user without a frozen count of their own follows a configured count changed since the
	 * state was stored; a user with one keeps it.
	 */
	public void testChangedConfigurationReachesUsersWithoutPersonalCount() {
		ViewStateStore store = new MapViewStateStore();
		TableId plain = new TableId("t-frozen-config-plain");
		TableId personal = new TableId("t-frozen-config-personal");

		newFrozenView(store, plain, 0).sort(SortSpec.ascending("name"));
		newFrozenView(store, personal, 0).setFrozenColumnCount(2);

		assertEquals(1, newFrozenView(store, plain, 1).frozenColumnCount());
		assertEquals(2, newFrozenView(store, personal, 1).frozenColumnCount());
	}

	public void testFrozenAreaDoesNotEndBehindAnActionColumn() {
		List<Column<Person, ?>> columns = new java.util.ArrayList<>();
		columns.add(DefaultColumn.<Person, Person> builder("_detail", row -> row)
			.label(ResKey.text(""))
			.frozenEligible(false)
			.selectable(false)
			.build());
		columns.addAll(personColumns());
		TableView<Person> view = DefaultTableView.create(columns, new ListRowSource<>(people(), columns));

		view.setFrozenColumnCount(1);
		assertEquals("A column holding a button is carried along, it does not end the frozen area.",
			0, view.frozenColumnCount());

		view.setFrozenColumnCount(2);
		assertEquals(2, view.frozenColumnCount());
	}

	public void testListenerNotifiedOnSortAndFilter() {
		TableView<Person> view = newView();
		int[] columnsChanged = {0};
		int[] rowsChanged = {0};
		view.addListener(new TableViewListener() {
			@Override
			public void columnsChanged() {
				columnsChanged[0]++;
			}

			@Override
			public void rowsChanged(int from, int to) {
				rowsChanged[0]++;
			}
		});

		view.sort(SortSpec.ascending("name"));
		view.filter("name", new Contains("a"));

		assertTrue("columnsChanged fired", columnsChanged[0] >= 2);
		assertTrue("rowsChanged fired via row source", rowsChanged[0] >= 2);
	}

	public void testPersistsAndRestoresPersonalization() {
		ViewStateStore store = new MapViewStateStore();
		TableId id = new TableId("t1");

		TableView<Person> view1 = newView(store, id);
		view1.sort(SortSpec.ascending("name"));
		view1.resizeColumn("name", 222);
		view1.moveColumn("age", 0);
		view1.setFrozenColumnCount(1);

		// A fresh view over the same store restores the personalization and re-applies the sort.
		TableView<Person> view2 = newView(store, id);
		assertEquals(List.of("age", "name"), view2.columns().stream().map(ColumnView::name).toList());
		assertEquals(222, view2.columns().stream().filter(c -> c.name().equals("name")).findFirst().get().width());
		assertEquals(1, view2.state().getFrozenCount());
		assertEquals(List.of(new SortColumn("name", true)), view2.state().getSort());
		assertEquals("restored sort re-applied to rows", List.of("Bob", "Charlie", "alice"), names(view2));
	}

	/**
	 * Only the width of a resized column is stored, any other column follows its default width.
	 */
	public void testStoresWidthsOfResizedColumnsOnly() {
		ViewStateStore store = new MapViewStateStore();
		TableId id = new TableId("t-widths");

		TableView<Person> view = newView(store, id);
		view.sort(SortSpec.ascending("name"));
		assertEquals(Map.of(), store.load(id, FilterCodec.NONE).getWidths());

		view.resizeColumn("name", 222);
		assertEquals(Map.of("name", 222), store.load(id, FilterCodec.NONE).getWidths());

		view.resetToDefaults();
		assertEquals(Map.of(), store.load(id, FilterCodec.NONE).getWidths());
	}

	public void testRestoreDropsStaleAndAppendsNewColumns() {
		ViewStateStore store = new MapViewStateStore();
		TableId id = new TableId("t2");

		// Persist an order that references a removed column ("ghost") and omits "age".
		TableViewState stored = new TableViewState();
		stored.setColumnOrder(List.of("ghost", "name"));
		store.save(id, stored, com.top_logic.table.FilterCodec.NONE);

		TableView<Person> view = newView(store, id);
		// "ghost" dropped (no such column), "name" kept, "age" appended.
		assertEquals(List.of("name", "age"), view.columns().stream().map(ColumnView::name).toList());
	}

	public void testRestoreClampsFrozenCount() {
		ViewStateStore store = new MapViewStateStore();
		TableId id = new TableId("t3");

		TableViewState stored = new TableViewState();
		stored.setFrozenCount(9);
		stored.setFrozenCountPersonal(true);
		store.save(id, stored, com.top_logic.table.FilterCodec.NONE);

		TableView<Person> view = newView(store, id);
		assertEquals("frozen count clamped to the available column count", 2, view.state().getFrozenCount());
	}

	/** A view restores its state from a transient store without counting as personalized. */
	public void testTransientStoreHandsOverTheState() {
		TransientViewStateStore store = new TransientViewStateStore();
		TableId id = new TableId("t-transient");

		TableView<Person> replaced = newView(store, id);
		assertFalse(replaced.isPersonalized());
		replaced.setColumnOrder(List.of("age"));
		replaced.resizeColumn("age", 123);
		replaced.sort(new SortSpec(List.of(new SortColumn("age", false))));

		TableView<Person> view = newView(store, id);
		assertFalse(view.isPersonalized());
		assertEquals(List.of("age"), columnNames(view));
		assertEquals(123, width(view, "age"));
		assertEquals(replaced.state().getSort(), view.state().getSort());
		assertEquals(names(replaced), names(view));

		assertEquals("A state belongs to its table.", List.of("name", "age"),
			columnNames(newView(store, new TableId("t-other"))));
		assertTrue(newView(new MapViewStateStore(), id).isPersonalized());
	}

	public void testNoStoreLeavesDefaults() {
		// The non-persisting view keeps declaration order and zero frozen columns.
		TableView<Person> view = newView();
		assertEquals(List.of("name", "age"), view.columns().stream().map(ColumnView::name).toList());
		assertEquals(0, view.state().getFrozenCount());
	}

	public void testStateReflectsCommands() {
		TableView<Person> view = newView();
		view.sort(SortSpec.ascending("name"));
		view.setFrozenColumnCount(1);
		assertEquals(1, view.state().getSort().size());
		assertEquals("name", view.state().getSort().get(0).column());
		assertEquals(1, view.state().getFrozenCount());
		assertTrue(view.columns().get(0).frozen());
		assertFalse(view.columns().get(1).frozen());
	}


	// ---- reset to defaults ----

	/**
	 * A table declared with an action column pinned to the end (listed first), a column hidden by
	 * default that it is grouped by, a sort and one frozen column.
	 */
	private TableView<Person> newDeclaredView(ViewStateStore store, TableId id) {
		List<Column<Person, ?>> columns = new ArrayList<>();
		columns.add(DefaultColumn.<Person, Person> builder("_delete", row -> row)
			.label(ResKey.text(""))
			.pinnedEnd(true)
			.build());
		columns.add(DefaultColumn.<Person, String> builder("name", Person::name)
			.sort(() -> Comparator.naturalOrder())
			.filter(TextColumnFilter.forStrings())
			.width(200)
			.build());
		columns.add(DefaultColumn.<Person, Integer> builder("age", Person::age)
			.sort(() -> Comparator.naturalOrder())
			.width(100)
			.build());
		columns.add(DefaultColumn.<Person, String> builder("initial", p -> p.name().substring(0, 1).toUpperCase())
			.sort(() -> Comparator.naturalOrder())
			.build());
		TableViewState initial = DefaultTableView.initialState(columns, SortSpec.ascending("name"), List.of("initial"));
		initial.setFrozenCount(1);
		initial.setGrouping(new GroupSpec(List.of("initial")));
		return new DefaultTableView<>(columns, new ListRowSource<>(people(), columns), initial, store, id,
			List.of("initial"));
	}

	private static List<String> columnNames(TableView<?> view) {
		return view.columns().stream().map(ColumnView::name).toList();
	}

	private static int width(TableView<?> view, String column) {
		return view.columns().stream().filter(c -> c.name().equals(column)).findFirst().get().width();
	}

	/** The values of the group headers, in display order. */
	private static List<Object> groupValues(TableView<Person> view) {
		return view.rows(0, view.rowCount()).stream()
			.filter(row -> row.kind() == RowKind.GROUP_HEADER)
			.map(row -> row.group().key().values().get(0))
			.toList();
	}

	/** The names of the displayed data rows, in display order. */
	private static List<String> dataNames(TableView<Person> view) {
		return view.rows(0, view.rowCount()).stream()
			.filter(row -> row.kind() == RowKind.DATA)
			.map(row -> row.data().name())
			.toList();
	}

	/** Checks that the given view shows the arrangement {@link #newDeclaredView} declares. */
	private static void assertDeclaredArrangement(TableView<Person> view) {
		assertEquals("The pinned column trails the declared order.", List.of("name", "age", "_delete"),
			columnNames(view));
		assertEquals(Set.of("initial"), view.state().getHiddenColumns());
		assertEquals(200, width(view, "name"));
		assertEquals(100, width(view, "age"));
		assertEquals(1, view.frozenColumnCount());
		assertEquals(List.of(new SortColumn("name", true)), view.state().getSort());
		assertEquals(new GroupSpec(List.of("initial")), view.state().getGrouping());
	}

	public void testResetRestoresTheDeclaredArrangement() {
		MapViewStateStore store = new MapViewStateStore();
		TableId id = new TableId("t-reset");
		TableView<Person> view = newDeclaredView(store, id);
		assertDeclaredArrangement(view);

		view.group(new GroupSpec(List.of("age")));
		view.sort(new SortSpec(List.of(new SortColumn("age", false))));
		view.setColumnOrder(List.of("initial", "age"));
		view.moveColumn("age", 0);
		view.resizeColumn("age", 333);
		view.setFrozenColumnCount(2);
		view.filter("name", TextFilterState.contains("li"));
		assertEquals(List.of("age", "initial", "_delete"), columnNames(view));
		assertEquals(List.of(30, 25), groupValues(view));

		int[] columnsChanged = { 0 };
		view.addListener(new TableViewListener() {
			@Override
			public void columnsChanged() {
				columnsChanged[0]++;
			}
		});
		view.resetToDefaults();

		assertDeclaredArrangement(view);
		assertEquals(1, columnsChanged[0]);
		assertEquals("The filter is no part of the arrangement.",
			Map.of("name", TextFilterState.contains("li")), view.state().getFilters());
		assertEquals("The declared grouping and sort are applied to the rows.", List.of("A", "C"),
			groupValues(view));
		assertEquals(List.of("alice", "Charlie"), dataNames(view));

		TableViewState persisted = store.load(id, FilterCodec.NONE);
		assertEquals(view.state().getColumnOrder(), persisted.getColumnOrder());
		assertEquals(view.state().getHiddenColumns(), persisted.getHiddenColumns());
		assertEquals(view.state().getWidths(), persisted.getWidths());
		assertFalse("The declared frozen count is no choice of the user and not stored.",
			persisted.isFrozenCountPersonal());
		assertEquals(view.state().getSort(), persisted.getSort());
		assertEquals(view.state().getGrouping(), persisted.getGrouping());

		// The next visit starts from the reset arrangement, with the filter still in effect.
		TableView<Person> restored = newDeclaredView(store, id);
		assertDeclaredArrangement(restored);
		assertEquals(List.of("alice", "Charlie"), dataNames(restored));
	}

	public void testResetRemovesTheUsersGroupingFromAnUngroupedTable() {
		TableView<Person> view = newView();
		view.group(new GroupSpec(List.of("age")));
		assertEquals(3, groupValues(view).size());

		view.resetToDefaults();
		assertEquals(GroupSpec.NONE, view.state().getGrouping());
		assertEquals("A table declared without grouping displays no group headers.", List.of(),
			groupValues(view));
		assertEquals(List.of("Charlie", "alice", "Bob"), names(view));
	}

	/**
	 * Tests that an initial grouping and sort naming a column the table does not have - one withheld
	 * from the user, for instance - take no effect, while the known sort column does, and that a
	 * reset does not bring the unknown column back.
	 */
	public void testInitialGroupingAndSortByUnknownColumnHaveNoEffect() {
		List<Column<Person, ?>> columns = personColumns();
		TableViewState initial = DefaultTableView.initialState(columns,
			new SortSpec(List.of(new SortColumn("missing", true), new SortColumn("age", false))), List.of());
		initial.setGrouping(new GroupSpec(List.of("missing")));
		TableView<Person> view = new DefaultTableView<>(columns, new ListRowSource<>(people(), columns), initial);

		assertEquals(GroupSpec.NONE, view.state().getGrouping());
		assertEquals(List.of(new SortColumn("age", false)), view.state().getSort());
		assertEquals("The table is not grouped.", List.of(), groupValues(view));
		assertEquals("The known sort column orders the rows.", List.of("Bob", "Charlie", "alice"), names(view));

		view.group(new GroupSpec(List.of("age")));
		view.sort(SortSpec.ascending("name"));
		view.resetToDefaults();
		assertEquals(GroupSpec.NONE, view.state().getGrouping());
		assertEquals(List.of(new SortColumn("age", false)), view.state().getSort());
		assertEquals(List.of(), groupValues(view));
		assertEquals(List.of("Bob", "Charlie", "alice"), names(view));
	}

	/**
	 * The person columns and a column "code" the rows can be grouped by only where it is given as
	 * groupable.
	 */
	private List<Column<Person, ?>> columnsWithCode(boolean codeGroupable) {
		List<Column<Person, ?>> columns = new ArrayList<>(personColumns());
		columns.add(DefaultColumn.<Person, String> builder("code", person -> "shared")
			.groupable(codeGroupable)
			.build());
		return columns;
	}

	/**
	 * Tests that a column that is not groupable is offered as such and that a grouping naming it
	 * leaves the table as it is, while an ordinary column still groups.
	 */
	public void testNotGroupableColumn() {
		List<Column<Person, ?>> columns = columnsWithCode(false);
		TableView<Person> view = DefaultTableView.create(columns, new ListRowSource<>(people(), columns));

		Map<String, Boolean> groupable = new java.util.HashMap<>();
		for (ColumnOption option : view.columnOptions()) {
			groupable.put(option.name(), Boolean.valueOf(option.groupable()));
		}
		assertEquals(Map.of("name", Boolean.TRUE, "age", Boolean.TRUE, "code", Boolean.FALSE), groupable);

		view.group(new GroupSpec(List.of("code")));
		assertEquals(GroupSpec.NONE, view.state().getGrouping());
		assertEquals(List.of(), groupValues(view));

		view.group(new GroupSpec(List.of("age")));
		assertEquals(List.of(25, 30, 40), groupValues(view));

		view.group(new GroupSpec(List.of("age", "code")));
		assertEquals("The grouping naming the column is ignored as a whole.", new GroupSpec(List.of("age")),
			view.state().getGrouping());
		assertEquals(List.of(25, 30, 40), groupValues(view));
	}

	/**
	 * Tests that a grouping by a column that is not groupable takes no effect where it comes from
	 * the configuration or from the user's stored settings.
	 */
	public void testInitialAndStoredGroupingByNotGroupableColumnIgnored() {
		List<Column<Person, ?>> columns = columnsWithCode(false);
		TableViewState initial = DefaultTableView.initialState(columns, SortSpec.NONE, List.of());
		initial.setGrouping(new GroupSpec(List.of("code")));
		TableView<Person> configured =
			new DefaultTableView<>(columns, new ListRowSource<>(people(), columns), initial);
		assertEquals(GroupSpec.NONE, configured.state().getGrouping());
		assertEquals(List.of(), groupValues(configured));

		ViewStateStore store = new MapViewStateStore();
		TableId id = new TableId("t-not-groupable");
		List<Column<Person, ?>> groupableColumns = columnsWithCode(true);
		TableView<Person> before =
			DefaultTableView.create(groupableColumns, new ListRowSource<>(people(), groupableColumns), store, id);
		before.group(new GroupSpec(List.of("code")));
		assertEquals(List.of("shared"), groupValues(before));

		TableView<Person> restored = DefaultTableView.create(columns, new ListRowSource<>(people(), columns), store, id);
		assertEquals(GroupSpec.NONE, restored.state().getGrouping());
		assertEquals(List.of(), groupValues(restored));
	}

	/**
	 * Tests that an initial grouping by a known column groups the table.
	 */
	public void testInitialGroupingByKnownColumnTakesEffect() {
		List<Column<Person, ?>> columns = personColumns();
		TableViewState initial = DefaultTableView.initialState(columns, SortSpec.NONE, List.of());
		initial.setGrouping(new GroupSpec(List.of("age")));
		TableView<Person> view = new DefaultTableView<>(columns, new ListRowSource<>(people(), columns), initial);

		assertEquals(new GroupSpec(List.of("age")), view.state().getGrouping());
		assertEquals(List.of(25, 30, 40), groupValues(view));
	}

	/**
	 * Tests that grouping or sorting by a column the table does not have is rejected and leaves the
	 * table as it was.
	 */
	public void testGroupAndSortByUnknownColumnAreRejected() {
		TableView<Person> view = newView();
		view.group(new GroupSpec(List.of("age")));
		view.sort(SortSpec.ascending("name"));
		List<Object> groups = groupValues(view);
		List<String> rows = dataNames(view);

		try {
			view.group(new GroupSpec(List.of("missing")));
			fail("A grouping by an unknown column must be rejected.");
		} catch (IllegalArgumentException ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains("missing"));
		}
		try {
			view.sort(new SortSpec(List.of(new SortColumn("age", false), new SortColumn("missing", true))));
			fail("An order by an unknown column must be rejected.");
		} catch (IllegalArgumentException ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains("missing"));
		}

		assertEquals(new GroupSpec(List.of("age")), view.state().getGrouping());
		assertEquals(List.of(new SortColumn("name", true)), view.state().getSort());
		assertEquals(groups, groupValues(view));
		assertEquals(rows, dataNames(view));
	}

	// ---- named filters ----

	/** Identifier of the declared filter selecting the rows older than 26. */
	private static final String OLDER = "older";

	/** Identifier of the declared filter searching for "li". */
	private static final String HOLDS_LI = "holdsLi";

	/** An in-memory {@link NamedFilterStore} routing through the JSON codec, like the real store. */
	private static final class MapNamedFilterStore implements NamedFilterStore {
		private final Map<String, Object> _data = new java.util.HashMap<>();

		@Override
		public List<NamedFilter> load(TableId id, FilterCodec codec) {
			return NamedFilterCodec.read(_data.get(id.value()), codec);
		}

		@Override
		public void save(TableId id, List<NamedFilter> filters, FilterCodec codec) {
			_data.put(id.value(), NamedFilterCodec.toJson(filters, codec));
		}
	}

	/** Columns with filters that serialize, so a saved named filter can round-trip. */
	private List<Column<Person, ?>> filterableColumns() {
		Column<Person, String> name = DefaultColumn.<Person, String> builder("name", Person::name)
			.filter(TextColumnFilter.forStrings())
			.build();
		Column<Person, Integer> age = DefaultColumn.<Person, Integer> builder("age", Person::age)
			.filter(ComparableColumnFilter.integers())
			.build();
		return List.of(name, age);
	}

	private List<NamedFilter> declaredFilters() {
		return List.of(
			NamedFilter.declared(OLDER, ResKey.text("Older than 26"),
				Map.of("age", RangeFilterState.between(Integer.valueOf(26), Integer.valueOf(50))), null),
			NamedFilter.declared(HOLDS_LI, ResKey.text("Holds li"), Map.of(), TextFilterState.contains("li")));
	}

	private TableView<Person> newFilterBarView(NamedFilterStore filterStore, TableId id) {
		return newFilterBarView(filterableColumns(), filterStore, id);
	}

	private TableView<Person> newFilterBarView(List<Column<Person, ?>> columns, NamedFilterStore filterStore,
			TableId id) {
		return DefaultTableView.create(columns, new ListRowSource<>(people(), columns), null, id, SortSpec.NONE,
			List.of(), declaredFilters(), filterStore);
	}

	private static List<String> ids(List<NamedFilter> filters) {
		return filters.stream().map(NamedFilter::id).toList();
	}

	public void testDeclaredFiltersAreOffered() {
		TableView<Person> view = newFilterBarView(null, null);
		assertEquals(List.of(OLDER, HOLDS_LI), ids(view.namedFilters()));
		assertEquals(NamedFilter.Origin.DECLARED, view.namedFilters().get(0).origin());
		assertNull("An unfiltered table is filtered by none of them.", view.activeNamedFilter());
	}

	public void testApplyDeclaredFilter() {
		TableView<Person> view = newFilterBarView(null, null);
		view.applyNamedFilter(OLDER);
		assertEquals(List.of("Charlie", "Bob"), names(view));
		assertEquals(OLDER, view.activeNamedFilter().id());

		// A named filter holding only a search term.
		view.applyNamedFilter(HOLDS_LI);
		assertEquals(List.of("Charlie", "alice"), names(view));
		assertEquals(HOLDS_LI, view.activeNamedFilter().id());
	}

	public void testApplyNamedFilterReplacesPreviousCriteria() {
		TableView<Person> view = newFilterBarView(null, null);
		view.filter("name", TextFilterState.contains("li"));
		view.search(TextFilterState.contains("3"));
		assertEquals(List.of("Charlie"), names(view));

		view.applyNamedFilter(OLDER);
		assertEquals("A chip means exactly what it says, it does not narrow what was set before.",
			List.of("Charlie", "Bob"), names(view));
		assertEquals(Map.of("age", RangeFilterState.between(Integer.valueOf(26), Integer.valueOf(50))),
			view.state().getFilters());
		assertNull("The search term of the named filter replaces the one that was entered.",
			view.state().getSearch());

		// The other way round: the column filter of the previously applied one is cleared.
		view.applyNamedFilter(HOLDS_LI);
		assertTrue(view.state().getFilters().isEmpty());
		assertEquals(List.of("Charlie", "alice"), names(view));
	}

	public void testApplyNamedFilterDropsCriteriaOfMissingColumn() {
		List<Column<Person, ?>> columns = filterableColumns();
		TableView<Person> view = DefaultTableView.create(columns, new ListRowSource<>(people(), columns), null, null,
			SortSpec.NONE, List.of(),
			List.of(NamedFilter.declared("ghost", ResKey.text("Ghost"),
				Map.of("ghost", TextFilterState.contains("x")), null)),
			null);
		view.applyNamedFilter("ghost");
		assertEquals("A criterion for a column this table does not have is dropped.", 3, view.rowCount());
	}

	public void testApplyUnknownNamedFilterLeavesTheTableAsItIs() {
		TableView<Person> view = newFilterBarView(null, null);
		view.filter("name", TextFilterState.contains("li"));
		view.applyNamedFilter("missing");
		assertEquals(List.of("Charlie", "alice"), names(view));
	}

	/**
	 * Tests that {@link TableView#matchCount(NamedFilter)} counts the rows the named filter selects
	 * on its own: the column filters and the search the table is filtered by do not change the
	 * count, and counting changes neither the displayed rows nor the active named filter.
	 */
	public void testMatchCountOfANamedFilterIgnoresTheLiveCriteria() {
		TableView<Person> view = newFilterBarView(null, null);
		NamedFilter older = view.namedFilters().get(0);
		assertEquals("Charlie (30) and Bob (40) are older than 26.", 2, view.matchCount(older));

		view.filter("name", TextFilterState.contains("li"));
		view.search(TextFilterState.contains("3"));
		assertEquals(List.of("Charlie"), names(view));
		assertEquals("The live column filter and search are replaced, not narrowed.", 2, view.matchCount(older));

		view.applyNamedFilter(HOLDS_LI);
		assertEquals(List.of("Charlie", "alice"), names(view));
		assertEquals("The active named filter does not narrow the count of another one.", 2,
			view.matchCount(older));

		assertEquals("Counting does not apply the filter.", List.of("Charlie", "alice"), names(view));
		assertEquals(HOLDS_LI, view.activeNamedFilter().id());
		assertTrue(view.state().getFilters().isEmpty());
		assertEquals(TextFilterState.contains("li"), view.state().getSearch());
	}

	/**
	 * Tests that a named filter with a search term of its own is counted with that term, in place of
	 * the term the table is searched for.
	 */
	public void testMatchCountOfANamedFilterCountsItsOwnSearch() {
		TableView<Person> view = newFilterBarView(null, null);
		NamedFilter holdsLi = view.namedFilters().get(1);
		view.applyNamedFilter(OLDER);
		view.search(TextFilterState.contains("Bob"));
		assertEquals(List.of("Bob"), names(view));

		assertEquals("Charlie and alice hold 'li', although neither is displayed.", 2, view.matchCount(holdsLi));
		assertEquals(List.of("Bob"), names(view));

		view.applyNamedFilter(HOLDS_LI);
		assertEquals("The count is what applying the filter shows.", view.rowCount(), view.matchCount(holdsLi));
	}

	/**
	 * Tests that a criterion for a column the table does not have, or does not filter by, is left
	 * out of the count as {@link TableView#applyNamedFilter(String)} drops it.
	 */
	public void testMatchCountOfANamedFilterIgnoresCriteriaOfMissingColumns() {
		List<Column<Person, ?>> columns = personColumns();
		NamedFilter ghost = NamedFilter.declared("ghost", ResKey.text("Ghost"),
			Map.of("ghost", new Contains("x"),
				"age", RangeFilterState.between(Integer.valueOf(39), Integer.valueOf(50)),
				"name", new Contains("li")),
			null);
		TableView<Person> view = DefaultTableView.create(columns, new ListRowSource<>(people(), columns), null, null,
			SortSpec.NONE, List.of(), List.of(ghost), null);

		assertEquals("Only the criterion on the filterable name counts: Charlie and alice.", 2,
			view.matchCount(ghost));
		assertEquals(3, view.rowCount());

		view.applyNamedFilter("ghost");
		assertEquals("The count is what applying the filter shows.", 2, view.rowCount());
	}

	/**
	 * Tests that the presentation of a {@link NamedFilter} - its {@link NamedFilter#cssClass() CSS
	 * class} and whether it is {@link NamedFilter#counted() counted} - takes no part in telling
	 * whether it is the active one.
	 */
	public void testPresentationTakesNoPartInMatching() {
		Map<String, FilterState> criteria =
			Map.of("age", RangeFilterState.between(Integer.valueOf(26), Integer.valueOf(50)));
		NamedFilter plain = NamedFilter.declared(OLDER, ResKey.text("Older"), criteria, null);
		assertNull(plain.cssClass());
		assertFalse(plain.counted());

		NamedFilter styled = NamedFilter.declared(OLDER, ResKey.text("Older"), criteria, null, "tl-warn", true);
		assertEquals("tl-warn", styled.cssClass());
		assertTrue(styled.counted());
		assertTrue(styled.matches(criteria, null));
		assertTrue(styled.matches(criteria, TextFilterState.contains("li")));
	}

	public void testActiveNamedFilterEndsWithAnEdit() {
		TableView<Person> view = newFilterBarView(null, null);
		view.applyNamedFilter(OLDER);
		assertEquals(OLDER, view.activeNamedFilter().id());

		view.filter("name", TextFilterState.contains("li"));
		assertNull("Editing a column filter leaves no named filter active.", view.activeNamedFilter());

		view.filter("name", null);
		assertEquals("Undoing the edit brings the named filter back.", OLDER, view.activeNamedFilter().id());
	}

	/**
	 * Tests that a text searched for on top of a named filter that names no term of its own narrows
	 * the rows that filter selects, and leaves it the active one.
	 */
	public void testSearchNarrowsWithinTheActiveNamedFilter() {
		TableView<Person> view = newFilterBarView(null, null);
		view.applyNamedFilter(OLDER);
		assertEquals(List.of("Charlie", "Bob"), names(view));

		view.search(TextFilterState.contains("li"));

		assertEquals("The filter says nothing about the search, so the search does not end it.",
			OLDER, view.activeNamedFilter().id());
		assertEquals("The search narrows the rows the filter selects.", List.of("Charlie"), names(view));

		view.filter("name", TextFilterState.contains("Bob"));
		assertNull("A criterion the filter is made of does end the match.", view.activeNamedFilter());
	}

	/**
	 * Tests that a filter the user saved while searching carries that term, so it is the active one
	 * only while exactly that text is searched for.
	 */
	public void testSavedFilterMatchesOnlyWithItsOwnTerm() {
		TableView<Person> view = newFilterBarView(new MapNamedFilterStore(), new TableId("t-saved-term"));
		view.filter("name", TextFilterState.contains("li"));
		view.search(TextFilterState.contains("3"));
		NamedFilter saved = view.saveNamedFilter("Mine");
		assertEquals(saved.id(), view.activeNamedFilter().id());

		view.search(TextFilterState.contains("li"));
		assertNull("The term is one of the things the filter was saved as.", view.activeNamedFilter());

		view.search(TextFilterState.contains("3"));
		assertEquals("Searching for the saved term again brings the filter back.",
			saved.id(), view.activeNamedFilter().id());
	}

	/**
	 * Tests that a named filter without any criterion - the "all rows" chip - is the active one
	 * exactly while no column is filtered, whether or not the user is searching.
	 */
	public void testFilterWithoutCriteriaMatchesWhileSearching() {
		List<Column<Person, ?>> columns = filterableColumns();
		TableView<Person> view = DefaultTableView.create(columns, new ListRowSource<>(people(), columns), null,
			null, SortSpec.NONE, List.of(),
			List.of(NamedFilter.declared("all", ResKey.text("All rows"), Map.of(), null)), null);
		assertEquals("all", view.activeNamedFilter().id());

		view.search(TextFilterState.contains("li"));

		assertEquals("A filter by nothing goes on being active while the user searches.",
			"all", view.activeNamedFilter().id());
		assertEquals(List.of("Charlie", "alice"), names(view));

		view.filter("age", RangeFilterState.between(Integer.valueOf(26), Integer.valueOf(50)));
		assertNull("A column filter is a criterion the filter by nothing does not carry.",
			view.activeNamedFilter());
	}

	/**
	 * A {@link DefaultTableView} offering the declared filters, over the columns whose filters
	 * serialize.
	 */
	private DefaultTableView<Person> newDeclaredFilterView() {
		List<Column<Person, ?>> columns = filterableColumns();
		return DefaultTableView.create(columns, new ListRowSource<>(people(), columns), null, null, SortSpec.NONE,
			List.of(), declaredFilters(), null);
	}

	/** The declared filter selecting the rows older than 39, under the {@link #OLDER} identifier. */
	private static NamedFilter olderThan39() {
		return NamedFilter.declared(OLDER, ResKey.text("Older than 39"),
			Map.of("age", RangeFilterState.between(Integer.valueOf(39), Integer.valueOf(50))), null);
	}

	public void testSetDeclaredFiltersReplacesTheOffer() {
		DefaultTableView<Person> view = newDeclaredFilterView();
		int[] columnsChanged = {0};
		view.addListener(new TableViewListener() {
			@Override
			public void columnsChanged() {
				columnsChanged[0]++;
			}
		});

		view.setDeclaredFilters(List.of(olderThan39()));

		assertEquals(List.of(OLDER), ids(view.namedFilters()));
		assertEquals(ResKey.text("Older than 39"), view.namedFilters().get(0).label());
		assertTrue("The view is told that the offer changed.", columnsChanged[0] >= 1);
	}

	public void testSetDeclaredFiltersReappliesTheActiveOne() {
		DefaultTableView<Person> view = newDeclaredFilterView();
		view.applyNamedFilter(OLDER);
		assertEquals(List.of("Charlie", "Bob"), names(view));

		view.setDeclaredFilters(List.of(olderThan39()));

		assertEquals("The chip the user applied filters by what it now means.", List.of("Bob"), names(view));
		assertEquals(OLDER, view.activeNamedFilter().id());
	}

	public void testSetDeclaredFiltersKeepsTheCriteriaOfAFilterNoLongerOffered() {
		DefaultTableView<Person> view = newDeclaredFilterView();
		view.applyNamedFilter(OLDER);

		view.setDeclaredFilters(List.of());

		assertEquals("The table goes on filtering by the criteria it applied.", List.of("Charlie", "Bob"),
			names(view));
		assertNull("None of the offered filters is active - there are none.", view.activeNamedFilter());
	}

	public void testSetDeclaredFiltersLeavesTheSavedOnesAlone() {
		DefaultTableView<Person> view = DefaultTableView.create(filterableColumns(),
			new ListRowSource<>(people(), filterableColumns()), null, new TableId("t1"), SortSpec.NONE, List.of(),
			declaredFilters(), new MapNamedFilterStore());
		view.filter("name", TextFilterState.contains("li"));
		NamedFilter saved = view.saveNamedFilter("Mine");

		view.setDeclaredFilters(List.of(olderThan39()));

		assertEquals(List.of(OLDER, saved.id()), ids(view.namedFilters()));
	}

	public void testActiveNamedFilterDetectedForHandSetCriteria() {
		TableView<Person> view = newFilterBarView(null, null);
		view.filter("age", RangeFilterState.between(Integer.valueOf(26), Integer.valueOf(50)));
		assertEquals("A named filter is active because its criteria are, not because it was clicked.",
			OLDER, view.activeNamedFilter().id());

		view.filter("age", null);
		view.search(TextFilterState.contains("li"));
		assertEquals(HOLDS_LI, view.activeNamedFilter().id());
	}

	/**
	 * Tests that a filter the user saved while searching within a preset is the active one, although
	 * the preset - which says nothing about the search - is offered first and matches as well.
	 */
	public void testFilterNamingTheSearchedTermWinsOverTheSearchAgnosticOne() {
		TableView<Person> view = newFilterBarView(new MapNamedFilterStore(), new TableId("t-more-specific"));
		view.applyNamedFilter(OLDER);
		view.search(TextFilterState.contains("li"));
		assertEquals(List.of("Charlie"), names(view));

		NamedFilter saved = view.saveNamedFilter("Mine");

		assertEquals("The filter naming the searched term describes the rows completely.",
			saved.id(), view.activeNamedFilter().id());

		view.search(TextFilterState.contains("3"));
		assertEquals("The saved filter no longer matches, the preset behind it still does.",
			OLDER, view.activeNamedFilter().id());

		view.search(TextFilterState.contains("li"));
		assertEquals("Searching for the saved term again makes the saved filter the active one.",
			saved.id(), view.activeNamedFilter().id());
	}

	/**
	 * Tests that the offered order still decides between matches that are equally specific: a
	 * declared filter wins over a saved one carrying the same criteria and no term either.
	 */
	public void testDeclaredFilterWinsOverASavedOneWithTheSameCriteria() {
		TableView<Person> view = newFilterBarView(new MapNamedFilterStore(), new TableId("t-same-criteria"));
		view.applyNamedFilter(OLDER);

		view.saveNamedFilter("Mine");

		assertEquals("Neither of the two names a term, so the offered order decides.",
			OLDER, view.activeNamedFilter().id());
	}

	public void testSaveCapturesFiltersAndSearch() {
		MapNamedFilterStore store = new MapNamedFilterStore();
		TableId id = new TableId("t-named-save");

		TableView<Person> view = newFilterBarView(store, id);
		view.filter("name", TextFilterState.contains("li"));
		view.search(TextFilterState.contains("3"));
		assertEquals(List.of("Charlie"), names(view));

		NamedFilter saved = view.saveNamedFilter("Mine");
		assertEquals(NamedFilter.Origin.SAVED, saved.origin());
		assertEquals(Map.of("name", TextFilterState.contains("li")), saved.filters());
		assertEquals(TextFilterState.contains("3"), saved.search());
		assertEquals("The filter just saved is the active one.", saved.id(), view.activeNamedFilter().id());
		assertEquals(List.of(OLDER, HOLDS_LI, saved.id()), ids(view.namedFilters()));
	}

	public void testSavedFilterRoundTripsThroughTheStore() {
		MapNamedFilterStore store = new MapNamedFilterStore();
		TableId id = new TableId("t-named-roundtrip");

		TableView<Person> view = newFilterBarView(store, id);
		view.filter("name", TextFilterState.contains("li"));
		view.search(TextFilterState.contains("3"));
		NamedFilter saved = view.saveNamedFilter("Mine");

		// A fresh view over the same store offers the saved filter and applies it as it was saved.
		TableView<Person> fresh = newFilterBarView(store, id);
		assertEquals(List.of(OLDER, HOLDS_LI, saved.id()), ids(fresh.namedFilters()));
		assertNull("The fresh table is unfiltered, so nothing is active yet.", fresh.activeNamedFilter());

		fresh.applyNamedFilter(saved.id());
		assertEquals(List.of("Charlie"), names(fresh));
		assertEquals(saved, fresh.activeNamedFilter());
	}

	public void testSaveUnderAnExistingNameReplacesItsCriteria() {
		MapNamedFilterStore store = new MapNamedFilterStore();
		TableId id = new TableId("t-named-replace");

		TableView<Person> view = newFilterBarView(store, id);
		view.filter("name", TextFilterState.contains("li"));
		NamedFilter first = view.saveNamedFilter("Mine");

		view.filter("name", TextFilterState.contains("Bob"));
		NamedFilter second = view.saveNamedFilter("Mine");
		assertEquals("The name identifies the saved filter, so it keeps its identifier.",
			first.id(), second.id());
		assertEquals(List.of(OLDER, HOLDS_LI, first.id()), ids(view.namedFilters()));
		assertEquals(Map.of("name", TextFilterState.contains("Bob")), second.filters());
	}

	public void testDeleteSavedFilter() {
		MapNamedFilterStore store = new MapNamedFilterStore();
		TableId id = new TableId("t-named-delete");

		TableView<Person> view = newFilterBarView(store, id);
		view.filter("name", TextFilterState.contains("li"));
		NamedFilter saved = view.saveNamedFilter("Mine");

		view.deleteNamedFilter(saved.id());
		assertEquals(List.of(OLDER, HOLDS_LI), ids(view.namedFilters()));
		assertEquals("Deleting it outlives the session, too.", List.of(OLDER, HOLDS_LI),
			ids(newFilterBarView(store, id).namedFilters()));
	}

	public void testDeclaredFilterCannotBeDeleted() {
		MapNamedFilterStore store = new MapNamedFilterStore();
		TableId id = new TableId("t-named-declared");

		TableView<Person> view = newFilterBarView(store, id);
		view.deleteNamedFilter(OLDER);
		assertEquals("A declared filter is part of the table definition.", List.of(OLDER, HOLDS_LI),
			ids(view.namedFilters()));
	}

	public void testSavedFilterOfALostColumnIsSkipped() {
		MapNamedFilterStore store = new MapNamedFilterStore();
		TableId id = new TableId("t-named-lost");

		TableView<Person> view = newFilterBarView(store, id);
		view.filter("age", RangeFilterState.between(Integer.valueOf(26), Integer.valueOf(50)));
		NamedFilter saved = view.saveNamedFilter("Older");
		assertNotNull(saved);

		// A table that has lost the column the saved filter names.
		List<Column<Person, ?>> reduced = List.of(DefaultColumn.<Person, String> builder("name", Person::name)
			.filter(TextColumnFilter.forStrings())
			.build());
		TableView<Person> other = newFilterBarView(reduced, store, id);
		assertEquals("A saved filter naming a column that is gone is skipped, not fatal.",
			List.of(OLDER, HOLDS_LI), ids(other.namedFilters()));
	}

	public void testMalformedSavedFilterIsSkipped() {
		MapNamedFilterStore store = new MapNamedFilterStore();
		TableId id = new TableId("t-named-malformed");
		store._data.put(id.value(), List.of("no filter at all", Map.of("id", "incomplete")));

		assertEquals("A stored entry that does not parse is skipped, not fatal.", List.of(OLDER, HOLDS_LI),
			ids(newFilterBarView(store, id).namedFilters()));
	}

	public void testWithoutFilterStoreOnlyDeclaredFiltersAreOffered() {
		TableView<Person> view = newFilterBarView(null, null);
		view.filter("name", TextFilterState.contains("li"));
		assertNull("Saving needs a store to save into.", view.saveNamedFilter("Mine"));
		assertEquals(List.of(OLDER, HOLDS_LI), ids(view.namedFilters()));

		view.applyNamedFilter(OLDER);
		assertEquals("The declared filters work without a store.", List.of("Charlie", "Bob"), names(view));
	}

	// ---- initially active named filter ----

	/**
	 * Creates a view offering the {@link #declaredFilters() declared filters} and starting out
	 * filtered by the named filter with the given identifier.
	 */
	private TableView<Person> newPresetView(ViewStateStore store, NamedFilterStore filterStore, TableId id,
			String initialFilter) {
		List<Column<Person, ?>> columns = filterableColumns();
		return DefaultTableView.create(columns, new ListRowSource<>(people(), columns), store, id, SortSpec.NONE,
			List.of(), declaredFilters(), filterStore, initialFilter);
	}

	public void testInitialFilterAppliedWithoutPersonalization() {
		TableView<Person> view = newPresetView(new MapViewStateStore(), null, new TableId("t-preset"), OLDER);
		assertEquals(OLDER, view.activeNamedFilter().id());
		assertEquals(List.of("Charlie", "Bob"), names(view));

		// A table that persists nothing at all has no personalization either.
		TableView<Person> transientView = newPresetView(null, null, null, OLDER);
		assertEquals(OLDER, transientView.activeNamedFilter().id());
		assertEquals(List.of("Charlie", "Bob"), names(transientView));
	}

	public void testInitialFilterMayNameASavedFilter() {
		MapNamedFilterStore filterStore = new MapNamedFilterStore();
		TableId id = new TableId("t-preset-saved");

		TableView<Person> view = newFilterBarView(filterStore, id);
		view.filter("name", TextFilterState.contains("li"));
		NamedFilter saved = view.saveNamedFilter("Mine");

		TableView<Person> other = newPresetView(null, filterStore, id, saved.id());
		assertEquals("The filters the user saved are offered before the initial one is looked up.",
			saved.id(), other.activeNamedFilter().id());
		assertEquals(List.of("Charlie", "alice"), names(other));
	}

	public void testInitialFilterYieldsToPersonalization() {
		MapViewStateStore store = new MapViewStateStore();
		TableId id = new TableId("t-preset-chosen");

		TableView<Person> first = newPresetView(store, null, id, OLDER);
		first.applyNamedFilter(HOLDS_LI);

		TableView<Person> second = newPresetView(store, null, id, OLDER);
		assertEquals("The filter the user chose wins over the initial one.", HOLDS_LI,
			second.activeNamedFilter().id());
		assertEquals(List.of("Charlie", "alice"), names(second));
	}

	public void testInitialFilterYieldsToAClearedFilter() {
		MapViewStateStore store = new MapViewStateStore();
		TableId id = new TableId("t-preset-cleared");

		TableView<Person> first = newPresetView(store, null, id, OLDER);
		assertEquals(List.of("Charlie", "Bob"), names(first));
		// The user clears the criteria the table started with.
		first.filter("age", null);
		assertEquals(3, first.rowCount());

		TableView<Person> second = newPresetView(store, null, id, OLDER);
		assertNull("A user who cleared the filter must not get the initial one back.",
			second.activeNamedFilter());
		assertEquals(3, second.rowCount());
	}

	public void testUnknownInitialFilterLeavesTheTableUnfiltered() {
		TableView<Person> view =
			newPresetView(new MapViewStateStore(), null, new TableId("t-preset-missing"), "missing");
		assertNull("A filter that is not offered is no reason to fail.", view.activeNamedFilter());
		assertEquals(3, view.rowCount());
	}

	// ---- filter change notification ----

	/** The identifier recorded when the table is filtered by no named filter at all. */
	private static final String NO_FILTER = "<none>";

	/**
	 * A {@link TableViewListener} recording what the view reports each time it announces a
	 * {@link TableViewListener#filterChanged() filter change}.
	 */
	private static final class FilterRecorder implements TableViewListener {

		private final TableView<?> _view;

		final List<String> _activeFilters = new ArrayList<>();

		final List<TextFilterState> _searchTerms = new ArrayList<>();

		FilterRecorder(TableView<?> view) {
			_view = view;
		}

		@Override
		public void filterChanged() {
			NamedFilter active = _view.activeNamedFilter();
			_activeFilters.add(active == null ? NO_FILTER : active.id());
			_searchTerms.add(_view.state().getSearch());
		}
	}

	public void testFilterChangeIsAnnounced() {
		TableView<Person> view = newFilterBarView(null, null);
		FilterRecorder recorder = new FilterRecorder(view);
		view.addListener(recorder);

		view.applyNamedFilter(OLDER);
		view.filter("age", null);
		view.search(TextFilterState.contains("li"));

		assertEquals("Every change of the criteria is announced, the outcome already in effect.",
			List.of(OLDER, NO_FILTER, HOLDS_LI), recorder._activeFilters);
		assertEquals("The search reaching the criteria of a named filter makes that one active.",
			TextFilterState.contains("li"), recorder._searchTerms.get(2));
	}

	public void testRedefinedDeclaredFilterIsAnnounced() {
		List<Column<Person, ?>> columns = filterableColumns();
		DefaultTableView<Person> view = DefaultTableView.create(columns, new ListRowSource<>(people(), columns),
			null, null, SortSpec.NONE, List.of(), declaredFilters(), null);
		FilterRecorder recorder = new FilterRecorder(view);
		view.addListener(recorder);

		view.applyNamedFilter(HOLDS_LI);
		// The same chip, now standing for other criteria.
		view.setDeclaredFilters(List.of(NamedFilter.declared(HOLDS_LI, ResKey.text("Holds ob"), Map.of(),
			TextFilterState.contains("ob"))));
		assertEquals(List.of("Bob"), names(view));
		assertEquals(List.of(HOLDS_LI, HOLDS_LI), recorder._activeFilters);
		assertEquals(TextFilterState.contains("ob"), recorder._searchTerms.get(1));

		// A declared filter that is no longer offered leaves its criteria under no name.
		view.setDeclaredFilters(List.of());
		assertEquals(List.of(HOLDS_LI, HOLDS_LI, NO_FILTER), recorder._activeFilters);
		assertEquals("The criteria of a withdrawn filter stay in effect.", List.of("Bob"), names(view));
	}

	/**
	 * Tests that the data rows answer the row class function installed on the view, and that a
	 * view without one answers none.
	 */
	public void testRowCssClass() {
		List<Column<Person, ?>> columns = personColumns();
		DefaultTableView<Person> view = DefaultTableView.create(columns, new ListRowSource<>(people(), columns));
		for (Row<Person> row : view.rows(0, view.rowCount())) {
			assertNull("A view without a row class function marks no row.", view.rowCssClass(row));
		}

		view.setRowCssClass(person -> person.age() > 35 ? "my-highlight" : null);
		Map<String, String> classes = new java.util.HashMap<>();
		for (Row<Person> row : view.rows(0, view.rowCount())) {
			classes.put(row.data().name(), view.rowCssClass(row));
		}
		assertEquals("my-highlight", classes.get("Bob"));
		assertNull(classes.get("alice"));
		assertNull(classes.get("Charlie"));

		view.setRowCssClass(null);
		for (Row<Person> row : view.rows(0, view.rowCount())) {
			assertNull("Removing the function removes the marks.", view.rowCssClass(row));
		}
	}

	/**
	 * Tests that the cells of a data row answer their column's class for the row object, and the
	 * cells of a column without one answer none.
	 */
	public void testCellCssClass() {
		List<Column<Person, ?>> columns = cssColumns();
		DefaultTableView<Person> view = DefaultTableView.create(columns, new ListRowSource<>(people(), columns));
		for (Row<Person> row : view.rows(0, view.rowCount())) {
			String expected = row.data().age() < 30 ? "my-young" : null;
			assertEquals(expected, view.cellCssClass(row, "age"));
			assertNull("A column without a cell class marks no cell.", view.cellCssClass(row, "name"));
			assertNull("An unknown column marks no cell.", view.cellCssClass(row, "unknown"));
		}
	}

	/**
	 * Tests that a group header row is marked neither as a row nor in its cells, whatever the
	 * functions say about the row objects.
	 */
	public void testGroupRowsCarryNoCssClass() {
		List<Column<Person, ?>> columns = cssColumns();
		DefaultTableView<Person> view = DefaultTableView.create(columns, new ListRowSource<>(people(), columns));
		view.setRowCssClass(person -> "my-marked");
		view.group(new GroupSpec(List.of("name")));

		int headers = 0;
		int data = 0;
		for (Row<Person> row : view.rows(0, view.rowCount())) {
			if (row.kind() == RowKind.GROUP_HEADER) {
				headers++;
				assertNull(view.rowCssClass(row));
				assertNull(view.cellCssClass(row, "age"));
			} else if (row.kind() == RowKind.DATA) {
				data++;
				assertEquals("my-marked", view.rowCssClass(row));
			}
		}
		assertTrue("The table shows group headers.", headers > 0);
		assertTrue("The table shows data rows.", data > 0);
	}

	/**
	 * Tests that the data rows answer the row color function installed on the view, and that a
	 * view without one answers none.
	 */
	public void testRowColor() {
		List<Column<Person, ?>> columns = personColumns();
		DefaultTableView<Person> view = DefaultTableView.create(columns, new ListRowSource<>(people(), columns));
		for (Row<Person> row : view.rows(0, view.rowCount())) {
			assertNull("A view without a row color function colors no row.", view.rowColor(row));
		}

		view.setRowColor(person -> person.age() > 35 ? ValueColor.WARNING : null);
		Map<String, ValueColor> colors = new java.util.HashMap<>();
		for (Row<Person> row : view.rows(0, view.rowCount())) {
			colors.put(row.data().name(), view.rowColor(row));
		}
		assertEquals(ValueColor.WARNING, colors.get("Bob"));
		assertNull(colors.get("alice"));
		assertNull(colors.get("Charlie"));

		view.setRowColor(null);
		for (Row<Person> row : view.rows(0, view.rowCount())) {
			assertNull("Removing the function removes the colors.", view.rowColor(row));
		}
	}

	/**
	 * Tests that the row color and the row CSS class are independent of each other.
	 */
	public void testRowColorIndependentOfCssClass() {
		List<Column<Person, ?>> columns = personColumns();
		DefaultTableView<Person> view = DefaultTableView.create(columns, new ListRowSource<>(people(), columns));
		view.setRowColor(person -> ValueColor.CATEGORY_2);
		for (Row<Person> row : view.rows(0, view.rowCount())) {
			assertEquals(ValueColor.CATEGORY_2, view.rowColor(row));
			assertNull("A row color sets no CSS class.", view.rowCssClass(row));
		}
	}

	/**
	 * Tests that the cells of a data row answer their column's color for the row object, and the
	 * cells of a column without one answer none.
	 */
	public void testCellColor() {
		List<Column<Person, ?>> columns = colorColumns();
		DefaultTableView<Person> view = DefaultTableView.create(columns, new ListRowSource<>(people(), columns));
		for (Row<Person> row : view.rows(0, view.rowCount())) {
			ValueColor expected = row.data().age() < 30 ? ValueColor.INFO : null;
			assertEquals(expected, view.cellColor(row, "age"));
			assertNull("A color sets no CSS class.", view.cellCssClass(row, "age"));
			assertNull("A column without a cell color colors no cell.", view.cellColor(row, "name"));
			assertNull("An unknown column colors no cell.", view.cellColor(row, "unknown"));
		}
	}

	/**
	 * Tests that a {@link DelegatingColumn} passes the cell color of the column it wraps on.
	 */
	public void testDelegatingColumnColor() {
		Column<Person, ?> age = colorColumns().get(1);
		Column<Person, ?> wrapped = new DelegatingColumn<>(age);
		for (Person person : people()) {
			assertEquals(age.color(person), wrapped.color(person));
		}
	}

	/**
	 * Tests that a group header row is colored neither as a row nor in its cells, whatever the
	 * functions say about the row objects.
	 */
	public void testGroupRowsCarryNoColor() {
		List<Column<Person, ?>> columns = colorColumns();
		DefaultTableView<Person> view = DefaultTableView.create(columns, new ListRowSource<>(people(), columns));
		view.setRowColor(person -> ValueColor.ERROR);
		view.group(new GroupSpec(List.of("name")));

		int headers = 0;
		int data = 0;
		for (Row<Person> row : view.rows(0, view.rowCount())) {
			if (row.kind() == RowKind.GROUP_HEADER) {
				headers++;
				assertNull(view.rowColor(row));
				assertNull(view.cellColor(row, "age"));
			} else if (row.kind() == RowKind.DATA) {
				data++;
				assertEquals(ValueColor.ERROR, view.rowColor(row));
			}
		}
		assertTrue("The table shows group headers.", headers > 0);
		assertTrue("The table shows data rows.", data > 0);
	}

	/** The {@link #personColumns()} with a cell color on the age of a person younger than 30. */
	private List<Column<Person, ?>> colorColumns() {
		Column<Person, String> name = DefaultColumn.<Person, String> builder("name", Person::name)
			.sort(() -> Comparator.naturalOrder())
			.build();
		Column<Person, Integer> age = DefaultColumn.<Person, Integer> builder("age", Person::age)
			.sort(() -> Comparator.naturalOrder())
			.color(person -> person.age() < 30 ? ValueColor.INFO : null)
			.build();
		return List.of(name, age);
	}

	/** The {@link #personColumns()} with a cell class on the age of a person younger than 30. */
	private List<Column<Person, ?>> cssColumns() {
		Column<Person, String> name = DefaultColumn.<Person, String> builder("name", Person::name)
			.sort(() -> Comparator.naturalOrder())
			.build();
		Column<Person, Integer> age = DefaultColumn.<Person, Integer> builder("age", Person::age)
			.sort(() -> Comparator.naturalOrder())
			.css(person -> person.age() < 30 ? "my-young" : null)
			.build();
		return List.of(name, age);
	}

	/** A sale of a product in a region, the fixture of the nested grouping tests. */
	private record Sale(String region, String product, int amount) {
		// Test fixture.
	}

	/**
	 * A view over sales grouped by region and product, displaying a sortable label first and the
	 * amount summed up per group.
	 */
	private static TableView<Sale> nestedGroupingView() {
		List<Column<Sale, ?>> columns = List.of(
			DefaultColumn.<Sale, String> builder("label", sale -> sale.region() + " " + sale.product() + " " + sale.amount())
				.sort(() -> Comparator.<String> naturalOrder())
				.build(),
			DefaultColumn.<Sale, Integer> builder("amount", Sale::amount)
				.aggregate(group -> CellContent.text(
					String.valueOf(group.members().stream().mapToInt(Sale::amount).sum())))
				.build(),
			DefaultColumn.<Sale, String> builder("region", Sale::region)
				.sort(() -> Comparator.<String> naturalOrder())
				.build(),
			DefaultColumn.<Sale, String> builder("product", Sale::product)
				.sort(() -> Comparator.<String> naturalOrder())
				.build());
		List<Sale> sales = List.of(
			new Sale("North", "B", 1),
			new Sale("South", "A", 2),
			new Sale("North", "A", 3),
			new Sale("North", "B", 4),
			new Sale("South", "A", 5),
			new Sale("South", "C", 6));
		TableView<Sale> view = DefaultTableView.create(columns, new ListRowSource<>(sales, columns));
		view.group(new GroupSpec(List.of("region", "product")));
		return view;
	}

	/**
	 * The group headers of the given view as text: depth, the value shown in the first column and
	 * the aggregate of the amount column.
	 */
	private static List<String> groupHeaders(TableView<Sale> view) {
		List<String> result = new ArrayList<>();
		for (Row<Sale> row : view.rows(0, view.rowCount())) {
			if (row.kind() == RowKind.GROUP_HEADER) {
				result.add(row.depth() + ":" + ((CellContent.Text) view.cell(row, "label")).text() + "="
					+ ((CellContent.Text) view.cell(row, "amount")).text());
			}
		}
		return result;
	}

	/**
	 * Tests that the header of a nested group shows the value of its own level's grouping column
	 * in the first column and the aggregates over its own rows.
	 */
	public void testNestedGroupHeadersShowTheirLevelsValueAndAggregates() {
		TableView<Sale> view = nestedGroupingView();
		assertEquals(List.of("0:North=8", "1:A=3", "1:B=5", "0:South=13", "1:A=7", "1:C=6"),
			groupHeaders(view));
		assertEquals("All levels are kept in the state.", new GroupSpec(List.of("region", "product")),
			view.state().getGrouping());
	}

	/**
	 * Tests that sorting the first displayed column orders the groups of every level in that
	 * direction, unless the grouping column of a level is sorted itself.
	 */
	public void testFirstColumnSortDecidesDirectionOfAllGroupLevels() {
		TableView<Sale> view = nestedGroupingView();
		view.sort(new SortSpec(List.of(new SortColumn("label", false))));
		assertEquals(List.of("0:South=13", "1:C=6", "1:A=7", "0:North=8", "1:B=5", "1:A=3"),
			groupHeaders(view));

		view.sort(new SortSpec(List.of(new SortColumn("label", false), new SortColumn("product", true))));
		assertEquals("The product level keeps its own direction.",
			List.of("0:South=13", "1:A=7", "1:C=6", "0:North=8", "1:A=3", "1:B=5"),
			groupHeaders(view));
		assertEquals(List.of(new SortColumn("label", false), new SortColumn("product", true)),
			view.state().getSort());
	}

}
