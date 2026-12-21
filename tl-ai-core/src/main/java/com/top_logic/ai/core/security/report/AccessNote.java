/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.security.report;

import com.top_logic.basic.util.ResKey;

/**
 * A sentence that belongs to the effective rights of an account or a role.
 *
 * @param message
 *        The sentence.
 * @param warning
 *        Whether the sentence reports something an administrator should look at, rather than what the
 *        rows do and do not say.
 */
public record AccessNote(ResKey message, boolean warning) {

	/** A sentence about how to read the rows. */
	static AccessNote info(ResKey message) {
		return new AccessNote(message, false);
	}

	/** A sentence about something to look at. */
	static AccessNote warning(ResKey message) {
		return new AccessNote(message, true);
	}

}
