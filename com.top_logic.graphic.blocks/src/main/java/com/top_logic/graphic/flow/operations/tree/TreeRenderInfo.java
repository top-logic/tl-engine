/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.graphic.flow.operations.tree;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

import com.top_logic.graphic.blocks.svg.RenderContext;
import com.top_logic.graphic.flow.data.Box;
import com.top_logic.graphic.flow.data.ColumnAlign;
import com.top_logic.graphic.flow.data.ConnectorSymbol;
import com.top_logic.graphic.flow.data.DiagramDirection;
import com.top_logic.graphic.flow.data.EdgeDecoration;
import com.top_logic.graphic.flow.data.TreeConnection;
import com.top_logic.graphic.flow.data.TreeConnector;
import com.top_logic.graphic.flow.data.Widget;

/**
 * Temporary information for tree layouts.
 *
 * <p>
 * The layout algorithm runs bottom-up per subtree: each {@link TreeNode} computes its subtree
 * bounding box, then its parent positions the child subtrees in its own local frame. After the
 * recursive pass the per-root subtrees are stacked vertically into the global tree-layout frame.
 * </p>
 *
 * <p>
 * All coordinates, sizes and directions of the algorithm are formulated in the logical frame of
 * {@link TreeOrientation}, as for a layout from left to right: X runs from a parent to its children,
 * Y across the siblings. The {@link #getOrientation() orientation} maps the result to the direction
 * of the layout.
 * </p>
 *
 * <p>
 * The decorations of a connection are drawn above its entry stub (bus → child), stacked upwards from
 * the line. They count as a part of the child: the height by which the stack rises above the top
 * edge of the child's box ({@link #overhang(TreeNode)}) is reserved above the box, so that all gaps
 * across the siblings apply between nodes including their decorations. The stub is long enough for
 * the widest decoration between the bus and the symbol at the child ({@link #stubDemand(TreeNode, double)}).
 * </p>
 *
 * <p>
 * If a parent node has more than {@link #_childSplitThreshold} children, its children are
 * arranged in a 2D sub-grid. Two layouts are supported (selected by {@link #_rowWise}):
 * </p>
 * <ul>
 * <li>Column-wise (default): column-major distribution into <code>R = childSplitThreshold</code>
 * rows × <code>C = ⌈N/R⌉</code> sub-columns; each sub-column packs independently and has its own
 * bus, follow-up buses are connected to the primary bus by a horizontal bottom-bridge.</li>
 * <li>Row-wise: only the direct children sit in the sub-grid (in
 * <code>C = childSplitThreshold</code> sub-columns, row-major), all sub-grid children's subtrees
 * are routed to a single column to the right of the sub-grid (so depth↔X correspondence is kept
 * for descendants), and one vertical bus is routed just outside the sub-grid for both the
 * parent→direct-children fan-out and any sub-grid-child→subtree connections.</li>
 * </ul>
 */
public class TreeRenderInfo {

	/**
	 * Layout metadata for a parent node whose children were laid out in a 2D sub-grid (because the
	 * fan-out exceeds {@link TreeRenderInfo#_childSplitThreshold}).
	 *
	 * <p>
	 * All coordinates are in the global tree-layout frame (after all subtree shifts have been
	 * applied) and are kept consistent by {@link TreeRenderInfo#shiftSubtree}.
	 * </p>
	 */
	public static class GridInfo {

		/**
		 * Layout flavor: {@link #COLUMN_WISE} = legacy column-major sub-grid with per-column buses
		 * and bottom-bridge; {@link #ROW_WISE} = direct children in row-major sub-grid, subtrees
		 * in a single column to the right, single bus.
		 */
		public enum Kind {
			/** Children placed column-major; each sub-column has its own bus; follow-up buses
			 * meet a horizontal bottom-bridge. */
			COLUMN_WISE,
			/** Children placed row-major; only direct children in the sub-grid; subtrees
			 * routed to a single post-grid column; single vertical bus. */
			ROW_WISE
		}

		private final Kind _kind;

		/** Children grouped per sub-column (only set for {@link Kind#COLUMN_WISE}). */
		private final List<List<TreeNode>> _cols;

		private final double[] _colX;

		private final double[] _colW;

		/** Bus X coordinates. {@link Kind#COLUMN_WISE}: one entry per sub-column. {@link Kind#ROW_WISE}:
		 * single-element array with the main parent→children bus. */
		private final double[] _busX;

		/** Bottom-bridge Y; only meaningful for {@link Kind#COLUMN_WISE}. */
		private double _bridgeY;

		/** X coordinate of the post-grid column where all sub-grid children's subtrees sit; only
		 * meaningful for {@link Kind#ROW_WISE}. */
		private double _postGridX;

		/** X coordinate of the bus that sub-grid children with subtrees use for their outgoing
		 * connections; only meaningful for {@link Kind#ROW_WISE}. At least {@code gapX/2} left of
		 * {@code postGridX}, further if the decorations of the connections need more space. */
		private double _childBusX;

		private GridInfo(Kind kind, List<List<TreeNode>> cols, double[] colX, double[] colW,
				double[] busX, double bridgeY, double postGridX, double childBusX) {
			_kind = kind;
			_cols = cols;
			_colX = colX;
			_colW = colW;
			_busX = busX;
			_bridgeY = bridgeY;
			_postGridX = postGridX;
			_childBusX = childBusX;
		}

		static GridInfo columnWise(List<List<TreeNode>> cols, double[] colX, double[] colW,
				double[] busX, double bridgeY) {
			return new GridInfo(Kind.COLUMN_WISE, cols, colX, colW, busX, bridgeY, 0, 0);
		}

		static GridInfo rowWise(double[] colX, double[] colW, double mainBusX, double childBusX,
				double postGridX) {
			return new GridInfo(Kind.ROW_WISE, null, colX, colW, new double[] { mainBusX }, 0,
				postGridX, childBusX);
		}

		/** The layout kind. */
		public Kind getKind() {
			return _kind;
		}

		/**
		 * Children grouped per sub-column, in original child order. Outer list is indexed by
		 * sub-column (0..C-1).
		 *
		 * <p>Only meaningful for {@link Kind#COLUMN_WISE}; {@code null} for {@link Kind#ROW_WISE}.</p>
		 */
		public List<List<TreeNode>> getCols() {
			return _cols;
		}

		/**
		 * The number of sub-columns.
		 */
		public int getColCount() {
			return _colX.length;
		}

		/**
		 * X coordinate of the left edge of each sub-column.
		 */
		public double[] getColX() {
			return _colX;
		}

		/**
		 * Width of each sub-column.
		 */
		public double[] getColW() {
			return _colW;
		}

		/**
		 * X coordinate of the vertical bus per sub-column.
		 *
		 * <p>For {@link Kind#COLUMN_WISE}: per-column bus. The primary parent bus is at
		 * <code>busX[0]</code>; additional buses for follow-up sub-columns are at
		 * <code>busX[c]</code> for <code>c &gt;= 1</code>.</p>
		 *
		 * <p>For {@link Kind#ROW_WISE}: single-element array with the main parent→children bus.</p>
		 */
		public double[] getBusX() {
			return _busX;
		}

		/**
		 * Y coordinate of the horizontal bottom-bridge that connects the primary bus to the buses
		 * of all follow-up sub-columns.
		 *
		 * <p>Only meaningful for {@link Kind#COLUMN_WISE}.</p>
		 */
		public double getBridgeY() {
			return _bridgeY;
		}

		/**
		 * X coordinate of the post-grid column where all sub-grid children's subtrees sit.
		 *
		 * <p>Only meaningful for {@link Kind#ROW_WISE}.</p>
		 */
		public double getPostGridX() {
			return _postGridX;
		}

		/**
		 * X coordinate of the bus that sub-grid children with subtrees use for their outgoing
		 * connections.
		 *
		 * <p>Only meaningful for {@link Kind#ROW_WISE}.</p>
		 */
		public double getChildBusX() {
			return _childBusX;
		}

		/**
		 * X coordinate of the leftmost bus of this grid.
		 *
		 * <p>
		 * The leftmost extent of the grid's connection lines. A node's own box lies left of this
		 * bus; when the grid is moved as a whole, keeping this coordinate clear of the node's box
		 * keeps the connections beside the node rather than on top of it.
		 * </p>
		 */
		double getMinBusX() {
			double result = Double.POSITIVE_INFINITY;
			for (double busX : _busX) {
				result = Math.min(result, busX);
			}
			return result;
		}

		/**
		 * X coordinate of the bus where the parent's stub for the given child fans out from.
		 *
		 * <p>For {@link Kind#COLUMN_WISE}: the bus of the child's sub-column.
		 * For {@link Kind#ROW_WISE}: the single main bus.</p>
		 */
		public double getBarPositionFor(TreeNode child) {
			if (_kind == Kind.ROW_WISE) {
				return _busX[0];
			}
			int c = getColIdx(child);
			return _busX[c];
		}

		/**
		 * Sub-column index of the given child within this grid, or <code>-1</code> if the node is
		 * not a child placed in this grid.
		 *
		 * <p>Only meaningful for {@link Kind#COLUMN_WISE}.</p>
		 */
		public int getColIdx(TreeNode child) {
			if (_cols == null) {
				return -1;
			}
			for (int c = 0; c < _cols.size(); c++) {
				if (_cols.get(c).contains(child)) {
					return c;
				}
			}
			return -1;
		}

		void shift(double dx, double dy) {
			for (int c = 0; c < _colX.length; c++) {
				_colX[c] += dx;
			}
			for (int b = 0; b < _busX.length; b++) {
				_busX[b] += dx;
			}
			if (_kind == Kind.COLUMN_WISE) {
				_bridgeY += dy;
			} else {
				_postGridX += dx;
				_childBusX += dx;
			}
		}
	}

	/**
	 * Measures of the connection into a child and of the stack of decorations drawn above its entry
	 * stub (bus → child).
	 *
	 * @see TreeConnectionOperations#draw(com.top_logic.graphic.blocks.svg.SvgWriter)
	 */
	private static final class EntryConnection {

		/** The connection into the child. */
		final TreeConnection _connection;

		/** Largest extent of a decoration along the stub, 0 without decorations. */
		final double _width;

		/** Height of the complete stack of decorations above the line, 0 without decorations. */
		final double _height;

		/** Distance of the line to the top edge of the child's box. */
		final double _lineOffset;

		/**
		 * Length a stub that ends at the start edge of the child's box needs in addition to
		 * {@link #_width}.
		 *
		 * <p>
		 * The decorations are centered on the drawn line. A decoration as wide as the stub sticks
		 * out over the bus, if the line ends before the box to leave space for the symbol in front
		 * of the child's anchor. It sticks out over the box, if the line ends at an anchor within
		 * the box. It covers a symbol that the line is drawn into, e.g.
		 * {@link ConnectorSymbol#ARROW}.
		 * </p>
		 */
		final double _inset;

		EntryConnection(TreeConnection connection, TreeNode child, TreeOrientation orientation) {
			double width = 0;
			double height = 0;
			for (EdgeDecoration decoration : connection.getDecorations()) {
				width = Math.max(width, orientation.width(decoration.getContent()));
				height += orientation.height(decoration.getContent());
			}
			TreeConnector connector = connection.getChild();
			_connection = connection;
			_width = width;
			_height = height;
			_lineOffset = child.getAnchorY() + connector.getConnectPosition() * child.getAnchorHeight();
			double anchorX = child.getAnchorX();
			double symbolLength = connection.symbolLength(connector);
			double symbolExtent = connection.symbolExtent(connector);
			_inset = Math.max(Math.abs(anchorX - symbolLength), 2 * symbolExtent - symbolLength - anchorX);
		}
	}

	/**
	 * A rectangle that compact packing keeps free of the contents of other subtrees, in the current
	 * coordinate frame.
	 *
	 * <p>
	 * A connection line is a rectangle of width or height 0.
	 * </p>
	 */
	private static final class Obstacle {

