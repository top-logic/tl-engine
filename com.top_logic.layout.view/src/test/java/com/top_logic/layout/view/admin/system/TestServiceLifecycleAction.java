/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.admin.system;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.base.services.simpleajax.HTMLFragment;
import com.top_logic.basic.Logger.LogEntry;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.logging.Level;
import com.top_logic.basic.module.BasicRuntimeModule;
import com.top_logic.basic.module.ManagedClass;
import com.top_logic.basic.module.ModuleUtil;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.tools.CollectingLogListener;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.layout.basic.DummyDisplayContext;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ErrorSink;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.admin.system.ServiceLifecycleAction.Mode;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests which services {@link ServiceLifecycleAction} starts, and how it reports an operation that
 * fails.
 */
public class TestServiceLifecycleAction extends TestCase {

	/** The channel holding the service to act on. */
	private static final String SELECTION = "service";

	/**
	 * Tests that all reasons of a failed start are shown below the summary naming the service, and
	 * that the failure is logged once, with its stack trace.
	 */
	public void testAllReasonsOfAFailedStartAreShown() throws IOException {
		CollectingLogListener listener = new CollectingLogListener(Set.of(Level.INFO, Level.ERROR), true);
		List<HTMLFragment> errors;
		try {
			errors = execute(Mode.START, new FailingModule());
		} finally {
			listener.deactivate();
		}

		assertError(errors, failed(new FailingModule()), "The service cannot work.", "No address.", "No password.");

		List<LogEntry> entries = listener.getLogEntries().stream()
			.filter(entry -> entry.getCaller() == ServiceLifecycleAction.class)
			.toList();
		assertEquals("The failure is logged once: " + entries, 1, entries.size());
		assertEquals(Level.ERROR, entries.get(0).getPriority());
		assertTrue("The log has the stack trace.", entries.get(0).getException().hasValue());
	}

	/**
	 * Tests that starting a service after its failed restart also starts the service depending on it
	 * that the restart left stopped.
	 */
	public void testStartAfterFailedRestart() throws Exception {
		ModuleUtil.INSTANCE.startUp(Dependent.INSTANCE);

		Base.INSTANCE._problem = "Wrong setting.";
		assertError(execute(Mode.RESTART, Base.INSTANCE), failed(Base.INSTANCE), "Wrong setting.");
		assertActive(false, false);

		Base.INSTANCE._problem = null;
		assertNoError(execute(Mode.START, Base.INSTANCE));
		assertActive(true, true);
	}

	/**
	 * Tests that restarting a running service also starts the service depending on it that an
	 * earlier restart left stopped.
	 */
	public void testRestartStartsDependentThatFailedEarlier() throws Exception {
		ModuleUtil.INSTANCE.startUp(Dependent.INSTANCE);

		Dependent.INSTANCE._problem = "Wrong setting.";
		assertError(execute(Mode.RESTART, Base.INSTANCE), dependentsStopped(Dependent.INSTANCE), "Wrong setting.");
		assertActive(true, false);

		Dependent.INSTANCE._problem = null;
		assertNoError(execute(Mode.RESTART, Base.INSTANCE));
		assertActive(true, true);
	}

	/**
	 * Tests that a failed restart ends the operation: no second attempt is made to start the service
	 * or the ones depending on it.
	 */
	public void testNoStartAfterFailedRestart() throws Exception {
		ModuleUtil.INSTANCE.startUp(Dependent.INSTANCE);

		Base.INSTANCE._problem = "Wrong setting.";
		Base.INSTANCE._attempts = 0;
		Dependent.INSTANCE._attempts = 0;
		assertError(execute(Mode.RESTART, Base.INSTANCE), failed(Base.INSTANCE), "Wrong setting.");
		assertEquals(1, Base.INSTANCE._attempts);
		assertEquals(0, Dependent.INSTANCE._attempts);
	}

	/**
	 * Tests that a dependent failing again while its service is started is named in the error, which
	 * says that the service acted on is running.
	 */
	public void testStartWithFailingDependent() throws Exception {
		ModuleUtil.INSTANCE.startUp(Dependent.INSTANCE);
		Base.INSTANCE._problem = "Wrong setting.";
		execute(Mode.RESTART, Base.INSTANCE);

		Base.INSTANCE._problem = null;
		Dependent.INSTANCE._problem = "Dependent refused.";
		assertError(execute(Mode.START, Base.INSTANCE), dependentsStopped(Dependent.INSTANCE), "Dependent refused.");
		assertActive(true, false);
	}

