---
description: Read before changing how an agent run executes in tl-ai-core - AgentFactory.runAgent, AgentLoop (turns, tool calls, StopReason, the final turn at max-turns, the end at the output limit or a full context window - OUTPUT_LIMIT, NO_ANSWER, AgentResult outputLimit, contextWindowFull and replyThinkingTokens and the messages of chat and aiChat -, the knowledge-base view of a turn, the one commit per turn and its rollback - rollbackTurn, a commit the application refuses), where the <environment> block is composed, and the event system (AgentEvent, AgentEventListener, RunObserver, ObserverQueue).
order: 60
---

# The agent loop and its environment

## The loop

`AgentLoop` (package `com.top_logic.ai.core.agent`) is the execution engine of a run: it builds a `ProviderRequest`, streams the model's answer, extracts the `ToolCall`s, executes the tools and loops until a stop condition holds. `AgentFactory` builds agents from their definitions - configured ones (`TopLogicAgentDefinitions`) and records in the knowledge base - and wires provider, tools, MCP servers and skills.

The flow of a run is `AgentFactory.runAgent()` → `AgentLoop` → `LLMProvider.stream()` → `StreamHandler` → `ToolCatalog.execute()` → repeat. `AgentFactory.runAgent(..., RunOverrides)` is the choke point every entry point passes - the chat, `AgentRunner`, the scheduler, TL-Script, MCP and A2A - so the run authorization ([run access](doc:ai/security/run-access)) and the run limits ([run limits](doc:ai/limits-and-caching)) are applied there, before a provider is called. The TL-Script function `aiChat` builds its own loop without an agent and does not pass it: it checks the model access and admits itself under the run limits. It refuses a run while `AgentRuntimeService`, `AgentApplicationService` or `AgentPolicyService` is not running, so no run starts with the default security context, without limits, without a budget or without the application's standing instructions; a test that starts agent runs starts all three modules.

A run ends with a `StopReason`: `COMPLETE`, `MAX_TURNS`, `ERROR`, `CONTEXT_OVERFLOW`, `REJECTED`, `ABORTED`, `BUDGET_EXHAUSTED`, `NO_ANSWER` or `OUTPUT_LIMIT`.

An installation renames a shipped agent in the service editor of *TopLogic agents and skills* (`display-name`, `summary`); the technical `name` stays, and the change takes effect when that service is restarted.

### A limit ends with an answer

A run at its `max-turns` gets one last turn that keeps the tool list - the cached prefix stays the same - but sends `ToolChoice.NONE` and a framework notice to answer with what it has. Tool calls a provider still returns there are dropped, and a last reply without text is asked for once more in the same way. The run ends as `MAX_TURNS`, the chat appends a notice, and a delivered subagent result says "Stopped at its limit". A run limited to one turn has no turn to spare and works in it. There is no budget of tool calls: how much a research worker reads is guidance in its prompt. `TestRunLimitFinalTurn` pins it.

### The end at the output limit

A reply that calls no tool ends the run unless it is cut off or empty (`AgentLoop#unfinished`):

- A reply the output limit of its request cut off, or the context window of the model (input and reply filled it first), ends the run as `OUTPUT_LIMIT` - with text or without. The text is kept; the loop does not ask for its rest, which would be a second answer.
- A reply without text - only thinking, or nothing - is asked once to continue (`AgentTuning.MAX_EMPTY_REPLY_CONTINUATIONS`, a framework notice; after a cut-off reply the notice asks to keep the reasoning short). A run whose next reply is again cut off ends as `OUTPUT_LIMIT`, one without text that was not cut off as `NO_ANSWER`. A run of one turn, `aiChat` without tools, has no turn for the request.

`AgentResult#outputLimit()` is the limit of the last request (`OutputLimit.NONE` for a request without limit), `AgentResult#contextWindowFull()` tells that the context window cut the reply off. Each surface says what the user can change:

| Surface | Output limit | Context window |
|---|---|---|
| chat (notice appended to the answer) | `RUN_STOPPED_OUTPUT_LIMIT`: write "Please continue" | `RUN_STOPPED_CONTEXT_WINDOW`: start a new conversation or choose a model with a larger context window |
| `aiChat`, `aiAgentChat` (`TopLogicException`) | `ERROR_OUTPUT_LIMIT_REACHED__TOKENS` with the limit and where it comes from (`maxTokens`, the agent's *Max. Tokens*, `max-output`); `ERROR_MODEL_OUTPUT_LIMIT_REACHED` for a request without limit; `ERROR_OUTPUT_LIMIT_REACHED__TOKENS_THINKING` and `ERROR_MODEL_OUTPUT_LIMIT_REACHED__THINKING` also name the thinking tokens of the last reply (`AgentResult#replyThinkingTokens`), if it has any | `ERROR_CONTEXT_WINDOW_FULL`: shorten the input or choose a model with a larger context window |
| subagent result | "its last answer reached the output limit and is cut off" | the same |

Where the limit of a request comes from is described in [providers](doc:ai/providers#output-limit-and-context-window). `TestReplyWithoutAnswer` pins the loop, `TestAIScriptChatOutputLimit` the messages of `aiChat`, `TestChatStopNotice` the notices of the chat.

### What a turn reads

A run holds one interaction for all its turns, and an interaction reads at the revision it read first. So `AgentLoop` moves the run's view to the newest commit before the first call of a turn is checked, and again after an approval that first call waited for - only while the thread holds no knowledge-base context, so a run inside a caller's transaction keeps the caller's view. The calls of one turn read one state. A tool that waits for other threads' commits within its call catches up with `ToolExecutionContext.catchUpWithCommits()`. A commit made after the turn's view was taken still fails the turn on a conflict. `TestCommitsOfOtherThreads` pins it; the rule for tool authors is in `tl-ai-tool-api/README.md`.

### Tool calls and the transaction

READ tools run in parallel and need no approval; `USER_SCOPED`, `DATA_WRITE` and `STRUCTURAL` tools run one after the other, need approval and enrol in the turn's transaction; `EXTERNAL` tools run serially, need approval and take part in no transaction, because their change lands in another system. The mode is decided per call (`ToolCatalog.callMode`): a dry run of a write tool is a read. There is one commit per turn, at the end of the turn: the turn commits what its tools wrote, under a message naming what it did (`TurnCommitMessage`, see [Changing data](doc:ai/capabilities#changing-data)). Each tool checks its writes under the run's account - a Java tool through `ModelSecurity`, a TL-Script through the engine's own checks, the initial values of a new object included. A failed tool call or a refused commit rolls the whole turn back through `AgentLoop.rollbackTurn` and tells the model with a `[Framework notice]`; there is deliberately **one** such route, so that "all-or-nothing" means the same thing in both cases.

#### A commit the application refuses

A commit can be refused by the application: a model constraint, a mandatory attribute nobody filled, a `CommitChecker` of its own. That ends the turn through `rollbackTurn` like a failed tool call. What makes it reachable is that **`TransactionScope.commit()` wraps every failure the engine can raise into a `TransactionException`** - the engine throws a `KnowledgeBaseException` for a poisoned or failed transaction, but rethrows the `TopLogicException` of a veto (`ModelService.checkCommit`) unwrapped.

`changeData`, `updateObject` and `createObject` ask the rules of the application before the commit, in the order of the commit:

1. The tool writes.
2. The [handlers of the model](doc:model/change-handlers) react to all changes of the turn that they were not yet called for (`ModelReactions`, `KnowledgeBase.runModificationListeners()`). The commit does not call them again for these changes, and two calls in one turn call a handler once for each change.
3. The constraints of all objects changed since the start of the call are checked, also of the ones that only a handler changed (`ChangeReport.violations()`), without security checks like in the commit.
4. The answer names the changes, also those of the handlers.

A failed handler or a violated constraint fails the call with a `ChangeRefused`, and the turn is rolled back as a whole: the handlers have already reacted to the change, so the write of the one call cannot be taken back on its own. The refusal lists under `mandatory` which mandatory attributes need a value: for a new object all of its type, for a stored object the empty ones that the account may read. `deleteObject` and `editText` check nothing before the commit.

Each of these tools writes in a transaction of its own (`ModelReactions.change`):

- **Within the transaction of the turn**, or another one of the caller, it is nested and stored with the outer one. If the tool refuses the change and the caller commits nevertheless, the commit fails with a `FailedTransactionException` whose message contains the reason of the refusal. A refusal is no internal error, so it is logged as info.
- **Without an outer transaction**, for example for an `aiCallTool` in a script that runs in none, the tool commits its change itself, after the handlers of the model. A refusal of the commit is a `ChangeRefused`, too.

What an answer may say about the handlers and the constraints, which work with values that the user may not see:

| | |
|---|---|
| A handler refuses the change with the TL-Script function `throw()` | The text is passed on. The application has written it for the user. |
| A handler fails in any other way, also in a deletion | A fixed sentence. The failure is in the log only. |
| A constraint is violated at an attribute that the user may read | The message as the constraint gives it with the rights of the user. |
| A constraint is violated at another object or attribute | A fixed sentence with the name of the attribute, without the object. |
| A handler changed an existing object | The report shows it by the rights of the user, like a change of the tool. |
| A handler created an object, or set a value at a new object | The type of the object, or the name of the attribute. Whether the user may read it is known only after the commit. |
| A function without security checks created an object in the script of the user | The type of the object, as for a handler. |
| A handler changed an object that an earlier call of the turn created | The report names it like the change of any other object. For a value the handler set, it gives the name of the attribute only. |

A later call of the turn cannot get around this. The tools conceal what the handlers do until the commit (`KnowledgeBase.concealReactions()`): in the open transaction, an object that a handler created is accessible only without security checks, and so is a value that a handler set at a new object, the derived values of this object and its label. After the commit, the roles decide.

| | |
|---|---|
| **Log** | `AgentLoop.commitTransaction` writes one ERROR line naming run, turn and cause. |
| **Model** | the `[Framework notice]` of `rollbackTurn`, naming the refusal, stating that every tool result of the turn is void, and telling it not to retry the identical change. |
| **User** | the run completes normally and the turn is reported rolled back. A failure that reaches the chat's catch-all is classified `RunFailure.APPLICATION_ERROR` rather than as a provider error, and the chat says the application could not complete the request - not that the model erred. |
| **Transcript** | `ConversationLogListener` marks the turn's writes `ToolCallStatus.ROLLED_BACK` with the reason, so a reloaded conversation does not replay a success no revision holds. |

The `StopReason` stays honest: a refused commit ends the turn, not the run, so the run still ends `COMPLETE` and no `ProviderError` event is emitted. Tests: `TestCommitFailureReason.testVetoedCommitFailsAsATransactionFailure`, `TestAgentLoop.testEngineCommitFailureIsNotAProviderError` and `TestChatBackend` in `tl-chat` (a run failing in the application is classified `RunFailure.APPLICATION_ERROR`).

## The environment block

Every run is told in its system prompt whom it works for - user, UI language, date, agent, model, application, the host's stable facts, the account's preference text and its memories. `AgentFactory` composes one `<environment>` block and fills the `{{...}}` placeholders of the prompt; a prompt that names none gets the block appended. The prompt of the first run is fixed for the conversation, because the providers' prompt caches and the signatures of Claude's thinking depend on it; what changes per turn, and what is different from the prompt now, travels in the `<turn-context>` block of the user message (`TurnContext`). The memories are `tl.ai.execution:UserMemory` rows, written by `remember` only with the user's agreement in that turn (`MemoryConsent`). [The environment of a run](doc:ai/environment) describes the block, its placeholders and template, application facts, prompt contributors, the per-turn block, preferences and memories.

## Events and observers

`AgentEvent` (package `agent/event`) is a sealed interface whose record subtypes cover the lifecycle of runs, turns, tool calls, approvals, transactions and memory. An `AgentEventListener` receives them; the chat delivers them to the browser (`ConversationFrames`), and the conversation log records them.

A `RunObserver` (package `observe`, configured in `<run-observers>` on `AgentRuntimeService`, none by default) receives the events of every run `AgentLoop` starts - chat, script, MCP, A2A, delegation, subagent - together with whom the run is for (`ObservedRun`: agent, account, entry point, conversation, parent run). `ObserverQueue` delivers them on a thread of its own behind a bounded queue, so an observer can neither slow a run down nor break it. An observer sees what the run sees; one that passes it on outside the application must authenticate that itself.

Every run's listener is wrapped in a `DiagnosticLoggingListener`, which writes the run's diagnostic trace to the log - sizes, timings, retries, transactions, never payloads; see [logging](doc:ai/logging).
