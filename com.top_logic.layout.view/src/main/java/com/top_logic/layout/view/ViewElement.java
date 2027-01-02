/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.layout.form.values.edit.AllInAppImplementations;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.DefaultContainer;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.TreeProperty;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.IReactControl;
import com.top_logic.layout.react.control.layout.ReactStackControl;
import com.top_logic.layout.react.routing.RouteManager;
import com.top_logic.layout.react.routing.RoutingParticipant;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.view.channel.ChannelConfig;
import com.top_logic.layout.view.channel.ChannelFactory;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.channel.ObservingChannels;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.channel.WindowChannelDeclarations;
import com.top_logic.layout.view.channel.WindowChannels;
import com.top_logic.layout.view.command.FocusAction;
import com.top_logic.layout.view.command.ViewExecutabilityRules;
import com.top_logic.layout.view.navigation.RevealPath;
import com.top_logic.layout.view.navigation.RevealRegistry;
import com.top_logic.layout.view.routing.ParamBindingConfig;
import com.top_logic.layout.view.routing.ParamBindingParticipant;
import com.top_logic.layout.view.tiles.TileLabelProvider;
import com.top_logic.layout.view.routing.QueryBindingConfig;
import com.top_logic.layout.view.routing.QueryBindingParticipant;
import com.top_logic.layout.view.security.AccessChecks;
import com.top_logic.layout.view.security.UnitAccess;
import com.top_logic.layout.view.security.WithAccessControl;

/**
 * The mandatory root element of every {@code .view.xml} file.
 *
 * <p>
 * Establishes the scope boundary for a view: its channel declarations, the bindings of URL
 * parameters to those channels, and the content displayed within them.
 * </p>
 *
 * <p>
 * With an {@link Config#getAccessControl() access control}, the view protects itself wherever it is
 * displayed: embedded in another view, as page, in a dialog or in a window. While the operation is
 * refused, no control of its content exists, so nothing of it is displayed and none of its commands
 * can be executed. A check on the security root comes before everything else: the channels of the
 * view are not even created, so no script and no method the view uses is called. A check on an
 * {@link com.top_logic.layout.view.security.AccessControl#getObject() object} sees the channels of
 * the view as its inputs, and guards the content.
 * </p>
 */
public class ViewElement implements UIElement {

	/**
	 * Configuration for {@link ViewElement}.
	 */
	@TagName("view")
	public interface Config extends UIElement.Config, WithAccessControl {

		@Override
		@ClassDefault(ViewElement.class)
		Class<? extends UIElement> getImplementationClass();

		/** Configuration name for {@link #getChannels()}. */
		String CHANNELS = "channels";

		/**
		 * Channel declarations for this view.
		 *
		 * <p>
		 * Channels are named reactive values that can be read and written by UI elements within
		 * this view.
		 * </p>
		 *
		 * <p>
		 * A channel is identified by its {@link ChannelConfig#getName()}, which is unique within the
		 * view. An overlay of the view (a same-path copy in a depending module) redefines a
		 * channel by declaring one of the same name; a channel of a name the view does not declare
		 * is added to the view.
		 * </p>
		 */
		@Name(CHANNELS)
		@Key(ChannelConfig.NAME)
		List<ChannelConfig> getChannels();

		/** Configuration name for {@link #getContent()}. */
		String CONTENT = "content";

		/**
		 * The root content element of this view.
		 *
		 * @implNote Single-valued (not a list) so that overlays of the same view path recurse-merge
		 *           into this element rather than replacing or appending it; short element names (e.g.
		 *           {@code <app-shell>}) still resolve directly inside {@code <view>} via
		 *           {@code @DefaultContainer}.
		 */
		@Name(CONTENT)
		@DefaultContainer
		@TreeProperty
		@Options(fun = AllInAppImplementations.class)
		PolymorphicConfiguration<? extends UIElement> getContent();

		/** Configuration name for {@link #getParamBindings()}. */
		String PARAM_BINDINGS = "param-bindings";

		/**
		 * Bindings from URL route parameters to view channels.
		 *
		 * <p>
		 * Route parameters are values extracted from the URL path (e.g., {@code /view/123} where
		 * {@code 123} is a route parameter).
		 * </p>
		 */
		@Name(PARAM_BINDINGS)
		List<ParamBindingConfig> getParamBindings();

