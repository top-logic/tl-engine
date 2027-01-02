/*
 * SPDX-FileCopyrightText: 2009 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.service.db2.expr.transform;

import static com.top_logic.knowledge.search.ExpressionFactory.*;

import com.top_logic.basic.UnreachableAssertion;
import com.top_logic.knowledge.search.BinaryOperation;
import com.top_logic.knowledge.search.Expression;
import com.top_logic.knowledge.search.Filter;
import com.top_logic.knowledge.search.InSet;
import com.top_logic.knowledge.search.MapTo;
import com.top_logic.knowledge.search.Operator;
import com.top_logic.knowledge.search.QueryPart;
import com.top_logic.knowledge.search.SetExpression;
import com.top_logic.knowledge.search.UnaryOperation;
import com.top_logic.knowledge.service.db2.expr.visit.DefaultDescendingQueryVisitor;

/**
 * Creates a negation normal form for all top-level boolean {@link Expression}s in a
 * {@link SetExpression}: a negation is only applied to an expression that is neither a conjunction nor
 * a disjunction.
 * 
 * <p>
 * The nesting of conjunctions and disjunctions is kept, since neither the type computation nor the
 * creation of SQL depends on it. Distributing them would create a condition with exponential size.
 * </p>
 * 
 * <p>
 * Argument to the visit: Whether the expression should be negated.
 * </p>
 * 
 * <p>
 * Result of the visit: The normalized expression, or <code>null</code>, if the visited expression is
 * not built from boolean operations. In that case, the argument of the visit has not been considered.
 * </p>
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public class ExpressionNormalization extends DefaultDescendingQueryVisitor<Object, Expression, Void, Void, Boolean> {

	/**
	 * Singleton {@link ExpressionNormalization} instance.
	 */
	public static final ExpressionNormalization INSTANCE = new ExpressionNormalization();

	private ExpressionNormalization() {
		// Singleton constructor.
	}
	
	/**
	 * Normalizes all expressions within the given {@link QueryPart}.
	 * 
	 * @param expr
	 *        the expression to normalize.
	 * 
	 * @see ExpressionNormalization
	 */
	public static void normalizeExpressions(QueryPart expr) {
		expr.visitQuery(INSTANCE, false);
	}

	/**
	 * Normalizes all sub expressions of the given {@link Expression}
	 * 
	 * @param expr
	 *        the expression to normalize.
	 * 
	 * @return a normalized variant of the given {@link Expression}
	 * 
	 * @see ExpressionNormalization
	 */
	public static Expression normalizeExpression(Expression expr) {
		return normalized(expr, expr.visit(INSTANCE, false), false);
	}
	
	@Override
	protected Void process(MapTo expr, Void source, Expression mapping) {
		expr.setMapping(normalized(expr.getMapping(), mapping, false));
		return super.process(expr, source, mapping);
	}
	
	@Override
	protected Void process(Filter expr, Void source, Expression filter) {
		expr.setFilter(normalized(expr.getFilter(), filter, false));
		return super.process(expr, source, filter);
	}
	
	@Override
	public Expression visitBinaryOperation(BinaryOperation expr, Boolean negate) {
		switch (expr.getOperator()) {
		case AND:
		case OR:
			return super.visitBinaryOperation(expr, negate);
		default:
			return normalized(expr, null, negate);
		}
	}

	@Override
	protected Expression processBinary(BinaryOperation expr, Expression left, Expression right, Boolean negate) {
		left = normalized(expr.getLeft(), left, negate);
		right = normalized(expr.getRight(), right, negate);
		switch (expr.getOperator()) {
		case AND:
			return negate ? or(left, right) : and(left, right);
		case OR:
			return negate ? and(left, right) : or(left, right);
		default:
			throw new UnreachableAssertion("Does not descend to non boolean expressions.");
		}
	}
	
	@Override
	public Expression visitUnaryOperation(UnaryOperation expr, Boolean negate) {
		switch (expr.getOperator()) {
		case NOT:
			return normalized(expr.getExpr(), expr.getExpr().visit(this, !negate), !negate);
			case IS_NULL:
			case BRANCH:
			case IDENTIFIER:
			case TYPE_NAME:
			case REVISION:
			case HISTORY_CONTEXT:
				return normalized(expr, null, negate);
		default:
				throw Operator.noSuchOperator(expr.getOperator());
		}
	}
	
	@Override
	public Expression visitInSet(InSet expr, Boolean negate) {
		// Reset negation.
		return super.visitInSet(expr, false);
	}
	
	/**
	 * The normalized form of the given expression.
	 * 
	 * @param orig
	 *        The visited expression.
	 * @param result
	 *        The result of the visit, see {@link ExpressionNormalization}.
	 * @param negate
	 *        The argument of the visit.
	 */
	private static Expression normalized(Expression orig, Expression result, boolean negate) {
		if (result != null) {
			return result;
		}
		return negate ? not(orig) : orig;
	}

}
