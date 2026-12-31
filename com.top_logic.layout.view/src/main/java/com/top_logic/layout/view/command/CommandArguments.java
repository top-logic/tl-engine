/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.command;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.channel.InputRef;
import com.top_logic.layout.view.channel.NamedInputs;

/**
 * The names of the {@link ActionArguments arguments} a command runs its actions with, and how they
 * are filled.
 *
 * <p>
 * Each {@link NamedInputs input} of the command is an argument named after its channel or its
 * {@code as} name. A trigger supplying a value of its own - the row of a table activation - adds
 * it as the <em>main argument</em> under the name the trigger gives it.
 * Without such a trigger, the first input is the main argument, and a command with neither has the
 * single argument {@link #DEFAULT_ARGUMENT}. The main argument is the default argument of the
 * actions.
 * </p>
 *
 * <p>
 * A trigger may supply further values beside its own, the clicked element of a chart say, see
 * {@link ClickHandlerConfig#getParameters()}, and a command may declare
 * {@link ViewCommand.Config#parameterNames() parameters}. Each of these is an argument after all
 * others, first those of the trigger. Their values are passed by the caller running the command (see
 * {@link ViewCommandModel#execute(Object, Map)}); where none are passed - a click on the button,
 * the state displayed on it - they are {@code null}. A parameter of the same name as an input
 * shadows it. One of the parameters may be the {@link ViewCommand.Config#mainParameter() main argument}
 * instead of the trigger's value or the first input: the uploaded file of an {@link UploadCommand}.
 * </p>
 *
 * <p>
 * The executability rules of the command decide over the arguments its configuration names for
 * them, see {@link ViewCommand.Config#ruleScope(ActionScope)}: by default the same arguments, a rule
 * deciding over a single value seeing the main argument, a script rule all of them (see
 * {@link ScriptedRule}). Where the state of the command is displayed before its trigger supplied a
 * value - the row of a table activation, say - the trigger's argument is {@code null}. The rules of
 * an {@link UploadCommand} decide over the {@link #inputScope() inputs} and the value of the
 * trigger, since the uploaded file exists only while the actions run.
 * </p>
 */
public final class CommandArguments {

	/**
	 * Name of the main argument of a command with neither inputs nor a trigger supplying a value.
	 */
	public static final String DEFAULT_ARGUMENT = "input";

	private final List<InputRef> _inputs;

	private final String _trigger;

	private final List<String> _parameters;

	/** The parameter that is the main argument, {@code null} if none is. */
	private final String _mainParameter;

	/**
	 * Creates {@link CommandArguments} without parameters.
	 *
	 * @param inputs
	 *        The inputs of the command.
	 * @param trigger
	 *        The name of the value the trigger of the command supplies, {@code null} for a trigger
	 *        supplying none (e.g. a button).
	 */
	public CommandArguments(List<InputRef> inputs, String trigger) {
		this(inputs, trigger, List.of());
	}

	/**
	 * Creates {@link CommandArguments}.
	 *
	 * @param inputs
	 *        The inputs of the command.
	 * @param trigger
	 *        The name of the value the trigger of the command supplies, {@code null} for a trigger
	 *        supplying none (e.g. a button).
	 * @param parameters
	 *        The names of the {@link ViewCommand.Config#parameterNames() parameters} of the command.
	 */
	public CommandArguments(List<InputRef> inputs, String trigger, List<String> parameters) {
		this(inputs, trigger, parameters, null);
	}

	/**
	 * Creates {@link CommandArguments} with a parameter as main argument.
	 *
	 * @param inputs
	 *        The inputs of the command.
	 * @param trigger
	 *        The name of the value the trigger of the command supplies, {@code null} for a trigger
	 *        supplying none (e.g. a button).
	 * @param parameters
	 *        The names of the {@link ViewCommand.Config#parameterNames() parameters} of the command.
	 * @param mainParameter
	 *        The {@link ViewCommand.Config#mainParameter() parameter that is the main argument},
	 *        {@code null} for none.
	 */
	public CommandArguments(List<InputRef> inputs, String trigger, List<String> parameters, String mainParameter) {
		_inputs = List.copyOf(inputs);
		_trigger = trigger == null || trigger.isBlank() ? null : trigger.trim();
		_parameters = List.copyOf(parameters);
		_mainParameter = mainParameter;
	}

	/**
	 * Creates {@link CommandArguments} for a trigger supplying several values.
	 *
	 * @param inputs
	 *        The inputs of the command.
	 * @param trigger
	 *        The scope the trigger supplies: its {@link ActionScope#defaultName() default name} is
	 *        the name of the trigger's value, all others are parameters.
	 * @param parameters
	 *        The names of the {@link ViewCommand.Config#parameterNames() parameters} of the command,
	 *        which follow those of the trigger.
	 * @param mainParameter
	 *        See {@link #CommandArguments(List, String, List, String)}.
	 */
	public CommandArguments(List<InputRef> inputs, ActionScope trigger, List<String> parameters,
			String mainParameter) {
		this(inputs, trigger.defaultName(), join(trigger, parameters), mainParameter);
	}

	private static List<String> join(ActionScope trigger, List<String> parameters) {
		List<String> result = new ArrayList<>(trigger.names());
		result.remove(trigger.defaultName());
		result.addAll(parameters);
		return result;
	}

