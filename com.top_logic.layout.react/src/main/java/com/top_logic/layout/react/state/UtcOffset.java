package com.top_logic.layout.react.state;

/**
 * The offset of a time zone from UTC, from some point in time on.
 */
public interface UtcOffset extends de.haumacher.msgbuf.data.DataObject {

	/**
	 * Creates a {@link com.top_logic.layout.react.state.UtcOffset} instance.
	 */
	static com.top_logic.layout.react.state.UtcOffset create() {
		return new com.top_logic.layout.react.state.impl.UtcOffset_Impl();
	}

	/** Identifier for the {@link com.top_logic.layout.react.state.UtcOffset} type in JSON format. */
	String UTC_OFFSET__TYPE = "UtcOffset";

	/** @see #getOffset() */
	String OFFSET__PROP = "offset";

	/** @see #getFrom() */
	String FROM__PROP = "from";

	/**
	 * The offset in milliseconds, positive east of UTC.
	 */
	long getOffset();

	/**
	 * @see #getOffset()
	 */
	com.top_logic.layout.react.state.UtcOffset setOffset(long value);

	/**
	 * The point in time from which on the offset applies, in milliseconds since the epoch. Absent
	 * for the first offset of a list.
	 */
	Long getFrom();

	/**
	 * @see #getFrom()
	 */
	com.top_logic.layout.react.state.UtcOffset setFrom(Long value);

	/**
	 * Checks, whether {@link #getFrom()} has a value.
	 */
	boolean hasFrom();

	/** Reads a new instance from the given reader. */
	static com.top_logic.layout.react.state.UtcOffset readUtcOffset(de.haumacher.msgbuf.json.JsonReader in) throws java.io.IOException {
		com.top_logic.layout.react.state.impl.UtcOffset_Impl result = new com.top_logic.layout.react.state.impl.UtcOffset_Impl();
		result.readContent(in);
		return result;
	}

}
