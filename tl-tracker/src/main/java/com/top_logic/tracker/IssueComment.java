/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tracker;

import java.time.Instant;

/**
 * A comment on an {@link Issue}.
 *
 * @param id
 *        The identifier of the comment in the tracker.
 * @param author
 *        The login of the user who wrote it, {@code null} if it is not known.
 * @param body
 *        The text.
 * @param createdAt
 *        When it was written.
 */
public record IssueComment(long id, String author, String body, Instant createdAt) {

	/**
	 * Creates an {@link IssueComment}.
	 */
	public IssueComment {
		body = body == null ? "" : body;
	}

}
