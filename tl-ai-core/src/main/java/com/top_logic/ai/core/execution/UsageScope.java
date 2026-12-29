/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.execution;

import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.execution.UsageLedger.Purpose;

/**
 * What the starter of a run states about it for the {@link UsageLedger}, where the run itself does
 * not tell.
 *
 * <p>
 * An agent that names a chat runs without a session, so that it cannot write into the chat. That it
 * formulates a title, and for which conversation, is known only to who starts it.
 * </p>
 *
 * @param purpose
 *        What the run is made for, or <code>null</code> to derive it from how the run was started
 *        ({@link Purpose#ofRun}).
 * @param conversationId
 *        The {@link ExecutionRecorder#conversationIdOf id} of the session the requests are booked on, or
 *        <code>null</code> for the session of the run. It is used for booking only and gives the run
 *        no access to the session.
 * @see ToolContext#withUsageScope(UsageScope)
 */
public record UsageScope(Purpose purpose, String conversationId) {

	/** Nothing is stated: the run tells its purpose and its session itself. */
	public static final UsageScope OF_RUN = new UsageScope(null, null);

}
