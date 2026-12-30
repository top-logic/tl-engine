import React from 'react';
import { createPortal } from 'react-dom';
import { usePart } from './parts';
import { ButtonDefaults } from './button-defaults';
import { anchoredOverlayProps } from './focus-trap';
import type { PopoverAnchor, PopoverOptions } from './popover';
import { usePopupSurface } from './popup-surface';
import { ThemeIcon } from './ThemeIcon';
import { tooltipProps } from './tooltip-host';
import { stateAttr } from './css';
import { ICON_PREVIOUS } from './icons';

const { useCallback, useEffect, useId, useLayoutEffect, useRef, useState } = React;

const ITEM = '[role="menuitem"]:not([disabled]), [role="menuitemcheckbox"]:not([disabled]), [role="menuitemradio"]:not([disabled])';

/** The key closing a menu. */
const KEY_ESCAPE = 'Escape';

/**
 * Escape closing a menu, with the focus going to the menu's trigger afterwards, as for a WAI-ARIA
 * menu button.
 *
 * <p>{@code onKeyDown} closes the menu on Escape and answers whether it handled the key; it goes on
 * the menu surface, or is called first by the key handler of the menu. The returned
 * {@code restoreTo} is the restore target for the focus trap of the menu (option {@code restoreTo}
 * of useFocusTrap): after the menu was closed with Escape it answers the element of
 * {@code trigger}. After every other close (an entry chosen, a press outside, the trigger clicked)
 * and for a menu without trigger element (one opened at a point) it answers {@code null}, and the
 * focus returns to the element that had it when the menu opened.</p>
 *
 * @param trigger
 *        The element that opens the menu, read when the menu closes; absent or answering
 *        {@code null} for a menu without one.
 */
export function useEscapeClose(open: boolean, onClose: () => void, trigger?: () => HTMLElement | null):
    { onKeyDown: (e: React.KeyboardEvent) => boolean; restoreTo: () => HTMLElement | null } {
  // Whether the menu was closed with Escape since it opened.
  const escapedRef = useRef(false);
  const triggerRef = useRef(trigger);
  triggerRef.current = trigger;

  useEffect(() => {
    if (open) escapedRef.current = false;
  }, [open]);

  const onKeyDown = useCallback((e: React.KeyboardEvent) => {
    if (e.key !== KEY_ESCAPE) return false;
    e.preventDefault();
    escapedRef.current = true;
    onClose();
    return true;
  }, [onClose]);

  const restoreTo = useCallback(
    () => escapedRef.current ? triggerRef.current?.() ?? null : null,
    [],
  );

  return { onKeyDown, restoreTo };
}

/**
 * Roving tabindex over the entries of a menu: exactly one entry is in the tab order, the one that
 * has focus; arrows cycle, Home/End jump; disabled and hidden entries are skipped. Shared by
 * Menu and the toolbar overflow. Escape is not the menu's but its surface's (usePopupSurface), which
 * takes it wherever the focus is. A key an entry has handled itself (`preventDefault`) is left alone.
 */
export function useRovingMenu(
  ref: React.RefObject<HTMLElement | null>,
  open: boolean,
): { onKeyDown: (e: React.KeyboardEvent) => void } {
  // Only rendered entries rove: an entry inside a hidden wrapper (the upload button renders
  // `<span hidden>` around its menuitem) cannot take focus, and as a target it would stall the arrows.
  const items = useCallback(
    () => Array.from(ref.current?.querySelectorAll<HTMLElement>(ITEM) ?? [])
      .filter(el => el.getClientRects().length > 0),
    [ref],
  );

  useEffect(() => {
    if (!open) return;
    items().forEach((el, i) => el.setAttribute('tabindex', i === 0 ? '0' : '-1'));
  }, [open, items]);

  const onKeyDown = useCallback((e: React.KeyboardEvent) => {
    if (e.defaultPrevented) return;
    const all = items();
    if (all.length === 0) return;
    const current = all.indexOf(document.activeElement as HTMLElement);
    let next = -1;
    if (e.key === 'ArrowDown') next = (current + 1) % all.length;
    else if (e.key === 'ArrowUp') next = (current - 1 + all.length) % all.length;
    else if (e.key === 'Home') next = 0;
    else if (e.key === 'End') next = all.length - 1;
    if (next < 0) return;
    e.preventDefault();
    all.forEach((el, i) => el.setAttribute('tabindex', i === next ? '0' : '-1'));
    all[next].focus();
  }, [items]);

  return { onKeyDown };
}

