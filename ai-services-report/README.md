# Consolidation of the AI services (ticket #30772)

Branch: `CWS/CWS_30772_ai_services_consolidation`, based on master `b08e6b42e2`. Not pushed, no PR.

Other files of this report:

- [inventory.md](inventory.md): one row per service, state of master before the change, with the verdict.
- [magic-strings.md](magic-strings.md): 31 findings with file and line.

Line numbers in this report refer to master `b08e6b42e2` (the state before the change), unless a text says "now".

## 1. Result in short

The engine had 25 AI services. It has 16 now. Ticket #30712 (other branch) replaces the two index services, they are out of scope here.

| Before | After | Commit |
|---|---|---|
| `InteractionTimeoutService` | Two properties of `AgentRuntimeService`: `approval-timeout-minutes`, `question-timeout-minutes` | `f6dc54ed58` |
| `ScreenshotService` | Plain class `Screenshots` | `a250a999ce` |
| `GeneratedHtmlPageService` | Plain class `GeneratedHtmlPages` | `a250a999ce` |
| `CitationKinds` | Removed. Plain class `SourceKinds`. The marker syntaxes are the property `citation-marker-syntaxes` of `AgentApplicationService` | `e5053fe9e0` |
| `ResearchRuns` | Part of `AgentExecutionStore` | `0410651c77` |
| `SubagentWorkers` | Plain class, started and stopped by `AgentExecutionStore` | `b59ac247d2` |
| `PageArchive` | Part of `AgentExecutionStore`. Settings `archive-pages`, `archive-retention-days` on `WebToolsService` | `1d8ddc4677` |
| `CookiePoolService` | Plain class `CookiePools` | `5d84eae136` |
| `ConversationBackendService`, `ChatWindowService` | One service `ChatService` | `969fd7d29a` |

Kept without change of their role: `LLMProviderService`, `AgentRuntimeService`, `AgentApplicationService`, `AgentPolicyService`, `TopLogicAgentDefinitions`, `AiToolAccessService`, `ToolRegistryService`, `McpServerRegistry`, `WebToolsService`, `AgentExecutionStore`, `BrowserToolsService`, `MCPServerService`, `A2AService`. Out of scope: `AiIndexService`, `VectorIndex`.

One more commit removes shipped configuration that only repeated Java defaults (`BrowserToolsService`, `MCPServerService`).

## 2. Findings

### 2.1 Services

1. **`CitationKinds` made the application declare what an answer may cite.** The validator dropped a citation whose kind was not declared (`tl-ai-core/.../citation/CitationValidator.java:315-319`). Nothing needs that list: a run can only cite what it read, and the reading list already holds that. The property `description` of a kind was read nowhere.
2. **`CitationKinds.WEB = "web"` was a configured string that code branched on.** Defined in `CitationKinds.java:56` and `:59`, declared again in `tl-ai-core.conf.config.xml:249` and `:258`, used in `CitationKinds.java:194`, `:205`, `:216`, `:259`, `ResearchReport.java:181`, `FindingTools.java:314`, and as a literal in the client (`tl-chat/ui/src/citations.tsx:96`). An application that removed the kind `web` from its configuration lost every web citation.
3. **`InteractionTimeoutService` was two numbers.** It had no timer and no state. The values are read per request (`AgentLoop.java:1976`, `AskUserTool.java:62`, `AskLeadTool.java:148`, tl-chat `DtoMapper`, `RunStateFrame`).
4. **`ScreenshotService`, `GeneratedHtmlPageService` and `CookiePoolService` had an empty configuration and no lifecycle.** They were static helper code in the form of a service (`CookiePoolService.java:103-106`).
5. **`ResearchRuns`, `SubagentWorkers` and `PageArchive` only had a lifecycle, and it belongs to the store.** `SubagentWorkers` depended only on `ThreadContextManager` (`SubagentWorkers.java:46-48`), so the order of its shutdown against the store was not defined, although a subagent records through the store.
6. **tl-chat had two services** that are both on by default, have no dependents and no shared reader.
7. **Shipped configuration repeated Java defaults.** `tl-ai-browser.conf.config.xml:131-146` repeated 14 defaults, `tl-ai-mcp-server.conf.config.xml:29-33` three. A changed Java default would not have reached the product.
8. **Existing bug, not fixed here.** `ScriptToolConfigPersistence` (`tl-ai-core/.../ScriptToolConfigPersistence.java:45-80`, `:121-123`) replaces the stored file of `ToolRegistryService` with the script tool factories only. So it deletes a change that an administrator made to `ToolRegistryService` in the Service Editor. This needs a ticket of its own.

