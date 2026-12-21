/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.layout;

import java.lang.ref.WeakReference;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.chat.history.ChatHistoryService;
import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.basic.sched.SchedulerService;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.ai.core.agent.StopReason;
import com.top_logic.ai.core.agent.subagent.SubagentJob;
import com.top_logic.ai.core.agent.subagent.SubagentJobRegistry;
import com.top_logic.ai.core.agent.subagent.SubagentJobStatus;
import com.top_logic.ai.core.agent.subagent.SubagentResult;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.util.model.ModelService;

/**
 * A closed window can be collected, although the subagents of its chats - kept by the process - work
 * on.
 *
 * <p>
 * What listens to a chat's subagent registry - the waker and the register of its questions - is the
 * {@link ConversationRuntime} of the chat, which holds no window. A window that started a subagent
 * is therefore not kept in memory as long as the registry is.
 * </p>
 */
public class TestClosedWindowIsReleased extends BasicTestCase {

	private static Person owner;

	private static String chat;

	private final CountDownLatch _release = new CountDownLatch(1);

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (owner == null) {
			owner = TestPerson.createPerson("closes-her-window");
			chat = ChatHistoryService.createSession("Closed window", owner).tHandle().getObjectName()
				.toExternalForm();
			HistoryUtils.updateSessionRevision();
		}
	}

	@Override
	protected void tearDown() throws Exception {
		_release.countDown();
		super.tearDown();
	}

	/** The window goes while its subagent works: the window can be collected, the subagent goes on. */
	public void testAClosedWindowCanBeCollected() throws Exception {
		TaskProgressTracker window = new TaskProgressTracker();
		SubagentJob job = spawnIn(window);
		WeakReference<TaskProgressTracker> ref = new WeakReference<>(window);

		window = null;

		assertTrue("Nothing may hold the closed window's chat any more.", collected(ref));
		assertEquals("Its subagent works on.", SubagentJobStatus.RUNNING, job.status());
		assertNotNull("The conversation still listens to its subagents.",
			ConversationRuntimes.of(chat).subagentWaker());
	}

	/** A deleted conversation stops listening to its subagents. */
	public void testADeletedConversationStopsListening() throws Exception {
		TaskProgressTracker window = new TaskProgressTracker();
		spawnIn(window);
		ConversationRuntime runtime = ConversationRuntimes.of(chat);

		ConversationRuntimes.deleted(chat);

		assertNull("The deleted conversation listens to no subagent any more.", runtime.subagentWaker());
		runtime.subagentRegistry(owner);
		assertNull("A run of the deleted conversation that ends later does not attach it again.",
			runtime.subagentWaker());
	}

	/** Spawns a blocking subagent in the window's chat. */
	private SubagentJob spawnIn(TaskProgressTracker tracker) throws InterruptedException {
		assertTrue(tracker.getSessionManager().switchSession(chat, owner));
		SubagentJobRegistry registry = tracker.getActiveSubagentRegistry();
		assertNotNull("The conversation listens to its subagents.",
			ConversationRuntimes.of(chat).subagentWaker());
		SubagentJob job = registry.register("worker", "task", new CancellationToken());
		CountDownLatch running = new CountDownLatch(1);
		registry.spawn(job, j -> {
			running.countDown();
			while (!_release.await(20, TimeUnit.MILLISECONDS)) {
				if (j.cancellationToken().isCancelled()) {
					throw new java.util.concurrent.CancellationException("Subagent cancelled.");
				}
			}
			return new SubagentResult("done", TokenUsage.EMPTY, 1L, 0, StopReason.COMPLETE);
		});
		assertTrue(running.await(5, TimeUnit.SECONDS));
		return job;
	}

	private static boolean collected(WeakReference<?> ref) throws InterruptedException {
		for (int i = 0; i < 200 && ref.get() != null; i++) {
			System.gc();
			Thread.sleep(50);
		}
		return ref.get() == null;
	}

	/** */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestClosedWindowIsReleased.class),
				ModelService.Module.INSTANCE,
				SchedulerService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE,
				ConversationRuntimes.Module.INSTANCE));
	}
}
