/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.element;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.layout.form.values.edit.AllInAppImplementations;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.DefaultContainer;
import com.top_logic.basic.config.annotation.GlobalKey;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.TreeProperty;
import com.top_logic.basic.config.annotation.TypeIcon;
import com.top_logic.basic.config.annotation.defaults.BooleanDefault;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.wrap.person.PersonalConfiguration;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.IReactControl;
import com.top_logic.layout.view.ContentPartConfig;
import com.top_logic.layout.view.ChildGroup;
import com.top_logic.util.Resources;
import com.top_logic.layout.react.control.sidebar.DrawerToggleControl;
import com.top_logic.layout.react.control.sidebar.NavigationItem;
import com.top_logic.layout.react.control.sidebar.ReactSidebarControl;
import com.top_logic.layout.react.control.sidebar.SidebarItem;
import com.top_logic.layout.structure.PersonalizingExpandable;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewUnitControl;
import com.top_logic.layout.view.channel.ChannelCondition;
import com.top_logic.layout.view.navigation.RevealPath;
import com.top_logic.layout.view.navigation.RevealRegistry;
import com.top_logic.layout.view.routing.WithFinalTitle;
import com.top_logic.layout.view.security.AccessChecks;
import com.top_logic.layout.view.security.UnitAccess;
import com.top_logic.layout.view.security.UnitHiding;
import com.top_logic.layout.view.security.WithAccessControl;
import com.top_logic.layout.view.channel.DirtyChannel;
import com.top_logic.layout.view.slot.control.SlotContentControl;

/**
 * UIElement that wraps {@link ReactSidebarControl}.
 *
 * <p>
 * Renders a sidebar of items: navigation items with content that is lazily created when the item is
 * selected, collapsible groups of further items, items executing a command, and sections that set
 * items off from the ones around them under a heading.
 * </p>
 */
@InApp
public class SidebarElement implements UIElement {

	/**
	 * Configuration for {@link SidebarElement}.
	 */
	@TagName("sidebar")
	@TypeIcon("css:bi bi-layout-sidebar")
	public interface Config extends UIElement.Config {

		@Override
		@ClassDefault(SidebarElement.class)
		Class<? extends UIElement> getImplementationClass();

		/** Configuration name for {@link #getItems()}. */
		String ITEMS = "items";

		/** Configuration name for {@link #getActiveItem()}. */
		String ACTIVE_ITEM = "active-item";

		/** Configuration name for {@link #getEmpty()}. */
		String EMPTY = "empty";

		/** Configuration name for {@link #getCollapsed()}. */
		String COLLAPSED = "collapsed";

		/** Configuration name for {@link #getDrawerOpenSlotName()}. */
		String DRAWER_OPEN_SLOT_NAME = "drawer-open-slot-name";

		/** Configuration name for {@link #getHeader()}. */
		String HEADER = "header";

		/** Configuration name for {@link #getHeaderCollapsed()}. */
		String HEADER_COLLAPSED = "header-collapsed";

		/** Configuration name for {@link #getFooter()}. */
		String FOOTER = "footer";

		/** Configuration name for {@link #getFooterCollapsed()}. */
		String FOOTER_COLLAPSED = "footer-collapsed";

		/**
		 * The sidebar items.
		 *
		 * @implNote Written directly as {@code <nav-item>}, {@code <group>}, {@code <section>} or
		 *           {@code <command-item>} children of the {@code <sidebar>} (the {@code <items>}
		 *           wrapper is optional). Keyed by
		 *           {@link SidebarItemConfig#getId()} so that a configuration fragment in another
		 *           module can add, reposition ({@code config:position}) or override individual items.
		 */
		@Name(ITEMS)
		@Key(SidebarItemConfig.ID)
		@DefaultContainer
		@TreeProperty
		List<SidebarItemConfig> getItems();

		/**
		 * The ID of the initially active item, or empty for the first navigation item.
		 *
		 * <p>
		 * The item is opened only for a user who sees it. An item whose {@code <access-control>}
		 * the user can never pass is not built, and an item whose {@code <visibility>} condition does
		 * not hold when the sidebar is built is not drawn (nor is one in a group or section that is
		 * not drawn). For such a user, the sidebar opens the first navigation item the user sees
		 * instead, in the order the items are listed, as it does without this setting. For a user who
		 * sees no navigation item at all, it opens none and shows its {@link #getEmpty() empty
		 * content}. An item that is open when its entry is left out later stays open.
		 * </p>
		 */
		@Name(ACTIVE_ITEM)
		String getActiveItem();

