---
description: The page Coverage - checking that every type has a complete access definition, reading the findings with their solutions, and editing access rights, marks, role rules and role parent rules.
order: 60
---

# Coverage

The page *Coverage* checks whether the access definition of the application is complete: does every
type have a way for users to get roles on its objects, and may at least one role read them? Where
something is missing or pointless, it says so and suggests a fix.

## The coverage table

The modules of the application with their types:

| Column | Meaning |
|--------|---------|
| *Type* | The module or type. |
| *Status* | *Covered* (complete), *Delegated* (the type has an access parent that decides for it), *Exempt* (internal, or excluded from access control) or *Incomplete* (there are findings). |
| *Read roles* | The roles that may read objects of the type. |
| *Role rules*, *Role parents* | The rules giving users roles on the objects, and the rules naming the object they inherit roles from. |
| *Access parent* | The object the type hands its decisions to, if any. |
| *Findings* | The problems found. The column is hidden at first; show it through the column selection of the table. |

Findings that belong to no type - checks in the application that name no type - are collected in a
group of their own after the modules.

*Refresh* analyzes the access definition in effect again. *Apply configuration* reads the stored
definition, restarts the access services and analyzes anew (after a confirmation; it takes a moment).

## Findings

Select a type to see its findings on the right, each with the ways to solve it - "No role source",
"No read grant", "Dead grant" and friends. Most solutions name the command that applies them. The commands stand above the table; on a phone,
beside the link back while a type is shown:

- *Access rights…* - edits the grants, the marks and the access parent the application sets for the
  selected type. *Module access rights…* does the same for all types of a selected module.
- *Mark internal* / *Unmark internal* - an internal type is used by the application code alone: it
  is not checked, and no user gets access to its objects.
- *Without access control* / *With access control* - excluded from access control, every user may
  access the objects of the type. Meant as a stopgap until the access rights are configured, not as
  a lifestyle.

The mark commands sit in the overflow menu and ask for confirmation. Setting one mark drops the
other. A mark the type inherits from its module or a more general type can only be changed there.

## Rules in effect

Below the findings, the rules that give users roles on objects of the selected type, with their kind,
id and description:

- *Role parent…* creates a rule naming the object whose roles the objects inherit.
- *Role rule…* creates a rule giving users a role on the objects - for instance the users and groups
  a reference of the object points to, or the users holding a certain role on the object at the end
  of a path.
- *Edit rule…* opens the selected rule; *Delete rule* removes it after a confirmation.

Column *Stored* marks rules created or edited here; the others come unchanged from the configuration
the application ships with.

## Nothing changes until you apply it

Every command on this page stores its change in the application configuration, not in the running
application. A note on the right reminds you of saved but unapplied changes, and the column *Pending
change* shows a rule as new, changed or deleted - while the table and the findings keep showing the
definition in effect. Press *Apply configuration* to make the changes count.
