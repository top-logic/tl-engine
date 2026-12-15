/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.command;

import java.util.List;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.button.CommandModel;
import com.top_logic.layout.react.control.button.SimpleCommandModel;
import com.top_logic.layout.react.routing.RouteManager;
import com.top_logic.layout.view.StartPage;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.util.Resources;

/**
 * The command making the page the user is looking at the one they start on, as a switch that is on
 * while it is.
 *
 * <p>
 * Running it on a page that is not the start page remembers it, running it on the start page
 * forgets it again; the switch shows which of the two the page is in. Whether the page is the start
 * page is read each time the entry is shown, so it is right after the user navigated, too. A page
 * without an address of its own cannot be a start page and is not offered the switch.
 * </p>
 *
 * @see StartPage
 */
@InApp
public class StartPageCommands implements ViewCommandSource {

	/**
	 * Configuration for {@link StartPageCommands}.
	 */
	@TagName("start-page-commands")
	public interface Config extends ViewCommandSource.Config<StartPageCommands> {

		@Override
		@ClassDefault(StartPageCommands.class)
		Class<? extends StartPageCommands> getImplementationClass();
	}

	private final ResKey _label;

	/**
	 * Creates a new {@link StartPageCommands} from configuration.
	 */
	@CalledByReflection
	public StartPageCommands(InstantiationContext context, Config config) {
		_label = config.getLabel();
	}

	/**
	 * The configured heading; without one the switch stands for itself, without a heading.
	 */
	@Override
	public ResKey getLabel() {
		return _label;
	}

	@Override
	public List<CommandModel> getCommands(ViewContext context) {
		return List.of(SimpleCommandModel
			.create("startPage", Resources.getInstance().getString(I18NConstants.START_ON_THIS_PAGE),
				ctx -> toggle(currentUrl(ctx)))
			.setImage(Icons.START_PAGE)
			.setToggle(true)
			// Read on every display: the models outlive a navigation, since the menu is built once per
			// rendering of the element carrying it.
			.setVisible(() -> !StringServices.isEmpty(currentUrl(context)))
			.setActive(() -> {
				String current = currentUrl(context);
				return !StringServices.isEmpty(current) && current.equals(StartPage.get());
			}));
	}

	private static void toggle(String current) {
		if (StringServices.isEmpty(current)) {
			// Nothing identifies this page, so there is nothing to come back to.
			return;
		}
		StartPage.set(current.equals(StartPage.get()) ? null : current);
	}

	private static String currentUrl(ReactContext context) {
		RouteManager routes = context.getRouteManager();
		return routes == null ? null : routes.currentUrl();
	}
}
