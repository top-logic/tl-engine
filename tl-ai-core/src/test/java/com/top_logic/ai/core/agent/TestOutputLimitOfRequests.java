/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.credential.FixedSecretSource;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.agent.event.AgentEvent;
import com.top_logic.ai.core.agent.event.AgentEventListener;
import com.top_logic.ai.core.message.Conversation;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.UserMessage;
import com.top_logic.ai.core.provider.LLMProviderConfig;
import com.top_logic.ai.core.provider.LLMProviderService;
import com.top_logic.ai.core.provider.LLMProviderService.ModelCatalogConfig;
import com.top_logic.ai.core.provider.LLMProviderServiceFixture;
import com.top_logic.ai.core.provider.OutputLimit;
import com.top_logic.ai.core.provider.ProviderRequest;
import com.top_logic.ai.core.provider.ScriptedModel;
import com.top_logic.ai.core.provider.ScriptedModel.Reply;
import com.top_logic.ai.core.provider.ScriptedModel.Script;
import com.top_logic.ai.core.provider.anthropic.AnthropicProviderConfig;
import com.top_logic.ai.core.provider.catalog.ModelCatalogEntry;
import com.top_logic.ai.core.tools.ToolCatalog;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;

/**
 * Tests which output limit the {@link AgentLoop} asks a model for: the explicit one, the one of the
 * model catalog, or none for a model whose limit is not known - and for a protocol that requires a
 * limit the room the context window leaves.
 */
public class TestOutputLimitOfRequests extends TestCase {

	/** A model of the bundled catalog. */
	private static final String KNOWN = "claude-haiku-4-5";

	/** A model neither the catalog nor an override describes. */
	private static final String UNKNOWN = "my-local-model";

	/** A model whose override sets the output limit {@link #OVERRIDE_MAX_OUTPUT}. */
	private static final String WITH_MAX_OUTPUT = "override-with-output";

	/** A model whose override sets no output limit. */
	private static final String WITHOUT_MAX_OUTPUT = "override-without-output";

	private static final int OVERRIDE_MAX_OUTPUT = 3000;

	private static final int CONTEXT_WINDOW = 50_000;

	private LLMProviderService _service;

	/**
	 * Instantiating a provider configuration resolves its implementation class through the
	 * {@code TypeIndex}, which needs the module system.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.withThreadContext(new TestSuite(TestOutputLimitOfRequests.class)));
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		@SuppressWarnings("unchecked")
		LLMProviderService.Config<LLMProviderService> config =
			(LLMProviderService.Config<LLMProviderService>) TypedConfiguration.newConfigItem(
				LLMProviderService.Config.class);

		AnthropicProviderConfig.Config provider =
			TypedConfiguration.newConfigItem(AnthropicProviderConfig.Config.class);
		set(provider, PolymorphicConfiguration.IMPLEMENTATION_CLASS_NAME, AnthropicProviderConfig.class);
		provider.setName("anthropic");
		set(provider, LLMProviderConfig.Config.MODELS, List.of(KNOWN));
		set(provider, AnthropicProviderConfig.Config.API_KEY, FixedSecretSource.config("test"));
		config.getProviders().put(provider.getName(), provider);

		ModelCatalogConfig catalog = TypedConfiguration.newConfigItem(ModelCatalogConfig.class);
		set(catalog, ModelCatalogConfig.FETCH_REMOTE_CATALOG, Boolean.FALSE);
		catalog.getModelOverrides().put(WITH_MAX_OUTPUT,
			override(WITH_MAX_OUTPUT, Integer.valueOf(OVERRIDE_MAX_OUTPUT)));
		catalog.getModelOverrides().put(WITHOUT_MAX_OUTPUT, override(WITHOUT_MAX_OUTPUT, null));
		set(config, LLMProviderService.Config.MODEL_CATALOG, catalog);

		_service = LLMProviderServiceFixture.start(
			new DefaultInstantiationContext(TestOutputLimitOfRequests.class), config);
	}

	@Override
	protected void tearDown() throws Exception {
		LLMProviderServiceFixture.stop(_service);
		_service = null;
		super.tearDown();
	}

	/** A model whose limit is not known, asked without an explicit limit, gets a request without limit. */
	public void testUnknownModelWithoutExplicitLimit() {
		assertEquals(OutputLimit.NONE, sentLimit(UNKNOWN, OutputLimit.NONE, false));
	}

