/*
 * SPDX-FileCopyrightText: 2013 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import java.util.function.UnaryOperator;

import com.top_logic.basic.NamedConstant;
import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.visit.ToString;

/**
 * {@link SearchExpression} representing the binding of a local variable in a certain {@link #body()
 * scope}.
 * 
 * <p>
 * The semantic of {@link Lambda} is the following:
 * </p>
 * 
 * <ol>
 * <li>The actual argument is bound to the variable with the {@link #key()}.</li>
 * <li>The expression {@link #body()} is evaluated. Within this expression, the actual argument can
 * be accessed through a local variable reference {@link Var} with the same {@link Var#key() key}.</li>
 * <li>The result of the whole expression is the result of the evaluation of {@link #body()}.</li>
 * </ol>
 * 
 * @param name
 *        The name of the bound variable.
 * @param key
 *        The identity of the bound variable. A function that replaces another one in a processing of
 *        the tree has the same key, so that the variables in its body stay bound.
 * @param body
 *        The {@link SearchExpression} that is evaluated with the given variable binding in scope.
 * 
 * @see Var Accessing a local variable.
 * @see FunctionValue The value of a function.
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public record Lambda(Object name, NamedConstant key, SearchExpression body) implements SearchExpression {

	/**
	 * Creates a {@link Lambda} binding a variable with a {@link #key()} of its own.
	 * 
	 * @param name
	 *        See {@link #name()}.
	 * @param body
	 *        See {@link #body()}.
	 */
	public Lambda(Object name, SearchExpression body) {
		this(name, new NamedConstant(name.toString()), body);
	}

	/**
	 * The function binding the same variable with another {@link #body()}.
	 */
	public Lambda withBody(SearchExpression newBody) {
		return newBody == body ? this : new Lambda(name, key, newBody);
	}

	@Override
	public Lambda mapParts(UnaryOperator<SearchExpression> mapping) {
		return withBody(mapping.apply(body));
	}

	/**
	 * A function written in place is applied in the context of its definition.
	 */
	@Override
	public SearchExpression evalFunction(EvalContext definitions) {
		return this;
	}

	@Override
	public Object internalEval(EvalContext definitions, Args args) {
		if (!args.hasValue()) {
			// Keep the function as function value. Since the function body may depend on
			// definitions from the outside, the original context must be kept.
			return new FunctionValue(this, definitions.snapshot());
		}
		definitions.defineVar(key, args.value());
		return body.evalWith(definitions, args.next());
	}

	@Override
	public boolean testWith(EvalContext context, Args args) {
		if (!args.hasValue()) {
			return SearchExpression.super.testWith(context, args);
		}
		context.enterNested();
		try {
			context.defineVar(key, args.value());
			return SearchExpression.evalCondition(body, context, args.next());
		} finally {
			context.leaveNested();
		}
	}

	@Override
	public String toString() {
		return ToString.toString(this);
	}

}
