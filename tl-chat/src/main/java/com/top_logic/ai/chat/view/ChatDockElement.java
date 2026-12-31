/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.view;

import java.util.List;
import java.util.stream.Collectors;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.DefaultContainer;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Hidden;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.TreeProperty;
import com.top_logic.basic.config.annotation.defaults.BooleanDefault;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.config.annotation.defaults.FormattedDefault;
import com.top_logic.basic.config.annotation.defaults.StringDefault;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.DisplayDimension;
import com.top_logic.layout.basic.ThemeImage;
import com.top_logic.layout.react.control.IReactControl;
import com.top_logic.layout.react.reveal.ChildRevealer;
import com.top_logic.layout.responsive.DisplayClass;
import com.top_logic.layout.view.ChildGroup;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.ChannelNotificationScope;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.channel.ChannelRefFormat;
import com.top_logic.layout.view.element.ContentControls;
import com.top_logic.layout.view.element.WithBadge;
import com.top_logic.layout.view.navigation.RevealPath;
import com.top_logic.layout.view.navigation.RevealRegistry;

/**
 * Declarative {@code <chat-dock/>} element: a floating launcher that opens the chat over the page.
 *
 * <p>
 * The dock is a frame and nothing else. Closed it costs one button in the corner of the window;
 * opened it shows, in a card over the page, whatever the application nested inside it - normally
 * a split panel with a session list, a {@code <chat-conversation/>} and
 * a {@code <side-rail>}, but any view element will do. What the assistant is <em>made of</em> stays
 * the application's decision, exactly as it is on a page of its own.
 * </p>
 *
 * <p>
 * Nothing reflows when it opens: the panel is a fixed-position card over the work area, so no pane
 * appears, no table gets narrower, and closing it puts the page back untouched. The page behind
 * stays usable while the dock is open.
 * </p>
 *
 * <p>
 * The launcher stands in the lower corner at the end of the line until the user moves it along the
 * lower edge of the window, to reach what it covers there. The panel opens above it, entirely visible.
 * </p>
 *
 * <p>
 * The dock reports on the conversation on its {@code input} channel - normally the channel the
 * {@code <chat-conversation>} inside shows -, for its busy dot:
 * </p>
 *
 * <pre>
 * &lt;chat-dock input="chatSession" icon="css:bi bi-stars" badge="railBadge" open-channel="dockOpen"&gt;
 *   &lt;label&gt;&lt;en&gt;Assistant&lt;/en&gt;&lt;de&gt;Assistent&lt;/de&gt;&lt;/label&gt;
 *   &lt;split-panel orientation="horizontal" resizable="true"&gt;
 *     &lt;panes&gt;
 *       &lt;pane size="100" unit="%"&gt;
 *         &lt;panel fill="true"&gt;&lt;chat-conversation input="chatSession"/&gt;&lt;/panel&gt;
 *       &lt;/pane&gt;
 *       &lt;pane size="300" unit="px"&gt;
 *         &lt;side-rail side="right" badge-channel="railBadge" shown="dockOpen"&gt;...&lt;/side-rail&gt;
 *       &lt;/pane&gt;
 *     &lt;/panes&gt;
 *   &lt;/split-panel&gt;
 * &lt;/chat-dock&gt;
 * </pre>
 *
 * <p>
 * The busy dot changes many times a second while the agent works, and a command round trip for a
 * dot is not what a channel is for: the dock observes the conversation itself. The launcher's count
 * is the {@link Config#getBadge() badge} channel, typically the {@code badge-channel} of a
 * {@code <side-rail>} inside, whose {@code shown} channel is the dock's
 * {@link Config#getOpenChannel() open-channel}: what comes in while the dock is closed stays unseen.
 * While a {@code <chat-conversation>} outside the dock shows the dock's conversation in the same
 * window, the dock stands down.
 * </p>
 *
 * <p>
 * <b>Displaying something the dock holds opens the dock.</b> The content is a place of the window
 * like a tab or a sidebar item, but one shown on top of the page (an overlay {@link ChildGroup}): a
 * command that displays an object whose view lives in the dock - with {@code <show-object>} or
 * {@code <show-view>} - opens the panel and leaves the page the user is on as it is. A view mounted
 * both in the dock and as a page of its own opens in the dock, unless the command is on that page.
 * </p>
 *
 * <p>
 * <b>Where the window is too small for a card, the open panel fills it</b>: on a phone, upright and
 * sideways. The launcher gives way to a head with the title and the commands of what the panel shows and
 * a button that closes the dock. The {@link Config#getWidth() size} of the card has no effect there, and
 * the content is laid out as on a phone ({@link DisplayClass#COMPACT}).
 * </p>
 *
 * <p>
 * <b>A link to a page of the application closes a dock that fills the window</b>, where it covers the
 * page: the user sees the page the link leads to, or the question about unsaved input that
 * keeps them on the current one. The server knows of the closed dock before the browser loads the
 * page. What the user wrote and an answer in progress are kept. A link to another site, one that opens
 * a window or a tab, and one to a place within the page leave the dock open.
 * </p>
 *
 * <p>
 * <b>TEMPORARY FORK.</b> Nothing about a floating launcher is chat-specific except its busy dot.
 * <b>Upstream target:</b> a generic {@code <dock>} shell in {@code tl-layout-view} that hosts any
 * element, leaving {@code tl-chat} the busy dot only.
 * </p>
 *
 * @see ChildGroup#overlay()
 */
