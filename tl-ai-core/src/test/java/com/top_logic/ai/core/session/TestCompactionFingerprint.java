/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.session;

import java.time.Instant;
import java.util.List;

import junit.framework.TestCase;

import com.top_logic.ai.core.message.AssistantMessage;
import com.top_logic.ai.core.message.CompactionMarker;
import com.top_logic.ai.core.message.ImageContent;
import com.top_logic.ai.core.message.Message;
import com.top_logic.ai.core.message.PdfContent;
import com.top_logic.ai.core.message.SystemMessage;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.ThinkingContent;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.ai.core.message.ToolCall;
import com.top_logic.ai.core.message.ToolResultMessage;
import com.top_logic.ai.core.message.ToolState;
import com.top_logic.ai.core.message.UserMessage;

/**
 * Tests {@link CompactionFingerprint}.
 */
public class TestCompactionFingerprint extends TestCase {

	private static final Instant T0 = Instant.parse("2026-12-15T10:00:00Z");

	/**
	 * The fingerprint of a history with every kind of message, content and tool state, for version 1.
	 */
	private static final String VERSION_1 = "52b54c257e36111c3cc872c1b14221bc7148ed4fe9b234c34b12f0dc106f026c";

	/**
	 * A stored fingerprint stays valid as long as {@link CompactionFingerprint#VERSION} is the same:
	 * a projection that yields another value needs another version.
	 */
	public void testStoredValueStaysValid() {
		assertEquals(1, CompactionFingerprint.VERSION);
		assertEquals(VERSION_1, CompactionFingerprint.of(history("sig-1")));
	}

	/** The token of a thinking block says nothing about what the model was shown. */
	public void testContinuityTokenIsNotCovered() {
		assertEquals(CompactionFingerprint.of(history("sig-1")), CompactionFingerprint.of(history("sig-2")));
	}

	private static List<Message> history(String token) {
		return List.of(
			new SystemMessage("s", T0, "Be brief."),
			new CompactionMarker("m", T0, 4, 1200, "proactive"),
			new UserMessage("u", T0, List.of(new TextContent("Compare."),
				new ImageContent("data:image/png;base64,AAAA", "image/png"),
				new PdfContent("BBBB", "application/pdf"))),
			new AssistantMessage("a", T0, List.of(new ThinkingContent("Both.", token, "anthropic"),
				new TextContent("I look."), new ToolCall("c1", "read", "{\"id\":1}")), TokenUsage.EMPTY, "tool_use"),
			new ToolResultMessage("r1", T0, "c1", "read", new ToolState.Completed("one", T0, T0, true, "short", 100,
				List.of(new TextContent("part")))),
			new ToolResultMessage("r2", T0, "c2", "read", new ToolState.Failed("Broken.", T0, T0, true)),
			new ToolResultMessage("r3", T0, "c3", "read", new ToolState.Pending("{}")),
			new ToolResultMessage("r4", T0, "c4", "read", new ToolState.Running("{}", T0)));
	}
}
