/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.sidebar;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.react.I18NConstants;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.CommandErrors;
import com.top_logic.layout.react.control.ScriptingControl;
import com.top_logic.layout.react.control.EmptyContent;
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
import com.top_logic.tool.execution.ExecutableState;
import com.top_logic.util.error.TopLogicException;


/**
 * A {@link ReactControl} that renders a sidebar with navigation items, command buttons, collapsible
 * groups, and optional header/footer slots.
 *
 * <p>
 * Navigation item content is created lazily on first selection and cached for instant re-selection.
 * State changes (collapse toggle, group expansion) are reported via callbacks so the caller can
 * handle persistence.
 * </p>
 *
 * <p>
 * While the user sees no navigation item, none is open: the sidebar then shows the
 * {@link #setEmptyContent(EmptyContent) empty content} and contributes nothing to the
 * URL. As soon as an item is shown, the sidebar opens it, see
 * {@link #setItemWithheld(String, boolean)}.
 * </p>
 *
 * <p>
 * The React component {@code TLSidebar} receives the following state:
 * </p>
 * <ul>
 * <li>{@code items} - serialized item list</li>
 * <li>{@code activeItemId} - the currently selected navigation item ID, {@code null} while no item is
 * open</li>
 * <li>{@code collapsed} - whether the desktop rail is collapsed (persisted user preference)</li>
 * <li>{@code drawerOpen} - whether the drawer of the navigation is currently shown (only while the app shell is compact)
 * (transient, always starts {@code false} on page load)</li>
 * <li>{@code activeContent} - the active item's content as a child control descriptor; while no item
 * is open, the empty content, or {@code null} without one</li>
 * <li>{@code headerContent} - optional header slot child control descriptor (expanded mode)</li>
 * <li>{@code headerCollapsedContent} - optional header slot child control descriptor (collapsed
 * mode)</li>
 * <li>{@code footerContent} - optional footer slot child control descriptor (expanded mode)</li>
 * <li>{@code footerCollapsedContent} - optional footer slot child control descriptor (collapsed
 * mode)</li>
 * <li>{@code drawerToggleContribution} - optional hidden child control descriptor whose
 * {@code SlotContentControl} contributes a drawer-toggle button to {@code <slot
 * name="appbar-leading"/>} (set via {@link #setDrawerToggleContribution(ReactControl)})</li>
 * </ul>
 */
public class ReactSidebarControl extends ReactControl implements RoutingParticipant, ChildRevealer {

	private static final String REACT_MODULE = "TLSidebar";

	private static final String ITEMS = "items";

	private static final String ACTIVE_ITEM_ID = "activeItemId";

	private static final String COLLAPSED = "collapsed";

	private static final String DRAWER_OPEN = "drawerOpen";

	private static final String ACTIVE_CONTENT = "activeContent";

	private static final String HEADER_CONTENT = "headerContent";

	private static final String FOOTER_CONTENT = "footerContent";

	private static final String HEADER_COLLAPSED_CONTENT = "headerCollapsedContent";

	private static final String FOOTER_COLLAPSED_CONTENT = "footerCollapsedContent";

	private static final String DRAWER_TOGGLE_CONTRIBUTION = "drawerToggleContribution";

	/** The {@link ReactCommandHandler} that selects a navigation item. */
	public static final String SELECT_ITEM_COMMAND = "selectItem";

	/** The {@link ReactCommandHandler} that executes a sidebar command item. */
	public static final String EXECUTE_COMMAND_COMMAND = "executeCommand";

	/** The {@link ReactCommandHandler} that expands or collapses a sidebar group. */
	public static final String TOGGLE_GROUP_COMMAND = "toggleGroup";

	private final Consumer<Boolean> _onCollapseChanged;

	private final BiConsumer<String, Boolean> _onGroupToggled;

	private final Map<String, Boolean> _groupStates;

	private final List<SidebarItem> _items;

	private final ReactControl _headerContent;

	private final ReactControl _headerCollapsedContent;

	private final ReactControl _footerContent;

	private final ReactControl _footerCollapsedContent;

	private ReactControl _drawerToggleContribution;

	private final LinkedHashMap<String, ReactControl> _contentCache = new LinkedHashMap<>();

	/** The ID of the configured start item, {@code null} for none. */
	private final String _startItemId;

	/** The ID of the open navigation item, {@code null} while none is open. */
	private String _activeItemId;

	/** What is shown while no item is open. */
	private EmptyContent _emptyContent = EmptyContent.NONE;

	private boolean _collapsed;

	private boolean _drawerOpen;

	/**
	 * The hamburger button opening the drawer, told whenever the drawer opens or closes; {@code null} without one.
	 */
	private DrawerToggleControl _drawerToggle;

	private final List<RouteChangeListener> _routeChangeListeners = new ArrayList<>();

