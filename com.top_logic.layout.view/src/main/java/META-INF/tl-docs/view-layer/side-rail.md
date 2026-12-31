---
description: Read before putting a collapsible column beside other content in a .view.xml with <side-rail> (SideRailElement, ReactSideRailControl, client TLSideRail) - sections with name / label / icon / badge / open / width / max-height / header / <visibility> / <access-control> / reveal / dismiss-on, the strip, open-channel / badge-channel / shown, the modal drawer below drawer-below, a rail in a <split-panel>, what is remembered per user, and a collapsible <data-list>.
order: 22
---

# A collapsible column: `<side-rail>`

`<side-rail>` (`SideRailElement`, control `ReactSideRailControl`, client `TLSideRail`) is a column
beside another element that collapses to a strip. Its `<section>`s stand one below the other in the
column, each with a header that expands and collapses it. The strip shows the `icon` of every
section, with its badge; a click on an icon opens the rail with that section expanded. A second
click on the icon of a shown section collapses it, as a click on its header does, and leaves the
rail open. Only the icon of a section without header (`header="false"`), which cannot be collapsed,
closes the rail. The rail as a whole is closed by its `open-channel`, e.g. a button of the view
that toggles it.

A rail with one section is the collapsible column of any element, e.g. a list. A rail with several
sections is a side panel beside a main view, e.g. the sources, the plan and the memory beside a
chat. The demo application shows it under *Side rail* (`demo/side-rail-demo.view.xml` of
`com.top_logic.demo.react`).

```xml
<split-panel orientation="horizontal" resizable="true">
	<panes>
		<pane size="320" unit="px">
			<side-rail open-channel="railOpen" badge-channel="railBadge" drawer-below="44">
				<section name="contacts" header="false" icon="css:bi bi-person-lines-fill" dismiss-on="contact">
					<label><en>Contacts</en></label>
					<data-list selection="contact" ...>
						<title><en>Contacts</en></title>
					</data-list>
				</section>
				<section name="tickets" badge="ticketCount" icon="css:bi bi-ticket-perforated" open="false">
					<label><en>Tickets</en></label>
					<data-list count="ticketCount" .../>
				</section>
			</side-rail>
		</pane>
		<pane size="100" unit="%">
			<form input="contact">...</form>
		</pane>
	</panes>
</split-panel>
```

## The rail

- `side` - `left` (default) or `right`: the side of its neighbour the rail stands on, and the edge
  its drawer slides in from.
- `strip` (default `true`) - whether the strip of section icons is shown. Without it, the rail opens
  only through its `open-channel`.
- `open` (default `true`) - whether the rail starts open, for a user who has not opened or closed it
  yet.
- `width` (pixels, default 280) - the width of the column outside a split panel, which the user drags
  at its inner edge. The drawer has the width of the column (the `width` of a shown section taking
  precedence) where the area beside the strip holds it twice; in a smaller area the drawer spans the
  area beside the strip.
