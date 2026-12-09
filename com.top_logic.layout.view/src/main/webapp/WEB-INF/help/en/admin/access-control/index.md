---
description: The section Access control - accounts, groups and roles, and how roles and grants together decide who may do what.
order: 10
---

# Access control

The section *Access control* answers two questions every application has to answer sooner or
later: who may log in, and what may they do once they are inside.

## The building blocks

| Concept | What it is |
|---------|------------|
| [Account](doc:admin/access-control/accounts) | A login: user name, password, language, second factor. |
| [Group](doc:admin/access-control/groups) | A set of accounts. Roles are given to groups, and every member gets them. |
| [Role](doc:admin/access-control/roles) | A named responsibility such as "reviewer" or "project lead". A user holds a role *on an object*. |
| [Grant](doc:admin/access-control/grants) | The permission of a role to perform an operation (read, write, create, delete, ...) on the objects of a type. |

## How roles and grants combine

A user may perform an operation on an object if the user **holds** a role on that object that is
**granted** the operation on the object's type. Both halves are needed, and they are defined
independently:

- The *grants* say which roles may do what on a type. You edit them on the page
  [Grants](doc:admin/access-control/grants).
- The *roles* a user holds on an object come from rules (for instance "the members of a project
  get the role *member* on it"), from a role parent the object inherits its roles from, or from a
  role assigned to the object directly. The page [Coverage](doc:admin/access-control/coverage)
  shows and edits the rules.

A type may also hand the whole decision to another object, its *access parent* - the comments of a
ticket, say, are readable by whoever may read the ticket. Such a type needs no grants of its own.

Two kinds of accounts skip most of this: an *administrator* may do everything, whatever roles the
account holds, and a *restricted user* is never allowed to change or delete anything.

When the theory and the practice disagree - "why can't she see this?" - the page
[Effective access](doc:admin/access-control/effective-access) shows for one account and one object
which operations are allowed and why.
