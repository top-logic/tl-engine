/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.layout;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import junit.framework.TestCase;

import com.top_logic.basic.json.JSON;
import com.top_logic.layout.DisplayUnit;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.common.ReactTextControl;
import com.top_logic.layout.react.control.layout.ReactSplitPanelControl.ChildConstraint;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.responsive.DisplayClass;
import com.top_logic.layout.responsive.DisplayClassModel;
import com.top_logic.layout.structure.OrientationAware.Orientation;
import com.top_logic.layout.structure.Scrolling;

/**
 * Tests that a horizontal {@link ReactSplitPanelControl} stacks its panes in a window of the
 * {@link DisplayClass#COMPACT compact} display class, and that the sizes of its panes side by side
 * are neither changed nor reported for persistence while they are stacked.
 */
public class TestSplitPanelDisplayClass extends TestCase {

	private DisplayClassModel _display;

	private ReactContext _context;

	private List<Map<String, Float>> _saved;

	private List<String> _resets;

	private ReactTextControl _selector;

	private ReactTextControl _detail;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_display = new DisplayClassModel();
		_context = new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")) {
			@Override
			public DisplayClassModel getDisplayClassModel() {
				return _display;
			}
		};
		_saved = new ArrayList<>();
		_resets = new ArrayList<>();
	}

	/** In a regular window, a horizontal split panel keeps its panes side by side. */
	public void testRegularKeepsHorizontal() {
		ReactSplitPanelControl split = horizontalSplit();

		assertFalse(split.isStacked());
		assertEquals(ReactSplitPanelControl.ORIENTATION_HORIZONTAL, state(split).get(ReactSplitPanelControl.ORIENTATION));
		assertChild(split, 0, 300, DisplayUnit.PIXEL, 200);
		assertChild(split, 1, 100, DisplayUnit.PERCENT, 0);
	}

	/**
	 * In a compact window, a horizontal split panel lays its panes out one below the other, in
	 * equal shares and without the minimum widths.
	 */
	public void testCompactStacksHorizontal() {
		_display.setDisplayClass(DisplayClass.COMPACT);
		ReactSplitPanelControl split = horizontalSplit();

		assertTrue(split.isStacked());
		assertEquals(ReactSplitPanelControl.ORIENTATION_VERTICAL, state(split).get(ReactSplitPanelControl.ORIENTATION));
		assertChild(split, 0, 50, DisplayUnit.PERCENT, 0);
		assertChild(split, 1, 50, DisplayUnit.PERCENT, 0);
	}

	/** In a compact window, a vertical split panel stays as it is configured. */
	public void testCompactKeepsVertical() {
		_display.setDisplayClass(DisplayClass.COMPACT);
		ReactSplitPanelControl split = new ReactSplitPanelControl(_context, Orientation.VERTICAL, true);
		split.addChild(text("top"), ChildConstraint.percent(30));
		split.addChild(text("bottom"), ChildConstraint.percent(70));

		assertFalse(split.isStacked());
		assertEquals(ReactSplitPanelControl.ORIENTATION_VERTICAL, state(split).get(ReactSplitPanelControl.ORIENTATION));
		assertChild(split, 0, 30, DisplayUnit.PERCENT, 0);
		assertChild(split, 1, 70, DisplayUnit.PERCENT, 0);
	}

	/**
	 * A displayed split panel follows a change of the display class, and gets the sizes of its
	 * panes side by side back when the window is wide again.
	 */
	public void testFollowsDisplayClass() {
		ReactSplitPanelControl split = horizontalSplit();
		split.attach();

		_display.setDisplayClass(DisplayClass.COMPACT);
		assertTrue(split.isStacked());
		assertEquals(ReactSplitPanelControl.ORIENTATION_VERTICAL, state(split).get(ReactSplitPanelControl.ORIENTATION));
		assertChild(split, 0, 50, DisplayUnit.PERCENT, 0);

		_display.setDisplayClass(DisplayClass.REGULAR);
		assertFalse(split.isStacked());
		assertEquals(ReactSplitPanelControl.ORIENTATION_HORIZONTAL, state(split).get(ReactSplitPanelControl.ORIENTATION));
		assertChild(split, 0, 300, DisplayUnit.PIXEL, 200);
		assertChild(split, 1, 100, DisplayUnit.PERCENT, 0);
	}

	/**
	 * A split panel that is not displayed ignores a change of the display class, and catches up when
	 * it is displayed again.
	 */
	public void testCatchesUpWhenAttached() {
		ReactSplitPanelControl split = horizontalSplit();
		split.attach();
		split.detach();

		_display.setDisplayClass(DisplayClass.COMPACT);
		assertFalse(split.isStacked());

		split.attach();
		assertTrue(split.isStacked());
		assertEquals(ReactSplitPanelControl.ORIENTATION_VERTICAL, state(split).get(ReactSplitPanelControl.ORIENTATION));
	}

	/**
	 * The commands of a splitter have no effect while the panes are stacked: the panes side by side
	 * get the sizes back they had before, and nothing is stored or forgotten.
	 */
	public void testStackedPanesHaveNoSizes() {
		ReactSplitPanelControl split = horizontalSplit();
		split.attach();
		split.executeCommand(ReactSplitPanelControl.UPDATE_SIZES_COMMAND,
			Map.of(ReactSplitPanelControl.SIZES_ARG, Map.of(_selector.getID(), 350, _detail.getID(), 100)));
		assertChild(split, 0, 350, DisplayUnit.PIXEL, 200);
		_saved.clear();

		_display.setDisplayClass(DisplayClass.COMPACT);
		split.executeCommand(ReactSplitPanelControl.UPDATE_SIZES_COMMAND,
			Map.of(ReactSplitPanelControl.SIZES_ARG, Map.of(_selector.getID(), 25, _detail.getID(), 75)));
		assertChild(split, 0, 50, DisplayUnit.PERCENT, 0);
		assertChild(split, 1, 50, DisplayUnit.PERCENT, 0);
		split.executeCommand(ReactSplitPanelControl.RESET_SIZES_COMMAND, Map.of());
		assertChild(split, 0, 50, DisplayUnit.PERCENT, 0);
		assertChild(split, 1, 50, DisplayUnit.PERCENT, 0);
		assertEquals(List.of(), _saved);
		assertEquals(List.of(), _resets);

		_display.setDisplayClass(DisplayClass.REGULAR);
		assertChild(split, 0, 350, DisplayUnit.PIXEL, 200);
		assertChild(split, 1, 100, DisplayUnit.PERCENT, 0);
	}

	/** A pane collapses and expands while the panes are stacked, and stays collapsed across a switch. */
	public void testCollapseWhileStacked() {
		_display.setDisplayClass(DisplayClass.COMPACT);
		ReactSplitPanelControl split = newSplit(Orientation.HORIZONTAL);
		Collapsible panel = new Collapsible(_context);
		split.addChild(panel, ChildConstraint.pixels(300));
		split.addChild(text("detail"), ChildConstraint.percent(100));
		split.attach();

		panel._container.collapsed(32);
		assertChild(split, 0, 32, DisplayUnit.PIXEL, 0);
		assertEquals(Boolean.TRUE, child(split, 0).get("collapsed"));

		_display.setDisplayClass(DisplayClass.REGULAR);
		assertEquals(Boolean.TRUE, child(split, 0).get("collapsed"));

		panel._container.expanded();
		assertChild(split, 0, 300, DisplayUnit.PIXEL, 0);
	}

	private ReactSplitPanelControl horizontalSplit() {
		ReactSplitPanelControl split = newSplit(Orientation.HORIZONTAL);
		_selector = text("selector");
		_detail = text("detail");
		split.addChild(_selector, new ChildConstraint(300, DisplayUnit.PIXEL, 200, Scrolling.AUTO));
		split.addChild(_detail, ChildConstraint.percent(100));
		return split;
	}

	private ReactSplitPanelControl newSplit(Orientation orientation) {
		return new ReactSplitPanelControl(_context, orientation, true, _saved::add, null, () -> _resets.add("reset"));
	}

	private ReactTextControl text(String text) {
		return new ReactTextControl(_context, text);
	}

	private static void assertChild(ReactSplitPanelControl split, int index, float size, DisplayUnit unit,
			int minSize) {
		Map<?, ?> child = child(split, index);
		assertEquals(size, ((Number) child.get("size")).floatValue(), 0.001f);
		assertEquals(unit.getExternalName(), child.get("unit"));
		assertEquals(minSize, ((Number) child.get("minSize")).intValue());
	}

	private static Map<?, ?> child(ReactSplitPanelControl split, int index) {
		return (Map<?, ?>) ((List<?>) state(split).get("children")).get(index);
	}

	private static Map<?, ?> state(ReactSplitPanelControl split) {
		try {
			return (Map<?, ?>) JSON.fromString(split.stateAsJSON());
		} catch (JSON.ParseException ex) {
			throw new AssertionError("The state sent to the client is not JSON.", ex);
		}
	}

	private static class Collapsible extends ReactControl implements CollapsibleChild {

		CollapseContainer _container;

		Collapsible(ReactContext context) {
			super(context, null, "TLTest");
		}

		@Override
		public void setCollapseContainer(CollapseContainer container) {
			_container = container;
		}
	}

}
