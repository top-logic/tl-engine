/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.openapi.server.authentication.accesstoken;

import com.top_logic.basic.i18n.I18NConstantsBase;
import com.top_logic.basic.util.ResKey;
import com.top_logic.service.openapi.server.authentication.conf.EndpointCredential;

/**
 * Messages to a client whose personal access token is refused, and the description of the
 * credential.
 */
public class I18NConstants extends I18NConstantsBase {

	/**
	 * A request carried no bearer token.
	 *
	 * @en No personal access token: send it as "Authorization: Bearer <token>".
	 * @de Kein persönliches Zugriffstoken: Senden Sie es als "Authorization: Bearer <token>".
	 */
	public static ResKey ERROR_NO_BEARER_TOKEN;

	/**
	 * The bearer value does not have the format of a personal access token.
	 *
	 * @en The bearer token is not a personal access token of this application.
	 * @de Das Bearer-Token ist kein persönliches Zugriffstoken dieser Anwendung.
	 */
	public static ResKey ERROR_NOT_AN_ACCESS_TOKEN;

	/**
	 * The personal access token is not known: it was never created, it was revoked, or it lacks the
	 * permission for the endpoint.
	 *
	 * @en The personal access token is not valid. It may have been revoked; create a new one in the
	 *     application.
	 * @de Das persönliche Zugriffstoken ist nicht gültig. Möglicherweise wurde es widerrufen;
	 *     erstellen Sie in der Anwendung ein neues.
	 */
	public static ResKey ERROR_ACCESS_TOKEN_UNKNOWN;

	/**
	 * The personal access token is past its expiry.
	 *
	 * @en The personal access token has expired. Create a new one in the application.
	 * @de Das persönliche Zugriffstoken ist abgelaufen. Erstellen Sie in der Anwendung ein neues.
	 */
	public static ResKey ERROR_ACCESS_TOKEN_EXPIRED;

	/**
	 * A login name and a personal access token sent with HTTP basic are refused, for whatever
	 * reason.
	 *
	 * @en Invalid login name or personal access token.
	 * @de Ungültiger Anmeldename oder ungültiges persönliches Zugriffstoken.
	 */
	public static ResKey ERROR_ACCESS_TOKEN_BASIC_REFUSED;

	/**
	 * {@link EndpointCredential#credential() Credential} of a personal access token sent with HTTP
	 * basic.
	 *
	 * @en HTTP basic authentication with the login name and a personal access token of the account as
	 *     password
	 * @de HTTP-Basic-Authentifizierung mit dem Anmeldenamen und einem persönlichen Zugriffstoken des
	 *     Kontos als Passwort
	 */
	public static ResKey CREDENTIAL_PERSONAL_ACCESS_TOKEN_BASIC;

	/**
	 * {@link EndpointCredential#headerValue() Header value} of a personal access token sent with
	 * HTTP basic.
	 *
	 * @en Basic {@literal <login name:personal access token, Base64 encoded>}
	 * @de Basic {@literal <Anmeldename:persönliches Zugriffstoken, Base64-kodiert>}
	 */
	public static ResKey CREDENTIAL_PERSONAL_ACCESS_TOKEN_BASIC_VALUE;

	/**
	 * {@link EndpointCredential#credential() Credential} of a personal access token.
	 *
	 * @en A personal access token
	 * @de Ein persönliches Zugriffstoken
	 */
	public static ResKey CREDENTIAL_PERSONAL_ACCESS_TOKEN;

	/**
	 * {@link EndpointCredential#headerValue() Header value} of a personal access token.
	 *
	 * @en Bearer {@literal <personal access token>}
	 * @de Bearer {@literal <persönliches Zugriffstoken>}
	 */
	public static ResKey CREDENTIAL_PERSONAL_ACCESS_TOKEN_VALUE;

	/**
	 * {@link EndpointCredential#obtain() Where} a person creates a personal access token.
	 *
	 * @en Every person creates their own personal access token in the application: Settings →
	 *     Connected applications → New token, choosing the permissions of the client. The token is
	 *     shown only once.
	 * @de Jede Person erstellt ihr eigenes persönliches Zugriffstoken in der Anwendung: Einstellungen
	 *     → Verbundene Anwendungen → Neues Token, und wählt dabei die Berechtigungen des Clients. Das
	 *     Token wird nur einmal angezeigt.
	 */
	public static ResKey CREDENTIAL_PERSONAL_ACCESS_TOKEN_OBTAIN;

	static {
		initConstants(I18NConstants.class);
	}
}
