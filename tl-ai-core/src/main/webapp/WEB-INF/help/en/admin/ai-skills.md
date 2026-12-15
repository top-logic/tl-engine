---
description: The view Skills in the section AI of the administration - creating, editing and deleting the skills stored in the application, the instructions an agent loads when it needs them.
order: 50
---

# Skills

The view *Skills* in the section *AI* of the [administration](doc:admin) holds the skills stored in the
application: the list on the left, the selected skill on the right. A skill is a set of instructions for
one subject that an [agent](doc:admin/ai-agents) reads only when it needs them - a manual on the shelf, with
the difference that this one is actually read.

The skills the application brings in its configuration are not listed here; they are edited with the
configuration of their service, see the [services](doc:admin/system/services).

## The list of skills

The table shows the name and the description of each skill. The column settings of the table offer
the content and the tools as columns, too. The filter bar above the table narrows the rows down.

- *New* opens a dialog for another skill. Only the *Name* is mandatory. After *Create*, the created skill is
  selected. Where the application has skills of its own kinds, a menu first asks for the kind; it lists those
  you may create.
- *Delete* in the menu *More* deletes the selected skills, one or several at once, after a confirmation
  naming them. The checkboxes in front of the rows select several skills.

The form on the right shows a skill only while a single one is selected.

## Editing a skill

*Edit* in the title bar of the form opens the fields for input, *Save* stores them.

| Field | Meaning |
|-------|---------|
| *Name* | The identifier of the skill. It must be unique, must not start or end with a blank, and must not start with `tl-`, the prefix of the skills shipped with the platform. |
| *Description* | What the skill provides. The agent reads it when deciding whether to load the skill. |
| *Content* | The instructions the agent receives when it loads the skill. |
| *Tools* | The tools the skill brings along. The agent may use them in addition to its own while the skill is loaded. |

A stored skill does nothing by itself: an agent uses it once the skill is entered in the field *Skills* of
that [agent](doc:admin/ai-agents).

## During development

While the application runs in development mode, the menu *More* offers two further commands for the
developers of the application:

- *Apply to development environment* writes all stored skills to the file `skills.objects.xml` in the source
  tree of the application. A skill that is part of another object of the application,
  a project for example, is not included.
- *Reset from development environment* replaces the skills by those of this file, after a confirmation.
  Changes made to these skills in the application are lost. A skill the file does not hold stays as it is.
