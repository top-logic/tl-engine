/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.view;

import java.text.DateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import junit.framework.Test;

import com.top_logic.ai.core.document.DocumentContent;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.execution.model.DocumentKind;
import com.top_logic.ai.core.execution.model.GeneratedDocument;
import com.top_logic.ai.core.execution.model.UserMemory;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;

/**
 * Tests the rows of the lists of chats and memories of the shipped chat page
 * {@code tl-chat/albert.view.xml}.
 */
public class TestAlbertRows extends AbstractChatPageRowsTest {

	/** The id of the list of memories. */
	private static final String MEMORIES = "memories";

	/** The view with the list of documents, which the chat page embeds. */
	private static final String DOCUMENTS_VIEW = "/WEB-INF/views/tl-chat/chat-documents.view.xml";

	/** The id of the list of documents. */
	private static final String DOCUMENTS = "documents";

	/** The channel holding the object open in the pane. */
	private static final String PANE_ITEM = "paneItem";

	/** The channel holding the open chat. */
	private static final String CHAT_SESSION = "chatSession";

	@Override
	protected String viewPath() {
		return "/WEB-INF/views/tl-chat/albert.view.xml";
	}

	/** The list of documents, which the page embeds, asks the same way. */
	public void testQuestionsOfTheDocumentsNameInvisibleCharacters() throws Exception {
		assertQuestionsNameInvisibleCharacters(DOCUMENTS_VIEW);
	}

	/** Every account sees its own memories only, also the administrator. */
	public void testOwnMemoriesOnly() throws Exception {
		UserMemory annasMemory = memory(_anna);
		UserMemory annasOtherMemory = memory(_anna);
		UserMemory bertsMemory = memory(_bert);
		UserMemory administratorsMemory = memory(_administrator);

		assertEquals(Set.of(annasMemory, annasOtherMemory), rows(_anna, MEMORIES, Map.of()));
		assertEquals(Set.of(bertsMemory), rows(_bert, MEMORIES, Map.of()));
		assertEquals(Set.of(administratorsMemory), rows(_administrator, MEMORIES, Map.of()));
	}

	/**
	 * With an object open that chats of the account are about, the list shows these chats, and no
	 * chat of another account about the same object.
	 */
	public void testChatsAboutTheOpenObject() throws Exception {
		UserMemory object = memory(_administrator);
		chat(_administrator);
		AgentSession about = chatAbout(_administrator, object);
		chatAbout(_anna, object);

		assertEquals(Set.of(about), rows(_administrator, CHATS, Map.of(PANE_ITEM, object)));

		UserMemory annasObject = memory(_anna);
		AgentSession annasChat = chatAbout(_anna, annasObject);
		assertEquals(Set.of(annasChat), rows(_anna, CHATS, Map.of(PANE_ITEM, annasObject)));
	}

	/** The open chat stays in the list, whether it is about the open object or not. */
	public void testOpenChatStaysInTheList() throws Exception {
		UserMemory object = memory(_anna);
		AgentSession open = chat(_anna);
		chat(_anna);
		AgentSession about = chatAbout(_anna, object);

		assertEquals(Set.of(about, open), rows(_anna, CHATS, Map.of(PANE_ITEM, object, CHAT_SESSION, open)));
		assertEquals(Set.of(about), rows(_anna, CHATS, Map.of(PANE_ITEM, object, CHAT_SESSION, about)));
	}

	/** An object no chat of the account is about does not restrict the list. */
	public void testObjectWithoutChatsShowsAllChats() throws Exception {
		UserMemory object = memory(_administrator);
		AgentSession first = chat(_administrator);
		AgentSession second = chatAbout(_administrator, memory(_administrator));
		chatAbout(_anna, object);

		assertEquals(Set.of(first, second), rows(_administrator, CHATS, Map.of(PANE_ITEM, object)));
		assertEquals(Set.of(first, second),
			rows(_administrator, CHATS, Map.of(PANE_ITEM, object, CHAT_SESSION, first)));
	}

	/** An object that was deleted while the pane still holds it does not restrict the list. */
	public void testDeletedObjectShowsAllChats() throws Exception {
		UserMemory object = memory(_anna);
		AgentSession other = chat(_anna);
		AgentSession about = chatAbout(_anna, object);
		assertEquals(Set.of(about), rows(_anna, CHATS, Map.of(PANE_ITEM, object)));

		delete(object);

		assertEquals(Set.of(about, other), rows(_anna, CHATS, Map.of(PANE_ITEM, object)));
	}

	/** A memory shows the day it was kept in the date format of the reader. */
	public void testMemoryShowsTheDateOfTheReader() throws Exception {
		UserMemory memory = memory(_anna);

		for (Locale locale : new Locale[] { Locale.GERMANY, Locale.US }) {
			String line = computedLine(viewPath(), MEMORIES, _anna, locale, memory);
			assertTrue(line, line.endsWith(" - " + day(memory.getCreatedAt(), locale)));
		}
	}

	/** A document shows the day it was created in the date format of the reader. */
	public void testDocumentShowsTheDateOfTheReader() throws Exception {
		AgentSession chat = chat(_anna);
		GeneratedDocument document;
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			document = GeneratedDocument.create(chat, "Plan", DocumentKind.markdownClassifier(),
				DocumentContent.text("# Plan"));
			tx.commit();
		}

		for (Locale locale : new Locale[] { Locale.GERMANY, Locale.US }) {
			String line = computedLine(DOCUMENTS_VIEW, DOCUMENTS, _anna, locale, document);
			assertTrue(line, line.endsWith(" - " + day(document.getCreatedAt(), locale)));
		}
	}

	private static String day(Date date, Locale locale) {
		DateFormat format = DateFormat.getDateInstance(DateFormat.MEDIUM, locale);
		format.setTimeZone(ThreadContext.getTimeZone());
		return format.format(date);
	}

	/** See {@link AbstractChatPageRowsTest#suite(Class)}. */
	public static Test suite() {
		return suite(TestAlbertRows.class);
	}

}
