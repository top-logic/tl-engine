/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.element;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.function.Function;

import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.layout.tree.model.AbstractMutableTLTreeModel;
import com.top_logic.layout.tree.model.DefaultTreeUINodeModel;
import com.top_logic.layout.tree.model.DefaultTreeUINodeModel.DefaultTreeUINode;
import com.top_logic.layout.tree.model.TreeBuilder;
import com.top_logic.layout.view.channel.ChannelInputs;
import com.top_logic.layout.view.channel.DeletedObjects;
import com.top_logic.layout.view.channel.InputFunction;
import com.top_logic.layout.view.channel.InputRef;
import com.top_logic.layout.view.channel.InputScript;
import com.top_logic.layout.view.channel.InputValues;
import com.top_logic.layout.view.channel.ItemFunction;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.model.NodeLocator;
import com.top_logic.layout.view.model.ObservableTreeModel;

/**
 * The functions of a {@link TreeStructureConfig} compiled once for an element, and what an element
 * displaying the tree builds from them for a session: the {@link DefaultTreeUINodeModel} holding
 * the tree, and the function telling what holds an object.
 *
 * <p>
 * Every element displaying a scripted tree - a tree, a table whose rows form a tree - computes its
 * tree with these functions, so it is the same tree whatever displays it, and it follows the model
 * through the same {@link ObservableTreeModel}.
 * </p>
 */
public final class TreeFunctions {

	private final TreeStructureConfig _config;

	/** The inputs of the element, which name the values the functions see. */
	private final List<InputRef> _inputs;

	private final InputFunction _rootExecutor;

	private final ItemFunction _childrenExecutor;

	/** The compiled {@link TreeStructureConfig#getParents()} function, {@code null} without one. */
	private final ItemFunction _parentsExecutor;

	/**
	 * Creates the functions of the given configuration, which see the element's inputs and the
	 * node, see {@link InputScript}.
	 *
	 * @param context
	 *        The context creating the configured functions.
	 * @param config
	 *        The configuration of the tree.
	 */
	public TreeFunctions(InstantiationContext context, TreeStructureConfig config) {
		_config = config;
		_inputs = InputScript.inputs(config, config.descriptor().getProperty(TreeStructureConfig.ROOT));
		_rootExecutor = context.getInstance(config.getRoot());
		_childrenExecutor = context.getInstance(config.getChildren());
		_parentsExecutor = context.getInstance(config.getParents());
	}

	/**
	 * The object the tree is built from for the given input values.
	 *
	 * <p>
	 * The functions of the tree compute view state: a function reading a value the user must not
	 * read yields no root, no children, no parent, see
	 * {@link InputScript#valueOrNone(InputFunction, InputValues)}.
	 * </p>
	 *
	 * @param inputValues
	 *        The values of the input channels, in declaration order.
	 */
	public Object root(Object[] inputValues) {
		// A denied read shows no tree, see InputScript.valueOrNone(...).
		return InputScript.valueOrNone(_rootExecutor, InputValues.of(InputRef.names(_inputs), inputValues));
	}

	/**
	 * A tree model built from the object the given channels name now, with its root not
	 * displayed.
	 *
	 * @param builder
	 *        The builder computing the children, see {@link #builder(List)}.
	 * @param inputChannels
	 *        The channels whose values the root function sees.
	 */
	public DefaultTreeUINodeModel treeModel(TreeBuilder<DefaultTreeUINode> builder, List<ViewChannel> inputChannels) {
		return new DefaultTreeUINodeModel(builder, _rootExecutor.compute(ChannelInputs.values(_inputs, inputChannels)));
	}

	/**
	 * The builder computing the children of a node with the children function.
	 *
	 * @param inputChannels
	 *        The channels whose values the function sees, besides the node's business object.
	 */
	public TreeBuilder<DefaultTreeUINode> builder(List<ViewChannel> inputChannels) {
		return builder(inputChannels, ChildList.DIRECT);
	}

