/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent;

import static com.top_logic.ai.core.provider.anthropic.SignatureCheckingServer.Block.*;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.UUID;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.core.agent.approval.ApprovalCallback;
import com.top_logic.ai.core.agent.environment.EnvironmentFact;
import com.top_logic.ai.core.agent.environment.RunFactsBinding;
import com.top_logic.ai.core.agent.environment.UserPreferences;
import com.top_logic.ai.core.agent.subagent.SubagentJob;
import com.top_logic.ai.core.agent.subagent.SubagentJobRegistry;
import com.top_logic.ai.core.agent.subagent.SubagentJobStatus;
import com.top_logic.ai.core.agent.subagent.SubagentRegistryBinding;
import com.top_logic.ai.core.agent.subagent.SubagentWorkers;
import com.top_logic.ai.core.execution.AgentExecutionStore.MemoryKind;
import com.top_logic.ai.core.execution.AgentExecutionStore.SessionKind;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.AgentRunner;
import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.execution.model.UserMemory;
import com.top_logic.ai.core.junit.TestResources;
import com.top_logic.ai.core.memory.ByteBasedTokenEstimator;
import com.top_logic.ai.core.memory.ConversationMemory;
import com.top_logic.ai.core.memory.TruncatingStrategy;
import com.top_logic.ai.core.message.AssistantMessage;
import com.top_logic.ai.core.message.CompactionMarker;
import com.top_logic.ai.core.message.Conversation;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.UserMessage;
import com.top_logic.ai.core.model.Agent;
import com.top_logic.ai.core.model.TlAiCoreFactory;
import com.top_logic.ai.core.provider.ScriptedProviderOverride;
import com.top_logic.ai.core.provider.anthropic.SignatureCheckingServer;
import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.ai.core.security.ModelSecurity;
import com.top_logic.ai.core.security.ReadFilter;
import com.top_logic.ai.core.security.RunEntryPoint;
import com.top_logic.ai.core.security.RunPrincipal;
import com.top_logic.ai.core.security.RunSecurity;
import com.top_logic.ai.core.session.ConversationLog;
import com.top_logic.ai.core.session.ConversationLogListener;
import com.top_logic.ai.core.session.ConversationLogListenerBinding;
import com.top_logic.ai.core.session.ConversationLogReplay;
import com.top_logic.ai.core.session.Part;
import com.top_logic.ai.core.session.Turn;
import com.top_logic.ai.core.session.persist.ConversationLogSerializer;
import com.top_logic.ai.core.session.persist.messages.PersistedTurn;
import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.module.RestartException;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

/**
 * Tests that every run of a conversation sends the system prompt composed with the first one, and
 * states in its turn what is different now.
 *
 * <p>
 * The runs are recorded runs of a stored agent through the real {@link AgentFactory}, with the real
 * provider talking to a {@link SignatureCheckingServer}, which refuses a request whose thinking does
 * not fit what precedes it.
 * </p>
 *
 * @see com.top_logic.ai.core.agent.environment.ConversationPrompt
 */
public class TestConversationPromptRuns extends BasicTestCase {

	private static final String AGENT = "prompt-test-agent";

	private static final String OTHER_AGENT = "prompt-test-other-agent";

	private static final String MODEL = "claude-sonnet-5-5";

	private static final String OTHER_MODEL = "claude-opus-5-5";

	private static final EnvironmentFact PROJECT = new EnvironmentFact("Project", "Airport", true);

	private static Person anna;

	private static Person ben;

	private SignatureCheckingServer _server;

	private ScriptedProviderOverride _providers;

	private AgentSession _session;

	private ConversationLog _log;

	private Conversation _conversation;

	private List<EnvironmentFact> _facts = List.of(PROJECT);

	/** The memory that compacts the conversation, as the chat has one; <code>null</code> for none. */
	private ConversationMemory _memory;

