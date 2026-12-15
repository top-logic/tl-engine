---
description: Read before editing or checking the agent tool access policy in the running application - the service configuration of AiToolAccessService in both UIs (selection lists for groups, roles and tools, refusal of a policy that would stop the next start), the view Security of the React administration (Tool catalog, Effective rights) and the Agent security view of the classic one with the matrix editor Policy (the matrices Agents / Models / MCP servers / Capabilities, row states, ✓ / ✕ cells, Single tools, Group assignments, Apply writes WEB-INF/autoconf and needs a service restart).
order: 82
---

# The tool access policy in the administration

The [tool access policy](doc:ai/security/tool-access-configuration) is configuration, and it can be written in the running application in two places: the configuration of the service `AiToolAccessService` in the administration of both UIs, and the matrix in the *Agent security* view in the administration of the classic UI, which is the recommended one there. Both refuse a policy that would stop the next application start, and both store exactly the XML the configuration articles describe: a policy written by hand parses unchanged, and opening an editor and applying changes nothing.

## The service editor

*Administration → Development → Service Editor → AiToolAccessService* in the classic UI and *Administration → System → Services → AiToolAccessService* in the React UI render the stored format directly. The names a policy refers to are **selection lists**, not text fields:

| Field | In the editor |
|---|---|
| `<grant group="...">`, `<deny group="...">` | a list of the known groups, each with a tooltip saying what granting it lets an agent do |
| `<tool-groups><group name="...">` | the same list |
| `<role name="...">` | the roles of the application |
| `<grant tools="...">`, `<tool-groups><group tools="...">` | the registered tools and the tools only the clients of an endpoint use (`prepareUpload` of the [MCP endpoint](doc:ai/security/mcp-endpoint)), several selectable at once, each with the tool's own description as its tooltip |

The group list holds every group the framework ships, every group a tool of the application declares, and every group the policy in effect already defines - so an application's own group is selectable as soon as one of its tools declares it. A group that is in none of the three is the case the boot warning calls out, and it is nearly always a typo. The role and tool lists work the same way: what the application has, plus whatever the policy already names - so a policy can mention a role an aspect creates only when it is switched on, or a tool of an MCP server that is offline right now, without an open-and-save dropping the entry. What is written to the file is the technical name throughout; the labels exist only in the editor.

**Saving checks before it stores.** A policy the next application start would refuse is not stored; the message names every reason, with the sentence the start would log: a role that does not exist, a name the application does not have, an entry that names neither a group nor a tool, a missing limit for unattended runs. **Saving is not yet enforcing:** the running service applies the policy of its last start until it is restarted.

## Where the policy is explained

Two questions the stored format cannot answer have their own place in both UIs, computed by the same code (`com.top_logic.ai.core.security.report`):

| Question | React UI: *Administration > AI > Security* | Classic UI: *Administration > Access rights > Agent security* | Answers for |
|---|---|---|---|
| Which tools exist, what does each do, which group is it in, who reaches it? | tab *Tool catalog* | tab *Tool catalog* | the **saved** policy |
| What may this account's agent use, and which rule decided? | tab *Effective rights* | tab *Effective permissions* | the **running** service |

