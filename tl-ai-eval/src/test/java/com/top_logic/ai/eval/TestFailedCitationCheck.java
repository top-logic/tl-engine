/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.eval;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.agent.AgentApplicationService;
import com.top_logic.ai.core.agent.AgentLoop;
import com.top_logic.ai.core.agent.AgentParams;
import com.top_logic.ai.core.agent.AgentPolicyService;
import com.top_logic.ai.core.agent.AgentRuntimeService;
import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.agent.TopLogicAgentDefinitions;
import com.top_logic.ai.core.agent.subagent.SubagentWorkers;
import com.top_logic.ai.core.execution.AgentEnvironment;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore.SessionKind;
import com.top_logic.ai.core.execution.AgentRunner;
import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.message.Conversation;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.UserMessage;
import com.top_logic.ai.core.provider.LLMProviderService;
import com.top_logic.ai.core.provider.ScriptedModel;
import com.top_logic.ai.core.provider.ScriptedModel.Reply;
import com.top_logic.ai.core.provider.ScriptedProvider;
import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.ai.core.session.ConversationLog;
import com.top_logic.ai.core.session.Part;
import com.top_logic.ai.core.session.Turn;
import com.top_logic.ai.core.tools.ToolCatalog;
import com.top_logic.ai.tool.api.registry.ToolRegistryService;
import com.top_logic.basic.sched.SchedulerService;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

/**
 * When the check of the links of an answer fails after the run, {@link AgentRunner} finishes the
 * record of the run nevertheless: it does not stay at work forever.
 */
public class TestFailedCitationCheck extends BasicTestCase {

	private static final String AGENT = "Eval_Scripted";

	/** The check drops the link to an object the run has not read, which updates the answer. */
	private static final String ANSWER = "[Dora](tl:Person:does-not-exist) is missing.";

	private static final String FAILURE = "The answer cannot be updated.";

	/** An agent that is run by its name. */
	public void testNamedAgent() throws Exception {
		ScriptedProvider.install((request, turn) -> Reply.text(ANSWER));
		assertRecordIsFinished((conversation, context, log, session) -> AgentRunner.run(AGENT, conversation, null,
			context, null, null, log, session, null));
	}

	/** A loop the caller has built. */
	public void testPreparedLoop() throws Exception {
		ToolCatalog tools = new ToolCatalog();
		tools.freeze();
		AgentLoop loop = new AgentLoop(new AgentParams("test-model", "You are a test assistant.",
			AgentParams.DEFAULT_MAX_TURNS, AgentParams.DEFAULT_MAX_OUTPUT_TOKENS),
			new ScriptedModel((request, turn) -> Reply.text(ANSWER)), tools);
		assertRecordIsFinished((conversation, context, log, session) -> AgentRunner.run(loop, AGENT, conversation,
			context, null, log, session, null));
	}

	private interface Run {
		void run(Conversation conversation, ToolContext context, ConversationLog log, AgentSession session);
	}

	private static void assertRecordIsFinished(Run run) {
		Person root = PersonManager.getManager().getRoot();
		AgentExecutionStore store = AgentExecutionStore.getInstance();
		AgentSession session = store.createSession(SessionKind.BACKGROUND, root, "TestFailedCitationCheck");
		TLContextManager.inPersonContext(root, () -> {
			ToolContext context = ToolContext.forCurrentUser();
			Conversation conversation = new Conversation();
			conversation.add(new UserMessage(UUID.randomUUID().toString(), Instant.now(),
				List.of(new TextContent("Who is missing?"))));
			try (AgentEnvironment env = AgentEnvironment.openEphemeral()) {
				ConversationLog log = env.logListener().log();
				log.addObserver(new FailingUpdate());
				run.run(conversation, context, log, session);
				fail("The check of the answer did not fail.");
			} catch (IllegalStateException ex) {
				assertEquals(FAILURE, ex.getMessage());
			} finally {
				context.transaction().close();
			}
		});

		HistoryUtils.updateSessionRevision();
		List<AgentExecution> executions = store.executionsOf(session);
		assertEquals(1, executions.size());
		AgentExecution execution = executions.get(0);
		assertEquals("The run itself had ended.", "COMPLETE", execution.getStatus().getName());
		assertNotNull(execution.getEndedAt());
	}

	/** Fails when the text of an answer is replaced, which only the check of its links does. */
	private static final class FailingUpdate implements ConversationLog.Observer {

		@Override
		public void onTurnStarted(Turn turn) {
			// Not of interest.
		}

		@Override
		public void onTurnCompleted(Turn turn) {
			// Not of interest.
		}

		@Override
		public void onPartAdded(Turn turn, Part part) {
			// Not of interest.
		}

		@Override
		public void onPartUpdated(Turn turn, Part part) {
			if (part instanceof Part.TextPart) {
				throw new IllegalStateException(FAILURE);
			}
		}
	}

	/** The suite, on the services a run passes through. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestFailedCitationCheck.class),
				ModelService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE,
				ToolRegistryService.Module.INSTANCE,
				TopLogicAgentDefinitions.Module.INSTANCE,
				AiToolAccessService.Module.INSTANCE,
				LLMProviderService.Module.INSTANCE,
				AgentRuntimeService.Module.INSTANCE,
				AgentApplicationService.Module.INSTANCE,
				AgentPolicyService.Module.INSTANCE,
				SubagentWorkers.Module.INSTANCE,
				SchedulerService.Module.INSTANCE));
	}
}
