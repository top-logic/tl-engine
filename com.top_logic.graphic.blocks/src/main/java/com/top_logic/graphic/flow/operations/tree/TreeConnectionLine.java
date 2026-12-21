/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.graphic.flow.operations.tree;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

import com.top_logic.graphic.blocks.svg.SvgWriter;
import com.top_logic.graphic.flow.data.TreeConnection;
import com.top_logic.graphic.flow.data.TreeConnector;
import com.top_logic.graphic.flow.operations.tree.TreeRenderInfo.GridInfo;
import com.top_logic.graphic.flow.operations.util.DiagramUtil;

/**
 * The line and the symbols of a {@link TreeConnection}.
 *
 * <p>
 * The line leads from the parent's anchor to the bus (stub), along the bus, and from the bus to the
 * child's anchor (entry). In a sub-grid, the bus is not part of the line, it is drawn by
 * {@link TreeLayoutOperations#drawGridBuses(SvgWriter, TreeNode, GridInfo)}.
 * </p>
 *
 * <p>
 * The lines of the connections of one parent run over each other at the stub and the bus. Lines of
 * the same look are drawn only once there: a section is drawn by the last one of these connections,
 * each other one leaves it out. The last one lies on top, so a section looks as if all connections
 * had drawn it. Which sections a connection leaves out depends only on the model, not on what has
 * been drawn before. When a connection changes, all connections of its parent must be drawn again.
 * </p>
 *
 * <p>
 * The dashes of a line are counted from the parent's anchor, also if the line is drawn only from a
 * later point on. Therefore the pattern continues from a shared section into each branch.
 * </p>
 */
final class TreeConnectionLine {

	private final TreeConnection _connection;

	private final TreeOrientation _orientation;

	/** The lines of the connections from the same parent that are drawn later. */
	private final List<TreeConnectionLine> _later = new ArrayList<>();

	private final boolean _grid;

	private final double _parentX;

	private final double _parentY;

	/** X coordinate of the line's start, behind the symbol at the parent. */
	private final double _startX;

	/** X coordinate of the bus the stub leads to. */
	private final double _stubBusX;

	/** X coordinate of the bus the entry starts at. */
	private final double _entryBusX;

	private final double _childY;

	/** X coordinate of the line's end, before the symbol at the child. */
	private final double _endX;

	/** X coordinate of the last point reached while drawing. */
	private double _x;

	/** Y coordinate of the last point reached while drawing. */
	private double _y;

	/** Length of the line from the parent's anchor to the last point reached. */
	private double _length;

	/** Whether a path ending at the last point reached is being written. */
	private boolean _open;

	private TreeConnectionLine(TreeRenderInfo info, TreeNode parentNode, TreeConnection connection) {
		TreeConnector parent = connection.getParent();
		TreeConnector child = connection.getChild();
		GridInfo grid = info.getGridInfo(parentNode);

		_connection = connection;
		_orientation = info.getOrientation();
		_grid = grid != null;
		_parentX = parent.getLogicalX();
		_parentY = parent.getLogicalY();
		_startX = _parentX + connection.symbolLength(parent);
		_entryBusX = _orientation.main(connection.getBarPosition());
		_stubBusX = _grid ? grid.getBusX()[0] : _entryBusX;
		_childY = child.getLogicalY();
		_endX = child.getLogicalX() - connection.symbolLength(child);
	}

	/**
	 * Creates the {@link TreeConnectionLine} of the given connection.
	 */
	static TreeConnectionLine create(TreeConnection connection) {
		TreeRenderInfo info = connection.getOwner().treeInfo();
		TreeNode parentNode = info.getNodeForAnchor(connection.getParent().getAnchor());
		TreeConnectionLine result = new TreeConnectionLine(info, parentNode, connection);

		List<TreeConnection> siblings = info.getConnections(parentNode);
		for (TreeConnection later : siblings.subList(siblings.indexOf(connection) + 1, siblings.size())) {
			result._later.add(new TreeConnectionLine(info, parentNode, later));
		}
		return result;
	}

	/**
	 * Draws the sections of the line that no later connection draws.
	 */
	void drawLine(SvgWriter out) {
		List<double[]> stubs = new ArrayList<>();
		List<double[]> buses = new ArrayList<>();
		for (TreeConnectionLine later : _later) {
			if (later.hasSameLine(this)) {
				if (later._parentY == _parentY) {
					stubs.add(new double[] { later._startX, later._stubBusX });
				}
				buses.add(new double[] { later._parentY, later._childY });
			}
		}

		start(_startX, _parentY, Math.abs(_startX - _parentX));
		drawSection(out, true, _startX, _stubBusX, stubs);
		if (_grid) {
			end(out);
			start(_entryBusX, _childY, 0);
		} else {
			drawSection(out, false, _parentY, _childY, buses);
		}
		drawSection(out, true, _entryBusX, _endX, new ArrayList<>());
		end(out);
	}

