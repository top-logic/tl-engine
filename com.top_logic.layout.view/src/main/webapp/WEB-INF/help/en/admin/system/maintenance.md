---
description: The tab Maintenance mode - taking the application offline for regular users, announcing it in advance, and returning to normal operation.
order: 60
---

# Maintenance mode

Some work needs the application to yourself: importing a dump, compacting the history, rebuilding
the full-text index. Maintenance mode closes the doors for regular users while administrators keep
working. The tab *Maintenance mode* shows which state the application is in:

- *The system is operating normally.*
- *Maintenance mode will be activated at ...* - the switch is scheduled.
- *The system is in maintenance mode.*

*Refresh* reads the state again.

## Entering maintenance mode

*Enter maintenance mode* opens a dialog:

- *Delay (minutes)* - how long to wait before the switch. Leave it empty or zero to switch
  immediately. During the delay, logged-in users are informed that maintenance is coming.
- *Allow the login during the transition period* - whether users may still log in during the
  delay. Without it, the login is denied as soon as the switch is scheduled.
- *Message* - an optional message shown to the logged-in users, e.g. why and for how long.

Press *Enter maintenance mode* in the dialog to start. When maintenance mode becomes active, **all
users are logged out**, except members of the groups allowed during maintenance and
administrators, and only they can log in until it ends. Unsaved work of the others is lost - which
is why the delay and the message are worth the extra minute.

In a cluster, maintenance mode applies to all nodes. While other nodes are running, the switch
waits at least the minimum waiting time of the cluster (20 seconds by default), even without a
delay, so that the other nodes can inform their users.

## Aborting and leaving

- *Abort* - cancels a scheduled switch while the delay is still running, after asking.
- *Leave maintenance mode* - returns to normal operation, after asking; everybody may log in again.

Maintenance mode does not end by itself, also not after a
[history compaction](doc:admin/system/database#compacting-the-history) - remember to leave it.
