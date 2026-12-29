---
description: Read before writing or changing CSS of a React control or view - which theme tokens a stylesheet consumes (colors by role, typography, the radius tiers, the elevation scale), the two densities normal and compact (data-tl-density) with the tokens they set (size-control, size-row, font-size-body, space-cell-inset, space-chip-inset, ...), and the audit test enforcing them.
order: 35
---

# Theme tokens in React stylesheets

## How a token reaches the CSS

The design tokens of the React UI are declared in
`com.top_logic.layout.react/src/main/webapp/WEB-INF/conf/tl-react-theme.config.xml`, the
configuration of the `UIThemeService`. Each `<theme>` holds a list of tokens; a token is a `<color>`
(`#rrggbb`), a `<length>` (`0` or a number with a unit), a `<number>`, a `<text>` (a raw CSS value,
e.g. a shadow) or a `<ref>` naming another token.

`UIThemeService.writeThemeStyles` emits every token of every theme verbatim as `--<name>:<value>`
into an inline `<style>` element of the React page, in a block scoped by the theme's
`data-theme` attribute; the default theme is bound to `:root` in addition. So a token named
`corner-radius` is a custom property `--corner-radius` and is consumed as `var(--corner-radius)`.

A theme `extends` another one and overrides only the tokens that differ; the emitted block carries
the inherited tokens as well, so every theme declares the full set.

The stylesheets under `src/main/webapp/style/` are served as plain files — there is no build step
between the sheet and the browser, so what is written there is what the browser sees.

**Write `var(--name)` without a fallback.** A `var(--name, 0.5rem)` hides the fact that the theme is
missing the token: the page renders, silently ignoring the theme. A token the theme does not declare
is a defect to fix in the theme. No stylesheet declares a custom property of its own to vary a value
per element: such a value is either a role the element selects (a calendar event without a color of
its own takes the surface of its category, `data-tl-role="category-N"` reading
`--tl-category-N-surface`) or data set inline (a color the server sends for an event, with its text
color chosen by `textOn`).

## Cascade layers

The styles of the React page are ordered by CSS cascade layers, not by their position in `<head>`:

| Order | Layer | Rules |
|---|---|---|
| 1 | `tl` | the theme token blocks of the `UIThemeService`, the design system, the stylesheets of the engine modules and of the libraries they bundle (fonts, icon fonts) |
| 2 | `mui` | the rules of a component library rendering the UI: Material UI's emotion styles, its CSS variables, the styling properties derived from the MUI theme (`tl-mui-theme-properties`), the rules of a customer's `styled` components and `styleOverrides` |
| — | unlayered | the stylesheets of the application, e.g. the rules of its `css-class` names |

A rule of a later layer wins against a rule of an earlier one, whatever their specificity; an
unlayered rule wins against every layered one. Within one layer, specificity and order decide as
usual, and the order of the engine's stylesheets is their `requires` order. The page head starts
with the layer order statement (`<style>@layer tl, mui;</style>`, `ClientResources.writeLayerOrder`),
before any style mentions a layer.

The order is the `layers` property of the `ClientResources` configuration (default `tl, mui`). An
application inserts a layer of its own there, e.g. for a global base stylesheet (resets, element
selectors) that must override the engine but not Material UI:

```xml
<config service-class="com.top_logic.layout.react.resource.ClientResources">
  <instance class="com.top_logic.layout.react.resource.ClientResources"
    layers="tl, app-base, mui"
  >
    <resources>
      <stylesheet name="app-base-css"
        layer="app-base"
        resource="/style/app-base.css"
      />
    </resources>
  </instance>
</config>
```

A `<stylesheet>` with a `layer` is written as `<style>@import url("…") layer(<name>);</style>`; one
without stays a `<link rel="stylesheet">`. A layer a stylesheet names must be one of the `layers`.

Two consequences of layering:

- `!important` inverts the order of the layers: an `!important` declaration of the layer `tl` wins
  against an `!important` declaration of `mui` and of an application stylesheet. Avoid
  `!important` in engine stylesheets.
- Styles a library writes into the page at runtime (CSS-in-JS) are unlayered unless the library is
  told otherwise, and then win against every engine stylesheet. CodeMirror writes its base theme
  that way and cannot be told otherwise, so the stylesheets that override it (`tlCodeEditor.css`,
  `tlScriptEditor.css`) are registered without `layer`: against the base theme, specificity
  decides.

## Coloring a value in a model configuration

A model configuration does not name a token where it asks for the color of a value; it names a
**role** of the design system. The `<color>` annotation of an enumeration classifier is such a place:

```xml
<classifier name="open">
	<annotations>
		<color role="warning"/>
	</annotations>
</classifier>
```

