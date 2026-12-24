package com.top_logic.layout.react.state;

/**
 * State of a field choosing one or more objects, the components {@code TLDropdownSelect} (a list
 * that opens on demand), {@code TLOptionChips} (every option a toggle of its own),
 * {@code TLSegmentedChoice} (the options as the segments of one bar) and {@code TLChoiceGroup}
 * (a radio button or a checkbox for every option).
 *
 * The {@link #getValue()} is the list of the chosen objects, each an {@link Option} (also for a field
 * choosing one object). A change is sent as the command {@code valueChanged} with the list of the
 * {@link Option#getValue()}s of the chosen options as argument {@code value}.
 */
public interface DropdownSelectState extends com.top_logic.layout.react.state.FieldState {

	/**
	 * The shape the options are offered in.
	 *
	 * The control does not send {@link #DROPDOWN}: an absent display means a list that opens on
	 * demand.
	 */
	public enum Display implements de.haumacher.msgbuf.data.ProtocolEnum {

		/**
		 * A list that opens on demand.
		 */
		DROPDOWN("dropdown"),

		/**
		 * Every option a toggle of its own.
		 */
		CHIPS("chips"),

		/**
		 * The options as the segments of one bar.
		 */
		SEGMENTED("segmented"),

		/**
		 * A radio button for every option, or a checkbox for every option of a field choosing
		 * several objects.
		 */
		RADIO("radio"),

		/**
		 * A button opening a list that filters as the user types, showing an icon, and the label of
		 * the field where the state asks for it. Picking an option is the action the button stands
		 * for: it closes the list, and the button never shows the value.
		 */
		BUTTON("button"),

		;

		private final String _protocolName;

		private Display(String protocolName) {
			_protocolName = protocolName;
		}

		/**
		 * The protocol name of a {@link Display} constant.
		 *
		 * @see #valueOfProtocol(String)
		 */
		@Override
		public String protocolName() {
			return _protocolName;
		}

		/** Looks up a {@link Display} constant by it's protocol name. */
		public static Display valueOfProtocol(String protocolName) {
			if (protocolName == null) { return null; }
			switch (protocolName) {
				case "dropdown": return DROPDOWN;
				case "chips": return CHIPS;
				case "segmented": return SEGMENTED;
				case "radio": return RADIO;
				case "button": return BUTTON;
			}
			return DROPDOWN;
		}

		/** Writes this instance to the given output. */
		public final void writeTo(de.haumacher.msgbuf.json.JsonWriter out) throws java.io.IOException {
			out.value(protocolName());
		}

		/** Reads a new instance from the given reader. */
		public static Display readDisplay(de.haumacher.msgbuf.json.JsonReader in) throws java.io.IOException {
			return valueOfProtocol(in.nextString());
		}
	}

	/**
	 * The direction the options of a group of radio buttons or checkboxes are laid out in.
	 *
	 * The control does not send {@link #VERTICAL}: an absent orientation means the options stand
	 * one below the other.
	 */
	public enum Orientation implements de.haumacher.msgbuf.data.ProtocolEnum {

		/**
		 * The options side by side, wrapping onto further lines where the room ends.
		 */
		HORIZONTAL("horizontal"),

		/**
		 * The options one below the other.
		 */
		VERTICAL("vertical"),

		;

		private final String _protocolName;

		private Orientation(String protocolName) {
			_protocolName = protocolName;
		}

		/**
		 * The protocol name of a {@link Orientation} constant.
		 *
		 * @see #valueOfProtocol(String)
		 */
		@Override
		public String protocolName() {
			return _protocolName;
		}

		/** Looks up a {@link Orientation} constant by it's protocol name. */
		public static Orientation valueOfProtocol(String protocolName) {
			if (protocolName == null) { return null; }
			switch (protocolName) {
				case "horizontal": return HORIZONTAL;
				case "vertical": return VERTICAL;
			}
			return HORIZONTAL;
		}

