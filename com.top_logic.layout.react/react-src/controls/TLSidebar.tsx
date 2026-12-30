import {
  React, useTLState, useTLCommand, runCommandOnce, TLChild, useI18N, useStandaloneKeyboardScope,
  FillBarrier, rootClassName, tooltipProps, ThemeIcon, usePart,
  useDisplayClass, useFocusTrap, pressClosedSurface, ICON_EXPAND, StateBadge, labelWithBadge,
  contentFocusTarget, useEntryFocus,
} from 'tl-react-bridge';
import type { ChildDescriptor, TLCellProps } from 'tl-react-bridge';
import { Menu, MenuItem, MenuHeader, MenuSeparator, menuItemClassName } from 'tl-react-bridge';

import { childrenOf, drawnItems, findCommandItem, flyoutEntries, groupExpansion, hasDividerBefore } from './sidebarItems';
import type {
  NavItem, CommandItemInfo, GroupItemInfo, SectionItemInfo, SidebarItemData,
} from './sidebarItems';

const { useCallback, useMemo, useState, useEffect, useRef } = React;

const I18N_KEYS = {
  'js.sidebar.ariaLabel': 'Sidebar navigation',
  'js.sidebar.expand': 'Expand sidebar',
  'js.sidebar.collapse': 'Collapse sidebar',
};

/* ---------- Keyboard helpers ---------- */

interface FocusableEntry {
  id: string;
  type: 'nav' | 'command' | 'group';
  groupId?: string;
}

function collectFocusable(
  items: SidebarItemData[],
  collapsed: boolean,
  groupStates: Map<string, boolean>,
  parentGroupId?: string
): FocusableEntry[] {
  const result: FocusableEntry[] = [];
  for (const item of items) {
    if (item.type === 'nav') {
      if ((item as NavItem).hidden) continue;
      result.push({ id: item.id, type: 'nav', groupId: parentGroupId });
    } else if (item.type === 'command') {
      const command = item as CommandItemInfo;
      // An item that is not offered, or offered out of reach, is nothing the roving tabindex
      // may come to rest on.
      if (command.hidden || command.disabled) continue;
      result.push({ id: item.id, type: 'command', groupId: parentGroupId });
    } else if (item.type === 'group') {
      result.push({ id: item.id, type: 'group' });
      const expanded = groupStates.get(item.id) ?? item.expanded;
      if (expanded && !collapsed) {
        result.push(...collectFocusable(item.children, collapsed, groupStates, item.id));
      }
    } else if (item.type === 'section') {
      // The items of a section stand at its own level, within the group around it if any.
      result.push(...collectFocusable(item.children, collapsed, groupStates, parentGroupId));
    }
  }
  return result;
}

/* ---------- Sub-components ---------- */

const SidebarIcon: React.FC<{ icon?: string }> = ({ icon }) => {
  if (!icon) return null;
  return <ThemeIcon encoded={icon} className="tl-menu__icon tl-icon-sm" />;
};

/** Whether the page the user is on lies in the given group or section, at any depth. */
function containsCurrent(item: SidebarItemData, activeItemId: string | null): boolean {
  return childrenOf(item).some(child => (child.type === 'nav' && child.id === activeItemId)
    || containsCurrent(child, activeItemId));
}

/**
 * What an entry of the rail shows inside its button: the icon and, in the open rail, the label. The
 * badge of the entry stands after the label, or over the corner of the icon in the folded rail; the
 * element around the part places it (view-layer/parts.md). In the folded rail the button is named by
 * {@link labelWithBadge}.
 */
const SidebarEntryContent: React.FC<{ item: NavItem | CommandItemInfo; collapsed: boolean }> = ({ item, collapsed }) => {
  const badge = item.badge;
  return (
    <>
      {collapsed && badge ? (
        <span className="tl-icon-badge">
          <SidebarIcon icon={item.icon} />
          <span className="tl-icon-badge__count">
            <StateBadge badge={badge} alone={true} />
          </span>
        </span>
      ) : (
        <SidebarIcon icon={item.icon} />
      )}
      {!collapsed && <span className="tl-menu__label">{item.label}</span>}
      {/* The space separates label and count in the accessible name; the flex layout does not draw it. */}
      {!collapsed && badge && <>{' '}<StateBadge badge={badge} alone={false} /></>}
    </>
  );
};

