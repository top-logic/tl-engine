/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

import java.util.List;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.credential.FixedSecretSource;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.credential.ApiKey;
import com.top_logic.ai.core.provider.LLMProviderService.ModelCatalogConfig;
import com.top_logic.ai.core.provider.bedrock.BedrockConverseProviderConfig;
import com.top_logic.ai.core.provider.catalog.ModelInfo;
import com.top_logic.ai.core.provider.catalog.ModelInfo.ReasoningOptions;
import com.top_logic.ai.core.provider.catalog.ModelInfo.TokenBudget;
import com.top_logic.ai.core.provider.health.ModelOptions;

/**
 * Tests that Claude is of the {@link ApiFamilies#ANTHROPIC API family} on a provider that serves
 * the models of several vendors, so that it gets the options of that family there.
 */
public class TestApiFamily extends TestCase {

	private static final String BEDROCK = "bedrock";

	private static final String CLAUDE = "eu.anthropic.claude-opus-5-5";

	private static final String NOVA = "amazon.nova-pro-v1:0";

	private static final Map<String, Object> RUN_OPTIONS = Map.of(
		ProviderRequest.REASONING,
			new ReasoningSetting.Level(ReasoningEffort.HIGH, ReasoningEffort.HIGH, "high"),
		ProviderRequest.TOP_K, Integer.valueOf(40),
		ProviderRequest.CACHE_TTL, "1h");

	private LLMProviderService _service;

	/**
	 * Instantiating a provider configuration resolves its implementation class through the
	 * {@code TypeIndex}, which needs the module system.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(new TestSuite(TestApiFamily.class));
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_service = LLMProviderServiceFixture.start(new DefaultInstantiationContext(TestApiFamily.class),
			serviceConfig(bedrock(BEDROCK, CLAUDE, NOVA)));
	}

	@Override
	protected void tearDown() throws Exception {
		LLMProviderServiceFixture.stop(_service);
		_service = null;
		super.tearDown();
	}

	/**
	 * Bedrock answers the family of the model's vendor, and its catalog ID by default.
	 */
	public void testBedrockFamily() {
		assertEquals(ApiFamilies.ANTHROPIC, _service.getApiFamily(ModelRef.of(BEDROCK, CLAUDE)));
		assertEquals(ApiFamilies.ANTHROPIC, _service.getApiFamily(CLAUDE));
		assertEquals(BedrockConverseProviderConfig.DEFAULT_CATALOG_PROVIDER_ID,
			_service.getApiFamily(ModelRef.of(BEDROCK, NOVA)));
		assertEquals(BedrockConverseProviderConfig.DEFAULT_CATALOG_PROVIDER_ID,
			_service.getProviderId(ModelRef.of(BEDROCK, CLAUDE)));
	}

	/**
	 * With the default catalog ID, the catalog knows the Bedrock model IDs as configured.
	 */
	public void testBedrockModelsInCatalog() {
		ModelInfo info = _service.getModel(CLAUDE);
		assertNotNull("The catalog must know " + CLAUDE + ".", info);
		assertTrue(info.capabilities().reasoning());
	}

	/**
	 * The options of the family {@link ApiFamilies#ANTHROPIC} survive a switch to Claude on Bedrock.
	 */
	public void testClaudeOnBedrockKeepsAnthropicOptions() {
		Map<String, Object> options = ModelOptions.forTarget(RUN_OPTIONS,
			_service.getApiFamily(ModelRef.of(BEDROCK, CLAUDE)), ModelRef.of(BEDROCK, CLAUDE), _service.getModel(CLAUDE));

		assertEquals(new ReasoningSetting.Level(ReasoningEffort.HIGH, ReasoningEffort.HIGH, "high"),
			options.get(ProviderRequest.REASONING));
		assertEquals(Integer.valueOf(40), options.get(ProviderRequest.TOP_K));
		assertEquals("1h", options.get(ProviderRequest.CACHE_TTL));
	}

	/**
	 * Another model on Bedrock gets none of them.
	 */
	public void testOtherModelOnBedrockGetsNoAnthropicOptions() {
		Map<String, Object> options = ModelOptions.forTarget(RUN_OPTIONS,
			_service.getApiFamily(ModelRef.of(BEDROCK, NOVA)), ModelRef.of(BEDROCK, NOVA), _service.getModel(NOVA));

		assertEquals(new ReasoningSetting.Unset(ReasoningEffort.HIGH), options.get(ProviderRequest.REASONING));
		assertNull(options.get(ProviderRequest.TOP_K));
		assertNull(options.get(ProviderRequest.CACHE_TTL));
	}

	/**
	 * Only Claude gets a token budget, and only models with a field in the Converse API get anything.
	 */
	public void testExpressibleReasoningOnBedrock() {
		LLMProviderConfig bedrock = _service.getProvider(BEDROCK);
		ReasoningOptions options = new ReasoningOptions(List.of("low", "high"), true, new TokenBudget(1024, null));

		assertEquals(options, bedrock.expressibleReasoning(CLAUDE, options));
		assertEquals(new ReasoningOptions(List.of("low", "high"), true, null),
			bedrock.expressibleReasoning("eu.amazon.nova-2-lite-v1:0", options));
		assertEquals("Amazon Bedrock documents no switch for GLM.",
			new ReasoningOptions(List.of("low", "high"), false, null),
			bedrock.expressibleReasoning("zai.glm-5.4", options));
		assertEquals(ReasoningOptions.NONE, bedrock.expressibleReasoning("openai.gpt-oss-120b-1:0", options));

		assertEquals(List.of("low", "medium", "high", "xhigh", "max"),
			_service.getSelectableEfforts(CLAUDE).stream().map(ReasoningEffort::getExternalName).toList());
		assertEquals(List.of(), _service.getSelectableEfforts(NOVA));
	}

	private static LLMProviderService.Config<?> serviceConfig(LLMProviderConfig.Config... providers) {
		@SuppressWarnings("unchecked")
		LLMProviderService.Config<LLMProviderService> result =
			(LLMProviderService.Config<LLMProviderService>) TypedConfiguration.newConfigItem(
				LLMProviderService.Config.class);
		for (LLMProviderConfig.Config provider : providers) {
			result.getProviders().put(provider.getName(), provider);
		}
		ModelCatalogConfig catalog = TypedConfiguration.newConfigItem(ModelCatalogConfig.class);
		set(result, LLMProviderService.Config.MODEL_CATALOG, catalog);
		return result;
	}

	private static LLMProviderConfig.Config bedrock(String name, String... models) {
		BedrockConverseProviderConfig.Config result =
			TypedConfiguration.newConfigItem(BedrockConverseProviderConfig.Config.class);
		set(result, PolymorphicConfiguration.IMPLEMENTATION_CLASS_NAME, BedrockConverseProviderConfig.class);
		result.setName(name);
		set(result, LLMProviderConfig.Config.BASE_URL, "https://bedrock.example.com");
		set(result, LLMProviderConfig.Config.MODELS, List.of(models));
		result.getAuthentication().add(ApiKey.config(FixedSecretSource.config("test")));
		return result;
	}

	private static void set(ConfigurationItem item, String property, Object value) {
		item.update(item.descriptor().getProperty(property), value);
	}
}
