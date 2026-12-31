---
description: Read before changing how agents talk to other systems - the MCP client (McpServerRegistry, McpTool, mcp__{server}__{tool}, servers in the context of the person, the protocol revisions it speaks, server/discover before initialize, questions of a server to the person during a call: elicitation, McpElicitationPrompt, ElicitationRequest), the MCP server of tl-ai-mcp-server (MCPServerService, McpToolAdapter, toplogic:// resources, <exposed-tools>, <exposed-skills> and the Skills extension (McpSkillExposure, McpSkillsFeature, skill://<name>/SKILL.md), <dynamic-resources>, the protocol revisions served side by side: McpPublication, McpSessionServerAdapter for initialize, McpStatelessServerAdapter for server/discover of 2026-07-28), the endpoint authentication shared by /mcp/* and /a2a/* (EndpointAuthentication, AgentEndpointAuthentication, personal access tokens with scope-prefix, HTTP basic with the account password refused, a personal access token as HTTP basic password, GrantedScopes and the tool groups of the credential), and A2A (A2AService, /a2a/{agent}, the a2a.* client tools, A2AObserver).
order: 65
---

# MCP and A2A

## MCP client

`McpServerRegistry` (package `com.top_logic.ai.core.mcp`, a service of `tl-ai-core`) manages the connections to external MCP servers over stdio or HTTP. The service editor offers only HTTP, so a new server needs no transport type; a stdio server starts a program on the application server and is declared in a configuration file only. `McpTool` wraps a remote tool under the sanitized name `mcp__{server}__{tool}`; an agent definition references MCP servers by name, and their tools become part of the agent's frozen tool base. Which servers a role may reach is decided by `<mcp-access>` ([run access](doc:ai/security/run-access)).

A server can run in the context of the person: each person signs in with their own account, and each request carries the sign-in of the person the agent works for ([sign-in of each person](doc:ai/mcp-sign-in)).

A remote server is untrusted. Its tools cannot be introspected, so every one is `ToolMode.EXTERNAL` - read and write alike, whatever hints the server sends, because a server could otherwise obtain auto-approval for itself by claiming `readOnlyHint: true`. A remote tool declares no group and is denied until an administrator names it in `<tool-groups>`, typically in `egress`; its answer is marked as untrusted data.

### Protocol revisions

The client speaks two kinds of protocol revisions (`McpClientConnection`, `McpServerProtocol`): the revision 2026-07-28, in which every request stands alone (`StatelessMcpClient`), and the revisions up to 2025-11-25, which open a session with `initialize` (`SessionMcpClient`). There is nothing to configure. The first request to a server is `server/discover`; when the answer shows that the server does not know it, the client opens a session. A stdio server that gives no answer within 20 seconds, or within its `tool-timeout-seconds` when that is shorter, counts as one that needs a session, and its process is started anew. The application remembers the kind for each configured server and finds out again when a server contradicts it, e.g. after an update. Credentials, the repeat after a 401, TLS, timeouts and the stop of a run work the same way in both.

### Questions of a server to the person

With the revision 2026-07-28, a tool can ask the person during a call (elicitation): the server answers the call with its questions, and the client sends the call again with the answers. `McpTool` does this for a run with a chat, `McpElicitationPrompt` shows each question as a card. A server of an older revision cannot ask.

- The question is a form with text, number, yes/no and choice fields, a request for consent (a form without fields), or the address of a page the person opens in a window of its own. Only `https` addresses are allowed, and `http` for `localhost`.
- The text of the question is text of the server. The card names the server as the one who asks and shows neither images nor HTML of the text.
- Only the person of the run answers, with a click in their browser: no agent, script or other account does. The values are checked against the form of the server before they are sent.
- The run waits as long as for an approval (`approval-timeout-minutes` of `InteractionTimeoutService`), and the timeout of the tool does not count meanwhile. An expired question is cancelled for the server.
- A server may ask several questions, in at most ten rounds per call.
- When the person declines or closes the question, the server learns it, and the agent is told not to repeat the call by itself.
- The record of the run (interaction type `ELICITATION`) holds the server, the question and the outcome, never what the person entered.
- A run without a chat does not offer questions to the server. A tool that needs one fails, and the agent learns that the server wants to ask a person.

The approval of the application comes first and stays: it decides whether the call is sent at all.

## MCP server

`tl-ai-mcp-server` (package `com.top_logic.ai.mcp.server`) serves the application to external AI clients at `/mcp/*`, through `MCPTransportServlet` and `MCPServerService`:

- **Resources** - the application's model and objects: `toplogic://instance/{tid}`, `toplogic://model/modules/...`, the instances of a type, the parts of a type, enumeration classifiers, type usages, configuration schemas (packages `resources/`, `completions/`), plus resource templates an application defines by TL-Script in `<dynamic-resources>` (package `dynamic/`).
- **Tools** - the registry tools `<exposed-tools>` lists, none by default, published through `McpToolAdapter` with a title, a description written for an external model, and MCP `annotations` derived from the tool's mode and group (`McpToolAnnotations`).
- **Skills** - the skills of the application `<exposed-skills>` lists, none by default (package `skills/`, `McpSkillExposure`): each is the resource `skill://<name>/SKILL.md` on both transports, resolved per request through `AgentDefinitionQuery` and withheld while it uses a tool that is not published. The stateless server also serves the Skills extension `io.modelcontextprotocol/skills` (SEP-2640) with `skills/list` and `skills/get` (`McpSkillsFeature`).
- **`<instructions>`**, sent in the answer to `initialize` and to `server/discover`, followed by a list of the published skills, and an `allowed-origins` / `allowed-hosts` check against DNS rebinding.

What the endpoint publishes is described once, independent of the protocol revision (`McpPublication`, package `publication/`, filled by `MCPServerService.configurePublication`), and two MCP servers of the MCP Java SDK are built from it under the one URL `/mcp`: a session-based server for the revisions up to 2025-11-25, which a client opens with `initialize` (`McpSessionServerAdapter`), and a stateless server for the revision 2026-07-28, which a client starts with `server/discover` and in which every request stands alone (`McpStatelessServerAdapter`, a list of SDK `McpFeature`s). `MCPTransportServlet` sends a request carrying the header `Mcp-Method`, which only the stateless revision sends, to the stateless server and every other request to the session-based one. The stateless server's handlers receive the caller through the transport context of the request, into which its context extractor copies the account `McpAuthenticationFilter` bound.

The module ships switched off (`MCPServerService$Module` is `false`). Every request is authenticated to an account and runs in that account's context: resource reads go through the `ReadFilter` chokepoint, tool calls through the same `ToolPermissionFilter` as the chat, and an MCP run is a background run bounded by the tool groups of the caller's credential. [The MCP endpoint](doc:ai/security/mcp-endpoint) is the administrator's guide.

## Endpoint authentication

`EndpointAuthentication` (package `com.top_logic.service.openapi.server.authentication` of `tl-service-openapi-server`) builds the authenticator of `/mcp/*` and `/a2a/*` from a service's `<authentications>`; the article `oauth-server` of `tl-oauth-server`, section *Protecting an endpoint of your own with access tokens and OAuth*, describes it for any servlet. `AgentEndpointAuthentication` (package `com.top_logic.ai.core.access`) wraps it for the two agent endpoints: it refuses HTTP basic with the password of an account at start-up (`checkNoBasicAuthentication`). Configuring nothing means every request is answered with 503 - neither endpoint ever serves an anonymous caller, and a credential mapped to no account is refused instead of being run in system context. Both endpoints accept personal access tokens (tokens of the type `tl.accounts:AccessToken` defined in `tl-element`, see `com.top_logic.element.accesstoken.AccessTokens`) as bearer token (`<personal-access-token-authentication>`) and as HTTP basic password (`<personal-access-token-basic-authentication>`). Their `scope-prefix` is `agent-endpoints:`: a token is accepted only with at least one permission `agent-endpoints:<group>` (`AgentEndpointPermissions`, which `tl-ai-core` contributes to the `AccessTokenPermissions`, one per tool group); [personal access tokens](doc:ai/security/mcp-endpoint#personal-access-tokens) describes them.

The authenticator that accepts a credential reports what it grants through `GrantedScopes` (`tl-service-openapi-server`): the permissions of an access token, the scope of an OAuth grant. `AgentEndpointAuthentication.toolGroups` turns that into the tool groups of the client, which travel with the run as its `CredentialScope` (`RunPrincipal`, `ToolAuthorization`, `ToolContext.forBackgroundRun(Person, CredentialScope)`) and bound its tools in place of the `<background-allowlist>`; an API key or external bearer reports nothing and is bounded by the roles of its account ([what a client may do](doc:ai/security/mcp-endpoint#what-a-client-may-do-the-tool-groups-of-its-credential)).

## A2A

`tl-ai-a2a` (package `com.top_logic.ai.a2a`) implements the A2A protocol over JSON-RPC: `A2AService` serves the agents an application lists in `<agents>` at `/a2a/{agent}` (agent card, `SendMessage`, streaming), and gives local agents the client tools `a2a.*` to talk to the agents of other systems. It is closed until an application configures `<agents>` and `<authentications>`.

- One A2A `contextId` is one `AgentSession`, one `taskId` one recorded run acting as the account the caller's credential names (`RunEntryPoint.A2A`).
- The calling agent is the run's user: `askUser` parks the run as in a chat, and the task goes to `INPUT_REQUIRED`; the caller's reply completes the parked question, so the same run resumes.
- The calling agent approves no tool call, so the run is a background run, as an MCP request is: the tool groups of the caller's credential bound its tools in addition to the roles of the account, also for an administrator account; a credential naming no groups (an API key) leaves the roles as the bound. The `<background-allowlist>` does not apply. `allow-writes` of a served agent only narrows: a write tool needs `allow-writes="true"` and its group in the credential.
- Remote answers reach a local model inside `UntrustedEnvelope.A2A_RESULT`, cut short, with artifacts as `tl-artifact://<app>/<kind>/<id>` references that `fetchArtifact` reads section by section.
- A served context is a `tl.ai.a2a:ServedContext` of its session, with its tasks as `tl.ai.a2a:ServedTask` (the latest 100 per context), and survives a restart together with the turns of its runs. Deleting the session deletes the context and its tasks; both have no rights of their own, reading them is reading the session.
- An `A2AObserver` (`<observers>` on `A2AService`) learns of every exchange in both directions with context, task and message ids, through the same `ObserverQueue` as the run observers.
- *Administration > AI > A2A* (`tl-ai-a2a/admin/a2a.view.xml`) lists the conversations of both directions from persisted data: served contexts from their sessions, outgoing calls from the run transcripts.

`tl-ai-a2a/README.md` describes the configuration.
