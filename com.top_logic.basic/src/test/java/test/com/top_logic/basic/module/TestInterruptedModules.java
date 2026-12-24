/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.basic.module;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ExpectedFailure;

import com.top_logic.basic.module.BasicRuntimeModule;
import com.top_logic.basic.module.ManagedClass;
import com.top_logic.basic.module.ModuleException;
import com.top_logic.basic.module.ModuleUtil;
import com.top_logic.basic.module.RestartException;

/**
 * Test of starting the modules again that a failed {@link ModuleUtil#restart(BasicRuntimeModule)
 * restart} left stopped.
 *
 * <p>
 * Dependencies of the modules:
 * </p>
 *
 * <pre>
 * LeftTop   -&gt; Left -&gt; Base
 * Right     ---------&gt; Base
 * Extension  extends   Base
 * OtherTop  ---------&gt; Other
 * </pre>
 *
 * @see ModuleUtil#startUpWithInterruptedDependents(BasicRuntimeModule)
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
@SuppressWarnings("javadoc")
public class TestInterruptedModules extends AbstractModuleTest {

	/** Service without functionality. */
	public static class Service extends ManagedClass {
		// No functionality.
	}

	/** Module of a {@link Service} whose startup can be made to fail. */
	public static abstract class ServiceModule extends BasicRuntimeModule<Service> {

		/** Thrown when starting the module, <code>null</code> for a successful start. */
		Exception _failure;

		private final Collection<? extends Class<? extends BasicRuntimeModule<?>>> _dependencies;

		@SafeVarargs
		ServiceModule(Class<? extends BasicRuntimeModule<?>>... dependencies) {
			_dependencies = Arrays.asList(dependencies);
		}

		@Override
		public Collection<? extends Class<? extends BasicRuntimeModule<?>>> getDependencies() {
			return _dependencies;
		}

		@Override
		public Class<Service> getImplementation() {
			return Service.class;
		}

		@Override
		protected Service newImplementationInstance() throws ModuleException {
			if (_failure instanceof RuntimeException problem) {
				throw problem;
			}
			if (_failure != null) {
				throw (ModuleException) _failure;
			}
			return new Service();
		}

		/** Lets the startup fail with a {@link ModuleException}. */
		ModuleException fail() {
			ModuleException result = new ModuleException("Test failure of " + getClass().getSimpleName(), Service.class);
			_failure = result;
			return result;
		}
	}

	public static final class Base extends ServiceModule {
		public static final Base INSTANCE = new Base();
	}

	public static final class Left extends ServiceModule {
		public static final Left INSTANCE = new Left();

		private Left() {
			super(Base.class);
		}
	}

	public static final class LeftTop extends ServiceModule {
		public static final LeftTop INSTANCE = new LeftTop();

		private LeftTop() {
			super(Left.class);
		}
	}

	public static final class Right extends ServiceModule {
		public static final Right INSTANCE = new Right();

		private Right() {
			super(Base.class);
		}
	}

	public static final class Extension extends ServiceModule {
		public static final Extension INSTANCE = new Extension();

		@Override
		public Class<? extends BasicRuntimeModule<?>> getExtendedService() {
			return Base.class;
		}
	}

	public static final class Other extends ServiceModule {
		public static final Other INSTANCE = new Other();
	}

	public static final class OtherTop extends ServiceModule {
		public static final OtherTop INSTANCE = new OtherTop();

		private OtherTop() {
			super(Other.class);
		}
	}

	private static final List<ServiceModule> ALL = List.of(Base.INSTANCE, Left.INSTANCE, LeftTop.INSTANCE,
		Right.INSTANCE, Extension.INSTANCE, Other.INSTANCE, OtherTop.INSTANCE);

	@Override
	protected void tearDown() throws Exception {
		for (ServiceModule module : ALL) {
			module._failure = null;
		}
		super.tearDown();
	}

	/**
	 * All dependents stopped by a failed restart are started, the ones not running before are not.
	 */
	public void testStartInterruptedDependents() throws ModuleException {
		start(LeftTop.INSTANCE, Extension.INSTANCE);
		failRestart(Base.INSTANCE);
		assertActive();

		moduleUtil.startUpWithInterruptedDependents(Base.INSTANCE);
		assertActive(Base.INSTANCE, Left.INSTANCE, LeftTop.INSTANCE, Extension.INSTANCE);
	}

	/**
	 * Starting a module in the middle of the dependency chain starts only what depends on it.
	 */
	public void testStartIntermediate() throws ModuleException {
		start(LeftTop.INSTANCE, Right.INSTANCE);
		failRestart(Base.INSTANCE);

		moduleUtil.startUpWithInterruptedDependents(Left.INSTANCE);
		assertActive(Base.INSTANCE, Left.INSTANCE, LeftTop.INSTANCE);

		moduleUtil.startUpWithInterruptedDependents(Base.INSTANCE);
		assertActive(Base.INSTANCE, Left.INSTANCE, LeftTop.INSTANCE, Right.INSTANCE);
	}

	/**
	 * {@link ModuleUtil#startUp(BasicRuntimeModule)} does not start dependents, but keeps them
	 * remembered.
	 */
	public void testPlainStartUp() throws ModuleException {
		start(LeftTop.INSTANCE);
		failRestart(Base.INSTANCE);

		moduleUtil.startUp(Base.INSTANCE);
		assertActive(Base.INSTANCE);

		moduleUtil.startUpWithInterruptedDependents(Base.INSTANCE);
		assertActive(Base.INSTANCE, Left.INSTANCE, LeftTop.INSTANCE);
	}

	/**
	 * Dependents stopped by an explicit shutdown stay stopped.
	 */
	public void testShutDown() throws ModuleException {
		start(LeftTop.INSTANCE);
		moduleUtil.shutDown(Base.INSTANCE);

		moduleUtil.startUpWithInterruptedDependents(Base.INSTANCE);
		assertActive(Base.INSTANCE);
	}

	/**
	 * An explicit shutdown after a failed restart forgets the dependents, whether the module is
	 * running or not.
	 */
	public void testShutDownAfterFailedRestart() throws ModuleException {
		start(LeftTop.INSTANCE, Right.INSTANCE);
		failRestart(Base.INSTANCE);
		moduleUtil.shutDown(Left.INSTANCE);

		moduleUtil.startUpWithInterruptedDependents(Base.INSTANCE);
		assertActive(Base.INSTANCE, Right.INSTANCE);

		failRestart(Base.INSTANCE);
		moduleUtil.startUp(Base.INSTANCE);
		moduleUtil.shutDown(Base.INSTANCE);

		moduleUtil.startUpWithInterruptedDependents(Base.INSTANCE);
		assertActive(Base.INSTANCE);
	}

	/**
	 * A restart neither starts an interrupted dependent, nor fails because of it, nor forgets it.
	 */
	public void testRestartKeepsInterruptedDependent() throws ModuleException {
		start(LeftTop.INSTANCE);
		LeftTop.INSTANCE.fail();
		assertRestartFails(Base.INSTANCE);
		assertActive(Base.INSTANCE, Left.INSTANCE);

		moduleUtil.restart(Base.INSTANCE);
		assertActive(Base.INSTANCE, Left.INSTANCE);

		LeftTop.INSTANCE._failure = null;
		moduleUtil.restart(Base.INSTANCE);
		assertActive(Base.INSTANCE, Left.INSTANCE);

		moduleUtil.startUpWithInterruptedDependents(Base.INSTANCE);
		assertActive(Base.INSTANCE, Left.INSTANCE, LeftTop.INSTANCE);
	}

	/**
	 * A second failed restart adds its modules to the ones that are already remembered.
	 */
	public void testRepeatedFailedRestart() throws ModuleException {
		start(LeftTop.INSTANCE, Right.INSTANCE);
		LeftTop.INSTANCE.fail();
		assertRestartFails(Left.INSTANCE);
		assertActive(Base.INSTANCE, Left.INSTANCE, Right.INSTANCE);

		LeftTop.INSTANCE._failure = null;
		failRestart(Base.INSTANCE);
		assertActive();

		moduleUtil.startUpWithInterruptedDependents(Base.INSTANCE);
		assertActive(Base.INSTANCE, Left.INSTANCE, LeftTop.INSTANCE, Right.INSTANCE);
	}

	/**
	 * If the restarted module itself fails, its dependents are remembered.
	 */
	public void testModuleFails() throws ModuleException {
		start(LeftTop.INSTANCE);
		ModuleException failure = Base.INSTANCE.fail();
		assertRestartFails(Base.INSTANCE);

		try {
			moduleUtil.startUpWithInterruptedDependents(Base.INSTANCE);
			fail("Start must fail.");
		} catch (ModuleException ex) {
			assertSame(failure, ex);
			assertEquals(0, ex.getSuppressed().length);
		}
		assertActive();

		Base.INSTANCE._failure = null;
		moduleUtil.startUpWithInterruptedDependents(Base.INSTANCE);
		assertActive(Base.INSTANCE, Left.INSTANCE, LeftTop.INSTANCE);
	}

	/**
	 * Interrupted modules that do not depend on the started or restarted module are left alone.
	 */
	public void testUnrelated() throws ModuleException {
		start(Right.INSTANCE, OtherTop.INSTANCE);
		failRestart(Base.INSTANCE);
		failRestart(Other.INSTANCE);

		moduleUtil.startUpWithInterruptedDependents(Base.INSTANCE);
		assertActive(Base.INSTANCE, Right.INSTANCE);

		moduleUtil.restart(Base.INSTANCE);
		assertActive(Base.INSTANCE, Right.INSTANCE);

		moduleUtil.startUpWithInterruptedDependents(Other.INSTANCE);
		assertActive(Base.INSTANCE, Right.INSTANCE, Other.INSTANCE, OtherTop.INSTANCE);
	}

	/**
	 * Failing dependents do not prevent starting the others, are all reported, and stay remembered.
	 */
	public void testFailingDependents() throws ModuleException {
		start(LeftTop.INSTANCE, Right.INSTANCE, Extension.INSTANCE);
		failRestart(Base.INSTANCE);
		// Without the extension, which is started together with the extended service.
		moduleUtil.startUp(Base.INSTANCE);

		ModuleException moduleFailure = Left.INSTANCE.fail();
		RuntimeException unexpectedFailure = new ExpectedFailure("Test failure.");
		Right.INSTANCE._failure = unexpectedFailure;
		try {
			moduleUtil.startUpWithInterruptedDependents(Base.INSTANCE);
			fail("Start must fail.");
		} catch (ModuleException ex) {
			assertEquals(1, ex.getSuppressed().length);
			Throwable other = ex.getSuppressed()[0];
			assertTrue("Order is not specified.",
				ex == moduleFailure && other.getCause() == unexpectedFailure
					|| other == moduleFailure && ex.getCause() == unexpectedFailure);
		}
		assertActive(Base.INSTANCE, Extension.INSTANCE);

		Left.INSTANCE._failure = null;
		Right.INSTANCE._failure = null;
		moduleUtil.startUpWithInterruptedDependents(Base.INSTANCE);
		assertActive(Base.INSTANCE, Extension.INSTANCE, Left.INSTANCE, LeftTop.INSTANCE, Right.INSTANCE);
	}

	/**
	 * A module that has been started individually is no longer remembered.
	 */
	public void testStartedIndividually() throws ModuleException {
		start(LeftTop.INSTANCE);
		failRestart(Base.INSTANCE);

		moduleUtil.startUp(LeftTop.INSTANCE);
		moduleUtil.shutDown(LeftTop.INSTANCE);

		moduleUtil.startUpWithInterruptedDependents(Base.INSTANCE);
		assertActive(Base.INSTANCE, Left.INSTANCE);
	}

	/**
	 * Actions waiting for the running module system run after all interrupted modules are started.
	 */
	public void testSingleStartupPhase() throws ModuleException {
		Set<BasicRuntimeModule<?>> formerServices = moduleUtil.getApplicationServices();
		try {
			moduleUtil.startApplicationServices(Collections.singletonList(Base.INSTANCE));
			start(LeftTop.INSTANCE);
			failRestart(Base.INSTANCE);

			List<Boolean> log = new ArrayList<>();
			moduleUtil.whenRunning(() -> log.add(LeftTop.INSTANCE.isActive()));
			moduleUtil.startUpWithInterruptedDependents(Base.INSTANCE);
			assertEquals(List.of(true), log);
		} finally {
			moduleUtil.setApplicationServices(formerServices);
		}
	}

	/**
	 * {@link ModuleUtil#getInterruptedDependents(BasicRuntimeModule)} lists the remembered
	 * dependents of a module until they are started or stopped explicitly.
	 */
	public void testGetInterruptedDependents() throws ModuleException {
		start(LeftTop.INSTANCE, Right.INSTANCE, OtherTop.INSTANCE);
		assertInterrupted(Base.INSTANCE);

		failRestart(Base.INSTANCE);
		assertInterrupted(Base.INSTANCE, LeftTop.INSTANCE, Right.INSTANCE);
		assertInterrupted(Left.INSTANCE, LeftTop.INSTANCE);
		// Remembered itself, but not its own dependent.
		assertInterrupted(LeftTop.INSTANCE);
		assertInterrupted(Other.INSTANCE);

		moduleUtil.startUp(Base.INSTANCE);
		assertInterrupted(Base.INSTANCE, LeftTop.INSTANCE, Right.INSTANCE);

		moduleUtil.startUp(LeftTop.INSTANCE);
		assertInterrupted(Base.INSTANCE, Right.INSTANCE);
		assertInterrupted(Left.INSTANCE);

		moduleUtil.shutDown(Right.INSTANCE);
		assertInterrupted(Base.INSTANCE);

		failRestart(Base.INSTANCE);
		assertInterrupted(Base.INSTANCE, LeftTop.INSTANCE);
		moduleUtil.startUpWithInterruptedDependents(Base.INSTANCE);
		assertInterrupted(Base.INSTANCE);

		failRestart(Base.INSTANCE);
		moduleUtil.shutDown(Base.INSTANCE);
		assertInterrupted(Base.INSTANCE);
	}

	private void assertInterrupted(ServiceModule module, ServiceModule... expected) {
		List<BasicRuntimeModule<?>> actual = moduleUtil.getInterruptedDependents(module);
		assertEquals(expected.length, actual.size());
		assertEquals(Set.of(expected), Set.copyOf(actual));
	}

	private void start(ServiceModule... modules) throws ModuleException {
		for (ServiceModule module : modules) {
			moduleUtil.startUp(module);
		}
	}

	/**
	 * Restarts the given module with a failure between stopping and starting.
	 */
	private void failRestart(ServiceModule module) {
		try {
			moduleUtil.restart(module, () -> {
				throw new ExpectedFailure("Test failing callback.");
			});
			fail("Restart must fail.");
		} catch (RestartException ex) {
			assertTrue(ex.getCause() instanceof ExpectedFailure);
		}
	}

	private void assertRestartFails(ServiceModule module) {
		try {
			moduleUtil.restart(module);
			fail("Restart must fail.");
		} catch (RestartException ex) {
			assertTrue(ex.getCause() instanceof ModuleException);
		}
	}

	private static void assertActive(ServiceModule... expected) {
		for (ServiceModule module : ALL) {
			assertEquals(module.toString(), Arrays.asList(expected).contains(module), module.isActive());
		}
	}

	/**
	 * Tests of this suite.
	 */
	public static Test suite() {
		return wrap(new TestSuite(TestInterruptedModules.class));
	}

}
