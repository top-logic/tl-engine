/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.table;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Predicate;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.script.ScriptImplementations;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.view.table.ColumnDeclarations;
import com.top_logic.layout.view.table.ColumnExport;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.layout.view.table.ColumnResolution;
import com.top_logic.layout.view.table.ColumnSetup;
import com.top_logic.layout.view.table.ColumnType;
import com.top_logic.layout.view.table.DynamicColumnSet;
import com.top_logic.layout.view.table.DynamicColumns;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModule;
import com.top_logic.model.annotate.util.AttributeSettings;
import com.top_logic.model.impl.TLModelImpl;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.table.Column;
import com.top_logic.table.ColumnAlignment;
import com.top_logic.table.ColumnFilter;
import com.top_logic.table.FilterState;
import com.top_logic.table.filter.OptionsFilterState;
import com.top_logic.table.filter.RegexpOptionsFilter;
import com.top_logic.table.filter.TextColumnFilter;
import com.top_logic.table.filter.TextFilterState;

/**
 * Test for the {@code <dynamic-columns>} of a table: one column per object of a computed set, and
 * what each of those columns shows, is named and labelled after, and lets the user edit.
 */
public class TestDynamicColumns extends TestCase {

	/** The pattern of the declared filter, matching the cell values of the row {@code match}. */
	private static final String ROW_PATTERN = "^match/";

	/** The module holding the test model. */
	private static final String MODULE = "test.dynamicColumns";

	/** The type the computed columns hold values of. */
	private TLClass _valueType;

	@Override
	protected void setUp() throws Exception {
		super.setUp();

		TLModelImpl model = new TLModelImpl();
		TLModule module = TLModelUtil.addModule(model, MODULE);
		_valueType = TLModelUtil.addClass(module, "Value");
	}

	/**
	 * Every object of the set stands for one column, in that order, named after the declaration and
	 * the object, and labelled as the set says.
	 */
	public void testOneColumnPerObject() {
		List<ColumnSetup> columns = resolve(declaration(), set("first", "second"));

		assertEquals(List.of("milestones.first", "milestones.second"), names(columns));
		assertEquals("The column is labelled after the object standing for it.",
			ResKey.text("Label of first"), columns.get(0).label());
		assertEquals("The columns share what the declaration says about all of them.",
			_valueType, columns.get(0).type().type());
		assertFalse("The columns are displayed from the start.", columns.get(0).hiddenByDefault());
	}

	/**
	 * A column shows what the value function yields for its row and the object it stands for.
	 */
	public void testValueIsBoundToTheColumnObject() {
		List<ColumnSetup> columns = resolve(declaration(), set("first", "second"));

		assertEquals("row/first", columns.get(0).value().apply("row"));
		assertEquals("Every column reads its own object.", "row/second",
			columns.get(1).value().apply("row"));
	}

	/**
	 * An object standing for nothing contributes no column.
	 */
	public void testNothingStandsForNoColumn() {
		assertEquals("A set holding nothing contributes no columns.",
			List.of(), names(resolve(declaration(), set())));
		assertEquals(List.of("milestones.first"),
			names(resolve(declaration(), set("first", null))));
	}

	/**
	 * The columns exist only once the set is at hand, so a declaration contributes no name and no
	 * sort order before the table is built.
	 */
	public void testColumnsAreKnownOnlyOnceTheSetIsAtHand() {
		DynamicColumns declaration = declaration();

		assertEquals(List.of(), declaration.declaredNames());
		assertEquals(List.of(), declaration.defaultSort());
	}

	/**
	 * A column is edited exactly where the set writes an edited value back, on the rows it accepts
	 * for the object the column stands for.
	 */
	public void testEditingFollowsTheUpdate() {
		Columns edited = set("first", "second");
		edited.setUpdate(column -> (row, value) -> {
			// What an edit writes is what the set does with it; the column only offers it.
		});
		edited.setCanUpdate(column -> row -> row.equals(column));

		List<ColumnSetup> columns = resolve(declaration(), edited);

		assertNotNull("The column writes an edited value back.", columns.get(0).editing());
		assertTrue("The predicate is applied to the row and the object of its own column.",
			columns.get(0).editing().canEdit("first"));
		assertFalse(columns.get(0).editing().canEdit("second"));
		assertTrue(columns.get(1).editing().canEdit("second"));

		assertNull("A column writing nothing back is displayed, not edited.",
			resolve(declaration(), set("first")).get(0).editing());
	}

