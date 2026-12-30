package com.top_logic.layout.react.state;

/**
 * State of a popup menu, the component {@code TLMenu}.
 *
 * Choosing an item sends the command {@code selectItem} with the {@link Entry#getId()} as argument
 * {@code itemId}; closing the menu without choosing sends the command {@code close}.
 */
public interface MenuState extends com.top_logic.layout.react.state.ControlState {

	/**
	 * The kind of an entry.
	 */
	public enum EntryType implements de.haumacher.msgbuf.data.ProtocolEnum {

		/**
		 * An item that can be chosen.
		 */
		ITEM("item"),

		/**
		 * A line between groups of entries.
		 */
		SEPARATOR("separator"),

		/**
		 * A caption naming the entries that follow it; it can neither be chosen nor focused.
		 */
		HEADER("header"),

		/**
		 * A row opening a page of the menu: the label of the {@link Entry} is the title, its value the
		 * choice in force on the page.
		 */
		PAGE("page"),

		/**
		 * The head of the menu: who is logged in. The label of the {@link Entry} is the name, its value
		 * the login name; it can neither be chosen nor focused, has no ID and stands on the first level
		 * only, before every other entry.
		 */
		IDENTITY("identity"),

		;

		private final String _protocolName;

		private EntryType(String protocolName) {
			_protocolName = protocolName;
		}

		/**
		 * The protocol name of a {@link EntryType} constant.
		 *
		 * @see #valueOfProtocol(String)
		 */
		@Override
		public String protocolName() {
			return _protocolName;
		}

		/** Looks up a {@link EntryType} constant by it's protocol name. */
		public static EntryType valueOfProtocol(String protocolName) {
			if (protocolName == null) { return null; }
			switch (protocolName) {
				case "item": return ITEM;
				case "separator": return SEPARATOR;
				case "header": return HEADER;
				case "page": return PAGE;
				case "identity": return IDENTITY;
			}
			return ITEM;
		}

		/** Writes this instance to the given output. */
		public final void writeTo(de.haumacher.msgbuf.json.JsonWriter out) throws java.io.IOException {
			out.value(protocolName());
		}

		/** Reads a new instance from the given reader. */
		public static EntryType readEntryType(de.haumacher.msgbuf.json.JsonReader in) throws java.io.IOException {
			return valueOfProtocol(in.nextString());
		}
	}
	/**
	 * An entry of the menu.
	 */
	public interface Entry extends de.haumacher.msgbuf.data.DataObject {

		/**
		 * Creates a {@link com.top_logic.layout.react.state.MenuState.Entry} instance.
		 */
		static com.top_logic.layout.react.state.MenuState.Entry create() {
			return new com.top_logic.layout.react.state.impl.MenuState_Impl.Entry_Impl();
		}

		/** Identifier for the {@link com.top_logic.layout.react.state.MenuState.Entry} type in JSON format. */
		String ENTRY__TYPE = "Entry";

		/** @see #getType() */
		String TYPE__PROP = "type";

		/** @see #getId() */
		String ID__PROP = "id";

		/** @see #getLabel() */
		String LABEL__PROP = "label";

		/** @see #getIcon() */
		String ICON__PROP = "icon";

		/** @see #isDisabled() */
		String DISABLED__PROP = "disabled";

		/** @see #getTooltip() */
		String TOOLTIP__PROP = "tooltip";

		/** @see #isActive() */
		String ACTIVE__PROP = "active";

		/** @see #isToggle() */
		String TOGGLE__PROP = "toggle";

		/** @see #getCssClasses() */
		String CSS_CLASSES__PROP = "cssClasses";

		/** @see #getTone() */
		String TONE__PROP = "tone";

		/** @see #getPage() */
		String PAGE__PROP = "page";

		/** @see #getValue() */
		String VALUE__PROP = "value";

		/** @see #getDescription() */
		String DESCRIPTION__PROP = "description";

		/** @see #getDescriptionDark() */
		String DESCRIPTION_DARK__PROP = "descriptionDark";

		/** @see #getFileChooser() */
		String FILE_CHOOSER__PROP = "fileChooser";

		/** @see #getCommandId() */
		String COMMAND_ID__PROP = "commandId";

		/**
		 * The kind of the entry.
		 */
		com.top_logic.layout.react.state.MenuState.EntryType getType();

