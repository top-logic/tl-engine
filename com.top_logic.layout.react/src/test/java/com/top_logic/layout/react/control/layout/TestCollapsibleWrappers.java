/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.layout;

import java.util.List;
import java.util.Map;
import java.util.function.Function;

import junit.framework.TestCase;

import com.top_logic.basic.json.JSON;
import com.top_logic.layout.DisplayUnit;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.common.AnchorControl;
import com.top_logic.layout.react.control.common.ReactTextControl;
import com.top_logic.layout.react.control.layout.ReactPanelControl.ExpansionState;
import com.top_logic.layout.react.control.layout.ReactSplitPanelControl.ChildConstraint;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.structure.OrientationAware.Orientation;

/**
 * Tests that the controls around a single content that add no room of their own - an inset, an anchor,
 * a form layout - hand on to it that it can collapse, and that it is shown alone.
 *
 * @see CollapsibleChild
 */
public class TestCollapsibleWrappers extends TestCase {

	private ReactContext _context;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_context = new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
	}

	/**
	 * A panel in a wrapper offers to minimize it, and shrinks the pane the wrapper stands in.
	 */
	public void testPanelShrinksItsPane() throws Exception {
		for (Function<ReactControl, ReactControl> wrapper : wrappers()) {
			ReactPanelControl panel = panel();
			ReactControl wrapped = wrapper.apply(panel);
			ReactSplitPanelControl split = split(wrapped);
			assertTrue(wrapped.getClass().getName(), offersMinimize(panel));

			toggle(panel);
			assertTrue(wrapped.getClass().getName(), collapsed(split));
			toggle(panel);
			assertFalse(wrapped.getClass().getName(), collapsed(split));
		}
	}

	/**
	 * A panel in a wrapper shown alone does not offer to minimize it.
	 */
	public void testShownAlone() throws Exception {
		for (Function<ReactControl, ReactControl> wrapper : wrappers()) {
			ReactPanelControl panel = minimizablePanel();
			CollapsibleChild wrapped = (CollapsibleChild) wrapper.apply(panel);
			assertTrue(offersMinimize(panel));

			wrapped.setShownAlone(true);
			assertFalse(wrapped.getClass().getName(), offersMinimize(panel));
			wrapped.setShownAlone(false);
			assertTrue(wrapped.getClass().getName(), offersMinimize(panel));
		}
	}

	/**
	 * A panel beside others in a form layout cannot shrink the pane, and is not shown alone.
	 */
	public void testFormWithSeveralChildren() throws Exception {
		ReactPanelControl panel = panel();
		ReactPanelControl minimizable = minimizablePanel();
		ReactFormLayoutControl form = new ReactFormLayoutControl(_context, List.of(panel, minimizable));
		split(form);
		form.setShownAlone(true);

		assertFalse(offersMinimize(panel));
		assertTrue(offersMinimize(minimizable));
	}

	/**
	 * A form layout follows its children: a minimized panel opens its pane when another child joins it,
	 * and can be minimized again when it is the only one.
	 */
	public void testChildrenChange() throws Exception {
		ReactPanelControl panel = panel();
		ReactFormLayoutControl form = new ReactFormLayoutControl(_context);
		ReactSplitPanelControl split = split(form);
		form.addChild(panel);
		toggle(panel);
		assertTrue(collapsed(split));

		form.addChild(new ReactTextControl(_context, "second"));
		assertFalse(collapsed(split));
		assertFalse(minimized(panel));
		assertFalse(offersMinimize(panel));

		form.setChildren(List.of(panel));
		assertTrue(offersMinimize(panel));
		toggle(panel);
		assertTrue(collapsed(split));
	}

	/**
	 * A panel that was shown alone in a form layout is not so any longer when another child joins it.
	 */
	public void testChildJoinsPanelShownAlone() throws Exception {
		ReactPanelControl panel = minimizablePanel();
		ReactFormLayoutControl form = new ReactFormLayoutControl(_context, List.of(panel));
		form.setShownAlone(true);
		assertFalse(offersMinimize(panel));

		form.addChild(new ReactTextControl(_context, "second"));
		assertTrue(offersMinimize(panel));
	}

	/**
	 * The message a form layout shows instead of its only panel stands in an open pane.
	 */
	public void testMessageOpensThePane() throws Exception {
		ReactPanelControl panel = panel();
		ReactFormLayoutControl form = new ReactFormLayoutControl(_context, List.of(panel));
		ReactSplitPanelControl split = split(form);
		toggle(panel);

		form.setNoModelMessage("Nothing selected.");
		assertFalse(collapsed(split));

		form.setNoModelMessage(null);
		assertFalse(collapsed(split));
		assertFalse(minimized(panel));
		toggle(panel);
		assertTrue(collapsed(split));
	}

	/**
	 * A pane remembered as collapsed is open where a form layout has nothing that could open it again,
	 * and collapsed where it has.
	 */
	public void testRememberedPane() throws Exception {
		ReactControl text = new ReactTextControl(_context, "text");
		for (List<ReactControl> children : List.of(List.<ReactControl> of(), List.of(text), List.of(panel(), text))) {
			assertFalse(collapsed(collapsedSplit(new ReactFormLayoutControl(_context, children))));
		}
		assertFalse(collapsed(collapsedSplit(new ReactInsetControl(_context, text))));

		ReactPanelControl panel = panel();
		assertTrue(collapsed(collapsedSplit(new ReactFormLayoutControl(_context, List.of(panel)))));
		assertTrue(minimized(panel));
	}

	private List<Function<ReactControl, ReactControl>> wrappers() {
		return List.of(
			content -> new ReactInsetControl(_context, content),
			content -> new AnchorControl(_context, content, "key"),
			content -> new ReactFormLayoutControl(_context, List.of(content)),
			content -> new ReactInsetControl(_context, new ReactFormLayoutControl(_context, List.of(content))));
	}

	/** A panel that decides by its place whether it can be minimized. */
	private ReactPanelControl panel() {
		ReactPanelControl result = panel(false);
		result.setMinimizeInContainer(true);
		return result;
	}

	/** A panel that can be minimized wherever it stands beside others. */
	private ReactPanelControl minimizablePanel() {
		return panel(true);
	}

	private ReactPanelControl panel(boolean minimizable) {
		return new ReactPanelControl(_context, "Panel", new ReactTextControl(_context, "content"), null, null,
			minimizable, false, false);
	}

	private ReactSplitPanelControl split(ReactControl first) {
		ReactSplitPanelControl result = new ReactSplitPanelControl(_context, Orientation.HORIZONTAL, true);
		result.addChild(first, ChildConstraint.percent(50));
		result.addChild(new ReactTextControl(_context, "other"), ChildConstraint.percent(50));
		return result;
	}

	private ReactSplitPanelControl collapsedSplit(ReactControl first) {
		ChildConstraint size = ChildConstraint.percent(50);
		ReactSplitPanelControl result = new ReactSplitPanelControl(_context, Orientation.HORIZONTAL, true);
		result.addChild(first, size, true, 50, DisplayUnit.PERCENT);
		result.addChild(new ReactTextControl(_context, "other"), ChildConstraint.percent(50));
		return result;
	}

	private static void toggle(ReactPanelControl panel) {
		panel.executeCommand(ReactPanelControl.TOGGLE_MINIMIZE_COMMAND, Map.of());
	}

	private static boolean collapsed(ReactSplitPanelControl split) {
		return split.stateAsJSON().contains("\"collapsed\":true");
	}

	private static boolean minimized(ReactPanelControl panel) throws Exception {
		return ExpansionState.MINIMIZED.name().equals(state(panel, "expansionState"));
	}

	private static boolean offersMinimize(ReactPanelControl panel) throws Exception {
		return Boolean.TRUE.equals(state(panel, "showMinimize"));
	}

	private static Object state(ReactPanelControl panel, String key) throws Exception {
		return ((Map<?, ?>) JSON.fromString(panel.stateAsJSON())).get(key);
	}

}
