/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.react.flow.operations.tree;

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
		// column buses). Per-connection drawing then adds the line from the parent to the primary
		// bus and the stub from the relevant sub-column bus into the child.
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
	 * Draws the central bus structure for a sub-grid parent: the vertical buses and, for a
	 * {@link GridInfo.Kind#COLUMN_WISE} sub-grid, the bottom bridge connecting them.
	 *
	 * @see TreeConnectionOperations#draw(SvgWriter)
	 */
	default void drawGridBuses(SvgWriter out, TreeNode parent, GridInfo gi) {
		TreeRenderInfo info = treeInfo();
		TreeOrientation orientation = info.getOrientation();
		double[] busX = gi.getBusX();

		out.beginPath();
		out.setStrokeWidth(self().getThickness());
		out.setStroke(self().getStrokeStyle());
		out.setFill("none");
		out.beginData();
		for (int index = 0; index < busX.length; index++) {
			orientation.moveTo(out, busX[index], info.getGridBusTop(parent, index));
			orientation.lineToY(out, info.getGridBusBottom(parent, index));
		}
		if (gi.getKind() == GridInfo.Kind.COLUMN_WISE) {
			orientation.moveTo(out, busX[0], gi.getBridgeY());
			orientation.lineToX(out, busX[busX.length - 1]);
		}
		out.endData();
		out.endPath();
	}

	/**
	 * The rendering information that keeps the tree layout.
	 */
	default TreeRenderInfo treeInfo() {
		return (TreeRenderInfo) self().getRenderInfo();
	}
}