	/**
	 * Creates a new {@link ReactSidebarControl}.
	 *
	 * @param items
	 *        The navigation item list.
	 * @param initialActiveItemId
	 *        The initially active navigation item ID, or {@code null} to default to the first
	 *        navigation item the user sees. See {@link #initialActiveItemId(List, String)} for the
	 *        choice when the user does not see the given item.
	 * @param initialCollapsed
	 *        The initial collapsed state (pre-loaded by the caller).
	 * @param initialGroupStates
	 *        Pre-loaded group expansion state overrides. Keys are group IDs, values are expanded
	 *        flags. May be {@code null} or empty for defaults.
	 * @param onCollapseChanged
	 *        Called when the user toggles the sidebar collapse. Receives the new collapsed state.
	 *        May be {@code null} if no persistence is desired.
	 * @param onGroupToggled
	 *        Called when the user toggles a group's expansion. Receives ({@code groupId}, expanded).
	 *        May be {@code null} if no persistence is desired.
	 * @param headerContent
	 *        Optional header slot control shown when expanded, or {@code null}.
	 * @param headerCollapsedContent
	 *        Optional header slot control shown when collapsed, or {@code null}.
	 * @param footerContent
	 *        Optional footer slot control shown when expanded, or {@code null}.
	 * @param footerCollapsedContent
	 *        Optional footer slot control shown when collapsed, or {@code null}.
	 */
	public ReactSidebarControl(ReactContext context, List<SidebarItem> items, String initialActiveItemId,
			boolean initialCollapsed, Map<String, Boolean> initialGroupStates,
			Consumer<Boolean> onCollapseChanged, BiConsumer<String, Boolean> onGroupToggled,
			ReactControl headerContent, ReactControl headerCollapsedContent,
			ReactControl footerContent, ReactControl footerCollapsedContent) {
		super(context, null, REACT_MODULE);
		_items = new ArrayList<>(items);
		_collapsed = initialCollapsed;
		_onCollapseChanged = onCollapseChanged;
		_onGroupToggled = onGroupToggled;
		_headerContent = headerContent;
		_headerCollapsedContent = headerCollapsedContent;
		_footerContent = footerContent;
		_footerCollapsedContent = footerCollapsedContent;

		// Track group states in memory for refreshItems().
		Map<String, Boolean> groupStates =
			initialGroupStates != null ? initialGroupStates : Collections.emptyMap();
		_groupStates = new HashMap<>(groupStates);

		// Determine initial active item.
		_startItemId = initialActiveItemId;
		_activeItemId = initialActiveItemId(_items, _startItemId);

		putState(ITEMS, serializeItems(_items));
		putState(ACTIVE_ITEM_ID, _activeItemId);
		putState(COLLAPSED, Boolean.valueOf(_collapsed));
		putState(DRAWER_OPEN, Boolean.valueOf(_drawerOpen));
		if (_headerContent != null) {
			putState(HEADER_CONTENT, _headerContent);
		}
		if (_headerCollapsedContent != null) {
			putState(HEADER_COLLAPSED_CONTENT, _headerCollapsedContent);
		}
		if (_footerContent != null) {
			putState(FOOTER_CONTENT, _footerContent);
		}
		if (_footerCollapsedContent != null) {
			putState(FOOTER_COLLAPSED_CONTENT, _footerCollapsedContent);
		}
	}

	/**
	 * Installs a control that the sidebar carries as an invisible child so its slot-content
	 * contribution registers with the same lifecycle as the sidebar. Must be called before the
	 * sidebar is rendered.
	 *
	 * <p>
	 * Typical use: the {@code SidebarElement} creates a {@code SlotContentControl} containing a
	 * drawer-toggle button targeting {@code <slot name="appbar-leading"/>}; the sidebar then owns
	 * its attach/detach lifecycle so the contribution registers when the sidebar mounts.
	 * </p>
	 */
	public void setDrawerToggleContribution(ReactControl contribution) {
		_drawerToggleContribution = contribution;
		if (contribution != null) {
			putState(DRAWER_TOGGLE_CONTRIBUTION, contribution);
		}
	}

	/**
	 * Installs what the sidebar shows while no navigation item is open, because the user sees none.
	 * Must be called before the sidebar is rendered.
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

	/**
	 * Registers the button that opens the drawer, so it can report the drawer's state.
	 */
	void setDrawerToggle(DrawerToggleControl toggle) {
		_drawerToggle = toggle;
		updateDrawerToggle();
	}

	/**
	 * Brings the button opening the drawer in line with the navigation: a drawer with nothing to show is
	 * not offered, and closed if it is open.
	 */
	private void updateDrawerToggle() {
		boolean empty = !hasNavigation();
		if (empty && _drawerOpen) {
			_drawerOpen = false;
			putState(DRAWER_OPEN, Boolean.FALSE);
		}
		if (_drawerToggle != null) {
			_drawerToggle.setHidden(empty);
			_drawerToggle.setOpen(_drawerOpen);
		}
	}

