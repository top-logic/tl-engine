---
description: Read before adding an entry point that starts agent runs, or when a run is refused for lack of an account - layer L0: TopLogicSecurityContext.forRun(Person, background), the principal of each entry point (chat, aiAgentChat, aiAgentChatAsync, delegation, /mcp/*, AgentTask, ConnectorRun), RunSecurity.contextFor, who or what started a run (RunPrincipal#initiator, tl.ai.execution:AgentExecution#initiator, "Started by" in the agent activity monitor), agent accounts (tl.accounts:Person#agentAccount, the responsible person, the link of an agent, the view Agent accounts of the administration, credentials in other systems), the test seams SecurityContext.UNRESTRICTED / ToolContext.EMPTY, and why every application needs a <security-config>.
order: 10
---

# Identity

**There is no security mode.** The enforcement layers apply to every agent run, unconditionally and unconfigurably. What a run may do follows from a single question - *who does it act as* - and a run that cannot answer it does not start. Whether enforcement is on is not a question; the principal is answered per entry point.

## Every run carries a `Person`, or refuses to start

`TopLogicSecurityContext.forRun(Person, boolean background)` is the single production constructor of a run's security context, and it throws when the principal is `null`. Every entry point reaches it through `RunSecurity.contextFor(RunPrincipal)`, which asks the installation's `<security-context>` factory ([approval decided from the call](doc:ai/security/administration#approval-decided-from-the-call)). Refusing where the context is built rather than at the first tool call is deliberate: a run without a principal cannot be authorized, and failing later wastes a provider round trip and produces a confusing half-run.

| Entry point | Principal | Started by (`initiator`) |
|---|---|---|
| `ChatProcessor` (the commands of the chat controls) | the logged-in chat user; the commands refuse a window nobody is signed in to | the person who sent the message, `person:<login>` |
| `AIScriptFunctions.aiAgentChat` | the account that executed the script (`ToolContext.forCurrentUser()`, which throws when the thread has none) | the person who executed the script, else `script` |
| `AIScriptFunctions.aiAgentChatAsync` | the same account; the function refuses a sub-session without a `Person`, and the background run re-enters that sub-session | the same |
| `aiCallTool` | the calling account; the function applies the tool permission check itself, since it dispatches a tool directly and never passes the agent loop's gate | no run is recorded |
| Delegated child, detached subagent | the parent's principal, inherited unchanged | the initiator of the parent |
| `/mcp/*`, `/a2a/*` | the account the request's credential names. The authentication filter rejects a request it cannot attribute to one - and rejects a credential mapped to *no* account, which the engine would otherwise read as "run this in system context". The run is classified **background**, because a remote caller has nobody to answer an approval prompt, and is bounded by the tool groups of the credential (`RunPrincipal.credential`, [what a client may do](doc:ai/security/mcp-endpoint#what-a-client-may-do-the-tool-groups-of-its-credential)) | `mcp`, `a2a`. The MCP endpoint starts no agent run itself; a run that a script tool of the request starts has `mcp` |
| The scheduler task `AgentTask` | the agent account of its agent: an account that cannot sign in, holds real roles, is administered like any other, and is linked to the agent by an administrator. It binds that account to its sub-session, so the run acts, and is recorded, as that account, bounded by the `<background-allowlist>`. A task whose agent has no usable agent account does not start ([agents on a schedule](doc:ai/script-and-scheduled-runs#the-agent-account)) | the task, `task:<name>`, also when an administrator starts it by hand |
| `aiResearch` in a system context | the agent account that the call names, or the agent account of the research agent; never the account of a person | `script`; started by the script of a run: the initiator of that run |
| `ConnectorRun.start` (a connector of the application, entry point `CONNECTOR`) | the person whom the connector proved for this message; never an agent account, the anonymous or a locked account. The person approves, so the run is no background run, and the person is its acting person ([attended runs](doc:ai/attended-runs)) | the person, `person:<login>` |

A run that the script of another run starts (for example `aiAgentChat` in a script tool) has the principal of that run, and so its initiator too.

The resolved `Person` is captured on the `SecurityContext` at construction and is **not** re-read from `TLContext` per check: a concurrent tool batch runs on worker threads that re-establish the sub-session, and a design that re-reads thread state per check is one thread-local bug away from checking the wrong user.

There is no mode input at all - from the caller, the model or an agent definition. An agent definition declares no security mode, and `AgentDefinition` carries no field for one. A mode that an agent could ask for would make editing an agent definition a way to buy unlimited reach over all data; a total bypass was never a bounded one, because the background allowlist lives inside the tool authorization a bypass would switch off.

**Delegation and subagents.** A child run inherits its parent's `SecurityContext` unchanged, so it can never come out wider than its parent. A detached subagent additionally loses the approval prompt when the parent turn ends, so `ToolContext.forDetachedSubagent` narrows it by the `<background-allowlist>` - see [tool authorization](doc:ai/security/tool-authorization#background-and-delegated-runs). Two properties are separate from identity: `background` means that nobody approves a tool call of the run, and *attended* (`ToolContext.attended()`) means that somebody answers its questions. They are normally set together, but an A2A run is both background and attended: the calling agent answers its questions but approves no tool call.

Genuine framework-internal bypasses - the security storage rebuild, migrations - use `ThreadContext.inSystemContext` in Java. That is where a bypass belongs, not in agent configuration.

## Who started a run

The account of a run says who the run acts as. It does not say who or what started it: a scheduled task acts as the agent account of its agent, but the task started the run. Each entry point therefore states the **initiator** in the `RunPrincipal` it builds (`RunPrincipal#initiator`), and the run records it once, when it starts, on `tl.ai.execution:AgentExecution#initiator`. The table above names the value of each entry point. A delegate and a subagent have the value of the run that started them. A turn that the chat starts for the news of its subagents has the person of the window that shows the chat; for the chat of a person, this is the person who started the subagents. Only an administrator changes the recorded value: neither the owner of the session nor a run of the account can write it.

The stored form is the kind and, for a kind with a name, a colon and the name: `person:<login>`, `task:<name of the task>`, `mcp`, `a2a` or `script`. A script filters on this string. A run recorded before the attribute existed has no value. The tables and forms of the classic user interface show it with the kind in the language of the reader, for example *Scheduled task: DailyEventBriefing* (German: *Geplante Aufgabe: DailyEventBriefing*), through the `column-info` and `field-provider` annotations of the attribute. A table of the React user interface shows the stored form. The agent activity monitor (*Administration > Monitor > AI agents > Runs*, German: *KI-Agenten > Läufe*) shows it as *Started by* (German: *Gestartet von*) in the table and in the detail of a run, beside the account of the run (*Account*, German: *Konto*, the owner of its session) and the mark *Agent account* (German: *Agentenkonto*).

A new entry point states its initiator in its `RunPrincipal`, in the stored form above. A `SecurityContextFactory` reads it from the principal it is asked with, like the entry point.

## Agent accounts

A run that no person starts acts as an **agent account**: an account (`tl.accounts:Person`) with the mark `tl.accounts:Person#agentAccount` (`Person.isAgentAccount()`). The runs that act as an agent account:

- a scheduled `AgentTask`: the agent account of its agent ([agents on a schedule](doc:ai/script-and-scheduled-runs#the-agent-account));
- `aiResearch` in a system context: the agent account that the call names, or the agent account of the research agent ([deep research](doc:ai/deep-research));
- a call over an endpoint whose credential names an agent account, for example an API key with `user-id`. Such a credential stays valid: the call acts as the agent account.

**What an agent account is.** It is an account like any other: an administrator gives it groups and roles, and its roles decide the tools of its runs, its model rights the objects. It joins the default group as each new account. It cannot sign in on any login path, holds no personal access token, gives no OAuth consent, is never the acting person of a call and is never an administrator ([authentication](doc:authentication#agent-accounts)). A run of an agent account knows no stored skill, and of the stored agents only those that link its own account ([run access](doc:ai/security/run-access#stored-agents-and-skills-under-model-rights)).

**Who creates and links it.** An administrator, only. The view *Administration > Access control > Agent accounts* (German: *Zugriffskontrolle > Agentenkonten*) lists the agent accounts with their responsible person, their lock and the stored agents that link them, and creates a new agent account without a password. The mark and the responsible person are also fields of the form of an account. The field of the responsible person shows on an agent account, also while the mark is set in the same edit, and on an account that has a value; it offers no agent account, not the anonymous account and not the account itself. A stored agent names its agent account with the reference `tl.ai.core:Agent#account`, which only an administrator writes; once it has one, only an administrator changes the agent ([administration](doc:ai/security/administration#the-shipped-access-definition-for-stored-agents-and-skills)). A configured agent names it with the attribute `account` (the login name) in its configuration:

```xml
<config service-class="com.top_logic.ai.core.agent.TopLogicAgentDefinitions">
	<instance>
		<agents>
			<agent name="TL_SingleAgent" account="agent-TL_SingleAgent"/>
		</agents>
	</instance>
</config>
```

The list of the agent accounts cannot show this link, because a configured agent is no model object.

**Who controls the runs.** The prompt, the tools, the skills and the delegations of an agent decide what the runs of its agent account do with the rights of the account. For a stored agent with an agent account, only an administrator changes them. A configured agent is changed in its configuration, and at runtime by the framework wiring tool of the tool group `agent.authoring`. Give `agent.authoring` only to persons who may act with the rights of each agent account that a configured agent links.

**The responsible person.** An agent account can name a responsible person (`tl.accounts:Person#responsiblePerson`), who is no agent account. She reads the runs of the agent account in her chat history and answers their approvals and questions ([administration](doc:ai/security/administration#the-shipped-access-policy-for-conversations)). A task with `approval-mode="MANUAL"` needs her.

**Credentials in other systems.** A run of an agent account has no acting person, so a personal credential provider refuses its calls ([personal credentials](doc:credentials/credential-providers#personal-credentials-the-acting-person)). A provider that is not personal sends the credential of the application, the same for all agents and all persons, so the other system cannot tell the agents apart.

**What an agent account does not limit.** The agent account decides who a run acts as, not what one task may do: each run of the account has all rights of the account. A task that needs fewer rights gets an agent of its own with an agent account of its own.

## Two engine behaviours the identity rests on

- **`ThreadContext.isSecurityBypassed()` fully bypasses model security.** `BoundChecker.isAllowedBypass` returns `TRUE` while the security checks are bypassed - in a system context (`ThreadContext.inSystemContext`) and within `ThreadContext.withoutSecurityChecks`, whatever person the context names -, `TRUE` for `ThreadContext.isAdmin()` and `FALSE` for a `null` user. So *how a run establishes its thread context decides whether any model security applies at all*. The object tools and `changeData` therefore refuse to run while the checks are bypassed or no user is present ([object tools](doc:ai/security/object-tools)), and so does a search of `tl-ai-index`.
- **`ToolExecutions.execute` runs a tool call in the caller's interaction, or in a system context when none is bound.** It reuses an existing interaction without changing its identity and calls `ThreadContext.inSystemContext(...)` only when no interaction is bound - `inSystemContext` itself would switch a bound interaction to the system identity. So the chat path keeps the user's identity, while a path without a context would get a system context - which is why every production path has one. The MCP path deliberately does not go through it: its requests arrive with an authenticated account whose context the filter has opened, and it refuses rather than falling back to a system context. `McpCallerContext` is the explicit counterpart on that path: no bound account, no read.

## Test seams

Three permissive constructs exist. They are test seams in the first place, and no run of an account carries one:

| Construct | Why it exists |
|---|---|
| `SecurityContext.UNRESTRICTED` | a context with no principal, for unit tests of anything that merely needs *a* context |
| `ToolContext.EMPTY` | the same, wrapped with `AUTO_APPROVE` and a no-op transaction scope |
| `ModelSecurity.UNCHECKED`, `ToolAuthorization.UNCHECKED` | the engine's model rights need a booted `SecurityConfigurationService` and the tool policy a booted `AiToolAccessService`; a unit test about how a context *behaves* has neither |

Outside the tests, `ModelSecurity.UNCHECKED` is the model security of the trusted internal calls that act for no account, for example a check of the configuration that looks up every agent and skill with `AgentDefinitionQuery`. Such a call passes it explicitly, so that it shows where it happens.

`AiToolAccessService.authorizationFor` and `ModelAccessRightsSecurity` both throw when their service is down, rather than granting everything - both services are registered active by default, so absence is a deliberate deactivation and not a state to be permissive about.

## The consequence an administrator meets first

**Every application must ship a `<security-config>`, or its agent can read nothing.** `SecurityConfigurationService` is registered active by default in every TopLogic 8 application (`tl-core`'s web fragment switches its module on) and starts with empty rights, which is deny-all for role-based accounts. An application that writes no `<security-config>` has not opted out of model security; it has denied everything. TL-Script applies the same model access rights (`CreateObject` checks CREATE, attribute reads are filtered), so `changeData`, `query`, `present` and every script tool see creates and reads denied for non-administrators too. Engine `UpdateSecurityVisitor.disableSecurity(expr)` is the documented opt-out for internal queries.

The tool layer is deliberately kinder about the same silence, and only there. An absent `<tool-access>` matrix grants `RoleToolAccess.IMPLICIT_BASELINE` plus `RoleToolAccess.DEFAULT_BASELINE` - `model.read` and `data.read` - so that an application which has configured nothing has a usable, read-only agent instead of an inert one. Nothing in that default mutates (`data.write`, `model.structure`, `agent.authoring`, `agent.meta`, `workspace`), sends data outward (`egress`) or reaches every type (`script`). An application that writes a `<baseline>` replaces it; `<baseline/>` says "nothing for everyone".

> **What the default rests on.** A default `data.read` is safe because L1 grants the *ability to ask* and L2 answers per object: every instance the data tools disclose passes the read filter, and an application with no `<security-config>` has denied everything, so its agent reads nothing. A *count* computed inside TL-Script passes no read filter; it is bounded by the secured evaluation of the script, which delivers only the objects the account may discover.

Administrators and engine super-users bypass all of it, and so does any code in a system context, so **testing with an admin account proves nothing**. The [worked example](doc:ai/security/role-model-worked-example) is the configuration to follow: one role vocabulary, two grant tables, four personas walked through every operation.
