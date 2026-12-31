/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.configured;

import java.util.ArrayDeque;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;

import com.top_logic.model.search.expr.FunctionCall;
import com.top_logic.model.search.expr.SideEffect;
import com.top_logic.model.search.expr.Update;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.model.search.expr.visit.DefaultDescendingVisitor;

/**
 * The side effects of the configured TL-Script functions, read from their compiled bodies.
 *
 * <p>
 * The {@link SideEffect} of a configured function is the strongest one of the built-in functions its
 * body contains ({@link FunctionCall#getSideEffect()}) and of the configured functions it calls. The
 * analysis computes the least fixpoint of this property over the call graph of the configured
 * functions: a function whose body directly contains an effect is marked, and the mark is propagated
 * backwards along the calls until nothing changes. Functions that call each other or themselves
 * without an effect in any of their bodies therefore have {@link SideEffect#NONE no effect}.
 * </p>
 *
 * <p>
 * A function without compiled body, or whose body calls a function that is not configured, counts
 * as having an effect {@link SideEffect#OUTSIDE outside the database}.
 * </p>
 *
 * <p>
 * The analysis is an immutable snapshot of the {@link QueryExecutor executors} it was computed from.
 * It neither compiles a script nor asks a call of a configured function for its effect, so it can not
 * recurse into itself.
 * </p>
 *
 * @see ConfiguredTLScriptFunctions#getSideEffect(String)
 */
final class ConfiguredFunctionSideEffects {

	private final Map<String, QueryExecutor> _executors;

	/** The functions whose effect is at least {@link SideEffect#DATABASE}. */
	private final Set<String> _withEffect = new HashSet<>();

	/**
	 * The functions whose effect is {@link SideEffect#OUTSIDE}, with the name of a built-in function
	 * that has this effect, or <code>null</code> if it is not known.
	 */
	private final Map<String, String> _outside = new HashMap<>();

	/**
	 * Analyzes the given compiled configured functions.
	 *
	 * @param executors
	 *        The compiled bodies of all configured functions by function name. The map is not
	 *        modified and is the identity this analysis is {@link #isBasedOn(Map) based on}.
	 */
	ConfiguredFunctionSideEffects(Map<String, QueryExecutor> executors) {
		_executors = executors;
		analyze();
	}

	/**
	 * Whether this analysis was computed from the given executors.
	 */
	boolean isBasedOn(Map<String, QueryExecutor> executors) {
		return _executors == executors;
	}

	/**
	 * The effect of the configured function with the given name.
	 *
	 * @return {@link SideEffect#OUTSIDE} for a name that is not a configured function.
	 */
	SideEffect getSideEffect(String functionName) {
		if (!_executors.containsKey(functionName) || _outside.containsKey(functionName)) {
			return SideEffect.OUTSIDE;
		}
		return _withEffect.contains(functionName) ? SideEffect.DATABASE : SideEffect.NONE;
	}

	/**
	 * The name of a built-in function through which the given configured function has an effect
	 * {@link SideEffect#OUTSIDE outside the database}, <code>null</code> if there is none or it is
	 * not known.
	 */
	String getOutsideFunction(String functionName) {
		return _outside.get(functionName);
	}

	private void analyze() {
		Map<String, Set<String>> callersByCallee = new HashMap<>();
		for (Entry<String, QueryExecutor> entry : _executors.entrySet()) {
			String function = entry.getKey();
			BodyEffects body = BodyEffects.analyze(entry.getValue());
			for (String callee : body.getCallees()) {
				callersByCallee.computeIfAbsent(callee, x -> new LinkedHashSet<>()).add(function);
			}
			if (body.getSideEffect() != SideEffect.NONE) {
				_withEffect.add(function);
			}
			if (body.getSideEffect() == SideEffect.OUTSIDE) {
				_outside.put(function, body.getOutsideFunction());
			}
		}
		for (Entry<String, Set<String>> entry : callersByCallee.entrySet()) {
			if (!_executors.containsKey(entry.getKey())) {
				for (String caller : entry.getValue()) {
					_withEffect.add(caller);
					_outside.putIfAbsent(caller, null);
				}
			}
		}

		Deque<String> worklist = new ArrayDeque<>(_withEffect);
		while (!worklist.isEmpty()) {
			for (String caller : callersByCallee.getOrDefault(worklist.removeFirst(), Collections.emptySet())) {
				if (_withEffect.add(caller)) {
					worklist.add(caller);
				}
			}
		}

		worklist.addAll(_outside.keySet());
		while (!worklist.isEmpty()) {
			String callee = worklist.removeFirst();
			for (String caller : callersByCallee.getOrDefault(callee, Collections.emptySet())) {
				if (!_outside.containsKey(caller)) {
					_outside.put(caller, _outside.get(callee));
					worklist.add(caller);
				}
			}
		}
	}

	/**
	 * Finds the effects of the built-in functions in every part of a configured function's body, and
	 * collects the calls of configured functions instead of deciding on them.
	 */
	private static final class BodyEffects extends DefaultDescendingVisitor<Void, Void> {

		private final Set<String> _callees = new LinkedHashSet<>();

		private SideEffect _sideEffect = SideEffect.NONE;

		private String _outsideFunction;

		static BodyEffects analyze(QueryExecutor executor) {
			BodyEffects result = new BodyEffects();
			if (executor == null) {
				result._sideEffect = SideEffect.OUTSIDE;
				return result;
			}
			try {
				executor.getSearch().visit(result, null);
			} catch (RuntimeException ex) {
				result._sideEffect = SideEffect.OUTSIDE;
			}
			return result;
		}

		/**
		 * The strongest effect of the built-in functions in the body.
		 */
		SideEffect getSideEffect() {
			return _sideEffect;
		}

		/**
		 * The name of a built-in function in the body with an effect outside the database, or
		 * <code>null</code>.
		 */
		String getOutsideFunction() {
			return _outsideFunction;
		}

		/**
		 * The names of the configured functions called in the body.
		 */
		Set<String> getCallees() {
			return _callees;
		}

		@Override
		protected Void composeUpdate(Update expr, Void arg, Void selfResult, Void valueResult) {
			_sideEffect = _sideEffect.max(SideEffect.DATABASE);
			return null;
		}

		@Override
		protected Void composeFunctionCall(FunctionCall expr, Void arg, List<Void> argumentsResult) {
			if (expr.getFunction() instanceof ConfiguredScript function) {
				_callees.add(function.getName());
				return null;
			}
			SideEffect effect = expr.getSideEffect();
			if (effect == SideEffect.OUTSIDE && _outsideFunction == null) {
				_outsideFunction = expr.getName();
			}
			_sideEffect = _sideEffect.max(effect);
			return null;
		}

	}

}
