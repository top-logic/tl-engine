// The look of a TopLogic button in Material UI, shared by the parts drawn as MUI buttons (a button,
// the trigger of a menu), so that a menu trigger looks like the buttons beside it.

import { TOOLTIP_ATTR } from 'tl-react-bridge';
import type { ButtonAppearance } from 'tl-react-bridge';
import type { ButtonProps } from '@mui/material/Button';
import type { IconButtonProps } from '@mui/material/IconButton';
import type { CSSObject, SxProps, Theme } from '@mui/material/styles';

/** The MUI variant of each appearance of a button outside a menu. */
const VARIANTS: Record<Exclude<ButtonAppearance, 'menu-item'>, ButtonProps['variant']> = {
  secondary: 'outlined',
  primary: 'contained',
  ghost: 'text',
  link: 'text',
};

/** Size class of the design system for an icon beside a label. */
export const ICON_WITH_LABEL_CLASS = 'tl-icon-sm';

/** Size class of the design system for an icon standing alone. */
export const ICON_ALONE_CLASS = 'tl-icon-md';

/** The least width and height of what a finger presses on a phone: the touch target of the design system. */
export const TOUCH_TARGET = 'var(--tl-size-touch-target)';

/** The look of a pressed button: the alternative in force, or a pressed toggle. */
export const ACTIVE_SX: SxProps<Theme> = { bgcolor: 'action.selected' };

/** The look of a button with appearance `link`: an inline text link rather than a button. */
export const LINK_SX: SxProps<Theme> = {
  minWidth: 0,
  padding: 0,
  textTransform: 'none',
  textDecoration: 'underline',
  verticalAlign: 'baseline',
  '&:hover': { textDecoration: 'underline', bgcolor: 'transparent' },
};

/**
 * A button covering the display it stands in: the whole of it, with a ring around the display while it has the
 * keyboard focus. The ring lies inside, as a table cell cuts off what stands out of it.
 */
export const COVER_SX: SxProps<Theme> = {
  position: 'absolute',
  inset: 0,
  width: '100%',
  borderRadius: 1,
  '&.Mui-focusVisible': { outline: '2px solid', outlineColor: 'primary.main', outlineOffset: '-2px' },
};

/**
 * The MUI `Button` variant of an appearance: `primary` → `contained`, `ghost` and `link` →
 * `text`, otherwise `outlined`.
 */
export function buttonVariant(appearance: ButtonAppearance): ButtonProps['variant'] {
  return appearance === 'menu-item' ? 'text' : VARIANTS[appearance];
}

/** The MUI `Button` color: `error` for a destructive action, otherwise `primary`. */
export function buttonColor(danger: boolean): ButtonProps['color'] {
  return danger ? 'error' : 'primary';
}

/**
 * The MUI `IconButton` color: `error` for a destructive action, `primary` for the appearance
 * `primary`, otherwise `default`.
 */
export function iconButtonColor(appearance: ButtonAppearance, danger: boolean): IconButtonProps['color'] {
  return danger ? 'error' : appearance === 'primary' ? 'primary' : 'default';
}

/**
 * The selector of the funnel of a table column whose filter is in force, relative to the root of
 * the MUI `IconButton` drawing it: the heading of the column carries the state `filtered`
 * (`data-tl-state`) and the funnel the class `tl-table__filter`.
 */
const ACTIVE_FILTER_SELECTOR = '[data-tl-state~="filtered"] > &.tl-table__filter';

/**
 * The rules of the design system that take the room of a button which is only a tool while nobody uses it - the funnel
 * of a table column, the tools of an input in a table cell - by the media query they stand in. A selector is the one of
 * the design system (table.css), word for word.
 */
export const COLLAPSED_BUTTONS: ReadonlyArray<{ media: string; selector: string }> = [
  {
    media: '(hover: hover)',
    selector: '.tl-table__header-cell:not(:hover, :has(:focus-visible), [data-tl-state~="filtered"]) > .tl-table__filter',
  },
  {
    media: '(hover: hover)',
    selector: '.tl-table__cell:not(:hover, :focus-within, '
      + ':has(:is(.tl-field, .tl-field-group > .tl-button)[aria-expanded="true"])) '
      + ':is(.tl-field-group > .tl-button, .tl-select__controls, '
      + '.tl-compact-field[data-tl-state~="edit"] > .tl-compact-field__opener, '
      + '.tl-form-field__input > .tl-form-field__reset)',
  },
  {
    media: '(hover: none)',
    selector: '.tl-table__cell:is(:not(:focus-within, '
      + ':has(:is(.tl-field, .tl-field-group > .tl-button)[aria-expanded="true"])), '
      + ':active:not(:has(button:active))) '
      + ':is(.tl-field-group > .tl-button, .tl-select__controls, '
      + '.tl-form-field__input:not(:has(.tl-compact-field)) > .tl-form-field__reset)',
  },
];

