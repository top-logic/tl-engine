/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.command;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodHandles.Lookup;
import java.util.List;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.annotation.Abstract;
import com.top_logic.layout.view.channel.InputRef;
import com.top_logic.layout.view.channel.NamedInputs;

/**
 * {@link ExecutabilityConfig} whose rules decide over the values of input channels.
 *
 * <p>
 * Used by operations that are not commands, such as dragging and dropping, whose rules decide for
 * an element as a whole. The rules see the values of the {@link #getInputs() inputs} under their
 * names, like the rules of a command see its inputs. Further rule properties of an extending
 * configuration - rules deciding for a single item - declare the value they decide over with
 * {@link com.top_logic.layout.view.channel.Supplies}, and see the inputs beside it.
 * </p>
 *
 * @implNote The arguments of the rules are {@link #arguments(InputExecutabilityConfig)}, the scope of
 *           a rule property declaring a supplied value is
 *           {@link ViewExecutabilityRules#scope(ConfigurationItem, String)}.
 */
@Abstract
public interface InputExecutabilityConfig extends ExecutabilityConfig, NamedInputs, ActionScopeDefinition {

	/** Access to the default methods of this interface for the configuration proxy. */
	Lookup LOOKUP = MethodHandles.lookup();

	/**
	 * The channels whose current values the {@link #getExecutability() executability} rules decide
	 * over, in declaration order.
	 *
	 * <p>
	 * A script rule sees each value as a variable named after its channel, or by the name given with
	 * {@value com.top_logic.layout.view.channel.CommaSeparatedInputRefs#AS}:
	 * <code>inputs="selection as ticket, editMode"</code>. The first input is the value a rule
	 * deciding over a single value decides over. The rules are followed live: they decide anew when
	 * any of the inputs changes. Two inputs of the same name are a configuration error. Without
	 * inputs, the rules decide over nothing, a script rule sees the variable
	 * {@value CommandArguments#DEFAULT_ARGUMENT} without value.
	 * </p>
	 */
	@Override
	List<InputRef> getInputs();

	/**
	 * The {@link #getExecutability() executability} rules decide over the
	 * {@link #arguments(InputExecutabilityConfig) arguments} of the inputs, the rules of a property
	 * declaring a supplied value over that value beside the inputs.
	 */
	@Override
	default ActionScope actionScope(ConfigurationItem part, ActionScope outer) {
		if (ActionScopes.contains(getExecutability(), part)) {
			return arguments(this).scope();
		}
		ActionScope supplied = ViewExecutabilityRules.suppliedScope(this, part);
		if (supplied != null) {
			return supplied;
		}
		return outer;
	}

	/**
	 * The arguments the {@link #getExecutability() executability} rules of the given configuration
	 * decide over: the values of its {@link #getInputs() inputs}, as a command without a trigger
	 * would see them.
	 */
	static CommandArguments arguments(InputExecutabilityConfig config) {
		return new CommandArguments(config.getInputs(), null);
	}

	/**
	 * The arguments the rules in the given property of the given configuration decide over, which
	 * decide for a single item the element supplies: the values of the {@link #getInputs() inputs}
	 * and the item, as a command run by a trigger supplying the item would see them, and the
	 * {@link com.top_logic.layout.view.channel.WithParameters#getParameters() parameters} of a
	 * configuration declaring some.
	 *
	 * @param property
	 *        The name of a rule property declaring the supplied item, see
	 *        {@link ViewExecutabilityRules#scope(ConfigurationItem, String)}.
	 */
	static CommandArguments itemArguments(InputExecutabilityConfig config, String property) {
		return new CommandArguments(config.getInputs(), ViewExecutabilityRules.scope(config, property).defaultName(),
			ViewExecutabilityRules.parameters(config));
	}

}
