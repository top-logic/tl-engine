import type React from 'react';
import type { ComponentType } from 'react';
import type { ButtonAppearance } from './button-defaults';
import { menuItemProps } from './button-defaults';
import type { BadgeJson, ButtonStateJson } from '../state/control-state';
import type { ReorderItemProps } from './list-reorder';
import type { PopoverPlacement } from './popover';
import type { SurfaceLevel } from './surface';
import { TOOLTIP_ATTR, TOOLTIP_WHEN_ATTR, WHEN_TRUNCATED } from './tooltip-host';
import { ariaKeyShortcuts, formatGesture } from './gesture-format';
import { COVER_ATTR } from './interactive';

// The parts (atoms) of the React UI: the presentational elements the controls draw themselves with
// - a button, the trigger of a menu, the toggle disclosing content, a checkbox, a text box, the value
// of a field, a chip, a badge, a divider, a placeholder for loading content, a progress bar, a spinner,
// a list to pick from, a button copying a text, the days of a month, the bands of a time of day, the frame
// of a card. A part has a typed props contract and no server state: the control maps its state to the
// props of the part, sends its commands and handles keyboard bindings and navigation, and the part only
// draws. The controls bundle registers a default for every part (registerPart); a customer component
// library replaces a part (replacePart) and so changes how the part looks wherever a control draws it -
// as a control of its own, in a toolbar or in a table.
//
// A part is added by a props interface, an entry in PartProps, a default registered by the controls
// bundle and, where a library draws it, an adapter of that library.
//
// A site places a part through an element of its own around it or through its container (a flex or
// grid row giving the part its track), never through the className of the part: an implementation
// styles the root of the part itself, and the rules of a component library win against the
// stylesheets of TopLogic (cascade layers `tl, mui`), so margin, width, flex, position or display
// set through the className would be lost. The className of a part only marks it. The part Card is
// the exception: it is the root of the control it frames and leaves the layout to the classes of the
// control (CardPartProps).

/**
 * Attributes a part passes on to the element it draws as they are: the `aria-*` attributes naming
 * or describing the element where the props of the part do not, and `data-*` attributes another
 * component finds the element by. They are set after the attributes the part derives from its
 * props, so a tooltip declaration ({@link TOOLTIP_ATTR}) given here replaces the tooltip the part
 * would show, e.g. with rich content the server holds.
 */
export interface PartAttributes {
  [attribute: `aria-${string}`]: string | number | boolean | undefined;
  [attribute: `data-${string}`]: string | number | boolean | undefined;
}

/**
 * The ref of a part: receives the element the part draws. A callback or a ref object, as React
 * takes them, stated without the types of React, so that an adapter module type-checking against
 * its own React types passes it to the components of its library.
 */
export type PartRef<T> = ((instance: T | null) => void) | { current: T | null } | null;

/**
 * What a button part shows of its {@link ButtonPartProps.image} and its
 * {@link ButtonPartProps.label}: the display mode a button control resolves from its state and its
 * container.
 */
export type ButtonDisplay = ButtonStateJson.DisplayMode;

/**
 * The props of the part {@link PartProps.Button}: a button, or an entry of a menu.
 *
 * <p>All values are resolved: the control has already applied the defaults of its container
 * ({@link ButtonAppearance} `menu-item` inside a menu, `icon-only` in a compact toolbar), so the
 * part draws exactly what it is given.</p>
 *
 * <p>A button with {@link checked} is a toggle: it always has a pressed state. Outside a menu it is
 * marked pressed while checked, inside a menu it is a checkbox entry. A button with {@link active}
 * is the alternative in force (e.g. the active theme): outside a menu it is marked pressed, inside
 * a menu it is the current entry.</p>
 *
 * <p>A button with {@link href} is a link: pressing it navigates to the address, as a link does,
 * so the button is drawn as an anchor with the look of a button.</p>
 *
 * <p>{@link buttonPartAttributes} gives the attributes every implementation sets on its element:
 * the accessible name, the pressed, current or checked state, the role and roving tabindex of a
 * menu entry, the tooltip. {@link buttonLinkAttributes} gives the attributes of the anchor of a
 * link.</p>
 */
export interface ButtonPartProps extends PartAttributes {
  /** The ID of the drawn element. */
  id?: string;

  /**
   * Receives the drawn element, e.g. as anchor of a popover: the button, or the anchor of a link
   * ({@link href}).
   */
  ref?: PartRef<HTMLElement>;

  /**
   * The address the button navigates to. A button with an address is a link, drawn as an anchor
   * with the look of the button. A disabled link has no address and is marked `aria-disabled`.
   */
  href?: string;

  /**
   * The browsing context a link ({@link href}) opens its address in, e.g. `_blank` for a window
   * of its own; absent: the current one. A link into a window of its own gets no access to the
   * page that opened it (`rel="noopener noreferrer"`).
   */
  target?: string;

  /**
   * The label. It is the accessible name of the button, also when the button does not show it,
   * and its tooltip wherever the button does not read it out.
   */
  label?: string;

  /** The icon, a theme image in its encoded form (see `ThemeIcon`); absent: none. */
  image?: string;

  /**
   * Whether the button covers a display drawn by the control around it: it draws neither label nor
   * icon nor a surface of its own, and fills the positioned element it stands in
   * (`position: absolute`, all insets 0), so that a press anywhere on the display presses it. The
   * display names no tooltip of the button: only an explicit {@link tooltip} is shown.
   */
  cover?: boolean;

  /**
   * What the button shows. A button without {@link image} shows its label in every mode. Inside a
   * menu, an entry with an icon shows icon and label.
   */
  display: ButtonDisplay;

  /** How the button is drawn; `menu-item` draws an entry of the menu around it. */
  appearance: ButtonAppearance;

  /** Whether the button triggers a destructive action. A `link` shows no tone. */
  danger?: boolean;

  /** Whether the button is drawn small; applies to a button showing its icon alone. */
  small?: boolean;

  /** Whether the button stands for the alternative currently in force. */
  active?: boolean;

  /** The pressed state of a toggle; absent for a button that is no toggle. */
  checked?: boolean;

  /** Inside a menu: the toggle is one alternative of a choice ({@link ButtonDefaultsValue.radio}), a radio entry. */
  radio?: boolean;

  /** Whether the button cannot be pressed. */
  disabled?: boolean;

  /**
   * Whether the button is busy with what it started, e.g. an upload: it cannot be pressed meanwhile,
   * but keeps the focus, which a disabled button would lose to the page. Read as `aria-disabled` and
   * `aria-busy`; a press is not passed to {@link onClick}.
   */
  busy?: boolean;

  /**
   * The tab index of the button; `-1` keeps it out of the tab order, e.g. the remove button of a
   * chip in a field that offers removal by its own keys. Absent: the button is in the tab order.
   */
  tabIndex?: number;

  /**
   * An explicit tooltip, shown whatever the button shows. Absent: the label is the tooltip wherever
   * the button does not read it out.
   */
  tooltip?: string;

  /**
   * The key that triggers the button, as written in a binding (`F2`, `Ctrl+S`, `ENTER`; see
   * {@link formatGesture}). It is announced as `aria-keyshortcuts` (see
   * {@link buttonPartAttributes}); absent: none.
   */
  keyGesture?: string;

  /**
   * Whether the button shows its {@link keyGesture} to the user: at the end of its tooltip, which is
   * then always shown, and in a menu entry (appearance `menu-item`) at the right of the label
   * instead. A key the button gets by convention (Enter for the default button of a dialog) is not
   * shown.
   */
  keyHint?: boolean;

  /**
   * The badge of the button, drawn through the part `Badge`: after the label, over the corner of
   * the icon of a button showing its icon alone. It is part of the accessible name of the button
   * (see {@link buttonPartAttributes}). Absent or `null`: none.
   */
  badge?: Partial<BadgeJson> | null;

  /**
   * Classes added to the drawn element. They mark the part and carry no layout: the element
   * around the part places it.
   */
  className?: string;

  /** Called when the button is pressed. */
  onClick?: (event: React.MouseEvent<HTMLElement>) => void;

  /** Called when a mouse button goes down on the button, e.g. to keep the focus where it is. */
  onMouseDown?: (event: React.MouseEvent<HTMLElement>) => void;