### 2.2 Magic strings

[magic-strings.md](magic-strings.md) has 31 findings. This branch removes the first one (citation kinds, groups a and b). The findings with the highest risk that are still open:

- Provider family strings `anthropic`, `openai`, `xai` (`EffortLevels.java:35`, `ProviderFieldMode.java:65`, `AgentFactory.java:1042`). The family is a free string in configuration.
- Model name heuristics (`BedrockConverseProviderConfig.java:106`, `VertexProviderConfig.java:91`, `AnthropicRequestBuilder.java:527`).
- Free string tuning values `tool-choice`, `thinking-effort`, `reasoning-effort` (`ToolChoice.java:56`, `EffortLevels.java:30`). A wrong value is found late.
- Capability names in `ModelCapabilityModeSelector.java:143-147`: a typo hides a field silently.
- Tool names matched by code: `remember` / `recall` (`UserMemoryTool.java:63`), `endsWith("askUser")` (`tl-ai-a2a/.../AgentRunBackend.java:353`), skill `tl-deep-research` (`HeadlessResearch.java:79`).
- About 40 SSE event names and the chat command names exist once in Java and once in TypeScript (`ChatSSEHandler.java:487-953`, `tl-chat/ui/src/chat-store.ts:374-395`, `ChatControl.java:125-437`, `api.ts:109-686`).

## 3. Target design

Two rules decide what is a service:

- **R1.** A service needs configuration that an administrator sets, or a lifecycle that nothing else can own. Everything else is a plain class.
- **R2.** (a) A component that writes configuration at runtime owns the stored file of its service (one file per service class). So it must not share a service with configuration that another writer edits. (b) A save in the Service Editor restarts the service and every started service that depends on it. So a service with dependents and running work gets no configuration.

R2 (b) is the reason why `AgentExecutionStore` has no configuration: `A2AService` and `ChatService` depend on it, and a restart stops running subagents. The page archive settings are on `WebToolsService` for that reason.

The 16 services are listed with their content in the developer article `ai/index` (section "Services", new).

Merges that were examined and not done:

- `AgentPolicyService` with `AiToolAccessService`: `MCPServerService` depends on `AiToolAccessService`, so every budget edit would restart the MCP server.
- `AgentApplicationService` with `TopLogicAgentDefinitions`: two runtime writers with different methods (`FrameworkWiringPersistence`, `ApplicationContextSource`) would edit the same file.
- `ToolRegistryService`, `McpServerRegistry`, `WebToolsService`: different modules, no shared configuration, and the MCP tool list changes at runtime.
- `AgentPolicyService` into `AgentRuntimeService`: technically safe. The only reason against it is the split by audience (administration against operations) in `tl-ai-core.conf.config.xml:26-30`. See open point 10.

The design was attacked by an Opus subagent. Its main corrections are in the design above: the first form of R2 was wrong, the page archive configuration must not go to the store, the planned change of `HeadlessResearch` was wrong and was dropped, and `EncryptionService` must still start when `CookiePoolService` is gone.

## 4. Behavior changes

