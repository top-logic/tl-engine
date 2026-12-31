/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.channel;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.DefaultFileManager;
import com.top_logic.basic.FileManager;
import com.top_logic.basic.io.FileUtilities;
import com.top_logic.basic.listener.EventType;
import com.top_logic.basic.listener.PropertyListener;
import com.top_logic.basic.listener.Registration;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.sched.SchedulerService;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.overlay.DialogHandle;
import com.top_logic.layout.react.control.overlay.DialogManager;
import com.top_logic.layout.react.control.overlay.DialogResult;
import com.top_logic.layout.react.control.overlay.DialogResultHandler;
import com.top_logic.layout.react.dirty.StateHandler;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.responsive.DisplayClass;
import com.top_logic.layout.responsive.DisplayClassModel;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.command.CommandCliqueService;
import com.top_logic.layout.view.command.OpenDialogAction;
import com.top_logic.layout.view.element.DisplaySwitchElement;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.util.model.ModelService;

/**
 * Tests the {@code <display-class-channel>} ({@link DisplayClassViewChannel}): its value on the
 * first display, a change in both directions, which window it follows, and for how long.
 */
public class TestDisplayClassChannel extends BasicTestCase {

	/** The view declaring the channels {@link #DISPLAY} and {@link #NARROW}. */
	private static final String VIEW = "test/display-class/view.view.xml";

	/** A page embedding {@link #VIEW} with a {@code <view-ref>}. */
	private static final String PAGE = "test/display-class/page.view.xml";

	private static final ChannelRef DISPLAY = new ChannelRef("display");

	/** A channel computed from {@link #DISPLAY} by a script. */
	private static final ChannelRef NARROW = new ChannelRef("narrow");

	/** The value in a narrow window: the word of {@code <display-switch>}. */
	private static final String COMPACT = DisplaySwitchElement.Config.COMPACT;

	/** The value in a wide window: the word of {@code <display-switch>}. */
	private static final String REGULAR = DisplaySwitchElement.Config.REGULAR;

	/** A {@link DisplayClassModel} counting its listeners. */
	private static class ObservedModel extends DisplayClassModel {

		int _listeners;

		@Override
		public <L extends PropertyListener, S, V> boolean addListener(
				EventType<L, S, V> type, L listener) {
			boolean added = super.addListener(type, listener);
			_listeners += added ? 1 : 0;
			return added;
		}

		@Override
		public <L extends PropertyListener, S, V> boolean removeListener(
				EventType<L, S, V> type, L listener) {
			boolean removed = super.removeListener(type, listener);
			_listeners -= removed ? 1 : 0;
			return removed;
		}
	}

	private final ObservedModel _window = new ObservedModel();

	private SSEUpdateQueue _queue;

	private File _webapp;

	private FileManager _fileManagerBefore;

	private ReactControl _dialog;

