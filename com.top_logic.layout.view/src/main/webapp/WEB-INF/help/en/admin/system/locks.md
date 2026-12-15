---
description: The tab Locks - the locks currently held on objects, and releasing a lock left behind.
order: 50
---

# Locks

While a user edits an object, the application locks it, so that nobody else can change it at the
same time. Usually a lock is released when the user saves, cancels or logs out. Sometimes it is
not - a closed browser tab, a lost connection - and the object stays locked until the lock times
out. The tab *Locks* shows all locks currently held and lets you release such a leftover.

## The list of locks

| Column | Meaning |
|--------|---------|
| *Owner* | The user holding the lock. |
| *Operation* | What the lock was taken for. |
| *Locked objects* | The objects locked exclusively. |
| *Aspects* | The parts of the objects the lock covers. |
| *Timeout* | When the lock expires on its own if it is not released earlier. |
| *Cluster node* | The cluster node the lock was taken on, in a cluster. |

The list shows the state when the tab was opened; *Refresh* reads it again.

## Releasing a lock

Select a lock and press *Release*. The lock is removed at once - **without a confirmation**. If its
owner is still editing, the object is open for others again, and two people may then overwrite each
other's changes. A quick word with the owner beforehand is cheaper than the argument afterwards.
