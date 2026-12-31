package com.top_logic.layout.react.state.impl;

/**
 * Implementation of {@link com.top_logic.layout.react.state.PasswordInputState}.
 */
public class PasswordInputState_Impl extends com.top_logic.layout.react.state.impl.ClearableFieldState_Impl implements com.top_logic.layout.react.state.PasswordInputState {

	private boolean _concealed = false;

	/**
	 * Creates a {@link PasswordInputState_Impl} instance.
	 *
	 * @see com.top_logic.layout.react.state.PasswordInputState#create()
	 */
	public PasswordInputState_Impl() {
		super();
	}

	@Override
	public final boolean isConcealed() {
		return _concealed;
	}

	@Override
	public com.top_logic.layout.react.state.PasswordInputState setConcealed(boolean value) {
		internalSetConcealed(value);
		return this;
	}

	/** Internal setter for {@link #isConcealed()} without chain call utility. */
	protected final void internalSetConcealed(boolean value) {
		_concealed = value;
	}

	@Override
	public com.top_logic.layout.react.state.PasswordInputState setClearable(boolean value) {
		internalSetClearable(value);
		return this;
	}

	@Override
	public com.top_logic.layout.react.state.PasswordInputState setDebounceMs(long value) {
		internalSetDebounceMs(value);
		return this;
	}

	@Override
	public com.top_logic.layout.react.state.PasswordInputState setSendValueOnBlur(boolean value) {
		internalSetSendValueOnBlur(value);
		return this;
	}

	@Override
	public com.top_logic.layout.react.state.PasswordInputState setSendWhileTyping(boolean value) {
		internalSetSendWhileTyping(value);
		return this;
	}

	@Override
	public com.top_logic.layout.react.state.PasswordInputState setCommitEdits(boolean value) {
		internalSetCommitEdits(value);
		return this;
	}

	@Override
	public com.top_logic.layout.react.state.PasswordInputState setValue(Object value) {
		internalSetValue(value);
		return this;
	}

	@Override
	public com.top_logic.layout.react.state.PasswordInputState setEditable(boolean value) {
		internalSetEditable(value);
		return this;
	}

	@Override
	public com.top_logic.layout.react.state.PasswordInputState setDisabled(boolean value) {
		internalSetDisabled(value);
		return this;
	}

	@Override
	public com.top_logic.layout.react.state.PasswordInputState setMandatory(boolean value) {
		internalSetMandatory(value);
		return this;
	}

	@Override
	public com.top_logic.layout.react.state.PasswordInputState setNullable(boolean value) {
		internalSetNullable(value);
		return this;
	}

	@Override
	public com.top_logic.layout.react.state.PasswordInputState setHasError(boolean value) {
		internalSetHasError(value);
		return this;
	}

	@Override
	public com.top_logic.layout.react.state.PasswordInputState setErrorMessage(String value) {
		internalSetErrorMessage(value);
		return this;
	}

	@Override
	public com.top_logic.layout.react.state.PasswordInputState setHasWarnings(boolean value) {
		internalSetHasWarnings(value);
		return this;
	}

	@Override
	public com.top_logic.layout.react.state.PasswordInputState setLabel(String value) {
		internalSetLabel(value);
		return this;
	}

	@Override
	public com.top_logic.layout.react.state.PasswordInputState setTooltip(String value) {
		internalSetTooltip(value);
		return this;
	}

	@Override
	public com.top_logic.layout.react.state.PasswordInputState setPlaceholder(String value) {
		internalSetPlaceholder(value);
		return this;
	}

	@Override
	public com.top_logic.layout.react.state.PasswordInputState setSubmitOnEnter(boolean value) {
		internalSetSubmitOnEnter(value);
		return this;
	}

	@Override
	public com.top_logic.layout.react.state.PasswordInputState setCompact(boolean value) {
		internalSetCompact(value);
		return this;
	}

	@Override
	public com.top_logic.layout.react.state.PasswordInputState setHidden(boolean value) {
		internalSetHidden(value);
		return this;
	}

	@Override
	public com.top_logic.layout.react.state.PasswordInputState setCssClass(String value) {
		internalSetCssClass(value);
		return this;
	}

	@Override
	public com.top_logic.layout.react.state.PasswordInputState setFocus(int value) {
		internalSetFocus(value);
		return this;
	}

	@Override
	public String jsonType() {
		return PASSWORD_INPUT_STATE__TYPE;
	}

	@Override
	protected void writeFields(de.haumacher.msgbuf.json.JsonWriter out) throws java.io.IOException {
		super.writeFields(out);
		out.name(CONCEALED__PROP);
		out.value(isConcealed());
	}

	@Override
	protected void readField(de.haumacher.msgbuf.json.JsonReader in, String field) throws java.io.IOException {
		switch (field) {
			case CONCEALED__PROP: setConcealed(in.nextBoolean()); break;
			default: super.readField(in, field);
		}
	}

}
