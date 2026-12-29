/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider.openai;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.ai.core.provider.AbstractLLMProviderConfig;
import com.top_logic.ai.core.provider.LLMProvider;
import com.top_logic.ai.core.provider.LLMProviderConfig;
import com.top_logic.ai.core.provider.catalog.CatalogApi;

/**
 * {@link LLMProviderConfig} for a server speaking the <code>OpenAI</code> Responses API
 * (<code>/responses</code> below the root of the API).
 *
 * <p>
 * The API of <code>OpenAI</code> itself and of <code>xAI</code>. The requests are sent by an
 * {@link OpenAIResponsesProvider}.
 * </p>
 */
@Label("OpenAI Responses")
@CatalogApi(npm = "@ai-sdk/openai", url = "https://api.openai.com/v1")
@CatalogApi(npm = "@ai-sdk/xai", url = "https://api.x.ai/v1")
@InApp
public class ResponsesProviderConfig extends AbstractLLMProviderConfig<ResponsesProviderConfig.Config> {

	/**
	 * Configuration for {@link ResponsesProviderConfig}.
	 */
	public interface Config extends AbstractLLMProviderConfig.Config {

		/**
		 * The root of the API including its version, in front of the path <code>/responses</code>,
		 * e.g. <code>https://api.openai.com/v1</code>.
		 *
		 * <p>
		 * A URL without path, e.g. <code>https://api.openai.com</code>, means the version
		 * <code>/v1</code>.
		 * </p>
		 */
		@Override
		@Mandatory
		String getBaseUrl();

		/** @see #getBaseUrl() */
		void setBaseUrl(String value);
	}

	/** */
	@CalledByReflection
	public ResponsesProviderConfig(InstantiationContext context, Config config) {
		super(context, config);
	}

	@Override
	public LLMProvider newProvider() {
		Config config = getConfig();
		return new OpenAIResponsesProvider(
			getCredentials(), getClientTLS(), apiRoot(),
			config.getConnectTimeout(), config.getRequestTimeout(), config.getCustomHeaders());
	}
}
