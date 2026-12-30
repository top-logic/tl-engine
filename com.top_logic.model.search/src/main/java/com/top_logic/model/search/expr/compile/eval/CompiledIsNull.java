/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */

package com.top_logic.model.search.expr.compile.eval;

import java.util.Collection;

import com.top_logic.model.TLClass;
import com.top_logic.knowledge.search.Expression;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.EvalContext;

/**
 * {@link CompiledExpression} checking a {@link CompiledValue} for being null.
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public class CompiledIsNull extends CompiledPredicate {

	private CompiledValue _base;

	/**
	 * Creates a new {@link CompiledIsNull}.
	 */
	public CompiledIsNull(CompiledValue base) {
		_base = base;
	}

	@Override
	public Expression buildExpression(EvalContext context) throws CompiledValue.IncompatibleTypes {
		return _base.buildIsNull(context);
	}

	@Override
	public Expression buildCondition(EvalContext context) throws CompiledValue.IncompatibleTypes {
		return buildExpression(context);
	}

	@Override
	public Object eval(TLObject item, EvalContext context) {
		return _base.eval(item, context) == null;
	}

	@Override
	public boolean needsEvalContext() {
		return _base.needsEvalContext();
	}

	@Override
	public boolean isReadable(QueryRights rights, EvalContext context) {
		return _base.isReadable(rights, context);
	}

	@Override
	public boolean isExact(Collection<TLClass> types) {
		return _base.isExactOperand(types);
	}

}