		/** The role of an {@link Obstacle}. */
		enum Kind {
			/** A node or a connection line that crosses the columns of other nodes. */
			CONTENT,

			/** The decorations of a connection. */
			DECORATION,

			/**
			 * A connection line between a node and the bus beside its column. It keeps no distance
			 * to the nodes of other subtrees, since the boxes and the bus at its ends do. It must
			 * not run through a node, see {@link Obstacle#crosses(Obstacle, double, double)}.
			 */
			INNER_LINE
		}

		final Kind _kind;

		final double _x;

		final double _y;

		final double _w;

		final double _h;

		/**
		 * Height of the upper part of a node's rectangle that is not covered by the node but
		 * reserved for its decorations.
		 */
		final double _overhang;

		Obstacle(Kind kind, double x, double y, double w, double h, double overhang) {
			_kind = kind;
			_x = x;
			_y = y;
			_w = w;
			_h = h;
			_overhang = overhang;
		}

		/** An obstacle without space reserved for decorations. */
		Obstacle(Kind kind, double x, double y, double w, double h) {
			this(kind, x, y, w, h, 0);
		}

		/** An obstacle of kind {@link Kind#CONTENT}. */
		Obstacle(double x, double y, double w, double h) {
			this(Kind.CONTENT, x, y, w, h);
		}

		/** Copy shifted by {@code dy} in Y. */
		Obstacle shifted(double dy) {
			return new Obstacle(_kind, _x, _y + dy, _w, _h, _overhang);
		}

		/** The Y coordinate of the lower edge. */
		double bottom() {
			return _y + _h;
		}

		/** Whether this is the rectangle of a node. */
		private boolean isNode() {
			return _kind == Kind.CONTENT && _w > 0 && _h > _overhang;
		}

		/**
		 * Whether one of the two obstacles is an {@link Kind#INNER_LINE} and the other one a node in
		 * the space the line passes.
		 */
		boolean mayCross(Obstacle other) {
			boolean lineAndNode =
				_kind == Kind.INNER_LINE && other.isNode() || other._kind == Kind.INNER_LINE && isNode();
			return lineAndNode && overlapsX(other, -ROUNDING_TOLERANCE);
		}

		/**
		 * Whether one of the two obstacles is an {@link Kind#INNER_LINE} that runs through the node
		 * that is the other one.
		 *
		 * @param dy
		 *        Vertical shift to apply to the other obstacle.
		 * @param gapY
		 *        Vertical distance the line must keep to the node, {@code 0} to accept any line that
		 *        does not enter the node.
		 */
		boolean crosses(Obstacle other, double dy, double gapY) {
			return mayCross(other) && _y + _overhang < other.bottom() + dy + gapY - ROUNDING_TOLERANCE
				&& other._y + other._overhang + dy < bottom() + gapY - ROUNDING_TOLERANCE;
		}

		/**
		 * Whether the two obstacles must keep a vertical distance: they overlap in X, and neither
		 * is a {@link Kind#INNER_LINE} that the other one cannot be placed onto.
		 *
		 * <p>
		 * Two boxes overlap when their open X ranges intersect: boxes that merely touch at an
		 * edge are disjoint. A rect of width 0 is a vertical connection line (bus); it overlaps
		 * when the closed X ranges intersect. Sibling subtrees put their buses of one depth at the
		 * same X, so two collinear buses (and a bus touching the edge of a horizontal stub)
		 * overlap and must be separated vertically.
		 * </p>
		 */
		boolean affects(Obstacle other) {
			if (_kind == Kind.INNER_LINE && other._kind != Kind.DECORATION
				|| other._kind == Kind.INNER_LINE && _kind != Kind.DECORATION) {
				return false;
			}
			if (_w == 0 || other._w == 0) {
				return overlapsX(other, ROUNDING_TOLERANCE);
			}
			return overlapsX(other, -ROUNDING_TOLERANCE);
		}

		/**
		 * Whether the X ranges of the two obstacles overlap.
		 *
		 * @param tolerance
		 *        Distance up to which two separate ranges count as overlapping. If negative, the
		 *        ranges must overlap by more than this length.
		 */
		private boolean overlapsX(Obstacle other, double tolerance) {
			return _x < other._x + other._w + tolerance && other._x < _x + _w + tolerance;
		}
	}

	/**
	 * Index of the largest extent of the boxes of a column before its alignment line in a column
	 * measure of {@link #measureColumns(TreeNode, int, List)}.
	 */
	private static final int COL_BEFORE = 0;

	/**
	 * Index of the largest extent of the boxes of a column after its alignment line in a column
	 * measure of {@link #measureColumns(TreeNode, int, List)}.
	 */
	private static final int COL_AFTER = 1;

	/**
	 * Index of the largest width of a decoration on a connection into the column in a column
	 * measure of {@link #measureColumns(TreeNode, int, List)}.
	 */
	private static final int COL_DECO = 2;

	/**
	 * Index of the largest distance from the bus to the alignment line of the column that a
	 * decoration with a {@link EntryConnection#_inset} requires in a column measure of
	 * {@link #measureColumns(TreeNode, int, List)}.
	 */
	private static final int COL_DECO_LINE = 3;

	/**
	 * Size of a column measure of {@link #measureColumns(TreeNode, int, List)}.
	 */
	private static final int COL_SIZE = 4;

	/**
	 * Difference up to which two coordinates count as equal, since computed coordinates contain
	 * rounding errors.
	 */
	private static final double ROUNDING_TOLERANCE = 1e-6;

	/**
	 * Mapping between the logical frame the layout is computed in and the physical coordinates.
	 */
	private final TreeOrientation _orientation;

	private final Map<Box, TreeNode> _nodeForBox;

	private final Map<Box, TreeNode> _nodeForAnchor;

	/** The connections by their parent node. */
	private final Map<TreeNode, List<TreeConnection>> _connectionsByParent = new HashMap<>();

	private final List<TreeNode> _roots;

	private final List<TreeConnection> _connections;

	private final double _gapX;

	private final double _siblingGapY;

	private final double _subtreeGapY;

	private final boolean _compact;

	private final double _parentAlign;

	private final double _parentOffset;

	private final int _childSplitThreshold;

	private final boolean _rowWise;

	private final int _subGridCols;

	private final int _subGridStartCol;

	private final double _bridgeGapY;

	/**
	 * Whether the nodes of a column are aligned at the centers of their anchors instead of at
	 * their start edge.
	 *
	 * @see ColumnAlign#ANCHOR
	 */
	private final boolean _anchorAlign;

	private final Map<TreeNode, GridInfo> _gridInfos = new HashMap<>();

	/**
	 * The incoming connection of each child node.
	 */
	private final Map<TreeNode, EntryConnection> _entries = new HashMap<>();

	private double _width;

	private double _height;

	/**
	 * Creates a {@link TreeRenderInfo}.
	 */
	public TreeRenderInfo(boolean compact, double gapX, double siblingGapY, double subtreeGapY, double parentAlign,
			double parentOffset, int childSplitThreshold, boolean rowWise, int subGridCols, int subGridStartCol,
			double bridgeGapY, ColumnAlign columnAlign, DiagramDirection direction, List<Box> nodes,
			List<TreeConnection> connections) {
		_orientation = new TreeOrientation(direction);
		_compact = compact;
		_gapX = gapX;
		_siblingGapY = siblingGapY;
		_subtreeGapY = subtreeGapY;
		_parentAlign = parentAlign;
		_parentOffset = parentOffset;
		_childSplitThreshold = childSplitThreshold;
		_rowWise = rowWise;
		_subGridCols = subGridCols;
		_subGridStartCol = subGridStartCol;
		_bridgeGapY = bridgeGapY;
		_anchorAlign = columnAlign == ColumnAlign.ANCHOR;
		_connections = connections;

		// Create tree nodes from node boxes.
		_nodeForBox = new LinkedHashMap<>();
		for (Box node : nodes) {
			_nodeForBox.put(node, new TreeNode(node, _orientation));
		}

		// Resolve anchor boxes within nodes.
		_nodeForAnchor = new HashMap<>();
		for (TreeConnection connection : connections) {
			enterAnchor(connection.getParent());
			enterAnchor(connection.getChild());
		}

		// Reconstruct tree structure.
		for (TreeConnection connection : connections) {
			TreeNode parentNode = _nodeForAnchor.get(connection.getParent().getAnchor());
			TreeNode childNode = _nodeForAnchor.get(connection.getChild().getAnchor());

			childNode.setParent(parentNode);
			childNode.setColumnOffset(Math.max(0, connection.getColumnOffset()));
			parentNode.addChild(childNode);
			_connectionsByParent.computeIfAbsent(parentNode, x -> new ArrayList<>()).add(connection);
		}

		// Find root nodes.
		_roots = new ArrayList<>();
		for (TreeNode node : getNodes()) {
			if (node.getParent() == null) {
				_roots.add(node);
			}
		}

		// Sort roots by their (last) Y coordinates to get a stable order of the layout.
		_roots.sort(Comparator.comparingDouble(b -> b.getBox().getY()));
	}

	/**
	 * Helper method to build the mapping from nodes (that are layouted) for anchor boxes (that are
	 * visually connected).
	 *
	 * @param connector
	 *        The tree connector to analyze.
	 */
	private void enterAnchor(TreeConnector connector) {
		final Box anchor = connector.getAnchor();
		if (_nodeForAnchor.containsKey(anchor)) {
			return;
		}
		Box ancestor = anchor;
		while (ancestor != null) {
			TreeNode node = _nodeForBox.get(ancestor);
			if (node != null) {
				node.setAnchor(anchor);
				_nodeForAnchor.put(anchor, node);
				break;
			}

			Widget parent = ancestor.getParent();
			if (parent instanceof Box) {
				ancestor = (Box) parent;
			} else {
				// Not found, most likely an error.
				break;
			}
		}
	}

	/**
	 * Layouted nodes without parents.
	 */
	public List<TreeNode> getRoots() {
		return _roots;
	}

	/**
	 * All nodes of this tree.
	 */
	public Collection<TreeNode> getNodes() {
		return _nodeForBox.values();
	}

	/**
	 * The mapping between the logical frame of the layout and the physical coordinates.
	 */
	public TreeOrientation getOrientation() {
		return _orientation;
	}

	/**
	 * The width of the complete tree in the logical frame (along the depth of the tree).
	 *
	 * @see TreeOrientation#getPhysicalWidth()
	 */
	public double getWidth() {
		return _width;
	}

	/**
	 * The height of the complete tree in the logical frame (across the siblings).
	 *
	 * @see TreeOrientation#getPhysicalHeight()
	 */
	public double getHeight() {
		return _height;
	}

	/**
	 * Resolves the tree node with the given anchor box.
	 */
	public TreeNode getNodeForAnchor(Box anchor) {
		return _nodeForAnchor.get(anchor);
	}

	/**
	 * The connections from the given parent node to its children, in drawing order.
	 */
	public List<TreeConnection> getConnections(TreeNode parent) {
		return _connectionsByParent.getOrDefault(parent, Collections.emptyList());
	}

	/**
	 * Returns grid metadata for the given parent node, or <code>null</code> if it is not a
	 * grid-mode parent (i.e. its children fit into a single sub-column).
	 */
	public GridInfo getGridInfo(TreeNode parent) {
		return _gridInfos.get(parent);
	}

