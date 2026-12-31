---
description: Read when writing a concrete agent tool access policy or diagnosing a denial - recipes for <tool-access> (read-only and write roles, a prohibition in <denies>, single tools), <all-users> and what it holds as delivered, <tool-groups> for MCP and TL-Script tools, the <background-allowlist> for unattended runs and detached subagents (not for MCP and A2A clients), and reading the ToolAuthorization WARN lines and the boot line of AiToolAccessService.
order: 81
---

# Tool access recipes

## Give one role read-only access, another the write tools

```xml
<tool-access>
    <role name="Clerk">
        <grants>
            <groups>
                <group name="model.read"/>
                <group name="data.read"/>
                <group name="agent.meta"/>
            </groups>
        </grants>
    </role>
    <role name="Manager">
        <grants>
            <groups>
                <group name="model.read"/>
                <group name="data.read"/>
                <group name="data.write"/>
                <group name="workspace"/>
            </groups>
        </grants>
    </role>
</tool-access>
```

## Take one capability away from a role that otherwise has a lot

```xml
<role name="Contractor">
    <grants>
        <groups>
            <group name="model.read"/>
            <group name="data.read"/>
        </groups>
    </grants>
    <denies>
        <groups>
            <group name="egress"/>
        </groups>
    </denies>
</role>
```

A prohibition is worth writing even where deny-by-default already covers it: it survives somebody later granting the group to another role the same person holds.

## Grant single tools rather than a whole group

```xml
<grants>
    <tools>
        <tool name="task-tools.createTask"/>
        <tool name="task-tools.listTasks"/>
    </tools>
</grants>
```

Use the `{factory}.{tool}` name from the application configuration - the same name an agent definition lists. Each entry names one tool; in the editor it is a selection list of the registered ones. There is **no pattern syntax**: a name matches that tool and nothing that merely starts like it. `<groups>` and `<tools>` can stand next to each other in `<grants>`, `<denies>`, `<all-users>` and `<background-allowlist>`. An entry without a name, or with several names separated by commas, is a **boot error** - it would otherwise look like it grants something and not.

## Grant a capability to every account

```xml
<all-users>
    <groups>
        <group name="workspace"/>
    </groups>
</all-users>
```

`<all-users>` is added to every account's grants, whatever roles it holds. `interaction` and `introspection` are always granted and need no entry; writing either anyway is legal and changes nothing. A prohibition of a role still wins over `<all-users>`, the two groups that are always granted included.

### What all users may use

**`tl-ai-core` delivers `<all-users>` with `model.read` and `data.read`.** These two entries exist so that an application which has configured nothing has a usable agent instead of one that can only ask questions. It is read-only on purpose: `data.write`, `model.structure`, `agent.authoring`, `agent.meta` and `workspace` all change something; `egress` sends data out of the application; and `script` reaches every type and can persist a write through its own argument. None of them is in it.

An application **adds** to them, or takes them back:

| What you write | What every account gets |
|---|---|
| nothing, or `<all-users/>` | `model.read` + `data.read`, as delivered |
| `<all-users>` with entries | `model.read` + `data.read` **and** what is listed |
| an entry `<group name="data.read" config:operation="remove"/>` | what is delivered without this group |
| `<all-users config:override="true"/>` | nothing beyond `interaction` and `introspection` |
| `<all-users config:override="true">` with entries | exactly what is listed |