		/**
		 * @see #getType()
		 */
		com.top_logic.layout.react.state.MenuState.Entry setType(com.top_logic.layout.react.state.MenuState.EntryType value);

		/**
		 * The ID of an item or a {@link EntryType#PAGE page}.
		 */
		String getId();

		/**
		 * @see #getId()
		 */
		com.top_logic.layout.react.state.MenuState.Entry setId(String value);

		/**
		 * The label of an item, a header or a {@link EntryType#PAGE page}; the name in an
		 * {@link EntryType#IDENTITY identity}.
		 */
		String getLabel();

		/**
		 * @see #getLabel()
		 */
		com.top_logic.layout.react.state.MenuState.Entry setLabel(String value);

		/**
		 * The icon of an item or a {@link EntryType#PAGE page}, the encoded form of a theme image.
		 */
		String getIcon();

		/**
		 * @see #getIcon()
		 */
		com.top_logic.layout.react.state.MenuState.Entry setIcon(String value);

		/**
		 * Whether the item cannot be chosen.
		 */
		boolean isDisabled();

		/**
		 * @see #isDisabled()
		 */
		com.top_logic.layout.react.state.MenuState.Entry setDisabled(boolean value);

		/**
		 * The text explaining the item: for a disabled item the reason it cannot be chosen,
		 * otherwise the description of its command. Absent where there is nothing to explain.
		 */
		String getTooltip();

		/**
		 * @see #getTooltip()
		 */
		com.top_logic.layout.react.state.MenuState.Entry setTooltip(String value);

		/**
		 * Whether the effect of the item's command is currently in force, marking the item as the
		 * chosen one among its alternatives.
		 */
		boolean isActive();

		/**
		 * @see #isActive()
		 */
		com.top_logic.layout.react.state.MenuState.Entry setActive(boolean value);

		/**
		 * Whether the item switches a setting on and off: shown as a switch whose {@link #isActive()} tells
		 * whether the setting is on. Absent: an ordinary item, {@link #isActive()} marking the choice in
		 * force.
		 */
		boolean isToggle();

		/**
		 * @see #isToggle()
		 */
		com.top_logic.layout.react.state.MenuState.Entry setToggle(boolean value);

		/**
		 * Additional CSS classes of the item, separated by spaces.
		 */
		String getCssClasses();

		/**
		 * @see #getCssClasses()
		 */
		com.top_logic.layout.react.state.MenuState.Entry setCssClasses(String value);

		/**
		 * The kind of action the item stands for. Absent means `default`, an ordinary action;
		 * `danger` marks an item whose command destroys or discards what the user has.
		 */
		com.top_logic.layout.react.state.ButtonState.Tone getTone();

		/**
		 * @see #getTone()
		 */
		com.top_logic.layout.react.state.MenuState.Entry setTone(com.top_logic.layout.react.state.ButtonState.Tone value);

		/**
		 * The {@link #getId()} of the {@link EntryType#PAGE page} the entry belongs to, set on the
		 * headers, separators and items shown on that page. Absent: the entry belongs to the first
		 * level of the menu.
		 */
		String getPage();

		/**
		 * @see #getPage()
		 */
		com.top_logic.layout.react.state.MenuState.Entry setPage(String value);

		/**
		 * The choice in force on a {@link EntryType#PAGE page}, the label of its chosen
		 * alternative; the login name of an {@link EntryType#IDENTITY identity}. Absent where
		 * nothing is chosen, or where the login name equals the name.
		 */
		String getValue();

		/**
		 * @see #getValue()
		 */
		com.top_logic.layout.react.state.MenuState.Entry setValue(String value);

		/**
		 * A second line under the label of an item, in secondary text; it belongs to the item's name
		 * as its description. Absent: no second line.
		 */
		String getDescription();

		/**
		 * @see #getDescription()
		 */
		com.top_logic.layout.react.state.MenuState.Entry setDescription(String value);

		/**
		 * The second line shown instead of {@link #getDescription()} while the operating system prefers a
		 * dark appearance. Absent: {@link #getDescription()} in both appearances.
		 */
		String getDescriptionDark();

		/**
		 * @see #getDescriptionDark()
		 */
		com.top_logic.layout.react.state.MenuState.Entry setDescriptionDark(String value);

