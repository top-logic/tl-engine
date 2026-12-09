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
	 * Error when the transport of an MCP server has both a sign-in of each person and credentials
	 * of the application.
	 *
	 * @en The MCP server with the URL "{0}" has both a sign-in and credentials. Remove the
	 *     credentials for a server in the context of the person, or the sign-in for a server with
	 *     one account for all persons.
	 * @de Der MCP-Server mit der URL "{0}" hat sowohl eine Anmeldung als auch Zugangsdaten. Ein
	 *     Server im Benutzerkontext braucht keine Zugangsdaten, ein Server mit einem Konto für alle
	 *     Personen keine Anmeldung.
	 */
	public static ResKey1 ERROR_SIGN_IN_WITH_CREDENTIALS__URL;

	/**
	 * Error when a tool of an MCP server in the context of the person is called for a person who
	 * is not signed in there.
	 *
	 * @en You are not signed in at the MCP server "{0}".
	 * @de Am MCP-Server "{0}" besteht keine Anmeldung.
	 */
	public static ResKey1 ERROR_SIGN_IN_MISSING__SERVER;

	/**
	 * Error when an MCP server in the context of the person rejects the stored sign-in of the
	 * person, or the stored sign-in cannot be read.
	 *
	 * @en The MCP server "{0}" did not accept your sign-in. Sign in again.
	 * @de Der MCP-Server "{0}" hat die Anmeldung nicht angenommen. Eine neue Anmeldung ist nötig.
	 */
	public static ResKey1 ERROR_SIGN_IN_REJECTED__SERVER;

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
	 * The question of the card that asks the person to sign in at an MCP server, as the record of
	 * the run keeps it.
	 *
	 * @en {0} wants to use {1}. Please sign in.
	 * @de {0} möchte {1} nutzen. Dafür ist eine Anmeldung nötig.
	 */
	public static ResKey2 SIGN_IN_QUESTION__AGENT_SERVICE;

	/**
	 * The short label of a request to sign in at an MCP server.
	 *
	 * @en Sign-in
	 * @de Anmeldung
	 */
	public static ResKey SIGN_IN_HEADER;

	/**
	 * Where a person signs in at an MCP server without a chat, as the model passes it on.
	 *
	 * @en Settings › Connected applications › Sign in to service
	 * @de Einstellungen › Verbundene Anwendungen › Dienst anmelden
	 */
	public static ResKey SIGN_IN_PATH;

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
	 * What revoking the sign-in of the person at a service means for the person, at the end of the
	 * question before it.
	 *
	 * @en This application then no longer acts for you at {0}. The token stays valid there: revoke
	 *     it at {0} as well.
	 * @de Diese Anwendung handelt dann bei {0} nicht mehr für das Konto. Das Token bleibt dort
	 *     gültig und muss auch bei {0} widerrufen werden.
	 */
	public static ResKey1 REVOKE_KEEPS_TOKEN__SERVICE;

	/**
	 * Error when the token a person entered to sign in at a service is refused by the service.
	 *
	 * @en {0} did not accept the token. Check the token and enter it again.
	 * @de {0} hat das Token nicht angenommen. Token prüfen und erneut eingeben.
	 */
	public static ResKey1 ERROR_TOKEN_REJECTED__SERVICE;

	/**
	 * Error when the token a person entered to sign in at a service cannot be checked, because the
	 * service gave no answer.
	 *
	 * @en {0} did not answer, so the token could not be checked. Nothing was stored. Try again
	 *     later.
	 * @de {0} hat nicht geantwortet, daher ließ sich das Token nicht prüfen. Es wurde nichts
	 *     gespeichert. Später erneut versuchen.
	 */
	public static ResKey1 ERROR_TOKEN_NOT_CHECKED__SERVICE;

	/**
	 * Error when a person signs in with a token at a server that is no MCP server in the context
	 * of the person, or whose sign-in takes no token.
	 *
	 * @en There is no service "{0}" to sign in to with a token.
	 * @de Es gibt keinen Dienst "{0}", bei dem man sich mit einem Token anmelden kann.
	 */
	public static ResKey1 ERROR_NO_TOKEN_SIGN_IN__SERVER;

	/**
	 * Error when a sign-in at a service is started by a script or by an agent that operates the
	 * page instead of the browser of the person.
	 *
	 * @en A person signs in to a service only in their own browser.
	 * @de Bei einem Dienst meldet sich eine Person nur im eigenen Browser an.
	 */
	public static ResKey ERROR_SIGN_IN_ONLY_IN_BROWSER;

	/**
	 * Error when a sign-in at a service is requested without a logged-in person.
	 *
	 * @en Only a logged-in person signs in at a service.
	 * @de Nur eine angemeldete Person meldet sich bei einem Dienst an.
	 */
	public static ResKey ERROR_SIGN_IN_WITHOUT_PERSON;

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
	 *     Anmeldung kopiert. Die Anmeldung entfernen und neu anmelden.
	 */
	public static ResKey2 ERROR_SIGN_IN_NOT_AUTHENTIC__SERVER_PERSON;

	/**
	 * @en Sign-in at a service
	 * @de Anmeldung bei einem Dienst
	 */
	public static ResKey OAUTH_SIGN_IN_TITLE;

	/**
	 * @en Signed in at {0}. This window closes by itself, otherwise it can be closed now.
	 * @de Bei {0} angemeldet. Dieses Fenster schließt sich selbst, sonst kann es jetzt geschlossen
	 *     werden.
	 */
	public static ResKey1 OAUTH_SIGNED_IN__SERVICE;

	/**
	 * @en The sign-in at {0} was cancelled. Nothing was stored. To use {0}, start the sign-in again
	 *     in the application.
	 * @de Die Anmeldung bei {0} wurde abgebrochen. Es wurde nichts gespeichert. Für {0} die
	 *     Anmeldung in der Anwendung erneut starten.
	 */
	public static ResKey1 OAUTH_SIGN_IN_CANCELLED__SERVICE;

	/**
	 * @en This sign-in is no longer valid, because it expired or was completed already. Start the
	 *     sign-in again in the application.
	 * @de Diese Anmeldung gilt nicht mehr, weil sie abgelaufen oder schon abgeschlossen ist. Die
	 *     Anmeldung in der Anwendung erneut starten.
	 */
	public static ResKey OAUTH_SIGN_IN_UNKNOWN;

	/**
	 * @en This sign-in was started for another account of the application. Nothing was stored.
	 * @de Diese Anmeldung wurde für ein anderes Konto der Anwendung gestartet. Es wurde nichts
	 *     gespeichert.
	 */
	public static ResKey OAUTH_SIGN_IN_OTHER_ACCOUNT;

	/**
	 * @en The sign-in at {0} failed. Nothing was stored. Reason: {1}
	 * @de Die Anmeldung bei {0} ist fehlgeschlagen. Es wurde nichts gespeichert. Grund: {1}
	 */
	public static ResKey2 OAUTH_SIGN_IN_FAILED__SERVICE_REASON;

	/**
	 * @en Nobody is logged in to the application in this browser. Log in and start the sign-in
	 *     again.
	 * @de In diesem Browser ist niemand bei der Anwendung angemeldet. Anmelden und die Anmeldung
	 *     erneut starten.
	 */
	public static ResKey OAUTH_SIGN_IN_NO_LOGIN;

	/**
	 * @en The authorization server of the MCP server "{0}" did not renew the sign-in in time.
	 * @de Der Autorisierungsserver des MCP-Servers "{0}" hat die Anmeldung nicht rechtzeitig
	 *     erneuert.
	 */
	public static ResKey1 ERROR_RENEWAL_TIMEOUT__SERVER;

	/**
	 * @en The MCP server "{0}" cannot be reached, so it is not known which sign-in it expects.
	 * @de Der MCP-Server "{0}" ist nicht erreichbar, daher ist nicht bekannt, welche Anmeldung er
	 *     erwartet.
	 */
	public static ResKey1 ERROR_SIGN_IN_SERVER_UNREACHABLE__SERVER;

	/**
	 * @en The MCP server "{0}" names no authorization server for a sign-in with OAuth. Enter the
	 *     issuer of its authorization server in the sign-in of the server.
	 * @de Der MCP-Server "{0}" nennt keinen Autorisierungsserver für eine Anmeldung mit OAuth.
	 *     Tragen Sie den Aussteller seines Autorisierungsservers in der Anmeldung des Servers ein.
	 */
	public static ResKey1 ERROR_NO_AUTHORIZATION_SERVER__SERVER;

	/**
	 * @en The authorization server "{1}" of the MCP server "{0}" does not let the application
	 *     register itself. Register the application there and enter its client ID in the sign-in of
	 *     the server.
	 * @de Der Autorisierungsserver "{1}" des MCP-Servers "{0}" lässt die Anwendung sich nicht selbst
	 *     registrieren. Registrieren Sie die Anwendung dort und tragen Sie ihre Client-ID in der
	 *     Anmeldung des Servers ein.
	 */
	public static ResKey2 ERROR_NO_OAUTH_CLIENT__SERVER_ISSUER;

	/**
	 * @en There is no service "{0}" to sign in to with OAuth.
	 * @de Es gibt keinen Dienst "{0}", bei dem man sich mit OAuth anmelden kann.
	 */
	public static ResKey1 ERROR_NO_OAUTH_SIGN_IN__SERVER;

	/**
	 * @en The sign-in at {0} cannot start. Reason: {1}
	 * @de Die Anmeldung bei {0} kann nicht starten. Grund: {1}
	 */
	public static ResKey2 ERROR_OAUTH_START_FAILED__SERVICE_REASON;

	/**
	 * @en The sign-in at {0} opens the page of the service in a window of the browser, and this
	 *     command runs without one.
	 * @de Die Anmeldung bei {0} öffnet die Seite des Dienstes in einem Fenster des Browsers, und
	 *     dieser Befehl läuft ohne eines.
	 */
	public static ResKey1 ERROR_OAUTH_NEEDS_BROWSER__SERVICE;

	static {
		initConstants(I18NConstants.class);
	}
}
