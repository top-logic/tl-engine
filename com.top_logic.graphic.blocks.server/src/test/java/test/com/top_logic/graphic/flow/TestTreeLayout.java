/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.graphic.flow;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import junit.framework.TestCase;

import com.top_logic.basic.xml.TagWriter;
import com.top_logic.basic.xml.XMLPrettyPrinter;
import com.top_logic.graphic.blocks.server.svg.SvgTagWriter;
import com.top_logic.graphic.blocks.svg.RenderContext;
import com.top_logic.graphic.blocks.svg.SvgWriter;
import com.top_logic.graphic.flow.data.Align;
import com.top_logic.graphic.flow.data.Alignment;
import com.top_logic.graphic.flow.data.Border;
import com.top_logic.graphic.flow.data.Box;
import com.top_logic.graphic.flow.data.ColumnAlign;
import com.top_logic.graphic.flow.data.ConnectorSymbol;
import com.top_logic.graphic.flow.data.DiagramDirection;
import com.top_logic.graphic.flow.data.Empty;
import com.top_logic.graphic.flow.operations.tree.TreeNode;
import com.top_logic.graphic.flow.operations.tree.TreeRenderInfo;
import com.top_logic.graphic.flow.data.Diagram;
import com.top_logic.graphic.flow.data.EdgeDecoration;
import com.top_logic.graphic.flow.data.Padding;
import com.top_logic.graphic.flow.data.Text;
import com.top_logic.graphic.flow.data.TreeConnection;
import com.top_logic.graphic.flow.data.TreeConnector;
import com.top_logic.graphic.flow.data.TreeLayout;
import com.top_logic.graphic.flow.data.VerticalLayout;
import com.top_logic.graphic.flow.operations.tree.TreeLayoutOperations;

import de.haumacher.msgbuf.graph.DefaultScope;
import de.haumacher.msgbuf.io.StringR;
import de.haumacher.msgbuf.io.StringW;
import de.haumacher.msgbuf.json.JsonReader;
import de.haumacher.msgbuf.json.JsonWriter;

/**
 * Test case for {@link TreeLayoutOperations}.
 */
public class TestTreeLayout extends TestCase {

	public void testMiniTreeCompact() throws IOException {
		Diagram diagram = createMini(true);
		String svg = writeToFile(diagram, "./target/TestTreeLayout-mini-compact.svg");
		assertMini(svg);
	}

	public void testMiniTreeComfort() throws IOException {
		Diagram diagram = createMini(false);
		String svg = writeToFile(diagram, "./target/TestTreeLayout-mini-comfort.svg");
		assertMini(svg);
	}

	private Diagram createMini(boolean compact) {
		Box root;
		Box n1;
		Box n2;
		Box n3;
		Diagram diagram = Diagram.create().setRoot(Padding.create().setAll(20).setContent(
			TreeLayout.create()
				.setCompact(compact)
				.addNode(root = node("Root"))
				.addNode(n1 = node("N1"))
				.addNode(n2 = node("N2"))
				.addNode(n3 = node("N3"))
				.addConnection(TreeConnection.create()
					.setParent(connector(root))
					.setChild(connector(n1)))
				.addConnection(TreeConnection.create()
					.setParent(connector(root))
					.setChild(connector(n2)))
				.addConnection(TreeConnection.create()
					.setParent(connector(root))
					.setChild(connector(n3)))));
		return diagram;
	}

	private void assertMini(String svg) {
		assertEquals(
			"""
			<?xml version="1.0" encoding="utf-8" ?>
			
			<svg
				xmlns="http://www.w3.org/2000/svg"
				font-family="monospace"
				font-size="20px"
				height="100%"
				version="1.1"
				viewBox="0.0 0.0 176.0 152.0"
				width="100%"
			>
				<g transform="translate(20.0,20.0)">
					<g transform="translate(0.0,0.0)">
						<text
							x="6.0"
							y="16.0"
						>Root</text>
						<path
							d="M 0.5,0.5 L 59.5,0.5 L 59.5,23.5 L 0.5,23.5 z"
							fill="none"
							stroke="#000000"
							stroke-width="1.0"
						/>
					</g>
					<g transform="translate(100.0,0.0)">
						<text
							x="6.0"
							y="16.0"
						>N1</text>
						<path
							d="M 0.5,0.5 L 35.5,0.5 L 35.5,23.5 L 0.5,23.5 z"
							fill="none"
							stroke="#000000"
							stroke-width="1.0"
						/>
					</g>
					<g transform="translate(100.0,44.0)">
						<text
							x="6.0"
							y="16.0"
						>N2</text>
						<path
							d="M 0.5,0.5 L 35.5,0.5 L 35.5,23.5 L 0.5,23.5 z"
							fill="none"
							stroke="#000000"
							stroke-width="1.0"
						/>
					</g>
					<g transform="translate(100.0,88.0)">
						<text
							x="6.0"
							y="16.0"
						>N3</text>
						<path
							d="M 0.5,0.5 L 35.5,0.5 L 35.5,23.5 L 0.5,23.5 z"
							fill="none"
							stroke="#000000"
							stroke-width="1.0"
						/>
					</g>
					<path
						d="M 80.0,12.0 H 100.0"
						fill="none"
						stroke="#000000"
						stroke-width="1.0"
					/>
					<path
						d="M 80.0,56.0 H 100.0"
						fill="none"
						stroke="#000000"
						stroke-width="1.0"
					/>
					<path
						d="M 60.0,12.0 H 80.0 V 100.0 H 100.0"
						fill="none"
						stroke="#000000"
						stroke-width="1.0"
					/>
				</g>
			</svg>""", svg);
	}

	public void testDecorations() throws IOException {
		// One root with three children; each connection carries a label decoration. The labels
		// vary in width so the column gap must accommodate the widest one.
		TreeLayout tree = TreeLayout.create();

		Box root = node("Root");
		tree.addNode(root);

		String[] labels = { "short", "medium label", "very wide label here" };
		for (int i = 0; i < labels.length; i++) {
			Box child = node("N" + (i + 1));
			tree.addNode(child);
			tree.addConnection(TreeConnection.create()
				.setParent(connector(root))
				.setChild(connector(child))
				.addDecoration(EdgeDecoration.create().setContent(node(labels[i]))));
		}

		Diagram diagram = Diagram.create().setRoot(Padding.create().setAll(20).setContent(tree));
		writeToFile(diagram, "./target/TestTreeLayout-decorations.svg");
	}

	public void testGridFanout() throws IOException {
		// 12 children directly under one root; with childSplitThreshold=4 this triggers a 4x3
		// column-wise grid. Some children carry their own small subtrees so the column widths are
		// non-uniform.
		Diagram diagram = Diagram.create().setRoot(Padding.create().setAll(20).setContent(
			buildGridFanoutTree(false)));
		writeToFile(diagram, "./target/TestTreeLayout-grid-fanout.svg");
	}

	public void testGridFanoutRowWise() throws IOException {
		// 12 children directly under one root; childSplitThreshold=3 with rowWise=true splits the
		// children row-major over 3 sub-columns and routes all subtrees into a single post-grid
		// column behind one shared bus.
		Diagram diagram = Diagram.create().setRoot(Padding.create().setAll(20).setContent(
			buildGridFanoutTree(true)));
		writeToFile(diagram, "./target/TestTreeLayout-grid-fanout-rowwise.svg");
	}

	public void testGridFanoutRowWiseStartCol() throws IOException {
		// Same tree as testGridFanoutRowWise but with subGridStartCol=1 so child 0 lands in
		// sub-column 1 (not 0). Verifies that the offset propagates through colW computation,
		// child placement, and all Y-stack constraints.
		TreeLayout tree = TreeLayout.create()
			.setChildSplitThreshold(3)
			.setRowWise(true)
			.setSubGridStartCol(1);

		Box root = node("Root");
		tree.addNode(root);
		for (int i = 1; i <= 12; i++) {
			Box child = node("C" + i);
			tree.addNode(child);
			tree.addConnection(TreeConnection.create()
				.setParent(connector(root))
				.setChild(connector(child)));
		}

		Diagram diagram = Diagram.create().setRoot(Padding.create().setAll(20).setContent(tree));
		writeToFile(diagram, "./target/TestTreeLayout-grid-fanout-rowwise-startcol.svg");
	}

	public void testGridFanoutRowWiseMixedTallNodeWithSubtree() throws IOException {
		// 6 sub-grid children in 2 cols × 3 rows. Every sub-grid child has its own subtree (so
		// stems go from each to childBusX). One sub-grid child (C4 in col 1, row 1) has a tall
		// box (long label above the anchor). The tall child is placed AFTER C3 (col 0, row 1)
		// which has a subtree: C3's stem to its post-grid descendants crosses col 1 at
		// C3.anchorMidY, and that Y must not land inside C4's label region. Verifies that the
		// row-wise adaptive Y constraint propagates not only the parent → child stub Y to
		// earlier columns but also the child → subtree stem Y to later columns when the child
		// is subtree-bearing.
		TreeLayout tree = TreeLayout.create()
			.setChildSplitThreshold(2)
			.setRowWise(true)
			.setSubGridCols(2);

		LabelAnchorNode root = labelAnchorNode("root");
		tree.addNode(root.box);

		for (int i = 1; i <= 6; i++) {
			// C4 is the tall one (multi-line label above its anchor); the others are gear-only.
			LabelAnchorNode child = (i == 4) ? tallLabelAnchorNode("C" + i) : gearOnlyNode("C" + i);
			tree.addNode(child.box);
			tree.addConnection(TreeConnection.create()
				.setParent(TreeConnector.create().setAnchor(root.anchor).setConnectPosition(0.5))
				.setChild(TreeConnector.create().setAnchor(child.anchor).setConnectPosition(0.5)));

			// Each sub-grid child gets one post-grid descendant so a stem from this child to
			// childBusX is rendered. The descendant nodes are simple gear-only boxes.
			Box grand = node("D" + i);
			tree.addNode(grand);
			tree.addConnection(TreeConnection.create()
				.setParent(TreeConnector.create().setAnchor(child.anchor).setConnectPosition(0.5))
				.setChild(TreeConnector.create().setAnchor(grand).setConnectPosition(0.5)));
		}

		Diagram diagram = Diagram.create().setRoot(Padding.create().setAll(20).setContent(tree));
		writeToFile(diagram, "./target/TestTreeLayout-grid-fanout-rowwise-tall-with-subtree.svg");
	}

	public void testGridFanoutRowWiseLabelAboveAnchor() throws IOException {
		// Each "node" consists of a text label stacked above a border-wrapped content box (the
		// gear icon stand-in). The TreeLayout's node is the whole VerticalLayout; the connector's
		// anchor is the inner Border (the lower part). This means anchor != box: the bus stub
		// hits the lower part, but the box (label + border) extends higher than the anchor.
		// Verifies that:
		// (1) the adaptive Y-step in row-wise mode uses the anchor mid-Y (not the box mid-Y) for
		//     stub clearance, so the label of a future child does not collide with a past
		//     child's stub coming from a higher sub-column.
		// (2) the parent → main-bus segment starts at the parent's ANCHOR right edge, not the
		//     full box right edge.
		TreeLayout tree = TreeLayout.create()
			.setChildSplitThreshold(2)
			.setRowWise(true)
			.setSubGridCols(2);

		LabelAnchorNode rootNode = labelAnchorNode("Root");
		tree.addNode(rootNode.box);

		for (int i = 1; i <= 10; i++) {
			LabelAnchorNode child = labelAnchorNode("C" + i);
			tree.addNode(child.box);
			tree.addConnection(TreeConnection.create()
				.setParent(TreeConnector.create().setAnchor(rootNode.anchor).setConnectPosition(0.5))
				.setChild(TreeConnector.create().setAnchor(child.anchor).setConnectPosition(0.5)));
		}

		Diagram diagram = Diagram.create().setRoot(Padding.create().setAll(20).setContent(tree));
		writeToFile(diagram, "./target/TestTreeLayout-grid-fanout-rowwise-label-above-anchor.svg");
	}

	public void testGridFanoutRowWiseVaryingHeight() throws IOException {
		// Same row-wise grid as testGridFanoutRowWise, but sub-grid children have different
		// box heights. Used to verify per-child heights are honored in the adaptive Y-step
		// constraints (no box overlap, stub clearance maintained).
		TreeLayout tree = TreeLayout.create()
			.setChildSplitThreshold(3)
			.setRowWise(true);

		Box root = node("Root");
		tree.addNode(root);

		for (int i = 1; i <= 12; i++) {
			// Some children are tall (more vertical padding), others are normal.
			boolean tall = (i == 2 || i == 5 || i == 8);
			Box child = tall ? tallNode("C" + i) : node("C" + i);
			tree.addNode(child);
			tree.addConnection(TreeConnection.create()
				.setParent(connector(root))
				.setChild(connector(child)));
		}

		Diagram diagram = Diagram.create().setRoot(Padding.create().setAll(20).setContent(tree));
		writeToFile(diagram, "./target/TestTreeLayout-grid-fanout-rowwise-varying-height.svg");
	}

	private TreeLayout buildGridFanoutTree(boolean rowWise) {
		TreeLayout tree = TreeLayout.create()
			.setChildSplitThreshold(rowWise ? 3 : 4)
			.setRowWise(rowWise)
			.setBridgeGapY(20);

		Box root = node("Root");
		tree.addNode(root);

		for (int i = 1; i <= 12; i++) {
			Box child = node("C" + i);
			tree.addNode(child);
			tree.addConnection(TreeConnection.create()
				.setParent(connector(root))
				.setChild(connector(child)));

			// Some children get two grand-children so we exercise the bbox-based column widths.
			if (i == 1 || i == 5 || i == 9) {
				Box ga = node("C" + i + "a");
				Box gb = node("C" + i + "b");
				tree.addNode(ga);
				tree.addNode(gb);
				tree.addConnection(TreeConnection.create()
					.setParent(connector(child))
					.setChild(connector(ga)));
				tree.addConnection(TreeConnection.create()
					.setParent(connector(child))
					.setChild(connector(gb)));
			}
		}
		return tree;
	}

	public void testCompactSiblingsAfterDeepZigZagSubtree() throws IOException {
		// #29372: Root's first child S1 carries a large zig-zag subtree one level deeper in the
		// tree (S1 → T → Z1..Z12 as a row-wise sub-grid). The following siblings S2/S3 carry
		// small two-node chains (Sn → Sna) ending in T's column strip; S4's chain has a third
		// node reaching into the zig-zag columns. With compact=true, S2/S3 fit completely into
		// the empty space below S1/T and are placed there — the shared sibling column raster
		// reserves the Sna box width in T's strip, so the zig-zag's main bus runs right of the
		// Sna boxes. S4 does not fit: the zig-zag columns are densely covered by boxes and
		// connection stubs, so it stays below the complete zig-zag; squeezing it into a gap
		// between zig-zag rows is not desired.
		// Split threshold 4: Root's four children stay in a plain (compact) column; only T's
		// twelve children exceed the threshold and form the zig-zag sub-grid.
		TreeLayout tree = TreeLayout.create()
			.setCompact(true)
			.setChildSplitThreshold(4)
			.setRowWise(true)
			.setSubGridCols(3);

		Box root = node("Root");
		tree.addNode(root);

		// S1 → T → large zig-zag: the deep subtree that spans the full height.
		Box s1 = node("S1");
		tree.addNode(s1);
		tree.addConnection(TreeConnection.create()
			.setParent(connector(root))
			.setChild(connector(s1)));

		Box t = node("T");
		tree.addNode(t);
		tree.addConnection(TreeConnection.create()
			.setParent(connector(s1))
			.setChild(connector(t)));

		for (int i = 1; i <= 12; i++) {
			Box z = node("Z" + i);
			tree.addNode(z);
			tree.addConnection(TreeConnection.create()
				.setParent(connector(t))
				.setChild(connector(z)));
		}

		// Following siblings S2/S3 with small two-node chains ending in T's column; S4's chain
		// has a third node reaching the zig-zag columns.
		for (int i = 2; i <= 4; i++) {
			Box s = node("S" + i);
			tree.addNode(s);
			tree.addConnection(TreeConnection.create()
				.setParent(connector(root))
				.setChild(connector(s)));

			Box a = node("S" + i + "a");
			tree.addNode(a);
			tree.addConnection(TreeConnection.create()
				.setParent(connector(s))
				.setChild(connector(a)));

			if (i == 4) {
				Box aa = node("S" + i + "aa");
				tree.addNode(aa);
				tree.addConnection(TreeConnection.create()
					.setParent(connector(a))
					.setChild(connector(aa)));
			}
		}

		Diagram diagram = Diagram.create().setRoot(Padding.create().setAll(20).setContent(tree));
		String svg = writeToFile(diagram, "./target/TestTreeLayout-compact-zigzag.svg");

		double[] z12 = boxBounds(svg, "Z12");
		assertTrue("S2 must be compacted beside the zig-zag.", boxBounds(svg, "S2a")[3] < z12[1]);
		assertTrue("S3 must be compacted beside the zig-zag.", boxBounds(svg, "S3a")[3] < z12[1]);
		assertTrue("S4 must stay below the zig-zag.", boxBounds(svg, "S4")[1] > z12[3]);

		assertNoLineCrossesBox(svg, "S2a");
		assertNoLineCrossesBox(svg, "S3a");
		assertNoLineCrossesBox(svg, "S4a");
	}

