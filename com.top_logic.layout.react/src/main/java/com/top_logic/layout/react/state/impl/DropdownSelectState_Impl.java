package com.top_logic.layout.react.state.impl;

/**
 * Implementation of {@link com.top_logic.layout.react.state.DropdownSelectState}.
 */
public class DropdownSelectState_Impl extends com.top_logic.layout.react.state.impl.FieldState_Impl implements com.top_logic.layout.react.state.DropdownSelectState {
	/**
	 * Implementation of {@link com.top_logic.layout.react.state.DropdownSelectState.Option}.
	 */
	public static class Option_Impl extends de.haumacher.msgbuf.data.AbstractDataObject implements com.top_logic.layout.react.state.DropdownSelectState.Option {

		private String _value = "";

		private String _label = "";

		private String _image = "";

		private String _colorRole = "";

		private boolean _link = false;

		private int _group = 0;

		/**
		 * Creates a {@link Option_Impl} instance.
		 *
		 * @see com.top_logic.layout.react.state.DropdownSelectState.Option#create()
		 */
		public Option_Impl() {
			super();
		}

		@Override
		public final String getValue() {
			return _value;
		}

		@Override
		public com.top_logic.layout.react.state.DropdownSelectState.Option setValue(String value) {
			internalSetValue(value);
			return this;
		}

		/** Internal setter for {@link #getValue()} without chain call utility. */
		protected final void internalSetValue(String value) {
			_value = value;
		}

		@Override
		public final String getLabel() {
			return _label;
		}

		@Override
		public com.top_logic.layout.react.state.DropdownSelectState.Option setLabel(String value) {
			internalSetLabel(value);
			return this;
		}

		/** Internal setter for {@link #getLabel()} without chain call utility. */
		protected final void internalSetLabel(String value) {
			_label = value;
		}

		@Override
		public final String getImage() {
			return _image;
		}

		@Override
		public com.top_logic.layout.react.state.DropdownSelectState.Option setImage(String value) {
			internalSetImage(value);
			return this;
		}

		/** Internal setter for {@link #getImage()} without chain call utility. */
		protected final void internalSetImage(String value) {
			_image = value;
		}

		@Override
		public final String getColorRole() {
			return _colorRole;
		}

		@Override
		public com.top_logic.layout.react.state.DropdownSelectState.Option setColorRole(String value) {
			internalSetColorRole(value);
			return this;
		}

		/** Internal setter for {@link #getColorRole()} without chain call utility. */
		protected final void internalSetColorRole(String value) {
			_colorRole = value;
		}

		@Override
		public final boolean isLink() {
			return _link;
		}

		@Override
		public com.top_logic.layout.react.state.DropdownSelectState.Option setLink(boolean value) {
			internalSetLink(value);
			return this;
		}

		/** Internal setter for {@link #isLink()} without chain call utility. */
		protected final void internalSetLink(boolean value) {
			_link = value;
		}

		@Override
		public final int getGroup() {
			return _group;
		}

		@Override
		public com.top_logic.layout.react.state.DropdownSelectState.Option setGroup(int value) {
			internalSetGroup(value);
			return this;
		}

		/** Internal setter for {@link #getGroup()} without chain call utility. */
		protected final void internalSetGroup(int value) {
			_group = value;
		}

		@Override
		public final void writeTo(de.haumacher.msgbuf.json.JsonWriter out) throws java.io.IOException {
			writeContent(out);
		}

		@Override
		protected void writeFields(de.haumacher.msgbuf.json.JsonWriter out) throws java.io.IOException {
			super.writeFields(out);
			out.name(VALUE__PROP);
			out.value(getValue());
			out.name(LABEL__PROP);
			out.value(getLabel());
			out.name(IMAGE__PROP);
			out.value(getImage());
			out.name(COLOR_ROLE__PROP);
			out.value(getColorRole());
			out.name(LINK__PROP);
			out.value(isLink());
			out.name(GROUP__PROP);
			out.value(getGroup());
		}

