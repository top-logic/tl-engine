/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.graphic.flow.operations.tree;

import com.top_logic.graphic.flow.data.Box;
import com.top_logic.graphic.flow.data.DiagramDirection;
import com.top_logic.graphic.blocks.svg.SvgWriter;

/**
 * Mapping between the logical frame of a tree layout and the physical coordinates of the drawing.
 *
 * <p>
 * The tree layout algorithm ({@link TreeRenderInfo}) computes all positions in a logical frame that
 * is formulated for {@link DiagramDirection#LTR}: the logical X axis (main axis) runs along the
 * depth of the tree from a parent to its children, the logical Y axis (cross axis) runs across it
 * along the siblings. This class translates between this frame and the physical coordinates of the
 * {@link DiagramDirection} of the layout:
 * </p>
 *
 * <ul>
 * <li>{@link DiagramDirection#LTR}: logical and physical coordinates are identical.</li>
 * <li>{@link DiagramDirection#RTL}: the main axis is mirrored.</li>
 * <li>{@link DiagramDirection#TOPDOWN}: the frame is mirrored at the diagonal; the main axis is the
 * physical Y axis, the cross axis the physical X axis. The width and the height of a box swap their
 * roles.</li>
 * <li>{@link DiagramDirection#BOTTOMUP}: like {@link DiagramDirection#TOPDOWN} with the main axis
 * mirrored.</li>
 * </ul>
 *
 * <p>
 * The cross axis is never mirrored. Only positions are mapped: the contents of the nodes and the
 * decorations of the connections are placed, never rotated or mirrored.
 * </p>
 *
 * <p>
 * Mirroring the main axis needs the logical extent of the layout along the main axis, which is only
 * known after the layout is computed ({@link #setExtent(double, double)}). Positions are therefore
 * mapped to the physical frame only after the layout is complete.
 * </p>
 */
public class TreeOrientation {

	private final boolean _transposed;

	private final boolean _mirrored;

	private double _extentX;

	private double _extentY;

	/**
	 * Creates a {@link TreeOrientation}.
	 *
	 * @param direction
	 *        The direction of the layout, {@code null} for {@link DiagramDirection#LTR}.
	 */
	public TreeOrientation(DiagramDirection direction) {
		DiagramDirection actual = direction == null ? DiagramDirection.LTR : direction;
		_transposed = actual == DiagramDirection.TOPDOWN || actual == DiagramDirection.BOTTOMUP;
		_mirrored = actual == DiagramDirection.RTL || actual == DiagramDirection.BOTTOMUP;
	}

	/**
	 * Sets the extent of the complete layout in the logical frame.
	 *
	 * @param extentX
	 *        The logical width of the layout (along the main axis).
	 * @param extentY
	 *        The logical height of the layout (along the cross axis).
	 */
	public void setExtent(double extentX, double extentY) {
		_extentX = extentX;
		_extentY = extentY;
	}

	/**
	 * The physical width of the complete layout.
	 *
	 * @see #setExtent(double, double)
	 */
	public double getPhysicalWidth() {
		return _transposed ? _extentY : _extentX;
	}

	/**
	 * The physical height of the complete layout.
	 *
	 * @see #setExtent(double, double)
	 */
	public double getPhysicalHeight() {
		return _transposed ? _extentX : _extentY;
	}

	/**
	 * The extent of the given box along the logical X axis (the main axis).
	 */
	public double width(Box box) {
		return _transposed ? box.getHeight() : box.getWidth();
	}

	/**
	 * The extent of the given box along the logical Y axis (the cross axis).
	 */
	public double height(Box box) {
		return _transposed ? box.getWidth() : box.getHeight();
	}

	/**
	 * The logical X coordinate of the given anchor relative to the logical start of the node box
	 * that contains it.
	 *
	 * @param node
	 *        The node box, laid out with its origin at {@code (0, 0)}.
	 * @param anchor
	 *        A box within the node (or the node itself), in the node's coordinates.
	 */
	public double anchorX(Box node, Box anchor) {
		if (_transposed) {
			return _mirrored ? node.getHeight() - anchor.getY() - anchor.getHeight() : anchor.getY();
		} else {
			return _mirrored ? node.getWidth() - anchor.getX() - anchor.getWidth() : anchor.getX();
		}
	}

