---
description: The tab Services - starting, stopping and restarting the services of the application and changing their configuration.
order: 10
---

# Services

An application is a team of services: one sends mail, one runs the scheduler, one keeps the
full-text index, and so on. The tab *Services* lists them all, shows whether each one is running,
and lets you change its configuration while the application keeps going.

## The list of services

The list is grouped by category; the tooltip of a group explains the category. For each service you
see its *Status* (*Running*, *Stopped*, or *Running – restart required* when its configuration has
changed since it was started), the *Module* it comes with and its technical *Implementation*. The
filter bar above the list searches all columns.

The toolbar acts on the selected service:

- *Start* - starts a stopped service.
- *Stop* - stops a running service.
- *Restart* - stops the service and starts it again.
- *Refresh* - reads the list again, e.g. after a colleague changed something in another session.

Services depend on each other. When others depend on the selected one, *Stop* and *Restart* first
list them and ask: they are stopped and started along with it. When a restart fails, the service
and those depending on it may stay stopped. Once the cause is fixed, *Start* - or *Restart*, if the
service itself is running - also brings back the dependent services the failed restart left stopped.
Stopping a service the application
needs right now is a reliable way to learn which features depend on it - not the recommended way.

Starting, stopping and restarting act on the server you are logged in to only.

## The configuration of a service

A double-click on a service (or its arrow button) opens its configuration; *Back* returns to the
list. The form is read-only until you press *Edit*; *Save* stores your changes in the application.
A saved configuration does not change the running service - a notice says so, and *Restart*
applies it. For a stopped service, *Start* takes the place of *Restart*: when a restart failed because
of a wrong configuration, correct it, save it and start the service right here. *Discard changes* in
the notice drops everything saved since the last successful start of the service; a running service
needs no restart for that.

A configuration that would prevent the service from starting is not saved. A message shows the
reasons, and the form stays open so that you can correct it.

*Remove in-app configuration* is shown once a configuration has been saved here. It removes it, so
that from the next start or restart of the service on the configuration delivered with the application
applies again. A service without settings says so instead of showing an empty form.

Some services offer additional commands for what they maintain:

- *Rebuild* (search index) builds the search index anew from all indexed objects. The current
  index answers searches until the new one serves; the page shows how many objects the new index
  holds so far.
- *Rebuild security storage* computes the roles of all users on all objects again, which may take
  a few minutes.
- *Reload* reads the configuration the service can take up without a restart again, e.g. the
  translations of the user interface.

The long-running commands show their progress below the toolbar; while one runs, the others are disabled.
