/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.query;

/**
 * How the words of a {@link SearchRequest#query()} match a text.
 *
 * @param allWords
 *        Whether every word of the query must occur in an object, each in any of its texts the
 *        reader may read; otherwise one of them suffices. The objects are ranked as without the
 *        requirement. Requiring all words restricts a search to words, see
 *        {@link SearchRequest#mode()}.
 * @param exact
 *        Whether the words match only whole words; otherwise the last word of the query also
 *        matches as the beginning of a longer word, as a search while typing needs.
 */
public record WordMatch(boolean allWords, boolean exact) {

	/** One of the words suffices, the last one also matches as the beginning of a word. */
	public static final WordMatch ANY_WORD = new WordMatch(false, false);

	/** Every word must occur, the last one may be the beginning of a word. */
	public static final WordMatch ALL_WORDS = new WordMatch(true, false);

	/** The default of a {@link SearchRequest}. */
	public static final WordMatch DEFAULT = ANY_WORD;

}
