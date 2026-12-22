/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.channel;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * The writers that feed a {@link ViewChannel} with the value of something on screen.
 *
 * <p>
 * Each channel keeps a list of its writers, most recent last, and holds the value of the most
 * recent one. When a writer withdraws, the channel holds the value of the writer before it, or
 * <code>null</code> when no writer is left. So a fed channel always holds a value of a writer that
 * is on screen. A writer that wrote nothing changes nothing when it withdraws, so it cannot clear
 * the value of another writer.
 * </p>
 *
 * @see FeedChannelControl
 */
public final class ChannelFeeds {

	/**
	 * The writers of each fed channel.
	 *
	 * <p>
	 * Weak in the channel, so that a channel nobody holds any more does not stay reachable through
	 * the writers of a view that was never disposed.
	 * </p>
	 */
	private static final Map<ViewChannel, List<Feed>> FEEDS = new WeakHashMap<>();

	private ChannelFeeds() {
		// Static utilities only.
	}

	/**
	 * Records the value of a writer and writes the most recent value into the channel.
	 *
	 * @param channel
	 *        The fed channel.
	 * @param writer
	 *        The writer of the value, for example the control of a view. Identity counts.
	 * @param value
	 *        The value. <code>null</code> removes the writer, as
	 *        {@link #unfeed(ViewChannel, Object)} does.
	 */
	public static void feed(ViewChannel channel, Object writer, Object value) {
		Object result;
		synchronized (FEEDS) {
			List<Feed> feeds = FEEDS.get(channel);
			boolean removed = feeds != null && remove(feeds, writer);
			if (value == null) {
				if (!removed) {
					return;
				}
			} else {
				if (feeds == null) {
					feeds = new ArrayList<>();
					FEEDS.put(channel, feeds);
				}
				feeds.add(new Feed(writer, value));
			}
			result = current(channel, feeds);
		}
		channel.set(result);
	}

	/**
	 * Removes the value of a writer that left the screen.
	 *
	 * <p>
	 * The channel then holds the value of the writer before it, or <code>null</code>. A writer that
	 * wrote nothing changes nothing.
	 * </p>
	 */
	public static void unfeed(ViewChannel channel, Object writer) {
		Object result;
		synchronized (FEEDS) {
			List<Feed> feeds = FEEDS.get(channel);
			if (feeds == null || !remove(feeds, writer)) {
				return;
			}
			result = current(channel, feeds);
		}
		channel.set(result);
	}

	private static boolean remove(List<Feed> feeds, Object writer) {
		return feeds.removeIf(entry -> entry.writer() == writer);
	}

	private static Object current(ViewChannel channel, List<Feed> feeds) {
		if (feeds.isEmpty()) {
			FEEDS.remove(channel);
			return null;
		}
		return feeds.get(feeds.size() - 1).value();
	}

	private record Feed(Object writer, Object value) {
		// Data only.
	}

}
