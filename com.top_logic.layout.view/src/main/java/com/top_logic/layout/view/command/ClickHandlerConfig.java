/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.command;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodHandles.Lookup;
import java.util.ArrayList;
import java.util.List;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.NamedConfigMandatory;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TreeProperty;
import com.top_logic.basic.config.annotation.defaults.StringDefault;
import com.top_logic.layout.form.values.edit.AllInAppImplementations;
import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.layout.view.channel.WithParameters;

/**
 * Configuration for a named click handler that executes a {@link ViewCommand}.
 *
 * <p>
 * The script building a display connects its parts with a handler by the {@link #getName() name} of
 * the handler, e.g. the data sets of a chart. A click on such a part runs the
 * {@link #getAction() command} with the object of the part, and with the further values the script
 * attaches to it for the {@link #getParameters() parameters}.
 * </p>
 *
 * @see DeclaredClickHandler
 */
public interface ClickHandlerConfig extends NamedConfigMandatory, WithParameters, ActionScopeDefinition {

	/** Access to the default methods of this interface for the configuration proxy. */
	Lookup LOOKUP = MethodHandles.lookup();

	/** Configuration name for {@link #getAction()}. */
	String ACTION = "action";

	/** Configuration name for {@link #getAs()}. */
	String AS = "as";

	/** Name of the clicked element's object when no other name is given. */
	String DEFAULT_AS = "element";

	/**
	 * The name the script building the display refers to the handler by.
	 */
	@Override
	String getName();

	/**
	 * The command to execute when the click occurs.
	 *
	 * <p>
	 * Its main argument is the object of the clicked element, named by {@link #getAs() as}. The
	 * {@link #getParameters() parameters} are further arguments.
	 * </p>
	 */
	@Mandatory
	@Name(ACTION)
	@Options(fun = AllInAppImplementations.class)
	@TreeProperty
	PolymorphicConfiguration<? extends ViewCommand> getAction();

	/**
	 * The name of the argument holding the object of the clicked element.
	 */
	@Name(AS)
	@StringDefault(DEFAULT_AS)
	String getAs();

	/**
	 * The scope a click supplies to the {@link #getAction() command}: the object of the clicked
	 * element under its {@link #getAs() name}, which is the default argument, and the
	 * {@link #getParameters() parameters}.
	 */
	static ActionScope triggerScope(ClickHandlerConfig config) {
		return ActionScope.of(triggerNames(config), config.getAs());
	}

	/**
	 * The names of the values a click supplies: the object of the clicked element and the
	 * {@link #getParameters() parameters}, a name given twice being contained twice.
	 */
	static List<String> triggerNames(ClickHandlerConfig config) {
		List<String> names = new ArrayList<>();
		names.add(config.getAs());
		names.addAll(config.getParameters());
		return names;
	}

	/**
	 * The {@link #getAction() command} runs in the {@link #triggerScope(ClickHandlerConfig) scope of
	 * the click}.
	 */
	@Override
	default ActionScope actionScope(ConfigurationItem part, ActionScope outer) {
		if (part != null && part == getAction()) {
			return triggerScope(this);
		}
		return outer;
	}
}
