/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.element;

import java.util.List;

import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.TypeIcon;
import com.top_logic.basic.config.annotation.defaults.NullDefault;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.react.control.IReactControl;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.ToolbarControl;
import com.top_logic.layout.react.control.button.ButtonDisplayMode;
import com.top_logic.layout.react.control.button.CommandPlacement;
import com.top_logic.layout.react.control.layout.ReactToolbarControl;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.command.CommandCliqueService;
import com.top_logic.layout.view.command.CommandScope;
import com.top_logic.layout.view.command.ConfigFormScope;
import com.top_logic.layout.view.command.RetractableFailures;
import com.top_logic.layout.view.command.SelectionCommands;
import com.top_logic.layout.view.command.ToolbarBuilder;
import com.top_logic.layout.view.command.ViewCommandModel;

/**
 * Base class for {@link UIElement}s that establish a {@link CommandScope} and render placed
 * commands as structured toolbars.
 *
 * <p>
 * Subclasses create their specific chrome (panel, window, etc.). This class adds, on top of
 * {@link CommandCarrierElement}:
 * </p>
 * <ul>
 * <li>Creating a {@link CommandScope} and derived {@link ViewContext}</li>
 * <li>Establishing the {@link #getContentTitle() title} as {@link TitleScope} for the content</li>
 * <li>Building clique-grouped toolbars for {@link CommandPlacement#TOOLBAR} and
 * {@link CommandPlacement#BUTTON_BAR} placed commands via {@link ToolbarBuilder}</li>
 * <li>Rebuilding the toolbars when the set of commands changes (implicit commands)</li>
 * <li>Taking files dropped anywhere on the element for the
 * {@link com.top_logic.layout.view.command.UploadCommand.Config#isDrop() upload commands} of the
 * scope</li>
 * </ul>
 *
 * @implNote Subclasses implement
 *           {@link #createChromeControl(ViewContext, ReactControl, ReactToolbarControl, ReactToolbarControl)}.
 */
public abstract class CommandScopeElement extends CommandCarrierElement {

	/**
	 * Configuration for {@link CommandScopeElement}.
	 *
	 * <p>
	 * Commands with {@link CommandPlacement#TOOLBAR toolbar} placement are automatically
	 * rendered in the element's toolbar. Commands are available to child elements via the command
	 * scope.
	 * </p>
	 */
	@TypeIcon("css:bi bi-window")
	public interface Config extends CommandCarrierElement.Config {

		/** Configuration name for {@link #getCommandDisplay()}. */
		String COMMAND_DISPLAY = "command-display";

		/**
		 * How this scope's buttons display icon and label, e.g. {@code icon-only} for compact icon
		 * buttons whose labels become tooltips.
		 *
		 * <p>
		 * Applies to every button rendered from this scope - explicitly configured commands as
		 * well as commands contributed by child elements (e.g. a form's edit and save buttons). A
		 * command's own display setting takes precedence. If not set, buttons show the icon (when
		 * configured) together with the label.
		 * </p>
		 */
		@Name(COMMAND_DISPLAY)
		@Nullable
		@NullDefault
		ButtonDisplayMode getCommandDisplay();
	}

	private final ButtonDisplayMode _commandDisplay;

	private final String _cssClass;

	/**
	 * Creates a new {@link CommandScopeElement}.
	 */
	protected CommandScopeElement(InstantiationContext context, Config config) {
		super(context, config);
		_commandDisplay = config.getCommandDisplay();
		_cssClass = config.getCssClass();
	}

	@Override
	public IReactControl createControl(ViewContext outerContext) {
		// Phase 0: The commands are built before the content, so a configuration form within the
		// content cannot be handed to the commands saving it; it registers in this scope instead.
		ViewContext context = outerContext.withScope(ConfigFormScope.class,
			new ConfigFormScope(outerContext.getScope(ConfigFormScope.class)))
			.withScope(RetractableFailures.class, new RetractableFailures());
		context = TitleScope.titled(context, getContentTitle());

		// Phase 1: Build command models.
		List<ViewCommandModel> commandModels = buildCommandModels(context);

		// Phase 2: Create command scope and derived context.
		CommandScope scope = new CommandScope(outerContext.getScope(CommandScope.class), commandModels);
		scope.setDropSurface();
		ViewContext derivedContext = context.withScope(CommandScope.class, scope);

		// Phase 3: Create child content controls.
		ReactControl content = createContent(derivedContext);

		// Phase 4: Build clique-grouped toolbars from placed commands. The controls are always
		// created (even when empty) and follow the scope, so implicit commands added later show up
		// in them.
		CommandCliqueService cliques = CommandCliqueService.getInstance();
		ReactToolbarControl toolbar =
			ToolbarBuilder.buildLive(context, scope, CommandPlacement.TOOLBAR, cliques, _commandDisplay);
		ReactToolbarControl buttonBar =
			ToolbarBuilder.buildLive(context, scope, CommandPlacement.BUTTON_BAR, cliques, _commandDisplay);

		// Phase 5: Let subclass create the chrome control.
		ToolbarControl chrome = createChromeControl(derivedContext, content, toolbar, buttonBar);
		chrome.setCssClass(_cssClass);
		chrome.setDropCommands(scope::getAllCommands);
		scope.addListener(chrome::refreshDropTarget);

		// Phase 6: Lazy attach on render, cleanup on dispose.
		registerLifecycle(context, commandModels, chrome);

		// Phase 7: Make the commands known to a list this element is part of.
		SelectionCommands.contribute(context, scope, chrome);

		return chrome;
	}

	/**
	 * The title heading this element's content, {@code null} for none.
	 *
	 * <p>
	 * A title is established as {@link TitleScope} for the content.
	 * </p>
	 */
	public ResKey getContentTitle() {
		return null;
	}

	/**
	 * Creates the chrome control wrapping the given content.
	 *
	 * @param context
	 *        The derived view context (with command scope set).
	 * @param content
	 *        The child content control.
	 * @param toolbar
	 *        The clique-grouped toolbar for {@link CommandPlacement#TOOLBAR} commands (empty
	 *        if there are none).
	 * @param buttonBar
	 *        The clique-grouped button bar for {@link CommandPlacement#BUTTON_BAR} commands
	 *        (empty if there are none).
	 * @return The chrome control (panel, window, etc.).
	 */
	protected abstract ToolbarControl createChromeControl(ViewContext context, ReactControl content,
			ReactToolbarControl toolbar, ReactToolbarControl buttonBar);
}
