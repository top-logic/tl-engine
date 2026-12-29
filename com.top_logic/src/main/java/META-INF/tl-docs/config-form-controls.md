---
description: Read before choosing or changing the input control of a configuration property in a configuration form (classic EditorFactory or React ConfigControlService) - the meaning annotations @MultiLine, @CommonMark, @Code with CodeLanguage, @Html, @Inline and @OptionLabels with their meta-annotation @ControlAnnotation, @Options, the <annotation-controls> and <type-controls> / <providers> maps, the SPIs AnnotationControlProvider and ConfigAnnotationControlProvider, adding annotations to a type or property in the application configuration (ApplicationCustomizations, <customizations>, <property-editor>, <template-provider>), and defining a meaning annotation of your own (e.g. @ApplicationRelativeURL).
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

Both look up annotations in the code and in the
[customizations of the application](#annotations-in-the-application-configuration).

## How the control is chosen

### Classic UI (`EditorFactory`)

1. `<annotation-controls>`: the first entry whose annotation the property carries and whose
   provider chooses a control. Annotations are found on the property, on its value type, in the
   form's `<customizations>`, and in the customizations of the application. This also applies to a field created by a `@PropertyEditor`.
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
| `@Inline` | A nested item is shown without a group of its own: no heading, no type, no remove button. Only for `ITEM` properties edited as nested form. | properties inline | properties inline |
| `@OptionLabels(labelProvider)` | The `LabelProvider` for the options and the value. | labels of the select; read-only value of a property that cannot be set | same |
| `@Options(fun, mapping)` | The value is chosen from options. | dropdown, selection dialog above the threshold or for tree options | searchable dropdown; for a polymorphic item or collection a button listing the options, a pick inserts a copy of the configuration the mapping creates for the option, whose type is then fixed; in a keyed collection an option whose configuration carries a key already present is not offered |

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

## Annotations in the application configuration

An annotation of a configuration type or property can be given in the application configuration
instead of the code. `ApplicationCustomizations` (`com.top_logic.gui.config`) holds these
customizations for the forms of both stacks:

```xml
<configs>
	<config config:interface="com.top_logic.gui.config.ApplicationCustomizations$Config">
		<customizations>
			<type name="com.top_logic.basic.io.binary.BinaryData">
				<annotations>
					<property-editor value="com.top_logic.layout.form.values.edit.editor.BinaryDataEditor"/>
				</annotations>
			</type>
			<property name="com.top_logic.util.sched.task.schedule.OnceSchedule$Config#time">
				<annotations>
					<property-editor value="com.top_logic.layout.form.values.edit.editor.DateTimeEditor"/>
				</annotations>
			</property>
		</customizations>
	</config>
</configs>
```

- A `<type>` names a Java type, a `<property>` names a configuration interface and one of its
  properties, separated by `#`. An annotation is given with its `@TagName`.
- A customization of a property also applies to the configuration interfaces inheriting or
  overriding the property. A customization of a type applies to the properties with exactly this
  value type.
- Give an annotation either in the code or here, not in both places: the React UI prefers the one given
  here, while the classic UI uses this one only if it finds none in the form's `<customizations>` and
  in the code of the property and its value type.
- Entries of several modules for the same type or property are merged.

`@PropertyEditor` (`<property-editor>`) and `@UseTemplate` (`<template-provider>`) name classes of
the classic UI. Only code that belongs to the classic UI uses them in Java. A module that does not
depend on the classic UI gives them in a configuration file of its own, which is loaded
[only if the application contains the classic UI](doc:engine/new-module-checklist#configuration-for-an-optional-module).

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

The property is annotated (`@ApplicationRelativeURL String getBaseURL();`). The provider and its
`<annotation-control>` entry are in the module for the classic UI, `tl-service-openapi-server-classic`
(`tl-service-openapi-server-classic.conf.config.xml`). Rules:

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
