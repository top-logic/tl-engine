/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tracker;

import com.top_logic.basic.io.binary.BinaryData;

/**
 * The name under which a file is attached to an issue.
 *
 * <p>
 * The name of a file comes from whoever uploaded it. A tracker keeps the attachment under this name
 * and links it with an address containing it, so the name is a single one, without a folder and
 * without characters that have no visible form.
 * </p>
 */
public final class AttachmentName {

	/** The name of a file whose own name leaves nothing to call it by. */
	public static final String DEFAULT_NAME = "attachment";

	private AttachmentName() {
		// Static helper only.
	}

	/**
	 * The name to attach the given file under.
	 *
	 * @return The last part of the name of the file, if it is a path with slashes or backslashes, with
	 *         a blank in place of each control character, for example a line break.
	 *         {@link #DEFAULT_NAME}, if nothing is left.
	 */
	public static String of(BinaryData file) {
		String name = file.getName();
		if (name == null) {
			return DEFAULT_NAME;
		}
		StringBuilder result = new StringBuilder();
		for (int n = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1; n < name.length(); n++) {
			char ch = name.charAt(n);
			result.append(Character.isISOControl(ch) ? ' ' : ch);
		}
		String last = result.toString().strip();
		return last.isEmpty() || last.equals(".") || last.equals("..") ? DEFAULT_NAME : last;
	}

}
