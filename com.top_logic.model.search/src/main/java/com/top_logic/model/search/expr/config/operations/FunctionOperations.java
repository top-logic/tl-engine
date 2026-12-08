/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations;

import com.top_logic.basic.util.ResKey;
import com.top_logic.model.search.WithSecurityCheck;
import com.top_logic.model.security.CheckedObjects;
import com.top_logic.tool.boundsec.BoundCommandGroup;
import com.top_logic.tool.boundsec.BoundHelper;
import com.top_logic.tool.boundsec.simple.CommandGroupRegistry;
import com.top_logic.util.TLContext;
import com.top_logic.util.error.TopLogicException;

/**
 * The operations a TL-Script function may require of its caller, and the check of them.
 *
 * <p>
 * A function that reads the configuration of the application or has an effect outside of it names
 * an operation. In a script that is evaluated with the access rights of the current user, the user
 * must hold that operation on the security root. An application grants the operation to its roles in
 * the entry of the security root singleton in the configuration of the access rights.
 * </p>
 *
 * @see RequiresOperation
 */
public final class FunctionOperations {

	/**
	 * Id of the operation of administering the application, required by functions that read or
	 * change the configuration and the technical state of the application.
	 */
	public static final String ADMINISTRATION = "Administration";

	/**
	 * Id of the operation of communicating with systems outside of the application, required by
	 * functions that send messages or call other systems.
	 */
	public static final String EXTERNAL_COMMUNICATION = "ExternalCommunication";

	private FunctionOperations() {
		// Utility class.
	}

	/**
	 * The id of the operation the given function implementation {@link RequiresOperation declares}
	 * to require.
	 *
	 * @param implementation
	 *        The class of the expression implementing a function, or a {@link TLScriptFunctions}
	 *        class.
	 * @return The {@link RequiresOperation#value() id} of the required operation, or
	 *         <code>null</code>, if the class declares none.
	 */
	public static String declaredOperation(Class<?> implementation) {
		RequiresOperation annotation = implementation.getAnnotation(RequiresOperation.class);
		return annotation == null ? null : annotation.value();
	}

	/**
	 * Resolves the operation with the given id that the function with the given name requires.
	 *
	 * @param functionName
	 *        The name of the function requiring the operation, for the error message.
	 * @param operationId
	 *        The {@link BoundCommandGroup#getID() id} of the operation.
	 * @return The operation, never <code>null</code>.
	 * @throws IllegalArgumentException
	 *         If the id names no command group of the {@link CommandGroupRegistry}.
	 */
	public static BoundCommandGroup resolve(String functionName, String operationId) {
		BoundCommandGroup operation = CommandGroupRegistry.resolve(operationId);
		if (operation == null) {
			throw new IllegalArgumentException("The operation '" + operationId
				+ "' required by the TL-Script function '" + functionName + "' is no command group of the "
				+ CommandGroupRegistry.class.getSimpleName() + ".");
		}
		return operation;
	}

	/**
	 * Checks that the current user may call a function requiring the operation with the given id.
	 *
	 * @param operationId
	 *        The {@link BoundCommandGroup#getID() id} of the required operation, e.g.
	 *        {@link #ADMINISTRATION} or {@link #EXTERNAL_COMMUNICATION}.
	 * @throws IllegalArgumentException
	 *         If the id names no command group of the {@link CommandGroupRegistry}.
	 * @see #check(boolean, String, BoundCommandGroup)
	 */
	public static void check(boolean usesSecurity, String functionName, String operationId) {
		if (!usesSecurity) {
			return;
		}
		check(usesSecurity, functionName, resolve(functionName, operationId));
	}

	/**
	 * Checks that the current user may call a function requiring the given operation.
	 *
	 * <p>
	 * A call from an evaluation without security is not checked. Otherwise, the current user must
	 * hold the operation on the security root, decided by the access check of the application as
	 * for every other object.
	 * </p>
	 *
	 * @param usesSecurity
	 *        Whether the call is evaluated with the access rights of the current user, see
	 *        {@link WithSecurityCheck#usesSecurity()}.
	 * @param functionName
	 *        The name of the called function, for the error message.
	 * @param operation
	 *        The required operation.
	 * @throws TopLogicException
	 *         If the current user does not hold the operation on the security root.
	 */
	public static void check(boolean usesSecurity, String functionName, BoundCommandGroup operation) {
		if (!usesSecurity) {
			return;
		}
		Object securityRoot = BoundHelper.getInstance().getDefaultObject();
		if (CheckedObjects.checkStored(TLContext.currentUser(), securityRoot, operation).isAllowed()) {
			return;
		}
		String operationId = operation.getID();
		ResKey operationLabel = ResKey.fallback(
			com.top_logic.tool.boundsec.simple.I18NConstants.COMMAND_GROUP_NAMES.key(operationId),
			ResKey.text(operationId));
		throw new TopLogicException(
			I18NConstants.ERROR_OPERATION_REQUIRED__FUNCTION_OPERATION.fill(functionName, operationLabel));
	}

}
