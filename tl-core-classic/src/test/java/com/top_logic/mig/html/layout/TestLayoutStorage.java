/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.mig.html.layout;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import junit.framework.Test;

import test.com.top_logic.basic.AssertNoErrorLogListener;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.layout.WebappFileManagerTestSetup;

import com.top_logic.basic.Logger.LogEntry;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.module.ModuleUtil;
import com.top_logic.basic.module.RestartException;
import com.top_logic.basic.tools.CollectingLogListener;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.gui.MultiThemeFactory;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.gui.config.ThemeConfig;
import com.top_logic.gui.config.ThemeState;
import com.top_logic.mig.html.layout.LayoutStorage.LoadingHook;

/**
 * Tests how {@link LayoutStorage#awaitEverythingLoaded()} ends for the starts and stops of the
 * {@link LayoutStorage}.
 *
 * <p>
 * Every waiting caller runs in a {@link Waiter} thread with a deadline, so that a defect fails the
 * test instead of letting it hang.
 * </p>
 */
public class TestLayoutStorage extends BasicTestCase {

	/**
	 * Seconds to wait for an expected event before the test fails.
	 */
	private static final long DEADLINE_SECONDS = 60;

	/**
	 * Number of restarts in {@link #testAwaitAfterRestart()}.
	 */
	private static final int RESTART_COUNT = 10;

	/**
	 * ID of the theme that is not the default theme.
	 */
	private static final String BACKGROUND_THEME = "background";

