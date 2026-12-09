---
description: Read before choosing or changing the input control of a configuration property in a configuration form (classic EditorFactory or React ConfigControlService) - the meaning annotations @MultiLine, @CommonMark, @Code with CodeLanguage, @Html, @Inline and @OptionLabels with their meta-annotation @ControlAnnotation, @Options, the <annotation-controls> and <type-controls> / <providers> maps, the SPIs AnnotationControlProvider and ConfigAnnotationControlProvider, and defining a meaning annotation of your own (e.g. @ApplicationRelativeURL), how the type selector of a PolymorphicConfiguration property labels its options, when it offers TL-Script (@NoScriptImplementation) and when it shows the default implementation (@ImplementationClassDefault) without a choice, the group of rarely needed properties (@Advanced), a group of properties with a heading of its own (meta-annotation @PropertyGroup), a collection of short entries (@OpenEntries), a collection that is closed when the form is opened (@DisplayMinimized), a list of entries edited as a selection of values (@EntriesAsSelection), an implementation that is no choice (@Hidden), a single configuration displayed without creating it (@ItemDefault), and replacing the group of an item or collection property by a control of your own (ConfigStructure, createStructureControl).
order: 50
---

# Controls of configuration forms

A configuration form displays the properties of a `ConfigurationItem`. Which input control a
property gets is not written at the property. The property states what its value *means* through
an annotation (its text spans several lines, it is HTML, it is XML source), and each form stack maps
that meaning to a control in its configuration. The same annotation therefore works in the classic
UI and in the React UI, and a module that brings a better editor (a code editor, a WYSIWYG editor)
takes over all properties of that meaning by overriding one map entry.

The two form stacks:

| Stack | Builds the form | Configuration |
|---|---|---|
| Classic UI | `EditorFactory` (`com.top_logic`) | `EditorFactory$Config` in `<configs>` |
| React UI | `ConfigControlService` (`com.top_logic.layout.configedit`) | the service's `<instance>` |

## How the control is chosen

### Classic UI (`EditorFactory`)

1. `<annotation-controls>`: the first entry whose annotation the property carries and whose
   provider chooses a control. Annotations are found on the property, on its value type, and in
   the form's `<customizations>`. This also applies to a field created by a `@PropertyEditor`.
2. `<type-controls>`: the entry for the property type, else for its nearest superclass, else for
   the first interface in breadth-first order. This also applies to a field created by a
   `@PropertyEditor`.
3. The control of the editor that creates the field: a text line, a checkbox, a date chooser, a
   select for an enum or `@Options`, the color chooser for a `Color`. A single select whose options
   form a tree or whose option count exceeds `selection-dialog-threshold` (default 20) is displayed
   with a selection dialog.

### React UI (`ConfigControlService`)

1. `<annotation-controls>`: the first entry whose annotation the property (or its value type)
   carries and whose provider creates a control.
2. A property edited by selecting (`@Options`, an enum) gets the searchable dropdown, for one or
   several values.
3. `<providers>`: the entry for the exact Java type of the property value.
4. `<formats>`: the entry for the property's value provider class or one of its superclasses
   (e.g. a time-of-day `Date` gets the time picker).
5. The built-in widget for the Java type, otherwise a text input through the property's format.

An annotation chooses a control, but not the form the value is edited in: the control edits the
value as the remaining steps hold it (typed, as selected options, or as format text). A provider
that cannot edit the value in that form returns `null`, and the next step decides.

## Meaning annotations

All in `com.top_logic.layout.form.values.edit.annotation` unless noted, usable at the property or
at its value type; `@Inline` only at the property.

Every annotation a form looks up in `<annotation-controls>` is marked with the meta-annotation
`@ControlAnnotation`. Its usages list all such annotations of an application, including those
modules define for their own properties. `@Options` is not marked: it makes the property one edited
by selecting, which both stacks handle without the map.

