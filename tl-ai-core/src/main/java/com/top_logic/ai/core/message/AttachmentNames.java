/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.message;

import java.util.regex.Pattern;

import com.top_logic.basic.io.Content;

/**
 * The file names and identifiers of attachments in a message, and how they are written for the model.
 *
 * @see PdfContent#name()
 * @see PdfContent#fileId()
 * @see ImageContent#name()
 * @see ImageContent#fileId()
 * @see FileContent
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
		return line(name, null);
	}

	/**
	 * The line that tells the model the file name and the identifier of the attachment following it.
	 *
	 * @param name
	 *        The file name, written {@link #quoted(String) quoted}; <code>null</code> if it is not
	 *        known.
	 * @param fileId
	 *        The identifier of the stored file, <code>null</code> if the attachment is none.
	 * @return The line, <code>null</code> if there is neither a name nor an identifier to tell.
	 */
	public static String line(String name, String fileId) {
		String label = label(name, fileId);
		return label == null ? null : "Attachment " + label + ":";
	}

	/**
	 * The text that stands in place of a stored file that no longer exists.
	 *
	 * @param name
	 *        See {@link #line(String, String)}.
	 * @param fileId
	 *        The identifier the file had; must not be <code>null</code>.
	 */
	public static String unavailable(String name, String fileId) {
		return line(name, fileId) + " this file is no longer available.";
	}

	/**
	 * The {@link #quoted(String) quoted} file name followed by the identifier in parentheses; only one
	 * of them if the other one is not known.
	 *
	 * @param name
	 *        See {@link #line(String, String)}.
	 * @param fileId
	 *        See {@link #line(String, String)}.
	 * @return The label, <code>null</code> if there is neither a name nor an identifier.
	 */
	public static String label(String name, String fileId) {
		String known = knownOrNull(name);
		if (known == null) {
			return fileId;
		}
		return fileId == null ? quoted(known) : quoted(known) + " (" + fileId + ")";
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
