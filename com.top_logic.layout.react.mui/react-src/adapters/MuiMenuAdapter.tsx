import {
  React, useTLState, useTLCommand, useGuardedCommand, useCloseOnOutsidePress, useFocusTrap, usePopover, createPortal,
  rootClassName, ThemeIcon, anchoredOverlayProps, useEscapeClose, ICON_NEXT, ICON_PREVIOUS, usePart,
  useSystemPrefersDark, displayedAnchor, tooltipProps, useMenuFocusKept, useBarFocusOfTrigger,
} from 'tl-react-bridge';
import type { TLCellProps, MenuStateJson, PopoverAnchor } from 'tl-react-bridge';
import Paper from '@mui/material/Paper';
import MenuList from '@mui/material/MenuList';
import MenuItem from '@mui/material/MenuItem';
import ListItemIcon from '@mui/material/ListItemIcon';
import ListItemText from '@mui/material/ListItemText';
import ListSubheader from '@mui/material/ListSubheader';
import Divider from '@mui/material/Divider';
import Typography from '@mui/material/Typography';
import Box from '@mui/material/Box';
import type { SxProps, Theme } from '@mui/material/styles';

const { useCallback, useEffect, useLayoutEffect, useMemo, useRef, useState } = React;

/** Command a menu sends when an item is chosen. */
const CMD_SELECT_ITEM = 'selectItem';

/** Argument of {@link CMD_SELECT_ITEM}: the ID of the chosen item. */
const ARG_ITEM_ID = 'itemId';

/** Command a menu sends when it is closed without choosing an item. */
const CMD_CLOSE = 'close';

/** Size class of the design system for the icon of an item. */
const ICON_CLASS = 'tl-icon-sm';

/** The elevation of a menu in Material UI. */
const MENU_ELEVATION = 8;

/** An entry as the server describes it, always with its type, ID and label (an identity has no ID). */
type MenuEntry = Partial<MenuStateJson.Entry> & Required<Pick<MenuStateJson.Entry, 'type' | 'id' | 'label'>>;

/** The label of an item whose command is in force: strong, as in TLMenu. */
const ACTIVE_LABEL_PROPS = { sx: { fontWeight: 'fontWeightMedium' } } as const;

/** An item whose command destroys or discards what the user has. */
const DANGER_SX: SxProps<Theme> = { color: 'error.main', '& .MuiListItemIcon-root': { color: 'error.main' } };

/** An item of the menu having the focus. */
const FOCUSED_ITEM = '[role="menuitem"]:focus';

/** The item the focus moves to when the menu opens: the only one in the tab order. */
const FIRST_ITEM = '[role="menuitem"][tabindex="0"]';

/** The alternative in force on a page, which takes the focus when the page opens. */
const IN_FORCE = '[role="menuitem"][aria-current="true"]:not([aria-disabled="true"])';

/** The item that takes the focus when a page opens: the first entry of the page, not the way back. */
const FIRST_ENTRY = '[role^="menuitem"]:not([disabled]):not([aria-disabled="true"]):not([data-back])';

/**
 * The space a menu keeps free towards the edge of the browser window: the gap to its anchor and the
 * padding by which the placement shifts it inside the browser window.
 */
const VIEWPORT_MARGIN = 16;

/**
 * The surface of the menu: on the popover layer of TopLogic, above a dialog the menu may be opened
 * in, scrolling a list longer than the space it has.
 */
const PAPER_SX: SxProps<Theme> = { zIndex: 'var(--tl-layer-popover)', overflow: 'auto', outline: 'none' };

/**
 * The background of a header of the menu: the one of the menu surface. A header stays on top of
 * the items scrolling beneath it and therefore paints the paper color; in a dark color scheme the
 * surface also lightens it with the overlay of its elevation (`--Paper-overlay`, inherited from the
 * surface), which the header takes over, so that it does not stand out darker than the menu.
 */
const HEADER_SX: SxProps<Theme> = { backgroundImage: 'var(--Paper-overlay)' };

/** The head of the menu: the avatar and the name, laid out like the content of an item. */
const IDENTITY_SX: SxProps<Theme> = { display: 'flex', alignItems: 'center', gap: 1.5, px: 2, py: 1 };

/** The head of the menu: the part `Avatar` and the name, a row that is no `MenuItem`, so no focus target. */
const Identity: React.FC<{ name: string; login?: string }> = ({ name, login }) => {
  const Avatar = usePart('Avatar');
  return (
    <Box component="li" role="presentation" sx={IDENTITY_SX}>
      <Avatar name={name} size="medium" decorative />
      <Box>
        <Typography variant="body2" sx={{ fontWeight: 'fontWeightMedium' }}>{name}</Typography>
        {login && <Typography variant="caption" color="text.secondary" sx={{ display: 'block' }}>{login}</Typography>}
      </Box>
    </Box>
  );
};

