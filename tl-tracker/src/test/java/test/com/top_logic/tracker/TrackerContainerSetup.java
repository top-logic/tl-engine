/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.tracker;

import java.util.function.Supplier;

import org.junit.Assume;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.GenericContainer;

import junit.extensions.TestSetup;
import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.tracker.TrackerService;

/**
 * {@link TestSetup} running the server of an issue tracker in a Docker container while the tests of a
 * class run. Without Docker, the tests are skipped.
 */
public final class TrackerContainerSetup extends TestSetup {

	private final Supplier<? extends GenericContainer<?>> _factory;

	private GenericContainer<?> _container;

	private TrackerContainerSetup(Test test, Supplier<? extends GenericContainer<?>> factory) {
		super(test);
		_factory = factory;
	}

	/**
	 * The tests of the given class with a container and the {@link TrackerService}.
	 *
	 * @param tests
	 *        The test class.
	 * @param factory
	 *        Creates and starts the container.
	 */
	public static Test suite(Class<? extends TestCase> tests, Supplier<? extends GenericContainer<?>> factory) {
		if (!DockerClientFactory.instance().isDockerAvailable()) {
			TestSuite skipped = new TestSuite(tests.getName());
			skipped.addTest(new TestCase(tests.getSimpleName()) {
				@Override
				protected void runTest() {
					Assume.assumeTrue("Docker is not available.", false);
				}
			});
			return skipped;
		}
		return ModuleTestSetup.setupModule(ServiceTestSetup.createSetup(
			new TrackerContainerSetup(new TestSuite(tests), factory), TrackerService.Module.INSTANCE));
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_container = _factory.get();
	}

	@Override
	protected void tearDown() throws Exception {
		if (_container != null) {
			_container.stop();
			_container = null;
		}
		super.tearDown();
	}

}
