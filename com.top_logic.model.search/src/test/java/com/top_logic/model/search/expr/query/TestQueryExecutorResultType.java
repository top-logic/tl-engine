/*
 * SPDX-FileCopyrightText: 2027 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.query;

import java.util.Set;
import java.util.stream.Collectors;

import junit.framework.Test;

import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.model.TLType;
import com.top_logic.model.impl.TLUnionType;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.util.TLModelUtil;

/**
 * Tests {@link QueryExecutor#getResultType()}.
 */
public class TestQueryExecutorResultType extends AbstractSearchExpressionTest {

	private static final String ORDER = "TestScriptDueDates:Order";

	private static final String OTHER = "TestScriptDueDates:Other";

	private static final String ORDERS = "all(`" + ORDER + "`)";

	private static final String OTHERS = "all(`" + OTHER + "`)";

	private static final String NAME_FILTER = ".filter(x -> $x.get(`TestScriptDueDates:Dated#name`) == 'a')";

	/** The instances of a type. */
	public void testAll() throws Exception {
		assertResultType(ORDERS, ORDER);
	}

	/** A filter keeps the type, whether the database evaluates it or not. */
	public void testFilter() throws Exception {
		assertResultType(ORDERS + NAME_FILTER, ORDER);
		assertResultType(ORDERS + ".filter(x -> $x.size() == 1)", ORDER);
	}

	/** A union has the types of both operands. */
	public void testUnion() throws Exception {
		assertResultType("union(" + ORDERS + ", " + OTHERS + ")", ORDER, OTHER);
		assertResultType("union(" + ORDERS + ", " + OTHERS + ")" + NAME_FILTER, ORDER, OTHER);
		assertResultType("union(" + ORDERS + NAME_FILTER + ", " + OTHERS + ")", ORDER, OTHER);
	}

	/**
	 * @param expected
	 *        The qualified names of the types of the result.
	 */
	private static void assertResultType(String script, String... expected) throws Exception {
		SearchExpression expr = SearchBuilder.toSearchExpression(model(), parse(script));

		QueryExecutor compiled = QueryExecutor.compile(kb(), model(), expr);
		assertEquals(script, Set.of(expected), typeNames(compiled));
		compiled.disableSecurity();
		assertEquals(script, Set.of(expected), typeNames(compiled));

		assertEquals(script, Set.of(expected), typeNames(QueryExecutor.interpret(kb(), model(), expr)));
	}

	private static Set<String> typeNames(QueryExecutor executor) {
		TLType type = executor.getResultType();
		if (type instanceof TLUnionType union) {
			return union.getSpecializations().stream().map(TLModelUtil::qualifiedName).collect(Collectors.toSet());
		}
		return Set.of(TLModelUtil.qualifiedName(type));
	}

	/** Suite of the tests. */
	public static Test suite() {
		return suite(TestQueryExecutorResultType.class);
	}

}
