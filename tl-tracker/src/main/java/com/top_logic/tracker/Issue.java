/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tracker;

import java.time.Instant;
import java.util.List;

/**
 * An issue in an {@link IssueTracker}.
 *
 * @param number
 *        The number of the issue in its tracker.
 * @param title
 *        The title.
 * @param body
 *        The description, empty if it has none.
 * @param labels
 *        The names of its labels, in the order the tracker reports them.
 * @param state
 *        Whether it is open.
 * @param author
 *        The login of the user who filed it in the tracker, {@code null} if it is not known.
 * @param createdAt
 *        When it was filed.
 * @param updatedAt
 *        When it was last changed.
 * @param webUrl
 *        Its page in the user interface of the tracker.
 */
public record Issue(int number, String title, String body, List<String> labels, IssueState state, String author,
		Instant createdAt, Instant updatedAt, String webUrl) {

	/**
	 * Creates an {@link Issue}.
	 */
	public Issue {
		body = body == null ? "" : body;
		labels = List.copyOf(labels);
	}

}
