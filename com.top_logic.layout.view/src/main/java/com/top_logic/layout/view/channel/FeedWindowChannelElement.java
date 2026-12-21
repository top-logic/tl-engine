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
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.layout.react.control.IReactControl;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.util.TLContextManager;

/**
 * Declarative {@code <feed-window-channel/>} element: writes the object this view shows into a
 * window channel while the view is on screen.
 *
 * <p>
 * Put it into any view of the browser window. It shows nothing. While the view is on screen, it
 * writes the one object its inputs name into a channel that {@code <window-channels>} publishes,
 * typically a channel of the application shell. When the view leaves the screen, the element
 * removes what it wrote, and the channel gets the value of another view on screen again, or
 * <code>null</code>.
 * </p>
 *
 * <pre>
 * &lt;feed-window-channel
 *   channel="pageSelection"
 *   inputs="selectedSection, document"
 * /&gt;
 * </pre>
 *
 * <p>
 * It works where a {@code <bind>} on the view's {@code <view-ref>} cannot: in a tile-stack frame and
 * in a view that a control builds itself. See {@link WindowChannels}.
 * </p>
 */
public class FeedWindowChannelElement implements UIElement {

	/** Configuration for {@link FeedWindowChannelElement}. */
	@TagName("feed-window-channel")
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
		@ClassDefault(FeedWindowChannelElement.class)
		Class<? extends UIElement> getImplementationClass();

		/**
		 * The window channel that gets the value of this view.
		 *
		 * <p>
		 * One of the names in {@code <window-channels channels="...">}, usually of the application
		 * shell. It is not a channel of this view.
		 * </p>
		 */
		@Name(CHANNEL)
		@Label("Window channel")
		@Mandatory
		String getChannel();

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

	/** Creates a {@link FeedWindowChannelElement} from configuration. */
	@CalledByReflection
	public FeedWindowChannelElement(InstantiationContext context, Config config) {
		_config = config;
	}

	@Override
	public IReactControl createControl(ViewContext context) {
		return new FeedWindowChannelControl(context, TLContextManager.getSubSession(), _config.getChannel(),
			_config.getInputs().stream().map(context::resolveChannel).toList());
	}

}
