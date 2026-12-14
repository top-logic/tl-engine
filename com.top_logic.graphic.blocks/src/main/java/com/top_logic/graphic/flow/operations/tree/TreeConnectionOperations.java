/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.graphic.flow.operations.tree;

import com.top_logic.graphic.blocks.model.Drawable;
import com.top_logic.graphic.blocks.svg.RenderContext;
import com.top_logic.graphic.blocks.svg.SvgWriter;
import com.top_logic.graphic.flow.data.ConnectorSymbol;
import com.top_logic.graphic.flow.data.EdgeDecoration;
import com.top_logic.graphic.flow.data.OffsetPosition;
import com.top_logic.graphic.flow.data.TreeConnection;
import com.top_logic.graphic.flow.data.TreeConnector;
import com.top_logic.graphic.flow.data.TreeLayout;
import com.top_logic.graphic.flow.operations.util.DiagramUtil;
import com.top_logic.graphic.flow.operations.tree.TreeRenderInfo.GridInfo;

/**
 * Custom operations for {@link TreeConnection}s.
 */
public interface TreeConnectionOperations extends Drawable {

	/**
	 * Width of a horizontally drawn arrow symbol.
	 */
	public static final double ARROW_LENGTH = 12;

	/**
	 * Width of an arrow opening.
	 */
	public static final double ARROW_WIDTH = 8;

	/**
	 * Radius of a diamond symbol.
	 */
	public static final double DIAMOND_RADIUS = 6;

	/**
	 * The {@link TreeConnection} data.
	 */
	TreeConnection self();

	/**
	 * Layouts edge decorations.
	 */
	default void layout(RenderContext context) {
		for (EdgeDecoration decoration : self().getDecorations()) {
			decoration.layout(context);
		}
	}

	@Override
	default void draw(SvgWriter out) {
		TreeConnector parent = self().getParent();
		TreeConnector child = self().getChild();

		// In grid mode, the central bus structure (primary bus, bottom bridge, follow-up sub-column
		// buses) is drawn once per parent by TreeLayoutOperations.drawGridBuses; the per-connection
		// draw adds the line from the parent's anchor to the primary bus and the stub from the
		// relevant sub-column bus into the child's anchor.
		TreeLayout owner = self().getOwner();
		TreeRenderInfo info = owner.treeInfo();
		TreeNode parentNode = info.getNodeForAnchor(parent.getAnchor());
		GridInfo grid = info.getGridInfo(parentNode);

		// The path is computed in the logical frame of the layout and mapped to the direction of
		// the layout by the orientation.
		TreeOrientation orientation = info.getOrientation();
		double fromX = parent.getLogicalX();
		double fromY = parent.getLogicalY();
		double barX = orientation.main(self().getBarPosition());
		double scale = actualThickness() / 2;
		double childX = child.getLogicalX() - symbolLength(child);
		double childY = child.getLogicalY();

		out.beginPath();
		setStroke(out);
		if (!self().getDashes().isEmpty()) {
			out.setStrokeDasharray(DiagramUtil.doubleArray(self().getDashes()));
		}

		out.setFill("none");
		out.beginData();
		{
			orientation.moveTo(out, childX, childY);
			orientation.lineToX(out, barX);
			if (grid == null) {
				orientation.lineToY(out, fromY);
			} else {
				orientation.moveTo(out, grid.getBusX()[0], fromY);
			}
			orientation.lineToX(out, fromX + inset(parent.getSymbol()) * scale);
		}
		out.endData();
		out.endPath();

		drawSymbol(out, orientation, child.getLogicalX(), childY, 1, child.getSymbol(), scale);
		drawSymbol(out, orientation, fromX, fromY, -1, parent.getSymbol(), scale);

		// Edge decorations are drawn logically above the entry stub (bar → child). The stub Y is
		// the child connector Y; the decoration is centered on the stub midpoint and sits with its
		// logical bottom edge at the stub line. Multiple decorations stack logically upward. The
		// decorations are placed, not rotated: their logical size is their physical size seen in
		// the direction of the layout.
		double stubMidX = (barX + childX) / 2;
		double stackBottom = childY;
		for (EdgeDecoration decoration : self().getDecorations()) {
			double dw = orientation.width(decoration.getContent());
			double dh = orientation.height(decoration.getContent());
			double dx = stubMidX - dw / 2;
			double dy = stackBottom - dh;
			out.beginGroup();
			out.translate(orientation.boxX(dx, dy, dw), orientation.boxY(dx, dy, dw));
			{
				decoration.draw(out);
			}
			out.endGroup();
			stackBottom = dy;
		}
	}

