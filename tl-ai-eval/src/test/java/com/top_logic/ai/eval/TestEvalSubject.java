/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.eval;

import java.util.List;
import java.util.UUID;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.core.agent.AgentApplicationService;
import com.top_logic.ai.core.agent.AgentFactory;
import com.top_logic.ai.core.agent.AgentPolicyService;
import com.top_logic.ai.core.agent.AgentRuntimeService;
import com.top_logic.ai.core.agent.TopLogicAgentDefinitions;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.message.ToolCall;
import com.top_logic.ai.core.provider.LLMProviderService;
import com.top_logic.ai.core.provider.ProviderRequest;
import com.top_logic.ai.core.provider.ScriptedModel.Reply;
import com.top_logic.ai.core.provider.ScriptedProvider;
import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.ai.tool.api.registry.ToolRegistryService;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

/**
 * A scenario names the object its runs are about with {@link EvalScenario#getSubjectExpression()}.
 *
 * <p>
 * The model of the test changes the tickets of {@code aiRunSubject()}, so the state that a run leaves
 * behind shows which object the run was about.
 * </p>
 */
public class TestEvalSubject extends BasicTestCase {

	private static final String PROJECTS = "all(`pm:Project`)";

	private static final String ALPHA = PROJECTS + ".filter(p -> $p.get(`pm:Project#name`) == 'Alpha')";

	private static final String FOLLOW_UP = "Thank you, that is all.";

	private static final String TRIAGE =
		"aiRunSubject().get(`pm:Project#tickets`).foreach(t -> $t.set(`pm:Ticket#status`, 'triaged'))";

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		ScriptedProvider.install((request, turn) -> turn == 0
			? Reply.of(new ToolCall("call-" + UUID.randomUUID(), EvalScripts.WRITE_TOOL,
				"{\"script\": \"" + TRIAGE + "\"}"))
			: Reply.text("Done."));
	}

	/** Each run is about the object of the fixture that the expression finds at its start. */
	public void testTheRunIsAboutTheSubject() throws Exception {
		List<RunRecord> rows = run(PersonManager.getManager().getRoot(), ALPHA, 2);

		assertEquals(2, rows.size());
		for (RunRecord row : rows) {
			assertEquals(String.valueOf(row), RunOutcome.PASS, row.outcome());
		}
		String prompt = ScriptedProvider.requests().get(0).systemPrompt();
		assertTrue("The agent must be told the subject: " + prompt,
			prompt.contains("- " + AgentFactory.SUBJECT_FACT + ": "));
	}

	/** The answer to a follow-up is a run of its own, about the same object. */
	public void testEachMessageIsAboutTheSubject() throws Exception {
		List<RunRecord> rows = run(PersonManager.getManager().getRoot(), ALPHA, 1,
			"<follow-ups><follow-up text='" + FOLLOW_UP + "'/></follow-ups>");

		assertEquals(1, rows.size());
		assertEquals(String.valueOf(rows.get(0)), RunOutcome.PASS, rows.get(0).outcome());
		List<ProviderRequest> requests = ScriptedProvider.requests();
		assertContains(FOLLOW_UP, String.valueOf(requests.get(requests.size() - 1).messages()));
		for (ProviderRequest request : requests) {
			assertContains("- " + AgentFactory.SUBJECT_FACT + ": ", request.systemPrompt());
		}
	}

	/** An expression that names several objects, none, or fails: the model is not asked. */
	public void testWithoutOneSubjectTheScenarioCouldNotRun() throws Exception {
		Person root = PersonManager.getManager().getRoot();

		assertCouldNotRun(run(root, PROJECTS, 1));
		assertCouldNotRun(run(root, PROJECTS + ".filter(p -> false)", 1));
		assertCouldNotRun(run(root, "throw('No subject')", 1));
	}

	/**
	 * The expression has the rights of the account of the evaluation, also where the evaluation runs
	 * without access checks.
	 */
	public void testTheExpressionHasTheRightsOfTheAccount() throws Exception {
		Person account = TestPerson.createPerson("eval-subject-reader");

		assertCouldNotRun(run(account, ALPHA, 1));
		assertCouldNotRun(
			ThreadContext.<List<RunRecord>, Exception, RuntimeException> withoutSecurityChecks(() -> run(account, ALPHA, 1)));
	}

	private static void assertCouldNotRun(List<RunRecord> rows) {
		assertEquals(1, rows.size());
		RunRecord row = rows.get(0);
		assertEquals(String.valueOf(row), RunOutcome.COULD_NOT_RUN, row.outcome());
		assertContains("subject expression", row.error());
		assertEquals("The model must not be asked.", 0, ScriptedProvider.requests().size());
	}

	private static List<RunRecord> run(Person account, String subject, int repeats) throws Exception {
		return run(account, subject, repeats, "");
	}

	private static List<RunRecord> run(Person account, String subject, int repeats, String followUps)
			throws Exception {
		EvalConfig config = config(subject, repeats, followUps);
		return TLContextManager.<List<RunRecord>, Exception, RuntimeException> inPersonContext(account,
			() -> EvalMatrix.run(config, account, () -> ThreadContext.withoutSecurityChecks(new PmFixture()::reset)));
	}

	private static EvalConfig config(String subject, int repeats, String followUps)
			throws ConfigurationException {
		String xml = "<eval repeats='" + repeats + "'>"
			+ "<arms><arm name='scripted' agent='Eval_Scripted' model='eval-scripted'/></arms>"
			+ "<scenarios><scenario id='triage-the-subject'>"
			+ "<prompt>Set the status of every ticket of this project to triaged.</prompt>"
			+ followUps
			+ "<subject-expression><![CDATA[" + subject + "]]></subject-expression>"
			+ "<oracle>One changeData for the two tickets of the subject.</oracle>"
			+ "<expectations><kb-query expected='2'><expression><![CDATA["
			+ "all(`pm:Ticket`).filter(t -> $t.get(`pm:Ticket#status`) == 'triaged').size()"
			+ "]]></expression></kb-query></expectations>"
			+ "</scenario></scenarios></eval>";
		return EvalConfigs.load(CharacterContents.newContent(xml, "eval-subject.xml"));
	}

	/** The suite, on the services a run passes through. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestEvalSubject.class),
				ModelService.Module.INSTANCE,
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
