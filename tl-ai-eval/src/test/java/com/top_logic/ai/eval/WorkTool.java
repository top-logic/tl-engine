/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.eval;

import com.top_logic.ai.tool.api.AnswerMarking;
import com.top_logic.ai.tool.api.ToolGroups;
import com.top_logic.ai.tool.api.ToolMethod;
import com.top_logic.ai.tool.api.ToolMode;
import com.top_logic.ai.tool.api.ToolResult;

/**
 * A tool that does what the test {@link #install(Work) installed}, on the thread of its call.
 *
 * <p>
 * Registered as the factory {@code test-work} in the configuration of the tests.
 * </p>
 */
public class WorkTool {

	/** The qualified name of the tool. */
	public static final String NAME = "test-work.work";

	/** What a call of the tool does. */
	@FunctionalInterface
	public interface Work {
		/** Runs a call of the tool. */
		ToolResult run();
	}

	private static final Work NOT_INSTALLED = () -> ToolResult.failure("No work installed.");

	private static volatile Work _work = NOT_INSTALLED;

	/** Creates a {@link WorkTool}. */
	public WorkTool() {
		// Required public no-arg constructor for ReflectiveToolFactory.
	}

	/** Installs what every subsequent call does; <code>null</code> for nothing. */
	public static void install(Work work) {
		_work = work == null ? NOT_INSTALLED : work;
	}

	/** Does the installed work. */
	@ToolMethod(description = "Does what the test installed.", mode = ToolMode.READ,
		group = ToolGroups.DATA_READ, marking = AnswerMarking.TOOL)
	public ToolResult work() {
		return _work.run();
	}
}
