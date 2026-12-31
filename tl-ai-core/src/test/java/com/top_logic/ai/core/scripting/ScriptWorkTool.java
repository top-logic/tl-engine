/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.scripting;

import java.util.function.Supplier;

import com.top_logic.ai.tool.api.AnswerMarking;
import com.top_logic.ai.tool.api.ToolGroups;
import com.top_logic.ai.tool.api.ToolMethod;
import com.top_logic.ai.tool.api.ToolMode;

/**
 * A tool of the test application that does what a test installed, for example to evaluate a script
 * inside a tool call.
 */
public class ScriptWorkTool {

	/** The name the model calls the tool by. */
	public static final String TOOL = "scriptWork";

	/** The qualified name of the tool. */
	public static final String NAME = "test-script-work." + TOOL;

	private static volatile Supplier<String> _work;

	/**
	 * Installs what the tool does.
	 *
	 * @param work
	 *        Computes the answer of a call, on the thread of the call.
	 */
	public static void install(Supplier<String> work) {
		_work = work;
	}

	/** Does the installed work. */
	@ToolMethod(name = TOOL, description = "Does what the test installed.", mode = ToolMode.READ,
		group = ToolGroups.DATA_READ, marking = AnswerMarking.NONE)
	public String work() {
		return _work.get();
	}

}
