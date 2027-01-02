/*
 * SPDX-FileCopyrightText: 2013 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import java.util.function.UnaryOperator;

import com.top_logic.basic.NamedConstant;
import com.top_logic.model.search.expr.interpreter.DefResolver;
import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.visit.ToString;

/**
 * {@link SearchExpression} reference to a local variable in the current scope.
 * 
 * @param name
 *        The {@link Lambda#name() name} of the variable in the script.
 * @param key
 *        The {@link Lambda#key() key} of the function binding the variable, <code>null</code> as long as
 *        the variable is not bound. Only a bound variable can be evaluated.
 * 
 * @see Lambda
 * @see DefResolver
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public record Var(Object name, NamedConstant key) implements SearchExpression {

	/**
	 * Creates a reference that is not bound yet.
	 * 
	 * @param name
	 *        See {@link #name()}.
	 */
	public Var(Object name) {
		this(name, null);
	}

	/**
	 * This reference bound to the variable with the given {@link #key()}.
	 */
	public Var withKey(NamedConstant newKey) {
		return newKey == key ? this : new Var(name, newKey);
	}

	@Override
	public Var mapParts(UnaryOperator<SearchExpression> mapping) {
		return this;
	}

	@Override
	public Object internalEval(EvalContext definitions, Args args) {
		return definitions.getVar(key);
	}

	@Override
	public String toString() {
		return ToString.toString(this);
	}

}
