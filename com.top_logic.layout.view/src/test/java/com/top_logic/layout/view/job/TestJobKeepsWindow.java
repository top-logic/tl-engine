/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.job;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import junit.framework.Test;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.sched.SchedulerService;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.overlay.ReactDialogManagerControl;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.react.window.WindowEntry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.command.DialogScope;
import com.top_logic.layout.view.command.DialogSize;

/**
 * Tests how long a job keeps the window it was started in from being built anew.
 *
 * @see ReactWindowRegistry#holdRebuild(String)
 */
public class TestJobKeepsWindow extends BasicTestCase {

	private static final String WINDOW = "vJob";

	private static final long PATIENCE = 20_000;

	private final CountDownLatch _mayEnd = new CountDownLatch(1);

	private WindowEntry _window;

	private ViewContext _context;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		ReactWindowRegistry registry = new ReactWindowRegistry("test");
		_window = registry.getOrCreateWindow(WINDOW);
		_context =
			new DefaultViewContext(new DefaultReactContext("", WINDOW, registry.getOrCreateQueue(WINDOW), registry));
		_window.requestRebuildKeepingUnsaved();
	}

	@Override
	protected void tearDown() throws Exception {
		_mayEnd.countDown();
		super.tearDown();
	}

	/** The window waits from the start of the job to its end. */
	public void testUntilEnd() throws Exception {
		assertFalse(_window.isRebuildHeld());

		runner(_context, JobRunner.SILENCE_LIMIT).start(this::silent, List.of());
		assertTrue(_window.isWorkRunning());

		_mayEnd.countDown();
		await(() -> !_window.isRebuildHeld());
	}

	/** A failing job no longer keeps the window either. */
	public void testFailure() throws Exception {
		runner(_context, JobRunner.SILENCE_LIMIT).start((job, arguments) -> {
			_mayEnd.await(PATIENCE, TimeUnit.MILLISECONDS);
			throw new IllegalStateException("Failure provoked by the test.");
		}, List.of());
		assertTrue(_window.isWorkRunning());

		_mayEnd.countDown();
		await(() -> !_window.isRebuildHeld());
	}

	/** The result shown in the dialog of the job keeps the window until the dialog is closed. */
	public void testUntilDialogClosed() throws Exception {
		DialogScope dialog = new DialogScope(DialogSize.OF_WINDOW);
		ReactDialogManagerControl dialogs = new ReactDialogManagerControl(_context);
		ReactControl content = new ReactControl(_context, null, "Demo");
		dialog.opened(content, dialogs.openDialog(false, content, result -> {
			// Not observed.
		}));
		runner(_context.withScope(DialogScope.class, dialog), JobRunner.SILENCE_LIMIT)
			.start(this::silent, List.of());

		_mayEnd.countDown();
		await(() -> !_window.isWorkRunning());
		Thread.sleep(100);
		assertTrue("The dialog shows how the job has ended.", _window.isRebuildHeld());

		dialog.handle().close(null);
		assertFalse(_window.isRebuildHeld());
	}

	/** The job gives the window up when its dialog closes, although another action waiting for it fails. */
	public void testDialogClosedWithFailure() throws Exception {
		DialogScope dialog = new DialogScope(DialogSize.OF_WINDOW);
		ReactDialogManagerControl dialogs = new ReactDialogManagerControl(_context);
		ReactControl content = new ReactControl(_context, null, "Demo");
		dialog.opened(content, dialogs.openDialog(false, content, result -> {
			// Not observed.
		}));
		dialog.whenClosed(() -> {
			throw new IllegalStateException("Failure provoked by the test.");
		});
		runner(_context.withScope(DialogScope.class, dialog), JobRunner.SILENCE_LIMIT)
			.start(this::silent, List.of());
		_mayEnd.countDown();
		await(() -> !_window.isWorkRunning());
		Thread.sleep(100);

		try {
			dialog.handle().close(null);
			fail("The failure is reported.");
		} catch (IllegalStateException ex) {
			assertEquals("Failure provoked by the test.", ex.getMessage());
		}

		assertTrue(dialog.isClosed());
		assertFalse(_window.isRebuildHeld());
	}

	/** A job that never ends and says nothing gives the window up. */
	public void testSilentJobGivesWindowUp() throws Exception {
		runner(_context, 200).start(this::silent, List.of());
		assertTrue(_window.isWorkRunning());

		await(() -> !_window.isRebuildHeld());
		assertEquals("The job is still running.", 1, _mayEnd.getCount());
	}

	/** A job that reports keeps the window beyond the limit. */
	public void testReportingJobKeepsWindow() throws Exception {
		long limit = 1000;
		runner(_context, limit).start((job, arguments) -> {
			while (!_mayEnd.await(20, TimeUnit.MILLISECONDS)) {
				job.message(ResKey.text("working"));
			}
			return null;
		}, List.of());

		Thread.sleep(2 * limit + limit / 2);
		assertTrue(_window.isWorkRunning());

		_mayEnd.countDown();
		await(() -> !_window.isRebuildHeld());
	}

	/** Works without a report, for longer than a test waits for the window. */
	private Object silent(JobMonitor job, List<Object> arguments) throws InterruptedException {
		_mayEnd.await(3 * PATIENCE, TimeUnit.MILLISECONDS);
		return null;
	}

	private static JobRunner runner(ViewContext context, long silenceLimit) {
		return new JobRunner(context, new DefaultViewChannel("job"), List.of(), false, 0, null, silenceLimit);
	}

	private static void await(BooleanSupplier condition) throws InterruptedException {
		long deadline = System.currentTimeMillis() + PATIENCE;
		while (!condition.getAsBoolean()) {
			assertTrue("Not reached in time.", System.currentTimeMillis() < deadline);
			Thread.sleep(10);
		}
	}

	/** The suite of tests to execute, with a sub-session and the service running the jobs. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(TestJobKeepsWindow.class, SchedulerService.Module.INSTANCE));
	}

}
