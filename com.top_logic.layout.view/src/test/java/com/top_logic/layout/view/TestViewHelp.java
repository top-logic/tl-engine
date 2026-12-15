/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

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
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.VisibleTree;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.command.CommandCliqueService;
import com.top_logic.model.listen.ModelScope;

/**
 * Tests that a view names its {@link ViewElement.Config#getHelp() help page} to the display, so
 * that the page describing what the user sees is found while the view is displayed.
 */
public class TestViewHelp extends TestCase {

	private static final String PLAIN_VIEW = "plain.view.xml";

	private static final String EDITING_VIEW = "editing.view.xml";

	private static final String ORDERS_VIEW = "orders.view.xml";

	private static final String REFERRING_VIEW = "referring.view.xml";

	private File _webapp;

	private FileManager _fileManagerBefore;

	private SSEUpdateQueue _sseQueue;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_webapp = Files.createTempDirectory("tl-view-help").toFile();
		File views = new File(_webapp, ViewLoader.VIEW_BASE_PATH.substring(1));
		views.mkdirs();
		write(new File(views, PLAIN_VIEW), "<view><stack/></view>");
		write(new File(views, EDITING_VIEW), "<view help='orders/editing'><stack/></view>");
		write(new File(views, ORDERS_VIEW), "<view help='orders'><stack>"
			+ "<view-ref view='" + PLAIN_VIEW + "'/>"
			+ "<view-ref view='" + EDITING_VIEW + "'/>"
			+ "</stack></view>");
		write(new File(views, REFERRING_VIEW),
			"<view help='orders'><view-ref view='" + EDITING_VIEW + "'/></view>");
		_fileManagerBefore = FileManager.getInstanceOrNull();
		FileManager.setInstance(new DefaultFileManager(_webapp));
		_sseQueue = new SSEUpdateQueue();
	}

	@Override
	protected void tearDown() throws Exception {
		_sseQueue.shutdown();
		// The view cache is static and tells files apart only by path and modification time: a test
		// writing a view of the same name in the same instant would be served the view of this test.
		for (String view : List.of(PLAIN_VIEW, EDITING_VIEW, ORDERS_VIEW, REFERRING_VIEW)) {
			ViewLoader.discardCachedConfig(ViewLoader.fullPath(view));
		}
		FileManager.setInstance(_fileManagerBefore);
		FileUtilities.deleteR(_webapp);
		super.tearDown();
	}

	/**
	 * A view without a help page names none.
	 */
	public void testNoHelp() throws Exception {
		assertNull(help(createControl(PLAIN_VIEW)));
	}

	/**
	 * A view names its help page.
	 */
	public void testViewNamesItsHelp() throws Exception {
		assertEquals("orders/editing", help(createControl(EDITING_VIEW)));
	}

	/**
	 * A view displayed inside another one names the more specific page.
	 */
	public void testNestedViewWins() throws Exception {
		assertEquals("orders/editing", help(createControl(ORDERS_VIEW)));
	}

	/**
	 * A view whose content is a referenced view leaves the help to the referenced view, which is
	 * what is displayed there.
	 */
	public void testReferencedViewWins() throws Exception {
		assertEquals("orders/editing", help(createControl(REFERRING_VIEW)));
	}

	/**
	 * The window finds the help page of what it displays.
	 */
	public void testWindowFindsHelp() throws Exception {
		ReactControl control = createControl(ORDERS_VIEW);
		_sseQueue.setRootControl(control);
		assertEquals("orders/editing", _sseQueue.displayedValue(ViewElement.HELP_KEY));
	}

	private static Object help(ReactControl control) {
		return VisibleTree.lookup(control, ViewElement.HELP_KEY);
	}

	private ReactControl createControl(String viewRef) throws Exception {
		DefaultReactContext reactContext =
			new DefaultReactContext("", "test", _sseQueue, new ReactWindowRegistry("test")) {
				@Override
				public ModelScope getModelScope() {
					return null;
				}
			};
		String path = ViewLoader.fullPath(viewRef);
		ViewElement view = ViewLoader.getOrLoadView(path);
		return (ReactControl) view.createControl(new DefaultViewContext(reactContext, path));
	}

	private static void write(File file, String content) throws Exception {
		Files.writeString(file.toPath(), content, StandardCharsets.UTF_8);
	}

	/**
	 * Test suite requiring the {@link TypeIndex}, plus the {@link SchedulerService} the event
	 * stream's heartbeat is scheduled on.
	 */
	public static Test suite() {
		return ModuleLicenceTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestViewHelp.class,
				ThreadContextManager.Module.INSTANCE, TypeIndex.Module.INSTANCE,
				SchedulerService.Module.INSTANCE, CommandCliqueService.Module.INSTANCE));
	}

}