	/**
	 * Convenience constructor without collapsed-mode slot alternatives and no callbacks.
	 */
	public ReactSidebarControl(ReactContext context, List<SidebarItem> items, String initialActiveItemId,
			boolean initialCollapsed, ReactControl headerContent, ReactControl footerContent) {
		this(context, items, initialActiveItemId, initialCollapsed, null, null, null,
			headerContent, null, footerContent, null);
	}

	@Override
	protected void onBeforeWrite() {
		super.onBeforeWrite();
		createDisplayedContent();
	}

	/**
	 * Creates the content of the open item - the {@link #setEmptyContent(EmptyContent) empty
	 * content} while none is open -, unless a URL being adopted may still name another item.
	 */
	@Override
	public boolean createDisplayedContent() {
		if (getState(ACTIVE_CONTENT) != null) {
			return false;
		}
		RouteManager routeManager = getReactContext().getRouteManager();
		if (routeManager != null && routeManager.postponeContent(this, this::createDisplayedContent)) {
			return false;
		}
		ReactControl activeContent = getOrCreateContent(_activeItemId);
		if (activeContent == null) {
			return false;
		}
		putState(ACTIVE_CONTENT, activeContent);
		if (isAttached()) {
			activeContent.attach();
		}
		return true;
	}

	/**
	 * Also disposes the contents of items visited earlier: only the active item's content is part of
	 * the state, the others are only reachable through the cache.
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
	 * Selects the navigation item with the given ID.
	 *
	 * <p>
	 * An item selected is visible: the groups enclosing it are expanded. The user may collapse them
	 * afterwards, which stands until another item is selected.
	 * </p>
	 */
	public void selectItem(String itemId) {
		if (itemId.equals(_activeItemId)) {
			// No navigation, but on mobile the user just picked something from the open drawer -
			// fold the drawer away so the previously selected view stays visible.
			closeDrawerIfOpen();
			return;
		}
		ReactControl previousContent = _contentCache.get(_activeItemId);

		if (!isSSEAttached()) {
			// Nothing is rendered yet, so the selection is applied by dropping the content of the item
			// left behind: onBeforeWrite() then mounts the content of the selected one, instead of
			// writing the display of the item the highlight no longer names.
			TeardownScope.run(() -> {
				leaveItem(previousContent);
				_activeItemId = itemId;
				putState(ACTIVE_ITEM_ID, _activeItemId);
				expandGroupsOf(itemId);
				putState(ACTIVE_CONTENT, null);
			});
			return;
		}

		// Exchanging the display is how the navigation is carried out, so it is applied as one: the
		// address bar gains a history entry for the item now selected, and not a correction for every
		// participant that appears or disappears on the way there. That includes the content left: the
		// history entry the user comes from keeps the address of what it displayed.
		RouteManager routeManager = getReactContext().getRouteManager();
		if (routeManager != null) {
			routeManager.navigate(() -> displayItem(itemId, previousContent));
		} else {
			displayItem(itemId, previousContent);
		}
	}

	/**
	 * Exchanges the displayed content for the content of the given item.
	 *
	 * @param itemId
	 *        The item to display, {@code null} to open none and display the
	 *        {@link #setEmptyContent(EmptyContent) empty content}.
	 * @param previousContent
	 *        The content displayed until now, or {@code null} if there was none.
	 */
	private void displayItem(String itemId, ReactControl previousContent) {
		try {
			leaveItem(previousContent);
		} finally {
			// Not in the teardown of the content left: a failure of the content created here is reported
			// where it is created.
			showItem(itemId);
		}
	}

	private void showItem(String itemId) {
		_activeItemId = itemId;

		ReactControl content = getOrCreateContent(itemId);

		Object tx = beginUpdate();
		putState(ACTIVE_ITEM_ID, itemId);
		expandGroupsOf(itemId);
		putState(ACTIVE_CONTENT, content);
		closeDrawerIfOpen();
		commitUpdate(tx);

		if (content != null && isAttached()) {
			content.attach();
		}

		notifyRouteListeners();
	}

	/**
	 * Takes the content of the active item out of the display, while this sidebar still names that
	 * item.
	 *
	 * <p>
	 * Everything the content contributed to its surroundings - a routing participant naming the tab
	 * it showed, above all - is contributed for the page it belongs to. Left in place while the
	 * sidebar already names another item, it is read as belonging to that: the composed URL then
	 * carries a segment of a page no longer displayed.
	 * </p>
	 *
	 * <p>
	 * The content of an item is kept for when the item is selected again. The
	 * {@link #setEmptyContent(EmptyContent) empty content}, displayed while no item is
	 * open, is disposed.
	 * </p>
	 *
	 * @param content
	 *        The content of the active item, or {@code null} if there is none.
	 */
	private void leaveItem(ReactControl content) {
		TeardownScope.run(() -> {
			if (content != null) {
				content.detach();
			}
			_emptyContent.dispose();
		});
	}

