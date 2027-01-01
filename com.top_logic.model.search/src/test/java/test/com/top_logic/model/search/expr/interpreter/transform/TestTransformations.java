/*
 * SPDX-FileCopyrightText: 2013 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.model.search.expr.interpreter.transform;

import static com.top_logic.model.search.expr.SearchExpressionFactory.*;

import java.util.Collections;

import junit.framework.TestCase;

import com.top_logic.model.search.expr.CompareKind;
import com.top_logic.model.search.expr.Filter;
import com.top_logic.model.search.expr.Lambda;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.Union;
import com.top_logic.model.search.expr.Var;
import com.top_logic.model.search.expr.interpreter.DefResolver;
import com.top_logic.model.search.expr.interpreter.transform.Transformations;

/**
 * Test case for {@link Transformations}.
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
@SuppressWarnings("javadoc")
public class TestTransformations extends TestCase {

	private static final SearchExpression EMPTY = literal(Collections.emptySet());

	private static final SearchExpression EMPTY_LIST = literal(Collections.emptyList());

	private static final SearchExpression TRUE = literal(true);

	private static final SearchExpression FALSE = literal(false);

	/** Values of unknown type. */
	private static final SearchExpression A = var("a");

	private static final SearchExpression B = var("b");

	private static final SearchExpression C = var("c");

	/** A boolean expression. */
	private static final SearchExpression EQ = isEqual(A, B);

	public void testEmptyUnion() {
		assertSimplified(A, union(A, EMPTY));
		assertSimplified(A, union(EMPTY, A));
		assertUnchanged(union(A, EMPTY_LIST));
		assertUnchanged(union(EMPTY_LIST, A));
	}

	public void testEmptyIntersection() {
		assertSimplified(EMPTY, intersection(A, EMPTY));
		assertSimplified(EMPTY, intersection(EMPTY, A));
		assertUnchanged(intersection(A, EMPTY_LIST));
		assertUnchanged(intersection(EMPTY_LIST, A));
	}

	public void testLiteralFilter() {
		assertSimplified(A, filter(A, lambda("x", TRUE)));
		assertSimplified(EMPTY, filter(A, lambda("x", FALSE)));
		assertUnchanged(filter(A, lambda("x", literal("true"))));
		assertUnchanged(filter(A, lambda("x", literal(null))));
		assertUnchanged(filter(A, B));
	}

	public void testEmptyFilter() {
		assertSimplified(EMPTY, filter(EMPTY, A));
		assertUnchanged(filter(EMPTY_LIST, A));
	}

	public void testLiteralIfElse() {
		assertSimplified(A, ifElse(TRUE, A, B));
		assertSimplified(B, ifElse(FALSE, A, B));
		assertUnchanged(ifElse(literal(null), A, B));
	}

	public void testBooleanIfElse() {
		// The disjunction created first is distributed: or(and(a, b1), and(not(a), b2)).
		assertSimplified(and(or(and(C, EQ), not(C)), or(and(C, EQ), not(EQ))), ifElse(C, EQ, not(EQ)));
		assertSimplified(and(or(C, not(C)), C), ifElse(C, TRUE, FALSE));
	}

	public void testBooleanIfElseNotMatching() {
		assertUnchanged(ifElse(C, EQ, A));
		assertUnchanged(ifElse(C, A, EQ));
		// The result of this comparison may be null.
		assertUnchanged(ifElse(C, EQ, compareOp(CompareKind.GT, A, B)));
	}

	public void testLiteralAnd() {
		assertSimplified(FALSE, and(FALSE, A));
		assertSimplified(FALSE, and(A, FALSE));
		assertSimplified(A, and(TRUE, A));
		assertSimplified(A, and(A, TRUE));
		assertUnchanged(and(literal(null), A));
		assertUnchanged(and(A, literal(null)));
	}

	public void testLiteralOr() {
		assertSimplified(A, or(FALSE, A));
		assertSimplified(A, or(A, FALSE));
		assertSimplified(TRUE, or(TRUE, A));
		assertSimplified(TRUE, or(A, TRUE));
		assertUnchanged(or(literal(null), A));
		assertUnchanged(or(A, literal(null)));
	}

	public void testLiteralNot() {
		assertSimplified(FALSE, not(TRUE));
		assertSimplified(TRUE, not(FALSE));
		assertUnchanged(not(literal(null)));
		assertUnchanged(not(literal("a")));
		assertUnchanged(not(A));
	}

	public void testDuplicateNot() {
		assertSimplified(EQ, not(not(EQ)));
		assertSimplified(TRUE, not(not(TRUE)));
		assertUnchanged(not(not(A)));
		assertUnchanged(not(not(compareOp(CompareKind.GT, A, B))));
	}

	public void testDistributeNot() {
		assertSimplified(or(not(A), not(B)), not(and(A, B)));
		assertSimplified(and(not(A), not(B)), not(or(A, B)));
		assertUnchanged(not(A));
		assertUnchanged(not(ifElse(A, B, C)));
	}

	public void testDistributeOrAnd() {
		assertSimplified(and(or(A, B), or(A, C)), or(A, and(B, C)));
		// The order of evaluation would change.
		assertUnchanged(or(and(A, B), C));
		assertUnchanged(and(A, or(B, C)));
	}

	public void testDistributeLeftAnd() {
		assertEquals(and(or(A, C), or(B, C)).toString(), Transformations.distribute(or(and(A, B), C)).toString());
		// All other rules are applied, too.
		assertEquals(and(or(A, C), or(B, C)).toString(),
			Transformations.distribute(or(and(and(A, TRUE), B), C)).toString());

		assertNull(Transformations.distribute(or(A, and(B, C))));
		assertNull(Transformations.distribute(and(A, TRUE)));
		assertNull(Transformations.distribute(and(or(A, B), C)));
	}

	/** A condition is distributed completely, or not at all, if it would become too large. */
	public void testMaxSize() {
		SearchExpression two = ofSize(2);
		SearchExpression three = ofSize(3);

		// The result has 2 * size + 1 + 2 + 3 nodes.
		SearchExpression large = ofSize((Transformations.MAX_SIMPLIFIED_SIZE - 6) / 2);
		assertSimplified(and(or(large, A), or(large, two)), or(large, and(A, two)));
		assertUnchanged(or(large, and(A, three)));

		// The result has 3 * size + 12 nodes.
		SearchExpression condition = ofSize((Transformations.MAX_SIMPLIFIED_SIZE - 12) / 3);
		assertSimplified(and(or(and(condition, not(A)), not(condition)), or(and(condition, not(A)), not(B))),
			ifElse(condition, not(A), not(B)));
		assertUnchanged(ifElse(condition, EQ, not(B)));

		SearchExpression filterPart = ofSize((Transformations.MAX_DISTRIBUTED_SIZE - 6) / 2);
		assertEquals(and(or(A, filterPart), or(two, filterPart)).toString(),
			Transformations.distribute(or(and(A, two), filterPart)).toString());
		assertNull(Transformations.distribute(or(and(A, three), filterPart)));

		// The limit applies to the whole condition.
		assertUnchanged(and(or(A, and(B, C)), or(large, and(A, B))));
		// Another condition is not affected.
		assertSimplified(filter(or(large, and(A, three)), lambda("x", and(or(A, B), or(A, C)))),
			filter(or(large, and(A, three)), lambda("x", or(A, and(B, C)))));
	}

	/** An expression with the given number of nodes that no rule matches. */
	private static SearchExpression ofSize(int size) {
		return list(Collections.nCopies(size - 1, A).toArray(SearchExpression[]::new));
	}

	public void testPulloutUnionFromFilter() {
		SearchExpression f = lambda("x", A);
		assertSimplified(union(filter(A, f), filter(B, f)), filter(union(A, B), f));
		assertSimplified(union(filter(A, C), filter(B, C)), filter(union(A, B), C));
		assertUnchanged(filter(intersection(A, B), f));
		assertUnchanged(union(filter(A, f), B));
	}

	/** The rules are applied in all parts and until none matches. */
	public void testNested() {
		assertSimplified(call(lambda("x", A), union(B, C)),
			call(lambda("x", ifElse(not(not(TRUE)), union(A, EMPTY), B)), union(union(EMPTY, B), filter(C, lambda("y", TRUE)))));
		assertSimplified(union(filter(A, B), union(filter(A, C), filter(B, C))),
			union(filter(A, B), filter(union(A, union(B, EMPTY)), C)));
	}

	/** Variables stay bound, although a function is used more than once. */
	public void testVariablesStayBound() {
		Lambda expr = (Lambda) DefResolver.resolve(
			lambda("s", filter(union(var("s"), singleton(var("s"))), lambda("x", isEqual(var("x"), var("s"))))));

		Lambda result = (Lambda) Transformations.simplify(expr);

		assertSame(expr.key(), result.key());
		assertFalse(DefResolver.usesOuterVariables(result));
		Union union = (Union) result.body();
		assertSame(expr.key(), ((Var) ((Filter) union.left()).base()).key());
		assertSame(((Filter) union.left()).function(), ((Filter) union.right()).function());
	}

	private static void assertSimplified(SearchExpression expected, SearchExpression expr) {
		String before = expr.toString();
		assertEquals(expected.toString(), Transformations.simplify(expr).toString());
		assertEquals("The given expression does not change.", before, expr.toString());
	}

	private static void assertUnchanged(SearchExpression expr) {
		assertSame(expr, Transformations.simplify(expr));
	}

}
