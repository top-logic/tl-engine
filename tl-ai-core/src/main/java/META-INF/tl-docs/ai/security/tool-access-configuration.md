---
description: Read before granting roles agent tools - the administrator's guide to the <tool-access> policy of AiToolAccessService (the short version, what each tool group lets an agent do, the rules: deny wins, roles matched on the security root, ungrouped tools denied, what all users may use, the <background-allowlist> for unattended runs, MCP and A2A clients bounded by the tool groups of their credential instead), how a group is shown to people and which tools it takes in (<tool-groups> entries with label, description, preselected, tools, servers), how a module or an MCP server contributes its own entries and an application takes one back (config:operation="remove", config:override), and what it does not decide (<security-config>, approval).
order: 80
---

# Tool access configuration

## The short version

```xml
<config service-class="com.top_logic.ai.core.security.AiToolAccessService">
    <instance>
        <tool-access>
            <role name="YourRole">
                <grants>
                    <groups>
                        <group name="model.read"/>
                        <group name="data.read"/>
                    </groups>
                </grants>
            </role>
        </tool-access>
        <background-allowlist>
            <groups>
                <group name="model.read"/>
                <group name="data.read"/>
            </groups>
        </background-allowlist>
    </instance>
</config>
```

Put it in any application configuration file (an aspect, or `WEB-INF/conf/<app>.config.xml`). `YourRole` must be a role that exists - a name that does not is a **boot error**, deliberately, so that a typo cannot silently hand out nothing. A policy that names a role also declares what unattended runs may reach (`<background-allowlist>`), or it does not boot either - see [capping unattended runs](doc:ai/security/tool-access-recipes#cap-what-an-unattended-run-can-do).

Or write it in the application. The policy is the configuration of the service `AiToolAccessService`, so the service configuration of the administration edits it, in the React UI under *System* → *Services* and in the classic UI in the service editor. The classic UI additionally has an editor made for this policy, the matrix in the *Policy* tab of the *Agent security* view. What a policy means - which roles reach a tool, what the agents of an account may use - shows the view *Security* in the section *AI* of the React administration. See [the administration of the policy](doc:ai/security/tool-access-editor). All of them store the same XML, and all of them refuse to save a policy that would stop the next start, naming every reason: a role, agent, model or MCP server that does not exist, an entry without a name or with several names, a missing `<background-allowlist>`.

**Without this block the agent can read, and change nothing.** The check is always applied - no setting turns it off - and it denies by default. `tl-ai-core` grants all users `model.read` and `data.read`, and `interaction` and `introspection` are always granted. So an application that configures nothing has a usable, read-only assistant that cannot change, script or send anything anywhere ([what all users may use](doc:ai/security/tool-access-recipes#what-all-users-may-use)).

**The same holds one layer down, and it is the mistake to expect.** The engine's `SecurityConfigurationService` is active in every TopLogic 8 application and starts with empty rights - deny-all for role-based accounts. So an application must ship a `<security-config>` as well, or its agent reads no business data at all. The [worked example](doc:ai/security/role-model-worked-example) builds both tables from scratch and walks four personas through them.

**Administrators bypass all of it**, so testing with an admin account proves nothing. Log in as a role-based account.

`interaction` and `introspection` need no grant: asking the user a question, loading a skill and delegating to a subagent are granted to every role implicitly, because an agent that cannot ask a question is broken; so is `listTools`, the agent saying which tools and skills it carries, because an agent that cannot answer that answers it by guessing. Use `<all-users>` only for *further* groups.

## What you are granting

A **tool group** is the unit you grant. Every tool declares which group it is in, so you administer twelve groups rather than eighty tools.

| Group | What it lets the agent do |
|---|---|
| `model.read` | Inspect the application model, layouts and configuration schemas. Read-only. |
| `data.read` | Read business data: browse instances, search, semantic search, and answer a question with one read-only query (`query`, `present`). |
| `data.write` | Change business data; always needs the user's approval as well. The object tools (`updateObject`, `createObject`, `deleteObject`), `editText`, and **making a change** with `changeData` - see the note under `script`. |
| `agent.meta` | Inspect which agents, skills and tools exist. Read-only. |
| `interaction` | Ask the user a question, load a skill, delegate to a subagent. |
| `introspection` | `listTools`: which tools and skills *this agent* carries, and which of them the acting account may use. Not what the application has elsewhere - that is `agent.meta`. |
| `workspace` | The user's own tasks and documents. |
| `feedback` | Search the issue tracker of the application, file issues and comment on them (module `tl-ai-feedback`). The user confirms every issue and comment. |
| `mail` | Search, read, write, sort and send the mails of the user, in the mailboxes at which the user signed in (module `tl-ai-mail`, and Gmail through its MCP server). Granted to all users by the module or the configuration that brings the mailboxes. The user confirms every mail `tl-ai-mail` sends. |
| `egress` | Send data out of the application: web fetch and search, the browser, remote MCP servers. |
| `script` | **Privileged.** Change data with one TL-Script (`changeData`). Alone it reaches only the dry run, which saves nothing: **making** the change requires `data.write` on top. |
| `model.structure` | **Privileged.** Change the model, its annotations and layouts. |
| `agent.authoring` | **Privileged.** Create and rewire agents, skills and tools. |

A **privileged** group is one whose holder can escalate their own rights. Nothing about granting it is technically special - nothing at all is reached implicitly - but it is the grant worth arguing about before writing it. `egress` is not privileged but deserves the same care: `webFetch` is a read-only tool and the best way to get data *out* of the application. *Where* an agent with `egress` may go is the [browsing policy](doc:ai/security/browsing-governance).

> **One rule depends on an argument, not on a tool.** `changeData` is in `script`, and every call of it that is not a dry run persists whatever the script changes. Such a call therefore requires `data.write` **in addition** to `script`; a dry run (`dryRun=true`) saves nothing and needs `script` alone. The decision is the one a `data.write` tool gets - `<denies>` first, then `<all-users>`, then the role grants, capped by the `<background-allowlist>` in an unattended run or by the credential of an MCP or A2A client, and bypassed by administrators - and the refusal is a normal tool error naming `data.write`, given before the user is asked to approve anything. Granting `script` alone lets an account try a change and never make one. Reading with the query language is not in `script` at all: `changeData` refuses a script that only reads, and `query` and `present` are in `data.read`.

## How a group is shown

Each group has an entry in `<tool-groups>` that gives it the name and the explanation a person reads, in the editor of the policy and when connecting an application - creating an access token or allowing an OAuth sign-in. `tl-ai-core` ships an entry for every group of the framework; an application changes a property by writing an entry of the same name, and adds entries for groups of its own:

```xml
<config service-class="com.top_logic.ai.core.security.AiToolAccessService">
    <instance>
        <tool-groups>
            <group name="data.write" preselected="true"/>
            <group name="orders.export">
                <tools>
                    <tool name="orders.exportCsv"/>
                    <tool name="orders.exportPdf"/>
                </tools>
                <label>
                    <en>Export orders</en>
                    <de>Aufträge exportieren</de>
                </label>
                <description>
                    <en>Export the orders the account may read as CSV or PDF.</en>
                    <de>Die Aufträge, die das Konto lesen darf, als CSV oder PDF exportieren.</de>
                </description>
            </group>
        </tool-groups>
    </instance>
</config>
```

- **`label`** names the group, **`description`** says what it lets a client do. Without a label the group is shown under its technical name.
- **`preselected="true"`** checks the group in advance where a person chooses what a connected application may use; as shipped, `model.read` and `data.read` are. It grants nothing by itself.
- **`tools`** assigns tools that do not state this group themselves, see [classifying tools](doc:ai/security/tool-access-recipes#classify-tools-that-cannot-declare-their-own-group). A group whose tools state it themselves needs an entry only for its presentation.
- **`servers`** assigns all tools of the named MCP servers, also the tools a server shows only after a person signed in. A tool that an entry names in `tools` belongs to that entry's group instead.

A person is offered only the groups their roles grant, and never `interaction` and `introspection`, which every run holds anyway.

## Several files, one policy

Each name is an entry of its own, so the files of all modules, of the aspects and of the application **add up**. A file states only what it contributes:

```xml
<config service-class="com.top_logic.ai.core.security.AiToolAccessService">
    <instance>
        <tool-groups>
            <group name="data.read">
                <servers>
                    <server name="orders"/>
                </servers>
            </group>
        </tool-groups>
        <all-users>
            <groups>
                <group name="orders.export"/>
            </groups>
        </all-users>
    </instance>
</config>
```

This file puts the tools of the MCP server `orders` into the group `data.read` and grants all users one group more. The label of `data.read`, the servers other files put there, and the other groups of all users stay. The order of the files does not matter, and an entry that several files name counts once.

> A module that contributes a grant gives it to every application that includes the module. Contribute the *assignment* of your tools to a group, and leave the grant to the application, unless the module makes no sense without it.

A later file - an aspect after the module, or the application - **takes one entry back** with `config:operation="remove"`, and starts a list anew with `config:override="true"`. Both need `xmlns:config="http://www.top-logic.com/ns/config/6.0"` on the root element:

```xml
<all-users>
    <groups>
        <group name="orders.export" config:operation="remove"/>
    </groups>
</all-users>
<background-allowlist config:override="true">
    <groups>
        <group name="model.read"/>
    </groups>
</background-allowlist>
```

- **`config:operation="remove"`** removes what an earlier file added. The file that removes must be read after the file that adds. A removal of an entry that no earlier file has does nothing, and the log says so: `Ignored removal of entry '...'`.
- **`config:override="true"`** drops everything earlier files put into the element, and what the element lists is all there is. `<all-users config:override="true"/>` grants all users nothing. Without `config:override`, an empty element changes nothing.
- An entry of `<denies>` in any file wins over a grant in any other.
- The same name twice in one list of one file is an error.

An element or attribute the policy does not know stops the start with a message that names it; the policy is never applied in part.

## The rules, in one place

- **Nothing is granted unless you grant it**, with two exceptions: `interaction` and `introspection` are always granted, and `tl-ai-core` grants all users `model.read` and `data.read`.
- **Several roles add up.** A user holding two roles gets the union of their grants.
- **An entry in `<denies>` always wins**, over any grant, including one from the user's other roles and including `<all-users>`. That is how one capability is carved out of an otherwise broad grant without re-listing everything.
- **A tool in no group is denied to everyone** unless an entry in `<tools>` of a grant names it. This is what happens to a remote MCP tool, a TL-Script tool, or a tool whose author forgot to classify it - see [classifying tools](doc:ai/security/tool-access-recipes#classify-tools-that-cannot-declare-their-own-group).
- **Nothing is reached by a pattern.** Groups and tools are named one at a time, so a tool that appears after the policy was written is denied until it is named. Fail-closed, on purpose. The one exception is an MCP server named in `servers`: its new tools join the group of the server.
- **`script` does not include writing.** Making a change with `changeData` costs `data.write` as well; an entry in `<tools>` naming the tool does not substitute for it.
- **Roles are matched on the security root, and nowhere else.** A tool call has no object yet when this check runs, so "which roles does this account hold" is asked of the application's security root. A role that the application's role rules only ever produce **on business objects** matches no entry here, however correctly it is spelled: it governs model access and not tool access. A role has to be assigned twice to do both jobs - once on the root (a `<singleton-rule>` naming a group), once on the objects it should scope. The boot log warns about a role granted tools that no rule can produce on the root.
- **Administrators bypass all of it**, exactly as they bypass the model access rights.
- **Unattended runs are additionally capped** by `<background-allowlist>`, which must be declared explicitly as soon as any role is listed. It bounds the runs the application starts itself - a scheduled `AgentTask`, `aiAgentChatAsync`, a detached subagent, a script - and not an MCP or A2A client.
- **An MCP or A2A client is bounded by its credential.** The MCP endpoint (`/mcp/*`) is off by default and serves nothing until the application configures an authentication. A request that authenticates acts as the account its credential names, and its tool calls are authorized by this policy exactly like a call from the chat - but there is no human on the request to answer an approval prompt, so the tool groups of the credential are its ceiling: those the person chose when creating the access token or on the consent page of the OAuth sign-in. A capability a role holds but the credential withholds is refused over MCP while it works in the chat. A credential an administrator bound to an account - an API key, an external OAuth bearer - names no groups and is bounded by the roles of that account alone. The endpoint's **resource** surface is not governed by this policy; what it discloses is decided by the caller's model access rights - see [the MCP endpoint](doc:ai/security/mcp-endpoint#what-a-client-may-do-the-tool-groups-of-its-credential). A request over A2A (`<agents>` of `A2AService`) has the same ceiling: the run can still ask the calling agent a question, but the calling agent approves no tool call.
- **Every agent run needs a logged-in account.** The chat and a TL-Script call both act as the logged-in account; a run that cannot name one is refused where it starts. An unattended entry point acts as a configured account - a real account holding real roles.

## What this does not decide

Tool access is one of two independent authorizations. It answers "may this account use this tool"; it says nothing about *which data* the tool may then touch - that is the engine's `<security-config>`. A role can hold the TL-Script tool and still be denied every object it asks for, and it can have broad data rights and no tool to reach them with. Configure both.

**Every per-type and per-object guarantee rests on `<security-config>`, not on this policy.** This check is structurally incapable of answering "which object": it runs before there is one. So a role granted `data.read` here and named in no `Read` grant there has read tools that see nothing - and because a refused read comes back *empty* rather than as an error, an agent acting for that account may report "there are no projects" instead of "you may not see them". The boot log warns about exactly that combination. What it cannot warn about is a **count** computed inside a script, which is not read-filtered.

**Approval** is a third, separate thing: a tool classified as changing shared data asks the user to confirm regardless of which role they hold. No role is pre-approved.

**An agent definition decides nothing about who may use it.** It decides which tools it *carries*, which model it is assigned and which MCP servers it declares; the checks above decide which of those the acting account may reach, and who may run the agent at all is [run access](doc:ai/security/run-access), keyed by role.

## Trying it out

The demo carries a working example behind one switch: uncomment `secdemo.config.xml` in `tl-ai-demo/src/main/webapp/WEB-INF/conf/metaConf.txt`. That brings two roles, four persona accounts holding them in different combinations, a `<tool-access>` granting the two roles different sets of capabilities, and three TL-Script tool factories - the tools of two of them named in `<tool-groups>`, the third deliberately not. [The test bed](doc:ai/security/test-bed) maps every behaviour of this layer to a persona, a thing to type and an expected result.

Further: [recipes and diagnosis](doc:ai/security/tool-access-recipes), [the administration of the policy](doc:ai/security/tool-access-editor), the precise [administration reference](doc:ai/security/administration#the-tool-access-policy).
