/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.credential;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;

/**
 * Configuration mixin of a consumer of an external service that connects with {@link ClientTLS}.
 *
 * <p>
 * The configuration of a consumer extends this interface and instantiates the {@link #getTls()
 * TLS settings} with its other properties. Without TLS settings, the consumer connects with the
 * defaults of the JVM.
 * </p>
 */
public interface ClientTLSConfig extends ConfigurationItem {

	/**
	 * @see #getTls()
	 */
	String TLS = "tls";

	/**
	 * The certificates for the encrypted connection to the server: a client certificate, with
	 * which the application identifies itself, and the CA certificate, against which the
	 * certificate of the server is checked.
	 *
	 * <p>
	 * Set this only if the server requests a client certificate, or if the certificate of the
	 * server comes from a certificate authority of your own. If empty, the application sends no
	 * client certificate and checks the server against the certificate authorities that Java
	 * trusts by default.
	 * </p>
	 */
	@Name(TLS)
	@Label("Client TLS")
	PolymorphicConfiguration<? extends ClientTLS> getTls();

	/**
	 * @see #getTls()
	 */
	void setTls(PolymorphicConfiguration<? extends ClientTLS> value);

}
