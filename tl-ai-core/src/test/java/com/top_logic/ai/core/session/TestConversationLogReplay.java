/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.session;

import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;

import junit.framework.TestCase;

import com.top_logic.ai.core.message.AttachmentNames;
import com.top_logic.ai.core.message.ContentPart;
import com.top_logic.ai.core.message.FileContent;
import com.top_logic.ai.core.message.ImageContent;
import com.top_logic.ai.core.message.Message;
import com.top_logic.ai.core.message.PdfContent;
import com.top_logic.ai.tool.api.ToolMode;
import com.top_logic.ai.core.memory.ConversationMemory;
import com.top_logic.ai.core.memory.TruncatingStrategy;
import com.top_logic.ai.core.message.AssistantMessage;
import com.top_logic.ai.core.message.Conversation;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.ai.core.message.ToolCall;
import com.top_logic.ai.core.message.ToolResultMessage;
import com.top_logic.ai.core.message.ToolState;
import com.top_logic.ai.core.message.UserMessage;
import com.top_logic.ai.core.session.persist.ConversationLogSerializer;

/**
 * Tests for {@link ConversationLogReplay}.
 */
public class TestConversationLogReplay extends TestCase {

	/** User text and assistant text are replayed into the conversation. */
	public void testBasicReplay() {
		ConversationLog log = new ConversationLog();
		Turn turn = log.startTurn();
		turn.setUserParts(List.of(new Part.TextPart("u1", Instant.now(), "Hello")));
		turn.addAssistantPart(new Part.TextPart("p1", Instant.now(), "Hi there!"));
		turn.addUsage(TokenUsage.EMPTY);
		log.completeTurn();

		Conversation conv = new Conversation();
		ConversationLogReplay.appendHistory(log, conv);

		// user + assistant messages
		assertEquals(2, conv.messages().size());
		assertTrue(conv.messages().get(0) instanceof UserMessage);
		assertTrue(conv.messages().get(1) instanceof AssistantMessage);

		UserMessage um = (UserMessage) conv.messages().get(0);
		assertEquals("Hello", ((TextContent) um.content().get(0)).text());

		AssistantMessage am = (AssistantMessage) conv.messages().get(1);
		assertEquals("Hi there!", ((TextContent) am.content().get(0)).text());
	}

	/**
	 * A reloaded turn carries what the host stated about it, ahead of the user's text.
	 *
	 * <p>
	 * Exactly where the live run put it, because a reloaded conversation has to be the one the model
	 * already saw - the compaction sidecars are fingerprinted against this projection.
	 * </p>
	 */
	public void testTheTurnContextIsReplayedBesideTheUsersText() {
		String block = "<turn-context>\nTurn: 1\nOpen invoice: RE-2026-0042\n</turn-context>";
		ConversationLog log = new ConversationLog();
		Turn turn = log.startTurn();
		turn.setTurnContext(block);
		turn.setUserParts(List.of(new Part.TextPart("u1", Instant.now(), "Is the payment term okay?")));
		turn.addAssistantPart(new Part.TextPart("p1", Instant.now(), "Yes."));
		turn.addUsage(TokenUsage.EMPTY);
		log.completeTurn();

		Conversation conv = new Conversation();
		ConversationLogReplay.appendHistory(log, conv);

		UserMessage um = (UserMessage) conv.messages().get(0);
		assertEquals(2, um.content().size());
		assertEquals(block, ((TextContent) um.content().get(0)).text());
		assertEquals("Is the payment term okay?", ((TextContent) um.content().get(1)).text());
	}

