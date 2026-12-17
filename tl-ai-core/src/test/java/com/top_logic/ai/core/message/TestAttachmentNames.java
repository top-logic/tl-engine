/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.message;

import junit.framework.TestCase;

/**
 * Tests {@link AttachmentNames}.
 */
public class TestAttachmentNames extends TestCase {

	/** The line names the file as it is called. */
	public void testLine() {
		assertEquals("Attachment \"offer (2).pdf\":", AttachmentNames.line("offer (2).pdf"));
	}

	/** Whatever line break a name has, the line stays one line. */
	public void testLineBreaksAreReplaced() {
		for (String lineBreak : new String[] { "\n", "\r", "\r\n", "\u0085", "\u2028", "\u2029" }) {
			assertEquals("Attachment \"a b.pdf\":", AttachmentNames.line("a" + lineBreak + "b.pdf"));
		}
	}

	/** A quote in the name does not end it. */
	public void testQuotesAreReplaced() {
		assertEquals("\"the 'final' offer.pdf\"", AttachmentNames.quoted("the \"final\" offer.pdf"));
	}
}
