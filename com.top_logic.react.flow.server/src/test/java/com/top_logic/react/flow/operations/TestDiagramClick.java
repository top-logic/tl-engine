/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.react.flow.operations;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import junit.framework.TestCase;

import com.top_logic.react.flow.data.ClickTarget;
import com.top_logic.react.flow.data.Diagram;
import com.top_logic.react.flow.data.GraphEdge;
import com.top_logic.react.flow.data.MouseButton;
import com.top_logic.react.flow.data.SelectableBox;
import com.top_logic.react.flow.data.Text;
import com.top_logic.react.flow.data.Widget;
import com.top_logic.react.flow.svg.event.SVGClickEvent;

/**
 * Tests what a click on a {@link Diagram} selects and which {@link ClickTarget} it triggers.
 */
public class TestDiagramClick extends TestCase {

	private static final Text CONTENT = Text.create();

	private final Diagram _diagram = Diagram.create();

	/** What the diagram reported, with the selection at that time. */
	private final List<String> _clicks = new ArrayList<>();

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_diagram.setContext((target, buttons) -> _clicks
			.add(target.getCssClass() + ":" + buttons + ":" + cssClasses(_diagram.getSelection())));
	}

	/** A click selects first and triggers the click target then, whichever of the two is the inner one. */
	public void testSelectsAndTriggers() {
		SelectableBox node = node("n");
		ClickTarget target = target("t");
		for (List<Widget> elements : List.of(List.<Widget> of(CONTENT, target, node), List.<Widget> of(CONTENT, node, target))) {
			_diagram.setSelection(new ArrayList<>());
			node.setSelected(false);
			_clicks.clear();

			Click click = click(false, elements);
			assertEquals(List.of("t:[LEFT]:[n]"), _clicks);
			assertTrue(node.isSelected());
			assertTrue(click._stopped);
		}
	}

	/** The innermost element that can be selected and the innermost active click target react. */
	public void testInnermost() {
		ClickTarget inactive = target("inactive").setActive(false);
		ClickTarget right = target("right").setButtons(Arrays.asList(MouseButton.RIGHT));
		GraphEdge edge = GraphEdge.create().setCssClass("edge");
		click(false, List.of(inactive, right, target("t1"), edge, node("n1"), target("t2"), node("n2")));
		assertEquals(List.of("t1:[LEFT]:[n1]"), _clicks);

		_clicks.clear();
		edge.setSelectable(true);
		click(false, List.of(target("label"), edge));
		assertEquals(List.of("label:[LEFT]:[edge]"), _clicks);
	}

	/** A click target that is not active behaves as if it was not there. */
	public void testInactive() {
		ClickTarget inactive = target("t").setActive(false);
		click(false, List.of(inactive, node("n")));
		assertEquals("[n]", cssClasses(_diagram.getSelection()));

		click(false, List.of(inactive));
		assertEquals("The empty area is clicked.", "[]", cssClasses(_diagram.getSelection()));
		doubleClick(List.of(target("d").setDoubleClick(true).setActive(false)));
		assertEquals(List.of(), _clicks);
	}

	/** A click on a click target outside of any element that can be selected keeps the selection. */
	public void testTargetWithoutNode() {
		click(false, List.of(node("n")));
		click(false, List.of(target("t")));
		assertEquals(List.of("t:[LEFT]:[n]"), _clicks);
		assertEquals("[n]", cssClasses(_diagram.getSelection()));
	}

	/** A click with a modifier key changes the selection only. */
	public void testModifierSelectsOnly() {
		_diagram.setMultiSelect(true);
		SelectableBox n1 = node("n1");
		click(false, List.of(n1));
		click(true, List.of(target("t"), node("n2")));
		assertEquals("[n1, n2]", cssClasses(_diagram.getSelection()));
		assertTrue(_diagram.isIncrementalSelection());

		click(true, List.of(target("t"), n1));
		assertEquals("[n2]", cssClasses(_diagram.getSelection()));
		assertFalse(n1.isSelected());

		Click shift = new Click(List.of(target("t"), n1));
		shift._shift = true;
		_diagram.onClick(shift);
		assertEquals("[n2, n1]", cssClasses(_diagram.getSelection()));
		assertEquals(List.of(), _clicks);
	}

	/** The clicks of a double click select, the double click triggers. */
	public void testDoubleClick() {
		ClickTarget target = target("t").setDoubleClick(true);
		SelectableBox node = node("n");
		click(false, List.of(target, node));
		assertEquals("[n]", cssClasses(_diagram.getSelection()));
		assertEquals("Not by a single click.", List.of(), _clicks);

		doubleClick(List.of(target("single"), target, node));
		assertEquals(List.of("t:[LEFT]:[n]"), _clicks);
	}

	private static String cssClasses(List<? extends Widget> widgets) {
		return widgets.stream().map(Widget::getCssClass).toList().toString();
	}

	private static SelectableBox node(String name) {
		return SelectableBox.create().setCssClass(name);
	}

	private static ClickTarget target(String name) {
		return ClickTarget.create().setCssClass(name);
	}

	private Click click(boolean ctrl, List<Widget> elements) {
		Click result = new Click(elements);
		result._ctrl = ctrl;
		_diagram.onClick(result);
		return result;
	}

	private void doubleClick(List<Widget> elements) {
		_diagram.onDoubleClick(new Click(elements));
	}

	/** A click with the left button on the given elements, the innermost first. */
	private static class Click implements SVGClickEvent {

		private final List<Widget> _elements;

		boolean _ctrl;

		boolean _shift;

		boolean _stopped;

		Click(List<Widget> elements) {
			_elements = elements;
		}

		@Override
		public List<Widget> getElements() {
			return _elements;
		}

		@Override
		public boolean getButton(com.top_logic.react.flow.svg.event.MouseButton button) {
			return button == com.top_logic.react.flow.svg.event.MouseButton.LEFT;
		}

		@Override
		public boolean isCtrlKey() {
			return _ctrl;
		}

		@Override
		public boolean isShiftKey() {
			return _shift;
		}

		@Override
		public boolean isAltKey() {
			return false;
		}

		@Override
		public boolean isMetaKey() {
			return false;
		}

		@Override
		public double getOffsetX() {
			return 0;
		}

		@Override
		public double getOffsetY() {
			return 0;
		}

		@Override
		public Object getSender() {
			return null;
		}

		@Override
		public void stopPropagation() {
			_stopped = true;
		}

		@Override
		public void preventDefault() {
			// Ignore.
		}
	}

}