	/**
	 * A turn no user message started - it opens with subagents' news - replays its context block on
	 * that delivery, the newest user message the live run had.
	 */
	public void testTheTurnContextOfATurnWithoutUserTextIsReplayedOnTheDelivery() {
		String block = "<turn-context>\nTurn: 2\n</turn-context>";
		ConversationLog log = new ConversationLog();
		Turn turn = log.startTurn();
		turn.setTurnContext(block);
		turn.setUserParts(List.of());
		turn.addAssistantPart(new Part.SystemPart("s1", Instant.now(), Part.SystemEventType.SUBAGENT_RESULT,
			"[Subagent results] sa-1 found it"));
		turn.addAssistantPart(new Part.TextPart("p1", Instant.now(), "The subagent found it."));
		turn.addUsage(TokenUsage.EMPTY);
		log.completeTurn();

		Conversation conv = new Conversation();
		ConversationLogReplay.appendHistory(log, conv);

		assertEquals(2, conv.messages().size());
		UserMessage delivery = (UserMessage) conv.messages().get(0);
		assertEquals(2, delivery.content().size());
		assertEquals(block, ((TextContent) delivery.content().get(0)).text());
		assertEquals("[Subagent results] sa-1 found it", ((TextContent) delivery.content().get(1)).text());
	}

	/**
	 * News delivered before the first request of a turn is the newest user message of that request,
	 * so it carries the context block, not the user's text.
	 */
	public void testTheTurnContextIsReplayedOnTheNewestMessageOfTheFirstRequest() {
		String block = "<turn-context>\nTurn: 2\n</turn-context>";
		ConversationLog log = new ConversationLog();
		Turn turn = log.startTurn();
		turn.setTurnContext(block);
		turn.setUserParts(List.of(new Part.TextPart("u1", Instant.now(), "Any news?")));
		turn.addAssistantPart(new Part.SystemPart("s1", Instant.now(), Part.SystemEventType.SUBAGENT_RESULT,
			"[Subagent results] sa-1 found it"));
		turn.addAssistantPart(new Part.TextPart("p1", Instant.now(), "Yes."));
		log.completeTurn();

		Conversation conv = new Conversation();
		ConversationLogReplay.appendHistory(log, conv);

		assertEquals(3, conv.messages().size());
		assertEquals(List.of(new TextContent("Any news?")), ((UserMessage) conv.messages().get(0)).content());
		assertEquals(List.of(new TextContent(block), new TextContent("[Subagent results] sa-1 found it")),
			((UserMessage) conv.messages().get(1)).content());
	}

	/** An answer whose markers were resolved to footnotes is replayed as the model wrote it. */
	public void testTheModelsOwnTextIsReplayed() {
		ConversationLog log = new ConversationLog();
		Turn turn = log.startTurn();
		turn.setUserParts(List.of(new Part.TextPart("u1", Instant.now(), "What is planned?")));
		turn.addAssistantPart(new Part.TextPart("p1", Instant.now(), "The market[1].", List.of(),
			"The [market](tl:1)."));
		log.completeTurn();

		Conversation conv = new Conversation();
		ConversationLogReplay.appendHistory(
			ConversationLogSerializer.fromJson(ConversationLogSerializer.toJson(log)), conv);

		assertEquals(List.of(new TextContent("The [market](tl:1).")),
			((AssistantMessage) conv.messages().get(1)).content());
	}

	/** A message of attachments only has no text of its own, but the one the model was given. */
	public void testAMessageOfAttachmentsOnlyHasText() {
		ConversationLog log = new ConversationLog();
		log.startTurn().setUserParts(List.of(new Part.TextPart("u1", Instant.now(), "")));
		log.completeTurn();

		Conversation conv = new Conversation();
		ConversationLogReplay.appendHistory(log, conv);

		assertEquals(List.of(new TextContent(UserMessage.ATTACHMENTS_ONLY)),
			((UserMessage) conv.messages().get(0)).content());
	}