const SidebarNavItem: React.FC<{
  item: NavItem;
  active: boolean;
  collapsed: boolean;
  onSelect: (id: string) => void;
  tabIndex: number;
  itemRef: (el: HTMLElement | null) => void;
  onFocus: (id: string) => void;
}> = ({ item, active, collapsed, onSelect, tabIndex, itemRef, onFocus }) => (
  <button
    type="button"
    className={menuItemClassName(active, 'tl-sidebar__item')}
    aria-current={active ? 'page' : undefined}
    onClick={() => onSelect(item.id)}
    aria-label={collapsed ? labelWithBadge(item.label, item.badge) : undefined}
    {...tooltipProps(collapsed ? item.label : undefined)}
    tabIndex={tabIndex}
    ref={itemRef}
    onFocus={() => onFocus(item.id)}
  >
    <SidebarEntryContent item={item} collapsed={collapsed} />
  </button>
);

const SidebarCommandItem: React.FC<{
  item: CommandItemInfo;
  collapsed: boolean;
  onExecute: (id: string) => void;
  tabIndex: number;
  itemRef: (el: HTMLElement | null) => void;
  onFocus: (id: string) => void;
}> = ({ item, collapsed, onExecute, tabIndex, itemRef, onFocus }) => (
  <button
    type="button"
    className={menuItemClassName(false, 'tl-sidebar__item')}
    onClick={() => onExecute(item.id)}
    disabled={item.disabled}
    aria-label={collapsed ? labelWithBadge(item.label, item.badge) : undefined}
    {...tooltipProps(item.tooltip ?? (collapsed ? item.label : undefined))}
    tabIndex={tabIndex}
    ref={itemRef}
    onFocus={() => onFocus(item.id)}
  >
    <SidebarEntryContent item={item} collapsed={collapsed} />
  </button>
);

/** The heading of a labelled section in the rail. */
const SidebarSectionHeading: React.FC<{
  item: SectionItemInfo;
  collapsed: boolean;
}> = ({ item, collapsed }) => {
  if (collapsed && !item.icon) return null;
  return (
    <div className="tl-menu__header tl-type-label" role="presentation" {...tooltipProps(collapsed ? item.label : undefined)}>
      <SidebarIcon icon={item.icon} />
      {!collapsed && item.label}
    </div>
  );
};

/* ---------- Group flyout (collapsed mode) ---------- */

/** The entries of a group in its flyout: the menu at the group's button, right of the collapsed rail. */
const SidebarGroupFlyout: React.FC<{
  item: GroupItemInfo;
  activeItemId: string | null;
  anchor: HTMLElement | null;
  onSelect: (id: string) => void;
  onExecute: (id: string) => void;
  onClose: () => void;
}> = ({ item, activeItemId, anchor, onSelect, onExecute, onClose }) => {
  const entries = (children: SidebarItemData[]): React.ReactNode[] => children.map((child, index) => (
    <React.Fragment key={child.id}>
      {hasDividerBefore(children, index) && <MenuSeparator />}
      {entry(child)}
    </React.Fragment>
  ));
  const entry = (child: SidebarItemData): React.ReactNode => {
    if (child.type === 'nav') {
      const nav = child as NavItem;
      if (nav.hidden) return null;
      return (
        <MenuItem icon={nav.icon} label={nav.label ?? ''}
          current={nav.id === activeItemId ? 'page' : false}
          trailing={nav.badge ? <StateBadge badge={nav.badge} alone={false} /> : undefined}
          onSelect={() => { onSelect(nav.id); onClose(); }} />
      );
    }
    if (child.type === 'command') {
      const command = child as CommandItemInfo;
      if (command.hidden) return null;
      return (
        <MenuItem icon={command.icon} label={command.label ?? ''}
          disabled={command.disabled} tooltip={command.tooltip}
          trailing={command.badge ? <StateBadge badge={command.badge} alone={false} /> : undefined}
          onSelect={() => { onExecute(command.id); onClose(); }} />
      );
    }
    if (child.type === 'section') {
      return (
        <>
          {child.label && <MenuHeader label={child.label} />}
          {entries(child.children)}
        </>
      );
    }
    return null;
  };
  return (
    <Menu open anchor={anchor} placement="right-start" onClose={onClose}>
      <MenuHeader label={item.label ?? ''} />
      {entries(flyoutEntries(item.children))}
    </Menu>
  );
};

