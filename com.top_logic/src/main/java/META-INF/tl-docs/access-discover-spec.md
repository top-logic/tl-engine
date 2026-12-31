---
description: Read before designing or implementing the Discover right of the model based security - the specification of an object-level right weaker than Read that makes an object visible (in references, enumerations, option lists, with its label) without exposing its attributes, the filtering of every object source in TL-Script and the UI, the checks on inputs, the masking of object links and mentions in a formatted text (TLObjectLinkUtil.maskLinks), and the parent-path example Root -> A -> B -> C.
order: 21
---

# Specification: the `Discover` right

**Status:** implemented by ticket #29782. It describes the behaviour of the model based security
for TL-Script and the user interface. The configuration syntax and the access check are described
in [the access configuration article](doc:access-configuration). No application used the model
based security before, so the change of the earlier semantics needed no migration.

## Motivation

A user must often see the **path** to an object without being allowed to read the objects on that
path. Example: a structure `Root -> A -> B -> C` with the multi-valued references `Root#as`,
`A#bs` and `B#cs`. The user may read some `C` objects. To show them in a tree, the UI must show the
parent `B` and `A` of each such `C` - but not their data, and not the **siblings** of the path.

Before this change that was impossible:

- Reading `A#bs` requires the class-level `Read` right on `A` (an attribute grant only narrowed the
  class grant). A role that makes `A#bs` readable therefore made *all* attributes of `A` readable,
  unless every other attribute was locked by its own grant (a deny list - a new attribute was
  readable by default).
- A reference delivered its targets unfiltered ("a referenced object shows its label"). `Root#as`
  delivered *all* `A` objects, so the labels of all siblings were visible on every level.
- An enumeration delivered all instances as well. `all(`pm:A`)` delivered every `A` in the system,
  not only those on the user's path, and `all(`pm:A`).size()` disclosed their number.
- Every string coercion in TL-Script (`toString($a)`, `"" + $a`, sorting, formatting) showed the
  label of whatever object the script held.

## Terms

| Term | Meaning |
|---|---|
| Object right | An operation granted on the type of an object: `Discover`, `Read`, `Write`, `Create`, `Delete`, ... |
| Attribute right | An operation granted on a single attribute (`<part>` grant): `Read`, `Write`. |
| Object source | Every place an object enters a computation: reference navigation, backward references (`referers`), `all`, database queries (`kbQuery`), resolving by ID (`objectResolve`), script functions, the callers handing objects to a script (model, channels, command arguments), option lists, table and tree models in the UI. |
| Secured evaluation | A computation on behalf of a user (UI, script console, options, commands). |
| Unsecured evaluation | A computation on behalf of the system (derived attributes, constraints, labels, icons, access rules, BPE execution), see R12. |

## Rules

### R1 - `Discover` makes an object visible

A user holding `Discover` on an object

- sees the object wherever an object source delivers it (references, enumerations, option lists,
  trees, tables),
- sees the object's **label**,
- can select the object and set it as the value of a reference (see R7).

`Discover` alone does **not** make any attribute readable, except the discover attributes of the
object's type (R3a).

### R2 - every right implies `Discover`

A user holds `Discover` on an object if they hold a role on the object that is granted

- `Discover`, or
- any other object right (`Read`, `Write`, `Delete`, ...), or
- any attribute right on one of the object's attributes.

A right on a **composition** (creating parts in it, `Create`) implies `Discover` on the
**container**.

### R3 - attribute rights replace the class right for their attribute

An attribute is readable (writable) if the user holds a role on the object that is granted `Read`
(`Write`)

- on the attribute itself, if the attribute has its own grants for the operation,
- on the object's type, otherwise.

Attribute grants therefore **replace** the class grant for their attribute instead of narrowing it.
A role may read `A#bs` without being able to read any other attribute of `A`, and
`Person#password` stays restricted to its own roles. By R2, a role holding an attribute right holds
`Discover` on the object.

### R3a - discover attributes are readable with `Discover`