	/**
	 * Lays out the tree.
	 *
	 * <p>
	 * Each subtree is first laid out independently in its own local frame; the per-root subtrees
	 * are then stacked vertically into the global frame. Per-parent independent packing means that
	 * unrelated subtrees no longer share global column constraints in Y. Parents with high fan-out
	 * use a 2D sub-grid; the relevant metadata is stored as {@link GridInfo} per parent.
	 * </p>
	 */
	public void computeLayout(RenderContext context) {
		// Distribute the box's intrinsic size in its own coordinate system (origin at 0,0). The
		// tree node's outer position is tracked separately in {@link TreeNode#getX()} /
		// {@link TreeNode#getY()}.
		for (TreeNode node : getNodes()) {
			node.getBox().distributeSize(context, 0, 0, node.getBox().getWidth(), node.getBox().getHeight());
		}

		// Measure each connection with its decorations. The packing uses their width to make the
		// entry stub long enough and their height to reserve space above the child.
		_entries.clear();
		for (TreeConnection conn : _connections) {
			TreeNode child = _nodeForAnchor.get(conn.getChild().getAnchor());
			if (child == null) {
				continue;
			}
			_entries.put(child, new EntryConnection(conn, child, _orientation));
		}

		// Bottom-up layout per root subtree (positions are relative to subtree origin).
		for (TreeNode root : _roots) {
			layoutSubtree(root);
		}

		// Stack root subtrees vertically into the global frame. In compact mode, the vertical
		// position of each root is determined by a per-box collision check against already-placed
		// roots (with _subtreeGapY clearance), so a shallow root can slide up alongside a deep
		// root's grandchildren subtree if their X-ranges do not conflict.
		List<Obstacle> placed = _compact ? new ArrayList<>() : null;
		double curY = 0;
		double maxRight = 0;
		boolean firstRoot = true;
		for (TreeNode root : _roots) {
			double minX = subtreeMinX(root);
			double dx = -minX;
			if (_compact) {
				shiftSubtree(root, dx, 0);
				List<Obstacle> candidate = new ArrayList<>();
				collectBoxes(root, candidate);
				double dy;
				if (firstRoot) {
					dy = -subtreeMinY(root);
					firstRoot = false;
				} else {
					// A subtree that rises above its root beside everything placed so far must
					// not rise above the start of the layout.
					dy = Math.max(minCompactDy(placed, candidate, _subtreeGapY), -subtreeMinY(root));
					dy = moveBelowCrossings(placed, candidate, dy, _subtreeGapY);
				}
				shiftSubtree(root, 0, dy);
				for (Obstacle cb : candidate) {
					placed.add(cb.shifted(dy));
				}
			} else {
				double minY = subtreeMinY(root);
				double dy;
				if (firstRoot) {
					dy = -minY;
					firstRoot = false;
				} else {
					dy = curY - minY + _subtreeGapY;
				}
				shiftSubtree(root, dx, dy);
			}
			curY = Math.max(curY, subtreeMaxY(root));
			maxRight = Math.max(maxRight, subtreeMaxX(root));
		}

		_width = maxRight;
		_height = curY;
		_orientation.setExtent(_width, _height);
	}

	/**
	 * Recursive bottom-up layout of one subtree. After this call, the subtree's nodes have
	 * positions in a local frame; the bounding box of the subtree is anchored at (0, 0) by
	 * {@link #normalizeSubtree(TreeNode)}.
	 */
	private void layoutSubtree(TreeNode node) {
		List<TreeNode> children = node.getChildren();
		if (children.isEmpty()) {
			node.setX(0);
			node.setY(0);
			return;
		}

		for (TreeNode child : children) {
			layoutSubtree(child);
		}

		if (_childSplitThreshold > 0 && children.size() > _childSplitThreshold) {
			if (_rowWise) {
				packGridRowWise(node);
			} else {
				packGridColumnWise(node);
			}
		} else {
			packLinear(node);
		}

		normalizeSubtree(node);
	}

	/**
	 * Linear packing: stack children vertically in a single column right of the parent.
	 *
	 * <p>
	 * Layout rule for the column gap: the bus sits at <code>parent.right + gapX/2</code>, the
	 * stub from bus to child is at least <code>gapX/2</code> long, and long enough for the widest
	 * decoration drawn above it ({@link #stubLength(List)}).
	 * </p>
	 *
	 * <p>
	 * In {@link #_compact compact} mode the children's subtrees are first aligned on a shared
	 * depth-column raster ({@link #rasterizeSiblingColumns(List)}): boxes of the same depth
	 * occupy the same column strip, and all buses between two depths share one X coordinate.
	 * Each child subtree is then placed as a rigid unit at the topmost vertical position where
	 * none of its boxes and connection lines conflicts with the already placed siblings
	 * ({@link #topmostFitDy(List, SubtreeBoxes, double)}) — with {@link #_siblingGapY} between
	 * the two subtree roots and {@link #_subtreeGapY} for every other pair. A small subtree
	 * following a deep sibling thereby slides up into existing free space (e.g. directly below
	 * the sibling's root), while a subtree that does not fit completely into free space remains
	 * below. In non-compact mode children are stacked strictly below the full bounding box of
	 * the previous sibling, separated by {@link #_siblingGapY}.
	 * </p>
	 *
	 * <p>
	 * A child with a {@link TreeNode#getColumnOffset() column offset} {@code n} starts in raster
	 * column {@code n} instead of column 0, its descendants follow accordingly. Its extended
	 * connection line from the parent's bus is an obstacle for the following siblings. In
	 * non-compact mode the raster is used only if a child has an offset; the height of the
	 * packing does not change then.
	 * </p>
	 */
	private void packLinear(TreeNode node) {
		List<TreeNode> children = node.getChildren();
		double stub = stubLength(children);
		double childOriginX = node.getWidth() + _gapX / 2 + stub;

		if (_compact) {
			rasterizeSiblingColumns(children);

			for (TreeNode child : children) {
				shiftSubtree(child, childOriginX - rasterOrigin(child), 0);
			}
			stackCompact(node.getWidth() + _gapX / 2, children);
		} else {
			// Align every child's outgoing-bus column to a single X derived from the widest
			// direct sibling. Without this each child's bus would sit greedily at its own right
			// edge plus _gapX/2 - a wider sibling's box would then poke past a narrower
			// sibling's bus column, producing a visual cross of box and bus line.
			if (hasColumnOffset(children)) {
				// A column offset is measured in the columns of the sibling subtrees.
				rasterizeSiblingColumns(children);
			} else {
				alignSiblingBuses(children);
			}

			double curY = 0;
			for (TreeNode child : children) {
				double dx = childOriginX - rasterOrigin(child);
				double dy = curY - subtreeMinY(child);
				shiftSubtree(child, dx, dy);
				curY = subtreeMaxY(child) + _siblingGapY;
			}
		}

		// Center parent based on parentAlign (between first and last child anchors).
		placeParent(node, children.get(0), children.get(children.size() - 1));
	}

	/**
	 * Places the subtrees of the given children, whose X positions are final, one after the other
	 * at the topmost free vertical position.
	 *
	 * @param parentBusX
	 *        X coordinate of the bus the connections into the children start from.
	 */
	private void stackCompact(double parentBusX, List<TreeNode> children) {
		// Per-child subtree boxes: the child's own box (root) vs. its descendants. Siblings share
		// the same direct parent, so their pairwise Y-clearance is _siblingGapY; every other pair
		// crosses a subtree boundary (root vs. other subtree's descendant, or descendant vs.
		// descendant) and uses _subtreeGapY.
		List<SubtreeBoxes> placed = new ArrayList<>();
		double prevAnchorMid = Double.NEGATIVE_INFINITY;
		for (TreeNode child : children) {
			SubtreeBoxes candidate = collectChild(parentBusX, child);
			double topDy = -subtreeMinY(child);
			double dy;
			if (prevAnchorMid == Double.NEGATIVE_INFINITY) {
				dy = topDy;
			} else {
				// The connections leave the parent's bus in the order they are declared in, so
				// a child must not be packed above the one before it. Free space beside an
				// earlier sibling's subtree is only usable as far as that order allows.
				// Constraining the search rather than its result keeps the position it finds
				// free of conflicts.
				dy = topmostFitDy(placed, candidate,
					Math.max(topDy, prevAnchorMid - anchorMid(child)));
			}
			shiftSubtree(child, 0, dy);
			placed.add(candidate.shifted(dy));
			prevAnchorMid = anchorMid(child);
		}
	}

	/**
	 * The {@link #collectSubtree(TreeNode) obstacles} of the given child's subtree, including its
	 * extended connection line.
	 *
	 * @param parentBusX
	 *        X coordinate of the bus the connection into the child starts from.
	 */
	private SubtreeBoxes collectChild(double parentBusX, TreeNode child) {
		SubtreeBoxes result = collectSubtree(child);
		if (child.getColumnOffset() > 0) {
			// The extended line from the parent's bus to the child crosses the columns the
			// child skips; no sibling may be placed onto it.
			addStub(parentBusX, child, result._descendants);
		}
		return result;
	}

	/**
	 * Aligns the children's subtrees on a shared depth-column raster.
	 *
	 * <p>
	 * The raster is measured over all sibling subtrees: column {@code d} is as wide as the
	 * largest extent of the boxes at depth {@code d} (the children form depth 0) before plus the
	 * largest extent after the column's alignment line ({@link #alignOffset(TreeNode)}), and the
	 * bus between depths {@code d} and {@code d + 1} sits {@code gapX/2} right of column
	 * {@code d}. Every node moves to its depth's alignment line and every parent's outgoing bus
	 * to the depth's shared bus position ({@link TreeNode#getBusXOverride() bus-X override}). This reserves the strip
	 * width a sibling's wider box needs in a column that another sibling's subtree passes
	 * through — the precondition for placing a following sibling into free space beside a
	 * preceding sibling's subtree without crossing its bus.
	 * </p>
	 *
	 * <p>
	 * A sub-grid parent keeps its internal grid geometry: only its main bus (and with it the
	 * complete grid block) moves to the shared bus position of its depth; measurement does not
	 * descend into the grid.
	 * </p>
	 *
	 * <p>
	 * Widening the columns therefore moves the nodes beside a sub-grid relative to the nodes within
	 * it. In {@link #_compact compact} mode, the vertical distances are checked in the widened
	 * columns, see {@link #restoreClearance(TreeNode)}.
	 * </p>
	 */
	private void rasterizeSiblingColumns(List<TreeNode> children) {
		List<double[]> cols = new ArrayList<>();
		for (TreeNode child : children) {
			measureColumns(child, child.getColumnOffset(), cols);
		}

		double[] colX = new double[cols.size()];
		double[] lineX = new double[cols.size()];
		double[] busX = new double[cols.size()];
		computeRaster(cols, colX, lineX, busX);

		for (TreeNode child : children) {
			applyRaster(child, child.getColumnOffset(), lineX, busX);
		}

		if (_compact) {
			for (TreeNode child : children) {
				restoreClearance(child);
			}
		}
	}

	/**
	 * Packs the children of the given node and of its descendants again, if moving them to other
	 * columns made them violate the vertical distances.
	 *
	 * <p>
	 * Only a sub-grid, which keeps its interior geometry, can come into conflict with the subtrees
	 * beside it; all other nodes of a column move together. Children without a conflict keep their
	 * positions, even if a higher position is free in the widened columns. The node itself keeps its
	 * position in any case.
	 * </p>
	 *
	 * @return Whether the subtree of the given node contains a sub-grid.
	 */
	private boolean restoreClearance(TreeNode node) {
		if (_gridInfos.containsKey(node)) {
			return true;
		}
		List<TreeNode> children = node.getChildren();
		boolean hasGrid = false;
		for (TreeNode child : children) {
			hasGrid |= restoreClearance(child);
		}
		if (hasGrid && !isClear(node.getBusXOverride(), children)) {
			double x = node.getX();
			double y = node.getY();
			stackCompact(node.getBusXOverride(), children);
			placeParent(node, children.get(0), children.get(children.size() - 1));
			node.setX(x);
			shiftSubtree(node, 0, y - node.getY());
		}
		return hasGrid;
	}

	/**
	 * Whether the subtrees of the given children keep the vertical distances of compact packing at
	 * their current positions.
	 *
	 * @param parentBusX
	 *        X coordinate of the bus the connections into the children start from.
	 */
	private boolean isClear(double parentBusX, List<TreeNode> children) {
		List<SubtreeBoxes> placed = new ArrayList<>();
		for (TreeNode child : children) {
			SubtreeBoxes candidate = collectChild(parentBusX, child);
			if (!fits(placed, candidate, 0)) {
				return false;
			}
			placed.add(candidate);
		}
		return true;
	}

