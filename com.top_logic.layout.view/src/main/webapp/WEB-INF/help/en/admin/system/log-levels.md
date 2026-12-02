---
description: The tab Log levels - making parts of the application log more or less detailed while the application runs.
order: 90
---

# Log levels

The application writes what it does to its log, and each part of it does so through a named
*logger*. The level of a logger decides how chatty that part is: from only errors up to every
detail. When you hunt a problem, the tab *Log levels* lets you turn up the volume for exactly the
part you suspect - and turn it down again before the log file fills the disk.

## The list of loggers

The list shows the loggers that have a level of their own, with their *Logger* name and *Level*.
`<root>` is the root logger; every logger without a level of its own inherits the level of its
parent, up to the root. Choose another level in the list, and it applies **immediately**.

- *Add logger* - opens a dialog to give one more logger a level of its own. Enter the *Logger
  name* - the category shown with the entries of the log, or the first part of it to cover a
  whole family of loggers - and press *Add*. The logger starts at level INFO; set the
  level you want in the list afterwards.
- *Remove* - removes the level of the selected logger after asking, so that it inherits from its
  parent again. It is not offered for the root logger, which always has a level.
- *Refresh* - reads the loggers again.

## Good to know

A level set here applies to the server you are logged in to only and is not kept across a restart:
afterwards the configured levels apply again. That makes the tab a safe place for experiments, and
a poor place for permanent changes.

To read what the loggers wrote, see the tab [Logs](doc:admin/monitoring/logs) of the section
*Monitoring*.