	/**
	 * A column whose values are of an unknown type is not edited: which control enters a value
	 * follows from that type.
	 */
	public void testUntypedColumnsAreNotEdited() {
		Columns untyped = set("first");
		untyped.setType(column -> ColumnType.UNRESOLVED);
		untyped.setUpdate(column -> (row, value) -> fail("The column is not edited."));

		assertNull(resolve(declaration(), untyped).get(0).editing());
	}

	/**
	 * Columns declared read-only stay read-only, whatever the set would let them write back.
	 */
	public void testReadonlyColumnsAreNotEdited() {
		Columns edited = set("first");
		edited.setUpdate(column -> (row, value) -> fail("The column is read-only."));

		assertNull(resolve(new DynamicColumns("milestones", true, ColumnExport.DEFAULT, scope -> edited), edited)
			.get(0).editing());
	}

	/**
	 * A column the set does not show from the start is only offered: exactly the columns it rejects
	 * start out hidden.
	 */
	public void testVisibilityIsDecidedPerColumnObject() {
		Columns partlyVisible = set("first", "second", "third");
		partlyVisible.setVisible(column -> !column.equals("second"));

		List<ColumnSetup> columns = resolve(declaration(), partlyVisible);

		assertEquals("Only the rejected column starts out hidden.", List.of("milestones.second"),
			List.copyOf(ColumnDeclarations.hiddenByDefault(columns)));
		assertEquals("A set that says nothing about visibility shows all its columns.", List.of(),
			List.copyOf(ColumnDeclarations.hiddenByDefault(resolve(declaration(), set("first", "second")))));
	}

	/**
	 * What a column shows for a group of rows is computed from the group's rows and the object the
	 * column stands for.
	 */
	public void testAggregateIsBoundToTheColumnObject() {
		Columns aggregated = set("first", "second");
		aggregated.setAggregate(column -> rows -> rows.size() + " of " + column);

		List<ColumnSetup> columns = resolve(declaration(), aggregated);

		assertEquals("2 of first", columns.get(0).aggregate().apply(List.of("a", "b")));
		assertEquals("2 of second", columns.get(1).aggregate().apply(List.of("a", "b")));
		assertNull("A column aggregating nothing leaves its group cell empty.",
			resolve(declaration(), set("first")).get(0).aggregate());
	}

	/**
	 * Every column is displayed as wide as the set says for the object it stands for.
	 */
	public void testWidthIsDecidedPerColumnObject() {
		Columns sized = set("name", "start", "end");
		sized.setWidth(column -> column.equals("name") ? 260 : 130);

		List<ColumnSetup> columns = resolve(declaration(), sized);

		assertEquals(List.of("milestones.name", "milestones.start", "milestones.end"), names(columns));
		assertEquals(List.of(260, 130, 130), columns.stream().map(ColumnSetup::width).toList());
		assertEquals("Columns keep the width their type derives unless the set states one.",
			0, resolve(declaration(), set("first")).get(0).width());
	}

	/**
	 * Every column puts its content on the side the set says for the object it stands for.
	 */
	public void testAlignIsDecidedPerColumnObject() {
		Columns aligned = set("name", "amount", "other");
		aligned.setAlign(column -> column.equals("amount") ? ColumnAlignment.END
			: column.equals("name") ? ColumnAlignment.START : null);

		List<ColumnSetup> columns = resolve(declaration(), aligned);

		assertEquals(Arrays.asList(ColumnAlignment.START, ColumnAlignment.END, null),
			columns.stream().map(ColumnSetup::align).toList());
		assertEquals("The built column stands on the declared side.",
			List.of(ColumnAlignment.START, ColumnAlignment.END, ColumnAlignment.START),
			columns.stream().map(ColumnSetup::buildColumn).map(Column::alignment).toList());
		assertNull("Columns follow their type unless the set states a side.",
			resolve(declaration(), set("first")).get(0).align());
	}

