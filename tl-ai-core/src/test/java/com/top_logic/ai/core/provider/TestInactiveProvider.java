/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.credential.EnvironmentSecretSource;
import com.top_logic.basic.credential.HeaderCredentials;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.ai.core.agent.AgentLoop;
import com.top_logic.ai.core.agent.AgentParams;
import com.top_logic.ai.core.agent.AgentResult;
import com.top_logic.ai.core.agent.StopReason;
import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.agent.event.AgentEvent;
import com.top_logic.ai.core.agent.event.AgentEventListener;
import com.top_logic.ai.core.message.Conversation;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.UserMessage;
import com.top_logic.ai.core.provider.ProviderException.Kind;
import com.top_logic.ai.core.provider.ScriptedModel.Reply;
import com.top_logic.ai.core.provider.ScriptedModel.Script;
import com.top_logic.ai.core.provider.anthropic.AnthropicProviderConfig;
import com.top_logic.ai.core.provider.health.FailoverConfig;
import com.top_logic.ai.core.tools.ToolCatalog;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests that a provider whose credentials are not available is inactive: it is never called, a
 * run on its model ends with a {@link Kind#NO_CREDENTIALS} error - not with
 * {@link Kind#AUTHENTICATION}, since no key was rejected - whose message names the secret to
 * provide, and leaves no health mark, a failover chain passes it over, and a key provided later
 * activates it without building anything anew.
 *
 * <p>
 * Every case starts a real {@link LLMProviderService} whose providers are scripted and whose keys
 * are taken from system properties through an {@link EnvironmentSecretSource}, and runs a real
 * {@link AgentLoop} against it, built the way an agent run builds it.
 * </p>
 */
public class TestInactiveProvider extends TestCase {

	private static final String PRIMARY = "primary-model";

	private static final String SECOND = "second-model";

	private static final String THIRD = "third-model";

	/** A model two providers expose. */
	private static final String SHARED = "shared-model";

	/** Prefix of the variables holding the keys; the provider name is appended. */
	private static final String KEY_PREFIX = "test_inactive_provider_key_";

	/**
	 * What each model answers, by model name. Every provider entry is named after the one model it
	 * serves, so the script of a model is the script of its provider.
	 */
	private static final Map<String, Script> SCRIPTS = new LinkedHashMap<>();

	private LLMProviderService _service;

	/** The agent loop executes inside a TopLogic interaction, as in {@code TestModelFailover}. */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(ServiceTestSetup.withThreadContext(new TestSuite(TestInactiveProvider.class)),
				ResourcesModule.Module.INSTANCE));
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		SCRIPTS.clear();
		ScriptedProvider.install(Script.byModel(SCRIPTS));
		clearKeys();
	}

	@Override
	protected void tearDown() throws Exception {
		if (_service != null) {
			_service.shutDown();
			_service = null;
		}
		SCRIPTS.clear();
		clearKeys();
		super.tearDown();
	}

	/** A run on a model whose provider has no key never reaches the provider and names the secret. */
	public void testAnInactiveProviderIsNeverCalled() {
		start(noFailover(), keyed(PRIMARY));

		AgentLoop loop = loop(PRIMARY);
		Recording run = runRefused(loop);

		assertEquals("The failure reaches the listeners like any provider failure.",
			List.of(Kind.NO_CREDENTIALS.name()), run.providerErrors().stream().map(AgentEvent.ProviderError::kind).toList());
		ResKey key = run.providerErrors().get(0).messageKey();
		assertNotNull("The message for the user travels as resource key, translated where it is shown.", key);
		assertEquals(I18NConstants.ERROR_PROVIDER_UNAVAILABLE__MODEL_PROVIDER_SECRET, key.plain());
		Object[] arguments = key.arguments();
		assertEquals(PRIMARY, arguments[0]);
		assertEquals(PRIMARY, arguments[1]);
		assertEquals(ResKey.text(key(PRIMARY)), arguments[2]);
		assertEquals("The result and the log carry the text in the language of the log.", logText(key),
			run.result().errorMessage());
		assertContains(run.result().errorMessage(), key(PRIMARY));
		assertEquals(List.of(), calledModels(PRIMARY));
		assertNull("A provider that was not called says nothing about its model.",
			_service.modelHealth().mark(PRIMARY));
	}

	/** The same loop runs as soon as the key is provided: availability is asked for every run. */
	public void testAKeyProvidedLaterActivatesTheProvider() {
		start(noFailover(), keyed(PRIMARY));
		AgentLoop loop = loop(PRIMARY);
		runRefused(loop);

		provideKey(PRIMARY);
		Recording run = run(loop);

		assertEquals(StopReason.COMPLETE, run.result().stopReason());
		assertEquals(List.of(PRIMARY), calledModels(PRIMARY));
	}

	/**
	 * A model can be served while one of the providers exposing it has its key - asked anew each
	 * time, so a key provided later counts at once.
	 */
	public void testAModelIsServableWhileOneOfItsProvidersHasItsKey() {
		start(noFailover(), keyed(PRIMARY, SHARED), keyed(SECOND, SHARED), keyed(THIRD));

		assertFalse("No provider of the model has its key.", _service.isServable(SHARED));
		assertFalse("No provider exposes this model.", _service.isServable("unknown-model"));

		provideKey(SECOND);
		assertTrue("One of the two providers has its key.", _service.isServable(SHARED));
		assertFalse("The key of another provider serves nothing here.", _service.isServable(THIRD));
	}

	/** A caller building a provider for immediate use is refused while the key is missing. */
	public void testBuildingAnInactiveProviderIsRefused() {
		start(noFailover(), keyed(PRIMARY));

		try {
			_service.buildProvider(ModelRef.parse(PRIMARY));
			fail("An inactive provider must not be handed out for use.");
		} catch (TopLogicException ex) {
			assertEquals(I18NConstants.ERROR_PROVIDER_UNAVAILABLE__MODEL_PROVIDER_SECRET,
				ex.getErrorKey().plain());
		}
		assertNotNull(_service.unavailableReason(ModelRef.parse(PRIMARY)));

		provideKey(PRIMARY);
		assertNotNull(_service.buildProvider(ModelRef.parse(PRIMARY)));
		assertNull(_service.unavailableReason(ModelRef.parse(PRIMARY)));
	}

	/** A configured model whose provider is inactive hands the run to the next model of its chain. */
	public void testFailoverPassesAnInactivePrimaryOver() {
		start(failover(chain(PRIMARY, fallback(SECOND))), keyed(PRIMARY), keyed(SECOND));
		provideKey(SECOND);
		answer(SECOND, "from the fallback");

		Recording run = run(loop(PRIMARY));

		assertEquals(StopReason.COMPLETE, run.result().stopReason());
		assertEquals(List.of(), calledModels(PRIMARY));
		assertEquals(List.of(SECOND), calledModels(SECOND));
		assertEquals(1, run.switches().size());
		assertContains(run.switches().get(0).reason(), "credentials");
		assertNull(_service.modelHealth().mark(PRIMARY));
	}

	/** An inactive fallback is passed over like a marked one, without being called or marked. */
	public void testFailoverPassesAnInactiveFallbackOver() {
		start(failover(chain(PRIMARY, fallback(SECOND), fallback(THIRD))),
			keyed(PRIMARY), keyed(SECOND), keyed(THIRD));
		provideKey(PRIMARY);
		provideKey(THIRD);
		refuse(PRIMARY, Kind.OVERLOADED, "upstream 529");
		answer(THIRD, "from the third");

		Recording run = run(loop(PRIMARY));

		assertEquals(StopReason.COMPLETE, run.result().stopReason());
		assertEquals(List.of(), calledModels(SECOND));
		assertEquals(List.of(THIRD), calledModels(THIRD));
		assertNull(_service.modelHealth().mark(SECOND));
	}

	/**
	 * A chain none of whose providers has a key fails with the message naming the first secret, not
	 * with the list of models that could not serve.
	 */
	public void testAChainWithoutAnyActiveProviderNamesTheSecret() {
		start(failover(chain(PRIMARY, fallback(SECOND))), keyed(PRIMARY), keyed(SECOND));

		Recording run = runRefused(loop(PRIMARY));

		ResKey key = run.providerErrors().get(0).messageKey();
		assertEquals(I18NConstants.ERROR_PROVIDER_UNAVAILABLE__MODEL_PROVIDER_SECRET, key.plain());
		assertEquals(PRIMARY, key.arguments()[0]);
		assertContains(run.result().errorMessage(), key(PRIMARY));
		assertNull(_service.modelHealth().mark(PRIMARY));
		assertNull(_service.modelHealth().mark(SECOND));
	}

	/** The model of a run assigned none is the first one of the first active provider. */
	public void testTheDefaultTargetIsTheFirstActiveProvider() {
		start(noFailover(), keyed(PRIMARY), keyed(SECOND));

		assertNull(_service.defaultTarget());
		ResKey none = _service.noProviderAvailable();
		assertEquals(I18NConstants.ERROR_NO_PROVIDER_AVAILABLE__SECRETS, none.plain());
		assertContains(String.valueOf(none.arguments()[0]), key(PRIMARY));
		assertContains(String.valueOf(none.arguments()[0]), key(SECOND));

		provideKey(SECOND);
		assertEquals(new ModelRef(SECOND, SECOND), _service.defaultTarget());

		provideKey(PRIMARY);
		assertEquals("The configuration order decides, not the order in which keys were provided.",
			new ModelRef(PRIMARY, PRIMARY), _service.defaultTarget());
	}

	/** The empty field of the default model names the model a run would use at the moment. */
	public void testTheEmptyDefaultModelFieldNamesTheDefaultTarget() {
		start(noFailover(), keyed(PRIMARY), keyed(SECOND));
		assertEquals(I18NConstants.FIRST_AVAILABLE_MODEL, ConfiguredModelControlProvider.firstAvailable(_service));

		provideKey(SECOND);

		assertEquals(I18NConstants.FIRST_AVAILABLE_MODEL__MODEL.fill(SECOND + "/" + SECOND),
			ConfiguredModelControlProvider.firstAvailable(_service));
	}

	/** Without any provider there is nothing to name. */
	public void testWithoutProvidersNothingIsConfigured() {
		start(noFailover());

		assertNull(_service.defaultTarget());
		assertEquals(I18NConstants.ERROR_NO_PROVIDER_CONFIGURED, _service.noProviderAvailable());
	}

	/**
	 * A shipped provider follows its key the same way, through the provider configuration and
	 * through the provider it builds - no request is sent.
	 */
	public void testAShippedProviderFollowsItsKey() {
		AnthropicProviderConfig.Config anthropic = TypedConfiguration.newConfigItem(AnthropicProviderConfig.Config.class);
		set(anthropic, PolymorphicConfiguration.IMPLEMENTATION_CLASS_NAME, AnthropicProviderConfig.class);
		anthropic.setName("anthropic");
		set(anthropic, LLMProviderConfig.Config.MODELS, List.of(PRIMARY));
		set(anthropic, LLMProviderConfig.Config.CATALOG_PROVIDER_ID, "");
		set(anthropic, AnthropicProviderConfig.Config.API_KEY, envSecret(key("anthropic")));
		start(noFailover(), anthropic);

		LLMProviderConfig config = _service.getProvider("anthropic");
		LLMProvider provider = _service.routeProvider(ModelRef.parse(PRIMARY));
		assertFalse(config.isAvailable());
		assertFalse(provider.isAvailable());
		assertEquals(ResKey.text(key("anthropic")), config.credentialsReference());

		provideKey("anthropic");
		assertTrue(config.isAvailable());
		assertTrue("The provider built before the key was provided uses it.", provider.isAvailable());
	}

	// ---- Fixture ----

	/**
	 * What one run produced: its result, the switches it reported and the provider
	 * errors it reported.
	 */
	private record Recording(AgentResult result, List<AgentEvent.ModelSwitched> switches,
			List<AgentEvent.ProviderError> providerErrors) {
		// The parts, nothing more.
	}

	/** Runs the given loop, which must end because no provider of its model has credentials. */
	private static Recording runRefused(AgentLoop loop) {
		Recording run = run(loop);
		assertEquals("A run without an active provider ends in an error.", StopReason.ERROR,
			run.result().stopReason());
		assertEquals("A missing key is not a key the provider rejected.", Kind.NO_CREDENTIALS.name(),
			run.result().errorKind());
		return run;
	}

	/** The text of the given key in the language of the log. */
	private static String logText(ResKey key) {
		return ResourcesModule.getInstance().getLogBundle().getString(key);
	}

	private static Recording run(AgentLoop loop) {
		Conversation conversation = new Conversation();
		conversation.add(new UserMessage(UUID.randomUUID().toString(), Instant.now(),
			List.of(new TextContent("do something"))));
		List<AgentEvent.ModelSwitched> switches = new ArrayList<>();
		List<AgentEvent.ProviderError> providerErrors = new ArrayList<>();
		AgentEventListener listener = event -> {
			if (event instanceof AgentEvent.ModelSwitched e) {
				switches.add(e);
			} else if (event instanceof AgentEvent.ProviderError e) {
				providerErrors.add(e);
			}
		};
		AgentResult result = loop.run(conversation, ToolContext.unrestricted(), listener);
		return new Recording(result, switches, providerErrors);
	}

	/** A loop built the way an agent run builds it: routed, but not checked for credentials. */
	private AgentLoop loop(String model) {
		// No retries: what is under test starts where those retries stop.
		AgentParams config = new AgentParams(model, "You are a test assistant.", 4,
			1024, Map.of(), 200_000, 0, 30, null, msg -> true);
		ToolCatalog catalog = new ToolCatalog();
		catalog.freeze();
		return new AgentLoop(config, _service.routeProvider(ModelRef.parse(model)), catalog);
	}

	private static String key(String providerName) {
		return KEY_PREFIX + providerName;
	}

	private static void provideKey(String providerName) {
		System.setProperty(key(providerName), "sk-" + providerName);
	}

	private static void clearKeys() {
		for (String name : List.of(PRIMARY, SECOND, THIRD, "anthropic")) {
			System.clearProperty(key(name));
		}
	}

	/** Lets the given model fail every request with the given error. */
	private static void refuse(String model, Kind kind, String message) {
		SCRIPTS.put(model, (request, turn) -> {
			throw new ProviderException(kind, 0, message);
		});
	}

	/** Lets the given model answer every request with the given text. */
	private static void answer(String model, String text) {
		SCRIPTS.put(model, (request, turn) -> Reply.text(text));
	}

	/** The models of the requests that reached the given model's provider. */
	private static List<String> calledModels(String model) {
		return ScriptedProvider.requests().stream().map(ProviderRequest::model).filter(model::equals).toList();
	}

	private void start(FailoverConfig failover, LLMProviderConfig.Config... providers) {
		@SuppressWarnings("unchecked")
		LLMProviderService.Config<LLMProviderService> config =
			(LLMProviderService.Config<LLMProviderService>) TypedConfiguration.newConfigItem(
				LLMProviderService.Config.class);
		for (LLMProviderConfig.Config provider : providers) {
			config.getProviders().put(provider.getName(), provider);
		}
		set(config, LLMProviderService.Config.FAILOVER, failover);
		// No model catalog: these cases are about routing.
		set(config, LLMProviderService.Config.MODEL_CATALOG, null);

		LLMProviderService service =
			new LLMProviderService(new DefaultInstantiationContext(TestInactiveProvider.class), config);
		service.startUp();
		_service = service;
	}

	private static FailoverConfig noFailover() {
		return TypedConfiguration.newConfigItem(FailoverConfig.class);
	}

	private static FailoverConfig failover(FailoverConfig.Chain... chains) {
		FailoverConfig result = noFailover();
		for (FailoverConfig.Chain chain : chains) {
			result.getChains().put(chain.getName(), chain);
		}
		return result;
	}

	private static FailoverConfig.Chain chain(String model, FailoverConfig.Target... fallbacks) {
		FailoverConfig.Chain result = TypedConfiguration.newConfigItem(FailoverConfig.Chain.class);
		result.setName(model);
		result.getFallbacks().addAll(List.of(fallbacks));
		return result;
	}

	private static FailoverConfig.Target fallback(String model) {
		FailoverConfig.Target result = TypedConfiguration.newConfigItem(FailoverConfig.Target.class);
		set(result, FailoverConfig.Target.MODEL, ModelRef.parse(model));
		return result;
	}

	private static EnvironmentSecretSource.Config envSecret(String variable) {
		EnvironmentSecretSource.Config result = TypedConfiguration.newConfigItem(EnvironmentSecretSource.Config.class);
		result.setName(variable);
		return result;
	}

	/**
	 * A {@link ScriptedProvider} entry answering from {@link #SCRIPTS}, with its key taken from the
	 * variable {@link #key(String)} of its name. Named after the model it serves.
	 */
	private static LLMProviderConfig.Config keyed(String model) {
		return keyed(model, model);
	}

	/** A provider of the given name exposing the given model, keyed by its own variable. */
	private static LLMProviderConfig.Config keyed(String providerName, String model) {
		ScriptedProvider.Config result =
			TypedConfiguration.newConfigItem(ScriptedProvider.Config.class);
		set(result, PolymorphicConfiguration.IMPLEMENTATION_CLASS_NAME, ScriptedProvider.class);
		result.setName(providerName);
		set(result, LLMProviderConfig.Config.MODELS, List.of(model));
		set(result, LLMProviderConfig.Config.CATALOG_PROVIDER_ID, "scripted");
		result.setCredentials(HeaderCredentials.config("x-api-key", null, envSecret(key(providerName))));
		answer(model, "ok");
		return result;
	}

	private static void set(ConfigurationItem item, String property, Object value) {
		item.update(item.descriptor().getProperty(property), value);
	}

	private static void assertContains(String message, String expected) {
		assertTrue("Expected '" + expected + "' in: " + message, message != null && message.contains(expected));
	}
}
