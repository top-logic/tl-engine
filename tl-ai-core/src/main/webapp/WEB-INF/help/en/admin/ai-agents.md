---
description: The view Agents in the section AI of the administration - creating, editing and deleting the agents stored in the application, with prompt, tools, MCP servers, skills and delegations.
order: 40
---

# Agents

The view *Agents* in the section *AI* of the [administration](doc:admin) holds the AI agents stored in
the application: the list on the left, the selected agent on the right. An agent is a job description
for a language model - who it is, what it may do, and whom it may ask for help. Unlike with human
colleagues, a change of the job description takes effect without a meeting.

The agents the application brings in its configuration are not listed here; they are edited with the
configuration of their service, see the [services](doc:admin/system/services).

## The list of agents

The table shows the name, the display name and the description of each agent. The column settings of
the table offer the other properties as columns, too. The filter bar above the table narrows the rows
down.

- *New* opens a dialog for another agent. Only the *Name* is mandatory. After *Create*, the created agent is
  selected. Where the application has agents of its own kinds, a menu first asks for the kind; it lists those
  you may create.
- *Delete* in the menu *More* deletes the selected agents, one or several at once, after a confirmation
  naming them. The checkboxes in front of the rows select several agents.

The form on the right shows an agent only while a single one is selected.

## Editing an agent

*Edit* in the title bar of the form opens the fields for input, *Save* stores them.

| Field | Meaning |
|-------|---------|
| *Name* | The identifier of the agent. It must be unique, must not start or end with a blank, and must not start with `TL_`, the prefix of the agents shipped with the platform. |
| *Display name* | What the agent is called in front of the user. Without one, the name is shown. |
| *Description* | What the agent does. Other agents read it when deciding whom to delegate to. |
| *Summary* | One line telling the user choosing an agent what this one is for. |
| *Infrastructure agent* | Marks an agent the application runs for the user. Such an agent is offered in no menu. |
| *System prompt* | The instructions sent to the language model at the start of every conversation. A placeholder in double braces that the application does not know is refused. |
| *Tools* | The tools the agent may use. |
| *MCP Servers* | The MCP servers whose tools the agent may use. |
| *Skills* | The [skills](doc:admin/ai-skills) the agent can load when it needs them. |
| *Delegations* | The agents this agent may hand tasks to. An infrastructure agent is not offered. |

An agent has no language model of its own: the models come from the configured providers, see
[AI models](doc:admin/ai-models).

## During development

While the application runs in development mode, the menu *More* offers two further commands for the
developers of the application:

- *Apply to development environment* writes all stored agents to the file `agents.objects.xml` in the source
  tree of the application. An agent that is part of another object of the application,
  a project for example, is not included.
- *Reset from development environment* replaces the agents by those of this file, after a confirmation.
  Changes made to these agents in the application are lost. An agent the file does not hold stays as it is.
