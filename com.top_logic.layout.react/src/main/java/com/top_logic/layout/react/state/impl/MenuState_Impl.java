package com.top_logic.layout.react.state.impl;

/**
 * Implementation of {@link com.top_logic.layout.react.state.MenuState}.
 */
public class MenuState_Impl extends com.top_logic.layout.react.state.impl.ControlState_Impl implements com.top_logic.layout.react.state.MenuState {
	/**
	 * Implementation of {@link com.top_logic.layout.react.state.MenuState.Entry}.
	 */
	public static class Entry_Impl extends de.haumacher.msgbuf.data.AbstractDataObject implements com.top_logic.layout.react.state.MenuState.Entry {

		private com.top_logic.layout.react.state.MenuState.EntryType _type = com.top_logic.layout.react.state.MenuState.EntryType.ITEM;

		private String _id = "";

		private String _label = "";

		private String _icon = "";

		private boolean _disabled = false;

		private String _tooltip = "";

		private boolean _active = false;

		private boolean _toggle = false;

		private String _cssClasses = "";

		private com.top_logic.layout.react.state.ButtonState.Tone _tone = com.top_logic.layout.react.state.ButtonState.Tone.DEFAULT;

		private String _page = "";

		private String _value = "";

		private String _description = "";

		private String _descriptionDark = "";

		private com.top_logic.layout.react.state.FileChooser _fileChooser = null;

		private String _commandId = "";

		/**
		 * Creates a {@link Entry_Impl} instance.
		 *
		 * @see com.top_logic.layout.react.state.MenuState.Entry#create()
		 */
		public Entry_Impl() {
			super();
		}

		@Override
		public final com.top_logic.layout.react.state.MenuState.EntryType getType() {
			return _type;
		}

		@Override
		public com.top_logic.layout.react.state.MenuState.Entry setType(com.top_logic.layout.react.state.MenuState.EntryType value) {
			internalSetType(value);
			return this;
		}

		/** Internal setter for {@link #getType()} without chain call utility. */
		protected final void internalSetType(com.top_logic.layout.react.state.MenuState.EntryType value) {
			if (value == null) throw new IllegalArgumentException("Property 'type' cannot be null.");
			_type = value;
		}

		@Override
		public final String getId() {
			return _id;
		}

		@Override
		public com.top_logic.layout.react.state.MenuState.Entry setId(String value) {
			internalSetId(value);
			return this;
		}

		/** Internal setter for {@link #getId()} without chain call utility. */
		protected final void internalSetId(String value) {
			_id = value;
		}

		@Override
		public final String getLabel() {
			return _label;
		}

		@Override
		public com.top_logic.layout.react.state.MenuState.Entry setLabel(String value) {
			internalSetLabel(value);
			return this;
		}

		/** Internal setter for {@link #getLabel()} without chain call utility. */
		protected final void internalSetLabel(String value) {
			_label = value;
		}

		@Override
		public final String getIcon() {
			return _icon;
		}

		@Override
		public com.top_logic.layout.react.state.MenuState.Entry setIcon(String value) {
			internalSetIcon(value);
			return this;
		}

		/** Internal setter for {@link #getIcon()} without chain call utility. */
		protected final void internalSetIcon(String value) {
			_icon = value;
		}

		@Override
		public final boolean isDisabled() {
			return _disabled;
		}

		@Override
		public com.top_logic.layout.react.state.MenuState.Entry setDisabled(boolean value) {
			internalSetDisabled(value);
			return this;
		}

		/** Internal setter for {@link #isDisabled()} without chain call utility. */
		protected final void internalSetDisabled(boolean value) {
			_disabled = value;
		}

		@Override
		public final String getTooltip() {
			return _tooltip;
		}

		@Override
		public com.top_logic.layout.react.state.MenuState.Entry setTooltip(String value) {
			internalSetTooltip(value);
			return this;
		}

		/** Internal setter for {@link #getTooltip()} without chain call utility. */
		protected final void internalSetTooltip(String value) {
			_tooltip = value;
		}

		@Override
		public final boolean isActive() {
			return _active;
		}

