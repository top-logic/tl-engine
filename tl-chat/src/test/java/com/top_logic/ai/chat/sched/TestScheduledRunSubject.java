/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.sched;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.chat.history.ChatHistoryService;
import com.top_logic.ai.chat.layout.ScriptedModel;
import com.top_logic.ai.chat.sched.TestScheduledAgentRun.ProbeTask;
import com.top_logic.ai.core.agent.AgentApplicationService;
import com.top_logic.ai.core.agent.AgentFactory;
import com.top_logic.ai.core.agent.AgentPolicyService;
import com.top_logic.ai.core.agent.AgentRuntimeService;
import com.top_logic.ai.core.agent.TopLogicAgentDefinitions;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore.SessionKind;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.message.ContentPart;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.provider.LLMProviderService;
import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.ai.core.security.ReadFilter;
import com.top_logic.ai.tool.api.registry.ToolRegistryService;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLObject;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.util.model.ModelService;
import com.top_logic.util.sched.task.result.TaskResult.ResultType;

/**
 * The {@code subject-expression} of an {@link AgentTask}: the run is about the object it computes,
 * if the agent account of the run may read it. The recorded session never gets the subject.
 *
 * <p>
 * The run goes the whole way through the chat to a scripted model, which records the system prompt
 * it is sent. The subjects are conversations; under the access policy shipped for conversations,
 * only their owner may read them.
 * </p>
 */
public class TestScheduledRunSubject extends BasicTestCase {

	/** The agent of the test application that runs on the scripted model. */
	private static final String AGENT = "TestChatPlanner";

	/** The login name of the agent account that the test application links to {@link #AGENT}. */
	private static final String AGENT_ACCOUNT = "test-chat-planner-account";

	private static Person account;

	private static Person other;

	/** The system prompts the scripted model was sent, in order. */
	private final List<String> _systemPrompts = new CopyOnWriteArrayList<>();

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (account == null) {
			account = Person.byName(AGENT_ACCOUNT);
			if (account == null) {
				account = TestPerson.createPerson(AGENT_ACCOUNT);
			}
			ThreadContext.inSystemContext(TestScheduledRunSubject.class, () -> {
				try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
					account.tSetDataBoolean(Person.AGENT_ACCOUNT_ATTR, true);
					tx.commit();
				}
			});
			other = TestPerson.createPerson("subject-task-other");
		}
		ScriptedModel.install((request, turn) -> {
			_systemPrompts.add(request.systemPrompt());
			return List.<ContentPart> of(new TextContent("Done."));
		});
	}

	/**
	 * The run is about the object the expression computes: the model reads it. The recorded session
	 * stays without a subject: a role rule over the subject of a session would otherwise show the
	 * transcript of the run, which acts as the agent account, to each reader of the object.
	 */
	public void testReadableSubjectReachesTheRunButNotTheSession() throws Exception {
		AgentSession subject = conversation(account, "readable-task-subject");

		ProbeTask task = task("readable-task-subject");
		task.drive();

		assertFalse("The model was not asked.", _systemPrompts.isEmpty());
		assertTrue("The environment block names the subject: " + _systemPrompts.get(0),
			_systemPrompts.get(0).contains("- " + AgentFactory.SUBJECT_FACT + ": " + ReadFilter.identityJson(subject)));
		assertNull("The session of a scheduled run is about the subject of the run.",
			recordedSession().getSubject());
	}

	/** A subject the agent account may not read reaches neither the model nor the session. */
	public void testUnreadableSubjectIsNamedNowhere() throws Exception {
		conversation(other, "unreadable-task-subject");

		ProbeTask task = task("unreadable-task-subject");
		task.drive();

		assertFalse("The model was not asked.", _systemPrompts.isEmpty());
		assertFalse("The environment block names a subject the account may not read: " + _systemPrompts.get(0),
			_systemPrompts.get(0).contains("- " + AgentFactory.SUBJECT_FACT + ":"));
		assertNull("The session is about a subject the account may not read.", recordedSession().getSubject());
	}

	/** An expression that computes several objects names no subject, and the task ends with an error. */
	public void testSeveralObjectsAreAnError() throws Exception {
		conversation(account, "twice-task-subject");
		conversation(account, "twice-task-subject");

		ProbeTask task = task("twice-task-subject");
		task.drive();

		assertEquals(ResultType.ERROR, task.getLog().getLastResult().getResultType());
		assertTrue("Nothing is sent for a task whose subject is not one object.", _systemPrompts.isEmpty());
	}

	/** A conversation of the given account with the given title, which the task's expression finds. */
	private static AgentSession conversation(Person owner, String title) {
		AgentSession session = AgentExecutionStore.getInstance().createSession(SessionKind.CHAT, owner, title);
		HistoryUtils.updateSessionRevision();
		return session;
	}

	/**
	 * A task of {@link #AGENT}, which runs as its agent account {@link #account}, about the
	 * conversations with the given title.
	 */
	private static ProbeTask task(String subjectTitle) throws Exception {
		String xml = "<task xmlns:config='http://www.top-logic.com/ns/config/6.0'"
			+ " config:interface='" + AgentTask.Config.class.getName() + "'"
			+ " name='AboutOne' agent='" + AGENT + "'>"
			+ "<prompt>Summarise this.</prompt>"
			+ "<subject-expression>all(`tl.ai.execution:AgentSession`)"
			+ ".filter(s -> $s.get(`tl.ai.execution:AgentSession#title`) == '" + subjectTitle + "')"
			+ "</subject-expression></task>";
		AgentTask.Config config =
			(AgentTask.Config) TypedConfiguration.parse(CharacterContents.newContent(xml));
		return new ProbeTask(new DefaultInstantiationContext(TestScheduledRunSubject.class), config);
	}

	/** The session the last run of a task was recorded in: the newest of {@link #account}. */
	private static AgentSession recordedSession() {
		HistoryUtils.updateSessionRevision();
		TLObject newest = ChatHistoryService.getSessionsForUser(account).get(0);
		assertEquals("AboutOne", newest.tValueByName("title"));
		return (AgentSession) newest;
	}

	/** The services of a chat run on the scripted model, and of the access policy for conversations. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestScheduledRunSubject.class),
				ModelService.Module.INSTANCE,
				AccessManager.Module.INSTANCE,
				SecurityConfigurationService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE,
				ToolRegistryService.Module.INSTANCE,
				TopLogicAgentDefinitions.Module.INSTANCE,
				AiToolAccessService.Module.INSTANCE,
				LLMProviderService.Module.INSTANCE,
				AgentRuntimeService.Module.INSTANCE,
				AgentApplicationService.Module.INSTANCE,
				AgentPolicyService.Module.INSTANCE));
	}
}