/* ---------- Group ---------- */

const SidebarGroup: React.FC<{
  item: GroupItemInfo;
  expanded: boolean;
  activeItemId: string | null;
  collapsed: boolean;
  onSelect: (id: string) => void;
  onExecute: (id: string) => void;
  onToggleGroup: (id: string) => void;
  tabIndex: number;
  itemRef: (el: HTMLElement | null) => void;
  onFocus: (id: string) => void;
  focusedId: string;
  setItemRef: (id: string) => (el: HTMLElement | null) => void;
  onItemFocus: (id: string) => void;
  flyoutGroupId: string | null;
  onOpenFlyout: (id: string) => void;
  onCloseFlyout: () => void;
}> = ({ item, expanded, activeItemId, collapsed, onSelect, onExecute, onToggleGroup,
       tabIndex, itemRef, onFocus, focusedId, setItemRef, onItemFocus,
       flyoutGroupId, onOpenFlyout, onCloseFlyout }) => {

  const headerBtnRef = useRef<HTMLButtonElement>(null);

  const handleClick = useCallback(() => {
    if (collapsed) {
      if (flyoutGroupId === item.id) {
        onCloseFlyout();
      } else if (!pressClosedSurface()) {
        // The press of this click may just have closed the flyout from outside; it must not reopen it.
        onOpenFlyout(item.id);
      }
    } else {
      onToggleGroup(item.id);
    }
  }, [collapsed, flyoutGroupId, item.id, onToggleGroup, onOpenFlyout, onCloseFlyout]);

  // Combine refs: one for roving tabindex, one for anchor positioning.
  const combinedRef = useCallback((el: HTMLElement | null) => {
    (headerBtnRef as React.MutableRefObject<HTMLButtonElement | null>).current = el as HTMLButtonElement | null;
    itemRef(el);
  }, [itemRef]);

  const showFlyout = collapsed && flyoutGroupId === item.id;
  // Where the page the user is on hides in a closed group, the group's head shows it.
  const marked = containsCurrent(item, activeItemId) && (collapsed || !expanded);

  return (
    <div className="tl-sidebar__group">
      <button
        type="button"
        className={menuItemClassName(false, 'tl-sidebar__item')}
        data-tl-state={marked ? 'contains-current' : undefined}
        onClick={handleClick}
        aria-label={collapsed ? item.label : undefined}
        aria-haspopup={collapsed ? 'menu' : undefined}
        {...tooltipProps(collapsed ? item.label : undefined)}
        aria-expanded={collapsed ? showFlyout : expanded}
        tabIndex={tabIndex}
        ref={combinedRef}
        onFocus={() => onFocus(item.id)}
      >
        <SidebarIcon icon={item.icon} />
        {!collapsed && <span className="tl-menu__label">{item.label}</span>}
        {!collapsed && <ThemeIcon encoded={ICON_EXPAND} className="tl-sidebar__chevron tl-icon-sm" />}
      </button>
      {showFlyout && (
        <SidebarGroupFlyout item={item} activeItemId={activeItemId} anchor={headerBtnRef.current}
          onSelect={onSelect} onExecute={onExecute} onClose={onCloseFlyout} />
      )}
      {expanded && !collapsed && (
        <div className="tl-sidebar__children">
          <SidebarItemList
            items={item.children}
            activeItemId={activeItemId}
            collapsed={collapsed}
            onSelect={onSelect}
            onExecute={onExecute}
            onToggleGroup={onToggleGroup}
            focusedId={focusedId}
            setItemRef={setItemRef}
            onItemFocus={onItemFocus}
            groupStates={null as any}
            flyoutGroupId={flyoutGroupId}
            onOpenFlyout={onOpenFlyout}
            onCloseFlyout={onCloseFlyout}
          />
        </div>
      )}
    </div>
  );
};