	public void testCompactWideSiblingAfterZigZagSubtree() throws IOException {
		// Second aspect of #29372: Root has a child A whose children form a row-wise ("zig-zag")
		// sub-grid, followed by wide childless siblings B1/B2. With compact=true the wide
		// siblings slide up beside A's deep sub-grid subtree. Since sibling buses are aligned
		// right of the widest sibling (alignSiblingBuses), A's sub-grid bus and the stubs to the
		// sub-grid children start right of B1/B2 and must not cross the sibling boxes.
		TreeLayout tree = TreeLayout.create()
			.setCompact(true)
			.setChildSplitThreshold(3)
			.setRowWise(true);

		Box root = node("Root");
		tree.addNode(root);

		Box a = node("A");
		tree.addNode(a);
		tree.addConnection(TreeConnection.create()
			.setParent(connector(root))
			.setChild(connector(a)));

		// High fan-out under A triggers the row-wise sub-grid; each sub-grid child carries one
		// descendant so the post-grid column is populated, too.
		for (int i = 1; i <= 9; i++) {
			Box child = node("A" + i);
			tree.addNode(child);
			tree.addConnection(TreeConnection.create()
				.setParent(connector(a))
				.setChild(connector(child)));

			Box grand = node("A" + i + "a");
			tree.addNode(grand);
			tree.addConnection(TreeConnection.create()
				.setParent(connector(child))
				.setChild(connector(grand)));
		}

		// Wide childless siblings of A: compacted up beside A's sub-grid subtree.
		Box b1 = node("Wide childless sibling B1");
		tree.addNode(b1);
		tree.addConnection(TreeConnection.create()
			.setParent(connector(root))
			.setChild(connector(b1)));

		Box b2 = node("Wide childless sibling B2");
		tree.addNode(b2);
		tree.addConnection(TreeConnection.create()
			.setParent(connector(root))
			.setChild(connector(b2)));

		Diagram diagram = Diagram.create().setRoot(Padding.create().setAll(20).setContent(tree));
		String svg = writeToFile(diagram, "./target/TestTreeLayout-compact-zigzag-wide-sibling.svg");

		assertNoLineCrossesBox(svg, "Wide childless sibling B1");
		assertNoLineCrossesBox(svg, "Wide childless sibling B2");
	}

	public void testCompactSiblingBusNotOnSiblingBus() throws IOException {
		// #29722: 1 → {1.1, 1.2}; 1.1 → {1.1.1, 1.1.2}; 1.1.1 → {1.1.1.1, 1.1.1.2, 1.1.1.3};
		// 1.1.2 → {1.1.2.1}; 1.2 → {1.2.1}. The children of 1.1.1 extend downwards, leaving
		// vertical free space between 1.1.1 and 1.1.2. The subtree of 1.2 fits into that space
		// box-wise, but its bus (1.2 → 1.2.1) runs at the same X as the bus of 1.1
		// (1.1 → 1.1.2). Collinear buses conflict, so 1.2 stays below 1.1.2.
		TreeLayout tree = TreeLayout.create().setCompact(true);

		Box n1 = node("1");
		tree.addNode(n1);
		Box n11 = addChild(tree, n1, "1.1");
		Box n111 = addChild(tree, n11, "1.1.1");
		addChild(tree, n111, "1.1.1.1");
		addChild(tree, n111, "1.1.1.2");
		addChild(tree, n111, "1.1.1.3");
		Box n112 = addChild(tree, n11, "1.1.2");
		addChild(tree, n112, "1.1.2.1");
		Box n12 = addChild(tree, n1, "1.2");
		addChild(tree, n12, "1.2.1");

		Diagram diagram = Diagram.create().setRoot(Padding.create().setAll(20).setContent(tree));
		String svg = writeToFile(diagram, "./target/TestTreeLayout-compact-collinear-bus.svg");

		double[] b112 = boxBounds(svg, "1.1.2");
		assertTrue("1.2 must be placed below 1.1.2.", boxBounds(svg, "1.2")[1] > b112[3]);
		assertTrue("1.2.1 must be placed below 1.1.2.", boxBounds(svg, "1.2.1")[1] > b112[3]);

		assertNoLineCrossesBox(svg, "1.2");
		assertNoLineCrossesBox(svg, "1.2.1");
	}

	/**
	 * Asserts that no bus, stub, or connection line segment crosses the box of the node with the
	 * given label.
	 *
	 * <p>
	 * Line paths (buses, stubs, connections) consist of M/H/V commands in tree-layout
	 * coordinates; node borders are L-based outline paths in group-local coordinates and are
	 * skipped. The box bounds are recovered from the node group's translation and its border
	 * outline.
	 * </p>
	 */
	private void assertNoLineCrossesBox(String svg, String label) {
		double[] bounds = boxBounds(svg, label);
		for (double[] segment : lineSegments(svg)) {
			assertFalse("Segment " + Arrays.toString(segment) + " crosses box '" + label + "' "
				+ Arrays.toString(bounds) + ".", crosses(segment, bounds));
		}
	}

	/**
	 * The straight line segments {@code [x1, y1, x2, y2]} of all connection lines (buses, stubs,
	 * connections) of the SVG markup, in tree-layout coordinates.
	 *
	 * <p>
	 * Line paths consist of M/H/V commands in tree-layout coordinates; node borders are L-based
	 * outline paths in group-local coordinates and are skipped.
	 * </p>
	 */
	private static List<double[]> lineSegments(String svg) {
		List<double[]> result = new ArrayList<>();
		Matcher paths = Pattern.compile("d=\"([^\"]+)\"").matcher(svg);
		while (paths.find()) {
			String d = paths.group(1);
			if (d.contains("L") || d.contains("l")) {
				// Node border outline in group-local coordinates or outline of a symbol.
				continue;
			}
			String[] tokens = d.trim().split("[ ,]+");
			double x = 0;
			double y = 0;
			for (int i = 0; i < tokens.length; i++) {
				switch (tokens[i]) {
					case "M":
						x = Double.parseDouble(tokens[++i]);
						y = Double.parseDouble(tokens[++i]);
						break;
					case "H": {
						double nx = Double.parseDouble(tokens[++i]);
						result.add(new double[] { x, y, nx, y });
						x = nx;
						break;
					}
					case "V": {
						double ny = Double.parseDouble(tokens[++i]);
						result.add(new double[] { x, y, x, ny });
						y = ny;
						break;
					}
					default:
						fail("Unsupported path command in '" + d + "': " + tokens[i]);
				}
			}
		}
		return result;
	}

	/**
	 * Whether the horizontal or vertical line segment {@code [x1, y1, x2, y2]} runs through the
	 * interior of the box {@code [left, top, right, bottom]}.
	 */
	private static boolean crosses(double[] segment, double[] box) {
		double minX = Math.min(segment[0], segment[2]);
		double maxX = Math.max(segment[0], segment[2]);
		double minY = Math.min(segment[1], segment[3]);
		double maxY = Math.max(segment[1], segment[3]);
		if (minY == maxY) {
			return minY > box[1] && minY < box[3] && minX < box[2] && maxX > box[0];
		}
		return minX > box[0] && minX < box[2] && minY < box[3] && maxY > box[1];
	}

	/**
	 * Bounds {@code [left, top, right, bottom]} of the labeled node's box in tree-layout
	 * coordinates, recovered from the SVG markup: the node group's translation plus the extent
	 * of its border outline path.
	 */
	private double[] boxBounds(String svg, String label) {
		int labelPos = svg.indexOf(">" + label + "</text>");
		assertTrue("Node '" + label + "' not found.", labelPos >= 0);

		int groupStart = svg.lastIndexOf("<g transform=\"translate(", labelPos);
		Matcher translate = Pattern.compile("translate\\(([0-9.-]+),([0-9.-]+)\\)")
			.matcher(svg.substring(groupStart, labelPos));
		assertTrue(translate.find());
		double x = Double.parseDouble(translate.group(1));
		double y = Double.parseDouble(translate.group(2));

		// The border outline is a rectangle in group-local coordinates. For a plain node it starts
		// at (0.5, 0.5); for a node whose anchor box sits offset within a larger node (a label /
		// description stacked above the anchor) the rectangle is translated by the anchor's
		// position within the node group, so parse its actual corners rather than assuming (0.5).
		Matcher border = Pattern.compile("d=\"M ([0-9.]+),([0-9.]+) L ([0-9.]+),\\2 L \\3,([0-9.]+)")
			.matcher(svg.substring(labelPos));
		assertTrue("Border outline of '" + label + "' not found.", border.find());
		double left = Double.parseDouble(border.group(1)) - 0.5;
		double top = Double.parseDouble(border.group(2)) - 0.5;
		double right = Double.parseDouble(border.group(3)) + 0.5;
		double bottom = Double.parseDouble(border.group(4)) + 0.5;

		return new double[] { x + left, y + top, x + right, y + bottom };
	}

	public void testCompactRowWiseStartColFirstChildZigZag() throws IOException {
		// #29372: row-wise sub-grid with subGridCols=2 and subGridStartCol=1, so the FIRST
		// sub-grid child C1 is rendered in the right column. The zig-zag node B follows a
		// non-zig-zag sibling A, and C1 itself carries a zig-zag subtree; all other sub-grid
		// children are childless. The post-grid routing of C1's descendants anchors on the
		// descendant block's minimum extent — with subGridStartCol=1 the first child D1 sits in
		// the RIGHT column of C1's nested grid, so anchoring on it (instead of the block) would
		// drag the nested left column (D2) back inside the outer sub-grid's right column and
		// the nested main bus left of C1's own box, crossing the boxes of C1 and C3.
		//
		// #29420: C1 and C3 carry a description above a smaller anchor box; the anchor box (not
		// the whole node) stays the connection anchor. C1 gets a short, C3 a long description, so
		// C3's node — which shares the right sub-column with the subtree bearer C1 — is wide
		// through its label while the anchor stays small. The right sub-column width, and hence
		// the post-grid X where C1's subtree (and its main bus) is routed, must grow with C3's
		// full node width, so that C3's wide description does not run into the connection lines of
		// C1's subtree.
		TreeLayout tree = TreeLayout.create()
			.setCompact(true)
			.setChildSplitThreshold(2)
			.setRowWise(true)
			.setSubGridCols(2)
			.setSubGridStartCol(1);

		Box root = node("Root");
		tree.addNode(root);

		// Non-zig-zag sibling: a plain chain.
		Box a = node("A");
		tree.addNode(a);
		tree.addConnection(TreeConnection.create()
			.setParent(connector(root))
			.setChild(connector(a)));
		Box aa = node("Aa");
		tree.addNode(aa);
		tree.addConnection(TreeConnection.create()
			.setParent(connector(a))
			.setChild(connector(aa)));

		// Zig-zag node B: three children in a 2x2 sub-grid starting at column 1.
		Box b = node("B");
		tree.addNode(b);
		tree.addConnection(TreeConnection.create()
			.setParent(connector(root))
			.setChild(connector(b)));

		for (int i = 1; i <= 3; i++) {
			// C1 and C3 carry a description above a smaller anchor box. The anchor box (labelled
			// "Cn") stays the connection anchor; the description is centered above it, so a long
			// description widens the node while the anchor keeps its intrinsic size. C1 gets a
			// SHORT description, C3 a LONG one (the box itself is no longer enlarged).
			Box cBox;
			Box cAnchor;
			if (i == 1) {
				LabelAnchorNode c1 = describedNode("C1", "C1");
				cBox = c1.box;
				cAnchor = c1.anchor;
			} else if (i == 3) {
				LabelAnchorNode c3 =
					describedNode("C3", "C3 with a rather long description shown above its anchor box");
				cBox = c3.box;
				cAnchor = c3.anchor;
			} else {
				cBox = node("C" + i);
				cAnchor = cBox;
			}
			tree.addNode(cBox);
			tree.addConnection(TreeConnection.create()
				.setParent(connector(b))
				.setChild(TreeConnector.create().setAnchor(cAnchor).setConnectPosition(0.5)));

			if (i == 1) {
				// The first sub-grid child (rendered in the right column) has a zig-zag
				// subtree of its own; its connections start at C1's anchor box.
				for (int j = 1; j <= 3; j++) {
					Box d = node("D" + j);
					tree.addNode(d);
					tree.addConnection(TreeConnection.create()
						.setParent(TreeConnector.create().setAnchor(cAnchor).setConnectPosition(0.5))
						.setChild(connector(d)));
				}
			}
		}

		Diagram diagram = Diagram.create().setRoot(Padding.create().setAll(20).setContent(tree));
		String svg = writeToFile(diagram, "./target/TestTreeLayout-compact-rowwise-startcol-nested.svg");

		// The nested subtree lives completely in the post-grid area right of the outer
		// sub-grid, and no bus or stub line crosses any box.
		assertTrue("C1's subtree must lie right of the outer sub-grid.",
			boxBounds(svg, "D2")[0] > boxBounds(svg, "C3")[2]);
		for (String label : new String[] { "C1", "C2", "C3", "D1", "D2", "D3" }) {
			assertNoLineCrossesBox(svg, label);
		}
	}

	public void testCompactRowWiseStartColFirstChildZigZagRightAligned() throws IOException {
		// #29420 variant: same scenario as testCompactRowWiseStartColFirstChildZigZag, but the
		// content of the described nodes C1 and C3 (description and anchor box) is RIGHT-aligned
		// instead of centered. The anchor box therefore sits at the right edge of the node, next
		// to the post-grid area where C1's subtree is routed, while the long description of C3
		// overhangs to the left.
		TreeLayout tree = TreeLayout.create()
			.setCompact(true)
			.setChildSplitThreshold(2)
			.setRowWise(true)
			.setSubGridCols(2)
			.setSubGridStartCol(1);

		Box root = node("Root");
		tree.addNode(root);

		// Non-zig-zag sibling: a plain chain.
		Box a = node("A");
		tree.addNode(a);
		tree.addConnection(TreeConnection.create()
			.setParent(connector(root))
			.setChild(connector(a)));
		Box aa = node("Aa");
		tree.addNode(aa);
		tree.addConnection(TreeConnection.create()
			.setParent(connector(a))
			.setChild(connector(aa)));

		// Zig-zag node B: three children in a 2x2 sub-grid starting at column 1.
		Box b = node("B");
		tree.addNode(b);
		tree.addConnection(TreeConnection.create()
			.setParent(connector(root))
			.setChild(connector(b)));

		for (int i = 1; i <= 3; i++) {
			// C1 and C3 carry a description above a smaller anchor box, with the content
			// RIGHT-aligned. C1 gets a SHORT description, C3 a LONG one.
			Box cBox;
			Box cAnchor;
			if (i == 1) {
				LabelAnchorNode c1 = describedNode("C1", "C1", Alignment.STOP);
				cBox = c1.box;
				cAnchor = c1.anchor;
			} else if (i == 3) {
				LabelAnchorNode c3 =
					describedNode("C3", "C3 with a rather long description shown above its anchor box",
						Alignment.STOP);
				cBox = c3.box;
				cAnchor = c3.anchor;
			} else {
				cBox = node("C" + i);
				cAnchor = cBox;
			}
			tree.addNode(cBox);
			tree.addConnection(TreeConnection.create()
				.setParent(connector(b))
				.setChild(TreeConnector.create().setAnchor(cAnchor).setConnectPosition(0.5)));

			if (i == 1) {
				// The first sub-grid child (rendered in the right column) has a zig-zag
				// subtree of its own; its connections start at C1's anchor box.
				for (int j = 1; j <= 3; j++) {
					Box d = node("D" + j);
					tree.addNode(d);
					tree.addConnection(TreeConnection.create()
						.setParent(TreeConnector.create().setAnchor(cAnchor).setConnectPosition(0.5))
						.setChild(connector(d)));
				}
			}
		}

		Diagram diagram = Diagram.create().setRoot(Padding.create().setAll(20).setContent(tree));
		String svg = writeToFile(diagram, "./target/TestTreeLayout-compact-rowwise-startcol-nested-right.svg");

		// The nested subtree lives completely in the post-grid area right of the outer
		// sub-grid, and no bus or stub line crosses any box.
		assertTrue("C1's subtree must lie right of the outer sub-grid.",
			boxBounds(svg, "D2")[0] > boxBounds(svg, "C3")[2]);
		for (String label : new String[] { "C1", "C2", "C3", "D1", "D2", "D3" }) {
			assertNoLineCrossesBox(svg, label);
		}
	}

	public void testCompactRowWiseMixedAnchorAlignments() throws IOException {
		// #29420: a 3-column row-wise sub-grid whose children are labelled nodes (a description
		// above a smaller anchor box, the box being the connection anchor) with LEFT / CENTERED /
		// RIGHT aligned content, spread over more than one row so labelled boxes appear in every
		// column, not just the rightmost. Two of them (P0 in column 0, P4 in column 1) carry a
		// subtree so the post-grid routing is exercised. With the anchor-relative sub-grid
		// geometry the following columns / subtrees advance only by the extent right of each
		// anchor, so a description overhangs into the whitespace beside its anchor instead of
		// shoving everything to the right.
		TreeLayout tree = TreeLayout.create()
			.setCompact(true)
			.setChildSplitThreshold(3)
			.setRowWise(true)
			.setSubGridCols(3);

		Box root = node("Root");
		tree.addNode(root);
		Box b = node("B");
		tree.addNode(b);
		tree.addConnection(TreeConnection.create()
			.setParent(connector(root))
			.setChild(connector(b)));

		Alignment[] aligns =
			{ Alignment.START, Alignment.MIDDLE, Alignment.STOP,
				Alignment.MIDDLE, Alignment.STOP, Alignment.START };
		String[] descriptions =
			{ "left-aligned label", "centered label", "right-aligned label",
				"centered label", "right-aligned label", "left-aligned label" };

		for (int i = 0; i < 6; i++) {
			LabelAnchorNode p = describedNode("P" + i, descriptions[i], aligns[i]);
			tree.addNode(p.box);
			tree.addConnection(TreeConnection.create()
				.setParent(connector(b))
				.setChild(TreeConnector.create().setAnchor(p.anchor).setConnectPosition(0.5)));

			if (i == 0 || i == 4) {
				// A small subtree routed into the post-grid area.
				Box child = node("P" + i + "a");
				tree.addNode(child);
				tree.addConnection(TreeConnection.create()
					.setParent(TreeConnector.create().setAnchor(p.anchor).setConnectPosition(0.5))
					.setChild(connector(child)));
			}
		}

		Diagram diagram = Diagram.create().setRoot(Padding.create().setAll(20).setContent(tree));
		String svg = writeToFile(diagram, "./target/TestTreeLayout-compact-rowwise-mixed-anchors.svg");

		// No bus or stub line crosses any anchor box.
		for (String label : new String[] { "P0", "P1", "P2", "P3", "P4", "P5", "P0a", "P4a" }) {
			assertNoLineCrossesBox(svg, label);
		}
	}

	public void testParentOffsetCompact() throws IOException {
		Diagram diagram = createParentOffsetTree(true);
		String svg = writeToFile(diagram, "./target/TestTreeLayout-parent-offset-compact.svg");
		assertParentOffset(svg);
	}

	public void testParentOffsetComfort() throws IOException {
		Diagram diagram = createParentOffsetTree(false);
		String svg = writeToFile(diagram, "./target/TestTreeLayout-parent-offset-comfort.svg");
		assertParentOffset(svg);
	}

