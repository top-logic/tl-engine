/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider.mistral;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.defaults.StringDefault;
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
 * {@link LLMProviderConfig} for the Mistral AI API.
 *
 * <p>
 * Mistral speaks the Chat Completions API with deviations, which the {@link MistralProvider} takes
 * into account.
 * </p>
 */
@Label("Mistral")
@CatalogApi(npm = "@ai-sdk/mistral")
@InApp
public class MistralProviderConfig extends AbstractLLMProviderConfig<MistralProviderConfig.Config> {

	/**
	 * Configuration for {@link MistralProviderConfig}.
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
		 * <code>/chat/completions</code>.
		 *
		 * <p>
		 * A URL without path means the version <code>/v1</code>.
		 * </p>
		 */
		@Override
		@StringDefault(MistralProvider.DEFAULT_BASE_URL)
		String getBaseUrl();

		@Override
		@StringDefault("mistral")
		String getCatalogProviderId();
	}

	/** */
	@CalledByReflection
	public MistralProviderConfig(InstantiationContext context, Config config) {
		super(context, config);
	}

	/**
	 * {@link ChatCompletionsProvider#DEFAULT_PDF_INPUT}: the {@link MistralProvider} speaks the Chat
	 * Completions API.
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
		return new MistralProvider(
			getCredentials(), getClientTLS(), apiRoot(),
			config.getConnectTimeout(), config.getRequestTimeout(), config.getCustomHeaders())
				.withReasoningOff(reasoningOff());
	}
}
