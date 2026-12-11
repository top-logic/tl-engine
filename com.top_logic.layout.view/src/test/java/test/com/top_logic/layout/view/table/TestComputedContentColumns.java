/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.table;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.view.channel.InputValues;
import com.top_logic.layout.view.table.ColumnBinding;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.layout.view.table.ColumnSetup;
import com.top_logic.layout.view.table.ColumnType;
import com.top_logic.layout.view.table.ScriptedFilter;
import com.top_logic.model.TLType;
import com.top_logic.model.annotate.util.AttributeSettings;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.util.TLModelPartRef;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.table.Column;
import com.top_logic.table.ColumnFilter;
import com.top_logic.table.TableView;
import com.top_logic.table.filter.TextColumnFilter;
import com.top_logic.table.filter.TextFilterState;
import com.top_logic.table.impl.DefaultTableView;
import com.top_logic.table.impl.ListRowSource;
import com.top_logic.util.model.ModelService;

/**
 * Test for the columns over the types whose cells show content computed per row, see
 * {@link ColumnProviderService.Config#getComputedContentTypes()}: no filter derived from the type,
 * no sort, no search text - on every way a column is built - while a filter the column configures
 * explicitly still applies.
 */
public class TestComputedContentColumns extends BasicTestCase {

	/** Name of the column under test, and the key of its value in a row map. */
	private static final String VALUE = "value";

	private static final String MACRO = "tl.model.search:Macro";

	private static final String REPORT = "tl.model.search:Report";

	private static final String TEMPLATE = "tl.model.search:Template";

	/** The number of times a column under test read the value of a row. */
	private int _reads;

	/** Macro and report are computed content, template is content by default. */
	public void testShippedTypeLists() {
		ColumnProviderService.Config config = ColumnProviderService.getInstance().getConfig();
		assertEquals(List.of(MACRO, REPORT), names(config.getComputedContentTypes()));
		List<String> content = names(config.getContentTypes());
		assertTrue(content.contains(TEMPLATE));
		assertFalse(content.contains(MACRO));
		assertFalse(content.contains(REPORT));
	}

	/**
	 * A column derived from a computed content type offers no filter, is neither sortable nor
	 * groupable, and gives no search text without reading the value of the row.
	 */
	public void testDerivedColumnHasNoFilterSortOrSearchText() {
		for (String typeName : List.of(MACRO, REPORT)) {
			ColumnType type = ColumnType.of(type(typeName), false);
			assertTrue(ColumnProviderService.getInstance().isComputedContent(type));

			Column<Object, ?> column = ColumnProviderService.getInstance()
				.createColumn(VALUE, ResKey.text(VALUE), type, countingValue());

			assertEquals(typeName, List.of(), column.filters());
			assertTrue(typeName, column.sort().isEmpty());
			assertComputedContent(typeName, column);
		}
	}

	/** A column over a content type keeps its text filter, sort, grouping and search text. */
	public void testContentColumnUnchanged() {
		ColumnType type = ColumnType.of(type(TEMPLATE), false);
		assertFalse(ColumnProviderService.getInstance().isComputedContent(type));

		Column<Object, ?> column =
			ColumnProviderService.getInstance().createColumn(VALUE, ResKey.text(VALUE), type, countingValue());

		assertEquals(List.of(ColumnFilter.KIND_TEXT, ColumnFilter.KIND_VALUES), kinds(column));
		assertTrue(column.sort().isPresent());
		assertTrue(column.groupable());
		assertEquals(1, search(column, "template").rowCount());
		assertEquals(0, search(column, "absent").rowCount());
	}

	/**
	 * A value filter the column configures explicitly filters a computed content column, which
	 * stays unsortable, ungrouped and unsearched; over a content type, the same column sorts.
	 */
	public void testExplicitValueFilterApplies() {
		ColumnBinding binding = ColumnBinding.forValueFilter(TextColumnFilter.forStrings());

		Column<Object, ?> column = setup(type(MACRO), binding, null).buildColumn();

		assertEquals(List.of(ColumnFilter.KIND_TEXT), kinds(column));
		assertTrue(column.sort().isEmpty());
		assertComputedContent(MACRO, column);

		assertTrue("A content column with the same filter sorts.",
			setup(type(TEMPLATE), binding, null).buildColumn().sort().isPresent());
	}

