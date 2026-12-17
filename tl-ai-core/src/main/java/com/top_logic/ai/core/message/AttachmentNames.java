/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.message;

import java.util.regex.Pattern;

import com.top_logic.basic.io.Content;

/**
 * The file names of attachments in a message, and how they are written for the model.
 *
 * @see PdfContent#name()
 * @see ImageContent#name()
 */
public final class AttachmentNames {

	private static final Pattern LINE_BREAK = Pattern.compile("\\R");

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

	/**
	 * The line that tells the model the file name of the attachment following it.
	 *
	 * @param name
	 *        The file name, written {@link #quoted(String) quoted}; must not be <code>null</code>.
	 */
	public static String line(String name) {
		return "Attachment " + quoted(name) + ":";
	}

	/**
	 * The given file name in double quotes, on one line: a line break in it becomes a space, a double
	 * quote a single one.
	 *
	 * @param name
	 *        The file name; must not be <code>null</code>.
	 */
	public static String quoted(String name) {
		return '"' + LINE_BREAK.matcher(name).replaceAll(" ").replace('"', '\'') + '"';
	}
}