	/**
	 * The {@link CommandArguments} of a command with the given configuration.
	 *
	 * @param config
	 *        The configuration of the command.
	 * @param trigger
	 *        The scope the trigger of the command supplies: its default name is the name of the
	 *        trigger's value, all others are parameters; {@link ActionScope#NONE} for a trigger
	 *        supplying none.
	 */
	public static CommandArguments of(ViewCommand.Config config, ActionScope trigger) {
		return new CommandArguments(config.getInputs(), trigger, config.parameterNames(), config.mainParameter());
	}

	/**
	 * The {@link CommandArguments} of a command with the given configuration run by a trigger
	 * supplying a value of the given name.
	 *
	 * @param trigger
	 *        The name of the value the trigger supplies, {@code null} for a trigger supplying none.
	 * @see #of(ViewCommand.Config, ActionScope)
	 */
	public static CommandArguments of(ViewCommand.Config config, String trigger) {
		return of(config, ActionScope.ofTrigger(trigger));
	}

	/**
	 * The inputs of the command.
	 */
	public List<InputRef> getInputs() {
		return _inputs;
	}

	/**
	 * The names of the parameters, those of the trigger followed by those of the command. Their
	 * values are passed by the caller.
	 */
	public List<String> getParameters() {
		return _parameters;
	}

	/**
	 * The name of the value the trigger supplies, {@code null} if it supplies none.
	 */
	public String getTrigger() {
		return _trigger;
	}

	/**
	 * The parameter that is the main argument, {@code null} if none is, see
	 * {@link ViewCommand.Config#mainParameter()}.
	 */
	public String getMainParameter() {
		return _mainParameter;
	}

	/**
	 * The name of the main argument.
	 */
	public String mainName() {
		if (_mainParameter != null) {
			return _mainParameter;
		}
		if (_trigger != null) {
			return _trigger;
		}
		if (!_inputs.isEmpty()) {
			return _inputs.get(0).getName();
		}
		return DEFAULT_ARGUMENT;
	}

	/**
	 * The scope the actions of the command are instantiated in.
	 */
	public ActionScope scope() {
		return ActionScope.of(names(), mainName());
	}

	/**
	 * The scope of the inputs alone, without the value a trigger supplies: the first input is the
	 * default argument.
	 *
	 * @return The scope of the inputs, {@link ActionScope#NONE} for a command without inputs.
	 */
	public ActionScope inputScope() {
		List<String> names = InputRef.names(_inputs);
		return ActionScope.of(names, names.isEmpty() ? null : names.get(0));
	}

	/** Whether the command has nothing but the {@link #DEFAULT_ARGUMENT} for its main argument. */
	private boolean hasDefaultArgument() {
		return _trigger == null && _inputs.isEmpty() && _mainParameter == null;
	}

	private List<String> names() {
		List<String> names = InputRef.names(_inputs);
		if (_trigger != null) {
			names.add(_trigger);
		} else if (hasDefaultArgument()) {
			names.add(DEFAULT_ARGUMENT);
		}
		names.addAll(_parameters);
		return names;
	}

	/**
	 * The arguments of a run of the command.
	 *
	 * @param main
	 *        The value the trigger supplies, otherwise the value of the first input. It is the main
	 *        argument, unless that is a {@link #getMainParameter() parameter}.
	 * @param inputValues
	 *        The values of the inputs, in their order; a missing value is {@code null}. Without a
	 *        trigger supplying a value, the value of the first input is taken from {@code main}.
	 */
	public ActionArguments arguments(Object main, List<?> inputValues) {
		return arguments(main, inputValues, Map.of());
	}

	/**
	 * The arguments of a run of the command with the given values of its parameters.
	 *
	 * @param main
	 *        See {@link #arguments(Object, List)}.
	 * @param inputValues
	 *        See {@link #arguments(Object, List)}.
	 * @param parameterValues
	 *        The values of the {@link #getParameters() parameters} by name; a parameter without a
	 *        value is {@code null}.
	 */
	public ActionArguments arguments(Object main, List<?> inputValues, Map<String, ?> parameterValues) {
		List<Object> values = new ArrayList<>(_inputs.size() + 1);
		for (int n = 0, cnt = _inputs.size(); n < cnt; n++) {
			if (n == 0 && _trigger == null) {
				values.add(main);
			} else {
				values.add(n < inputValues.size() ? inputValues.get(n) : null);
			}
		}
		if (_trigger != null || hasDefaultArgument()) {
			values.add(main);
		}
		for (String parameter : _parameters) {
			values.add(parameterValues.get(parameter));
		}
		return ActionArguments.of(names(), values, mainName());
	}

	/**
	 * The arguments of a run of the command, the values of the inputs read from the given context.
	 *
	 * @param context
	 *        The context the command runs in; the inputs are read from it when it is a
	 *        {@link ViewContext} that knows their channels, otherwise they are {@code null}.
	 * @param main
	 *        See {@link #arguments(Object, List)}.
	 */
	public ActionArguments arguments(ReactContext context, Object main) {
		List<Object> values = new ArrayList<>(_inputs.size());
		for (InputRef input : _inputs) {
			ChannelRef channel = input.getChannel();
			if (context instanceof ViewContext viewContext && viewContext.hasChannel(channel)) {
				values.add(viewContext.resolveChannel(channel).get());
			} else {
				values.add(null);
			}
		}
		return arguments(main, values);
	}
}