  /** Called when a pointer goes down on the button, e.g. to arm the drag of the item it is the handle of. */
  onPointerDown?: (event: React.PointerEvent<HTMLElement>) => void;

  /** Called for a key pressed on the focused button, e.g. to move the item it is the handle of. */
  onKeyDown?: (event: React.KeyboardEvent<HTMLElement>) => void;
}

/**
 * The kind of surface a {@link MenuTriggerPartProps menu trigger} opens, the value of its
 * `aria-haspopup`: a menu, a list of options to choose from (`listbox`), a tree, a grid, or a
 * dialog-like surface of arbitrary content (`dialog`), e.g. a popover.
 */
export type MenuTriggerPopup = 'menu' | 'listbox' | 'tree' | 'grid' | 'dialog';

/**
 * The props of the part {@link PartProps.MenuTrigger}: the button that opens a menu or another
 * surface anchored to it.
 *
 * <p>Its content is, in this order of precedence: the given {@link children}; the {@link icon}
 * alone, with the label as accessible name and tooltip; or the {@link label} followed by a chevron
 * pointing at the surface. Every implementation marks the trigger with the kind of surface it opens
 * ({@link haspopup}, `aria-haspopup`) and whether that surface is open ({@link expanded},
 * `aria-expanded`).</p>
 */
export interface MenuTriggerPartProps extends PartAttributes {
  /** The ID of the drawn element. */
  id?: string;

  /** Receives the drawn element, the anchor of the surface and the inside of its outside press. */
  ref?: PartRef<HTMLButtonElement>;

  /** How the trigger is drawn, like the buttons beside it. */
  appearance: ButtonAppearance;

  /** Whether the surface of the trigger is open. */
  expanded: boolean;

  /** The kind of surface the trigger opens, `menu` if not given. */
  haspopup?: MenuTriggerPopup;

  /** The label; the accessible name of an icon-only trigger. */
  label?: string;

  /** The icon of an icon-only trigger, a theme image in its encoded form (see `ThemeIcon`). */
  icon?: string;

  /** Whether the trigger is drawn small; applies to a trigger showing its icon alone, like the part `Button`. */
  small?: boolean;

  /** Free content of the trigger, drawn instead of label and icon. */
  children?: React.ReactNode;

  /**
   * Classes added to the drawn element. They mark the part and carry no layout: the element
   * around the part places it.
   */
  className?: string;

  /** Inline style of the drawn element. */
  style?: React.CSSProperties;

  /** Called when the trigger is pressed. */
  onClick?: (event: React.MouseEvent<HTMLElement>) => void;

  /** Called when a mouse button goes down on the trigger, e.g. to keep the focus where it is. */
  onMouseDown?: (event: React.MouseEvent<HTMLElement>) => void;
}

/**
 * The direction the content of a {@link DisclosureTogglePartProps disclosure toggle} extends in
 * from the toggle when it is shown:
 *
 * <ul>
 * <li>`below`: the content opens below the toggle - a section, a node of a tree, a row of a tree
 *     table. The chevron points to the end of the line while the content is hidden, and down
 *     while it is shown.</li>
 * <li>`end`: the content opens toward the end of the line - a sidebar extending into the page.
 *     The chevron points to the end while the content is hidden, and back to the start while it is
 *     shown.</li>
 * </ul>
 */
export type DisclosureDirection = 'below' | 'end';

/**
 * The props of the part {@link PartProps.DisclosureToggle}: the button that shows or hides content
 * belonging to it - the body of a section, the children of a node in a tree, a sidebar.
 *
 * <p>The toggle shows a chevron pointing where the content opens ({@link opens}) and is named by its
 * {@link label}, which is also its tooltip. Every implementation marks whether the content is shown
 * ({@link expanded}, `aria-expanded`); the element holding the content is named by `aria-controls`
 * where the control has one.</p>
 */
export interface DisclosureTogglePartProps extends PartAttributes {
  /** The ID of the drawn element. */
  id?: string;

  /** Receives the drawn element. */
  ref?: PartRef<HTMLButtonElement>;

  /** Whether the content of the toggle is shown. */
  expanded: boolean;

  /**
   * The accessible name and tooltip of the toggle: what pressing it does, e.g. "Expand" or
   * "Collapse".
   */
  label: string;

  /** Where the content opens from the toggle; absent: `below`. */
  opens?: DisclosureDirection;

  /** Whether the toggle cannot be pressed. */
  disabled?: boolean;

  /**
   * The tab index of the toggle; `-1` keeps it out of the tab order, e.g. in a tree, which handles
   * the keyboard for its nodes itself. Absent: the toggle is in the tab order.
   */
  tabIndex?: number;

  /**
   * Classes added to the drawn element. They mark the part and carry no layout: the element
   * around the part places it.
   */
  className?: string;

  /** Called when the toggle is pressed. */
  onClick?: (event: React.MouseEvent<HTMLElement>) => void;

  /**
   * Called when a mouse button goes down on the toggle, e.g. to keep the focus on the tree it
   * belongs to.
   */
  onMouseDown?: (event: React.MouseEvent<HTMLElement>) => void;
}

/**
 * The shape of a {@link CheckboxPartProps checkbox}:
 *
 * <ul>
 * <li>`checkbox`: a box that is ticked;</li>
 * <li>`switch`: a toggle sliding between its two states, with the role `switch`. A switch has no
 *     indeterminate state.</li>
 * </ul>
 */
export type CheckboxDisplay = 'checkbox' | 'switch';

/**
 * The state of the value an input part ({@link CheckboxPartProps checkbox},
 * {@link TextInputPartProps text box}) stands for, as the checks of its form field judge it:
 *
 * <ul>
 * <li>`error`: the value is invalid; the input is marked `aria-invalid`.</li>
 * <li>`warning`: the value is questionable without being invalid.</li>
 * </ul>
 */
export type FieldValidation = 'error' | 'warning';

/**
 * The props of the part {@link PartProps.Checkbox}: a box that is ticked, or a switch that is
 * flipped - the input of a boolean field, the selection of a row, the choice whether a column is
 * shown.
 *
 * <p>The checkbox is controlled: it shows {@link checked} and {@link indeterminate} as given, and a
 * press asks for the new state through {@link onChange}; it shows the new state only once the
 * control passes it.</p>
 *
 * <p>Every implementation draws an indeterminate box as indeterminate and states the mixed state to
 * assistive technology - a native checkbox through its `indeterminate` property, an input that does
 * not carry it by `aria-checked="mixed"` -, marks a read-only box `aria-readonly`, an invalid one `aria-invalid` and a
 * required one `aria-required`, and puts {@link id}, {@link ref}, {@link name}, {@link tabIndex} and
 * the passed-through attributes on the focusable input. A checkbox without {@link label} is named by
 * the control: by an `aria-label`, or by `aria-labelledby` naming the label of its form field.</p>
 */
export interface CheckboxPartProps extends PartAttributes {
  /** The ID of the input. */
  id?: string;

  /** Receives the input. */
  ref?: PartRef<HTMLInputElement>;

  /** Whether the box is ticked, the switch on. */
  checked: boolean;

  /**
   * Whether the box shows that it is neither ticked nor clear: the "no value" of a tri-state field,
   * the selection of some of the rows of a table. It is drawn instead of {@link checked}. Ignored
   * for a switch.
   */
  indeterminate?: boolean;

  /**
   * Whether a ticked or {@link indeterminate} box is drawn outlined: its mark (tick or dash) and its
   * border in the colour of a ticked box, without the fill. A box so carries two facts at once, one
   * by its mark and one by its fill, e.g. whether a row of a tree is selected itself and whether
   * every row below it is. A clear box looks the same either way. Ignored for a switch.
   */
  outlined?: boolean;

  /** The shape; absent: `checkbox`. */
  display?: CheckboxDisplay;

  /**
   * The label shown beside the box: a text, or content such as the icon and text of an option. It
   * names the box, and pressing it presses the box. Absent: the box is drawn alone.
   */
  label?: React.ReactNode;

  /** Whether the box is drawn small, e.g. in the narrow selection column of a table. */
  small?: boolean;

