/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.graphic.flow.operations.tree;

import java.util.ArrayList;
import java.util.List;

import com.top_logic.graphic.flow.data.Box;

/**
 * Temporary object that contains information for computing a tree layout.
 *
 * <p>
 * Position and size of a node are given in the logical frame of the layout, see
 * {@link TreeOrientation}: the logical X axis runs from a parent to its children, the logical Y axis
 * across the siblings.
 * </p>
 */
public class TreeNode {

	private final Box _box;

	private final TreeOrientation _orientation;

	private Box _anchor;

	private TreeNode _parent;

	private final List<TreeNode> _children = new ArrayList<>();

	private double _offsetX;

	private double _offsetY;

	/**
	 * X coordinate of an explicit bus override for this node's outgoing connections, or
	 * {@link Double#NaN} if no override is set.
	 *
	 * <p>Used by the row-wise sub-grid: a sub-grid child whose own children are rendered to the
	 * right of the surrounding sub-grid (at the parent's {@code postGridX}) has its bus routed at
	 * the parent's {@code childBusX} rather than the natural mid-x between this node and its
	 * children. Without the override the bus would land in the middle of the surrounding sub-grid
	 * and clash with sibling sub-grid nodes.
	 */
	private double _busXOverride = Double.NaN;

	/**
	 * Number of raster columns this node's subtree starts further out than its siblings without
	 * an offset.
	 *
	 * @see #getColumnOffset()
	 */
	private int _columnOffset;

	/**
	 * Creates a {@link TreeNode}.
	 *
	 * @param node
	 *        The box that represents one node in a tree layout.
	 * @param orientation
	 *        The mapping between the logical frame of the layout and the box's physical
	 *        coordinates.
	 */
	public TreeNode(Box node, TreeOrientation orientation) {
		_box = node;
		_anchor = node;
		_orientation = orientation;
	}

	/**
	 * The top-level box that represents a node in a tree layout.
	 */
	public Box getBox() {
		return _box;
	}

	/**
	 * A box that is contained in the top-level node's {@link #getBox()}
	 */
	public Box getAnchor() {
		return _anchor;
	}

	/**
	 * @see #getAnchor()
	 */
	public void setAnchor(Box anchor) {
		_anchor = anchor;
	}

	/**
	 * The extent of the node's box along the logical X axis (from a parent to its children).
	 */
	public double getWidth() {
		return _orientation.width(_box);
	}

	/**
	 * The extent of the node's box along the logical Y axis (across the siblings).
	 */
	public double getHeight() {
		return _orientation.height(_box);
	}

	/**
	 * The logical X coordinate of the {@link #getAnchor() anchor} relative to the node's
	 * {@link #getX()}.
	 */
	public double getAnchorX() {
		return _orientation.anchorX(_box, _anchor);
	}

	/**
	 * The logical Y coordinate of the {@link #getAnchor() anchor} relative to the node's
	 * {@link #getY()}.
	 */
	public double getAnchorY() {
		return _orientation.anchorY(_anchor);
	}

	/**
	 * The extent of the {@link #getAnchor() anchor} along the logical X axis.
	 */
	public double getAnchorWidth() {
		return _orientation.width(_anchor);
	}

	/**
	 * The extent of the {@link #getAnchor() anchor} along the logical Y axis.
	 */
	public double getAnchorHeight() {
		return _orientation.height(_anchor);
	}

	/**
	 * The parent tree node.
	 */
	public TreeNode getParent() {
		return _parent;
	}

	/**
	 * @see #getParent()
	 */
	public void setParent(TreeNode parent) {
		if (_parent != null) {
			throw new IllegalStateException("Node '" + _box + "' must not have more than one parent: "
				+ _parent.getBox() + " and " + parent.getBox());
		}
		_parent = parent;
	}

	/**
	 * The children nodes of this node.
	 */
	public List<TreeNode> getChildren() {
		return _children;
	}

	/**
	 * @see #getChildren()
	 */
	public void addChild(TreeNode child) {
		_children.add(child);
	}

	/**
	 * The logical X coordinate of this node (defined by the tree layout algorithm).
	 *
	 * @see TreeOrientation#nodeX(TreeNode)
	 */
	public double getX() {
		return _offsetX;
	}

	/**
	 * @see #getX()
	 */
	public void setX(double offsetX) {
		_offsetX = offsetX;
	}

	/**
	 * The logical Y coordinate of this node (defined by the tree layout algorithm).
	 *
	 * @see TreeOrientation#nodeY(TreeNode)
	 */
	public double getY() {
		return _offsetY;
	}

	/**
	 * @see #getY()
	 */
	public void setY(double offsetY) {
		_offsetY = offsetY;
	}

	/**
	 * The logical Y coordinate of the bottom border of this node.
	 */
	public double getBottom() {
		return getY() + getHeight();
	}

	/**
	 * @see #getBusXOverride()
	 */
	public boolean hasBusXOverride() {
		return !Double.isNaN(_busXOverride);
	}

	/**
	 * Logical X coordinate of an explicit bus override for this node's outgoing connections, or
	 * {@link Double#NaN} if no override is set.
	 *
	 * @see #hasBusXOverride()
	 */
	public double getBusXOverride() {
		return _busXOverride;
	}

	/**
	 * @see #getBusXOverride()
	 */
	public void setBusXOverride(double busXOverride) {
		_busXOverride = busXOverride;
	}

	/**
	 * Number of raster columns this node (and its subtree) starts further out than a sibling
	 * without an offset.
	 *
	 * <p>
	 * Taken from {@link com.top_logic.graphic.flow.data.TreeConnection#getColumnOffset()} of the
	 * connection from the parent to this node. The connection line from the parent's bus to this
	 * node is extended accordingly.
	 * </p>
	 */
	public int getColumnOffset() {
		return _columnOffset;
	}

	/**
	 * @see #getColumnOffset()
	 */
	public void setColumnOffset(int columnOffset) {
		_columnOffset = columnOffset;
	}

}
