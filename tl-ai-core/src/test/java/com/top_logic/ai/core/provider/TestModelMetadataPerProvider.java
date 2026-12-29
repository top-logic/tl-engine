/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.credential.FixedSecretSource;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.agent.AgentFactory;
import com.top_logic.ai.core.agent.AgentLoop;
import com.top_logic.ai.core.agent.AgentParams;
import com.top_logic.ai.core.agent.event.AgentEventListener;
import com.top_logic.ai.core.cost.Money;
import com.top_logic.ai.core.cost.RunCosts;
import com.top_logic.ai.core.message.Conversation;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.ai.core.message.UserMessage;
import com.top_logic.ai.core.provider.LLMProviderService.ModelCatalogConfig;
import com.top_logic.ai.core.provider.ScriptedModel.Reply;
import com.top_logic.ai.core.provider.ScriptedModel.Script;
import com.top_logic.ai.core.provider.anthropic.AnthropicProviderConfig;
import com.top_logic.ai.core.provider.catalog.ModelCatalogEntry.OverrideConfig;
import com.top_logic.ai.core.provider.catalog.ModelInfo;
import com.top_logic.ai.core.provider.catalog.ModelInfo.ReasoningOptions;
import com.top_logic.ai.core.provider.catalog.ResolvedModel;
import com.top_logic.ai.core.tools.ToolCatalog;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.credential.ApiKey;

/**
 * Tests that the metadata of a model is that of the provider serving it, when several providers serve
 * a model of the same name with different limits, prices and reasoning options.
 */
public class TestModelMetadataPerProvider extends TestCase {

	/** A model the bundled catalog lists for both {@link #SWITCH} and {@link #LEVELS}. */
	private static final String MODEL = "qwen/qwen4-35b-a3b";

	/** A provider that offers a switch for the reasoning of {@link #MODEL}, free of charge. */
	private static final String SWITCH = "nvidia";

	/** A provider that offers levels for the reasoning of {@link #MODEL}, with a price. */
	private static final String LEVELS = "openrouter";

	/** A provider the catalog does not list. */
	private static final String GATEWAY = "gateway";

	private static final int SWITCH_MAX_OUTPUT = 1048576;

	private static final int LEVELS_MAX_OUTPUT = 65536;

	private LLMProviderService _service;

	/**
	 * Instantiating a provider configuration needs the module system.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.withThreadContext(new TestSuite(TestModelMetadataPerProvider.class)));
	}

	@Override
	protected void tearDown() throws Exception {
		if (_service != null) {
			LLMProviderServiceFixture.stop(_service);
			_service = null;
		}
		super.tearDown();
	}

	/** Options, limits and prices are those of the provider the reference names. */
	public void testMetadataOfTheNamedProvider() {
		start(null, SWITCH, LEVELS);

		ModelInfo atSwitch = _service.getModel(at(SWITCH));
		assertEquals(new ReasoningOptions(List.of(), true, null), atSwitch.capabilities().reasoningOptions());
		assertEquals(SWITCH_MAX_OUTPUT, atSwitch.limits().maxOutput());
		assertEquals(0.0, atSwitch.cost().input());

		ModelInfo atLevels = _service.getModel(at(LEVELS));
		assertEquals(new ReasoningOptions(List.of("none", "low", "high", "xhigh"), false, null),
			atLevels.capabilities().reasoningOptions());
		assertEquals(LEVELS_MAX_OUTPUT, atLevels.limits().maxOutput());
		assertEquals(0.02, atLevels.cost().input());

		assertEquals(atLevels, AgentFactory.modelInfo(at(LEVELS)));
	}

	/** A reference that names no provider has no metadata while several providers serve the model. */
	public void testAmbiguousReference() {
		start(null, SWITCH, LEVELS);

		assertNull(_service.getModel(new ModelRef(null, MODEL)));
		assertNull(_service.getModel((ModelRef) null));
		assertNull(_service.getModel(new ModelRef(SWITCH, "no-such-model")));
	}

	/** The name of a model alone answers the entry of the first configured provider that has one. */
	public void testNameAloneFollowsTheConfigurationOrder() {
		start(null, GATEWAY, SWITCH, LEVELS);
		assertEquals(SWITCH_MAX_OUTPUT, _service.getModel(MODEL).limits().maxOutput());
		LLMProviderServiceFixture.stop(_service);

		start(null, GATEWAY, LEVELS, SWITCH);
		assertEquals(LEVELS_MAX_OUTPUT, _service.getModel(MODEL).limits().maxOutput());
	}

	/** What another provider offers says nothing about a provider the catalog does not list. */
	public void testProviderWithoutCatalogEntries() {
		start(null, GATEWAY, LEVELS);

		assertNull(_service.getModel(at(GATEWAY)));
		assertNotNull(_service.getModel(at(LEVELS)));
	}

