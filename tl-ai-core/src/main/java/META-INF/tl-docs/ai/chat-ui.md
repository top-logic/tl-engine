---
description: Read before changing the chat of tl-chat or tl-chat-classic, or a route tl-ai-core serves content on - the commands of the chat controls (ChatControl), ChatProcessor, ConversationFrames delivered as transient state of the chat controls, the React chat (tl-chat/ui, <chat-conversation>, <chat-dock>, <presentation-pane>), the documents of a chat (GeneratedDocument, PresentationPlace, the rail section documents), ReactViewComponent in classic layouts, which conversation a chat element shows (its input channel, starting one with chatNew / chatStart and <show-object/>, <model-channel> of a classic tab), the unsent text and files of a conversation (ConversationRuntime), ChatHistoryService, the title of a chat (ChatTitleService, TL_ChatTitler, tl_ai_chat_title_agent), approval, the page commands an agent may run (<agent-commands>, ChatCommandTool), a ConversationBackend answering a conversation in place of the framework's agent, and how the chat shows the files of a message, screenshots and archived web pages (data keys file/<id>, screenshot/<id> and archived-page/<handle>). Also read it for what an answer may load by itself (foreign-content.ts, HtmlSanitizer): a picture of another server is a link that names the server.
order: 67
---

# The chat UI and served content

## The chat

The chat's browser component talks to the server only through its chat controls (`ChatControl`, package `com.top_logic.ai.chat.view`): their state, their React commands - sending, answering an approval or a question, stopping a run, the auto-approve switch, ratings, the prompt improver, the subagents, the layout - and their data and upload routes, so everything travels the window's FIFO command channel. `ChatProcessor` runs the agent in the background for a send, on the pool of `ChatRunExecutor`, and builds the run's `ToolContext` for the chat user - tools run inside that user's sub-session. Every chat control observes the conversation of its window while it is displayed: `ConversationFrames` encodes the run's events as frames, batched every 50 ms, and the control delivers each batch, numbered, as its own transient state (`ReactControl.sendTransientStateAsync`); its full state carries a snapshot of the conversation with the number of the last batch (`ChatControl.STATE_CONVERSATION`). The chat has no event stream of its own: its frames travel on the window's React event stream (`/react-api/events`), so a page needs no second long-lived connection - several tabs with a chat each would otherwise exhaust the browser's six connections to the server. Up to 8.0.0-alpha12 the chat had REST routes under `/chat/*` of its own; `/chat/capabilities` there answered only with the `windowId` of the browser window as parameter, and `409 stale_window` without it. Since #30126 the routes are gone (`404`), and a client reads the capabilities from the `capabilities` state of `<chat-conversation>`.

`ConversationRuntimes` keeps the state of each conversation in use (chat, `ConversationMemory`, `ConversationLog`, its runs, the unsent text and files per account), once per process, and `ChatHistoryService` persists the chat sessions with their per-user history in the knowledge base. The chat conversation's control state lists the agents, models and MCP servers the account may use, and the `send` and `regenerate` commands of the chat controls (`ChatControl`) refuse with a sentence what [run access](doc:ai/security/run-access) refuses.

