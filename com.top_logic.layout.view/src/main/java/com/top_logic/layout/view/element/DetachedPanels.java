/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.element;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.basic.ThemeImage;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.button.ButtonDisplayMode;
import com.top_logic.layout.react.control.button.CommandModel;
import com.top_logic.layout.react.control.button.CommandPlacement;
import com.top_logic.layout.react.control.button.ReactButtonControl;
import com.top_logic.layout.react.control.button.SimpleCommandModel;
import com.top_logic.layout.react.control.common.BadgeDisplay;
import com.top_logic.layout.react.control.common.BadgeRole;
import com.top_logic.layout.react.control.overlay.ContextMenuContribution;
import com.top_logic.layout.react.control.overlay.ContextMenuOpener;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.command.CommandScope;
import com.top_logic.util.Resources;

/**
 * The panels (and other {@link ViewDetachment detachable elements}) of an application shell that
 * are shown in browser windows of their own.
 *
 * <p>
 * An {@code <app-shell>} puts this into the {@link ViewContext#getScope(Class) scope} of its
 * regions, a page without an app bar an {@link #unlisted()} one; a
 * {@link PanelElement.Config#getDetachable() detachable} panel offers to open in a window of its
 * own only where it finds one. While panels are detached, the shell's app bar offers
 * a button with their number, whose menu lists them: an entry brings the window of a panel to the
 * front, or the panel back to its place. An entry vanishes from the open menu when its panel is back,
 * and the menu closes with the last one.
 * </p>
 *
 * <p>
 * Detached panels are not stored: a newly built view shows all panels in place.
 * </p>
 */
public class DetachedPanels {

	/** Icon of the app-bar button listing the detached panels. */
	private static final ThemeImage ICON = ThemeImage.icon("css:fa-solid fa-window-restore");

	/** Icon of a menu entry bringing the window of a panel to the front. */
	private static final ThemeImage FOCUS_ICON = ThemeImage.icon("css:fa-solid fa-arrow-up-right-from-square");

	/** Icon of a menu entry bringing a panel back to its place. */
	private static final ThemeImage DOCK_ICON = ThemeImage.icon("css:fa-solid fa-arrow-right-to-bracket");

	private final CommandScope _commandScope;

	private final List<ViewDetachment> _detached = new ArrayList<>();

	private final ListCommand _command = new ListCommand();

	/**
	 * Creates a {@link DetachedPanels}.
	 *
	 * @param commandScope
	 *        The scope whose commands the app bar of the shell shows, where the button listing the
	 *        detached panels is offered while there are any; {@code null} for none.
	 */
	public DetachedPanels(CommandScope commandScope) {
		_commandScope = commandScope;
	}

	/**
	 * Detached elements of a page without an app bar, such as a view in a tab of the classic
	 * layout: an element may leave for a window of its own, and the window itself is the only way
	 * back.
	 */
	public static DetachedPanels unlisted() {
		return new DetachedPanels(null);
	}

	/**
	 * The panels shown in windows of their own, in the order they were detached.
	 */
	public List<ViewDetachment> getDetached() {
		return List.copyOf(_detached);
	}

	/**
	 * Records that the given panel is shown in a window of its own.
	 */
	void add(ViewDetachment panel) {
		if (_detached.contains(panel)) {
			return;
		}
		_detached.add(panel);
		if (_detached.size() == 1 && _commandScope != null) {
			_commandScope.addCommand(_command);
		}
		_command.fireStateChanged();
	}

	/**
	 * Records that the given panel is back in its place.
	 */
	void remove(ViewDetachment panel) {
		if (!_detached.remove(panel)) {
			return;
		}
		if (_detached.isEmpty() && _commandScope != null) {
			_commandScope.removeCommand(_command);
		}
		_command.fireStateChanged();
		_command.updateMenu();
	}

	/**
	 * Shows the new title of the given panel in the open menu.
	 */
	void titleChanged(ViewDetachment panel) {
		if (_detached.contains(panel)) {
			_command.updateMenu();
		}
	}

	/**
	 * The app-bar button listing the detached panels, offered while there are any.
	 */
	private final class ListCommand implements CommandModel {

