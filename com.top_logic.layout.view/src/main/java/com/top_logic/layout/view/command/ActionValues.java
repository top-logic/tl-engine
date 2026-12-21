/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.command;

import java.util.List;

import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.InputRef;
import com.top_logic.layout.view.channel.NamedInputs;

/**
 * The values a function of an action or command works on, the environment such a function is
 * evaluated in.
 *
 * <p>
 * The values are the {@link ActionArguments arguments} of the chain and the current values of the
 * {@link NamedInputs inputs} of the action itself. A TL-Script implementing such a function sees
 * each of them as a variable of its name. A Java implementation reads the values it needs with
 * {@link #get(String)}, and has access to the {@link #context() context} the action executes in.
 * </p>
 *
 * @see ActionEnvironment
 */
public interface ActionValues {

	/**
	 * The context the action executes in.
	 *
	 * @return The context, {@code null} for a function that is evaluated outside the execution of
	 *         an action, e.g. the script of a rule deciding whether a command is offered.
	 */
	ReactContext context();

	/**
	 * The arguments of the chain the action runs in.
	 */
	ActionArguments arguments();

	/**
	 * The value with the given name.
	 *
	 * @param name
	 *        The name of an input of the action, or of an argument of the chain.
	 * @return The current value of the input of the action with the given name; without such an
	 *         input, the value of the argument with the given name. Of several inputs with the same
	 *         name, the last one counts.
	 * @throws IllegalArgumentException
	 *         If there is neither an input nor an argument of the given name.
	 */
	Object get(String name);

	/**
	 * The values of an action with the given inputs running with the given arguments.
	 *
	 * @param context
	 *        The context the action executes in. It is a {@link ViewContext} whenever there are
	 *        inputs, since those are resolved in it. May be {@code null} without inputs.
	 * @param arguments
	 *        The arguments of the chain.
	 * @param inputs
	 *        The inputs of the action itself.
	 */
	static ActionValues of(ReactContext context, ActionArguments arguments, List<InputRef> inputs) {
		return new ActionValues() {
			@Override
			public ReactContext context() {
				return context;
			}

			@Override
			public ActionArguments arguments() {
				return arguments;
			}

			@Override
			public Object get(String name) {
				for (int n = inputs.size() - 1; n >= 0; n--) {
					InputRef input = inputs.get(n);
					if (name.equals(input.getName())) {
						return ((ViewContext) context).resolveChannel(input.getChannel()).get();
					}
				}
				return arguments.get(name);
			}

			@Override
			public String toString() {
				return InputRef.names(inputs) + " over " + arguments;
			}
		};
	}

}
