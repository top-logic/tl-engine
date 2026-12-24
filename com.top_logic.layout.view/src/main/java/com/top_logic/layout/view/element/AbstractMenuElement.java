/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.element;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.DefaultContainer;
import com.top_logic.basic.config.annotation.EntryTag;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.GlobalKey;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.TreeProperty;
import com.top_logic.basic.config.annotation.TypeIcon;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.form.values.edit.AllInAppImplementations;
import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.layout.react.control.IReactControl;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.button.CommandModel;
import com.top_logic.layout.react.control.overlay.ContextMenuContribution;
import com.top_logic.layout.react.control.overlay.ContextMenuOpener;
import com.top_logic.layout.react.control.overlay.MenuPage;
import com.top_logic.layout.react.control.overlay.ReactMenuControl.MenuEntry;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.channel.ChannelRefFormat;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.ObservingChannels;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.command.CommandGroupSource;
import com.top_logic.layout.view.command.ContextMenuChannels;
import com.top_logic.layout.view.command.MenuRegionControl;
import com.top_logic.layout.view.command.MenuTrigger;
import com.top_logic.layout.view.command.PageCommandSource;
import com.top_logic.layout.view.command.ViewCommand;
import com.top_logic.layout.view.command.ViewCommandModel;
import com.top_logic.layout.view.command.ViewCommandSource;
import com.top_logic.util.Resources;

/**
 * Base for {@link UIElement}s that offer their commands as entries of a popup menu instead of
 * buttons.
 *
 * <p>
 * The element's children are its menu region: the DOM they render is what the user acts on to open
 * the menu. The commands become a single {@link ContextMenuContribution} bound to a target channel,
 * and the enclosing frame's {@link ContextMenuOpener} renders and dispatches them.
 * </p>
 *
 * @implNote A subclass contributes the decisions that separate the concrete menus:
 *           {@link #getTrigger()} names the gesture opening the menu,
 *           {@link #menuCommands(List)} picks which of the built models become entries, and
 *           {@link #hideWhileEmpty()} decides whether the region disappears while the menu has no
 *           entry to offer.
 *
 * @see ContextMenuElement
 * @see MenuElement
 */
public abstract class AbstractMenuElement extends CommandCarrierElement {

	/**
	 * Default channel name used when no explicit {@code input} reference is configured.
	 */
	public static final String DEFAULT_TARGET_CHANNEL = "contextTarget";

	/**
	 * Configuration for {@link AbstractMenuElement}.
	 */
	@TypeIcon("css:bi bi-menu-button-wide")
	public interface Config extends CommandCarrierElement.Config {

		/** Configuration name for {@link #getInput()}. */
		String INPUT = "input";

		/**
		 * Optional reference to an existing channel that carries the menu target value.
		 *
		 * <p>
		 * When unset, the menu has a target channel of its own, named
		 * {@link AbstractMenuElement#DEFAULT_TARGET_CHANNEL} and visible only to its commands and its
		 * content.
		 * </p>
		 */
		@Name(INPUT)
		@Nullable
		@Format(ChannelRefFormat.class)
		ChannelRef getInput();

		/** Configuration name for {@link #getIdentityName()}. */
		String IDENTITY_NAME = "identity-name";

		/**
		 * Optional reference to a channel carrying the account the menu is opened for, whose label
		 * is shown as the name in the head of the menu, together with an avatar.
		 *
		 * <p>
		 * The channel is read each time the menu opens. Without it, the menu has no head.
		 * </p>
		 */
		@Name(IDENTITY_NAME)
		@Nullable
		@Format(ChannelRefFormat.class)
		ChannelRef getIdentityName();

		/** Configuration name for {@link #getIdentityLogin()}. */
		String IDENTITY_LOGIN = "identity-login";

		/**
		 * Optional reference to a channel carrying the login name shown under the name in the head
		 * of the menu, see {@link #getIdentityName()}.
		 *
		 * <p>
		 * The line is left out where the login name equals the name.
		 * </p>
		 */
		@Name(IDENTITY_LOGIN)
		@Nullable
		@Format(ChannelRefFormat.class)
		ChannelRef getIdentityLogin();

