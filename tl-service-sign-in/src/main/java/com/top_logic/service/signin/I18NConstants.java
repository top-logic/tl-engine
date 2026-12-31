/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.signin;

import com.top_logic.basic.i18n.I18NConstantsBase;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey1;
import com.top_logic.basic.util.ResKey2;

/**
 * I18N constants for the sign-in of persons at services outside of the application.
 */
public class I18NConstants extends I18NConstantsBase {

	/**
	 * Error when two services at which persons sign in have the same name.
	 *
	 * @en There are two services "{0}" at which persons sign in. Each service, e.g. an MCP server
	 *     or a mail provider, needs a name of its own.
	 * @de Es gibt zwei Dienste "{0}", bei denen sich Personen anmelden. Jeder Dienst, z. B. ein
	 *     MCP-Server oder ein Mail-Anbieter, braucht einen eigenen Namen.
	 */
	public static ResKey1 ERROR_DUPLICATE_SERVICE__NAME;

	/**
	 * Error when a service is used for a person without a sign-in there that can be read.
	 *
	 * @en You are not signed in at the service "{0}".
	 * @de Beim Dienst "{0}" besteht keine Anmeldung.
	 */
	public static ResKey1 ERROR_SIGN_IN_MISSING__SERVICE;

	/**
	 * Error when a service rejects the stored sign-in of the person.
	 *
	 * @en The service "{0}" did not accept your sign-in. Sign in again.
	 * @de Der Dienst "{0}" hat die Anmeldung nicht angenommen. Eine neue Anmeldung ist nötig.
	 */
	public static ResKey1 ERROR_SIGN_IN_REJECTED__SERVICE;

	/**
	 * What the list of connected applications calls a service that the application does not have
	 * any more.
	 *
	 * @en Service
	 * @de Dienst
	 */
	public static ResKey UNKNOWN_SERVICE_KIND;

	/**
	 * The name of a connection to a service at which a person can have several accounts.
	 *
	 * @en {0} ({1})
	 * @de {0} ({1})
	 */
	public static ResKey2 SERVICE_WITH_ACCOUNT__SERVICE_ACCOUNT;

	/**
	 * How the list of connected applications names the sign-in of a person with a token. The value
	 * is the kind of the service, e.g. "MCP server".
	 *
	 * @en {0}, sign-in with token
	 * @de {0}, Anmeldung mit Token
	 */
	public static ResKey1 CONNECTION_KIND_TOKEN__KIND;

	/**
	 * How the list of connected applications names the sign-in of a person with a password. The value
	 * is the kind of the service, e.g. "Mailbox".
	 *
	 * @en {0}, sign-in with password
	 * @de {0}, Anmeldung mit Passwort
	 */
	public static ResKey1 CONNECTION_KIND_PASSWORD__KIND;

	/**
	 * How the list of connected applications names the sign-in of a person with OAuth. The value
	 * is the kind of the service, e.g. "MCP server".
	 *
	 * @en {0}, sign-in with OAuth
	 * @de {0}, Anmeldung mit OAuth
	 */
	public static ResKey1 CONNECTION_KIND_OAUTH__KIND;

	/**
	 * What revoking the sign-in of the person at a service means for the person, at the end of the
	 * question before it.
	 *
	 * @en This application then no longer acts for you at {0}. The access stays valid there:
	 *     revoke it at {0} as well.
	 * @de Diese Anwendung handelt dann bei {0} nicht mehr für das Konto. Der Zugang bleibt dort
	 *     gültig und muss auch bei {0} widerrufen werden.
	 */
	public static ResKey1 REVOKE_KEEPS_ACCESS__SERVICE;

	/**
	 * Error when a person signs in without an account at a service that takes several.
	 *
	 * @en Enter the account at {0}.
	 * @de Das Konto bei {0} eingeben.
	 */
	public static ResKey1 ERROR_ACCOUNT_MISSING__SERVICE;

	/**
	 * Error when the account a person entered is too long.
	 *
	 * @en The account has more than {0} characters.
	 * @de Das Konto hat mehr als {0} Zeichen.
	 */
	public static ResKey1 ERROR_ACCOUNT_TOO_LONG__MAX;

	/**
	 * Error when a person names a shared account at a service at which a person only uses the own
	 * accounts.
	 *
	 * @en At {0}, only your own account can be used, no shared one.
	 * @de Bei {0} lässt sich nur das eigene Konto verwenden, kein gemeinsames.
	 */
	public static ResKey1 ERROR_NO_SHARED_ACCOUNT__SERVICE;

	/**
	 * Error when the password a person entered to sign in at a service is refused by the service.
	 *
	 * @en {0} did not accept the sign-in. Check the account and enter the password again.
	 * @de {0} hat die Anmeldung nicht angenommen. Konto prüfen und das Passwort erneut eingeben.
	 */
	public static ResKey1 ERROR_PASSWORD_REJECTED__SERVICE;

	/**
	 * Error when the password a person entered to sign in at a service cannot be checked, because the
	 * service gave no answer.
	 *
	 * @en {0} did not answer, so the password could not be checked. Nothing was stored. Try again
	 *     later.
	 * @de {0} hat nicht geantwortet, daher ließ sich das Passwort nicht prüfen. Es wurde nichts
	 *     gespeichert. Später erneut versuchen.
	 */
	public static ResKey1 ERROR_PASSWORD_NOT_CHECKED__SERVICE;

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
	 * Error when a person signs in with a token or a password at an unknown service, or at one whose
	 * sign-in takes neither.
	 *
	 * @en There is no service "{0}" to sign in to with a token or a password.
	 * @de Es gibt keinen Dienst "{0}", bei dem man sich mit einem Token oder einem Passwort anmelden
	 *     kann.
	 */
	public static ResKey1 ERROR_NO_SECRET_SIGN_IN__SERVICE;

