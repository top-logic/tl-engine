package com.top_logic.layout.react.state;

/**
 * State of a password field, the component {@code TLPasswordInput}.
 *
 * The {@link #getValue()} is the password typed, a string.
 */
public interface PasswordInputState extends com.top_logic.layout.react.state.ClearableFieldState {

	/**
	 * Creates a {@link com.top_logic.layout.react.state.PasswordInputState} instance.
	 */
	static com.top_logic.layout.react.state.PasswordInputState create() {
		return new com.top_logic.layout.react.state.impl.PasswordInputState_Impl();
	}

	/** Identifier for the {@link com.top_logic.layout.react.state.PasswordInputState} type in JSON format. */
	String PASSWORD_INPUT_STATE__TYPE = "PasswordInputState";

	/** @see #isConcealed() */
	String CONCEALED__PROP = "concealed";

	/**
	 * Whether the field holds a password the client does not know. The {@link #getValue()} is then
	 * empty: the input shows a mask in place of the password. Focusing the input empties it, so that
	 * a new password is entered as a whole; leaving it without typing shows the mask again and sends
	 * nothing, so that the password is kept. While the mask is shown, an input that is not
	 * {@link #isMandatory()} offers the clear button, which removes the password.
	 *
	 * A typed password is held back until the field is left, see {@link #isSendValueOnBlur()}. The
	 * input keeps showing what the user has typed until the edit mode ends, also when the state is
	 * sent anew: the state never holds it.
	 *
	 * Absent for a password the client knows, which it edits as text.
	 */
	boolean isConcealed();

	/**
	 * @see #isConcealed()
	 */
	com.top_logic.layout.react.state.PasswordInputState setConcealed(boolean value);

	@Override
	com.top_logic.layout.react.state.PasswordInputState setClearable(boolean value);

	@Override
	com.top_logic.layout.react.state.PasswordInputState setDebounceMs(long value);

	@Override
	com.top_logic.layout.react.state.PasswordInputState setSendValueOnBlur(boolean value);

	@Override
	com.top_logic.layout.react.state.PasswordInputState setSendWhileTyping(boolean value);

	@Override
	com.top_logic.layout.react.state.PasswordInputState setCommitEdits(boolean value);

	@Override
	com.top_logic.layout.react.state.PasswordInputState setValue(Object value);

	@Override
	com.top_logic.layout.react.state.PasswordInputState setEditable(boolean value);

	@Override
	com.top_logic.layout.react.state.PasswordInputState setDisabled(boolean value);

	@Override
	com.top_logic.layout.react.state.PasswordInputState setMandatory(boolean value);

	@Override
	com.top_logic.layout.react.state.PasswordInputState setNullable(boolean value);

	@Override
	com.top_logic.layout.react.state.PasswordInputState setHasError(boolean value);

	@Override
	com.top_logic.layout.react.state.PasswordInputState setErrorMessage(String value);

	@Override
	com.top_logic.layout.react.state.PasswordInputState setHasWarnings(boolean value);

	@Override
	com.top_logic.layout.react.state.PasswordInputState setLabel(String value);

	@Override
	com.top_logic.layout.react.state.PasswordInputState setTooltip(String value);

	@Override
	com.top_logic.layout.react.state.PasswordInputState setPlaceholder(String value);

	@Override
	com.top_logic.layout.react.state.PasswordInputState setSubmitOnEnter(boolean value);

	@Override
	com.top_logic.layout.react.state.PasswordInputState setCompact(boolean value);

	@Override
	com.top_logic.layout.react.state.PasswordInputState setHidden(boolean value);

	@Override
	com.top_logic.layout.react.state.PasswordInputState setCssClass(String value);

	@Override
	com.top_logic.layout.react.state.PasswordInputState setFocus(int value);

	/** Reads a new instance from the given reader. */
	static com.top_logic.layout.react.state.PasswordInputState readPasswordInputState(de.haumacher.msgbuf.json.JsonReader in) throws java.io.IOException {
		com.top_logic.layout.react.state.impl.PasswordInputState_Impl result = new com.top_logic.layout.react.state.impl.PasswordInputState_Impl();
		result.readContent(in);
		return result;
	}

}
