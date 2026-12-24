/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.element;

import java.util.ArrayList;
import java.util.List;

import com.top_logic.basic.StringServices;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.layout.react.control.button.CommandModel;
import com.top_logic.layout.react.control.button.CommandPlacement;
import com.top_logic.layout.react.control.overlay.ContextMenuContribution;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.command.ContextMenuChannels;
import com.top_logic.layout.view.command.MenuTrigger;
import com.top_logic.layout.view.command.ViewCommandModel;

/**
 * A menu over this element's children that opens on right-click.
 *
 * <p>
 * Commands declared inside a {@code <context-menu>} element with
 * {@link CommandPlacement#CONTEXT_MENU placement="CONTEXT_MENU"} are collected into a single
 * {@link ContextMenuContribution} bound to an implicit
 * {@link AbstractMenuElement#DEFAULT_TARGET_CHANNEL} channel (or to the channel referenced via the
 * optional {@code input} attribute). The children are the region the user right-clicks, and they
 * may carry commands of their own placements, which is why only the context-menu ones become
 * entries.
 * </p>
 *
 * <p>
 * The menu tells its commands what it was opened on through two channels of its own: the
 * {@link Config#getTargetChannel() target channel} holds the objects the menu acts on, the
 * {@link Config#getClickedChannel() clicked channel} the object of the very element the user asked
 * the menu for. A command reads them through its {@code inputs}:
 * </p>
 *
 * <pre>
 * &lt;context-menu target-channel="targets"&gt;
 *    &lt;commands&gt;
 *       &lt;generic-command name="delete" inputs="targets" placement="CONTEXT_MENU"&gt;...&lt;/generic-command&gt;
 *    &lt;/commands&gt;
 *    &lt;table selection="selected"&gt;...&lt;/table&gt;
 * &lt;/context-menu&gt;
 * </pre>
 *
 * <p>
 * Opening the menu never changes the selection; the element it was opened on is marked while it is
 * open.
 * </p>
 *
 * @see MenuElement
 */
@InApp
public class ContextMenuElement extends AbstractMenuElement {

	/**
	 * Configuration for {@link ContextMenuElement}.
	 */
	@TagName("context-menu")
	public interface Config extends AbstractMenuElement.Config {

		/** Configuration name for {@link #getTargetChannel()}. */
		String TARGET_CHANNEL = "target-channel";

		/** Configuration name for {@link #getClickedChannel()}. */
		String CLICKED_CHANNEL = "clicked-channel";

		/**
		 * Name of the channel holding the objects the menu acts on.
		 *
		 * <p>
		 * Registered by the menu and visible within it only. A menu opened on a selected element acts
		 * on the whole selection, a menu opened on an element outside the selection on that element
		 * alone. The value has the form of the selection of the table or tree: a single object as
		 * itself, several as a set. It is empty when the menu was opened on no element, such as the
		 * empty area below the rows, the header of a table or the header of a group.
		 * </p>
		 *
		 * <p>
		 * Without a name, the menu has no such channel.
		 * </p>
		 */
		@Name(TARGET_CHANNEL)
		@Nullable
		String getTargetChannel();

		/**
		 * Name of the channel holding the object of the element the menu was opened on.
		 *
		 * <p>
		 * Registered by the menu and visible within it only. The value is a single object, also when
		 * its element is one of several selected ones; for a tree, it is the object the node displays.
		 * It is empty when the menu was opened on no element.
		 * </p>
		 *
		 * <p>
		 * Without a name, the menu has no such channel.
		 * </p>
		 */
		@Name(CLICKED_CHANNEL)
		@Nullable
		String getClickedChannel();

		@Override
		@ClassDefault(ContextMenuElement.class)
		Class<? extends UIElement> getImplementationClass();
	}

	private final String _targetChannel;

	private final String _clickedChannel;

	/**
	 * Creates a new {@link ContextMenuElement}.
	 */
	public ContextMenuElement(InstantiationContext context, Config config) {
		super(context, config);

		_targetChannel = StringServices.nonEmpty(config.getTargetChannel());
		_clickedChannel = StringServices.nonEmpty(config.getClickedChannel());
		if (_targetChannel != null && _targetChannel.equals(_clickedChannel)) {
			context.error("The attributes '" + Config.TARGET_CHANNEL + "' and '" + Config.CLICKED_CHANNEL
				+ "' of a <context-menu> must name different channels, but both name '" + _targetChannel + "'.");
		}
	}

	@Override
	protected ContextMenuChannels createTargetChannels() {
		return new ContextMenuChannels(_targetChannel, _clickedChannel);
	}

	@Override
	protected MenuTrigger getTrigger() {
		return MenuTrigger.CONTEXT_MENU;
	}

	/**
	 * The children are content in their own right that merely carries a menu, so they stay
	 * displayed whether or not the menu currently has an entry.
	 */
	@Override
	protected boolean hideWhileEmpty() {
		return false;
	}

	@Override
	protected List<CommandModel> menuCommands(List<ViewCommandModel> models) {
		List<CommandModel> result = new ArrayList<>();
		for (ViewCommandModel model : models) {
			if (model.getPlacement() == CommandPlacement.CONTEXT_MENU) {
				result.add(model);
			}
		}
		return result;
	}
}
