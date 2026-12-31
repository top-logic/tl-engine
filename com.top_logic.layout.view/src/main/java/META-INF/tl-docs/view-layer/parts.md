---
description: Read when a component library is to draw the atomic elements of the React UI - buttons, menu triggers, disclosure toggles, checkboxes, text inputs, read-only values, chips, badges, dividers, skeletons (placeholders of loading content), progress bars, spinners, the list of suggestions under a text field (Listbox), the copy button, the days of a month (MonthGrid), the scrolling bands of a time of day (TimeBands), the frame of a card (Card) - or when a control draws one of them. Covers the part registry of tl-react-bridge (registerPart, replacePart, usePart, PartProps), the list of parts and where they are drawn, a part adapter, and adding a part.
order: 38
---

# Parts: the atoms of the React UI

The React UI is drawn in two layers:

- **Parts** (atoms) only draw: a button, a checkbox, a text box, a chip, … A part has a typed props
  contract and no server state; it knows no control, sends no command and binds no keyboard
  shortcut.
- **Controls** map the state the server sends to the props of their parts and send the commands:
  they handle the keyboard bindings, the navigation, the `hidden` flag and the defaults of their
  container, and draw the result with parts.

Every place that shows a button draws the part `Button`: the button control `TLButton`, a toggle
button, an entry of a menu, the action buttons of a toolbar, a panel, a table row or a dialog. So
the elements look the same everywhere, and a component library that replaces a part reaches every
one of these places with one replacement. How a component library attaches as a whole — theme,
root wrappers, replacements of whole controls — is described in
[Rendering the React UI with a customer's component library](doc:view-layer/customer-component-library).

## The registry

`tl-react-bridge` keeps the parts in a registry of their own beside the registry of the controls
(`com.top_logic.layout.react/react-src/bridge/parts.ts`):

- **`PartProps`** maps each part name to its props interface (`PartProps['Button']` is
  `ButtonPartProps`). `PartName` is the union of the names, `PartComponent<K>` the component type
  drawing the part `K`. The props interfaces are exported from `tl-react-bridge` and document every
  prop and what every implementation of the part guarantees (attributes, roles, ARIA states).
- **`registerPart(name, component)`** registers the TopLogic drawing of a part. The controls bundle
  registers one for every part (`react-src/controls-entry.ts`).
- **`replacePart(name, component)`** draws the part with the given component instead. A
  replacement wins over the registered default, whatever the order the scripts load in. A second
  `registerPart` or a second `replacePart` of the same name logs a console warning; the later one
  wins.
- **`usePart(name)`** returns the component drawing the part: the replacement, else the default.
  It throws for a part nothing is registered for. A control looks up its parts each time it
  renders; a library registers its replacements when its script loads, before the controls of the
  page are mounted.

All names and props are typed: `replacePart('Checkbox', C)` accepts only a component taking
`CheckboxPartProps`.

## The parts

| Part | Props | What it is | Drawn by |
|---|---|---|---|
| `Button` | `ButtonPartProps` | a button, an icon-only button, a toggle (`checked`), an entry of a menu (appearance `menu-item`), a link drawn as a button (`href`); a `badge` (the state of a badge) after the label or over the corner of the icon of an icon-only button, drawn with the part `Badge` and part of the accessible name (`buttonPartAttributes`) | `TLButton` and `TLToggleButton` (also as buttons of a toolbar and entries of a menu), the action buttons of panels, drawers, tables, alerts, snackbars, form fields, dropdowns, file chips, the tiles of an image field and the calendar, the clear button of a text input, the drag handles of the chosen values of a dropdown and of the column selection |
| `MenuTrigger` | `MenuTriggerPartProps` | the button opening a menu or another surface anchored to it, with its chevron or an icon alone (`small` like `Button`); `haspopup` names the kind of surface for `aria-haspopup` (`menu` unless given; `listbox`, `tree`, `grid`, `dialog`) | the menu of a toolbar, a menu region, the button of a date field (`TLDatePicker`) opening its popover |
| `DisclosureToggle` | `DisclosureTogglePartProps` | the chevron showing or hiding content below it or toward the end of the line | form groups, nodes of a tree, rows of a tree table, the sidebar |
| `Checkbox` | `CheckboxPartProps` | a box that is ticked, or a switch; a ticked or indeterminate box filled, or `outlined` (mark and border without the fill) | `TLCheckbox`, choice groups, the selection column of a table (outlined in a tree table selecting subtrees, see [selecting subtrees](doc:view-layer/tree-tables#selecting-subtrees)), the column selection |
| `TextInput` | `TextInputPartProps` | a text box, single-line (text, password, number, search, …) with optional icon, end action (or two side by side) and suffix (the unit of a number), or multi-line; a combobox (`role`) when it offers suggestions; without a `value` it keeps the text itself and the control reads and writes it through `ref`, as the password field does to keep the password out of the markup | `TLTextInput`, `TLPasswordInput`, `TLNumberInput`, `TLDatePicker`, the search field (`SearchField`) of a table and of its column selection, the name of a filter to save, the filters of a dropdown and of the icon and color popups |
| `FieldValue` | `FieldValuePartProps` | the one read-only value, as text or link, with an optional suffix (the unit of a number), a value of a color role as a pill (part `Chip`) within it; a multi-line value, optionally preformatted, with an optional action beside it; with `markInvisible` the text is drawn by `VisibleText` of `tl-react-bridge`, which names each invisible character | every text, password, number, select, date and slider field that is not editable; the chosen values of a choice field (`OptionValues`); the object in a table cell (`TLResourceCell`); a text shown as a link opening an address (`TLLink`) |
| `Chip` | `ChipPartProps` | a compact value: with a color role, a toggle, removable, reorderable by a handle, or running an action | the toggles of `TLOptionChips`, the chosen values of a dropdown, the named filters of a table, the files of a file chip field, the options of a color role in a list, read-only values of a color role (inside `FieldValue`), texts drawn as a pill |
| `Badge` | `BadgePartProps` | a small marker carrying a count or a short text (`content`), or a dot without content (`dot`), in a color role (`colorRole`: `brand`, `error`, `warning`, `success`, `info`); with a `label` it is an image named by that label (`role="img"`, `aria-label`), without one its content is text of the element around it; `badgePartProps` derives the props from the state of a badge, `badgeName` and `labelWithBadge` the names (a badge over the corner of an icon or an avatar is hidden, the element is named by its label and the badge) | the badges of buttons and menu entries, tabs, avatars, the entries of the sidebar and the bottom bar (see [Badges](doc:view-layer/badges)), the counts of a column and of a row of a `<data-grid>`, the badge after the lines of an entry of a data list (`TLDataList`, `<trailing display="badge">`), the sort priority and the group level in the header of a table and the group level at the group toggle of the column selection (only while a table is sorted or grouped by several columns) |
| `Avatar` | `AvatarPartProps` | a circle standing for a person or an object: the picture (`src`), else the initials of the `name` on the category the name maps to, else the neutral circle; `size` `small` / `medium` / `large` / `x-large`; `decorative` hides it from assistive technology where the name stands beside it | `TLAvatar` (`<avatar>`), the avatar in front of the lines of an entry of a data list (`TLDataList`, `<leading>`) |
| `Divider` | `DividerPartProps` | a line between content, horizontal or vertical; a horizontal one optionally with a short text in the line (`label`, at `labelPosition` `start`, `center` or `end`, an element of the role `separator` instead of an `hr`), optionally shortened at its start by the indent of an entry of a list (`inset` `start`) | `TLDivider` (the element `<divider>`, see [Layout](doc:view-layer/layout#a-line-between-content-divider)), between the groups of a toolbar, the sections of a toolbar menu, the items of the sidebar |
| `Skeleton` | `SkeletonPartProps` | a placeholder in the rough shape of content still loading: lines of body text (`text`, `lines`), a rectangle (`rect`, the default) or a circle (`circle`); hidden from assistive technology, the element waiting for the content carries `aria-busy`; its size comes from the element around it, or from its `style` where the site knows it | the rows of a table the server has not sent yet, a picture of known height or proportions still loading (`TLImage`) |
| `ProgressBar` | `ProgressBarPartProps` | a determinate or indeterminate bar with an optional label naming it, or named by another element | `TLProgress`, the status of a job, the loading options of a dropdown, the loading children of a tree node |
| `Spinner` | `SpinnerPartProps` | a turning ring: small in place of an icon, or a busy indicator of its own | the icon popup loading its icons |
| `Listbox` | `ListboxPartProps` | a list of entries floating at an anchor element, one of them active, from which the user picks one; an entry may carry an icon before its label and a description as a quiet second line, its accessible description; it never takes the focus, the element controlling it names the active entry by `aria-activedescendant` | the suggestions under a text field offering them (`TLTextInput`, see `useSuggestions` of `tl-react-bridge`), the "@" suggestions of the chat's input |
| `CopyButton` | `CopyButtonPartProps` | a small button copying a text to the clipboard, showing a check mark for a moment after the copy and announcing it (`role="status"`), a warning and the failure label where the text cannot be copied; the copy is `useCopyToClipboard` of `tl-react-bridge`: the clipboard API in a secure context, the copy command of the document otherwise or where the API refuses | the read-only value of a preformatted multi-line text (`TLTextInput`, as `action` of `FieldValue`) |
| `MonthGrid` | `MonthGridPartProps` | the days of one month as buttons in a grid with one tab stop, named in the given language, each week starting at the given day; today and marked days are drawn apart, a selected day is `aria-pressed`; with `onShowMonth` it has buttons to the previous and the next month and the keyboard leads there too (PageUp, PageDown, an arrow beyond the days shown), with `onSelectMonth` the name of the month is a button | the months of the year view of the calendar (`TLCalendar`), the popover of a date field (`TLDatePicker`) |
| `TimeBands` | `TimeBandsPartProps` | a time of day chosen without typing: one scrolling band (`listbox`, one tab stop) each for the hours, the minutes and, with `seconds`, the seconds, on a 12-hour clock (`hourCycle` `h12`) also for the halves of the day; the chosen entry stands in the middle between its neighbors, and a band of numbers has no end (59 is followed by 00); moved by the wheel, by dragging and by the keyboard, it reports the entry it comes to rest on - left or taken away while moving, the one it is moving to -, a click on an entry at once; without a time it stands at `start` | the popover of a field editing a time of day (`TLDatePicker`) |
| `Card` | `CardPartProps` | the frame of a card around its content (`children`): its surface - which an implementation may take from the `level` the card lies on -, its border or, `elevated`, its shadow, and its corners; the TopLogic drawing has no shadow and draws an elevated card like any other | a panel drawn as a card (`TLPanel`, `<panel appearance="card">` and `"elevated-card"`): title bar, body and button bar are the content |

A part may draw another part through `usePart`: the `FieldValue` of a color role holds a `Chip`, a
removable `Chip` draws its remove button with the `Button`, an entry of a data list (`TLDataList`)
draws its avatar with the `Avatar`, its badge with the `Badge`, its row trigger with the `MenuTrigger`
and its collapse toggle with the `DisclosureToggle`, the `TextInput` takes a `Button` as its
end action, a multi-line `FieldValue` an action at its top end (the `CopyButton`), in a column of
its own so that it covers no line, and the `Button` draws its badge with the `Badge` - through
`StateBadge` of `tl-react-bridge`, which looks the part up only where a badge is drawn and derives
its props from the state of the badge (`badgePartProps`). The `MonthGrid` draws
the buttons to the neighboring months with the `Button`. A replacement of the inner part then appears inside the outer one, whichever of them is replaced.

The shared component `OptionValues` of `tl-react-bridge` shows the chosen values of a choice field
that is not editable with the part `FieldValue`; a replacement of a choice control uses it to show
such values the way the TopLogic controls do.

## Part or control?

A component library has two ways in (see
[Rendering the React UI with a customer's component library](doc:view-layer/customer-component-library#parts-and-controls)):

- **Replace a part** when the library has a counterpart for an atom: a button, a checkbox, a text
  box, a chip. The replacement draws the atom wherever any control draws it — as a control of its
  own and inline in a toolbar, a table, a tree or a menu. It receives resolved props; the control
  keeps the server state, the commands and the keyboard.
- **Replace a control** (`replace`) when the library has a counterpart for a whole composite: a
  window, a dialog, a menu, a select, a tab bar, the frame of a form field. The replacement renders
  the complete state of the control and sends its commands.

The atomic controls `TLButton`, `TLToggleButton`, `TLCheckbox`, `TLTextInput`,
`TLPasswordInput`, `TLNumberInput`, `TLOptionChips`, `TLProgress` and `TLDivider` draw their look through parts
only. Replace their parts, not the controls: a replaced part also reaches the inline places the
control never covers.

## A part adapter

A part adapter is a plain React component taking the props of the part; it reads no control state
and sends no command (shortened from
`com.top_logic.layout.react.mui/react-src/adapters/MuiCheckboxAdapter.tsx`, which in addition
draws the switch and a label):

```tsx
import { React } from 'tl-react-bridge';
import type { CheckboxPartProps } from 'tl-react-bridge';
import Checkbox from '@mui/material/Checkbox';

const MuiCheckboxAdapter: React.FC<CheckboxPartProps> = ({
  id, ref, checked, indeterminate, small, disabled, readOnly, required, validation, name, tabIndex,
  className, onChange, ...attributes
}) => {
  const handleChange = (event: React.ChangeEvent<HTMLInputElement>) => {
    if (readOnly || disabled) return;
    onChange?.(event.target.checked);
  };
  return (
    <Checkbox id={id} name={name} checked={checked} indeterminate={indeterminate}
      onChange={handleChange} disabled={disabled} readOnly={readOnly}
      size={small ? 'small' : undefined}
      color={validation ?? 'primary'}
      className={className}
      slotProps={{ input: {
        ...attributes, ref, tabIndex,
        'aria-readonly': readOnly || undefined,
        'aria-checked': indeterminate ? 'mixed' : undefined,
        'aria-invalid': validation === 'error' ? true : undefined,
        'aria-required': required || undefined,
      } }} />
  );
};
```

The library registers it under the part name:

```ts
import { replacePart } from 'tl-react-bridge';

replacePart('Checkbox', MuiCheckboxAdapter);
```

What an adapter has to keep:

- **The guarantees of the props interface.** Each interface states the attributes every
  implementation sets — ARIA states, roles, where the `id`, the `ref` and the passed-through
  `aria-*` / `data-*` attributes (`PartAttributes`) go. Controls rely on them: the label of a form
  field names its input through the `id`, a popover anchors at the `ref`, a menu finds its entries
  by their role.
- **Controlled drawing.** A checkbox, a text box and a toggle show exactly the value they are given
  and report a change through their callback; the new value arrives with the next render.
- **The helpers of the button.** `buttonPartAttributes(props)` returns the attributes an
  implementation of `Button` sets (accessible name, pressed / current / checked state, role and
  roving tabindex of a menu entry, tooltip, `aria-disabled` and `aria-busy` of a busy button),
  `buttonLinkAttributes(props)` those of the anchor of a link. `MuiButtonAdapter.tsx` spreads both.
  A `busy` button is not `disabled`: it keeps the focus, and the implementation drops its press.
- **The key of a button.** A `Button` with `keyGesture` gets `aria-keyshortcuts` from
  `buttonPartAttributes`; with `keyHint` as well, the key is added to its tooltip there. An entry of a
  menu (appearance `menu-item`) shows the key at the end of its line instead: `buttonKeyHint(props)`
  returns the text (`formatGesture`, ⌘ on a Mac), which the implementation draws hidden from
  assistive technology; `MuiButtonAdapter.tsx` draws it as secondary text. See
  [keys of a command](doc:view-layer/commands#keys-key-and-the-overview-of-the-keyboard-shortcuts).

The MUI adapters of the parts are in `com.top_logic.layout.react.mui/react-src/adapters/`, each with its
test. `MonthGrid` and `TimeBands` take the look of the library through the design tokens derived from
its theme, the `MonthGrid` also through the part `Button` it draws; a library replaces them as a whole with `replacePart` like any other part. Tests mounting the TopLogic controls with the
MUI parts (`checkboxes.test.tsx`, `chips.test.tsx`, `inline-buttons.test.tsx`, …) check that one
replacement reaches every place the part is drawn.

## Drawing a part in a control

A control obtains the part with `usePart` and maps its state to the props
(`com.top_logic.layout.react/react-src/controls/TLCheckbox.tsx`, shortened):

```tsx
const TLCheckbox: React.FC<TLCellProps> = ({ controlId }) => {
  const state = useTLState<Partial<CheckboxStateJson>>();
  const labelProps = useFieldLabelProps(controlId, controlId);
  const [value, setValue] = useTLFieldValue();
  const Checkbox = usePart('Checkbox');
  if (state.hidden === true) return null;
  return (
    <Checkbox id={controlId} {...labelProps}
      checked={value === true}
      onChange={checked => setValue(checked)}
      disabled={state.disabled === true}
      readOnly={showsValueOnly(state)}
      validation={validationOf(state)}
      className={rootClassName(state) || undefined} />
  );
};
```

A control or composition never draws an atom with its own markup where a part exists: a hand-drawn
`<button>` keeps the TopLogic look under every component library.

## Placing a part

A site places a part through an element of its own around it, or through its container — never
through the `className` of the part:

```tsx
// The search of the popup of a dropdown stands above the list of options.
<div className="tl-select__search-group">
  <TextInput icon={ICON_SEARCH} value={searchTerm} onChange={setSearchTerm} />
</div>
```

```css
.tl-select__search-group {
  flex: 0 0 auto;
  margin-bottom: var(--tl-space-xs);
}
```

An implementation of a part styles its root itself, and the rules of a component library win
against the stylesheets of TopLogic: the page orders them in the cascade layers `tl, mui` (see
[Where customer CSS goes](doc:view-layer/mui-customer-theme#where-customer-css-goes)), whatever the
specificity. A margin, width, `min-width`, `flex`, `position` or `display` set on the part through
its `className` is lost as soon as the library sets the same property on its root — MUI sets the
margin of a text field to 0, the position of a badge to `relative`, the display of a button to
`inline-flex`. So:

- **Layout belongs to the site.** An element around the part takes the margin, the size, the flex
  or grid placement, the absolute position over a corner, the visibility at a breakpoint. A
  `display: grid` wrapper lets the part fill it.
- **Or to the container.** A row that gives a part the rest of its width is a grid
  (`grid-template-columns: auto minmax(0, 1fr)`) rather than a flex row with `flex: 1` on the part.
- **The `className` of a part only marks it** — for tests, for the measuring of a control (the
  width of the dividers of a toolbar), for a look the TopLogic drawing reads (the funnel of a
  column, the drag handle of a list). A look rule on such a class reaches the TopLogic drawing only; a library
  draws the part in its own look.

The part `Card` is the exception: it is the root of the control it frames, not an atom placed by a
site. Its `className` and `style` are those of the control and do lay out: they make the card a column
of title bar, body and button bar, let it fill its container, and place it over the area it is
maximized in. An implementation therefore sets no `display`, `position`, `flex`, `min-height`, size or
padding on its root, clips its content with `overflow: clip` (a scroll container would be squeezed below
its content in a column short of room), and draws the `children` as its direct children, in the same
elements whatever prop changes, so that the content keeps its state (`MuiCardAdapter.tsx`).

## Adding a part (engine developers)

1. In `react-src/bridge/parts.ts`, add the props interface (extending `PartAttributes`, every prop
   documented, together with what every implementation guarantees) and its entry in `PartProps`.
   Export the interface and its value types from `react-src/bridge-entry.ts`.
2. Write the TopLogic drawing (e.g. `react-src/controls/chip/ChipPart.tsx`) and register it in
   `react-src/controls-entry.ts` with `registerPart`.
3. Draw the atom through `usePart` in every control and composition that shows it.
4. Where the library has a counterpart of its own for the part, write the adapter of the library
   module: in `com.top_logic.layout.react.mui`, an
   `adapters/Mui<Part>Adapter.tsx`, its entry in `PART_ADAPTERS` of `react-src/install.ts`, which
   adds the name to `COMPONENT_NAMES`.
5. Test the adapter (`Mui<Part>Adapter.test.tsx`: the props drawn as the interface states) and the
   controls with the replaced part (a test mounting the controls below the MUI root, as
   `chips.test.tsx` does).
