/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.connection;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.util.ResKey;
import com.top_logic.element.accesstoken.AccessTokenPermissions;
import com.top_logic.element.accesstoken.AccessTokenPermissions.PermissionConfig;
import com.top_logic.element.connection.Connection;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.search.expr.config.operations.ScriptPrefix;
import com.top_logic.model.search.expr.config.operations.SideEffectFree;
import com.top_logic.model.search.expr.config.operations.TLScriptFunctions;
import com.top_logic.util.TLContext;
import com.top_logic.util.error.TopLogicException;

/**
 * TL-Script functions behind the list of the applications connected to an account
 * ({@link Connection}): what each was granted, what revoking it means, and revoking one.
 *
 * <p>
 * They check the acting account here rather than in the view: a command's input is whatever a
 * channel holds, and the functions are reachable from the script console as well.
 * </p>
 */
@ScriptPrefix("connection")
public class ConnectionFunctions extends TLScriptFunctions {

	/**
	 * What the given connection was granted, shown by the labels of the permissions.
	 *
	 * <p>
	 * Example: <code>connectionPermissions($row)</code>
	 * </p>
	 *
	 * @param connection
	 *        A <code>tl.accounts:Connection</code>.
	 * @return The access token permissions the connection names; a name no module offers any more
	 *         stands for itself.
	 */
	@Label("Permissions of a connection")
	@SideEffectFree
	public static List<Object> permissions(Object connection) {
		Connection resolved = connection(connection);
		if (resolved == null) {
			return List.of();
		}
		String names = resolved.getConnectionPermissions();
		if (names == null || names.isBlank()) {
			return List.of();
		}
		AccessTokenPermissions offered =
			AccessTokenPermissions.Module.INSTANCE.isActive() ? AccessTokenPermissions.getInstance() : null;
		List<Object> result = new ArrayList<>();
		for (String name : names.strip().split("\\s+")) {
			PermissionConfig permission = offered == null ? null : offered.getPermission(name);
			result.add(permission == null ? name : permission);
		}
		return result;
	}

	/**
	 * What revoking the given connection means for the person, the sentence the question before the
	 * revoke ends with.
	 *
	 * <p>
	 * Example: <code>connectionRevokeConsequence($connection)</code>
	 * </p>
	 *
	 * @param connection
	 *        A <code>tl.accounts:Connection</code>, or a collection holding exactly one.
	 * @return The sentence of the kind of the connection; <code>null</code> for anything else.
	 *
	 * @see Connection#revokeConsequence()
	 */
	@Label("Consequence of revoking a connection")
	@SideEffectFree
	public static ResKey revokeConsequence(Object connection) {
		Connection resolved = connection(connection);
		return resolved == null ? null : resolved.revokeConsequence();
	}

	/**
	 * Revokes a connected application, as {@link #revokeConsequence(Object)} tells the person.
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

	private static Connection connection(Object connection) {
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
