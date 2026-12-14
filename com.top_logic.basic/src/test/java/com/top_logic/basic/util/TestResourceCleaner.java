/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.util;

import java.lang.ref.Cleaner.Cleanable;
import java.lang.ref.WeakReference;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.module.ModuleUtil;
import com.top_logic.basic.util.ResourceCleaner.OnShutdown;

/**
 * Tests that the {@link ResourceCleaner} runs the action of a registration when its object becomes
 * unreachable or when it is cleaned explicitly, and that its shutdown removes every open
 * registration according to its {@link OnShutdown} behavior and ends the thread of its
 * {@link java.lang.ref.Cleaner}.
 */
public class TestResourceCleaner extends TestCase {

	/**
	 * Prefix of the names of the threads of a {@link java.lang.ref.Cleaner}.
	 */
	private static final String CLEANER_THREAD_PREFIX = "Cleaner-";

	private static final long PATIENCE_NANOS = TimeUnit.SECONDS.toNanos(10);

	private static final long POLL_MILLIS = 20;

	@Override
	protected void tearDown() throws Exception {
		// The setup of the suite expects the service to be running when it stops it.
		if (!ResourceCleaner.Module.INSTANCE.isActive()) {
			ModuleUtil.INSTANCE.startUp(ResourceCleaner.Module.INSTANCE);
		}
		super.tearDown();
	}

	/**
	 * The action runs after its object has been collected, and the registration is no longer open.
	 */
	public void testActionRunsAfterCollection() throws InterruptedException {
		int before = service().getOpenRegistrations();
		AtomicInteger runs = new AtomicInteger();

		WeakReference<Object> watched = registerUnreachable(OnShutdown.DISCARD, runs);
		assertEquals("The registration is open while its object lives.", before + 1, service().getOpenRegistrations());

		assertTrue("The action did not run after its object was collected.",
			awaitWithGC(() -> watched.get() == null && runs.get() == 1));
		assertEquals(1, runs.get());
		assertEquals("The registration is no longer open.", before, service().getOpenRegistrations());
	}

	/**
	 * An explicit {@link Cleanable#clean()} runs the action once and removes the registration.
	 */
	public void testExplicitClean() {
		int before = service().getOpenRegistrations();
		AtomicInteger runs = new AtomicInteger();
		Object obj = new Object();

		Cleanable cleanable = ResourceCleaner.register(obj, runs::incrementAndGet);
		assertEquals(before + 1, service().getOpenRegistrations());

		cleanable.clean();
		assertEquals(1, runs.get());
		assertEquals("The registration is no longer open.", before, service().getOpenRegistrations());

		cleanable.clean();
		assertEquals("The action runs at most once.", 1, runs.get());
		assertNotNull(obj);
	}

	/**
	 * After the shutdown, no registration is open: a {@link OnShutdown#DISCARD} action never runs,
	 * also not after its object is collected later, a {@link OnShutdown#RUN} action runs exactly
	 * once.
	 */
	public void testShutdownRemovesOpenRegistrations() throws InterruptedException {
		AtomicInteger discarded = new AtomicInteger();
		AtomicInteger run = new AtomicInteger();
		AtomicInteger defaultDiscarded = new AtomicInteger();
		Object discardObj = new Object();
		Object runObj = new Object();
		Object defaultObj = new Object();
		ResourceCleaner.register(discardObj, OnShutdown.DISCARD, discarded::incrementAndGet);
		ResourceCleaner.register(runObj, OnShutdown.RUN, run::incrementAndGet);
		ResourceCleaner.register(defaultObj, defaultDiscarded::incrementAndGet);
		ResourceCleaner service = service();

		ModuleUtil.INSTANCE.shutDown(ResourceCleaner.Module.INSTANCE);

		assertEquals("No registration is open after the shutdown.", 0, service.getOpenRegistrations());
		assertEquals("A discarded action does not run.", 0, discarded.get());
		assertEquals("A discarded action does not run.", 0, defaultDiscarded.get());
		assertEquals("A run action runs once.", 1, run.get());

		WeakReference<Object> discardRef = new WeakReference<>(discardObj);
		WeakReference<Object> runRef = new WeakReference<>(runObj);
		WeakReference<Object> defaultRef = new WeakReference<>(defaultObj);
		discardObj = null;
		runObj = null;
		defaultObj = null;
		assertTrue("The objects were not collected.",
			awaitWithGC(() -> discardRef.get() == null && runRef.get() == null && defaultRef.get() == null));

		assertEquals("A discarded action does not run after its object was collected.", 0, discarded.get());
		assertEquals("A discarded action does not run after its object was collected.", 0, defaultDiscarded.get());
		assertEquals("A run action does not run again after its object was collected.", 1, run.get());
	}

