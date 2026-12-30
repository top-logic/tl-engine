/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.overlay;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.CommandErrors;
import com.top_logic.layout.react.control.ReactCommandHandler;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.button.ButtonTone;
import com.top_logic.layout.react.control.button.CommandIds;
import com.top_logic.layout.react.control.button.CommandModel;
import com.top_logic.layout.react.control.upload.FileChooserDisplay;
import com.top_logic.layout.react.state.MenuState;
import com.top_logic.layout.react.state.MenuState.EntryType;
import com.top_logic.tool.execution.ExecutableState;

/**
 * Popup menu triggered by an anchor element.
 *
 * <p>
 * Positioned below the anchor via {@code getBoundingClientRect()} with fixed positioning. Flips if
 * near screen edge. Keyboard navigation: {@code ArrowUp}/{@code ArrowDown}, Enter, Escape. Closes
 * on outside click.
 * </p>
 */
public class ReactMenuControl extends ReactControl {

	private static final String REACT_MODULE = "TLMenu";

	/** The {@link ReactCommandHandler} that selects a menu item. */
	public static final String SELECT_ITEM_COMMAND = "selectItem";

	private Consumer<String> _selectHandler;

	private Runnable _closeHandler;

	private List<MenuEntry> _entries = List.of();

	/**
	 * Creates a popup menu.
	 *
	 * @param anchorId
	 *        the ID of the anchor DOM element
	 * @param items
	 *        the menu items
	 * @param selectHandler
	 *        called with the item ID when an item is selected, see
	 *        {@link #setSelectHandler(Consumer)}
	 * @param closeHandler
	 *        called when the menu is closed
	 */
	public ReactMenuControl(ReactContext context, String anchorId, List<MenuEntry> items,
			Consumer<String> selectHandler, Runnable closeHandler) {
		super(context, null, REACT_MODULE);
		_selectHandler = selectHandler;
		_closeHandler = closeHandler;
		setAnchorId(anchorId);
		close();
		updateItems(items);
	}

	/**
	 * Updates the menu items.
	 */
	public void updateItems(List<MenuEntry> items) {
		_entries = List.copyOf(items);
		List<Map<String, Object>> itemList = new ArrayList<>();
		for (MenuEntry entry : items) {
			Map<String, Object> map = new HashMap<>();
			map.put(MenuState.Entry.TYPE__PROP, entry.type().protocolName());
			if (entry.page() != null) {
				map.put(MenuState.Entry.PAGE__PROP, entry.page());
			}
			if (entry.type() == EntryType.HEADER) {
				map.put(MenuState.Entry.LABEL__PROP, entry.label());
			} else if (entry.type() == EntryType.IDENTITY) {
				map.put(MenuState.Entry.LABEL__PROP, entry.label());
				if (entry.value() != null && !entry.value().isEmpty() && !entry.value().equals(entry.label())) {
					map.put(MenuState.Entry.VALUE__PROP, entry.value());
				}
			} else if (entry.type() == EntryType.PAGE) {
				map.put(MenuState.Entry.ID__PROP, entry.id());
				map.put(MenuState.Entry.LABEL__PROP, entry.label());
				if (entry.icon() != null) {
					map.put(MenuState.Entry.ICON__PROP, entry.icon());
				}
				if (entry.value() != null && !entry.value().isEmpty()) {
					map.put(MenuState.Entry.VALUE__PROP, entry.value());
				}
			} else if (entry.type() == EntryType.ITEM) {
				map.put(MenuState.Entry.ID__PROP, entry.id());
				map.put(MenuState.Entry.LABEL__PROP, entry.label());
				if (entry.icon() != null) {
					map.put(MenuState.Entry.ICON__PROP, entry.icon());
				}
				if (entry.disabled()) {
					map.put(MenuState.Entry.DISABLED__PROP, true);
				}
				if (entry.tooltip() != null && !entry.tooltip().isEmpty()) {
					map.put(MenuState.Entry.TOOLTIP__PROP, entry.tooltip());
				}
				if (entry.active()) {
					map.put(MenuState.Entry.ACTIVE__PROP, true);
				}
				if (entry.toggle()) {
					map.put(MenuState.Entry.TOGGLE__PROP, true);
				}
				if (entry.fileChooser() != null) {
					map.put(MenuState.Entry.FILE_CHOOSER__PROP, entry.fileChooser().toState());
				}
				if (entry.commandId() != null) {
					map.put(MenuState.Entry.COMMAND_ID__PROP, entry.commandId());
				}
				if (entry.cssClasses() != null) {
					map.put(MenuState.Entry.CSS_CLASSES__PROP, entry.cssClasses());
				}
				if (entry.tone() != ButtonTone.DEFAULT) {
					map.put(MenuState.Entry.TONE__PROP, entry.tone().getExternalName());
				}
				if (entry.description() != null && !entry.description().isEmpty()) {
					map.put(MenuState.Entry.DESCRIPTION__PROP, entry.description());
					// Sent only where it differs: most descriptions read the same in both appearances.
					if (entry.descriptionDark() != null && !entry.descriptionDark().equals(entry.description())) {
						map.put(MenuState.Entry.DESCRIPTION_DARK__PROP, entry.descriptionDark());
					}
				}
			}
			itemList.add(map);
		}
		putState(MenuState.ITEMS__PROP, itemList);
	}

