/*
 * SPDX-FileCopyrightText: 2013 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.visit.ToString;

/**
 * {@link SearchExpression} representing a comparison operation between {@link #left()} and
 * {@link #right()}.
 * 
 * @param kind
 *        The compare operation to perform.
 * @param left
 *        The left operand.
 * @param right
 *        The right operand.
 *
 * @see CompareKind
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public record CompareOp(CompareKind kind, SearchExpression left, SearchExpression right)
		implements BinaryOperation, BooleanExpression {

	@Override
	public Object internalEval(EvalContext definitions, Args args) {
		Object left = left().evalWith(definitions, args);
		Object right = right().evalWith(definitions, args);
		return compute(left, right);
	}

	/**
	 * Actually computes the comparison based on the given concrete values.
	 */
	public Boolean compute(Object left, Object right) {
		return compare(left, right, kind());
	}

	/**
	 * Whether a condition on the given value may have another result for a user with another
	 * language: objects are compared by their labels, texts by their character codes.
	 * 
	 * <p>
	 * A condition on such values must not be computed before the script is executed.
	 * </p>
	 * 
	 * @see Compare#isLanguageDependent(Object)
	 */
	public static boolean isLanguageDependent(Object value) {
		return Compare.isLanguageDependent(value, TextOrder.CODE);
	}

	/**
	 * Actually computes the comparison based on the given concrete values and compare kind.
	 * 
	 * <p>
	 * Texts are compared by their character codes, so that a condition has the same result for every
	 * user.
	 * </p>
	 * 
	 * @see Compare.Cmp#NULL_SMALLEST
	 */
	public static Boolean compare(Object left, Object right, CompareKind kind) {
		if ((left == null) || (right == null)) {
			/* Null is not a valid value in comparisons: If one of the values is null, the result is
			 * not result, but null itself. */
			return null;
		}
		int comparison = Compare.Cmp.NULL_SMALLEST.compare(left, right);

		switch (kind) {
			case GE:
				return comparison >= 0;
			case GT:
				return comparison > 0;
			case LE:
				return comparison <= 0;
			case LT:
				return comparison < 0;
		}

		throw new UnsupportedOperationException("No such comparison: " + kind);
	}

	@Override
	public Object getId() {
		return kind();
	}

	@Override
	public CompareOp withOperands(SearchExpression newLeft, SearchExpression newRight) {
		return new CompareOp(kind, newLeft, newRight);
	}

	@Override
	public String toString() {
		return ToString.toString(this);
	}

}