  /**
   * Whether a box drawn without {@link label} starts at the start edge of the space it is given, in
   * line with the content above and below it, e.g. the box of a boolean field below its label. A
   * library drawing a padded touch area around the box lets that padding hang over the start edge.
   * A box with a label is always drawn so.
   */
  alignStart?: boolean;

  /** Whether the checkbox cannot be pressed; it is drawn inactive. */
  disabled?: boolean;

  /**
   * Whether the checkbox shows its state only: it is drawn as an active one, but a press changes
   * nothing and calls no {@link onChange}.
   */
  readOnly?: boolean;

  /** Whether the value is required. */
  required?: boolean;

  /** The state of the value; absent: valid. */
  validation?: FieldValidation;

  /** The name of the input. */
  name?: string;

  /**
   * The tab index of the input; `-1` keeps it out of the tab order, e.g. in the row of a table,
   * which handles the keyboard for its rows itself. Absent: the input is in the tab order.
   */
  tabIndex?: number;

  /**
   * Classes added to the outermost drawn element: the label around the box, else the box. They
   * mark the part and carry no layout: the element around the part places it.
   */
  className?: string;

  /**
   * Called when the checkbox is pressed, with the state it asks for: the opposite of
   * {@link checked}, `true` for an indeterminate box. Not called while {@link disabled} or
   * {@link readOnly}.
   */
  onChange?: (checked: boolean) => void;
}

/**
 * What a {@link TextInputPartProps text box} holds, the `type` of a single-line input: plain
 * `text`, a `search` term, a web address (`url`), an e-mail address (`email`), a telephone number
 * (`tel`), a `password`, which the box masks, or a `number`, which the browser restricts to what it
 * reads as a number.
 */
export type TextInputType = 'text' | 'search' | 'url' | 'email' | 'tel' | 'password' | 'number';

/**
 * The on-screen keyboard a {@link TextInputPartProps text box} asks for, the `inputmode` of the
 * input.
 */
export type TextInputMode = 'text' | 'numeric' | 'decimal' | 'search' | 'email' | 'tel' | 'url' | 'none';

/**
 * The props of the part {@link PartProps.TextInput}: a box text is typed into - the input of a text,
 * password or number field, the search of a table, the filter of a list.
 *
 * <p>The box is controlled: it shows {@link value} as given, and each keystroke reports the text
 * typed through {@link onChange}; it shows the new text only once the control passes it.</p>
 *
 * <p>A single-line box may show an {@link icon} ahead of the text - the magnifier of a search.
 * Every box may show an {@link action} at its end - the button emptying it, the link opening what
 * it holds. The box keeps the input in place while icon and action come and go, so that typing
 * keeps the focus.</p>
 *
 * <p>Every implementation marks an invalid box `aria-invalid` and a required one
 * `aria-required`, and puts {@link id}, {@link ref}, {@link role}, {@link name}, the key, focus
 * and blur handlers and the passed-through attributes on the input. The box has no label of its own: the
 * control names it, by an `aria-label`, or by `aria-labelledby` naming the label of its form
 * field.</p>
 */
export interface TextInputPartProps extends PartAttributes {
  /** The ID of the input. */
  id?: string;

  /**
   * Receives the input, e.g. to give it the focus, or to read and place the caret
   * (`selectionStart`, `setSelectionRange`).
   */
  ref?: PartRef<HTMLInputElement | HTMLTextAreaElement>;

  /**
   * The role of the input: `combobox` for a box controlling a list of suggestions (part
   * {@link PartProps.Listbox}), which the passed-through `aria-autocomplete`, `aria-expanded`,
   * `aria-controls` and `aria-activedescendant` attributes describe. Absent: the native role of
   * the input.
   */
  role?: 'combobox';

  /** The text shown. */
  value: string;

  /** What the box holds; absent: `text`. Ignored for a multi-line box. */
  type?: TextInputType;

  /** The on-screen keyboard the input asks for; absent: the one of the {@link type}. */
  inputMode?: TextInputMode;

  /** The text shown while the box is empty. */
  placeholder?: string;

  /** Whether the box is a text area of several lines, in which Enter is part of the text. */
  multiline?: boolean;

  /** The number of visible lines of a {@link multiline} box; absent: 3. */
  rows?: number;

  /**
   * Whether a {@link multiline} box shows its text as it is written: in a font of fixed width, each
   * line without wrapping it, a line wider than the box scrolling horizontally. Ignored for a
   * single-line box.
   */
  preformatted?: boolean;

  /**
   * The icon shown inside a single-line box ahead of the text, a theme image in its encoded form
   * (see `ThemeIcon`); absent: none. It is decoration, hidden from assistive technology.
   */
  icon?: string;

  /**
   * The action at the end of the box, inside its frame - in a {@link multiline} box at the end of
   * its first line: a part `Button` drawn `icon-only`, `ghost` and `small`, e.g. the button emptying
   * the box. Two such buttons in a fragment stand side by side. It replaces the browser's own clear
   * button of a `search` box, which the box then does not show. Absent: none.
   */
  action?: React.ReactNode;

  /**
   * A text standing after the value of a single-line box, e.g. the unit of a number (`min` in
   * `120 min`); absent: none. It is no part of the value: it cannot be typed or selected with the
   * text, and the input does not hold it. Ignored for a multi-line box.
   */
  suffix?: string;

  /** Whether the box cannot be edited; it is drawn inactive. */
  disabled?: boolean;

  /** Whether the text can be selected and copied but not edited. */
  readOnly?: boolean;

  /** Whether a value is required. */
  required?: boolean;

  /** The state of the value; absent: valid. */
  validation?: FieldValidation;

  /** The tooltip of the input, e.g. the message of an invalid value; absent: none. */
  tooltip?: string;

  /** Whether the input takes the focus when it is drawn. */
  autoFocus?: boolean;

  /** The name of the input. */
  name?: string;

  /** The maximum number of characters the box takes. */
  maxLength?: number;

  /** The least value of a `number` box. */
  min?: number;

  /** The greatest value of a `number` box. */
  max?: number;

  /**
   * Classes added to the outermost drawn element. They mark the part and carry no layout: the
   * element around the part places it.
   */
  className?: string;

  /**
   * Called with the text of the box after each change. Not called while {@link disabled} or
   * {@link readOnly}.
   */
  onChange?: (value: string) => void;

  /**
   * Called for a key pressed in the box, with the event of the input, e.g. to finish an edit with
   * Enter or to move through a list with the arrow keys. In a multi-line box, where Enter is part of
   * the text, a handler that does not prevent the default action of the key lets it type.
   */
  onKeyDown?: (event: React.KeyboardEvent<HTMLInputElement | HTMLTextAreaElement>) => void;

  /** Called when the input takes the focus. */
  onFocus?: (event: React.FocusEvent<HTMLElement>) => void;

  /** Called when the input loses the focus. */
  onBlur?: (event: React.FocusEvent<HTMLElement>) => void;
}

/**
 * The props of the part {@link PartProps.FieldValue}: the value of a form field that is not
 * editable, shown as text instead of an input - the text of a text or number field, the mask of a
 * password, the label of the chosen option, the written date, the label of a slider's value.
 *
 * <p>A single-line value stays on one line and ends with an ellipsis where it is cut off. A
 * {@link multiline} value keeps its line breaks; an empty line keeps its height. A value with an
 * {@link href} is a link opening the address in a window of its own, which gets no access to the
 * page that opened it - or, with {@link sameWindow}, in the window of the page. An empty text shows
 * nothing: the value has none. A value the model gives a color role ({@link colorRole}) is drawn as
 * a pill of that role, where it has a text.</p>
 *
 * <p>The value sets no type of its own: it takes the type of the place it stands in - the input
 * area of a form field, the body of a table, the cells of a group row.</p>
 *
 * <p>Every implementation puts {@link id}, {@link className} and the passed-through attributes on
 * its outermost element.</p>
 */
export interface FieldValuePartProps extends PartAttributes {
  /** The ID of the drawn element, the control ID of the field. */
  id?: string;

  /** The value as text. */
  text: string;

  /**
   * The address the value points at; absent: the value is no link. Ignored for a multi-line
   * value.
   */
  href?: string;

