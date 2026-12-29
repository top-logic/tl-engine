/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.element;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.layout.form.values.edit.AllInAppImplementations;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.TreeProperty;
import com.top_logic.basic.config.annotation.TypeIcon;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.layout.react.control.ErrorSink;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.IReactControl;
import com.top_logic.layout.react.control.nav.ReactAppShellControl;
import com.top_logic.layout.react.control.overlay.ReactSnackbarControl;
import com.top_logic.layout.view.ChildGroup;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.ChannelConfig;
import com.top_logic.layout.view.channel.ChannelFactory;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.channel.WindowChannelDeclarations;
import com.top_logic.layout.view.channel.WindowChannels;
import com.top_logic.layout.view.command.CommandScope;

/**
 * UIElement that wraps {@link ReactAppShellControl}.
 *
 * <p>
 * Provides four slots: an optional header, an optional notice area, a mandatory content area, and
 * an optional footer. Slot properties use list types so that {@code @TagName} resolution works
 * (e.g. {@code <stack>} inside {@code <content>}). If multiple elements are configured in a slot,
 * they are wrapped in a {@link com.top_logic.layout.react.control.layout.ReactStackControl}.
 * </p>
 *
 * <p>
 * A slot holds at most one element of each kind. A same-path overlay of the view therefore
 * extends the element of a kind the base view already places in a slot - e.g. adds items to the
 * sidebar of the content slot or sets the title of the app bar in the header slot - instead of
 * placing a second one beside it.
 * </p>
 *
 * <p>
 * The content area is the {@link MaximizeArea area} a maximizable panel inside covers when it is
 * maximized.
 * </p>
 *
 * <p>
 * A detachable panel inside opens in a browser window of its own; the app bar lists the
 * {@link DetachedPanels detached panels}.
 * </p>
 *
 * <p>
 * The shell declares the window channels of its browser window, see {@link WindowChannels}.
 * </p>
 *
 * @implNote The slot lists are keyed by the configuration interface of their entries, which makes
 *           an entry of an overlay an update of the base's entry of the same kind.
 */
@InApp
public class AppShellElement implements UIElement, WindowChannelDeclarations {

	/**
	 * Configuration for {@link AppShellElement}.
	 */
	@TagName("app-shell")
	@TypeIcon("css:bi bi-window-desktop")
	public interface Config extends UIElement.Config {

		@Override
		@ClassDefault(AppShellElement.class)
		Class<? extends UIElement> getImplementationClass();

		/** Configuration name for {@link #getHeader()}. */
		String HEADER = "header";

		/** Configuration name for {@link #getNotices()}. */
		String NOTICES = "notices";

		/** Configuration name for {@link #getContent()}. */
		String CONTENT = "content";

		/** Configuration name for {@link #getFooter()}. */
		String FOOTER = "footer";

		/** Configuration name for {@link #getWindowChannels()}. */
		String WINDOW_CHANNELS = "window-channels";

		/**
		 * Channels of the browser window, declared like the channels of a view.
		 *
		 * <p>
		 * Every view of the window - the content of the shell, a page reached through a
		 * {@code <view-ref>}, a tile-stack frame, a dialog - references such a channel by its name
		 * with the prefix {@link ChannelRef#WINDOW_PREFIX}, also the shell itself. Local channels
		 * and window channels are separate namespaces, so a view may declare a channel of the same
		 * name. The view containing the shell creates them together with its own channels: the
		 * inputs of a derived window channel name channels of that view or other window channels,
		 * and the channels of that view may read window channels. They are withdrawn when the view
		 * goes away.
		 * </p>
		 */
		@Name(WINDOW_CHANNELS)
		@Key(ChannelConfig.NAME)
		List<ChannelConfig> getWindowChannels();

		/**
		 * Optional header element (e.g. an app bar).
		 */
		@Name(HEADER)
		@Key(ConfigurationItem.CONFIGURATION_INTERFACE_NAME)
		@TreeProperty
		@Options(fun = AllInAppImplementations.class)
		List<UIElement.Config> getHeader();

		/**
		 * Optional system-wide notices displayed between header and content.
		 *
		 * <p>
		 * Holds elements that announce a state of the whole application rather than of any single
		 * view, e.g. a {@code <maintenance-notice/>}. Each of them decides for itself whether it
		 * has anything to say; the area occupies no space while all of them stay silent.
		 * </p>
		 */
		@Name(NOTICES)
		@Key(ConfigurationItem.CONFIGURATION_INTERFACE_NAME)
		@TreeProperty
		List<UIElement.Config> getNotices();

		/**
		 * The main content element.
		 */
		@Name(CONTENT)
		@Key(ConfigurationItem.CONFIGURATION_INTERFACE_NAME)
		@TreeProperty
		@Options(fun = AllInAppImplementations.class)
		List<UIElement.Config> getContent();

