/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.mcp;

import java.util.Collections;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.junit.LiveThreads;
import com.top_logic.basic.module.ModuleUtil;

import reactor.core.scheduler.Schedulers;

/**
 * Tests that the {@link ReactorRuntime} ends the threads of the shared schedulers of Project Reactor
 * when it shuts down, and that the service using the MCP library depends on it.
 */
public class TestReactorShutdown extends TestCase {

	/** The prefix Reactor gives the names of the threads of its bounded elastic scheduler. */
	private static final String BOUNDED_ELASTIC = "boundedElastic-";

	private static final long PATIENCE_SECONDS = 20;

	/**
	 * Runs the tests with the {@link ReactorRuntime} started.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(
				ServiceTestSetup.withThreadContext(new TestSuite(TestReactorShutdown.class)),
				ReactorRuntime.Module.INSTANCE));
	}

	@Override
	protected void tearDown() throws Exception {
		// The setup of the suite expects the service to be running when it stops it.
		if (!ReactorRuntime.Module.INSTANCE.isActive()) {
			ModuleUtil.INSTANCE.startUp(ReactorRuntime.Module.INSTANCE);
		}
		super.tearDown();
	}

	/**
	 * A thread of the bounded elastic scheduler lives while the service runs (negative case) and
	 * ends with the shutdown of the service. Afterwards, Reactor works again.
	 */
	public void testShutdownEndsSchedulerThreads() throws Exception {
		Thread worker = runOnBoundedElastic();
		assertTrue("The scheduler thread has the name Reactor gives it: " + worker.getName(),
			worker.getName().startsWith(BOUNDED_ELASTIC));
		assertTrue("The scheduler thread lives while the service runs.", worker.isAlive());

		ModuleUtil.INSTANCE.shutDown(ReactorRuntime.Module.INSTANCE);

		worker.join(TimeUnit.SECONDS.toMillis(PATIENCE_SECONDS));
		assertFalse("The scheduler thread ends with the service.", worker.isAlive());
		LiveThreads.withPrefix(BOUNDED_ELASTIC).assertNoneStartedSince("No scheduler thread outlives the service",
			Collections.emptySet());

		ModuleUtil.INSTANCE.startUp(ReactorRuntime.Module.INSTANCE);
		assertTrue("Reactor works after a restart of the service.", runOnBoundedElastic().isAlive());
	}

	/**
	 * The service connecting to MCP servers is shut down before the {@link ReactorRuntime}.
	 */
	public void testMcpServerRegistryDependsOnReactorRuntime() {
		assertTrue(McpServerRegistry.Module.INSTANCE.getDependencies().contains(ReactorRuntime.Module.class));
	}

	/**
	 * Runs a task on the bounded elastic scheduler.
	 *
	 * @return The thread that ran the task.
	 */
	private static Thread runOnBoundedElastic() throws InterruptedException {
		AtomicReference<Thread> worker = new AtomicReference<>();
		CountDownLatch ran = new CountDownLatch(1);
		Schedulers.boundedElastic().schedule(() -> {
			worker.set(Thread.currentThread());
			ran.countDown();
		});
		assertTrue("The scheduler runs the task.", ran.await(PATIENCE_SECONDS, TimeUnit.SECONDS));
		return worker.get();
	}

}
