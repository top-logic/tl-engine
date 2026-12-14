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
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests how {@link ServiceLifecycleAction} reports an operation that fails.
 */
public class TestServiceLifecycleAction extends TestCase {

	/** The channel holding the service to act on. */
	private static final String SELECTION = "service";

	/**
	 * Tests that all reasons of a failed start are shown below the summary naming the service, and
	 * that the failure is logged once, with its stack trace.
	 */
	public void testAllReasonsOfAFailedStartAreShown() throws IOException {
		List<HTMLFragment> errors = new ArrayList<>();
		ViewContext context = new DefaultViewContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")))
				.withErrorSink(sink(errors));
		DefaultViewChannel selection = new DefaultViewChannel(SELECTION);
		selection.set(new FailingModule());
		context.registerChannel(SELECTION, selection);

		CollectingLogListener listener = new CollectingLogListener(Set.of(Level.INFO, Level.ERROR), true);
		try {
			startAction().execute(context, null);
		} finally {
			listener.deactivate();
		}

		assertEquals("One message is shown.", 1, errors.size());
		TagWriter out = new TagWriter();
		errors.get(0).write(new DummyDisplayContext(), out);
		String html = out.toString();
		int position = -1;
		for (String expected : List.of(
			Resources.getInstance()
				.getString(I18NConstants.ERROR_SERVICE_LIFECYCLE__NAME.fill(FailingService.class.getSimpleName())),
			"The service cannot work.", "No address.", "No password.")) {
			int next = html.indexOf(expected);
			assertTrue("'" + expected + "' is shown in order: " + html, next > position);
			position = next;
		}

		List<LogEntry> entries = listener.getLogEntries().stream()
			.filter(entry -> entry.getCaller() == ServiceLifecycleAction.class)
			.toList();
		assertEquals("The failure is logged once: " + entries, 1, entries.size());
		assertEquals(Level.ERROR, entries.get(0).getPriority());
		assertTrue("The log has the stack trace.", entries.get(0).getException().hasValue());
	}

	private static ServiceLifecycleAction startAction() {
		ServiceLifecycleAction.Config config = TypedConfiguration.newConfigItem(ServiceLifecycleAction.Config.class);
		config.update(config.descriptor().getProperty(ServiceLifecycleAction.Config.MODE),
			ServiceLifecycleAction.Mode.START);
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

	/** Suite providing the resources the messages are resolved with. */
	public static Test suite() {
		return ModuleTestSetup.setupModule(ServiceTestSetup.createSetup(TestServiceLifecycleAction.class,
			TypeIndex.Module.INSTANCE, ResourcesModule.Module.INSTANCE));
	}

}
