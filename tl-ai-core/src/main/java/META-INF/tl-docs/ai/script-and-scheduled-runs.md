---
description: Read before running models or agents from TL-Script or on a schedule - aiChat with its responseFormat (text, json, a JSON schema) and how each provider sends it, how a failed run is reported (TopLogicException, aiAgentRunStatus, aiAgentRunResult, aiAgentRunError), the asynchronous handle of aiAgentChatAsync, the subject argument of aiAgentChat and aiAgentChatAsync, and the scheduler task com.top_logic.ai.chat.sched.AgentTask of tl-chat (agent, prompt, prompt-expression, subject-expression, approval-mode, record-session, session-title, the agent account it runs as, its responsible person, the removed run-as and its migration) with its results and what an unattended run has and lacks, and HeadlessChatRun, the chat run without a window as an account (HeadlessChatRequest, SessionRecord, HeadlessChatOutcome).
order: 69
---

# Agents from TL-Script and the scheduler

## `aiChat`: one exchange with a model

`aiChat(messages, model, responseFormat, tools)` runs one exchange with a model. `model` is a [model reference](doc:ai/providers#model-references), `provider/model` or only `model`, or `null` for the default model. A call without tools is one turn; a call that passes tools gets the default turn limit, because the answer comes after the tool results.

The call acts as the account that executed the script, and `<model-access>` decides which models this account may name: the default model needs no grant, another model does ([run access](doc:ai/security/run-access)). A refused call sends no request and records no run; only the audit log gets a warning. A call without an account, from a system context or a scheduled `ScriptTask`, is refused: a run that names no principal cannot be authorized.

`responseFormat` takes four shapes:

| Argument | Meaning |
|---|---|
| `null` | nothing is asked for; the provider answers as it likes |
| `"text"` | the provider default, stated explicitly |
| `"json"` | some JSON object, with nothing saying which |
| `{name: ..., schema: ..., strict: ...}` | a JSON object satisfying `schema` |

The schema map is the shape worth using: a plain JSON mode still lets the model choose its field names. `name` is what the provider registers the schema under (default `response`); `strict` (default `false`) asks the provider to reject its own output when it does not validate, and needs a schema that closes every object with `additionalProperties: false` and lists every property in `required`. Any other argument - `"yaml"`, a map without `schema` - is refused where it is written, because a caller that asked for JSON and received prose could not tell that its request was dropped.

The value travels as `AgentParams#responseFormat` into `ProviderRequest#responseFormat`, and each request builder spells it in its API's dialect:

| Provider | `"json"` | a schema |
|---|---|---|
| Anthropic Messages | refused - no untyped JSON mode | `output_config.format` = `{type: "json_schema", schema}` |
| OpenAI Responses | `text.format` = `{type: "json_object"}` | `text.format` = `{type, name, strict, schema}` |
| chat completions (OpenAI-compatible, Mistral, xAI, local) | `response_format` = `{type: "json_object"}` | `response_format` = `{type: "json_schema", json_schema: {name, strict, schema}}` |
| Bedrock Converse | refused | refused - the API has no response format |

A refusal is a `ProviderException` of kind `INVALID_REQUEST`, raised while the request is built, so nothing is sent. `TestResponseFormatInRequests` pins every row.

## A failed run is a failure

`aiChat` and `aiAgentChat` throw a `TopLogicException` carrying the provider's error kind and message for every stop reason but `COMPLETE` - a rejected key, a stream error, an exhausted turn limit, a model that answered nothing - after the run has been recorded. The failed run is a row an administrator can look at and an error the caller cannot mistake for an answer.

Both functions are runs of the acting account under its [run limits](doc:ai/limits-and-caching#run-limits). An account at its limit of concurrent runs, or with a spent budget, gets a `RunLimitExceededException` (a `RuntimeException`) before the model is called.

### A run about an object

`aiAgentChat(agent, message, subject)` and `aiAgentChatAsync(agent, message, subject)` take the object the run is about as an optional third argument:

```
aiAgentChat("my-agent", "Which tickets are still open here?", $project)
```

The agent reads the object in the environment block of its run, as the line `- Subject:`, if the calling account may read it. The session of the run gets no subject. See [the subject of a run](doc:ai/environment#the-subject-of-a-run).

In a script that a run executes, for example the script of a tool, the nested run keeps every limit of that run ([nested runs](doc:ai/security/tool-authorization#background-and-delegated-runs)). Without a subject argument it has the subject of that run. A subject argument counts only if that run may read the object ([the read check](doc:ai/environment#the-read-check)).

### Asynchronous runs

`aiAgentChatAsync(agent, message)` starts a run on a background thread and returns a handle at once. The run re-enters the caller's sub-session, so it acts as the calling account, marked as a background run: nobody answers an approval prompt for it, and the `<background-allowlist>` bounds its tools ([tool authorization](doc:ai/security/tool-authorization#background-and-delegated-runs)). It refuses to start from a system context.

- `aiAgentRunStatus($handle)` - `RUNNING`, `COMPLETE`, `ERROR`, `CANCELLED`, `REJECTED`;
- `aiAgentRunResult($handle)` - the answer of a `COMPLETE` run, `null` while it is not finished, and the same exception as `aiChat` for a run that ended otherwise;
- `aiAgentRunError($handle)` - the recorded message without raising it, for a script that stores or shows the failure;
- `aiAgentRunCancel($handle)` - stops the run and its background subagents. It stops every recorded run: also a chat run and a scheduled run (`AgentTask`, below), given the `AgentSession` of its chat, and one background subagent, given the run id of its execution. A task with `record-session="false"` records no execution, so `aiAgentRunCancel` cannot reach its run.

The polling shape never reaches the exception:

```
aiAgentRunStatus($handle) == "COMPLETE" ? aiAgentRunResult($handle) : null
```

The model-based security decides who reads and who stops a run through its handle. A script that applies the access rights of the acting account reads a value of a run only with the right `Read` on the attribute that holds it (`status`, `response`, `errorMessage`, `transcript`), and stops a run (`aiAgentRunCancel`) only with the right `Write` on its attribute `cancelRequested`. Without a grant on the attribute, the right on the run decides. With the [shipped policy](doc:ai/security/administration#the-shipped-access-policy-for-conversations), these are the owner of the run and an administrator; a restricted account, which may only read, cannot stop even its own run. The responsible person of an agent account also stops the runs of that account, by a rule of the engine and not by a grant (see [the agent account](#the-agent-account)). For every other account, each function answers as for an unknown handle (`null`, `false`). A script without access checks (a scheduler task, a privileged function) reads and stops every run. A stop never comes from a run: code that an agent run or an endpoint executes (a tool or a script of a run, for example in `changeData`, a background run, a request to the MCP endpoint) gets `false` from `aiAgentRunCancel`, also for another run of its own person and also without access checks, so a prompt that steers a run cannot stop the runs of the other conversations of its person with this function.

Read a handle in a later request than the one that started the run: the run's session is committed at a revision newer than the one the starting request read, so within that request `aiAgentRunStatus` answers `null`, however long the script waits. In the script console these are two executions in the same session, the handle carried over with `storeInSession` / `loadFromSession`. `aiAgentChat`, which runs inline, cannot be used from the script console for the same reason: its run commits past the revision the console request read, and the request fails rendering the result. `aiResearch` starts a [web research](doc:ai/deep-research#research-without-a-chat-window-airesearch) with the same kind of handle.

## Agents on a schedule

`com.top_logic.ai.chat.sched.AgentTask` (module `tl-chat`) is a scheduler task that puts one prompt to a named agent and records the run as a chat session of the account it runs as - "every hour, have agent X do Y, and let me read afterwards what it did" as configuration. No person starts the run, so it acts as the **agent account** of its agent: an account that an administrator marks with `tl.accounts:Person#agentAccount`, that cannot sign in, and that an administrator links to the agent (the attribute `account` of a configured agent, the reference `tl.ai.core:Agent#account` of a stored one). In `WEB-INF/autoconf/com.top_logic.util.sched.Scheduler.config.xml`:

```xml
<config service-class="com.top_logic.util.sched.Scheduler">
	<instance class="com.top_logic.util.sched.Scheduler">
		<tasks>
			<task class="com.top_logic.ai.chat.sched.AgentTask"
				name="DailyInvoiceSummary"
				agent="Albert"
			>
				<prompt>Summarise the invoices recorded today.</prompt>
				<schedules>
					<daily time-of-day="18:00"/>
				</schedules>
			</task>
		</tasks>
	</instance>
</config>
```

`name`, `enabled`, `schedules` and the rest of the task frame are the engine's (`com.top_logic.util.sched.task.Task.Config`).

| Property | Default | |
|--|--|--|
| `agent` | the entry-point agent | which agent answers; the run acts as the agent account of this agent, which must be allowed to run it, as in the chat |
| `prompt` | - | the message as plain text, written as an element |
| `prompt-expression` | - | TL-Script computing the message, evaluated at the start of every run; configure exactly one of `prompt` and `prompt-expression`, or the task refuses at boot |
| `subject-expression` | - | TL-Script computing the object the run is about, evaluated at the start of every run beside the prompt; the agent reads it as [the subject of the run](doc:ai/environment#the-subject-of-a-run) if the agent account may read it; the recorded session gets no subject. The result is one object, or nothing for a run without a subject; any other result, and an expression that fails, end the run with an error |
| `approval-mode` | `AUTO_APPROVE` | see below |
| `record-session` | `true` | whether the sitting is kept as a chat session of the agent account |
| `session-title` | the task's `name` | the title of that session |

The task goes through the chat, not through `AgentRunner`, because what it leaves behind is a **sitting** - a conversation that the responsible person of the agent account finds in her chat history and can open and read. It runs the sitting with `HeadlessChatRun` (see [below](#a-chat-run-without-a-window)).

### The agent account

At each start the task resolves the agent account of its agent, or of the entry-point agent for a task without `agent`. The roles of the agent account decide the tools and the agents of the run, its model rights the objects, and the session belongs to it. The record of the run names the task as what started it, `task:` and the name of the task, also for a start by hand ([who started a run](doc:ai/security/identity#who-started-a-run)). The run knows no stored skill and, of the stored agents, only those that link its own agent account ([run access](doc:ai/security/run-access#stored-agents-and-skills-under-model-rights)). The task does not start, and its result in the scheduler names the agent, when:

- the agent has no agent account, the linked account does not exist, is no agent account or is locked;
- the run of the agent account would not find an agent that links it, for example because the account may not read its stored agent;
- the task still sets `run-as`. The attribute is removed: remove it. It stays readable for one release, so that the migration can read which account the task ran as;
- `approval-mode="MANUAL"` and the agent account has no responsible person (`tl.accounts:Person#responsiblePerson`), or its responsible person is locked.

An agent account can name a **responsible person**. The responsible person reads the sessions of the agent account in their chat history, with the name of the account, through the role `AiAgentAccountResponsible` ([administration](doc:ai/security/administration#the-shipped-access-policy-for-conversations)), and answers what its runs ask. The responsible person also stops its runs (`aiAgentRunCancel`), by a rule of the engine and not by a grant: a grant on `cancelRequested` would decide in place of the right on the run, and the roles of an application that may write runs would lose their stop. The responsible person cannot send into such a session, rename it or delete it.

On the first start after the update, a migration creates an agent account for each agent that a scheduled task starts, `agent-` and the name of the agent, with the groups and roles of the previous `run-as` account (of `root` for a task without `run-as`), never with the administrator right. The role assignments go to a new group `agent-<name>-roles`, which the account joins: the representative group of an account that the migration creates exists only after the migration commits, so the migration cannot assign a role to the account itself. A person as previous account becomes the responsible person, `root` never. The migration links a stored agent; for a configured agent, the log names the line `account="agent-<name>"` to add to its configuration. A configured agent that names an account already (`account`) that does not exist gets the account under this login name, with the same rights. The log also names a stored agent that its new account may not read: its tasks do not start until the account gets the right. Tasks of one agent that ran as different accounts give the new account no groups and roles. Check the rights of each new account afterwards.

### A chat run without a window

The task runs its sitting with `com.top_logic.ai.chat.run.HeadlessChatRun` (module `tl-chat`), which any background work can call to send one chat message as an account and wait for its end:

```java
HeadlessChatOutcome outcome = HeadlessChatRun.run(
	new HeadlessChatRequest(account, "Summarise the invoices recorded today.",
		new ChatRunOptions(agent, null, false, List.of(), null, subject),
		ApprovalMode.AUTO_APPROVE,
		new SessionRecord("Daily invoice summary", null)),
	cancel);
```

- `account` is a `Person`; the run binds it to the calling thread itself, with security checks on.
- `options` names the agent, model and the object the run is about (`ChatRunOptions#subject()`); `null` for the defaults.
- `SessionRecord` asks for a chat session of the account with that title and, optionally, a subject of the session; `null` records none. A session that cannot be created or activated is a `TopLogicException`, and nothing is sent.
- An approval mode other than `AUTO_APPROVE` waits for the person whom the stored request of a call is addressed to. A run without a `SessionRecord` stores no request, so nobody can answer it: an approval-needing call is declined at once, and `askUser` answers that nobody is there to ask.
- The call blocks until the run ends. Cancelling `cancel` - for example from a timer of the caller, there is no timeout parameter - stops the run through the run's own cancellation token, as the chat's stop button does, never by interrupting its thread; an interrupt of the calling thread and the cancellation of its `CancelScope` do the same.

A `TaskProgressTracker` stands in for the browser window (approval mode, session, conversation state), and `ChatProcessor.sendMessage` is the entry point, so the conversation memory and the recording of a chat run apply to a headless one as well. The `HeadlessChatOutcome` says how the run ended:

| `status` | when |
|--|--|
| `COMPLETED` | the agent finished with a complete answer (`StopReason.COMPLETE`), or a conversation backend answered |
| `INCOMPLETE` | the run worked and ended in order without a complete answer: at a limit (`MAX_TURNS`, `BUDGET_EXHAUSTED`, `OUTPUT_LIMIT`), `NO_ANSWER`, `REJECTED`, `CONTEXT_OVERFLOW` |
| `STOPPED` | the caller's token, or the run's own cancellation: `aiAgentRunCancel`, the stop button of a chat, the agent activity monitor |
| `FAILED` | the run failed with an exception or in its model provider, or a limit of the installation refused it |

Besides the status it carries the `stopReason`, the `answer`, the recorded `session`, and `problem()`, the message for the user of what went wrong.

### Nobody is there

With `approval-mode="AUTO_APPROVE"` the run's tracker is unattended (`TaskProgressTracker#isUnattended()`), which `ChatProcessor` carries into the run's `ToolContext#attended()`:

1. **`askUser` fails at once**: `AskUserTool` answers `error: No user is present in this run ...` instead of parking the agent thread until the interaction timeout, and tells the model to decide and state its assumption, or to stop and say what would have been needed.
2. **The tool ceiling is the background allowlist.** Approval is what makes a write tool safe, and a run that cannot show a prompt has lost it; its security context is built as a background run, so it may do the intersection of the account's grants and the `<background-allowlist>`. Widen that list, not the account's roles, when a scheduled agent is refused a tool it needs.

Approval itself does not block: the run's `ChatApprovalCallback` reads the chat's mode at every call and answers "approved" on the calling thread.

`approval-mode="MANUAL"` declares that a person will answer: the responsible person of the agent account. Any window of hers that shows the chat sees the request (live, and in the `run_state` frame of the chat) and answers it with the chat's `respond` command, although she may only read the chat: her read-only conversation shows the approval and question cards, but no input line. Such a run is attended - it keeps `askUser` and the approval prompt instead of the allowlist - and blocks up to the interaction timeout (30 minutes) per call if nobody is watching, so use it only when somebody is. It needs `record-session="true"` (the default): she answers the stored request of the run, and a run without a session stores none. A task with `approval-mode="MANUAL"` and `record-session="false"` is refused at boot with a configuration error that names the task.

In both modes nobody watches the `prompt-expression` and the `subject-expression`: the task computes them before the run, as a background run of the agent account. A run that an expression starts with `aiCallTool`, `aiAgentChat` or `aiChat` with tools therefore gets only the tools of the `<background-allowlist>`, and `chatStart` refuses ([nested runs](doc:ai/security/tool-authorization#background-and-delegated-runs)).

### Result, overlap, stopping, cluster

- A run with a complete answer is a success. A run that ends at one of its limits or without an answer (`INCOMPLETE`) has not done the job: the task ends as `FAILURE`, with a message naming the stop reason. A failed run ends as `ERROR` with its problem.
- A run started while the previous one of the task is still working is **skipped** and reported as a warning in the scheduler's task table; it is not queued.
- **Stop task** cancels the run's token, as the chat's stop button does, and reports the run as cancelled - also when the stop was requested on another cluster node. It never interrupts the agent thread: an interrupt during a database read closes H2's database file for the whole application. A run stopped with `aiAgentRunCancel` is reported as cancelled too.
- The task is not node-local (`isNodeLocal()` is `false`), so one node of a cluster runs it - a run writes, sends and costs money.

| A scheduled run | |
|--|--|
| has | a principal (the agent account of its agent) with its roles and rights, the tools that account reaches within the background allowlist, the [environment block](doc:ai/environment) with that account's language, time zone and preferences and the statement that no person is present, and a recorded transcript |
| lacks | a person: it cannot ask, cannot show an approval prompt (in the default mode), and has no page - `present` has no window to reach, and the tools that need one say so |

A prompt for such a run should end in a decision, not in a question. If the agent calls `askUser` anyway, the transcript shows where - which is how a scheduled prompt gets fixed. `tl-ai-demo` ships a disabled `AgentTask` in its `Scheduler` configuration (`TestScheduledAgentDemoConfig`).
