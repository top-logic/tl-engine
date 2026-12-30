---
description: Read before designing the configuration of a view element that several views or applications are to use, or when turning an element built for one screen into a general one - choosing the base element by presentation (table, data-list, tiles, side-rail, ...), the common property names (rows, items, inputs, observed-types, selection) and their types (InputFunction, ItemFunction, ChannelRef, TLModelPartRef, ResKey), connecting elements by nesting, channel or scope (ViewContext.withScope, TLChild), data-bound controls with RowSourceObserver and SelectionChannelBinding, and styles that work in every theme and place.
order: 101
---

# Reusable view elements

An element serves many screens when only its behavior is fixed, and the data it shows, the way an
entry is displayed, its connection to other elements and its look come from outside: from the
configuration, from channels and from the theme. This article is about these decisions. The files an
element consists of and how they are registered and built are described in
[A new `UIElement`](doc:view-layer/new-ui-element).

## Choosing the element to start from

Decide by what the user sees and does, not by the data. The same objects can be rows of a table or
entries of a list, and an element of the wrong kind cannot be configured into the right one: a table
in a narrow navigation column still has column headers, filters and a column selection.

| The user sees | Element |
|---|---|
| objects in columns to compare, sort and filter | [`<table>`](doc:view-layer/tables) |
| a hierarchy | `<tree>`, with columns a [`<tree-table>`](doc:view-layer/tree-tables) |
| a list to choose from, with a few lines per entry, groups and a search | [`<data-list>`](doc:view-layer/lists) |
| the same freely composed content once per object | [`<object-list>`](doc:view-layer/layout#repeating-a-template-over-a-computed-list-object-list) |
| cards in columns and rows | [`<data-grid>`](doc:view-layer/layout#cards-in-columns-and-rows-data-grid) |
| tiles the user arranges | [`<dashboard>`](doc:view-layer/dashboard) with `<tile>` and `<tiles>` |
| a narrow column beside the content that folds away | [`<side-rail>`](doc:view-layer/side-rail) |

Where one of them has the right presentation and lacks an option, add the option there. A new element
is justified by a presentation none of them has.

## The configuration

### Names of the nearest neighbor

Give a property the name the most similar element uses for it, so that a view author who knows the
one knows the other:

| Property | Meaning |
|---|---|
| `rows` / `items` | the function computing the objects |
| `inputs` | the channels whose values the functions read |
| `observed-types` | the types whose changes compute the objects again |
| `selection` | the channel holding the selected object |
| `element-as`, `row-as` | the variable name of the single object in a function |

Declare only properties the element reads. A property taken along from the neighbor without an effect
is offered in the view editor and looks like a defect to everybody who sets it.

### Decisions belong to the view

Which objects are shown, whose, and in which order is a decision of the application, so it is
written in the view, not in Java code and not in a script function made for this one view:

```xml
<data-list
	observed-types="Contacts:PersonContact"
	selection="contact"
>
	<rows><![CDATA[all(`Contacts:PersonContact`)
	.sort(comparator(p -> $p.get(`Contacts:PersonContact#name`)))]]></rows>
	<lines>
		<line attribute="name"/>
	</lines>
</data-list>
```

### Types of the properties

The type of a property decides which editor the view editor offers and what is checked when the view
is loaded, so avoid a plain `String` where a more specific type exists:

| Value | Declaration |
|---|---|
| computed from the inputs | `PolymorphicConfiguration<? extends InputFunction>` |
| computed for a single object | `PolymorphicConfiguration<? extends ItemFunction>` with `@Supplies` |
| a channel | `ChannelRef` with `@Format(ChannelRefFormat.class)` |
| the channels read by the functions | the configuration extends `Inputs` |
| model types | `List<TLModelPartRef>` with `@Format(TLModelPartRef.CommaSeparatedTLModelPartRefs.class)` |
| a text for the user | `ResKey` |
| one of a few alternatives | an enum implementing `ExternallyNamed` |

`InputFunction` and `ItemFunction` accept a TL-Script as well as a Java implementation and see the
inputs as named variables, see [named inputs](doc:view-layer/channels#named-inputs-variables-instead-of-parameters).

For a displayed value, offer the name of an attribute as the short form and a function for everything
computed, as the `<line attribute="…">` and `<line value="…">` of a `<data-list>` do.

```java
public interface Config extends UIElement.Config, Inputs {

	/** Configuration name for {@link #getRows()}. */
	String ROWS = "rows";

	/** Configuration name for {@link #getObservedTypes()}. */
	String OBSERVED_TYPES = "observed-types";

	/** Configuration name for {@link #getSelection()}. */
	String SELECTION = "selection";

	/** Computes the objects to choose from. */
	@Name(ROWS)
	@Mandatory
	PolymorphicConfiguration<? extends InputFunction> getRows();

	/** Types whose changes compute the {@link #getRows() objects} again. */
	@Name(OBSERVED_TYPES)
	@Format(TLModelPartRef.CommaSeparatedTLModelPartRefs.class)
	List<TLModelPartRef> getObservedTypes();

	/** The channel holding the chosen object. */
	@Name(SELECTION)
	@Mandatory
	@Format(ChannelRefFormat.class)
	ChannelRef getSelection();

	@Override
	@ClassDefault(PickListElement.class)
	Class<? extends UIElement> getImplementationClass();
}
```

## Connecting elements

| Relation | Means |
|---|---|
| One element is the frame of the others (a tab bar and its tabs, a rail and its sections) | nesting |
| Independent elements share a value the user works with (the selected object) | a channel |
| Independent elements belong to the same thing, and the view only has to say to which | a scope |

A part that has no meaning outside its element, e.g. the button folding a list, stays a part of the
element. As an element of its own it could be placed anywhere, but it would also stand in a box of its
own.

### Nesting

An element takes arbitrary elements as content, creates their controls with the context of their
place and puts them into its state:

```java
ViewContext sectionContext = context.childContext(id).withChildSlotPath(id);
putState("content", ContentControls.toControl(_content, sectionContext));
```

The base class `ReactControl` attaches, detaches and disposes the controls in its state. The element
returns the content in `getChildGroups()`, so that it is found when the view is examined without a
session. The client component displays a child with `TLChild`:

```tsx
import { React, TLChild, useTLState } from 'tl-react-bridge';

<div className="my-rail__content" hidden={!state.open}>
	<TLChild control={state.content} />
</div>
```

Content that is only out of sight for a moment stays mounted and gets `hidden`, as in this example.
Unmounting it loses what only the browser knows: the scroll position, a typed search, expanded
entries.

A content that fills the height must also do so inside the element, see
[the fill contract](doc:view-layer/basics#filling-the-available-height-the-fill-contract).

### Channels

The element names the channel in its configuration and neither knows who else uses it nor declares it
itself, see [how elements use channels](doc:view-layer/channels#how-elements-use-channels). A value
only the browser knows reaches a channel through a command to the server; where the server can compute
the value, let it.

### Scope

A scope is an object every element below a certain place finds in its context. The area a
maximizable `<panel>` covers when it is maximized is one: the element that provides the area puts its
root into the context of its content, and every panel inside finds it there (`MaximizeArea`):

```java
ReactMaximizeRootControl root = new ReactMaximizeRootControl(context);
ReactControl child = content.apply(context.withScope(ReactMaximizeRootControl.class, root));
```

An element inside reads it with `context.getScope(ReactMaximizeRootControl.class)`, which returns
`null` outside of any scope. An inner scope of the same class hides the outer one.

A scope is for what the context really provides to everything inside - a surface, a root, a command
scope. It is not a way to name which data a group of elements works on: that is a channel the
elements share (`input="…"`), which a command can write and a page can bind.

- An element that only declares a scope lays nothing out: it has exactly one child and returns its
  control. An element of the page between the two would take the options of a layout element
  upon itself and interrupt the fill contract.
- An element with a setting of its own uses this setting first, then the scope, then a default.
- An element that finds the wrong scope or none shows nothing, and nobody sees why. Log a warning where
  the combination is recognizably wrong, and nothing for a correct page.

## A control following the model

A control showing computed objects recomputes them when an input or an object of the observed types
changes, and keeps the selection in step with the channel. Both exist: `RowSourceObserver` and
`SelectionChannelBinding`.

```java
public class PickListControl extends ReactControl {

	/** Command choosing a row. */
	public static final String CMD_SELECT = "select";

	/** Argument of {@link #CMD_SELECT}: the {@link #ROW_ID} of the row. */
	public static final String ARG_ID = "id";

	private static final String ROWS = "rows";

	private static final String ROW_ID = "id";

	private static final String ROW_LABEL = "label";

	private static final String SELECTED_ID = "selectedId";

	private final Selection _selection;

	private Map<String, TLObject> _rowsById = Map.of();

	private Object _selected;

	PickListControl(ViewContext context, List<InputRef> inputs, InputFunction rows,
			Set<TLStructuredType> observedTypes, ViewChannel selection) {
		super(context, null, "MyPickList");

		List<ViewChannel> channels = ChannelInputs.resolve(context, inputs);
		List<String> names = InputRef.names(inputs);
		Function<Object[], Collection<?>> compute = values -> SearchExpression.asCollection(
			InputScript.valueOrNone(rows, InputValues.of(names, values)));

		List<Object> initial = new ArrayList<>(compute.apply(ChannelInputs.arguments(channels)));
		showRows(initial);
		_selection = new Selection(selection);
		addCleanupAction(_selection::dispose);

		new RowSourceObserver<Object>(initial, compute, observedTypes, channels, newRows -> {
			showRows(newRows);
			_selection.refreshed();
		}).observeWhileAttached(this);
	}

	private void showRows(List<?> rows) {
		Map<String, TLObject> rowsById = new LinkedHashMap<>();
		List<Map<String, Object>> state = new ArrayList<>();
		for (Object row : rows) {
			TLObject object = (TLObject) row;
			String id = id(object);
			rowsById.put(id, object);
			state.add(Map.of(ROW_ID, id, ROW_LABEL, ValueLabel.labelOrNone(object)));
		}
		_rowsById = rowsById;
		if (!rowsById.containsValue(_selected)) {
			_selected = null;
		}
		putState(ROWS, state);
	}

	private static String id(TLObject object) {
		return object.tHandle().getObjectName().toExternalForm();
	}

	@ReactCommandHandler(CMD_SELECT)
	void handleSelect(Map<String, Object> arguments) {
		TLObject row = _rowsById.get(arguments.get(ARG_ID));
		if (row != null) {
			_selection.show(Set.of(row));
		}
	}

	private final class Selection extends SelectionChannelBinding {

		Selection(ViewChannel channel) {
			super(channel);
			attach();
		}

		/** Displays the given selection and reports it to the channel. */
		void show(Set<?> keys) {
			Object selected = keys.isEmpty() ? null : keys.iterator().next();
			// First, since the channel may refuse the change.
			selectionChanged(selected == null ? Set.of() : Set.of(selected));

			_selected = selected;
			putState(SELECTED_ID, selected == null ? null : id((TLObject) selected));
		}

		@Override
		protected Set<Object> getSelectedKeys() {
			return _selected == null ? Set.of() : Set.of(_selected);
		}

		@Override
		protected void displaySelection(Set<?> keys) {
			Set<Object> displayed = new LinkedHashSet<>(keys);
			displayed.retainAll(_rowsById.values());
			show(displayed);
		}

		@Override
		protected boolean canDisplaySeveral() {
			return false;
		}

		@Override
		protected void detach() {
			// The control holds no listener of its own.
		}
	}
}
```

- **`RowSourceObserver`** computes the objects again when a channel changes, when an object of an
  observed type is created, changed or deleted, and when the control is displayed again after a change
  it did not see. It passes the new objects to the function given as last argument. The control only
  works while it is displayed (`observeWhileAttached`).
- **An input the display reads beside the objects** - a label computed from the object and a channel, a
  condition which objects can be selected - needs one more declaration. The control is built before it
  is displayed, and a channel written in between delivers nothing where the objects stay equal. Take
  `DisplayedInputs.of(channels)` before computing anything, and pass it to
  `RowSourceObserver.withDisplayedInputs(…)`; `ObservableTreeModel` has the same method for a tree.
  The control above shows nothing but the objects and does without it. An object **edited** in between
  needs no declaration: the observers deliver the objects again if anything was stored since the control
  was built, e.g. as part of a page that was not displayed yet.
- **`InputScript.valueOrNone`** shows no objects where the function reads a value the user must not
  read, instead of failing the display of the whole view.
- **Row ids are stable.** The id a row is addressed by comes from the object
  (`tHandle().getObjectName()`), not from its position: the list can change between the moment the user
  sees it and the moment the command arrives. A transient object (`tTransient()`) has no such id and
  needs one of the element's own.
- **An id from the client is looked up in the objects last displayed**, never resolved in the
  database. Otherwise a forged command reaches objects the element does not show.
- **The selection goes both ways.** Displaying the value of the channel makes a selector report a
  selection, which must not be written back: a list that shows only one of three selected objects
  would reduce the value for all others. `SelectionChannelBinding` recognizes this echo, and
  `refreshed()` takes a vanished object out of the channel. For a selector of the engine there are
  ready-made bindings: `TableSelectionBinding`, `TreeSelectionBinding` and `ItemSelectionBinding`.
- **Any other channel bound in both directions** needs the same protection: a flag set while the value
  of the channel is applied, during which the control does not write. Register the listener with
  `addCleanupAction(channel.addListener(listener)::dispose)`, so that it ends with the control.

## The look

### Colors, sizes and fonts come from the theme

The stylesheet reads the tokens of the design system (`--tl-…`) and of the theme. It declares none and
gives no fallback, so a misspelled name is found by the audit test, see
[theme tokens](doc:view-layer/theme-tokens). A token declared at the root of another component does not
exist for an element standing beside this component.

Buttons, text fields, badges and other atoms are drawn with the [parts](doc:view-layer/parts), so that
a theme and a component library reach them inside the element, too.

### Independent of the surroundings

- **Nothing may rely on a rule of the surrounding component.** A native `<button>` that is no part,
  such as a clickable list entry, is grey, bordered and in the font of the browser unless the
  stylesheet of the element itself resets it:

  ```css
  :where(.my-pick-list__entry) {
  	border: 0;
  	background: none;
  	color: inherit;
  	font: inherit;
  	text-align: start;
  }
  ```

  `:where()` gives the reset no specificity, so every other rule of the element wins.
- **All class names start with the name of the element** (`my-pick-list`, `my-pick-list__entry`). A
  general name like `rail` is also hit by the rules of other stylesheets.
- **The element sets no background and no width of its own.** Both come from its place.
- **A narrow element is not a narrow window.** The element may stand in a small pane of a large
  window, so a media query over the window width says nothing about it. Measure the element itself
  (`useElementWidth(ref)` of `tl-react-bridge`) or let the layout wrap (as `<columns>` does).

### Entries to choose from

Entries look like those of the existing lists: without background and border, with
`--tl-surface-interactive-hover` under the pointer, `--tl-surface-selected` when selected and the
radius `--tl-radius-sm`. The selected entry is marked by an attribute (`aria-current="true"`) that the
stylesheet refers to, so that assistive technology knows it as well.

## Checking the element

- Place it twice in a view of `tl-demo-react`, or of your own application, at different places and with
  different data: an assumption about the first place shows at the second.
- Look at it in the light and the dark theme, in a narrow pane and in a narrow window.
- Change the selection from another element, change and delete a displayed object, and leave the view
  and come back.
- A test that reads a configuration of the element needs the type index:
  `ModuleTestSetup.setupModule(new TestSuite(TestPickList.class))`.

## See also

- [A new `UIElement` with a client component of its own](doc:view-layer/new-ui-element) - the files, the
  registration and the build
- [Channels](doc:view-layer/channels) and [layout](doc:view-layer/layout)
- [Client and server](doc:view-layer/client-server-protocol) - when a state change reaches the client
