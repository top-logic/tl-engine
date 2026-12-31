/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.element;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.Location;
import com.top_logic.basic.config.annotation.DefaultContainer;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TreeProperty;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.TypeIcon;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.layout.form.values.edit.AllInAppImplementations;
import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.IReactControl;
import com.top_logic.layout.react.control.tabbar.ReactTabBarControl;
import com.top_logic.layout.react.control.tabbar.TabDefinition;
import com.top_logic.layout.view.ChildGroup;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewBuildObserver;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewUnitControl;
import com.top_logic.layout.view.channel.DirtyChannel;
import com.top_logic.layout.view.navigation.RevealPath;
import com.top_logic.layout.view.navigation.RevealRegistry;
import com.top_logic.layout.view.routing.WithFinalTitle;
import com.top_logic.layout.view.security.UnitHiding;

/**
 * UIElement that wraps {@link ReactTabBarControl}.
 *
 * <p>
 * Renders a tab bar with lazily created content for each tab. Each {@code <tab>} child in the
 * configuration defines a tab with an ID, label, and inline content elements. Selecting a tab
 * creates the content controls on demand and caches them.
 * </p>
 */
@InApp
public class TabBarElement implements UIElement {

	/**
	 * Configuration for {@link TabBarElement}.
	 */
	@TagName("tab-bar")
	@TypeIcon("css:bi bi-signpost-split")
	public interface Config extends UIElement.Config {

		@Override
		@ClassDefault(TabBarElement.class)
		Class<? extends UIElement> getImplementationClass();

		/** Configuration name for {@link #getTabs()}. */
		String TABS = "tabs";

		/** Configuration name for {@link #getActiveTab()}. */
		String ACTIVE_TAB = "active-tab";

		/** Configuration name for {@link #getEmpty()}. */
		String EMPTY = "empty";

		/**
		 * The tab definitions.
		 *
		 * @implNote Written directly as {@code <tab>} children of the {@code <tab-bar>} (the
		 *           {@code <tabs>} wrapper is optional). Keyed by {@link TabConfig#getId()} so that a
		 *           configuration fragment in another module can add, reposition
		 *           ({@code config:position}) or override individual tabs.
		 */
		@Name(TABS)
		@Key(TabConfig.ID)
		@DefaultContainer
		@TreeProperty
		List<TabConfig> getTabs();

		/**
		 * The ID of the initially active tab, or empty for the first tab.
		 *
		 * <p>
		 * A tab is active only for a user who sees it. In place of a tab that is left out, the nearest
		 * visible tab is active: the next one, or the previous one at the end of the tab bar. For a
		 * user who sees no tab at all, none is active and the tab bar shows its {@link #getEmpty()
		 * empty content}. This also holds when the active tab is left out later.
		 * </p>
		 */
		@Name(ACTIVE_TAB)
		String getActiveTab();

		/**
		 * What the tab bar shows while the user sees no tab, e.g. a hint whom to ask for access.
		 *
		 * <p>
		 * As soon as a tab is shown, the tab bar displays it in place of this content: the
		 * {@link #getActiveTab() initially active tab} if the user sees it, otherwise the first tab the
		 * user sees. Left empty, the tab bar stays empty while the user sees no tab.
		 * </p>
		 *
		 * @implNote Created when it is displayed, and disposed when a tab is displayed. Keyed by
		 *           {@link UIElement.Config#ID} so that a same-path overlay can address an element.
		 */
		@Key(UIElement.Config.ID)
		@Name(EMPTY)
		@Label("Content without tabs")
		@TreeProperty
		@Options(fun = AllInAppImplementations.class)
		List<UIElement.Config> getEmpty();
	}

	/**
	 * Configuration for a single tab.
	 */
	@TagName("tab")
	public interface TabConfig extends ContentSectionConfig, WithFinalTitle, WithBadge {

		/** Configuration name for {@link #getRoute()}. */
		String ROUTE = "route";

		/**
		 * The route segment for this tab.
		 *
		 * <p>
		 * By default (not set), the tab's {@link #getId() ID} is used as the route
		 * segment. Set to {@code "none"} to explicitly opt out of routing. Set to a
		 * custom value to use a route segment different from the ID.
		 * Routes are always relative (no leading slash).
		 * </p>
		 */
		@Name(ROUTE)
		String getRoute();
	}

	/** Personalization key segment of the content of a tab. */
	private static final String TAB_SEGMENT = "tab";

	/**
	 * Segment naming the {@link Config#getEmpty() empty content} of the tab bar in the context it is
	 * built in.
	 */
	private static final String EMPTY_SEGMENT = "tab-empty";

