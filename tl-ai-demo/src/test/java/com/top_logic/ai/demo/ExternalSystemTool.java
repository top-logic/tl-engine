/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.demo;

import com.top_logic.ai.tool.api.AnswerMarking;
import com.top_logic.ai.tool.api.ToolGroups;
import com.top_logic.ai.tool.api.ToolMethod;
import com.top_logic.ai.tool.api.ToolMode;

/**
 * Test tool whose call would change something in another system, registered as the factory
 * {@code external-system} by the test configuration.
 */
public class ExternalSystemTool {

	/**
	 * Fails, because no test may reach the other system.
	 */
	@ToolMethod(description = "Changes something in another system", mode = ToolMode.EXTERNAL,
		group = ToolGroups.EGRESS, marking = AnswerMarking.NONE)
	public String changeExternalSystem() {
		throw new IllegalStateException("The call must be refused before the tool runs.");
	}

}
