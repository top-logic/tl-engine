/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.mcp;

import java.util.Date;

import com.top_logic.basic.util.ResKey;
import com.top_logic.element.connection.Connection;
import com.top_logic.knowledge.wrap.person.Person;

/**
 * The sign-in of a person at an MCP server that runs in the person's context, an object of the
 * type {@value #MCP_SIGN_IN_TYPE} in the module {@value #MCP_MODULE}.
 *
 * <p>
 * The sign-in is a kind of {@link Connection}, so the person finds it among their connected
 * applications. It holds who signed in at which server, how and when, but not the token: the
 * {@link McpSignInService} keeps the token encrypted in a table outside the model, and no
 * attribute of this type leads to it. Deleting the person deletes the sign-in and its token.
 * </p>
 */
public interface McpSignInConnection extends Connection {

	/** Name of the module that defines the type. */
	String MCP_MODULE = "tl.ai.mcp";

	/** Name of the type in the {@link #MCP_MODULE}. */
	String MCP_SIGN_IN_TYPE = "McpSignIn";

	/** Name of the table storing the sign-ins. */
	String TABLE = "McpSignIn";

	/** @see #getPerson() */
	String PERSON_ATTR = "person";

	/** @see #getServer() */
	String SERVER_ATTR = "server";

	/** @see #getMethod() */
	String METHOD_ATTR = "method";

	/** @see #getCreatedAt() */
	String CREATED_AT_ATTR = "createdAt";

	/**
	 * The person who signed in. The MCP server sees the person's own account at the service.
	 */
	default Person getPerson() {
		return (Person) tValueByName(PERSON_ATTR);
	}

	/**
	 * The name of the MCP server as configured in the
	 * {@link McpServerRegistry.Config#getMcpServers() servers} of the {@link McpServerRegistry}.
	 */
	default String getServer() {
		return (String) tValueByName(SERVER_ATTR);
	}

	/**
	 * How the person signed in.
	 */
	default McpSignInMethod getMethod() {
		return (McpSignInMethod) tValueByName(METHOD_ATTR);
	}

	/**
	 * When the person signed in.
	 */
	default Date getCreatedAt() {
		return (Date) tValueByName(CREATED_AT_ATTR);
	}

	/**
	 * Removes the sign-in and its token from the application, and closes the connection of the
	 * person to the server, so that no further request goes out with the token.
	 *
	 * <p>
	 * The token stays valid at the service: the person revokes it there, as
	 * {@link #revokeConsequence()} says.
	 * </p>
	 */
	@Override
	default void revoke() {
		Person person = getPerson();
		String server = getServer();
		McpSignInService.getInstance().remove(this);
		if (McpServerRegistry.Module.INSTANCE.isActive()) {
			McpServerRegistry.getInstance().disconnect(person, server);
		}
	}

	/**
	 * This application no longer acts as the person at the service, but the token stays valid
	 * there.
	 */
	@Override
	default ResKey revokeConsequence() {
		return I18NConstants.REVOKE_KEEPS_TOKEN__SERVICE.fill(getConnectionName());
	}

}