	/**
	 * Computes the start ({@code colX}), the alignment line ({@code lineX}) and the bus
	 * position ({@code busX}) of each raster column from the column measures of
	 * {@link #measureColumns(TreeNode, int, List)}; column 0 starts at 0.
	 */
	private void computeRaster(List<double[]> cols, double[] colX, double[] lineX, double[] busX) {
		for (int d = 0; d < cols.size(); d++) {
			double[] col = cols.get(d);
			colX[d] = d == 0 ? 0 : busX[d - 1] + Math.max(_gapX / 2, columnDemand(col));
			lineX[d] = colX[d] + col[COL_BEFORE];
			busX[d] = lineX[d] + col[COL_AFTER] + _gapX / 2;
		}
	}

	/**
	 * A new column measure for {@link #measureColumns(TreeNode, int, List)}, see
	 * {@link #COL_BEFORE}, {@link #COL_AFTER}, {@link #COL_DECO} and {@link #COL_DECO_LINE}.
	 */
	private static double[] newColumn() {
		return new double[COL_SIZE];
	}

	/**
	 * Extent of the node's box before the alignment line of its column.
	 *
	 * <p>
	 * With {@link ColumnAlign#ANCHOR} the line runs through the center of the node's anchor
	 * (the anchor of a node without an anchor of its own is the node itself), otherwise along
	 * the start edge of the node.
	 * </p>
	 */
	private double alignOffset(TreeNode node) {
		if (!_anchorAlign) {
			return 0;
		}
		return node.getAnchorX() + 0.5 * node.getAnchorWidth();
	}

	/**
	 * Whether one of the given nodes is moved outwards by a column offset.
	 *
	 * @see TreeNode#getColumnOffset()
	 */
	private static boolean hasColumnOffset(List<TreeNode> nodes) {
		for (TreeNode node : nodes) {
			if (node.getColumnOffset() > 0) {
				return true;
			}
		}
		return false;
	}

	/**
	 * The X coordinate of the column start of a child's subtree, before the subtree is moved to
	 * its parent's column.
	 *
	 * <p>
	 * For a child with a {@link TreeNode#getColumnOffset() column offset}, the siblings were
	 * aligned on a raster starting at 0 ({@link #rasterizeSiblingColumns(List)}), and the child
	 * keeps its distance to the raster start. With {@link ColumnAlign#ANCHOR}, the siblings were
	 * aligned in a column starting at 0 as well, and the child keeps its distance to the column
	 * start ({@link #alignSiblingBuses(List)}). Every other subtree starts at its leftmost
	 * extent.
	 * </p>
	 */
	private double rasterOrigin(TreeNode child) {
		return child.getColumnOffset() > 0 || _anchorAlign ? 0 : subtreeMinX(child);
	}

	/**
	 * Adds the extended connection line from the bus at {@code busX} to the anchor of
	 * {@code child} to the obstacle list of compact packing: the line as phantom rectangle
	 * {@code [x, y, w, 0]}, and the box of the decorations drawn above it
	 * ({@link #addDecorations(double, TreeNode, List)}).
	 */
	private void addStub(double busX, TreeNode child, List<Obstacle> result) {
		result.add(new Obstacle(busX, lineY(child), child.getX() - busX, 0));
		addDecorations(busX, child, result);
	}

	/**
	 * Adds the box of the decorations drawn above the connection line from the bus at
	 * {@code busX} to {@code child} to the obstacle list of compact packing, if there are any.
	 *
	 * <p>
	 * The decorations are placed as
	 * {@link TreeConnectionOperations#draw(com.top_logic.graphic.blocks.svg.SvgWriter)} does:
	 * centered on the middle of the line, stacked upwards from the line. The line into a child
	 * with a {@link TreeNode#getColumnOffset() column offset} becomes longer, and its middle
	 * moves across the skipped columns, if the siblings of a parent node widen these columns.
	 * Therefore the space above the complete line is reserved for its decorations.
	 * </p>
	 */
	private void addDecorations(double busX, TreeNode child, List<Obstacle> result) {
		EntryConnection entry = _entries.get(child);
		if (entry._height == 0) {
			return;
		}
		double x;
		double width;
		if (child.getColumnOffset() > 0) {
			x = busX;
			width = child.getX() - busX;
		} else {
			TreeConnection connection = entry._connection;
			double lineEndX = child.getX() + child.getAnchorX() - connection.symbolLength(connection.getChild());
			x = (busX + lineEndX) / 2 - entry._width / 2;
			width = entry._width;
		}
		result.add(new Obstacle(Obstacle.Kind.DECORATION, x, lineY(child) - entry._height, width,
			entry._height));
	}

	/**
	 * Y coordinate of the connection line into the given child.
	 */
	private double lineY(TreeNode child) {
		TreeConnector connector = _entries.get(child)._connection.getChild();
		return child.getY() + child.getAnchorY() + connector.getConnectPosition() * child.getAnchorHeight();
	}

	/**
	 * Distance of the connection line from the given node to the given child to the top edge of
	 * the node's box.
	 */
	private double exitOffset(TreeNode node, TreeNode child) {
		TreeConnector connector = _entries.get(child)._connection.getParent();
		return node.getAnchorY() + connector.getConnectPosition() * node.getAnchorHeight();
	}

	/**
	 * Y coordinate of the connection line leaving the given node to the given child, see
	 * {@link #exitOffset(TreeNode, TreeNode)}.
	 */
	private double exitY(TreeNode node, TreeNode child) {
		TreeConnector connector = _entries.get(child)._connection.getParent();
		return node.getY() + node.getAnchorY() + connector.getConnectPosition() * node.getAnchorHeight();
	}

	/**
	 * Y coordinate of the upper end of a bus of a sub-grid.
	 *
	 * <p>
	 * A bus reaches to the lines into all children it feeds. The primary bus also reaches to all
	 * lines leaving the parent.
	 * </p>
	 *
	 * @param parent
	 *        The parent of the nodes in the sub-grid.
	 * @param index
	 *        Index of the bus in {@link GridInfo#getBusX()}, {@code 0} for the primary bus.
	 *
	 * @see #getGridBusBottom(TreeNode, int)
	 */
	public double getGridBusTop(TreeNode parent, int index) {
		double result = Double.POSITIVE_INFINITY;
		for (TreeNode child : fedChildren(parent, index)) {
			result = Math.min(result, lineY(child));
		}
		if (index == 0) {
			for (TreeNode child : parent.getChildren()) {
				result = Math.min(result, exitY(parent, child));
			}
		}
		return result;
	}

	/**
	 * Y coordinate of the lower end of a bus of a sub-grid.
	 *
	 * <p>
	 * In addition to the lines described at {@link #getGridBusTop(TreeNode, int)}, the buses of a
	 * {@link GridInfo.Kind#COLUMN_WISE} sub-grid reach to the {@link GridInfo#getBridgeY() bridge}
	 * connecting them.
	 * </p>
	 */
	public double getGridBusBottom(TreeNode parent, int index) {
		GridInfo gi = _gridInfos.get(parent);
		double result =
			gi.getKind() == GridInfo.Kind.COLUMN_WISE ? gi.getBridgeY() : Double.NEGATIVE_INFINITY;
		for (TreeNode child : fedChildren(parent, index)) {
			result = Math.max(result, lineY(child));
		}
		if (index == 0) {
			for (TreeNode child : parent.getChildren()) {
				result = Math.max(result, exitY(parent, child));
			}
		}
		return result;
	}

	/**
	 * The nodes in the sub-grid of the given parent whose lines start at the bus with the given
	 * index.
	 */
	private List<TreeNode> fedChildren(TreeNode parent, int index) {
		GridInfo gi = _gridInfos.get(parent);
		return gi.getKind() == GridInfo.Kind.COLUMN_WISE ? gi.getCols().get(index) : parent.getChildren();
	}

	/**
	 * Height by which the decorations of the connection into the given node rise above the top
	 * edge of the node's box.
	 *
	 * <p>
	 * This space is reserved above the box. It does not move the anchor of the node: a parent is
	 * placed relative to the anchors of its children.
	 * </p>
	 */
	private double overhang(TreeNode node) {
		EntryConnection entry = _entries.get(node);
		return entry == null ? 0 : Math.max(0, entry._height - entry._lineOffset);
	}

	/**
	 * Y coordinate of the top edge of the space reserved for the given node: the node's box
	 * including the {@link #overhang(TreeNode)} of its decorations.
	 */
	private double reservedTop(TreeNode node) {
		return node.getY() - overhang(node);
	}

	/**
	 * The space reserved for the given node, see {@link #reservedTop(TreeNode)}.
	 */
	private Obstacle reservedBox(TreeNode node) {
		return new Obstacle(Obstacle.Kind.CONTENT, node.getX(), reservedTop(node), node.getWidth(),
			node.getHeight() + overhang(node), overhang(node));
	}

	/**
	 * Records the maximum extent of the boxes before ({@link #COL_BEFORE}) and after
	 * ({@link #COL_AFTER}) the column's alignment line ({@link #alignOffset(TreeNode)}) and the
	 * space required by incoming decorations ({@link #columnDemand(double[])}) per depth for
	 * {@link #rasterizeSiblingColumns(List)}. Does not descend into sub-grid parents — their
	 * interior keeps its own geometry.
	 */
	private void measureColumns(TreeNode node, int depth, List<double[]> cols) {
		while (cols.size() <= depth) {
			cols.add(newColumn());
		}
		double[] col = cols.get(depth);
		double before = alignOffset(node);
		col[COL_BEFORE] = Math.max(col[COL_BEFORE], before);
		col[COL_AFTER] = Math.max(col[COL_AFTER], node.getWidth() - before);
		EntryConnection entry = _entries.get(node);
		if (entry != null) {
			col[COL_DECO] = Math.max(col[COL_DECO], entry._width);
			double inset = entry._inset - skippedLength(node);
			if (entry._width > 0 && inset > 0) {
				col[COL_DECO_LINE] = Math.max(col[COL_DECO_LINE], entry._width + inset + before);
			}
		}
		if (_gridInfos.containsKey(node)) {
			return;
		}
		for (TreeNode child : node.getChildren()) {
			measureColumns(child, depth + 1 + child.getColumnOffset(), cols);
		}
	}

	/**
	 * Moves {@code node} to its depth's raster column (with its alignment line onto the
	 * column's line {@code lineX}) and its outgoing bus to the depth's shared bus position;
	 * recurses into linear children. A sub-grid parent's whole grid block is shifted so that its
	 * main bus lands on the shared bus position.
	 */
	private void applyRaster(TreeNode node, int depth, double[] lineX, double[] busX) {
		double dx = lineX[depth] - alignOffset(node) - node.getX();
		if (dx != 0) {
			shiftSubtree(node, dx, 0);
		}
		if (node.getChildren().isEmpty()) {
			return;
		}
		node.setBusXOverride(busX[depth]);
		GridInfo gi = _gridInfos.get(node);
		if (gi != null) {
			double busDelta = busX[depth] - gi.getBusX()[0];
			if (busDelta != 0) {
				for (TreeNode grand : node.getChildren()) {
					shiftSubtree(grand, busDelta, 0);
				}
				gi.shift(busDelta, 0);
			}
			return;
		}
		for (TreeNode child : node.getChildren()) {
			applyRaster(child, depth + 1 + child.getColumnOffset(), lineX, busX);
		}
	}

	/**
	 * Box collection for a single (already laid out) subtree: the subtree's root box separated
	 * from its descendant boxes. Used by compact packing to distinguish sibling-root vs
	 * cross-subtree pairs when computing the minimum vertical shift.
	 */
	private static final class SubtreeBoxes {
		/** {@link TreeRenderInfo#reservedBox(TreeNode)} of the subtree's root node. */
		final Obstacle _root;

		/** Obstacles of every descendant (children, grandchildren, ...). */
		final List<Obstacle> _descendants;

