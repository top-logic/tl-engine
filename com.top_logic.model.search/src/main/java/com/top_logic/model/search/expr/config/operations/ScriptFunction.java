/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations;

import java.util.List;

import com.top_logic.base.services.simpleajax.HTMLFragment;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.thread.DryRun;
import com.top_logic.model.TLType;
import com.top_logic.model.search.expr.EvalContext;
import com.top_logic.model.search.expr.FunctionCall;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.SideEffect;
import com.top_logic.model.search.expr.config.Argument;
import com.top_logic.model.search.expr.config.MethodResolver;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.config.dom.Expr.Method;
import com.top_logic.tool.boundsec.BoundCommandGroup;

/**
 * Description of a TL-Script function: its arguments, its help, its implementation, and everything the
 * compiler and the access check must know about it.
 *
 * <p>
 * A function implemented in Java is a static method of a {@link TLScriptFunctions} class and described
 * by a {@link TLScriptMethod}. Other descriptions exist for functions that are not known before the
 * application is started, e.g. scripts stored in the configuration. They are delivered by a
 * {@link MethodResolver}.
 * </p>
 *
 * @see FunctionCall
 */
public abstract class ScriptFunction {

	private final String _name;

	/**
	 * Creates a {@link ScriptFunction}.
	 *
	 * @param name
	 *        See {@link #getName()}.
	 */
	protected ScriptFunction(String name) {
		_name = name;
		String declaredOperation = FunctionOperations.declaredOperation(getClass());
		if (declaredOperation != null) {
			// An unknown operation is a configuration error.
			FunctionOperations.resolve(name, declaredOperation);
		}
	}

	/**
	 * The name of the function in scripts.
	 */
	public final String getName() {
		return _name;
	}

	/**
	 * Description of the arguments of this function.
	 *
	 * @see ArgumentDescriptor#builder()
	 */
	public abstract ArgumentDescriptor descriptor();

	/**
	 * The help text of this function, <code>null</code> if there is none.
	 */
	public HTMLFragment documentation() {
		return null;
	}

	/**
	 * Creates the expression for a call in a script.
	 *
	 * @param call
	 *        The source of the call.
	 * @param arguments
	 *        The translated arguments of the call.
	 * @throws ConfigurationException
	 *         If the arguments are invalid.
	 */
	public final SearchExpression build(Method call, Argument[] arguments) throws ConfigurationException {
		return build(call, descriptor().unwrap(call.getName(), arguments));
	}

	/**
	 * Creates the expression for a call with positional arguments.
	 *
	 * @param call
	 *        The source of the call for error reporting, <code>null</code> if there is none.
	 * @param arguments
	 *        A value for each argument of the {@link #descriptor()}.
	 * @return In general, a {@link FunctionCall} that {@link FunctionCall#usesSecurity() uses security}.
	 * @throws ConfigurationException
	 *         If the arguments are invalid.
	 */
	public SearchExpression build(Expr call, SearchExpression[] arguments) throws ConfigurationException {
		return new FunctionCall(this, arguments, true);
	}

	/**
	 * The type of the expressions {@link #build(Expr, SearchExpression[])} creates.
	 *
	 * <p>
	 * An abstract type tells that expressions of different types are created.
	 * </p>
	 */
	public Class<? extends SearchExpression> getExpressionType() {
		return FunctionCall.class;
	}

	/**
	 * The id of the operation this function declares to require: the one the current user must hold on
	 * the security root to call the function from a script that is evaluated with the user's access
	 * rights, unless the configuration of the functions assigns the function another operation.
	 *
	 * <p>
	 * A function declares the operation with a {@link RequiresOperation} annotation.
	 * </p>
	 *
	 * @return The {@link BoundCommandGroup#getID() id} of the declared operation, or
	 *         <code>null</code>, if the function declares none.
	 *
	 * @see SearchBuilder#getRequiredOperation(String)
	 */
	public String getDeclaredOperation() {
		return FunctionOperations.declaredOperation(getClass());
	}

	/**
	 * Computes the type of the result.
	 *
	 * @param argumentTypes
	 *        The types of the arguments, <code>null</code> for an unknown one.
	 * @return The type of the result, <code>null</code> if it is not known.
	 */
	public TLType getType(List<TLType> argumentTypes) {
		return null;
	}

	/**
	 * Whether a call does not modify state.
	 *
	 * <p>
	 * A call that is free of side effects can be re-ordered when a script is compiled.
	 * </p>
	 *
	 * @param arguments
	 *        The argument expressions of the call.
	 */
	public boolean isSideEffectFree(SearchExpression[] arguments) {
		return false;
	}

	/**
	 * What a call of this function does besides computing its result.
	 *
	 * <p>
	 * The answer is about the function itself, not about the functions called in its arguments or, for
	 * a configured function, in its body: Those decide for themselves.
	 * </p>
	 *
	 * <p>
	 * While {@link #isSideEffectFree(SearchExpression[])} tells the compiler which calls it may
	 * re-order, this method decides who may execute the function at all: a script that must only read
	 * calls no function with an effect, and a {@link DryRun} skips a function with an effect
	 * {@link SideEffect#OUTSIDE outside the database}. A function that is not free of side effects
	 * therefore counts as having such an effect, unless it overrides this method.
	 * </p>
	 *
	 * @param arguments
	 *        The argument expressions of the call.
	 *
	 * @implSpec Must return {@link SideEffect#NONE}, if the call is
	 *           {@link #isSideEffectFree(SearchExpression[]) free of side effects}.
	 */
	public SideEffect getSideEffect(SearchExpression[] arguments) {
		return isSideEffectFree(arguments) ? SideEffect.NONE : SideEffect.OUTSIDE;
	}

	/**
	 * Whether a call that is {@link #isSideEffectFree(SearchExpression[]) free of side effects} can be
	 * replaced by its result when the script is compiled.
	 *
	 * <p>
	 * The result must depend on the arguments only: not on the current user, not on the time, and not
	 * on the content of the database.
	 * </p>
	 *
	 * @param arguments
	 *        The values of the arguments.
	 */
	public boolean canEvaluateAtCompileTime(Object[] arguments) {
		return false;
	}

	/**
	 * Whether a call with the same arguments behaves differently, if it does not
	 * {@link FunctionCall#usesSecurity() use security}.
	 */
	public boolean dependsOnSecurity() {
		return true;
	}

	/**
	 * Computes the result of a call without evaluating all of its arguments.
	 *
	 * @param call
	 *        The evaluated call.
	 * @param definitions
	 *        The context of the evaluation.
	 * @return The result, <code>null</code> if the arguments must be evaluated.
	 */
	public CallProperties.Computed compute(FunctionCall call, EvalContext definitions) {
		return null;
	}

	/**
	 * Calls the function.
	 *
	 * @param call
	 *        The evaluated call, for its {@link FunctionCall#usesSecurity() security setting} and for
	 *        error messages.
	 * @param arguments
	 *        The values of the arguments.
	 * @param definitions
	 *        The context of the evaluation, <code>null</code> when the script is compiled.
	 * @return The result of the call.
	 */
	public abstract Object eval(FunctionCall call, Object[] arguments, EvalContext definitions);

	@Override
	public String toString() {
		return _name;
	}

}
