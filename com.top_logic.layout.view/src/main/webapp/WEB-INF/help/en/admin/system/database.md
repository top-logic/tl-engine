---
description: The tab Database - the database and the history it keeps, exporting and importing a dump of all data, and compacting the history.
order: 70
---

# Database

The tab *Database* shows the database of the application and offers the heavy machinery for it:
copying all data out, loading data in, and trimming the history. Two of these commands are
irrevocable and end every session, yours included - this is the tab where you read the dialogs
twice.

## The state of the database

The section *Database* names the *Product*, its *Product version*, the *JDBC driver* and the *SQL
dialect*. The section *History* shows the range of revisions the application keeps: the *Current
revision* and when it was committed, and the *Oldest revision kept* and when that was committed.
The oldest revision moves forward when the history is compacted. An application without history
says so. *Refresh* reads the state again.

## Exporting a dump

*Export dump* downloads all data of the application as a compressed XML file. Such a dump can be
loaded into an empty database, e.g. to copy the data to a test system, and it makes a good backup
before any of the commands below.

## Importing a dump

*Import dump* opens a dialog in which you upload a *Dump* written by *Export dump* (`.gz` or `.xml`).
The dialog shows its *Data version* and the *Migration* applied while loading it, which brings older
data up to the version of this application - or why the dump cannot be loaded. Then choose:

- *SQL script* - downloads the dump converted into an SQL script that loads the data into an empty
  database of the kind this application uses.
- *SQL\*Loader scripts* - downloads the dump converted into control files of the Oracle SQL\*Loader
  as ZIP archive, e.g. for a large dump.
- *Replace all data* - replaces all data of **this** application by the data of the dump.

The replacement deletes every object and the whole history irrevocably. It needs an active
[maintenance mode](doc:admin/system/maintenance) and, in a cluster, that this node is the only
active one. You are asked before the dump is converted and once more before the data is deleted.
The persistency layer is then restarted, which ends all sessions, including yours: log in again
once the application is available.

## Compacting the history

The application keeps every former state of its data. Over the years that is a lot of history, and
*Compact history* lets you discard the old part. In the dialog, choose the *Bound* - a *Date* or a
*Revision* - and enter *Discard history before* or *Discard history before revision*. Below it, the
dialog tells you which revision the history is collapsed into and how many revisions are
discarded, before anything happens.

- *Analyze* - counts what a compaction would change, without changing anything.
- *Compact* - collapses all revisions before the bound into one. The state of that revision and of
  every newer one is preserved; all states in between are gone for good, so create a database
  backup first.

The compaction needs an active [maintenance mode](doc:admin/system/maintenance) and, in a cluster,
that this node is the only active one. When it has completed, its report is shown; closing the
report restarts the persistency layer and ends all sessions, yours included. Maintenance mode stays
active afterwards - leave it yourself when you are done.

The conversions and the compaction run in the background; their progress is shown in the dialog
and below the toolbar of the tab, and no second one can be started meanwhile.
