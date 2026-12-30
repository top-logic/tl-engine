/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.tabbar;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ScriptingControl;
import com.top_logic.layout.react.control.ReactCommandHandler;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.common.BadgeDisplay;
import com.top_logic.layout.react.dirty.ChannelVetoException;
import com.top_logic.layout.react.dirty.DirtyChannel;
import com.top_logic.layout.react.dirty.StateHandler;
import com.top_logic.layout.react.routing.RouteChangeListener;
import com.top_logic.layout.react.routing.RouteManager;
import com.top_logic.layout.react.routing.RouteMatch;
import com.top_logic.layout.react.routing.RoutePattern;
import com.top_logic.layout.react.routing.RouteSegment;
import com.top_logic.layout.react.reveal.ChildRevealer;
import com.top_logic.layout.react.routing.RoutingParticipant;
import com.top_logic.layout.react.state.TabBarState;

/**
 * A {@link ReactControl} that renders a tab bar with lazily created content.
 *
 * <p>
 * Only the currently visible tab's content control is created on the server. Previously visited tabs
 * are cached so that re-selecting them is instant and preserves their state.
 * </p>
 *
 * <p>
 * The React component receives the following state:
 * </p>
 * <ul>
 * <li>{@code tabs} - list of {@code {id, label}} objects</li>
 * <li>{@code activeTabId} - the currently selected tab ID</li>
 * <li>{@code activeContent} - the active tab's content as a child control descriptor (or
 * {@code null})</li>
 * </ul>
 */
public class ReactTabBarControl extends ReactControl implements RoutingParticipant, ChildRevealer {

	private static final String REACT_MODULE = "TLTabBar";

	/** Command argument key for the selected tab ID. */
	/** The {@link ReactCommandHandler} that activates a tab. */
	public static final String SELECT_TAB_COMMAND = "selectTab";

	private final List<TabDefinition> _tabDefinitions;

	private final LinkedHashMap<String, ReactControl> _contentCache = new LinkedHashMap<>();

	private String _activeTabId;

	private final List<RouteChangeListener> _routeChangeListeners = new ArrayList<>();

	/**
	 * Creates a new {@link ReactTabBarControl}.
	 *
	 * @param model
	 *        The server-side model object.
	 * @param tabDefinitions
	 *        The tab definitions. Must not be empty.
	 * @param initialActiveTabId
	 *        The initially active tab ID, or {@code null} to default to the first tab.
	 */
	public ReactTabBarControl(ReactContext context, Object model, List<TabDefinition> tabDefinitions, String initialActiveTabId) {
		super(context, model, REACT_MODULE);
		_tabDefinitions = new ArrayList<>(tabDefinitions);
		String initial = initialActiveTabId != null ? initialActiveTabId : tabDefinitions.get(0).getId();
		_activeTabId = findTab(initial).isHidden() ? nearestVisible(initial) : initial;

		putState(TabBarState.TABS__PROP, tabStates());
		putState(TabBarState.ACTIVE_TAB_ID__PROP, _activeTabId);
		// activeContent is null until this tab bar is attached (or written) - see onAttach().
	}

	/**
	 * Creates a new {@link ReactTabBarControl} with the first tab active.
	 */
	public ReactTabBarControl(ReactContext context, Object model, List<TabDefinition> tabDefinitions) {
		this(context, model, tabDefinitions, null);
	}

	@Override
	protected void onAttach() {
		super.onAttach();
		// The active tab's content comes into existence here rather than at the first write, because
		// what it contributes to its surroundings has to be in place before those surroundings are
		// rendered: a form puts its Save into the enclosing button bar as it attaches, and a bar
		// built and written before the form exists shows without it. Putting the content into the
		// state now also lets the attach propagation that follows this hook reach it.
		createDisplayedContent();
	}

	@Override
	protected void onBeforeWrite() {
		super.onBeforeWrite();
		// Covers a tab bar written without being attached; an attached one created its content in
		// onAttach(), or once the URL being adopted was read.
		createDisplayedContent();
	}

