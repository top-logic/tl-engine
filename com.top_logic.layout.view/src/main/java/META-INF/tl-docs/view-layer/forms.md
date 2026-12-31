---
description: Read before configuring input fields of a <form> or <field> (display variants of input fields and segments on a touch-only device, grouped options of a select (group-by), the unit of a number with the <unit> annotation and the unit and <format> of a NumberInputControlProvider, a selection also taking a freely typed text with the <free-entry> annotation or the nested <free-entry> of a select, marking several options of a multi-valued dropdown and taking them together (Ctrl/Shift click, Shift arrow, Enter), suggestions of a text, naming the invisible characters of a text from outside the application (mark-invisible), mentions of objects in a formatted text with <mentions> and <mention trigger="@">, files as chips or a list with <binary-display> and <accepted-types>, the CSS class a <css-class> annotation of the attribute (TLCssClass, static and computed by a CssClassProvider) puts on the field next to the css-class of the <field>, and when it is computed again, images in an image field stepping through them, arranging them and showing them full page (<binary-display presentation="image-upload">, its size with <dimensions>, an image gallery of tl.imagegallery:GalleryImage), an input a field rejects and goes on showing (FieldModel.rejectInput, getRejectedInput, ReactFormFieldControl.showRejectedInput), the maximum number of values of a multi-valued attribute with <value-count max="...">, normalizing an entered value with <value-normalizer>, fields of derived attributes, fields showing HTML a value computes for the object of the form (macro and report attributes, an input control following the object with OwnerDependentDisplay), fields of attributes with a <fallback-storage> showing the inherited value, scripts following the entered values, fields of a type known at runtime with viewFields in a <dynamic-view> inside the form, the fields matching the type of the form's object with <type-fields/> and the view file a type names as its form with the model annotation <form-view view="..."/>, the view file an attribute names for displaying and editing its value with the model annotation <attribute-view view="..."/> (TLAttributeView, in a form framed by a group or bare with frame="false" on the <field>, in a table cell opened in a dialog, also named by a table column among its own <annotations>), an own presentation of the parts of a composition built on RowSetEditor (its Presentation, adding and removing parts, the validated field model of an attribute of a part with RowSetEditor/RowSetEditSession.attributeModel, the errors of the composition), the object of the form in a channel of such a view with self-channel="..." on <attribute-view> or <form-view>, the table of the parts as the field of a composition without attribute view (the default columns of an <attribute-table>, also single-valued with at most one row, also inside <object-fields>, copying a part with Copy, its commands switched off with <row-object>), resetting or recomputing dependent fields when a field changes with <value-listeners> and <script>, also in the rows of an <attribute-table>, also writing a composition whose removed parts are deleted on save), the fields of the object a reference of the form's object points to, edited and saved with it, also its compositions (<object-fields attribute="...">), the fields of a further object computed by an expression, edited and saved with the form's object without a reference to it (<object-fields object="..." inputs="...">), when the object of a form is locked in edit mode (<lockHandler>, DefaultLockHandler, NoTokenHandling) and whether the rows of a row-editing table are locked with it, when a channel write must ask about unsaved changes, where the cursor is after Edit (the first input field, or an element named in <edit-action>), when starting, saving, cancelling or switching the edit mode of a form with an action chain (<edit-action>, <save-action>, <cancel-action>, <store-form-state>, <enter-edit-mode>, <leave-edit-mode>, <discard-form-state>, mode-switch="false"), the message the history shows for a saved form (<commitMessage> of a <form>), and for the controls of a <config-form>.
order: 40
---

# Forms and input fields

## Display variants of input fields

A control provider takes options, so the same value is entered in a different shape without a new
element and without a new control: a selection as a cloud of toggles or as a bar of segments, a
number as a handle on a track, a truth value as a switch.

**A selection** — `SelectControlProvider`, option `display` (`SelectDisplay`): `dropdown` (the
default) offers the options in a list that opens on demand and is searched by typing, `chips` draws
every option as a toggle, `segmented` draws them as a bar of segments with a marker sliding to the
chosen one. One server control (`ReactDropdownSelectControl`) serves all three - it keeps the option
index and the value protocol and names the client component to draw the shape with
(`TLDropdownSelect`, `TLOptionChips`, `TLSegmentedChoice`, `TLChoiceGroup`) - so a shape showing
every option is handed the complete option list right away, having nothing to open at which it could
ask for it. The shapes showing every option suit a handful of options; a long list belongs in a
dropdown. `radio` offers every option as a radio button (a checkbox where several values can be
chosen), laid out by `orientation` (`vertical`, the default, or `horizontal`). `filter="false"`
drops the filter input of the dropdown, which then jumps to an option by typing the beginning of its
label. `order` (`OptionOrder`) states the order the options are offered in, whatever the shape:
`by-label` sorts them by their labels, `as-given` keeps the order their source gives them.

**A choice behind a button.** `display="button"` shows only a button with an icon - a plus unless
the control is given another one (`ReactDropdownSelectControl.setButtonImage(ThemeImage)`) - that
opens the same searchable list as the dropdown (`TLDropdownSelect`, with the filter, `filter` and
free entry as there; the options are fetched when the list opens). The button never shows the
value: picking an option is the action the button stands for, such as adding an entry of the picked
type or inserting the picked template. Whoever reacts to the pick - a listener on the field's value
or a `<value-listeners>` script - acts on it and sets the value back to empty, so that the same
option can be picked again. The field's label (`ReactFormFieldControl.setLabel(String)`, or the
label of the form field around it) is the tooltip and accessible name of the button; a field that
is not editable disables the button.

**Segments on a touch-only device.** Where the only pointer is a finger (the media query
`(hover: none) and (pointer: coarse)`: a phone, a tablet), each segment of `display="segmented"`
keeps its full label. A bar that does not fit scrolls sideways inside its frame, without a
scrollbar, and the selected and the focused segment stay in view. This is on by default; there is no
option. With a mouse or a trackpad the bar does not change: where the box around it limits its width
(a flex row, such as the head of a calendar), the segments shrink and a label ends with an ellipsis,
whose full text the tooltip shows; in a form field nothing limits the bar, and labels that are too
long make it grow past its column. An application that does nothing gets this. Long labels make
the user scroll the bar on a phone, so short labels are still better. To see it in a desktop
browser, switch on the device mode of Chrome DevTools with a phone (for example "iPhone 12 Pro"):
the media query then matches.

Where `display` and `orientation` say nothing, the field decides: `FieldSpec.getSelectDisplay()` and
`FieldSpec.getSelectOrientation()`, which `FieldControlService` takes from the model annotations
`<classification-display value="radio|radio-inline|checklist"/>` (an enumeration) and
`<reference-display value="radio|radio-inline|table"/>` (a reference) - at the attribute, else at its
type. `radio` and `checklist` give vertical radio buttons, `radio-inline` horizontal ones, every other
presentation the dropdown.

