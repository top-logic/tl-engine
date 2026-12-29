/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.view;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import com.top_logic.ai.tool.api.P;
import com.top_logic.ai.tool.api.ToolGroups;
import com.top_logic.ai.tool.api.ToolMethod;
import com.top_logic.ai.tool.api.ToolMode;
import com.top_logic.basic.io.StreamUtilities;
import com.top_logic.basic.io.binary.BinaryData;

/**
 * A tool that takes a file, for the agent of {@link TestChatMessageFiles}.
 *
 * <p>
 * In the group {@link ToolGroups#INTERACTION}, which every account holds, so that whether an account
 * gets the file is decided by its rights on the file alone.
 * </p>
 */
public class FileReadingTool {

	/** The name the model calls the tool by. */
	public static final String READ_ATTACHED_FILE = "readAttachedFile";

	/**
	 * Answers name and content of a text file.
	 *
	 * @param file
	 *        The file the model names by its identifier.
	 */
	@ToolMethod(description = "Reads a text file.", mode = ToolMode.READ, group = ToolGroups.INTERACTION)
	public String readAttachedFile(@P("The identifier of the file") BinaryData file) throws IOException {
		return file.getName() + ": "
			+ new String(StreamUtilities.readStreamContents(file), StandardCharsets.UTF_8);
	}
}
