/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.execution;

import com.top_logic.ai.core.agent.AgentAccounts;
import com.top_logic.ai.core.agent.RunSecurityBinding;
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
 * account asks this rule first, so that every channel stops by the same rule: the TL-Script function
 * {@code aiAgentRunCancel}, the stop of a connector run, and the command of the agent activity.
 * </p>
 *
 * <p>
 * A stop is the decision of a person through a channel, so code that an agent run or an endpoint
 * executes stops no run through this rule ({@link RunSecurityBinding#executesRunCode()}): not a
 * tool or a script of a run, not a background run, not a request to the MCP endpoint, and not the
 * listener of a connector run. Otherwise a run that a prompt steers could stop the runs of the
 * other conversations of its person through this rule. The engine's own stops do not ask this rule
 * and stay as they are: a cancelled run cancels its background subagents through their tokens, a
 * run stops its own subagent with the tool {@code cancel_subagent}, the scheduler stops the run of
 * a stopped task through its token, and the observer of a run turns the marker into the cancel of
 * its token.
 * </p>
 *
 * <p>
 * Not here: the stop button of the chat stops the run of the window through its token and sets no
 * marker; the delete of a session stops its runs with the right to delete, also from code of a run
 * ({@code aiSessionDelete} has no such guard yet); the cancel of an A2A task is the cancel of the
 * calling account's own task, on the thread of its request.
 * </p>
 */
@FrameworkInternal
public final class RunStops {

	private RunStops() {
		// Static access only.
	}

	/**
	 * Whether a run may be stopped from the current thread at all: not from code that an agent run or
	 * an endpoint executes.
	 *
	 * <p>
	 * Asked by {@link #mayStop(Person, AgentExecution)} and {@link #mayStop(Person, AgentSession)},
	 * and on its own by a stop that checks no right of an account, such as a script without access
	 * checks.
	 * </p>
	 */
	public static boolean mayStopOnThisThread() {
		return !RunSecurityBinding.executesRunCode();
	}

	/**
	 * Whether the given account may stop the given run.
	 *
	 * <p>
	 * Never from code of a run or of an endpoint ({@link #mayStopOnThisThread()}). Otherwise the
	 * account may in two cases:
	 * </p>
	 * <ul>
	 * <li>It has the right {@code Write} on the attribute {@code cancelRequested} of the run, as the
	 * model-based security decides it. A grant on the attribute decides for it, and without one the
	 * right on the run decides. With the shipped access policy, these are the runs of the account
	 * itself, and every run for an administrator.</li>
	 * <li>It is the responsible person of the agent account that owns the session of the run, and it
	 * may read the run. Nobody signs in as an agent account, so the responsible person answers what
	 * its runs ask, and stops them too.</li>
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
		if (actor == null || !mayStopOnThisThread()) {
			return false;
		}
		ModelAccessRights rights = ModelAccessRights.getInstance();
		if (rights.isAllowed(actor, run, TlAiExecutionFactory.getCancelRequestedAgentExecutionAttr(),
			SimpleBoundCommandGroup.WRITE)) {
			return true;
		}
		return isResponsibleFor(actor, run) && rights.isAllowed(actor, run, SimpleBoundCommandGroup.READ);
	}

	/**
	 * Whether the given account may stop the run of the given session that has not recorded its
	 * execution yet.
	 *
	 * <p>
	 * Such a run has no attribute {@code cancelRequested} yet, so its session decides as a whole, as
	 * the TL-Script functions check a queued run: the right {@code Write} on the session, or the
	 * responsible person of the agent account that owns the session, who may read it. Never from code
	 * of a run or of an endpoint ({@link #mayStopOnThisThread()}).
	 * </p>
	 *
	 * @param actor
	 *        The account that asks to stop the run; <code>null</code> may not.
	 * @param session
	 *        The session of the run.
	 */
	public static boolean mayStop(Person actor, AgentSession session) {
		if (actor == null || !mayStopOnThisThread()) {
			return false;
		}
		ModelAccessRights rights = ModelAccessRights.getInstance();
		if (rights.isAllowed(actor, session, SimpleBoundCommandGroup.WRITE)) {
			return true;
		}
		return isResponsibleFor(actor, session) && rights.isAllowed(actor, session, SimpleBoundCommandGroup.READ);
	}

	/** Whether the given account is the responsible person of the agent account that owns the run. */
	private static boolean isResponsibleFor(Person actor, AgentExecution run) {
		return isResponsibleFor(actor, run.getSession());
	}

	/** Whether the given account is the responsible person of the agent account that owns the session. */
	private static boolean isResponsibleFor(Person actor, AgentSession session) {
		Person owner = session == null ? null : session.getOwner();
		return owner != null && owner.isAgentAccount() && actor.equals(AgentAccounts.responderOf(owner));
	}

}
