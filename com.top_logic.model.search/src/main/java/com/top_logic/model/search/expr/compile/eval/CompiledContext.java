/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */

package com.top_logic.model.search.expr.compile.eval;

import java.util.Collection;

import static com.top_logic.knowledge.search.ExpressionFactory.*;

import com.top_logic.dob.MetaObject;
import com.top_logic.knowledge.search.Expression;
import com.top_logic.knowledge.search.ExpressionFactory;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.EvalContext;

/**
 * {@link CompiledExpression} representing the context of an {@link Expression}.
 * 
 * @see ExpressionFactory#context()
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public class CompiledContext extends CompiledExpression {

	private final Collection<TLClass> _concreteTypes;

	/**
	 * Creates a new {@link CompiledContext}.
	 *
	 * @param type
	 *        The table of the filtered objects.
	 * @param concreteTypes
	 *        See {@link #concreteTypes()}.
	 */
	public CompiledContext(MetaObject type, Collection<TLClass> concreteTypes) {
		super(type);
		_concreteTypes = concreteTypes;
	}

	@Override
	Collection<TLClass> concreteTypes() {
		return _concreteTypes;
	}

	@Override
	public Expression buildExpression(EvalContext context) {
		return context();
	}

	@Override
	public Expression buildIsNull(EvalContext context) {
		return ExpressionFactory.literal(Boolean.FALSE);
	}

	@Override
	public Object eval(TLObject item, EvalContext context) {
		return item;
	}

	@Override
	public boolean needsEvalContext() {
		return false;
	}

	@Override
	public boolean isReadable(QueryRights rights, EvalContext context) {
		return true;
	}

}
