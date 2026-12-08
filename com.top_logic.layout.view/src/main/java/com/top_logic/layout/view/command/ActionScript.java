/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.command;

import java.util.ArrayList;
import java.util.List;

import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.InputRef;
import com.top_logic.layout.view.channel.NamedInputs;

/**
 * A function of a {@link ViewAction} over the {@link ActionArguments arguments} of its chain, as
 * the action calls it.
 *
 * <p>
 * Every action that takes a function - the script it executes, the message it asks for, the
 * condition it branches on - calls it through an {@link ActionScript}, so all of them pass the same
 * values in the same way. A TL-Script implementing the function uses the arguments defined at the
 * position of the action as variables, followed by the {@link NamedInputs inputs} of the action
 * itself, without declaring them. A script whose action adds values of its own - the value a switch
 * decides on, say - sees them as further variables behind those.
 * </p>
 *
 * @see #variables(ActionScope, List, List)
 * @see ActionEnvironment
 */
public interface ActionScript {

	/**
	 * Evaluates the script.
	 *
	 * @param context
	 *        The context the action executes in. It is a {@link ViewContext} whenever the action
	 *        declares inputs, since those are resolved in it.
	 * @param arguments
	 *        The arguments of the chain; they hold at least the names of the scope the function was
	 *        instantiated in.
	 * @param additional
	 *        The values the action supplies in addition, in their order.
	 * @return The script's result.
	 */
	Object execute(ReactContext context, ActionArguments arguments, Object... additional);

	/**
	 * Evaluates the script the way {@link #execute(ReactContext, ActionArguments, Object...)} does
	 * and reads its result as the message to show to the user.
	 *
	 * <p>
	 * A {@link ResKey} is the message itself; any other value is the message it reads as. Nothing -
	 * no result, or one whose text is empty - is nothing to say.
	 * </p>
	 *
	 * @return The message to show, or {@code null} when there is nothing to say.
	 */
	default ResKey message(ReactContext context, ActionArguments arguments, Object... additional) {
		Object result = execute(context, arguments, additional);
		if (result == null) {
			return null;
		}
		if (result instanceof ResKey) {
			return (ResKey) result;
		}
		String text = result.toString();
		return text.isEmpty() ? null : ResKey.text(text);
	}

	/**
	 * The variables a script sees: the names of the given scope, followed by the names of the given
	 * inputs and the given additional names.
	 *
	 * <p>
	 * A later name shadows an equal earlier one.
	 * </p>
	 *
	 * @param scope
	 *        The scope the action is instantiated in.
	 * @param inputs
	 *        The inputs of the action itself.
	 * @param additional
	 *        The names of values the action adds for the script.
	 */
	static List<String> variables(ActionScope scope, List<InputRef> inputs, List<String> additional) {
		List<String> result = new ArrayList<>(scope.names());
		result.addAll(InputRef.names(inputs));
		result.addAll(additional);
		return result;
	}

	/**
	 * The script calling the given function with the {@link ActionValues values} of an execution.
	 *
	 * @param function
	 *        The function, e.g. the value of a configuration property instantiated in the scope of
	 *        the action. Implemented by a TL-Script, it sees the
	 *        {@link #variables(ActionScope, List, List) variables} of that scope and the inputs of
	 *        the configuration holding it, see {@link ActionEnvironment}.
	 * @param inputs
	 *        The inputs of the action itself, whose current values the function sees.
	 */
	static ActionScript of(ActionFunction function, List<InputRef> inputs) {
		return (context, arguments, additional) -> function.execute(ActionValues.of(context, arguments, inputs));
	}

	/**
	 * The script calling the given function with the {@link ActionValues values} of an execution
	 * and the single additional value passed on execution.
	 *
	 * @param function
	 *        The function taking the value the action supplies.
	 * @param inputs
	 *        The inputs of the action itself, whose current values the function sees.
	 *
	 * @see #of(ActionFunction, List)
	 */
	static ActionScript withValue(ActionValueFunction function, List<InputRef> inputs) {
		return (context, arguments, additional) -> function
			.execute(ActionValues.of(context, arguments, inputs), additional[0]);
	}
}
