/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.element;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.layout.view.navigation.FixtureViews;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.json.JSON;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.knowledge.wrap.person.PersonalConfiguration;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.layout.ReactMaximizeRootControl;
import com.top_logic.layout.react.control.layout.ReactPanelControl;
import com.top_logic.layout.react.control.layout.ReactPanelControl.ExpansionState;
import com.top_logic.layout.react.control.sidebar.ReactSidebarControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.command.CommandCliqueService;
import com.top_logic.layout.view.element.PanelElement;
import com.top_logic.layout.view.element.SplitSizePersonalization;

/**
 * Tests the {@link PanelElement.Config#getMinimizable() minimize} and
 * {@link PanelElement.Config#getMaximizable() maximize} buttons of a {@code <panel>}: offered only
 * when configured, maximizing into the nearest maximize area - the content of the
 * {@code <app-shell>}, or the content of a sidebar item - and remembered only where a split panel
 * remembers its collapsed panes.
 */
public class TestPanelMinimizeMaximize extends BasicTestCase {

	/** An app shell with a plain, a maximizable and a minimizable panel in its content. */
	private static final String SHELL_FIXTURE = "panel-shell.view.xml";

	/** An app shell with a sidebar whose item shows a maximizable panel. */
	private static final String SIDEBAR_FIXTURE = "panel-sidebar.view.xml";

	/** A maximizable and minimizable panel outside any maximize area. */
	private static final String NO_ROOT_FIXTURE = "panel-no-root.view.xml";

	/** A split panel with a minimizable panel in its first pane. */
	private static final String SPLIT_FIXTURE = "panel-split.view.xml";

	/**
	 * A split panel with panes holding a titled panel, a panel without title, and a titled panel that
	 * must not be minimized.
	 */
	private static final String SPLIT_DEFAULT_FIXTURE = "panel-split-default.view.xml";

	/** The personalization key of the split panel in {@link #SPLIT_FIXTURE}. */
	private static final String SPLIT_KEY = "view.split-panel";

	/** The state field of a panel holding its expansion state. */
	private static final String EXPANSION_STATE = "expansionState";

	/** The state field of a panel telling whether it offers the minimize button. */
	private static final String SHOW_MINIMIZE = "showMinimize";

	/** The state field of a panel telling whether it offers the maximize button. */
	private static final String SHOW_MAXIMIZE = "showMaximize";

