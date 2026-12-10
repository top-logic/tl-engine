/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.layout;

import java.util.Collections;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.chat.api.ChatEventHandlerRegistry;
import com.top_logic.ai.chat.api.ChatSSEHandler;
import com.top_logic.ai.core.limits.BoundedWorkerPool;
import com.top_logic.basic.module.ModuleUtil;
import com.top_logic.basic.thread.LiveThreads;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;

/**
 * Tests that the {@link ChatThreads} own the threads of the chat: its shutdown ends the workers of
 * the agent runs and of the streams, a send or a stream without the running service is refused like
 * one that finds no room, and a restarted service carries sends and streams again.
 */
public class TestChatThreads extends TestCase {

	private static final long PATIENCE_SECONDS = 20;

	private static final String WINDOW = "w1";

	@Override
	protected void tearDown() throws Exception {
		// The setup of the suite expects the service to be running when it stops it.
		if (!ChatThreads.Module.INSTANCE.isActive()) {
			ModuleUtil.INSTANCE.startUp(ChatThreads.Module.INSTANCE);
		}
		super.tearDown();
	}

	/**
	 * A worker of the agent runs and a worker of the streams live while the service runs (negative
	 * case) and end with its shutdown. The pool of the stopped service takes no task any more. After
	 * a restart, both pools work again.
	 */
	public void testShutdownEndsTheWorkers() throws Exception {
		ChatThreads threads = ChatThreads.getInstance();
		Thread run = runWorker();
		Thread stream = streamWorker();
		assertTrue(run.getName(), run.getName().startsWith(ChatThreads.RUN_THREAD_PREFIX));
		assertTrue(stream.getName(), stream.getName().startsWith(ChatThreads.STREAM_THREAD_PREFIX));
		assertTrue("The worker of the runs lives while the service runs.", run.isAlive());
		assertTrue("The worker of the streams lives while the service runs.", stream.isAlive());
		BoundedWorkerPool runs = threads.runs();

		ModuleUtil.INSTANCE.shutDown(ChatThreads.Module.INSTANCE);

		run.join(TimeUnit.SECONDS.toMillis(PATIENCE_SECONDS));
		stream.join(TimeUnit.SECONDS.toMillis(PATIENCE_SECONDS));
		assertFalse("The worker of the runs ends with the service.", run.isAlive());
		assertFalse("The worker of the streams ends with the service.", stream.isAlive());
		LiveThreads.withPrefix(ChatThreads.RUN_THREAD_PREFIX).assertNoneStartedSince("No worker of the runs is left",
			Collections.emptySet());
		LiveThreads.withPrefix(ChatThreads.STREAM_THREAD_PREFIX)
			.assertNoneStartedSince("No worker of the streams is left", Collections.emptySet());
		assertNull(ChatThreads.getInstance());
		try {
			runs.submit(() -> {
				// Not run.
			});
			fail("The pool of the stopped service took a task.");
		} catch (RejectedExecutionException ex) {
			// Expected.
		}
		try {
			threads.streams();
			fail("The stopped service handed out its stream workers.");
		} catch (RejectedExecutionException ex) {
			// Expected.
		}
		LiveThreads.withPrefix(ChatThreads.RUN_THREAD_PREFIX)
			.assertNoneStartedSince("A refused task starts no worker", Collections.emptySet());

		ModuleUtil.INSTANCE.startUp(ChatThreads.Module.INSTANCE);

		assertNotSame(threads, ChatThreads.getInstance());
		assertTrue("The restarted service carries runs.", runWorker().isAlive());
		assertTrue("The restarted service carries streams.", streamWorker().isAlive());
	}

	/**
	 * A send that arrives without the running service is refused like one that finds no room, and
	 * starts no worker.
	 */
	public void testSendWithoutServiceIsRefused() throws Exception {
		ModuleUtil.INSTANCE.shutDown(ChatThreads.Module.INSTANCE);

		assertFalse(ChatRunExecutor.hasRoom());
		try {
			ChatRunExecutor.submit(() -> {
				// Not run.
			});
			fail("A send without the running service was accepted.");
		} catch (ChatRunExecutor.NoRoom ex) {
			assertEquals(ChatRunExecutor.noRoomDescription(), ex.getMessage());
		}
		try {
			ChatRunExecutor.submit(() -> {
				// Not run.
			}, position -> fail("A refused send has no place in the queue."));
			fail("A send without the running service was accepted.");
		} catch (ChatRunExecutor.NoRoom ex) {
			// Expected.
		}
		LiveThreads.withPrefix(ChatThreads.RUN_THREAD_PREFIX)
			.assertNoneStartedSince("A refused send starts no worker", Collections.emptySet());
	}

	/**
	 * A stream that is started without the running service reports that it was not started, is not
	 * the stream of its conversation, and starts no worker.
	 */
	public void testStreamWithoutServiceIsNotStarted() throws Exception {
		ReactWindowRegistry registry = new ReactWindowRegistry("test-session");
		SSEUpdateQueue queue = registry.getOrCreateQueue(WINDOW);
		TaskProgressTracker tracker = new TaskProgressTracker();

		ChatSSEHandler running = new ChatSSEHandler(tracker, null, registry, WINDOW, queue, "t1", Locale.ENGLISH);
		try {
			assertTrue("With the service, the stream starts.", running.start());
			assertTrue(running.isActive());
		} finally {
			running.stop();
		}

		ModuleUtil.INSTANCE.shutDown(ChatThreads.Module.INSTANCE);

		ChatSSEHandler refused = new ChatSSEHandler(tracker, null, registry, WINDOW, queue, "t2", Locale.ENGLISH);
		assertFalse(refused.start());
		assertFalse(refused.isActive());
		assertNull(ChatEventHandlerRegistry.find(tracker));
		LiveThreads.withPrefix(ChatThreads.STREAM_THREAD_PREFIX)
			.assertNoneStartedSince("A refused stream starts no worker", Collections.emptySet());
	}

	/**
	 * Runs a task on a worker of the agent runs.
	 *
	 * @return The worker.
	 */
	private static Thread runWorker() throws Exception {
		AtomicReference<Thread> worker = new AtomicReference<>();
		ChatRunExecutor.submit(() -> worker.set(Thread.currentThread())).get(PATIENCE_SECONDS, TimeUnit.SECONDS);
		return worker.get();
	}

	/**
	 * Runs a task on a worker of the streams.
	 *
	 * @return The worker.
	 */
	private static Thread streamWorker() throws Exception {
		AtomicReference<Thread> worker = new AtomicReference<>();
		CountDownLatch ran = new CountDownLatch(1);
		ChatThreads.getInstance().streams().execute(() -> {
			worker.set(Thread.currentThread());
			ran.countDown();
		});
		assertTrue("The stream workers run the task.", ran.await(PATIENCE_SECONDS, TimeUnit.SECONDS));
		return worker.get();
	}

	/**
	 * Runs the tests with the {@link ChatThreads} started.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(new TestSuite(TestChatThreads.class), ChatThreads.Module.INSTANCE));
	}

}
