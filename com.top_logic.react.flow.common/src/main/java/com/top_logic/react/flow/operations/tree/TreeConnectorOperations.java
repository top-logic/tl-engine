/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.react.flow.operations.tree;

import com.top_logic.react.flow.svg.SvgWriter;
import com.top_logic.react.flow.data.TreeConnector;
import com.top_logic.react.flow.data.TreeLayout;
import com.top_logic.react.flow.operations.WidgetOperations;
import com.top_logic.react.flow.data.Widget;

/**
 * Custom operations defined on a {@link TreeConnector}.
 */
public interface TreeConnectorOperations extends WidgetOperations {

	/**
	 * The visual radius, when the connector is shown.
	 */
	double RADIUS = 4.5;

	/**
	 * The visual diameter, when the connector is shown.
	 */
	double DIAMETER = 2 * RADIUS;

	@Override
	TreeConnector self();

	@Override
	default Widget container() {
		return self().getConnection();
	}

	/**
	 * Whether this the connector on the parent-side of the connection.
	 */
	default boolean isParent() {
		return self().getConnection().getParent() == this;
	}

	/**
	 * The logical X coordinate, where this connector connects to its anchor.
	 *
	 * <p>
	 * The connection leaves the anchor of a parent at its logical end edge and enters the anchor
	 * of a child at its logical start edge, see {@link TreeOrientation}.
	 * </p>
	 */
	default double getLogicalX() {
		TreeNode node = treeNode();
		double x = node.getX() + node.getAnchorX();
		return isParent() ? x + node.getAnchorWidth() : x;
	}

	/**
	 * The logical Y coordinate, where this connector connects to its anchor.
	 *
	 * <p>
	 * The {@link TreeConnector#getConnectPosition() connect position} is measured along the anchor
	 * edge across the main axis of the layout.
	 * </p>
	 */
	default double getLogicalY() {
		TreeNode node = treeNode();
		return node.getY() + node.getAnchorY() + self().getConnectPosition() * node.getAnchorHeight();
	}

	/**
	 * The physical X coordinate, where this connector connects to its anchor.
	 */
	default double getX() {
		return orientation().x(getLogicalX(), getLogicalY());
	}

	/**
	 * The physical Y coordinate, where this connector connects to its anchor.
	 */
	default double getY() {
		return orientation().y(getLogicalX(), getLogicalY());
	}

	/**
	 * The node of the tree layout that contains this connector's anchor.
	 */
	default TreeNode treeNode() {
		return treeLayout().treeInfo().getNodeForAnchor(self().getAnchor());
	}

	/**
	 * The mapping between the logical frame of the tree layout and the physical coordinates.
	 */
	default TreeOrientation orientation() {
		return treeLayout().treeInfo().getOrientation();
	}

	/**
	 * The tree layout of this connector's connection.
	 */
	default TreeLayout treeLayout() {
		return self().getConnection().getOwner();
	}

	@Override
	default void draw(SvgWriter out) {
		double x = getX();
		double y = getY();

		out.beginRect(x - RADIUS, y - RADIUS, DIAMETER, DIAMETER);
		out.setStroke("black");
		out.setFill("none");
		out.setStrokeWidth(1);
		out.endRect();
	}

}