  /**
   * Whether a value with an {@link href} opens the address in the window of the page instead of a
   * window of its own. Only an address of a page (`http`, `https`) opens in a window of its own: an
   * e-mail to write or a number to call is handed to another application.
   */
  sameWindow?: boolean;

  /** Whether the text is shown with its line breaks. */
  multiline?: boolean;

  /**
   * A text standing after a non-empty value, e.g. the unit of a number (`min` in `120 min`); absent:
   * none. Ignored for a multi-line value.
   */
  suffix?: string;

  /**
   * Whether a {@link multiline} value shows its text as it is written: in a font of fixed width,
   * each line without wrapping it, a line wider than the value scrolling horizontally. Ignored for
   * a single-line value.
   */
  preformatted?: boolean;

  /**
   * Whether every invisible character of the text is named where it stands (`VisibleText`), so that
   * a text from outside the application cannot hide anything. A value of a {@link colorRole} is
   * shown as it is.
   */
  markInvisible?: boolean;

  /**
   * The icon shown ahead of the text, a theme image in its encoded form (see `ThemeIcon`), e.g. the
   * image of a chosen option; absent: none. Ignored for a multi-line value.
   */
  icon?: string;

  /**
   * Called when the value is pressed; the value is then a link that leads somewhere within the
   * application, e.g. to the place the chosen object is displayed at. A double click calls it once.
   * Ignored for a value with an {@link href} and for a multi-line value.
   */
  onClick?: (event: React.MouseEvent<HTMLElement>) => void;

  /** The color role of the value; absent or `neutral`: plain. Ignored for a multi-line value. */
  colorRole?: ColorRole;

  /**
   * The action offered for a multi-line value, e.g. the part `CopyButton` copying it. It stands at
   * the top end of the value, beside the text, which keeps room for it, so that it never covers a
   * line. Absent: none. Ignored for a single-line value.
   */
  action?: React.ReactNode;

  /**
   * Classes added to the drawn element. They mark the part and carry no layout: the element
   * around the part places it.
   */
  className?: string;
}

/**
 * The color role of a value ({@link ChipPartProps chip}, {@link FieldValuePartProps read-only value}),
 * from a closed list: `neutral`; `brand`; the
 * meanings `error`, `warning`, `success` and `info`; and the categories without meaning
 * `category-1` to `category-8`. The role a model gives a value arrives by this name; how a role
 * looks is up to the implementation.
 */
export type ColorRole = 'neutral' | 'brand' | 'error' | 'warning' | 'success' | 'info'
  | 'category-1' | 'category-2' | 'category-3' | 'category-4'
  | 'category-5' | 'category-6' | 'category-7' | 'category-8';

/**
 * The props of the part {@link PartProps.Chip}: a compact, rounded value - a value the model gives
 * a color role, the chosen value of a field choosing several, an option that is switched on and off,
 * a named filter of a table, an attached file.
 *
 * <p>A chip comes in these forms, which combine:</p>
 * <ul>
 * <li>A chip with neither {@link pressed} nor {@link onClick} only shows its value.</li>
 * <li>A chip with {@link pressed} is a toggle: it is a button marked `aria-pressed`, drawn as
 *     switched on while pressed.</li>
 * <li>A chip with {@link onClick} and without {@link pressed} is a button running an action, e.g.
 *     downloading the file it stands for.</li>
 * <li>A chip with {@link onRemove} offers to remove its value, named by {@link removeLabel}.</li>
 * <li>A chip with a {@link handle} can be dragged by it to another place in its list, e.g. a chosen
 *     value of a field keeping its values in order; {@link dragSource} makes the chip the element
 *     that is dragged.</li>
 * </ul>
 *
 * <p>Every implementation puts {@link id}, {@link ref}, {@link className} and the passed-through
 * attributes on its outermost element.</p>
 */
export interface ChipPartProps extends PartAttributes {
  /** The ID of the drawn element. */
  id?: string;

  /** Receives the outermost drawn element. */
  ref?: PartRef<HTMLElement>;

  /**
   * The label: a text, or content such as the label of an option with the part matching a search
   * set off.
   */
  label: React.ReactNode;

  /**
   * A second, less prominent text after the label, e.g. the size of a file; absent: none.
   */
  detail?: string;

  /** The icon ahead of the label, a theme image in its encoded form (see `ThemeIcon`); absent: none. */
  icon?: string;

  /** The color role; absent: none, the chip is drawn in the plain look of its form. */
  colorRole?: ColorRole;

  /** The state of a toggle; absent for a chip that is no toggle. */
  pressed?: boolean;

  /**
   * The state of the value of the field a toggle belongs to, as the checks of the field judge it;
   * absent: valid.
   */
  validation?: FieldValidation;

  /** Whether the chip cannot be pressed and its value cannot be removed. */
  disabled?: boolean;

  /**
   * The tab index of what takes the focus in the chip - the chip, or its toggle and its remove
   * button; `-1` keeps them out of the tab order, e.g. the chosen values of a field whose own keys
   * move between and remove them. Absent: they are in the tab order.
   */
  tabIndex?: number;

  /** The tooltip; absent: none. */
  tooltip?: string;

  /**
   * Classes added to the outermost drawn element. They mark the part and carry no layout: the
   * element around the part places it.
   */
  className?: string;

  /**
   * The handle the chip is dragged by, drawn inside the chip ahead of its label: a part `Button`
   * drawn `icon-only`, `ghost` and `small`, carrying the keyboard reordering. Absent: none.
   */
  handle?: React.ReactNode;

  /**
   * Makes the outermost drawn element the element dragged when the chip is reordered by its
   * {@link handle}: its `draggable` and drag handlers, as the list reordering hands them out.
   */
  dragSource?: ReorderItemProps;

  /** Called when a toggle or a chip running an action is pressed. */
  onClick?: (event: React.MouseEvent<HTMLElement>) => void;

  /**
   * Called when the value of the chip is to be removed: by a press of the remove button, or, where
   * the implementation offers it, by a key. Absent: the value cannot be removed.
   */
  onRemove?: (event: React.SyntheticEvent<HTMLElement>) => void;

  /**
   * The accessible name and tooltip of the means removing the value, e.g. "Remove Alpha"; required
   * with {@link onRemove}.
   */
  removeLabel?: string;
}

/**
 * The props of the part {@link PartProps.Badge}: a small marker carrying a count or a short status
 * beside an icon or a label, e.g. the number of new entries behind an item of the navigation, or a
 * {@link dot} marking it without counting.
 *
 * <p>A badge carries digits or an abbreviation only; a text belongs in a {@link ChipPartProps chip}.
 * Where it stands - beside a label or over the corner of an icon - is up to the element around
 * it, e.g. an element of its own over the corner of the icon. Every implementation draws the badge
 * in its {@link colorRole}, makes a badge with a {@link label} an image named by that label
 * (`role="img"`, `aria-label`), and puts {@link id}, {@link className} and the passed-through
 * attributes on its outermost element. {@link badgePartProps} derives the props from the state of a
 * badge.</p>
 */
export interface BadgePartProps extends PartAttributes {
  /** The ID of the drawn element. */
  id?: string;

  /** What the badge shows: a count, or a short status. Absent for a {@link dot}. */
  content?: string;

  /** Whether the badge is a dot without content. */
  dot?: boolean;

  /** The color role of the badge. Absent: `brand`. */
  colorRole?: BadgeJson.Role;

  /**
   * The accessible name of a badge that is not read as text of the element around it: a dot, or a
   * badge standing alone at an icon. Given, the badge is an image named by it. Absent: the content
   * is plain text of the element around the badge.
   */
  label?: string;

  /**
   * Classes added to the outermost drawn element. They mark the part and carry no layout: the
   * element around the part places it.
   */
  className?: string;
}

/**
 * The props of the part `Badge` showing the given state of a badge.
 *
 * <p>Beside a visible label (a button, a tab, an entry of the navigation) the badge is read with
 * that label: a plain count is text, a count with a {@link BadgeJson.label} and a dot are an image
 * named by the {@link badgeName name of the badge}. A badge standing alone - over the corner of an
 * icon or an avatar - is hidden from assistive technology: the element it stands at is named by its
 * label and the badge ({@link labelWithBadge}).</p>
 *
 * @param badge The state of the badge.
 * @param alone Whether the badge stands alone at an element that is named by {@link labelWithBadge}.
 */
