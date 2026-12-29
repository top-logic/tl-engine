/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.view;

import java.sql.Statement;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import junit.framework.Test;

import com.top_logic.ai.chat.api.messages.AttachmentDto;
import com.top_logic.ai.chat.api.messages.AttachmentUploadReply;
import com.top_logic.ai.chat.api.messages.ChatSendReply;
import com.top_logic.ai.chat.backend.AttachmentPolicy;
import com.top_logic.ai.chat.backend.BackendFeatures;
import com.top_logic.ai.chat.backend.BackendTurn;
import com.top_logic.ai.chat.backend.ConversationBackend;
import com.top_logic.ai.chat.history.ChatHistoryService;
import com.top_logic.ai.chat.layout.ConversationRuntime;
import com.top_logic.ai.chat.layout.ConversationRuntimes;
import com.top_logic.ai.chat.layout.ScriptedBackend;
import com.top_logic.ai.chat.layout.ScriptedModel;
import com.top_logic.ai.core.agent.event.AgentEvent;
import com.top_logic.ai.core.agent.event.AgentEventListener;
import com.top_logic.ai.core.agent.StopReason;
import com.top_logic.ai.core.cost.Money;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.model.AgentFile;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.message.ContentPart;
import com.top_logic.ai.core.message.FileContent;
import com.top_logic.ai.core.message.Message;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.ai.core.message.ToolCall;
import com.top_logic.ai.core.message.ToolResultMessage;
import com.top_logic.ai.core.message.ToolState;
import com.top_logic.ai.core.message.UserMessage;
import com.top_logic.ai.core.session.Part;
import com.top_logic.ai.core.session.Turn;
import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.dob.meta.MOStructure;
import com.top_logic.knowledge.service.BasicTypes;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.tool.boundsec.wrap.BoundedRole;

/**
 * The files of a message are stored with it, stay with it when it is edited or answered again, and
 * can be handed to a tool; a message that is not sent leaves nothing.
 */
public class TestChatMessageFiles extends AbstractChatFilesTest {

	/** The role of the test configuration that may read and write a conversation of another account. */
	private static final String WRITER_ROLE = "TestChatWriter";

	/** The identifier of a file that does not exist. */
	private static final String UNKNOWN_FILE = "AgentFile:99999999";

	private static final BackendFeatures ALL_BUT_FILES_NARROWED =
		new BackendFeatures(true, true, true, true, true, true, new AttachmentPolicy("image/png", 5, 0, 0), true);

	/** The messages a backend received, in the order they arrived. */
	private final List<BackendTurn> _backendTurns = new CopyOnWriteArrayList<>();

	/** A sent file is a file of its sender without an expiry, which the recorded message refers to. */
	public void testSentFileBelongsToTheConversation() throws Exception {
		attachCsv("data.csv");
		send("Look");

		assertEquals(List.of("data.csv"), stored());
		AgentFile file = _chat.getFiles().get(0);
		assertEquals(_anna, file.getOwner());
		assertNull(file.getExpiresAt());
		assertEquals(storedIds(), ids(filesOf(0)));
		assertEquals("The files went with the message.", List.of(), attached());

		reload();
		assertEquals(storedIds(), ids(filesOf(0)));
	}

	/** Of two files one is taken off: it is deleted, the other goes with the edited message. */
	public void testEditRemovesAFile() throws Exception {
		attachCsv("1.csv");
		attachCsv("2.csv");
		send("Look");
		List<String> before = ids(filesOf(0));

		run(ChatControl.CMD_EDIT_SEND, edit("Look again", List.of(before.get(1))));

		assertEquals(List.of(before.get(1)), storedIds());
		assertEquals(List.of(before.get(1)), ids(filesOf(0)));
		assertTrue(turns().get(0).edited());
		assertEquals(List.of("Look again", "2.csv"), described(lastRequest().get(0)));
	}

	/** Without a statement about the files, all stay; an empty list takes all off. */
	public void testEditKeepsAllFilesWithoutArgument() throws Exception {
		attachCsv("1.csv");
		attachCsv("2.csv");
		send("Look");
		List<String> before = ids(filesOf(0));

		run(ChatControl.CMD_EDIT_SEND, edit("Look again", null));
		assertEquals(before, storedIds());
		assertEquals(before, ids(filesOf(0)));

		run(ChatControl.CMD_EDIT_SEND, edit("Only text", List.of()));
		assertEquals(List.of(), storedIds());
		assertEquals(List.of("Only text"), described(lastRequest().get(0)));
	}

