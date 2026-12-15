---
description: The view Security in the section AI of the administration - which tools the agents have and which roles reach them, what the agents of one account or role may use and which rule decided, and where the policy is edited.
order: 57
---

# Security

The view *Security* in the section *AI* of the [administration](doc:admin) answers two questions about the
[agents](doc:admin/ai-agents) of the application: which tools there are and who reaches them, and what the
agents of a certain account may use. It only displays; nothing can be changed here.

## Two layers

An agent works for an account and never gets more than this account is entitled to. Two separate settings
decide that:

- The *tool access policy* says which tools the agents of an account may call, and which agents, models and MCP
  servers the account may use. This is what the view shows.
- The *model access rights* say which data a tool then sees and changes. They apply to the agents exactly as
  they apply to the account itself, see [Access control](doc:admin/access-control).

Both have to agree. A role that may call the tools for reading data still reads nothing without a right to
read, and a right to read is of no use to an agent without a tool.

## Tool catalog

The tab lists every tool of the application. Tools are granted in groups: a role receives a *group* and with it
all tools of this group.

| Column | Meaning |
|--------|---------|
| *Group* | The group of the tool. A tool without a group is denied to everyone. |
| *Note* | What makes the group special: it can express any other capability, it sends data outward, or every account holds it. |
| *Source of the group* | Whether the tool brings its group along or the policy assigns it. |
| *Reachable for* | The roles that reach the tool. Administrators reach every tool and are not listed. |

Tools without a group come first and are highlighted. They cannot be used until the policy assigns them to a
group.

## Effective rights

Choose an account or a role, and the mode:

- *interactive* is a run with a user who can answer a question of the agent.
- *background* is a run nobody attends. The background allowlist of the policy limits it in addition.

The table then shows what the agents may use: first the agents, models and MCP servers, then the groups with
their tools. *Deciding rule* names the rule that decided. If another rule said something different, it is named
as well, such as a grant of a role that the background allowlist overrides.

The notes below the table belong to the selection. A warning points out, for example, that a role may call
tools for data without having any right to data.

For an administrator the table says nothing about the policy, because administrators are not limited by it.
Choose an account without administrator rights to check the policy.

## Changing the policy

The policy is part of the configuration of the service that applies it. *Edit policy* opens this service in
the [services administration](doc:admin/system/services).

A changed policy takes effect when the service is restarted. Until then the view says that a saved policy is
not yet in effect: the tool catalog already shows the saved policy, the effective rights still show the one in
effect.

A policy the service could not start with is refused when it is saved, with the reason.
