/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.designer;

import java.util.ArrayList;
import java.util.List;

import com.top_logic.basic.Logger;
import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.PropertyKind;
import com.top_logic.basic.config.annotation.TreeProperty;
import com.top_logic.layout.configedit.ConfigChildren;
import com.top_logic.layout.configedit.ConfigEditorControl;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.ViewRef;

/**
 * Builds a {@link DesignTreeNode} tree from a root view's
 * {@link com.top_logic.layout.view.UIElement.Config} hierarchy.
 *
 * <p>
 * The children of a configuration node come from its child sources:
 * </p>
 * <ul>
 * <li>Every {@link TreeProperty}-annotated LIST and ITEM property. Its elements are the child nodes,
 * and the property is the {@link DesignTreeNode#getChildContainer() child container} the structural
 * edit commands work on. This allows configuration authors to explicitly control which structural
 * properties appear as tree nodes vs. editable form fields.</li>
 * <li>A {@link TreeProperty} ITEM property holding a configuration that is not polymorphic and whose
 * only property is a {@link TreeProperty} itself - a mere container of a list, such as the columns of a
 * table - stands for that inner property: its elements are the child nodes, and the inner property
 * is the child container. The container itself gets no node, it would only repeat the label of the
 * property holding it. An unset container - judged by the declared type of the property - is
 * created with the first element added to it.</li>
 * <li>Every set plain property of type {@link ViewRef}. The view file it names is shown as a
 * {@link ViewLinkDesignTreeNode} leaf, through which the designer opens that file: the property
 * itself stays a field of the node's form, and no child container is bound to it.</li>
 * </ul>
 *
 * <p>
 * If a config has exactly one child source, its children are inlined directly into the parent node
 * (no virtual group node). Multiple child sources each get their own {@link VirtualDesignTreeNode}
 * labelled with the property.
 * </p>
 *
 * <p>
 * A tree shows the content of a single view - a file, or a view stored on a model object, see
 * {@link DesignSource}: a referenced view is never expanded into the tree of the view referring to
 * it. A referenced file that cannot be loaded becomes an
 * {@link ErrorDesignTreeNode} instead of a link, so that the problem is visible and a broken view
 * does not prevent the designer from opening.
 * </p>
 *
 * @see DesignSession
 */
public class DesignTreeBuilder {

	/**
	 * Builds the design tree starting from the given root view path.
	 *
	 * @param rootViewPath
	 *        Full path to the root view file (e.g. {@code /WEB-INF/views/app.view.xml}).
	 * @return The root {@link DesignTreeNode}.
	 */
	public DesignTreeNode build(String rootViewPath) throws ConfigurationException {
		return build(new FileDesignSource(rootViewPath));
	}

	/**
	 * Builds the design tree of the view the given source {@link DesignSource#load() loads}.
	 *
	 * @param source
	 *        Where the view is stored.
	 * @return The root {@link DesignTreeNode}.
	 */
	public DesignTreeNode build(DesignSource source) throws ConfigurationException {
		return build(source.load(), source);
	}

	/**
	 * Builds the design tree for an already loaded configuration.
	 *
	 * @param rootConfig
	 *        The configuration forming the root of the tree.
	 * @param source
	 *        Where the view the configuration is part of is stored.
	 * @return The root {@link DesignTreeNode}.
	 */
	public DesignTreeNode build(ConfigurationItem rootConfig, DesignSource source) throws ConfigurationException {
		return buildNode(rootConfig, source);
	}

	private DesignTreeNode buildNode(ConfigurationItem config, DesignSource source) throws ConfigurationException {
		DesignTreeNode node = new ConfigDesignTreeNode(config, source);

		List<PropertyDescriptor> sources = new ArrayList<>();
		for (PropertyDescriptor property : config.descriptor().getProperties()) {
			if (isTreeProperty(property) || isViewReference(config, property)) {
				sources.add(property);
			}
		}

		boolean inline = sources.size() == 1;

		for (PropertyDescriptor property : sources) {
			DesignTreeNode target = inline ? node : createGroupNode(node, property, source);

			if (isViewReference(config, property)) {
				addReferencedView(target, (ViewRef) config.value(property), source);
			} else if (containedProperty(config, property) != null) {
				addContainedElements(target, config, property, containedProperty(config, property), source);
			} else {
				addElements(target, config, property, source);
			}
		}

		return node;
	}

	/**
	 * Adds the elements of the given tree property as children of the given target node.
	 */
	private void addElements(DesignTreeNode target, ConfigurationItem config, PropertyDescriptor property,
			DesignSource source) throws ConfigurationException {
		// Bind the target node to the property its children are stored in, so that the structural
		// edit commands can write through to the configuration. For an inlined property this is the
		// config node itself; otherwise it is the group node.
		target.setChildContainer(ConfigChildren.create(config, property));
		addChildren(target, config, property, source);
	}