		/**
		 * What the sidebar shows beside its items while the user sees no navigation item, e.g. a hint
		 * whom to ask for access.
		 *
		 * <p>
		 * As soon as a navigation item is shown, the sidebar opens it in place of this content: the
		 * {@link #getActiveItem() initially active item} if the user sees it, otherwise the first
		 * navigation item the user sees. Left empty, the area beside the items stays empty while the
		 * user sees no navigation item.
		 * </p>
		 *
		 * @implNote Created when it is displayed, and disposed when an item is opened. Keyed by
		 *           {@link UIElement.Config#ID} so that a same-path overlay can address an element.
		 */
		@Key(UIElement.Config.ID)
		@Name(EMPTY)
		@TreeProperty
		@Options(fun = AllInAppImplementations.class)
		List<UIElement.Config> getEmpty();

		/**
		 * Whether the sidebar starts collapsed.
		 */
		@Name(COLLAPSED)
		@BooleanDefault(false)
		boolean getCollapsed();

		/**
		 * Name of the slot into which the sidebar contributes a hamburger button that opens the
		 * drawer while the app shell is compact.
		 *
		 * <p>
		 * If non-empty, the sidebar emits a {@code SlotContentControl} carrying a
		 * {@code DrawerToggleControl} addressed to {@code <slot name="<this-value>"/>}. By
		 * convention the placeholder is declared in the app bar's leading area (e.g.
		 * {@code <leading><slot name="appbar-leading"/></leading>}), so the button surfaces in
		 * the app bar, rendered only while the app shell is compact. Leave empty to suppress the
		 * contribution entirely — useful when the sidebar is used in a layout without an app bar or
		 * with a different entry point for the compact drawer.
		 * </p>
		 *
		 * <p>
		 * A name for which no slot is displayed leaves the compact drawer without an entry point and
		 * is reported like a {@code <slot-content>} that reaches no slot.
		 * </p>
		 */
		@Name(DRAWER_OPEN_SLOT_NAME)
		String getDrawerOpenSlotName();

		/**
		 * What the rail shows above its items: a product logo, the name of the application, a
		 * search field.
		 *
		 * <p>
		 * The content stands at the top of the rail, outside the list of items, and is shown for as
		 * long as the sidebar is on screen. Left empty, the rail begins with its first item.
		 * </p>
		 *
		 * @implNote Created eagerly with the sidebar and handed to {@link ReactSidebarControl} as
		 *           its header content.
		 *           Keyed by {@link UIElement.Config#ID} so that a same-path overlay can
		 *           address an element.
		 */
		@Key(UIElement.Config.ID)
		@Name(HEADER)
		@TreeProperty
		@Options(fun = AllInAppImplementations.class)
		List<UIElement.Config> getHeader();

		/**
		 * What the rail shows above its items while it is folded to a narrow strip.
		 *
		 * <p>
		 * A folded rail offers room for an icon, not for a name and a search field, so it shows this
		 * in place of the header. Left empty, the folded rail has no header.
		 * </p>
		 *
		 * @implNote Created eagerly with the sidebar and handed to {@link ReactSidebarControl} as
		 *           its collapsed header content.
		 *           Keyed by {@link UIElement.Config#ID} so that a same-path overlay can
		 *           address an element.
		 */
		@Key(UIElement.Config.ID)
		@Name(HEADER_COLLAPSED)
		@TreeProperty
		@Options(fun = AllInAppImplementations.class)
		List<UIElement.Config> getHeaderCollapsed();

		/**
		 * What the rail shows below its items: the account area, a version note, a help link.
		 *
		 * <p>
		 * The content stands at the bottom of the rail, outside the list of items, and is shown for
		 * as long as the sidebar is on screen. Left empty, the rail ends with its last item.
		 * </p>
		 *
		 * @implNote Created eagerly with the sidebar and handed to {@link ReactSidebarControl} as
		 *           its footer content.
		 *           Keyed by {@link UIElement.Config#ID} so that a same-path overlay can
		 *           address an element.
		 */
		@Key(UIElement.Config.ID)
		@Name(FOOTER)
		@TreeProperty
		@Options(fun = AllInAppImplementations.class)
		List<UIElement.Config> getFooter();