	private final List<TabEntry> _tabs;

	private final String _activeTab;

	private final List<UIElement> _empty;

	private final Location _location;

	private final String _cssClass;

	/**
	 * Creates a new {@link TabBarElement} from configuration.
	 */
	@CalledByReflection
	public TabBarElement(InstantiationContext context, Config config) {
		_tabs = new ArrayList<>();
		for (TabConfig tabConfig : config.getTabs()) {
			_tabs.add(new TabEntry(ContentSection.of(context, tabConfig), tabConfig.getRoute(),
				tabConfig.getFinalTitle(), tabConfig));
		}
		_activeTab = config.getActiveTab();
		_empty = config.getEmpty().stream().map(context::getInstance).collect(Collectors.toList());
		_location = config.location();
		_cssClass = config.getCssClass();
	}

	@Override
	public List<ChildGroup> getChildGroups() {
		List<ChildGroup> result = new ArrayList<>();
		for (TabEntry tab : _tabs) {
			result.add(ChildGroup.keyed(tab._section().getId(), tab._section().getChildren()));
		}
		if (!_empty.isEmpty()) {
			// Shown while no tab is active, so there is no key that would open it.
			result.add(ChildGroup.elements(_empty));
		}
		return result;
	}

	@Override
	public IReactControl createControl(ViewContext context) {
		RevealPath here = RevealPath.of(context);
		List<TabDefinition> tabDefs = new ArrayList<>();
		Map<String, UnitHiding> hidings = new LinkedHashMap<>();
		Map<String, BadgeBinding> badges = new LinkedHashMap<>();
		for (TabEntry entry : _tabs) {
			ContentSection section = entry._section();
			// The tab lies within the scope enclosing the tab bar (a sidebar item, say), so what a
			// form of the tab holds unsaved is held unsaved there as well.
			DirtyChannel dirtyChannel = new DirtyChannel(context.getDirtyChannel());
			// The content of a tab is created only when the tab is first activated, so the tab's
			// context must already say where that content will sit.
			ViewContext tabContext = context.withScope(RevealPath.class, here.append(this, section.getId()));
			TabDefinition tabDef = new TabDefinition(section.getId(), section.label(),
				ViewBuildObserver.announce(tabContext, section.getLocation(),
					() -> ViewUnitControl.create(tabContext, ctx -> createContent(section, ctx, dirtyChannel))),
				dirtyChannel);
			if (section.getIcon() != null) {
				tabDef.withIcon(section.getIcon());
			}
			UnitHiding hiding = section.hiding(context);
			if (hiding != null) {
				tabDef.withHidden(hiding.isHidden());
				hidings.put(section.getId(), hiding);
			}
			BadgeBinding badge = BadgeBinding.create(context, entry._badge());
			if (badge != null) {
				tabDef.withBadge(badge.current());
				badges.put(section.getId(), badge);
			}
			String effectiveRoute = SidebarElement.resolveRoute(entry._route(), section.getId());
			if (effectiveRoute != null) {
				tabDef.withRoute(effectiveRoute);
				tabDef.withFinalTitle(entry._finalTitle());
			}
			tabDefs.add(tabDef);
		}
		String activeTab = _activeTab != null && !_activeTab.isEmpty() ? _activeTab : null;
		ReactTabBarControl tabBar = new ReactTabBarControl(context, null, tabDefs, activeTab);
		tabBar.setCssClass(_cssClass);
		tabBar.setEmptyContent(ContentControls.emptyContent(_empty, context, EMPTY_SEGMENT, _location,
			emptyContext -> ContentControls.toControl(_empty, emptyContext)));
		hidings.forEach((id, hiding) -> hiding.bind(tabBar, hidden -> tabBar.setTabHidden(id, hidden)));
		badges.forEach((id, badge) -> badge.bind(tabBar, display -> tabBar.setTabBadge(id, display)));

		RevealRegistry registry = context.getRevealRegistry();
		if (registry != null) {
			tabBar.addCleanupAction(registry.registerContainer(this, here, tabBar));
		}

		return tabBar;
	}

	private static ReactControl createContent(ContentSection section, ViewContext context,
			DirtyChannel dirtyChannel) {
		ViewContext tabContext = section.contentContext(context, TAB_SEGMENT);
		tabContext.setDirtyChannel(dirtyChannel);
		return section.createContent(tabContext, true);
	}

	/**
	 * A configured tab, as far as it is the same for every session.
	 */
	private record TabEntry(ContentSection _section, String _route, boolean _finalTitle, WithBadge _badge) {
	}
}
