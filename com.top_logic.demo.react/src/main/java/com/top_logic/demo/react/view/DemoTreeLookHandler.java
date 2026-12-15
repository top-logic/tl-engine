/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.demo.react.view;

import java.util.Set;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.ExternallyNamed;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.react.flow.callback.ClickHandler;
import com.top_logic.react.flow.data.ClickTarget;
import com.top_logic.react.flow.data.ConnectorSymbol;
import com.top_logic.react.flow.data.MouseButton;
import com.top_logic.react.flow.data.TreeConnection;
import com.top_logic.react.flow.data.TreeConnector;
import com.top_logic.react.flow.data.TreeLayout;
import com.top_logic.react.flow.operations.WidgetTraversal;
import com.top_logic.react.flow.server.ui.FlowDiagramElement;

/**
 * {@link ClickHandler} switching one aspect of the look of the trees in the clicked diagram between
 * two values.
 *
 * <p>
 * Shows that a handler may change the displayed diagram: the change reaches the browser without
 * rebuilding the diagram.
 * </p>
 */
public class DemoTreeLookHandler implements ClickHandler {

	/** Configuration options for {@link DemoTreeLookHandler}. */
	public interface Config extends FlowDiagramElement.Config.HandlerDefinition<DemoTreeLookHandler> {

		/** Configuration name for the value of {@link #getAspect()}. */
		String ASPECT = "aspect";

		/** What a click changes. */
		@Name(ASPECT)
		@Mandatory
		Aspect getAspect();
	}

	/** What a {@link DemoTreeLookHandler} changes. */
	public enum Aspect implements ExternallyNamed {

		/** The color of all connections. */
		TREE_COLOR("tree-color") {
			@Override
			void change(TreeLayout tree) {
				tree.setStrokeStyle(BLACK.equals(tree.getStrokeStyle()) ? RED : BLACK);
			}
		},

		/** The line width of all connections. */
		TREE_THICKNESS("tree-thickness") {
			@Override
			void change(TreeLayout tree) {
				tree.setThickness(tree.getThickness() == 1 ? 3 : 1);
			}
		},

		/** The color of the first connection. */
		CONNECTION_COLOR("connection-color") {
			@Override
			void change(TreeLayout tree) {
				TreeConnection connection = tree.getConnections().get(0);
				connection.setStrokeStyle(connection.hasStrokeStyle() ? null : BLUE);
			}
		},

		/** The symbol at the child of the first connection. */
		CONNECTION_SYMBOL("connection-symbol") {
			@Override
			void change(TreeLayout tree) {
				TreeConnector child = tree.getConnections().get(0).getChild();
				child.setSymbol(
					child.getSymbol() == ConnectorSymbol.NONE ? ConnectorSymbol.FILLED_ARROW : ConnectorSymbol.NONE);
			}
		};

		private static final String BLACK = "black";

		private static final String RED = "red";

		private static final String BLUE = "blue";

		private final String _externalName;

		Aspect(String externalName) {
			_externalName = externalName;
		}

		@Override
		public String getExternalName() {
			return _externalName;
		}

		/** Switches this aspect of the given tree to its other value. */
		abstract void change(TreeLayout tree);
	}

	private final Aspect _aspect;

	/**
	 * Creates a {@link DemoTreeLookHandler} from configuration.
	 */
	@CalledByReflection
	public DemoTreeLookHandler(InstantiationContext context, Config config) {
		_aspect = config.getAspect();
	}

	@Override
	public void onClick(ClickTarget target, Set<MouseButton> buttons) {
		WidgetTraversal.visitAll(target, widget -> {
			if (widget instanceof TreeLayout tree) {
				_aspect.change(tree);
			}
		});
	}

}