	/** A file of a later message is deleted with it when an earlier message is edited. */
	public void testEditDeletesTheFilesOfLaterMessages() throws Exception {
		attachCsv("1.csv");
		send("First");
		attachCsv("2.csv");
		send("Second");

		run(ChatControl.CMD_EDIT_SEND, edit("Other", null));

		assertEquals(List.of("1.csv"), stored());
		assertEquals(1, turns().size());
	}

	/** Only files of the edited message can be kept; anything else refuses the command unchanged. */
	public void testEditRefusesForeignFiles() throws Exception {
		attachCsv("1.csv");
		send("First");
		attachCsv("2.csv");
		send("Second");
		List<String> before = storedIds();
		List<Turn> turns = List.copyOf(turns());

		for (Object keep : List.of(List.of(before.get(1)), List.of(before.get(0), before.get(1)),
			List.of(UNKNOWN_FILE), List.of(Integer.valueOf(1)), before.get(0), Map.of("id", before.get(0)))) {
			assertStatus(ChatControl.STATUS_FORBIDDEN, command(ChatControl.CMD_EDIT_SEND, edit("Other", keep)));
		}

		assertEquals(before, storedIds());
		assertEquals(turns, turns());
		assertEquals(2, _requests.size());
	}

	/** An edited message needs a text or a file. */
	public void testEditWithoutText() throws Exception {
		attachCsv("1.csv");
		send("Look");
		List<String> before = storedIds();

		assertStatus(ChatControl.STATUS_ERROR, command(ChatControl.CMD_EDIT_SEND, edit(" ", List.of())));
		assertEquals(before, storedIds());
		assertEquals(1, turns().size());

		run(ChatControl.CMD_EDIT_SEND, edit("", before));
		assertEquals(before, storedIds());
		assertEquals(List.of(UserMessage.ATTACHMENTS_ONLY, "1.csv"), described(lastRequest().get(0)));
	}

	/** Answering a message again gives the model the same files, also for a message without a text. */
	public void testRegenerateKeepsTheFiles() throws Exception {
		attachCsv("1.csv");
		send("Look");
		attachCsv("2.csv");
		send("");
		List<String> before = storedIds();
		List<List<ContentPart>> request = lastRequest();

		Map<String, Object> reply = run(ChatControl.CMD_REGENERATE, Map.of());
		assertEquals(Integer.valueOf(1), reply.get(ChatSendReply.REMOVED_TURNS__PROP));
		assertEquals(request, lastRequest());
		assertEquals(before, storedIds());
		assertEquals(List.of(before.get(1)), ids(filesOf(1)));

		run(ChatControl.CMD_EDIT_SEND, edit("Again", null));
		request = lastRequest();
		run(ChatControl.CMD_REGENERATE, Map.of());
		assertEquals(request, lastRequest());
		assertEquals(List.of(before.get(0)), storedIds());

		reload();
		assertEquals(List.of(before.get(0)), ids(filesOf(0)));
	}

	/** A last turn no message of the user opened cannot be answered again, and stays. */
	public void testRegenerateWithoutAMessage() throws Exception {
		attachCsv("1.csv");
		send("Look");
		Turn news = runtime().chatState(_anna).log().startTurn();
		news.setUserParts(List.of(
			new Part.SystemPart("news", Instant.now(), Part.SystemEventType.SUBAGENT_RESULT, "Done.")));
		runtime().chatState(_anna).log().completeTurn();

		assertStatus(ChatControl.STATUS_ERROR, command(ChatControl.CMD_REGENERATE, Map.of()));

		assertEquals(2, turns().size());
		assertEquals(List.of("1.csv"), stored());
	}

	/** Files the answerer does not take leave the message, its files and the conversation as they were. */
	public void testRefusedByThePolicy() throws Exception {
		attachCsv("1.csv");
		send("Look");
		attachCsv("2.csv");
		answerWithBackend(ALL_BUT_FILES_NARROWED);

		assertNothingSent(ChatControl.STATUS_FORBIDDEN);
	}

