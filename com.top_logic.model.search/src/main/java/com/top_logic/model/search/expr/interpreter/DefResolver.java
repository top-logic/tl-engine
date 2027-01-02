/*
 * SPDX-FileCopyrightText: 2013 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.interpreter;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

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

	/** The keys of the variables in scope, indexed by their names. */
	private final Map<Object, NamedConstant> _scope = new HashMap<>();

	private DefResolver() {
		// See resolve().
	}

	/**
	 * Binds the variables of a whole expression.
	 * 
	 * @return The expression with bound variables.
	 * @throws TopLogicException
	 *         If the expression uses a variable without binding it.
	 */
	public static SearchExpression resolve(SearchExpression expr) {
		return new DefResolver().bind(expr);
	}

	/**
	 * Whether the given expression uses a variable without binding it itself.
	 * 
	 * @param expr
	 *        An expression with bound variables.
	 */
	public static boolean usesOuterVariables(SearchExpression expr) {
		return usesOuterVariables(expr, new HashSet<>());
	}

	private static boolean usesOuterVariables(SearchExpression expr, Set<NamedConstant> inner) {
		return switch (expr) {
			case Var variable -> !inner.contains(variable.key());
			case Lambda lambda -> {
				inner.add(lambda.key());
				boolean result = usesOuterVariables(lambda.body(), inner);
				inner.remove(lambda.key());
				yield result;
			}
			default -> expr.parts().stream().anyMatch(part -> usesOuterVariables(part, inner));
		};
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
