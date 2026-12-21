/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.react.flow.operations;

import com.top_logic.react.flow.data.Box;
import com.top_logic.react.flow.data.Diagram;

/**
 * Decides which section of a displayed {@link Diagram} is shown: the whole diagram fitted into its
 * area, or a section the user has chosen.
 *
 * <p>
 * A diagram is fitted until the user pans or zooms it to a section other than the fitted one. While
 * it is {@link #isFitted() fitted}, it is fitted again whenever the size of the area or of the
 * diagram changes. A chosen section is kept, until the user returns to the fitted one, e.g. by
 * zooming out completely.
 * </p>
 *
 * <p>
 * The view box stored in the {@link Diagram} is the chosen section. A fitted diagram has none (its
 * {@link Diagram#getViewBoxWidth() width} is zero).
 * </p>
 */
public class DiagramView {

	/** Difference in diagram units up to which a section counts as the fitted one. */
	private static final double TOLERANCE = 0.5;

	private boolean _chosen;

	/** The size of the diagram when its section was last decided. */
	private double _contentWidth, _contentHeight;

	/**
	 * A section of a diagram, in diagram units.
	 */
	public static final class Section {

		private final double _x, _y, _width, _height;

		/**
		 * Creates a {@link Section}.
		 */
		public Section(double x, double y, double width, double height) {
			_x = x;
			_y = y;
			_width = width;
			_height = height;
		}

		/** The left edge of this section. */
		public double getX() {
			return _x;
		}

		/** The upper edge of this section. */
		public double getY() {
			return _y;
		}

		/** The width of this section. */
		public double getWidth() {
			return _width;
		}

		/** The height of this section. */
		public double getHeight() {
			return _height;
		}

		private boolean isSame(Section other) {
			return same(_x, other._x) && same(_y, other._y) && same(_width, other._width)
				&& same(_height, other._height);
		}

		private static boolean same(double a, double b) {
			return Math.abs(a - b) < TOLERANCE;
		}

		@Override
		public String toString() {
			return _x + " " + _y + " " + _width + " " + _height;
		}
	}

	/**
	 * Whether the whole diagram is kept fitted into its area, since the user has not chosen a
	 * section.
	 */
	public boolean isFitted() {
		return !_chosen;
	}

	/**
	 * Decides the section of a diagram that is displayed instead of the one displayed so far, or as
	 * the first one.
	 *
	 * <p>
	 * A diagram with a stored view box is shown in the section chosen by the user: the one shown so
	 * far, or the stored one, if nothing was shown. Any other diagram is fitted. A replaced diagram
	 * asking to keep the shown section is shown exactly there; whether that section is a chosen one
	 * does not change by the replacement.
	 * </p>
	 *
	 * @param diagram
	 *        The diagram to display, laid out for the given area.
	 * @param areaWidth
	 *        The width of the area the diagram is displayed in, zero if it is not displayed yet.
	 * @param areaHeight
	 *        The height of the area.
	 * @param shown
	 *        The section shown so far, <code>null</code> if nothing was shown.
	 * @param keepShown
	 *        Whether to keep the section shown so far, which then is not <code>null</code>.
	 */
	public Section display(Diagram diagram, double areaWidth, double areaHeight, Section shown, boolean keepShown) {
		rememberSize(diagram);
		if (areaWidth <= 0 || areaHeight <= 0) {
			// The first size of the area decides.
			return new Section(0, 0, Math.max(1, _contentWidth), Math.max(1, _contentHeight));
		}
		if (diagram.isFixedView()) {
			return fit(diagram, areaWidth, areaHeight);
		}

		if (!keepShown) {
			_chosen = diagram.getViewBoxWidth() > 0 && diagram.getViewBoxHeight() > 0;
			if (!_chosen) {
				return fit(diagram, areaWidth, areaHeight);
			}
		}

		Section kept = shown != null ? shown
			: new Section(diagram.getViewBoxX(), diagram.getViewBoxY(), diagram.getViewBoxWidth(),
				diagram.getViewBoxHeight());
		// The browser would shrink the drawing to fit a different aspect ratio.
		return new Section(kept.getX(), kept.getY(), kept.getWidth(), kept.getWidth() * areaHeight / areaWidth);
	}

	/**
	 * Fits the diagram into its area, after the size of the area has changed.
	 *
	 * @param diagram
	 *        The displayed diagram, laid out for the given area.
	 */
	public Section fitAgain(Diagram diagram, double areaWidth, double areaHeight) {
		_chosen = false;
		rememberSize(diagram);
		return fit(diagram, areaWidth, areaHeight);
	}

	/**
	 * Decides the section after the diagram was laid out again within an area of the same size.
	 *
	 * @param diagram
	 *        The displayed diagram, laid out for the given area.
	 * @param shown
	 *        The section shown so far.
	 * @return The fitted section, if the diagram is {@link #isFitted() fitted} and has another size,
	 *         otherwise the section shown so far.
	 */
	public Section afterLayout(Diagram diagram, double areaWidth, double areaHeight, Section shown) {
		double widthBefore = _contentWidth;
		double heightBefore = _contentHeight;
		rememberSize(diagram);
		boolean resized = widthBefore != _contentWidth || heightBefore != _contentHeight;
		if (_chosen || !resized || areaWidth <= 0 || areaHeight <= 0) {
			return shown;
		}
		return fit(diagram, areaWidth, areaHeight);
	}

	/**
	 * Decides whether the section shown after panning or zooming is a chosen one, and stores it as
	 * view box of the diagram in this case.
	 *
	 * @param diagram
	 *        The displayed diagram.
	 * @param shown
	 *        The section shown now.
	 */
	public void sectionChanged(Diagram diagram, double areaWidth, double areaHeight, Section shown) {
		_chosen = !shown.isSame(fit(diagram, areaWidth, areaHeight));

		Section stored = _chosen ? shown : new Section(0, 0, 0, 0);
		diagram.setViewBoxX(stored.getX());
		diagram.setViewBoxY(stored.getY());
		diagram.setViewBoxWidth(stored.getWidth());
		diagram.setViewBoxHeight(stored.getHeight());
	}

	private void rememberSize(Diagram diagram) {
		Box root = diagram.getRoot();
		_contentWidth = root.getWidth();
		_contentHeight = root.getHeight();
	}

	/**
	 * The section showing the whole diagram in an area of the given size, never scaled above 100 %.
	 *
	 * <p>
	 * A {@link Diagram#isFixedView() fixed} diagram is shown unscaled.
	 * </p>
	 */
	private static Section fit(Diagram diagram, double areaWidth, double areaHeight) {
		double contentWidth = diagram.getRoot().getWidth();
		double contentHeight = diagram.getRoot().getHeight();
		if (diagram.isFixedView() || contentWidth <= 0 || contentHeight <= 0) {
			return new Section(0, 0, areaWidth, areaHeight);
		}
		double scale = Math.max(1, Math.max(contentWidth / areaWidth, contentHeight / areaHeight));
		return new Section(0, 0, areaWidth * scale, areaHeight * scale);
	}

}
