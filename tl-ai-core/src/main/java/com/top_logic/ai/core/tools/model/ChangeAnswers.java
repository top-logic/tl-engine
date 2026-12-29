/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools.model;

import com.top_logic.ai.core.agent.TransactionScope;

/**
 * What the answers of the tools changing data say about the transaction of the change.
 *
 * <p>
 * The caller of a tool decides when its {@link TransactionScope} is committed: an agent run commits
 * the changes of all calls of a turn together, a call over MCP is committed on its own. The texts
 * hold for both and name no point in time.
 * </p>
 */
public final class ChangeAnswers {

	/** How an answer reports that a change was made. */
	public static final String SAVED = "The change is saved automatically; no further call is needed.";

	/** How a failure reports that the open transaction is lost, with the changes of earlier calls in it. */
	public static final String ROLLED_BACK = "This change and all changes not yet saved are rolled back.";

	private ChangeAnswers() {
		// Constants only.
	}

}
