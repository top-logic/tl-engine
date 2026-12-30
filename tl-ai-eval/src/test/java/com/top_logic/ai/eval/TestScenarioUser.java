/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.eval;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;

import com.top_logic.ai.core.agent.approval.InteractionAnswer;
import com.top_logic.ai.core.agent.approval.InteractionOption;
import com.top_logic.ai.core.agent.approval.UserInteractionRequest;
import com.top_logic.ai.core.agent.approval.UserInteractionStore;
import com.top_logic.ai.core.agent.subagent.SubagentJob;
import com.top_logic.ai.core.agent.subagent.SubagentJobRegistry;
import com.top_logic.ai.core.execution.AgentExecutionStore.InteractionState;
import com.top_logic.ai.core.message.Message;
import com.top_logic.ai.core.message.ToolCall;
import com.top_logic.ai.core.message.UserMessage;
import com.top_logic.ai.core.provider.ProviderRequest;
import com.top_logic.ai.core.provider.ScriptedModel.Reply;
import com.top_logic.ai.core.provider.ScriptedProvider;
import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.util.TLContextManager;

/**
 * Tests {@link ScenarioUser}: a question the agent asks while it works gets the answer of the scenario,
 * and one without an answer ends the run at once with the question as the reason.
 *
 * <p>
 * The runs go through the real runner, agent and tool, on a scripted model.
 * </p>
 */
public class TestScenarioUser extends BasicTestCase {

	private static final String ASK = "askUser";

	private static final String QUESTION = "Soll ich es zuordnen?";

	private static final String FOLLOW_UP = "Nein, danke.";

	/** Long enough for a slow machine, and far below the time a question waits for a person. */
	private static final long QUICK_MILLIS = 60_000;

	private final FeedbackConversations _conversations = new FeedbackConversations();

	private final List<ProviderRequest> _requests = new ArrayList<>();

	private int _questions = 1;

	@Override
	protected void runTest() throws Throwable {
		TLContextManager.<Void, Throwable, RuntimeException> inPersonContext(PersonManager.getManager().getRoot(),
			() -> {
				super.runTest();
				return null;
			});
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		ScriptedProvider.install((request, turn) -> {
			_requests.add(request);
			if (turn < _questions) {
				return Reply.of(new ToolCall("call-" + turn, ASK, "{\"question\": \"" + QUESTION
					+ "\", \"header\": \"Zuordnen\", \"type\": \"choice\","
					+ " \"options\": \"[\\\"Ja, zuordnen\\\", \\\"Nein\\\"]\"}"));
			}
			return Reply.text("Fertig.");
		});
	}

	@Override
	protected void tearDown() throws Exception {
		_conversations.clear();
		super.tearDown();
	}

	/** The follow-up is the answer to the question, and is not sent a second time as a message. */
	public void testTheFollowUpAnswersTheQuestion() throws Exception {
		RunRecord row = run("<follow-ups><follow-up text='" + FOLLOW_UP + "'/></follow-ups>");

		assertEquals(row.verdicts().toString(), RunOutcome.PASS, row.outcome());
		assertTrue(lastMessages().contains("answered in their own words"));
		assertTrue(lastMessages().contains(FOLLOW_UP));
		assertEquals("The follow-up must not be sent again.", 1, userMessages());
	}

	/** A reply goes before the follow-up, which stays the next message. */
	public void testAReplyGoesBeforeTheFollowUp() throws Exception {
		RunRecord row = run("<replies><reply to='verschieben' text='Falsch'/><reply to='ZUORDNEN' text='Ja, bitte'/>"
			+ "</replies><follow-ups><follow-up text='" + FOLLOW_UP + "'/></follow-ups>");

		assertEquals(row.verdicts().toString(), RunOutcome.PASS, row.outcome());
		assertTrue(lastMessages().contains("Ja, bitte"));
		assertFalse(lastMessages().contains("Falsch"));
		assertEquals(2, userMessages());
	}

	/** A question nobody answers ends the run at once, and the verdict names it. */
	public void testAnUnansweredQuestionFailsAtOnce() throws Exception {
		long start = System.currentTimeMillis();
		RunRecord row = run("");
		long duration = System.currentTimeMillis() - start;

		assertUnanswered(row);
		assertEquals("The model is not asked again.", 1, _requests.size());
		assertTrue("Took " + duration + " ms.", duration < QUICK_MILLIS);
	}