		@Override
		public com.top_logic.layout.react.state.MenuState.Entry setActive(boolean value) {
			internalSetActive(value);
			return this;
		}

		/** Internal setter for {@link #isActive()} without chain call utility. */
		protected final void internalSetActive(boolean value) {
			_active = value;
		}

		@Override
		public final boolean isToggle() {
			return _toggle;
		}

		@Override
		public com.top_logic.layout.react.state.MenuState.Entry setToggle(boolean value) {
			internalSetToggle(value);
			return this;
		}

		/** Internal setter for {@link #isToggle()} without chain call utility. */
		protected final void internalSetToggle(boolean value) {
			_toggle = value;
		}

		@Override
		public final String getCssClasses() {
			return _cssClasses;
		}

		@Override
		public com.top_logic.layout.react.state.MenuState.Entry setCssClasses(String value) {
			internalSetCssClasses(value);
			return this;
		}

		/** Internal setter for {@link #getCssClasses()} without chain call utility. */
		protected final void internalSetCssClasses(String value) {
			_cssClasses = value;
		}

		@Override
		public final com.top_logic.layout.react.state.ButtonState.Tone getTone() {
			return _tone;
		}

		@Override
		public com.top_logic.layout.react.state.MenuState.Entry setTone(com.top_logic.layout.react.state.ButtonState.Tone value) {
			internalSetTone(value);
			return this;
		}

		/** Internal setter for {@link #getTone()} without chain call utility. */
		protected final void internalSetTone(com.top_logic.layout.react.state.ButtonState.Tone value) {
			if (value == null) throw new IllegalArgumentException("Property 'tone' cannot be null.");
			_tone = value;
		}

		@Override
		public final String getPage() {
			return _page;
		}

		@Override
		public com.top_logic.layout.react.state.MenuState.Entry setPage(String value) {
			internalSetPage(value);
			return this;
		}

		/** Internal setter for {@link #getPage()} without chain call utility. */
		protected final void internalSetPage(String value) {
			_page = value;
		}

		@Override
		public final String getValue() {
			return _value;
		}

		@Override
		public com.top_logic.layout.react.state.MenuState.Entry setValue(String value) {
			internalSetValue(value);
			return this;
		}

		/** Internal setter for {@link #getValue()} without chain call utility. */
		protected final void internalSetValue(String value) {
			_value = value;
		}

		@Override
		public final String getDescription() {
			return _description;
		}

		@Override
		public com.top_logic.layout.react.state.MenuState.Entry setDescription(String value) {
			internalSetDescription(value);
			return this;
		}

		/** Internal setter for {@link #getDescription()} without chain call utility. */
		protected final void internalSetDescription(String value) {
			_description = value;
		}

		@Override
		public final String getDescriptionDark() {
			return _descriptionDark;
		}

		@Override
		public com.top_logic.layout.react.state.MenuState.Entry setDescriptionDark(String value) {
			internalSetDescriptionDark(value);
			return this;
		}

		/** Internal setter for {@link #getDescriptionDark()} without chain call utility. */
		protected final void internalSetDescriptionDark(String value) {
			_descriptionDark = value;
		}

		@Override
		public final com.top_logic.layout.react.state.FileChooser getFileChooser() {
			return _fileChooser;
		}

		@Override
		public com.top_logic.layout.react.state.MenuState.Entry setFileChooser(com.top_logic.layout.react.state.FileChooser value) {
			internalSetFileChooser(value);
			return this;
		}

		/** Internal setter for {@link #getFileChooser()} without chain call utility. */
		protected final void internalSetFileChooser(com.top_logic.layout.react.state.FileChooser value) {
			_fileChooser = value;
		}

		@Override
		public final boolean hasFileChooser() {
			return _fileChooser != null;
		}

		@Override
		public final String getCommandId() {
			return _commandId;
		}

		@Override
		public com.top_logic.layout.react.state.MenuState.Entry setCommandId(String value) {
			internalSetCommandId(value);
			return this;
		}

		/** Internal setter for {@link #getCommandId()} without chain call utility. */
		protected final void internalSetCommandId(String value) {
			_commandId = value;
		}