	/**
	 * Whether the columns sort is decided for all of them by the declaration, and they sort by
	 * default.
	 */
	public void testSortableIsSharedByEveryColumn() {
		for (ColumnSetup setup : resolve(declaration(), set("first", "second"))) {
			assertTrue("Columns sort by default.", setup.sortable());
		}

		DynamicColumns unsortable = new DynamicColumns("milestones", false, ColumnExport.DEFAULT, false,
			scope -> set("first"), List.of());
		for (ColumnSetup setup : resolve(unsortable, set("first", "second"))) {
			assertFalse(setup.sortable());
		}
	}

	/**
	 * Columns declared not to be sortable cannot order their values by a comparator.
	 */
	public void testUnsortableColumnsWithAComparatorAreReported() {
		DynamicColumns.Config config = TypedConfiguration.newConfigItem(DynamicColumns.Config.class);
		set(config, DynamicColumns.Config.NAME, "milestones");
		set(config, DynamicColumns.Config.COLUMNS, script(config, DynamicColumns.Config.COLUMNS, "null"));
		set(config, DynamicColumns.Config.SORTABLE, false);
		set(config, DynamicColumns.Config.COMPARATOR, script(config, DynamicColumns.Config.COMPARATOR, "null"));

		BufferingProtocol log = new BufferingProtocol();
		new DefaultInstantiationContext(log).getInstance(config);

		assertFalse("The columns are reported.", log.getErrors().isEmpty());
		assertTrue("The report names the option: " + log.getErrors(),
			log.getErrors().get(0).contains(DynamicColumns.Config.SORTABLE));
	}

	/**
	 * A filter the declaration states is the filter of every column it contributes, matching the
	 * text of the cell value of each of them.
	 */
	public void testDeclaredFilterIsSharedByEveryColumn() {
		RegexpOptionsFilter.Config filterConfig = TypedConfiguration.newConfigItem(RegexpOptionsFilter.Config.class);
		RegexpOptionsFilter.PatternConfig pattern =
			TypedConfiguration.newConfigItem(RegexpOptionsFilter.PatternConfig.class);
		set(pattern, RegexpOptionsFilter.PatternConfig.REGEXP, ROW_PATTERN);
		filterConfig.getPatterns().add(pattern);

		DynamicColumns.Config config = TypedConfiguration.newConfigItem(DynamicColumns.Config.class);
		set(config, DynamicColumns.Config.NAME, "milestones");
		set(config, DynamicColumns.Config.COLUMNS, script(config, DynamicColumns.Config.COLUMNS, "null"));
		set(config, DynamicColumns.Config.FILTER, filterConfig);
		BufferingProtocol log = new BufferingProtocol();
		DynamicColumns declaration = new DefaultInstantiationContext(log).getInstance(config);
		assertTrue(log.getErrors().toString(), log.getErrors().isEmpty());

		OptionsFilterState state = new OptionsFilterState(Set.of(ROW_PATTERN));
		for (ColumnSetup setup : resolve(declaration, set("first", "second"))) {
			Column<Object, ?> column = setup.buildColumn();
			assertEquals("The declared filter matches the row of " + setup.name(), List.of("match"),
				matching(column, state, "match", "other"));
		}
	}

	/** Columns whose declaration states no filter filter by the one their type derives. */
	public void testTypeDerivedFilterWithoutDeclaration() {
		for (ColumnSetup setup : resolve(declaration(), set("first", "second"))) {
			Column<Object, ?> column = setup.buildColumn();
			assertTrue("The label column text-filters: " + column.filters(),
				column.filter(ColumnFilter.KIND_TEXT).get() instanceof TextColumnFilter);
			assertEquals(List.of("match"), matching(column, TextFilterState.contains("match/"), "match", "other"));
		}
	}

	/** The given rows the given column's filter of the kind of the given state lets pass. */
	private static <V> List<Object> matching(Column<Object, V> column, FilterState state, Object... rows) {
		String kind = state instanceof TextFilterState ? ColumnFilter.KIND_TEXT : null;
		Predicate<V> predicate = column.filter(kind).get().predicate(state);
		return Arrays.stream(rows).filter(row -> predicate.test(column.value(row))).toList();
	}

	/** The function of the given property that the given script implements. */
	private static PolymorphicConfiguration<?> script(ConfigurationItem config, String property, String source) {
		try {
			return ScriptImplementations.getProvider().parse(config.descriptor().getProperty(property), source);
		} catch (ConfigurationException ex) {
			throw new AssertionError(ex);
		}
	}

