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

import com.top_logic.model.TLClass;
import com.top_logic.model.TLType;
import com.top_logic.model.impl.TLUnionType;
import com.top_logic.model.search.expr.At;
import com.top_logic.model.search.expr.Block;
import com.top_logic.model.search.expr.Call;
import com.top_logic.model.search.expr.Definition;
import com.top_logic.model.search.expr.Filter;
import com.top_logic.model.search.expr.Flatten;
import com.top_logic.model.search.expr.Foreach;
import com.top_logic.model.search.expr.GenericMethod;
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
 * {@link TypeResolver} attaches a single type to each expression, for an expression with several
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

	private final Map<Definition, Set<TLType>> _variables = new HashMap<>();

	private ResultTypes() {
		// Use the factory method.
	}

	/**
	 * The classes of the objects that are the result of the given expression, or elements of it.
	 *
	 * @param expr
	 *        An expression with resolved types, see
	 *        {@link com.top_logic.model.search.expr.query.QueryExecutor#getSearch()}. For a function,
	 *        the types of the function result are determined.
	 * @return The classes. A union of types is replaced by its members.
	 */
	public static Set<TLClass> of(SearchExpression expr) {
		Set<TLClass> result = new LinkedHashSet<>();
		for (TLType type : new ResultTypes().types(expr, List.of())) {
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
			case IfElse ifElse -> union(types(ifElse.getIfClause(), args), types(ifElse.getElseClause(), args));
			case Try tryExpr -> tryExpr.getCatchBlock() == null ? types(tryExpr.getTryBlock(), args)
				: union(types(tryExpr.getTryBlock(), args), types(tryExpr.getCatchBlock(), args));
			case Block block -> block.getContents().length == 0 ? Set.of()
				: types(block.getContents()[block.getContents().length - 1], args);
			case Call call -> {
				List<Set<TLType>> allArgs = new ArrayList<>();
				allArgs.add(types(call.getArgument(), List.of()));
				allArgs.addAll(args);
				yield types(call.getFunction(), allArgs);
			}
			case Lambda lambda -> {
				if (args.isEmpty()) {
					yield types(lambda.getBody(), args);
				}
				_variables.put(lambda, args.get(0));
				yield types(lambda.getBody(), args.subList(1, args.size()));
			}
			case Var variable -> _variables.getOrDefault(variable.getDef(), Set.of());
			case Union union -> union(types(union.getLeft(), args), types(union.getRight(), args));
			case Intersection intersection -> types(intersection.getLeft(), args);
			case Filter filter -> types(filter.getBase(), args);
			case Sort sort -> types(sort.getList(), args);
			case Foreach foreach -> types(foreach.getFunction(), List.of(types(foreach.getBase(), args)));
			case Recursion recursion -> {
				Set<TLType> start = types(recursion.getStart(), args);
				yield union(start, types(recursion.getFunction(), List.of(start)));
			}
			case Flatten flatten -> types(flatten.getArgument(), args);
			case Singleton singleton -> types(singleton.getArgument(), args);
			case SingleElement singleElement -> types(singleElement.getArgument(), args);
			case At at -> types(at.getSelf(), args);
			case ListExpr list -> {
				Set<TLType> result = new LinkedHashSet<>();
				for (SearchExpression element : list.getElements()) {
					result.addAll(types(element, args));
				}
				yield result;
			}
			case GenericMethod method -> methodTypes(method);
			default -> {
				TLType type = TypeResolver.getType(expr);
				yield type == null ? Set.of() : Set.of(type);
			}
		};
	}

	/**
	 * The type of a function call for each potential type of its arguments.
	 */
	private Set<TLType> methodTypes(GenericMethod method) {
		Set<TLType> result = new LinkedHashSet<>();
		SearchExpression[] arguments = method.getArguments();
		TLType[] argumentTypes = new TLType[arguments.length];
		for (int n = 0; n < arguments.length; n++) {
			argumentTypes[n] = arguments[n] == null ? null : TypeResolver.getType(arguments[n]);
		}
		addType(result, TypeResolver.getType(method));
		for (int n = 0; n < arguments.length; n++) {
			if (arguments[n] == null) {
				continue;
			}
			TLType resolved = argumentTypes[n];
			for (TLType type : types(arguments[n], List.of())) {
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
