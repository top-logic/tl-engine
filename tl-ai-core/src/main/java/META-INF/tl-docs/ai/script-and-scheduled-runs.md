---
description: Read before running models or agents from TL-Script, on a schedule or from Java without a chat window, or before passing a run's approvals and questions to a person by the application's own way - aiChat with files in a message (binary data, images, PDFs), its tools, its output limit maxTokens, how much the model thinks (reasoningEffort), what the call records and its responseFormat (text, json, a JSON schema) and how each provider sends it, what a cancelled job or task does to the call it waits for (WaitingCaller), how a failed run is reported, also one cut off at the output limit (TopLogicException, aiAgentRunStatus, aiAgentRunResult, aiAgentRunError), the asynchronous handle of aiAgentChatAsync, the subject argument of aiChat, aiAgentChat, aiAgentChatAsync and aiCallTool, aiRunSubject() in the script of a tool, the scheduler task com.top_logic.ai.chat.sched.AgentTask of tl-chat (agent, prompt, prompt-expression, subject-expression, run-as, approval-mode, record-session, session-title) with its results and what an unattended run has and lacks, HeadlessChatRun, the chat run without a window as an account (start with its CompletionStage, run for a caller that waits, HeadlessChatRequest, SessionRecord, HeadlessChatOutcome) and its cancellation token after the end, and an application's own way to the person (a messaging system, e-mail) - the listener component of HeadlessChatRequest, InteractionListener (approvalAsked, questionAsked, ended, InteractionAnswer), the answer through AccountRuns.respond with its result, the thread and context of the listener calls and of the end callbacks, subagents after the end, and the limit in a cluster.
order: 69
---

# Agents from TL-Script and the scheduler

## `aiChat`: one exchange with a model

