# Consolidation of the AI services (ticket #30772)

Branch: `CWS/CWS_30772_ai_services_consolidation`, based on master `b08e6b42e2`. Not pushed, no PR.

Other files of this report:

- [inventory.md](inventory.md): one row per service, state of master before the change, with the verdict.
- [magic-strings.md](magic-strings.md): 31 findings with file and line.

Line numbers in this report refer to master `b08e6b42e2` (the state before the change), unless a text says "now".

## 1. Result in short

The engine had 25 AI services. It has 13 now. Ticket #30712 (other branch) replaces the two index services, they are out of scope here.

| Before | After | Commit |
|---|---|---|
| `InteractionTimeoutService` | Two properties of `AgentService`: `approval-timeout-minutes`, `question-timeout-minutes` | `f6dc54ed58` |
| `ScreenshotService` | Plain class `Screenshots` | `a250a999ce` |
| `GeneratedHtmlPageService` | Plain class `GeneratedHtmlPages` | `a250a999ce` |
| `CitationKinds` | Removed. Plain class `SourceKinds`. The marker syntaxes are the property `citation-marker-syntaxes` of `AgentService` | `e5053fe9e0` |
| `ResearchRuns` | Part of `AgentExecutionStore` | `0410651c77` |
| `SubagentWorkers` | Plain class, started and stopped by `AgentExecutionStore` | `b59ac247d2` |
| `PageArchive` | Part of `AgentExecutionStore`. Settings `archive-pages`, `archive-retention-days` on `WebToolsService` | `1d8ddc4677` |
| `CookiePoolService` | Plain class `CookiePools` | `5d84eae136` |
| `ConversationBackendService`, `ChatWindowService` | One service `ChatService` | `969fd7d29a` |
| `AgentRuntimeService`, `AgentApplicationService`, `AgentPolicyService`, `TopLogicAgentDefinitions` | One service `AgentService` (label "Agents"). All property names are the same as before | `9b3279313f` |

Kept without change of their role: `LLMProviderService`, `AiToolAccessService`, `ToolRegistryService`, `McpServerRegistry`, `WebToolsService`, `AgentExecutionStore`, `BrowserToolsService`, `MCPServerService`, `A2AService`. Out of scope: `AiIndexService`, `VectorIndex`.

Two more commits:

- `2b8f63342d` removes shipped configuration that only repeated Java defaults (`BrowserToolsService`, `MCPServerService`).
- `a29cd232c3` makes the tool that wires tools, skills and delegations of a configured agent (`FrameworkWiringPersistence`) store its change through the store of the Service Editor. The properties `removed-tools`, `removed-skills` and `removed-delegations` are gone.

The 13 services: `LLMProviderService`, `AgentService`, `AiToolAccessService`, `ToolRegistryService`, `McpServerRegistry`, `WebToolsService`, `AgentExecutionStore`, `ChatService`, `BrowserToolsService`, `MCPServerService`, `A2AService`, and the two index services.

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
- **R2.** (a) A component that writes configuration at runtime uses the store of the Service Editor (`TLServiceUtils.storeServiceConfiguration`). That store writes only the difference to the shipped configuration, so two writers can share one service. The first form of this rule said "one writer per service". It was the reason to keep four agent services, and it no longer holds, see section 3.1. (b) A save in the Service Editor restarts the service and every started service that depends on it. So a service with dependents and running work gets no configuration.

R2 (b) is the reason why `AgentExecutionStore` has no configuration: `A2AService` and `ChatService` depend on it, and a restart stops running subagents. The page archive settings are on `WebToolsService` for that reason.

The 13 services are listed with their content in the developer article `ai/index` (section "Services", new).

Merges that were examined and not done:

- `AgentService` with `AiToolAccessService`: `MCPServerService` depends on both, the tool access policy has its own editor, and it needs the persistency layer and the security services at its start.
- `ToolRegistryService`, `McpServerRegistry`, `WebToolsService`: different modules, no shared configuration, and the MCP tool list changes at runtime.

### 3.1 One agent service (second step, after the review by the owner)

The first result had 16 services, four of them for the agents. The owner asked for less. The four are one service `AgentService` now.

