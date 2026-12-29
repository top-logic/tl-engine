/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.model.search.expr;

import java.util.ArrayList;
import java.util.List;

import junit.framework.Test;

import com.top_logic.basic.AbortExecutionException;
import com.top_logic.basic.thread.CancelScope;
import com.top_logic.basic.thread.ThreadLocalBinding;
import com.top_logic.model.search.expr.EvalCancelScope;
import com.top_logic.model.search.expr.EvalContext;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.parser.ParseException;

/**
 * Test that the evaluation of a TL-Script stops when the {@link CancelScope} of its thread is
 * cancelled or a collection exceeds the scope's limit.
 *
 * @see EvalContext#enterNested()
 * @see EvalContext#checkResult(Object)
 */
public class TestEvalCancellation extends AbstractSearchExpressionTest {

	private static final int LARGE = 1_000_000;

	/**
	 * A scope that cancels itself after a number of checks, and counts them.
	 */
	private static final class CountingScope extends CancelScope {

		private final int _cancelAfter;

		private int _checks;

		CountingScope(int cancelAfter) {
			_cancelAfter = cancelAfter;
		}

		@Override
		public void checkCancelled() {
			_checks++;
			if (_checks >= _cancelAfter) {
				cancel();
			}
			super.checkCancelled();
		}

		int checks() {
			return _checks;
		}
	}

	/** A cancelled scope stops the evaluation with its own cancellation, not a wrapped failure. */
	public void testCancelledScopeStopsEvaluation() throws ParseException {
		CancelScope scope = new CancelScope();
		scope.cancel("stop");
		try {
			evalIn(scope, "x -> $x.map(y -> $y + 1)", numbers(10));
			fail("A cancelled scope must stop the evaluation.");
		} catch (AbortExecutionException ex) {
			assertEquals("stop", ex.getMessage());
		}
	}

	/** A cancel during an iteration ends it without visiting the remaining elements. */
	public void testCancelStopsIteration() throws ParseException {
		CountingScope scope = new CountingScope(100);
		try {
			evalIn(scope, "x -> $x.map(y -> $y + 1)", numbers(LARGE));
			fail("A cancel must stop the iteration.");
		} catch (AbortExecutionException ex) {
			assertTrue("Evaluation went on after the cancel: " + scope.checks() + " checks.",
				scope.checks() < 1000);
		}
	}

	/** A <code>try()</code> of the script does not catch the cancellation. */
	public void testTryDoesNotCatchCancel() throws ParseException {
		CountingScope scope = new CountingScope(100);
		try {
			Object result = evalIn(scope, "x -> try($x.map(y -> $y + 1), catch: msg -> \"caught\")", numbers(LARGE));
			fail("try() must not catch the cancellation, got: " + result);
		} catch (AbortExecutionException ex) {
			// Expected.
		}
	}

