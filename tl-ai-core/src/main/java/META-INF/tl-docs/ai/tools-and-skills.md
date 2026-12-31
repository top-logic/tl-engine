---
description: Read before writing or changing a tool or a skill of the AI modules - the tool contract of tl-ai-tool-api (Tool, ToolMode, Tool.mode/refusal/unavailableReason/confirmEveryCall, @ToolMethod, ToolExecutionContext.resolveObject, RunInfo, UntrustedEnvelope, ToolRegistryService), the dispatcher (AnnotatedTools, ToolCatalog, DynamicToolCatalog), the data tools (ObjectEditTool, query, present, changeData, TidResolver, QueryLanguage), the document tool createDocument (DocumentTools, PresentationPlace), skills and tool overlays (loadSkill, the condition <offered-if> of a skill with SkillCondition, ToolOffer, deferred tools and tool references), and the skills tl-init and tl-deep-research.
order: 61
---

# Tools and skills

## The tool contract

`tl-ai-tool-api` (package `com.top_logic.ai.tool.api`) holds the contract, so a tool is defined without depending on `tl-ai-core`:

- `Tool` - `execute(Map<String, Object> args, ToolExecutionContext context) → ToolResult`.
- `ToolMode` - `READ` (parallel-safe, no approval); `USER_SCOPED`, `DATA_WRITE`, `STRUCTURAL` (serial, need approval, enrol in the turn's transaction); `EXTERNAL` (serial, needs approval, no transaction - the change lands in another system).
- **Per call, not only per tool.** `Tool.mode(args)` says what one call changes: a dry run of a write tool is `READ`, so it needs no approval and stays out of the turn's transaction (`@ToolMethod(dryRun = "param")`). `Tool.refusal(args, ctx)` refuses a call before anybody is asked to approve it (`@ToolMethod(check = "method")`). `ToolCatalog.callMode` is the one answer approval, transaction and log go by. A tool still refuses the same calls in `execute`, because not every caller asks first.
- **Per run.** `Tool.unavailableReason(ctx)` says why a tool can do nothing in this run (`@ToolMethod(unavailable = "method")`) - `present` on a page that displays no channel to show on. `AgentLoop` leaves such a tool out of the schemas of every request (`ToolPermissionFilter.offeredIn`) and answers a call that names it anyway with the reason. This is no permission: nothing is withheld from the user.
- **Confirmed at every call.** A tool with `@ToolMethod(confirmEveryCall = true)` (`Tool.confirmEveryCall()`), or a TL-Script tool configured with `confirm-every-call="true"`, asks a person before each of its calls, whatever its mode, see [tools that ask at every call](doc:ai/security/tool-authorization#tools-that-ask-at-every-call).
- `@ToolMethod` / `@P` - the annotations from which `AnnotatedTools` creates tools by reflection. The modules are compiled with `parameters=true` for it.
- `ToolExecutionContext` - what the framework tells a tool about the call; the concrete `ToolContext` lives in `tl-ai-core`. `resolveObject(id)` turns the `"TypeName:id"` a model wrote into the object, under the run's read rights - which is how a `TLObject` parameter of an `@ToolMethod` is coerced, so a Java tool resolves an identifier exactly as a script tool does and cannot forget the check. `resolveFile(id)` does the same for a `BinaryData` parameter: it answers the file of the object named, see [Java tools](doc:ai/extensibility).
- `RunInfo` - which run the call belongs to (run id, conversation, agent, model, parent run), as plain strings: `ToolExecutionContext.runInfo()` for a tool, `RunInfoBinding.current()` for code beneath one. The run's persistent `AgentExecution` is not readable from a tool - the store writes it at a newer revision; the id is a token to hand back to `AgentExecutionStore`, never an object to read.
- `UntrustedEnvelope` / `AnswerMarking` - the `<untrusted_…>` tags that say a tool answer is data, not instructions, and who puts them on. A `@ToolMethod` answer is marked as `MODEL_DATA` by default; `marking = AnswerMarking.NONE` is for an answer that is the application's own sentence or an instruction the agent is meant to follow, `AnswerMarking.TOOL` for a tool that marks its own content. An answer that already is one complete envelope block is never wrapped twice. See [result filtering](doc:ai/security/result-filtering#marking-untrusted-content).
- `ToolRegistryService` - the service-level registry of tool factories, with qualified names `{factory}.{tool}`.

A tool has three names: the bare `Tool.name()` the model calls, the configured `{factory}.{tool}` name an administrator writes, and the provider-safe `factory__tool` form the registry keys it by. `ToolIdentity.names()` lists them, and every policy entry matches any of the three.

## The dispatcher

- `AnnotatedTools` (in `tl-ai-tool-api`) scans `@ToolMethod` methods into `Tool` instances.
- `ToolCatalog` - the frozen registry of a run, with JSON-Schema validation of the arguments; a call for an absent tool is answered with which absence it is (`ToolCatalog.absenceReason`), see [capability notices](doc:ai/security/capability-notices).
- `DynamicToolCatalog` - the catalog with skill overlays, see below.
- Sub-packages of `com.top_logic.ai.core.tools`: `model/` (model browser, editor, search, the object tools), `script/` (TL-Script execution), `interaction/` (delegation, `askUser`, skills), `task/` (task store), `config/` (schemas, layouts), `web/` (web search, web fetch, browser), `memory/`, `registry/` (factories, TL-Script tools), `util/` (serialization, I18N).

### The data tools

- **`ObjectEditTool`** - `object-edit.updateObject` / `createObject` / `deleteObject`, core tools of the entry-point agent: one object the agent knows by its id, changed in one call. Values are converted on the server by the attribute's type (`AttributeValues`), a file is named by the id of the object that carries it, the handlers of the model and then its constraints are asked before the commit (`ModelReactions`, `ObjectConstraints`, see [the agent loop](doc:ai/agent-loop)), and rights are checked per object and per attribute before the first write - for a new object's initial values with the engine's create-time question (`isAllowedInitial`), as the create dialogs ask it. A call in a system context is refused: the engine checks no rights there and records no user. `createObject` takes the new object's parts in `values` (a composition's objects, nested up to three levels) and creates the whole tree in one call and one approval, with the constraints asked once it is complete - which is what makes an object with a mandatory composition creatable at all. [Object tools](doc:ai/security/object-tools) has the checks.
- **Reading and changing with TL-Script are two tools.** `query` / `present` (READ, group `data.read`) and `script-exec.changeData` (DATA_WRITE, group `script`; making the change costs `data.write` on top). `changeData` refuses a script that only reads before any approval prompt; its dry run runs the change in an interaction of its own, in a transaction that is always rolled back, and answers what it would change, including the changes of the handlers of the model (`ChangeReport`). It runs in the state [dry run](doc:script-side-effects) of the execution (`DryRun`): a function with an effect outside the knowledge base is not executed and returns `null`, and the answer lists the call - with its arguments as far as the user may see them, or by its name only, if a handler or another script without security checks made it. What is a read is decided on the whole expression (`SideEffects`), not by the engine's `HasSideEffects`, which looks at the outermost call only. A call of a configured TL-Script function (`ConfiguredTLScriptFunctions`) is a read when the function only reads, also through the configured functions it calls - the engine reads this from the function bodies - so an application's own reading functions can be used in `query` and `present`. One exception: the query of `present` may create transient objects (`new(type, transient: true)`) and set their attributes, so an evaluation that is not to be stored can be shown as a table - of a model type, or of a type of a transient module the query defines itself with the TL-Script function `modelInstantiateModule(definition)`, whose attributes become the columns and whose references between its classes may give the children of a tree table (`types` resolves the names of its classes in the module, too); it runs without modifications (`TLScriptExecutor.executeTransient`), so a write to the knowledge base fails and refuses the call, and an effect outside the knowledge base is still refused before it runs. A transient object has no id: the answer marks it `_transient` instead of `_tid`. A refusal names the first function with an effect, for a configured function its name; a refusal because of an effect outside the database names the built-in function with the effect and the configured function it is reached through. How a function declares its effect is described in [side effects of TL-Script functions](doc:script-side-effects). A set of objects chosen by a condition is changed this way.
- **`InstanceBrowserTool`** - `getInstance` / `listInstances` read objects by id and list the instances of a type through `ReadFilter`. For a type with an `<agent-representation>` they show the description the application wrote for its agents instead of the attributes; [agent representation](doc:ai/agent-representation) describes the annotation and every tool that uses it.
- **`QueryLanguage`** holds the TL-Script a model is taught: the rules of the language (`RULES`) and a cheat sheet of its functions, which starts with the rules. The first query of a run that fails (it does not compile, or fails while it runs) is answered with the rules and the reading part of the sheet, a later one of the same run with the message and a line that the sheet came with the first (`ReadingHelp`, one per run in `ToolContext.readingHelp()`, shared by `query` and `present`, new for a delegate and a sub-agent; after a compaction of the run's conversation the next failed query gets the sheet again).
  - The content of a skill and the system prompt of an agent get the whole sheet in place of `<<QUERY_LANGUAGE_CHEAT_SHEET>>`, or only the rules in place of `<<QUERY_LANGUAGE_RULES>>`. The same holds for a skill the MCP server publishes. A stored text keeps the placeholder: a page that edits a skill or an agent and the tools `getFrameworkSkill` / `getFrameworkAgent` show it. Use one of them, never a copy of the rules: `tl-change-data` has the sheet, `TL_ScriptWriter` and `tl-design-script-document` have the rules.
  - Script in a skill, a prompt, the description of a tool (`@ToolMethod`, `@P`, `<exposed-tool>`), or a message a tool answers, is marked, so that `TestScriptExamples` compiles it: an expression stands between two double backquotes, a complete script in a block with the language `tlscript`, and a mistake to avoid between two double backquotes after the word "not". The test covers all AI modules and reports script that is not marked. Its examples use the types of `test.scriptexamples.model.xml`.
- **`TidResolver`** turns a model-supplied `TypeName:id` into a `TLObject`, and is the only place that does - every call is a read check. An identifier that does not resolve is classified by `TidDiagnostics` rather than answered with one generic sentence: a uuid, a printed object, an unknown or abstract type, an id of the wrong shape, or a code this application speaks (a pattern and a sentence in `<object-ids>` on `AgentApplicationService`, which is tried first). This runs on the error path only. All of these messages are model-facing English literals, not resources, see [development rules](doc:ai/development#text-for-the-model-and-text-for-people).

### Documents

`DocumentTools` (`com.top_logic.ai.core.tools.document`) has one tool, `documents.createDocument(title, kind, content)`, a core tool of the entry-point agent. It stores a [document of the chat](doc:ai/chat-ui#documents-of-a-chat) - a `tl.ai.execution:GeneratedDocument` with the text as its source - and shows it beside the conversation through `PresentationPlace`. The answer names the object id and the source attribute.

- `kind` is a classifier of the enumeration `tl.ai.execution:DocumentKind` (`markdown`, `html`, `script`), checked before anything is stored.
- A PDF of a text is no reason for a script: it is an export the user takes from the shown document (`aiDocumentExport`, see [documents of a chat](doc:ai/chat-ui#documents-of-a-chat)). The kind `script` is for a PowerPoint deck, an Excel workbook or another file made from application data. The tool runs the script read-only before it stores anything; on an error it answers the message only and creates nothing. The answer names the file, its format and size. The skill `tl-design-script-document` is the reference for such scripts (deck, slides, elements, Excel, PDF); `TestScriptDocumentReference` evaluates its examples.
- A change is no second call: the model reads and edits the source with `text-edit.readText` / `editText` on the id the tool answered with. For a `script` document, `editText` writes through `GeneratedDocuments#writeSource`, so the file is made again with the source or nothing changes. `updateObject` stores the source of a `GeneratedDocument` through the same rule when the call sets its `source` or its `kind`; a value for its `file` is refused, since the file is made from the source. `createObject` refuses a `GeneratedDocument`: a document needs its owner and its chat, which only `createDocument` sets.
- `READ`, group `workspace`: it changes no business data, and the document belongs to the chat. It is not offered where `PresentationPlace` has no place for the run (`unavailable`), i.e. without a chat page that displays a `present` channel.

## Skills and tool overlays

An agent advertises its own tools plus a catalog of skill names (packages `tools/`, `agent/skills/`); `loadSkill("id")` hands over the skill's instructions and, if it declares any, its tools. The `### Available Skills` catalog of the system prompt is generated once, when the agent is built, and the instructions arrive as a tool result at the end of the conversation. How the tools get into the request depends on the model, see [how a model gets the tools of skills](#how-a-model-gets-the-tools-of-skills).

**Names.** A skill is named in the form of the Agent Skills specification: lower-case words joined by single hyphens. The skills shipped with the engine carry the prefix `tl-` (`tl-query-data`, `tl-change-data`), the shipped agents the prefix `TL_` (`TL_SingleAgent`). Both prefixes are reserved: `ReservedPrefixConstraint` on the `name` of `tl.ai.core:Skill` (`prefix="tl-"`) and of `tl.ai.core:Agent` (`prefix="TL_"`) refuses a stored definition that uses one. An application names its skills like `ingredient-costs`, so an MCP endpoint publishes them under their own name (see [the MCP endpoint](doc:ai/security/mcp-endpoint#skills)); the migration `Ticket_30618_rename_shipped_skills` of `tl-ai-core` replaces the earlier names `TL_<camelCase>` of the shipped skills in stored agents and skills.

The tool array is in front of the system prompt and of every message in the rendering every provider caches by, so a changed array costs the whole cache: appending leaves every byte before the append point identical, reordering leaves nothing to match. The catalog therefore has three layers and always advertises them in this order, whatever order they were added in (the table describes a model whose tools are appended):

| Layer | Contents | Stable |
|---|---|---|
| base | the agent's `<tools>` and the tools of its MCP servers | yes |
| framework overlays | `loadSkill`, `listTools` - what every agent carries | yes |
| skill overlays | one per loaded skill, in load order | no |

The first two are the **stable prefix** - `ToolRegistry.stableToolCount`, its size after the run's permission filter. The order is the catalog's, not the call order: `AgentFactory` builds the `SkillTool` first - which restores the session's loaded skills while it is constructed - and adds the framework overlays afterwards, because `listTools` reports the `SkillTool`'s state; in call order a restored skill would sit in front of `loadSkill`, where a freshly loaded one never sits. For the same reason the loaded-skill set is ordered end to end, from `LoadedSkillsBinding` through `ChatProcessor` and `ChatState` to the session attribute `loadedSkills`, an ordered list. [Prompt caching](doc:ai/limits-and-caching#prompt-caching) says where the cache breakpoint goes.

With appended tools, overlays are bounded: at most `DynamicToolCatalog.DEFAULT_MAX_SKILL_OVERLAYS` (8) skills keep their tools loaded, and loading one more drops the overlay whose tools were called longest ago - no timer, no per-turn bookkeeping. The `loadSkill` answer names the skills that left, because the model read their instructions earlier in the conversation, and a call for an evicted tool is answered with "load the skill that has it" rather than "no such tool" (`setReachableBySkill` is about what the agent could reach). There is deliberately no `unloadSkill` tool: it would be advertised in every request of every agent for a saving the ceiling already guarantees.

A compaction changes the messages, never the tool array: the tools of a loaded skill stay. The instructions may be gone, because a summarizing compaction can replace the turn that carried them, so `AgentLoop` tells the registry (`ToolRegistry.historyCompacted()`) and `SkillTool` forgets which skills' text it delivered; the next `loadSkill` delivers the text again without registering the tools twice. `TestSkillTool` and `TestSkillOverlayRequestShape` pin both. Deferred tools are the exception, because the model sees them only through the conversation, see [below](#references-that-left-the-conversation). `AgentEvent.ContextComposition`, emitted before every provider call, carries `loadedSkills` in load order; it rides the SSE stream (`context_composition`) and is persisted on the turn, so the transcript says which skills each request paid for.

### How a model gets the tools of skills

Claude signs its thinking together with everything that precedes it, the tools included (see [thinking](doc:ai/providers#the-api-family-of-a-model)). A tool appended in the middle of a run would cost all thinking before it, so for Claude a load leaves the tool array as it is. Before each request, `AgentLoop` asks `ToolRegistry.offer` for the tools in the way (`ToolLoading`) of the model actually called, also after a failover. Which way applies to which model, and how to configure it, is described in [tool loading](doc:ai/providers#tool-loading).

| `ToolLoading` | Tools of the request | What a load changes |
|---|---|---|
| `DEFERRED` | the stable prefix, then the tools of all skills with `defer_loading`, which the model does not see | the result of `loadSkill` references the tools |
| `UPFRONT` | the tools of all skills, as ordinary tools of the stable prefix | only the instructions arrive |
| `APPEND` | the stable prefix, then the tools of the loaded skills | the tools are appended |

- With `DEFERRED` and `UPFRONT`, the order is that of the agent's skills; a tool of several skills occurs once, a tool the agent has anyway keeps its place and is not deferred, and no skill is dropped.
- Offering a tool grants nothing: `SkillTool` declares to the catalog only the tools `loadSkill` would hand over, and each request and each call is checked as any other.
- With `DEFERRED`, a call of a tool the conversation does not reference is answered with "load the skill that has it". With `UPFRONT` the model sees the tool, so the call is executed without loading the skill.
- A deferred tool without a reference takes no context, so `AgentEvent.ContextComposition` does not count it (`ToolOffer.visible`).

**References.** A tool names the tools its result makes available with `ToolResult.referencing(text, toolNames)`; `loadSkill` and the sign-in tool of an MCP server do. The result holds the text and a `ToolReferenceContent` for each tool, in the conversation, the log and a compaction, whatever model is called. `MessageHistorySanitizer` removes the references to tools that are not among the deferred ones of the request, so every other model gets the plain text. The Anthropic API takes a `tool_result` with references only, so `AnthropicRequestBuilder` writes the text as a block behind all results of the message. `PrefixFingerprint` covers a deferred tool from the first reference to it on.

#### References that left the conversation

A compaction can remove the message with the references, and so can removing turns. The model then no longer sees the tools. `DynamicToolCatalog.offer` compares the loaded skills with the references in the conversation before each request. A skill with a missing reference counts as not loaded, and `AgentLoop` appends a message telling the model which skills to load again (`AgentEvent.SkillsUnloaded`, recorded in the log). `loadSkill` then delivers references and instructions again. Nothing happens for a skill whose references are still there.

The same holds when a conversation goes on with Claude after another model loaded a skill: the references are in the conversation, so the skill stays loaded.

**Tools of MCP servers.** The tools of a server the user signs in at during a run are deferred too, and the result of the sign-in references them. Tools that appear without a tool call that could reference them - the user signed in elsewhere between two turns -, and those whose references left the conversation, are appended as ordinary tools.

`TestThinkingSignatures` runs all of this against a server that checks signatures as the API does; `TestToolLoading` pins the requests of each way.

### Skills and the rights of the user

Which skills and tools an agent is offered depends on the acting user's rights: a skill whose every tool is denied is not offered, and `loadSkill` hands over only the permitted tools - see [capability notices](doc:ai/security/capability-notices).

### A skill under a condition

A skill of the configuration can state when it is offered: `<offered-if>` (`SkillCondition`), as a TL-Script without arguments or as a Java class, see [script properties](doc:tl-script-properties). It answers whether the application can do at present what the skill is for, not what the user may do.

```xml
<skill name="order-supplies"
	description="Load when the user wants to order supplies."
>
	<offered-if><![CDATA[if(all(`my.module:Supplier`).size() > 0, true,
		#("No supplier is set up."@en, "Es ist kein Lieferant eingerichtet."@de))]]></offered-if>
	<content>...</content>
</skill>

<skill name="tl-init">
	<offered-if class="com.top_logic.ai.core.tools.context.DevelopmentSourceCondition"/>
	...
</skill>
```

- **The result** is `true`, or the reason why the skill is not offered: an internationalized text (`ResKey`) or a string. Everything else - `false`, no value - keeps the skill from being offered with a general reason. A condition that fails does so too and writes a warning to the log.
- **The account.** The condition is evaluated with the rights of the account the run acts for, for an MCP request with those of the caller. What it reads does not count as a source of the answer.
- **When.** Each run evaluates it for the `### Available Skills` catalog, and `loadSkill` and `listTools` evaluate it anew, so a condition that changes during a chat is respected in the same chat. Keep it cheap. A skill that is loaded already stays loaded.
- **What the agent says.** The skill is missing in the catalog. `loadSkill` and `listTools` give the reason in English, and the agent tells it in the user's language. `framework-wiring.listFrameworkSkills` and `getFrameworkSkill` report it as `notOffered` to whoever administers the agents.
- **Rights.** The tools of a skill whose condition is met are checked as always. A skill whose condition is not met does not make a delegate usable and adds no capability to the notice.
- **Stored skills** have no condition of their own. One that replaces a configured skill of the same name keeps the condition of that skill.

`TestSkillCondition`, `TestTopLogicAgentDefinitionsFunctions` and `TestMcpSkillCondition` pin this.

### `tl-init`: the application context

`tl-init` is the counterpart of `/init` in Claude Code: Albert writes the **application context**, one Markdown document saying what the application is for, who works with it and on what, what the users' terms mean, what the calculated values mean and which rules hold - what the model does not tell an agent. The skill is defined in `tl-ai-core.conf.config.xml`.

**Where it lives.** The context is development material, so it lives in the application's source and is deployed with it: a `TextPromptContributor` with `name="application-context"` (`TextPromptContributor.Config.APPLICATION_CONTEXT`) among the prompt contributors of `AgentApplicationService` ([prompt contributors](doc:ai/environment#prompt-contributors)):

```xml
<config service-class="com.top_logic.ai.core.agent.AgentApplicationService">
	<instance class="com.top_logic.ai.core.agent.AgentApplicationService">
		<prompt-contributors>
			<contributor class="com.top_logic.ai.core.agent.TextPromptContributor"
				name="application-context"
			>
				<text>
					<de><![CDATA[# Anwendungskontext: ...]]></de>
					<en><![CDATA[# Anwendungskontext: ...]]></en>
				</text>
			</contributor>
		</prompt-contributors>
	</instance>
</config>
```

- `text` holds at most 8000 characters (about 2000 tokens) with the placeholders of an agent prompt. The save writes **the same text into every language the application supports**, so a context written in German still reaches a user whose language falls back to English; an agent reads it and answers in its user's language. A developer who wants translations edits the file.
- `agents` is written empty, so every agent gets the context, the infrastructure agents included. Agents a developer names are kept: a later save replaces only the text.
- A changed text takes effect when `AgentApplicationService` is restarted (*Agent application knowledge* in the service editor); that restart touches no other service.

**How the save writes the file.** `saveApplicationContext` writes into the `WEB-INF/autoconf` folder of the top-level project (`Workspace.topLevelWebapp()`), never into `tl_autoconf_dir` or the snapshot the service editor saves. `ApplicationContextSource` picks the file:

1. every file that already holds the entry - normally one; a second one exists when the service editor saved `AgentApplicationService` after the entry was written, and both are updated;
2. otherwise the file that configures `AgentApplicationService` and is read last (files are read in name order, and one with `config:override="true"` drops what earlier ones said), where the entry is added to `<prompt-contributors>`;
3. otherwise a new file `ai-application-context.config.xml` that adds the entry **without** `config:override` - the contributors are an unkeyed list, to which a later layer appends. Its name differs from the service editor's `com.top_logic.ai.core.agent.AgentApplicationService.config.xml` and sorts before it, so a later service-editor snapshot (which then contains the entry) replaces the entry instead of adding it twice.

The file is edited in place: only the entry is written, every other character stays (`XmlSpans`). The answer names the file and tells the developer to restart the service and commit the file.

**Only in the development environment**: the skill is offered when `tl_operation_mode=development` and the project's `src/main/webapp` exists (`DevelopmentSourceCondition`, `DevelopmentWorkspace`); elsewhere Albert says why it is not. An agent that carries the save without the skill is not offered it there either (`Tool.unavailableReason`). `readApplicationContext` works everywhere; in development it also reads the source file and returns a saved text that is not active yet, saying so.

**What the skill does**, in one run of 15-20 turns (the default turn limit is 60):

1. `readApplicationContext` - an existing context is revised, not started over.
2. The model, read in more depth than the outline (`outlineModel`, `tl-model-exploration`): the calculation rule of every derived attribute (`getCurrentAnnotations`, the `expr` of its `storage-algorithm`), parts and enum values the outline leaves out, and what each type and attribute says (label, description) against what it does. Every discrepancy is reported to the user and neither fixed nor written into the document. The application's objects are not analyzed.
3. An interview of at most five `askUser` calls in the user's language: purpose, users and their tasks, their terms, rules and procedures, what the agents should take care of or avoid.
4. A draft in fixed sections (Purpose, Users, Terms, Core objects, Calculated values, Rules), short, stating only what the model does not say and nothing that neither the model nor the user said; a calculated value gets its meaning, not its expression. It is shown in one code block followed by a choice "save" or "change".
5. `saveApplicationContext` with the whole document: a `STRUCTURAL` call, so the user approves it and sees the text while doing so - that approval is the review. It is refused before any prompt when the account is no administrator, the text is empty or too long, or it names an unknown placeholder. The file is written when the call runs; the turn's transaction does not cover it.

The skill changes nothing but the context - a rule of the skill, not of the run: Albert's write tools stay offered while it is loaded, guarded by their approval.

`TestInitSkill` (`tl-ai-eval`) runs the shipped Albert on a scripted model with a temporary folder as the application's source: the workflow with exactly one approval for the save, the restart after which the next prompt carries the text, a re-run that replaces the entry, the additive file keeping the rest of the service's configuration, the skill not offered outside development, and a declined approval writing nothing. `TestApplicationContextSource` (`tl-ai-core`) pins the file edits against the engine's configuration reader and its layering. Whether a real model follows the workflow takes a run against a real model.

### `tl-deep-research`: research on the public web

`tl-deep-research` has the assistant research a topic on the public web: it plans sub-questions, spawns one `TL_ResearchWorker` per sub-question in one turn, waits with `wait_for_subagent` and writes one report that links the pages the workers read; it keeps the report as a document of the chat with `research.saveReport` and answers with a short summary where the document is shown beside the chat, else with the same report, so a headless `aiResearch()` run keeps one too and returns the report. The worker carries `webSearch` and `webFetch` only - no application data, no writes - and the lead reads no page itself. An application needs a search engine on `WebToolsService` and a `<background-allowlist>` that admits `egress`. [Web research](doc:ai/deep-research) describes the run, the effort levels, worker models, the configuration and `aiResearch`.
