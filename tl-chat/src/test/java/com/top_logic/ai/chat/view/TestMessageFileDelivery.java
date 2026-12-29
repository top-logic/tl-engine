/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.view;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Map;

import junit.framework.Test;

import com.top_logic.ai.chat.api.messages.ChatSendReply;
import com.top_logic.ai.chat.api.messages.ChatSessionDetailResponse;
import com.top_logic.ai.chat.api.messages.MessageFileDto;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.io.StreamUtilities;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.json.JSON;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.tool.boundsec.wrap.BoundedRole;

/**
 * The files of a message as the browser gets them: every reader of the chat reads them, nobody else
 * does, and only a picture is displayed by the browser.
 */
public class TestMessageFileDelivery extends AbstractChatFilesTest {

	/** The role of the test configuration that may read a conversation but not write it. */
	private static final String READER_ROLE = "TestChatReader";

	private static final byte[] HTML = "<html><script>alert(1)</script></html>".getBytes(StandardCharsets.US_ASCII);

	private static final byte[] SVG =
		"<svg xmlns='http://www.w3.org/2000/svg'><script>alert(1)</script></svg>".getBytes(StandardCharsets.US_ASCII);

	/** A further reader of the chat gets the file, an account without a right on the chat does not. */
	public void testReaderAndStranger() throws Exception {
		attachCsv("1.csv");
		send("Look");
		String key = key(storedIds().get(0));
		assertContent(CSV, _driver.data(_conversation, key));

		Person ben = account("ben");
		Person carl = account("carl");
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			BoundedRole.assignRole(_chat, ben, BoundedRole.getRoleByName(READER_ROLE));
			tx.commit();
		}

