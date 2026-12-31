/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.command;

import java.util.List;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.config.LocationImpl;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.view.channel.ChannelVetoException;
import com.top_logic.tool.execution.ExecutableState;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.metrics.OperationMetrics.Running;

/**
 * Tests the {@link CommandMetrics} recorded by a {@link ViewCommandModel}.
 */
@SuppressWarnings("javadoc")
public class TestCommandMetrics extends TestCase {

	private CommandCounts _counts;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_counts = new CommandCounts();
	}

	@Override
	protected void tearDown() throws Exception {
		_counts.close();
		super.tearDown();
	}

	public void testSuccess() {
		model("success", (context, input) -> assertRunning("success")).executeCommand(null);
		assertDone("1, 0, 0");
	}

	/** A command that is executed for a row, and one with parameters are counted once. */
	public void testOtherWaysToRun() {
		ViewCommandModel model = model("other", (context, input) -> assertRunning("other"));
		model.execute("row");
		model.execute("row", Map.of());
		assertDone("2, 0, 0");
	}

	public void testRejected() {
		assertFailure(model("message", (context, input) -> {
			throw new TopLogicException(ResKey.text("The name is missing."));
		}));
		assertDone("0, 1, 0");

		assertFailure(model("unsaved", (context, input) -> {
			throw new ChannelVetoException(List.of(), () -> {
				// Nothing to do.
			});
		}));
		assertDone("0, 2, 0");

		assertFailure(new ViewCommandModel(null, (context, input) -> fail("Must not run."), config("rule"), null,
			input -> ExecutableState.createDisabledState(ResKey.text("Not now."))));
		assertDone("0, 3, 0");
	}

	/** The view is named by its path, without the description of the file it was read from. */
	public void testViewName() {
		assertEquals("a/b.view.xml",
			CommandMetrics.view(LocationImpl.location("Content(/app/WEB-INF/views/a/b.view.xml)", 1, 1)));
		assertEquals("a/b.view.xml", CommandMetrics.view(LocationImpl.location("/WEB-INF/views/a/b.view.xml", 1, 1)));
		assertEquals("test.xml", CommandMetrics.view(LocationImpl.location("/x/test.xml", 1, 1)));
		assertEquals("unknown", CommandMetrics.view(null));
	}

	public void testError() {
		assertFailure(model("error", (context, input) -> {
			assertRunning("error");
			throw new IllegalStateException("Broken.");
		}));
		assertDone("0, 0, 1");
	}

	/** The time until the answer of the user does not count, and the command is not running meanwhile. */
	public void testWaitingForUser() throws Exception {
		Continuation[] waiting = { null };
		boolean[] resumed = { false };
		ViewAction question = new InterruptibleViewAction() {
			@Override
			public void execute(ReactContext context, Object input, Continuation continuation) {
				waiting[0] = continuation;
			}
		};
		model("question", (context, input) -> ViewActionChain.run(context, List.of(question),
			ActionArguments.of("input", input), result -> {
				assertRunning("question");
				resumed[0] = true;
			})).executeCommand(null);

		assertDone("0, 0, 0");
		Thread.sleep(500);
		waiting[0].resume("yes");
		assertTrue(resumed[0]);
		assertDone("1, 0, 0");
		assertTrue("Waiting is counted: " + _counts.seconds(), _counts.seconds() < 0.4);
	}

	/** A failure after the answer of the user is one of the command. */
	public void testFailureAfterWaiting() {
		Continuation[] waiting = { null };
		ViewAction question = new InterruptibleViewAction() {
			@Override
			public void execute(ReactContext context, Object input, Continuation continuation) {
				waiting[0] = continuation;
			}
		};
		model("late", (context, input) -> ViewActionChain.run(context, List.of(question),
			ActionArguments.of("input", input), result -> {
				throw new IllegalStateException("Broken.");
			})).executeCommand(null);
		try {
			waiting[0].resume(null);
		} catch (IllegalStateException ex) {
			// Expected.
		}
		assertDone("0, 0, 1");
	}

	private void assertDone(String expected) {
		assertEquals(expected, _counts.counts());
		assertEquals("Nothing is running any more.", List.of(), CommandMetrics.getRunning());
	}

	private static void assertRunning(String name) {
		List<Running> running = CommandMetrics.getRunning();
		assertEquals(1, running.size());
		assertEquals(name, running.get(0).tags().get(CommandMetrics.COMMAND_TAG));
	}

	private static void assertFailure(ViewCommandModel model) {
		try {
			model.executeCommand(null);
		} catch (RuntimeException ex) {
			return;
		}
		fail("Failure expected.");
	}

	private static ViewCommandModel model(String name, ViewCommand command) {
		return new ViewCommandModel(null, command, config(name), null, ViewExecutabilityRule.ALWAYS_EXECUTABLE);
	}

	private static ViewCommand.Config config(String name) {
		ViewCommand.Config result = TypedConfiguration.newConfigItem(ViewCommand.Config.class);
		result.update(result.descriptor().getProperty(ViewCommand.Config.NAME), name);
		return result;
	}

	public static Test suite() {
		return ModuleTestSetup.setupModule(ServiceTestSetup.createSetup(TestCommandMetrics.class,
			TypeIndex.Module.INSTANCE, ThreadContextManager.Module.INSTANCE, ResourcesModule.Module.INSTANCE));
	}

}
