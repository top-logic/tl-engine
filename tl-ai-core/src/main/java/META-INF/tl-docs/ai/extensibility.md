---
description: Read before giving agents a new capability - a Java tool (@ToolMethod with mode and group, registered as a factory of ToolRegistryService), a TL-Script tool (createScriptTool, classified in <tool-groups>, a limit from the subject of the run with aiRunSubject()), an external MCP server or A2A agent, a skill, prompt contributors and agent definitions.
order: 50
---

# Extensibility

The agents' tools and behaviour are extended in several ways. A tool added for one form of use serves all of them - the chat, internal agents and, once published, the external clients.

## Java tools

A developer writes a method and annotates it; `AnnotatedTools` (in `tl-ai-tool-api`) turns it into a `Tool` with a JSON schema:

```java
@ToolMethod(description = "Files the current draft under the agent that produced it.",
    mode = ToolMode.DATA_WRITE, group = ToolGroups.DATA_WRITE)
public String fileDraft(ToolExecutionContext context, @P("The draft text to file") String text) {
    ...
}
```

The class is registered as a factory of `ToolRegistryService`, which names its tools `{factory}.{tool}`:

```xml
<factory name="drafts">
	<implementation class="com.top_logic.ai.tool.api.registry.ReflectiveToolFactory"
		tool-class="com.acme.ai.DraftTool"
	/>
</factory>
```

and an agent definition lists the tool it carries (`<tool name="drafts.fileDraft"/>`). Four declarations on `@ToolMethod` are security relevant, see [tool authorization](doc:ai/security/tool-authorization):