/** The value handing a property back to the design system, whose cascade layer comes before the one of Material UI. */
const FROM_DESIGN_SYSTEM = 'revert-layer';

/**
 * The size of a collapsed button: the one its rule in the design system gives it, instead of the
 * padding, the margin and (in the compact density) the width of the MUI button, which would keep
 * its room while it is hidden.
 */
const COLLAPSED_SIZE: CSSObject = {
  width: FROM_DESIGN_SYSTEM,
  minWidth: FROM_DESIGN_SYSTEM,
  paddingInline: FROM_DESIGN_SYSTEM,
  borderWidth: FROM_DESIGN_SYSTEM,
  marginInlineStart: FROM_DESIGN_SYSTEM,
  overflow: FROM_DESIGN_SYSTEM,
};

/** The {@link COLLAPSED_SIZE} of an MUI `IconButton` for each of the {@link COLLAPSED_BUTTONS}. */
const COLLAPSED_STYLE: CSSObject[] = COLLAPSED_BUTTONS.map(({ media, selector }) => ({
  [`@media ${media}`]: { [`&:is(${selector})`]: COLLAPSED_SIZE },
}));

/**
 * The funnel of a table column, relative to the root of the MUI `IconButton` drawing it: it opens and
 * closes its room with the transition of the design system.
 */
const FUNNEL_SELECTOR = '.tl-table__header-cell > &.tl-table__filter';

/**
 * The style the root of an MUI `IconButton` has before the theme's `styleOverrides` of
 * `MuiIconButton` (see `withRootStyleDefaults` of MuiRoot, which puts it in front of them): the
 * funnel of a filtered table column in the primary color of the theme, the link color of MUI, as
 * the design system draws it in its link color (the table styles of the design system, which the
 * MUI renderer does not load). The funnels of the other columns keep the color of the button. A
 * theme restyles the funnel through `components.MuiIconButton.styleOverrides.root` with the same
 * selector. A button the design system collapses ({@link COLLAPSED_BUTTONS}) takes no room, whatever
 * size the theme gives it otherwise.
 */
export function iconButtonRootStyle({ theme }: { theme: Theme }): CSSObject[] {
  return [
    {
      [ACTIVE_FILTER_SELECTOR]: { color: (theme.vars ?? theme).palette.primary.main },
      [FUNNEL_SELECTOR]: { transition: FROM_DESIGN_SYSTEM },
    },
    ...COLLAPSED_STYLE,
  ];
}

/** The selector of a disabled MUI button that has a tooltip, relative to its root. */
const DISABLED_WITH_TOOLTIP = `&.Mui-disabled[${TOOLTIP_ATTR}]`;

/**
 * The style the root of an MUI `ButtonBase` - of every button and every entry of a list or a menu - has before the
 * theme's `styleOverrides` of `MuiButtonBase`: a disabled button with a tooltip takes the pointer, which MUI turns off
 * for a disabled button, so that the tooltip can say why it is disabled. An MUI `Button` keeps the look it has without
 * the pointer.
 */
export const buttonBaseRootStyle: CSSObject = {
  [DISABLED_WITH_TOOLTIP]: {
    pointerEvents: 'auto',
    '--variant-textBg': 'transparent',
    '--variant-outlinedBg': 'transparent',
  },
};

/**
 * The style the root of an MUI component based on `ButtonBase` has whose hover background MUI also shows while it is
 * disabled (an entry of a menu or a list, a toggle button): none under the pointer that {@link buttonBaseRootStyle}
 * lets through.
 */
export const disabledHoverRootStyle: CSSObject = {
  [`${DISABLED_WITH_TOOLTIP}:not(.Mui-selected):hover`]: { backgroundColor: 'transparent' },
};
