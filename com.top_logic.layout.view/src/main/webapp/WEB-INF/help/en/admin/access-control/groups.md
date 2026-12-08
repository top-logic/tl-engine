---
description: The page Groups - creating and deleting groups and managing their members.
order: 30
---

# Groups

A group collects accounts. Roles are given to groups rather than to single accounts, so putting an
account into the right group is how it gets its rights - and taking it out is how it loses them.

The page *Groups* lists all groups by name. Select one to see it on the right:

- *Name* - the name of the group.
- *System* - a system group is created and maintained by the application itself.
- *Standard Group* - set for the default group of the application, which every new account joins
  automatically. This comes from the configuration and cannot be changed here; existing accounts
  are not affected when the configuration changes.
- *Members* - the accounts in the group. Every member is granted all roles the group holds.

Press *Edit* to rename the group or change its members, *Save* to store the change. The other
direction works as well: the form of an [account](doc:admin/access-control/accounts) lists the
groups it belongs to.

## Commands

| Command | What it does |
|---------|--------------|
| *New* | Opens the dialog *New Group* with the name and the *System* flag. *Create* creates the group and selects it. |
| *Delete* | Deletes the selected group after a confirmation. Its members lose whatever they were allowed through it. |

Leave the groups marked *System* alone; the application relies on them, and deleting one is a
good way to find out exactly how.

Which roles the members of a group hold on which objects is decided by the role rules and role
assignments, see [Coverage](doc:admin/access-control/coverage) and
[Effective access](doc:admin/access-control/effective-access).
