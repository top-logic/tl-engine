package com.top_logic.layout.react.protocol.impl;

/**
 * Implementation of {@link com.top_logic.layout.react.protocol.ShowShortcutsEvent}.
 */
public class ShowShortcutsEvent_Impl extends com.top_logic.layout.react.protocol.impl.SSEEvent_Impl implements com.top_logic.layout.react.protocol.ShowShortcutsEvent {

	/**
	 * Creates a {@link ShowShortcutsEvent_Impl} instance.
	 *
	 * @see com.top_logic.layout.react.protocol.ShowShortcutsEvent#create()
	 */
	public ShowShortcutsEvent_Impl() {
		super();
	}

	@Override
	public TypeKind kind() {
		return TypeKind.SHOW_SHORTCUTS_EVENT;
	}

	@Override
	public String jsonType() {
		return SHOW_SHORTCUTS_EVENT__TYPE;
	}

	@Override
	public <R,A,E extends Throwable> R visit(com.top_logic.layout.react.protocol.SSEEvent.Visitor<R,A,E> v, A arg) throws E {
		return v.visit(this, arg);
	}

}
