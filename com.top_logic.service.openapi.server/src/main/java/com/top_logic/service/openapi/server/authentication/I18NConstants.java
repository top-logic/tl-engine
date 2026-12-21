/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.openapi.server.authentication;

import com.top_logic.basic.i18n.I18NConstantsBase;
import com.top_logic.basic.util.ResKey1;
import com.top_logic.basic.util.ResKey2;

/**
 * Messages about the authentication of an endpoint, see {@link EndpointAuthentication}.
 */
public class I18NConstants extends I18NConstantsBase {

	/**
	 * An endpoint serves nobody because no authentication is configured for it.
	 *
	 * @en The endpoint {0} is not available: this application configures no authentication for it,
	 *     and the endpoint serves no request it cannot attribute to an account. Configure an
	 *     authentication on the service that offers it.
	 * @de Der Endpunkt {0} ist nicht verfügbar: Diese Anwendung konfiguriert keine Authentifizierung
	 *     dafür, und der Endpunkt bedient keine Anfrage, die er keinem Konto zuordnen kann.
	 *     Konfigurieren Sie eine Authentifizierung an dem Dienst, der ihn anbietet.
	 */
	public static ResKey1 ERROR_NO_AUTHENTICATION_CONFIGURED__ENDPOINT;

	/**
	 * One configured authentication could not be built, so it authenticates nobody.
	 *
	 * @en The authentication "{0}" of the endpoint {1} could not be created and therefore
	 *     authenticates nobody. Check its configuration and its secret.
	 * @de Die Authentifizierung "{0}" des Endpunkts {1} konnte nicht erzeugt werden und
	 *     authentifiziert daher niemanden. Prüfen Sie deren Konfiguration und deren Secret.
	 */
	public static ResKey2 ERROR_AUTHENTICATION_UNAVAILABLE__DOMAIN_ENDPOINT;

	/**
	 * The credential of a request does not grant the scope the request needs.
	 *
	 * @en The credential does not grant the permission "{0}" this request needs.
	 * @de Die Zugangsdaten gewähren nicht die Berechtigung "{0}", die diese Anfrage braucht.
	 */
	public static ResKey1 ERROR_INSUFFICIENT_SCOPE__SCOPE;

	static {
		initConstants(I18NConstants.class);
	}
}
