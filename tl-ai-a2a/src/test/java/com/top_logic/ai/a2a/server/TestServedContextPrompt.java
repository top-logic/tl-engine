/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.a2a.server;

import static com.top_logic.ai.core.provider.anthropic.SignatureCheckingServer.Block.*;

import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.a2a.protocol.TaskState;
import com.top_logic.ai.core.agent.AgentApplicationService;
import com.top_logic.ai.core.agent.AgentDefinitionQuery;
import com.top_logic.ai.core.agent.AgentPolicyService;
import com.top_logic.ai.core.agent.AgentRuntimeService;
import com.top_logic.ai.core.agent.TopLogicAgentDefinitions;
import com.top_logic.ai.core.junit.TestResources;
import com.top_logic.ai.core.model.Agent;
import com.top_logic.ai.core.model.TlAiCoreFactory;
import com.top_logic.ai.core.provider.ScriptedProviderOverride;
import com.top_logic.ai.core.provider.anthropic.SignatureCheckingServer;
import com.top_logic.ai.core.security.ModelSecurity;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;

/**
 * Tests that the tasks of one A2A context are one conversation: each sends the system prompt of the
 * first one, and states in its turn what is different now.
 *
 * @see com.top_logic.ai.core.agent.environment.ConversationPrompt
 */
public class TestServedContextPrompt extends BasicTestCase {

	private static final String AGENT = "served-prompt-agent";

	private static final String CONTEXT = "ctx-prompt";

	private static final String MODEL = "claude-sonnet-5-5";

	private static final String OTHER_MODEL = "claude-opus-5-5";

	private static Person caller;

	private SignatureCheckingServer _server;

	private ScriptedProviderOverride _providers;

	private AgentRunBackend _backend;

	private int _tasks;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (caller == null) {
			caller = TestPerson.createPerson("a2a-prompt-caller");
		}
		change(() -> {
			Agent agent = TlAiCoreFactory.getInstance().createAgent();
			agent.setName(AGENT);
			agent.setSystemPrompt("You are a served assistant.");
			caller.setLanguage(Locale.ENGLISH);
			caller.setTimeZone(TimeZone.getTimeZone("Pacific/Kiritimati"));
		});
		_server = SignatureCheckingServer.start();
		useModel(MODEL);
		startBackend();
	}

	@Override
	protected void tearDown() throws Exception {
		ServedRuns.stop(_backend);
		_providers.restore();
		TestResources.closeAll();
		change(() -> agent().tDelete());
		super.tearDown();
	}

	/**
	 * Date, model and the prompt of the agent change after the first task. Every later task sends the
	 * prompt of the first one, states the new values and counts the turns on, also on a backend that
	 * restored the context, as after a restart of the application.
	 */
	public void testContextOverSeveralTasks() throws Exception {
		runTask("T1");
		String prompt = _server.lastRequest().systemPrompt();
		assertTrue(prompt, prompt.contains("You are a served assistant."));
		assertTrue(prompt, prompt.contains("(Pacific/Kiritimati)"));
		assertEquals("", _server.lastRequest().turnContext());

		useModel(OTHER_MODEL);
		change(() -> {
			agent().setSystemPrompt("You are a reworded assistant.");
			// Always another day than in the zone before.
			caller.setTimeZone(TimeZone.getTimeZone("Etc/GMT+12"));
		});
		runTask("T2");
		assertStatesChanges(2, List.of("T1"));
		runTask("T3");
		assertStatesChanges(3, List.of("T1", "T2"));

		restart();
		runTask("T4");
		assertStatesChanges(4, List.of("T1", "T2", "T3"));
		runTask("T5");
		assertStatesChanges(5, List.of("T1", "T2", "T3", "T4"));
		restart();
		runTask("T6");
		assertStatesChanges(6, List.of("T1", "T2", "T3", "T4", "T5"));

		assertEquals("One prompt in all requests.", List.of(prompt),
			_server.requests().stream().map(SignatureCheckingServer.Received::systemPrompt).distinct().toList());
	}

	private void assertStatesChanges(int turn, List<String> thinking) {
		String block = _server.lastRequest().turnContext();
		assertTrue(block, block.contains("\nTurn: " + turn + "\n"));
		assertTrue(block, block.contains("\nModel: " + OTHER_MODEL + "\n"));
		// The line of the time names the zone as well; the date is the second one.
		assertEquals(block, 3, block.split("\\(Etc/GMT\\+12\\)", -1).length);
		assertFalse(block, block.contains("reworded"));
		assertEquals(OTHER_MODEL, _server.lastRequest().body().get("model"));
		assertEquals(thinking, _server.lastRequest().thinking());
	}

	/** Sends a task, which the model answers with the given thinking. No request may be refused. */
	private void runTask(String thinking) throws Exception {
		_server.answer(thinking(thinking), text("Answer."));
		int requests = _server.requests().size();
		A2ATask task = ServedRuns.runTask(_backend, caller, CONTEXT, "prompt-task-" + ++_tasks);
		assertEquals(task.toJson(null).toString(), TaskState.COMPLETED, task.state());
		assertEquals(requests + 1, _server.requests().size());
		assertNull(_server.lastRequest().error());
	}

	/** Goes on with a backend that knows the context only from the store. */
	private void restart() throws Exception {
		ServedRuns.stop(_backend);
		startBackend();
	}

	private void startBackend() throws Exception {
		_backend = new AgentRunBackend(ServedRuns.service(null, AGENT));
	}

	private void useModel(String model) throws Exception {
		if (_providers != null) {
			_providers.restore();
		}
		_providers = ScriptedProviderOverride.install(model,
			List.of(_server.providerConfig(MODEL + "," + OTHER_MODEL, "")), null);
	}

	private static Agent agent() {
		return AgentDefinitionQuery.getInstance().findStoredAgent(AGENT, ModelSecurity.UNCHECKED);
	}

	private static void change(Runnable change) {
		HistoryUtils.updateSessionRevision();
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			change.run();
			tx.commit();
		}
		HistoryUtils.updateSessionRevision();
	}

	/**
	 * The suite, with the services the backend and the runs of an agent need.
	 */
	public static Test suite() {
		return ServedRuns.suite(TestServedContextPrompt.class,
			AgentApplicationService.Module.INSTANCE,
			AgentPolicyService.Module.INSTANCE,
			TopLogicAgentDefinitions.Module.INSTANCE,
			AgentRuntimeService.Module.INSTANCE);
	}
}