		/**
		 * What the rail shows below its items while it is folded to a narrow strip.
		 *
		 * <p>
		 * A folded rail offers room for an avatar, not for a name beside it, so it shows this in
		 * place of the footer. Left empty, the folded rail has no footer.
		 * </p>
		 *
		 * @implNote Created eagerly with the sidebar and handed to {@link ReactSidebarControl} as
		 *           its collapsed footer content.
		 *           Keyed by {@link UIElement.Config#ID} so that a same-path overlay can
		 *           address an element.
		 */
		@Key(UIElement.Config.ID)
		@Name(FOOTER_COLLAPSED)
		@TreeProperty
		@Options(fun = AllInAppImplementations.class)
		List<UIElement.Config> getFooterCollapsed();
	}

	/**
	 * Base interface for sidebar item elements.
	 */
	public interface SidebarItemElement {

		/**
		 * Creates a {@link SidebarItem} for use with {@link ReactSidebarControl}.
		 *
		 * @param context
		 *        The context the sidebar is built in.
		 * @param site
		 *        What the sidebar offers the item being built: the context of the item's content,
		 *        and the bindings to the control that will display it.
		 * @return The item, or {@code null} when the item offers nothing to display (e.g. a command
		 *         item without command). An item with an access check is always built; its entry is
		 *         withheld while the check hides it, see
		 *         {@link SidebarElement#withholdWhileHidden(SidebarItem, UnitAccess, ChannelCondition, ViewContext, ItemSite)}.
		 */
		SidebarItem createSidebarItem(ViewContext context, ItemSite site);

		/**
		 * The content this item holds, keyed by the {@link SidebarItemConfig#getId() id} of the
		 * item displaying it.
		 *
		 * <p>
		 * An item displaying no content of its own holds nothing; an item holding further items
		 * answers what those hold, so that every navigation item of a sidebar - nested in a group
		 * or not - is addressed at the sidebar itself.
		 * </p>
		 *
		 * @return The groups, in configuration order.
		 *
		 * @see UIElement#getChildGroups()
		 */
		default List<ChildGroup> getChildGroups() {
			return List.of();
		}
	}

	/**
	 * What the sidebar offers its items while they are being built.
	 *
	 * <p>
	 * An item is built before the control displaying it exists, so whatever the item has to say to
	 * that control - a badge to keep up to date, the executability of a command to follow - is
	 * registered as a binding and run as soon as the control is there. The content of an item is
	 * built later still, in the context the site derives for it.
	 * </p>
	 */
	public interface ItemSite {

		/**
		 * The context in which the content an item addresses under the given key is built.
		 *
		 * @param context
		 *        The context the sidebar is built in.
		 * @param key
		 *        The key the item addresses its content by, as its {@link ChildGroup} reports it.
		 * @return The context that content is built in.
		 */
		ViewContext contentContext(ViewContext context, String key);

		/**
		 * Registers a binding that is run once the sidebar control exists.
		 *
		 * @param binding
		 *        What connects an item to the control displaying it.
		 */
		void addBinding(Consumer<ReactSidebarControl> binding);

		/**
		 * The access checks of the groups and sections enclosing the items built at this site,
		 * outermost first.
		 *
		 * <p>
		 * The content of a navigation item is displayed only as far as each of them allows, see
		 * {@link #guardedBy(UnitAccess, ChannelCondition)}.
		 * </p>
		 */
		default List<UnitAccess> guards() {
			return Collections.emptyList();
		}

		/**
		 * The condition under which the groups and sections enclosing the items built at this site
		 * are all shown, {@code null} when none of them has a visibility condition.
		 *
		 * <p>
		 * An item built here is left out while this condition does not hold, and its access check
		 * is not consulted meanwhile.
		 * </p>
		 */
		default ChannelCondition visible() {
			return null;
		}

		/**
		 * The site for the items of a group or section with the given access check and visibility
		 * condition.
		 *
		 * @param access
		 *        The access check of the group or section, {@code null} for one without.
		 * @param visible
		 *        The condition under which the group or section is shown, together with the
		 *        conditions of the groups and sections enclosing it; {@code null} for none.
		 * @return A site adding the given check to the {@link #guards()} of this site and having
		 *         the given condition as {@link #visible()}.
		 */
		default ItemSite guardedBy(UnitAccess access, ChannelCondition visible) {
			if (access == null && visible == visible()) {
				return this;
			}
			ItemSite outer = this;
			List<UnitAccess> guards = new ArrayList<>(guards());
			if (access != null) {
				guards.add(access);
			}
			List<UnitAccess> allGuards = Collections.unmodifiableList(guards);
			return new ItemSite() {
				@Override
				public ViewContext contentContext(ViewContext itemContext, String itemKey) {
					return outer.contentContext(itemContext, itemKey);
				}

				@Override
				public void addBinding(Consumer<ReactSidebarControl> binding) {
					outer.addBinding(binding);
				}

				@Override
				public List<UnitAccess> guards() {
					return allGuards;
				}

				@Override
				public ChannelCondition visible() {
					return visible;
				}
			};
		}
	}