		private final List<Runnable> _listeners = new ArrayList<>();

		/**
		 * The ID of the button last created for this command, at which the menu opens.
		 */
		private String _anchorId;

		/** The commands of the open menu, each with the panel it acts on; empty while none is open. */
		private Map<SimpleCommandModel, ViewDetachment> _entries = Map.of();

		@Override
		public String getName() {
			return "detachedPanels";
		}

		@Override
		public String getLabel() {
			return Resources.getInstance().getString(I18NConstants.DETACHED_PANELS);
		}

		@Override
		public String getTooltip() {
			return Resources.getInstance().getString(I18NConstants.DETACHED_PANELS_TOOLTIP);
		}

		@Override
		public ThemeImage getImage() {
			return ICON;
		}

		@Override
		public ButtonDisplayMode getDisplayMode() {
			return ButtonDisplayMode.ICON_ONLY;
		}

		@Override
		public BadgeDisplay getBadge() {
			int count = _detached.size();
			if (count == 0) {
				return null;
			}
			// A plain count: it is read after the label of the button.
			return new BadgeDisplay(Integer.toString(count), false, BadgeRole.BRAND, null);
		}

		@Override
		public boolean isExecutable() {
			return !_detached.isEmpty();
		}

		@Override
		public boolean isVisible() {
			return !_detached.isEmpty();
		}

		@Override
		public CommandPlacement getPlacement() {
			return CommandPlacement.TOOLBAR;
		}

		@Override
		public ReactButtonControl createButton(ReactContext context) {
			ReactButtonControl button = CommandModel.super.createButton(context);
			_anchorId = button.getID();
			return button;
		}

		@Override
		public void perform(ReactContext context) {
			ContextMenuOpener opener = context.getContextMenuOpener();
			if (opener == null || _detached.isEmpty()) {
				return;
			}
			List<SimpleCommandModel> focus = new ArrayList<>();
			List<SimpleCommandModel> dock = new ArrayList<>();
			Map<SimpleCommandModel, ViewDetachment> entries = new LinkedHashMap<>();
			int n = 0;
			for (ViewDetachment panel : _detached) {
				String title = panel.getTitle();
				SimpleCommandModel focusEntry =
					SimpleCommandModel.create("focus" + n, title, ctx -> panel.focus())
						.setVisible(() -> _detached.contains(panel))
						.setImage(FOCUS_ICON);
				SimpleCommandModel dockEntry = SimpleCommandModel.create("dock" + n, title, ctx -> panel.dock())
					.setVisible(() -> _detached.contains(panel))
					.setImage(DOCK_ICON);
				focus.add(focusEntry);
				dock.add(dockEntry);
				entries.put(focusEntry, panel);
				entries.put(dockEntry, panel);
				n++;
			}
			List<ContextMenuOpener.Targeted> contributions = List.of(
				new ContextMenuOpener.Targeted(new ContextMenuContribution(target -> {
					// The entries act on their panel, not on a target.
				}, focus), null),
				new ContextMenuOpener.Targeted(new ContextMenuContribution(target -> {
					// The entries act on their panel, not on a target.
				}, dock, label(I18NConstants.DETACHED_PANELS_DOCK)), null));
			if (opener.open(_anchorId, contributions, () -> _entries = Map.of())) {
				_entries = entries;
			}
		}

		/**
		 * Brings the open menu in line with the panels: an entry shows the current title of its panel,
		 * the entries of a panel that is back in its place vanish.
		 */
		void updateMenu() {
			_entries.forEach((entry, panel) -> {
				if (_detached.contains(panel)) {
					entry.setLabel(panel.getTitle());
				}
				entry.fireStateChanged();
			});
		}

		private String label(ResKey key) {
			return Resources.getInstance().getString(key);
		}

		@Override
		public void addStateChangeListener(Runnable listener) {
			_listeners.add(listener);
		}

		@Override
		public void removeStateChangeListener(Runnable listener) {
			_listeners.remove(listener);
		}

		void fireStateChanged() {
			for (Runnable listener : List.copyOf(_listeners)) {
				listener.run();
			}
		}
	}

}
