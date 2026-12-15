/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.security.report;

/**
 * Whether somebody watches an agent run.
 */
public enum RunMode {

	/** A user is present and can be asked for an approval. */
	INTERACTIVE,

	/** Nobody is present, so the background limit of the policy applies in addition. */
	BACKGROUND;

}
