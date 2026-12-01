import { React, useTLState, useTLCommand, useGuardedCommand, rootClassName, stateAttr, ThemeIcon, ICON_NEXT, ICON_PREVIOUS } from 'tl-react-bridge';
import type { TLCellProps, MenuStateJson } from 'tl-react-bridge';
import { Menu, MenuItem, MenuHeader, MenuIdentity, MenuSeparator, useSystemPrefersDark } from 'tl-react-bridge';

/** Command choosing an entry of the menu. Must match {@code ReactMenuControl#SELECT_ITEM_COMMAND}. */
const CMD_SELECT_ITEM = 'selectItem';

/** Argument of {@link CMD_SELECT_ITEM}: the ID of the entry chosen. Must match {@code MenuSelectItemArguments#ITEM_ID}. */
const ARG_ITEM_ID = 'itemId';

/** The alternative in force on a page, which takes the focus when the page opens. */
const IN_FORCE = '[role="menuitem"][aria-current="true"]:not([disabled])';

/** An entry that can take the focus, on the page that is shown; the way back is not the first. */
const FIRST_TARGET = '[role^="menuitem"]:not([disabled]):not(.tl-menu__item--back)';

// An identity has no ID; it is never addressed.
type MenuItemState = Partial<MenuStateJson.Entry> & Required<Pick<MenuStateJson.Entry, 'type' | 'id' | 'label'>>;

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
 * of an earlier one still awaits its answer is ignored.</p>
 */
const TLMenu: React.FC<TLCellProps> = ({ controlId }) => {
  const state = useTLState<Partial<MenuStateJson>>();
  const sendCommand = useTLCommand();
  const selectItem = useGuardedCommand();
  const open = state.open === true;
  const items = (state.items ?? []) as MenuItemState[];
  const anchor = state.anchorId
    ? document.getElementById(state.anchorId)
    : state.anchorX != null && state.anchorY != null ? { x: state.anchorX, y: state.anchorY } : null;
  const close = React.useCallback(() => sendCommand('close'), [sendCommand]);
  const systemDark = useSystemPrefersDark();

  // The ID of the page that shows, `null` on the first level; a page the server dropped from the items shows nothing.
  const [shownPage, setShownPage] = React.useState<string | null>(null);
  // Whether the first level arrived by going back, which it slides in for.
  const [back, setBack] = React.useState(false);
  const [minWidth, setMinWidth] = React.useState<number | undefined>(undefined);
  // What takes the focus when the level changed: the first entry of the page, or the DOM ID of the row of the page left.
  const focusAfter = React.useRef<string | null>(null);
  const page = items.find(item => item.type === 'page' && item.id === shownPage) ?? null;
  const pageId = page?.id ?? null;

  // Whether a row opening a page keeps the space of an icon, as an entry of the first level has one.
  const iconSpace = items.some(item => !item.page && item.type === 'item' && item.icon && item.icon !== 'none');

  const rowId = (item: MenuItemState) => controlId + '-' + item.id;
  const openPage = (id: string) => {
    focusAfter.current = FIRST_TARGET;
    setBack(false);
    setShownPage(id);
  };
  const goBack = () => {
    if (pageId === null) return;
    focusAfter.current = rowId(page!);
    setBack(true);
    setShownPage(null);
  };

  // A menu closed opens on the first level again, at its own width.
  React.useEffect(() => {
    if (!open) {
      setShownPage(null);
      setBack(false);
      setMinWidth(undefined);
    }
  }, [open]);

  React.useLayoutEffect(() => {
    const surface = open ? document.getElementById(controlId) : null;
    if (!surface) return;
    const width = surface.getBoundingClientRect().width;
    setMinWidth(before => before === undefined || width > before ? width : before);
    const target = focusAfter.current;
    focusAfter.current = null;
    const entry = target === null ? null
      : target === FIRST_TARGET ? surface.querySelector<HTMLElement>(IN_FORCE) ?? surface.querySelector<HTMLElement>(FIRST_TARGET)
        ?? surface.querySelector<HTMLElement>('[role^="menuitem"]')
      : document.getElementById(target);
    if (entry) {
      entry.setAttribute('tabindex', '0');
      entry.focus();
    }
  }, [open, pageId, controlId]);

  const onKeyDown = (e: React.KeyboardEvent) => {
    if (pageId !== null) {
      if (e.key === 'ArrowLeft' || e.key === 'Escape') {
        // Escape leaves the page; marked handled it does not reach the Escape that closes the menu.
        e.preventDefault();
        goBack();
      }
    } else if (e.key === 'ArrowRight') {
      const row = items.find(item => item.type === 'page' && rowId(item) === (e.target as HTMLElement).id);
      if (row) {
        e.preventDefault();
        openPage(row.id);
      }
    }
  };

  const entries = items.filter(item => (item.page ?? null) === pageId).map((item, i) => item.type === 'separator' ? <MenuSeparator key={i} />
    : item.type === 'identity' ? <MenuIdentity key={i} name={item.label} login={item.value} />
    : item.type === 'header' ? <MenuHeader key={i} label={item.label} />
    : item.type === 'page'
      ? <MenuItem key={item.id} id={rowId(item)} icon={item.icon} label={item.label} className="tl-menu__item--nav" onSelect={() => openPage(item.id)}
          // The space between label and value gives the name "Theme System".
          leading={iconSpace && !item.icon ? <span className="tl-menu__icon tl-icon-sm" aria-hidden="true" /> : undefined}
          trailing={<>
            {item.value && <>{' '}<span className="tl-menu__value tl-type-body">{item.value}</span></>}
            <ThemeIcon encoded={ICON_NEXT} className="tl-menu__chevron tl-icon-sm" />
          </>} />
      : <MenuItem key={item.id} icon={item.icon} label={item.label} description={systemDark ? item.descriptionDark ?? item.description : item.description} disabled={item.disabled} current={item.toggle ? undefined : item.active}
          checked={item.toggle ? item.active === true : undefined}
          danger={item.tone === 'danger'} className={item.cssClasses} tooltip={item.tooltip} onSelect={() => selectItem(CMD_SELECT_ITEM, { [ARG_ITEM_ID]: item.id })} />);

  return (
    <Menu id={controlId} className={rootClassName(state)} open={open} anchor={anchor} onClose={close}
      style={minWidth === undefined ? undefined : { minWidth }} onKeyDown={onKeyDown} layoutKey={pageId}>
      {page ? (
        <div className="tl-menu__page" key={page.id}>
          <MenuItem label={page.label} className="tl-menu__item--back" labelClassName="tl-type-body-strong" onSelect={goBack}
            leading={<ThemeIcon encoded={ICON_PREVIOUS} className="tl-menu__chevron tl-icon-sm" />} />
          <MenuSeparator />
          {entries}
        </div>
      ) : back ? <div className="tl-menu__page" key="first" data-tl-state={stateAttr('backward')}>{entries}</div> : entries}
    </Menu>
  );
};

export default TLMenu;
