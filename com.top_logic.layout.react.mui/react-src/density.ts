// The compact density of the design system for the MUI components the adapters render.
//
// In the normal density the MUI components keep the metrics of the theme. In the compact density
// they take the metrics of the design system: the height of a control, of a small control, of a
// row and of a bar, the body text and the inset of a control, read from the tokens (tokens.css),
// so that a switch of the density restyles them by the cascade, without a new rendering.

import type { CSSObject, ThemeOptions } from '@mui/material/styles';
import { DENSITY_ATTRIBUTE, DENSITY_COMPACT, DENSITY_NORMAL } from './themeProperties';

/** The body text in the density in effect. */
const BODY_FONT_SIZE = 'var(--tl-font-size-body)';

/**
 * The line height of the body text in the density in effect, relative to its size: the design system
 * gives a line height as a ratio, in both presentations.
 */
const BODY_LINE_RATIO = 'var(--tl-font-line-height-body)';

/** The height of a line of body text, a length. */
const BODY_LINE_HEIGHT = `calc(${BODY_FONT_SIZE} * ${BODY_LINE_RATIO})`;

/** The line height of a label (the help text of a field), relative to its size. */
const LABEL_LINE_RATIO = 'var(--tl-font-line-height-label)';

/** The height of a bar of the application shell. */
const SHELL_BAR = 'var(--tl-size-shell-bar)';

/** The height of a control: a field, a button, a box with its touch area. */
const CONTROL = 'var(--tl-size-control)';

/** The height of a small control. */
const CONTROL_SM = 'var(--tl-size-control-sm)';

/** The height of a row of a list or a menu. */
const ROW = 'var(--tl-size-row)';

/** The height of a bar: a row of tabs. */
const BAR = 'var(--tl-size-bar)';

/** The distance of the content of a control from its side borders. */
const CONTROL_X = 'var(--tl-space-control-x)';

/** The icon of a control. */
const ICON_MD = 'var(--tl-size-icon-md)';

/** The icon of a small control. */
const ICON_SM = 'var(--tl-size-icon-sm)';

/**
 * Half the difference of the height of the thumb of an MUI switch and its track, the same in each
 * size of the switch (Switch).
 */
const SWITCH_TRACK_INSET = '3px';

/** The padding above and below a line of body text in a control. */
export const TEXT_PAD_BLOCK = `calc((${CONTROL} - ${BODY_LINE_HEIGHT}) / 2)`;

/**
 * The root of a field in a single line, as a selector relative to the root, as specific as the root
 * alone.
 */
const SINGLE_LINE = '&:where(:not(.MuiInputBase-multiline))';

/** The body text of the density. */
const BODY_TEXT: CSSObject = { fontSize: BODY_FONT_SIZE, lineHeight: BODY_LINE_RATIO };

/**
 * The selector of a slot of a component in the compact density, relative to the slot (`&`): the nearest
 * element naming a density names the compact one. An element naming the normal density inside a
 * compact one keeps its components normal. The conditions are in `:where()`, so that the rule has
 * the specificity of the slot alone and a theme's style override for the same selector wins. The
 * selector starts with `*`: the style compiler of emotion (stylis) would join a selector starting
 * with a colon to the slot as a pseudo class of it.
 */
export const COMPACT_SELECTOR = `*:where([${DENSITY_ATTRIBUTE}="${DENSITY_COMPACT}"]) &`
  + `:not(:where([${DENSITY_ATTRIBUTE}="${DENSITY_COMPACT}"] [${DENSITY_ATTRIBUTE}="${DENSITY_NORMAL}"] *))`;

/** The given style for a slot of a component in the compact density (see {@link COMPACT_SELECTOR}). */
export function inCompactDensity(style: CSSObject): CSSObject {
  return { [COMPACT_SELECTOR]: style };
}

/**
 * A box or a radio button as high as the given control, with an icon of the given size in it. A box
 * at the start edge lets its frame stand where the label of its field starts: the touch area and
 * the part of the icon outside the frame (an eighth of the icon) hang over the edge.
 */
function choiceMetrics(control: string, icon: string): CSSObject {
  return {
    padding: `calc((${control} - ${icon}) / 2)`,
    '& .MuiSvgIcon-root': { fontSize: icon },
    '&.PrivateSwitchBase-edgeStart': { marginLeft: `calc((${icon} - ${control}) / 2 - ${icon} / 8)` },
    '&.PrivateSwitchBase-edgeEnd': { marginRight: `calc((${icon} - ${control}) / 2 - ${icon} / 8)` },
  };
}

