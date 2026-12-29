/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.view;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import junit.framework.Test;

import com.top_logic.ai.chat.history.ChatHistoryService;
import com.top_logic.ai.core.citation.PageArchive;
import com.top_logic.ai.core.execution.ExecutionRecorder;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.screenshots.ScreenshotService;
import com.top_logic.ai.core.screenshots.model.Screenshot;
import com.top_logic.basic.io.StreamUtilities;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.sql.LoggingDataSourceProxy;
import com.top_logic.basic.sql.LoggingDataSourceProxy.StatementAnalyzer;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.tool.boundsec.wrap.BoundedRole;

/**
 * The screenshots and archived web pages of a chat as the browser gets them: every reader of the chat
 * sees them, nobody else does.
 */
public class TestConversationMediaDelivery extends AbstractChatFilesTest {

	private static final String PAGE = "https://example.com/fest";

	/** A further reader of the chat sees its screenshot, an account without a right on it does not. */
	public void testScreenshot() throws Exception {
		String key = screenshotKeys(1).get(0);
		Person ben = account("ben");
		Person carl = account("carl");
		admit(ben, _chat);

		assertEquals(ScreenshotService.PNG_CONTENT_TYPE, readAs(_anna, key).getContentType());
		assertEquals(ScreenshotService.PNG_CONTENT_TYPE, readAs(ben, key).getContentType());
		assertNull(readAs(carl, key));
		assertNull("Nobody is signed in.", readAs(null, key));
	}

	/**
	 * A page read in two chats has one copy, which the readers of either chat see and nobody else; it
	 * stays when a chat is deleted.
	 */
	public void testArchivedPage() throws Exception {
		Person ben = account("ben");
		Person carl = account("carl");
		Person dora = account("dora");
		AgentSession other = newChat(_anna);
		admit(ben, _chat);
		admit(carl, other);

		String key = readPageIn(_chat);
		assertTrue(text(readAs(_anna, key)).contains("Am 4. Juli."));
		assertTrue(text(readAs(ben, key)).contains("Am 4. Juli."));
		assertNull("Read in the other chat only later.", readAs(carl, key));

		assertEquals("The page is stored once.", key, readPageIn(other));
		assertNotNull(readAs(ben, key));
		assertNotNull(readAs(carl, key));
		assertNull(readAs(dora, key));
		assertNull("Nobody is signed in.", readAs(null, key));

		ChatHistoryService.deleteSession(other);
		HistoryUtils.updateSessionRevision();
		assertNotNull("The copy outlives the chat.", readAs(ben, key));
		assertNull("The right ends with the chat.", readAs(carl, key));
	}

	/**
	 * Checking the right to see a picture costs no query per picture: once the chat is shown, neither
	 * the owner nor a further reader needs more than finding the picture. Showing the chat takes the
	 * same number of queries for few pictures and for many.
	 */
	public void testNoQueryPerPictureForTheRight() throws Exception {
		Person ben = account("ben");
		admit(ben, _chat);
		List<String> few = screenshotKeys(2);
		int shownWithFew = queries(() -> assertNotNull(_driver.data(_conversation, transcriptKey())));
		List<String> keys = new ArrayList<>(few);
		keys.addAll(screenshotKeys(20));
		int shownWithMany = queries(() -> assertNotNull(_driver.data(_conversation, transcriptKey())));
		assertTrue(shownWithFew + " queries for few pictures, " + shownWithMany + " for many",
			shownWithMany <= shownWithFew);

		int find = queries(() -> {
			for (String key : keys) {
				String id = key.substring(key.indexOf(ChatControl.DATA_KEY_SEPARATOR) + 1);
				assertTrue(ScreenshotService.getInstance().findById(id).isPresent());
			}
		});
		assertEquals("owner", find, showPictures(_driver, _conversation, keys));
		ChatCommandDriver window = ChatCommandDriver.ownWindow("window-" + System.nanoTime());
		ChatCommandDriver.Conversation conversation = window.conversation(ben);
		try {
			assertEquals("reader", find, showPictures(window, conversation, keys));
		} finally {
			conversation.cleanupTree();
			window.close();
		}
	}

	private String transcriptKey() {
		return ChatControl.DATA_SESSION + ChatControl.DATA_KEY_SEPARATOR + id(_chat);
	}

	/** Shows the chat and then its pictures, and answers the queries made for the pictures. */
	private int showPictures(ChatCommandDriver window, ChatCommandDriver.Conversation conversation,
			List<String> keys) {
		assertNotNull(window.data(conversation, transcriptKey()));
		return queries(() -> {
			for (String key : keys) {
				assertNotNull(window.data(conversation, key));
			}
		});
	}

	private static int queries(Runnable action) {
		ConnectionPool pool = KBUtils.getConnectionPool(PersistencyLayer.getKnowledgeBase());
		LoggingDataSourceProxy dataSource = (LoggingDataSourceProxy) pool.getDataSource();
		AtomicInteger queries = new AtomicInteger();
		Thread testThread = Thread.currentThread();
		StatementAnalyzer counter = (sql, elapsed, rows, calls) -> {
			if (Thread.currentThread() == testThread) {
				queries.addAndGet(calls);
			}
		};
		StatementAnalyzer before = dataSource.getAnalyzer();
		dataSource.setAnalyzer(counter);
		// Only connections created while an analyzer is installed report their statements.
		pool.clear();
		try {
			action.run();
		} finally {
			dataSource.setAnalyzer(before);
			pool.clear();
		}
		return queries.get();
	}

	private static void admit(Person reader, AgentSession chat) {
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			BoundedRole.assignRole(chat, reader, BoundedRole.getRoleByName(READER_ROLE));
			tx.commit();
		}
	}

	/** The keys of new screenshots taken in {@link #_chat}. */
	private List<String> screenshotKeys(int count) {
		List<String> result = new ArrayList<>();
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			for (int n = 0; n < count; n++) {
				Screenshot screenshot =
					ScreenshotService.getInstance().createScreenshot(_chat, n + ".png", PNG, "https://example.com/");
				result.add(ChatControl.DATA_SCREENSHOT + ChatControl.DATA_KEY_SEPARATOR + screenshot.getId());
			}
			tx.commit();
		}
		return result;
	}

	/** Reads the page in a run of the given chat; answers the key of its copy. */
	private String readPageIn(AgentSession chat) {
		PageArchive.Copy copy = PageArchive.getInstance().archive(PAGE, "Sommerfest", "Am 4. Juli.", _anna, null,
			ExecutionRecorder.conversationIdOf(chat));
		HistoryUtils.updateSessionRevision();
		return ChatControl.DATA_ARCHIVED_PAGE + ChatControl.DATA_KEY_SEPARATOR + copy.handle();
	}

	private static String text(BinaryData data) throws Exception {
		return new String(StreamUtilities.readStreamContents(data), StandardCharsets.UTF_8);
	}

	/** The suite, on the services a chat request and its run pass through. */
	public static Test suite() {
		return suite(TestConversationMediaDelivery.class);
	}
}