		/** Configuration name for {@link #getGroups()}. */
		String GROUPS = "groups";

		/**
		 * Further groups of entries, each set off from the one before it by a separator and headed
		 * by its label where it has one.
		 *
		 * <p>
		 * The {@link #getCommandSources() sources} come first, these groups follow them, and the
		 * entries declared in {@link #getCommands()} close the menu. A group to be placed among the
		 * sources is written there as a {@link CommandGroupSource}. A group none of whose entries are
		 * currently available is left out together with its separator and heading, so a menu never
		 * opens on a dividing line with nothing beneath it.
		 * </p>
		 *
		 * <p>
		 * A group is addressed by its {@link CommandGroup#getId() ID}: a same-path overlay of the
		 * view names the ID of an existing group to add entries to it, or a new one to add a group.
		 * </p>
		 */
		@Name(GROUPS)
		@Key(CommandGroup.ID)
		@EntryTag("group")
		@TreeProperty
		List<CommandGroup> getGroups();

		/**
		 * A group of menu entries, separated from the groups around it.
		 */
		interface CommandGroup extends GroupCommands {

			/** Configuration name for {@link #getId()}. */
			String ID = "id";

			/** Configuration name for {@link #getLabel()}. */
			String LABEL = "label";

			/**
			 * The name by which the group is addressed, unique in the whole view, see
			 * {@link UIElement.Config#getId()}.
			 *
			 * <p>
			 * A module contributing to a menu defined elsewhere writes a same-path overlay of the
			 * view that names the group by this ID; the entries it lists there are added at the end
			 * of that group. A group without ID is anonymous: a fragment adds groups beside it, but
			 * cannot address the group itself.
			 * </p>
			 */
			@Name(ID)
			@Nullable
			@GlobalKey
			String getId();

			/**
			 * The heading shown above the group's entries; none when unset.
			 */
			@Name(LABEL)
			@Nullable
			ResKey getLabel();
		}

		/**
		 * The commands of a group of menu entries.
		 *
		 * @see CommandGroup
		 * @see CommandGroupSource
		 */
		interface GroupCommands extends ConfigurationItem {

			/** Configuration name for {@link #getCommands()}. */
			String COMMANDS = "commands";

			/**
			 * The commands offered as this group's entries.
			 *
			 * @implNote Keyed by {@link ViewCommand.Config#NAME} like the
			 *           {@link CommandCarrierElement.Config#getCommands() commands} of an element,
			 *           so that a same-path overlay addresses a named entry within its group. An
			 *           entry without name is anonymous and appended in order.
			 */
			@Name(COMMANDS)
			@Key(ViewCommand.Config.NAME)
			@DefaultContainer
			@EntryTag("command")
			@TreeProperty
			@Options(fun = AllInAppImplementations.class)
			List<ViewCommand.Config> getCommands();
		}

		/** Configuration name for {@link #getCommandSources()}. */
		String COMMAND_SOURCES = "command-sources";

		/**
		 * Sources of further entries, whose commands are not written in the view but derived at
		 * runtime.
		 *
		 * <p>
		 * Their entries come first in the menu, before the {@link #getGroups() groups} and the ones
		 * declared in {@link #getCommands()}, each source's in the order it supplies them. A
		 * {@link PageCommandSource page} shows the entries of its sources behind one row of the menu
		 * instead. A {@link CommandGroupSource command group} offers commands written in the view at
		 * its place among the sources.
		 * </p>
		 */
		@Name(COMMAND_SOURCES)
		@EntryTag("command-source")
		@Options(fun = AllInAppImplementations.class)
		@TreeProperty
		List<PolymorphicConfiguration<? extends ViewCommandSource>> getCommandSources();
	}

	private final Config _config;

	private final List<CommandGroupSource> _groups;

	private final List<ViewCommandSource> _commandSources;

