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
import java.util.function.BiConsumer;

import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.react.I18NConstants;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.EmptyContent;
import com.top_logic.layout.react.control.ScriptingControl;
import com.top_logic.layout.react.control.ReactCommandHandler;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.TeardownScope;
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
import com.top_logic.layout.react.servlet.DeliveryScope;
import com.top_logic.layout.react.state.TabBarState;
import com.top_logic.util.error.TopLogicException;

/**
 * A {@link ReactControl} that renders a tab bar with lazily created content.
 *
 * <p>
 * Only the currently visible tab's content control is created on the server. Previously visited tabs
 * are cached so that re-selecting them is instant and preserves their state.
 * </p>
 *
 * <p>
 * A {@link #setTabHidden(String, boolean) hidden} tab is never displayed. While the user sees no tab,
 * none is selected, and the tab bar displays its {@link #setEmptyContent(EmptyContent) empty content}
 * and contributes nothing to the URL.
 * </p>
 *
 * <p>
 * The React component receives the following state:
 * </p>
 * <ul>
 * <li>{@code tabs} - list of {@code {id, label}} objects</li>
 * <li>{@code activeTabId} - the currently selected tab ID, {@code null} while no tab is selected</li>
 * <li>{@code activeContent} - the active tab's content as a child control descriptor; while no tab is
 * selected, the empty content, or {@code null} without one</li>
 * </ul>
 */
public class ReactTabBarControl extends ReactControl implements RoutingParticipant, ChildRevealer {

	private static final String REACT_MODULE = "TLTabBar";

	/** The {@link ReactCommandHandler} that activates a tab. */
	public static final String SELECT_TAB_COMMAND = "selectTab";

	private final List<TabDefinition> _tabDefinitions;

	private final LinkedHashMap<String, ReactControl> _contentCache = new LinkedHashMap<>();

	/** The ID of the selected tab, {@code null} while none is selected because the user sees none. */
	private String _activeTabId;

	/** The ID of the configured start tab, {@code null} for none. */
	private final String _startTabId;

	/** What is shown while no tab is selected. */
	private EmptyContent _emptyContent = EmptyContent.NONE;

	private final List<RouteChangeListener> _routeChangeListeners = new ArrayList<>();

