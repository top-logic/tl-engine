/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.run;

import java.util.Objects;

import com.top_logic.ai.chat.layout.ChatProcessor.ChatRunOptions;
import com.top_logic.ai.core.agent.approval.ApprovalMode;
import com.top_logic.ai.core.security.RunInitiator;
import com.top_logic.knowledge.wrap.person.Person;

/**
 * What a {@link HeadlessChatRun} sends, as whom, who started it, and where it is recorded.
 *
 * @param account
 *        The account the run acts as: its roles decide which agents and tools the run may use, its
 *        access rights which objects those tools may touch.
 * @param initiator
 *        Who or what started the run, for example {@link RunInitiator#task(String) the scheduled
 *        task}. Not the account: a task acts as an agent account, but the task started the run. The
 *        run records it.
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
 */
public record HeadlessChatRequest(Person account, RunInitiator initiator, String message,
		ChatRunOptions options, ApprovalMode approvalMode, SessionRecord session) {

	/** Checks the mandatory parts and replaces missing options with the defaults. */
	public HeadlessChatRequest {
		Objects.requireNonNull(account, "A run needs an account to act as.");
		Objects.requireNonNull(initiator, "A run needs to state who or what started it.");
		Objects.requireNonNull(message, "A run needs a message.");
		Objects.requireNonNull(approvalMode, "A run needs an approval mode.");
		if (options == null) {
			options = ChatRunOptions.DEFAULT;
		}
	}
}