	/**
	 * A tree with {@link TreeLayout#getParentOffset() parentOffset} 20, so every first child's
	 * anchor mid-Y must sit 20px above its parent's anchor mid-Y. Covers all combinations of the
	 * first child being a zig-zag / non-zig-zag node followed by a zig-zag / non-zig-zag sibling:
	 *
	 * <ul>
	 * <li>K1: non-zig-zag first child (A1) followed by a non-zig-zag sibling (A2)</li>
	 * <li>K2: non-zig-zag first child (B1) followed by a zig-zag sibling (B2)</li>
	 * <li>K3: zig-zag first child (C1) followed by a non-zig-zag sibling (C2)</li>
	 * <li>K4: zig-zag first child (D1) followed by a zig-zag sibling (D2)</li>
	 * </ul>
	 *
	 * <p>
	 * The zig-zag parents (B2, C1, D1, D2) additionally check the placement of the first child
	 * inside a row-wise sub-grid, and two sub-grid cells carry subtrees of their own: b21 (first
	 * cell of B2) has a single non-zig-zag child, d11 (first cell of D1) has a zig-zag subtree —
	 * their descendants are routed into the post-grid area.
	 * </p>
	 */
	private Diagram createParentOffsetTree(boolean compact) {
		TreeLayout tree = TreeLayout.create()
			.setCompact(compact)
			.setChildSplitThreshold(4)
			.setRowWise(true)
			.setSubGridCols(3)
			.setParentOffset(20);

		Box root = node("Root");
		tree.addNode(root);

		Box k1 = addChild(tree, root, "K1");
		addChild(tree, k1, "A1");
		addChild(tree, k1, "A2");

		Box k2 = addChild(tree, root, "K2");
		addChild(tree, k2, "B1");
		Box b2 = addChild(tree, k2, "B2");
		Box b21 = addChild(tree, b2, "b21");
		addChild(tree, b21, "b21a");
		for (int i = 2; i <= 5; i++) {
			addChild(tree, b2, "b2" + i);
		}

		Box k3 = addChild(tree, root, "K3");
		Box c1 = addChild(tree, k3, "C1");
		for (int i = 1; i <= 5; i++) {
			addChild(tree, c1, "c1" + i);
		}
		addChild(tree, k3, "C2");

		Box k4 = addChild(tree, root, "K4");
		Box d1 = addChild(tree, k4, "D1");
		Box d11 = addChild(tree, d1, "d11");
		for (char c = 'a'; c <= 'e'; c++) {
			addChild(tree, d11, "d11" + c);
		}
		for (int i = 2; i <= 5; i++) {
			addChild(tree, d1, "d1" + i);
		}
		Box d2 = addChild(tree, k4, "D2");
		for (int i = 1; i <= 5; i++) {
			addChild(tree, d2, "d2" + i);
		}

		return Diagram.create().setRoot(Padding.create().setAll(20).setContent(tree));
	}

	/**
	 * Adds a child node with the given label to the parent and returns it.
	 */
	private Box addChild(TreeLayout tree, Box parent, String label) {
		Box child = node(label);
		tree.addNode(child);
		tree.addConnection(TreeConnection.create()
			.setParent(connector(parent))
			.setChild(connector(child)));
		return child;
	}

	/**
	 * Asserts that every first child sits exactly 20px above its parent (anchor mid-Y).
	 */
	private void assertParentOffset(String svg) {
		String[][] pairs = {
			{ "Root", "K1" },
			{ "K1", "A1" },
			{ "K2", "B1" },
			{ "K3", "C1" },
			{ "K4", "D1" },
			{ "B2", "b21" },
			{ "C1", "c11" },
			{ "D1", "d11" },
			{ "D2", "d21" },
			{ "b21", "b21a" },
			{ "d11", "d11a" },
		};
		for (String[] pair : pairs) {
			double[] parent = boxBounds(svg, pair[0]);
			double[] child = boxBounds(svg, pair[1]);
			double parentMid = 0.5 * (parent[1] + parent[3]);
			double childMid = 0.5 * (child[1] + child[3]);
			assertEquals("First child '" + pair[1] + "' must sit 20px above its parent '" + pair[0] + "'.",
				20.0, parentMid - childMid, 0.5);
		}
	}

	public void testRandomTree() throws IOException {
		TreeLayout comfort = createRandomTree().setCompact(false);
		Diagram diagramCompfort = Diagram.create().setRoot(Padding.create().setAll(20).setContent(comfort));
		writeToFile(diagramCompfort, "./target/TestTreeLayout-random-compfort.svg");
		assertConnectionOrder(comfort);

		TreeLayout compact = createRandomTree().setCompact(true).setSibblingGapY(15).setSubtreeGapY(30);
		Diagram diagramCompact = Diagram.create().setRoot(Padding.create().setAll(20).setContent(compact));
		writeToFile(diagramCompact, "./target/TestTreeLayout-random-compact.svg");
		assertConnectionOrder(compact);
	}

	private TreeLayout createRandomTree() {
		TreeLayout tree = TreeLayout.create();

		Random rnd = new Random(42);

		for (int n = 0; n < 3; n++) {
			Box root = randomNode(rnd);

			tree.addNode(root);
			buildTree(tree, 0, root, rnd);
		}
		return tree;
	}

	private Box randomNode(Random rnd) {
		return node("N " + "x".repeat(rnd.nextInt(1, 10)));
	}

	private void buildTree(TreeLayout tree, int level, Box parent, Random rnd) {
		if (rnd.nextDouble() > 0.2 + level * 0.1) {
			int cnt = rnd.nextInt(1, 6);

			for (int n = 0; n < cnt; n++) {
				Box child = randomNode(rnd);
				tree.addNode(child);

				tree.addConnection(TreeConnection.create()
					.setParent(connector(parent))
					.setChild(connector(child)));

				buildTree(tree, level + 1, child, rnd);
			}

		}
	}

	private String writeToFile(Diagram diagram, String fileName) throws IOException {
		RenderContext context = new TestingRenderContext();
		diagram.layout(context);

		TagWriter out = new TagWriter();
		SvgWriter svgOut = new SvgTagWriter(out);
		// Pass the context so the written file declares the font it was measured with. Without it
		// a viewer falls back to its own default font and the text no longer matches its box.
		diagram.draw(svgOut, context, null);

		String svg = XMLPrettyPrinter.prettyPrint(out.toString());
		System.out.println(svg);

		try (FileWriter w = new FileWriter(new File(fileName), StandardCharsets.UTF_8)) {
			w.write(svg);
		}
		
		return svg;
	}

	private TreeConnector connector(Box root) {
		return TreeConnector.create().setAnchor(root).setConnectPosition(0.5);
	}

	private Box node(String name) {
		return Border.create().setContent(
			Padding.create().setAll(5).setContent(
				Text.create().setValue(name)));
	}

	/**
	 * A node that stacks a description label on top of a smaller anchor box, with both the
	 * description and the anchor centered horizontally.
	 *
	 * @see #describedNode(String, String, Alignment)
	 */
	private LabelAnchorNode describedNode(String name, String description) {
		return describedNode(name, description, Alignment.MIDDLE);
	}

	/**
	 * A node that stacks a description label on top of a smaller anchor box. The anchor box (a
	 * plain {@link #node(String)}) stays the connection anchor; a long description widens the node
	 * while the anchor keeps its intrinsic size. Both the description and the anchor are aligned
	 * within the node according to {@code contentAlign} (e.g. {@link Alignment#MIDDLE} to center
	 * them, {@link Alignment#STOP} to right-align them).
	 */
	private LabelAnchorNode describedNode(String name, String description, Alignment contentAlign) {
		Box anchor = node(name);
		Box anchorAligned = Align.create()
			.setXAlign(contentAlign)
			.setContent(anchor);
		Box descriptionAligned = Align.create()
			.setXAlign(contentAlign)
			.setContent(Text.create().setValue(description));
		Box box = VerticalLayout.create()
			.addContent(descriptionAligned)
			.addContent(anchorAligned);
		return new LabelAnchorNode(box, anchor);
	}

	private Box tallNode(String name) {
		return Border.create().setContent(
			Padding.create().setLeft(5).setRight(5).setTop(25).setBottom(25).setContent(
				Text.create().setValue(name)));
	}

	/**
	 * A node whose visible box stacks a text label on top of a smaller "anchor" box (the gear
	 * stand-in). {@link #box} is what gets added to the {@link TreeLayout} as a node; {@link #anchor}
	 * is the sub-box used as the {@link TreeConnector#getAnchor() connector anchor}.
	 */
	private static final class LabelAnchorNode {
		final Box box;
		final Box anchor;

		LabelAnchorNode(Box box, Box anchor) {
			this.box = box;
			this.anchor = anchor;
		}
	}

	private LabelAnchorNode labelAnchorNode(String name) {
		// Anchor: a small bordered box (the gear stand-in). Wrapped in an Align with horizontal
		// MIDDLE alignment so it stays at its intrinsic width (and centered) when placed inside
		// the surrounding VerticalLayout next to a wider label.
		Box anchor = Border.create().setContent(
			Padding.create().setAll(8).setContent(
				Text.create().setValue(name)));
		Box anchorAligned = Align.create()
			.setXAlign(Alignment.MIDDLE)
			.setContent(anchor);
		// Box: a vertical layout with a wider label above the anchor. Without Align the
		// VerticalLayout stretches the anchor to the box width; with Align the anchor keeps its
		// intrinsic width so anchor.right < box.right and the parent → bus segment must
		// terminate at anchor.right (not box.right) to land on the visible anchor edge.
		Box box = VerticalLayout.create()
			.addContent(Text.create().setValue("Long label for " + name + " (above the anchor)"))
			.addContent(anchorAligned);
		return new LabelAnchorNode(box, anchor);
	}

	private LabelAnchorNode gearOnlyNode(String name) {
		Box anchor = Border.create().setContent(
			Padding.create().setAll(8).setContent(
				Text.create().setValue(name)));
		return new LabelAnchorNode(anchor, anchor);
	}

	/**
	 * Like {@link #labelAnchorNode(String)} but with a much taller label region (simulating a
	 * multi-line text block above the small anchor). Used to exercise the row-wise layout
	 * constraints with extreme anchor offsets.
	 */
	private LabelAnchorNode tallLabelAnchorNode(String name) {
		Box anchor = Border.create().setContent(
			Padding.create().setAll(8).setContent(
				Text.create().setValue(name)));
		Box anchorAligned = Align.create()
			.setXAlign(Alignment.MIDDLE)
			.setContent(anchor);
		// Inflate the label area with explicit top padding so the box gets significantly taller
		// than the anchor (anchor mid Y sits deep inside the box).
		Box tallLabelArea = Padding.create().setTop(80).setBottom(0).setLeft(0).setRight(0).setContent(
			Text.create().setValue("Tall label for " + name));
		Box box = VerticalLayout.create()
			.addContent(tallLabelArea)
			.addContent(anchorAligned);
		return new LabelAnchorNode(box, anchor);
	}
	/**
	 * Asserts that no child of any node is placed above the child connected before it.
	 *
	 * <p>
	 * #29424: the connections of a node form an ordered list and leave its bus in that order.
	 * Compact packing slides a subtree into free space beside an earlier sibling, which must not
	 * carry it above a sibling that is connected earlier.
	 * </p>
	 */
	private void assertConnectionOrder(TreeLayout tree) {
		TreeRenderInfo info = (TreeRenderInfo) tree.getRenderInfo();
		for (TreeNode node : info.getNodes()) {
			TreeNode previous = null;
			for (TreeNode child : node.getChildren()) {
				if (previous != null) {
					assertTrue("Child connected at position " + node.getChildren().indexOf(child)
						+ " sits above the one connected before it: " + anchorMidY(child)
						+ " above " + anchorMidY(previous) + ".",
						anchorMidY(child) >= anchorMidY(previous) - 0.5);
				}
				previous = child;
			}
		}
	}

	/**
	 * Y coordinate of the point where the connection to the given node meets it.
	 */
	private static double anchorMidY(TreeNode node) {
		Box anchor = node.getAnchor();
		return node.getY() + anchor.getY() + 0.5 * anchor.getHeight();
	}


	/** Gap between two sibling nodes in the column offset tests. */
	private static final double OFFSET_SIBLING_GAP = 10;

	/** Gap between two nodes of different subtrees in the column offset tests. */
	private static final double OFFSET_SUBTREE_GAP = 25;

	/**
	 * A child with a column offset in a compact tree lets the following siblings move up into
	 * the column the offset frees, without overlaps, without boxes on the extended connection
	 * line, and in the declared child order.
	 */
	public void testColumnOffsetCompact() throws IOException {
		TreeLayout plain = createOffsetTree(true, -1);
		String plainSvg =
			writeToFile(diagram(plain), "./target/TestTreeLayout-column-offset-compact-none.svg");
		TreeLayout offset = createOffsetTree(true, 1);
		String svg = writeToFile(diagram(offset), "./target/TestTreeLayout-column-offset-compact.svg");

		// (a) The offset saves height, and the second child moves up.
		assertTrue("Offset must reduce the height: " + offset.getHeight() + " vs. " + plain.getHeight(),
			offset.getHeight() < plain.getHeight());
		assertTrue("Second child must move up.",
			boxBounds(svg, "B")[1] - boxBounds(svg, "R")[1] < boxBounds(plainSvg, "B")[1]
				- boxBounds(plainSvg, "R")[1]);

		// The offset child is one column further out: in the column of the other children's
		// children.
		assertEquals(boxBounds(svg, "B1")[0], boxBounds(svg, "A")[0], 0.01);

		// (b) No overlaps, gaps kept.
		assertGaps(offset, OFFSET_SIBLING_GAP, OFFSET_SUBTREE_GAP);

		// (c) No line (including the extended line to A) crosses a box.
		assertNoLineCrossesAnyBox(svg, OFFSET_LABELS);

		// (d) Children in declared order.
		assertConnectionOrder(offset);
		assertTrue(boxBounds(svg, "A")[1] < boxBounds(svg, "B")[1]);
		assertTrue(boxBounds(svg, "B")[1] < boxBounds(svg, "C")[1]);
	}

	/**
	 * An explicit column offset of 0 produces exactly the layout without the property.
	 */
	public void testColumnOffsetZero() throws IOException {
		for (boolean compact : new boolean[] { true, false }) {
			String plainSvg = writeToFile(diagram(createOffsetTree(compact, -1)),
				"./target/TestTreeLayout-column-offset-unset-" + compact + ".svg");
			String zeroSvg = writeToFile(diagram(createOffsetTree(compact, 0)),
				"./target/TestTreeLayout-column-offset-zero-" + compact + ".svg");
			assertEquals(plainSvg, zeroSvg);
		}
	}

	/**
	 * Without compact mode the offset subtree moves outwards, the height stays unchanged.
	 */
	public void testColumnOffsetComfort() throws IOException {
		TreeLayout plain = createOffsetTree(false, -1);
		String plainSvg =
			writeToFile(diagram(plain), "./target/TestTreeLayout-column-offset-comfort-none.svg");
		TreeLayout offset = createOffsetTree(false, 1);
		String svg = writeToFile(diagram(offset), "./target/TestTreeLayout-column-offset-comfort.svg");

		assertEquals(plain.getHeight(), offset.getHeight(), 0.01);
		for (String label : new String[] { "A", "A1", "A1x" }) {
			assertTrue("Node '" + label + "' must move outwards.",
				boxBounds(svg, label)[0] > boxBounds(plainSvg, label)[0]);
		}
		assertEquals(boxBounds(svg, "B1")[0], boxBounds(svg, "A")[0], 0.01);
		assertGaps(offset, OFFSET_SIBLING_GAP, OFFSET_SIBLING_GAP);
		assertNoLineCrossesAnyBox(svg, OFFSET_LABELS);
		assertConnectionOrder(offset);
	}

	/**
	 * A child with a column offset in a column-wise sub-grid moves outwards without overlapping
	 * anything.
	 */
	public void testColumnOffsetColumnWiseGrid() throws IOException {
		TreeLayout plain = buildOffsetGridTree(false, 0);
		String plainSvg =
			writeToFile(diagram(plain), "./target/TestTreeLayout-column-offset-grid-none.svg");
		TreeLayout tree = buildOffsetGridTree(false, 1);
		String svg = writeToFile(diagram(tree), "./target/TestTreeLayout-column-offset-grid.svg");

		assertTrue("Offset child must move outwards.",
			boxBounds(svg, "G2")[0] > boxBounds(plainSvg, "G2")[0]);
		assertNoOverlap(tree);
		assertNoLineCrossesAnyBox(svg, gridLabels());
	}

	/**
	 * A child with a column offset in a row-wise sub-grid keeps its cell, its descendants move
	 * outwards without overlapping anything.
	 */
	public void testColumnOffsetRowWiseGrid() throws IOException {
		TreeLayout plain = buildOffsetGridTree(true, 0);
		String plainSvg =
			writeToFile(diagram(plain), "./target/TestTreeLayout-column-offset-rowwise-none.svg");
		TreeLayout tree = buildOffsetGridTree(true, 1);
		String svg = writeToFile(diagram(tree), "./target/TestTreeLayout-column-offset-rowwise.svg");

		double[] cellPlain = boxBounds(plainSvg, "G2");
		double[] cell = boxBounds(svg, "G2");
		assertEquals(cellPlain[0], cell[0], 0.01);
		assertEquals(cellPlain[1], cell[1], 0.01);
		assertTrue("Descendants of the offset child must move outwards.",
			boxBounds(svg, "G2a")[0] > boxBounds(plainSvg, "G2a")[0]);
		assertTrue("Descendants of the offset child must start right of the other descendants.",
			boxBounds(svg, "G2a")[0] > boxBounds(svg, "G1a")[2]);
		assertNoOverlap(tree);
		assertNoLineCrossesAnyBox(svg, gridLabels());
	}

