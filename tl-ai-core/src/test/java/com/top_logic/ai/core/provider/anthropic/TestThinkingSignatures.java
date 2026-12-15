/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider.anthropic;

import static com.top_logic.ai.core.provider.anthropic.SignatureCheckingServer.Block.*;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.credential.FixedSecretSource;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.agent.AgentLoop;
import com.top_logic.ai.core.agent.AgentParams;
import com.top_logic.ai.core.agent.AgentResult;
import com.top_logic.ai.core.agent.AgentRuntimeService;
import com.top_logic.ai.core.agent.StopReason;
import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.agent.skills.Skill;
import com.top_logic.ai.core.junit.TestResources;
import com.top_logic.ai.core.memory.CompactionResult;
import com.top_logic.ai.core.memory.CompactionStrategy;
import com.top_logic.ai.core.message.CompactionMarker;
import com.top_logic.ai.core.message.Conversation;
import com.top_logic.ai.core.message.Message;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.UserMessage;
import com.top_logic.ai.core.provider.FixedCredentials;
import com.top_logic.ai.core.provider.LLMProvider;
import com.top_logic.ai.core.provider.LLMProviderConfig;
import com.top_logic.ai.core.provider.LLMProviderService;
import com.top_logic.ai.core.provider.MessageHistorySanitizer;
import com.top_logic.ai.core.provider.ModelRef;
import com.top_logic.ai.core.provider.ProviderException;
import com.top_logic.ai.core.provider.ProviderRequest;
import com.top_logic.ai.core.provider.ScriptedProvider;
import com.top_logic.ai.core.provider.ScriptedProviderOverride;
import com.top_logic.ai.core.provider.ToolLoading;
import com.top_logic.ai.core.provider.health.FailoverConfig;
import com.top_logic.ai.core.session.ConversationLog;
import com.top_logic.ai.core.session.ConversationLogListener;
import com.top_logic.ai.core.session.ConversationLogListenerBinding;
import com.top_logic.ai.core.session.ConversationLogReplay;
import com.top_logic.ai.core.session.Part;
import com.top_logic.ai.core.session.Turn;
import com.top_logic.ai.core.session.persist.ConversationLogSerializer;
import com.top_logic.ai.core.tools.DynamicToolCatalog;
import com.top_logic.ai.core.tools.SkillCatalogs;
import com.top_logic.ai.core.tools.ToolCatalog;
import com.top_logic.ai.core.tools.ToolStubs;
import com.top_logic.ai.core.tools.interaction.LoadedSkillsBinding;
import com.top_logic.ai.tool.api.Tool;
import com.top_logic.ai.tool.api.ToolMode;
import com.top_logic.ai.tool.api.ToolResult;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;

/**
 * Tests that a conversation goes on, with as much of its thinking as possible, when something before
 * a signed thinking block changes.
 *
 * <p>
 * A real {@link AgentLoop} talks through the real {@link AnthropicMessagesProvider} to a
 * {@link SignatureCheckingServer}, which refuses a request with a thinking block whose signature does
 * not fit the request.
 * </p>
 *
 * @see MessageHistorySanitizer
 */
public class TestThinkingSignatures extends TestCase {

	private static final String MODEL = "claude-sonnet-5-5";

	private static final String UNAVAILABLE_MODEL = "unavailable-model";

	private SignatureCheckingServer _server;

	private LLMProvider _provider;

	private ToolCatalog _tools = new ToolCatalog();

	/** The tools the skills name, see {@link #offerSkills()}. */
	private final Map<String, Tool> _skillTools = new LinkedHashMap<>();

	/** The catalog of an agent with skills, <code>null</code> for one without. */
	private DynamicToolCatalog _catalog;

	/** The skills the session has loaded. */
	private final Set<String> _loaded = new LinkedHashSet<>();

	private String _model = MODEL;

	private String _systemPrompt = "You are a test assistant.";

	private ConversationLog _log = new ConversationLog();

	private Conversation _conversation = new Conversation();