- **Why it is possible.** The four services had the same dependency (`LLMProviderService`), no state besides their configuration, and one reader (`AgentFactory`) that needs all four to start a run. The only reason to keep them apart was rule R2 (a) in its first form. `FrameworkWiringPersistence` wrote the stored file of `TopLogicAgentDefinitions` with its own code, so a second writer on the same file was a risk. It uses the store of the Service Editor now.
- **How it was done.** A rename and a move. The class `AgentService` holds the configuration and the methods of the four classes. No property changed its name, so a configuration only has to change the class name. The file is about 1700 lines long.
- **`ApplicationContextSource` is not changed.** It edits `WEB-INF/autoconf` of the application's source folder on purpose (the skill `tl-init` writes the application context there, and it is deployed with the application). It is not a writer of the stored file. In my proposal to the owner I said that it moves to the store too. That was wrong.

The design was attacked by an Opus subagent. Its main corrections are in the design above: the first form of R2 was wrong, the page archive configuration must not go to the store, the planned change of `HeadlessResearch` was wrong and was dropped, and `EncryptionService` must still start when `CookiePoolService` is gone.

## 4. Behavior changes

1. **Every source that a run read can be cited.** No configuration is needed.
2. **The kind of a cited object is its model type** (for example `my.module:MyType`), the kind of a page is `web`. The label of a kind is the label of the type. Before, an application named kinds by hand.
3. **An object that was read with text gets a verified quote**, like a web page. Before, only the kinds with `passage="true"` did. Example: a hit of the search index.
4. **The page archive keeps at most 1,000,000 characters per page.** This was the property `max-chars`, which no configuration set.
5. **Background subagents, research runs and the page archive need `AgentExecutionStore`.** They cannot be switched on or off one by one. `archive-pages="false"` on `WebToolsService` still switches the archive off.
6. **tl-ai-browser switches `EncryptionService` on** by a `ModuleSystem` entry. Before, it started as a dependency of `CookiePoolService`.
7. **The Service Editor shows 12 entries less.** The four agent entries are the one entry "Agents" (German "Agenten").
8. **A model reference that cannot be resolved stops all of `AgentService`.** Before, it stopped `AgentRuntimeService` only, and the configured agents, the budgets and the application knowledge still started. No run could start in both cases, so the effect is on what the administration pages show: without the service they show no configured agent.
9. **A restart of `AgentService` restarts `MCPServerService`**, if it runs. Before, only a restart of `TopLogicAgentDefinitions` did that. So a changed budget or a changed prompt contributor now also restarts the MCP endpoint.
10. **A wiring change of a configured agent (tool `FrameworkWiringTool`) no longer hides a later release.** The stored file holds only the difference. Before, the tool wrote a file of its own form, and a later save in the Service Editor replaced it.
11. **`AgentService.getInstance()` is `null` while the service does not run**, also for the configured agents. Before, `TopLogicAgentDefinitions.getInstance()` asked the module and failed with an exception.

## 5. Migration of an existing application

The removed classes are in the tag `TL_8.0.0-rc1`. An application configuration, or a file that the Service Editor stored in `WEB-INF/autoconf/`, that names a removed class stops the start of the application. The ticket description has the same steps in its section "Migration".

