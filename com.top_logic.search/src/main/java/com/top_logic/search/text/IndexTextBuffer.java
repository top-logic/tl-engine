/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.text;

import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import com.top_logic.basic.Logger;
import com.top_logic.knowledge.searching.AbstractFullTextBuffer;
import com.top_logic.knowledge.searching.FullTextBuBuffer;
import com.top_logic.knowledge.searching.FullTexts;

/**
 * {@link FullTextBuBuffer} collecting the text of one attribute value for the index.
 *
 * <p>
 * Each added text is a paragraph of its own, so the {@link Chunker} never joins the end of one value
 * and the start of the next into one sentence. The text is cut at a maximum length; a file's
 * content is read only up to it.
 * </p>
 *
 * <p>
 * Of a value with several spellings (a number, a date), the text holds only the main one, because a hit
 * shows the text. The others are {@link #spellings() kept apart}.
 * </p>
 *
 * @see FullTexts#addValue(com.top_logic.model.TLStructuredTypePart, Object, FullTextBuBuffer)
 */
public final class IndexTextBuffer extends AbstractFullTextBuffer {

	/** Between two added texts. */
	private static final String SEPARATOR = "\n\n";

	/**
	 * Another spelling of a value in the text, by which the value is found, but which is not shown.
	 *
	 * @param position
	 *        The offset in the text where the value starts.
	 * @param text
	 *        The other spelling.
	 */
	public record Spelling(int position, String text) {
		// A plain carrier.
	}

	private final int _maxChars;

	private final StringBuilder _text = new StringBuilder();

	private final List<Spelling> _spellings = new ArrayList<>();

	/**
	 * Creates an {@link IndexTextBuffer}.
	 *
	 * @param maxChars
	 *        The maximum length of the text.
	 */
	public IndexTextBuffer(int maxChars) {
		_maxChars = maxChars;
	}

	@Override
	public void add(CharSequence text) {
		if (text == null || full() || text.toString().isBlank()) {
			return;
		}
		separate();
		_text.append(text, 0, Math.min(text.length(), _maxChars - _text.length()));
	}

	@Override
	public void add(Reader reader) {
		if (full()) {
			return;
		}
		StringBuilder content = new StringBuilder();
		char[] buffer = new char[8192];
		try {
			for (int read = reader.read(buffer); read > 0; read = reader.read(buffer)) {
				content.append(buffer, 0, read);
				if (content.length() >= _maxChars - _text.length()) {
					break;
				}
			}
		} catch (IOException ex) {
			Logger.warn("Cannot read a text for the index: " + ex.getMessage(), ex, IndexTextBuffer.class);
		}
		add(content);
	}

	@Override
	protected void addSpellings(String main, Collection<String> others) {
		add(main);
		int position = _text.length() - main.length();
		if (position < 0 || !main.contentEquals(_text.subSequence(position, _text.length()))) {
			// Cut at the maximum length.
			return;
		}
		for (String other : others) {
			_spellings.add(new Spelling(position, other));
		}
	}

	/**
	 * The spellings of the values in the text that the text does not hold, in text order.
	 */
	public List<Spelling> spellings() {
		return _spellings;
	}

	private void separate() {
		if (_text.length() > 0) {
			_text.append(SEPARATOR, 0, Math.min(SEPARATOR.length(), _maxChars - _text.length()));
		}
	}

	private boolean full() {
		return _text.length() >= _maxChars;
	}

	@Override
	public String toString() {
		return _text.toString();
	}

}
