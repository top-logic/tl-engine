/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.command;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.ModuleLicenceTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.DefaultFileManager;
import com.top_logic.basic.FileManager;
import com.top_logic.basic.io.FileUtilities;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.sched.SchedulerService;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.routing.RouteManager;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.model.listen.ModelScope;

/**
 * Tests that a window opened by an {@link OpenViewWindowCommand} shows the values its opener
 * computed, first and whenever the opener shows new ones.
 */
public class TestViewWindowContent extends TestCase {

	private static final String WINDOW_VIEW = "window.view.xml";

	private File _webapp;

	private FileManager _fileManagerBefore;

	private SSEUpdateQueue _queue;

	private DefaultReactContext _context;

	private RouteManager _routeManager;

	/** The URLs reported to the client of the window, in the order reported. */
	private List<String> _reported;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_webapp = Files.createTempDirectory("tl-view-window").toFile();
		File views = new File(_webapp, ViewLoader.VIEW_BASE_PATH.substring(1));
		views.mkdirs();
		Files.writeString(new File(views, WINDOW_VIEW).toPath(),
			"<view><channels><channel name='doc'/></channels>"
				+ "<param-bindings><bind channel='doc' prefix='doc' route-param='doc'/></param-bindings>"
				+ "<stack/></view>",
			StandardCharsets.UTF_8);
		_fileManagerBefore = FileManager.getInstanceOrNull();
		FileManager.setInstance(new DefaultFileManager(_webapp));

		_queue = new SSEUpdateQueue();
		_context = new DefaultReactContext("", "window", _queue, new ReactWindowRegistry("test")) {
			@Override
			public ModelScope getModelScope() {
				return null;
			}
		};
		_routeManager = _context.getRouteManager();
		_queue.setRouteManager(_routeManager);
		_reported = new ArrayList<>();
		_routeManager.setUrlChangeHandler((url, title, replace) -> _reported.add(url));
	}

	@Override
	protected void tearDown() throws Exception {
		_queue.shutdown();
		FileManager.setInstance(_fileManagerBefore);
		FileUtilities.deleteR(_webapp);
		super.tearDown();
	}

	/**
	 * The window shows the values it is opened with, and its address names them.
	 */
	public void testOpenedWithValues() {
		ViewWindowContent content = new ViewWindowContent(ViewLoader.fullPath(WINDOW_VIEW), Map.of("doc", "first"));
		display(content);
		assertEquals("doc/first", _routeManager.currentUrl());
	}

	/**
	 * Values shown while the window is open are a navigation of the window, which the user can go
	 * back from.
	 */
	public void testShownInOpenWindow() {
		ViewWindowContent content = new ViewWindowContent(ViewLoader.fullPath(WINDOW_VIEW), Map.of("doc", "first"));
		display(content);
		_reported.clear();

		_routeManager.navigate(() -> content.show(Map.of("doc", "second")));
		assertEquals("doc/second", _routeManager.currentUrl());
		assertEquals(List.of("doc/second"), _reported);
	}

	/**
	 * Values shown before the window built its view are the ones it is built with.
	 */
	public void testShownBeforeBuilt() {
		ViewWindowContent content = new ViewWindowContent(ViewLoader.fullPath(WINDOW_VIEW), Map.of("doc", "first"));
		content.show(Map.of("doc", "second"));
		display(content);
		assertEquals("doc/second", _routeManager.currentUrl());
	}

	/**
	 * A value for a channel the view does not declare is left out.
	 */
	public void testUndeclaredChannel() {
		ViewWindowContent content =
			new ViewWindowContent(ViewLoader.fullPath(WINDOW_VIEW), Map.of("missing", "value"));
		display(content);
		assertEquals("", _routeManager.currentUrl());
	}

	private void display(ViewWindowContent content) {
		ReactControl root = content.createControl(_context, null);
		_queue.setRootControl(root);
		root.attach();
		try {
			root.write(new TagWriter());
		} catch (IOException ex) {
			throw new AssertionError("Rendering the window failed.", ex);
		}
	}

	/**
	 * Test suite requiring the {@link TypeIndex}, plus the {@link SchedulerService} the event
	 * stream's heartbeat is scheduled on.
	 */
	public static Test suite() {
		return ModuleLicenceTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestViewWindowContent.class,
				ThreadContextManager.Module.INSTANCE, TypeIndex.Module.INSTANCE,
				SchedulerService.Module.INSTANCE, CommandCliqueService.Module.INSTANCE,
				ResourcesModule.Module.INSTANCE));
	}

}
