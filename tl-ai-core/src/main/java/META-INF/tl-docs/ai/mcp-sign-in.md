---
description: Read before connecting agents to an external MCP server at which each person signs in with their own account (an MCP server in the context of the person): the <sign-in> of HttpMcpTransport (AutomaticSignIn by default, which also detects a server without sign-in, TokenSignIn, OAuthSignIn; label, hint, description, issuer, client-id, scope, client-authentication, authorization-parameters), how the application finds the authorization server (RFC 9728) and its client (client metadata document /mcp-sign-in/client, dynamic client registration RFC 7591, configured client-id), the callback address /mcp-sign-in/callback to register at the service (McpSignInServlet, %HOST% / tl_host behind a reverse proxy, the SameSite of the session cookie), the ready connection to Gmail (mcp-gmail.xml, mcp-gmail.config.xml, tl_gmail_client_id, tl_gmail_client_secret, the steps at Google), max-user-connections and user-connection-idle-seconds of McpServerRegistry, tool rights per server (<servers> of a <group> in <tool-groups>), the placeholder tool mcp__<server>, the sign-in card of the chat and the dialog "Sign in to service" under Connected applications, runs without a chat and run-as, how McpSignInService stores the tokens (tl.ai.mcp:McpSignIn, McpSignInSecret, key-secret), the administration section MCP sign-ins, and the limits (no revocation at the service, no step-up after 403, pending OAuth logins on one cluster node).
order: 66
---

# Sign-in of each person at an MCP server

An agent reaches an MCP server with one account for the whole application, or with the account of
the person it works for. For the second way the server runs *in the context of the person*: each
person signs in once with their own account of the service, and each request to the server carries
the sign-in of the person the agent works for. The service then answers with the rights of this
person. Two persons who ask the same question get different answers when the service gives them
different rights.

The person of a call is the user of the run (`TLContext`). A run with `run-as` uses the sign-in of
that account.

## Configuration

An HTTP server runs in the context of the person unless its transport has `<credentials>`. With
`<credentials>`, all persons use the server with the account of the application, through one
connection, and the `<sign-in>` does not apply. A stdio server has no sign-in.

The address is all there is to configure, also for a server that follows the authorization of MCP:

```xml
<config service-class="com.top_logic.ai.core.mcp.McpServerRegistry">
	<instance class="com.top_logic.ai.core.mcp.McpServerRegistry">
		<servers>
			<server name="gitea">
				<transport url="https://git.example.com/mcp"/>
			</server>
		</servers>
	</instance>
</config>
```

The `<instance>` names the class of the registry. tl-ai-core declares the service in a file of
`WEB-INF/autoconf`, which the application reads after the files of `WEB-INF/conf`. Without the class,
the file of the application has no class to configure, and the application does not start.

The transport is `HttpMcpTransport` and the sign-in `AutomaticSignIn` when the configuration names
none. In the service editor (*Administration › System › Services*) a new server therefore asks for
its name and its address, with the fields of the transport directly in the entry of the server and
the sign-in *Detect automatically* already chosen. The editor offers no stdio server, which starts a
program on the application server; a configuration file still declares one. The editor does not show the
expert options `headers`, `tls`, `tool-timeout-seconds`, `max-user-connections` and
`user-connection-idle-seconds`; a configuration file still sets them.

| Property | Meaning |
|--|--|
| `label` | The name of the service for the person: on the card in the chat and under *Connected applications*. Without it, the person sees the name of the server. |
| `description` | What the server offers, in one sentence for the language model. With it, the model knows the server also when the server lists its tools only after a sign-in. Without it, the model knows only the name of the server. |
| `hint` | A note for the person who signs in, e.g. which account to use, or where the person gets a token. The card in the chat and the dialog *Sign in to service* show it, for every way of signing in. |

### How the sign-in is detected