	/**
	 * Draws the symbols at both ends, the one at the parent only if no later connection draws the
	 * same one there.
	 */
	void drawSymbols(SvgWriter out) {
		TreeConnector child = _connection.getChild();
		_connection.drawSymbol(out, _orientation, child.getLogicalX(), _childY, 1, child.getSymbol(),
			_connection.actualThickness() / 2);

		for (TreeConnectionLine later : _later) {
			if (later.hasSameParentSymbol(this)) {
				return;
			}
		}
		_connection.drawSymbol(out, _orientation, _parentX, _parentY, -1, _connection.getParent().getSymbol(),
			_connection.actualThickness() / 2);
	}

	private boolean hasSameLine(TreeConnectionLine other) {
		return hasSameStroke(other) && _connection.getDashes().equals(other._connection.getDashes());
	}

	private boolean hasSameParentSymbol(TreeConnectionLine other) {
		return hasSameStroke(other) && _parentX == other._parentX && _parentY == other._parentY
			&& _connection.getParent().getSymbol() == other._connection.getParent().getSymbol();
	}

	private boolean hasSameStroke(TreeConnectionLine other) {
		return Objects.equals(_connection.strokeStyle(), other._connection.strokeStyle())
			&& _connection.actualThickness() == other._connection.actualThickness();
	}

	/**
	 * Draws the parts of a straight section of the line that are not omitted.
	 *
	 * @param alongX
	 *        Whether the section leads along the X axis, otherwise along the Y axis.
	 * @param from
	 *        Coordinate on that axis where the section starts.
	 * @param to
	 *        Coordinate on that axis where the section ends.
	 * @param omitted
	 *        The ranges on that axis not to draw, the limits of a range in any order.
	 */
	private void drawSection(SvgWriter out, boolean alongX, double from, double to, List<double[]> omitted) {
		if (from == to) {
			return;
		}

		// Between two of these points, the section is drawn or omitted as a whole.
		Set<Double> ends = new TreeSet<>(from < to ? Comparator.<Double> naturalOrder() : Comparator.<Double> reverseOrder());
		for (double[] range : omitted) {
			for (double limit : range) {
				if (Math.min(from, to) < limit && limit < Math.max(from, to)) {
					ends.add(limit);
				}
			}
		}
		ends.add(to);

		double reached = from;
		boolean draw = false;
		for (double end : ends) {
			if (isOmitted((reached + end) / 2, omitted)) {
				if (draw) {
					lineTo(out, alongX, reached);
					draw = false;
				}
				end(out);
				start(alongX ? end : _x, alongX ? _y : end, _length + Math.abs(end - reached));
			} else {
				draw = true;
			}
			reached = end;
		}
		if (draw) {
			lineTo(out, alongX, reached);
		}
	}

	private static boolean isOmitted(double value, List<double[]> omitted) {
		for (double[] range : omitted) {
			if (Math.min(range[0], range[1]) <= value && value <= Math.max(range[0], range[1])) {
				return true;
			}
		}
		return false;
	}

	/** Moves to the given point without drawing. */
	private void start(double x, double y, double length) {
		_x = x;
		_y = y;
		_length = length;
	}

	private void lineTo(SvgWriter out, boolean alongX, double target) {
		if (!_open) {
			_open = true;
			out.beginPath();
			_connection.setStroke(out);
			List<Double> dashes = _connection.getDashes();
			if (!dashes.isEmpty()) {
				out.setStrokeDasharray(DiagramUtil.doubleArray(dashes));
				out.setStrokeDashoffset(_length);
			}
			out.setFill("none");
			out.beginData();
			_orientation.moveTo(out, _x, _y);
		}
		if (alongX) {
			_orientation.lineToX(out, target);
			start(target, _y, _length + Math.abs(target - _x));
		} else {
			_orientation.lineToY(out, target);
			start(_x, target, _length + Math.abs(target - _y));
		}
	}

	/** Completes the path being written, if any. */
	private void end(SvgWriter out) {
		if (_open) {
			_open = false;
			out.endData();
			out.endPath();
		}
	}

}