		/** Configuration name for {@link #getQueryBindings()}. */
		String QUERY_BINDINGS = "query-bindings";

		/**
		 * Bindings from URL query parameters to view channels.
		 *
		 * <p>
		 * Query parameters are values from the query string (e.g., {@code ?type=foo&sort=name}).
		 * Unlike a {@link #getParamBindings() route parameter}, a query parameter occupies no path
		 * segment: its name identifies it, so it appears and disappears without moving anything else
		 * in the URL, and changing it alone is no history entry.
		 * </p>
		 */
		@Name(QUERY_BINDINGS)
		List<QueryBindingConfig> getQueryBindings();

		/** Configuration name for {@link #getHelp()}. */
		String HELP = "help";

		/**
		 * The page of the application help describing this view.
		 *
		 * <p>
		 * The name of the page as a {@code doc:} link of the help names it, relative to the root
		 * of the help, e.g. {@code orders/editing} for the page
		 * {@code WEB-INF/help/<language>/orders/editing.md}. While the view is displayed, the help
		 * command of the application shell opens the help on this page; a view displayed inside
		 * this one that names a page of its own is the more specific one and wins.
		 * </p>
		 *
		 * <p>
		 * Without a page, the view leaves the help to the view it is displayed in. The start page of
		 * the help, whose name is empty, is named {@code doc:}.
		 * </p>
		 *
		 * @implNote The view anchors the page at its control under {@link ViewElement#HELP_KEY}.
		 */
		@Name(HELP)
		@Nullable
		String getHelp();
	}

	/**
	 * The key under which a view {@link ReactControl#anchorValue(String, Object) anchors} the name
	 * of its {@link Config#getHelp() help page} at its control.
	 *
	 * <p>
	 * The help page of what a window displays is the value {@link SSEUpdateQueue#displayedValue(String)}
	 * finds under this key: the page of the most deeply nested displayed view naming one.
	 * </p>
	 */
	public static final String HELP_KEY = Config.HELP;

	private final List<Map.Entry<String, ChannelFactory>> _channelEntries;

	/**
	 * The window channels the elements of this view declare, see {@link WindowChannelDeclarations}.
	 */
	private final List<Map.Entry<String, ChannelFactory>> _windowChannelEntries;

	private final List<ParamBinding> _paramBindings;

	private final List<QueryBindingConfig> _queryBindings;

	private final UIElement _content;

	/** The access check of this view, <code>null</code> for a view without one. */
	private final UnitAccess _access;

	private String _viewRef;

	private Map<UIElement, String> _elementIds = Map.of();

	private final String _cssClass;

	private final String _help;

	/**
	 * Creates a new {@link ViewElement} from configuration.
	 */
	@CalledByReflection
	public ViewElement(InstantiationContext context, Config config) {
		_channelEntries = config.getChannels().stream()
			.map(cc -> Map.entry(cc.getName(), context.getInstance(cc)))
			.collect(Collectors.toList());
		_paramBindings = config.getParamBindings().stream()
			.map(binding -> new ParamBinding(binding, labelProvider(context, binding)))
			.collect(Collectors.toList());
		_queryBindings = config.getQueryBindings();
		for (QueryBindingConfig binding : _queryBindings) {
			QueryBindingParticipant.checkQueryParam(context, binding);
		}
		PolymorphicConfiguration<? extends UIElement> contentConfig = config.getContent();
		if (contentConfig == null) {
			context.error("View element must have a content element.");
			_content = null;
		} else {
			_content = context.getInstance(contentConfig);
		}
		_windowChannelEntries = windowChannelEntries(context, _content);
		_access = UnitAccess.create(context, config.getAccessControl());
		_cssClass = config.getCssClass();
		_help = StringServices.nonEmpty(config.getHelp());
		FocusAction.checkTargets(context, config);
		ViewExecutabilityRules.checkRules(context, config);
	}

	@Override
	public List<ChildGroup> getChildGroups() {
		return List.of(ChildGroup.elements(_content));
	}

	/**
	 * The window channels the elements of this view declare, without the ones of views embedded
	 * in it, which declare their own.
	 */
	private static List<Map.Entry<String, ChannelFactory>> windowChannelEntries(InstantiationContext context,
			UIElement content) {
		List<Map.Entry<String, ChannelFactory>> result = new ArrayList<>();
		collectWindowChannels(content, result);
		Set<String> names = new LinkedHashSet<>();
		for (Map.Entry<String, ChannelFactory> entry : result) {
			if (!names.add(entry.getKey())) {
				context.error("The window channel '" + entry.getKey() + "' is declared twice in one view.");
			}
		}
		return result;
	}

