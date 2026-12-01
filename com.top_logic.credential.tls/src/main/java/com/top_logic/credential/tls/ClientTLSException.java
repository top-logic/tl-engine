/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.credential.tls;

import java.security.cert.CertificateException;

import com.top_logic.basic.exception.I18NFailure;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;

/**
 * Failure of a TLS handshake whose material, kept in secrets of a {@link SecretClientTLS}, cannot
 * be used.
 *
 * <p>
 * Raised by the trust manager of the {@link SecretClientTLS#getSSLContext() SSL context}, it is a
 * cause of the {@link javax.net.ssl.SSLHandshakeException} failing the connection. The message
 * names the secrets, never their content.
 * </p>
 */
public class ClientTLSException extends CertificateException implements I18NFailure {

	private final ResKey _errorKey;

	/**
	 * Creates a {@link ClientTLSException}.
	 *
	 * @param errorKey
	 *        See {@link #getErrorKey()}.
	 */
	public ClientTLSException(ResKey errorKey) {
		_errorKey = errorKey;
	}

	@Override
	public ResKey getErrorKey() {
		return _errorKey;
	}

	@Override
	public String getMessage() {
		// System messages are reported consistently in English.
		ResourcesModule.Module module = ResourcesModule.Module.INSTANCE;
		if (module.isActive()) {
			return module.getImplementationInstance().getLogBundle().getString(_errorKey);
		}
		return _errorKey.toString();
	}

}