	/**
	 * The decoration on an offset connection is an obstacle for compact packing: no node box
	 * overlaps it.
	 */
	public void testColumnOffsetDecoration() throws IOException {
		TreeLayout tree = TreeLayout.create()
			.setCompact(true)
			.setSibblingGapY(OFFSET_SIBLING_GAP)
			.setSubtreeGapY(OFFSET_SUBTREE_GAP);
		Box root = node("R");
		tree.addNode(root);

		Box a = addChild(tree, root, "A");
		addChild(tree, a, "A1");
		addChild(tree, a, "A2");

		Box b = node("B");
		tree.addNode(b);
		tree.addConnection(TreeConnection.create()
			.setParent(connector(root))
			.setChild(connector(b))
			.setColumnOffset(1)
			.addDecoration(EdgeDecoration.create().setContent(Border.create().setContent(
				Padding.create().setLeft(5).setRight(5).setTop(60).setBottom(5).setContent(
					Text.create().setValue(DECORATION_LABEL))))));
		for (int i = 1; i <= 3; i++) {
			Box bi = addChild(tree, b, "B" + i);
			addChild(tree, bi, "B" + i + "x");
		}

		Box c = addChild(tree, root, "C");
		addChild(tree, c, "C1");
		addChild(tree, c, "C2");

		String[] labels = { "R", "A", "A1", "A2", "B", "B1", "B1x", "B2", "B2x", "B3", "B3x", "C", "C1",
			"C2" };
		String svg = writeToFile(diagram(tree), "./target/TestTreeLayout-column-offset-decoration.svg");

		double[] decoration = boxBounds(svg, DECORATION_LABEL);
		for (String label : labels) {
			double[] box = boxBounds(svg, label);
			boolean overlaps = box[0] < decoration[2] && decoration[0] < box[2]
				&& box[1] < decoration[3] && decoration[1] < box[3];
			assertFalse("Node '" + label + "' overlaps the decoration of the offset connection.", overlaps);
		}
		assertNoLineCrossesAnyBox(svg, labels);
		assertConnectionOrder(tree);
	}

	private static final String DECORATION_LABEL = "Label on offset connection";

	private static final String[] OFFSET_LABELS = { "R", "A", "A1", "A1x", "A2", "A2x", "A3", "A3x",
		"B", "B1", "B2", "C", "C1", "C2" };

	/**
	 * Tree {@code R → A, B, C}: {@code A} has a subtree of three levels ({@code A → A1..A3},
	 * each with one child), {@code B} and {@code C} have subtrees of two levels.
	 *
	 * @param columnOffset
	 *        The column offset of the connection {@code R → A}, or {@code -1} to not set the
	 *        property.
	 */
	private TreeLayout createOffsetTree(boolean compact, int columnOffset) {
		TreeLayout tree = TreeLayout.create()
			.setCompact(compact)
			.setSibblingGapY(OFFSET_SIBLING_GAP)
			.setSubtreeGapY(OFFSET_SUBTREE_GAP);
		Box root = node("R");
		tree.addNode(root);

		Box a = node("A");
		tree.addNode(a);
		TreeConnection toA = TreeConnection.create().setParent(connector(root)).setChild(connector(a));
		if (columnOffset >= 0) {
			toA.setColumnOffset(columnOffset);
		}
		tree.addConnection(toA);
		for (int i = 1; i <= 3; i++) {
			Box ai = addChild(tree, a, "A" + i);
			addChild(tree, ai, "A" + i + "x");
		}

		Box b = addChild(tree, root, "B");
		addChild(tree, b, "B1");
		addChild(tree, b, "B2");

		Box c = addChild(tree, root, "C");
		addChild(tree, c, "C1");
		addChild(tree, c, "C2");
		return tree;
	}

	/**
	 * Root with six children {@code G1..G6} in a sub-grid, {@code G1}, {@code G2} and {@code G4}
	 * with two children each; the connection to {@code G2} has the given column offset.
	 */
	private TreeLayout buildOffsetGridTree(boolean rowWise, int columnOffset) {
		TreeLayout tree = TreeLayout.create()
			.setChildSplitThreshold(rowWise ? 2 : 3)
			.setRowWise(rowWise)
			.setBridgeGapY(20);

		Box root = node("Root");
		tree.addNode(root);
		for (int i = 1; i <= 6; i++) {
			Box child = node("G" + i);
			tree.addNode(child);
			tree.addConnection(TreeConnection.create()
				.setParent(connector(root))
				.setChild(connector(child))
				.setColumnOffset(i == 2 ? columnOffset : 0));
			if (i == 1 || i == 2 || i == 4) {
				addChild(tree, child, "G" + i + "a");
				addChild(tree, child, "G" + i + "b");
			}
		}
		return tree;
	}

	private static String[] gridLabels() {
		return new String[] { "Root", "G1", "G1a", "G1b", "G2", "G2a", "G2b", "G3", "G4", "G4a", "G4b",
			"G5", "G6" };
	}

	private static Diagram diagram(TreeLayout tree) {
		return Diagram.create().setRoot(Padding.create().setAll(20).setContent(tree));
	}

	private void assertNoLineCrossesAnyBox(String svg, String[] labels) {
		for (String label : labels) {
			assertNoLineCrossesBox(svg, label);
		}
	}

	/**
	 * Asserts that no two node boxes overlap.
	 */
	private void assertNoOverlap(TreeLayout tree) {
		assertGaps(tree, 0, 0);
	}

	/**
	 * Asserts that two node boxes sharing an X range keep a vertical distance of at least
	 * {@code siblingGap} if they have the same parent, and {@code subtreeGap} otherwise.
	 */
	private void assertGaps(TreeLayout tree, double siblingGap, double subtreeGap) {
		TreeRenderInfo info = (TreeRenderInfo) tree.getRenderInfo();
		List<TreeNode> nodes = new ArrayList<>(info.getNodes());
		for (int i = 0; i < nodes.size(); i++) {
			TreeNode n1 = nodes.get(i);
			for (int j = i + 1; j < nodes.size(); j++) {
				TreeNode n2 = nodes.get(j);
				double l1 = n1.getX();
				double r1 = l1 + n1.getBox().getWidth();
				double l2 = n2.getX();
				double r2 = l2 + n2.getBox().getWidth();
				if (r1 <= l2 || r2 <= l1) {
					continue;
				}
				double gap = n1.getParent() == n2.getParent() ? siblingGap : subtreeGap;
				double distance = Math.max(n2.getY() - n1.getBottom(), n1.getY() - n2.getBottom());
				assertTrue("Nodes " + label(n1) + " and " + label(n2) + " are only " + distance
					+ " apart, expected " + gap + ".", distance >= gap - 0.01);
			}
		}
	}

	private static String label(TreeNode node) {
		Box box = node.getBox();
		while (!(box instanceof Text)) {
			if (box instanceof Border border) {
				box = border.getContent();
			} else if (box instanceof Padding padding) {
				box = padding.getContent();
			} else {
				return String.valueOf(box);
			}
		}
		return ((Text) box).getValue();
	}

	/** Horizontal gap between two columns in the column alignment tests. */
	private static final double ALIGN_GAP_X = 40;

	/** Length of a closed connector symbol at a line of thickness 1. */
	private static final double SYMBOL_LENGTH = expectedInset(ConnectorSymbol.FILLED_ARROW);

	/**
	 * With {@link ColumnAlign#ANCHOR} the anchor centers of the children of a node lie on one
	 * line, the column keeps its distance to the parent and to the next column, and no line
	 * crosses a node.
	 */
	public void testColumnAlignAnchor() throws IOException {
		AlignTree aligned = createAlignTree(false, ColumnAlign.ANCHOR);
		String svg =
			writeToFile(diagram(aligned._tree), "./target/TestTreeLayout-column-align-anchor.svg");

		// (a) One line through the anchor centers, for D through the center of the node. A1 and
		// D1 have different parents and form columns of their own.
		assertAnchorsAligned(aligned, "A", "B", "C", "D");

		// The anchors are at different positions in nodes of different widths: the nodes do
		// not start at the same edge.
		assertTrue(node(aligned, "A").getX() != node(aligned, "B").getX());

		// (b) No overlaps, the column keeps gapX to its parent and to the next column.
		assertNoOverlap(aligned._tree);
		assertColumnGap(aligned, new String[] { "R" }, new String[] { "A", "B", "C", "D" });
		assertColumnGap(aligned, new String[] { "A", "B", "C", "D" }, new String[] { "A1", "D1" });
		assertNoLineCrossesNode(svg, aligned._tree);
	}

	/**
	 * In a compact tree, the nodes of the same depth below a common parent are aligned at their
	 * anchors, also across sibling subtrees.
	 */
	public void testColumnAlignAnchorCompact() throws IOException {
		AlignTree aligned = createCompactAlignTree(ColumnAlign.ANCHOR);
		String svg = writeToFile(diagram(aligned._tree),
			"./target/TestTreeLayout-column-align-anchor-compact.svg");

		// (c) The children of P and Q form one column.
		assertAnchorsAligned(aligned, "A", "B", "C", "D");
		assertAnchorsAligned(aligned, "P", "Q");
		assertNoOverlap(aligned._tree);
		assertColumnGap(aligned, new String[] { "P", "Q" }, new String[] { "A", "B", "C", "D" });
		assertNoLineCrossesNode(svg, aligned._tree);

		// The tree of the first test in compact mode.
		AlignTree compact = createAlignTree(true, ColumnAlign.ANCHOR);
		String compactSvg = writeToFile(diagram(compact._tree),
			"./target/TestTreeLayout-column-align-anchor-compact-single.svg");
		assertAnchorsAligned(compact, "A", "B", "C", "D");
		assertAnchorsAligned(compact, "A1", "D1");
		assertNoOverlap(compact._tree);
		assertColumnGap(compact, new String[] { "R" }, new String[] { "A", "B", "C", "D" });
		assertColumnGap(compact, new String[] { "A", "B", "C", "D" }, new String[] { "A1", "D1" });
		assertNoLineCrossesNode(compactSvg, compact._tree);
	}

	/**
	 * In a column-wise sub-grid each sub-column is aligned at the anchors of its nodes on its own.
	 */
	public void testColumnAlignAnchorColumnWiseGrid() throws IOException {
		AlignTree aligned = createAlignGridTree(false, ColumnAlign.ANCHOR);
		String svg = writeToFile(diagram(aligned._tree),
			"./target/TestTreeLayout-column-align-anchor-grid.svg");

		// (d) Sub-columns G0..G2 and G3..G5.
		assertAnchorsAligned(aligned, "G0", "G1", "G2");
		assertAnchorsAligned(aligned, "G3", "G4", "G5");
		assertNoOverlap(aligned._tree);
		assertNoLineCrossesNode(svg, aligned._tree);
	}

	/**
	 * In a row-wise sub-grid each sub-column is aligned at the anchors of its nodes on its own;
	 * the grandchildren placed one below the other right of the sub-grid form a column as well.
	 */
	public void testColumnAlignAnchorRowWiseGrid() throws IOException {
		AlignTree aligned = createAlignGridTree(true, ColumnAlign.ANCHOR);
		String svg = writeToFile(diagram(aligned._tree),
			"./target/TestTreeLayout-column-align-anchor-rowwise.svg");

		// (d) Two sub-columns: even and odd children.
		assertAnchorsAligned(aligned, "G0", "G2", "G4");
		assertAnchorsAligned(aligned, "G1", "G3", "G5");
		assertAnchorsAligned(aligned, "G0a", "G0b", "G4a");
		assertNoOverlap(aligned._tree);
		assertNoLineCrossesNode(svg, aligned._tree);
	}

	/**
	 * The parent keeps its position relative to its first and last child: it is not aligned
	 * with the column.
	 */
	public void testColumnAlignAnchorParent() throws IOException {
		for (boolean compact : new boolean[] { false, true }) {
			AlignTree start = createAlignTree(compact, ColumnAlign.START);
			writeToFile(diagram(start._tree), "./target/TestTreeLayout-column-align-start-" + compact + ".svg");
			AlignTree anchor = createAlignTree(compact, ColumnAlign.ANCHOR);
			writeToFile(diagram(anchor._tree), "./target/TestTreeLayout-column-align-anchor-" + compact + ".svg");

			// (e) Same vertical relation to the first and the last child, same column start.
			for (String child : new String[] { "A", "D" }) {
				assertEquals(anchorMidY(node(start, "R")) - anchorMidY(node(start, child)),
					anchorMidY(node(anchor, "R")) - anchorMidY(node(anchor, child)), 0.01);
			}
			assertEquals(node(start, "R").getX(), node(anchor, "R").getX(), 0.01);
		}
	}

	/**
	 * With {@link ColumnAlign#START} the layout is the same as without the property.
	 */
	public void testColumnAlignStart() throws IOException {
		// (f) Same SVG with and without the property.
		for (boolean compact : new boolean[] { false, true }) {
			assertEquals(
				writeToFile(diagram(createAlignTree(compact, null)._tree),
					"./target/TestTreeLayout-column-align-unset-" + compact + ".svg"),
				writeToFile(diagram(createAlignTree(compact, ColumnAlign.START)._tree),
					"./target/TestTreeLayout-column-align-start-" + compact + ".svg"));
		}
		for (boolean rowWise : new boolean[] { false, true }) {
			assertEquals(
				writeToFile(diagram(createAlignGridTree(rowWise, null)._tree),
					"./target/TestTreeLayout-column-align-grid-unset-" + rowWise + ".svg"),
				writeToFile(diagram(createAlignGridTree(rowWise, ColumnAlign.START)._tree),
					"./target/TestTreeLayout-column-align-grid-start-" + rowWise + ".svg"));
		}
		assertEquals(
			writeToFile(diagram(createCompactAlignTree(null)._tree),
				"./target/TestTreeLayout-column-align-compact-unset.svg"),
			writeToFile(diagram(createCompactAlignTree(ColumnAlign.START)._tree),
				"./target/TestTreeLayout-column-align-compact-start.svg"));
		assertEquals(
			writeToFile(diagram(createAlignOffsetTree(null)._tree),
				"./target/TestTreeLayout-column-align-offset-unset.svg"),
			writeToFile(diagram(createAlignOffsetTree(ColumnAlign.START)._tree),
				"./target/TestTreeLayout-column-align-offset-start.svg"));

		// With start, the nodes of a column start at the same edge.
		AlignTree start = createAlignTree(false, ColumnAlign.START);
		writeToFile(diagram(start._tree), "./target/TestTreeLayout-column-align-start.svg");
		for (String label : new String[] { "B", "C", "D" }) {
			assertEquals(node(start, "A").getX(), node(start, label).getX(), 0.01);
		}
	}

	/**
	 * Column alignment and a column offset in a compact tree: the child moved outwards is aligned
	 * with the column it moves into.
	 */
	public void testColumnAlignAnchorColumnOffset() throws IOException {
		AlignTree aligned = createAlignOffsetTree(ColumnAlign.ANCHOR);
		String svg = writeToFile(diagram(aligned._tree),
			"./target/TestTreeLayout-column-align-anchor-offset.svg");

		assertAnchorsAligned(aligned, "B", "C");
		assertAnchorsAligned(aligned, "A", "B1", "B2", "C1", "C2");
		assertNoOverlap(aligned._tree);
		assertNoLineCrossesNode(svg, aligned._tree);
		assertConnectionOrder(aligned._tree);
	}

	/**
	 * A tree layout with access to the anchors of its nodes by label.
	 */
	private static final class AlignTree {
		final TreeLayout _tree;

		final Map<String, Box> _anchors = new HashMap<>();

		AlignTree(TreeLayout tree) {
			_tree = tree;
		}

		TreeRenderInfo info() {
			return (TreeRenderInfo) _tree.getRenderInfo();
		}
	}

	/**
	 * Content alignment within the node that places the anchor at the start ({@link Alignment#START}),
	 * in the middle ({@link Alignment#MIDDLE}) or at the end ({@link Alignment#STOP}) of a wide
	 * node, or {@code null} for a node without an anchor of its own.
	 */
	private static final Alignment[] ANCHOR_POSITIONS =
		{ Alignment.START, Alignment.MIDDLE, Alignment.STOP, null };

	/** Descriptions of different lengths for the nodes with an anchor of their own. */
	private static final String[] ANCHOR_DESCRIPTIONS =
		{ "Description of a medium length", "A considerably longer description of the node", "Short text",
			null };

	/**
	 * Tree {@code R → A, B, C, D} with the anchors of {@code A}, {@code B}, {@code C} at the start,
	 * middle and end of nodes of different widths, and {@code D} without an anchor of its own;
	 * {@code A} and {@code D} have one child each ({@code A1}, {@code D1}).
	 */
	private AlignTree createAlignTree(boolean compact, ColumnAlign columnAlign) {
		AlignTree result = new AlignTree(alignLayout(columnAlign).setCompact(compact));
		alignNode(result, "R", -1, null);
		String[] labels = { "A", "B", "C", "D" };
		for (int i = 0; i < labels.length; i++) {
			alignNode(result, labels[i], i, "R");
		}
		alignNode(result, "A1", 2, "A");
		alignNode(result, "D1", 0, "D");
		return result;
	}

	/**
	 * Compact tree {@code R → P, Q} with {@code P → A, B} and {@code Q → C, D}, the anchors placed
	 * as in {@link #createAlignTree(boolean, ColumnAlign)}.
	 */
	private AlignTree createCompactAlignTree(ColumnAlign columnAlign) {
		AlignTree result = new AlignTree(alignLayout(columnAlign).setCompact(true));
		alignNode(result, "R", -1, null);
		alignNode(result, "P", 2, "R");
		alignNode(result, "Q", 0, "R");
		alignNode(result, "A", 0, "P");
		alignNode(result, "B", 1, "P");
		alignNode(result, "C", 2, "Q");
		alignNode(result, "D", 3, "Q");
		return result;
	}

	/**
	 * Root with six children {@code G0..G5} in a sub-grid (column-wise: two sub-columns of three,
	 * row-wise: two sub-columns), the anchors placed in turn at the start, middle and end of the
	 * node, or the node without an anchor of its own. {@code G0} has two children, {@code G4}
	 * one.
	 */
	private AlignTree createAlignGridTree(boolean rowWise, ColumnAlign columnAlign) {
		AlignTree result = new AlignTree(alignLayout(columnAlign)
			.setChildSplitThreshold(rowWise ? 2 : 3)
			.setRowWise(rowWise)
			.setSubGridCols(rowWise ? 2 : 0)
			.setBridgeGapY(20));
		alignNode(result, "Root", -1, null);
		for (int i = 0; i < 6; i++) {
			alignNode(result, "G" + i, i % ANCHOR_POSITIONS.length, "Root");
		}
		alignNode(result, "G0a", 1, "G0");
		alignNode(result, "G0b", 3, "G0");
		alignNode(result, "G4a", 2, "G4");
		return result;
	}

