/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.lucene;

import java.util.List;

import junit.framework.TestCase;

/**
 * How {@link QueryText} splits a search text into phrases and words.
 */
public class TestQueryText extends TestCase {

	/** A text without quotes is words only, its last word the one typed last. */
	public void testWordsOnly() {
		QueryText text = QueryText.parse("pump valve");
		assertEquals("pump valve", text.words());
		assertEquals(List.of(), text.phrases());
		assertTrue(text.endsWithWords());
	}

	/** A quoted part is a phrase; the words around it stay words. */
	public void testPhraseBetweenWords() {
		QueryText text = QueryText.parse("red \"pump housing\" valve");
		assertEquals(List.of("pump housing"), text.phrases());
		assertEquals(List.of("red", "valve"), List.of(text.words().trim().split("\\s+")));
		assertTrue(text.endsWithWords());
	}

	/** A text that ends with a phrase has no last word typed outside quotes. */
	public void testEndsWithPhrase() {
		QueryText text = QueryText.parse("red \"pump housing\"");
		assertEquals(List.of("pump housing"), text.phrases());
		assertFalse(text.endsWithWords());
	}

	/** Several phrases, in the order of the text. */
	public void testSeveralPhrases() {
		assertEquals(List.of("a b", "c d"), QueryText.parse("\"a b\" \"c d\"").phrases());
	}

	/** A quote without a closing quote quotes nothing. */
	public void testUnclosedQuote() {
		QueryText text = QueryText.parse("\"a b\" \"pump hou");
		assertEquals(List.of("a b"), text.phrases());
		assertTrue(text.words().contains("pump hou"));
		assertTrue(text.endsWithWords());
	}

	/** A phrase without a word is no phrase. */
	public void testEmptyPhrase() {
		QueryText text = QueryText.parse("pump \"\" \" - \"");
		assertEquals(List.of(), text.phrases());
		assertFalse(text.hasPhrases());
	}

}
