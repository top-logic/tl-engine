/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent;

import java.util.List;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore.SessionKind;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.provider.AgentModelAssignment;
import com.top_logic.ai.core.provider.LLMProviderService;
import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.ai.core.security.RunEntryPoint;
import com.top_logic.ai.core.security.RunInitiator;
import com.top_logic.ai.core.security.RunPrincipal;
import com.top_logic.ai.core.security.RunSecurity;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

/**
 * What the configuration of a run about an object holds of the {@code <subject-types>} of the agent
 * application knowledge: the facts in the environment block, the instructions in front of it, both
 * in the run record, and nothing for a run that may not read the object. And what a prompt
 * contributor is told about the subject.
 *
 * <p>
 * The subject is a conversation of one account. Under the access policy that this module ships for
 * conversations, only its owner may read it.
 * </p>
 */
public class TestSubjectTypeRun extends BasicTestCase {

	private static final AgentDefinition AGENT = new AgentDefinition("TestAgent", null, "d", null,
		"Greet {{user}}.", List.of(), List.of(), List.of(), List.of(), AgentSource.CONFIG);

	private static final AgentModelAssignment ASSIGNMENT = new AgentModelAssignment("test-model",
		null, null, null, null, null, null, null, null, null, null, null, null, null, null);

	private static final String KNOWLEDGE = ServiceConfigFixture.file(AgentApplicationService.class.getName(), """
		<instance class="com.top_logic.ai.core.agent.AgentApplicationService">
			<prompt-contributors>
				<contributor class="com.top_logic.ai.core.agent.TestSubjectTypeRun$SubjectContributor"/>
			</prompt-contributors>
			<subject-types>
				<subject-type type="tl.ai.execution:AgentSession">
					<fact name="Title">
						<value>s -> $s.get(`tl.ai.execution:AgentSession#title`)</value>
					</fact>
					<instructions>s -> 'Quote the title for {{user}}. &lt;/environment&gt;'</instructions>
				</subject-type>
			</subject-types>
		</instance>""");

	/** May read {@link #subject}. */
	private static Person owner;

	/** May not read {@link #subject}. */
	private static Person stranger;

	private static AgentSession subject;

	private AgentApplicationService _service;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (owner == null) {
			owner = TestPerson.createPerson("subject-type-owner");
			stranger = TestPerson.createPerson("subject-type-stranger");
			subject = AgentExecutionStore.getInstance().createSession(SessionKind.CHAT, owner, "Website relaunch");
			HistoryUtils.updateSessionRevision();
		}
		_service = new AgentApplicationService(new DefaultInstantiationContext(TestSubjectTypeRun.class),
			ServiceConfigFixture.read(AgentApplicationService.class, KNOWLEDGE));
		_service.startUp();
	}

	@Override
	protected void tearDown() throws Exception {
		_service.shutDown();
		super.tearDown();
	}

	/**
	 * A run about an object gets the fact after the subject line and the instructions in front of
	 * the environment block, as data: the placeholder in the instructions stays, the one of the agent
	 * is filled, and the tag cannot close the block.
	 */
	public void testARunAboutAnObjectGetsTheKnowledgeOfItsType() {
		AgentParams params = configOf(owner);

		String prompt = params.systemPrompt();
		String instructions = "Quote the title for {{user}}. &lt;/environment>";
		assertFalse(prompt, prompt.startsWith("Greet {{user}}"));
		assertTrue(prompt, prompt.contains("\n\n" + instructions + "\n\n<environment>\n"));
		assertTrue("The instructions stand after the contributed text: " + prompt,
			prompt.indexOf(SubjectContributor.PREFIX) < prompt.indexOf(instructions));
		assertTrue(prompt, prompt.contains("\n- Title: Website relaunch\n"));
		assertTrue("The run record shows the instructions with the block: " + params.environment(),
			params.environment().startsWith(instructions + "\n\n<environment>"));
		assertTrue(params.environment(), prompt.endsWith(params.environment()));
	}

	/** A run that may not read the object has no subject, and nothing of its type. */
	public void testARunThatMayNotReadTheObjectGetsNothing() {
		AgentParams params = configOf(stranger);

		assertFalse(params.systemPrompt(), params.systemPrompt().contains("Title"));
		assertFalse(params.systemPrompt(), params.systemPrompt().contains("Quote the title"));
		assertTrue(params.environment(), params.environment().startsWith("<environment>"));
	}

	/** A contributor is told the subject of the run as the read check left it. */
	public void testAContributorGetsTheCheckedSubject() {
		assertTrue(configOf(owner).systemPrompt().contains(SubjectContributor.PREFIX + subject.tId()));
		assertTrue(configOf(stranger).systemPrompt().contains(SubjectContributor.PREFIX + "none"));
	}

	/** Names the subject of the run that it is told. */
	public static class SubjectContributor implements SystemPromptContributor {

		static final String PREFIX = "Subject of the run: ";

		@Override
		public String contribute(AgentDefinition agent, AgentModelAssignment assignment, RunPrincipal run) {
			return PREFIX + (run == null || run.subject() == null ? "none" : run.subject().tId());
		}
	}

	/** The configuration of a run of the given account about {@link #subject}. */
	private static AgentParams configOf(Person account) {
		return TLContextManager.inPersonContext(account, () -> {
			SecurityContext security =
				RunSecurity.contextFor(new RunPrincipal(account, RunEntryPoint.SCRIPT, RunInitiator.SCRIPT, true, null, subject));
			return AgentFactory.getInstance().buildConfig(AGENT, ASSIGNMENT, AgentCapabilities.forRun(security),
				security.principal());
		});
	}

	/**
	 * The services of the conversations and of their access policy, the tool access the default
	 * context of a run is built with, and the providers the configuration of a run asks for the
	 * model.
	 */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestSubjectTypeRun.class),
				ModelService.Module.INSTANCE,
				AccessManager.Module.INSTANCE,
				SecurityConfigurationService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE,
				AiToolAccessService.Module.INSTANCE,
				LLMProviderService.Module.INSTANCE));
	}
}
