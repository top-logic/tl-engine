---
description: Read before showing a selectable list of objects in a .view.xml in the style of a contact or message list - <data-list> (DataListElement, client TLDataList, design system tl-list) with rows of any kind (stored objects, transient objects, dictionaries, texts) and the row-key recognizing computed ones, inputs (also as further arguments of the functions of an entry, to switch what the entries show), observed-types, lines (attribute / value / emphasis), <leading> avatar or icon, <trailing> metadata text or badge or a template with element-channel (e.g. a status pill with a tooltip), group-by, selection and count channels, excluding rows from the selection with selectable, search, a list in a collapsible <side-rail>, header commands, row-commands / row-channel / row-actions, files dropped on the list or an entry (<drops> with <file-drop>), row-css-class, and a <context-menu> around the list.
order: 62
---

# Lists of objects: `<data-list>`

A `<data-list>` shows a set of objects as a list of entries in the style of a contact or message
list: in front an avatar or an icon, then one or more lines of text, after them metadata text or a
badge, and a trigger for the commands of the entry. The entries can be grouped under headings and
searched; a click selects an entry. It is the element of choice for
a master-detail picker of moderate size. It renders all of its entries - for large sets of objects,
use a [table](doc:view-layer/tables), which loads its rows as they scroll into view.

The demo application shows it under *List* (`demo/data-list-demo.view.xml` of
`com.top_logic.demo.react`) - the tab *By initial* a list of computed rows with a `row-key` -, and
under *Status list* (`demo/data-list-status-demo.view.xml`) with a switch changing what the entries
show.

```xml
<channels>
	<channel name="contact"/>
</channels>

<context-menu target-channel="target">
	<data-list
		observed-types="Contacts:PersonContact, my.module:Ticket"
		selection="contact"
	>
		<title>
			<en>Contacts</en>
			<de>Kontakte</de>
		</title>
		<rows>all(`Contacts:PersonContact`)</rows>
		<group-by><![CDATA[c -> $c.get(`Contacts:PersonContact#name`).subString(0, 1).toUpperCase()]]></group-by>
		<leading name="c -> $c.get(`Contacts:PersonContact#name`)"/>
		<lines>
			<line attribute="name"/>
			<line attribute="email"/>
		</lines>
		<trailing
			display="badge"
			value="c -> $c.referers(`my.module:Ticket#assignee`).size()"
		/>
	</data-list>
	<commands>
		<generic-command inputs="target" placement="CONTEXT_MENU">…</generic-command>
	</commands>
</context-menu>

