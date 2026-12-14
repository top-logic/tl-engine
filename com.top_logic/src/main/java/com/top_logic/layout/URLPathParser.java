/*
 * SPDX-FileCopyrightText: 2010 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;

/**
 * The class {@link URLPathParser} parses a URL formerly build using a
 * {@link URLPathBuilder}.
 * 
 * @see URLPathBuilder
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public class URLPathParser implements URLParser, Cloneable {

	/** Character that is used to separate path resources. */
	public final static char PATH_SEPARATOR_CHAR = '/';

	/** String containing {@link #PATH_SEPARATOR_CHAR} */
	public final static String PATH_SEPARATOR = "" + PATH_SEPARATOR_CHAR;

	/**
	 * Character starting an escape sequence <code>%XX</code> of a URL-encoded text.
	 */
	private static final char ESCAPE_CHAR = '%';

	/**
	 * Character that stands for itself in a path segment, but for a space in a query parameter.
	 */
	private static final char PLUS_CHAR = '+';

	/**
	 * points to the next '/' in the given url
	 */
	private int pointer;
	private final String url;

	private URLPathParser(String url, int pointer) {
		this.url = url;
		this.pointer = pointer;
	}

	@Override
	public String removeResource() {
		return get(true);
	}

	/**
	 * Returns the part in the {@link #url} beginning with the character directly after the last
	 * {@link #PATH_SEPARATOR} in {@link #url}.
	 * 
	 * <p>
	 * Note: the resource must not be decoded like in
	 * {@link URLPathBuilder#addResource(CharSequence)} because decoding is done by the container.
	 * </p>
	 * 
	 * @param remove
	 *        whether the pointer shall be updated to the next '/'
	 * 
	 * @throws IllegalStateException
	 *         if the url is empty
	 */
	private String get(boolean remove) throws IllegalStateException {
		if (isEmpty()) {
			throw new IllegalStateException("No more elements.");
		}
		final int resultStartIndex = pointer + 1;
		int end = url.indexOf(PATH_SEPARATOR, resultStartIndex);
		if (end == -1) {
			// In very special cases, the URL might have parameters. Those must not be delivered as
			// path components. This happens, e.g. if a ZIP download is triggered from an
			// interactive script execution. The download URL gets a paramter appended to prevent
			// (additional) compression by the container. When the download URL is parsed by the
			// browser window control, this parameter is still present but must not be interpreted
			// by the control.
			end = url.indexOf('?', resultStartIndex);
			if (end == -1) {
				end = url.length();
			}

			// Even if a parameter separator was hit, the URL has no more components.
			if (remove) {
				pointer = url.length();
			}
		} else {
			if (remove) {
				pointer = end;
			}
		}
		return url.substring(resultStartIndex, end);
	}

	@Override
	public String getResource() {
		return get(false);
	}

	@Override
	public boolean isEmpty() {
		return pointer >= url.length();
	}

	/**
	 * Creates a {@link URLPathParser} from the given request path (excluding the servlet path and
	 * the context path of the application).
	 * 
	 * It may result in an empty {@link URLParser}.
	 */
	public static URLPathParser createURLPathParser(final String pathInfo) {
		if (pathInfo == null) {
			URLPathParser result = new URLPathParser("", 0);
			return result;
		}
		return new URLPathParser(pathInfo, 0);
	}
	
	/**
	 * Decodes a segment of a URL path.
	 * 
	 * <p>
	 * Each <code>%XX</code> sequence is replaced by the byte with the hexadecimal value
	 * <code>XX</code>, the resulting bytes are read as UTF-8. A <code>+</code> remains unchanged.
	 * This is the counterpart of {@link URLPathBuilder#escapeUrlPathSegment(String)}.
	 * </p>
	 * 
	 * <p>
	 * Example: <code>%C3%9Cber%20uns%2Fs%20t%3Fy.css</code> is decoded to
	 * <code>Über uns/s t?y.css</code>.
	 * </p>
	 * 
	 * @param pathSegment
	 *        The encoded path segment.
	 * @return The decoded text.
	 * @throws IllegalArgumentException
	 *         If the segment is not correctly encoded, see {@link #decodeUrlEncoding(String, boolean)}.
	 */
	public static String decodeUrlPathSegment(String pathSegment) throws IllegalArgumentException {
		return decodeUrlEncoding(pathSegment, false);
	}

	/**
	 * Decodes a URL-encoded text strictly.
	 * 
	 * <p>
	 * Each <code>%XX</code> sequence is replaced by the byte with the hexadecimal value
	 * <code>XX</code>, all other characters stand for their own UTF-8 bytes. The resulting bytes
	 * are read as UTF-8.
	 * </p>
	 * 
	 * @param text
	 *        The encoded text.
	 * @param plusIsSpace
	 *        Whether a <code>+</code> stands for a space, as in the name or value of a query
	 *        parameter. Otherwise, a <code>+</code> stands for itself, as in a path segment.
	 * @return The decoded text.
	 * @throws IllegalArgumentException
	 *         If a <code>%</code> is not followed by two hexadecimal digits, or if the decoded
	 *         bytes are not valid UTF-8.
	 */
	public static String decodeUrlEncoding(String text, boolean plusIsSpace) throws IllegalArgumentException {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream(text.length());
		int length = text.length();
		int plain = 0;
		for (int n = 0; n < length; n++) {
			char ch = text.charAt(n);
			if (ch == ESCAPE_CHAR) {
				appendPlain(bytes, text, plain, n, plusIsSpace);
				if (n + 2 >= length) {
					throw new IllegalArgumentException("Incomplete escape sequence at index " + n + ": " + text);
				}
				int high = Character.digit(text.charAt(n + 1), 16);
				int low = Character.digit(text.charAt(n + 2), 16);
				if (high < 0 || low < 0) {
					throw new IllegalArgumentException("Invalid escape sequence at index " + n + ": " + text);
				}
				bytes.write((high << 4) | low);
				n += 2;
				plain = n + 1;
			}
		}
		appendPlain(bytes, text, plain, length, plusIsSpace);

		try {
			return StandardCharsets.UTF_8.newDecoder()
				.onMalformedInput(CodingErrorAction.REPORT)
				.onUnmappableCharacter(CodingErrorAction.REPORT)
				.decode(ByteBuffer.wrap(bytes.toByteArray()))
				.toString();
		} catch (CharacterCodingException ex) {
			throw new IllegalArgumentException("Not a valid UTF-8 encoding: " + text, ex);
		}
	}

	private static void appendPlain(ByteArrayOutputStream bytes, String text, int start, int stop,
			boolean plusIsSpace) {
		if (start >= stop) {
			return;
		}
		String plain = text.substring(start, stop);
		if (plusIsSpace) {
			plain = plain.replace(PLUS_CHAR, ' ');
		}
		bytes.writeBytes(plain.getBytes(StandardCharsets.UTF_8));
	}

	@Override
	public String toString() {
		return URLPathParser.class.getName() + "[url:" + url + "]";
	}
	
	@Override
	public URLPathParser clone() {
		return new URLPathParser(url, pointer);
	}

	/**
	 * Resets the parser to its initial state after construction.
	 * 
	 * <p>
	 * This operation reverts all {@link #removeResource()} operations.
	 * </p>
	 * 
	 * @return This instance for method chaining. 
	 */
	public URLPathParser reset() {
		if (this.url != null) {
			this.pointer = 0;
		}
		return this;
	}
}