export function badgePartProps(badge: Partial<BadgeJson>, alone: boolean): BadgePartProps {
  const dot = badge.dot === true;
  const props: BadgePartProps = {
    content: dot ? undefined : badge.content,
    dot: dot || undefined,
    colorRole: badge.role,
  };
  if (alone) {
    props['aria-hidden'] = true;
  } else if (dot || badge.label) {
    props.label = badgeName(badge);
  }
  return props;
}

/**
 * The name of the given badge for assistive technology: of a dot its label; of a count its content,
 * after its label where it has one ("New entries: 3").
 */
export function badgeName(badge: Partial<BadgeJson>): string | undefined {
  if (badge.dot === true) {
    return badge.label;
  }
  if (badge.label && badge.content) {
    return badge.label + ': ' + badge.content;
  }
  return badge.label ?? badge.content;
}

/**
 * The accessible name of an element that is named by the given label and carries the given badge:
 * the label followed by the {@link badgeName name of the badge}.
 *
 * @param label The label of the element.
 * @param badge The badge of the element; absent or `null`: the label alone.
 */
export function labelWithBadge(label: string | undefined, badge: Partial<BadgeJson> | null | undefined): string | undefined {
  const name = badge ? badgeName(badge) : undefined;
  if (!name) {
    return label;
  }
  return label ? label + ', ' + name : name;
}

/**
 * The diameter of an {@link AvatarPartProps avatar}, chosen by where it stands: `small` in a table
 * cell or a row, `medium` beside text and in lists, `large` in the header of a detail view,
 * `x-large` where the picture is the content.
 */
export type AvatarSize = 'small' | 'medium' | 'large' | 'x-large';

/**
 * The props of the part {@link PartProps.Avatar}: a circle standing for a person or an object - the
 * avatar of a user, the leading picture of an entry of a list.
 *
 * <p>The circle shows the picture ({@link src}) where there is one; otherwise the initials of the
 * {@link name} on the category the name maps to (`categoryOf` of 'tl-react-bridge'), the same
 * category for the same name everywhere; without a name, a neutral circle that is decoration only.
 * Every implementation names a circle with initials or a picture by the {@link name} for assistive
 * technology and as tooltip - unless it is {@link decorative} -, and puts {@link id},
 * {@link className} and the passed-through attributes on its outermost element.</p>
 */
export interface AvatarPartProps extends PartAttributes {
  /** The ID of the drawn element. */
  id?: string;

  /** The display name of the one the avatar stands for, plain text. Absent: the neutral circle. */
  name?: string | null;

  /** The address of the picture. Absent: the initials of the {@link name}. */
  src?: string | null;

  /** The diameter. Absent: `medium`. */
  size?: AvatarSize;

  /**
   * Whether the avatar is decoration only, because the element around it says the name already -
   * the lines of an entry of a list. The circle still shows the picture or the initials on the
   * category of the {@link name}, but is hidden from assistive technology (`aria-hidden`, no role,
   * no accessible name, an empty `alt`) and has no tooltip.
   */
  decorative?: boolean;

  /**
   * Classes added to the outermost drawn element. They mark the part and carry no layout: the
   * element around the part places it.
   */
  className?: string;
}

/**
 * The direction of a {@link DividerPartProps divider}:
 *
 * <ul>
 * <li>`horizontal`: a line across, between entries stacked one above the other - the sections of a
 *     menu, the items of a navigation.</li>
 * <li>`vertical`: a line standing in a row and stretching to its height - between the groups of a
 *     toolbar.</li>
 * </ul>
 */
export type DividerOrientation = 'horizontal' | 'vertical';

/**
 * Where the text of a {@link DividerPartProps divider} stands in its line:
 *
 * <ul>
 * <li>`start`: at the start, the line running from the text to the end.</li>
 * <li>`center`: in the middle, with a line on either side.</li>
 * <li>`end`: at the end, the line running from the start to the text.</li>
 * </ul>
 */
export type DividerLabelPosition = 'start' | 'center' | 'end';

/**
 * Where a {@link DividerPartProps divider} begins:
 *
 * <ul>
 * <li>`none`: the line spans the whole width.</li>
 * <li>`start`: the line is shortened at its start by the indent of an entry of a list, so that it
 *     separates the entries of a list without cutting through its leading edge.</li>
 * </ul>
 */
export type DividerInset = 'none' | 'start';

/**
 * The props of the part {@link PartProps.Divider}: a thin line separating the content before it from
 * the content after it, optionally with a short text in the line.
 *
 * <p>A divider only separates; it takes no focus. Every implementation draws a separator (an `hr`,
 * or an element of the role `separator`), marks a vertical one `aria-orientation="vertical"` and
 * puts {@link id}, {@link className} and the passed-through attributes on it. A divider with a {@link label}
 * shows the text in the line, at the {@link labelPosition}. The space around the line is up to the
 * element around it, which sets it through the {@link className}.</p>
 */
export interface DividerPartProps extends PartAttributes {
  /** The ID of the drawn element. */
  id?: string;

  /** The direction of the line; absent: `horizontal`. */
  orientation?: DividerOrientation;

  /**
   * A short text shown in the line, e.g. the name of the section below it; plain text. Only a
   * horizontal divider shows it. Absent: a plain line.
   */
  label?: string;

  /** Where the {@link label} stands in the line; absent: `center`. */
  labelPosition?: DividerLabelPosition;

  /** Where the line begins; absent: `none`, the whole width. */
  inset?: DividerInset;

  /**
   * Classes added to the drawn element. They mark the part and carry no layout: the element
   * around the part places it.
   */
  className?: string;
}

/**
 * The shape of a {@link SkeletonPartProps skeleton}:
 *
 * <ul>
 * <li>`text`: lines of body text, as high as a line of it - the rows of a table not sent yet.</li>
 * <li>`rect`: a rectangle - an image of known size not loaded yet.</li>
 * <li>`circle`: a circle - an avatar or a symbol.</li>
 * </ul>
 */
export type SkeletonShape = 'text' | 'rect' | 'circle';

/**
 * The props of the part {@link PartProps.Skeleton}: a placeholder in the rough shape of content that
 * is still loading, instead of an empty area or a jump of the layout.
 *
 * <p>A skeleton says nothing: every implementation hides it from assistive technology
 * (`aria-hidden="true"`, for several lines on the element holding them), and the element around it,
 * which waits for the content, states that it is busy by `aria-busy`. Its size is up to the site:
 * the element around it gives it its track, or the {@link style} sets the size the site knows, e.g.
 * of a circle. Every implementation puts {@link className}, {@link style} and the passed-through
 * attributes on its outermost element.</p>
 */
export interface SkeletonPartProps extends PartAttributes {
  /** The shape of the placeholder; absent: `rect`. */
  shape?: SkeletonShape;

  /** For the shape `text`: the number of lines, one under the other; absent: one. */
  lines?: number;

  /**
   * Classes added to the outermost drawn element. They mark the part and carry no layout: the
   * element around the part places it.
   */
  className?: string;

  /** Inline style of the outermost drawn element: the size the site knows of the content. */
  style?: React.CSSProperties;
}

/**
 * The props of the part {@link PartProps.ProgressBar}: a bar showing how much of a task is done,
 * with an optional label beside it - the progress of a job, the loading of the options of a field.
 *
 * <p>A bar with a {@link value} is determinate: it fills that share of its track. A bar without a
 * value is indeterminate: it shows that something is going on without telling how much of it is
 * done, and is marked `aria-busy`.</p>
 *
 * <p>Every implementation draws an element of the role `progressbar` with the share in percent as
 * `aria-valuenow` (absent for an indeterminate bar), and puts {@link id}, {@link className} and the
 * passed-through attributes on its outermost element. The bar states its value through
 * `aria-valuenow` alone. It is named by its {@link label}; where the label only shows the value - a
 * percentage -, the element saying what progresses names the bar ({@link labelledBy}), and the label
 * is hidden from assistive technology. A bar passed `aria-hidden`, inside an element that carries the
 * name of what loads itself, has no name of its own.</p>
 */
