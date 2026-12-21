/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.layout;

import junit.framework.TestCase;

/**
 * Test of {@link AnswerWrapper}.
 */
public class TestAnswerWrapper extends TestCase {

	/** A lead-in line, a fence around the whole answer and outer quotes are all removed. */
	public void testWrapperIsStripped() {
		assertEquals("Summarize the invoice table.",
			AnswerWrapper.strip("Here is the improved prompt:\n\nSummarize the invoice table."));
		assertEquals("Summarize the invoice table.",
			AnswerWrapper.strip("```\nSummarize the invoice table.\n```"));
		assertEquals("Summarize the invoice table.",
			AnswerWrapper.strip("```text\nSummarize the invoice table.\n```"));
		assertEquals("Summarize the invoice table.",
			AnswerWrapper.strip("\"Summarize the invoice table.\""));
		assertEquals("Summarize the invoice table.",
			AnswerWrapper.strip("\u201cSummarize the invoice table.\u201d"));
		assertEquals("Fasse die Belegtabelle zusammen.",
			AnswerWrapper.strip(
				"Verbesserter Prompt:\n\n```\nFasse die Belegtabelle zusammen.\n```"));
	}

	/** Fences, colons and quotes that belong to the text itself survive. */
	public void testContentIsNotMistakenForAWrapper() {
		String withCode = "Fix this snippet:\n```java\nint x = 1;\n```\nExplain the change.";
		assertEquals(withCode, AnswerWrapper.strip(withCode));

		String heading = "Context:\nThe invoice table has three columns.";
		assertEquals(heading, AnswerWrapper.strip(heading));

		String quoting = "Replace \"foo\" with \"bar\" in the template.";
		assertEquals(quoting, AnswerWrapper.strip(quoting));

		String fencedOnly = "```java\nint x = 1;\n```\n\n```java\nint y = 2;\n```";
		assertEquals(fencedOnly, AnswerWrapper.strip(fencedOnly));
	}

	/** An answer that is only a wrapper, or none at all, is empty. */
	public void testNothingInside() {
		assertEquals("", AnswerWrapper.strip("\"\""));
		assertEquals("", AnswerWrapper.strip(null));
	}

}
