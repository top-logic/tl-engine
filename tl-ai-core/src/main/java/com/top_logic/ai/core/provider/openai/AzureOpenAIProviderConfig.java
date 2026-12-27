/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider.openai;

import java.util.List;
import java.util.Map;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.EnumDefaultValue;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.ComplexDefault;
import com.top_logic.basic.config.annotation.defaults.StringDefault;
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.basic.credential.ApiKey;
import com.top_logic.basic.credential.Authentication;
import com.top_logic.ai.core.provider.AbstractLLMProviderConfig;
import com.top_logic.ai.core.provider.AuthScheme;
import com.top_logic.ai.core.provider.LLMProvider;
import com.top_logic.ai.core.provider.LLMProviderConfig;
import com.top_logic.ai.core.provider.PdfInput;
import com.top_logic.ai.core.provider.chatcompletions.ChatCompletionsProvider;
import com.top_logic.ai.core.provider.chatcompletions.ReasoningOffConfig;
import com.top_logic.ai.core.provider.chatcompletions.ReasoningOffParameters;
import com.top_logic.ai.core.provider.chatcompletions.TokenLimitParam;
import com.top_logic.ai.core.provider.catalog.CatalogApi;
import com.top_logic.ai.core.provider.catalog.ModelInfo.ReasoningOptions;

/**
 * {@link LLMProviderConfig} preset for Azure <code>OpenAI</code> Chat Completions deployment endpoints.
 *
 * <p>
 * Configures a {@link ChatCompletionsProvider} with the Azure-specific deployment path
 * {@code /openai/deployments/{model}/chat/completions}, an {@code api-version} query parameter, and
 * a selectable authentication scheme ({@link AuthScheme#BEARER} for gateways such as Nexus GPT /
 * Carina chat; {@link AuthScheme#API_KEY} for real Azure <code>OpenAI</code> subscription-key auth). No
 * model-listing endpoint is available on Azure, so models must be added to the
 * {@link com.top_logic.ai.core.provider.LLMProviderConfig.Config#getModels() models} list
 * manually.
 * </p>
 */
@Label("Azure OpenAI")
@CatalogApi(npm = "@ai-sdk/azure")
@InApp
public class AzureOpenAIProviderConfig extends AbstractLLMProviderConfig<AzureOpenAIProviderConfig.Config> {

	/**
	 * {@link EnumDefaultValue} providing {@link AuthScheme#BEARER} as the default auth scheme.
	 */
	public static final class BearerDefault extends EnumDefaultValue {
		@Override
		public Object getDefaultValue(ConfigurationDescriptor descriptor, String propertyName) {
			return AuthScheme.BEARER;
		}
	}

	/**
	 * Configuration for {@link AzureOpenAIProviderConfig}.
	 */
	@DisplayOrder({
		LLMProviderConfig.Config.CATALOG_PROVIDER_ID,
		LLMProviderConfig.Config.BASE_URL,
		LLMProviderConfig.Config.AUTHENTICATION,
		Config.API_VERSION,
		Config.AUTH_SCHEME,
		LLMProviderConfig.Config.MODELS,
		LLMProviderConfig.Config.CONNECT_TIMEOUT,
		LLMProviderConfig.Config.REQUEST_TIMEOUT,
		LLMProviderConfig.Config.PDF_INPUT,
		LLMProviderConfig.Config.PDF_MAX_PAGES,
		ReasoningOffConfig.REASONING_OFF_PARAMETERS,
		LLMProviderConfig.Config.CUSTOM_HEADERS,
	})
	public interface Config extends AbstractLLMProviderConfig.Config, ReasoningOffConfig {

		/** Configuration property name for {@link #getApiVersion()}. */
		String API_VERSION = "api-version";

		/** Configuration property name for {@link #getAuthScheme()}. */
		String AUTH_SCHEME = "auth-scheme";

		/**
		 * How the requests to the deployment are authenticated.
		 *
		 * <p>
		 * An {@link ApiKey API key} entry is sent in the header given by the
		 * {@link #getAuthScheme() authentication scheme}: the Azure subscription key with
		 * {@link AuthScheme#API_KEY}, the bearer token of a gateway with {@link AuthScheme#BEARER}.
		 * The other entries define their header themselves. If empty, the requests are sent
		 * without authentication.
		 * </p>
		 */
		@Override
		List<PolymorphicConfiguration<? extends Authentication>> getAuthentication();

		@Override
		@Mandatory
		String getBaseUrl();

		/** @see #getBaseUrl() */
		void setBaseUrl(String value);

		/**
		 * The {@code api-version} query parameter sent on every request.
		 *
		 * <p>Defaults to {@code 2024-10-21}, which is the version required by Nexus GPT and
		 * Carina chat gateways as well as production Azure <code>OpenAI</code> deployments.</p>
		 */
		@Name(API_VERSION)
		@StringDefault("2024-10-21")
		String getApiVersion();

		/** @see #getApiVersion() */
		void setApiVersion(String value);

		/**
		 * The HTTP authentication scheme used to send an {@link ApiKey API key} entry of the
		 * {@link #getAuthentication() authentication}.
		 *
		 * <p>{@link AuthScheme#BEARER} (the default) places the key in the {@code Authorization}
		 * header, which is what Nexus and Carina gateways expect. {@link AuthScheme#API_KEY}
		 * places it in the {@code api-key} header, which is required by real Azure
		 * <code>OpenAI</code> resource endpoints.</p>
		 *
		 * <p>Not used for the other entries, which define their header themselves.</p>
		 */
		@Name(AUTH_SCHEME)
		@ComplexDefault(BearerDefault.class)
		AuthScheme getAuthScheme();

		/** @see #getAuthScheme() */
		void setAuthScheme(AuthScheme value);
	}

	/** */
	@CalledByReflection
	public AzureOpenAIProviderConfig(InstantiationContext context, Config config) {
		super(context, config, config.getAuthScheme().getHeader(), config.getAuthScheme().getScheme());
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
		int connectTimeout = config.getConnectTimeout();
		int requestTimeout = config.getRequestTimeout();
		Map<String, String> customHeaders = config.getCustomHeaders();
		String apiVersion = config.getApiVersion();

		return new ChatCompletionsProvider(
			getCredentials(), getClientTLS(), normalizedBaseUrl(), connectTimeout, requestTimeout, customHeaders,
			"/openai/deployments/{model}/chat/completions",
			Map.of("api-version", apiVersion),
			TokenLimitParam.MAX_COMPLETION_TOKENS)
				.withReasoningOff(reasoningOff());
	}

	@Override
	public List<String> discoverModels() {
		// Azure OpenAI has no model-listing endpoint; models must be configured manually.
		return List.of();
	}
}