| Annotation | Meaning | Classic UI | React UI |
|---|---|---|---|
| `@MultiLine(rows)` | The text spans several lines. | text area | text area |
| `@CommonMark` | The text is CommonMark; implies `@MultiLine`. | text area, formatted when read-only | same |
| `@Code(language)` | The text is source code in a `CodeLanguage` (`PLAIN`, `XML`, `HTML`, `JSON`, `CSS`, `JAVASCRIPT`, `MARKDOWN`). | code editor if `tl-layout-codeedit` is present, else text area | code editor if `tl-layout-react-codeedit` is present, else text area |
| `@Html(features)` | The text is HTML; `features` names a feature set of the editor (`""` = standard, `macro` = with source view for embedded TL-Script). | CKEditor if `tl-layout-wysiwyg` is present, else HTML source | WYSIWYG editor if `tl-layout-react-wysiwyg` is present, else HTML source |
| `@Inline` | A nested item is shown without a group of its own: no heading, no type selector, no remove button. Only for `ITEM` properties edited as nested form. | properties inline | properties inline |
| `@OptionLabels(labelProvider)` | The `LabelProvider` for the options and the value. | labels of the select; read-only value of a property that cannot be set | same |
| `@Options(fun, mapping)` | The value is chosen from options. | dropdown, selection dialog above the threshold or for tree options | searchable dropdown |

`@MultiLine` on a property that also carries `@Code`, `@Html` or `@CommonMark` gives the number of
rows of the text area used when no dedicated editor is present.

## Value-type mappings

A mapping by value type covers every property of that type without an annotation. The engine
contributes:

- Classic UI, `tl-model-search-classic`: TL-Script (`Expr`) and script functions
  (`ScriptFunction0` to `ScriptFunction4`) are edited in the TL-Script code editor
  `TLScriptCodeEditorControl$CP`.
- React UI, `com.top_logic.layout.configedit`: `ThemeImage` (icon select), `Color` (color input);
  `com.top_logic.model.search.react`: `Expr` (TL-Script editor).

## Type selector of an item

A property that holds the configuration of an implementation (a `PolymorphicConfiguration`), and
each entry of a list of such configurations, gets a type selector in the React UI: a dropdown with
the implementation classes the property accepts.

- An option is labelled with the label of its class alone (`@Label` on the class, or the resource
  of the class name). The class name is no part of the label: the selector is read by an
  administrator. A class without a label is shown with its simple class name, so give every class
  that can be chosen a `@Label`.
- Two options of one selector that have the same label are shown with the simple class name in
  parentheses behind the label, so that they can be told apart. Better give them different labels.
- The tooltip of an option is the documentation of its class (the class comment). Write its first
  sentence for the person who chooses: say when to choose this implementation.
- The build generates the label and the tooltip of a class that has a configuration constructor.
  A class without one (e.g. a class with a public constructor without arguments) needs the
  annotation `@InApp` in addition to the `@Label`, otherwise it is shown with its simple class name.
- A class annotated `@Hidden` is no option. Use it for an implementation that a form must not
  offer, e.g. one that the owner of the property always adds itself. A stored entry of such a
  class is still loaded and displayed.

- "TL-Script" is an option where a script can implement the interface of the property. Annotate
  an interface that only Java code can implement with `@NoScriptImplementation`: its properties do
  not offer the option, and a script in their configuration is an error. Credentials, client TLS
  and secret sources are annotated this way.

The classic UI labels an implementation class with its label followed by the class name
(`ClassLabelProvider`).

### Default implementation shown without a choice

A property can show the form of one implementation before the user chooses a type. This is the
case if all of the following is true:

- The property is optional and has no value.
- The property, or the interface it configures, declares a default implementation with
  `@ImplementationClassDefault` (the implementation of an element without `class` attribute).
- The default implementation is not complete without input: it has a `@Mandatory` property.

The type selector then names the default implementation and the fields of this implementation are
displayed. The property still has no value. It gets the value when the user enters something into
one of the fields, and it has no value again when the user removes all input. A form that is saved
without input therefore stores no value for the property. The user can choose another type at any
time.

Example: the API key of an LLM provider is a `SecretSource`, whose default implementation
`NamedSecretSource` needs the name of a secret. The form shows the field for the name at once. A
provider saved with an empty name is stored without `api-key`.

A default implementation that is complete without input is not shown this way, because an untouched
form could not be told apart from a value that is set. A mandatory property is not shown this way
either: the user creates its value with the type selector.

