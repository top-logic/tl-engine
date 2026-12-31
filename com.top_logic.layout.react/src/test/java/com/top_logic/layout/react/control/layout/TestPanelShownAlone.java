/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.layout;

import java.util.Map;

import junit.framework.TestCase;

import com.top_logic.basic.json.JSON;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.common.ReactTextControl;
import com.top_logic.layout.react.control.layout.ReactPanelControl.ExpansionState;
import com.top_logic.layout.react.control.layout.ReactSplitPanelControl.ChildConstraint;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.structure.OrientationAware.Orientation;

/**
 * Tests a {@link ReactPanelControl} that is {@link ReactPanelControl#setShownAlone(boolean) shown
 * alone} in its place.
 */
public class TestPanelShownAlone extends TestCase {

	private ReactContext _context;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_context = new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
	}

	/**
	 * A panel shown alone does not offer to minimize it and ignores the command, until it is not alone
	 * any longer.
	 */
	public void testNotMinimized() throws Exception {
		ReactPanelControl panel = panel(true);
		assertEquals(Boolean.TRUE, state(panel, "showMinimize"));

		panel.setShownAlone(true);
		assertEquals(Boolean.FALSE, state(panel, "showMinimize"));
		toggle(panel, ReactPanelControl.TOGGLE_MINIMIZE_COMMAND);
		assertExpansion(ExpansionState.NORMALIZED, panel);

		panel.setShownAlone(false);
		assertEquals(Boolean.TRUE, state(panel, "showMinimize"));
		toggle(panel, ReactPanelControl.TOGGLE_MINIMIZE_COMMAND);
		assertExpansion(ExpansionState.MINIMIZED, panel);
	}

	/**
	 * A panel that is not minimizable does not become so.
	 */
	public void testNotMinimizableStaysSo() throws Exception {
		ReactPanelControl panel = panel(false);
		panel.setShownAlone(true);
		panel.setShownAlone(false);
		assertEquals(Boolean.FALSE, state(panel, "showMinimize"));
	}

	/**
	 * A minimized panel opens when it is shown alone, and its pane with it.
	 */
	public void testMinimizedPanelOpens() throws Exception {
		ReactPanelControl panel = panel(true);
		ReactSplitPanelControl split = new ReactSplitPanelControl(_context, Orientation.HORIZONTAL, true);
		split.addChild(panel, ChildConstraint.percent(50));
		split.addChild(new ReactTextControl(_context, "other"), ChildConstraint.percent(50));
		toggle(panel, ReactPanelControl.TOGGLE_MINIMIZE_COMMAND);
		assertExpansion(ExpansionState.MINIMIZED, panel);
		assertTrue(split.stateAsJSON().contains("\"collapsed\":true"));

		panel.setShownAlone(true);
		assertExpansion(ExpansionState.NORMALIZED, panel);
		assertFalse(split.stateAsJSON().contains("\"collapsed\":true"));
	}

	/**
	 * A panel that is maximized when it is shown alone stays so and is restored as usual; one shown
	 * alone can be maximized.
	 */
	public void testMaximizeIsIndependent() throws Exception {
		ReactPanelControl panel = panel(true);
		ReactMaximizeRootControl root = new ReactMaximizeRootControl(_context);
		panel.setMaximizeRoot(root);
		toggle(panel, ReactPanelControl.TOGGLE_MAXIMIZE_COMMAND);

		panel.setShownAlone(true);
		assertExpansion(ExpansionState.MAXIMIZED, panel);
		assertSame(panel, root.getMaximizedPanel());

		toggle(panel, ReactPanelControl.TOGGLE_MAXIMIZE_COMMAND);
		assertExpansion(ExpansionState.NORMALIZED, panel);
		assertNull(root.getMaximizedPanel());

		toggle(panel, ReactPanelControl.TOGGLE_MAXIMIZE_COMMAND);
		assertSame(panel, root.getMaximizedPanel());
	}

	private ReactPanelControl panel(boolean minimizable) {
		return new ReactPanelControl(_context, "Panel", new ReactTextControl(_context, "content"), null, null,
			minimizable, true, false);
	}

	private static void toggle(ReactPanelControl panel, String command) {
		panel.executeCommand(command, Map.of());
	}

	private static void assertExpansion(ExpansionState expected, ReactPanelControl panel) throws Exception {
		assertEquals(expected.name(), state(panel, "expansionState"));
	}

	private static Object state(ReactPanelControl panel, String key) throws Exception {
		return ((Map<?, ?>) JSON.fromString(panel.stateAsJSON())).get(key);
	}

}
