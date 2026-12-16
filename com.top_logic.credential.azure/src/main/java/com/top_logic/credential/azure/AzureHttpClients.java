/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.credential.azure;

import com.azure.core.http.HttpClient;

/**
 * Factory for the {@link HttpClient}s of the Azure SDK clients of this module.
 *
 * <p>
 * A client sends its requests with a client of the running {@link AzureRuntime}, which it takes
 * with its first request. Creating a client needs no running service and starts nothing. A request
 * while the service is not running fails with
 * {@link I18NConstants#ERROR_AZURE_RUNTIME_NOT_RUNNING}.
 * </p>
 *
 * <p>
 * The service sends with the JDK HTTP client of <code>azure-core-http-jdk-httpclient</code>, unless
 * the Azure configuration property <code>AZURE_HTTP_CLIENT_IMPLEMENTATION</code> selects another
 * {@link com.azure.core.http.HttpClientProvider} of the class path, see {@link AzureRuntime}.
 * </p>
 */
public final class AzureHttpClients {

	private AzureHttpClients() {
		// Static utility.
	}

	/**
	 * Creates the {@link HttpClient} for the given connection options.
	 *
	 * @param config
	 *        The connection options.
	 * @return A new client.
	 */
	public static HttpClient create(AzureRestConfig config) {
		return new RuntimeHttpClient(config);
	}

}