	/**
	 * Creates a new {@link AbstractMenuElement}.
	 */
	protected AbstractMenuElement(InstantiationContext context, Config config) {
		super(context, config);
		_config = config;
		_groups = new ArrayList<>(config.getGroups().size());
		for (Config.CommandGroup groupConfig : config.getGroups()) {
			_groups.add(CommandGroupSource.create(context, groupConfig.getLabel(), groupConfig.getCommands()));
		}

		_commandSources = new ArrayList<>(config.getCommandSources().size());
		for (PolymorphicConfiguration<? extends ViewCommandSource> sourceConfig : config.getCommandSources()) {
			ViewCommandSource source = context.getInstance(sourceConfig);
			if (source != null) {
				_commandSources.add(source);
			}
		}
	}

	/**
	 * The gesture on the region built from this element's children that opens the menu.
	 */
	protected abstract MenuTrigger getTrigger();

	/**
	 * The subset of this element's command models to offer as menu entries.
	 *
	 * @param models
	 *        All command models built from the configuration.
	 */
	protected abstract List<CommandModel> menuCommands(List<ViewCommandModel> models);

	/**
	 * Creates the channels telling the commands of a menu what it was opened on, or answers
	 * {@code null} for a menu that is opened on itself instead of on an element of its content.
	 *
	 * <p>
	 * Called once for each control built.
	 * </p>
	 */
	protected ContextMenuChannels createTargetChannels() {
		return null;
	}

	/**
	 * Whether the region built from this element's children is hidden while the menu has no entry
	 * to offer.
	 *
	 * <p>
	 * An entry is offered exactly when the menu would show it: a command hidden by its
	 * executability rule is not, a visible but disabled one is. The region follows the state of its
	 * commands and shows again as soon as one of them is offered.
	 * </p>
	 *
	 * <p>
	 * The answer depends on what the region is: where the children serve only to open the menu,
	 * they have no purpose without entries; where they are content in their own right that also
	 * carries a menu, they stay.
	 * </p>
	 */
	protected abstract boolean hideWhileEmpty();

	@Override
	public IReactControl createControl(ViewContext outerContext) {
		ContextMenuOpener opener = outerContext.getContextMenuOpener();
		if (opener == null) {
			throw new IllegalStateException(
				"No ContextMenuOpener is available in the current context; "
					+ "a menu element must be nested inside a frame that provides one.");
		}

		ChannelRef inputRef = _config.getInput();
		ViewContext context;
		ViewChannel targetChannel;
		if (inputRef == null) {
			// The channel of this menu alone: the menu can be built again in the same context, and
			// several menus can stand side by side.
			targetChannel = new DefaultViewChannel(DEFAULT_TARGET_CHANNEL);
			context = outerContext.withLocalChannel(DEFAULT_TARGET_CHANNEL, targetChannel);
		} else {
			context = outerContext;
			targetChannel = context.resolveChannel(inputRef);
		}

		ContextMenuChannels targetChannels = createTargetChannels();
		if (targetChannels != null) {
			context = targetChannels.install(context);
		}

		List<ViewCommandModel> commandModels = buildCommandModels(context);

		ReactControl content = createRegionContent(context);

		Consumer<Object> setter = target -> targetChannel.set(target);
		Supplier<Object> targetSupplier = () -> targetChannel.get();

		// One contribution per group of entries, because the opener draws a separator between
		// contributions and heads each labelled one: each source is one (the sources of a page
		// are contributions of one page), each configured group is another, and the commands
		// written in the view close the menu. A group that currently
		// offers nothing is skipped along with its separator and heading. Headings are resolved
		// here, per rendering, in the language of the session being served.
		List<ContextMenuContribution> contributions =
			new ArrayList<>(1 + _groups.size() + _commandSources.size());
		List<ViewCommandModel> groupModels = new ArrayList<>();

		for (ViewCommandSource source : _commandSources) {
			if (source instanceof PageCommandSource pageSource) {
				// The sources of a page share one page, so the menu shows them behind one row.
				MenuPage page = new MenuPage(heading(pageSource.getLabel()), pageSource.getImage());
				for (ViewCommandSource inner : pageSource.getSources()) {
					contributions.add(new ContextMenuContribution(setter, commands(context, inner, groupModels),
						heading(inner.getLabel()), page));
				}
			} else {
				contributions.add(new ContextMenuContribution(setter, commands(context, source, groupModels),
					heading(source.getLabel())));
			}
		}

		for (CommandGroupSource group : _groups) {
			contributions.add(new ContextMenuContribution(setter, commands(context, group, groupModels),
				heading(group.getLabel())));
		}

		contributions.add(new ContextMenuContribution(setter, menuCommands(commandModels)));

		MenuRegionControl region = new MenuRegionControl(context, content, contributions, targetSupplier,
			opener, getTrigger(), identityHeader(context), targetChannels, hideWhileEmpty());
		region.setCssClass(_config.getCssClass());

		// Lazy attach on render, cleanup on dispose. The grouped entries are commands of this
		// element like the ungrouped ones, so their models follow the same lifecycle.
		List<ViewCommandModel> allModels = new ArrayList<>(commandModels);
		allModels.addAll(groupModels);
		registerLifecycle(context, allModels, region);

		if (inputRef == null) {
			// The default target channel is the menu's own; a configured input belongs to the view
			// declaring it.
			ObservingChannels.observeWhileDisplayed(region, List.of(targetChannel), context);
		}
		if (targetChannels != null) {
			ObservingChannels.observeWhileDisplayed(region, targetChannels.channels(), context);
		}

		return region;
	}

