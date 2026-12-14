/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.run;

import com.top_logic.ai.tool.api.P;
import com.top_logic.ai.tool.api.ToolGroups;
import com.top_logic.ai.tool.api.ToolMethod;
import com.top_logic.ai.tool.api.ToolMode;

/**
 * A write that needs an approval and changes nothing, for the agents of
 * {@link TestHeadlessChatRunListener}.
 *
 * <p>
 * In the group {@link ToolGroups#INTERACTION}, which every account holds, so that the test account
 * may call it without a policy of the test application: whether a call needs an approval is decided
 * by its mode, not by its group.
 * </p>
 */
public class NoteTool {

	/** The name the model calls the tool by. */
	public static final String WRITE_NOTE = "writeNote";

	/**
	 * Pretends to write a note.
	 *
	 * @param text
	 *        The note.
	 * @return That it was written.
	 */
	@ToolMethod(description = "Writes a note.", mode = ToolMode.DATA_WRITE, group = ToolGroups.INTERACTION)
	public String writeNote(@P("The note") String text) {
		return "Written.";
	}
}