The roles are the closed list of `ValueColor`: `neutral`, `brand`, the four meanings `error`,
`warning`, `success`, `info`, and eight categories `category-1` … `category-8` that carry no meaning
and only tell values apart. A literal color value or a token name is not a valid specification.

The pill a value of that classifier is drawn as carries the role as the attribute `data-tl-role`,
`<span class="tl-pill" data-tl-role="warning">`, and nothing else: the stylesheet of the design system (`style/tl-design-system/components.css`) reads the
two tokens of the role, its tinted surface and its line (`--tl-status-warning-subtle`,
`--tl-status-warning-border`), so the pill follows a theme switch without the server sending a color.
Which tokens a role reads, and why the text on it is `text-primary`, is decided in `docs/skalen.md` of
the design-system repository, section "Pill: Rolle statt Farbe".

The heading of a table column takes a role the same way: a column's `header-role` (see
[header roles and classes](doc:view-layer/tables#column-declarations)) reaches the client as
`columns[].headerRole` and is put on the header cell as `data-tl-role`,
`<div class="tl-table__header-cell" data-tl-role="warning">`. The table stylesheet of the design system
(`tl-design-system/src/components/table/table.css`) draws it from the same two tokens as the pill: the tinted
surface fills the header cell, a stripe of `border-width-accent` at its bottom takes the line of the role,
and the heading's label turns from the muted `text-secondary` to `text-primary`, so it stays legible on the
tint in both modes. Only the header cell is tinted, the data cells of the column are not. A
`header-class` is put on the header cell beside it, as the application's own hook; the design system reads
no application class.

Because the roles are a Java enum, a misspelled role is a configuration error where it is written; no
vocabulary has to be asked at run time, and the tokens of `tl-react-theme.config.xml` are not the place a
model configuration names a color from.

A `<ref>` in the theme configuration takes the kind of the token it names, followed along the chain of
references and across the theme inheritance, so an alias of a colour is a colour. A `<ref>` naming no
token, and a cycle of references, are reported as errors while the themes are read.

## The three radius tiers

Rounding comes in exactly three tiers, and every rounded box takes one of them:

| Tier | Token | Default | Applies to |
| --- | --- | --- | --- |
| Control | `corner-radius` | `0.25rem` | buttons, input fields, drop-down and colour/icon fields, toggles, table and calendar cells, small chips, tree toggles, palette cells, sliders and handles, reset buttons, scrollbar thumbs, drop markers |
| Surface | `border-radius-02` | `0.5rem` | panels, cards, windows, drawers, menus, drop-down popups, flyouts, the snackbar, colour and icon popups, tooltips, dashboard tiles, form groups |
| Large surface | `border-radius-03` | `1rem` | a surface large enough for the surface radius to disappear on it: a hero section, a glass card, a full-bleed panel an application styles through its `css-class` |

The rule of thumb: a box the pointer acts *on* is a control, a box that *holds* other boxes is a
surface, and a surface that fills a good part of the viewport is a large one. The engine's own
controls take the first two tiers; the third is there so an application styling a surface of its own
rounds it by a token of the theme rather than by a literal of its own.

**A shape is not a rounding.** A circle stays `50%` and a pill stays `999px`, written literally, so
both keep their shape in a theme that squares every corner off. The same goes for a deliberate
`border-radius: 0` reset (a table's inline edit input, a menu item's button) and for the tiny radii
of an icon glyph drawn out of a box (the audio recorder's stop square, the camera icon) — those
corners belong to the glyph, not to a control.

## The elevation scale and the overlay

Drop shadows come in three steps, each a `<text>` token, and a backdrop takes the overlay token:

| Token | Default | Applies to |
| --- | --- | --- |
| `shadow-raised` | `0 0 3px rgba(0,0,0,0.12), 0 1px 2px rgba(0,0,0,0.08)` | a surface lifted off the page: an elevated app bar or card, the edge of a frozen or pinned table column, a palette cell under the pointer |
| `shadow-menu` | `0 2px 6px 0 rgba(0,0,0,0.32)` | a popup opened from a control: menus, toolbar drop-downs, sidebar flyouts, option lists, colour and icon palettes, tooltips |
| `shadow-dialog` | `0 8px 24px rgba(0,0,0,0.2)` | a layer covering the page: windows, drawers, the snackbar, the open sidebar drawer |
| `overlay` | `rgba(0,0,0,0.5)` | the backdrop such a layer dims the page with: the dialog backdrop, the sidebar backdrop |
| `surface-blur` | `0` | how far a backdrop blurs the page behind it, consumed as `backdrop-filter: blur(var(--surface-blur))`; the dialog backdrop takes it, and `0` leaves the page sharp |

A shadow that draws a ring rather than an elevation — a focus ring, a button's inset frame, the
outline of a colour handle — is not part of this scale and keeps its own value.

`shadow-glow` (`none`) stands beside the scale rather than in it: a glow marks a surface as
highlighted — the active step of a wizard, the card a drag is about to land on — and says nothing
about how far above the page it sits. A theme that wants one sets it, an application consumes it on
the surface it styles, and the default leaves every surface without one.

## Typography tokens

The `<text>` element states what a text is for as a
[variant](doc:view-layer/display#text-variant-tone-and-appearance). The variants are the type scale
of the design system: each one is drawn with the type class `tl-type-<variant>` of the design
system's base sheet, which reads the tokens of its role (`--tl-…`, declared in `tl-design-system`
`src/tokens.json`, section `type`):

| Variant | Family | Size | Weight | Line height | Letter spacing |
| --- | --- | --- | --- | --- | --- |
| `display` | `font-family-sans` | `font-size-display` | `font-weight-strong` | `font-line-height-display` | `font-letter-spacing-tight` |
| `heading-lg` | `font-family-sans` | `font-size-heading-lg` | `font-weight-strong` | `font-line-height-heading-lg` | `font-letter-spacing-snug` |
| `heading-md` | `font-family-sans` | `font-size-heading-md` | `font-weight-strong` | `font-line-height-heading-md` | `font-letter-spacing-normal` |
| `heading-sm` | `font-family-sans` | `font-size-heading-sm` | `font-weight-strong` | `font-line-height-heading-sm` | `font-letter-spacing-normal` |
| `body` | `font-family-sans` | `font-size-body` | `font-weight-regular` | `font-line-height-body` | `font-letter-spacing-normal` |
| `body-strong` | `font-family-sans` | `font-size-body` | `font-weight-strong` | `font-line-height-body` | `font-letter-spacing-normal` |
| `label` | `font-family-sans` | `font-size-label` | `font-weight-regular` | `font-line-height-label` | `font-letter-spacing-wide` |
| `label-strong` | `font-family-sans` | `font-size-label` | `font-weight-strong` | `font-line-height-label` | `font-letter-spacing-wide` |
| `overline` | `font-family-sans` | `font-size-label` | `font-weight-regular` | `font-line-height-label` | `font-letter-spacing-wider` |
| `code` | `font-family-mono` | `font-size-body` | `font-weight-regular` | `font-line-height-body` | `font-letter-spacing-normal` |

A theme that maps the typography of a customer's design system onto TopLogic sets these tokens; it
maps each style of the customer scale onto the role of the ten that serves the same purpose. The
component code uses the same classes, so a theme restyles every text of a role at once - a `<text>`
as well as the header of a table or the title of an alert.

## The two densities

The React UI is drawn in one of two densities, `normal` and `compact`. The `<html>` element names
the density in effect in its attribute `data-tl-density` (`UIThemeService.DS_DENSITY_ATTRIBUTE`),
and the design system's `tokens.css` gives the density roles a value for each of them
(`tl-design-system` `src/tokens.json`, section `density`). The compact density is as dense as the
classic UI:

| Token | `normal` | `compact` | What it measures |
| --- | --- | --- | --- |
| `--tl-size-control` | 32px | 24px | a field, a button, a box with its touch area |
| `--tl-size-control-sm` | 24px | 20px | a small control: a chip, a small button |
| `--tl-size-row` | 36px | 24px | a row of a table, a tree, a list, a menu |
| `--tl-size-bar` | 40px | 32px | a bar: a toolbar, a header row, a row of tabs |
| `--tl-size-shell-bar` | 48px | 36px | the app bar and the bottom bar of the shell |
| `--tl-space-control-x` | 12px | 4px | the distance of the content of a control from its side borders |
| `--tl-space-control-y` | 8px | 4px | the distance of the content of a control from its top and bottom |
| `--tl-space-control-gap` | 16px | 8px | the space between controls standing side by side |
| `--tl-space-cell-inset` | 4px | 2px | the distance of a field in a table cell from the edges of the cell |
| `--tl-space-chip-inset` | 2px | 1px | the gap between the remove circle of a chip and its border |
| `--tl-font-size-body` | 14px | 13px | the body text |
| `--tl-font-line-height-body` | 1.4286 (20px) | 1.2308 (16px) | the line of the body text |

The body text roles are density roles: the variants `body`, `body-strong` and `code` of the
[type scale](#typography-tokens), and every control drawing its text with them, are 13px on a 16px
line in the compact density. A line height of the design system is a ratio to the font size, in
both densities; the height of a line of body text as a length is
`calc(var(--tl-font-size-body) * var(--tl-font-line-height-body))`.

A stylesheet that is to follow the density reads these tokens and needs no rule of its own per
density: a switch of the density changes the tokens, and the cascade does the rest. A control that
computes with pixels (the row height the virtual scrolling of a table counts with) reads the token
with `useTokenPx` (`tl-react-bridge`) and follows a switch without a new rendering of the server.
A scrolled table or tree keeps its first visible row in view when the density changes.

A value a theme or an application stylesheet sets for one of these tokens holds in both densities.
Which density a user sees is the user's choice in the user menu, and the application's
`default-density` while there is none (see
[the density of the application](doc:view-layer/app-shell#the-density-of-the-application)).

## The page background

`body` takes `background-color: var(--background)` and `background-image:
var(--background-image)`. The image token is `none` by default, so the page is a flat colour; a
theme that wants a gradient or a texture behind the whole application sets it (`linear-gradient(…)`,
`url(…)`) and leaves the colour as what shows through.

## Sticky table cells

The frozen and the pinned cells of a table hide the cells scrolling underneath, so they must be
opaque without standing out. The table of the design system (`tl-table`, `table.css` of the package)
paints every row opaque - its surface, the colour of hover or selection, or the tint of a
[highlight class](doc:view-layer/tables) - and the sticky cells inherit the background of their row.
They therefore show what the rest of their row shows, in every state and on every surface, without a
property of the surface they are placed on.

## Writing a flat theme

A theme that wants square corners and no elevation overrides the three radius tokens and the three
shadow tokens and inherits everything else, the overlay included:

```xml
<theme name="flat"
	extends="default"
>
	<label>
		<en>Flat</en>
		<de>Flach</de>
	</label>
	<length name="border-radius-02" value="0"/>
	<length name="border-radius-03" value="0"/>
	<length name="corner-radius" value="0"/>
	<text name="shadow-dialog" value="none"/>
	<text name="shadow-menu" value="none"/>
	<text name="shadow-raised" value="none"/>
</theme>
```

Circles and pills stay round, which is what makes such a theme readable: an avatar is still a
circle, a badge is still a pill.

Keep the tokens of a theme sorted by name — the shipped themes are, and a sorted list is the only
way to see at a glance which token a theme overrides.

## The audit test

`test.com.top_logic.layout.react.theme.TestReactStylesheetTokens` runs
`test.com.top_logic.layout.react.theme.ThemeTokenAudit` over the shipped stylesheets with the
resolved tokens of the `default` theme and fails on

- a `var(--x)` whose `x` is neither a theme token nor a custom property the sheet declares itself,
  and
- a `border-radius` written as a literal length instead of one of the three radius tokens.

`ThemeTokenAudit.SHAPE_RADII` holds the literals that stay literal (`0`, `50%`, `999px`, `9999px`);
a selector that rounds for a reason of its own is passed in the audit's allow-list.

Besides the theme tokens, the audit accepts the tokens the design system's token sheet declares
(`/style/tl-design-system/tokens.css`, the `--tl-*` namespace), which a module's test names in
`tokenStylesheets()`. A sheet audited here reads those tokens; it never declares them.

The four sheets under `/style/tl-design-system/` are generated during the build of the module
`tl-design-system` from its sources (`src/`, `tools/generate.mjs`) and
delivered in its web fragment; they are not checked in, and never edited. A change goes into the module's sources.

The audit is written against a theme configuration and a stylesheet handed to it, both loaded from
web application resources (`ThemeTokenAudit.themeTokens`, `ThemeTokenAudit.stylesheet`), so an
application module runs it over its own sheets and its own theme through the test-jar of
`tl-layout-react`.

A module audits its own sheets by subclassing
`test.com.top_logic.layout.react.theme.AbstractStylesheetTokenTest`, which carries the audit and
the theme it runs against. The subclass supplies the resource paths its sheets are served under
(`stylesheets()`), a selector that rounds for a reason of its own (`allowedLiteralSelectors()`,
empty by default), the sheets declaring the design system's tokens (`tokenStylesheets()`, empty by
default) and a one-line suite:

```java
public class TestMyStylesheetTokens extends AbstractStylesheetTokenTest {

	private static final List<String> STYLESHEETS = List.of("/style/tlMyControl.css");

	@Override
	protected List<String> stylesheets() {
		return STYLESHEETS;
	}

	public static Test suite() {
		return AbstractStylesheetTokenTest.suite(TestMyStylesheetTokens.class);
	}
}
```

The module's POM needs the test-jar of `tl-layout-react` (and the one of `tl-basic`, which the
test setup comes from):

```xml
<dependency>
	<groupId>com.top-logic</groupId>
	<artifactId>tl-layout-react</artifactId>
	<type>test-jar</type>
	<scope>test</scope>
</dependency>
```