	/**
	 * @en There is no service "{0}" to sign in to with OAuth.
	 * @de Es gibt keinen Dienst "{0}", bei dem man sich mit OAuth anmelden kann.
	 */
	public static ResKey1 ERROR_NO_OAUTH_SIGN_IN__SERVICE;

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
	 * @en Signed in "{1}" at the service "{0}".
	 * @de "{1}" beim Dienst "{0}" angemeldet.
	 */
	public static ResKey2 SIGNED_IN__SERVICE_PERSON;

	/**
	 * @en Replaced the tokens of "{1}" at the service "{0}".
	 * @de Die Token von "{1}" beim Dienst "{0}" ersetzt.
	 */
	public static ResKey2 REPLACED_TOKENS__SERVICE_PERSON;

	/**
	 * @en Removed the sign-in of "{1}" at the service "{0}".
	 * @de Die Anmeldung von "{1}" beim Dienst "{0}" entfernt.
	 */
	public static ResKey2 REMOVED_SIGN_IN__SERVICE_PERSON;

	/**
	 * Error when the stored credentials of a sign-in do not decrypt with the key and the person,
	 * service and account of the sign-in.
	 *
	 * @en The stored sign-in of "{1}" at the service "{0}" cannot be decrypted: the key or the address
	 *     of the service differs from that of the sign-in, or it was modified. It stays stored and
	 *     works again once the former key and address are back. A new sign-in replaces it.
	 * @de Die gespeicherte Anmeldung von "{1}" beim Dienst "{0}" kann nicht entschlüsselt werden:
	 *     Der Schlüssel oder die Adresse des Dienstes ist ein anderer als bei der Anmeldung, oder
	 *     sie wurde verändert. Sie bleibt gespeichert und gilt wieder, wenn Schlüssel und Adresse
	 *     die früheren sind. Eine neue Anmeldung ersetzt sie.
	 */
	public static ResKey2 ERROR_SIGN_IN_NOT_AUTHENTIC__SERVICE_PERSON;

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
	 * @en The sign-in at {0} was cancelled. Nothing was stored. To use {0}, start the sign-in
	 *     again in the application.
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
	 * Reason of a failed sign-in: the service refused the credentials the authorization server
	 * issued.
	 *
	 * @en The service did not accept the sign-in.
	 * @de Der Dienst hat die Anmeldung nicht angenommen.
	 */
	public static ResKey SIGN_IN_NOT_ACCEPTED;

	/**
	 * Reason of a failed sign-in: the service gave no answer.
	 *
	 * @en The service did not answer, so the sign-in could not be checked.
	 * @de Der Dienst hat nicht geantwortet, daher ließ sich die Anmeldung nicht prüfen.
	 */
	public static ResKey SIGN_IN_NOT_CHECKED;

	/**
	 * @en Nobody is logged in to the application in this browser. Log in and start the sign-in
	 *     again.
	 * @de In diesem Browser ist niemand bei der Anwendung angemeldet. Anmelden und die Anmeldung
	 *     erneut starten.
	 */
	public static ResKey OAUTH_SIGN_IN_NO_LOGIN;

	/**
	 * @en The authorization server of the service "{0}" did not renew the sign-in in time.
	 * @de Der Autorisierungsserver des Dienstes "{0}" hat die Anmeldung nicht rechtzeitig
	 *     erneuert.
	 */
	public static ResKey1 ERROR_RENEWAL_TIMEOUT__SERVICE;

	/**
	 * @en The service "{0}" cannot be reached, so it is not known which sign-in it expects.
	 * @de Der Dienst "{0}" ist nicht erreichbar, daher ist nicht bekannt, welche Anmeldung er
	 *     erwartet.
	 */
	public static ResKey1 ERROR_SIGN_IN_SERVER_UNREACHABLE__SERVICE;

	/**
	 * @en The service "{0}" names no authorization server for a sign-in with OAuth. Enter the
	 *     issuer of its authorization server in the sign-in of the service.
	 * @de Der Dienst "{0}" nennt keinen Autorisierungsserver für eine Anmeldung mit OAuth. Tragen
	 *     Sie den Aussteller seines Autorisierungsservers in der Anmeldung des Dienstes ein.
	 */
	public static ResKey1 ERROR_NO_AUTHORIZATION_SERVER__SERVICE;

	/**
	 * @en The authorization server "{1}" of the service "{0}" does not let the application
	 *     register itself. Register the application there and enter its client ID in the sign-in of
	 *     the service.
	 * @de Der Autorisierungsserver "{1}" des Dienstes "{0}" lässt die Anwendung sich nicht selbst
	 *     registrieren. Registrieren Sie die Anwendung dort und tragen Sie ihre Client-ID in der
	 *     Anmeldung des Dienstes ein.
	 */
	public static ResKey2 ERROR_NO_OAUTH_CLIENT__SERVICE_ISSUER;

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

	/**
	 * @en All {1} connections to {0} and other services are in use. Try again in a moment.
	 * @de Alle {1} Verbindungen zu {0} und anderen Diensten sind in Gebrauch. Versuchen Sie es gleich
	 *     noch einmal.
	 */
	public static ResKey2 ERROR_CONNECTIONS_EXHAUSTED__SERVICE_MAX;

	static {
		initConstants(I18NConstants.class);
	}
}