		/** Writes this instance to the given output. */
		public final void writeTo(de.haumacher.msgbuf.json.JsonWriter out) throws java.io.IOException {
			out.value(protocolName());
		}

		/** Reads a new instance from the given reader. */
		public static Orientation readOrientation(de.haumacher.msgbuf.json.JsonReader in) throws java.io.IOException {
			return valueOfProtocol(in.nextString());
		}
	}
	/**
	 * An object that can be chosen.
	 */
	public interface Option extends de.haumacher.msgbuf.data.DataObject {

		/**
		 * Creates a {@link com.top_logic.layout.react.state.DropdownSelectState.Option} instance.
		 */
		static com.top_logic.layout.react.state.DropdownSelectState.Option create() {
			return new com.top_logic.layout.react.state.impl.DropdownSelectState_Impl.Option_Impl();
		}

		/** Identifier for the {@link com.top_logic.layout.react.state.DropdownSelectState.Option} type in JSON format. */
		String OPTION__TYPE = "Option";

		/** @see #getValue() */
		String VALUE__PROP = "value";

		/** @see #getLabel() */
		String LABEL__PROP = "label";

		/** @see #getImage() */
		String IMAGE__PROP = "image";

		/** @see #getColorRole() */
		String COLOR_ROLE__PROP = "colorRole";

		/** @see #isLink() */
		String LINK__PROP = "link";

		/** @see #getGroup() */
		String GROUP__PROP = "group";

		/**
		 * The ID of the option, by which the client names it to the server.
		 */
		String getValue();

		/**
		 * @see #getValue()
		 */
		com.top_logic.layout.react.state.DropdownSelectState.Option setValue(String value);

		/**
		 * The label of the object.
		 */
		String getLabel();

		/**
		 * @see #getLabel()
		 */
		com.top_logic.layout.react.state.DropdownSelectState.Option setLabel(String value);

		/**
		 * The icon of the object, the encoded form of a theme image.
		 */
		String getImage();

		/**
		 * @see #getImage()
		 */
		com.top_logic.layout.react.state.DropdownSelectState.Option setImage(String value);

		/**
		 * The color role the object carries in the model (the external name of a value color:
		 * neutral, brand, error, …, category-8). An option with a role is drawn as a pill of that
		 * role, one without as plain text.
		 */
		String getColorRole();

		/**
		 * @see #getColorRole()
		 */
		com.top_logic.layout.react.state.DropdownSelectState.Option setColorRole(String value);

		/**
		 * Whether the option leads to the place the application displays the object at, when
		 * followed: the command {@code goto} with the {@link #getValue()} as argument {@code option}.
		 * Only set on the chosen options of a field that is not editable.
		 */
		boolean isLink();

		/**
		 * @see #isLink()
		 */
		com.top_logic.layout.react.state.DropdownSelectState.Option setLink(boolean value);

		/**
		 * The index of the group the option stands in, in {@link DropdownSelectState#getGroups()}, for an
		 * entry of {@link DropdownSelectState#getOptions()} as for a chosen value. Only set where the
		 * options of the field are grouped.
		 */
		int getGroup();

		/**
		 * @see #getGroup()
		 */
		com.top_logic.layout.react.state.DropdownSelectState.Option setGroup(int value);

		/** Reads a new instance from the given reader. */
		static com.top_logic.layout.react.state.DropdownSelectState.Option readOption(de.haumacher.msgbuf.json.JsonReader in) throws java.io.IOException {
			com.top_logic.layout.react.state.impl.DropdownSelectState_Impl.Option_Impl result = new com.top_logic.layout.react.state.impl.DropdownSelectState_Impl.Option_Impl();
			result.readContent(in);
			return result;
		}

	}
	/**
	 * A group of options shown under a common heading.
	 */
	public interface OptionGroup extends de.haumacher.msgbuf.data.DataObject {

		/**
		 * Creates a {@link com.top_logic.layout.react.state.DropdownSelectState.OptionGroup} instance.
		 */
		static com.top_logic.layout.react.state.DropdownSelectState.OptionGroup create() {
			return new com.top_logic.layout.react.state.impl.DropdownSelectState_Impl.OptionGroup_Impl();
		}

