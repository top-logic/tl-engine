/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.monitor;

import static java.util.Arrays.*;

import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import junit.framework.Test;

import test.com.top_logic.basic.LogListeningTestCase;
import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.NamedPolymorphicConfiguration;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.reflect.TypeIndex;

/**
 * Test case for {@link ApplicationMonitor}.
 */
@SuppressWarnings("javadoc")
public class TestApplicationMonitor extends LogListeningTestCase {

	private static final String CONFIGURED = "configured";

	private static final String FIRST = "first";

	private static final String SECOND = "second";

	private static final String THIRD = "third";

	private static final String FOURTH = "fourth";

	/**
	 * Time in seconds after which an operation that must not block is considered as blocked.
	 */
	private static final long TIMEOUT_SECONDS = 30;

	/**
	 * A monitor that removes another monitor and registers a further one while it is asked for its
	 * state does not break the running check: the check asks the monitors that were registered when
	 * it started, the next check asks the changed set.
	 */
	public void testRegistrationDuringCheck() throws ConfigurationException {
		ApplicationMonitor monitor = newMonitor();
		monitor.registerMonitor(FIRST, new TestingMonitor(FIRST, () -> {
			assertTrue(monitor.unregisterMonitor(SECOND));
			assertTrue(monitor.registerMonitor(FOURTH, new TestingMonitor(FOURTH)));
		}));
		monitor.registerMonitor(SECOND, new TestingMonitor(SECOND));
		monitor.registerMonitor(THIRD, new TestingMonitor(THIRD));

		assertEquals(asList(FIRST, SECOND, THIRD), messages(monitor.checkApplication()));

		assertNull(monitor.getMonitor(SECOND));
		assertNotNull(monitor.getMonitor(FOURTH));

		monitor.registerMonitor(FIRST, new TestingMonitor(FIRST));
		assertEquals(asList(FIRST, THIRD, FOURTH), messages(monitor.checkApplication()));
	}

	/**
	 * While a check is waiting in a monitor, another thread can register, remove and look up
	 * monitors. The running check reports the monitors that were registered when it started.
	 */
	public void testRegistrationFromOtherThreadDuringCheck() throws Exception {
		CountDownLatch checkRunning = new CountDownLatch(1);
		CountDownLatch continueCheck = new CountDownLatch(1);

		ApplicationMonitor monitor = newMonitor();
		monitor.registerMonitor(FIRST, new TestingMonitor(FIRST, () -> {
			checkRunning.countDown();
			try {
				if (!continueCheck.await(2 * TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
					throw new IllegalStateException("The check was not released.");
				}
			} catch (InterruptedException ex) {
				throw new IllegalStateException(ex);
			}
		}));
		monitor.registerMonitor(SECOND, new TestingMonitor(SECOND));
		monitor.registerMonitor(THIRD, new TestingMonitor(THIRD));

		ExecutorService executor = Executors.newFixedThreadPool(2);
		try {
			Future<MonitorResult> check = executor.submit(monitor::checkApplication);
			assertTrue("The check did not reach the waiting monitor.",
				checkRunning.await(TIMEOUT_SECONDS, TimeUnit.SECONDS));

			Callable<Void> registryAccess = () -> {
				assertTrue(monitor.unregisterMonitor(SECOND));
				assertTrue(monitor.registerMonitor(FOURTH, new TestingMonitor(FOURTH)));
				assertNull(monitor.getMonitor(SECOND));
				assertNotNull(monitor.getMonitor(FOURTH));
				assertNotNull(monitor.toString());
				return null;
			};
			// Fails with a timeout, if the running check blocks the access to the monitors.
			executor.submit(registryAccess).get(TIMEOUT_SECONDS, TimeUnit.SECONDS);

			assertFalse("The check must still wait in its monitor.", check.isDone());
			continueCheck.countDown();

			assertEquals(asList(FIRST, SECOND, THIRD), messages(check.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)));
			assertEquals(asList(FIRST, THIRD, FOURTH), messages(monitor.checkApplication()));
		} finally {
			continueCheck.countDown();
			executor.shutdownNow();
			assertTrue(executor.awaitTermination(TIMEOUT_SECONDS, TimeUnit.SECONDS));
		}
	}

