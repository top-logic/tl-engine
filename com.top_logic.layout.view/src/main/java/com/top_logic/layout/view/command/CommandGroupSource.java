/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.command;

import java.util.ArrayList;
import java.util.List;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.react.control.button.CommandModel;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.element.AbstractMenuElement;

/**
 * Commands written in the view, offered as one group of entries among the sources of a menu.
 *
 * <p>
 * A group among a menu's {@link AbstractMenuElement.Config#getGroups() groups} precedes all its
 * {@link AbstractMenuElement.Config#getCommandSources() sources}. A {@link CommandGroupSource}
 * takes the place among the sources where it is written instead, e.g. last, after the rows of the
 * {@link PageCommandSource pages}:
 * </p>
 *
 * <pre>
 * &lt;command-sources&gt;
 *   &lt;page image="css:bi bi-palette"&gt;&lt;theme-commands/&gt;&lt;/page&gt;
 *   &lt;command-group&gt;
 *     &lt;generic-command image="css:bi bi-info-circle"&gt;
 *       ...
 *     &lt;/generic-command&gt;
 *   &lt;/command-group&gt;
 * &lt;/command-sources&gt;
 * </pre>
 *
 * <p>
 * Otherwise it is a group like the others: it is set off from the entries before it by a separator,
 * headed by its {@link Config#getLabel() label} where it has one, and left out with its separator
 * while none of its entries is available.
 * </p>
 *
 * @implNote A menu builds the commands of the group through {@link #buildModels(ViewContext)} and
 *           keeps them following their input while it is displayed, as it does for the commands of
 *           its groups. {@link #getCommands(ViewContext)} serves the users of a source outside a
 *           menu.
 */
@InApp
public class CommandGroupSource implements ViewCommandSource {

	/**
	 * Configuration for {@link CommandGroupSource}.
	 */
	@TagName("command-group")
	public interface Config extends ViewCommandSource.Config<CommandGroupSource>,
			AbstractMenuElement.Config.GroupCommands {

		@Override
		@ClassDefault(CommandGroupSource.class)
		Class<? extends CommandGroupSource> getImplementationClass();

		/**
		 * The heading shown above the group's entries; none when unset.
		 */
		@Override
		ResKey getLabel();
	}

	private final ResKey _label;

	private final List<ViewCommand> _commands = new ArrayList<>();

	private final List<ViewCommand.Config> _configs = new ArrayList<>();

	/**
	 * Creates a {@link CommandGroupSource} from configuration.
	 */
	@CalledByReflection
	public CommandGroupSource(InstantiationContext context, Config config) {
		this(context, config.getLabel(), config.getCommands());
	}

	private CommandGroupSource(InstantiationContext context, ResKey label, List<ViewCommand.Config> configs) {
		_label = label;
		for (ViewCommand.Config commandConfig : configs) {
			ViewCommand command = context.getInstance(commandConfig);
			if (command != null) {
				_commands.add(command);
				_configs.add(commandConfig);
			}
		}
	}

	/**
	 * The group of the given commands.
	 *
	 * @param context
	 *        The context to instantiate the commands in.
	 * @param label
	 *        The heading of the group, {@code null} for none.
	 * @param configs
	 *        The configurations of the commands, in the order they are offered.
	 */
	public static CommandGroupSource create(InstantiationContext context, ResKey label,
			List<ViewCommand.Config> configs) {
		return new CommandGroupSource(context, label, configs);
	}

	@Override
	public ResKey getLabel() {
		return _label;
	}

	/**
	 * Builds the models of the commands of this group for one rendering.
	 *
	 * <p>
	 * The models follow their input only once registered with the control displaying them, see
	 * {@link ViewCommands#registerLifecycle(ViewContext, List, com.top_logic.layout.react.control.ReactControl)}.
	 * </p>
	 */
	public List<ViewCommandModel> buildModels(ViewContext context) {
		return ViewCommands.buildCommandModels(context, _commands, _configs);
	}

	@Override
	public List<CommandModel> getCommands(ViewContext context) {
		return new ArrayList<>(buildModels(context));
	}
}
