/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.credential.azure;

import com.azure.core.http.HttpClient;
import com.azure.core.http.HttpRequest;
import com.azure.core.http.HttpResponse;
import com.azure.core.util.Context;

import com.top_logic.basic.exception.I18NRuntimeException;

import reactor.core.publisher.Mono;

/**
 * {@link HttpClient} of an Azure SDK client that sends with a client of the running
 * {@link AzureRuntime}.
 *
 * <p>
 * The client of the service is taken with the first request, so creating an Azure SDK client needs
 * no running service and starts nothing. After a restart of the service, the next request takes a
 * client of the running service.
 * </p>
 */
final class RuntimeHttpClient implements HttpClient {

	private final AzureRestConfig _config;

	/** The service that built {@link #_client}, <code>null</code> before the first request. */
	private AzureRuntime _owner;

	private HttpClient _client;

	/**
	 * Creates a {@link RuntimeHttpClient}.
	 *
	 * @param config
	 *        The connection options.
	 */
	RuntimeHttpClient(AzureRestConfig config) {
		_config = config;
	}

	/**
	 * The client of the running {@link AzureRuntime} for the connection options.
	 *
	 * @throws I18NRuntimeException
	 *         With {@link I18NConstants#ERROR_AZURE_RUNTIME_NOT_RUNNING}, if the service is not
	 *         running.
	 */
	private synchronized HttpClient client() {
		AzureRuntime runtime = AzureRuntime.running();
		if (runtime != _owner) {
			_client = runtime.createHttpClient(_config);
			_owner = runtime;
		}
		return _client;
	}

	@Override
	public Mono<HttpResponse> send(HttpRequest request) {
		return client().send(request);
	}

	@Override
	public Mono<HttpResponse> send(HttpRequest request, Context context) {
		return client().send(request, context);
	}

	@Override
	public HttpResponse sendSync(HttpRequest request, Context context) {
		return client().sendSync(request, context);
	}

}