export interface ProgressBarPartProps extends PartAttributes {
  /** The ID of the drawn element. */
  id?: string;

  /**
   * The share of the task that is done, from 0 (nothing) to 1 (all); absent: the bar is
   * indeterminate.
   */
  value?: number;

  /** The text shown beside the bar, e.g. "Loading…" or "3 / 4"; absent: none. */
  label?: string;

  /**
   * The ID of the element naming the bar, e.g. the state of a job above it; the {@link label} then
   * only shows the value. Absent: the label names the bar.
   */
  labelledBy?: string;

  /**
   * Classes added to the outermost drawn element. They mark the part and carry no layout: the
   * element around the part places it.
   */
  className?: string;
}

/**
 * The size of a {@link SpinnerPartProps spinner}:
 *
 * <ul>
 * <li>`small`: the size of a small icon, standing in for an icon. It takes the color of the text
 *     around it.</li>
 * <li>`medium`: a busy indicator standing on its own, e.g. in place of a list being loaded.</li>
 * </ul>
 */
export type SpinnerSize = 'small' | 'medium';

/**
 * The props of the part {@link PartProps.Spinner}: a turning ring showing that something is going
 * on without telling how much of it is done.
 *
 * <p>A spinner with a {@link label} is a busy indicator of its own: every implementation draws it
 * as an element of the role `progressbar` named by the label. A spinner without a label is
 * decoration, hidden from assistive technology: the element around it states that it is busy, e.g.
 * by `aria-busy`. Every implementation puts {@link className} and the passed-through attributes on
 * its outermost element.</p>
 */
export interface SpinnerPartProps extends PartAttributes {
  /** The size; absent: `medium`. */
  size?: SpinnerSize;

  /** The accessible name, e.g. "Loading…"; absent: the spinner is decoration. */
  label?: string;

  /**
   * Classes added to the outermost drawn element. They mark the part and carry no layout: the
   * element around the part places it.
   */
  className?: string;
}

/** An entry of a {@link ListboxPartProps list}. */
export interface ListboxEntry {
  /** The ID of the drawn entry, which `aria-activedescendant` of the controlling element names. */
  id: string;

  /** The text the entry shows. */
  label: string;

  /**
   * The icon before the label, e.g. the kind of an object offered; drawn hidden from assistive technology. Absent:
   * none, and no space is kept for one.
   */
  icon?: React.ReactNode;

  /**
   * A second, quiet line below the label, e.g. where an object offered lives. It is the accessible description of the
   * entry (`aria-describedby`), not part of its name. Absent: the label stands alone.
   */
  description?: string;
}

/**
 * The props of the part {@link PartProps.Listbox}: a list of entries floating at an element, one of
 * which may be active, from which the user picks one - the suggestions under a text box.
 *
 * <p>The list is drawn while it is open: the control draws the part only then. It stands below its
 * {@link anchor}, at least as wide as the anchor, flipped above it where there is no room below,
 * outside the flow of the page (in a portal), and is an anchored overlay (see
 * `anchoredOverlayProps`), so that a dialog around the anchor does not take a press into it for a
 * press outside.</p>
 *
 * <p>The list never takes the focus: the focus stays in the element controlling it, which moves the
 * active entry with the keyboard and names it by `aria-activedescendant`. A press on an entry
 * therefore leaves the focus where it is, and picks the entry ({@link onPick}).</p>
 *
 * <p>Every implementation draws an element of the role `listbox` carrying {@link id},
 * {@link className} and the passed-through attributes (e.g. `aria-labelledby` naming the label of
 * the field), and each entry as an element of the role `option` with the {@link ListboxEntry.id}
 * of the entry, `aria-selected="true"` on the active entry and `aria-selected="false"` on every
 * other. The active entry is highlighted and scrolled into view. An entry with a
 * {@link ListboxEntry.description} names it by `aria-describedby`; its {@link ListboxEntry.icon} is
 * hidden from assistive technology.</p>
 */
export interface ListboxPartProps extends PartAttributes {
  /** The ID of the list, which `aria-controls` of the controlling element names. */
  id: string;

  /** The element the list stands at, e.g. the text box it offers suggestions for. */
  anchor: Element | null;

  /**
   * The side of the {@link anchor} the list prefers; it moves to the other side where it does not fit. Default
   * `bottom-start`: below the anchor, e.g. under a text field. An input at the foot of its area, with its own
   * controls below it, opens the list above it (`top-start`).
   */
  placement?: PopoverPlacement;

  /** The entries, in the order shown. */
  entries: readonly ListboxEntry[];

  /** The position of the active entry in {@link entries}; -1 or absent: none. */
  activeIndex?: number;

  /** Called with the position of the entry the user picks with the pointer. */
  onPick: (index: number) => void;

  /** Called with the position of the entry the pointer rests on, e.g. to make it the active one. */
  onActivate?: (index: number) => void;

  /** Called for a press outside the list and its {@link anchor}, which closes the list. */
  onDismiss?: () => void;

  /**
   * Classes added to the outermost drawn element. They mark the part and carry no layout.
   */
  className?: string;
}

/**
 * The props of the part {@link PartProps.CopyButton}: a button copying a text to the clipboard, e.g.
 * the action of a read-only value (see {@link FieldValuePartProps.action}).
 *
 * <p>Every implementation guarantees:</p>
 * <ul>
 * <li>The button is named by {@link label}, which also is its tooltip.</li>
 * <li>Pressing it copies {@link text} to the clipboard (see `useCopyToClipboard` of
 *     'tl-react-bridge'), also in a page that is no secure context. After a successful copy, the
 *     button shows for a short while that it did, and {@link copiedLabel} is announced politely
 *     (`role="status"`). Where the text cannot be copied, the button shows a warning for a short
 *     while, {@link failedLabel} is announced and is its tooltip; no error surfaces.</li>
 * </ul>
 */
export interface CopyButtonPartProps extends PartAttributes {
  /** The text copied. */
  text: string;

  /** The name of the button, e.g. "Copy to clipboard". */
  label: string;

  /** What is announced after a successful copy, e.g. "Copied". */
  copiedLabel: string;

  /**
   * What is announced, and shown as tooltip, where the text could not be copied, e.g. "Could not
   * copy - select the text and press Ctrl+C".
   */
  failedLabel: string;

  /**
   * Classes added to the outermost drawn element. They mark the part and carry no layout.
   */
  className?: string;
}

/**
 * The props of the part {@link PartProps.MonthGrid}: the days of one month, of which the user picks
 * one - a month in the year view of the calendar, the popover of a date field.
 *
 * <p>A day is given by a time on it in milliseconds, on the local calendar of the browser; the days
 * reported are the start of their day. The part shows the weeks of the {@link month}, filled up with
 * the days of the neighboring months, each week starting at {@link firstDayOfWeek}. The names of the
 * month and the weekdays are those of the {@link locale}.</p>
 *
 * <p>Every implementation guarantees:</p>
 * <ul>
 * <li>The days form a group named by the month and its year. Each day is a button named by its full
 *     date; {@link today} is marked `aria-current="date"`. Where days can be selected
 *     ({@link selectedDay} is given), each states by `aria-pressed` whether it is the selected one.</li>
 * <li>The days are one tab stop: the selected day, else today, else the first of the month. The
 *     arrows move from day to day and from week to week, Home and End to the first and last day of
 *     the week, also where that day belongs to the neighboring month; Enter, Space or a click picks
 *     the day ({@link onSelectDay}).</li>
 * <li>With {@link onShowMonth}, two buttons beside the name of the month ask for the previous and the
 *     next month. So does an arrow leading beyond the days shown, and PageUp and PageDown for the
 *     same day of the previous and the next month; that day takes the focus once its month is shown.</li>
 * </ul>
 */
export interface MonthGridPartProps {
  /** A time in the month shown. */
  month: number;

  /** The language of the names, as a language tag (e.g. `de-DE`). */
  locale: string;

  /** The day each week starts with, from 0 (Sunday) to 6 (Saturday). */
  firstDayOfWeek: number;

  /** A time on the current day. */
  today: number;

