package com.top_logic.layout.react.state.impl;

/**
 * Implementation of {@link com.top_logic.layout.react.state.DatePickerState}.
 */
public class DatePickerState_Impl extends com.top_logic.layout.react.state.impl.TypingFieldState_Impl implements com.top_logic.layout.react.state.DatePickerState {

	private com.top_logic.layout.react.state.DatePickerState.InputType _inputType = com.top_logic.layout.react.state.DatePickerState.InputType.DATE;

	private com.top_logic.layout.react.state.DatePickerState.Precision _precision = com.top_logic.layout.react.state.DatePickerState.Precision.MINUTES;

	private String _displayValue = "";

	private String _locale = "";

	private int _firstDayOfWeek = 0;

	private com.top_logic.layout.react.state.DatePickerState.HourCycle _hourCycle = com.top_logic.layout.react.state.DatePickerState.HourCycle.H_23;

	private final java.util.List<com.top_logic.layout.react.state.UtcOffset> _utcOffsets = new java.util.ArrayList<>();

	/**
	 * Creates a {@link DatePickerState_Impl} instance.
	 *
	 * @see com.top_logic.layout.react.state.DatePickerState#create()
	 */
	public DatePickerState_Impl() {
		super();
	}

	@Override
	public final com.top_logic.layout.react.state.DatePickerState.InputType getInputType() {
		return _inputType;
	}

	@Override
	public com.top_logic.layout.react.state.DatePickerState setInputType(com.top_logic.layout.react.state.DatePickerState.InputType value) {
		internalSetInputType(value);
		return this;
	}

	/** Internal setter for {@link #getInputType()} without chain call utility. */
	protected final void internalSetInputType(com.top_logic.layout.react.state.DatePickerState.InputType value) {
		if (value == null) throw new IllegalArgumentException("Property 'inputType' cannot be null.");
		_inputType = value;
	}

	@Override
	public final com.top_logic.layout.react.state.DatePickerState.Precision getPrecision() {
		return _precision;
	}

	@Override
	public com.top_logic.layout.react.state.DatePickerState setPrecision(com.top_logic.layout.react.state.DatePickerState.Precision value) {
		internalSetPrecision(value);
		return this;
	}

	/** Internal setter for {@link #getPrecision()} without chain call utility. */
	protected final void internalSetPrecision(com.top_logic.layout.react.state.DatePickerState.Precision value) {
		if (value == null) throw new IllegalArgumentException("Property 'precision' cannot be null.");
		_precision = value;
	}

	@Override
	public final String getDisplayValue() {
		return _displayValue;
	}

	@Override
	public com.top_logic.layout.react.state.DatePickerState setDisplayValue(String value) {
		internalSetDisplayValue(value);
		return this;
	}

	/** Internal setter for {@link #getDisplayValue()} without chain call utility. */
	protected final void internalSetDisplayValue(String value) {
		_displayValue = value;
	}

	@Override
	public final String getLocale() {
		return _locale;
	}

	@Override
	public com.top_logic.layout.react.state.DatePickerState setLocale(String value) {
		internalSetLocale(value);
		return this;
	}

	/** Internal setter for {@link #getLocale()} without chain call utility. */
	protected final void internalSetLocale(String value) {
		_locale = value;
	}

	@Override
	public final int getFirstDayOfWeek() {
		return _firstDayOfWeek;
	}

	@Override
	public com.top_logic.layout.react.state.DatePickerState setFirstDayOfWeek(int value) {
		internalSetFirstDayOfWeek(value);
		return this;
	}

	/** Internal setter for {@link #getFirstDayOfWeek()} without chain call utility. */
	protected final void internalSetFirstDayOfWeek(int value) {
		_firstDayOfWeek = value;
	}

	@Override
	public final com.top_logic.layout.react.state.DatePickerState.HourCycle getHourCycle() {
		return _hourCycle;
	}

	@Override
	public com.top_logic.layout.react.state.DatePickerState setHourCycle(com.top_logic.layout.react.state.DatePickerState.HourCycle value) {
		internalSetHourCycle(value);
		return this;
	}

	/** Internal setter for {@link #getHourCycle()} without chain call utility. */
	protected final void internalSetHourCycle(com.top_logic.layout.react.state.DatePickerState.HourCycle value) {
		if (value == null) throw new IllegalArgumentException("Property 'hourCycle' cannot be null.");
		_hourCycle = value;
	}

	@Override
	public final java.util.List<com.top_logic.layout.react.state.UtcOffset> getUtcOffsets() {
		return _utcOffsets;
	}

	@Override
	public com.top_logic.layout.react.state.DatePickerState setUtcOffsets(java.util.List<? extends com.top_logic.layout.react.state.UtcOffset> value) {
		internalSetUtcOffsets(value);
		return this;
	}

	/** Internal setter for {@link #getUtcOffsets()} without chain call utility. */
	protected final void internalSetUtcOffsets(java.util.List<? extends com.top_logic.layout.react.state.UtcOffset> value) {
		if (value == null) throw new IllegalArgumentException("Property 'utcOffsets' cannot be null.");
		_utcOffsets.clear();
		_utcOffsets.addAll(value);
	}

	@Override
	public com.top_logic.layout.react.state.DatePickerState addUtcOffset(com.top_logic.layout.react.state.UtcOffset value) {
		internalAddUtcOffset(value);
		return this;
	}

	/** Implementation of {@link #addUtcOffset(com.top_logic.layout.react.state.UtcOffset)} without chain call utility. */
	protected final void internalAddUtcOffset(com.top_logic.layout.react.state.UtcOffset value) {
		_utcOffsets.add(value);
	}

