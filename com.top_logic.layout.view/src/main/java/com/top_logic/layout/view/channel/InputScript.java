/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.channel;

import com.top_logic.model.search.script.ImplicitVariables;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.container.ConfigPart;
import com.top_logic.model.search.expr.ReadDenied;

/**
 * The names a function of an element or channel sees when it is implemented by a TL-Script: the
 * {@link Inputs inputs} of its configuration and the values the element {@link Supplies supplies}.
 *
 * <p>
 * The variables of such a script are, in this order:
 * </p>
 *
 * <ol>
 * <li>the {@link Inputs#getInputs() inputs} (or the {@link SingleInput#getInput() single input}) of
 * the configuration holding the property, each named after its channel or by its
 * {@value CommaSeparatedInputRefs#AS} name. A configuration without inputs of its own, a part of an
 * element, sees the inputs of the element containing it, see {@link #inputs(ConfigurationItem,
 * PropertyDescriptor)} and {@link InputsOf},</li>
 * <li>the values the element supplies on each evaluation, as declared by the {@link Supplies}
 * annotations of the property.</li>
 * </ol>
 *
 * <p>
 * The script uses the variables as <code>$name</code> without declaring them; a script declaring a
 * parameter is a configuration error, see {@link ImplicitVariables}. So is an input named like a
 * supplied value, or two supplied values of the same name: the script could not tell them apart.
 * The input is then renamed with {@value CommaSeparatedInputRefs#AS}, the supplied value with the
 * property {@link Supplies#renamedBy()} of its supplier.
 * </p>
 *
 * <p>
 * To give a property these variables, declare it as a function over the {@link InputValues} of the
 * configuration ({@link InputFunction}, {@link ItemFunction} or an interface of its own whose
 * method takes the values as its {@link InputEnvironment}), annotate one {@link Supplies} per
 * supplied value, instantiate the function through the instantiation context and call it with the
 * values of {@link ChannelInputs#values(List, List)} and the supplied values. The
 * {@link InputEnvironment} names the variables for the runtime and the script editor alike.
 * </p>
 */
public final class InputScript {

	private InputScript() {
		// Static utilities only.
	}

	/**
	 * Checks that the script in the given property can tell its variables apart: no input is named
	 * like a supplied value, and no two supplied values have the same name.
	 *
	 * @param config
	 *        The configuration holding the script.
	 * @param property
	 *        The script property.
	 * @throws ConfigurationError
	 *         If two of the variables share a name.
	 */
	public static void checkNames(ConfigurationItem config, PropertyDescriptor property) {
		List<InputRef> inputs = inputs(config, property);
		Map<String, Supplies> suppliedNames = new HashMap<>();
		for (Supplies supplied : supplies(property)) {
			String name = suppliedName(config, supplied);
			Supplies clash = suppliedNames.putIfAbsent(name, supplied);
			if (clash != null) {
				String attribute = supplied.renamedBy().isEmpty() ? clash.renamedBy() : supplied.renamedBy();
				throw new ConfigurationError(
					I18NConstants.ERROR_SUPPLIED_NAMES_CLASH__NAME_ATTRIBUTE.fill(name, attribute));
			}
		}
		checkInputsNotSupplied(inputs, suppliedNames);
	}

	/**
	 * Checks that no input of a script is named like a value the element supplies to the script.
	 *
	 * <p>
	 * For a script whose supplied values are named by the configuration itself, e.g. after
	 * configured handlers, instead of by {@link Supplies} annotations.
	 * </p>
	 *
	 * @param inputs
	 *        The inputs the script sees.
	 * @param suppliedNames
	 *        The names of the values the element supplies to the script.
	 * @throws ConfigurationError
	 *         If an input is named like a supplied value.
	 */
	public static void checkInputNames(List<InputRef> inputs, Collection<String> suppliedNames) {
		for (InputRef input : inputs) {
			if (suppliedNames.contains(input.getName())) {
				throw new ConfigurationError(I18NConstants.ERROR_INPUT_NAMED_LIKE_FIXED_SUPPLIED__NAME_INPUT
					.fill(input.getName(), input.toString()));
			}
		}
	}