	/**
	 * Compact tree {@code R → A, B, C}: the connection to {@code A} has a column offset of 1,
	 * {@code B} and {@code C} have two children each.
	 */
	private AlignTree createAlignOffsetTree(ColumnAlign columnAlign) {
		AlignTree result = new AlignTree(alignLayout(columnAlign)
			.setCompact(true)
			.setSibblingGapY(OFFSET_SIBLING_GAP)
			.setSubtreeGapY(OFFSET_SUBTREE_GAP));
		alignNode(result, "R", -1, null);
		alignNode(result, "A", 0, "R");
		result._tree.getConnections().get(0).setColumnOffset(1);
		alignNode(result, "B", 2, "R");
		alignNode(result, "B1", 1, "B");
		alignNode(result, "B2", 3, "B");
		alignNode(result, "C", 3, "R");
		alignNode(result, "C1", 0, "C");
		alignNode(result, "C2", 2, "C");
		return result;
	}

	private static TreeLayout alignLayout(ColumnAlign columnAlign) {
		TreeLayout tree = TreeLayout.create().setGapX(ALIGN_GAP_X);
		if (columnAlign != null) {
			tree.setColumnAlign(columnAlign);
		}
		return tree;
	}

	/**
	 * Adds a node to the tree.
	 *
	 * @param position
	 *        Index into {@link #ANCHOR_POSITIONS} for the position of the anchor in the node, or
	 *        {@code -1} for a plain node.
	 * @param parent
	 *        Label of the parent node, or {@code null} for a root.
	 */
	private void alignNode(AlignTree tree, String label, int position, String parent) {
		Box box;
		Box anchor;
		if (position < 0 || ANCHOR_POSITIONS[position] == null) {
			box = node(label);
			anchor = box;
		} else {
			LabelAnchorNode described =
				describedNode(label, ANCHOR_DESCRIPTIONS[position], ANCHOR_POSITIONS[position]);
			box = described.box;
			anchor = described.anchor;
		}
		tree._tree.addNode(box);
		tree._anchors.put(label, anchor);
		if (parent != null) {
			tree._tree.addConnection(TreeConnection.create()
				.setParent(connector(tree._anchors.get(parent)))
				.setChild(connector(anchor)));
		}
	}

	private static TreeNode node(AlignTree tree, String label) {
		return tree.info().getNodeForAnchor(tree._anchors.get(label));
	}

	/**
	 * X coordinate of the center of the node's anchor.
	 */
	private static double anchorCenterX(AlignTree tree, String label) {
		Box anchor = tree._anchors.get(label);
		return node(tree, label).getX() + anchor.getX() + 0.5 * anchor.getWidth();
	}

	private static void assertAnchorsAligned(AlignTree tree, String... labels) {
		double expected = anchorCenterX(tree, labels[0]);
		for (String label : labels) {
			assertEquals("Anchor center of '" + label + "' not aligned with '" + labels[0] + "'.",
				expected, anchorCenterX(tree, label), 0.01);
		}
	}

	/**
	 * Asserts that the nodes of the column {@code right} start at least the column gap right of
	 * the nodes of the column {@code left}.
	 */
	private static void assertColumnGap(AlignTree tree, String[] left, String[] right) {
		double leftEnd = Double.NEGATIVE_INFINITY;
		for (String label : left) {
			TreeNode node = node(tree, label);
			leftEnd = Math.max(leftEnd, node.getX() + node.getBox().getWidth());
		}
		double rightStart = Double.POSITIVE_INFINITY;
		for (String label : right) {
			rightStart = Math.min(rightStart, node(tree, label).getX());
		}
		assertTrue("Column gap only " + (rightStart - leftEnd) + ".",
			rightStart - leftEnd >= ALIGN_GAP_X - 0.01);
	}

	/**
	 * Asserts that no connection line runs through a node box, except for the line entering or
	 * leaving the node's own anchor.
	 */
	private void assertNoLineCrossesNode(String svg, TreeLayout tree) {
		TreeRenderInfo info = (TreeRenderInfo) tree.getRenderInfo();
		List<double[]> segments = lineSegments(svg);
		for (TreeNode node : info.getNodes()) {
			Box box = node.getBox();
			double[] bounds = { node.getX(), node.getY(), node.getX() + box.getWidth(),
				node.getY() + box.getHeight() };
			Box anchor = node.getAnchor();
			double anchorLeft = node.getX() + anchor.getX();
			double anchorRight = anchorLeft + anchor.getWidth();
			double anchorTop = node.getY() + anchor.getY();
			double anchorBottom = anchorTop + anchor.getHeight();
			for (double[] segment : segments) {
				if (!crosses(segment, bounds)) {
					continue;
				}
				boolean ownConnection = segment[1] == segment[3]
					&& segment[1] >= anchorTop && segment[1] <= anchorBottom
					&& (touches(segment, anchorLeft) || touches(segment, anchorRight));
				assertTrue("Segment " + Arrays.toString(segment) + " crosses node " + label(node) + " "
					+ Arrays.toString(bounds) + ".", ownConnection);
			}
		}
	}

	private static boolean touches(double[] segment, double x) {
		return Math.abs(segment[0] - x) < 0.01 || Math.abs(segment[2] - x) < 0.01;
	}

	/**
	 * A simple tree drawn in each direction.
	 */
	public void testDirectionSimple() throws IOException {
		assertDirections("simple", tree -> {
			tree.add("R", null);
			tree.add("A", "R");
			tree.add("B", "R");
			tree.add("C", "R");
			tree.add("A1", "A");
			tree.add("A2", "A");
		});
	}

	/**
	 * A compact tree with anchors that do not cover their nodes drawn in each direction.
	 */
	public void testDirectionCompact() throws IOException {
		assertDirections("compact", tree -> {
			tree._tree.setCompact(true);
			tree.addPadded("R", null);
			tree.addPadded("A", "R");
			tree.addPadded("A1", "A");
			tree.addPadded("A1a", "A1");
			tree.addPadded("A2", "A");
			tree.addPadded("B", "R");
			tree.addPadded("C", "R");
			tree.addPadded("C1", "C");
		});
	}

	/**
	 * A column-wise sub-grid drawn in each direction.
	 */
	public void testDirectionColumnWiseGrid() throws IOException {
		assertDirections("grid-columnwise", tree -> {
			tree._tree.setChildSplitThreshold(3).setBridgeGapY(20);
			buildDirectionGrid(tree);
		});
	}

	/**
	 * A row-wise sub-grid drawn in each direction.
	 */
	public void testDirectionRowWiseGrid() throws IOException {
		assertDirections("grid-rowwise", tree -> {
			tree._tree.setChildSplitThreshold(2).setRowWise(true);
			buildDirectionGrid(tree);
		});
	}

	/**
	 * A compact tree with a column offset drawn in each direction.
	 */
	public void testDirectionColumnOffset() throws IOException {
		assertDirections("column-offset", tree -> {
			tree._tree.setCompact(true).setSibblingGapY(OFFSET_SIBLING_GAP).setSubtreeGapY(OFFSET_SUBTREE_GAP);
			tree.add("R", null);
			tree.add("A", "R").setColumnOffset(1);
			for (int i = 1; i <= 3; i++) {
				tree.add("A" + i, "A");
				tree.add("A" + i + "x", "A" + i);
			}
			tree.add("B", "R");
			tree.add("B1", "B");
			tree.add("B2", "B");
			tree.add("C", "R");
			tree.add("C1", "C");
		});
	}

	/**
	 * A tree whose columns are aligned at the anchors of their nodes drawn in each direction.
	 */
	public void testDirectionColumnAlignAnchor() throws IOException {
		assertDirections("column-align-anchor", tree -> {
			tree._tree.setColumnAlign(ColumnAlign.ANCHOR);
			tree.addPadded("R", null);
			tree.addPadded("A", "R");
			tree.addPadded("B", "R");
			tree.add("C", "R");
			tree.addPadded("D", "R");
			tree.addPadded("A1", "A");
			tree.add("D1", "D");
			tree.addPadded("D2", "D");
		});
	}

	/**
	 * Connections with decorations and symbols drawn in each direction.
	 */
	public void testDirectionDecorationsAndSymbols() throws IOException {
		assertDirections("decorations", tree -> {
			tree.add("R", null);
			tree.add("A", "R").addDecoration(tree.decoration(50, 14)).addDecoration(tree.decoration(30, 10));
			TreeConnection toB = tree.add("B", "R").addDecoration(tree.decoration(80, 20));
			toB.getChild().setSymbol(ConnectorSymbol.FILLED_ARROW);
			toB.getParent().setSymbol(ConnectorSymbol.DIAMOND);
			TreeConnection toC = tree.add("C", "R");
			toC.getChild().setSymbol(ConnectorSymbol.CLOSED_ARROW);
			toC.getParent().setSymbol(ConnectorSymbol.FILLED_DIAMOND);
			tree.add("B1", "B").addDecoration(tree.decoration(24, 30));
			tree.add("B2", "B").getChild().setSymbol(ConnectorSymbol.ARROW);
		});
	}

	/**
	 * Nodes whose anchors cover only a part of the node drawn in each direction.
	 */
	public void testDirectionPartialAnchor() throws IOException {
		assertDirections("partial-anchor", tree -> {
			tree.addPadded("R", null);
			tree.addPadded("A", "R");
			tree.addPadded("B", "R");
			tree.addPadded("A1", "A");
			tree.addPadded("A2", "A");
			tree.addPadded("B1", "B");
		});
	}

	/**
	 * A decoration that is higher than the distance of its line to the top edge of the node
	 * enlarges the tree.
	 */
	public void testDecorationAtTreeEdge() throws IOException {
		DirectionTree tree = assertDecorationSpace("edge", t -> {
			t.add("R", null, 60, 24);
			t.add("A", "R", 60, 24).addDecoration(t.decoration(10, 24));
		});
		assertPosition(tree, "A", 100, 12);
		assertPosition(tree, "R", 0, 12);
		assertEquals(36, tree._tree.getHeight(), 0.01);
	}

	/**
	 * The gap between siblings applies to the decorations of the second one, the parent stays
	 * aligned with the anchors of its children.
	 */
	public void testDecorationsBetweenSiblings() throws IOException {
		DirectionTree tree = assertDecorationSpace("siblings", t -> {
			t._tree.setParentAlign(0.5);
			t.add("R", null, 60, 24);
			t.add("A", "R", 60, 24);
			t.add("B", "R", 60, 24).addDecoration(t.decoration(10, 30)).addDecoration(t.decoration(10, 40));
		});
		assertPosition(tree, "A", 100, 0);
		// 24 (height of A) + 20 (gap) + 70 - 12 (overhang).
		assertPosition(tree, "B", 100, 102);
		assertPosition(tree, "R", 0, 51);
	}

	public void testDecorationSpaceLinear() throws IOException {
		assertDecorationSpace("linear", TestTreeLayout::buildDecoratedTree);
	}

	public void testDecorationSpaceCompact() throws IOException {
		assertDecorationSpace("compact", tree -> {
			tree._tree.setCompact(true);
			buildDecoratedTree(tree);
		});
	}

	public void testDecorationSpaceColumnWiseGrid() throws IOException {
		for (boolean compact : new boolean[] { false, true }) {
			assertDecorationSpace("grid-columnwise" + (compact ? "-compact" : ""), tree -> {
				tree._tree.setCompact(compact).setChildSplitThreshold(2).setBridgeGapY(20);
				buildDecoratedTree(tree);
			});
		}
	}

	public void testDecorationSpaceRowWiseGrid() throws IOException {
		for (boolean compact : new boolean[] { false, true }) {
			assertDecorationSpace("grid-rowwise" + (compact ? "-compact" : ""), tree -> {
				tree._tree.setCompact(compact).setChildSplitThreshold(2).setRowWise(true);
				buildDecoratedTree(tree);
			});
		}
	}

	/**
	 * Nodes whose anchor is not in their middle, and a connection that does not enter the middle
	 * of the anchor.
	 */
	public void testDecorationSpacePartialAnchor() throws IOException {
		for (ColumnAlign align : ColumnAlign.values()) {
			assertDecorationSpace("partial-anchor-" + align.protocolName(), tree -> {
				tree._tree.setColumnAlign(align);
				tree.addPadded("R", null);
				tree.addPadded("A", "R").addDecoration(tree.decoration(50, 40));
				tree.addPadded("B", "R").addDecoration(tree.decoration(20, 30)).addDecoration(tree.decoration(70, 30));
				TreeConnection toC = tree.addPadded("C", "R").addDecoration(tree.decoration(30, 50));
				toC.getChild().setConnectPosition(0.25).setSymbol(ConnectorSymbol.FILLED_ARROW);
				tree.addPadded("A1", "A").addDecoration(tree.decoration(90, 60));
				tree.addPadded("B1", "B");
				tree.addPadded("B2", "B").addDecoration(tree.decoration(15, 70));
			});
		}
	}

	/**
	 * In a row-wise sub-grid, the line to a node of a follow-up sub-column keeps its decorations
	 * off the nodes of the sub-columns before, and the columns are far enough apart for
	 * decorations that are wider than a sub-column.
	 */
	public void testDecorationsPassingSubColumns() throws IOException {
		DirectionTree tree = assertDecorationSpace("grid-rowwise-passing", t -> {
			t._tree.setChildSplitThreshold(2).setRowWise(true);
			t.add("R", null, 60, 24);
			t.add("A", "R", 20, 24);
			t.add("B", "R", 20, 60).addDecoration(t.decoration(150, 30));
			t.add("C", "R", 20, 24);
			t.add("A1", "A", 20, 24).addDecoration(t.decoration(45, 10));
			t.add("A2", "A", 20, 24);
		});
		// The line to B runs sibblingGapY and the height of the decoration below A.
		assertEquals(tree.position("A")[1] + 24 + 20 + 30, tree.position("B")[1] + 30, 0.01);
	}

	/**
	 * In a row-wise sub-grid, the distance to the nodes of the sub-columns before applies to the
	 * drawn line, also if it does not enter or leave the anchor in the middle.
	 */
	public void testConnectPositionInSubGrid() throws IOException {
		DirectionTree tree = assertDecorationSpace("grid-rowwise-position", t -> {
			t._tree.setChildSplitThreshold(2).setRowWise(true);
			t.add("R", null, 60, 24);
			t.add("A", "R", 40, 24);
			t.add("B", "R", 40, 100).getChild().setConnectPosition(0.25);
			t.add("C", "R", 40, 60).addDecoration(t.decoration(30, 20));
			t.add("D", "R", 40, 100).addDecoration(t.decoration(90, 10)).getChild().setConnectPosition(0.25);
			TreeConnection toC1 = t.add("C1", "C", 40, 100).addDecoration(t.decoration(30, 40));
			toC1.getParent().setConnectPosition(1);
			toC1.getChild().setConnectPosition(0.75);
		});
		assertEquals("Line into B", tree.position("A")[1] + 24 + 20, tree.position("B")[1] + 25, 0.01);
		// The line leaving C at its lower edge passes the sub-column of D.
		assertEquals("Upper edge of D", tree.position("C")[1] + 60 + 20, tree.position("D")[1], 0.01);
	}

	/**
	 * In a sub-grid, each connection leaves the parent and enters the child at its own position with
	 * its own symbols. The buses reach to all of these lines.
	 */
	public void testSubGridConnectorsPerConnection() throws IOException {
		ConnectorSymbol[] symbols = ConnectorSymbol.values();
		double[] positions = { 0, 1, 0.25, 0.5, 0.75 };
		for (boolean rowWise : new boolean[] { false, true }) {
			for (boolean compact : new boolean[] { false, true }) {
				for (double childPosition : new double[] { 0, 0.5, 1 }) {
					String name = "grid-" + (rowWise ? "rowwise" : "columnwise") + (compact ? "-compact" : "")
						+ "-connectors-" + childPosition;
					DirectionTree result = assertDecorationSpace(name, tree -> {
						tree._tree.setCompact(compact).setChildSplitThreshold(2).setRowWise(rowWise)
							.setBridgeGapY(20);
						tree.add("R", null, 60, 80);
						tree.add("N", "R", 60, 80);
						for (int n = 0; n < 5; n++) {
							for (String parent : new String[] { "R", "N" }) {
								TreeConnection connection = tree.add(parent + n, parent, 40, 40 + 20 * (n % 3));
								connection.getParent().setConnectPosition(positions[n])
									.setSymbol(symbols[(n + 1) % symbols.length]);
								connection.getChild().setConnectPosition(childPosition)
									.setSymbol(symbols[(n + 2) % symbols.length]);
								if (n % 2 == 0) {
									connection.addDecoration(tree.decoration(30, 15));
								}
							}
						}
					});
					// The space between the parent and its primary bus, in which the symbols are drawn.
					TreeRenderInfo info = (TreeRenderInfo) result._tree.getRenderInfo();
					int grids = 0;
					for (TreeNode node : info.getNodes()) {
						TreeRenderInfo.GridInfo grid = info.getGridInfo(node);
						if (grid != null) {
							grids++;
							double space = grid.getBusX()[0] - node.getX() - node.getWidth();
							assertTrue(name + ": " + space, space >= result._tree.getGapX() / 2 - 0.01);
						}
					}
					assertEquals(2, grids);
				}
			}
		}
	}

	/**
	 * The symbol at the parent end is drawn for each connection of a different look, also in a
	 * sub-grid.
	 */
	public void testSubGridParentSymbols() throws IOException {
		for (boolean rowWise : new boolean[] { false, true }) {
			for (int threshold : new int[] { 0, 2 }) {
				DirectionTree tree = DirectionTree.create(t -> {
					t._tree.setChildSplitThreshold(threshold).setRowWise(rowWise);
					t.add("R", null);
					for (int n = 0; n < 4; n++) {
						TreeConnection connection = t.add("A" + n, "R");
						connection.setStrokeStyle("#00000" + n);
						connection.getParent().setSymbol(ConnectorSymbol.FILLED_DIAMOND);
					}
				}, DiagramDirection.LTR, null);
				String svg = writeToFile(diagram(tree._tree), "./target/TestTreeLayout-grid-parent-symbols.svg");
				assertEquals("Symbols with threshold " + threshold, 4, symbolCount(svg));
			}
		}
	}

