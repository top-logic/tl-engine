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
import java.util.stream.Stream;

import junit.framework.Test;

import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.knowledge.service.Transaction;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.And;
import com.top_logic.model.search.expr.KBQuery;
import com.top_logic.model.search.expr.Or;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.interpreter.transform.Transformations;
import com.top_logic.model.search.expr.query.QueryExecutor;

/**
 * Tests that the compiled form of a large condition stays small, and that a condition that can be
 * distributed within the limits keeps its database condition.
 * 
 * @see Transformations#MAX_SIMPLIFIED_SIZE
 * @see Transformations#MAX_DISTRIBUTED_SIZE
 */
public class TestConditionGrowth extends AbstractSearchExpressionTest {

	private static final String TYPE = "TestSearchExpression:WithDatabaseColumns";

	private static final String NAME = "name";

	private static final String INT = "int";

	private static final String DOUBLE = "double";

	/** Number of test objects. */
	private static final int OBJECTS = 42;

	/** Number of different names of the test objects. */
	private static final int NAMES = 7;

	/**
	 * Maximum number of nodes of the compiled form of a condition that is too large to be distributed.
	 * 
	 * <p>
	 * It is far below the limits for distributed conditions, since such a condition is not distributed in
	 * part.
	 * </p>
	 */
	private static final int MAX_KEPT_SIZE = 10_000;

	/** A condition of few groups is distributed completely. */
	public void testBelowLimit() throws Exception {
		SearchExpression compiled = compileFunction(groups(6, 2, TestConditionGrowth::databaseCondition));

		assertFalse(containsOrAnd(compiled));
		assertEquals(630, size(compiled));
	}

	/**
	 * The largest conditions that are distributed completely: with one more group, the limit is
	 * exceeded.
	 */
	public void testLargestDistributed() throws Exception {
		assertEquals(327670, size(compileFunction(groups(15, 2, TestConditionGrowth::databaseCondition))));
		assertKept(compileFunction(groups(16, 2, TestConditionGrowth::databaseCondition)));

		assertNotNull(distributed(groups(11, 2, TestConditionGrowth::condition)));
		assertNull(distributed(groups(12, 2, TestConditionGrowth::condition)));
	}

	/**
	 * The parts of a condition the database can evaluate are found, even if each alternative has to be
	 * combined with each other one.
	 */
	public void testDatabaseCondition() throws Exception {
		String query = query(groups(6, 2, TestConditionGrowth::condition));

		// Groups 0 and 3 can be evaluated by the database completely, each other one has a single
		// condition for the database.
		String expected = and(and(and(
			alternatives("int > 0", "int > 21", "double < 20.0", "int > 1", "int > 22", "double < 7.0"),
			alternatives("double < 5.0", "int > 21", "double < 20.0", "int > 1", "int > 22", "double < 7.0")),
			alternatives("int > 0", "int > 21", "double < 20.0", "double < 35.0", "int > 22", "double < 7.0")),
			alternatives("double < 5.0", "int > 21", "double < 20.0", "double < 35.0", "int > 22", "double < 7.0"));
		assertTrue(query, query.endsWith(", " + expected + ")"));
	}

	/** Alternatives of several conditions. */
	public void testAlternatives() throws Exception {
		SearchExpression compiled = compileFunction(groups(24, 2, TestConditionGrowth::databaseCondition));
		assertTrue(containsOrAnd(compiled));
		assertKept(compiled);

		assertKept(compileFilter(groups(9, 4, TestConditionGrowth::databaseCondition)));
		assertKept(compileFilter(groups(12, 4, TestConditionGrowth::databaseCondition)));
		assertKept(compileFilter(groups(9, 4, TestConditionGrowth::condition)));
		assertKept(compileFilter(groups(12, 4, TestConditionGrowth::condition)));
	}

	/** The negation of an <code>and</code> is an <code>or</code>. */
	public void testNegation() throws Exception {
		assertKept(compileFunction(negatedGroups(24, TestConditionGrowth::databaseCondition)));
		assertKept(compileFilter(negatedGroups(24, TestConditionGrowth::databaseCondition)));
		assertKept(compileFilter(negatedGroups(24, TestConditionGrowth::condition)));
	}

	/** An <code>if</code> with boolean branches is replaced by <code>and</code> and <code>or</code>. */
	public void testNestedIf() throws Exception {
		assertKept(compileFilter(nestedIf(0, 24, TestConditionGrowth::databaseCondition)));
		assertKept(compileFilter(nestedIf(0, 24, TestConditionGrowth::condition)));
	}