		SubtreeBoxes(Obstacle root, List<Obstacle> descendants) {
			_root = root;
			_descendants = descendants;
		}

		/** Returns a copy with every box shifted by {@code dy} in Y. */
		SubtreeBoxes shifted(double dy) {
			List<Obstacle> desc = new ArrayList<>(_descendants.size());
			for (Obstacle descendant : _descendants) {
				desc.add(descendant.shifted(dy));
			}
			return new SubtreeBoxes(_root.shifted(dy), desc);
		}
	}

	/**
	 * Recursively collects every visual obstacle of the subtree rooted at {@code node}: each
	 * node's box with the space reserved above it ({@link #reservedBox(TreeNode)}), plus phantom
	 * rectangles for every internal node's connection graphics ({@link #addBus(TreeNode, List)}),
	 * so that compact placement never puts a sibling box onto a bus or stub line, nor decorations
	 * onto a box or line.
	 */
	private void collectBoxes(TreeNode node, List<Obstacle> result) {
		result.add(reservedBox(node));
		addBus(node, result);
		for (TreeNode child : node.getChildren()) {
			collectBoxes(child, result);
		}
	}

	/** Collects {@code node}'s subtree into a {@link SubtreeBoxes} (root + descendants). */
	private SubtreeBoxes collectSubtree(TreeNode node) {
		Obstacle root = reservedBox(node);
		List<Obstacle> desc = new ArrayList<>();
		addBus(node, desc);
		for (TreeNode child : node.getChildren()) {
			collectBoxes(child, desc);
		}
		return new SubtreeBoxes(root, desc);
	}

	/**
	 * Non-compact counterpart of {@link #rasterizeSiblingColumns(List)}, aligning the children
	 * and the depth-1 bus column only: moves each child so that its alignment line
	 * ({@link #alignOffset(TreeNode)}) lies on the line shared by all children, and shifts each
	 * child's descendants to the right so that every child of the current parent has its
	 * outgoing bus at the same X — {@code gapX/2} right of the children's column, which is as
	 * wide as the largest extent of the children before plus the largest extent after the shared
	 * line. The column starts at X = 0; with {@link ColumnAlign#START} a child's own box stays
	 * at X = 0, and only its descendant columns move. The {@link TreeNode#getBusXOverride()
	 * bus-X override} on each affected child records the new bus column so that connection
	 * drawing in {@link TreeLayoutOperations#distributeSize} uses it instead of recomputing
	 * the bus position from the child's box width. A child that is itself a sub-grid parent
	 * has its {@link GridInfo} shifted by the same amount, so that its bus and stub rendering
	 * (which takes the bar X from the {@link GridInfo}) stays aligned with the shifted
	 * descendant columns — and in particular does not cross a compacted sibling placed in the
	 * space left of the shared bus column.
	 *
	 * <p>
	 * Must be called before children are shifted into the parent's frame: the override is
	 * stored in the child's local frame and is updated by {@link #shiftSubtree} together with
	 * the rest of the subtree when the child is moved to {@code childOriginX}.
	 * </p>
	 */
	private void alignSiblingBuses(List<TreeNode> children) {
		double before = 0;
		double after = 0;
		for (TreeNode child : children) {
			double offset = alignOffset(child);
			before = Math.max(before, offset);
			after = Math.max(after, child.getWidth() - offset);
		}
		double columnWidth = before + after;
		for (TreeNode child : children) {
			double dx = before - alignOffset(child);
			if (dx != 0) {
				shiftSubtree(child, dx, 0);
			}
			if (child.getChildren().isEmpty()) {
				continue;
			}
			double extra = columnWidth - dx - child.getWidth();
			if (extra > 0) {
				for (TreeNode grand : child.getChildren()) {
					shiftSubtree(grand, extra, 0);
				}
				GridInfo gi = _gridInfos.get(child);
				if (gi != null) {
					gi.shift(extra, 0);
				}
			}
			child.setBusXOverride(columnWidth + _gapX / 2);
		}
	}

	/**
	 * Appends width- or height-0 phantom rectangles representing {@code node}'s outgoing
	 * connection graphics to {@code result}, if {@code node} has children. Compact packing
	 * treats these as obstacles so that no sibling box is placed onto a drawn line.
	 *
	 * <p>
	 * For a linear parent this is the vertical bus alone (at the {@link
	 * TreeNode#getBusXOverride() bus-X override} or {@code node.right + _gapX/2}, spanning the
	 * lines at the anchors of {@code node} and its direct children): the parent stem and the stubs
	 * into the children stay between the bus and the adjacent column strips and cannot cross
	 * sibling boxes, they are only kept free of decorations ({@link Obstacle.Kind#INNER_LINE}).
	 * Only the extended stub into a child with a {@link TreeNode#getColumnOffset() column offset}
	 * crosses the skipped columns and is added as well. The decorations of every
	 * connection are added, since the columns of another subtree may lie elsewhere: the subtrees
	 * of different roots and the interior of a sub-grid are not aligned on a common raster. A
	 * sub-grid parent's stubs, in contrast, cross its sub-column strips, so
	 * {@link #addGridBus(TreeNode, GridInfo, List)} contributes the complete line set.
	 * </p>
	 */
	private void addBus(TreeNode node, List<Obstacle> result) {
		List<TreeNode> children = node.getChildren();
		if (children.isEmpty()) {
			return;
		}
		GridInfo gi = _gridInfos.get(node);
		if (gi != null) {
			addGridBus(node, gi, result);
			return;
		}
		double busX = node.hasBusXOverride()
			? node.getBusXOverride()
			: node.getX() + node.getWidth() + _gapX / 2;
		double parentRight = node.getX() + node.getAnchorX() + node.getAnchorWidth();
		double topY = Double.POSITIVE_INFINITY;
		double botY = Double.NEGATIVE_INFINITY;
		for (TreeNode child : children) {
			double exitY = exitY(node, child);
			double childY = lineY(child);
			topY = Math.min(topY, Math.min(exitY, childY));
			botY = Math.max(botY, Math.max(exitY, childY));
			result.add(new Obstacle(Obstacle.Kind.INNER_LINE, parentRight, exitY, busX - parentRight, 0));
		}
		result.add(new Obstacle(busX, topY, 0, botY - topY));
		for (TreeNode child : children) {
			if (child.getColumnOffset() > 0) {
				addStub(busX, child, result);
			} else {
				result.add(new Obstacle(Obstacle.Kind.INNER_LINE, busX, lineY(child), child.getX() - busX, 0));
				addDecorations(busX, child, result);
			}
		}
	}

	/**
	 * Grid variant of {@link #addBus(TreeNode, List)}: the lines from the parent to the primary
	 * bus, the vertical buses, the stubs from the bus across the sub-columns into each child, the
	 * bottom bridge of a column-wise grid, and the stems and shared child bus of subtree-bearing
	 * row-wise sub-grid children, together with the decorations of the stubs. These lines cross
	 * sub-column strips, so compact packing must not place a sibling box into the seemingly free
	 * space they run through.
	 */
	private void addGridBus(TreeNode node, GridInfo gi, List<Obstacle> result) {
		double[] busX = gi.getBusX();
		double parentRight = node.getX() + node.getAnchorX() + node.getAnchorWidth();
		for (TreeNode child : node.getChildren()) {
			result.add(new Obstacle(parentRight, exitY(node, child), busX[0] - parentRight, 0));

			double childBusX = gi.getBarPositionFor(child);
			double childLeft = child.getX();
			result.add(new Obstacle(Math.min(childBusX, childLeft), lineY(child),
				Math.abs(childLeft - childBusX), 0));
			addDecorations(childBusX, child, result);
		}
		for (int index = 0; index < busX.length; index++) {
			double topY = getGridBusTop(node, index);
			result.add(new Obstacle(busX[index], topY, 0, getGridBusBottom(node, index) - topY));
		}

		if (gi.getKind() == GridInfo.Kind.COLUMN_WISE) {
			result.add(new Obstacle(busX[0], gi.getBridgeY(), busX[busX.length - 1] - busX[0], 0));
			return;
		}

		double childBusTop = Double.POSITIVE_INFINITY;
		double childBusBot = Double.NEGATIVE_INFINITY;
		for (TreeNode child : node.getChildren()) {
			double childRight = child.getX() + child.getAnchorX() + child.getAnchorWidth();
			for (TreeNode grand : child.getChildren()) {
				double exitY = exitY(child, grand);
				double grandY = lineY(grand);
				result.add(new Obstacle(childRight, exitY, gi.getChildBusX() - childRight, 0));
				childBusTop = Math.min(childBusTop, Math.min(exitY, grandY));
				childBusBot = Math.max(childBusBot, Math.max(exitY, grandY));
				if (child.getColumnOffset() > 0) {
					// The extended stub crosses the post-grid columns skipped by the offset.
					addStub(gi.getChildBusX(), grand, result);
				}
			}
		}
		if (childBusTop <= childBusBot) {
			result.add(new Obstacle(gi.getChildBusX(), childBusTop, 0, childBusBot - childBusTop));
		}
	}

	/**
	 * Y coordinate of the node anchor's vertical mid-point.
	 */
	private double anchorMid(TreeNode node) {
		return node.getY() + node.getAnchorY() + 0.5 * node.getAnchorHeight();
	}

	/**
	 * Topmost vertical position (as shift to apply to {@code candidate}) at which the candidate
	 * subtree fits without conflicting with any already {@code placed} sibling subtree.
	 *
	 * <p>
	 * Tried positions are {@code topDy} (the top of the packing) and, for every pair of a
	 * placed obstacle and a candidate box that share X range, the position placing the
	 * candidate box directly below that obstacle. The first (topmost) conflict-free position
	 * wins; the position below all overlapping obstacles is always conflict-free, so the search
	 * cannot fail. Clearances match {@link #fits(List, SubtreeBoxes, double)}:
	 * {@link #_siblingGapY} between the two subtree roots (direct siblings under the same
	 * parent), {@link #_subtreeGapY} for every pair that crosses the subtree boundary
	 * (root↔descendant or descendant↔descendant).
	 * </p>
	 */
	private double topmostFitDy(List<SubtreeBoxes> placed, SubtreeBoxes candidate, double topDy) {
		TreeSet<Double> tries = new TreeSet<>();
		tries.add(topDy);
		double below = Double.NEGATIVE_INFINITY;
		for (SubtreeBoxes pst : placed) {
			below = Math.max(below, enterTry(tries, pst._root, candidate._root, _siblingGapY, topDy));
			for (Obstacle cd : candidate._descendants) {
				below = Math.max(below, enterTry(tries, pst._root, cd, _subtreeGapY, topDy));
			}
			for (Obstacle pd : pst._descendants) {
				below = Math.max(below, enterTry(tries, pd, candidate._root, _subtreeGapY, topDy));
				for (Obstacle cd : candidate._descendants) {
					below = Math.max(below, enterTry(tries, pd, cd, _subtreeGapY, topDy));
				}
			}
		}
		if (below == Double.NEGATIVE_INFINITY) {
			// Candidate's X extent disjoint from everything placed: no Y constraint at all -
			// keep the natural top-of-subtree position.
			return topDy;
		}
		for (double dy : tries) {
			if (fits(placed, candidate, dy)) {
				return dy;
			}
		}
		return below;
	}

	/**
	 * Registers the position that places the candidate box {@code cb} directly below the placed
	 * box {@code pb} as a try position for {@link #topmostFitDy(List, SubtreeBoxes, double)} —
	 * provided the two boxes share X range (see {@link Obstacle#affects(Obstacle)} and
	 * {@link Obstacle#mayCross(Obstacle)}) and the position is not above {@code topDy} — and
	 * returns it as this pair's contribution to the below-everything fallback.
	 */
	private double enterTry(TreeSet<Double> tries, Obstacle pb, Obstacle cb, double gapY, double topDy) {
		if (!pb.affects(cb) && !pb.mayCross(cb)) {
			return Double.NEGATIVE_INFINITY;
		}
		double dy = pb.bottom() + gapY - cb._y;
		if (dy >= topDy) {
			tries.add(dy);
		}
		return dy;
	}

