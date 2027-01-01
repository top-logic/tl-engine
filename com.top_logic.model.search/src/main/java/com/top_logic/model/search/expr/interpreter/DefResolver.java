/*
 * SPDX-FileCopyrightText: 2013 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.interpreter;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

import com.top_logic.basic.NamedConstant;
import com.top_logic.model.search.expr.Lambda;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.Var;
import com.top_logic.util.error.TopLogicException;

/**
 * Binds each variable reference of an expression to the {@link Lambda} in scope that has its name.
 * 
 * @see Var#key()
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public final class DefResolver {

	private final Map<Object, NamedConstant> _scope;

	private DefResolver(Map<Object, NamedConstant> scope) {
		_scope = new HashMap<>(scope);
	}

	/**
	 * Binds the variables of a whole expression.
	 * 
	 * @return The expression with bound variables.
	 * @throws TopLogicException
	 *         If the expression uses a variable without binding it.
	 */
	public static SearchExpression resolve(SearchExpression expr) {
		return resolve(expr, Map.of());
	}

	/**
	 * Binds the variables of a part of an expression.
	 * 
	 * @param outerVariables
	 *        The {@link Lambda#key() keys} of the variables the given expression uses without binding
	 *        them itself, indexed by variable name, see {@link #outerVariables(SearchExpression)}.
	 * @return The expression with bound variables.
	 * @throws TopLogicException
	 *         If the expression uses a variable that is bound neither by itself nor from the outside.
	 */
	public static SearchExpression resolve(SearchExpression expr, Map<Object, NamedConstant> outerVariables) {
		return new DefResolver(outerVariables).bind(expr);
	}

	/**
	 * The variables the given expression uses without binding them itself.
	 * 
	 * @param expr
	 *        An expression with bound variables.
	 * @return The {@link Var#key() keys} of the variables indexed by their names.
	 */
	public static Map<Object, NamedConstant> outerVariables(SearchExpression expr) {
		Map<Object, NamedConstant> result = new LinkedHashMap<>();
		collectOuterVariables(expr, new HashMap<>(), result);
		return result;
	}

	private static void collectOuterVariables(SearchExpression expr, Map<NamedConstant, Lambda> inner,
			Map<Object, NamedConstant> result) {
		switch (expr) {
			case Var variable -> {
				if (!inner.containsKey(variable.key())) {
					result.put(variable.name(), variable.key());
				}
			}
			case Lambda lambda -> {
				inner.put(lambda.key(), lambda);
				collectOuterVariables(lambda.body(), inner, result);
				inner.remove(lambda.key());
			}
			default -> expr.parts().forEach(part -> collectOuterVariables(part, inner, result));
		}
	}

	private SearchExpression bind(SearchExpression expr) {
		return switch (expr) {
			case Var variable -> {
				NamedConstant key = _scope.get(variable.name());
				if (key == null) {
					throw new TopLogicException(I18NConstants.ERROR_UNRESOLVED_VARIABLE__NAME.fill(variable.name()));
				}
				yield variable.withKey(key);
			}
			case Lambda lambda -> {
				NamedConstant before = _scope.put(lambda.name(), lambda.key());
				SearchExpression body = bind(lambda.body());
				if (before == null) {
					_scope.remove(lambda.name());
				} else {
					_scope.put(lambda.name(), before);
				}
				yield lambda.withBody(body);
			}
			default -> expr.mapParts(this::bind);
		};
	}

}
