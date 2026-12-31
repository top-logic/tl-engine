package com.top_logic.layout.react.state;

/**
 * State of a field for a date, a time of day, or both, the component {@code TLDatePicker}.
 *
 * The {@link #getValue()} is the ISO form of the value for the {@link #getInputType()}, a
 * string (e.g. {@code 2026-06-01}, {@code 14:30}, {@code 2026-06-01T14:30}). A time of day is
 * written with its seconds when the field has the {@link #getPrecision()} of seconds (e.g.
	 * {@code 14:30:15}, {@code 2026-06-01T14:30:15}). The client sends a value in this form, or as the
 * text the user has typed in the format of the {@link #getDisplayValue()}.
 *
 * A typed value is held back until the field is left or Enter is pressed
 * ({@link #isSendValueOnBlur()}); a value chosen in the popover of the field is sent at once.
 *
 * A field that is not {@link #isMandatory()} offers a
 * button that empties it at once while it is editable and holds a value.
 */
public interface DatePickerState extends com.top_logic.layout.react.state.TypingFieldState {

	/**
	 * The part of a point in time a field edits.
	 */
	public enum InputType implements de.haumacher.msgbuf.data.ProtocolEnum {

		/**
		 * A date without a time of day.
		 */
		DATE("date"),

		/**
		 * A time of day without a date.
		 */
		TIME("time"),

		/**
		 * A date with a time of day.
		 */
		DATE_TIME("datetime-local"),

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
				case "date": return DATE;
				case "time": return TIME;
				case "datetime-local": return DATE_TIME;
			}
			return DATE;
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
	 * The smallest unit of a time of day a field edits.
	 */
	public enum Precision implements de.haumacher.msgbuf.data.ProtocolEnum {

		/**
		 * A time of day is edited in hours and minutes.
		 */
		MINUTES("minutes"),

		/**
		 * A time of day is edited in hours, minutes and seconds.
		 */
		SECONDS("seconds"),

		;

		private final String _protocolName;

		private Precision(String protocolName) {
			_protocolName = protocolName;
		}

		/**
		 * The protocol name of a {@link Precision} constant.
		 *
		 * @see #valueOfProtocol(String)
		 */
		@Override
		public String protocolName() {
			return _protocolName;
		}

		/** Looks up a {@link Precision} constant by it's protocol name. */
		public static Precision valueOfProtocol(String protocolName) {
			if (protocolName == null) { return null; }
			switch (protocolName) {
				case "minutes": return MINUTES;
				case "seconds": return SECONDS;
			}
			return MINUTES;
		}

		/** Writes this instance to the given output. */
		public final void writeTo(de.haumacher.msgbuf.json.JsonWriter out) throws java.io.IOException {
			out.value(protocolName());
		}

		/** Reads a new instance from the given reader. */
		public static Precision readPrecision(de.haumacher.msgbuf.json.JsonReader in) throws java.io.IOException {
			return valueOfProtocol(in.nextString());
		}
	}

	/**
	 * How a clock counts the hours.
	 */
	public enum HourCycle implements de.haumacher.msgbuf.data.ProtocolEnum {

		/**
		 * From 0 to 23.
		 */
		H_23("h23"),

		/**
		 * From 1 to 12 in each half of the day.
		 */
		H_12("h12"),

		;

		private final String _protocolName;

		private HourCycle(String protocolName) {
			_protocolName = protocolName;
		}

		/**
		 * The protocol name of a {@link HourCycle} constant.
		 *
		 * @see #valueOfProtocol(String)
		 */
		@Override
		public String protocolName() {
			return _protocolName;
		}

		/** Looks up a {@link HourCycle} constant by it's protocol name. */
		public static HourCycle valueOfProtocol(String protocolName) {
			if (protocolName == null) { return null; }
			switch (protocolName) {
				case "h23": return H_23;
				case "h12": return H_12;
			}
			return H_23;
		}

		/** Writes this instance to the given output. */
		public final void writeTo(de.haumacher.msgbuf.json.JsonWriter out) throws java.io.IOException {
			out.value(protocolName());
		}

		/** Reads a new instance from the given reader. */
		public static HourCycle readHourCycle(de.haumacher.msgbuf.json.JsonReader in) throws java.io.IOException {
			return valueOfProtocol(in.nextString());
		}
	}

	/**
	 * Creates a {@link com.top_logic.layout.react.state.DatePickerState} instance.
	 */
	static com.top_logic.layout.react.state.DatePickerState create() {
		return new com.top_logic.layout.react.state.impl.DatePickerState_Impl();
	}

	/** Identifier for the {@link com.top_logic.layout.react.state.DatePickerState} type in JSON format. */
	String DATE_PICKER_STATE__TYPE = "DatePickerState";

	/** @see #getInputType() */
	String INPUT_TYPE__PROP = "inputType";

	/** @see #getPrecision() */
	String PRECISION__PROP = "precision";

	/** @see #getDisplayValue() */
	String DISPLAY_VALUE__PROP = "displayValue";

	/** @see #getLocale() */
	String LOCALE__PROP = "locale";

	/** @see #getFirstDayOfWeek() */
	String FIRST_DAY_OF_WEEK__PROP = "firstDayOfWeek";

	/** @see #getHourCycle() */
	String HOUR_CYCLE__PROP = "hourCycle";

	/** @see #getUtcOffsets() */
	String UTC_OFFSETS__PROP = "utcOffsets";