| Remove or change | Replace with |
|---|---|
| `com.top_logic.ai.core.agent.AgentRuntimeService`, `...AgentApplicationService`, `...AgentPolicyService`, `...TopLogicAgentDefinitions` in `service-class`, `class` and `<module key>` | `com.top_logic.ai.core.agent.AgentService`. Put the four `<config>` sections into one. The property names are the same |
| Stored files `WEB-INF/autoconf/com.top_logic.ai.core.agent.{AgentRuntimeService, AgentApplicationService, AgentPolicyService, TopLogicAgentDefinitions}.config.xml` | One file `com.top_logic.ai.core.agent.AgentService.config.xml` with one `<config>` section |
| `<removed-tools>`, `<removed-skills>`, `<removed-delegations>` of an agent or a skill | Delete the entry from `<tools>`, `<skills>` or `<delegations>`. In a file that only adds to the shipped configuration: `<tool name="..." config:operation="remove"/>` |
| `<module key="...InteractionTimeoutService$Module">` and its `<config>` | `approval-timeout-minutes`, `question-timeout-minutes` on `AgentService` |
| `<module key="...ScreenshotService$Module">`, `...GeneratedHtmlPageService$Module`, `...ResearchRuns$Module`, `...SubagentWorkers$Module`, `...CookiePoolService$Module` and their `<config>` sections | Nothing. Delete them |
| `<config service-class="...citation.PageArchive">` with `enabled`, `retention-days` | `archive-pages`, `archive-retention-days` on `WebToolsService`. `max-chars` has no successor |
| `<config service-class="...citation.CitationKinds">` with `<kinds>` | Nothing. Delete the kinds |
| `<marker-syntaxes>` of `CitationKinds` | `<citation-marker-syntaxes>` of `AgentService` |
| `service-class="com.top_logic.ai.chat.backend.ConversationBackendService"` (`resolvers`, `internal-attachments`) | `service-class="com.top_logic.ai.chat.view.ChatService"`, same properties |
| `service-class="com.top_logic.ai.chat.view.ChatWindowService"` (`write-timeout-millis`) | `service-class="com.top_logic.ai.chat.view.ChatService"`, same property |
| Java: `ScreenshotService.getInstance().x(...)`, `GeneratedHtmlPageService`, `CookiePoolService` | Static methods of `Screenshots`, `GeneratedHtmlPages`, `CookiePools` |
| Java: `CitationKinds.WEB`, `CitationKinds.objectKind(...)` | `SourceKinds.WEB`, `SourceKinds.of(...)` |
| Java: `InteractionTimeoutService` | `AgentService.approvalTimeout()`, `questionTimeout()` |
| Java: `AgentRuntimeService`, `AgentApplicationService`, `AgentPolicyService`, `TopLogicAgentDefinitions` (also the nested types `AgentConfig`, `SkillConfig`, `AgentOverride`) | `AgentService`, same methods and nested types |
| Java: `FrameworkWiringPersistence.loadOverlay()`, `newOverlay()`, `persistTo(...)` | `FrameworkWiringPersistence.load()`, `persist(config)` |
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
10. **The four agent services are one class, not one service with four parts.** `AgentService.java` has about 1700 lines. A split into helper classes for the parts (definitions, application knowledge, limits) is possible later and does not change the configuration.
11. **The labels of the services are not changed.** The branch `worktree-ai-setup-admin` renames them.
12. **`HeadlessResearch` still names the agent `TL_SingleAgent`.** It is "the agent that has the research skill", not the chat entry point.
13. **The name `AgentService` and the label "Agents" / "Agenten".**
14. **The properties `removed-tools`, `removed-skills`, `removed-delegations` are removed.** They existed only because the old writer could not store a removal. The owner agreed to the merge, not to this removal. A stored file that has such an entry stops the start (section 5).
15. **A second `AgentService` that a test starts by hand gives the running one back when it stops** (field `_replaced`). Before, three services had three static instances, and the tests that start one part by hand did not disturb the other parts.
16. **`FrameworkWiringPersistence` restarts the service after each wiring change**, as before. That restart now also restarts `MCPServerService` (behavior change 9).

## 7. Open points

- Ticket for the bug in `ScriptToolConfigPersistence` (finding 8). Not created.
- Configuration that no shipped file sets and that can become a constant: `catalog-url` of `LLMProviderService` (`LLMProviderService.java:217-230`), the service level `max-turns` of `AgentService` (`AgentRuntimeService.java:367` on master), the three failover TTLs (`FailoverConfig.java:56-62`).
- The words `request-words`, `affirmative-words`, `negative-words` of the user memory (`UserMemoryConfig.java:55-61`) are English text in configuration. They belong to the language resources.
- Two settings for the same limit: `fetch-max-bytes` / `fetch-max-chars` of `WebToolsService` (`WebToolsService.java:78`, `:85`) and `max-page-bytes` / `max-page-chars` of `BrowserToolsService` (`BrowserToolsService.java:365`, `:374`). Also two domain lists with different pattern syntax.
- `AgentAccess` (`com.top_logic.layout.view.agent`) is a service of the AI surface outside of the AI modules. Not examined.
- The other 30 magic string findings.
- The form of `AgentService` in the Service Editor does not show the property `user-memory` (label "Benutzerspeicher"). No shipped configuration sets it, and `budget`, which has the same declaration but is set, is shown. The declaration of the property is the same as in `AgentPolicyService` on master, so the merge did not cause it. It was not examined whether the form can create the value.
- `AgentService.java` has about 1700 lines (decision 10).
- Ticket #30772 has the status `new`.