	/**
	 * Whether the candidate, shifted by {@code dy}, conflicts with none of the placed sibling
	 * subtrees.
	 */
	private boolean fits(List<SubtreeBoxes> placed, SubtreeBoxes candidate, double dy) {
		double siblingGapY = _siblingGapY - ROUNDING_TOLERANCE;
		double subtreeGapY = _subtreeGapY - ROUNDING_TOLERANCE;
		for (SubtreeBoxes pst : placed) {
			if (conflicts(pst._root, candidate._root, dy, siblingGapY)) {
				return false;
			}
			for (Obstacle cd : candidate._descendants) {
				if (conflicts(pst._root, cd, dy, subtreeGapY)) {
					return false;
				}
			}
			for (Obstacle pd : pst._descendants) {
				if (conflicts(pd, candidate._root, dy, subtreeGapY)) {
					return false;
				}
				for (Obstacle cd : candidate._descendants) {
					if (conflicts(pd, cd, dy, subtreeGapY)) {
						return false;
					}
				}
			}
		}
		return true;
	}

	/**
	 * Whether the placed box {@code pb} and the candidate box {@code cb}, shifted by
	 * {@code dy}, share X range (see {@link Obstacle#affects(Obstacle)}) and violate the
	 * vertical clearance {@code gapY}, or one of them is a line running through the other one.
	 */
	private boolean conflicts(Obstacle pb, Obstacle cb, double dy, double gapY) {
		if (pb.crosses(cb, dy, 0)) {
			return true;
		}
		if (!pb.affects(cb)) {
			return false;
		}
		double top = cb._y + dy;
		return top < pb.bottom() + gapY && top + cb._h + gapY > pb._y;
	}

	/**
	 * The topmost vertical shift of at least {@code dy} to apply to {@code candidate} so that no
	 * line runs through a node ({@link Obstacle#crosses(Obstacle, double, double)}).
	 *
	 * <p>
	 * A candidate that has to be moved keeps the distance {@code gapY} between lines and nodes.
	 * </p>
	 */
	private static double moveBelowCrossings(List<Obstacle> placed, List<Obstacle> candidate, double dy,
			double gapY) {
		double result = dy;
		double gap = 0;
		while (true) {
			double next = result;
			for (Obstacle pb : placed) {
				for (Obstacle cb : candidate) {
					if (pb.crosses(cb, result, gap)) {
						next = Math.max(next, pb.bottom() + gapY - cb._y - cb._overhang);
					}
				}
			}
			if (next == result) {
				return result;
			}
			result = next;
			gap = gapY;
		}
	}

	/**
	 * Minimum vertical shift to apply to {@code candidate} (a flat list of boxes belonging to a
	 * single subtree) so that no candidate box overlaps any {@code placed} box, with
	 * {@code _gapX} horizontal and {@code gapY} vertical clearance. Used when every pair crosses
	 * a subtree boundary (e.g. root-level stacking of independent root subtrees).
	 */
	private double minCompactDy(List<Obstacle> placed, List<Obstacle> candidate, double gapY) {
		double dy = Double.NEGATIVE_INFINITY;
		for (Obstacle pb : placed) {
			for (Obstacle cb : candidate) {
				dy = Math.max(dy, yClearance(pb, cb, gapY));
			}
		}
		return dy == Double.NEGATIVE_INFINITY ? 0 : dy;
	}

	/**
	 * Y-shift the candidate {@code cb} must receive so that it clears the placed box {@code pb}
	 * by {@code gapY} vertically — provided the two boxes overlap in X (see
	 * {@link Obstacle#affects(Obstacle)}). Returns {@link Double#NEGATIVE_INFINITY} when
	 * the X extents are disjoint and no Y constraint applies.
	 *
	 * <p>
	 * "Disjoint in X" means non-overlapping ranges without any horizontal clearance: the column
	 * structure of the tree layout already enforces a horizontal gap between subtree columns,
	 * so any X-disjoint pair is safely separated horizontally. Using a wider clearance
	 * threshold here would force unnecessary Y-stacking for slightly-mismatched box widths
	 * (e.g. a wider leaf above a narrower subtree-bearing sibling would push the subtree's
	 * grandchildren down even though they sit in the next column over).
	 * </p>
	 */
	private double yClearance(Obstacle pb, Obstacle cb, double gapY) {
		if (!pb.affects(cb)) {
			return Double.NEGATIVE_INFINITY;
		}
		return pb.bottom() + gapY - cb._y;
	}

	/**
	 * Length of the stub from the bus to the start of the column of the given children: at least
	 * {@code gapX/2}, and long enough for the decorations of all children.
	 */
	private double stubLength(List<TreeNode> children) {
		double before = 0;
		for (TreeNode child : children) {
			if (child.getColumnOffset() == 0) {
				before = Math.max(before, alignOffset(child));
			}
		}
		double result = _gapX / 2;
		for (TreeNode child : children) {
			double extension = child.getColumnOffset() > 0 ? skippedLength(child) : before - alignOffset(child);
			result = Math.max(result, stubDemand(child, extension));
		}
		return result;
	}

	/**
	 * Length of the stub from the bus to the start of the given node's column that is required
	 * for the decorations to fit between the bus and the symbol at the node, without covering
	 * the node.
	 *
	 * @param extension
	 *        Distance from the start of the column to the start of the node's box; the line into
	 *        the node is longer than the stub by this length.
	 */
	private double stubDemand(TreeNode node, double extension) {
		EntryConnection entry = _entries.get(node);
		if (entry == null || entry._width == 0) {
			return 0;
		}
		return entry._width + Math.max(0, entry._inset - extension);
	}

	/**
	 * Length that the line into the given node has at least in the columns skipped by its
	 * {@link TreeNode#getColumnOffset() column offset}.
	 */
	private double skippedLength(TreeNode node) {
		return node.getColumnOffset() * _gapX;
	}

	/**
	 * Length of the stubs into the column with the given measure required for the decorations,
	 * see {@link #stubDemand(TreeNode, double)}.
	 */
	private static double columnDemand(double[] col) {
		return Math.max(col[COL_DECO], col[COL_DECO_LINE] - col[COL_BEFORE]);
	}

	/**
	 * Column-wise grid packing (legacy): distribute children into <code>R = childSplitThreshold</code>
	 * rows × <code>C = ⌈N/R⌉</code> sub-columns, column-major. Each sub-column packs independently
	 * in Y; a bottom-bridge is placed below the deepest sub-column connecting all sub-column buses.
	 *
	 * <p>
	 * If a child of a sub-column has a {@link TreeNode#getColumnOffset() column offset}, the
	 * subtrees of that sub-column are aligned on a shared raster
	 * ({@link #rasterizeSiblingColumns(List)}) and the child starts in the raster column given
	 * by its offset. The sub-column is widened accordingly, the stub from the sub-column's bus
	 * into the child is extended.
	 * </p>
	 *
	 * <p>
	 * With {@link ColumnAlign#ANCHOR} the children of each sub-column are aligned at the centers
	 * of their anchors ({@link #alignSiblingBuses(List)}).
	 * </p>
	 */
	private void packGridColumnWise(TreeNode node) {
		List<TreeNode> children = node.getChildren();
		int M = children.size();
		int R = Math.min(M, _childSplitThreshold);
		int C = (M + R - 1) / R;

		// Column-major distribution: children 0..R-1 go into sub-column 0, etc.
		List<List<TreeNode>> cols = new ArrayList<>(C);
		for (int c = 0; c < C; c++) {
			cols.add(new ArrayList<>());
		}
		for (int i = 0; i < M; i++) {
			cols.get(i / R).add(children.get(i));
		}

		// A column offset is measured in the columns of the subtrees in the same sub-column. The
		// raster origin is the start of the sub-column. Without an offset, the children of a
		// sub-column are aligned at their anchors, if requested.
		for (int c = 0; c < C; c++) {
			if (hasColumnOffset(cols.get(c))) {
				rasterizeSiblingColumns(cols.get(c));
			} else if (_anchorAlign) {
				alignSiblingBuses(cols.get(c));
			}
		}

		// Sub-column widths from subtree bboxes.
		double[] colW = new double[C];
		for (int c = 0; c < C; c++) {
			double w = 0;
			for (TreeNode ch : cols.get(c)) {
				w = Math.max(w, subtreeMaxX(ch) - rasterOrigin(ch));
			}
			colW[c] = w;
		}

		// X positions per sub-column. Each bus sits gapX/2 to the right of the previous column's
		// right edge (or the parent's right edge for column 0); the stub from the bus into the
		// child column is long enough for the decorations drawn above it, see stubLength().
		double[] colX = new double[C];
		double[] busX = new double[C];
		double prevRight = node.getWidth();
		for (int c = 0; c < C; c++) {
			busX[c] = prevRight + _gapX / 2;
			colX[c] = busX[c] + stubLength(cols.get(c));
			prevRight = colX[c] + colW[c];
		}

		// Pack each sub-column independently.
		double maxBottom = 0;
		for (int c = 0; c < C; c++) {
			double curY = 0;
			for (TreeNode ch : cols.get(c)) {
				double dx = colX[c] - rasterOrigin(ch);
				double dy = curY - subtreeMinY(ch);
				shiftSubtree(ch, dx, dy);
				curY = subtreeMaxY(ch) + _siblingGapY;
			}
			maxBottom = Math.max(maxBottom, curY - _siblingGapY);
		}

		double bridgeY = maxBottom + _bridgeGapY;
		_gridInfos.put(node, GridInfo.columnWise(cols, colX, colW, busX, bridgeY));

		// Center parent against first/last child of the primary sub-column.
		List<TreeNode> primary = cols.get(0);
		placeParent(node, primary.get(0), primary.get(primary.size() - 1));
	}

