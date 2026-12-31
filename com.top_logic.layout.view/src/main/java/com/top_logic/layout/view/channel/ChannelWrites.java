/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.channel;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;

import com.top_logic.layout.react.dirty.ChannelVetoException;

/**
 * Writes of several channels that take effect together: where one channel refuses its value - for
 * good, or to ask about unsaved input first -, the channels written before it get their values back.
 *
 * <p>
 * {@link #setAll(Map)} does all of this in one call. A caller that has to restore something of its
 * own first {@link #set(ViewChannel, Object) writes} the channels one by one and
 * {@link #undo(RuntimeException) takes the writes back} itself.
 * </p>
 */
public final class ChannelWrites {

	private final Deque<Runnable> _undo = new ArrayDeque<>();

	/**
	 * Writes the given values to their channels, all of them or none.
	 *
	 * @param values
	 *        The values by channel, written in the order of the map.
	 * @throws ChannelVetoException
	 *         If the user has to be asked about unsaved input before one of the channels is written.
	 *         Its {@link ChannelVetoException#getContinuation() continuation} writes all of them.
	 */
	public static void setAll(Map<ViewChannel, ?> values) {
		ChannelWrites writes = new ChannelWrites();
		try {
			values.forEach(writes::set);
		} catch (RuntimeException ex) {
			writes.undo(ex);
			if (ex instanceof ChannelVetoException veto) {
				throw veto.withContinuation(() -> setAll(values));
			}
			throw ex;
		}
	}

	/**
	 * Writes the given value to the given channel.
	 *
	 * @param channel
	 *        The channel to write, {@code null} to write nothing.
	 * @param value
	 *        The value to write.
	 */
	public void set(ViewChannel channel, Object value) {
		if (channel != null) {
			Object former = channel.get();
			channel.set(value);
			_undo.push(() -> channel.set(former));
		}
	}

	/**
	 * Gives the channels written so far their former values back, the last one first.
	 *
	 * @param reason
	 *        Why the writes are taken back. A failure to restore a channel is
	 *        {@link Throwable#addSuppressed(Throwable) added} to it.
	 */
	public void undo(RuntimeException reason) {
		while (!_undo.isEmpty()) {
			try {
				_undo.pop().run();
			} catch (RuntimeException problem) {
				reason.addSuppressed(problem);
			}
		}
	}

}
