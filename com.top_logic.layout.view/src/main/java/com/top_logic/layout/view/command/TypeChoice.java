/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.command;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Consumer;

import com.top_logic.layout.LabelComparator;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.button.CommandModel;
import com.top_logic.layout.react.control.button.SimpleCommandModel;
import com.top_logic.layout.react.control.overlay.ContextMenuOpener;
import com.top_logic.model.TLClass;

/**
 * The menu asking the user which type of object to create.
 *
 * <p>
 * The menu lists the types by their labels in alphabetical order, placed at the button the creating
 * command was triggered from, see {@link ContextMenuOpener#openChoice(List, String, Runnable)}.
 * </p>
 */
public final class TypeChoice {

	private TypeChoice() {
		// Static utility.
	}

	/**
	 * Opens the menu.
	 *
	 * @param context
	 *        The context of the creating command.
	 * @param types
	 *        The types to choose from.
	 * @param fallbackAnchorId
	 *        The ID of the client-side element the menu is placed at when the command was not
	 *        triggered from an element, {@code null} for none.
	 * @param chosen
	 *        Receives the chosen type.
	 * @param dismissed
	 *        Told when the menu closes without a choice. May be {@code null}.
	 * @return Whether the menu is shown; {@code false} if there is no type to choose from, or the
	 *         context displays no menus.
	 */
	public static boolean open(ReactContext context, Collection<TLClass> types, String fallbackAnchorId,
			Consumer<TLClass> chosen, Runnable dismissed) {
		ContextMenuOpener opener = context.getContextMenuOpener();
		if (opener == null) {
			return false;
		}
		List<TLClass> sorted = new ArrayList<>(types);
		sorted.sort(LabelComparator.newCachingInstance(MetaLabelProvider.INSTANCE));
		List<CommandModel> choices = new ArrayList<>(sorted.size());
		for (TLClass type : sorted) {
			choices.add(SimpleCommandModel.create(null, MetaLabelProvider.INSTANCE.getLabel(type),
				ctx -> chosen.accept(type)));
		}
		return opener.openChoice(choices, fallbackAnchorId, dismissed);
	}

}