	/** While a run works, neither a further message nor a changed one is taken. */
	public void testRefusedWhileARunWorks() throws Exception {
		attachCsv("1.csv");
		send("Look");
		CountDownLatch release = new CountDownLatch(1);
		ScriptedModel.install((request, turn) -> {
			awaitRelease(release);
			return List.<ContentPart> of(new TextContent("Done"));
		});
		assertStatus(ChatControl.STATUS_PROCESSING,
			command(ChatControl.CMD_SEND, Map.of(ChatControl.ARG_TEXT, "Second")));
		try {
			attachCsv("2.csv");
			assertNothingSent(ChatControl.STATUS_BUSY);
		} finally {
			release.countDown();
		}
	}

	/** An account that lost the right to write the chat sends nothing, and its file waits. */
	public void testRefusedWithoutTheRight() throws Exception {
		Person ben = account("ben");
		assign(_chat, ben);
		ChatCommandDriver window = ChatCommandDriver.ownWindow("benWindow");
		ChatCommandDriver.Conversation conversation = window.conversation(ben);
		try {
			window.open(conversation, _chat);
			assertEquals(List.of(), window.upload(conversation, id(_chat), "1.csv", "text/csv", CSV)
				.get(AttachmentUploadReply.REASON__PROP));
			try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
				BoundedRole.removeRoleForPerson(_chat, ben, BoundedRole.getRoleByName(WRITER_ROLE));
				tx.commit();
			}

			Map<String, Object> reply = window.command(conversation, ChatControl.CMD_SEND,
				Map.of(ChatControl.ARG_TEXT, "Look", ChatControl.ARG_SESSION_ID, id(_chat), ChatControl.ARG_AGENT, AGENT));

			assertStatus(ChatControl.STATUS_NOT_FOUND, reply);
			assertEquals(1, runtime().attachments(ben).entries().size());
			assertEquals(List.of(), stored());
			assertEquals(List.of(), turns());
		} finally {
			conversation.cleanupTree();
			window.close();
		}
	}

	/** Files that cannot be stored are not stored in part, and the message is not sent. */
	public void testFailureOfTheTransaction() throws Exception {
		send("First");
		attachCsv("1.csv");
		attachCsv(unstorableName());

		assertStatus(ChatControl.STATUS_ERROR, command(ChatControl.CMD_SEND, Map.of(ChatControl.ARG_TEXT, "Look")));

		assertFalse(runtime().isBusy());
		assertEquals(List.of(), stored());
		assertEquals(1, turns().size());
		assertEquals(2, attached().size());
		assertEquals(1, _requests.size());

		send2ndTry();
	}

	/** The first message of a chat that cannot be sent leaves no chat, no file, and its attachment. */
	public void testFailureOfTheFirstMessage() throws Exception {
		ChatCommandDriver.Conversation fresh = _driver.conversation(_anna);
		try {
			int files = allFiles();
			int chats = ChatHistoryService.getSessionsForUser(_anna).size();
			ConversationRuntime begun = ChatCommandDriver.runtime(fresh);
			_driver.upload(fresh, "1.csv", "text/csv", CSV);
			_driver.upload(fresh, unstorableName(), "text/csv", CSV);

			assertStatus(ChatControl.STATUS_ERROR, _driver.command(fresh, ChatControl.CMD_SEND,
				Map.of(ChatControl.ARG_TEXT, "Look", ChatControl.ARG_AGENT, AGENT)));
			HistoryUtils.updateSessionRevision();

			assertEquals(files, allFiles());
			assertEquals(chats, ChatHistoryService.getSessionsForUser(_anna).size());
			assertEquals(2, begun.attachments(_anna).entries().size());

			begun.attachments(_anna).remove(begun.attachments(_anna).entries().get(1).id());
			Map<String, Object> reply = _driver.command(fresh, ChatControl.CMD_SEND,
				Map.of(ChatControl.ARG_TEXT, "Look", ChatControl.ARG_AGENT, AGENT));
			assertStatus(ChatControl.STATUS_PROCESSING, reply);
			String created = (String) reply.get(ChatSendReply.SESSION_ID__PROP);
			awaitIdle(ConversationRuntimes.of(created));
			HistoryUtils.updateSessionRevision();
			assertEquals(List.of("1.csv"), ((AgentSession) ChatHistoryService.findAnySessionById(created)).getFiles()
				.stream().map(AgentFile::getName).toList());
		} finally {
			fresh.cleanupTree();
		}
	}

	/** A backend gets the files of a message when it is sent, edited and answered again. */
	public void testBackendGetsTheFiles() throws Exception {
		answerWithBackend(BackendFeatures.INTERNAL);
		attachCsv("1.csv");
		attach("2.png", "image/png", PNG);
		send("Look");
		List<String> before = storedIds();
		assertEquals(List.of("1.csv", "2.png"), backendFiles());
		AttachmentDto csv = _backendTurns.get(0).attachments().get(0);
		assertEquals("text/csv", csv.getMimeType());
		assertEquals(CSV.length, csv.getSize());
		assertEquals(Base64.getEncoder().encodeToString(CSV), csv.getBase64Data());

		run(ChatControl.CMD_REGENERATE, Map.of());
		assertEquals(List.of("1.csv", "2.png"), backendFiles());
		assertEquals(before, storedIds());

		run(ChatControl.CMD_EDIT_SEND, edit("Other", List.of(before.get(1))));
		assertEquals(List.of("2.png"), backendFiles());
		assertEquals(List.of(before.get(1)), storedIds());

		reload();
		run(ChatControl.CMD_REGENERATE, Map.of());
		assertEquals(List.of("2.png"), backendFiles());
	}

	/** A message whose file is gone cannot be sent to a backend again; it stays as it is. */
	public void testFailureOfARegenerateKeepsTheMessage() throws Exception {
		answerWithBackend(BackendFeatures.INTERNAL);
		attachCsv("1.csv");
		attachCsv("2.csv");
		send("Look");
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			_chat.getFiles().get(0).tDelete();
			tx.commit();
		}
		List<Turn> turns = List.copyOf(turns());

		assertStatus(ChatControl.STATUS_ERROR, command(ChatControl.CMD_REGENERATE, Map.of()));

		assertEquals(turns, turns());
		assertEquals(List.of("2.csv"), stored());
		assertEquals(1, AgentExecutionStore.getInstance().conversationTurns(_chat).size());
		assertFalse(runtime().isBusy());
	}

	/**
	 * A database error while the replaced turns are removed removes nothing, neither from the live
	 * conversation nor from what is recorded.
	 */
	public void testDatabaseErrorDuringTheTruncation() throws Exception {
		attachCsv("1.csv");
		attachCsv("2.csv");
		send("Look");
		send("Second");
		List<Turn> turns = List.copyOf(turns());
		List<String> before = storedIds();

		ConnectionPool pool = KBUtils.getConnectionPool(PersistencyLayer.getKnowledgeBase());
		PooledConnection connection = pool.borrowWriteConnection();
		try {
			// The rows of the runs are locked by another transaction, so that they cannot be deleted.
			String table = ((MOStructure) AgentExecutionStore.getInstance().executionsOf(_chat).get(0).tTable())
				.getDBMapping().getDBName();
			try (Statement lock = connection.createStatement()) {
				lock.executeUpdate("UPDATE " + pool.getSQLDialect().tableRef(table) + " SET "
					+ pool.getSQLDialect().columnRef(BasicTypes.IDENTIFIER_DB_NAME) + " = "
					+ pool.getSQLDialect().columnRef(BasicTypes.IDENTIFIER_DB_NAME));
			}

			assertStatus(ChatControl.STATUS_ERROR, command(ChatControl.CMD_EDIT_SEND, edit("Other", List.of())));
			assertStatus(ChatControl.STATUS_ERROR, command(ChatControl.CMD_REGENERATE, Map.of()));
		} finally {
			connection.rollback();
			pool.releaseWriteConnection(connection);
		}

		assertFalse(runtime().isBusy());
		assertEquals(turns, turns());
		assertEquals(before, storedIds());
		assertEquals(2, AgentExecutionStore.getInstance().conversationTurns(_chat).size());
		assertEquals(2, _requests.size());

		reload();
		assertEquals(2, turns().size());
		assertEquals(before, ids(filesOf(0)));

		run(ChatControl.CMD_EDIT_SEND, edit("Other", List.of(before.get(0))));
		assertEquals(List.of(before.get(0)), storedIds());
		assertEquals(1, turns().size());
	}

	/** A message whose run fails before it starts is on record with its files, and can be answered again. */
	public void testMessageOfAFailedStartIsRecorded() throws Exception {
		ConversationBackend failing = new TestBackend(BackendFeatures.INTERNAL) {
			@Override
			public String send(BackendTurn turn, AgentEventListener sink, CancellationToken cancel) {
				throw new IllegalStateException("Not reachable.");
			}
		};
		ScriptedBackend.install(subject -> failing);
		attachCsv("1.csv");
		send("Look");

		reload();
		assertEquals(1, turns().size());
		assertEquals(storedIds(), ids(filesOf(0)));
		assertEquals(List.of("1.csv"), stored());

		answerWithBackend(BackendFeatures.INTERNAL);
		run(ChatControl.CMD_REGENERATE, Map.of());
		assertEquals(List.of("1.csv"), backendFiles());
	}

	/** The agent hands a file of the message to a tool by the identifier it was told. */
	public void testToolGetsTheFile() throws Exception {
		callToolWithNamedFile();
		attachCsv("data.csv");
		send("Read it");

		assertToolReadTheFile();
	}

	/** Whoever takes part in the chat has the agent read a file another one sent. */
	public void testToolGetsTheFileForAnotherParticipant() throws Exception {
		attachCsv("data.csv");
		send("Look");
		Person ben = account("ben");
		assign(_chat, ben);
		callToolWithNamedFile();

		sendAs(ben, _chat, "Read it");

		assertToolReadTheFile();
		assertEquals("The file stays its sender's.", _anna, _chat.getFiles().get(0).getOwner());
	}

	/** An account that may not read the chat gets none of its files, even if it knows the identifier. */
	public void testToolDoesNotGetTheFileOfAForeignChat() throws Exception {
		attachCsv("data.csv");
		send("Look");
		String fileId = storedIds().get(0);
		Person carl = account("carl");
		AgentSession own = newChat(carl);
		callTool(messages -> fileId);

		sendAs(carl, own, "Read " + fileId);

		String refused = ((ToolState.Failed) toolResult()).error();
		assertFalse(refused, refused.contains("a;b") || refused.contains("data.csv"));

		callTool(messages -> UNKNOWN_FILE);
		sendAs(carl, own, "Read another one");
		assertEquals("Refused like a file that does not exist.",
			refused.replace(fileId, "ID"), ((ToolState.Failed) toolResult()).error().replace(UNKNOWN_FILE, "ID"));
	}

	private void sendAs(Person account, AgentSession chat, String text) throws Exception {
		ChatCommandDriver window = ChatCommandDriver.ownWindow("window-" + account.getName());
		ChatCommandDriver.Conversation conversation = window.conversation(account);
		try {
			window.open(conversation, chat);
			assertStatus(ChatControl.STATUS_PROCESSING, window.command(conversation, ChatControl.CMD_SEND,
				Map.of(ChatControl.ARG_TEXT, text, ChatControl.ARG_SESSION_ID, id(chat), ChatControl.ARG_AGENT, AGENT)));
			awaitIdle(ConversationRuntimes.of(id(chat)));
			HistoryUtils.updateSessionRevision();
		} finally {
			conversation.cleanupTree();
			window.close();
		}
	}

	private static void assign(AgentSession chat, Person account) {
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			BoundedRole.assignRole(chat, account, BoundedRole.getRoleByName(WRITER_ROLE));
			tx.commit();
		}
		HistoryUtils.updateSessionRevision();
	}

	/** Which file the model names in its tool call. */
	private interface Choice {
		String fileId(List<Message> messages);
	}

	/** Lets the model call the tool with the identifier the last message with a file names. */
	private void callToolWithNamedFile() {
		callTool(messages -> {
			String result = null;
			for (Message message : messages) {
				if (message instanceof UserMessage user) {
					for (ContentPart part : user.content()) {
						result = part instanceof FileContent file ? file.fileId() : result;
					}
				}
			}
			return result;
		});
	}

	private void callTool(Choice choice) {
		ScriptedModel.install((request, turn) -> {
			_requests.add(request.messages());
			List<Message> messages = request.messages();
			if (messages.get(messages.size() - 1) instanceof ToolResultMessage) {
				return List.<ContentPart> of(new TextContent("Read."));
			}
			return List.<ContentPart> of(new ToolCall("call-" + _requests.size(), FileReadingTool.READ_ATTACHED_FILE,
				"{\"file\": \"" + choice.fileId(messages) + "\"}"));
		});
	}

	private void assertToolReadTheFile() {
		String result = ((ToolState.Completed) toolResult()).result();
		assertTrue(result, result.contains("data.csv: a;b\n1;2"));
	}

	/** The result the last request reports of the tool call before it. */
	private ToolState toolResult() {
		List<Message> last = _requests.get(_requests.size() - 1);
		return ((ToolResultMessage) last.get(last.size() - 1)).state();
	}

	/**
	 * Tries to send the attached file, to edit the first message and to answer it again: each is answered
	 * with the given status and leaves conversation, files and attachments as they were.
	 */
	private void assertNothingSent(String status) {
		List<Turn> turns = List.copyOf(turns());
		List<String> before = storedIds();
		int recorded = AgentExecutionStore.getInstance().conversationTurns(_chat).size();

		assertStatus(status, command(ChatControl.CMD_SEND, Map.of(ChatControl.ARG_TEXT, "Look")));
		assertStatus(status, command(ChatControl.CMD_EDIT_SEND, edit("Other", null)));
		assertStatus(status, command(ChatControl.CMD_REGENERATE, Map.of()));

		assertEquals(turns, turns());
		assertEquals(before, storedIds());
		assertEquals(recorded, AgentExecutionStore.getInstance().conversationTurns(_chat).size());
		assertEquals(List.of("2.csv"), attached());
	}

	/** After a failure, the message is sent without the file that could not be stored. */
	private void send2ndTry() throws Exception {
		runtime().attachments(_anna).remove(runtime().attachments(_anna).entries().get(1).id());
		send("Look");
		assertEquals(List.of("1.csv"), stored());
		assertEquals(2, turns().size());
	}

	private static String unstorableName() {
		return "x".repeat(5000) + ".csv";
	}

	private static void awaitRelease(CountDownLatch release) {
		try {
			assertTrue(release.await(60, TimeUnit.SECONDS));
		} catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
		}
	}

	private static Map<String, Object> edit(String text, Object keepFiles) {
		return keepFiles == null
			? Map.of(ChatControl.ARG_TEXT, text, ChatControl.ARG_FROM_TURN, Integer.valueOf(0))
			: Map.of(ChatControl.ARG_TEXT, text, ChatControl.ARG_FROM_TURN, Integer.valueOf(0),
				ChatControl.ARG_KEEP_FILES, keepFiles);
	}

	private static List<String> ids(List<Part.FilePart> files) {
		return files.stream().map(Part.FilePart::fileId).toList();
	}

	/** The texts of a message and the names of its files. */
	private static List<String> described(List<ContentPart> content) {
		return content.stream()
			.map(part -> part instanceof FileContent file ? file.name() : ((TextContent) part).text()).toList();
	}

	/** Names of the files the backend received with the last message. */
	private List<String> backendFiles() {
		return _backendTurns.get(_backendTurns.size() - 1).attachments().stream()
			.map(AttachmentDto::getFileName).toList();
	}

	private void answerWithBackend(BackendFeatures features) {
		ConversationBackend backend = new TestBackend(features);
		ScriptedBackend.install(subject -> backend);
	}

	/** A backend that records each message. */
	private class TestBackend implements ConversationBackend {

		private final BackendFeatures _features;

		TestBackend(BackendFeatures features) {
			_features = features;
		}

		@Override
		public String agentName() {
			return "test-backend";
		}

		@Override
		public BackendFeatures features() {
			return _features;
		}

		@Override
		public String send(BackendTurn turn, AgentEventListener sink, CancellationToken cancel) {
			_backendTurns.add(turn);
			String runId = "backend-" + System.nanoTime();
			TokenUsage usage = new TokenUsage(10, 5, 0, 0, 0);
			sink.onEvent(new AgentEvent.RunStarted(runId, 0, Instant.now(), null));
			sink.onEvent(new AgentEvent.TurnStarted(runId, 1, Instant.now()));
			sink.onEvent(new AgentEvent.TurnCompleted(runId, 1, Instant.now(), usage, List.of()));
			sink.onEvent(new AgentEvent.RunCompleted(runId, 1, Instant.now(), StopReason.COMPLETE, usage,
				new Money(0.001, Money.USD)));
			return "";
		}
	}

	/** The suite, on the services a chat request and its run pass through. */
	public static Test suite() {
		return suite(TestChatMessageFiles.class);
	}
}
