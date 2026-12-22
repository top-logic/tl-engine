package com.top_logic.layout.react.protocol;

/**
 * Tells the client to copy a text a command computed to the clipboard.
 *
 * <p>
 * A browser permits writing to the clipboard only shortly after an action of the user, so the client
 * reports with the command <code>copyTextOutcome</code> whether the text was copied.
 * </p>
 */
public interface CopyTextEvent extends com.top_logic.layout.react.protocol.SSEEvent {

	/**
	 * Creates a {@link com.top_logic.layout.react.protocol.CopyTextEvent} instance.
	 */
	static com.top_logic.layout.react.protocol.CopyTextEvent create() {
		return new com.top_logic.layout.react.protocol.impl.CopyTextEvent_Impl();
	}

	/** Identifier for the {@link com.top_logic.layout.react.protocol.CopyTextEvent} type in JSON format. */
	String COPY_TEXT_EVENT__TYPE = "CopyTextEvent";

	/** @see #getKey() */
	String KEY__PROP = "key";

	/** @see #getText() */
	String TEXT__PROP = "text";

	/** @see #isConfirm() */
	String CONFIRM__PROP = "confirm";

	/**
	 * The key naming this text in the report of the client.
	 */
	String getKey();

	/**
	 * @see #getKey()
	 */
	com.top_logic.layout.react.protocol.CopyTextEvent setKey(String value);

	/**
	 * The text to copy.
	 */
	String getText();

	/**
	 * @see #getText()
	 */
	com.top_logic.layout.react.protocol.CopyTextEvent setText(String value);

	/**
	 * Whether the client reports a success, which the server then confirms to the user. A refusal is
	 * always reported.
	 */
	boolean isConfirm();

	/**
	 * @see #isConfirm()
	 */
	com.top_logic.layout.react.protocol.CopyTextEvent setConfirm(boolean value);

	/** Reads a new instance from the given reader. */
	static com.top_logic.layout.react.protocol.CopyTextEvent readCopyTextEvent(de.haumacher.msgbuf.json.JsonReader in) throws java.io.IOException {
		com.top_logic.layout.react.protocol.impl.CopyTextEvent_Impl result = new com.top_logic.layout.react.protocol.impl.CopyTextEvent_Impl();
		result.readContent(in);
		return result;
	}

}
