---
description: Read before extending or changing the AI administration of the React UI, or when looking for a screen of it - the section AI of the administration (admin.view.xml of tl-ai-core) with its views Agents, Skills, Activity, Security, AI models and A2A, the ids a same-path overlay addresses (ai-views, ai-activity-views, ai-security-views, ai-activity-figures, ai-activity-usage, the table of usage-table.view.xml, the groups of agent-form.view.xml), an example overlay adding a view and a field, the TL-Script functions behind the views (aiActivity..., aiToolAccess...), and what the classic UI shows instead.
order: 75
---

# The AI administration

Everything an administrator looks at around the agents of an application is one section of the React administration, *Administration > AI* (German: *KI*). `tl-ai-core` contributes it with a same-path overlay of `admin/admin.view.xml`, so it is there in every React application with agents.

| View | Shows | View file (below `WEB-INF/views/`) |
|---|---|---|
| *Agents* | the stored agents (`tl.ai.core:Agent`): create, edit, delete | `tl-ai-core/admin/agents.view.xml` |
| *Skills* | the stored skills (`tl.ai.core:Skill`): create, edit, delete | `tl-ai-core/admin/skills.view.xml` |
| *Activity* | what the agents do and did in a period: *Overview*, *Sessions*, *Runs*, *Questions*, *Consumption*, *Consumption by month* ([recorded conversations](doc:ai/recorded-conversations#in-the-administration)) | `tl-ai-core/admin/activity/activity.view.xml` |
| *Security* | the *Tool catalog* and the *Effective rights* of an account or role ([the administration of the tool access policy](doc:ai/security/tool-access-editor)) | `tl-ai-core/admin/security/security.view.xml` |
| *AI models* | the models of the configured providers with limits, prices and capabilities | `tl-ai-core/admin/model-catalog.view.xml` |
| *A2A* | the conversations with agents of other applications, contributed by `tl-ai-a2a` ([A2A](doc:ai/protocols#a2a)) | `tl-ai-a2a/admin/a2a.view.xml` |

The section and each of its views check the operation `Administration` on the security root, see [access control of views](doc:view-layer/access-control). Agents and skills configured in the XML files of the application are not listed: they belong to the configuration of their service, like the tool access policy, the providers and the limits, and are edited under *System > Services*.

The sign-ins of the persons at MCP servers are not in this section but under *Administration > Access control > Service sign-ins*, with those at every other service ([administration](doc:credentials/service-sign-in#administration)).

Each view has a help page (`WEB-INF/help/{en,de}/admin/ai-*.md`), which explains it to the administrator.

## Extending it

An application extends a view with a same-path overlay that addresses an element by its id ([overlays](doc:view-layer/overlays)). The comment at the top of each view file names its ids. The places made for additions:

| Overlay of | Id | To add |
|---|---|---|
| `admin/admin.view.xml` | `ai-views` (tab bar) | a view of the section; the shipped tabs are `agents`, `skills`, `activity`, `security`, `model-catalog` and, with `tl-ai-a2a`, `a2a` |
| `tl-ai-core/admin/activity/activity.view.xml` | `ai-activity-views` (tab bar), `period` (row of inputs) | a tab of the activity; its view takes the selected period from the channel `period` |
| `tl-ai-core/admin/activity/overview/figures.view.xml` | `ai-activity-figures` (dashboard) | a tile of the overview |
| `tl-ai-core/admin/activity/usage.view.xml` | `ai-activity-usage` (dashboard) | a chart of the consumption |
| `tl-ai-core/admin/activity/usage-table.view.xml` | `panel`, `table` | a column of the consumption by month |
| `tl-ai-core/admin/security/security.view.xml` | `ai-security-views` (tab bar) | a tab of the security view |
| `tl-ai-core/admin/agent-form.view.xml`, `skill-form.view.xml` | `general`, `instructions`, `capabilities` (groups) | a field, in the detail and in the create dialog at once |
| `agents.view.xml`, `skills.view.xml`, `activity/sessions.view.xml`, `activity/runs.view.xml`, `activity/requests.view.xml` in `tl-ai-core/admin/` | `main`, `list-panel`, `table`, `detail-panel`, `form` | a column of the table, a command of the list (the shipped ones have names) |

The example adds a view with the turns the users rated down, at the place behind *Activity*. `WEB-INF/views/admin/admin.view.xml` of the application:

```xml
<view xmlns:config="http://www.top-logic.com/ns/config/6.0">
	<tab-bar config:ref="ai-views">
		<tabs>
			<tab id="ratings"
				config:operation="add"
				config:position="after"
				config:reference="activity"
			>
				<label>
					<en>Ratings</en>
					<de>Bewertungen</de>
				</label>
				<access-control operation="Administration"/>
				<view-ref view="my-app/admin/ratings.view.xml"/>
			</tab>
		</tabs>
	</tab-bar>
</view>
```

`WEB-INF/views/my-app/admin/ratings.view.xml`:

```xml
<view>
	<panel>
		<title>
			<en>Answers rated down</en>
			<de>Schlecht bewertete Antworten</de>
		</title>
		<table
			observed-types="tl.ai.execution:Turn"
			types="tl.ai.execution:Turn"
		>
			<columns>
				<column attribute="ratedAt" sort="DESC"/>
				<column attribute="question"/>
				<column attribute="answer"/>
				<column attribute="ratingNote"/>
			</columns>
			<rows><![CDATA[all(`tl.ai.execution:Turn`).filter(t -> $t.get(`tl.ai.execution:Turn#rating`) == `tl.ai.execution:TurnRating#DOWN`)]]></rows>
		</table>
	</panel>
</view>
```

A specialization of `tl.ai.core:Agent` or `tl.ai.core:Skill` needs no overlay to appear: the tables list the objects of all specializations, *New* offers those the account may create, and the form is the one the `<form-view>` annotation of the specialization names. How an application defines one is described in [the shipped access definition for stored agents and skills](doc:ai/security/administration#the-shipped-access-definition-for-stored-agents-and-skills).

## The functions behind the views

The views compute nothing themselves. What they show comes from TL-Script functions of `tl-ai-core`, which an application can call in views of its own:

- `aiActivity...` (`AgentActivityFunctions`, `ActivityPeriodFunctions`, package `com.top_logic.ai.core.activity`): runs, sessions, questions, the consumption, figures and charts of a period, and the request to cancel a run, see [evaluating runs](doc:ai/recorded-conversations#evaluating-runs).
- `aiToolAccess...` (`ToolAccessReportFunctions`, package `com.top_logic.ai.core.security.report`): the rows of the tool catalog (`aiToolAccessCatalog()`) and the report on an account or role in a run mode (`aiToolAccessReport($subject, $mode)`).

## The classic UI

In an application with the classic UI, `tl-ai-classic` contributes the corresponding components to the classic administration: the editor of agents and skills, the agent activity monitor, and the *Agent security* view. Monitor and security view call the same functions as the React views, so both UIs show the same numbers. The *Agent security* view additionally holds [the matrix editor of the tool access policy](doc:ai/security/tool-access-editor#policy).