	/**
	 * Common configuration base for the entries of a {@link SidebarElement}.
	 *
	 * @implNote {@link #getId()} is the merge key of the items list: a configuration fragment in
	 *           another module positions ({@code config:position}) or overrides an item by
	 *           referencing this id. An entry without id is anonymous, appended in order and
	 *           addressed by no fragment.
	 */
	public interface SidebarItemConfig extends PolymorphicConfiguration<SidebarItemElement> {

		/** Configuration name for {@link #getId()}. */
		String ID = "id";

		/**
		 * The item identifier, unique in the whole view, see {@link UIElement.Config#getId()}.
		 */
		@Name(ID)
		@GlobalKey
		String getId();
	}

	/**
	 * A navigation item with content.
	 */
	@TagName("nav-item")
	@TypeIcon("css:bi bi-link-45deg")
	public interface NavItemConfig
			extends SidebarItemConfig, WithAccessControl, WithVisibility, WithFinalTitle, WithBadge, ContentPartConfig {

		@Override
		@ClassDefault(NavItemElement.class)
		Class<? extends SidebarItemElement> getImplementationClass();

		/** Configuration name for {@link #getLabel()}. */
		String LABEL = "label";

		/** Configuration name for {@link #getIcon()}. */
		String ICON = "icon";

		/** Configuration name for {@link #getChildren()}. */
		String CHILDREN = "children";

		/** Configuration name for {@link #getRoute()}. */
		String ROUTE = "route";

		/** Configuration name for {@link #getHidden()}. */
		String HIDDEN = "hidden";

		/**
		 * The display label.
		 */
		@Name(LABEL)
		ResKey getLabel();

		/**
		 * The CSS icon class (e.g. "bi bi-speedometer2").
		 */
		@Name(ICON)
		String getIcon();

		/**
		 * The route segment for this item.
		 *
		 * <p>
		 * By default (not set), the item's {@link #getId() ID} is used as the route
		 * segment. Set to {@code "none"} to explicitly opt out of routing. Set to a
		 * custom value to use a route segment different from the ID.
		 * Routes are always relative (no leading slash).
		 * </p>
		 */
		@Name(ROUTE)
		String getRoute();

		/**
		 * Whether the item is withheld from the sidebar.
		 *
		 * <p>
		 * A hidden item is not displayed, but stays reachable by its route: the page a URL leads to
		 * directly, which has no place of its own in the navigation.
		 * </p>
		 */
		@Name(HIDDEN)
		@BooleanDefault(false)
		boolean getHidden();

		/**
		 * The content elements shown when this item is selected.
		 *
		 * @implNote Keyed by {@link UIElement.Config#ID} so that a same-path overlay can address
		 *           an element.
		 */
		@Key(UIElement.Config.ID)
		@Name(CHILDREN)
		@DefaultContainer
		@TreeProperty
		@Options(fun = AllInAppImplementations.class)
		List<UIElement.Config> getChildren();
	}

	/**
	 * Implementation of a navigation sidebar item.
	 */
	public static class NavItemElement implements SidebarItemElement {

		private final String _id;

		private final ResKey _label;

		private final String _icon;

		private final String _route;

		private final WithBadge _badge;

		private final boolean _hidden;

		private final boolean _finalTitle;

		private final UnitAccess _access;

		private final UnitVisibility _visibility;

		private final List<UIElement> _children;

		/**
		 * Creates a {@link NavItemElement}.
		 */
		@CalledByReflection
		public NavItemElement(InstantiationContext context, NavItemConfig config) {
			_id = config.getId();
			_label = config.getLabel();
			_icon = config.getIcon();
			_route = config.getRoute();
			_badge = config;
			_hidden = config.getHidden();
			_finalTitle = config.getFinalTitle();
			_access = UnitAccess.create(context, config.getAccessControl());
			_visibility = UnitVisibility.create(context, config.getVisibility());
			_children = config.getChildren().stream()
				.map(context::getInstance)
				.collect(Collectors.toList());
		}