- `mode` - what a call changes (`READ`, `USER_SCOPED`, `DATA_WRITE`, `STRUCTURAL`, `EXTERNAL`); it decides about approval and the turn's transaction.
- `group` - the capability group an administrator grants. A tool without a group is denied to everyone.
- `confirmEveryCall` - `true` for a tool that sends something in the name of the user: a person confirms each call, and where nobody can, the tool is refused, see [tools that ask at every call](doc:ai/security/tool-authorization#tools-that-ask-at-every-call).
- `preview` - for such a tool, the name of a method with the same parameters that returns an `ApprovalPreview`: the texts and files the call sends, as the person sees them on the card. Needed where the arguments alone do not show it.
- `types` - optionally the model types the tool works on, see [declared types](doc:ai/security/declared-types).

A tool that only the clients of an endpoint of the application can use, and not its agents, is no factory of `<tool-factories>`. The endpoint creates it itself, and the module lists it in `<endpoint-tools>` of `ToolRegistryService`, so that the tool access policy can name it also while the endpoint is switched off:

```xml
<endpoint-tools>
	<factory class="com.top_logic.ai.tool.api.registry.ReflectiveToolFactory"
		tool-class="com.acme.ai.ClientOnlyTool"
	/>
</endpoint-tools>
```

A tool depends only on `tl-ai-tool-api`, so any module can contribute tools without depending on the agent engine. `tl-ai-tool-api/README.md` describes the rest of the contract: which run a call belongs to (`RunInfo`), how a tool says what it read for citations (`ReadSource`), how its answer is marked as untrusted data (`UntrustedEnvelope`, `AnswerMarking`), and the rule for tools that wait for other threads' commits. [Tools and skills](doc:ai/tools-and-skills) describes the dispatcher.

A parameter takes an object or a file by the identifier a tool result reports (`TypeName:id`); the framework resolves it with the read rights of the run before the method is called:

- A `TLObject` parameter (or one of its subtypes) receives the object.
- A `BinaryData` parameter receives a file with name, content type and content. The identifier names the object carrying the file: a `tl.ai.execution:AgentFile` (a file a user gave to the agent) or a `tl.ai.execution:GeneratedDocument` (its stored file, otherwise its export to the default format). The content never passes through the model.
- A `List` of either takes a JSON array of identifiers.

An object that does not exist, one the account may not read and, for a file parameter, one without a file are refused with the same message. Which objects carry a file is decided in one place, `ObjectFiles` (`com.top_logic.ai.core.document`).

## Files a user gives to the agent

A `tl.ai.execution:AgentFile` is a file a user gives to the agent: its `name`, its content `file`, its `owner` and optionally `expiresAt`. `AgentFile.create(owner, name, file, expiresAt)` creates one in the caller's transaction. A client of the MCP endpoint creates one by [uploading a file](doc:ai/security/mcp-endpoint#files-the-client-sends-a-file-and-passes-its-id). Its id (`AgentFile:…`) is what the model passes to a tool with a file parameter, and as the value of a binary attribute to `updateObject` and `createObject`, see [files as values](doc:ai/security/object-tools#files-as-values).

- **Access.** The owner reads and writes it. A file sent in a chat is also readable for everybody who may read the chat, and each of them can open and save it there ([attachments](doc:ai/chat-ui#attachments)). See [the shipped access policy](doc:ai/security/administration#the-shipped-access-policy-for-conversations).
- **Expiry.** From `expiresAt` on, the file is answered like an unknown id, whether or not it has been deleted.
- **Storage.** The table is not versioned, so the content of a deleted file leaves the database with the cleanup of the unversioned types.
- **Referring to a file.** A reference of a versioned type to an `AgentFile` is stored in the unversioned link table. Declare it on the reference:

```xml
<reference name="attachment" type="tl.ai.execution:AgentFile">
    <annotations>
        <storage-algorithm>
            <singleton-link-storage table="hasWrapperAttValueUnversioned"/>
        </storage-algorithm>
    </annotations>
</reference>
```

The reference has no history: a past version of the object does not tell which file it referred to. Deleting the file empties the reference. A type whose own table is unversioned needs no declaration.

## TL-Script tools

New tools are defined with TL-Script, without programming. An agent with the `agent.authoring` capability writes them itself (`createScriptTool`, `updateScriptTool` in a factory of script tools), and a configurator gives the agents access to further information that way. A TL-Script tool carries no annotation, so it arrives without a group and is denied to everyone until an administrator classifies it in `<tool-groups>` - deliberately, because whoever chooses a tool's group chooses which capability it costs to call it, see [tool authorization](doc:ai/security/tool-authorization#why-a-tool-cannot-choose-its-own-group).

A TL-Script tool that sends something in the name of the user is configured with `confirm-every-call="true"` (argument `confirmEveryCall` of `createScriptTool`): a person confirms each call, see [tools that ask at every call](doc:ai/security/tool-authorization#tools-that-ask-at-every-call). The authoring tools can switch it on only.

A TL-Script tool declares its parameters as an agent command does, see [parameters of a command](doc:ai/chat-ui#parameters-of-a-command): `<parameters>` in the form of the `<properties>` of a layout template, per parameter its name, type, a label whose tooltip describes it to the model, `<mandatory/>`, a fixed `default`, allowed values (a fixed list `<allowed-values value="…"/>`, computed `<options>`, or an enumeration type) and constraints. The model receives their JSON schema (`DeclaredParameters`), the arguments of a call are bound and checked against the declaration before the body runs, and the body sees each parameter as `$name`. An object parameter has the type `com.top_logic.model.TLObject`, the format `AgentObjectFormat` and its model type in `<object-type>`; it is read with the rights of the run. A file parameter has the type `com.top_logic.basic.io.binary.BinaryData`: the model passes the identifier of the object carrying the file, and the body sees the file (`binaryText($file)`, `binarySize($file)`). A list parameter has the type `java.util.List`, an `element-type` and a list format (`CommaSeparatedStrings`, `AgentObjectListFormat`); a list of files has the `element-type` `com.top_logic.basic.io.binary.BinaryData` and needs no format. The model passes a JSON array.

```xml
<tool name="addTicket" mode="DATA_WRITE">
    <description><en>Creates a ticket with the given title in the given project.</en></description>
    <parameters>
        <property name="project" type="com.top_logic.model.TLObject">
            <label><en>Project</en><tooltip><en>The project to add the ticket to.</en></tooltip></label>
            <mandatory/>
            <format value="com.top_logic.ai.core.tools.model.AgentObjectFormat"/>
            <object-type value="my.module:Project"/>
        </property>
        <property name="title" type="String">
            <label><en>Title</en><tooltip><en>The title of the new ticket.</en></tooltip></label>
            <mandatory/>
        </property>
    </parameters>
    <implementation>new(`my.module:Ticket`)..set(`my.module:Ticket#project`, $project)..set(`my.module:Ticket#title`, $title)</implementation>
</tool>
```

### A limit from the subject of the run

The arguments of a call come from the model. A model can send a wrong argument, and a text it reads, for example the content of a ticket, can make it do so. The rights of the account do not help where the account may read both the right and the wrong object. So a limit that the application sets does not belong into a parameter: the script derives it from the subject of the run, which the caller of the run names and the model cannot change. `aiRunSubject()` answers it:

```xml
<tool name="listCategories" mode="READ">
    <description><en>Lists the categories that the ticket can have.</en></description>
    <implementation>aiRunSubject().get(`my.module:Ticket#project`).get(`my.module:Project#categories`)</implementation>
</tool>
```

```
aiChat(["Choose a category for this ticket.", $text], tools: ["my-tools.listCategories"], subject: $ticket)
```

`aiRunSubject()` answers `null` when the run has no subject, may not read it, or when it was deleted. The script above then lists nothing. A script that filters must handle this case itself, so that "no subject" does not mean "no limit". To try such a tool without a model, name the object in the call: `aiCallTool("my-tools.listCategories", null, subject: $ticket)`. See [the subject in a script](doc:ai/environment#the-subject-in-a-script).

For the MCP endpoint, `<dynamic-resources>` on `MCPServerService` define resources by TL-Script in the same way.

## External tools: MCP servers and A2A agents

An agent definition names MCP servers registered in `McpServerRegistry` (stdio or HTTP transport); their tools join the agent's catalog as `mcp__{server}__{tool}`. Remote tools are untrusted by construction: every one is `ToolMode.EXTERNAL`, it is ungrouped until an administrator names it in `<tool-groups>` (typically in `egress`), and what it answers is marked as untrusted data. `tl-ai-a2a` gives agents the client tools `a2a.*` to talk to the agents of other systems. See [MCP and A2A](doc:ai/protocols).

## Skills, agents and prompts

What an agent knows and does is configuration:

- **Agent definitions** (`TopLogicAgentDefinitions`, or agent records in the knowledge base edited in the application) give an agent its system prompt, its tools, its skills, its MCP servers, its delegates and its model.
- **Skills** are instruction texts with the tools they need, loaded on demand with `loadSkill` - see [tools and skills](doc:ai/tools-and-skills#skills-and-tool-overlays). A skill that needs something the application may lack, for example a system that is not set up, states it as [`<offered-if>`](doc:ai/tools-and-skills#a-skill-under-a-condition).
- **Prompt contributors** on `AgentApplicationService` add the application's standing instructions to every agent's prompt, for instance the application context the skill `tl-init` writes.
- The **environment block** tells every run whom it works for and in which application - see [the environment of a run](doc:ai/environment#the-environment-block).

Which agents, models and MCP servers a role may use at all is decided by the administrator, not by the agent definition - see [run access](doc:ai/security/run-access).
