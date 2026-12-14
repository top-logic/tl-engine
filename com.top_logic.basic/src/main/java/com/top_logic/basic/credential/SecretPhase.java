/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.credential;

/**
 * When a secret is needed, stated by the consumer asking a {@link SecretSource} or a
 * {@link SecretStore} for it.
 *
 * <p>
 * A {@link SecretStore} that works only in the running application, e.g. one keeping its secrets in
 * the database of the application, neither delivers nor accepts a secret needed for
 * {@link #STARTUP}.
 * </p>
 *
 * @see NeededFor Declaring the phase at the configuration property of a secret.
 */
public enum SecretPhase {

	/**
	 * The secret is needed only in the running application, e.g. an access token or an API key.
	 */
	RUNTIME,

	/**
	 * The secret must be available without a running application, e.g. a database password or an
	 * encryption key.
	 */
	STARTUP;

}