> **What the delivered `data.read` rests on, and where that stops.** A `data.read` for everyone is safe because the second layer - the account's model access rights - decides per object what is actually visible, and the data tools honour it with the rules of the engine's [Discover right](doc:access-discover-spec): `listInstances` lists and counts only the instances the account may discover; `getInstance` omits an attribute the account may not read, shows an object it may not discover as the placeholder `{"_hidden": true}` in a reference, and answers for such an object itself exactly as for one that does not exist; and a TL-Script result carries no identifier and no label of an object the account may not discover **that is still an object when the result is rendered**. An application that has written no `<security-config>` has denied everything, so its agent reads nothing.
>
> ⚠️ **A count and a label are bounded by the Discover right, not by the output filter.** ``all(`myapp:Contract`).size()`` is a **number**, so per-object filtering cannot narrow it; ``toString($contract)`` and ``"" + $contract`` are **strings** whose coercion resolves the object's label through the engine's `MetaLabelProvider`, which is not access-checked. What they disclose is bounded earlier: the script runs secured, so `all(...)` and every other object source deliver only the contracts the account may *discover* - and an account may discover an object it holds any right on, even without the Read right. **Do not encode confidential information in the names of objects**; a secret belongs in an attribute with its own `<part>` grant. Filtering *inside* the script with ``all(...).filter(x -> $x.canRead())`` narrows further to what the account may read. See [what labels are](doc:ai/security/data-authorization#what-labels-are).

## Classify tools that cannot declare their own group

Remote MCP tools and TL-Script tools authored in the running application have no annotation to carry a group, so they arrive ungrouped and denied. Put them in a group here - an entry here also *overrides* a group a tool declared, which is how a tool its author did not classify as `egress` is moved there:

```xml
<tool-groups>
    <group name="egress">
        <tools>
            <tool name="mcp__jira__createIssue"/>
            <tool name="mcp__jira__addComment"/>
        </tools>
    </group>
    <group name="data.read">
        <tools>
            <tool name="reporting.listOpenTickets"/>
            <tool name="reporting.countOverdue"/>
        </tools>
    </group>
    <group name="data.write">
        <servers>
            <server name="tickets"/>
        </servers>
    </group>
</tool-groups>
```

A name matches **any** of a tool's names - the bare name the model calls, the `{factory}.{tool}` name written in configuration, and the provider-safe `factory__tool` form. A TL-Script tool is referenced as `{factory}.{name}`. There is deliberately no way for a tool to declare its own group in its configuration, and no way to say "everything from this factory": a tool that appears later - one a `createScriptTool` call adds - is denied until it is named ([why](doc:ai/security/tool-authorization#why-a-tool-cannot-choose-its-own-group)).

`servers` is the one entry for many tools: all tools of the named MCP server belong to the group, also those a server lists only after a person signed in, and those it adds later. Use it for a server whose tools all cost the same capability, and pick the group for the strongest tool of the server. A tool named in `tools` of an entry belongs to that entry's group instead, so one tool can be moved out of the group of its server. A tool or a server that several files put into a group is listed once, and a file adds its own without repeating the others ([several files, one policy](doc:ai/security/tool-access-configuration#several-files-one-policy)).

An ungrouped tool is also invisible to the agents whose skills reference it: a skill none of whose tools the acting user may use is not offered at all, and the drop is logged at INFO with the skill name and the reason. Classifying the tool brings the skill back.

## Cap what an unattended run can do

A background run - a scheduler job, `aiAgentChatAsync`, a detached subagent - has no human to answer an approval prompt, so every tool call self-approves. Approval is the control that makes a write tool safe, so a run that has lost it should not reach one:

```xml
<background-allowlist>
    <groups>
        <group name="model.read"/>
        <group name="data.read"/>
        <group name="agent.meta"/>
    </groups>
</background-allowlist>
```

The element is a sibling of `<tool-access>` in the policy, and the entries of several files add up. It is a **ceiling**, not a grant: a background run gets the intersection of the user's role grants and this list. It applies to administrators too, because the missing approval prompt is the reason for it, not the user's authority.

**A detached subagent is a background run.** `spawn_subagent` hands the calling agent a handle, the chat turn ends, and the subagent works on with nobody watching it - so this list caps it as well. A subagent may therefore not be able to do what the same agent does when talked to directly in the chat. The drop is logged at INFO with the subagent's id and the capabilities it lost, and the subagent's own prompt says which ones and that the reason is the allowlist rather than the account's roles. For subagents that write, put the capability on this list. A *synchronous* delegation is unaffected - it finishes inside the turn being watched.

**An MCP or A2A client is bounded by its credential, not by this list.** It has no approval prompt either, but the person who connected it chose the tool groups it may use - when creating the access token or on the consent page of the OAuth sign-in - and that choice is its ceiling ([what a client may do](doc:ai/security/mcp-endpoint#what-a-client-may-do-the-tool-groups-of-its-credential)). A client with an API key or an external bearer token is bounded by the roles of its account alone. `allow-writes="true"` of a served A2A agent opens a write tool only within the credential's groups; a served agent that calls other agents (`a2a.askAgent`) needs `egress` in the credential.

**`script` on this list does not admit writes.** Making a change with `changeData` needs `data.write`, and the ceiling applies to that capability exactly as to a tool - so a list carrying `script` without `data.write` lets an unattended run *try* a change in a dry run and refuses to let it persist, administrators included.

**The allowlist has to be declared.** As soon as `<tool-access>` names a role, a policy with no `<background-allowlist>` element is a configuration error and the application refuses to start - and neither the policy editor nor the service configuration saves it. The log of the refused start says:

```
No limit is stated for runs where nobody can confirm a call. A policy that names roles has to
state one. Write <background-allowlist> with the groups such runs may use, or
<background-allowlist/> to forbid them every tool, or <background-allowlist all="true"/> to
accept unattended runs bounded only by the acting user's grants.
```

A policy with no `<tool-access>` entries at all boots without one: every run of such an application reaches only what all users may use. The allowlist is the *only* thing standing in for the approval prompt an unattended run cannot show, so its absent state must not be the permissive one - and silence is not read as a decision in either direction:

| Declaration | Meaning |
|---|---|
| `<background-allowlist>` with entries | Unattended runs reach the intersection of the user's grants and these capabilities. The normal choice. |
| `<background-allowlist/>` | Unattended runs reach **nothing** beyond the always-granted `interaction` and `introspection`, as long as no other file adds an entry; `config:override="true"` drops those of earlier files. The strictest choice, and correct for an application that runs no schedulers, uses no `aiAgentChatAsync` and spawns no detached subagents; MCP and A2A clients are not affected. |
| `<background-allowlist all="true"/>` | Unattended runs are bounded only by the acting user's grants. The explicit opt-out - it gives up the compensating control, so it has to be said out loud. |

## Why can this account not use this tool?

Every denial is logged at `WARN` under `com.top_logic.ai.core.security.ToolAuthorization`, naming the tool, its group, the account, the roles that account holds, and the rule that decided:

```
WARN com.top_logic.ai.core.security.ToolAuthorization - Tool access denied:
tool='secdemo-editing.addTicket' group=data.write user=ben
roles=[SecurityStructure.user, ticketReader]
reason=Permission denied: tool 'secdemo-editing.addTicket' requires the
'data.write' capability, which none of your roles grants.
```

The agent gets the same sentence, so it can tell the user what is missing instead of failing opaquely. Neither the log nor the message ever contains data that was withheld - tool names, group names, operations and role names only. A refusal decided for a **capability** rather than for a tool - a change made with `changeData` - names the capability and the operation instead of a tool:

```
WARN com.top_logic.ai.core.security.ToolAuthorization - Tool access denied:
capability='data.write' user=ben roles=[SecurityStructure.user, ticketReader]
reason=Permission denied: changing data with changeData requires the
'data.write' capability, which none of your roles grants.
```

An agent whose whole skill was withheld says so too: the generated `### Available Skills` section of its system prompt is followed by the capabilities the acting account does *not* hold, among those the agent's own tools and its skills' tools need. Skills none of whose tools the account may use are left out of that catalog and out of `loadSkill`, and each omission is logged:

```
INFO ... AgentFactory - Agent 'TL_SingleAgent': skill 'tl-task-management' is not offered
to the current user - none of its 3 known tools is permitted; they require [workspace]
```

That prompt text is user experience, not a control ([capability notices](doc:ai/security/capability-notices)).

At boot the service states what it read:

```
INFO ... AiToolAccessService - Agent tool access: roles=2 baseline=[](+interaction+introspection) backgroundAllowlist=3
```

`baseline` lists the groups of `<all-users>` after all files are merged, plus the two groups that are always granted. An application that takes back what is delivered reads `baseline=[]`, one that configures nothing `baseline=[model.read, data.read]`. `roles=0` means the service read no grant table; if one was written and this is logged, the `<tool-access>` did not reach the service, and every account reaches only what all users may use.

**Or ask before it happens:** the [effective rights](doc:ai/security/tool-access-editor#effective-rights) (*Administration > AI > Security* in the React UI) answer the same question for any account, in either run mode, without waiting for a denial.

Two things to know when reading the roles in a denial:

- Roles are read **on the security root**, not on any business object: "may this account use the model editor at all" is a global question. Which *objects* it may then touch is the model-access layer.
- **Every account holds `SecurityStructure.user`** on the root in addition to its own roles, in every application with `tl-element`: that module ships the role, the group `user` that each new account joins, and the `<singleton-rule target="SecurityStructure#ROOT">` binding the two (`securityStructureGroups.config.xml`). A `<tool-access>` entry against it therefore grants every account. A policy row naming a role the application does not have refuses to boot (`AiToolAccessService.refusals()`).
