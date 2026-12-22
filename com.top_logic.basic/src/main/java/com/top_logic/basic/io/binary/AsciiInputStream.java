/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.io.binary;

import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;

/**
 * Stream for directly reading text from a reader as (ASCII encoded) bytes.
 *
 * <p>
 * Note: Use this adapter only, if the text read is de-facto ASCII (characters in the range
 * 0,..127), e.g. BASE64 encoded data. A character outside this range is reported as
 * {@link IOException}.
 * </p>
 *
 * @see AsciiOutputStream
 */
public class AsciiInputStream extends InputStream {

	private final Reader _in;

	private final char[] _buffer = new char[1024];

	/**
	 * Creates a {@link AsciiInputStream}.
	 *
	 * @param in
	 *        The {@link Reader} to read ASCII text from.
	 */
	public AsciiInputStream(Reader in) {
		_in = in;
	}

	@Override
	public int read() throws IOException {
		int ch = _in.read();
		if (ch < 0) {
			return -1;
		}
		return checkAscii(ch);
	}

	@Override
	public int read(byte[] b, int off, int len) throws IOException {
		if (len == 0) {
			return 0;
		}
		int cnt = _in.read(_buffer, 0, Math.min(len, _buffer.length));
		if (cnt < 0) {
			return -1;
		}
		for (int n = 0; n < cnt; n++) {
			b[off + n] = (byte) checkAscii(_buffer[n]);
		}
		return cnt;
	}

	private static int checkAscii(int ch) throws IOException {
		if (ch > 127) {
			throw new IOException("Not an ASCII character: " + ch);
		}
		return ch;
	}

	@Override
	public void close() throws IOException {
		_in.close();
	}

}
