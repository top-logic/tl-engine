/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tracker;

import java.util.List;

/**
 * A change of an {@link Issue}: each value that is not {@code null} replaces the one of the issue.
 *
 * @param title
 *        The new title, {@code null} to keep it.
 * @param body
 *        The new description, {@code null} to keep it.
 * @param labels
 *        The names of all labels the issue has afterwards, {@code null} to keep them.
 * @param state
 *        The new state - {@link IssueState#CLOSED} closes the issue, {@link IssueState#OPEN}
 *        reopens it -, {@code null} to keep it.
 */
public record IssueChange(String title, String body, List<String> labels, IssueState state) {

	/**
	 * Creates an {@link IssueChange}.
	 */
	public IssueChange {
		labels = labels == null ? null : List.copyOf(labels);
	}

	/**
	 * Whether the change replaces title, description or state, besides the labels.
	 */
	public boolean changesFields() {
		return title != null || body != null || state != null;
	}

}
