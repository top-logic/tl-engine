---
description: The view A2A in the section AI of the administration - the agent-to-agent conversations of the application in both directions, with their tasks, messages and tool calls.
order: 70
---

# A2A

The view *A2A* in the section *AI* of the [administration](doc:admin) shows the conversations the
agents of this application have with agents of other applications over the A2A protocol - those other
applications started with us, and those our agents started with them. It is read-only: you watch
the agents talk, you do not join in. Eavesdropping has rarely been this well organized.

Three levels stand side by side: the conversations, the tasks of the selected conversation and the
details of the selected task. On a narrow screen they follow one another, with a breadcrumb to go
back. The view follows the stored data as it changes, so a running conversation updates by itself.

## Conversations

The table *A2A conversations* lists one row per conversation, the latest activity first:

| Column | Meaning |
|--------|---------|
| *Direction* | *Incoming* (another application asked one of our agents) or *Outgoing* (one of our agents asked another application). |
| *Local agent* | The agent of this application taking part. |
| *Remote side* | The other application; for an incoming conversation followed by the account it called with, if that differs. |
| *Topic* | The first message of the conversation. |
| *State of the latest task* | Where the last task stands. |
| *Started*, *Last activity* | When the conversation began and when something last happened in it. |

An outgoing conversation is found through the agent runs of this application that called the
remote agent; it shows up as far as those runs are recorded.

## Tasks

A conversation consists of tasks - one request with its answer, or a longer exchange. The table
*Tasks* lists them with their *State*, *Started*, *Duration (s)* and *Task ID*. The states are
*Submitted*, *Working*, *Waiting for input*, *Waiting for authorization*, *Completed*, *Failed*,
*Cancelled* and *Rejected*.

## Details of a task

- *Messages* - what was said, one row per message, with who said it (*From*) and the *Text*.
- *Tool calls of the run* - the tool calls of the local agent run behind the task: the run that
  answered an incoming task, or the run of our agent that asked. Each row has *Time*, *Tool*,
  *Status*, *Duration (ms)*, *Arguments* and *Result* (or the error message). Long arguments and
  results are cut after 1000 characters.