**A reference as table.** `<reference-display value="table"/>` - at the attribute or at the type of
its values - or `display="table"` at a `SelectControlProvider` chosen as `<input-control>` of a
`<field>` makes the field of the reference the table of its values (`SelectDisplay.TABLE`), framed
and labelled like the field of a composition: the same table an `<attribute-table>` without
`<columns>` shows. Its columns are the properties the reference names in its `<main-properties>`
annotation, else the main columns of the type of its values. In view mode it shows the values without
commands; while the form is edited, "Add" chooses further values among the options of the reference
- a plain click adds one and closes the list, marking adds several, see "Taking several options at
once" below - and removing a row unlinks the object, both saved and cancelled with the form. The table is as
high as its rows; the rows of an `ordered` reference are moved by dragging them or with Alt + Up /
Down, the rows of any other one start sorted by its `<sort-columns>`, see
[the table of an attribute](doc:view-layer/tables#the-table-of-an-attribute-attribute-table). A
`display` of its own at the `SelectControlProvider` (`chips`, `radio`, ...) wins over the annotation. Where no table fits -
in the cell of a table, in a `<value-input>` - such a reference is chosen in the dropdown
(`SelectDisplay#controlShape()`).

Where `order` says nothing, the source of the options decides through `FieldSpec.getOptionOrder()`
(`null` for the order as given): the classifiers of an enumeration and the constants of an enum
datatype are offered as given (the classifiers of one annotated `<unordered-enum/>` by label), the options of an expression (`<value-input options="…">`) in the
order it computes (unless the `<value-input>` states an `option-order` of its own), those of an `options-by-expression` annotation as its `alphabetic-order` says
(`true`: by label, `false`: as computed; not set: classifiers in the order of their enumeration, all
others by label), the instances of a class and the values of an option provider configured at the
control by label.

The values chosen in a multi-valued field are displayed in an order of their own,
`FieldSpec.getValueOrder()`, in edit and in view mode: a field whose attribute is `ordered` keeps the
order the user gave the values. Otherwise an order the source of the options explicitly states
(`order="by-label"`, `option-order="by-label"`, `alphabetic-order="true"`, see
`Generator#getStatedOrder()`) applies to the values, too. Without one the values decide
(`ValueOrder`): classifiers and the constants of an enum datatype stand in the order of their
enumeration (sorted by label for one annotated `<unordered-enum/>`), objects are sorted by their
labels. The options are offered in the same order, so that a value has its place among the others in
every shape of the field, unless the field or the expression asks for the options as given
(`order="as-given"`, `alphabetic-order="false"`, `<value-input options="…">`). Only the display is sorted, the stored value
keeps its order and the field does not become changed. The order is taken from
`AttributeOptions.valueOrderFor(…)` and never computes the options.

A control that is no selection uses the same order (`FieldSpec.inDisplayOrder(…)`): the label of a
read-only value, the preview of a compact field, and a list with one control per value - which keeps
every value in its place while the user edits it. A table column arranges the values of a cell the
same way for its display, its search text, its sort and its export
(`FieldControlService.valueOrder(ColumnType)`); a column with a `<display>` that computes labels sorts
by these labels.

The source of the options also decides their labels, through `FieldSpec.getOptionLabels()` (`null`
for the label any object has, `MetaLabelProvider`): an `options-by-expression` annotation states
labels of its own with `option-labels` (`Generator#getOptionLabels()`, read by
`AttributeOptions.labelsFor(part)`). This suits options that are keys - a text naming an entry of a
registry - which are displayed by what they stand for while the value stays the key. The labels
reach the list of options, the selected value, the read-only display of the field, and the table
column of the attribute, which is sorted and searched by them; an alphabetical order sorts by them,
the images stay those of the options.

```xml
<property name="providerType" type="tl.core:String">
	<annotations>
		<options>
			<options-by-expression function="x -> ['gitea', 'git']"
				option-labels="key -> if($key == 'git', #('Git server'@en, 'Git-Server'@de), 'Gitea')"
			/>
		</options>
	</annotations>
</property>
```

A single field names the options differently with `option-labels` at its `SelectControlProvider`
(`SelectControlProvider.Config#getOptionLabels()`), the way `order` overrides the order of the source:
a view whose users call the keys otherwise, or a form with little room for long labels. These labels
hold for this field alone - the labels of the options source still hold wherever else the attribute is
shown, its table column included - and they also replace the labels of an `option-provider`
configured at the control. The images stay those of the options.

```xml
<field attribute="channel">
	<input-control class="com.top_logic.layout.view.form.SelectControlProvider"
		option-labels="key -> switch ($key) { 'email': #('Mail'@en, 'Mail'@de); default: $key; }"
	/>
</field>
```

Such a label script is evaluated without access checks, like every script implementing a
`LabelProvider`: the label of an option may read attributes the user may not read, see
[script properties](doc:tl-script-properties#access-checks).

An order by label sorts by the labels the field displays: by those of the control where it states
some, else by those of the options source. This holds for `order="by-label"` at the control as well as
for an `alphabetic-order` of the source, whose order `SelectControlProvider` sorts again by the
labels it displays (any `LabelComparator` the field hands over).

The options of a `<field>` of a reference follow the model while the field is displayed: an instance
of the class the reference points to that is created, changed or deleted - by this user in another
view, or by another user - computes the options again (`AttributeSelectFieldModel#observeWhileDisplayed`,
the `RowSourceObserver` begun when the input control is attached and stopped when it is detached).
An object created after the form was built is offered without a new login, also where an
`options-by-expression` annotation selects among the instances of that class, and a deleted one is
no longer offered. The options are computed for the object the form shows - its overlay while the
form is edited - and the selected value stays as it is. A field of an enumeration does not observe
the model.

```xml
<field attribute="priority">
	<input-control class="com.top_logic.layout.view.form.SelectControlProvider"
		display="segmented"
	/>
</field>
```

**A selection taking a text of its own** — the model annotation `<free-entry>` (`TLFreeEntry`) of an
attribute, overridden per field by the nested `<free-entry>` of `SelectControlProvider`: the
dropdown also takes a text the user types into its search field, for a value that is mostly one of
a known set but now and then a new one (keywords, tags, a place). A text naming an option, ignoring
case and surrounding blanks, chooses that option; any other text becomes a value of its own - the
value of a single-valued field, one more value of a multi-valued one (a text entered twice yields
one value). The list offers the entry `Use "…"` at its end while the text names no option; Enter
takes the highlighted option or, with none highlighted, the text, and leaving the field (Tab, a
click outside) takes the text as well, while Escape drops it. With free entry the dropdown always
has its search field, whatever `filter` says; the shapes showing every option ignore free entry. A
text the field refuses - a text that is no number in a number attribute, a text with a comma in an
attribute stored as one comma separated text - stays in the field with the error, like the text that
is no number in a number field ([rejected inputs](#inputs-a-field-rejects)): opening the list puts it
into the search field for correction, and emptying the search field, choosing an option or the clear
button withdraws it.

Annotated at the attribute, free entry holds wherever the attribute is edited: the attribute is
edited by a dropdown select without an `<input-control>` at the field, offering the options of the
attribute (options annotation, referenced type, enumeration), or, where it has none, the values the
object holds. A control the field names or an `<input-control>` annotation of the attribute still
wins - `TextInputControlProvider` at the field edits an annotated text as plain text. Without
more, the text is read as a value of the attribute's type: a string as it is, a number in the
number format of the attribute, a point in time in its date format (or the formats a date is
usually typed in). A number or a point in time equal to an option chooses that option.

```xml
<property name="place" type="tl.core:String">
	<annotations>
		<free-entry/>
	</annotations>
</property>
```

Any other type - a reference, a classification, a boolean - needs `create`, a TL-Script function
taking the entered text (without surrounding blanks) and the edited object, whose result is the
value. A new object is created transient, so storing the form creates it and cancelling the form
drops it; a text naming an option, a value of the field or a value created before chooses that
value without calling `create`, and a result of nothing leaves the field unchanged. The annotation
without `create` on an attribute whose values cannot be read from a text is rejected with an error
when the model is loaded.

```xml
<reference name="keywords" type="my:Keyword" multiple="true">
	<annotations>
		<free-entry create="text -> self -> new(`my:Keyword`, transient: true)..set(`my:Keyword#name`, $text)"/>
	</annotations>
</reference>
```

A field deviates with the nested `<free-entry>` of its `SelectControlProvider`, which overrides
only what it states: `enabled="false"` offers the options only, although the attribute is
annotated; `<free-entry/>` switches free entry on - also for a field editing no attribute, such as
a `<value-input>`, or an attribute without the annotation; its `create` replaces the function of the
annotation. That `create` follows the view convention: an expression (no parameter declaration)
seeing `$text`, `$self` (the edited object, nothing where the field edits no attribute) and the
channels named in `inputs` of the `<free-entry>` element. The value is made by the field's
`create`, else by the annotation's `create`, else by reading the text as a value of the field's
type; a field of any other type then accepts no free entry and logs an error.

```xml
<field attribute="place">
	<input-control class="com.top_logic.layout.view.form.SelectControlProvider">
		<free-entry enabled="false"/>
	</input-control>
</field>

<field attribute="keywords">
	<input-control class="com.top_logic.layout.view.form.SelectControlProvider">
		<free-entry
			create="new(`my:Keyword`, transient: true)..set(`my:Keyword#name`, $text)..set(`my:Keyword#owner`, $project)"
			inputs="selectedProject as project"
		/>
	</input-control>
</field>

<value-input
	options="['Berlin', 'Hamburg', 'Munich']"
	value="place"
>
	<input-control class="com.top_logic.layout.view.form.SelectControlProvider">
		<free-entry/>
	</input-control>
</value-input>
```

**Taking several options at once** — in the open list of a multi-valued dropdown, options are
*marked* and then taken together; marking leaves the value of the field as it is. A marked option
stays in the list with a check mark, and a line at the end of the list counts the marked options:

| Gesture | Effect |
|---|---|
| click | takes the clicked option alone, as without marks; the marks stay |
| Ctrl + click (⌘ + click on an Apple platform), Ctrl + Space | toggles the mark of the option (Space alone in a dropdown without filter input) |
| Shift + click | marks the range of the listed options from the anchor to the clicked one; the anchor is the option whose mark was toggled last (also when that removed the mark) or the start of the last range, without one the clicked option |
| arrow key, PageUp, PageDown, Home, End | moves the highlight by one option, by a page, to the first or the last option; the marks stay |
| Shift + one of these keys | moves the highlight and marks the range from where it stood when Shift was pressed; going back unmarks what the range marked |
| Enter | takes all marked options with one change of the value, in the order of the options; the list stays open |
| Escape | drops the marks; once there are none, closes the list |
| leaving the list (Tab, a click outside or on the field) | takes the marked options, then closes the list |

The highlight stops at the first and at the last option instead of wrapping around, and the pointer
takes it only when the pointer itself is moved, not when the list scrolls under it. In a dropdown
accepting free entry, Home and End move the caret in the text instead. The client side of these rules
is `moveListCursor` and `usePointerMoved` of `tl-react-bridge`.

The marks survive a change of the filter text, so options of several searches are collected, and the
count includes the marked options the filter hides. Marking needs no configuration: every
multi-valued dropdown offers it, also when it is drawn with Material UI (`MuiDropdownSelectAdapter`);
a single-valued one takes the option of any click. The client side is the hook `useListMarking` of
`tl-react-bridge`.

A dropdown drawn as a button - the "Add" button of a table of references, whose chosen objects are
the rows of the table (`SelectDisplay.BUTTON`, its label shown with `setButtonLabelShown(true)`) - is a command adding objects: a
plain click on an option, and Enter, take the option together with the marked ones and close the
list, the focus back on the button, so that the rows and their remove buttons are in reach again.
In the overflow menu of a toolbar, the button is an entry of the menu: choosing it closes the menu, the
list opens at the button of the menu, and that button takes the focus back.
Marking with Ctrl (⌘ on an Apple platform), Shift and the keys works as in the table above, so several objects are
still added in one go. The demo is the field "Many options" in the section "Display variants of an
input" of the view Demos › Styling of `tl-demo-react` (`demo/styling-demo.view.xml`).

**A number** — `NumberInputControlProvider`, option `display` (`NumberDisplay`): `input` (the
default) takes any number the format of the field reads, `slider` drags a handle along a track
between `min` and `max`, snapping to `step` (whole numbers where nothing is stated). A slider needs
its bounds, which `@MandatoryIf(other = @Ref(DISPLAY), value = NumberDisplay.SLIDER_NAME)` demands of
the configuration - `min` and `max` are mandatory as soon as `display` is `slider` and ignored
otherwise. The slider exchanges its value as a number rather than as formatted text, so no locale
format reads it. `unit` is written after the value and, on a slider, after both bounds (`12,5 %`),
see [the unit and the format of a number](#the-unit-and-the-format-of-a-number).

`min`, `max`, `step` and `unit` are TL-Script expressions. A literal is a constant range:

```xml
<value-input
	type="tl.core:Integer"
	value="level"
>
	<input-control class="com.top_logic.layout.view.form.NumberInputControlProvider"
		display="slider"
		max="10.0"
		min="0.0"
		step="1.0"
	/>
</value-input>
```

With `inputs` (channels, optionally renamed with `as`), the expressions read the channel values as
variables without declaring them, and the range is computed again whenever one of the channels
changes - here from a dictionary the channel `target` holds:

```xml
<input-control class="com.top_logic.layout.view.form.NumberInputControlProvider"
	display="slider"
	inputs="target"
	max="$target['max']"
	min="$target['min']"
	unit="$target['unit']"
/>
```

A range a slider cannot travel - a bound that is no number, `min` not below `max`, `step` not above
zero - is refused when the configuration is instantiated if it is constant. A range computed from
inputs may be unusable for a while, e.g. while a channel is still empty: the slider is then
disabled until the channels yield a usable range. A slider with inputs resolves its channels in
the view it is created in; created outside of a view, it is refused.

### Options in groups: `group-by`

A long list of options is easier to scan where related options stand together under a heading - the
classifiers of several enumerations under the name of their enumeration, objects under the value of
one of their references. `group-by` of `SelectControlProvider` (`SelectControlProvider.Config#getGroupBy()`)
is a function computing for an option the value of its group; options with the same value form one
group, headed by the label of that value (a translated text, the name of an enumeration, the label of
an object). It stands at the `<input-control>` of a `<field>`, or at the `<input-control>` model
annotation of the attribute, which then holds wherever the attribute is shown:

```xml
<reference name="classifiers" kind="forwards" multiple="true" type="tl.model:TLClassifier">
	<annotations>
		<input-control>
			<impl class="com.top_logic.layout.view.form.SelectControlProvider"
				display="radio"
				group-by="option -> $option.get(`tl.model:TLClassifier#owner`)"
				orientation="horizontal"
			/>
		</input-control>
	</annotations>
</reference>
```

- **The trailing group.** Options for which the function computes nothing form the last group, shown
  without heading. An option whose group the user may not read - the function hits a denied read, or
  the option itself is masked - stands in this group as well, so that the heading discloses nothing.
- **The order.** Within a group, the options keep the order they are offered in (`order`, see above).
  Where the options are sorted by their labels, the groups are sorted by their headings; otherwise a
  group stands where its first option stands among the options.
- **Every shape shows the groups.** `radio` (radio buttons or checkboxes), `chips` and `segmented`
  show one block per group, the heading above the options of the block: the radio buttons of a block
  one below the other, the chips of a block as a cloud, the segments of a block as a bar of their own.
  The blocks stand one below the other; with `orientation="horizontal"` they stand side by side and
  wrap onto further lines where the row has no room. The `dropdown` shows the headings as section
  headers in its open list: a header is no option - the arrow keys, Home, End and the type-ahead pass
  over it - and the search hides the header of a group whose options it all filters out. The entry
  taking a typed text (`<free-entry>`) follows all groups. The chips of the chosen values stand
  group by group as well: the heading of a group followed by its chips, each group on a line of its
  own, the values without group last; a value just chosen shows in its group at once. Where the user
  orders the values (`order="custom"`), a chip is dragged - or moved with Alt + arrow - within its
  group only.
- **The groups follow the options.** The groups are computed with every build of the option list, so
  an options expression reading other values of the form (`options-by-expression` with `self`) moves
  the blocks and headings while the user edits. The chosen values stay as they are when their options
  disappear; a [`<value-listeners>`](#reacting-to-a-field-change-value-listeners) annotation on the
  attribute the options depend on removes them, as the demo does for the classifiers of an
  enumeration that is no longer chosen.
- **Read-only and in a table cell.** A field that only displays its value - a read-only form, a
  read-only table cell - shows the chosen values group by group, in the order of the groups: the heading of a group, `: `, its values separated by commas, the values without group
  last and without heading; a value the application can show stays a link. With room, each group
  starts a line of its own; in a single line (a table cell, a compact field) the groups follow each
  other separated by `; `. The server sends one list of groups covering the options and the chosen
  values (`DropdownSelectState#groups`, each option and each value naming its group by `group`); a
  chosen value that is no option gets its group there as well, after the groups of the options and
  before the trailing group. A field displaying its
  values as plain text (`SelectControlProvider#previewText`) writes them the same way.
- **In an editable table cell.** A shape that cannot fit a single line - any shape showing every
  option with groups, or `radio` laid out vertically - is large (`SelectControlProvider#isLarge`):
  in a compact display, an editable table cell for instance, the field shows the preview text and a
  button opening the control in a dialog, as a code editor does. The dropdown and the shapes showing
  their options side by side without groups stay in the cell.

Fixed groups that no attribute of the option holds are written as a script returning a translated text
keyed by the option:

```xml
<input-control class="com.top_logic.layout.view.form.SelectControlProvider"
	display="chips"
	group-by="check -> if($check.get(`my.module:Check#compared`), #('Checks against the reference object'@en, 'Prüfungen mit Abgleich gegen das Referenzobjekt'@de), #('Checks without comparison'@en, 'Prüfungen ohne Abgleich'@de))"
/>
```

The demo is the view Attributes of `tl-demo-react` (`attributes.view.xml`): in the tab *Selector +
Form*, the group *Choices* offers the field *Classifiers* - radio buttons in one block per
enumeration, laid out side by side - whose blocks follow the enumerations chosen in the field
*Enumerations* above it, and the field *Classifiers (segments)* with one bar per enumeration, next
to segments of one value and of several values without groups; the group *References* shows the
field *Follow-ups* as a dropdown with a header per priority and the field *Follow-ups (chips)* as
chips in one block per priority. In the tab *Table*, the column *Classifiers* shows the grouped
values, and its cell dialog shows the grouped checkboxes; in the tab *Editable table*, its cell
shows the grouped values with the button opening the checkboxes in a dialog.

### The unit and the format of a number

A number attribute names the unit it is measured in with the `<unit>` annotation (`TLUnit`, for
`INT` and `FLOAT` types). The unit is written after the value - in the input and the read-only
field of a form, after the value and the bounds of a slider, in a [table cell](doc:view-layer/tables#units-of-numbers-in-cells) -
and is display only: the user types the number without it, it is no part of the format, and no
value is converted. `value` is a TL-Script expression: a constant, an internationalized text
written in the language of the user, or a function of the object owning the attribute for a unit
that differs per object.

```xml
<property name="processingTime"
	type="tl.core:Double"
>
	<annotations>
		<unit value="#(&quot;min&quot;@en, &quot;Min.&quot;@de)"/>
		<format>
			<decimal pattern="0.###"/>
		</format>
	</annotations>
</property>
<property name="weight"
	type="tl.core:Double"
>
	<annotations>
		<unit value="d -> $d.get(`my:Item#weightUnit`)"/>
	</annotations>
</property>
```

- **Which unit wins.** The `unit` of the field's `NumberInputControlProvider` wins over the
  annotation of the attribute, the annotation of the attribute over one of its type. A result of
  nothing or an empty text writes no unit.
- **When it is computed.** A function is called with the object of the form when the field is
  created and again when the form switches to another object; it is evaluated without access
  checks. While the form is edited - also in a create dialog -, the function reads the values
  entered in the form, like the other scripts of a form (see [derived fields](#derived-fields)),
  and the unit follows them before anything is saved: entering `g` in the `weightUnit` of the
  demo changes the unit of its `weight`. Cancel shows the unit of the stored object again. A field
  no object owns (a `<value-input>`) writes a constant unit, but calls no function.
- **The shortest representation.** The pattern `0.###` writes a number with as many decimal places
  as it has, up to three: `120 min`, `0,5 min` for a German user. A number typed into a field of
  fractional numbers is a fractional number also without a fraction - `45` stores `45.0`.

A field states a format of its own with the nested `<format>` of its `NumberInputControlProvider`,
taking the same definition as the `<format>` annotation of an attribute; it wins over that
annotation for the input, the text beside the handle of a slider, and its bounds. Here a field of
an attribute that states neither unit nor format:

```xml
<field attribute="amount">
	<input-control class="com.top_logic.layout.view.form.NumberInputControlProvider"
		unit="'EUR'"
	>
		<format>
			<decimal pattern="#,##0.00"/>
		</format>
	</input-control>
</field>
```

Where nothing states a format, a number is written in the format of its type: `<value-input
type="tl.core:Duration">` and a table column of that `type` show `1h 30min`, as an attribute of the
type does. A number of a type without a format is written in the number format of the user.

A format used at several places is declared once, in the `<formats>` of the `FormatterService`, and
referred to by `<format><format-ref format-id="…"/></format>` - in a field, among the `<annotations>`
of a table column and at an attribute alike. The view layer declares `ungrouped-integer`
for a whole number that is no quantity, e.g. a sort order, and `all-decimals`: every decimal place the
number has, for a value such as a conversion factor that two places would falsify. Neither has grouping,
so that `0.0062` typed in a German number format is refused instead of being read as 62 (`views/admin/system/currencies.view.xml`).

Demo: *Attributes* (`views/attributes.view.xml` in `com.top_logic.demo.react`) - the group
*Numbers* of the form of the tab *Selector + Form* and of the edit dialog of the tab *Table*.

**A truth value** — `BooleanControlProvider`, option `display` (`BooleanPresentation`): the box that
is ticked by default, `switch` for a handle sliding between the two states, `radio` and `select` for
a choice between labelled values. `switch` is also a presentation of the model, so an attribute that
is a switch everywhere says so once:

```xml
<property name="active"
	type="tl.core:Boolean"
>
	<annotations>
		<boolean-display presentation="switch"/>
	</annotations>
</property>
```

A value that may also be unknown (`tl.core:Tristate`, a tri-state field) stays a checkbox even where
a switch is asked for: a switch has no third position for "no value".

**A point in time** — `DatePickerControlProvider`: a date, a time of day or both
(`tl.core:Date`, `tl.core:Time`, `tl.core:DateTime`) are each edited in a text input showing the value
in the display format of the field, with a button that opens a popover (from the input: Alt+ArrowDown)
with the days of a month, scrolling bands of numbers for the time of day, or both. The names and the first day of
the week follow the user's language in the application, the 12- or 24-hour clock the display format;
the language of the browser decides nothing. Typed text is sent when the field is left or on Enter;
a text that is no value stays with its error.

In the popover of a date, a click on a day is the whole choice and closes it. A popover with a time of day
holds the choice until it is applied: by the button *Apply*, by Enter in a band of the time, or by a
press outside. *Cancel* and Escape close it and leave the field and the server with the value they had.

Each band of the time - hours, minutes, seconds where the display format writes them, and the halves of
the day on a 12-hour clock - shows the chosen number in its middle and its neighbors above and below. It
is moved by the mouse wheel, by dragging it, with the arrow keys, PageUp and PageDown, Home and End, or by
a click on a visible number; the number it comes to rest on is the choice. Without a value, the bands
stand at the current time of the browser. This is only shown: leaving the popover by a press outside
without a choice stores nothing. *Apply* and Enter take over what is shown, for a date with time with the
current day; a click on a day takes the time shown.

All three are stored as a `Date`; the `ConfigType` annotation of the type says which part a value
holds (`ReactDatePickerControl.Kind`). A date without a time is midnight in the system time zone
(`Days`): it is read, written and shown in that zone - in a field, a table cell, a filter, an export -
and so is the same day for every user, also where its `<format>` says `user-time-zone="true"`. A time
of day and a point in time are read and shown in the time zone of their format: the one of the user by
default, the system time zone for a `<custom-date>` without `user-time-zone="true"`. A typed value is read in ISO form, in the display format of
the field, or in one of the user's default formats for that kind of value. The display format also
decides how a value reads in view mode and the precision of the input: a format that writes seconds
gives an input editing seconds, a format without seconds an input editing minutes. The display
format is the `<format>` annotation of the attribute, else the default the engine gives attributes
of that type - `short-time` for
`tl.core:Time` (attribute settings) and `medium-date-time` for `tl.core:DateTime` (the type's own
annotation). Neither writes seconds, so an attribute edits minutes unless its format writes them:

```xml
<property name="timeSeconds"
	type="tl.core:Time"
>
	<annotations>
		<format>
			<time style="medium"/>
		</format>
	</annotations>
</property>
```

A `<value-input type="tl.core:Time">` without a `<format>` takes the type's `short-time` format as
well and edits minutes; a `<format>` inside the `<value-input>` sets display and precision there.

**A text** — `TextInputControlProvider`, option `suggestions`: a TL-Script function
`self -> text -> caret -> entries` offering suggestions while the user types. `self` is the edited
object (empty in a field editing no attribute of an object, such as a `<value-input>`), `text` the
text typed so far, `caret` the position of the caret in it. An entry is a dictionary
`{"label": …, "text": …, "from": …, "to": …}` - its text replaces the characters from `from` up to
(excluding) `to`, the list shows its label - or a plain string inserted at the caret; the label
defaults to the text, the positions to the caret, and a malformed entry is skipped. The function
alone decides what fits: it filters by what is typed and names the range a suggestion replaces, the
field shows its entries as given, in their order. Typing asks for suggestions after a short pause,
Alt+ArrowDown and Ctrl+Space ask at once; ArrowUp and ArrowDown move through the list, Enter or a
click picks the active entry, Escape closes the list. Picking an entry enters its text as if it
were typed - the field treats it like any other input - and the value is never restricted to
the suggestions. The list is the part `Listbox` (see [parts](doc:view-layer/parts)), so a component
library draws it in its own style.

```xml
<field attribute="alarmCondition">
	<input-control class="com.top_logic.layout.view.form.TextInputControlProvider">
		<suggestions><![CDATA[self -> text -> caret -> {
	before = $text.subString(0, $caret);
	// An unfinished sensor reference: @ or @" followed by a name without closing quote.
	reference = regex('@"?([^"@]*)$').regexSearch($before).firstElement();
	if($reference == null, [],
		$self.get(`demo.temperature:DemoSite#sensors`)
			.map(sensor -> $sensor.get(`demo.temperature:DemoSensor#name`))
			.filter(name -> $name.stringContains($reference.regexGroup(1)))
			.map(name -> {
				"label": $name,
				"text": '@"' + $name + '"',
				"from": $reference.regexStart(),
				"to": $caret
			}))
}]]></suggestions>
	</input-control>