	/**
	 * Opens the item the sidebar {@link #initialActiveItemId(List, String) starts} with, if none is
	 * open and the user sees one by now.
	 *
	 * <p>
	 * Nobody navigated to the item, so the address bar is completed with it without a history entry:
	 * the back button leads to the page before, not to the display without an item.
	 * </p>
	 *
	 * <p>
	 * An empty content holding unsaved changes stays. The user opens the item from the sidebar, which
	 * asks about the changes.
	 * </p>
	 */
	private void openStartItem() {
		if (isDisposed() || _activeItemId != null || _emptyContent.hasUnsavedChanges()) {
			return;
		}
		String itemId = initialActiveItemId(_items, _startItemId);
		if (itemId == null) {
			return;
		}
		if (!isAttached()) {
			// Not displayed: the content of the item is created when the sidebar is.
			TeardownScope.run(() -> {
				_emptyContent.dispose();
				_activeItemId = itemId;
				putState(ACTIVE_ITEM_ID, _activeItemId);
				expandGroupsOf(itemId);
				putState(ACTIVE_CONTENT, null);
			});
			return;
		}
		RouteManager routeManager = getReactContext().getRouteManager();
		if (routeManager != null) {
			routeManager.settle(() -> displayItem(itemId, null));
		} else {
			displayItem(itemId, null);
		}
	}

	/**
	 * Expands the groups enclosing the given item, at any depth.
	 *
	 * <p>
	 * Not reported to the callback for toggled groups: what is stored for the user is what they chose
	 * themselves.
	 * </p>
	 */
	private void expandGroupsOf(String itemId) {
		List<GroupItem> collapsed = new ArrayList<>();
		collectCollapsedGroups(itemId, _items, collapsed);
		if (collapsed.isEmpty()) {
			return;
		}
		for (GroupItem group : collapsed) {
			_groupStates.put(group.getId(), Boolean.TRUE);
		}
		refreshItems();
	}

	/**
	 * Adds the collapsed groups enclosing the given item to the result.
	 *
	 * @return Whether the item is among the given ones or inside one of them.
	 */
	private boolean collectCollapsedGroups(String itemId, List<SidebarItem> items, List<GroupItem> result) {
		for (SidebarItem item : items) {
			if (item.getId().equals(itemId)) {
				return true;
			}
			if (item instanceof ContainerItem container
				&& collectCollapsedGroups(itemId, container.getChildren(), result)) {
				if (item instanceof GroupItem group && !isExpanded(group)) {
					result.add(group);
				}
				return true;
			}
		}
		return false;
	}

	private boolean isExpanded(GroupItem group) {
		Boolean tracked = _groupStates.get(group.getId());
		return tracked != null ? tracked.booleanValue() : group.isInitiallyExpanded();
	}

	/**
	 * Reports the route of the selected item to the {@link RouteChangeListener}s.
	 *
	 * <p>
	 * An item without a route is reported as well, with an empty segment, and so is no item being
	 * open: the address bar has to leave the item selected before, whose segment no longer describes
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
	 * Updates the badge of the entry of a navigation or command item.
	 *
	 * @param itemId
	 *        The ID of the item to update, also of an item within a group.
	 * @param badge
	 *        The new badge, or {@code null} to remove the badge.
	 */
	public void updateBadge(String itemId, BadgeDisplay badge) {
		SidebarItem item = findItem(itemId);
		if (item == null || Objects.equals(item.getBadge(), badge)) {
			return;
		}
		item.setBadge(badge);
		refreshItems();
	}

	/**
	 * Draws the item with the given ID, or leaves it out.
	 *
	 * <p>
	 * The item stays part of the sidebar: an open navigation item that is withheld stays open and
	 * keeps displaying its content.
	 * </p>
	 *
	 * <p>
	 * While no navigation item is open, drawing one opens it: the start item if the user sees it,
	 * otherwise the first item the user sees. That is decided when the running interaction has
	 * completed, because one change may show several items, which are reported one after another.
	 * </p>
	 *
	 * @param itemId
	 *        The ID of the item, also of an item within a group.
	 * @param withheld
	 *        Whether the item is left out.
	 *
	 * @see SidebarItem#setWithheld(boolean)
	 */
	public void setItemWithheld(String itemId, boolean withheld) {
		SidebarItem item = findItem(itemId);
		if (item == null || item.isWithheld() == withheld) {
			return;
		}
		item.setWithheld(withheld);
		refreshItems();
		if (!withheld && _activeItemId == null) {
			DeliveryScope.afterInteraction(this::openStartItem);
		}
	}

	/**
	 * Re-serializes the item list - merging the group expansion states tracked here - and pushes it
	 * to the client.
	 *
	 * <p>
	 * To be called after an item's state was changed through its setters
	 * ({@link SidebarItem#setBadge(BadgeDisplay)}, {@link CommandItem#setHidden(boolean)},
	 * {@link CommandItem#setDisabled(boolean)}): the items are held as objects and serialized as a
	 * whole, so a change to one of them reaches the display only with the list it is part of.
	 * </p>
	 */
	public void refreshItems() {
		putState(ITEMS, serializeItems(_items));
		updateDrawerToggle();
	}

