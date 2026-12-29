/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.view;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import junit.framework.Test;

import com.top_logic.ai.chat.history.ChatHistoryService;
import com.top_logic.ai.chat.layout.BusyWorker;
import com.top_logic.ai.chat.layout.ChatProcessor;
import com.top_logic.ai.chat.layout.ScriptedModel;
import com.top_logic.ai.core.agent.event.AgentEvent;
import com.top_logic.ai.core.message.ContentPart;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.session.ConversationLog;
import com.top_logic.ai.core.session.ConversationLogListener;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.tool.boundsec.wrap.BoundedRole;
import com.top_logic.util.Resources;
import com.top_logic.util.TLContextManager;

/**
 * A window of another account that may read a chat follows it live: the page opens without a chosen
 * chat, the reader picks the chat, and the owner goes on in it.
 */
public class TestChatReaderFollows extends AbstractChatFilesTest {

	private static final String WINDOW = "followingWindow";

	private static final String INPUT = "followedChat";

	private static final String MESSAGE_SENT = "\"event\":\"message_sent\"";

	private static final String MESSAGE_COMPLETE = "\"event\":\"message_complete\"";

	private static final String RUN_COMPLETED = "\"event\":\"run_completed\"";

	private static final String FOR_ANOTHER = "\"forAnother\":true";

	private static final long TIMEOUT_MILLIS = 30_000;

	/** Longer than the interval of the frames, and than the one the right to read is taken for granted. */
	private static final long QUIET_MILLIS = 1_500;

	private Person _ben;

	private ChatCommandDriver _bensDriver;