public class ChatDockElement implements UIElement {

	/**
	 * The key under which the dock addresses its content, see {@link ChildGroup#key()}.
	 *
	 * <p>
	 * Displaying something that lives in the content of a dock opens the dock on top of the page,
	 * see {@link ChildGroup#overlay()}.
	 * </p>
	 */
	public static final String CONTENT_KEY = "content";

	/** Configuration for {@link ChatDockElement}. */
	@TagName("chat-dock")
	public interface Config extends UIElement.Config, WithBadge {

		/**
		 * Configuration property name for {@link #getInput()}.
		 *
		 * @see #getInput()
		 */
		String INPUT = "input";

		/**
		 * Configuration property name for {@link #getContent()}.
		 *
		 * @see #getContent()
		 */
		String CONTENT = "content";

		/**
		 * Configuration property name for {@link #getIcon()}.
		 *
		 * @see #getIcon()
		 */
		String ICON = "icon";

		/**
		 * Configuration property name for {@link #getLabel()}.
		 *
		 * @see #getLabel()
		 */
		String LABEL = "label";

		/**
		 * Configuration property name for {@link #getOpen()}.
		 *
		 * @see #getOpen()
		 */
		String OPEN = "open";

		/**
		 * Configuration property name for {@link #getOpenChannel()}.
		 *
		 * @see #getOpenChannel()
		 */
		String OPEN_CHANNEL = "open-channel";

		/**
		 * Configuration property name for {@link #getReactElement()}.
		 *
		 * @see #getReactElement()
		 */
		String REACT_ELEMENT = "react-element";

		/**
		 * Configuration property name for {@link #getWidth()}.
		 *
		 * @see #getWidth()
		 */
		String WIDTH = "width";

		/**
		 * Configuration property name for {@link #getHeight()}.
		 *
		 * @see #getHeight()
		 */
		String HEIGHT = "height";

		/**
		 * The element implementation.
		 *
		 * Hidden in the layout editor: the tag already fixes it, and changing it gives an element
		 * that no longer matches the options shown beside it.
		 */
		@Override
		@Hidden
		@ClassDefault(ChatDockElement.class)
		Class<? extends UIElement> getImplementationClass();

		/**
		 * Optional override for the auto-derived personalization key.
		 *
		 * Hidden in the layout editor: the key derived from the view context is the right one, and a
		 * hand-written value silently moves what a user has personalized somewhere else.
		 */
		@Override
		@Hidden
		String getPersonalizationKey();

		/**
		 * Channel holding the conversation the launcher reports on, a
		 * {@code tl.ai.execution:AgentSession}.
		 *
		 * <p>
		 * Name the channel the {@code <chat-conversation>} inside shows: the launcher's busy dot
		 * follows its runs, and the dock stands down while that conversation is shown outside the
		 * dock in the same window. Empty: no busy dot.
		 * </p>
		 */
		@Name(INPUT)
		@Label("Conversation")
		@Format(ChannelRefFormat.class)
		@Nullable
		ChannelRef getInput();

		/**
		 * What the panel shows, written as the {@code <chat-dock>}'s children.
		 *
		 * <p>
		 * Any view element; normally a split panel holding the conversation and whatever else
		 * the application wants beside it. The content takes the height of the open panel, and a
		 * conversation inside scrolls there instead of growing with its transcript. Several children
		 * stand one below the other, and the ones that fill share the height the others leave.
		 * </p>
		 *
		 * @implNote The dock's stylesheet stretches a {@code <split-panel>}, a {@code <stack>} or a
		 *           {@code <panel>} placed here over the panel's body, and the body ends the view
		 *           layer's fill chain (the fill contract of the article {@code view-layer/basics}),
		 *           so the conversation's {@code <panel fill="true">} resolves its height against the
		 *           body and nothing outside the dock reacts to it. Several children are combined
		 *           into one stack ({@link ContentControls#toControl(List, ViewContext)}), which the
		 *           body stretches alike.
		 */
		@Name(CONTENT)
		@Label("Content")
		@DefaultContainer
		@TreeProperty
		List<PolymorphicConfiguration<? extends UIElement>> getContent();

