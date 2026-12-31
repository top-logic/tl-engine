---
description: Read before evaluating or changing what the application records of a conversation with an agent - the turn object tl.ai.execution:Turn with the user's rating (TurnRating UP/DOWN, ratingNote, ratedAt) and a TL-Script query over the rated answers, the parts of a session and of a run as compositions (AgentSession#executions, #tasks, AgentExecution#interactions, #turns) and what deleting a session deletes, the retention of the sessions of background and script runs (run-retention-days, tl_ai_run_retention_days), the session settings as typed attributes of tl.ai.execution:AgentSession (approvalMode, lastEffort, approvedTools, loadedSkills, newsSeen, lastTaskId), the task list of a conversation as tl.ai.execution:AgentTask objects (blockedBy, AgentTaskMirror), the functions evaluating recorded runs and the recorded consumption over a period (aiActivityRuns, aiActivityPeriodFigures, aiActivityUsage, the charts aiActivity...Chart), and where the administration of the React UI (Administration > AI > Activity) and of the classic UI show the records.
order: 67
---

# What a conversation records

A conversation with an agent is a session (`tl.ai.execution:AgentSession`). Each run of an agent in it is an `AgentExecution`, and each exchange of a run - the user's message and the agent's answer - is a `Turn`. Next to them, the session keeps the settings the user chose in the chat and the task list (plan) of the agent. All of it is written by `AgentExecutionStore` on its writer thread, and all of it is read with the rights of the session: a run, a turn and a task have no rights of their own ([the shipped access policy](doc:ai/security/administration#the-shipped-access-policy-for-conversations)).

`AgentSession#kind` (`tl.ai.execution:SessionKind`) tells how the session was started:

| Kind | Meaning |
|---|---|
| `CHAT` | a conversation in the chat history of its owner; also the run a [scheduled task](doc:ai/script-and-scheduled-runs) starts for an account, and the research of `aiResearch` |
| `BACKGROUND` | a detached run the caller asks for its result: `aiAgentChatAsync`, a call through A2A |
| `SCRIPT` | the recorded call of an agent from TL-Script that waits for the answer (`aiAgentChat`) |

Whether a session is at work, waits or failed is the [status of its runs](#the-status-of-a-run); the session itself has none.

## The parts of a conversation

| Composition | Parts | Back to the whole |
|---|---|---|
| `AgentSession#executions` | the runs, also those of sub-agents | `AgentExecution#session` |
| `AgentSession#tasks` | the [task list](#the-task-list) | `AgentTask#session` |
| `AgentSession#files`, `#documents`, `#screenshots` | what belongs to the conversation as a whole | |
| `AgentExecution#interactions` | the questions and approvals of the run | `InteractionRequest#execution` |
| `AgentExecution#turns` | the turns of the run | `Turn#execution` |

A part is created by adding it to its whole; the reference back is read-only. A set has no order: sort the runs by `startedAt`, the tasks by `ordinal`, the turns by `turnNumber`, or call `executionsOf`, `tasksOf` and `turnsOf` of the `AgentExecutionStore`.

**Deleting.** The parts are deleted with their whole, on whatever way it is deleted: through the store or the chat, with TL-Script (`$session.delete()`), or as a part of an application object that has the session in a composition of its own. A run takes the runs of its sub-agents along (`AgentExecution#parentExecution` has the deletion policy `delete-referer`), also when a single run is deleted. A part cannot be stored without its whole: the column of the whole is mandatory in the table of the part. A memory (`UserMemory`), the usage records and the archived web pages are no parts: they stay, and their reference to the session is cleared.

**Deleting a conversation that is in use.** The chat and `aiSessionDelete` call `AgentExecutionStore.deleteSession`, which after the commit also stops the background subagents of the conversation and lets the chat drop what it holds in memory (`ChangeListener.onSessionDeleted`). A deletion on another way is not observed: a run finds out by itself. It looks for its record about once a second, before each request to the model and after each answer of a person (`CancelSignalObserver`), and counts a deleted one as a request to stop, also while it waits for a worker or for a person:

- The run and its subagents end. An open approval, question or sign-in is taken back in every window, and an answer given after the deletion executes nothing.
- What a run still records after the deletion is dropped without an error. A run that starts after the deletion ends before its first request to the model.
- The run that ends this way stops the other subagents of the conversation and drops what the process holds of it. A subagent that ends does not start a turn of its lead any more, and no other conversation is created.

A deletion that is not committed yet, or is rolled back, changes nothing for the run. What a chat without a run or subagent at work holds in memory stays until the chat is dropped as idle.

A session that is deleted already is no error for `deleteSession`, so two windows or two nodes of a cluster can delete the same one.

## The retention of background and script runs

`run-retention-days` of `AgentExecutionStore` sets how many days a session of the kind `BACKGROUND` or `SCRIPT` is kept after its last activity (`lastUpdated`, or `createdAt` where that is empty). It is set with the environment variable `tl_ai_run_retention_days` (alias `%AI_RUN_RETENTION_DAYS%`). By default it is `0`: nothing is deleted.

Once a day, the first time an hour after the start, each node of the cluster deletes the sessions that are older (`SessionRetention`), each in a transaction of its own and with all its parts. The application log names their number. The usage records stay and have [a retention of their own](doc:ai/limits-and-caching#the-usage-ledger).

- **A session in use is kept**: one with a run that waits or works, or with a question or approval nobody has answered. It is deleted by a later cleanup, once it is no longer in use.
- **Chats are never deleted automatically.** A session of the kind `CHAT` belongs to its user, who deletes it in the chat. That includes the runs a [scheduled task](doc:ai/script-and-scheduled-runs) starts for an account and the research of `aiResearch`: both appear in the chat history of the account. An administrator deletes a single one [in the administration](#in-the-administration).
- **A deleted session is still in the history of the knowledge base.** What it contained leaves the database only when the history is compacted (`CompactHistoryTask`) beyond the time of the deletion. Where contents have to be gone after a certain time, configure both.

## The turn

A turn (`tl.ai.execution:Turn`, table `AgentTurn`) is a part of its run (`AgentExecution#turns`). Its attributes:

| Attribute | Content |
|---|---|
| `turnId`, `turnNumber` | the ID the conversation knows the turn by, and its number in the conversation, counted from 1 |
| `startedAt`, `model`, `provider` | when the turn started and which model of which provider answered |
| `inputTokens`, `outputTokens`, `thinkingTokens`, `cacheReadTokens`, `cacheWriteTokens` | what the turn billed |
| `question`, `answer` | the text the user wrote and the text the agent answered |
| `rating`, `ratingNote`, `ratedAt` | the user's rating of the answer (`tl.ai.execution:TurnRating`, `UP` or `DOWN`), the text written with it, and when |
| `content` | the further parts of the turn (tool calls, thinking, system events, the files of the message, ...) as JSON |

The derived attribute `AgentExecution#transcriptHtml` renders the turns of a run as a readable transcript, in which the texts of users, models and tools name their invisible characters by their code (`U+202E`). A reloaded chat rebuilds its conversation from the turns of the session's top-level runs (`AgentExecutionStore.conversationTurns`); the turns of a subagent's run are not part of the conversation.

**Files.** The files a user sent with a message are `tl.ai.execution:AgentFile` objects in `AgentSession#files`. The turn records identifier, name, type and size of each (`Part.FilePart`), not the content. The transcript therefore still names a file that was deleted. The chat shows the files at the message, also after a reload ([attachments](doc:ai/chat-ui#attachments)).

**Rating.** The thumbs of an answer in the chat write the rating to its turn (`ChatHistoryService.rate`, `AgentExecutionStore.rateTurn`): rating, note and time are set together, and withdrawing a rating clears all three. Regenerating an answer or editing an earlier message drops the turns that follow, with their ratings (`AgentExecutionStore.truncateConversation`).

**Evaluating ratings.** Since a rating is an attribute of a model object, the rated answers are a query away, e.g. in a table of a view or in a script. All rated turns:

```
all(`tl.ai.execution:Turn`).filter(t -> $t.get(`tl.ai.execution:Turn#rating`) != null)
```

The answers rated down, grouped by the model that gave them, with the question, the answer and the user's note at hand on each turn:

```
all(`tl.ai.execution:Turn`)
	.filter(t -> $t.get(`tl.ai.execution:Turn#rating`) == `tl.ai.execution:TurnRating#DOWN`)
	.groupBy(t -> $t.get(`tl.ai.execution:Turn#model`))
```

A script that applies the access rights of the acting account sees only the turns of the sessions it may read; an administrator and a script without access checks see all.

**The token count of a chat** is the sum over its top-level runs (`ChatHistoryService.tokenUsage`), computed from the runs rather than stored on the session, so it stays right after a truncation.

## The status of a run

`AgentExecution#status` (`tl.ai.execution:ExecutionStatus`):

| Status | Meaning |
|---|---|
| `WAITING` | the message of a chat is recorded, its run waits for a worker ([the chat pool](doc:ai/limits-and-caching#the-chat-pool)). `startedAt` is the time of the send until the run starts, `durationSeconds` is empty |
| `RUNNING` | the agent works |
| `COMPLETE` | the agent answered |
| `ERROR` | the run failed, or the process ended while it ran or waited |
| `CANCELLED` | somebody stopped the run, also while it waited |
| `REJECTED` | a limit refused or ended the run, or its answer was refused |

A run that ended without having started has its end as `startedAt`, so the time it waited is no duration.

## The session settings

What the user chose for a conversation in the chat is stored as typed attributes of the session, so that the chat restores it when the conversation is opened again:

| Attribute | Content |
|---|---|
| `approvalMode` | whether the tool calls ask for the user's approval (`tl.ai.execution:ApprovalMode`, `MANUAL` or `AUTO_APPROVE`); written when the session is created, `MANUAL` unless a mode was chosen for it |
| `lastEffort` | the effort the user chose last; empty for the agent's default |
| `approvedTools` | the tools the user approved for the rest of the conversation |
| `loadedSkills` | the skills loaded into the conversation, in load order (see [tools and skills](doc:ai/tools-and-skills)) |
| `newsSeen` | when a window of the owner last showed the conversation while a background subagent of it had ended; a subagent run that ended later makes the activity of the conversation `news` (`ChatScriptFunctions.activity`) |
| `lastTaskId` | the highest ID a task of the plan was given, so that a new task never reuses the ID of a deleted one |

The agent and the model are no settings of the session: the chat reads them from its last top-level run, the agent from `AgentExecution#agentName`, the model from the last turn. That is the model chosen for the run; `AgentExecution#model` names the one a failover switched to.

The chat writes a setting only when it changed (`AgentExecutionStore.saveSettings`), and none of them moves `lastUpdated`: opening a conversation is no activity in it. `newsSeen` moves only when there is news to see (`AgentExecutionStore.markNewsSeen`).

## The task list

The task list an agent keeps with its task tools is stored as `tl.ai.execution:AgentTask` objects of the session (`AgentSession#tasks`), one per task: `taskId`, `subject`, `content`, `activeForm` (the task as the agent words it while working on it), `status`, `owner` (the agent working on it, empty for the agent of the conversation), `ordinal` (the position in the plan) and `blockedBy`, the tasks of the same plan that must be completed first. `lastTouchedByExecution` names the run that changed the task last.

`AgentTaskMirror` writes every change of the plan through to these objects (`AgentExecutionStore.syncTasks`), in one transaction: it creates and updates the tasks, then sets their dependencies, then deletes the tasks the plan no longer has. Deleting a task removes it from the `blockedBy` of the others. When a conversation is opened again, `AgentTaskMirror.restore` rebuilds the plan from the objects, and the chat shows it as before.

## Evaluating runs

The TL-Script functions `aiActivity...` (`AgentActivityFunctions`, module `tl-ai-core`) evaluate a period, from two sources:

- **The recorded runs** give the lists of runs, sessions and questions, the numbers of runs and failures in `aiActivityPeriodFigures`, and the charts of the runs by outcome (`aiActivityRunsPerDayChart`) and of the agents with the most runs (`aiActivityTopAgentsChart`). A deleted conversation takes its runs with it.
- **[The usage ledger](doc:ai/limits-and-caching#the-usage-ledger)** gives everything about consumption: the figures `tokens`, `cachedTokens` and `cost` of `aiActivityPeriodFigures`, the charts of tokens (`aiActivityTokensPerDayChart`, `aiActivityTokensByModelChart`, `aiActivityTokensByAgentChart`) and cost (`aiActivityCostPerDayChart`, `aiActivityCostByModelChart`, `aiActivityCostByAgentChart`, `aiActivityCostByAccountChart`), and the rows of `aiActivityUsage`. It counts what the budgets count: also deleted conversations, regenerated answers, titles, drafts and summaries. The database sums the records, so a long period loads no objects.

The charts are Chart.js configurations for a classic `<chartjs>` as well as a React `<chart>`. `aiActivityUsage` returns one dictionary for each month, account, agent, provider, model and purpose, with the keys `month` (such as `2026-03`), `account`, `agent`, `provider`, `model`, `purpose`, the five kinds of tokens, `tokens` as the budgets count them, `cost` and `currency`. A cost is converted at the rate of its day; days without a rate have a row of their own in US dollars.

In a script with access checks, the access rights decide. A list contains only the runs, sessions and questions the acting account may read, and a figure or chart of the runs leaves out every run of which the account may not read a value it needs. The consumption is one sum over all accounts, so it takes the right to read `tl.ai.execution:UsageRecord` through a role on the security root; other accounts get no consumption at all, also not their own. The cost additionally follows a restriction of `UsageRecord#cost`. An administrator and a script without access checks see all. The number of failed runs of the last 7 days:

```
aiActivityPeriodFigures(aiActivityPeriod(7))["failures"]
```

What belongs to one object is a derived attribute of it, e.g. `AgentExecution#durationSeconds`, `AgentExecution#tokenCount`, `AgentSession#costTotal` or `InteractionRequest#waitingMinutes`.

## In the administration

The React administration shows these records under *Administration > AI > Activity*, read-only but for the request to cancel a run that works or waits and the deletion of sessions. One selection of the period applies to all tabs:

- *Overview*: what is running and what waits for an answer now, and the failures, runs, tokens and costs of the period, each figure with the list behind it. The list behind the tokens shows the runs that are still stored, so its sum can be lower than the figure.
- *Sessions*: the sessions of the period; the details hold the data of the session, its settings and its runs. *Delete* deletes the selected sessions of any kind after a confirmation, also several at once and also one in use, whose runs are stopped. It calls `aiSessionDelete`, which requires `Write` on each session: an administrator has it on all of them, the owner on the own ones.
- *Runs*: the runs of the period; the details hold the data of the run with its [environment](doc:ai/environment#what-an-administrator-sees), its transcript, its turns with tokens, rating and rating note, and its sub-agents.
- *Questions*: the questions the agents asked, with the person who is to answer and the waiting time.
- *Consumption*: the runs, tokens and costs of the period as charts.
- *Consumption by month*: the rows of `aiActivityUsage` as a table to filter, group and export, e.g. for a billing.

[The AI administration](doc:ai/administration-views) describes the section and how an application extends it. The agent activity monitor of the classic UI (`tl-ai-classic`) shows the same records with the same functions. Its session table also has *Delete* for one or several selected sessions, under the same rule; the details show a single selected session.