	/**
	 * Connections of the same look draw the sections and the symbol they share only once, in each
	 * kind of sub-grid.
	 */
	public void testSharedSectionsDrawnOnce() throws IOException {
		for (DiagramDirection direction : DiagramDirection.values()) {
			for (boolean rowWise : new boolean[] { false, true }) {
				for (int threshold : new int[] { 0, 2 }) {
					DirectionTree tree = DirectionTree.create(t -> {
						t._tree.setChildSplitThreshold(threshold).setRowWise(rowWise);
						t.add("R", null);
						for (int n = 0; n < 6; n++) {
							t.add("A" + n, "R").getParent().setSymbol(ConnectorSymbol.FILLED_DIAMOND);
						}
						// Own sections beside those of the root.
						t.add("B", "A0");
						t.add("C", "A0");
					}, direction, direction);
					String svg = writeToFile(diagram(tree._tree), "./target/TestTreeLayout-shared-sections.svg");
					String message = direction + ", threshold " + threshold + ", row-wise " + rowWise;
					assertEquals(message, 1, symbolCount(svg));
					assertNoSectionTwice(message, lineSegments(svg));

					TreeConnection connection = tree._tree.getConnections().get(0);
					double[] dir = physicalDirection(direction);
					double inset = expectedInset(ConnectorSymbol.FILLED_DIAMOND);
					double startX = connection.getParent().getX() + dir[0] * inset;
					double startY = connection.getParent().getY() + dir[1] * inset;
					int stubs = 0;
					for (double[] segment : lineSegments(svg)) {
						if (Math.abs(segment[0] - startX) < 0.01 && Math.abs(segment[1] - startY) < 0.01) {
							stubs++;
						}
					}
					assertEquals(message, 1, stubs);
				}
			}
		}
	}

	/**
	 * Connections whose lines leave the parent at different positions share only a part of the bus.
	 */
	public void testSharedBusWithSeparateStubs() throws IOException {
		DirectionTreeBuilder builder = tree -> {
			tree.add("R", null, 40, 100);
			for (int n = 0; n < 5; n++) {
				tree.add("A" + n, "R", 40, 60).getParent()
					.setConnectPosition(new double[] { 0.1, 0.9, 0.5, 0.1, 0.5 }[n]);
			}
		};
		assertDecorationSpace("shared-bus", builder);

		DirectionTree tree = DirectionTree.create(builder, DiagramDirection.LTR, null);
		assertNoSectionTwice("Separate stubs", lineSegments(
			writeToFile(diagram(tree._tree), "./target/TestTreeLayout-shared-bus.svg")));
	}

	/**
	 * A connection of a different look draws its whole line and its symbol, the last connection lies
	 * on top.
	 */
	public void testSharedSectionsOfDifferentLooks() throws IOException {
		DirectionTree tree = DirectionTree.create(t -> {
			t.add("R", null, 40, 20);
			t.add("A", "R", 40, 20);
			t.add("B", "R", 40, 20).setStrokeStyle("red");
			t.add("C", "R", 40, 20).setThickness(3.0);
			t.add("D", "R", 40, 20).setStrokeStyle("red");
			t.add("E", "R", 40, 20);
			t._tree.getConnections().forEach(c -> c.getParent().setSymbol(ConnectorSymbol.FILLED_DIAMOND));
		}, DiagramDirection.LTR, null);
		String svg = writeToFile(diagram(tree._tree), "./target/TestTreeLayout-shared-looks.svg");
		assertEquals("One symbol for each look.", 3, symbolCount(svg));

		List<String> stubs = new ArrayList<>();
		Matcher paths = Pattern.compile("<path\\b[^>]*>").matcher(svg);
		while (paths.find()) {
			String path = paths.group();
			for (double[] segment : path.contains(" z\"") ? new ArrayList<double[]>() : lineSegments(path)) {
				if (segment[1] == segment[3] && Math.min(segment[0], segment[2]) < 60 - 1) {
					stubs.add((path.contains("\"#FF0000\"") ? "red" : "black") + (path.contains("stroke-width=\"3") ? " thick" : ""));
				}
			}
		}
		assertEquals(Arrays.asList("black thick", "red", "black"), stubs);
	}

	/**
	 * Connections of the same look share their line also if they have different symbols at the
	 * parent. The part covered by one of the symbols is drawn by the connection without it.
	 */
	public void testSharedSectionsOfDifferentSymbols() throws IOException {
		for (boolean symbolLast : new boolean[] { false, true }) {
			DirectionTreeBuilder builder = tree -> {
				tree.add("R", null, 40, 20);
				tree.add("A", "R", 40, 20).getParent()
					.setSymbol(symbolLast ? ConnectorSymbol.NONE : ConnectorSymbol.DIAMOND);
				tree.add("B", "R", 40, 20).getParent()
					.setSymbol(symbolLast ? ConnectorSymbol.DIAMOND : ConnectorSymbol.NONE);
			};
			if (symbolLast) {
				assertDecorationSpace("shared-symbols", builder);
			}
			DirectionTree result = DirectionTree.create(builder, DiagramDirection.LTR, null);
			String svg = writeToFile(diagram(result._tree), "./target/TestTreeLayout-shared-symbols.svg");
			assertEquals(1, symbolCount(svg));
			assertNoSectionTwice("Different symbols", lineSegments(svg));
		}
	}

	/**
	 * The dashes of a branch continue the pattern of the section shared with other connections: they
	 * are counted from the parent.
	 */
	public void testSharedSectionsDashed() throws IOException {
		DirectionTree tree = DirectionTree.create(t -> {
			t._tree.setGapX(40);
			t.add("R", null, 40, 20);
			for (String child : new String[] { "A", "B", "C", "D" }) {
				t.add(child, "R", 40, 20).setDashes(Arrays.asList(7.0, 4.0));
			}
		}, DiagramDirection.LTR, null);
		String svg = writeToFile(diagram(tree._tree), "./target/TestTreeLayout-shared-dashes.svg");
		assertNoSectionTwice("Dashed", lineSegments(svg));

		double parentY = tree.position("R")[1] + 10;
		int lines = 0;
		Matcher paths = Pattern.compile("<path\\b[^>]*>").matcher(svg);
		while (paths.find()) {
			String path = paths.group();
			Matcher offset = Pattern.compile("stroke-dashoffset=\"([^\"]+)\"").matcher(path);
			if (!offset.find()) {
				continue;
			}
			double[] start = lineSegments(path).get(0);
			assertEquals("Offset of " + path, start[0] - 40 + Math.abs(start[1] - parentY),
				Double.parseDouble(offset.group(1)), 0.01);
			lines++;
		}
		assertEquals(4, lines);
	}

	/**
	 * A connection without a look of its own takes the one of the tree, also after the diagram was
	 * transmitted.
	 */
	public void testLookOfTree() throws IOException {
		DirectionTree tree = DirectionTree.create(t -> {
			t._tree.setStrokeStyle("red").setThickness(3);
			t.add("R", null);
			t.add("A", "R");
		}, DiagramDirection.LTR, null);
		StringW json = new StringW();
		diagram(tree._tree).writeTo(new DefaultScope(2, 0), new JsonWriter(json));
		Diagram copy = Diagram.readDiagram(new DefaultScope(2, 1), new JsonReader(new StringR(json.toString())));
		TreeConnection connection =
			((TreeLayout) ((Padding) copy.getRoot()).getContent()).getConnections().get(0);
		assertEquals("red", connection.strokeStyle());
		assertEquals(3.0, connection.actualThickness(), 0.0);
	}

	private static int symbolCount(String svg) {
		// Only the outline of a symbol is a closed path.
		return svg.split(" z\"", -1).length - 1;
	}

	/**
	 * Asserts that no two of the given segments run over each other.
	 */
	private static void assertNoSectionTwice(String message, List<double[]> segments) {
		for (int i = 0; i < segments.size(); i++) {
			double[] a = segments.get(i);
			for (double[] b : segments.subList(i + 1, segments.size())) {
				for (int main = 0; main < 2; main++) {
					int cross = 1 - main;
					boolean collinear = a[cross] == a[cross + 2] && b[cross] == b[cross + 2] && a[cross] == b[cross];
					double overlap = Math.min(Math.max(a[main], a[main + 2]), Math.max(b[main], b[main + 2]))
						- Math.max(Math.min(a[main], a[main + 2]), Math.min(b[main], b[main + 2]));
					assertFalse(message + ": " + Arrays.toString(a) + " and " + Arrays.toString(b),
						collinear && overlap > 0.01);
				}
			}
		}
	}

	/**
	 * The shared bus of a sub-grid starts and ends at the outermost lines into the children, also if
	 * they do not enter the children in the middle.
	 */
	public void testSubGridBusReachesOuterChildren() throws IOException {
		for (double position : new double[] { 0, 1 }) {
			// The lines leave the root in its middle, beside the first child.
			double primaryTop = Math.min(20, position * 40);

			DirectionTree rows = assertSubGridBus(true, position);
			TreeRenderInfo info = (TreeRenderInfo) rows._tree.getRenderInfo();
			TreeNode root = info.getRoots().get(0);
			assertEquals(primaryTop, info.getGridBusTop(root, 0), 0.01);
			assertEquals(rows.position("C")[1] + position * 40, info.getGridBusBottom(root, 0), 0.01);

			DirectionTree columns = assertSubGridBus(false, position);
			info = (TreeRenderInfo) columns._tree.getRenderInfo();
			root = info.getRoots().get(0);
			for (int column = 0; column < 2; column++) {
				assertEquals(column == 0 ? primaryTop : position * 40, info.getGridBusTop(root, column), 0.01);
				assertEquals(info.getGridInfo(root).getBridgeY(), info.getGridBusBottom(root, column), 0.01);
			}
		}
	}

	/** Root with three children in a sub-grid, entered at the given position. */
	private DirectionTree assertSubGridBus(boolean rowWise, double position) throws IOException {
		return assertDecorationSpace("grid-bus-" + (rowWise ? "rowwise-" : "columnwise-") + position, tree -> {
			tree._tree.setChildSplitThreshold(2).setRowWise(rowWise).setBridgeGapY(20);
			tree.add("R", null, 40, 40);
			for (String child : new String[] { "A", "B", "C" }) {
				tree.add(child, "R", 40, 40).getChild().setConnectPosition(position);
			}
		});
	}

	/**
	 * The bus of a sub-grid in a column further out ends at a line leaving its parent below all
	 * children. The following subtree is placed below the bus.
	 */
	public void testSubtreeBelowNestedGridBus() throws IOException {
		for (boolean decorated : new boolean[] { false, true }) {
			assertDecorationSpace("grid-rowwise-nested-bus" + (decorated ? "-decorated" : ""), tree -> {
				tree._tree.setChildSplitThreshold(2).setRowWise(true).setParentAlign(1).setSibblingGapY(10);
				tree.add("R", null, 60, 24);
				tree.add("A", "R", 40, 100).setColumnOffset(1);
				tree.add("B", "R", 40, 24);
				tree.add("C", "R", 40, 24);
				for (int i = 1; i <= 3; i++) {
					tree.add("A" + i, "A", 40, 10).getParent().setConnectPosition(1);
				}
				TreeConnection toB1 = tree.add("B1", "B", 200, 24);
				if (decorated) {
					toB1.addDecoration(tree.decoration(150, 40));
				}
			});
		}
	}

	/**
	 * The line from a node in a row-wise sub-grid to its own subtree passes below a high node in a
	 * sub-column further out, which stands in the row before.
	 */
	public void testSubGridLinePassesNodeBefore() throws IOException {
		DirectionTree result = assertDecorationSpace("line-grid-rowwise", tree -> {
			tree._tree.setChildSplitThreshold(2).setRowWise(true).setSibblingGapY(10);
			tree.add("R", null, 60, 24);
			tree.add("A", "R", 40, 20);
			tree.add("B", "R", 40, 200);
			tree.add("C", "R", 40, 20);
			tree.add("C1", "C", 40, 20);
		});
		assertPosition(result, "B", 180, 2);
		assertEquals("Line from C to C1", 2 + 200 + 10, result.position("C")[1] + 10, 0.01);
	}

	/**
	 * A node in a row-wise sub-grid whose line to its own subtree passes free space keeps its
	 * position.
	 */
	public void testSubGridLineInFreeSpace() throws IOException {
		DirectionTreeBuilder leafs = tree -> {
			tree._tree.setChildSplitThreshold(2).setRowWise(true).setSibblingGapY(10);
			tree.add("R", null, 60, 24);
			tree.add("A", "R", 40, 200);
			tree.add("B", "R", 40, 20);
			tree.add("C", "R", 40, 20);
		};
		double[] expected = assertDecorationSpace("line-grid-rowwise-leafs", leafs).position("C");
		DirectionTree result = assertDecorationSpace("line-grid-rowwise-free", tree -> {
			leafs.build(tree);
			tree.add("C1", "C", 40, 20);
		});
		assertPosition(result, "C", expected[0], expected[1]);
	}

	/**
	 * The bus of a sub-grid in a column further out lies beside the columns of the sub-grid of
	 * another node. It starts below the nodes there.
	 */
	public void testNestedGridBusPassesNodesBefore() throws IOException {
		assertDecorationSpace("line-grid-nested-bus", tree -> {
			tree._tree.setChildSplitThreshold(2).setRowWise(true).setSibblingGapY(10);
			tree.add("R", null, 60, 24);
			tree.add("A", "R", 40, 20);
			tree.add("B", "R", 40, 20);
			tree.add("C", "R", 40, 20).setColumnOffset(1);
			tree.add("A1", "A", 20, 20);
			tree.add("A2", "A", 100, 200);
			tree.add("A3", "A", 20, 20);
			for (int n = 1; n <= 3; n++) {
				tree.add("C" + n, "C", 40, 20);
			}
		});
	}

	/**
	 * The columns of two roots are not aligned. The lines of the first one do not run through a
	 * node of the second one, and the other way round.
	 */
	public void testLinesBesideForeignRoot() throws IOException {
		DirectionTree result = assertDecorationSpace("line-roots", tree -> {
			tree._tree.setCompact(true).setSibblingGapY(5).setSubtreeGapY(5);
			tree.add("R", null, 60, 20);
			tree.add("S", null, 45, 20);
			tree.add("A", "R", 40, 20);
			tree.add("B", "R", 40, 60);
			tree.add("C", "S", 10, 60);
		});
		// The line into B ends at its middle, C starts below it.
		assertPosition(result, "B", 100, 25);
		assertPosition(result, "C", 85, 55 + 5);

		assertDecorationSpace("line-roots-reverse", tree -> {
			tree._tree.setCompact(true).setSibblingGapY(5).setSubtreeGapY(5);
			tree.add("S", null, 45, 20);
			tree.add("R", null, 60, 20);
			tree.add("C", "S", 10, 60);
			tree.add("A", "R", 40, 20);
			tree.add("B", "R", 40, 60);
		});
	}

	/**
	 * The interior of a sub-grid is not aligned with the columns of a sibling's subtree. The lines
	 * of the sibling's subtree do not run through a node of the sub-grid.
	 */
	public void testLinesBesideForeignSubGrid() throws IOException {
		DirectionTree result = assertDecorationSpace("line-foreign-grid", tree -> {
			tree._tree.setCompact(true).setChildSplitThreshold(2).setRowWise(true)
				.setSibblingGapY(5).setSubtreeGapY(5);
			tree.add("R", null, 40, 20);
			tree.add("G", "R", 40, 20);
			tree.add("L", "R", 40, 20);
			tree.add("G1", "G", 25, 20);
			tree.add("G2", "G", 10, 200);
			tree.add("G3", "G", 25, 20);
			tree.add("L1", "L", 40, 20);
			tree.add("L1a", "L1", 40, 20);
		});
		assertEquals("Line into L1a", result.position("G2")[1] + 200 + 5, result.position("L1a")[1] + 10, 0.01);
	}

	/**
	 * Sizes with rounding errors: a node that ends where the next column starts does not count as
	 * lying below the node there.
	 */
	public void testCompactTouchingColumns() {
		for (int n = 1; n <= 100; n++) {
			double width = 0.1 * n;
			DirectionTree tree = DirectionTree.create(t -> {
				t._tree.setCompact(true).setGapX(4.4).setSibblingGapY(1).setSubtreeGapY(1);
				t.add("R", null, width, 2);
				t.add("A", "R", 4, 20);
				t.add("S", null, width + 4.4, 2);
			}, DiagramDirection.LTR, DiagramDirection.LTR);
			diagram(tree._tree).layout(new TestingRenderContext());
			assertEquals("Y of S with width " + width, tree.position("R")[1] + 2 + 1, tree.position("S")[1], 0.01);
		}
	}


	/**
	 * The bus of a sub-grid in a column further out passes the decorations of the subtrees before.
	 */
	public void testDecorationsBesideNestedGridBus() throws IOException {
		assertDecorationSpace("grid-rowwise-nested", tree -> {
			tree._tree.setChildSplitThreshold(2).setRowWise(true);
			tree.add("R", null, 60, 24);
			tree.add("A", "R", 40, 24);
			tree.add("B", "R", 40, 24).setColumnOffset(1);
			tree.add("C", "R", 40, 24);
			tree.add("A1", "A", 40, 24);
			for (int i = 1; i <= 2; i++) {
				tree.add("A1" + i, "A1", 40, 60).addDecoration(tree.decoration(40, 20));
			}
			for (int i = 1; i <= 3; i++) {
				tree.add("B" + i, "B", 40, 24);
			}
		});
	}

	public void testDecorationSpaceRoots() throws IOException {
		for (boolean compact : new boolean[] { false, true }) {
			assertDecorationSpace("roots" + (compact ? "-compact" : ""), tree -> {
				tree._tree.setCompact(compact);
				tree.add("R", null);
				tree.add("S", null);
				tree.add("A", "R").addDecoration(tree.decoration(30, 40));
				tree.add("B", "R");
				tree.add("C", "S").addDecoration(tree.decoration(20, 60)).addDecoration(tree.decoration(50, 20));
				tree.add("C1", "C").addDecoration(tree.decoration(60, 60));
				tree.add("D", "S");
			});
		}
	}