	private ControlledHook _hook;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_hook = new ControlledHook();
		LayoutStorage.setLoadingHook(_hook);
	}

	@Override
	protected void tearDown() throws Exception {
		LayoutStorage.setLoadingHook(LoadingHook.NONE);
		_hook.releaseAll();
		if (!LayoutStorage.Module.INSTANCE.isActive()) {
			ModuleUtil.INSTANCE.startUp(LayoutStorage.Module.INSTANCE);
		}
		themes().removeTheme(BACKGROUND_THEME);
		_hook = null;
		super.tearDown();
	}

	/**
	 * (a) After each restart, waiting for the layouts of all themes ends within the deadline,
	 * although the background loading is scheduled without delay and regularly starts before the
	 * start of the service has completed.
	 */
	public void testAwaitAfterRestart() throws Exception {
		for (int n = 0; n < RESTART_COUNT; n++) {
			restart();
			Waiter waiter = Waiter.start(storage());
			waiter.assertReturns();
			_hook.awaitRunEnded();
		}
	}

	/**
	 * (b) Loading without the background ({@link LoadingHook#loadInBackground()} denied) reports
	 * that everything is loaded, too.
	 */
	public void testAwaitWithoutBackgroundLoading() throws Exception {
		_hook._background = false;
		restart();

		Waiter waiter = Waiter.start(storage());
		waiter.assertReturns();
		assertEquals("No background run expected.", 0, _hook._runsEnded.size());
		assertTrue("No background run expected.", _hook._halted.isEmpty());
	}

	/**
	 * (c) A caller waiting while its service is stopped gets an error, and so does a caller of a
	 * stopped service.
	 */
	public void testStopFailsWaiter() throws Exception {
		_hook._halt = true;
		restart();
		CountDownLatch run = _hook.awaitHalted();

		LayoutStorage storage = storage();
		Waiter waiter = Waiter.start(storage);
		waiter.awaitWaiting();

		ModuleUtil.INSTANCE.shutDown(LayoutStorage.Module.INSTANCE);
		waiter.assertFails(IllegalStateException.class);

		run.countDown();
		_hook.awaitRunEnded();

		Waiter late = Waiter.start(storage);
		late.assertFails(IllegalStateException.class);
	}

	/**
	 * (d) After a quick stop and restart, only the run of the new start reports that everything is
	 * loaded. The run of the old start is halted before its report until the new start is
	 * complete.
	 */
	public void testOldRunDoesNotReportForNewStart() throws Exception {
		_hook._halt = true;
		restart();
		CountDownLatch oldRun = _hook.awaitHalted();
		LayoutStorage oldStorage = storage();

		restart();
		CountDownLatch newRun = _hook.awaitHalted();
		LayoutStorage newStorage = storage();
		assertNotSame(oldStorage, newStorage);

		Waiter waiter = Waiter.start(newStorage);
		waiter.awaitWaiting();

		oldRun.countDown();
		_hook.awaitRunEnded();
		assertTrue("The old run must not take another step.", _hook._halted.isEmpty());
		assertTrue("The end of the old run must not end the waiting for the new start.", waiter.isAlive());

		newRun.countDown();
		waiter.assertReturns();
		_hook.awaitRunEnded();
	}

	/**
	 * (e) A failure while loading in the background is logged, ends the run and wakes up the waiting
	 * callers.
	 */
	public void testFailureWakesWaiters() throws Exception {
		_hook._halt = true;
		restart();
		CountDownLatch run = _hook.awaitHalted();

		Waiter waiter = Waiter.start(storage());
		waiter.awaitWaiting();

		RuntimeException failure = new RuntimeException("Failure expected by test.");
		CollectingLogListener log = new CollectingLogListener(AssertNoErrorLogListener.ERROR_AND_ABOVE, true);
		try {
			_hook._failure = failure;
			run.countDown();

			waiter.assertReturns();
			_hook.awaitRunEnded();

			List<LogEntry> errors = log.getLogEntries();
			assertEquals(1, errors.size());
			assertSame(failure, errors.get(0).getException().get());
		} finally {
			log.deactivate();
		}
	}

	/**
	 * (f) A stop of the service while the background loads a layout waits for that layout. The
	 * services that the loading needs, such as the {@link ResourcesModule} with the texts for the
	 * literals in template arguments, are active until then, so that the loading does not fail.
	 */
	public void testStopAwaitsLoading() throws Exception {
		addTheme();
		_hook._haltLayout = true;
		restart();
		CountDownLatch layout = _hook.awaitHalted();
		_hook._haltLayout = false;
		LayoutStorage oldStorage = storage();

		AssertNoErrorLogListener log = new AssertNoErrorLogListener(false);
		try {
			FutureTask<Void> stop = new FutureTask<>(() -> {
				ModuleUtil.INSTANCE.restart(ResourcesModule.Module.INSTANCE);
				return null;
			});
			Thread stopper = new Thread(stop, "ResourcesModule stopper");
			stopper.setDaemon(true);
			stopper.start();

			awaitStopping(stopper);
			assertFalse("The stop must wait for the layout being loaded.", stop.isDone());
			assertTrue("The texts are needed for loading.", ResourcesModule.Module.INSTANCE.isActive());

			layout.countDown();
			_hook.awaitRunEnded();
			stop.get(DEADLINE_SECONDS, TimeUnit.SECONDS);
			assertNotSame(oldStorage, storage());

			log.assertNoErrorLogged("Stop while loading layouts.");
		} finally {
			log.deactivate();
		}
	}

	/** Waits until the given thread waits for the end of loading in the stop of the service. */
	private static void awaitStopping(Thread stopper) {
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(DEADLINE_SECONDS);
		while (!isStopping(stopper)) {
			assertTrue("The stop ended without waiting for the loading.", stopper.isAlive());
			assertTrue("No stop within " + DEADLINE_SECONDS + "s.", System.nanoTime() < deadline);
			Thread.yield();
		}
	}

	private static boolean isStopping(Thread stopper) {
		return stopper.getState() == Thread.State.TIMED_WAITING && Arrays.stream(stopper.getStackTrace())
			.anyMatch(frame -> frame.getClassName().equals(LayoutStorage.class.getName()));
	}

	/** Adds a theme whose layouts are loaded in the background. */
	private static void addTheme() throws Exception {
		MultiThemeFactory themes = themes();
		ThemeConfig theme = TypedConfiguration.newConfigItem(ThemeConfig.class);
		theme.setId(BACKGROUND_THEME);
		theme.setExtends(List.of(themes.getDefaultTheme().getThemeID()));
		theme.setState(ThemeState.ENABLED);
		themes.putThemeConfig(BACKGROUND_THEME, theme);
	}

	private static MultiThemeFactory themes() {
		return (MultiThemeFactory) ThemeFactory.getInstance();
	}

	private static void restart() throws RestartException {
		ModuleUtil.INSTANCE.restart(LayoutStorage.Module.INSTANCE);
	}

	private static LayoutStorage storage() {
		return LayoutStorage.Module.INSTANCE.getImplementationInstance();
	}

	/**
	 * {@link LoadingHook} that halts and fails background runs on request of the test.
	 */
	private static final class ControlledHook implements LoadingHook {

		volatile boolean _background = true;

		/** Whether to halt before each step. */
		volatile boolean _halt;

		/** Whether to halt before each layout. */
		volatile boolean _haltLayout;

		volatile RuntimeException _failure;

		/** The release latches of the steps and layouts halted so far. */
		final BlockingQueue<CountDownLatch> _halted = new LinkedBlockingQueue<>();

		/** One entry for each ended background run. */
		final BlockingQueue<Boolean> _runsEnded = new LinkedBlockingQueue<>();

		@Override
		public boolean loadInBackground() {
			return _background;
		}

		@Override
		public void beforeStep() {
			if (_halt) {
				halt();
			}
			RuntimeException failure = _failure;
			if (failure != null) {
				throw failure;
			}
		}

		@Override
		public void beforeLayout(String layoutName) {
			if (_haltLayout) {
				halt();
			}
		}

		private void halt() {
			CountDownLatch release = new CountDownLatch(1);
			_halted.add(release);
			try {
				if (!release.await(DEADLINE_SECONDS, TimeUnit.SECONDS)) {
					throw new IllegalStateException("Halted run not released by the test.");
				}
			} catch (InterruptedException ex) {
				Thread.currentThread().interrupt();
				throw new IllegalStateException("Interrupted while halted.", ex);
			}
		}

		@Override
		public void afterRun() {
			_runsEnded.add(Boolean.TRUE);
		}

		/**
		 * Waits until a background run halts and returns the latch that releases it.
		 */
		CountDownLatch awaitHalted() throws InterruptedException {
			CountDownLatch result = _halted.poll(DEADLINE_SECONDS, TimeUnit.SECONDS);
			assertNotNull("No background run halted within " + DEADLINE_SECONDS + "s.", result);
			return result;
		}

		/**
		 * Waits until a background run has ended.
		 */
		void awaitRunEnded() throws InterruptedException {
			assertTrue("No background run ended within " + DEADLINE_SECONDS + "s.",
				_runsEnded.poll(DEADLINE_SECONDS, TimeUnit.SECONDS) != null);
		}

		/**
		 * Releases all halted runs.
		 */
		void releaseAll() {
			_halt = false;
			_haltLayout = false;
			CountDownLatch release;
			while ((release = _halted.poll()) != null) {
				release.countDown();
			}
		}
	}

	/**
	 * Thread calling {@link LayoutStorage#awaitEverythingLoaded()}.
	 */
	private static final class Waiter extends Thread {

		private final LayoutStorage _storage;

		private volatile boolean _returned;

		private volatile Throwable _failure;

		private Waiter(LayoutStorage storage) {
			super("LayoutStorage waiter");
			setDaemon(true);
			_storage = storage;
		}

		static Waiter start(LayoutStorage storage) {
			Waiter result = new Waiter(storage);
			result.start();
			return result;
		}

		@Override
		public void run() {
			try {
				_storage.awaitEverythingLoaded();
				_returned = true;
			} catch (Throwable ex) {
				_failure = ex;
			}
		}

		/**
		 * Waits until this thread waits inside {@link LayoutStorage#awaitEverythingLoaded()}.
		 */
		void awaitWaiting() {
			long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(DEADLINE_SECONDS);
			while (getState() != State.WAITING) {
				assertTrue("Waiter ended unexpectedly: " + _failure, isAlive());
				assertTrue("Waiter did not start waiting within " + DEADLINE_SECONDS + "s.",
					System.nanoTime() < deadline);
				Thread.yield();
			}
		}

		void assertReturns() throws InterruptedException {
			awaitEnd();
			if (_failure != null) {
				throw new AssertionError("Waiting failed.", _failure);
			}
			assertTrue(_returned);
		}

		void assertFails(Class<? extends Throwable> expected) throws InterruptedException {
			awaitEnd();
			assertFalse("Waiting must fail.", _returned);
			assertInstanceof(_failure, expected);
		}

		private void awaitEnd() throws InterruptedException {
			join(TimeUnit.SECONDS.toMillis(DEADLINE_SECONDS));
			assertFalse("Waiting did not end within " + DEADLINE_SECONDS + "s.", isAlive());
		}
	}

	/**
	 * The suite of all tests in {@link TestLayoutStorage}.
	 */
	public static Test suite() {
		Test test = ServiceTestSetup.createSetup(TestLayoutStorage.class, LayoutStorage.Module.INSTANCE);
		return WebappFileManagerTestSetup.setup(KBSetup.getSingleKBTest(test));
	}

}
