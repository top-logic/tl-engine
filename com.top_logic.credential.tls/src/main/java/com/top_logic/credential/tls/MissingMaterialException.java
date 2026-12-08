/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.credential.tls;

import com.top_logic.basic.credential.SecretSource;
import com.top_logic.basic.util.ResKey;

/**
 * Failure of a TLS handshake whose material is incomplete: the sources do not hold some of the
 * secrets of a {@link SecretClientTLS} (see {@link SecretSource#lookup()}), so the connection is
 * not set up yet.
 *
 * <p>
 * Tells a connection that is not set up yet from a secret that is present but cannot be read or
 * holds the wrong material, which fails the handshake with a {@link ClientTLSException} of another
 * kind. The message names all missing secrets, never a value.
 * </p>
 *
 * @see #find(Throwable)
 */
public class MissingMaterialException extends ClientTLSException {

	/**
	 * Creates a {@link MissingMaterialException}.
	 *
	 * @param errorKey
	 *        See {@link #getErrorKey()}.
	 */
	public MissingMaterialException(ResKey errorKey) {
		super(errorKey);
	}

	/**
	 * The {@link MissingMaterialException} among the given failure and its causes.
	 *
	 * @param failure
	 *        The failure of a connection, <code>null</code> for none.
	 * @return The failure because of missing material, <code>null</code> if the failure has
	 *         another reason.
	 */
	public static MissingMaterialException find(Throwable failure) {
		for (Throwable cause = failure; cause != null; cause = cause.getCause() == cause ? null : cause.getCause()) {
			if (cause instanceof MissingMaterialException missing) {
				return missing;
			}
		}
		return null;
	}

}
