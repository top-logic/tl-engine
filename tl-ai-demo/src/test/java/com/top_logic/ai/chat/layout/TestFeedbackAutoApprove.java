/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.layout;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import junit.framework.Test;

import com.top_logic.ai.core.agent.AgentLoop;
import com.top_logic.ai.core.agent.AgentParams;
import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.agent.approval.ApprovalMode;
import com.top_logic.ai.core.agent.approval.InteractionAnswer;
import com.top_logic.ai.core.agent.approval.UserInteractionStore;
import com.top_logic.ai.core.agent.event.AgentEvent;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore.SessionKind;
import com.top_logic.ai.core.execution.RunRecording;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.message.Conversation;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.ToolCall;
import com.top_logic.ai.core.message.UserMessage;
import com.top_logic.ai.core.provider.ScriptedModel;
import com.top_logic.ai.core.provider.ScriptedModel.Reply;
import com.top_logic.ai.core.provider.ScriptedModel.Script;
import com.top_logic.ai.core.session.ConversationLog;
import com.top_logic.ai.core.session.Part;
import com.top_logic.ai.core.tools.ToolCatalog;
import com.top_logic.ai.demo.SecDemoPersonaTest;
import com.top_logic.ai.feedback.FeedbackService;
import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.basic.json.JSON;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.tracker.IssueTracker;
import com.top_logic.util.TLContextManager;

/**
 * The feedback tools send nothing unasked: a chat that approves automatically still shows a card for
 * each issue and each comment.
 *
 * <p>
 * The run has the approval callback of a chat run ({@link ChatProcessor#buildToolContext}) and the
 * registered tools of the application; the model is scripted.
 * </p>
 */
public class TestFeedbackAutoApprove extends SecDemoPersonaTest {

	private static final String CREATE = "createIssue";

	private static final String COMMENT = "commentIssue";

	/** Two issues and two comments are four cards, and what is refused is not sent. */
	public void testEachIssueAndEachCommentIsAsked() {
		Person user = PersonManager.getManager().getRoot();
		actAs(user);
		IssueTracker issues = FeedbackService.getInstance().issues();
		int known = issues.create("Known quokka", "Text.", List.of()).number();
		HistoryUtils.updateSessionRevision();

		List<String> asked = run(user, List.of(
			new ToolCall("call-0", CREATE, issue("First wombat")),
			new ToolCall("call-1", CREATE, issue("Second numbat")),
			new ToolCall("call-2", COMMENT, comment(known, "One.")),
			new ToolCall("call-3", COMMENT, comment(known, "Two."))));

		assertEquals(List.of("call-0", "call-1", "call-2", "call-3"), asked);
		HistoryUtils.updateSessionRevision();
		assertEquals("The confirmed issue is filed.", 1, issues.search("wombat", null, 1, 10).size());
		assertEquals("The refused issue is not.", 0, issues.search("numbat", null, 1, 10).size());
		assertEquals("Only the confirmed comment is written.", 1, issues.comments(known).size());
	}

	/**
	 * Runs the calls one after the other in a chat that approves automatically, and answers the ids
	 * of the calls a person was asked for. The person confirms every other card.
	 */
	private static List<String> run(Person user, List<ToolCall> calls) {
		ChatState chat = ConversationRuntimes.detached().chatState(user);
		chat.setApprovalMode(ApprovalMode.AUTO_APPROVE);
		UserInteractionStore store = new UserInteractionStore();
		ToolContext context = ChatProcessor.buildToolContext(store,
			RunOrigin.window(TLContextManager.getSubSession(), user), chat, null, new CancellationToken());

		AgentSession session = AgentExecutionStore.getInstance().createSession(SessionKind.CHAT, user, "feedback");
		HistoryUtils.updateSessionRevision();
		ConversationLog log = new ConversationLog();
		log.startTurn().setUserParts(List.of(new Part.TextPart("question", Instant.now(), "Report it.")));
		RunRecording recording = RunRecording.open("agent", session, null, context.executionHandle(), log, null);

		ToolCatalog catalog = new ToolCatalog();
		catalog.register(tool("feedback." + CREATE));
		catalog.register(tool("feedback." + COMMENT));
		catalog.freeze();
		List<Reply> replies = new ArrayList<>();
		for (ToolCall call : calls) {
			replies.add(Reply.of(call));
		}
		replies.add(Reply.text("Done."));
		Conversation conversation = new Conversation();
		conversation.add(new UserMessage("u1", Instant.now(), List.of(new TextContent("Report it."))));

		List<String> asked = Collections.synchronizedList(new ArrayList<>());
		new AgentLoop(new AgentParams("test-model", "You are a test assistant.", AgentParams.DEFAULT_MAX_TURNS,
			AgentParams.DEFAULT_MAX_OUTPUT_TOKENS), new ScriptedModel(Script.of(replies)), catalog)
				.run(conversation, context, event -> {
					recording.onEvent(event);
					if (event instanceof AgentEvent.ApprovalRequired required
						&& store.isPending(required.approvalRequestId())) {
						String answer = asked.size() % 2 == 0 ? "APPROVED" : "REJECTED";
						asked.add(required.toolCallId());
						store.end(required.approvalRequestId(), InteractionAnswer.resolved(answer, null, null, "test"), null);
					}
				});
		recording.finish("Done.");
		return asked;
	}

	private static String issue(String title) {
		return JSON.toString(Map.of("title", title, "text", "Text.", "searchTexts", List.of(title), "files", List.of(),
			"attachSessionLog", false));
	}

	private static String comment(int number, String text) {
		return JSON.toString(Map.of("number", number, "text", text, "files", List.of(), "attachSessionLog", false));
	}

	/** The test suite. */
	public static Test suite() {
		return suite(TestFeedbackAutoApprove.class, FeedbackService.Module.INSTANCE,
			AgentExecutionStore.Module.INSTANCE);
	}

}