/**
 * Keeps the keyboard in an open menu whose entries change: when the entry with the focus vanishes, the first entry
 * that can be chosen takes the focus. Without it the focus falls to the document body, where the arrows reach the
 * menu no more. Call it after the hook that moves the focus into the menu when it opens.
 */
export function useMenuFocusKept(ref: React.RefObject<HTMLElement | null>, open: boolean): void {
  const had = useRef(false);
  useEffect(() => {
    const menu = ref.current;
    if (!open || !menu) return undefined;
    had.current = menu.contains(document.activeElement);
    const onFocusIn = () => { had.current = true; };
    menu.addEventListener('focusin', onFocusIn);
    return () => {
      menu.removeEventListener('focusin', onFocusIn);
      had.current = false;
    };
  }, [ref, open]);
  // After every rendering: the entries are the children of the menu, whatever renders them.
  useEffect(() => {
    const active = document.activeElement;
    if (!open || !had.current || (active && active !== document.body)) return;
    const first = ref.current?.querySelector<HTMLElement>(ITEM);
    first?.setAttribute('tabindex', '0');
    first?.focus();
  });
}

export interface MenuProps {
  open: boolean;
  anchor: PopoverAnchor | null;
  onClose: () => void;
  placement?: PopoverOptions['placement'];
  id?: string;
  className?: string;
  /** Style merged into that of the surface (the position): the width a menu with pages holds while it is open. */
  style?: React.CSSProperties;
  /** Called before the arrows rove; a key it handles it marks with `preventDefault`, and the roving leaves it alone. */
  onKeyDown?: (e: React.KeyboardEvent) => void;
  /** What the menu lays out, e.g. its page; a new value places it anew (see `PopupSurfaceOptions.layoutKey`). */
  layoutKey?: unknown;
  children: React.ReactNode;
}

/**
 * The one menu: a tl-popover with entries, portaled to the body, in the shell of every floating surface
 * (usePopupSurface): placed at its anchor and held to the room there, closed on Escape and on a press
 * outside, the focus on its first entry while open and back where it was afterwards. Its trigger is
 * wired by usePopupTrigger. Mounted only while open - a caller that needs its entries to stay live (the
 * toolbar overflow) keeps them mounted itself, in the same shell, and uses useRovingMenu directly.
 */
export const Menu: React.FC<MenuProps> = ({ open, anchor, onClose, placement, id, className, style: extraStyle, onKeyDown: onOwnKeyDown, layoutKey, children }) => {
  const { surfaceRef, setRefs, style } = usePopupSurface({ open, anchor, placement, onClose, initialFocus: 'first', layoutKey });
  const roving = useRovingMenu(surfaceRef, open);
  useMenuFocusKept(surfaceRef, open);

  if (!open) return null;
  return createPortal(
    <div
      id={id}
      ref={setRefs}
      className={'tl-popover tl-menu' + (className ? ' ' + className : '')}
      role="menu"
      style={extraStyle ? { ...style, ...extraStyle } : style}
      onKeyDown={e => { onOwnKeyDown?.(e); roving.onKeyDown(e); }}
      {...anchoredOverlayProps}
    >
      {/* A menu stands on its own: neither the table row nor the compact toolbar it opens from shapes its buttons. */}
      <ButtonDefaults small={false} iconOnly={false}>{children}</ButtonDefaults>
    </div>,
    document.body,
  );
};

/**
 * The class list of a menu entry: block, tone - an entry of a destructive command (`danger`) is
 * tl-menu__item--danger -, typography - an entry in force (`current`, reported as `aria-current`)
 * reads strong -, passed-through classes. Shared by MenuItem and every button that renders as an
 * entry (ButtonDefaults `menu-item`), so the two cannot drift apart.
 */