	/**
	 * Placement offset in X direction.
	 */
	default double offsetX(OffsetPosition offsetPosition, double width) {
		switch (offsetPosition) {
			case TOP_LEFT:
			case CENTER_LEFT:
			case BOTTOM_LEFT:
				return 0;
			case TOP_RIGHT:
			case CENTER_RIGHT:
			case BOTTOM_RIGHT:
				return -width;
			case CENTER_TOP:
			case CENTER:
			case CENTER_BOTTOM:
				return -width / 2;
		}
		throw new IllegalArgumentException("No such position: " + offsetPosition);
	}

	/**
	 * Placement offset in Y direction.
	 */
	default double offsetY(OffsetPosition offsetPosition, double height) {
		switch (offsetPosition) {
			case TOP_LEFT:
			case TOP_RIGHT:
			case CENTER_TOP:
				return 0;

			case BOTTOM_LEFT:
			case BOTTOM_RIGHT:
			case CENTER_BOTTOM:
				return -height;

			case CENTER_LEFT:
			case CENTER_RIGHT:
			case CENTER:
				return -height / 2;
		}
		throw new IllegalArgumentException("No such position: " + offsetPosition);
	}

	/**
	 * The length of the drawn symbol of the given connector in front of the anchor, measured along
	 * the line.
	 *
	 * <p>
	 * At least {@link #symbolLength(TreeConnector)}; longer, if the line is drawn into the symbol.
	 * </p>
	 */
	default double symbolExtent(TreeConnector connector) {
		return extent(connector.getSymbol()) * (actualThickness() / 2);
	}

	/**
	 * The length by which the line of this connection ends before the anchor of the given
	 * connector, to leave space for the connector's symbol.
	 */
	default double symbolLength(TreeConnector connector) {
		return inset(connector.getSymbol()) * (actualThickness() / 2);
	}

	/**
	 * The space to reserve for the symbol along the main axis of the layout, for a connection of
	 * thickness {@code 2}.
	 *
	 * <p>
	 * The line is drawn up to the tip of an open {@link ConnectorSymbol#ARROW}, no space is
	 * reserved for it.
	 * </p>
	 *
	 * @see #extent(ConnectorSymbol)
	 */
	default double inset(ConnectorSymbol symbol) {
		return symbol == ConnectorSymbol.ARROW ? 0 : extent(symbol);
	}

	/**
	 * The length of the given symbol along the line, as drawn by
	 * {@link #drawSymbol(SvgWriter, double, double, double, double, ConnectorSymbol, double)} for a
	 * connection of thickness {@code 2}.
	 */
	default double extent(ConnectorSymbol symbol) {
		switch (symbol) {
			case NONE:
				return 0;
			case ARROW:
			case CLOSED_ARROW:
			case FILLED_ARROW:
				return ARROW_LENGTH;
			case DIAMOND:
			case FILLED_DIAMOND:
				return 2 * DIAMOND_RADIUS;
		}

		throw new IllegalArgumentException("No such symbol type: " + symbol);
	}

	/**
	 * Draws a connector symbol at the given logical location in the direction of the layout.
	 *
	 * @param out
	 *        The writer write to.
	 * @param orientation
	 *        The mapping of the logical frame of the layout to the physical coordinates.
	 * @param x
	 *        The logical X position of the connector.
	 * @param y
	 *        The logical Y position of the connector.
	 * @param direction
	 *        Direction along the logical X axis from the line towards the anchor:
	 *        <code>-1</code> for a parent connector and <code>1</code> for a child connector.
	 * @param connectorSymbol
	 *        The symbol type.
	 * @param scale
	 *        The scale factor of the symbol size, half the thickness of the connection.
	 */
	default void drawSymbol(SvgWriter out, TreeOrientation orientation, double x, double y, double direction,
			ConnectorSymbol connectorSymbol, double scale) {
		drawSymbol(out, orientation.x(x, y), orientation.y(x, y), orientation.directionX(direction),
			orientation.directionY(direction), connectorSymbol, scale);
	}

