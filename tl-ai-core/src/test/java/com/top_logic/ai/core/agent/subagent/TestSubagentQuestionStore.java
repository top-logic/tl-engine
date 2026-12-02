/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent.subagent;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.ai.core.agent.AgentLoop;
import com.top_logic.ai.core.agent.AgentParams;
import com.top_logic.ai.core.agent.SecurityContext;
import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.agent.TransactionScope;
import com.top_logic.ai.core.agent.approval.ApprovalCallback;
import com.top_logic.ai.core.agent.approval.InteractionAsker;
import com.top_logic.ai.core.agent.approval.UserInteractionRequest;
import com.top_logic.ai.core.agent.approval.UserInteractionStore;
import com.top_logic.ai.core.agent.approval.UserInteractionStoreBinding;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore.InteractionResponderKind;
import com.top_logic.ai.core.execution.AgentExecutionStore.SessionKind;
import com.top_logic.ai.core.execution.WaitingRun;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.interaction.Answer;
import com.top_logic.ai.core.interaction.Interactions;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.ai.core.message.ToolCall;
import com.top_logic.ai.core.provider.LLMProvider;
import com.top_logic.ai.core.provider.ProviderException;
import com.top_logic.ai.core.provider.ScriptedModel;
import com.top_logic.ai.core.provider.ScriptedModel.Reply;
import com.top_logic.ai.core.tools.ToolCatalog;
import com.top_logic.ai.core.tools.interaction.AskUserTool;
import com.top_logic.ai.core.tools.interaction.DelegationTool;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.util.model.ModelService;

/**
 * A background subagent asks the user through its job's own store, which outlives the turn that
 * started it and names the subagent (issue #695).
 *
 * <p>
 * The child thread used to carry the starting turn's store over, so a question asked after that turn
 * ended waited where the chat no longer looked, and nobody could see who asked.
 * </p>
 */
public class TestSubagentQuestionStore extends BasicTestCase {

	private static final String MODEL = "test-model";

	private static final TokenUsage USAGE = new TokenUsage(100, 50, 0, 0, 0);

	/** The person of the run; the subagent's question is addressed to her. */
	private static Person anna;