	/**
	 * Creates the active tab's content unless it already exists, and displays it - but not while a URL
	 * being adopted may still name another tab.
	 */
	@Override
	public boolean createDisplayedContent() {
		if (getState(TabBarState.ACTIVE_CONTENT__PROP) != null) {
			return false;
		}
		RouteManager routeManager = getReactContext().getRouteManager();
		if (routeManager != null && routeManager.postponeContent(this, this::createDisplayedContent)) {
			return false;
		}
		ReactControl activeContent = getOrCreateContent(_activeTabId);
		putState(TabBarState.ACTIVE_CONTENT__PROP, activeContent);
		if (isAttached()) {
			activeContent.attach();
		}
		return true;
	}

	/**
	 * Also disposes the contents of tabs visited earlier: only the active tab's content is part of the
	 * state, the others are only reachable through the cache.
	 */
	@Override
	protected void cleanupChildren() {
		super.cleanupChildren();
		for (ReactControl cached : _contentCache.values()) {
			cached.cleanupTree();
		}
		_contentCache.clear();
	}

	/**
	 * The id of the tab currently displayed.
	 */
	public String getActiveTabId() {
		return _activeTabId;
	}

	/**
	 * The description of the tabs for the client, in the order of the strip.
	 */
	private List<Map<String, Object>> tabStates() {
		List<Map<String, Object>> tabList = new ArrayList<>();
		for (TabDefinition tab : _tabDefinitions) {
			Map<String, Object> tabInfo = new HashMap<>();
			tabInfo.put(TabBarState.Tab.ID__PROP, tab.getId());
			tabInfo.put(TabBarState.Tab.LABEL__PROP, tab.getLabel());
			if (tab.getIcon() != null) {
				tabInfo.put(TabBarState.Tab.ICON__PROP, tab.getIcon());
			}
			if (tab.isHidden()) {
				tabInfo.put(TabBarState.Tab.HIDDEN__PROP, Boolean.TRUE);
			}
			if (tab.getBadge() != null) {
				tabInfo.put(TabBarState.Tab.BADGE__PROP, tab.getBadge().toState());
			}
			tabList.add(tabInfo);
		}
		return tabList;
	}

	/**
	 * Whether the tab with the given ID is left out of the strip.
	 */
	public boolean isTabHidden(String tabId) {
		return findTab(tabId).isHidden();
	}

	/**
	 * Shows the given badge after the label of the tab with the given ID.
	 *
	 * @param tabId
	 *        The ID of the tab.
	 * @param badge
	 *        The badge, {@code null} for none.
	 */
	public void setTabBadge(String tabId, BadgeDisplay badge) {
		TabDefinition tab = findTab(tabId);
		if (Objects.equals(tab.getBadge(), badge)) {
			return;
		}
		tab.withBadge(badge);
		putState(TabBarState.TABS__PROP, tabStates());
	}

	/**
	 * Leaves the tab with the given ID out of the strip, or shows it again.
	 *
	 * <p>
	 * The tab keeps its content. Hiding the selected tab selects the nearest visible tab - the next
	 * one in the strip, or the previous one at its end. Showing a tab again does not select it: the
	 * selection the user has made in the meantime stays.
	 * </p>
	 *
	 * @param tabId
	 *        The ID of the tab.
	 * @param hidden
	 *        Whether the tab is left out.
	 */
	public void setTabHidden(String tabId, boolean hidden) {
		TabDefinition tab = findTab(tabId);
		if (tab.isHidden() == hidden) {
			return;
		}
		tab.withHidden(hidden);
		putState(TabBarState.TABS__PROP, tabStates());
		if (hidden && tabId.equals(_activeTabId)) {
			String next = nearestVisible(tabId);
			if (!next.equals(tabId)) {
				selectTab(next);
			}
		}
	}

	/**
	 * The ID of the visible tab nearest to the given one: the first visible tab after it, else the
	 * last visible tab before it; the given tab itself when no other tab is visible.
	 */
	private String nearestVisible(String tabId) {
		int index = _tabDefinitions.indexOf(findTab(tabId));
		for (int n = index + 1; n < _tabDefinitions.size(); n++) {
			if (!_tabDefinitions.get(n).isHidden()) {
				return _tabDefinitions.get(n).getId();
			}
		}
		for (int n = index - 1; n >= 0; n--) {
			if (!_tabDefinitions.get(n).isHidden()) {
				return _tabDefinitions.get(n).getId();
			}
		}
		return tabId;
	}

