/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

import com.top_logic.ai.core.message.PdfContent;
import com.top_logic.ai.core.pdf.PdfPages;
import com.top_logic.basic.config.ExternallyNamed;
import com.top_logic.basic.config.annotation.Label;

/**
 * How a PDF in a request reaches the model.
 *
 * @see PdfContent
 * @see LLMProviderConfig.Config#getPdfInput()
 */
@Label("PDF input")
public enum PdfInput implements ExternallyNamed {

	/**
	 * The PDF itself is sent as a document of the request.
	 */
	FILE("file"),

	/**
	 * The PDF is replaced page by page by the text of the page and an image of it.
	 *
	 * <p>
	 * For a server that takes only text and images.
	 * </p>
	 *
	 * @see PdfPages
	 */
	CONVERT("convert"),

	;

	private final String _externalName;

	PdfInput(String externalName) {
		_externalName = externalName;
	}

	@Override
	public String getExternalName() {
		return _externalName;
	}
}
