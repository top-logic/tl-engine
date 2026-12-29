/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.channel;

/**
 * A reference to a {@link ViewChannel} used in configuration attributes.
 *
 * <p>
 * A plain name references a channel of the view the reference is written in. A name with the
 * prefix {@link #WINDOW_PREFIX} references a window channel: a channel the application shell
 * declares for the whole browser window, see {@link WindowChannels}. The two are separate
 * namespaces: a view may declare a channel of the same name as a window channel, and the
 * reference with the prefix still reaches the window channel.
 * </p>
 */
public class ChannelRef {

	/**
	 * Prefix of a reference to a window channel, followed by the name of the channel.
	 *
	 * @see #isWindow()
	 */
	public static final String WINDOW_PREFIX = "window:";

	private final String _channelName;

	private final boolean _window;

	/**
	 * Creates a reference to a channel of the view the reference is resolved in.
	 *
	 * @param channelName
	 *        The name of the referenced channel.
	 */
	public ChannelRef(String channelName) {
		this(channelName, false);
	}

	/**
	 * Creates a {@link ChannelRef}.
	 *
	 * @param channelName
	 *        The name of the referenced channel, without {@link #WINDOW_PREFIX}.
	 * @param window
	 *        Whether the reference names a window channel, see {@link #isWindow()}.
	 */
	public ChannelRef(String channelName, boolean window) {
		_channelName = channelName;
		_window = window;
	}

	/**
	 * Creates a reference to the window channel of the given name.
	 *
	 * @param channelName
	 *        The name the application shell declares the channel with.
	 */
	public static ChannelRef window(String channelName) {
		return new ChannelRef(channelName, true);
	}

	/**
	 * Parses the textual form of a reference: a channel name, or {@link #WINDOW_PREFIX} followed by
	 * the name of a window channel.
	 *
	 * @param text
	 *        The textual form, see {@link #toString()}.
	 * @return The reference.
	 */
	public static ChannelRef parse(String text) {
		String spec = text.trim();
		if (spec.startsWith(WINDOW_PREFIX)) {
			return window(spec.substring(WINDOW_PREFIX.length()).trim());
		}
		return new ChannelRef(spec);
	}

	/**
	 * The name of the referenced channel, without {@link #WINDOW_PREFIX}.
	 */
	public String getChannelName() {
		return _channelName;
	}

	/**
	 * Whether this reference names a window channel of the current browser window instead of a
	 * channel of the view.
	 *
	 * @see WindowChannels#channel(String)
	 */
	public boolean isWindow() {
		return _window;
	}

	/**
	 * The textual form of this reference, as {@link #parse(String)} reads it.
	 */
	@Override
	public String toString() {
		return _window ? WINDOW_PREFIX + _channelName : _channelName;
	}

	@Override
	public boolean equals(Object obj) {
		if (this == obj) {
			return true;
		}
		if (!(obj instanceof ChannelRef other)) {
			return false;
		}
		return _window == other._window && _channelName.equals(other._channelName);
	}

	@Override
	public int hashCode() {
		return _channelName.hashCode() * 2 + (_window ? 1 : 0);
	}
}
