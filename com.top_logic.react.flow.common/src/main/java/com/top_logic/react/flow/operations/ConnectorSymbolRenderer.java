/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.react.flow.operations;

import com.top_logic.react.flow.data.ConnectorSymbol;
import com.top_logic.react.flow.svg.SvgWriter;

/**
 * Shared rendering logic for {@link ConnectorSymbol}s (arrows, diamonds) at edge endpoints.
 *
 * <p>
 * Used by graph edges and Gantt edges. A filled symbol is filled with the stroke color.
 * </p>
 */
public class ConnectorSymbolRenderer {

	/** Length of arrow symbols. */
	public static final double ARROW_LENGTH = 12.0;

	/** Width (opening) of arrow symbols. */
	public static final double ARROW_WIDTH = 8.0;

	/** Radius of diamond symbols. */
	public static final double DIAMOND_RADIUS = 6.0;

	/**
	 * The space to reserve (inset) for the given symbol so the line does not overlap it.
	 *
	 * <p>
	 * The line is drawn up to the tip of an open {@link ConnectorSymbol#ARROW}, no space is
	 * reserved for it.
	 * </p>
	 *
	 * @see #extent(ConnectorSymbol, double)
	 */
	public static double inset(ConnectorSymbol symbol, double scale) {
		return symbol == ConnectorSymbol.ARROW ? 0 : extent(symbol, scale);
	}

	/**
	 * The length of the given symbol along the line, as drawn by
	 * {@link #drawSymbol(SvgWriter, double, double, double, double, ConnectorSymbol, String, double)}.
	 */
	public static double extent(ConnectorSymbol symbol, double scale) {
		switch (symbol) {
			case NONE:
				return 0;
			case ARROW:
			case CLOSED_ARROW:
			case FILLED_ARROW:
				return ARROW_LENGTH * scale;
			case DIAMOND:
			case FILLED_DIAMOND:
				return 2 * DIAMOND_RADIUS * scale;
		}
		return 0;
	}

	/**
	 * Draws a connector symbol at the given position.
	 *
	 * @param out
	 *        The SVG writer.
	 * @param x
	 *        X position of the symbol.
	 * @param y
	 *        Y position of the symbol.
	 * @param dx
	 *        Direction X component (normalized: -1, 0, or 1). Points from the edge toward the
	 *        node.
	 * @param dy
	 *        Direction Y component (normalized: -1, 0, or 1).
	 * @param symbol
	 *        The symbol to draw.
	 * @param strokeStyle
	 *        Stroke color, also the fill color of a filled symbol.
	 * @param thickness
	 *        Stroke width.
	 */
	public static void drawSymbol(SvgWriter out, double x, double y, double dx, double dy,
			ConnectorSymbol symbol, String strokeStyle, double thickness) {
		drawSymbol(out, x, y, dx, dy, symbol, strokeStyle, thickness, null);
	}

	/**
	 * Draws a connector symbol in a color role.
	 *
	 * @param strokeStyle
	 *        Stroke color, also the fill color of a filled symbol: the substitute color of the
	 *        role, see {@link ColorRoles}.
	 * @param role
	 *        The color role of the symbol, or {@code null} for a symbol in the fixed
	 *        stroke color.
	 *
	 * @see #drawSymbol(SvgWriter, double, double, double, double, ConnectorSymbol, String, double)
	 */
	public static void drawSymbol(SvgWriter out, double x, double y, double dx, double dy,
			ConnectorSymbol symbol, String strokeStyle, double thickness, String role) {

		if (symbol == null || symbol == ConnectorSymbol.NONE) {
			return;
		}

		double scale = thickness / 2;

		boolean hasStrokeStyle = strokeStyle != null && !strokeStyle.isEmpty();

		out.beginPath();
		ColorRoles.writeRole(out, role);
		out.setStrokeWidth(thickness);
		if (hasStrokeStyle) {
			out.setStroke(strokeStyle);
		}

		switch (symbol) {
			case ARROW:
			case CLOSED_ARROW:
			case FILLED_ARROW: {
				if (symbol != ConnectorSymbol.FILLED_ARROW) {
					out.setFill("none");
				} else if (hasStrokeStyle) {
					out.setFill(strokeStyle);
				}
				out.beginData();

				double arrowLen = ARROW_LENGTH * scale;
				double arrowHalf = ARROW_WIDTH * scale / 2;

				// Arrow tip is at (x, y), pointing in direction (dx, dy).
				// Perpendicular direction is (-dy, dx).
				out.moveToAbs(x - dx * arrowLen - dy * arrowHalf, y - dy * arrowLen + dx * arrowHalf);
				out.lineToAbs(x, y);
				out.lineToAbs(x - dx * arrowLen + dy * arrowHalf, y - dy * arrowLen - dx * arrowHalf);
				if (symbol != ConnectorSymbol.ARROW) {
					out.closePath();
				}

				out.endData();
				out.endPath();
				break;
			}
			case DIAMOND:
			case FILLED_DIAMOND: {
				if (symbol != ConnectorSymbol.FILLED_DIAMOND) {
					out.setFill("none");
				} else if (hasStrokeStyle) {
					out.setFill(strokeStyle);
				}
				out.beginData();

				double r = DIAMOND_RADIUS * scale;

				// Diamond centered at (x - dx*r, y - dy*r), rotated to direction.
				double cx = x - dx * r;
				double cy = y - dy * r;
				out.moveToAbs(cx + dx * r, cy + dy * r); // tip toward node
				out.lineToAbs(cx - dy * r, cy + dx * r); // perpendicular
				out.lineToAbs(cx - dx * r, cy - dy * r); // opposite tip
				out.lineToAbs(cx + dy * r, cy - dx * r); // other perpendicular
				out.closePath();

				out.endData();
				out.endPath();
				break;
			}
			default:
				break;
		}
	}

}
