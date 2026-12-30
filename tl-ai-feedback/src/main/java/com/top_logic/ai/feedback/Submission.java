/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.feedback;

import java.util.List;

import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.tracker.Issue;

/**
 * An issue or a comment as the user confirms it: what is sent is this and nothing else.
 *
 * @param toolCallId
 *        The call the user is asked about.
 * @param text
 *        The complete text, with the line naming the user.
 * @param files
 *        The files to attach.
 * @param commented
 *        The issue the text is a comment on, <code>null</code> for an issue of its own.
 */
record Submission(String toolCallId, String text, List<Attachment> files, Issue commented) {

	/**
	 * A file of a {@link Submission}.
	 *
	 * @param name
	 *        The name the file is attached under.
	 * @param data
	 *        The content.
	 */
	record Attachment(String name, BinaryData data) {
		// Pure data.
	}

}
