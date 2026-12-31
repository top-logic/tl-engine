/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.a2a.server;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import junit.framework.TestCase;

import com.top_logic.ai.core.agent.approval.ElicitationForm;
import com.top_logic.ai.core.agent.approval.ElicitationRequest;
import com.top_logic.ai.core.agent.approval.UserInteractionRequest;
import com.top_logic.ai.core.agent.approval.UserInteractionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore.InteractionState;
import com.top_logic.basic.util.ResKey;

/**
 * Tests which questions of a run {@link A2AInteractionListener} hands to the calling agent.
 */
public class TestA2AInteractionListener extends TestCase {

	private final AtomicInteger _published = new AtomicInteger();

	/** A question of an MCP server is for a person: the calling agent neither sees nor answers it. */
	public void testQuestionOfAServerIsNotForTheCallingAgent() {
		UserInteractionStore store = store();

		UserInteractionRequest question = store.createElicitation(ElicitationRequest.form("server",
			ResKey.text("Service"), "Your name?", ElicitationForm.parse(Map.of("type", "object"))), "Question");

		assertFalse(store.isPending(question.getId()));
		assertEquals(InteractionState.CANCELLED, store.await(question.getId(), Duration.ZERO).state());
		assertEquals(0, _published.get());
	}

	/** A question of the agent goes to the calling agent. */
	public void testQuestionOfTheAgentIsPublished() {
		UserInteractionStore store = store();

		UserInteractionRequest question = store.createRequest("Which year?", "Year", "text", List.of(), false);

		assertTrue(store.isPending(question.getId()));
		assertEquals(1, _published.get());
	}

	private UserInteractionStore store() {
		A2ATask task = new A2ATask("task", "context", "agent", "root");
		return A2AInteractionListener.storeFor(task, _published::incrementAndGet);
	}

}