	/**
	 * Tests that all dependents left stopped are named in alphabetical order, and that starting the
	 * service itself without success is reported as a failed operation.
	 */
	public void testAllStoppedDependentsAreNamed() throws Exception {
		ModuleUtil.INSTANCE.startUp(Dependent.INSTANCE);
		ModuleUtil.INSTANCE.startUp(Another.INSTANCE);

		Base.INSTANCE._problem = "Wrong setting.";
		assertError(execute(Mode.RESTART, Base.INSTANCE), failed(Base.INSTANCE), "Wrong setting.");
		assertError(execute(Mode.START, Base.INSTANCE), failed(Base.INSTANCE), "Wrong setting.");

		Base.INSTANCE._problem = null;
		Dependent.INSTANCE._problem = "Dependent refused.";
		Another.INSTANCE._problem = "Dependent refused.";
		assertError(execute(Mode.START, Base.INSTANCE), dependentsStopped(Another.INSTANCE, Dependent.INSTANCE),
			"Dependent refused.");
	}

	@Override
	protected void tearDown() throws Exception {
		Base.INSTANCE._problem = null;
		Dependent.INSTANCE._problem = null;
		Another.INSTANCE._problem = null;
		ModuleUtil.INSTANCE.shutDown(Base.INSTANCE);
		super.tearDown();
	}

	private static void assertActive(boolean base, boolean dependent) {
		assertEquals("Base", base, Base.INSTANCE.isActive());
		assertEquals("Dependent", dependent, Dependent.INSTANCE.isActive());
	}

	private static void assertNoError(List<HTMLFragment> errors) throws IOException {
		assertTrue(errors.isEmpty() ? "" : html(errors.get(0)), errors.isEmpty());
	}

	/**
	 * Asserts that a single error is shown, with the given summary and the given reasons below it.
	 */
	private static void assertError(List<HTMLFragment> errors, ResKey title, String... reasons)
			throws IOException {
		assertEquals("One message is shown.", 1, errors.size());
		String html = html(errors.get(0));
		List<String> texts = new ArrayList<>();
		texts.add(Resources.getInstance().getString(title));
		texts.addAll(List.of(reasons));
		int position = -1;
		for (String expected : texts) {
			int next = html.indexOf(expected);
			assertTrue("'" + expected + "' is shown in order: " + html, next > position);
			position = next;
		}
	}

	/** The summary of an operation that failed for the given service itself. */
	private static ResKey failed(BasicRuntimeModule<?> module) {
		return I18NConstants.ERROR_SERVICE_LIFECYCLE__NAME.fill(ServiceSnapshot.label(module));
	}

	/** The summary of an operation leaving the given dependents of the running {@link Base} stopped. */
	private static ResKey dependentsStopped(BasicRuntimeModule<?>... dependents) {
		return I18NConstants.ERROR_DEPENDENTS_STOPPED__NAME_DEPENDENTS.fill(ServiceSnapshot.label(Base.INSTANCE),
			Stream.of(dependents).map(ServiceSnapshot::label).collect(Collectors.joining(", ")));
	}

	private static String html(HTMLFragment message) throws IOException {
		TagWriter out = new TagWriter();
		message.write(new DummyDisplayContext(), out);
		return out.toString();
	}

	/** Runs the action on the given module and returns the errors shown. */
	private static List<HTMLFragment> execute(Mode mode, BasicRuntimeModule<?> module) {
		List<HTMLFragment> errors = new ArrayList<>();
		ViewContext context = new DefaultViewContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")))
				.withErrorSink(sink(errors));
		DefaultViewChannel selection = new DefaultViewChannel(SELECTION);
		selection.set(module);
		context.registerChannel(SELECTION, selection);
		action(mode).execute(context, null);
		return errors;
	}

	private static ServiceLifecycleAction action(Mode mode) {
		ServiceLifecycleAction.Config config = TypedConfiguration.newConfigItem(ServiceLifecycleAction.Config.class);
		config.update(config.descriptor().getProperty(ServiceLifecycleAction.Config.MODE), mode);
		config.update(config.descriptor().getProperty(ServiceLifecycleAction.Config.SELECTION), SELECTION);
		return new ServiceLifecycleAction(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config);
	}

