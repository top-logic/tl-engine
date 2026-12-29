/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.session;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.agent.AgentLoop;
import com.top_logic.ai.core.agent.AgentParams;
import com.top_logic.ai.core.agent.AgentResult;
import com.top_logic.ai.core.agent.AgentRuntimeService;
import com.top_logic.ai.core.agent.ExecutionMode;
import com.top_logic.ai.core.agent.SecurityContext;
import com.top_logic.ai.core.agent.StopReason;
import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.agent.TransactionScope;
import com.top_logic.ai.core.agent.approval.ApprovalCallback;
import com.top_logic.ai.core.agent.skills.Skill;
import com.top_logic.ai.core.message.AssistantMessage;
import com.top_logic.ai.core.message.AttachmentNames;
import com.top_logic.ai.core.message.ContentPart;
import com.top_logic.ai.core.message.Conversation;
import com.top_logic.ai.core.message.FileContent;
import com.top_logic.ai.core.message.ImageContent;
import com.top_logic.ai.core.message.Message;
import com.top_logic.ai.core.message.PdfContent;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.ThinkingContent;
import com.top_logic.ai.core.message.ToolCall;
import com.top_logic.ai.core.message.ToolReferenceContent;
import com.top_logic.ai.core.message.ToolResultMessage;
import com.top_logic.ai.core.message.ToolState;
import com.top_logic.ai.core.message.UserMessage;
import com.top_logic.ai.core.provider.LLMProvider;
import com.top_logic.ai.core.provider.ProviderException;
import com.top_logic.ai.core.provider.ScriptedModel;
import com.top_logic.ai.core.provider.ScriptedModel.Reply;
import com.top_logic.ai.core.provider.ScriptedModel.Script;
import com.top_logic.ai.core.provider.StreamEvent;
import com.top_logic.ai.core.provider.ToolLoading;
import com.top_logic.ai.core.session.persist.ConversationLogSerializer;
import com.top_logic.ai.core.tools.DynamicToolCatalog;
import com.top_logic.ai.core.tools.SkillCatalogs;
import com.top_logic.ai.core.tools.ToolCatalog;
import com.top_logic.ai.core.tools.ToolOffer;
import com.top_logic.ai.core.tools.ToolRegistry;
import com.top_logic.ai.core.tools.ToolStubs;
import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.ai.tool.api.Tool;
import com.top_logic.ai.tool.api.ToolMode;
import com.top_logic.ai.tool.api.ToolResult;
import com.top_logic.ai.tool.api.ToolSchema;

/**
 * Tests that the conversation rebuilt from the stored log is the one the model was given live.
 *
 * <p>
 * A provider that signs its thinking signs it together with everything before it, and refuses a
 * request whose history differs. Each test runs a real {@link AgentLoop} on a {@link ScriptedModel},
 * records it with a {@link ConversationLogListener}, sends the log through its stored form and
 * compares the replayed conversation with the live one, content part by content part.
 * </p>
 */
public class TestReplayEqualsLive extends TestCase {

	private static final String MODEL = "test-model";

	private static final String PROVIDER = "anthropic";

	private final ToolCatalog _tools = new ToolCatalog();

	/** What the runs take their tools from. */
	private ToolRegistry _registry = _tools;

	private final ConversationLog _log = new ConversationLog();

	private final ConversationLogListener _recorder = new ConversationLogListener(_log);

	private final Conversation _live = new Conversation();

	private final StoredTestFiles _files = new StoredTestFiles();

	private final CancellationToken _token = new CancellationToken();

