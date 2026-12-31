package com.top_logic.layout.react.state;

/**
 * State of a text field, the component {@code TLTextInput}.
 *
 * The {@link #getValue()} is the text, a string.
 */
public interface TextInputState extends com.top_logic.layout.react.state.ClearableFieldState {

	/**
	 * The kind of value a text field edits, the {@code type} of the HTML input.
	 */
	public enum InputType implements de.haumacher.msgbuf.data.ProtocolEnum {

		/**
		 * Plain text.
		 */
		TEXT("text"),

		/**
		 * A web address.
		 */
		URL("url"),

		/**
		 * An e-mail address.
		 */
		EMAIL("email"),

		/**
		 * A telephone number.
		 */
		TEL("tel"),

		/**
		 * A search term.
		 */
		SEARCH("search"),

		;

		private final String _protocolName;

		private InputType(String protocolName) {
			_protocolName = protocolName;
		}

		/**
		 * The protocol name of a {@link InputType} constant.
		 *
		 * @see #valueOfProtocol(String)
		 */
		@Override
		public String protocolName() {
			return _protocolName;
		}

		/** Looks up a {@link InputType} constant by it's protocol name. */
		public static InputType valueOfProtocol(String protocolName) {
			if (protocolName == null) { return null; }
			switch (protocolName) {
				case "text": return TEXT;
				case "url": return URL;
				case "email": return EMAIL;
				case "tel": return TEL;
				case "search": return SEARCH;
			}
			return TEXT;
		}

		/** Writes this instance to the given output. */
		public final void writeTo(de.haumacher.msgbuf.json.JsonWriter out) throws java.io.IOException {
			out.value(protocolName());
		}

		/** Reads a new instance from the given reader. */
		public static InputType readInputType(de.haumacher.msgbuf.json.JsonReader in) throws java.io.IOException {
			return valueOfProtocol(in.nextString());
		}
	}

	/**
	 * Creates a {@link com.top_logic.layout.react.state.TextInputState} instance.
	 */
	static com.top_logic.layout.react.state.TextInputState create() {
		return new com.top_logic.layout.react.state.impl.TextInputState_Impl();
	}

	/** Identifier for the {@link com.top_logic.layout.react.state.TextInputState} type in JSON format. */
	String TEXT_INPUT_STATE__TYPE = "TextInputState";

	/** @see #getInputType() */
	String INPUT_TYPE__PROP = "inputType";

	/** @see #getIcon() */
	String ICON__PROP = "icon";

	/** @see #isMultiline() */
	String MULTILINE__PROP = "multiline";

	/** @see #getRows() */
	String ROWS__PROP = "rows";

	/** @see #isPreformatted() */
	String PREFORMATTED__PROP = "preformatted";

	/** @see #isMarkInvisible() */
	String MARK_INVISIBLE__PROP = "markInvisible";

	/** @see #isOffersSuggestions() */
	String OFFERS_SUGGESTIONS__PROP = "offersSuggestions";

	/** @see #getSuggestions() */
	String SUGGESTIONS__PROP = "suggestions";

	/** @see #getSuggestionsText() */
	String SUGGESTIONS_TEXT__PROP = "suggestionsText";

	/** @see #getSuggestionsCaret() */
	String SUGGESTIONS_CARET__PROP = "suggestionsCaret";

	/**
	 * The kind of value the field edits. Absent: plain text.
	 */
	com.top_logic.layout.react.state.TextInputState.InputType getInputType();

	/**
	 * @see #getInputType()
	 */
	com.top_logic.layout.react.state.TextInputState setInputType(com.top_logic.layout.react.state.TextInputState.InputType value);

	/**
	 * An icon shown inside the input ahead of the text, the encoded form of a theme image.
	 */
	String getIcon();

	/**
	 * @see #getIcon()
	 */
	com.top_logic.layout.react.state.TextInputState setIcon(String value);

	/**
	 * Whether the field is a text area of several lines, see {@link #getRows()}.
	 */
	boolean isMultiline();

	/**
	 * @see #isMultiline()
	 */
	com.top_logic.layout.react.state.TextInputState setMultiline(boolean value);

	/**
	 * The number of visible rows of a {@link #isMultiline()} field.
	 */
	int getRows();

	/**
	 * @see #getRows()
	 */
	com.top_logic.layout.react.state.TextInputState setRows(int value);

	/**
	 * Whether the text of a {@link #isMultiline()} field is shown as it is written: in a font of fixed
	 * width, each line without wrapping it, a line wider than the field scrolling horizontally. This
	 * holds for the text area and for the value of a field that is not editable.
	 */
	boolean isPreformatted();

	/**
	 * @see #isPreformatted()
	 */
	com.top_logic.layout.react.state.TextInputState setPreformatted(boolean value);

