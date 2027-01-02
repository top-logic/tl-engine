/*
 * SPDX-FileCopyrightText: 2027 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.ui;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;
import test.com.top_logic.model.search.providers.TableFieldRows;

import com.top_logic.basic.util.ResKey;
import com.top_logic.element.layout.meta.search.AttributedSearchResultSet;
import com.top_logic.layout.table.control.TableControl;
import com.top_logic.layout.table.model.ColumnConfiguration;
import com.top_logic.layout.table.model.TableConfiguration;
import com.top_logic.layout.table.model.TableConfigurationFactory;
import com.top_logic.layout.table.provider.GenericTableConfigurationProvider;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.model.util.TLModelI18N;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.Resources;

/**
 * Test case for {@link SearchUtil}.
 */
@SuppressWarnings("javadoc")
public class TestSearchUtil extends AbstractSearchExpressionTest {

	private static final String A = "TestSearchExpression:A";

	private static final String OTHER = "TestSearchExpression:WithDatabaseColumns";

	private static final String ALL_A = "all(`" + A + "`)";

	private static final String ALL_OTHER = "all(`" + OTHER + "`)";

	private TLObject _a;

	private TLObject _other;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_a = newObject(A, "a");
		_other = newObject(OTHER, "other");
	}

	/** The objects have the type of the search: its columns are displayed, even if nothing is found. */
	public void testSearchedType() throws Exception {
		assertResult(ALL_A, Set.of(type(A)), _a);
		assertResult(ALL_A + ".filter(x -> $x.get(`" + A + "#name`) == 'none')", Set.of(type(A)));
		assertResult("if(" + ALL_A + ".size() > 0, " + ALL_A + ", 3)", Set.of(type(A)), _a);
	}

	/** An object of a special type is displayed with the columns of the searched type. */
	public void testSpecialType() throws Exception {
		TLObject special = newObject("TestSearchExpression:C", "special");

		assertResult("all(`TestSearchExpression:B`)", Set.of(type("TestSearchExpression:B")), special);
	}

	/** A missing value is not displayed and has no influence on the columns. */
	public void testMissingValue() throws Exception {
		AttributedSearchResultSet result = SearchUtil.createResultSet(compile(ALL_A), Arrays.asList(_a, null));
		assertEquals(Set.of(type(A)), result.getTypes());
		assertEquals(List.of(_a), result.getResultObjects());
	}

	/** The objects are of another type than the first branch. */
	public void testOtherType() throws Exception {
		assertResult("if(false, " + ALL_A + ", " + ALL_OTHER + ")", Set.of(type(OTHER)), _other);
		assertResult("if(" + ALL_A + ".size() > 100, " + ALL_A + ", " + ALL_OTHER + ")", Set.of(type(OTHER)), _other);
	}

	/** A single object that does not match is enough to take the types from all objects. */
	public void testMixedTypes() throws Exception {
		AttributedSearchResultSet result = SearchUtil.createResultSet(compile(ALL_A), List.of(_a, _other));
		assertEquals(Set.of(type(A), type(OTHER)), result.getTypes());
		assertEquals(List.of(_a, _other), result.getResultObjects());
	}

	/** A value that is no object is displayed in an object of its own. */
	public void testOtherValue() throws Exception {
		assertValue("if(false, " + ALL_A + ", 3)", 3.0);
		assertValue("if(" + ALL_A + ".size() > 100, " + ALL_A + ", 3)", 3.0);
	}

	/** The type of the result is not known. */
	public void testUnknownType() throws Exception {
		assertValue("3", 3.0);
		assertEquals(Set.of(), resultOf("none()").getTypes());
	}

	/** The columns of values that are no objects have a translated label. */
	public void testValueLabel() throws Exception {
		assertLabel(I18NConstants.RESULT_COLUMN, "result", List.of(3.0));
		assertLabel(I18NConstants.RESULTS_COLUMN, "results", List.of(List.of(1.0, 2.0)));
	}

	/** The column with the names or values has more space than the other ones. */
	public void testColumnWidth() throws Exception {
		assertColumnWidth(ALL_OTHER, "name", "int");
		assertColumnWidth("3", "result", null);
	}

	/** Objects and plain values in the same result are both visible. */
	public void testObjectsAndValues() throws Exception {
		assertMixed(columnsOf("list(" + ALL_OTHER + ".firstElement())"), "result",
			"list(1, 'a', " + ALL_OTHER + ".firstElement())");
		assertMixed(columnsOf("list(" + ALL_OTHER + ".firstElement())"), "result",
			"list(" + ALL_OTHER + ".firstElement(), 1)");
		assertMixed(columnsOf("list(" + ALL_A + ".firstElement(), " + ALL_OTHER + ".firstElement())"), "result",
			"list(" + ALL_A + ".firstElement(), 1, " + ALL_OTHER + ".firstElement())");
		assertMixed(columnsOf("list(" + ALL_OTHER + ".firstElement())"), "results",
			"list(" + ALL_OTHER + ".firstElement(), list(1, 2))");
	}

	private void assertMixed(List<String> objectColumns, String valueColumn, String script) throws Exception {
		assertTrue(objectColumns.contains("name"));
		List<String> expected = new ArrayList<>(objectColumns);
		expected.add(valueColumn);
		assertEquals(script, expected, columnsOf(script));

		TableConfiguration table = table(script);
		assertEquals("width:250px;", table.getDeclaredColumn("name").getDefaultColumnWidth());
		assertEquals("width:250px;", table.getDeclaredColumn(valueColumn).getDefaultColumnWidth());
	}

	/** The columns that are visible by default, without the one for the selection. */
	private List<String> columnsOf(String script) throws Exception {
		return table(script).getElementaryColumns().stream()
			.filter(ColumnConfiguration::isVisible)
			.map(ColumnConfiguration::getName)
			.filter(column -> !TableControl.SELECT_COLUMN_NAME.equals(column))
			.toList();
	}

	private TableConfiguration table(String script) throws Exception {
		Set<TLClass> types = resultTypes(script);
		TableConfiguration table = TableConfigurationFactory.build(new GenericTableConfigurationProvider(types),
			GenericTableConfigurationProvider.showDefaultColumns());
		SearchResultTable.widenMainColumns(table, types);
		return table;
	}

	private Set<TLClass> resultTypes(String script) throws Exception {
		return new HashSet<>(resultOf(script).getTypes());
	}

	private void assertColumnWidth(String script, String mainColumn, String otherColumn) throws Exception {
		TableConfiguration table = table(script);

		assertEquals("width:250px;", table.getDeclaredColumn(mainColumn).getDefaultColumnWidth());
		if (otherColumn != null) {
			assertNull(table.getDeclaredColumn(otherColumn).getDefaultColumnWidth());
		}

		table.getDeclaredColumn(mainColumn).setDefaultColumnWidth("80px");
		SearchResultTable.widenMainColumns(table, resultTypes(script));
		assertEquals("A configured width is kept.", "width:80px;",
			table.getDeclaredColumn(mainColumn).getDefaultColumnWidth());
	}

	private void assertLabel(ResKey expected, String column, List<?> values) throws Exception {
		TLClass type = SearchUtil.createResultSet(compile("3"), values).getTypes().iterator().next();
		ResKey label = TLModelI18N.getI18NKey(type.getPart(column));
		assertEquals(expected, TLModelI18N.getI18nKeyWithoutFallback(type.getPart(column)));
		assertEquals(Resources.getInstance().getString(expected), Resources.getInstance().getString(label));
	}

	private void assertValue(String script, Object expected) throws Exception {
		AttributedSearchResultSet result = resultOf(script);

		assertEquals(1, result.getTypes().size());
		TLClass type = result.getTypes().iterator().next();
		assertEquals(1, result.getResultObjects().size());
		TLObject row = result.getResultObjects().get(0);
		assertEquals(type, row.tType());
		assertEquals(expected, row.tValueByName("result"));
	}

	private void assertResult(String script, Set<TLClass> types, TLObject... objects) throws Exception {
		AttributedSearchResultSet result = resultOf(script);

		assertEquals(types, result.getTypes());
		assertEquals(Arrays.asList(objects), result.getResultObjects());
	}

	private AttributedSearchResultSet resultOf(String script) throws Exception {
		QueryExecutor executor = compile(script);
		Object result = executor.executeWith(executor.context(), Args.none());
		return SearchUtil.createResultSet(executor,
			result instanceof Collection<?> collection ? collection : List.of(result));
	}

	private static QueryExecutor compile(String script) throws Exception {
		return QueryExecutor.compile(kb(), model(), search(script));
	}

	private static TLClass type(String name) {
		return (TLClass) TLModelUtil.findType(name);
	}

	public static Test suite() {
		return suite(TestSearchUtil.class, TableFieldRows.MODULES);
	}

}
