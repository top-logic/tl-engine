/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.channel;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.top_logic.base.context.TLSubSessionContext;
import com.top_logic.basic.col.TypedAnnotatable;
import com.top_logic.basic.col.TypedAnnotatable.Property;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.util.TLContextManager;

/**
 * Channels of one view that every view of the same browser window reaches by name.
 *
 * <h2>Why this exists</h2>
 *
 * <p>
 * A channel resolves in the view that declares it. A view embedded with {@code <view-ref>} reaches a
 * channel of the enclosing view only through a {@code <bind>}, which has to be repeated on every
 * level of embedding. Some views cannot get a {@code <bind>} at all:
 * </p>
 * <ul>
 * <li>A frame of a {@code <tile-stack>}: it gets a context of its own with copies of its push
 * parameters only.</li>
 * <li>A view that a control builds itself: it has only the channels its own element was configured
 * with.</li>
 * </ul>
 *
 * <p>
 * So a view - typically the application shell - names its channels once with
 * {@code <window-channels>} ({@link WindowChannelsElement}), and this register keeps them for the
 * browser window. {@code <feed-window-channel>} ({@link FeedWindowChannelElement}) in any view of
 * the window writes into one of them, and Java code of the window gets one with
 * {@link #channel(String)}.
 * </p>
 *
 * <h2>Scope</h2>
 *
 * <p>
 * One register per browser window: it is a property of the window's sub-session, and each browser
 * window has a sub-session of its own. A new window has an empty register. Code that runs in a
 * sub-session derived from the window's - background work for the window - finds the register of
 * the window ({@link ReactWindowRegistry#windowSubSession(TLSubSessionContext)}).
 * </p>
 *
 * <h2>Values of displayed views</h2>
 *
 * <p>
 * Each channel keeps a list of the views that feed it, most recent last. The channel holds the value
 * of the most recent one. When a view withdraws, the channel holds the value of the view before it,
 * or <code>null</code> when no view is left. So the channel always holds a value of a view that is
 * on screen.
 * </p>
 */
public final class WindowChannels {

	private static final Property<WindowChannels> REGISTER =
		TypedAnnotatable.property(WindowChannels.class, "tl.view.windowChannels");

	private final Map<String, Slot> _slots = new HashMap<>();

	private WindowChannels() {
		// Created by register(TypedAnnotatable) only.
	}

	/**
	 * A window channel of the current browser window.
	 *
	 * <p>
	 * For Java code that runs in a request of the window or in work derived from it, for example a
	 * command of a control. Write to the channel with {@link ViewChannel#set(Object)}.
	 * </p>
	 *
	 * @param name
	 *        The name in {@code <window-channels channels="...">}.
	 * @return The channel, or <code>null</code> when the window has no window channel of that name.
	 */
	public static ViewChannel channel(String name) {
		TypedAnnotatable window = TLContextManager.getSubSession();
		if (window == null || name == null) {
			return null;
		}
		WindowChannels register = windowScope(window).get(REGISTER);
		if (register == null) {
			return null;
		}
		synchronized (register) {
			Slot slot = register._slots.get(name);
			return slot == null ? null : slot._channel;
		}
	}

	/**
	 * Makes a channel reachable under its name in the given window.
	 *
	 * <p>
	 * When views already fed a value for this name, the channel gets the value of the most recent
	 * one.
	 * </p>
	 *
	 * @param window
	 *        The sub-session of the browser window, or one derived from it.
	 */
	public static void publish(TypedAnnotatable window, String name, ViewChannel channel) {
		WindowChannels register = register(windowScope(window));
		synchronized (register) {
			Slot slot = register.slot(name);
			slot._channel = channel;
			if (!slot._feeds.isEmpty()) {
				slot.apply();
			}
		}
	}

	/**
	 * Undoes {@link #publish(TypedAnnotatable, String, ViewChannel)}, when the publishing view goes
	 * away.
	 */
	public static void withdraw(TypedAnnotatable window, String name, ViewChannel channel) {
		WindowChannels register = windowScope(window).get(REGISTER);
		if (register == null) {
			return;
		}
		synchronized (register) {
			Slot slot = register._slots.get(name);
			if (slot != null && slot._channel == channel) {
				slot._channel = null;
			}
		}
	}

	/**
	 * Records the value of a view that is on screen.
	 *
	 * @param feed
	 *        The writer of the value, for example the control of the view. Identity counts.
	 * @param value
	 *        The value. <code>null</code> removes the writer, as
	 *        {@link #unfeed(TypedAnnotatable, String, Object)} does.
	 */
	public static void feed(TypedAnnotatable window, String name, Object feed, Object value) {
		WindowChannels register = register(windowScope(window));
		synchronized (register) {
			Slot slot = register.slot(name);
			slot.remove(feed);
			if (value != null) {
				slot._feeds.add(new Feed(feed, value));
			}
			slot.apply();
		}
	}

	/**
	 * Removes the value of a view that left the screen.
	 *
	 * <p>
	 * The channel then holds the value of the view before it. A writer that wrote nothing changes
	 * nothing, so it cannot clear the value of another view.
	 * </p>
	 */
	public static void unfeed(TypedAnnotatable window, String name, Object feed) {
		WindowChannels register = windowScope(window).get(REGISTER);
		if (register == null) {
			return;
		}
		synchronized (register) {
			Slot slot = register._slots.get(name);
			if (slot != null && slot.remove(feed)) {
				slot.apply();
			}
		}
	}

	private Slot slot(String name) {
		return _slots.computeIfAbsent(name, x -> new Slot());
	}

	private static TypedAnnotatable windowScope(TypedAnnotatable scope) {
		if (scope instanceof TLSubSessionContext subSession) {
			return ReactWindowRegistry.windowSubSession(subSession);
		}
		return scope;
	}

	private static synchronized WindowChannels register(TypedAnnotatable window) {
		WindowChannels register = window.get(REGISTER);
		if (register == null) {
			register = new WindowChannels();
			window.set(REGISTER, register);
		}
		return register;
	}

	private static final class Slot {

		ViewChannel _channel;

		final List<Feed> _feeds = new ArrayList<>();

		boolean remove(Object feed) {
			return _feeds.removeIf(entry -> entry.feed() == feed);
		}

		void apply() {
			if (_channel != null) {
				_channel.set(_feeds.isEmpty() ? null : _feeds.get(_feeds.size() - 1).value());
			}
		}
	}

	private record Feed(Object feed, Object value) {
		// Data only.
	}

}
