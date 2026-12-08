---
description: The section Monitoring of the administration - views showing how the server, its users and its database are doing.
order: 20
---

# Monitoring

The section *Monitoring* is the dashboard of the engine room: it shows what the server is doing
right now and what it has done recently. Almost everything here is read-only, so look around
freely - the exceptions are undoing a change in [Changes](doc:admin/monitoring/changes) and
capturing statements in [SQL](doc:admin/monitoring/sql).

| Tab | What it shows |
|-----|---------------|
| [System environment](doc:admin/monitoring/system-environment) | The Java system properties and the start arguments of the server. |
| [Application](doc:admin/monitoring/application) | The status of the application, its memory, the Java VM and the host. |
| [Threads](doc:admin/monitoring/threads) | The threads of the server and what each of them is doing. |
| [Sessions](doc:admin/monitoring/sessions) | Who logged in when, from where, and the log of each session. |
| [Failed logins](doc:admin/monitoring/failed-logins) | Login attempts that went wrong. |
| [SQL](doc:admin/monitoring/sql) | Statistics of the database statements, captured on request. |
| [Changes](doc:admin/monitoring/changes) | The commits made to the data, with undo and redo. |
| [Logs](doc:admin/monitoring/logs) | The log files of the application and their entries. |

Depending on the modules of your application there are more tabs, such as a chart of the memory
use or of the logins over time; they have pages of their own in this chapter.

Most tables here can be sorted by a click on a column header and filtered per column, so finding
the one interesting row among thousands is usually a matter of seconds.
