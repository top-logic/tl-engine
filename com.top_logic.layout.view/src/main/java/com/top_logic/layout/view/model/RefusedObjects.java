/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.model;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.function.Function;

import com.top_logic.basic.Logger;
import com.top_logic.layout.view.channel.ChannelNotificationScope;
import com.top_logic.layout.view.channel.ChannelVetoException;
import com.top_logic.layout.view.channel.DeletedObjects;
import com.top_logic.layout.view.channel.ViewChannel;

/**
 * Keeps the objects a selector has an element for, but refuses to select, off the channel holding
 * its selection.
 *
 * <p>
 * An object the selector has no element for is not refused: it stays on the channel. So does a
 * deleted object, which the selector is not asked about.
 * </p>
 *
 * <p>
 * The channel is written after the notification in progress has completed (see
 * {@link ChannelNotificationScope}), so that every listener is told about the reduced value last.
 * Since a write only ever takes objects out of the value, several selectors bound to one channel,
 * each refusing others, come to rest.
 * </p>
 *
 * @see SelectionChannelBinding
 * @see TreeSelectionBinding
 */
final class RefusedObjects {

	private final ViewChannel _channel;

	private final ChannelObjects _channelObjects;

	private final Function<? super Set<Object>, ? extends Set<Object>> _refusedKeys;

	/** Whether a {@link #withdraw()} waits for the notification in progress to complete. */
	private boolean _scheduled;

	private boolean _disposed;

	/**
	 * Creates {@link RefusedObjects}.
	 *
	 * @param channel
	 *        The channel holding the selection.
	 * @param channelObjects
	 *        How the keys of the elements are represented on the channel.
	 * @param refusedKeys
	 *        Answers those of the given keys the selector has an element for, but refuses to select.
	 */
	RefusedObjects(ViewChannel channel, ChannelObjects channelObjects,
			Function<? super Set<Object>, ? extends Set<Object>> refusedKeys) {
		_channel = channel;
		_channelObjects = channelObjects;
		_refusedKeys = refusedKeys;
	}

	/**
	 * Those of the given keys the selector has an element for, but refuses to select, without the
	 * ones of deleted objects.
	 */
	Set<Object> among(Collection<?> keys) {
		Set<Object> existing = new LinkedHashSet<>();
		for (Object key : keys) {
			if (key != null && !DeletedObjects.isDeleted(key)) {
				existing.add(key);
			}
		}
		return existing.isEmpty() ? Set.of() : _refusedKeys.apply(existing);
	}

	/**
	 * The given channel value without the refused objects: one remaining object as itself, several
	 * as their {@link Set}, none as {@code null}.
	 *
	 * @return The very same value, if it names no refused object.
	 */
	Object accepted(Object value) {
		if (value == null) {
			return null;
		}
		Set<Object> refused = among(_channelObjects.toKeys(value));
		if (refused.isEmpty()) {
			return value;
		}
		Set<Object> remaining = new LinkedHashSet<>();
		if (value instanceof Collection<?> objects) {
			for (Object object : objects) {
				if (!refused.contains(_channelObjects.fromChannel(object))) {
					remaining.add(object);
				}
			}
		}
		return switch (remaining.size()) {
			case 0 -> null;
			case 1 -> remaining.iterator().next();
			default -> remaining;
		};
	}

	/**
	 * Takes the refused objects out of the value of the channel.
	 *
	 * <p>
	 * A channel that is not {@link ViewChannel#isWritable() writable} keeps its value, and so does
	 * one refusing the write for unsaved changes.
	 * </p>
	 */
	void withdraw() {
		if (_scheduled || !_channel.isWritable()) {
			return;
		}
		_scheduled = true;
		ChannelNotificationScope.current().afterNotification(this::write);
	}

	private void write() {
		_scheduled = false;
		if (_disposed) {
			return;
		}
		// The value may have changed since the write was asked for.
		Object value = _channel.get();
		Object accepted = accepted(value);
		if (accepted == value) {
			return;
		}
		try {
			_channel.set(accepted);
		} catch (ChannelVetoException ex) {
			// Nobody asked for this write, so there is nobody to decide about the unsaved changes.
			Logger.debug("Objects that cannot be selected stay on the channel: " + ex.getMessage(),
				RefusedObjects.class);
		}
	}

	/**
	 * Drops a {@link #withdraw() write} still waiting, when the selector goes away.
	 */
	void dispose() {
		_disposed = true;
	}

}