	private static void checkInputsNotSupplied(List<InputRef> inputs, Map<String, Supplies> suppliedNames) {
		for (InputRef input : inputs) {
			String name = input.getName();
			Supplies clash = suppliedNames.get(name);
			if (clash == null) {
				continue;
			}
			if (clash.renamedBy().isEmpty()) {
				throw new ConfigurationError(
					I18NConstants.ERROR_INPUT_NAMED_LIKE_FIXED_SUPPLIED__NAME_INPUT.fill(name, input.toString()));
			}
			throw new ConfigurationError(I18NConstants.ERROR_INPUT_NAMED_LIKE_SUPPLIED__NAME_INPUT_ATTRIBUTE
				.fill(name, input.toString(), clash.renamedBy()));
		}
	}

	/**
	 * The inputs a script in the given property sees.
	 *
	 * @param config
	 *        The configuration holding the script.
	 * @param property
	 *        The script property.
	 * @return The {@link Inputs#getInputs() inputs} or the {@link SingleInput#getInput() input} of
	 *         the nearest configuration having them, starting at the given one and continuing with
	 *         its containers; with an {@link InputsOf} annotation on the property, those of the
	 *         nearest configuration of the declared type. Empty, if there is no such configuration.
	 */
	public static List<InputRef> inputs(ConfigurationItem config, PropertyDescriptor property) {
		InputsOf inputsOf = property.getAnnotation(InputsOf.class);
		ConfigurationItem item = config;
		while (item != null) {
			if (inputsOf == null || inputsOf.value().isInstance(item)) {
				if (item instanceof Inputs inputs) {
					return inputs.getInputs();
				}
				if (item instanceof SingleInput single) {
					InputRef input = single.getInput();
					return input == null ? Collections.emptyList() : List.of(input);
				}
			}
			item = item instanceof ConfigPart part ? part.container() : null;
		}
		return Collections.emptyList();
	}

	/**
	 * The {@link WithParameters#getParameters() parameters} of the given configuration, empty for a
	 * configuration that has none.
	 */
	public static List<String> parameters(ConfigurationItem config) {
		return config instanceof WithParameters parameters ? parameters.getParameters() : Collections.emptyList();
	}

	/**
	 * Checks that no parameter of a script is named like an input, a supplied value or another
	 * parameter.
	 *
	 * @param config
	 *        The configuration holding the script.
	 * @param property
	 *        The script property.
	 * @param suppliedNames
	 *        The names of the values the element supplies to the script.
	 * @throws ConfigurationError
	 *         If a parameter shares its name.
	 */
	public static void checkParameterNames(ConfigurationItem config, PropertyDescriptor property,
			Collection<String> suppliedNames) {
		Set<String> seen = new HashSet<>(suppliedNames);
		seen.addAll(InputRef.names(inputs(config, property)));
		for (String parameter : parameters(config)) {
			if (!seen.add(parameter)) {
				throw new ConfigurationError(I18NConstants.ERROR_PARAMETER_NAME_CLASH__NAME.fill(parameter));
			}
		}
	}

	/**
	 * The {@link Supplies} declarations of the given property, in their order.
	 */
	public static List<Supplies> supplies(PropertyDescriptor property) {
		Supplies single = property.getAnnotation(Supplies.class);
		if (single != null) {
			return List.of(single);
		}
		Supplies.List multiple = property.getAnnotation(Supplies.List.class);
		if (multiple != null) {
			return List.of(multiple.value());
		}
		return Collections.emptyList();
	}