	/**
	 * Creates a new {@link ReactTabBarControl}.
	 *
	 * @param model
	 *        The server-side model object.
	 * @param tabDefinitions
	 *        The tab definitions, may be empty.
	 * @param initialActiveTabId
	 *        The initially active tab ID, or {@code null} to default to the first tab. In place of a
	 *        hidden tab, the nearest visible one is active, none if all tabs are hidden.
	 */
	public ReactTabBarControl(ReactContext context, Object model, List<TabDefinition> tabDefinitions, String initialActiveTabId) {
		super(context, model, REACT_MODULE);
		_tabDefinitions = new ArrayList<>(tabDefinitions);
		_startTabId = initialActiveTabId;
		if (!_tabDefinitions.isEmpty()) {
			_activeTabId = _startTabId != null ? nearestVisible(_startTabId) : firstVisible();
		}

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

	/**
	 * Installs what the tab bar shows while no tab is selected, because the user sees none. Must be
	 * called before the tab bar is rendered.
	 *
	 * <p>
	 * It has no URL, see {@link #routesContent()}.
	 * </p>
	 *
	 * @param emptyContent
	 *        The content, {@link EmptyContent#NONE} to leave the area empty.
	 */
	public void setEmptyContent(EmptyContent emptyContent) {
		_emptyContent = emptyContent;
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
	 * Creates the active tab's content - the {@link #setEmptyContent(EmptyContent) empty content} while
	 * no tab is selected - unless it already exists, and displays it - but not while a URL being adopted
	 * may still name another tab.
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
		// A tab may have been hidden or shown in the running interaction, whose end the selection would
		// follow otherwise: the content of a hidden tab is not created.
		setActiveTab(tabToShow());
		ReactControl activeContent = getOrCreateContent(_activeTabId);
		if (activeContent == null) {
			return false;
		}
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
		_emptyContent.dispose();
	}

	/**
	 * The id of the tab currently displayed, {@code null} while none is, because the user sees none.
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
	 * Hiding the selected tab selects the nearest visible tab - the next one in the strip, or the
	 * previous one at its end. When no tab is visible, none is selected and the
	 * {@link #setEmptyContent(EmptyContent) empty content} is displayed. Showing a tab again selects it
	 * only while no tab is selected: the configured start tab if it is visible, otherwise the first
	 * visible tab. In all other cases the selection the user has made in the meantime stays.
	 * </p>
	 *
	 * <p>
	 * The selection changes when the running interaction has completed, because one change may hide and
	 * show several tabs, which are reported one after another.
	 * </p>
	 *
	 * <p>
	 * A tab left this way keeps its content, and with it what the user has entered there: the changes
	 * stay reported to the scopes enclosing the tab bar as unsaved, and are displayed again with the
	 * tab.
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
		DeliveryScope.afterInteraction(this::updateSelection);
	}

	/**
	 * Selects the {@link #tabToShow()}, if it is not selected.
	 *
	 * <p>
	 * Nobody navigated to the tab, so the address bar is corrected without a history entry: the back
	 * button leads to the page before, not to a tab the user does not see.
	 * </p>
	 *
	 * <p>
	 * An empty content holding unsaved changes stays. The user selects a tab in the strip, which asks
	 * about the changes.
	 * </p>
	 */
	private void updateSelection() {
		if (isDisposed()) {
			return;
		}
		String next = tabToShow();
		if (Objects.equals(next, _activeTabId) || (_activeTabId == null && _emptyContent.hasUnsavedChanges())) {
			return;
		}
		if (isAttached()) {
			exchangeTab(next, RouteManager::settle);
		} else {
			// Not displayed: the content of the tab is created when the tab bar is.
			setActiveTab(next);
		}
	}

	/**
	 * The ID of the tab to select without the user choosing one, {@code null} when the user sees none.
	 *
	 * <p>
	 * The visible tab nearest to the selected one; while none is selected, the configured start tab if
	 * the user sees it, otherwise the first tab the user sees.
	 * </p>
	 */
	private String tabToShow() {
		if (_activeTabId != null) {
			return nearestVisible(_activeTabId);
		}
		boolean startVisible = _startTabId != null && !_tabDefinitions.isEmpty() && !isTabHidden(_startTabId);
		return startVisible ? _startTabId : firstVisible();
	}

	/**
	 * The ID of the first visible tab, {@code null} when no tab is visible.
	 */
	private String firstVisible() {
		for (TabDefinition tab : _tabDefinitions) {
			if (!tab.isHidden()) {
				return tab.getId();
			}
		}
		return null;
	}

	/**
	 * The ID of the visible tab nearest to the given one: the given tab itself if it is visible,
	 * otherwise the first visible tab after it, else the last visible tab before it; {@code null} when
	 * no tab is visible.
	 */
	private String nearestVisible(String tabId) {
		int index = _tabDefinitions.indexOf(findTab(tabId));
		for (int n = index; n < _tabDefinitions.size(); n++) {
			if (!_tabDefinitions.get(n).isHidden()) {
				return _tabDefinitions.get(n).getId();
			}
		}
		for (int n = index - 1; n >= 0; n--) {
			if (!_tabDefinitions.get(n).isHidden()) {
				return _tabDefinitions.get(n).getId();
			}
		}
		return null;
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
		if (!isSSEAttached()) {
			// Not yet rendered, so the selection is applied by dropping the content of the tab left
			// behind: onBeforeWrite() then mounts the content of the selected one, instead of writing
			// the display of the tab that is no longer active.
			setActiveTab(tabId);
			return;
		}

		// Exchanging the display is how the navigation is carried out, so it is applied as one: the
		// address bar gains a history entry for the tab now selected, and not a correction for every
		// participant that appears or disappears on the way there.
		exchangeTab(tabId, RouteManager::navigate);
	}

	/**
	 * Selects the given tab without creating its content, which is created when the tab bar is
	 * displayed.
	 *
	 * @param tabId
	 *        The ID of the tab, {@code null} for none.
	 */
	private void setActiveTab(String tabId) {
		if (Objects.equals(tabId, _activeTabId)) {
			return;
		}
		TeardownScope.run(() -> {
			leaveTab();
			_activeTabId = tabId;
			putState(TabBarState.ACTIVE_TAB_ID__PROP, _activeTabId);
			putState(TabBarState.ACTIVE_CONTENT__PROP, null);
		});
	}

	/**
	 * {@link #displayTab(String) Displays} the given tab as a change of the route.
	 *
	 * @param tabId
	 *        The ID of the tab, {@code null} for none.
	 * @param routing
	 *        How the {@link RouteManager} applies the change.
	 */
	private void exchangeTab(String tabId, BiConsumer<RouteManager, Runnable> routing) {
		RouteManager routeManager = getReactContext().getRouteManager();
		if (routeManager != null) {
			routing.accept(routeManager, () -> displayTab(tabId));
		} else {
			displayTab(tabId);
		}
	}

	/**
	 * Exchanges the displayed content for the content of the given tab.
	 *
	 * @param tabId
	 *        The tab to display, {@code null} to select none and display the
	 *        {@link #setEmptyContent(EmptyContent) empty content}.
	 */
	private void displayTab(String tabId) {
		// The tab being left goes first, before the content of the new one is created and displayed:
		// what the old content holds while it is displayed - the lock of an object its form edits,
		// above all - is given up before the new content asks for it.
		try {
			leaveTab();
		} finally {
			// Not in the teardown of the content left: a failure of the content created here is reported
			// where it is created.
			showTab(tabId);
		}
	}

	private void showTab(String tabId) {
		_activeTabId = tabId;

		ReactControl content = getOrCreateContent(tabId);

		Object tx = beginUpdate();
		putState(TabBarState.ACTIVE_TAB_ID__PROP, tabId);
		putState(TabBarState.ACTIVE_CONTENT__PROP, content);
		commitUpdate(tx);

		if (content != null && isAttached()) {
			content.attach();
		}

		notifyRouteListeners();
	}

	/**
	 * Takes the displayed content out of the display. The content of a tab is kept for when the tab is
	 * selected again, the {@link #setEmptyContent(EmptyContent) empty content} is disposed.
	 */
	private void leaveTab() {
		ReactControl content = _contentCache.get(_activeTabId);
		TeardownScope.run(() -> {
			if (content != null) {
				content.detach();
			}
			_emptyContent.dispose();
		});
	}

	/**
	 * Reports the route of the selected tab to the {@link RouteChangeListener}s.
	 *
	 * <p>
	 * A tab without a route is reported as well, with an empty segment, and so is no tab being
	 * selected: the address bar has to leave the tab active before, whose segment no longer describes
	 * the display.
	 * </p>
	 */
	private void notifyRouteListeners() {
		RouteSegment segment = activeRouteSegment();
		RouteSegment reported = segment != null ? segment : new RouteSegment("");
		for (RouteChangeListener listener : new ArrayList<>(_routeChangeListeners)) {
			listener.onRouteChange(this, reported);
		}
	}

	/**
	 * The content displayed for the given tab.
	 *
	 * @param tabId
	 *        The ID of the tab, {@code null} for the {@link #setEmptyContent(EmptyContent) empty
	 *        content}.
	 * @return The content, {@code null} for no tab without an empty content.
	 */
	private ReactControl getOrCreateContent(String tabId) {
		if (tabId == null) {
			return _emptyContent.getOrCreate();
		}
		ReactControl cached = _contentCache.get(tabId);
		if (cached != null) {
			return cached;
		}

		TabDefinition tabDef = findTab(tabId);
		ReactControl content = tabDef.getContentFactory().get();
		_contentCache.put(tabId, content);
		return content;
	}

	/**
	 * The selected tab, {@code null} while none is selected.
	 */
	private TabDefinition activeTab() {
		return _activeTabId == null ? null : findTab(_activeTabId);
	}

	/**
	 * The selected tab, if it has a route; {@code null} otherwise.
	 */
	private TabDefinition routedTab() {
		TabDefinition activeTab = activeTab();
		return activeTab != null && activeTab.getRoute() != null ? activeTab : null;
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

	/**
	 * A route is accepted while the user sees a tab: the URL of a hidden tab leads to the nearest
	 * visible one, see {@link #revealChild(String)}. While the user sees none, a URL naming a tab is
	 * treated like one naming nothing, and the address bar is corrected.
	 */
	@Override
	public boolean acceptsRoute(RouteMatch match) {
		return nearestVisible(match.itemId()) != null;
	}

	@Override
	public RouteSegment activeRouteSegment() {
		TabDefinition routedTab = routedTab();
		if (routedTab == null) {
			return null;
		}
		RoutePattern pattern = RoutePattern.compile(routedTab.getRoute(), routedTab.getId());
		return new RouteSegment(pattern.produce(Map.of()));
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
		TabDefinition routedTab = routedTab();
		if (routedTab == null) {
			return null;
		}
		String label = routedTab.getLabel();
		return label == null || label.isEmpty() ? null : ResKey.text(label);
	}

	/**
	 * The content of an active tab without a route has no URL, and neither has what is displayed while
	 * no tab is selected.
	 */
	@Override
	public boolean routesContent() {
		return routedTab() != null;
	}

	/**
	 * The content of an active tab with a route that is declared the
	 * {@link TabDefinition#isFinalTitle() final title} does not rename the page.
	 */
	@Override
	public boolean titlesContent() {
		TabDefinition routedTab = routedTab();
		return routedTab == null || !routedTab.isFinalTitle();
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
	 * activated in its place, as when the selected tab is hidden. While the user sees no tab, none is
	 * activated.
	 * </p>
	 *
	 * @throws TopLogicException
	 *         With {@link I18NConstants#ERROR_NAVIGATION_NOT_AVAILABLE} while no tab is visible.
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
	 * The unsaved changes of the tab being left, or of the content displayed without a tab; none while the tab activated for the given key is
	 * the one displayed.
	 */
	@Override
	public List<StateHandler> dirtyHandlers(String requestedKey) {
		if (displayedTab(requestedKey).equals(_activeTabId)) {
			return List.of();
		}
		TabDefinition currentTab = activeTab();
		DirtyChannel dirtyChannel =
			currentTab == null ? _emptyContent.getDirtyChannel() : currentTab.getDirtyChannel();
		return dirtyChannel == null ? List.of() : dirtyChannel.getDirtyHandlers();
	}

	/**
	 * The tab activated when the given one is asked for: the nearest visible one for a hidden tab.
	 *
	 * @throws TopLogicException
	 *         With {@link I18NConstants#ERROR_NAVIGATION_NOT_AVAILABLE} if no tab is visible.
	 */
	private String displayedTab(String requestedKey) {
		String key = nearestVisible(requestedKey);
		if (key == null) {
			throw new TopLogicException(I18NConstants.ERROR_NAVIGATION_NOT_AVAILABLE);
		}
		return key;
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
	 * content addresses encode which tab they belong to. What is displayed while no tab is selected is
	 * addressed as a plain child.
	 */
	@Override
	public String scriptingChildSlot(ReactControl child) {
		if (_activeTabId != null && child == getState(TabBarState.ACTIVE_CONTENT__PROP)) {
			return ScriptingControl.slotSegment("tab", _activeTabId);
		}
		return null;
	}

}