`aiChat(messages, model, responseFormat, tools, maxTokens, reasoningEffort, subject)` runs one exchange with a model. `model` is a [model reference](doc:ai/providers#model-references), `provider/model` or only `model`, or `null` for the default model. A call without tools is one turn; a call that passes tools gets the default turn limit, because the answer comes after the tool results.

`maxTokens` is the most tokens the model may answer with, its thinking included. Without it the call has the output limit of the model from the model catalog, like an agent; a larger value is cut to that limit, zero or less is refused before a request is sent. A model whose output limit the catalog does not know is asked without limit, or for what its context window leaves where the protocol requires a limit ([output limit and context window](doc:ai/providers#output-limit-and-context-window)):

```
aiChat(["Transcribe the document as JSON.", $document], responseFormat: "json", maxTokens: 20000)
```

`reasoningEffort` is how much the model thinks before it answers: `none`, `minimal`, `low`, `medium`, `high`, `xhigh` or `max`. A classification or an extraction often needs no thinking, and answers faster and cheaper without it:

```
aiChat(["Is this message a complaint? Answer only with yes or no.", $text], reasoningEffort: "none")
```

The scale is the same for every model. A model that does not offer the wished effort gets the nearest one it offers, and for a model whose reasoning cannot be controlled the call runs without the setting; the log tells both ([reasoning effort](doc:ai/providers#reasoning-effort)). A value outside the scale is refused before a request is sent. Without the argument, the request does not mention the reasoning, and the model decides. `aiAgentChat` has no such argument: an agent has its property `reasoning-effort`.

`tools` names the tools the model may call, by their qualified names: `{factory}.{tool}`, or `{factory}__{tool}` as `aiTools()` lists them. Unknown names fail the call before a request is sent, with an error that names all of them. A tool that exists but that the account may not use is no such error: the tool access policy withholds it from the model and refuses a call of it ([tool authorization](doc:ai/security/tool-authorization)):

```
aiChat(["Which modules does the model have?"], tools: ["model-browser.listModules"])
```

`subject` is the object the call is about. A tool written in TL-Script reads it with `aiRunSubject()`, and derives from it what it may offer, see [a limit from the subject](doc:ai/extensibility#a-limit-from-the-subject-of-the-run). The model is not told the object: what it must know stands in the messages.

```
aiChat(["Choose a category for this ticket.", $text], tools: ["my-tools.listCategories"], subject: $ticket)
```

The call acts as the account that executed the script, and `<model-access>` decides which models this account may name: the default model needs no grant, another model does ([run access](doc:ai/security/run-access)). A refused call sends no request and records no run; only the audit log gets a warning. A call without an account, from a system context or a scheduled `ScriptTask`, is refused: a run that names no principal cannot be authorized.

### What the call records

A call is recorded as a run with the agent name `ai.chat`, in a session of its own that belongs to the acting account. The record holds:

- the messages of the call: each user message with the assistant message that follows it is a turn, and the last turn holds the answer;
- the system message, as the [environment](doc:ai/environment#what-an-administrator-sees) of the run;
- the thinking, as far as the provider reports it, the tool calls with their results, and the answer;
- the tokens, the thinking tokens among them, and the cost.

The record is also written when the call fails or its answer is cut off. An attachment is recorded by its name and content type, never with its content; the same holds for `aiAgentChat` and `aiAgentChatAsync`. A call that is refused before the model is asked records nothing.

An administrator reads the record under *Administration > AI > Activity > Runs*. The owner of the session has the rights of [the shipped access policy](doc:ai/security/administration#the-shipped-access-policy-for-conversations). The record is kept until its session is deleted: with `aiSessionDelete`, by an administrator, or after [the retention of background and script runs](doc:ai/recorded-conversations#the-retention-of-background-and-script-runs), which is switched off by default.

### Attachments in a message

The content of a message is a text, binary data, or a list of both; `aiAgentChat` and `aiAgentChatAsync` take the same as their message:

```
aiChat([{"role": "user", "content": ["Compare the offer with the invoice.", $offer, $invoice]}])
```

Binary data holding text is inlined. An image (PNG, JPEG, GIF, WebP) and a PDF are sent as such, together with the name of the binary data, so the prompt can refer to the files by name ([file names of attachments](doc:ai/providers#file-names-of-attachments)). Any other content type is refused with an error naming it.

### Response format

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

An answer cut off at the output limit is a failure too, also when it holds text: the message names the limit and where it comes from (`maxTokens`, *Max. Tokens* of the agent, `max-output` in `<model-overrides>`). If the provider reports how many tokens the cut-off answer spent on thinking, the message names them as well: a lower reasoning effort leaves more for the answer. An answer cut off because input and answer fill the context window says so instead, since a higher limit does not help there ([the end at the output limit](doc:ai/agent-loop#the-end-at-the-output-limit)).

Both functions are runs of the acting account under its [run limits](doc:ai/limits-and-caching#run-limits). An account at its limit of concurrent runs, or with a spent budget, gets a `RunLimitExceededException` (a `RuntimeException`) before the model is called.

### When the caller is cancelled

`aiChat`, `aiAgentChat` and `aiCallTool` make their caller wait. A caller that can be cancelled runs in a `CancelScope` bound to its thread: the script of a `<start-job cancelable="true">`, a scheduled task, a tool of another run. Cancelling it cancels what it waits for, also while the model has not answered yet:

- the request to the model, or the wait of the tool, ends;
- the run is recorded as `CANCELLED`, without an error message;
- the call ends with the cancellation of the caller (an `AbortExecutionException`, in a tool of a run a `CancellationException`), not with the `TopLogicException` of a failed run. So the job ends as cancelled.

A script can catch the cancellation with `try()`, to return what it got so far. Another call of one of the functions then ends at once with the same cancellation, and starts no run.

The connection is made by `WaitingCaller`; a Java caller that runs an agent on its own thread and waits for it uses the same class. A run that goes on without its caller is not connected: `aiAgentChatAsync` and `aiResearch` are ended with `aiAgentRunCancel`. That function also stops a run of `aiChat` or `aiAgentChat` from outside; its caller is not cancelled then, and gets the `TopLogicException` of a run without an answer.

### A run about an object

`aiAgentChat(agent, message, subject)`, `aiAgentChatAsync(agent, message, subject)`, `aiChat(..., subject)` and `aiCallTool(tool, parameters, subject)` take the object the run is about as their optional last argument:

```
aiAgentChat("my-agent", "Which tickets are still open here?", $project)
```

The agent reads the object in the environment block of its run, as the line `- Subject:`, if the calling account may read it. `aiChat` has no environment block, and does not tell the model the object. In each of these runs, `aiRunSubject()` gives the object to the script of a tool ([the subject in a script](doc:ai/environment#the-subject-in-a-script)). The session of the run gets no subject. See [the subject of a run](doc:ai/environment#the-subject-of-a-run).

In a script that a run executes, for example the script of a tool, the nested run keeps every limit of that run ([nested runs](doc:ai/security/tool-authorization#background-and-delegated-runs)). Without a subject argument it has the subject of that run. A subject argument counts only if that run may read the object ([the read check](doc:ai/environment#the-read-check)).

### Asynchronous runs

`aiAgentChatAsync(agent, message)` starts a run on a background thread and returns a handle at once. The run re-enters the caller's sub-session, so it acts as the calling account, marked as a background run: nobody answers an approval prompt for it, and the `<background-allowlist>` bounds its tools ([tool authorization](doc:ai/security/tool-authorization#background-and-delegated-runs)). It refuses to start from a system context.

- `aiAgentRunStatus($handle)` - `RUNNING`, `COMPLETE`, `ERROR`, `CANCELLED`, `REJECTED`; a chat run whose message waits for a worker (`ExecutionStatus#WAITING`) answers `RUNNING`, too;
- `aiAgentRunResult($handle)` - the answer of a `COMPLETE` run, `null` while it is not finished, and the same exception as `aiChat` for a run that ended otherwise;
- `aiAgentRunError($handle)` - the recorded message without raising it, for a script that stores or shows the failure;
- `aiAgentRunCancel($handle)` - stops the run and its background subagents. It stops every recorded run: also a chat run and a scheduled run (`AgentTask`, below), given the `AgentSession` of its chat, and one background subagent, given the run id of its execution. A task with `record-session="false"` records no execution, so `aiAgentRunCancel` cannot reach its run.

The polling shape never reaches the exception:

```
aiAgentRunStatus($handle) == "COMPLETE" ? aiAgentRunResult($handle) : null
```

The model-based security decides who reads and who stops a run through its handle. A script that applies the access rights of the acting account reads a value of a run only with the right `Read` on the attribute that holds it (`status`, `response`, `errorMessage`, and for the transcript `transcriptHtml`, which shows the same turns), and stops a run (`aiAgentRunCancel`) only with the right `Write` on its attribute `cancelRequested`. Without a grant on the attribute, the right on the run decides. With the [shipped policy](doc:ai/security/administration#the-shipped-access-policy-for-conversations), these are the owner of the run and an administrator; a restricted account, which may only read, cannot stop even its own run. For every other account, each function answers as for an unknown handle (`null`, `false`). A script without access checks (a scheduler task, a privileged function) reads and stops every run.

Read a handle in a later request than the one that started the run: the run's session is committed at a revision newer than the one the starting request read, so within that request `aiAgentRunStatus` answers `null`, however long the script waits. In the script console these are two executions in the same session, the handle carried over with `storeInSession` / `loadFromSession`. `aiAgentChat`, which runs inline, cannot be used from the script console for the same reason: its run commits past the revision the console request read, and the request fails rendering the result. `aiResearch` starts a [web research](doc:ai/deep-research#research-without-a-chat-window-airesearch) with the same kind of handle. It takes a `subject`, too.

## Agents on a schedule

`com.top_logic.ai.chat.sched.AgentTask` (module `tl-chat`) is a scheduler task that puts one prompt to a named agent and records the run as a chat session of the account it runs as - "every hour, have agent X do Y, and let me read afterwards what it did" as configuration. In `WEB-INF/autoconf/com.top_logic.util.sched.Scheduler.config.xml`:

```xml
<config service-class="com.top_logic.util.sched.Scheduler">
	<instance class="com.top_logic.util.sched.Scheduler">
		<tasks>
			<task class="com.top_logic.ai.chat.sched.AgentTask"
				name="DailyInvoiceSummary"
				agent="Albert"
				run-as="sales-robot"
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
| `agent` | the entry-point agent | which agent answers; the `run-as` account must be allowed to run it, as in the chat |
| `prompt` | - | the message as plain text, written as an element |
| `prompt-expression` | - | TL-Script computing the message (or the name of a Java class implementing `AgentTask.Config.PromptComputation`), evaluated at the start of every run; configure exactly one of `prompt` and `prompt-expression`, or the task refuses at boot |
| `subject-expression` | - | TL-Script computing the object the run is about (or the name of a Java class implementing `AgentTask.Config.SubjectComputation`), evaluated at the start of every run beside the prompt; the agent reads it as [the subject of the run](doc:ai/environment#the-subject-of-a-run) if the `run-as` account may read it; the recorded session gets no subject. The result is one object, or nothing for a run without a subject; any other result, and an expression that fails, end the run with an error |
| `run-as` | `root` | the account the run acts as: its roles decide the tools and agents, its access rights the objects, and the recorded session belongs to it |
| `approval-mode` | `AUTO_APPROVE` | see below |
| `record-session` | `true` | whether the sitting is kept as a chat session of that account |
| `session-title` | the task's `name` | the title of that session |

The task goes through the chat, not through `AgentRunner`, because what it leaves behind is a **sitting** - a conversation in the account's chat history a person can open, read and continue.

### A chat run without a window

The task runs its sitting with `com.top_logic.ai.chat.run.HeadlessChatRun` (module `tl-chat`), which any background work can call to send one chat message as an account. `start` sends it and returns at once; the run reports its end itself:

```java
HeadlessChatRun.start(
	new HeadlessChatRequest(account, "Summarise the invoices recorded today.",
		new ChatRunOptions(agent, null, false, List.of(), null, subject),
		ApprovalMode.AUTO_APPROVE,
		new SessionRecord("Daily invoice summary", null),
		null),
	cancel)
	.thenAccept(outcome -> report(outcome));
```

- `account` is a `Person`. The run acts as this account with security checks on, on a worker of the chat runs, from any calling thread - a thread without an interaction, a system context, or a job that works for a window, also the window of another user (a `JobRunner` job of `<start-job>`). It belongs to no window: it runs in a session of its own with the account's language and time zone, and its tools reach no window, not even the one its job works for.
- `options` names the agent, model and the object the run is about (`ChatRunOptions#subject()`); `null` for the defaults.
- `SessionRecord` asks for a chat session of the account with that title and, optionally, a subject of the session; `null` records none. A session that cannot be created is a `TopLogicException`, and nothing is sent.
- The last argument is the application's listener of the run's approvals and questions, `null` for none. See [the application's own way to the person](#the-applications-own-way-to-the-person).
- `start` returns a `CompletionStage<HeadlessChatOutcome>`. It completes once the run has ended and its chat state is released, never exceptionally: a failed run ends as `FAILED`. What the caller attaches to it runs on the run's queue (see "Thread and context of the calls" below), not on the run's worker; attached to a stage that is already complete, it runs at once on the attaching thread. A run the installation has no room for is complete at once, as `FAILED`.
- Cancelling `cancel` - for example from a timer of the caller, there is no timeout parameter - stops the run through the run's own cancellation token, as the chat's stop button does, never by interrupting its thread, and completes the stage with `STOPPED` at once.
- The token stays in effect after the run has ended: cancelling it then stops the background subagents the run started and that still work, and their open approvals and questions end as `CANCELLED`. This applies to every run without a window, with or without a listener. Only a run with a `SessionRecord` has background subagents. An application whose timer cancels the token stops the timer after the end if the subagents should go on. Pass `CancellationToken.UNCANCELLABLE` for a run nobody stops.
- `HeadlessChatRun.run(request, cancel)` is the same for a caller that has to wait, such as the scheduled task: it blocks until the stage is complete and returns the outcome. An interrupt of the calling thread and the cancellation of its `CancelScope` stop the run as the token does and return `STOPPED`, without cancelling the token.

The run belongs to the conversation (`ConversationRuntime`, which holds the approval mode, the session and the conversation state), and `ChatProcessor.sendMessage` is the entry point, called with a `RunOrigin` that names no window sub-session, so the conversation memory and the recording of a chat run apply to a headless one as well. Every chat run, in a window or not, acts as the account its origin names (`RunOrigin#account()`), never as the person of the sub-session it is derived from; in a window that account is the window's user. An origin that names no account refuses the send. The `HeadlessChatOutcome` says how the run ended:

| `status` | when |
|--|--|
| `COMPLETED` | the agent finished with a complete answer (`StopReason.COMPLETE`), or a conversation backend answered |
| `INCOMPLETE` | the run worked and ended in order without a complete answer: at a limit (`MAX_TURNS`, `BUDGET_EXHAUSTED`, `OUTPUT_LIMIT`), `NO_ANSWER`, `REJECTED`, `CONTEXT_OVERFLOW` |
| `STOPPED` | the caller's token, or the run's own cancellation: `aiAgentRunCancel`, the stop button of a chat, *Request cancellation* in the agent activity of the administration |
| `FAILED` | the run failed with an exception or in its model provider, or a limit of the installation refused it |

Besides the status it carries the `stopReason`, the `answer`, the recorded `session`, and `problem()`, the message for the user of what went wrong.

### The application's own way to the person

An application can reach a person by a way of its own, for example a company messaging system or e-mail. The person starts a run there, and gets and answers its approvals and questions there. The engine does not know this way. It gives the application three things: a listener of the run's requests, the method that gives an answer to the run, and the run's cancellation token.

```java
InteractionListener toPerson = new InteractionListener() {
	@Override
	public void approvalAsked(PendingApproval approval) {
		ApprovalRequest request = approval.request();
		myMessenger.askApproval(person, approval.id(), request.toolName(), request.arguments(),
			request.mode(), request.displayReason(), approval.askedBy());
	}

	@Override
	public void questionAsked(UserInteractionRequest question) {
		myMessenger.askQuestion(person, question.getId(), question.getQuestion(), question.getOptions(),
			question.isMultiSelect(), question.getAskedBy());
	}

	@Override
	public void ended(String requestId, InteractionAnswer answer) {
		myMessenger.closeRequest(person, requestId, answer.state(), answer.answeredVia());
	}
};

HeadlessChatRun.start(
	new HeadlessChatRequest(person, text, null, ApprovalMode.MANUAL,
		new SessionRecord("Request from my messenger", null), toPerson),
	cancel)
	.thenAccept(outcome -> myMessenger.tell(person, outcome.answer()));
```

And when a reply of the person comes in on that way:

```java
boolean taken = AccountRuns.respond(sender, requestId, AccountRuns.APPROVED, null, null, "my-messenger");
if (!taken) {
	myMessenger.tell(sender, "This request has already ended.");
}
```

**The listener.** `HeadlessChatRequest` takes it as its component `listener` (`InteractionListener`, package `com.top_logic.ai.core.agent.approval`). A run with a listener always asks the person and is always recorded in a chat of the person. The constructor of `HeadlessChatRequest` therefore throws an `IllegalArgumentException` for a listener together with `ApprovalMode.AUTO_APPROVE` or without a `SessionRecord`, and the run does not start. The run acts as the person, with the person's rights, and asks before each change as in the chat window.

| Method | Called when | What it gets |
|--|--|--|
| `approvalAsked(PendingApproval)` | the run waits for the decision on a tool call | `id()`, and in `request()` the tool (`toolName()`), its `arguments()`, the kind of change (`mode()`, a `ToolMode`), the reason (`displayReason()`) and the time limit (`timeout()`) |
| `questionAsked(UserInteractionRequest)` | the run waits for the answer to an `askUser` question | `getId()`, the text (`getQuestion()`), a short label (`getHeader()`), the type (`text` or `choice`), the options (`getOptions()`, a list of `InteractionOption` with `label` and `description`) and whether several options are allowed (`isMultiSelect()`) |
| `ended(requestId, InteractionAnswer)` | a request ended | the `state()` (`RESOLVED`, `TIMED_OUT` or `CANCELLED`), and for an answer the `response()`, the `comment()` of a rejection, the `ownWords()` of a choice and the way it came (`answeredVia()`) |

`askedBy()` of a `PendingApproval` and `getAskedBy()` of a question name the background subagent that asks (`InteractionAsker`: `subagentId`, `agentName`), `null` when the run itself asks. The listener gets every request of the run and of its background subagents. It hears of a request when the request can already be answered, and of its end exactly once, after the request. `ended` comes for every way of the end: an answer from the application, an answer in a chat window, the timeout (`InteractionTimeoutService`, 30 minutes by default) and a stop. A chat window answers with the way `AccountRuns.ANSWERED_IN_CHAT` (`"chat"`).

**Thread and context of the calls.** The engine never calls the listener on the thread of the run. Each run has its own queue: the calls of one run come one after the other, in the order in which the stores of the run and its subagents report them, on a daemon thread of a pool of `tl-chat`. A listener may therefore take its time to send a message; a slow call delays only the later calls of the same run, not the run. Calls of different runs can come at the same time on different threads, so a listener that several runs share must be thread-safe. An exception of the listener is logged; the run and the later calls go on. The calls run in a system context: not as the person, and not in the person's language. A text for the person is therefore written in the person's language by the application itself. What the application attached to the stage of `start` runs on the same queue, after every call the listener got before the run ended.

**Subagents after the end.** A background subagent can work on, and ask, after the run has ended. The listener gets calls until the run and its last subagent have ended. A subagent that starts only after the end of the run has no chat window left to record `APPROVED_FOR_SESSION` in; for its approvals, this answer approves the one call only.

**The answer.** The application gives the person's answer to the run with `AccountRuns.respond(responder, requestId, response, comment, ownWords, answeredVia)` (package `com.top_logic.ai.chat.api`), the same method the chat window uses.

- `responder` is the person who answers. The engine takes an answer only from the person of the run. Which person wrote a message on the application's way is for the application to find out: it maps the sender to a `Person`.
- `response` for an approval is `AccountRuns.APPROVED`, `AccountRuns.APPROVED_FOR_SESSION` or `AccountRuns.REJECTED`. `APPROVED_FOR_SESSION` approves the tool of the request for the rest of the chat. For a question it is any text, also an empty one when the person only wrote in their own words; `null` is refused.
- For a choice, `response` is the text the run passes to the model as it is: the engine does not check it against the options. The chat window sends the labels of the picked options, joined by `", "`, and what the person typed beside them as `ownWords`. Use the same form, so that the model reads an answer of the application as it reads one from the chat.
- `comment` is the reason of a rejection, `null` for none. `ownWords` is for a choice only; pass `null` otherwise.
- `answeredVia` names the way of the answer, for example `"my-messenger"`; it must not be empty. The conversation log keeps it with every decision on an approval.
- A response that does not fit the kind of request, and an empty `answeredVia`, throw an `IllegalArgumentException`. The request stays open.

The result is `true` when this call ended the request. It is `false` when the request had already ended (answered, timed out, stopped), when the run has ended, and when another account answers. The result does not tell these cases apart, so that an answer says nothing about which requests exist. How a request ended comes from `ended`. The first answer counts, whatever way it comes: the person can answer each request in a chat window of the application too, and an answer on the other way afterwards returns `false`. Every chat window of the person closes its card when the request ends ([the chat UI](doc:ai/chat-ui)).

The answer exists only in Java. There is no TL-Script function and no tool for it, so an agent cannot answer its own requests.

**Stopping.** The person stops the run in the chat window as before. The application stops a run it started through its cancellation token, also after its end (see above); open requests then end as `CANCELLED`.

**Cluster.** The waiting requests are known only on the node where the run works. The application gives the answer on that node; an answer on another node returns `false` (#30739).

### Nobody is there

With `approval-mode="AUTO_APPROVE"` the run's origin is unattended (`RunOrigin#unattended()`), which `ChatProcessor` carries into the run's `ToolContext#attended()`:

1. **`askUser` fails at once**: `AskUserTool` answers `error: No user is present in this run ...` instead of parking the agent thread until the interaction timeout, and tells the model to decide and state its assumption, or to stop and say what would have been needed.
2. **The tool ceiling is the background allowlist.** Approval is what makes a write tool safe, and a run that cannot show a prompt has lost it; its security context is built as a background run, so it may do the intersection of the account's grants and the `<background-allowlist>`. Widen that list, not the account's roles, when a scheduled agent is refused a tool it needs.

Approval itself does not block: the run's `ChatApprovalCallback` reads the chat's mode at every call and answers "approved" on the calling thread.

`approval-mode="MANUAL"` declares that a person will answer: any window of the `run-as` account sees the request in the `run_state` frame of its chat and answers it with the chat's `respond` command. Such a run is attended - it keeps `askUser` and the approval prompt instead of the allowlist - and blocks up to the interaction timeout (30 minutes) per call if nobody is watching, so use it only when somebody is.

In both modes nobody watches the `prompt-expression` and the `subject-expression`: the task computes them before the run, as a background run of the `run-as` account. A run that an expression starts with `aiCallTool`, `aiAgentChat` or `aiChat` with tools therefore gets only the tools of the `<background-allowlist>`, `aiResearch` researches for the `run-as` account only, and `chatStart` refuses ([nested runs](doc:ai/security/tool-authorization#background-and-delegated-runs)).

### Result, overlap, stopping, cluster

- A run with a complete answer is a success. A run that ends at one of its limits or without an answer (`INCOMPLETE`) has not done the job: the task ends as `FAILURE`, with a message naming the stop reason. A failed run ends as `ERROR` with its problem.
- A run started while the previous one of the task is still working is **skipped** and reported as a warning in the scheduler's task table; it is not queued.
- **Stop task** cancels the run's token, as the chat's stop button does, and reports the run as cancelled - also when the stop was requested on another cluster node. It never interrupts the agent thread: an interrupt during a database read closes H2's database file for the whole application. A run stopped with `aiAgentRunCancel` is reported as cancelled too. A stop while `prompt-expression` or `subject-expression` is computed ends the expression, and the task is cancelled without a run.
- The task is not node-local (`isNodeLocal()` is `false`), so one node of a cluster runs it - a run writes, sends and costs money.

| A scheduled run | |
|--|--|
| has | a principal (`run-as`) with its roles and rights, the tools that account reaches within the background allowlist, the [environment block](doc:ai/environment) with that account's language, time zone and preferences, and a recorded transcript |
| lacks | a person: it cannot ask, cannot show an approval prompt (in the default mode), and has no page - `present` has no window to reach, and the tools that need one say so |

A prompt for such a run should end in a decision, not in a question. If the agent calls `askUser` anyway, the transcript shows where - which is how a scheduled prompt gets fixed. `tl-ai-demo` ships a disabled `AgentTask` in its `Scheduler` configuration (`TestScheduledAgentDemoConfig`).