	/**
	 * The messages of a result are in the order of the configuration followed by the order of the
	 * registration.
	 */
	public void testOrder() throws ConfigurationException {
		ApplicationMonitor.Config config = TypedConfiguration.newConfigItem(ApplicationMonitor.Config.class);
		@SuppressWarnings("unchecked")
		NamedPolymorphicConfiguration<ConfiguredTestingMonitor> component =
			TypedConfiguration.newConfigItem(NamedPolymorphicConfiguration.class);
		component.setName(CONFIGURED);
		component.setImplementationClass(ConfiguredTestingMonitor.class);
		config.getComponents().put(CONFIGURED, component);

		ApplicationMonitor monitor = newMonitor(config);
		// Keys that neither sort nor hash in the order of their registration.
		assertTrue(monitor.registerMonitor(THIRD, new TestingMonitor(THIRD)));
		assertTrue(monitor.registerMonitor(FIRST, new TestingMonitor(FIRST)));
		assertTrue(monitor.registerMonitor(SECOND, new TestingMonitor(SECOND)));
		assertTrue(monitor.registerMonitor(FOURTH, new TestingMonitor(FOURTH)));

		assertEquals(asList(CONFIGURED, THIRD, FIRST, SECOND, FOURTH), messages(monitor.checkApplication()));

		assertTrue(monitor.unregisterMonitor(FIRST));
		assertFalse(monitor.unregisterMonitor(FIRST));
		assertEquals(asList(CONFIGURED, THIRD, SECOND, FOURTH), messages(monitor.checkApplication()));

		assertTrue(monitor.registerMonitor(FIRST, new TestingMonitor(FIRST)));
		assertEquals(asList(CONFIGURED, THIRD, SECOND, FOURTH, FIRST), messages(monitor.checkApplication()));
	}

	/**
	 * Each check has a result of its own, which only contains the messages of that check.
	 */
	public void testResultPerCheck() throws ConfigurationException {
		ApplicationMonitor monitor = newMonitor();
		monitor.registerMonitor(FIRST, new TestingMonitor(FIRST));
		monitor.registerMonitor(SECOND, new TestingMonitor(SECOND));

		MonitorResult firstResult = monitor.checkApplication();
		MonitorResult secondResult = monitor.checkApplication();

		assertNotSame(firstResult, secondResult);
		assertNotSame(firstResult.getMessages(), secondResult.getMessages());
		assertEquals(asList(FIRST, SECOND), messages(firstResult));
		assertEquals(asList(FIRST, SECOND), messages(secondResult));
	}

	/**
	 * A failing monitor only affects its own check: the result of the following check is neither
	 * marked as failed nor does it contain the fatal message of the check before.
	 */
	public void testResultStateNotInherited() throws ConfigurationException {
		ApplicationMonitor monitor = newMonitor();
		monitor.registerMonitor(FIRST, new TestingMonitor(FIRST) {
			@Override
			public void checkState(MonitorResult result) {
				result.addMessage(new MonitorMessage(MonitorMessage.Status.FATAL, getName(), this));
			}
		});

		MonitorResult failed = monitor.checkApplication();
		assertFalse(failed.isOK());
		assertFalse(failed.isAlive());

		monitor.registerMonitor(FIRST, new TestingMonitor(FIRST));
		MonitorResult healthy = monitor.checkApplication();
		assertTrue(healthy.isOK());
		assertTrue(healthy.isAlive());
		assertEquals(asList(FIRST), messages(healthy));
	}

	/**
	 * A monitor that fails with an exception is logged and does not stop the check of the monitors
	 * after it.
	 */
	public void testFailingMonitor() throws ConfigurationException {
		ApplicationMonitor monitor = newMonitor();
		monitor.registerMonitor(FIRST, new TestingMonitor(FIRST));
		monitor.registerMonitor(SECOND, new TestingMonitor(SECOND, () -> {
			throw new IllegalStateException("Expected failure of a monitor.");
		}));
		monitor.registerMonitor(THIRD, new TestingMonitor(THIRD));

		MonitorResult result = monitor.checkApplication();

		assertEquals(asList(FIRST, THIRD), messages(result));
		assertAnErrorWasLogged("The failure of a monitor must be logged.");
	}

	private static ApplicationMonitor newMonitor() throws ConfigurationException {
		return newMonitor(TypedConfiguration.newConfigItem(ApplicationMonitor.Config.class));
	}

	private static ApplicationMonitor newMonitor(ApplicationMonitor.Config config) throws ConfigurationException {
		return new ApplicationMonitor(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config);
	}

	private static List<String> messages(MonitorResult result) {
		return result.getMessages().stream().map(MonitorMessage::getMessage).collect(Collectors.toList());
	}

	/**
	 * {@link MonitorComponent} that runs an action when it is asked for its state and then reports
	 * its name as message.
	 */
	public static class TestingMonitor implements MonitorComponent {

		private final String _name;

		private final Runnable _action;

		public TestingMonitor(String name) {
			this(name, () -> {
				// No action.
			});
		}

		public TestingMonitor(String name, Runnable action) {
			_name = name;
			_action = action;
		}

		@Override
		public String getName() {
			return _name;
		}

		@Override
		public String getDescription() {
			return _name;
		}

		@Override
		public void checkState(MonitorResult result) {
			_action.run();
			result.addMessage(new MonitorMessage(MonitorMessage.Status.INFO, _name, this));
		}

	}

	/**
	 * {@link TestingMonitor} that is created from the configuration of the {@link ApplicationMonitor}.
	 */
	public static class ConfiguredTestingMonitor extends TestingMonitor {

		/**
		 * Creates a {@link ConfiguredTestingMonitor} from configuration.
		 */
		public ConfiguredTestingMonitor(InstantiationContext context,
				NamedPolymorphicConfiguration<ConfiguredTestingMonitor> config) {
			super(config.getName());
		}

	}

	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestApplicationMonitor.class, TypeIndex.Module.INSTANCE));
	}

}
