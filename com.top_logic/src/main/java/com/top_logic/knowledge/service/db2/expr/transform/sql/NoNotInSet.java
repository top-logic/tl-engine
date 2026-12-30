/*
 * SPDX-FileCopyrightText: 2013 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.service.db2.expr.transform.sql;

import com.top_logic.knowledge.search.BinaryOperation;
import com.top_logic.knowledge.search.InSet;
import com.top_logic.knowledge.search.Operator;
import com.top_logic.knowledge.search.SetExpression;
import com.top_logic.knowledge.search.SetExpressionVisitor;
import com.top_logic.knowledge.search.Substraction;
import com.top_logic.knowledge.search.UnaryOperation;
import com.top_logic.knowledge.service.db2.expr.visit.DefaultDescendingQueryVisitor;

/**
 * Checks that no search for a thing that is not {@link InSet} of another set is given.
 * 
 * <p>
 * An {@link InSet} test whose result is compared with another value is rejected as well, since this
 * comparison may be fulfilled by a thing that is not in the set.
 * </p>
 * 
 * @since 5.8.0
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
class NoNotInSet {

	private static final SetExpressionVisitor<Void, ConditionUse> CHECK_NOT_INSET =
		new DefaultDescendingQueryVisitor<>() {

			@Override
			public Void visitSubstraction(Substraction expr, ConditionUse arg) {
				Void left = descendSet(expr, expr.getLeftExpr(), arg);
				Void right = descendSet(expr, expr.getRightExpr(), arg.negate());
				return process(expr, left, right);
			}

			@Override
			public Void visitUnaryOperation(UnaryOperation expr, ConditionUse arg) {
				if (expr.getOperator() == Operator.NOT) {
					return super.visitUnaryOperation(expr, arg.negate());
				} else {
					return super.visitUnaryOperation(expr, ConditionUse.VALUE);
				}
			}

			@Override
			public Void visitBinaryOperation(BinaryOperation expr, ConditionUse arg) {
				switch (expr.getOperator()) {
					case AND:
					case OR:
						return super.visitBinaryOperation(expr, arg);
					default:
						return super.visitBinaryOperation(expr, ConditionUse.VALUE);
				}
			}

			@Override
			public Void visitInSet(InSet expr, ConditionUse arg) {
				if (arg != ConditionUse.REQUIRED) {
					throw new IllegalArgumentException(
						"Can not process queries which searches for things that are not in an inSet expression.");
				}
				return super.visitInSet(expr, arg);
			}

		};

	/**
	 * Checks that no combination of {@link Operator#NOT not} and {@link InSet} is contained in the
	 * Query.
	 */
	public static void checkNoNotInSet(SetExpression expr) {
		expr.visitSetExpr(CHECK_NOT_INSET, ConditionUse.REQUIRED);
	}

}
