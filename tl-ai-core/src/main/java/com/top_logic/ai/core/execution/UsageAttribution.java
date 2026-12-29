/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.execution;

import java.util.Objects;

import com.top_logic.ai.tool.api.RunInfo;
import com.top_logic.ai.core.agent.SecurityContext;
import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.execution.UsageLedger.Purpose;
import com.top_logic.knowledge.wrap.person.Person;

/**
 * Whom and what a request to a model is booked on in the {@link UsageLedger}.
 *
 * @param account
 *        The account the request was made for; <code>null</code> for a request nobody is accountable
 *        for.
 * @param conversationId
 *        The {@link ExecutionRecorder#conversationIdOf id} of the session the request belongs to, or
 *        <code>null</code> for a request outside a conversation. An id rather than the session, so
 *        that it can be named by any thread, and also after the session was deleted.
 * @param agent
 *        The name of the agent that made the request, or <code>null</code>.
 * @param provider
 *        The id of the provider that served the model, or <code>null</code> when it is not known.
 * @param model
 *        The model that answered, or <code>null</code>.
 * @param purpose
 *        What the request was made for; must not be <code>null</code>.
 */
public record UsageAttribution(Person account, String conversationId, String agent, String provider, String model,
		Purpose purpose) {

	/** Creates a {@link UsageAttribution}. */
	public UsageAttribution {
		Objects.requireNonNull(purpose, "The purpose of a request must be stated.");
	}

	/**
	 * The attribution of a request an agent makes for what its run is about: the purpose is the one
	 * the {@link ToolContext#usageScope() usage scope} of the run states, or else
	 * {@link Purpose#ofRun}.
	 *
	 * @see #ofRun(ToolContext, String, String, Purpose)
	 */
	public static UsageAttribution ofRun(ToolContext context, String provider, String model) {
		Purpose stated = context.usageScope().purpose();
		return ofRun(context, provider, model,
			stated != null ? stated : Purpose.ofRun(context.security().principal()));
	}

	/**
	 * The attribution of a request a run makes.
	 *
	 * <p>
	 * A delegated run acts for the account of the run that delegated it, so its requests are booked
	 * on that account.
	 * </p>
	 *
	 * @param context
	 *        The context of the run; names the account, the conversation and the agent.
	 * @param provider
	 *        See {@link #provider()}.
	 * @param model
	 *        See {@link #model()}.
	 * @param purpose
	 *        See {@link #purpose()}.
	 */
	public static UsageAttribution ofRun(ToolContext context, String provider, String model, Purpose purpose) {
		SecurityContext security = context.security();
		Person account = security == null ? null : security.runAuthorization().principal();
		RunInfo run = context.runInfo();
		String stated = context.usageScope().conversationId();
		return new UsageAttribution(account, stated != null ? stated : run.conversationId(), run.agentName(),
			provider, model, purpose);
	}

}