	/**
	 * Sets the anchor element ID for positioning.
	 */
	public void setAnchorId(String anchorId) {
		putState(MenuState.ANCHOR_ID__PROP, anchorId);
	}

	/**
	 * Opens the menu.
	 */
	public void open() {
		putState(MenuState.OPEN__PROP, true);
	}

	/**
	 * Opens the menu at the given viewport pixel coordinates.
	 *
	 * <p>
	 * Clears any previously set anchor element and positions the popup absolutely at {@code (x, y)}.
	 * </p>
	 */
	public void open(int x, int y) {
		putState(MenuState.ANCHOR_ID__PROP, null);
		putState(MenuState.ANCHOR_X__PROP, x);
		putState(MenuState.ANCHOR_Y__PROP, y);
		putState(MenuState.OPEN__PROP, true);
	}

	/**
	 * Sets the handler invoked when a menu item is selected.
	 *
	 * <p>
	 * The handler receives the item ID and performs what the selection does. A failure it throws -
	 * that of the command the entry stands for, a refusal included - is reported as the failure of
	 * the selection.
	 * </p>
	 */
	public void setSelectHandler(Consumer<String> selectHandler) {
		_selectHandler = selectHandler;
	}

	/**
	 * Sets the handler invoked when the menu is closed without selection.
	 */
	public void setCloseHandler(Runnable closeHandler) {
		_closeHandler = closeHandler;
	}

	/**
	 * Closes the menu.
	 */
	public void close() {
		putState(MenuState.OPEN__PROP, false);
	}