	/**
	 * Adds the elements of the given inner property of the mere container the given ITEM property
	 * holds as children of the given target node, which edits that inner property. An unset
	 * container is created with the first element added, see
	 * {@link ConfigChildren#createNested(ConfigurationItem, PropertyDescriptor, String)}.
	 */
	private void addContainedElements(DesignTreeNode target, ConfigurationItem config, PropertyDescriptor property,
			PropertyDescriptor inner, DesignSource source) throws ConfigurationException {
		target.setChildContainer(ConfigChildren.createNested(config, property, inner.getPropertyName()));
		if (config.value(property) instanceof ConfigurationItem container) {
			addChildren(target, container, container.descriptor().getProperty(inner.getPropertyName()), source);
		}
	}

	/**
	 * Adds the elements of the given tree property as children of the given target node.
	 */
	private void addChildren(DesignTreeNode target, ConfigurationItem config, PropertyDescriptor property,
			DesignSource source) throws ConfigurationException {
		if (property.kind() == PropertyKind.LIST) {
			List<?> children = (List<?>) config.value(property);
			if (children != null) {
				for (Object childConfig : children) {
					addChild(target, (ConfigurationItem) childConfig, source);
				}
			}
		} else if (property.kind() == PropertyKind.ITEM) {
			Object childConfig = config.value(property);
			if (childConfig instanceof ConfigurationItem childItem) {
				addChild(target, childItem, source);
			}
		}
	}

	/**
	 * Adds the view the given reference names as child of the given target node: a
	 * {@link ViewLinkDesignTreeNode} if the view can be loaded, an {@link ErrorDesignTreeNode}
	 * otherwise.
	 */
	private void addReferencedView(DesignTreeNode target, ViewRef ref, DesignSource source) {
		String refFile = ref.fullPath();
		try {
			ViewLoader.getOrLoadConfig(refFile);
		} catch (Exception ex) {
			// A broken referenced view must not abort building the tree: show an error node instead
			// (keeping the referencing node), so the designer still opens.
			Logger.warn("Adding error node for invalid referenced view '" + refFile
				+ "' while building the design tree.", ex, DesignTreeBuilder.class);
			attach(target, new ErrorDesignTreeNode(source, ref.getPath(), ex.getMessage()));
			return;
		}
		attach(target, new ViewLinkDesignTreeNode(source, ref));
	}

	/**
	 * The single {@link TreeProperty} of the configuration the given ITEM tree property of the given
	 * configuration holds, if that is a mere container of it: not polymorphic, and with no property
	 * besides; {@code null} otherwise.
	 *
	 * <p>
	 * A set container is judged by its own type, an unset one by the declared type of the property.
	 * </p>
	 */
	private static PropertyDescriptor containedProperty(ConfigurationItem config, PropertyDescriptor property) {
		if (property.kind() != PropertyKind.ITEM) {
			return null;
		}
		ConfigurationDescriptor container = config.value(property) instanceof ConfigurationItem item
			? item.descriptor() : property.getValueDescriptor();
		if (container == null
			|| PolymorphicConfiguration.class.isAssignableFrom(container.getConfigurationInterface())) {
			return null;
		}
		PropertyDescriptor inner = null;
		for (PropertyDescriptor candidate : container.getProperties()) {
			if (ConfigurationItem.CONFIGURATION_INTERFACE_NAME.equals(candidate.getPropertyName())) {
				// The type of the configuration, which every configuration states.
				continue;
			}
			if (inner != null) {
				return null;
			}
			inner = candidate;
		}
		return inner != null && isTreeProperty(inner) ? inner : null;
	}

	private DesignTreeNode createGroupNode(DesignTreeNode parent, PropertyDescriptor property, DesignSource source) {
		DesignTreeNode group = new VirtualDesignTreeNode(property, source);
		attach(parent, group);
		return group;
	}

	/**
	 * Whether the given property is annotated with {@link TreeProperty} and should be traversed.
	 *
	 * @see ConfigEditorControl#isTreeProperty(PropertyDescriptor)
	 */
	private static boolean isTreeProperty(PropertyDescriptor property) {
		return ConfigEditorControl.isTreeProperty(property);
	}

	/**
	 * Whether the given property names a view file in the given configuration.
	 */
	private static boolean isViewReference(ConfigurationItem config, PropertyDescriptor property) {
		return property.kind() == PropertyKind.PLAIN && property.getType() == ViewRef.class
			&& config.value(property) != null;
	}

	private void addChild(DesignTreeNode parent, ConfigurationItem childConfig,
			DesignSource source) throws ConfigurationException {
		attach(parent, buildNode(childConfig, source));
	}

	/**
	 * Appends the given node to the children of the given parent.
	 */
	static void attach(DesignTreeNode parent, DesignTreeNode child) {
		child.setParent(parent);
		parent.getChildren().add(child);
	}
}