	/** What the user says in the next run. */
	private String _question = "Question.";

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (anna == null) {
			anna = TestPerson.createPerson("prompt-anna");
			ben = TestPerson.createPerson("prompt-ben");
		}
		change(() -> {
			createAgent(AGENT, "You are a test assistant.");
			createAgent(OTHER_AGENT, "You are the other assistant.");
			for (Person account : List.of(anna, ben)) {
				account.setLanguage(Locale.ENGLISH);
				account.setTimeZone(TimeZone.getTimeZone("Pacific/Kiritimati"));
				account.tUpdateByName(UserPreferences.ATTRIBUTE, "Preference of " + account.getName() + ".");
			}
		});
		_server = SignatureCheckingServer.start();
		useModel(MODEL);
		newConversation();
	}

	@Override
	protected void tearDown() throws Exception {
		_providers.restore();
		TestResources.closeAll();
		change(() -> {
			for (String name : List.of(AGENT, OTHER_AGENT)) {
				agent(name).tDelete();
			}
		});
		super.tearDown();
	}

	/**
	 * Between the runs everything changes that the prompt states. No request is refused, all thinking
	 * is given back, the system prompt stays the same bytes, and the turn states the new values -
	 * also after the conversation is loaded from the store.
	 */
	public void testEverythingChanges() {
		run("T1");
		String prompt = systemPrompt();
		assertTrue(prompt, prompt.contains("You are a test assistant."));
		assertTrue(prompt, prompt.contains("- Project: Airport"));
		assertTrue(prompt, prompt.contains("Preference of prompt-anna."));
		assertTrue(prompt, prompt.contains("(Pacific/Kiritimati)"));
		assertEquals("", lastBlock());

		run("T2");
		assertEquals("Nothing changed.", "", lastBlock());

		change(() -> {
			agent(AGENT).setSystemPrompt("You are a reworded assistant.");
			anna.setTimeZone(TimeZone.getTimeZone("Etc/GMT+12"));
			anna.tUpdateByName(UserPreferences.ATTRIBUTE, "Use\nshort answers.");
		});
		useModel(OTHER_MODEL);
		_facts = List.of(new EnvironmentFact("Project", "Harbour", true));
		run("T3");
		assertEquals(OTHER_MODEL, _server.lastRequest().body().get("model"));
		assertEquals(List.of("T1", "T2"), _server.lastRequest().thinking());
		String block = lastBlock();
		assertTrue(block, block.contains("\nTurn: 3\n"));
		assertTrue(block, block.contains("(Etc/GMT+12)\n"));
		assertTrue(block, block.contains("\nModel: " + OTHER_MODEL + "\n"));
		assertTrue(block, block.contains("\nProject: Harbour\n"));
		assertTrue(block, block.contains("what this user asked for: Use short answers.\n"));
		assertFalse("An unchanged value is not stated: " + block, block.contains("\nLanguage:"));
		assertFalse(block, block.contains("\nUser:"));
		assertFalse(block, block.contains("reworded"));

		change(() -> anna.setLanguage(Locale.GERMAN));
		run("T4");
		assertTrue(lastBlock(), lastBlock().contains("\nSprache: Deutsch (de"));

		reload();
		run("T5");
		reload();
		run("T6");
		assertEquals(List.of("T1", "T2", "T3", "T4", "T5"), _server.lastRequest().thinking());
		assertEquals("One prompt in all requests.", List.of(prompt),
			systemPrompts());
	}

	/** A value that is the original one again is stated, because an earlier turn states another one. */
	public void testReturnedValueIsStillStated() {
		run("T1");
		useModel(OTHER_MODEL);
		run("T2");
		useModel(MODEL);
		run("T3");
		assertTrue(lastBlock(), lastBlock().contains("\nModel: " + MODEL + "\n"));
		reload();
		run("T4");
		assertTrue(lastBlock(), lastBlock().contains("\nModel: " + MODEL + "\n"));
		assertEquals(List.of("T1", "T2", "T3"), _server.lastRequest().thinking());
	}

	/** The conversation rebuilt from the store is the live one, with the blocks of changed values. */
	public void testReplayEqualsLive() {
		run("T1");
		useModel(OTHER_MODEL);
		run("T2");
		_facts = List.of();
		run("T3");
		assertTrue(lastBlock(), lastBlock().contains("\nProject: None\n"));

		List<?> live = contents();
		reload();
		assertEquals(live.toString(), contents().toString());
	}

	/**
	 * A memory written in the conversation is not stated. One the user deletes is a change; its text is
	 * not repeated, and the memories that are left are.
	 */
	public void testMemories() {
		AgentExecutionStore store = AgentExecutionStore.getInstance();
		UserMemory kept = store.createMemory(anna, MemoryKind.FACT, "Works in accounting.", null);
		UserMemory deleted = store.createMemory(anna, MemoryKind.FACT, "Has a secret hobby.", null);
		UserMemory own = null;
		try {
			AgentExecution execution = run("T1").execution();
			assertTrue(systemPrompt(), systemPrompt().contains("secret hobby"));
			own = store.createMemory(anna, MemoryKind.FEEDBACK, "Liked the table.", execution);
			run("T2");
			assertEquals("", lastBlock());

			store.deleteMemory(deleted);
			deleted = null;
			run("T3");
			String block = lastBlock();
			assertTrue(block, block.contains("\n- [Fact] Works in accounting.\n"));
			assertFalse(block, block.contains("secret hobby"));
			assertEquals(List.of("T1", "T2"), _server.lastRequest().thinking());
		} finally {
			for (UserMemory memory : new UserMemory[] { kept, deleted, own }) {
				store.deleteMemory(memory);
			}
		}
	}

	/**
	 * A run of another account gets nothing that was composed for the first one: neither the prompt nor
	 * the blocks of the earlier turns, also after a reload.
	 */
	public void testOtherAccount() {
		run("T1");
		change(() -> anna.tUpdateByName(UserPreferences.ATTRIBUTE, "Changed by prompt-anna."));
		run("T2");
		assertTrue(lastBlock(), lastBlock().contains("Changed by prompt-anna."));

		run(ben, AGENT, "B1");
		assertFalse(request(), request().contains("prompt-anna"));
		assertTrue(systemPrompt(), systemPrompt().contains("Preference of prompt-ben."));
		reload();
		run(ben, AGENT, "B2");
		assertFalse(request(), request().contains("prompt-anna"));
		assertEquals(List.of("B1"), _server.lastRequest().thinking());

		reload();
		run("T3");
		assertFalse(request(), request().contains("prompt-ben"));
		assertTrue(systemPrompt(), systemPrompt().contains("Changed by prompt-anna."));
	}

	/** Another agent gets a prompt of its own, which is the one of the conversation from then on. */
	public void testOtherAgent() {
		run("T1");
		run(anna, OTHER_AGENT, "O1");
		assertTrue(systemPrompt(), systemPrompt().contains("You are the other assistant."));
		assertFalse(systemPrompt(), systemPrompt().contains("You are a test assistant."));
		run(anna, OTHER_AGENT, "O2");
		assertEquals(List.of("O1"), _server.lastRequest().thinking());
	}

	/** Removing some turns keeps the prompt, removing all of them has the next run compose it. */
	public void testRemovedTurns() {
		run("T1");
		run("T2");
		change(() -> agent(AGENT).setSystemPrompt("You are a reworded assistant."));
		AgentExecutionStore.getInstance().truncateConversation(_session, 1);
		reload();
		run("T3");
		assertTrue(systemPrompt(), systemPrompt().contains("You are a test assistant."));
		assertEquals(List.of("T1"), _server.lastRequest().thinking());

		AgentExecutionStore.getInstance().truncateConversation(_session, 0);
		reload();
		run("T4");
		assertTrue(systemPrompt(), systemPrompt().contains("You are a reworded assistant."));
	}

	/**
	 * A compaction keeps the prompt, and the run that compacts states the changed value in the turn
	 * that is left, as every later one does, also after a reload.
	 */
	public void testCompaction() {
		// The window of the model leaves 95,000 tokens besides the reserve, the first question alone
		// has 100,000.
		_question = "x".repeat(400_000);
		run("T1");
		_question = "Question.";
		String prompt = systemPrompt();
		useModel(OTHER_MODEL);
		change(() -> agent(AGENT).setSystemPrompt("You are a reworded assistant."));
		run("T2");

		// The messages do not fit the budget of this memory, so the next run starts with a compaction.
		_memory = new ConversationMemory(_conversation, new ByteBasedTokenEstimator(), new TruncatingStrategy(),
			128_000, ConversationMemory.DEFAULT_RESERVED_TOKENS);
		run("T3");
		assertFalse("The history was compacted: " + request(), _server.lastRequest().thinking().contains("T1"));
		assertTrue(contents().toString(), _conversation.messages().stream()
			.anyMatch(message -> message instanceof CompactionMarker));
		assertStatesOtherModel(3);

		run("T4");
		assertStatesOtherModel(4);
		assertEquals(List.of("T3"), _server.lastRequest().thinking());

		_memory = null;
		reload();
		run("T5");
		assertStatesOtherModel(5);
		assertEquals(List.of("T3", "T4"), _server.lastRequest().thinking());
		assertEquals(List.of(prompt), systemPrompts());
	}

	private void assertStatesOtherModel(int turn) {
		String block = lastBlock();
		assertTrue(block, block.contains("\nTurn: " + turn + "\n"));
		assertTrue(block, block.contains("\nModel: " + OTHER_MODEL + "\n"));
	}

	/**
	 * A delegate is sent a prompt of its own, with the current values, and leaves the prompt of the
	 * conversation as it is. In a conversation, it works as a subagent in the background.
	 */
	public void testSubagent() {
		SubagentJobRegistry jobs = new SubagentJobRegistry(1);
		try {
			change(() -> agent(AGENT).setDelegations(Set.of(OTHER_AGENT)));
			run("T1");
			String prompt = systemPrompt();
			useModel(OTHER_MODEL);
			run("T2");
			String stored = AgentExecutionStore.getInstance().conversationPromptOf(_session);

			_server.answer(thinking("T3"), toolUse("c1", "delegate_to_" + OTHER_AGENT.replace('-', '_'), Map.of("task", "Look it up.")));
			_server.answer(text("Found."));
			try (SubagentRegistryBinding.Binding binding = SubagentRegistryBinding.bind(jobs)) {
				run("T4");
			}
			List<SubagentJob> started = jobs.byStatus(SubagentJobStatus.values());
			assertEquals(contents().toString(), 1, started.size());
			jobs.awaitBlocking(List.of(started.get(0).subagentId()), 30_000);
			assertEquals(SubagentJobStatus.DONE, started.get(0).status());

			List<String> others = _server.requests().stream().map(SignatureCheckingServer.Received::systemPrompt)
				.filter(text -> !text.equals(prompt)).toList();
			assertEquals(contents().toString(), 1, others.size());
			assertTrue(others.get(0), others.get(0).contains("You are the other assistant."));
			assertFalse(others.get(0), others.get(0).contains("You are a test assistant."));
			assertTrue(others.get(0), others.get(0).contains("Model: " + OTHER_MODEL));
			assertEquals(stored, AgentExecutionStore.getInstance().conversationPromptOf(_session));

			reload();
			run("T5");
			assertEquals(prompt, systemPrompt());
			assertTrue(lastBlock(), lastBlock().contains("\nModel: " + OTHER_MODEL + "\n"));
			assertTrue(_server.lastRequest().thinking().toString(),
				_server.lastRequest().thinking().containsAll(List.of("T1", "T2", "T3")));
		} finally {
			jobs.shutdown();
		}
	}

	/** A conversation without stored prompt, and one whose value cannot be read, gets one. */
	public void testMissingAndUnreadablePrompt() {
		run("T1");
		for (String stored : new String[] { null, "no json" }) {
			AgentExecutionStore.getInstance().saveConversationPrompt(_session, stored);
			run("T");
			assertTrue(AgentExecutionStore.getInstance().conversationPromptOf(_session)
				.contains("You are a test assistant."));
		}
	}

	/** The run record shows what was sent: the situation of the stored prompt. */
	public void testRunRecordShowsWhatWasSent() {
		run("T1");
		useModel(OTHER_MODEL);
		AgentExecution second = run("T2").execution();
		HistoryUtils.updateSessionRevision();
		String environment = second.getEnvironment();
		assertTrue(environment, environment.contains("Model: " + MODEL));
		assertTrue(systemPrompt(), systemPrompt().contains(environment));
	}

	/** A run that nobody continues stores nothing and is not told about a block it does not send. */
	public void testRunOfItsOwn() {
		run("T1");
		assertTrue(systemPrompt(), systemPrompt().contains("Live state:"));
		newConversation();
		execute(anna, AGENT, "S1", false);
		assertFalse(systemPrompt(), systemPrompt().contains("Live state:"));
		assertNull(AgentExecutionStore.getInstance().conversationPromptOf(_session));
	}

	/**
	 * The owner may read the session, but not its prompt: the instructions of the agent are no business
	 * of a user.
	 */
	public void testTheOwnerMayNotReadThePrompt() {
		run("T1");
		HistoryUtils.updateSessionRevision();
		Map<String, Object> attributes = ThreadContext.<Map<String, Object>, RuntimeException, RuntimeException>
			withSecurityChecks(true, () -> TLContextManager.inPersonContext(anna,
				() -> ReadFilter.forSecurity(ModelSecurity.forAccount(anna)).attributesOf(_session)));
		assertTrue(attributes.toString(), attributes.containsKey(AgentSession.TITLE_ATTR));
		assertFalse(attributes.containsKey(AgentSession.CONVERSATION_PROMPT_ATTR));
	}

	/** Makes the given model the one of the application, which the agents use, as an administrator does. */
	private void useModel(String model) {
		try {
			if (_providers != null) {
				_providers.restore();
			}
			_providers = ScriptedProviderOverride.install(model,
				List.of(_server.providerConfig(MODEL + "," + OTHER_MODEL, "")), null);
		} catch (ConfigurationException | RestartException ex) {
			throw new AssertionError(ex);
		}
	}

	private void newConversation() {
		_session = AgentExecutionStore.getInstance().createSession(SessionKind.CHAT, anna, "Prompt test");
		HistoryUtils.updateSessionRevision();
		_log = new ConversationLog();
		_conversation = new Conversation();
	}

	/** Goes on with the conversation as the store has it. */
	private void reload() {
		HistoryUtils.updateSessionRevision();
		AgentExecutionStore store = AgentExecutionStore.getInstance();
		List<PersistedTurn> turns = new ArrayList<>();
		for (AgentExecution execution : store.executionsOf(_session)) {
			turns.addAll(store.readTurns(execution));
		}
		_log = ConversationLogSerializer.fromDtos(turns);
		_conversation = new Conversation();
		ConversationLogReplay.appendHistory(_log, _conversation);
	}

	private AgentRunner.RecordedRun run(String thinking) {
		return run(anna, AGENT, thinking);
	}

	private AgentRunner.RecordedRun run(Person account, String agent, String thinking) {
		return execute(account, agent, thinking, true);
	}

	/** Sends a message, which the model answers with the given thinking. No request may be refused. */
	private AgentRunner.RecordedRun execute(Person account, String agent, String thinking, boolean continued) {
		_server.answer(thinking(thinking), text("Answer."));
		Turn turn = _log.startTurn();
		turn.setUserParts(List.of(new Part.TextPart(UUID.randomUUID().toString(), Instant.now(), _question)));
		_conversation.add(new UserMessage(UUID.randomUUID().toString(), Instant.now(),
			List.of(new TextContent(_question))));
		HistoryUtils.updateSessionRevision();
		AgentRunner.RecordedRun result = TLContextManager.inPersonContext(account, () -> {
			CancellationToken token = new CancellationToken();
			ToolContext context = new ToolContext(
				RunSecurity.contextFor(new RunPrincipal(account, RunEntryPoint.SCRIPT, false, null, null)),
				ApprovalCallback.AUTO_APPROVE, new TransactionScope(token), token);
			ConversationLogListener recorder = new ConversationLogListener(_log);
			try (ConversationLogListenerBinding.Binding log = ConversationLogListenerBinding.bind(recorder);
					RunFactsBinding.Binding facts = RunFactsBinding.bind(_facts, _log.turns().size())) {
				return continued
					? AgentRunner.runTurn(agent, _conversation, _memory, context, recorder, null, _log, _session, null)
					: AgentRunner.run(agent, _conversation, _memory, context, recorder, null, _log, _session, null,
						null);
			}
		});
		assertNull(_server.lastRequest().error());
		assertEquals(result.result().errorMessage(), StopReason.COMPLETE, result.result().stopReason());
		return result;
	}

	/** The different system prompts of all requests. */
	private List<String> systemPrompts() {
		return _server.requests().stream().map(SignatureCheckingServer.Received::systemPrompt).distinct().toList();
	}

	private String request() {
		return _server.lastRequest().body().toString();
	}

	private String systemPrompt() {
		return _server.lastRequest().systemPrompt();
	}

	private String lastBlock() {
		return _server.lastRequest().turnContext();
	}

	/** What the messages of the conversation say. */
	private List<?> contents() {
		return _conversation.messages().stream().map(message -> switch (message) {
			case UserMessage user -> user.content();
			case AssistantMessage answer -> answer.content();
			default -> message;
		}).toList();
	}

	private static void createAgent(String name, String systemPrompt) {
		Agent agent = TlAiCoreFactory.getInstance().createAgent();
		agent.setName(name);
		agent.setSystemPrompt(systemPrompt);
	}

	private static Agent agent(String name) {
		return AgentDefinitionQuery.getInstance().findStoredAgent(name, ModelSecurity.UNCHECKED);
	}

	private static void change(Runnable change) {
		HistoryUtils.updateSessionRevision();
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			change.run();
			tx.commit();
		}
		HistoryUtils.updateSessionRevision();
	}

	/** The services of an agent run, and those of the conversations and of their access policy. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestConversationPromptRuns.class),
				ModelService.Module.INSTANCE,
				AccessManager.Module.INSTANCE,
				SecurityConfigurationService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE,
				SubagentWorkers.Module.INSTANCE,
				AiToolAccessService.Module.INSTANCE,
				AgentApplicationService.Module.INSTANCE,
				AgentPolicyService.Module.INSTANCE,
				TopLogicAgentDefinitions.Module.INSTANCE,
				AgentRuntimeService.Module.INSTANCE));
	}
}
