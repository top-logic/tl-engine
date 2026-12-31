/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.mcp;

import com.top_logic.basic.i18n.I18NConstantsBase;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey1;
import com.top_logic.basic.util.ResKey2;

/**
 * I18N constants for the MCP client package.
 */
public class I18NConstants extends I18NConstantsBase {
	/**
	 * Error when the URL of an MCP server is not an absolute http or https URL with a host.
	 *
	 * @en The URL "{0}" of the MCP server is not valid. Enter an absolute http or https URL with a
	 *     host, e.g. https://host/app/mcp.
	 * @de Die URL "{0}" des MCP-Servers ist ungültig. Geben Sie eine absolute http- oder
	 *     https-URL mit einem Host an, z. B. https://host/app/mcp.
	 */
	public static ResKey1 ERROR_INVALID_URL__URL;

	/**
	 * Error when an MCP server in the context of the person refuses a call because the account of
	 * the person there lacks the permission for it.
	 *
	 * @en The MCP server "{0}" refused the call: your account there lacks the permission for it.
	 * @de Der MCP-Server "{0}" hat den Aufruf abgelehnt: Dem Konto dort fehlt die Berechtigung
	 *     dafür.
	 */
	public static ResKey1 ERROR_PERMISSION_DENIED__SERVER;

	/**
	 * Error when an MCP server in the context of the person refuses a call because the sign-in of
	 * the person lacks a scope, and the server names it.
	 *
	 * @en The MCP server "{0}" refused the call: your sign-in there lacks the permission "{1}".
	 * @de Der MCP-Server "{0}" hat den Aufruf abgelehnt: Der Anmeldung dort fehlt die
	 *     Berechtigung "{1}".
	 */
	public static ResKey2 ERROR_PERMISSION_DENIED__SERVER_SCOPE;

	/**
	 * Header of the card that shows a question of an MCP server.
	 *
	 * @en Question of a service
	 * @de Rückfrage eines Dienstes
	 */
	public static ResKey ELICITATION_HEADER;

	/**
	 * Error when all connections to MCP servers in the context of persons are in use.
	 *
	 * @en All {0} connections to MCP servers in the context of persons are in use. Try again in a
	 *     moment.
	 * @de Alle {0} Verbindungen zu MCP-Servern im Benutzerkontext sind in Gebrauch. Gleich noch
	 *     einmal versuchen.
	 */
	public static ResKey1 ERROR_USER_CONNECTIONS_EXHAUSTED__MAX;

	/**
	 * What kind of service an MCP server is, in the list of connected applications.
	 *
	 * @en MCP server
	 * @de MCP-Server
	 */
	public static ResKey SERVICE_KIND;

	static {
		initConstants(I18NConstants.class);
	}
}
