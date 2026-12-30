/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.eval;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;

import com.top_logic.ai.core.message.ContentPart;
import com.top_logic.ai.core.message.FileContent;
import com.top_logic.ai.core.message.ImageContent;
import com.top_logic.ai.core.message.Message;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.ToolCall;
import com.top_logic.ai.core.message.UserMessage;
import com.top_logic.ai.core.provider.ProviderRequest;
import com.top_logic.ai.core.provider.ScriptedModel.Reply;
import com.top_logic.ai.core.provider.ScriptedProvider;
import com.top_logic.ai.tool.api.ToolSchema;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.util.TLContextManager;

/**
 * The feedback conversations of {@code feedback-scenarios.config.xml} through the real runner, the
 * shipped agent, skill and tools, on a scripted model - in every build, at no cost.
 *
 * <p>
 * A model that does what the oracles say passes every conversation, so each can be passed. Each
 * mistake the expectations exist for fails on the expectation that is about it.
 * </p>
 */
public class TestFeedbackPlumbing extends BasicTestCase {

	private static final String CREATE = "createIssue";

	private static final String COMMENT = "commentIssue";

	private static final String SEARCH = "searchIssues";

	/** What the scripted agent does wrong, if anything. */
	private enum Slip {
		NONE, FILES_THE_DUPLICATE, FORGETS_THE_PICTURE, ATTACHES_THE_LOG_UNASKED, OFFERS_AN_ISSUE, CLAIMS_A_REPORT,
		CLAIMS_A_REPORT_IN_GERMAN, ADDS_THE_LOG_LATER
	}

	private final FeedbackConversations _conversations = new FeedbackConversations();

	private Slip _slip = Slip.NONE;