  /** A time on the selected day; `null`: none is selected. Absent: the days have no selection. */
  selectedDay?: number | null;

  /** The days drawn with a mark, e.g. those with events, each by its start. Absent: none. */
  markedDays?: ReadonlySet<number>;

  /** Called with the start of the day the user picks, also one of a neighboring month. */
  onSelectDay: (day: number) => void;

  /**
   * Called with the first day of the month when the user presses its name, which is then a button
   * above the days, showing the month without the year. Absent: the name cannot be pressed.
   */
  onSelectMonth?: (month: number) => void;

  /**
   * Called with the first day of the month the user asks to see; the control answers by passing it as
   * {@link month}. The name of the month, with its year, then stands between the buttons asking for
   * the previous and the next one. Absent: the part shows only the given month.
   */
  onShowMonth?: (month: number) => void;

  /** The name of the button asking for the previous month. Required with {@link onShowMonth}. */
  previousLabel?: string;

  /** The name of the button asking for the next month. Required with {@link onShowMonth}. */
  nextLabel?: string;

  /**
   * Classes added to the outermost drawn element. They mark the part and carry no layout.
   */
  className?: string;
}

/** A time of day. */
export interface TimeOfDay {
  /** The hour, from 0 to 23. */
  hours: number;

  /** The minute, from 0 to 59. */
  minutes: number;

  /** The second, from 0 to 59. */
  seconds: number;
}

/**
 * How a clock counts the hours: from 0 to 23 (`h23`), or from 1 to 12 in each half of the day
 * (`h12`).
 */
export type HourCycle = 'h23' | 'h12';

/** The names of the elements of a {@link TimeBandsPartProps time}. */
export interface TimeBandsLabels {
  /** The name of the whole, e.g. "Time". */
  time: string;

  /** The name of the band of the hours. */
  hours: string;

  /** The name of the band of the minutes. */
  minutes: string;

  /** The name of the band of the seconds. */
  seconds: string;

  /** The name of the band of the halves of the day, e.g. "AM/PM". */
  period: string;
}

/**
 * The props of the part {@link PartProps.TimeBands}: a time of day, chosen without typing on one
 * scrolling band each for the hours, the minutes and, where asked for, the seconds - the popover of
 * a time field. The chosen entry of a band stands in its middle, its neighbors above and below it.
 * A band of numbers has no end: its last entry is followed by the first one again, and passing from
 * one to the other changes nothing but this number.
 *
 * <p>The part is controlled: it shows {@link value} and reports each choice as a complete time
 * ({@link onChange}). The numbers passing by while a band is moved are not reported, only the one it
 * comes to rest on. A {@link value} changed from outside moves the bands and is not reported. Without
 * a time, the bands stand at {@link start}; the first choice keeps what the other bands show. A band
 * that the focus leaves, or that is taken away, while it still moves reports the entry it is moving
 * to.</p>
 *
 * <p>Every implementation guarantees:</p>
 * <ul>
 * <li>The bands form a group named by {@link TimeBandsLabels.time}; each is an element of the role
 *     `listbox` with its name and one tab stop, which names the entry in its middle by
 *     `aria-activedescendant`. The chosen entry is `aria-selected`, none without a time.</li>
 * <li>A band is moved by the mouse wheel, by dragging it and by the keyboard: ArrowUp and ArrowDown
 *     lead to the previous and the next entry, PageUp and PageDown further - on a band of numbers
 *     from the first entry to the last one and back -, Home and End to the first and the last
 *     number. A click on a visible entry chooses it at once, Space and Enter the one
 *     in the middle. Enter also reaches the element around the part.</li>
 * <li>On a 12-hour clock ({@link hourCycle} `h12`), the halves of the day are a band of their own,
 *     named in the {@link locale} and ending at both of them; the hours start with 12.</li>
 * <li>Nothing moves gradually where the user asks for reduced motion.</li>
 * </ul>
 */
export interface TimeBandsPartProps {
  /** The chosen time; `null`: none. */
  value: TimeOfDay | null;

  /** The time the bands stand at while there is none. */
  start: TimeOfDay;

  /** Whether the second can be chosen. Absent: it has no band. */
  seconds?: boolean;

  /** How the hours are counted. */
  hourCycle: HourCycle;

  /** The language of the halves of the day, as a language tag (e.g. `en-US`). */
  locale: string;

  /** The names of the elements. */
  labels: TimeBandsLabels;

  /** Called with the time after each choice. */
  onChange: (value: TimeOfDay) => void;

  /**
   * Classes added to the outermost drawn element. They mark the part and carry no layout.
   */
  className?: string;
}

/**
 * The props of the part {@link PartProps.Card}: the frame of a card - its surface, its border or
 * shadow, its corners - around the content the control gives it, e.g. a panel drawn as a card with its
 * title bar, its body and its button bar.
 *
 * <p>Every implementation guarantees:</p>
 * <ul>
 * <li>It draws one element, which carries {@link id}, {@link className}, {@link style} and the
 *     attributes passed through, and the {@link children} are its direct children. The classes are
 *     those of the control the card frames: they lay out the children, let the card fill its
 *     container and place it over its container while a `data-tl-state` says it is maximized. The
 *     implementation therefore leaves `display`, `position`, `flex`, `min-height`, the size and the
 *     padding of the element alone.</li>
 * <li>It clips its content at its corners without becoming a scroll container.</li>
 * <li>It keeps the {@link children} mounted whatever prop changes: they hold the state of the content, such
 *     as a selection or a scroll position.</li>
 * </ul>
 */
export interface CardPartProps extends PartAttributes {
  /** The ID of the drawn element. */
  id?: string;

  /**
   * The level of the surface the card lies on, from which an implementation may take the surface of
   * the card, so that a card inside a card stands out.
   */
  level: SurfaceLevel;

  /**
   * Whether the card is to stand out by a shadow instead of a border, where the design of the
   * implementation knows a card with a shadow.
   */
  elevated?: boolean;

  /** The classes of the control the card frames, see above. */
  className?: string;

  /** Inline style of the drawn element, e.g. the width of the control. */
  style?: React.CSSProperties;

  /** The content of the card, e.g. title bar, body and button bar. */
  children?: React.ReactNode;

  /** Called while something is dragged over the card. */
  onDragOver?: (event: React.DragEvent) => void;

  /** Called when a drag leaves the card or an element in it. */
  onDragLeave?: (event: React.DragEvent) => void;

  /** Called when something is dropped on the card. */
  onDrop?: (event: React.DragEvent) => void;
}

/**
 * The parts of the React UI by name, each with its props. The name is what {@link registerPart},
 * {@link replacePart} and {@link usePart} take; the props are the contract every implementation of
 * the part fulfils.
 */
export interface PartProps {
  /** A button, or an entry of a menu: {@link ButtonPartProps}. */
  Button: ButtonPartProps;

  /** The button that opens a menu or another anchored surface: {@link MenuTriggerPartProps}. */
  MenuTrigger: MenuTriggerPartProps;

  /** The button that shows or hides content: {@link DisclosureTogglePartProps}. */
  DisclosureToggle: DisclosureTogglePartProps;

  /** A box that is ticked, or a switch: {@link CheckboxPartProps}. */
  Checkbox: CheckboxPartProps;

  /** A box text is typed into: {@link TextInputPartProps}. */
  TextInput: TextInputPartProps;

  /** The value of a field that is not editable: {@link FieldValuePartProps}. */
  FieldValue: FieldValuePartProps;

  /** A compact, rounded value, a toggle or a removable value: {@link ChipPartProps}. */
  Chip: ChipPartProps;

  /** A small marker carrying a count: {@link BadgePartProps}. */
  Badge: BadgePartProps;

  /** A circle standing for a person or an object: {@link AvatarPartProps}. */
  Avatar: AvatarPartProps;

  /** A thin line separating content: {@link DividerPartProps}. */
  Divider: DividerPartProps;

  /** A placeholder for content that is still loading: {@link SkeletonPartProps}. */
  Skeleton: SkeletonPartProps;

  /** A bar showing how much of a task is done: {@link ProgressBarPartProps}. */
  ProgressBar: ProgressBarPartProps;

