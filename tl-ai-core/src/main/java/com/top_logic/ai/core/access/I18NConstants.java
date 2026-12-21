/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.access;

import com.top_logic.basic.i18n.I18NConstantsBase;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey2;

/**
 * Messages about the access to the agent endpoints.
 */
public class I18NConstants extends I18NConstantsBase {

	/**
	 * Heading of the access token permissions of the agent endpoints, see
	 * {@link AgentEndpointPermissions}.
	 *
	 * @en Agent interfaces (MCP/A2A)
	 * @de Agenten-Schnittstellen (MCP/A2A)
	 */
	public static ResKey PERMISSION_CATEGORY_AGENT_ENDPOINTS;

	/**
	 * An agent endpoint is configured with HTTP basic authentication against the password of an
	 * account.
	 *
	 * @en The endpoint {0} does not accept HTTP basic authentication with the password of an account
	 *     (entry "{1}"): it would put the password into a client configuration. Configure a personal
	 *     access token (personal-access-token-authentication, or
	 *     personal-access-token-basic-authentication for a client that can only send a login name
	 *     and a password), the OAuth sign-in (oauth-access-token-authentication) or an API key of a
	 *     service account instead.
	 * @de Der Endpunkt {0} akzeptiert keine HTTP-Basic-Authentifizierung mit dem Passwort eines Kontos
	 *     (Eintrag "{1}"): Sie würde das Passwort in eine Client-Konfiguration legen. Konfigurieren
	 *     Sie stattdessen ein persönliches Zugriffstoken (personal-access-token-authentication, oder
	 *     personal-access-token-basic-authentication für einen Client, der nur Anmeldename und
	 *     Passwort senden kann), die OAuth-Anmeldung (oauth-access-token-authentication) oder einen
	 *     API-Key eines Dienstkontos.
	 */
	public static ResKey2 ERROR_BASIC_AUTHENTICATION_REFUSED__ENDPOINT_NAME;

	static {
		initConstants(I18NConstants.class);
	}
}