	/**
	 * The compiled form of a condition has the same result as the condition, whether it is distributed
	 * completely or not.
	 */
	public void testResults() throws Exception {
		createObjects();

		assertSameResult(true, groups(4, 2, TestConditionGrowth::condition));
		assertSameResult(true, groups(6, 2, TestConditionGrowth::condition));
		assertSameResult(true, groups(8, 2, TestConditionGrowth::condition));
		assertSameResult(true, groups(11, 2, TestConditionGrowth::condition));
		assertSameResult(false, groups(12, 2, TestConditionGrowth::condition));
		assertSameResult(false, groups(9, 4, TestConditionGrowth::condition));
	}

	/** The database evaluates conditions that are passed to it completely, whatever their size. */
	public void testCompletelyInDatabase() throws Exception {
		createObjects();

		for (int count : new int[] { 5, 8, 15, 30 }) {
			assertDatabaseResult(join(" or ", count, TestConditionGrowth::range));
			assertDatabaseResult(join(" and ", count, n -> "!" + range(n)));
			assertDatabaseResult("!(" + join(" and ", count, n -> "!" + range(n)) + ")");
			assertDatabaseResult(join(" and ", count, TestConditionGrowth::alternative));
		}
	}

	/** <code>(int > n and int < m)</code>, each range contains a single number. */
	private static String range(int n) {
		return "(" + value(INT) + " > " + n + " and " + value(INT) + " < " + (n + 2) + ")";
	}

	/** <code>(int < n or double > m)</code> */
	private static String alternative(int n) {
		return "(" + value(INT) + " < " + (OBJECTS - 5 - n) + " or " + value(DOUBLE) + " > " + (10 + n) + ")";
	}

	private void assertDatabaseResult(String condition) throws Exception {
		KBQuery query = (KBQuery) compileFilter(condition);
		assertEquals(List.of(), query.unrestricted().filters());
		assertSameResult(filter(condition));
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

	/**
	 * @param distributed
	 *        Whether the condition is small enough to be distributed to find the parts for the database.
	 */
	private void assertSameResult(boolean distributed, String condition) throws Exception {
		assertEquals(distributed, query(condition).contains(attribute(INT)));
		assertSameResult(filter(condition));
	}

	private static void assertKept(SearchExpression compiled) {
		int size = size(compiled);
		assertTrue("Too large: " + size, size <= MAX_KEPT_SIZE);
	}

	private static SearchExpression compileFunction(String condition) throws Exception {
		return QueryExecutor.compileExpr(kb(), model(), search("x -> " + condition));
	}

	private static SearchExpression compileFilter(String condition) throws Exception {
		return QueryExecutor.compileExpr(kb(), model(), search(filter(condition)));
	}

	private static SearchExpression distributed(String condition) throws Exception {
		return Transformations.distribute(QueryExecutor.resolve(search("x -> " + condition)));
	}

	/** The query for the objects matching the given condition. */
	private static String query(String condition) throws Exception {
		return ((KBQuery) compileFilter(condition)).query().toString();
	}

	private static String and(String left, String right) {
		return "(" + left + " && " + right + ")";
	}

	/** The text of an <code>or</code> in a query, each condition starts with the name of its attribute. */
	private static String alternatives(String... conditions) {
		return Stream.of(conditions)
			.map(condition -> condition.split(" ", 2))
			.map(parts -> "(" + attribute(parts[0]) + " " + parts[1] + ")")
			.reduce((left, right) -> "(" + left + " || " + right + ")")
			.get();
	}

	/** The text of an attribute access in a query. */
	private static String attribute(String name) {
		return "attribute(context(), WithDatabaseColumns." + name + ")";
	}

	private static String filter(String condition) {
		return "all(`" + TYPE + "`).filter(x -> " + condition + ")";
	}

	private static int size(SearchExpression expr) {
		return 1 + expr.parts().stream().mapToInt(TestConditionGrowth::size).sum();
	}

	/** Whether the given expression contains a place that is not distributed. */
	private static boolean containsOrAnd(SearchExpression expr) {
		return expr instanceof Or or && or.right() instanceof And
			|| expr.parts().stream().anyMatch(TestConditionGrowth::containsOrAnd);
	}

	/** <code>(c0 and c1) or (c2 and c3) or ...</code> */
	private static String groups(int count, int size, IntFunction<String> conditions) {
		return join(" or ", count, n -> group(" and ", n, size, conditions));
	}

	/** <code>!((c0 or c1) and (c2 or c3) and ...)</code> */
	private static String negatedGroups(int count, IntFunction<String> conditions) {
		return "!(" + join(" and ", count, n -> group(" or ", n, 2, conditions)) + ")";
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
