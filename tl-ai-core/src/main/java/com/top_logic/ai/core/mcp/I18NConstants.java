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
	 * How the list of connected applications names the sign-in of a person at an MCP server with
	 * a token.
	 *
	 * @en MCP server, sign-in with token
	 * @de MCP-Server, Anmeldung mit Token
	 */
	public static ResKey CONNECTION_KIND_TOKEN;

	/**
	 * How the list of connected applications names the sign-in of a person at an MCP server with
	 * OAuth.
	 *
	 * @en MCP server, sign-in with OAuth
	 * @de MCP-Server, Anmeldung mit OAuth
	 */
	public static ResKey CONNECTION_KIND_OAUTH;

	/**
	 * @en Signed in "{1}" at the MCP server "{0}".
	 * @de "{1}" am MCP-Server "{0}" angemeldet.
	 */
	public static ResKey2 SIGNED_IN__SERVER_PERSON;

	/**
	 * @en Replaced the tokens of "{1}" at the MCP server "{0}".
	 * @de Die Token von "{1}" am MCP-Server "{0}" ersetzt.
	 */
	public static ResKey2 REPLACED_TOKENS__SERVER_PERSON;

	/**
	 * @en Removed the sign-in of "{1}" at the MCP server "{0}".
	 * @de Die Anmeldung von "{1}" am MCP-Server "{0}" entfernt.
	 */
	public static ResKey2 REMOVED_SIGN_IN__SERVER_PERSON;

	/**
	 * Error when the stored token of a sign-in does not decrypt with the key and the person and
	 * server of the sign-in.
	 *
	 * @en The stored sign-in of "{1}" at the MCP server "{0}" cannot be decrypted: it was modified,
	 *     encrypted with another key or copied from another sign-in. Remove the sign-in and sign in
	 *     again.
	 * @de Die gespeicherte Anmeldung von "{1}" am MCP-Server "{0}" kann nicht entschlüsselt werden:
	 *     Sie wurde verändert, mit einem anderen Schlüssel verschlüsselt oder von einer anderen
	 *     Anmeldung kopiert. Entfernen Sie die Anmeldung und melden Sie sich erneut an.
	 */
	public static ResKey2 ERROR_SIGN_IN_NOT_AUTHENTIC__SERVER_PERSON;

	static {
		initConstants(I18NConstants.class);
	}
}