		/**
		 * The glyph on the launcher button, e.g. {@code css:bi bi-stars}.
		 *
		 * The same vocabulary a {@code <nav-item>} or a {@code <side-rail>} {@code <section>} uses. While the panel
		 * is open the button shows a close cross instead, so this is the closed state's icon.
		 */
		@Name(ICON)
		@Label("Icon")
		@FormattedDefault("css:bi bi-chat-dots")
		ThemeImage getIcon();

		/**
		 * What the launcher is called: its tooltip and its accessible name.
		 *
		 * The one word a user reads about the dock, so name the assistant rather than the mechanism
		 * - "Assistant", not "Open the chat panel". Left empty the chat's own wording is used.
		 */
		@Name(LABEL)
		@Label("Label")
		@Nullable
		ResKey getLabel();

		/**
		 * Whether the panel is already open when the page is first shown.
		 *
		 * <p>
		 * The first-load state, and nothing more: the dock does not remember what the user did with
		 * it, so every page load starts here again.
		 * </p>
		 */
		@Name(OPEN)
		@Label("Open")
		@BooleanDefault(false)
		boolean getOpen();

		/**
		 * Channel that follows whether the panel is open, and opens or closes it when written.
		 *
		 * <p>
		 * Bind it into the content as the {@code shown} channel of a {@code <side-rail>}, so that the
		 * rail counts nothing as seen while the dock is closed and its {@code badge-channel} - shown
		 * on the launcher through {@link #getBadge() badge} - keeps counting what comes in. Leave it
		 * empty when nothing needs to know.
		 * </p>
		 */
		@Name(OPEN_CHANNEL)
		@Label("Open channel")
		@Nullable
		@Format(ChannelRefFormat.class)
		ChannelRef getOpenChannel();

		/**
		 * The width of the open panel, in pixels (e.g. "800px") or in percent of the width of the
		 * browser window (e.g. "60%").
		 *
		 * <p>
		 * The panel never grows wider than the browser window. A width the user gives the panel by
		 * dragging its side edge away from the launcher takes precedence; a double click on an edge
		 * returns to this one. Left empty the panel takes the width of the dock's stylesheet, wide
		 * enough for a session list, the conversation and a side rail.
		 * </p>
		 */
		@Name(WIDTH)
		@Label("Width")
		@Nullable
		DisplayDimension getWidth();

		/**
		 * The height of the open panel, in pixels (e.g. "600px") or in percent of the height of the
		 * browser window (e.g. "70%").
		 *
		 * <p>
		 * The panel never grows higher than the browser window leaves room for above the launcher. A
		 * height the user gives the panel by dragging its top edge takes precedence; a double click
		 * on an edge returns to this one. Left empty the panel takes the height of the dock's
		 * stylesheet.
		 * </p>
		 */
		@Name(HEIGHT)
		@Label("Height")
		@Nullable
		DisplayDimension getHeight();

		/**
		 * Registered React element that renders this dock.
		 *
		 * Defaults to {@code TLChatDock}. Hidden in the layout editor: the value must match a
		 * registration in {@code TypeScript}.
		 */
		@Name(REACT_ELEMENT)
		@Label("React element")
		@Hidden
		@StringDefault("TLChatDock")
		String getReactElement();
	}

	private final Config _config;

	private final List<UIElement> _content;

	/** Creates a {@link ChatDockElement}. */
	@CalledByReflection
	public ChatDockElement(InstantiationContext context, Config config) {
		_config = config;
		_content = config.getContent().stream()
			.map(context::getInstance)
			.collect(Collectors.toList());
	}

	@Override
	public List<ChildGroup> getChildGroups() {
		return List.of(ChildGroup.overlay(CONTENT_KEY, _content));
	}

	@Override
	public IReactControl createControl(ViewContext context) {
		RevealPath here = RevealPath.of(context);
		ViewContext contentContext = context.childContext(CONTENT_KEY)
			.withChildSlotPath(CONTENT_KEY)
			.withScope(RevealPath.class, here.append(this, CONTENT_KEY));
		ChatDockControl dock = new ChatDockControl(context, contentContext, _config, _content);

		RevealRegistry registry = context.getRevealRegistry();
		if (registry != null) {
			ChildRevealer revealer = key -> {
				if (!CONTENT_KEY.equals(key)) {
					throw new IllegalArgumentException("A chat dock has no content '" + key + "'.");
				}
				// Never from inside a channel notification, whose pending listeners may still read
				// what the conversations inside offer.
				ChannelNotificationScope.current().afterNotification(() -> dock.setPanelOpen(true));
			};
			dock.addCleanupAction(registry.registerContainer(this, here, revealer));
		}
		return dock;
	}
}
