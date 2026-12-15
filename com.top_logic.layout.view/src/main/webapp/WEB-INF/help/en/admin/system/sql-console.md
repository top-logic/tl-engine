---
description: The tab SQL console - running SQL queries and updates directly against the database of the application, and the history of statements.
order: 80
---

# SQL console

The tab *SQL console* runs SQL statements directly against the database of the application. It is
the scalpel of the administration: precise, powerful, and no protection whatsoever. A statement
bypasses the access control and the application's own data handling, and every statement is
written to the application log.

## Running a statement

Enter the *Statement*. After `FROM` or `JOIN`, the input suggests the names of the tables. Then:

- *Execute query* (Ctrl+Enter) - runs the statement as query and shows the rows it delivers, at
  most *Maximum rows* (1000 by default).
- *Execute update* - runs the statement as update and commits it irrevocably, after asking.
- *Simulate update* - runs the statement as update and rolls it back, to see how many rows it
  would affect. A statement the database commits by itself, e.g. one changing the schema or
  `TRUNCATE TABLE` in many databases, cannot be rolled back - simulating it is the real thing.

**The running application does not see rows changed by an update** in the objects it already holds
in memory, until its persistency layer is restarted. An update here is therefore mostly a repair
tool for situations the application itself cannot fix.

## The result

The panel *Result* below says how many rows were read, whether the query delivers more than the
maximum, or how many rows an update affected. A query shows its rows in a table with a filter bar
and an export of the displayed rows. A statement the database rejects is reported with the message
of the database.

## The history

The panel *History* lists the statements you ran in this tab, the newest first, each with its
*Kind* (*Query*, *Update* or *Simulated update*); a statement run again moves to the top. A
double-click puts a statement back into the input; its tooltip shows it in full. *Clear history*
empties the list. The history lasts until you log out.

To find out which statements the application itself sends to the database, see the tab
[SQL](doc:admin/monitoring/sql) of the section *Monitoring*.
