/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.element;

import java.util.Objects;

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
import com.top_logic.layout.basic.ThemeImage;
import com.top_logic.layout.form.values.edit.AllInAppImplementations;
import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.layout.react.ReactImages;
import com.top_logic.layout.react.control.button.CommandIds;
import com.top_logic.layout.react.control.common.BadgeDisplay;
import com.top_logic.layout.react.control.sidebar.CommandItem;
import com.top_logic.layout.react.control.sidebar.SidebarItem;
import com.top_logic.layout.react.control.upload.FileChooserDisplay;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.command.ViewCommand;
import com.top_logic.layout.view.command.ViewCommandModel;
import com.top_logic.layout.view.element.SidebarElement.ItemSite;
import com.top_logic.layout.view.element.SidebarElement.SidebarItemConfig;
import com.top_logic.layout.view.element.SidebarElement.SidebarItemElement;

/**
 * An item of a {@link SidebarElement} that runs a {@link ViewCommand} instead of leading somewhere.
 *
 * <p>
 * Logging out, switching the language, opening a dialog: an action that belongs into the navigation
 * although it displays no page of its own. Label, icon and badge are the ones the command carries, so
 * the item reads like the button of the same command elsewhere.
 * </p>
 *
 * <p>
 * The item shows what the command's executability rules decide, for as long as the sidebar stands:
 * an item whose command is not offered right now is withheld or shown out of reach, and takes its
 * place back as soon as the rules allow it again. The reason a rule gives for disabling the command
 * is what the item says while the pointer rests on it.
 * </p>
 */
public class CommandItemElement implements SidebarItemElement {

	/**
	 * Configuration for {@link CommandItemElement}.
	 */
	@TagName("command-item")
	@TypeIcon("css:bi bi-lightning")
	public interface Config extends SidebarItemConfig {

		@Override
		@ClassDefault(CommandItemElement.class)
		Class<? extends SidebarItemElement> getImplementationClass();

		/** Configuration name for {@link #getAction()}. */
		String ACTION = "action";

		/**
		 * The command this item executes.
		 *
		 * <p>
		 * Written directly inside the {@code <command-item>} element with the tag of the command, e.g.
		 * {@code <generic-command>}, or as {@code <action class="..." .../>} for a command without a
		 * tag. A {@link com.top_logic.layout.view.command.CommandReference} offers a command of an
		 * enclosing element.
		 * Its label and icon are what the item displays, and its executability rules decide whether
		 * the item is offered.
		 * </p>
		 */
		@Name(ACTION)
		@Nullable
		@DefaultContainer
		@Options(fun = AllInAppImplementations.class)
		@TreeProperty
		PolymorphicConfiguration<? extends ViewCommand> getAction();
	}

	private final String _id;

	private final ViewCommand _command;

	private final ViewCommand.Config _commandConfig;

	/**
	 * Creates a {@link CommandItemElement} from configuration.
	 */
	@CalledByReflection
	public CommandItemElement(InstantiationContext context, Config config) {
		_id = config.getId();
		PolymorphicConfiguration<? extends ViewCommand> actionConfig = config.getAction();
		_commandConfig = actionConfig instanceof ViewCommand.Config commandConfig ? commandConfig : null;
		_command = context.getInstance(actionConfig);
	}

	@Override
	public SidebarItem createSidebarItem(ViewContext context, ItemSite site) {
		if (_command == null || _commandConfig == null) {
			// Nothing to run: an item offering no action is no offer at all.
			return null;
		}
		ViewCommandModel model = ViewCommandModel.forCommand(context, _command, _commandConfig);

		// Label, icon and the state the rules assign right now are part of what the sidebar is first
		// sent.
		model.revalidate();
		ThemeImage image = model.getImage();
		CommandItem item = new CommandItem(_id, model.getLabel(), ReactImages.encode(context, image),
			model::executeCommand);
		item.setExecutableState(model.getExecutableState());
		item.setTooltip(model.getTooltip());
		item.setBadge(model.getBadge());
		item.setFileChooser(FileChooserDisplay.of(model));
		item.setCommandId(CommandIds.idOf(model));

		site.addBinding(sidebar -> {
			sidebar.addAttachListener(() -> model.attach(context.getModelScope()));
			sidebar.addDetachListener(model::detach);

			Runnable stateListener = () -> {
				boolean hidden = item.isHidden();
				boolean disabled = item.isDisabled();
				String tooltip = item.getTooltip();
				String label = item.getLabel();
				String icon = item.getIcon();
				BadgeDisplay badge = item.getBadge();
				item.setExecutableState(model.getExecutableState());
				item.setTooltip(model.getTooltip());
				item.setLabel(model.getLabel());
				item.setIcon(ReactImages.encode(context, model.getImage()));
				item.setBadge(model.getBadge());
				if (hidden != item.isHidden() || disabled != item.isDisabled()
					|| !Objects.equals(tooltip, item.getTooltip()) || !Objects.equals(label, item.getLabel())
					|| !Objects.equals(icon, item.getIcon()) || !Objects.equals(badge, item.getBadge())) {
					// Only what the client displays needs to be sent again; the reason of a refusal
					// stays on the server.
					sidebar.refreshItems();
				}
			};
			model.addStateChangeListener(stateListener);
			sidebar.addCleanupAction(() -> model.removeStateChangeListener(stateListener));
		});

		return item;
	}

}