	/**
	 * Without the running service, a registration is refused.
	 */
	public void testRegisterWithoutService() {
		ModuleUtil.INSTANCE.shutDown(ResourceCleaner.Module.INSTANCE);

		Object obj = new Object();
		try {
			ResourceCleaner.register(obj, () -> fail("Not registered."));
			fail("A registration without the running service was accepted.");
		} catch (IllegalStateException ex) {
			// Expected.
		}
		try {
			ResourceCleaner.register(obj, OnShutdown.RUN, () -> fail("Not registered."));
			fail("A registration without the running service was accepted.");
		} catch (IllegalStateException ex) {
			// Expected.
		}
	}

	/**
	 * The thread of the {@link java.lang.ref.Cleaner} started by the service ends after the
	 * shutdown.
	 */
	public void testShutdownEndsCleanerThread() throws Exception {
		ModuleUtil.INSTANCE.shutDown(ResourceCleaner.Module.INSTANCE);
		Set<String> before = cleanerThreadNames();

		ModuleUtil.INSTANCE.startUp(ResourceCleaner.Module.INSTANCE);
		Object obj = new Object();
		ResourceCleaner.register(obj, OnShutdown.DISCARD, () -> {
			// Never run.
		});
		ResourceCleaner.register(obj, OnShutdown.RUN, () -> {
			// Run at shutdown.
		});
		Set<String> started = cleanerThreadNames();
		started.removeAll(before);
		assertFalse("The service starts the thread of its cleaner.", started.isEmpty());

		ModuleUtil.INSTANCE.shutDown(ResourceCleaner.Module.INSTANCE);

		boolean ended = awaitWithGC(() -> {
			Set<String> live = cleanerThreadNames();
			live.retainAll(started);
			return live.isEmpty();
		});
		Set<String> left = cleanerThreadNames();
		left.retainAll(started);
		assertTrue("The thread of the cleaner is still alive after the shutdown: "
			+ left.stream().sorted().collect(Collectors.joining(", ")), ended);
		assertNotNull(obj);
	}

	/**
	 * Registers an action for an object that is unreachable after this method returns.
	 *
	 * @return A reference to observe the collection of the object.
	 */
	private static WeakReference<Object> registerUnreachable(OnShutdown onShutdown, AtomicInteger runs) {
		Object obj = new Object();
		ResourceCleaner.register(obj, onShutdown, runs::incrementAndGet);
		return new WeakReference<>(obj);
	}

	private static ResourceCleaner service() {
		return ResourceCleaner.Module.INSTANCE.getImplementationInstance();
	}

	private static Set<String> cleanerThreadNames() {
		Set<String> result = new HashSet<>();
		for (Thread thread : Thread.getAllStackTraces().keySet()) {
			if (thread.isAlive() && thread.getName().startsWith(CLEANER_THREAD_PREFIX)) {
				result.add(thread.getName());
			}
		}
		return result;
	}

	/**
	 * Requests garbage collections until the given condition holds, at most for
	 * {@link #PATIENCE_NANOS}.
	 *
	 * @return Whether the condition holds.
	 */
	private static boolean awaitWithGC(BooleanSupplier condition) throws InterruptedException {
		long deadline = System.nanoTime() + PATIENCE_NANOS;
		while (!condition.getAsBoolean()) {
			if (System.nanoTime() - deadline > 0) {
				return false;
			}
			System.gc();
			Thread.sleep(POLL_MILLIS);
		}
		return true;
	}

	/**
	 * Runs the tests with the {@link ResourceCleaner} started.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(new TestSuite(TestResourceCleaner.class), ResourceCleaner.Module.INSTANCE));
	}

}
