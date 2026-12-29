package com.top_logic.layout.react.protocol;

/**
 * Tells the client to open the overview of the keyboard shortcuts of the page: the keys in force
 * where the user is, with what they do.
 *
 * <p>
 * Sent by a command of the user, e.g. the entry "Keyboard shortcuts" of the user menu. The client
 * opens the same overview as with the key {@code ?}.
 * </p>
 */
public interface ShowShortcutsEvent extends com.top_logic.layout.react.protocol.SSEEvent {

	/**
	 * Creates a {@link com.top_logic.layout.react.protocol.ShowShortcutsEvent} instance.
	 */
	static com.top_logic.layout.react.protocol.ShowShortcutsEvent create() {
		return new com.top_logic.layout.react.protocol.impl.ShowShortcutsEvent_Impl();
	}

	/** Identifier for the {@link com.top_logic.layout.react.protocol.ShowShortcutsEvent} type in JSON format. */
	String SHOW_SHORTCUTS_EVENT__TYPE = "ShowShortcutsEvent";

	/** Reads a new instance from the given reader. */
	static com.top_logic.layout.react.protocol.ShowShortcutsEvent readShowShortcutsEvent(de.haumacher.msgbuf.json.JsonReader in) throws java.io.IOException {
		com.top_logic.layout.react.protocol.impl.ShowShortcutsEvent_Impl result = new com.top_logic.layout.react.protocol.impl.ShowShortcutsEvent_Impl();
		result.readContent(in);
		return result;
	}

}