		@Override
		public List<ChildGroup> getChildGroups() {
			return List.of(ChildGroup.keyed(_id, _children));
		}

		@Override
		public SidebarItem createSidebarItem(ViewContext context, ItemSite site) {
			ViewContext itemContext = site.contentContext(context, _id);
			ChannelCondition visible = both(site.visible(), UnitVisibility.bind(_visibility, context));
			String label = Resources.getInstance().getString(_label);
			// The item lies within the scope enclosing the sidebar, so what a form of the item
			// holds unsaved is held unsaved there as well.
			DirtyChannel dirtyChannel = new DirtyChannel(context.getDirtyChannel());
			List<UnitAccess> guards = new ArrayList<>(site.guards());
			if (_access != null) {
				guards.add(_access);
			}
			NavigationItem item = new NavigationItem(_id, label, _icon,
				() -> ViewUnitControl.create(itemContext,
					ctx -> createContent(_children, ctx, _id, dirtyChannel, guards, visible)),
				dirtyChannel);
			String effectiveRoute = resolveRoute(_route, _id);
			if (effectiveRoute != null) {
				item.withRoute(effectiveRoute);
				item.withFinalTitle(_finalTitle);
			}
			item.withHidden(_hidden);
			withholdWhileHidden(item, _access, visible, context, site);
			BadgeBinding badge = BadgeBinding.create(context, _badge);
			if (badge != null) {
				item.setBadge(badge.current());
				site.addBinding(sidebar -> badge.bind(sidebar, display -> sidebar.updateBadge(_id, display)));
			}
			return item;
		}
	}

	/**
	 * Leaves the entry of the given item out of the sidebar while its visibility condition does not
	 * hold, while the current user can perform the operation of its access check on no object, or
	 * while its access check fails on its object, if the item is
	 * {@link com.top_logic.layout.view.security.DeniedUnitDisplay#HIDE hidden} then.
	 *
	 * <p>
	 * Used by navigation items, groups and sections alike. An open navigation item whose entry is
	 * left out stays open: its content shows the "no access" placeholder while it is denied, and
	 * nothing while its visibility condition does not hold or the user can perform its operation on
	 * no object.
	 * </p>
	 *
	 * @param item
	 *        The item built.
	 * @param access
	 *        The access check of the item, {@code null} for an item without one.
	 * @param visible
	 *        The condition under which the item and the groups and sections enclosing it are
	 *        shown, {@code null} for none.
	 * @param context
	 *        The context the sidebar is built in.
	 * @param site
	 *        The site the item is built at, binding the item to the sidebar control.
	 */
	public static void withholdWhileHidden(SidebarItem item, UnitAccess access, ChannelCondition visible,
			ViewContext context, ItemSite site) {
		UnitHiding hiding = AccessChecks.hiding(access, visible, context);
		if (hiding == null) {
			return;
		}
		item.setWithheld(hiding.isHidden());
		site.addBinding(
			sidebar -> hiding.bind(sidebar, hidden -> sidebar.setItemWithheld(item.getId(), hidden.booleanValue())));
	}

	/** Value for the {@code route} attribute that explicitly disables routing. */
	public static final String NO_ROUTE = "none";

	/**
	 * Resolves the effective route segment for a navigation element.
	 *
	 * <p>
	 * Convention: empty string (not set in XML) means use the element's ID as route.
	 * {@code "none"} means explicitly not routed. Any other value is used as-is
	 * (custom route different from ID). Leading slashes are stripped.
	 * </p>
	 *
	 * @param configuredRoute
	 *        The configured route value (empty string if not set).
	 * @param id
	 *        The element's ID (used as fallback).
	 * @return The effective route segment, or {@code null} if not routed.
	 */
	public static String resolveRoute(String configuredRoute, String id) {
		if (configuredRoute == null || configuredRoute.isEmpty()) {
			// Not set -> use ID as route.
			return id;
		}
		if (NO_ROUTE.equals(configuredRoute)) {
			// Explicitly opted out of routing.
			return null;
		}
		// Custom route, strip leading slash if present.
		return configuredRoute.startsWith("/") ? configuredRoute.substring(1) : configuredRoute;
	}

	/**
	 * Segment naming the {@link Config#getHeader() header} of the rail in the context its content is
	 * built in.
	 */
	private static final String HEADER_SEGMENT = "sidebar-header";

