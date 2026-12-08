---
description: Read when an agent should see an object of a type as the application describes it rather than attribute by attribute - the model annotation <agent-representation> with its TL-Script functions full and brief (Markdown string or HTML fragment), the TL-Script functions agentRef and agentRepresentation, and the tools and MCP resources that use it (getInstance with raw, listInstances, index.search, index.similar, searchVectorIndex, the MCP resources toplogic://instance and the type instances, the model digest of tl-init).
order: 55
---

# Agent representation of a type

`getInstance` describes an object generically: every attribute the reader may read, a reference as the identity of the referenced object. For a type whose meaning lies in its linked objects - an event with its sessions, rooms and speakers - that is not enough. The agent needs several calls or an own `query` script to collect the linked objects, and the application's knowledge of which links matter gets lost on the way.

The annotation `<agent-representation>` states once, in the model, how an object of a type looks to a language model. The read tools of the engine use it where it is present.

## The annotation

```xml
<class name="Event">
	<annotations>
		<agent-representation>
			<full><![CDATA[e -> {{{<h2>{$e.label()}</h2>
<table>
<tr><th>Session</th><th>Room</th></tr>
{$e.get(`my.module:Event#sessions`).map(s -> {{{<tr><td>{agentRef($s)}</td><td>{agentRef($s.get(`my.module:Session#room`))}</td></tr>}}})}
</table>}}}]]></full>
			<brief><![CDATA[e -> $e.label() + " (" + $e.get(`my.module:Event#start`) + ")"]]></brief>
		</agent-representation>
	</annotations>
</class>
```

- `full` (mandatory) describes a single object completely. `brief` (optional) describes it in one line, for lists; without it, a list shows the label of the object.
- Each is a TL-Script function of the object, or the name of a Java class implementing `AgentRepresentation.Description`. It returns either a **string**, which is taken as Markdown, or an **HTML fragment** - typically an HTML literal with a table or a list - which the engine converts to Markdown. A value inserted into an HTML literal is escaped, so a table needs no escaping of its own: a `|` in a value stays a character of the cell.
- The annotation is inherited by the specializations of the type. A specialization with an annotation of its own replaces it completely, `brief` included.
- The annotation is the class `AgentRepresentation` of `tl-ai-core`; the model editor maintains it like every other type annotation.

The expressions are evaluated as the acting user - with the user's rights and in the user's language - and without modifications of the knowledge base. A failing expression is logged as a warning, and the tool falls back to its generic output. The result is model data like every tool answer: it is marked as data the model must not take instructions from.

**The representation describes the object, it is not a search.** It belongs to one object and shows what is needed to understand that object. A view that bundles many objects for one task - all open invoices of a customer, the agenda of a week - is a tool of the application or the start message of a chat, not a representation of a type.

## References to objects: `agentRef`

`agentRef(obj)` writes a reference to an object in the form in which the tools name objects: its label and its identifier, as the Markdown link `[label](tl:id)` - the citation syntax of the answers ([citations](doc:ai/memory-and-citations#citations)). The agent can pass the identifier to the next tool call, and the answer can cite the object.

- In an HTML literal the reference is a link that the conversion keeps; added to a string it is the Markdown link itself.
- An object the user may not read is masked: the reference shows the placeholder of a masked value, neither label nor identifier.
- A referenced object is put on the run's reading list, as an object shown by a read tool.
- `agentRef(null)` gives nothing, so an empty reference needs no condition.

## The same text elsewhere: `agentRepresentation`

`agentRepresentation(obj, level)` computes the representation in TL-Script, `level` being `"full"` (the default) or `"brief"`. It returns `null` for a type without the representation, for an object the user may not read and for a failing expression. With it, a start message of a chat (`chatStart`), a script tool or a prompt contribution describes an object exactly as the tools do.

## Who uses it

| Where | What |
|---|---|
| `getInstance` | `full` as `representation`, next to the identifier and the type, instead of the attributes and the metadata. `raw=true` gives the attributes instead, e.g. before `updateObject`. |
| `listInstances` | `brief` as `brief` of each entry, next to identifier, label and type. |
| `index.search`, `index.similar` | `brief` of each hit, in a line `Brief:` before the matched passage. |
| `searchVectorIndex` | `brief` as `brief` of each result. |
| MCP resource `toplogic://instance/{tid}` | as `getInstance`: `representation` instead of attributes and metadata. |
| MCP resource of the instances of a type | `briefs`: the `brief` of each listed instance by its identifier. |
| model digest (`outlineModel`, skill `tl-init`) | a closing section `Agent representations` naming the types with a representation, so the agent reads such an object with `getInstance` instead of collecting its linked objects. |

`query` and `present` do not use it: their results stay structured - identifiers and values - so the agent can compute with them.

## Example in the demo application

`tl-ai-demo` annotates `demo.events:Event`: `full` lists the status, the dates, venue, organizer and manager, the registrations and figures, the sessions as a table with format, start, duration, room and speakers, and the sponsors - every linked object with `agentRef`. `brief` is the name with status and start date.
