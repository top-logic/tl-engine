/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.tool.api.RunInfo;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.ai.core.agent.AgentLoop;
import com.top_logic.ai.core.agent.AgentParams;
import com.top_logic.ai.core.agent.AgentResult;
import com.top_logic.ai.core.agent.StopReason;
import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.agent.event.AgentEvent;
import com.top_logic.ai.core.agent.event.AgentEventListener;
import com.top_logic.ai.core.execution.UsageAttribution;
import com.top_logic.ai.core.execution.UsageLedger.Purpose;
import com.top_logic.ai.core.limits.RunLimits;
import com.top_logic.ai.core.limits.UsageLimitFixture;
import com.top_logic.ai.core.message.Conversation;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.ai.core.message.UserMessage;
import com.top_logic.ai.core.provider.LLMProviderService.ModelCatalogConfig;
import com.top_logic.ai.core.provider.ProviderException.Kind;
import com.top_logic.ai.core.provider.ScriptedModel.Reply;
import com.top_logic.ai.core.provider.ScriptedModel.Script;
import com.top_logic.ai.core.provider.catalog.ModelCatalogEntry;
import com.top_logic.ai.core.provider.health.FailoverConfig;
import com.top_logic.ai.core.tools.ToolCatalog;

/**
 * Tests that a run which loses its model continues on the next healthy one of its chain, and that a
 * run with no chain fails exactly as it did before (Gitea #344).
 *
 * <p>
 * Every case starts a real {@link LLMProviderService} on a hand-built configuration whose providers are
 * scripted - each one answers or fails on command - and then runs a real {@link AgentLoop} against
 * it. The routing decision sits between the two, so neither can be faked out of the test.
 * </p>
 */
public class TestModelFailover extends TestCase {

	private static final String PRIMARY = "primary-model";

	private static final String SECOND = "second-model";

	private static final String THIRD = "third-model";

	/**
	 * What each model answers, by model name. Every provider entry is named after the one model it
	 * serves, so the script of a model is the script of its provider.
	 */
	private static final Map<String, Script> SCRIPTS = new LinkedHashMap<>();

	private LLMProviderService _service;

