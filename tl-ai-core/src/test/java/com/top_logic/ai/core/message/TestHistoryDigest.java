/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.message;

import java.time.Instant;
import java.util.List;
import java.util.Set;

import junit.framework.TestCase;

/**
 * Tests {@link HistoryDigest}.
 */
public class TestHistoryDigest extends TestCase {

	private static final Instant T0 = Instant.parse("2026-12-17T10:00:00Z");

	private static final String SEED = "test";

	private static final String IMAGE_URL = "data:image/png;base64,AAAA";

	private static final String IMAGE_TYPE = "image/png";

	private static final String PDF_DATA = "BBBB";

	private static final String PDF_TYPE = "application/pdf";

	/** The {@link HistoryDigest#recorded(String) recorded} digest of a conversation with nameless attachments. */
	private static final String NAMELESS_RECORDED =
		"3cfa444fae97de8503d3cdb6c70347651886f463f3f212d55ea0ce8dc5cdec7e";

	/** The {@link HistoryDigest#sent(String) sent} digest of a conversation with nameless attachments. */
	private static final String NAMELESS_SENT =
		"3ddd6cf11978e77e3eede8141e2279607f727b1000b758686042ff920531eb81";

	/** Stored digests of conversations whose attachments have no name stay valid. */
	public void testValueWithoutNamesStaysValid() {
		List<Message> messages = conversation(
			new ImageContent(IMAGE_URL, IMAGE_TYPE), new PdfContent(PDF_DATA, PDF_TYPE));

		assertEquals(NAMELESS_RECORDED, recorded(messages));
		assertEquals(NAMELESS_SENT, sent(messages));
	}

	/** A blank name is an unknown one, so it does not count either. */
	public void testBlankNameIsNotCovered() {
		List<Message> messages = conversation(
			new ImageContent(IMAGE_URL, IMAGE_TYPE, ""), new PdfContent(PDF_DATA, PDF_TYPE, " "));

		assertEquals(NAMELESS_RECORDED, recorded(messages));
		assertEquals(NAMELESS_SENT, sent(messages));
	}

	/** Two PDFs that differ only in the name have different digests, also from the one without a name. */
	public void testNameOfAPdfIsCovered() {
		assertAllDiffer(
			conversation(new PdfContent(PDF_DATA, PDF_TYPE)),
			conversation(new PdfContent(PDF_DATA, PDF_TYPE, "offer.pdf")),
			conversation(new PdfContent(PDF_DATA, PDF_TYPE, "invoice.pdf")));
	}

	/** Two images that differ only in the name have different digests, also from the one without a name. */
	public void testNameOfAnImageIsCovered() {
		assertAllDiffer(
			conversation(new ImageContent(IMAGE_URL, IMAGE_TYPE)),
			conversation(new ImageContent(IMAGE_URL, IMAGE_TYPE, "front.png")),
			conversation(new ImageContent(IMAGE_URL, IMAGE_TYPE, "back.png")));
	}

	/** The identifier of a stored file is covered, and so is everything known of a file no model reads. */
	public void testStoredFilesAreCovered() {
		assertAllDiffer(
			conversation(new PdfContent(PDF_DATA, PDF_TYPE, "offer.pdf")),
			conversation(new PdfContent(PDF_DATA, PDF_TYPE, "offer.pdf", "AgentFile:1")),
			conversation(new PdfContent(PDF_DATA, PDF_TYPE, "offer.pdf", "AgentFile:2")));
		assertAllDiffer(
			conversation(new ImageContent(IMAGE_URL, IMAGE_TYPE, "front.png")),
			conversation(new ImageContent(IMAGE_URL, IMAGE_TYPE, "front.png", "AgentFile:1")),
			conversation(new ImageContent(IMAGE_URL, IMAGE_TYPE, null, "AgentFile:1")));
		assertAllDiffer(
			conversation(new FileContent("AgentFile:1", "a.csv", "text/csv", 1)),
			conversation(new FileContent("AgentFile:1", "a.csv", "text/csv", 2)),
			conversation(new FileContent("AgentFile:2", "a.csv", "text/csv", 1)));
	}

	private static void assertAllDiffer(List<Message> first, List<Message> second, List<Message> third) {
		assertEquals(3, Set.copyOf(List.of(recorded(first), recorded(second), recorded(third))).size());
		assertEquals(3, Set.copyOf(List.of(sent(first), sent(second), sent(third))).size());
	}

	/** A user message and a tool result, each with the given parts. */
	private static List<Message> conversation(ContentPart... parts) {
		return List.of(
			new UserMessage("u", T0, List.of(parts)),
			new AssistantMessage("a", T0, List.of(new ToolCall("c1", "read", "{\"id\":1}")), TokenUsage.EMPTY, "tool_use"),
			new ToolResultMessage("r", T0, "c1", "read",
				new ToolState.Completed("one", T0, T0, false, null, -1, List.of(parts))));
	}

	private static String recorded(List<Message> messages) {
		return value(HistoryDigest.recorded(SEED), messages);
	}

	private static String sent(List<Message> messages) {
		return value(HistoryDigest.sent(SEED), messages);
	}

	private static String value(HistoryDigest digest, List<Message> messages) {
		messages.forEach(digest::message);
		return digest.value();
	}
}