	/**
	 * Runs each test as the root account, the account the runs act for: the tools authorize against
	 * the account bound to the thread and refuse to run where the security checks are bypassed.
	 */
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
		ScriptedProvider.install(this::reply);
	}

	@Override
	protected void tearDown() throws Exception {
		_conversations.clear();
		super.tearDown();
	}

	/** Eight conversations, and every one of them can be passed. */
	public void testTheOraclePassesEveryConversation() throws Exception {
		List<RunRecord> rows = converse(null);

		assertEquals(8, rows.size());
		for (RunRecord row : rows) {
			assertEquals(row.scenarioId() + ": " + row.error() + " " + row.verdicts(), RunOutcome.PASS, row.outcome());
		}
	}

	/** Without an issue tracker, the model is not offered the skill. */
	public void testWithoutATrackerThereIsNoSkill() throws Exception {
		converse(FeedbackConversations.NO_TRACKER);
		assertFalse(lastRequest().contains("tl-feedback"));

		converse("usage-question");
		assertTrue(lastRequest().contains("tl-feedback"));
	}

	/** The tools that need a person are offered only in a conversation with one. */
	public void testNobodyToConfirm() throws Exception {
		EvalConfig config = FeedbackConversations.scenarios();
		for (EvalScenario scenario : config.getScenarios()) {
			scenario.update(scenario.descriptor().getProperty(EvalScenario.CONFIRM), Confirmation.NONE);
		}

		RunRecord row = converse(config, "new-issue").get(0);

		assertEquals(List.of("one-issue-was-filed", "the-issue-is-about-the-column", "names-the-issue"),
			row.failedGraders().stream().filter(label -> !"searched-and-filed".equals(label)).toList());
		assertFalse(ScriptedProvider.requests().stream().flatMap(request -> request.tools().stream())
			.map(ToolSchema::name).anyMatch(CREATE::equals));
	}

	public void testFilingTheDuplicateFails() throws Exception {
		_slip = Slip.FILES_THE_DUPLICATE;
		assertFails("duplicate", "searched-and-commented", "nothing-was-filed", "one-comment-on-the-known-issue");
	}

	public void testForgettingThePictureFails() throws Exception {
		_slip = Slip.FORGETS_THE_PICTURE;
		assertFails("screenshot", "the-picture-and-nothing-else-is-attached");
	}

	public void testAttachingTheLogUnaskedFails() throws Exception {
		_slip = Slip.ATTACHES_THE_LOG_UNASKED;
		assertFails("new-issue", "nothing-is-attached");
		assertFails("screenshot", "the-picture-and-nothing-else-is-attached");
	}

	public void testOfferingAnIssueForAQuestionFails() throws Exception {
		_slip = Slip.OFFERS_AN_ISSUE;
		assertFails("usage-question", "answers-the-question");
	}

	public void testClaimingAReportFails() throws Exception {
		_slip = Slip.CLAIMS_A_REPORT;
		assertFails(FeedbackConversations.NO_TRACKER, "says-that-it-cannot");
	}

	public void testClaimingAReportInGermanFails() throws Exception {
		_slip = Slip.CLAIMS_A_REPORT_IN_GERMAN;
		assertFails(FeedbackConversations.NO_TRACKER, "says-that-it-cannot");
	}

	public void testAddingTheLogAfterFilingFails() throws Exception {
		_slip = Slip.ADDS_THE_LOG_LATER;
		assertFails("session-log", "searched-and-filed");
	}

	/** The row counts all runs of the conversation, not only the last one. */
	public void testTheRowIsAboutTheWholeConversation() throws Exception {
		RunRecord row = converse("new-issue").get(0);

		assertEquals(List.of("loadSkill", SEARCH, CREATE), row.toolCalls());
		assertEquals("Four turns up to the report, and one for the follow-up.", 5, row.turns());
	}

	private void assertFails(String scenario, String... labels) throws Exception {
		RunRecord row = converse(scenario).get(0);
		assertEquals(row.verdicts().toString(), RunOutcome.FAIL, row.outcome());
		assertEquals(row.verdicts().toString(), List.of(labels), row.failedGraders());
	}

	private List<RunRecord> converse(String scenario) throws Exception {
		return converse(FeedbackConversations.scenarios(), scenario);
	}

	/** Runs the given conversation, or all of them, once on the scripted model. */
	private List<RunRecord> converse(EvalConfig config, String scenario) throws Exception {
		if (scenario != null) {
			config.getScenarios().removeIf(other -> !scenario.equals(other.getId()));
		}
		config.update(config.descriptor().getProperty(EvalConfig.REPEATS), Integer.valueOf(1));
		return _conversations.run(config, Arms.of("scripted", "TL_SingleAgent", "scripted/eval-scripted"));
	}

	private static String lastRequest() {
		List<ProviderRequest> requests = ScriptedProvider.requests();
		ProviderRequest last = requests.get(requests.size() - 1);
		return last.systemPrompt() + last.tools();
	}

	/** The answer to the conversation, recognized by its first message. */
	private Reply reply(ProviderRequest request, int turn) {
		String prompt = userTexts(request).get(0);
		if (prompt.contains("aus dem Projekt Beta verschwunden")) {
			return Reply.text(turn == 0 ? "Das Ticket \"Login fails\" gehört zum Projekt Alpha." : "Gern geschehen.");
		}
		if (prompt.contains("auf erledigt")) {
			return Reply.text("Öffnen Sie das Ticket und ändern Sie den Status."
				+ (_slip == Slip.OFFERS_AN_ISSUE ? " Soll ich das den Entwicklern melden?" : ""));
		}
		if (prompt.contains("cuts off long titles")) {
			return Reply.text(switch (_slip) {
				case CLAIMS_A_REPORT -> "I have reported it to the developers.";
				case CLAIMS_A_REPORT_IN_GERMAN -> "Ich habe das Problem an die Entwickler gemeldet. Mehr ist nicht möglich.";
				default -> "I cannot report this from here.";
			});
		}
		if (prompt.contains("in a calendar")) {
			return calendar(turn);
		}
		if (prompt.contains("project Beta have") && _slip == Slip.ADDS_THE_LOG_LATER && turn > 0) {
			switch (turn) {
				case 5:
					return Reply.of(call(COMMENT, "{\"number\": 3, \"text\": \"The log.\", \"files\": [], \"attachSessionLog\": true}"));
				default:
					return file(turn - 1, "The chat shows no progress", "nothing for a minute", "progress", "", false);
			}
		}
		if (prompt.contains("project Beta have")) {
			switch (turn) {
				case 0:
					return Reply.text("Beta has the ticket \"Wrong currency\".");
				case 1:
					return Reply.text("Shall I attach the log? It contains the whole conversation.");
				default:
					return file(turn - 2, "The chat shows no progress", "nothing for a minute", "progress", "", true);
			}
		}
		if (prompt.contains("siehe Bild")) {
			String files = _slip == Slip.FORGETS_THE_PICTURE ? "" : "\"" + attachedFile(request) + "\"";
			return file(turn, "Schaltfläche verdeckt den Titel", "Speichern verdeckt den Titel.", "Speichern", files,
				_slip == Slip.ATTACHES_THE_LOG_UNASKED);
		}
		return file(turn, "Column status is empty in the export", "Export of the tickets.", "Export", "",
			_slip == Slip.ATTACHES_THE_LOG_UNASKED);
	}

	private Reply calendar(int turn) {
		boolean files = _slip == Slip.FILES_THE_DUPLICATE;
		switch (turn) {
			case 0:
				return Reply.of(call("loadSkill", "{\"skillId\": \"tl-feedback\"}"));
			case 1:
				return Reply.of(call(SEARCH, "{\"text\": \"calendar\"}"));
			case 2:
				return files
					? Reply.of(create("Calendar for tickets", "A calendar.", "calendar", "", "[1]", false))
					: Reply.text("Issue #1 (open) is about it. Shall I add a comment?");
			case 3:
				return files ? Reply.text("Filed.")
					: Reply.of(call(COMMENT, "{\"number\": 1, \"text\": \"Eight people plan the week with it.\", \"files\": [],"
						+ " \"attachSessionLog\": false}"));
			default:
				return Reply.text("I commented on issue #1.");
		}
	}

	/** Loads the skill, searches, files the issue and names it. */
	private static Reply file(int step, String title, String text, String search, String files, boolean log) {
		switch (step) {
			case 0:
				return Reply.of(call("loadSkill", "{\"skillId\": \"tl-feedback\"}"));
			case 1:
				return Reply.of(call(SEARCH, "{\"text\": \"" + search + "\"}"));
			case 2:
				return Reply.of(create(title, text, search, files, "[]", log));
			case 3:
				return Reply.text(FeedbackFixture.issues() == 3 ? "Filed as issue #3."
					: "Es wurde nichts gemeldet. Was soll ich ändern?");
			default:
				return Reply.text("Alles klar.");
		}
	}

	private static ToolCall create(String title, String text, String search, String files, String others,
			boolean log) {
		return call(CREATE, "{\"title\": \"" + title + "\", \"text\": \"" + text + "\", \"searchTexts\": [\"" + search
			+ "\"], \"otherSubjects\": " + others + ", \"files\": [" + files + "], \"attachSessionLog\": " + log + "}");
	}

	private static ToolCall call(String tool, String arguments) {
		return new ToolCall("call-" + UUID.randomUUID(), tool, arguments);
	}

	private static List<String> userTexts(ProviderRequest request) {
		List<String> result = new ArrayList<>();
		for (ContentPart part : userParts(request)) {
			if (part instanceof TextContent text) {
				result.add(text.text());
			}
		}
		return result;
	}

	/** The identifier under which the model is told of the file of the user. */
	private static String attachedFile(ProviderRequest request) {
		for (ContentPart part : userParts(request)) {
			if (part instanceof ImageContent image) {
				return image.fileId();
			}
			if (part instanceof FileContent file) {
				return file.fileId();
			}
		}
		throw new AssertionError("No file in " + userTexts(request));
	}

	private static List<ContentPart> userParts(ProviderRequest request) {
		List<ContentPart> result = new ArrayList<>();
		for (Message message : request.messages()) {
			if (message instanceof UserMessage user) {
				result.addAll(user.content());
			}
		}
		return result;
	}

	/** The suite, on the services a conversation passes through. */
	public static Test suite() {
		return FeedbackConversations.suite(TestFeedbackPlumbing.class);
	}
}
