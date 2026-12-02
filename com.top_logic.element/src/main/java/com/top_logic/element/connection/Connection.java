/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.connection;

import java.util.Date;

import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLObject;

/**
 * An application a person connected to their account, of the type {@value #CONNECTION_TYPE} in the
 * module {@value #MODULE}: a client acting as the person with the permissions the person granted
 * it.
 *
 * <p>
 * A module with a kind of connection of its own lets its type implement the model interface and
 * derives the attributes from its own ones, so that the list of connections in the settings knows
 * every kind through the model only. Revoking a connection ends it: the client is refused from
 * then on.
 * </p>
 */
public interface Connection extends TLObject {

	/** Name of the module that defines the type. */
	String MODULE = "tl.accounts";

	/** Name of the type in the {@link #MODULE}. */
	String CONNECTION_TYPE = "Connection";

	/** @see #getConnectionName() */
	String CONNECTION_NAME_ATTR = "connectionName";

	/** @see #getConnectionOwner() */
	String CONNECTION_OWNER_ATTR = "connectionOwner";

	/** @see #getConnectionCreated() */
	String CONNECTION_CREATED_ATTR = "connectionCreated";

	/** @see #getConnectionKind() */
	String CONNECTION_KIND_ATTR = "connectionKind";

	/** @see #getConnectionPermissions() */
	String CONNECTION_PERMISSIONS_ATTR = "connectionPermissions";

	/** What the person calls the connection, e.g. the name of the client. */
	default String getConnectionName() {
		return (String) tValueByName(CONNECTION_NAME_ATTR);
	}

	/** The account the client acts as. */
	default Person getConnectionOwner() {
		return (Person) tValueByName(CONNECTION_OWNER_ATTR);
	}

	/** When the person made the connection. */
	default Date getConnectionCreated() {
		return (Date) tValueByName(CONNECTION_CREATED_ATTR);
	}

	/** How the client was connected, e.g. with an access token or by signing in. */
	default ResKey getConnectionKind() {
		return (ResKey) tValueByName(CONNECTION_KIND_ATTR);
	}

	/**
	 * The names of the permissions the person granted the client, separated by spaces: names of
	 * access token permissions, see {@link com.top_logic.element.accesstoken.AccessTokenPermissions}.
	 */
	default String getConnectionPermissions() {
		return (String) tValueByName(CONNECTION_PERMISSIONS_ATTR);
	}

	/**
	 * Ends the connection: the client is refused from then on.
	 *
	 * <p>
	 * Does not check who asks; the caller decides whether the acting account may revoke this
	 * connection.
	 * </p>
	 */
	void revoke();
}
