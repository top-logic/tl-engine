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
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.ai.core.provider.AbstractLLMProviderConfig;
import com.top_logic.ai.core.provider.LLMProvider;
import com.top_logic.ai.core.provider.LLMProviderConfig;
import com.top_logic.ai.core.provider.PdfInput;
import com.top_logic.ai.core.provider.chatcompletions.ChatCompletionsProvider;
import com.top_logic.ai.core.provider.chatcompletions.ReasoningOffConfig;
import com.top_logic.ai.core.provider.chatcompletions.ReasoningOffParameters;
import com.top_logic.ai.core.provider.catalog.CatalogApi;
import com.top_logic.ai.core.provider.catalog.ModelInfo.ReasoningOptions;

/**
 * {@link LLMProviderConfig} for a server speaking the <code>OpenAI</code> Chat Completions API
 * (<code>/chat/completions</code> below the root of the API).
 *
 * <p>
 * Many providers and gateways offer this API, as do local servers (Ollama, LM Studio,
 * <code>vLLM</code>), which take requests without authentication: their
 * {@link Config#getAuthentication() authentication} stays empty. The requests are sent by a
 * {@link ChatCompletionsProvider}.
 * </p>
 */
@Label("OpenAI Chat Completions")
@CatalogApi(npm = "@ai-sdk/openai-compatible")
@InApp
public class ChatCompletionsProviderConfig extends AbstractLLMProviderConfig<ChatCompletionsProviderConfig.Config> {

	/**
	 * Configuration for {@link ChatCompletionsProviderConfig}.
	 */
	@DisplayOrder({
		LLMProviderConfig.Config.CATALOG_PROVIDER_ID,
		LLMProviderConfig.Config.BASE_URL,
		LLMProviderConfig.Config.AUTHENTICATION,
		LLMProviderConfig.Config.MODELS,
		LLMProviderConfig.Config.CONNECT_TIMEOUT,
		LLMProviderConfig.Config.REQUEST_TIMEOUT,
		LLMProviderConfig.Config.PDF_INPUT,
		LLMProviderConfig.Config.PDF_MAX_PAGES,
		ReasoningOffConfig.REASONING_OFF_PARAMETERS,
		LLMProviderConfig.Config.CUSTOM_HEADERS,
	})
	public interface Config extends AbstractLLMProviderConfig.Config, ReasoningOffConfig {

		/**
		 * The root of the API including its version, in front of the path
		 * <code>/chat/completions</code>, e.g. <code>https://api.openai.com/v1</code>,
		 * <code>http://localhost:11434/v1</code> or <code>https://open.bigmodel.cn/api/paas/v4</code>.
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
	public ChatCompletionsProviderConfig(InstantiationContext context, Config config) {
		super(context, config);
	}

	/**
	 * {@link ChatCompletionsProvider#DEFAULT_PDF_INPUT}: this provider speaks the Chat Completions
	 * API.
	 */
	@Override
	public PdfInput defaultPdfInput() {
		return ChatCompletionsProvider.DEFAULT_PDF_INPUT;
	}

	/**
	 * The switch only if the fields for it are known.
	 *
	 * @see ReasoningOffParameters#expressibleReasoning(String, ReasoningOptions,
	 *      ReasoningOffParameters)
	 */
	@Override
	public ReasoningOptions expressibleReasoning(String model, ReasoningOptions options) {
		return ReasoningOffParameters.expressibleReasoning(model, options, reasoningOff());
	}

	/**
	 * How the reasoning is switched off for a model whose model override states nothing about it.
	 */
	private ReasoningOffParameters reasoningOff() {
		return ReasoningOffParameters.of(getConfig(), getCatalogProviderId());
	}

	@Override
	public LLMProvider newProvider() {
		Config config = getConfig();
		return new ChatCompletionsProvider(
			getCredentials(), getClientTLS(), apiRoot(),
			config.getConnectTimeout(), config.getRequestTimeout(), config.getCustomHeaders())
				.withReasoningOff(reasoningOff());
	}
}
