/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

import java.util.List;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.credential.FixedSecretSource;

import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Ref;
import com.top_logic.basic.credential.ApiKey;
import com.top_logic.basic.func.GenericFunction;
import com.top_logic.layout.form.model.FieldMode;
import com.top_logic.layout.form.values.edit.annotation.DynamicMode;
import com.top_logic.ai.core.agent.AgentRuntimeFixture;
import com.top_logic.ai.core.agent.AgentRuntimeService;
import com.top_logic.ai.core.agent.AgentRuntimeService.AgentOverride;
import com.top_logic.ai.core.provider.LLMProviderService.ModelCatalogConfig;
import com.top_logic.ai.core.provider.anthropic.AnthropicProviderConfig;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests that a model exposed by two providers stays routable, through a {@link ModelRef} that names
 * the provider (issue #105).
 *
 * <p>
 * Every case here starts the real {@link LLMProviderService} and {@link AgentRuntimeService} on a
 * hand-built configuration and asks the two questions the {@code AgentFactory} asks -
 * {@link AgentRuntimeService#resolveModelAssignment(String)} followed by
 * {@link LLMProviderService#buildProvider(ModelRef)} - because the defect this fixes was
 * invisible in the resolution result and showed only in which provider instance came back. The two providers
 * therefore differ in their endpoint, which is the one thing an
 * {@link AbstractStreamingProvider} makes visible.
 * </p>
 */
public class TestProviderRouting extends TestCase {

	private static final String MODEL = "claude-sonnet-5-5";

	private static final String OTHER_MODEL = "claude-haiku-4-5-20251001";

	private static final String A1_URL = "https://a1.example.com";

	private static final String A2_URL = "https://a2.example.com";

	/**
	 * A catalog URL no {@code HttpClient} will follow, so that a start that does want a catalog
	 * falls back to the bundled snapshot instead of reaching models.dev.
	 */
	private static final String NO_CATALOG_URL = "urn:test:no-catalog";

	private LLMProviderService _service;

	private AgentRuntimeService _runtime;

	/**
	 * Instantiating a provider configuration resolves its implementation class through the
	 * {@code TypeIndex}, which needs the module system.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(new TestSuite(TestProviderRouting.class));
	}

	@Override
	protected void tearDown() throws Exception {
		if (_runtime != null) {
			AgentRuntimeFixture.stop(_runtime);
			_runtime = null;
		}
		if (_service != null) {
			_service.shutDown();
			_service = null;
		}
		super.tearDown();
	}

	/**
	 * The defect itself: the second provider exposing the model is no longer dropped.
	 */
	public void testBothProvidersSurviveStartUp() {
		start("a1/" + MODEL, overrides(), provider("a1", A1_URL, MODEL), provider("a2", A2_URL, MODEL));

		assertEquals(List.of("a1", "a2"), _service.getProvidersOf(MODEL));
	}

	/**
	 * An agent's provider decides which of the two instances serves it - the point of the ticket.
	 */
	public void testAgentOverrideSelectsTheProviderInstance() {
		start("a1/" + MODEL, overrides(override("analyst", "a2/" + MODEL), override("writer", "a1/" + MODEL)),
			provider("a1", A1_URL, MODEL), provider("a2", A2_URL, MODEL));

		assertEquals(new ModelRef("a2", MODEL), _runtime.resolveModelAssignment("analyst").model());
		assertEquals(A2_URL, endpointFor("analyst"));
		assertEquals(A1_URL, endpointFor("writer"));
	}

	/**
	 * An agent that names no model of its own runs the default model through the provider the
	 * default model names.
	 */
	public void testDefaultProviderServesInheritingAgents() {
		start("a2/" + MODEL, overrides(override("analyst", null)),
			provider("a1", A1_URL, MODEL), provider("a2", A2_URL, MODEL));

		assertEquals(A2_URL, endpointFor("analyst"));
		assertEquals("An agent without an override inherits the default pair as well.",
			A2_URL, endpointFor("unlisted"));
	}

	/**
	 * The overwhelmingly common case: one provider, and no provider named anywhere.
	 */
	public void testSingleProviderNeedsNoQualification() {
		start(MODEL, overrides(override("analyst", MODEL)), provider("a1", A1_URL, MODEL));

		assertEquals(List.of("a1"), _service.getProvidersOf(MODEL));
		assertEquals(new ModelRef(null, MODEL), _runtime.getDefaultModel());
		assertEquals("The only provider serves the abbreviation.", new ModelRef("a1", MODEL),
			_runtime.resolveModelAssignment("analyst").model());
		assertEquals(MODEL, _runtime.resolveModel("analyst"));
		assertEquals(A1_URL, endpointFor("analyst"));
		assertEquals(A1_URL, endpointFor("unlisted"));
		assertEquals("anthropic", _service.getProviderId(MODEL));
	}

	/**
	 * A blank model reference is no reference: the agent runs the first model of the first provider.
	 */
	public void testBlankModelIsNoReference() {
		start("", overrides(override("analyst", "  ")), provider("a1", A1_URL, MODEL));

		assertNull(_runtime.getDefaultModel());
		assertNull(_runtime.getAgentOverride("analyst").getModel());
		assertEquals(new ModelRef("a1", MODEL), _runtime.resolveModelAssignment("analyst").model());
		assertEquals(A1_URL, endpointFor("analyst"));
	}

	/**
	 * An unqualified reference to a model two providers expose refuses the start: there is no
	 * answer to give, and answering by configuration order is the defect this fixes.
	 */
	public void testAmbiguousDefaultModelRefusesStartUp() {
		String message = refuseStart(MODEL, overrides(override("analyst", "a1/" + MODEL)),
			provider("a1", A1_URL, MODEL), provider("a2", A2_URL, MODEL));

		assertContains(message, "The default model");
		assertContains(message, "a1/" + MODEL + ", a2/" + MODEL);
		assertFalse("The agent that does name a provider is not a problem: " + message,
			message.contains("analyst"));
	}

	/** The same for an agent override rather than for the default model. */
	public void testAmbiguousAgentOverrideRefusesStartUp() {
		String message = refuseStart("a1/" + MODEL, overrides(override("analyst", MODEL)),
			provider("a1", A1_URL, MODEL), provider("a2", A2_URL, MODEL));

		assertContains(message, "analyst");
		assertContains(message, "a1/" + MODEL + ", a2/" + MODEL);
	}

	/**
	 * A provider name nobody configured is part of the model name, which no provider offers: the
	 * start is refused, naming agent, the whole reference and the references that would work.
	 */
	public void testUnknownProviderRefusesStartUp() {
		String message = refuseStart(MODEL, overrides(override("analyst", "a3/" + MODEL)),
			provider("a1", A1_URL, MODEL));

		assertContains(message, "Agent 'analyst'");
		assertContains(message, "a3/" + MODEL);
		assertContains(message, "a1/" + MODEL);
	}

	/** A provider that exists but does not expose the model refuses the start as well. */
	public void testProviderWithoutTheModelRefusesStartUp() {
		String message = refuseStart(MODEL, overrides(override("analyst", "a2/" + MODEL)),
			provider("a1", A1_URL, MODEL), provider("a2", A2_URL, OTHER_MODEL));

		assertContains(message, "Agent 'analyst'");
		assertContains(message, "a2");
		assertContains(message, "a1/" + MODEL);
	}

	/**
	 * Two instances of one vendor still answer the catalog question: they agree on their catalog
	 * provider ID even where the instance is ambiguous, so model metadata and the
	 * provider-specific fields of the editor keep working.
	 */
	public void testCatalogProviderIdSurvivesTwoInstancesOfOneVendor() {
		start("a1/" + MODEL, overrides(), provider("a1", A1_URL, MODEL), provider("a2", A2_URL, MODEL));

		assertEquals("anthropic", _service.getProviderId(MODEL));
		assertEquals("anthropic", _service.getProviderId(new ModelRef("a2", MODEL)));
		assertNull("A provider that is not configured has no ID to give for the model.",
			_service.getProviderId(new ModelRef("nobody", MODEL)));
	}

	/** An unqualified lookup at runtime says what is ambiguous rather than guessing. */
	public void testUnqualifiedRuntimeLookupOfAnAmbiguousModelFails() {
		start("a1/" + MODEL, overrides(), provider("a1", A1_URL, MODEL), provider("a2", A2_URL, MODEL));

		try {
			_service.buildProvider(ModelRef.parse(MODEL));
			fail("Expected the ambiguity to be reported.");
		} catch (TopLogicException ex) {
			assertEquals(I18NConstants.ERROR_MODEL_REF_AMBIGUOUS__MODEL_REFS.fill(MODEL,
				"a1/" + MODEL + ", a2/" + MODEL), ex.getErrorKey());
		}
	}

	/**
	 * An agent with neither an override nor a default model runs on the first model of the first
	 * available provider, qualified by that provider.
	 */
	public void testAgentWithoutAnyModelRunsOnTheFirstProvider() {
		start(null, overrides(), provider("a1", A1_URL, MODEL, OTHER_MODEL), provider("a2", A2_URL, MODEL));

		AgentModelAssignment assignment = _runtime.resolveModelAssignment("analyst");
		assertEquals("Qualified, since another provider exposes the same model.", new ModelRef("a1", MODEL),
			assignment.model());
	}

	/**
	 * A default model or an agent's model that no provider exposes refuses the start of the agent
	 * runtime: a model named in the configuration that cannot be reached is found at start, not by the
	 * first user of that agent.
	 */
	public void testAModelNoProviderExposesRefusesStartUp() {
		String message = refuseStart(OTHER_MODEL, overrides(override("analyst", "no-such-model")),
			provider("a1", A1_URL, MODEL));

		assertContains(message, "The default model");
		assertContains(message, OTHER_MODEL);
		assertContains(message, "Agent 'analyst'");
		assertContains(message, "no-such-model");
		assertContains(message, "a1/" + MODEL);
	}

	/** A model no configuration names is an error of the run that asks for it. */
	public void testUnknownModelIsARuntimeError() {
		start(MODEL, overrides(), provider("a1", A1_URL, MODEL));

		try {
			_service.buildProvider(ModelRef.parse("no-such-model"));
			fail("Expected the unknown model to be reported.");
		} catch (TopLogicException ex) {
			assertEquals(I18NConstants.ERROR_MODEL_REF_UNKNOWN__MODEL_REFS.fill("no-such-model", "a1/" + MODEL),
				ex.getErrorKey());
		}
	}

	/**
	 * The model metadata of a model two providers expose no longer depends on which of them the
	 * index happened to keep.
	 *
	 * <p>
	 * The gateway is listed first and has no remote catalog of its own, so under the dropped
	 * mapping the model was requested under no catalog provider at all and the editor showed a
	 * model without limits or capabilities.
	 * </p>
	 */
	public void testCatalogMetadataReachesAModelTwoProvidersExpose() {
		LLMProviderService.Config<?> config =
			serviceConfig(gateway("gateway", A1_URL, MODEL),
				provider("anthropic", A2_URL, MODEL));
		ModelCatalogConfig catalog = TypedConfiguration.newConfigItem(ModelCatalogConfig.class);
		set(catalog, ModelCatalogConfig.CATALOG_URL, NO_CATALOG_URL);
		set(config, LLMProviderService.Config.MODEL_CATALOG, catalog);
		start(config);

		assertNotNull("The model of the second provider must still reach the catalog.",
			_service.getModel(MODEL));
	}

	/**
	 * The provider-specific fields of the editor follow the provider the override names.
	 *
	 * <p>
	 * The Anthropic-only fields must stay visible for the Anthropic entry and disappear for the
	 * gateway that has no catalog provider of its own - which is only possible now that the mode
	 * function is told the provider along with the model.
	 * </p>
	 */
	public void testProviderSpecificFieldsFollowTheNamedProvider() {
		start("anthropic/" + MODEL, overrides(), gateway("gateway", A1_URL, MODEL),
			provider("anthropic", A2_URL, MODEL));

		ProviderFieldMode.AnthropicFieldMode mode = new ProviderFieldMode.AnthropicFieldMode();
		assertEquals(FieldMode.ACTIVE, mode.invoke(new ModelRef("anthropic", MODEL)));
		assertEquals(FieldMode.INVISIBLE, mode.invoke(new ModelRef("gateway", MODEL)));
		assertEquals("An ambiguous abbreviation leaves the question unanswered.",
			FieldMode.INVISIBLE, mode.invoke(ModelRef.parse(MODEL)));
	}

	/**
	 * Every dynamic-mode annotation of an agent override passes as many arguments as its function
	 * takes, and every argument names a property that exists.
	 *
	 * <p>
	 * The wiring the editor resolves only when the administration page opens, checked here where a
	 * mismatch is a test failure rather than a page that cannot be displayed.
	 * </p>
	 */
	public void testDynamicModeArgumentsMatchTheirFunctions() throws Exception {
		ConfigurationDescriptor descriptor = TypedConfiguration.getConfigurationDescriptor(AgentOverride.class);
		int checked = 0;
		for (PropertyDescriptor property : descriptor.getProperties()) {
			DynamicMode annotation = property.getAnnotation(DynamicMode.class);
			if (annotation == null) {
				continue;
			}
			checked++;
			GenericFunction<?> function = annotation.fun().getDeclaredConstructor().newInstance();
			assertEquals(property.getPropertyName() + " passes the wrong number of arguments.",
				annotation.args().length, function.getArgumentCount());
			for (Ref ref : annotation.args()) {
				for (String step : ref.value()) {
					assertNotNull(property.getPropertyName() + " refers to the unknown property '" + step + "'.",
						descriptor.getProperty(step));
				}
			}
		}
		assertEquals("All four provider-specific fields must be covered.", 4, checked);
	}

	// ---- Fixture ----

	/**
	 * The endpoint of the provider instance the given agent's assignment routes to - the two lines
	 * {@code AgentFactory} runs before every agent loop.
	 */
	private String endpointFor(String agentName) {
		AgentModelAssignment assignment = _runtime.resolveModelAssignment(agentName);
		LLMProvider provider = _service.buildProvider(assignment.model());
		return ((AbstractStreamingProvider) provider)._baseUrl;
	}

	/**
	 * Starts the service without a model catalog: routing is what these cases are about, and a
	 * catalog would send the start looking for model metadata.
	 */
	private void start(String defaultModel, List<AgentOverride> overrides,
			LLMProviderConfig.Config... providers) {
		start(serviceConfig(providers));
		AgentRuntimeService.Config<?> runtime = TypedConfiguration.newConfigItem(AgentRuntimeService.Config.class);
		set(runtime, AgentRuntimeService.Config.DEFAULT_MODEL, ModelRef.parse(defaultModel));
		for (AgentOverride override : overrides) {
			runtime.getAgentOverrides().put(override.getName(), override);
		}
		_runtime = AgentRuntimeFixture.start(context(), runtime);
	}

	private void start(LLMProviderService.Config<?> config) {
		LLMProviderService service = new LLMProviderService(context(), config);
		service.startUp();
		_service = service;
	}

	private String refuseStart(String defaultModel, List<AgentOverride> overrides,
			LLMProviderConfig.Config... providers) {
		try {
			start(defaultModel, overrides, providers);
			fail("Expected the unroutable configuration to refuse the start.");
			return null;
		} catch (ConfigurationError ex) {
			return ex.getMessage();
		}
	}

	private static LLMProviderService.Config<?> serviceConfig(LLMProviderConfig.Config... providers) {
		@SuppressWarnings("unchecked")
		LLMProviderService.Config<LLMProviderService> result =
			(LLMProviderService.Config<LLMProviderService>) TypedConfiguration.newConfigItem(
				LLMProviderService.Config.class);
		for (LLMProviderConfig.Config provider : providers) {
			result.getProviders().put(provider.getName(), provider);
		}
		return result;
	}

	private static List<AgentOverride> overrides(AgentOverride... entries) {
		return List.of(entries);
	}

	private static AgentOverride override(String agentName, String model) {
		AgentOverride result = TypedConfiguration.newConfigItem(AgentOverride.class);
		result.setName(agentName);
		set(result, AgentOverride.MODEL, ModelRef.parse(model));
		return result;
	}

	/**
	 * A provider entry with its own endpoint, so that the instance a lookup returns is
	 * recognizable.
	 */
	private static LLMProviderConfig.Config provider(String name, String baseUrl, String... models) {
		AnthropicProviderConfig.Config result =
			TypedConfiguration.newConfigItem(AnthropicProviderConfig.Config.class);
		set(result, PolymorphicConfiguration.IMPLEMENTATION_CLASS_NAME, AnthropicProviderConfig.class);
		result.setName(name);
		set(result, LLMProviderConfig.Config.BASE_URL, baseUrl);
		set(result, LLMProviderConfig.Config.MODELS, List.of(models));
		result.getAuthentication().add(ApiKey.config(FixedSecretSource.config("test")));
		return result;
	}

	/**
	 * A provider entry with no remote catalog of its own - an endpoint models.dev does not list.
	 */
	private static LLMProviderConfig.Config gateway(String name, String baseUrl, String... models) {
		LLMProviderConfig.Config result = provider(name, baseUrl, models);
		set(result, LLMProviderConfig.Config.CATALOG_PROVIDER_ID, "");
		return result;
	}

	private static void set(ConfigurationItem item, String property, Object value) {
		item.update(item.descriptor().getProperty(property), value);
	}

	private static DefaultInstantiationContext context() {
		return new DefaultInstantiationContext(TestProviderRouting.class);
	}

	private static void assertContains(String message, String expected) {
		assertTrue("Expected '" + expected + "' in: " + message, message.contains(expected));
	}
}
