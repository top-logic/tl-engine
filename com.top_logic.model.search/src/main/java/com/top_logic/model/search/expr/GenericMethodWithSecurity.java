/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */

package com.top_logic.model.search.expr;

import com.top_logic.model.search.WithSecurityCheck;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.search.expr.config.operations.FunctionOperations;
import com.top_logic.model.search.expr.config.operations.MethodBuilder;
import com.top_logic.model.search.expr.config.operations.RequiresOperation;
import com.top_logic.model.search.expr.query.Args;
import com.top_logic.util.error.TopLogicException;

/**
 * Base class for a {@link GenericMethod} that is a {@link WithSecurityCheck}.
 *
 * <p>
 * The {@link #usesSecurity() security flag} is a mandatory constructor argument so that it cannot be
 * lost when an expression is reconstructed (e.g. during {@link #copy(SearchExpression[]) copying} or
 * by a rewriter that replaces a node). Subclasses must forward the flag through their constructor
 * and reproduce it in their {@link #copy(SearchExpression[])} implementation. A fresh expression
 * (created by a {@link com.top_logic.model.search.expr.config.operations.MethodBuilder}) is normally
 * constructed with security enabled.
 * </p>
 *
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 *
 * @see SearchExpressionWithSecurity
 *      Counterpart for plain {@link SearchExpression} based expressions.
 */
public abstract class GenericMethodWithSecurity extends GenericMethod implements WithSecurityCheck {

	private boolean _usesSecurity;

	/**
	 * Creates a new {@link GenericMethodWithSecurity}.
	 *
	 * @param usesSecurity
	 *        See {@link #usesSecurity()}.
	 */
	protected GenericMethodWithSecurity(String name, SearchExpression[] arguments, boolean usesSecurity) {
		super(name, arguments);
		_usesSecurity = usesSecurity;
	}

	@Override
	public boolean usesSecurity() {
		return _usesSecurity;
	}

	@Override
	public void setUsesSecurity(boolean value) {
		_usesSecurity = value;
	}

	/**
	 * Whether a call with the same arguments behaves differently, if it does not
	 * {@link #usesSecurity() use security}.
	 */
	protected boolean dependsOnSecurity() {
		return true;
	}

	/**
	 * The id of the operation the current user must hold on the security root to call this function
	 * from an evaluation that {@link #usesSecurity() uses security}, or <code>null</code>, if the
	 * function is open to every user.
	 *
	 * <p>
	 * This is the operation the configuration of the functions assigns to the function with the
	 * {@link #getName() name} of this call, or else the {@link #getDeclaredOperation() declared}
	 * one.
	 * </p>
	 *
	 * @see SearchBuilder#getRequiredOperation(String)
	 */
	public final String getRequiredOperation() {
		return SearchBuilder.requiredOperation(getName(), getDeclaredOperation());
	}

	/**
	 * The id of the operation this function declares to require, or <code>null</code>, if it
	 * declares none.
	 *
	 * <p>
	 * A function declares the operation with a {@link RequiresOperation} annotation at its class.
	 * </p>
	 *
	 * @see MethodBuilder#getDeclaredOperation()
	 */
	public String getDeclaredOperation() {
		return FunctionOperations.declaredOperation(getClass());
	}

	/**
	 * Checks the {@link #getRequiredOperation() required operation} before the function is
	 * evaluated.
	 *
	 * @throws TopLogicException
	 *         If the current user does not hold the operation on the security root.
	 * @see FunctionOperations#check(boolean, String, String)
	 */
	@Override
	public Object internalEval(EvalContext definitions, Args args) {
		checkOperation();
		return super.internalEval(definitions, args);
	}

	/**
	 * Checks that the current user holds the {@link #getRequiredOperation() required operation}, if
	 * this call {@link #usesSecurity() uses security}.
	 */
	protected final void checkOperation() {
		if (usesSecurity()) {
			String operationId = getRequiredOperation();
			if (operationId != null) {
				FunctionOperations.check(true, getName(), operationId);
			}
		}
	}

	/**
	 * A function {@link #getRequiredOperation() requiring an operation} depends on the current
	 * user and on the security setting of the calling script, so a call with literal arguments is
	 * not replaced by its value when the expression is compiled.
	 */
	@Override
	public boolean canEvaluateAtCompileTime(Object[] arguments) {
		return getRequiredOperation() == null;
	}

}