/** What the entries of the rail are drawn with, wherever they stand. */
interface SidebarEntryContext {
  activeItemId: string | null;
  collapsed: boolean;
  onSelect: (id: string) => void;
  onExecute: (id: string) => void;
  onToggleGroup: (id: string) => void;
  focusedId: string;
  setItemRef: (id: string) => (el: HTMLElement | null) => void;
  onItemFocus: (id: string) => void;
  groupStates: Map<string, boolean>;
  flyoutGroupId: string | null;
  onOpenFlyout: (id: string) => void;
  onCloseFlyout: () => void;
}

/** The drawn entries of one list - the rail, a group's children, a section's items - with the dividers between them. */
const SidebarItemList: React.FC<SidebarEntryContext & { items: SidebarItemData[] }> = ({ items, ...context }) => (
  <>
    {items.map((item, index) => (
      <React.Fragment key={item.id}>
        {hasDividerBefore(items, index) && <MenuSeparator />}
        <SidebarItemRenderer item={item} {...context} />
      </React.Fragment>
    ))}
  </>
);

const SidebarItemRenderer: React.FC<SidebarEntryContext & { item: SidebarItemData }> = ({ item, ...context }) => {
  const { activeItemId, collapsed, onSelect, onExecute, onToggleGroup,
    focusedId, setItemRef, onItemFocus, groupStates,
    flyoutGroupId, onOpenFlyout, onCloseFlyout } = context;
  switch (item.type) {
    case 'nav':
      if ((item as NavItem).hidden) return null;
      return <SidebarNavItem item={item} active={item.id === activeItemId}
        collapsed={collapsed} onSelect={onSelect}
        tabIndex={focusedId === item.id ? 0 : -1}
        itemRef={setItemRef(item.id)} onFocus={onItemFocus} />;
    case 'command':
      if ((item as CommandItemInfo).hidden) return null;
      return <SidebarCommandItem item={item} collapsed={collapsed} onExecute={onExecute}
        tabIndex={focusedId === item.id ? 0 : -1}
        itemRef={setItemRef(item.id)} onFocus={onItemFocus} />;
    case 'section':
      return (
        <>
          {item.label && <SidebarSectionHeading item={item} collapsed={collapsed} />}
          <SidebarItemList items={item.children} {...context} />
        </>
      );
    case 'group': {
      const expanded = groupStates ? (groupStates.get(item.id) ?? item.expanded) : item.expanded;
      return <SidebarGroup item={item} expanded={expanded} activeItemId={activeItemId} collapsed={collapsed}
        onSelect={onSelect} onExecute={onExecute} onToggleGroup={onToggleGroup}
        tabIndex={focusedId === item.id ? 0 : -1}
        itemRef={setItemRef(item.id)} onFocus={onItemFocus}
        focusedId={focusedId} setItemRef={setItemRef} onItemFocus={onItemFocus}
        flyoutGroupId={flyoutGroupId} onOpenFlyout={onOpenFlyout} onCloseFlyout={onCloseFlyout} />;
    }
    default:
      return null;
  }
};

/* ---------- Main component ---------- */