	private FixtureViews _views;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_views = new FixtureViews(TestPanelMinimizeMaximize.class);
		clearPersonalization();
	}

	@Override
	protected void tearDown() throws Exception {
		clearPersonalization();
		_views = null;
		super.tearDown();
	}

	private static void clearPersonalization() {
		PersonalConfiguration pc = PersonalConfiguration.getPersonalConfiguration();
		pc.setJSONValue(SPLIT_KEY + SplitSizePersonalization.SIZES_SUFFIX, null);
		pc.setJSONValue(SPLIT_KEY + SplitSizePersonalization.CONFIG_SIGNATURE_SUFFIX, null);
		pc.setJSONValue(SPLIT_KEY + SplitSizePersonalization.COLLAPSE_SUFFIX, null);
	}

	/**
	 * Tests that a panel offers neither button without the attributes, and each button with its
	 * attribute.
	 */
	public void testButtonsFollowAttributes() {
		List<ReactPanelControl> panels = panels(build(SHELL_FIXTURE));
		assertEquals(3, panels.size());

		assertEquals(Boolean.FALSE, state(panels.get(0)).get(SHOW_MINIMIZE));
		assertEquals(Boolean.FALSE, state(panels.get(0)).get(SHOW_MAXIMIZE));

		assertEquals(Boolean.FALSE, state(panels.get(1)).get(SHOW_MINIMIZE));
		assertEquals(Boolean.TRUE, state(panels.get(1)).get(SHOW_MAXIMIZE));

		assertEquals(Boolean.TRUE, state(panels.get(2)).get(SHOW_MINIMIZE));
		assertEquals(Boolean.FALSE, state(panels.get(2)).get(SHOW_MAXIMIZE));
	}

	/**
	 * Tests that a panel with a title can be minimized in a pane of a split panel without the
	 * attribute, and not when switched off or without a title.
	 */
	public void testMinimizableByDefaultInSplit() {
		List<ReactPanelControl> panels = panels(build(SPLIT_DEFAULT_FIXTURE));
		assertEquals(3, panels.size());
		assertEquals(Boolean.TRUE, state(panels.get(0)).get(SHOW_MINIMIZE));
		assertEquals("Without title.", Boolean.FALSE, state(panels.get(1)).get(SHOW_MINIMIZE));
		assertEquals("Switched off.", Boolean.FALSE, state(panels.get(2)).get(SHOW_MINIMIZE));

		panels.get(0).executeCommand(ReactPanelControl.TOGGLE_MINIMIZE_COMMAND, Map.of());
		assertEquals(ExpansionState.MINIMIZED.name(), state(panels.get(0)).get(EXPANSION_STATE));

		ReactPanelControl rebuilt = find(build(SPLIT_DEFAULT_FIXTURE), ReactPanelControl.class);
		assertEquals("The split panel remembers it.", ExpansionState.MINIMIZED.name(),
			state(rebuilt).get(EXPANSION_STATE));

		rebuilt.setCollapseContainer(null);
		assertEquals("Out of the split panel.", Boolean.FALSE, state(rebuilt).get(SHOW_MINIMIZE));
	}

	/**
	 * Tests that a maximizable panel in the content of an app shell maximizes into it and restores.
	 */
	public void testMaximizesIntoAppShellContent() {
		ReactControl root = build(SHELL_FIXTURE);
		ReactMaximizeRootControl area = find(root, ReactMaximizeRootControl.class);
		ReactPanelControl panel = panels(root).get(1);

		panel.executeCommand(ReactPanelControl.TOGGLE_MAXIMIZE_COMMAND, Map.of());
		assertEquals(ExpansionState.MAXIMIZED.name(), state(panel).get(EXPANSION_STATE));
		assertSame(panel, area.getMaximizedPanel());

		panel.executeCommand(ReactPanelControl.TOGGLE_MAXIMIZE_COMMAND, Map.of());
		assertEquals(ExpansionState.NORMALIZED.name(), state(panel).get(EXPANSION_STATE));
		assertNull(area.getMaximizedPanel());
	}

	/**
	 * Tests that a panel in the content of a sidebar item maximizes into that content, not over the
	 * sidebar: the area of the item is nearer than the one of the app shell.
	 */
	public void testMaximizesIntoSidebarContent() {
		ReactControl root = build(SIDEBAR_FIXTURE);
		ReactMaximizeRootControl shellArea = find(root, ReactMaximizeRootControl.class);
		ReactSidebarControl sidebar = find(shellArea, ReactSidebarControl.class);
		ReactMaximizeRootControl itemArea = find(sidebar, ReactMaximizeRootControl.class);
		assertNotSame(shellArea, itemArea);
		ReactPanelControl panel = find(itemArea, ReactPanelControl.class);
		assertEquals(Boolean.TRUE, state(panel).get(SHOW_MAXIMIZE));

		panel.executeCommand(ReactPanelControl.TOGGLE_MAXIMIZE_COMMAND, Map.of());
		assertSame(panel, itemArea.getMaximizedPanel());
		assertNull("The sidebar stays in view.", shellArea.getMaximizedPanel());
	}

	/**
	 * Tests that a panel outside any maximize area does not offer to maximize, even when
	 * configured to, and does not maximize when asked to.
	 */
	public void testNoMaximizeOutsideMaximizeArea() {
		ReactPanelControl panel = find(build(NO_ROOT_FIXTURE), ReactPanelControl.class);
		assertEquals(Boolean.FALSE, state(panel).get(SHOW_MAXIMIZE));
		assertEquals(Boolean.TRUE, state(panel).get(SHOW_MINIMIZE));

		panel.executeCommand(ReactPanelControl.TOGGLE_MAXIMIZE_COMMAND, Map.of());
		assertEquals(ExpansionState.NORMALIZED.name(), state(panel).get(EXPANSION_STATE));
	}

	/**
	 * Tests that a panel minimized outside a split panel starts open when the view is built again:
	 * the panel itself remembers nothing.
	 */
	public void testMinimizedOutsideSplitStartsOpen() {
		ReactPanelControl panel = find(build(NO_ROOT_FIXTURE), ReactPanelControl.class);
		panel.executeCommand(ReactPanelControl.TOGGLE_MINIMIZE_COMMAND, Map.of());
		assertEquals(ExpansionState.MINIMIZED.name(), state(panel).get(EXPANSION_STATE));

		ReactPanelControl rebuilt = find(build(NO_ROOT_FIXTURE), ReactPanelControl.class);
		assertEquals(ExpansionState.NORMALIZED.name(), state(rebuilt).get(EXPANSION_STATE));
	}

	/**
	 * Tests that a panel minimized in a pane of a split panel starts minimized when the view is
	 * built again: the split panel remembers its collapsed pane.
	 */
	public void testMinimizedInSplitStartsMinimized() {
		ReactPanelControl panel = find(build(SPLIT_FIXTURE), ReactPanelControl.class);
		panel.executeCommand(ReactPanelControl.TOGGLE_MINIMIZE_COMMAND, Map.of());
		assertEquals(ExpansionState.MINIMIZED.name(), state(panel).get(EXPANSION_STATE));

		ReactPanelControl rebuilt = find(build(SPLIT_FIXTURE), ReactPanelControl.class);
		assertEquals(ExpansionState.MINIMIZED.name(), state(rebuilt).get(EXPANSION_STATE));
	}

	/**
	 * Tests that a maximized panel is not remembered: the view starts with the panel in its place.
	 */
	public void testMaximizedIsNotRemembered() {
		ReactPanelControl panel = panels(build(SHELL_FIXTURE)).get(1);
		panel.executeCommand(ReactPanelControl.TOGGLE_MAXIMIZE_COMMAND, Map.of());
		assertEquals(ExpansionState.MAXIMIZED.name(), state(panel).get(EXPANSION_STATE));

		ReactControl rebuilt = build(SHELL_FIXTURE);
		assertEquals(ExpansionState.NORMALIZED.name(), state(panels(rebuilt).get(1)).get(EXPANSION_STATE));
		assertNull(find(rebuilt, ReactMaximizeRootControl.class).getMaximizedPanel());
	}

	private ReactControl build(String viewRef) {
		ViewContext context = new DefaultViewContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")));
		ReactControl result = (ReactControl) view(viewRef).createControl(context);
		result.attach();
		// The active item of a sidebar is built when it is first written.
		try {
			result.write(new TagWriter());
		} catch (IOException ex) {
			throw new AssertionError("Cannot render the view.", ex);
		}
		return result;
	}

	private ViewElement view(String viewRef) {
		try {
			return _views.getView(viewRef);
		} catch (ConfigurationException ex) {
			throw new AssertionError("Not a readable view: " + viewRef, ex);
		}
	}

	private static Map<?, ?> state(ReactControl control) {
		try {
			return (Map<?, ?>) JSON.fromString(control.stateAsJSON());
		} catch (JSON.ParseException ex) {
			throw new AssertionError("The state sent to the client is not JSON.", ex);
		}
	}

	/**
	 * All panels in the displayed tree below the given control, in tree order.
	 */
	private static List<ReactPanelControl> panels(ReactControl control) {
		List<ReactPanelControl> result = new ArrayList<>();
		collect(control, ReactPanelControl.class, result);
		return result;
	}

	private static <T> void collect(ReactControl control, Class<T> kind, List<T> result) {
		if (kind.isInstance(control)) {
			result.add(kind.cast(control));
		}
		for (ReactControl child : control.displayedChildren()) {
			collect(child, kind, result);
		}
	}

	/**
	 * The first control of the given kind in the displayed tree of the given control.
	 */
	private static <T> T find(ReactControl control, Class<T> kind) {
		List<T> found = new ArrayList<>();
		collect(control, kind, found);
		assertFalse("No " + kind.getSimpleName() + " is displayed.", found.isEmpty());
		return found.get(0);
	}

	/**
	 * The suite of tests: the view elements are found through the type index, the personalization
	 * is stored in the personal configuration of the test user.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestPanelMinimizeMaximize.class,
			ServiceTestSetup.createStarterFactoryForModules(
				TypeIndex.Module.INSTANCE,
				CommandCliqueService.Module.INSTANCE));
	}
}
