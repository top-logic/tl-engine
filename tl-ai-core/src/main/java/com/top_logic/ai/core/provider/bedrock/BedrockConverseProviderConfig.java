/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider.bedrock;

import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.defaults.StringDefault;
import com.top_logic.ai.core.provider.AbstractLLMProviderConfig;
import com.top_logic.ai.core.provider.ApiFamilies;
import com.top_logic.ai.core.provider.catalog.ModelInfo.ReasoningOptions;
import com.top_logic.ai.core.provider.LLMProvider;
import com.top_logic.ai.core.provider.LLMProviderConfig;
import com.top_logic.ai.core.provider.ToolLoading;
import com.top_logic.ai.core.provider.catalog.CatalogApi;

/**
 * {@link LLMProviderConfig} preset for the AWS Bedrock Converse streaming API.
 *
 * <p>
 * Configures a {@link BedrockConverseProvider} against any Bedrock-compatible endpoint, including
 * API gateways that expose the Bedrock Converse API and direct regional AWS Bedrock endpoints
 * ({@code https://bedrock-runtime.{region}.amazonaws.com}). An API key entry of the
 * {@link Config#getAuthentication() authentication} is sent as bearer token.
 * </p>
 *
 * <p>
 * No model-listing endpoint exists on Bedrock, so models must be added to the
 * {@link com.top_logic.ai.core.provider.LLMProviderConfig.Config#getModels() models} list
 * manually and {@code discoverModels()} always returns an empty list.
 * </p>
 */
@Label("AWS Bedrock")
@CatalogApi(npm = "@ai-sdk/amazon-bedrock")
@InApp
public class BedrockConverseProviderConfig extends AbstractLLMProviderConfig<BedrockConverseProviderConfig.Config> {

	/**
	 * Configuration for {@link BedrockConverseProviderConfig}.
	 */
	public interface Config extends AbstractLLMProviderConfig.Config {

		@Override
		@Mandatory
		String getBaseUrl();

		/** @see #getBaseUrl() */
		void setBaseUrl(String value);

		/** @see #getModels() */
		void setModels(List<String> value);

		@Override
		@StringDefault(DEFAULT_CATALOG_PROVIDER_ID)
		String getCatalogProviderId();
	}

	/**
	 * Default of {@link Config#getCatalogProviderId()}: the models.dev ID of AWS Bedrock, under which
	 * the catalog lists the Bedrock model IDs, e.g. {@code eu.anthropic.claude-opus-5-5}.
	 */
	public static final String DEFAULT_CATALOG_PROVIDER_ID = "amazon-bedrock";

	/** The part of a Bedrock model ID that marks a model of Anthropic. */
	private static final String CLAUDE = "claude";

	/** */
	@CalledByReflection
	public BedrockConverseProviderConfig(InstantiationContext context, Config config) {
		super(context, config);
	}

	@Override
	public LLMProvider newProvider() {
		// Do NOT run through normalizeBaseUrl — that strips /v1 which may be valid for some
		// Bedrock gateway paths. AbstractStreamingProvider trims trailing slashes internally.
		Config config = getConfig();
		String baseUrl = config.getBaseUrl();
		int connectTimeout = config.getConnectTimeout();
		int requestTimeout = config.getRequestTimeout();
		Map<String, String> customHeaders = config.getCustomHeaders();

		return new BedrockConverseProvider(getCredentials(), getClientTLS(), baseUrl, connectTimeout, requestTimeout,
			customHeaders, config.getCatalogProviderId());
	}

	@Override
	public List<String> discoverModels() {
		// AWS Bedrock has no model-listing endpoint; models must be configured manually.
		return List.of();
	}

	/**
	 * {@link ApiFamilies#ANTHROPIC} for a Claude model, otherwise the catalog provider ID.
	 *
	 * @see #isClaude(String)
	 */
	@Override
	public String getApiFamily(String model) {
		return isClaude(model) ? ApiFamilies.ANTHROPIC : getCatalogProviderId();
	}

	/**
	 * Everything for a Claude model, otherwise what the vendor has a documented field for.
	 *
	 * @see #isClaude(String)
	 */
	@Override
	public ReasoningOptions expressibleReasoning(String model, ReasoningOptions options) {
		return isClaude(model) ? options : BedrockConverseRequestBuilder.expressibleReasoning(model, options);
	}

	/**
	 * {@link ToolLoading#UPFRONT} for a Claude model, whose thinking is bound to the tools of the
	 * request: the Converse API has no deferred tools.
	 *
	 * @see #isClaude(String)
	 */
	@Override
	public ToolLoading getToolLoading(String model) {
		return isClaude(model) ? ToolLoading.UPFRONT : ToolLoading.APPEND;
	}

	/**
	 * Whether the given Bedrock model ID names a Claude model.
	 *
	 * <p>
	 * Bedrock spells the model of a vendor with the vendor's prefix and, for a cross-region inference
	 * profile, a region prefix in front of it (e.g. {@code eu.anthropic.claude-opus-5-5}); a gateway
	 * may also expose the plain model name. Each of them names Claude.
	 * </p>
	 */
	public static boolean isClaude(String model) {
		return model != null && model.toLowerCase(Locale.ROOT).contains(CLAUDE);
	}
}