	/**
	 * The builder computing the children of a node with the children function, as the given
	 * {@link ChildList} applies it.
	 *
	 * <p>
	 * A deleted object is no child, though the function yields it from a channel that has not
	 * announced its new value yet.
	 * </p>
	 *
	 * @param inputChannels
	 *        The channels whose values the function sees, besides the node's business object.
	 * @param childList
	 *        How the function is applied to a node.
	 */
	public TreeBuilder<DefaultTreeUINode> builder(List<ViewChannel> inputChannels, ChildList childList) {
		InputValues inputValues = ChannelInputs.values(_inputs, inputChannels);
		Function<Object, Collection<?>> function =
			businessObject -> toCollection(
				InputScript.valueOrNone(() -> _childrenExecutor.apply(inputValues, businessObject)));
		return new TreeBuilder<>() {

			@Override
			public DefaultTreeUINode createNode(AbstractMutableTLTreeModel<DefaultTreeUINode> model,
					DefaultTreeUINode parent, Object userObject) {
				return new DefaultTreeUINode(model, parent, userObject);
			}

			@Override
			public List<DefaultTreeUINode> createChildList(DefaultTreeUINode node) {
				Collection<?> children = childList.children(node, function);

				List<DefaultTreeUINode> childNodes = new ArrayList<>(children.size());
				for (Object childObj : children) {
					if (DeletedObjects.isDeleted(childObj)) {
						continue;
					}
					DefaultTreeUINode childNode = createNode(node.getModel(), node, childObj);
					if (childNode != null) {
						childNodes.add(childNode);
					}
				}
				return childNodes;
			}

			@Override
			public boolean isFinite() {
				return _config.getCanExpandAll();
			}
		};
	}

	/**
	 * How the {@link TreeStructureConfig#getChildren() children function} is applied to a node.
	 */
	@FunctionalInterface
	public interface ChildList {

		/**
		 * Applies the function to the business object of the node.
		 */
		ChildList DIRECT = (node, function) -> function.apply(node.getBusinessObject());

		/**
		 * The business objects of the children of the given node.
		 *
		 * @param node
		 *        The node whose children are computed.
		 * @param function
		 *        The children function, computing the child objects of the object it is given.
		 * @return The business objects of the child nodes, in their order.
		 */
		Collection<?> children(DefaultTreeUINode node, Function<Object, Collection<?>> function);

	}

	/**
	 * What holds a business object in the tree, {@code null} without a
	 * {@link TreeStructureConfig#getParents()} function.
	 *
	 * <p>
	 * The function yields a single object, or a {@link Collection} of all holders of an object
	 * displayed at several places, see {@link NodeLocator#byParents(Function)}.
	 * </p>
	 *
	 * @param inputChannels
	 *        The channels whose values the function sees, besides the object.
	 */
	public Function<Object, Object> parentFunction(List<ViewChannel> inputChannels) {
		if (_parentsExecutor == null) {
			return null;
		}
		InputValues inputValues = ChannelInputs.values(_inputs, inputChannels);
		return businessObject -> InputScript
			.valueOrNone(() -> _parentsExecutor.apply(inputValues, businessObject));
	}

	/**
	 * How the node of a business object is found in the tree.
	 *
	 * @param parentFunction
	 *        What holds an object in the tree, {@code null} where the tree does not say.
	 */
	public static NodeLocator nodeLocator(Function<Object, Object> parentFunction) {
		return parentFunction == null ? NodeLocator.SEARCHING : NodeLocator.byParents(parentFunction);
	}

	/**
	 * The business object a tree node stands for, the node itself when it is no
	 * {@link DefaultTreeUINode}.
	 */
	public static Object businessObject(Object node) {
		return node instanceof DefaultTreeUINode uiNode ? uiNode.getBusinessObject() : node;
	}

	private static Collection<?> toCollection(Object result) {
		if (result instanceof Collection<?>) {
			return (Collection<?>) result;
		}
		if (result == null) {
			return Collections.emptyList();
		}
		return Collections.singletonList(result);
	}

}