1. **Every source that a run read can be cited.** No configuration is needed.
2. **The kind of a cited object is its model type** (for example `my.module:MyType`), the kind of a page is `web`. The label of a kind is the label of the type. Before, an application named kinds by hand.
3. **An object that was read with text gets a verified quote**, like a web page. Before, only the kinds with `passage="true"` did. Example: a hit of the search index.
4. **The page archive keeps at most 1,000,000 characters per page.** This was the property `max-chars`, which no configuration set.
5. **Background subagents, research runs and the page archive need `AgentExecutionStore`.** They cannot be switched on or off one by one. `archive-pages="false"` on `WebToolsService` still switches the archive off.
6. **tl-ai-browser switches `EncryptionService` on** by a `ModuleSystem` entry. Before, it started as a dependency of `CookiePoolService`.
7. **The Service Editor shows 9 entries less.**

## 5. Migration of an existing application

The removed classes are in the tag `TL_8.0.0-rc1`. An application configuration, or a file that the Service Editor stored in `WEB-INF/autoconf/`, that names a removed class stops the start of the application. The ticket description has the same steps in its section "Migration".

| Remove or change | Replace with |
|---|---|
| `<module key="...InteractionTimeoutService$Module">` and its `<config>` | `approval-timeout-minutes`, `question-timeout-minutes` on `AgentRuntimeService` |
| `<module key="...ScreenshotService$Module">`, `...GeneratedHtmlPageService$Module`, `...ResearchRuns$Module`, `...SubagentWorkers$Module`, `...CookiePoolService$Module` and their `<config>` sections | Nothing. Delete them |
| `<config service-class="...citation.PageArchive">` with `enabled`, `retention-days` | `archive-pages`, `archive-retention-days` on `WebToolsService`. `max-chars` has no successor |
| `<config service-class="...citation.CitationKinds">` with `<kinds>` | Nothing. Delete the kinds |
| `<marker-syntaxes>` of `CitationKinds` | `<citation-marker-syntaxes>` of `AgentApplicationService` |
| `service-class="com.top_logic.ai.chat.backend.ConversationBackendService"` (`resolvers`, `internal-attachments`) | `service-class="com.top_logic.ai.chat.view.ChatService"`, same properties |
| `service-class="com.top_logic.ai.chat.view.ChatWindowService"` (`write-timeout-millis`) | `service-class="com.top_logic.ai.chat.view.ChatService"`, same property |
| Java: `ScreenshotService.getInstance().x(...)`, `GeneratedHtmlPageService`, `CookiePoolService` | Static methods of `Screenshots`, `GeneratedHtmlPages`, `CookiePools` |
| Java: `CitationKinds.WEB`, `CitationKinds.objectKind(...)` | `SourceKinds.WEB`, `SourceKinds.of(...)` |
| Java: `InteractionTimeoutService` | `AgentRuntimeService.approvalTimeout()`, `questionTimeout()` |
| Java: `ConversationBackendService.x(...)`, `ChatWindowService.x(...)` | `ChatService.x(...)` |

Stored data: no table and no type changes, so there is no data migration. Stored research sources keep their old kind value (`object`, or a kind of the application). They are shown with the label "Object". New runs store the type name.

## 6. Decided by the agent, check this

1. **No compatibility layer for the removed classes**, although they are in `TL_8.0.0-rc1`. The brief says the AI modules are not final. The cost: an application must apply section 5 before it starts. An alternative is a start check that names the old class and the new place, like `LLMService.refuseOldConfiguration`.
2. **The kind of an object is its type name**, and old stored kinds are not migrated (section 5).
3. **Objects with text get quote verification** (behavior change 3).
4. **`max-chars` of the page archive is a constant.**
5. **`AgentExecutionStore` owns research runs, page archive and subagent shutdown** and stays without configuration.
6. **`EncryptionService` is switched on by a module entry in `tl-ai-browser.conf.config.xml`**, not by a service dependency of `BrowserToolsService`. A dependency would be more direct, but then the browser tools need the model and the encryption service also where cookie pools are off (for example in tests of the session pool).
7. **`ChatService` is in the package `com.top_logic.ai.chat.view`**, because it uses package-private parts of the chat view.
8. **`ChatService` keeps `write-timeout-millis`.** No configuration sets it. It can become a constant.
9. **`CitationMarkerSyntax` stays an interface**, although the engine has one implementation (`LinkMarkers`) and one in a test.
10. **`AgentPolicyService` stays a service of its own.** A merge into `AgentRuntimeService` is possible if the split by audience is not wanted.
11. **The labels of the services are not changed.** The branch `worktree-ai-setup-admin` renames them.
12. **`HeadlessResearch` still names the agent `TL_SingleAgent`.** It is "the agent that has the research skill", not the chat entry point.