	/**
	 * Whether the value of a field that is not editable names every invisible character where it
	 * stands, e.g. one that turns the writing direction. An editable field shows the text as it is.
	 */
	boolean isMarkInvisible();

	/**
	 * @see #isMarkInvisible()
	 */
	com.top_logic.layout.react.state.TextInputState setMarkInvisible(boolean value);

	/**
	 * Whether the field offers suggestions while the user types. Absent: the field offers none.
	 *
	 * The field asks for them with the command {@code suggest}, giving the text typed as argument
	 * {@code text} and the caret position in it as argument {@code caret}; the answer arrives in
	 * {@link #getSuggestions()}. Asking never changes the value of the field; a suggestion the user
	 * picks is entered like any other text.
	 */
	boolean isOffersSuggestions();

	/**
	 * @see #isOffersSuggestions()
	 */
	com.top_logic.layout.react.state.TextInputState setOffersSuggestions(boolean value);

	/**
	 * The suggestions computed for the text {@link #getSuggestionsText()} with the caret at
	 * {@link #getSuggestionsCaret()}, in the order they are offered. The list is shown as it is, without
	 * filtering it further.
	 */
	java.util.List<com.top_logic.layout.react.state.SuggestionEntry> getSuggestions();

	/**
	 * @see #getSuggestions()
	 */
	com.top_logic.layout.react.state.TextInputState setSuggestions(java.util.List<? extends com.top_logic.layout.react.state.SuggestionEntry> value);

	/**
	 * Adds a value to the {@link #getSuggestions()} list.
	 */
	com.top_logic.layout.react.state.TextInputState addSuggestion(com.top_logic.layout.react.state.SuggestionEntry value);

	/**
	 * Removes a value from the {@link #getSuggestions()} list.
	 */
	void removeSuggestion(com.top_logic.layout.react.state.SuggestionEntry value);

	/**
	 * The text the {@link #getSuggestions()} were computed for. A client that has been typed into since
	 * it asked ignores suggestions computed for another text or caret position.
	 */
	String getSuggestionsText();

	/**
	 * @see #getSuggestionsText()
	 */
	com.top_logic.layout.react.state.TextInputState setSuggestionsText(String value);

	/**
	 * The caret position in {@link #getSuggestionsText()} the {@link #getSuggestions()} were computed for.
	 */
	int getSuggestionsCaret();

	/**
	 * @see #getSuggestionsCaret()
	 */
	com.top_logic.layout.react.state.TextInputState setSuggestionsCaret(int value);

	@Override
	com.top_logic.layout.react.state.TextInputState setClearable(boolean value);

	@Override
	com.top_logic.layout.react.state.TextInputState setDebounceMs(long value);

	@Override
	com.top_logic.layout.react.state.TextInputState setSendValueOnBlur(boolean value);

	@Override
	com.top_logic.layout.react.state.TextInputState setSendWhileTyping(boolean value);

	@Override
	com.top_logic.layout.react.state.TextInputState setCommitEdits(boolean value);

	@Override
	com.top_logic.layout.react.state.TextInputState setValue(Object value);

	@Override
	com.top_logic.layout.react.state.TextInputState setEditable(boolean value);

	@Override
	com.top_logic.layout.react.state.TextInputState setDisabled(boolean value);

	@Override
	com.top_logic.layout.react.state.TextInputState setMandatory(boolean value);

	@Override
	com.top_logic.layout.react.state.TextInputState setNullable(boolean value);

	@Override
	com.top_logic.layout.react.state.TextInputState setHasError(boolean value);

	@Override
	com.top_logic.layout.react.state.TextInputState setErrorMessage(String value);

	@Override
	com.top_logic.layout.react.state.TextInputState setHasWarnings(boolean value);

	@Override
	com.top_logic.layout.react.state.TextInputState setLabel(String value);

	@Override
	com.top_logic.layout.react.state.TextInputState setTooltip(String value);

	@Override
	com.top_logic.layout.react.state.TextInputState setPlaceholder(String value);

	@Override
	com.top_logic.layout.react.state.TextInputState setSubmitOnEnter(boolean value);

	@Override
	com.top_logic.layout.react.state.TextInputState setCompact(boolean value);

	@Override
	com.top_logic.layout.react.state.TextInputState setHidden(boolean value);

	@Override
	com.top_logic.layout.react.state.TextInputState setCssClass(String value);

	@Override
	com.top_logic.layout.react.state.TextInputState setFocus(int value);

	/** Reads a new instance from the given reader. */
	static com.top_logic.layout.react.state.TextInputState readTextInputState(de.haumacher.msgbuf.json.JsonReader in) throws java.io.IOException {
		com.top_logic.layout.react.state.impl.TextInputState_Impl result = new com.top_logic.layout.react.state.impl.TextInputState_Impl();
		result.readContent(in);
		return result;
	}

}