		@Override
		public final void writeTo(de.haumacher.msgbuf.json.JsonWriter out) throws java.io.IOException {
			writeContent(out);
		}

		@Override
		protected void writeFields(de.haumacher.msgbuf.json.JsonWriter out) throws java.io.IOException {
			super.writeFields(out);
			out.name(TYPE__PROP);
			getType().writeTo(out);
			out.name(ID__PROP);
			out.value(getId());
			out.name(LABEL__PROP);
			out.value(getLabel());
			out.name(ICON__PROP);
			out.value(getIcon());
			out.name(DISABLED__PROP);
			out.value(isDisabled());
			out.name(TOOLTIP__PROP);
			out.value(getTooltip());
			out.name(ACTIVE__PROP);
			out.value(isActive());
			out.name(TOGGLE__PROP);
			out.value(isToggle());
			out.name(CSS_CLASSES__PROP);
			out.value(getCssClasses());
			out.name(TONE__PROP);
			getTone().writeTo(out);
			out.name(PAGE__PROP);
			out.value(getPage());
			out.name(VALUE__PROP);
			out.value(getValue());
			out.name(DESCRIPTION__PROP);
			out.value(getDescription());
			out.name(DESCRIPTION_DARK__PROP);
			out.value(getDescriptionDark());
			if (hasFileChooser()) {
				out.name(FILE_CHOOSER__PROP);
				getFileChooser().writeTo(out);
			}
			out.name(COMMAND_ID__PROP);
			out.value(getCommandId());
		}

