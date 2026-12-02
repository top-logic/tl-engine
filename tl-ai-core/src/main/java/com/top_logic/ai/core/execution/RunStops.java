/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.execution;

import com.top_logic.ai.core.agent.AgentAccounts;
import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.core.execution.model.AgentSession;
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
	 * It may in two cases:
	 * </p>
	 * <ul>
	 * <li>It has the right {@code Write} on the attribute {@code cancelRequested} of the run, as the
	 * model-based security decides it. A grant on the attribute decides for it, and without one the
	 * right on the run decides. With the shipped access policy, these are the runs of the account
	 * itself, and every run for an administrator.</li>
	 * <li>It is the responsible person of the agent account that owns the session of the run, and it
	 * may read the run. Nobody signs in as an agent account, so the responsible person answers what
	 * its runs ask, and she stops them too.</li>
	 * </ul>
	 *
	 * <p>
	 * The second case is a rule of the engine and not a grant of the access policy: a grant on
	 * {@code cancelRequested} would decide in place of the right on the run, and the roles of an
	 * application that may write runs would lose their stop.
	 * </p>
	 *
	 * @param actor
	 *        The account that asks to stop the run; <code>null</code> may not.
	 * @param run
	 *        The recorded run.
	 */
	public static boolean mayStop(Person actor, AgentExecution run) {
		if (actor == null) {
			return false;
		}
		ModelAccessRights rights = ModelAccessRights.getInstance();
		if (rights.isAllowed(actor, run, TlAiExecutionFactory.getCancelRequestedAgentExecutionAttr(),
			SimpleBoundCommandGroup.WRITE)) {
			return true;
		}
		return isResponsibleFor(actor, run) && rights.isAllowed(actor, run, SimpleBoundCommandGroup.READ);
	}

	/** Whether the given account is the responsible person of the agent account that owns the run. */
	private static boolean isResponsibleFor(Person actor, AgentExecution run) {
		AgentSession session = run.getSession();
		Person owner = session == null ? null : session.getOwner();
		return owner != null && owner.isAgentAccount() && actor.equals(AgentAccounts.responderOf(owner));
	}

}
