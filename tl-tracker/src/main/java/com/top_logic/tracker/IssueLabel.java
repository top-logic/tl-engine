/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tracker;

/**
 * A label a tracker is to offer, see {@link IssueTracker#ensureLabels(java.util.List)}.
 *
 * @param name
 *        The name, by which the operations of the {@link IssueTracker} refer to the label.
 * @param color
 *        The color, as six hexadecimal digits without {@code #}, e.g. {@code 0e8a16}.
 * @param description
 *        What the label means.
 */
public record IssueLabel(String name, String color, String description) {
	// Pure data.
}
