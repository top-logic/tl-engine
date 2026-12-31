---
description: Read before arranging content in a .view.xml with <stack>, <grid>, <divider> (a horizontal or vertical line, with a text in the line or inset), <columns>, <split-panel> (pane sizes, one scrolling column on a phone and where the panes have too little room), minimizing and maximizing a <panel> (minimizable, maximizable, the maximize area of <app-shell> and <sidebar>), opening a <panel> in a browser window of its own (detachable, ViewContext.inWindow), <object-list> (with <link-access> / <remove-access>, opening an element with <on-activate> and activation-button, excluding elements from the selection with <selectable>), <data-grid> (cards in columns, a Kanban board, or in the cells of columns and rows - swimlanes - with rows / row / hide-empty-rows / hide-empty-columns, or a plain grid of inputs with show-counts, show-column-headers, show-row-headers, <column-width> and column-sizing), files dropped on a <panel> or a grid cell, <visible-if>, <accordion> or <popover> (content on a non-modal surface opened from a button, closed by <close-popover>), sizing a dialog with <window width height>, or displaying content of a view in an enclosing region with <slot> / <slot-content> (SlotRegistry routing by tree distance, the <empty> fallback of a slot, the app bar slots appbar-content and appbar-leading).
order: 20
---

# Layout

## Layout: stack and grid

Two elements arrange content, and between them they cover the layouts an application would otherwise
write CSS for: a centered content column, a row spread across its width, a row of chips that falls
into further lines on a narrow screen.

**`<stack>`** (`StackElement`, `ReactStackControl`, `TLStack`) puts its children in one line:

- **`direction`** — `column` (the default) or `row`.
- **`gap`** — `default`, `compact` or `loose`; the space between the children, taken from the
  spacing tokens rather than given as a length.
- **`align`** — across the direction: `stretch` (the default), `start`, `center`, `end`, and `baseline`, which puts the first lines of text of a row on one line, also where a child wraps.
- **`justify`** — along the direction, which is to say what happens with the space left over where
  the children together are smaller than the stack: `start` (the default), `center`, `end`,
  `space-between`, `space-around`, `space-evenly`.
- **`wrap`** — `true` lets the children flow into further lines once they no longer fit next to
  each other, instead of shrinking them into one line.
- **`max-width`** — a CSS length the stack is bounded to; see below.

**`<grid>`** (`GridElement`) places its children in as many columns as fit and reflows them with the
available width. Its options are `GridOptions`, which `<object-list layout="grid">` shares:

- **`min-column-width`** — the width a column must have at least (`16rem` by default); the number of
  columns follows from it and the available width.
- **`max-columns`** — the largest number of columns to place, so a handful of elements does not
  spread into a thin row on a wide screen. A bounded grid still drops columns as it narrows.
- **`gap`** — as on the stack.
- **`max-width`** — a CSS length the grid is bounded to; see below.

A content column that stays readable on a wide screen is a bounded stack:

```xml
<stack
	gap="loose"
	max-width="60rem"
>
	<text
		label="Quarterly report"
		variant="heading-lg"
	/>
	<text label="Figures as of yesterday."/>
</stack>
```

A row that spreads a title and the actions belonging to it to the opposite ends, and falls into
further lines where the screen is too narrow for them:

```xml
<stack
	align="center"
	direction="row"
	justify="space-between"
	wrap="true"
>
	<text
		label="Open tickets"
		variant="heading-sm"
	/>
	<button .../>
</stack>
```

**A bounded container is centered.** `max-width` says the largest width the container takes; the
space left over is split between its two sides, so the content sits in the middle of the page rather
than against its left edge. Below the bound nothing changes, so the same element still fills a phone
screen. The bound travels as an inline `max-width` — it is a value, not a kind of layout — while the
centering is the shared class `tl-bounded` (`width: 100%; margin-inline: auto`), which a stack and a
grid carry alike. The explicit width is what keeps the auto margins from shrinking the container to
its content.

Bounding the width leaves the **fill contract** (see below) alone: `max-width` and the auto margins
work across the direction of a column, while filling is about the height a container takes from its
own container. A bounded stack that hosts a filling child still carries `tl-fill` and still reports
filling upwards, so a table inside a centered content column keeps bounding its own scroll viewport.

## A line between content: `<divider>`

`<divider>` (`DividerElement`, `ReactDividerControl`, `TLDivider`) draws a line that separates the
content before it from the content after it - in a stack, between the children of a row, in a card.
It is drawn by the part `Divider` (see [Parts](doc:view-layer/parts)), so a customer component
library that replaces the part draws it as well; colour and width come from the tokens of the theme
(`--tl-border-separator`, `--tl-border-width-sm`), and the line carries the role `separator`.

- **`orientation`** - `horizontal` (the default): a line across, between content stacked one above
  the other; `vertical`: a line standing in a row (`<stack direction="row">`), stretched to the
  height of the row. The direction is always the written one; it is not derived from the element
  around the line.
- **`label`** - a short, translatable text shown in the line, e.g. the name of the section below
  it. Only a horizontal line carries one; a `label` on a vertical line is a configuration error.
- **`label-position`** - where the text stands: `start`, `center` (the default) or `end`.
- **`inset`** - `none` (the default): the whole width; `start`: shortened at its start by the indent
  of an entry of a list (one level of a tree, `--tl-size-control-sm`), for the lines between the
  entries of a list.

```xml
<divider/>

<divider label-position="start">
	<label>
		<en>Address</en>
		<de>Adresse</de>
	</label>
</divider>

<stack direction="row">
	<panel appearance="card">...</panel>
	<divider orientation="vertical"/>
	<panel appearance="card">...</panel>
</stack>
```

The space around the line is the gap of the container it stands in, as for every other child.

## A page of weighted columns: `<columns>`

`<columns breakpoint="48rem" gap="default">` (`ColumnsElement`) lays a page out in columns of unequal width and reflows it to a single column when the space gets narrow. Each child is a `<column weight="2">` (`ColumnElement`); a column takes a share of the width in proportion to its weight (weight 1 by default), and its own children stand below each other over the full width of the column. Below the breakpoint the columns stack in the order they are written — the main column first, the side column below it.

- **The breakpoint is the width of the element itself**, not the width of the browser window. The same page therefore stacks inside a narrow pane of a wide window exactly as it does on a phone. No measurement is involved: the client gives each column `flex: <weight> 1 calc((<breakpoint> - 100%) * 999)` in a wrapping flex row, so the browser layout decides.
- **The page scrolls, the columns do not.** A column is as tall as its content and is not stretched to the height of a taller neighbour; the layout is as tall as its tallest column. A long main column beside a short side column reads as one page.

Which of the arrangement elements fits:

| Element | Use it for |
| --- | --- |
| `<columns>` | A page of a few columns of *deliberately different* width that folds to one column when narrow. |
| `<grid>` | Many elements built alike, placed in as many equal columns as fit (`min-column-width`, `max-columns`). |
| `<group>` | A section of the fields of a `<form>` or `<fields>`, under a heading and optionally folded away; it keeps the columns of that grid. |
| `<stack direction="row">` | A row of elements that neither grow to a share of the width nor wrap. |
| `<split-panel>` | Panes with splitters the user drags; fills its box and scrolls per pane. On a phone, and where the room does not hold its panes, they stand below each other in one scrolling column. |
| `<dashboard>` | Tiles of definite row height - fixed ones and ones computed from a list of objects - that the user rearranges, see [dashboards](doc:view-layer/dashboard). |

