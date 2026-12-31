/*
 * SPDX-FileCopyrightText: 2018 (c) Business Operation Systems GmbH <info@top-logic.com>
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
import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.visit.Visitor;
import com.top_logic.model.security.DiscoverRight;

/**
 * Base class for custom expression implementations.
 * 
 * <p>
 * Note: Whenever possible, consider implementing {@link GenericMethod} instead to enable the
 * constant folding optimization.
 * </p>
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public abstract class GenericMethod extends SearchExpression {

	private final String _name;

	private SearchExpression[] _args;

	/**
	 * Creates a {@link GenericMethod}.
	 *
	 * @param name
	 *        See {@link #getName()}.
	 * @param arguments
	 *        See {@link #getArguments()}
	 */
	protected GenericMethod(String name, SearchExpression[] arguments) {
		_name = name;
		_args = arguments;
	}

	/**
	 * Creates a {@link SearchExpression} implementing the same generic method but invoked with
	 * other arguments.
	 * 
	 * @param arguments
	 *        Copies of the argument expressions of the method.
	 */
	public abstract GenericMethod copy(SearchExpression[] arguments);

	/**
	 * The name of the method.
	 */
	public String getName() {
		return _name;
	}

	/**
	 * The arguments to the method.
	 */
	public SearchExpression[] getArguments() {
		return _args;
	}

	/**
	 * @see #getArguments()
	 */
	public void setArguments(SearchExpression[] args) {
		_args = args;
	}

	@Override
	public <R, A> R visit(Visitor<R, A> visitor, A arg) {
		return visitor.visitGenericMethod(this, arg);
	}

	/**
	 * Evaluates the arguments and calls the function with their values.
	 *
	 * <p>
	 * In a {@link DryRun}, a function with an effect {@link SideEffect#OUTSIDE outside the database}
	 * is not called, but recorded, and the result is <code>null</code>.
	 * </p>
	 */
	@Override
	public Object internalEval(EvalContext definitions, Args args) {
		SearchExpression[] argExprs = getArguments();
		Object[] arguments = new Object[argExprs.length];
		for (int n = 0, cnt = arguments.length; n < cnt; n++) {
			arguments[n] = eval(argExprs[n], definitions);
		}

		if (skipInDryRun(arguments)) {
			return null;
		}
		return eval(arguments, definitions);
	}

	/**
	 * Records the call with the given arguments, if it must not be executed in the current
	 * {@link DryRun}.
	 *
	 * @return Whether the call must not be executed.
	 */
	private boolean skipInDryRun(Object[] arguments) {
		if (isSideEffectFree()) {
			return false;
		}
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
			&& !(this instanceof GenericMethodWithSecurity method
				&& method.dependsOnSecurity() && !method.usesSecurity());
	}

	private Object eval(SearchExpression expr, EvalContext definitions) {
		return expr == null ? null : expr.eval(definitions);
	}

	/**
	 * Compute the type of the method result.
	 * @param argumentTypes
	 *        The types of the arguments.
	 *
	 * @return The type of the result.
	 */
	public abstract TLType getType(List<TLType> argumentTypes);

	/**
	 * Whether the {@link #eval(Object[], EvalContext)} implementation does not modify
	 * state.
	 * 
	 * <p>
	 * A side-effect-free function can be freely re-ordered during expression compilation.
	 * </p>
	 */
	public boolean isSideEffectFree() {
		return true;
	}

	/**
	 * What a call of this function does besides computing its result.
	 *
	 * <p>
	 * The answer is about the function itself, not about the functions called in its
	 * {@link #getArguments() arguments} or, for a configured function, in its body: Those decide for
	 * themselves.
	 * </p>
	 *
	 * <p>
	 * While {@link #isSideEffectFree()} tells the compiler which calls it may re-order, this method
	 * decides who may execute the function at all: a script that must only read calls no function
	 * with an effect, and a {@link DryRun} skips a function with an effect
	 * {@link SideEffect#OUTSIDE outside the database}. A function that is not
	 * {@link #isSideEffectFree() free of side effects} therefore counts as having such an effect,
	 * unless it overrides this method.
	 * </p>
	 *
	 * @implSpec Must return {@link SideEffect#NONE}, if {@link #isSideEffectFree()}.
	 */
	public SideEffect getSideEffect() {
		return isSideEffectFree() ? SideEffect.NONE : SideEffect.OUTSIDE;
	}

	/**
	 * Whether the {@link #eval(Object[], EvalContext)} can be evaluated during expression
	 * compilation.
	 * 
	 * @implSpec An {@link GenericMethod} can be evaluated at compile time if it does not access
	 *           data that are not specified in the arguments, e.g. "calculate the length of a
	 *           {@link String}" can be evaluated at compile time because the string always has the
	 *           same length, whereas "current timestamp" cannot be evaluated at compile time
	 *           because if the expression is evaluated now , a different value will be returned
	 *           returned, than if it is evaluated tomorrow.
	 *           <p>
	 *           <b>Note:</b> Implementations returning <code>true</code> must not access the
	 *           {@link EvalContext context} in {@link #eval(Object[], EvalContext)} because there
	 *           is no such context at compile time.
	 *           </p>
	 * 
	 * @param arguments
	 *        Arguments that would be given to {@link #eval(Object[], EvalContext)}
	 */
	public boolean canEvaluateAtCompileTime(Object[] arguments) {
		return true;
	}

	/**
	 * Performs the evaluation on concrete values computed from sub expressions.
	 * 
	 * @param arguments
	 *        The arguments to the method.
	 * @param definitions
	 *        See {@link SearchExpression#evalWith(EvalContext, Args)}.
	 *
	 * @return The result of the invocation.
	 */
	protected abstract Object eval(Object[] arguments, EvalContext definitions);

	/**
	 * Evaluates this method at compile time.
	 * 
	 * @param arguments
	 *        Compile time arguments
	 */
	@FrameworkInternal
	public final Object evalAtCompileTime(Object[] arguments) {
		return eval(arguments, null);
	}

}