const TLSidebar: React.FC<TLCellProps> = ({ controlId }) => {
  const state = useTLState();
  const sendCommand = useTLCommand();
  const i18n = useI18N(I18N_KEYS);
  const DisclosureToggle = usePart('DisclosureToggle');
  const compact = useDisplayClass() === 'compact';

  const items = useMemo(() => drawnItems((state.items as SidebarItemData[]) ?? []), [state.items]);
  // Null while no entry is open: the user sees none, and activeContent is what the sidebar shows instead.
  const activeItemId = (state.activeItemId as string | null) ?? null;
  const persistedCollapsed = state.collapsed as boolean;
  const drawerOpen = state.drawerOpen as boolean;

  // Compact, the navigation is a drawer showing labels whatever the rail preference; the preference stays for the
  // wide screen.
  const collapsed = compact ? false : persistedCollapsed;
  const drawerVisible = compact && drawerOpen;
  const drawerRef = useRef<HTMLElement | null>(null);

  // The drawer is modal: focus moves in and is kept there; closing - Escape, the scrim, choosing an entry - gives it
  // back to the hamburger it came from.
  useFocusTrap(drawerVisible, drawerRef, 'first');

  // The expansion of the groups: a click applies at once, and a change the server sends - it expands the groups around
  // the entry it selects - is taken over. Only a change: items sent for another reason, e.g. a badge, while a click is
  // on its way to the server do not undo that click.
  const receivedStates = useMemo(() => groupExpansion(items), [items]);
  const [knownStates, setKnownStates] = useState(receivedStates);
  const [groupStates, setGroupStates] = useState(receivedStates);
  if (receivedStates !== knownStates) {
    const changed = [...receivedStates].filter(([id, expanded]) => knownStates.get(id) !== expanded);
    setKnownStates(receivedStates);
    if (changed.length > 0) {
      setGroupStates(prev => new Map([...prev, ...changed]));
    }
  }

  const handleToggleGroup = useCallback((itemId: string) => {
    setGroupStates(prev => {
      const next = new Map(prev);
      const current = next.get(itemId) ?? false;
      next.set(itemId, !current);
      sendCommand('toggleGroup', { itemId, expanded: !current });
      return next;
    });
  }, [sendCommand]);

  const handleSelect = useCallback((itemId: string) => {
    // The active entry in the open drawer is sent as well: the server then closes the drawer. In the rail of a wide
    // window that select would have no effect.
    if (itemId !== activeItemId || drawerVisible) {
      sendCommand('selectItem', { itemId });
    }
  }, [sendCommand, activeItemId, drawerVisible]);

  const handleExecute = useCallback((itemId: string) => {
    const item = findCommandItem(items, itemId);
    runCommandOnce(item?.commandId, () => sendCommand('executeCommand', { itemId }, { fileChooser: item?.fileChooser }));
  }, [sendCommand, items]);

  const handleToggleCollapse = useCallback(() => {
    sendCommand('toggleCollapse', {});
  }, [sendCommand]);

  const handleToggleDrawer = useCallback(() => {
    sendCommand('toggleDrawer', {});
  }, [sendCommand]);

  useStandaloneKeyboardScope(drawerVisible, { ESCAPE: handleToggleDrawer });

  // Wide again with the drawer open: there is no drawer to show, and the next narrowing must not find it open
  // without anyone asking. The server keeps drawerOpen until told.
  useEffect(() => {
    if (!compact && drawerOpen) {
      handleToggleDrawer();
    }
  }, [compact, drawerOpen, handleToggleDrawer]);

  // Flyout state (collapsed-mode group popover).
  const [flyoutGroupId, setFlyoutGroupId] = useState<string | null>(null);

  const handleOpenFlyout = useCallback((id: string) => {
    setFlyoutGroupId(id);
  }, []);

  const handleCloseFlyout = useCallback(() => {
    setFlyoutGroupId(null);
  }, []);

  // Close flyout when sidebar expands.
  useEffect(() => {
    if (!collapsed) {
      setFlyoutGroupId(null);
    }
  }, [collapsed]);

  // Roving tabindex state.
  const [focusedId, setFocusedId] = useState<string>(() => {
    const focusable = collectFocusable(items, collapsed, groupStates);
    return focusable.length > 0 ? focusable[0].id : '';
  });
  const itemRefs = useRef<Map<string, HTMLElement>>(new Map());

  const setItemRef = useCallback((id: string) => (el: HTMLElement | null) => {
    if (el) {
      itemRefs.current.set(id, el);
    } else {
      itemRefs.current.delete(id);
    }
  }, []);

  const onItemFocus = useCallback((id: string) => {
    setFocusedId(id);
  }, []);

  // Move DOM focus when the keyboard navigation moves the roving tabindex - and only then: the
  // initial entry of the roving tabindex is where Tab enters the rail, not a request for the focus,
  // so mounting the sidebar leaves the focus where it is.
  const focusTrigger = useRef(0);
  const focusRequested = useRef(false);
  const moveFocus = useCallback((id: string) => {
    setFocusedId(id);
    focusRequested.current = true;
    focusTrigger.current++;
  }, []);

  useEffect(() => {
    if (!focusRequested.current) return;
    focusRequested.current = false;
    const el = itemRefs.current.get(focusedId);
    if (el && document.activeElement !== el) {
      el.focus();
    }
  }, [focusedId, focusTrigger.current]);

  // An entry that disappears with the focus - the page it opened as well - hands it to the entry of the page shown now,
  // else to another one. Never to a command, which the next Enter would run; then the page has the focus,
  // at the place its display names.
  const rootRef = useRef<HTMLDivElement>(null);
  const contentRef = useRef<HTMLDivElement>(null);
  const focusableEntries = collectFocusable(items, collapsed, groupStates);
  const entryFocus = useEntryFocus(controlId, rootRef, focusableEntries.map(entry => entry.id), () => {
    const element = (id: string | null | undefined) => (id ? itemRefs.current.get(id) : undefined);
    return element(activeItemId) ?? element(focusableEntries.find(entry => entry.type !== 'command')?.id)
      ?? contentFocusTarget(contentRef.current);
  });

  // Keyboard handler on the items container.
  const handleKeyDown = useCallback((e: React.KeyboardEvent) => {
    // Keys from the flyout bubble up the React tree from its portal; the menu handles them, the rail does not.
    if (!(e.currentTarget as HTMLElement).contains(e.target as Node)) return;

    const focusable = collectFocusable(items, collapsed, groupStates);
    if (focusable.length === 0) return;

    const idx = focusable.findIndex(f => f.id === focusedId);
    if (idx < 0) {
      // The item the roving tabindex rested on was withdrawn while the sidebar stood - a command
      // that reported itself unexecutable, say. Keyboard navigation resumes at the top instead of
      // stalling on an item that is no longer there.
      if (e.key === 'ArrowDown' || e.key === 'ArrowUp' || e.key === 'Home' || e.key === 'End') {
        e.preventDefault();
        moveFocus(focusable[0].id);
      }
      return;
    }

    const current = focusable[idx];

    switch (e.key) {
      case 'ArrowDown': {
        e.preventDefault();
        const next = (idx + 1) % focusable.length;
        moveFocus(focusable[next].id);
        break;
      }
      case 'ArrowUp': {
        e.preventDefault();
        const prev = (idx - 1 + focusable.length) % focusable.length;
        moveFocus(focusable[prev].id);
        break;
      }
      case 'Home': {
        e.preventDefault();
        moveFocus(focusable[0].id);
        break;
      }
      case 'End': {
        e.preventDefault();
        moveFocus(focusable[focusable.length - 1].id);
        break;
      }
      case 'Enter':
      case ' ': {
        e.preventDefault();
        if (current.type === 'nav') {
          handleSelect(current.id);
        } else if (current.type === 'command') {
          handleExecute(current.id);
        } else if (current.type === 'group') {
          if (collapsed) {
            // Toggle flyout in collapsed mode.
            if (flyoutGroupId === current.id) {
              handleCloseFlyout();
            } else {
              handleOpenFlyout(current.id);
            }
          } else {
            handleToggleGroup(current.id);
          }
        }
        break;
      }
      case 'ArrowRight': {
        if (current.type === 'group') {
          if (collapsed) {
            e.preventDefault();
            handleOpenFlyout(current.id);
          } else if (!(groupStates.get(current.id) ?? false)) {
            e.preventDefault();
            handleToggleGroup(current.id);
          }
        }
        break;
      }
      case 'ArrowLeft': {
        if (current.type === 'group' && !collapsed) {
          const expanded = groupStates.get(current.id) ?? false;
          if (expanded) {
            e.preventDefault();
            handleToggleGroup(current.id);
          }
        }
        break;
      }
    }
  }, [items, collapsed, groupStates, focusedId, flyoutGroupId, moveFocus,
      handleSelect, handleExecute, handleToggleGroup, handleOpenFlyout, handleCloseFlyout]);

  const collapseLabel = collapsed ? i18n['js.sidebar.expand'] : i18n['js.sidebar.collapse'];
  const navId = `${controlId}-nav`;

  const nav = (
    <nav id={navId} className="tl-sidebar__nav" aria-label={i18n['js.sidebar.ariaLabel']}>
      {collapsed ? (
        !!state.headerCollapsedContent && (
          <div className="tl-sidebar__header">
            <TLChild control={state.headerCollapsedContent} />
          </div>
        )
      ) : (
        !!state.headerContent && (
          <div className="tl-sidebar__header">
            <TLChild control={state.headerContent} />
          </div>
        )
      )}

      <div className="tl-sidebar__items" onKeyDown={handleKeyDown}>
        <SidebarItemList
          items={items}
          activeItemId={activeItemId}
          collapsed={collapsed}
          onSelect={handleSelect}
          onExecute={handleExecute}
          onToggleGroup={handleToggleGroup}
          focusedId={focusedId}
          setItemRef={setItemRef}
          onItemFocus={onItemFocus}
          groupStates={groupStates}
          flyoutGroupId={flyoutGroupId}
          onOpenFlyout={handleOpenFlyout}
          onCloseFlyout={handleCloseFlyout}
        />
      </div>

      {collapsed ? (
        !!state.footerCollapsedContent && (
          <div className="tl-sidebar__footer">
            <TLChild control={state.footerCollapsedContent} />
          </div>
        )
      ) : (
        !!state.footerContent && (
          <div className="tl-sidebar__footer">
            <TLChild control={state.footerContent} />
          </div>
        )
      )}

      {/* Collapsing is a preference of the wide screen; a drawer has nothing to collapse. */}
      {!compact && (
        <div className="tl-sidebar__collapse">
          <DisclosureToggle expanded={!collapsed} opens="end" label={collapseLabel} onClick={handleToggleCollapse}
            aria-controls={navId} />
        </div>
      )}
    </nav>
  );

  return (
    <div id={controlId} ref={rootRef} {...entryFocus} className={rootClassName(state, 'tl-sidebar')}
      data-tl-state={collapsed ? 'collapsed' : undefined}>
      {!!state.drawerToggleContribution && (
        <TLChild control={state.drawerToggleContribution} />
      )}
      {!compact && nav}
      {drawerVisible && (
        // The modal drawer of the design system (wave 4a): the scrim closes it, the drawer holds the navigation.
        <div className="tl-dialog" onClick={(e) => { if (e.target === e.currentTarget) handleToggleDrawer(); }}>
          <aside
            ref={drawerRef}
            className="tl-drawer tl-drawer--start tl-drawer--narrow"
            data-tl-state="open"
            role="dialog"
            aria-modal="true"
            aria-label={i18n['js.sidebar.ariaLabel']}
            tabIndex={-1}
          >
            {nav}
          </aside>
        </div>
      )}

      {/* The region stretches the active view to its own bounded height either way, which ends the fill chain here. */}
      <div ref={contentRef} className="tl-sidebar__content tl-region">
        <FillBarrier>
          {!!state.activeContent && (
            <TLChild key={(state.activeContent as ChildDescriptor).controlId} control={state.activeContent} />
          )}
        </FillBarrier>
      </div>
    </div>
  );

};

export default TLSidebar;