export function menuItemClassName(current?: boolean, extra?: string, danger?: boolean): string {
  return ['tl-menu__item', danger ? 'tl-menu__item--danger' : '', current ? 'tl-type-body-strong' : 'tl-type-body', extra ?? '']
    .filter(Boolean).join(' ');
}

/** The classes of the second line of a menu entry, below its label. */
const DESCRIPTION_CLASS = 'tl-menu__description tl-type-label';

/**
 * An entry of a menu. `current` marks the entry in force (`true`, reported as aria-current="true") or the page the
 * user is on (`'page'`, the flyout of a sidebar group). `trailing` stands after the label (the badge of a sidebar
 * page); `tooltip` explains a disabled entry. `checked` makes the entry a switch (role menuitemcheckbox, the switch
 * drawn after the label) that is on or off; it replaces `current`, which marks a choice among alternatives.
 * `leading` stands before the icon and label (the chevron of the way back); `labelClassName` goes on the label (the
 * title of the way back reads strong). `description` is a second line below the label (e.g. the technical ID of a
 * choice, the summary of an agent); label and description then stand in tl-menu__text, one above the other. The
 * description is the accessible description of the entry (`aria-describedby`), not part of its name: a screen reader
 * says the label and the value after it, then the description.
 */
export const MenuItem: React.FC<{ id?: string; icon?: string; label: string; description?: string; disabled?: boolean;
  current?: boolean | 'page'; checked?: boolean; danger?: boolean; className?: string; leading?: React.ReactNode;
  labelClassName?: string; trailing?: React.ReactNode; tooltip?: string; onSelect: () => void }> =
  ({ id, icon, label, description, disabled, current, checked, danger, className, leading, labelClassName, trailing, tooltip, onSelect }) => {
    const descriptionId = useId();
    const labelElement = <span className={labelClassName ? 'tl-menu__label ' + labelClassName : 'tl-menu__label'}>{label}</span>;
    return (
    <button
      type="button"
      id={id}
      className={menuItemClassName(!!current, checked === undefined ? className : ['tl-menu__item--check', className].filter(Boolean).join(' '), danger)}
      role={checked === undefined ? 'menuitem' : 'menuitemcheckbox'}
      aria-checked={checked}
      aria-current={current === 'page' ? 'page' : current ? 'true' : undefined}
      aria-describedby={description ? descriptionId : undefined}
      disabled={disabled}
      tabIndex={-1}
      onClick={onSelect}
      {...tooltipProps(tooltip)}
    >
      {leading}
      {icon && <ThemeIcon encoded={icon} className="tl-menu__icon tl-icon-sm" />}
      {description
        ? <span className="tl-menu__text">{labelElement}<span className={DESCRIPTION_CLASS} id={descriptionId} aria-hidden="true">{description}</span></span>
        : labelElement}
      {checked !== undefined && <span className="tl-checkbox tl-checkbox--switch" aria-hidden="true" />}
      {trailing}
    </button>
    );
  };

export const MenuHeader: React.FC<{ label: string }> = ({ label }) => (
  <div className="tl-menu__header tl-type-label" role="presentation">{label}</div>
);

/**
 * The head of a menu: who is logged in, an avatar with the name and, under it, the login name. It is no entry: it
 * cannot be chosen and takes no focus, and the arrows pass over it.
 */
export const MenuIdentity: React.FC<{ name: string; login?: string }> = ({ name, login }) => {
  const Avatar = usePart('Avatar');
  return (
    <div className="tl-menu__identity" role="presentation">
      <Avatar name={name} size="medium" decorative />
      <span className="tl-menu__text">
        <span className="tl-menu__name tl-type-body-strong">{name}</span>
        {login && <span className="tl-menu__description tl-type-label">{login}</span>}
      </span>
    </div>
  );
};

/**
 * The class of the element around the divider between the sections of a menu, which gives it the
 * space around it.
 */
const SEPARATOR_CLASS = 'tl-menu__separator';

