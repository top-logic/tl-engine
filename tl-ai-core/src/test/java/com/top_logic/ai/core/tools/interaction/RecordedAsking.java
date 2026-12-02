/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools.interaction;

import java.util.UUID;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore.SessionKind;
import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.util.model.ModelService;

/**
 * A recorded run that may ask its person: {@code askUser} asks only in a run that stores the
 * question, addressed to an account (#30609).
 */
public final class RecordedAsking {

	private RecordedAsking() {
		// Static utility.
	}

	/** A context of a recorded run in a conversation of the given person. */
	public static ToolContext contextOf(Person owner) {
		ToolContext context = ToolContext.unrestricted();
		context.executionHandle().set(executionOf(owner));
		return context;
	}

	/** A recorded run in a conversation of the given person. */
	public static AgentExecution executionOf(Person owner) {
		AgentExecutionStore store = AgentExecutionStore.getInstance();
		AgentSession session = store.createSession(SessionKind.CHAT, owner, "ask-" + UUID.randomUUID());
		return store.beginExecution(session, "run-" + UUID.randomUUID(), "worker", null, null, null);
	}

	/** The suite of the given test, on a knowledge base with persons and the execution store. */
	public static Test suite(Class<?> test) {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(test),
				ModelService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE));
	}
}
