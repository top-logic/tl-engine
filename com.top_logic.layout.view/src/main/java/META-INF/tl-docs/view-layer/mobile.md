---
description: Read before composing the first page of an application in a .view.xml, and before reviewing existing pages for a phone - which element a page is built from so that it works on a phone and on a wide screen (<adaptive-detail> for a list with its detail, <split-panel> for panes that belong together, nested <adaptive-detail> with <home-label>, <display-switch>, <display-class-channel> for a script that needs the display class, a dialog for rarely used settings), what each element does on a phone (sidebar, panel toolbar, table with fixed-columns and hide-when-compact, form, window, split-panel, pdf, app bar, breadcrumb), where commands on the selected object belong, and how to check a page at 390 x 844.
order: 12
---

# Pages for a phone and a wide screen

A page of the view layer works on a phone and on a wide screen without a second version, when it is built from the elements that adapt. Most of that is decided by one choice per page: is it a selection with its detail, or panes that belong together? This article starts from that choice, then lists what each element does on a phone, shows a complete page, and ends with the review of an existing user interface.

## The display classes

A browser window up to 768 px wide has the display class `compact` (a phone), a wider one `regular`. Every browser window has its own class, whether its view contains an `<app-shell>` or not: the application, the help window, a panel in a window of its own, a login page. The page reports the class to the server when it loads and whenever the window crosses the breakpoint (`display-class-report.ts`, `DisplayClass`), and the elements switch their presentation. For the style sheets, the root element of every page carries the class as `data-tl-display="compact"` or `"regular"`, so a table or a breadcrumb looks the same in the application, in a dialog and in a window without shell. Until the first report of a new window has arrived, the server builds the wide presentation; a reload starts with the class the window had. Only the width counts: a phone held sideways (844 x 390) is `regular` and shows the wide presentation, with the sidebar beside the content. An element that covers the whole window there can give its content the class `compact`, as an open `<chat-dock>` does. What the height does not suffice for adapts by its own size: the panes of a vertical `<split-panel>` stand in one scrolling column there as on a phone.

A script asks for the class through a channel, `<display-class-channel name="display"/>` in the `<channels>` of the view: it holds the text `"compact"` or `"regular"`, the words of `<display-switch>` and of the style sheets, and follows the window. So a value may depend on the class while the content stays the same - its opened nodes, its cursor, the input in a field:

```xml
<channels>
	<display-class-channel name="display"/>
	<derived-channel name="hint"
		expr="$display == 'compact' ? 'Tap an entry to open it.' : 'Select an entry.'"
		inputs="display"
	/>
</channels>
```

