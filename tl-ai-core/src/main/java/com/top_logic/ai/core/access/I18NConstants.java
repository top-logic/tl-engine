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
	 * An agent endpoint is configured with HTTP basic authentication.
	 *
	 * @en The endpoint {0} does not accept HTTP basic authentication (entry "{1}"): it would put the
	 *     password of an account into a client configuration. Configure a personal access token
	 *     (personal-access-token-authentication), the OAuth sign-in
	 *     (oauth-access-token-authentication) or an API key of a service account instead.
	 * @de Der Endpunkt {0} akzeptiert keine HTTP-Basic-Authentifizierung (Eintrag "{1}"): Sie würde das
	 *     Passwort eines Kontos in eine Client-Konfiguration legen. Konfigurieren Sie stattdessen ein
	 *     persönliches Zugriffstoken (personal-access-token-authentication), die OAuth-Anmeldung
	 *     (oauth-access-token-authentication) oder einen API-Key eines Dienstkontos.
	 */
	public static ResKey2 ERROR_BASIC_AUTHENTICATION_REFUSED__ENDPOINT_NAME;

	static {
		initConstants(I18NConstants.class);
	}
}
