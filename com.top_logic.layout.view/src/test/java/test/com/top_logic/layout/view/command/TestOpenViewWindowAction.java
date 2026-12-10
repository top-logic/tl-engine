/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.command;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.DefaultFileManager;
import com.top_logic.basic.FileManager;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.io.FileUtilities;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.sched.SchedulerService;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.routing.RouteManager;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.react.window.WindowEntry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.command.CommandCliqueService;
import com.top_logic.layout.view.command.GenericViewCommand;
import com.top_logic.layout.view.command.OpenViewWindowAction;
import com.top_logic.layout.view.command.OpenViewWindowAction.ChannelValue;
import com.top_logic.layout.view.command.OpenViewWindowAction.Config;
import com.top_logic.layout.view.command.ViewWindowContent;
import com.top_logic.model.listen.ModelScope;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.util.model.ModelService;

/**
 * Tests {@link OpenViewWindowAction}, the action of a command chain opening a browser window of its
 * own showing a view.
 */
public class TestOpenViewWindowAction extends BasicTestCase {

	/** The view shown in the opened window, relative to {@link ViewLoader#VIEW_BASE_PATH}. */
	private static final String WINDOW_VIEW = "window.view.xml";

	/** The channel of the window's view the action writes into, bound to a route parameter. */
	private static final String DOC = "doc";

	/** The name of the window executing the chain. */
	private static final String OPENER = "opener";

	/** The singleton key of the window under test. */
	private static final String SINGLETON_KEY = "test-window";

	/**
	 * A command opening the window on the value it is executed with, and the probe recording that
	 * the chain goes on.
	 */
	private static final String COMMAND = "<generic-command>"
		+ "<" + Config.TAG_NAME + " " + Config.VIEW + "='" + WINDOW_VIEW + "' " + Config.SINGLETON_KEY + "='"
		+ SINGLETON_KEY + "'>"
		+ "<" + Config.CHANNEL_VALUES + ">"
		+ "<" + ChannelValue.TAG_NAME + " " + ChannelValue.CHANNEL + "='" + DOC + "' " + ChannelValue.VALUE
		+ "='$" + GenericViewCommand.DEFAULT_ARGUMENT + "'/>"
		+ "</" + Config.CHANNEL_VALUES + ">"
		+ "</" + Config.TAG_NAME + ">"
		+ TestConfiguredActionArguments.PROBE
		+ "</generic-command>";

	private File _webapp;

	private FileManager _fileManagerBefore;

	private ReactWindowRegistry _registry;

	private SSEUpdateQueue _openerQueue;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_webapp = Files.createTempDirectory("tl-open-window").toFile();
		File views = new File(_webapp, ViewLoader.VIEW_BASE_PATH.substring(1));
		views.mkdirs();
		Files.writeString(new File(views, WINDOW_VIEW).toPath(),
			"<view><channels><channel name='" + DOC + "'/></channels>"
				+ "<param-bindings><bind channel='" + DOC + "' prefix='" + DOC + "' route-param='" + DOC
				+ "'/></param-bindings>"
				+ "<stack/></view>",
			StandardCharsets.UTF_8);
		_fileManagerBefore = FileManager.getInstanceOrNull();
		FileManager.setInstance(new DefaultFileManager(_webapp));

		_registry = new ReactWindowRegistry("test");
		_openerQueue = _registry.getOrCreateQueue(OPENER);
		ArgumentsProbe.reset();
	}

	@Override
	protected void tearDown() throws Exception {
		ArgumentsProbe.reset();
		for (String window : new HashSet<>(_registry.windowNames())) {
			_registry.getQueue(window).shutdown();
		}
		FileManager.setInstance(_fileManagerBefore);
		FileUtilities.deleteR(_webapp);
		super.tearDown();
	}

	/**
	 * Tests that a command running the action opens exactly one window showing the values computed
	 * from the arguments of the chain, and that the chain goes on with its value. Executed again,
	 * the command opens no second window but shows the values computed then in the open one.
	 */
	public void testOpensSingletonWindowWithValues() throws ConfigurationException {
		GenericViewCommand command = TestConfiguredActionArguments.command(COMMAND);
		DefaultViewContext opener = new DefaultViewContext(
			new DefaultReactContext("", OPENER, _openerQueue, _registry));

		command.execute(opener, "first");

		String window = theWindow();
		WindowEntry entry = _registry.getWindow(window);
		assertEquals(OPENER, entry.getOpenerWindowId());
		assertEquals(SINGLETON_KEY, entry.getOptions().getSingletonKey());
		RouteManager routes = display(window, (ViewWindowContent) entry.getControlProvider());
		assertEquals("The window shows the value computed in the chain.", DOC + "/first", routes.currentUrl());
		assertChainWentOn("first");

		ArgumentsProbe.reset();
		command.execute(opener, "second");

		assertEquals("No second window is opened.", window, theWindow());
		assertEquals("The open window shows the values computed now.", DOC + "/second", routes.currentUrl());
		assertChainWentOn("second");
	}

	/**
	 * Tests that a chain running where there are no windows opens nothing and goes on.
	 */
	public void testWithoutWindowsChainGoesOn() throws ConfigurationException {
		GenericViewCommand command = TestConfiguredActionArguments.command(COMMAND);
		DefaultViewContext headless = new DefaultViewContext(
			new DefaultReactContext("", OPENER, _openerQueue, _registry) {
				@Override
				public ReactWindowRegistry getWindowRegistry() {
					return null;
				}
			});

		command.execute(headless, "first");

		assertEquals("No window is opened.", Set.of(OPENER), _registry.windowNames());
		assertChainWentOn("first");
	}

	private static void assertChainWentOn(Object value) {
		assertEquals("The chain goes on after the window is opened.", 1, ArgumentsProbe.SEEN.size());
		assertEquals("The chain goes on with its value unchanged.", value, ArgumentsProbe.SEEN.get(0).value());
	}

	/**
	 * The single window opened from {@link #OPENER}.
	 */
	private String theWindow() {
		Set<String> windows = new HashSet<>(_registry.windowNames());
		windows.remove(OPENER);
		assertEquals("Exactly one window is opened: " + windows, 1, windows.size());
		return windows.iterator().next();
	}

	/**
	 * Displays the given content in the given window, as the browser window loading its page does.
	 *
	 * @return The route manager of the window, telling what the window shows.
	 */
	private RouteManager display(String window, ViewWindowContent content) {
		SSEUpdateQueue queue = _registry.getQueue(window);
		ReactContext context = new DefaultReactContext("", window, queue, _registry) {
			@Override
			public ModelScope getModelScope() {
				return null;
			}
		};
		RouteManager routes = context.getRouteManager();
		queue.setRouteManager(routes);
		ReactControl root = content.createControl(context, null);
		queue.setRootControl(root);
		root.attach();
		try {
			root.write(new TagWriter());
		} catch (IOException ex) {
			throw new AssertionError("Rendering the window failed.", ex);
		}
		return routes;
	}

	/**
	 * Test suite compiling the scripts of the action against the application model, with the
	 * {@link SchedulerService} the event stream's heartbeat is scheduled on.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestOpenViewWindowAction.class,
			ServiceTestSetup.createStarterFactoryForModules(
				TypeIndex.Module.INSTANCE, SearchBuilder.Module.INSTANCE, ModelService.Module.INSTANCE,
				SchedulerService.Module.INSTANCE, CommandCliqueService.Module.INSTANCE,
				ResourcesModule.Module.INSTANCE));
	}

}