	/**
	 * Segment naming the {@link Config#getHeaderCollapsed() collapsed header} of the rail in the
	 * context its content is built in.
	 */
	private static final String HEADER_COLLAPSED_SEGMENT = "sidebar-header-collapsed";

	/**
	 * Segment naming the {@link Config#getFooter() footer} of the rail in the context its content is
	 * built in.
	 */
	private static final String FOOTER_SEGMENT = "sidebar-footer";

	/**
	 * Segment naming the {@link Config#getFooterCollapsed() collapsed footer} of the rail in the
	 * context its content is built in.
	 */
	private static final String FOOTER_COLLAPSED_SEGMENT = "sidebar-footer-collapsed";

	/**
	 * Segment naming the {@link Config#getEmpty() empty content} of the sidebar in the context it is
	 * built in.
	 */
	private static final String EMPTY_SEGMENT = "sidebar-empty";

	/**
	 * Segment naming the content of a navigation item in the context it is built in, followed by
	 * the {@link SidebarItemConfig#getId() id} of the item.
	 */
	private static final String ITEM_SEGMENT = "sidebar-item";

	private final List<SidebarItemElement> _items;

	private final String _activeItem;

	private final List<UIElement> _empty;

	private final boolean _collapsed;

	private final String _drawerOpenSlotName;

	private final String _cssClass;

	private final List<UIElement> _header;

	private final List<UIElement> _headerCollapsed;

	private final List<UIElement> _footer;

	private final List<UIElement> _footerCollapsed;

	/**
	 * Where the {@link Config#getDrawerOpenSlotName() drawer toggle} is declared, for the report of
	 * a toggle that reaches no slot.
	 */
	private final String _drawerToggleSource;

	/**
	 * Creates a new {@link SidebarElement} from configuration.
	 */
	@CalledByReflection
	public SidebarElement(InstantiationContext context, Config config) {
		_items = new ArrayList<>();
		for (SidebarItemConfig itemConfig : config.getItems()) {
			_items.add(context.getInstance(itemConfig));
		}
		_activeItem = config.getActiveItem();
		_empty = createElements(context, config.getEmpty());
		_collapsed = config.getCollapsed();
		_drawerOpenSlotName = config.getDrawerOpenSlotName();
		_drawerToggleSource = "'" + Config.DRAWER_OPEN_SLOT_NAME + "' of the sidebar at " + config.location();
		_cssClass = config.getCssClass();
		_header = createElements(context, config.getHeader());
		_headerCollapsed = createElements(context, config.getHeaderCollapsed());
		_footer = createElements(context, config.getFooter());
		_footerCollapsed = createElements(context, config.getFooterCollapsed());
	}

	private static List<UIElement> createElements(InstantiationContext context,
			List<UIElement.Config> configs) {
		List<UIElement> result = new ArrayList<>(configs.size());
		for (PolymorphicConfiguration<? extends UIElement> elementConfig : configs) {
			result.add(context.getInstance(elementConfig));
		}
		return result;
	}

	@Override
	public List<ChildGroup> getChildGroups() {
		List<ChildGroup> result = new ArrayList<>();
		// The chrome of the rail is shown for as long as the sidebar is, so it is addressed at the
		// sidebar without a key: whoever reaches a view written there reaches it by opening the
		// sidebar and nothing else.
		addChrome(result, _header);
		addChrome(result, _headerCollapsed);
		for (SidebarItemElement item : _items) {
			result.addAll(item.getChildGroups());
		}
		// Shown while no item is open, so there is no key that would open it.
		addChrome(result, _empty);
		addChrome(result, _footer);
		addChrome(result, _footerCollapsed);
		return result;
	}

	private static void addChrome(List<ChildGroup> result, List<UIElement> elements) {
		if (!elements.isEmpty()) {
			result.add(ChildGroup.elements(elements));
		}
	}

	/**
	 * Builds the items of a sidebar, dropping the ones that are not offered to the current user.
	 *
	 * <p>
	 * Used by the sidebar for its own items and by a group or section for the items it contains, so
	 * that an item behaves the same wherever it is written.
	 * </p>
	 *
	 * @param itemElements
	 *        The elements to build, in configuration order.
	 * @param context
	 *        The context the sidebar is built in.
	 * @param site
	 *        What the sidebar offers its items, passed on unchanged by a group or section.
	 * @return The items to display.
	 */
	public static List<SidebarItem> createItems(List<SidebarItemElement> itemElements, ViewContext context,
			ItemSite site) {
		List<SidebarItem> result = new ArrayList<>();
		for (SidebarItemElement itemElement : itemElements) {
			SidebarItem item = itemElement.createSidebarItem(context, site);
			if (item != null) {
				result.add(item);
			}
		}
		return result;
	}

