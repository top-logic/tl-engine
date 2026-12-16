/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.demo.react;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.demo.react.view.DemoTreeLookHandler;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.react.flow.data.ClickTarget;
import com.top_logic.react.flow.data.ConnectorSymbol;
import com.top_logic.react.flow.data.Diagram;
import com.top_logic.react.flow.data.MouseButton;
import com.top_logic.react.flow.data.TreeConnection;
import com.top_logic.react.flow.data.TreeLayout;
import com.top_logic.react.flow.data.Widget;
import com.top_logic.react.flow.operations.WidgetTraversal;
import com.top_logic.react.flow.server.control.FlowDiagramControl;
import com.top_logic.react.flow.server.ui.FlowDiagramElement;
import com.top_logic.util.model.ModelService;

/**
 * Builds the diagrams of the demo view showing the directions of a tree, and uses the buttons
 * changing the look of the displayed tree, see {@link DemoTreeLookHandler}.
 */
public class TestFlowTreeDirectionView extends TestCase {

	private static final String VIEW = "demo/flow-tree-direction-demo.view.xml";

	/**
	 * Tests that each diagram of the view is built and contains a tree.
	 */
	public void testDiagrams() throws Exception {
		List<Diagram> diagrams = diagrams();
		assertEquals(5, diagrams.size());
		for (Diagram diagram : diagrams) {
			assertEquals(1, find(diagram, TreeLayout.class).size());
		}
	}

	/**
	 * Tests that each button of the last diagram switches one aspect of the look of its tree, and
	 * back again.
	 */
	public void testChangeLook() throws Exception {
		List<Diagram> diagrams = diagrams();
		Diagram diagram = diagrams.get(diagrams.size() - 1);
		TreeLayout tree = find(diagram, TreeLayout.class).get(0);
		TreeConnection connection = tree.getConnections().get(0);

		Set<List<Object>> looks = new HashSet<>();
		List<Object> initial = look(tree, connection);
		looks.add(initial);

		List<ClickTarget> buttons = find(diagram, ClickTarget.class);
		assertEquals(4, buttons.size());
		for (ClickTarget button : buttons) {
			click(button);
			assertTrue("Each button changes another aspect.", looks.add(look(tree, connection)));
			click(button);
			assertEquals("A second click restores the look.", initial, look(tree, connection));
		}
		assertEquals(ConnectorSymbol.FILLED_ARROW, connection.getChild().getSymbol());
	}

	private static void click(ClickTarget button) {
		button.getClickHandler().onClick(button, Set.of(MouseButton.LEFT));
	}

	private static List<Object> look(TreeLayout tree, TreeConnection connection) {
		return List.of(tree.getStrokeStyle(), tree.getThickness(), connection.hasStrokeStyle(),
			connection.getChild().getSymbol());
	}

	private static <W extends Widget> List<W> find(Diagram diagram, Class<W> type) {
		List<W> result = new ArrayList<>();
		WidgetTraversal.visitAll(diagram, widget -> {
			if (type.isInstance(widget)) {
				result.add(type.cast(widget));
			}
		});
		return result;
	}

	/** The diagrams of the view, in the order of their tiles. */
	private static List<Diagram> diagrams() throws Exception {
		return ThreadContext.inSystemContext(TestFlowTreeDirectionView.class, () -> {
			List<FlowDiagramElement.Config> configs = new ArrayList<>();
			collect(ViewLoader.loadConfig(ViewLoader.fullPath(VIEW)), configs);

			List<Diagram> result = new ArrayList<>();
			for (FlowDiagramElement.Config config : configs) {
				DefaultInstantiationContext context = new DefaultInstantiationContext(TestFlowTreeDirectionView.class);
				FlowDiagramElement element = (FlowDiagramElement) context.getInstance(config);
				context.checkErrors();
				FlowDiagramControl control = (FlowDiagramControl) element.createControl(new DefaultViewContext(
					new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"))));
				result.add(control.getModel());
			}
			return result;
		});
	}

	private static void collect(ConfigurationItem item, List<FlowDiagramElement.Config> result) {
		if (item instanceof FlowDiagramElement.Config diagram) {
			result.add(diagram);
			return;
		}
		for (PropertyDescriptor property : item.descriptor().getProperties()) {
			if (property.isDerived() || property.hasContainerAnnotation()) {
				continue;
			}
			Object value = item.value(property);
			if (value instanceof ConfigurationItem child) {
				collect(child, result);
			} else if (value instanceof Collection<?> entries) {
				for (Object entry : entries) {
					if (entry instanceof ConfigurationItem child) {
						collect(child, result);
					}
				}
			}
		}
	}

	/**
	 * The suite of tests.
	 *
	 * @implNote The scripts are compiled and evaluated against the application model.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestFlowTreeDirectionView.class,
			ServiceTestSetup.createStarterFactoryForModules(TypeIndex.Module.INSTANCE, ThemeFactory.Module.INSTANCE,
				ResourcesModule.Module.INSTANCE, SearchBuilder.Module.INSTANCE, ModelService.Module.INSTANCE));
	}
}