		/** Identifier for the {@link com.top_logic.layout.react.state.DropdownSelectState.OptionGroup} type in JSON format. */
		String OPTION_GROUP__TYPE = "OptionGroup";

		/** @see #getLabel() */
		String LABEL__PROP = "label";

		/**
		 * The heading of the group. Absent for the group of the options that belong to no group,
		 * which is always the last one and is shown without heading.
		 */
		String getLabel();

		/**
		 * @see #getLabel()
		 */
		com.top_logic.layout.react.state.DropdownSelectState.OptionGroup setLabel(String value);

		/** Reads a new instance from the given reader. */
		static com.top_logic.layout.react.state.DropdownSelectState.OptionGroup readOptionGroup(de.haumacher.msgbuf.json.JsonReader in) throws java.io.IOException {
			com.top_logic.layout.react.state.impl.DropdownSelectState_Impl.OptionGroup_Impl result = new com.top_logic.layout.react.state.impl.DropdownSelectState_Impl.OptionGroup_Impl();
			result.readContent(in);
			return result;
		}

	}

	/**
	 * Creates a {@link com.top_logic.layout.react.state.DropdownSelectState} instance.
	 */
	static com.top_logic.layout.react.state.DropdownSelectState create() {
		return new com.top_logic.layout.react.state.impl.DropdownSelectState_Impl();
	}

	/** Identifier for the {@link com.top_logic.layout.react.state.DropdownSelectState} type in JSON format. */
	String DROPDOWN_SELECT_STATE__TYPE = "DropdownSelectState";

	/** @see #getDisplay() */
	String DISPLAY__PROP = "display";

	/** @see #getOrientation() */
	String ORIENTATION__PROP = "orientation";

	/** @see #getButtonImage() */
	String BUTTON_IMAGE__PROP = "buttonImage";

	/** @see #isButtonLabelShown() */
	String BUTTON_LABEL_SHOWN__PROP = "buttonLabelShown";

	/** @see #getOptions() */
	String OPTIONS__PROP = "options";

	/** @see #getGroups() */
	String GROUPS__PROP = "groups";

	/** @see #isOptionsLoaded() */
	String OPTIONS_LOADED__PROP = "optionsLoaded";

	/** @see #isCustomOrder() */
	String CUSTOM_ORDER__PROP = "customOrder";

	/** @see #isMultiSelect() */
	String MULTI_SELECT__PROP = "multiSelect";

	/** @see #isNoFilter() */
	String NO_FILTER__PROP = "noFilter";

	/** @see #isFreeEntry() */
	String FREE_ENTRY__PROP = "freeEntry";

	/** @see #getRejectedText() */
	String REJECTED_TEXT__PROP = "rejectedText";

	/** @see #getEmptyOptionLabel() */
	String EMPTY_OPTION_LABEL__PROP = "emptyOptionLabel";

	/**
	 * The shape the options are offered in. Absent means {@link Display#DROPDOWN}, a list that
	 * opens on demand.
	 */
	com.top_logic.layout.react.state.DropdownSelectState.Display getDisplay();

	/**
	 * @see #getDisplay()
	 */
	com.top_logic.layout.react.state.DropdownSelectState setDisplay(com.top_logic.layout.react.state.DropdownSelectState.Display value);

	/**
	 * The direction the options are laid out in. The shape {@link Display#RADIO} lays its options
	 * out in it; where the options are grouped (see {@link #getGroups()}), the shapes {@link Display#RADIO},
	 * {@link Display#CHIPS} and {@link Display#SEGMENTED} lay the blocks of the groups out in it.
	 * Absent means {@link Orientation#VERTICAL}, the options one below the other.
	 */
	com.top_logic.layout.react.state.DropdownSelectState.Orientation getOrientation();

	/**
	 * @see #getOrientation()
	 */
	com.top_logic.layout.react.state.DropdownSelectState setOrientation(com.top_logic.layout.react.state.DropdownSelectState.Orientation value);