	/**
	 * Whether the navigation displays something in the drawer: an item, a header or a footer.
	 */
	private boolean hasNavigation() {
		return _headerContent != null || _footerContent != null || hasDrawnItem(_items);
	}

	private static boolean hasDrawnItem(List<SidebarItem> items) {
		for (SidebarItem item : items) {
			if (item.isWithheld()
				|| (item instanceof NavigationItem navigation && navigation.isHidden())
				|| (item instanceof CommandItem command && command.isHidden())) {
				continue;
			}
			// A section is a heading over its items, drawn with them only.
			if (!(item instanceof SectionItem section) || hasDrawnItem(section.getChildren())) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Serializes the given items for the client, applying the expansion state tracked in
	 * {@link #handleToggleGroup(ToggleGroupArguments)} to every {@link GroupItem} it names.
	 *
	 * <p>
	 * A group nested in a group or a section is as much a group as one at the top, so the descent
	 * follows {@link ContainerItem#getChildren()} all the way down: the state the user last chose
	 * is applied wherever the group sits, and the sidebar comes back as it was left rather than
	 * snapping the inner groups back to their configured default.
	 * </p>
	 *
	 * @param items
	 *        The items to serialize.
	 * @return The item list as the client receives it.
	 */
	private List<Map<String, Object>> serializeItems(List<SidebarItem> items) {
		List<Map<String, Object>> itemList = new ArrayList<>();
		for (SidebarItem item : items) {
			Map<String, Object> itemMap = item.toStateMap();
			if (item instanceof GroupItem group) {
				itemMap.put(GroupItem.EXPANDED, Boolean.valueOf(isExpanded(group)));
			}
			if (item instanceof ContainerItem) {
				itemMap.put(ContainerItem.CHILDREN, serializeItems(((ContainerItem) item).getChildren()));
			}
			itemList.add(itemMap);
		}
		return itemList;
	}

	/**
	 * Finds a sidebar item by ID, searching recursively into groups and sections.
	 *
	 * @param itemId
	 *        The item ID to search for.
	 * @return The item, or {@code null} if not found.
	 */
	public SidebarItem findItem(String itemId) {
		return findItemRecursive(itemId, _items);
	}

	private static SidebarItem findItemRecursive(String itemId, List<SidebarItem> items) {
		for (SidebarItem item : items) {
			if (item.getId().equals(itemId)) {
				return item;
			}
			if (item instanceof ContainerItem) {
				SidebarItem found = findItemRecursive(itemId, ((ContainerItem) item).getChildren());
				if (found != null) {
					return found;
				}
			}
		}
		return null;
	}

	/**
	 * The content displayed for the given item.
	 *
	 * @param itemId
	 *        The ID of the item, {@code null} for the
	 *        {@link #setEmptyContent(EmptyContent) empty content}.
	 * @return The content, {@code null} for no item without an empty content.
	 */
	private ReactControl getOrCreateContent(String itemId) {
		if (itemId == null) {
			return _emptyContent.getOrCreate();
		}
		ReactControl cached = _contentCache.get(itemId);
		if (cached != null) {
			return cached;
		}

		NavigationItem navItem = findNavItem(itemId, _items);
		ReactControl content = navItem.getContentFactory().get();
		_contentCache.put(itemId, content);
		return content;
	}

	private NavigationItem findNavItem(String itemId, List<SidebarItem> items) {
		for (SidebarItem item : items) {
			if (item instanceof NavigationItem && item.getId().equals(itemId)) {
				return (NavigationItem) item;
			}
			if (item instanceof ContainerItem) {
				NavigationItem found = findNavItem(itemId, ((ContainerItem) item).getChildren());
				if (found != null) {
					return found;
				}
			}
		}
		return null;
	}

	private CommandItem findCommandItem(String itemId, List<SidebarItem> items) {
		for (SidebarItem item : items) {
			if (item instanceof CommandItem && item.getId().equals(itemId)) {
				return (CommandItem) item;
			}
			if (item instanceof ContainerItem) {
				CommandItem found = findCommandItem(itemId, ((ContainerItem) item).getChildren());
				if (found != null) {
					return found;
				}
			}
		}
		return null;
	}

	/**
	 * The ID of the open navigation item, {@code null} while none is open because the user sees none.
	 */
	public String getActiveItemId() {
		return _activeItemId;
	}

	/**
	 * The navigation item a sidebar opens with.
	 *
	 * <p>
	 * The configured item, as long as the user sees it: it is among the items (an item the user may
	 * never see is not built at all) and neither it nor a group or section enclosing it is
	 * {@link SidebarItem#isWithheld() withheld}. Otherwise, and without a configured item, the first
	 * navigation item the user sees, in the order the items are listed, descending into groups and
	 * sections; an item {@link NavigationItem#isHidden() hidden} from the sidebar is skipped there.
	 * When the user sees no navigation item at all, the sidebar opens none.
	 * </p>
	 *
	 * <p>
	 * This decides the start, and which item is opened when one is shown while none is open. An item
	 * that is open when its entry is withheld later stays open, see
	 * {@link #setItemWithheld(String, boolean)}.
	 * </p>
	 *
	 * @param items
	 *        The items of the sidebar.
	 * @param configured
	 *        The ID of the configured start item, {@code null} for none.
	 * @return The ID of the item to open, {@code null} if the user sees no navigation item.
	 */
	static String initialActiveItemId(List<SidebarItem> items, String configured) {
		if (configured != null && findShownNavItem(configured, items) != null) {
			return configured;
		}
		return findFirstShownNavItemId(items);
	}

	/**
	 * Whether the navigation item with the given ID is not drawn: it or a group or section enclosing
	 * it is {@link SidebarItem#isWithheld() withheld}.
	 *
	 * @return {@code false} for an ID that names no navigation item.
	 */
	private boolean isWithheld(String itemId) {
		return findNavItem(itemId, _items) != null && findShownNavItem(itemId, _items) == null;
	}

	/**
	 * The navigation item with the given ID, if neither it nor a container enclosing it is
	 * {@link SidebarItem#isWithheld() withheld}.
	 */
	private static NavigationItem findShownNavItem(String itemId, List<SidebarItem> items) {
		for (SidebarItem item : items) {
			if (item.isWithheld()) {
				continue;
			}
			if (item instanceof NavigationItem && item.getId().equals(itemId)) {
				return (NavigationItem) item;
			}
			if (item instanceof ContainerItem) {
				NavigationItem found = findShownNavItem(itemId, ((ContainerItem) item).getChildren());
				if (found != null) {
					return found;
				}
			}
		}
		return null;
	}

	/**
	 * The ID of the first navigation item the user sees: neither {@link NavigationItem#isHidden()
	 * hidden} nor {@link SidebarItem#isWithheld() withheld}, in no withheld container.
	 */
	private static String findFirstShownNavItemId(List<SidebarItem> items) {
		for (SidebarItem item : items) {
			if (item.isWithheld()) {
				continue;
			}
			if (item instanceof NavigationItem && !((NavigationItem) item).isHidden()) {
				return item.getId();
			}
			if (item instanceof ContainerItem) {
				String found = findFirstShownNavItemId(((ContainerItem) item).getChildren());
				if (found != null) {
					return found;
				}
			}
		}
		return null;
	}

	// -- RoutingParticipant --

	@Override
	public List<RoutePattern> declaredRoutes() {
		List<RoutePattern> routes = new ArrayList<>();
		collectRoutes(routes, _items);
		return routes;
	}

	private void collectRoutes(List<RoutePattern> routes, List<SidebarItem> items) {
		for (SidebarItem item : items) {
			if (item instanceof NavigationItem) {
				String route = ((NavigationItem) item).getRoute();
				if (route != null) {
					routes.add(RoutePattern.compile(route, item.getId()));
				}
			}
			if (item instanceof ContainerItem) {
				collectRoutes(routes, ((ContainerItem) item).getChildren());
			}
		}
	}

	/**
	 * Selects the item the URL names, letting the item being left veto the switch while it holds
	 * unsaved changes.
	 *
	 * <p>
	 * A URL is refused for the same reason a click on the item is: what the user typed into the page
	 * being left is not dropped because an address named another page. The
	 * {@link ChannelVetoException} reaches whoever resolves the URL, which ends its adoption and
	 * leaves the sidebar showing the item it shows.
	 * </p>
	 *
	 * <p>
	 * The groups enclosing the item are expanded, also where the URL a sidebar is first displayed
	 * with names the item it starts with. A URL naming the item displayed already - a reload, a step
	 * within its page - leaves the groups as the user has them.
	 * </p>
	 */
	@Override
	public void activateRoute(RouteMatch match) {
		boolean displayed = getState(ACTIVE_CONTENT) != null;
		revealChild(match.itemId());
		if (!displayed) {
			expandGroupsOf(match.itemId());
		}
	}

	/**
	 * A route is accepted while its item is not {@link #isWithheld(String) withheld}.
	 *
	 * <p>
	 * The routes of withheld items stay {@link #declaredRoutes() declared}, because the item may be
	 * shown again later and its route then has to work; whether it opens is decided when the URL is
	 * taken up. A URL naming a withheld item is treated like one naming nothing: the sidebar keeps the
	 * item it shows - or stays without one -, and the address bar is corrected to it.
	 * </p>
	 */
	@Override
	public boolean acceptsRoute(RouteMatch match) {
		return !isWithheld(match.itemId());
	}

	@Override
	public RouteSegment activeRouteSegment() {
		NavigationItem activeItem = findNavItem(_activeItemId, _items);
		if (activeItem != null && activeItem.getRoute() != null) {
			RoutePattern pattern = RoutePattern.compile(activeItem.getRoute(), activeItem.getId());
			return new RouteSegment(pattern.produce(Map.of()));
		}
		return null;
	}

	/**
	 * Closes an item only a URL or a link leads to, if the user sees no item in the sidebar.
	 *
	 * <p>
	 * A URL naming no item is the address of the {@link #setEmptyContent(EmptyContent) empty
	 * content} then, which the way back from a {@link NavigationItem#isHidden() hidden} item leads to.
	 * Otherwise, the sidebar keeps the item it shows, also an open item whose entry was withheld
	 * later.
	 * </p>
	 */
	@Override
	public void resetRoute() {
		if (_activeItemId == null || isWithheld(_activeItemId)
			|| initialActiveItemId(_items, _startItemId) != null) {
			return;
		}
		List<StateHandler> dirtyHandlers = displayedChanges();
		if (!dirtyHandlers.isEmpty()) {
			throw new ChannelVetoException(dirtyHandlers, this::closeItem);
		}
		closeItem();
	}

	private void closeItem() {
		if (_activeItemId != null) {
			displayItem(null, _contentCache.get(_activeItemId));
		}
	}

	/**
	 * The label of the selected item, where the item has a route.
	 *
	 * <p>
	 * An item without a route names no page: the URL ends above it, and so does the title, which is
	 * left to the participants around this sidebar.
	 * </p>
	 */
	@Override
	public ResKey activeRouteLabel() {
		NavigationItem activeItem = findNavItem(_activeItemId, _items);
		if (activeItem == null || activeItem.getRoute() == null) {
			return null;
		}
		String label = activeItem.getLabel();
		return label == null || label.isEmpty() ? null : ResKey.text(label);
	}

	/**
	 * The content of a selected item without a route has no URL, and neither has what is displayed
	 * while no item is open: a segment it contributed would stand where the segment of an item
	 * belongs.
	 */
	@Override
	public boolean routesContent() {
		NavigationItem activeItem = findNavItem(_activeItemId, _items);
		return activeItem != null && activeItem.getRoute() != null;
	}

	/**
	 * The content of a selected item with a route that is declared the
	 * {@link NavigationItem#isFinalTitle() final title} does not rename the page.
	 */
	@Override
	public boolean titlesContent() {
		NavigationItem activeItem = findNavItem(_activeItemId, _items);
		return activeItem == null || activeItem.getRoute() == null || !activeItem.isFinalTitle();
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
	 * Selects the navigation item with the given id, letting the item being left veto the switch
	 * while it holds unsaved changes.
	 *
	 * <p>
	 * Only leaving the item asks about unsaved changes; the item already displayed is selected
	 * without a question. A URL that stays within that item - a deeper segment it shows, a query
	 * parameter refining it, a step back between two addresses of the same page - reaches the
	 * sidebar as the item it displays: nothing here is being left, so nothing is asked, and the
	 * participant the URL does concern keeps its say.
	 * </p>
	 *
	 * <p>
	 * An item that is {@link #isWithheld(String) withheld} is not opened: the user does not see it,
	 * so neither the select command nor a display the application asks for (e.g.
	 * {@code <show-view>}) takes the user there, and the sidebar keeps the item it shows. A URL
	 * naming such an item does not get here, see {@link #acceptsRoute(RouteMatch)}. An open item
	 * whose entry is withheld stays open.
	 * </p>
	 *
	 * @throws TopLogicException
	 *         With {@link I18NConstants#ERROR_NAVIGATION_NOT_AVAILABLE} for a withheld item.
	 */
	@Override
	public void revealChild(String key) {
		List<StateHandler> dirtyHandlers = dirtyHandlers(key);
		if (!dirtyHandlers.isEmpty()) {
			throw new ChannelVetoException(dirtyHandlers, () -> selectItem(key));
		}

		selectItem(key);
	}

	/**
	 * The unsaved changes of the item being left, none for the item displayed already.
	 *
	 * @throws TopLogicException
	 *         With {@link I18NConstants#ERROR_NAVIGATION_NOT_AVAILABLE} for a withheld item.
	 */
	@Override
	public List<StateHandler> dirtyHandlers(String key) {
		if (key.equals(_activeItemId)) {
			return List.of();
		}
		if (isWithheld(key)) {
			throw new TopLogicException(I18NConstants.ERROR_NAVIGATION_NOT_AVAILABLE);
		}
		return displayedChanges();
	}

	/**
	 * The unsaved changes in what is displayed: the content of the open item, or the
	 * {@link #setEmptyContent(EmptyContent) empty content} without one.
	 */
	private List<StateHandler> displayedChanges() {
		NavigationItem currentItem = findNavItem(_activeItemId, _items);
		DirtyChannel dirtyChannel =
			currentItem == null ? _emptyContent.getDirtyChannel() : currentItem.getDirtyChannel();
		return dirtyChannel == null ? List.of() : dirtyChannel.getDirtyHandlers();
	}

	/**
	 * Handles navigation item selection from the client.
	 *
	 * <p>
	 * Only an item the sidebar actually offers can be navigated to: a {@link NavigationItem#isHidden()
	 * hidden} item and a {@link #isWithheld(String) withheld} one are not displayed, so selecting
	 * them is refused instead of switching to a view the user interface does not present.
	 * </p>
	 */
	@ReactCommandHandler(SELECT_ITEM_COMMAND)
	void handleSelectItem(SelectItemArguments args) {
		String itemId = args.getItemId();

		NavigationItem targetItem = findNavItem(itemId, _items);
		if (targetItem != null && targetItem.isHidden()) {
			throw new TopLogicException(I18NConstants.ERROR_NAVIGATION_NOT_AVAILABLE);
		}

		revealChild(itemId);
	}

	/**
	 * Handles command item execution from the client.
	 *
	 * <p>
	 * Only an item the sidebar actually offers for activation runs its action: a
	 * {@link CommandItem#isHidden() hidden} item is not displayed and a
	 * {@link CommandItem#isDisabled() disabled} one is displayed out of reach, so both are refused
	 * instead of running a command the user interface does not offer. The item's state follows the
	 * hosted command's executability, which anything that can address this command would otherwise
	 * bypass. The refusal reports the item's {@link CommandItem#getExecutableState() state}, whose
	 * reason tells the user why the command is not offered.
	 * </p>
	 */
	@ReactCommandHandler(EXECUTE_COMMAND_COMMAND)
	void handleExecuteCommand(ReactContext context, ExecuteCommandArguments args) {
		String itemId = args.getItemId();
		CommandItem cmdItem = findCommandItem(itemId, _items);
		if (cmdItem != null) {
			ExecutableState state = cmdItem.getExecutableState();
			if (!state.isExecutable()) {
				throw CommandErrors.notExecutable(state);
			}
			try {
				cmdItem.getAction().execute(context);
			} finally {
				closeDrawerIfOpen();
			}
		}
	}

	/**
	 * Closes the mobile drawer if it is currently open; no-op otherwise.
	 *
	 * <p>
	 * Called after a nav-item selection or command-item execution: the user has indicated
	 * their next intent so the drawer should fold itself away. On desktop {@code _drawerOpen}
	 * is always {@code false}, making this a no-op there.
	 * </p>
	 */
	private void closeDrawerIfOpen() {
		if (_drawerOpen) {
			_drawerOpen = false;
			putState(DRAWER_OPEN, Boolean.valueOf(_drawerOpen));
			updateDrawerToggle();
		}
	}

	/**
	 * Toggles the desktop rail's collapsed state (persisted user preference).
	 *
	 * <p>
	 * Triggered by the user clicking the in-rail collapse button. On mobile this state is unused;
	 * the mobile drawer's visibility is driven by {@link #toggleDrawer()} instead.
	 * </p>
	 */
	public void toggleCollapse() {
		_collapsed = !_collapsed;
		if (_onCollapseChanged != null) {
			_onCollapseChanged.accept(Boolean.valueOf(_collapsed));
		}
		putState(COLLAPSED, Boolean.valueOf(_collapsed));
	}

	/**
	 * Handles collapse toggle from the client.
	 */
	@ReactCommandHandler(value = "toggleCollapse", technical = true)
	void handleToggleCollapse() {
		toggleCollapse();
	}

	/**
	 * Toggles the mobile drawer's open state (transient — not persisted).
	 *
	 * <p>
	 * Triggered by the hamburger button in the app bar, by Escape in the drawer or by a click on its scrim.
	 * Independent of {@link #toggleCollapse()}, so the desktop rail preference is preserved across
	 * mobile drawer interactions. Always defaults to {@code false} on a fresh page load.
	 * </p>
	 */
	public void toggleDrawer() {
		_drawerOpen = !_drawerOpen;
		putState(DRAWER_OPEN, Boolean.valueOf(_drawerOpen));
		updateDrawerToggle();
	}

	/**
	 * Handles mobile drawer toggle from the client.
	 */
	@ReactCommandHandler(value = "toggleDrawer", technical = true)
	void handleToggleDrawer() {
		toggleDrawer();
	}

	/**
	 * Handles group expand/collapse toggle from the client.
	 *
	 * <p>
	 * The choice becomes part of the state of the sidebar, which a reload of the page is written from.
	 * </p>
	 */
	@ReactCommandHandler(value = TOGGLE_GROUP_COMMAND, technical = true)
	void handleToggleGroup(ToggleGroupArguments args) {
		String itemId = args.getItemId();
		boolean expanded = args.isExpanded();
		_groupStates.put(itemId, Boolean.valueOf(expanded));
		refreshItems();
		if (_onGroupToggled != null) {
			_onGroupToggled.accept(itemId, Boolean.valueOf(expanded));
		}
	}

	/**
	 * Addresses the active navigation item's content by the item's stable ID (e.g.
	 * {@code item[administration]}), so content addresses encode which sidebar item they belong to.
	 * What is displayed while no item is open is addressed as a plain child.
	 */
	@Override
	public String scriptingChildSlot(ReactControl child) {
		if (_activeItemId != null && child == getState(ACTIVE_CONTENT)) {
			return ScriptingControl.slotSegment("item", _activeItemId);
		}
		return null;
	}

}
