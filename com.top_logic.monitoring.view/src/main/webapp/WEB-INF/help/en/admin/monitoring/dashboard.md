---
description: The tab Dashboard - the metrics of the application (memory, processor, users, commands, database, tasks, log) as charts with limits, for one or all nodes.
order: 5
---

# Dashboard

The tab *Dashboard* answers the question "How is the application doing?" at a glance. Each tile shows a
chart of one thing worth watching - memory, processor, users, commands, database, tasks, errors in the
log - and its current value. The tiles follow by themselves, usually once a minute; *Refresh* in the
toolbar does it right away.

## Choosing what is shown

- *Period* - the last *Hour*, *Day*, *Week*, *Month* or *Year*. For the last days, values are kept for
  every minute; for older times, there is one value per hour. The history survives a restart.
- *Node* - only appears if several cluster nodes have recorded values. Without a choice, each node gets a
  line of its own. Values of different nodes are never added up.

## Reading a tile

- The value at the top right is the current one. For things that are counted, such as failed logins, it is
  the total of the period. With several lines, it is the most
  critical value of the first metric, or of the metric that has reached a limit; point at it to read all
  of them.
- The dashed lines are limits. A value within them is green, one that has reached the limit for a warning
  yellow, one that has reached the limit for an error red. The tab
  [Application](doc:admin/monitoring/application) only reports a value that stays beyond its limit for a
  while, so a short peak colors the tile, but raises no alarm.
- A gap in a line means that nothing was recorded, e.g. because the application was not running.

*Slowest commands* lists the commands with the longest average duration. Their values are kept per hour,
so this list looks back at least to the start of the hour. *Running commands* lists what this node is busy
with right now. A command waiting for its user is not running.

Metrics your application defines itself, such as the number of open orders, appear as tiles at the end.

## Arranging the tiles

The toolbar has a command to edit the dashboard: move tiles, hide the ones you do not need and bring them
back. The arrangement is yours alone and still there after your next login.

## Good to know

- The service *Metrics* records the values. If the tiles stay empty, check it in the tab
  [Services](doc:admin/system/services). There you also change limits, define metrics and have a mail sent
  when a limit is exceeded.
- Failed logins are counted here by kind. Who failed is listed in the tab
  [Failed logins](doc:admin/monitoring/failed-logins).