	/**
	 * The icon of the button the shape {@link Display#BUTTON} shows, the encoded form of a theme
	 * image. Absent means the icon for adding an entry. The label of the field is the accessible
	 * name and the tooltip of the button.
	 */
	String getButtonImage();

	/**
	 * @see #getButtonImage()
	 */
	com.top_logic.layout.react.state.DropdownSelectState setButtonImage(String value);

	/**
	 * Whether the button the shape {@link Display#BUTTON} shows carries the label of the field beside
	 * its icon, like a command button of a toolbar. Absent means the button shows its icon only.
	 */
	boolean isButtonLabelShown();

	/**
	 * @see #isButtonLabelShown()
	 */
	com.top_logic.layout.react.state.DropdownSelectState setButtonLabelShown(boolean value);

	/**
	 * The objects that can be chosen, valid while {@link #isOptionsLoaded()} is set. A list that opens
	 * on demand - the shapes {@link Display#DROPDOWN} and {@link Display#BUTTON} - asks for them
	 * with the command {@code loadOptions}.
	 */
	java.util.List<com.top_logic.layout.react.state.DropdownSelectState.Option> getOptions();

	/**
	 * @see #getOptions()
	 */
	com.top_logic.layout.react.state.DropdownSelectState setOptions(java.util.List<? extends com.top_logic.layout.react.state.DropdownSelectState.Option> value);

	/**
	 * Adds a value to the {@link #getOptions()} list.
	 */
	com.top_logic.layout.react.state.DropdownSelectState addOption(com.top_logic.layout.react.state.DropdownSelectState.Option value);

	/**
	 * Removes a value from the {@link #getOptions()} list.
	 */
	void removeOption(com.top_logic.layout.react.state.DropdownSelectState.Option value);

	/**
	 * The groups the {@link #getOptions()} and the chosen values are shown in, in the order they are
	 * shown in. One list for both: an option and a chosen value name their group by
	 * {@link Option#getGroup()}, an index into this list, so an option copied into the value keeps its
	 * group. The options of a group stand next to each other in {@link #getOptions()}, the groups
	 * following each other in this order; within a group, the chosen values keep their order in the
	 * value. The list covers the options the client holds and the chosen values, also a value that
	 * is no option; while no options are loaded, it covers the chosen values only. The group of the
	 * options and values that belong to no group comes last and has no label. A group may have
	 * no option or no chosen value. Absent or empty for a field whose options are not grouped.
	 * Sent together with the value.
	 */
	java.util.List<com.top_logic.layout.react.state.DropdownSelectState.OptionGroup> getGroups();

	/**
	 * @see #getGroups()
	 */
	com.top_logic.layout.react.state.DropdownSelectState setGroups(java.util.List<? extends com.top_logic.layout.react.state.DropdownSelectState.OptionGroup> value);

	/**
	 * Adds a value to the {@link #getGroups()} list.
	 */
	com.top_logic.layout.react.state.DropdownSelectState addGroup(com.top_logic.layout.react.state.DropdownSelectState.OptionGroup value);

	/**
	 * Removes a value from the {@link #getGroups()} list.
	 */
	void removeGroup(com.top_logic.layout.react.state.DropdownSelectState.OptionGroup value);

	/**
	 * Whether {@link #getOptions()} is up to date.
	 */
	boolean isOptionsLoaded();

	/**
	 * @see #isOptionsLoaded()
	 */
	com.top_logic.layout.react.state.DropdownSelectState setOptionsLoaded(boolean value);

	/**
	 * Whether the chosen objects are kept in the order the user gives them, instead of being
	 * sorted.
	 */
	boolean isCustomOrder();

	/**
	 * @see #isCustomOrder()
	 */
	com.top_logic.layout.react.state.DropdownSelectState setCustomOrder(boolean value);

	/**
	 * Whether more than one object can be chosen.
	 */
	boolean isMultiSelect();

	/**
	 * @see #isMultiSelect()
	 */
	com.top_logic.layout.react.state.DropdownSelectState setMultiSelect(boolean value);