## Rarely needed properties

Annotate a property that few users need with `@Advanced`
(`com.top_logic.layout.form.values.edit.annotation`). The React form displays all annotated
properties of a configuration in one group "Advanced" after the other properties, in their
`@DisplayOrder`.

- The group is closed when the form is opened, also if one of its properties holds a value: the
  form looks the same in every application.
- A `@Mandatory` property is displayed at its normal place, also if it is annotated: a missing
  value would not be seen in a closed group.
- A sub-interface that overrides an annotated property keeps the annotation. To annotate an
  inherited property, override its getter and annotate the override.
- The classic UI displays an annotated property at its normal place.

List every property in the `@DisplayOrder` of the configuration, also the inherited ones. An
inherited property that is not listed is displayed after the listed ones, a property of the
interface itself that is not listed is not displayed at all.

## Groups of properties

Properties of a configuration that belong together get a group with a heading of their own. A
group is an annotation of your own that is marked with the meta-annotation `@PropertyGroup`
(`com.top_logic.layout.form.values.edit.annotation`). Annotate each property of the group with it:

```java
/**
 * Where the server is reached.
 */
@PropertyGroup
@Label("Connection")
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface Connection {
	// Pure marker.
}

@Name(HOST)
@Connection
String getHost();

@Name(PORT)
@Connection
int getPort();
```

- The heading of the group is the label of the annotation (`@Label`, without one a label derived
  from its name). The help text at the heading is the class comment of the annotation, written for
  the user of the form. The build generates both texts into `messages_en.properties`, the German
  texts are written by hand (key: the class name of the annotation, and the same key with
  `.tooltip`).
- The group is displayed at the place of its first property in the `@DisplayOrder`, its properties
  in their display order. The properties of a group need not be adjacent in the order.
- `@PropertyGroup(closed = true)` closes the group when the form is opened. The group stays closed
  if its properties hold values, the same as the group "Advanced": use it for long lists that are
  in the way of the other properties. A closed group is open only while one of its `@Mandatory`
  properties has no value. A mandatory property stays in its group.
- A property that is also annotated `@Advanced` is displayed in the group "Advanced", which stays
  the last group.
- A form that is read only displays the groups too. The classic UI displays an annotated property
  at its normal place.
- The content of a group is indented under its heading, as the entries of a collection are, so
  that the end of the group is visible.

## Collections of short entries

The React form displays an entry of a list, array or map property as a group that is closed when
the form is opened, headed by its key or title. Annotate a collection whose entries consist of a
few fields with `@OpenEntries` (`com.top_logic.layout.form.values.edit.annotation`): every entry
is then open and cannot be closed, and the key of an entry shows its label, so that an entry reads
as a row of labelled fields. The classic UI ignores the annotation.

## A collection that is closed when the form is opened

The React form displays the group of a list, array or map property open, with all entries under
its heading. Annotate a collection that few users need, or that holds many entries, with
`@DisplayMinimized` (`com.top_logic.layout.form.values.edit.annotation`): its group is then closed
when the form is opened, also if the collection holds entries. The heading is the label of the
property, as for an open collection, so no group around the property is needed.

- The button that adds an entry stays in the heading. The group opens when the user adds an entry.
- The classic UI closes the group of an annotated item or collection property in the same way. The
  React form displays an annotated item property as without the annotation.

## A list edited as a selection

Some lists only say which values are chosen. Each entry holds values in properties that are
chosen among options, for example `<grant group="read"/>` and `<grant tools="search, fetch"/>`.
As entries, such a list is a column of cards with one field each. Annotate the list property with
`@EntriesAsSelection` (`com.top_logic.layout.form.values.edit.annotation`):

```java
@Name(GRANTS)
@EntryTag("grant")
@EntriesAsSelection
List<Grant> getGrants();
```

The React form then displays no entries. It displays one field for each property of the entry
type, in which several values are chosen. The stored format of the list does not change.

- A field displays the values that all entries hold in its property, in the order of the entries,
  each value once. The options and their labels are those of the entry property (`@Options`,
  `@OptionLabels`). The option function is called for an entry without values.
