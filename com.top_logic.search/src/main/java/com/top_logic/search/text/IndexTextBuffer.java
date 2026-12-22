/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.text;

import java.io.IOException;
import java.io.Reader;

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
 * @see FullTexts#addValue(com.top_logic.model.TLStructuredTypePart, Object, FullTextBuBuffer)
 */
public final class IndexTextBuffer extends AbstractFullTextBuffer {

	/** Between two added texts. */
	private static final String SEPARATOR = "\n\n";

	private final int _maxChars;

	private final StringBuilder _text = new StringBuilder();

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