	/**
	 * Draws a connector symbol at the given location.
	 *
	 * @param out
	 *        The writer write to.
	 * @param x
	 *        The X position of the connector, where the symbol touches the anchor.
	 * @param y
	 *        The Y position of the connector, where the symbol touches the anchor.
	 * @param dx
	 *        X component of the unit direction from the line towards the anchor
	 *        (<code>-1</code>, <code>0</code> or <code>1</code>).
	 * @param dy
	 *        Y component of the unit direction from the line towards the anchor
	 *        (<code>-1</code>, <code>0</code> or <code>1</code>).
	 * @param connectorSymbol
	 *        The symbol type.
	 * @param scale
	 *        The scale factor of the symbol size, half the thickness of the connection.
	 */
	default void drawSymbol(SvgWriter out, double x, double y, double dx, double dy,
			ConnectorSymbol connectorSymbol, double scale) {

		// Unsigned unit vector across the direction.
		double px = dy != 0 ? 1 : 0;
		double py = dx != 0 ? 1 : 0;

		switch (connectorSymbol) {
			case NONE:
				return;
			case ARROW:
			case CLOSED_ARROW:
			case FILLED_ARROW: {
				// The tip of the arrow is at (x, y), its opening points towards the line.
				double arrowLength = ARROW_LENGTH * scale;
				double arrowOpening = ARROW_WIDTH * scale / 2;

				out.beginPath();
				setStroke(out);
				if (connectorSymbol != ConnectorSymbol.FILLED_ARROW) {
					out.setFill("none");
				}
				out.beginData();

				out.moveToAbs(x - dx * arrowLength + px * arrowOpening, y - dy * arrowLength + py * arrowOpening);
				out.lineToRel(dx * arrowLength - px * arrowOpening, dy * arrowLength - py * arrowOpening);
				out.lineToRel(-dx * arrowLength - px * arrowOpening, -dy * arrowLength - py * arrowOpening);
				if (connectorSymbol != ConnectorSymbol.ARROW) {
					out.closePath();
				}

				out.endData();
				out.endPath();
				break;
			}
			case DIAMOND:
			case FILLED_DIAMOND: {
				out.beginPath();
				setStroke(out);
				if (connectorSymbol != ConnectorSymbol.FILLED_DIAMOND) {
					out.setFill("none");
				}
				out.beginData();

				// One tip of the diamond is at (x, y), its center lies on the line.
				double radius = DIAMOND_RADIUS * scale;
				double centerX = x - dx * radius;
				double centerY = y - dy * radius;

				out.moveToAbs(centerX - px * radius, centerY - py * radius);
				out.lineToRel((dx + px) * radius, (dy + py) * radius);
				out.lineToRel((-dx + px) * radius, (-dy + py) * radius);
				out.lineToRel((-dx - px) * radius, (-dy - py) * radius);
				out.closePath();

				out.endData();
				out.endPath();
				break;
			}
			default:
				break;
		}
	}

	/**
	 * Sets the connection stroke style.
	 */
	default void setStroke(SvgWriter out) {
		double actualThickness = actualThickness();
		out.setStrokeWidth(actualThickness);
		String strokeStyle = self().getStrokeStyle();
		if (strokeStyle != null) {
			out.setStroke(strokeStyle);
		} else {
			out.setStroke(self().getOwner().getStrokeStyle());
		}
	}

	/**
	 * The stroke width to use.
	 */
	default double actualThickness() {
		Double thickness = self().getThickness();
		return (thickness != null) ? thickness.doubleValue() : self().getOwner().getThickness();
	}
}