The class entry of a type may name **discover attributes** (`discover-attributes`, ticket #30430). An
attribute is then readable for a user in this order:

1. If the attribute has its own grants for `Read` (R3), they decide.
2. Otherwise, if the attribute is a discover attribute of the object's type, `Discover` on the object
   decides.
3. Otherwise the class right `Read` decides.

Only reading is extended; writing stays with R3. The setting applies to the type and its
specializations, a specialization may replace it. The target of a discover attribute that is a
reference is still filtered (R4) or masked (R11) unless the user may discover it. The configuration
syntax is described in [the access configuration article](doc:access-configuration).

### R4 - every object source filters for `Discover`

In a secured evaluation, every object source delivers only the objects the user holds `Discover`
on: a single-valued source delivers `null`, a multi-valued source drops the element. The source
filters what it delivers; nobody filters what it receives. This applies to TL-Script and to the UI
alike:

- reference navigation and `referers`,
- `all(T)`, `all($t)` and their compiled database form (`kbQuery`),
- resolving objects by ID (`objectResolve`, `objectResolveKey`),
- script functions delivering objects (engine and application functions),
- the callers handing objects to a script (the model and the channels of a view, command
  arguments, values passed from Java, REST, AI agents): a script does not filter its inputs, the
  caller delivers only objects the user may discover,
- option lists, table and tree models of the UI.

A filter on `all(...)` is compiled into the database query for an access on the query root only if,
for the owner type of the accessed attribute and its concrete specializations, every role holding
`Discover` also holds `Read`, no access parent is configured, no singleton of these types has grants
of its own and the attribute has no read grant, neither for its owner type nor for one of its
specializations. An access to a reference attribute on the root is never compiled; otherwise the filter is
interpreted. Discover attributes (R3a) need no condition of their own: when every role holding `Discover`
also holds `Read`, they are readable for exactly the users who may read the class.

Model elements (types, attributes, modules, the classifiers of an enumeration) and the values of
their attributes are discoverable and readable for every user, without a grant on `tl.model`: they are meta-data, not business objects, so
they are neither filtered nor masked, the value of an enumeration attribute of a readable object
reaches every reader of the attribute completely, and setting an enumeration attribute to a
classifier passes the check of R7. Modifying, creating and deleting a model element stays protected. A form field showing the value of a
reference attribute masks instead of filtering, see R11.

The security filter report (`SecurityFilterReport`, the diagnostic for hidden rows) records only the
objects the executor removes from the final result, not the objects withheld by sources.

Composition parts are rows, not reference elements: in table cells and in their read-only dialog
the undiscoverable parts are filtered, not masked, and on save the hidden parts are kept.

As a consequence, every object a secured computation holds is discoverable, and every string coercion
(label) is allowed by R1. `filterSecurity` on the final result of a script becomes a safety net,
not the line of defence.

### R5 - inputs are checked for the operation

Filtering the output guarantees `Discover` only. The operations on an object are checked on their
input:

| Operation | Checked on the input |
|---|---|
| Reading an attribute (`$o.get(attr)`, UI field) | Attribute right `Read` (R3). Denied: the empty value; a table cell shows a placeholder (R11a). |
| Writing an attribute (`update`, `set`, UI field) | Attribute right `Write` (R3). |
| Creating a part | `Create` on the composition of the container. |
| Deleting an object | `Delete` on the object. |
| Setting a reference | `Discover` on every new target (R7). |

### R6 - results are user dependent

The result of a secured computation depends on the user: counts (`size()`), emptiness checks,
comparisons and aggregates see only discoverable objects. This is intended: an option list with a
business restriction (e.g. all projects of one organisation) shows each user only the projects they
hold `Discover` on.

Consequences:

- A cache of a secured result must be per user, or must not be shared.
- Checks that must see every object (constraints, uniqueness checks) run unsecured.

### R7 - setting references

A user may set a reference to any object they hold `Discover` on. Option lists deliver only such
objects (R4); a target reaching the operation in another way (e.g. by ID) is checked on the input
(R5).

### R8 - one mechanism for TL-Script and UI

TL-Script and the UI use the same mechanism. The `Discover` filter and the attribute checks live in
one layer below both (`ModelAccessRights` and a secured value access), not in individual TL-Script
expressions or UI components. UI components do not access values through the unchecked Java model
API (`tValue`) on behalf of a user.

The layer offers two views of a reference value: the **filtered** view (R4), used by TL-Script and
the navigation structures of the UI, and the **masked** view (R11), used by form fields.

### R9 - unsecured evaluation sees everything

An unsecured evaluation is neither filtered nor checked. It sees every object and every attribute.

### R10 - writing a multi-valued reference: replace or change

Writing a reference distinguishes two kinds of operation:

| Operation | Meaning |
|---|---|
| `$o.set(ref, value)` | **Replaces** the whole value. Afterwards the reference contains exactly the given elements - elements the user does not hold `Discover` on are removed as well. |
| `$o.add(ref, value)` | **Adds** the given element. All other elements, discoverable or not, stay. |
| `$o.remove(ref, value)` | **Removes** the given element. All other elements, discoverable or not, stay. |

A user who sets a value expects the reference to contain exactly what was set; `set(ref, [])`
empties the reference. To change a reference without touching what the user cannot see, a script
uses `add` and `remove`.

Consequences:

- The idiom `$o.set(ref, $o.get(ref).concat($x))` removes all elements the user does not hold
  `Discover` on, since the value read is filtered (R4). Secured scripts use `$o.add(ref, $x)`
  instead; the documentation of `set` points this out.
- `add` and `remove` are applied to the value at commit time and are therefore robust against
  concurrent changes; `set` is "last write wins".
- Replacing requires the `Write` right on the attribute (R5) - with it, the user may dispose of the
  whole value, including the elements they cannot discover.
- Validation (mandatory, cardinality, constraints) checks the stored value, not the filtered one.

### R11 - form fields mask undiscoverable elements

The UI distinguishes two uses of a reference value:

| Use | Behaviour |
|---|---|
| **Navigation structures** - trees, tables, option lists, enumerations | Filtered (R4): an undiscoverable object does not appear. |
| **Form fields** - the value of a reference attribute of an object, shown or edited | Masked: the field holds the **unfiltered** value and shows every undiscoverable element as a placeholder (e.g. `*****`). |

The `Read` right on an attribute therefore releases its **value** - the number and, for an ordered
reference, the order of the elements. `Discover` protects the **identity** of each element.

Rules for a masked element:

- The client receives no identity of it: no object ID in the client state, no link, no tooltip, no
  type icon, no label.
- Its position does not disclose its label. An ordered reference shows it at its stored position;
  an unordered reference, which the UI sorts by label, shows masked elements at a fixed position
  (at the end).
- It stays masked in every derived output of the field (export, copy to the clipboard).
- A user holding `Write` on the attribute may **remove** it and, in an ordered reference, **move**
  it (consistent with R10: the user disposes of the whole value).

Consequences:

- Saving a form field replaces the value (`set`, R10). Since the field holds the unfiltered value,
  the masked elements the user did not remove are written back unchanged - no difference
  computation, no position problem.
- A single-valued reference to an undiscoverable target shows the placeholder instead of an empty
  field: the mandatory check does not fail, and saving the unchanged field keeps the value.
- A field shows the stored value, so field and validation see the same value.
- TL-Script and form fields differ: `$root.get(`pm:Root#as`).size()` counts the discoverable
  elements only, the field of `Root#as` shows all of them, the undiscoverable ones masked.

### R11a - table cells mask unreadable attributes

A table cell of an attribute the user may not read on its row shows the placeholder (`*****`),
whatever its value - also when no value is set, and for every type of attribute (text, number,
date, boolean, reference, composition). The cell is distinguishable from an empty value: an
unreadable boolean is no unchecked checkbox, an unreadable reference no empty cell.

- The value is not read; the cell holds a marker instead of the empty value of the attribute.
- The cell is not editable, even for a user holding `Write` on the attribute.
- Sorting, filtering and export see only the placeholder: an unreadable cell sorts after every
  value in both directions, matches no filter criterion on a value, is found by the table search
  only through the placeholder text, and is exported as the placeholder.
- An embedded column whose path passes a reference the user may not read shows the placeholder as
  well.
- A column is not offered at all only when its attribute has a `Read` grant of its own that lists
  no role the user holds: the column would be empty in every row. The `Read` grant of the type never
  withholds a column; it decides which rows the table shows.
- Exception: a column built by a column provider of the application (`ColumnProvider`) shows and
  searches the cell by the placeholder, but its own sort and filter see the cell as empty - the
  provider is given the readable values only.
- Form fields are not affected: a field of an attribute the user may not read is hidden.

### R11b - object links in a formatted text are masked elements

A formatted text (`tl.model.wysiwyg:Html`, `tl.model.i18n:I18NHtml`) stores each link to an object
as an object link `<a class="tlObject" href="...">label</a>`, also a mention of an object. The
label is a copy, written when the link was made, and the `href` holds the identity of the object.
An object link follows the rules for a masked element (R11):

- For an object the user may not discover, the client receives the placeholder (`*****`) in the
  place of the link: no label, no link, no identity and no icon of its type. A link whose `href`
  names no existing object is masked as well, for every user, so that the placeholder does not tell
  whether a hidden object exists. This holds for the display and the editor of the React UI and of
  the classic UI.
- Following a link to such an object gives the answer of a link to an object that does not exist,
  in the React UI and in the classic UI. So a link written by hand does not tell whether the object
  exists or where it is displayed.
- The display of the classic UI offers a link only when a click can open its object. The open
  command of the click decides. The default command shows the object with the goto, so the goto
  check of the view that would show the object decides: the goto target of the component that
  shows the text, or else the views that are default for the type of the object, checked with
  `GotoHandler.canShow`, the function by which a reference field of the classic UI decides whether
  it shows a value as a link. This check can differ from the `Read` right: a view can have access
  rights of its own, and a type can have no view. A command that the field or the component gives
  for the type (`SetOpenLinkCommandModificator`) decides itself, by its executability and its
  access check, as a command of the component does. For an object that the user may discover, but
  that the open command cannot open, the display shows the label of the link as text, without the
  link, the identity and the icon of its type. The editor keeps such a link, so that saving the
  text keeps it. A click on such a link, for example on a page that was shown before the rights
  changed, does not run the open command: the user gets the message that the linked object cannot
  be opened. The message is the same when the type has no view at all. When the open command
  refuses to open the object of a link, the user gets its message.
- The stored text keeps its form. A user who edits the text keeps each masked link that the user
  does not delete: the editor gives each placeholder a token of its own and puts the stored link
  back when the text is saved. A token is a random value that no other editor hands out. It is
  valid for the object whose text the editor shows: the editor forgets its tokens when it shows
  the text of another object. An editor of a value that is no attribute of an object forgets its
  tokens when the server sets another value. A deleted placeholder deletes the link, a moved one moves it, and a copy
  in the same text copies it. In the classic editor, a placeholder that goes through the clipboard
  (copy, cut and paste, drag) pastes as text: it brings in no link. A placeholder whose token the
  editor did not hand out for the text it shows brings in no link. Markup that a command inserts at
  the cursor is masked in the same way, with fresh tokens.
- The masking holds for what the client receives, not for the form of the stored text. The
  classic UI masks the text that it sends again in the form in which the browser reads it: a link
  that only the browser finds, for example after the end tag of a script in a comment of the
  script, is masked without a token, so that saving the text deletes it. The markup of a link can
  also reach the client as characters: in a text (written with character references, or in a
  CDATA section, which the classic UI writes as text), in a comment, in the content of a script or
  a style, in the value of an attribute, and in the plain text that shows a stored text that the
  HTML check refuses. Each such character data is searched on its own for a start tag `<a` whose
  class, read as HTML, is `tlObject`. The markup of a link to an object that the user may not
  discover is replaced by the placeholder, from its start tag (or the start tag of a wrapper with
  the icon of its type around it) to its end tag or to the end of the characters. In the display,
  the tags of a link that the open command cannot open are removed, and its label stays; the
  characters of a wrapper around it stay as well, as the type of a discoverable object is no
  secret. Only a text and an attribute value change in part, as the output escapes them. The
  browser reads the characters of a comment, a CDATA section and the content of a script, a style
  and another raw text element (`textarea`, `title`) as markup, so a change of a part could end
  them at another place and build an element that no check has seen: such character data is
  replaced as a whole by the placeholder when it holds the markup of a link to change, also of a
  link whose label could stay.
- The start tag of a hidden link can stand in character data without its end tag, for example
  where the HTML parser reads a CDATA section as a comment up to the first `>`. Its label can then
  follow in the next nodes. These nodes are masked as well: a text is cleared, other character
  data is replaced as a whole by the placeholder, and each attribute value that is not empty
  becomes the placeholder. This ends at the first of these positions: the next end tag `</a` of
  the source, the start of the next link, of the wrapper of a link or of a placeholder, the start
  of the next block element (for example `p`, `div`, `li`, `table` or a heading), and the end of
  the element that holds the start tag. So a start tag without its end tag does not mask the next
  paragraph, also where it stands between two paragraphs, and it does not mask the next link and
  its wrapper. A further start tag of a hidden link without its end tag in such a label starts
  its own label. This holds for each output that masks a formatted text, also for the label of the
  text, the text of a table cell of the React view layer and the PDF and the Excel export.
- Saving the text in an editor stores the characters that the client got, so it deletes a link
  whose markup was masked in characters, together with the masked label. It also stores the
  masked attribute values in such a label: for example, an image in the label loses its source.
  The classic UI checks the HTML that its display and its editor write again (`SafeHTML`), after
  the masking, the links of the images and the icons, and shows plain text when the check refuses
  it.
- A link that a save brings into a text follows the rule of the mention list: the user who saves
  must be allowed to discover its object. Each object link that the client sends as a link is such
  a link, because an editor sends a link to an object that the user may not discover only as a
  placeholder. The stored text gives no exemption: a link that the client sends as a link is
  checked also where the stored text holds it, so that a save does not tell which link a
  placeholder stands for. The editor checks the links of the client before it puts back the links
  of the placeholders, and the link of a placeholder is not checked: it comes from the stored text
  or from markup that a command of the application inserts at the cursor. The application makes
  such markup on the server and is responsible for its links. A link to an object that the user
  may not discover, or to no object, is removed together with the icon of the object's type in its
  wrapper; its content, the label, and the other content of the wrapper stay in their place, and
  the save is not refused. A link that stays gets the destination that the engine writes for its
  object, as a link of the mention list has it, and no host or query of the client. Its label
  stays the text of the user. A user who lost the right to discover the object after the editor
  showed the text keeps the label of the link as text when the text is saved, and every reader of
  the text then sees this label. The rule needs the HTML safety check of the editor (`SafeHTML`),
  which allows only markup that the server and the browser read alike: an editor without this
  check (`setCheckHtml(false)` of the React editor) takes any markup of its user.
- The outputs derived from the text for the user are masked as well: the preview where the
  editor has no room, the text of an inherited value, the display of an HTML property of a
  configuration that cannot be edited, the text of a table cell of the React view layer (which the
  cell is sorted, filtered, searched and exported by), the PDF and the Excel export, and every
  other display of the label of the text.
- The string conversion of a formatted text in TL-Script follows the security of the script
  (R12). A secured script gets the placeholder for a link to an object that its user may not
  discover and for a link to an object that does not exist; like every result of a secured
  script, the result depends on the user (R6). An unsecured script gets the text as it is stored,
  so that a value that it stores does not depend on the user who started it. The value of the
  attribute itself is not masked: `htmlSource()` gives the stored source in every script.
- An agent run reads a formatted text in a tool result with each link to an object that the
  account of the run may not read masked, as the run reads no other trace of such an object.

One function applies the rule: `TLObjectLinkUtil.maskLinks` (with `restoreLinks` for the editor).
It masks the link elements and, with `TLObjectLinkUtil.maskLinksInText`, the markup of links in the
characters of the text. The editors of the React UI and of the classic UI, which keep their tokens
in `MaskedLinkTokens`, the derived outputs and the label of a formatted text (its label provider)
call it; the plain text of a refused text calls `maskLinksInText`. The display of the classic UI
uses `TLObjectLinkUtil.maskLinksForDisplay` and `unlinkUnopenable` with the decision of the open
command (`OpenTLObjectLink.opener`). Both UIs follow a link through
`TLObjectLinkUtil.getDiscoverableObject`; the classic UI then asks the same decision of the open
command as its display. When the editors of both UIs save a text of the client, they check its
links with `TLObjectLinkUtil.checkClientLinks`. The label masks by default, so that every display
of it masks. Only a computation on behalf of the system gets the stored text: an unsecured
TL-Script evaluation, which sets this mode for its duration (`DiscoverRight.computeForUser`).

Not masked: text that names an object without the markup of a link, and markup that is the
markup of a link only when read across several nodes. The masking reads each character data on its
own and cannot know that a text is a label. A writer can type the label or the identity of an
object as plain text. Escaped markup can be divided by a comment or an element, for example
`&lt;a <!-- -->class="tlObject" href="..."&gt;label&lt;/a&gt;`, which the browser shows as the
characters of a link, label and identity included. Such text is the text of its writer, as any
other text that names an object. The masking covers the markup of a link in one character data
and the label after the start tag of a hidden link, as described above. That label ends at the
next block element: a label in another block than its start tag, for example
`<!--<a class="tlObject" href="...">--><p>label</p>`, is not masked.

Also not masked: the full-text index is the same for every user. It holds the text of a formatted
text with the label of each object link (`StructuredText.generateFullText`), so a full-text search
can find a text by the label of a link that the user sees only as the placeholder. A cell of a
table of the classic UI shows the first line of the text of a formatted text with the label of each
object link in it (`FirstLineLabelProvider` with `HTMLTextExtractor`, or `I18NHTMLTextExtractor`
for an `I18NHtml` value); only the tooltip of the cell masks. `htmlSource()` and the JSON form of a
formatted text (`StructuredTextJsonBinding`, `I18NStructuredTextJsonBinding`) give the stored
source. When a view, for example with the view element `<html>`, or a REST service gives this
source to a reader, its configuration is responsible for the links in it.

Not yet covered: an object link that a save without an editor brings into a text, for example
through a tool of an agent run or a REST service that writes a formatted text. Also not covered:
the display of the React UI offers a link to each object that the user may discover; only a click
checks whether a view of the React UI can show the object.

### R12 - secured and unsecured script kinds

Whether a script of one of the following kinds is evaluated secured is decided by its kind, not by
the script itself:

| Unsecured (on behalf of the system) | Secured (on behalf of the user) |
|---|---|
| derived attributes (`AttributeByExpression`, `AttributeValueLocatorByExpression`) | option lists (`OptionsByExpression`, `TreeOptionsByExpression`, `DefaultSelectionProviderByExpression`, `CreateTypeOptionsByExpression`) |
| constraints, including uniqueness checks (a script implementing `ConstraintCheck`, `ConstraintCheckByExpression`, `DeleteConstraintByExpression`), object initializers (`<object-initializers>`, `InitializerByExpression`), change and lifecycle handlers (`ChangeHandlerByExpression`, `LifecycleHandlerByExpression`) | default values (`DefaultByExpression`) |
| **labels** (`LabelProviderByExpression`, the label script of `LabelByExpression`), the header labels of dynamic table columns (`column-label` of `<dynamic-columns>`, `columnLabel` of `DynamicColumnProviderByExpression`, `dynamicColumnLabel` of `ComputedColumnProviderByExpression`), **icons** (`IconProviderByExpression`) | executability (a script implementing `ExecutabilityRule`, `ExecutabilityByExpression`) |
| role rules and access parents (`PathByExpression`, `ScriptAccessParent`, `SecurityObjectByExpression`, a script implementing `SecurityObjectProvider`) | process initialisation (`ProcessInitializerByExpression`) |
| lock strategies (`LockStrategyByExpression`) | scripts in layouts and views, commands, the script console |
| BPE execution, scheduled tasks (`ScriptTask`), migration scripts, message consumers | tooltips and titles (`TooltipProviderByExpression`, `TitleByExpression`, the tooltip script of `LabelByExpression`) |

A script configured directly at a configuration property that expects an implementation of a Java
interface (a filter, a `LabelProvider`, an `AttributeValueLocator`, a script function, described in
the article `tl-script-properties` of the module `tl-model-search`) has no kind of its own. It is
evaluated secured, unless its configuration sets `without-security="true"`: then all scripts of that
implementation are evaluated unsecured and their results are not filtered. A script taking the place
of one of the unsecured kinds above sets the option, e.g. a label provider
(`<label-provider without-security="true" get-label="x -> ..."/>`) or the locator of a derived
value.

A called function - built-in or configured (`ConfiguredTLScriptFunctions`) - has no setting of its
own: it takes over the setting of the calling script.
Exception: a privileged function (`privileged-script`) called from a secured script checks its
command group once and runs unsecured, see [privileged TL-Script functions](doc:access-privileged-scripts).

Rules for the individual kinds:

- **Labels are computed unsecured.** By R1 the label belongs to `Discover`; a secured label script
  reading `A#name` would deliver an empty label for a user holding only `Discover` on `A`. A label
  provider configured as a script directly at its property therefore sets `without-security="true"`.

  The header label of a dynamic table column is a label as well and is computed unsecured like a
  `LabelProviderByExpression`: the `column-label` of `<dynamic-columns>`, the `columnLabel` of
  `DynamicColumnProviderByExpression` and the `dynamicColumnLabel` of
  `ComputedColumnProviderByExpression`. Which columns exist, their cell values and their tooltips
  are still computed secured, so a column exists only for an object the user may discover.
- **Icons are computed unsecured.** An icon is shown together with the label of an object and,
  like the label, belongs to its display for every user holding `Discover`: an icon script
  (`IconProviderByExpression`) reading an attribute delivers the same icon to a user holding only
  `Discover` as to a user who may read the attribute. Like a label script, an icon script can thus
  show a user holding only `Discover` something about an attribute the user may not read; the model
  decides what the icon shows.
- **Tooltips and titles are computed secured.** Only the label and the icon belong to `Discover`.
  A tooltip or title script typically shows attribute values (a budget, a description) and would
  disclose them to a user holding only `Discover`.
- **Default values are computed secured.** An unsecured default could set a reference to an object
  the user may not discover and thereby bypass R7. The default is user dependent (R6).
- **Constraint messages name only discoverable objects.** A constraint is evaluated unsecured (a
  uniqueness check must see every object), but its message is shown to the user: an object the user
  does not hold `Discover` on is not named ("name already in use", not "name already used by
  *Project X*"). This holds for the veto message of a delete constraint as well, and for the
  message refusing the deletion of an object others refer to (reference with the deletion policy
  `veto`), which names the deleted and the referring objects.
- **Derived attributes are computed unsecured.** Their value may contain data derived from objects
  the user may not read (e.g. a sum of budgets). Objects in the value are filtered (R4), computed
  values are not. The modeler decides with the derived attribute what it discloses; reading it is
  protected by the attribute right (R3).

## Example: showing the parent path

### Model

```
Root  --as-->  A  --bs-->  B  --cs-->  C
```

Instances: `Root` with `A1`, `A2`; `A1` with `B1`, `B2`; `B1` with `C1`, `C2`; the user is a
`Reader` of `C1` only.

### Configuration

Grants (`<security-config>`): `Reader` reads `C`; the path role `PathViewer` reads only the
structure attributes, which by R2 implies `Discover` on `Root`, `A` and `B`:

```xml
<class name="pm:C">
	<grant operation="Read" roles="Reader"/>
</class>
<part name="pm:Root#as">
	<grant operation="Read" roles="PathViewer"/>
</part>
<part name="pm:A#bs">
	<grant operation="Read" roles="PathViewer"/>
</part>
<part name="pm:B#cs">
	<grant operation="Read" roles="PathViewer"/>
</part>
```

Role rules (`AccessManager`): an object on the path gets `PathViewer` if the user is a `Reader` of
a `C` below it. The existing inheritance rules with path steps express this, the role mechanism
needs no change:

```xml
<inheritance-rule id="PathViewerOnB" meta-element="pm:B" role="PathViewer" source-role="Reader">
	<path>
		<step attribute="pm:B#cs"/>
	</path>
</inheritance-rule>
<inheritance-rule id="PathViewerOnA" meta-element="pm:A" role="PathViewer" source-role="Reader">
	<path>
		<step attribute="pm:A#bs"/>
		<step attribute="pm:B#cs"/>
	</path>
</inheritance-rule>
<inheritance-rule id="PathViewerOnRoot" meta-element="pm:Root" role="PathViewer" source-role="Reader">
	<path>
		<step attribute="pm:Root#as"/>
		<step attribute="pm:A#bs"/>
		<step attribute="pm:B#cs"/>
	</path>
</inheritance-rule>
```

`PathViewer` must not be the `source-role` of a rule inheriting roles **downwards** (container to
part): the siblings below a path object would then get the role and become visible.

### Result

| Expression / UI | Result for the user | Why |
|---|---|---|
| Tree below `Root` | `A1` | `A2` has no `PathViewer` and no other right: no `Discover` (R4). |
| Tree below `A1` | `B1` | `B2` is filtered (R4). |
| Tree below `B1` | `C1` | `C2` is filtered (R4). |
| `$root.get(`pm:Root#as`)` | `[A1]` | R4 |
| `toString($a1)` | `"A1"` | label visible with `Discover` (R1) |
| `$a1.get(`pm:A#name`)` | `null` | no attribute right on `A#name` (R3, R5) |
| `$a1.get(`pm:A#bs`)` | `[B1]` | attribute right, then filtered (R3, R4) |
| `all(`pm:A`)` | `[A1]` | R4 |
| `all(`pm:A`).size()` | `1` | R6 |
| `$c1.get(`pm:C#name`)` | the name | `Reader` reads `C` |

### Trying it in `tl-demo-react`

The React demo (`com.top_logic.demo.react`) configures this example on its project model as the
ticket-watcher scenario (see `demoReactConf.config.xml`): a person listed in the watchers of a
ticket (`Ticket#watchers`) is a `demo.react.TicketWatcher` of the ticket and reads it; on the project
containing the ticket, it is a `demo.react.ProjectPathViewer`, which reads only the names of the
project and its milestones and the structure references `ProjectScope#milestones` and
`Milestone#tickets`. Unlike in the example above, a milestone has its
project as access parent, so the watcher discovers every milestone of the project, but only the
watched tickets below them.

1. Log in as `root` and create an account in the administration.
2. Open the ticket `T1` (e.g. in the detail drawer demo), edit it and add the person of the new
   account to its watchers.
3. Log in as the new account and open the tree demo: it shows the project of `T1` with its
   milestones, and `T1` below its milestone - not the other tickets and not the other projects.
   The project and its milestones show their names, every other attribute (description, budget,
   members, due date) stays empty, and the project cannot be edited.

The group `users` does not matter here: its members read every account, every group and every
contributor, but get no role on the project model. To additionally see accounts masked in a
reference field (`*****`, e.g. the members of a project the account may read), remove the account
from the group `users`.

## Example: option list with a business restriction

```
all(`pm:Project`).filter(p -> $p.get(`pm:Project#organization`) == $org)
```

Each user gets the projects of the organisation they hold `Discover` on, and may select any of them
as the value of a reference (R7).

## Consequences

- **Scope: forms of both user interfaces, tables of the React view layer.** The forms of the React
  view layer and of the classic layout UI implement R4, R7 and R11 with the same layer (R8):
  `DiscoverRight` restricts values and checks the new targets of a reference on save,
  `DiscoverableOptions` restricts the option lists (also those of a Java option generator), and in
  the classic UI a reference field shows undiscoverable elements by the placeholder
  (`SelectFieldUtils.setMaskUndiscoverable`, `MaskedValues`) in every presentation: selection,
  dropdown, select dialogs, read-only display and text input. In a tree of options, an
  undiscoverable node hides its subtree. The table cells of R11a are implemented for the React view
  layer. The classic layout UI does not check attribute rights in tables; its script based providers
  deliver the discoverable (not only the readable) objects, so a table there shows all column values
  of a row the user may only discover. An application using model based security with
  `Discover`-only roles must use the React view layer for such tables.

- **The guarantee depends on every object source filtering.** Every source - including script
  functions of applications - must use the common layer (R8). The input checks (R5) stay as a second
  line of defence for the attribute values, but a source that does not filter discloses labels and
  existence.
- **Writing a filtered reference back with `set` removes the invisible elements** (R10).
  `$o.set(ref, $o.get(ref).concat($x))` is a trap in secured scripts; `add` / `remove` must be used.
  Form fields are not affected, they hold the unfiltered value (R11).
- **The `Read` right on a reference attribute discloses the number of its undiscoverable elements**
  in a form field (R11), though not their identity.
- **Business logic is user dependent** (R6). Checks that must see everything run unsecured.
- **Denials are silent.** A missing object is an empty value or a shorter
  list, not an error; a wrong configuration shows up as missing data. Before this change denials were
  silent as well, but left placeholders: with 20 `A` objects of which the user may read 5,
  `all(`pm:A`).map(a -> $a.get(`pm:A#name`))` delivered 5 names and 15 `null` values (the
  final `filterSecurity` kept `null`), and `all(`pm:A`).filter(a -> $a.get(`pm:A#name`) == null)`
  delivered the 15 unreadable objects, whose number `size()` disclosed. With R4 both deliver results
  for the 5 discoverable objects only.
- **Labels are disclosed by `Discover`.** Everything a label is computed from (the name, a label
  script) is visible to every user holding `Discover`. Labels must not contain confidential data;
  making the label attributes readable by an attribute grant keeps `toString($a)` and `$a.get(...)`
  consistent.
- **Performance.** Every navigation step decides `Discover` for every delivered object. The
  decision memo of the interaction helps; a reference cannot be filtered in the database.
- **Role recomputation.** Path roles are inherited upwards; a change on a leaf recomputes the roles
  of all its ancestors on commit.
- **Configuration.** Every type needs a deliberate `Discover` definition; the coverage check
  (`SecurityCoverageCheck`) and the access rights dialog must know the new operation.

## Open questions

1. **Cost of the upward role inheritance** in deep or wide structures.

## Relation to the earlier behaviour

The right is implemented by ticket #29782; this section lists what changed against the behaviour
before it.

- Attribute grants used to **narrow** the class grant; with R3 they **replace** it for their
  attribute (see [the access configuration article](doc:access-configuration)).
- References used to deliver their targets unfiltered; with R4 they are filtered for `Discover`.
- Form fields used to show all elements of a reference with their labels; with R11 the
  undiscoverable ones are masked.
- Table cells of an attribute the user may not read used to show the empty value of the attribute;
  with R11a they show the placeholder.
- Label scripts used to be evaluated secured; with R12 they are evaluated unsecured.
- Constraint messages could name any object; with R12 they mask undiscoverable ones.
- Ticket #29453 restricted `all()`, `all($t)` and `kbQuery` in a secured evaluation to the readable
  instances. This is now R4 with `Discover` as criterion, and the filter lives in the common layer
  (R8).
- `inRevision`, `inCurrent`, `loadFromSession`, `storeInSession` and `reachableNodes` used to be
  covered by the result filter only; with R4 they filter what they deliver.
- `changeLog` delivers its change sets unfiltered, as its help describes. Therefore a secured script
  may call it only for a user holding the operation it requires.
- The inputs of a secured script used to be filtered by the executor in addition to the sources
  delivering them (`TL_8.0.0-alpha11`). The filter withheld the inputs of unsecured computations
  whose executor still applied security (a derived attribute, #29926) and hid a source that leaked
  an undiscoverable object instead of exposing it. A script now receives its inputs as the caller
  delivers them.