	public void testDecorationSpaceColumnOffset() throws IOException {
		for (boolean compact : new boolean[] { false, true }) {
			assertDecorationSpace("column-offset" + (compact ? "-compact" : ""), tree -> {
				tree._tree.setCompact(compact);
				tree.add("R", null);
				tree.add("A", "R").addDecoration(tree.decoration(30, 20));
				tree.add("A1", "A");
				tree.add("A1a", "A1");
				TreeConnection toB = tree.add("B", "R").setColumnOffset(1).addDecoration(tree.decoration(120, 60));
				toB.getChild().setSymbol(ConnectorSymbol.FILLED_ARROW);
				tree.add("B1", "B").addDecoration(tree.decoration(60, 50));
				tree.add("C", "R").addDecoration(tree.decoration(10, 30));
			});
		}
	}

	/**
	 * The middle of the line to {@code Z}, where its decoration is drawn, moves over {@code Y} when
	 * the subtree of {@code Q} widens the column of {@code Y}.
	 */
	public void testDecorationOnLineWidenedBySibling() throws IOException {
		assertDecorationSpace("widened", tree -> {
			tree._tree.setCompact(true).setSibblingGapY(5).setSubtreeGapY(5);
			tree.add("R", null, 60, 24);
			tree.add("P", "R", 40, 20);
			tree.add("X", "P", 50, 20);
			tree.add("Y", "X", 40, 20);
			tree.add("Z", "P", 40, 20).setColumnOffset(2).addDecoration(tree.decoration(10, 40));
			tree.add("Q", "R", 40, 20);
			tree.add("Q1", "Q", 50, 20);
			tree.add("Q1a", "Q1", 100, 20);
		});
	}

	/**
	 * A sub-grid keeps the distances between its nodes, when the subtree of a sibling further out
	 * widens the columns. A node that fits between two columns of the sub-grid only before that is
	 * placed below the node it would cover.
	 */
	public void testSubGridBesideWidenedColumns() throws IOException {
		DirectionTree narrow = assertWidenedSubGrid("narrow", false, true, 0);
		assertEquals("L1 lies between the columns of G1 and G2.", 120, narrow.position("L1")[1], 0.01);

		DirectionTree wide = assertWidenedSubGrid("wide", true, true, 0);
		assertPosition(wide, "G2", 300, 0);
		// Gap below the lower edge of G2 (200).
		assertPosition(wide, "L1", 340, 205);

		// The decoration of L1 is kept off G2 as well.
		DirectionTree decorated = assertWidenedSubGrid("decorated", true, true, 30);
		assertPosition(decorated, "L1", 340, 205 + 30 - 10);

		// The same without a column offset: M lies in the column of G1 and G3.
		DirectionTree narrowLinear = assertWidenedSubGrid("linear-narrow", false, false, 0);
		assertEquals("Below G3.", narrowLinear.position("G3")[1] + 25, narrowLinear.position("L1")[1], 0.01);
		assertTrue("Beside G2.", narrowLinear.position("L1")[1] < 200);
		DirectionTree wideLinear = assertWidenedSubGrid("linear-wide", true, false, 0);
		assertPosition(wideLinear, "G2", 300, 0);
		assertPosition(wideLinear, "L1", 340, 205);
	}

	/**
	 * Asserts the spacing of a tree with a subtree {@code L} beside the sub-grid of {@code G}.
	 *
	 * @param widened
	 *        Whether the subtree of {@code Q} widens the columns of the subtree of {@code P}.
	 * @param columnOffset
	 *        Whether {@code L1} is moved out of the column of {@code G1} by a column offset
	 *        instead of a node {@code M} between {@code L} and {@code L1}.
	 * @param decorationHeight
	 *        Height of the decoration of {@code L1}, 0 for none.
	 */
	private DirectionTree assertWidenedSubGrid(String name, boolean widened, boolean columnOffset,
			double decorationHeight) throws IOException {
		DirectionTree result = assertDecorationSpace("widened-grid-" + name, tree -> {
			tree._tree.setCompact(true).setChildSplitThreshold(2).setRowWise(true)
				.setSibblingGapY(5).setSubtreeGapY(5);
			tree.add("R", null, 40, 20);
			tree.add("P", "R", 40, 20);
			tree.add("G", "P", 40, 20);
			tree.add("G1", "G", 20, 20);
			tree.add("G2", "G", 60, 200);
			tree.add("G3", "G", 20, 20);
			tree.add("L", "P", 40, 20);
			TreeConnection toL1;
			if (columnOffset) {
				toL1 = tree.add("L1", "L", 10, 20).setColumnOffset(1);
			} else {
				tree.add("M", "L", 5, 20);
				toL1 = tree.add("L1", "M", 10, 20);
			}
			if (decorationHeight > 0) {
				toL1.addDecoration(tree.decoration(20, decorationHeight));
			}
			if (widened) {
				tree.add("Q", "R", 40, 20);
				tree.add("Q1", "Q", 40, 20);
				tree.add("Q2", "Q1", 60, 20);
			}
		});
		assertGaps(result._tree, 5, 5);
		return result;
	}

	/**
	 * The columns of two roots are not aligned. The decoration of the second one would lie below a
	 * node of the first one, although it does not rise above its own node.
	 */
	public void testDecorationBesideForeignRoot() throws IOException {
		DirectionTree tree = assertDecorationSpace("foreign-root", t -> {
			t._tree.setCompact(true).setSubtreeGapY(5);
			t.add("R", null, 50, 20);
			t.add("S", null, 80, 20);
			t.add("A", "R", 25, 200);
			t.add("B", "S", 40, 60).addDecoration(t.decoration(20, 20));
		});
		// Gap between the lower edge of A (200) and the decoration.
		assertPosition(tree, "B", 120, 200 + 5 + 20 - 30);
	}

	/**
	 * The interior of a sub-grid is not aligned with the columns of a sibling's subtree. The
	 * decoration would cover the bridge of the sub-grid, although it does not rise above its own
	 * node.
	 */
	public void testDecorationBesideForeignSubGrid() throws IOException {
		assertDecorationSpace("foreign-grid", tree -> {
			tree._tree.setCompact(true).setChildSplitThreshold(2).setBridgeGapY(20)
				.setSibblingGapY(5).setSubtreeGapY(5);
			tree.add("R", null, 60, 24);
			tree.add("A", "R", 40, 20);
			tree.add("A1", "A", 30, 100);
			tree.add("A2", "A", 30, 100);
			tree.add("A3", "A", 30, 20);
			tree.add("B", "R", 40, 20);
			tree.add("B1", "B", 40, 60).addDecoration(tree.decoration(80, 20));
		});
	}

	/**
	 * The stub is long enough for the decoration between the bus and the symbol, also if the anchor
	 * does not start at the edge of the node.
	 */
	public void testDecorationBetweenBusAndSymbol() throws IOException {
		// Symbol in front of the anchor at the edge of the node: 50 + 6.
		assertStubLength("symbol", 56, 0, ConnectorSymbol.FILLED_ARROW, 50);
		assertStubLength("no-symbol", 50, 0, ConnectorSymbol.NONE, 50);
		// The symbol is longer than the distance of the anchor to the edge of the node: 50 + 6 - 4.
		assertStubLength("symbol-longer", 52, 4, ConnectorSymbol.FILLED_ARROW, 50);
		// The symbol is shorter: 50 + 24 - 6.
		assertStubLength("symbol-shorter", 68, 24, ConnectorSymbol.FILLED_ARROW, 50);
		// The line is drawn into the open arrow, the middle of the line is further out: 50 + 2 * 6.
		assertStubLength("arrow", 62, 0, ConnectorSymbol.ARROW, 50);
		assertStubLength("arrow-longer", 58, 4, ConnectorSymbol.ARROW, 50);
		assertStubLength("arrow-shorter", 74, 24, ConnectorSymbol.ARROW, 50);
		for (ConnectorSymbol symbol : ConnectorSymbol.values()) {
			assertStubLength("each-" + symbol.protocolName(),
				symbol == ConnectorSymbol.NONE ? 50 : symbol == ConnectorSymbol.ARROW ? 62 : 56, 0, symbol, 50);
		}
		// The half column gap is sufficient.
		assertStubLength("sufficient-arrow", 20, 0, ConnectorSymbol.ARROW, 8);
		assertStubLength("sufficient", 20, 0, ConnectorSymbol.FILLED_ARROW, 14);
		assertStubLength("sufficient-anchor", 20, 10, ConnectorSymbol.FILLED_ARROW, 16);
	}

	/**
	 * Asserts the length of the stub into a node with the given logical distance of its anchor to
	 * the start edge, with a decoration of the given width.
	 */
	private void assertStubLength(String name, double expected, double anchorStart, ConnectorSymbol symbol,
			double decorationWidth) throws IOException {
		for (boolean compact : new boolean[] { false, true }) {
			for (ColumnAlign align : ColumnAlign.values()) {
				DirectionTree tree = assertDecorationSpace("stub-" + name, t -> {
					t._tree.setCompact(compact).setColumnAlign(align);
					t.add("R", null, 60, 24);
					t.addPadded("A", "R", new double[] { 40, 30 }, new double[] { anchorStart, 25, anchorStart, 0 })
						.addDecoration(t.decoration(decorationWidth, 30)).getChild().setSymbol(symbol);
				});
				assertEquals(60 + 20 + expected, tree.position("A")[0], 0.01);
			}
		}
	}

	/**
	 * Decorations that do not rise above their nodes and fit into the gap between the columns do
	 * not change the layout.
	 */
	public void testFittingDecorationsKeepLayout() throws IOException {
		assertFittingDecorations("linear", tree -> {
			// Default layout.
		});
		assertFittingDecorations("compact", tree -> tree._tree.setCompact(true));
		assertFittingDecorations("anchor", tree -> tree._tree.setColumnAlign(ColumnAlign.ANCHOR));
		assertFittingDecorations("grid-columnwise",
			tree -> tree._tree.setCompact(true).setChildSplitThreshold(2).setBridgeGapY(20));
	}

	private void assertFittingDecorations(String name, DirectionTreeBuilder settings) throws IOException {
		String[] nodes = { "R", "A", "B", "C", "A1", "A2", "B1", "B1a", "C1", "S", "S1", "S2" };
		String[] parents = { null, "R", "R", "R", "A", "A", "B", "B1", "C", null, "S", "S" };
		DirectionTreeBuilder plain = tree -> {
			settings.build(tree);
			for (int n = 0; n < nodes.length; n++) {
				tree.add(nodes[n], parents[n], 40 + 10 * (n % 3), 40);
			}
		};
		DirectionTreeBuilder decorated = tree -> {
			plain.build(tree);
			for (TreeConnection connection : tree._tree.getConnections()) {
				connection.addDecoration(tree.decoration(14, 8)).addDecoration(tree.decoration(10, 12));
				connection.getChild().setSymbol(ConnectorSymbol.FILLED_ARROW);
			}
		};
		DirectionTree expected = DirectionTree.create(plain, DiagramDirection.LTR, null);
		writeToFile(diagram(expected._tree), "./target/TestTreeLayout-fitting-" + name + "-plain.svg");
		DirectionTree actual = assertDecorationSpace("fitting-" + name, decorated);
		for (String node : nodes) {
			double[] position = expected.position(node);
			assertPosition(actual, node, position[0], position[1]);
		}
		assertEquals(expected._tree.getWidth(), actual._tree.getWidth(), 0.0);
		assertEquals(expected._tree.getHeight(), actual._tree.getHeight(), 0.0);
	}

	/**
	 * The subtree of the second root rises above its root, beside the first root. All nodes and
	 * decorations lie within the area of the tree.
	 */
	public void testCompactRootWithRisingSubtree() throws IOException {
		for (boolean decorated : new boolean[] { false, true }) {
			DirectionTree tree = assertDecorationSpace("rising-root" + (decorated ? "-decorated" : ""), t -> {
				t._tree.setCompact(true).setParentAlign(0.5);
				t.add("R", null, 60, 24);
				t.add("S", null, 60, 24);
				for (int i = 1; i <= 5; i++) {
					TreeConnection connection = t.add("S" + i, "S", 60, 24);
					if (decorated && i == 1) {
						connection.addDecoration(t.decoration(15, 30));
					}
				}
			});
			double overhang = decorated ? 18 : 0;
			assertPosition(tree, "R", 0, 0);
			assertPosition(tree, "S1", 100, overhang);
			assertPosition(tree, "S", 0, overhang + 88);
			assertEquals(overhang + 200, tree._tree.getHeight(), 0.01);
		}
	}

	/**
	 * Tree with a decoration at the first child, a high stack at the second one and decorations at
	 * grandchildren.
	 */
	private static void buildDecoratedTree(DirectionTree tree) {
		tree.add("R", null);
		tree.add("A", "R").addDecoration(tree.decoration(30, 30));
		TreeConnection toB = tree.add("B", "R");
		toB.addDecoration(tree.decoration(50, 40)).addDecoration(tree.decoration(20, 30));
		toB.getChild().setSymbol(ConnectorSymbol.FILLED_ARROW);
		tree.add("C", "R").addDecoration(tree.decoration(40, 20));
		tree.add("D", "R");
		tree.add("E", "R").addDecoration(tree.decoration(25, 50));
		tree.add("A1", "A");
		tree.add("A2", "A").addDecoration(tree.decoration(60, 60));
		tree.add("A2a", "A2").addDecoration(tree.decoration(10, 80));
		tree.add("C1", "C").addDecoration(tree.decoration(70, 45));
		tree.add("D1", "D");
	}

	private static void assertPosition(DirectionTree tree, String label, double x, double y) {
		double[] position = tree.position(label);
		assertEquals("X of " + label, x, position[0], 0.01);
		assertEquals("Y of " + label, y, position[1], 0.01);
	}

	/**
	 * Asserts for the tree created by the given builder in each direction in addition to
	 * {@link #assertDirections(String, DirectionTreeBuilder)} on the drawn nodes, lines and
	 * decorations:
	 *
	 * <ul>
	 * <li>All nodes and decorations lie within the area of the tree.</li>
	 * <li>No decoration covers a node, a line or another decoration.</li>
	 * <li>Each decoration lies between the bus and the symbol at the child.</li>
	 * </ul>
	 *
	 * <p>
	 * Decorations must be created in the order of the connections.
	 * </p>
	 *
	 * @return The tree drawn from left to right.
	 */
	private DirectionTree assertDecorationSpace(String name, DirectionTreeBuilder builder) throws IOException {
		assertDirections("space-" + name, builder);

		DirectionTree result = null;
		for (DiagramDirection direction : DiagramDirection.values()) {
			String context = name + " " + direction.protocolName() + ": ";
			DirectionTree tree = DirectionTree.create(builder, direction, direction);
			String svg =
				writeToFile(diagram(tree._tree), "./target/TestTreeLayout-space-" + name + "-"
					+ direction.protocolName() + ".svg");
			if (direction == DiagramDirection.LTR) {
				result = tree;
			}

			List<double[]> positions = translations(svg);
			List<Box> items = tree.drawnItems();
			assertEquals(items.size(), positions.size());
			List<double[]> bounds = new ArrayList<>();
			for (int n = 0; n < items.size(); n++) {
				double[] position = positions.get(n);
				Box item = items.get(n);
				double[] box = { position[0], position[1], position[0] + item.getWidth(),
					position[1] + item.getHeight() };
				bounds.add(box);
				assertTrue(context + "Item " + n + " " + Arrays.toString(box) + " exceeds the area "
					+ tree._tree.getWidth() + " x " + tree._tree.getHeight() + ".",
					box[0] >= -0.01 && box[1] >= -0.01 && box[2] <= tree._tree.getWidth() + 0.01
						&& box[3] <= tree._tree.getHeight() + 0.01);
			}

			int decoration = tree._boxes.size();
			// Connector symbols are drawn with relative line commands and are no connection lines.
			List<double[]> segments = lineSegments(svg.replaceAll("d=\"[^\"]*l[^\"]*\"", ""));
			double[] dir = physicalDirection(direction);
			int main = dir[0] != 0 ? 0 : 1;
			for (TreeConnection connection : tree._tree.getConnections()) {
				TreeConnector child = connection.getChild();
				double bar = connection.getBarPosition();
				double lineEnd = (main == 0 ? child.getX() : child.getY())
					- dir[main] * expectedExtent(child.getSymbol());
				for (EdgeDecoration unused : connection.getDecorations()) {
					double[] box = bounds.get(decoration);
					double[] inner = { box[0] + 0.01, box[1] + 0.01, box[2] - 0.01, box[3] - 0.01 };
					String message = context + "Decoration " + Arrays.toString(box) + " of "
						+ tree.label(child.getAnchor());
					assertTrue(message + " exceeds the space between bus and symbol from " + bar + " to " + lineEnd + ".",
						inner[main] >= Math.min(bar, lineEnd) && inner[main + 2] <= Math.max(bar, lineEnd));
					for (int n = 0; n < items.size(); n++) {
						double[] other = bounds.get(n);
						assertFalse(message + " overlaps item " + n + " " + Arrays.toString(other) + ".",
							n != decoration && inner[0] < other[2] && other[0] < inner[2] && inner[1] < other[3]
								&& other[1] < inner[3]);
					}
					for (double[] segment : segments) {
						assertFalse(message + " covers the line " + Arrays.toString(segment) + ".",
							crosses(segment, inner));
					}
					decoration++;
				}
			}
			assertEquals(items.size(), decoration);
		}
		return result;
	}

	/**
	 * Root with six children in a sub-grid, some of them with an anchor of their own and with
	 * children.
	 */
	private static void buildDirectionGrid(DirectionTree tree) {
		tree.add("Root", null);
		for (int i = 1; i <= 6; i++) {
			if (i % 2 == 0) {
				tree.addPadded("G" + i, "Root");
			} else {
				tree.add("G" + i, "Root");
			}
		}
		tree.add("G1a", "G1");
		tree.addPadded("G1b", "G1");
		tree.add("G2a", "G2");
		tree.addPadded("G4a", "G4");
	}

	/**
	 * Builds the same logical tree into a {@link DirectionTree}.
	 */
	private interface DirectionTreeBuilder {
		void build(DirectionTree tree);
	}