		/**
		 * Optional footer element (e.g. a bottom bar).
		 */
		@Name(FOOTER)
		@Key(ConfigurationItem.CONFIGURATION_INTERFACE_NAME)
		@TreeProperty
		@Options(fun = AllInAppImplementations.class)
		List<UIElement.Config> getFooter();
	}

	/** Segment naming the {@link Config#getHeader() header} region. */
	private static final String HEADER_REGION = "header";

	/** Segment naming the {@link Config#getNotices() notices} region. */
	private static final String NOTICES_REGION = "notices";

	/** Segment naming the {@link Config#getContent() content} region. */
	private static final String CONTENT_REGION = "content";

	/** Segment naming the {@link Config#getFooter() footer} region. */
	private static final String FOOTER_REGION = "footer";

	private final List<UIElement> _header;

	private final List<UIElement> _notices;

	private final List<UIElement> _content;

	private final List<UIElement> _footer;

	private final String _cssClass;

	private final List<Map.Entry<String, ChannelFactory>> _windowChannels;

	/**
	 * Creates a new {@link AppShellElement} from configuration.
	 */
	@CalledByReflection
	public AppShellElement(InstantiationContext context, Config config) {
		_header = instantiateAll(context, config.getHeader());
		_notices = instantiateAll(context, config.getNotices());
		_content = instantiateAll(context, config.getContent());
		_footer = instantiateAll(context, config.getFooter());

		if (_content.isEmpty()) {
			context.error("AppShell element must have a content element.");
		}
		_cssClass = config.getCssClass();
		_windowChannels = config.getWindowChannels().stream()
			.map(channel -> Map.entry(channel.getName(), context.getInstance(channel)))
			.collect(Collectors.toList());
	}

	@Override
	public List<ChildGroup> getChildGroups() {
		return List.of(
			ChildGroup.elements(_header),
			ChildGroup.elements(_notices),
			ChildGroup.elements(_content),
			ChildGroup.elements(_footer));
	}

	@Override
	public IReactControl createControl(ViewContext context) {
		// Create snackbar and error sink first.
		ReactSnackbarControl snackbar = new ReactSnackbarControl(context, "",
			ReactSnackbarControl.Variant.SUCCESS, () -> { /* no-op */ });
		ErrorSink errorSink = snackbar.asErrorSink();

		// Establish a shared command scope so that commands contributed by descendant
		// elements (forms, dashboards, ...) can bubble up to the app bar in the header.
		// If a parent already provides a scope, reuse it.
		CommandScope sharedScope = context.getScope(CommandScope.class);
		if (sharedScope == null) {
			sharedScope = new CommandScope(List.of());
		}

		// Derive context with error sink and shared command scope. The context-menu overlay belongs
		// to the browser window, so the opener is inherited from the enclosing context rather than
		// established here.
		// The panels detached into windows of their own are listed in the app bar, which shows the
		// commands of the shared scope.
		ViewContext scopedContext = context
			.withErrorSink(errorSink)
			.withScope(CommandScope.class, sharedScope)
			.withScope(DetachedPanels.class, new DetachedPanels(sharedScope));

		// Create slot controls. Each of the four structural slots (header, notices, content, footer)
		// gets its own slot-path segment so that <slot> placeholders and <slot-content>
		// contributions declared in different regions have distinct positions for routing, and its
		// own personalization segment so that stateful elements in different regions keep apart
		// personalizations. The content is the area a maximized panel covers, unless an element
		// inside sets a nearer one (a sidebar around the content of its items).
		ReactControl header = createSlotControl(region(scopedContext, HEADER_REGION), _header);
		ReactControl notices = createSlotControl(region(scopedContext, NOTICES_REGION), _notices);
		ReactControl content = MaximizeArea.create(region(scopedContext, CONTENT_REGION),
			contentContext -> createSlotControl(contentContext, _content));
		ReactControl footer = createSlotControl(region(scopedContext, FOOTER_REGION), _footer);

		ReactAppShellControl shellControl =
			new ReactAppShellControl(context, header, notices, content, footer, snackbar, errorSink);
		shellControl.setCssClass(_cssClass);
		shellControl.attach();
		return shellControl;
	}

	@Override
	public List<Map.Entry<String, ChannelFactory>> getWindowChannels() {
		return _windowChannels;
	}

	/**
	 * The context of the region of the shell with the given name.
	 */
	private static ViewContext region(ViewContext context, String region) {
		return context.childContext(region).withChildSlotPath(region);
	}

	private static ReactControl createSlotControl(ViewContext context, List<UIElement> elements) {
		if (elements.isEmpty()) {
			return null;
		}
		return ContentControls.toControl(elements, context);
	}

	private static List<UIElement> instantiateAll(InstantiationContext context,
			List<UIElement.Config> configs) {
		if (configs == null || configs.isEmpty()) {
			return List.of();
		}
		return configs.stream()
			.map(context::getInstance)
			.collect(Collectors.toList());
	}
}