	private ChatCommandDriver.Conversation _bens;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_ben = account("ben");
		_bensDriver = ChatCommandDriver.ownWindow(WINDOW);
		_bensDriver.registerChannel(INPUT, new DefaultViewChannel(INPUT));
		_bens = _bensDriver.conversation(_ben, ChatConversationElement.Config.INPUT + "='" + INPUT + "'", "");
		_bensDriver.inWindow(() -> {
			_bens.write(new TagWriter());
			return null;
		});
	}

	@Override
	protected void tearDown() throws Exception {
		_bens.cleanupTree();
		_bensDriver.close();
		super.tearDown();
	}

	/** Message with its file, answer, and the edit that replaces both. */
	public void testAReaderGetsMessageAnswerAndEdit() throws Exception {
		grantRead();
		openAsBen();

		attachCsv("table.csv");
		send("What is in it?");
		awaitFrame(MESSAGE_COMPLETE);
		assertTrue("The message with its file: " + _bens.deliveredFrames(), _bens.deliveredFrames().stream()
			.anyMatch(f -> f.contains(MESSAGE_SENT) && f.contains("What is in it?") && f.contains("table.csv")));
		assertTrue("The answer: " + _bens.deliveredFrames(), hasFrame("Answer 1"));

		int before = _bens.deliveredFrames().size();
		run(ChatControl.CMD_EDIT_SEND, Map.of(ChatControl.ARG_TEXT, "Edited", ChatControl.ARG_FROM_TURN, Integer.valueOf(0)));
		await("The answer to the edited message.", () -> since(before).stream().anyMatch(f -> f.contains("Answer 2")));
		assertTrue("The edit names the turn it replaces: " + since(before), since(before).stream()
			.anyMatch(f -> f.contains(MESSAGE_SENT) && f.contains("Edited") && f.contains("\"edited\":true")));
	}

	/** The owner stops the run. */
	public void testAReaderGetsTheStop() throws Exception {
		grantRead();
		openAsBen();
		CountDownLatch working = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		ScriptedModel.install((request, turn) -> {
			working.countDown();
			awaitLatch(release);
			return List.<ContentPart> of(new TextContent("Late"));
		});
		try {
			assertStatus(ChatControl.STATUS_PROCESSING, command(ChatControl.CMD_SEND, Map.of(ChatControl.ARG_TEXT, "Go")));
			awaitLatch(working);
			awaitFrame(MESSAGE_SENT);
			assertFalse(hasFrame(RUN_COMPLETED));
			command(ChatControl.CMD_CANCEL, Map.of());
		} finally {
			release.countDown();
		}
		awaitFrame(RUN_COMPLETED);
	}

	/** The run waits for a worker: the reader reads so in the language of the own window. */
	public void testAReaderGetsTheWaitingNotice() throws Exception {
		grantRead();
		Locale owners = Resources.getCurrentLocale();
		Locale readers = Locale.GERMAN.getLanguage().equals(owners.getLanguage()) ? Locale.ENGLISH : Locale.GERMAN;
		_bensDriver.inWindow(() -> {
			TLContextManager.getSubSession().setCurrentLocale(readers);
			return null;
		});
		openAsBen();
		String notice = ChatProcessor.waitingText(Resources.getInstance(readers), 1);
		assertFalse(notice.equals(ChatProcessor.waitingText(Resources.getInstance(owners), 1)));

		try (BusyWorker worker = new BusyWorker()) {
			assertStatus(ChatControl.STATUS_PROCESSING, command(ChatControl.CMD_SEND, Map.of(ChatControl.ARG_TEXT, "Go")));
			awaitFrame("\"event\":\"run_waiting\"");
			assertTrue("The notice: " + _bens.deliveredFrames(), hasFrame(notice));
			worker.release();
			awaitIdle();
		}
		awaitFrame(MESSAGE_COMPLETE);
	}

	/** An account without Read that has the chat on its channel gets nothing. */
	public void testAnAccountWithoutReadGetsNothing() throws Exception {
		openAsBen();
		assertNull(ChatCommandDriver.runtime(_bens));

		send("Secret");
		Thread.sleep(QUIET_MILLIS);

		assertEquals(List.of(), _bens.deliveredFrames());
		assertEquals("", _bens.state(ChatConversationControl.STATE_TITLE));
	}

	/** From the next message on, a reader who lost the right gets nothing, and the chat leaves the window. */
	public void testAWithdrawnRightEndsTheFrames() throws Exception {
		grantRead();
		openAsBen();
		send("First");
		awaitFrame(MESSAGE_COMPLETE);

		try (LiveWindow live = LiveWindow.open(_ben, WINDOW, _bensDriver.inWindow(TLContextManager::getSubSession))) {
			role(false);
			int before = _bens.deliveredFrames().size();
			send("Secret");

			await("The window shows no chat any more.", () -> ChatCommandDriver.runtime(_bens) == null);
			Thread.sleep(QUIET_MILLIS);
			assertEquals("Nothing of the message or its answer.", List.of(), since(before));
			assertEquals(Boolean.TRUE, _bens.state(ChatConversationControl.STATE_NONE_CHOSEN));
			assertEquals("", _bens.state(ChatConversationControl.STATE_TITLE));
			assertFalse("The run is not observed any more.", runtime().isShownTo(_ben));
		}
	}

	/** A render of a window whose account lost the right, before anything new was told. */
	public void testAWithdrawnRightShowsInTheSnapshot() throws Exception {
		grantRead();
		openAsBen();
		assertEquals(id(_chat), _bensDriver.inWindow(_bens::snapshot).getSessionId());

		role(false);

		assertFalse(id(_chat).equals(_bensDriver.inWindow(_bens::snapshot).getSessionId()));
		assertNull(_bensDriver.inWindow(_bens::snapshot).getTranscript());
	}

	/** Unsent text and files stay with their account. */
	public void testDraftsStayPrivate() throws Exception {
		grantRead();
		openAsBen();
		assertTrue("The reader observes the chat.", runtime().isShownTo(_ben));

		attachCsv("unsent.csv");
		command(ChatControl.CMD_SET_DRAFT, Map.of(ChatControl.ARG_TEXT, "Unsent words"));
		Thread.sleep(QUIET_MILLIS);

		assertEquals("Unsent words", runtime().draft(_anna));
		assertEquals(List.of(), _bens.deliveredFrames());
		assertEquals("", runtime().draft(_ben));
	}

	/** An approval asked of the owner reaches the reader as one of another account. */
	public void testAnApprovalIsNotTheReaders() throws Exception {
		grantRead();
		openAsBen();
		AgentEvent asked = new AgentEvent.ApprovalRequired("run-1", 1, Instant.now(), "call-1", "request-1",
			"editText", "{}", "Writes a text.", Duration.ofMinutes(5));

		ChatProcessor.streamForwarder(runtime(), runtime().chatState(_anna), _anna,
			new ConversationLogListener(new ConversationLog())).onEvent(asked);

		awaitFrame("request-1");
		assertTrue("Marked: " + _bens.deliveredFrames(), hasFrame(FOR_ANOTHER));
	}

	/** The header names the chat of the other account, also after a rename. */
	public void testTheTitleFollowsARename() throws Exception {
		grantRead();
		openAsBen();
		assertEquals(ChatHistoryService.getTitle(_chat), _bens.state(ChatConversationControl.STATE_TITLE));

		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			_chat.setTitle("Renamed");
			tx.commit();
		}
		_bensDriver.deliverCommits();

		assertEquals("Renamed", _bens.state(ChatConversationControl.STATE_TITLE));
	}

	private void openAsBen() {
		_bensDriver.open(_bens, _chat);
	}

	private void grantRead() {
		role(true);
	}

	private void role(boolean granted) {
		BoundedRole role = BoundedRole.getRoleByName(READER_ROLE);
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			if (granted) {
				BoundedRole.assignRole(_chat, _ben, role);
			} else {
				BoundedRole.removeRoleForPerson(_chat, _ben, role);
			}
			tx.commit();
		}
		HistoryUtils.updateSessionRevision();
	}

	private boolean hasFrame(String content) {
		return _bens.deliveredFrames().stream().anyMatch(frame -> frame.contains(content));
	}

	private List<String> since(int index) {
		List<String> frames = _bens.deliveredFrames();
		return frames.subList(index, frames.size());
	}

	private void awaitFrame(String content) throws InterruptedException {
		await("No frame with " + content, () -> hasFrame(content));
	}

	private void await(String message, BooleanSupplier condition) throws InterruptedException {
		long deadline = System.currentTimeMillis() + TIMEOUT_MILLIS;
		while (!condition.getAsBoolean()) {
			assertTrue(message + " Got: " + _bens.deliveredFrames(), System.currentTimeMillis() < deadline);
			Thread.sleep(20);
		}
	}

	private static void awaitLatch(CountDownLatch latch) {
		try {
			assertTrue("Not released.", latch.await(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS));
		} catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new AssertionError(ex);
		}
	}

	/** The suite of tests. */
	public static Test suite() {
		return suite(TestChatReaderFollows.class);
	}
}
