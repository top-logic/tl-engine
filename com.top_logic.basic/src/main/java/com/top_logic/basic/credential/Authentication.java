/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.credential;

/**
 * One kind of authentication of a consumer at an external service.
 *
 * <p>
 * Common super type of everything a consumer may list in its {@link AuthenticationConfig
 * authentication}: the {@link CredentialProvider}s authenticating each request, the
 * {@link ClientTLS} securing the connection, and the {@link ApiKey} a consumer sends in the header
 * its service expects. A consumer instantiates the list with
 * {@link Authentications#create(com.top_logic.basic.config.InstantiationContext, String, java.util.List, String, String)}.
 * </p>
 *
 * <p>
 * An implementation implements {@link CredentialProvider} or {@link ClientTLS}; {@link ApiKey} is
 * the only direct implementation.
 * </p>
 */
public interface Authentication {

	/**
	 * Whether the material of this authentication, e.g. a secret, is available now.
	 *
	 * <p>
	 * Asked each time a consumer chooses whether to offer the external service, so that the
	 * service is offered as soon as its material is provided. The check is local and cheap: it
	 * never contacts a server, never reveals a secret and does not fail for an absent secret.
	 * Whether the material is valid is not checked; a failure is reported when it is used.
	 * </p>
	 *
	 * @see SecretSource#isAvailable()
	 */
	default boolean isAvailable() {
		return true;
	}

}
