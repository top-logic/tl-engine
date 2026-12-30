/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.element;

import java.util.List;

import com.top_logic.basic.annotation.InApp;
import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.layout.form.values.edit.AllInAppImplementations;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.DefaultContainer;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.TreeProperty;
import com.top_logic.basic.config.annotation.TypeIcon;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.layout.react.control.IReactControl;
import com.top_logic.layout.react.control.button.ButtonAppearance;
import com.top_logic.layout.react.control.button.ButtonSize;
import com.top_logic.layout.react.control.button.ReactButtonControl;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.command.ViewCommand;
import com.top_logic.layout.view.command.ViewCommandModel;
import com.top_logic.layout.view.command.ViewCommands;

/**
 * A {@link UIElement} that renders a button executing a {@link ViewCommand}.
 *
 * <p>
 * The command is configured inline within the {@code <button>} element. The
 * {@link ViewCommandModel} bridging it to the UI - with the command's input channel resolved and
 * its executability rules built - comes from the construction path every command-hosting element
 * shares.
 * </p>
 *
 * <p>
 * Whether the button shows the icon of its {@link ViewCommand}, its label or both is the display
 * mode configured for the command: a command with an image that requests no mode shows icon and
 * label, an icon-only command shows its label as tooltip.
 * </p>
 *
 * <p>
 * The button is the one the command's model creates, so that a command needing client input runs
 * as well: an {@link com.top_logic.layout.view.command.UploadCommand} gets a button opening the
 * file chooser.
 * </p>
 *
 * @implNote The mode is {@link ViewCommand.Config#getDisplay()}, applied by the button that
 *           {@link com.top_logic.layout.react.control.button.CommandModel#createButton(com.top_logic.layout.react.ReactContext)}
 *           creates.
 */
@InApp
public class ButtonElement implements UIElement {

	/**
	 * Configuration for {@link ButtonElement}.
	 */
	@TagName("button")
	@TypeIcon("css:bi bi-cursor")
	public interface Config extends UIElement.Config {

		@Override
		@ClassDefault(ButtonElement.class)
		Class<? extends UIElement> getImplementationClass();

		/** Configuration name for {@link #getAction()}. */
		String ACTION = "action";

		/** Configuration name for {@link #getAppearance()}. */
		String APPEARANCE = "appearance";

		/** Configuration name for {@link #getSize()}. */
		String SIZE = "size";

		/**
		 * The command this button executes.
		 *
		 * <p>
		 * Written directly inside the {@code <button>} element with the tag of the command, e.g.
		 * {@code <generic-command>}, or as {@code <action class="..." .../>} for a command without a
		 * tag. A {@link com.top_logic.layout.view.command.CommandReference} offers a command of an
		 * enclosing element.
		 * </p>
		 */
		@Name(ACTION)
		@Nullable
		@DefaultContainer
		@Options(fun = AllInAppImplementations.class)
		@TreeProperty
		PolymorphicConfiguration<? extends ViewCommand> getAction();

		/**
		 * Button appearance (e.g. {@link ButtonAppearance#LINK} to render as an inline text link).
		 */
		@Name(APPEARANCE)
		ButtonAppearance getAppearance();

		/**
		 * Button size.
		 */
		@Name(SIZE)
		ButtonSize getSize();
	}

	private final ViewCommand _command;

	private final ViewCommand.Config _commandConfig;

	private final Config _config;

	/**
	 * Creates a new {@link ButtonElement} from configuration.
	 */
	@CalledByReflection
	public ButtonElement(InstantiationContext context, Config config) {
		_config = config;
		PolymorphicConfiguration<? extends ViewCommand> actionConfig = config.getAction();
		if (actionConfig instanceof ViewCommand.Config) {
			_commandConfig = (ViewCommand.Config) actionConfig;
		} else {
			_commandConfig = null;
		}
		_command = context.getInstance(actionConfig);
	}

	@Override
	public IReactControl createControl(ViewContext context) {
		if (_command == null || _commandConfig == null) {
			// No command configured - render a static button.
			ReactButtonControl button = new ReactButtonControl(context, "", ctx -> {});
			button.setCssClass(_config.getCssClass());
			return button;
		}

		// Create model and button. The button reads label/disabled from the model internally.
		ViewCommandModel model = ViewCommandModel.forCommand(context, _command, _commandConfig);

		ReactButtonControl control = model.createButton(context);
		control.setAppearance(_config.getAppearance());
		control.setSize(_config.getSize());
		control.setCssClass(_config.getCssClass());
		control.setDropSurface();
		ViewCommands.registerLifecycle(context, List.of(model), control);
		return control;
	}
}