	/** The services the loop runs tools with, a worker pool for parallel calls included. */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.withThreadContext(ServiceTestSetup.createSetup(
				new TestSuite(TestReplayEqualsLive.class), AgentRuntimeService.Module.INSTANCE)));
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_tools.register(ToolStubs.builder("slow").execute((args, context) -> {
			pause(100);
			return ToolResult.of("slow result");
		}).build());
		_tools.register(ToolStubs.tool("read", ToolMode.READ, "read result"));
		_tools.register(ToolStubs.tool("write", ToolMode.DATA_WRITE, "written"));
		_tools.register(ToolStubs.tool("forbidden", ToolMode.READ));
		_tools.register(ToolStubs.builder("load").execute((args, context) ->
			ToolResult.referencing("These tools are available now: one, two.", List.of("one", "two"))).build());
		_tools.register(ToolStubs.builder("loadAndWrite").mode(ToolMode.DATA_WRITE).execute((args, context) ->
			ToolResult.referencing("These tools are available now: one.", List.of("one"))).build());
		_tools.register(ToolStubs.builder("fail").mode(ToolMode.DATA_WRITE).execute((args, context) -> {
			throw new IllegalStateException("Broken.");
		}).build());
		_tools.register(ToolStubs.builder("writeAndStop").mode(ToolMode.DATA_WRITE).execute((args, context) -> {
			_token.cancel();
			return ToolResult.of("written");
		}).build());
	}

	/** Calls that run in parallel are one answer, followed by their results in the order of the calls. */
	public void testParallelToolCalls() {
		run("Compare.", null, 5, scripted(
			Reply.of(thinking("Both at once.", "sig-1"), new TextContent("I look at both."),
				call("c1", "slow", "{\"id\":1}"), call("c2", "read", "{\"id\":2}")),
			Reply.text("Done.")));

		assertEquals(5, _live.size());
		assertReplayed();
	}

	/** Every iteration of a run keeps the signature of its own thinking. */
	public void testEachIterationKeepsItsOwnSignature() {
		run("Look twice.", null, 5, scripted(
			Reply.of(thinking("First look.", "sig-1"), call("c1", "read", "{\"id\":1}")),
			Reply.of(thinking("Second look.", "sig-2"), call("c2", "read", "{\"id\":2}")),
			Reply.of(thinking("Enough.", "sig-3"), new TextContent("Done."))));

		assertEquals(List.of("sig-1", "sig-2", "sig-3"), signatures(replayed()));
		assertReplayed();
	}

	/** Redacted thinking is given back unchanged, at its position in the answer. */
	public void testRedactedThinking() {
		run("Think.", null, 5, scripted(
			Reply.of(ThinkingContent.ofRedacted("data-1", PROVIDER), thinking("Visible.", "sig-1"),
				call("c1", "read", "{}")),
			Reply.of(thinking("Enough.", "sig-2"), ThinkingContent.ofRedacted("data-2", PROVIDER),
				new TextContent("Done."))));

		assertEquals(List.of("data-1", "sig-1", "sig-2", "data-2"), signatures(replayed()));
		assertReplayed();
	}

	/** A thinking block whose text the provider withholds is given back with its signature. */
	public void testSignedThinkingWithoutText() {
		run("Think.", null, 5, scripted(
			Reply.of(thinking("", "sig-1"), call("c1", "read", "{}")),
			Reply.of(thinking("", "sig-2"), new TextContent("Done."))));

		assertEquals(List.of("sig-1", "sig-2"), signatures(replayed()));
		assertReplayed();
	}

	/** Several thinking blocks of one answer stay apart, and in their place between the texts. */
	public void testSeveralThinkingBlocksInOneAnswer() {
		run("Think.", null, 5, scripted(
			Reply.of(thinking("One.", "sig-1"), new TextContent("First."), thinking("Two.", "sig-2"),
				new TextContent("Second."), call("c1", "read", "{}")),
			Reply.text("Done.")));

		assertReplayed();
	}

	/** Each turn carries the block the host stated for it. */
	public void testTurnContext() {
		run("First question", "<turn-context>\nTurn: 1\n</turn-context>", 5, scripted(
			Reply.of(thinking("Look.", "sig-1"), call("c1", "read", "{}")), Reply.text("Done.")));
		run("Second question", "<turn-context>\nTurn: 2\n</turn-context>", 5, scripted(Reply.text("Done again.")));

		assertReplayed();
	}

	/**
	 * After turns were removed, the next turn has the number it has in the log read back, and a turn
	 * whose message was edited is still marked there.
	 */
	public void testTurnsAfterARemoval() {
		for (String question : List.of("One", "Two", "Three")) {
			run(question, null, 5, scripted(Reply.text("Answer to " + question)));
		}
		_log.removeFrom(1);
		run("Other", null, 5, scripted(Reply.text("Answer to Other")));
		_log.turns().get(1).setEdited(true);

		List<String> live = numbersAndMarks(_log);
		assertEquals(List.of("1 false", "2 true"), live);
		assertEquals(live,
			numbersAndMarks(ConversationLogSerializer.fromJson(ConversationLogSerializer.toJson(_log))));
	}

	private static List<String> numbersAndMarks(ConversationLog log) {
		return log.turns().stream().map(turn -> turn.turnNumber() + " " + turn.edited()).toList();
	}

	/** A provider that numbers the calls of every answer anew does not mix the answers up. */
	public void testCallIdsRepeatedInTheNextAnswer() {
		run("Look twice.", null, 5, scripted(
			Reply.of(call("call_0", "slow", "{\"id\":1}"), call("call_1", "read", "{\"id\":2}")),
			Reply.of(call("call_0", "read", "{\"id\":3}"), call("call_1", "slow", "{\"id\":4}")),
			Reply.text("Done.")));

		assertReplayed();
	}

	/** The references to tools in a result are replayed with its text. */
	public void testToolReferences() {
		run("Load.", null, 5, scripted(
			Reply.of(thinking("Load.", "sig-1"), call("c1", "load", "{}"), call("c2", "read", "{}")),
			Reply.text("Done.")));

		assertEquals(Set.of("one", "two"), ToolReferenceContent.namesIn(_live.messages()));
		assertReplayed();
	}

	/** So are those of a call whose writes were rolled back. */
	public void testToolReferencesOfRolledBackTurn() {
		run("Load.", null, 5, scripted(
			Reply.of(thinking("Load.", "sig-1"), call("c1", "loadAndWrite", "{}"), call("c2", "fail", "{}")),
			Reply.text("It failed.")));

		assertReplayed();
	}

	/** The message about unloaded skills is replayed at its place. */
	public void testUnloadedSkills() {
		DynamicToolCatalog catalog = SkillCatalogs.catalog(List.of(ToolStubs.tool("read", ToolMode.READ)),
			List.of(new Skill("alpha", "", "Alpha instructions.", List.of("alphaTool"))),
			name -> ToolStubs.tool(name, ToolMode.READ), null, Set.of("alpha"));
		_registry = new ToolRegistry() {
			@Override
			public Tool getTool(String name) {
				return catalog.getTool(name);
			}

			@Override
			public List<ToolSchema> toolSchemas(Predicate<Tool> filter) {
				return catalog.toolSchemas(filter);
			}

			@Override
			public ToolResultMessage execute(ToolCall toolCall, ToolContext context) {
				return catalog.execute(toolCall, context);
			}

			@Override
			public ToolOffer offer(ToolLoading loading, List<Message> history, Predicate<Tool> filter) {
				// The test model is unknown to the provider service.
				return catalog.offer(ToolLoading.DEFERRED, history, filter);
			}
		};
		run("Go on.", "<turn-context>\nTurn: 1\n</turn-context>", 5, scripted(
			Reply.of(thinking("Again.", "sig-1"), call("c1", "loadSkill", "{\"skillId\":\"alpha\"}")),
			Reply.of(thinking("Use it.", "sig-2"), call("c2", "alphaTool", "{}")),
			Reply.text("Done.")));

		assertEquals(1, _live.messages().stream().filter(message -> message instanceof UserMessage user
			&& user.origin() == UserMessage.Origin.FRAMEWORK).count());
		assertReplayed();
	}

	/** A call the account may not make keeps its arguments and the reason the model was given. */
	public void testDeniedCall() {
		run("Try.", null, 5, scripted(
			Reply.of(thinking("Try.", "sig-1"), call("c1", "forbidden", "{\"id\":1}"), call("c2", "read", "{}")),
			Reply.text("Done.")));

		assertTrue(results(_live).get(0).state() instanceof ToolState.Failed);
		assertReplayed();
	}

	/** A call that is blocked before it starts is replayed, with its error. */
	public void testBlockedDuplicateCall() {
		List<Reply> replies = new ArrayList<>();
		for (int i = 1; i <= 4; i++) {
			replies.add(Reply.of(call("c" + i, "read", "{\"id\":1}")));
		}
		replies.add(Reply.text("Done."));
		run("Read.", null, 6, new ScriptedModel(Script.of(replies)));

		ToolState last = results(_live).get(3).state();
		assertTrue(((ToolState.Failed) last).error().startsWith("DUPLICATE CALL BLOCKED"));
		assertReplayed();
	}

	/** A rolled-back turn says what the model was told: the results, and the notice voiding them. */
	public void testRolledBackTurn() {
		run("Write.", null, 5, scripted(
			Reply.of(thinking("Write.", "sig-1"), call("c1", "write", "{}"), call("c2", "fail", "{}")),
			Reply.text("It failed.")));

		assertTrue(_live.messages().stream().anyMatch(message -> message instanceof UserMessage user
			&& user.origin() == UserMessage.Origin.FRAMEWORK));
		assertReplayed();
	}

	/**
	 * A run stopped between two calls leaves every call with a result, live as well, and tells the
	 * next run that the changes are gone.
	 */
	public void testRunStoppedBetweenCalls() {
		AgentResult result = run("Write.", null, 5, scripted(
			Reply.of(thinking("Write.", "sig-1"), call("c1", "writeAndStop", "{}"), call("c2", "write", "{\"id\":2}"))));

		assertEquals(StopReason.ABORTED, result.stopReason());
		assertEquals(List.of("c1", "c2"), results(_live).stream().map(ToolResultMessage::toolCallId).toList());
		assertReplayed();
	}

	/** What a request streamed before it failed is not given to the model, only shown. */
	public void testTextOfAFailedAttempt() {
		ScriptedModel model = scripted(Reply.text("The whole answer."));
		AtomicInteger attempts = new AtomicInteger();
		run("Say it.", null, 5, (request, handler) -> {
			if (attempts.getAndIncrement() == 0) {
				handler.onEvent(new StreamEvent.TextDelta(0, "The whole"));
				throw new ProviderException(ProviderException.Kind.OVERLOADED, 529, "Overloaded.");
			}
			model.stream(request, handler);
		});

		assertEquals(2, attempts.get());
		assertEquals("The reader keeps what was shown.", 2, _log.turns().get(0).assistantParts().stream()
			.filter(Part.TextPart.class::isInstance).count());
		assertReplayed();
	}

	/** A failed run takes its messages back; the next one goes on from where it started. */
	public void testFailedRunIsWithdrawn() {
		ScriptedModel model = new ScriptedModel((request, turn) -> {
			if (turn == 0) {
				return Reply.of(thinking("Look.", "sig-1"), call("c1", "read", "{}"));
			}
			throw new ProviderException(ProviderException.Kind.UNKNOWN, 500, "Broken.");
		});
		String context = "<turn-context>\nTurn: 1\n</turn-context>";
		AgentResult result = run("Try.", context, 5, model);

		assertEquals(StopReason.ERROR, result.stopReason());
		assertEquals("Only the user's message is left.", 1, _live.size());
		assertReplayed();

		run("Again.", null, 5, scripted(Reply.text("Done.")));
		assertReplayed();
	}

	/** The request for a final answer is taken back when it fails. */
	public void testWithdrawnFinalAnswerRequest() {
		AtomicInteger requests = new AtomicInteger();
		ScriptedModel model = new ScriptedModel((request, turn) -> {
			int number = requests.getAndIncrement();
			if (number == 2) {
				throw new ProviderException(ProviderException.Kind.UNKNOWN, 500, "Broken.");
			}
			return Reply.of(thinking("Look " + number, "sig-" + number), call("c" + number, "read", "{\"id\":" + number + "}"));
		});
		AgentResult result = run("Look.", null, 2, model);

		assertEquals(StopReason.MAX_TURNS, result.stopReason());
		assertEquals(3, requests.get());
		assertReplayed();
	}

	/**
	 * A log that does not record which parts form an answer is still replayed: every call is followed
	 * by its result.
	 */
	public void testLogWithoutAnswers() {
		Turn turn = _log.startTurn();
		turn.setUserParts(List.of(new Part.TextPart("u1", Instant.now(), "Compare.")));
		turn.addAssistantPart(new Part.ThinkingPart("t1", Instant.now(), "Both.", "sig-1", PROVIDER, null, false));
		turn.addAssistantPart(Part.ToolCallPart.started("c1", Instant.now(), "read", "{\"id\":1}", ToolMode.READ)
			.completed("one", Duration.ZERO));
		turn.addAssistantPart(Part.ToolCallPart.started("c2", Instant.now(), "read", "{\"id\":2}", ToolMode.READ)
			.completed("two", Duration.ZERO));
		turn.addAssistantPart(new Part.TextPart("p1", Instant.now(), "Done."));
		_log.completeTurn();

		assertEquals(List.of(
			"USER: text[Compare.]",
			"ASSISTANT: thinking[Both.|sig-1|anthropic] call[c1|read|{\"id\":1}]",
			"RESULT: c1|read|completed[one]",
			"ASSISTANT: call[c2|read|{\"id\":2}]",
			"RESULT: c2|read|completed[two]",
			"ASSISTANT: text[Done.]"), describe(replayed()));
	}

	/** An image, a PDF and a file no model reads are given back with the message they were sent with. */
	public void testAttachments() {
		run("Compare them.", "<turn-context>\nTurn: 1\n</turn-context>", 5, scripted(
			Reply.of(thinking("Look.", "sig-1"), call("c1", "read", "{}")), Reply.text("Done.")),
			_files.add("chart.png", "image/png", StoredTestFiles.PNG),
			_files.add("offer.pdf", "application/pdf", StoredTestFiles.PDF),
			_files.add("data.csv", "text/csv", new byte[] { 'a', ';', 'b' }));
		run("And now?", null, 5, scripted(Reply.text("Done again.")));

		String sent = describe(_live.messages()).get(0);
		assertTrue(sent, sent.contains("image[") && sent.contains("pdf[") && sent.contains("file["));
		assertReplayed();
	}

	/** So are those of a message without a text. */
	public void testAttachmentsOnly() {
		run("", null, 5, scripted(Reply.text("A chart.")),
			_files.add("chart.png", "image/png", StoredTestFiles.PNG));

		assertTrue(describe(_live.messages()).get(0).contains(UserMessage.ATTACHMENTS_ONLY));
		assertReplayed();
	}

	/** If a file was deleted since, only its place differs, and it says so. */
	public void testDeletedAttachment() {
		Part.FilePart deleted = _files.add("chart.png", "image/png", StoredTestFiles.PNG);
		run("Compare them.", null, 5, scripted(Reply.text("Done.")), deleted,
			_files.add("offer.pdf", "application/pdf", StoredTestFiles.PDF));
		List<ContentPart> live = ((UserMessage) _live.messages().get(0)).content();

		_files.delete(deleted);

		List<Message> replayed = replayed();
		assertEquals(_live.size(), replayed.size());
		List<ContentPart> content = ((UserMessage) replayed.get(0)).content();
		assertEquals(List.of(live.get(0),
			new TextContent(AttachmentNames.unavailable("chart.png", deleted.fileId())), live.get(2)), content);
	}

	/** Sends a message and answers it, as a chat does. */
	private AgentResult run(String message, String turnContext, int maxTurns, LLMProvider model,
			Part.FilePart... attachments) {
		Turn turn = _log.startTurn();
		List<Part> userParts = new ArrayList<>();
		userParts.add(new Part.TextPart(UUID.randomUUID().toString(), Instant.now(), message));
		userParts.addAll(List.of(attachments));
		turn.setUserParts(userParts);
		List<ContentPart> content = new ArrayList<>();
		content.add(new TextContent(message.isEmpty() ? UserMessage.ATTACHMENTS_ONLY : message));
		for (Part.FilePart attachment : attachments) {
			content.add(AttachedFiles.content(_files, attachment));
		}
		_live.add(new UserMessage(UUID.randomUUID().toString(), Instant.now(), content));
		AgentParams params = new AgentParams(MODEL, "You are a test assistant.", maxTurns,
			AgentParams.DEFAULT_MAX_OUTPUT_TOKENS, Map.of(), AgentParams.DEFAULT_CONTEXT_WINDOW_TOKENS, 1,
			AgentParams.DEFAULT_TIMEOUT_SECONDS, null, answer -> true, null, turnContext);
		ToolContext context =
			new ToolContext(new AllButForbidden(), ApprovalCallback.AUTO_APPROVE, new RecordingScope(), _token);
		try (ConversationLogListenerBinding.Binding binding = ConversationLogListenerBinding.bind(_recorder)) {
			return new AgentLoop(params, model, _registry).run(_live, context, _recorder);
		}
	}

	private void assertReplayed() {
		assertEquals(String.join("\n", describe(_live.messages())), String.join("\n", describe(replayed())));
	}

	/** The conversation rebuilt from the stored form of the log. */
	private List<Message> replayed() {
		Conversation conversation = new Conversation();
		ConversationLog stored = ConversationLogSerializer.fromJson(ConversationLogSerializer.toJson(_log));
		stored.setFiles(_files);
		ConversationLogReplay.appendHistory(stored, conversation);
		return conversation.messages();
	}

	private static List<String> signatures(List<Message> messages) {
		List<String> result = new ArrayList<>();
		for (Message message : messages) {
			if (message instanceof AssistantMessage answer) {
				for (ContentPart part : answer.content()) {
					if (part instanceof ThinkingContent thinking) {
						result.add(thinking.continuityToken());
					}
				}
			}
		}
		return result;
	}

	private static List<ToolResultMessage> results(Conversation conversation) {
		return conversation.messages().stream().filter(ToolResultMessage.class::isInstance)
			.map(ToolResultMessage.class::cast).toList();
	}

	/** Everything of the messages that reaches the model, one line per message. */
	private static List<String> describe(List<Message> messages) {
		List<String> result = new ArrayList<>();
		for (Message message : messages) {
			if (message instanceof UserMessage user) {
				result.add(user.origin() + ": " + describeContent(user.content()));
			} else if (message instanceof AssistantMessage answer) {
				result.add("ASSISTANT: " + describeContent(answer.content()));
			} else if (message instanceof ToolResultMessage toolResult) {
				String state = toolResult.state() instanceof ToolState.Completed completed
					? "completed[" + completed.result() + "]" + describeContent(completed.content())
					: "failed[" + ((ToolState.Failed) toolResult.state()).error() + "]";
				result.add("RESULT: " + toolResult.toolCallId() + "|" + toolResult.toolName() + "|" + state);
			} else {
				fail("Unexpected message: " + message);
			}
		}
		return result;
	}

	private static String describeContent(List<ContentPart> content) {
		List<String> result = new ArrayList<>();
		for (ContentPart part : content) {
			if (part instanceof TextContent text) {
				result.add("text[" + text.text() + "]");
			} else if (part instanceof ThinkingContent thinking) {
				result.add((thinking.redacted() ? "redacted" : "thinking") + "[" + thinking.text() + "|" + thinking.continuityToken() + "|"
					+ thinking.provider() + "]");
			} else if (part instanceof ToolCall call) {
				result.add("call[" + call.id() + "|" + call.name() + "|" + call.arguments() + "]");
			} else if (part instanceof ToolReferenceContent reference) {
				result.add("reference[" + reference.toolName() + "]");
			} else if (part instanceof ImageContent image) {
				result.add("image[" + image + "]");
			} else if (part instanceof PdfContent pdf) {
				result.add("pdf[" + pdf + "]");
			} else if (part instanceof FileContent file) {
				result.add("file[" + file + "]");
			} else {
				fail("Unexpected content: " + part);
			}
		}
		return String.join(" ", result);
	}

	private static ScriptedModel scripted(Reply... replies) {
		return new ScriptedModel(Script.inOrder(replies));
	}

	private static ThinkingContent thinking(String text, String signature) {
		return new ThinkingContent(text, signature, PROVIDER);
	}

	private static ToolCall call(String id, String tool, String arguments) {
		return new ToolCall(id, tool, arguments);
	}

	private static void pause(long millis) {
		try {
			Thread.sleep(millis);
		} catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
		}
	}

	/** An account that may use every tool but the one named {@code forbidden}. */
	private static final class AllButForbidden implements SecurityContext {

		@Override
		public boolean hasToolPermission(Tool tool) {
			return !"forbidden".equals(tool.name());
		}

		@Override
		public ExecutionMode executionMode() {
			return ExecutionMode.DEVELOPMENT;
		}
	}

	/** A transaction that knows whether it is open, without a knowledge base. */
	private static final class RecordingScope extends TransactionScope {

		private boolean _active;

		RecordingScope() {
			super();
		}

		@Override
		public void begin() {
			_active = true;
		}

		@Override
		public void commit() {
			_active = false;
		}

		@Override
		public void rollback() {
			_active = false;
		}

		@Override
		public boolean isActive() {
			return _active;
		}
	}
}
