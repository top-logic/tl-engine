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
import com.top_logic.ai.core.provider.AbstractLLMProviderConfig;
import com.top_logic.ai.core.provider.LLMProvider;
import com.top_logic.ai.core.provider.LLMProviderConfig;
import com.top_logic.ai.core.provider.PdfInput;
import com.top_logic.ai.core.provider.chatcompletions.ChatCompletionsProvider;
import com.top_logic.ai.core.provider.catalog.CatalogApi;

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
	public interface Config extends AbstractLLMProviderConfig.Config {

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

	@Override
	public LLMProvider newProvider() {
		Config config = getConfig();
		return new MistralProvider(
			getCredentials(), getClientTLS(), apiRoot(),
			config.getConnectTimeout(), config.getRequestTimeout(), config.getCustomHeaders());
	}
}