/**
 * The height a menu at the given anchor can take: the space on the side of the anchor that has
 * more of it. The placement of the bridge opens the menu below its anchor and flips it above where
 * only that side has room for it.
 */
function availableHeight(anchor: PopoverAnchor): number {
  let top: number;
  let bottom: number;
  if (anchor instanceof Element) {
    const rect = anchor.getBoundingClientRect();
    top = rect.top;
    bottom = rect.bottom;
  } else {
    top = anchor.y;
    bottom = anchor.y;
  }
  return Math.max(window.innerHeight - bottom, top) - VIEWPORT_MARGIN;
}

/**
 * Renders the state of a TopLogic popup menu (module name `TLMenu`) with an MUI `Paper` holding
 * a `MenuList` with a `MenuItem` per item.
 *
 * <p>The menu keeps the behaviour of TLMenu with the bridge's means; MUI provides the look only.
 * MUI's `Menu` is not used, as its modal would catch the press beside the menu on an invisible
 * backdrop:</p>
 * <ul>
 * <li>the menu is placed as TLMenu is ({@link usePopover}): below its anchor, flipped above it
 *     where only that side has room, shifted to stay inside the viewport. It is at most as high as
 *     the space on the side with more room, and its list scrolls;</li>
 * <li>a press outside the menu closes it ({@link useCloseOnOutsidePress}) and reaches the element
 *     below, as with TLMenu. The trigger of the menu learns through `pressClosedSurface` of the
 *     bridge that the press has closed the menu, and does not open it again;</li>
 * <li>the focus moves to the first item that can be chosen when the menu opens - the only item in
 *     the tab order, focused by the focus trap ({@link useFocusTrap}) or, for a menu placed only
 *     in the following frame, once it is placed - and back to where it was when it closes; Tab
 *     keeps it inside the menu;</li>
 * <li>Escape closes the menu, as in TLMenu by the key handler of the menu ({@link useEscapeClose}),
 *     which keeps the key from the keyboard scopes around it (a window). The focus then goes to the
 *     anchor element, the trigger of the menu; a menu at a point gives it back to where it was;</li>
 * <li>the `MenuList` moves the focus with the arrow keys, Home, End and the first letters of a
 *     label; Enter and Space choose the focused item. When the focused item vanishes from the open menu, the first
 *     one that can be chosen takes the focus ({@link useMenuFocusKept}). When the trigger leaves the page with the
 *     last command of the menu, the bar around it takes the focus ({@link useBarFocusOfTrigger}).</li>
 * </ul>
 *
 * <p>Mapping from the control state to the MUI props:</p>
 * <ul>
 * <li>open → the menu is shown;</li>
 * <li>anchorId → the anchor is the element with that ID, or the button of the closed menu it is in
 *     ({@link displayedAnchor}). Without anchorId, anchorX/anchorY → the
 *     anchor is that point of the viewport (a context menu at the pointer). A menu whose anchor is
 *     not in the page is not shown;</li>
 * <li>items → an entry per item: an item → `MenuItem` with the label, the icon in a
 *     `ListItemIcon` rendered by the bridge's {@link ThemeIcon}, disabled → `disabled`, active →
 *     `selected`, `aria-current` and a strong label (a toggle: role `menuitemcheckbox` and `aria-checked`, no
 *     `selected`), tone `danger` → the error color, cssClasses →
 *     className, tooltip → the tooltip of the page (of a disabled item: why it cannot be chosen); a separator → `Divider`; a header → `ListSubheader` on the background of the menu
 *     surface, which can neither be chosen nor focused;</li>
 * <li>choosing an item → the command `selectItem` with the argument `itemId`, sent through
 *     `useGuardedCommand`, so that choosing again while the choice awaits its answer is ignored, with the
 *     `fileChooser` of an item whose command uploads files, which opens the file chooser; the
 *     server closes the menu (not for a toggle, nor for an item on a page);</li>
 * <li>closing without a choice (Escape, a press outside) → the command `close`;</li>
 * <li>hidden → the menu is not shown; the configured CSS class → className of the `MenuList`,
 *     which carries the control ID.</li>
 * </ul>
 *
 * <p>The menu is portaled to the document body; its root carries {@link anchoredOverlayProps}, so
 * that the focus trap of a window around its trigger lets the focus into the menu.</p>
 *
 * <p>The menu has levels, as the contract describes: the first one, and a page behind each item of type `page` (a
 * row with the label, the value in force and a chevron). The items of a page carry its ID in `page`; the page shows
 * a way back with its title first, then a divider, then its items. Opening and leaving a page is the adapter's alone
 * and never sent. The right arrow on a page row opens it, the left arrow and Escape on a page leave it (the focus on
 * the row it came from), Escape on the first level closes the menu. The focus on opening a page goes to the
 * alternative in force (also the one item in the tab order), else to the first item of the page, not to the way
 * back. Where an item of the first level has an icon, a row opening a page keeps the space of one (an empty
 * `ListItemIcon`), so that the titles align. A menu opens on the first level and never gets narrower while open.
 * An entry of type `identity` heads the first level: the part `Avatar` with the name (its label) and the login name
 * (its value) in a row that is no `MenuItem` and so is neither focused nor roved over. A `description` of an item is
 * the `secondary` of its `ListItemText`; `descriptionDark` takes its place while the operating system prefers a dark
 * appearance.
 * Choosing an item of a page - a toggle or an alternative - does not close the menu: the server sends the items
 * again with the choice in force, and the adapter stays on the page.</p>
 */
