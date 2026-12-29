/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tracker;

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
 */
public record TrackerConnectionKey(String connection, String providerType, String url, String secretName) {
	// Pure data.
}