```xml
<columns
	breakpoint="48rem"
	gap="default"
>
	<column weight="2">
		<panel
			appearance="card"
			with-inset="true"
		>
			<title>
				<en>Main</en>
			</title>
			<text>
				<label>
					<en>The wide column.</en>
				</label>
			</text>
		</panel>
	</column>
	<column>
		<panel
			appearance="card"
			with-inset="true"
		>
			<title>
				<en>Side</en>
			</title>
			<text>
				<label>
					<en>Half as wide as the main column.</en>
				</label>
			</text>
		</panel>
	</column>
</columns>
```

The client classes an application styles against are `.tl-columns`, `.tl-columns--gap-<gap>` and `.tl-columns__column` (design system, `columns.css`). The demo is `com.top_logic.demo.react`'s `WEB-INF/views/demo/columns-demo.view.xml`.

## Panes the user resizes: `<split-panel>`

A selection and its detail - a table or tree whose selected object another pane shows - is no `<split-panel>` but an [`<adaptive-detail>`](doc:view-layer/navigation#master-detail-that-adapts-to-the-viewport-adaptive-detail): on a phone it shows the list and, after a tap, the detail with a link back, where a split panel shows both below each other. A `<split-panel>` holds panes that belong together, such as an input and its result, or a form and its preview; see [pages for a phone and a wide screen](doc:view-layer/mobile).

`<split-panel orientation="horizontal" resizable="true">` (`SplitPanelElement`) places its `<pane>`s side by side (`horizontal`) or below each other (`vertical`), with a handle between two open panes the user drags. A pane gives its `size` in `unit` `%` (the panes in percent share the room left, their sizes acting as weights) or `px`, and its `min-size` in pixels. The split panel fills its box, each pane scrolls what does not fit into it, and the sizes the user drags are remembered per user.

**A pane shrinks with a content that collapses.** When the content of a pane collapses — a `<panel>` the user minimizes to its header, a [`<side-rail>`](doc:view-layer/side-rail) that closes to its strip, a nested `<split-panel>` all of whose panes are collapsed — the pane takes the size of the collapsed content, and the open panes share the room it gives up; expanding the content gives the pane its former size back. A nested split panel with all panes collapsed collapses itself in this way in the split panel around it. The last open pane of the outermost split panel cannot collapse. Which panes are collapsed is remembered per user, like the sizes. In Java, a control takes part through the interface `CollapsibleChild`, through which it reports collapsing and expanding to the split panel.

**Too narrow for the panes side by side, a horizontal split panel stacks them.** When its own width is less than the `min-size`s of its open panes plus the handles between them, the panes stand below each other: each spans the full width and is as high as its content, the split panel scrolls vertically, and there are no handles. A collapsed pane stays collapsed. Once the width suffices again, the panes are side by side with the sizes they had. As with `<columns>`, it is the width of the element itself that counts, not that of the browser window, so a split panel in a narrow dialog or a sidebar stacks just as it does on a phone. Nothing is configured for it.

**A stacked split panel puts all its content into one column.** Its panes are flow regions (see [the fill contract](doc:view-layer/basics#filling-the-available-height-the-fill-contract)): the content of all of them forms a single column, and only the stacked split panel scrolls it. A split panel inside such a pane - at any depth, horizontal or vertical - stacks its panes as well (`data-tl-state~="stacked flowing"`): it does not fill, is as high as its panes, has no handles and scrolls nothing itself. A `<table>` in the column is as high as all its rows and shows the rows the column scrolls into view; it has no scroll bar of its own. Content without a natural height of its own that fills - a `<pdf>`, an `<html display="document">`, a `<tab-bar>` - is exactly as high as the visible area of the scrolling split panel, wherever it stands in the column. A collapsed pane stays collapsed. Nothing of the stacked arrangement is remembered: once the room suffices again, every split panel shows its panes as before, with its handles and the sizes it had. A pane's content that is a bounded region of its own (the content of a tab, a dialog, a maximized panel) ends the column: inside it, content fills as usual.

**On a phone, the panes stand in one scrolling column.** In a browser window of the display class `compact` (see [`<adaptive-detail>`](doc:view-layer/navigation#master-detail-that-adapts-to-the-viewport-adaptive-detail)), every split panel with at least two open panes stacks them, whether it is horizontal or vertical: there are no handles, a form is as high as its fields, a table as high as its rows, and a PDF or a document as high as the visible area. The user swipes through all panes as through one page. Nothing is configured for it. While only one pane is open beside collapsed ones, the split panel does not stack: the open pane takes the room they leave and scrolls its own content, so a chat keeps its input in view above the strip of a closed rail. Minimizing a panel in the column therefore gives its room to the others, and with a single panel left open, this one fills the screen above or below the title bars of the minimized ones. Where the column stands directly below the bar of an `<adaptive-detail>`, the first pane hands its title and its commands to the bar ([one head on a phone](doc:view-layer/mobile#one-head-on-a-phone)); its title is that of the page, and the other panes keep their title bars. The sizes the user gave the panes on a wide screen stay untouched, and the panes get them back as soon as the window is `regular` again (a tablet rotated, a window widened).

**Too low for its panes, a vertical split panel stacks them as well** - on a phone held sideways, in a low window or dialog. Each open pane needs the height at which filling content stays usable (`--tl-size-11`, 160 px) or its `min-size`, whichever is more; a pane given a smaller size in `px` needs only that size. To this come the handles, which are 44 px high where a finger is the only pointer, and the collapsed panes. Where the split panel itself is lower than this sum and at least two panes are open, they stand in the scrolling column until the height suffices again. A window that is high enough shows the panes and handles as configured.

**Order the panes for the column.** What belongs together should follow each other directly, and a long table last: a pane below a table with hundreds of rows is reached only by scrolling past all of them. If the table selects what the pane below shows, the page is an `<adaptive-detail>`. If another order or arrangement suits the phone better, [`<display-switch>`](doc:view-layer/navigation#different-arrangements-per-display-class-display-switch) chooses it, with the panes as views of their own; `admin/system/sql-console.view.xml` shows the result right below the input there, and the history last. A `<panel fill="true">` or a `<full-page>` in the column is as high as the visible area and scrolls its content inside, also a table; leave `fill` out where the content decides, since a panel around a table fills a pane without it.

The client classes are `.tl-split`, `.tl-split--horizontal` / `.tl-split--vertical`, `.tl-split__pane` and `.tl-split__handle` (design system, `split.css`); the stacked arrangement is `data-tl-state~="stacked"` on `.tl-split`, joined by `"flowing"` on a split panel stacked in the column of another one. A table in such a column carries `data-tl-state~="flowing"` on `.tl-table`.

## A collapsible column: `<side-rail>`

`<side-rail>` is a column of sections beside another element that collapses to a strip and, where
the area is narrow, opens as a modal drawer; in a split panel its pane shrinks to the strip. See
[the side rail](doc:view-layer/side-rail).

## Files dropped on a `<panel>`

A `<panel>` takes files from the desktop as a whole, also on its title bar and where it is empty: with an `<upload-command drop="true">` among its commands, or with a `<file-drop>` in its `<drops>`. A `<window>` does so with an upload command. See [dropping files](doc:view-layer/file-drop).

## Minimizing and maximizing a `<panel>`: `minimizable`, `maximizable`

A `<panel>` with a `<title>` that is the content of a pane of a `<split-panel>`, or of a side of an [`<adaptive-detail>`](doc:view-layer/navigation#master-detail-that-adapts-to-the-viewport-adaptive-detail) displayed as split, shows "Minimize" in its title bar: its place shrinks with it, and the other panes take the room. This also holds for a panel that stands there behind a `<view-ref>`, as the shown content of a `<switch>`, `<visible-if>`, `<display-switch>` or `<dynamic-view>`, or as the only content of a `<form>`, `<fields>`, `<inset>`, `<anchor>` or `<context-menu>`. Beside other content in such an element, or in a `<stack>`, a panel does not get the button by its place, because the place could not shrink around the others. `minimizable="false"` switches it off, for a panel that must stay open. Elsewhere, and for a panel without a title, `minimizable="true"` switches it on - except where the panel is shown alone, see below. `maximizable="true"` shows "Maximize"; it is off by default. Like a window, a double click on the head maximizes and restores, Escape restores a maximized panel, and a click on the head of a minimized panel opens it.

```xml
<split-panel orientation="horizontal">
  <panes>
    <pane size="40"><panel maximizable="true"><title>…</title>…list…</panel></pane>
    <pane size="60"><panel maximizable="true">…preview…</panel></pane>
  </panes>
</split-panel>
```

- **Minimized**, the panel collapses to its title bar. In a pane of a `<split-panel>` the pane shrinks with it and the other panes get the room (see [split panels](doc:view-layer/layout#panes-the-user-resizes-split-panel)); restoring gives the pane its former size back. In a pane of a horizontal split panel, the minimized panel is a narrow vertical strip with its title turned by 90 degrees and its "Restore" button. When all panels of a vertical split panel are minimized, the split panel collapses in the same way into one strip: the panels stand in it one below the other, each with its turned title and its "Restore" button; restoring one of them brings the layout back. A click anywhere on the strip opens the panel, like one on its title bar. An inset around the panel keeps no distance while the pane is collapsed.
- **Shown alone, a panel is not minimized**, not even with `minimizable="true"`: nothing would take its room, and the screen would be empty except for a title bar. This holds for the list and the detail of an `<adaptive-detail>` that does not show them side by side - on a narrow viewport, and with the detail in a drawer - for each page of a `<tile-stack>` and for the content of a `<wizard>` step. It also holds where the panel is the only content of one of the elements above, e.g. of a `<form>` in the detail. When the list and the detail stand side by side again, the button is back. Panels in a `<split-panel>` inside such a place keep their buttons, since they give each other room - except for one that hands its title to the bar above the detail on a phone ([one head on a phone](doc:view-layer/mobile#one-head-on-a-phone)): nothing of it would remain to open it again. In Java, a control that always shows a single one of its contents reports it to them with `CollapsibleChild#setShownAlone`, and a control around a single content hands both on to it with a `CollapseForwarder`.
- **A pane opens for another content.** When a `<switch>`, `<visible-if>` or `<display-switch>` in a pane shows another content while its panel is minimized, or a `<form>` its message because it has no object, the pane gets its former size back, and the new content starts open. Content with an access check or a visibility condition of its own (`<access-control>`, `<visibility>`) is the same content when it is back: its panel is minimized again if the user left it so. The pane opens only while it shows the message that the access is denied.
- **Maximized**, the panel covers the content area of the application: the area next to the sidebar, below the app bar. Sidebar and app bar stay. "Restore" puts it back into an arrangement that did not change in the meantime — the sizes of the split panels included — and its content keeps its state (a selection, a scroll position, a loaded document), since the panel never leaves its place in the page.
- **Where a panel maximizes to.** An element that offers an area for maximized panels puts a `ReactMaximizeRootControl` into the scope of its content (`ViewContext.withScope`, built with `MaximizeArea`): the `<app-shell>` around its content, a `<sidebar>` around the content of each of its items. A panel maximizes into the nearest such area, so in the standard shell a maximized panel leaves the sidebar in view. A panel outside every such area — in a dialog, in a view shown without shell — does not offer "Maximize", even with `maximizable="true"`. At most one panel is maximized in an area; maximizing another one restores the first.
- **Small screens.** In the compact display class (a phone) "Maximize" is not offered: the panel fills the screen there anyway.
- **What is remembered.** A maximized panel is never stored; a newly built view (new tab, new login) starts with all panels in place, while reloading the same browser tab shows the window as it was. A minimized panel is not remembered by the panel itself, only by a `<split-panel>` that remembers its collapsed panes per user: a panel minimized in a pane starts minimized the next time, a panel minimized elsewhere starts open.

## A `<panel>` in a browser window of its own: `detachable`

With `detachable="true"`, a `<panel>` offers "Open in a window of its own" in its title bar - to keep a list or a form open on a second screen next to the main view, or to make room in the main window. The option is off by default.

```xml
<pane size="30" unit="%">
  <panel detachable="true" minimizable="true" maximizable="true">…list…</panel>
</pane>
```

- **Its place.** Detached, the panel leaves its place in the main window the way a minimized one shrinks it, only completely: in a pane of a `<split-panel>` the pane disappears and the other panes share the room (the split panel reports the pane `hidden`, see `CollapseContainer#hidden`), a split panel whose panels are all detached disappears as a whole, and a panel elsewhere - in a `<stack>` - leaves the layout, so the content after it moves up. Brought back, the pane gets its former size.
- **Bringing it back.** The panel in the window has "Bring back to the main window" in its title bar; closing the window does the same. While panels are detached, the app bar shows a button with their number; its menu lists them by title, an entry brings the window of a panel to the front or the panel back to its place. Closing or logging out the main window closes the windows of its panels.
- **Channels stay coupled.** The window builds the panel anew in a context of its own window that shares the channels of the view it was taken from (`ViewContext#inWindow`): a selection made in the main window shows in the window, a selection made in the window reaches the main window. In the demo application, the document list of the document viewer (`demo/pdf-demo.view.xml`) still selects the document the preview in the main window shows after it was detached.
- **What survives the move.** The panel is built anew, in the window and again in its place when it comes back. Only one of the two exists at a time. What lives in channels - a selection, an `editMode` bound to a channel - and what is stored for the user - column widths, sort order - stays; what lives only in the content - a scroll position, the expanded rows of a tree, the edit mode of a form not bound to a channel - starts over. A panel holding unsaved changes asks to save or discard them before it moves; closing its window discards them.
- **Where it is offered.** Within an `<app-shell>`, which lists the detached panels in its app bar, and in a React view shown in a tab of the classic layout (`ReactViewComponent` of `tl-chat-classic`), which has no app bar: there the window itself is the only way back. Not in the compact display class, where a window of its own would cover the application. A panel in a dialog or in a view shown without shell does not offer it. The panel in the window offers neither "Maximize" nor "Open in a window of its own".
- **Blocked windows.** Where the browser refuses the window (a pop-up blocker), the panel stays in its place and the snackbar says why.
- **What is remembered.** A detached panel is never stored: a newly built view (new tab, new login) shows all panels in place. Reloading the main window or the panel's window keeps the arrangement; a change of the [language](doc:view-layer/app-shell#the-language-of-a-session) builds the page anew and brings the panels back, after asking about unsaved changes in them.

### Other elements in a window of their own: `ViewDetachment`

The mechanism is not tied to `<panel>`: `ViewDetachment` (package `com.top_logic.layout.view.element`) moves any `UIElement` into a window of its own and back, with everything said above. The element builds its control in the context `ViewDetachment.context(element, context)` returns. There, `ViewDetachment.shownIn(element, context)` answers the detachment whose window the element is built in - the element then offers to go back with `dock()` - and otherwise `ViewDetachment.inPlace(element, context, title, place)` creates the detachment of the element in its place, `null` where it cannot leave. The element's button calls its `detach(width, height)`, and the control disposes it with itself (`dispose()`). The `ViewDetachment.Place` says what leaving means: `leave()` disposes the content and frees the room, `comeBack()` builds the content anew. A place that writes a channel telling whether the element is away does so in `moving(detached)`, which is called before the move: where a form with unsaved input depends on that channel, the user is asked, and no window is opened or closed before the answer. A window the user closes cannot be refused: the element is back at once, the question comes afterwards, and after *Cancel* the place is told again as soon as the unsaved input is saved or discarded. An element whose title changes while it is in its window - another step, a `setTitle` of the panel - reports the new one with `titleChanged(title)`: the window shows it as its document title (`ReactWindowRegistry.setWindowTitle`, also after a reload), and the menu of the app-bar names it. The presentation pane of the chat (`<presentation-pane detachable="true">`, `tl-chat`) is such an element (developer article `ai/chat-ui` of `tl-ai-core`).

## Repeating a template over a computed list: `<object-list>`

`<object-list>` (`ObjectListElement`) instantiates its `<item>` content once per object of a list it computes itself, with the object published on a channel (`element-channel`, `element` by default). What the list holds is decided by TL-Script over channel values, not by a containment the element knows about, so the same element serves the comments of a ticket, a catalogue of products and the result of a search.

- **Inputs.** `inputs` names the channels the functions read, either as the comma-separated attribute `inputs="catalogue, term"` or as nested `<inputs><input channel="catalogue"/></inputs>` (`Inputs`, the same notation every `inputs` property of the view layer takes). `items` sees their values as variables named after the channels, or by their `as` names (`inputs="selection as catalogue"` makes the value `$catalogue`), and computes the elements: `` items="$catalogue.get(`demo:Catalogue#products`)" ``. `link` and `remove` see the same variables and the element to attach or detach as `$element`, renamed by `element-as`: with `inputs="ticket" element-as="comment"`, ``link="$ticket.add(`demo:Ticket#comments`, $comment.copy(transient: false))"`` and `remove="$comment.delete()"`. The names every script of the view layer sees are listed in [which names a script sees](doc:view-layer/channels#which-names-a-script-sees). A list with no inputs is a repeater over a plain query — `items="all(\`test.flowchart:FlowNode\`)"` — and follows the model through its `observed-types`.
- **With and without a container.** A read-only list configures `items` alone. A list that composes objects adds `element-type` plus the `<new-element>` content bound to `new-element-channel`, whose command chain persists the draft with `<link-element>`, and `<remove-element>` inside the `<item>` content detaches one. The composer appears only while *every* input holds a value, because an element is composed to be attached somewhere; `link` is what attaches it, so any containment style works — a composite reference, a back-reference, an association.
- **What is stored with a new element.** `<link-element>` runs `link` in a transaction of its own and then resets the composer, so it cannot stand in a `<with-transaction>`, and a step after it is stored separately: when that step fails, the element is there without it. Put everything that belongs to the element into the draft before `<link-element>`; copying the draft in `link` stores its parts (composite references) along. The composer of the demo, `tickets/comment-composer.view.xml`, does so with the attachments of a comment.
- **Access of linking and removing.** `<link-access>` and `<remove-access>` declare what `link` and `remove` do in the model, with the checks of a command's `<access>` (`<operation name object type/>`, `<create type in reference/>`, see [the access of a command](doc:view-layer/access-control#commands-the-access-they-declare)). Their scripts see the same variables as `link` and `remove`: the inputs and the element. `<link-element>` and `<remove-element>` bring the declared checks as their own rule, decided on the main argument of their command as the element, so the command offering them is hidden or disabled where the list would refuse — it needs no `<access>` of its own. The `<new-element>` content is displayed only where the link access allows linking in the current context (the inputs, the composed element); a user who may not link sees no composer, as a unit the user may not see is hidden, and it reappears when an input changes to a context allowing it. Without a declaration nothing is checked: unlinking may need no right at all. The list does not know what its `remove` script does either: if the script deletes the element (`remove="$comment.delete()"`), add `<executability><delete-veto-disabled/></executability>` to the command with `<remove-element/>`, so that it is disabled with the reason while a delete constraint of the model forbids the deletion; if the script only takes the element out of a reference, leave the rule out, it would refuse an allowed removal. With `inputs="ticket" element-as="comment"`: `<link-access><create in="$ticket" reference="demo.tickets:Ticket#comments"/></link-access>` and `<remove-access><operation name="Delete" object="$comment" type="demo.tickets:Comment"/></remove-access>`.
- **Arrangement.** `layout="list"` (the default) stacks the elements in a column; `layout="grid"` places as many next to each other as fit, taking the shared grid options `min-column-width` (16rem by default), `max-columns`, `gap` and `max-width` — the same options `<grid>` takes (see [Layout: stack and grid](#layout-stack-and-grid)). `gap` and `max-width` apply to either arrangement, the column options to a grid.
- **Selection.** `selection="ch"` makes the elements selectable like the entries of a list box: a click on an element writes its object to the channel, and the element of the object the channel holds is marked as selected (`aria-selected`; the design system draws a ring over the element, `layout.css`; `ItemSelectionBinding`, a `SelectionChannelBinding`; the arrangement container receives the elements together with their objects through `ReactLayoutControl.setItems`). `selection-mode="multi"` selects several elements with `Ctrl` and `Shift`; the channel then holds the set while several are selected. In a selectable or openable list, a stored object is one element, also when `items` yields it twice; equal values - texts, numbers, dictionaries - are an element each and are selected together, since the channel cannot tell them apart. An element that leaves the list gives up the selection. Without `selection`, the list is display-only. `<selectable>` excludes single elements from the selection: a condition over the element as `$element` (renamed by `element-as`) and the inputs, with the rules of [rows that cannot be selected](doc:view-layer/tables#rows-that-cannot-be-selected-selectable). A locked element cannot be opened either, and that also in a list without `selection`, where the condition decides about opening alone. A selection is recorded as `selectItem` with the key of the object in place of the client key of the element, see [object ids and keys](doc:view-layer/headless-interface#object-ids-and-keys).
- **Opening an element.** `<on-activate>` (a command, `PolymorphicConfiguration` of `ViewCommand`, like the `<on-activate>` of a table) makes the elements openable: the command runs with the opened element as its main argument, under the name `element-as` gives it (`element` by default; there is no `activate-as` of its own). The gesture follows from the configuration, there is no option for it:
  - *Without `selection`* (an entry page, e.g. the choice of a project): a click or tap on the element opens it, and so do `Enter` and `Space` on the focused element — like a `<tile>` with an `<action>` in a `<dashboard>`. The element shows by pointer and a highlighted border on hover that it opens. A click on interactive content of the element (a button, a link, a field, `isInteractiveTarget`) is that content's, and a click that ends a text selection in the element only marks the text. The keyboard reaches the element through a hidden button carrying the name of the action, and the element shows the focus ring for it.
  - *With `selection`*: a click selects the element, and a double-click or `Enter` on the focused element open it — like a row of a table: the element becomes the selection first, then the command runs, so the command reading the selection channel sees it. Since a double-click is neither visible nor available on a touch device, every element shows an open button (a chevron in its top right corner); `activation-button="false"` switches it off, with the name and meaning it has at the table.
  - The command's executability rules decide per element: an element the rules hide the command for cannot be opened (no pointer, no button); one they disable it for shows that (the open button is disabled, the tooltip gives the reason) and opening it has no effect — with `selection` it is only selected. The name of an element's action is the command's label, or "Open" with the label of the element.
  - The mechanism belongs to every arrangement container (`ReactLayoutControl.setActivation` with an `ItemActivation`; `CommandItemActivation` binds a configured command), and the client shares it with the dashboard tiles (`activationProps`, `ActivationButton`, `ActivationOpenButton` in the bridge; the design-system class `tl-activatable`). An opening is recorded as `activateItem` with the key of the object, like `selectItem`.

```xml
<object-list
	items="all(`tl.demo.projectManagement:Milestone`)"
	layout="grid"
	observed-types="tl.demo.projectManagement:Milestone"
>
	<item>
		<view-ref view="demo/openable-cards/milestone-card.view.xml">
			<bind channel="element" to="element"/>
		</view-ref>
	</item>
	<on-activate class="com.top_logic.layout.view.command.GenericViewCommand">
		<show-object/>
	</on-activate>
</object-list>
```

  The demo is `com.top_logic.demo.react`'s `WEB-INF/views/demo/openable-cards-demo.view.xml` (menu *Openable cards*): milestone cards a click opens, and selectable project cards beside a form of the selected project.
- **Item wrapper and staggered entrance.** The client wraps every element in `<div class="tl-item tlObjectList__item" style="--item-index: 0">` carrying the 0-based position (`ObjectListElement.ITEM_CSS_CLASS`). The engine ships the position, not the animation: an application composes a per-item delay from it. The arrangement is what an application's rule addresses next to that class — a grid puts its items into a `.tl-grid`, a list into a `.tl-stack` — so an entrance can be given to the cards of a grid while the rows of a list keep appearing at once. Items are reused by key, so an element that stays through a change of the inputs keeps its DOM node and does not animate again — only the ones that appear do.

```xml
<object-list
	gap="default"
	inputs="search"
	items="all(`test.flowchart:FlowNode`).filter(n -> $search.isEmpty() || $n.get(`test.flowchart:FlowNode#name`).stringContains($search))"
	layout="grid"
	max-columns="3"
	min-column-width="16rem"
	observed-types="test.flowchart:FlowNode"
>
	<item>
		<panel
			appearance="card"
			with-inset="true"
		>
			<text input="element"/>
		</panel>
	</item>
	<empty-text>
		<en>No flow node matches the search.</en>
	</empty-text>
</object-list>
```

```css
@keyframes tlDemoRepeaterFadeUp {
	from { opacity: 0; transform: translateY(8px); }
	to { opacity: 1; transform: none; }
}

/* The items of a grid arrangement; a list arranges its items in a `.tl-stack` instead. */
.tl-grid > .tlObjectList__item {
	animation: tlDemoRepeaterFadeUp 300ms ease-out both;
	animation-delay: calc(var(--item-index) * 60ms);
}

@media (prefers-reduced-motion: reduce) {
	.tl-grid > .tlObjectList__item {
		animation: none;
	}
}
```

The demo is `com.top_logic.demo.react`'s `WEB-INF/views/demo/repeater-demo.view.xml` with `style/tl-demo-react.css`.

## Cards in columns and rows: `<data-grid>`

`<data-grid>` (`DataGridElement`, control `ReactDataGridControl`, client `TLDataGrid`) distributes computed objects into columns of cards. Over its `inputs`, which these two scripts see as variables named after the channels (or by their `as` names), `columns` computes the column values (the classifiers of an enumeration - `all(\`my:Status\`)` - or arbitrary objects), `items` the objects, whose order is their order within a column, and `column` maps an object - `$element`, renamed by `element-as` - to its column value; an object whose column value is none of the columns is not shown. The header shows `column-label` (computed from the column value `$column`, renamed by `column-as`; the label of the column value by default) and the number of cards. These scripts see the inputs as well (see [which names a script sees](doc:view-layer/channels#which-names-a-script-sees)). A grid without rows is a Kanban board: one list of cards per column.

**Rows (swimlanes).** `rows` computes the row values the same way `columns` computes the column values, and `row` maps an object (`$element`) to its row value; the grid then has a cell for every row and column, and an object is shown in the cell of its row and column - an object whose row value is none of the rows is not shown. `rows` and `row` are given together, one of them alone is a configuration error. The row header shows `row-label` (computed from the row value `$row`, renamed by `row-as`; the label of the row value by default) and the number of cards of the row; the column headers stand once above all rows and count the cards of their column over all rows. `hide-empty-rows="true"` leaves out the rows without any card, `hide-empty-columns="true"` the columns without any card (in a grid without rows, the columns without a card).

**A plain grid of inputs: headers and widths.** Where every cell holds one card with an input field - a table of parameters, say -, the headers and the column widths are adapted:

| Setting | Effect |
|---|---|
| `show-counts="false"` | the headers show no number of cards |
| `show-column-headers="false"`, `show-row-headers="false"` | the headers of the columns, or of the rows, are left out; `show-row-headers` acts only in a grid with rows. The labels stay available to a screen reader, which names each cell by its column and row, so `column-label` and `row-label` are worth setting also without headers |
| `<column-width>` | computes the width of a column in pixels from the column value `$column` (renamed by `column-as`) and the inputs. A computed width applies exactly; where the script yields nothing, `column-sizing` decides. A result that is not a positive number is an error naming the column |
| `column-sizing` | the width of the columns without a computed one: `fill` (the default) shares the available width among them within a smallest and a greatest width, `content` makes each as wide as its content |

```xml
<data-grid
	column="$element.get(`demo.parameters:ParameterValue#column`)"
	column-sizing="content"
	columns="$table.get(`demo.parameters:ParameterTable#columns`)"
	inputs="table"
	items="$table.get(`demo.parameters:ParameterTable#parameters`).map(p -> $p.get(`demo.parameters:Parameter#values`)).flatten()"
	observed-types="demo.parameters:ParameterColumn"
	row="$element.container()"
	rows="$table.get(`demo.parameters:ParameterTable#parameters`)"
	show-counts="false"
>
	<column-width>$column.get(`demo.parameters:ParameterColumn#width`)</column-width>
```

The widths are computed again whenever the grid is: when an input takes a new value, and when an object of the `observed-types` changes - name the type a width is read from there. In a grid with rows, the columns stand on top of each other in all rows, whatever decides their width. Columns that do not fit scroll horizontally; the label of a row stays at the left edge then, so it is always visible which row a card belongs to. A card dragged or moved with the keyboard, a dropped file and the [headless projection](doc:view-layer/headless-interface), which names the columns and rows and counts their cards, are the same with and without headers.

A card with an input stores the value itself: a `<value-input submit-on="change">` whose `on-submit` sets the attribute, bound to a channel [initialized](doc:view-layer/channels#a-writable-channel-initialized-from-other-channels-init) from the object. Its hidden label (`label-position="hide-label"`) names the input for a screen reader; `label-expr` computes it from the object, e.g. as the name of the column. A card that shows nothing but inputs is itself named by their labels and values and by its row, e.g. "Unit 22, Flow temperature"; a card with a text is named by its content. The demo is `com.top_logic.demo.react`'s `WEB-INF/views/demo/parameter-grid-demo.view.xml` (nav item "Parameter grid") with its views in `demo/parameter-grid/`.

A row or column the grid does not show - one `rows` / `columns` does not compute, or an empty one left out - has no cell to drop into. In a grid whose drops set the row and column value of an object, compute the rows and columns as the values an object can take, not only the values the objects already have, and do not leave out empty ones: otherwise no object can be moved to a value no object has yet. The rows of tickets by their category, a free-text attribute, are the categories offered for new tickets plus any other category a ticket has:

```xml
<data-grid
	column="$element.get(`demo.tickets:Ticket#status`)"
	columns="all(`demo.tickets:TicketStatus`)"
	items="all(`demo.tickets:Ticket`)"
	row="$element.get(`demo.tickets:Ticket#category`)"
	rows="concat(['Bug', 'Feature', 'Question'], all(`demo.tickets:Ticket`).map(t -> $t.get(`demo.tickets:Ticket#category`))).filter(c -> $c != null).toSet().sort()"
>
```

The `<card>` content is instantiated per object with the object on `element-channel` (`element` by default, as for `<object-list>`), by the same keyed `TemplateInstances` the items of `<object-list>` use: a card of an object that stays keeps its controls, also when the object moves to another column. A stored object has one card, also when `items` yields it twice; any other value - a text, a number, a dictionary - has a card each time it is yielded. Equal ones are selected together, since the selection cannot tell them apart, but each is dragged and dropped by itself. The columns and rows are distinct values. `selection` names the channel a clicked card writes its object to; the card of the object the channel holds is highlighted (`ItemSelectionBinding`, a `SelectionChannelBinding`). `<selectable>` excludes single cards from the selection, by a condition over the object as `$element` and the inputs, see [rows that cannot be selected](doc:view-layer/tables#rows-that-cannot-be-selected-selectable); a locked card can still be dragged. The grid follows its displayed objects and the `observed-types`, so changing the attribute the column is computed from moves the card. A card selection is recorded as `selectCard` with the key of the object in place of the client card key, which is allocated per session, see [object ids and keys](doc:view-layer/headless-interface#object-ids-and-keys).

**Drag and drop.** `<drag kind=…/>` (`DataGridDragConfig`: the optional `kind` of the drag; grid-wide `executability`; per-card `card-executability`) makes the cards drag sources exactly like table rows - same payload, so a card can be dropped on a `<table>` accepting its kind and table rows on the grid. Each `<drop accept=… as=… column-as=… refuse-if=…>` (`accept` lists the kinds taken, none for every drag; see [tables](doc:view-layer/tables#drag-and-drop-of-table-rows); the shared `DropConfig`, compiled with `DropSignature.CELL`) makes the cells drop targets - the columns of a grid without rows, every cell of a grid with rows. A drop onto a cell refers to the **column value** - the argument `column` (renamed by `column-as`) beside the dragged `objects` (renamed by `as`) and their `paths` (renamed by `paths-as`) -, to the **row value** `row` (renamed by `row-as`), `null` in a grid without rows, and to the point coordinates `x` / `y`, always `null` on a grid (see [the arguments of a drop](doc:view-layer/tables#drag-and-drop-of-table-rows)); `refuse-if` and the action chain use them as variables, and `column-channel` / `row-channel` additionally write them to a channel before the chain runs. A drop onto a cell has no target item: `target-channel`, `target-as` and `target-executability` are configuration errors there. `card-executability` rules see the card's object as `element` (renamed by `element-as`). ``<drop accept="ticket" as="tickets" refuse-if="…"><with-transaction><execute-script function="$tickets.foreach(t -> $t.set(`demo.tickets:Ticket#status`, $column))"/></with-transaction></drop>`` moves the dropped tickets into the column's status; in a grid with rows, ``$tickets.foreach(t -> { $t.set(`demo.tickets:Ticket#status`, $column); $t.set(`demo.tickets:Ticket#category`, $row); })`` sets status and category of the cell in one transaction. While a drag hovers a column, the client probes the server (`dropProbe`), and a refusal is shown at the column with its reason next to the pointer. A recorded drop names the card or the column it was made on by the key of its object or column value, see [object ids and keys](doc:view-layer/headless-interface#object-ids-and-keys). On the wire, a drop beside a card is reported as its `upper` or `lower` zone, a drop on the column beside the cards as `none`.

**Files from the desktop.** A `<file-drop>` beside the `<drop>`s makes the cells take files; its arguments `column` and `row` are the values of the cell, e.g. the status a dropped document gets. See [dropping files](doc:view-layer/file-drop).

**Order within a cell: `on-reorder`.** Run in a transaction, it sees the column value as `$column` (renamed by `column-as`), the row value as `$row` (renamed by `row-as`; `null` in a grid without rows) and the objects of that cell - the column of a grid without rows - in their new order as `$objects`: those displayed when the drop was made, with the dropped objects placed where they were dropped. It typically numbers the objects in an attribute `items` sorts by. Order of execution:

- a drop of cards within the cell they are in runs `on-reorder` alone (no `<drop>` chain); without `on-reorder` such a drop is not accepted, and the client shows no insertion line there. With `on-reorder`, the grid accepts the kind of its own drags; a grid dragging without a kind accepts any drag then, and a drag from elsewhere is decided by the `<drop>`s;
- a drop on another cell (or from another control) runs the matching `<drop>` chain first and, once that chain has run to its end (not after an abort), `on-reorder` with the new order of the target cell - so the card lands where it was dropped.

With `on-reorder`, the client draws an insertion line before or after the card under the pointer, or at the end of the cell; without it, a drop is made on the cell as a whole.

**Moving a card by the keyboard.** Alt + arrow on the focused card makes the drop a drag would make, with the same rules, the same refusal and the same order of execution; it needs a `<drag>` whose kind the grid accepts itself. A selected card takes the other selected cards of its cell along.

| Keys | Moves the card |
|---|---|
| Alt + Left / Right | into the neighbouring cell of its row, to the same place or the end |
| Alt + Up / Down | with `on-reorder` one place up or down in its cell; from the first or last place, and without `on-reorder` from any, into the cell of its column in the previous row (at its end) or the next row (at its start). Without `on-reorder`, the drop is made on the cell as a whole |

The moved card has the focus at its new place, and its column, row and position are announced. The arrow keys without Alt move the focus among the cards of one cell; `Tab` leads to the next cell.

The shared server half of the drop protocol (wire names, resolving the dragged objects, probe verdicts, recording) is `com.top_logic.layout.react.control.dnd.DropSupport`, used by `TableViewControl` and `ReactDataGridControl` alike; the refusal hint of both clients is `react-src/controls/DropHint.tsx`.

The demo is `com.top_logic.demo.react`'s `WEB-INF/views/board.view.xml` (nav item "Board"): dragging a ticket to another column sets its status, a closed ticket cannot be dropped on "Open", and `on-reorder` numbers the tickets in the `order` attribute. `WEB-INF/views/demo/swimlane-demo.view.xml` (nav item "Swimlanes") is the grid with rows: the tickets in the rows of their category and the columns of their status, all statuses and the usual categories shown also while empty; a ticket dropped into a cell takes the status and the category of that cell, and `on-reorder` numbers the tickets of a cell.

## Content shown under one condition: `<visible-if>`

`<visible-if input="ch" expr="$ch != null">` (`VisibleIfElement`) shows its children while a TL-Script predicate over the value of the `input` channel holds, and nothing while it does not. The predicate sees the value as a variable named after the channel, or by the name given with `as`: `input="selection as ticket"` makes it `$ticket`. The same holds for the `test` of every `<case>` of a `<switch input="…">`. It is the short form of a `<switch>` with a single case and no default, and it is that literally: the element builds the `ReactSwitchControl` of such a switch, so the re-evaluation, the observation and the disposal are the ones of a `<switch>`. Several alternatives of which one is shown at a time stay a `<switch>`.

- The condition is re-evaluated on a new channel value and on a change of the object the channel holds - a condition usually decides by an attribute of that object, which is edited without the channel value changing. A condition reaching beyond the input object (deciding by an attribute of its container, say) names the types it navigates to in `observed-types`, since a change of another object is invisible to the input's own observation.
- `<switch rebuild="true">` builds the content anew for every new value of the input channel, also while the matching case stays the same - for content shaped by the value when it is built, such as a table whose `<dynamic-columns>` are computed from it. A switch without cases shows its `<default>` that way. A change of the input object itself does not rebuild.
- Content that is hidden is disposed rather than kept alive, so it leaves no contributions - a form's edit / save / cancel commands, a slot contribution - behind in the enclosing scope. While the condition keeps holding, the content stays as it is and follows its own channels.
- **A page that is not displayed builds nothing.** While another page is in front, a `<switch>`, a `<visible-if>`, a `<dynamic-view>` and a `<wizard>` build no content: it would read outdated values, since the computed and observing channels of a view follow the model only while the view is displayed. The content needed is built once when the page is displayed again. Content that a new channel value makes unfit is given up at the moment of the change, not on the return: it may listen to the same channel, and must not evaluate its scripts over a value it was not built for. So a form in it asks about unsaved input at that moment, and a value written and then written back while the page is covered still builds the content anew. A change no channel announces - an attribute of the input object - is compared on the return, and the content stays if it still fits. The same holds for `<type-fields>`, an attribute with a view of its own and a unit with an `<access-control>`; the unit also gives up at once content the user may no longer see. In Java, a control follows the same rule with `isDisplayPending()` and `beforeContentDisplayed()` of `ReactControl`; a control exchanging its content extends `ReactContentSwapControl`.
- Not to be confused with the `<visible-if>` inside a command's `<executability>` (`com.top_logic.layout.view.command.VisibleIf`), which carries the same tag name and decides whether a *command* is offered for its input.

**Conditional content takes the size of what it shows.** A `<switch>` and a `<visible-if>` render through the deck pane (`TLDeckPane`, `.tl-deck`), which generates no box of its own (`display: contents`): the child it shows is laid out as if it stood in the deck's container itself. Conditional content of its own size therefore stands inline - in an app bar, beside a breadcrumb, in a row of buttons - exactly as wide and as high as that content, while in a split pane or a tab it is stretched to the region like any other content of that region (see [the fill contract](doc:view-layer/basics#filling-the-available-height-the-fill-contract)). A deck whose content fills passes that request on to its container, so the container fills and the child resolves its height against it; the deck then carries `tl-fill` itself, so that its container sees filling content (a stacked split pane is then as high as the visible area of its split panel). A `css-class` on a `<switch>` or a `<visible-if>` lands on the deck element and so styles no box; style the content shown instead.

The app bar of `com.top_logic.demo.react` shows both this and the two ways an unlabelled input says what it is for. `WEB-INF/views/tickets.view.xml` raises its jump-to box (written in `tickets/jump.view.xml` and bound to its channels) into the shell's app bar with `<slot-content to="appbar-content">` - the contribution belongs to the view that owns the `ticket` channel, and the shell knows nothing of it - and puts the name of the selected ticket beside it, shown only while a ticket is selected. On a phone, whose app bar has no room for it, a `<display-switch>` places the same box above the lists instead:

```xml
<slot-content to="appbar-content">
	<stack
		align="center"
		direction="row"
		gap="compact"
	>
		<value-input
			label-position="hide-label"
			value="jump"
		>
			<label>
				<en>Jump to ticket</en>
			</label>
			<placeholder>
				<en>Jump to ticket</en>
			</placeholder>
			<on-submit>
				<execute-script function="all(`demo.tickets:Ticket`).filter(t -> $t.get(`demo.tickets:Ticket#name`) == $value).firstElement()">
					<with-result>
						<write-channel name="ticket"/>
					</with-result>
				</execute-script>
			</on-submit>
		</value-input>
		<visible-if
			expr="$ticket != null"
			input="ticket"
		>
			<text
				input="ticket"
				overflow="ellipsis"
			/>
		</visible-if>
	</stack>
</slot-content>
```

## Collapsible sections: `<accordion>`

`<accordion>` (`AccordionElement`, control `ReactAccordionControl`) stacks sections, each with a header — label, optional icon, optional commands — and a body the user expands or collapses. Like the tabs of a `<tab-bar>`, the sections are keyed by their `id`, so a configuration fragment of another module adds, repositions (`config:position`) or overrides a single section; a section shares `id`, `label`, `icon`, `<access-control>` and the content children with a tab (`ContentSectionConfig`).

```xml
<accordion exclusive="false">
	<section id="general" icon="css:bi bi-gear" expanded="true">
		<label><en>General</en><de>Allgemein</de></label>
		<commands>
			<generic-command placement="TOOLBAR" …>…</generic-command>
		</commands>
		<form input="item">…</form>
	</section>
	<section id="advanced">…</section>
</accordion>
```

- **Attributes.** `exclusive` (default `false`): at most one section is expanded at a time, expanding one collapses the other; all may be collapsed. `personalize` (default `true`): the expansion is remembered per user. `command-display` (default `icon-only`): how the header buttons show icon and label. `css-class` as for every element.
- **Sections.** `expanded` (default `false`) is the expansion the section starts with; in an exclusive accordion only the first section written as expanded is that is not hidden (the first of all if every one of them is hidden). A section with an `<access-control>` is left out when the current user can never hold its operation, shows its content empty or a "no access" placeholder as the check on its object decides, and publishes its checked object to its content, as a tab does (see [access control of UI units](doc:view-layer/access-control)). A section without `<label>` shows its `id`. A `<visibility>` condition shows a tab or section only for some objects (see [showing a unit only for some objects](doc:view-layer/access-control#showing-a-unit-only-for-some-objects-visibility)). An accordion whose sections are all hidden displays nothing.
- **Header commands.** Like a `<panel>`, every section is a `CommandScope` for its content, with or without `<commands>` of its own. Its header shows a live toolbar (`ToolbarBuilder.buildLive` over `TOOLBAR` then `BUTTON_BAR` — a section has no footer, so button-bar commands appear in the header after the toolbar ones) built with the accordion, so the header commands are there whether the section is expanded or not. Commands the content contributes (a form's edit and save commands) join the header once the section is first expanded and its content created. A header without commands renders an empty toolbar, which takes no space (`.tl-accordion__actions:empty`).
- **Lazy content.** The content of a section is created when the section is first expanded while it is not hidden, and kept while it is collapsed or hidden by its `<visibility>` — what the user entered there survives collapsing, and collapsing asks nothing about unsaved changes. A channel that only the content of a section writes, e.g. the `count` of a list, holds no value until the content is created, so a `<visibility>` or a badge must not depend on what the content of its own hidden section writes. A section's content gets the personalization segment `section` and the slot path segment of the section `id`; it shares the channels of the enclosing view.
- **Personalization key.** The expansion is stored as a JSON map from section `id` to `true`/`false`, under the element's `personalization-key` if one is written, else under the view context's personalization key plus `.accordion`. The context's key names the position of the accordion in the view - every child of a container, every tab, sidebar item and section extends it by its `id` (or the index of an anonymous child) - so two accordions at different places keep apart expansions. A remembered entry overrides the written `expanded`. A change writes only the entry of the changed section back, so two accordions given the same `personalization-key` keep each other's entries as long as their section ids differ.
- **Reveal.** The accordion is a container of the reveal protocol, keyed by section `id`: revealing something inside a collapsed section expands it (and, in an exclusive accordion, collapses the others).

## Content at a button: `<popover>`

`<popover>` (`PopoverElement`, control `ReactPopoverControl`) is a button that opens a surface of arbitrary content beside it. The surface is non-modal: it has no backdrop, the page around it stays usable, and Escape or a press outside of button and surface closes it. It suits content that belongs to one place of the page but would crowd it when shown permanently - the filter of a list, the details of a value, a small settings form. A choice between commands is a `<menu>` instead, and a task the user has to finish or cancel before going on is a dialog (`<open-dialog>`).

```xml
<popover
	image="css:fa-solid fa-filter"
	label="Filter"
	placement="bottom-end"
>
	<content>
		<form input="filter">
			<field attribute="status"/>
		</form>
		<button>
			<action class="com.top_logic.layout.view.command.GenericViewCommand"
				label="Done"
			>
				<close-popover/>
			</action>
		</button>
	</content>
</popover>
```

- **Attributes.** `label` is the text of the button and, in every case, the name assistive technology announces button and surface by. `image` is the icon of the button, shown alone when given. `placement` (default `bottom-start`) says where the surface stands: `top`, `bottom`, `left` or `right` of the button, centered or aligned with its `-start` or `-end` edge (`top-end`, `left-start`, …); a surface that does not fit on its side flips to the opposite one. `open-on` (default `click`) is the gesture opening it: `click` toggles the surface by clicking the button, `hover` opens it while the pointer rests on the button or the surface (a click opens it as well). `css-class` as for every element.
- **Button content.** `<trigger>` holds elements the button shows instead of label and icon - a text, an icon, a badge, several of them side by side. They are presentational only: the button is what the user operates, so a `<button>`, an input or a link inside `<trigger>` would be a control inside a control. The `label` remains the accessible name.
- **Lazy content.** `<content>` holds any elements. The wrapper is required, since the `image` property of the popover and the `<image>` element share a tag name. The content is created when the popover opens for the first time and kept while it is closed, so what the user entered there survives closing. It gets the personalization segment `popover` and is part of the view the popover is written in: it shares that view's channels - a form in the content edits the object of a view channel, a `<write-channel>` in it is seen by the rest of the view. A popover needing channels of its own holds a `<view-ref>`.
- **Closing from the content.** The action `<close-popover/>` (`ClosePopoverAction`) in a command of the content closes the popover, of nested popovers the innermost one. It has no result, and the actions of the chain beside it work with the same arguments, so "apply what was entered, then close" is one command. Outside a popover it does nothing, like `<close-dialog/>` outside a dialog.
- **Reveal.** The popover is a container of the reveal protocol with its content under the key `content`: displaying something that lives inside the content of a closed popover (see [Navigation](doc:view-layer/navigation)) opens it.

## The frame of a dialog: `<window>`

`<window>` (`WindowElement`, control `ReactWindowControl`, client `TLWindow`) is the root element of a dialog view opened by `<open-dialog>`: a title bar with the toolbar commands of the content, a scrolling body, and a footer with the `<actions>` and the button-bar commands.

```xml
<window
	height="75%"
	title="Details"
	width="1200px"
>
	<split-panel>…</split-panel>
	<actions>…</actions>
</window>
```

- **Size.** `width` (default `500px`) and `height` are given in pixels (`600px`) or in percent of the browser window (`80%`, `75%`) - not of the box the window happens to be placed in. Any other value is an error of the view, reported when it is loaded. Without `height` the window opens at the height of its content and grows with it, but does not shrink while it is open: the tallest height it had stays its minimum, so neither its footer nor - centered - the window itself moves when the content gets shorter (another tab, an emptied selection). The next opening starts at the height of the content again. A list with a detail whose height changes with the selection is the typical case; give such a dialog a `height` where it should have its full size from the start.
- **Limits and the user's size.** A window never grows larger than the browser window minus its margin (`--tl-space-lg`) and scrolls its body instead. With `resizable="true"` (the default) the user drags the edges to another size, which takes precedence over `width` and `height` and is remembered per dialog for its next opening while it fits into the browser window; a double click on an edge returns to the configured size.
- **Small screens.** In the compact display class - a browser window up to 768 px wide, the breakpoint of [the display classes](doc:view-layer/mobile#the-display-classes) - every window fills the browser window without margin, like a maximized one: `width`, `height` and the grown height do not apply, the window can be neither moved nor resized, and title bar and footer stay while the body scrolls. Back above the breakpoint, the window is displayed as before.
- **A footer too narrow for its buttons.** The buttons of the footer keep their labels: the leading ones move into the menu "More actions" at the start of the footer, where each shows its label and icon and a destructive command (`tone="danger"`) stays marked as such, so the buttons at the end - the action that commits the dialog - stay visible longest. The button bar of a `<panel>` collapses in the same way. Both set the context `ToolbarKeepsLabels` of `TLToolbar.tsx` around their toolbar; a toolbar without it (a title bar, an app bar) first shows its buttons as icons alone and only then moves them into its menu.

## Content shown in an enclosing region: `<slot>` and `<slot-content>`

A view sometimes owns content that is to be displayed elsewhere - its breadcrumb in the app bar of the shell, the buttons of a wizard step in a footer below the wizard. `<slot-content to="X">` (`SlotContentElement`) declares such content where it belongs; `<slot name="X"/>` (`SlotElement`) marks the place it is displayed at. Neither knows the other, and the elements in between do nothing for it.

```xml
<!-- app.view.xml: the place in the app bar -->
<slot name="appbar-content"/>

<!-- admin/system/services.view.xml: the breadcrumb of the view, shown there -->
<slot-content to="appbar-content">
	<tile-breadcrumb path="serviceNavPath">
		<home-label><en>Services</en></home-label>
	</tile-breadcrumb>
</slot-content>
```

- **The content belongs to the declaring view.** The children of `<slot-content>` are built in the context of the view declaring them, so they see its channels; the slot only displays the controls. They live as long as the `<slot-content>` is displayed: when it leaves the display (another tab, another case of a switch, the next frame), its content disappears from the slot, and it reappears when the contribution is displayed again. At its own position, `<slot-content>` displays nothing.
- **Routing by tree distance.** A contribution goes to the slot of the same name nearest to it in the element tree - the smallest number of steps up to a common ancestor and down again (`SlotRegistry`, `SlotPath`). A slot inside an element therefore catches the contributions inside it before a slot of the same name further out: a `<slot name="wizard-actions"/>` beside a `<wizard>` receives the buttons of its steps (see [the wizard](doc:view-layer/navigation)), while a contribution elsewhere in the view goes on to the outer slot. Routing is recomputed once the interaction that changed the display has completed, and before a slot is written: a container switching its content displays the new content and retires the old one in one interaction, so a slot switches from the old contributions to the new ones in one step, without showing both or neither in between. A page is therefore written with its slots already filled.
- **Several contributions** to one slot are all displayed, in the order they were registered.
- **Fallback content.** `<empty>` inside `<slot>` holds elements the slot shows while no contribution is routed to it. The first contribution that reaches the slot replaces them, and they come back when the last one leaves the display - the hint of a wizard footer for a step that raises no buttons, or a default text in the app bar that a view's breadcrumb takes the place of. The elements are built in the context of the view declaring the slot and belong to the slot: they keep their state while a contribution covers them and are disposed with the slot. An application puts such a default into the shipped shell with an overlay of `app.view.xml` (see [extending a view with a same-path overlay](doc:view-layer/overlays)), addressing the slot by its `id`:

```xml
<!-- WEB-INF/views/app.view.xml of the application -->
<view xmlns:config="http://www.top-logic.com/ns/config/6.0">
	<slot config:ref="appbar-content">
		<empty>
			<text tone="helper">
				<label><en>Start page</en><de>Startseite</de></label>
			</text>
		</empty>
	</slot>
</view>
```

- **Shipped slots.** The shell `app.view.xml` offers `appbar-leading` (the sidebar puts its drawer toggle there, `drawer-open-slot-name` of `<sidebar>`) and `appbar-content`, see [the application shell](doc:view-layer/app-shell).

Pitfalls:

- A contribution that finds no slot of its name is displayed nowhere, and that is reported: when the interaction that displayed it has completed, the log gets a warning naming the slot and where the `<slot-content>` is declared, and its control carries the diagnostic `unrouted`, which the UI inspector shows. The check waits for the whole interaction, so a slot that is displayed after its contribution in the same interaction - a page build, a tab switch - catches it without a report; outside an interaction (a session that ends disposes its trees without one) nothing is reported. A contribution is reported once while it stays without slot and again only after a slot has caught it in between. Content meant only for shells that offer the slot - shown in an app bar where there is one, left out elsewhere - is declared `<slot-content to="..." optional="true">`, which suppresses the report. The drawer toggle of a `<sidebar>` whose `drawer-open-slot-name` finds no slot is reported the same way.
- The position in the tree is extended by the containers that list children (`<stack>`, `<grid>`, `<columns>`, `<app-shell>`, `<app-bar>`, a `<switch>`, the tabs of a `<tab-bar>`, the sections of an `<accordion>`, the steps of a `<wizard>`, `<popover>`, `<object-list>`, the panes of a `<split-panel>` by their `id` or, without one, their index, the items of a `<sidebar>` by their `id` and the header and footer of its rail, ...), so a contribution in a pane or an item reaches the slot of its own pane or item. Of two slots of the same name equally near to a contribution, the one registered first wins.
