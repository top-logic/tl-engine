---
description: The tab SQL - capturing statistics of the database statements of the application to find slow or frequent ones.
order: 60
---

# SQL

The tab *SQL* finds out what the application asks its database, how often, and how long the answers
take. It is the tool of choice when the application feels slow and you suspect the database - or
want to prove it innocent.

## Capturing statements

Nothing is captured until you ask for it. The toolbar offers:

- *Start* - begins capturing. From now on every statement the application sends to its database is
  counted, whoever triggered it. The table starts empty.
- *Refresh* - shows the statistics collected so far; capturing goes on.
- *Stop* - ends capturing and shows the final statistics, which stay in the table for you to study.

*Start* is offered while nothing is captured, *Refresh* and *Stop* while capturing runs. A typical
session: press *Start*, do the slow thing in another window, press *Stop*, sort by *Total time
(ms)*.

Capturing belongs to the application, not to your session: it goes on after you log out, and
another administrator opening the tab finds it running, with *Refresh* and *Stop* at hand. So
remember to press *Stop* - counting every statement is not free.

## The table

Statements that differ only in their values are counted as one: numbers are replaced by
`<number>`, texts by `'...'` and value lists of an `in` by `(...)`.

| Column | Meaning |
|--------|---------|
| *Statement* | The statement, with its values replaced as described above. |
| *Calls* | How often it was executed. |
| *Total time (ms)* | The time all executions took together. |
| *Avg. time (ms)* | The time of one execution on average. |
| *Max. time (ms)* | The time of the slowest execution. |
| *Rows* | The number of rows all executions read or wrote together. |

A statement with a high *Total time* is worth a look, whether it is slow once or fast but called a
million times.

## Good to know

- Capturing is not free: it slows every statement down a little. Stop it when you are done.
- If the database connection of the application is not set up for monitoring, pressing a button
  only shows a message saying so, and the table stays empty.
