/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.connection;

import java.util.ArrayList;
import java.util.List;

import com.top_logic.basic.util.ResKey;
import com.top_logic.element.accesstoken.AccessTokenPermissions;
import com.top_logic.element.accesstoken.AccessTokenPermissions.PermissionConfig;
import com.top_logic.element.connection.Connection;
import com.top_logic.layout.view.channel.InputValues;

/**
 * The functions of the page <code>connections.view.xml</code>, the applications connected to the
 * account of the logged-in person: what each {@link Connection} was granted and what revoking it
 * means.
 *
 * <p>
 * The connection itself is revoked by {@link ConnectionFunctions#revoke(Object)}.
 * </p>
 *
 * @implNote The properties of the page reference the public methods (<code>class#method</code>).
 *           They do not check the rights of the current user: the page lists the connections of
 *           the logged-in person only.
 */
public class ConnectionsPage {

	/** Name of the input holding the connection selected in the list. */
	public static final String SELECTED_CONNECTION = "selectedConnection";

	/**
	 * What a listed connection was granted, shown by the labels of the permissions.
	 *
	 * @param inputs
	 *        The inputs of the page, which are not used.
	 * @param row
	 *        The {@link Connection}.
	 * @return The access token permissions the connection names; a name no module offers any more
	 *         stands for itself.
	 */
	public static List<Object> permissions(InputValues inputs, Object row) {
		Connection connection = ConnectionFunctions.connection(row);
		if (connection == null) {
			return List.of();
		}
		String names = connection.getConnectionPermissions();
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
	 * What revoking the selected connection means for the person, the sentence the question before
	 * the revoke ends with.
	 *
	 * @param inputs
	 *        The inputs of the page, of which {@link #SELECTED_CONNECTION} is read.
	 * @return The sentence of the kind of the connection; <code>null</code> without one.
	 *
	 * @see Connection#revokeConsequence()
	 */
	public static ResKey revokeConsequence(InputValues inputs) {
		Connection connection = ConnectionFunctions.connection(inputs.get(SELECTED_CONNECTION));
		return connection == null ? null : connection.revokeConsequence();
	}

}
