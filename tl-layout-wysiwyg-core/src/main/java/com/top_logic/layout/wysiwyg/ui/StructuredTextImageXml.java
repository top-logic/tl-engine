/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.wysiwyg.ui;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Base64;

import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import javax.xml.stream.XMLStreamWriter;

import com.top_logic.basic.StringServices;
import com.top_logic.basic.io.StreamUtilities;
import com.top_logic.basic.io.binary.AbstractBinaryData;
import com.top_logic.basic.io.binary.AsciiInputStream;
import com.top_logic.basic.io.binary.AsciiOutputStream;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.xml.XmlTextReader;
import com.top_logic.basic.xml.XmlTextWriter;

/**
 * XML form of the {@link StructuredText#getImages() images} of a {@link StructuredText}.
 *
 * <p>
 * Each image is an {@link #IMAGE} element with its key in the {@link #NAME_ATTR}, its content type
 * in the {@link #CONTENT_TYPE_ATTR} and its content as BASE64 encoded text. An element without
 * {@link #CONTENT_TYPE_ATTR} reads with the content type guessed from the key.
 * </p>
 *
 * <p>
 * The XML bindings of {@link StructuredText} values write the images after the source code with
 * {@link #writeImage(XMLStreamWriter, String, BinaryData)} and read them with
 * {@link #readImages(XMLStreamReader, StructuredText)}.
 * </p>
 *
 * @see StructuredTextValueBinding
 */
public class StructuredTextImageXml {

	/**
	 * Element with the {@link #NAME_ATTR} and the {@link #CONTENT_TYPE_ATTR} containing the image
	 * content as BASE64 encoded text content.
	 */
	public static final String IMAGE = "image";

	/**
	 * Attribute of the {@link #IMAGE} element holding the key of the image in
	 * {@link StructuredText#getImages()}, which is also its name.
	 */
	public static final String NAME_ATTR = "name";

	/**
	 * Attribute of the {@link #IMAGE} element holding the content type of the image.
	 */
	public static final String CONTENT_TYPE_ATTR = "content-type";

	private StructuredTextImageXml() {
		// Utility class.
	}

	/**
	 * Writes an {@link #IMAGE} element.
	 *
	 * <p>
	 * The element is closed also if the content cannot be read.
	 * </p>
	 *
	 * @param out
	 *        The XML output.
	 * @param key
	 *        The key of the image in {@link StructuredText#getImages()}.
	 * @param image
	 *        The image to write.
	 * @throws IOException
	 *         If reading the image content fails.
	 */
	public static void writeImage(XMLStreamWriter out, String key, BinaryData image)
			throws XMLStreamException, IOException {
		out.writeStartElement(IMAGE);
		out.writeAttribute(NAME_ATTR, key);
		out.writeAttribute(CONTENT_TYPE_ATTR, AbstractBinaryData.nonNullContentType(image.getContentType()));
		try (InputStream imageData = image.getStream()) {
			try (OutputStream xmlData = Base64.getEncoder().wrap(new AsciiOutputStream(new XmlTextWriter(out)))) {
				StreamUtilities.copyStreamContents(imageData, xmlData);
			}
		} finally {
			out.writeEndElement();
		}
	}

	/**
	 * Reads the {@link #IMAGE} elements following the current position up to the end of the
	 * enclosing element and adds them to the given {@link StructuredText}.
	 *
	 * @param in
	 *        The XML input positioned before the first {@link #IMAGE} element. Afterwards, it is
	 *        positioned at the end of the enclosing element.
	 * @param result
	 *        The {@link StructuredText} to add the images to.
	 * @return The number of images read.
	 */
	public static int readImages(XMLStreamReader in, StructuredText result) throws XMLStreamException {
		int cnt = 0;
		while (true) {
			switch (in.nextTag()) {
				case XMLStreamConstants.END_ELEMENT:
					if (in.getLocalName().equals(IMAGE)) {
						throw new XMLStreamException(
							"Unexpected " + IMAGE + " close element. Images must have been consumed completely.",
							in.getLocation());
					}
					// All images read.
					return cnt;

				case XMLStreamConstants.START_ELEMENT:
					readImage(in, result);
					cnt++;
					break;

				default:
					break;
			}
		}
	}

	/**
	 * Reads an {@link #IMAGE} element and adds it to the given {@link StructuredText}.
	 *
	 * @param in
	 *        The XML input positioned at the start of the {@link #IMAGE} element. Afterwards, it is
	 *        positioned at its end.
	 * @param result
	 *        The {@link StructuredText} to add the image to.
	 */
	public static void readImage(XMLStreamReader in, StructuredText result) throws XMLStreamException {
		if (!in.getLocalName().equals(IMAGE)) {
			throw new XMLStreamException("Expected " + IMAGE + " element, found: " + in.getLocalName(),
				in.getLocation());
		}
		String key = in.getAttributeValue(null, NAME_ATTR);
		if (StringServices.isEmpty(key)) {
			throw new XMLStreamException("Missing attribute " + NAME_ATTR + " of " + IMAGE + " element.",
				in.getLocation());
		}
		String contentType = in.getAttributeValue(null, CONTENT_TYPE_ATTR);
		try (InputStream content = Base64.getDecoder().wrap(new AsciiInputStream(new XmlTextReader(in)))) {
			BinaryData data;
			if (StringServices.isEmpty(contentType)) {
				data = BinaryDataFactory.createFileBasedBinaryDataWithName(content, key);
			} else {
				data = BinaryDataFactory.createFileBasedBinaryData(content, contentType, key);
			}
			result.addImage(key, data);
		} catch (IOException ex) {
			throw new XMLStreamException("Reading image failed.", in.getLocation(), ex);
		}
	}

}
