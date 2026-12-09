/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations;

import static java.lang.annotation.RetentionPolicy.*;

import java.lang.annotation.ElementType;
import java.lang.annotation.Inherited;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

import com.top_logic.model.search.WithSecurityCheck;
import com.top_logic.model.search.expr.GenericMethodWithSecurity;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.tool.boundsec.BoundCommandGroup;
import com.top_logic.tool.boundsec.simple.CommandGroupRegistry;

/**
 * Names the operation the current user must hold on the security root to call a TL-Script function
 * from a script that is evaluated with the user's access rights.
 *
 * <p>
 * The annotation is placed at a {@link TLScriptFunctions} method, at a {@link TLScriptFunctions}
 * class for all of its methods, or at the {@link GenericMethodWithSecurity} class implementing a
 * function. A subclass inherits the annotation of its superclass.
 * </p>
 *
 * <p>
 * A call from a {@link WithSecurityCheck#usesSecurity() secured} evaluation by a user who does not
 * hold the operation fails with a permission error naming the function and the operation. A call
 * from an evaluation without security is not checked. An annotation at the method takes precedence
 * over the one at its class.
 * </p>
 *
 * <p>
 * The operation is resolved when the function is registered: a {@link #value()} that is no command
 * group of the {@link CommandGroupRegistry} is a configuration error. The registry of the functions
 * lists the functions with their operation.
 * </p>
 *
 * <p>
 * The configuration of the functions can assign a single function another operation, see
 * {@link com.top_logic.model.search.expr.config.SearchBuilder.Config#getRequiredOperations()}.
 * </p>
 *
 * <p>
 * A function annotated this way depends on the current user and is therefore never evaluated at
 * compile time, even if it is annotated {@link SideEffectFree} with
 * {@link SideEffectFree#canEvaluateAtCompileTime()}.
 * </p>
 *
 * @implNote The check of a call is {@link FunctionOperations#check(boolean, String, BoundCommandGroup)},
 *           the functions with their operation are reported by
 *           {@link SearchBuilder#getRequiredOperations()}.
 *
 * @see FunctionOperations
 * @see TLScriptMethod
 * @see MethodBuilder#getDeclaredOperation()
 */
@Target({ ElementType.METHOD, ElementType.TYPE })
@Retention(RUNTIME)
@Inherited
public @interface RequiresOperation {

	/**
	 * The {@link BoundCommandGroup#getID() id} of the required operation, e.g.
	 * {@link FunctionOperations#ADMINISTRATION} or {@link FunctionOperations#EXTERNAL_COMMUNICATION}.
	 */
	String value();

}
