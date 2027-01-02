/*
 * SPDX-FileCopyrightText: 2027 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.compile;

import java.util.Collection;
import java.util.List;
import java.util.function.IntFunction;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import junit.framework.Test;

import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.knowledge.service.Transaction;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.EvalContext;
import com.top_logic.model.search.expr.Filter;
import com.top_logic.model.search.expr.KBQuery;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.interpreter.transform.Transformations;
import com.top_logic.model.search.expr.query.QueryExecutor;

/**
 * Tests that the compiled form of a large condition stays small, and that the database evaluates as
 * much of it as possible.
 * 
 * @see Transformations#MAX_SIMPLIFIED_SIZE
 */
public class TestConditionGrowth extends AbstractSearchExpressionTest {

	private static final String TYPE = "TestSearchExpression:WithDatabaseColumns";

	private static final String NAME = "name";

	private static final String INT = "int";

	private static final String DOUBLE = "double";

	/** Number of test objects. */
	private static final int OBJECTS = 42;

	/** Numbers of groups in the tested conditions. */
	private static final int[] COUNTS = { 5, 15, 30 };

	/** Maximum depth of <code>if</code>s in conditions that are replaced. */
	private static final int LARGEST_DEPTH = 8;

	/** Number of different names of the test objects. */
	private static final int NAMES = 7;

	/**
	 * Maximum number of comparisons in the query for a condition with a nested <code>if</code>. The
	 * comparison with a text has two parameters.
	 */
	private static final int MAX_COMPARISONS = 1_000;

	/**
	 * The database evaluates a condition without a part for the memory completely, in the form it is
	 * written.
	 */
	public void testCompletelyInDatabase() throws Exception {
		createObjects();

		for (int count : COUNTS) {
			assertDatabaseResult(2 * count, join(" or ", count, TestConditionGrowth::range));
			assertDatabaseResult(2 * count, join(" and ", count, n -> "!" + range(n)));
			assertDatabaseResult(2 * count, "!(" + join(" and ", count, n -> "!" + range(n)) + ")");
			assertDatabaseResult(2 * count, join(" and ", count, TestConditionGrowth::alternative));
			assertDatabaseResult(4 * count, groups(count, 4, TestConditionGrowth::databaseCondition));
		}
	}

	/**
	 * The database selects the objects that may fulfill the condition, if it cannot evaluate each part.
	 */
	public void testPreselection() throws Exception {
		createObjects();

		for (int count : COUNTS) {
			// Every third condition is evaluated in memory.
			assertPreselectedResult(2 * count - 2 * count / 3, groups(count, 2, TestConditionGrowth::condition));
			assertPreselectedResult(4 * count - 4 * count / 3, groups(count, 4, TestConditionGrowth::condition));
			// A single one.
			assertPreselectedResult(2 * count - 1,
				groups(count, 2, n -> n == 1 ? condition(2) : databaseCondition(n)));
		}
	}

	/** The form of the pre-selection. */
	public void testPreselectedCondition() throws Exception {
		KBQuery query = unrestricted(groups(3, 2, TestConditionGrowth::condition));

		String expected = "(((" + compared("int > 0") + " && " + compared("double < 5.0") + ") || "
			+ compared("int > 21") + ") || " + compared("double < 20.0") + ")";
		assertTrue(query.query().toString(), query.query().toString().endsWith(", " + expected + ")"));
	}

	/** An alternative that the database cannot evaluate at all does not allow a pre-selection. */
	public void testNoPreselection() throws Exception {
		assertEquals(0, comparisons(compileFilter(databaseCondition(0) + " or " + condition(2))));
	}

	/** An <code>if</code> with boolean branches is replaced by <code>and</code> and <code>or</code>. */
	public void testNestedIf() throws Exception {
		createObjects();

		assertDatabaseResult(3 * 24 - 1, nestedIf(0, 24, TestConditionGrowth::databaseCondition));
		assertPreselectedResult(3 * 24 - 1 - 24, nestedIf(0, 24, TestConditionGrowth::condition));
	}

	/** Each <code>if</code> in the condition of another one doubles the size up to the limit. */
	public void testIfInCondition() throws Exception {
		createObjects();

		assertDatabaseResult(3 * (1 << LARGEST_DEPTH) - 2, ifInCondition(LARGEST_DEPTH));
		assertTrue(3 * (1 << LARGEST_DEPTH) - 2 < MAX_COMPARISONS);
		String tooLarge = ifInCondition(LARGEST_DEPTH + 1);
		assertEquals(0, comparisons(compileFilter(tooLarge)));
		assertSameResult(filter(tooLarge));
	}

	/** <code>(int > n and int < m)</code>, each range contains a single number. */
	private static String range(int n) {
		return "(" + value(INT) + " > " + n + " and " + value(INT) + " < " + (n + 2) + ")";
	}