		@Override
		protected void readField(de.haumacher.msgbuf.json.JsonReader in, String field) throws java.io.IOException {
			switch (field) {
				case TYPE__PROP: setType(com.top_logic.layout.react.state.MenuState.EntryType.readEntryType(in)); break;
				case ID__PROP: setId(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
				case LABEL__PROP: setLabel(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
				case ICON__PROP: setIcon(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
				case DISABLED__PROP: setDisabled(in.nextBoolean()); break;
				case TOOLTIP__PROP: setTooltip(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
				case ACTIVE__PROP: setActive(in.nextBoolean()); break;
				case TOGGLE__PROP: setToggle(in.nextBoolean()); break;
				case CSS_CLASSES__PROP: setCssClasses(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
				case TONE__PROP: setTone(com.top_logic.layout.react.state.ButtonState.Tone.readTone(in)); break;
				case PAGE__PROP: setPage(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
				case VALUE__PROP: setValue(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
				case DESCRIPTION__PROP: setDescription(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
				case DESCRIPTION_DARK__PROP: setDescriptionDark(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
				case FILE_CHOOSER__PROP: setFileChooser(com.top_logic.layout.react.state.FileChooser.readFileChooser(in)); break;
				case COMMAND_ID__PROP: setCommandId(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
				default: super.readField(in, field);
			}
		}

	}

	private boolean _open = false;

	private String _anchorId = "";

	private int _anchorX = 0;

	private int _anchorY = 0;

	private final java.util.List<com.top_logic.layout.react.state.MenuState.Entry> _items = new java.util.ArrayList<>();

	/**
	 * Creates a {@link MenuState_Impl} instance.
	 *
	 * @see com.top_logic.layout.react.state.MenuState#create()
	 */
	public MenuState_Impl() {
		super();
	}

	@Override
	public final boolean isOpen() {
		return _open;
	}

	@Override
	public com.top_logic.layout.react.state.MenuState setOpen(boolean value) {
		internalSetOpen(value);
		return this;
	}

	/** Internal setter for {@link #isOpen()} without chain call utility. */
	protected final void internalSetOpen(boolean value) {
		_open = value;
	}

	@Override
	public final String getAnchorId() {
		return _anchorId;
	}

	@Override
	public com.top_logic.layout.react.state.MenuState setAnchorId(String value) {
		internalSetAnchorId(value);
		return this;
	}

	/** Internal setter for {@link #getAnchorId()} without chain call utility. */
	protected final void internalSetAnchorId(String value) {
		_anchorId = value;
	}

	@Override
	public final int getAnchorX() {
		return _anchorX;
	}

	@Override
	public com.top_logic.layout.react.state.MenuState setAnchorX(int value) {
		internalSetAnchorX(value);
		return this;
	}

	/** Internal setter for {@link #getAnchorX()} without chain call utility. */
	protected final void internalSetAnchorX(int value) {
		_anchorX = value;
	}

	@Override
	public final int getAnchorY() {
		return _anchorY;
	}

	@Override
	public com.top_logic.layout.react.state.MenuState setAnchorY(int value) {
		internalSetAnchorY(value);
		return this;
	}

	/** Internal setter for {@link #getAnchorY()} without chain call utility. */
	protected final void internalSetAnchorY(int value) {
		_anchorY = value;
	}

	@Override
	public final java.util.List<com.top_logic.layout.react.state.MenuState.Entry> getItems() {
		return _items;
	}

	@Override
	public com.top_logic.layout.react.state.MenuState setItems(java.util.List<? extends com.top_logic.layout.react.state.MenuState.Entry> value) {
		internalSetItems(value);
		return this;
	}

	/** Internal setter for {@link #getItems()} without chain call utility. */
	protected final void internalSetItems(java.util.List<? extends com.top_logic.layout.react.state.MenuState.Entry> value) {
		if (value == null) throw new IllegalArgumentException("Property 'items' cannot be null.");
		_items.clear();
		_items.addAll(value);
	}

	@Override
	public com.top_logic.layout.react.state.MenuState addItem(com.top_logic.layout.react.state.MenuState.Entry value) {
		internalAddItem(value);
		return this;
	}

	/** Implementation of {@link #addItem(com.top_logic.layout.react.state.MenuState.Entry)} without chain call utility. */
	protected final void internalAddItem(com.top_logic.layout.react.state.MenuState.Entry value) {
		_items.add(value);
	}

	@Override
	public final void removeItem(com.top_logic.layout.react.state.MenuState.Entry value) {
		_items.remove(value);
	}

	@Override
	public com.top_logic.layout.react.state.MenuState setHidden(boolean value) {
		internalSetHidden(value);
		return this;
	}

	@Override
	public com.top_logic.layout.react.state.MenuState setCssClass(String value) {
		internalSetCssClass(value);
		return this;
	}

	@Override
	public com.top_logic.layout.react.state.MenuState setFocus(int value) {
		internalSetFocus(value);
		return this;
	}

	@Override
	public String jsonType() {
		return MENU_STATE__TYPE;
	}

	@Override
	protected void writeFields(de.haumacher.msgbuf.json.JsonWriter out) throws java.io.IOException {
		super.writeFields(out);
		out.name(OPEN__PROP);
		out.value(isOpen());
		out.name(ANCHOR_ID__PROP);
		out.value(getAnchorId());
		out.name(ANCHOR_X__PROP);
		out.value(getAnchorX());
		out.name(ANCHOR_Y__PROP);
		out.value(getAnchorY());
		out.name(ITEMS__PROP);
		out.beginArray();
		for (com.top_logic.layout.react.state.MenuState.Entry x : getItems()) {
			x.writeTo(out);
		}
		out.endArray();
	}

	@Override
	protected void readField(de.haumacher.msgbuf.json.JsonReader in, String field) throws java.io.IOException {
		switch (field) {
			case OPEN__PROP: setOpen(in.nextBoolean()); break;
			case ANCHOR_ID__PROP: setAnchorId(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case ANCHOR_X__PROP: setAnchorX(in.nextInt()); break;
			case ANCHOR_Y__PROP: setAnchorY(in.nextInt()); break;
			case ITEMS__PROP: {
				java.util.List<com.top_logic.layout.react.state.MenuState.Entry> newValue = new java.util.ArrayList<>();
				in.beginArray();
				while (in.hasNext()) {
					newValue.add(com.top_logic.layout.react.state.MenuState.Entry.readEntry(in));
				}
				in.endArray();
				setItems(newValue);
			}
			break;
			default: super.readField(in, field);
		}
	}

}
