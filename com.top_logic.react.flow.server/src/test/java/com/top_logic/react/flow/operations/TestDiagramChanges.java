/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.react.flow.operations;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

import junit.framework.TestCase;

import com.top_logic.basic.xml.TagWriter;
import com.top_logic.react.flow.data.Border;
import com.top_logic.react.flow.data.Box;
import com.top_logic.react.flow.data.ClickTarget;
import com.top_logic.react.flow.data.ConnectorSymbol;
import com.top_logic.react.flow.data.Diagram;
import com.top_logic.react.flow.data.EdgeDecoration;
import com.top_logic.react.flow.data.Empty;
import com.top_logic.react.flow.data.GraphEdge;
import com.top_logic.react.flow.data.GraphLayout;
import com.top_logic.react.flow.data.SelectableBox;
import com.top_logic.react.flow.data.Text;
import com.top_logic.react.flow.data.TreeConnection;
import com.top_logic.react.flow.data.TreeConnector;
import com.top_logic.react.flow.data.TreeLayout;
import com.top_logic.react.flow.data.Widget;
import com.top_logic.react.flow.server.svg.SvgTagWriter;
import com.top_logic.react.flow.svg.SvgWriterAdapter;

import de.haumacher.msgbuf.graph.DefaultScope;
import de.haumacher.msgbuf.io.StringR;
import de.haumacher.msgbuf.io.StringW;
import de.haumacher.msgbuf.json.JsonReader;
import de.haumacher.msgbuf.json.JsonWriter;
import de.haumacher.msgbuf.observer.Observable;

import test.com.top_logic.react.flow.server.layout.TestingRenderContext;

/**
 * Test case for {@link DiagramChanges}.
 *
 * <p>
 * Changes a diagram, transmits the change as patch to a displayed copy of the diagram and checks
 * what has to be done there to show it.
 * </p>
 */
public class TestDiagramChanges extends TestCase {

	/** A displayed copy of a diagram, as the client holds it. */
	private static class Display extends DefaultScope {

		Diagram _diagram;

		boolean _needsLayout;

		final List<Object> _changed = new ArrayList<>();

		Display(String json) throws IOException {
			super(2, 1);
			_diagram = Diagram.readDiagram(this, new JsonReader(new StringR(json)));
			layoutAndDraw();
			reset();
		}

		void layoutAndDraw() throws IOException {
			_diagram.layout(new TestingRenderContext());
			drawAll(_diagram);
		}

		private void reset() {
			dropChanges();
			_needsLayout = false;
			_changed.clear();
		}

		void update(String patch) throws IOException {
			reset();
			applyChanges(new JsonReader(new StringR(patch)));
		}

		@Override
		public void afterChanged(Observable obj, String property) {
			super.afterChanged(obj, property);
			if (_changed != null) {
				_changed.add(obj);
				_needsLayout |= DiagramChanges.needsLayout(obj, property);
			}
		}
	}

	private static String drawAll(Diagram diagram) throws IOException {
		TagWriter out = new TagWriter();
		int[] nextId = { 1 };
		diagram.draw(new SvgWriterAdapter(new SvgTagWriter(out)) {
			@Override
			public void attachModel(Object model) {
				((Widget) model).setClientId("c" + nextId[0]++);
			}
		});
		return out.toString();
	}

	private Diagram _diagram;

	private DefaultScope _scope;

	private Display _display;

	private void display(Box root) throws IOException {
		_diagram = Diagram.create().setRoot(root);
		_scope = new DefaultScope(2, 0);
		StringW out = new StringW();
		_diagram.writeTo(_scope, new JsonWriter(out));
		_display = new Display(out.toString());
	}

	/** Asserts the given change, and returns the parts of the displayed diagram it changed. */
	private List<Object> assertChange(String message, boolean needsLayout, Runnable change) throws IOException {
		_scope.dropChanges();
		change.run();
		assertTrue(message, _scope.hasChanges());
		StringW patch = new StringW();
		_scope.createPatch(new JsonWriter(patch));
		_display.update(patch.toString());

		assertFalse(message, _display._changed.isEmpty());
		assertEquals(message, needsLayout, _display._needsLayout);
		List<Object> changed = new ArrayList<>(_display._changed);

		if (needsLayout) {
			_display.layoutAndDraw();
		}
		_diagram.layout(new TestingRenderContext());
		assertEquals(message, drawAll(_diagram), drawAll(_display._diagram));
		return changed;
	}

