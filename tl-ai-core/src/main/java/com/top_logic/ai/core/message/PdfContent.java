/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.message;

import java.util.Objects;

/**
 * A PDF document as part of a message.
 *
 * @param data      base64-encoded PDF data
 * @param mediaType the media type — defaults to {@code "application/pdf"} when {@code null}
 * @param name      the file name of the document, {@code null} if it is not known; a blank name is
 *                  an unknown one
 * @param fileId    the identifier of the stored file the document is the content of, as the tools
 *                  accept it, {@code null} if the document is no stored file
 *
 * @see ContentPart
 */
public record PdfContent(String data, String mediaType, String name, String fileId) implements ContentPart {

	/**
	 * Creates a {@link PdfContent}.
	 */
	public PdfContent {
		Objects.requireNonNull(data, "PDF data must not be null.");
		if (data.isEmpty()) {
			throw new IllegalArgumentException("PDF data must not be empty.");
		}
		if (mediaType == null) {
			mediaType = "application/pdf";
		}
		name = AttachmentNames.knownOrNull(name);
	}

	/** A PDF document that is no stored file. */
	public PdfContent(String data, String mediaType, String name) {
		this(data, mediaType, name, null);
	}

	/** A PDF document that is no stored file and whose file name is not known. */
	public PdfContent(String data, String mediaType) {
		this(data, mediaType, null);
	}
}