	/** Rebuilding a memory after its log lost a turn leaves the remaining turns, once. */
	public void testRebuildMemoryReplacesWhatItHeld() {
		ConversationLog log = new ConversationLog();
		for (int i = 1; i <= 2; i++) {
			Turn turn = log.startTurn();
			turn.setUserParts(List.of(new Part.TextPart("u" + i, Instant.now(), "Question " + i)));
			turn.addAssistantPart(new Part.TextPart("p" + i, Instant.now(), "Answer " + i));
			log.completeTurn();
		}
		ConversationMemory memory = ConversationMemory.withDefaults(new TruncatingStrategy(), 200_000);
		ConversationLogReplay.rebuildMemory(log, memory);
		assertEquals(4, memory.messages().size());

		log.removeFrom(1);
		ConversationLogReplay.rebuildMemory(log, memory);

		assertEquals(2, memory.messages().size());
		assertEquals("u1", memory.messages().get(0).id());
	}

	/** Tool calls produce assistant(tool_use) + tool_result pairs. */
	public void testToolCallReplay() {
		ConversationLog log = new ConversationLog();
		Turn turn = log.startTurn();
		turn.setUserParts(List.of(new Part.TextPart("u1", Instant.now(), "Read /tmp")));
		Part.ToolCallPart tc = Part.ToolCallPart.started("tc1", Instant.now(),
			"readFile", "{\"path\":\"/tmp\"}", ToolMode.READ);
		turn.addAssistantPart(tc.completed("contents", Duration.ofMillis(10)));
		turn.addAssistantPart(new Part.TextPart("p1", Instant.now(), "Here it is."));
		turn.addUsage(TokenUsage.EMPTY);
		log.completeTurn();

		Conversation conv = new Conversation();
		ConversationLogReplay.appendHistory(log, conv);

		// user + assistant(with ToolCall) + toolResult + assistant(text)
		assertTrue(conv.messages().size() >= 3);

		// Second message should be assistant with tool call
		AssistantMessage am1 = (AssistantMessage) conv.messages().get(1);
		assertTrue(am1.content().stream().anyMatch(c -> c instanceof ToolCall));

		// Third message should be tool result
		assertTrue(conv.messages().get(2) instanceof ToolResultMessage);
		ToolResultMessage trm = (ToolResultMessage) conv.messages().get(2);
		assertEquals("tc1", trm.toolCallId());
		assertTrue(trm.state() instanceof ToolState.Completed);
	}

	/** Denied tool calls produce denial messages for the LLM. */
	public void testDeniedToolReplay() {
		ConversationLog log = new ConversationLog();
		Turn turn = log.startTurn();
		turn.setUserParts(List.of(new Part.TextPart("u1", Instant.now(), "Delete it")));
		turn.addAssistantPart(Part.ToolCallPart.denied("tc1", Instant.now(),
			"deleteFile", "{}", ToolMode.DATA_WRITE, "User denied: too dangerous"));
		turn.addAssistantPart(new Part.TextPart("p1", Instant.now(), "OK."));
		turn.addUsage(TokenUsage.EMPTY);
		log.completeTurn();

		Conversation conv = new Conversation();
		ConversationLogReplay.appendHistory(log, conv);

		// Should have a tool result with denial text
		boolean hasDenial = false;
		for (var m : conv.messages()) {
			if (m instanceof ToolResultMessage trm && trm.state() instanceof ToolState.Failed f) {
				if (f.error().contains("denied")) {
					hasDenial = true;
				}
			}
		}
		assertTrue("Expected denied tool result", hasDenial);
	}

	/**
	 * A retracted tool call is replayed as a failure, so a reloaded session does not hand the model
	 * a successful write for a change that was never persisted.
	 *
	 * <p>
	 * For a log that does not say what the model was told about the rollback: without this the model
	 * would re-read a green {@code createDocument} and cite its identifier again.
	 * </p>
	 */
	public void testRolledBackToolReplaysAsFailure() {
		ConversationLog log = new ConversationLog();
		Turn turn = log.startTurn();
		turn.setUserParts(List.of(new Part.TextPart("u1", Instant.now(), "Create a document")));
		Part.ToolCallPart tc = Part.ToolCallPart.started("tc1", Instant.now(),
			"createDocument", "{\"name\":\"Q3\"}", ToolMode.DATA_WRITE);
		turn.addAssistantPart(tc.completed("{uuid=4f2c}", Duration.ofMillis(10))
			.rolledBack("Database operation failed."));
		turn.addUsage(TokenUsage.EMPTY);
		log.completeTurn();

		Conversation conv = new Conversation();
		ConversationLogReplay.appendHistory(log, conv);

		ToolResultMessage result = null;
		for (var m : conv.messages()) {
			if (m instanceof ToolResultMessage trm) {
				result = trm;
			}
		}
		assertNotNull("The tool call itself must still be replayed - the model made it.", result);
		assertTrue("A write that never landed must not come back as a success: " + result.state(),
			result.state() instanceof ToolState.Failed);
		String error = ((ToolState.Failed) result.state()).error();
		assertTrue("The replayed failure must say the changes were not persisted: " + error,
			error.contains("NOT persisted"));
		assertTrue("The reason must survive the reload: " + error,
			error.contains("Database operation failed."));
	}

