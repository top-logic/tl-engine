---
description: Read when the React UI must appear in a customer's own React component library - a theme from its design tokens, root wrappers, adapters for parts (replacePart) and for whole controls (replace) registered through tl-react-bridge, when to replace which, the state.proto state contract, the value of a choice adapter (useChoiceValue) and the marking of several options in its list (useListMarking), and the Material UI module com.top_logic.layout.react.mui as the worked example, including what of the MUI theme reaches the TopLogic components and the compact density of the MUI components (COMPACT_METRICS, COMPACT_SELECTOR).
order: 37
---

# Rendering the React UI with a customer's component library

A customer often brings a React component library of its own that defines the corporate design,
stylesheets included. Such a library knows nothing about TopLogic: it keeps no server state and binds
no data. This article describes how to attach it so that the applications built with the view layer
(`.view.xml`) appear in the customer's design — and which extension points of `tl-react-bridge` serve
that purpose.

A runnable reference is the Material UI module `com.top_logic.layout.react.mui`, which draws
every part and renders every replaceable composite control with Material UI, and the demo project `com.top_logic.demo.react.mui`,
which installs it with a theme of its own the way an application does (see
[The Material UI module](#the-material-ui-module)). The excerpts below are taken from them.

## Principle

The customer library is attached as a **rendering layer below the component contract**, not as a
second set of building blocks beside it. Views, `UIElement`s, `ReactControl`s, data binding and state
synchronization stay as they are. What changes is the React component that renders the state of a
control, per component name, plus the theme tokens. The corporate design becomes a matter of
deployment: the same views appear in the customer's design.

The seam between server and client consists of exactly three things:

- the **component name** — the third constructor argument of `ReactControl`, e.g. `"TLWindow"`;
- the **state keys** the control publishes with `putState` and the component reads with
  `useTLState()`;
- the **commands** the component sends back with `useTLCommand()` (e.g. `click`, `valueChanged`).

On the client, the controls draw themselves with **parts** (atoms): a button, a checkbox, a text
box, a chip. A part only draws; the control maps its state to the props of the part and sends the
commands ([Parts: the atoms of the React UI](doc:view-layer/parts)). A library can therefore
replace a part, which changes the atom wherever a control draws it, or a whole control.

The adaptation has three levels. Level 1 always applies, level 2 covers the parts and controls the
library has a counterpart for, level 3 is the exception.

## Level 1: a theme from the customer's design tokens

Map the customer's tokens (brand colours, fonts, radii, shadows) onto a theme of the
`UIThemeService` that extends the default one and overrides only what differs:

```xml
<config service-class="com.top_logic.layout.react.theme.UIThemeService">
	<instance class="com.top_logic.layout.react.theme.UIThemeService"
		default-theme="acme"
	>
		<themes>
			<theme name="acme"
				extends="default"
			>
				<label>
					<en>ACME</en>
					<de>ACME</de>
				</label>
				<length name="corner-radius" value="0"/>
				...
			</theme>
		</themes>
	</instance>
</config>
```

The shipped themes are in `com.top_logic.layout.react/src/main/webapp/WEB-INF/conf/tl-react-theme.config.xml`;
the tokens, their tiers and the audit test are described in
[Theme tokens in React stylesheets](doc:view-layer/theme-tokens). Where possible, let the customer's CSS variables and
the TopLogic tokens refer to the same source.

This level alone covers a large part of the appearance, in particular of the complex components that
are not replaced (tables, trees, flow diagrams, layout panels).

When the customer's design is itself a theme of the component library — a Material UI theme, for
instance — that theme is the source, and the TopLogic properties can be derived from it at run time
instead of being copied into a theme of the `UIThemeService`; the Material UI module does so (see
[Following the MUI theme](#following-the-mui-theme)).

## Level 2: adapters for parts and controls

For every part and every composite control the library has a counterpart for, an adapter module
contains a small adapter that draws it with the library component.

### Parts and controls

There are two levels of replacement:

- **A part, with `replacePart`.** The adapter takes the typed props of the part (`PartProps`) and
  draws them; it holds no server state and sends no command. The part appears as a control of its
  own and inline in toolbars, menus, tables, trees, form groups and the sidebar, so one replacement
  reaches all of them. The parts are `Button`, `MenuTrigger`, `DisclosureToggle`, `Checkbox`,
  `TextInput`, `FieldValue`, `Chip`, `Badge`, `Avatar`, `Divider`, `Skeleton`, `ProgressBar`, `Spinner`,
  `Listbox`, `CopyButton` and `Card`, the frame of a panel drawn as a card; the list with the places each is drawn, the registry and a part adapter are in
  [Parts: the atoms of the React UI](doc:view-layer/parts).
- **A control, with `replace`.** The adapter renders the complete state of a control under its
  component name and sends its commands — a window, a dialog, a menu, a select, a tab bar, the
  frame of a form field (see [The replaceable components](#the-replaceable-components)).

Replace a part when the library has a counterpart for the atom; replace a control when the library
has a counterpart for the whole composite, its layout and its behaviour included. The atomic
controls (`TLButton`, `TLToggleButton`, `TLCheckbox`, `TLTextInput`, `TLPasswordInput`,
`TLNumberInput`, `TLOptionChips`, `TLProgress`, `TLDivider`) draw their look through parts only: replace their
parts, which also reach the inline places these controls never cover. A replaced control may itself
draw parts (`usePart`), so the parts of the library appear inside it as well.

### The module

The adapter module is a React module as described in [New React control module](doc:engine/new-react-module)
(`package.json`, `tsconfig.json`, `vite.config.ts`, `pom.xml` with the `frontend-maven-plugin`). Its
bundle is announced as a client resource in a configuration file listed in
`WEB-INF/conf/metaConf.txt` (`com.top_logic.layout.react.mui/src/main/webapp/WEB-INF/conf/tl-layout-react-mui.conf.config.xml`):

```xml
<config service-class="com.top_logic.layout.react.resource.ClientResources">
	<instance class="com.top_logic.layout.react.resource.ClientResources">
		<resources>
			<module-script name="tl-react-mui"
				requires="tl-react-bridge"
				resource="/script/tl-react-mui.js"
				specifier="tl-react-mui"
			/>
		</resources>
	</instance>
</config>
```

The `specifier` puts the bundle into the import map of the page, so that the module of the
application imports it by name (`import { installMui } from 'tl-react-mui'`); the page loads it once,
under the URL of the script tag. The file is written by the vite build (`build.lib` with `fileName`,
`outDir` `src/main/webapp/script`). A bundle that imports CSS gets a stylesheet as well
(`cssFileName`), announced as a `<stylesheet>` — for Material UI, whose styles are CSS-in-JS, only the
application's fonts, which its own module brings.

The module needs no Java code; a `web-fragment.xml` in `src/main/java/META-INF/` makes its webapp
resources part of the application.

### Installation: root wrappers and replacements

The adapter module registers its root wrapper and its replacements in one call, which the
application makes with its theme before the controls of the page are mounted
(`com.top_logic.layout.react.mui/react-src/install.ts`, shortened):

```ts
import { registerRootWrapper, replace, replacePart } from 'tl-react-bridge';

const PART_ADAPTERS = {
  Button: MuiButtonAdapter,
  Checkbox: MuiCheckboxAdapter,
  // ... one adapter per part
} as const satisfies { [K in PartName]?: PartComponent<K> };

const CONTROL_ADAPTERS = {
  TLWindow: MuiWindowAdapter,
  TLSelect: MuiSelectAdapter,
  // ... one adapter per replaced control of the state contract
} as const satisfies Record<string, React.ComponentType<TLCellProps>>;

export function installMui(options: MuiOptions): void {
  // ... checks: installed once, known names
  const themes = createPageThemes(options.theme);
  installThemeProperties(pageTheme(themes));
  registerRootWrapper(createMuiRoot(themes));
  for (const name of names) {         // the selection of options.replace
    if (isPartAdapterName(name)) {
      replacePartByAdapter(name);     // replacePart(name, PART_ADAPTERS[name])
    } else {
      replace(name, CONTROL_ADAPTERS[name]);
    }
  }
}
```

The root wrapper puts the library's providers above every React root and renders no element of its
own (`react-src/MuiRoot.tsx`, shortened):

```tsx
const muiCache = createCache({ key: 'mui', container: document.head, prepend: false });

export function createMuiRoot(themes: PageThemes) {
  return function MuiRoot({ children }: { children?: React.ReactNode }) {
    const theme = pageTheme(themes);
    const twoSchemes = hasBothSchemes(theme);
    return (
      <CacheProvider value={muiCache}>
        <ThemeProvider theme={theme} colorSchemeNode={null} storageManager={null} defaultMode={pageMode()}>
          {twoSchemes && <ModeSync />}
          <LocalizationProvider dateAdapter={AdapterDayjs} adapterLocale={pageLocale(themes)}>
            {children}
          </LocalizationProvider>
        </ThemeProvider>
      </CacheProvider>
    );
  };
}
```

- **`registerRootWrapper(wrapper, { order? })`** (`bridge/root-wrapper.ts`) puts a component — the
  library's theme provider, intl provider, CSS-in-JS cache — above the content of every React root
  the bridge renders: each control mounted with `mount`, and the tooltip host. Nested controls render
  through `TLChild` inside their parent's tree and portals inherit the context of the tree they are
  created in, so both are covered as well. A wrapper must render its `children`.
- **`replacePart(name, component)`** (`bridge/parts.ts`) draws the part with the given component
  wherever a control draws it (`usePart`); the component takes the props of the part
  (`PartProps[name]`). See [Parts: the atoms of the React UI](doc:view-layer/parts#the-registry).
- **`replace(name, component)`** (`bridge/registry.ts`) renders the component name with the given
  component instead of the TopLogic one. The replacement receives the same props (`TLCellProps`) and
  runs in the same control context. The compositions of TopLogic obtain their child controls through
  the registry (`TLChild`), so a replaced select also appears inside forms, dialogs and tables.
  A replacement that does not reproduce a form of the state - the select in the shape of a button
  marking several options (`display` and `multiSelect` of `DropdownSelectState`), say - hands that state to the TopLogic
  component, which `getRegisteredComponent(name)` returns regardless of the replacement.
- **`useFormLayout()`** (`bridge/form-layout.ts`) returns what the form layout (`TLFormLayout`)
  around a control tells its fields through `FormLayoutContext`: whether the form is read-only and
  the label position it resolved for fields that state none. A replacement of `TLFormField` reads
  it to omit the required mark, the messages and the help in a read-only form and to place the
  label as `TLFormField` does. With `FieldLabelContext` (`bridge/field-label.ts`) such a frame
  names its input by the label, as `TLFormField` does.
- **`ButtonDefaults`** and **`useButtonDefaults()`** (`bridge/button-defaults.ts`) carry what a
  container suggests to the buttons inside it: the appearance (`ghost` in a toolbar and an app bar,
  `secondary` in the button bar of a window), the icon-only presentation of a compact toolbar, and
  `menu-item` inside a menu. The button controls resolve these defaults before they draw the part
  `Button`, so a part adapter receives the resolved `appearance` and `display`. A replacement of a
  container (`TLAppBar`, `TLWindow`) provides the defaults to its buttons with
  `<ButtonDefaults appearance=… iconOnly=…>`. A menu entry carries the role and the roving tabindex
  `menuItemProps` returns (part of `buttonPartAttributes`), by which the menu's keyboard navigation
  (arrows, Escape) finds it.
- **`popupAnchorOf(element)`** (`bridge/menu-trigger.ts`) answers where the popup opened by a button
  stands, and which element takes the focus when it closes: the button itself, or for an entry of the
  overflow menu of a toolbar, which closes when an entry is chosen, the button of that menu. A
  replacement of a control that opens a popup from a button places the popup there.
  **`displayedAnchor(id)`** gives the same answer for a menu the server opens at the element with that
  ID (`anchorId` of `TLMenu`), as long as that element is hidden in a closed menu.
- **`useFloatingFrame()`**, **`FloatingFrame`**, **`FloatingRail`** (`bridge/floating-anchor.ts`)
  make a container a frame for floating elements: the rails around its body take an element floating
  over a corner of the body (a floating action button), which then stays in place while the body
  scrolls. `TLPanel` and `TLWindow` are frames; a replacement of `TLWindow` renders the rails directly
  before and after its scrolling body and the content inside `FloatingFrame`, as `MuiWindowAdapter.tsx`
  does. A floating element finds its rail with `useFloatingAnchor(edge)`.
- **`useHeadBar()`**, **`HeadBar`**, **`HeadOffer`**, **`useOfferedHead(controlId)`**, **`HeadPart`**
  (`bridge/head-bar.tsx`) make [one head on a phone](doc:view-layer/mobile#one-head-on-a-phone) out of
  the bar of a container and the head of its content. A container with a bar (`TLAdaptiveDetail`,
  `TLChatDock`) renders `HeadBar` with its way back, a title and its commands, and offers its head to
  the control below with `<HeadOffer head={bar.head} to={controlId}>`. A control with a head (`TLPanel`)
  asks for it with `useOfferedHead`: given one, it draws no head but puts its title and its commands
  there with `HeadPart` and says with `useHeadTitle` that it has a title. A control that arranges
  others passes the offer on with `HeadOffer` to the child at its upper edge. A replacement that does
  not take part keeps working and shows its own head below the bar.
- **`useTransientOverlay(ref, active)`** (`bridge/transient-overlay.ts`) reports the element of a
  transient overlay - a snackbar while it shows a message - so that floating actions it would cover
  move aside. A replacement of `TLSnackbar` reports its element the way `TLSnackbar` does; one whose
  element changes while shown (a new element per message, as `MuiSnackbarAdapter.tsx` keys it) calls
  `registerTransientOverlay(element)` for each element instead. A replacement of
  `TLFloatingAction` moves aside with `useOverlayClearance(ref, edge, layout)`, the shift
  `TLFloatingAction` applies (`useTransientOverlayRects()` and `clearance(…)` underneath).
- **`useDisplayTime(duration)`** (`bridge/display-time.ts`) returns the remaining display time of a
  message that goes by itself (`null` while it stays) and the handlers (`holdProps`) by which pointing
  at it and the keyboard focus within it hold it. Used in a component mounted anew for each message
  (`key={generation}`), so that nothing held outlives its message. **`useScrollsVertically(ref)`**
  (`bridge/element-size.ts`) tells whether an element has more content than it shows: while it does,
  it is a tab stop with a name.
- **`useScrollArea()`** (`bridge/scroll-area.ts`) returns the ref for a scrolling element with the
  class `tl-scroll-area` (see
  [showing that content goes on](doc:view-layer/new-ui-element#showing-that-content-goes-on)). A
  replacement of `TLWindow` gives both to its scrolling body, as `MuiWindowAdapter.tsx` does: a
  dialog may ask for a decision on a text the user has not seen in full.
- **`useChildStates(controls)`** and **`useChildCommand()`** (`bridge/child-states.ts`) let a
  container draw child controls with components of its own instead of rendering them with
  `TLChild`: the first reads their live states (the `ButtonState` of an action: label, icon,
  disabled, hidden), the second sends a command to a child (`click` presses a button).
- **`<ThemeIcon encoded={…}/>`** (`bridge/ThemeIcon.tsx`) renders a theme image from the encoded
  form a control sends in its state (`ButtonState.image`, the icons of menu entries and tabs, …): an
  icon font class, an image file, or nothing for the invisible image. An adapter passes the element
  to the library wherever the library takes an icon.

### A control adapter

A part adapter takes the props of its part, see
[Parts: the atoms of the React UI](doc:view-layer/parts#a-part-adapter). A control adapter reads
the typed state with `useTLState<Partial<XStateJson>>()` — the state types are exported by
`tl-react-bridge` — and sends commands with `useTLCommand()` (shortened from
`react-src/adapters/MuiAlertAdapter.tsx`):

```tsx
import { React, useTLState, useTLCommand, useI18N, TLChild, ThemeIcon, rootClassName } from 'tl-react-bridge';
import type { TLCellProps, AlertStateJson, ChildControlJson } from 'tl-react-bridge';
import Alert from '@mui/material/Alert';
import AlertTitle from '@mui/material/AlertTitle';

/** Command dismissing the alert. */
const CMD_DISMISS = 'dismiss';

/** Argument of CMD_DISMISS: the generation of the content dismissed. */
const ARG_GENERATION = 'generation';

const MuiAlertAdapter: React.FC<TLCellProps> = ({ controlId }) => {
  const state = useTLState<Partial<AlertStateJson>>();
  const sendCommand = useTLCommand();
  const i18n = useI18N(I18N_KEYS);
  const generation = state.generation ?? 0;
  const dismiss = () => sendCommand(CMD_DISMISS, { [ARG_GENERATION]: generation });

  if (state.hidden === true) return null;
  const actions: ChildControlJson[] = state.actions ?? [];
  return (
    <Alert id={controlId} className={rootClassName(state)} severity={state.variant ?? 'info'}
      icon={state.icon ? <ThemeIcon encoded={state.icon} className="tl-icon-md" /> : undefined}
      onClose={state.closable === true ? dismiss : undefined}
      closeText={i18n['js.alert.dismiss']}>
      {state.title && <AlertTitle>{state.title}</AlertTitle>}
      {state.message}
      {actions.map(action => <TLChild key={action.controlId} control={action} />)}
    </Alert>
  );
};
```

Theme images reach an adapter in their encoded form (`state.icon`, `state.image`); `ThemeIcon` from
`tl-react-bridge` turns them into an element the library shows as its icon. Embedded controls — the
action buttons of the alert — are rendered with `TLChild` and draw their parts, replaced or not.
Text that the library cuts off with `text-overflow: ellipsis` (or a `line-clamp`) needs no tooltip
declaration: the tooltip host offers the full text of a cut-off element by itself; `TOOLTIP_ATTR`
with `TOOLTIP_WHEN_ATTR` = `WHEN_TRUNCATED` is for a label that is hidden or clipped without an
ellipsis.

The tooltip of a disabled button or menu entry says why it is disabled. A library that turns off the
pointer on a disabled button (`pointer-events: none`) hides that reason: turn the pointer on again for
a disabled element carrying `TOOLTIP_ATTR`, and drop the press yourself where the element is no
`<button>` (`buttonBaseRootStyle` in `react-src/adapters/button-look.ts`).

A field adapter reads and writes its value through `useTLFieldValue()`, which sends `valueChanged`
and so makes the library component part of the form's edit and save cycle. A field that is not
editable shows its value with the part `FieldValue`, as the TopLogic fields do (shortened from
`react-src/adapters/MuiSliderAdapter.tsx`, which in addition shows the label of the value beside
the slider):

```tsx
const state = useTLState<Partial<SliderStateJson>>();
const FieldValue = usePart('FieldValue');
const inputId = fieldInputId(controlId);
const labelProps = useFieldLabelProps(controlId, inputId);
const [value, setValue, flush] = useTLFieldValue({ debounceMs: state.debounceMs ?? VALUE_DEBOUNCE_MS });

if (state.hidden === true) return null;
if (showsValueOnly(state)) {
  return <FieldValue id={controlId} className={rootClassName(state) || undefined} text={state.valueLabel ?? ''} />;
}
return <Slider id={controlId} value={typeof value === 'number' ? value : min} min={min} max={max}
  onChange={(_event, newValue) => setValue(newValue as number)} onChangeCommitted={() => void flush()}
  disabled={state.disabled === true}
  color={state.hasError === true ? 'error' : state.hasWarnings === true ? 'warning' : 'primary'}
  className={rootClassName(state)}
  slotProps={{ input: { id: inputId, ...labelProps, ...fieldAriaProps(state) } }} />;
```

A field choosing from options (`DropdownSelectState`) takes its value and the ways to change it from
`useChoiceValue()`: `value`, `press(option)`, `choose(options)`, `add(options)`, `move(from, to)` and
`enterText(text)`. An edit is shown at once, and the next one starts from it until the server has
answered, so that edits in quick succession do not undo each other; a refused edit returns to the value
of the server. The list of a multi-valued dropdown lets the user mark several options and take them
together ([taking several options at once](doc:view-layer/forms#display-variants-of-input-fields));
an adapter reproduces it with the hook `useListMarking` (the marks, the gestures `click` and `move`)
and takes the marked options with one `add(options)`, as `MuiDropdownSelectAdapter` does. A list of
its own moves its cursor by the rules of `moveListCursor` (no wrapping around, pages, Home and End) and
lets the pointer take the cursor only when `usePointerMoved` says the pointer itself was moved. Any other
control sending the whole value an edit leads to (the order of tiles, the columns of a grouping) gets
the same from `usePendingValue(read)`.

Options may come in groups (`groups` of the state, `group` of an option). An adapter showing every
option divides them with `optionBlocks(options, groups)` and wraps the options of a group in an
`OptionGroupBlock`, which shows the heading and names the group by it, as `MuiChoiceGroupAdapter` and
`MuiSegmentedChoiceAdapter` do; `optionGroupsClass(horizontal)` lays the blocks out. A list takes the
grouping of its library, see `groupProps` in `MuiDropdownSelectAdapter`. Chosen values are shown group by
group by `OptionValues` with `groups`, or by `valueBlocks`, `ValuesLead` and `ValuesBreak` where the
adapter draws them itself. `useRadioSegments` is the keyboard operation of a bar of segments, across the
bars of all groups.

The label of the surrounding form field refers to the input through `useFieldLabelProps`.
`showsValueOnly` and `fieldAriaProps` are shared helpers of the module
(`react-src/adapters/field.tsx`) deciding whether a field shows its value only and mapping the
error, warning and mandatory flags of a field.

`rootClassName(state, …classes)` appends the CSS class configured for the control (`cssClass`) to
the component's own classes — use it on the root element of every control adapter. A part receives
the class in its `className` prop.

### The replaceable components

The state contract is `com.top_logic.layout.react/src/main/java/com/top_logic/layout/react/state/state.proto`,
**the source of truth**: its file header lists the components with a state message, and each message
documents every property, its type, its default (an absent property has its documented default) and
the commands the component sends. The controls a library replaces as a whole:

| Component | State message |
|---|---|
| `TLDatePicker` | `DatePickerState` |
| `TLSelect` | `SelectState` |
| `TLDropdownSelect`, `TLSegmentedChoice`, `TLChoiceGroup` | `DropdownSelectState` |
| `TLTabBar` | `TabBarState` |
| `TLAccordion` | `AccordionState` |
| `TLWindow` | `WindowState` |
| `TLDialog` | `DialogState` |
| `TLPopover` | `PopoverState` |
| `TLMenu` | `MenuState` |
| `TLSnackbar` | `SnackbarState` |
| `TLAlert` | `AlertState` |
| `TLFormField` | `FormFieldState` |
| `TLText` | `TextState` |
| `TLAppBar` | `AppBarState` |
| `TLBreadcrumb` | `BreadcrumbState` |
| `TLSlider` | `SliderState` |
| `TLFloatingAction` | `FloatingActionState` |
| `TLDataList` | `DataListState` |
| `TLSideRail` | `SideRailState` |
| `TLSideRailSections` | `SideRailSectionsState` |

The typographic role of a `TLText` (`TextState.variant`) is a role of the type scale of the design
system - `display`, `heading-lg`, `heading-md`, `heading-sm`, `body`, `body-strong`, `label`,
`label-strong`, `overline`, `code` - not a style of the library. An adapter of `TLText` draws each
role in the style of its library that serves the same purpose; the theme maps the library's
typography onto the tokens of these roles
([Typography tokens](doc:view-layer/theme-tokens#typography-tokens)).

The header also lists the atomic controls `TLButton`, `TLToggleButton`, `TLCheckbox`,
`TLTextInput`, `TLPasswordInput`, `TLNumberInput`, `TLOptionChips`, `TLProgress`, `TLAvatar` and `TLDivider`. Their look is
drawn by parts ([Parts and controls](#parts-and-controls)); a library replaces those parts.

The shared parts are `ControlState` (`hidden`, `cssClass`), `FieldState` (value, `editable`,
`disabled`, `mandatory`, error and warning flags, label, placeholder, …), `TypingFieldState` (debounce, send on
blur) and `ChildControl` (a control embedded in the state of another one, rendered with
`<TLChild control={…}/>`). The TypeScript types are generated into
`com.top_logic.layout.react/react-src/state/control-state.ts`, named after the message with the
suffix `Json` (`ButtonState` → `ButtonStateJson`); enumerations appear there as string unions
(`ButtonStateJson.Appearance` is `'primary' | 'ghost' | 'link'`). The generated types declare every
property as present, but a control sends only the properties that differ from their default — read
the state as `Partial<XStateJson>`.

## Level 3: new UIElements only for widgets without a TopLogic counterpart

If the customer has a widget TopLogic has no counterpart for (a stepper, a KPI tile), build a
`UIElement` + `ReactControl` + component as described in [A new `UIElement` with a client component of its own](doc:view-layer/new-ui-element). Make
it generic and parameterized by configuration, not tailored to one view.

## What to avoid

- **No parallel element set** (`<acme-button>`, `<acme-field>`, …). It duplicates the binding and
  synchronization logic, makes views unportable and forces every fix in TopLogic to be repeated. The
  view describes *what* is shown; the adapter module decides *how* it looks.
- **The complex compositions stay TopLogic's.** `TableViewControl`, the fill/layout contract, the
  window manager, drag and drop and the keyboard scopes are styled through tokens and `css-class`,
  not rebuilt on a foreign grid or layout system. That would be a project of its own.

## Requirements on the customer library

- **One React instance.** The library is bundled against the React of `tl-react-bridge`:
  `vite.config.ts` aliases `react`, `react-dom` and `react/jsx-runtime` to shims that re-export from
  `tl-react-bridge` (matching the bare specifiers exactly), and `tl-react-bridge` is `external`. See
  `com.top_logic.layout.react.mui/vite.config.ts` and `react-src/react-*-shim.ts`, or the same
  setup in `com.top_logic.layout.react.wysiwyg` and `com.top_logic.layout.react.chartjs`. The
  library's React peer version must match the bridge's (`react` in
  `com.top_logic.layout.react/package.json`). The `react/jsx-runtime` shim re-exports the automatic
  JSX runtime the bridge exports (`export { jsx, jsxs, Fragment } from 'tl-react-bridge'`), which
  the prebuilt code of a library calls; `React.createElement` is no substitute, since it reads the
  key argument of `jsx(type, props, key)` as children. The `react` and `react-dom` shims name the
  complete public API of React and react-dom, since a library reads it from a namespace import,
  partly under computed names (see `com.top_logic.layout.react.mui/react-src/react-shim.ts` and
  [New React control module](doc:engine/new-react-module)).
- **Controlled components only.** The state belongs to the server. A component that keeps state of
  its own (an uncontrolled input, a self-managed open or selected flag) is used in its controlled mode
  (`value` + `onChange`, `open` + `onOpenChange`), otherwise it drifts away from the server.
- **Global CSS.** Resets and generic class names of the library can collide with the TopLogic
  stylesheets. Load the library's stylesheet through `ClientResources` and check it for side effects
  early. Its rules belong to the cascade layer of the component library (`layer="mui"` on the
  `<stylesheet>`, or a layer of its own in the layer order, see
  [Theme tokens in React stylesheets](doc:view-layer/theme-tokens#cascade-layers)), not unlayered: unlayered rules win
  against every layered rule, so an unlayered reset would override the engine and the library
  everywhere.
- **CSS-in-JS.** Styles a library writes into the page at runtime are unlayered unless the library
  puts them into a layer. Unlayered, they win against every stylesheet of the engine, whatever the
  specificity. Configure the library to write into the layer of the component library, as the
  Material UI module does with its emotion cache (`MuiRoot.tsx`), and let it append its style
  elements to the end of `<head>`: a layer mentioned before the layer order statement of the page
  takes its position from that first mention.
- **Portals, focus, outside press.** Dialogs and popovers that portal into `document.body` must
  cooperate with the focus trap (`useFocusTrap`; a portaled popup anchored inside a modal surface
  carries `anchoredOverlayProps`), with closing on an outside press (`useCloseOnOutsidePress`; a
  press in a popup carrying `anchoredOverlayProps` does not close the surfaces it was opened from)
  and with the window manager. Most integration defects are to be expected here.

## Behaviour details and limits

- **A selector of your own** (a component for a tree or a table whose selection follows the cursor) asks
  `useChoiceReplacesSelector()` of `tl-react-bridge` before it selects at an arrow key. It answers `true` where
  choosing an entry replaces the selector by the detail: in an `<adaptive-detail>` on a phone, and in the
  frame of a `<tile-stack>` whose selection opens the next frame. The arrow keys then only move the cursor,
  and Enter or Space selects. A container of your own that exchanges a selector for its detail says so with
  the provider `<ChoiceReplacesSelector value={true}>` around the selector.
- **A menu of your own** keeps the keyboard with `useMenuFocusKept(ref, open)`: the entries of an open menu
  follow their commands, and when the focused entry vanishes, the first one takes the focus. `Menu` of the
  bridge does this itself. `useBarFocusOfTrigger(open, () => trigger)` covers the trigger that leaves the
  page with the last command of the menu.
- **A bar of your own** (an app bar, a title bar, a button bar) takes the `ref` returned by
  `useBarFocus(controlId)`: when the toolbar in it leaves with its last command, the bar takes the keyboard
  focus of that command, and Tab continues there. Without it the focus falls to the page body.

- **Wrapper order.** The wrapper with the lowest `order` is the outermost one; wrappers of equal
  order nest in registration order, the first registered outermost (default order
  `DEFAULT_ROOT_WRAPPER_ORDER` = 0).
- **Late wrapper registration.** A wrapper registered after controls are mounted takes effect
  immediately: the mounted roots re-render with the extended chain. Since that changes the element
  tree above the control, the subtree is remounted and loses its local React state (the server state
  is kept). Register wrappers when the script loads.
- **Replacement precedence.** A `replace` wins over every `register` of the same name, and a
  `replacePart` over every `registerPart` of the same part, independent of the order in which the
  scripts load. A second registration or a second replacement of the same name logs a console
  warning; the later one wins.
- **Lookup timing.** A top-level control looks up its component when it is mounted, a nested control
  and every part each time they are rendered. Register replacements when the script loads, before
  the page's controls are mounted.
- **What a control draws with its own markup keeps the TopLogic look.** A replacement of a part
  reaches what is drawn through `usePart`, a replacement of a control what is rendered through
  `TLChild`. The buttons, checkboxes, text boxes, chips, toggles, dividers and busy indicators of
  the compositions are parts. The maximize and close buttons of a window's title bar are drawn by
  the window itself: `TLWindow` draws them as plain `<button>`s, `MuiWindowAdapter` as MUI
  `IconButton`s. To restyle them, replace `TLWindow` (or style them through tokens).
- **Field values are untyped.** `value` is declared in `FieldState` as `json` and is `unknown` in
  TypeScript for every field; msgbuf cannot narrow an inherited field. Its shape is documented per
  message (a string for `TextInputState`, `true`/`false`/`null` for `CheckboxState`, a list of
  options for `DropdownSelectState`, …) — cast accordingly.
- **A field that cannot be edited is read-only or disabled.** A field that cannot be edited has
  `editable: false`. Usually it displays its value only (a form in view mode) — map that to the
  library's read-only prop. If it additionally has `disabled: true`, it is shown as an inactive
  input (an attribute whose dynamic visibility computes "disabled" in edit mode) — map that to the
  library's disabled prop. A field is never both editable and disabled.
- **A partial adapter is legitimate.** An adapter maps what the library can express and documents
  what it drops (the MUI date picker has no warning color). The server state stays complete
  regardless.

## Extending the contract (engine developers)

A part is added by its props interface in `bridge/parts.ts`, its entry in `PartProps`, a default
registered in `controls-entry.ts`, the adapters of the library modules and their tests, see
[Adding a part](doc:view-layer/parts#adding-a-part-engine-developers).

To make another control replaceable as a whole:

1. Add its state message to `state.proto` (extending `ControlState` or `FieldState`), document
   every property, and add the component to the list in the file header. The file carries
   `option TypeScript = "../../../react-src/state/control-state.ts"`; the msgbuf generator of the
   module's build (`msgbuf-generator-maven-plugin`, version `msgbuf.version` of the root `pom.xml`)
   writes the Java message classes and the TypeScript types. Export the new type from
   `react-src/bridge-entry.ts`.
2. In the Java control, publish every key through the generated constants
   (`putState(ButtonState.LABEL__PROP, label)`) instead of string literals.
3. In the component, read the state with `useTLState<Partial<XStateJson>>()`.
4. Extend `test.com.top_logic.layout.react.state.TestControlStateSchema`: drive the control
   through its setters and check that every key of its state (`stateAsJSON()`, or a subclass
   recording its `putState` calls) is declared in the message (`assertDeclared`; for lists and
   embedded controls `assertEachDeclared` and `assertChild`).
5. An enumeration sent to the client is declared in the message with `@Name("…")` on each constant,
   spelled as the external name of the Java enum (`ExternallyNamed`); the test compares both with
   `assertSameNames`.

The Java state classes are used for their property constants only: `ReactControl` keeps its state
as a map and sends patches of it.

## The Material UI module

`com.top_logic.layout.react.mui` (artifact `tl-layout-react-mui`) draws every part and renders every
replaceable control with [Material UI](https://mui.com/) — a complete adapter module for a real component library. It
uses only MIT-licensed packages: `@mui/material`, `@mui/x-date-pickers`, `@emotion/*` and `dayjs`.
An application that wants the Material UI look depends on it and installs it with its own theme
(see [An application on Material UI](#an-application-on-material-ui)).
The step-by-step recipe for an application in a customer's MUI theme, including customer-specific
components, is [A TopLogic React application in a customer's Material UI theme](doc:view-layer/mui-customer-theme).

| Path | Content |
|---|---|
| `react-src/mui-entry.ts` | the entry of the bundle `tl-react-mui`: `installMui` and the re-exports of Material UI |
| `react-src/install.ts` | `installMui`: theme, derived properties, root wrapper, the selected replacements of parts (`PART_ADAPTERS`) and controls (`CONTROL_ADAPTERS`) |
| `react-src/themeProperties.ts` | derives the styling properties of the TopLogic components from the MUI theme and writes them into the page |
| `react-src/MuiRoot.tsx` | the root wrapper: emotion cache, MUI theme and date localization |
| `react-src/adapters/` | one adapter per part and per replaced control, each with a test (`*.test.tsx`: the props of a part drawn as its interface states, the wire of a control); tests mounting the TopLogic controls with the MUI parts (`checkboxes.test.tsx`, `chips.test.tsx`, …); the shared helpers are `field.tsx` (field state, typing fields), `choice.tsx` (selection fields) and `window-frame.ts` (moving and resizing a window) |
| `react-src/react-*-shim.ts` | the shims the aliases of `vite.config.ts` point to; `react-shim.ts` and `react-dom-shim.ts` name the complete public API, as prebuilt library code needs |
| `src/main/webapp/WEB-INF/conf/tl-layout-react-mui.conf.config.xml` | `ClientResources` registration of the bundle under the import specifier `tl-react-mui` |

Loading the bundle changes nothing on the page; `installMui` does. How it attaches Material UI:

- **Root wrapper.** `MuiRoot` nests an emotion `CacheProvider`, a `ThemeProvider` and the
  `LocalizationProvider` of the date pickers. It renders no element of its own, since it sits above
  every React root and an element there would break the fill layout. For the same reason there is
  no `ScopedCssBaseline`, and no global `CssBaseline`, whose reset would collide with the TopLogic
  stylesheets. The emotion cache appends its styles to the end of `<head>` and wraps every rule of
  Material UI in the cascade layer `mui` (as MUI's `StyledEngineProvider` with `enableCssLayer`
  does; that provider is not used, since it writes the theme's CSS variables to the start of
  `<head>`, before the layer order of the page), which the page orders after the layer `tl` of the TopLogic stylesheets
  ([Theme tokens in React stylesheets](doc:view-layer/theme-tokens#cascade-layers)): MUI wins on its own elements,
  whatever the specificity, and an application's `css-class` rule, which is unlayered, wins against
  MUI. The theme is the application's theme passed to
  `installMui` (with CSS variables), in the language of the page (`<html lang>`, German or
  English).
- **Light and dark.** The mode of the page belongs to the UI theme in effect, which writes it to
  `<html>` as `data-tl-mode` (`light`, `dark`) and changes it without a page reload when the user
  selects another UI theme, or when the operating system changes its preference while the UI theme
  follows it. The MUI theme's color schemes use the selector `[data-tl-mode="%s"]`
  (`colorSchemeSelector`, replacing the one of the customer's `cssVariables` options; their other
  options are kept), so MUI's dark variables apply under `[data-tl-mode="dark"]` and its light
  ones under `:root, [data-tl-mode="light"]`. The `ThemeProvider` writes nothing to `<html>`
  (`colorSchemeNode={null}`), keeps no mode in the local storage (`storageManager={null}`) and
  starts in the page's mode; for a theme with both schemes, `ModeSync` sets the mode of MUI's color
  scheme context (`useColorScheme`) on each change of `data-tl-mode`, from one `MutationObserver`
  shared by all React roots. A theme with one scheme is in effect in every mode, and `installMui`
  holds the page in its mode (`lockMode` of `tl-react-bridge`, see below).
- **Holding the page in one mode.** `lockMode(mode)` of `tl-react-bridge` (`'light'`, `'dark'`,
  `null` to release) calls the `lockMode` function of the page's theme script (`window.tlTheme`,
  `UIThemeService.LOCK_MODE_FUNCTION`). While the page is held, `data-tl-mode` names the held mode,
  and a requested UI theme of the other color scheme — selected by the user or answering the
  operating system — is represented by the UI theme of the held mode
  (`UIThemeService.getModeTheme`: the theme answering the system's preference for that mode, else
  the first theme of that mode). So the roles of the design system and the tokens of the UI themes
  all resolve in the held mode, and a library rendering in one color scheme of its own leaves no
  part of the page in the other one. The selection is not changed on the server; selecting a theme
  or following the operating system keeps working within the held mode, and releasing the page
  puts the requested theme back into effect.
- **Overlays.** Windows and dialogs keep the TopLogic window manager: MUI supplies the look
  (`Paper`, `DialogTitle`, `DialogContent`, `DialogActions`), while positioning, moving and
  resizing, the focus trap, Escape and the stacking stay with TopLogic. MUI's `Modal` is not used,
  since every one of its mechanisms already has an owner. Menus are positioned with `usePopover`
  and close through `useCloseOnOutsidePress`, like `TLMenu`. Popups of selects and date pickers
  carry `anchoredOverlayProps`, so the focus trap of a surrounding window accepts them and a press
  in them does not close a popover they were opened from.
- **Container context.** The form field frame reads `useFormLayout()`; the app bar and the window
  provide `ButtonDefaults` to their buttons, so the button controls resolve the same appearance as
  under the TopLogic components, and the part `Button` draws a menu entry with the attributes of
  `buttonPartAttributes`.

The wire tests and the tests of `installMui` run with vitest (`npm test` in the module directory).

### An application on Material UI

An application brings its MUI theme in a React module of its own that depends on
`tl-layout-react-mui`. `com.top_logic.demo.react.mui` (artifact `tl-demo-react-mui`) is such a
module, in exactly the shape of a customer project:

| Path | Content |
|---|---|
| `react-src/customerTheme.ts` | the application's MUI theme (`createTheme` options; here the theme of MUI's "Onepirate" template) and its fonts (Fontsource packages) |
| `react-src/demo-mui-entry.ts` | `installMui({ theme: customerTheme, replace: 'all' })` |
| `vite.config.ts` | library build; `tl-react-bridge` and `tl-react-mui` external, Material UI resolved to `tl-react-mui` |
| `tsconfig.json` | `paths` for the types of `tl-react-bridge` and `tl-react-mui` |
| `src/main/webapp/WEB-INF/conf/tl-demo-react-mui.conf.config.xml` | the bundle (`requires="tl-react-mui"`) and its stylesheet (the fonts) |

The module needs neither React shims nor Material UI packages of its own: its bundle holds the theme
and the fonts only (the JavaScript is under 2 kB).

The entry calls `installMui` once, when the bundle loads:

```ts
import { installMui } from 'tl-react-mui';
import customerTheme from './customerTheme';

installMui({ theme: customerTheme, replace: 'all' });
```

`installMui(options: MuiOptions): void` takes

- `theme: ThemeOptions` — the options of the application's theme, as `createTheme` takes them,
  functions included (e.g. a `typography` computed from the palette);
- `replace?: 'all' | readonly ComponentName[]` — the parts and controls rendered with Material UI,
  `'all'` (the default, `ALL_COMPONENTS`) or a selection of `COMPONENT_NAMES`, typed as the union
  `ComponentName`: the 16 part names ([The parts](doc:view-layer/parts#the-parts)) and the 17
  names of those of [the replaceable components](#the-replaceable-components) that have an adapter
  (`CONTROL_ADAPTERS` of `react-src/install.ts`), e.g. `replace: ['Button', 'Checkbox', 'TLWindow']`. A part is drawn
  with Material UI wherever a control draws it, a control is replaced as a whole. What is not
  selected keeps its TopLogic rendering and follows the theme through the derived properties.

A second call fails, as does a name without adapter: the installation is made once, before the
controls of the page are mounted, and cannot be changed afterwards.

**One Material UI for the page.** The bundle `tl-react-mui` re-exports Material UI:
`export * from '@mui/material'` (which contains `@mui/material/styles` and the `colors` namespace)
and `export * from '@mui/x-date-pickers'`. The theme and the MUI-based controls of the application
import Material UI from there, not from npm packages of their own:

```ts
import { colors } from 'tl-react-mui';
import type { ThemeOptions } from 'tl-react-mui';
```

So they share one instance of Material UI with the adapters — and with it the theme, the emotion
style cache and the date localization of the root wrapper. A control of the application written
with MUI components (`import { Button, Stack, styled } from 'tl-react-mui'`) renders inside the root
wrapper like the adapters do and is styled by the same theme. Emotion is not re-exported: styles
are written with MUI's `styled`, `sx` or `css`.

The vite configuration of the application's module keeps `tl-react-mui` external and resolves the
imports of a library that uses Material UI to it — the entry points `@mui/material`,
`@mui/material/styles` and `@mui/x-date-pickers`, whose exports `tl-react-mui` has. Every other
import of `@mui/…` or `@emotion/…` (e.g. `@mui/material/Button`) fails the build, since it would
bundle a second copy of Material UI with a theme and a style cache of its own
(`com.top_logic.demo.react.mui/vite.config.ts`, shortened):

```ts
const TL_REACT_MUI = 'tl-react-mui';
const MUI_ENTRY_POINTS = ['@mui/material', '@mui/material/styles', '@mui/x-date-pickers'];

function sharedMaterialUi(): Plugin {
  return {
    name: 'shared-material-ui',
    enforce: 'pre',
    resolveId(source) {
      if (MUI_ENTRY_POINTS.includes(source)) return { id: TL_REACT_MUI, external: true };
      if (/^@(mui|emotion)\//.test(source)) this.error(`'${source}' would bundle a second copy of Material UI`);
      return null;
    },
  };
}

export default defineConfig({
  plugins: [sharedMaterialUi()],
  build: {
    lib: { entry: 'react-src/demo-mui-entry.ts', fileName: () => 'tl-demo-react-mui.js',
      cssFileName: 'tl-demo-react-mui', formats: ['es'] },
    outDir: 'src/main/webapp/script',
    emptyOutDir: false,
    rollupOptions: { external: ['tl-react-bridge', TL_REACT_MUI] },
  },
});
```

A module with React code of its own (an MUI-based control) compiles its JSX with
`@vitejs/plugin-react` in the classic runtime and needs `@types/react` for the type checker; the
React shims of [New React control module](doc:engine/new-react-module) only when it bundles a third-party library
that imports `react` itself (see [A TopLogic React application in a customer's Material UI theme](doc:view-layer/mui-customer-theme#building-jsx)).

The re-export makes the bundle contain all of Material UI, not only the components the adapters use:
about 1.23 MB (gzip about 306 kB) instead of about 0.98 MB (gzip about 251 kB) with the adapters alone. The difference is what
lets an application use any MUI component without a second copy.

`tl-demo-react` includes the demo module with the Maven profile `mui` (off by default):

```bash
mvn -B install -pl com.top_logic.layout.react.mui,com.top_logic.demo.react.mui,com.top_logic.demo.react -P mui
MAVEN_ARGS=-Pmui   # start the app with the same profile, see engine/demo-apps
```

### Following the MUI theme

The application's MUI theme is the single source of the look. The MUI components render with it
unchanged; the TopLogic components that are not replaced — tables, trees, panels, the
sidebar, toolbars, layouts — follow it through their styling properties:

- `themeProperties(theme)` computes, for each color scheme of the theme, values for the roles of
  the design system (`--tl-…`, `tokens.css`) and for the tokens of the UI themes (`--text-primary`,
  …, `tl-react-theme.config.xml`), the way MUI computes the corresponding values of its own
  components. Only properties that exist are set; aliases (`<ref>` tokens) follow the token they
  name.
- `installThemeProperties(theme)` writes them as one `<style id="tl-mui-theme-properties">` to the
  end of `<head>` when `installMui` runs, inside `@layer mui { … }`. The layer `mui` comes after the
  layer `tl` of the theme styles and the TopLogic stylesheets, so its values win; an application
  stylesheet setting one of the properties is unlayered and wins in turn. No build step and no theme
  of the `UIThemeService` is involved.
- A theme with a light and a dark scheme sets each for its mode of the design system
  (`[data-tl-mode]`), the mode the MUI components follow as well; a theme with one scheme sets it
  on `:root`, in effect in every mode, and holds the page in the mode of that scheme
  (`lockMode`), so that the properties it does not set — design-system roles such as the category
  colors, the tokens of the UI themes — are in that mode too: the page stays in that scheme, as the
  MUI components do.

The values of the theme are used as they are — there is no contrast correction. What is mapped:

| MUI value | Properties |
|---|---|
| `primary.main` | brand surface, interactive border, focus ring, link (`--tl-surface-brand`, `--tl-border-interactive`, `--tl-focus-ring`, `--tl-text-link`, `--button-primary`, `--button-secondary`, `--interactive`, `--focus`, `--link-primary`, …) |
| `primary.dark` | brand hover/active, link hover (MUI's hover of a contained button) |
| `primary.contrastText` | text and icons on the brand (`--tl-text-on-brand…`, `--text-on-color`, `--icon-on-color`) |
| `primary.main` at `action.selectedOpacity` (+ `hoverOpacity`) on the paper | brand-subtle surfaces, selected table rows and sidebar items (`--layer-selected`, `--layer-selected-hover`) |
| `error`/`warning`/`success`/`info` | text ← `main`, border ← `light`, surface ← `main` (dark scheme: `dark`), subtle ← `light` lightened by 0.9 (dark scheme: darkened) as the background of a standard alert, text on it ← `contrastText`; `--support-*`, `--text-error`, `--button-danger(-hover)` |
| `text.primary`/`secondary`/`disabled` | text roles, helper text; placeholder ← `text.primary` at 0.42 (dark: 0.5) as in an MUI input; border emphasis ← `text.primary` |
| `background.default` | page surface (`--tl-surface-base`, `--background`); `--layer` ← `action.hover` on it |
| `background.paper` | layer, nested layer, overlay, field surfaces (`--layer-01`, `--layer-02`, `--field`, `--color-surface`, `--focus-inset`) |
| `background.default` emphasized by 0.8 | inverse surface (`--background-inverse`, as a snackbar), its text ← contrast text |
| `divider` | separator (`--tl-border-separator`, `--border-subtle`) |
| `common.black`/`white` at 0.23 | control border (`--tl-border-control`, `--border-strong`), as an outlined input |
| `common.black`/`white` at 0.06 | surface of code and of the header cell of a table in a text (`--tl-surface-code`, `--tl-surface-header-cell`), translucent, so that they stand out on every surface |
| `action.hover`/`selected`/`focus` on the paper | interactive hover/selected/active surfaces (`--layer-hover`, `--background-selected`, `--layer-active`), opaque so that a frozen table cell hides what scrolls beneath it |
| `action.active`/`disabled`/`disabledBackground` | icons, disabled icons and borders, disabled surfaces |
| `typography.fontFamily`; `h6.fontFamily` | `--tl-font-family-sans`, `--font-family`; `--font-family-display` |
| `body2`, `caption`, `subtitle2`, `subtitle1`, `h6`, `h5`, `h4`, `h3` | body, label, panel title (`heading-compact-02`), headings and display sizes and line heights; the body size (`--tl-font-size-body`) in the normal density only |
| `shape.borderRadius` | `--tl-radius-sm`, `--tl-radius-md`, `--corner-radius`, `--border-radius-02` |
| `shadows[1]`, `[8]`, `[16]`, `[24]` | raised, popover/menu, drag, dialog shadow |
| heights of the MUI controls, in the normal density only | `--tl-size-control` ← a small outlined input: `body1` size × 1.4375 + 2 × 8.5px; `--tl-size-control-sm` ← a small button: `pxToRem(13)` × `button.lineHeight` + 2 × 4px; `--tl-size-row` ← a small table cell: `body2` size × line height + 2 × 6px + 1px border |
| `palette.mode` | `color-scheme` |

The rows of tables and trees are `--tl-size-row` high and follow the derived row height; the
heights of the bars (`--tl-size-bar`, `--tl-size-shell-bar`) and the spacing scale (`--spacing-0…`,
`--tl-space-…`) are not mapped: they stay the TopLogic ones. An application passes its own theme to
`installMui` and picks the replaced components with its `replace` option; everything not replaced
follows the theme through the derived properties.

#### The compact density

The four density roles derived from the theme - `--tl-font-size-body`, `--tl-size-control`,
`--tl-size-control-sm` and `--tl-size-row` (`DENSITY_ROLES` of `themeProperties.ts`) - are set in a
rule of their own for the normal density (`NORMAL_DENSITY_SELECTOR`): the page root unless it is
compact, and every element naming the normal density. In the compact density they keep the values
of the design system (24px controls and rows, 13px body text, see
[the two densities](doc:view-layer/theme-tokens#the-two-densities)), so that a switch of the density
needs no new stylesheet.

An MUI component with the keyboard focus gets the focus ring of the design system (`--tl-focus-ring`,
`--tl-focus-width`, `--tl-focus-offset`): MUI removes the outline of its buttons and shows the focus of
most of them by a ripple alone, so `installMui` sets the theme option `focusVisible`. A theme that sets
`focusVisible` itself keeps its own ring, and `focusVisible: false` turns the ring off.

The MUI components follow in the compact density by a table of metrics (`COMPACT_METRICS` of
`density.ts`): for each component and slot the sizes in tokens of the design system - fields
(`MuiInputBase`, `MuiOutlinedInput`, `MuiAutocomplete`, the fields of the date and time pickers,
`MuiInputAdornment`), labels and helper texts, buttons, icon buttons and toggle buttons, checkboxes,
radio buttons and switches, tabs, menu and list items, the text `body2`, the toolbar of the app bar,
an avatar in a button, and chips. `installMui` puts them in front of the `styleOverrides` of each
slot of the application's theme (`withCompactMetrics`). Each stands under the selector
`COMPACT_SELECTOR`, which the bundle `tl-react-mui` exports: the nearest element naming a density
names the compact one. Its conditions are in `:where()`, so a rule under it is as specific as the
slot alone. In the normal density the components keep the metrics of the theme unchanged.

A theme's own size for a slot therefore holds in the normal density, and in the compact density the
metrics of the table win against it for the properties they set. A theme gives a size for the
compact density under the same selector; following the metrics in the array of styles, it wins:

```ts
import { COMPACT_SELECTOR } from 'tl-react-mui';

MuiButton: {
  styleOverrides: {
    root: { minHeight: 40, [COMPACT_SELECTOR]: { minHeight: 28 } },
  },
},
```

MUI's own density mechanism (`unstable_enhanceDensity`) is not used: it scales the look of the
normal density as well, which is to stay the theme's.