	/** The agent loop executes inside a TopLogic interaction, as in {@code TestAgentLoop}. */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.withThreadContext(new TestSuite(TestModelFailover.class)));
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		SCRIPTS.clear();
		ScriptedProvider.install(Script.byModel(SCRIPTS));
	}

	@Override
	protected void tearDown() throws Exception {
		if (_service != null) {
			_service.shutDown();
			_service = null;
		}
		SCRIPTS.clear();
		super.tearDown();
	}

	/**
	 * The default, and the one every installation is in until it writes a {@code <failover>}
	 * section: the run lives and dies with its model.
	 */
	public void testWithoutAChainNothingChanges() {
		start(noFailover(), scripted(PRIMARY), scripted(SECOND));
		refuse(PRIMARY, Kind.OVERLOADED, "upstream 529");
		answer(SECOND, "from the fallback");

		Recording run = run(PRIMARY);

		assertEquals(StopReason.ERROR, run.result().stopReason());
		assertEquals("OVERLOADED", run.result().errorKind());
		assertEquals(List.of(PRIMARY), calledModels(PRIMARY));
		assertEquals("Nothing may reach a model the run was not configured with.",
			List.of(), calledModels(SECOND));
		assertEquals(List.of(), run.switches());
	}

	/** The point of the ticket: an overloaded model hands the run to the next one of its chain. */
	public void testCapacityFailureMovesTheRunOn() {
		start(failover(chain(PRIMARY, fallback(SECOND))), scripted(PRIMARY), scripted(SECOND));
		refuse(PRIMARY, Kind.OVERLOADED, "upstream 529");
		answer(SECOND, "from the fallback");

		Recording run = run(PRIMARY);

		assertEquals(StopReason.COMPLETE, run.result().stopReason());
		assertEquals("The answer must come from the model the run moved to.",
			List.of(SECOND), calledModels(SECOND));
		assertEquals(1, run.switches().size());

		AgentEvent.ModelSwitched event = run.switches().get(0);
		assertEquals(reference(PRIMARY), event.fromModel());
		assertEquals(reference(SECOND), event.toModel());
		assertContains(event.reason(), "OVERLOADED");
		assertContains(event.reason(), "upstream 529");
	}

	/** The request the fallback receives is built for the fallback, not for the model that failed. */
	public void testTheFallbackIsAskedForItsOwnModel() {
		start(failover(chain(PRIMARY, fallback(SECOND))), scripted(PRIMARY), scripted(SECOND));
		refuse(PRIMARY, Kind.RATE_LIMITED, "slow down");
		answer(SECOND, "ok");

		run(PRIMARY);

		assertEquals(List.of(SECOND), calledModels(SECOND));
	}

	/**
	 * What the run publishes about itself follows the switch, as the plain identifiers a tool and
	 * the execution record read - not as the label a human reads.
	 */
	public void testTheRunPublishesTheModelItMovedTo() {
		start(failover(chain(PRIMARY, fallback(SECOND))), scripted(PRIMARY), scripted(SECOND));
		refuse(PRIMARY, Kind.OVERLOADED, "upstream 529");
		answer(SECOND, "ok");

		ToolContext context = ToolContext.unrestricted();
		run(loop(PRIMARY), context);

		RunInfo info = context.executionHandle().runInfo();
		assertEquals(SECOND, info.model());
		assertEquals("scripted", info.provider());
	}

	/** Once a run has moved, it stays moved: the rest of its turns are the fallback's. */
	public void testTheSwitchLastsForTheRestOfTheRun() {
		start(failover(chain(PRIMARY, fallback(SECOND))), scripted(PRIMARY), scripted(SECOND));
		refuse(PRIMARY, Kind.OVERLOADED, "upstream 529");
		answer(SECOND, "ok");

		AgentLoop loop = loop(PRIMARY);
		Recording first = run(loop);
		Recording second = run(loop);

		assertEquals(StopReason.COMPLETE, first.result().stopReason());
		assertEquals(StopReason.COMPLETE, second.result().stopReason());
		assertEquals("The primary is called once - by the first run. The second is routed past it"
			+ " by the mark the first one left, without paying for another failed call.",
			List.of(PRIMARY), calledModels(PRIMARY));
		assertEquals(List.of(SECOND, SECOND), calledModels(SECOND));
		assertEquals("The second run reports its own switch, with the mark as the reason.",
			1, second.switches().size());
		assertContains(second.switches().get(0).reason(), "capacity");
	}

	/** Every model the run passed over is named, with the reason it was passed over for. */
	public void testSkippedModelsAreRecordedWithTheirReasons() {
		start(failover(chain(PRIMARY, fallback(SECOND), fallback(THIRD))),
			scripted(PRIMARY), scripted(SECOND), scripted(THIRD));
		refuse(PRIMARY, Kind.OVERLOADED, "upstream 529");
		refuse(SECOND, Kind.BILLING, "no credit");
		answer(THIRD, "ok");

		Recording run = run(PRIMARY);

		assertEquals(StopReason.COMPLETE, run.result().stopReason());
		assertEquals(2, run.switches().size());
		assertContains(run.switches().get(0).reason(), "OVERLOADED");
		assertEquals(reference(SECOND), run.switches().get(0).toModel());
		assertContains(run.switches().get(1).reason(), "BILLING");
		assertEquals(reference(THIRD), run.switches().get(1).toModel());
	}

	/** A chain with nothing healthy left fails the run, naming every model it went through. */
	public void testAnExhaustedChainNamesEveryModel() {
		start(failover(chain(PRIMARY, fallback(SECOND))), scripted(PRIMARY), scripted(SECOND));
		refuse(PRIMARY, Kind.OVERLOADED, "upstream 529");
		refuse(SECOND, Kind.BILLING, "no credit");

		Recording run = run(PRIMARY);

		assertEquals(StopReason.ERROR, run.result().stopReason());
		assertEquals("The kind of the last model that was actually called.",
			"BILLING", run.result().errorKind());
		assertContains(run.result().errorMessage(), PRIMARY);
		assertContains(run.result().errorMessage(), SECOND);
		assertContains(run.result().errorMessage(), "OVERLOADED");
	}

	/** An exhausted usage limit is told to the user with its end, also after trying the fallbacks. */
	public void testAnExhaustedUsageLimit() {
		Instant end = Instant.parse("2026-09-01T00:00:00Z");
		start(failover(chain(PRIMARY, fallback(SECOND))), scripted(PRIMARY), scripted(SECOND));
		refuse(PRIMARY, Kind.OVERLOADED, "upstream 529");
		SCRIPTS.put(SECOND, (request, turn) -> {
			throw new ProviderException(Kind.USAGE_LIMIT, 400, "spent", null, null, end, null);
		});

		Conversation conversation = new Conversation();
		conversation.add(new UserMessage(UUID.randomUUID().toString(), Instant.now(),
			List.of(new TextContent("do something"))));
		List<AgentEvent.ProviderError> errors = new ArrayList<>();
		loop(PRIMARY).run(conversation, ToolContext.unrestricted(), event -> {
			if (event instanceof AgentEvent.ProviderError error) {
				errors.add(error);
			}
		});

		assertEquals(1, errors.size());
		assertEquals("USAGE_LIMIT", errors.get(0).kind());
		assertEquals(I18NConstants.ERROR_USAGE_LIMIT_EXHAUSTED__END.fill(Date.from(end)), errors.get(0).messageKey());
	}

	/** Asking again does not help: the limit lasts for days. */
	public void testAUsageLimitIsNotRetried() {
		start(noFailover(), scripted(PRIMARY));
		refuse(PRIMARY, Kind.USAGE_LIMIT, "spent");

		AgentParams config = new AgentParams(PRIMARY, "You are a test assistant.", 4,
			1024, Map.of(), 200_000, 3, 30, null, msg -> true);
		AgentResult result =
			run(new AgentLoop(config, _service.buildProvider(ModelRef.parse(PRIMARY)), emptyRegistry())).result();

		assertEquals("USAGE_LIMIT", result.errorKind());
		assertEquals(1, calledModels(PRIMARY).size());
	}

	/**
	 * A fault that travels with the request is not a statement about the model: failing over would
	 * only repeat it on the next one and hide where it came from.
	 */
	public void testARequestFaultDoesNotFailOver() {
		start(failover(chain(PRIMARY, fallback(SECOND))), scripted(PRIMARY), scripted(SECOND));
		refuse(PRIMARY, Kind.INVALID_REQUEST, "unknown field 'tools'");
		answer(SECOND, "ok");

		Recording run = run(PRIMARY);

		assertEquals(StopReason.ERROR, run.result().stopReason());
		assertEquals("INVALID_REQUEST", run.result().errorKind());
		assertEquals(List.of(), calledModels(SECOND));
		assertEquals(List.of(), run.switches());
	}

	/** A sticky mark outlives the run that earned it: the next one does not call that model at all. */
	public void testAQuotaMarkRoutesTheNextRunStraightPast() {
		start(failover(chain(PRIMARY, fallback(SECOND))), scripted(PRIMARY), scripted(SECOND));
		refuse(PRIMARY, Kind.AUTHENTICATION, "invalid api key");
		answer(SECOND, "ok");

		run(PRIMARY);
		Recording second = run(PRIMARY);

		assertEquals(StopReason.COMPLETE, second.result().stopReason());
		assertEquals("Called once, by the first run.", List.of(PRIMARY), calledModels(PRIMARY));
		assertContains(second.switches().get(0).reason(), "quota");
	}

	/** And the administrator's reset puts it back. */
	public void testResettingTheMarkPutsTheModelBack() {
		start(failover(chain(PRIMARY, fallback(SECOND))), scripted(PRIMARY), scripted(SECOND));
		refuse(PRIMARY, Kind.AUTHENTICATION, "invalid api key");
		answer(SECOND, "ok");
		run(PRIMARY);

		assertTrue(_service.modelHealth().reset(PRIMARY));
		answer(PRIMARY, "fixed");
		Recording second = run(PRIMARY);

		assertEquals(StopReason.COMPLETE, second.result().stopReason());
		assertEquals(List.of(PRIMARY, PRIMARY), calledModels(PRIMARY));
		assertEquals(List.of(), second.switches());
	}

	/** A fallback whose usage limit is spent is passed over, and the next one of the chain serves. */
	public void testAFallbackWithASpentLimitIsPassedOver() throws Exception {
		start(failover(chain(PRIMARY, fallback(SECOND), fallback(THIRD))),
			scripted(PRIMARY), scripted(SECOND), scripted(THIRD));
		refuse(PRIMARY, Kind.OVERLOADED, "upstream 529");

		Recording run = runWithSpentLimitOf(SECOND);

		assertEquals(StopReason.COMPLETE, run.result().stopReason());
		assertEquals(List.of(), calledModels(SECOND));
		assertEquals(List.of(THIRD), calledModels(THIRD));
	}

	/** Without another model the run ends, and the model that is left out is named without figures. */
	public void testNoModelIsLeftForASpentLimit() throws Exception {
		start(failover(chain(PRIMARY, fallback(SECOND))), scripted(PRIMARY), scripted(SECOND));
		refuse(PRIMARY, Kind.OVERLOADED, "upstream 529");

		Recording run = runWithSpentLimitOf(SECOND);

		assertEquals(StopReason.ERROR, run.result().stopReason());
		assertEquals(List.of(), calledModels(SECOND));
		assertContains(run.result().errorMessage(), "its usage limit is spent");
	}

	/** A run whose chain holds a model with a spent limit it does not use is not affected. */
	public void testASpentLimitOfAnUnusedFallback() throws Exception {
		start(failover(chain(PRIMARY, fallback(SECOND))), scripted(PRIMARY), scripted(SECOND));

		assertEquals(StopReason.COMPLETE, runWithSpentLimitOf(SECOND).result().stopReason());
	}

	/** Each model gets the effort nearest to the wish, also after a model that offers nothing. */
	public void testReasoningEffortFollowsTheModel() {
		assertReasoning(ReasoningEffort.MAX, ReasoningEffort.MAX, ReasoningEffort.HIGH);
	}

	/** Between two equally near efforts, the lower one is taken, and the wish stays the original one. */
	public void testTiedReasoningEffortFollowsTheModel() {
		assertReasoning(ReasoningEffort.MEDIUM, ReasoningEffort.MEDIUM, ReasoningEffort.LOW);
	}

	/**
	 * Lets a loop go from {@link #PRIMARY} over {@link #SECOND} to {@link #THIRD}, whose options are not
	 * known, and in its next run back to {@link #PRIMARY}.
	 */
	private void assertReasoning(ReasoningEffort wish, ReasoningEffort primary, ReasoningEffort second) {
		ModelCatalogConfig catalog = TypedConfiguration.newConfigItem(ModelCatalogConfig.class);
		describe(catalog, PRIMARY, "low", "medium", "high", "xhigh", "max");
		describe(catalog, SECOND, "none", "low", "high");
		start(failover(chain(PRIMARY, fallback(SECOND), fallback(THIRD))), catalog,
			scripted(PRIMARY), scripted(SECOND), scripted(THIRD));
		refuse(PRIMARY, Kind.OVERLOADED, "upstream 529");
		refuse(SECOND, Kind.OVERLOADED, "upstream 529");
		answer(THIRD, "ok");

		AgentLoop loop = loop(PRIMARY, Map.of(ProviderRequest.REASONING,
			ReasoningSetting.forModel(wish, PRIMARY, _service.getModel(ModelRef.parse(PRIMARY)))));
		run(loop);
		answer(PRIMARY, "recovered");
		assertTrue(_service.modelHealth().reset(PRIMARY));
		run(loop);

		ReasoningSetting onPrimary = new ReasoningSetting.Level(wish, primary, primary.getExternalName());
		List<ProviderRequest> requests = ScriptedProvider.requests();
		assertEquals(List.of(PRIMARY, SECOND, THIRD, PRIMARY), requests.stream().map(ProviderRequest::model).toList());
		assertEquals(List.of(onPrimary, new ReasoningSetting.Level(wish, second, second.getExternalName()),
			new ReasoningSetting.Unset(wish), onPrimary),
			requests.stream().map(request -> ReasoningSetting.of(request.modelOptions())).toList());
	}

	/** Adds a model with the given reasoning levels to the catalog. */
	private static void describe(ModelCatalogConfig catalog, String model, String... levels) {
		ModelCatalogEntry.OverrideConfig override =
			TypedConfiguration.newConfigItem(ModelCatalogEntry.OverrideConfig.class);
		set(override, ModelCatalogEntry.OverrideConfig.NAME_ATTRIBUTE, model);
		set(override, ModelCatalogEntry.OverrideConfig.REASONING_LEVELS, List.of(levels));
		catalog.getModelOverrides().put(model, override);
	}

	/** A run on {@link #PRIMARY} for which nothing is left of a limit on the given model. */
	private Recording runWithSpentLimitOf(String model) throws Exception {
		try (var limits = UsageLimitFixture.limits("<usage-limit model='" + model + "' window='day' tokens='10'/>");
				RunLimits.Admission admission = RunLimits.admit(ToolContext.unrestricted())) {
			admission.allowance().record(new UsageAttribution(null, null, null, null, model, Purpose.ANSWER),
				new TokenUsage(10, 0, 0, 0, 0), null);
			return run(loop(PRIMARY), ToolContext.unrestricted().withBudgetAllowance(admission.allowance()));
		}
	}

	// ---- Fixture ----

	/** What one run produced: its result and the switches it reported. */
	private record Recording(AgentResult result, List<AgentEvent.ModelSwitched> switches) {
		// A pair, nothing more.
	}

	private Recording run(String model) {
		return run(loop(model));
	}

	private static Recording run(AgentLoop loop) {
		return run(loop, ToolContext.unrestricted());
	}

	private static Recording run(AgentLoop loop, ToolContext context) {
		Conversation conversation = new Conversation();
		conversation.add(new UserMessage(UUID.randomUUID().toString(), Instant.now(),
			List.of(new TextContent("do something"))));
		List<AgentEvent.ModelSwitched> switches = new ArrayList<>();
		AgentEventListener listener = event -> {
			if (event instanceof AgentEvent.ModelSwitched e) {
				switches.add(e);
			}
		};
		AgentResult result = loop.run(conversation, context, listener);
		return new Recording(result, switches);
	}

	private AgentLoop loop(String model) {
		return loop(model, Map.of());
	}

	private AgentLoop loop(String model, Map<String, Object> modelOptions) {
		// No retries: the loop's own backoff for a transient error would make every case here wait
		// out a real sleep, and what is under test starts where those retries stop.
		AgentParams config = new AgentParams(model, "You are a test assistant.", 4,
			1024, modelOptions, 200_000, 0, 30, null, msg -> true);
		return new AgentLoop(config, _service.buildProvider(ModelRef.parse(model)), emptyRegistry());
	}

	private static ToolCatalog emptyRegistry() {
		ToolCatalog catalog = new ToolCatalog();
		catalog.freeze();
		return catalog;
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
		// No model catalog: most cases are about routing, and a catalog would send the start
		// looking for model metadata none of these invented models has.
		start(failover, null, providers);
	}

	private void start(FailoverConfig failover, ModelCatalogConfig catalog, LLMProviderConfig.Config... providers) {
		@SuppressWarnings("unchecked")
		LLMProviderService.Config<LLMProviderService> config =
			(LLMProviderService.Config<LLMProviderService>) TypedConfiguration.newConfigItem(
				LLMProviderService.Config.class);
		for (LLMProviderConfig.Config provider : providers) {
			config.getProviders().put(provider.getName(), provider);
		}
		set(config, LLMProviderService.Config.FAILOVER, failover);
		set(config, LLMProviderService.Config.MODEL_CATALOG, catalog);

		LLMProviderService service =
			new LLMProviderService(new DefaultInstantiationContext(TestModelFailover.class), config);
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

	/**
	 * A {@link ScriptedProvider} entry answering from {@link #SCRIPTS}. Named after the model it serves,
	 * so that a chain naming models is a chain naming these entries.
	 */
	/**
	 * How a model switch names the given model: as its reference, qualified by the provider serving
	 * it, which {@link #scripted(String)} names after its model.
	 */
	private static String reference(String model) {
		return new ModelRef(model, model).toString();
	}

	private static LLMProviderConfig.Config scripted(String model) {
		ScriptedProvider.Config result =
			TypedConfiguration.newConfigItem(ScriptedProvider.Config.class);
		set(result, PolymorphicConfiguration.IMPLEMENTATION_CLASS_NAME, ScriptedProvider.class);
		result.setName(model);
		set(result, LLMProviderConfig.Config.MODELS, List.of(model));
		set(result, LLMProviderConfig.Config.CATALOG_PROVIDER_ID, "scripted");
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
