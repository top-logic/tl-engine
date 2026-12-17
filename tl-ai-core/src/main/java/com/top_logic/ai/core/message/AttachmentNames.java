/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.message;

import com.top_logic.basic.io.Content;

/**
 * The file names of attachments in a message.
 *
 * @see PdfContent#name()
 * @see ImageContent#name()
 */
final class AttachmentNames {

	private AttachmentNames() {
		// Static utility.
	}

	/**
	 * The given file name, or <code>null</code> if it names nothing: an empty or blank name and
	 * {@link Content#NO_NAME}.
	 */
	static String knownOrNull(String name) {
		return name == null || name.isBlank() || Content.NO_NAME.equals(name) ? null : name;
	}
}
