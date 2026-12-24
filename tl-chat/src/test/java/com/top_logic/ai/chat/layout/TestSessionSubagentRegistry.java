/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.layout;

import junit.framework.TestCase;

import com.top_logic.ai.core.agent.subagent.SubagentJobRegistry;

/**
 * Tests the {@link SubagentJobRegistry} accessor of {@link ConversationRuntime}.
 */
public class TestSessionSubagentRegistry extends TestCase {

	/** A runtime that belongs to no stored conversation has no subagents. */
	public void testNoStoredConversationHasNoRegistry() {
		ConversationRuntime detached = ConversationRuntimes.detached();
		assertNull("No stored conversation - no registry.", detached.subagentRegistry(null));
		assertNull(detached.existingSubagentRegistry(null));
	}
}
