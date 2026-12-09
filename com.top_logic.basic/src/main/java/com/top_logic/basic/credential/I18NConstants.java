/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.credential;

import com.top_logic.basic.i18n.I18NConstantsBase;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey1;
import com.top_logic.basic.util.ResKey2;

/**
 * Internationalization constants for this package.
 */
@SuppressWarnings("javadoc")
public class I18NConstants extends I18NConstantsBase {

	/**
	 * @en The secret variable "{0}" is neither defined as system property nor as environment
	 *     variable.
	 */
	public static ResKey1 ERROR_SECRET_VARIABLE_UNDEFINED__NAME;

	/**
	 * @en The encrypted value of the secret variable "{0}" cannot be decrypted. It was modified or
	 *     encrypted with another key.
	 */
	public static ResKey1 ERROR_SECRET_VARIABLE_NOT_DECRYPTABLE__NAME;

	/**
	 * @en The secret file "{0}" cannot be read.
	 */
	public static ResKey1 ERROR_SECRET_FILE_UNREADABLE__PATH;

	/**
	 * @en The secret file "{0}" is empty.
	 */
	public static ResKey1 ERROR_SECRET_FILE_EMPTY__PATH;

	/**
	 * @en The secret with user name and password for basic authentication contains no ":"
	 *     separating the user name from the password.
	 */
	public static ResKey ERROR_USER_PASSWORD_SECRET_WITHOUT_SEPARATOR;

	/**
	 * @en The secret "{0}" is not available in the secret storage.
	 */
	public static ResKey1 ERROR_SECRET_UNDEFINED__NAME;

	/**
	 * @en The secret "{0}" is empty.
	 */
	public static ResKey1 ERROR_SECRET_EMPTY__NAME;

	/**
	 * @en "{0}" is not a valid name of a secret file.
	 */
	public static ResKey1 ERROR_SECRET_NAME_INVALID__NAME;

	/**
	 * @en The secret "{0}" cannot be read: the secret store service is not started. A service
	 *     reading a named secret must declare a dependency on the secret store service.
	 */
	public static ResKey1 ERROR_SECRET_STORE_NOT_STARTED__NAME;

	/**
	 * @en No secret can be written: the secret store service is not started. A service writing
	 *     secrets must declare a dependency on the secret store service.
	 */
	public static ResKey ERROR_WRITABLE_SECRET_STORE_NOT_STARTED;

	/**
	 * @en The override of the secret "{0}" refers to itself.
	 */
	public static ResKey1 ERROR_SECRET_OVERRIDE_CYCLE__NAME;

	/**
	 * Error reported when a secret is given as value of a configuration property holding a
	 * {@link SecretSource}, instead of being referenced by its name.
	 *
	 * @en The property "{0}" must not hold a secret. Store the secret in the secret storage of the
	 *     installation and reference it by its name: &lt;{0} name="..."/&gt;
	 * @de Die Eigenschaft „{0}“ darf kein Geheimnis enthalten. Legen Sie das Geheimnis in der
	 *     Geheimnisablage der Installation ab und verweisen Sie über seinen Namen darauf:
	 *     &lt;{0} name="..."/&gt;
	 */
	public static ResKey1 ERROR_SECRET_VALUE_IN_CONFIGURATION__PROPERTY;

	/**
	 * Error reported when a consumer of an external service is configured with both explicit
	 * credentials and an API key.
	 *
	 * @en "{0}" is configured with both credentials and an API key. Configure only one of them.
	 * @de "{0}" ist sowohl mit Zugangsdaten als auch mit einem API-Schlüssel konfiguriert. Nur
	 *     eines von beiden darf angegeben werden.
	 */
	public static ResKey1 ERROR_CREDENTIALS_AND_API_KEY__OWNER;

	/**
	 * Description of a secret source or store by its kind and the non-secret details identifying
	 * it.
	 *
	 * @en {0} ({1})
	 * @de {0} ({1})
	 */
	public static ResKey2 SECRET_DESCRIPTION__KIND_DETAIL;

	/**
	 * Description of the override in the secret store service delivering a named secret.
	 *
	 * @en Override: {0}
	 * @de Übersteuerung: {0}
	 */
	public static ResKey1 SECRET_RESOLVED_BY_OVERRIDE__SOURCE;

	/**
	 * @en The secret source cannot be created from its configuration.
	 * @de Die Quelle des Geheimnisses kann nicht aus ihrer Konfiguration erzeugt werden.
	 */
	public static ResKey ERROR_SECRET_SOURCE_INVALID;

	/**
	 * @en Checking the secret failed: {0}.
	 * @de Die Prüfung des Geheimnisses ist fehlgeschlagen: {0}.
	 */
	public static ResKey1 ERROR_SECRET_CHECK_FAILED__PROBLEM;

	/**
	 * @en The secret file "{0}" cannot be written.
	 * @de Die Geheimnis-Datei „{0}“ kann nicht geschrieben werden.
	 */
	public static ResKey1 ERROR_SECRET_FILE_NOT_WRITABLE__PATH;

	/**
	 * @en The secret file "{0}" cannot be removed.
	 * @de Die Geheimnis-Datei „{0}“ kann nicht entfernt werden.
	 */
	public static ResKey1 ERROR_SECRET_FILE_NOT_REMOVABLE__PATH;

	/**
	 * @en The secret "{0}" cannot be written: an override of the secret storage delivers it.
	 * @de Das Geheimnis „{0}“ kann nicht geschrieben werden: Eine Übersteuerung der
	 *     Geheimnisablage liefert es.
	 */
	public static ResKey1 ERROR_SECRET_OVERRIDDEN__NAME;

	/**
	 * @en The secret "{0}" cannot be written: the secret storage has no writable store.
	 * @de Das Geheimnis „{0}“ kann nicht geschrieben werden: Die Geheimnisablage hat keinen
	 *     beschreibbaren Speicher.
	 */
	public static ResKey1 ERROR_NO_WRITABLE_SECRET_STORE__NAME;

	/**
	 * @en The secret "{0}" cannot be written: the writable store does not accept it.
	 * @de Das Geheimnis „{0}“ kann nicht geschrieben werden: Der beschreibbare Speicher nimmt es
	 *     nicht an.
	 */
	public static ResKey1 ERROR_SECRET_NOT_STORABLE__NAME;

	/**
	 * @en The secret "{0}" cannot be written: the store "{1}" in front of the writable store holds
	 *     it, a written secret would not be used.
	 * @de Das Geheimnis „{0}“ kann nicht geschrieben werden: Die vorgeschaltete Ablage „{1}“
	 *     enthält es, ein geschriebenes Geheimnis würde nicht verwendet.
	 */
	public static ResKey2 ERROR_SECRET_HELD_BY_PRECEDING_STORE__NAME_STORE;

	/**
	 * @en The secret directory "{0}" does not exist. Create it, so that the application can store
	 *     secrets there.
	 * @de Das Geheimnis-Verzeichnis „{0}“ existiert nicht. Legen Sie es an, damit die Anwendung
	 *     dort Geheimnisse ablegen kann.
	 */
	public static ResKey1 ERROR_SECRET_DIRECTORY_MISSING__PATH;

	/**
	 * @en The application may not write to the secret directory "{0}".
	 * @de Die Anwendung darf nicht in das Geheimnis-Verzeichnis „{0}“ schreiben.
	 */
	public static ResKey1 ERROR_SECRET_DIRECTORY_NOT_WRITABLE__PATH;

	static {
		initConstants(I18NConstants.class);
	}
}