	@Override
	public IReactControl createControl(ViewContext context) {
		String key = resolveKey(context, "sidebar");

		boolean collapsed = PersonalizingExpandable.loadCollapsed(key + ".collapsed", _collapsed);
		Map<String, Boolean> groupStates = loadGroupStates(key);

		RevealPath here = RevealPath.of(context);
		List<Consumer<ReactSidebarControl>> bindings = new ArrayList<>();
		ItemSite site = new ItemSite() {
			@Override
			public ViewContext contentContext(ViewContext itemContext, String itemKey) {
				// The content of an item is created only when the item is first selected, so the
				// item's context must already say where that content will sit. Each item is a
				// position of its own for slots, apart from the other items and the chrome of the rail.
				return itemContext.withScope(RevealPath.class, here.append(SidebarElement.this, itemKey))
					.withChildSlotPath(itemKey);
			}

			@Override
			public void addBinding(Consumer<ReactSidebarControl> binding) {
				bindings.add(binding);
			}
		};
		List<SidebarItem> sidebarItems = createItems(_items, context, site);

		String activeItem = _activeItem != null && !_activeItem.isEmpty() ? _activeItem : null;
		ReactSidebarControl sidebar = new ReactSidebarControl(context,
			sidebarItems, activeItem,
			collapsed, groupStates,
			c -> PersonalizingExpandable.saveCollapsed(key + ".collapsed", c, _collapsed),
			(gid, exp) -> saveGroupState(key, gid, exp),
			createChrome(_header, context, HEADER_SEGMENT),
			createChrome(_headerCollapsed, context, HEADER_COLLAPSED_SEGMENT),
			createChrome(_footer, context, FOOTER_SEGMENT),
			createChrome(_footerCollapsed, context, FOOTER_COLLAPSED_SEGMENT));

		if (!_empty.isEmpty()) {
			DirtyChannel emptyDirtyChannel = new DirtyChannel(context.getDirtyChannel());
			ViewContext emptyContext = context.withChildSlotPath(EMPTY_SEGMENT);
			sidebar.setEmptyContent(
				() -> ViewUnitControl.create(emptyContext, ctx -> createEmptyContent(ctx, emptyDirtyChannel)),
				emptyDirtyChannel);
		}

		for (Consumer<ReactSidebarControl> binding : bindings) {
			binding.accept(sidebar);
		}

		// If a slot name is configured, contribute a hamburger button that toggles the drawer while
		// the app shell is compact. The placeholder must be declared elsewhere in the view tree
		// (typically the app bar's leading area). Empty/missing -> no contribution, no drawer entry
		// point while the app shell is compact.
		if (_drawerOpenSlotName != null && !_drawerOpenSlotName.isEmpty()) {
			DrawerToggleControl toggleButton = new DrawerToggleControl(context, sidebar);
			SlotContentControl drawerToggleSlot = new SlotContentControl(context, _drawerOpenSlotName,
				context.getSlotPath(), context.getSlotRegistry(), List.of(toggleButton), false,
				_drawerToggleSource);
			sidebar.setDrawerToggleContribution(drawerToggleSlot);
		}

		sidebar.setCssClass(_cssClass);

		RevealRegistry registry = context.getRevealRegistry();
		if (registry != null) {
			sidebar.addCleanupAction(registry.registerContainer(this, here, sidebar));
		}

		return sidebar;
	}

	private static String resolveKey(ViewContext context, String defaultSegment) {
		return context.getPersonalizationKey() + "." + defaultSegment;
	}

	@SuppressWarnings("unchecked")
	private static Map<String, Boolean> loadGroupStates(String key) {
		PersonalConfiguration pc = PersonalConfiguration.getPersonalConfiguration();
		if (pc == null) {
			return null;
		}
		Object value = pc.getJSONValue(key + ".groups");
		if (value instanceof Map) {
			Map<String, Object> raw = (Map<String, Object>) value;
			Map<String, Boolean> result = new HashMap<>();
			for (Map.Entry<String, Object> entry : raw.entrySet()) {
				if (entry.getValue() instanceof Boolean) {
					result.put(entry.getKey(), (Boolean) entry.getValue());
				}
			}
			return result;
		}
		return null;
	}