	@Override
	public final void removeUtcOffset(com.top_logic.layout.react.state.UtcOffset value) {
		_utcOffsets.remove(value);
	}

	@Override
	public com.top_logic.layout.react.state.DatePickerState setDebounceMs(long value) {
		internalSetDebounceMs(value);
		return this;
	}

	@Override
	public com.top_logic.layout.react.state.DatePickerState setSendValueOnBlur(boolean value) {
		internalSetSendValueOnBlur(value);
		return this;
	}

	@Override
	public com.top_logic.layout.react.state.DatePickerState setSendWhileTyping(boolean value) {
		internalSetSendWhileTyping(value);
		return this;
	}

	@Override
	public com.top_logic.layout.react.state.DatePickerState setCommitEdits(boolean value) {
		internalSetCommitEdits(value);
		return this;
	}

	@Override
	public com.top_logic.layout.react.state.DatePickerState setValue(Object value) {
		internalSetValue(value);
		return this;
	}

	@Override
	public com.top_logic.layout.react.state.DatePickerState setEditable(boolean value) {
		internalSetEditable(value);
		return this;
	}

	@Override
	public com.top_logic.layout.react.state.DatePickerState setDisabled(boolean value) {
		internalSetDisabled(value);
		return this;
	}

	@Override
	public com.top_logic.layout.react.state.DatePickerState setMandatory(boolean value) {
		internalSetMandatory(value);
		return this;
	}

	@Override
	public com.top_logic.layout.react.state.DatePickerState setNullable(boolean value) {
		internalSetNullable(value);
		return this;
	}

	@Override
	public com.top_logic.layout.react.state.DatePickerState setHasError(boolean value) {
		internalSetHasError(value);
		return this;
	}

	@Override
	public com.top_logic.layout.react.state.DatePickerState setErrorMessage(String value) {
		internalSetErrorMessage(value);
		return this;
	}

	@Override
	public com.top_logic.layout.react.state.DatePickerState setHasWarnings(boolean value) {
		internalSetHasWarnings(value);
		return this;
	}

	@Override
	public com.top_logic.layout.react.state.DatePickerState setLabel(String value) {
		internalSetLabel(value);
		return this;
	}

	@Override
	public com.top_logic.layout.react.state.DatePickerState setTooltip(String value) {
		internalSetTooltip(value);
		return this;
	}

	@Override
	public com.top_logic.layout.react.state.DatePickerState setPlaceholder(String value) {
		internalSetPlaceholder(value);
		return this;
	}

	@Override
	public com.top_logic.layout.react.state.DatePickerState setSubmitOnEnter(boolean value) {
		internalSetSubmitOnEnter(value);
		return this;
	}

	@Override
	public com.top_logic.layout.react.state.DatePickerState setCompact(boolean value) {
		internalSetCompact(value);
		return this;
	}

	@Override
	public com.top_logic.layout.react.state.DatePickerState setHidden(boolean value) {
		internalSetHidden(value);
		return this;
	}

	@Override
	public com.top_logic.layout.react.state.DatePickerState setCssClass(String value) {
		internalSetCssClass(value);
		return this;
	}

	@Override
	public com.top_logic.layout.react.state.DatePickerState setFocus(int value) {
		internalSetFocus(value);
		return this;
	}

	@Override
	public String jsonType() {
		return DATE_PICKER_STATE__TYPE;
	}

	@Override
	protected void writeFields(de.haumacher.msgbuf.json.JsonWriter out) throws java.io.IOException {
		super.writeFields(out);
		out.name(INPUT_TYPE__PROP);
		getInputType().writeTo(out);
		out.name(PRECISION__PROP);
		getPrecision().writeTo(out);
		out.name(DISPLAY_VALUE__PROP);
		out.value(getDisplayValue());
		out.name(LOCALE__PROP);
		out.value(getLocale());
		out.name(FIRST_DAY_OF_WEEK__PROP);
		out.value(getFirstDayOfWeek());
		out.name(HOUR_CYCLE__PROP);
		getHourCycle().writeTo(out);
		out.name(UTC_OFFSETS__PROP);
		out.beginArray();
		for (com.top_logic.layout.react.state.UtcOffset x : getUtcOffsets()) {
			x.writeTo(out);
		}
		out.endArray();
	}

	@Override
	protected void readField(de.haumacher.msgbuf.json.JsonReader in, String field) throws java.io.IOException {
		switch (field) {
			case INPUT_TYPE__PROP: setInputType(com.top_logic.layout.react.state.DatePickerState.InputType.readInputType(in)); break;
			case PRECISION__PROP: setPrecision(com.top_logic.layout.react.state.DatePickerState.Precision.readPrecision(in)); break;
			case DISPLAY_VALUE__PROP: setDisplayValue(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case LOCALE__PROP: setLocale(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case FIRST_DAY_OF_WEEK__PROP: setFirstDayOfWeek(in.nextInt()); break;
			case HOUR_CYCLE__PROP: setHourCycle(com.top_logic.layout.react.state.DatePickerState.HourCycle.readHourCycle(in)); break;
			case UTC_OFFSETS__PROP: {
				java.util.List<com.top_logic.layout.react.state.UtcOffset> newValue = new java.util.ArrayList<>();
				in.beginArray();
				while (in.hasNext()) {
					newValue.add(com.top_logic.layout.react.state.UtcOffset.readUtcOffset(in));
				}
				in.endArray();
				setUtcOffsets(newValue);
			}
			break;
			default: super.readField(in, field);
		}
	}

}