	/**
	 * Changes of a tree.
	 */
	public void testTree() throws IOException {
		Box root = Empty.create().setMinWidth(40).setMinHeight(20);
		TreeLayout tree = TreeLayout.create().setGapX(20).addNode(root);
		for (int n = 0; n < 3; n++) {
			Box child = Empty.create().setMinWidth(40).setMinHeight(20);
			tree.addNode(child);
			tree.addConnection(TreeConnection.create()
				.setParent(TreeConnector.create().setAnchor(root))
				.setChild(TreeConnector.create().setAnchor(child))
				.addDecoration(EdgeDecoration.create()
					.setContent(Empty.create().setMinWidth(30).setMinHeight(10))));
		}
		display(tree);
		TreeConnection connection = tree.getConnections().get(1);
		TreeConnection displayed = ((TreeLayout) _display._diagram.getRoot()).getConnections().get(1);

		assertEquals(Arrays.asList(displayed),
			assertChange("Line color of a connection", false, () -> connection.setStrokeStyle("red")));
		assertEquals(3, displayed.drawnTogether().size());
		assertChange("Dashes of a connection", false, () -> connection.setDashes(Arrays.asList(3.0, 2.0)));
		assertChange("Drop target", false, () -> connection.setDropTarget(true));

		// The space for the label depends on the length of the symbol.
		double width = _display._diagram.getRoot().getWidth();
		assertChange("Symbol", true, () -> connection.getChild().setSymbol(ConnectorSymbol.FILLED_ARROW));
		assertTrue(_display._diagram.getRoot().getWidth() > width);
		width = _display._diagram.getRoot().getWidth();
		assertChange("Thickness of the tree", true, () -> tree.setThickness(4));
		assertTrue(_display._diagram.getRoot().getWidth() > width);

		assertChange("Thickness of a connection", true, () -> connection.setThickness(2.0));
		assertChange("Color of the tree", true, () -> tree.setStrokeStyle("blue"));
		assertChange("Connection position", true, () -> connection.getParent().setConnectPosition(1));
	}

	/**
	 * A connection without a look of its own takes the one of the tree, also in the displayed copy.
	 */
	public void testLookOfTree() throws IOException {
		Box root = Empty.create().setMinWidth(40).setMinHeight(20);
		Box child = Empty.create().setMinWidth(40).setMinHeight(20);
		display(TreeLayout.create().setStrokeStyle("red").setThickness(3).addNode(root).addNode(child)
			.addConnection(TreeConnection.create()
				.setParent(TreeConnector.create().setAnchor(root))
				.setChild(TreeConnector.create().setAnchor(child))));
		TreeConnection displayed = ((TreeLayout) _display._diagram.getRoot()).getConnections().get(0);
		assertEquals("red", displayed.strokeStyle());
		assertEquals(3.0, displayed.actualThickness(), 0.0);
	}

	/**
	 * Changes of a graph edge and of parts without an element of their own.
	 */
	public void testGraph() throws IOException {
		Text text = Text.create().setValue("A");
		Border border = Border.create().setContent(text);
		SelectableBox source = SelectableBox.create().setContent(border);
		Box target = Empty.create().setMinWidth(40).setMinHeight(20);
		GraphEdge edge = GraphEdge.create().setSource(source).setTarget(target);
		GraphLayout graph = GraphLayout.create().setLayerGap(50).setNodeGap(20).addNode(source).addNode(target)
			.addEdge(edge);
		display(graph);

		assertChange("Edge color", false, () -> edge.setStrokeStyle("red"));
		assertChange("Selection", false, () -> source.setSelected(true));
		assertChange("Border color", false, () -> border.setStrokeStyle("red"));
		assertChange("Edge symbol", true, () -> edge.setTargetSymbol(ConnectorSymbol.FILLED_ARROW));
		assertChange("Edge thickness", true, () -> edge.setThickness(3));
		assertChange("Text", true, () -> text.setValue("A longer text"));
		assertChange("Text color", true, () -> text.setFillStyle("red"));
	}

	/**
	 * Whether a click target is active is drawn with the target alone, unless the drawing around it
	 * decides by it whether the pointer passes through.
	 */
	public void testClickTarget() throws IOException {
		ClickTarget node = ClickTarget.create().setContent(Empty.create().setMinWidth(40).setMinHeight(20));
		Box target = Empty.create().setMinWidth(40).setMinHeight(20);
		ClickTarget label = ClickTarget.create().setContent(Empty.create().setMinWidth(30).setMinHeight(10));
		display(GraphLayout.create().setLayerGap(50).setNodeGap(20).addNode(node).addNode(target)
			.addEdge(GraphEdge.create().setSource(node).setTarget(target)
				.addDecoration(EdgeDecoration.create().setLinePosition(0.5).setContent(label))));

		assertChange("Node", false, () -> node.setActive(false));
		assertChange("Label of an edge", true, () -> label.setActive(false));
		assertChange("Label of an edge", true, () -> label.setActive(true));
	}

	/**
	 * The view state of the diagram does not cause a layout, a replaced content does.
	 */
	public void testDiagram() throws IOException {
		SelectableBox box = SelectableBox.create().setContent(Empty.create().setMinWidth(40).setMinHeight(20));
		display(box);

		Consumer<Runnable> viewState = change -> {
			_scope.dropChanges();
			change.run();
			try {
				StringW patch = new StringW();
				_scope.createPatch(new JsonWriter(patch));
				_display.update(patch.toString());
			} catch (IOException ex) {
				throw new AssertionError(ex);
			}
			assertFalse(_display._changed.isEmpty());
			assertFalse(_display._needsLayout);
		};
		viewState.accept(() -> _diagram.setViewBoxX(10));
		viewState.accept(() -> _diagram.setSelection(Arrays.asList(box)));
		viewState.accept(() -> _diagram.setMultiSelect(true));

		assertChange("Content", true, () -> _diagram.setRoot(Text.create().setValue("B")));
	}

}
