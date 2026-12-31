/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.mcp;

import java.time.Duration;
import java.util.Map;

/**
 * One <code>tools/call</code> to an MCP server.
 *
 * @param tool
 *        The name of the tool at the server.
 * @param arguments
 *        The arguments of the call.
 * @param mayAsk
 *        Whether the server may ask the person during the call: the run has a chat that shows the
 *        questions. Declared to the server with the call.
 * @param inputResponses
 *        The answers to the questions with which the server answered the call before, by the keys of
 *        the questions. <code>null</code> when the server asked nothing.
 * @param requestState
 *        The state the server handed out with its last answer to this call, unchanged.
 *        <code>null</code> for none. The server may trust it, so it never goes with another call.
 * @param timeout
 *        How long to wait for the answer, <code>null</code> for the timeout of the server.
 */
record McpToolCall(String tool, Map<String, Object> arguments, boolean mayAsk, Map<String, Object> inputResponses,
		String requestState, Duration timeout) {

	/**
	 * A call during which the server can ask nobody.
	 */
	static McpToolCall unattended(String tool, Map<String, Object> arguments) {
		return new McpToolCall(tool, arguments, false, null, null, null);
	}

	/**
	 * A call during which the server may ask the person.
	 */
	static McpToolCall attended(String tool, Map<String, Object> arguments) {
		return new McpToolCall(tool, arguments, true, null, null, null);
	}

	/**
	 * This call once more, after the server answered it with questions.
	 *
	 * @see McpToolOutcome.InputRequired
	 */
	McpToolCall next(Map<String, Object> responses, String state, Duration newTimeout) {
		return new McpToolCall(tool, arguments, mayAsk, responses, state, newTimeout);
	}

	/**
	 * Whether this call goes on with one that the server answered before.
	 */
	boolean isContinuation() {
		return inputResponses != null || requestState != null;
	}

	/**
	 * Without the arguments, the answers and the state: the answers are what a person entered.
	 */
	@Override
	public String toString() {
		return "McpToolCall[" + tool + "]";
	}

}
