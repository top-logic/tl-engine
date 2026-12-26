/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.admin.system;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.ModuleLicenceTestSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.layout.admin.component.TestTLServiceUtilsConfiguration.ConfiguredService;

import com.top_logic.base.services.simpleajax.HTMLFragment;
import com.top_logic.basic.XMLProperties;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.FileUtilities;
import com.top_logic.basic.module.ModuleUtil;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.layout.admin.component.TLServiceUtils;
import com.top_logic.layout.basic.DummyDisplayContext;
import com.top_logic.layout.basic.fragments.Fragments;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ErrorSink;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.admin.system.ServiceConfigurationAction.Mode;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.util.Resources;

/**
 * Tests what {@link ServiceConfigurationAction} tells the user after changing the configuration of a
 * running and of a stopped service.
 *
 * <p>
 * The autoconf folder is redirected to a temporary directory, so that no configuration is written to
 * the source tree.
 * </p>
 */
public class TestServiceConfigurationAction extends BasicTestCase {

	/** The channel holding the service to act on. */
	private static final String MODULE = "module";

	private static final ConfiguredService.Module SERVICE = ConfiguredService.Module.INSTANCE;

	private File _autoconf;

	private String _formerAutoconf;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_autoconf = BasicTestCase.createNamedTestFile("autoconf-service-action");
		FileUtilities.deleteR(_autoconf);
		FileUtilities.enforceDirectory(_autoconf);

		_formerAutoconf = System.getProperty(XMLProperties.Setting.AUTO_CONF);
		System.setProperty(XMLProperties.Setting.AUTO_CONF, _autoconf.getAbsolutePath());
		TLServiceUtils.reloadConfigurations();
		SERVICE.discardConfigurationBaseline();

		assertEquals("Autoconf folder not redirected, test would write to the application.",
			_autoconf.getAbsoluteFile(), XMLProperties.Setting.resolveAutoconfFolder().getAbsoluteFile());
	}

	@Override
	protected void tearDown() throws Exception {
		ModuleUtil.INSTANCE.shutDown(SERVICE);
		SERVICE.discardConfigurationBaseline();
		FileUtilities.deleteR(_autoconf);
		if (_formerAutoconf == null) {
			System.clearProperty(XMLProperties.Setting.AUTO_CONF);
		} else {
			System.setProperty(XMLProperties.Setting.AUTO_CONF, _formerAutoconf);
		}
		TLServiceUtils.reloadConfigurations();
		super.tearDown();
	}

	/** The messages for a running service ask for a restart, where one is necessary. */
	public void testRunning() throws Exception {
		ModuleUtil.INSTANCE.startUp(SERVICE);
		checkMessages(
			I18NConstants.SERVICE_CONFIGURATION_SAVED,
			I18NConstants.SERVICE_CONFIGURATION_SAVED_UNCHANGED,
			I18NConstants.SERVICE_CONFIGURATION_RESET_UNCHANGED,
			I18NConstants.SERVICE_CONFIGURATION_DISCARDED);

		TLServiceUtils.storeServiceConfiguration(SERVICE, config(42));
		ModuleUtil.INSTANCE.restart(SERVICE);
		assertMessage(I18NConstants.SERVICE_CONFIGURATION_RESET, execute(Mode.RESET, null));
	}

	/** The messages for a stopped service ask for its start. */
	public void testStopped() throws Exception {
		ModuleUtil.INSTANCE.startUp(SERVICE);
		ModuleUtil.INSTANCE.shutDown(SERVICE);
		checkMessages(
			I18NConstants.SERVICE_CONFIGURATION_SAVED_STOPPED,
			I18NConstants.SERVICE_CONFIGURATION_SAVED_UNCHANGED_STOPPED,
			I18NConstants.SERVICE_CONFIGURATION_RESET_UNCHANGED_STOPPED,
			I18NConstants.SERVICE_CONFIGURATION_DISCARDED_STOPPED);

		TLServiceUtils.storeServiceConfiguration(SERVICE, config(42));
		ModuleUtil.INSTANCE.startUp(SERVICE);
		ModuleUtil.INSTANCE.shutDown(SERVICE);
		assertMessage(I18NConstants.SERVICE_CONFIGURATION_RESET_STOPPED, execute(Mode.RESET, null));
	}

	/**
	 * Changes the configuration of the service last started without a stored configuration in all
	 * ways, and leaves it without a stored configuration.
	 */
	private static void checkMessages(ResKey saved, ResKey savedUnchanged, ResKey resetUnchanged, ResKey discarded)
			throws IOException {
		assertMessage(saved, execute(Mode.SAVE, config(42)));
		assertMessage(savedUnchanged, execute(Mode.SAVE, config(1)));
		assertMessage(resetUnchanged, execute(Mode.RESET, null));
		assertMessage(saved, execute(Mode.SAVE, config(42)));
		assertMessage(discarded, execute(Mode.DISCARD, null));
	}

	private static ConfiguredService.Config<?> config(int count) {
		ConfiguredService.Config<?> result =
			(ConfiguredService.Config<?>) TLServiceUtils.getServiceConfiguration(SERVICE);
		result.setCount(count);
		return result;
	}

	private static void assertMessage(ResKey expected, List<HTMLFragment> messages) throws IOException {
		assertEquals("One message is shown.", 1, messages.size());
		assertEquals(html(Fragments.text(Resources.getInstance().getString(expected))), html(messages.get(0)));
	}

	private static String html(HTMLFragment message) throws IOException {
		TagWriter out = new TagWriter();
		message.write(new DummyDisplayContext(), out);
		return out.toString();
	}

	/** Runs the action on the {@link #SERVICE} and returns the messages shown. */
	private static List<HTMLFragment> execute(Mode mode, Object input) {
		List<HTMLFragment> messages = new ArrayList<>();
		ViewContext context = new DefaultViewContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")))
				.withErrorSink(sink(messages));
		DefaultViewChannel module = new DefaultViewChannel(MODULE);
		module.set(SERVICE);
		context.registerChannel(MODULE, module);

		ServiceConfigurationAction.Config config =
			TypedConfiguration.newConfigItem(ServiceConfigurationAction.Config.class);
		config.update(config.descriptor().getProperty(ServiceConfigurationAction.Config.MODE), mode);
		config.update(config.descriptor().getProperty(ServiceConfigurationAction.Config.MODULE), MODULE);
		new ServiceConfigurationAction(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config)
			.execute(context, input);
		return messages;
	}

	/** A sink adding the information it is asked to show to the given list. */
	private static ErrorSink sink(List<HTMLFragment> messages) {
		return new ErrorSink() {
			@Override
			public void showError(HTMLFragment content) {
				fail("Not an error.");
			}

			@Override
			public void showWarning(HTMLFragment content) {
				fail("Not a warning.");
			}

			@Override
			public void showInfo(HTMLFragment content) {
				messages.add(content);
			}
		};
	}

	/** Suite providing the services needed to store a configuration. */
	public static Test suite() {
		return ModuleLicenceTestSetup.setupModule(new TestSuite(TestServiceConfigurationAction.class));
	}

}