	/**
	 * A single entry in the popup menu.
	 *
	 * @param type
	 *        The entry type, one of {@link EntryType#ITEM}, {@link EntryType#SEPARATOR},
	 *        {@link EntryType#HEADER}, {@link EntryType#PAGE} and {@link EntryType#IDENTITY}.
	 * @param id
	 *        The item identifier ({@code null} for separators and headers).
	 * @param label
	 *        The display label ({@code null} for separators); the title of a {@link EntryType#PAGE
	 *        page}, the name of an {@link EntryType#IDENTITY identity}.
	 * @param icon
	 *        An optional CSS icon class, or {@code null}.
	 * @param state
	 *        Whether the item is offered for selection; an item that is not
	 *        {@link ExecutableState#isExecutable() executable} is displayed as {@link #disabled()
	 *        disabled}, and selecting it is refused with this state, whose
	 *        {@link ExecutableState#getI18NReasonKey() reason} tells the user why.
	 * @param cssClasses
	 *        Additional CSS classes for the entry, separated by spaces, or {@code null}.
	 * @param active
	 *        Whether the effect of the command this entry renders is currently in force, so that
	 *        the entry is marked as the chosen one among its alternatives.
	 * @param toggle
	 *        Whether the entry switches a setting on and off, so that it is drawn as a switch whose
	 *        position is {@code active}.
	 * @param tone
	 *        The kind of action the command this entry renders stands for; a
	 *        {@link ButtonTone#DANGER destructive} entry is drawn as such. Never {@code null}.
	 * @param tooltip
	 *        The text explaining the entry - for a {@link #disabled() disabled} one the reason it
	 *        cannot be selected -, or {@code null} for nothing to explain.
	 * @param page
	 *        The {@link #id() ID} of the {@link EntryType#PAGE page} this entry is shown on, or
	 *        {@code null} for the first level of the menu.
	 * @param value
	 *        The choice in force on a {@link EntryType#PAGE page}, the login name of an
	 *        {@link EntryType#IDENTITY identity}, or {@code null} for none.
	 * @param description
	 *        The second line under the label of an item, or {@code null} for none.
	 * @param descriptionDark
	 *        The second line while the operating system prefers a dark appearance, or {@code null}
	 *        for the same as {@link #description()}.
	 * @param fileChooser
	 *        The file chooser opened when the entry is chosen, for an entry whose command uploads
	 *        files, or {@code null} for none.
	 * @param commandId
	 *        The {@link CommandIds#idOf(CommandModel) ID} of the command the entry runs, by which the
	 *        client recognizes it at its other places, or {@code null} for an entry that is none.
	 */
	public record MenuEntry(EntryType type, String id, String label, String icon, ExecutableState state,
			String cssClasses, boolean active, boolean toggle, ButtonTone tone, String tooltip, String page,
			String value, String description, String descriptionDark, FileChooserDisplay fileChooser,
			String commandId) {

		/**
		 * Creates a {@link MenuEntry}.
		 */
		public MenuEntry {
			Objects.requireNonNull(tone, "tone");
		}

		/**
		 * Creates a {@link MenuEntry} without description.
		 */
		public MenuEntry(EntryType type, String id, String label, String icon, ExecutableState state,
				String cssClasses, boolean active, boolean toggle, ButtonTone tone, String tooltip, String page,
				String value) {
			this(type, id, label, icon, state, cssClasses, active, toggle, tone, tooltip, page, value, null, null,
				null, null);
		}

		/**
		 * Creates a {@link MenuEntry} on the first level of the menu.
		 */
		public MenuEntry(EntryType type, String id, String label, String icon, ExecutableState state,
				String cssClasses, boolean active, boolean toggle, ButtonTone tone, String tooltip) {
			this(type, id, label, icon, state, cssClasses, active, toggle, tone, tooltip, null, null);
		}

		/**
		 * Creates a {@link MenuEntry} without tooltip.
		 */
		public MenuEntry(EntryType type, String id, String label, String icon, ExecutableState state,
				String cssClasses, boolean active, boolean toggle, ButtonTone tone) {
			this(type, id, label, icon, state, cssClasses, active, toggle, tone, null);
		}

		/**
		 * Whether the item is displayed as disabled, see {@link #state()}.
		 */
		public boolean disabled() {
			return !state.isExecutable();
		}

		/**
		 * Creates a simple menu item.
		 */
		public static MenuEntry item(String id, String label) {
			return item(id, label, null);
		}

		/**
		 * Creates a menu item with an icon.
		 */
		public static MenuEntry item(String id, String label, String icon) {
			return item(id, label, icon, false);
		}

		/**
		 * Creates a menu item with an icon and an explicit disabled state.
		 */
		public static MenuEntry item(String id, String label, String icon, boolean disabled) {
			return item(id, label, icon, disabled ? ExecutableState.NOT_EXEC_DISABLED : ExecutableState.EXECUTABLE,
				null, false);
		}

		/**
		 * Creates a menu item for an ordinary command in the given {@link MenuEntry#state() state},
		 * carrying additional CSS classes, marked as {@link MenuEntry#active() active} when its
		 * command is the one in force.
		 */
		public static MenuEntry item(String id, String label, String icon, ExecutableState state,
				String cssClasses, boolean active) {
			return item(id, label, icon, state, cssClasses, active, ButtonTone.DEFAULT);
		}

		/**
		 * Creates a menu item for a command of the given {@link MenuEntry#tone() tone}, see
		 * {@link #item(String, String, String, ExecutableState, String, boolean)}.
		 */
		public static MenuEntry item(String id, String label, String icon, ExecutableState state,
				String cssClasses, boolean active, ButtonTone tone) {
			return item(id, label, icon, state, cssClasses, active, false, tone, null);
		}

		/**
		 * Creates a menu item for a command that may be a {@link MenuEntry#toggle() toggle}, see
		 * {@link #item(String, String, String, ExecutableState, String, boolean, ButtonTone)}.
		 */
		public static MenuEntry item(String id, String label, String icon, ExecutableState state,
				String cssClasses, boolean active, boolean toggle, ButtonTone tone) {
			return item(id, label, icon, state, cssClasses, active, toggle, tone, null);
		}

		/**
		 * Creates a menu item for a command explained by the given {@link MenuEntry#tooltip()
		 * tooltip}, see {@link #item(String, String, String, ExecutableState, String, boolean,
		 * ButtonTone)}.
		 */
		public static MenuEntry item(String id, String label, String icon, ExecutableState state,
				String cssClasses, boolean active, ButtonTone tone, String tooltip) {
			return item(id, label, icon, state, cssClasses, active, false, tone, tooltip);
		}

		/**
		 * Creates a menu item for a command that may be a {@link MenuEntry#toggle() toggle} and may
		 * be explained by a {@link MenuEntry#tooltip() tooltip}.
		 */
		public static MenuEntry item(String id, String label, String icon, ExecutableState state,
				String cssClasses, boolean active, boolean toggle, ButtonTone tone, String tooltip) {
			return new MenuEntry(EntryType.ITEM, id, label, icon, state, cssClasses, active, toggle, tone, tooltip);
		}

		/**
		 * Creates a separator.
		 */
		public static MenuEntry separator() {
			return new MenuEntry(EntryType.SEPARATOR, null, null, null, ExecutableState.EXECUTABLE, null, false,
				false, ButtonTone.DEFAULT);
		}

		/**
		 * Creates a row that opens a page of the menu.
		 *
		 * @param id
		 *        The ID the entries of the page name in their {@link #page()}.
		 * @param label
		 *        The title of the page.
		 * @param icon
		 *        The encoded icon of the row, or {@code null} for none.
		 * @param value
		 *        The choice in force on the page, or {@code null} for none.
		 */
		public static MenuEntry page(String id, String label, String icon, String value) {
			return new MenuEntry(EntryType.PAGE, id, label, icon, ExecutableState.EXECUTABLE, null, false, false,
				ButtonTone.DEFAULT, null, null, value);
		}

		/**
		 * Whether choosing this entry leaves the menu open: a {@link #toggle() switch}, and every entry
		 * on a {@link EntryType#PAGE page}, which carries only choices - the menu stays on the page, and
		 * the choice in force follows.
		 */
		public boolean keepsMenuOpen() {
			return toggle || page != null;
		}

		/**
		 * A copy of this entry shown on the {@link EntryType#PAGE page} with the given ID.
		 */
		public MenuEntry onPage(String pageId) {
			return new MenuEntry(type, id, label, icon, state, cssClasses, active, toggle, tone, tooltip, pageId,
				value, description, descriptionDark, fileChooser, commandId);
		}

		/**
		 * A copy of this entry that opens the given {@link #fileChooser() file chooser}.
		 */
		public MenuEntry withFileChooser(FileChooserDisplay chooser) {
			return new MenuEntry(type, id, label, icon, state, cssClasses, active, toggle, tone, tooltip, page,
				value, description, descriptionDark, chooser, commandId);
		}

		/**
		 * A copy of this entry with a second line under its label.
		 *
		 * @param light
		 *        The {@link #description()}.
		 * @param dark
		 *        The {@link #descriptionDark()}, or {@code null} for the same.
		 */
		public MenuEntry withDescription(String light, String dark) {
			return new MenuEntry(type, id, label, icon, state, cssClasses, active, toggle, tone, tooltip, page,
				value, light, dark, fileChooser, commandId);
		}

		/**
		 * A copy of this entry that runs the command with the given {@link #commandId() ID}.
		 */
		public MenuEntry withCommandId(String id) {
			return new MenuEntry(type, this.id, label, icon, state, cssClasses, active, toggle, tone, tooltip, page,
				value, description, descriptionDark, fileChooser, id);
		}

		/**
		 * Creates the head of a menu: who is logged in. It cannot be selected or focused.
		 *
		 * @param name
		 *        The name shown, the label of the entry.
		 * @param login
		 *        The login name, shown under the name; {@code null} or the name itself for none.
		 */
		public static MenuEntry identity(String name, String login) {
			return new MenuEntry(EntryType.IDENTITY, null, name, null, ExecutableState.EXECUTABLE, null, false,
				false, ButtonTone.DEFAULT, null, null, login);
		}

		/**
		 * Creates a header: a caption naming the entries that follow it, which cannot be selected
		 * or focused.
		 */
		public static MenuEntry header(String label) {
			return new MenuEntry(EntryType.HEADER, null, label, null, ExecutableState.EXECUTABLE, null, false,
				false, ButtonTone.DEFAULT);
		}
	}

