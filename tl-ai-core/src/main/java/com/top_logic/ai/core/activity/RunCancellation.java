/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.activity;

import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.core.execution.model.ExecutionStatus;
import com.top_logic.ai.core.execution.model.TlAiExecutionFactory;
import com.top_logic.basic.util.ResKey;
import com.top_logic.model.TLClassifier;
import com.top_logic.model.security.ModelAccessRights;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.util.TLContext;

/**
 * Cancelling a running {@link AgentExecution} on request of a user: when it is offered, who may do
 * it, and what the user is told.
 *
 * <p>
 * A cancellation is asynchronous. The node executing the run observes the request and the run ends as
 * cancelled at its next turn, which the messages say rather than pretending that the run is already
 * over.
 * </p>
 *
 * <p>
 * A user may cancel a run if they may write its attribute <code>cancelRequested</code>. The marker is
 * nevertheless not written in a transaction of the user interface but by the
 * {@link AgentExecutionStore}, which reads the state of the run at the head revision first, so that a
 * run finishing on another cluster node at the same time is seen correctly.
 * </p>
 *
 * @see AgentExecutionStore#requestCancel(AgentExecution)
 */
public class RunCancellation {

	private RunCancellation() {
		// Static utility.
	}

	/**
	 * Why the current user cannot cancel the given run.
	 *
	 * @param run
	 *        The run, possibly <code>null</code> or an object of another type.
	 * @return The reason, or <code>null</code> if the run can be cancelled.
	 */
	public static ResKey obstacle(Object run) {
		if (!(run instanceof AgentExecution execution) || !execution.tValid()) {
			return I18NConstants.REQUEST_CANCEL_DISABLED_NO_RUN;
		}
		if (!AgentExecutionStore.Module.INSTANCE.isActive()) {
			return I18NConstants.REQUEST_CANCEL_DISABLED_NO_STORE;
		}
		ModelAccessRights rights = ModelAccessRights.getInstance();
		if (!rights.isReadAllowed(execution, TlAiExecutionFactory.getStatusAgentExecutionAttr())) {
			return I18NConstants.REQUEST_CANCEL_DISABLED_DENIED;
		}
		TLClassifier status = execution.getStatus();
		if (!ExecutionStatus.runningClassifier().equals(status) && !ExecutionStatus.waitingClassifier().equals(status)) {
			return I18NConstants.REQUEST_CANCEL_DISABLED_TERMINAL;
		}
		if (execution.getCancelRequested()) {
			return I18NConstants.REQUEST_CANCEL_DISABLED_PENDING;
		}
		if (!rights.isAllowed(TLContext.currentUser(), execution,
			TlAiExecutionFactory.getCancelRequestedAgentExecutionAttr(), SimpleBoundCommandGroup.WRITE)) {
			return I18NConstants.REQUEST_CANCEL_DISABLED_DENIED;
		}
		return null;
	}

	/**
	 * Requests the cancellation of the given run, unless there is an {@link #obstacle(Object)}.
	 *
	 * @param run
	 *        The run to cancel.
	 * @return What to tell the user: that the cancellation was requested, or why it was not.
	 */
	public static ResKey request(Object run) {
		ResKey obstacle = obstacle(run);
		if (obstacle != null) {
			return obstacle;
		}
		return AgentExecutionStore.getInstance().requestCancel((AgentExecution) run)
			? I18NConstants.REQUEST_CANCEL_SENT
			: I18NConstants.REQUEST_CANCEL_NOT_RUNNING;
	}
}
