/*
 * SPDX-FileCopyrightText: 2027 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.compile;

import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Random;

import junit.framework.Test;

import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.knowledge.service.Transaction;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.KBQuery;
import com.top_logic.model.search.expr.Lambda;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.compile.transform.FilterCompiler;
import com.top_logic.model.search.expr.query.QueryExecutor;

/**
 * Compares the result of random filters evaluated with the help of the database with the evaluation in
 * memory.
 * 
 * <p>
 * The conditions combine comparisons that can be evaluated by the database with others, in
 * <code>and</code>, <code>or</code>, negations and <code>if</code>. There are objects without a value
 * in each of the columns.
 * </p>
 * 
 * @see FilterCompiler
 */
public class TestRandomConditions extends AbstractSearchExpressionTest {

	private static final String TYPE = "TestSearchExpression:WithDatabaseColumns";

	private static final String NAME = "name";

	private static final String INT = "int";

	private static final String DOUBLE = "double";

	private static final int SEED = 31063;

	private static final int SCRIPTS = 4000;

	/** Maximum nesting of the conditions. */
	private static final int DEPTH = 4;

	/** Values of the variable <code>v</code> that is used in the conditions. */
	private static final List<Object> ARGUMENTS = Arrays.asList(2.0, 1.5, 3, null);

	/** Value of the variable <code>w</code> that is used in the conditions. */
	private static final String TEXT_ARGUMENT = "n1";

	/** Values of the columns. */
	private static final Integer[] NUMBERS = { null, 0, 1, 2, 3, 4 };

	private final Random _random = new Random(SEED);

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		try (Transaction tx = kb().beginTransaction()) {
			for (Integer intValue : NUMBERS) {
				for (Integer doubleValue : NUMBERS) {
					TLObject object = newObject(TYPE, "n" + (intValue == null ? 1 : intValue % 3));
					object.tUpdateByName(INT, intValue);
					object.tUpdateByName(DOUBLE, doubleValue == null ? null : Double.valueOf(doubleValue));
				}
			}
			tx.commit();
		}
	}

	/** The database excludes no object that fulfills the condition. */
	public void testResults() throws Exception {
		int inDatabase = 0;
		int preselected = 0;
		int deciding = 0;
		for (int n = 0; n < SCRIPTS; n++) {
			String script = "v -> w -> all(`" + TYPE + "`).filter(x -> " + condition(_random.nextInt(DEPTH + 1)) + ")";
			Object argument = ARGUMENTS.get(_random.nextInt(ARGUMENTS.size()));

			Collection<?> expected = (Collection<?>) executeInterpretedAsSet(search(script), argument, TEXT_ARGUMENT);
			assertEquals(script + " for " + argument, expected, executeAsSet(search(script), argument, TEXT_ARGUMENT));

			if (!expected.isEmpty() && expected.size() < NUMBERS.length * NUMBERS.length) {
				deciding++;
			}
			SearchExpression compiled = QueryExecutor.compileExpr(kb(), model(), search(script));
			while (compiled instanceof Lambda function) {
				compiled = function.body();
			}
			if (compiled instanceof KBQuery query && !query.conditions().isEmpty()) {
				if (query.unrestricted().filters().isEmpty()) {
					inDatabase++;
				} else {
					preselected++;
				}
			}
		}
		assertTrue("Evaluated by the database: " + inDatabase, inDatabase > SCRIPTS / 10);
		assertTrue("Pre-selected by the database: " + preselected, preselected > SCRIPTS / 10);
		assertTrue("Neither no nor all objects found: " + deciding, deciding > SCRIPTS / 3);
	}

	/** A condition has the same value after its simplification, also if it is no boolean. */
	public void testValues() throws Exception {
		Collection<?> objects = (Collection<?>) executeAsSet(search("all(`" + TYPE + "`)"));
		for (int n = 0; n < SCRIPTS; n++) {
			SearchExpression script = search("v -> w -> x -> " + condition(_random.nextInt(DEPTH)));
			Object argument = ARGUMENTS.get(_random.nextInt(ARGUMENTS.size()));
			QueryExecutor interpreted = QueryExecutor.interpret(kb(), model(), script);
			QueryExecutor compiled = QueryExecutor.compile(kb(), model(), script);
			for (Object object : objects) {
				assertEquals(script + " for " + argument + ", " + object,
					interpreted.execute(argument, TEXT_ARGUMENT, object),
					compiled.execute(argument, TEXT_ARGUMENT, object));
			}
		}
	}

	/** The value of an <code>or</code> is the one of the first operand that counts as true. */
	public void testOrValue() throws Exception {
		assertValue("text", "$a || ($b && $c)");
		assertValue(true, "!(!($a || $b))");
		assertValue(true, "if($a || $b, true, false)");
		assertValue(true, "if($a, true, $b && $c)");
	}

	private static void assertValue(Object expected, String expression) throws Exception {
		SearchExpression script = search("a -> b -> c -> " + expression);
		assertEquals(expected, QueryExecutor.interpret(kb(), model(), script).execute("text", true, true));
		assertEquals(expected, QueryExecutor.compile(kb(), model(), script).execute("text", true, true));
	}

	private String condition(int depth) {
		if (depth == 0) {
			return comparison();
		}
		return switch (_random.nextInt(8)) {
			case 0, 1 -> "(" + condition(depth - 1) + " and " + condition(depth - 1) + ")";
			case 2, 3, 4 -> "(" + condition(depth - 1) + " or " + condition(depth - 1) + ")";
			case 5, 6 -> "!(" + condition(depth - 1) + ")";
			default -> "if(" + condition(depth - 1) + ", " + branch(depth - 1) + ", " + branch(depth - 1) + ")";
		};
	}

	/** A branch of an <code>if</code>. */
	private String branch(int depth) {
		return _random.nextInt(4) == 0 ? String.valueOf(_random.nextBoolean()) : condition(depth);
	}

	private String comparison() {
		int number = _random.nextInt(5);
		String operator = List.of(">", ">=", "<", "<=", "==", "!=").get(_random.nextInt(6));
		return switch (_random.nextInt(16)) {
			case 0, 1, 2 -> value(INT) + " " + operator + " " + number;
			case 3, 4 -> value(DOUBLE) + " " + operator + " " + number + ".5";
			case 5 -> value(NAME) + " == 'n" + number + "'";
			case 6 -> value(DOUBLE) + " == null";
			case 7 -> value(INT) + " " + operator + " $v";
			case 8 -> value(NAME) + " == $w";
			// Evaluated in memory:
			case 9 -> "(" + value(NAME) + " + 'x') == 'n" + number + "x'";
			case 10 -> "(" + value(INT) + " + 1) " + operator + " " + number;
			case 11 -> value(DOUBLE) + ".isEmpty()";
			case 12 -> "compare(" + value(INT) + ", " + number + ")";
			case 13 -> "if(" + value(INT) + " > " + number + ", " + _random.nextBoolean() + ", "
				+ _random.nextBoolean() + ")";
			// No boolean:
			case 14 -> value(List.of(NAME, INT, DOUBLE).get(number % 3));
			default -> "(" + value(INT) + " + " + value(DOUBLE) + ") " + operator + " " + number;
		};
	}

	private static String value(String attribute) {
		return "$x.get(`" + TYPE + "#" + attribute + "`)";
	}

	/** Suite of the tests. */
	public static Test suite() {
		return suite(TestRandomConditions.class);
	}

}