	/** A result above the limit stops the evaluation and names both sizes. */
	public void testCollectionLimit() throws ParseException {
		CancelScope scope = new CancelScope();
		scope.setMaxElements(10);
		try {
			evalIn(scope, "x -> $x.map(y -> $y)", numbers(100));
			fail("A collection above the limit must stop the evaluation.");
		} catch (AbortExecutionException ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains("100"));
			assertTrue(ex.getMessage(), ex.getMessage().contains("10"));
		}
	}

	/** An intermediate collection above the limit stops the evaluation, too. */
	public void testIntermediateCollectionCounts() throws ParseException {
		CancelScope scope = new CancelScope();
		scope.setMaxElements(10);
		try {
			Object result = evalIn(scope, "x -> $x.map(y -> $y).size()", numbers(100));
			fail("An intermediate collection above the limit must stop the evaluation, got: " + result);
		} catch (AbortExecutionException ex) {
			// Expected.
		}
	}

	/** A collection up to the limit passes. */
	public void testCollectionWithinLimit() throws ParseException {
		CancelScope scope = new CancelScope();
		scope.setMaxElements(100);
		assertEquals(100.0, evalIn(scope, "x -> $x.map(y -> $y).size()", numbers(100)));
	}

	/** The collections of one evaluation count together against the limit of their total. */
	public void testTotalElementsLimit() throws ParseException {
		CancelScope scope = new CancelScope();
		scope.setMaxTotalElements(150);
		try {
			Object result = evalIn(scope, "x -> $x.map(y -> $y).map(y -> $y)", numbers(100));
			fail("Collections above the limit of their total must stop the evaluation, got: " + result);
		} catch (AbortExecutionException ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains("150"));
		}
	}

	/** Reading a variable does not count its collection again. */
	public void testVariableReadsNotCounted() throws ParseException {
		CancelScope scope = new CancelScope();
		scope.setMaxTotalElements(150);
		assertEquals(300.0, evalIn(scope, "x -> $x.size() + $x.size() + $x.size()", numbers(100)));
	}

	/** Expressions nested deeper than the limit stop the evaluation. */
	public void testDepthLimit() throws ParseException {
		CancelScope scope = new CancelScope();
		scope.setMaxDepth(200);
		try {
			Object result = evalIn(scope, "x -> " + nested(300), 1.0);
			fail("Nesting above the limit must stop the evaluation, got: " + result);
		} catch (AbortExecutionException ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains("200"));
		}
	}

	/**
	 * Expressions nested as deep as the default limit of agent runs evaluate without overflowing the
	 * stack.
	 */
	public void testDepthWithinLimit() throws ParseException {
		CancelScope scope = new CancelScope();
		scope.setMaxDepth(1000);
		assertEquals(400.0, evalIn(scope, "x -> " + nested(400), 1.0));
	}

	/** An endless recursion stops at the default depth of agent runs, before the stack overflows. */
	public void testEndlessRecursionStops() throws ParseException {
		CancelScope scope = new CancelScope();
		scope.setMaxDepth(1000);
		try {
			Object result = evalIn(scope, RECURSION, 1_000_000.0);
			fail("An endless recursion must stop the evaluation, got: " + result);
		} catch (AbortExecutionException ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains("1000"));
		}
	}

	/** A recursion within the limit computes its result. */
	public void testRecursionWithinLimit() throws ParseException {
		CancelScope scope = new CancelScope();
		scope.setMaxDepth(1000);
		assertEquals(20.0, evalIn(scope, RECURSION, 20.0));
	}

	/** Counts down to zero by applying a function to itself. */
	private static final String RECURSION =
		"x -> { f = g -> n -> if($n <= 0, 0, 1 + $g($g)($n - 1)); $f($f)($x) }";

	private static String nested(int depth) {
		StringBuilder result = new StringBuilder();
		for (int n = 1; n < depth; n++) {
			result.append("$x + (");
		}
		result.append("$x");
		for (int n = 1; n < depth; n++) {
			result.append(')');
		}
		return result.toString();
	}

	/**
	 * The general scope of the thread does not stop the evaluation: a job's script may catch its
	 * cancellation and return what it got so far.
	 */
	public void testGeneralScopeDoesNotStopEvaluation() throws ParseException {
		CancelScope scope = new CancelScope();
		scope.cancel();
		SearchExpression expr = search("x -> $x.map(y -> $y + 1).size()");
		try (ThreadLocalBinding<CancelScope>.Handle handle = CancelScope.bind(scope)) {
			assertEquals(10.0, execute(expr, numbers(10)));
		}
	}

	/** A map counts by its size. */
	public void testMapCounts() throws ParseException {
		CancelScope scope = new CancelScope();
		scope.setMaxElements(10);
		try {
			Object result = evalIn(scope, "x -> $x.indexBy(y -> $y)", numbers(100));
			fail("A map above the limit must stop the evaluation, got: " + result);
		} catch (AbortExecutionException ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains("100"));
		}
	}

	/** Without a scope nothing is limited. */
	public void testNoScopeNoLimit() throws ParseException {
		assertEquals(100.0, execute(search("x -> $x.map(y -> $y).size()"), numbers(100)));
	}

	private static Object evalIn(CancelScope scope, String script, Object arg) throws ParseException {
		SearchExpression expr = search(script);
		try (ThreadLocalBinding<CancelScope>.Handle handle = EvalCancelScope.bind(scope)) {
			return execute(expr, arg);
		}
	}

	private static List<Double> numbers(int count) {
		List<Double> result = new ArrayList<>(count);
		for (int n = 0; n < count; n++) {
			result.add(Double.valueOf(n));
		}
		return result;
	}

	/**
	 * Suite of this test.
	 */
	public static Test suite() {
		return suite(TestEvalCancellation.class);
	}

}