	private static void saveGroupState(String key, String groupId, boolean expanded) {
		PersonalConfiguration pc = PersonalConfiguration.getPersonalConfiguration();
		if (pc == null) {
			return;
		}
		Map<String, Boolean> states = loadGroupStates(key);
		if (states == null) {
			states = new HashMap<>();
		}
		states.put(groupId, Boolean.valueOf(expanded));
		if (states.isEmpty()) {
			pc.setJSONValue(key + ".groups", null);
		} else {
			pc.setJSONValue(key + ".groups", states);
		}
	}

	/**
	 * Builds one of the contents standing outside the item list, or {@code null} for a rail that is
	 * written without it.
	 *
	 * @param elements
	 *        The elements written for this part of the rail.
	 * @param context
	 *        The context the sidebar is built in.
	 * @param segment
	 *        Names this part of the rail in the context its content is built in, both in the
	 *        personalization key and in the slot path.
	 * @return The control displaying that content, or {@code null} for nothing to display.
	 */
	private static ReactControl createChrome(List<UIElement> elements, ViewContext context, String segment) {
		if (elements.isEmpty()) {
			return null;
		}
		return ContentControls.toControl(elements, context.childContext(segment).withChildSlotPath(segment));
	}

	/**
	 * Creates what is shown while no navigation item is open, laid out like the
	 * {@link #createContent(List, ViewContext, String, DirtyChannel, List, ChannelCondition) content
	 * of an item}.
	 */
	private ReactControl createEmptyContent(ViewContext context, DirtyChannel dirtyChannel) {
		ViewContext emptyContext = context.childContext(EMPTY_SEGMENT);
		emptyContext.setDirtyChannel(dirtyChannel);
		return MaximizeArea.create(emptyContext, areaContext -> ContentControls.toControl(_empty, areaContext));
	}

	/**
	 * Creates the content of a navigation item.
	 *
	 * <p>
	 * The {@link ViewContext#getPersonalizationKey() personalization key} of the content names the
	 * item, so that stateful elements in the contents of two items keep apart personalizations.
	 * </p>
	 *
	 * <p>
	 * The content is the {@link MaximizeArea area} a maximizable panel inside covers when it is
	 * maximized, so that the sidebar stays in view.
	 * </p>
	 *
	 * @param itemId
	 *        The {@link SidebarItemConfig#getId() id} of the item.
	 * @param guards
	 *        The access checks of the enclosing groups and sections and of the item itself,
	 *        outermost first. The content is displayed as far as each of them allows, and sees the
	 *        object of the innermost one as its {@link com.top_logic.layout.view.security.SecuredObject}.
	 * @param visible
	 *        The condition under which the item and the groups and sections enclosing it are
	 *        shown, {@code null} for none. While it does not hold, the checks are not consulted.
	 */
	private static ReactControl createContent(List<UIElement> elements, ViewContext context, String itemId,
			DirtyChannel dirtyChannel, List<UnitAccess> guards, ChannelCondition visible) {
		ViewContext itemContext = context.childContext(ITEM_SEGMENT).childContext(itemId);
		itemContext.setDirtyChannel(dirtyChannel);

		return guarded(elements, itemId, itemContext, guards, visible, 0);
	}

	private static ReactControl guarded(List<UIElement> elements, String itemId, ViewContext context,
			List<UnitAccess> guards, ChannelCondition visible, int index) {
		if (index == guards.size()) {
			return MaximizeArea.create(context,
				areaContext -> ContentControls.toControl(elements, areaContext, itemId));
		}
		UnitAccess access = guards.get(index);
		return AccessChecks.guard(access, visible, AccessChecks.contentContext(access, context),
			inner -> guarded(elements, itemId, inner, guards, visible, index + 1));
	}

	/**
	 * The condition holding where both given conditions hold.
	 *
	 * @param outer
	 *        The condition of the groups and sections enclosing a unit, {@code null} for none.
	 * @param own
	 *        The condition of the unit itself, {@code null} for none.
	 * @return {@code null} when neither is given.
	 */
	static ChannelCondition both(ChannelCondition outer, ChannelCondition own) {
		if (outer == null) {
			return own;
		}
		return own == null ? outer : outer.and(own);
	}
}
