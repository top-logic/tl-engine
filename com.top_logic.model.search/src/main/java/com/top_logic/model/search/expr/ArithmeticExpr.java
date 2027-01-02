/*
 * SPDX-FileCopyrightText: 2019 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import java.util.List;
import java.util.Locale;

import com.top_logic.basic.UnreachableAssertion;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey.Builder;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.visit.ToString;
import com.top_logic.util.Resources;

/**
 * {@link BinaryOperation} implementing an arithmetic operation.
 *
 * @param op
 *        The arithmetic operation.
 * @param left
 *        The left operand.
 * @param right
 *        The right operand.
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public record ArithmeticExpr(Op op, SearchExpression left, SearchExpression right)
		implements BinaryOperation, WithFlatMapSemantics<Object> {

	/**
	 * The arithmetic operator.
	 */
	public enum Op {
		/**
		 * Addition
		 */
		ADD,

		/**
		 * Subtraction
		 */
		SUB,

		/**
		 * Multiplication
		 */
		MUL,

		/**
		 * Division
		 */
		DIV,

		/**
		 * Modulo operation
		 */
		MOD;
	}

	@Override
	public Object internalEval(EvalContext definitions, Args args) {
		return compute(left().evalWith(definitions, args), right().evalWith(definitions, args));
	}

	/**
	 * Actually computes the result for concrete values.
	 */
	public Object compute(Object leftResult, Object rightResult) {
		return evalPotentialFlatMap(null, leftResult, rightResult);
	}

	@Override
	public Object evalDirect(EvalContext definitions, Object leftResult, Object rightResult) {
		if (op() == Op.ADD) {
			if (leftResult instanceof ResKey || rightResult instanceof ResKey) {
				return addResKey(leftResult, rightResult);
			}
			if (leftResult instanceof CharSequence || rightResult instanceof CharSequence) {
				return addString(leftResult, rightResult);
			}
		}

		if (leftResult == null) {
			return null;
		} else if (rightResult == null) {
			return null;
		}

		double left = asDouble(leftResult);
		double right = asDouble(rightResult);
		switch (op()) {
			case ADD:
				return left + right;
			case SUB:
				return left - right;
			case MUL:
				return left * right;
			case DIV:
				return left / right;
			case MOD:
				return left % right;
		}

		throw new UnreachableAssertion("No such operation: " + op());
	}

	private Object addString(Object left, Object right) {
		if (left == null) {
			return right;
		}
		if (right == null) {
			return left;
		}
		return SearchExpression.asString(left) + SearchExpression.asString(right);
	}

	private Object addResKey(Object left, Object right) {
		if (left == null) {
			return right;
		}
		if (right == null) {
			return left;
		}
		Builder builder = ResKey.builder();
		List<Locale> locales = ResourcesModule.getInstance().getSupportedLocales();
		for (Locale locale : locales) {
			Resources instance = Resources.getInstance(locale);
			String leftPart;
			if (left instanceof ResKey) {
				leftPart = instance.getString((ResKey) left);
			} else {
				leftPart = SearchExpression.asString(left);
			}
			String rightPart;
			if (right instanceof ResKey) {
				rightPart = instance.getString((ResKey) right);
			} else {
				rightPart = SearchExpression.asString(right);
			}
			builder.add(locale, leftPart + rightPart);
		}
		return builder.build();
	}

	@Override
	public ArithmeticExpr withOperands(SearchExpression newLeft, SearchExpression newRight) {
		return new ArithmeticExpr(op, newLeft, newRight);
	}

	@Override
	public String toString() {
		return ToString.toString(this);
	}

}