	private static void collectWindowChannels(UIElement element, List<Map.Entry<String, ChannelFactory>> result) {
		if (element == null) {
			return;
		}
		if (element instanceof WindowChannelDeclarations declarations) {
			result.addAll(declarations.getWindowChannels());
		}
		for (ChildGroup group : element.getChildGroups()) {
			if (group instanceof ChildGroup.Elements elements) {
				for (UIElement child : elements.children()) {
					collectWindowChannels(child, result);
				}
			}
		}
	}

	/**
	 * Path of the view file this element was read from, relative to
	 * {@link ViewLoader#VIEW_BASE_PATH}.
	 *
	 * @return The path, or {@code null} for a view built from a configuration that no file backs.
	 */
	public String getViewRef() {
		return _viewRef;
	}

	/**
	 * Names the view file this element was read from.
	 *
	 * @param viewRef
	 *        See {@link #getViewRef()}.
	 *
	 * @implNote Called by {@link ViewLoader} right after instantiation: the element is built from a
	 *           configuration, which does not carry the path it was read from, while every instance
	 *           the loader hands out has one.
	 */
	public void initViewRef(String viewRef) {
		_viewRef = viewRef;
	}

	/**
	 * The {@link UIElement.Config#getId() ids} of the elements of this view, by element.
	 *
	 * <p>
	 * Each displayed instance of the view records the controls of these elements in its
	 * {@link FocusTargets}, so that a command can move the focus to an element by its id.
	 * </p>
	 *
	 * @return The ids, empty for a view instantiated without recording them.
	 */
	public Map<UIElement, String> getElementIds() {
		return _elementIds;
	}

	/**
	 * Sets the {@link #getElementIds() ids of the elements} of this view.
	 *
	 * @implNote Called by {@link ViewLoader} right after instantiation: an element does not keep its
	 *           configuration, so only the instantiation sees which element has which id.
	 */
	public void initElementIds(Map<UIElement, String> elementIds) {
		_elementIds = elementIds;
	}

	/**
	 * The names of the channels this view declares, in declaration order.
	 *
	 * <p>
	 * These are the names a {@code <view-ref>} to this view can bind to.
	 * </p>
	 */
	public Set<String> getChannelNames() {
		return _channelEntries.stream()
			.map(Map.Entry::getKey)
			.collect(Collectors.toCollection(LinkedHashSet::new));
	}

	@Override
	public IReactControl createControl(ViewContext viewContext) {
		if (_access == null || _access.isReactive()) {
			return createView(viewContext);
		}
		return AccessChecks.guard(_access, null, AccessChecks.contentContext(_access, viewContext),
			context -> (ReactControl) createView(context), true);
	}

	/**
	 * Creates the content of this view, or the control guarding it by an access check that depends
	 * on the channels of this view.
	 */
	private IReactControl createContent(ViewContext context) {
		if (_content == null) {
			return new ReactStackControl(context, List.of());
		}
		if (_access == null || !_access.isReactive()) {
			return context.createControl(_content);
		}
		return AccessChecks.guard(_access, null, AccessChecks.contentContext(_access, context),
			contentContext -> (ReactControl) contentContext.createControl(_content), true);
	}