**Approval.** A tool call that needs approval is decided by `SecurityContext.checkApproval` (`Allowed`, `Denied`, `NeedsApproval`); a `NeedsApproval` goes to the `ApprovalCallback`, which in the chat parks the call and asks the user, with session-level caching of an approval. The card says what the call changes: the tool's commit message (`Tool#commitMessage`, `ToolCatalog.approvalSummary`), resolved in the user's language with the context the call runs with, so it names objects by their labels; the reason, the name of the tool and the raw arguments stay behind *Details*. The heading of the card is the title of the tool's [preview](doc:ai/security/tool-authorization#tools-that-ask-at-every-call), without one the planned change, and for a call that states neither the kind of its effect (*Changes shared application data.*); the name of a tool is an identifier for the model and never heads a card. A commit message words the change as done, so the card writes it as *Planned: …*, and the transcript of a call that was not approved as *Not done: …*. Only a message that carries values of the call stands in for the arguments: a message the same for every call (the fixed text of `changeData`, the label of a script tool) leaves the reason and the arguments on the card, so that the person approving `changeData` reads the script that runs. The `respond` command answers a pending approval or `askUser` question, from any window of the account; it names no tool, and "approve for this chat" approves the tool of the request. An application answers the same requests by a way of its own through `AccountRuns.respond` ([the application's own way to the person](doc:ai/script-and-scheduled-runs#the-applications-own-way-to-the-person)); the first answer counts, whatever way it comes. Every chat window of the account closes the card of an approval or a question as soon as the request ends: after an answer in any window or through the application, after the timeout and after a stop of the run. The run's own window is told too (frame `interaction_resolved`, sent by `ChatWindowsInteractionListener` from the end in the `UserInteractionStore`). An approval that a stop ended shows in the transcript as stopped (`CANCELLED`), not as timed out. A card that no run waits for any more takes no answer, also when the window missed the end: the browser closes it when its run ends, when its deadline has passed and when the chat's `run_state` no longer lists it, and opens it again when a later `run_state` lists it as waiting and the user has not answered it; a transcript read while no run of the chat is running shows its waiting approvals as interrupted (`ChatTranscripts.sessionDetail`). A `STRUCTURAL` tool is refused in production mode (`ExecutionMode`, `ToolPermissionFilter`). A tool that [asks at every call](doc:ai/security/tool-authorization#tools-that-ask-at-every-call) gets a card without "allow for this chat", which the automatic approval does not answer. An application can decide approval from the call rather than from the tool's mode, see [approval from the call](doc:ai/security/administration#approval-decided-from-the-call).

### The title of a chat

A chat starts with the beginning of its first message as its title (`ChatTitles.provisional`), given by the server to a chat of the browser and of `chatStart` alike. After the first answer, the service `ChatTitleService` (`tl-chat`) lets the agent `TL_ChatTitler` formulate a title from the message and the answer: a few words in the language of the message. This is one model call per chat, made on a chat worker once the run has ended, so the answer does not wait for it and the chat takes the next message meanwhile. Nothing of it shows in the conversation, and no `AgentExecution` is recorded for it. The chat lists follow the new title like a rename.

- **A given title stays.** The title is written only while the chat carries the beginning of its first message (`AgentExecutionStore.replaceTitle` compares and writes in one transaction). A chat the user renamed in the meantime, a chat whose draft had a title, and the chat of a scheduled or headless run keep theirs.
- **No answer, no title.** A run that was stopped, failed, was refused or reached the budget leaves the title as it is. So does a title call that fails, is refused by the [run access](doc:ai/security/run-access) or a limit, or answers something that is no title; the log says why.
- **A conversation a backend answers** gets its title the same way. The message and the answer then go to the model of the titler.

The agent comes from the variable `tl_ai_chat_title_agent` (alias `%AI_CHAT_TITLE_AGENT%`, property `agent` of `ChatTitleService`). Set to an empty value, it switches the titles off; another name uses an agent of the application. The task is small, so a cheaper model than the default one does:

```xml
<config service-class="com.top_logic.ai.core.agent.AgentRuntimeService">
	<instance class="com.top_logic.ai.core.agent.AgentRuntimeService">
		<agent-overrides>
			<agent name="TL_ChatTitler" model="openai/gpt-5.4-mini"/>
		</agent-overrides>
	</instance>
</config>
```

### Page commands an agent may run

A page can let its agent run some of its commands - open the form in which the user enters an access token that must not go through the chat, show a view. The page lists them on its `<chat-conversation>`, deny by default:

```xml
<chat-conversation input="chatSession">
    <agent-commands>
        <agent-command name="connectGit"
            description="Opens the form in which the user enters the access token of a git connection.">
            <open-dialog dialog-view="app/git-connection.view.xml"/>
        </agent-command>
    </agent-commands>
</chat-conversation>
```

- **An agent command is an ordinary command** (`ChatConversationElement.AgentCommand`, a `<generic-command>` with a mandatory `name` and a `description`): its content is its action chain, and its `inputs`, `<executability>` and `<access>` decide whether it can run, as for a button. The description is English, because the model reads it to choose the command.
- **Two tools** in the group `interaction`, registered by `tl-chat` as the factory `page-commands` and given to `TL_SingleAgent`: `pageCommands` lists the names and descriptions and, for a command with [parameters](doc:ai/chat-ui#parameters-of-a-command), the JSON schema of its arguments; `runPageCommand(command, arguments)` runs one (`ChatCommandTool`). An agent of the application names `page-commands.pageCommands` and `page-commands.runPageCommand` in its `<tools>`.
- **The run's window.** `ChatConversationControl` builds each command in its view context (`ViewCommandModel.forCommand`) and offers it on its `ChatWindowOffers` while it is displayed (`PageCommand`); the tool looks the name up across the offers of the run's window and account, like a `present` channel, and runs it within the window's interaction through `ChatWindowService.inWindow`. The rules decide over the inputs as they are then and over the arguments the agent passed (`ViewCommandModel.execute(input, parameterValues)`), so a command they reject is refused with their reason and its chain does not run.
- **Refused with a reason**: a name the page does not list (the answer names the ones it does), arguments that do not fit the command's parameters, a command not executable now or not for these arguments, a page holding unsaved changes the command's `check-dirty` asks about, and a run without a window. A run whose window displays no such element is not offered the tools (`Tool.unavailableReason`). Refusals of the tool itself - the name, the arguments, the page - are English sentences. A refusal of the command's rules is answered as the structured `ApplicationRefusal` (`ApplicationRefusals`, see [text for the model](doc:ai/development#text-for-the-model-and-text-for-people)): `{"refused": true, "command": …, "reasons": [{"text": …}]}`. The reasons of a rule are the application's text in the user's language and are not mixed into an English sentence.
- **A window of its own.** A command's chain may open a view in a browser window of its own with the action `<open-window>` (see [opening a window of a view](doc:view-layer/commands#opening-a-window-of-a-view-open-window)); the window is opened from the run's window. A browser opens a window only shortly after a click of the user, and the agent's run is no click: the browser may block the window. The block is not reported back to the agent.
- **No approval.** Both tools are `READ`: the page decided which of its commands an agent may trigger, and the approval card would sit in the page the command acts on. List commands whose effect the user completes in the page - a dialog the user fills in and saves, a view the user looks at - not a chain that changes data by itself.

#### Parameters of a command

A command can take values from the agent - the tab to open, the article to show, the status to filter by, the project whose view to open. It declares them as `<parameters>`, in the same form as the `<properties>` of a layout template (a `ConfigurationDescriptorConfig`): per parameter its name and type, a label whose tooltip describes the parameter to the model, `<mandatory/>`, a `default`, the allowed values (a fixed list `<allowed-values value="…"/>`, values computed by `<options fun="…"/>`, or an enumeration type) and constraints.

```xml
<agent-command name="openProjectTab"
    description="Opens the overview or the members of the project selected on the project page.">
    <parameters>
        <property name="tab" type="String">
            <label>
                <en>Tab</en>
                <tooltip><en>The tab to open: "overview" or "members".</en></tooltip>
            </label>
            <mandatory/>
            <allowed-values value="overview, members"/>
        </property>
    </parameters>
    <switch value="$tab">
        <case match="'overview'">
            <show-view view="app/project-overview.view.xml"/>
        </case>
        <case match="'members'">
            <show-view view="app/project-members.view.xml"/>
        </case>
    </switch>
</agent-command>
```

`<allowed-values>` (the annotation `@AllowedValues`) lists the values in the text format of the parameter, comma-separated; a value outside the list is refused, and without a `default` the first allowed value is the default of a parameter that is not `<nullable/>`. Values that depend on the situation come from an options function instead (`<options fun="…"/>`, a Java class). Each tab of the project page has its content in a view file of its own (`<tab id="members"><view-ref view="app/project-members.view.xml"/></tab>`), because `<show-view>` opens the tab containing the view it names. A `<view-ref>` inside a `<form>` hands the form on, so the fields of such a file still belong to the form around the tab bar.

- **The model gets a JSON schema.** `pageCommands` lists for each command the schema of its parameters (`DeclaredParameters.schema()` in `tl-ai-core`, built by `JsonConfigSchemaBuilder`): the label is the title, its tooltip the description, mandatory parameters are `required`, the values of `<allowed-values>`, of `<options>` and of an enumeration are an `enum` (numbers as JSON numbers). The descriptions are read by the model, so they are English.
- **The values are checked before anything runs.** The agent passes the values as the JSON object `arguments`; `DeclaredParameters.bind` reads it into the declared type (`JsonConfigurationReader`) and checks it: an unknown or missing mandatory parameter, a value of the wrong type, a value not among the allowed values or options and a violated constraint are refused with a sentence saying which, and the command does not run. A command without parameters refuses any argument.
- **Arguments of the chain.** The chain of the command, its `<executability>` and `<access>`, and its `label-expr`, `tooltip-expr` and `image-expr` see each parameter as an argument of its name (`$tab`), next to its inputs (`ViewCommand.Config#parameterNames`). The values are seen by this run only; nothing is written to a channel unless the chain does it. A button of the same command passes no values; there, the parameters are `null`.

An object is a parameter like any other: its type is `com.top_logic.model.TLObject`, its format `com.top_logic.ai.core.tools.model.AgentObjectFormat`, and `<object-type>` restricts it to a model type and its specializations:

```xml
<agent-command name="openProject" inputs="project"
    description="Opens the view of a project, in which the user opens its application.">
    <parameters>
        <property name="project" type="com.top_logic.model.TLObject">
            <label>
                <en>Project</en>
                <tooltip><en>The project whose view to open.</en></tooltip>
            </label>
            <mandatory/>
            <format value="com.top_logic.ai.core.tools.model.AgentObjectFormat"/>
            <object-type value="app:Project"/>
        </property>
    </parameters>
    <executability>
        <disabled-if expr="if($project.get(`app:Project#archived`), #('The project is archived.'@en, 'Das Projekt ist archiviert.'@de))"/>
    </executability>
    <show-views value="project">
        <show view="app/project.view.xml"><bind channel="project"/></show>
    </show-views>
</agent-command>
```

- **Read with the user's rights.** The agent passes the object's id, as tool results write it. It is resolved as `present` resolves its `ids` (`TidResolver` with the run's `ModelSecurity`, which the tool binds for the read, `AgentObjectFormat.withSecurity`): an object the user cannot read is refused exactly like an unknown id, an object of another type is refused naming the expected type, and the command does not run.
- **Under the name of the parameter.** A parameter of the name of an input shadows that input for this run: `$project` above is the object the agent passed, and its executability rules and access checks decide over it exactly as for a click.

A file is a parameter of the type `com.top_logic.basic.io.binary.BinaryData`. The agent passes the id of the object carrying the file (a `tl.ai.execution:AgentFile` or `tl.ai.execution:GeneratedDocument`), and the chain gets the file. It is read with the user's rights like an object; an object without a file is refused like an unknown id. Several files are a parameter of the type `java.util.List` with the `element-type` `com.top_logic.basic.io.binary.BinaryData`; the agent passes a JSON array of ids, and one id that is refused refuses the call.

A list of texts or objects is a parameter of the type `java.util.List`, its `element-type` (`String`, `com.top_logic.model.TLObject`) and a format of separated elements (a `CommaSeparatedListValueProvider`): `com.top_logic.basic.config.CommaSeparatedStrings` for texts, `com.top_logic.ai.core.tools.model.AgentObjectListFormat` for objects. The model passes it as JSON array (the schema is an array of the element form); `<options>`, an enumeration and `<object-type>` apply to each element:

```xml
<property name="projects" type="java.util.List" element-type="com.top_logic.model.TLObject">
    <label>
        <en>Projects</en>
        <tooltip><en>The projects to compare.</en></tooltip>
    </label>
    <format value="com.top_logic.ai.core.tools.model.AgentObjectListFormat"/>
    <object-type value="app:Project"/>
</property>
```

A command that needs a value the agent cannot pass - a selection the user makes, an upload - gets it from the page: one command stores a value in a channel with `<write-channel>`, another one reads that channel as its input, and the agent runs them in order.

### A conversation answered from outside

A conversation can be answered by a process outside of the agent loop - a coding agent in a container, a remote agent - while the chat keeps everything around the run: send lock and busy refusal, the user's message persisted first, the delivery to every window showing the conversation, stop, history and cost. Such a process is a `ConversationBackend` (package `com.top_logic.ai.chat.backend` in `tl-chat`); which conversations it answers is decided by the `ConversationBackendResolver`s of the `ConversationBackendService`, asked in their configured order, the first that answers winning. `tl-chat` configures none; an application adds its own:

```xml
<config service-class="com.top_logic.ai.chat.backend.ConversationBackendService">
    <instance>
        <resolvers>
            <resolver class="my.app.TaskBackendResolver"/>
        </resolvers>
    </instance>
</config>
```

What a conversation can do depends on its kind, not on the single object it is about: all conversations about objects of one type that the same resolver answers offer the same. A resolver therefore answers two questions:

- `backendFor(TLObject subject)` - which backend answers a conversation about this subject (`AgentSession#subject`), `null` when the resolver does not answer it. Asked before every run and whenever the chat wants to know what an existing conversation supports - loading it, sending into it, regenerating or editing a message -, so the answer is cheap and the same for the same subject. A conversation without a subject is answered by the framework's own agent without asking a resolver.
- `featuresFor(TLStructuredType subjectType)` - what a conversation about an object of this type offers (the backend's `features()`, see below), `null` for a type the resolver does not answer. Asked for a chat that shows no conversation yet, so it is known before the first message - and before the subject exists. It must match the `features()` of the backends `backendFor` names for subjects of that type.

`ConversationBackendService.backendFor(subject)` and `ConversationBackendService.featuresFor(subjectType)` ask the configured resolvers; without a subject, or without a resolver that answers, the framework's own agent is meant (`null` resp. `ConversationBackendService.internalFeatures()`: `BackendFeatures.INTERNAL` with the configured `internal-attachments`).

```java
public class TaskBackendResolver implements ConversationBackendResolver {

    /** What every conversation about a task offers: plain messages with files. */
    private static final BackendFeatures TASK_FEATURES =
        new BackendFeatures(false, false, false, false, false, false, true, false);

    public TaskBackendResolver(InstantiationContext context, PolymorphicConfiguration<?> config) {
        // Nothing configured.
    }

    @Override
    public ConversationBackend backendFor(TLObject subject) {
        // The application's own ConversationBackend, whose features() are the given ones.
        return isTask(subject.tType()) ? new TaskBackend(subject, TASK_FEATURES) : null;
    }

    @Override
    public BackendFeatures featuresFor(TLStructuredType subjectType) {
        return isTask(subjectType) ? TASK_FEATURES : null;
    }

    private static boolean isTask(TLStructuredType type) {
        return TLModelUtil.isGeneralization((TLStructuredType) TLModelUtil.findType("my.module:Task"), type);
    }
}
```

The subject stands on the session before its first run asks: `<chat-conversation subject="…">` offers its channel to its chat while it is displayed, and the first `send` of a conversation creates its session with what stands there, before the message goes. Every run of the conversation is about that object: the model reads it in the environment block of the run if the user may read it ([the subject of a run](doc:ai/environment#the-subject-of-a-run)). A conversation can also be started on the server, from a command - `chatStart(subject, text)` (`ChatStart`) creates the session about `subject` and sends `text` as if typed; shown with `<show-object/>` or written to an `input` channel, the session shows the run, which already works.

A page on which every conversation has an object of its own that comes into being with it - a task created by its first message - gives the element a factory for the subject and the type it creates:

```xml
<chat-conversation input="chatSession" subject="task"
    subject-type="my.module:Task"
    subject-factory="text -> attachments -> {
        task = new(`my.module:Task`);
        $task.set(`my.module:Task#name`, $text);
        $task;
    }"/>
```

`subject-factory` is a TL-Script function of the text of the first message and the list of its files (as binary data) that returns the subject, or the name of a Java class implementing `ChatConversationElement.Config.SubjectFactory`; it returns the created object as its last expression, since `set` returns nothing. `subject-type` is required with it. An empty chat offers what a conversation about an object of `subject-type` offers (`featuresFor`). The factory only works for the send that creates a conversation, and only while the `subject` channel holds no object - one standing there is the subject as without a factory. The first message then goes like this:

1. **Checks without a session.** Everything decidable before anything exists: the element's `writable` function (below), asked without a subject; the features for `subject-type` - when a resolver answers the type, the message is checked against its `featuresFor` (e.g. files); only when none answers does the agent policy apply (`SendRefusal.forRun`), as for every conversation the framework's own agent answers - and the room for the run. A refusal creates nothing.
2. **The factory**, in a transaction of its own, as the signed-in account: what it may create is what that account may create. A `TopLogicException` it throws refuses the message with its text (`forbidden`); a result that is `null` or no object of `subject-type` refuses it with a sentence naming the type. Either way the transaction is rolled back, nothing exists, and the text stays in the composer.
3. **The session** is created about the new object; a bound `subject` channel shows it.
4. **A failure afterwards** - e.g. another run took the last place meanwhile - keeps the session with its subject: no subject is left without its conversation. The answer names the session, the browser opens it, the text stays in the composer and the message's files move to that session, so sending again goes into it.

A draft that is never sent creates nothing. Without `subject-factory`, a first message that is refused - by the `writable` function, the policy, the backend's features or the room - is refused before its session is created, so it leaves nothing behind either.

- `send(turn, sink, cancel)` runs on the chat's worker thread and blocks until the run has ended. The backend reports its work as `AgentEvent`s into `sink`, from `RunStarted` to `RunCompleted`, and `RunRecording` records them as the conversation's execution with its transcript, tokens and cost, recorded under `agentName()`.
- **Events only on that thread.** The thread carries the run's frame - the user's sub-session, the bound `ConversationLogListener`, the processing state - and the recording takes its events one at a time in run order. A backend that reads its process on a thread of its own queues what it reads and drains the queue inside `send`; the sink refuses an event from another thread, one after `send` returned and every event after a refused one, and the run then ends in an error.
- **Stop** cancels `cancel` on the thread of the stop request (`CancellationToken#onCancel`); the backend ends its work, emits `RunCompleted` with `ABORTED` and returns what it has. A backend that throws, or returns without `RunCompleted`, ends the run in an error: recorded as `ERROR` with an error part in the turn (`RunRecording#fail`; kind `APPLICATION_ERROR` unless a `ProviderException` caused it, message the failure's `I18NFailure` text in the user's language), reported to the windows as such, and the chat is free for the next message.
- `features()` (`BackendFeatures`) states which functions beyond sending the backend supports - regenerate, editing, the agent / model / effort / MCP pickers, approvals - and which files a message may carry (`attachments`, an `AttachmentPolicy`, see [attachments](#attachments)). The browser receives them as `features` with the transcript of the conversation and with the answer to every `send` (`ConversationFeaturesDto`), and a `<chat-conversation subject="…">` states the features of the type of the object in its channel (`featuresFor`, state `subjectFeatures`, updated when the channel changes), which a new, empty chat offers before its first message. The browser hides what is not supported (`ui/src/features.ts`: one object gates the transcript's regenerate and edit, the composer's pickers, the attachment button and the auto-approve switch; absent means everything). The `<controls>` of a `<chat-conversation>` restrict further where a page wants less than the backend offers; they need not repeat its features. The server refuses an unsupported regenerate (`regenerate`), edit (`editSend`) and a message with files the policy does not allow (`send`) as `forbidden` with a sentence, like a policy refusal.
- **No agent policy for such a conversation.** `send` and `regenerate` do not ask the agent security policy about the account's agents, model or MCP choice there - no agent of this application runs, and an account that may run none can still talk to the backend. Ownership, the busy refusal, the send lock and the installation's room and budget are checked as for every chat.
- A lead turn for subagents' news is never started for such a conversation: only the framework's agent spawns subagents.
- **Context and cost.** The context gauge of such a conversation measures against `contextWindow()` of the backend - the window its process reported, zero while unknown, and then no gauge is shown -, never the window of the framework's agent. The cost a run reports in `RunCompleted` is shown after the run's duration line, live from the `run_completed` frame and after a reload from the recorded execution (`runs` of the conversation's transcript), the same as for a run of the framework's agent. The duration line after a reload is measured from the recorded execution as well - from its start, which is the run's `RunStarted`, to its end - so the time the backend took to start its process before the run is left out, as it is live.

### Who may write a conversation

Who may write a conversation is decided by the model-based security: Read on the session shows it, Write lets the account send into it and change it ([chat sessions](doc:ai/security/administration)). The `writable` function of the element decides what is no question of rights, in its application's own terms about its own subject. It gets two arguments, the session and the subject:

```xml
<chat-conversation input="chatSession" subject="project"
    writable="session -> subject -> $subject.get(`my.module:Project#closed`) != true
        and (!$session.transient() or $subject.get(`my.module:Project#owner`) == currentUser())"/>
```

- **An existing conversation** gets its session and the session's subject. The account writes it where it has Write and the function answers `true`; otherwise the conversation is shown read-only - the transcript without the input line and without the actions that change it - and the server refuses such commands. Here: a conversation about a closed project.
- **A new conversation** gets a transient session and the object it would be created about - the subject of that session, else what stands in the `subject` channel, nothing while a `subject-factory` would create it. The account may begin it where the function answers `true`; otherwise the empty chat shows no input line, and the server refuses its first message with a reason and the upload of a file, before a session or a run comes into being. Here: a closed project, a project of another account, and no project at all. The decision follows the `subject` channel.

Without `writable`, Write alone decides an existing conversation, and everybody the page shows the chat may begin a new one. A function of one argument (`s -> ...`) is called with both and ignores the subject; for a new conversation its argument is a transient session.

### Attachments

A message may carry files - uploaded to the chat control, held on the server for the message being written, and stored with the message when it is sent, in one transaction, also when its run has to wait for a worker. Which files, is decided by whoever answers the conversation, as an `AttachmentPolicy` (`com.top_logic.ai.chat.backend`):

- `acceptedTypes` - the allowed types in the syntax of `accepted-types` everywhere in TopLogic: MIME types (`text/csv`), MIME patterns (`text/*`) and file patterns (`*.zip`), comma separated; `*/*`, `*.*`, `*` or an empty list allow every type. A file's type is checked by its name (`AcceptedTypesChecker`).
- `maxFiles` - how many files one message may carry; `0` for none.
- `maxFileSize` - the largest file; `maxMessageSize` - the largest sum of the sizes of a message's files. `0` means no limit. The application-wide upload limit (`max-upload-size`) caps the file size as well.

**A backend** states its policy in its `BackendFeatures`: `AttachmentPolicy.NONE` for a backend that takes no files, `AttachmentPolicy.MODEL_READABLE` for the files a language model reads, or a policy of its own with the types and limits it processes:

```java
new BackendFeatures(false, false, false, false, false, false,
    new AttachmentPolicy("text/csv, *.zip", 3, 20L * 1024 * 1024, 50L * 1024 * 1024), false)
```

**The application's own agent** takes the policy configured as `internal-attachments` of the `ConversationBackendService`. Its default is `AttachmentPolicy.ALL_FILES`: files of every type, at most 5 files of up to 10 MB each and 50 MB in all. An application narrows it in its configuration:

```xml
<config service-class="com.top_logic.ai.chat.backend.ConversationBackendService">
    <instance>
        <internal-attachments
            accepted-types="image/png, image/jpeg, application/pdf"
            max-files="3"
            max-file-size="5m"
            max-message-size="10m"
        />
    </instance>
</config>
```

The model receives a PDF or an image together with its file name ([file names of attachments](doc:ai/providers#file-names-of-attachments)). The images are those a provider request carries (`ImageContent.ACCEPTED_MEDIA_TYPES`: PNG, JPEG, GIF, WebP). Of a file of any other type the model is told name, type, size and identifier, not the content (`FileContent`). The text tells it to read the content with a tool that takes a file by its identifier, and to say that it cannot read the file only if it has no such tool or the tool refuses the type. The shipped chat agent has `viewDocument`, which reads images, PDFs and text files - CSV, Markdown, JSON and any other text, whatever type the browser stated - and refuses binary files such as `.xlsx` and `.zip`.

**A sent file is an `AgentFile`** of the sender without an expiry, in `AgentSession#files` of the conversation, and the recorded message refers to it (`Part.FilePart`). It is deleted with its message or with the conversation. `ChatProcessor` stores it before the run starts; a send that starts no run leaves no file, and the attachments stay with the message being written. The model is given the same content when the message is sent and when the conversation is loaded again (`ConversationLogReplay.userMessages`, `AttachedFiles`), and a backend gets the stored files in `BackendTurn.attachments()`. Whoever may read the conversation may read its files, so the tools of their runs get them as well.

**The message shows its files**, in every window of the chat, also while it waits for its run and when the run failed: a PNG, JPEG, GIF or WebP image as a thumbnail that opens in full size, any other file with name and size, pressed to save it (`tl-chat/ui/src/message-files.tsx`). A file that was deleted, has expired or is not readable for the account shows its name only (`ChatSessionDetailResponse.missingFiles`). A file the server does not find when it is pressed becomes such a name as well; after any other failure the file can be pressed again. In both cases a notice tells that the download failed. While a message is edited, each file has a cross that takes it off; a message needs a text or a file. Files cannot be added to a sent message.

**Every reader of the chat can open every file.** The browser reads it from the chat control under the data key `file/<id>` ([data keys](#files-screenshots-and-archived-pages-in-the-chat)).

The limits are not configured on the element: they belong to whoever answers the chat. `ConversationBackendService.attachmentPolicy(...)` is the one place that answers which policy applies - the backend's for a conversation a backend answers, the configured one otherwise.

**Browser and server check the same policy.** The policy reaches the browser only as `attachments` of a chat's features (`AttachmentPolicyDto`: the `accept` attribute of the file input, the allowed types, their names in the language of the user, the three limits; `maxFiles` `0` for no files): for an existing chat those of its transcript and of the answer to `send`, for the chat not created yet the `subjectFeatures` of the `<chat-conversation>` - the policy of the backend answering a conversation about its subject or the type of its `subject-factory`, else the configured one. The file picker offers only the allowed types, and the entry "Upload file" of the "+" menu names them with the number of files, e.g. "PNG, PDF, up to 5 files" - only the number where every type is allowed, as by default, and no hint while the browser does not know the policy. Dropping, pasting or picking a file the policy does not allow refuses it before the upload with a sentence - the type is not allowed (naming the allowed types), the file is too large, one file too many, the message too large. For its type the browser refuses a file only where the type the operating system reports and the file name both speak against it, because the server decides by the name: where MIME types are allowed, a file without a reported type, or one whose extension is the subtype of an allowed type (`daten.csv` reported as `application/vnd.ms-excel`, with `text/csv` allowed), is uploaded, and the server's refusal is shown in the same place. Where only file patterns are allowed, the name decides in the browser as well. The upload names the chat its files belong to (form part `sessionId`, none for the chat not created yet), and the server checks each file against the policy of that chat's answerer - for the chat not created yet the backend its first send will ask, resolved from the element's subject the same way - and answers the same sentences. The size limit the server holds an upload to before reading it (`UploadHandler.maxUploadSize()`) is the application-wide one, since it is asked before the upload names its chat; the policy's own file size is checked file by file. When the message is sent, its files are checked again against the policy of the chat it goes to - the subject of a chat not created yet may have changed in the meantime -, and a send whose files that chat does not take is refused with the sentence naming the file; the files stay attached.

**The names of the types** in the hint and in the refusal, in the browser as on the server, come from `AcceptedTypesChecker.typeNames(...)`: the application's translation of the MIME type or pattern, the resource `mimetype.<type>` (`mimetype.application/pdf`, `mimetype.image/*`), or the type itself where there is none. A file pattern such as `*.zip` is named like the MIME type of its extension, or by the extension (`ZIP`). An application that allows a type of its own names it with such a resource.

### The front end

One front end consumes that API: the React chat in `tl-chat/ui/` (TypeScript, Vite), mounted into the React view layer by the view elements `<chat-conversation>`, `<chat-dock>`, `<chat-sources>` and `<presentation-pane>`; the column beside the conversation is the engine's `<side-rail>`. Each chat element shows the conversation on its `input` channel, so the elements of one conversation share that channel; the shipped chat views put the chat list, the conversation and the side panel into a `<split-panel orientation="horizontal" resizable="true">`, whose widths the user drags and the split panel remembers, and in which a closed or narrow `<side-rail>` shrinks its pane to its strip. `tl-chat/CLAUDE.md` describes its toolchain and development loop. It is shown in two kinds of page:

- **React pages** (`/view/`), where the view elements stand in a `.view.xml`.
- **Classic LayoutServlet pages**, through `tl-chat-classic`: `ReactViewComponent` writes a React view into a classic tab, with the classic window as the React window. A host gets the chat tab by depending on `tl-chat-classic` and chooses the view it shows. The bridge works around gaps of the classic layout, each marked in the code; `tl-chat-classic/CLAUDE.md` lists them.

#### Which conversation the element shows

`<chat-conversation>` shows the conversation of its `input` channel and no other one. The attribute is mandatory, and the channel is the only selection:

```xml
<channels>
    <channel name="chatSession" init="chatNew()"/>
</channels>
...
<chat-conversation input="chatSession"/>
```

- **A transient session** is a new conversation. `chatNew()` creates it, optionally about an object: `chatNew($project)`. The first message stores the session, and the element writes the stored one to the channel; until then nothing is in the database or in a chat list. When the first message is refused, the channel keeps the transient session and the composer keeps the text. `$session.transient()` tells a new conversation from a stored one.
- **An empty channel** means that no conversation is chosen. The element says so and shows no input line. Initialize the channel with `chatNew()` where the user is to write at once, and write `chatNew()` to it for a command "New chat".
- **A chat list** of the view has the same channel as its `selection`. The shipped pages put both into an [`<adaptive-detail>`](doc:view-layer/navigation#master-detail-that-adapts-to-the-viewport-adaptive-detail): the list as `<selector>`, the conversation as `<detail>`. On a phone the link back from the conversation empties the channel and shows the list.
- **Every element that shows the conversation** takes the same channel as its `input`: the `<chat-conversation>`, the `<chat-sources>` of the rail, a `<chat-dock>` whose launcher shows whether the agent works. A page that holds two conversations has two channels.
- **An element that is built again** - the frame of a tile stack, a tab - shows what the channel holds at that time.
- **The run belongs to the conversation**, not to the window: every element of every window that shows the conversation sees it work, and a login of another person in the window does not stop it.
- **Every reader follows it live.** The windows of every account that may read the conversation get its messages, the answer as it is written, the waiting notice in the window's language, edits, removed turns and the stop. An account that loses Read while the conversation is open gets nothing more: `ConversationFrames` checks the right before a message or a run is told and at most once a second while an answer is streamed, and the element then shows that no conversation is chosen. The header shows the title of the conversation, whoever owns it, and follows a rename.
- **An approval is decided by the account of the run.** Other readers see in the transcript that a call waits for its approval and how it was decided, without a card (`ApprovalRequiredEvent#forAnother`, `ChatSessionDetailResponse#asksAnother`). A question of `askUser` is shown to the asked account only.
- **The unsent text and the attached files** belong to the conversation and the account, on the server (`ConversationRuntime`): every place that shows the conversation to the account shows them, also after a reload and after the element was built again; another account sees its own. The first message of a new conversation takes them along to the stored one.

**Starting a conversation from a command anywhere.** A command creates the conversation with TL-Script and shows it with `<show-object/>`: `tl-chat` declares the Albert page as the display target of `tl.ai.execution:AgentSession`, so the conversation opens there, in a `<chat-dock>` from another page. `chatNew(subject, text)` creates a new conversation whose composer holds the text, unsent - the user reads it and presses send; `chatStart(subject, text)` sends the text at once and answers the stored conversation, in which the agent already works:

```xml
<generic-command inputs="selectedProject as project">
    <label><en>Ask about this</en><de>Dazu fragen</de></label>
    <execute-script function="chatNew($project, {'en': 'How is this project doing?', 'de': 'Wie steht das Projekt?'}.internationalize())">
        <with-result>
            <show-object/>
        </with-result>
    </execute-script>
</generic-command>
```

A command whose page itself holds the conversation may write the result to the `input` channel with a `<write-channel>` instead.

**A command of the classic user interface** has no channel of the view. There, the `ReactViewComponent` that embeds the view connects its component model with the channel by the view binding `<model-channel>` (`ModelChannelBinding`), in both directions:

```xml
<component class="com.top_logic.ai.chat.classic.ReactViewComponent"
    name="MyChat"
    view="my-app/chat.view.xml"
>
    <view-bindings>
        <model-channel channel="chatSession"/>
    </view-bindings>
</component>
```

`channel` is the `input` of the `<chat-conversation>`. A model the classic UI gives the component stands on the channel at once, also while the tab is hidden, and a conversation the user opens in the view becomes the component's model. A classic command therefore starts a conversation with `chatStart` and shows it with a `<showComponent>` that takes the command's result as `<input/>` and targets the component; the chat tab of `tl-chat-classic` is configured this way:

```xml
<button class="com.top_logic.model.search.providers.CommandHandlerByExpression"
    operation="x -> chatStart(subject: $x, text: &quot;Give me a short overview.&quot;)"
    target="selection(self())"
>
    <postCreateActions>
        <showComponent>
            <input/>
            <global-target name="tl-chat/chat/agent.xml#AgentContent"/>
        </showComponent>
    </postCreateActions>
</button>
```

#### What is presented, in a window of its own

`<presentation-pane detachable="true" detached="paneDetached">` offers "Open in a window of its own" in the header of the pane, beside the export and the close button: a large table the agent presented can then stand on a second screen next to the chat. It is the mechanism of a detachable `<panel>` ([a panel in a browser window of its own](doc:view-layer/layout)), on both kinds of page; a classic tab has no app bar listing the window, so the window is the way back there.

- Detached, the pane in the main window shows nothing and writes `true` to its `detached` channel. The sections of the `<side-rail>` read it: the section showing the pane is visible while `!isEmpty($paneObject) && $paneDetached != true`, the others while `isEmpty($paneObject) || $paneDetached == true`. The rail therefore shows its other sections meanwhile; a section an application adds to the rail with an overlay carries the same visibility.
- The pane in the window reads and writes the channel of the main window: what the agent presents next shows in the window, a row opens its form there, and "Back" returns to the table. Its history starts with what the channel held when it moved.
- The window brings the pane back with "Bring back to the main window"; closing the window does the same, and so do the close button and "Back" from the first step, which empty the channel as before. Back, the pane writes `false` and shows what stands on the channel.

The shipped pages `tl-chat/albert.view.xml` and `tl-chat-classic/chat.view.xml` declare the channel `paneDetached` and set both attributes.

The answer text is model output and is rendered through an allow-list on both sides - [rendering the answer](doc:ai/security/output-guard-and-audit#rendering-the-answer) is a security boundary.

### Documents of a chat

A document the agent writes for the user - a report, a letter, slides - is a `tl.ai.execution:GeneratedDocument`: a source (`source`, Markdown, HTML or a TL-Script) with `title`, `kind` (enumeration `tl.ai.execution:DocumentKind`: `markdown`, `html`, `script`) and `createdAt`, part of the chat it was written in (`AgentSession#documents`). A PDF of a text is an export the user takes from the shown document; only a document of kind `script` stores a file (`file`), the result of its script, made again on every change of the source.

- **Written, shown and exported** by `GeneratedDocuments` (`com.top_logic.ai.core.document`), a switch over the kind: `writeSource` (for `script`: run the script read-only with the writer's rights, store source and file in the caller's transaction, or refuse and store nothing), `view` (a complete HTML page for a frame that runs no script: Markdown rendered with its HTML escaped, HTML as written, a `script` document as a card naming its file), `formats` / `format` / `export` (`markdown`: Markdown, HTML, PDF; `html`: HTML, PDF; `script`: its stored file, the script is not run again). Views use the TL-Script functions `aiDocumentExport(doc, format)`, `aiDocumentFormats(doc)` and `aiDocumentFormatLabel(doc, format)` (`DocumentFunctions`). `TestGeneratedDocuments` pins the kinds and the PDF export.

- **Created** by the tool `documents.createDocument` (see [tools and skills](doc:ai/tools-and-skills#documents)), which shows the new document at once. **Changed** by the agent with `text-edit.readText` / `editText` on its `source`, by the user in the edit mode of the document view.
- **Read by every reader of the chat, changed by its owner.** The rule `tl.ai.execution.document.owner` of `tl-ai-core.chatSecurity.config.xml` gives the owner (role `AiChatOwner`) Read and Write. The access parent of the type gives Read to everybody who may read the chat ([access policy for conversations](doc:ai/security/administration#the-shipped-access-policy-for-conversations)). `aiDocumentDelete(doc)` deletes one and refuses a document the acting account may not write. `TestChatSessionAccessPolicy` pins both.
- **Shown** through `PresentationPlace` (tl-ai-core): `createDocument` hands the object to it, and `tl-chat` installs the implementation that writes it to the page's `present` channel, like `present` does. Without a chat page (headless runs, TL-Script) nothing is installed, and the tool is not offered. The `<presentation-pane>` shows a `GeneratedDocument` in the document view of `tl-chat` (`DocumentViewControl`, package `com.top_logic.ai.chat.view.document`) in place of a form; the pane's header names it. The view shows the page of `GeneratedDocuments.view` in a frame that runs no script, a `script` document whose file is a PDF in the PDF viewer. It offers the download: for a sole format one button that names the format, for several formats the menu of the clique `download` with one entry per format. For an account that may write `source`, it offers an edit mode with the source in a Markdown or HTML code editor, saved by the form's own save (`SourceWritableRule`). A `script` document has no edit mode: the view shows its file, not its script.
- **Bound to its chat.** When the conversation opens another chat (a pick in the list, "new chat"), a part of another chat - a document - leaves the channels named in `present`, and with them the pane and the `<selection>` the agent is told (`ChatConversationControl.allowPresenting`).
- **Listed** in the rail section `documents` of both shipped chat pages: `tl-chat/chat-documents.view.xml`, a `<data-list>` over the documents of the open chat, which both pages embed with `<view-ref>`. A row opens the document in the pane; its row commands download the default export and delete the document after a confirmation. The section gives way to what the pane shows, like the other sections.
- **Never a subject.** The derived channel `paneItem` of `albert.view.xml` leaves a `GeneratedDocument` out: a chat started while the pane shows a document would carry the document as its subject, and so pass a part of this chat on to the next conversation.

## Files, screenshots and archived pages in the chat

A file of a message, a screenshot and the archived copy of a web page are shown only in the chat window. No servlet serves them: the chat control reads them as data of its own (`ChatControl.getDownloadData`, data endpoint `/react-api/data` of the window), and checks every request against the signed-in account. A page an agent writes is no data of this kind either: it is a [document of the chat](#documents-of-a-chat), shown in the document frame, which runs no script.

| Data key | Answer | Who may read |
|---|---|---|
| `file/<id>` | the file of a message, displayed by the browser only as one of `ImageContent.ACCEPTED_MEDIA_TYPES`, otherwise as an attachment | the read right of the model on the `AgentFile` (`TidResolver.resolveFile`), which every reader of the conversation has |
| `screenshot/<id>` | the image, only for a stored type `image/*` | `ScreenshotService.mayRead`: the read right of the model on the `Screenshot`, which its owner and every reader of the conversation have |
| `archived-page/<handle>` | the copy as an HTML page (`ArchivedPageView`), rendered through `Converters.markdownToHtmlString` | `PageArchive.mayRead`: the read right of the model on the `ArchivedPage`, which the account whose run read the page and every reader of a conversation that read it have |

A foreign id, an unknown id and a type that is no image all answer "not found", so the answer says nothing about which ids exist. The data endpoint sends an HTML answer with its document policy (`ReactServlet.DOCUMENT_POLICY`); the archived page declares a stricter one of its own in the page, which loads nothing and sends no referrer.

**A file is a picture by its content, not by its name or declared type.** `MessageFiles.content` recognizes the type from the first bytes and answers with it. An HTML page or an SVG drawing, also one uploaded as `image/png`, is sent with `Content-Disposition: attachment` (`DataProvider.isAttachment`), so that it never runs with the origin of the application.

What a tool writes is a reference, not an address: `/screenshot/<id>` (`ScreenshotService.reference`) and `/archived-page/<handle>` (`PageArchive.reference`, carried by the citation as `archiveUrl`). The React chat turns them into addresses of its own control (`screenshotHref` and `archivedPageHref` in `tl-chat/ui/src/api.ts`): an image whose address ends in `/screenshot/<id>` is read from the chat element, and the "archived copy" link of a footnote opens the handle of `archiveUrl`; a link in the text of an answer to either reference is read from the chat element too. The absolute addresses an older answer carries (`https://host/app/screenshot/<id>`) are matched the same way. Outside the chat window a reference opens nothing.

The model-level read policy for screenshots and cookie pools is described under [perceivable binaries](doc:ai/security/administration#the-shipped-read-policy-for-perceivable-binaries).

### Screenshots

`browserScreenshot` (module `tl-ai-browser`) drives the session's headless Chromium, captures a PNG and stores it as a `tl.ai.screenshots:Screenshot`.

**A screenshot is a part of the conversation it was taken in**: the composition `tl.ai.execution:AgentSession#screenshots`. Deleting a chat (`AgentExecutionStore.deleteSession`) deletes its screenshots with it; a screenshot of an unattended run belongs to that run's background session and lives as long as it. The tool stores the capture through `AgentExecutionStore.createScreenshot`, which resolves the run's session on the store's writer thread and commits in a transaction of its own - the screenshot is not rolled back with the turn, which is why the tool is `USER_SCOPED` and not `DATA_WRITE`. Its `owner` is the session's owner. A run that is not recorded has no session, and `browserScreenshot` refuses there before it captures anything.

- **`<id>` is the screenshot's own handle**, not its TID: 16 bytes from `SecureRandom`, base64url, assigned by `ScreenshotService.createScreenshot`.
- A screenshot captured by an unattended run belongs to a session without an owner and has no owner itself: it is readable for administrators, and for the accounts an application lets read that session. `TestScreenshotService` pins the rule. The chat window and `viewDocument` ask the same right of the model, so a grant of the application takes effect in both.

The tool result tells the model to write the image into its answer:

```
Saved screenshot "example.com-20260919-104500.png" (48213 bytes) from https://example.com/.
Show it to the user by writing exactly this markdown image into your answer:
![example.com-20260919-104500.png](/screenshot/a7f3b2...) - the chat shows the picture there;
the reference is no address to open in a browser.
```

Both rendering paths keep it: the React chat parses with `marked`, filters with `DOMPurify` and then points the image at its control (`tl-chat/ui/src/markdown.tsx`), and the Java path renders with `CommonMark` and filters with `HtmlSanitizer`, whose allow-list keeps `img` and drops `javascript:` and `data:`. Both keep only a picture of the application, see [nothing is loaded without a click](#nothing-is-loaded-without-a-click).

In the React chat every picture of a message - a screenshot, a picture of the application, written as Markdown or as HTML - is drawn as a thumbnail (`tl-chat/ui/src/image-preview.tsx`): at most `--chat-thumbnail-width` by `--chat-thumbnail-height` (`styles.css`, overridable by a theme), its aspect ratio kept. The thumbnail is a button - a click, Enter or Space opens the picture in full size in the browser's modal `<dialog>`; Escape, the close button or a click beside the picture closes it, and the focus goes back to the thumbnail. A picture inside a link is left to the link. The classic chat (`tl-chat-classic`) hosts the same React chat and shows the same thumbnails.

### Nothing is loaded without a click

An agent reads mails, web pages and documents of other people, and a text in them can ask it to write
an address with data of the user into its answer. A picture at this address would send the data to
another server as soon as the answer is shown. So no text of a chat makes the browser ask another server
before somebody clicked:

- A picture is shown when it is a screenshot, a `data:image/…` address, or a file of the application: the
  same origin, a path that ends like a picture (`.png`, `.jpg`, `.gif`, `.webp`, `.avif`, `.svg`, `.ico`,
  `.bmp`), and no parameters. Any other address of the application could redirect to another server.
- Every other picture is a link with its alternative text and the server it leads to:
  `Sales 2026 (charts.example.com)`. Inside a link only the text stays. The address is judged as the browser
  reads it, so `//host`, backslashes and mixed case make no difference.
- `srcset`, `<picture>`, `<video>`, `<audio>`, `poster`, `<style>`, a `url(...)` in a style or in an
  attribute of a drawing, and references of a drawing to another file are removed.

To show pictures of another server in answers, serve them from the application, e.g. copy them to its
web resources (`/<context path>/images/chart.png`), or let the agent use a tool that stores them.

`tl-chat/ui/src/foreign-content.ts` holds the rule for the chat element, `HtmlSanitizer` for text the
server renders (`convertMarkdownToHtml`). The server does not know under which hosts a browser reaches
it, so there an absolute address is always a link. Texts of tools, of approval and question cards, of
titles, of sources and of the log of a chat are shown as plain text. The page of a
[document of a chat](#documents-of-a-chat) is displayed under `ReactServlet.DOCUMENT_POLICY`; its export as HTML
carries a policy of its own that loads nothing and runs no script, and the PDF is made without asking a
server.