## 7. Open points

- Ticket for the bug in `ScriptToolConfigPersistence` (finding 8). Not created.
- Configuration that no shipped file sets and that can become a constant: `catalog-url` of `LLMProviderService` (`LLMProviderService.java:217-230`), the service level `max-turns` of `AgentRuntimeService` (`AgentRuntimeService.java:367`), the three failover TTLs (`FailoverConfig.java:56-62`).
- The words `request-words`, `affirmative-words`, `negative-words` of the user memory (`UserMemoryConfig.java:55-61`) are English text in configuration. They belong to the language resources.
- Two settings for the same limit: `fetch-max-bytes` / `fetch-max-chars` of `WebToolsService` (`WebToolsService.java:78`, `:85`) and `max-page-bytes` / `max-page-chars` of `BrowserToolsService` (`BrowserToolsService.java:365`, `:374`). Also two domain lists with different pattern syntax.
- `AgentAccess` (`com.top_logic.layout.view.agent`) is a service of the AI surface outside of the AI modules. Not examined.
- The other 30 magic string findings.
- Ticket #30772 has the status `new`.

## 8. What the page "AI setup" must adapt

The branch `worktree-ai-setup-admin` (uncommitted changes in its worktree) was only read.

- `tl-ai-browser/.../setup/BrowserSetupChecks.java:13` and `:50` read `CookiePoolService.Module.INSTANCE.isActive()`. Use `CookiePools.isAvailable()`. It says whether `EncryptionService` runs.
- `tl-ai-browser/.../setup/I18NConstants.java:164-166` tells the administrator to start the service "CookiePoolService". That service is gone. The text must name the encryption service and its key.
- `tl-ai-core/.../tl-docs/ai/setup.md:18` (step 5) names `CookiePoolService`, and `:41`, `:42`, `:44`, `:45` list `InteractionTimeoutService`, `PageArchive`, `CitationKinds`, `SubagentWorkers`, `ResearchRuns`, `ScreenshotService`, `GeneratedHtmlPageService`. Remove these rows. The timeouts belong to the row of `AgentRuntimeService`, the page archive to `WebToolsService`, the rest to `AgentExecutionStore`.
- The branch edits 8 classes that no longer exist as services (labels and JavaDoc): `InteractionTimeoutService`, `SubagentWorkers`, `CitationKinds`, `PageArchive`, `GeneratedHtmlPageService`, `ResearchRuns`, `ScreenshotService`, `CookiePoolService`. Drop these edits and their entries in `messages_de.properties`.
- The branch also edits `AgentRuntimeService.java`, `WebToolsService.java`, `AgentExecutionStore.java`, `BrowserToolsService.java`, `tl-ai-core.conf.config.xml` and `tl-ai-browser.conf.config.xml`. These will conflict. In `tl-ai-core.conf.config.xml` the comment about the deadlines must move to the section of `AgentRuntimeService`.
- New things that the page can show: `approval-timeout-minutes`, `question-timeout-minutes`, `archive-pages`, `archive-retention-days`, `citation-marker-syntaxes`, and `ChatService` in place of the two chat services.
- A `SetupCheckContributor` that lists services by class must use the list of section 1.

