/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent.subagent;

import junit.extensions.TestSetup;
import junit.framework.Test;

/**
 * Runs a test with started {@link SubagentWorkers}, for a test that spawns background subagents
 * without the {@link com.top_logic.ai.core.execution.AgentExecutionStore} that starts them in an
 * application.
 */
public class SubagentWorkersSetup extends TestSetup {

	/**
	 * Creates a {@link SubagentWorkersSetup}.
	 *
	 * @param test
	 *        The test to run with started workers.
	 */
	public SubagentWorkersSetup(Test test) {
		super(test);
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		SubagentWorkers.start();
	}

	@Override
	protected void tearDown() throws Exception {
		SubagentWorkers.stop();
		super.tearDown();
	}
}
