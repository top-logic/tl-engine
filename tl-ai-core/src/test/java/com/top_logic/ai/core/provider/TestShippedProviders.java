/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

import java.util.List;
import java.util.Map;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.credential.ApiKey;
import com.top_logic.basic.credential.Authentication;
import com.top_logic.basic.credential.NamedSecretSource;
import com.top_logic.ai.core.agent.AgentRuntimeService;
import com.top_logic.ai.core.junit.TestResources;
import com.top_logic.ai.core.provider.anthropic.AnthropicMessagesProvider;
import com.top_logic.ai.core.provider.anthropic.AnthropicProviderConfig;
import com.top_logic.ai.core.provider.catalog.ModelInfo;
import com.top_logic.ai.core.provider.catalog.ModelsDevFetcher;
import com.top_logic.ai.core.provider.mistral.MistralProvider;
import com.top_logic.ai.core.provider.mistral.MistralProviderConfig;
import com.top_logic.ai.core.provider.openai.OpenAIResponsesProvider;
import com.top_logic.ai.core.provider.openai.ResponsesProviderConfig;

/**
 * The providers tl-ai-core ships in its configuration: the four public providers, each with its
 * secret and with models the bundled catalog knows as able to call tools.
 *
 * <p>
 * Read from the configuration of the test application, so the aliases of {@code tl-ai-core.conf.xml}
 * are expanded as in an application. The expected model lists are the defaults of these aliases;
 * where the variable of an alias is set in the environment, the comparison of that list is skipped.
 * </p>
 */
public class TestShippedProviders extends TestCase {

	/**
	 * Provider name, secret name, variable of the models and the models used without it, the
	 * provider type, the base URL, the catalog provider ID and the provider speaking the API.
	 */
	private record Shipped(String name, String secret, String modelsVariable, List<String> models,
			Class<? extends LLMProviderConfig> type, String baseUrl, String catalogId,
			Class<? extends LLMProvider> api) {
		// Plain value.
	}

	private static final List<Shipped> SHIPPED = List.of(
		new Shipped("anthropic", "tl_anthropic_api_key", "tl_anthropic_models",
			List.of("claude-sonnet-5-5", "claude-opus-5-5", "claude-haiku-5-5"),
			AnthropicProviderConfig.class, "https://api.anthropic.com", "anthropic", AnthropicMessagesProvider.class),
		new Shipped("openai", "tl_openai_api_key", "tl_openai_models",
			List.of("gpt-5.5", "gpt-5.4-mini"),
			ResponsesProviderConfig.class, "https://api.openai.com/v1", "openai", OpenAIResponsesProvider.class),
		new Shipped("mistral", "tl_mistral_api_key", "tl_mistral_models",
			List.of("mistral-medium-latest", "mistral-small-latest"),
			MistralProviderConfig.class, "https://api.mistral.ai/v1", "mistral", MistralProvider.class),
		new Shipped("xai", "tl_xai_api_key", "tl_xai_models",
			List.of("grok-4.7", "grok-4.3"),
			ResponsesProviderConfig.class, "https://api.x.ai/v1", "xai", OpenAIResponsesProvider.class));

	/** The variable of the default model of the agents. */
	private static final String DEFAULT_MODEL_VARIABLE = "tl_ai_default_model";

	/** The variable for the way the provider anthropic offers the tools of skills. */
	private static final String TOOL_LOADING_VARIABLE = "tl_anthropic_tool_loading";

	/** The four providers, in this order, each referencing its secret by name. */
	public void testTheProvidersAndTheirSecrets() throws ConfigurationException {
		Map<String, LLMProviderConfig.Config> providers = providers();
		assertEquals(SHIPPED.stream().map(Shipped::name).toList(), List.copyOf(providers.keySet()));
		for (Shipped shipped : SHIPPED) {
			LLMProviderConfig.Config provider = providers.get(shipped.name());
			NamedSecretSource.Config secret = apiKey(provider);
			assertEquals(shipped.name(), shipped.secret(), secret.getName());
		}
	}

	/**
	 * Each provider is of the type of its API, reaches the server of its vendor and finds its models
	 * under the catalog ID of the vendor.
	 */
	public void testTheTypesAndServersOfTheProviders() throws ConfigurationException {
		Map<String, LLMProviderConfig.Config> providers = providers();
		for (Shipped shipped : SHIPPED) {
			LLMProviderConfig.Config provider = providers.get(shipped.name());
			assertEquals(shipped.name(), shipped.type(), provider.getImplementationClass());
			assertEquals(shipped.name(), shipped.baseUrl(), provider.getBaseUrl());
			assertEquals(shipped.name(), shipped.catalogId(), provider.getCatalogProviderId());
		}
	}

	/** Each provider can be created and creates the provider speaking its API. */
	public void testTheProvidersCanBeCreated() throws ConfigurationException {
		Map<String, LLMProviderConfig.Config> providers = providers();
		for (Shipped shipped : SHIPPED) {
			LLMProviderConfig provider =
				SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(providers.get(shipped.name()));
			assertTrue(shipped.name(), shipped.type().isInstance(provider));
			assertTrue(shipped.name(),
				shipped.api().isInstance(TestResources.closeAfterTest(provider.createProvider())));
		}
	}

