---
description: Read when the precise semantics of the agent security configuration matter - the reference of AiToolAccessService / ToolAccessPolicy (<tool-groups> with label, description, preselected, tools and servers, <tool-access>, <all-users>, <background-allowlist>, how the entries of several files merge, boot errors and warnings, the three names of a tool), the defaults for a new tool, approval decided from the call (SecurityContextFactory, RunPrincipal, SecurityContextProxy, <security-context> on AgentRuntimeService), the subject of a run and its one read check (RunPrincipal#subject, RunSecurity.contextFor), the shipped read policy for Screenshot and CookiePool (tl-ai-core.binarySecurity.config.xml, AiBinaryOwner), and the shipped access policy for chat sessions, memories, generated documents and the files given to the agent (AgentFile) under model-based security (tl-ai-core.chatSecurity.config.xml, AiChatOwner), which also decides who reads and stops a run through its handle (aiAgentRunStatus, aiAgentRunCancel), the Read and Write rights the chat asks for, how an application lets further accounts read a conversation about its object (a grant on AgentSession plus a role rule over AgentSession#subject), and the shipped access definition for stored agents and skills (tl-ai-core.agentSecurity.config.xml, recipes for team and personal agents).
order: 70
---

# Administration reference

This article is the precise reference of the configuration; the [tool access configuration](doc:ai/security/tool-access-configuration) is the guide to start with, and [run access](doc:ai/security/run-access) covers `<agent-access>`, `<model-access>` and `<mcp-access>`.

## The tool access policy

`AiToolAccessService` is a `ConfiguredManagedClass` holding the role-to-tool policy, shaped like the engine's `SecurityConfigurationService` so administrators meet one idiom. Its configuration interface is `ToolAccessPolicy`. The service is active by default and cannot be switched off: a policy present while the module was off would be silently ignored, which is the one failure mode this layer must not have.

```xml
<config service-class="com.top_logic.ai.core.security.AiToolAccessService">
    <instance>

        <!-- Group membership is declared on the tool (@ToolMethod(group=...)).
             This section only *overrides* it, or assigns a group to tools that
             cannot be annotated (MCP tools, TL-Script tools authored at runtime),
             and says how a group is shown to people: label, description, and
             whether it is checked in advance when a person connects an application. -->
        <tool-groups>
            <group name="egress" preselected="false">
                <tools>
                    <tool name="mcp__jira__createIssue"/>
                    <tool name="mcp__jira__addComment"/>
                </tools>
                <label>
                    <en>Send data out</en>
                    <de>Daten nach außen senden</de>
                </label>
            </group>
            <!-- servers: all tools of the MCP server "docs", also those it
                 shows only after a person signed in. -->
            <group name="data.read">
                <servers>
                    <server name="docs"/>
                </servers>
                <tools>
                    <tool name="script-tools.findOverdueInvoices"/>
                </tools>
            </group>
        </tool-groups>

        <!-- The role x tool matrix. Deny-by-default: a role with no entry gets nothing. -->
        <tool-access>
            <role name="SalesAssistantUser">
                <grants>
                    <groups>
                        <group name="model.read"/>
                        <group name="data.read"/>
                        <group name="agent.meta"/>
                    </groups>
                    <tools>
                        <tool name="task-tools.createTask"/>
                    </tools>
                </grants>
                <denies>
                    <groups>
                        <group name="model.structure"/>
                        <group name="script"/>
                    </groups>
                </denies>
            </role>

            <role name="SalesManager">
                <grants>
                    <groups>
                        <group name="model.read"/>
                        <group name="data.read"/>
                        <group name="data.write"/>
                        <group name="workspace"/>
                        <group name="egress"/>
                    </groups>
                </grants>
                <denies>
                    <groups>
                        <group name="model.structure"/>
                    </groups>
                </denies>
            </role>

            <role name="ApplicationDeveloper">
                <grants>
                    <groups>
                        <group name="model.read"/>
                        <group name="model.structure"/>
                        <group name="script"/>
                        <group name="agent.authoring"/>
                    </groups>
                </grants>
            </role>
        </tool-access>

        <!-- Granted to every authenticated user, on top of their role grants and of what
             tl-ai-core delivers here (model.read, data.read). "interaction" and
             "introspection" are granted implicitly and need no entry. -->
        <all-users>
            <groups>
                <group name="workspace"/>
            </groups>
        </all-users>

        <!-- Ceiling for the runs the application starts with no human to approve
             (aiAgentChatAsync, scheduler, detached subagents). An MCP or A2A client is
             bounded by the tool groups of its credential instead.
             Mandatory as soon as a role is named; all="true" opts out explicitly,
             an empty element forbids unattended runs every tool. -->
        <background-allowlist>
            <groups>
                <group name="model.read"/>
                <group name="data.read"/>
                <group name="agent.meta"/>
            </groups>
        </background-allowlist>
    </instance>
</config>
```

`<grants>`, `<denies>`, `<all-users>` and `<background-allowlist>` have the same content: `<groups>` and `<tools>`. In the [run access](doc:ai/security/run-access) sections, `<grants>` and `<denies>` list `<agent>`, `<model>` or `<server>` entries directly. Each list is keyed by `name`.

| Rule | Behaviour |
|---|---|
| No `<role>` entry for any role the user holds | All tools denied, except what all users may use |
| `interaction`, `introspection` | Granted to every role and every run implicitly, whatever `<all-users>` says; an entry in `<denies>` still wins (`RoleToolAccess.IMPLICIT_BASELINE`) |
| No `<all-users>` in the application | Every account gets `model.read` and `data.read`, which `tl-ai-core.conf.config.xml` delivers |
| `<all-users>` with entries | The entries are added to the delivered ones |
| `<all-users config:override="true">` | Exactly what the element lists; empty, nothing beyond the implicit grants |
| The same list in several files | The entries add up, whatever the order of the files; an entry named twice counts once |
| `config:operation="remove"` on an entry | Takes back the entry of an earlier file; if no earlier file has it, the log says `Ignored removal of entry` |
| The same name twice in one list of one file | Boot error |
| An element or attribute the policy does not know | Boot error, in a file of a module as well as in the policy stored in the application; no part of the policy is applied |
| Several held roles | Grants **union**; then denies subtract |
| An entry in `<denies>` anywhere among the held roles | Wins over any grant, from any role, and over `<all-users>` |
| A tool with no group and no `<tool>` entry of a grant naming it | Denied |
| `<tool name="a"/>` in `<tools>` of a grant | Grants exactly the named tool, matched against any of `ToolIdentity.names()`; no pattern syntax |
| `<tool-groups>` entry with `<servers>` | All tools of these MCP servers belong to the group, also those a server lists only after a person signed in. The server is the one the tool came from (`ToolIdentity.mcpServer`), never a prefix of the tool name. A tool that an entry names in `tools` belongs to that entry's group instead |
| An entry without a name, or with several names separated by commas or blanks | Boot error - it would otherwise look like a grant and be none |
| A role that does not exist | Boot error, as `SecurityConfigurationService.processRights` does for unknown roles - a typo must not silently widen or narrow access |
| A group no tool is in | Boot **warning** listing the unknown and the known names - group names are an open space (applications, MCP servers and TL-Script tools contribute their own, and one can appear after boot), but a grant of a misspelled group reaches nothing |
| A policy that names a role and declares no `<background-allowlist>` | Boot error naming the three declarations that can be written instead; a policy with no `<tool-access>` entries boots without one |
| `<background-allowlist>` empty | Unattended runs reach nothing beyond the implicit grants |
| `<background-allowlist all="true"/>` | Unattended runs are bounded only by the acting user's grants |
| `<background-allowlist>` and administrators | Applies to them too - its reason is the missing approval prompt, not the principal's authority |
| `<background-allowlist>` and subagents | Applies to a detached one, not to a synchronous delegation, which completes inside the attended parent turn |
| `<background-allowlist>` and MCP / A2A | Does not apply: a client's run carries the `CredentialScope` of its credential - the tool groups of its access token or OAuth grant, or none for an API key or external bearer, leaving the roles as the bound ([what a client may do](doc:ai/security/mcp-endpoint#what-a-client-may-do-the-tool-groups-of-its-credential)) |
| `<tool-groups>` entry with `label`, `description` | How the group is shown in the administration and to a person choosing what a connected application may use; without a label, the technical name. `tl-ai-core` ships an entry for every group of `ToolGroups`; an entry of the same name in the application overrides single properties |
| `preselected="true"` | The group is checked in advance when a person creates an access token or allows an OAuth sign-in (`model.read`, `data.read` as shipped); grants nothing by itself |

Design decisions worth knowing:

- **What all users may use is configuration, not code**: the `<all-users>` of `tl-ai-core.conf.config.xml`. A module adds to it without knowing the other modules, and an application sees in one place what is delivered and takes back single entries. The price is that an application that wants to grant *less* has to say so, with `config:operation="remove"` or `config:override="true"`.
- **`<background-allowlist>` is a nullable item**, because its absence is a statement of its own: nobody decided about unattended runs.
- **The group constants live in `tl-ai-tool-api`** (`ToolGroups`), not next to the policy: a tool declares its group on `@ToolMethod`, so the legal values must be nameable from every module that can define a tool.
- **A tool has three names** - the bare `Tool.name()` the model calls, the configured `{factory}.{tool}` name an administrator writes, and the provider-safe `factory__tool` form the registry keys it by. A `<tool>` entry matches any of them.
- **The policy is static application configuration**, loaded at startup, like the engine's `<security-config>`. An administrator edits it in the running application as the configuration of the service; saving writes it into the application's `autoconf`, and the service applies it after a restart ([the administration of the policy](doc:ai/security/tool-access-editor)). `AiToolAccessService` refuses to have a policy saved that it could not start with (`ServiceConfigurationCheck`), whichever editor saves it.

At boot the service logs what it read, e.g. `Agent tool access: roles=2 baseline=[model.read, data.read](+interaction+introspection) backgroundAllowlist=3`, and warns about roles that reach nobody ([how the two layers combine](doc:ai/security/data-authorization#how-the-two-layers-combine)).

## Defaults for a new tool

1. The tool's author sets `group` on `@ToolMethod`. If they forget, the tool is ungrouped, denied to everyone, and listed first in the [tool catalog](doc:ai/security/tool-access-editor#tool-catalog) of the administration, as *NO GROUP*.
2. No existing grant reaches a group it does not name, so a tool in a new group needs an administrator to add that group deliberately - a privileged one above all.
3. If the group is an ordinary one, roles already granted that group get the tool. This is the trade-off that makes groups worth having: adding `getInvoiceById` to `data.read` grants it to everyone with `data.read`, and the compensating control is L2 - the tool still cannot return an object the user may not read.
4. MCP tools arrive at runtime and cannot be annotated. They are ungrouped and denied until granted through `<tool-groups>` - tool by tool, or all tools of a server with `<servers>`, ideally into `egress`.

Approval stays a property of the tool's `ToolMode` for every role: a tool that changes shared data asks the user to confirm regardless of the roles they hold, and no role is pre-approved.

## Approval decided from the call

`SecurityContext.checkApproval(Tool, ToolCall)` receives the call with its arguments and can therefore answer two calls of the same tool differently. The default answers by `ToolMode` alone, which is right for most applications and wrong for one whose authority follows the *state of the object*: overwriting an empty section a machine wrote, overwriting what a colleague wrote, and releasing a document to a customer are all `DATA_WRITE`, and only the second and third deserve a prompt. `ApprovalMode` cannot express that - it decides *who* answers a prompt, not *whether* one is raised.

The seam is the factory that builds the context of a run, configured on `AgentRuntimeService`:

```xml
<config service-class="com.top_logic.ai.core.agent.AgentRuntimeService">
    <instance class="com.top_logic.ai.core.agent.AgentRuntimeService">
        <security-context class="com.acme.agent.SectionApproval"/>
    </instance>
</config>
```

```java
public class SectionApproval implements SecurityContextFactory {
    @Override
    public SecurityContext createSecurityContext(RunPrincipal run) {
        SecurityContext base = DefaultSecurityContextFactory.defaultContext(run);
        return new SecurityContextProxy(base) {   // delegates everything
            @Override
            public PermissionDecision checkApproval(Tool tool, ToolCall call) {
                // ... read the object the call names, answer Allowed or NeedsApproval
            }
        };
    }
}
```

The factory is told a `RunPrincipal`: the account the run acts as, how the run was started (`CHAT`, `SCRIPT`, `MCP`, `A2A`, `SCHEDULED`, `INTERNAL`), whether anybody is there to approve a tool call, the conversation the run belongs to when the entry point has one, and the object the run is about (the subject) when the entry point states one. The run has no id and no agent yet - those are settled after the context is built. Three rules:

- **Every entry point asks.** `RunSecurity.contextFor` is the one call, and the chat, the TL-Script functions, the MCP and A2A endpoints, the prompt improver and the chat titler all go through it. An application substitutes one implementation, not several call sites.
- **Configuring nothing changes nothing.** The default is `DefaultSecurityContextFactory`.
- **A factory may narrow and may not widen.** Everything else about a run - which tools, which agents, which objects - is decided against the account's roles, and a context written from scratch would answer all of that permissively, since `SecurityContext`'s methods have permissive defaults. Build `DefaultSecurityContextFactory.defaultContext(run)`, wrap it in `SecurityContextProxy`, and override the one answer that is to differ.

### The subject of a run

`RunPrincipal#subject` is the object the run is about, as the entry point states it: the subject of the chat session, the `subject` argument of `aiAgentChat` and `aiAgentChatAsync`, the `subject-expression` of an `AgentTask`, or what an `A2ASubjectResolver` found. The model reads it in the environment block of the run ([the subject of a run](doc:ai/environment#the-subject-of-a-run)), so it is business data, and one check decides whether the run gets it:

- The factory gets the subject unchecked. It need not check it.
- `RunSecurity.contextFor` then checks Read on it with the `modelSecurity()` of the context the factory returned. A factory that narrows the model rights therefore narrows this check too.
- Without Read the context names no subject (`principal().subject()` is `null`), and the log gets one line at level INFO with the entry point, the account, and the type and the identifier of the object. The line never contains the label of the object.
- The check uses the model access rights of the run. In an application without a `<security-config>`, an account that is not an administrator may read no object, so its runs have no subject.

Everything that names the subject later takes it from the context, not from the session: the environment block, the answer of the A2A server, and the A2A client. An application that resolves an A2A subject therefore does not check Read in its resolver.

The subject of a run does not go onto the session of the run. Only the chat gives a session a subject (`AgentSession#subject`), when it creates the conversation of a page about an object. The session of a script, a scheduled task or an A2A call has none, so a role rule over the subject ([letting further accounts read a conversation](#the-shipped-access-policy-for-conversations)) never opens the transcript of such a run. Such a run can act as an account that the readers of the object are not, for example a scheduled task with `run-as="root"`.

## The shipped read policy for perceivable binaries

`tl-ai-core` fills one seam itself, for the types it stores that are *perceivable*: `tl.ai.screenshots:Screenshot`, and - with the browser tools of `tl-ai-browser` - `tl.ai.cookiepool:CookiePool`. Both are reachable through `viewDocument`, which loads a `tl.core:Binary` attribute into a model's context, and neither is business data an application models: a screenshot is a picture of a page somebody drove a browser to while logged in somewhere, and a cookie pool is that login. Who may read one is therefore not left to whoever deploys the module.

**The policy: the owner, plus administrators; a screenshot also for whoever may read its conversation.** A binary whose owner cannot be resolved - one an unattended run produced, with no `Person` to name - has no reader by ownership: a cookie pool is then readable by administrators and by code in a system context only, a screenshot also by the accounts an application lets read the session of the run. It is configuration, in `tl-ai-core/src/main/webapp/WEB-INF/conf/tl-ai-core.binarySecurity.config.xml` and, for the cookie pools, `tl-ai-browser/src/main/webapp/WEB-INF/conf/tl-ai-browser.binarySecurity.config.xml`, in pieces that are each the engine's own mechanism:

| Piece | What it does |
|---|---|
| `InitialRolesManager` role `AiBinaryOwner` | a technical role meaning "this object belongs to you"; nobody holds it globally |
| `<role-rules>` of `type="reference"` | derive it, per object, from `Screenshot#owner` / `CookiePool#owner`. A screenshot's owner is the owner of the agent session it is a part of. A path ending at a `Person` resolves to that person's representative group. An empty `owner` produces **no holder**, which is how the null-owner rule is written - as the absence of a holder, not as a denial somebody has to remember |
| `<security-config>` `Read` grants | make the role count, per type, and only for `Read` |
| `<access-parent>` of `Screenshot` | `Read` is decided by the conversation the screenshot is a part of as well (`<referer>` of `AgentSession#screenshots`), next to its own owner. [Keep a type for its owner](#keeping-a-type-for-its-owner) tells how an application takes this back |

Nothing here is a second check: enforcement stays `ModelSecurity.canRead` → `ModelAccessRights.isAllowed`. The "plus administrators" half is not granted at all - it is `SecurityConfigurationService.isAllowedBypass`, which answers before any role is looked up. `Write`, `Delete` and `Create` are granted to nobody and stay with the administrators. Two boundaries:

- **A shared cookie pool is still owner-plus-administrator on the read path.** `CookiePoolService` lets every session *select* a shared pool to drive a browser with, and that path never asks model security. Sharing a login is not the same as letting a model read the stored session state.
- **The chat window asks the same right.** It shows a screenshot under the data key `screenshot/<id>` of the chat control and asks `ScreenshotService.mayRead`, which answers with the read right of the model. A grant or an access parent an application configures decides there, too.

An installation that wants a wider rule adds its own role to the grants, or a role rule of its own that puts `AiBinaryOwner` on the objects a reporting role is to reach. Binaries that existed before the rules were deployed are covered as well, because `ElementAccessManager` hashes the configured role rules into `DBProperties` and rebuilds the security storage when that hash changes. `TestPerceivableBinaryReadPolicy` (`tl-ai-core`) and `TestCookiePoolReadPolicy` (`tl-ai-browser`) pin all of it against the shipped configuration.

## The shipped access policy for conversations

The chat sessions (`tl.ai.execution:AgentSession`), the memories (`tl.ai.execution:UserMemory`), the documents an agent wrote (`tl.ai.execution:GeneratedDocument`) and the files a user gave to the agent (`tl.ai.execution:AgentFile`) are their owner's. The parts of a conversation - the files of its messages (`AgentSession#files`), its documents (`#documents`), its screenshots (`#screenshots`) and the archived copies of the web pages it read (`#archivedPages`, type `tl.ai.execution:ArchivedPage`) - are also readable for everybody who may read the conversation, but changed and deleted by their owner only. The chat window asks the same right when it delivers one of them, so a grant or an access parent an application configures decides there, too. In an application with model-based security, TL-Script hides every object the acting user may not discover ([R4](doc:access-discover-spec)), so without a policy a user who is no administrator would find none of their own chats - not through `referers` on the subject, not through `all(...)`, and not as the result of a script function such as `chatStart(...)`, and a `<chat-conversation>` bound by such an expression would never show the user's session. `tl-ai-core/src/main/webapp/WEB-INF/conf/tl-ai-core.chatSecurity.config.xml` ships the policy, built like the one for perceivable binaries:

| Piece | What it does |
|---|---|
| `InitialRolesManager` role `AiChatOwner` | a technical role meaning "this conversation, memory, document or file is yours"; nobody holds it globally |
| `<role-rules>` of `type="reference"` | derive it, per object, from `AgentSession#owner`, `UserMemory#owner`, `GeneratedDocument#owner` and `AgentFile#owner`. A session without an owner - of a run without an account - has no holder |
| `<security-config>` grants | `Read` and `Write` on a session, a memory, a document and a file |
| `<part>` grants | `owner` of a session, a memory, a document and a file is written by no role: it is what the role is derived from, so an agent acting for the owner cannot hand the object over to another account. `files`, `documents`, `screenshots` and `archivedPages` of a session are written by no role, so that nobody takes an object they may only read into a conversation of their own and opens it to the readers of that conversation. The same holds for the runs and the plan of a session (`executions`, `tasks`) and the questions and turns of a run (`interactions`, `turns`), which would take their rights from the other conversation. On a file, `expiresAt` is written by no role either, so that the agent cannot extend its time; `uploadSecretHash` and `uploadExpiresAt` are neither read nor written by any role |
| `<access-parent>` `<target>` | a run (`AgentExecution#session`) and a plan item (`AgentTask#session`) decide through their session, a question (`InteractionRequest#execution`) and a turn (`Turn#execution`) through its run. A file (`AgentFile`), a document (`GeneratedDocument`) and an archived page (`ArchivedPage`) decide for `Read` through the conversations they belong to as well (`<referer>` of the reference of `AgentSession`), next to their own owner |

`tl-ai-a2a` delegates its records the same way (`tl-ai-a2a.conf.config.xml`): a served A2A context (`tl.ai.a2a:ServedContext#session`) decides through its session, a served task (`tl.ai.a2a:ServedTask#context`) through its context. The subject a context names grants nothing.

`Create` and `Delete` of a session or a memory are granted to nobody: sessions and memories are created and deleted by the `AgentExecutionStore`, which writes in a system context, after the caller checked `Write`. A memory decides through its own owner and not through its session, since the session reference is optional and a memory outlives its conversation. Administrators and system contexts bypass the check as everywhere. `TestChatSessionAccessPolicy` pins the policy against the shipped configuration.

The attribute `tl.ai.execution:AgentSession#conversationPrompt`, the system prompt [fixed for the conversation](doc:ai/environment#the-prompt-is-fixed-for-a-conversation), has `<part>` grants of its own that name no role: only administrators read it. It holds the instructions of the agent and what the owner told it about themselves, so no right on the session opens it.

**The chat decides through these rights alone.** There is no check of the owner in Java: every access to a session asks `ModelAccessRights.isAllowed` for the acting account.

| Right on `tl.ai.execution:AgentSession` | What it allows |
|---|---|
| `Read` | open the session in a `<chat-conversation>` and see its history, the history of its subagents and its run state; read the files of its messages, its documents, its screenshots and the archived copies of the web pages it read; take it over from the element's `input` channel; follow a running run live |
| `Write` | send, edit and resend, regenerate, rate, answer approvals and questions, stop a run, change the approval mode, attach files, improve a prompt, rename (`aiSessionRename`), delete (`aiSessionDelete`), mark as seen, and every other change of the session's data |

`Write` on a `tl.ai.execution:UserMemory` is what `aiMemoryDelete` asks for. The shipped policy gives both rights to the owner only, so without further configuration a chat is its owner's. A session somebody may read but not write shows no input line.

The TL-Script functions that take a run handle (`aiAgentRunStatus`, `aiAgentRunResult`, `aiAgentRunError`, `aiAgentRunTranscript` and `aiAgentRunCancel`) obey the same policy. A script that applies the access rights of the acting account reads a value of a run with `Read` on the attribute that holds it (`status`, `response`, `errorMessage`, and for the transcript `transcriptHtml`, which shows the same turns, as `$run.get(...)` does) and stops a run with `Write` on its attribute `cancelRequested`. Without a `<part>` grant on the attribute, the right on the run decides, which a run takes from its session; a queued session without a run is checked as a whole. So the owner of a run and an administrator read and stop it; a restricted account, which may only read, cannot stop even its own run, since a stop needs `Write`. Every other account gets the answer of an unknown handle (`null`, `false`) and no message, since a message would tell which runs exist; the log records each stop and, at `DEBUG`, each denial ([audit](doc:ai/security/output-guard-and-audit#audit)). An administrator is an account with the administrator flag; a role with the operation `Administration` is not one. To let a role stop the runs of other accounts, grant it `Write` on `tl.ai.execution:AgentSession` (this also gives the role the other changes of these sessions that `Write` allows, see the table above, e.g. sending into them, renaming and deleting them, but not reading them), or call the function from a script without access checks (a scheduler task, a privileged function), which reads and stops every run. `TestRunHandleAccessPolicy` pins this.

**Letting further accounts read a conversation.** Which roles read or write a session is the application's decision, made with its usual means: a grant of its own on `tl.ai.execution:AgentSession` for a role of its own, and a role rule that brings that role to the session. A session points at what it is about through `tl.ai.execution:AgentSession#subject`, so the rule typically starts there. Only a chat session has a subject: the session of a script, a scheduled task or an A2A call has none ([the subject of a run](#the-subject-of-a-run)), so such a rule opens no transcript of these runs. Example: the members of a workspace (role `my.module.Member` on a `my.module:Workspace`) read the conversations about it, without writing into them:

```xml
<config service-class="com.top_logic.base.services.InitialRolesManager">
	<instance>
		<roles>
			<role name="my.module.ChatReader"/>
		</roles>
	</instance>
</config>

<config service-class="com.top_logic.tool.boundsec.manager.AccessManager">
	<instance>
		<role-rules>
			<rules>
				<!-- Who is a member of the workspace a conversation is about reads that conversation. -->
				<inheritance-rule id="my.module.ChatReader.subject"
					meta-element="tl.ai.execution:AgentSession"
					role="my.module.ChatReader"
					source-meta-element="my.module:Workspace"
					source-role="my.module.Member"
				>
					<path>
						<step attribute="tl.ai.execution:AgentSession#subject"/>
					</path>
				</inheritance-rule>
			</rules>
		</role-rules>
	</instance>
</config>

<config service-class="com.top_logic.model.security.SecurityConfigurationService">
	<instance>
		<security-config>
			<class name="tl.ai.execution:AgentSession">
				<grant operation="Read" roles="my.module.ChatReader"/>
			</class>
		</security-config>
	</instance>
</config>
```

The grant adds to the owner's grants of the shipped policy, so the owner keeps reading and writing every session, and a session about another object, or about nothing, stays its owner's. Granting `Write` to such a role as well lets its holders write into the conversation; a run they start belongs to them. Whether a conversation that may be written is offered for writing at all - e.g. not for a closed workspace - is no question of rights: the `writable` function of `<chat-conversation>` decides it, together with `Write`. The same function decides whether an account may begin a new conversation about an object, before its session exists ([the chat UI](doc:ai/chat-ui#who-may-write-a-conversation)).

### Keeping a type for its owner

An application that opens conversations to further readers, but keeps e.g. the documents for the owner, replaces the shipped access parent of the type:

```xml
<config service-class="com.top_logic.model.security.SecurityConfigurationService">
	<instance>
		<security-config>
			<class name="tl.ai.execution:GeneratedDocument">
				<access-parent>
					<self config:override="true"/>
				</access-parent>
			</class>
		</security-config>
	</instance>
</config>
```

The root element of the file declares `xmlns:config="http://www.top-logic.com/ns/config/6.0"`. `config:override="true"` is required: without it, the shipped access parent stays in effect and every reader of the conversation keeps reading the documents. The same works for `tl.ai.execution:AgentFile`, `tl.ai.execution:ArchivedPage` and `tl.ai.screenshots:Screenshot` (`TestChatSessionAccessPolicy`).

## The shipped access definition for stored agents and skills

Stored agents and skills (`tl.ai.core:Agent`, `tl.ai.core:Skill`) are under the model rights of the application, in addition to `<agent-access>`; an account that may not read one does not know it ([run access](doc:ai/security/run-access#stored-agents-and-skills-under-model-rights)). `tl-ai-core/src/main/webapp/WEB-INF/conf/tl-ai-core.agentSecurity.config.xml` gives the two base types their definition:

| Piece | What it does |
|---|---|
| `<security-parents>` rules to `SecurityStructure#ROOT`, not inherited | a role held on the security root is held on each stored agent and skill, so a grant of the application to such a role takes effect |
| `<security-config>` `Read` for `SecurityStructure.user`, not inherited | every member of the group `user` - every new account - sees the stored agents and skills, as before |
| `<part>` grants on `Agent#mcpServers` and `Agent#infrastructure` with no role | nobody but an administrator changes them: every run of an agent reaches the tools of its MCP servers, and the engine runs an infrastructure agent in its own code |

`Create`, `Write` and `Delete` of the two base types are granted to nobody. Who may create an agent where is a model right that each application writes into its own security configuration. Administrators and code in a system context bypass the check as everywhere.

Nothing is inherited, on purpose. **A specialization starts closed**: without rules of the application, nobody but an administrator reads it. **A specialization in a composition follows its container once the application says so**: with `<access-parent><container/></access-parent>` in its `<class>` entry ([access configuration](doc:access-configuration#access-parent-delegating-the-decision)), whoever reads the container reads its agents, and whoever writes the container creates, changes and deletes them. The `<part>` grants apply to the specializations as well; an application gives `Write` on the two attributes to another role with a `<grant>` of its own on the same `<part>`.

The `Read` grant makes the instructions of a stored agent (`systemPrompt`) and the text of a skill (`content`) readable for the group `user`, also with TL-Script and with a data tool of an agent. An application that hides them adds a `<part>` grant; a run of the agent still gets its instructions, since the engine reads them without the rights of the account, and the authoring tools of an agent hand out only the attributes its run may read:

```xml
<part name="tl.ai.core:Agent#systemPrompt">
	<grant operation="Read" roles="AgentEditor"/>
</part>
<part name="tl.ai.core:Skill#content">
	<grant operation="Read" roles="AgentEditor"/>
</part>
```

**Names are global.** `UniqueNameConstraint` refuses, at commit, a name that another stored record of the base type has (in any case of the letters, also a record the person may not read), and the name of a configured agent for a stored agent and of a configured skill for a stored skill, unless an administrator or a system context saves it. A record that already has the name of a configured one is refused at its next change by a person who is no administrator; rename it. A name that starts or ends with a blank is refused for everybody, administrators and system contexts too, so a record that already has such a name cannot be changed until it is renamed. The lookup by name (`AgentDefinitionQuery.findStoredAgent`, `findStoredSkill`) filters what the database finds with the same comparison, so that a collation that ignores accents or trailing blanks cannot make one record answer for another name.

### Recipe: the agents of a team

A specialization held in a composition of the team. No security rule is needed: the agents follow the team.

```xml
<class name="Team">
	<attributes>
		<reference name="agents" composite="true" multiple="true" kind="forwards" type="TeamAgent"/>
	</attributes>
</class>
<class name="TeamAgent">
	<generalizations>
		<generalization type="tl.ai.core:Agent"/>
	</generalizations>
</class>
```

A member of a team who may read the team sees, starts and delegates to its agents; a member who may write the team creates, changes and deletes them. Everybody else does not know them, and a person of another team who picks the same name is told that it is in use. The security test bed of `tl-ai-demo` does this with `pm:ProjectAgent` and `pm:ProjectSkill` ([test bed](doc:ai/security/test-bed)).

### Recipe: personal agents

A specialization with an owner, and a role that a rule derives from the owner, built like the access policy for conversations above:

```xml
<!-- my.module.model.xml -->
<class name="PersonalAgent">
	<generalizations>
		<generalization type="tl.ai.core:Agent"/>
	</generalizations>
	<attributes>
		<reference name="owner" kind="forwards" type="tl.accounts:Person"/>
	</attributes>
</class>

<!-- InitialRolesManager -->
<role name="AgentOwner"/>

<!-- AccessManager -->
<rule id="my.module.agent.owner" meta-element="my.module:PersonalAgent" role="AgentOwner" type="reference">
	<path>
		<step attribute="my.module:PersonalAgent#owner"/>
	</path>
</rule>

<!-- SecurityConfigurationService -->
<class name="my.module:PersonalAgent">
	<grant operation="Read" roles="AgentOwner"/>
	<grant operation="Write" roles="AgentOwner"/>
	<grant operation="Delete" roles="AgentOwner"/>
	<grant operation="Create" roles="SecurityStructure.user"/>
</class>
```

`Create` is checked on the security root for a type that no composition holds, where every member of the group `user` holds `SecurityStructure.user`. The view that creates the agent sets `owner` to the creating account. To share a personal agent with somebody, grant `Read` to a second role that a rule derives from a reference such as `sharedWith`.