	/**
	 * Whether the menu is open.
	 */
	public boolean isOpen() {
		return Boolean.TRUE.equals(getState(MenuState.OPEN__PROP));
	}

	/**
	 * A closed menu is not seen.
	 */
	@Override
	public boolean scriptingVisible() {
		return isOpen() && super.scriptingVisible();
	}

	/**
	 * Items are selected only from the {@link #isOpen() open} menu.
	 */
	@Override
	public ExecutableState scriptingCommandState(String command) {
		if (SELECT_ITEM_COMMAND.equals(command) && !isOpen()) {
			return ExecutableState.NOT_EXEC_HIDDEN;
		}
		return super.scriptingCommandState(command);
	}

	/**
	 * Handles the selectItem command sent when a menu item is selected.
	 *
	 * <p>
	 * An item that is displayed as {@link MenuEntry#disabled() disabled} is not selected, whatever
	 * the client sends: the selection is refused with the item's {@link MenuEntry#state() state}.
	 * So is an ID that belongs to no item, a {@link EntryType#PAGE page} and an
	 * {@link EntryType#IDENTITY identity} included. Otherwise the
	 * menu closes - a choice on a page, a {@link MenuEntry#keepsMenuOpen() switch} included, leaves it open - and the
	 * {@link #setSelectHandler(Consumer) select handler} runs; its failure is the failure of the
	 * selection.
	 * </p>
	 */
	@ReactCommandHandler(SELECT_ITEM_COMMAND)
	void handleSelectItem(MenuSelectItemArguments args) {
		String itemId = args.getItemId();
		MenuEntry entry = itemOf(itemId);
		ExecutableState state = entry == null ? ExecutableState.NOT_EXEC_HIDDEN : entry.state();
		if (!state.isExecutable()) {
			throw CommandErrors.notExecutable(state);
		}
		// A choice on a page leaves the menu open, so that several can be set in one visit.
		if (!entry.keepsMenuOpen()) {
			close();
		}
		_selectHandler.accept(itemId);
	}

	/**
	 * The {@link EntryType#ITEM item} with the given id, or {@code null} if there is none: a
	 * {@link EntryType#PAGE page} is opened by the client and cannot be selected.
	 */
	private MenuEntry itemOf(String itemId) {
		for (MenuEntry entry : _entries) {
			if (entry.type() == EntryType.ITEM && entry.id().equals(itemId)) {
				return entry;
			}
		}
		return null;
	}

	/**
	 * Handles the close command sent when the menu is closed without selection.
	 */
	@ReactCommandHandler(value = "close", technical = true)
	void handleClose() {
		close();
		_closeHandler.run();
	}

}
