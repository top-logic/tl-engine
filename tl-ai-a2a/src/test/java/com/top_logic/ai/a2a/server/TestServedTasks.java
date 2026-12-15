/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.a2a.server;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.a2a.model.ServedContext;
import com.top_logic.knowledge.wrap.person.Person;

/**
 * The tasks an {@link AgentRunBackend} served are kept in the model, so that {@code GetTask} finds
 * them after a restart of the application.
 */
public class TestServedTasks extends BasicTestCase {

	/** The calling account. */
	private static Person caller;

	/** Another account. */
	private static Person other;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (caller != null) {
			return;
		}
		caller = TestPerson.createPerson("a2a-tasks-caller");
		other = TestPerson.createPerson("a2a-tasks-other");
	}

	/**
	 * {@code GetTask} on a backend built anew, as after a restart, returns the task as its run left
	 * it, read from the model, and only to the account that called.
	 */
	public void testGetTaskAfterTheBackendIsRebuilt() throws Exception {
		A2ATask served = ServedRuns.runTask(caller, "ctx-get", "ctx-get-task", null).task();
		ServedContext context = ServedRuns.contextOf(caller, "ctx-get");
		assertEquals(ServedRuns.AGENT, context.getAgent());
		assertEquals(caller.getName(), context.getCaller());

		AgentRunBackend rebuilt = new AgentRunBackend(ServedRuns.service(null));
		try {
			A2ATask found = rebuilt.findTask("ctx-get-task", caller.getName());

			assertNotNull("GetTask finds the task after a restart.", found);
			assertEquals("ctx-get", found.contextId());
			assertEquals(served.state(), found.state());
			assertEquals(served.toJson(null), found.toJson(null));
			assertNull("Another account finds the task.", rebuilt.findTask("ctx-get-task", other.getName()));
		} finally {
			rebuilt.shutDown();
		}
	}

	/**
	 * The suite, with the services the backend runs with.
	 */
	public static Test suite() {
		return ServedRuns.suite(TestServedTasks.class);
	}
}
