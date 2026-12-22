/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.xml;

import java.io.IOException;
import java.io.Reader;

import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

/**
 * Adapter to allow reading the text content of an element from a {@link XMLStreamReader} through
 * the {@link Reader} interface.
 *
 * <p>
 * The reader is created when the {@link XMLStreamReader} is positioned at the start of the element.
 * It delivers the characters of the text, CDATA and whitespace events that follow and skips
 * comments. Its input ends with the first other event, usually the end of the element. After
 * {@link #close() closing} the reader, the {@link XMLStreamReader} is positioned at that event,
 * even if not all characters have been read.
 * </p>
 *
 * @see XmlTextWriter
 */
public class XmlTextReader extends Reader {

	private final XMLStreamReader _in;

	private char[] _buffer;

	private int _pos;

	private int _stop;

	private boolean _eof;

	/**
	 * Creates a {@link XmlTextReader}.
	 *
	 * @param in
	 *        The XML stream to read text from, positioned at the start of the element whose text
	 *        content is read.
	 */
	public XmlTextReader(XMLStreamReader in) {
		_in = in;
	}

	@Override
	public int read() throws IOException {
		if (!fill()) {
			return -1;
		}
		return _buffer[_pos++];
	}

	@Override
	public int read(char[] cbuf, int off, int len) throws IOException {
		if (len == 0) {
			return 0;
		}
		if (!fill()) {
			return -1;
		}
		int cnt = Math.min(len, _stop - _pos);
		System.arraycopy(_buffer, _pos, cbuf, off, cnt);
		_pos += cnt;
		return cnt;
	}

	/**
	 * Makes characters available in the buffer.
	 *
	 * @return Whether there are characters to read, <code>false</code> at the end of the text.
	 */
	private boolean fill() throws IOException {
		while (_pos >= _stop) {
			if (_eof) {
				return false;
			}
			fetchChars();
		}
		return true;
	}

	private void fetchChars() throws IOException {
		try {
			switch (_in.next()) {
				case XMLStreamConstants.CHARACTERS:
				case XMLStreamConstants.CDATA:
				case XMLStreamConstants.SPACE:
					_buffer = _in.getTextCharacters();
					_pos = _in.getTextStart();
					_stop = _pos + _in.getTextLength();
					break;
				case XMLStreamConstants.COMMENT:
					break;
				default:
					_eof = true;
					break;
			}
		} catch (XMLStreamException ex) {
			throw new IOException(ex);
		}
	}

	/**
	 * Skips the remaining text, so that the {@link XMLStreamReader} is positioned at the first
	 * event that is no longer text.
	 */
	@Override
	public void close() throws IOException {
		_pos = _stop;
		while (!_eof) {
			fetchChars();
		}
		_pos = _stop;
	}

}
