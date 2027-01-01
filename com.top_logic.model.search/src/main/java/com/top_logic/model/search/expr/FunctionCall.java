/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.function.UnaryOperator;

import com.top_logic.basic.annotation.FrameworkInternal;
import com.top_logic.basic.thread.DryRun;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.model.TLType;
import com.top_logic.model.search.WithSecurityCheck;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.search.expr.config.operations.CallProperties;
import com.top_logic.model.search.expr.config.operations.FunctionOperations;
import com.top_logic.model.search.expr.config.operations.ScriptFunction;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.visit.ToString;
import com.top_logic.model.security.DiscoverRight;
import com.top_logic.util.error.TopLogicException;

/**
 * Call of a {@link ScriptFunction}.
 *
 * <p>
 * The {@link #usesSecurity() security flag} is a mandatory constructor argument so that it cannot be
 * lost when an expression is reconstructed by a
 * processing that replaces a node. A call in a script is constructed with security enabled.
 * </p>
 *
 * @param function
 *        The called function.
 * @param arguments
 *        The arguments of the call, <code>null</code> for an optional argument that is not given.
 * @param usesSecurity
 *        See {@link #usesSecurity()}.
 */
public record FunctionCall(ScriptFunction function, List<SearchExpression> arguments, boolean usesSecurity)
		implements SearchExpression, WithSecurityCheck {

	/**
	 * Creates a {@link FunctionCall}.
	 */
	public FunctionCall {
		arguments = Collections.unmodifiableList(new ArrayList<>(arguments));
	}

	/**
	 * Creates a {@link FunctionCall} from the arguments passed to
	 * {@link ScriptFunction#build(Expr, SearchExpression[])}.
	 */
	public FunctionCall(ScriptFunction function, SearchExpression[] arguments, boolean usesSecurity) {
		this(function, Arrays.asList(arguments), usesSecurity);
	}

	/**
	 * The name of the {@link #function() function}.
	 */
	public String getName() {
		return function().getName();
	}

	@Override
	public Object getId() {
		return function();
	}

	/**
	 * The type of the result for arguments of the given types.
	 *
	 * @see ScriptFunction#getType(List)
	 */
	public TLType getType(List<TLType> argumentTypes) {
		return function().getType(argumentTypes);
	}

	/**
	 * Whether this call does not modify state.
	 *
	 * @see ScriptFunction#isSideEffectFree(SearchExpression[])
	 */
	public boolean isSideEffectFree() {
		return function().isSideEffectFree(argumentArray());
	}

	/**
	 * The {@link #arguments()} in the form a {@link ScriptFunction} takes them.
	 */
	public SearchExpression[] argumentArray() {
		return arguments.toArray(SearchExpression[]::new);
	}

	/**
	 * What this call does besides computing its result.
	 *
	 * @see ScriptFunction#getSideEffect(SearchExpression[])
	 */
	public SideEffect getSideEffect() {
		return function().getSideEffect(argumentArray());
	}

	/**
	 * Whether this call can be {@link #evalAtCompileTime(Object[]) replaced by its result} when the
	 * script is compiled.
	 *
	 * <p>
	 * A function {@link #getRequiredOperation() requiring an operation} depends on the current user and
	 * on the security setting of the calling script, so it is always called when the script runs.
	 * </p>
	 *
	 * @param arguments
	 *        The values of the arguments.
	 *
	 * @see ScriptFunction#canEvaluateAtCompileTime(Object[])
	 */
	public boolean canEvaluateAtCompileTime(Object[] arguments) {
		return function().canEvaluateAtCompileTime(arguments) && getRequiredOperation() == null;
	}

	/**
	 * Evaluates this call when the script is compiled.
	 *
	 * @param arguments
	 *        The values of the arguments.
	 */
	@FrameworkInternal
	public Object evalAtCompileTime(Object[] arguments) {
		return function().eval(this, arguments, null);
	}

	/**
	 * The id of the operation the current user must hold on the security root to call the function from
	 * an evaluation that {@link #usesSecurity() uses security}, or <code>null</code>, if the function is
	 * open to every user.
	 *
	 * <p>
	 * This is the operation the configuration of the functions assigns to the function, or else the
	 * {@link ScriptFunction#getDeclaredOperation() declared} one.
	 * </p>
	 *
	 * @see SearchBuilder#getRequiredOperation(String)
	 */
	public String getRequiredOperation() {
		return SearchBuilder.requiredOperation(getName(), function().getDeclaredOperation());
	}

	/**
	 * Checks the {@link #getRequiredOperation() required operation}, evaluates the arguments and calls
	 * the function with their values.
	 *
	 * <p>
	 * In a {@link DryRun}, a function with an effect {@link SideEffect#OUTSIDE outside the database} is
	 * not called, but recorded, and the result is <code>null</code>.
	 * </p>
	 *
	 * @throws TopLogicException
	 *         If the current user does not hold the operation on the security root.
	 */
	@Override
	public Object internalEval(EvalContext definitions, Args args) {
		checkOperation();

		CallProperties.Computed computed = function().compute(this, definitions);
		if (computed != null) {
			return computed.value();
		}

		Object[] values = new Object[arguments.size()];
		for (int n = 0, cnt = values.length; n < cnt; n++) {
			SearchExpression argument = arguments.get(n);
			values[n] = argument == null ? null : argument.eval(definitions);
		}

		if (skipInDryRun(values)) {
			return null;
		}
		return function().eval(this, values, definitions);
	}

	/**
	 * Checks that the current user holds the {@link #getRequiredOperation() required operation}, if
	 * this call {@link #usesSecurity() uses security}.
	 *
	 * @see FunctionOperations#check(boolean, String, String)
	 */
	private void checkOperation() {
		if (usesSecurity()) {
			String operationId = getRequiredOperation();
			if (operationId != null) {
				FunctionOperations.check(true, getName(), operationId);
			}
		}
	}

	/**
	 * Records the call with the given arguments, if it must not be executed in the current
	 * {@link DryRun}.
	 *
	 * @return Whether the call must not be executed.
	 */
	private boolean skipInDryRun(Object[] arguments) {
		DryRun dryRun = DryRun.current();
		if (dryRun == null || getSideEffect() != SideEffect.OUTSIDE) {
			return false;
		}
		if (isEvaluatedForUser()) {
			dryRun.skip(getName(), Arrays.asList(arguments));
		} else {
			// The arguments may contain values that the user must not see.
			dryRun.skip(getName());
		}
		return true;
	}

	/**
	 * Whether the arguments of this call are computed with the rights of the current user.
	 */
	private boolean isEvaluatedForUser() {
		return DiscoverRight.isComputedForUser() && !ThreadContext.isSecurityBypassed()
			&& (usesSecurity() || !dependsOnSecurity());
	}

	/**
	 * Whether a call with the same arguments behaves differently, if it does not
	 * {@link #usesSecurity() use security}.
	 */
	private boolean dependsOnSecurity() {
		return function().dependsOnSecurity() || getRequiredOperation() != null;
	}

	@Override
	public FunctionCall mapParts(UnaryOperator<SearchExpression> mapping) {
		List<SearchExpression> newArguments = SearchExpression.mapAll(arguments, mapping);
		return newArguments == arguments ? this
			: new FunctionCall(function, newArguments, usesSecurity);
	}

	@Override
	public FunctionCall withSecurity(boolean newUsesSecurity) {
		return newUsesSecurity == usesSecurity ? this
			: new FunctionCall(function, arguments, newUsesSecurity);
	}

	@Override
	public String toString() {
		return ToString.toString(this);
	}

}
