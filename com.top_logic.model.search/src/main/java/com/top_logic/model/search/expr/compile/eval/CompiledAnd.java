/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */

package com.top_logic.model.search.expr.compile.eval;

import com.top_logic.model.security.ReferenceContext;
import static com.top_logic.knowledge.search.ExpressionFactory.*;

import com.top_logic.knowledge.search.Expression;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.EvalContext;
import com.top_logic.model.search.expr.SearchExpression;

/**
 * {@link CompiledExpression} representing the conjunction of two {@link CompiledValue}.
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public class CompiledAnd extends CompiledPredicate {

	private CompiledValue _left;

	private CompiledValue _right;

	/**
	 * Creates a new {@link CompiledAnd}.
	 * 
	 * @param left
	 *        See {@link #left()}.
	 * @param right
	 *        See {@link #right()}.
	 */
	public CompiledAnd(CompiledValue left, CompiledValue right) {
		_left = left;
		_right = right;
	}

	@Override
	public Expression buildExpression(EvalContext context) throws CompiledValue.IncompatibleTypes {
		return and(_left.buildExpression(context), _right.buildExpression(context));
	}

	@Override
	public Expression buildCondition(EvalContext context) throws CompiledValue.IncompatibleTypes {
		return and(_left.buildCondition(context), _right.buildCondition(context));
	}

	@Override
	public Expression buildPreselection(EvalContext context) {
		Expression left = _left.buildPreselection(context);
		Expression right = _right.buildPreselection(context);
		if (left == null) {
			return right;
		}
		return right == null ? left : and(left, right);
	}

	@Override
	public Object eval(TLObject item, EvalContext context) {
		return SearchExpression.asBoolean(_left.eval(item, context))
			&& SearchExpression.asBoolean(_right.eval(item, context));
	}

	@Override
	public boolean needsEvalContext() {
		return _left.needsEvalContext() || _right.needsEvalContext();
	}

	/**
	 * Left part of the conjunction.
	 */
	public CompiledValue left() {
		return _left;
	}

	/**
	 * Right part of the conjunction.
	 */
	public CompiledValue right() {
		return _right;
	}

	@Override
	public boolean isReadable(QueryRights rights, EvalContext context) {
		return _left.isReadable(rights, context) && _right.isReadable(rights, context);
	}

	@Override
	public ReferenceContext addFixedReferences(ReferenceContext references, EvalContext context) {
		return _right.addFixedReferences(_left.addFixedReferences(references, context), context);
	}

}