  /** A turning ring showing that something is going on: {@link SpinnerPartProps}. */
  Spinner: SpinnerPartProps;

  /** A list of entries floating at an element, one to pick: {@link ListboxPartProps}. */
  Listbox: ListboxPartProps;

  /** A button copying a text to the clipboard: {@link CopyButtonPartProps}. */
  CopyButton: CopyButtonPartProps;

  /** The days of a month, one to pick: {@link MonthGridPartProps}. */
  MonthGrid: MonthGridPartProps;

  /** The scrolling bands of a time of day: {@link TimeBandsPartProps}. */
  TimeBands: TimeBandsPartProps;

  /** The frame of a card around its content: {@link CardPartProps}. */
  Card: CardPartProps;
}

/** The name of a part, see {@link PartProps}. */
export type PartName = keyof PartProps;

/** A component drawing the part of the given name. */
export type PartComponent<K extends PartName> = ComponentType<PartProps[K]>;

/** Components registered with {@link registerPart}, by part name. */
const _parts = new Map<PartName, ComponentType<never>>();

/** Components registered with {@link replacePart}, by part name. Consulted before {@link _parts}. */
const _partReplacements = new Map<PartName, ComponentType<never>>();

/**
 * Registers the default component drawing the given part.
 *
 * <p>The controls bundle registers one for every part. Registering a part a second time overrides
 * the first registration and logs a warning. A component registered with {@link replacePart} for
 * the same part takes precedence.</p>
 */
export function registerPart<K extends PartName>(name: K, component: PartComponent<K>): void {
  if (_parts.has(name)) {
    console.warn('[TLReact] Part registered twice, the later registration wins:', name);
  }
  _parts.set(name, component as ComponentType<never>);
}

/**
 * Replaces the component drawing the given part.
 *
 * <p>This is the hook for a customer component library: an adapter module draws a part with a
 * component of the library, wherever a control draws that part. The replacement takes precedence
 * over the component registered with {@link registerPart}, independent of the order in which the
 * scripts are loaded. Replacing a part a second time overrides the first replacement and logs a
 * warning.</p>
 *
 * <p>A control looks up its parts each time it renders; an adapter module registers its
 * replacements when its script loads, before the page's controls are mounted.</p>
 */
export function replacePart<K extends PartName>(name: K, component: PartComponent<K>): void {
  if (_partReplacements.has(name)) {
    console.warn('[TLReact] Part replaced twice, the later replacement wins:', name);
  }
  _partReplacements.set(name, component as ComponentType<never>);
}

/**
 * The component drawing the given part: the one registered with {@link replacePart}, else the one
 * registered with {@link registerPart}.
 *
 * @throws Error if no component is registered for the part.
 */
export function usePart<K extends PartName>(name: K): PartComponent<K> {
  const component = _partReplacements.get(name) ?? _parts.get(name);
  if (component === undefined) {
    throw new Error(`[TLReact] No component registered for the part: ${name}`);
  }
  return component as unknown as PartComponent<K>;
}

/** The relation of a link opening its address in a window of its own to the page it is on. */
const REL_NEW_WINDOW = 'noopener noreferrer';

/** The browsing context of a window of its own. */
const TARGET_NEW_WINDOW = '_blank';

/**
 * The attributes of the anchor an implementation of {@link ButtonPartProps} draws for a link
 * ({@link ButtonPartProps.href}): the address - none while disabled, which is then marked
 * `aria-disabled` -, the target and, for a window of its own, the relation that keeps the opened
 * page from reaching the page it was opened from.
 */
export function buttonLinkAttributes(props: ButtonPartProps): {
  href?: string; target?: string; rel?: string; 'aria-disabled'?: boolean;
} {
  const { href, target, disabled } = props;
  return {
    href: disabled ? undefined : href,
    target,
    rel: target === TARGET_NEW_WINDOW ? REL_NEW_WINDOW : undefined,
    'aria-disabled': disabled ? true : undefined,
  };
}

/**
 * The attributes every implementation of {@link ButtonPartProps} sets on the element it draws:
 *
 * <ul>
 * <li>the label, followed by the name of its {@link ButtonPartProps.badge badge}, as `aria-label` for a button
 *     with an icon or one showing its icon alone;</li>
 * <li>outside a menu `aria-pressed` for an active button or a checked toggle;</li>
 * <li>inside a menu the role and roving tabindex of an entry ({@link menuItemProps}),
 *     `aria-current` for the active entry and `aria-checked` for a toggle (a checkbox entry, or a radio entry, {@link ButtonPartProps.radio});</li>
 * <li>the tooltip: the explicit one, else the label - always for a button showing its icon alone,
 *     otherwise only while the label is clipped. A button showing its
 *     {@link ButtonPartProps.keyHint key} ends the tooltip with the key in parentheses
 *     ({@link formatGesture}) and shows it always; a menu entry shows the key beside its label
 *     instead (see {@link buttonKeyHint});</li>
 * <li>`aria-keyshortcuts` for a button with a {@link ButtonPartProps.keyGesture key}
 *     ({@link ariaKeyShortcuts});</li>
 * <li>`aria-disabled` and `aria-busy` for a {@link ButtonPartProps.busy busy} button;</li>
 * <li>for a button {@link ButtonPartProps.cover covering} a display the label as `aria-label`, no tooltip but an
 *     explicit one, and the mark {@link COVER_ATTR}.</li>
 * </ul>
 */
export function buttonPartAttributes(props: ButtonPartProps): Record<string, string | number | boolean | undefined> {
  const { label, image, display, appearance, active, checked, radio, tooltip, badge, busy, keyGesture, cover } = props;
  const asMenuItem = appearance === 'menu-item';
  const iconOnly = display === 'icon-only';
  const result: Record<string, string | number | boolean | undefined> = {
    ...menuItemProps({ appearance, radio }, checked),
    // A toggle states its state either way; a button marked active only while it is.
    'aria-pressed': asMenuItem ? undefined : checked !== undefined ? checked : active ? true : undefined,
    'aria-current': asMenuItem && active ? 'true' : undefined,
    'aria-checked': asMenuItem && checked !== undefined ? checked : undefined,
    'aria-label': image || iconOnly || cover ? labelWithBadge(label, badge) : undefined,
    // Only when busy: an absent key keeps the aria-disabled of a disabled link (buttonLinkAttributes).
    ...(busy ? { 'aria-disabled': true, 'aria-busy': true } : {}),
    'aria-keyshortcuts': keyGesture ? ariaKeyShortcuts(keyGesture) : undefined,
    ...(cover ? { [COVER_ATTR]: '' } : {}),
  };
  const tooltipText = cover ? tooltip : tooltip ?? label;
  // A menu entry shows its key beside the label (buttonKeyHint), not in its tooltip.
  const keyText = asMenuItem ? null : buttonKeyHint(props);
  if (keyText !== null) {
    result[TOOLTIP_ATTR] = `text:${tooltipWithKey(tooltipText, keyText)}`;
  } else if (tooltipText) {
    result[TOOLTIP_ATTR] = `text:${tooltipText}`;
    if (!tooltip && !iconOnly) {
      result[TOOLTIP_WHEN_ATTR] = WHEN_TRUNCATED;
    }
  }
  return result;
}

/**
 * The tooltip of a button showing its key: the text of the tooltip followed by the key in
 * parentheses ("Save (Ctrl+S)"), the key alone without a text.
 *
 * @param text The tooltip, else the label of the button.
 * @param key The key as shown to the user ({@link buttonKeyHint}).
 */
export function tooltipWithKey(text: string | undefined, key: string): string {
  return text ? `${text} (${key})` : key;
}

/**
 * The key a button shows to the user ({@link ButtonPartProps.keyHint}) in the language of the user
 * interface ({@link formatGesture}), `null` for a button showing none.
 *
 * <p>{@link buttonPartAttributes} puts it into the tooltip of a button; an implementation of the
 * part draws it at the right of the label of a menu entry (appearance `menu-item`), in the design
 * system with `tl-menu__value`.</p>
 */
export function buttonKeyHint(props: Pick<ButtonPartProps, 'keyGesture' | 'keyHint'>): string | null {
  return props.keyHint && props.keyGesture ? formatGesture(props.keyGesture) : null;
}
