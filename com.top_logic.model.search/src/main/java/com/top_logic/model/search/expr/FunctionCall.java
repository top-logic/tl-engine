/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import java.util.Arrays;
import java.util.List;

import com.top_logic.basic.annotation.FrameworkInternal;
import com.top_logic.basic.thread.DryRun;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.model.TLType;
import com.top_logic.model.search.WithSecurityCheck;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.search.expr.config.operations.CallProperties;
import com.top_logic.model.search.expr.config.operations.FunctionOperations;
import com.top_logic.model.search.expr.config.operations.ScriptFunction;
import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.visit.Visitor;
import com.top_logic.model.security.DiscoverRight;
import com.top_logic.util.error.TopLogicException;

/**
 * Call of a {@link ScriptFunction}.
 *
 * <p>
 * The {@link #usesSecurity() security flag} is a mandatory constructor argument so that it cannot be
 * lost when an expression is reconstructed (e.g. during {@link #copy(SearchExpression[]) copying} or by
 * a rewriter that replaces a node). A call in a script is constructed with security enabled.
 * </p>
 */
public final class FunctionCall extends SearchExpression implements WithSecurityCheck {

	private final ScriptFunction _function;

	private SearchExpression[] _arguments;

	private boolean _usesSecurity;

	/**
	 * Creates a {@link FunctionCall}.
	 *
	 * @param function
	 *        See {@link #getFunction()}.
	 * @param arguments
	 *        See {@link #getArguments()}.
	 * @param usesSecurity
	 *        See {@link #usesSecurity()}.
	 */
	public FunctionCall(ScriptFunction function, SearchExpression[] arguments, boolean usesSecurity) {
		_function = function;
		_arguments = arguments;
		_usesSecurity = usesSecurity;
	}

	/**
	 * A call of the same function with other arguments.
	 */
	public FunctionCall copy(SearchExpression[] arguments) {
		return new FunctionCall(_function, arguments, _usesSecurity);
	}

	/**
	 * The called function.
	 */
	public ScriptFunction getFunction() {
		return _function;
	}

	/**
	 * The name of the {@link #getFunction() function}.
	 */
	public String getName() {
		return _function.getName();
	}

	/**
	 * The arguments of the call.
	 */
	public SearchExpression[] getArguments() {
		return _arguments;
	}

	/**
	 * @see #getArguments()
	 */
	public void setArguments(SearchExpression[] arguments) {
		_arguments = arguments;
	}

	@Override
	public boolean usesSecurity() {
		return _usesSecurity;
	}

	@Override
	public void setUsesSecurity(boolean value) {
		_usesSecurity = value;
	}

	@Override
	public Object getId() {
		return _function;
	}

	@Override
	public <R, A> R visit(Visitor<R, A> visitor, A arg) {
		return visitor.visitFunctionCall(this, arg);
	}

	/**
	 * The type of the result for arguments of the given types.
	 *
	 * @see ScriptFunction#getType(List)
	 */
	public TLType getType(List<TLType> argumentTypes) {
		return _function.getType(argumentTypes);
	}

	/**
	 * Whether this call does not modify state.
	 *
	 * @see ScriptFunction#isSideEffectFree(SearchExpression[])
	 */
	public boolean isSideEffectFree() {
		return _function.isSideEffectFree(_arguments);
	}

	/**
	 * What this call does besides computing its result.
	 *
	 * @see ScriptFunction#getSideEffect(SearchExpression[])
	 */
	public SideEffect getSideEffect() {
		return _function.getSideEffect(_arguments);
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
		return _function.canEvaluateAtCompileTime(arguments) && getRequiredOperation() == null;
	}

	/**
	 * Evaluates this call when the script is compiled.
	 *
	 * @param arguments
	 *        The values of the arguments.
	 */
	@FrameworkInternal
	public Object evalAtCompileTime(Object[] arguments) {
		return _function.eval(this, arguments, null);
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
		return SearchBuilder.requiredOperation(getName(), _function.getDeclaredOperation());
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

		CallProperties.Computed computed = _function.compute(this, definitions);
		if (computed != null) {
			return computed.value();
		}

		SearchExpression[] argExprs = _arguments;
		Object[] arguments = new Object[argExprs.length];
		for (int n = 0, cnt = arguments.length; n < cnt; n++) {
			SearchExpression argument = argExprs[n];
			arguments[n] = argument == null ? null : argument.eval(definitions);
		}

		if (skipInDryRun(arguments)) {
			return null;
		}
		return _function.eval(this, arguments, definitions);
	}

	/**
	 * Checks that the current user holds the {@link #getRequiredOperation() required operation}, if
	 * this call {@link #usesSecurity() uses security}.
	 *
	 * @see FunctionOperations#check(boolean, String, String)
	 */
	private void checkOperation() {
		if (_usesSecurity) {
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
			&& (_usesSecurity || !dependsOnSecurity());
	}

	/**
	 * Whether a call with the same arguments behaves differently, if it does not
	 * {@link #usesSecurity() use security}.
	 */
	private boolean dependsOnSecurity() {
		return _function.dependsOnSecurity() || getRequiredOperation() != null;
	}

}
