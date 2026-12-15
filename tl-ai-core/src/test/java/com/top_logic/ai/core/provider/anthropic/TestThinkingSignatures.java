/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider.anthropic;

import static com.top_logic.ai.core.provider.anthropic.SignatureCheckingServer.Block.*;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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
import com.top_logic.ai.core.provider.ScriptedProvider;
import com.top_logic.ai.core.provider.ScriptedProviderOverride;
import com.top_logic.ai.core.provider.health.FailoverConfig;
import com.top_logic.ai.core.session.ConversationLog;
import com.top_logic.ai.core.session.ConversationLogListener;
import com.top_logic.ai.core.session.ConversationLogListenerBinding;
import com.top_logic.ai.core.session.ConversationLogReplay;
import com.top_logic.ai.core.session.Part;
import com.top_logic.ai.core.session.Turn;
import com.top_logic.ai.core.session.persist.ConversationLogSerializer;
import com.top_logic.ai.core.tools.ToolCatalog;
import com.top_logic.ai.core.tools.ToolStubs;
import com.top_logic.ai.tool.api.ToolMode;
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
		CompactionStrategy summarizeFirstTurn = (messages, target, estimator, before) -> {
			List<Message> result = new ArrayList<>();
			result.add(new CompactionMarker(UUID.randomUUID().toString(), Instant.now(), 4, before, "auto"));
			result.add(new UserMessage(UUID.randomUUID().toString(), Instant.now(),
				List.of(new TextContent("Summary.")), UserMessage.Origin.FRAMEWORK));
			result.addAll(messages.subList(4, messages.size()));
			return new CompactionResult(result, 4, before, 1, "auto");
		};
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
		FailoverConfig.Target fallback = TypedConfiguration.newConfigItem(FailoverConfig.Target.class);
		fallback.update(fallback.descriptor().getProperty(FailoverConfig.Target.MODEL), new ModelRef("claude", MODEL));
		FailoverConfig.Chain chain = TypedConfiguration.newConfigItem(FailoverConfig.Chain.class);
		chain.setName(UNAVAILABLE_MODEL);
		chain.getFallbacks().add(fallback);
		FailoverConfig failover = TypedConfiguration.newConfigItem(FailoverConfig.class);
		failover.getChains().put(chain.getName(), chain);
		ScriptedProviderOverride override = ScriptedProviderOverride.install(MODEL,
			List.of(ScriptedProviderOverride.scriptedProvider(List.of(UNAVAILABLE_MODEL)), claude()), failover);
		try {
			_model = UNAVAILABLE_MODEL;
			_provider = LLMProviderService.getInstance()
				.buildProvider(new ModelRef(ScriptedProviderOverride.PROVIDER, UNAVAILABLE_MODEL));
			conversationWithToolCalls();

			_systemPrompt = "You are another assistant.";
			assertThinkingStartsOver();
		} finally {
			override.restore();
		}
	}

	/** An entry of the Anthropic API at the test server. */
	private LLMProviderConfig.Config claude() throws Exception {
		String xml = "<provider xmlns:config='http://www.top-logic.com/ns/config/6.0'"
			+ " config:interface='" + AnthropicProviderConfig.Config.class.getName() + "'"
			+ " class='" + AnthropicProviderConfig.class.getName() + "' name='claude'"
			+ " base-url='" + _server.baseUrl() + "' models='" + MODEL + "'>"
			+ FixedSecretSource.element(AnthropicProviderConfig.Config.API_KEY, "key") + "</provider>";
		return (LLMProviderConfig.Config) TypedConfiguration.parse(CharacterContents.newContent(xml));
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
		AgentLoop loop = new AgentLoop(params, _provider, _tools);
		ConversationLogListener recorder = new ConversationLogListener(_log);
		AgentResult result;
		try (ConversationLogListenerBinding.Binding binding = ConversationLogListenerBinding.bind(recorder)) {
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