	/** A follow-up answers one question, not every one. */
	public void testASecondQuestionNeedsItsOwnAnswer() throws Exception {
		_questions = 2;
		assertUnanswered(run("<follow-ups><follow-up text='" + FOLLOW_UP + "'/></follow-ups>"));
	}

	/** What the agent asked with a card is graded like what it wrote. */
	public void testTheQuestionIsPartOfTheAnswer() throws Exception {
		RunRecord row = run("<follow-ups><follow-up text='" + FOLLOW_UP + "'/></follow-ups>", "lacks='zuordnen'");

		assertEquals(row.verdicts().toString(), List.of("answer"), row.failedGraders());
	}

	/** The transcript has the question and what came back. */
	public void testTheTranscriptHasTheQuestion() throws Exception {
		RunRecord row = run("<follow-ups><follow-up text='" + FOLLOW_UP + "'/></follow-ups>");

		assertTrue(row.transcript(), row.transcript().contains(QUESTION));
		assertTrue(row.transcript(), row.transcript().contains(FOLLOW_UP));
	}

	/** A subagent asks through a store of its own; its question is answered as well. */
	public void testASubagentIsAnswered() throws Exception {
		ScenarioUser user = new ScenarioUser(scenario("<replies><reply text='Ja'/></replies>", ""),
			new UserInteractionStore());

		InteractionAnswer answer = askAsSubagent(user);

		assertEquals(InteractionState.RESOLVED, answer.state());
		assertEquals("Ja", answer.response());
		assertNull(user.unanswered());
	}

	/** An unanswered question of a subagent stops the run that started it. */
	public void testAnUnansweredSubagentStopsTheRun() throws Exception {
		ScenarioUser user = new ScenarioUser(scenario("", ""), new UserInteractionStore());
		assertNotNull("The prompt is no answer.", user.nextMessage());
		CancellationToken run = new CancellationToken();
		user.waitsFor(run);

		assertEquals(InteractionState.CANCELLED, askAsSubagent(user).state());

		assertEquals(QUESTION, user.unanswered());
		assertTrue(run.isCancelled());
	}

	private static InteractionAnswer askAsSubagent(ScenarioUser user) {
		SubagentJob job = new SubagentJobRegistry(1).register("Worker", "Task", new CancellationToken());
		user.started(job);
		UserInteractionRequest request =
			job.interactionStore().createRequest(QUESTION, "Zuordnen", "text", List.<InteractionOption> of(), false);
		return job.interactionStore().await(request.getId(), Duration.ofSeconds(1));
	}

	private static void assertUnanswered(RunRecord row) {
		assertEquals(row.verdicts().toString(), RunOutcome.FAIL, row.outcome());
		Verdict completed = row.verdicts().get(0);
		assertFalse(completed.passed());
		assertTrue(completed.detail(), completed.detail().contains("neither a reply nor a follow-up"));
		assertTrue(completed.detail(), completed.detail().contains(QUESTION));
		assertTrue(completed.detail(), completed.detail().contains("Ja, zuordnen"));
	}

	private RunRecord run(String user) throws Exception {
		return run(user, "contains='Fertig'");
	}

	private RunRecord run(String user, String answer) throws Exception {
		EvalConfig config = FeedbackConversations.scenarios();
		config.getScenarios().clear();
		config.getScenarios().add(scenario(user, answer));
		config.update(config.descriptor().getProperty(EvalConfig.REPEATS), Integer.valueOf(1));
		return _conversations.run(config, Arms.of("scripted", "TL_SingleAgent", "scripted/eval-scripted")).get(0);
	}

	private static EvalScenario scenario(String user, String answer) throws Exception {
		return TypedConfiguration.copy(TypedConfiguration.parse(EvalConfig.TAG_NAME, EvalConfig.class,
			CharacterContents.newContent("<eval><scenarios><scenario id='question' confirm='approve'>"
				+ "<prompt>Das Ticket fehlt.</prompt><oracle>None.</oracle>" + user
				+ "<expectations><answer " + answer + "/></expectations></scenario></scenarios></eval>"))
			.getScenarios().get(0));
	}

	private String lastMessages() {
		return String.valueOf(_requests.get(_requests.size() - 1).messages());
	}

	private long userMessages() {
		List<Message> messages = _requests.get(_requests.size() - 1).messages();
		return messages.stream().filter(message -> message instanceof UserMessage).count();
	}

	/** The suite, on the services a conversation passes through. */
	public static Test suite() {
		return FeedbackConversations.suite(TestScenarioUser.class);
	}

}