/** The line between two sections of a menu, drawn by the part `Divider`. */
export const MenuSeparator: React.FC = () => {
  const Divider = usePart('Divider');
  // No role of its own: the divider inside is the separator of the menu.
  return (
    <div className={SEPARATOR_CLASS} role="none">
      <Divider />
    </div>
  );
};

/** The class of the way back, the first entry of a page. */
const BACK_CLASS = 'tl-menu__item--back';

/** The class of an entry that opens a page. */
const NAV_CLASS = 'tl-menu__item--nav';

/** The alternative in force on a page, which takes the focus when the page opens. */
const IN_FORCE = '[role="menuitem"][aria-current="true"]:not([disabled])';

/** An entry that can take the focus, on the level that is shown; the way back is not the first. */
const FIRST_TARGET = '[role^="menuitem"]:not([disabled]):not(.' + BACK_CLASS + ')';

/** Any entry of the level shown, the last resort of the focus when a page opens. */
const ANY_ENTRY = '[role^="menuitem"]';

/** The key opening the page of the focused row. */
const KEY_OPEN_PAGE = 'ArrowRight';

/** The key going back from a page to the first level. */
const KEY_BACK = 'ArrowLeft';

/** What takes the focus after the level changed: the first entry of the page opened. */
const FOCUS_FIRST = Symbol('first');

export interface MenuPagesOptions {
  /** Whether the menu is open; a menu closed opens on the first level again, at its own width. */
  open: boolean;
  /** The DOM ID of the menu; without it the hook makes one. */
  id?: string;
  /**
   * Whether the page with the given ID still exists; a page shown that no longer exists (dropped from the entries while
   * the menu is open) leaves the menu on the first level. Without it every page shown exists.
   */
  hasPage?: (pageId: string) => boolean;
}

export interface MenuPages {
  /** The ID of the page that shows, `null` on the first level. */
  page: string | null;
  /** Opens the page with the given ID; the alternative in force there, else its first entry, takes the focus. */
  openPage: (pageId: string) => void;
  /** Goes back from the page shown to the first level; the row the page was opened from takes the focus. */
  goBack: () => void;
  /** The DOM ID of the row on the first level that opens the given page. */
  rowId: (pageId: string) => string;
  /**
   * The properties of a row opening the given page, to spread on its MenuItem: its ID, the class of a row opening a page,
   * and opening the page as its selection.
   */
  rowProps: (pageId: string) => { id: string; className: string; onSelect: () => void };
  /** The properties for the Menu: its ID, the width it holds while open, the keys of the pages, the page as layout key. */
  menuProps: { id: string; style: React.CSSProperties | undefined; onKeyDown: (e: React.KeyboardEvent) => void; layoutKey: string | null };
  /**
   * The content of the menu for the level shown: the entries as they are on the first level (sliding in when the user went
   * back), or on a page the way back with the given title, a separator and the entries, sliding in.
   */
  level: (entries: React.ReactNode, title?: string) => React.ReactNode;
}

/** Whether the key event comes from a field the user types in, whose arrows move the caret. */
function fromTextField(e: React.KeyboardEvent): boolean {
  const target = e.target as HTMLElement;
  return target.isContentEditable || target.tagName === 'INPUT' || target.tagName === 'TEXTAREA';
}

/**
 * The pages of a menu: a level behind a row of the first level, shown in the same menu at the same place.
 *
 * <p>Which level shows is the client's alone. A menu opens on the first level. Opening a page (choosing its row, or
 * {@link KEY_OPEN_PAGE} on it) gives the focus to the alternative in force there (`aria-current="true"`), else to the
 * first entry that can be chosen. Going back (the way back, {@link KEY_BACK} or Escape on a page) gives the focus to the
 * row the page was opened from; Escape on a page does not close the menu. The menu never gets narrower while open, so
 * that it does not jump from level to level.</p>
 *
 * <p>Spread {@link MenuPages#menuProps} on the Menu, {@link MenuPages#rowProps} on each row opening a page, and render
 * the entries of the level shown through {@link MenuPages#level}.</p>
 */