	private static void set(ConfigurationItem config, String property, Object value) {
		config.update(config.descriptor().getProperty(property), value);
	}

	/** The columns the given declaration contributes for the given set, in display order. */
	private static List<ColumnSetup> resolve(DynamicColumns declaration, DynamicColumnSet set) {
		return declaration.columns(set, new ColumnResolution(List.of(), null));
	}

	/** The names of the given columns, in display order. */
	private static List<String> names(List<ColumnSetup> columns) {
		return columns.stream().map(ColumnSetup::name).toList();
	}

	/** A declaration naming its columns after {@code milestones}. */
	private static DynamicColumns declaration() {
		return new DynamicColumns("milestones", false, ColumnExport.DEFAULT, scope -> {
			throw new AssertionError("The columns are the ones the test hands over.");
		});
	}

	/** A set standing for one column per given object. */
	private Columns set(Object... columns) {
		return new Columns(Arrays.asList(columns), _valueType);
	}

	/**
	 * A {@link DynamicColumnSet} standing for one column per given object, showing what the object
	 * says about its column.
	 */
	private static class Columns implements DynamicColumnSet {

		private final List<?> _columns;

		private Function<Object, ColumnType> _type;

		private Function<Object, BiConsumer<Object, Object>> _update = column -> null;

		private Function<Object, Predicate<Object>> _canUpdate = column -> null;

		private Function<Object, Function<List<Object>, Object>> _aggregate = column -> null;

		private Predicate<Object> _visible;

		private Function<Object, Integer> _width;

		private Function<Object, ColumnAlignment> _align = column -> null;

		/**
		 * Creates a {@link Columns} standing for the given objects, all of them holding values of
		 * the given type.
		 */
		Columns(List<?> columns, TLClass valueType) {
			_columns = columns;
			_type = column -> ColumnType.of(valueType, false);
		}

		/** @see #type(Object) */
		void setType(Function<Object, ColumnType> type) {
			_type = type;
		}

		/** @see #update(Object) */
		void setUpdate(Function<Object, BiConsumer<Object, Object>> update) {
			_update = update;
		}

		/** @see #canUpdate(Object) */
		void setCanUpdate(Function<Object, Predicate<Object>> canUpdate) {
			_canUpdate = canUpdate;
		}

		/** @see #aggregate(Object) */
		void setAggregate(Function<Object, Function<List<Object>, Object>> aggregate) {
			_aggregate = aggregate;
		}

		/** @see #width(Object) */
		void setWidth(Function<Object, Integer> width) {
			_width = width;
		}

		@Override
		public int width(Object column) {
			return _width == null ? DynamicColumnSet.super.width(column) : _width.apply(column);
		}

		/** @see #align(Object) */
		void setAlign(Function<Object, ColumnAlignment> align) {
			_align = align;
		}

		@Override
		public ColumnAlignment align(Object column) {
			return _align.apply(column);
		}

		/** @see #visible(Object) */
		void setVisible(Predicate<Object> visible) {
			_visible = visible;
		}

		@Override
		public boolean visible(Object column) {
			return _visible == null ? DynamicColumnSet.super.visible(column) : _visible.test(column);
		}

		@Override
		public List<?> columns() {
			return _columns;
		}

		@Override
		public String name(Object column) {
			return String.valueOf(column);
		}

		@Override
		public ResKey label(Object column) {
			return ResKey.text("Label of " + column);
		}

		@Override
		public ColumnType type(Object column) {
			return _type.apply(column);
		}

		@Override
		public Function<Object, Object> value(Object column) {
			return row -> row + "/" + column;
		}

		@Override
		public BiConsumer<Object, Object> update(Object column) {
			return _update.apply(column);
		}

		@Override
		public Predicate<Object> canUpdate(Object column) {
			return _canUpdate.apply(column);
		}

		@Override
		public Function<List<Object>, Object> aggregate(Object column) {
			return _aggregate.apply(column);
		}

	}

	/**
	 * Test suite requiring the {@link AttributeSettings} the test model is built with, and the
	 * {@link ColumnProviderService} the columns are built by.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestDynamicColumns.class, AttributeSettings.Module.INSTANCE,
				ColumnProviderService.Module.INSTANCE));
	}

}
