/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.channel;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * The current values of the {@link Inputs inputs} of a configuration, the environment a function
 * of an element or channel is evaluated in.
 *
 * <p>
 * The values are named like the inputs: after their channels, or by their
 * {@value CommaSeparatedInputRefs#AS} name. A TL-Script implementing such a function sees each of
 * them as a variable of that name. A Java implementation reads the values it needs with
 * {@link #get(String)}.
 * </p>
 *
 * @see InputEnvironment
 */
public interface InputValues {

	/**
	 * The values of a configuration without inputs.
	 */
	InputValues NONE = of(List.of());

	/**
	 * The names of the values, in the order of the inputs.
	 */
	List<String> names();

	/**
	 * The value with the given index among the {@link #names()}.
	 */
	Object get(int index);

	/**
	 * The value of the input with the given name.
	 *
	 * @param name
	 *        One of the {@link #names()}.
	 * @return The value of the input, {@code null} for an input without value and if there is no
	 *         input of the given name. Of several inputs with the same name, the last one counts.
	 */
	default Object get(String name) {
		int index = names().lastIndexOf(name);
		return index < 0 ? null : get(index);
	}

	/**
	 * These values followed by the given ones.
	 *
	 * @param names
	 *        The names of the values to add.
	 * @param values
	 *        The values by name; a name without value is {@code null}.
	 */
	default InputValues with(List<String> names, Map<String, ?> values) {
		if (names.isEmpty()) {
			return this;
		}
		InputValues first = this;
		int offset = first.names().size();
		List<String> allNames = new ArrayList<>(first.names());
		allNames.addAll(names);
		return new InputValues() {
			@Override
			public List<String> names() {
				return allNames;
			}

			@Override
			public Object get(int index) {
				return index < offset ? first.get(index) : values.get(allNames.get(index));
			}

			@Override
			public String toString() {
				return InputValues.toString(this);
			}
		};
	}

	/**
	 * The given values under the given names.
	 *
	 * @param names
	 *        The names of the inputs, in their order.
	 * @param values
	 *        The value of each input.
	 */
	static InputValues of(List<String> names, Object... values) {
		if (names.size() != values.length) {
			throw new IllegalArgumentException(
				"Got " + values.length + " values for the inputs " + names + ".");
		}
		return new InputValues() {
			@Override
			public List<String> names() {
				return names;
			}

			@Override
			public Object get(int index) {
				return values[index];
			}

			@Override
			public String toString() {
				return InputValues.toString(this);
			}
		};
	}

	/**
	 * The values the given channels hold at the time they are read.
	 *
	 * @param names
	 *        The names of the inputs, in their order.
	 * @param channels
	 *        The channel of each input.
	 */
	static InputValues reading(List<String> names, List<ViewChannel> channels) {
		return reading(names, channels, ViewChannel::get);
	}

	/**
	 * What the given function reads from the given channels at the time the values are read.
	 *
	 * @param names
	 *        The names of the inputs, in their order.
	 * @param channels
	 *        The channel of each input.
	 * @param read
	 *        Reads the value of a channel.
	 */
	static InputValues reading(List<String> names, List<ViewChannel> channels, Function<ViewChannel, Object> read) {
		if (names.size() != channels.size()) {
			throw new IllegalArgumentException(
				"Got " + channels.size() + " channels for the inputs " + names + ".");
		}
		return new InputValues() {
			@Override
			public List<String> names() {
				return names;
			}

			@Override
			public Object get(int index) {
				return read.apply(channels.get(index));
			}

			@Override
			public String toString() {
				return InputValues.toString(this);
			}
		};
	}

	/**
	 * A description of the given values for debugging.
	 */
	private static String toString(InputValues values) {
		StringBuilder result = new StringBuilder("{");
		List<String> names = values.names();
		for (int n = 0; n < names.size(); n++) {
			if (n > 0) {
				result.append(", ");
			}
			result.append(names.get(n)).append(": ").append(values.get(n));
		}
		return result.append('}').toString();
	}

}
