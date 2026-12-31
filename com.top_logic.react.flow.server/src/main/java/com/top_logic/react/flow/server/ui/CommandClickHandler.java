/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.react.flow.server.ui;

import java.util.Map;
import java.util.Set;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.command.ClickHandlerConfig;
import com.top_logic.layout.view.command.DeclaredClickHandler;
import com.top_logic.layout.view.command.ElementArguments;
import com.top_logic.layout.view.command.ViewCommandModel;
import com.top_logic.react.flow.callback.ClickHandler;
import com.top_logic.react.flow.callback.DiagramHandler;
import com.top_logic.react.flow.data.ClickTarget;
import com.top_logic.react.flow.data.MouseButton;

/**
 * Handler of a {@link FlowDiagramElement flow diagram} running a command when an element is clicked.
 *
 * <p>
 * The command receives the {@link ClickTarget#getUserObject() user object} of the clicked element as
 * main argument and the {@link ClickTarget#getArguments() arguments} of the element as values of the
 * {@link ClickHandlerConfig#getParameters() parameters}. An element whose command the rules reject
 * cannot be clicked.
 * </p>
 *
 * <p>
 * The declaration is shared by all displays of the element. The {@link ClickHandler} the script
 * attaches to the elements of a diagram is created {@link #bind(ViewContext) for each display}.
 * </p>
 */
@InApp
public class CommandClickHandler implements DiagramHandler {

	/**
	 * Configuration of a {@link CommandClickHandler}.
	 */
	public interface Config<I extends CommandClickHandler>
			extends FlowDiagramElement.Config.HandlerDefinition<I>, ClickHandlerConfig {

		@Override
		@ClassDefault(CommandClickHandler.class)
		Class<? extends I> getImplementationClass();

		/**
		 * The name the {@link FlowDiagramElement.Config#getCreateChart() create chart script} refers to
		 * the handler by, as a variable.
		 */
		@Override
		String getName();
	}

	/** The declared command, {@code null} if it could not be created. */
	private final DeclaredClickHandler _declaration;

	/**
	 * Creates a {@link CommandClickHandler} from configuration.
	 */
	@CalledByReflection
	public CommandClickHandler(InstantiationContext context, Config<?> config) {
		_declaration = DeclaredClickHandler.compile(context, config);
	}

	/**
	 * Creates the handler running the command in one display of the diagram.
	 *
	 * @param context
	 *        The context of the view displaying the diagram.
	 * @return The handler, {@code null} if the command could not be created, which is reported as a
	 *         configuration error.
	 */
	public Bound bind(ViewContext context) {
		return _declaration == null ? null : new Bound(_declaration, _declaration.createModel(context));
	}

	/**
	 * A {@link CommandClickHandler} in one display of the diagram.
	 */
	public static class Bound implements ClickHandler {

		private final DeclaredClickHandler _declaration;

		private final ViewCommandModel _command;

		Bound(DeclaredClickHandler declaration, ViewCommandModel command) {
			_declaration = declaration;
			_command = command;
		}

		/**
		 * Reports whenever the {@link #isActive(ClickTarget) activity} of the elements may have
		 * changed without the diagram changing.
		 *
		 * @param display
		 *        The control displaying the diagram, which is followed only while it is displayed.
		 * @param onChange
		 *        Run on every such change.
		 */
		public void follow(ReactControl display, Runnable onChange) {
			_command.followForElements(display, onChange);
		}

		@Override
		public boolean isActive(ClickTarget target) {
			return _command.executability(target.getUserObject(), arguments(target)).isExecutable();
		}

		@Override
		public void onClick(ClickTarget target, Set<MouseButton> buttons) {
			_command.execute(target.getUserObject(), arguments(target));
		}

		@Override
		public Map<String, Object> checkArguments(Object arguments) {
			return ElementArguments.check(arguments, Set.of(_declaration.name()), _declaration.parameters());
		}

		private Map<String, Object> arguments(ClickTarget target) {
			return checkArguments(target.getArguments());
		}
	}

}