	/** The provider service, which knows the API family of the model, and the workers of parallel calls. */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.withThreadContext(ServiceTestSetup.createSetup(
				new TestSuite(TestThinkingSignatures.class), AgentRuntimeService.Module.INSTANCE)));
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_server = SignatureCheckingServer.start();
		_provider = TestResources.closeAfterTest(
			new AnthropicMessagesProvider(FixedCredentials.anthropic("key"), _server.baseUrl(), "2023-06-01"));
		_tools.register(ToolStubs.tool("read", ToolMode.READ, "read result"));
		_tools.register(ToolStubs.tool("search", ToolMode.READ, "search result"));
		_skillTools.put("alphaTool", ToolStubs.tool("alphaTool", ToolMode.READ, "alpha result"));
		_skillTools.put("betaTool", ToolStubs.tool("betaTool", ToolMode.READ, "beta result"));
		_skillTools.put("sharedTool", ToolStubs.tool("sharedTool", ToolMode.READ, "shared result"));
	}

	@Override
	protected void tearDown() throws Exception {
		TestResources.closeAll();
		super.tearDown();
	}

	/** As long as nothing changes, the model gets all its thinking back, over turns and tool calls. */
	public void testUnchangedConversationKeepsAllThinking() {
		conversationWithToolCalls();

		assertEquals(List.of(
			List.of(),
			List.of("T1"),
			List.of("T1", "T2"),
			List.of("T1", "T2", "T3"),
			List.of("T1", "T2", "T3", "T4")), sentThinking());
	}

	/** Two thinking blocks in one answer with parallel tool calls are given back together. */
	public void testTwoThinkingBlocksWithParallelToolCalls() {
		_server.answer(thinking("A1"), text("First."), thinking("A2"),
			toolUse("c1", "read", Map.of("id", 1)), toolUse("c2", "search", Map.of("q", "x")));
		_server.answer(thinking("B"), text("Done."));
		run("Compare.");
		assertNextTurnSends(List.of("A1", "A2", "B"));

		_systemPrompt = "You are another assistant.";
		assertNextTurnSends(List.of());
	}

	/**
	 * Redacted thinking is given back at its position in the answer, also from the stored log, and left
	 * out together with the other thinking.
	 */
	public void testRedactedThinking() {
		_server.answer(redactedThinking("R1"), thinking("T1"), toolUse("c1", "read", Map.of("id", 1)));
		_server.answer(thinking("T2"), redactedThinking("R2"), text("First answer."));
		run("First question.");
		assertEquals(List.of("R1", "T1"), _server.lastRequest().thinking());
		assertNextTurnSends(List.of("R1", "T1", "T2", "R2"));

		reload(json());
		assertNextTurnSends(List.of("R1", "T1", "T2", "R2", "N1"));

		_systemPrompt = "You are another assistant.";
		assertNextTurnSends(List.of());
		assertNextTurnSends(List.of("N1"));
	}

	/** An answer whose only thinking is redacted is bound to what precedes it, too. */
	public void testOnlyRedactedThinking() {
		_server.answer(redactedThinking("R1"), toolUse("c1", "read", Map.of("id", 1)));
		_server.answer(redactedThinking("R2"), text("First answer."));
		run("First question.");
		reload(json());
		assertNextTurnSends(List.of("R1", "R2"));

		_tools.register(ToolStubs.tool("write", ToolMode.READ, "written"));
		assertNextTurnSends(List.of());
	}

	/** A further tool changes what precedes every answer given so far. */
	public void testChangedToolList() {
		conversationWithToolCalls();

		_tools.register(ToolStubs.tool("write", ToolMode.READ, "written"));
		assertThinkingStartsOver();
	}

	/** Another system prompt changes what precedes every answer given so far. */
	public void testChangedSystemPrompt() {
		conversationWithToolCalls();

		_systemPrompt = "You are another assistant.";
		assertThinkingStartsOver();
	}

	/** An edited message changes what precedes the answers after it; the ones before keep their thinking. */
	public void testEditedMessage() {
		conversationWithToolCalls();

		int second = secondQuestion();
		_conversation.replaceRange(second, second + 1, List.of(user("Second question, edited.")));
		assertNextTurnSends(List.of("T1", "T2"));
		assertNextTurnSends(List.of("T1", "T2", "N1"));
	}

	/**
	 * A summary in the place of the first messages changes what precedes the answers it kept. The
	 * answers given since are kept, also when the conversation is loaded from its log.
	 */
	public void testCompactedHistory() {
		conversationWithToolCalls();

		_server.answer(thinking("C"), text("Goes on."));
		CompactionStrategy summarizeFirstTurn =
			(messages, target, estimator, before) -> summarized(messages, 4, before);
		run("Go on.", summarizeFirstTurn);
		assertEquals(List.of(), _server.lastRequest().thinking());
		assertTrue("Compacted.", _conversation.messages().get(0) instanceof CompactionMarker);

		assertNextTurnSends(List.of("C"));
		int size = _conversation.size();
		reload(json());
		assertEquals("Loaded in its compacted form.", size, _conversation.size());
		assertNextTurnSends(List.of("C", "N1"));
	}

	/** A conversation loaded from its stored log is the one the signatures were made for. */
	public void testReloadedConversationKeepsAllThinking() {
		conversationWithToolCalls();

		reload(json());
		assertNextTurnSends(List.of("T1", "T2", "T3", "T4", "N0"));
		reload(json());
		assertNextTurnSends(List.of("T1", "T2", "T3", "T4", "N0", "N1"));
	}

	/**
	 * Of thinking without fingerprint it is not known whether it fits: it is not sent, and the
	 * conversation goes on.
	 */
	public void testLogWithoutFingerprints() {
		conversationWithToolCalls();

		String json = json();
		String stripped = json.replaceAll("\"prefixFingerprint\":\"[^\"]*\",?", "").replace(",}", "}");
		assertFalse(json.equals(stripped));
		// Such a conversation is the one that is refused: its tools are not the ones it started with.
		_tools.register(ToolStubs.tool("write", ToolMode.READ, "written"));
		reload(stripped);
		assertThinkingStartsOver();
	}

	/**
	 * The check follows a run to the model a failover moves it to, although the model the run is
	 * configured with is of another API family.
	 */
	public void testAfterFailover() throws Exception {
		ScriptedProvider.install((request, turn) -> {
			throw new ProviderException(ProviderException.Kind.OVERLOADED, 529, "Overloaded.");
		});
		ScriptedProviderOverride override = failoverToClaude();
		try {
			conversationWithToolCalls();

			_systemPrompt = "You are another assistant.";
			assertThinkingStartsOver();
		} finally {
			override.restore();
		}
	}

	/**
	 * Loading a skill changes nothing that precedes the thinking: the model keeps all of it when it
	 * calls the tool of the skill, in the next turn, and after a reload.
	 */
	public void testLoadedSkillKeepsAllThinking() {
		offerSkills();
		useSkillInFirstTurn();
		assertEquals(List.of(List.of(), List.of("T1"), List.of("T1", "T2")), sentThinking());
		assertTrue(conversationText(), conversationText().contains("alpha result"));

		assertNextTurnSends(List.of("T1", "T2", "T3"));
		reloadWithSkills();
		assertEquals(Set.of("alpha"), _loaded);
		assertNextTurnSends(List.of("T1", "T2", "T3", "N1"));
	}

	/**
	 * The same conversation with an endpoint whose tools are {@link ToolLoading#APPEND appended}: the
	 * tool of the skill costs the thinking before it. The requests contain neither deferred tools nor
	 * references.
	 */
	public void testAppendedSkillCostsThinking() throws Exception {
		ScriptedProviderOverride override = ScriptedProviderOverride.install(MODEL,
			List.of(claude(ToolLoadingConfig.TOOL_LOADING + "='" + ToolLoading.APPEND.getExternalName() + "'")), null);
		try {
			offerSkills();
			useSkillInFirstTurn();
			assertEquals(List.of(List.of(), List.of(), List.of("T2")), sentThinking());
			String request = _server.lastRequest().body().toString();
			assertFalse(request, request.contains(AnthropicRequestBuilder.DEFER_LOADING));
			assertFalse(request, request.contains(AnthropicRequestBuilder.TOOL_REFERENCE));
		} finally {
			override.restore();
		}
	}

	/** Two skills loaded by parallel calls, of which one tool belongs to both. */
	public void testTwoSkillsInParallel() {
		offerSkills();
		_server.answer(thinking("T1"), loadSkill("c1", "alpha"), loadSkill("c2", "beta"));
		_server.answer(thinking("T2"), toolUse("c3", "alphaTool", Map.of()), toolUse("c4", "sharedTool", Map.of()));
		_server.answer(thinking("T3"), text("Done."));
		run("Do the alpha and the beta thing.");
		assertEquals(List.of("T1", "T2"), _server.lastRequest().thinking());
		assertTrue(conversationText(), conversationText().contains("shared result"));

		assertNextTurnSends(List.of("T1", "T2", "T3"));
		reloadWithSkills();
		assertNextTurnSends(List.of("T1", "T2", "T3", "N1"));
	}

	/** A tool of a skill that is not loaded is not callable, although the request contains it. */
	public void testToolOfUnloadedSkillIsNotExecuted() {
		offerSkills();
		_server.answer(thinking("T1"), toolUse("c1", "alphaTool", Map.of()));
		_server.answer(thinking("T2"), text("Done."));
		run("Do the alpha thing.");
		assertTrue(conversationText(), conversationText().contains("belongs to a skill of yours that is not loaded yet"));
		assertFalse(conversationText(), conversationText().contains("alpha result"));
	}

	/**
	 * A compaction that removes the result of the load: the model is told, loads the skill again and
	 * works with its tools. What it thinks from then on is kept, also after a reload.
	 */
	public void testCompactionRemovesLoadedSkill() {
		offerSkills();
		useSkillInFirstTurn();

		_server.answer(thinking("C1"), loadSkill("c5", "alpha"));
		_server.answer(thinking("C2"), toolUse("c6", "alphaTool", Map.of()));
		_server.answer(thinking("C3"), text("Goes on."));
		run("Go on.", summarizeOnce(0));
		assertEquals(List.of("C1", "C2"), _server.lastRequest().thinking());
		String conversation = conversationText();
		assertTrue(conversation, conversation.contains("no longer loaded"));
		assertTrue("The instructions are delivered again.", conversation.contains("Alpha instructions."));
		assertTrue(conversation, conversation.contains("alpha result"));

		assertNextTurnSends(List.of("C1", "C2", "C3"));
		int size = _conversation.size();
		reloadWithSkills();
		assertEquals("Loaded in its compacted form, with the notice.", size, _conversation.size());
		assertNextTurnSends(List.of("C1", "C2", "C3", "N1"));
	}

	/** A compaction that keeps the result of the load keeps the skill loaded. */
	public void testCompactionKeepsLoadedSkill() {
		offerSkills();
		_server.answer(text("Hello."));
		run("Hello.");
		useSkillInFirstTurn();

		_server.answer(thinking("C1"), toolUse("c6", "alphaTool", Map.of()));
		_server.answer(thinking("C2"), text("Goes on."));
		run("Go on.", summarizeOnce(2));
		assertFalse(conversationText(), conversationText().contains("no longer loaded"));
		assertEquals(Set.of("alpha"), _loaded);
		assertNextTurnSends(List.of("C1", "C2"));
	}

	/**
	 * A skill the session says is loaded, while the conversation has no reference to its tools - e.g.
	 * because it was recorded without references: the model is told once and can load it.
	 */
	public void testLoadedSkillWithoutReferences() {
		offerSkills();
		useSkillInFirstTurn();
		String stripped = json().replaceAll("\"toolReferences\":\\[[^\\]]*\\],?", "").replace(",}", "}");
		assertFalse(json().equals(stripped));
		reload(stripped);
		offerSkills();

		_server.answer(thinking("N1"), loadSkill("c8", "alpha"));
		_server.answer(thinking("N2"), toolUse("c9", "alphaTool", Map.of()));
		_server.answer(thinking("N3"), text("Done."));
		run("Go on.");
		// Without the reference, the result of the load is not the one that preceded T2.
		assertEquals(List.of("T1", "N1", "N2"), _server.lastRequest().thinking());
		assertEquals(1, conversationText().split("no longer loaded", -1).length - 1);
		assertTrue(conversationText(), conversationText().contains("alpha result"));
	}

	/** A tool that disappears between turns: its reference goes, with the thinking behind it only. */
	public void testReferencedToolDisappears() {
		offerSkills();
		useSkillInFirstTurn();

		_skillTools.remove("alphaTool");
		offerSkills();
		assertNextTurnSends(List.of("T1"));
		assertNextTurnSends(List.of("T1", "N1"));
		reloadWithSkills();
		assertNextTurnSends(List.of("T1", "N1", "N1"));
	}

	/** Another definition of a referenced tool changes what precedes the thinking behind the reference. */
	public void testReferencedToolChanges() {
		offerSkills();
		useSkillInFirstTurn();

		_skillTools.put("alphaTool", ToolStubs.builder("alphaTool").description("Another description").build());
		offerSkills();
		assertNextTurnSends(List.of("T1"));
	}

	/** A further deferred tool, or another definition of one nothing references, changes nothing. */
	public void testUnreferencedToolChanges() {
		offerSkills();
		useSkillInFirstTurn();

		_skillTools.put("betaTool", ToolStubs.builder("betaTool").description("Another description").build());
		_skillTools.put("gammaTool", ToolStubs.tool("gammaTool", ToolMode.READ));
		offerSkills();
		assertNextTurnSends(List.of("T1", "T2", "T3"));
	}

	/** The tools of an MCP server the person signs in at during the run cost no thinking. */
	public void testSignInDuringRun() {
		offerSkills();
		_tools.register(ToolStubs.builder("signIn").concurrencySafe(false).execute((args, context) -> {
			ToolCatalog tools = new ToolCatalog();
			tools.register(ToolStubs.tool("serverTool", ToolMode.READ, "server result"));
			_catalog.addServerOverlay("server", tools.freeze());
			return ToolResult.referencing("These tools are available now: serverTool.", List.of("serverTool"));
		}).build());
		offerSkills();
		_server.answer(thinking("T1"), toolUse("c1", "signIn", Map.of()));
		_server.answer(thinking("T2"), toolUse("c2", "serverTool", Map.of()));
		_server.answer(thinking("T3"), text("Done."));
		run("Ask the server.");
		assertEquals(List.of("T1", "T2"), _server.lastRequest().thinking());
		assertTrue(conversationText(), conversationText().contains("server result"));
		assertNextTurnSends(List.of("T1", "T2", "T3"));

		// No call would bring the references back, so the tools stay as ordinary ones.
		_server.answer(thinking("C1"), toolUse("c3", "serverTool", Map.of()));
		_server.answer(thinking("C2"), text("Goes on."));
		run("Go on.", summarizeOnce(0));
		assertFalse(conversationText(), conversationText().contains("no longer loaded"));
		assertNextTurnSends(List.of("C1", "C2"));
	}

	/**
	 * The way to offer the tools is that of the model a failover moves the run to, although the model
	 * the run is configured with has its tools appended.
	 */
	public void testLoadedSkillAfterFailover() throws Exception {
		List<ProviderRequest> refused = new ArrayList<>();
		ScriptedProvider.install((request, turn) -> {
			refused.add(request);
			throw new ProviderException(ProviderException.Kind.OVERLOADED, 529, "Overloaded.");
		});
		ScriptedProviderOverride override = failoverToClaude();
		try {
			offerSkills();
			useSkillInFirstTurn();
			assertEquals(List.of(List.of(), List.of("T1"), List.of("T1", "T2")), sentThinking());
			assertTrue(_server.lastRequest().body().toString().contains(AnthropicRequestBuilder.DEFER_LOADING));
			assertFalse(refused.isEmpty());
			for (ProviderRequest request : refused) {
				assertEquals(Set.of(), request.deferredTools());
				assertFalse(request.tools().stream().anyMatch(tool -> tool.name().equals("betaTool")));
			}
		} finally {
			override.restore();
		}
	}

	/** Runs on a model of the {@link ScriptedProvider}, with a failover to the test server. */
	private ScriptedProviderOverride failoverToClaude() throws Exception {
		FailoverConfig.Target fallback = TypedConfiguration.newConfigItem(FailoverConfig.Target.class);
		fallback.update(fallback.descriptor().getProperty(FailoverConfig.Target.MODEL), new ModelRef("claude", MODEL));
		FailoverConfig.Chain chain = TypedConfiguration.newConfigItem(FailoverConfig.Chain.class);
		chain.setName(UNAVAILABLE_MODEL);
		chain.getFallbacks().add(fallback);
		FailoverConfig failover = TypedConfiguration.newConfigItem(FailoverConfig.class);
		failover.getChains().put(chain.getName(), chain);
		ScriptedProviderOverride override = ScriptedProviderOverride.install(MODEL,
			List.of(ScriptedProviderOverride.scriptedProvider(List.of(UNAVAILABLE_MODEL)), claude()), failover);
		_model = UNAVAILABLE_MODEL;
		_provider = LLMProviderService.getInstance()
			.buildProvider(new ModelRef(ScriptedProviderOverride.PROVIDER, UNAVAILABLE_MODEL));
		return override;
	}

	/** An entry of the Anthropic API at the test server. */
	private LLMProviderConfig.Config claude() throws Exception {
		return claude("");
	}

	private LLMProviderConfig.Config claude(String attributes) throws Exception {
		String xml = "<provider xmlns:config='http://www.top-logic.com/ns/config/6.0'"
			+ " config:interface='" + AnthropicProviderConfig.Config.class.getName() + "'"
			+ " class='" + AnthropicProviderConfig.class.getName() + "' name='claude'"
			+ " base-url='" + _server.baseUrl() + "' models='" + MODEL + "' " + attributes + ">"
			+ FixedSecretSource.element(AnthropicProviderConfig.Config.API_KEY, "key") + "</provider>";
		return (LLMProviderConfig.Config) TypedConfiguration.parse(CharacterContents.newContent(xml));
	}

	/**
	 * Gives the agent three skills, as {@code AgentFactory} does: a catalog for the skills loaded so
	 * far, with the tools of {@link #_tools} as its own.
	 */
	private void offerSkills() {
		List<Skill> skills = List.of(
			new Skill("alpha", "", "Alpha instructions.", List.of("alphaTool", "sharedTool", "read")),
			new Skill("beta", "", "Beta instructions.", List.of("sharedTool", "betaTool")),
			new Skill("gamma", "", "Gamma instructions.", List.of("gammaTool")));
		Map<String, Tool> tools = new LinkedHashMap<>(_skillTools);
		_tools.tools().forEach(tool -> tools.put(tool.name(), tool));
		_catalog = SkillCatalogs.catalog(_tools.tools(), skills, tools::get, null, _loaded);
	}

	/** Loads the skill alpha and calls its tool, with the thinking T1 to T3. */
	private void useSkillInFirstTurn() {
		_server.answer(thinking("T1"), loadSkill("c1", "alpha"));
		_server.answer(thinking("T2"), toolUse("c2", "alphaTool", Map.of()));
		_server.answer(thinking("T3"), text("Done."));
		run("Do the alpha thing.");
		assertEquals(Set.of("alpha"), _loaded);
	}

	private static SignatureCheckingServer.Block loadSkill(String callId, String skill) {
		return toolUse(callId, "loadSkill", Map.of("skillId", skill));
	}

	/** Loads the conversation from its log, with a catalog that restores the skills loaded. */
	private void reloadWithSkills() {
		reload(json());
		offerSkills();
	}

	/** Replaces the given number of first messages by a summary once, 0 for all but the last. */
	private static CompactionStrategy summarizeOnce(int count) {
		boolean[] done = { false };
		return (messages, target, estimator, before) -> {
			if (done[0]) {
				return new CompactionResult(messages, 0, before, before, "auto");
			}
			done[0] = true;
			return summarized(messages, count == 0 ? messages.size() - 1 : count, before);
		};
	}

	private static CompactionResult summarized(List<Message> messages, int count, int tokensBefore) {
		List<Message> result = new ArrayList<>();
		result.add(new CompactionMarker(UUID.randomUUID().toString(), Instant.now(), count, tokensBefore, "auto"));
		result.add(new UserMessage(UUID.randomUUID().toString(), Instant.now(),
			List.of(new TextContent("Summary.")), UserMessage.Origin.FRAMEWORK));
		result.addAll(messages.subList(count, messages.size()));
		return new CompactionResult(result, count, tokensBefore, 1, "auto");
	}

	private String conversationText() {
		return _conversation.messages().toString();
	}

	/** Two turns with a tool call each and the thinking T1 to T4, and a short third one that thinks N0. */
	private void conversationWithToolCalls() {
		_server.answer(thinking("T1"), toolUse("c1", "read", Map.of("id", 1)));
		_server.answer(thinking("T2"), text("First answer."));
		run("First question.");
		_server.answer(thinking("T3"), text("I search."), toolUse("c2", "search", Map.of("q", "x")));
		_server.answer(thinking("T4"), text("Second answer."));
		run("Second question.");
		_server.answer(thinking("N0"), text("Third answer."));
		run("Third question.");
		assertEquals(List.of("T1", "T2", "T3", "T4"), _server.lastRequest().thinking());
	}

	/** The thinking so far is left out, and what the model thinks from now on is kept. */
	private void assertThinkingStartsOver() {
		assertNextTurnSends(List.of());
		_server.answer(thinking("N2"), toolUse("c9", "read", Map.of("id", 9)));
		_server.answer(text("Done."));
		run("Go on.");
		assertEquals(List.of("N1", "N2"), _server.lastRequest().thinking());
		reload(json());
		assertNextTurnSends(List.of("N1", "N2"));
	}

	/** Runs a turn, which thinks N1, and checks which thinking its request contained. */
	private void assertNextTurnSends(List<String> thinking) {
		_server.answer(thinking("N1"), text("Goes on."));
		run("Go on.");
		assertEquals(thinking, _server.lastRequest().thinking());
	}

	private List<List<String>> sentThinking() {
		return _server.requests().stream().map(SignatureCheckingServer.Received::thinking).toList();
	}

	private void run(String message) {
		run(message, null);
	}

	/** Sends a message and answers it, as a chat does. No request may be refused. */
	private void run(String message, CompactionStrategy compaction) {
		UserMessage user = user(message);
		Turn turn = _log.startTurn();
		turn.setUserParts(List.of(new Part.TextPart(user.id(), user.timestamp(), message)));
		_conversation.add(user);
		// With a window of one token, every turn starts with a compaction.
		int window = compaction == null ? AgentParams.DEFAULT_CONTEXT_WINDOW_TOKENS : 1;
		AgentParams params = new AgentParams(_model, _systemPrompt, 5, 1024, Map.of(), window, 0, 30, null,
			answer -> true);
		AgentLoop loop = new AgentLoop(params, _provider, _catalog == null ? _tools : _catalog);
		ConversationLogListener recorder = new ConversationLogListener(_log);
		AgentResult result;
		try (ConversationLogListenerBinding.Binding binding = ConversationLogListenerBinding.bind(recorder);
				LoadedSkillsBinding.Binding skills = LoadedSkillsBinding.bind(_loaded)) {
			result = compaction == null ? loop.run(_conversation, ToolContext.unrestricted(), recorder)
				: loop.run(_conversation, compaction, ToolContext.unrestricted(), recorder);
		}
		for (SignatureCheckingServer.Received request : _server.requests()) {
			assertNull(request.error());
		}
		assertEquals(result.errorMessage(), StopReason.COMPLETE, result.stopReason());
	}

	private int secondQuestion() {
		List<Message> messages = _conversation.messages();
		int questions = 0;
		for (int i = 0; i < messages.size(); i++) {
			if (messages.get(i) instanceof UserMessage && ++questions == 2) {
				return i;
			}
		}
		throw new AssertionError("No second question.");
	}

	private String json() {
		return ConversationLogSerializer.toJson(_log);
	}

	/** Goes on with the conversation as it is loaded from the given stored log. */
	private void reload(String json) {
		_log = ConversationLogSerializer.fromJson(json);
		_conversation = new Conversation();
		ConversationLogReplay.appendHistory(_log, _conversation);
	}

	private static UserMessage user(String text) {
		return new UserMessage(UUID.randomUUID().toString(), Instant.now(), List.of(new TextContent(text)));
	}
}
