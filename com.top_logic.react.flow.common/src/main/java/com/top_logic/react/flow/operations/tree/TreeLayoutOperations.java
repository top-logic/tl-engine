/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.react.flow.operations.tree;

import java.util.List;

import com.top_logic.react.flow.svg.RenderContext;
import com.top_logic.react.flow.svg.SvgWriter;
import com.top_logic.react.flow.data.DiagramDirection;
import com.top_logic.react.flow.data.TreeConnection;
import com.top_logic.react.flow.data.TreeLayout;
import com.top_logic.react.flow.operations.layout.FloatingLayoutOperations;
import com.top_logic.react.flow.operations.tree.TreeRenderInfo.GridInfo;

/**
 * Operations for a {@link TreeLayout}.
 * 
 * <p>
 * A tree layout in {@link DiagramDirection#LTR} direction looks like in the following picture:
 * </p>
 * 
 * <pre>
 * <code>
 *            bar   +-----+
 *             +--->| C1  |
 *             |    +-----+
 *  +-----+    |
 *  | P   | ---+        +-----+
 *  +-----+    +------->| C2  |
 *             |        +-----+
 *             |        
 *             | 
 *             |  +-----+      
 *             +->| C3  |      
 *                +-----+
 * </code>
 * </pre>
 *
 * <p>
 * In the other directions of {@link TreeLayout#getDirection()}, the layout is the same picture
 * mirrored ({@link DiagramDirection#RTL}), mirrored at the diagonal
 * ({@link DiagramDirection#TOPDOWN}) or both ({@link DiagramDirection#BOTTOMUP}), see
 * {@link TreeOrientation}. The contents of the nodes are placed, not rotated or mirrored.
 * </p>
 */
public interface TreeLayoutOperations extends FloatingLayoutOperations {

	@Override
	TreeLayout self();

	@Override
	default void computeIntrinsicSize(RenderContext context, double offsetX, double offsetY,
			double availableWidth, double availableHeight) {
		FloatingLayoutOperations.super.computeIntrinsicSize(context, offsetX, offsetY,
				availableWidth, availableHeight);

		for (TreeConnection connection : self().getConnections()) {
			connection.layout(context);
		}

		TreeRenderInfo renderInfo =
			new TreeRenderInfo(
				self().isCompact(), self().getGapX(), self().getSibblingGapY(), self().getSubtreeGapY(),
				self().getParentAlign(), self().getParentOffset(), self().getChildSplitThreshold(),
				self().isRowWise(), self().getSubGridCols(), self().getSubGridStartCol(),
				self().getBridgeGapY(), self().getColumnAlign(), self().getDirection(),
				self().getNodes(), self().getConnections());
		self().setRenderInfo(renderInfo);

		renderInfo.computeLayout(context);

		TreeOrientation orientation = renderInfo.getOrientation();
		self().setWidth(orientation.getPhysicalWidth());
		self().setHeight(orientation.getPhysicalHeight());
	}

	@Override
	default void distributeSize(RenderContext context, double offsetX, double offsetY, double width, double height) {
		self().setX(offsetX);
		self().setY(offsetY);
		self().setWidth(width);
		self().setHeight(height);

		TreeRenderInfo info = treeInfo();

		// Note: The tree nodes have already their size assigned during the layout computation.
		// The bar position is resolved in the logical frame of the layout and stored as physical
		// coordinate along the main axis. Resolution (priority order):
		// 1. If the parent has a sub-grid GridInfo, use the bar X for the specific child (per
		// sub-column for column-wise, single shared main bus for row-wise).
		// 2. Else if the parent has a bus-X override (set when it is a sub-grid child of a row-wise
		// parent and has its own subtree → its bus must be routed at the surrounding parent's
		// childBusX, not in the middle of its own sub-grid slot).
		// 3. Else the natural linear bar sits gapX/2 to the right of the parent's right edge —
		// the entry stub may be longer than gapX/2 to make room for edge decorations, but the
		// parent-side gap stays constant.
		for (TreeConnection connection : self().getConnections()) {
			TreeNode parentNode = info.getNodeForAnchor(connection.getParent().getAnchor());
			TreeNode childNode = info.getNodeForAnchor(connection.getChild().getAnchor());

			GridInfo gi = info.getGridInfo(parentNode);
			double barX;
			if (gi != null) {
				barX = gi.getBarPositionFor(childNode);
			} else if (parentNode.hasBusXOverride()) {
				barX = parentNode.getBusXOverride();
			} else {
				barX = parentNode.getX() + parentNode.getWidth() + self().getGapX() / 2;
			}

			connection.setBarPosition(info.getOrientation().main(barX));
		}
	}

