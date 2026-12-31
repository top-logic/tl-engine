/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.connection;

import java.util.Collection;

import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.element.connection.Connection;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.search.expr.config.operations.ScriptPrefix;
import com.top_logic.model.search.expr.config.operations.TLScriptFunctions;
import com.top_logic.util.TLContext;
import com.top_logic.util.error.TopLogicException;

/**
 * TL-Script function behind the list of the applications connected to an account
 * ({@link Connection}): revoking one.
 *
 * <p>
 * It checks the acting account here rather than in the view: a command's input is whatever a
 * channel holds, and the function is reachable from the script console as well.
 * </p>
 */
@ScriptPrefix("connection")
public class ConnectionFunctions extends TLScriptFunctions {

	/**
	 * Revokes a connected application.
	 *
	 * <p>
	 * The owner revokes their own connections, an administrator any.
	 * </p>
	 *
	 * <p>
	 * Example: <code>connectionRevoke($connection)</code>
	 * </p>
	 *
	 * @param connection
	 *        The <code>tl.accounts:Connection</code> to revoke, or a collection holding exactly one.
	 * @return Always <code>true</code>; a refusal is an error, not a <code>false</code>.
	 *
	 * @see Connection#revokeConsequence()
	 */
	@Label("Revoke connection")
	public static boolean revoke(@Mandatory Object connection) {
		Connection resolved = connection(connection);
		if (resolved == null) {
			throw new TopLogicException(I18NConstants.ERROR_NOT_A_CONNECTION);
		}
		Person actor = TLContext.currentUser();
		if (actor == null || (!actor.equals(resolved.getConnectionOwner()) && !actor.isAdmin())) {
			throw new TopLogicException(I18NConstants.ERROR_CONNECTION_NOT_OWNED);
		}
		resolved.revoke();
		return true;
	}

	/**
	 * The given {@link Connection}, or the only one of the given collection.
	 *
	 * @return <code>null</code> for anything else.
	 */
	static Connection connection(Object connection) {
		if (connection instanceof Connection found) {
			return found;
		}
		if (connection instanceof Collection<?> many && many.size() == 1
			&& many.iterator().next() instanceof Connection found) {
			return found;
		}
		return null;
	}
}
