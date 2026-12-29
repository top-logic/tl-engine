/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tracker;

import com.top_logic.basic.io.binary.BinaryData;

/**
 * A file attached to an {@link Issue}, see {@link IssueTracker#attach(int, BinaryData)}.
 *
 * @param name
 *        The name the tracker keeps the file under. It may differ from the name given, e.g. if the
 *        issue already has a file of that name.
 * @param webUrl
 *        The address of the file in the tracker, {@code null} if the tracker does not tell it.
 */
public record IssueAttachment(String name, String webUrl) {
	// Pure data.
}
