---
description: The section System of the administration - services, scheduled tasks, secrets, configuration and environment, currencies, locks, maintenance mode and the database.
order: 30
---

# System

The section *System* holds the levers of the running installation: the services it consists of, the
tasks it runs on a schedule, the settings it reads at startup, and the database underneath. Where
*Monitoring* lets you watch, *System* lets you act - so a few of the commands here can stop a
service, log out users or discard data for good. Each of them asks before it does anything drastic.

| Tab | What you do there |
|-----|-------------------|
| [Services](doc:admin/system/services) | Start, stop and restart the services of the application and change their configuration. |
| [Scheduler](doc:admin/system/scheduler) | Watch the scheduled tasks, run them now, switch them on or off, and read the results of their runs. |
| [Secrets](doc:admin/system/secrets) | Check that every password and key the configuration refers to is available, and set or remove one. |
| [Configuration and environment](doc:admin/system/environment) | See the configuration variables with their effective values and where they come from, next to the environment of the server, and store a value of your own. |
| [Currencies](doc:admin/system/currencies) | Maintain the currencies and their conversion factors. |
| [Locks](doc:admin/system/locks) | See which objects are locked by whom, and release a lock left behind. |
| [Maintenance mode](doc:admin/system/maintenance) | Take the application offline for regular users while you do maintenance work. |
| [Database](doc:admin/system/database) | Inspect the database, export and import dumps, and compact the history. |
| [SQL console](doc:admin/system/sql-console) | Run SQL statements directly against the database. |
| [Log levels](doc:admin/system/log-levels) | Make a part of the application log more or less talkative, without a restart. |

Depending on the modules of your application, the section may contain further tabs.

Many settings here take effect only after a restart, and some are stored on one server only. If
your application runs in a cluster, the pages say which settings act on all nodes and which on the
node you are logged in to.
