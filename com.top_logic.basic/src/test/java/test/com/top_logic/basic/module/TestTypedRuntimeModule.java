/*
 * SPDX-FileCopyrightText: 2012 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.basic.module;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ExpectedFailure;

import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.module.ManagedClass;
import com.top_logic.basic.module.ModuleException;
import com.top_logic.basic.module.TypedRuntimeModule;

/**
 * The class {@link TestTypedRuntimeModule} contains test for {@link TypedRuntimeModule}
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public class TestTypedRuntimeModule extends AbstractModuleTest {

	static class TestedTypedRuntimeModule extends TypedRuntimeModule<TestedManagedClass> {

		@Override
		public Class<TestedManagedClass> getImplementation() {
			return TestedManagedClass.class;
		}
	}

	static class AbstractImplClassModule extends TypedRuntimeModule<AbstractTestedManagedClass> {

		@Override
		public Class<AbstractTestedManagedClass> getImplementation() {
			return AbstractTestedManagedClass.class;
		}
	}

	/**
	 * Service whose start can be made to fail after reporting an error to the
	 * {@link ApplicationConfig#getServiceStartupContext()}.
	 */
	public static class FailingService extends ManagedClass {

		/** Point in the start at which the {@link FailingService} fails. */
		enum Failure {
			/** The start succeeds. */
			NONE,
			/** The constructor reports an error. */
			CONSTRUCTION,
			/** {@link FailingService#startUp()} reports an error and throws an exception. */
			STARTUP,
			/** {@link FailingService#startUp()} reports an error, but succeeds. */
			REPORT_ONLY;
		}

		/** Configuration options for {@link FailingService}. */
		public interface Config extends ServiceConfiguration<FailingService> {
			// No additional options.
		}

		static final String MESSAGE = "Test failure of a service.";

		static Failure _failure = Failure.NONE;

		private final InstantiationContext _context;

		/** Creates a {@link FailingService} from configuration. */
		public FailingService(InstantiationContext context, Config config) {
			super(context, config);
			_context = context;
			if (_failure == Failure.CONSTRUCTION) {
				context.error(MESSAGE);
			}
		}

		@Override
		protected void startUp() {
			super.startUp();
			if (_failure == Failure.STARTUP || _failure == Failure.REPORT_ONLY) {
				_context.error(MESSAGE);
			}
			if (_failure == Failure.STARTUP) {
				throw new ExpectedFailure(MESSAGE);
			}
		}
	}

	static class FailingModule extends TypedRuntimeModule<FailingService> {

		@Override
		public Class<FailingService> getImplementation() {
			return FailingService.class;
		}
	}

	@Override
	protected void tearDown() throws Exception {
		FailingService._failure = FailingService.Failure.NONE;
		super.tearDown();
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		moduleUtil.startUp(ApplicationConfig.Module.INSTANCE);
	}
	
	public void testAbstractImplementationClass() {
		AbstractImplClassModule module = new AbstractImplClassModule();
		try {
			moduleUtil.startUp(module);
			fail("Module with abstract implementation class without configuration must not be started.");
		} catch (Exception ex) {
			// expected
		}
	}

	public void testDefaultImplementationClass() throws IllegalArgumentException, ModuleException {
		class ModuleWithDefaultClass extends AbstractImplClassModule {

			@Override
			protected Class<? extends AbstractTestedManagedClass> getDefaultImplementationClass() {
				return TestedManagedClass.class;
			}
		}
		ModuleWithDefaultClass module = new ModuleWithDefaultClass();
		moduleUtil.startUp(module);
		assertNotNull(module.getImplementationInstance());
		assertSame(module.getDefaultImplementationClass(), module.getImplementationInstance().getClass());
	}
	
	public void testPresenceOfThreadContext() throws ModuleException {
		class TestedTypedRuntimeModuleWithTreadContext extends TypedRuntimeModule<TestedManagedClassWithThreadContext> {

			@Override
			public Class<TestedManagedClassWithThreadContext> getImplementation() {
				return TestedManagedClassWithThreadContext.class;
			}

		}
		TestedTypedRuntimeModuleWithTreadContext module = new TestedTypedRuntimeModuleWithTreadContext();
		moduleUtil.startUp(module);
		TestedManagedClassWithThreadContext impl = module.getImplementationInstance();
		assertTrue(impl._threadContextOnCreation);
		assertTrue(impl._threadContextOnStartUp);
		moduleUtil.shutDown(module);
		assertTrue(impl._threadContextOnShutDown);

	}

	/**
	 * Tests that Creation via factory method is possible.
	 */
	public void testFactoryMethod() throws IllegalArgumentException, ModuleException {
		TestedTypedRuntimeModule module = new TestedTypedRuntimeModule();
		moduleUtil.startUp(module);
		TestedManagedClass impl = module.getImplementationInstance();
		assertTrue("factory method is not called.", impl._createdViaFactory);
	}

	/**
	 * Tests that {@link ApplicationConfig} is a dependency of a {@link TypedRuntimeModule}
	 */
	public void testDependency() {
		TestedTypedRuntimeModule module = new TestedTypedRuntimeModule();
		assertTrue("Ticket #8465: " + TypedRuntimeModule.class.getName() + " should declare "
			+ ApplicationConfig.Module.class.getName() + " as dependency.",
			module.getDependencies().contains(ApplicationConfig.Module.class));

	}

	/**
	 * Errors reported when creating a service do not affect other services.
	 */
	public void testFailureInConstruction() throws ModuleException {
		doTestFailedStart(FailingService.Failure.CONSTRUCTION);
	}

	/**
	 * Errors reported in {@link ManagedClass#startUp()} of a failing service do not affect other
	 * services.
	 */
	public void testFailureInStartUp() throws ModuleException {
		doTestFailedStart(FailingService.Failure.STARTUP);
	}

	private void doTestFailedStart(FailingService.Failure failure) throws ModuleException {
		FailingModule failing = new FailingModule();
		TestedTypedRuntimeModule healthy = new TestedTypedRuntimeModule();

		FailingService._failure = failure;
		// The second failure is reported by a context that has been renewed.
		assertStartFails(failing);
		assertStartFails(failing);

		moduleUtil.startUp(healthy);
		assertTrue(healthy.isActive());

		FailingService._failure = FailingService.Failure.NONE;
		moduleUtil.startUp(failing);
		assertTrue(failing.isActive());
	}

	/**
	 * An error reported by a service that starts nevertheless is detected by the next start, and
	 * only by this one.
	 */
	public void testErrorOfSuccessfulStart() throws ModuleException {
		FailingService._failure = FailingService.Failure.REPORT_ONLY;
		moduleUtil.startUp(new FailingModule());

		TestedTypedRuntimeModule next = new TestedTypedRuntimeModule();
		assertStartFails(next);

		moduleUtil.startUp(next);
		assertTrue(next.isActive());
	}

	/**
	 * Services that start successfully share the context.
	 */
	public void testSharedStartupContext() throws ModuleException {
		InstantiationContext context = ApplicationConfig.getInstance().getServiceStartupContext();
		moduleUtil.startUp(new TestedTypedRuntimeModule());
		FailingModule module = new FailingModule();
		moduleUtil.startUp(module);
		assertSame(context, module.getImplementationInstance()._context);
		assertSame(context, ApplicationConfig.getInstance().getServiceStartupContext());
	}

	/**
	 * Asserts that the start of the given module fails with the error of the {@link FailingService}.
	 */
	private void assertStartFails(TypedRuntimeModule<?> module) {
		try {
			moduleUtil.startUp(module);
			fail("Start must fail.");
		} catch (ModuleException ex) {
			for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
				if (String.valueOf(cause.getMessage()).contains(FailingService.MESSAGE)) {
					assertFalse(module.isActive());
					return;
				}
			}
			throw new AssertionError("Failure does not report its reason.", ex);
		}
	}

	/**
	 * a cumulative {@link Test} for all Tests in {@link TestTypedRuntimeModule}.
	 */
	public static Test suite() {
		return wrap(new TestSuite(TestTypedRuntimeModule.class));
	}

}
