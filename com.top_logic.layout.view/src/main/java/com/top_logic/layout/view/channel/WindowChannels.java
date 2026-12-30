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
import java.util.function.Function;

import com.top_logic.base.context.TLSubSessionContext;
import com.top_logic.basic.col.TypedAnnotatable;
import com.top_logic.basic.col.TypedAnnotatable.Property;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.util.TLContextManager;

/**
 * The window channels of one browser window: channels every view of the window reaches by name.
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
 * So the application shell declares window channels (see
 * {@link com.top_logic.layout.view.element.AppShellElement.Config#getWindowChannels()}), and every
 * view of the window references one with the prefix {@link ChannelRef#WINDOW_PREFIX}, for example
 * as the target of a {@link FeedChannelElement}. Java code of the window gets one with
 * {@link #channel(String)}.
 * </p>
 *
 * <h2>Scope</h2>
 *
 * <p>
 * One register per browser window: it is a property of the window's sub-session, and each browser
 * window has a sub-session of its own. A window whose view has no application shell has no window
 * channels. Code that runs in a sub-session derived from the window's - background work for the
 * window - finds the register of the window
 * ({@link ReactWindowRegistry#windowSubSession(TLSubSessionContext)}).
 * </p>
 */
public final class WindowChannels {

	private static final Property<WindowChannels> REGISTER =
		TypedAnnotatable.property(WindowChannels.class, "tl.view.windowChannels");

	private final Map<String, ViewChannel> _channels = new HashMap<>();

	private final Function<String, ViewChannel> _missing;

	private WindowChannels(Function<String, ViewChannel> missing) {
		_missing = missing;
	}

	/**
	 * Window channels of a page that is built without being displayed in a browser window, to check
	 * it, say.
	 *
	 * <p>
	 * Established as {@link ViewContext#withScope(Class, Object) scope} of the page, they take the
	 * place of the ones of the browser window the current thread works for, which the page then
	 * neither reads nor changes.
	 * </p>
	 *
	 * @param missing
	 *        Creates the channel for a name nothing in the page declares, {@code null} for a name no
	 *        channel exists for.
	 */
	public static WindowChannels undisplayed(Function<String, ViewChannel> missing) {
		return new WindowChannels(missing);
	}

	/**
	 * The window channels views built in the given context reach and declare.
	 *
	 * @return {@code null} without a browser window.
	 */
	public static WindowChannels of(ViewContext context) {
		WindowChannels own = context.getScope(WindowChannels.class);
		if (own != null) {
			return own;
		}
		TypedAnnotatable window = TLContextManager.getSubSession();
		return window == null ? null : register(windowScope(window));
	}

	/**
	 * The channel of the given name.
	 *
	 * @return {@code null} when there is no window channel of that name.
	 */
	public synchronized ViewChannel get(String name) {
		ViewChannel channel = _channels.get(name);
		if (channel == null) {
			channel = _missing.apply(name);
			if (channel != null) {
				_channels.put(name, channel);
			}
		}
		return channel;
	}

	/**
	 * The names of the channels.
	 */
	public synchronized List<String> getNames() {
		return new ArrayList<>(_channels.keySet());
	}

	/**
	 * Makes a channel reachable under the given name, in place of one registered before.
	 */
	public synchronized void put(String name, ViewChannel channel) {
		_channels.put(name, channel);
	}

	/**
	 * Undoes {@link #put(String, ViewChannel)}. Nothing is removed when the name holds another channel
	 * by now.
	 */
	public synchronized void remove(String name, ViewChannel channel) {
		_channels.remove(name, channel);
	}

	/**
	 * A window channel of the current browser window.
	 *
	 * <p>
	 * For Java code that runs in a request of the window or in work derived from it, for example
	 * a command of a control. Write to the channel with {@link ViewChannel#set(Object)}.
	 * </p>
	 *
	 * @param name
	 *        The name the application shell declares the channel with, without
	 *        {@link ChannelRef#WINDOW_PREFIX}.
	 * @return The channel, or <code>null</code> when the window has no window channel of that name.
	 */
	public static ViewChannel channel(String name) {
		WindowChannels register = currentRegister();
		return register == null || name == null ? null : register.get(name);
	}

	/**
	 * The names of the window channels of the current browser window.
	 */
	public static List<String> names() {
		WindowChannels register = currentRegister();
		return register == null ? List.of() : register.getNames();
	}

	/**
	 * Makes a channel reachable as window channel under the given name in the given window.
	 *
	 * <p>
	 * A channel registered before under the same name is replaced.
	 * </p>
	 *
	 * @param window
	 *        The sub-session of the browser window, or one derived from it.
	 */
	public static void register(TypedAnnotatable window, String name, ViewChannel channel) {
		register(windowScope(window)).put(name, channel);
	}

	/**
	 * Undoes {@link #register(TypedAnnotatable, String, ViewChannel)}, when the declaring shell goes
	 * away.
	 *
	 * <p>
	 * Nothing is removed when the name holds another channel by now.
	 * </p>
	 */
	public static void withdraw(TypedAnnotatable window, String name, ViewChannel channel) {
		WindowChannels register = windowScope(window).get(REGISTER);
		if (register != null) {
			register.remove(name, channel);
		}
	}

	private static WindowChannels currentRegister() {
		TypedAnnotatable window = TLContextManager.getSubSession();
		if (window == null) {
			return null;
		}
		return windowScope(window).get(REGISTER);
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
			register = new WindowChannels(name -> null);
			window.set(REGISTER, register);
		}
		return register;
	}

}