	/** An explicit limit is sent to a model whose limit is not known. */
	public void testUnknownModelWithExplicitLimit() {
		assertEquals(5000, sentLimit(UNKNOWN, 5000, false));
	}

	/** A model of the catalog gets its output limit. */
	public void testKnownModel() {
		int catalogLimit = _service.getModel(KNOWN).limits().maxOutput();
		assertTrue("The catalog must know the output limit of " + KNOWN + ".", catalogLimit > 0);

		assertEquals(catalogLimit, sentLimit(KNOWN, OutputLimit.NONE, false));
		assertEquals("A lower explicit limit wins.", 500, sentLimit(KNOWN, 500, false));
		assertEquals("A higher explicit limit is cut to the one of the model.", catalogLimit,
			sentLimit(KNOWN, catalogLimit + 1000, false));
	}

	/** The output limit of an override is the limit of its model; an override without one sets none. */
	public void testOverride() {
		assertEquals(OVERRIDE_MAX_OUTPUT, sentLimit(WITH_MAX_OUTPUT, OutputLimit.NONE, false));
		assertEquals(OutputLimit.NONE, sentLimit(WITHOUT_MAX_OUTPUT, OutputLimit.NONE, false));
	}

	/**
	 * A protocol that requires a limit gets for a model whose limit is not known the room the context
	 * window leaves beside the estimated input; an explicit or known limit stays as it is.
	 */
	public void testProtocolRequiringALimit() {
		List<AgentEvent.ContextComposition> compositions = new ArrayList<>();
		int sent = sentLimit(UNKNOWN, OutputLimit.NONE, true, compositions);

		assertEquals(1, compositions.size());
		AgentEvent.ContextComposition composition = compositions.get(0);
		int input = composition.systemPromptTokens() + composition.toolDefinitionTokens()
			+ composition.messageTokens();
		assertTrue("The request has an input.", input > 0);
		assertEquals(CONTEXT_WINDOW - input, sent);

		assertEquals(5000, sentLimit(UNKNOWN, 5000, true));
		assertEquals(OVERRIDE_MAX_OUTPUT, sentLimit(WITH_MAX_OUTPUT, OutputLimit.NONE, true));
	}

	/** The room left for the answer is never less than {@link OutputLimit#MIN_ROOM}. */
	public void testLeastRoom() {
		assertEquals(OutputLimit.MIN_ROOM, OutputLimit.room(2000, 1990));
		assertEquals(OutputLimit.MIN_ROOM, OutputLimit.room(2000, 5000));
		assertEquals(10_000, OutputLimit.room(12_000, 2000));
	}

	private int sentLimit(String model, int explicit, boolean requiresLimit) {
		return sentLimit(model, explicit, requiresLimit, new ArrayList<>());
	}

	/**
	 * Runs one turn on the given model and returns the output limit of its request.
	 */
	private int sentLimit(String model, int explicit, boolean requiresLimit,
			List<AgentEvent.ContextComposition> compositions) {
		ScriptedModel provider = new ScriptedModel(Script.of(Reply.text("Done."))) {
			@Override
			public boolean requiresOutputLimit(String requested) {
				return requiresLimit;
			}
		};
		AgentParams params = new AgentParams(model, "You are a test assistant.", 1, explicit, Map.of(),
			CONTEXT_WINDOW, msg -> true);
		ToolCatalog tools = new ToolCatalog();
		tools.freeze();

		Conversation conversation = new Conversation();
		conversation.add(new UserMessage("u1", Instant.now(), List.of(new TextContent("Hello"))));
		new AgentLoop(params, provider, tools).run(conversation, (AgentEventListener) event -> {
			if (event instanceof AgentEvent.ContextComposition composition) {
				compositions.add(composition);
			}
		});

		List<ProviderRequest> requests = provider.requests();
		assertEquals(1, requests.size());
		return requests.get(0).maxOutputTokens();
	}

	private static ModelCatalogEntry.OverrideConfig override(String name, Integer maxOutput) {
		ModelCatalogEntry.OverrideConfig override =
			TypedConfiguration.newConfigItem(ModelCatalogEntry.OverrideConfig.class);
		set(override, ModelCatalogEntry.OverrideConfig.NAME_ATTRIBUTE, name);
		if (maxOutput != null) {
			set(override, ModelCatalogEntry.OverrideConfig.MAX_OUTPUT, maxOutput);
		}
		return override;
	}

	private static void set(ConfigurationItem item, String property, Object value) {
		item.update(item.descriptor().getProperty(property), value);
	}
}