	/**
	 * Row-wise grid packing: only the direct children sit in the sub-grid, distributed row-major
	 * over <code>C = childSplitThreshold</code> sub-columns. The subtrees of those direct children
	 * are routed to a single post-grid column to the right of the sub-grid (so depth↔X
	 * correspondence is preserved for grandchildren and deeper). One vertical bus is routed just
	 * outside the sub-grid (at {@code childBusX}, {@code gapX/2} right of the last sub-column) —
	 * both the parent's fan-out to the direct children and any sub-grid-child→subtree connection use this bus.
	 *
	 * <p>Sub-grid Y-positions are computed adaptively. The tightest possible step between
	 * consecutive children is {@code stepMin = h/2 + sibblingGapY} (so a bus stub passes by the
	 * next-column siblings exactly {@code sibblingGapY} away from their box edge — the minimum
	 * node-to-node distance). The decorations above a stub keep the same distance to the boxes the
	 * stub passes by, and the space they need above the child's box ({@link #overhang(TreeNode)})
	 * is a part of the child's cell. Three constraints can push a child further down:</p>
	 * <ol>
	 * <li>Bus-stub clearance from siblings in earlier sub-columns of the same row.</li>
	 * <li>Box clearance to the previous child in the same sub-column (across rows).</li>
	 * <li>For subtree-bearing children: non-overlap with the bus extent of any earlier
	 * subtree-bearing sibling at the shared {@code childBusX}.</li>
	 * </ol>
	 *
	 * <p>A sub-grid child with a {@link TreeNode#getColumnOffset() column offset} {@code n} keeps
	 * the cell of the row-major placement; its descendant block starts {@code n} raster columns
	 * further out in the post-grid area ({@link #postGridRaster(List)}), the stubs from the
	 * shared child bus into the block are extended accordingly.</p>
	 *
	 * <p>With {@link ColumnAlign#ANCHOR} the children of each sub-column are aligned at the
	 * centers of their anchors, and so are the grandchildren of the descendant blocks placed one
	 * below the other in the post-grid area ({@link #postGridLines(List)}).</p>
	 */
	private void packGridRowWise(TreeNode node) {
		List<TreeNode> children = node.getChildren();
		int M = children.size();
		// Number of sub-columns: explicit subGridCols if set, otherwise the threshold doubles as
		// the column count.
		int colCount = _subGridCols > 0 ? _subGridCols : _childSplitThreshold;
		int C = Math.min(M, colCount);
		// Sub-column where child 0 lands. Child n lands in column (n + startCol) mod C, so a
		// positive startCol leaves the first startCol cells of row 0 empty (the top-left of the
		// sub-grid). Normalized to the range [0, C-1].
		int startCol = C > 0 ? ((_subGridStartCol % C) + C) % C : 0;

		// Sub-column widths: largest extent of the direct-child boxes before plus largest extent
		// after the sub-column's alignment line. Direct children sit in the sub-grid; their
		// subtrees are shifted out to postGridX, so colW only depends on the boxes of the
		// children placed in that column (not their subtree bbox).
		double[] colBefore = new double[C];
		double[] colAfter = new double[C];
		for (int i = 0; i < M; i++) {
			int c = (i + startCol) % C;
			TreeNode child = children.get(i);
			double before = alignOffset(child);
			colBefore[c] = Math.max(colBefore[c], before);
			colAfter[c] = Math.max(colAfter[c], child.getWidth() - before);
		}
		double[] colW = new double[C];
		for (int c = 0; c < C; c++) {
			colW[c] = colBefore[c] + colAfter[c];
		}

		// Length of the stubs from the parent bus into each sub-column required for decorations.
		double[] colDemand = new double[C];
		for (int i = 0; i < M; i++) {
			int c = (i + startCol) % C;
			TreeNode child = children.get(i);
			colDemand[c] = Math.max(colDemand[c], stubDemand(child, colBefore[c] - alignOffset(child)));
		}

		// X positions: parent bus and sub-columns. The stubs into a follow-up sub-column pass the
		// sub-columns before and are mostly long enough for their decorations.
		double busX = node.getWidth() + _gapX / 2;
		double[] colX = new double[C];
		colX[0] = busX + Math.max(_gapX / 2, colDemand[0]);
		for (int c = 1; c < C; c++) {
			colX[c] = Math.max(colX[c - 1] + colW[c - 1] + _gapX, busX + colDemand[c]);
		}

		// Start of the raster columns of the post-grid area, relative to postGridX. A sub-grid
		// child with a column offset n keeps its cell; its descendant block starts in raster
		// column n of the post-grid area.
		double[] postColX = hasColumnOffset(children) ? postGridRaster(children) : null;

		// Alignment line of the grandchildren in each raster column of the post-grid area,
		// relative to the start of a descendant block, see blockLine().
		double[] postLine = _anchorAlign ? postGridLines(children) : null;

		// X positions: post-grid column and child bus. The natural start of the post-grid column
		// is gapX/2 right of the child bus; it moves outwards, if the decorations of the
		// grandchildren need longer stubs.
		double naturalPostGridX = colX[C - 1] + colW[C - 1] + _gapX;
		double childBusX = naturalPostGridX - _gapX / 2;
		double postGridX = naturalPostGridX;
		for (TreeNode child : children) {
			if (_gridInfos.containsKey(child)) {
				// The sub-grid of the child contains the stubs from its own bus.
				continue;
			}
			double blockStart = blockStart(child, 0, postColX, postLine);
			double blockMinX = blockMinX(child);
			for (TreeNode grand : child.getChildren()) {
				double extension = blockStart + grand.getX() - blockMinX;
				postGridX = Math.max(postGridX, childBusX + stubDemand(grand, extension));
			}
		}

		// Adaptive Y stack with per-column bottom, per-column "max past stub Y crossing this col"
		// (from past children whose own col is > this col), and bus-bottom tracking. curYPost is
		// the post-grid contour: the topmost Y where the next descendant block may start without
		// colliding with an earlier block (or its bus at childBusX). It is a lower bound only —
		// a block's preferred position is the one its own subtree packing produced.
		double[] prevColBottom = new double[C];
		Arrays.fill(prevColBottom, Double.NEGATIVE_INFINITY);
		double[] prevStubsCrossingCol = new double[C];
		Arrays.fill(prevStubsCrossingCol, Double.NEGATIVE_INFINITY);
		double prevBusBottom = Double.NEGATIVE_INFINITY;
		double curYPost = Double.NEGATIVE_INFINITY;
		// Lower edge of the decorations in all descendant blocks placed so far.
		double decorationsBottom = Double.NEGATIVE_INFINITY;
		// All nodes placed so far.
		List<Obstacle> placedNodes = new ArrayList<>();

		for (int i = 0; i < M; i++) {
			TreeNode ch = children.get(i);
			int c = (i + startCol) % C;
			// The cell of the child: its box and the space its decorations need above the box.
			double overhang = overhang(ch);
			double h = ch.getHeight() + overhang;
			// Offset of the stub within the cell, and of its topmost point: the line, or the top
			// edge of the decorations stacked on it.
			EntryConnection entry = _entries.get(ch);
			double stubOffset = entry._lineOffset + overhang;
			double stubTop = stubOffset - entry._height;
			boolean hasSubtree = !ch.getChildren().isEmpty();
			// Offsets of the topmost and lowest line from ch to its children within the cell.
			double stemTop = Double.POSITIVE_INFINITY;
			double stemBottom = Double.NEGATIVE_INFINITY;
			for (TreeNode grand : ch.getChildren()) {
				double stem = exitOffset(ch, grand) + overhang;
				stemTop = Math.min(stemTop, stem);
				stemBottom = Math.max(stemBottom, stem);
			}

			double yi = 0;
			// (1) Bus-stub clearance: the stub at yi + stubOffset with its decorations, which start
			// at yi + stubTop, must clear (by sibblingGapY) the boxes of all previously placed
			// children in earlier sub-columns of the same row — my stub passes through their
			// column at this Y, so it must sit below their box bottom plus sibblingGapY.
			for (int cprev = 0; cprev < c; cprev++) {
				double bound = prevColBottom[cprev] + _siblingGapY - stubTop;
				if (bound > yi) {
					yi = bound;
				}
			}
			// (2) Same sub-column: box clearance to previous child in this column.
			if (prevColBottom[c] > Double.NEGATIVE_INFINITY) {
				double bound = prevColBottom[c] + _siblingGapY;
				if (bound > yi) {
					yi = bound;
				}
			}
			// (3) Bus non-overlap for subtree-bearing children.
			if (hasSubtree && prevBusBottom > Double.NEGATIVE_INFINITY) {
				double bound = prevBusBottom + _siblingGapY - stemTop;
				if (bound > yi) {
					yi = bound;
				}
			}
			// The bus of a child with a sub-grid of its own and a column offset does not run at
			// childBusX but right in front of its descendant block. The line to this bus and the
			// bus itself pass the earlier descendant blocks in the space where their decorations
			// are, so they start below these decorations.
			if (ch.getColumnOffset() > 0 && _gridInfos.containsKey(ch)) {
				yi = Math.max(yi, decorationsBottom + _siblingGapY - stemTop);
			}
			// (4) Past-stub clearance for my BOX: any stub from a previously placed child in a
			// later sub-column (c_past > c) crosses my column at that stub's Y; my box must not
			// contain such a stub Y (with sibblingGapY clearance). prevStubsCrossingCol[c] tracks
			// the maximum past stub Y that crosses my column.
			if (prevStubsCrossingCol[c] > Double.NEGATIVE_INFINITY) {
				double bound = prevStubsCrossingCol[c] + _siblingGapY;
				if (bound > yi) {
					yi = bound;
				}
			}

			double childX = colX[c] + colBefore[c] - alignOffset(ch);
			GridInfo chGrid = _gridInfos.get(ch);
			if (hasSubtree) {
				// (5) The lines from ch to its own children pass the later sub-columns up to the bus
				// feeding the children. They and the bus, which leads down to the descendant block
				// below all earlier ones, must not run through a node placed before.
				double childBusXForCh = chGrid == null ? childBusX
					: chGrid.getBusX()[0]
						+ descendantShift(ch, postGridX, naturalPostGridX, childBusX, postColX, postLine);
				double childRight = childX + ch.getAnchorX() + ch.getAnchorWidth();
				List<Obstacle> lines = new ArrayList<>();
				for (TreeNode grand : ch.getChildren()) {
					lines.add(new Obstacle(Obstacle.Kind.INNER_LINE, childRight, exitOffset(ch, grand) + overhang,
						childBusXForCh - childRight, 0));
				}
				lines.add(new Obstacle(Obstacle.Kind.INNER_LINE, childBusXForCh, stemTop, 0,
					Double.POSITIVE_INFINITY));
				yi = moveBelowCrossings(placedNodes, lines, yi, _siblingGapY);
			}

			// 1. Place ch's whole subtree at the sub-grid slot (colX[c], yi), with ch's alignment
			// line on the sub-column's line.
			double dxAll = childX - ch.getX();
			double dyAll = yi + overhang - ch.getY();
			shiftSubtree(ch, dxAll, dyAll);

			if (hasSubtree) {
				// 2. Shift only the descendants to the post-grid: shift the entire ch-subtree
				// (so ch's _gridInfo, if any, follows) and unshift ch alone, leaving ch in the
				// sub-grid slot but its children in the post-grid column.
				double grandMinY = Double.POSITIVE_INFINITY;
				double grandMinLineY = Double.POSITIVE_INFINITY;
				for (TreeNode grand : ch.getChildren()) {
					grandMinY = Math.min(grandMinY, subtreeMinY(grand));
					grandMinLineY = Math.min(grandMinLineY, lineY(grand));
				}

				// (3b) Bus non-overlap at childBusX, second half: my bus.top is
				// min(line leaving ch, topmost line into a grandchild). Constraint (3) above only
				// handles the half at ch (by pushing yi up). For the grandchild half we
				// push curYPost up so that the topmost line into a grandchild lands
				// sibblingGapY below the deepest past bus bottom. Without this, a parent with a
				// shallow subtree (few/short post-grid descendants) following a parent with a
				// deep anchor (long label above the anchor → big offset of the line) would have its
				// bus.top at the grandchild side overlap with the past bus at childBusX.
				if (prevBusBottom > Double.NEGATIVE_INFINITY) {
					double curYPostMin = prevBusBottom + _siblingGapY - (grandMinLineY - grandMinY);
					if (curYPost < curYPostMin) {
						curYPost = curYPostMin;
					}
				}

				double dxDesc = descendantShift(ch, postGridX, naturalPostGridX, childBusX, postColX, postLine);
				// Y: the subtree packing already placed ch relative to its children according to
				// parentAlign/parentOffset (placeParent), and the slot shift above moved that
				// geometry rigidly — so the preferred Y-shift is zero. Push the block down to
				// the post-grid contour only when the preferred position would collide with an
				// earlier descendant block or its bus at childBusX.
				double dyDesc = Math.max(0, curYPost - grandMinY);
				shiftSubtree(ch, dxDesc, dyDesc);
				ch.setX(ch.getX() - dxDesc);
				ch.setY(ch.getY() - dyDesc);
				// ch's outgoing-bus X: just outside the sub-grid, regardless of where ch's
				// natural bus would land. Used by drawLinearConn / barPosition for ch's outgoing
				// connections; if ch itself is high-fan-out and has its own GridInfo the
				// shiftSubtree above already moved its primary bus to the same childBusX.
				ch.setBusXOverride(childBusX);

				// Track this parent's bus bottom for constraint (3) on subsequent children. The
				// bus extends from min(line leaving ch, all lines into grandchildren) to max(...);
				// only max matters here.
				double busBot = yi + stemBottom;
				for (TreeNode grand : ch.getChildren()) {
					busBot = Math.max(busBot, lineY(grand));
				}
				if (busBot > prevBusBottom) {
					prevBusBottom = busBot;
				}

				// Advance post-grid contour: deepest descendant bottom + sibblingGapY.
				double grandBottom = Double.NEGATIVE_INFINITY;
				for (TreeNode grand : ch.getChildren()) {
					decorationsBottom = Math.max(decorationsBottom, decorationsBottom(grand));
					double b = subtreeMaxY(grand);
					if (b > grandBottom) {
						grandBottom = b;
					}
				}
				if (ch.getColumnOffset() > 0 && chGrid != null) {
					// The bus does not run at childBusX but within the post-grid area, and so
					// does the line leading to it.
					grandBottom = Math.max(grandBottom, busBot);
				}
				curYPost = grandBottom + _siblingGapY;
			}
			collectNodes(ch, placedNodes);

			prevColBottom[c] = yi + h;

			// Update the per-column "max past stub Y crossing this col" with my own stub:
			// (a) The main-bus → me stub crosses cols 0..c-1 at y = yi + stubOffset.
			// (b) If me has a subtree, the long horizontal stem from me's anchor right edge to
			//     childBusX crosses cols c+1..C-1 at its own Y (yi + stemBottom). Without (b)
			//     the box of a later sub-grid child in a higher col could contain this stem at
			//     its label-Y range — particularly when that later child has a tall box (label
			//     above a smaller anchor), so its box.top is well above its anchor.
			double myStubY = yi + stubOffset;
			for (int cprev = 0; cprev < c; cprev++) {
				if (myStubY > prevStubsCrossingCol[cprev]) {
					prevStubsCrossingCol[cprev] = myStubY;
				}
			}
			if (hasSubtree) {
				double myStemY = yi + stemBottom;
				for (int cnext = c + 1; cnext < C; cnext++) {
					if (myStemY > prevStubsCrossingCol[cnext]) {
						prevStubsCrossingCol[cnext] = myStemY;
					}
				}
			}
		}

		_gridInfos.put(node, GridInfo.rowWise(colX, colW, busX, childBusX, postGridX));

		// Center parent against the first / last sub-grid child.
		placeParent(node, children.get(0), children.get(M - 1));
	}

