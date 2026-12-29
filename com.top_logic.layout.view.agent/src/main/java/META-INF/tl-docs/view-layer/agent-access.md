---
description: Read before letting an agent outside the browser drive a running session of the React view UI - the module tl-layout-view-agent, the HTTP endpoint /agent-api (AgentServlet - windows, observe, act, navigate, record, replay), the access token permissions ui-observe and ui-act of tl.accounts:AccessToken (AccessTokenAuthenticator), the AgentAccess service with its AgentAuthenticator plug-in, uploading files (upload, /fileRequest), and what an admitted agent may do.
order: 115
---

# Agent access to a running session

The optional module `tl-layout-view-agent` (`com.top_logic.layout.view.agent`) publishes the [headless interface](doc:view-layer/headless-interface) of a running session over HTTP, and admits an agent outside the browser to it with an access token the user issues from that session. An application that does not depend on the module has neither the endpoint nor the permissions of an access token for the user interface.

## The endpoint `/agent-api`

`AgentServlet` is mapped to `/agent-api/*` (in the module's `web-fragment.xml`). Requests and answers are JSON; a window is named by its window name, as `/windows` lists them.

| Request | Answer |
|---|---|
| `GET /windows` | `{"windows": [...]}`, the windows of the session |
| `GET /observe?windowName=W&mode=M` | the observation of the window: with `mode=tree` (the default) the whole tree (`ScriptingSession.observe()`), with `mode=actions` the flat list of actionable nodes `{"actions": [...]}` (`ScriptingSession.observeActions()`); another `mode` is answered with 400 |
| `POST /act` `{"windowName", "address", "command", "arguments"}` | `{"success", "error"?, "reply"?, "observation"}` - the command dispatched to the addressed control, and the settled observation afterwards. `reply` holds the properties of the msgbuf message the command's handler replied with, see [answering a command](doc:view-layer/client-server-protocol#answering-a-command); `error` the message of a command that failed, with `success` false, in the language of the user: what the command reported, or for a command the addressed control does not have the command and the address. An internal failure is reported by a generic message only; its technical details are in the server log. `args` is accepted for `arguments`. |
| `POST /navigate` `{"windowName", "url"}` | `{"success", "url", "message"?, "observation"}` - the window's router taken to a route URL |
| `POST /record/start`, `/record/stop` `{"windowName"}` | `{"recording", "steps"}` |
| `GET /record/steps?windowName=W` | `{"recording", "steps"}` |
| `POST /record/assert` `{"windowName", "address", "expect"?}` | the recorder state with an assertion step appended: the `expect`ed entries, or the node's whole current state |
| `POST /replay` `{"windowName", "steps"}` | `{"success", "results", "observation"}` |

An observation is taken in the `AGENT` projection mode (see [object ids and keys](doc:view-layer/headless-interface#object-ids-and-keys)): a row, tree node, option or card is shown by its `id` and `label`, and the arguments of `/act` name it by that `id` - e.g. `{"command": "select", "arguments": {"rowId": "..."}}` with the `id` of a row of the observed table. An action taking arguments names their JSON schema by `"argsSchema": {"$ref": "#/schemas/<id>"}`: a reference into the `schemas` member of the observation (the root of the tree, the object of `mode=actions`, the `observation` of `/act`, `/navigate` and `/replay`), which lists each schema the actions refer to once - the schema of a typed argument interface by the interface's simple name (e.g. `SelectRowArguments`), the schema of a command's declared `@ReactParam`s by control class and command (e.g. `ReactDropdownSelectControl.goto`). Ids are valid in the session they were observed in; business keys appear only in recorded steps and assertions, which `/replay` translates back to the ids of the replaying session.

Files are uploaded with the command `upload`, their content in Base64 among the arguments, to the control taking them, or to the address `/fileRequest` after a menu entry has asked for files; see [uploads](doc:view-layer/headless-interface#uploads).

An observation shows what the user sees and can operate (see [what the observation contains](doc:view-layer/headless-interface#what-the-observation-contains)): invisible controls - hidden ones, covered tile frames, the content of collapsed groups, the fields of a form without an object - are left out, and a node lists only the actions it offers in its current state, so a disabled button has no `click` and a read-only field no `valueChanged`. `/act` refuses a command the node does not offer, answering `success: false` with the reason. A table describes each row of its viewport in its `rows` state (`id`, `label`, cell texts); the controls of a row appear only where they can be operated - a button, a link, an editable field - under a node of the row, e.g. `/…/tableView/row[v12]/button[Öffnen]`, a tree node's under `/…/treeView/node[v7]/…`, a card's under `/…/dataGrid/card[v40]/…`. `/record/assert` records the address with the row named by its key, so the assertion holds in another session.

A step reads `{"address", "command", "arguments", "description"}`; `/replay` takes the steps in the form `/record/steps` returns them (the `description` is ignored), so a recording is replayed by posting its steps back. An assertion step (`assertState`) is verified, every other step dispatched. Replay stops at the first step that fails - later steps assume the state it should have produced - and `results` ends with that step, carrying its `error` or, for an assertion, its `mismatches` (`key`, `expected`, `actual`). Errors are answered with `{"error": ...}`: an unknown path with 404, a missing parameter or an unknown window with 404 on a `GET` and with 400 on a `POST`, a malformed body or an unknown `mode` with 400, a failure while handling the request with 500.

Every answer is built completely - the observation projected, the command run - before its first byte is written, and then streamed into the response (`JsonAnswers`): as compact JSON, or indented for a human reader with the query parameter `pretty=true` (on any request, e.g. `/observe?windowName=W&pretty=true`). A failure while building it, even an `OutOfMemoryError`, is therefore logged and answered with 500 and `{"error": ...}` rather than a broken connection, which a reverse proxy would report as 502.

Each request that reads or changes a window runs like a browser command: in that window's subsession, within an interaction of the session. After a command the model events are synthesized, so the observation in the answer is settled and the caller never waits for asynchronous delivery.

`/navigate` reports `success: false` with a `message` when the router did not reach the URL: a route URL resolves only against the routing participants already displayed, so a route into an area that is not loaded yet stops at its first segment. Such an area is activated by its sidebar item (`selectItem`) first. A navigation refused because a form holds unsaved changes is reported the same way.

## Admission

A browser reaches the endpoint with its session cookie and acts as the logged-in user.

An agent outside the browser has no cookie. It presents a credential as `Authorization: Bearer <credential>`. The `AgentAccess` service asks its configured `AgentAuthenticator`s in turn; the first that recognizes the credential yields an `AgentCredential`: the account, whether it may act, and the key of the session it was admitted to. The request then runs **in that session** - the session the user issued the credential from - with that session's user and permissions. The agent drives the user's own windows; what it does appears in the user's browser.

- A credential that may only observe is refused (403) on every `POST`: it reads `/windows`, `/observe` and `/record/steps` only.
- An agent cannot outlive the session it was admitted to: `AgentAccess` registers the session under the credential's key when the credential is issued and drops the registration when the session ends. A credential of an ended session admits nobody (401).
- With no authenticator configured, only browsers reach the endpoint.
- Every request the endpoint admits to no session - no credential, an unrecognized one, the credential of an ended session, no session cookie - is answered 401 with `{"error": ...}`, never redirected to the login page: the servlet skips the framework's cookie check (`isCookieCheckRequired()`), which an agent could not pass.

The module configures the token authenticator:

```xml
<config service-class="com.top_logic.layout.view.agent.AgentAccess">
	<instance class="com.top_logic.layout.view.agent.AgentAccess">
		<authenticators>
			<access-token/>
		</authenticators>
	</instance>
</config>
```

Another kind of credential is added by implementing `AgentAuthenticator` (with a `Config` extending `AgentAuthenticator.Config`) and listing it under `authenticators`. It returns `null` for a credential it does not recognize - an expired, revoked or forged one included - and binds the session through `AgentAccess.bindSession(key, session)` when it issues one.

## Access tokens

The agent presents an access token of the application (`tl.accounts:AccessToken`, see `com.top_logic.element.accesstoken.AccessTokens` in `tl-element`): `tlpat_` followed by the secret, stored as its SHA-256 hash only. The module contributes two permissions of such a token to `AccessTokenPermissions`:

| Permission | Label | The agent may |
|---|---|---|
| `ui-observe` | *Observe the user interface* | read `/windows`, `/observe` and `/record/steps` |
| `ui-act` | *Operate the user interface* | everything `ui-observe` permits, and every `POST` |

Both bind to the session the token is issued from: a token with one of them stores the key under which `AgentAccess.bindSession(key, session)` registered that session (`AccessToken#sessionKey`); the `<session-binding>` of both permissions, `AgentSessionBinding`, does that registration when the token is created. `AccessTokenAuthenticator` (`<access-token/>`) admits the agent to that session as the token's owner.

- **Issuing.** *Settings → Connected applications → New token* (the settings dialog of `tl-layout-view`, tab `connections`, view `connections.view.xml`): a name, the validity in days and the permissions. With *Observe the user interface* or *Operate the user interface* chosen, the dialog that follows shows the **invitation** once: the application's agent endpoint and the token in one line, `<host><context>/agent-api tlpat_<secret>`, so an agent gets both by one copy (`accessTokenCreate(...)` and `accessTokenInvitation(token)`). The host is the public address (`AliasManager.HOST` where the application configures it, because the address seen inside a request may be a load balancer's). Every logged-in account may issue such a token: it hands its own rights in its own session to the agent.
- **Revoking.** The owner revokes a token in the same tab, which lists it among the other connections of the account; *Administration → Access control → Access tokens* lists the tokens of all accounts and revokes any of them.

- A token with neither permission - one made for the agent endpoints `/mcp` and `/a2a` only, say - an unknown or revoked token, an expired one and the token of a deleted account admit nobody (401).
- A token whose session has ended admits nobody (401); its other permissions are not affected.
- Each admission records the use on the token (`lastUsed`, at most once a minute).

## Pitfalls

- **One session, two drivers.** The agent and the user act on the same windows. A command of the agent waits while a browser command of the session runs, and the other way round; the agent sees what the user changed only in its next observation.
- **Observing is not free.** An observation projects the whole tree of the window, within the session's interaction. Poll with `mode=actions` and only as often as needed.
- **Window names.** A window name is a browser tab's, valid as long as that tab's window lives. Read `/windows` again when a request answers *Unknown window*.
- **Acting is acting as the user.** The endpoint adds no permission of its own beyond observe versus act: every command runs the handler the browser's command runs, with that handler's checks.