	/**
	 * The head of the menu, read when it opens, or {@code null} for a menu without one.
	 *
	 * <p>
	 * The supplier answers {@code null} while the name channel carries nothing.
	 * </p>
	 */
	private Supplier<MenuEntry> identityHeader(ViewContext context) {
		ChannelRef nameRef = _config.getIdentityName();
		if (nameRef == null) {
			return null;
		}
		ViewChannel name = context.resolveChannel(nameRef);
		ChannelRef loginRef = _config.getIdentityLogin();
		ViewChannel login = loginRef == null ? null : context.resolveChannel(loginRef);
		return () -> {
			String label = label(name.get());
			return label == null ? null : MenuEntry.identity(label, login == null ? null : label(login.get()));
		};
	}

	private static String label(Object value) {
		return ValueLabel.label(value);
	}

	/**
	 * The heading text for the given key in the language of the current session, or {@code null}
	 * for no key.
	 */
	private static String heading(ResKey label) {
		return label == null ? null : Resources.getInstance().getString(label);
	}

	/**
	 * The entries the given source contributes to the menu.
	 *
	 * <p>
	 * The commands of a {@link CommandGroupSource} are written in the view like the ones of this
	 * element: they are offered as {@link #menuCommands(List)} picks them, and their models are
	 * added to the given list, so that they follow their input while the menu is displayed.
	 * </p>
	 *
	 * @param groupModels
	 *        The models of written commands built so far; extended by the ones of the given source.
	 */
	private List<CommandModel> commands(ViewContext context, ViewCommandSource source,
			List<ViewCommandModel> groupModels) {
		if (source instanceof CommandGroupSource group) {
			List<ViewCommandModel> models = group.buildModels(context);
			groupModels.addAll(models);
			return menuCommands(models);
		}
		return source.getCommands(context);
	}

	/**
	 * The single control built from this element's children, which becomes the menu region.
	 *
	 * <p>
	 * Defaults to the standard combination of children, which stacks several of them in a column.
	 * </p>
	 */
	protected ReactControl createRegionContent(ViewContext context) {
		return createContent(context);
	}

	/**
	 * All command models, unfiltered - for a menu whose commands are declared on the element itself
	 * and are therefore menu entries by construction.
	 */
	protected static List<CommandModel> allCommands(List<ViewCommandModel> models) {
		return new ArrayList<>(models);
	}
}
