/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.top_logic.basic.NamedConstant;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModel;
import com.top_logic.model.TLType;
import com.top_logic.model.impl.TLUnionType;
import com.top_logic.model.search.expr.At;
import com.top_logic.model.search.expr.Block;
import com.top_logic.model.search.expr.Call;
import com.top_logic.model.search.expr.Filter;
import com.top_logic.model.search.expr.Flatten;
import com.top_logic.model.search.expr.Foreach;
import com.top_logic.model.search.expr.FunctionCall;
import com.top_logic.model.search.expr.IfElse;
import com.top_logic.model.search.expr.Intersection;
import com.top_logic.model.search.expr.Lambda;
import com.top_logic.model.search.expr.ListExpr;
import com.top_logic.model.search.expr.Recursion;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.SingleElement;
import com.top_logic.model.search.expr.Singleton;
import com.top_logic.model.search.expr.Sort;
import com.top_logic.model.search.expr.Try;
import com.top_logic.model.search.expr.Union;
import com.top_logic.model.search.expr.Var;

/**
 * Determines the types of all objects an expression can deliver.
 *
 * <p>
 * {@link TypeResolver} determines a single type for each expression, for an expression with several
 * branches the type of the first one. In contrast, the result considers all branches of
 * <code>if</code>, <code>switch</code> and <code>try</code> as well as all elements of a list, and
 * follows variables to their values.
 * </p>
 *
 * <p>
 * The result is incomplete, if the type of a part cannot be determined without evaluating it.
 * </p>
 */
public class ResultTypes {

	private final Map<NamedConstant, Set<TLType>> _variables = new HashMap<>();

	private final TypeResolver _types;

	private ResultTypes(TypeResolver types) {
		_types = types;
	}

	/**
	 * The classes of the objects that are the result of the given expression, or elements of it.
	 *
	 * @param model
	 *        The model the expression is formulated in.
	 * @param expr
	 *        An expression with bound variables, see
	 *        {@link com.top_logic.model.search.expr.query.QueryExecutor#getSearch()}. For a function,
	 *        the types of the function result are determined.
	 * @return The classes. A union of types is replaced by its members.
	 */
	public static Set<TLClass> of(TLModel model, SearchExpression expr) {
		TypeResolver types = new TypeResolver(model);
		types.resolve(expr);

		Set<TLClass> result = new LinkedHashSet<>();
		for (TLType type : new ResultTypes(types).types(expr, List.of())) {
			if (type instanceof TLUnionType union) {
				result.addAll(union.getSpecializations());
			} else if (type instanceof TLClass classType) {
				result.add(classType);
			}
		}
		return result;
	}

	/**
	 * The potential types of the given expression.
	 *
	 * @param args
	 *        The types of the arguments the expression is applied to.
	 */
	private Set<TLType> types(SearchExpression expr, List<Set<TLType>> args) {
		return switch (expr) {
			case IfElse ifElse -> union(types(ifElse.ifClause(), args), types(ifElse.elseClause(), args));
			case Try tryExpr -> tryExpr.catchBlock() == null ? types(tryExpr.tryBlock(), args)
				: union(types(tryExpr.tryBlock(), args), types(tryExpr.catchBlock(), args));
			case Block block -> block.contents().isEmpty() ? Set.of()
				: types(block.contents().getLast(), args);
			case Call call -> {
				List<Set<TLType>> allArgs = new ArrayList<>();
				allArgs.add(types(call.argument(), List.of()));
				allArgs.addAll(args);
				yield types(call.function(), allArgs);
			}
			case Lambda lambda -> {
				if (args.isEmpty()) {
					yield types(lambda.body(), args);
				}
				_variables.put(lambda.key(), args.get(0));
				yield types(lambda.body(), args.subList(1, args.size()));
			}
			case Var variable -> _variables.getOrDefault(variable.key(), Set.of());
			case Union union -> union(types(union.left(), args), types(union.right(), args));
			case Intersection intersection -> types(intersection.left(), args);
			case Filter filter -> types(filter.base(), args);
			case Sort sort -> types(sort.list(), args);
			case Foreach foreach -> types(foreach.function(), List.of(types(foreach.base(), args)));
			case Recursion recursion -> {
				Set<TLType> start = types(recursion.start(), args);
				yield union(start, types(recursion.function(), List.of(start)));
			}
			case Flatten flatten -> types(flatten.argument(), args);
			case Singleton singleton -> types(singleton.argument(), args);
			case SingleElement singleElement -> types(singleElement.argument(), args);
			case At at -> types(at.self(), args);
			case ListExpr list -> {
				Set<TLType> result = new LinkedHashSet<>();
				for (SearchExpression element : list.elements()) {
					result.addAll(types(element, args));
				}
				yield result;
			}
			case FunctionCall method -> methodTypes(method);
			default -> {
				TLType type = _types.getType(expr);
				yield type == null ? Set.of() : Set.of(type);
			}
		};
	}

	/**
	 * The type of a function call for each potential type of its arguments.
	 */
	private Set<TLType> methodTypes(FunctionCall method) {
		Set<TLType> result = new LinkedHashSet<>();
		List<SearchExpression> arguments = method.arguments();
		TLType[] argumentTypes = new TLType[arguments.size()];
		for (int n = 0; n < arguments.size(); n++) {
			argumentTypes[n] = arguments.get(n) == null ? null : _types.getType(arguments.get(n));
		}
		addType(result, _types.getType(method));
		for (int n = 0; n < arguments.size(); n++) {
			if (arguments.get(n) == null) {
				continue;
			}
			TLType resolved = argumentTypes[n];
			for (TLType type : types(arguments.get(n), List.of())) {
				argumentTypes[n] = type;
				addType(result, method.getType(Arrays.asList(argumentTypes)));
			}
			argumentTypes[n] = resolved;
		}
		return result;
	}

	private static void addType(Set<TLType> result, TLType type) {
		if (type != null) {
			result.add(type);
		}
	}

	private static Set<TLType> union(Set<TLType> left, Set<TLType> right) {
		Set<TLType> result = new LinkedHashSet<>(left);
		result.addAll(right);
		return result;
	}

}