## 8. What the page "AI setup" must adapt

The branch `worktree-ai-setup-admin` (uncommitted changes in its worktree) was only read.

- `tl-ai-browser/.../setup/BrowserSetupChecks.java:13` and `:50` read `CookiePoolService.Module.INSTANCE.isActive()`. Use `CookiePools.isAvailable()`. It says whether `EncryptionService` runs.
- `tl-ai-browser/.../setup/I18NConstants.java:164-166` tells the administrator to start the service "CookiePoolService". That service is gone. The text must name the encryption service and its key.
- `tl-ai-core/.../tl-docs/ai/setup.md:18` (step 5) names `CookiePoolService`, and `:41`, `:42`, `:44`, `:45` list `InteractionTimeoutService`, `PageArchive`, `CitationKinds`, `SubagentWorkers`, `ResearchRuns`, `ScreenshotService`, `GeneratedHtmlPageService`. Remove these rows. The timeouts belong to the row of `AgentService`, the page archive to `WebToolsService`, the rest to `AgentExecutionStore`.
- The branch edits 8 classes that no longer exist as services (labels and JavaDoc): `InteractionTimeoutService`, `SubagentWorkers`, `CitationKinds`, `PageArchive`, `GeneratedHtmlPageService`, `ResearchRuns`, `ScreenshotService`, `CookiePoolService`. Drop these edits and their entries in `messages_de.properties`.
- The rows of `AgentRuntimeService`, `AgentApplicationService`, `AgentPolicyService` and `TopLogicAgentDefinitions` become one row `AgentService`. Checks that ask one of the four modules whether it is active ask `AgentService.Module` or `AgentService.isRunning()`.
- The branch also edits `AgentRuntimeService.java` (now part of `AgentService.java`), `WebToolsService.java`, `AgentExecutionStore.java`, `BrowserToolsService.java`, `tl-ai-core.conf.config.xml` and `tl-ai-browser.conf.config.xml`. These will conflict. In `tl-ai-core.conf.config.xml` the four agent sections are one section of `AgentService`, the comment about the deadlines belongs there.
- New things that the page can show: `approval-timeout-minutes`, `question-timeout-minutes`, `archive-pages`, `archive-retention-days`, `citation-marker-syntaxes`, and `ChatService` in place of the two chat services.
- A `SetupCheckContributor` that lists services by class must use the list of section 1.

## 9. Conflicts with other open branches

- Ticket #30712 (search index) rewrites `tl-ai-index/.../query/IndexSearch.java`. This branch changes one line there (`:509`, `CitationKinds.objectKind` becomes `SourceKinds.of`).
- `CWS/CWS_30738_headless_interactions` and `CWS/CWS_30749_chat_buttons` touch the timeout readers and the chat controls.
- The worktree of the agent documents and ticket #30743 touch `tl-ai-core.conf.config.xml`.
- Every open branch that names one of the four agent services in Java conflicts with the rename (about 180 files of the AI modules name them).

## 10. Verification

All results below are from the final state of the branch (after the merge of the four agent services).

Build: `mvn -B -o clean install` of the 13 changed AI modules (tl-ai-tool-api has no change of code). Result: success.

The clean build is needed. A build without `clean` keeps the class files of deleted classes in `target/classes`, in the jar and in the type index. The first browser check of the first step found seven removed services in the service list for that reason.

`TestAll` of every AI module. The numbers are the same as on master `b08e6b42e2` before the change, except tl-ai-demo.

