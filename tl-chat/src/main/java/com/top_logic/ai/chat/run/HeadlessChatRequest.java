/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.run;

import java.util.Objects;

import com.top_logic.ai.chat.layout.ChatProcessor.ChatRunOptions;
import com.top_logic.ai.core.agent.approval.ApprovalMode;
import com.top_logic.ai.core.agent.approval.InteractionListener;
import com.top_logic.knowledge.wrap.person.Person;

/**
 * What a {@link HeadlessChatRun} sends, as whom, and where it is recorded.
 *
 * @param account
 *        The account the run acts as: its roles decide which agents and tools the run may use, its
 *        access rights which objects those tools may touch.
 * @param message
 *        The message to send.
 * @param options
 *        The agent, model and subject of the run; <code>null</code> for
 *        {@link ChatRunOptions#DEFAULT}.
 * @param approvalMode
 *        How the tool calls of the run are approved. {@link ApprovalMode#AUTO_APPROVE} is the only
 *        mode in which the run is unattended: nobody is asked, and the run is bounded by the
 *        tool-access policy's background allow-list instead. Any other mode makes every
 *        approval-needing call wait for an answer from a window of the account.
 * @param session
 *        The chat session the run is recorded in; <code>null</code> to record none, so that the
 *        run leaves no transcript behind.
 * @param listener
 *        The application's way to the person, told of every approval and question the run and its
 *        background subagents wait for, and of the end of each; <code>null</code> for none. The
 *        person answers through
 *        {@link com.top_logic.ai.chat.api.AccountRuns#respond(Person, String, String, String, String, String)},
 *        or in a chat window. A run with a listener asks the person and is recorded: it needs an
 *        approval mode other than {@link ApprovalMode#AUTO_APPROVE} and a session. The listener is
 *        called one call after the other, in the order the requests were asked and ended, on a
 *        thread of its own and in a system context, also after the run has ended, for as long as
 *        a subagent of the run works. What the caller attaches to the stage of
 *        {@link HeadlessChatRun#start} runs on the same queue.
 */
public record HeadlessChatRequest(Person account, String message, ChatRunOptions options,
		ApprovalMode approvalMode, SessionRecord session, InteractionListener listener) {

	/**
	 * Checks the mandatory parts and replaces missing options with the defaults.
	 *
	 * @throws IllegalArgumentException
	 *         If a listener is given with the approval mode {@link ApprovalMode#AUTO_APPROVE} or
	 *         without a session: such a run would never ask the person, or ask without a chat the
	 *         person can follow it in.
	 */
	public HeadlessChatRequest {
		Objects.requireNonNull(account, "A run needs an account to act as.");
		Objects.requireNonNull(message, "A run needs a message.");
		Objects.requireNonNull(approvalMode, "A run needs an approval mode.");
		if (listener != null && approvalMode == ApprovalMode.AUTO_APPROVE) {
			throw new IllegalArgumentException(
				"A run with a listener asks the person, so its approval mode must not be AUTO_APPROVE.");
		}
		if (listener != null && session == null) {
			throw new IllegalArgumentException(
				"A run with a listener is recorded in a chat of the person, so it needs a session.");
		}
		if (options == null) {
			options = ChatRunOptions.DEFAULT;
		}
	}
}
