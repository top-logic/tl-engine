import { React, useTLState, useTLCommand, useGuardedCommand, rootClassName, popupAnchorOf, ThemeIcon, ICON_NEXT } from 'tl-react-bridge';
import type { TLCellProps, MenuStateJson } from 'tl-react-bridge';
import { Menu, MenuItem, MenuHeader, MenuIdentity, MenuSeparator, useMenuPages, useSystemPrefersDark } from 'tl-react-bridge';

/** Command choosing an entry of the menu. Must match {@code ReactMenuControl#SELECT_ITEM_COMMAND}. */
const CMD_SELECT_ITEM = 'selectItem';

/** Argument of {@link CMD_SELECT_ITEM}: the ID of the entry chosen. Must match {@code MenuSelectItemArguments#ITEM_ID}. */
const ARG_ITEM_ID = 'itemId';

// An identity has no ID; it is never addressed.
type MenuItemState = Partial<MenuStateJson.Entry> & Required<Pick<MenuStateJson.Entry, 'type' | 'id' | 'label'>>;

/** The element with the given ID, or, while it is hidden in a closed menu, the button of that menu. */
function displayedAnchor(id: string): HTMLElement | null {
  const element = document.getElementById(id);
  return element !== null && element.closest('[hidden]') !== null ? popupAnchorOf(element) : element;
}

/**
 * A popup menu the server opens at an anchor element (anchorId) or a viewport point (anchorX/Y).
 *
 * <p>The menu has levels: the first one, and a page behind each entry of type {@code page} (the entries of a page
 * carry its ID in {@code page}). Which level shows is the client's alone, never sent to the server; a menu opens on
 * the first level, and an update of {@code items} while a page shows (a switch was turned) leaves it there. The
 * menu never gets narrower while open, so that it does not jump from level to level. A page carries only choices:
 * choosing one leaves the menu open on the page and the server sends the items again with the choice in force, which
 * takes the focus when the page opens (the first entry that can be chosen if none is in force). A row opening a page
 * shows its icon; one without, where an entry of the first level has an icon, keeps the space of an icon, so that the
 * titles align.</p>
 *
 * <p>An entry of type {@code identity} heads the first level: an avatar with the name (its label) and the login name
 * (its value). It is no entry, takes no focus and the arrows pass over it. An item may carry a {@code description}, a
 * second line under its label; {@code descriptionDark} takes its place while the operating system prefers a dark
 * appearance (not while the page is dark: a user may have chosen a dark theme on a light system).</p>
 *
 * <p>An entry is chosen through {@link useGuardedCommand}: choosing an entry again while the choice
 * of an earlier one still awaits its answer is ignored. An item whose command uploads files (`fileChooser`) opens the
 * file chooser when it is chosen; the upload does not depend on the menu, which closes.</p>
 *
 * <p>Opened by the entry of a menu that has closed with the choice - a command in the overflow menu of a toolbar -,
 * the menu stands at the button of that menu, see {@link displayedAnchor}.</p>
 */
const TLMenu: React.FC<TLCellProps> = ({ controlId }) => {
  const state = useTLState<Partial<MenuStateJson>>();
  const sendCommand = useTLCommand();
  const selectItem = useGuardedCommand();
  const open = state.open === true;
  const items = (state.items ?? []) as MenuItemState[];
  const anchor = state.anchorId
    ? displayedAnchor(state.anchorId)
    : state.anchorX != null && state.anchorY != null ? { x: state.anchorX, y: state.anchorY } : null;
  const close = React.useCallback(() => sendCommand('close'), [sendCommand]);
  const systemDark = useSystemPrefersDark();

  // A page the server dropped from the items shows nothing: the menu stays on the first level.
  const pages = useMenuPages({ open, id: controlId, hasPage: id => items.some(item => item.type === 'page' && item.id === id) });
  const pageId = pages.page;
  const page = items.find(item => item.type === 'page' && item.id === pageId) ?? null;

  // Whether a row opening a page keeps the space of an icon, as an entry of the first level has one.
  const iconSpace = items.some(item => !item.page && item.type === 'item' && item.icon && item.icon !== 'none');

  const entries = items.filter(item => (item.page ?? null) === pageId).map((item, i) => item.type === 'separator' ? <MenuSeparator key={i} />
    : item.type === 'identity' ? <MenuIdentity key={i} name={item.label} login={item.value} />
    : item.type === 'header' ? <MenuHeader key={i} label={item.label} />
    : item.type === 'page'
      ? <MenuItem key={item.id} {...pages.rowProps(item.id)} icon={item.icon} label={item.label}
          // The space between label and value gives the name "Theme System".
          leading={iconSpace && !item.icon ? <span className="tl-menu__icon tl-icon-sm" aria-hidden="true" /> : undefined}
          trailing={<>
            {item.value && <>{' '}<span className="tl-menu__value tl-type-body">{item.value}</span></>}
            <ThemeIcon encoded={ICON_NEXT} className="tl-menu__chevron tl-icon-sm" />
          </>} />
      : <MenuItem key={item.id} icon={item.icon} label={item.label} description={systemDark ? item.descriptionDark ?? item.description : item.description} disabled={item.disabled} current={item.toggle ? undefined : item.active}
          checked={item.toggle ? item.active === true : undefined}
          danger={item.tone === 'danger'} className={item.cssClasses} tooltip={item.tooltip} onSelect={() => selectItem(CMD_SELECT_ITEM, { [ARG_ITEM_ID]: item.id }, { fileChooser: item.fileChooser, commandId: item.commandId })} />);

  return (
    <Menu className={rootClassName(state)} open={open} anchor={anchor} onClose={close} {...pages.menuProps}>
      {pages.level(entries, page?.label)}
    </Menu>
  );
};

export default TLMenu;