| Module | Tests | Failures and errors | Skipped |
|---|---|---|---|
| tl-ai-tool-api | 70 | 0 (4 errors of `AnnotatedToolsTest` in a run without `clean`, as on master. They do not come with `clean test`) | 0 |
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
| tl-ai-demo | 633 (637 before: five tests of the old wiring file format are removed, one test of the store is new) | 0 | 5 |

The two known failures were not examined. They look dependent on the locale or on the test order of this machine.

The first test run after the merge found two faults, both are fixed:

- Four tests of `TestRunSubjectCheck` and one more test failed, because a test that starts a second `AgentService` by hand set the static instance to `null` when it stopped. The service now gives the instance back (decision 15).
- `SecDemoGermanTerminologyTest` found the word "Werkzeug" in the new German tooltip of the service. The German user interface says "Tool".

The commit of the merge (`9b3279313f`) is an intermediate state: it was built, its test sources compile and `TestFrameworkWiringTool` passes, but the full `TestAll` ran only on the state after `a29cd232c3`.

Browser check of the running `tl-ai-demo` by a Sonnet subagent (built-in browser, login `root`). The language model was a local scripted model (`tl-ai-demo/tmp/demo-stub/stub_llm.py`), not a real one.

- Login and chat: the message `ping hallo` got the answer "pong hallo. Diese Antwort kommt vom Stub-Modell."
- One agent run with a tool: the message ``use query {"expression":"all(`demo.events:Event`)"}`` showed the tool card of `query` and the answer with three numbered citations. The source panel listed the three events with the kind "Veranstaltung".
- Services (Administration > System > Dienste): 11 rows in the category "KI" (A2A-Dienst, Agenten, Browser-Tools-Dienst, Chat-Dienst, LLM-Anbieter, MCP-Serverdienst, Mcp-Server-Register, Speicher für die Ausführung von Agenten, Tool-Registrierungsdienst, Webtools-Dienst, Zugangsdienst für KI-Tools) plus the two index services. None of the four old agent rows is listed. "Agenten" has the state "Läuft". The list was read with the filter "top_logic.ai", because the page shows only the visible rows.
- Form of "Agenten": the page "Dienst Agenten" shows the properties of all four former services in one form: default model (`scripted`), agent overrides, turn limit (60), chat entry point (`TL_SingleAgent`), capacity, the two waiting times (30 and 30), security context, run observers, budget, user preferences with the length limit (1,000), prompt contributors, subject types, environment, object ids, citation marker syntaxes, 7 agents and 17 skills. The property `user-memory` ("Benutzerspeicher") is not in the form, see section 7.
- Save of one property: the waiting time for an approval was changed from 30 to 31 and saved. The stored file then held only `approval-timeout-minutes="31"` and `default-model="scripted"` (the value that the demo set before), with `config:operation="update"`. Then the value was set back to 30 and saved. The file held only `default-model="scripted"` again, and the page said that the stored configuration is the running one. The service was not restarted.
- Agent editor (classic UI): Administration > Development > Agent Editor opens without an error. The list is empty on a new database (it lists the agents stored in the knowledge base, not the configured ones). The dialog to create an agent opens. Nothing was created.
- The application log had no line with ` ERROR ` after the checks.

Not verified:

- No run with a real language model. The sandbox of this session has no model key and no direct network for the JVM.
- No CI build (nothing was pushed).
- No start of an application that still has the old configuration. The migration table of section 5 was written from the code, not tested against an old installation.
- `FrameworkWiringTool` was not called by an agent in the running application. Its store path is tested by `TestFrameworkWiringTool` (three changes stored one after the other, read back through the engine store), the restart after the change is not.
- A start with a model reference that cannot be resolved (behavior change 8) was not tried in the running application. `TestAgentServiceRuntime` covers the refusal.
- The browser tools with a real Chromium (66 tests of tl-ai-browser are skipped without a browser, as on master).
- The chat of the classic UI (`tl-chat-classic`) was built and tested by `TestAll` only, not in the browser.
- An approval card, a question of the agent, a subagent, a research run and the page archive were not exercised in the browser. Their tests in `TestAll` pass.