/** A switch as high as the given control, its thumb as large as the given icon. */
function switchMetrics(control: string, thumb: string): CSSObject {
  return {
    width: `calc(${control} + ${thumb})`,
    height: control,
    padding: `calc((${control} - ${thumb}) / 2 + ${SWITCH_TRACK_INSET})`,
    '& .MuiSwitch-switchBase': { padding: `calc((${control} - ${thumb}) / 2)` },
    '& .MuiSwitch-switchBase.Mui-checked': { transform: `translateX(${thumb})` },
    '& .MuiSwitch-thumb': { width: thumb, height: thumb },
  };
}

/**
 * A square button as high as the given control, with an icon of the given size in it: an icon of MUI
 * and an icon of a font, which takes the size of the text of the button. The button stands within
 * its row: the negative margin of MUI for a button at the edge hangs the padding over the edge, and
 * the button has none.
 */
function iconButtonMetrics(control: string, icon: string): CSSObject {
  return {
    width: control,
    height: control,
    padding: 0,
    fontSize: icon,
    '& .MuiSvgIcon-root': { fontSize: icon },
    '&.MuiIconButton-edgeStart': { marginLeft: 0 },
    '&.MuiIconButton-edgeEnd': { marginRight: 0 },
  };
}

/**
 * The metrics of the MUI components in the compact density, by the name of the component in the
 * theme (`components`) and the slot of it (`styleOverrides`). Each is given in tokens of the design
 * system.
 */