		@Override
		protected void readField(de.haumacher.msgbuf.json.JsonReader in, String field) throws java.io.IOException {
			switch (field) {
				case VALUE__PROP: setValue(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
				case LABEL__PROP: setLabel(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
				case IMAGE__PROP: setImage(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
				case COLOR_ROLE__PROP: setColorRole(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
				case LINK__PROP: setLink(in.nextBoolean()); break;
				case GROUP__PROP: setGroup(in.nextInt()); break;
				default: super.readField(in, field);
			}
		}

	}
	/**
	 * Implementation of {@link com.top_logic.layout.react.state.DropdownSelectState.OptionGroup}.
	 */
	public static class OptionGroup_Impl extends de.haumacher.msgbuf.data.AbstractDataObject implements com.top_logic.layout.react.state.DropdownSelectState.OptionGroup {

		private String _label = "";

		/**
		 * Creates a {@link OptionGroup_Impl} instance.
		 *
		 * @see com.top_logic.layout.react.state.DropdownSelectState.OptionGroup#create()
		 */
		public OptionGroup_Impl() {
			super();
		}

		@Override
		public final String getLabel() {
			return _label;
		}

		@Override
		public com.top_logic.layout.react.state.DropdownSelectState.OptionGroup setLabel(String value) {
			internalSetLabel(value);
			return this;
		}

		/** Internal setter for {@link #getLabel()} without chain call utility. */
		protected final void internalSetLabel(String value) {
			_label = value;
		}

		@Override
		public final void writeTo(de.haumacher.msgbuf.json.JsonWriter out) throws java.io.IOException {
			writeContent(out);
		}

		@Override
		protected void writeFields(de.haumacher.msgbuf.json.JsonWriter out) throws java.io.IOException {
			super.writeFields(out);
			out.name(LABEL__PROP);
			out.value(getLabel());
		}

		@Override
		protected void readField(de.haumacher.msgbuf.json.JsonReader in, String field) throws java.io.IOException {
			switch (field) {
				case LABEL__PROP: setLabel(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
				default: super.readField(in, field);
			}
		}

	}

	private com.top_logic.layout.react.state.DropdownSelectState.Display _display = com.top_logic.layout.react.state.DropdownSelectState.Display.DROPDOWN;

	private com.top_logic.layout.react.state.DropdownSelectState.Orientation _orientation = com.top_logic.layout.react.state.DropdownSelectState.Orientation.HORIZONTAL;

	private final java.util.List<com.top_logic.layout.react.state.DropdownSelectState.Option> _options = new java.util.ArrayList<>();

	private final java.util.List<com.top_logic.layout.react.state.DropdownSelectState.OptionGroup> _groups = new java.util.ArrayList<>();

	private final java.util.List<com.top_logic.layout.react.state.DropdownSelectState.OptionGroup> _valueGroups = new java.util.ArrayList<>();

	private boolean _optionsLoaded = false;

	private boolean _customOrder = false;

	private boolean _multiSelect = false;

	private boolean _noFilter = false;

	private boolean _freeEntry = false;

	private String _rejectedText = "";

	private String _emptyOptionLabel = "";

	/**
	 * Creates a {@link DropdownSelectState_Impl} instance.
	 *
	 * @see com.top_logic.layout.react.state.DropdownSelectState#create()
	 */
	public DropdownSelectState_Impl() {
		super();
	}

	@Override
	public final com.top_logic.layout.react.state.DropdownSelectState.Display getDisplay() {
		return _display;
	}

	@Override
	public com.top_logic.layout.react.state.DropdownSelectState setDisplay(com.top_logic.layout.react.state.DropdownSelectState.Display value) {
		internalSetDisplay(value);
		return this;
	}

	/** Internal setter for {@link #getDisplay()} without chain call utility. */
	protected final void internalSetDisplay(com.top_logic.layout.react.state.DropdownSelectState.Display value) {
		if (value == null) throw new IllegalArgumentException("Property 'display' cannot be null.");
		_display = value;
	}

	@Override
	public final com.top_logic.layout.react.state.DropdownSelectState.Orientation getOrientation() {
		return _orientation;
	}

	@Override
	public com.top_logic.layout.react.state.DropdownSelectState setOrientation(com.top_logic.layout.react.state.DropdownSelectState.Orientation value) {
		internalSetOrientation(value);
		return this;
	}

	/** Internal setter for {@link #getOrientation()} without chain call utility. */
	protected final void internalSetOrientation(com.top_logic.layout.react.state.DropdownSelectState.Orientation value) {
		if (value == null) throw new IllegalArgumentException("Property 'orientation' cannot be null.");
		_orientation = value;
	}

	@Override
	public final java.util.List<com.top_logic.layout.react.state.DropdownSelectState.Option> getOptions() {
		return _options;
	}

	@Override
	public com.top_logic.layout.react.state.DropdownSelectState setOptions(java.util.List<? extends com.top_logic.layout.react.state.DropdownSelectState.Option> value) {
		internalSetOptions(value);
		return this;
	}

	/** Internal setter for {@link #getOptions()} without chain call utility. */
	protected final void internalSetOptions(java.util.List<? extends com.top_logic.layout.react.state.DropdownSelectState.Option> value) {
		if (value == null) throw new IllegalArgumentException("Property 'options' cannot be null.");
		_options.clear();
		_options.addAll(value);
	}

	@Override
	public com.top_logic.layout.react.state.DropdownSelectState addOption(com.top_logic.layout.react.state.DropdownSelectState.Option value) {
		internalAddOption(value);
		return this;
	}

	/** Implementation of {@link #addOption(com.top_logic.layout.react.state.DropdownSelectState.Option)} without chain call utility. */
	protected final void internalAddOption(com.top_logic.layout.react.state.DropdownSelectState.Option value) {
		_options.add(value);
	}

	@Override
	public final void removeOption(com.top_logic.layout.react.state.DropdownSelectState.Option value) {
		_options.remove(value);
	}

	@Override
	public final java.util.List<com.top_logic.layout.react.state.DropdownSelectState.OptionGroup> getGroups() {
		return _groups;
	}

	@Override
	public com.top_logic.layout.react.state.DropdownSelectState setGroups(java.util.List<? extends com.top_logic.layout.react.state.DropdownSelectState.OptionGroup> value) {
		internalSetGroups(value);
		return this;
	}

	/** Internal setter for {@link #getGroups()} without chain call utility. */
	protected final void internalSetGroups(java.util.List<? extends com.top_logic.layout.react.state.DropdownSelectState.OptionGroup> value) {
		if (value == null) throw new IllegalArgumentException("Property 'groups' cannot be null.");
		_groups.clear();
		_groups.addAll(value);
	}

	@Override
	public com.top_logic.layout.react.state.DropdownSelectState addGroup(com.top_logic.layout.react.state.DropdownSelectState.OptionGroup value) {
		internalAddGroup(value);
		return this;
	}

	/** Implementation of {@link #addGroup(com.top_logic.layout.react.state.DropdownSelectState.OptionGroup)} without chain call utility. */
	protected final void internalAddGroup(com.top_logic.layout.react.state.DropdownSelectState.OptionGroup value) {
		_groups.add(value);
	}

	@Override
	public final void removeGroup(com.top_logic.layout.react.state.DropdownSelectState.OptionGroup value) {
		_groups.remove(value);
	}

	@Override
	public final java.util.List<com.top_logic.layout.react.state.DropdownSelectState.OptionGroup> getValueGroups() {
		return _valueGroups;
	}

	@Override
	public com.top_logic.layout.react.state.DropdownSelectState setValueGroups(java.util.List<? extends com.top_logic.layout.react.state.DropdownSelectState.OptionGroup> value) {
		internalSetValueGroups(value);
		return this;
	}

	/** Internal setter for {@link #getValueGroups()} without chain call utility. */
	protected final void internalSetValueGroups(java.util.List<? extends com.top_logic.layout.react.state.DropdownSelectState.OptionGroup> value) {
		if (value == null) throw new IllegalArgumentException("Property 'valueGroups' cannot be null.");
		_valueGroups.clear();
		_valueGroups.addAll(value);
	}

	@Override
	public com.top_logic.layout.react.state.DropdownSelectState addValueGroup(com.top_logic.layout.react.state.DropdownSelectState.OptionGroup value) {
		internalAddValueGroup(value);
		return this;
	}

	/** Implementation of {@link #addValueGroup(com.top_logic.layout.react.state.DropdownSelectState.OptionGroup)} without chain call utility. */
	protected final void internalAddValueGroup(com.top_logic.layout.react.state.DropdownSelectState.OptionGroup value) {
		_valueGroups.add(value);
	}

	@Override
	public final void removeValueGroup(com.top_logic.layout.react.state.DropdownSelectState.OptionGroup value) {
		_valueGroups.remove(value);
	}

	@Override
	public final boolean isOptionsLoaded() {
		return _optionsLoaded;
	}

	@Override
	public com.top_logic.layout.react.state.DropdownSelectState setOptionsLoaded(boolean value) {
		internalSetOptionsLoaded(value);
		return this;
	}

	/** Internal setter for {@link #isOptionsLoaded()} without chain call utility. */
	protected final void internalSetOptionsLoaded(boolean value) {
		_optionsLoaded = value;
	}

	@Override
	public final boolean isCustomOrder() {
		return _customOrder;
	}

	@Override
	public com.top_logic.layout.react.state.DropdownSelectState setCustomOrder(boolean value) {
		internalSetCustomOrder(value);
		return this;
	}

	/** Internal setter for {@link #isCustomOrder()} without chain call utility. */
	protected final void internalSetCustomOrder(boolean value) {
		_customOrder = value;
	}

	@Override
	public final boolean isMultiSelect() {
		return _multiSelect;
	}

	@Override
	public com.top_logic.layout.react.state.DropdownSelectState setMultiSelect(boolean value) {
		internalSetMultiSelect(value);
		return this;
	}

	/** Internal setter for {@link #isMultiSelect()} without chain call utility. */
	protected final void internalSetMultiSelect(boolean value) {
		_multiSelect = value;
	}

	@Override
	public final boolean isNoFilter() {
		return _noFilter;
	}

	@Override
	public com.top_logic.layout.react.state.DropdownSelectState setNoFilter(boolean value) {
		internalSetNoFilter(value);
		return this;
	}

	/** Internal setter for {@link #isNoFilter()} without chain call utility. */
	protected final void internalSetNoFilter(boolean value) {
		_noFilter = value;
	}

	@Override
	public final boolean isFreeEntry() {
		return _freeEntry;
	}

	@Override
	public com.top_logic.layout.react.state.DropdownSelectState setFreeEntry(boolean value) {
		internalSetFreeEntry(value);
		return this;
	}

	/** Internal setter for {@link #isFreeEntry()} without chain call utility. */
	protected final void internalSetFreeEntry(boolean value) {
		_freeEntry = value;
	}

	@Override
	public final String getRejectedText() {
		return _rejectedText;
	}

	@Override
	public com.top_logic.layout.react.state.DropdownSelectState setRejectedText(String value) {
		internalSetRejectedText(value);
		return this;
	}

	/** Internal setter for {@link #getRejectedText()} without chain call utility. */
	protected final void internalSetRejectedText(String value) {
		_rejectedText = value;
	}

	@Override
	public final String getEmptyOptionLabel() {
		return _emptyOptionLabel;
	}

	@Override
	public com.top_logic.layout.react.state.DropdownSelectState setEmptyOptionLabel(String value) {
		internalSetEmptyOptionLabel(value);
		return this;
	}

	/** Internal setter for {@link #getEmptyOptionLabel()} without chain call utility. */
	protected final void internalSetEmptyOptionLabel(String value) {
		_emptyOptionLabel = value;
	}

	@Override
	public com.top_logic.layout.react.state.DropdownSelectState setValue(Object value) {
		internalSetValue(value);
		return this;
	}

	@Override
	public com.top_logic.layout.react.state.DropdownSelectState setEditable(boolean value) {
		internalSetEditable(value);
		return this;
	}

	@Override
	public com.top_logic.layout.react.state.DropdownSelectState setDisabled(boolean value) {
		internalSetDisabled(value);
		return this;
	}

	@Override
	public com.top_logic.layout.react.state.DropdownSelectState setMandatory(boolean value) {
		internalSetMandatory(value);
		return this;
	}

	@Override
	public com.top_logic.layout.react.state.DropdownSelectState setNullable(boolean value) {
		internalSetNullable(value);
		return this;
	}

	@Override
	public com.top_logic.layout.react.state.DropdownSelectState setHasError(boolean value) {
		internalSetHasError(value);
		return this;
	}

	@Override
	public com.top_logic.layout.react.state.DropdownSelectState setErrorMessage(String value) {
		internalSetErrorMessage(value);
		return this;
	}

	@Override
	public com.top_logic.layout.react.state.DropdownSelectState setHasWarnings(boolean value) {
		internalSetHasWarnings(value);
		return this;
	}

	@Override
	public com.top_logic.layout.react.state.DropdownSelectState setLabel(String value) {
		internalSetLabel(value);
		return this;
	}

	@Override
	public com.top_logic.layout.react.state.DropdownSelectState setTooltip(String value) {
		internalSetTooltip(value);
		return this;
	}

	@Override
	public com.top_logic.layout.react.state.DropdownSelectState setPlaceholder(String value) {
		internalSetPlaceholder(value);
		return this;
	}

	@Override
	public com.top_logic.layout.react.state.DropdownSelectState setSubmitOnEnter(boolean value) {
		internalSetSubmitOnEnter(value);
		return this;
	}

	@Override
	public com.top_logic.layout.react.state.DropdownSelectState setCompact(boolean value) {
		internalSetCompact(value);
		return this;
	}

	@Override
	public com.top_logic.layout.react.state.DropdownSelectState setHidden(boolean value) {
		internalSetHidden(value);
		return this;
	}

	@Override
	public com.top_logic.layout.react.state.DropdownSelectState setCssClass(String value) {
		internalSetCssClass(value);
		return this;
	}

	@Override
	public com.top_logic.layout.react.state.DropdownSelectState setFocus(int value) {
		internalSetFocus(value);
		return this;
	}

	@Override
	public String jsonType() {
		return DROPDOWN_SELECT_STATE__TYPE;
	}

	@Override
	protected void writeFields(de.haumacher.msgbuf.json.JsonWriter out) throws java.io.IOException {
		super.writeFields(out);
		out.name(DISPLAY__PROP);
		getDisplay().writeTo(out);
		out.name(ORIENTATION__PROP);
		getOrientation().writeTo(out);
		out.name(OPTIONS__PROP);
		out.beginArray();
		for (com.top_logic.layout.react.state.DropdownSelectState.Option x : getOptions()) {
			x.writeTo(out);
		}
		out.endArray();
		out.name(GROUPS__PROP);
		out.beginArray();
		for (com.top_logic.layout.react.state.DropdownSelectState.OptionGroup x : getGroups()) {
			x.writeTo(out);
		}
		out.endArray();
		out.name(VALUE_GROUPS__PROP);
		out.beginArray();
		for (com.top_logic.layout.react.state.DropdownSelectState.OptionGroup x : getValueGroups()) {
			x.writeTo(out);
		}
		out.endArray();
		out.name(OPTIONS_LOADED__PROP);
		out.value(isOptionsLoaded());
		out.name(CUSTOM_ORDER__PROP);
		out.value(isCustomOrder());
		out.name(MULTI_SELECT__PROP);
		out.value(isMultiSelect());
		out.name(NO_FILTER__PROP);
		out.value(isNoFilter());
		out.name(FREE_ENTRY__PROP);
		out.value(isFreeEntry());
		out.name(REJECTED_TEXT__PROP);
		out.value(getRejectedText());
		out.name(EMPTY_OPTION_LABEL__PROP);
		out.value(getEmptyOptionLabel());
	}

	@Override
	protected void readField(de.haumacher.msgbuf.json.JsonReader in, String field) throws java.io.IOException {
		switch (field) {
			case DISPLAY__PROP: setDisplay(com.top_logic.layout.react.state.DropdownSelectState.Display.readDisplay(in)); break;
			case ORIENTATION__PROP: setOrientation(com.top_logic.layout.react.state.DropdownSelectState.Orientation.readOrientation(in)); break;
			case OPTIONS__PROP: {
				java.util.List<com.top_logic.layout.react.state.DropdownSelectState.Option> newValue = new java.util.ArrayList<>();
				in.beginArray();
				while (in.hasNext()) {
					newValue.add(com.top_logic.layout.react.state.DropdownSelectState.Option.readOption(in));
				}
				in.endArray();
				setOptions(newValue);
			}
			break;
			case GROUPS__PROP: {
				java.util.List<com.top_logic.layout.react.state.DropdownSelectState.OptionGroup> newValue = new java.util.ArrayList<>();
				in.beginArray();
				while (in.hasNext()) {
					newValue.add(com.top_logic.layout.react.state.DropdownSelectState.OptionGroup.readOptionGroup(in));
				}
				in.endArray();
				setGroups(newValue);
			}
			break;
			case VALUE_GROUPS__PROP: {
				java.util.List<com.top_logic.layout.react.state.DropdownSelectState.OptionGroup> newValue = new java.util.ArrayList<>();
				in.beginArray();
				while (in.hasNext()) {
					newValue.add(com.top_logic.layout.react.state.DropdownSelectState.OptionGroup.readOptionGroup(in));
				}
				in.endArray();
				setValueGroups(newValue);
			}
			break;
			case OPTIONS_LOADED__PROP: setOptionsLoaded(in.nextBoolean()); break;
			case CUSTOM_ORDER__PROP: setCustomOrder(in.nextBoolean()); break;
			case MULTI_SELECT__PROP: setMultiSelect(in.nextBoolean()); break;
			case NO_FILTER__PROP: setNoFilter(in.nextBoolean()); break;
			case FREE_ENTRY__PROP: setFreeEntry(in.nextBoolean()); break;
			case REJECTED_TEXT__PROP: setRejectedText(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case EMPTY_OPTION_LABEL__PROP: setEmptyOptionLabel(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			default: super.readField(in, field);
		}
	}

}
