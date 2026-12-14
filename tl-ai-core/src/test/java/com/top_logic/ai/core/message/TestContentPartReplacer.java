/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.message;

import java.time.Instant;
import java.util.List;

import junit.framework.TestCase;

/**
 * Tests {@link ContentPartReplacer}.
 */
public class TestContentPartReplacer extends TestCase {

	private static final Instant T0 = Instant.parse("2026-01-01T00:00:00Z");

	private static final PdfContent PDF = new PdfContent("JVBERi0xLjcK", null);

	private static final TextContent PAGE_TEXT = new TextContent("--- Page 1 of 1 ---\n\nHello.");

	private static final ImageContent PAGE_IMAGE = new ImageContent("data:image/png;base64,iVBORw0K", "image/png");

	/**
	 * A PDF of a user message is replaced in place by the parts of its conversion.
	 */
	public void testUserMessage() {
		UserMessage user = new UserMessage("u1", T0, List.of(new TextContent("Look at this."), PDF,
			new TextContent("Thanks.")), UserMessage.Origin.AGENT);

		List<Message> result = ContentPartReplacer.replace(List.of(user), PdfContent.class, this::pages);

		assertEquals(1, result.size());
		UserMessage replaced = (UserMessage) result.get(0);
		assertEquals(List.of(new TextContent("Look at this."), PAGE_TEXT, PAGE_IMAGE, new TextContent("Thanks.")),
			replaced.content());
		assertEquals(user.id(), replaced.id());
		assertEquals(user.timestamp(), replaced.timestamp());
		assertEquals(UserMessage.Origin.AGENT, replaced.origin());

		assertEquals("The input message is not changed.",
			List.of(new TextContent("Look at this."), PDF, new TextContent("Thanks.")), user.content());
	}

	/**
	 * A PDF a tool returned is replaced in the content of its completed result; the result text and
	 * the other fields stay.
	 */
	public void testToolResult() {
		ToolState.Completed state = new ToolState.Completed("PDF of invoice.pdf.", T0, T0.plusSeconds(1), false,
			"summary", 500, List.of(new TextContent("PDF of invoice.pdf."), PDF));
		ToolResultMessage result = new ToolResultMessage("r1", T0, "call_1", "readFile", state);

		List<Message> messages = ContentPartReplacer.replace(List.of(result), PdfContent.class, this::pages);

		ToolResultMessage replaced = (ToolResultMessage) messages.get(0);
		assertEquals("r1", replaced.id());
		assertEquals("call_1", replaced.toolCallId());
		assertEquals("readFile", replaced.toolName());
		ToolState.Completed replacedState = (ToolState.Completed) replaced.state();
		assertEquals(List.of(new TextContent("PDF of invoice.pdf."), PAGE_TEXT, PAGE_IMAGE), replacedState.content());
		assertEquals(state.result(), replacedState.result());
		assertEquals(state.summary(), replacedState.summary());
		assertEquals(state.truncationHint(), replacedState.truncationHint());
		assertEquals(state.startTime(), replacedState.startTime());
		assertEquals(state.endTime(), replacedState.endTime());

		assertEquals("The input result is not changed.", List.of(new TextContent("PDF of invoice.pdf."), PDF),
			((ToolState.Completed) result.state()).content());
	}

	/**
	 * A conversation without a part of the kind is returned as the very same list.
	 */
	public void testNothingToReplace() {
		List<Message> messages = List.of(
			new UserMessage("u1", T0, List.of(new TextContent("Hello."), PAGE_IMAGE)),
			new ToolResultMessage("r1", T0, "call_1", "search",
				new ToolState.Completed("Found.", T0, T0, false)));

		assertSame(messages, ContentPartReplacer.replace(messages, PdfContent.class, this::pages));
	}

	/**
	 * Messages without a replaced part are taken over as they are, in their order; assistant
	 * messages and failed tool results are never touched.
	 */
	public void testOtherMessagesUnchanged() {
		UserMessage first = new UserMessage("u1", T0, List.of(new TextContent("First.")));
		AssistantMessage assistant = new AssistantMessage("a1", T0,
			List.of(new ToolCall("call_1", "readFile", "{}")), TokenUsage.EMPTY, "tool_use");
		ToolResultMessage failed = new ToolResultMessage("r1", T0, "call_1", "readFile",
			new ToolState.Failed("No such file.", T0, T0));
		UserMessage withPdf = new UserMessage("u2", T0, List.of(PDF));

		List<Message> result =
			ContentPartReplacer.replace(List.of(first, assistant, failed, withPdf), PdfContent.class, this::pages);

		assertEquals(4, result.size());
		assertSame(first, result.get(0));
		assertSame(assistant, result.get(1));
		assertSame(failed, result.get(2));
		assertEquals(List.of(PAGE_TEXT, PAGE_IMAGE), ((UserMessage) result.get(3)).content());
	}

	private List<ContentPart> pages(PdfContent pdf) {
		assertSame(PDF, pdf);
		return List.of(PAGE_TEXT, PAGE_IMAGE);
	}
}