	/** Approval parts are NOT replayed to the LLM. */
	public void testApprovalNotReplayed() {
		ConversationLog log = new ConversationLog();
		Turn turn = log.startTurn();
		turn.setUserParts(List.of(new Part.TextPart("u1", Instant.now(), "Write")));
		turn.addAssistantPart(Part.ApprovalPart.pending("a1", Instant.now(), "tc1",
			"writeFile", "{}", "Write", ToolMode.DATA_WRITE).resolve(
				Part.ApprovalDecision.APPROVED, null, null, Instant.now()));
		turn.addAssistantPart(new Part.TextPart("p1", Instant.now(), "Done."));
		turn.addUsage(TokenUsage.EMPTY);
		log.completeTurn();

		Conversation conv = new Conversation();
		ConversationLogReplay.appendHistory(log, conv);

		// Should have user + assistant only, no approval content
		assertEquals(2, conv.messages().size());
		boolean hasApproval = false;
		for (var m : conv.messages()) {
			if (m instanceof AssistantMessage am) {
				for (var c : am.content()) {
					if (c instanceof TextContent tc && tc.text().contains("approval")) {
						hasApproval = true;
					}
				}
			}
		}
		assertFalse("Approvals should not be in LLM context", hasApproval);
	}

	/** The text and the files of one message are one message for the model, in their order. */
	public void testTextAndFilesAreOneMessage() {
		StoredTestFiles files = new StoredTestFiles();
		Part.FilePart image = files.add("chart.png", "image/png", StoredTestFiles.PNG);
		Part.FilePart pdf = files.add("offer.pdf", "application/pdf", StoredTestFiles.PDF);

		List<Message> messages =
			replayedUserParts(files, new Part.TextPart("u1", Instant.now(), "Compare them."), image, pdf);

		assertEquals(1, messages.size());
		assertEquals("u1", messages.get(0).id());
		assertEquals(List.of(new TextContent("Compare them."),
			new ImageContent("data:image/png;base64," + base64(StoredTestFiles.PNG), "image/png", "chart.png",
				image.fileId()),
			new PdfContent(base64(StoredTestFiles.PDF), "application/pdf", "offer.pdf", pdf.fileId())),
			content(messages.get(0)));
	}

	/** Files without a text are one message, whether the log has an empty text for them or none. */
	public void testFilesOnlyAreOneMessage() {
		StoredTestFiles files = new StoredTestFiles();
		Part.FilePart first = files.add("a.png", "image/png", StoredTestFiles.PNG);
		Part.FilePart second = files.add("b.pdf", "application/pdf", StoredTestFiles.PDF);

		List<Message> withoutText = replayedUserParts(files, first, second);
		assertEquals(1, withoutText.size());
		assertEquals(3, content(withoutText.get(0)).size());
		assertEquals(new TextContent(UserMessage.ATTACHMENTS_ONLY), content(withoutText.get(0)).get(0));

		List<Message> withEmptyText =
			replayedUserParts(files, new Part.TextPart("u1", Instant.now(), ""), first, second);
		assertEquals(1, withEmptyText.size());
		assertEquals(content(withoutText.get(0)), content(withEmptyText.get(0)));
	}

