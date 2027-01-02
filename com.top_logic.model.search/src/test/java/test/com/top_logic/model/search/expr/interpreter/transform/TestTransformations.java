/*
 * SPDX-FileCopyrightText: 2013 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.model.search.expr.interpreter.transform;

import static com.top_logic.model.search.expr.SearchExpressionFactory.*;

import java.util.Collections;
import java.util.List;

import junit.framework.TestCase;

import com.top_logic.model.TLClass;
import com.top_logic.model.TLModule;
import com.top_logic.model.impl.TLModelImpl;
import com.top_logic.model.search.expr.CompareKind;
import com.top_logic.model.search.expr.Filter;
import com.top_logic.model.search.expr.Lambda;
import com.top_logic.model.search.expr.Literal;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.Singleton;
import com.top_logic.model.search.expr.Union;
import com.top_logic.model.search.expr.Var;
import com.top_logic.model.search.expr.interpreter.DefResolver;
import com.top_logic.model.search.expr.interpreter.transform.Transformations;
import com.top_logic.model.util.TLModelUtil;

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

	/** A list that may contain duplicates. */
	private static final SearchExpression LIST = list(A, B);

	/** A list without duplicates whose filters can be evaluated by the database. */
	private static final SearchExpression QUERY = all(type());

	/** A boolean expression. */
	private static final SearchExpression EQ = isEqual(A, B);

	/** A union is a set, also if only one operand has elements. */
	public void testEmptyUnion() {
		SearchExpression set = intersection(A, B);
		for (SearchExpression empty : List.of(EMPTY, EMPTY_LIST)) {
			assertSimplified(set, union(set, empty));
			assertSimplified(set, union(empty, set));
			assertSimplified(EMPTY, union(empty, EMPTY_LIST));
			for (SearchExpression other : List.of(A, LIST, QUERY)) {
				assertUnchanged(union(other, empty));
				assertUnchanged(union(empty, other));
			}
		}
	}

	/** Operands of a set operation are only used as collection without duplicates. */
	public void testEmptyUnionInSetOperation() {
		for (SearchExpression other : List.of(A, LIST, QUERY)) {
			assertSimplified(union(other, B), union(union(other, EMPTY), B));
			assertSimplified(union(B, other), union(B, union(EMPTY, other)));
			assertSimplified(intersection(other, B), intersection(union(other, EMPTY), B));
			assertSimplified(union(filter(other, C), B), union(filter(union(other, EMPTY), C), B));
		}
	}

	/** Duplicates in the base of a filter are kept. */
	public void testEmptyUnionInFilter() {
		assertSimplified(filter(QUERY, C), filter(union(QUERY, EMPTY), C));
		assertSimplified(filter(filter(QUERY, B), C), filter(union(EMPTY, filter(QUERY, B)), C));
		assertUnchanged(filter(union(A, EMPTY), C));
		assertUnchanged(filter(union(LIST, EMPTY), C));
	}

	/** Only a collection counts as true, if it has elements. */
	public void testEmptyUnionInCondition() {
		assertSimplified(not(LIST), not(union(LIST, EMPTY)));
		assertSimplified(and(LIST, B), and(filter(LIST, lambda("x", TRUE)), B));
		assertUnchanged(not(union(A, EMPTY)));
		assertUnchanged(not(filter(A, lambda("x", TRUE))));
		// The value of the operand may be the result.
		assertUnchanged(or(union(LIST, EMPTY), B));
	}

	public void testEmptyIntersection() {
		for (SearchExpression empty : List.of(EMPTY, EMPTY_LIST)) {
			assertSimplified(EMPTY, intersection(A, empty));
			assertSimplified(EMPTY, intersection(empty, A));
		}
	}

	/** The result of a filter is a list. */
	public void testLiteralFilter() {
		SearchExpression all = lambda("x", TRUE);
		assertSimplified(LIST, filter(LIST, all));
		assertSimplified(QUERY, filter(QUERY, all));
		assertSimplified(filter(A, B), filter(filter(A, all), B));
		assertSimplified(union(A, B), union(filter(A, all), B));
		assertUnchanged(filter(A, all));
		assertUnchanged(filter(union(A, B), all));

		assertSimplified(EMPTY_LIST, filter(A, lambda("x", FALSE)));
		assertUnchanged(filter(A, lambda("x", literal("true"))));
		assertUnchanged(filter(A, lambda("x", literal(null))));
		assertUnchanged(filter(A, B));
	}

	public void testEmptyFilter() {
		assertSimplified(EMPTY_LIST, filter(EMPTY, A));
		assertSimplified(EMPTY_LIST, filter(EMPTY_LIST, A));
	}

	public void testLiteralIfElse() {
		assertSimplified(A, ifElse(TRUE, A, B));
		assertSimplified(B, ifElse(FALSE, A, B));
		assertUnchanged(ifElse(literal(null), A, B));
	}

	public void testBooleanIfElse() {
		assertSimplified(or(and(C, EQ), and(not(C), not(EQ))), ifElse(C, EQ, not(EQ)));
		assertSimplified(and(C, EQ), ifElse(C, EQ, FALSE));
		assertSimplified(not(C), ifElse(C, FALSE, TRUE));
		// The result is a boolean, whatever the value of the condition is.
		assertSimplified(not(not(C)), ifElse(C, TRUE, FALSE));
		assertSimplified(EQ, ifElse(EQ, TRUE, FALSE));
		assertSimplified(or(not(not(C)), and(not(C), EQ)), ifElse(C, TRUE, EQ));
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
		assertSimplified(not(not(A)), and(TRUE, A));
		assertSimplified(not(not(A)), and(A, TRUE));
		assertSimplified(EQ, and(TRUE, EQ));
		assertSimplified(EQ, and(EQ, TRUE));
		assertUnchanged(and(literal(null), A));
		assertUnchanged(and(A, literal(null)));
	}

	public void testLiteralOr() {
		assertSimplified(A, or(FALSE, A));
		assertSimplified(EQ, or(EQ, FALSE));
		assertSimplified(TRUE, or(TRUE, A));
		assertSimplified(TRUE, or(EQ, TRUE));
		assertUnchanged(or(A, FALSE));
		assertUnchanged(or(A, TRUE));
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
		assertSimplified(or(not(not(A)), EQ), not(not(or(A, EQ))));
		assertUnchanged(not(not(compareOp(CompareKind.GT, A, B))));
	}

	public void testDistributeNot() {
		assertSimplified(or(not(A), not(B)), not(and(A, B)));
		assertSimplified(and(not(A), not(B)), not(or(A, B)));
		assertUnchanged(not(A));
		assertUnchanged(not(ifElse(A, B, C)));
	}

	/** More rules are applied, where only the decision is used. */
	public void testOnlyDecision() {
		SearchExpression greater = compareOp(CompareKind.GT, A, B);
		assertDecision(greater, and(greater, TRUE));
		assertDecision(A, or(A, FALSE));
		assertDecision(TRUE, or(A, TRUE));
		assertDecision(greater, not(not(greater)));
		assertDecision(greater, ifElse(greater, TRUE, FALSE));
		assertDecision(or(and(A, greater), and(not(A), EQ)), ifElse(A, greater, EQ));
		// The operands of an `or`.
		assertDecision(or(A, greater), or(A, not(not(greater))));

		// The value of an argument is used again.
		assertUnchanged(filter(A, lambda("x", list(not(not(B))))));
		// An operand of an `or` is used as its value.
		assertUnchanged(or(not(not(greater)), B));
		SearchExpression or = or(EQ, greater);
		assertUnchanged(ifElse(C, or, EQ));
		assertDecision(or(and(C, or), and(not(C), EQ)), ifElse(C, or, EQ));
		// The result is a number.
		assertUnchanged(not(not(compare(A, B))));
	}

	private static void assertDecision(SearchExpression expected, SearchExpression expr) {
		assertSameForm(filter(C, lambda("x", expected)), filter(C, lambda("x", expr)));
		assertSameForm(not(expected), not(expr));
		assertSameForm(and(expected, B), and(expr, B));
		assertSameForm(ifElse(expected, B, C), ifElse(expr, B, C));
		assertEquals(expected.toString(), Transformations.simplifyPredicate(lambda("x", expr)).body().toString());
	}

	private static void assertSameForm(SearchExpression expected, SearchExpression expr) {
		assertEquals(Transformations.simplify(expected).toString(), Transformations.simplify(expr).toString());
	}

	/** An <code>or</code> is not multiplied out. */
	public void testOrAnd() {
		assertUnchanged(or(A, and(B, C)));
		assertUnchanged(or(and(A, B), C));
		assertUnchanged(and(A, or(B, C)));
	}

	/** No <code>if</code> is replaced in a condition that would become too large. */
	public void testMaxSize() {
		// The result has 2 * size + 8 nodes: the condition twice, and, not, and, or, and two negations.
		SearchExpression condition = ofSize((Transformations.MAX_SIMPLIFIED_SIZE - 8) / 2);
		SearchExpression largest = ifElse(condition, not(A), not(B));
		assertSimplified(or(and(condition, not(A)), and(not(condition), not(B))), largest);
		assertUnchanged(ifElse(condition, EQ, not(B)));

		// The limit applies to the whole condition.
		assertUnchanged(and(ifElse(A, not(B), not(C)), largest));
		// Another condition is not affected.
		assertSimplified(filter(ifElse(condition, EQ, not(B)), lambda("x", or(and(A, not(B)), and(not(A), not(C))))),
			filter(ifElse(condition, EQ, not(B)), lambda("x", ifElse(A, not(B), not(C)))));

		// Each level doubles the size.
		SearchExpression nested = not(A);
		for (int n = 0; n < 100; n++) {
			nested = ifElse(nested, not(B), not(C));
		}
		assertUnchanged(nested);
	}

	/** An expression with the given number of nodes that no rule matches. */
	private static SearchExpression ofSize(int size) {
		return list(Collections.nCopies(size - 1, A).toArray(SearchExpression[]::new));
	}

	/** A filter is moved to the operands of a union, if the database can evaluate it there. */
	public void testPulloutUnionFromFilter() {
		SearchExpression f = lambda("x", A);
		SearchExpression all = lambda("x", TRUE);
		assertSimplified(filter(union(filter(A, f), filter(QUERY, f)), all), filter(union(A, QUERY), f));
		assertSimplified(filter(union(filter(QUERY, C), filter(B, C)), all), filter(union(QUERY, B), C));
		assertSimplified(filter(union(filter(filter(QUERY, B), C), filter(B, C)), all),
			filter(union(filter(QUERY, B), B), C));
		// The kind of collection does not matter.
		assertSimplified(union(union(filter(A, f), filter(QUERY, f)), B), union(filter(union(A, QUERY), f), B));
		assertSimplified(not(union(filter(A, f), filter(QUERY, f))), not(filter(union(A, QUERY), f)));

		assertUnchanged(filter(union(A, B), f));
		assertUnchanged(filter(intersection(A, QUERY), f));
		assertUnchanged(union(filter(QUERY, f), B));
	}

	/** The rules are applied in all parts and until none matches. */
	public void testNested() {
		SearchExpression all = lambda("y", TRUE);
		assertSimplified(call(lambda("x", A), union(B, C)),
			call(lambda("x", ifElse(not(not(TRUE)), A, B)), union(union(EMPTY, B), filter(C, all))));
		assertSimplified(union(filter(A, B), union(filter(A, C), filter(QUERY, C))),
			union(filter(A, B), filter(union(A, union(QUERY, EMPTY)), C)));
	}

	/** Variables stay bound, although a function is used more than once. */
	public void testVariablesStayBound() {
		Lambda expr = (Lambda) DefResolver.resolve(
			lambda("s", filter(union(QUERY, singleton(var("s"))), lambda("x", isEqual(var("x"), var("s"))))));

		Lambda result = (Lambda) Transformations.simplify(expr);

		assertSame(expr.key(), result.key());
		assertFalse(DefResolver.usesOuterVariables(result));
		Union union = (Union) ((Filter) result.body()).base();
		assertSame(expr.key(), ((Var) ((Singleton) ((Filter) union.right()).base()).argument()).key());
		assertSame(((Filter) union.left()).function(), ((Filter) union.right()).function());
	}

	private static TLClass type() {
		TLModule module = TLModelUtil.addModule(new TLModelImpl(), "m");
		return TLModelUtil.addClass(module, "T");
	}

	private static void assertSimplified(SearchExpression expected, SearchExpression expr) {
		String before = expr.toString();
		SearchExpression result = Transformations.simplify(expr);
		assertEquals(expected.toString(), result.toString());
		if (expected instanceof Literal) {
			// The text does not tell an empty list from an empty set.
			assertEquals(expected, result);
		}
		assertEquals("The given expression does not change.", before, expr.toString());
	}

	private static void assertUnchanged(SearchExpression expr) {
		assertSame(expr, Transformations.simplify(expr));
	}

}