	/** An override applies at every provider, on top of the entry of that provider. */
	public void testOverrideAppliesToEachProvider() {
		OverrideConfig override = override();
		set(override, OverrideConfig.CONTEXT_WINDOW, Integer.valueOf(50_000));
		start(override, SWITCH, LEVELS, GATEWAY);

		for (String provider : List.of(SWITCH, LEVELS, GATEWAY)) {
			ResolvedModel entry = _service.getCatalogEntry(at(provider));
			assertEquals(provider, ResolvedModel.Origin.OVERRIDE, entry.origin());
			assertEquals(provider, 50_000, entry.info().limits().contextWindow());
		}
		assertEquals(SWITCH_MAX_OUTPUT, _service.getModel(at(SWITCH)).limits().maxOutput());
		assertEquals(LEVELS_MAX_OUTPUT, _service.getModel(at(LEVELS)).limits().maxOutput());
		assertTrue(_service.getModel(at(SWITCH)).capabilities().reasoningOptions().toggle());
		assertFalse(_service.getModel(at(LEVELS)).capabilities().reasoningOptions().toggle());
		assertEquals(OutputLimit.NONE, _service.getModel(at(GATEWAY)).limits().maxOutput());
		assertNull(_service.getModel(at(GATEWAY)).capabilities().reasoningOptions());
	}

	/** A request is charged at the price of the provider that answered it. */
	public void testPriceOfTheNamedProvider() {
		start(null, SWITCH, LEVELS);
		TokenUsage usage = new TokenUsage(1_000_000, 0, 0, 0, 0);

		assertEquals(new Money(0.02, Money.USD), RunCosts.costOf(at(LEVELS), usage));
		assertEquals(RunCosts.zero(), RunCosts.costOf(at(SWITCH), usage));
	}

	/** A run asks for the output limit its provider has for the model. */
	public void testOutputLimitOfARun() {
		start(null, SWITCH, LEVELS);

		assertEquals(SWITCH_MAX_OUTPUT, sentLimit(SWITCH));
		assertEquals(LEVELS_MAX_OUTPUT, sentLimit(LEVELS));
	}

	/** Runs one turn on {@link #MODEL} at the given provider and returns the limit of its request. */
	private static int sentLimit(String provider) {
		ScriptedModel model = new ScriptedModel(Script.of(Reply.text("Done.")));
		AgentParams params =
			new AgentParams(MODEL, "You are a test assistant.", 1, OutputLimit.NONE, Map.of()).withProvider(provider);
		ToolCatalog tools = new ToolCatalog();
		tools.freeze();
		Conversation conversation = new Conversation();
		conversation.add(new UserMessage("u1", Instant.now(), List.of(new TextContent("Hello"))));
		new AgentLoop(params, model, tools).run(conversation, (AgentEventListener) event -> {
			// Only the request is of interest.
		});
		assertEquals(1, model.requests().size());
		return model.requests().get(0).maxOutputTokens();
	}

	private static ModelRef at(String provider) {
		return new ModelRef(provider, MODEL);
	}

	/** Starts a service whose given providers all serve {@link #MODEL}. */
	private void start(OverrideConfig override, String... providers) {
		@SuppressWarnings("unchecked")
		LLMProviderService.Config<LLMProviderService> config =
			(LLMProviderService.Config<LLMProviderService>) TypedConfiguration.newConfigItem(
				LLMProviderService.Config.class);
		for (String name : providers) {
			AnthropicProviderConfig.Config provider =
				TypedConfiguration.newConfigItem(AnthropicProviderConfig.Config.class);
			set(provider, PolymorphicConfiguration.IMPLEMENTATION_CLASS_NAME, AnthropicProviderConfig.class);
			provider.setName(name);
			set(provider, LLMProviderConfig.Config.CATALOG_PROVIDER_ID, GATEWAY.equals(name) ? "" : name);
			set(provider, LLMProviderConfig.Config.MODELS, List.of(MODEL));
			provider.getAuthentication().add(ApiKey.config(FixedSecretSource.config("test")));
			config.getProviders().put(name, provider);
		}
		ModelCatalogConfig catalog = TypedConfiguration.newConfigItem(ModelCatalogConfig.class);
		if (override != null) {
			catalog.getModelOverrides().put(override.getName(), override);
		}
		set(config, LLMProviderService.Config.MODEL_CATALOG, catalog);
		_service = LLMProviderServiceFixture.start(
			new DefaultInstantiationContext(TestModelMetadataPerProvider.class), config);
	}

	private static OverrideConfig override() {
		OverrideConfig result = TypedConfiguration.newConfigItem(OverrideConfig.class);
		set(result, OverrideConfig.NAME_ATTRIBUTE, MODEL);
		return result;
	}

	private static void set(ConfigurationItem item, String property, Object value) {
		item.update(item.descriptor().getProperty(property), value);
	}
}