	/**
	 * The part of a point in time the field edits.
	 */
	com.top_logic.layout.react.state.DatePickerState.InputType getInputType();

	/**
	 * @see #getInputType()
	 */
	com.top_logic.layout.react.state.DatePickerState setInputType(com.top_logic.layout.react.state.DatePickerState.InputType value);

	/**
	 * The smallest unit of a time of day the field edits, the one its display format writes.
	 *
	 * A field with the precision of seconds lets the seconds be entered and writes them in the ISO
	 * {@link #getValue()}. A date without a time of day has the precision of minutes.
	 */
	com.top_logic.layout.react.state.DatePickerState.Precision getPrecision();

	/**
	 * @see #getPrecision()
	 */
	com.top_logic.layout.react.state.DatePickerState setPrecision(com.top_logic.layout.react.state.DatePickerState.Precision value);

	/**
	 * The text the field shows, whether it is editable or not: the value written in the display
	 * format of the field, or the input the field has rejected, as the user has entered it. Absent:
	 * the field is empty.
	 */
	String getDisplayValue();

	/**
	 * @see #getDisplayValue()
	 */
	com.top_logic.layout.react.state.DatePickerState setDisplayValue(String value);

	/**
	 * The language of the names of months and weekdays, the one of the current user, as a language
	 * tag (e.g. {@code de-DE}).
	 */
	String getLocale();

	/**
	 * @see #getLocale()
	 */
	com.top_logic.layout.react.state.DatePickerState setLocale(String value);

	/**
	 * The day a week starts with for the current user, from 0 (Sunday) to 6 (Saturday).
	 */
	int getFirstDayOfWeek();

	/**
	 * @see #getFirstDayOfWeek()
	 */
	com.top_logic.layout.react.state.DatePickerState setFirstDayOfWeek(int value);

	/**
	 * How the hours of a time of day are counted, the way the display format of the field writes
	 * them. A date without a time of day has {@link HourCycle#H_23}.
	 */
	com.top_logic.layout.react.state.DatePickerState.HourCycle getHourCycle();

	/**
	 * @see #getHourCycle()
	 */
	com.top_logic.layout.react.state.DatePickerState setHourCycle(com.top_logic.layout.react.state.DatePickerState.HourCycle value);

	/**
	 * The offsets of the time zone the field edits its value in, by which the client reads the
	 * current time: today, and the time of day an empty field starts from. The offset now, followed
	 * by the next changes. Read with the function {@code wallClock} of {@code tl-react-bridge}.
	 */
	java.util.List<com.top_logic.layout.react.state.UtcOffset> getUtcOffsets();

	/**
	 * @see #getUtcOffsets()
	 */
	com.top_logic.layout.react.state.DatePickerState setUtcOffsets(java.util.List<? extends com.top_logic.layout.react.state.UtcOffset> value);

	/**
	 * Adds a value to the {@link #getUtcOffsets()} list.
	 */
	com.top_logic.layout.react.state.DatePickerState addUtcOffset(com.top_logic.layout.react.state.UtcOffset value);

	/**
	 * Removes a value from the {@link #getUtcOffsets()} list.
	 */
	void removeUtcOffset(com.top_logic.layout.react.state.UtcOffset value);

	@Override
	com.top_logic.layout.react.state.DatePickerState setDebounceMs(long value);

	@Override
	com.top_logic.layout.react.state.DatePickerState setSendValueOnBlur(boolean value);

	@Override
	com.top_logic.layout.react.state.DatePickerState setSendWhileTyping(boolean value);

	@Override
	com.top_logic.layout.react.state.DatePickerState setCommitEdits(boolean value);

	@Override
	com.top_logic.layout.react.state.DatePickerState setValue(Object value);

	@Override
	com.top_logic.layout.react.state.DatePickerState setEditable(boolean value);

	@Override
	com.top_logic.layout.react.state.DatePickerState setDisabled(boolean value);

	@Override
	com.top_logic.layout.react.state.DatePickerState setMandatory(boolean value);

	@Override
	com.top_logic.layout.react.state.DatePickerState setNullable(boolean value);

	@Override
	com.top_logic.layout.react.state.DatePickerState setHasError(boolean value);

	@Override
	com.top_logic.layout.react.state.DatePickerState setErrorMessage(String value);

	@Override
	com.top_logic.layout.react.state.DatePickerState setHasWarnings(boolean value);

	@Override
	com.top_logic.layout.react.state.DatePickerState setLabel(String value);

	@Override
	com.top_logic.layout.react.state.DatePickerState setTooltip(String value);

	@Override
	com.top_logic.layout.react.state.DatePickerState setPlaceholder(String value);

	@Override
	com.top_logic.layout.react.state.DatePickerState setSubmitOnEnter(boolean value);

	@Override
	com.top_logic.layout.react.state.DatePickerState setCompact(boolean value);

	@Override
	com.top_logic.layout.react.state.DatePickerState setHidden(boolean value);

	@Override
	com.top_logic.layout.react.state.DatePickerState setCssClass(String value);

	@Override
	com.top_logic.layout.react.state.DatePickerState setFocus(int value);

	/** Reads a new instance from the given reader. */
	static com.top_logic.layout.react.state.DatePickerState readDatePickerState(de.haumacher.msgbuf.json.JsonReader in) throws java.io.IOException {
		com.top_logic.layout.react.state.impl.DatePickerState_Impl result = new com.top_logic.layout.react.state.impl.DatePickerState_Impl();
		result.readContent(in);
		return result;
	}

}