	/** Several texts of one turn stay messages of their own, a file belongs to the text before it. */
	public void testSeveralTextsStayApart() {
		StoredTestFiles files = new StoredTestFiles();
		Part.FilePart file = files.add("data.csv", "text/csv", new byte[] { 'a' });

		List<Message> messages = replayedUserParts(files, new Part.TextPart("u1", Instant.now(), "One"), file,
			new Part.TextPart("u2", Instant.now(), "Two"));

		assertEquals(2, messages.size());
		assertEquals(List.of(new TextContent("One"), new FileContent(file.fileId(), "data.csv", "text/csv", 1)),
			content(messages.get(0)));
		assertEquals(List.of(new TextContent("Two")), content(messages.get(1)));
	}

	/**
	 * Only an image a provider accepts and a PDF are given to the model. What is empty or of another type
	 * is described, and an undeclared type is recognized by the content.
	 */
	public void testWhatTheModelReads() {
		StoredTestFiles files = new StoredTestFiles();
		String unknown = FileContent.UNKNOWN_MEDIA_TYPE;

		assertTrue(replayedFile(files, files.add("a.jpg", "image/jpg", StoredTestFiles.PNG)) instanceof ImageContent);
		assertTrue(replayedFile(files, files.add("a", unknown, StoredTestFiles.PNG)) instanceof ImageContent);
		assertTrue(replayedFile(files, files.add("a", unknown, StoredTestFiles.PDF)) instanceof PdfContent);

		assertTrue(replayedFile(files, files.add("a.svg", "image/svg+xml", StoredTestFiles.PDF)) instanceof FileContent);
		assertTrue(replayedFile(files, files.add("a.pdf", "application/pdf", new byte[0])) instanceof FileContent);
		assertTrue(replayedFile(files, files.add("a.png", "image/png", new byte[0])) instanceof FileContent);
		assertTrue(replayedFile(files, files.add("a", unknown, new byte[] { 1 })) instanceof FileContent);
	}

	/** A file that is not there, or whose reading fails, is named as missing at its place. */
	public void testMissingFile() {
		StoredTestFiles files = new StoredTestFiles();
		Part.FilePart deleted = files.add("offer.pdf", "application/pdf", StoredTestFiles.PDF);
		Part.FilePart kept = files.add("chart.png", "image/png", StoredTestFiles.PNG);
		files.delete(deleted);

		List<ContentPart> content = content(
			replayedUserParts(files, new Part.TextPart("u1", Instant.now(), "Compare."), deleted, kept).get(0));

		TextContent missing = new TextContent(AttachmentNames.unavailable("offer.pdf", deleted.fileId()));
		assertTrue(missing.text(), missing.text().contains("no longer available"));
		assertEquals(3, content.size());
		assertEquals(missing, content.get(1));
		assertTrue(content.get(2) instanceof ImageContent);

		assertEquals("A log without files knows none.", missing, replayedFile(ConversationFiles.NONE, deleted));
		assertEquals(missing, replayedFile(fileId -> {
			throw new IllegalStateException("Not readable.");
		}, deleted));
	}

	private static ContentPart replayedFile(ConversationFiles files, Part.FilePart file) {
		return content(replayedUserParts(files, file).get(0)).get(1);
	}

	private static List<Message> replayedUserParts(ConversationFiles files, Part... parts) {
		ConversationLog log = new ConversationLog();
		log.startTurn().setUserParts(List.of(parts));
		log.completeTurn();
		ConversationLog restored = ConversationLogSerializer.fromJson(ConversationLogSerializer.toJson(log));
		restored.setFiles(files);

		Conversation conv = new Conversation();
		ConversationLogReplay.appendHistory(restored, conv);
		return conv.messages();
	}

	private static List<ContentPart> content(Message message) {
		return ((UserMessage) message).content();
	}

	private static String base64(byte[] content) {
		return Base64.getEncoder().encodeToString(content);
	}
}
