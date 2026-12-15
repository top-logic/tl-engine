/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.layout;

import java.util.List;
import java.util.Map;

import junit.framework.TestCase;

import com.top_logic.basic.json.JSON;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.common.ReactTextControl;
import com.top_logic.layout.react.control.layout.ReactPanelControl.ExpansionState;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;

/**
 * Tests that a {@link ReactPanelControl} maximizes into its {@link ReactMaximizeRootControl} and
 * restores from there.
 */
public class TestPanelMaximize extends TestCase {

	/** The state field of a panel holding its expansion state. */
	private static final String EXPANSION_STATE = "expansionState";

	/** The state field of a maximize root telling whether a panel in it is maximized. */
	private static final String MAXIMIZED = "maximized";

	private ReactContext _context;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_context = new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
	}

	/**
	 * A panel maximizes into its root and restores from there.
	 */
	public void testMaximizeAndRestore() {
		ReactMaximizeRootControl root = new ReactMaximizeRootControl(_context);
		ReactPanelControl panel = panel(root);
		root.setChild(panel);

		panel.executeCommand(ReactPanelControl.TOGGLE_MAXIMIZE_COMMAND, Map.of());
		assertEquals(ExpansionState.MAXIMIZED.name(), state(panel).get(EXPANSION_STATE));
		assertSame(panel, root.getMaximizedPanel());
		assertEquals(Boolean.TRUE, state(root).get(MAXIMIZED));

		panel.executeCommand(ReactPanelControl.TOGGLE_MAXIMIZE_COMMAND, Map.of());
		assertEquals(ExpansionState.NORMALIZED.name(), state(panel).get(EXPANSION_STATE));
		assertNull(root.getMaximizedPanel());
		assertEquals(Boolean.FALSE, state(root).get(MAXIMIZED));
	}

	/**
	 * A panel without maximize root is not maximized, even when asked to.
	 */
	public void testNoMaximizeWithoutRoot() {
		ReactPanelControl panel = panel(null);

		panel.executeCommand(ReactPanelControl.TOGGLE_MAXIMIZE_COMMAND, Map.of());
		assertEquals(ExpansionState.NORMALIZED.name(), state(panel).get(EXPANSION_STATE));
	}

	/**
	 * Maximizing a second panel in the same root restores the first one.
	 */
	public void testMaximizingAnotherPanelRestoresTheFirst() {
		ReactMaximizeRootControl root = new ReactMaximizeRootControl(_context);
		ReactPanelControl first = panel(root);
		ReactPanelControl second = panel(root);
		root.setChild(new ReactStackControl(_context, List.of(first, second)));

		first.executeCommand(ReactPanelControl.TOGGLE_MAXIMIZE_COMMAND, Map.of());
		second.executeCommand(ReactPanelControl.TOGGLE_MAXIMIZE_COMMAND, Map.of());

		assertEquals(ExpansionState.NORMALIZED.name(), state(first).get(EXPANSION_STATE));
		assertEquals(ExpansionState.MAXIMIZED.name(), state(second).get(EXPANSION_STATE));
		assertSame(second, root.getMaximizedPanel());
	}

	/**
	 * A maximized panel that is disposed - its view is left - restores its root, which shows its
	 * normal content again.
	 */
	public void testDisposedPanelRestoresRoot() {
		ReactMaximizeRootControl root = new ReactMaximizeRootControl(_context);
		ReactPanelControl panel = panel(root);
		root.setChild(panel);

		panel.executeCommand(ReactPanelControl.TOGGLE_MAXIMIZE_COMMAND, Map.of());
		panel.cleanupTree();

		assertNull(root.getMaximizedPanel());
		assertEquals(Boolean.FALSE, state(root).get(MAXIMIZED));
	}

	/**
	 * A minimized panel is not maximized.
	 */
	public void testMinimizedPanelIsNotMaximized() {
		ReactMaximizeRootControl root = new ReactMaximizeRootControl(_context);
		ReactPanelControl panel = panel(root);
		root.setChild(panel);

		panel.executeCommand(ReactPanelControl.TOGGLE_MINIMIZE_COMMAND, Map.of());
		panel.executeCommand(ReactPanelControl.TOGGLE_MAXIMIZE_COMMAND, Map.of());

		assertEquals(ExpansionState.MINIMIZED.name(), state(panel).get(EXPANSION_STATE));
		assertNull(root.getMaximizedPanel());
	}

	/**
	 * A maximized panel is not minimized; it stays maximized in its root.
	 */
	public void testMaximizedPanelIsNotMinimized() {
		ReactMaximizeRootControl root = new ReactMaximizeRootControl(_context);
		ReactPanelControl panel = panel(root);
		root.setChild(panel);

		panel.executeCommand(ReactPanelControl.TOGGLE_MAXIMIZE_COMMAND, Map.of());
		panel.executeCommand(ReactPanelControl.TOGGLE_MINIMIZE_COMMAND, Map.of());

		assertEquals(ExpansionState.MAXIMIZED.name(), state(panel).get(EXPANSION_STATE));
		assertSame(panel, root.getMaximizedPanel());
	}

	private ReactPanelControl panel(ReactMaximizeRootControl root) {
		ReactPanelControl panel = new ReactPanelControl(_context, "title", new ReactTextControl(_context, "content"),
			null, null, true, root != null, false);
		panel.setMaximizeRoot(root);
		return panel;
	}

	private static Map<?, ?> state(ReactControl control) {
		try {
			return (Map<?, ?>) JSON.fromString(control.stateAsJSON());
		} catch (JSON.ParseException ex) {
			throw new AssertionError("The state sent to the client is not JSON.", ex);
		}
	}
}
