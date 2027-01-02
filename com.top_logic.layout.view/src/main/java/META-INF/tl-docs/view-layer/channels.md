---
description: Read before declaring or connecting channels in a .view.xml - <channels> with <channel> (optionally declaring the class of its values with type for the access check of commands on an empty channel, optionally initialized from other channels with inputs, init, observed-types, and remembered per user with personalize, personalization-key), <derived-channel> (inputs, expr, reverse, observed-types), inputs naming channels declared later and channels reading each other in a cycle that comes to rest (a channel emptied when a channel depending on it changes), how channel scripts see their inputs as named variables (`as`, no lambda header), the overview of which variables every script of the view layer sees and which attribute renames them (row, node, element, column, value, entry, step, objects, target, result, job, …) and <source-channel> (a ChannelSource pushing values from a bus listener, queue or timer, and a source that keeps recording while its view is hidden, bound to the window's sub-session), <display-class-channel> (whether the window is compact or regular, for a script), how elements read and write channels, how a <view-ref> or <open-dialog> shares channels with the view it embeds through <bind channel to> (a bound channel must be declared by the referenced view, otherwise the placeholder of a view that cannot be loaded is shown), how <open-window> writes values computed in the opener into channels of the window's view (<channel-values>, <channel-value channel value>), also into an open singleton window, how the application shell declares window channels with <app-shell><window-channels> that every view of the browser window references as window:name (inputs, <write-channel>, <bind to>), and how a page, also a tile-stack frame that no <bind> reaches, writes the object it shows into a channel while it is on screen with <feed-channel channel inputs> (WindowChannels.channel(name) from Java), and <dynamic-view> embedding a view configuration stored in a model attribute of the datatype tl.view:ViewDefinition, edited with <open-view-designer> and written by a script with viewParse.
order: 15
---

# Channels

A channel is a named value of one view instance. Elements read the object they display from a channel and write what the user selects or enters into one, so channels are the wiring between the elements of a view: a table writes its selection, a form displays the object on that channel, a command takes it as its input. A channel holds one value; a listener of the channel is told about every new value that differs from the old one (`Objects.equals`).

## Declaring channels: `<channels>`

The channels of a view are declared in the `<channels>` section of its `<view>` element (`ViewElement.Config.getChannels()`). Every name is unique within the view. Four kinds exist:

- **`<channel name="…"/>`** (`ValueChannelConfig`) is a writable value. It starts empty and holds whatever an element or an action writes into it last. With an `init` function it is filled from other channels instead, see [below](#a-writable-channel-initialized-from-other-channels-init).
- **`<derived-channel name="…" inputs="…" expr="…"/>`** (`DerivedChannelConfig`) computes its value from other channels with a TL-Script expression. The values of the `inputs` channels are variables of `expr`, named after their channels: with `inputs="a, b"` the expression reads `$a` and `$b`, without declaring them (see [named inputs](#named-inputs-variables-instead-of-parameters)). The value is computed when the view is built and computed again whenever one of the inputs takes a new value; listeners are told only when the result differs from the previous one. A derived channel is read-only: an element writing it fails (`UnsupportedOperationException`) unless the channel has a `reverse` function (below).
- **`<source-channel name="…"><source class="…"/></source-channel>`** (`SourceChannelConfig`) is a writable value that additionally receives what a server-side source publishes, see [below](#channels-fed-by-a-server-side-source-source-channel).
- **`<display-class-channel name="…"/>`** (`DisplayClassChannelConfig`) holds the display class of the browser window, `"compact"` or `"regular"`, and is read-only, see [below](#the-display-class-of-the-window-display-class-channel).

```xml
<channels>
	<channel name="element"/>
	<derived-channel name="photo"
		expr="$element.get(`test.flowchart:FlowNode#image`)"
		inputs="element"
	/>
</channels>
```

A view first creates all its channels and then connects them to their inputs, in declaration order (`ChannelFactory.createChannel` and `bindChannel`). An input is a channel of the same view - declared before or after the channel reading it - or a channel supplied by the view embedding this one (see [`<view-ref>`](#embedding-a-view-view-ref-and-bind) below). A reference to a channel the view does not know fails with "Unknown channel" and lists the channels that are known. A channel bound before its inputs computes its value from their empty values first, and computes again when they are bound, since a channel announces the value it is bound with like any other new value.

### Channels reading each other

Two channels may name each other as inputs, also over further channels. Such a cycle comes to rest because a channel tells its listeners only about a value that differs from the one it held: the computation goes round until a channel computes the value it already has. A typical use is a channel that is emptied when another channel changes, which in turn depends on it - a set of objects placed beside the displayed module, dropped when the module changes, while the module is kept as long as the selection is one of those objects:

```xml
<channels>
	<channel name="selectedPart"/>
	<channel name="externalTypes"
		init="null"
		inputs="selectedModule"
	/>
	<derived-channel name="selectedModule"
		expr="..."
		inputs="selectedPart, externalTypes"
	/>
</channels>
```

A new `selectedModule` empties `externalTypes`; `selectedModule` is computed again from the empty value, comes to the same module, and the cycle is at rest. Selecting one of the external types leaves `selectedModule` unchanged, so `externalTypes` keeps its value. A cycle that never comes to rest - `x` computed as `$y + 'x'` and `y` as `$x + 'y'` - fails after a fixed number of rounds (`ChannelInputBinding.MAX_NESTING`) with an `IllegalStateException` naming the channels of the cycle (`'x' -> 'y' -> 'x'`).

`inputs` takes two notations, here as everywhere in the view layer (`Inputs`): the comma-separated attribute `inputs="selectedCustomer, editMode"` and nested elements `<inputs><input channel="selectedCustomer"/><input channel="editMode"/></inputs>`.

### Named inputs: variables instead of parameters

A script of a channel sees the value of each input as a variable named after the channel. An input whose channel name does not suit the script - a name that is no TL-Script identifier, or one that says less than the script needs - is renamed with `as`, in either notation: `inputs="selection as ticket, editMode"` or `<input channel="selection" as="ticket"/>`; the script then reads `$ticket` and `$editMode`.

```xml
<derived-channel name="title"
	inputs="selection as ticket"
	expr="$ticket.get(`demo.tickets:Ticket#name`)"
/>
```

The script declares no parameters. It is evaluated without positional arguments, so a lambda header (`t -> $t.get(…)`) would make its result a function instead of a value; a script whose top-level expression is a lambda is therefore rejected with a configuration error when the view is loaded, naming the variables the script can use. The same holds for every script of the view layer that sees named values - the scripts of an action chain, the `init` of a channel, the `reverse` of a derived channel, the scripts of an element over its inputs (a table's `<rows>`, an `<object-list>`'s `items`, an `<alert>`'s texts, the `test` of a `<case>`, …) - also for a script that sees no variables at all. The script editor offers the variables for completion after `$`.

A value an element supplies to its script itself - the row of a table, the node of a `<tree>`, the element of an `<object-list>` or a `<data-grid>`, the entry of a `<calendar>` - is a variable behind the inputs, under a default name the supplying element changes with a `…-as` attribute (`row-as`, `node-as`, `element-as`, `column-as`, `entry-as`; `InputEnvironment`, `Supplies`). An input named like such a value is a configuration error and is renamed with `as`.

### A script property is a function

Each of these properties holds a function over the values of the inputs: `InputFunction` for a value computed from the inputs alone, `ItemFunction` for one computed for a value the element supplies, or an interface of the element's own. The script is one way to implement it. A value that is a qualified class name configures a Java implementation in its place, which reads the values it needs from the `InputValues` by name:

```xml
<derived-channel name="title" inputs="selection as ticket" expr="my.app.TicketTitle"/>
```

```java
public class TicketTitle implements InputFunction {
	@Override
	public Object compute(InputValues inputs) {
		return ((TLObject) inputs.get("ticket")).tValueByName("name");
	}
}
```

A static method does the same without a class of its own. It is referenced by its class and name (`expr="my.app.Tickets#title"`) and takes the `InputValues` as its first parameter, followed by the supplied value for an `ItemFunction` (`static Object value(InputValues inputs, Object row)`), see [a static method as implementation](doc:tl-script-properties#a-static-method-as-implementation):

```java
public class Tickets {
	public static Object title(InputValues inputs) {
		return ((TLObject) inputs.get("ticket")).tValueByName("name");
	}
}
```

An element declares such a property as `PolymorphicConfiguration<? extends InputFunction>`, instantiates it through the instantiation context of its constructor and calls it with the values of its channels, see [a new element](doc:view-layer/new-ui-element#1-the-element) and [script properties](doc:tl-script-properties#scripts-with-an-environment).

### Which names a script sees

Every script of the view layer sees the values of its inputs (the `inputs` or `input` of the element, the channel, the command or the action, named after the channel or by `as`) and, behind them, the values listed here. A rename attribute stands on the element supplying the value, not on the script. A name without a rename attribute is fixed.

| Script property | Variables beside the inputs | Renamed by |
|---|---|---|
| `<derived-channel>` `expr`, `<channel>` `init` | — | |
| `<derived-channel>` `reverse` | `value` (the written value) | — |
| `<table>` / `<tree-table>` / `<attribute-table>`: `row-class`, `row-editable` (not on `<attribute-table>`), column `<value>`, `<can-update>`, `<options>`, `<object>` | `row` | `row-as` on the table |
| column `<update>` | `row`, `value` (the entered value) | `row-as`, `value-as` on the column |
| column `<tooltip>` | `row`, `value` (the cell value; in a group header row only the group's `value`) | `row-as`, `value-as` on the column |
| column `cell-class` | `row`, `value` (the cell value) | `row-as`, `value-as` on the column |
| `label`, `icon`, `css-class`, `tooltip` of a `ResourceDisplayByExpression` (a column `<display>`, a `<tree>` `<nodeContent>`) | `value` (the displayed object) - and no inputs: a display gets no channels | `value-as` on the column |
| `<dynamic-columns>` `<column-name>`, `<column-label>`, `<column-type>`, `<column-visible>`, `width`, `align`; `<value>`, `<update>`, `<can-update>`, `<options>`, `<aggregate>`, `<tooltip>`, `cell-class` | `column`; with `row` / `value` / `members` as for the other columns | `column-as` on the dynamic columns |
| column `<aggregate>` / `<comparator>` | `members` / `left`, `right` | — |
| `<match>` of a scripted filter | `params`, `value`, `row` | `value-as`, `row-as` |
| `<tree>` / `<tree-table>` `children`, `parents`, `<tree>` `selectable` | `node` | `node-as` on the tree |
| `<object-list>` `link`, `remove`, `selectable`; `<data-grid>` `column`, `row`, `selectable` | `element` | `element-as` on the list / grid |
| `<data-grid>` `column-label`, `column-width` / `row-label` / `on-reorder` | `column` / `row` / `column`, `row`, `objects` | `column-as`, `row-as` on the grid |
| `<calendar>` event `start`, `end`, `all-day`, `title`, `tooltip`, `category`, `color`, `movable`, `resizable`; `<calendar>` `selectable` | `entry` | `entry-as` on the calendar |
| `<calendar>` `on-move` / `on-resize` / `on-create` | `entry`, `start`, `end` / `entry`, `end` / `start`, `end`, `allDay`, `title`; for an all-day event, `start` and `end` are days (midnight in the system time zone, what a `tl.core:Date` stores): always in `on-create`, in `on-move` and `on-resize` if the start or the end of the event was one | `entry-as` on the calendar |
| `<dynamic-steps>` `label`, `icon`, `auto-advance` | `step` | `step-as` on the dynamic steps |
| `<html>` `<resource>` | `key` (the key of the requested resource) | — |
| `<frame>` `<param>` `expr` / `reverse` | the parameter value, named like the parameter (`param` without a `name`) / `value` (the text of the URL) | `name` of the param |
| chart `<tooltips>` `expr` | `element` (the data point), and the `parameters` of the tooltip | `as` on the tooltip |
| `<flow-diagram>` `createChart` | one variable per entry of `handlers`, named by its key | — |
| display target `<bind expr>`, `label-expr` | `object` (the shown object) | — |
| scripts of an action chain (`<execute-script>`, `<if>`, `<switch>`, `<confirm>`, `<notify>`, `<download>`, `<show-view>` binds, …) and the `refuse-if` of a `<drop>` | the arguments of the chain: the command's inputs or the value its trigger supplies (`row`, `node`, `value`, `link`, `element`, `file`, `objects` and `paths` with `target` / `parent` / `before` and the values of the drop's `inputs`), and inside follow-up actions `result` | see [named arguments](doc:view-layer/commands#a-command-is-a-chain-of-actions-over-named-arguments); `as` on the `<with-result>` of the action with the result, or on the `<on-cancel>` of a `<start-job>` |
| `<case>` `match` / `test` of a `<switch>` action | `value` (the switch value) | `as` on the switch |
| `<start-job>` `function`; `ChunkedScriptJobBody` `init` / `elements`, `finish` / `<step>` | `job` beside the arguments / `job`, `state` / `job`, `state`, `chunk` | — |
| executability rules (`<visible-if>`, `<disabled-if>`) of a command | the arguments of the command, as the chain sees them | as for the chain |
| `row-executability`, `node-executability`, `card-executability` of a `<drag>`; `target-executability` of a `<drop>` | `row` / `node` / `element` / `target` | `row-as` / `node-as` / `element-as` / `target-as` |
| `edit-executability` of a `<form>` | the object of the form's `input`, named after its channel | — |

The details stand with the elements: [columns](doc:view-layer/tables#column-declarations), [drag and drop](doc:view-layer/tables#drag-and-drop-of-table-rows), [tree tables](doc:view-layer/tree-tables), [object lists and boards](doc:view-layer/layout#repeating-a-template-over-a-computed-list-object-list), [frames](doc:view-layer/navigation#drill-down-navigation-with-tile-stack), [wizards](doc:view-layer/navigation#multi-step-flows-with-wizard), [display targets](doc:view-layer/navigation#display-targets-are-declared-globally-per-type), [action chains](doc:view-layer/commands#scripts-use-the-arguments-as-variables).

### A writable channel initialized from other channels: `init`

A `<channel>` with an `init` function is a writable value that takes its value from other channels - an input field that shows the stored value of the selected object, lets the user enter a new one, and shows the stored value again for the next selection:

```xml
<channels>
	<channel name="project"/>
	<channel name="budget"
		init="$project.get(`tl.demo.projectManagement:ProjectScope#budget`)"
		inputs="project"
	/>
</channels>
```

`inputs` and `init` work like `inputs` and `expr` of a derived channel: the values of the inputs are variables of the function, named after their channels or by their `as` name. The channel (`InitializedViewChannel`) is filled with the result

- when the view is built,
- whenever an input takes a new value - also when the result is the same as before, so a value the user entered for the previous project is replaced,
- while the view is displayed, whenever an object an input holds (or an object of one of the `observed-types`) is changed and the change gives the function a different result. After the budget entered above is stored on the project, the channel shows the stored value; a change of the project that leaves the budget as it is keeps a value entered meanwhile. When the view is displayed again, the function is evaluated again and the channel is filled if the result changed while it was hidden.

Between two fills the channel is an ordinary writable value: an element or action writes it, veto listeners are asked, and listeners hear every new value. A fill asks no veto listener of the channel itself; unsaved changes bound to it block the write of the input instead, like for a derived channel.

Without `inputs`, `init` is evaluated once when the view is built and gives the channel its initial value (`init="10"`); `observed-types` evaluate it again on changes of objects of those types. `inputs` or `observed-types` without `init` are a configuration error. A `<channel>` without `init` behaves as described above: it starts empty.

### Following edits of the input objects: `observed-types`

A derived channel follows more than new input values. While the view declaring it is displayed, it also observes the objects its inputs hold (`ObservingChannel`), so an expression reading an attribute of the input object is recomputed when that attribute is stored, although the input channel keeps pointing to the same object. While the view is not displayed - a tab nobody looks at, a closed dialog - nothing is observed, and the value is recomputed when the view is displayed again.

The commit need not be made by the window itself: a commit of another thread - a background job, a scheduled task, another session - reaches every window whose observed objects or types it touches, within the `sync-interval` of `WindowModelEventService` (500 ms by default). Tables and forms follow such commits in the same way.

An expression that reads beyond the input objects - all instances of a type, an attribute of the input's container - names the types whose create, update and delete events recompute it in `observed-types` (comma-separated type names). A derived channel without inputs is otherwise computed once, when the view is built:

```xml
<derived-channel name="ticketCount"
	expr="{ tickets = all(`demo.tickets:Ticket`).size(); if($tickets == 0, null, $tickets); }"
	observed-types="demo.tickets:Ticket"
/>
```

### Remembering a value per user: `personalize`

A `<channel>` with `personalize="true"` remembers the value last written into it per user, in the user's personal configuration, and starts with that value when the view is built in a later session:

```xml
<channel name="structure"
	init="`app:Structure#line`"
	personalize="true"
/>
```

- **Key.** The value is stored under the view context's personalization key plus `.channel.` and the channel name (e.g. `view.channel.structure`), or under the `personalization-key` written on the channel. Channels sharing a key share the remembered value. `personalization-key` without `personalize` is a configuration error.
- **Precedence.** A remembered value replaces the value of `init` when the channel is created. Afterwards the channel behaves as described above: an input taking a new value fills it from `init` again, and that fill is remembered like any other write.
- **Forgetting.** Writing an empty value (`null`) removes the entry, so the next session starts with the value of `init` again (or empty, without `init`).
- **Stored values.** A value is stored in a form that names it stably across sessions (`JsonValueCodec`): texts, booleans and numbers as they are, model parts (types, attributes, classifiers) by their qualified name, other persistent objects by their object key, dates as ISO-8601 instant, and lists, sets and maps with text keys of such values.
- **No longer resolvable.** A remembered value that does not resolve when the channel is created - a deleted object, a removed classifier - is forgotten, and the channel starts with the value of `init`. Inside a list, set or map, only the elements that no longer resolve are dropped.
- **Not storable.** A value that cannot be named stably - a transient object, any other Java object, a collection holding one - is not remembered: writing it removes the entry, and a warning naming the channel and the value's class is logged once per channel.

### Declaring the class of the values: `type`

Every channel kind - `<channel>`, `<derived-channel>`, `<source-channel>`, `<display-class-channel>` - may declare the model class of its values (`ChannelConfig#getType()`):

```xml
<channel name="project" type="tl.demo.projectManagement:ProjectScope"/>
```

The declaration is used for the access check of a command working on the channel: while the channel is empty, a command whose action checks the access on its input itself (e.g. `<delete-object/>`) is hidden when the user may perform the operation on no object of this type, and disabled otherwise. With an object in the channel, the object decides (see [the checks actions bring](doc:view-layer/access-control#checks-the-actions-bring)). The values of the channel are not checked against the type. Without `type` nothing changes; a type that is no class is a configuration error. The configured `<executability>` rules of a command decide before the check of its action: a `<null-input-disabled/>` on such a command disables it on the empty channel before the type is asked, so leave it out - the action's check already disables the command without an object. A table does not derive the type of its `selection` channel from its `types`: the type is declared on the channel only.

### Writing through a derived channel: `reverse`

A derived channel with a `reverse` function is bidirectional. A value written to it is the variable `$value` of `reverse` - next to the inputs, which `reverse` sees like `expr` -, and the result is written to the *first* input channel; the forward `expr` then recomputes the derived value from the updated input. This is what an element that writes a different representation of a value needs - most of all a URL binding, which writes the text of an address segment into its channel when a link is opened. The tickets demo carries the selected ticket in the address bar by its identifier:

```xml
<channels>
	<channel name="ticket"/>
	<derived-channel name="ticketId"
		expr="objectId($ticket)"
		inputs="ticket"
		reverse="$value.objectResolve(`demo.tickets:Ticket`)"
	/>
</channels>
<param-bindings>
	<bind
		channel="ticketId"
		prefix="ticket"
		route-param="ticket"
	/>
</param-bindings>
```

Selecting a ticket writes `ticket`, `ticketId` follows, and the route parameter shows the identifier; opening a link writes the identifier into `ticketId`, and `reverse` resolves it into the ticket on `ticket`. The bindings of channels to the URL are described in [URL routing](doc:view-layer/navigation#url-routing-what-ends-up-in-the-address-bar).

A form with unsaved input that is bound to a derived channel also blocks the write of the inputs the value is computed from, see [unsaved changes](doc:view-layer/forms#unsaved-changes-are-asked-before-a-channel-write-transitively).

## Channels fed by a server-side source: `<source-channel>`

Some values change without a request of the window: a listener of a message bus receives a message, a queue fills up, a timer ticks. A `<source-channel>` (`SourceChannelConfig`) is a channel such a server-side source writes into. It is a writable value like a `<channel>` - elements and actions may still write it - and additionally holds the latest value its source published. A view that only has to follow commits to the model does not need a source: a `<derived-channel>` with `observed-types` (above) does that.

```xml
<channels>
	<source-channel name="status" update-interval="500">
		<source class="my.app.StatusSource"/>
	</source-channel>
</channels>
```

The source is a Java class implementing `ChannelSource`, configured in the `<source>` element; it is created once from the configuration and serves every view instance declaring the channel. Its single method `subscribe(ViewContext, ChannelSink)` returns a `Registration`:

- **On subscribe, the source publishes its current state** into the `ChannelSink` right away - the channel knows nothing of what happened before - and every later state after that.
- **`ChannelSink.publish(value)` may be called from any thread and never blocks.** The value is written to the channel later, in the sub-session of the request that subscribed and under the window's interaction, so the channel write, the controls updating from it and the updates reaching the browser are serialized against the requests of the session like a command is.
- **The channel holds state, not events.** `update-interval` is the shortest time in milliseconds between two deliveries (default 250, zero delivers every value): a value published while an earlier one is still held back replaces it, and the last value of a burst is always delivered. A source whose consumers must see every message accumulates them into the value itself.
- **The subscription follows the display.** The channel subscribes when the view declaring it is displayed and disposes the registration when the view is hidden - a tab nobody looks at, a closed dialog - or destroyed, exactly like the observation of a derived channel. The source therefore sees one subscription per displayed view instance per window, and one again each time a view is displayed anew. After the registration is disposed, publishing into its sink is harmless and ignored. A source that shares one external connection among its subscribers manages that sharing itself.
- A source whose `subscribe` fails is logged, and the channel stays an ordinary writable value.

### A source that keeps working while its view is hidden

The subscription is the time the view is displayed, not the lifetime of what runs behind it. A monitor that records the telegrams of a bus or the queries of the database must go on recording while its tab is hidden, so that the whole log is there when the tab is displayed again. Such a source binds the recording to the **sub-session of the window**, not to the subscription:

- `subscribe` runs on a request thread of the window, so `TLContextManager.getSubSession()` is the window's sub-session; each window has one of its own.
- The source keeps the recording per sub-session. The first subscription (or a command of the view) starts it; each later subscription in the same window - the tab displayed again, the view rebuilt in the window - finds it and publishes the log at once. Disposing a subscription only stops publishing into that sink.
- A `SubSessionListener` registered with `TLSubSessionContext.addUnboundListener(…)` ends the recording at the latest: it is notified when the window is torn down - closed, or abandoned by its client - and when the session ends. The view is being torn down at that time, so the listener only releases resources and publishes nothing. A recording stopped earlier removes its listener again.

Polling the `ReactWindowRegistry` for the window is not needed.

Java code that has a `ViewContext` and a channel at hand - an action starting background work, an element of its own - does not need a declared source: a `ChannelPublisher` created on a request thread delivers values into the channel from any thread with the same threading, throttling and conflation; `close()` ends it.

Demo: `com.top_logic.demo.react/src/main/webapp/WEB-INF/views/demo/live-channel-demo.view.xml` with the source `com.top_logic.demo.react.channel.DemoTickerSource`.

## The display class of the window: `<display-class-channel>`

A value may depend on whether the window is narrow or wide ([the display classes](doc:view-layer/mobile#the-display-classes)). A `<display-class-channel>` (`DisplayClassChannelConfig`) holds the class as a text, `"compact"` or `"regular"` - the names of the two contents of `<display-switch>` -, and a script compares it with one of these words. The help window marks the entry of its start page in a wide window only, where that page is shown beside the tree without being chosen:

```xml
<channels>
	<channel name="doc"/>
	<display-class-channel name="display"/>
	<derived-channel name="marked"
		expr="$doc == null &amp;&amp; $display == &quot;regular&quot; ? docsHelpRoot() : $doc"
		inputs="doc, display"
		reverse="$value"
	/>
</channels>
```

- **The value is right on the first display**, and changes when the window crosses the breakpoint. The channel follows the window while the view declaring it is displayed, like a derived channel, and catches up when the view is displayed again.
- **It is read-only:** an element writing it fails (`UnsupportedOperationException`).
- **It names the window its view is shown in.** Declare the channel in the view that needs it: a dialog and a view embedded with `<view-ref>` have the class of the window around them, and a view embedded in a panel that the user moved into a window of its own has the class of that window. A channel of the page around such a panel keeps naming the window of the page.
- **It rebuilds nothing.** The content reading a value computed from it stays the same control and keeps its state. For content arranged differently per class, use [`<display-switch>`](doc:view-layer/navigation#different-arrangements-per-display-class-display-switch).

## How elements use channels

Elements and commands name channels in their configuration; a channel reference is the plain channel name. The common properties:

- **`input="ch"`** - the object an element displays: `<form input="selectedNode">`, `<text input="element"/>`. The element follows the channel and shows the new value.
- **`selection="ch"`** - what the user selects in a `<table>`, a tree, a `<flow-diagram>`, a `<data-grid>` or an `<object-list>` is written to the channel, and a value written to the channel by another element is marked as selected (see [selecting rows and nodes](doc:view-layer/tables#selecting-rows-and-nodes)).
- **`inputs="a, b"`** - the channels whose values an element's TL-Script functions read: the `<rows>` of a `<table>`, the `items` of an `<object-list>`, a `<derived-channel>`. The values are read every time a function is applied. The scripts of a channel see them as variables named after the channels or renamed with `as` ([named inputs](#named-inputs-variables-instead-of-parameters)).
- **`inputs="a as x, b"`** on a command or an action of a chain - the channels whose values are *named arguments*, which the scripts of the chain use as variables (`$x`, `$b`) without declaring them; the first input of a command is its main argument, the value its rules deciding over a single value (`<null-input-disabled/>`, …) decide over, while its script rules see all arguments: `<generic-command inputs="model">`. See [named arguments](doc:view-layer/commands#a-command-is-a-chain-of-actions-over-named-arguments).
- **`value="ch"`** - a channel bound to an input control in both directions, as with `<value-input value="search"/>`.

An element of your own takes the same properties, see [reusable view elements](doc:view-layer/reusable-elements#the-configuration).

Several elements sharing one channel is all a master-detail needs. A table and a form share the selected flow node:

```xml
<table
	selection="selectedNode"
	types="test.flowchart:FlowNode"
>
	<columns>
		<column attribute="name"/>
	</columns>
	<rows>all(`test.flowchart:FlowNode`)</rows>
</table>
<form
	input="selectedNode"
	with-inset="true"
>
	<field attribute="name"/>
</form>
```

## Deleted objects on a channel

A channel a view declares observes the objects it holds while the view is on screen. The channels a dialog, a tile frame, a template instance, a wizard step or an object list creates for their content observe while that content is displayed, exactly like declared ones; Java code creating channels for a control subtree hands them to `ObservingChannels.observeWhileDisplayed` with the root control of that subtree. When one of them is deleted - in another view, by another user - the channel drops it with an ordinary change: a single object becomes `null`, a collection becomes the collection of the remaining members (a set stays a set, even with one or no member left). Every reader hears that change at once - a detail panel empties, a `<derived-channel>` recomputes, a command is disabled. A channel whose view is off screen (a tab nobody looks at, a closed dialog) observes nothing; it validates its value when the view is displayed again and announces a deletion that happened meanwhile then. The drop does not ask the veto listeners: nothing can be saved on an object that is gone.

Which value comes next is up to the selector writing the channel, since only it knows a sensible next selection. A selector takes the drop as the announcement of the deletion, not as a request to clear its selection, and answers it with its next selection when its own update removes the deleted element: a `<tree>` and a `<tree-table>` select the node or row the deleted object hung in, a `<table>` writes what is left of its selection (see [selecting rows and nodes](doc:view-layer/tables#selecting-rows-and-nodes)).

Where a deleted object still reaches a reader - a channel that is not observed, a value supplied to a command directly - it counts as a missing value: in TL-Script `instanceOf` answers `false` and an attribute access answers the empty value, so a `<derived-channel>` or a `<visible-if>` evaluates to its "nothing" branch. A command counts a deleted input object as no input: `<null-input-disabled/>` disables it, and the model access rule an action brings asks nothing of the object.

## Embedding a view: `<view-ref>` and `<bind>`

`<view-ref view="…"/>` (`ReferenceElement`) displays another `.view.xml` in place; the path is relative to `/WEB-INF/views/`. Every `<view-ref>` creates an instance of the referenced view with a channel scope of its own: the channels it declares belong to this instance, and none of the channels of the enclosing view are visible in it. The same view referenced twice - the card of a repeater, once per element - gets separate channels per instance.

The two views connect only through `<bind channel="…" to="…"/>` (`ChannelBindingConfig`) inside the `<view-ref>`:

- `channel` is the name of a channel the **referenced** view declares,
- `to` is a channel of the **enclosing** view.

A bound channel is not a copy: the channel object of the enclosing view is registered in the referenced view under the name `channel`, and the referenced view's own declaration of that name is skipped. Both views read and write the same channel. A declared channel that is not bound is created by the referenced view as usual and stays private to the instance.

**A bound channel is declared by the referenced view.** The `<channels>` of a view are the channels it can be connected through. A `<bind>` naming a channel the referenced view does not declare is an error: the `<view-ref>` shows the placeholder of a view that cannot be loaded, naming the channel and the view file, and the error is logged. The same holds for the `<bind>` of a `<dynamic-view>` and of an `<open-dialog>`, for an `<open-dialog>` naming its input channel with `bind-input-to`, and for the `self-channel` of the model annotations `<attribute-view>` and `<form-view>` (see [the object in a channel of the view](doc:view-layer/forms#the-object-in-a-channel-of-the-view-self-channel)). The channel `model`, into which an `<open-dialog>` without `bind-input-to` writes its input, need not be declared: a dialog may ignore its input.

```xml
<view-ref view="tickets/comment.view.xml">
	<bind
		channel="comment"
		to="comment"
	/>
	<bind
		channel="draft"
		to="newComment"
	/>
</view-ref>
```

`tickets/comment.view.xml` declares `comment` and `draft` and computes its derived channels from them; the enclosing view supplies its own `comment` and `newComment` channels for them:

```xml
<channels>
	<channel name="comment"/>
	<channel name="draft"/>
	<derived-channel name="author"
		expr="$comment.get(`demo.tickets:Comment#author`)"
		inputs="comment"
	/>
</channels>
```

The referenced view is loaded when the `<view-ref>` builds its control, not when the enclosing view is parsed. A view can therefore reference itself - each instance gets a scope of its own - as long as the self-reference sits in content that is built on demand (a dialog, a tab, an item of a list); an unconditional self-reference recurses while the control is built. A referenced view that cannot be loaded renders an error placeholder in its place, so the enclosing application stays usable.

### A view stored on a model object: `<dynamic-view>`

A view can also be data: the datatype `tl.view:ViewDefinition` (module `tl.view`, in `tl-layout-view`) stores a view configuration (`ViewElement.Config`) in an attribute; a stored value reads like a `.view.xml` file with the root element `<view>`. `<dynamic-view>` (`DynamicViewElement`) embeds such a view: its `view` expression computes the configuration from the `inputs`, and `<bind>` children connect it like in a `<view-ref>`.

```xml
<dynamic-view
	inputs="task"
	view="$task.get(`my.app:Task#view`)"
>
	<bind
		channel="item"
		to="task"
	/>
</dynamic-view>
```

The expression is evaluated again on a new input value and on a change of an input object (an expression reaching beyond the input objects names the types it reads in `observed-types`). The embedded view is replaced only by a configuration that differs by value - an attribute parses its stored view on every read, so an edit of another attribute of the object keeps the embedded view and its state; the replaced one is disposed at once, so that the channel notification in progress does not reach it anymore. While another page is in front, no view is built; the one needed is built when the page is displayed again (see [`<visible-if>`](doc:view-layer/layout#content-shown-under-one-condition-visible-if)). While the expression yields `null`, the element is hidden. A configuration that cannot be instantiated renders the error placeholder of `<view-ref>`.

A script stores a view in such an attribute with the TL-Script function `viewParse(xml)`
(`ViewFunctions`), which reads the XML text of a view - written like a `.view.xml` file with the root
element `<view>` - into the configuration: ``$task.set(`my.app:Task#view`, viewParse('<view>…</view>'))``.
A text that is no valid view fails with an error naming the problem.

A stored view is edited in the View Designer: the action `<open-view-designer attribute="…"/>` opens the designer on the view in that attribute of the object it processes, and the designer's *Apply* stores the edited view there, which the `<dynamic-view>` then shows (see [the View Designer](doc:view-layer/diagnostics#the-view-designer-side-window)):

```xml
<button>
	<action class="com.top_logic.layout.view.command.GenericViewCommand"
		inputs="task"
	>
		<open-view-designer attribute="my.app:Task#view"/>
	</action>
</button>
```

A dialog is connected the same way: `<open-dialog dialog-view="…">` creates the dialog view with a scope of its own, writes the value it processes - the default argument of the chain, or the argument its `value` names (see [commands](doc:view-layer/commands#actions-processing-one-value-value)) - into the dialog channel named by `bind-input-to` (`model` by default), and takes `<bind channel="…" to="…"/>` elements with the same meaning as in `<view-ref>`. A dialog view not declaring a bound channel, or the channel `bind-input-to` names, is not opened; the command fails like one opening a dialog view that cannot be loaded:

```xml
<open-dialog
	bind-input-to="model"
	dialog-view="demo/create-constraint-test.view.xml"
>
	<bind
		channel="selection"
		to="selectedObject"
	/>
</open-dialog>
```

A window of its own shares no channel with the window opening it - its view lives in another browser window. The action `<open-window view="…">` (`OpenViewWindowAction`, see [opening a window of a view](doc:view-layer/commands#opening-a-window-of-a-view-open-window)) instead writes values into channels of the window's view: each `<channel-value channel="…" value="…"/>` of its `<channel-values>` is a script computed in the window executing the chain, over the arguments of the chain. Executed again while its `singleton-key` window is open, the action writes the values it computes then into the open window, as a navigation of that window the user can go back from. A channel the window's view binds to a route parameter is taken up from the window's address once the window is reloaded, so a reload keeps what the window showed. The help button of the application shell is the worked example, see [the application help](doc:view-layer/app-shell#the-application-help-help-and-the-help-window).

### Window channels

A `<bind>` connects a view with the view directly around it. A channel of the application shell that every page should write - for example what the page on screen shows, for a chat dock in the shell's footer - would need a `<bind>` on every level of embedding, and some views cannot get one at all: a frame of a `<tile-stack>` gets a context of its own with copies of its push parameters only, and a view that a control builds itself has only the channels its element was configured with.

For this, the application shell declares **window channels**, and every view of the browser window references them with the prefix `window:`:

- `<app-shell><window-channels>` (`AppShellElement.Config#getWindowChannels`) declares them, with the same `<channel>`, `<derived-channel>`, `<source-channel>` and `<display-class-channel>` entries as the `<channels>` of a view - name, `type`, `init`, `inputs`. The view containing the shell creates them together with its own `<channels>` and registers them in the window before it binds any channel: the inputs of a derived window channel name channels of that view or, with the prefix, other window channels, and the channels of that view - a `<derived-channel inputs="window:pageSelection">` beside the shell, say - read window channels like everything inside the shell. They are withdrawn when that view goes away. Only the shell declares window channels; a window without an `<app-shell>` has none.
- `window:<name>` (`ChannelRef.WINDOW_PREFIX`) references a window channel wherever a channel is named: an input, the channel of an element, `<write-channel name="window:…">`, the `to` of a `<bind>`, a `<feed-channel>`. The shell itself references its window channels with the prefix too; only its declaration has none. An unknown window name, and `window:` in a window without shell, fail with "Unknown channel" like an undeclared name of the view.
- Each browser window has its own window channels: they belong to the window's sub-session (`WindowChannels`), and work derived from that sub-session (an agent run for the window, for example) reaches the same ones. Java code gets a window channel with `WindowChannels.channel(name)`.

The prefix is explicit on purpose. Local names and window names are separate namespaces, so a view may declare a `pageSelection` of its own beside `window:pageSelection`, and the two never mix: a local channel does not silently shadow a window channel of the same name, and an undeclared local name does not silently fall through to a window channel. A reader of the view sees at every reference which of the two is meant.

A page hands a value to a window channel with `<feed-channel channel="…" inputs="…"/>` (`FeedChannelElement`). It draws nothing. `channel` is any channel the view resolves, a window channel with the prefix or a channel of the view itself; `inputs` are channels of this view, the most specific first. While the view is on screen, the element writes the first input that holds one object into the channel; a collection of exactly one object (the selection of a table with one selected row) counts as that object, an empty input or one with several objects is skipped. When the view leaves the screen - the user opens another navigation item, a tile-stack frame covers it - or is disposed, the element removes its value.

```xml
<!-- app.view.xml, the shell -->
<app-shell>
	<window-channels>
		<channel name="pageSelection"/>
	</window-channels>
	...
	<footer>
		<chat-dock ...>
			<view-ref view="tl-chat/albert.view.xml">
				<bind channel="contextObject" to="window:pageSelection"/>
			</view-ref>
		</chat-dock>
	</footer>
</app-shell>

<!-- a page, also a tile-stack frame -->
<feed-channel
	channel="window:pageSelection"
	inputs="selectedSection, document"
/>
```

A fed channel always holds the value of a view that is on screen (`ChannelFeeds`, the writers belong to the channel): with several feeding views on screen, the most recent value wins, and when one of them leaves the screen, the channel gets the value of the other one again, or `null` when no feeding view is left. A view that fed no value changes nothing when it leaves, so it cannot clear the value of another one.

The flow is one-way: the views write, nothing is written back into them. Keep such a channel for `<feed-channel>`: a table that shared it as its selection through a `<bind>` would get the objects of other pages as its selection. This is also why only one object is written, never a collection - the elements reading the channel can take it as their input.
