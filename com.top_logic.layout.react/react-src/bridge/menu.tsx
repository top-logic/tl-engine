import React from 'react';
import { createPortal } from 'react-dom';
import { usePart } from './parts';
import { ButtonDefaults } from './button-defaults';
import { anchoredOverlayProps } from './focus-trap';
import type { PopoverAnchor, PopoverOptions } from './popover';
import { usePopupSurface } from './popup-surface';
import { ThemeIcon } from './ThemeIcon';
import { tooltipProps } from './tooltip-host';

const { useCallback, useEffect, useId, useRef } = React;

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
      {/* A menu opening from a table row is no row: its buttons are normal ones. */}
      <ButtonDefaults small={false}>{children}</ButtonDefaults>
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

/**
 * An entry of a menu. `current` marks the entry in force (`true`, reported as aria-current="true") or the page the
 * user is on (`'page'`, the flyout of a sidebar group). `trailing` stands after the label (the badge of a sidebar
 * page); `tooltip` explains a disabled entry. `checked` makes the entry a switch (role menuitemcheckbox, the switch
 * drawn after the label) that is on or off; it replaces `current`, which marks a choice among alternatives.
 * `leading` stands before the icon and label (the chevron of the way back); `labelClassName` goes on the label (the
 * title of the way back reads strong). `description` is a second line under the label, in secondary text: it is
 * part of the entry's name for assistive technology (aria-describedby) and hidden as text, so it is not read twice.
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
          ? <span className="tl-menu__text">
              {labelElement}
              <span className="tl-menu__description tl-type-label" id={descriptionId} aria-hidden="true">{description}</span>
            </span>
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
