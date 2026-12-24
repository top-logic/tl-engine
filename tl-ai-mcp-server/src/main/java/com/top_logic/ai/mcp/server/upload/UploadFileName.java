/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mcp.server.upload;

import java.util.regex.Pattern;

/**
 * The name of an uploaded file, made from what a client calls it.
 */
public final class UploadFileName {

	/** The longest accepted name, what common file systems allow. */
	public static final int MAX_LENGTH = 255;

	/**
	 * Control and invisible formatting characters, e.g. the ones reversing the direction of the text,
	 * line separators and halves of surrogate pairs.
	 */
	private static final Pattern INVISIBLE = Pattern.compile("[\\p{Cc}\\p{Cf}\\p{Cs}\\p{Zl}\\p{Zp}]");

	private UploadFileName() {
		// Static utility.
	}

	/**
	 * The last part of the given path, without control characters and surrounding white space.
	 *
	 * @param name
	 *        A file name or a path with the separators of any operating system.
	 * @return The file name, or <code>null</code> if nothing is left of it that could name a file, or
	 *         it is longer than {@link #MAX_LENGTH}.
	 */
	public static String of(String name) {
		if (name == null) {
			return null;
		}
		String visible = INVISIBLE.matcher(name).replaceAll("");
		String result = visible.substring(Math.max(visible.lastIndexOf('/'), visible.lastIndexOf('\\')) + 1).strip();
		if (result.isEmpty() || result.equals(".") || result.equals("..") || result.length() > MAX_LENGTH) {
			return null;
		}
		return result;
	}

}
