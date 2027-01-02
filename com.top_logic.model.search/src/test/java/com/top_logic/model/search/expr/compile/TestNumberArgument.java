/*
 * SPDX-FileCopyrightText: 2027 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.compile;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import junit.framework.Test;

import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.knowledge.service.Transaction;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.EvalContext;
import com.top_logic.model.search.expr.KBQuery;
import com.top_logic.model.search.expr.Lambda;
import com.top_logic.model.search.expr.compile.eval.CompiledValue;
import com.top_logic.model.search.expr.compile.eval.Variable;
import com.top_logic.model.search.expr.query.QueryExecutor;

/**
 * Tests comparing a number that is known when the script is executed with a column of another type of
 * number.
 *
 * @see Variable
 */
public class TestNumberArgument extends AbstractSearchExpressionTest {

	private static final String TYPE = "TestSearchExpression:WithDatabaseColumns";

	private static final String INT = "int";

	private static final String LONG = "long";

	private static final String DOUBLE = "double";

	private static final List<String> OPERATORS = List.of(">", ">=", "<", "<=", "==", "!=");

	private static final long UNSAFE = (1L << 53) + 1;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		for (int n = -2; n <= 3; n++) {
			create(Integer.valueOf(n), Long.valueOf(n), Double.valueOf(n));
		}
		create(null, null, null);
		create(Integer.valueOf(Integer.MAX_VALUE), Long.valueOf(UNSAFE), Double.valueOf(1.5));
	}

	private void create(Integer intValue, Long longValue, Double doubleValue) throws Exception {
		TLObject object = newObject(TYPE, "n" + intValue);
		try (Transaction tx = kb().beginTransaction()) {
			object.tUpdateByName(INT, intValue);
			object.tUpdateByName(LONG, longValue);
			object.tUpdateByName(DOUBLE, doubleValue);
			tx.commit();
		}
	}

	/** The result does not depend on whether the database or the memory compares the numbers. */
	public void testResults() throws Exception {
		List<Object> numbers = new ArrayList<>(List.of(1.0, 1.5, -1.5, -0.0, 0.0, 1, 1L, 1f, 1.5f, 1e20, -1e20,
			(double) Integer.MAX_VALUE, (double) UNSAFE, UNSAFE, UNSAFE - 1, Double.NaN,
			Double.POSITIVE_INFINITY));
		numbers.add(null);

		for (String attribute : List.of(INT, LONG, DOUBLE)) {
			for (String operator : OPERATORS) {
				for (Object number : numbers) {
					for (String script : List.of(
						script(value(attribute) + " " + operator + " $number"),
						script("$number " + operator + " " + value(attribute)),
						script("!(" + value(attribute) + " " + operator + " $number)"))) {
						assertEquals(script + " for " + number,
							executeInterpretedAsSet(search(script), number), executeAsSet(search(script), number));
					}
				}
			}
		}
	}

	/** Objects are found, for a whole number and a fraction. */
	public void testMatches() throws Exception {
		assertEquals(3, count(INT, 1.0));
		assertEquals(3, count(INT, 1.5));
		assertEquals(0, count(INT, null));
	}

	private static int count(String attribute, Object number) throws Exception {
		return ((Collection<?>) executeAsSet(search(script(value(attribute) + " > $number")), number)).size();
	}

	/** The database compares a number that can be converted to the type of the column without loss. */
	public void testCondition() throws Exception {
		assertEquals(condition(INT, "1"), build(INT, 1.0));
		assertEquals(condition(INT, "1"), build(INT, 1L));
		assertEquals(condition(LONG, "1"), build(LONG, 1.0));
		assertEquals(condition(LONG, "1"), build(LONG, 1));
		assertEquals(condition(DOUBLE, "1.0"), build(DOUBLE, 1));
		assertEquals(condition(DOUBLE, "1.5"), build(DOUBLE, 1.5));
		assertEquals("false", build(INT, null));

		assertNotCompiled(INT, 1.5);
		assertNotCompiled(INT, 1e20);
		assertNotCompiled(LONG, 1e20);
		assertNotCompiled(INT, -0.0);
		assertNotCompiled(DOUBLE, -0.0);
		assertNotCompiled(DOUBLE, Double.NaN);
		assertNotCompiled(INT, "1");
	}

	private static String condition(String attribute, String number) {
		return "(attribute(context(), WithDatabaseColumns." + attribute + ") > " + number + ")";
	}

	private static void assertNotCompiled(String attribute, Object number) throws Exception {
		try {
			fail("Must be evaluated in memory: " + build(attribute, number));
		} catch (CompiledValue.IncompatibleTypes ex) {
			// Expected.
		}
	}

	private static String build(String attribute, Object number) throws Exception {
		Lambda script = (Lambda) QueryExecutor.compileExpr(kb(), model(),
			search(script(value(attribute) + " > $number")));
		EvalContext context = new EvalContext(kb(), model(), null, null);
		context.defineVar(script.key(), number);
		List<CompiledValue> conditions = ((KBQuery) script.body()).dynamicFilters();
		assertEquals(1, conditions.size());
		return conditions.get(0).buildExpression(context).toString();
	}

	private static String script(String condition) {
		return "number -> all(`" + TYPE + "`).filter(x -> " + condition + ")";
	}

	private static String value(String attribute) {
		return "$x.get(`" + TYPE + "#" + attribute + "`)";
	}

	/** Suite of the tests. */
	public static Test suite() {
		return suite(TestNumberArgument.class);
	}

}