		/**
		 * The file chooser opened when the item is chosen, for an item whose command uploads files.
		 * Absent: choosing the item opens none.
		 */
		com.top_logic.layout.react.state.FileChooser getFileChooser();

		/**
		 * @see #getFileChooser()
		 */
		com.top_logic.layout.react.state.MenuState.Entry setFileChooser(com.top_logic.layout.react.state.FileChooser value);

		/**
		 * Checks, whether {@link #getFileChooser()} has a value.
		 */
		boolean hasFileChooser();

		/**
		 * The ID of the command the item runs, see {@link ButtonState#getCommandId()}.
		 */
		String getCommandId();

		/**
		 * @see #getCommandId()
		 */
		com.top_logic.layout.react.state.MenuState.Entry setCommandId(String value);

		/** Reads a new instance from the given reader. */
		static com.top_logic.layout.react.state.MenuState.Entry readEntry(de.haumacher.msgbuf.json.JsonReader in) throws java.io.IOException {
			com.top_logic.layout.react.state.impl.MenuState_Impl.Entry_Impl result = new com.top_logic.layout.react.state.impl.MenuState_Impl.Entry_Impl();
			result.readContent(in);
			return result;
		}

	}

	/**
	 * Creates a {@link com.top_logic.layout.react.state.MenuState} instance.
	 */
	static com.top_logic.layout.react.state.MenuState create() {
		return new com.top_logic.layout.react.state.impl.MenuState_Impl();
	}

	/** Identifier for the {@link com.top_logic.layout.react.state.MenuState} type in JSON format. */
	String MENU_STATE__TYPE = "MenuState";

	/** @see #isOpen() */
	String OPEN__PROP = "open";

	/** @see #getAnchorId() */
	String ANCHOR_ID__PROP = "anchorId";

	/** @see #getAnchorX() */
	String ANCHOR_X__PROP = "anchorX";

	/** @see #getAnchorY() */
	String ANCHOR_Y__PROP = "anchorY";

	/** @see #getItems() */
	String ITEMS__PROP = "items";

	/**
	 * Whether the menu is shown.
	 */
	boolean isOpen();

	/**
	 * @see #isOpen()
	 */
	com.top_logic.layout.react.state.MenuState setOpen(boolean value);

	/**
	 * The ID of the element the menu is shown at. Absent while it is shown at
	 * {@link #getAnchorX()}/{@link #getAnchorY()}.
	 */
	String getAnchorId();

	/**
	 * @see #getAnchorId()
	 */
	com.top_logic.layout.react.state.MenuState setAnchorId(String value);

	/**
	 * The horizontal position in the viewport the menu is shown at, in pixels.
	 */
	int getAnchorX();

	/**
	 * @see #getAnchorX()
	 */
	com.top_logic.layout.react.state.MenuState setAnchorX(int value);

	/**
	 * The vertical position in the viewport the menu is shown at, in pixels.
	 */
	int getAnchorY();

	/**
	 * @see #getAnchorY()
	 */
	com.top_logic.layout.react.state.MenuState setAnchorY(int value);

	/**
	 * The entries of the menu.
	 */
	java.util.List<com.top_logic.layout.react.state.MenuState.Entry> getItems();

	/**
	 * @see #getItems()
	 */
	com.top_logic.layout.react.state.MenuState setItems(java.util.List<? extends com.top_logic.layout.react.state.MenuState.Entry> value);

	/**
	 * Adds a value to the {@link #getItems()} list.
	 */
	com.top_logic.layout.react.state.MenuState addItem(com.top_logic.layout.react.state.MenuState.Entry value);

	/**
	 * Removes a value from the {@link #getItems()} list.
	 */
	void removeItem(com.top_logic.layout.react.state.MenuState.Entry value);

	@Override
	com.top_logic.layout.react.state.MenuState setHidden(boolean value);

	@Override
	com.top_logic.layout.react.state.MenuState setCssClass(String value);

	@Override
	com.top_logic.layout.react.state.MenuState setFocus(int value);

	/** Reads a new instance from the given reader. */
	static com.top_logic.layout.react.state.MenuState readMenuState(de.haumacher.msgbuf.json.JsonReader in) throws java.io.IOException {
		com.top_logic.layout.react.state.impl.MenuState_Impl result = new com.top_logic.layout.react.state.impl.MenuState_Impl();
		result.readContent(in);
		return result;
	}

}