<form input="contact">…</form>
```

## Rows

- `rows` is a TL-Script expression computing the objects, the same as the rows of a `<table>`. The
  values of the `<inputs>` channels are its arguments, in order (`<inputs><input channel="…"/></inputs>`).
- A row may be any value: a stored object, a transient object, a dictionary, a text, a number. The
  functions of the entry, the selection, the commands and the template work with that value. Only a
  `<line attribute="…"/>` or `<trailing attribute="…"/>` needs a model object: for any other row it is
  an error naming the row and the attribute. A `null` among the rows is left out, with a warning in the
  log.
- A stored object is one entry, also when `rows` yields it twice. Equal values - two dictionaries with
  the same content - are two entries, which are selected together, as in a table, since the `selection`
  channel cannot tell them apart.
- A recorded selection, row menu, context menu or file drop names the row by its business key, not by
  its id, see [object ids and keys](doc:view-layer/headless-interface#object-ids-and-keys). Equal rows
  have the same key: a replay takes the first one.
- `row-key` computes what identifies a row that is computed anew with every update, as for a
  [table](doc:view-layer/tables#selecting-rows-and-nodes): the entry keeps its selection, and the
  `selection` channel receives the new value. It is a script without parameters, which sees the row as
  `$row` - or by the name `row-as` gives it - and the inputs by their names. Without it, a row is
  the same row as long as it is equal: a dictionary with changed content leaves the selection.

  ```xml
  <data-list selection="step" row-key="$row['id']">
    <rows>[{'id': 1, 'name': "Check"}, {'id': 2, 'name': "Approve"}]</rows>
    <lines>
      <line value="row -> $row['name']"/>
    </lines>
  </data-list>
  ```
- `observed-types` (comma-separated type names) makes the list follow the model: a created,
  changed or deleted object of one of these types runs `rows` again, as does a new value of an
  input channel. An expression reading objects of other types - the tickets counted for a contact -
  names those types too, so that a change there updates the entry.
- `row-css-class` is a function of the row computing additional CSS classes for the entry
  (`tl-list__item`) - the hook for a state the application styles itself (a done step, a running
  job). `css-class` is the class of the list itself, as on every element.

## The entry

- `<lines>` holds the lines of an entry, top to bottom - the columns of a table, stacked. A
  `<line attribute="…"/>` shows an attribute of the row object, a `<line value="row -> …"/>` a
  computed text. `emphasis` is `primary` or `secondary`; without it the first line is primary and
  every further one secondary. `mark-invisible="true"` names each invisible character of the line by
  its code where it stands, for a text from outside the application. A secondary line that is empty for a row is not drawn. Without lines
  an entry shows the label of its row.
- `<leading name="row -> …" image="row -> …"/>` stands in front of the lines: an avatar (part
  `Avatar`) showing the picture of the row or the initials of its `name`, on the color category the
  name maps to. `image` computes an icon, the text of an icon resource (`css:bi bi-building`),
  image data of at most 32 KB or an object, which stands for its icon. An icon of an icon font is
  drawn as icon instead of the avatar; a picture is drawn in the avatar.
- `<trailing attribute="…" | value="row -> …" display="text|badge"/>` stands after the lines:
  metadata text (`text`, the default, e.g. a date) or a badge (part `Badge`) for a count or a short
  status. An empty value - and `0` as badge - shows nothing. A number is written in the number
  format of the user. This short form shows a value; for more, the slot takes a template, see
  below.

### Functions of an entry and the inputs of the list

Every function of an entry - `value` of `<line>` and `<trailing>`, `name` and `image` of
`<leading>`, `group-by`, `row-css-class` and `selectable` - takes the row, followed by the values of
the `<inputs>` in the order `rows` takes them. So one list shows the same objects differently,
depending on a channel of the view:

```xml
<data-list selection="selected">
	<inputs>
		<input channel="items"/>
		<input channel="mode"/>
	</inputs>
	<rows>items -> mode -> $items</rows>
	<lines>
		<line attribute="name"/>
		<line value="row -> items -> mode -> $mode == 'due' ? $row.get(`my.module:Task#due`) : $row.get(`my.module:Task#received`)"/>
	</lines>
</data-list>
```

- A function may take fewer parameters than there are arguments: `row -> …` sees the row alone,
  `row -> items -> …` also the first input.
- A new value of an input computes the entries again, also where `rows` yields the same objects. The
  selection, the scroll position and the keyboard focus stay - also where the focused entry moves to
  another group -, and the search finds the new texts.
- A deleted object on an input is `null` for the functions and for `rows`.
- The [template](#a-template-after-the-lines) after the lines is no function: it reads the channels of the view itself. The
  `<row-commands>` name the channels they read in their own `inputs`.

### A template after the lines

Where an entry needs more than a value after its lines - a status in its colour with a tooltip
explaining it, a button of its own - `<trailing>` holds view content instead of `attribute` /
`value`. The content is instantiated once per entry, with the row object on the local channel
`element-channel` (default `element`), exactly as the item template of an `<object-list>` or the
card of a `<data-grid>`; an entry that stays in the list keeps its instance, a new entry gets
one, and the instance of an entry that left the list is disposed.

```xml
<trailing element-channel="ticket">
	<view-ref view="ticket-status.view.xml">
		<bind
			channel="ticket"
			to="ticket"
		/>
	</view-ref>
</trailing>
```

The referenced view computes the status from the row object and shows it as a pill with a tooltip
(see [Colored values](doc:view-layer/display#colored-values)). `value` computes the displayed
value - here a classifier, drawn in its color - from the input, while the tooltip still sees the
row object and explains the status from it:

```xml
<view>
	<channels>
		<channel name="ticket"/>
	</channels>
	<text
		appearance="pill"
		input="ticket as t"
		tooltip="$t.get(`my.module:Ticket#statusReason`)"
		value="$t.get(`my.module:Ticket#status`)"
	/>