	/**
	 * The names of the variables holding the values supplied to the function of the given property.
	 *
	 * @param config
	 *        The configuration holding the function.
	 * @param property
	 *        The property holding the function.
	 * @param declaredNames
	 *        The names of the parameters of the function taking the supplied values, in their
	 *        order.
	 * @return The {@link #suppliedName(ConfigurationItem, Supplies) name} of each {@link Supplies}
	 *         declaration of the property, which name the arguments in their order. The given
	 *         names for a property without such a declaration.
	 * @throws ConfigurationError
	 *         If the property declares another number of supplied values than the function takes.
	 */
	public static List<String> suppliedNames(ConfigurationItem config, PropertyDescriptor property,
			List<String> declaredNames) {
		List<Supplies> supplies = supplies(property);
		if (supplies.isEmpty()) {
			return declaredNames;
		}
		if (supplies.size() != declaredNames.size()) {
			throw new ConfigurationError("The property '" + property + "' names " + supplies.size()
				+ " supplied values, its function takes the arguments " + declaredNames + ".");
		}
		return suppliedNames(config, property);
	}

	/**
	 * The {@link #suppliedName(ConfigurationItem, Supplies) names} of the values the {@link Supplies}
	 * declarations of the given property declare, in their order.
	 *
	 * @param config
	 *        The configuration holding the property.
	 * @param property
	 *        The property with the declarations.
	 */
	public static List<String> suppliedNames(ConfigurationItem config, PropertyDescriptor property) {
		List<Supplies> supplies = supplies(property);
		List<String> result = new ArrayList<>(supplies.size());
		for (Supplies supplied : supplies) {
			result.add(suppliedName(config, supplied));
		}
		return result;
	}

	/**
	 * The name of the variable holding a supplied value.
	 *
	 * @param config
	 *        The configuration holding the script.
	 * @param supplied
	 *        The declaration of the supplied value.
	 * @return The name configured in the property {@link Supplies#renamedBy()} of the nearest
	 *         configuration declaring it, starting at the given one and continuing with its
	 *         containers; the {@link Supplies#value() default name} when none of them sets it.
	 */
	public static String suppliedName(ConfigurationItem config, Supplies supplied) {
		String renamedBy = supplied.renamedBy();
		if (!renamedBy.isEmpty()) {
			ConfigurationItem item = config;
			while (item != null) {
				PropertyDescriptor property = item.descriptor().getProperty(renamedBy);
				if (property != null) {
					Object name = item.value(property);
					if (name instanceof String text && !text.isBlank()) {
						return text.trim();
					}
					break;
				}
				item = item instanceof ConfigPart part ? part.container() : null;
			}
		}
		return supplied.value();
	}

	/**
	 * Computes view state with a function, with "no value" for a denied read.
	 *
	 * <p>
	 * View state is the value of a channel (its <code>init</code> or derived expression) and the
	 * objects a view element shows: the rows of a table or list, the children of a tree node, the
	 * options of a select, the items of a calendar or tile list. "No value" is a normal state every
	 * element and command handles: an empty channel, no rows, no options, no children. A function
	 * implemented by a TL-Script that reads a value the user must not read ({@link ReadDenied})
	 * therefore yields no value instead of failing the display of the view (and the rebuild of the
	 * page). A command that reads the denied value itself is still aborted with the message that
	 * the user must not read the value.
	 * </p>
	 *
	 * @param function
	 *        The function computing the value.
	 * @param inputs
	 *        The values of the inputs of the function.
	 * @return The value of the function, {@code null} if it reads a value the user must not read.
	 *
	 * @see #valueOrNone(Supplier)
	 */
	public static Object valueOrNone(InputFunction function, InputValues inputs) {
		return ReadDenied.orElse(() -> function.compute(inputs), null);
	}

	/**
	 * Computes view state, with "no value" for a denied read.
	 *
	 * <p>
	 * For a function called in another way than {@link InputFunction#compute(InputValues)}, e.g. a
	 * function with supplied values of its own. See {@link #valueOrNone(InputFunction, InputValues)}
	 * for when to use it.
	 * </p>
	 *
	 * @param evaluation
	 *        The evaluation of the function.
	 * @return The value of the evaluation, {@code null} if it reads a value the user must not
	 *         read.
	 */
	public static <T> T valueOrNone(Supplier<T> evaluation) {
		return ReadDenied.orElse(evaluation, null);
	}
}
