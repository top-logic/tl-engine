/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.layout;

import com.top_logic.ai.core.agent.approval.InteractionListener;
import com.top_logic.base.context.TLSubSessionContext;
import com.top_logic.knowledge.wrap.person.Person;

/**
 * Who starts a run of a conversation, and from where: the account it acts as, the window it is
 * shown in, and whether a person can answer what it asks.
 *
 * <p>
 * A run belongs to its conversation ({@link ConversationRuntime}); its origin decides what the run
 * may do and whom it may ask. A chat control starts runs from a browser window
 * ({@link #window(TLSubSessionContext, Person)}); a scheduled task, a service or a script starts them
 * without one.
 * </p>
 *
 * @param account
 *        The account the run acts as. Never <code>null</code>: a run acts as an authenticated user.
 * @param userSession
 *        The sub-session of the application window the run is started in, <code>null</code> for a run
 *        that belongs to no window. With a window, the run works in a sub-session derived from it, so
 *        that its tools operate on the window's UI.
 * @param unattended
 *        Whether nobody can answer a question of the run. {@code false} for a browser window, where a
 *        person looks at the chat; set by an entry point that has no window at all - the scheduler's
 *        {@code AgentTask}. It is carried into the run's
 *        {@link com.top_logic.ai.core.agent.ToolContext#attended() tool context} and into its security
 *        context's background ceiling. Deliberately not derived from the approval mode: a user who
 *        switched their chat to auto-approve does not want to confirm each tool call, but has not left
 *        the room.
 * @param windowless
 *        Whether the run is shown in no chat window. A run without a window - a scheduled task, a
 *        service, a script - may still be attended, when a person answers its approvals from another
 *        window. What only a chat window can show is not asked there: the sign-in at an MCP server,
 *        whose card takes a token.
 * @param interactionListener
 *        Told of the approvals and questions of the run, beside the chat windows of the account;
 *        <code>null</code> for none. Set by an entry point that brings a way to the person of its own,
 *        a run without a window ({@link com.top_logic.ai.chat.run.HeadlessChatRun}).
 */
public record RunOrigin(Person account, TLSubSessionContext userSession, boolean unattended, boolean windowless,
		InteractionListener interactionListener) {

	/**
	 * Creates a {@link RunOrigin}.
	 *
	 * @throws IllegalStateException
	 *         When no account is given: a run acts as an authenticated user, and there is none to act
	 *         as.
	 */
	public RunOrigin {
		if (account == null) {
			throw new IllegalStateException("A chat run acts as an account, and none is given.");
		}
	}

	/**
	 * The origin of a run a person starts in a browser window.
	 *
	 * @param userSession
	 *        The sub-session of the window; <code>null</code> for a run that is shown in a window but
	 *        operates on none.
	 * @param account
	 *        The person signed in to the window.
	 */
	public static RunOrigin window(TLSubSessionContext userSession, Person account) {
		return new RunOrigin(account, userSession, false, false, null);
	}

	/**
	 * This origin for a run that nobody can answer.
	 *
	 * @see #unattended()
	 */
	public RunOrigin withUnattended() {
		return new RunOrigin(account, userSession, true, windowless, interactionListener);
	}

	/**
	 * This origin for a run that no chat window shows.
	 *
	 * @see #windowless()
	 */
	public RunOrigin withWindowless() {
		return new RunOrigin(account, userSession, unattended, true, interactionListener);
	}

	/**
	 * This origin with the given listener of the run's approvals and questions.
	 *
	 * @see #interactionListener()
	 */
	public RunOrigin withInteractionListener(InteractionListener listener) {
		return new RunOrigin(account, userSession, unattended, windowless, listener);
	}

}
