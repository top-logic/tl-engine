/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.command;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.InputRef;

/**
 * A click handler declared by a {@link ClickHandlerConfig}, with its command instantiated once for
 * the element declaring it.
 *
 * <p>
 * Each display of the element runs the command through a {@link #createModel(ViewContext) model} of
 * its own, with the object of the clicked part as main argument and the
 * {@link ElementArguments arguments} attached to the part as parameter values, see
 * {@link ViewCommandModel#execute(Object, java.util.Map)}.
 * </p>
 *
 * @param config
 *        The declaration of the handler.
 * @param command
 *        The command to run.
 * @param commandConfig
 *        The configuration of the command.
 */
public record DeclaredClickHandler(ClickHandlerConfig config, ViewCommand command,
		ViewCommand.Config commandConfig) {

	/**
	 * Instantiates the command of the given handler.
	 *
	 * <p>
	 * Reported as configuration errors are two values of the command with the same name - among the
	 * object of the clicked element, the parameters of the handler, and the inputs and parameters of
	 * the command. The command a {@link CommandReference} names is known only where the element is
	 * displayed: there, the parameters are passed to its inputs and parameters of the same name, see
	 * {@link #createModel(ViewContext)}.
	 * </p>
	 *
	 * @param context
	 *        The context the command is instantiated in, and where problems are reported.
	 * @param config
	 *        The declared handler.
	 * @return The handler, {@code null} if its command cannot be created. The problem is reported
	 *         then.
	 */
	public static DeclaredClickHandler compile(InstantiationContext context, ClickHandlerConfig config) {
		ViewCommand command =
			ViewCommands.instantiate(context, config.getAction(), ClickHandlerConfig.triggerScope(config));
		if (command == null) {
			return null;
		}
		if (!(config.getAction() instanceof ViewCommand.Config commandConfig)) {
			context.error("The configuration of the command of the click handler '" + config.getName()
				+ "' must extend " + ViewCommand.Config.class.getName() + " (at " + config.location() + ").");
			return null;
		}
		checkNames(context, config, commandConfig);
		return new DeclaredClickHandler(config, command, commandConfig);
	}

	private static void checkNames(InstantiationContext context, ClickHandlerConfig config,
			ViewCommand.Config commandConfig) {
		List<String> names = new ArrayList<>();
		names.add(config.getAs());
		names.addAll(config.getParameters());
		names.addAll(InputRef.names(commandConfig.getInputs()));
		names.addAll(commandConfig.parameterNames());

		Set<String> seen = new HashSet<>();
		for (String name : names) {
			if (!seen.add(name)) {
				context.error("The click handler '" + config.getName()
					+ "' gives two of the values its command uses the name '" + name + "' (at " + config.location()
					+ ").");
			}
		}
	}

	/**
	 * The {@link ClickHandlerConfig#getName() name} the handler is referred to by.
	 */
	public String name() {
		return config.getName();
	}

	/**
	 * The {@link ClickHandlerConfig#getParameters() names} of the further values the handler uses.
	 */
	public List<String> parameters() {
		return config.getParameters();
	}

	/**
	 * Creates the model running the command for one display of the element.
	 *
	 * @param context
	 *        The context of the view displaying the element.
	 * @throws ConfigurationError
	 *         If the handler runs a {@link CommandReference referenced} command that has neither an
	 *         input nor a parameter for one of the {@link #parameters() parameters}.
	 */
	public ViewCommandModel createModel(ViewContext context) {
		ViewCommandModel result =
			ViewCommandModel.forCommand(context, command, commandConfig, ClickHandlerConfig.triggerScope(config));
		if (command instanceof CommandReference reference) {
			checkParameters(reference, result.getConfig());
		}
		return result;
	}

	private void checkParameters(CommandReference reference, ViewCommand.Config referenced) {
		List<String> accepted = InputRef.names(referenced.getInputs());
		accepted.addAll(referenced.parameterNames());
		for (String parameter : parameters()) {
			if (!accepted.contains(parameter)) {
				throw new ConfigurationError(
					I18NConstants.ERROR_PARAMETER_UNKNOWN_TO_COMMAND__HANDLER_PARAMETER_COMMAND_LOCATION_ACCEPTED.fill(
						name(), parameter, reference.getReferenceName(), config.location(),
						String.join(", ", accepted)));
			}
		}
	}

}