export const COMPACT_METRICS: Readonly<Record<string, Readonly<Record<string, CSSObject>>>> = {
  // A field: text, number, selection, the list of a selection. A text area keeps the height of its
  // lines. The states of the field are on its root (MUI marks no state on the input).
  MuiInputBase: { root: {
    ...BODY_TEXT,
    [`${SINGLE_LINE} .MuiInputBase-input`]: { height: BODY_LINE_HEIGHT },
    [`${SINGLE_LINE} .MuiInputBase-input.MuiSelect-select`]: { minHeight: BODY_LINE_HEIGHT },
  } },
  MuiOutlinedInput: { root: {
    [`${SINGLE_LINE} .MuiOutlinedInput-input`]: { paddingBlock: TEXT_PAD_BLOCK },
    '&:where(:not(.MuiInputBase-multiline, .MuiInputBase-adornedStart)) .MuiOutlinedInput-input': {
      paddingLeft: CONTROL_X,
    },
    '&:where(:not(.MuiInputBase-multiline, .MuiInputBase-adornedEnd)) .MuiOutlinedInput-input:where(:not(.MuiSelect-select))': {
      paddingRight: CONTROL_X,
    },
    '&.MuiInputBase-multiline': { paddingBlock: TEXT_PAD_BLOCK, paddingInline: CONTROL_X },
    '&.MuiInputBase-adornedStart': { paddingLeft: CONTROL_X },
    '&.MuiInputBase-adornedEnd:where(:not(.MuiSelect-root))': { paddingRight: CONTROL_X },
  } },
  // A selection with its values as chips in the field: a chip is a small control, centered in the line.
  MuiAutocomplete: { root: {
    '& .MuiOutlinedInput-root.MuiInputBase-sizeSmall': { paddingTop: 0, paddingBottom: 0, paddingLeft: 0 },
    '& .MuiOutlinedInput-root.MuiInputBase-sizeSmall .MuiAutocomplete-input': {
      paddingBlock: TEXT_PAD_BLOCK, paddingLeft: CONTROL_X,
    },
    '& .MuiAutocomplete-tag': { marginBlock: `calc((${CONTROL} - ${CONTROL_SM}) / 2)`, marginInlineStart: CONTROL_X },
  },
  // The options of the list are rows.
  listbox: { '& .MuiAutocomplete-option': { ...BODY_TEXT, minHeight: ROW, paddingBlock: 0 } } },
  // The field of a date or a time.
  MuiPickersInputBase: { root: {
    ...BODY_TEXT,
    '& .MuiPickersInputBase-sectionsContainer': { paddingBlock: TEXT_PAD_BLOCK, lineHeight: BODY_LINE_RATIO },
    // The segments (day, month, hour, ...) and their text set a line height of their own.
    '& :is(.MuiPickersSectionList-section, .MuiPickersSectionList-sectionContent)': { lineHeight: BODY_LINE_RATIO },
  } },
  MuiPickersOutlinedInput: { root: { paddingInline: CONTROL_X } },
  // A button in a field (open the calendar, clear) is a small control, within the border of the field.
  MuiInputAdornment: { root: { '& .MuiIconButton-root': iconButtonMetrics(CONTROL_SM, ICON_SM) } },
  // The label of a field, of a box or a radio button. The help text of a field keeps the size of MUI,
  // the size of a label, and takes the line height of a label.
  MuiFormLabel: { root: BODY_TEXT },
  MuiFormHelperText: { root: { lineHeight: LABEL_LINE_RATIO } },
  MuiFormControlLabel: { root: {
    marginLeft: `calc((${ICON_MD} - ${CONTROL}) / 2 - ${ICON_MD} / 8)`,
    '&.MuiFormControlLabel-labelPlacementStart': { marginLeft: 0, marginRight: `calc((${ICON_MD} - ${CONTROL}) / 2 - ${ICON_MD} / 8)` },
    '& .MuiFormControlLabel-label': BODY_TEXT,
  } },
  // Buttons.
  MuiButton: { root: {
    ...BODY_TEXT,
    minHeight: CONTROL,
    paddingBlock: 0,
    paddingInline: CONTROL_X,
    '&.MuiButton-sizeSmall': { minHeight: CONTROL_SM },
  } },
  MuiIconButton: { root: {
    ...iconButtonMetrics(CONTROL, ICON_MD),
    '&.MuiIconButton-sizeSmall': iconButtonMetrics(CONTROL_SM, ICON_SM),
  } },
  MuiToggleButton: { root: {
    ...BODY_TEXT,
    height: CONTROL,
    paddingBlock: 0,
    paddingInline: CONTROL_X,
    '&.MuiToggleButton-sizeSmall': { height: CONTROL_SM },
  } },
  // Boxes, radio buttons and switches.
  MuiCheckbox: { root: { ...choiceMetrics(CONTROL, ICON_MD), '&.MuiCheckbox-sizeSmall': choiceMetrics(CONTROL_SM, ICON_SM) } },
  MuiRadio: { root: { ...choiceMetrics(CONTROL, ICON_MD), '&.MuiRadio-sizeSmall': choiceMetrics(CONTROL_SM, ICON_SM) } },
  MuiSwitch: { root: { ...switchMetrics(CONTROL, ICON_SM), '&.MuiSwitch-sizeSmall': switchMetrics(CONTROL_SM, ICON_SM) } },
  // A row of tabs is a bar.
  MuiTabs: { root: { minHeight: BAR } },
  MuiTab: { root: { ...BODY_TEXT, minHeight: BAR, paddingBlock: 0 } },
  // The entries of a menu and of a list are rows.
  MuiMenuItem: { root: { ...BODY_TEXT, minHeight: ROW, paddingBlock: 0 } },
  MuiListItemButton: { root: { ...BODY_TEXT, minHeight: ROW, paddingBlock: 0 } },
  MuiListItemText: { root: { marginBlock: 0, '& .MuiListItemText-primary': BODY_TEXT } },
  // The text of a value: a table cell, a tree node, a value in a form.
  MuiTypography: { root: { '&.MuiTypography-body2': BODY_TEXT } },
  // The bar of the application shell; an avatar in a button (the account) is a small control in it.
  // The size attribute stands twice: the size of the avatar (avatarRootStyle) is keyed by it.
  MuiAppBar: { root: { '& .MuiToolbar-root': { minHeight: SHELL_BAR } } },
  MuiAvatar: { root: { '&[data-size][data-size]:where(.MuiButtonBase-root *)': { width: CONTROL_SM, height: CONTROL_SM } } },
  // A chip is a control, small in its small size; its label keeps its size.
  MuiChip: { root: { height: CONTROL, '&.MuiChip-sizeSmall': { height: CONTROL_SM } } },
};

/** The part of the theme options of a component the {@link COMPACT_METRICS} go into. */
type ComponentOptions = { styleOverrides?: Record<string, unknown> } & Record<string, unknown>;

/**
 * The options of the application's theme with the {@link COMPACT_METRICS} in front of the
 * `styleOverrides` of each slot: MUI resolves an array of styles in its order, so a style the theme
 * gives a slot for the same selector ({@link COMPACT_SELECTOR}) follows the metrics and wins.
 */
export function withCompactMetrics(options: ThemeOptions): ThemeOptions {
  const components: Record<string, unknown> = { ...options.components };
  for (const [name, slots] of Object.entries(COMPACT_METRICS)) {
    const component = components[name] as ComponentOptions | undefined;
    const overrides: Record<string, unknown> = { ...component?.styleOverrides };
    for (const [slot, metrics] of Object.entries(slots)) {
      const existing = overrides[slot];
      const compact = inCompactDensity(metrics);
      overrides[slot] = existing === undefined ? compact : [compact, ...(Array.isArray(existing) ? existing : [existing])];
    }
    components[name] = { ...component, styleOverrides: overrides };
  }
  return { ...options, components: components as ThemeOptions['components'] };
}