`AutomaticSignIn` asks the server once, when the server is first used: it sends a `server/discover`
without credentials, then an `initialize` when the server knows only the protocol revisions with a
session ([protocol revisions](doc:ai/protocols#mcp-client)), and reads the metadata of the server as protected resource (RFC 9728), at the
address of `resource_metadata` in the `WWW-Authenticate` challenge, else at
`/.well-known/oauth-protected-resource` below the host.

- The metadata name an authorization server: the sign-in is with OAuth.
- Else the server refused the request (HTTP 401 or 403): the sign-in is with a token.
- Else the server takes no sign-in: the agent of each person uses the server at once, and the person
  is never asked to sign in. The connections stay one per person.

A configured `issuer` means OAuth without asking. A server that cannot be reached is asked again at
the next attempt; until then the person is asked to sign in, and the sign-in names the problem.

`TokenSignIn` and `OAuthSignIn` fix the way instead. Use `TokenSignIn` for a server that names an
authorization server, but where the persons sign in with a personal access token.

### Sign-in with a token

The person enters a token that the service issued to them, e.g. a personal access token:

```xml
<sign-in class="com.top_logic.ai.core.mcp.TokenSignIn">
	<hint>
		<en>In Gitea: Settings › Applications › Generate New Token</en>
		<de>In Gitea: Einstellungen › Anwendungen › Neues Token erzeugen</de>
	</hint>
</sign-in>
```

### Sign-in with OAuth

The person signs in at the page of the service in a window of their own and agrees there. The
application uses the authorization code grant with PKCE (S256), a random `state`, the address of the
MCP server as `resource` (RFC 8707) and checks the `iss` of the answer (RFC 9207).

| Property | Meaning |
|--|--|
| `issuer` | The authorization server. Without it, the one the server names in its metadata. The endpoints come from the metadata of the authorization server (RFC 8414, else OpenID Connect Discovery), which must name the same issuer. |
| `scope` | What the sign-in asks for, split at spaces. Without it, the `scope` of the challenge of the server, else the `scopes_supported` of its metadata. The token requests (the exchange of the code and the renewal) send no scope: the grant keeps the scope the person agreed to. |
| `client-id` | The client under which the application is registered at the authorization server. Needed only where the application cannot register itself, see below. |
| `client-authentication` | How the configured client authenticates, e.g. with a client secret, a named secret ([secret stores](doc:credentials/secret-stores)). Without it, the client is a public client, which PKCE alone protects. |
| `authorization-parameters` | Further parameters of the address of the sign-in page, for a service that asks for more than the protocol, e.g. `<parameter name="access_type" value="offline"/>`. A parameter that the sign-in sets itself (`client_id`, `redirect_uri`, `scope`, `state`, `response_type`, `code_challenge`, `code_challenge_method`, `resource`) is a configuration error. |

The application finds its client at the authorization server in this order:

1. The configured `client-id`.
2. Its client metadata document, when the metadata of the authorization server say
   `client_id_metadata_document_supported` and the address of the application is https. The client
   ID is the address of the document, `<address><context path>/mcp-sign-in/client`; the
   authorization server reads it without a session. It names the callback as the only redirect URI
   and a public client.
3. A dynamic registration (RFC 7591), when the metadata name a `registration_endpoint`. The
   application registers once per authorization server and redirect URI and keeps the client until
   it stops; each sign-in keeps the client it was issued to, with a secret the registration
   returned, so a renewal after a restart uses the same client. An authorization server that no
   longer knows the client (`invalid_client`) ends the sign-in like a refused refresh token.

Without any of these the sign-in fails with a message that asks for a `client-id`:

```xml
<sign-in class="com.top_logic.ai.core.mcp.OAuthSignIn"
	client-id="..."
	issuer="https://git.example.com/"
>
	<client-authentication class="com.top_logic.credential.oauth.ClientSecretAuthentication">
		<secret name="tl_gitea_oauth_client_secret"/>
	</client-authentication>
</sign-in>
```

A sign-in with `client-authentication` but without `client-id` is not set up yet, e.g. because the
variable that holds the client ID has no value. The application then starts without the server and
says so in the log: no agent gets a tool or a placeholder of it, and *Connected applications* does
not offer it. The access rights and the agents may name the server all the same.

### The address to register at the service

For a configured `client-id`, the administrator registers the application at the service as an
OAuth application with the redirect URI

```
<address><context path>/mcp-sign-in/callback
```

for example `https://apps.example.com/my-app/mcp-sign-in/callback`. The address is the configured
public address of the application, the alias `%HOST%` (variable `tl_host`). Without it, the
application takes scheme, host and port of the request that starts the sign-in, after the proxy
headers the servlet container applies. The address then always holds the port, also the default
one, e.g. `https://apps.example.com:443/my-app/mcp-sign-in/callback`. Behind a reverse proxy that
does not forward these headers, set `tl_host`: else the application sends a redirect URI that the
service does not know, and the service refuses the sign-in.

The return of the browser must reach the session of the person: the callback completes the sign-in
only for the person logged in to the session that started it. The return is a top-level `GET` from
the site of the service. The engine sets no `SameSite` on the session cookie, so the browser applies
its default (`Lax`) and sends the cookie. Keep it so: a container or proxy that sets
`SameSite=Strict` makes the callback arrive without the session, and the person sees the page "Nobody
is logged in".

### Gmail

`tl-ai-core` ships the connection of the agent `TL_SingleAgent` to Gmail, through the MCP server of
Google. Each person signs in with their own Google account, and the agent reads, writes and sends
mails in the mailbox of this person only. An application switches it on with two lines in its
`metaConf.txt`:

```
mcp-gmail.xml
mcp-gmail.config.xml
```

Everything else comes from variables:

| Variable | Meaning |
|--|--|
| `tl_gmail_client_id` | The client ID of the OAuth client of the application at Google. Without it, the server is left out and the application starts normally. |
| `tl_gmail_client_secret` | The secret of this client, a named secret ([secret stores](doc:credentials/secret-stores)). |
| `tl_gmail_scope` | Optional: what a person allows the application, split at spaces. The default is `gmail.readonly`, `gmail.compose` and `gmail.modify`, each after `https://www.googleapis.com/auth/`. |
| `tl_host` | The public address of the application, see above. |

At Google, in the [Google Cloud console](https://console.cloud.google.com/):

1. Create a project, or select the one of the application.
2. Under *APIs & Services › Library*, enable the *Gmail API* and the *Gmail MCP server* for this
   project.
3. Configure the OAuth consent screen (*Google Auth Platform*): name of the application, the
   audience (*Internal* for the accounts of the own Google Workspace, else *External*, with the test
   users as long as Google has not verified the application) and, under *Data access*, the three
   scopes above.
4. Create an OAuth client of the type *Web application* and choose the option for AI agents if the
   console offers it. Enter the redirect URI `<address><context path>/mcp-sign-in/callback`.
5. Hand the client ID and the client secret to the application in the variables above.

The configuration sends `access_type=offline` and `prompt=consent` with the sign-in: Google issues a
refresh token only then, and without it the person would have to sign in again after an hour.

The tools belong to the group `mail`, which the file grants to all users. Each call still asks the
person for approval. An application that grants the group to single roles only removes it from
`<all-users>` in a file of its own.

### Connections

The application opens no connection to a server in the context of the person at start. It opens a
connection of its own for each person and server when needed, with an MCP session of its own. Each
request of this connection carries only the sign-in of this person, also the requests that the MCP
library sends itself. Two properties of `McpServerRegistry` limit the connections:

| Property | Default | Meaning |
|--|--|--|
| `max-user-connections` | `100` | The highest number of open connections in the context of the person, over all persons and servers. At the limit, the connection unused for the longest time is closed. When all connections are in use, the new one is refused and the call fails. |
| `user-connection-idle-seconds` | `300` | A connection unused for this time is closed. |

## Tool rights per server

A tool of a remote server declares no group and is denied until an administrator puts it into a
group or grants it by its name. A group in `<tool-groups>` of the tool access policy takes whole MCP servers:

```xml
<tool-groups>
	<group name="egress">
		<servers>
			<server name="gitea"/>
		</servers>
	</group>
</tool-groups>
```

- All tools of the server belong to the group, also those that the server lists only after a sign-in.
- A tool that a group names in `tools` belongs to that group instead. So one tool can leave the group
  of its server.
- This holds for every MCP server, also one that does not run in the context of the person.
- Pick the group of the strongest tool of the server. See
  [the recipes](doc:ai/security/tool-access-recipes#classify-tools-that-cannot-declare-their-own-group).

The entries of several configuration files add up: a file names only its own server, and the servers
other files put into the group stay. See
[several files, one policy](doc:ai/security/tool-access-configuration#several-files-one-policy).

## What the person sees

### Tools before the sign-in

When the person is signed in, the tools come from the connection of the person. Else the application
asks the server once for its tool list without a sign-in:

- If the server gives the list, the agent gets these tools. A call of one of them asks for the
  sign-in first.
- If the server refuses, the agent gets one placeholder tool for the server, named `mcp__<server>`,
  described by `description`. A call of the placeholder asks for the sign-in. After the sign-in the
  agent has the tools of the server for this person in the same run.
- If the server gives no answer within the probe time (10 seconds, or the `tool-timeout-seconds` of
  the server when that is shorter), the agent gets the placeholder too. A call of the placeholder asks
  for the sign-in when the person has none, then asks the server for its tools again. The application
  asks a server that gave no answer again after one minute at the earliest, so a silent server does
  not hold up the next agent.

A later turn of the same chat gets what the first turn did not have: the tools of a server that
answers again, of a server at which the person signed in meanwhile, e.g. under *Connected
applications*, and of a server the person switched on in the chat after the first turn, or its
placeholder when it waits for the sign-in.

The placeholder is offered only to a person whom the tool access policy lets use a tool of the
server: through the group of the server (see above), or through an entry that names a tool of the
server, e.g. `<tool name="mcp__gitea__list_issues"/>`. Such an entry is recognized by its name
`mcp__<server>__<tool>`. A person who may use no tool of the server gets no placeholder and is not
asked for a sign-in that gives them nothing; the sign-in under *Connected applications* stays
possible.

Without a sign-in the application calls no tool of the server.

### The card in the chat

A run with a chat window shows a card: "*Agent* wants to use *service*. Please sign in." with
*Sign in* and *Cancel*. The run waits as long as for an approval
(`approval-timeout-minutes` of `InteractionTimeoutService`). Only the person of the run can answer
the card.

- The card shows the `hint` of the server, if it has one.
- **Token:** *Sign in* opens a dialog with a password field and the `hint`. The application tests the
  token at once: it opens a session at the server with the token and asks for the tool list. The
  dialog reports a refused token and stays open. A token entered after the card ended (its wait ran
  out, or the run stopped) is not stored: the dialog says so and names *Connected applications*.
- **OAuth:** *Sign in* opens the page of the service in a window of its own, in front of the chat. After the consent, the
  service sends the browser back to the callback, which exchanges the code for the tokens. After a
  successful sign-in the window closes, and the card closes in every window of the person. Else the
  window shows the reason, and the card keeps waiting. The browser must allow the pop-up.
- After the sign-in, the same call runs again.
- *Cancel*, or the end of the wait: the call fails and names the reason. The agent answers without
  the server. With OAuth, a refusal at the page of the service ends the card in the same way.

### Connected applications

*Settings › Connected applications* lists the sign-ins of the person with the name (`label`), the sign-in
method and the time. *Revoke* deletes the sign-in in
the application and closes the connection of the person. The command *Sign in to service* offers the
servers in the context of the person at which the person has no usable sign-in, in a dialog of its
own that signs in the same way as the card: the person picks the server, then enters the token or
opens the page of the service. Until a server is picked, the dialog shows only this choice; the
`hint` shows when the server has one, the token field only for a sign-in with a token. A server that
takes no sign-in is not offered.

### A rejected or expired sign-in

- The server rejects a stored sign-in (401): the application deletes it and asks for a new sign-in.
  After the sign-in the same call runs again.
- The server refuses the call (403): the call fails and says that the account lacks the permission.
- OAuth: the application renews the access token with the refresh token shortly before it expires and
  after a 401. One renewal at a time runs for each person and server on a cluster node. A new refresh
  token replaces the old one. A renewal that the authorization server refuses (`invalid_grant`)
  deletes the sign-in.
- A renewal changes the stored sign-in only while it is still the one the renewal started from. When
  the person signed in again meanwhile, or another node renewed the tokens, the newer sign-in stays
  and is used, also when the authorization server refuses the old refresh token.

## Runs without a chat

A run without a chat window (`aiAgentChat`, `aiAgentChatAsync`, a scheduled task, a call through the
MCP or A2A endpoint of the application) shows no card. A call of a server at which the person is not
signed in fails with the sentence that names *Settings › Connected applications › Sign in to
service*. A person who wants such runs signs in there once beforehand.

## Storage and security

- A sign-in is an object of the type `tl.ai.mcp:McpSignIn`, a kind of `tl.accounts:Connection`. It
  holds the person, the server, the method and the time. Deleting the person deletes the sign-in.
- The token (with OAuth: access token, refresh token and the time to renew them) is in the table
  `McpSignInSecret`,
  outside the model, encrypted with AES-GCM. The encryption binds the value to the person, the server,
  the address of the server (`url` of the transport, without its query): a copied value does not
  decrypt for another person or server. With OAuth, the value also holds the client the tokens were
  issued to.
- A changed `url` makes the stored sign-ins of the server unusable. Such a sign-in counts
  as rejected: the next call of the person deletes it and asks for a new sign-in. A sign-in under
  *Connected applications* replaces it too. So a token never goes to another address than the one the
  person signed in for.
- The key is the named secret `key-secret` of `McpSignInService`, by default `tl_secret_store_key`, the
  key of the database secret store ([secret stores](doc:credentials/secret-stores)).
- A missing key, or one that cannot be read, deletes no sign-in. A call of a server at which the
  person has a stored sign-in then fails: the agent tells the person that an administrator has to fix
  it, and the log names the secret. A person without a stored sign-in is asked to sign in, and storing
  that sign-in fails as well. Once the key is back, the sign-ins work again.
- A different key does not decrypt the stored tokens. Such a sign-in counts as rejected: the next
  call of the person deletes it and asks for a new sign-in.
- No script, view, export, agent or administrator reads a token. `McpSignInService` lists and deletes
  sign-ins; no method returns a token. No TL-Script function stores a sign-in: a script runs as the
  person, also the script of an agent, which could then store a token of an account of its choice.
- Only the card in the chat and the dialog *Sign in to service* start a sign-in, and only on input
  from the browser of the person. The card refuses its commands from anything else. In the dialog,
  the token field takes no input from a script or an agent, and the sign-in with OAuth starts only on
  a click that the browser sent. So an agent that operates the page can neither enter a token nor
  start a sign-in with OAuth, which with a single sign-on at the service could complete without the
  person noticing.
- A token goes into no chat, transcript, log line, interaction, tool result or prompt.

## Administration

*Administration › AI › MCP sign-ins* lists the sign-ins of all persons (person, service by its `label`,
the name of the server in the configuration, method, time) and removes one, as *Revoke* does for the
person. It shows no token.

## Limits

- *Revoke* and the removal by an administrator delete the token in the application only. The
  application sends no revocation to the service (RFC 7009): the person revokes the token at the
  service.
- After a 403 the application does not start a new sign-in with more rights (step-up). The call
  fails.
- A started OAuth sign-in waits in the memory of the cluster node that started it, for ten minutes.
  The return of the browser must reach the same node (sticky sessions). A restart in between loses
  it: the person starts the sign-in again. A person has at most five started sign-ins at a time; a
  further one ends the oldest.
- Two cluster nodes can renew the tokens of one sign-in at the same time with the same refresh token.
  The store keeps the tokens of the renewal that commits first. The other node uses them, or, when
  both commits meet, its call fails once and the next call uses them. An authorization server that
  revokes all tokens of a sign-in when a used refresh token comes again (refresh token reuse
  detection) still ends the sign-in then: the person signs in again.
- The token test asks the server with the token. A server that gives its tool list also without a
  token accepts a wrong token in the test. The first call that the server refuses (401) then deletes
  the sign-in and asks again.

## Example in tl-ai-demo

`tl-ai-demo` uses its own MCP endpoint `/mcp` as a server in the context of the person, once with a
personal access token and once with OAuth at its own authorization server. Its README describes how
to switch it on; `mcp-sign-in-demo.config.xml` and `mcp-sign-in-oauth-demo.config.xml` are the
configuration.
