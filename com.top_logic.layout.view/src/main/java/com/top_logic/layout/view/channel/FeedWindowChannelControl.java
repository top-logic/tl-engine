/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.channel;

import java.util.Collection;
import java.util.List;

import com.top_logic.basic.col.TypedAnnotatable;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.InvisibleReactControl;
import com.top_logic.layout.view.channel.ViewChannel.ChannelListener;

/**
 * Server side of {@link FeedWindowChannelElement}: writes the value of its view into a window
 * channel while the view is on screen.
 *
 * <p>
 * The control knows when its view is on screen: it is attached when the view is displayed, and
 * detached when the view leaves the screen, for example when the user opens another navigation item
 * or a tile-stack frame covers the view.
 * </p>
 */
public class FeedWindowChannelControl extends InvisibleReactControl {

	private final TypedAnnotatable _window;

	private final String _channel;

	private final List<ViewChannel> _inputs;

	/**
	 * Creates a {@link FeedWindowChannelControl}.
	 *
	 * @param window
	 *        The sub-session of the browser window. <code>null</code> writes nothing.
	 * @param channel
	 *        The name of the channel in the window's {@link WindowChannels}.
	 * @param inputs
	 *        The channels of the view that hold its value, the most specific first.
	 */
	public FeedWindowChannelControl(ReactContext context, TypedAnnotatable window, String channel,
			List<ViewChannel> inputs) {
		super(context);
		_window = window;
		_channel = channel;
		_inputs = inputs;

		ChannelListener listener = (sender, oldValue, newValue) -> {
			if (isAttached()) {
				feed();
			}
		};
		for (ViewChannel input : inputs) {
			input.addListener(listener);
			addCleanupAction(() -> input.removeListener(listener));
		}
		addCleanupAction(this::unfeed);
	}

	/**
	 * Writes the value on attach, not in the constructor: a deep link or a push writes the view's
	 * channels while the view is built.
	 */
	@Override
	protected void onAttach() {
		super.onAttach();
		feed();
	}

	@Override
	protected void onDetach() {
		super.onDetach();
		unfeed();
	}

	private void feed() {
		if (_window == null) {
			return;
		}
		WindowChannels.feed(_window, _channel, this, singleValueOf(_inputs.stream().map(ViewChannel::get).toList()));
	}

	private void unfeed() {
		if (_window == null) {
			return;
		}
		WindowChannels.unfeed(_window, _channel, this);
	}

	/**
	 * The one object that the inputs name.
	 *
	 * <p>
	 * One object and never a collection. A window channel is read by elements of other views that
	 * expect one object, for example as their input. A collection written into such a channel breaks
	 * them.
	 * </p>
	 *
	 * @param values
	 *        The values of the inputs, the most specific first. Entries can be <code>null</code>.
	 * @return The first value that is one object, or the element of the first collection of exactly
	 *         one object. <code>null</code> when no value is one object.
	 */
	public static Object singleValueOf(List<?> values) {
		for (Object value : values) {
			if (value instanceof Collection<?> collection) {
				Object single = collection.size() == 1 ? collection.iterator().next() : null;
				if (single != null) {
					return single;
				}
			} else if (value != null) {
				return value;
			}
		}
		return null;
	}

}