	/**
	 * Creates the channels of this view and its content.
	 */
	private IReactControl createView(ViewContext viewContext) {
		// Phase 1: The elements of this view a command can move the focus to. A view embedded in
		// another one has elements of its own; its ids address none of the enclosing view, and the
		// ids of the enclosing view none of its elements.
		ViewContext context = viewContext.withScope(FocusTargets.class, new FocusTargets(_elementIds));

		// Phase 2a: Create and register channels via factories. The channels created here are owned
		// by this instance of the view; the ones a parent pre-bound belong to the parent.
		Map<String, ViewChannel> ownChannels = new LinkedHashMap<>();
		List<Runnable> bindings = new ArrayList<>();
		for (Map.Entry<String, ChannelFactory> entry : _channelEntries) {
			String name = entry.getKey();
			if (context.hasChannel(name)) {
				// Pre-bound by parent via <view-ref> binding. Skip local instantiation.
				continue;
			}
			ChannelFactory factory = entry.getValue();
			ViewChannel channel = factory.createChannel(context);
			context.registerChannel(name, channel);
			ownChannels.put(name, channel);
			bindings.add(() -> factory.bindChannel(context, channel));
		}

		// Phase 2a, window channels: Created and registered in the window before any channel is bound,
		// so that the channels of this view may read them, and they may read the channels of this view.
		Map<String, ViewChannel> windowChannels = createWindowChannels(context, bindings);

		// Phase 2a, second step: Bind the channels in declaration order. All channels of the view
		// are registered now, so that a channel may read a channel declared after it, and channels
		// may read each other.
		for (Runnable binding : bindings) {
			binding.run();
		}

		// Phase 2b: Create the routing participants of the bindings (registered on attach, not here).
		List<RoutingParticipant> participants = createBindingParticipants(context);

		// Phase 3: Create the content control.
		IReactControl rootControl = createContent(context);

		// Phase 3b: Announce this instance as what is displayed at its place, so that displaying an
		// object here finds the channels to write. Cached content (a sidebar item, a tab visited
		// earlier) stays announced while it lives, hence cleanup rather than detach.
		registerDisplay(context, rootControl);

		// Phase 3c: Release the channels of this instance together with its control.
		releaseChannelsWith(context, rootControl, ownChannels);
		releaseWindowChannelsWith(context, rootControl, windowChannels);

		// Phase 4: Anchor the participants and the observing channels in the display and wire
		// attach/detach — the participants register/unregister with the RouteManager, the channels
		// observe the objects their inputs hold only while the view is on screen.
		if (rootControl instanceof ReactControl rc) {
			if (_cssClass != null) {
				// The view displays itself through its content, so the class of the view goes on the
				// control of that content. It is written only when the view declares one, so that the
				// content element keeps the class it declares itself.
				rc.setCssClass(_cssClass);
			}
			if (_viewRef != null && rc.getViewSource() == null) {
				// Wherever the view is displayed - as page, in a <view-ref>, as frame of a tile stack,
				// in a dialog or window - a click into it is mapped to its file. A content control that
				// is the root of a nested view already names that view, which is what is displayed.
				rc.setViewSource(ViewLoader.fullPath(_viewRef));
			}
			if (_help != null && rc.anchoredValue(HELP_KEY) == null) {
				// Like the view source: a content control that is the root of a nested view already
				// carries the help of that view, which describes what is displayed more closely.
				rc.anchorValue(HELP_KEY, _help);
			}
			RouteManager rm = context.getRouteManager();
			if (!participants.isEmpty() && rm != null) {
				for (RoutingParticipant participant : participants) {
					rc.addRouteParticipant(participant);
				}
				rc.addAttachListener(() -> {
					for (RoutingParticipant participant : participants) {
						rm.register(participant);
					}
				});
				rc.addDetachListener(() -> {
					for (RoutingParticipant participant : participants) {
						rm.unregister(participant);
					}
				});
			}
		}
		List<ViewChannel> observed = new ArrayList<>(ownChannels.values());
		observed.addAll(windowChannels.values());
		ObservingChannels.observeWhileDisplayed(rootControl, observed, context);

		return rootControl;
	}

	/**
	 * Releases the channels this instance created when its control is disposed, and removes them
	 * from the context they were registered in.
	 *
	 * <p>
	 * A channel computed from channels of an enclosing view subscribes to them, and the enclosing
	 * view outlives this instance - a tile frame dropped from its stack, a view replaced by a
	 * reload. Releasing the channels ends these subscriptions. Removing them from the context lets a
	 * reload of the view build its control anew in the same context with channels of its own.
	 * </p>
	 */
	private static void releaseChannelsWith(ViewContext context, IReactControl rootControl,
			Map<String, ViewChannel> channels) {
		if (channels.isEmpty() || !(rootControl instanceof ReactControl control)) {
			return;
		}
		control.addCleanupAction(() -> {
			for (Map.Entry<String, ViewChannel> entry : channels.entrySet()) {
				ViewChannel channel = entry.getValue();
				channel.release();
				context.unregisterChannel(entry.getKey(), channel);
			}
		});
	}