The React view only displays; its command *Edit policy* opens the configuration of the service. The classic view holds the [matrix editor](#policy) in a third tab, *Policy*. While the saved policy and the running one differ, both views say so.

## Tool catalog

One row per registered tool and per tool that only the clients of an endpoint use:

| Column | Answers |
|---|---|
| Tool | the qualified name - exactly what a `<grant tools="...">` writes and what a denial prints |
| Description | what the tool does, in one sentence written for an administrator, in the user's language. A tool nobody could describe - one of a connected MCP server, one authored in the running application - shows the text the *model* is given instead, marked *(Description for the model, EN)* |
| Group | the capability group, with its display name and its technical name; *NO GROUP* for a tool no grant can reach |
| Note | privileged / sends data outward / granted implicitly |
| Source of the group | whether the tool declared the group itself or a `<tool-groups>` entry assigned it - which explains why removing one entry de-classifies one tool and not the one next to it |
| Reachable for | the roles the policy configures that reach the tool, *Everyone (baseline)*, or *Nobody* |

Unclassified tools are sorted to the top, because that is the state an administrator has to act on. *Reachable for* never lists administrators - they reach every tool. Search, the group filter and "only unclassified" are the table's own column filters.

## Policy

The *Agent security* view of the classic UI has an editor made for this policy. Its tab *Policy* has four sub-tabs - **Agents**, **Models**, **MCP servers** and **Capabilities** - and each is one matrix: a row per role, a column per name, a cell for what that role says about that name. The rows are every role of the security structure plus every role the policy names; the columns are every name the application has plus every name the policy mentions. A role or a name the policy mentions and the application does not have is shown in red, because the next start would refuse it. The four sub-tabs edit one draft: *Apply*, *Discard*, *Undo* and *Redo* act on all four, whichever sub-tab they are clicked on.

| You decide | The tab shows | It stores |
|---|---|---|
| whether a run section names a role | the row state *Not named* / *Restricted* | no role entry, or `<role name="...">` |
| what a named role may use | a cell: empty, ✓ or ✕ | nothing, a grant, or a deny naming it |
| what a role says about a capability | a cell of the *Capabilities* matrix: empty, ✓ or ✕ | no entry, `<grant group="...">` or `<deny group="...">` |
| what a run section admits from a role it does not name | the dropdown in the header of the row-state column | `default="..."` of the section |
| single tools rather than a group | the *Single tools* column, which opens a dialog | `<grant tools="...">` / `<deny tools="...">` |
| what everybody gets | the first row of *Capabilities*: *Standard* / *Nothing* / *Own list*, and its cells | no `<baseline>`, `<baseline/>`, or `<baseline>` with entries |
| what an unattended run may reach | the second row: *Not stated* / *Everything the roles allow* / *Own list*, and its cells | no element, `all="true"`, or entries |
| which tools are in which group | *Group assignments*, below the *Capabilities* matrix | `<tool-groups>` |

**A row of a run section that is not named is locked.** Its cells show, greyed and hatched, what the section default gives the role (✓ for *all*, *A* for *assigned* / *agent*, empty for *none*), and a click does nothing - a first click would otherwise restrict the role to that one name without saying so. Setting the row to *Restricted* writes an empty role entry, which means "may use none", and makes its cells clickable. **Emptying the last cell keeps the row restricted**, so nothing ever widens by accident; only the row state returns a role to the section default.

**A click cycles between empty and ✓.** ✕ is a prohibition that beats every permission of every other role the account holds, so it is not one accidental click away: it is set and lifted through the cell's context menu or through *Edit selection …*, and a ✕ cell does not react to a click. A policy written by hand that names the same thing in both lists reads as ✕, because that is what it enforces.

The *Capabilities* matrix has no locked rows: an entry that grants and forbids nothing changes nothing, so the first mark gives a role its entry. Its row state *No entry* removes the role's entry with everything in it. `interaction` and `introspection` are not columns: they cannot be withheld by omission.

*Edit selection …* grants, forbids or clears chosen columns for every ticked role at once. It says before anything happens how many cells change, and a role the section does not name is either restricted first or skipped - whichever the dialog says.

*Show effective* puts on every cell what a run of that role *on its own* would do, computed from the draft: ⊘ where the run refuses what the cell or the default grants (an infrastructure agent, an agent whose own model or server the role may not use), and *A* where a model or server is reachable only because an agent the role may run uses it. The cell's tooltip gives the reason, and for an *A* the agents that use it. A role across all four dimensions at once, accounts that hold several roles, and the running service are what the [effective rights](#effective-rights) answer.

The role search and the row filter (only restricted, only not named) narrow the rows; a page shows 25 of them. The undo history lasts for the editing session and is forgotten by an apply, a discard or a restart.

Above the matrix, the tab lists what this policy does that its author probably did not mean - one sentence per combination, computed from the whole policy: `script` without `data.write` (and with it), `data.read` together with `egress`, `agent.authoring` at all, a role with data capabilities and no model access rights, a limit for unattended runs that carries `script`, and an entry for a role the framework only uses internally. These never block anything.

**Apply checks before it saves.** It refuses everything that would stop the next application start, with the sentence the start would log, and lists the reasons above the matrix: a role that does not exist, a name the application does not have, an entry that names neither a group nor a tool, and a missing limit for unattended runs. The service editor refuses the same policies with the same sentences when it saves. *Discard* throws the unsaved changes away.

**Applying is not yet enforcing.** A successful apply writes `WEB-INF/autoconf/com.top_logic.ai.core.security.AiToolAccessService.config.xml` and reloads the application configuration - the same file, in the same form, that the service editor writes. The running service applies the policy of its last start until it is restarted, so the tab shows a banner saying so and a *Restart the service now* button next to it.

**What is saved are the changes compared to the configuration files**, not a copy of the policy. Whatever was not changed in the application keeps following the files, also when they change later on:

- `<tool-access>`, `<tool-groups>` and the roles of `<agent-access>`, `<model-access>` and `<mcp-access>` are stored entry by entry. A role or group the application did not touch follows the files, and one added to a file later appears. A role or group removed in the application stays removed, also when a file still lists it.
- Within an entry, only the changed settings are stored. A single value - the `default` of a section, the `tools` of a `<group>` - is stored as a whole.
- The lists of `<grant>` and `<deny>` have no key to compare their entries by, so a changed list is stored as a whole: those of a role (its `<grants>` and its `<denies>` separately), of `<baseline>` and of `<background-allowlist>`. From then on, an entry added to or removed from that list in a file has no effect.

To follow the files again in everything, remove the configuration stored in the application: in the service configuration of `AiToolAccessService`, or by deleting the written file.

**Group assignments** is the one place `<tool-groups>` is edited: one row per capability group, with the tools in it and a *Remove* action; *Add an assignment* starts another one. A group that already has a row is not offered to a second one. Removing the last tool of a row removes the row, because an entry naming no tool assigns nothing and would be refused. After an apply, the catalog's *Source of the group* reports the change. The basic permissions and the limit for unattended runs accept **single tools** next to whole capability groups, because the stored format uses the same `<grant>` entry there as in a role.

## Effective rights

The tab (*Effective permissions* in the classic UI) answers the "why". Pick an account - or, hypothetically, a role the policy configures - and a run mode, and get the sections *agents*, *models* and *MCP servers* of the [run access](doc:ai/security/run-access) and one row per capability group, with the verdict, the number of tools behind it, and **the rule that decided together with the rule it overrode**:

```
Granted   Change data (data.write)      1    Grant of the role projectPartner
Denied    Change data (data.write)      1    Capped by the background allowlist.
                                             The role projectPartner grants it, but an
                                             unattended run may not.
```

The second line is the point of the view: the same row is denied in an unattended run, and the element to change is the `<background-allowlist>`, not the role. The same distinction is made for a `<deny>` (it names the grant it beat) and for an administrator account (it names what the bypass covered up, so that "everything allowed" is not misread as "my policy works"). Expanding a row lists the tools of the group with their own verdicts, so a per-tool grant or deny is visible where it applies. Tools in no group sit at the end, because no capability grant can reach them. Tools that only the clients of an endpoint use, such as `prepareUpload`, are not listed here, because no agent has them; the tool catalog says which roles reach them.

Under the table: the sentence that this view is the *tool* layer only, what an unattended run is, and - for the roles shown - the two cross-layer warnings that otherwise only appear in the boot log (a role with data capabilities and no model access rights; a role granted tools that no role rule can produce on the security root). Everything shown is computed by the same code the enforcement path runs, so the view cannot claim an access a real run would be refused. What it does not show is which *data* an allowed call then sees.
