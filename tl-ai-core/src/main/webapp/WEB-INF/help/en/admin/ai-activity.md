---
description: The view Activity in the section AI of the administration - what the agents are doing and have done - running and failed runs, sessions, questions waiting for an answer, tokens and cost of a period, cancelling a run, and deleting sessions.
order: 55
---

# Activity

The view *Activity* in the section *AI* of the [administration](doc:admin) shows what the
[agents](doc:admin/ai-agents) are doing and what they have done: which of them are at work, which are waiting
for somebody, which have failed, and what all of it has cost.

Every time an agent works on a task, a *run* is recorded. The runs of one conversation, or of one scheduled
task, form a *session*. A run consists of *turns*, the single exchanges with the model. An agent that hands a
part of its task to another agent starts a run of its own for it, a *sub-agent*.

## The period

The selection above the tabs decides which period is evaluated. It applies to all tabs and is kept when you
change the tab. With *Custom* you enter the first and the last day yourself; both days are included.

What is running or waiting at the moment is shown independently of the period.

## Overview

Five tiles summarize the activity. A click on a tile opens the list behind its number, *Back* returns to the
tiles.

| Tile | Meaning |
|------|---------|
| *Running now* | The runs in progress, and when the oldest of them was started. |
| *Waiting for a human* | The questions and approvals nobody has answered yet. |
| *Failures* | The runs of the period that ended with an error. |
| *Runs* | All runs started in the period, and how many of them were sub-agents. |
| *Tokens* | The billable tokens of the period with their cost, those of deleted conversations included. The list behind it shows what the runs still stored consumed. |

*Show run* or a double click on a row of such a list leads to the run in the tab *Runs*, with all its details.

## Sessions and runs

Both tabs show a table on the left and the details of the selected row on the right. The column settings
of the table offer further columns, and the table can be exported to Excel.

The details of a session contain its data, its settings and its runs. The details of a run are spread over
these tabs:

- *Details* holds the data of the run, its result, its tokens and the environment it ran in. The result and the
  tokens appear once the run has ended.
- *Transcript* is the conversation of the agent with the model and the tools, in order.
- *Turns* lists the exchanges with the model. A double click opens one of them.
- *Sub-agents* lists the runs this run has started.

*Show session* and *Show parent run* lead to what the run belongs to.

## Cancelling a run

*Request cancellation* above the table asks a running run to end, after a confirmation. The run is not stopped
at once: it finishes what it is doing and ends as cancelled at its next turn. What it has already stored stays
as it is. While the command cannot be used, its tooltip names the reason.

## Deleting sessions

*Delete* above the table of the sessions deletes the selected ones after a confirmation. Select several rows to
delete them together. The runs, questions, tasks, screenshots and documents of a session are deleted with it,
and a run in progress is stopped. If the session is a chat, it disappears from the chat history of its owner.
The recorded consumption and its cost are kept. A deletion cannot be undone.

The operator of the application can set after how many days without activity the sessions of background runs and
of runs started by a script are deleted automatically. Chats are never deleted automatically.

## Questions

Before some steps, an agent asks for an approval, a choice or an answer. The tab *Questions* lists these
requests with the person who is to answer, and how long they have been waiting. A request nobody has answered
yet is listed whatever the period is. The answer is given where the question was asked, in the chat for
example, not here.

## Consumption

Nine charts show the runs by outcome and by agent, the tokens over time, by model and by agent, and the cost
over time, by account, by model and by agent. The *billable* tokens leave out those the model read from its
cache.

Tokens and cost cover all consumption, as budgets and limits count it: that of deleted conversations, and that
of titles, drafts and summaries as well. A deleted account appears with its name. The number of runs covers
only the runs that are still stored.

The tab *Consumption by month* shows the same consumption as a table, with one row for each month, account,
agent, provider, model and purpose. The rows can be filtered and grouped by every column, a group shows its
sums, and the table can be exported to Excel. Of the first and the last month, only the days in the selected
period count.

Cost is shown in the currency of the application. If no exchange rate is stored for a currency, the cost appears
in the currency of the provider, and the overview says so. Enter the rate as the conversion factor of that
currency on the page [Currencies](doc:admin/system/currencies); the overview offers the command *Currencies*
leading there while the rate is missing.
