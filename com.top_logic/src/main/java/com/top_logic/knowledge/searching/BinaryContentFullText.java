/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.searching;

import java.io.InputStream;
import java.io.Reader;

import com.top_logic.basic.Logger;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.convert.FormatConverterFactory;
import com.top_logic.convert.converters.FormatConverter;

/**
 * {@link FullTextExtractor} contributing the text contents of a {@link BinaryData} value.
 *
 * <p>
 * The text is extracted by the {@link FormatConverter} that the {@link FormatConverterFactory}
 * provides for the content type of the value. A value with a content type without converter
 * contributes nothing, a value that is no {@link BinaryData} contributes its label.
 * </p>
 */
@InApp
@Label("Text content of the file")
public class BinaryContentFullText implements FullTextExtractor {

	/**
	 * Singleton {@link BinaryContentFullText} instance.
	 */
	public static final BinaryContentFullText INSTANCE = new BinaryContentFullText();

	@Override
	public void extract(Object value, FullTextBuBuffer buffer) {
		if (value instanceof BinaryData data) {
			addContent(data, buffer);
		} else {
			buffer.genericAddLabel(value);
		}
	}

	/**
	 * Converts the contents of the given {@link BinaryData} to text and adds it to the given
	 * buffer.
	 */
	public static void addContent(BinaryData data, FullTextBuBuffer buffer) {
		String contentType = data.getContentType();
		FormatConverter converter = FormatConverterFactory.getInstance().getFormatConverter(contentType);
		if (converter == null) {
			Logger.info("No format converter for content type '" + contentType + "' of '" + data.getName() + "'.",
				BinaryContentFullText.class);
			return;
		}
		try (InputStream content = data.getStream()) {
			try (Reader reader = converter.convert(content, contentType)) {
				buffer.add(reader);
			}
		} catch (Exception ex) {
			Logger.error("Failed to extract the full text of '" + data.getName() + "'.", ex,
				BinaryContentFullText.class);
		}
	}

}
