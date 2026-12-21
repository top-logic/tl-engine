package com.top_logic.layout.react.protocol;

/**
 * Instructs the target window to show a new title: a window the server opened, whose content
 * changed its title.
 */
public interface WindowTitleEvent extends com.top_logic.layout.react.protocol.SSEEvent {

	/**
	 * Creates a {@link com.top_logic.layout.react.protocol.WindowTitleEvent} instance.
	 */
	static com.top_logic.layout.react.protocol.WindowTitleEvent create() {
		return new com.top_logic.layout.react.protocol.impl.WindowTitleEvent_Impl();
	}

	/** Identifier for the {@link com.top_logic.layout.react.protocol.WindowTitleEvent} type in JSON format. */
	String WINDOW_TITLE_EVENT__TYPE = "WindowTitleEvent";

	/** @see #getTargetWindowId() */
	String TARGET_WINDOW_ID__PROP = "targetWindowId";

	/** @see #getTitle() */
	String TITLE__PROP = "title";

	/**
	 * The window ID that shows the title (for client-side filtering).
	 */
	String getTargetWindowId();

	/**
	 * @see #getTargetWindowId()
	 */
	com.top_logic.layout.react.protocol.WindowTitleEvent setTargetWindowId(String value);

	/**
	 * The title to show.
	 */
	String getTitle();

	/**
	 * @see #getTitle()
	 */
	com.top_logic.layout.react.protocol.WindowTitleEvent setTitle(String value);

	/** Reads a new instance from the given reader. */
	static com.top_logic.layout.react.protocol.WindowTitleEvent readWindowTitleEvent(de.haumacher.msgbuf.json.JsonReader in) throws java.io.IOException {
		com.top_logic.layout.react.protocol.impl.WindowTitleEvent_Impl result = new com.top_logic.layout.react.protocol.impl.WindowTitleEvent_Impl();
		result.readContent(in);
		return result;
	}

}
