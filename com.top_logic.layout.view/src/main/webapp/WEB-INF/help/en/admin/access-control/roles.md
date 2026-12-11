---
description: The page Roles - creating, describing and deleting the roles that grants and role rules refer to.
order: 40
---

# Roles

A role names a responsibility - "editor", "auditor", "project lead". On its own a role does
nothing: it becomes useful through the [grants](doc:admin/access-control/grants) that say what it
may do on which types, and through the rules that say who holds it on which objects (see
[Coverage](doc:admin/access-control/coverage)).

The page *Roles* lists all roles by name. Select one to see it on the right:

- *Name* - the name of the role.
- *System* - a system role is created and maintained by the application itself.
- *Description* - what the role is meant for and where it is held, one text per language of the
  application. It is shown as the tooltip of the role wherever the role is displayed, in the
  language of the user. Future you will appreciate it.

Press *Edit* to change the role, *Save* to store the change.

## Commands

| Command | What it does |
|---------|--------------|
| *New* | Opens the dialog *New Role* with name, *System* flag and description. *Create* creates the role and selects it. |
| *Delete* | Deletes the selected role after a confirmation. |

A new role has no grants and nobody holds it yet: grant it operations on the page
[Grants](doc:admin/access-control/grants) and add a rule delivering it on the page
[Coverage](doc:admin/access-control/coverage). Before deleting a role, look up on these two pages
where it is still in use - the deletion asks only whether you are sure, not whether anybody needs
the role.
