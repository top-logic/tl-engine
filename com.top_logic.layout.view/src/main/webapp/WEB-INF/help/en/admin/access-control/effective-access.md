---
description: The page Effective access - why an account may or may not perform an operation on an object, and which roles it holds where.
order: 70
---

# Effective access

"Why can't she open this document?" The page *Effective access* answers that question for one
account and one object, without anyone having to log in as anybody else.

## Choosing what to look at

1. In the tree *Types* on the left, open a module and select a type.
2. In the list *Objects*, select one of its objects.
3. In the panel *Effective access*, choose the account in the field *Account*.

Below the account, a short note points out what overrides the normal rules: the account is an
administrator (and may do everything), it is a restricted user, the type is excluded from access
control or internal, or the object hands its decisions to an access parent - then the object
deciding is named.

## With an object: the decision

The table *Operations* lists every operation that applies to the object. Rows of denied operations
are highlighted.

| Column | Meaning |
|--------|---------|
| *Allowed* | The decision of the access check for the account. |
| *Granting roles* | The roles the account holds on the deciding object that are granted the operation. |
| *Admitting roles* | All roles that are granted the operation there - one of them would do. |
| *Restricted* | Denied because the account is a restricted user and the operation changes or deletes. |
| *Reason* | The explanation in words. |

The table *Held roles* below lists the roles the account holds on the deciding object, one row per
source: *Source* (assigned directly or delivered by a role rule), *Rule*, *Held on* (the object
itself or a role parent the role is inherited from), *Inherited*, and *Group* (the account's own
group or a group it is a member of).

Usually the fix is obvious from here: either the role is missing (look at the account's
[groups](doc:admin/access-control/groups) and the [rules](doc:admin/access-control/coverage)) or the
role lacks the operation (see [Grants](doc:admin/access-control/grants)).

## Without an object: the role assignments

As long as no object is selected, the panel lists the roles the account holds on the objects of
the selected type - or on any object, after *Clear selection* in the type tree. *Clear object*
returns from an object to this list. Filter the column *Role* to narrow it to one role.

*Refresh* computes everything again, to show role changes made since you opened the page.