## 9. Conflicts with other open branches

- Ticket #30712 (search index) rewrites `tl-ai-index/.../query/IndexSearch.java`. This branch changes one line there (`:509`, `CitationKinds.objectKind` becomes `SourceKinds.of`).
- `CWS/CWS_30738_headless_interactions` and `CWS/CWS_30749_chat_buttons` touch the timeout readers and the chat controls.
- The worktree of the agent documents and ticket #30743 touch `tl-ai-core.conf.config.xml`.

## 10. Verification

Build: `mvn -B -o clean install` of the 14 AI modules, with the test sources. Result: success.

The clean build is needed. A build without `clean` keeps the class files of deleted classes in `target/classes`, in the jar and in the type index. The first browser check found seven removed services in the service list for that reason. After the clean build no class file of a removed service is left.

`TestAll` of every AI module, after the clean build. The numbers are the same as on master `b08e6b42e2` before the change.

| Module | Tests | Failures and errors | Skipped |
|---|---|---|---|
| tl-ai-tool-api | 70 | 0 (4 errors of `AnnotatedToolsTest` on master and in the runs before the clean build, they did not come back) | 0 |
| tl-ai-core | 2588 | 1 failure (known, `testCatchingUpWithAConflictingCommitFailsTheCall with H2_KB`, same on master) | 15 |
| tl-chat | 634 | 1 failure (known, `testProviderErrorInTheLanguageOfTheRun`, same on master) | 0 |
| tl-ai-vector-index | 20 | 0 | 0 |
| tl-ai-views | 40 | 0 | 0 |
| tl-ai-mcp-server | 123 | 0 | 0 |
| tl-ai-a2a | 72 | 0 | 0 |
| tl-ai-index | 95 | 0 | 0 |
| tl-ai-index-onnx | 17 | 0 | 2 |
| tl-ai-classic | 49 | 0 | 0 |
| tl-chat-classic | 21 | 0 | 0 |
| tl-ai-browser | 201 | 0 | 66 |
| tl-ai-eval | 100 | 0 | 2 |
| tl-ai-demo | 637 | 0 | 5 |

The two known failures were not examined. They look dependent on the locale or on the test order of this machine.

Browser check of the running `tl-ai-demo` by a Sonnet subagent (built-in browser, login `root`). The language model was a local scripted model (`tl-ai-demo/tmp/demo-stub/stub_llm.py`), not a real one.

- Login and chat: the message `ping hallo` got the answer "pong hallo. Diese Antwort kommt vom Stub-Modell."
- One agent run with a tool: the message ``use query {"expression":"all(`demo.events:Event`)"}`` showed the tool card of `query` and the answer with three numbered citations. The source panel listed the three events with the kind "Veranstaltung". That is the label of the model type, and no kind is configured.
- Services (Administration > System > Services): 14 rows in the category "KI" plus the two index services. None of the ten removed names is listed. `ChatService` shows its three properties, `AgentRuntimeService` the two waiting times (30 and 30), `WebToolsService` the archive switch (on) and 90 days, `AgentApplicationService` the section of the citation marker syntaxes.
- Agent editor (classic UI, Administration > Development > Agent Editor): the list is empty on a new database, the dialog to create an agent opens without an error. Nothing was created.
- The application log had no line with ` ERROR ` after the checks.

Not verified:

- No run with a real language model. The sandbox of this session has no model key and no direct network for the JVM.
- No CI build (nothing was pushed).
- No start of an application that still has the old configuration. The migration table of section 5 was written from the code, not tested against an old installation.
- The browser tools with a real Chromium (66 tests of tl-ai-browser are skipped without a browser, as on master).
- The chat of the classic UI (`tl-chat-classic`) was built and tested by `TestAll` only, not in the browser.
- An approval card, a question of the agent, a subagent, a research run and the page archive were not exercised in the browser. Their tests in `TestAll` pass.