	/**
	 * Creates the window channels the elements of this view declare and registers them in the
	 * {@link WindowChannels} of the current browser window.
	 *
	 * @param bindings
	 *        The bindings of the channels of this view, which the bindings of the window channels are
	 *        added to.
	 */
	private Map<String, ViewChannel> createWindowChannels(ViewContext context, List<Runnable> bindings) {
		Map<String, ViewChannel> result = new LinkedHashMap<>();
		if (_windowChannelEntries.isEmpty()) {
			return result;
		}
		WindowChannels window = WindowChannels.of(context);
		for (Map.Entry<String, ChannelFactory> entry : _windowChannelEntries) {
			ChannelFactory factory = entry.getValue();
			ViewChannel channel = factory.createChannel(context);
			result.put(entry.getKey(), channel);
			if (window != null) {
				window.put(entry.getKey(), channel);
			}
			bindings.add(() -> factory.bindChannel(context, channel));
		}
		return result;
	}

	/**
	 * Withdraws the given window channels from the window and releases them when the control of this
	 * instance is disposed.
	 */
	private static void releaseWindowChannelsWith(ViewContext context, IReactControl rootControl,
			Map<String, ViewChannel> channels) {
		if (channels.isEmpty() || !(rootControl instanceof ReactControl control)) {
			return;
		}
		WindowChannels window = WindowChannels.of(context);
		control.addCleanupAction(() -> {
			for (Map.Entry<String, ViewChannel> entry : channels.entrySet()) {
				ViewChannel channel = entry.getValue();
				if (window != null) {
					window.remove(entry.getKey(), channel);
				}
				channel.release();
			}
		});
	}

	/**
	 * Announces this instance in the window's {@link RevealRegistry} for as long as its control
	 * lives.
	 */
	private void registerDisplay(ViewContext context, IReactControl rootControl) {
		if (_viewRef == null || !(rootControl instanceof ReactControl control)) {
			return;
		}
		RevealRegistry registry = context.getRevealRegistry();
		if (registry == null) {
			return;
		}
		control.addCleanupAction(registry.registerView(_viewRef, RevealPath.of(context), context));
	}

	/**
	 * Creates the {@link RoutingParticipant} of every configured {@code <param-bindings>} and
	 * {@code <query-bindings>} entry.
	 *
	 * <p>
	 * The participants are not registered with the {@link RouteManager} here — registration is
	 * handled by the attach/detach listeners, so that a view whose control tree is attached again
	 * takes part in the routing again.
	 * </p>
	 *
	 * @return The participants of this view, empty where it declares no binding or where the display
	 *         has no {@link RouteManager}.
	 */
	private List<RoutingParticipant> createBindingParticipants(ViewContext context) {
		if (_paramBindings.isEmpty() && _queryBindings.isEmpty()) {
			return List.of();
		}

		RouteManager rm = context.getRouteManager();
		if (rm == null) {
			return List.of();
		}

		List<RoutingParticipant> result = new ArrayList<>();
		for (ParamBinding binding : _paramBindings) {
			ParamBindingConfig config = binding.config();
			result.add(new ParamBindingParticipant(config.getPrefix(), config.getRouteParam(),
				channel(context, config.getChannel()), binding.label(), context, config.getFinalTitle()));
		}
		for (QueryBindingConfig binding : _queryBindings) {
			result.add(new QueryBindingParticipant(binding.getQueryParam(),
				channel(context, binding.getChannel())));
		}
		return result;
	}

	/**
	 * The channel of the given name in the given context, a window channel for a name with the
	 * prefix {@link ChannelRef#WINDOW_PREFIX}.
	 */
	private static ViewChannel channel(ViewContext context, String name) {
		return context.resolveChannel(ChannelRef.parse(name));
	}

	/**
	 * The provider of the label the given binding names the page by, or {@code null} if it declares
	 * none.
	 */
	private static TileLabelProvider labelProvider(InstantiationContext context, ParamBindingConfig binding) {
		PolymorphicConfiguration<? extends TileLabelProvider> labelConfig = binding.getLabel();
		return labelConfig != null ? context.getInstance(labelConfig) : null;
	}

	/**
	 * A declared {@code <bind>} of the {@link Config#getParamBindings() route parameters} together
	 * with the provider of its {@link ParamBindingConfig#getLabel() label}, instantiated once for all
	 * sessions.
	 */
	private record ParamBinding(ParamBindingConfig config, TileLabelProvider label) {
		// Pure data.
	}
}