	@Override
	default void drawContents(SvgWriter out) {
		TreeRenderInfo info = treeInfo();
		TreeOrientation orientation = info.getOrientation();

		for (TreeNode node : info.getNodes()) {
			out.beginGroup();
			out.translate(orientation.nodeX(node), orientation.nodeY(node));

			out.write(node.getBox());

			out.endGroup();
		}

		// Draw central bus structure for grid-mode parents (primary bus, bottom bridge, follow-up
		// column buses). Per-connection drawing then only adds the horizontal stub from the
		// relevant sub-column bus into the child's left edge.
		for (TreeNode parent : info.getNodes()) {
			GridInfo gi = info.getGridInfo(parent);
			if (gi != null) {
				drawGridBuses(out, parent, gi);
			}
		}

		for (TreeConnection connection : self().getConnections()) {
			out.write(connection);
		}
	}

	/**
	 * Dispatches to the kind-specific bus rendering for a sub-grid parent.
	 */
	default void drawGridBuses(SvgWriter out, TreeNode parent, GridInfo gi) {
		switch (gi.getKind()) {
			case COLUMN_WISE:
				drawGridBusesColumnWise(out, parent, gi);
				break;
			case ROW_WISE:
				drawGridBusesRowWise(out, parent, gi);
				break;
		}
	}

	/**
	 * Draws the central bus structure for a column-wise sub-grid parent: the parent → primary
	 * bus segment, the primary bus down to the bottom bridge, the bottom bridge across all
	 * sub-column buses, and each follow-up sub-column's vertical bus.
	 */
	default void drawGridBusesColumnWise(SvgWriter out, TreeNode parent, GridInfo gi) {
		TreeOrientation orientation = treeInfo().getOrientation();
		double parentRight = parent.getX() + parent.getAnchorX() + parent.getAnchorWidth();
		double parentMidY = anchorMidY(parent);

		double[] busX = gi.getBusX();
		double bridgeY = gi.getBridgeY();
		int colCount = gi.getColCount();
		List<List<TreeNode>> cols = gi.getCols();

		// Primary column: parent → primary bus, primary bus from top connection (or parentMidY)
		// down to the bottom bridge.
		List<TreeNode> primary = cols.get(0);
		double primaryFirstMidY = anchorMidY(primary.get(0));
		double primaryTopY = Math.min(parentMidY, primaryFirstMidY);

		out.beginPath();
		out.setStrokeWidth(self().getThickness());
		out.setStroke(self().getStrokeStyle());
		out.setFill("none");
		out.beginData();
		// Parent → primary bus.
		orientation.moveTo(out, parentRight, parentMidY);
		orientation.lineToX(out, busX[0]);
		// Primary bus vertical down to bridge.
		orientation.moveTo(out, busX[0], primaryTopY);
		orientation.lineToY(out, bridgeY);
		// Bottom bridge.
		if (colCount > 1) {
			orientation.moveTo(out, busX[0], bridgeY);
			orientation.lineToX(out, busX[colCount - 1]);
		}
		// Follow-up column buses (from each column's first child connection up... drawn from
		// bridge upwards via a single vertical segment).
		for (int c = 1; c < colCount; c++) {
			double firstMidY = anchorMidY(cols.get(c).get(0));
			orientation.moveTo(out, busX[c], firstMidY);
			orientation.lineToY(out, bridgeY);
		}
		out.endData();
		out.endPath();
	}

	/**
	 * Draws the central bus structure for a row-wise sub-grid parent: parent → main bus segment,
	 * a single vertical main bus that spans all direct children's anchor mid-Ys (plus the parent
	 * mid-Y to ensure the parent stem touches the bus). The per-connection drawing
	 * ({@code TreeConnection}) adds the entry stubs from the bus into each child.
	 */
	default void drawGridBusesRowWise(SvgWriter out, TreeNode parent, GridInfo gi) {
		TreeOrientation orientation = treeInfo().getOrientation();
		double parentRight = parent.getX() + parent.getAnchorX() + parent.getAnchorWidth();
		double parentMidY = anchorMidY(parent);

		double mainBusX = gi.getBusX()[0];

		// Y range of the main bus: covers parent mid-Y and all direct children's anchor mid-Ys.
		double busTop = parentMidY;
		double busBot = parentMidY;
		for (TreeNode child : parent.getChildren()) {
			double midY = anchorMidY(child);
			if (midY < busTop) {
				busTop = midY;
			}
			if (midY > busBot) {
				busBot = midY;
			}
		}

		out.beginPath();
		out.setStrokeWidth(self().getThickness());
		out.setStroke(self().getStrokeStyle());
		out.setFill("none");
		out.beginData();
		// Parent → main bus.
		orientation.moveTo(out, parentRight, parentMidY);
		orientation.lineToX(out, mainBusX);
		// Main bus vertical.
		orientation.moveTo(out, mainBusX, busTop);
		orientation.lineToY(out, busBot);
		out.endData();
		out.endPath();
	}

	/**
	 * Logical Y coordinate of the anchor's mid-point across the siblings in the global frame.
	 */
	default double anchorMidY(TreeNode node) {
		return node.getY() + node.getAnchorY() + 0.5 * node.getAnchorHeight();
	}

	/**
	 * The rendering information that keeps the tree layout.
	 */
	default TreeRenderInfo treeInfo() {
		return (TreeRenderInfo) self().getRenderInfo();
	}
}
