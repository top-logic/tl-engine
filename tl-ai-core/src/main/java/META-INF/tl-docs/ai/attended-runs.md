---
description: Read before letting a person reach an agent outside the chat window - from a view of the application or from another chat system through a connector - or before showing a person the requests of agent runs that wait for the person - the Java contract com.top_logic.ai.core.connector.ConnectorRun (start, Request, Listener with text, requestWaiting, requestEnded, ended, WaitingRequest, Outcome, handle, stop) and its entry point RunEntryPoint.CONNECTOR, the duty of a connector to prove the person for each message, who answers a request (Interactions.answer, the responsible person of an agent account, never over MCP or A2A), the TL-Script functions aiInteractionsWaiting and aiInteractionAnswer, the view tl-ai-core/waiting-requests.view.xml, the time limit of a request, who stops a run (RunStops), the test connector of tl-ai-demo, and the limits of the contract.
order: 70
---

# Runs a person attends outside the chat window

A person reaches an agent not only in the chat window. A view of the application can start a run for them, and a **connector** brings their messages from another chat system: code of the application that takes a message, proves the person for this message, and starts a run for them. Such a run acts as the person, with their rights. Before each tool call that needs an approval it asks them, as the chat with manual approval does, and it asks them questions (`askUser`). Because the person approves, it is no background run: the `<background-allowlist>` does not bound it ([tool authorization](doc:ai/security/tool-authorization#background-and-delegated-runs)).

The engine gives three parts for this:

- the Java contract `ConnectorRun` (package `com.top_logic.ai.core.connector` of `tl-ai-core`), with which a connector starts and follows a run;
- one way to answer a request of a run, for every channel and every node: `Interactions.answer` in Java, `aiInteractionAnswer` in TL-Script;
- the list "Waiting requests" (`tl-ai-core/waiting-requests.view.xml`), in which a person sees and answers what runs ask them, from every channel.

## The contract for connectors: `ConnectorRun`

```java
ConnectorRun run = ConnectorRun.start(
	new ConnectorRun.Request("my-chat", person, null, subject, conversationKey, text),
	new ConnectorRun.Listener() {
		public void text(String piece) { channel.appendToAnswer(piece); }
		public void requestWaiting(ConnectorRun.WaitingRequest request) { channel.showCard(request); }
		public void requestEnded(String requestId, InteractionState state, String resolution) { channel.closeCard(requestId, state); }
		public void ended(ConnectorRun.Outcome outcome) { channel.finish(outcome); }
	});
```

`start` checks the request and returns at once; the run works on a thread of its own. It refuses with a `TopLogicException` whose message the connector can show the person: no connector name, no person, the anonymous account, an agent account, a locked account, an empty message, an agent that does not exist or that the agent policy does not let the person run, and a conversation whose run still works.

- **`Request`**: the name of the connector, the person, the agent (`null` for the entry point agent the person may run), the subject of the conversation (`null` for none; the run has it only if the person may read it, [the subject of a run](doc:ai/security/administration#the-subject-of-a-run)), the key of the conversation in the channel (`null` for a conversation of its own), and the text.
- **The conversation** is one `AgentSession` of kind `BACKGROUND` for each connector, key and person. A next message with the same key continues it: each run replays the recorded runs of the session, so it continues also on another node and after a restart. The key of another person is another conversation, and a key is unique only in its connector. The session has no subject, because a role rule over the subject would open the transcripts to each reader of the object; each run states the subject again.
- **The run** has the entry point `RunEntryPoint.CONNECTOR` and the person as its principal, and it is recorded as every run is: the agent activity shows it, and `aiAgentRunStatus`, `aiAgentRunResult` and `aiAgentRunCancel` take its handle.
- **`handle()`** is the id of the session, as `aiAgentChatAsync` returns one. For a conversation of several messages it names the newest run.
- A tool approved "for this conversation" is kept in the session and not asked again in the next runs of the conversation.

### The listener

The listener hears of the run one call at a time and in order, on a thread of the run: its own thread, or the thread of a tool call that runs in parallel to others. A method returns quickly, because the run waits for it. An exception or error of the listener is logged, and the run goes on. The listener gets plain data only (`WaitingRequest`, `Outcome`), never a persistent object: the thread of the run reads the database at a revision that predates what the run stores.

- `text` - a piece of the answer while the model writes it: the text of the agent of the run, not of the agents it delegates to.
- `requestWaiting` - a request is stored and waits: an approval (tool, mode of the call, arguments, the reason) or a question or a choice (the question, the options, whether several may be picked), with its deadline. The request is stored before the listener hears of it, so every channel and every node can answer it at once.
- `requestEnded` - a request waits no more: `RESOLVED` with the stored answer, `TIMED_OUT` at its deadline, `CANCELLED` with the stop of the run.
- `ended` - the end of the run, the last call: its status as the execution row says it, the answer, the error.

The listener hears of the requests of the agent of the run and of the agents it delegates to synchronously. **A request of a background subagent reaches the list "Waiting requests" only**, also while the run works: such a subagent asks on a thread of its own and through a store of its own. A connector that wants to show it in its channel lists it with `aiInteractionsWaiting` or `AgentExecutionStore.pendingInteractionsFor`.

### The duty of the connector: prove the person for each message

The engine trusts the proof of the connector. The run acts as the person, with their rights and their personal credentials ([personal credentials](doc:credentials/credential-providers#personal-credentials-the-acting-person)): the person is the acting person of the run and of its detached subagents, until the run ends or their account is locked. The contract binds the person; a connector never binds an acting person itself. So the connector:

- proves the person for **each** message, for example by a link that the person made with their own sign-in, and never takes an identity from the text of a message;
- proves the person again for each answer and each stop, and passes that person to `Interactions.answer` and `stop`.

A fault in the proof lets a message that is not from the person use their rights and their tokens. For this reason `ConnectorRun.start` is Java only and is no TL-Script function: a script could otherwise start runs as any person. Each start writes one `INFO` line under `com.top_logic.ai.core.connector.ConnectorRun`, `Connector run started`, with the connector, the person, the agent and the session, never the text of the message ([audit](doc:ai/security/output-guard-and-audit#audit)).

## Who answers a request

A run stores each request addressed to one account before it waits: the owner of the conversation, and for a run of an agent account its responsible person ([agents on a schedule](doc:ai/script-and-scheduled-runs#the-agent-account)). Without such an account the run is not asked: a call that needs an approval is declined at once, and `askUser` answers that nobody is there to ask.

`Interactions.answer(requestId, person, answer)` (package `com.top_logic.ai.core.interaction`) is the one way to answer, for the chat, a connector and the list alike. The answers are `Answer.Approve`, `Answer.ApproveForConversation`, `Answer.Decline` with a comment the agent reads, and `Answer.Reply` for a question (with the own words of a choice). The request takes an answer only if it still waits, is addressed to that person, their account exists and is not locked, it is answered by a person, its run still works, and the answer fits its kind. The first answer counts; every refusal is the same `false`, so an answer tells nobody which requests exist. The answer is stored in the request, and the run goes on: at once on this node, and on another node once that node has read the commit, within one poll of the observer of the run (a second). Every chat window of the person on this node then takes the card away.

An answer comes from a person through a channel, never from a run. Code that an agent run or an endpoint executes - a tool or a script of a run, a background run, a request to the MCP endpoint - answers nothing: `Interactions.answer` refuses it, and `aiInteractionsWaiting` lists nothing there. So a run cannot approve its own calls, nor read or answer the requests of the other conversations of its person, also when a prompt or an external caller steers it. The listener of a connector is called on a thread of the run, so it neither answers nor stops; the connector answers on its own thread, when the person has answered. A reply without text and without own words is refused, as the chat offers none.

Code that the application writes itself - a hook of the A2A server, an OpenAPI operation, a scheduled script - is trusted code, and the engine cannot tell it from a request of the person. If it answers a request (`Interactions.answer`, `aiInteractionAnswer`), it is a channel of the application: like a connector, it must prove the person for each answer.

Nobody answers over MCP or A2A. The calling agent of an A2A run answers the questions of that run over A2A, but it approves no tool call. A background subagent of an A2A run cannot reach the calling agent, which answers only through the task of its lead: its `askUser` answers at once that nobody is there to ask, and nothing is stored for a person.

## The list "Waiting requests"

`tl-ai-core/waiting-requests.view.xml` lists the requests that wait for the signed-in account, oldest first, from each kind of run: a chat, a connector, a run of an agent account whose responsible person the account is, and a question of a script run. A row shows what is asked, why or the question, the arguments or the options, the conversation and the agent (for a run of an agent account also the account), and when it was asked. Its commands approve, approve for this conversation, decline with an optional reason, answer a question or a choice, and stop the run. The list follows the commits of the runs: a new request appears, and an answered, timed-out or cancelled one goes away. An application shows it with a `<view-ref view="tl-ai-core/waiting-requests.view.xml"/>`, for example as an item of its navigation, as `tl-ai-demo` does.

The list stands on two TL-Script functions, which an application also uses for a list or a bell of its own:

- `aiInteractionsWaiting()` - the requests that wait for the current account (`tl.ai.execution:InteractionRequest`), oldest first. A request that the calling agent of an A2A run answers is not listed, and code of a run or of an endpoint gets an empty list.
- `aiInteractionAnswer(request, answer, comment)` - answers as the current account; it takes no person. `request` is a row or its `requestId`. The request decides how `answer` is read: an approval takes `APPROVED`, `APPROVED_FOR_SESSION` or `REJECTED` (with `comment` as the reason), a question its text, a choice the picked options (with `comment` as the own words). It returns whether the run took the answer; code of a run or of an endpoint always gets `false`.

## The time limit

A request waits as long as `InteractionTimeoutService` says (`approval-timeout-minutes`, `question-timeout-minutes`, 30 minutes by default, a setting of the administrator). At the deadline the request ends as `TIMED_OUT`, a later answer is refused, and the agent is told that nobody answered in time and says so in its answer; it does not call the tool again in that turn. An answer that the request took just before the deadline counts, also when it reaches the run only after it.

## Stopping a run

`stop(person)` of the contract, `aiAgentRunCancel` in TL-Script, the stop command of the list and the stop command of the agent activity decide by one rule (`RunStops`): the account may stop the run if it has `Write` on the attribute `cancelRequested` of the run (with the shipped policy: the owner of the run and an administrator), or if it is the responsible person of the agent account that owns the run. The stop sets the cancel marker of the run, which the node of the run reads: the run ends as `CANCELLED`, and its waiting requests end as `CANCELLED`. The stop button of the chat stops the run of its window through the window and sets no marker.

A stop, like an answer, never comes from a run: the rule stops nothing from code that an agent run or an endpoint executes (a tool or a script of a run, for example `aiAgentRunCancel` in `changeData`, a background run, a request to the MCP endpoint, the listener of a connector run), also without access checks. So a run that a prompt steers cannot stop the runs of the other conversations of its person through the stop rule. Not guarded yet: `aiSessionDelete`, which deletes a conversation of the person and stops its runs, and the reads `aiAgentRunStatus`, `aiAgentRunResult`, `aiAgentRunError` and `aiAgentRunTranscript`, which give a run the answers and the transcripts of the other conversations of its person; code of a run calls them with the rights of its person. The connector stops on its own thread, when the person asked for the stop. The engine's own stops do not ask the rule: a cancelled run cancels its background subagents, a run stops its own subagent with the tool `cancel_subagent`, the scheduler stops the run of a stopped task, and the cancel of an A2A task is the cancel of the calling account's own task.

## Two ways to the text of an answer

A connector receives the text pieces through the listener of the contract, which sits on the event listener of `AgentRunner.run`. The chat receives them on the event stream of its window. Both come from the same events of the agent loop.

## The test connector of the demo

`tl-ai-demo` has a page "Test connector", which plays another chat system: the signed-in person sends a message, and the Java command `TestConnectorCommand` starts a run for them through `ConnectorRun` (the signed-in window is the proof; there is no other system). Example: "Lege für die Veranstaltung Sommerfest eine Rechnung über 500 Euro an." The approval of the write appears under "Waiting requests"; after the approval there, the run creates the invoice, and the page shows the state and the answer of the run. `TestConnectorRun` of `tl-ai-eval` tests the contract with a test connector and a scripted model.

## Limits

- **One person per conversation.** A conversation of several persons is not supported.
- **Text only.** The contract takes text; files and the components of the chat (`present`, charts) do not reach another channel.
- **Background subagents.** A request of a background subagent reaches the list only (above). A background subagent that still works after the run ended is not stopped by `stop` of the run; it ends by itself, or with `aiAgentRunCancel` and the run id of its own execution, and until then it acts for the person.
- **Several nodes.** A `ConnectorRun` lives on the node that started it; a stop from another node goes through `aiAgentRunCancel` with the handle. Two messages of one conversation that reach two nodes at the same moment, before the first run is recorded, can both start. A connector that serves a conversation from several nodes sends its messages to one node. The start of a node ends the runs and the requests of the database that it finds running, also those of another node (single-node assumption of the startup sweep).
- **No run that waits for hours.** A run holds its thread while it waits and does not survive a restart.
- **The chat card of a stopped run.** The chat shows an approval of a stopped run as timed out; the stored request says `CANCELLED`.
