/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.session.persist;

import java.io.IOException;
import java.time.Instant;
import java.util.List;

import junit.framework.TestCase;

import com.top_logic.ai.core.message.ContentPart;
import com.top_logic.ai.core.message.FileContent;
import com.top_logic.ai.core.message.ImageContent;
import com.top_logic.ai.core.message.Message;
import com.top_logic.ai.core.message.PdfContent;
import com.top_logic.ai.core.message.ToolResultMessage;
import com.top_logic.ai.core.message.ToolState;
import com.top_logic.ai.core.message.UserMessage;
import com.top_logic.ai.core.session.persist.messages.PersistedMessage;

import de.haumacher.msgbuf.io.StringR;
import de.haumacher.msgbuf.io.StringW;
import de.haumacher.msgbuf.json.JsonReader;
import de.haumacher.msgbuf.json.JsonWriter;

/**
 * Tests {@link MessageSerializer}.
 */
public class TestMessageSerializer extends TestCase {

	private static final Instant T0 = Instant.ofEpochMilli(1000);

	private static final List<ContentPart> NAMED = List.of(
		new PdfContent("JVBERi0=", "application/pdf", "offer \"final\".pdf"),
		new ImageContent("data:image/png;base64,AAAA", "image/png", "chart.png"));

	/** The file names of the attachments of a user message survive storing and loading. */
	public void testAttachmentNamesInUserMessage() throws IOException {
		UserMessage message = new UserMessage("u1", T0, NAMED);

		assertEquals(message, MessageSerializer.fromDto(read(write(message))));
	}

	/** The file names of the attachments of a tool result survive storing and loading. */
	public void testAttachmentNamesInToolResult() throws IOException {
		ToolResultMessage message = new ToolResultMessage("r1", T0, "c1", "read",
			new ToolState.Completed("Read.", T0, T0, false, null, -1, NAMED));

		assertEquals(message, MessageSerializer.fromDto(read(write(message))));
	}

	/** An attachment without a name is read without one, not with an empty one. */
	public void testAttachmentsWithoutName() throws IOException {
		UserMessage message = new UserMessage("u1", T0, List.of(
			new PdfContent("JVBERi0=", "application/pdf"),
			new ImageContent("data:image/png;base64,AAAA", "image/png")));

		assertNamesUnknown(write(message));
	}

	/** An entry whose content has no field for the name is read, the name is unknown. */
	public void testEntryWithoutNameField() throws IOException {
		assertNamesUnknown("{\"type\":\"user\",\"id\":\"u1\",\"timestamp\":1000,\"userData\":{\"content\":["
			+ "{\"type\":\"pdf\",\"data\":\"JVBERi0=\",\"mediaType\":\"application/pdf\"},"
			+ "{\"type\":\"image\",\"url\":\"data:image/png;base64,AAAA\",\"mediaType\":\"image/png\"}]}}");
	}

	/** Of a stored file only the reference is written, never its content; it is read as a reference. */
	public void testStoredFilesAreWrittenAsReference() throws IOException {
		FileContent csv = new FileContent("AgentFile:3", "data.csv", "text/csv", 17);
		UserMessage message = new UserMessage("u1", T0, List.of(
			new PdfContent("JVBERi0=", "application/pdf", "offer.pdf", "AgentFile:1"),
			new ImageContent("data:image/png;base64,AAAA", "image/png", null, "AgentFile:2"), csv));

		String json = write(message);

		assertFalse(json, json.contains("JVBERi0") || json.contains("AAAA"));
		assertEquals(List.of(
			new FileContent("AgentFile:1", "offer.pdf", "application/pdf", FileContent.UNKNOWN_SIZE),
			new FileContent("AgentFile:2", null, "image/png", FileContent.UNKNOWN_SIZE), csv),
			((UserMessage) MessageSerializer.fromDto(read(json))).content());
	}

	private static void assertNamesUnknown(String json) throws IOException {
		UserMessage message = (UserMessage) MessageSerializer.fromDto(read(json));

		assertEquals(2, message.content().size());
		assertNull(((PdfContent) message.content().get(0)).name());
		assertNull(((ImageContent) message.content().get(1)).name());
	}

	private static String write(Message message) throws IOException {
		StringW buffer = new StringW();
		try (JsonWriter out = new JsonWriter(buffer)) {
			MessageSerializer.toDto(message).writeTo(out);
		}
		return buffer.toString();
	}

	private static PersistedMessage read(String json) throws IOException {
		try (JsonReader in = new JsonReader(new StringR(json))) {
			return PersistedMessage.readPersistedMessage(in);
		}
	}
}
