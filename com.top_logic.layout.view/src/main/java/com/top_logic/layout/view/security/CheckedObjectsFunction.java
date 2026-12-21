/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.security;

import com.top_logic.basic.config.script.ScriptWithoutSecurity;
import com.top_logic.layout.view.command.ActionEnvironment;
import com.top_logic.layout.view.command.ActionFunction;
import com.top_logic.layout.view.command.ActionValues;
import com.top_logic.model.search.script.ScriptEnvironment;

/**
 * {@link ActionFunction} computing the object(s) an {@link AccessCheck} of a command decides on.
 *
 * <p>
 * Implemented by a TL-Script, the function is an expression using the arguments of the command as
 * variables, see {@link ActionEnvironment}. The script is evaluated without the access rights of
 * the current user: the objects are decided by the check, not filtered before, so that an object
 * the user may not even discover is refused instead of vanishing.
 * </p>
 */
@FunctionalInterface
public interface CheckedObjectsFunction extends ActionFunction {

	/**
	 * Computes the checked object(s).
	 *
	 * @param values
	 *        The arguments of the command.
	 * @return A single object, a collection of objects, or {@code null} for no object.
	 */
	@Override
	@ScriptWithoutSecurity
	Object execute(@ScriptEnvironment(ActionEnvironment.class) ActionValues values);

}