		assertContent(CSV, readAs(ben, key));
		assertNull(readAs(carl, key));
		assertNull("Nobody is signed in.", readAs(null, key));

		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			BoundedRole.removeRoleForPerson(_chat, ben, BoundedRole.getRoleByName(READER_ROLE));
			tx.commit();
		}
		assertNull("The right ends with the right on the chat.", readAs(ben, key));
	}

	/** A key that names no file is answered as not found. */
	public void testUnknownFile() {
		for (String id : List.of("AgentFile:99999999", "NoSuchType:1", "AgentFile", "", "AgentFile:x")) {
			assertNull(id, _driver.data(_conversation, key(id)));
		}
		assertNull(_driver.data(_conversation, ChatControl.DATA_FILE));
	}

	/** The browser displays a picture, recognized by its content and not by what was declared. */
	public void testPictureIsDisplayed() throws Exception {
		attach("a.png", "image/png", PNG);
		attach("b.html", "text/html", PNG);
		send("Look");

		for (String id : storedIds()) {
			BinaryData data = _driver.data(_conversation, key(id));
			assertContent(PNG, data);
			assertEquals("image/png", data.getContentType());
			assertFalse(_conversation.isAttachment(key(id), data));
		}
	}

	/** Everything else is saved, also a page that was declared to be a picture. */
	public void testEverythingElseIsSaved() throws Exception {
		assertSaved("page.html", "text/html", HTML);
		assertSaved("drawing.svg", "image/svg+xml", SVG);
		assertSaved("fake.png", "image/png", HTML);
		assertSaved("fake.svg.png", "image/png", SVG);
		assertSaved("text.pdf", "application/pdf", PDF);
		assertSaved("data.csv", "text/csv", CSV);
	}

	private void assertSaved(String name, String type, byte[] content) throws Exception {
		attach(name, type, content);
		send("Look");
		List<String> ids = storedIds();
		String key = key(ids.get(ids.size() - 1));
		BinaryData data = _driver.data(_conversation, key);
		assertContent(content, data);
		assertEquals(name, data.getName());
		assertTrue(name, _conversation.isAttachment(key, data));
		assertFalse(name, data.getContentType().equals("image/png"));
	}

	/** Other items of the chat stay displayed. */
	public void testOtherItemsAreNoAttachments() throws Exception {
		send("Look");
		String key = ChatControl.DATA_SESSION + ChatControl.DATA_KEY_SEPARATOR + id(_chat);
		assertFalse(_conversation.isAttachment(key, _driver.data(_conversation, key)));
		assertFalse(_conversation.isAttachment(null, _driver.data(_conversation, key)));
	}

	/** The transcript names the files that expired or were deleted, and their content is not found. */
	public void testMissingFiles() throws Exception {
		attachCsv("1.csv");
		attachCsv("2.csv");
		attachCsv("3.csv");
		send("Look");
		List<String> ids = storedIds();
		assertEquals(List.of(), missing());

		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			_chat.getFiles().get(0).setExpiresAt(new Date(System.currentTimeMillis() - 1000));
			_chat.getFiles().get(1).tDelete();
			tx.commit();
		}

		assertEquals(ids.subList(0, 2), missing());
		assertNull(_driver.data(_conversation, key(ids.get(0))));
		assertNull(_driver.data(_conversation, key(ids.get(1))));
		assertContent(CSV, _driver.data(_conversation, key(ids.get(2))));
		reload();
		assertEquals(ids.subList(0, 2), missing());
	}

	/** Each command that sends a message answers the stored files of the message. */
	public void testReplyNamesTheFiles() throws Exception {
		attachCsv("1.csv");
		attachCsv("2.csv");
		Map<String, Object> sent = run(ChatControl.CMD_SEND, Map.of(ChatControl.ARG_TEXT, "Look"));
		List<String> ids = storedIds();
		assertEquals(ids, fileIds(sent));
		MessageFileDto first = files(sent).get(0);
		assertEquals("1.csv", first.getName());
		assertEquals("text/csv", first.getMediaType());
		assertEquals(CSV.length, first.getSize());

		assertEquals(ids, fileIds(run(ChatControl.CMD_REGENERATE, Map.of())));
		assertEquals(ids.subList(1, 2), fileIds(run(ChatControl.CMD_EDIT_SEND, Map.of(
			ChatControl.ARG_TEXT, "", ChatControl.ARG_FROM_TURN, Integer.valueOf(0),
			ChatControl.ARG_KEEP_FILES, ids.subList(1, 2)))));
	}

	@SuppressWarnings("unchecked")
	private static List<MessageFileDto> files(Map<String, Object> reply) {
		return (List<MessageFileDto>) reply.get(ChatSendReply.FILES__PROP);
	}

	private static List<String> fileIds(Map<String, Object> reply) {
		return files(reply).stream().map(MessageFileDto::getFileId).toList();
	}

	/** What the transcript of the chat says about its missing files. */
	private List<?> missing() throws Exception {
		BinaryData transcript = _driver.data(_conversation,
			ChatControl.DATA_SESSION + ChatControl.DATA_KEY_SEPARATOR + id(_chat));
		String json = new String(StreamUtilities.readStreamContents(transcript), StandardCharsets.UTF_8);
		return (List<?>) ((Map<?, ?>) JSON.fromString(json)).get(ChatSessionDetailResponse.MISSING_FILES__PROP);
	}

	/** What the given account gets in a window of its own. */
	private BinaryData readAs(Person account, String key) throws Exception {
		ChatCommandDriver window = ChatCommandDriver.ownWindow("window-" + System.nanoTime());
		ChatCommandDriver.Conversation conversation = window.conversation(account);
		try {
			return window.data(conversation, key);
		} finally {
			conversation.cleanupTree();
			window.close();
		}
	}

	private static String key(String fileId) {
		return ChatControl.DATA_FILE + ChatControl.DATA_KEY_SEPARATOR
			+ URLEncoder.encode(fileId, StandardCharsets.UTF_8);
	}

	private static void assertContent(byte[] expected, BinaryData data) throws IOException {
		assertNotNull(data);
		byte[] actual = StreamUtilities.readStreamContents(data);
		assertTrue(StringServices.toHexString(actual), Arrays.equals(expected, actual));
	}

	/** The suite, on the services a chat request and its run pass through. */
	public static Test suite() {
		return suite(TestMessageFileDelivery.class);
	}
}
