/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.command;

import java.util.Collection;
import java.util.List;
import java.util.Map;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.container.ConfigPart;

/**
 * The {@link ActionScope} at a position of a configuration tree, computed from the
 * {@link ActionScopeDefinition}s above it.
 *
 * <p>
 * This is the scope the runtime instantiates a configuration in, for a configuration that is not
 * being instantiated - e.g. one edited in the script editor.
 * </p>
 */
public class ActionScopes {

	private ActionScopes() {
		// Static utilities only.
	}

	/**
	 * The scope the given configuration is instantiated in.
	 *
	 * @param item
	 *        A configuration within a configuration tree, e.g. an action.
	 * @return The scope defined by the {@link ActionScopeDefinition}s on the way from the root of
	 *         the tree to the given configuration, {@link ActionScope#NONE} for a configuration that
	 *         is not contained in one.
	 */
	public static ActionScope scopeAt(ConfigurationItem item) {
		if (!(item instanceof ConfigPart part)) {
			return ActionScope.NONE;
		}
		ConfigurationItem container = part.container();
		if (container == null) {
			return ActionScope.NONE;
		}
		ActionScope outer = scopeAt(container);
		if (container instanceof ActionScopeDefinition definition) {
			return definition.actionScope(item, outer);
		}
		return outer;
	}

	/**
	 * The scope the value of the given property of the given configuration is instantiated in.
	 *
	 * <p>
	 * A configuration that is an {@link ActionScopeDefinition} defines the scope of its own parts,
	 * e.g. a command the scope of the functions computing its label: they see the arguments of the
	 * command.
	 * </p>
	 *
	 * @param holder
	 *        A configuration within a configuration tree.
	 * @param property
	 *        A property of the given configuration holding a configuration, or a list of them.
	 * @return The scope the given configuration {@link ActionScopeDefinition#actionScope(ConfigurationItem,
	 *         ActionScope) defines} for the value of the property, the {@link #scopeAt(ConfigurationItem)
	 *         scope of the configuration} itself for a configuration defining none and for a
	 *         property without value.
	 */
	public static ActionScope scopeOf(ConfigurationItem holder, PropertyDescriptor property) {
		ActionScope outer = scopeAt(holder);
		if (holder instanceof ActionScopeDefinition definition) {
			Object value = holder.value(property);
			if (value instanceof Map<?, ?> entries) {
				value = entries.values();
			}
			if (value instanceof Collection<?> entries && !entries.isEmpty()) {
				value = entries.iterator().next();
			}
			if (value instanceof ConfigurationItem part) {
				return definition.actionScope(part, outer);
			}
		}
		return outer;
	}

	/**
	 * Whether the given part is one of the given configurations, by identity.
	 */
	public static boolean contains(List<? extends ConfigurationItem> configs, ConfigurationItem part) {
		for (ConfigurationItem config : configs) {
			if (config == part) {
				return true;
			}
		}
		return false;
	}
}
