/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.credential.azure;

import com.azure.core.http.HttpClient;

import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.credential.azure.AzureRuntime;

/**
 * {@link AzureRuntime} of the tests, whose clients send the requests to the instance metadata
 * service to a mock server.
 *
 * @see ImdsRedirect
 */
public class TestingAzureRuntime extends AzureRuntime {

	/**
	 * Creates a {@link TestingAzureRuntime} from configuration.
	 */
	public TestingAzureRuntime(InstantiationContext context, Config<?> config) {
		super(context, config);
	}

	@Override
	protected HttpClient decorate(HttpClient client) {
		return new ImdsRedirect(client);
	}

}
