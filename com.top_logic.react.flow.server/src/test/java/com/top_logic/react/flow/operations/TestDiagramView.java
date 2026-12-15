/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.react.flow.operations;

import junit.framework.TestCase;

import com.top_logic.react.flow.data.Diagram;
import com.top_logic.react.flow.data.Empty;
import com.top_logic.react.flow.operations.DiagramView.Section;

/**
 * Tests which section of a diagram the {@link DiagramView} decides to show.
 */
public class TestDiagramView extends TestCase {

	private static final double AREA_HEIGHT = 400;

	private DiagramView _view;

	private Diagram _diagram;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_view = new DiagramView();
		_diagram = diagram(800, 300);
	}

	/**
	 * A diagram that fits is shown unscaled, a wider or higher one is scaled down.
	 */
	public void testFitted() {
		assertSection(0, 0, 1000, 400, display(1000));
		assertSection(0, 0, 800, 800, display(400));

		_diagram = diagram(300, 800);
		assertSection(0, 0, 2000, 800, display(1000));
		assertTrue(_view.isFitted());
	}

	/**
	 * An untouched diagram is fitted with each size of its area, and comes back to 100 %.
	 */
	public void testFittedWithEachSize() {
		display(1294);
		assertSection(0, 0, 800, 800 * AREA_HEIGHT / 638, _view.fitAgain(_diagram, 638, AREA_HEIGHT));
		assertTrue(_view.isFitted());
		assertSection(0, 0, 1294, 400, _view.fitAgain(_diagram, 1294, AREA_HEIGHT));
	}

	/**
	 * A layout changing the size of an untouched diagram fits it, a layout keeping the size leaves
	 * the section alone.
	 */
	public void testFittedAfterLayout() {
		Section shown = display(1000);
		assertSame(shown, _view.afterLayout(_diagram, 1000, AREA_HEIGHT, shown));

		_diagram.getRoot().setWidth(2000);
		assertSection(0, 0, 2000, 800, _view.afterLayout(_diagram, 1000, AREA_HEIGHT, shown));
	}

	/**
	 * A zoomed section is stored and kept by a layout.
	 */
	public void testChosen() {
		display(1000);
		Section zoomed = new Section(50, 20, 500, 200);
		_view.sectionChanged(_diagram, 1000, AREA_HEIGHT, zoomed);
		assertFalse(_view.isFitted());
		assertSection(50, 20, 500, 200, stored());

		_diagram.getRoot().setWidth(2000);
		assertSame(zoomed, _view.afterLayout(_diagram, 1000, AREA_HEIGHT, zoomed));
	}

	/**
	 * A gesture that leaves the whole diagram shown chooses nothing, and one returning to the whole
	 * diagram gives up the chosen section, also the stored one.
	 */
	public void testBackToFitted() {
		Section fitted = display(400);
		_view.sectionChanged(_diagram, 400, AREA_HEIGHT, fitted);
		assertTrue(_view.isFitted());

		_view.sectionChanged(_diagram, 400, AREA_HEIGHT, new Section(0, 0, 400, 400));
		assertFalse("Unscaled, the diagram is cut off: the user has chosen that.", _view.isFitted());

		_view.sectionChanged(_diagram, 400, AREA_HEIGHT, new Section(0, 0, 800.01, 800));
		assertTrue("Rounding makes no difference.", _view.isFitted());
		assertSection(0, 0, 0, 0, stored());
	}

	/**
	 * A stored section is shown with the aspect ratio of the area, and counts as chosen.
	 */
	public void testStoredSection() {
		_diagram.setViewBoxX(10).setViewBoxY(20).setViewBoxWidth(500).setViewBoxHeight(100);
		assertSection(10, 20, 500, 200, display(1000));
		assertFalse(_view.isFitted());
	}

	/**
	 * A diagram replacing the displayed one is fitted, unless the shown section is to be kept.
	 */
	public void testReplaced() {
		display(1000);
		Section zoomed = new Section(50, 20, 500, 200);
		_view.sectionChanged(_diagram, 1000, AREA_HEIGHT, zoomed);

		_diagram = diagram(2000, 300);
		assertSection(50, 20, 500, 200, _view.display(_diagram, 1000, AREA_HEIGHT, zoomed, true));
		assertFalse("The section is still the one the user has chosen.", _view.isFitted());

		assertSection(0, 0, 2000, 800, _view.display(_diagram, 1000, AREA_HEIGHT, zoomed, false));
		assertTrue(_view.isFitted());
	}

	/**
	 * The kept section of an untouched diagram stays as it is, but the next size change fits the
	 * replacing diagram.
	 */
	public void testReplacedUntouched() {
		Section shown = display(1000);

		_diagram = diagram(2000, 300);
		assertSection(0, 0, 1000, 400, _view.display(_diagram, 1000, AREA_HEIGHT, shown, true));
		assertTrue(_view.isFitted());
		assertSection(0, 0, 2000, 1000, _view.fitAgain(_diagram, 800, AREA_HEIGHT));
	}

	/**
	 * A diagram with a fixed view is shown unscaled, however large it is.
	 */
	public void testFixedView() {
		_diagram = diagram(2000, 2000).setFixedView(true);
		assertSection(0, 0, 1000, 400, display(1000));
		assertSection(0, 0, 500, 400, _view.fitAgain(_diagram, 500, AREA_HEIGHT));
	}

	/**
	 * A diagram mounted without a size is fitted as soon as its area has one.
	 */
	public void testAreaWithoutSize() {
		assertSection(0, 0, 800, 300, _view.display(_diagram, 0, 0, null, false));
		assertSection(0, 0, 1000, 400, _view.fitAgain(_diagram, 1000, AREA_HEIGHT));
	}

	private Section display(double areaWidth) {
		return _view.display(_diagram, areaWidth, AREA_HEIGHT, null, false);
	}

	private Section stored() {
		return new Section(_diagram.getViewBoxX(), _diagram.getViewBoxY(), _diagram.getViewBoxWidth(),
			_diagram.getViewBoxHeight());
	}

	private static Diagram diagram(double width, double height) {
		Empty root = Empty.create();
		root.setWidth(width);
		root.setHeight(height);
		return Diagram.create().setRoot(root);
	}

	private static void assertSection(double x, double y, double width, double height, Section section) {
		assertEquals(x, section.getX(), 0.001);
		assertEquals(y, section.getY(), 0.001);
		assertEquals(width, section.getWidth(), 0.001);
		assertEquals(height, section.getHeight(), 0.001);
	}

}
