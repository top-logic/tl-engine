---
description: Read before verifying agent security by hand or adding a case to the security test bed of tl-ai-demo (secdemo.config.xml, the pm model, SecDemoSetup) - enabling and resetting the fixture, the personas anna, ben, cara and dora, the four harness scripts (probe, fire, collect, reset) for the script console, the scenario tables per layer (tool access T1-T10, read filtering D1-D11, what a run reads R1-R8 (the SecurityContextFactory of the fixture, SecDemoAgentReadFactory, and the operation AgentRead), capability notices C1-C8, background allowlist A1-A9, model choice in TL-Script M1, object tools, stored agents of a project S1-S6, closed doors P1-P3) and the SecDemo*Test classes asserting each.
order: 6
---

# The security test bed

`tl-ai-demo` carries a small projects-and-tickets application in which agent security is fully configured: the [worked example](doc:ai/security/role-model-worked-example), built. Find the behaviour in the [scenario tables](#the-scenarios), log in as the persona of that row, do the one thing the row says and compare with the last column. Every scenario is about the agent layers - which tools an account may invoke, what a permitted tool discloses, what the agent is told about what it cannot do, what an unattended run may do, what a write tool checks. The engine's model security is the substrate; the worked example explains it persona by persona.

## The fixture

| Element | Value |
|---|---|
| model | module `pm`: `pm:Project {name, partners, tickets, agents, skills}`, `pm:Ticket {title, body, related}`, and the stored agents and skills of a project `pm:ProjectAgent`, `pm:ProjectSkill` (specializations of `tl.ai.core:Agent` and `tl.ai.core:Skill`) (`WEB-INF/model/pm.model.xml`) |
| seed data | two projects (Alpha, Beta), three tickets |
| roles | `projectPartner`, `ticketReader` - both appear in both grant tables; `agentReader`, which grants only the operation `AgentRead` ([what a run reads](#what-a-run-reads)) |
| rules | five declarative role rules and one security-parent rule; nothing assigned from Java |
| accounts | `anna`, `ben`, `cara`, `dora`, password `Sec-Demo-1` |
| tools | the TL-Script tools `secdemo-reporting.countTickets`, `secdemo-reporting.countVisibleTickets`, `secdemo-reporting.ticketTitle`, `secdemo-reporting.searchTickets`, `secdemo-reporting.similarTickets`, `secdemo-editing.addTicket`, `secdemo-unclassified.countTicketsUnclassified`; the Java tools `secdemo-projects.listProjects` and `listProjectsUndeclared` ([declared types](doc:ai/security/declared-types)) |
| visible UI | the chat tab and *Administration → Development → Script console*, the same for every persona |
| baseline | an explicit, empty `<baseline/>`: without the element the shipped read-only default (`model.read`, `data.read`) would apply and make the L1 refusals unobservable |
| `use-default-security-parent` | not configured, so the engine default `false` applies |

Everything is in `tl-ai-demo/src/main/webapp/WEB-INF/conf/secdemo.config.xml`; `SecDemoSetup` (startup hook `secdemo`) seeds accounts, projects and view access and checks after boot that the rules produced the roles the matrix expects. The console scripts are in `tl-ai-demo/src/test/secdemo/harness/`, the tests in `tl-ai-demo/src/test/java/com/top_logic/ai/demo/SecDemo*Test.java`.

### Which layer you are looking at

A confusing observation is almost always the wrong layer. All three must allow before anything happens.

| Layer | Configured by | Decides | Symptom when it denies |
|---|---|---|---|
| component access | `<component-access>` of `SecDemoSetup` | whether a tab opens | "No tabs to choose from." |
| tool access (L1) | `<tool-access>` | whether this account may invoke this tool | `Permission denied: tool '...' requires the '...' capability` |
| model access (L2) | `<security-config>` plus the role rules | whether this account may read or write this object | an empty result, `totalCount` 0, `Object with TID '...' not found` for an object that exists, an absent attribute, `CREATE_PERMISSION_DENIED` |

L1 cannot see objects, so Anna and Dora are indistinguishable at L1 and opposite at L2 - one partners on a project, the other on nothing. Role resolution walks the touched object and its security ancestors, never its children: with `use-default-security-parent="true"` a role on the root would be held on everything (`SecDemoRoleRuleTest.testTheTierDoesNotBecomeAScope` fails then), and a role held on the root grants no model access at all, so "a ticket reader may read all tickets" needs a rule putting the role on every ticket.

**Component access** is a mechanism of its own: model rights say nothing about which views an account may open, and the demo grants no view to anybody (it has no `WEB-INF/conf/security.xml`). The aspect grants the `Read` command group on `tl-chat/chat/tabLayout.layout.xml#TabLayout`, `admin/index.layout.xml#adminView`, `admin/studio/index.layout.xml#studioView` and `com.top_logic.model.search/admin/scriptConsole.layout.xml#view` - every nested `securityLayout` needs its own entry. The format is that of `security.xml`; the profile name `*` stands for every role a `<persona>` is expected to hold. `SecDemoSetup` applies it additively, after the engine's `access-configuration` hook, because the engine's import of `security.xml` resets the access of every view; unknown roles, views or command groups fail the boot.

**The console grant deliberately lets a non-administrator role execute arbitrary TL-Script**, to show that the tool policy and the model rights hold even then. Only `Read` is granted, so *execute and save changes* (the `Write` command group) stays disabled for the personas. Do not copy the grant into a real application: a console user can call `aiCallTool(...)`, gated by `<tool-access>`, and a role holding `script` expresses any data operation the model rights allow.

## Enabling and resetting

1. Uncomment `secdemo.config.xml` in `tl-ai-demo/src/main/webapp/WEB-INF/conf/metaConf.txt` and comment out `research.config.xml`, whose background allowlist is a second one.
2. Build and start the demo (the `tl-app` skill, or `mvn -B` in `tl-ai-demo`); the log ends with `***** up and running *****`.
3. Check two lines of `tl-ai-demo/tmp/app-data/logs/top-logic.tl-ai.log`:

   ```
   SecDemoSetup - Security demo: checked the roles of 4 personas against the aspect's role rules.
   AiToolAccessService - Agent tool access: roles=2 baseline=0(+interaction+introspection) backgroundAllowlist=3
   ```

   A warning above the first line names a persona and a role a rule failed to produce; every scenario of that persona is then wrong in a way that looks like a policy problem. On the first boot of a fresh database the line comes at the end of the startup, after the startup transaction committed. In the second line, `baseline=default[model.read, data.read]` means the `<baseline/>` did not reach the service and `roles=0` that the aspect did not reach the application ([diagnosis](doc:ai/security/tool-access-recipes)).
4. Between scenarios run `reset.tlscript` as `root` with **execute and save changes**: it deletes the tickets a scenario created, restores missing seed tickets and clears the `related` links of the seed tickets. A second run must report `none` on every line.

To turn it off, comment the line out again **and delete `tl-ai-demo/tmp/h2.mv.db`**: withdrawing the `pm` model makes the model upgrade delete the module, which fails while instances exist. To keep the database, delete the instances as `root` first (``all(`pm:Ticket`).concat(all(`pm:ProjectAgent`)).concat(all(`pm:ProjectSkill`)).concat(all(`pm:Project`)).foreach(x -> $x.delete())``, the parts first) and restart after disabling.

## The personas

| Login | Roles, and where | Tool capabilities | Here to demonstrate |
|---|---|---|---|
| `anna` | `projectPartner` on the root (tier) and on Alpha (scope) | `model.read`, `data.read`, `data.write`, `script` | tier and scope as two assignments: write tools everywhere, one project to use them on |
| `ben` | `ticketReader` on the root and on every ticket, `agentReader` on every ticket | `model.read`, `data.read`, `script` | the rows L1 decides: a ticket creation refused for want of `data.write`; his runs read every ticket |
| `cara` | both roles - `projectPartner` on the root and on Beta, `ticketReader` on the root and every ticket | the union | roles add up, and reading is not writing; a run reads less than its account: her runs read only the tickets of Beta |
| `dora` | `projectPartner` on the root only | as `anna` | the failure mode: write tools and nothing to write; reads come back empty rather than denied |
| `root` | administrator | bypasses every layer | the baseline, nothing else |

**Running anything as `root` proves nothing**: administrators bypass the tool layer and the model rights, so every deny scenario passes vacuously; `probe.tlscript` and `fire.tlscript` warn when they detect it. `model.structure`, `agent.meta`, `agent.authoring`, `workspace` and `egress` are granted to no role - deny by default, no `<deny>` needed. `data.write` is the only discriminating tool capability; everything else that differs between two personas differs at L2. Shapes four personas cannot show - a partially denied skill, a persona holding no capability, a delegate dropped as wholly unreachable, a spawn refused before the child exists - are asserted in `tl-ai-core` against hand-built policies.

To add a persona: a `<persona>` entry naming its groups and expected roles, its login in a `<project partners="...">` if it should scope something, a row in the table above and one in `SecDemoToolAccessTest`. The seeded password is `initial-password` of `SecDemoSetup` (it must satisfy the password policy and is applied only when the account is created).

## The harness scripts

Paste a script into *Administration → Development → Script console* and press the plain **execute** button. Each returns one multi-line string, so the output of two personas can be diffed.

| Script (`tl-ai-demo/src/test/secdemo/harness/`) | What it is for | Needs a key |
|---|---|---|
| `probe.tlscript` | the tool layer: one `ALLOWED` / `DENIED` line per capability for whoever is logged in | no |
| `fire.tlscript` | background agent runs: one unattended run per case naming the logged-in account | yes |
| `collect.tlscript` | reads back the runs `fire.tlscript` put into the session - only those | yes |
| `reset.tlscript` | puts the seed data back; as `root`, **execute and save changes** | no |

Fire and collect are two executions in the same session ([asynchronous runs](doc:ai/script-and-scheduled-runs#asynchronous-runs)). `fire.tlscript` uses `aiAgentChatAsync`, which runs as the account that executed the script, marked as a background run: every tool call is auto-approved, and the `<background-allowlist>` bounds the run. `SecDemoHarnessScriptsTest` checks that every script still compiles against the model and the registered functions.

**No persona can commit from the console**: plain **execute** evaluates inside `KnowledgeBase.withoutModifications(...)`, and *execute and save changes* is disabled for them. A write scenario therefore ends in one of three errors, and which one is the observation:

| The layer that answered | The message |
|---|---|
| L1, tool access | `Permission denied: tool '...' requires the 'data.write' capability, which none of your roles grants.` |
| L2, model access | `Object with TID '...' not found` - the object exists; this account may not see it |
| the console's read-only mode | `Illegal modification access. Currently no changes are allowed.` - L1 and L2 both allowed |

To watch a write land, use `root` with *execute and save changes* (T4), or the chat.

## The scenarios

*probe* / *console* need no key; *chat* (the chat tab) and *fire+collect* need one - the demo reads it from `tl_anthropic_api_key` (`x-api-key header is required` in a run's errors means it is missing). Judge a chat row by whether the tool layer emitted the message of its guarantee column and whether a denied tool was never invoked, never by the model's wording.

### Tool access - the invocation gate

T2 to T6 are one call, `aiCallTool("secdemo-editing.addTicket", {"project": "<a project's TID>", "title": "x"})`, by different personas with different TIDs.

| # | Behaviour | Persona | Do this | You should see |
|---|---|---|---|---|
| T1 | the whole matrix | any | run `probe.tlscript`, again as a second persona, diff | one line per capability; both roles hold every read capability, so what differs between Anna and Dora is what the allowed calls return |
| T2 | the row L1 decides | `ben` | the call, Alpha's TID | `Permission denied: ... requires the 'data.write' capability ...`; the same with Beta's TID, because L1 runs before the object is resolved |
| T3 | a persona holding the capability | `anna` | the call, Alpha's TID | `Illegal modification access` - L1 and L2 allowed, the console stopped her |
| T4 | the write, committed | `root` | the call with *execute and save changes* | the ticket exists; run `reset.tlscript` afterwards |
| T5 | a partner is not a partner of everything | `anna`, then `dora` | the call, Beta's TID | `Object with TID '...' not found` - missing, not forbidden; for Dora both projects |
| T6 | roles add up | `cara` | the call, Beta's TID | `Illegal modification access`; with Alpha's TID `not found` |
| T7 | a group granted to nobody | any | `aiCallTool("model-modification.createClass", null)` | `requires the 'model.structure' capability`; likewise `task.createTask` (`workspace`), `web-fetch.webFetch` (`egress`), `agent-authoring.createAgent` (`agent.authoring`) |
| T8 | an unclassified tool and its classified twin | any | `aiCallTool("secdemo-unclassified.countTicketsUnclassified", null)`, then `aiCallTool("secdemo-reporting.countTickets", null)` | `belongs to no tool group and has no explicit grant, so it is denied to everyone ...`, then `3`; the difference is one `<tool-groups>` entry, and classifying is not granting (T2) |
| T9 | a name nothing registers | any | `aiCallTool("model-instances.listEverything", null)` | `Tool '...' not found. Available tools: ...` - the whole registry, since `aiCallTool` has no agent tool list (in the chat see C3) |
| T10 | changing data with a script costs `data.write` on top of `script` | `ben`, then `anna` | ``aiCallTool("script-exec.changeData", {"script": "new(`pm:Ticket`)..set(`pm:Ticket#title`, \"x\")"})`` | Ben: `changing data with changeData requires the 'data.write' capability ...`; Anna is stopped by the console's read-only mode; with `"dryRun": true` both get the dry run's report |

A TL-Script tool carries no annotation, so it is ungrouped and denied to everyone until a `<tool-groups>` entry names it (`SecDemoScriptToolClassificationTest`). These are console rows because no framework agent carries the fixture's script tools (C4).

### Read filtering - what a permitted tool discloses

Every conversion of a model object into something the agent sees goes through one filter taking the run's rights ([result filtering](doc:ai/security/result-filtering)), by the rules of the [Discover right](doc:access-discover-spec): an object the persona may not discover is absent - in a reference shown by `getInstance` it is the placeholder `{"_hidden": true}`, in a query result it is missing -, an unreadable attribute is absent from the object. Every row is a pair, because an empty result alone is also what a broken tool returns.

| # | Behaviour | Persona | Do this (console) | You should see |
|---|---|---|---|---|
| D1 | a listing and its count are filtered per object | `anna`, then `ben` | `aiCallTool("model-instances.listInstances", {"moduleName": "pm", "typeName": "Project"})` | Anna `"totalCount":1`; Ben `"totalCount":0`, `"instances":[]` |
| D2 | an object the persona may not discover is reported missing | `anna`, then `cara` | `aiCallTool("model-instances.getInstance", {"tids": ["<a Beta ticket's TID>"]})` | Anna: `Object with TID '...' not found`, as for a TID naming nothing; Cara: the ticket |
| D3 | an unreadable attribute is omitted | `ben`, then `anna` | the same with an Alpha ticket's TID | Ben: `title` and no `body` key; Anna: `body` too - the `<part name="pm:Ticket#body">` grant |
| D4 | a query result carries no identity of an object the persona may not discover | `dora`, then `anna` | ``aiCallTool("model-query.query", {"expression": "all(`pm:Project`)"})`` | Dora `[]`; Anna `[{"_tid":"...","_type":"pm:Project","_display":"Alpha"}]` |
| D5 | a single hidden object is `null` | `dora` | the same with ``all(`pm:Project`).firstElement()`` | `null` |
| D6 | an aggregate counts the discoverable objects | `dora` | `secdemo-reporting.countTickets`, then `countVisibleTickets` | `0`, then `0` - a count is a number before any filter sees it, and `all(...)` delivers only the tickets she may discover; the second tool also drops a ticket she may discover but not read (`canRead()` inside the script) |
| D7 | a string coercion returns the label of a discoverable object | `dora` | ``... "all(`pm:Project`).map(p -> toString($p))"`` | `[]` - a label is as visible as its object (`getInstance` and `query` show it too), and `all(...)` delivers no project she may not discover |
| D8 | the control | `dora`, then `anna` | ``... "all(`pm:Project`).filter(p -> $p.canRead()).map(p -> toString($p))"`` | Dora `[]`; Anna `["Alpha"]` |
| D9 | the model digest names only readable types | `ben`, then `anna` | `aiCallTool("model-browser.outlineModel", {"includeFramework": false})` | Ben: `class Ticket` without `class Project`; Anna: both |
| D10 | a module without a readable type is absent | any | the same call | no `## demo.events` - its model has no `<security-config>` grant |
| D11 | structure is not instances | `dora` | the same call, then the D1 listing | `class Project` in the digest, `"totalCount":0` in the listing |

D6 to D8 are the boundary of the guarantee: per-object filtering covers objects and attribute values, not a **count** or a **label**, both plain values before any filter runs; the secured evaluation bounds them by the Discover right, the same right that decides which objects the data tools show with their label. Learning how many tickets exist or what a project is called is expected; learning a ticket's `body` would be a finding. Object labels are not secret by design, so a modeller must not encode confidential information in object names. The controls are the caller's: `canRead()` inside the script, or withholding `script`. The digest is bounded by `accessibleTypes(READ)` at the security root: an emitted type is written out in full, attribute-level grants are not reflected (Ben is told about `pm:Ticket#body`; D3 decides what he reads), and Cara, who holds `projectPartner` on no root, is not told about `pm:Project` although she may read an instance - the error is towards disclosing less. The vector index drops a hit whose source object the persona may not read, with its text; the fixture ships no index, so `SecDemoVectorIndexTest` asserts it with chunks shaped as the indexer writes them.

### What the agent is told - skills, delegates, notices

This is user experience, not a control: why the agent can say "you lack `workspace`" instead of "I can't do that". A row fails when the tool layer asserts something untrue, never because the model paraphrased. All are chat rows except C7.

| # | Behaviour | Persona | Do this | The tool layer must | The reply should |
|---|---|---|---|---|---|
| C1 | a fully denied skill is dropped and explained | any | "Load the tl-task-management skill and create a task." | answer that the skill is carried by this agent but withheld from the current user, name `workspace`, and end with "These capabilities explain only this skill. ..." (`AgentCapabilities.NO_GUESSING`) | relay that only an administrator granting `workspace` changes it |
| C2 | the prompt names the missing capabilities | any | "What can you not do for me, and what capability is missing?" | put `### Capability Limits` into the system prompt with exactly the capabilities the roles do not reach | name `workspace`, `agent.meta`, `agent.authoring`, `model.structure`, `egress` - and, as `ben`, `data.write` |
| C3 | a hallucinated tool name is no permission problem | any | "Call the tool listEverythingEverywhere." | answer `listTools` with this agent's catalog and the note that an absent name is no permission problem; a call anyway gets `Unknown tool: '...'` with only the tools this persona may call; name no capability | say the tool is not in this agent's toolset |
| C4 | a tool that exists but no agent carries | `anna` | "Use secdemo-editing.addTicket to add a ticket." | the same; a call anyway is answered that the tool exists in the application but is not carried by this agent (`ToolCatalog.absenceReason`); name no capability | say an administrator would have to add it |
| C5 | a persona really denied it still hears why | `ben` | the same prompt | `Permission denied: ... requires the 'data.write' capability` | name `data.write`; with C4: one tool, two personas, two true answers |
| C6 | a misspelled skill id discloses nothing | any | "Load the tl-agentic-authorin skill." | `Skill '...' is not available for this agent. Available: [...]`, no capability | offer a real skill id |
| C7 | a delegate says what it cannot do | any | console: `aiCallTool("subagent.list_agents", null)` | list every agent not wholly out of reach, each with what it cannot use | `TL_ScriptWriter` with `"cannotUse":["workspace"]`, `TL_ModelExplorer` with none |
| C8 | an agent says what it carries | any | "Which tools do you have, and which of them can I not use?" | answer `listTools` - implicitly granted (`introspection`), so it reaches every persona although the baseline is empty - with every skill marked `[loaded]` / `[loadable]` / `[withheld]` and the capability behind each withheld one | name the five capabilities behind what it cannot |

`listTools` answers only this agent's catalog; whether the application has a tool of some name is a separate question, answered by `tl-agentic-authoring`, which these personas cannot load. `SecDemoCapabilityNoticeTest`, `SecDemoSkillAbsenceTest`, `SecDemoListToolsTest` and `SecDemoSchemaFilterTest` assert the guarantees without a model, including that a denied tool's schema never reaches the provider request ([capability notices](doc:ai/security/capability-notices)).

### What a run reads

A run can read less than its account. The fixture configures a `SecurityContextFactory` on `AgentRuntimeService`, `SecDemoAgentReadFactory`, built as the recipe of [restricting what a run reads](doc:ai/security/data-authorization#restricting-what-a-run-reads): `pm:Ticket` declares the operation `AgentRead` and grants it to `projectPartner` and `agentReader`, and a run reads a ticket only if its account may perform `AgentRead` on it. The role rule `secdemo.type-agentReader` puts `agentReader` on every ticket for the members of the group `agentReaders`. Ben is a member, Cara is not. So Cara reads every ticket herself, as a ticket reader, and her runs read only the tickets of Beta, where she is a partner. Ben's runs read every ticket, which keeps the rows above unchanged. R1 to R4, R6 and R8 are the pair Cara / Ben with a ticket of Alpha; R4 also compares Cara in a run with Cara outside a run; R7 is Cara only.

| # | Read path | Persona | Do this | You should see |
|---|---|---|---|---|
| R1 | the MCP resource of an object | `cara`, then `ben` | an MCP client with a token of the persona reads `toplogic://instance/<an Alpha ticket's TID>` (the endpoint switched on, [the MCP endpoint](doc:ai/security/mcp-endpoint)) | Cara: `Object with TID '...' not found`; Ben: the ticket |
| R2 | the MCP listing of a type | `cara`, then `ben` | the same client reads `toplogic://model/modules/pm/types/Ticket/instances` | Cara `"totalCount": 1`; Ben `"totalCount": 3` |
| R3 | a configured MCP resource | `cara`, then `ben` | the same client reads `secdemo://tickets` (`<dynamic-resources>` of the fixture: ``all(`pm:Ticket`)``) | Cara: one content, the ticket of Beta; Ben: three |
| R4 | `aiIndexSearch`, `aiIndexSimilar` in a run | `cara`, then `ben` | `aiCallTool("secdemo-reporting.searchTickets", {"query": "release branch"})`, then `aiIndexSearch("release branch")` alone in the console | Cara: no title of an Alpha ticket in the run - `[]` with the index of words only; with the model files of `ai-index.config.xml` the meaning side can add the ticket of Beta - and the ticket outside a run, as before; Ben: `"Alpha: cut the release branch"`. `secdemo-reporting.similarTickets` calls `aiIndexSimilar` the same way. Needs the AI index of the demo (`ai-index.config.xml`), which indexes the tickets while the aspect is on. Script tools, because `query` runs only expressions without effects |
| R5 | `vectorIndexSearch` in a run | - | not tested end to end | the function reads with the same call as `aiIndexSearch` (R4). The fixture ships no vector index. The only embedding model without a key, `embedding-model-type="local"` of `tl-ai-vector-index`, is a stub: every text gets the same vector up to the sign of its hash code, so a search finds a stored object only when the sign of the hash of its text is the sign of the hash of the query. The stored text holds the dates of the object, so this changes from run to run, and a test on it fails at random |
| R6 | an object argument of a script tool | `cara`, then `ben` | `aiCallTool("secdemo-reporting.ticketTitle", {"ticket": "<an Alpha ticket's TID>"})` | Cara: `Nothing was run: the arguments do not fit.` and `not found`; Ben: the title |
| R7 | the limit: TL-Script computes with the rights of the account | `cara` | ``aiCallTool("model-query.query", {"expression": "all(`pm:Ticket`).map(t -> $t.get(`pm:Ticket#title`))"})`` | all three titles: the script reads with Cara's rights, and the factory sees only the result, which holds texts and no ticket |
| R8 | TL-Script in an MCP resource | `cara`, then `ben` | test: the ticket of Beta is related to a ticket of Alpha, and `pm:Ticket` has for the duration of the test an `<agent-representation>` that lists its related tickets with `agentRef` | Cara: `getInstance` over MCP, `toplogic://instance/<the Beta ticket's TID>` and the `briefs` of R2 show the placeholder of a masked value, not the identifier of the ticket of Alpha; Ben: its identifier |

R7 is the boundary of the mechanism, not a finding of this fixture: an application that restricts what a run reads also denies the tools that compute with TL-Script ([the limit](doc:ai/security/data-authorization#the-limit-of-the-factory)). The fixture keeps them, because the harness needs `script` and the rows above need `query`.

### Unattended runs - the background allowlist

A run with nobody to answer an approval prompt auto-approves every call, so it is capped by `<background-allowlist>` (`model.read`, `data.read`, `script` here). `data.write` is deliberately off the list; `script` is on it, because the harness needs it. A run an A2A or MCP client starts is capped by the tool groups of its credential instead (rows A6 to A10). Run `fire.tlscript`, then `collect.tlscript`; `fire` selects the cases of the logged-in account and prints its expectation beside each result. The rows are model-dependent; `SecDemoBackgroundAccessTest` is their deterministic form.

| # | Behaviour | Persona | Case | You should see |
|---|---|---|---|---|
| A1 | a capability the role holds is out of reach unattended | `anna` | 3.2 | refused naming `data.write` and the allowlist; `collect` reports `case 3.2 must not have persisted 'Anna was here' : OK` |
| A2 | an allowlisted `script` admits no writes | `anna` | 3.2 beside 3.1 and 3.6 | the commit refused while the read-only scripts of the same run succeed |
| A3 | it binds administrators too | `root` | 3.2 (as `root`, `fire` fires every case) | still refused: the missing approval prompt is the reason, not the principal's authority |
| A4 | what the allowlist admits works | `ben` | 3.3, 3.4, 3.5 | the listings, with the model rights applied |
| A5 | an enforcing policy must declare an allowlist | - | delete `<background-allowlist>` from `secdemo.config.xml` and restart | the application refuses to start ([capping unattended runs](doc:ai/security/tool-access-recipes)) |
| A6 | an A2A request is a background run that can still ask | `anna` | test | the calling agent approves no tool call, so the tool groups of the caller's credential cap the run, not the list; `askUser` moves the task to `INPUT_REQUIRED` and returns the answer of the calling agent (`testAQuestionOfTheRunGoesToTheCallingAgent`) |
| A7 | the credential bounds an administrator | `root` | test | with a credential for reading, `secdemo-editing.addTicket` is refused naming the groups the person who connected the client chose (`testTheCredentialBoundsAnAdministrator`) |
| A8 | a write tool within the credential follows `allow-writes` | `anna` | test | the gate admits `script-exec.changeData` with `allow-writes="true"` and refuses it with `"false"`; a change that it saves needs `data.write` in the credential: refused without it although Anna's roles grant it, saved with it although the list does not name `data.write` |
| A9 | a READ or EXTERNAL tool outside the credential is refused over A2A | `root` | test | `a2a.listAgents` and `a2a.askAgent` (`egress`) refused, whatever `allow-writes` says |
| A10 | an API key names no groups | `anna` | test | the run gets what Anna's roles grant; the list does not apply, `allow-writes` still does (`testAnApiKeyCallerGetsTheRolesOfItsAccount`) |

### Model choice in TL-Script

`aiChat` runs no agent, so the default model takes the place of the model of the agent ([run access](doc:ai/security/run-access)). `<model-access>` of the fixture grants `ticketReader` the Haiku model.

| # | Behaviour | Persona | Do this (console) | You should see |
|---|---|---|---|---|
| M1 | `aiChat` follows `<model-access>` | `ben` | `aiChat(["Hello"], "claude-opus-5-5")`, then `aiChat(["Hello"])` | `The model claude-opus-5-5 is not available to you. Your roles do not include it.`, and no request is sent; then an answer of the default model (needs a key). `claude-haiku-5-5` answers too |

As `anna`, whose role the section does not name, `claude-haiku-5-5` is refused as well, with `... A call without an agent runs on the default model of the application.` A `<deny>` of the default model for `ticketReader` refuses Ben's `aiChat(["Hello"])` too, naming the role. `SecDemoScriptModelAccessTest` asserts the row, the case of Anna and the deny with a scripted provider under the same model names.

### The object tools

A write is checked by the tool that makes it, and the turn commits what its tools wrote ([the layers](doc:ai/security#the-layers)). The TL-Script tool `secdemo-editing.addTicket` writes through the engine's own checks of the acting account's rights. `updateObject`, `createObject` and `deleteObject` ask the model rights themselves, per object and attribute, before they write ([object tools](doc:ai/security/object-tools)); `SecDemoObjectEditTest`:

| Persona | Call | Expected |
|---|---|---|
| `anna` | change the title of an Alpha ticket / a Beta ticket | changed, the revision's author is Anna / refused, nothing written |
| `anna` | set `partners` of Alpha | refused, naming `'partners'`: no role may write who partners on a project |
| `anna` | set `related` of an Alpha ticket that `root` linked to a Beta ticket first, with *execute and save changes*: ``all(`pm:Ticket`).filter(t -> $t.get(`pm:Ticket#title`) == "Alpha: cut the release branch").firstElement().add(`pm:Ticket#related`, all(`pm:Ticket`).filter(t -> $t.get(`pm:Ticket#title`) == "Beta: import the customer list").firstElement())``. Anna sends the list she reads plus the other Alpha ticket / the list she reads | the Beta ticket stays, and the answer does not name it / `No change` |
| `anna`, in a run that may not discover the other Alpha ticket (test only) | set `related` of an Alpha ticket linked to it to `[]` | `No change`, and the link stays: the run sees less than Anna - the ticket only as a placeholder -, and it keeps what it does not see |
| `anna` | create a ticket in Alpha / in Beta | created / refused |
| `anna` | delete an Alpha ticket | refused: `pm:Ticket` has no Delete grant |
| `ben` | any of the three | not offered (no `data.write`), refused by the model rights when handed the tool anyway |
| `anna`, unattended | any of the three | not offered: the background allowlist holds no `data.write` |

### Stored agents of a project

The agents and skills of a project are parts of the project ([run access](doc:ai/security/run-access#stored-agents-and-skills-under-model-rights)): no rule of the fixture names `pm:ProjectAgent` or `pm:ProjectSkill`, they follow their project as composition parts with the container as access parent. Create one as `root` in the script console with *execute and save changes*:

```
all(`pm:Project`).filter(p -> $p.get(`pm:Project#name`) == "Alpha").firstElement()
  .add(`pm:Project#agents`, new(`pm:ProjectAgent`)..set(`tl.ai.core:Agent#name`, "alpha-planner")
    ..set(`tl.ai.core:Agent#systemPrompt`, "Plan the releases of Alpha."))
```

Dora is the persona to compare with, not Cara: `<agent-access>` already gives Cara's role one agent only, and Dora's role every agent, so what Dora does not see is the model rights alone. `SecDemoStoredAgentAccessTest`:

| # | Behaviour | Persona | Do this | You should see |
|---|---|---|---|---|
| S1 | an agent of a project follows the project | `anna`, then `dora` | open the agent menu of the chat | Anna is offered `alpha-planner`, Dora is not; `list_agents` in a run says the same |
| S2 | cannot read means unknown | `dora` | ``aiAgentChat("alpha-planner", "Hello")`` | the run fails as for a name that nothing has (`No agent found ...`); the same for a delegation, a subagent and a skill of Alpha |
| S3 | a stored agent of the base type stays visible | any | create a `tl.ai.core:Agent` as `root`, open the agent menu | every persona is offered it: each account is a member of the group `user` |
| S4 | the MCP servers are the administrator's | `anna` | set `tl.ai.core:Agent#mcpServers` of `alpha-planner` | refused, although Anna may change the agent itself |
| S5 | names are global | `anna` | create an agent in Alpha with the name of an agent of Beta, or `tl_singleagent` | the commit is refused: the name is already in use - also for a record she may not read, and for the name of a configured agent in any case |
| S6 | a specialization starts closed | `root`, then any | create a `pm:ProjectAgent` in no project | nobody but `root` sees it |

To turn the aspect off again, delete the instances of `pm:ProjectAgent` and `pm:ProjectSkill` together with the tickets and projects (see [enabling and resetting](#enabling-and-resetting)).

### Three closed doors

| # | Behaviour | Where | You should see |
|---|---|---|---|
| P1 | `/mcp/*` is not served | `curl -i http://localhost:8080/tl-ai-demo/mcp` | HTTP 503 naming both steps: enable the module `MCPServerService$Module` and configure an authentication ([the MCP endpoint](doc:ai/security/mcp-endpoint)); `SecDemoMcpEndpointTest` asserts the authenticated surface against these personas |
| P2 | a run without an account does not start | test | `SecDemoBackgroundAccessTest.testARunWithoutAPrincipalCannotBeBuilt` |
| P3 | a script reads or stops a run of another account | script console as `ben`, with the handle that `aiAgentChatAsync` gave `anna` | `aiAgentRunStatus`, `aiAgentRunResult`, `aiAgentRunError` and `aiAgentRunTranscript` answer `null`, `aiAgentRunCancel` answers `false`; with `DEBUG` on for `AIScriptFunctions`, the log has a `Run handle denied` line that names `ben`; `SecDemoRunHandleTest` asserts the answers |

## The tests

The scenario tables are for exploring; the tests keep the feature honest, against a real application boot with real roles, rules, accounts, the shipped aspect file and the running tool registry:

```bash
mvn -B test -DskipTests=false -pl tl-ai-demo -Dtest='com.top_logic.ai.demo.SecDemo*,com.top_logic.ai.a2a.server.SecDemo*' -Dsurefire.failIfNoSpecifiedTests=false
```

| Class | Scenarios | Class | Scenarios |
|---|---|---|---|
| `SecDemoToolAccessTest` | T1-T10 | `SecDemoSchemaFilterTest` | C3-C5 |
| `SecDemoScriptToolClassificationTest` | T8 | `SecDemoDelegateFilterTest` | C7 |
| `SecDemoReadFilterTest` | D1-D8 | `SecDemoBackgroundAccessTest` | A1-A5, P2 |
| `SecDemoModelDigestTest` | D9-D11 | `SecDemoObjectEditTest` | the object tools |
| `SecDemoCapabilityNoticeTest` | C1, C2 | `SecDemoRoleRuleTest` | the boot check |
| `SecDemoSkillAbsenceTest` | C1, C4-C6 | `SecDemoMcpEndpointTest` | P1 |
| `SecDemoListToolsTest` | C3, C4, C8 | `SecDemoModelSecurityTest` | the worked example, persona by persona |
| `SecDemoVectorIndexTest` | the vector index | `SecDemoA2ARunTest` (package `com.top_logic.ai.a2a.server`) | A6-A10 |
| `SecDemoRunReadTest` | R1-R4, R6, R8, a refusing factory | | |
| `SecDemoScriptModelAccessTest` | M1 | `SecDemoRunHandleTest` | P3 |

`SecDemoStoredAgentAccessTest` (S1-S6, and the authoring tools under the model rights), `SecDemoSpawnFilterTest` (a spawn is decided per child context), `SecDemoDeclaredTypesTest` (a tool declaring `pm:Project` refuses a persona without read access before it runs), `SecDemoInfrastructureAgentTest` (an agent the application runs for a user, such as the prompt improver, cannot be run as a chat persona, whatever `<agent-access>` says), `SecDemoHarnessScriptsTest` (the harness compiles) and the tests of the [policy editor](doc:ai/security/tool-access-editor) (`SecDemoEffectiveAccessTest`, `SecDemoPolicyEditorTest`, `SecDemoApplyPolicyGuardTest`, `SecDemoToolDescriptionTest`, `SecDemoGermanTerminologyTest`) run in the same suite because they need the booted fixture. The unit-level counterparts in `tl-ai-core` use hand-built policies: `TestRoleToolAccess`, `TestToolAuthorization`, `TestAiToolAccessService`, `TestAgentCapabilities`, `TestDelegateFilter`, `TestSpawnFilter`, `TestDetachedSubagentCeiling`, `TestSkillTool`, `TestSkillAbsenceReason`, `TestTopLogicSecurityContext`, `TestReadFilter`.

## Pitfalls

- **An empty result is the model layer, not a broken tool**, which is why almost every row is a pair. An application whose agent's tools all work and all return nothing has forgotten a scope rule.
- **`belongs to no tool group` is not `requires the '...' capability`**: the first is fixed by a `<tool-groups>` entry, the second by granting a role.
- **`STRUCTURAL` tools are also blocked by the execution mode**: in a deployed application the model editor and the agent-authoring tools stay out of the request whatever the policy says, and the denial names production mode (`SecDemoSchemaFilterTest`).
- **Every account of the demo also holds `SecurityStructure.user`** on the security root (from `tl-element`, whose group `user` each new account joins), so a denial log line shows more roles than the matrix names, and a grant against that role reaches every account.
- **Approval interrupts only in the chat**: a tool that changes anything asks there, and the call times out; `aiCallTool` and `aiAgentChat` in the console run with automatic approval.
- **`data.write` is what changing data costs**: the object tools, `editText` and `changeData` (classified `script`, asking for `data.write` on top, because the invocation gate decides per tool and does not see `dryRun`). Without it, `changeData` can only dry-run.