	/**
	 * The logical Y coordinate of the given anchor relative to the logical start of the node box
	 * that contains it.
	 *
	 * @see #anchorX(Box, Box)
	 */
	public double anchorY(Box anchor) {
		return _transposed ? anchor.getX() : anchor.getY();
	}

	/**
	 * Maps a coordinate along the main axis between the logical and the physical frame.
	 *
	 * <p>
	 * The result is the physical X coordinate for {@link DiagramDirection#LTR} and
	 * {@link DiagramDirection#RTL}, and the physical Y coordinate for
	 * {@link DiagramDirection#TOPDOWN} and {@link DiagramDirection#BOTTOMUP}. The mapping is its own
	 * inverse: applied to a physical coordinate along the main axis, it returns the logical one.
	 * </p>
	 */
	public double main(double x) {
		return _mirrored ? _extentX - x : x;
	}

	/**
	 * The physical X coordinate of the logical point {@code (x, y)}.
	 */
	public double x(double x, double y) {
		return _transposed ? y : main(x);
	}

	/**
	 * The physical Y coordinate of the logical point {@code (x, y)}.
	 */
	public double y(double x, double y) {
		return _transposed ? main(x) : y;
	}

	/**
	 * The physical X coordinate of the left edge of a logical rectangle.
	 *
	 * @param x
	 *        The logical X coordinate of the rectangle.
	 * @param y
	 *        The logical Y coordinate of the rectangle.
	 * @param width
	 *        The logical width of the rectangle (along the main axis).
	 */
	public double boxX(double x, double y, double width) {
		if (_transposed) {
			return y;
		}
		return _mirrored ? _extentX - x - width : x;
	}

	/**
	 * The physical Y coordinate of the top edge of a logical rectangle.
	 *
	 * @see #boxX(double, double, double)
	 */
	public double boxY(double x, double y, double width) {
		if (_transposed) {
			return _mirrored ? _extentX - x - width : x;
		}
		return y;
	}

	/**
	 * The physical X coordinate of the given node's box.
	 */
	public double nodeX(TreeNode node) {
		return boxX(node.getX(), node.getY(), node.getWidth());
	}

	/**
	 * The physical Y coordinate of the given node's box.
	 */
	public double nodeY(TreeNode node) {
		return boxY(node.getX(), node.getY(), node.getWidth());
	}

	/**
	 * The physical X component of a direction along the logical X axis.
	 *
	 * @param direction
	 *        {@code 1} for the direction from a parent to its children, {@code -1} for the
	 *        opposite direction.
	 */
	public double directionX(double direction) {
		return _transposed ? 0 : (_mirrored ? -direction : direction);
	}

	/**
	 * The physical Y component of a direction along the logical X axis.
	 *
	 * @see #directionX(double)
	 */
	public double directionY(double direction) {
		return _transposed ? (_mirrored ? -direction : direction) : 0;
	}

	/**
	 * Starts a new sub-path at the logical point {@code (x, y)}.
	 */
	public void moveTo(SvgWriter out, double x, double y) {
		out.moveToAbs(x(x, y), y(x, y));
	}

	/**
	 * Draws a line along the main axis to the logical X coordinate {@code x}.
	 */
	public void lineToX(SvgWriter out, double x) {
		if (_transposed) {
			out.lineToVerticalAbs(main(x));
		} else {
			out.lineToHorizontalAbs(main(x));
		}
	}

	/**
	 * Draws a line along the cross axis to the logical Y coordinate {@code y}.
	 */
	public void lineToY(SvgWriter out, double y) {
		if (_transposed) {
			out.lineToHorizontalAbs(y);
		} else {
			out.lineToVerticalAbs(y);
		}
	}

}