</field>
```

**A text from outside the application** — `TextInputControlProvider`, option `mark-invisible`: a text
that is only displayed names each of its invisible characters by its code (`U+202E`), so that it
cannot turn the writing direction or hide a part of itself. It holds in a form, in a table cell, in
the preview of a long text there and in the Excel export of the table; an input being edited shows
the text as it is. A text composed in TL-Script, such as the label of a detail or the HTML of a macro,
does the same with the function `textNameInvisibleCharacters(text)`. As a model
annotation it holds wherever the attribute is shown:

```xml
<property name="title" type="tl.core:String">
	<annotations>
		<input-control>
			<impl class="com.top_logic.layout.view.form.TextInputControlProvider" mark-invisible="true"/>
		</input-control>
	</annotations>
</property>
```

The label of an object named by such a text does the same with `VisibleNameResourceProvider`,
registered for the type of the object in the `LabelProviderService`. It holds wherever the object is
displayed: in a reference, a selection, a title or a tooltip.

```xml
<config service-class="com.top_logic.layout.provider.LabelProviderService">
	<instance>
		<label-providers>
			<provider kind="MODEL" type="my.module:Message"
				implementation="com.top_logic.knowledge.gui.VisibleNameResourceProvider"/>
		</label-providers>
	</instance>
</config>
```

**Mentions in a formatted text** — `WysiwygControlProvider`, option `<mentions>`: each `<mention>`
refers to objects by a `trigger` character of its own, such as `@` or `#`. Typing the trigger at the
start of a word starts the mention, the text typed after it is the query; the TL-Script function
`options` with the signature `self -> query -> objects` computes the objects offered for it. `self`
is the edited object (empty in a field editing no attribute of an object), the result a single
object or a list of objects, shown by their labels in the order given - the function alone filters
by the query and limits the number. The editor detects trigger and query itself and asks the server,
after a short pause in typing, with these two alone; ordinary typing asks nothing. ArrowUp and
ArrowDown move through the list, Enter or a click inserts the active object, Escape closes the list.
The object is stored as an object link `<a class="tlObject" href="…">label</a>`; `presentation`
decides how the editor shows it: `chip` (the default) is a unit removed as a whole, its text not
editable, stored with the trigger in the attribute `data-mention`; `link` is an ordinary link whose
text is edited like the text around it. A click on an object link of the displayed text leads to the
object, Ctrl+click (Cmd+click) does so while editing. The list is the part `Listbox`, as for the
suggestions of a text. A link to an object that the reader may not discover is shown as the
placeholder `*****`, which the editor keeps until the user deletes it, see
[the rule for object links in a formatted text](doc:access-discover-spec#r11b---object-links-in-a-formatted-text-are-masked-elements).
The project demo offers the members of a ticket's project under `@`:

```xml
<property name="description" type="tl.model.wysiwyg:Html">
	<annotations>
		<input-control>
			<impl class="com.top_logic.layout.react.wysiwyg.WysiwygControlProvider">
				<mentions>
					<mention presentation="chip" trigger="@">
						<options><![CDATA[self -> query -> {
	project = if($self == null, null, $self.container());
	if($project == null, [],
		$project.get(`tl.demo.projectManagement:ProjectScope#members`)
			.filter(person -> $person.label().stringContains($query))
			.sort(comparator(person -> $person.label().toLowerCase()))
			.subList(0, 10))
}]]></options>
					</mention>
				</mentions>
			</impl>
		</input-control>
	</annotations>
</property>
```

**Three ways to choose the provider**, in the order `FieldControlService` tries them:

1. `<input-control class="…Provider" …/>` inside a `<field>` (`FieldElement.Config.getInputControl()`)
   or inside a `<value-input>` (`ValueInputElement.Config.getInputControl()`) — the view decides, for
   this one place in the user interface.
2. The `<input-control>` annotation of the model attribute — the model decides, for every place the
   attribute is shown. `<boolean-display presentation="switch"/>` is the same decision said in the
   model's own vocabulary: it reaches the field description as
   `FieldSpec.getBooleanPresentation()`, which `BooleanControlProvider` follows where its own
   `display` says nothing; `<classification-display>` and `<reference-display>` reach
   `SelectControlProvider` the same way.
3. The type map of `FieldControlService` and, failing that, the `FieldControlRegistry` entry for the
   kind of value the type holds. Where neither knows the value, a text is edited in a text input
   (`FieldControlRegistry.TEXT`), and any other value is displayed read-only by its label
   (`FieldControlRegistry.LABEL`, see `MetaLabelProvider`): a value of `tl.model.wysiwyg:Html` in an
   application without `tl-layout-react-wysiwyg`, for instance, shows its text, not its string
   representation, and is not edited.

**Files** — a value of `tl.core:Binary` is a file. A single file is one file field
(`FieldControlRegistry.BINARY`, `ReactBinaryFieldControl`): an upload area while the field is
editable, a download link otherwise. The files of a multi-valued binary attribute are shown as file
chips by default (`FieldControlRegistry.FILE_CHIPS`, `ReactFileChipsControl`, client `TLFileChips`):
one chip per file, a button and a drop area adding several files at once. The model annotation
`<binary-display presentation="list"/>` (`BinaryDisplay.BinaryPresentation.LIST`) shows them as a
list with one file field per file instead (`ReactValueListControl` over `FieldControlRegistry.BINARY`),
whose add button uploads several files at once, one value per file. `data-item` (the default)
gives the chips; `image-upload` gives the image field described below. The annotation `<accepted-types value="image/*, *.pdf"/>`
(`TLAcceptedTypes`, MIME types or file patterns) limits the files the file picker offers, for a
single and a multi-valued value alike. The annotation `<max-upload-size value="5m"/>`
(`TLMaxUploadSize`) limits the size of each file uploaded to the attribute; the application-wide
`max-upload-size` of the upload configuration still caps it, so the smaller of both applies. These
annotations are read at the attribute, else at its type, and act on a `<value-input>` of type
`tl.core:Binary` through its `<annotations>` as well. The annotation `<value-count max="3"/>` limits
the number of files, see [the maximum number of values](#the-maximum-number-of-values). A
mandatory multi-valued binary value shows the required marker at the chips and, after a refused
save, the message of the mandatory check under them. In a table cell the chips render inline, while
the list presentation shows the file names and opens its file fields in a dialog. A multi-valued
binary attribute is persistent: its files are stored one row per file in the generic table
`BinaryAttributeValue` by `BinaryCollectionStorage`, the storage chosen automatically for a
multi-valued `tl.core:Binary` property. Whether the content of a file is kept in the database or in
a blob store is decided by the annotation `<binary-storage>` of the property, as for a single-valued
binary property.

```xml
<property name="attachments"
	mandatory="true"
	multiple="true"
	type="tl.core:Binary"
>
	<annotations>
		<accepted-types value="*.pdf"/>
		<binary-display presentation="list"/>
		<value-count max="5"/>
	</annotations>
</property>
```

**Images** — `<binary-display presentation="image-upload"/>`
(`BinaryDisplay.BinaryPresentation.IMAGE_UPLOAD`) shows a binary value as images
(`FieldControlRegistry.IMAGE`, `ReactImageFieldControl`, client `TLImageField`), a single and a
multi-valued value alike. The field takes a whole row of the form
(`ReactFormFieldControl.prefersWholeLine()`; a `<render-whole-line value="false"/>` at the attribute
or `full-line="false"` at the `<field>` keeps it in its column). It shows one image at a time on a
stage as wide as the field and of a fixed height, the theme token `--tl-size-image-stage`;
`<dimensions width="..." height="..."/>` at the attribute sets the largest width of the image and the
height of the stage instead. The stage has no background of its own: an image smaller than the stage
stands centered at its own size, never enlarged, a larger one is fitted into it. The stage of a
single-valued field has no fixed height: it is exactly as large as its image, at most as wide as the
field and as high as the theme token or the `<dimensions>` allow. Several images are stepped through with the buttons at the edges of the
stage or the arrow keys, wrapping around, and a counter "2 of 5" tells where the field is.

- **Displayed, disabled and edited** alike: a click on the image opens it in a view covering the
  page opaquely on a dark ground (the token `--tl-surface-lightbox`, dark in both modes), scaled to
  fill it, with the same stepping; its buttons and the counter stand in the margins around the
  image, never over it. Escape or "Close" closes it.
- **Edited**: a bar of buttons below the stage acts on the image shown - "Add image" (multi-valued
  fields) inserts the picked files after it, "Replace" replaces it by a picked file, "Remove"
  removes it - and "Manage images" (multi-valued fields) opens the *editor* on the scrim over the page. The
  form never shows more than the stage and this bar. The editor shows a tile per image, all of one
  width, each with a bar below the image: a button replacing its image by a picked file - a file
  dropped on the tile replaces it as well - and a button "✕" removing it; the images of an ordered
  attribute are moved by the handle of their tile, by dragging or with Alt + arrow key. A dashed
  tile "Upload image" after the last one adds every file dropped or picked there. "Done" or Escape
  closes the editor; a click on the image of a tile closes it and shows that image on the stage.
- **Dropping on the stage** of an edited field replaces a single image; among several images, the
  files are inserted after the image shown, and the stage moves to the first one added.
- **While uploading**, from the files picked or dropped until the image they become is visible, the
  stage (or the tile whose image is replaced) shows a spinner over the image and the buttons are
  disabled; the dashed area shows the spinner and "Uploading…". An image whose data has not arrived
  yet, e.g. after stepping, shows the spinner as well.
- **Without an image**, the dashed area fills the whole stage of an edited multi-valued field, as
  large as the stage with an image, and the bar below it keeps "Add image" alone, so the first upload
  does not make the field grow; a single-valued
  field shows a small dashed area. It takes a dropped file or opens the file picker on click. A displayed field shows nothing.

The images are fetched from the data endpoint of the control, they never enter the client state. The
image field is chosen by the annotation only: `<accepted-types value="image/*"/>` alone keeps the
chips. `<accepted-types>`, `<max-upload-size>` and `<value-count>` act as for every binary value -
at the maximum number of images, "Add image", the dashed tile of the editor and dropping on the stage
are left out, while the images can still be replaced and removed - and the annotations act on a
`<value-input>` of type `tl.core:Binary` as well. In a table cell the names of the images
stand for the field, with a button opening it in a dialog.

```xml
<property name="pictures"
	multiple="true"
	ordered="true"
	type="tl.core:Binary"
