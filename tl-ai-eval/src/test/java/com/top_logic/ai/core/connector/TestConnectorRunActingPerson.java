/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.connector;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.core.agent.AgentApplicationService;
import com.top_logic.ai.core.agent.AgentPolicyService;
import com.top_logic.ai.core.agent.AgentRuntimeService;
import com.top_logic.ai.core.agent.TopLogicAgentDefinitions;
import com.top_logic.ai.core.agent.subagent.SubagentWorkers;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore.ExecutionStatus;
import com.top_logic.ai.core.execution.WaitingRun;
import com.top_logic.ai.core.interaction.Answer;
import com.top_logic.ai.core.interaction.Interactions;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.ToolCall;
import com.top_logic.ai.core.provider.LLMProviderService;
import com.top_logic.ai.core.provider.ProviderRequest;
import com.top_logic.ai.core.provider.ScriptedModel.Reply;
import com.top_logic.ai.core.provider.ScriptedProvider;
import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.ai.tool.api.registry.ToolRegistryService;
import com.top_logic.basic.sched.SchedulerService;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.util.ActingPerson;
import com.top_logic.util.model.ModelService;

/**
 * A run that a connector starts acts in other systems for the person whom the connector proved, as
 * a run that the person started in their window does: also in its detached subagent, and until
 * their account is locked.
 */
public class TestConnectorRunActingPerson extends BasicTestCase {

	private static final String TASK = "Count the open tickets of project Alpha.";

	/** The {@link ActingPerson} at each call of the model. */
	private static final List<Optional<Person>> ACTING = Collections.synchronizedList(new ArrayList<>());

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		ACTING.clear();
	}

	/** The run and the subagent it spawns act for the person. */
	public void testTheRunAndItsSubagentActForThePerson() throws Exception {
		ScriptedProvider.install(TestConnectorRunActingPerson::spawnsAndReports);
		Person root = PersonManager.getManager().getRoot();
		RecordingListener listener = new RecordingListener();

		ConnectorRun.start(new ConnectorRun.Request("test-chat", root, "Eval_Lead", null,
			"acting-" + UUID.randomUUID(), "Find out how many open tickets project Alpha has."), listener);

		ConnectorRun.Outcome outcome = listener.outcome();
		assertEquals(outcome.errorMessage(), ExecutionStatus.COMPLETE, outcome.status());
		assertEquals("The lead and its subagent asked the model.", 4, ACTING.size());
		assertEquals(Set.of(Optional.of(root)), Set.copyOf(ACTING));
	}

	/**
	 * Once the account of the person is locked, the run acts for nobody, and their answer to a
	 * request of the run is refused.
	 *
	 * <p>
	 * The model locks the account in its second call, after the person answered the first question,
	 * and asks a second question. The lock is made on the thread of the run, so that it is in place
	 * before the run reads the acting person again.
	 * </p>
	 */
	public void testALockedPersonIsNoActingPersonAnyMore() throws Exception {
		Person person = TestPerson.createPerson("connector-acting-" + UUID.randomUUID());
		ScriptedProvider.install((request, turn) -> {
			if (turn == 1) {
				setLocked(person, true);
			}
			ACTING.add(Optional.ofNullable(ActingPerson.handOver()));
			if (turn >= 2) {
				return Reply.text("Thanks.");
			}
			return Reply.of(new ToolCall("call-ask-" + UUID.randomUUID(), "askUser",
				"{\"question\": \"Which project?\", \"header\": \"Clarify\", \"type\": \"text\"}"));
		});
		RecordingListener listener = new RecordingListener();
		ConnectorRun run = ConnectorRun.start(new ConnectorRun.Request("test-chat", person, "Eval_Connector", null,
			"locked-" + UUID.randomUUID(), "Open the project."), listener);
		try {
			ConnectorRun.WaitingRequest first = listener.nextWaiting();
			assertTrue(Interactions.answer(first.requestId(), person, new Answer.Reply("Alpha", null)));

			ConnectorRun.WaitingRequest second = listener.nextWaiting();
			assertFalse("A locked account answers nothing.",
				Interactions.answer(second.requestId(), person, new Answer.Reply("Beta", null)));
			assertTrue("The request still waits.", WaitingRun.isPendingFor(person, second.requestId()));
			assertEquals("Before the lock the run acts for the person, after it for nobody.",
				List.of(Optional.of(person), Optional.empty()), List.copyOf(ACTING));
		} finally {
			assertTrue(run.stop(PersonManager.getManager().getRoot()));
			assertEquals(ExecutionStatus.CANCELLED, listener.outcome().status());
		}
	}

	private static void setLocked(Person account, boolean locked) {
		ThreadContext.inSystemContext(TestConnectorRunActingPerson.class, () -> {
			try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
				account.setLocked(locked);
				tx.commit();
			}
		});
	}

	/** The lead spawns, waits, and reports; the subagent answers its task at once. */
	private static Reply spawnsAndReports(ProviderRequest request, int turn) {
		ACTING.add(Optional.ofNullable(ActingPerson.handOver()));
		if (String.valueOf(request.messages().get(0)).contains(TASK)) {
			return Reply.of(new TextContent("Project Alpha has 3 open tickets."));
		}
		switch (turn) {
			case 0:
				return Reply.of(new ToolCall("call-spawn", "spawn_subagent",
					"{\"agent\": \"Eval_Scripted\", \"task\": \"" + TASK + "\"}"));
			case 1:
				return Reply.of(new ToolCall("call-wait", "wait_for_subagent", "{}"));
			default:
				return Reply.of(new TextContent("The subagent reported back."));
		}
	}

	/** The suite, on the services a run passes through and the model-based security of the runs. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestConnectorRunActingPerson.class),
				ModelService.Module.INSTANCE,
				AccessManager.Module.INSTANCE,
				SecurityConfigurationService.Module.INSTANCE,
				SchedulerService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE,
				ToolRegistryService.Module.INSTANCE,
				TopLogicAgentDefinitions.Module.INSTANCE,
				AiToolAccessService.Module.INSTANCE,
				LLMProviderService.Module.INSTANCE,
				AgentRuntimeService.Module.INSTANCE,
				AgentApplicationService.Module.INSTANCE,
				AgentPolicyService.Module.INSTANCE,
				SubagentWorkers.Module.INSTANCE));
	}
}
