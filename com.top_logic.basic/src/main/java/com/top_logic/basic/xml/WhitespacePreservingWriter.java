/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.xml;

import java.io.FilterWriter;
import java.io.IOException;
import java.io.Writer;

import javax.xml.stream.XMLOutputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamWriter;

/**
 * {@link XMLStreamWriter} that keeps line breaks and tabulators in attribute values.
 *
 * <p>
 * An XML parser replaces each line break and each tabulator in an attribute value with a space,
 * unless it is written as character reference. The {@link XMLStreamWriter} of the Java platform
 * writes them literally and offers no way to write a character reference in an attribute.
 * </p>
 *
 * @implNote The characters are passed through the underlying writer as Unicode noncharacters, which
 *           never occur in a text, and are replaced with their character references in the output.
 */
public class WhitespacePreservingWriter extends XMLStreamWriterProxy {

	/** The whitespace characters that a parser normalizes in an attribute value. */
	private static final String WHITESPACE = "\r\n\t";

	/** The noncharacter that stands for the first character of {@link #WHITESPACE}. */
	private static final char FIRST_PLACEHOLDER = '\uFDD0';

	private WhitespacePreservingWriter(XMLStreamWriter impl) {
		super(impl);
	}

	/**
	 * Creates an {@link WhitespacePreservingWriter}.
	 *
	 * @param factory
	 *        Creates the underlying {@link XMLStreamWriter}.
	 * @param out
	 *        The output to write to.
	 */
	public static XMLStreamWriter create(XMLOutputFactory factory, Writer out) throws XMLStreamException {
		return new WhitespacePreservingWriter(factory.createXMLStreamWriter(new ReferenceWriter(out)));
	}

	@Override
	public void writeAttribute(String localName, String value) throws XMLStreamException {
		super.writeAttribute(localName, encode(value));
	}

	@Override
	public void writeAttribute(String namespaceURI, String localName, String value) throws XMLStreamException {
		super.writeAttribute(namespaceURI, localName, encode(value));
	}

	@Override
	public void writeAttribute(String prefix, String namespaceURI, String localName, String value)
			throws XMLStreamException {
		super.writeAttribute(prefix, namespaceURI, localName, encode(value));
	}

	private static String encode(String value) {
		if (value == null) {
			return null;
		}
		String result = value;
		for (int n = 0; n < WHITESPACE.length(); n++) {
			result = result.replace(WHITESPACE.charAt(n), (char) (FIRST_PLACEHOLDER + n));
		}
		return result;
	}

	/**
	 * {@link Writer} replacing the placeholders with character references.
	 */
	private static class ReferenceWriter extends FilterWriter {

		ReferenceWriter(Writer out) {
			super(out);
		}

		@Override
		public void write(int c) throws IOException {
			if (isPlaceholder(c)) {
				out.write("&#" + (int) WHITESPACE.charAt(c - FIRST_PLACEHOLDER) + ";");
			} else {
				out.write(c);
			}
		}

		@Override
		public void write(char[] buffer, int offset, int length) throws IOException {
			int start = offset;
			int end = offset + length;
			for (int n = offset; n < end; n++) {
				if (isPlaceholder(buffer[n])) {
					out.write(buffer, start, n - start);
					write(buffer[n]);
					start = n + 1;
				}
			}
			out.write(buffer, start, end - start);
		}

		@Override
		public void write(String text, int offset, int length) throws IOException {
			write(text.toCharArray(), offset, length);
		}

		private static boolean isPlaceholder(int c) {
			return c >= FIRST_PLACEHOLDER && c < FIRST_PLACEHOLDER + WHITESPACE.length();
		}

	}

}