	/** <code>(int < n or double > m)</code> */
	private static String alternative(int n) {
		return "(" + value(INT) + " < " + (OBJECTS - 5 - n) + " or " + value(DOUBLE) + " > " + (10 + n) + ")";
	}

	private void assertDatabaseResult(int comparisons, String condition) throws Exception {
		KBQuery query = unrestricted(condition);
		assertEquals("No evaluation in memory.", List.of(), query.filters());
		assertEquals(KBQuery.Execution.DATABASE,
			((KBQuery) compileFilter(condition)).getExecution(new EvalContext(kb(), model(), null, null)));
		assertEquals(comparisons, comparisons(query));
		assertSameResult(filter(condition));
	}

	private void assertPreselectedResult(int comparisons, String condition) throws Exception {
		KBQuery query = unrestricted(condition);
		assertEquals(1, query.filters().size());
		assertEquals(comparisons, comparisons(query));
		assertSameResult(filter(condition));
	}

	/** The query for a user who may read all values. */
	private static KBQuery unrestricted(String condition) throws Exception {
		return ((KBQuery) compileFilter(condition)).unrestricted();
	}

	/** The number of comparisons the database evaluates, without the tests for missing values. */
	private static int comparisons(SearchExpression query) {
		SearchExpression base = query;
		while (base instanceof Filter filter) {
			base = filter.base();
		}
		return ((KBQuery) base).query().toString().split("(?<!isNull )attribute\\(", -1).length - 1;
	}

	private static void assertSameResult(String script) throws Exception {
		Object expected = executeInterpretedAsSet(search(script));
		int matches = ((Collection<?>) expected).size();
		assertTrue("The condition must decide: " + matches, matches > 0 && matches < OBJECTS);
		assertEquals(expected, executeAsSet(search(script)));
	}

	private void createObjects() throws Exception {
		for (int n = 0; n < OBJECTS; n++) {
			TLObject object = newObject(TYPE, name(n));
			try (Transaction tx = kb().beginTransaction()) {
				object.tUpdateByName(INT, Integer.valueOf(n));
				object.tUpdateByName(DOUBLE, Double.valueOf(n * 11 % OBJECTS));
				tx.commit();
			}
		}
	}

	private static SearchExpression compileFilter(String condition) throws Exception {
		return QueryExecutor.compileExpr(kb(), model(), search(filter(condition)));
	}

	/** The text of a comparison in a query, the given one starts with the name of the attribute. */
	private static String compared(String comparison) {
		String[] parts = comparison.split(" ", 2);
		return "(attribute(context(), WithDatabaseColumns." + parts[0] + ") " + parts[1] + ")";
	}

	private static String filter(String condition) {
		return "all(`" + TYPE + "`).filter(x -> " + condition + ")";
	}

	/** <code>(c0 and c1) or (c2 and c3) or ...</code> */
	private static String groups(int count, int size, IntFunction<String> conditions) {
		return join(" or ", count, n -> group(" and ", n, size, conditions));
	}

	private static String group(String operator, int n, int size, IntFunction<String> conditions) {
		return "(" + join(operator, size, i -> conditions.apply(n * size + i)) + ")";
	}

	/** <code>if(c0, !c1, if(c2, !c3, ...))</code> */
	private static String nestedIf(int n, int depth, IntFunction<String> conditions) {
		return n == depth ? "false"
			: "if(" + conditions.apply(2 * n) + ", !(" + conditions.apply(2 * n + 1) + "), "
				+ nestedIf(n + 1, depth, conditions) + ")";
	}

	/** <code>if(if(if(c0, !c1, !c2), !c3, !c4), ...)</code> */
	private static String ifInCondition(int depth) {
		return depth == 0 ? databaseCondition(0)
			: "if(" + ifInCondition(depth - 1) + ", !(" + databaseCondition(2 * depth - 1) + "), !("
				+ databaseCondition(2 * depth) + "))";
	}

	private static String join(String operator, int count, IntFunction<String> operands) {
		return IntStream.range(0, count).mapToObj(operands).collect(Collectors.joining(operator));
	}

	/** The n-th condition, every third one cannot be evaluated by the database. */
	private static String condition(int n) {
		return n % 3 == 2 ? "(" + value(NAME) + " + 'x') == '" + name(n) + "x'" : databaseCondition(n);
	}

	/** The n-th condition that can be evaluated by the database. */
	private static String databaseCondition(int n) {
		return switch (n % 3) {
			case 0 -> value(INT) + " > " + n * 7 % 41;
			case 1 -> value(DOUBLE) + " < " + n * 5 % 43;
			default -> value(NAME) + " == '" + name(n) + "'";
		};
	}

	private static String value(String attribute) {
		return "$x.get(`" + TYPE + "#" + attribute + "`)";
	}

	private static String name(int n) {
		return "n" + n % NAMES;
	}

	/** Suite of the tests. */
	public static Test suite() {
		return suite(TestConditionGrowth.class);
	}

}