	/**
	 * Selects the tab with the given ID.
	 *
	 * <p>
	 * If the tab's content has not been created yet, it is lazily created and cached.
	 * </p>
	 *
	 * @param tabId
	 *        The ID of the tab to select.
	 */
	public void selectTab(String tabId) {
		if (tabId.equals(_activeTabId)) {
			return;
		}
		ReactControl previousContent = _contentCache.get(_activeTabId);
		_activeTabId = tabId;

		if (!isSSEAttached()) {
			// Not yet rendered, so the selection is applied by dropping the content of the tab left
			// behind: onBeforeWrite() then mounts the content of the selected one, instead of writing
			// the display of the tab that is no longer active.
			putState(TabBarState.ACTIVE_TAB_ID__PROP, _activeTabId);
			putState(TabBarState.ACTIVE_CONTENT__PROP, null);
			if (previousContent != null) {
				previousContent.detach();
			}
			return;
		}

		// Exchanging the display is how the navigation is carried out, so it is applied as one: the
		// address bar gains a history entry for the tab now selected, and not a correction for every
		// participant that appears or disappears on the way there.
		RouteManager routeManager = getReactContext().getRouteManager();
		if (routeManager != null) {
			routeManager.navigate(() -> displayTab(tabId, previousContent));
		} else {
			displayTab(tabId, previousContent);
		}
	}

	/**
	 * Exchanges the displayed content for the content of the given tab.
	 *
	 * @param tabId
	 *        The tab to display.
	 * @param previousContent
	 *        The content displayed until now, or {@code null} if there was none.
	 */
	private void displayTab(String tabId, ReactControl previousContent) {
		// The tab being left goes first, before the content of the new one is created and displayed:
		// what the old content holds while it is displayed - the lock of an object its form edits,
		// above all - is given up before the new content asks for it.
		if (previousContent != null) {
			previousContent.detach();
		}

		ReactControl content = getOrCreateContent(tabId);

		Object tx = beginUpdate();
		putState(TabBarState.ACTIVE_TAB_ID__PROP, tabId);
		putState(TabBarState.ACTIVE_CONTENT__PROP, content);
		commitUpdate(tx);

		if (isAttached()) {
			content.attach();
		}

		notifyRouteListeners(tabId);
	}

	/**
	 * Reports the route of the given tab to the {@link RouteChangeListener}s.
	 *
	 * <p>
	 * A tab without a route is reported as well, with an empty segment: the address bar has to leave
	 * the tab active before, whose segment no longer describes the display.
	 * </p>
	 */
	private void notifyRouteListeners(String tabId) {
		TabDefinition newTab = findTab(tabId);
		RouteSegment segment;
		if (newTab.getRoute() != null) {
			RoutePattern pattern = RoutePattern.compile(newTab.getRoute(), newTab.getId());
			segment = new RouteSegment(pattern.produce(Map.of()));
		} else {
			segment = new RouteSegment("");
		}
		for (RouteChangeListener listener : new ArrayList<>(_routeChangeListeners)) {
			listener.onRouteChange(this, segment);
		}
	}

	private ReactControl getOrCreateContent(String tabId) {
		ReactControl cached = _contentCache.get(tabId);
		if (cached != null) {
			return cached;
		}

		TabDefinition tabDef = findTab(tabId);
		ReactControl content = tabDef.getContentFactory().get();
		_contentCache.put(tabId, content);
		return content;
	}

	private TabDefinition findTab(String tabId) {
		for (TabDefinition tab : _tabDefinitions) {
			if (tab.getId().equals(tabId)) {
				return tab;
			}
		}
		throw new IllegalArgumentException("Unknown tab ID: " + tabId);
	}

	// -- RoutingParticipant --

	@Override
	public List<RoutePattern> declaredRoutes() {
		List<RoutePattern> routes = new ArrayList<>();
		for (TabDefinition tab : _tabDefinitions) {
			String route = tab.getRoute();
			if (route != null) {
				routes.add(RoutePattern.compile(route, tab.getId()));
			}
		}
		return routes;
	}

	/**
	 * Activates the tab the URL names, letting the tab being left veto the switch while it holds
	 * unsaved changes.
	 *
	 * <p>
	 * A URL is refused for the same reason a click on the tab is: what the user typed into the tab
	 * being left is not dropped because an address named another tab. The
	 * {@link ChannelVetoException} reaches whoever resolves the URL, which ends its adoption and
	 * leaves the tab bar showing the tab it shows.
	 * </p>
	 */
	@Override
	public void activateRoute(RouteMatch match) {
		revealChild(match.itemId());
	}