const MuiMenuAdapter: React.FC<TLCellProps> = ({ controlId }) => {
  const state = useTLState<Partial<MenuStateJson>>();
  const sendCommand = useTLCommand();
  const selectItem = useGuardedCommand();
  const systemDark = useSystemPrefersDark();

  const surfaceRef = useRef<HTMLDivElement | null>(null);

  const close = useCallback(() => {
    sendCommand(CMD_CLOSE);
  }, [sendCommand]);

  const anchorX = state.anchorX;
  const anchorY = state.anchorY;
  const point: PopoverAnchor | null = useMemo(
    () => anchorX != null && anchorY != null ? { x: anchorX, y: anchorY } : null,
    [anchorX, anchorY]);
  const anchor = state.anchorId ? displayedAnchor(state.anchorId) : point;
  const open = state.open === true && state.hidden !== true && anchor !== null;

  // The levels: the ID of the page that shows (`null`: the first level), the width the menu holds, and what takes
  // the focus when the level changed (FIRST_ENTRY, or the DOM ID of the row of the page that was left).
  const [shownPage, setShownPage] = useState<string | null>(null);
  const [minWidth, setMinWidth] = useState<number | undefined>(undefined);
  const focusAfter = useRef<string | null>(null);
  const items = (state.items ?? []) as MenuEntry[];
  const page = items.find(item => item.type === 'page' && item.id === shownPage) ?? null;
  const pageId = page?.id ?? null;

  const { setFloating, style } = usePopover({ open, anchor, layoutKey: pageId });
  const setSurfaceRef = useCallback((element: HTMLDivElement | null) => {
    surfaceRef.current = element;
    setFloating(element);
  }, [setFloating]);
  useCloseOnOutsidePress(open, [surfaceRef], close);
  // Escape closes the menu and sends the focus to its anchor element; a menu at a point gives the
  // focus back to where it was.
  const anchorElement = anchor instanceof HTMLElement ? anchor : null;
  const trigger = useCallback(() => anchorElement, [anchorElement]);
  useBarFocusOfTrigger(open, trigger);
  const { onKeyDown: handleCloseKey, restoreTo } = useEscapeClose(open, close, trigger);

  const rowId = (item: MenuEntry) => controlId + '-' + item.id;
  const openPage = (id: string) => {
    focusAfter.current = FIRST_ENTRY;
    setShownPage(id);
  };
  const goBack = () => {
    focusAfter.current = rowId(page!);
    setShownPage(null);
  };
  // A page handles its keys before the key that closes the menu: Escape leaves the page.
  const handleKeyDown = (e: React.KeyboardEvent) => {
    if (page !== null && (e.key === 'ArrowLeft' || e.key === 'Escape')) {
      e.preventDefault();
      goBack();
      return;
    }
    if (page === null && e.key === 'ArrowRight') {
      const row = items.find(item => item.type === 'page' && rowId(item) === (e.target as HTMLElement).id);
      if (row) {
        e.preventDefault();
        openPage(row.id);
        return;
      }
    }
    handleCloseKey(e);
  };

  // A menu closed opens on the first level again, at its own width.
  useEffect(() => {
    if (!open) {
      setShownPage(null);
      setMinWidth(undefined);
    }
  }, [open]);

  useLayoutEffect(() => {
    const surface = surfaceRef.current;
    if (!open || surface === null) {
      return;
    }
    const width = surface.getBoundingClientRect().width;
    setMinWidth(before => before === undefined || width > before ? width : before);
    const target = focusAfter.current;
    focusAfter.current = null;
    const entry = target === null ? null
      : target === FIRST_ENTRY ? surface.querySelector<HTMLElement>(IN_FORCE) ?? surface.querySelector<HTMLElement>(FIRST_ENTRY)
      : document.getElementById(target);
    if (entry) {
      entry.setAttribute('tabindex', '0');
      entry.focus();
    }
  }, [open, pageId]);
  useFocusTrap(open, surfaceRef, 'first', { restoreTo });
  useMenuFocusKept(surfaceRef, open);

  // The focus trap moves the focus to the first item only if the item is laid out when the menu
  // opens; a menu at the pointer is placed in a later frame. Once placed, the focus moves to the
  // first item that can be chosen, unless it already stands on an item.
  useEffect(() => {
    if (!open) {
      return undefined;
    }
    const frame = requestAnimationFrame(() => {
      const surface = surfaceRef.current;
      if (surface === null || surface.querySelector(FOCUSED_ITEM) !== null) {
        return;
      }
      surface.querySelector<HTMLElement>(FIRST_ITEM)?.focus();
    });
    return () => cancelAnimationFrame(frame);
  }, [open]);

  // The entries of the level shown, and the item the focus moves to when the menu opens: the first that can be chosen,
  // the only one in the tab order (the list moves the focus between the items with the arrow keys).
  const level = items.filter(item => (item.page ?? null) === pageId);
  const chosen = (item: MenuEntry) => (item.type === 'item' || item.type === 'page') && item.disabled !== true;
  // On a page the alternative in force is the one in the tab order, as it is the one that takes the focus.
  const firstItemId = (pageId !== null ? level.find(item => item.type === 'item' && item.active === true && item.toggle !== true && chosen(item)) : undefined)?.id
    ?? level.find(chosen)?.id;
  // Where an item of the first level has an icon, a row opening a page keeps the space of one, so that the titles align.
  const iconSpace = items.some(item => !item.page && item.type === 'item' && item.icon && item.icon !== 'none');

  if (!open) {
    return null;
  }

  return createPortal(
    <Paper
      ref={setSurfaceRef}
      elevation={MENU_ELEVATION}
      style={{ ...style, maxHeight: availableHeight(anchor!), minWidth }}
      sx={PAPER_SX}
      onKeyDown={handleKeyDown}
      {...anchoredOverlayProps}
    >
      <MenuList id={controlId} className={rootClassName(state)} variant="menu">
        {page && [
          <MenuItem key="back" id={rowId(page)} data-back="" tabIndex={firstItemId === undefined ? 0 : -1} onClick={goBack}>
            <ListItemIcon><ThemeIcon encoded={ICON_PREVIOUS} className={ICON_CLASS} /></ListItemIcon>
            <ListItemText slotProps={{ primary: ACTIVE_LABEL_PROPS }}>{page.label}</ListItemText>
          </MenuItem>,
          <Divider key="back-divider" />,
        ]}
        {level.map((item, index) => {
          if (item.type === 'page') {
            return (
              <MenuItem key={item.id} id={rowId(item)} tabIndex={item.id === firstItemId ? 0 : -1} onClick={() => openPage(item.id)}>
                {item.icon
                  ? <ListItemIcon><ThemeIcon encoded={item.icon} className={ICON_CLASS} /></ListItemIcon>
                  : iconSpace && <ListItemIcon />}
                <ListItemText>{item.label}</ListItemText>
                {item.value && <Typography variant="body2" color="text.secondary">{' '}{item.value}</Typography>}
                <ThemeIcon encoded={ICON_NEXT} className={ICON_CLASS} />
              </MenuItem>
            );
          }
          if (item.type === 'separator') {
            return <Divider key={index} />;
          }
          if (item.type === 'header') {
            return <ListSubheader key={index} sx={HEADER_SX}>{item.label}</ListSubheader>;
          }
          if (item.type === 'identity') {
            return (
              <Identity key={index} name={item.label} login={item.value} />
            );
          }
          // A toggle's `active` is the position of its switch, not a choice among alternatives.
          const toggle = item.toggle === true;
          const active = !toggle && item.active === true;
          return (
            <MenuItem
              key={item.id}
              disabled={item.disabled === true}
              selected={active}
              tabIndex={item.id === firstItemId ? 0 : -1}
              aria-current={active ? 'true' : undefined}
              role={toggle ? 'menuitemcheckbox' : undefined}
              aria-checked={toggle ? item.active === true : undefined}
              className={item.cssClasses}
              {...tooltipProps(item.tooltip)}
              sx={item.tone === 'danger' ? DANGER_SX : undefined}
              onClick={item.disabled === true ? undefined : () => selectItem(CMD_SELECT_ITEM, { [ARG_ITEM_ID]: item.id }, { fileChooser: item.fileChooser, commandId: item.commandId })}
            >
              {item.icon && (
                <ListItemIcon><ThemeIcon encoded={item.icon} className={ICON_CLASS} /></ListItemIcon>
              )}
              <ListItemText slotProps={{ primary: active ? ACTIVE_LABEL_PROPS : undefined }}
                secondary={systemDark ? item.descriptionDark ?? item.description : item.description}>
                {item.label}
              </ListItemText>
            </MenuItem>
          );
        })}
      </MenuList>
    </Paper>,
    document.body,
  );
};

export default MuiMenuAdapter;
