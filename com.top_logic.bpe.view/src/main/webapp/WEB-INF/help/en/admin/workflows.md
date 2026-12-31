---
description: The section Workflows of the administration - creating, editing, releasing and retiring workflow definitions and their BPMN diagrams.
order: 50
---

# Workflows

The section *Workflows* of the [administration](doc:admin) manages the workflow definitions of the
application: the BPMN diagrams from which processes are started. Three areas stand side by side -
the list of workflows, the *Diagram* of the selected one and the *Properties* of the element
selected in the diagram. On a narrow screen they follow one another instead, with a breadcrumb to
go back.

## The life of a workflow

Each workflow has a *Workflow state*, shown in the list:

| State | Meaning |
|-------|---------|
| Development | The workflow is being edited and cannot be started yet. |
| Released | Processes can be started from it; it can no longer be edited. |
| Retired | Running processes continue, but no new one can be started. |

*Release* moves a workflow in development or a retired one to *Released*; *Revoke* retires a
released one. Each button only appears when it applies. To change a released workflow, *Copy* it -
the copy starts in development.

## The list of workflows

The toolbar of the list offers:

- *New* - opens the dialog *New workflow*: enter a *Name* and press *Create*. The workflow starts
  from a default diagram.
- *Upload BPML file* - imports a `.bpmn`, `.bpml` or `.xml` file as a new workflow. A workflow
  without a name in the file is named after the file. A timer in the file must have a fixed duration,
  a timer with a date or a repetition is refused.
- *Copy* - opens the dialog *Copy workflow*. The *Name of the copy* is prefilled with the name of
  the original plus "(copy)"; the copy is independent of the original and in development.
- *Release* and *Revoke* - see above.
- *Update from BPML file* - opens a dialog that makes the selected workflow structurally equal to
  an uploaded *BPML file*. Its elements keep their identity by their BPMN ID. The application
  specific settings of the elements (forms, actors, step views, ...) are kept, unless you check
  *Update the extensions, too*.
- *Export BPML file* - downloads the workflow as BPMN file, including its application specific
  settings.
- *Delete* - deletes the workflow after asking for confirmation. Only a workflow from which no
  process was ever started can be deleted; a used one is revoked instead.

## The diagram

The diagram shows the selected workflow. A click on an element shows its properties; a click on
the free area selects the workflow itself.

*Edit diagram* switches to the editor - only for a workflow in development. *Save diagram* stores
the changes, *Cancel* discards them; both end the editing. While the diagram has unsaved changes,
*Release*, *Revoke* and *Update from BPML file* are disabled, and selecting another workflow asks
what to do with the changes. The editor is patient, but it will not let you wander off and forget.

## The properties

The *Properties* form edits the element selected in the diagram and shows only the fields that
kind of element has: name, actors, rules, forms, texts and so on. For a timer event, *Delay* is the
time the process waits there, e.g. `2h 30min`. Use *Edit* and *Save* as in any
form; saving also stores a pending change of the diagram, so neither is lost.

For a manual task, *Design step view* opens the View Designer on the view the user working on this
task sees. A task without a step view starts with a form showing the process.