	@Override
	public RouteSegment activeRouteSegment() {
		TabDefinition activeTab = findTab(_activeTabId);
		if (activeTab.getRoute() != null) {
			RoutePattern pattern = RoutePattern.compile(activeTab.getRoute(), activeTab.getId());
			return new RouteSegment(pattern.produce(Map.of()));
		}
		return null;
	}

	/**
	 * The label of the active tab, where the tab has a route.
	 *
	 * <p>
	 * A tab without a route names no page: the URL ends above it, and so does the title, which is
	 * left to the participants around this tab bar.
	 * </p>
	 */
	@Override
	public ResKey activeRouteLabel() {
		TabDefinition activeTab = findTab(_activeTabId);
		if (activeTab.getRoute() == null) {
			return null;
		}
		String label = activeTab.getLabel();
		return label == null || label.isEmpty() ? null : ResKey.text(label);
	}

	/**
	 * The content of an active tab without a route has no URL.
	 */
	@Override
	public boolean routesContent() {
		return findTab(_activeTabId).getRoute() != null;
	}

	/**
	 * The content of an active tab with a route that is declared the
	 * {@link TabDefinition#isFinalTitle() final title} does not rename the page.
	 */
	@Override
	public boolean titlesContent() {
		TabDefinition activeTab = findTab(_activeTabId);
		return activeTab.getRoute() == null || !activeTab.isFinalTitle();
	}

	@Override
	public void addRouteChangeListener(RouteChangeListener listener) {
		_routeChangeListeners.add(listener);
	}

	@Override
	public void removeRouteChangeListener(RouteChangeListener listener) {
		_routeChangeListeners.remove(listener);
	}

	// -- Commands --

	/**
	 * Activates the tab with the given id, letting the tab being left veto the switch while it holds
	 * unsaved changes.
	 *
	 * <p>
	 * Only leaving the tab asks about unsaved changes; the tab already displayed is activated
	 * without a question. A URL that stays within that tab - a deeper segment it shows, a query
	 * parameter refining it, a step back between two addresses of the same page - reaches the tab
	 * bar as the tab it displays: nothing here is being left, so nothing is asked, and the
	 * participant the URL does concern keeps its say.
	 * </p>
	 *
	 * <p>
	 * A {@link #isTabHidden(String) hidden} tab is not activated, whoever asks for it - a URL
	 * naming it, a link revealing its content, a command of the client: the nearest visible tab is
	 * activated in its place, as when the selected tab is hidden.
	 * </p>
	 */
	@Override
	public void revealChild(String requestedKey) {
		String key = displayedTab(requestedKey);
		List<StateHandler> dirtyHandlers = dirtyHandlers(requestedKey);
		if (!dirtyHandlers.isEmpty()) {
			throw new ChannelVetoException(dirtyHandlers, () -> selectTab(key));
		}

		selectTab(key);
	}

	/**
	 * The unsaved changes of the tab being left, none while the tab activated for the given key is
	 * the one displayed.
	 */
	@Override
	public List<StateHandler> dirtyHandlers(String requestedKey) {
		if (displayedTab(requestedKey).equals(_activeTabId)) {
			return List.of();
		}
		DirtyChannel dirtyChannel = findTab(_activeTabId).getDirtyChannel();
		return dirtyChannel == null ? List.of() : dirtyChannel.getDirtyHandlers();
	}

	/**
	 * The tab activated when the given one is asked for: the nearest visible one for a hidden tab.
	 */
	private String displayedTab(String requestedKey) {
		return findTab(requestedKey).isHidden() ? nearestVisible(requestedKey) : requestedKey;
	}

	/**
	 * Handles tab selection from the client.
	 */
	@ReactCommandHandler(SELECT_TAB_COMMAND)
	void handleSelectTab(SelectTabArguments args) {
		revealChild(args.getTabId());
	}

	/**
	 * Addresses the active tab's content by the tab's stable ID (e.g. {@code tab[overview]}), so
	 * content addresses encode which tab they belong to.
	 */
	@Override
	public String scriptingChildSlot(ReactControl child) {
		if (child == getState(TabBarState.ACTIVE_CONTENT__PROP)) {
			return ScriptingControl.slotSegment("tab", _activeTabId);
		}
		return null;
	}

}