	/**
	 * Whether the list that opens on demand offers no input to filter its options by; absent means
	 * it does. Without the input, typing the beginning of a label moves to the option it starts.
	 * Only the shapes opening a list, {@link Display#DROPDOWN} and {@link Display#BUTTON}, read it.
	 */
	boolean isNoFilter();

	/**
	 * @see #isNoFilter()
	 */
	com.top_logic.layout.react.state.DropdownSelectState setNoFilter(boolean value);

	/**
	 * Whether the user may enter a text that is no option: the text becomes the value, or a value
	 * created from it, and is sent with the command {@code enterText} as argument {@code text}.
	 * A text matching the label of an option or of a value entered before, ignoring case, chooses
	 * that one instead. Absent means the user only chooses among the options. Only the shapes
	 * opening a list, {@link Display#DROPDOWN} and {@link Display#BUTTON}, read it.
	 */
	boolean isFreeEntry();

	/**
	 * @see #isFreeEntry()
	 */
	com.top_logic.layout.react.state.DropdownSelectState setFreeEntry(boolean value);

	/**
	 * The text the user has entered as {@link #isFreeEntry() free entry} last, if the field refuses it;
	 * absent or {@code null} otherwise. The field shows it beside its error in place of the value -
	 * in a field choosing several options in addition to it -, and offers it for correction. An empty
	 * text sent with the command {@code enterText} withdraws it.
	 */
	String getRejectedText();

	/**
	 * @see #getRejectedText()
	 */
	com.top_logic.layout.react.state.DropdownSelectState setRejectedText(String value);

	/**
	 * The label of the choice of no object: the option of its own a group of radio buttons offers
	 * for it, the text the other shapes show while nothing is chosen.
	 */
	String getEmptyOptionLabel();

	/**
	 * @see #getEmptyOptionLabel()
	 */
	com.top_logic.layout.react.state.DropdownSelectState setEmptyOptionLabel(String value);

	@Override
	com.top_logic.layout.react.state.DropdownSelectState setValue(Object value);

	@Override
	com.top_logic.layout.react.state.DropdownSelectState setEditable(boolean value);

	@Override
	com.top_logic.layout.react.state.DropdownSelectState setDisabled(boolean value);

	@Override
	com.top_logic.layout.react.state.DropdownSelectState setMandatory(boolean value);

	@Override
	com.top_logic.layout.react.state.DropdownSelectState setNullable(boolean value);

	@Override
	com.top_logic.layout.react.state.DropdownSelectState setHasError(boolean value);

	@Override
	com.top_logic.layout.react.state.DropdownSelectState setErrorMessage(String value);

	@Override
	com.top_logic.layout.react.state.DropdownSelectState setHasWarnings(boolean value);

	@Override
	com.top_logic.layout.react.state.DropdownSelectState setLabel(String value);

	@Override
	com.top_logic.layout.react.state.DropdownSelectState setTooltip(String value);

	@Override
	com.top_logic.layout.react.state.DropdownSelectState setPlaceholder(String value);

	@Override
	com.top_logic.layout.react.state.DropdownSelectState setSubmitOnEnter(boolean value);

	@Override
	com.top_logic.layout.react.state.DropdownSelectState setCompact(boolean value);

	@Override
	com.top_logic.layout.react.state.DropdownSelectState setHidden(boolean value);

	@Override
	com.top_logic.layout.react.state.DropdownSelectState setCssClass(String value);

	@Override
	com.top_logic.layout.react.state.DropdownSelectState setFocus(int value);

	/** Reads a new instance from the given reader. */
	static com.top_logic.layout.react.state.DropdownSelectState readDropdownSelectState(de.haumacher.msgbuf.json.JsonReader in) throws java.io.IOException {
		com.top_logic.layout.react.state.impl.DropdownSelectState_Impl result = new com.top_logic.layout.react.state.impl.DropdownSelectState_Impl();
		result.readContent(in);
		return result;
	}

}