	/**
	 * Asserts for the tree created by the given builder:
	 *
	 * <ul>
	 * <li>(a) In each direction, the position of each node and decoration is the position of the
	 * layout from left to right of the same logical tree, mapped to the direction.</li>
	 * <li>(b) No two nodes overlap, no line crosses a node except at the node's anchor.</li>
	 * <li>(c) Each connection starts and ends on the anchor edge that points to the child or
	 * parent, respectively, and the lines drawn connect both ends.</li>
	 * <li>(d) Without a direction and with {@link DiagramDirection#LTR} the drawing is the same.</li>
	 * </ul>
	 *
	 * <p>
	 * The expected positions are computed by a mapping of the test, independent of the layout's
	 * implementation: the nodes of the tree in a direction are created from their logical sizes
	 * (along and across the direction) by swapping width and height for {@link DiagramDirection#TOPDOWN}
	 * and {@link DiagramDirection#BOTTOMUP} and mirroring the anchor along the direction for
	 * {@link DiagramDirection#RTL} and {@link DiagramDirection#BOTTOMUP}.
	 * </p>
	 */
	private void assertDirections(String name, DirectionTreeBuilder builder) throws IOException {
		DirectionTree reference = DirectionTree.create(builder, DiagramDirection.LTR, null);
		String referenceSvg =
			writeToFile(diagram(reference._tree), "./target/TestTreeLayout-direction-" + name + "-unset.svg");

		// (d)
		DirectionTree ltr = DirectionTree.create(builder, DiagramDirection.LTR, DiagramDirection.LTR);
		assertEquals("Layout with direction ltr differs from the layout without direction.", referenceSvg,
			writeToFile(diagram(ltr._tree), "./target/TestTreeLayout-direction-" + name + "-ltr.svg"));

		double width = reference._tree.getWidth();
		double height = reference._tree.getHeight();
		List<double[]> referencePositions = translations(referenceSvg);
		List<Box> referenceItems = reference.drawnItems();
		assertEquals(referenceItems.size(), referencePositions.size());

		for (DiagramDirection direction : DiagramDirection.values()) {
			String context = name + " " + direction.protocolName() + ": ";
			DirectionTree tree = DirectionTree.create(builder, direction, direction);
			String svg = writeToFile(diagram(tree._tree),
				"./target/TestTreeLayout-direction-" + name + "-" + direction.protocolName() + ".svg");
			boolean transposed = direction == DiagramDirection.TOPDOWN || direction == DiagramDirection.BOTTOMUP;

			// (a) Size of the layout and positions of nodes and decorations.
			assertEquals(context + "width", transposed ? height : width, tree._tree.getWidth(), 0.01);
			assertEquals(context + "height", transposed ? width : height, tree._tree.getHeight(), 0.01);
			List<double[]> positions = translations(svg);
			assertEquals(context + "number of drawn items", referencePositions.size(), positions.size());
			for (int n = 0; n < positions.size(); n++) {
				double[] logical = referencePositions.get(n);
				double logicalWidth = referenceItems.get(n).getWidth();
				double[] expected = mapPosition(direction, logical[0], logical[1], logicalWidth, width);
				assertEquals(context + "X of item " + n, expected[0], positions.get(n)[0], 0.01);
				assertEquals(context + "Y of item " + n, expected[1], positions.get(n)[1], 0.01);
			}

			// (b) No overlapping nodes, no line through a node.
			List<String> labels = new ArrayList<>(tree._boxes.keySet());
			// Connector symbols are drawn with relative line commands and are no connection lines.
			List<double[]> segments = lineSegments(svg.replaceAll("d=\"[^\"]*l[^\"]*\"", ""));
			for (int i = 0; i < labels.size(); i++) {
				double[] bounds = tree.bounds(labels.get(i), positions.get(i));
				for (int j = i + 1; j < labels.size(); j++) {
					double[] other = tree.bounds(labels.get(j), positions.get(j));
					boolean overlaps = bounds[0] < other[2] && other[0] < bounds[2]
						&& bounds[1] < other[3] && other[1] < bounds[3];
					assertFalse(context + "Nodes " + labels.get(i) + " and " + labels.get(j) + " overlap.", overlaps);
				}
				double[] anchor = tree.anchorBounds(labels.get(i), positions.get(i));
				for (double[] segment : segments) {
					if (!crosses(segment, bounds)) {
						continue;
					}
					boolean atAnchor = !crosses(segment, anchor)
						&& (endsAt(segment, anchor, 0) || endsAt(segment, anchor, SYMBOL_LENGTH));
					assertTrue(context + "Segment " + Arrays.toString(segment) + " crosses node " + labels.get(i)
						+ " " + Arrays.toString(bounds) + ".", atAnchor);
				}
			}

			// (c) Connections start and end on the anchor edges pointing to each other.
			double[] dir = physicalDirection(direction);
			for (TreeConnection connection : tree._tree.getConnections()) {
				TreeConnector child = connection.getChild();
				TreeConnector parent = connection.getParent();
				double[] childAnchor = tree.anchorBounds(tree.label(child.getAnchor()),
					positions.get(labels.indexOf(tree.label(child.getAnchor()))));
				double[] parentAnchor = tree.anchorBounds(tree.label(parent.getAnchor()),
					positions.get(labels.indexOf(tree.label(parent.getAnchor()))));
				double[] childPoint = edgePoint(childAnchor, dir, -1, child.getConnectPosition());
				double[] parentPoint = edgePoint(parentAnchor, dir, 1, parent.getConnectPosition());

				String connectionName = context + tree.label(parent.getAnchor()) + " -> " + tree.label(child.getAnchor());
				assertEquals(connectionName + " child X", childPoint[0], child.getX(), 0.01);
				assertEquals(connectionName + " child Y", childPoint[1], child.getY(), 0.01);
				assertEquals(connectionName + " parent X", parentPoint[0], parent.getX(), 0.01);
				assertEquals(connectionName + " parent Y", parentPoint[1], parent.getY(), 0.01);

				double childInset = expectedInset(child.getSymbol());
				double parentInset = expectedInset(parent.getSymbol());
				assertLineEnd(connectionName + " child line end", segments, dir,
					childPoint[0] - dir[0] * childInset, childPoint[1] - dir[1] * childInset);
				assertLineEnd(connectionName + " parent line end", segments, dir,
					parentPoint[0] + dir[0] * parentInset, parentPoint[1] + dir[1] * parentInset);
				assertConnected(connectionName, segments,
					new double[] { parentPoint[0] + dir[0] * parentInset, parentPoint[1] + dir[1] * parentInset },
					new double[] { childPoint[0] - dir[0] * childInset, childPoint[1] - dir[1] * childInset });
			}
		}
	}

	/**
	 * The length by which the line ends before the given symbol, for the default thickness 1.
	 */
	private static double expectedInset(ConnectorSymbol symbol) {
		return symbol == ConnectorSymbol.ARROW ? 0 : expectedExtent(symbol);
	}

	/**
	 * The length of the given symbol along the connection, for the default thickness 1.
	 */
	private static double expectedExtent(ConnectorSymbol symbol) {
		switch (symbol) {
			case NONE:
				return 0;
			case ARROW:
			case CLOSED_ARROW:
			case FILLED_ARROW:
				return 12 * 0.5;
			case DIAMOND:
			case FILLED_DIAMOND:
				return 2 * 6 * 0.5;
		}
		throw new IllegalArgumentException(String.valueOf(symbol));
	}

	/**
	 * Physical position of a box at the logical position {@code (x, y)} with the logical width
	 * {@code w} in a layout of the logical width {@code layoutWidth}.
	 */
	private static double[] mapPosition(DiagramDirection direction, double x, double y, double w,
			double layoutWidth) {
		switch (direction) {
			case LTR:
				return new double[] { x, y };
			case RTL:
				return new double[] { layoutWidth - x - w, y };
			case TOPDOWN:
				return new double[] { y, x };
			case BOTTOMUP:
				return new double[] { y, layoutWidth - x - w };
		}
		throw new IllegalArgumentException(String.valueOf(direction));
	}

	/**
	 * The physical unit vector from a parent towards its children.
	 */
	private static double[] physicalDirection(DiagramDirection direction) {
		switch (direction) {
			case LTR:
				return new double[] { 1, 0 };
			case RTL:
				return new double[] { -1, 0 };
			case TOPDOWN:
				return new double[] { 0, 1 };
			case BOTTOMUP:
				return new double[] { 0, -1 };
		}
		throw new IllegalArgumentException(String.valueOf(direction));
	}

	/**
	 * The point on the edge of the anchor {@code [left, top, right, bottom]} that points in
	 * direction {@code side * dir}, at the relative position {@code position} along the edge.
	 */
	private static double[] edgePoint(double[] anchor, double[] dir, int side, double position) {
		double sx = side * dir[0];
		double sy = side * dir[1];
		if (sx != 0) {
			return new double[] { sx > 0 ? anchor[2] : anchor[0], anchor[1] + position * (anchor[3] - anchor[1]) };
		}
		return new double[] { anchor[0] + position * (anchor[2] - anchor[0]), sy > 0 ? anchor[3] : anchor[1] };
	}

	/**
	 * Asserts that the two points are connected by the given line segments.
	 */
	private static void assertConnected(String message, List<double[]> segments, double[] from, double[] to) {
		List<double[]> reached = new ArrayList<>();
		reached.add(new double[] { from[0], from[1], from[0], from[1] });
		List<double[]> open = new ArrayList<>(segments);
		for (int n = 0; n < reached.size(); n++) {
			double[] current = reached.get(n);
			for (double[] segment : segments) {
				if (open.contains(segment) && meets(current, segment)) {
					open.remove(segment);
					reached.add(segment);
				}
			}
		}
		double[] target = { to[0], to[1], to[0], to[1] };
		for (double[] segment : reached) {
			if (meets(segment, target)) {
				return;
			}
		}
		fail(message + ": No line from " + Arrays.toString(from) + " to " + Arrays.toString(to) + ".");
	}

	/** Whether two horizontal or vertical line segments have a common point. */
	private static boolean meets(double[] s1, double[] s2) {
		double tolerance = 0.01;
		return Math.min(s1[0], s1[2]) <= Math.max(s2[0], s2[2]) + tolerance
			&& Math.min(s2[0], s2[2]) <= Math.max(s1[0], s1[2]) + tolerance
			&& Math.min(s1[1], s1[3]) <= Math.max(s2[1], s2[3]) + tolerance
			&& Math.min(s2[1], s2[3]) <= Math.max(s1[1], s1[3]) + tolerance;
	}

	/**
	 * Asserts that a line segment parallel to {@code dir} ends at {@code (x, y)}.
	 */
	private static void assertLineEnd(String message, List<double[]> segments, double[] dir, double x, double y) {
		for (double[] segment : segments) {
			boolean parallel = dir[0] != 0 ? segment[1] == segment[3] : segment[0] == segment[2];
			if (!parallel || segment[0] == segment[2] && segment[1] == segment[3]) {
				continue;
			}
			if (near(segment[0], segment[1], x, y) || near(segment[2], segment[3], x, y)) {
				return;
			}
		}
		fail(message + ": no line ends at (" + x + ", " + y + ").");
	}

	private static boolean near(double x1, double y1, double x2, double y2) {
		return Math.abs(x1 - x2) < 0.01 && Math.abs(y1 - y2) < 0.01;
	}

	/**
	 * Whether the segment ends at the given distance around the anchor.
	 *
	 * @param distance
	 *        0 for a line touching the anchor, the length of the symbol between line and anchor
	 *        otherwise.
	 */
	private static boolean endsAt(double[] segment, double[] anchor, double distance) {
		double[] box = { anchor[0] - distance, anchor[1] - distance, anchor[2] + distance, anchor[3] + distance };
		return onBoundary(segment[0], segment[1], box) || onBoundary(segment[2], segment[3], box);
	}

	/**
	 * Whether the point lies on the boundary of the box {@code [left, top, right, bottom]}.
	 */
	private static boolean onBoundary(double x, double y, double[] box) {
		boolean inX = x >= box[0] - 0.01 && x <= box[2] + 0.01;
		boolean inY = y >= box[1] - 0.01 && y <= box[3] + 0.01;
		return inX && inY && (Math.abs(x - box[0]) < 0.01 || Math.abs(x - box[2]) < 0.01
			|| Math.abs(y - box[1]) < 0.01 || Math.abs(y - box[3]) < 0.01);
	}

	/**
	 * The translations of all groups of the SVG markup in document order, without the outer
	 * padding of {@link #diagram(TreeLayout)}: the nodes in the order of the tree layout, then the
	 * decorations in the order of the connections.
	 */
	private static List<double[]> translations(String svg) {
		List<double[]> result = new ArrayList<>();
		Matcher matcher = Pattern.compile("translate\\(([-0-9.E]+),([-0-9.E]+)\\)").matcher(svg);
		boolean first = true;
		while (matcher.find()) {
			if (first) {
				first = false;
				continue;
			}
			result.add(new double[] { Double.parseDouble(matcher.group(1)), Double.parseDouble(matcher.group(2)) });
		}
		return result;
	}

	/**
	 * A tree layout in a direction, built from nodes and decorations given by their logical sizes.
	 */
	private static final class DirectionTree {

		/** Logical node sizes {@code [width, height]}, used in turn. */
		private static final double[][] SIZES = { { 60, 24 }, { 36, 30 }, { 48, 18 }, { 80, 40 }, { 40, 26 } };

		/** Logical paddings {@code [start, top, end, bottom]} around an anchor, used in turn. */
		private static final double[][] PADDINGS =
			{ { 4, 20, 30, 2 }, { 24, 6, 3, 14 }, { 0, 0, 40, 10 }, { 12, 30, 0, 0 } };

		final DiagramDirection _physical;

		final TreeLayout _tree = TreeLayout.create();

		final Map<String, Box> _boxes = new LinkedHashMap<>();

		final Map<String, Box> _anchors = new HashMap<>();

		final List<Box> _decorations = new ArrayList<>();

		private int _count;

		private DirectionTree(DiagramDirection physical) {
			_physical = physical;
		}

		/**
		 * Builds the tree with nodes for the given physical direction and sets the layout's
		 * direction.
		 */
		static DirectionTree create(DirectionTreeBuilder builder, DiagramDirection physical,
				DiagramDirection direction) {
			DirectionTree result = new DirectionTree(physical);
			if (direction != null) {
				result._tree.setDirection(direction);
			}
			builder.build(result);
			return result;
		}

		boolean transposed() {
			return _physical == DiagramDirection.TOPDOWN || _physical == DiagramDirection.BOTTOMUP;
		}

		boolean mirrored() {
			return _physical == DiagramDirection.RTL || _physical == DiagramDirection.BOTTOMUP;
		}

		/** Adds a node that is its own anchor. */
		TreeConnection add(String label, String parent) {
			double[] size = SIZES[_count++ % SIZES.length];
			return add(label, parent, size[0], size[1]);
		}

		/** Adds a node of the given logical size that is its own anchor. */
		TreeConnection add(String label, String parent, double width, double height) {
			Box box = empty(width, height);
			return enter(label, box, box, parent);
		}

		/** Adds a node whose anchor covers only a part of it. */
		TreeConnection addPadded(String label, String parent) {
			int index = _count++;
			return addPadded(label, parent, SIZES[index % SIZES.length], PADDINGS[index % PADDINGS.length]);
		}

		/**
		 * Adds a node with an anchor of the given logical size {@code [width, height]} and the
		 * logical padding {@code [start, top, end, bottom]} around it.
		 */
		TreeConnection addPadded(String label, String parent, double[] size, double[] padding) {
			double start = padding[0];
			double top = padding[1];
			double end = padding[2];
			double bottom = padding[3];
			Box anchor = empty(size[0], size[1]);
			Padding box = Padding.create();
			if (transposed()) {
				box.setLeft(top).setRight(bottom);
				box.setTop(mirrored() ? end : start).setBottom(mirrored() ? start : end);
			} else {
				box.setTop(top).setBottom(bottom);
				box.setLeft(mirrored() ? end : start).setRight(mirrored() ? start : end);
			}
			box.setContent(anchor);
			return enter(label, box, anchor, parent);
		}

		/** A decoration of the given logical size. */
		EdgeDecoration decoration(double width, double height) {
			Box content = empty(width, height);
			_decorations.add(content);
			return EdgeDecoration.create().setContent(content);
		}

		private Box empty(double width, double height) {
			return transposed() ? Empty.create().setMinWidth(height).setMinHeight(width)
				: Empty.create().setMinWidth(width).setMinHeight(height);
		}

		private TreeConnection enter(String label, Box box, Box anchor, String parent) {
			_tree.addNode(box);
			_boxes.put(label, box);
			_anchors.put(label, anchor);
			if (parent == null) {
				return null;
			}
			TreeConnection connection = TreeConnection.create()
				.setParent(TreeConnector.create().setAnchor(_anchors.get(parent)).setConnectPosition(0.5))
				.setChild(TreeConnector.create().setAnchor(anchor).setConnectPosition(0.5));
			_tree.addConnection(connection);
			return connection;
		}

		/**
		 * The logical position {@code [x, y]} of a node after the layout.
		 */
		double[] position(String label) {
			Box box = _boxes.get(label);
			for (TreeNode node : ((TreeRenderInfo) _tree.getRenderInfo()).getNodes()) {
				if (node.getBox() == box) {
					return new double[] { node.getX(), node.getY() };
				}
			}
			throw new IllegalArgumentException("No such node: " + label);
		}

		/** The nodes and decorations in drawing order. */
		List<Box> drawnItems() {
			List<Box> result = new ArrayList<>(_boxes.values());
			result.addAll(_decorations);
			return result;
		}

		String label(Box anchor) {
			for (Map.Entry<String, Box> entry : _anchors.entrySet()) {
				if (entry.getValue() == anchor) {
					return entry.getKey();
				}
			}
			throw new IllegalArgumentException("No such anchor: " + anchor);
		}

		/** Bounds {@code [left, top, right, bottom]} of the node drawn at the given position. */
		double[] bounds(String label, double[] position) {
			Box box = _boxes.get(label);
			return new double[] { position[0], position[1], position[0] + box.getWidth(),
				position[1] + box.getHeight() };
		}

		/** Bounds {@code [left, top, right, bottom]} of the anchor of the node drawn at the given position. */
		double[] anchorBounds(String label, double[] position) {
			Box anchor = _anchors.get(label);
			double left = position[0] + anchor.getX();
			double top = position[1] + anchor.getY();
			return new double[] { left, top, left + anchor.getWidth(), top + anchor.getHeight() };
		}
	}
}
