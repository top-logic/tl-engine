/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.credential.azure;

import java.util.concurrent.atomic.AtomicInteger;

import com.azure.core.http.HttpClient;
import com.azure.core.http.HttpClientProvider;
import com.azure.core.http.jdk.httpclient.JdkHttpClientProvider;
import com.azure.core.util.HttpClientOptions;

/**
 * {@link HttpClientProvider} of the tests, counting the clients it creates.
 *
 * <p>
 * Registered as service of the test class path. A test selects it with the Azure configuration
 * property <code>AZURE_HTTP_CLIENT_IMPLEMENTATION</code>.
 * </p>
 */
public class RecordingHttpClientProvider implements HttpClientProvider {

	private static final AtomicInteger CREATED = new AtomicInteger();

	private final JdkHttpClientProvider _jdk = new JdkHttpClientProvider();

	/**
	 * The number of clients created by this provider.
	 */
	public static int created() {
		return CREATED.get();
	}

	@Override
	public HttpClient createInstance() {
		CREATED.incrementAndGet();
		return _jdk.createInstance();
	}

	@Override
	public HttpClient createInstance(HttpClientOptions clientOptions) {
		CREATED.incrementAndGet();
		return _jdk.createInstance(clientOptions);
	}

}
