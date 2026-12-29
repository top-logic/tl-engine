/*
 * SPDX-FileCopyrightText: 2020 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.wysiwyg.storage;

import java.io.IOException;
import java.util.Map.Entry;
import java.util.Set;

import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import javax.xml.stream.XMLStreamWriter;

import com.top_logic.basic.Log;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.xml.XMLStreamUtil;
import com.top_logic.basic.xml.log.XMLStreamLog;
import com.top_logic.layout.wysiwyg.ui.StructuredText;
import com.top_logic.layout.wysiwyg.ui.StructuredTextImageXml;
import com.top_logic.layout.wysiwyg.ui.StructuredTextValueBinding;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.io.AttributeValueBinding;

/**
 * {@link AttributeValueBinding} for {@link StructuredText} values.
 *
 * <p>
 * The images follow the source code in the form defined by {@link StructuredTextImageXml}.
 * </p>
 *
 * @see StructuredTextValueBinding
 */
public class StructuredTextAttributeValueBinding implements AttributeValueBinding<StructuredText> {

	/**
	 * Singleton {@link StructuredTextAttributeValueBinding} instance.
	 */
	public static final StructuredTextAttributeValueBinding INSTANCE = new StructuredTextAttributeValueBinding();

	private StructuredTextAttributeValueBinding() {
		// Singleton constructor.
	}

	/**
	 * Element containing the HTML contents in a CDATA section.
	 */
	private static final String TEXT = "text";

	/**
	 * Attribute of {@link #TEXT} defining the number of exported images.
	 */
	private static final String IMAGE_COUNT = "img-count";

	@Override
	public StructuredText loadValue(XMLStreamLog log, XMLStreamReader in, TLStructuredTypePart attribute) throws XMLStreamException {
		StructuredText result = new StructuredText();

		int textTag = in.nextTag();
		if (textTag == XMLStreamConstants.END_ELEMENT) {
			return null;
		}

		if (textTag != XMLStreamConstants.START_ELEMENT) {
			throw new XMLStreamException("Expected start of " + TEXT + " element.", in.getLocation());
		}
		if (!in.getLocalName().equals(TEXT)) {
			throw new XMLStreamException("Expected " + TEXT + " element, found: " + in.getLocalName(),
				in.getLocation());
		}
		int expectedImageCount = -1;
		String imgCount = in.getAttributeValue(null, IMAGE_COUNT);
		if (!StringServices.isEmpty(imgCount)) {
			try {
				expectedImageCount = Integer.parseInt(imgCount);
			} catch (NumberFormatException ex) {
				throw new XMLStreamException("Reading image count failed.", in.getLocation(), ex);
			}
		}
		result.setSourceCode(XMLStreamUtil.nextText(in));
		if (in.getEventType() != XMLStreamConstants.END_ELEMENT) {
			throw new XMLStreamException("Expected end of " + TEXT + " element.", in.getLocation());
		}

		int readImages = StructuredTextImageXml.readImages(in, result);
		if (expectedImageCount > -1) {
			if( expectedImageCount != readImages) {
				throw new XMLStreamException(
					"Unexpected number of images: Expected '" + expectedImageCount + "', Actual '" + readImages + "'.",
					in.getLocation());
			}
		} else {
			// No expected number of images given.
		}
		return result;
	}

	@Override
	public void storeValue(Log log, XMLStreamWriter out, TLStructuredTypePart attribute, StructuredText value) throws XMLStreamException {
		String sourceCode = value.getSourceCode();
		if (StringServices.isEmpty(sourceCode)) {
			return;
		}

		Set<Entry<String, BinaryData>> images = value.getImages().entrySet();
		out.writeStartElement(TEXT);
		out.writeAttribute(IMAGE_COUNT, Integer.toString(images.size()));
		out.writeCData(sourceCode);
		out.writeEndElement();

		for (Entry<String, BinaryData> image : images) {
			try {
				StructuredTextImageXml.writeImage(out, image.getKey(), image.getValue());
			} catch (IOException ex) {
				log.error("Cannot convert image '" + image.getKey() + "' in attribute '" + attribute + "'.", ex);
			}
		}
	}

	@Override
	public boolean useEmptyElement(TLStructuredTypePart attribute, StructuredText value) {
		return StringServices.isEmpty(value.getSourceCode());
	}

}
