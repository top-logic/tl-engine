/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.view;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.layout.react.control.IReactControl;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.channel.ChannelRefFormat;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.element.ViewDetachment;

/**
 * Declarative {@code <presentation-pane input="…">} element: shows whatever stands on a channel, for
 * any type, and remembers what it showed before.
 *
 * <p>
 * One object is shown as its form, several as a table with the columns of their type, and what the
 * agent's {@code present} tool put on the channel as the table, chart or form it asked for. A row
 * clicked in a table opens that object's form, and "back" returns to the table as it was. Closing
 * the pane writes {@code null} to the channel.
 * </p>
 *
 * <p>
 * Name the channel the {@code <chat-conversation present="…">} writes, so that the agent can show
 * things here. In a {@code <side-rail>}, the pane is the content of a section that is visible while
 * the channel holds something:
 * </p>
 *
 * <pre>
 * &lt;section name="presented" width="420"&gt;
 *   &lt;visibility inputs="paneObject" expr="!isEmpty($paneObject)"/&gt;
 *   &lt;presentation-pane input="paneObject"/&gt;
 * &lt;/section&gt;
 * </pre>
 *
 * @see PresentationPane
 */
public class PresentationPaneElement implements UIElement {

	/** Configuration for {@link PresentationPaneElement}. */
	@TagName("presentation-pane")
	public interface Config extends UIElement.Config {

		/**
		 * Configuration property name for {@link #getInput()}.
		 *
		 * @see #getInput()
		 */
		String INPUT = "input";

		/**
		 * Configuration property name for {@link #getDetachable()}.
		 *
		 * @see #getDetachable()
		 */
		String DETACHABLE = "detachable";

		/**
		 * Configuration property name for {@link #getDetached()}.
		 *
		 * @see #getDetached()
		 */
		String DETACHED = "detached";

		@Override
		@ClassDefault(PresentationPaneElement.class)
		Class<? extends UIElement> getImplementationClass();

		/**
		 * Channel holding what the pane shows.
		 *
		 * <p>
		 * One object is shown as its form, several as a table, and what the agent presented as the
		 * table, chart or form it asked for. The pane's close button writes {@code null} back, its
		 * back button the value it showed before.
		 * </p>
		 */
		@Name(INPUT)
		@Mandatory
		@Format(ChannelRefFormat.class)
		ChannelRef getInput();

		/**
		 * Whether the pane offers to open in a browser window of its own.
		 *
		 * <p>
		 * Detached, the pane shows what stands on its channel in a window of its own, e.g. a large
		 * table on a second screen, and leaves its place in the main window: it shows nothing there,
		 * and the {@link #getDetached() detached} channel tells the elements around it. What is
		 * presented next shows in the window. The window brings the pane back with a button of its
		 * own, and so does closing it; the close button of the pane in the window empties the
		 * channel and closes the window.
		 * </p>
		 *
		 * <p>
		 * Only a pane within an {@code <app-shell>} or in a tab of the classic layout offers it, and
		 * not on a small screen. A detached pane is never stored.
		 * </p>
		 */
		@Name(DETACHABLE)
		boolean getDetachable();

		/**
		 * Channel to which the pane writes whether it is shown in a browser window of its own.
		 *
		 * <p>
		 * {@code true} while the pane is {@link #getDetachable() detached}, {@code false} once it is
		 * back. A section of a {@code <side-rail>} showing the pane is visible only while the pane
		 * is not detached, so that the rail shows its other sections meanwhile.
		 * </p>
		 *
		 * <p>
		 * The channel is written before the pane moves. Where a form with unsaved input depends on
		 * it, the user is asked first, and the pane stays where it is until the answer. A window the
		 * user closes is gone without a question: the pane is back at once, and the channel says so
		 * as soon as the user has saved or discarded the input.
		 * </p>
		 */
		@Name(DETACHED)
		@Nullable
		@Format(ChannelRefFormat.class)
		ChannelRef getDetached();
	}

	private final Config _config;

	/** Creates a {@link PresentationPaneElement}. */
	@CalledByReflection
	public PresentationPaneElement(InstantiationContext context, Config config) {
		_config = config;
	}

	@Override
	public IReactControl createControl(ViewContext context) {
		ViewContext paneContext = _config.getDetachable() ? ViewDetachment.context(this, context) : context;
		ViewDetachment shownIn = _config.getDetachable() ? ViewDetachment.shownIn(this, paneContext) : null;
		// The pane in a window of its own does not tell whether it is detached: the pane in the main
		// window does.
		ChannelRef detachedRef = _config.getDetached();
		ViewChannel detached = detachedRef == null || shownIn != null ? null : paneContext.resolveChannel(detachedRef);
		PresentationPaneControl control =
			new PresentationPaneControl(paneContext, paneContext.resolveChannel(_config.getInput()), detached);
		control.setCssClass(_config.getCssClass());
		if (shownIn != null) {
			control.setDockHandler(shownIn::dock);
			control.setTitleListener(shownIn::titleChanged);
		} else if (_config.getDetachable()) {
			ViewDetachment detachment = ViewDetachment.inPlace(this, paneContext, control::getTitle, control);
			if (detachment != null) {
				control.setDetachment(detachment);
			}
		}
		return control;
	}
}
