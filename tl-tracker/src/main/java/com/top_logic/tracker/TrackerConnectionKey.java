/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tracker;

import java.util.Objects;

import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.equal.ConfigEquality;
import com.top_logic.basic.credential.ClientTLS;
import com.top_logic.basic.credential.SecretStoreService;

/**
 * Everything the {@link TrackerProvider} of a connection depends on: the {@link TrackerService}
 * keeps one provider per key, so that a changed connection or a replaced token gets a new provider.
 * The key holds no credential.
 *
 * @param connection
 *        The identifier of the connection, by which the providers of a connection are
 *        {@link TrackerService#forget(String) forgotten}.
 * @param providerType
 *        The {@link TrackerProviderType#getName() name of the type} of the server.
 * @param url
 *        The URL of the server, empty for the {@link TrackerProviderType#defaultUrl() public service}
 *        of the type.
 * @param secretName
 *        The name of the secret in the {@link SecretStoreService} holding the credentials of the
 *        connection, see {@link TrackerProviderType#credentialSecret(String, String)}.
 * @param tls
 *        The client TLS of the connection, <code>null</code> for the default TLS settings of the JVM.
 *        It is not changed after the key was created.
 */
public record TrackerConnectionKey(String connection, String providerType, String url, String secretName,
		PolymorphicConfiguration<? extends ClientTLS> tls) {

	/**
	 * Creates a {@link TrackerConnectionKey} with the default TLS settings of the JVM.
	 */
	public TrackerConnectionKey(String connection, String providerType, String url, String secretName) {
		this(connection, providerType, url, secretName, null);
	}

	/**
	 * Two keys with equal client TLS configurations are equal, also if the configurations are different
	 * objects.
	 */
	@Override
	public boolean equals(Object obj) {
		return obj instanceof TrackerConnectionKey other
			&& Objects.equals(connection, other.connection)
			&& Objects.equals(providerType, other.providerType)
			&& Objects.equals(url, other.url)
			&& Objects.equals(secretName, other.secretName)
			&& ConfigEquality.INSTANCE_ALL_BUT_DERIVED.equals(tls, other.tls);
	}

	@Override
	public int hashCode() {
		return Objects.hash(connection, providerType, url, secretName);
	}

}
