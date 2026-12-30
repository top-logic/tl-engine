package com.top_logic.layout.react.protocol;

/**
 * Instructs the target window to focus a previously opened window, or to open it again if the user
 * has closed it.
 */
public interface WindowFocusEvent extends com.top_logic.layout.react.protocol.SSEEvent {

	/**
	 * Creates a {@link com.top_logic.layout.react.protocol.WindowFocusEvent} instance.
	 */
	static com.top_logic.layout.react.protocol.WindowFocusEvent create() {
		return new com.top_logic.layout.react.protocol.impl.WindowFocusEvent_Impl();
	}

	/** Identifier for the {@link com.top_logic.layout.react.protocol.WindowFocusEvent} type in JSON format. */
	String WINDOW_FOCUS_EVENT__TYPE = "WindowFocusEvent";

	/** @see #getTargetWindowId() */
	String TARGET_WINDOW_ID__PROP = "targetWindowId";

	/** @see #getWindowId() */
	String WINDOW_ID__PROP = "windowId";

	/** @see #getFocusCount() */
	String FOCUS_COUNT__PROP = "focusCount";

	/** @see #getWidth() */
	String WIDTH__PROP = "width";

	/** @see #getHeight() */
	String HEIGHT__PROP = "height";

	/** @see #isResizable() */
	String RESIZABLE__PROP = "resizable";

	/**
	 * The window ID of the window that opened the target.
	 */
	String getTargetWindowId();

	/**
	 * @see #getTargetWindowId()
	 */
	com.top_logic.layout.react.protocol.WindowFocusEvent setTargetWindowId(String value);

	/**
	 * The window ID to focus.
	 */
	String getWindowId();

	/**
	 * @see #getWindowId()
	 */
	com.top_logic.layout.react.protocol.WindowFocusEvent setWindowId(String value);

	/**
	 * The number of this request among those to focus the window, starting with one.
	 */
	int getFocusCount();

	/**
	 * @see #getFocusCount()
	 */
	com.top_logic.layout.react.protocol.WindowFocusEvent setFocusCount(int value);

	/**
	 * Width in pixels of the window if it is opened again.
	 */
	int getWidth();

	/**
	 * @see #getWidth()
	 */
	com.top_logic.layout.react.protocol.WindowFocusEvent setWidth(int value);

	/**
	 * Height in pixels of the window if it is opened again.
	 */
	int getHeight();

	/**
	 * @see #getHeight()
	 */
	com.top_logic.layout.react.protocol.WindowFocusEvent setHeight(int value);

	/**
	 * Whether the window is resizable if it is opened again.
	 */
	boolean isResizable();

	/**
	 * @see #isResizable()
	 */
	com.top_logic.layout.react.protocol.WindowFocusEvent setResizable(boolean value);

	/** Reads a new instance from the given reader. */
	static com.top_logic.layout.react.protocol.WindowFocusEvent readWindowFocusEvent(de.haumacher.msgbuf.json.JsonReader in) throws java.io.IOException {
		com.top_logic.layout.react.protocol.impl.WindowFocusEvent_Impl result = new com.top_logic.layout.react.protocol.impl.WindowFocusEvent_Impl();
		result.readContent(in);
		return result;
	}

}
