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
import com.top_logic.layout.structure.OrientationAware.Orientation;

/**
 * Tests that a {@link ReactSplitPanelControl} shrinks the area of a {@link CollapsibleChild} that
 * collapses, and collapses itself in its own split panel when all its children are collapsed.
 */
public class TestSplitPanelCollapse extends TestCase {

	private static final String TOGGLE_MINIMIZE = ReactPanelControl.TOGGLE_MINIMIZE_COMMAND;

	private ReactContext _context;

	private List<String> _reported;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_context = new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
		_reported = new ArrayList<>();
	}

	/**
	 * A child that only implements {@link CollapsibleChild} gets the size it reports when collapsing,
	 * and its former size back when expanding.
	 */
	public void testCollapsibleChildGetsReportedSize() {
		ReactSplitPanelControl split = split();
		Collapsible rail = new Collapsible(_context);
		split.addChild(rail, ChildConstraint.pixels(280));
		split.addChild(text(), ChildConstraint.percent(100));

		assertTrue(rail._container.canCollapse());
		rail._container.collapsed(48);
		assertChild(split, 0, 48, DisplayUnit.PIXEL, true);
		assertEquals(List.of("0:true"), _reported);

		rail._container.expanded();
		assertChild(split, 0, 280, DisplayUnit.PIXEL, false);
		assertEquals(List.of("0:true", "0:false"), _reported);
	}

	/**
	 * Reporting the current state again changes nothing: a repeated collapse only updates the size,
	 * the size to expand to stays; expanding an open child does nothing.
	 */
	public void testRepeatedReportsKeepTheExpandedSize() {
		ReactSplitPanelControl split = split();
		Collapsible rail = new Collapsible(_context);
		split.addChild(rail, ChildConstraint.percent(30));
		split.addChild(text(), ChildConstraint.percent(70));

		rail._container.expanded();
		assertChild(split, 0, 30, DisplayUnit.PERCENT, false);
		assertEquals(List.of(), _reported);

		rail._container.collapsed(48);
		rail._container.collapsed(56);
		assertChild(split, 0, 56, DisplayUnit.PIXEL, true);
		assertEquals(List.of("0:true"), _reported);

		rail._container.expanded();
		assertChild(split, 0, 30, DisplayUnit.PERCENT, false);
	}

	/**
	 * A child of a removed pane no longer changes the split panel.
	 */
	public void testRemovedChildIsDisconnected() {
		ReactSplitPanelControl split = split();
		Collapsible rail = new Collapsible(_context);
		split.addChild(rail, ChildConstraint.pixels(280));
		split.addChild(text(), ChildConstraint.percent(100));

		split.removeChild(0);
		assertNull(rail._container);
	}

	/**
	 * A released child is no part of the split panel any more, but is neither detached nor disposed, so
	 * that another container can display it; a minimized panel opens.
	 */
	public void testReleasedChildGoesOn() {
		ReactSplitPanelControl split = split();
		ReactPanelControl panel = new ReactPanelControl(_context, "Panel", text(), null, null, true, false, false);
		split.addChild(panel, ChildConstraint.percent(50));
		split.addChild(text(), ChildConstraint.percent(50));
		split.attach();
		panel.executeCommand(TOGGLE_MINIMIZE, Map.of());
		assertEquals(ReactPanelControl.ExpansionState.MINIMIZED.name(),
			panel.scriptingScalarState().get("expansionState"));

		assertSame(panel, split.releaseChild(0));
		assertTrue(panel.isAttached());
		assertFalse(panel.isDisposed());
		assertEquals(ReactPanelControl.ExpansionState.NORMALIZED.name(),
			panel.scriptingScalarState().get("expansionState"));

		split.cleanupTree();
		assertFalse(panel.isDisposed());
	}

	/**
	 * The last open child of a root split panel cannot collapse; the split panel stays as it is.
	 */
	public void testLastOpenChildOfRootCannotCollapse() {
		ReactSplitPanelControl split = split();
		Collapsible a = new Collapsible(_context);
		Collapsible b = new Collapsible(_context);
		split.addChild(a, ChildConstraint.percent(50));
		split.addChild(b, ChildConstraint.percent(50));

		a._container.collapsed(48);
		assertFalse("Nothing would remain open.", b._container.canCollapse());
	}

	/**
	 * When all children of a nested split panel are collapsed, its area in the outer split panel
	 * shrinks to the sum of the collapsed sizes; expanding one child gives the area its size back.
	 */
	public void testAllCollapsedCascadesToOuterSplit() {
		ReactSplitPanelControl outer = new ReactSplitPanelControl(_context, Orientation.HORIZONTAL, true);
		ReactSplitPanelControl inner = new ReactSplitPanelControl(_context, Orientation.HORIZONTAL, true);
		Collapsible a = new Collapsible(_context);
		Collapsible b = new Collapsible(_context);
		inner.addChild(a, ChildConstraint.percent(50));
		inner.addChild(b, ChildConstraint.percent(50));
		outer.addChild(inner, ChildConstraint.pixels(400));
		outer.addChild(text(), ChildConstraint.percent(100));

		a._container.collapsed(48);
		assertChild(outer, 0, 400, DisplayUnit.PIXEL, false);

		assertTrue("The inner split can collapse in the outer one.", b._container.canCollapse());
		b._container.collapsed(40);
		assertChild(outer, 0, 88, DisplayUnit.PIXEL, true);

		a._container.expanded();
		assertChild(outer, 0, 400, DisplayUnit.PIXEL, false);
	}

	/**
	 * A panel collapses to its header through the minimize command and reports it to the split panel,
	 * unless it is the last open pane of a root split panel.
	 */
	public void testPanelMinimizeCollapsesItsArea() {
		ReactSplitPanelControl split = split();
		ReactPanelControl first = panel();
		ReactPanelControl second = panel();
		split.addChild(first, ChildConstraint.percent(40));
		split.addChild(second, ChildConstraint.percent(60));

		first.executeCommand(TOGGLE_MINIMIZE, Map.of());
		assertChild(split, 0, 36, DisplayUnit.PIXEL, true);

		second.executeCommand(TOGGLE_MINIMIZE, Map.of());
		assertChild(split, 1, 60, DisplayUnit.PERCENT, false);
		assertEquals("The last open panel stays open.", "NORMALIZED", state(second).get("expansionState"));

		first.executeCommand(TOGGLE_MINIMIZE, Map.of());
		assertChild(split, 0, 40, DisplayUnit.PERCENT, false);
		assertEquals(List.of("0:true", "0:false"), _reported);
	}

	/**
	 * A panel in a pane the split panel restores as collapsed starts minimized to its header; expanding
	 * it gives the pane the size it is to expand to.
	 */
	public void testRestoredCollapsedPaneMinimizesPanel() {
		ReactSplitPanelControl split = split();
		ReactPanelControl panel = panel();
		split.addChild(panel, ChildConstraint.percent(25), true, 25, DisplayUnit.PERCENT);
		split.addChild(text(), ChildConstraint.percent(75));

		assertEquals("MINIMIZED", state(panel).get("expansionState"));
		assertChild(split, 0, 36, DisplayUnit.PIXEL, true);
		assertEquals("Taking over the restored state is no change.", List.of(), _reported);

		panel.executeCommand(TOGGLE_MINIMIZE, Map.of());
		assertEquals("NORMALIZED", state(panel).get("expansionState"));
		assertChild(split, 0, 25, DisplayUnit.PERCENT, false);
		assertEquals(List.of("0:false"), _reported);
	}

	/**
	 * A panel without minimize button in a pane the split panel restores as collapsed stays open,
	 * since nothing could restore it; the split panel lays the pane out expanded and reports it.
	 */
	public void testRestoredCollapsedPaneKeepsPanelWithoutMinimizeOpen() {
		ReactSplitPanelControl split = split();
		ReactPanelControl panel = fixedPanel();
		split.addChild(panel, ChildConstraint.percent(25), true, 25, DisplayUnit.PERCENT);
		split.addChild(text(), ChildConstraint.percent(75));

		assertEquals("NORMALIZED", state(panel).get("expansionState"));
		assertChild(split, 0, 25, DisplayUnit.PERCENT, false);
		assertEquals(List.of("0:false"), _reported);
	}

	/**
	 * A panel without minimize button does not minimize through the minimize command.
	 */
	public void testPanelWithoutMinimizeIgnoresMinimizeCommand() {
		ReactSplitPanelControl split = split();
		ReactPanelControl panel = fixedPanel();
		split.addChild(panel, ChildConstraint.percent(40));
		split.addChild(text(), ChildConstraint.percent(60));

		panel.executeCommand(TOGGLE_MINIMIZE, Map.of());
		assertEquals("NORMALIZED", state(panel).get("expansionState"));
		assertChild(split, 0, 40, DisplayUnit.PERCENT, false);
		assertEquals(List.of(), _reported);
	}

	/**
	 * A child that keeps a collapse state of its own reports it when it gets its container; the split
	 * panel follows the child, even against the state it restored.
	 */
	public void testChildWithOwnStateOverridesRestoredState() {
		ReactSplitPanelControl split = split();
		Collapsible open = new Collapsible(_context) {
			@Override
			public void setCollapseContainer(CollapseContainer container) {
				super.setCollapseContainer(container);
				container.expanded();
			}
		};
		split.addChild(open, ChildConstraint.pixels(280), true, 280, DisplayUnit.PIXEL);
		split.addChild(text(), ChildConstraint.percent(100));

		assertChild(split, 0, 280, DisplayUnit.PIXEL, false);
		assertEquals(List.of("0:false"), _reported);
	}

	/**
	 * A nested split panel restored as collapsed whose children are open expands in the outer split
	 * panel; one whose children are all collapsed stays collapsed with the sum of their sizes.
	 */
	public void testNestedSplitReportsItsOwnState() {
		ReactSplitPanelControl outer = new ReactSplitPanelControl(_context, Orientation.HORIZONTAL, true);

		ReactSplitPanelControl open = new ReactSplitPanelControl(_context, Orientation.VERTICAL, true);
		open.addChild(text(), ChildConstraint.percent(100));
		outer.addChild(open, ChildConstraint.pixels(300), true, 300, DisplayUnit.PIXEL);

		ReactSplitPanelControl closed = new ReactSplitPanelControl(_context, Orientation.HORIZONTAL, true);
		closed.addChild(panel(), ChildConstraint.percent(50), true, 50, DisplayUnit.PERCENT);
		closed.addChild(panel(), ChildConstraint.percent(50), true, 50, DisplayUnit.PERCENT);
		outer.addChild(closed, ChildConstraint.pixels(200));

		assertChild(outer, 0, 300, DisplayUnit.PIXEL, false);
		assertChild(outer, 1, 72, DisplayUnit.PIXEL, true);
	}

	/**
	 * A size a child requests applies while the request holds, and is not reported as the user's
	 * size; releasing it gives the pane the user's size back.
	 */
	public void testRequestedSizeIsTemporary() {
		List<Map<String, Float>> saved = new ArrayList<>();
		ReactSplitPanelControl split =
			new ReactSplitPanelControl(_context, Orientation.HORIZONTAL, true, saved::add, null);
		Collapsible rail = new Collapsible(_context);
		ReactTextControl detail = text();
		split.addChild(rail, ChildConstraint.percent(30));
		split.addChild(detail, ChildConstraint.percent(70));

		rail._container.requestSize(480, DisplayUnit.PIXEL);
		assertChild(split, 0, 480, DisplayUnit.PIXEL, false);

		// A drag while the request holds moves the request, the user's size stays.
		split.executeCommand(ReactSplitPanelControl.UPDATE_SIZES_COMMAND,
			Map.of(ReactSplitPanelControl.SIZES_ARG, Map.of(rail.getID(), 520, detail.getID(), 100)));
		assertChild(split, 0, 520, DisplayUnit.PIXEL, false);
		assertEquals("The requested size is not the user's.", 30f, saved.get(0).get(rail.getID()).floatValue(),
			0.001f);

		rail._container.releaseSize();
		assertChild(split, 0, 30, DisplayUnit.PERCENT, false);
	}

	/**
	 * A collapsed child keeps its collapsed size while it requests a size; it gets the requested size
	 * when it expands while the request holds, and the user's size after the request is released.
	 */
	public void testRequestAppliesOnlyWhileOpen() {
		ReactSplitPanelControl split = split();
		Collapsible rail = new Collapsible(_context);
		split.addChild(rail, ChildConstraint.pixels(280));
		split.addChild(text(), ChildConstraint.percent(100));

		rail._container.collapsed(48);
		rail._container.requestSize(400, DisplayUnit.PIXEL);
		assertChild(split, 0, 48, DisplayUnit.PIXEL, true);

		rail._container.expanded();
		assertChild(split, 0, 400, DisplayUnit.PIXEL, false);

		rail._container.releaseSize();
		assertChild(split, 0, 280, DisplayUnit.PIXEL, false);
	}

	/**
	 * A panel shown elsewhere leaves the layout: its pane is hidden and not reported as collapsed,
	 * and the remaining pane is the last open one. Coming back, the pane is laid out as before.
	 */
	public void testDetachedPanelLeavesTheLayout() {
		ReactSplitPanelControl split = split();
		ReactPanelControl first = panel();
		ReactPanelControl second = panel();
		split.addChild(first, ChildConstraint.percent(40));
		split.addChild(second, ChildConstraint.percent(60));

		first.setDetached(true);
		assertEquals("HIDDEN", state(first).get("expansionState"));
		assertHidden(split, 0, true);
		assertChild(split, 0, 40, DisplayUnit.PERCENT, false);
		second.executeCommand(TOGGLE_MINIMIZE, Map.of());
		assertEquals("The only shown panel stays open.", "NORMALIZED", state(second).get("expansionState"));

		first.setDetached(false);
		assertEquals("NORMALIZED", state(first).get("expansionState"));
		assertHidden(split, 0, false);
		assertChild(split, 0, 40, DisplayUnit.PERCENT, false);
		assertEquals("Leaving the layout is not remembered.", List.of(), _reported);
	}

	/**
	 * A split panel whose panels are all shown elsewhere leaves the layout of its own split panel and
	 * is hidden; it comes back with the first panel that comes back.
	 */
	public void testAllHiddenCascadesToOuterSplit() {
		ReactSplitPanelControl outer = new ReactSplitPanelControl(_context, Orientation.HORIZONTAL, true);
		ReactSplitPanelControl inner = new ReactSplitPanelControl(_context, Orientation.VERTICAL, true);
		ReactPanelControl a = panel();
		ReactPanelControl b = panel();
		inner.addChild(a, ChildConstraint.percent(50));
		inner.addChild(b, ChildConstraint.percent(50));
		outer.addChild(inner, ChildConstraint.pixels(400));
		outer.addChild(text(), ChildConstraint.percent(100));

		a.setDetached(true);
		assertHidden(outer, 0, false);
		b.setDetached(true);
		assertHidden(outer, 0, true);
		assertEquals(Boolean.TRUE, state(inner).get("hidden"));

		b.setDetached(false);
		assertHidden(outer, 0, false);
		assertNotSame(Boolean.TRUE, state(inner).get("hidden"));
		assertChild(outer, 0, 400, DisplayUnit.PIXEL, false);
	}

	/**
	 * A split panel whose shown panels are all minimized collapses in its own split panel, whatever
	 * the panels shown elsewhere.
	 */
	public void testCollapseIgnoresHiddenChildren() {
		ReactSplitPanelControl outer = new ReactSplitPanelControl(_context, Orientation.HORIZONTAL, true);
		ReactSplitPanelControl inner = new ReactSplitPanelControl(_context, Orientation.VERTICAL, true);
		ReactPanelControl a = panel();
		ReactPanelControl b = panel();
		inner.addChild(a, ChildConstraint.percent(50));
		inner.addChild(b, ChildConstraint.percent(50));
		outer.addChild(inner, ChildConstraint.pixels(400));
		outer.addChild(text(), ChildConstraint.percent(100));

		a.executeCommand(TOGGLE_MINIMIZE, Map.of());
		assertChild(outer, 0, 400, DisplayUnit.PIXEL, false);

		b.setDetached(true);
		assertChild(outer, 0, 36, DisplayUnit.PIXEL, true);

		b.setDetached(false);
		assertChild(outer, 0, 400, DisplayUnit.PIXEL, false);
	}

	/**
	 * The pop-out button is offered with a handler, which gets the size of the displayed panel; a
	 * minimized panel or one shown elsewhere is not popped out.
	 */
	public void testPopOutHandler() {
		ReactSplitPanelControl split = split();
		ReactPanelControl panel = panel();
		split.addChild(panel, ChildConstraint.percent(40));
		split.addChild(text(), ChildConstraint.percent(60));
		assertEquals(Boolean.FALSE, state(panel).get("showPopOut"));

		List<String> poppedOut = new ArrayList<>();
		panel.setPopOutHandler((width, height) -> poppedOut.add(width + "x" + height));
		assertEquals(Boolean.TRUE, state(panel).get("showPopOut"));

		panel.executeCommand(ReactPanelControl.POP_OUT_COMMAND,
			Map.of(ReactPanelControl.POP_OUT_WIDTH_ARG, 500.4, ReactPanelControl.POP_OUT_HEIGHT_ARG, 300));
		assertEquals(List.of("500x300"), poppedOut);

		panel.executeCommand(TOGGLE_MINIMIZE, Map.of());
		panel.executeCommand(ReactPanelControl.POP_OUT_COMMAND, Map.of());
		assertEquals("A minimized panel is not popped out.", 1, poppedOut.size());

		panel.executeCommand(TOGGLE_MINIMIZE, Map.of());
		panel.setDetached(true);
		panel.executeCommand(ReactPanelControl.POP_OUT_COMMAND, Map.of());
		assertEquals("A panel shown elsewhere is not popped out again.", 1, poppedOut.size());
	}

	private ReactSplitPanelControl split() {
		return new ReactSplitPanelControl(_context, Orientation.HORIZONTAL, true, null,
			(index, collapsed) -> _reported.add(index + ":" + collapsed));
	}

	private ReactTextControl text() {
		return new ReactTextControl(_context, "content");
	}

	private ReactPanelControl panel() {
		return new ReactPanelControl(_context, "title", text(), null, null, true, false, false);
	}

	private ReactPanelControl fixedPanel() {
		return new ReactPanelControl(_context, "title", text(), null, null, false, false, false);
	}

	private static void assertChild(ReactSplitPanelControl split, int index, float size, DisplayUnit unit,
			boolean collapsed) {
		Map<?, ?> child = (Map<?, ?>) ((List<?>) state(split).get("children")).get(index);
		assertEquals(size, ((Number) child.get("size")).floatValue(), 0.001f);
		assertEquals(unit.getExternalName(), child.get("unit"));
		assertEquals(Boolean.valueOf(collapsed), child.get("collapsed"));
	}

	private static void assertHidden(ReactSplitPanelControl split, int index, boolean hidden) {
		Map<?, ?> child = (Map<?, ?>) ((List<?>) state(split).get("children")).get(index);
		assertEquals(hidden, Boolean.TRUE.equals(child.get("hidden")));
	}

	private static Map<?, ?> state(ReactControl control) {
		try {
			return (Map<?, ?>) JSON.fromString(control.stateAsJSON());
		} catch (JSON.ParseException ex) {
			throw new AssertionError("The state sent to the client is not JSON.", ex);
		}
	}

	/**
	 * A control that knows of collapsing only through {@link CollapsibleChild}.
	 */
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