	/**
	 * The model lists survive the alias expansion as lists: a default containing commas reaches the
	 * provider as one model per entry.
	 */
	public void testTheModelsOfTheAliasDefaults() throws ConfigurationException {
		Map<String, LLMProviderConfig.Config> providers = providers();
		for (Shipped shipped : SHIPPED) {
			if (isSet(shipped.modelsVariable())) {
				continue;
			}
			assertEquals(shipped.name(), shipped.models(), providers.get(shipped.name()).getModels());
		}
	}

	/**
	 * Without the variable of its PDF input, a provider has none configured, so its API decides.
	 */
	public void testThePdfInputIsNotSetWithoutItsVariable() throws ConfigurationException {
		Map<String, LLMProviderConfig.Config> providers = providers();
		for (Shipped shipped : SHIPPED) {
			if (isSet(pdfInputVariable(shipped))) {
				continue;
			}
			assertNull(shipped.name(), providers.get(shipped.name()).getPdfInput());
		}
	}

	/** Without its variable, the way to offer the tools of skills is not set, so the model decides. */
	public void testTheToolLoadingIsNotSetWithoutItsVariable() throws ConfigurationException {
		if (isSet(TOOL_LOADING_VARIABLE)) {
			return;
		}
		assertNull(((AnthropicProviderConfig.Config) providers().get("anthropic")).getToolLoading());
	}

	/** The variable of the PDF input of a shipped provider. */
	private static String pdfInputVariable(Shipped shipped) {
		return "tl_" + shipped.name() + "_pdf_input";
	}

	/** Every model a shipped provider exposes is one the bundled catalog lists as calling tools. */
	public void testTheModelsAreInTheCatalogAndCallTools() throws ConfigurationException {
		for (LLMProviderConfig.Config provider : providers().values()) {
			String catalogId = provider.getCatalogProviderId();
			assertNotNull(provider.getName(), catalogId);
			Map<String, ModelInfo> known =
				ModelsDevFetcher.loadSnapshot(Map.of(catalogId, Set.copyOf(provider.getModels())))
					.getOrDefault(catalogId, Map.of());
			for (String model : provider.getModels()) {
				ModelInfo info = known.get(model);
				assertNotNull("Model '" + model + "' of provider '" + provider.getName()
					+ "' is not in the bundled catalog.", info);
				assertTrue("Model '" + model + "' cannot call tools.", info.capabilities().toolCall());
			}
		}
	}

	/** Without its variable, the default model of the agents is empty, that is: not configured. */
	public void testTheDefaultModelIsEmptyWithoutItsVariable() throws ConfigurationException {
		if (isSet(DEFAULT_MODEL_VARIABLE)) {
			return;
		}
		AgentRuntimeService.Config<?> runtime = (AgentRuntimeService.Config<?>) ApplicationConfig.getInstance()
			.getServiceConfiguration(AgentRuntimeService.class);
		ModelRef model = runtime.getDefaultModel();
		assertNull("Default model: '" + model + "'", model);
	}

	/**
	 * The shipped configuration switches the model catalog on, and an update downloads it from
	 * models.dev.
	 */
	public void testTheCatalogIsSwitchedOn() throws ConfigurationException {
		LLMProviderService.Config<?> config = (LLMProviderService.Config<?>) ApplicationConfig.getInstance()
			.getServiceConfiguration(LLMProviderService.class);
		assertNotNull("The shipped configuration switches the catalog on.", config.getModelCatalog());
		assertEquals(LLMProviderService.ModelCatalogConfig.DEFAULT_CATALOG_URL,
			config.getModelCatalog().getCatalogUrl());
	}

	@Override
	protected void tearDown() throws Exception {
		TestResources.closeAll();
		super.tearDown();
	}

	private static boolean isSet(String variable) {
		return System.getProperty(variable) != null || System.getenv(variable) != null;
	}

	/**
	 * The API key of the given provider, the only entry of its authentication.
	 */
	private static NamedSecretSource.Config apiKey(LLMProviderConfig.Config provider) {
		List<PolymorphicConfiguration<? extends Authentication>> authentication = provider.getAuthentication();
		assertEquals(provider.getName() + ": " + authentication, 1, authentication.size());
		Object entry = authentication.get(0);
		assertTrue(provider.getName() + ": " + entry, entry instanceof ApiKey.Config);
		Object apiKey = ((ApiKey.Config) entry).getSecret();
		assertTrue(provider.getName() + ": " + apiKey, apiKey instanceof NamedSecretSource.Config);
		return (NamedSecretSource.Config) apiKey;
	}

	private static Map<String, LLMProviderConfig.Config> providers() throws ConfigurationException {
		LLMProviderService.Config<?> config = (LLMProviderService.Config<?>) ApplicationConfig.getInstance()
			.getServiceConfiguration(LLMProviderService.class);
		return config.getProviders();
	}

	/**
	 * Reading the application configuration needs the configuration of the test application; the
	 * provider configurations resolve their types through the {@code TypeIndex}.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(ServiceTestSetup.createSetup(TestShippedProviders.class));
	}

}
