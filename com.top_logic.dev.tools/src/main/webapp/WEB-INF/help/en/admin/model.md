---
description: The section Model of the administration - the model editor with its module tree, class diagram, instance table and the dialogs creating modules, types, attributes, classifiers and generalizations.
order: 40
---

# Model

The section *Model* of the [administration](doc:admin) is the model editor: here you define the
types the application works with - modules, classes, enumerations and their attributes - and look
at their instances. Changes take effect immediately, for all users. The model is the foundation
everything else stands on, so tread with the care of someone rearranging the ground floor while
the house is occupied.

The editor has three parts: the tree *Model* on the left, the tabs *Diagram* and *Instances* on
the right, and below them the details of the selected element. Tree and diagram share one
selection: a type chosen in the tree is highlighted in the diagram and vice versa. On a narrow
screen the right side replaces the tree while something is selected, with a breadcrumb back.

## The model tree

The tree lists the modules and, below each module, its classes and enumerations, sorted by name.
Its toolbar offers:

- *New module* - opens the dialog *New module*.
- *Delete module* - deletes the selected module with everything in it, after asking for
  confirmation.

## The diagram

The diagram shows the module of the selected element as a class diagram:

- A class is a white box with its name (marked «abstract» if it is) and its attributes as
  `name : Type`. A derived attribute is grey and starts with `/`. A generalization in another
  module is noted as `extends module:Type`.
- An enumeration is a pale yellow box marked «enumeration», listing its classifiers.
- A generalization is a line with a closed arrow head. A reference between two types of the module
  is an arrow with its name and cardinality (`0..1`, `1`, `*`, `1..*`); a filled diamond marks a
  composition, an open diamond an aggregation. A reference to a type of another module is listed
  as an attribute line instead.

Click a box, an attribute, a classifier or a line to select it; a click on the free area selects
the module. The toolbar above the diagram offers:

- *New type* - opens the dialog *New type* for the module shown.
- *New attribute* - shown while a class or one of its attributes is selected; opens the dialog
  *New attribute* for that class.
- *New classifier* - shown while an enumeration or one of its classifiers is selected; opens the
  dialog *New classifier*.
- *Delete* (also the Del key) - deletes the selected element after asking for confirmation, and
  selects what it belonged to. A deleted type takes its attributes along; a deleted generalization
  line only removes the link. A module is deleted in the tree only.

A right-click opens the same commands as a context menu on the element under the pointer; on the
free area it offers *New class* and *New enumeration*.

### Types of other modules

To see how the module relates to another one, drag a type of the other module from the tree onto
the diagram. It is drawn with a dashed grey border and the name of its module, linked to the
module's types by its generalizations and references. *Hide* in its context menu removes it again,
and showing another module drops it. Such a type cannot be deleted here - select it in the tree to
work on it in its own module.

## The instances

The tab *Instances* lists all objects of the selected class, those of its subclasses included, so
an abstract class shows the objects of its concrete subclasses. Without a selected class, it asks
you to select one.

- *Edit* switches the table into edit mode: the selected rows can be edited, new rows added - for
  an abstract class you pick the concrete subclass from a menu - and rows removed. *Save* stores
  the changes; removed rows are deleted.
- *Export to Excel* downloads the table as Excel file.
- *Export instances* downloads the selected instances as XML file.
- *Import instances* opens a dialog taking an XML *File* written by *Export instances*; *Import*
  creates its objects together with the objects they contain. If anything goes wrong, nothing is
  imported.

## The details

The area below the diagram shows the properties of the selected element. *Edit* makes them
editable, *Save* stores them.

| Selected | Fields |
|----------|--------|
| Module | Name, annotations |
| Class | Name, abstract, final, annotations, and the table *Generalizations* |
| Attribute | Name, mandatory, multiple, annotations |
| Reference | Name and annotations; *Kind and opposite*, read-only; *Cardinality* (mandatory, multiple) |
| Generalization line | The specialization and the generalization, read-only |
| Anything else (enumeration, classifier, ...) | Name, annotations |

Kind and opposite of a reference are fixed when it is created: turning an existing reference into
a composition would mean migrating its data, so create a new reference instead.

The panel *Label and description* shows the texts of the element in each language of the
application and saves changes to them.

In the table *Generalizations* of a class, *Add generalization* opens a dialog where you choose the
*Generalization*; *Add* adds it. *Remove generalization* removes the one selected in the table. A
final class cannot be added as a generalization, nor one that would make the class its own
generalization.

## The dialogs creating elements

Each dialog creates its element with *Create* and selects it; *Cancel* closes it without a change.
The *Label* is filled with a label derived from the name until you type one of your own.

- *New module* - the *Module name* and its *Label*.
- *New type* - *Name*, *Label* and *Kind*: *Class* (the default) or *Enumeration*.
- *New classifier* - *Name* and *Label* of the classifier added to the enumeration.
- *New attribute* - *Name*, *Label*, the value *Type*, and whether it is *Mandatory* and
  *Multiple*. A primitive type gives a plain attribute, a class or an enumeration gives a
  reference. For a reference to a class, two more fields appear: *Reference kind* (*Normal*,
  *Composition* or *Aggregation*) and *Opposite* - the name of a reference created in the target
  class pointing back.

The editor refuses what the model cannot hold: a name the type already uses, several values for a
primitive type that does not support them, a reference owned by something else than a class, and a
composition or aggregation to something else than a class.
