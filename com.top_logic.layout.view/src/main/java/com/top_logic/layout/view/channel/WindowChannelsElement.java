/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.channel;

import java.util.List;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Hidden;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.layout.react.control.IReactControl;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.util.TLContextManager;

/**
 * Declarative {@code <window-channels/>} element: makes channels of this view reachable from every
 * view of the browser window.
 *
 * <p>
 * Write it once, typically in the application shell. It shows nothing. A
 * {@code <feed-window-channel>} in any view of the window writes into a channel named here, also
 * from a tile-stack frame, which a {@code <bind>} cannot reach. See {@link WindowChannels} for why.
 * </p>
 *
 * <pre>
 * &lt;channels&gt;&lt;channel name="pageSelection"/&gt;&lt;/channels&gt;
 * ...
 * &lt;window-channels channels="pageSelection"/&gt;
 * </pre>
 */
public class WindowChannelsElement implements UIElement {

	/** Configuration for {@link WindowChannelsElement}. */
	@TagName("window-channels")
	public interface Config extends UIElement.Config {

		/** Configuration name for {@link #getChannels()}. */
		String CHANNELS = "channels";

		/**
		 * The element implementation.
		 *
		 * Hidden in the layout editor: the tag already fixes it.
		 */
		@Override
		@Hidden
		@ClassDefault(WindowChannelsElement.class)
		Class<? extends UIElement> getImplementationClass();

		/**
		 * Channels of this view that the views of the browser window can write, comma-separated.
		 *
		 * <p>
		 * Each channel is reachable under its own name. A {@code <feed-window-channel channel="...">}
		 * names one of them. Do not name a channel that tables share through {@code <bind>}: a view
		 * feeds its value into the channel, and the tables would get it as their selection.
		 * </p>
		 */
		@Name(CHANNELS)
		@Format(CommaSeparatedChannelRefs.class)
		List<ChannelRef> getChannels();
	}

	private final List<ChannelRef> _channels;

	/** Creates a {@link WindowChannelsElement} from configuration. */
	@CalledByReflection
	public WindowChannelsElement(InstantiationContext context, Config config) {
		_channels = config.getChannels();
	}

	@Override
	public IReactControl createControl(ViewContext context) {
		WindowChannelsControl control = new WindowChannelsControl(context);
		for (ChannelRef ref : _channels) {
			control.publish(TLContextManager.getSubSession(), ref.getChannelName(), context.resolveChannel(ref));
		}
		return control;
	}

}
