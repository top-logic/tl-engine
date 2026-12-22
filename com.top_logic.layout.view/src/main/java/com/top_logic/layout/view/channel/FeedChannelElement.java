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
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.layout.react.control.IReactControl;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;

/**
 * Declarative {@code <feed-channel/>} element: writes the object this view shows into a channel
 * while the view is on screen.
 *
 * <p>
 * It shows nothing. While the view is on screen, it writes the one object its inputs name into
 * its channel. When the view leaves the screen, the element removes what it wrote, and the channel
 * gets the value of another feeding view on screen again, or <code>null</code> (see
 * {@link ChannelFeeds}).
 * </p>
 *
 * <p>
 * The channel is typically a window channel of the application shell, which every view of the
 * window reaches, also a tile-stack frame and a view that a control builds itself, where a
 * {@code <bind>} on a {@code <view-ref>} cannot reach (see {@link WindowChannels}):
 * </p>
 *
 * <pre>
 * &lt;feed-channel
 *   channel="window:pageSelection"
 *   inputs="selectedSection, document"
 * /&gt;
 * </pre>
 */
public class FeedChannelElement implements UIElement {

	/** Configuration for {@link FeedChannelElement}. */
	@TagName("feed-channel")
	public interface Config extends UIElement.Config {

		/** Configuration name for {@link #getChannel()}. */
		String CHANNEL = "channel";

		/** Configuration name for {@link #getInputs()}. */
		String INPUTS = "inputs";

		/**
		 * The element implementation.
		 *
		 * Hidden in the layout editor: the tag already fixes it.
		 */
		@Override
		@Hidden
		@ClassDefault(FeedChannelElement.class)
		Class<? extends UIElement> getImplementationClass();

		/**
		 * The channel that gets the value of this view.
		 *
		 * <p>
		 * Usually a window channel of the application shell, written with the prefix
		 * {@link ChannelRef#WINDOW_PREFIX}. Do not feed a channel that a table shares as its selection: the table
		 * would get the objects of other views as its selection.
		 * </p>
		 */
		@Name(CHANNEL)
		@Mandatory
		@Format(ChannelRefFormat.class)
		ChannelRef getChannel();

		/**
		 * The channels of this view that hold its value, the most specific first, comma-separated.
		 *
		 * <p>
		 * The first channel that holds one object gives the value, for example the section before
		 * the document that contains it. A channel that holds a collection of exactly one object, for
		 * example the selection of a table with one selected row, gives that object. A channel that
		 * holds nothing or several objects is skipped. When no channel holds one object, the view
		 * has no value, which counts like a view that is not on screen.
		 * </p>
		 */
		@Name(INPUTS)
		@Format(CommaSeparatedChannelRefs.class)
		List<ChannelRef> getInputs();
	}

	private final Config _config;

	/** Creates a {@link FeedChannelElement} from configuration. */
	@CalledByReflection
	public FeedChannelElement(InstantiationContext context, Config config) {
		_config = config;
	}

	@Override
	public IReactControl createControl(ViewContext context) {
		return new FeedChannelControl(context, context.resolveChannel(_config.getChannel()),
			_config.getInputs().stream().map(context::resolveChannel).toList());
	}

}
