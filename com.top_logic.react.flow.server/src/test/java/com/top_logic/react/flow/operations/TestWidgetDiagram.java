/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.react.flow.operations;

import java.util.List;

import junit.framework.TestCase;

import com.top_logic.react.flow.data.Diagram;
import com.top_logic.react.flow.data.EdgeDecoration;
import com.top_logic.react.flow.data.GraphEdge;
import com.top_logic.react.flow.data.GraphLayout;
import com.top_logic.react.flow.data.LOD;
import com.top_logic.react.flow.data.LODVariant;
import com.top_logic.react.flow.data.Padding;
import com.top_logic.react.flow.data.Text;
import com.top_logic.react.flow.data.TreeConnection;
import com.top_logic.react.flow.data.TreeConnector;
import com.top_logic.react.flow.data.TreeLayout;
import com.top_logic.react.flow.data.Widget;

/**
 * Tests that every element of a diagram finds the {@link Diagram} it is part of, see
 * {@link WidgetOperations#getDiagram()}.
 */
public class TestWidgetDiagram extends TestCase {

	/** A box in the label of a connection of a tree. */
	public void testTreeLabel() {
		Text label = Text.create();
		EdgeDecoration decoration = EdgeDecoration.create().setContent(Padding.create().setContent(label));
		Text node = Text.create();
		TreeConnector parent = TreeConnector.create().setAnchor(node);
		TreeConnection connection = TreeConnection.create().setParent(parent).setDecorations(List.of(decoration));
		TreeLayout tree = TreeLayout.create().setNodes(List.of(node)).setConnections(List.of(connection));
		assertNull("Not part of a diagram.", label.getDiagram());

		assertInDiagram(Diagram.create().setRoot(tree), label, decoration, connection, parent, node);
	}

	/** A box in the label of an edge of a graph. */
	public void testGraphLabel() {
		Text label = Text.create();
		EdgeDecoration decoration = EdgeDecoration.create().setContent(label);
		GraphEdge edge = GraphEdge.create().setDecorations(List.of(decoration));
		GraphLayout graph = GraphLayout.create().setEdges(List.of(edge));

		assertInDiagram(Diagram.create().setRoot(Padding.create().setContent(graph)), label, decoration, edge, graph);
	}

	/** A box in a variant for one level of detail. */
	public void testVariant() {
		Text content = Text.create();
		LODVariant variant = LODVariant.create().setContent(content);

		assertInDiagram(Diagram.create().setRoot(LOD.create().setVariants(List.of(variant))), content, variant);
	}

	private static void assertInDiagram(Diagram diagram, Widget... elements) {
		for (Widget element : elements) {
			assertSame(element.getClass().getSimpleName(), diagram, element.getDiagram());
		}
	}

}