	private final List<ReactControl> _controls = new ArrayList<>();

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_queue = new SSEUpdateQueue();
		_queue.setDialogManager(new Dialogs());
		_webapp = Files.createTempDirectory("tl-display-class").toFile();
		write(VIEW, "<view><channels>"
			+ "<display-class-channel name='" + DISPLAY.getChannelName() + "'/>"
			+ "<derived-channel name='" + NARROW.getChannelName() + "' inputs='" + DISPLAY.getChannelName()
			+ "' expr='$" + DISPLAY.getChannelName() + " == \"" + COMPACT + "\"'/>"
			+ "</channels><stack/></view>");
		write(PAGE, "<view><view-ref view='" + VIEW + "'/></view>");
		_fileManagerBefore = FileManager.getInstanceOrNull();
		FileManager.setInstance(new DefaultFileManager(_webapp));
	}

	@Override
	protected void tearDown() throws Exception {
		_controls.forEach(ReactControl::cleanupTree);
		FileManager.setInstance(_fileManagerBefore);
		FileUtilities.deleteR(_webapp);
		_queue.shutdown();
		super.tearDown();
	}

	/**
	 * The value is the class of the window before the view is displayed, and follows the window in
	 * both directions.
	 */
	public void testValue() throws Exception {
		for (DisplayClass first : DisplayClass.values()) {
			_window.setDisplayClass(first);
			ReactControl view = build(VIEW, context(_window));
			assertClass(first, view);

			view.attach();
			List<Object> values = new ArrayList<>();
			channel(view, DISPLAY).addListener((sender, oldValue, newValue) -> values.add(newValue));
			DisplayClass second = first == DisplayClass.COMPACT ? DisplayClass.REGULAR : DisplayClass.COMPACT;
			_window.setDisplayClass(second);
			assertClass(second, view);
			_window.setDisplayClass(first);
			assertClass(first, view);
			_window.setDisplayClass(first);
			assertEquals(List.of(second.getExternalName(), first.getExternalName()), values);
		}
	}

	/**
	 * The channel observes the window while its view is displayed only, and catches up when it is
	 * displayed again.
	 */
	public void testObservesWhileDisplayed() throws Exception {
		ReactControl view = build(VIEW, context(_window));
		assertEquals("Built, not displayed yet.", 0, _window._listeners);

		view.attach();
		assertEquals(1, _window._listeners);

		view.detach();
		assertEquals("Not displayed.", 0, _window._listeners);
		_window.setDisplayClass(DisplayClass.COMPACT);

		view.attach();
		assertClass(DisplayClass.COMPACT, view);

		view.cleanupTree();
		_controls.remove(view);
		assertEquals("The observation ends with the view.", 0, _window._listeners);
	}

	/** The channel refuses to be written, and says so in advance. */
	public void testReadOnly() throws Exception {
		ViewChannel channel = channel(build(VIEW, context(_window)), DISPLAY);
		assertFalse(channel.isWritable());
		try {
			channel.set(COMPACT);
			fail("The display class of a window cannot be written.");
		} catch (UnsupportedOperationException ex) {
			assertEquals("Display class channel '" + DISPLAY.getChannelName() + "' is read-only.", ex.getMessage());
		}
		assertEquals(REGULAR, channel.get());
	}

	/** What takes content away hears of the class before the content does. */
	public void testGuardListener() throws Exception {
		ReactControl view = build(VIEW, context(_window));
		view.attach();
		ViewChannel channel = channel(view, DISPLAY);
		List<String> told = new ArrayList<>();
		channel.addListener((sender, oldValue, newValue) -> told.add("content:" + newValue));
		Registration guard =
			channel.addGuardListener((sender, oldValue, newValue) -> told.add("guard:" + newValue));

		_window.setDisplayClass(DisplayClass.COMPACT);
		assertEquals(List.of("guard:" + COMPACT, "content:" + COMPACT), told);

		guard.dispose();
		_window.setDisplayClass(DisplayClass.REGULAR);
		assertEquals("content:" + REGULAR, told.get(told.size() - 1));
		assertEquals(3, told.size());
	}

	/** A referenced view has the class of the window around it. */
	public void testReferencedView() throws Exception {
		_window.setDisplayClass(DisplayClass.COMPACT);
		ReactControl page = build(PAGE, context(_window));
		page.attach();
		ReactControl view = embedded(page);
		assertClass(DisplayClass.COMPACT, view);

		_window.setDisplayClass(DisplayClass.REGULAR);
		assertClass(DisplayClass.REGULAR, view);
	}

	/** A dialog has the class of the window it is opened in. */
	public void testDialog() throws Exception {
		_window.setDisplayClass(DisplayClass.COMPACT);
		OpenDialogAction.openDialog(context(_window), ViewLoader.fullPath(VIEW), false, Map.of(), List.of());
		_controls.add(_dialog);
		assertClass(DisplayClass.COMPACT, _dialog);

		_dialog.attach();
		_window.setDisplayClass(DisplayClass.REGULAR);
		assertClass(DisplayClass.REGULAR, _dialog);

		_dialog.detach();
		assertEquals("The closed dialog observes nothing.", 0, _window._listeners);
	}

	/**
	 * Content of a page shown in a window of its own has the class of that window, while the page
	 * keeps the class of its own.
	 */
	public void testDetachedWindow() throws Exception {
		ViewContext pageContext = context(_window);
		ReactControl page = build(VIEW, pageContext);
		page.attach();

		ObservedModel other = new ObservedModel();
		other.setDisplayClass(DisplayClass.COMPACT);
		ReactControl detached = build(PAGE, pageContext.inWindow(window(other)));
		detached.attach();
		ReactControl view = embedded(detached);
		assertClass(DisplayClass.COMPACT, view);
		assertClass(DisplayClass.REGULAR, page);

		_window.setDisplayClass(DisplayClass.COMPACT);
		other.setDisplayClass(DisplayClass.REGULAR);
		assertClass(DisplayClass.REGULAR, view);
		assertClass(DisplayClass.COMPACT, page);

		detached.detach();
		assertEquals("The closed window is not observed.", 0, other._listeners);
	}

	private static void assertClass(DisplayClass expected, ReactControl view) {
		String word = expected == DisplayClass.COMPACT ? COMPACT : REGULAR;
		assertEquals(word, channel(view, DISPLAY).get());
		assertEquals("A script compares the value with the word.", Boolean.valueOf(expected == DisplayClass.COMPACT),
			channel(view, NARROW).get());
	}

	private static ViewChannel channel(ReactControl view, ChannelRef name) {
		return ((ViewContext) view.getReactContext()).resolveChannel(name);
	}

	/** The control of the view embedded in the given one. */
	private static ReactControl embedded(ReactControl control) {
		if (((ViewContext) control.getReactContext()).hasChannel(DISPLAY)) {
			return control;
		}
		for (ReactControl child : control.displayedChildren()) {
			ReactControl result = embedded(child);
			if (result != null) {
				return result;
			}
		}
		return null;
	}

	private ReactControl build(String view, ViewContext context) throws Exception {
		ReactControl result = (ReactControl) ViewLoader.getOrLoadView(ViewLoader.fullPath(view)).createControl(context);
		_controls.add(result);
		return result;
	}

	private ViewContext context(DisplayClassModel model) {
		return new DefaultViewContext(window(model));
	}

	/** The context of a browser window with the given display class. */
	private ReactContext window(DisplayClassModel model) {
		return new DefaultReactContext("", "test", _queue, new ReactWindowRegistry("test")) {
			@Override
			public DisplayClassModel getDisplayClassModel() {
				return model;
			}
		};
	}

	private void write(String view, String xml) throws Exception {
		File file = new File(_webapp, ViewLoader.fullPath(view).substring(1));
		file.getParentFile().mkdirs();
		Files.writeString(file.toPath(), xml, StandardCharsets.UTF_8);
	}

	/** Stands in for the dialogs of a window, keeping the content of the one opened. */
	private class Dialogs implements DialogManager {

		@Override
		public DialogHandle openDialog(boolean closeOnBackdrop, ReactControl child, DialogResultHandler<Void> handler) {
			_dialog = child;
			return null;
		}

		@Override
		public void closeTopDialog(DialogResult<Void> result) {
			throw new UnsupportedOperationException();
		}

		@Override
		public void closeDialogsAbove(DialogHandle dialog) {
			throw new UnsupportedOperationException();
		}

		@Override
		public void closeAllDialogs(DialogResult<Void> result) {
			throw new UnsupportedOperationException();
		}

		@Override
		public List<StateHandler> dirtyHandlers() {
			return List.of();
		}
	}

	/** The suite of tests. The channel scripts are compiled against the application model. */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestDisplayClassChannel.class,
			ServiceTestSetup.createStarterFactoryForModules(
				TypeIndex.Module.INSTANCE, SearchBuilder.Module.INSTANCE, ModelService.Module.INSTANCE,
				ResourcesModule.Module.INSTANCE, ThemeFactory.Module.INSTANCE, SchedulerService.Module.INSTANCE,
				CommandCliqueService.Module.INSTANCE));
	}
}