- A change of a selection replaces the entries of the list by a normal form: one entry for each
  chosen value of a property that holds one value, one entry with all chosen values of a property
  that holds several values, and no entry for a field without chosen value. The entries follow the
  display order of the properties. Each entry holds a value in exactly one property. A list that
  the user does not change keeps its entries as they were written.
- An entry type with one property is displayed as one field with the label and the help text of
  the list property. The fields of an entry type with several properties are displayed in a group
  under the label of the list property, each field with the label and the help text of its
  property.
- The annotation applies to a list without `@Key`, whose entries are configurations of exactly the
  entry type (no `PolymorphicConfiguration`, no entry of a sub-interface), and in which each
  displayed property of the entry type is chosen among options that are the stored values (no
  option mapping). In every other case the form displays the entries as without the annotation,
  also if an entry holds a value in a property that is not displayed: no value is lost.
- A control that a provider creates for another annotation of the property (see
  [below](#displaying-an-item-or-a-collection-in-your-own-way)) takes precedence.
- The classic UI ignores the annotation.

## Entries of a collection

- An entry without key and title property is headed by the name of its type. Give the
  configuration interface of the entry a `@Label`: the header then shows this label, in the
  language of the user. Without a label the header shows the tag name of the interface, as the
  configuration file writes it. The configuration of an implementation whose interface declares
  no `@TagName` is headed by the label of the implementation class, as the type selector shows it.
- An empty list, array or map of configurations of an implementation is not displayed while no
  implementation can be chosen for it: no class implements the interface of the entries (or all
  are hidden), and a script cannot implement it either. The property is displayed when it holds
  an entry, and when a module adds an implementation.

## A single configuration

A property that holds one configuration without a choice of implementation (kind `ITEM`) is
edited like a collection of at most one entry. While the property has no value, an editable form
shows the heading of the property with the button that creates the item, and a read-only form
shows nothing. The heading shows the help text of the property, as the heading of a collection
does.

Annotate the property with `@ItemDefault` if the fields of the item shall be displayed without
creating the item first. The stored configuration does not change by that: a save stores the item
only when one of its values differs from the default, and then that value alone. The user can
still remove the item of a nullable property. The property is then stored as empty and its getter
returns `null`, so code that reads the property must keep handling `null`.

## Contributing or overriding a mapping

A module adds or replaces entries in its own `*.config.xml`. Entries are keyed by the annotation
or type, and the configuration files of all modules are merged in module order, so a module above
another overrides its entry, e.g. a code editor module replaces the text-area entry for `@Code`.
The `annotation` of an entry must be marked with `@ControlAnnotation`; an entry for another
annotation is rejected when the configuration is loaded, and a configuration form offers the marked
annotations of the application to choose from. The order of `<annotation-controls>` decides for a property that carries several of the
annotations. In both stacks, an entry for an annotation already configured is updated in place and
keeps its position; an entry for a new annotation is appended. `config:position` (`begin`, `end`,
`before`, `after` with `config:reference`) places or moves an entry elsewhere, and
`config:operation="remove"` drops one.

Classic UI:

```xml
<configs>
	<config config:interface="com.top_logic.layout.form.values.edit.EditorFactory$Config">
		<annotation-controls>
			<annotation-control annotation="com.top_logic.layout.form.values.edit.annotation.Code">
				<impl class="com.top_logic.layout.codeedit.control.CodeEditorProvider"/>
			</annotation-control>
		</annotation-controls>
		<type-controls>
			<type-control type="com.top_logic.model.search.expr.config.dom.Expr">
				<impl class="com.top_logic.model.search.ui.TLScriptCodeEditorControl$CP"/>
			</type-control>
		</type-controls>
	</config>
</configs>
```

An `<annotation-control>` takes an `AnnotationControlProvider` (`com.top_logic.layout.form.values.edit`);
a `<type-control>` takes a `ControlProvider` (`com.top_logic.layout.form.template`).

React UI:

```xml
<services>
	<config service-class="com.top_logic.layout.configedit.ConfigControlService">
		<instance>
			<annotation-controls>
				<annotation-control annotation="com.top_logic.layout.form.values.edit.annotation.Code">
					<impl class="com.top_logic.layout.react.codeedit.CodeConfigProvider"/>
				</annotation-control>
			</annotation-controls>
			<providers>
				<provider type="com.top_logic.model.search.expr.config.dom.Expr">
					<impl class="com.top_logic.model.search.react.TLScriptConfigControlProvider"/>
				</provider>
			</providers>
		</instance>
	</config>
</services>
```

An `<annotation-control>` takes a `ConfigAnnotationControlProvider`, a `<provider>` a
`ConfigControlProvider` (both `com.top_logic.layout.configedit`).

### The SPIs

- `AnnotationControlProvider<A>.getControlProvider(editorFactory, property, annotation)` returns
  the `ControlProvider` for the field. Look up further annotations of the property through
  `EditorFactory.getAnnotation(property, type)`, so that form customizations count.
- `ConfigAnnotationControlProvider<A>.createControl(context, model, annotation)` returns the
  `ReactControl`. `ConfigControlService.holdsText(model)` tells whether the value is held as text.

Both return `null` to decline: the property is then displayed as if it did not carry the
annotation, and the next entry or step decides.

### Displaying an item or a collection in your own way

The React form edits an item property or a collection property (kind `ITEM`, `LIST`, `ARRAY` or
`MAP`) as a group, not as a field. An annotation mapped in `<annotation-controls>` can replace
that group: override `ConfigAnnotationControlProvider.createStructureControl(context, structure,
annotation)`. The method returns `null` by default, which leaves the group to the form.

The `ConfigStructure` holds the configuration, the property, the form model and whether the form
is editable. It creates the standard parts, so that a provider composes its display from them
instead of building them again:

- `createHeader(context)`: the label of the property with its help.
- `createField(context, input, wholeLine)`: an input as the field of the property.
- `createItemField(context, itemProperty, input, wholeLine)`: an input as a field with the label
  and the help of a property of the items the property holds.
- `createEditor(context, item, hiddenProperties)`: the form of an item of the property.
- `createCollectionGroup(context, collection, property)`: the group of a collection with its
  "add" button, e.g. over a `ConfigCollectionValue` or over a `ConfigCollection` that treats its
  entries in its own way.

A provider that changes the configuration without one of these parts calls
`ConfigStructure.reportChange()`, so that the form knows that it holds a change. A provider that
only displays fields implements `accepts` to return `false` for a structure-only annotation.

## A meaning annotation of your own

When a module has properties of a meaning the engine does not know, it defines an annotation for
that meaning in the module and maps it there. Example from `com.top_logic.service.openapi.server`:
the base URL of the OpenAPI server is a path relative to the application URL, and a form shows the
full URL as link.

```java
/** States that a string property holds a URL path relative to the URL of the application. */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
@TagName("application-relative-url")
@ControlAnnotation
public @interface ApplicationRelativeURL {
	// Pure marker.
}

public class ApplicationRelativeURLProvider implements AnnotationControlProvider<ApplicationRelativeURL> {
	private static final ControlProvider LINK = new DisplayFullPathTemplate();

	@Override
	public ControlProvider getControlProvider(EditorFactory editorFactory, PropertyDescriptor property,
			ApplicationRelativeURL annotation) {
		return LINK;
	}
}
```

The property is annotated (`@ApplicationRelativeURL String getBaseURL();`) and the module's
`tl-service-openapi-server.conf.config.xml` adds the `<annotation-control>` entry. Rules:

- Mark it with `@ControlAnnotation`, or no map accepts an entry for it.
- Name the annotation after what the value *is*, not after the control. The control is the
  decision of the form stack and may differ between the stacks.
- Give it a `@TagName`, so it can also be added through a form's `<customizations>`.
- Map it in every stack the module serves. A stack without an entry displays the property with its
  default control. The tests `TestControlAnnotationCoverage` of the demo applications fail for a
  marked annotation without an entry; one the React UI deliberately does not map (because its
  module has no React UI) is listed there as exception with the reason.
- Keep the annotation in the lowest module that owns the meaning, and the provider in the module
  that owns the control.
