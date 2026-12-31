---
description: Read before changing what an agent run is told about its situation - the <environment> block and its {{...}} placeholders (PromptPlaceholders, PlaceholderConstraint, RunEnvironment, EnvironmentTemplate, tl.ai.environment.template), application facts (<facts> on an agent, <chat-conversation><context>, RunFactsBinding), facts by subject type (<subject-types>, <subject-type>, SubjectTypes, AgentFilter), prompt contributors (SystemPromptContributor, TextPromptContributor), the system prompt that is fixed for a conversation (ConversationPrompt, RunPrompt, AgentSession#conversationPrompt, AgentRunner.runTurn), the per-turn <turn-context> block (TurnContext, ensureTurnContext), user preferences (Person#aiPreferences, max-preferences-length) and user memories (remember, recall, MemoryConsent, <user-memory>, aiMemoryDelete), and the subject of a run (RunPrincipal#subject, the one read check in RunSecurity.contextFor, the line "- Subject:", subject-expression of AgentTask, the subject argument of aiAgentChat and aiChat, aiRunSubject() in a script, A2ASubjectResolver).
order: 60
---

# The environment of a run

Every agent run is told in its system prompt whom it works for and what the situation is. One place composes it for every entry point - the chat, `aiAgentChat*`, a scheduled run: `AgentFactory`. A conversation that goes on over several runs keeps the prompt of its [first run](#the-prompt-is-fixed-for-a-conversation). The user's message text is never modified, in the bubble, in the log or in the request.

## The environment block

```
<environment>
You run inside the TopLogic application "Event management demo" as the assistant of one user.
User: Ada Lovelace. Address the user the way they ask to be addressed in their preferences.
Language: Deutsch (de). Write every text the user sees in this language: the notes between tool calls, the questions and the final answer.
Date: 2026-09-19 (Europe/Berlin).
Agent: Albert. Model: claude-sonnet-4-6.
What the application states below is authoritative. Where the application context and the user
preferences disagree, follow the application context.
Application context - what this application states about the situation:
- Subject: {"_tid":"...","_type":"pm:Project","_display":"Airport expansion"}
- Project: Airport expansion
User preferences - what this user asked for:
Keep answers to three sentences.
What you know about this user - kept from earlier conversations, with their agreement:
- [Preference] Prefers the summary before the detail.
</environment>
```

### Placeholders

A system prompt may use these (`PromptPlaceholders`); the run fills them when it starts.

| Placeholder | Value |
|--|--|
| `{{user}}` | the acting account's display name (`Person#getFullName`, else its login name) |
| `{{language}}` | the account's UI language, named in that language and tagged: `Deutsch (de)` |
| `{{date}}` | today in the account's time zone, at day granularity, with the zone |
| `{{agent}}` | the agent's display name, else its identifier |
| `{{model}}` | the model the run talks to |
| `{{application}}` | the configured application name, else the application's own |
| `{{context}}` | the application's stable facts, heading included - or nothing |
| `{{turn_context}}` | what a `<turn-context>` block is, and that its newest one overrides the environment block - or nothing, for a run that sends none and is continued by no other |
| `{{preferences}}` | the account's preference text, heading included - or nothing |
| `{{memories}}` | what the agent kept about the account, heading included - or nothing |
| `{{environment}}` | the whole block |

- **An unknown name is a configuration error, refused where it is written**: for a shipped agent while `TopLogicAgentDefinitions` reads it (the service does not start, naming the agent and the name), for an agent stored in the knowledge base by `PlaceholderConstraint` on `tl.ai.core:Agent#systemPrompt`. A placeholder nobody fills would reach the model verbatim.
- **A prompt that does not name `{{environment}}` gets the block appended at its end**, so every shipped agent carries it without an edit.
- The sections `{{context}}`, `{{turn_context}}`, `{{preferences}}` and `{{memories}}` render whole, heading included, or not at all. A template line that is nothing but an empty placeholder is dropped.

### The prompt is fixed for a conversation

The system prompt stands at the front of every request. The providers' prompt caches key on it ([prompt caching](doc:ai/limits-and-caching#prompt-caching)), and Claude accepts its earlier thinking only behind the same prompt ([providers](doc:ai/providers)). So it is composed with the first run of a conversation, stored at its session (`tl.ai.execution:AgentSession#conversationPrompt`) and sent unchanged by every later run, also after a reload or a restart. A changed agent prompt, skill catalog, delegate list, contributed text or instruction applies to new conversations only. Tools, effort and limits follow the current configuration.

**What is different now is stated in the turn.** The store keeps the values next to the text: every placeholder's value and every stable fact by its name. A later run compares them with the current ones and states each that differs as a line of the [per-turn block](#the-per-turn-block):

```
<turn-context>
Turn: 5
Time: 09:12 (Europe/Berlin)
Date: 2026-09-20 (Europe/Berlin)
Model: claude-opus-5-5
Project: Harbour extension
</turn-context>
```

- **A value that has differed once is stated in every later turn**, also when it is the original one again: an earlier turn of the history states another one, and the newest block is what holds.
- A value that is gone is stated as `None`. Preferences are one line; memories are a heading with one line each.
- Only a value the prompt names is stated: a prompt without `{{date}}` gets no changed date.
- The capabilities out of reach of the run ([capability notices](doc:ai/security/capability-notices)) are compared as well, so a role given or taken during a conversation is stated.
- A skill or delegate the prompt names and the agent no longer has is not stated. Calling it answers that it is not available and lists what is.

**One prompt per agent and account.** The stored prompt belongs to the agent and the account it was composed for. When another agent continues the conversation, or another account, the prompt is composed anew and takes its place. After a change of the account the `<turn-context>` blocks of the earlier turns are left out of the requests as well, because they may state the preferences and memories of the other account.

**Which runs take part.** An entry point that continues a conversation calls `AgentRunner.runTurn`: the chat, a context served over A2A, a headless research. `AgentRunner.run` is for a run of its own, such as `aiAgentChat`; it composes its prompt and stores nothing. A delegate or subagent is a conversation of its own within one run and never sees the stored prompt.

**When it is composed anew**: when all turns of the conversation were removed, when the session has none yet, and when the stored value cannot be read. Removing some turns and a compaction leave it as it is.

The stored prompt holds personal data and the instructions of the agent. It is deleted with the session, no view shows it, the full-text search leaves it out, and only administrators may read the attribute ([access policy](doc:ai/security/administration#the-shipped-access-policy-for-conversations)).

The date has day granularity, never a time or a turn number, and only facts marked `stable` are rendered. What changes while the user talks goes into the per-turn block from the start.

### The template

The wording is the resource `tl.ai.environment.template` (`WEB-INF/conf/resources/tl-ai-core.app-messages_*.properties`), translated like every shipped text. It is not part of the service configuration, so a service-editor save of `AgentApplicationService` (which writes the whole configuration) does not freeze an English template in front of translated headings. An installation that wants other wording sets `<template>` in the `<environment>` section of `AgentApplicationService`, which wins:

```xml
<config service-class="com.top_logic.ai.core.agent.AgentApplicationService">
	<instance class="com.top_logic.ai.core.agent.AgentApplicationService">
		<environment application="...">
			<template>
				<en><![CDATA[...]]></en>
				<de><![CDATA[...]]></de>
			</template>
		</environment>
	</instance>
</config>
```

| Property | |
|--|--|
| `template` (`AgentApplicationService`) | the block's text in the language of the acting account; every placeholder but `{{environment}}`. Unset uses the shipped resource, and where that is unreachable `EnvironmentTemplate.DEFAULT`, the same English text; `TestEnvironmentTemplate` keeps the two together and checks that every shipped language uses the same placeholders |
| `application` (`AgentApplicationService`) | what to call the application in front of the model; empty uses the application's own name |
| `user-preferences` (`AgentPolicyService`) | whether the accounts' preference texts are sent at all; off sends none and keeps the texts |
| `max-preferences-length` (`AgentPolicyService`) | the length cap of one account's text in characters, default 1000; 0 or less means no cap |

## Application facts

A host states facts in three places: for the [type of the subject](#facts-and-instructions-by-subject-type), on the agent and on the page. A run gets all of them: the facts about its subject first, then the agent's own, then the page's.

**On the agent definition**, for facts that need no page - TL-Script without arguments (or the name of a Java class implementing `TopLogicAgentDefinitions.FactConfig.Value`), evaluated in the acting user's context when the run starts, so a headless and a scheduled run get them too:

```xml
<agent name="MyAgent">
	<facts>
		<fact name="Tenant" stable="true">
			<value>currentUser().get(`my:Person#tenant`).label()</value>
		</fact>
	</facts>
</agent>
```

**On `<chat-conversation>`**, for facts that need what a page shows. The `<inputs>` are channels of that page, and their values are the leading arguments of every fact expression:

```xml
<chat-conversation input="chatSession">
	<context>
		<inputs><input channel="project"/></inputs>
		<fact name="Project" stable="true"><value>p -> $p.label()</value></fact>
		<fact name="Selection" stable="false"><value>p -> ifElse(isEmpty($p), "nothing", $p.label())</value></fact>
	</context>
</chat-conversation>
```

`ChatConversationControl` evaluates them on the server when a message is sent or an answer regenerated (the `send` and `regenerate` commands of the chat controls read them from `ChatWindowOffers.facts()`), and `ChatProcessor.sendMessage` binds them for the run through `RunFactsBinding`, which is also how a delegate and a subagent are told the same. The values are computed on the server in the acting account's context, and the browser carries none of them: what a run is told about the page is what the page's own configuration states. A page compiles its facts when it is built, so an expression that does not compile fails the page.

**No value, no line.** One code evaluates every fact (`AgentFact.evaluate`): a fact of a subject type, of an agent and of a page. A fact that cannot be evaluated gives no line and one log line, and the run goes on. A fact whose value is empty or blank gives no line: the line `- Name: ` tells the model nothing and costs tokens on every request. An application that wants to say "none" gives it as the value, as the `Selection` fact above does. The same holds for the `<selection>` of a page.

**Each fact value is one line, in both blocks.** The name and the value of every fact go through `TurnContext.flatten`, in the environment block and in the [per-turn block](#the-per-turn-block), and so does the text of every [memory](#user-memories) in the environment block. Each line terminator (`\R`: CR LF, LF, CR, vertical tab, form feed, U+0085, U+2028, U+2029) becomes a space. The `<` that starts a tag of either block becomes `&lt;`, as `UntrustedEnvelope` does it, so the text stays readable. A tag is matched in the loose form a model also reads as one: any case, with white space around the slash, with attributes or self-closing (`</ environment>`, `< /environment>`, `<environment source='x'>`, `<environment/>`; the same for `turn-context`). A value can therefore neither add a line to a block nor open or close one. This matters because a fact often shows data that a user can write, for example the label of an object, and the environment block tells the model that what the application states is authoritative.

## The subject of a run

A run can be about one object of the application: the project of the page that shows the chat, the object that a scheduled task names, the object that another application names over A2A. This object is the subject of the run. The model reads it as the first line of the application context in the environment block, before the facts:

```
- Subject: {"_tid":"...","_type":"pm:Project","_display":"Airport expansion"}
```

The line gives the identity of the object as JSON, in the form that the tool results use for an object (`ReadFilter.identityJson`). So a question such as "Which tickets are still open here?" needs no more words about the project. Every agent gets the line, and no agent definition must change. The word `Subject` is not translated: it is the word of the configuration and of `tl.ai.execution:AgentSession#subject`. A run without a subject gets the same block as before. A conversation keeps its subject for all its runs, so the block stays the same from turn to turn.

### Turn it on

There is no switch. A run has a subject only when its entry point states one, and then the agent gets the line. An application that states no subject gets the same environment block as before, so its runs do not change. An application that already states a subject, with `<chat-conversation subject>`, `chatStart` or an `A2ASubjectResolver`, gets the line in these runs without a change.

**The chat.** Give `<chat-conversation>` the channel that holds the object of the page:

```xml
<channels>
	<channel name="project"/>
</channels>
...
<chat-conversation input="chatSession" subject="project"/>
```

The first message of a new conversation creates its session with the object on the channel as `AgentSession#subject`. Each run of the conversation takes the subject from its session. An older conversation that the user opens again keeps the object that it was started with. A command can start a conversation about an object on the server with `chatStart(subject, text)` and show it with `<show-object/>`, which opens it on the Albert page or in a `<chat-dock>` (`chatNew(subject, text)` instead puts the text unsent into the composer of a new conversation):

```xml
<execute-script
	function="chatStart($project, 'Give me a short overview of this project.')"
	inputs="project"
>
	<with-result>
		<show-object/>
	</with-result>
</execute-script>
```

A command of the classic user interface shows the conversation with a `<showComponent>` that takes the result as `<input/>` and targets the component of the chat tab ([which conversation the element shows](doc:ai/chat-ui#which-conversation-the-element-shows)):

```
x -> chatStart(subject: $x, text: "Give me a short overview of this event.")
```

**A script.** Give the object as the optional third argument of `aiAgentChat` or `aiAgentChatAsync`:

```
aiAgentChat("my-agent", "Which tickets are still open here?", $project)
aiAgentChatAsync("my-agent", "Summarize the week of this project.", $project)
```

**A scheduled task.** Give `com.top_logic.ai.chat.sched.AgentTask` a `<subject-expression>`: TL-Script that the task evaluates at each run start ([agents on a schedule](doc:ai/script-and-scheduled-runs#agents-on-a-schedule)). The `run-as` account must be allowed to read the object:

```xml
<task class="com.top_logic.ai.chat.sched.AgentTask"
	name="WeeklyProjectSummary"
	run-as="root"
>
	<prompt>Summarize the week of this project.</prompt>
	<subject-expression>all(`my.module:Project`).filter(p -> $p.get(`my.module:Project#name`) == "Website relaunch").firstElement()</subject-expression>
	<schedules>
		<daily time-of-day="07:00"/>
	</schedules>
</task>
```

**A2A.** Write an `A2ASubjectResolver` that finds the object of an incoming conversation, and register it on `A2AService`. A calling tl-ai application sends the label of its subject in the metadata entry `tlAi.subject`. The resolver only finds the object, and the engine checks Read. When no resolver answers, the conversation gets the subject that this application remembered for the context (a peer calls back in a context that this application started), or none.

```java
public class ProjectSubjectResolver implements A2ASubjectResolver {
	@Override
	public TLObject resolveSubject(Request request) {
		Object tlAi = request.metadata().get("tlAi");
		Object label = tlAi instanceof Map<?, ?> map ? map.get(A2AJson.SUBJECT_METADATA) : null;
		return label == null ? null : findProjectByName(label.toString());
	}
}
```

```xml
<config service-class="com.top_logic.ai.a2a.A2AService">
	<instance class="com.top_logic.ai.a2a.A2AService">
		<subject-resolvers>
			<resolver class="my.module.ProjectSubjectResolver"/>
		</subject-resolvers>
	</instance>
</config>
```

### See it

The run detail of the agent activity shows the filled environment block of each run ([what an administrator sees](#what-an-administrator-sees)). In the React user interface, open *Administration > AI > Activity > Runs* (German: *KI > Aktivität > Läufe*), in the classic one *Administration > Monitor > AI agents > Runs* (German: *KI-Agenten > Läufe*). Select the run, and open the group *Environment* (German: *Umgebung*). A run with a subject has the line `- Subject: {...}` as the first line of the application context, before the facts. When an entry point stated a subject and the run has no line, the account of the run may not read the object, and the log has one INFO line of `RunSecurity` that says so ([the read check](#the-read-check)).

### The read check

**One read check.** The entry point states the subject in the run description `RunPrincipal`. `RunSecurity.contextFor` asks the `SecurityContextFactory` with the stated subject, and then checks Read on it with the `modelSecurity()` of the context that the factory returned: the rights that the run really has. If the run may not read the object, the run has no subject, and the log gets one line at level INFO with the entry point, the account, and the type and the identifier of the object, but not its label. Example: a user opens an old link to a project that the user may not read. The run has no subject, and the agent answers as without a project.

The check uses the model access rights of the run. It is made with access checks also where the caller runs without them, for example in a privileged function that calls `aiAgentChat`. In an application without a model security configuration (`<security-config>`), an account that is not an administrator may read no object. So its run gets no subject line. That is the same answer that its tools get.

A delegate and a subagent get the security context of their parent, and with it the same checked subject. A run that a script of a run starts, for example `aiAgentChat` in the script of a tool, also gets the security context of that run ([nested runs](doc:ai/security/tool-authorization#background-and-delegated-runs)). Without a subject argument it has the subject of that run. With a subject argument it has that object only if the run that executes the script may read it, else it has no subject, and the log gets the same INFO line (`RunSecurity.forNestedRun`). The entry point gives the subject to the run as a value: the chat reads the subject of the session on the thread of the send, because the thread of the run can see an older state of a session that was created just before the send.

**Not on the session.** A run does not write its subject onto its session (`AgentSession#subject`). Only the chat gives a session a subject: the subject of `<chat-conversation subject>` or of `chatStart`, when it creates the conversation. The session of a script, of a scheduled task and of an A2A conversation has no subject, and it is not in the list of the conversations about the object. The reason: a role rule over `AgentSession#subject` can let further accounts read a session ([the shipped access policy for conversations](doc:ai/security/administration#the-shipped-access-policy-for-conversations)). These runs can act as an account other than the readers of the object, for example a scheduled task with `run-as="root"`. With a subject on its session, the transcript of such a run would be open to each account that may read the object.

**A2A.** The engine checks the subject, not the `A2ASubjectResolver`. The header of an A2A message names the calling agent but not the subject. A subject that the calling account may not read is named nowhere: not to the agent, not in the answer to the other application (the task metadata `subject`), and not to an `A2AArtifactContributor`. The A2A client sends the checked subject of the run as `metadata.tlAi.subject`, and never the subject of the session.

### The subject in a script

`aiRunSubject()` answers the subject of the run that executes the script: in the script of a tool, in a fact, in the `commit-message` of a script tool. A tool uses it for a [limit that the model cannot change](doc:ai/extensibility#a-limit-from-the-subject-of-the-run). A Java tool reads the same object with `RunSecurity.readableSubject(context)`.

| Run | `aiRunSubject()` |
|---|---|
| `aiChat`, `aiAgentChat`, `aiAgentChatAsync`, `aiResearch`, `aiCallTool` | the argument `subject`; without it `null`, or the subject of the outer run if a script of a run calls the function |
| chat | the subject of the conversation |
| scheduled `AgentTask` | the result of the `subject-expression`; `null` while the `prompt-expression` and the `subject-expression` are computed |
| A2A request | the subject of the A2A context |
| delegate, subagent | the subject of the run that starts it |
| evaluation of agents (`tl-ai-eval`) | the result of the `subject-expression` of the scenario; without it `null` |
| MCP request, and the internal agents of the chat, e.g. for titles | `null`: these runs have no subject |
| outside a run | `null` |

The function checks Read again at each call, with the `modelSecurity()` of the run. So it also answers `null` when the object was deleted or the account lost the right during the run, and the access checks of the script do not matter: a script without access checks gets no object that the account of the run may not read.

## Facts and instructions by subject type

An application states once what its agents must know about an object of a model type. Each run about such an object gets it, from every entry point that states a subject: the chat, `aiAgentChat`, a scheduled task and A2A. It holds for an agent created in the running application too, which has no facts of its own. The entries are `<subject-types>` of `AgentApplicationService`:

```xml
<config service-class="com.top_logic.ai.core.agent.AgentApplicationService">
	<instance class="com.top_logic.ai.core.agent.AgentApplicationService">
		<subject-types>
			<subject-type type="demo.events:Event">
				<fact name="Free places">
					<value>e -> $e.get(`demo.events:Event#remainingCapacity`)</value>
				</fact>
				<instructions>e -> "For an event, always name the date and the room."</instructions>
			</subject-type>
		</subject-types>
	</instance>
</config>
```

A run about an event then reads, right after the subject line:

```
- Subject: {"_tid":"...","_type":"demo.events:Event","_display":"Summer party 2026"}
- Free places: 12
```

and its system prompt has the rule "For an event, always name the date and the room." in front of the environment block.

- **`type`** is a class of the model. The entry holds for the objects of this type and of its subtypes. A type that the model does not have is refused when the service editor saves. At startup the model cannot be read yet, so a run leaves such an entry out, with one log line.
- **`agents`** names the agents that get the entry: the same choice, check and rule "empty means every agent" as for `TextPromptContributor` (`AgentFilter`).
- **`<fact name stable>`** with `<value>` has the form of the facts of an agent and of a page. The value is a TL-Script function of the subject, or the name of a Java class implementing `SubjectTypeConfig.Fact.Value`. `stable` is true by default, and the line stands in the environment block. A fact with `stable="false"` goes into the [per-turn block](#the-per-turn-block). The rule "no value, no line" of the [application facts](#application-facts) holds.
- **Several entries.** All entries whose type is the type of the subject or one of its generalizations apply, in the order of the configuration. When several entries state a fact of the same name, one of them wins, in two steps: first each entry is left out whose type is a generalization of the type of another of these entries. Of the rest, the entry whose type comes first in the depth-first order of the generalizations of the subject's type wins (`TLModelUtil.getReflexiveTransitiveGeneralizations`), and of entries of the same type the first one. Only the winner is evaluated: when it fails or has no value, the run gets no line of that name, and the fact of the more general type does not take its place. The search index uses another rule (the nearest configured type only), because it needs one set of texts for each object; knowledge adds up.
- **Order and names.** The facts about the subject come after the subject line and before the facts of the agent and of the page. A fact of a subject type and a fact of the agent or of the page with the same name both give a line.
- **Rights.** The functions run when the run starts, with the rights of the account of the run, as the facts of an agent do. A run that may not read the object has no subject ([the read check](#the-read-check)), so it gets nothing of the entry.
- **Where it applies.** Every run that `AgentFactory.buildConfig` builds: the run of an entry point, and a delegate and a subagent, each for its own agent. A conversation that an external backend answers (`ConversationBackendService`) runs no agent of the engine and gets nothing. `aiChat` runs no agent and gets nothing either.
- **Which place.** Knowledge about the subject belongs here. A fact of a page is for what only the page knows: a filter, the selection.

### Instructions

`<instructions>` is a TL-Script function of the subject that gives rule text (or the name of a Java class implementing `SubjectTypeConfig.Instructions`): sentences the model follows in each run about the object. All entries that apply give their text, in the order of the configuration, each a paragraph of its own. The text stands in the system prompt after the texts of the [prompt contributors](#prompt-contributors) and before the environment block; when the prompt of the agent places `{{environment}}` itself, the text stands at the end of the prompt. The run record shows the text first, then the block. It is part of the [fixed prompt](#the-prompt-is-fixed-for-a-conversation) of a conversation: a changed text applies to new conversations only, so a value that changes while the user talks belongs in a fact with `stable="false"`. A function that fails costs its own text and a log line, an empty text gives nothing, and the run goes on.

**The instructions are data, not a template.** The engine fills no placeholder in them: a `{{user}}` in the text stays `{{user}}`. And the `<` that starts a tag of the environment block, of the per-turn block or of a mark of untrusted text (`<untrusted_...>`) becomes `&lt;`, the same rule as for a [fact value](#application-facts) and for a tool result. The text keeps its lines and stays a rule, but it cannot close the environment block or open a second one that the model takes as a statement of the application. The text of a `SystemPromptContributor` is a template that the developer writes; text that the users write, for example an attribute of the subject, belongs in `<instructions>`.

**The trust rule.** The engine cannot see which attributes a function reads, or who may write them. A person who may write an attribute that the instructions read therefore writes rules that the agent follows for each account that may read the object. Example: the instructions give the description of an event, and each organizer who may change the event writes this description. This is often the purpose, for example rules that the owner of a project writes for each member. An application that gives such text makes this decision in its configuration, where the function shows which attribute it reads. The recorded run shows the text ([what an administrator sees](#what-an-administrator-sees)).

## Prompt contributors

A fact is a name and a value. Text the model is to **follow** - house rules per client, per project, per account - is a `SystemPromptContributor` in `<prompt-contributors>` of `AgentApplicationService`:

```java
public class ClientHouseRules implements SystemPromptContributor {
	@Override
	public String contribute(AgentDefinition agent, AgentModelAssignment assignment, RunPrincipal run) {
		return rulesOf(TLContext.currentUser()); // null or blank contributes nothing
	}
}
```

`AgentFactory` asks every contributor once per run, in configuration order, after the generated skill and delegate sections and before the environment block is composed, so a placeholder in the contributed text is filled. A contributor that throws costs its own section and a log line, not the run. What a contributor returns in the first run of a conversation holds for [the whole conversation](#the-prompt-is-fixed-for-a-conversation); another text in a later run applies to new conversations.

The third argument describes the run: the account, the entry point, whether it runs in the background, the conversation and the [subject](#the-subject-of-a-run). It is the principal of the run's security context, so its `subject()` is set only when the run may read the object ([the read check](#the-read-check)). It is `null` only for a context that describes no run, which only a test builds.

| | use |
|--|--|
| a named value that holds for the conversation | a stable fact |
| a named value that changes with the next click | an unstable fact, sent in the per-turn block |
| sentences the model is to follow | a contributor |
| sentences about the subject of the run, or text that users write | `<instructions>` of a [subject type](#facts-and-instructions-by-subject-type) |

### A fixed text: `TextPromptContributor`

For a fixed text - what the application is, its domain terms, its rules - `tl-ai-core` ships `TextPromptContributor`:

```xml
<contributor class="com.top_logic.ai.core.agent.TextPromptContributor" agents="TL_SingleAgent">
	<text>
		<de>## Fachwissen
Ein Auftrag ist 'offen', bis er abgerechnet ist.</de>
		<en>## Domain knowledge
An order is 'open' until it is invoiced.</en>
	</text>
</contributor>
```

- **`text`** is translatable (one element per language); a run gets it in the acting account's UI language, with the engine's usual fallback. Write it flush left: indentation common to all lines but the first is removed from the prompt, but the service editor shows it. The service editor writes it as CDATA (`TextPromptContributor.VerbatimTextBinding`), so it comes back as entered.
- **`agents`** is a comma-separated list of technical agent names; empty means every agent, including infrastructure agents such as the prompt improver and the chat titler, which then pay for the text on every run. In the service editor it is a selection of the existing agents (`AllAgentNames.existingAgentNames`); a name no agent has is refused when the service is saved, but not at startup, where the agent definitions and the knowledge base cannot be asked yet.
- **`name`** lets a tool find an entry again; `name="application-context"` marks the application context that the [`tl-init` skill](doc:ai/tools-and-skills#tl-init-the-application-context) writes. Leave it empty otherwise.
- **Placeholders** of an agent prompt are allowed; an unknown one is refused by a constraint at startup and when the service editor saves. A `text` given as a resource key is not inspected.

**Changing it in the running application:** *Administration → Service Editor → Agent application knowledge*, change the text and save (the editor checks the constraints, writes `com.top_logic.ai.core.agent.AgentApplicationService.config.xml` to the autoconf folder and reloads the configuration), then restart that service. No other service restarts with it; a run that starts during the restart is refused. Every conversation begun afterwards gets the new text, and so does every run of its own. An open conversation keeps the text it began with.

The save writes the whole configuration of `AgentApplicationService` with `config:override="true"`, so from then on changes of the other files that configure it (contributors, environment section, object-id hints - for example in a new release of the application) have no effect until the written file is deleted. That is the service editor's behaviour for every service. Whoever may save and restart services in the service editor writes text that reaches every named agent's prompt for every account; grant that right only to accounts that may also write agent prompts.

## The per-turn block

Facts that change while the user talks - the open object, the selected row - travel in the turn, as their own content block of the user message, ahead of what the user wrote (`TurnContext`):

```
<turn-context>
Turn: 3
Time: 14:32 (Europe/Berlin)
Open invoice: RE-2026-0042
</turn-context>
```

- **Two blocks, not one string**: every provider renders a message's content parts as separate blocks, so the user's text stays byte-exact. The tags delimit the block, and the block is read line by line: a value is one line and cannot write a tag of either block, by the same rule as in the environment block ([application facts](#application-facts)).
- **The selection** is the fact worth naming first: `<chat-conversation><selection channel="..."/>` states the selected object in one line - as the JSON identity `{"_tid", "_type", "_display"}` every tool result writes, whose `_tid` the tools take.
- **Changed values** of the system prompt stand before the facts, see [the prompt is fixed for a conversation](#the-prompt-is-fixed-for-a-conversation).
- **Turn number and time of day** are added by the framework to a block that states something else; a turn without per-turn facts and without changed values gets no block. The turn number is what `ChatProcessor` counted (`RunFactsBinding.bind(facts, turnNumber)`); a headless run counts none and omits the line.
- **The model is told what the block means**: the `{{turn_context}}` section of the environment block (resource `tl.ai.environment.turn-context`, fallback `TurnContext.NOTE`) says that the newest block is the current state, also where the environment block states another value, and that earlier ones are past. Every conversation that can be continued has it from its first run, since any later turn can state a changed value; a run of its own has it only if it sends a block (`RunEnvironment.turnContextSection`).

`AgentFactory` composes the block into `AgentParams#turnContext`; `AgentLoop.ensureTurnContext` attaches it to the newest user message where a request is built - once per message, so it cannot be forgotten, survives a compaction (re-attached to the summary, or appended as a message of its own when a truncating compaction left no user message), and each turn keeps its own block so the history does not change under the cache. It is stored on the turn (`Turn#turnContext`, `PersistedTurn.turnContext`), and `ConversationLogReplay` puts it back where the live run had it. The chat bubble shows only the user's text; the transcript of the activity monitor shows the block in its own frame. `AgentLoop` announces it once per run as `AgentEvent.TurnContextComposed`.

## User preferences

`tl.accounts:Person#aiPreferences` (added by `WEB-INF/model/tl-ai-core/extension.tl.accounts.model.xml`) is free text the user writes for every agent, rendered below the application's facts; the template says the application wins where the two disagree. `PreferencesLengthConstraint` enforces `max-preferences-length` where the text is entered, since it is sent with every request of that account. Every React application with this module edits it in the tab *Assistant* of the settings dialog (user menu, *Settings*), contributed by the overlay `WEB-INF/views/settings-tabs.view.xml` of this module with the form `tl-ai-core/assistant-settings.view.xml`.

## User memories

A memory is what the agent writes down about the user, with the user's agreement, and reads back in later conversations: a `tl.ai.execution:UserMemory` with owner, kind (`PREFERENCE`, `FACT`, `FEEDBACK`), text, origin (session, run id) and creation time. `remember(kind, text)` keeps one, `recall(query)` searches those that did not fit into the block; both act for the acting account only - the owner filter is in `AgentExecutionStore.memoriesOf`.

**What reaches the block**: the newest `max-loaded` memories, one line each by the rule of the fact values ([application facts](#application-facts)), naming the kind. In a conversation the list of the first run stays in the [fixed prompt](#the-prompt-is-fixed-for-a-conversation). A memory written in turn 3 appears in the next conversation: the agent wrote it itself, so its own conversation does not state it as a change. A memory that was written in another conversation, changed or deleted meanwhile is a change, and the `<turn-context>` block states the memories that hold now. The text of a deleted memory is not repeated there; it stays in the prompt of the conversations that began with it, which are deleted with them.

**What may be written**: `remember` refuses a memory the user did not agree to in the turn it is called in - a Java check on the call path. `MemoryConsent` is built at run start from the user's own message, and `AskUserTool` records the user's answer on it. The user agrees by asking in their own words ("remember that ...", "merk dir ...") or by agreeing to an `askUser` question whether to remember something; a negation in the answer wins. A nested run inherits the record (`MemoryConsentBinding.bindIfAbsent`), so a delegate cannot agree with itself; a detached subagent builds its record from the task its lead wrote and can keep nothing. Only a message the user wrote counts: a `UserMessage` the framework puts into the user role (a subagent report, a notice, a compaction summary, a lead's task) carries `origin` `AGENT` or `FRAMEWORK`, and when the newest message in the user role is not the user's, the record grants nothing. The check establishes that memory was the subject of the turn and that the user was in favour - not that the stored sentence is what the user meant; that is why the user sees and deletes every memory. The file name of an attachment is not a word of the user: `please remember.pdf` agrees to nothing.

```xml
<user-memory
	enabled="true"
	max-loaded="20"
	max-length="500"
	request-words="remember,merk dir,..."
	affirmative-words="yes,ja,..."
	negative-words="no,nein,..."
/>
```

A section of `AgentPolicyService` (*Agent policy* in the service editor). `enabled="false"` keeps both tools out of every catalog, makes a call that reaches them refuse, and renders no section; the memories are kept. The words are matched against what the user typed, in the user's language.

`tl-ai-demo` shows the memories in the rail of its chat page: a `<data-list>` with the rows ``currentUser().referers(`tl.ai.execution:UserMemory#owner`)`` and a Forget command calling `aiMemoryDelete`, which refuses a memory the acting account may not write (`Write` on the memory, which the shipped policy gives its owner). A memory written during a conversation appears in that list at once.

## What an administrator sees

The filled block, with the [instructions by subject type](#instructions) in front of it, is written onto the run as `tl.ai.execution:AgentExecution#environment` when the run starts (`AgentEvent.EnvironmentComposed`, recorded by `ExecutionRecorder`), so it is there for a run still going and for one that never finished. It is what was sent: in a later run of a conversation the block of the first one, while the values that changed stand in the `<turn-context>` block of the turn. A call of `aiChat` has no such block; its run records the system message of the call there. The details of a run show it in the group *Environment*, in the [AI administration](doc:ai/administration-views) of the React UI and in the agent activity monitor of the classic UI.

## Where the code is

| | |
|--|--|
| `agent/environment/PromptPlaceholders`, `PlaceholderConstraint` | which `{{name}}` exists, and the check |
| `agent/environment/EnvironmentTemplate`, `RunEnvironment` | the default text, empty sections, composing one run's block |
| `agent/environment/ConversationPrompt`, `RunPrompt`, `SituationValue`, `execution/AgentRunner#runTurn` | the prompt fixed for a conversation, and the values that changed since |
| `agent/environment/EnvironmentConfig`, `EnvironmentSettings` | the `<environment>` section and the resource behind it |
| `agent/environment/AgentFact`, `EnvironmentFact`, `RunFactsBinding` | facts: declared, evaluated, bound for a run |
| `security/RunPrincipal`, `security/RunSecurity#contextFor`, `security/RunSecurity#forNestedRun`, `security/RunSecurity#readableSubject`, `AgentFactory#runFacts` | the subject of a run: stated, checked (also for a nested run), read by a script, its line |
| `agent/environment/SubjectTypeConfig`, `SubjectTypes`, `agent/AgentFilter` | facts by subject type, and the agents an entry is for |
| `agent/environment/TurnContext`, `AgentLoop#ensureTurnContext` | the per-turn block and where it is attached |
| `agent/environment/UserPreferences`, `PreferencesLengthConstraint` | the preference text and its cap |
| `agent/environment/UserMemories`, `UserMemoryConfig`, `UserMemorySettings` | the memory section and its configuration |
| `agent/SystemPromptContributor`, `agent/TextPromptContributor`, `AgentFactory#appendContributions` | contributed text |
| `tools/memory/UserMemoryTool`, `MemoryConsent`, `MemoryConsentBinding`, `ConsentWords` | `remember`, `recall` and the consent rule |
| `scripting/AIScriptFunctions#memoryDelete` | `aiMemoryDelete` with its check of the Write right |
