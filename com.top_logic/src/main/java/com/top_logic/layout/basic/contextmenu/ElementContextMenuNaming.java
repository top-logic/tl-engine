/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.basic.contextmenu;

import java.util.ArrayList;
import java.util.List;

import com.top_logic.basic.col.Maybe;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.basic.ActivateCommand;
import com.top_logic.layout.basic.CommandModel;
import com.top_logic.layout.basic.CommandModelAdapter;
import com.top_logic.layout.basic.contextmenu.menu.Menu;
import com.top_logic.layout.form.popupmenu.PopupCommandNaming;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.layout.scripting.recorder.ScriptingRecorder;
import com.top_logic.layout.scripting.recorder.ref.GlobalModelNamingScheme;
import com.top_logic.layout.scripting.recorder.ref.ModelName;
import com.top_logic.layout.scripting.recorder.ref.ModelNamingScheme;
import com.top_logic.layout.scripting.recorder.ref.ModelResolver;
import com.top_logic.layout.scripting.runtime.ActionContext;
import com.top_logic.layout.scripting.runtime.action.ApplicationAssertions;
import com.top_logic.tool.boundsec.HandlerResult;

/**
 * {@link ModelNamingScheme} identifying the context menu of an element of a view by the view and the
 * element.
 * 
 * <p>
 * Resolving the name creates the menu in the same way as opening it in the user interface. It offers
 * only entries that are visible for the user, and an entry that is not executable for the user fails
 * when being executed.
 * </p>
 * 
 * @see PopupCommandNaming
 */
public class ElementContextMenuNaming
		extends GlobalModelNamingScheme<ElementContextMenu, ElementContextMenuNaming.ContextMenuName> {

	/**
	 * {@link ModelName} of an {@link ElementContextMenu}.
	 */
	public interface ContextMenuName extends ModelName {

		/** Configuration name of {@link #getView()}. */
		String VIEW = "view";

		/** Configuration name of {@link #getElement()}. */
		String ELEMENT = "element";

		/**
		 * The table or tree displaying the element.
		 */
		@Name(VIEW)
		ModelName getView();

		/** @see #getView() */
		void setView(ModelName value);

		/**
		 * The table row or tree node on which the context menu is opened.
		 * 
		 * @implNote The name is resolved in the context of the {@link #getView()}.
		 */
		@Name(ELEMENT)
		ModelName getElement();

		/** @see #getElement() */
		void setElement(ModelName value);

	}

	/**
	 * Creates an {@link ElementContextMenuNaming}.
	 */
	public ElementContextMenuNaming() {
		super(ElementContextMenu.class, ContextMenuName.class);
	}

	@Override
	public Maybe<ContextMenuName> buildName(ElementContextMenu model) {
		ElementContextMenuOwner owner = model.getOwner();
		Object element = model.getElement();
		if (element == null || ScriptingRecorder.mustNotRecord(owner)) {
			return Maybe.none();
		}
		Maybe<? extends ModelName> viewName = ModelResolver.buildModelNameIfAvailable(owner);
		if (!viewName.hasValue()) {
			return Maybe.none();
		}
		Maybe<? extends ModelName> elementName = ModelResolver.buildModelNameIfAvailable(owner, element);
		if (!elementName.hasValue()) {
			return Maybe.none();
		}

		ContextMenuName name = createName();
		name.setView(viewName.get());
		name.setElement(elementName.get());
		return Maybe.some(name);
	}

	@Override
	public ElementContextMenu locateModel(ActionContext context, ContextMenuName name) {
		Object view = context.resolve(name.getView());
		if (!(view instanceof ElementContextMenuOwner owner)) {
			throw ApplicationAssertions.fail(name, "Not a view with context menus: " + view);
		}
		Object element = context.resolve(name.getElement(), owner);
		if (element == null) {
			throw ApplicationAssertions.fail(name,
				"The element whose context menu should be opened does not exist: " + name.getElement());
		}
		if (!owner.containsElement(element)) {
			throw ApplicationAssertions.fail(name,
				"The view has no element to open the context menu for: " + label(element)
					+ ". In a table, a row below a collapsed one must be expanded first.");
		}
		Menu menu = owner.hasContextMenu(element) ? owner.createContextMenu(element) : null;
		if (menu == null) {
			throw ApplicationAssertions.fail(name, "The element has no context menu: " + label(element));
		}
		return new ElementContextMenu(userEntries(menu), owner, element);
	}

	private static String label(Object element) {
		return MetaLabelProvider.INSTANCE.getLabel(element);
	}

	/**
	 * The entries of the given menu that are accessible for the user.
	 */
	private static Menu userEntries(Menu menu) {
		List<CommandModel> entries = new ArrayList<>();
		for (CommandModel entry : menu.buttons()) {
			if (entry.isVisible()) {
				entries.add(new UserEntry(entry));
			}
		}
		return Menu.create(entries.toArray(CommandModel[]::new));
	}

	/**
	 * Menu entry that can only be executed, if its button could be pressed.
	 */
	private static class UserEntry extends CommandModelAdapter {

		UserEntry(CommandModel impl) {
			super(impl);
		}

		@Override
		public HandlerResult executeCommand(DisplayContext context) {
			if (isVisible() && isExecutable()) {
				return super.executeCommand(context);
			}
			return ActivateCommand.notExecutable(this);
		}

	}

}
