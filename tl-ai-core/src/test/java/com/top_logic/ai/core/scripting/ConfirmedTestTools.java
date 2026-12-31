/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.scripting;

import com.top_logic.ai.tool.api.AnswerMarking;
import com.top_logic.ai.tool.api.Tool;
import com.top_logic.ai.tool.api.ToolGroups;
import com.top_logic.ai.tool.api.ToolMethod;
import com.top_logic.ai.tool.api.ToolMode;

/**
 * Two test tools that differ in {@link Tool#confirmEveryCall()} only, registered as the factory
 * {@code confirmed-test} by the test configuration.
 */
public class ConfirmedTestTools {

	/** Demands the confirmation of every call. */
	@ToolMethod(description = "Send", mode = ToolMode.READ, group = ToolGroups.MODEL_READ, confirmEveryCall = true,
		marking = AnswerMarking.NONE)
	public String send() {
		return "Sent.";
	}

	/** The same without the demand. */
	@ToolMethod(description = "Ping", mode = ToolMode.READ, group = ToolGroups.MODEL_READ, marking = AnswerMarking.NONE)
	public String ping() {
		return "Pong.";
	}

}