</view>
```

A change of the row object recomputes the text, its color and the tooltip together.

- With a template, `attribute`, `value` and `display` are ignored: the template takes their place.
- The template stands beside the button of the entry, not in it. A click on interactive content of
  the template (a button, a link) is left to it and does not select the entry; a click on the rest
  of the template - the text of a pill - selects the entry like a click on its lines.
- The search of the list filters by the lines of the entries, not by the content of the template.

## Groups, search, a collapsible list

- `group-by` is a function of the row computing the heading of its group. The groups stand in the
  order of their first row, so `rows` decides their order: sort by the group first, then within the
  group. Sorted by a name alone, the groups change places whenever another object comes first.
  Without `group-by` the list is flat.

  ```xml
  <rows><![CDATA[all(`my.module:Task`).sort(comparator(t -> [$t.get(`my.module:Task#priority`), $t.get(`my.module:Task#name`)]))]]></rows>
  <group-by>t -&gt; $t.get(`my.module:Task#priority`)</group-by>
  ```

  An enumeration that is not ordered sorts by its labels; for an order of your own, sort by the
  position in a list of the classifiers (`elementIndex`), as *Status list* of the demo does.
- `search` (default on) shows a search field filtering the entries by the text of their lines, in
  the browser.
- `title` and `empty-text` name the list and its empty state.
- The list [fills](doc:view-layer/basics) like a table: it takes the height its container has left - also below an
  `<inset>` in the same panel - and scrolls its entries there, while its title, commands and search stay in place.
  A list that is to be as high as its entries stands in a `<panel fill="false">`.
- A list that is the master of a detail stands in a titled `<panel>` in the `<selector>` of an
  [`<adaptive-detail>`](doc:view-layer/navigation#master-detail-that-adapts-to-the-viewport-adaptive-detail):
  the panel can be minimized to a strip, and on a phone list and detail replace each other.
- Any other list that collapses to a narrow strip, and opens as a drawer over its neighbours where its place
  is narrow, stands in a [`<side-rail>`](doc:view-layer/side-rail) with
  one section; the list itself has no collapse of its own. A list with a title of its own takes a
  section without header, and `dismiss-on` naming the list's `selection` closes the drawer on a pick:

  ```xml
  <side-rail drawer-below="44" width="264">
  	<section name="contacts" header="false" icon="css:bi bi-people" dismiss-on="contact">
  		<label><en>Contacts</en></label>
  		<data-list selection="contact" ...>
  			<title><en>Contacts</en></title>
  		</data-list>
  	</section>
  </side-rail>
  ```

## Selection and commands

- `selection` is a two-way channel holding the selected object: a click on an entry writes it, a
  value written from elsewhere is shown as selected. `count` is a channel receiving the number of
  entries whenever they change.
- `selectable` excludes single entries from the selection: a function of the row and the
  [inputs of the list](#functions-of-an-entry-and-the-inputs-of-the-list):
  ``selectable="row -> $row.get(`demo.tickets:Ticket#status`) != `demo.tickets:TicketStatus#closed`"``,
  or `row -> project -> …` with an input. It follows the rules of
  [rows that cannot be selected](doc:view-layer/tables#rows-that-cannot-be-selected-selectable). The
  `<row-commands>` and the template of a locked entry stay available, and a `<context-menu>` around the
  list opens on it and acts on this entry alone.
- `<commands>` are buttons above the entries, ordinary view commands rendered as command buttons:
  they follow their rules - hidden, or disabled with the reason as tooltip.
- `<row-commands>` are offered on a single entry, in a menu opened by the trigger of the entry. The
  entry reaches the commands through the local channel `row-channel` (default `row`), which a command
  names in its `inputs`; its `<executability>` rules decide on the entry the menu was opened on.
  `row-actions` says when the trigger shows: `hover` (default, on pointing at the entry and on
  keyboard focus in it, always on a touch device), `always` or `none`. The menu is the frame's, so
  a list outside an `<app-shell>` shows no trigger.
- **Files from the desktop** are dropped on the list as a whole, or on an entry: `<drops>` holds
  `<file-drop>` elements with the `target` `list` or `row`, and an `<upload-command drop="true">` among
  the `<commands>` makes the list its surface. See [dropping files](doc:view-layer/file-drop).

## Context menu

A `<context-menu>` around the list offers its commands (`placement="CONTEXT_MENU"`) on a right click on
an entry. Its `target-channel` and `clicked-channel` name the channels telling the commands the entry
clicked, by the rule of [every context menu](doc:view-layer/commands#context-menus-context-menu); the
selection of the list stays as it is.

## Styling

The list draws the classes of the design system component `tl-list` (`list.contract.md` of
`tl-design-system`), which also describes its state contract `DataListState` (`state.proto` of
`com.top_logic.layout.react`). It sets no surface and no width of its own: its place gives them. A
library replacing the whole list registers a component for `TLDataList`; the avatar, the badge and
the triggers are parts and follow a replacement of these parts.
