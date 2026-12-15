/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.security.selfservice.invitation.script;

import com.top_logic.model.TLObject;
import com.top_logic.model.security.CheckedObjects;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.util.TLContext;
import com.top_logic.util.error.TopLogicException;

/**
 * Check of a TL-Script function that has an effect for an object which its caller could not cause
 * with the access rights on the object alone, e.g. sending the mail of an invitation.
 *
 * <p>
 * In a script evaluated with the access rights of the current user, such a function requires that
 * the user may change the object. An object created in the current transaction counts as changeable
 * by its creator, as the access check decides for every object that is not stored yet.
 * </p>
 */
final class ObjectChangeCheck {

	private ObjectChangeCheck() {
		// Utility class.
	}

	/**
	 * Checks that the current user may call the given function for the given object.
	 *
	 * @param usesSecurity
	 *        Whether the call is evaluated with the access rights of the current user. A call from
	 *        an evaluation without security is not checked.
	 * @param functionName
	 *        The name of the called function, for the error message.
	 * @param object
	 *        The object the function has its effect for.
	 * @throws TopLogicException
	 *         With {@link I18NConstants#ERROR_CHANGE_RIGHT_REQUIRED__FUNCTION_OBJECT}, if the
	 *         current user does not hold {@link SimpleBoundCommandGroup#WRITE} on the object.
	 */
	static void check(boolean usesSecurity, String functionName, TLObject object) {
		if (!usesSecurity) {
			return;
		}
		if (CheckedObjects.check(TLContext.currentUser(), object, SimpleBoundCommandGroup.WRITE).isAllowed()) {
			return;
		}
		throw new TopLogicException(I18NConstants.ERROR_CHANGE_RIGHT_REQUIRED__FUNCTION_OBJECT.fill(functionName, object));
	}

}