export function useMenuPages({ open, id, hasPage }: MenuPagesOptions): MenuPages {
  const ownId = useId();
  const menuId = id ?? ownId;
  // The ID of the page shown, `null` on the first level.
  const [shownPage, setShownPage] = useState<string | null>(null);
  // Whether the first level arrived by going back, which it slides in for.
  const [back, setBack] = useState(false);
  const [minWidth, setMinWidth] = useState<number | undefined>(undefined);
  // What takes the focus when the level changed: the first entry of the page, or the DOM ID of the row of the page left.
  const focusAfter = useRef<string | typeof FOCUS_FIRST | null>(null);
  // The rows opening a page on the level shown, by DOM ID.
  const rows = useRef(new Map<string, string>());
  const page = shownPage !== null && (hasPage?.(shownPage) ?? true) ? shownPage : null;

  const rowId = useCallback((pageId: string) => menuId + '-' + pageId, [menuId]);

  const openPage = useCallback((pageId: string) => {
    focusAfter.current = FOCUS_FIRST;
    setBack(false);
    setShownPage(pageId);
  }, []);

  const goBack = useCallback(() => {
    if (page === null) return;
    focusAfter.current = rowId(page);
    setBack(true);
    setShownPage(null);
  }, [page, rowId]);

  useEffect(() => {
    if (!open) {
      setShownPage(null);
      setBack(false);
      setMinWidth(undefined);
    }
  }, [open]);

  useLayoutEffect(() => {
    const surface = open ? document.getElementById(menuId) : null;
    if (!surface) return;
    const width = surface.getBoundingClientRect().width;
    setMinWidth(before => before === undefined || width > before ? width : before);
    const target = focusAfter.current;
    focusAfter.current = null;
    const entry = target === null ? null
      : target === FOCUS_FIRST ? surface.querySelector<HTMLElement>(IN_FORCE) ?? surface.querySelector<HTMLElement>(FIRST_TARGET)
        ?? surface.querySelector<HTMLElement>(ANY_ENTRY)
      : document.getElementById(target);
    if (entry) {
      // The roving tabindex puts the entry focused into the tab order.
      surface.querySelectorAll<HTMLElement>(ANY_ENTRY).forEach(el => el.setAttribute('tabindex', el === entry ? '0' : '-1'));
      entry.focus();
    }
  }, [open, page, menuId]);

  const onKeyDown = useCallback((e: React.KeyboardEvent) => {
    if (e.defaultPrevented) return;
    if (page !== null) {
      if (e.key === KEY_ESCAPE || (e.key === KEY_BACK && !fromTextField(e))) {
        // Escape leaves the page; marked handled it does not reach the Escape that closes the menu.
        e.preventDefault();
        goBack();
      }
    } else if (e.key === KEY_OPEN_PAGE) {
      const pageId = rows.current.get((e.target as HTMLElement).id);
      if (pageId !== undefined) {
        e.preventDefault();
        openPage(pageId);
      }
    }
  }, [page, goBack, openPage]);

  // The rows are collected while rendering the level shown.
  rows.current.clear();
  const rowProps = (pageId: string) => {
    const domId = rowId(pageId);
    rows.current.set(domId, pageId);
    return { id: domId, className: NAV_CLASS, onSelect: () => openPage(pageId) };
  };

  const level = (entries: React.ReactNode, title?: string) => page !== null ? (
    <div className="tl-menu__page" key={page}>
      <MenuItem label={title ?? ''} className={BACK_CLASS} labelClassName="tl-type-body-strong" onSelect={goBack}
        leading={<ThemeIcon encoded={ICON_PREVIOUS} className="tl-menu__chevron tl-icon-sm" />} />
      <MenuSeparator />
      {entries}
    </div>
  ) : back ? <div className="tl-menu__page" key="first" data-tl-state={stateAttr('backward')}>{entries}</div> : entries;

  return {
    page,
    openPage,
    goBack,
    rowId,
    rowProps,
    menuProps: { id: menuId, style: minWidth === undefined ? undefined : { minWidth }, onKeyDown, layoutKey: page },
    level,
  };
}