- `drawer-below` (rem, default 0 = never) - see [narrow areas](#narrow-areas).

## Sections

- `name` (mandatory) - the key of the section within the rail; an overlay of the view adds, places,
  changes or removes a section by its name.
- `label`, `icon` - the title of the section in its header and the name and icon of its strip icon.
- `open` (default `true`) - whether the section starts expanded.
- `width` (pixels, default 0) - a width the section asks for while it is shown, in the column and in
  the drawer, e.g. for a document.
- `max-height` (pixels, default 0) - the section takes the height of its content up to this height,
  header included, and the other expanded sections share the rest of the column, e.g. a short list
  below a section that shows a document. Higher content scrolls within the section. Without it, the
  expanded sections share the height of the column equally.
- `badge`, `badge-role`, `badge-label` - as on every [badged element](doc:view-layer/badges): on the
  strip icon and in the header of the section.
- `<visibility>` - the section is left out of the rail, strip icon included, while its condition
  does not hold. Its badge keeps counting.
- `<access-control>` - the section shows its content only while the user holds an operation on an object
  (see [access control of UI units](doc:view-layer/access-control)). While the check does not allow the
  content, the section is left out or shows a placeholder, and its content is neither created nor sent.
  Its badge is withheld then: it is shown and counted only while the check allows the content and the
  `<visibility>` holds. When the right comes back, content and badge do as well, and what was seen of the
  badge is not counted again.
- `header="false"` - the section has no header and is always expanded, for content that brings a
  title bar of its own; its label still names its strip icon and the section.
- `reveal="true"` - whenever an input of the `<visibility>` condition takes a new value for which the
  condition holds, the rail opens with the section expanded, e.g. for what an agent presents. This is
  no choice of the user and is not remembered. A section whose `<access-control>` does not allow its
  content does not show itself.
- `dismiss-on` (channels) - while the rail is a drawer, a new value of one of these channels closes
  the drawer, e.g. the selection of a list in the section, so that a pick ends the visit. The column of
  a rail that is no drawer stays as it is, and nothing is remembered.

The content of a section is built at once and stays mounted while the section is collapsed or the
rail closed, so it keeps what the user did there and keeps reporting its badge. That includes a section
hidden by its `<visibility>`: its content writes its channels, e.g. the `count` of a list. The content of
a section with an `<access-control>` is built when the check allows it and the `<visibility>` holds for
the first time; a channel only this content writes holds no value before.

The section that is open when it is hidden disappears, the rail stays open, and the section is open again
when it is shown again. A hidden section is not opened by a command.

While all sections are hidden, the rail displays nothing and takes no room: a rail in a `<split-panel>`
leaves the split, strip included. A column keeps that it is open and is back with the first section shown.
A drawer that is open closes, since it would cover its neighbour with nothing in it.

An agent observing the page gets what the user sees: from a closed rail the names of its sections, from an
open one also the content of the expanded sections, addressed as `section[<name>]`, and nothing of a
hidden section. The command `showSection` of the rail opens a section. For the same reason the content of
a closed rail or a collapsed section contributes nothing to the address of the page.

## Channels

- `open-channel` - follows whether the rail is open (its column, or its drawer where it is one), and
  opens or closes it when written, so a button or a command elsewhere opens the rail. A command that
  toggles the channel shows whether the rail is open with an
  [`active-expr`](doc:view-layer/commands#a-toggle-active-expr):

  ```xml
  <generic-command inputs="railOpen" active-expr="$railOpen" badge="railBadge"
  		image="css:bi bi-layout-sidebar" placement="TOOLBAR">
  	<label><en>Side rail</en></label>
  	<execute-script function="!$railOpen">
  		<with-result><write-channel name="railOpen"/></with-result>
  	</execute-script>
  </generic-command>
  ```

  Where the channel refuses the value, e.g. because a form bound to it holds unsaved input, the rail
  stays as it is until the user has answered the question: *Discard* and *Save* open or close it. This
  also holds for an opening by `reveal` and a closing by `dismiss-on`.

- `badge-channel` - receives what the badges of the sections count beyond what the user has seen, as
  a number. A badge counts as seen while its section is shown: the rail open, the section expanded and
  not hidden. A collapsed section therefore counts as new also while the rail is open; a dot adds
  nothing to the number. The badge itself goes on showing the whole count.

  What was seen is remembered for the object the badge is computed from, for the last 100 objects and
  as long as the rail is displayed: with a badge counting the tickets of the project on the channel
  `project`, tickets seen of one project are not taken off the count of another one. The object is the
  single one on a channel the `badge` channel is computed from; a list of objects is what is counted.
- `shown` - a channel holding a boolean that says whether the rail is on screen at all, for a rail in
  a frame that may be closed, such as a dock: while it holds `false`, nothing counts as seen. Empty,
  the rail is on screen whenever its view is.

## Remembered per user

Whether the rail is open, which sections are expanded and the width the user dragged are stored in
the personal configuration under the personalization key of the element. An opening caused by
`reveal`, by `dismiss-on` or by the drawer is not stored.

## In a split panel

The rail takes part in the collapse of its pane (see [split panels](doc:view-layer/layout#panes-the-user-resizes-split-panel)):
closed, its pane shrinks to the strip and the other panes take the room; open, the column fills the
pane, whose size the split panel's handle and remembered sizes decide. A shown section with a `width`
widens the pane for as long as it is shown, without changing the size the user gave the pane. The
rail may close even as the last open pane, since its strip stays usable.

## Narrow areas

Where the area the rail stands in - the element its drawer is anchored in, the nearest positioned
element around the rail - is narrower than `drawer-below` rem, the rail keeps only its strip, and
opening it opens a modal drawer over its neighbour, beside the strip, named by the labels of the
sections it shows. The drawer is the one of the design system (`ReactDrawerControl` with
`setModal`): a scrim over the area, the focus inside, Escape and a click on the scrim close it, and
the focus returns to the strip icon. Escape is the innermost layer's: in a frame that closes on
Escape itself, such as a chat dock, Escape closes the drawer first. The column choice of the user is
left alone meanwhile and comes back when the area is wide enough again. Where the panes of a split
panel stand below each other, as on a phone, the strip lies across in a row of its own; the drawer is as
wide as the area and ends at that row, where a tap closes it. The area is looked up anew whenever the
rail or its area changes size, so a rail in a frame that is hidden at first, such as a closed chat
dock, measures the area it stands in once the frame is shown; an area without width is not measured.

## A collapsible list

A `<data-list>` has no collapse of its own. A list that is the master of a detail stands in a titled
`<panel>` in the `<selector>` of an
[`<adaptive-detail>`](doc:view-layer/navigation#master-detail-that-adapts-to-the-viewport-adaptive-detail),
where the panel can be minimized. Any other list that collapses to a strip and opens as a drawer
where its place is narrow stands in a rail with one section - `header="false"` when the list has a
title of its own, and `dismiss-on` naming the list's `selection`, so that a pick closes the drawer.
See [lists](doc:view-layer/lists).

## Styling

The client classes are `.tl-side-rail`, `.tl-side-rail--start` / `.tl-side-rail--end`,
`.tl-side-rail__strip`, `.tl-side-rail__column`, `.tl-side-rail__handle` and the section parts
`.tl-side-rail__section`, `__header`, `__body` (design system, `side-rail.css`, contract
`side-rail.contract.md`); the states are `data-tl-state~="open"`, `~="drawer"` and `~="resizable"`,
and `data-tl-state~="headless"` on a section without header. The state contract of the controls is
`SideRailState` and `SideRailSectionsState` (`state.proto`).