>
	<annotations>
		<accepted-types value="image/*"/>
		<binary-display presentation="image-upload"/>
		<value-count max="3"/>
		<dimensions height="400px"/>
	</annotations>
</property>
```

**Image galleries** — a gallery is a multi-valued, ordered reference to `tl.imagegallery:GalleryImage`;
each image is an object of its own, stored and deleted by the storage of the gallery
(`ImageGalleryStorage`, chosen automatically for such a reference). It is edited in the same image
field, `<dimensions>` included, without any other annotation: `FieldControlService` maps the type `tl.imagegallery:GalleryImage` to
`GalleryFieldControlProvider`, which shows the image of each gallery image and turns an uploaded file
into a new gallery image (`TransientGalleryImage`) that the storage makes persistent on save - in an
edited object and in a new one alike. The file picker offers images (`image/*`). Only a gallery is
edited this way (`GalleryImage.isGallery(multiple, ordered)`): a single reference to a gallery image,
or a set of them without order, is a plain reference, chosen from the existing gallery images. A
`<value-input>` of the gallery type that is `multiple="true" ordered="true"` gets the image field as
well.

```xml
<reference name="gallery"
	bag="true"
	kind="forwards"
	multiple="true"
	ordered="true"
	type="tl.imagegallery:GalleryImage"
/>
```

A provider configured for a type may apply to some fields of that type only: where its
`ReactFieldControlProvider.appliesTo(FieldSpec)` refuses a field - by its multiplicity or its order -,
the field is resolved as if no provider were configured for the type.


The display is how the field looks, not what it says: it is a rendering-only state key, kept out of
the headless projection, so a scripted test reads the same options and the same value in every shape.

## Locking the edited object

A `<form>` locks the object it displays when it enters edit mode, and releases the lock when it leaves edit mode (save, cancel, another object, the form disposed with its view). A second form trying to edit the same object - in another window or another user's session - fails with the message of the lock held there. The lock is taken through the form's `<lockHandler>`, which defaults to `DefaultLockHandler`: it locks through the application-wide `LockService`, whose lock strategy for the object is selected by the handler's `lockOperation`.

Every form displayed creates a handler of its own from this configuration, so forms of the same view in different windows, sessions and `<tile-stack>` frames lock independently, and releasing one lock touches no other.

The objects its [`<object-fields object>`](#fields-of-a-computed-object) compute are locked together with the object of the form, all or nothing. A computed object of which the user may change nothing is not locked. When one of several objects is locked by someone else, the message names its type and its label, unless the user may not see it.

Only a persistent object is locked: a transient draft, such as the object of a create dialog, is visible to no other session and is edited without a lock. A form starting in edit mode (`initial-edit-mode="true"`, or an `editMode` channel holding `true`) locks a persistent object just as the Edit button does.

A form entering edit mode by itself - when it is displayed with `initial-edit-mode="true"` or an `editMode` channel holding `true`, and when a form with `initial-edit-mode="true"` switches to another object - does not fail on an object someone else has locked: it shows the object read-only, sets its `editMode` channel to `false`, and tells the user in passing that the object is shown read-only, with the details of the conflict. Whether these name the holder of the lock is decided by `report-lock-owner-details` of the application's `TokenService`. The Edit button and `<enter-edit-mode/>` still fail with the message of the lock held there.

**A form holds the lock only while it is displayed.** A form in edit mode that goes out of view - a tab or sidebar item left, a unit hidden, a dialog closed, whatever stops displaying it (its control is detached) - leaves edit mode and releases the lock; displayed again, it enters edit mode again (`FormControl.onDetach` / `onAttach`). A form starting in edit mode enters it when it is first displayed, not when it is built. So two forms on the same object displayed one at a time - the settings dialog's *Account* tab and a tab a module adds for another attribute of the account - each edit the object while they are shown, instead of the second one finding the lock taken by the first. A form holding unsaved changes is not hidden silently: its container asks to save or discard them first ([unsaved changes](#unsaved-changes-are-asked-before-a-channel-write-transitively)), and a form hidden another way keeps them and its lock. A container replacing one content by another detaches the content it leaves before it builds and attaches the new one, so the new form finds the lock free. Cancelling the edit of a hidden form ends it for good: the form is displayed in view mode.

**Entering and leaving edit mode writes the `editMode` channel**, and another form with unsaved input may depend on it. The user is asked before anything changes: *Edit* asks before the object of the form and the [computed objects](#fields-of-a-computed-object) are locked, *Save* before anything is stored (a form with errors shows them instead of asking), *Cancel* before the input is dropped, and a switch of the object asks about both forms at once. After *Cancel* in the question the form has the mode, the lock and the input it had. A channel that refuses the write for good, with another exception, leaves the form the same way; one that refuses it only after the changes are stored keeps them stored, and the form goes on editing the stored object. Two events cannot be refused: when the edited object was deleted, the edit ends and the question is asked afterwards; when the form goes out of view, it releases the lock without a question, and the channel keeps `true` as long as unsaved input depends on it, so the form displayed again goes on editing.

The rows of a row-editing table in the form are saved with the form and are not locked by default; a lock strategy of the form computing them from its object locks them with it, see [editing rows in a form](doc:view-layer/tables#in-a-form-saved-with-the-form). A row-editing table outside a form edits and locks each row on its own, see [editing rows row by row](doc:view-layer/tables#without-a-form-row-by-row).

**A dialog opened from an edit is a part of that edit.** When the form of a dialog displays a buffer of the edit the dialog was opened from (`OuterEdit`) - a row of a table that is being edited, opened by its `<detail-dialog>` or by an `<open-dialog>` in its `<row-commands>`, or the object of a form in edit mode, passed on with `<read-form-object>` - it edits on top of it (`FormControl.setOuterEdit`):

- Saving the dialog writes its changes to the buffer. They are stored when the outer form or the row is saved, and are lost when that is cancelled.
- Entering edit mode locks the stored object, unless the outer edit has locked it already. Someone else's lock leaves the dialog read-only, and the user is told the reason. A dialog left without saving releases the lock it took; after saving, the outer edit holds it until it is saved or cancelled.
- Computed attributes, constraints and mandatory checks see what is entered in the dialog, together with what is entered below it, over any number of dialogs opened from one another.
- When the outer edit ends while the dialog is open, the dialog leaves edit mode and tells the user if input is lost. Nobody can refuse this: unsaved input elsewhere that depends on the edit-mode channel of the dialog is asked about afterwards, and the channel follows with the answer. The dialog cannot be edited again, since nothing would store its changes.

An object that is no such buffer - the stored object taken from a selection channel, for instance - is edited in the dialog like anywhere else: with a lock of its own, and stored when the dialog is saved.

A form that deliberately works without a lock disables locking explicitly:

```xml
<form input="item">
	<lockHandler class="com.top_logic.base.locking.handler.NoTokenHandling"/>
	...
</form>
```

## Inputs a field rejects

A text that is no value of the field - no number, no script that can be read, a markup the
HTML safety check refuses - does not reach the form: the field keeps its last accepted value. The
`FieldModel` holds the rejected input together with its error (`getRejectedInput()`,
`getInputError()`), so every control displaying the field shows what the user has to correct, also one
created later - a table cell scrolled back into view or built again, a reloaded window. Until then
the field is dirty, saving is refused, and leaving the form asks. The input is dropped when the user
enters an accepted one or empties the field, when the field takes another value, and when the edit is
cancelled. A field that is not editable shows its value.

A date or time that is incomplete or impossible when the user leaves its input (the year missing,
February 31st) is dropped instead: the browser does not tell what was typed, and the input shows the
stored value again.

A control extending `ReactFormFieldControl` gets this for an error it sets on the model while it reads
the input (`applyRawClientValue(…)`, `parseClientValue(…)`). It calls
`getFieldModel().rejectInput(error, input)` itself where another input than the one the client has
sent is to be shown again. Two more cases need a line of code:

- A constructor that writes the value into the state in a form of its own (a formatted number) ends
  with `showRejectedInput()`.
- A control whose state names the value in another way than the user enters it (the options of a
  dropdown) overrides `displayRejectedInput(…)` and `withdrawRejectedInput()`; the dropdown
  writes the text to `rejectedText` of `DropdownSelectState`.

A control of another kind shows `getRejectedInput()` in place of the value when it is created and in
`FieldModelListener.onValidationChanged(…)`.

## Unsaved changes are asked before a channel write, transitively

A form with unsaved input - be it an input its field rejected, such as a text that is no number, which is part of no value - blocks the write of the channel it is bound to: it registers a `ViewChannel.VetoListener` there, and a veto listener answers with the `List<StateHandler>` it objects with, so the dialog asks about every form blocking the change at once (`ViewChannel.dirtyHandlers()` collects the answers, each handler once). A component that writes a channel *from a `ChannelListener` of another one* hands the question on with `VetoForwarder.forward(source, target)` and drops the forwarder in a cleanup action, so the unsaved changes blocking the target are reported when the source is asked — before the source is written. A table editing its rows [without a form](doc:view-layer/tables#without-a-form-row-by-row) objects in the same way on the channels its rows depend on. The object list forwards from each of its inputs to the channel holding the draft of the `<new-element>` content, the `<adaptive-detail>` from each `reset-on` master to its selection, the flow diagram from each input to the selection a rebuild drops, and a `<derived-channel>` from its inputs to the derived value a form may be bound to. The `ChannelVetoException` carries a continuation that retries the write of the *source*, so after a discard every listener of the source runs, including the one writing the target. A component that writes several channels in one action uses `ChannelWrites`, which gives the ones already written their values back where another one refuses. A veto raised from inside a notification is a programming error: the notifying channel already holds its new value, the listeners after the writing one are never told, and the continuation retries the nested write alone.

**An input always shows what its channel holds.** While the question is open, the channel is unchanged and the input that asked is back at the value of the channel: a `<value-input>` or any other field bound to a channel, the search and the filters of a table, the selection of a table, list, tree, calendar or diagram, the period of a calendar, an upload, the open state of a `<side-rail>` and of a `<chat-dock>`, the settings of the chat composer. *Discard* and *Save* perform the change as a whole, so the input shows the entered value then; after *Cancel* it keeps the former one, and entering the same value again asks again. A write a listener refuses for good, with any other exception, resets the input as well and reports the failure. A control of your own that writes a channel does the same: it catches the `RuntimeException` of the write, displays the value of the channel again and passes the exception on; for a `ChannelVetoException` whose retry must do more than the write alone, it passes `withContinuation(change)` on. A control that changes more than its input - it stores an object, opens a window, takes a lock - writes the channel first, or asks for `dirtyHandlers()` where the write needs the result, and changes nothing before the answer.

**One gesture asks one question.** Actions of the user can reach the server before the question about an earlier one is displayed - a double-click selects a row before it opens it. The later question is shown in the dialog of the unanswered former one, which counts as cancelled (`DialogManager.openQuestion`), so one answer settles all of it.

**The question names the form** by the title of the nearest window or panel, or the label of the nearest tab, accordion section or rail section around it, followed by the label of the edited object (`TitleScope`).

**The question offers *Save* only where the form stores its input itself** (`StateHandler#canSave()`). A form editing an object that is not stored yet - the draft of a create dialog - does not: its input reaches the draft, which only the command creating the object stores. Closing such a dialog with unsaved input therefore asks to discard the input or to stay (`FormControl#canSave()`). A form editing on a level of its own, as in the dialog of an attribute view, hands its input to the object edited below it and offers *Save*.

## The edited object is deleted elsewhere

A script or another session may delete the object a `<form>` edits. Nothing of the input can be saved then, so the form holds no unsaved changes any more, and no container asks about it. The form ends its edit session, releases the lock and displays no object any more. When it held input - a changed value, or an input a field rejected - the user is told once that the unsaved input is lost; a form without input just ends its edit.

The form reacts as soon as it learns about the deletion:

- by the change of the model, while it is displayed,
- when it is displayed again, if it was hidden with its input,
- when it is saved - by its *Save* command, applying, `<store-form-state>` -, which never looks like a success,
- when its input channel leaves the deleted object, e.g. because the table selecting it lost the row.

Cancelling the edit shows no message. A command of the same view that deletes the object while the form holds unsaved input shows it, whereas input the command stores before it deletes the object is not lost. Within a transaction that deletes the object itself, the edit session ends at the commit; after a rollback, the form still holds its input.

The object edited in the fields of a reference (`<object-fields>`) may be deleted as well: the user is told at once when input for it is lost, and the form goes on with everything else. The user is told as well when the form leaves edit mode, goes out of view or displays another object before it learns of the deletion. A reference pointing to another object is no deletion, see [which object the fields show](#which-object-the-fields-show). The table of an attribute (`<attribute-table>`) drops a deleted row as soon as the form learns that its object changed, and tells the user when input in the row is lost. Any other row-editing table in the form keeps a deleted row with its input until the form is saved. Either way the save stores everything else and tells the user about input it drops, see [editing rows](doc:view-layer/tables#without-a-form-row-by-row). When these objects are deleted together with the object of the form, there is a single message.

## Validation

A `<form>` in edit mode checks the constraints of the model on the server: it creates a `FormValidationModel` over the object being edited, which derives the checks of every attribute of the object's type and runs them on every value change. There is no client-side validation, and a view declares nothing for it - the constraints come from the model:

- `mandatory="true"` of the attribute (`MandatoryConstraintCheck`),
- `<size-constraint lower-bound upper-bound/>` (`SizeConstraintCheck`) and `<value-range min max/>` (`RangeConstraintCheck`),
- `<value-count max/>` of a multi-valued attribute (`ValueCountConstraintCheck`), see [the maximum number of values](#the-maximum-number-of-values),
- every `ConstraintCheck` of the attribute's `<constraints>` annotation, e.g. `<unique/>`, `<greater-than bound="0"/>` for a number that must exceed a bound, `<number-pattern/>` for a text that is a number format, or a `<constraint>` implemented by a script.

```xml
<property name="sizedString"
	type="tl.core:String"
>
	<annotations>
		<size-constraint
			lower-bound="3"
			upper-bound="50"
		/>
	</annotations>
</property>

<property name="warningField"
	type="tl.core:String"
>
	<annotations>
		<constraints>
			<constraint type="warning">
				<check><![CDATA[obj -> attribute -> {
	if ($obj.get($attribute) != null and $obj.get($attribute).length() > 20,
		#("Consider keeping text under 20 characters."@en, "Text sollte unter 20 Zeichen bleiben."@de),
		null)
}]]></check>
			</constraint>
		</constraints>
	</annotations>
</property>
```

A check reads the values entered in the form, not the stored ones: it receives the form's overlay of the object, and an expression navigating to another object that the form also edits reads that object's entered values as well (`OverlayLookup`). Which attributes a check reads is recorded each time it runs, so a check depending on another field - a total compared with a limit, a code unique within a category - runs again when that field changes, including dependencies that only arise from the values currently entered.

**A unique value among the rows of a form.** `<unique/>` compares the values as saving the form leaves them: the entered values of all objects the form edits - its object, the rows of its tables, new rows included, and the parts confirmed in a dialog of a row - and the stored values of all other objects. A value used twice is reported at both rows, and the message goes away at both when one of them is corrected or removed. Two rows may swap their values; a row the save deletes gives its value up, a row that is only unlinked keeps it. An unset value counts like any other, in the form as on commit: only one object may have it. With `additional-attributes`, the value is unique among the objects with the same values of these attributes; a scope given by the reference of a part to its container works for a new part as well, and for a part [moved](#reacting-to-a-field-change-value-listeners) to another container in the form, which counts in the new one. A part edited in a dialog that is closed has no row to show the message: the conflict is reported where the value was entered last.

A `ConstraintCheck` of your own finds these objects through `TracingScope.current().getOverlays()`: `getOverlays()` lists the edited objects, `isDeleted(object)` tells whether the save deletes one, and `getPlaces()` which composition the save puts one into: an object moved out of a removed row is not deleted. When a check fails and names the same attribute of another object as dependency (`traceDependencies(...)`), the checks of that object run as well, so that both show the error. A script searching with `all(...)` sees stored objects only.

**Errors and warnings.** A check is of type `error` (the default) or `warning`. All checks of an attribute run and their results are collected, except that a failed mandatory check skips the others (a length or a range of an empty value says nothing useful). The field displays its first error and all of its warnings. Model checks report at a field only once it is revealed - after its value was changed within the edit (by the user, or by a value listener reacting to an input), or after an attempt to save; the checks of a composition edited in rows (an `<attribute-table>`, an own presentation on `RowSetEditor`) report once a row was added or removed (`RowSetEditSession#addRow`, `#removeRows`) - so a create form does not open covered with "mandatory" errors, and a field that takes over a value stored by someone else does not report it; an input the field cannot parse (a number field holding text) is reported at once.

**Only errors block saving.** `<store-form-state/>` (and the form's own save) runs every check once more - a check consulting stored data, such as `<unique/>`, may have a different outcome since the value was entered - reveals all fields and stores nothing while an error remains; warnings never prevent saving. Save and every other command storing the form state stay enabled in edit mode while the form displays errors: a click on them is what names the errors. After the refusal, the focus is in the first field of the form that shows an error and is visible, scrolled into view - also when the button sits in a toolbar or a dialog footer outside the form, since the refusal names the form (`ValidationErrors.refusal(title, errors, scope)`); a form behind a modal dialog gets the focus once the dialog has closed. A field on a tab that is not shown, or in a table row that is not being edited, is named in the list only. A command that must not be offered while the form displays an error states the executability rule `<form-valid/>` (`FormValid`), which disables it.

Both the refused save and a command disabled by `<form-valid/>` name the errors (`FormControl#visibleErrorDetails()`, collected from `FormParticipant#visibleErrors()`): the refusal lists them below its message, the tooltip of the disabled button one per line. An error of a field is named by the field's label ("Name: ..."), an error of a cell of a row-editing table by its row and column ("Row 2, Name: ..." - a row is named by its label, a row without one by its position), an error of the row set as a whole by its attribute. Only the errors that refuse the save are named, and a long list names the first ten and the number of the others. OK of the dialog editing the parts of a composition names the problems of the parts the same way when it is refused, including an attribute of a part that no column shows. A `<config-form-valid/>` command names the errors of the fields of its configuration forms.

No command gets the rule implicitly; a command states it in its `<executability>`, like Next of a wizard step:

```xml
<button appearance="primary">
	<action class="com.top_logic.layout.view.command.GenericViewCommand">
		<label>
			<en>Next</en>
			<de>Weiter</de>
		</label>
		<executability>
			<wizard-has-next/>
			<form-valid/>
		</executability>
		<store-form-state/>
		<wizard-next/>
	</action>
</button>
```

The rule counts only errors on display: an error the user cannot see yet leaves the command enabled, and the attempt to execute it is what reveals the error.

**A value without an object.** A `<value-input mandatory="true">` reports a missing value without a form: its field is marked mandatory and shows the message of the mandatory check (`MandatoryConstraintCheck`) once the user empties it (not when the channel is emptied from elsewhere, e.g. by the submit command), and its `<on-submit>` command does not run on the empty value (see [view-owned values](doc:view-layer/basics)). A `<value-count max="..."/>` among the `<annotations>` of a `<value-input multiple="true">` is checked the same way: more values than the maximum make the field invalid, with the message of the value count check, and its `<on-submit>` command does not run on them. The other constraints - `<constraints>`, `<size-constraint>`, `<value-range>` - are checks over an object and need a `<form>` over one.

**A field the object does not have is hidden.** A `<field attribute="x"/>` whose attribute the type of the displayed object lacks - a form over a selection that may hold objects of several types - is not displayed, label included, and appears again when an object with that attribute is displayed. A field is equally hidden while the form displays no object or a deleted one, and when the attribute is hidden by its visibility annotation.

**A new object shows its create visibility.** While the form displays a new object that is not stored yet - the transient draft of a create dialog (`<create-transient>`) or an edit overlay of it - a field follows the `<create-visibility>` of its attribute instead of its `<visibility>` (hidden, read-only, editable, mandatory; without a create visibility the visibility applies), as in the classic user interface: an attribute that is `read-only` but `<create-visibility value="editable"/>` is entered in the create dialog and read-only once stored. A `<dynamic-visibility>` of the attribute takes precedence over both (`AttributeFieldControl`).

**A form demands only values the user can enter.** What decides the mandatory mark of the field decides the mandatory check of the form (`FormValidationModel`). No value is demanded for a mandatory attribute

- that is computed (`TLStructuredTypePart.isDerived`), whether the form displays it or not; its other checks, such as a size or a constraint, apply to the computed value as usual,
- that is displayed `read-only` or `hidden` on the object by its visibility (`DynamicVisibility.isMandatory`),
- that the user has no right to read or to write on the object (`AttributeModeTracker.isInputPermitted`); a value whose right the user gets while the form is edited is demanded from then on,
- that the view displays read-only only: by a `<field readonly="true"/>`, a column with `readonly="true"` or a `can-update` that refuses the row, or in a table or a part of the form that is not edited. One editable display of the attribute is enough for the value to be demanded.

An attribute that the form does not display at all, but that the user may write, stays demanded. An attribute with `<visibility value="mandatory"/>` needs a value although the model does not require one. The same holds for the rows of a table, with or without a form, and for the dialog of a cell. The check of the model at commit stays in every case: such a mandatory attribute must be set otherwise, for example by a [change handler](doc:model/change-handlers), or saving the object is refused with a message naming the attribute.

**An error at a value the user may not read is not described.** If such a value violates a check - a size, a range, a constraint of the application -, the change is refused all the same, by the dialog of a cell and by the commit. The message only tells that a rule is violated at an object or a value the user is not allowed to see; it names neither the attribute, nor its value or limits. The complete message of the commit is in the log. An object that the user may not discover, such as the other object of a `<unique>` conflict, is masked in the message.

A control of its own that displays attributes in a form tells the form so with `FormParticipant.display(...)`, a presentation of edited rows with `RowSetEditor.Presentation.display(...)`.

### The maximum number of values

The model annotation `<value-count max="3"/>` (`TLValueCount`) limits the number of values of a
multi-valued attribute of any type - files, references, a list of texts. Without `max`, the number
is not limited. It is enforced three times:

- **When saving.** The `ModelService` checks it on every commit, whatever user interface or script
  changes the object: an object whose attribute holds more values is refused with "Too many values.
  At most 3 values are allowed, actual: 4." (`ValueCountConstraintCheck`,
  `ModelService.addChecks(...)`).
- **At the field.** In a `<form>`, the field holding more values is invalid with the same message
  (see [validation](#validation)), as is a `<value-input multiple="true">` stating the annotation
  among its `<annotations>`.
- **When adding.** The field description carries the maximum (`FieldSpec.getMaxCount()`), and every
  control adding values offers no further value once the field holds the maximum: the file chips
  hide their add button, the list of values its add button, the image field its button "Add image",
  the dashed tile of its editor and dropping on its stage; removing a value offers adding again. Values added at once - the files of one upload or one drop -
  are taken all or none (`ValueCountLimit`): an addition beyond the room left is refused as a whole
  with a message naming the maximum, the number of added values and the room left ("Nothing was
  added: at most 3 values are allowed. 2 selected, room for 1."). The file chips and the image field
  show it under the field, where they report a failed upload; the list of values shows it as a
  message of the window.

```xml
<reference name="reviewers"
	kind="forwards"
	multiple="true"
	type="tl.accounts:Person"
>
	<annotations>
		<value-count max="3"/>
	</annotations>
</reference>
```

## Normalizing an entered value

An attribute annotated with `<value-normalizer>` (`TLValueNormalizer`) brings an entered value into its canonical form before it reaches the form's overlay: a code is trimmed, a rule is printed in its canonical notation. The annotation lists normalizers, applied in the given order, each one to the result of the one before. The field shows the canonical form once the input is left. A value a normalizer cannot canonicalize - a rule text that does not parse - stays as it was typed, and the constraints of the attribute report it.

```xml
<property name="code"
	type="tl.core:String"
>
	<annotations>
		<value-normalizer>
			<trim/>
			<upper-case/>
		</value-normalizer>
	</annotations>
</property>
```

The built-in normalizers (`com.top_logic.model.normalize`) rewrite a text:

| Tag | Result |
|---|---|
| `<trim/>` | the text without white space at its beginning and end |
| `<collapse-whitespace/>` | the trimmed text, each inner run of white space (line breaks and tabs included) replaced by one space |
| `<lower-case/>`, `<upper-case/>` | the text in lower / upper case, independent of the user's language |
| `<empty-to-null/>` | no value for an empty text; after `<trim/>`, a blank entry is stored as no value |

A value that is not a text - a number, a date, an object, no value - is kept. The values of a multiple attribute are normalized one by one: a list stays a list in its order, a set stays a set, and an element normalized to no value stays in the collection as `null`.

Any other normalization is a script, one entry of the list like the built-ins:

```xml
<value-normalizer>
	<normalizer normalize="obj -> attribute -> value -> $value.trim()"/>
</value-normalizer>
```

The script implements `ValueNormalizer` (see [script properties](doc:tl-script-properties)). It receives the form's overlay of the edited object as `obj`, the attribute and the entered value, so it reads the values entered for the other attributes, not the stored ones. Only a value the user enters is normalized: the stored value is shown as it is, even if it is not in canonical form.

A `<value-input>` declares the normalizers in its own `<annotations>`; a script receives `null` as `obj` and as `attribute`, since the input is bound to no object.

A text or password field with a normalizer sends its value when the input is left, not while the user types: a canonical form sent back mid-typing would replace what is being typed (a number field always does so).

A normalizer written in Java implements `ValueNormalizer`; it receives the edited object and the attribute (both `null` for a `<value-input>`) and returns the value unchanged when it cannot canonicalize it, instead of throwing. A text normalizer extends `TextNormalizer`, which handles non-text values and collections.

## Saving with an action chain

A `<form>` offers Edit, Save and Cancel in the toolbar of the enclosing panel by itself. Edit starts the edit session and puts the cursor into the first input field of the form, so that the user types right away (`FormControl.executeEdit()`); in a form whose fields start with a row-editing table, that is the first editor of the selected row (see [editing rows in a form](doc:view-layer/tables#in-a-form-saved-with-the-form)). Save stores the input if there is any and ends the edit session (`FormControl.executeSave()`), Cancel drops the input and ends it (`FormControl.executeCancel()`). `<edit-action>`, `<save-action>` and `<cancel-action>` replace what the three buttons do with an action chain, written like the actions of a `<generic-command>` (see [commands](doc:view-layer/commands#a-command-is-a-chain-of-actions-over-named-arguments)). The chain runs in the form's context without arguments; `<read-form-object/>` results in the object the form displays, and `<store-form-state/>` in the object it stored, which their follow-up actions in `<with-result>` see (see [actions with a result](doc:view-layer/commands#actions-with-a-result-with-result)). Save stays enabled while the form displays an error and refuses to store it, see [validation](#validation).

Four actions work on the edit session of the form they run in:

- `<store-form-state/>` (`StoreFormStateAction`) checks the input, reveals every error and aborts the chain while one remains; otherwise it stores the input and results in the stored object. The edit session goes on; once the transaction is committed, it holds no unsaved changes any more. Inside a `<with-transaction>`, the storing joins that transaction, and the scripts of its `<with-result>` and after it in the same `<with-transaction>` are committed together with the stored values - or not at all. Until that commit, the form holds its input as unsaved changes.
- `<leave-edit-mode/>` (`LeaveEditModeAction`) ends the edit session without storing or dropping anything. A form that still holds unsaved changes refuses: the chain aborts and the form stays in edit mode with its input.
- `<discard-form-state/>` (`DiscardFormStateAction`) drops the input and ends the edit session.
- `<enter-edit-mode/>` (`EnterEditModeAction`) starts the edit session like the form's own Edit button: it locks the object and is subject to the edit permission: the `edit-operation` of the form on the object (`Write` by default, see [the operation check of a command](doc:view-layer/access-control#operations-on-objects-operation)) and the rules of `<edit-executability>`. A form that shows no object, or whose permission refuses, aborts the chain, so no later action runs on a form that cannot be edited. The action brings the edit permission as its own rule, so a command running it is hidden or disabled like the form's own Edit button. A form already in edit mode keeps its session.

A save that post-processes the stored values stores them and runs its script over the stored object in one transaction, and leaves the edit mode after it:

```xml
<form input="ticket">
	<save-action>
		<with-transaction>
			<store-form-state>
				<with-result as="ticket">
					<execute-script function="... $ticket ..."/>
				</with-result>
			</store-form-state>
		</with-transaction>
		<leave-edit-mode/>
	</save-action>
	...
</form>
```

An `<edit-action>` decides what Edit does - where the cursor goes, for instance. The chain starts the edit session itself with `<enter-edit-mode/>`, which leaves the focus alone, and names the element taking it in a `<focus>` (see [moving the keyboard focus](doc:view-layer/commands#moving-the-keyboard-focus-focus)); a `<field>` is such an element once it has an `id`. The currencies of the React demo put the cursor into the exchange factor, the value an edit usually changes, instead of the name (`currencies.view.xml`):

```xml
<form input="currency">
	<edit-action>
		<enter-edit-mode/>
		<focus element="currencyFactor"/>
	</edit-action>
	<field attribute="name"/>
	<field id="currencyFactor" attribute="factor"/>
	...
</form>
```

The Edit button is offered as without the chain: it follows the `edit-operation` and the `<edit-executability>` rules of the form. A form that enters edit mode without a click on Edit - with `initial-edit-mode="true"`, through its `editMode` channel, or by the `<enter-edit-mode/>` of another command - does not move the focus; such a command adds a `<focus>` naming the form.

**The input counts as saved when the transaction is committed.** Storing leaves the edit session as the user filled it: the fields, the fields of a referenced object (`<object-fields>`) and the changed and new rows of the tables of the form keep their input, and the form reports it as unsaved changes until the outermost transaction is committed (`FormControl.executeStoreState()`). When the commit fails - the form's own, or the one of the enclosing `<with-transaction>`, because a later action of the chain failed or the model refused the change at commit, a value check of an attribute the form does not show, say - the form therefore stays in edit mode with everything the user entered. Saving again tries the commit again and reports the same error while its cause persists; once the cause is gone, it stores every change once. Cancel and leaving the form ask about the unsaved changes.

The order of a save chain follows from that: `<with-transaction>` ... `</with-transaction>`, then `<leave-edit-mode/>`. `<leave-edit-mode/>` belongs outside the `<with-transaction>`: inside it, the commit is still ahead, so the form holds unsaved changes and refuses to leave the edit mode. Like `<enter-edit-mode/>` and `<discard-form-state/>`, it changes the state of the view, so placing it inside the transaction is reported as a configuration error (see [transactions](doc:view-layer/commands#transactions-with-transaction)). After it, a failed commit aborts the chain before the form leaves edit mode, so the form stays in edit mode.

The actions find the form only where the form runs them: in its `<edit-action>`, `<save-action>` and `<cancel-action>`, and in the commands of its own `<commands>`. A command in the `<commands>` of a surrounding `<panel>` runs outside the form, and the four actions have no effect there. A form with `mode-switch="false"` offers no Edit, Save and Cancel of its own, so its `<commands>` can provide them with these actions. The form publishes its mode on the channel named by `editMode`, and the commands decide on it whether they are shown. The tickets demo derives the ticket in view mode and in edit mode from that channel and hides each command while its main argument is empty:

```xml
<channels>
	<channel name="ticket"/>
	<channel name="ticketEditMode"/>
	<derived-channel name="viewedTicket"
		expr="if($editing == true, null, $ticket)"
		inputs="ticket, ticketEditMode as editing"
	/>
	<derived-channel name="editedTicket"
		expr="if($editing == true, $ticket, null)"
		inputs="ticket, ticketEditMode as editing"
	/>
</channels>
...
<form editMode="ticketEditMode" input="ticket" mode-switch="false">
	<field attribute="name"/>
	<commands>
		<generic-command inputs="viewedTicket" placement="TOOLBAR">
			<label><en>Edit</en></label>
			<executability><null-input-hidden/></executability>
			<enter-edit-mode/>
		</generic-command>
		<generic-command inputs="editedTicket as ticket" placement="TOOLBAR">
			<label><en>Save</en></label>
			<executability><null-input-hidden/></executability>
			<with-transaction>
				<store-form-state/>
				<execute-script function="... $ticket ..."/>
			</with-transaction>
			<leave-edit-mode/>
		</generic-command>
		<generic-command inputs="editedTicket" placement="TOOLBAR">
			<label><en>Cancel</en></label>
			<executability><null-input-hidden/></executability>
			<discard-form-state/>
		</generic-command>
	</commands>
</form>
```

A command of the form's `<commands>` that stores the form state stays enabled while the form displays an error and refuses to store it; only a command stating `<form-valid/>` is disabled then (see [validation](#validation)).

## The commit message of a form

Saving a `<form>` commits its changes with the message "Updated object: {0}", filled with the label of the stored object. `<commitMessage>` replaces it with a message of the application, as it does for `<delete-object>`, `<persist-transient>` and `<with-transaction>`:

```xml
<form input="ticket">
	<commitMessage>
		<en>Ticket changed: {0}</en>
		<de>Ticket geändert: {0}</de>
	</commitMessage>
	<field attribute="name"/>
</form>
```

`{0}` is the label the object has before the change, so renaming an object names it as the user found it.

- The message applies to the Save button, to saving the form when the user leaves it with unsaved changes, and to a `<store-form-state/>` that runs outside of a transaction.
- Within a `<with-transaction>`, all changes are committed at once with the `<commitMessage>` of that transaction; the message of the form is not used. A save chain storing the form state in a transaction therefore states its message there.
- Objects edited in the form along with its object, such as the one of an `<object-fields>`, are committed together with it, under the one message naming the form's object. Only where the form's object is a new, transient one, the form commits nothing for it; a stored object edited along is then committed on its own, with the message of the form filled with the label of that object.

## Fields of a referenced object

`<object-fields attribute="...">` inside a `<form>` displays fields of the object a single-valued reference of the form's object points to, and edits it in the edit mode of the form. Its content is what a form contains - `<field>`, `<group>`, `<fields>` - but the fields display attributes of the referenced object. The reference may be a forward or a backward reference:

```xml
<form input="selectedContact">
	<field attribute="firstname"/>
	<field attribute="name"/>
	<object-fields attribute="account">
		<group label="Login">
			<field attribute="name"/>
			<field attribute="locale"/>
			<field attribute="groups"/>
		</group>
	</object-fields>
</form>
```

The referenced object is part of the form's edit session (`ObjectFieldsControl`, a `FormParticipant`): a change of either object makes the form dirty and asks before an object switch, a validation error of either object refuses the save, Cancel discards the changes of both, and Save stores both in one transaction, after checking the write rights of all changes. Its overlay is registered in the form's validation model, so a constraint or a dynamic visibility of one object that navigates to the other sees the values entered for it.

The element follows the display mode of the reference on the form's object: a reference that is hidden (by its visibility, on creation, by a `dynamic-visibility`, or because the user may not read it) displays nothing, one that is read-only by its visibility - or an element with `readonly="true"` - displays the referenced object without editing it. That the reference itself cannot be changed - a backward reference, or one the user may not write - does not make the referenced object read-only: the element edits the referenced object, it does not replace it; the rights on its attributes apply to its fields as usual.

Without a referenced object, the element displays nothing. It follows the reference: when the form displays another object, or when a command outside the edit mode creates or deletes the referenced object (it observes the objects of the reference's target type), the fields are bound to the new object. What happens during the edit is described in [which object the fields show](#which-object-the-fields-show). An `<attribute-table>` inside `<object-fields>` - and the `<field>` of a composition, which is the table of its parts - lists the parts of the referenced object; the parts added, changed and removed there are saved with the form.

### Which object the fields show

While the form is edited, the reference may get another value: the user selects another object in the field of the reference in the same form, a value listener writes it, or a commit changes it. Two rules decide what the fields show:

- **Without input in the fields, they follow at once**, at the end of the interaction that changed the reference: they show and edit the new object, also one created in the form that is not stored yet, and nothing if the reference is empty. An object is shown if the user may discover it, and each field checks the right on its own attribute, no matter whether the reference is stored or only entered. So Save changes nothing about what is displayed.
- **With input in the fields, the edited object stays**, without a question. Save stores the input together with the new reference, and the fields then show the new object. When the input is taken back before - the user restores the old values, or a table in the fields drops its new rows -, the fields follow then. Selecting the first object again changes nothing.

Input in a further `<object-fields>` nested in the fields counts as well. If the edited object is deleted meanwhile, its input is lost, and the user is told once.

### Fields of a computed object

With `object` instead of `attribute`, the element displays an object the form's object has no reference to: a TL-Script expression computes it from the channels in `inputs`. One form thereby edits, checks and saves several independent objects:

```xml
<form input="selection">
	<field attribute="name"/>
	<object-fields
		inputs="settings"
		object="$settings"
	>
		<field attribute="icon"/>
	</object-fields>
</form>
```

- Exactly one of `attribute` and `object` is given, `inputs` only together with `object`; anything else is a configuration error. The expression yields a single object, or nothing, which displays nothing.
- There is no reference whose visibility would apply: the object is displayed if the user may discover and read it, and edited unless `readonly="true"` is set. The rights on its attributes apply to its fields.
- The object is computed again when an input changes, and when a commit changes something the expression read. While the fields hold unsaved input, the form asks before one of the `inputs` is written, as before a switch of its own object. Where nobody can be asked - a commit changed the result - the edited object stays until its input is saved or discarded.
- The computed object is locked for the edit together with the object of the form, each with a lock handler of its own from the `<lockHandler>` of the form. If one of them is locked by someone else, the edit does not start and nothing stays locked.
- When the object changes during the edit, the new object is locked and then the old one released, unless another place in the form still edits it. If someone else has locked the new object, it is displayed read-only, the user is told once, and the rest of the form stays in edit mode; the lock is tried again when the object changes again, and with the next edit.
- Not locked is an object that is only displayed (`readonly="true"`), one that is not stored yet, and one of which the user may change nothing. All attributes of its type count for that, not only the displayed ones. If the user may write none of them, the object is still locked for a part (an object in one of its compositions) the user may change in the content of the element: in a nested `<object-fields attribute>`, or in a table whose rows are computed. A part that is not displayed, or displayed read-only, does not count. When the right appears or disappears during the edit, the lock follows.
- An object shown several times is locked once. Where the lock strategy of the application locks two of the objects partly together, only what is missing is locked for the second one. The object of a reference (`attribute`) is edited under the lock of the object referring to it.
- In the dialog a table cell opens for an attribute with an [`<attribute-view>`](#the-view-of-an-attribute-attribute-view), the computed object is locked when the dialog opens, and stays locked until the form of the table is saved or cancelled, however the dialog is closed. If someone else has locked it, the dialog opens with its fields read-only, and the user is told. In a table [saving its rows one by one](doc:view-layer/tables#without-a-form-row-by-row), it stays locked until the row is saved or discarded, or until the dialog is closed without having changed the row.

The page *Several objects in a form* of `com.top_logic.demo.react` (`WEB-INF/views/demo/courses-demo.view.xml`) edits a course together with the booking rules of all courses and with its trainer.

### The same object in several places

All editors of a form edit an object through one buffer. Two `<object-fields>` displaying the same object, or one displaying an object that is also a row of an `<attribute-table>` in the form, show each other's input at once, and the object is stored once. An `<object-fields>` whose object is the object of the form itself edits the buffer of the form, and so does an `<attribute-table>` listing the object of the form as a row.

An `<object-fields>` that does not edit its object - with `readonly="true"`, or for a read-only reference - shows what is entered for the object elsewhere in the same form. Its fields stay read-only, and the rights on the attributes apply to them as usual.

## Derived fields

A `<field>` of a derived attribute - one computed by a `<storage-algorithm>`, such as a `<query>` - follows the values entered in the form. While the form is edited, the field computes the attribute over the form's edits instead of the stored values, and computes it again when a field it reads changes. This holds through a chain of derived attributes as well: a `headline` reading a derived `statusLabel` that reads the `status` reference changes as soon as another status is selected, before anything is saved. A derived field is never dirty - it holds no input of its own and is not stored - but it announces each change of its value, so whatever depends on it follows in turn.

A derived field follows everything its computation reads, in view mode and in edit mode, on whatever object:

- **Inputs**: a value entered in another field of the form, in a field of a [referenced object](#fields-of-a-referenced-object), or in a row of a table of the form - also a row added or removed there.
- **Commits**: a change of one of the read attributes that someone else stores, or that is stored elsewhere in the same window. The demo's `latestComment` of a ticket is computed from `Ticket#comments` and the content of the last of them: a comment that is edited and saved in a form of its own changes the field in the form of the ticket beside it.
- **Rights**: a commit may give or take the right to see a value. The form checks the rights after each commit, whatever object was changed: a field the user may no longer read disappears, and an object the user may no longer see is displayed by its placeholder.
- **Labels**: a field displaying objects - a dropdown, or the preview of a value edited in a dialog - shows the name entered for an object elsewhere in the form, and sorts the objects of an unordered reference by it.

Only values that change are sent to the client, and a computation runs again only if a value it has read has changed.

The same holds for whatever a form computes for its fields, see the scripts below, and for a table edited in the form: a read-only cell, the CSS class and the color role of a row or a cell, and the subtotals and the value in the header row of a group follow the inputs in all rows, while the inputs of the row being edited stay as they are.

An update of a derived field is no input of the user: it neither reveals a validation error nor marks the field as changed. An input of the user stays when someone else stores another value, as long as the user may still write the attribute.

A derived attribute may also be implemented in Java, by a storage derived from `AbstractDerivedStorage` configured as `<storage-algorithm><implementation class="..."/></storage-algorithm>`. In a form, the storage is called with the edited object itself, not with the form's overlay, so it may cast it to the generated interface and use the generated getters; its reads are traced and redirected to the form's edits all the same. The demo's `HeadlineStorage` computes the `headline` of a ticket from `getName()` and `getStatusLabel()`, the latter a derived attribute computed by a script, so selecting another status changes the headline through both kinds of derived attributes.

The same applies to every script a form evaluates for an object it edits: a `dynamic-visibility` mode selector, an options expression, a constraint check. Each records the attributes it reads (directly or through derived attributes), reads their entered values and is evaluated again when one of them changes, so a field appears, disappears or changes its options while the user is still typing:

```xml
<property name="resolution"
	type="tl.core:String"
>
	<annotations>
		<dynamic-visibility mode-selector="t -> attribute -> editMode -> if(demoTicketsIsClosed($t), if($editMode, 'editable', 'read-only'), 'hidden')"/>
	</annotations>
</property>
```

A TL-Script function implemented in Java, such as `demoTicketsIsClosed` above, takes part in this without any cooperation: it reads the attributes of its arguments through `tValue(...)`, `tValueByName(...)` or generated getters like any other Java code. The form evaluates its scripts in a `TracingScope`, which reports every attribute read made on the evaluating thread as a dependency and answers it from the values entered in the form. In edit mode, the function receives the form's overlay of an object, so it declares its parameter as `TLObject` rather than a generated interface.

A value may also stand for HTML it computes for its object: a `tl.model.search:Macro` attribute
holds an expression, a `tl.model.search:Report` attribute a template, and the field shows what they
produce for the object of the form, not the expression or the template. The value is the same for
every object, and it does not change when another attribute of the object does, so the field
cannot follow the object through the value. The input control of such a value learns the object
from the owner of its field description (`FieldSpec#getOwner()`) when it is created, and later
through `OwnerDependentDisplay#ownerChanged(Object)`: the field calls it after the form switched to
another object, after a stored change of the displayed object, and after a change stored to the
object while it is edited. The control displays the value again for that object; a control
composed of others - the deck of a report showing its editor or its HTML, the list of the values of
a multi-valued field - hands the object on to them. An input control of an application whose
display depends on the object implements the interface in the same way; a provider's preview text
and empty check are computed per call from the owner of the description they are given.

## Fields with a fallback

An attribute with a `<fallback-storage>` (any storage implementing `StorageWithFallback`) inherits its value from another attribute until a value is entered for it. Its `<field>` edits only the entered (explicit) value: an empty field stores nothing, and the inherited value applies. While the field is empty, the input shows the inherited value the way it shows a value of its own - a text or number as placeholder, a select (single or multiple, of classifiers or objects) in place of its "choose" text, a date as greyed hint beside the input, a slider with its handle greyed at the inherited value, a formatted text or code editor as placeholder in the editor. A boolean field is tri-state: its third state stands for "no explicit value" and describes the inherited value in its tooltip; a group of radio buttons labels its "none" option with the inherited value.

The storage attribute must be able to hold "no value". A `tl.core:Boolean` cannot: it reads an empty value as `false`. Give an attribute of type `tl.core:Boolean` a storage attribute of type `tl.core:Tristate`, and a fallback attribute of type `tl.core:Boolean`. With a storage attribute that is never empty, each stored object has an explicit value: the field shows no inherited value and offers no reset, and the log names the attribute when the model is loaded.

The inherited value follows the form: it is computed over the values entered there and recomputed when an attribute it reads changes, also through a derived fallback attribute. While an explicit value is entered, the field offers a reset button beside the input, which removes the explicit value - also for an input that has no empty state of its own, like a checkbox or a slider. It takes the place of the clear button an input has otherwise, since emptying the input does the same. The container of the field carries the `css-explicit` or `css-fallback` class of the storage. A field that is not editable shows the value in force, explicit or inherited.

A mandatory attribute that inherits a value is not missing one: the form is saved without an explicit value. Only when there is nothing to inherit either, the empty field is an error.

The input of a cell in a [table editing its rows](doc:view-layer/tables#editing-rows-in-a-form-or-row-by-row) - also of a tree table, an `<attribute-table>`, a composition edited in a dialog - and of a parameter of a scripted column filter shows the inherited value and offers the reset in the same way. An input built in Java around an `AttributeFieldModel`, outside of `<field>` and the tables, gets this with `FallbackPlaceholder.display(model, input, chrome)`; an input control of its own shows the inherited value by implementing `InheritedValueDisplay`.

Outside of a form, the value of the attribute is the explicit value or, without one, the inherited value. A reference with a `<fallback-storage>` is navigated backwards through both: `referers()` finds the objects whose explicit value contains the object and the objects without explicit value whose fallback value contains it. A role rule navigating such a reference is recomputed when the storage attribute or the fallback attribute changes, see [role sources](doc:access-configuration#role-sources-which-roles-a-user-holds-on-an-object).

An object created in a form, a copy, an export with its import and a reverted deletion keep an inherited value inherited: only the explicit value is transferred. Java code that transfers all attributes of an object to another one does the same with `StorageWithFallback.getStoredValue(object, part)` instead of `object.tValue(part)`.

The demo ticket has a `publicStatus`, a status selected from the ticket states whose fallback is the `status` of the ticket:

```xml
<reference name="publicStatus"
	kind="forwards"
	type="TicketStatus"
>
	<annotations>
		<storage-algorithm>
			<fallback-storage
				fallback-attribute="status"
				storage-attribute="customPublicStatus"
			/>
		</storage-algorithm>
	</annotations>
</reference>
```

## The CSS class of a field

The container of a `<field>` - its label and its input - carries up to three kinds of CSS class, side by side and in this order:

1. the `css-class` of the `<field>` in the view ([styling a single element](doc:view-layer/basics#styling-a-single-element-css-class)),
2. the class the model annotates to the attribute with `<css-class>` (`TLCssClass`): its static class (`value`), then the class its algorithm (`dynamic-css-class`, a `CssClassProvider` such as `<cell-class-by-expression>`) computes for the displayed object and the value of the attribute,
3. the class marking the state of the value of a [field with a fallback](#fields-with-a-fallback) (`css-explicit` / `css-fallback`).

The annotation is the one of the attribute itself, of the attribute it overrides, or of the type of its values. The cells of a table column of the same attribute carry the same classes, see [the classes of a cell](doc:view-layer/tables#row-and-cell-roles-marking-rows-and-cells-by-their-data). The classes have no meaning in the theme; the application styles them in its own stylesheet.

```xml
<property name="amount" type="tl.core:Double">
	<annotations>
		<css-class>
			<cell-class-by-expression css-classes="value -> $value > 50 ? 'tlDemoAmountHigh' : null"/>
		</css-class>
	</annotations>
</property>
```

The computed class follows what the form shows. It is computed from the object the form displays - while the form is edited, from the values entered so far - and computed again

- when a value is entered in the field,
- when another attribute of the object changes in the form, by its field or by a value listener, since the algorithm may read any value of the object (the second argument of `<cell-class-by-expression>` is the object),
- when the form displays another object, switches between view and edit mode, or the displayed object is changed elsewhere.

So the field takes the class of an entered value before it is saved, and drops it when the edit is cancelled.

`AttributeFieldControl` computes the class with `AnnotationCssClassProvider.forAttribute(…)`, the function the table column of the attribute uses as well, and hands it to the container as `ReactFormFieldChromeControl#setAttributeCssClass(String)`; the view's class is `setCssClass(String)`, the state class `setStateCssClass(String)`.

## Fields of a type known at runtime

A view embedded into a `<form>` - a `<dynamic-view>` or a `<view-ref>` among the form's content -
shares the form: its `<field>`s edit the form's object, and `<store-form-state>` in its commands
stores the form. A form whose fields depend on the type of its object, a creation form for a type
chosen in the same dialog say, embeds them with `viewFields(type)`, a view with a `<fields>` grid
holding a `<field>` for each attribute of the type, the inherited ones first (from the root type
down, each type's own attributes in declaration order); an attribute the model hides
(`<visibility value="hidden"/>`) gets no field, as it gets no column in a table
(`FieldElement.writeFields` writes the same fields into a view built as XML text). The optional
argument `without` leaves out the attributes a generalization and its own generalizations declare,
e.g. the attributes of a framework type an application type extends:
``viewFields($type, without: `my.module:FrameworkBase`)``. An attribute the application type
declares anew (an override) keeps its field.

A form embedding the fields:

```xml
<channels>
	<channel name="type"/>
	<derived-channel name="draft" inputs="type" expr="$type == null ? null : new($type, transient: true)"/>
</channels>
<form initial-edit-mode="true" input="draft" mode-switch="false">
	<dynamic-view inputs="type" view="$type == null ? null : viewFields($type)"/>
	<commands>
		<generic-command inputs="draft" placement="BUTTON_BAR">
			<store-form-state/>
			...
		</generic-command>
	</commands>
</form>
```

The validation of the form covers the constraints of the object's type as always, so a mandatory
attribute stops `<store-form-state>` with the error at its field. The dynamic view keeps its fields
as long as the type stays the same.

## Fields matching the type of the object: `<type-fields/>`

A form showing objects of several types - the detail of a list holding objects of different
subtypes, say - needs no `<switch>` with a case per type. `<type-fields/>` inside the `<form>`
shows the fields matching the type of the form's object:

- If the type of the object or one of its generalizations names a view file with the model
  annotation `<form-view view="..."/>` (`TLFormView`), that view is embedded; the most specific
  annotated type wins. The path is relative to `/WEB-INF/views/`, as for `<view-ref>`. The view is
  an ordinary view with `<fields>`, `<field>`, panels and so on; its fields edit the object of the
  form, and the form's commands save them.
- Otherwise, a field is shown for each attribute of the type, the inherited ones first, as
  `viewFields(type)` writes them.

```xml
<form input="item">
	<field attribute="name"/>
	<type-fields/>
</form>
```

```xml
<class name="Article">
	<annotations>
		<form-view view="forms/article.view.xml"/>
	</annotations>
	...
</class>
```

When the form shows an object of another type, the content is built anew; for another object of the
same type it stays and its fields show the new object. Without an object, nothing is shown. The
fields of the view reach the object through the form; elements reading channels get it through
`self-channel`, see [the object in a channel of the view](#the-object-in-a-channel-of-the-view-self-channel). As the
example shows, `<type-fields/>` can be combined with other content of the form, e.g. a fixed head
above it. A `<form-view>` naming a view file that cannot be loaded shows the placeholder of a view
that cannot be loaded, as `<view-ref>` does. Outside a `<form>`, `<type-fields/>` is a configuration
error, as `<field>` is.

Demo: *Views on the model*, tab *Form of the type* (`views/demo/model-views/form-of-type.view.xml`
in `com.top_logic.demo.react`) - a catalog of books (no form view, a field for each attribute) and
articles (the grouped view `demo/type-fields/article.view.xml` their type names with `<form-view>`);
the create dialog uses `<type-fields/>` as well.

## The view of an attribute: `<attribute-view>`

How the value of an attribute is displayed and edited is decided by its type: an input for a
primitive value, a selection for a reference, a table of the parts for a composition. An attribute
whose value is better edited another way - a composition by a table with chosen columns, a
reference by a selection beside an explanation, a value together with other attributes of the
object - names a view file with the model annotation `<attribute-view view="..."/>` (`TLAttributeView`).
The annotation is allowed on every attribute: a property, a reference or a composition, with one
value or many. The path is relative to `/WEB-INF/views/`, as for `<view-ref>`.

```xml
<reference name="stops" composite="true" multiple="true" ordered="true" type="TripStop">
	<annotations>
		<attribute-view view="demo/attribute-view/trip-stops.view.xml"/>
	</annotations>
</reference>
```

```xml
<view>
	<attribute-table attribute="stops">
		<columns>
			<column attribute="place"/>
			<column attribute="arrival"/>
			<column attribute="nights"/>
		</columns>
	</attribute-table>
</view>
```

Unlike the `<form-view>` of a type, which is the form of one object of that type, the attribute view
belongs to the attribute: it shows the value of the attribute on the object holding it. It is an
ordinary view whose content - `<field>`, `<attribute-table>`, `<object-fields>`, elements of the
application - edits that object, and it is used wherever the attribute is shown as a field:

- **In a form**, a `<field attribute="..."/>` of the attribute - written out, or generated by
  `<type-fields/>` and `viewFields(type)` - embeds the view in place of the input
  (`AttributeViewControl`). Its content edits the object of the form in the edit of the form: the
  commands of the form save and cancel it. When the form shows an object of another type, the field
  shows the view or the input, whichever the attribute of that type asks for.
- **In a cell of a table**, the attribute shows a preview of its value and a button opening the
  view in a dialog, see [columns of an attribute with an attribute view](doc:view-layer/tables#without-a-form-row-by-row).
  The optional `width` and `height` of the annotation are the size of that dialog in pixels.

**A composition without attribute view is the table of its parts.** Its `<field>` - written out, or
generated by `<type-fields/>` and `viewFields(type)` - shows the table a
`<attribute-table attribute="..."/>` without `<columns>` shows: the default columns of the
composition, with the commands adding and removing parts (`AttributeTableElement#forAttribute`), and
the remaining attributes in its column selection, see
[default and offered columns](doc:view-layer/tables#column-declarations).
The table stands in place of the field, titled with the label of the composition (or the `label`
of the `<field>`) in its own title bar, which holds the commands of its toolbar and the explanation
of the composition as an info icon - the look of an `<attribute-table>`. `frame="false"` drops the
title; the toolbar stays. It follows the display mode of the composition like every field: editable while the form
is edited, read-only by the visibility of the composition, the rights of the user, a
`<field readonly="true">` or the view mode of the form, nothing for a hidden composition. The rows
of an `ordered` composition stand in their stored order and are moved by dragging them or with
Alt + Up / Down while the form is edited; those of any other one are sorted by the `<sort-columns>`
of the composition or of the type of its parts, else by their labels, in view and in edit mode
alike; while the form is edited, every row keeps its place and an added row follows at the end. A
sort of the table by its columns goes before this order, see
[the table of an attribute](doc:view-layer/tables#the-table-of-an-attribute-attribute-table). A
single-valued composition is the same table with at most one row: once it holds a part, it offers
no further one. While the form is edited, *Copy* on a row adds a copy of it with the values entered
and copies of its parts, and the column selection offers the attributes of the parts the table does
not show; `<row-object>` at the composition switches adding, deleting, reordering and copying off,
see [the table of an attribute](doc:view-layer/tables#the-table-of-an-attribute-attribute-table). Inside `<object-fields>`, the table edits the parts of the referenced object. Where
the `<field>` names an `input-control` or the composition has an `<input-control>` annotation, that
control edits the composition instead. A table with chosen columns, a detail dialog or any other
presentation is an `<attribute-view>` naming a view, as above.

**A column names a view of its own.** An `<attribute-view>` among the `<annotations>` of a table column
decides the view its cells open, edited and displayed alike: over an attribute without attribute view,
and in place of the attribute view of the attribute. A column without one opens the view of its
attribute. In the view designer, the annotations of a column are elements of the column, so the
named view is shown as a link below it. A `<value-input>` holds no object a view could edit, so a
`<attribute-view>` among its annotations is reported as an error when the view is loaded.

```xml
<column attribute="stops">
	<annotations>
		<attribute-view view="my-app/stops-cell.view.xml" width="600"/>
	</annotations>
</column>
```

**The view brings no decoration of its own.** The place of use names the attribute: the dialog of a
cell by its title, a form by a group titled with the label of the attribute (or the `label` of the
`<field>`), which takes a row of the form grid to itself unless the `<field>` says
`full-line="false"`. A view containing the field that wants to decorate the attribute itself
switches the group off with `frame="false"` and wraps the field, e.g. in a panel of its own:

```xml
<panel>
	<title><en>Route</en></title>
	<form input="trip">
		<field attribute="stops" frame="false"/>
	</form>
</panel>
```

Because the place of use names the attribute, an element inside the view that shows the attribute
itself does not name it again: a `<field>` of the attribute is shown without its label, a
`<attribute-table>` of the attribute without its title (its toolbar stays). A `label` configured
on the inner element is shown. Inside the view, the `<field>` of the attribute is its input, not
the view again.

**The view follows the attribute.** A hidden attribute - by its visibility, its create visibility
on a new object, a dynamic visibility or the rights of the user - shows nothing. An attribute that
may not be edited, and a `<field readonly="true">`, show the view in view mode while the form is
edited (`ViewOnlyFormModel`). A view file that cannot be loaded shows the placeholder of a view that
cannot be loaded, as `<view-ref>` does. A `<field>` shown as table instead of a view only displays
its rows in these cases and follows the changes other editors of the form make to the attribute, as
an `<attribute-table>` does.

Demo: *Views on the model* (`views/demo/model-views-demo.view.xml` in `com.top_logic.demo.react`),
a tab per place of use. *View of an attribute* (`demo/model-views/attribute-in-form.view.xml`) -
trips whose stops (a composition) and travelers (a plain reference) name a view, shown through
`<type-fields/>` in framed groups and with `frame="false"` in a panel of the page. *In table cells*
(`demo/model-views/table-cells.view.xml`) - the same attributes in the cells of a table edited row by
row, the travelers column naming a view of its own. *In composition tables*
(`demo/model-views/attribute-table-cells.view.xml`) - the same attributes in the cells of a
composition table of a form. *Without view: default field*
(`demo/model-views/default-composition-field.view.xml`) - travel plans shown through
`<type-fields/>`, whose trips, a composition without attribute view, are the table of their parts.

### An own presentation of a composition: `RowSetEditor`

A view that presents the parts of a composition neither as a table nor by the fields of one part -
say, one multi-selection per category, each part holding the options of one category - is an element
of the application whose control leaves the editing of the parts to a `RowSetEditor`
(`com.top_logic.layout.view.form`). The editor follows the edit mode of the form and edits the parts
in its edit session; the control is its `RowSetEditor.Presentation` and only shows them:

- `buildContent(rows, editMode)` builds the presentation for the parts: the buffers of a running
  session while the form is edited, the stored parts otherwise. `refreshRows()`, `rowChanged(...)` and
  `valueWritten(...)` report changes of the parts to show anew.
- `addRow(initializer)` and `removeRow(row)` of the editor add and remove parts; a part removed or
  added is saved and cancelled with the form.
- `attributeModel(row, attribute)` of the editor (`RowSetEditSession#attributeModel`) is the field
  model of an attribute of a part, for an input of the presentation. It is the model the cell of a
  table column of that attribute has: an input is written into the buffer of the part, the constraints
  of the attribute, its mandatory state and its `<value-count>` are checked at once, its errors are
  shown at the field and named by the part and the attribute when a save is refused, the mode of the
  attribute on the part applies, and the form becomes dirty. Put the input into a
  `ReactFormFieldChromeControl` and the chrome shows the errors of the model below the input. The
  model exists while the session runs and is `null` for an attribute that cannot be edited on the
  part.
- `updateErrorDisplay()` reports a change of the errors of the composition itself - a constraint of
  the composition attribute - which the presentation reads from `fieldModel()` of the editor.

Demo: *Views on the model*, tab *Own presentation* (`demo/model-views/own-presentation.view.xml` in
`com.top_logic.demo.react`). The features of a product name the view
`demo/attribute-view/product-features.view.xml`, whose `<demo-selection-per-category>`
(`DemoSelectionPerCategoryControl`) shows one multi-selection per category the product offers. The
field of a category with a part edits the part's `selection` through `attributeModel`, so choosing
diesel together with electric shows the error of the constraint of `selection` at the field; choosing
the first option of a category creates its part, taking back the last one removes it. A feature of a
category the product no longer offers is an error of the composition, shown in a line below the
fields.

### The object in a channel of the view: `self-channel`

A view named by `<attribute-view>` or `<form-view>` is embedded by the model, not by a `<view-ref>`
with `<bind>`. Its `<field>`, `<attribute-table attribute="...">` and `<object-fields>` need no
declaration: they bind to the surrounding form and edit its object. An element reading a channel -
a `<derived-channel>`, a `<switch>`, a table with `rows`, anything with `inputs` - gets the object
through `self-channel="..."` on the annotation: the object holding the attribute (for a
`<form-view>`, the object of the form) is bound to that channel of the view. The view declares the
channel among its `<channels>`, as for every bound channel; a view that does not is shown as the
placeholder of a view that cannot be loaded.

```xml
<reference name="stops" composite="true" multiple="true" ordered="true" type="TripStop">
	<annotations>
		<attribute-view
			self-channel="trip"
			view="my-app/trip-stops.view.xml"
		/>
	</annotations>
</reference>
```

```xml
<view>
	<channels>
		<channel name="trip"/>
		<derived-channel name="stopCount"
			expr="$trip.get(`demo.react:Trip#stops`).size()"
			inputs="trip"
		/>
	</channels>
	<attribute-table attribute="stops"/>
	<text input="stopCount"/>
</view>
```

The channel holds the stored object, not the values entered while the form is edited: its value
changes when the form shows another object, not when the form enters edit mode or the user types.
For an object that is not stored yet - the draft of a create dialog, a new row of a table - it holds
that new object. In the dialog of a table cell, it holds the object of the row; the
`<attribute-view>` of a column names a `self-channel` of its own. The view reads the channel, it
cannot write it. Without `self-channel`, no channel of the view is bound.

Demo: *Views on the model* in `com.top_logic.demo.react` - the travelers of a trip name
`demo/attribute-view/trip-travelers.view.xml` with `self-channel="trip"`; the view shows the name of
the trip and the number of its stops above the input, in the form of the tab *View of an attribute*
and in the cell dialog of the tab *In composition tables*. The form view
`demo/type-fields/article.view.xml` of an article gets the article with `self-channel="article"` and
counts the articles of its journal (tab *Form of the type*).

## Reacting to a field change: `<value-listeners>`

Options, visibility, constraints and derived fields follow the entered values by themselves (see [derived fields](#derived-fields)). An editable field that depends on another one does not: a branch entered for a repository stays when the user picks another repository, although it belongs to the previous one. The model annotation `<value-listeners>` (`TLValueListeners`) on the attribute that changes names what happens then. A `<listener>` with a script implements `AttributeValueListener` (see [script properties](doc:tl-script-properties)): it receives the edited object, the changed attribute, the old value and the new value, and writes other attributes of the object with `$object.set(...)`:

```xml
<property name="repository"
	type="tl.core:String"
>
	<annotations>
		<value-listeners>
			<listener>
				<value-changed><![CDATA[project -> attribute -> oldValue -> newValue -> {
  $project.set(`my.module:Project#branch`, null);
  $project.set(`my.module:Project#module`, null);
}]]></value-changed>
			</listener>
		</value-listeners>
	</annotations>
</property>
```

The object a listener receives is the form's overlay of the edited object, so a write is an edit like one of the user: the field of the written attribute shows the value and is dirty, and its constraints, the options and the visibility depending on it and the derived fields reading it follow. Nothing is stored before the form is saved. A written attribute with listeners of its own runs them in turn, so a change of the repository may reset the branch, and the reset branch its module.

The listeners run when the user changes the value, and when another listener writes it. They do not run when the form starts editing, when the form saves (with `<store-form-state/>` as well), when a field the user left alone takes over a value another command stored meanwhile, or for the values a dialog stores into the buffer it edits on top of (the listeners already ran in the dialog). Within the chain of listeners one change starts, the listeners of an attribute of an object run once: a listener writing the attribute it listens to, directly or through a cycle of listeners, sets the value without running them again.

In an `<attribute-table>` (see [tables](doc:view-layer/tables)), an attribute of the row type runs its listeners with the row as object - the buffer the row is edited in, for an existing row as for a new one - so a cell edit writes the other cells of the same row, which show the written values. A new row runs no listener for the values it is created with. The same holds for the object of an [`<object-fields>`](#fields-of-a-referenced-object). An object edited in several places of a form runs its listeners once per change.

A listener may write a composition, e.g. take out the parts that no longer fit the new value. The parts it takes out are deleted when the edit is saved, as parts the user removes; cancelling the edit keeps them. This holds wherever the attribute is edited:

- In a form presenting the composition - an `<attribute-table>` or an own presentation built on `RowSetEditor` (see [an own presentation of a composition](#an-own-presentation-of-a-composition-rowseteditor)) - the presentation follows the written parts at once: a part taken out leaves its rows (and, for a constraint of the composition, its error goes with it), a stored part written back comes back as it was edited, a new object written into the composition becomes a new row created on save.
- In a form without a presentation of the composition, the save writes the parts the listener left and deletes the others.
- In a table editing its rows one by one (`row-edit` on a `<table>`), the listener runs with the buffer of the row: "Save row" stores the written parts and deletes the ones taken out, discarding the row keeps them. A dialog of a cell of that row shows the composition as the listener wrote it.

```xml
<reference name="categories" multiple="true" type="tl.model:TLEnumeration">
	<annotations>
		<value-listeners>
			<listener>
				<value-changed><![CDATA[product -> attribute -> oldValue -> newValue ->
  $product.set(`my.module:Product#features`,
    $product.get(`my.module:Product#features`)
      .filter(feature -> $newValue.containsElement($feature.get(`my.module:Feature#category`))))]]></value-changed>
			</listener>
		</value-listeners>
	</annotations>
</reference>
```

The React demo shows it in "Views on the model", tab "Own presentation": removing a category of a product - in the form or in the edited row of the table - removes the feature of that category.

A part the listener takes out of one composition and adds to another one of the same object is moved: the save stores the same part there and deletes nothing. In the React demo, "Views on the model", tab "In composition tables", two inputs of a travel plan move a trip between the trips and the alternative trips.

A listener written in Java implements `AttributeValueListener` and receives the edited object as `TLFormObjectBase`. The annotation applies to the classic UI as well, where the listeners react to the change of the attribute's form field. The constraint test of the React demo (Demos, Constraint Test) clears the code of an object when its category changes, and the unit price of an item when the item is renamed.

## Configuration forms

A `<config-form>` edits a `ConfigurationItem` instead of a model object. The control of each property is chosen by the annotations stating what its value means (`@MultiLine`, `@Code`, `@Html`, ...) and by its value type, through maps of the `ConfigControlService` that modules extend; see [controls of configuration forms](doc:config-form-controls).

The item comes from the channel named by `input`, or, with `type` and no value on the channel, is a fresh item of that configuration interface. With `withEditMode="true"` (the default) the form is read-only until Edit starts a working copy of the item and puts the cursor into its first input field; the commands go into the toolbar of the enclosing panel. Without a `<save-action>`, Apply checks the copy and carries it over into the item, Cancel drops it. `withEditMode="false"` writes every change straight into the item, for a caller with a save cycle of its own (e.g. a dialog whose command runs `<check-config-form/>` before saving, guarded by `<config-form-valid/>`).

A `<save-action>` persists what was edited: the command is then called Save, and the chain runs over the working copy. The copy is its argument, named after the `input` channel, or `config` for a form without one, so a Java `ViewAction` receives it as input and a script reads its properties with `$config['name']`. Save first checks the copy as Apply does and is disabled while a field shows an error. Only once the chain ran through is the copy carried over into the item and edit mode left; a chain that fails (an exception, a `TopLogicException`) or is aborted (e.g. by `<notify stop="true"/>`) leaves the form in edit mode with the edits intact, and the error is reported like that of any command. A `<cancel-action>` runs with the same argument before Cancel drops the copy.

```xml
<config-form input="service">
	<save-action>
		<action class="my.app.StoreServiceConfiguration"/>
		<notify expr="#('Saved.'@en, 'Gespeichert.'@de)"/>
	</save-action>
</config-form>
```

Whether Edit is offered is decided by `<edit-executability>` rules, as for a `<form>`: they decide over the displayed item, which a `<visible-if>` sees under the name of the `input` channel (`config` without one); a hidden or disabled verdict hides or disables Edit, and the form refuses a client's request to start editing nonetheless. A view that shows a configuration only where it may be changed puts the two cases under two `<visible-if>` elements, the read-only form with `<edit-executability><visible-if expr="false"/></edit-executability>` (see `admin/system/services/service-detail.view.xml`).

A configuration form takes part in the [unsaved-changes protocol](#unsaved-changes-are-asked-before-a-channel-write-transitively) like a `<form>`: it holds unsaved changes while its working copy differs from the item (compared by value). Then it vetoes the write of its `input` channel and reports itself to the dirty-tracked scope enclosing it, e.g. the frame of a `<tile-stack>`, whose pop it blocks (`ConfigFormStateHandler`). In the question that follows, Save runs the form's save including its `<save-action>`, Discard drops the copy.