	/**
	 * Horizontal shift that moves the descendants of the sub-grid child {@code ch} from their
	 * current position to the post-grid area.
	 *
	 * <p>
	 * The shift anchors on the descendant block's minimum extent — NOT on the first child: with a
	 * nested sub-grid whose subGridStartCol places the first child in a follow-up column, the first
	 * child is not the leftmost descendant, and anchoring on it would drag the nested left column
	 * back into the sub-grid and the nested main bus left of ch's own box. Anchoring the block extent
	 * keeps the leftmost nested column at {@code postGridX} and — by construction — the nested main
	 * bus at {@code childBusX}.
	 * </p>
	 *
	 * <p>
	 * Anchoring the descendant block at {@code postGridX} positions the block, not the bus that
	 * feeds it. When ch has a sub-grid of its own, its main bus sits left of its leftmost descendant
	 * column (by ch's own parent-stub distance), so anchoring on the block alone can pull that bus
	 * left of {@code postGridX} — and, when the block was already right of {@code postGridX} and the
	 * shift is negative, left of ch's own right edge, drawing ch's outgoing bus through ch's box and
	 * through the siblings below it. The nested bus is kept at {@code childBusX} in that case; the
	 * block then starts right of {@code postGridX}, which is where it has to be anyway to stay clear
	 * of the bus.
	 * </p>
	 *
	 * @param postGridX
	 *        Start of the post-grid area.
	 * @param naturalPostGridX
	 *        Start of the post-grid area without the space for decorations.
	 * @param childBusX
	 *        Position of the bus feeding the descendants of the sub-grid children.
	 * @param postColX
	 *        See {@link #blockStart(TreeNode, double, double[], double[])}.
	 * @param postLine
	 *        See {@link #blockStart(TreeNode, double, double[], double[])}.
	 */
	private double descendantShift(TreeNode ch, double postGridX, double naturalPostGridX, double childBusX,
			double[] postColX, double[] postLine) {
		double blockMinX = blockMinX(ch);
		GridInfo chGrid = _gridInfos.get(ch);
		double shift = chGrid == null ? postGridX - blockMinX
			: Math.max(naturalPostGridX - blockMinX, childBusX - chGrid.getMinBusX());
		return blockStart(ch, shift, postColX, postLine);
	}

	/**
	 * Collects the boxes of all nodes of the subtree.
	 */
	private static void collectNodes(TreeNode node, List<Obstacle> result) {
		result.add(new Obstacle(node.getX(), node.getY(), node.getWidth(), node.getHeight()));
		for (TreeNode child : node.getChildren()) {
			collectNodes(child, result);
		}
	}

	/**
	 * Start of the raster columns of the post-grid area of a row-wise sub-grid, relative to the
	 * start of the area.
	 *
	 * <p>
	 * The raster is measured over the descendant blocks of all sub-grid children (with the
	 * grandchildren in column 0) and has at least as many columns as the largest
	 * {@link TreeNode#getColumnOffset() column offset} of a sub-grid child requires.
	 * </p>
	 */
	private double[] postGridRaster(List<TreeNode> children) {
		List<double[]> cols = new ArrayList<>();
		int maxOffset = 0;
		for (TreeNode ch : children) {
			maxOffset = Math.max(maxOffset, ch.getColumnOffset());
			for (TreeNode grand : ch.getChildren()) {
				measureColumns(grand, grand.getColumnOffset(), cols);
			}
		}
		while (cols.size() <= maxOffset) {
			cols.add(newColumn());
		}
		double[] colX = new double[cols.size()];
		computeRaster(cols, colX, new double[cols.size()], new double[cols.size()]);
		return colX;
	}

	/**
	 * Alignment line of the grandchildren per raster column of the post-grid area of a row-wise
	 * sub-grid, relative to the start of a descendant block.
	 *
	 * <p>
	 * The descendant blocks of all sub-grid children starting in the same raster column (see
	 * {@link TreeNode#getColumnOffset()}) are placed one below the other. Their grandchildren
	 * thereby form a column and are aligned on a common line: the result holds the largest
	 * {@link #blockLine(TreeNode)} per raster column.
	 * </p>
	 */
	private double[] postGridLines(List<TreeNode> children) {
		int maxOffset = 0;
		for (TreeNode ch : children) {
			maxOffset = Math.max(maxOffset, ch.getColumnOffset());
		}
		double[] result = new double[maxOffset + 1];
		for (TreeNode ch : children) {
			double line = blockLine(ch);
			if (!Double.isNaN(line)) {
				int offset = ch.getColumnOffset();
				result[offset] = Math.max(result[offset], line);
			}
		}
		return result;
	}

	/**
	 * Distance of the alignment line of the children of {@code ch} from the start of their
	 * descendant block, or {@link Double#NaN} if they are not aligned with the descendant blocks
	 * of other sub-grid children.
	 *
	 * <p>
	 * The children of {@code ch} without a {@link TreeNode#getColumnOffset() column offset}
	 * share one alignment line ({@link #alignSiblingBuses(List)},
	 * {@link #rasterizeSiblingColumns(List)}). A child with a sub-grid of its own does not form
	 * a single column and is not aligned.
	 * </p>
	 */
	private double blockLine(TreeNode ch) {
		if (_gridInfos.containsKey(ch)) {
			return Double.NaN;
		}
		double line = Double.NaN;
		for (TreeNode grand : ch.getChildren()) {
			if (Double.isNaN(line) && grand.getColumnOffset() == 0) {
				line = grand.getX() + alignOffset(grand);
			}
		}
		return Double.isNaN(line) ? Double.NaN : line - blockMinX(ch);
	}

	/**
	 * X coordinate of the start of the descendant block of {@code ch}: the leftmost extent of the
	 * subtrees of its children.
	 */
	private double blockMinX(TreeNode ch) {
		double result = Double.POSITIVE_INFINITY;
		for (TreeNode grand : ch.getChildren()) {
			result = Math.min(result, subtreeMinX(grand));
		}
		return result;
	}

	/**
	 * Start of the descendant block of the sub-grid child {@code ch} in a post-grid area that
	 * starts at {@code start}.
	 *
	 * @param postColX
	 *        See {@link #postGridRaster(List)}, {@code null} if no sub-grid child has a column
	 *        offset.
	 * @param postLine
	 *        See {@link #postGridLines(List)}, {@code null} if the nodes of a column are not
	 *        aligned at their anchors.
	 */
	private double blockStart(TreeNode ch, double start, double[] postColX, double[] postLine) {
		double result = start;
		if (ch.getColumnOffset() > 0) {
			result += postColX[ch.getColumnOffset()];
		}
		if (postLine != null) {
			double line = blockLine(ch);
			if (!Double.isNaN(line)) {
				result += postLine[ch.getColumnOffset()] - line;
			}
		}
		return result;
	}

	/**
	 * Place the parent node based on first / last child anchor positions and parentAlign.
	 */
	private void placeParent(TreeNode node, TreeNode first, TreeNode last) {
		double firstY = anchorMid(first);
		double lastY = anchorMid(last);
		double anchorY = firstY + (lastY - firstY) * _parentAlign + _parentOffset;
		node.setX(0);
		node.setY(anchorY - 0.5 * node.getAnchorHeight() - node.getAnchorY());
	}

	/**
	 * Shifts the subtree so its bounding box is anchored at (0, 0).
	 */
	private void normalizeSubtree(TreeNode node) {
		double minX = subtreeMinX(node);
		double minY = subtreeMinY(node);
		if (minX != 0 || minY != 0) {
			shiftSubtree(node, -minX, -minY);
		}
	}

	/**
	 * Shifts the entire subtree (positions and any grid metadata) by the given amount.
	 */
	private void shiftSubtree(TreeNode node, double dx, double dy) {
		node.setX(node.getX() + dx);
		node.setY(node.getY() + dy);
		if (node.hasBusXOverride()) {
			node.setBusXOverride(node.getBusXOverride() + dx);
		}
		GridInfo gi = _gridInfos.get(node);
		if (gi != null) {
			gi.shift(dx, dy);
		}
		for (TreeNode child : node.getChildren()) {
			shiftSubtree(child, dx, dy);
		}
	}

	private double subtreeMinX(TreeNode node) {
		double m = node.getX();
		for (TreeNode c : node.getChildren()) {
			m = Math.min(m, subtreeMinX(c));
		}
		return m;
	}

	/**
	 * Top edge of the space reserved for the subtree, see {@link #reservedTop(TreeNode)}.
	 */
	private double subtreeMinY(TreeNode node) {
		double m = reservedTop(node);
		for (TreeNode c : node.getChildren()) {
			m = Math.min(m, subtreeMinY(c));
		}
		return m;
	}

	/**
	 * Lower edge of the lowest decoration in the subtree including the connection into its root,
	 * {@link Double#NEGATIVE_INFINITY} if there is none.
	 */
	private double decorationsBottom(TreeNode node) {
		EntryConnection entry = _entries.get(node);
		double m = entry != null && entry._height > 0 ? lineY(node) : Double.NEGATIVE_INFINITY;
		for (TreeNode c : node.getChildren()) {
			m = Math.max(m, decorationsBottom(c));
		}
		return m;
	}

	private double subtreeMaxX(TreeNode node) {
		double m = node.getX() + node.getWidth();
		GridInfo gi = _gridInfos.get(node);
		if (gi != null && gi.getKind() == GridInfo.Kind.ROW_WISE) {
			m = Math.max(m, gi.getPostGridX());
		}
		for (TreeNode c : node.getChildren()) {
			m = Math.max(m, subtreeMaxX(c));
		}
		return m;
	}

	private double subtreeMaxY(TreeNode node) {
		double m = node.getY() + node.getHeight();
		GridInfo gi = _gridInfos.get(node);
		if (gi != null && gi.getKind() == GridInfo.Kind.COLUMN_WISE) {
			m = Math.max(m, gi.getBridgeY());
		}
		for (TreeNode c : node.getChildren()) {
			m = Math.max(m, subtreeMaxY(c));
		}
		return m;
	}

}
