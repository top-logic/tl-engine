/*
 * SPDX-FileCopyrightText: 2020 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.wysiwyg.ui;

import java.io.IOException;
import java.util.Map.Entry;
import java.util.Set;

import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import javax.xml.stream.XMLStreamWriter;

import com.top_logic.basic.Logger;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.AbstractConfigurationValueBinding;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationValueBinding;
import com.top_logic.basic.io.binary.BinaryData;

/**
 * {@link ConfigurationValueBinding} including {@link StructuredText} values in typed
 * configurations.
 *
 * <p>
 * The images follow the source code in the form defined by {@link StructuredTextImageXml}.
 * </p>
 *
 * @see StructuredTextJsonBinding
 */
public class StructuredTextValueBinding extends AbstractConfigurationValueBinding<StructuredText> {

	/**
	 * Singleton {@link StructuredTextValueBinding} instance.
	 */
	public static final StructuredTextValueBinding INSTANCE = new StructuredTextValueBinding();

	private StructuredTextValueBinding() {
		// Singleton constructor.
	}

	/**
	 * Element containing the HTML contents in a CDATA section.
	 */
	private static final String SOURCE_CODE = "source-code";

	@Override
	public StructuredText loadConfigItem(XMLStreamReader in, StructuredText baseValue)
			throws XMLStreamException, ConfigurationException {
		StructuredText result = new StructuredText();

		int textTag = in.nextTag();
		if (textTag == XMLStreamConstants.END_ELEMENT) {
			return null;
		}

		if (textTag != XMLStreamConstants.START_ELEMENT) {
			throw new XMLStreamException("Expected start of " + SOURCE_CODE + " element.", in.getLocation());
		}
		if (!in.getLocalName().equals(SOURCE_CODE)) {
			throw new XMLStreamException("Expected " + SOURCE_CODE + " element, found: " + in.getLocalName(),
				in.getLocation());
		}
		result.setSourceCode(in.getElementText());
		if (in.getEventType() != XMLStreamConstants.END_ELEMENT) {
			throw new XMLStreamException("Expected end of " + SOURCE_CODE + " element.", in.getLocation());
		}

		StructuredTextImageXml.readImages(in, result);
		return result;
	}

	@Override
	public void saveConfigItem(XMLStreamWriter out, StructuredText value) throws XMLStreamException {
		String sourceCode = value.getSourceCode();
		if (StringServices.isEmpty(sourceCode)) {
			return;
		}

		Set<Entry<String, BinaryData>> images = value.getImages().entrySet();
		out.writeStartElement(SOURCE_CODE);
		// Note: When writing unescaped HTML, pretty-printing the configuation would break HTML
		// newline semantics!
		out.writeCData(sourceCode);
		out.writeEndElement();

		for (Entry<String, BinaryData> image : images) {
			try {
				StructuredTextImageXml.writeImage(out, image.getKey(), image.getValue());
			} catch (IOException ex) {
				Logger.error("Cannot convert image '" + image.getKey() + "' in structured text.", ex,
					StructuredTextValueBinding.class);
			}
		}
	}
}