	private SubagentJobRegistry _registry;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (anna == null) {
			anna = TestPerson.createPerson("anna-asked-by-a-subagent");
		}
		_registry = new SubagentJobRegistry(2);
	}

	@Override
	protected void tearDown() throws Exception {
		_registry.shutdown();
		super.tearDown();
	}

	/** The question waits in the job's store, names the child, and the answer lets it finish. */
	public void testAChildAsksThroughItsJobsStore() throws Exception {
		UserInteractionStore leadStore = new UserInteractionStore();
		SubagentJob job = spawnAskingChild(leadStore);

		UserInteractionRequest question = awaitQuestion(job);
		assertEquals(new InteractionAsker(job.subagentId(), "worker"), question.getAskedBy());
		assertFalse("Nothing may wait in the store of the turn that started the child.",
			leadStore.hasPending());

		assertTrue(Interactions.answer(question.getId(), anna, new Answer.Reply("Nordics", null)));

		awaitTerminal(job);
		assertEquals(SubagentJobStatus.DONE, job.status());
		assertEquals("done with Nordics", job.result().finalText());
	}

	/**
	 * A child of a run whose questions the calling agent of an A2A run answers has nobody to ask: the
	 * calling agent answers only through the task of the lead run, which the detached child cannot
	 * reach. Its question is answered at once and stored for nobody.
	 */
	public void testAChildOfAnA2ARunAsksNobody() throws Exception {
		UserInteractionStore callerStore = new UserInteractionStore() {
			@Override
			public InteractionResponderKind responderKind() {
				return InteractionResponderKind.A2A_CALLER;
			}
		};
		Set<String> pendingBefore = WaitingRun.pendingIdsFor(anna);
		SubagentJob job = spawnAskingChild(callerStore);

		awaitTerminal(job);
		assertEquals(SubagentJobStatus.DONE, job.status());
		assertEquals("done", job.result().finalText());
		assertFalse(job.interactionStore().hasPending());
		assertEquals("Nothing waits for the account of the run.", pendingBefore, WaitingRun.pendingIdsFor(anna));
	}

	/** Cancelling the child still ends its wait, as before. */
	public void testCancellingTheChildEndsTheWait() throws Exception {
		SubagentJob job = spawnAskingChild(new UserInteractionStore());
		awaitQuestion(job);

		_registry.cancelAll();

		awaitTerminal(job);
		assertEquals(SubagentJobStatus.CANCELLED, job.status());
		assertFalse(job.interactionStore().hasPending());
	}

	/** The listener hears the job start and end, once each. */
	public void testTheListenerHearsStartAndEnd() throws Exception {
		AtomicInteger started = new AtomicInteger();
		AtomicInteger finished = new AtomicInteger();
		_registry.addListener(new SubagentJobRegistry.Listener() {
			@Override
			public void started(SubagentJob job) {
				started.incrementAndGet();
			}

			@Override
			public void finished(SubagentJob job) {
				finished.incrementAndGet();
			}
		});
		SubagentJob job = spawnAskingChild(new UserInteractionStore());
		awaitQuestion(job);
		assertEquals(1, started.get());
		assertEquals(0, finished.get());

		_registry.cancelAll();
		awaitTerminal(job);
		long deadline = System.currentTimeMillis() + 5_000;
		while (finished.get() == 0 && System.currentTimeMillis() < deadline) {
			Thread.sleep(10);
		}
		assertEquals(1, finished.get());
	}

	/**
	 * Spawns a child that calls {@code askUser} and then answers with what it was told, from a
	 * "turn" whose store is the given one - which is then over.
	 */
	private SubagentJob spawnAskingChild(UserInteractionStore leadStore) {
		AtomicInteger calls = new AtomicInteger();
		LLMProvider provider = new ScriptedModel((request, turn) -> {
			int idx = calls.getAndIncrement();
			if (idx == 0) {
				return Reply.of(new ToolCall("q1", "askUser",
					"{\"question\":\"Which region?\",\"header\":\"Clarify\",\"type\":\"text\"}")).withUsage(USAGE);
			}
			if (idx == 1) {
				String answer = String.valueOf(request.messages());
				return Reply.text(answer.contains("Nordics") ? "done with Nordics" : "done").withUsage(USAGE);
			}
			throw new ProviderException(ProviderException.Kind.INVALID_REQUEST, 400, "no more");
		});
		ToolCatalog tools = new ToolCatalog();
		tools.register(new AskUserTool());
		tools.freeze();
		AgentLoop child = new AgentLoop(new AgentParams(MODEL, "child", AgentParams.DEFAULT_MAX_TURNS,
			AgentParams.DEFAULT_MAX_OUTPUT_TOKENS), provider, tools);
		DelegationTool spawn = new DelegationTool("delegate_to_worker", "worker", "worker", "lead",
			(name, security) -> child);

		CancellationToken token = new CancellationToken();
		ToolContext lead = new ToolContext(SecurityContext.UNRESTRICTED, ApprovalCallback.AUTO_APPROVE,
			new TransactionScope(token), token);
		// A recorded run of a person: a question is asked only when it can be stored for her.
		AgentExecutionStore executions = AgentExecutionStore.getInstance();
		AgentSession session = executions.createSession(SessionKind.CHAT, anna, "subagent-asks");
		lead.executionHandle().set(executions.beginExecution(session, "lead-" + System.nanoTime(), "lead", null,
			null, null));
		try (SubagentRegistryBinding.Binding registry = SubagentRegistryBinding.bind(_registry);
				UserInteractionStoreBinding.Binding store = UserInteractionStoreBinding.bind(leadStore)) {
			spawn.execute(Map.of("task", "research X"), lead);
		}
		return _registry.byStatus(SubagentJobStatus.values()).get(0);
	}

	private static UserInteractionRequest awaitQuestion(SubagentJob job) throws InterruptedException {
		long deadline = System.currentTimeMillis() + 20_000;
		while (!job.interactionStore().hasPending() && System.currentTimeMillis() < deadline) {
			Thread.sleep(10);
		}
		assertTrue("The child's question must wait in its job's store.", job.interactionStore().hasPending());
		return job.interactionStore().getPendingRequests().get(0);
	}

	private static void awaitTerminal(SubagentJob job) throws InterruptedException {
		long deadline = System.currentTimeMillis() + 20_000;
		while (!job.status().isTerminal() && System.currentTimeMillis() < deadline) {
			Thread.sleep(10);
		}
		assertTrue("The child must have ended.", job.status().isTerminal());
	}

	/** */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestSubagentQuestionStore.class),
				ModelService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE,
				SubagentWorkers.Module.INSTANCE));
	}
}
