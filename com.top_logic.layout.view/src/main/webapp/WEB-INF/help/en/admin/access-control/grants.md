---
description: The page Grants - which role may perform which operation on the objects of a type and on its attributes, edited as a matrix of check boxes.
order: 50
---

# Grants

A grant permits a role an operation on the objects of a type: the role *editor* may *Write*
documents, say. The page *Grants* shows and edits these permissions. Who actually holds a role on
an object is a separate question, answered on the page [Coverage](doc:admin/access-control/coverage);
both together decide, see [Access control](doc:admin/access-control).

## The type tree

On the left, the modules of the application with their types, with the same columns as on the page
[Coverage](doc:admin/access-control/coverage): status, roles that may read, role rules, role parents
and access parent. A module has no grants of its own - select a type.

## The grant matrix

On the right, the grants of the selected type:

- one row per role a user can hold on objects of the type, followed by rows per role and attribute,
  grouped by *Grant on* - the type itself or one of its attributes;
- one column per operation that applies to the type. The tooltip of a column header describes the
  operation and tells which views, commands and scripts check it, so you see what a check box
  actually unlocks. An attribute row offers reading and writing only.

The tooltip of a role tells what the role is for and where it is held.

The type *Central security* also shows the rights that belong to no object: the group
*SecurityRoot* lists the roles with the operations they hold on the security root, such as
*Administration* and *External communication*. The tooltip of such a column tells what a role
granted the operation may do. These check boxes only show the grants; they are changed in the
configuration of the application.

Click a check box to grant or revoke. A box that is checked but cannot be clicked is held through
another operation that implies it; its tooltip names that operation, and that is the box to change.
A role row marked as ineffective is granted something, but no rule ever gives a user that role on
objects of this type - the grant is dead weight you may as well revoke.

A type that hands its decisions to an access parent, or that is excluded from access control or
used by the application internally, has no grants. The page then explains why instead of showing
a matrix.

## Changes take effect with *Apply configuration*

A click stores the change in the application configuration immediately, but the running
application keeps using the old grants: the changed cell is marked as not yet in effect. Press
*Apply configuration* above the tree when you are done. After a confirmation it reads the stored
access definition again and restarts the access services, which takes a moment. Collect your
changes and apply them in one go - restarting the access services for every check box is a fine way
to spend an afternoon.
