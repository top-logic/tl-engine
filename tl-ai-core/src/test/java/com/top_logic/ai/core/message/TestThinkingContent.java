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
 * Tests for {@link ThinkingContent}.
 */
public class TestThinkingContent extends TestCase {

	/** Continuity token may be null. */
	public void testNullToken() {
		ThinkingContent content = new ThinkingContent("reasoning step", null);
		assertEquals("reasoning step", content.text());
		assertNull(content.continuityToken());
	}

	/** The marker stays when the block is stamped, and the opaque data reaches no log. */
	public void testRedacted() {
		ThinkingContent content = ThinkingContent.ofRedacted("opaque", "anthropic").withPrefixFingerprint("v1:abc");
		assertEquals(new ThinkingContent("", "opaque", "anthropic", "v1:abc", true), content);
		assertFalse(content.toString(), content.toString().contains("opaque"));
		ThinkingContent signed = new ThinkingContent("Step.", "opaque", "anthropic");
		assertFalse(signed.toString(), signed.toString().contains("opaque"));
	}

	/** Both projections of a history tell redacted thinking from thinking without text. */
	public void testDigestOfRedactedThinking() {
		ThinkingContent redacted = ThinkingContent.ofRedacted("opaque", "anthropic");
		ThinkingContent withoutText = new ThinkingContent("", "opaque", "anthropic");
		assertFalse(digest(HistoryDigest.sent("test"), redacted).equals(digest(HistoryDigest.sent("test"), withoutText)));
		assertFalse(
			digest(HistoryDigest.recorded("test"), redacted).equals(digest(HistoryDigest.recorded("test"), withoutText)));
		assertFalse("Another content.", digest(HistoryDigest.sent("test"), redacted)
			.equals(digest(HistoryDigest.sent("test"), ThinkingContent.ofRedacted("other", "anthropic"))));
	}

	private static String digest(HistoryDigest digest, ThinkingContent thinking) {
		digest.message(new AssistantMessage("a", Instant.EPOCH, List.of(thinking), TokenUsage.EMPTY, "stop"));
		return digest.value();
	}

	/** Null text is rejected. */
	@SuppressWarnings("unused")
	public void testNullTextRejected() {
		try {
			new ThinkingContent(null, null);
			fail("Expected NullPointerException");
		} catch (NullPointerException e) {
			// expected
		}
	}
}