	/**
	 * A scripted filter the column configures explicitly filters a computed content column, which
	 * stays unsortable, ungrouped and unsearched.
	 */
	public void testExplicitScriptedFilterApplies() throws ConfigurationException {
		Column<Object, ?> column = setup(type(MACRO), scriptedFilter(), null).buildColumn();

		assertEquals(1, column.filters().size());
		assertTrue(column.sort().isEmpty());
		assertComputedContent(MACRO, column);

		assertTrue("A content column with the same filter sorts.",
			setup(type(TEMPLATE), scriptedFilter(), null).buildColumn().sort().isPresent());
	}

	/** A comparator the column configures explicitly sorts a computed content column. */
	public void testExplicitComparatorSorts() {
		Comparator<Object> order = Comparator.comparing(String::valueOf);

		Column<Object, ?> column = setup(type(MACRO), ColumnBinding.TYPE_DERIVED, order).buildColumn();

		assertTrue(column.sort().isPresent());
		assertEquals(List.of(), column.filters());
		assertComputedContent(MACRO, column);
	}

	private void assertComputedContent(String message, Column<Object, ?> column) {
		assertFalse(message + ": The rows must not be grouped by computed content.", column.groupable());
		_reads = 0;
		assertNull(message, column.searchText(row("template source")));
		assertEquals(message + ": The search must not find the source.", 0,
			search(column, "source").rowCount());
		assertEquals(message + ": The search must not read the value.", 0, _reads);
	}

	private TableView<Object> search(Column<Object, ?> column, String text) {
		List<Object> rows = List.of(row("template source"));
		TableView<Object> view = DefaultTableView.create(List.<Column<Object, ?>> of(column),
			new ListRowSource<>(rows, List.<Column<Object, ?>> of(column)));
		view.search(TextFilterState.contains(text));
		return view;
	}

	private ColumnSetup setup(TLType type, ColumnBinding binding, Comparator<Object> comparator) {
		return new ColumnSetup(VALUE, ResKey.text(VALUE), ColumnType.of(type, false), countingValue(), null, binding,
			0, null, null, comparator, false);
	}

	private Function<Object, Object> countingValue() {
		return row -> {
			_reads++;
			return ((Map<?, ?>) row).get(VALUE);
		};
	}

	private static Object row(String value) {
		return Map.of(VALUE, value);
	}

	private static List<String> kinds(Column<Object, ?> column) {
		List<String> result = new ArrayList<>();
		for (ColumnFilter<?> filter : column.filters()) {
			result.add(filter.kind());
		}
		return result;
	}

	private static List<String> names(List<TLModelPartRef> types) {
		return types.stream().map(TLModelPartRef::qualifiedName).toList();
	}

	private static TLType type(String qualifiedName) {
		return TLModelUtil.findType(qualifiedName);
	}

	private static ScriptedFilter scriptedFilter() throws ConfigurationException {
		ScriptedFilter.Config config = TypedConfiguration.newConfigItem(ScriptedFilter.Config.class);
		config.update(config.descriptor().getProperty(ScriptedFilter.Config.MODEL),
			TLModelPartRef.ref("tl.model:TLModule"));
		PolymorphicConfiguration<?> match = TypedConfiguration.createConfigItemForImplementationClass(AcceptAll.class);
		config.update(config.descriptor().getProperty(ScriptedFilter.Config.MATCH), match);
		return SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(config);
	}

	/**
	 * A {@link ScriptedFilter.Config.Match} accepting every row.
	 */
	public static class AcceptAll implements ScriptedFilter.Config.Match {

		@Override
		public Object matches(InputValues inputs, Object params, Object value, Object row) {
			return Boolean.TRUE;
		}

	}

	/**
	 * Test suite requiring the application model holding the types under test, the
	 * {@link ColumnProviderService} building the columns and the {@link AttributeSettings} their
	 * display consults.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestComputedContentColumns.class,
			ServiceTestSetup.createStarterFactoryForModules(
				TypeIndex.Module.INSTANCE, SearchBuilder.Module.INSTANCE, ModelService.Module.INSTANCE,
				ColumnProviderService.Module.INSTANCE, AttributeSettings.Module.INSTANCE));
	}

}
