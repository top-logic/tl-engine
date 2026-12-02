/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.execution;

import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.core.execution.model.TlAiExecutionFactory;
import com.top_logic.basic.annotation.FrameworkInternal;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.security.ModelAccessRights;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;

/**
 * Who stops a recorded run.
 *
 * <p>
 * A run is stopped through its cancel marker ({@link AgentExecutionStore#requestCancel}), which the
 * node of the run reads. The marker itself checks nothing. Each place that stops a run for an
 * account asks this rule first, so that every channel stops by the same rule.
 * </p>
 */
@FrameworkInternal
public final class RunStops {

	private RunStops() {
		// Static access only.
	}

	/**
	 * Whether the given account may stop the given run.
	 *
	 * <p>
	 * It may when it has the right {@code Write} on the attribute {@code cancelRequested} of the run,
	 * as the model-based security decides it. A grant on the attribute decides for it, and without
	 * one the right on the run decides. With the shipped access policy, these are the runs of the
	 * account itself, and every run for an administrator.
	 * </p>
	 *
	 * @param actor
	 *        The account that asks to stop the run; <code>null</code> may not.
	 * @param run
	 *        The recorded run.
	 */
	public static boolean mayStop(Person actor, AgentExecution run) {
		return actor != null && ModelAccessRights.getInstance().isAllowed(actor, run,
			TlAiExecutionFactory.getCancelRequestedAgentExecutionAttr(), SimpleBoundCommandGroup.WRITE);
	}

}
