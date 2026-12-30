import React, { createContext, useContext, useMemo } from 'react';

/**
 * The look of a button: its own appearance, or `menu-item` for an entry of a menu.
 */
export type ButtonAppearance = 'primary' | 'secondary' | 'ghost' | 'link' | 'menu-item';

/**
 * What a container tells the buttons inside it (`TLButton`, `TLToggleButton`, or a replacement of
 * them). The server state of a button wins over these defaults; the defaults win over the built-in
 * default (`secondary`).
 *
 * - `appearance`: a toolbar or an app bar says `ghost`, the button bar of a window says
 *   `secondary`. A menu says `menu-item`, and that one wins over the server: inside a menu every
 *   button is an entry, carrying the {@link menuItemProps} the menu's keyboard navigation finds its
 *   entries by.
 * - `radio`: the toggle buttons inside are the alternatives of one choice, of which exactly one is checked
 *   (paragraph format): in a menu each is a `menuitemradio` instead of a `menuitemcheckbox`.
 * - `iconOnly`: a compact toolbar says `true`; every button that shows its icon drops its label
 *   then and becomes a square icon button, its label moving to the tooltip. A surface that opens from
 *   the toolbar (menu, popover) says `false` again.
 * - `small`: a table row says `true`: every icon button inside is drawn small (24 px). A surface that
 *   opens from the row (menu, popover) says `false` again, its buttons are normal ones.
 */
export interface ButtonDefaultsValue {
  appearance?: ButtonAppearance;
  iconOnly?: boolean;
  radio?: boolean;
  small?: boolean;
}

/** Outside every container: no defaults. */
const NO_DEFAULTS: ButtonDefaultsValue = Object.freeze({});

const ButtonDefaultsContext = createContext<ButtonDefaultsValue>(NO_DEFAULTS);

/**
 * Gives the buttons inside the given defaults, merged over the ones of the enclosing containers.
 */
export function ButtonDefaults({ children, ...value }: React.PropsWithChildren<ButtonDefaultsValue>) {
  const parent = useContext(ButtonDefaultsContext);
  const merged = useMemo(() => ({ ...parent, ...value }), [parent, value.appearance, value.iconOnly, value.radio, value.small]);
  return React.createElement(ButtonDefaultsContext.Provider, { value: merged }, children);
}

/** The defaults the containers around the rendered button give it, see {@link ButtonDefaultsValue}. */
export function useButtonDefaults(): ButtonDefaultsValue {
  return useContext(ButtonDefaultsContext);
}

/**
 * Whether the toolbars inside keep the labels of their buttons when short of room: they then move
 * buttons into the overflow menu at once, without showing them as icons first. Set by a button bar
 * (the footer of a window, the button bar of a panel), whose buttons say what they do in words - a
 * row of bare icons there leaves the user guessing which one confirms and which one deletes.
 */
export const ToolbarKeepsLabels = createContext(false);

/**
 * What an entry of a menu carries besides its look: the role and the roving tabindex, by which the
 * menu finds its entries for its keyboard navigation (arrows, Home, End, Escape). An entry is a
 * `menuitem`; a toggle, which always has a pressed state (`checked` true or false), is a
 * `menuitemcheckbox`, or a `menuitemradio` when the defaults say {@link ButtonDefaultsValue.radio}. Outside a menu,
 * nothing.
 */
export function menuItemProps(defaults: ButtonDefaultsValue, checked?: boolean): { role?: string; tabIndex?: number } {
  if (defaults.appearance !== 'menu-item') return {};
  const toggle = defaults.radio ? 'menuitemradio' : 'menuitemcheckbox';
  return { role: checked === undefined ? 'menuitem' : toggle, tabIndex: -1 };
}