	/** A sink adding the errors it is asked to show to the given list. */
	private static ErrorSink sink(List<HTMLFragment> errors) {
		return new ErrorSink() {
			@Override
			public void showError(HTMLFragment content) {
				errors.add(content);
			}

			@Override
			public void showWarning(HTMLFragment content) {
				fail("Not a warning.");
			}

			@Override
			public void showInfo(HTMLFragment content) {
				fail("Not an info.");
			}
		};
	}

	/** A service that cannot be started for several reasons. */
	private static final class FailingService extends ManagedClass {
		@Override
		protected void startUp() {
			throw new TopLogicException(ResKey.text("The service cannot work."),
				new TopLogicException(ResKey.text("No address."), new TopLogicException(ResKey.text("No password."))));
		}
	}

	/** The module of the {@link FailingService}. */
	private static final class FailingModule extends BasicRuntimeModule<FailingService> {
		@Override
		public Collection<? extends Class<? extends BasicRuntimeModule<?>>> getDependencies() {
			return NO_DEPENDENCIES;
		}

		@Override
		public Class<FailingService> getImplementation() {
			return FailingService.class;
		}

		@Override
		protected FailingService newImplementationInstance() {
			return new FailingService();
		}
	}

	/** Module whose service can be made to fail at its start. */
	private abstract static class SwitchableModule<M extends ManagedClass> extends BasicRuntimeModule<M> {

		/** The reason the start fails with, <code>null</code> for a successful start. */
		String _problem;

		/** Number of attempts to start the service. */
		int _attempts;

		@Override
		protected final M newImplementationInstance() {
			_attempts++;
			if (_problem != null) {
				throw new TopLogicException(ResKey.text(_problem));
			}
			return newService();
		}

		/** Creates the service. */
		protected abstract M newService();
	}

	/** Service the {@link DependentService} depends on. */
	public static final class BaseService extends ManagedClass {
		// No functionality.
	}

	/** Service depending on the {@link BaseService}. */
	public static final class DependentService extends ManagedClass {
		// No functionality.
	}

	/** Module of the {@link BaseService}. */
	public static final class Base extends SwitchableModule<BaseService> {

		/** Singleton {@link Base} instance. */
		public static final Base INSTANCE = new Base();

		@Override
		public Collection<? extends Class<? extends BasicRuntimeModule<?>>> getDependencies() {
			return NO_DEPENDENCIES;
		}

		@Override
		public Class<BaseService> getImplementation() {
			return BaseService.class;
		}

		@Override
		protected BaseService newService() {
			return new BaseService();
		}
	}

	/** Module of the {@link DependentService}. */
	public static final class Dependent extends SwitchableModule<DependentService> {

		/** Singleton {@link Dependent} instance. */
		public static final Dependent INSTANCE = new Dependent();

		@Override
		public Collection<? extends Class<? extends BasicRuntimeModule<?>>> getDependencies() {
			return List.of(Base.class);
		}

		@Override
		public Class<DependentService> getImplementation() {
			return DependentService.class;
		}

		@Override
		protected DependentService newService() {
			return new DependentService();
		}
	}

	/** Another service depending on the {@link BaseService}. */
	public static final class AnotherService extends ManagedClass {
		// No functionality.
	}

	/** Module of the {@link AnotherService}. */
	public static final class Another extends SwitchableModule<AnotherService> {

		/** Singleton {@link Another} instance. */
		public static final Another INSTANCE = new Another();

		@Override
		public Collection<? extends Class<? extends BasicRuntimeModule<?>>> getDependencies() {
			return List.of(Base.class);
		}

		@Override
		public Class<AnotherService> getImplementation() {
			return AnotherService.class;
		}

		@Override
		protected AnotherService newService() {
			return new AnotherService();
		}
	}

	/** Suite providing the resources the messages are resolved with. */
	public static Test suite() {
		return ModuleTestSetup.setupModule(ServiceTestSetup.createSetup(TestServiceLifecycleAction.class,
			TypeIndex.Module.INSTANCE, ResourcesModule.Module.INSTANCE));
	}

}