See [the channel](doc:view-layer/channels#the-display-class-of-the-window-display-class-channel) for which window it names in a dialog or a panel in a window of its own.

Independent of the width, a device whose only pointer is a finger (the media query `(hover: none) and (pointer: coarse)`) gets touch targets of at least 44 px: buttons, links, the cells of the selection column, menu and sidebar items, tabs, segments, calendar days, the handles of a split panel and the headings of a table can be hit with a finger, also where they are drawn smaller. A mouse and a trackpad keep the dense presentation.

## Which element a page is built from

| The page shows | Element |
| --- | --- |
| A list (table, tree) and the detail of its selected object | [`<adaptive-detail>`](doc:view-layer/navigation#master-detail-that-adapts-to-the-viewport-adaptive-detail): side by side or as a drawer on a wide screen, a drill-in with an arrow back on a phone. |
| Panes that belong together (an input and its result, an element and its configuration, a form and its preview) | [`<split-panel>`](doc:view-layer/layout#panes-the-user-resizes-split-panel): side by side or below each other on a wide screen, in one scrolling column on a phone. |
| A tree, a list of the selected node, the detail of the selected entry | Nested `<adaptive-detail>`: the `<detail>` of the outer one holds the inner one, which names the outer selection in `reset-on`. `detail-display="drawer"` on the inner one keeps the list wide when its detail is a short form. |
| Levels that are pages of their own, with an address of their own, or a depth not known in advance | [`<tile-stack>`](doc:view-layer/navigation#drill-down-navigation-with-tile-stack). |
| A form with a preview (a PDF, a picture, a document) | A `<split-panel>` inside the `<detail>`: beside the form on a wide screen, below it on a phone. |
| Rarely used properties of the selected object | A command in the toolbar of the list that opens a [`<window>`](doc:view-layer/layout#the-frame-of-a-dialog-window), not more fields in the form. On a phone the window takes the whole screen. |
| Another arrangement per display class | [`<display-switch>`](doc:view-layer/navigation#different-arrangements-per-display-class-display-switch). |
| The same content, where only a value depends on the display class (which entry is marked, a text) | [`<display-class-channel>`](doc:view-layer/channels#the-display-class-of-the-window-display-class-channel) as input of a `<derived-channel>`: the content is not built anew. |

The deciding question for a page with two panes is whether the second pane matters before something is selected in the first. If not, it is a detail, and `<adaptive-detail>` gives each side the whole screen of a phone. A `<split-panel>` around a list and its detail shows both below each other on a phone: the user scrolls past the whole list to reach the detail, and the detail shows "nothing selected" until then.

## What each element does on a phone

Nothing is configured for any of this; it follows the display class.

- **Sidebar.** The sidebar moves into a drawer that the button at the start of the app bar opens; choosing an item closes it.
- **App bar.** The buttons at its start and end (menu, help, development, account) are 44 px wide, show their icons only and always stay inside the bar. Areas that show nothing take no room - an empty slot, the start without a menu button, a breadcrumb without a level before the current page. The title shortens with an ellipsis; where less than a readable width is left, it is not shown at all. Content placed in the app bar with `<slot-content to="appbar-content">` keeps a minimum width; where the bar has no room for it, it is hidden as a whole, never drawn in part. An input that matters on a phone therefore goes into the page there, see [content of the app bar on a phone](#content-of-the-app-bar-on-a-phone).
- **Breadcrumb.** A `<breadcrumb>` or `<tile-breadcrumb>` shows only the way back on a phone: a link to the entry before the current page, with a back chevron, at least 44 x 44 px, its name cut with an ellipsis. In the app bar it is never hidden: the title of the bar gives way first. In an `<inset>` of its own above the content (a `<tile-breadcrumb>` over a `<tile-stack>`), it is a row as high as the bar of an `<adaptive-detail>`, at the side inset of the panel below, separated from it by a line.
- **Panel.** Directly below the bar of an `<adaptive-detail>`, the panel draws no title bar: its title and its commands stand in that bar, see [one head on a phone](#one-head-on-a-phone). Elsewhere, the title bar keeps its toolbar. When the commands do not fit, the toolbar first drops their labels and shows the icons, then moves commands into its overflow menu. The button to maximize a panel is not offered. The buttons at the foot of a window and a panel keep their labels and move into the overflow menu instead.
- **Table in a form.** The title bar of an `<attribute-table>` gives way like that of a panel: the title and the help icon stay free, the commands show their icons only and then move into the overflow menu ([the table of an attribute](doc:view-layer/tables#the-table-of-an-attribute-attribute-table)).
- **Table.** Columns marked `hide-when-compact="true"` are left out ([columns left out on a phone](doc:view-layer/tables#column-declarations)). The other columns keep their widths, and the table scrolls sideways. `fixed-columns="1"` keeps the column naming the row in view while the others are swiped; fixed columns together take at most half of the table's width, beyond that they scroll with the others ([fixed columns in a narrow table](doc:view-layer/tables#fixed-columns-in-a-narrow-table)). The filter bar wraps its search and chips. A finger changes the width of a column at its grip, 44 px wide, as a mouse does; the grip straddles the border to the next column, so a heading gives up only part of that width to it.
- **Calendar.** The bar above the days follows the width of the `<calendar>` itself, not the display class: with less room, the choice of the view and *New* move into a row below the title, and in a narrow calendar the title and the choice of the view each get a row of their own. The same holds in a narrow pane of a wide window and in a dialog.
- **Form.** The fields share as many columns as the width holds, on a phone mostly one. A label of `label-position="auto"` moves from beside its input to above it when the column is narrower than 400 px.
- **Formatted text.** A table or a code block of a displayed text (a help page, an `<html>`) that is wider than the text scrolls sideways in itself; the text keeps the width of the screen.
- **Window.** A `<window>` fills the screen without margin, whatever its `width` and `height`; the title bar and the button bar stay, the body scrolls ([the frame of a dialog](doc:view-layer/layout#the-frame-of-a-dialog-window)).
- **Split panel.** The open panes stand below each other in one column that scrolls as a whole, whether the split panel is horizontal or vertical, without handles. Forms and tables are as high as their content, a PDF, a document or a diagram is as high as the visible area. A single open pane beside collapsed ones fills the screen instead. See [split panels](doc:view-layer/layout#panes-the-user-resizes-split-panel).
- **Low screen.** In the landscape view of a phone, filling content below form rows (a PDF viewer, a document, a diagram, a table) keeps a usable height, and the panel body or page region scrolls instead ([filling content keeps a usable height](doc:view-layer/basics#filling-the-available-height-the-fill-contract)).
- **PDF viewer.** On a touch screen, every control of the toolbars of `<pdf>` is 44 px, also with the annotation tools (`editable`); its panels stay inside the frame at any height; a toolbar that does not fit into one row wraps into a second one, and PDF.js moves the paging, print and download buttons into its menu "Tools" ([PDF documents](doc:view-layer/display#pdf-documents-pdf)).
- **`<adaptive-detail>`.** The selector fills the screen; selecting an object replaces it by the detail (with a keyboard, the arrow keys only move the cursor through the list; Enter or Space opens the detail). The bar above the detail holds an arrow back to the previous level ([the way back](doc:view-layer/navigation#master-detail-that-adapts-to-the-viewport-adaptive-detail)), the title and the commands of the detail ([one head on a phone](#one-head-on-a-phone)) and the commands of the list on the selected object, see [below](#commands-on-the-selected-object-belong-to-the-list). Where the room is short, the title is cut first; then the commands show their icons only, and what still does not fit is in the overflow menu. The arrow keeps its size. The list and the detail are the same controls as on a wide screen: turning a tablet or resizing the window loses no input in a form.

## One head on a phone

On a phone, a page has one head: the bar above the detail of an `<adaptive-detail>`. What stands directly below it draws no head of its own but puts its title and its commands into the bar. The head of a list `Currencies [New]` becomes `‹ Euro [Edit] [Delete]` over the detail: the arrow back, the title of the detail's panel, the commands of the detail, and behind them the [commands of the list](#commands-on-the-selected-object-belong-to-the-list). A `<chat-dock>` that fills the window has such a head as well, with the button that closes the dock at its end.

Nothing is configured for it, and there is no switch. The position on the page decides:

- **Handed over** is the head of a `<panel>` - its title with the explanation, `<title-content>`, the content at the end of its head, the toolbar and the buttons except "Minimize" - and the head of a `<chat-conversation>`.
- **Passed on** is the bar to what stands at its lower edge over the full width: through a `<view-ref>`, to the first displayed child of a vertical `<stack>`, to the first pane of a `<split-panel>` that shows its panes in one column, or to its only open pane, and through a `<panel>` without a head to its content. An `<adaptive-detail>` inside a dock puts its bar into the head of the dock.
- **Everything else keeps its head**: a panel below a tab bar, beside other content, in the second pane of a split panel or behind other rows, a panel drawn as a card (`appearance`), one with a `width` of its own, and a minimized one, whose title bar is what opens it.
- **The title** is that of the panel. Where the content gives none - a detail with tabs, a card, a panel without a title -, the bar shows the name of the selected object.
- **Dialogs keep their head**: the title of a `<window>` names the task.

So give the panel of a detail a title that tells what is shown (the name of the object rather than "Details"): on a phone it is the title of the page.

A React component of your own that replaces `TLPanel`, `TLAdaptiveDetail` or `TLChatDock` takes part with `useOfferedHead` and `useHeadBar`, see [the building blocks](doc:view-layer/customer-component-library#installation-root-wrappers-and-replacements).

## Commands on the selected object belong to the list

A command that acts on the selected object - Delete, Edit in a dialog, Close, Reset - stands in the `<commands>` of the list's panel. On a wide screen it is in the toolbar above the list, beside *New*. Where the detail covers the list, `<adaptive-detail>` offers the same command at the detail:

- On a phone, at the end of the bar above the detail, behind the commands of the detail.
- In a drawer (`detail-display="drawer"`), beside the title of the drawer; the command stays in the toolbar of the list as well, which is still visible.

It is one command in both places, with its label, icon, tone, confirmation, executability and shortcut, and nothing is configured for it:

```xml
<adaptive-detail selection="currency">
	<selector>
		<panel>
			<title>…</title>
			<commands>
				<!-- "New currency": needs no selection, stays at the list -->
				<generic-command image="css:bi bi-trash" inputs="currency" placement="TOOLBAR">
					<label><en>Delete</en><de>Löschen</de></label>
					<confirm expr="…"/>
					<delete-object/>
					<write-channel name="currency" clear="true"/>
				</generic-command>
			</commands>
			<table selection="currency" types="…">…</table>
		</panel>
	</selector>
	<detail><panel>…<form input="currency">…</form></panel></detail>
</adaptive-detail>
```

- **Which commands are offered at the detail.** Those with the placement `TOOLBAR` or `BUTTON_BAR` in the `<commands>` of the list's panel (also of a form, an accordion section or the shown tab in it) that declare the selection as an input of their own: the channel named by `selection`, or a `<derived-channel>` computed from it, such as "the selection while it is a milestone". An input written only at an action inside the command does not count. A value the list writes beside the selection to a channel of its own is not computed from the selection either; name the selection as a further input then (`inputs="selectedType, selectedNode"`).
- **A button in the content of the list is not one of them** - a `<button>`, a `<menu>`, a `<floating-action>`, the commands of a row or of a context menu. On a phone, it is out of reach while an object is selected.
- **A command that needs no selection** - New, Generate samples, a command over all rows - stays at the list alone, and so does one using the selection of the level above ("New milestone" in the milestones of the selected scope).
- **Several levels.** On a phone, the bar offers the commands of the deepest level with a selection: while a milestone is shown, those of the milestones, not those of its scope. A drawer inside a drawer offers those of its own list.
- **What belongs to the content of the detail stays there:** Edit, Save and Cancel of its form, "Edit diagram", "New step" above the steps of the selected plan.
- **Declare a command once.** One that stands both at the list and at the detail is shown twice, on a phone twice in the bar above the detail.
- **Several selected rows** (`selection-mode="multi"`): on a wide screen the command acts on all of them; on a phone, where a tap opens the detail of one row, on that row.
- **A delete ends by clearing the selection** (`<write-channel name="…" clear="true"/>`); on a phone the user then sees the list again, without the deleted row. A tree as the list selects the parent of a deleted node unless the command clears the selection, so a phone shows the detail of the parent.

## Content of the app bar on a phone

An input in the app bar - a field to jump to an object by its name, say - has little room on a phone, and the bar hides it when the title and the buttons at its end leave too little. Write the input once in a view of its own and place it per display class with `<display-switch>`: in the app bar on a wide screen, first in the page on a phone. The `<view-ref>` binds the channels of the page, so both places read and write the same values.

```xml
<display-switch>
	<regular>
		<slot-content to="appbar-content">
			<view-ref view="tickets/jump.view.xml">
				<bind channel="jump" to="jump"/>
				<bind channel="ticket" to="ticket"/>
			</view-ref>
		</slot-content>
	</regular>
	<compact>
		<view-ref view="tickets/jump.view.xml">
			<bind channel="jump" to="jump"/>
			<bind channel="ticket" to="ticket"/>
		</view-ref>
	</compact>
</display-switch>
```

Only the content of the current class is built; crossing the breakpoint builds the other one, and its contribution to the app bar is removed with it (`tickets.view.xml` of `com.top_logic.demo.react`).

## A complete page

`demo/responsive-md-demo.view.xml` of `com.top_logic.demo.react` (*Demos* → *Responsive Master-Detail-Demo*) is a page of three levels: project scopes, the milestones of the selected scope, and the selected milestone as a form beside a preview. On a wide screen the levels stand side by side as columns; on a phone each level fills the screen, with a link back to the one before.

```xml
<adaptive-detail selection="selectedScope">
	<home-label>
		<en>Project Scopes</en>
		<de>Projekt-Scopes</de>
	</home-label>
	<selector min-size="200" size="22">
		<panel>
			<title>…</title>
			<commands><!-- "New project scope": needs no selection --></commands>
			<table selection="selectedScope" types="tl.demo.projectManagement:ProjectScope">…</table>
		</panel>
	</selector>
	<detail>
		<adaptive-detail reset-on="selectedScope" selection="selectedMilestone">
			<selector min-size="200" size="28">
				<panel>
					<title>…</title>
					<commands>
						<!-- "New milestone": uses the selected scope -->
						<!-- "Display settings": acts on the selected milestone, opens demo/milestone-settings.view.xml -->
						<generic-command inputs="selectedMilestone" placement="TOOLBAR">
							…
							<open-dialog bind-input-to="model" dialog-view="demo/milestone-settings.view.xml"/>
						</generic-command>
					</commands>
					<table selection="selectedMilestone" types="tl.demo.projectManagement:Milestone">…</table>
				</panel>
			</selector>
			<detail>
				<split-panel orientation="horizontal" resizable="true">
					<panes>
						<pane min-size="360" size="60" unit="%">
							<panel>
								<title>…</title>
								<form input="selectedMilestone" label-position="side" max-columns="1" with-inset="true">
									<field attribute="name"/>
									<field attribute="dueDate"/>
									<field attribute="approved"/>
								</form>
							</panel>
						</pane>
						<pane min-size="240" size="40" unit="%">
							<panel>
								<title>…</title>
								<html display="document" input="milestoneReport" print="true"/>
							</panel>
						</pane>
					</panes>
				</split-panel>
			</detail>
		</adaptive-detail>
	</detail>
</adaptive-detail>
```

- **`<home-label>`** names the first level for the arrow back: its tooltip and what a screen reader says ("Back to Project Scopes"); the deeper levels are named by the selected objects.
- **`reset-on`** clears the milestone when another scope is selected, so the detail never shows a milestone of the previous scope.
- **The sizes** give the room to the form: the list of scope names is narrow, the milestones take 28 % of the rest, the form 60 % of the third column. Form and preview stand side by side while the third column holds their `min-size`s (360 and 240 px plus the handle), in a window from about 1350 px on; a narrower window, and every phone, shows the preview below the form.
- **The preview fills** its pane, so on a phone it is as high as the visible area below the form.
- **The display settings** of a milestone are rarely changed and stay out of the form: a command in the toolbar of the milestone list opens them in a `<window>`, which takes the whole screen on a phone. There the command stands in the bar above the detail while a milestone is shown.

## Typical mistakes

- **A list and its detail in a `<split-panel>`.** On a phone both stand below each other; the detail is reached by scrolling past the list and is empty until a row is selected. Use `<adaptive-detail>`.
- **Everything visible at once.** A tree, its list, the form of the entry and a preview in nested split panels are five panes side by side on a wide screen and a long column on a phone. Nest `<adaptive-detail>` per level, and keep only what belongs together (form and preview) in a split panel.
- **A command on the selected object that a phone does not show.** It is a button in the content of the list, or it names the selection only at an action: declare it in the `<commands>` of the list's panel with the selection as its own input, see [above](#commands-on-the-selected-object-belong-to-the-list).
- **A command on the selected object at the detail.** It works, but stands away from the *New* of the list, and beside the form's own commands. A copy at the list shows it twice on a phone.
- **A detail that does not fill.** A form as the whole detail is as high as its content; the bar above it, with the title and the commands, scrolls out of view on a long form. Put content that fills (a table, a preview) into the detail where its title and toolbar must stay in view, see [the drill-in](doc:view-layer/navigation#master-detail-that-adapts-to-the-viewport-adaptive-detail).
- **An input only in the app bar.** On a phone the bar may have no room for it; place it with `<display-switch>`.

## Checking a page

- **In a desktop browser,** switch on the device mode of the developer tools with a phone (Chrome: "iPhone 12 Pro", 390 x 844). The page switches to the compact presentation at once. Touch targets appear only with touch emulation (the device mode turns it on).
- **In an automated check,** set the window to at most 768 px width (390 x 844 with touch emulation) and look at every changed page there and at 1600 x 900.
- On the phone, go through each page: select in each list, open the detail, use each command in the bar above it, go back. Nothing may be cut off or reachable only by scrolling the whole page sideways, every command that matters must be enabled somewhere, and a delete must lead back to the list.

## Reviewing an existing user interface

1. **Find the candidates.** Every view with a `<split-panel>` whose panes hold a table or tree with a `selection` and something bound to that selection: `grep -rlE '<split-panel' WEB-INF/views | xargs grep -l 'selection="'`. Decide per view: a selection and its detail becomes an `<adaptive-detail>`; panes that belong together stay a `<split-panel>`.
2. **Convert a page.** Replace the `<split-panel>` by `<adaptive-detail selection="…">`, the pane of the list by `<selector>`, the pane of the detail by `<detail>`; `size`, `unit` and `min-size` of the panes move onto them. Keep the `id`s of panels, tables and forms: overlays of the view and the stored personalization of tables refer to them. Name the first level with `<home-label>`.
3. **Move the commands** that act on the selected object from the detail into the `<commands>` of the list's panel, if they are not there already, see [above](#commands-on-the-selected-object-belong-to-the-list). The commands of the detail's form and content stay.
4. **Check** each converted page at 1600 x 900 (list and detail side by side, selecting shows the detail, the commands work as before) and at 390 x 844 (the list, after a tap the detail below one bar with the arrow back, its title and its commands, back shows the list).
