/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations;

import static java.lang.annotation.RetentionPolicy.*;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

import com.top_logic.model.search.WithSecurityCheck;
import com.top_logic.tool.boundsec.BoundCommandGroup;
import com.top_logic.tool.boundsec.simple.CommandGroupRegistry;

/**
 * Names the operation the current user must hold on the security root to call a
 * {@link TLScriptFunctions} method, or any method of a {@link TLScriptFunctions} class, from a
 * script that is evaluated with the user's access rights.
 *
 * <p>
 * A call from a {@link WithSecurityCheck#usesSecurity() secured} evaluation by a user who does not
 * hold the operation fails with a permission error naming the function and the operation, see
 * {@link FunctionOperations#check(boolean, String, BoundCommandGroup)}. A call from an evaluation
 * without security is not checked. An annotation at the method takes precedence over the one at its
 * class.
 * </p>
 *
 * <p>
 * The operation is resolved when the function is registered: a {@link #value()} that is no command
 * group of the {@link CommandGroupRegistry} is a configuration error.
 * </p>
 *
 * <p>
 * A function annotated this way depends on the current user and is therefore never evaluated at
 * compile time, even if it is annotated {@link SideEffectFree} with
 * {@link SideEffectFree#canEvaluateAtCompileTime()}.
 * </p>
 *
 * @see FunctionOperations
 * @see TLScriptMethod
 */
@Target({ ElementType.METHOD, ElementType.TYPE })
@Retention(RUNTIME)
public @interface RequiresOperation {

	/**
	 * The {@link BoundCommandGroup#getID() id} of the required operation, e.g.
	 * {@link FunctionOperations#ADMINISTRATION} or {@link FunctionOperations#EXTERNAL_COMMUNICATION}.
	 */
	String value();

}
