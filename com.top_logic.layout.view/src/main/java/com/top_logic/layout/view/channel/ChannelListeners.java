/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.channel;

import java.util.List;

import com.top_logic.basic.listener.ListenerRegistration;
import com.top_logic.basic.listener.Registration;
import com.top_logic.basic.util.AbstractListeners;
import com.top_logic.layout.view.channel.ViewChannel.ChannelListener;

/**
 * The {@link ChannelListener}s registered on a {@link ViewChannel}.
 *
 * <p>
 * A notification calls the listeners whose registrations exist when it starts, and skips each one
 * whose registration is {@link Registration#dispose() disposed}
 * before the notification reaches it. A listener registered during a notification is first called
 * by the next one. The notification runs within the {@link ChannelNotificationScope} of the
 * current thread.
 * </p>
 */
final class ChannelListeners extends AbstractListeners<ChannelListener, ChannelListeners.Change> {

	/**
	 * A value change of a {@link ViewChannel}.
	 *
	 * @param oldValue
	 *        The value before the change.
	 * @param newValue
	 *        The value after the change.
	 */
	record Change(Object oldValue, Object newValue) {
		// Pure value.
	}

	private final ViewChannel _sender;

	/**
	 * The listeners told before the ones registered here, {@code null} while there is none.
	 *
	 * @see #registerGuard(ChannelListener)
	 */
	private ChannelListeners _guards;

	/**
	 * Creates {@link ChannelListeners}.
	 *
	 * @param sender
	 *        The channel the listeners observe.
	 */
	ChannelListeners(ViewChannel sender) {
		_sender = sender;
	}

	/**
	 * Registers a listener that is told before all others.
	 *
	 * @see ViewChannel#addGuardListener(ChannelListener)
	 */
	Registration registerGuard(ChannelListener listener) {
		if (_guards == null) {
			_guards = new ChannelListeners(_sender);
		}
		return _guards.register(listener);
	}

	/**
	 * Tells all listeners about a value change of the channel, those
	 * {@link #registerGuard(ChannelListener) told before all others} first.
	 *
	 * @param oldValue
	 *        The value before the change.
	 * @param newValue
	 *        The value after the change.
	 */
	void notifyChange(Object oldValue, Object newValue) {
		ChannelNotificationScope scope = ChannelNotificationScope.current();
		scope.enter();
		try {
			Change change = new Change(oldValue, newValue);
			if (_guards == null || !_guards.hasRegisteredListeners()) {
				notifyListeners(change);
				return;
			}
			// The listeners to call are the ones registered when the notification starts.
			List<ListenerRegistration<ChannelListener>> registrations = getRegistrations();
			_guards.notifyListeners(change);
			for (ListenerRegistration<ChannelListener> registration : registrations) {
				ChannelListener listener = registration.getListener();
				if (listener != null) {
					sendEvent(listener, change);
				}
			}
		} finally {
			scope.exit();
		}
	}

	@Override
	protected void sendEvent(ChannelListener listener, Change event) {
		listener.handleNewValue(_sender, event.oldValue(), event.newValue());
	}

}
