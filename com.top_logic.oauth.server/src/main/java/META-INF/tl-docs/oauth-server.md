---
description: Read before letting MCP, A2A or REST clients sign in to an application through OAuth instead of a personal access token, or when changing the authorization server of tl-oauth-server - the OAuthAuthorizationServer service and its settings (token lifetimes, consent page, dynamic client registration, client ID metadata documents and their fetcher), the endpoints /.well-known/oauth-authorization-server, /oauth/authorize, /oauth/token and /oauth/register, the consent page oauth-consent.view.xml of tl-oauth-server-view with the TL-Script functions oauthRefusal, oauthRequest, oauthScopes, oauthPreselectedScopes, oauthApprove and oauthDeny, the authentication scheme oauth-access-token-authentication with its resource and scope-prefix (scopes from access token permissions, the scope chosen on the consent page and stored in the grant, reported to the endpoint through GrantedScopes), the protected resource metadata /.well-known/oauth-protected-resource (ProtectedResources, scopes_supported, resource_metadata in the challenge), how an MCP client such as Claude Code discovers the server, grants as tl.accounts:Connection in the settings tab connections and the administration list with oauthRevoke, and the stored model tl.oauth.server (OAuthPendingAuthorization, OAuthGrant, OAuthToken, OAuthAuthorizationCode, OAuthClient), redirect URIs with a private-use scheme for native apps (private-use-redirect-schemes, %OAUTH_PRIVATE_USE_REDIRECT_SCHEMES%, tl_oauth_private_use_redirect_schemes, state as data of the client), the issuer parameter iss in every authorization response (RFC 9207, %HOST% for a decision outside a request), the revocation endpoint /oauth/revoke (RFC 7009), and protecting a servlet of an application module with personal access tokens and OAuth (an AccessTokenPermissions permission, personal-access-token-authentication and personal-access-token-basic-authentication with their mandatory scope-prefix, EndpointAuthentication.build / resolve / Caller.requireScope with the insufficient_scope challenge, EndpointSecret in <secrets>).
---

# OAuth authorization server

The module `tl-oauth-server` makes the application an OAuth 2.1 authorization server for its own
machine endpoints (MCP, A2A, REST services). A client - Claude Code, an IDE, another agent - signs
its user in through the browser and receives an access token that is accepted at exactly one
endpoint of the application. It follows the authorization profile of the Model Context Protocol:
authorization code grant with PKCE, resource indicators, client ID metadata documents and dynamic
client registration.

The service is `com.top_logic.oauth.server.OAuthAuthorizationServer`; the protocol messages are
parsed and written with the Nimbus OAuth 2.0 SDK.

## Endpoints

All endpoints are public (no login) and answer requests of any origin, because no answer depends
on a cookie. The paths are relative to the context path of the application; the issuer is the
absolute application URL including the context path, built like every URL of the
[agent discovery](doc:agent-discovery) (the configured `%HOST%` alias, else the request).

| Path | Method | Content |
|------|--------|---------|
| `/.well-known/oauth-authorization-server` | GET | Authorization server metadata (RFC 8414). |
| `/.well-known/openid-configuration` | GET | The same document, for clients that append this path to the issuer. |
| `/.well-known/oauth-protected-resource<path>` | GET | Protected resource metadata (RFC 9728) of an endpoint accepting the tokens, see [below](#protected-resource-metadata); `404` for a path no endpoint accepts tokens for. |
| `/oauth/token` | POST | Token endpoint: grants `authorization_code` and `refresh_token`. |
| `/oauth/register` | POST | Dynamic client registration (RFC 7591); `404` when switched off. |
| `/oauth/authorize` | GET | Authorization endpoint: checks the request and sends the browser to the [consent page](#consent-page). |
| `/oauth/revoke` | POST | Revocation of a token by its client (RFC 7009), see [revocation by the client](#revocation-by-the-client). |

The metadata announces `code_challenge_methods_supported: ["S256"]`,
`token_endpoint_auth_methods_supported: ["none"]` (public clients only),
`client_id_metadata_document_supported`, `authorization_response_iss_parameter_supported` (see
[answers to the redirect URI](#answers-to-the-redirect-uri)) and the `revocation_endpoint` with
`revocation_endpoint_auth_methods_supported: ["none"]`. While the service runs, `llms.txt` contains a section
naming the metadata URL.

## Clients

A client identifies itself in one of two ways:

- **Client ID metadata document.** The client ID is an `https` URL with a path. The server fetches
  the JSON document at that URL, which must name the URL itself as `client_id`, contain no client
  secret, and list the redirect URIs. Fetched documents are kept for
  `client-metadata-cache-lifetime`, at most `client-metadata-cache-size` of them.
- **Dynamic registration.** The client posts its metadata to `/oauth/register` and receives a
  generated client ID (`tlocl_...`). Registration needs no authentication, so the number of registered clients is capped
  (`max-registered-clients`); beyond it, a registration is answered with `503` and the error
  `temporarily_unavailable`. The [clean-up](#clean-up) removes clients nobody uses.

Both ways accept only public clients: authentication method `none` (or none given). The grant and
response types of the metadata say what the client may use, not what the server must support: the
grant types must contain `authorization_code` and the response types `code`, or be absent; further
types are ignored. A client such as claude.ai, whose document also lists the grant type
`urn:ietf:params:oauth:grant-type:jwt-bearer`, therefore signs in with the authorization code; a
token request with a grant other than `authorization_code` or `refresh_token` is answered with
`unsupported_grant_type`. A dynamic registration stores only the supported types - the requested
ones of `authorization_code` and `refresh_token` (both if none are requested) and the response type
`code` - and its response reports them.

A redirect URI has no fragment and is one of three kinds:

- an `https` URI with a host;
- an `http` URI of the loopback interface (`localhost`, `127.0.0.1`, `[::1]`), for a command line
  or desktop client listening on the device;
- a URI with a *private-use scheme* (RFC 8252, section 7.1), for a native app on a phone or
  desktop, e.g. `com.example.app:/cb`: the scheme contains at least one dot (a reversed domain name
  of the app's vendor), the URI is not opaque and its path starts with `/`; it needs no host. The
  dot rule alone excludes `http`, `https`, `javascript`, `data`, `file` and every other standard
  scheme, so `myapp:/cb` (no dot) and `com.example.app:cb` (opaque) are refused.

The setting `private-use-redirect-schemes` (on by default) switches the third kind off: then the
registration of such a URI is refused - dynamic registration and client ID metadata document alike -
and so is an authorization request of a client registered with one before. An operator sets it
through the variable `%OAUTH_PRIVATE_USE_REDIRECT_SCHEMES%`, defined in `tl-oauth-server.conf.xml`
from the environment variable `tl_oauth_private_use_redirect_schemes` (`true` if unset):

```
tl_oauth_private_use_redirect_schemes=false
```

A request matches a registered redirect URI only as the same string (RFC 8252, section 8.4),
except that the port of a loopback URI is ignored (RFC 8252, section 7.3), because a native client
listens on an ephemeral port. A private-use URI has no such exception: `com.example.app:/other` does
not match a registered `com.example.app:/cb`, and the request is refused with the page, not sent
anywhere. Another app on the device may claim the same scheme and receive the answer; PKCE, which
the server always demands, makes the intercepted code worthless without the verifier the real
client kept (RFC 8252, section 8.1).

The `state` of the authorization request is the client's own data carrier through the sign-in:
the server returns it unchanged and without a length limit with every answer to the redirect URI,
for a private-use scheme as for the other kinds, and no other parameter of the client is passed
through.

## Consent page

The authorization endpoint checks the request with `validateAuthorizationRequest` (see
[below](#api-for-an-authorization-endpoint)):

- A request reaching the application over plain `http` on a host other than the loopback interface
  is shown to the person as a page with status `400`: OAuth 2.1 requires TLS, and a conforming
  client (e.g. Claude Code) refuses to send the code to such a token endpoint, so the sign-in could
  never complete.
- An unknown client or a redirect URI the client did not register is shown to the person as a page
  with status `400`; the browser is never sent to an address nobody vouched for.
- A client ID metadata document that was rejected (e.g. no grant type `authorization_code`, a
  `client_id` other than its URL, a client secret, not JSON) or could not be fetched (private host,
  unreachable, HTTP status, timeout, too large) is shown the same way, with the reason. The reason
  is not passed in the URL of the refusal page, since anybody can send a person to that page with
  any parameters: the server remembers the reason of the latest refusal per client ID for
  `refusal-reason-lifetime` (on the cluster node that refused it), and the page asks for it. Once
  the reason has expired, the page says only that the document was rejected or could not be
  fetched; the log names the reason in any case. A rejected document is not cached: the next
  request fetches it again.
- Any other refusal - wrong response type, missing PKCE challenge or method other than `S256`, no
  or a foreign resource - goes back to the redirect URI with `error`, the `state` of the client and
  `iss`.
- An accepted request is stored as *pending authorization* (`OAuthPendingAuthorization`) under a
  random identifier (`tlopa_...`, only its hash is stored) and the browser is sent to the
  `consent-page` with the identifier in the query parameter `pending`. The pending authorization
  belongs to nobody yet; it lives `pending-authorization-lifetime`.

Without a configured `consent-page`, the authorization endpoint answers `404`. The module
`tl-oauth-server-view` contributes the consent page of the React UI, `oauth-consent.view.xml`, as
an entry point (not anonymous) and sets `consent-page="/view/oauth-consent.view.xml"`. The page

- names why the request cannot be decided: unknown, answered already, or expired;
- offers a visitor who is not logged in the login form; the login keeps the URL, so the page shows
  the request afterwards. In an application with a login view, the login view stands in for the
  page and returns to it the same way, also through an external login (SSO);
- shows a logged-in person the client (and for a client ID metadata document the host publishing
  it), where the answer goes, the endpoint (resource) and the account, with the buttons *Allow* and
  *Deny*. The answer goes to the host of the redirect URI, or, for a private-use scheme, to the
  *app `com.example.app` on this device*, with the hint that the answer goes to an app on this
  device and not to a website;
- lets the person choose the [scopes](#scopes) the client gets, as checkboxes with the label of
  each and its description as tooltip, the preselected ones ticked in advance. An endpoint without scopes
  offers no choice.

Both buttons are commands of the page, so another site cannot trigger them. *Allow* issues the
code for the logged-in account and the chosen scopes and sends the browser to the redirect URI with
`code`, `state` and `iss`; *Deny* sends `error=access_denied`, `state` and `iss`. Either answers
the pending authorization, so it cannot be decided twice. The page then shows, instead of the
buttons, that the answer was handed to the application and the window can be closed: for an
`https` or loopback redirect URI the browser leaves the page anyway, but an address with a
private-use scheme is handed to the app while the browser stays on the page. A new authorization
request in the same browser tab shows the buttons again.

### Answers to the redirect URI

Every answer to the redirect URI - the code, the refusal `access_denied`, and an error such as a
missing PKCE challenge - carries the parameter `iss` with the `issuer` of the
[metadata](#endpoints) (RFC 9207). A client that signs in at several servers compares it with the
issuer it sent the person to and so detects an answer of another server (mix-up attack).

The issuer is the application URL. A decision outside a request - `approve` / `deny` of the
[API](#api-for-an-authorization-endpoint) called from a background task or a test - takes it from
the configured application address, the alias `%HOST%` (environment variable `tl_host`); without
it, the call fails with an `IllegalStateException` naming the alias, before anything is stored, and
the pending authorization stays open.

The page uses these TL-Script functions (`com.top_logic.oauth.server.OAuthFunctions`), each
taking the identifier of the pending authorization; an application builds its own consent page
from them:

| Function | Result |
|----------|--------|
| `oauthRefusal($pending)` | Why the request cannot be decided (a message), `null` for an open request. |
| `oauthRequest($pending)` | Dictionary with `client`, `clientId`, `clientHost`, `redirectUri`, `redirectHost`, `redirectScheme` (private-use scheme of an app on the device, else `null`), `resource`, `scope`; `null` if it cannot be decided. |
| `oauthScopes($pending)` | The scopes the current user may grant (access token permissions, shown by label with the description as tooltip); empty for an endpoint without scopes. |
| `oauthPreselectedScopes($pending)` | Those of `oauthScopes` that are ticked in advance. |
| `oauthApprove($pending, $scopes)` | Issues the code for the current user and the chosen scopes (as returned by `oauthScopes`, or their names; a scope that was not offered is dropped), returns the address to send the browser to (e.g. with `<open-url new-window="false"/>`). |
| `oauthDeny($pending)` | Refuses, returns the address with `access_denied`. |

## Tokens

- The authorization code is single use and lives `authorization-code-lifetime`. Its exchange
  deletes it; the grant keeps its hash, so a second exchange of the same code is refused and
  revokes that grant.
- The token request must present the PKCE verifier of the challenge (method `S256` only), the
  client ID the code was issued to, and - if it names them - the redirect URI and the resource of
  the authorization request.
- An access token lives `access-token-lifetime`, a refresh token `refresh-token-lifetime`.
  Exchanging a refresh token issues a new pair and retires the old refresh token; presenting a
  retired refresh token again revokes the grant, the new refresh token included.
- Every token is bound to one resource (RFC 8707), an absolute URI of the application, e.g.
  `https://host/context/mcp`.
- A token carries the scope of its grant. A refresh request may name a part of it; one naming a
  scope the grant does not have is answered with `invalid_scope`, so a client cannot widen what the
  person allowed.
- Single use holds for two exchanges at the same time as well: the grant stores the hash of its
  code, and a new refresh token the hash of the refresh token it replaced, each in a column with a
  unique index. The database lets only the first of two such commits through; the other request
  is answered with `invalid_grant`.

Tokens and codes are opaque random strings with a prefix that names their kind (`tloat_` access
token, `tlort_` refresh token, `tloac_` authorization code), see
`com.top_logic.element.accesstoken.SecretTokens` (`tl-element`). Only their SHA-256 is stored, so a copy of the
database yields no usable token; nothing writes a token to a log.

## Revocation by the client

A client that signs its user out revokes its authorization at `/oauth/revoke` (RFC 7009), a form
`POST` with the `token` (an access or a refresh token, `token_type_hint` is optional) and its
`client_id`:

```
POST /app/oauth/revoke
Content-Type: application/x-www-form-urlencoded

token=tlort_...&client_id=tlocl_...
```

The server revokes the whole grant the token belongs to, with all its tokens, as *Revoke* in the
user interface does: the connection disappears from *Connected applications*, and the access token
is refused at the endpoint from then on. The answers:

| Request | Answer |
|---------|--------|
| A token of the client | `200`, the grant is revoked. An expired token that the [clean-up](#clean-up) has not removed yet revokes its grant as well. |
| An unknown token, a token of another client, or a token without `client_id` | `200` without effect (RFC 7009, section 2.2): the answer tells nothing about tokens of others. |
| No `token` | `400`, `invalid_request`. |
| A client authentication (`Authorization` header, client secret) | `401`, `invalid_client`: the server knows only public clients. |
| The grant cannot be deleted (storage failure) | `503`, `temporarily_unavailable`; the client may try again. A grant deleted at the same time by another request counts as revoked (`200`). |

The endpoint needs no session, answers any origin, and neither its answers nor the log contain the
token; the log names client, account and resource of a revoked grant.

## Accepting the tokens at an endpoint

An endpoint that is guarded by the authentication framework of the OpenAPI server (MCP and A2A
endpoints, REST services) accepts the access tokens with the scheme
`com.top_logic.oauth.server.OAuthAccessTokenAuthentication`:

```xml
<authentications>
	<oauth-access-token-authentication domain="mcp" resource="/mcp"/>
</authentications>
```

`resource` is the resource the endpoint is: an absolute URI, or a context-relative path that is
resolved against the application URL as the request reaches it. A token is accepted only if it was
issued for this resource, is not expired and its grant is not revoked; the request then acts as the
person who authorized the client. Every refusal is a `401` with a
`WWW-Authenticate: Bearer` challenge naming the [protected resource metadata](#protected-resource-metadata)
of the endpoint, plus `error="invalid_token"` when a token was presented:

```
WWW-Authenticate: Bearer realm="tl-ai-demo", resource_metadata="https://host/app/.well-known/oauth-protected-resource/mcp"
```

A bearer value that does not have the format of an access token of this server is refused without
a database lookup, so the scheme can be configured beside the personal access token
authentication. When several schemes are configured on an endpoint, a refusal carries the
challenge of each of them, in the order of the configuration.

### Scopes

`scope-prefix` gives the resource scopes: the access token permissions
(`com.top_logic.element.accesstoken.AccessTokenPermissions` of `tl-element`) whose names start
with the prefix. The MCP and A2A endpoints use `agent-endpoints:`, the tool groups of the agent
tool access policy, contributed by `tl-ai-core`:

```xml
<oauth-access-token-authentication domain="oauth" resource="/mcp" scope-prefix="agent-endpoints:"/>
```

- The [protected resource metadata](#protected-resource-metadata) lists them in `scopes_supported`.
- The consent page offers the person those available to their account, with label, description
  and preselection of the permission (`OAuthAuthorizationServer.offeredScopes`). If the client asked
  for scopes of the resource in its `scope` parameter, only those are offered; a request naming
  only scopes the resource does not declare counts as one naming none.
- The grant stores the scopes the person chose, and a token of the grant carries them. A refresh
  does not widen them (see [tokens](#tokens)).
- The authenticator reports the scope of the grant with every request through
  `com.top_logic.service.openapi.server.authentication.GrantedScopes` (`tl-service-openapi-server`,
  a request attribute), where the endpoint reads it after the authentication. The agent endpoints
  limit the tool calls of the request to the chosen tool groups; the personal access token
  authentication reports the permissions of a token the same way.

Without `scope-prefix` the resource has no scopes: the consent page offers no choice, and the grant
and its tokens carry no scope.

The scheme describes its credential to the self-description of the endpoint (`EndpointCredential`
of `tl-service-openapi-server`): a *sign-in*, a token the client obtains by itself, with the URL
of the protected resource metadata. The MCP server card therefore requires no header, and the
`llms.txt` section of the MCP endpoint shows a `claude mcp add` command without credential.

## Protecting an endpoint of your own with access tokens and OAuth

A servlet of an application module - in the examples `/my-endpoint` - accepts the same credentials
as the MCP and A2A endpoints without code of its own for the authentication: a personal access
token, the OAuth sign-in of this server, and, for clients that can only send a login name and a
password, a personal access token as HTTP basic password.

**The permission.** Contribute the permission a client needs for the endpoint to the access token
permissions (`com.top_logic.element.accesstoken.AccessTokenPermissions` of `tl-element`). A person
then chooses it when creating a token (*Settings → Connected applications → New token*) and on the
consent page:

```xml
<config service-class="com.top_logic.element.accesstoken.AccessTokenPermissions">
	<instance>
		<permissions>
			<permission name="my-endpoint:submit"
				label="class.my.module.I18NConstants.PERMISSION_SUBMIT"
			/>
		</permissions>
	</instance>
</config>
```

A permission may `implies` others; a credential with it also has these.

**The schemes.** The service of the endpoint has an `<authentications>` property
(`ServerAuthentications` of `tl-service-openapi-server`) and a `<secrets>` property with elements
of the type `com.top_logic.service.openapi.server.authentication.conf.EndpointSecret` (for an API
key or the client credentials of an external OAuth server; the token schemes need none). All
three schemes name the same `scope-prefix`:

```xml
<authentications>
	<oauth-access-token-authentication domain="oauth" resource="/my-endpoint" scope-prefix="my-endpoint:"/>
	<personal-access-token-authentication domain="tokens" scope-prefix="my-endpoint:"/>
	<personal-access-token-basic-authentication domain="files" scope-prefix="my-endpoint:"/>
</authentications>
```

| Scheme | The client sends |
|--------|------------------|
| `<oauth-access-token-authentication>` | `Authorization: Bearer tloat_...`, an access token of this server for the `resource` |
| `<personal-access-token-authentication>` | `Authorization: Bearer tlpat_...`, a personal access token |
| `<personal-access-token-basic-authentication>` | `Authorization: Basic` with the login name of the account and a personal access token of that account as password |

`scope-prefix` is mandatory at both personal access token schemes: an application without it does
not start. They accept a token only if it has at least one permission starting with the prefix,
directly or implied; any other token is refused exactly like an unknown one. The basic variant
also refuses a login name that is not the one of the owner of the token (ignoring case) and the
password of the account; all its refusals are the same `401` with `WWW-Authenticate: Basic`, so a
client learns nothing about tokens of others. Unlike the password of the account, a token is
created for the client, can be revoked on its own and names what the client may do - a file
manager sending a login name and a password, say, gets a token instead of the password.

**The servlet.** Build the authenticator once from the configuration of the service
(`com.top_logic.service.openapi.server.authentication.EndpointAuthentication` of
`tl-service-openapi-server`), resolve the caller of every request with it, and demand the
permission of the operation:

```java
Authenticator authenticator =
	EndpointAuthentication.build("/my-endpoint/*", config.getAuthentications(), config.getSecrets());

EndpointAuthentication.Caller caller;
try {
	caller = EndpointAuthentication.resolve(authenticator, req, resp, MyEndpointServlet.class);
} catch (AuthenticationFailure ex) {
	ex.enhanceResponse(resp, req.getRequestURI());
	return;
}
if (caller == null) {
	// The credential names no account: never serve a request in system context.
	resp.sendError(HttpServletResponse.SC_FORBIDDEN);
	return;
}
if (!caller.requireScope("my-endpoint:submit", resp)) {
	return;
}
// Serve the request as caller.account().
```

- `build` combines the configured schemes, so a client presents any one of them; a refusal carries
  the challenge of each. Nothing configured gives an authenticator that answers every request with
  `503`; a scheme that cannot be created (a missing secret, say) authenticates nobody instead of
  being left out.
- `resolve` runs the authenticator in a system interaction of its own and refuses a
  [locked](doc:authentication#locked-accounts) account. The `Caller` carries the account, its login name and the
  `scopes` the credential grants: the permissions of the token or the scope of the OAuth grant,
  together with all the permissions they imply. A credential that names no scopes - an API key, an
  external bearer token - has `scopes` `null` and acts with what the roles of its account grant.
- `requireScope` lets a caller pass whose `scopes` contain the permission or are `null`. Otherwise
  it answers `403` with a bearer challenge naming the missing permission, and returns `false`:

```
WWW-Authenticate: Bearer realm="my-app",error="insufficient_scope",scope="my-endpoint:submit"
```

## Protected resource metadata

Creating the authenticator of an `oauth-access-token-authentication` registers its resource in
`com.top_logic.oauth.server.ProtectedResources`, whichever service builds it and whenever that
service starts. For each registered resource, the servlet answers the metadata (RFC 9728) at
`/.well-known/oauth-protected-resource` followed by the path of the resource relative to the
application, inside the context of the application:

```
GET /app/.well-known/oauth-protected-resource/mcp

{"resource":"https://host/app/mcp","authorization_servers":["https://host/app"],"scopes_supported":["agent-endpoints:model.read","agent-endpoints:data.read",...],"bearer_methods_supported":["header"]}
```

`resource` is the absolute resource URI, `authorization_servers` the issuer, `scopes_supported`
the [scopes](#scopes) of the resource. For a resource
configured as absolute URI, the path of the metadata is the path of that URI. A path no endpoint
accepts tokens for answers `404`.

RFC 9728 derives the location of the metadata by inserting the well-known path between host and
path of the resource (`https://host/.well-known/oauth-protected-resource/app/mcp`), which for an
application with a context path lies outside the application. A client therefore learns the
location from the `resource_metadata` of the challenge; a client that ignores the challenge finds
the metadata only for an application in the root context.

## Discovery by an MCP client

An MCP client configured with the endpoint URL alone (`claude mcp add --transport http <name>
https://host/app/mcp`) connects like this, shown with the requests of the MCP TypeScript SDK that
Claude Code uses:

1. `POST /app/mcp` without token - `401` with the challenge above.
2. `GET` the `resource_metadata` URL - the protected resource metadata. The client checks that its
   `resource` matches the endpoint URL.
3. The authorization server metadata of the issuer `https://host/app`. Following RFC 8414 the
   client tries `https://host/.well-known/oauth-authorization-server/app` first and then
   `https://host/.well-known/openid-configuration/app` - both outside the application, answered
   by whatever serves the root of the host (a `404` there lets the client go on) - and then
   `https://host/app/.well-known/openid-configuration`, which the application serves. The client
   requires the `issuer` of the document to equal the issuer of step 2 exactly. An application in
   the root context is found at the first URL. The development server of `tl-ide-jetty` sends the
   first URL to `/app/.well-known/oauth-authorization-server` (`307`); in production the server
   in front of the application does the same, see [behind a reverse proxy](#behind-a-reverse-proxy).
4. `POST /app/oauth/register` - dynamic client registration (or a client ID metadata document).
5. The browser opens `/app/oauth/authorize`; the person logs in on the consent page and allows the
   client.
6. `POST /app/oauth/token` - code with PKCE verifier and `resource=https://host/app/mcp`.
7. `POST /app/mcp` with `Authorization: Bearer tloat_...`; refreshed with the refresh token when
   it expires.

## Behind a reverse proxy

A client derives the well-known locations of an application at `https://host/app` by inserting
the well-known path before the context path (RFC 8414 and RFC 9728):
`https://host/.well-known/oauth-authorization-server/app`,
`https://host/.well-known/oauth-protected-resource/app/mcp`. These requests reach whatever serves
the root of the host, not the application. The server in front of the application forwards them
to the application, which serves the same documents below its context path:

| Requested at the host root | Served by the application |
|----------------------------|---------------------------|
| `/.well-known/<type>/app` | `/app/.well-known/<type>` |
| `/.well-known/<type>/app/<rest>` | `/app/.well-known/<type>/<rest>` |

The same rule covers every well-known type (`oauth-authorization-server`,
`openid-configuration`, `oauth-protected-resource`), so no list of names is needed. The other
rule: **an unknown path at the host root, `/.well-known/...` in particular, must not be redirected
to the application.** A client follows the redirect, receives the login page with status `200`
and fails to read it as metadata; with `404` it tries its next candidate URL.

Apache httpd (`mod_rewrite`, `mod_proxy`, `mod_proxy_http`), application at `/app` on
`localhost:8080`:

```apache
RewriteEngine On
# RFC 8414 / RFC 9728: /.well-known/<type>/app[/rest] -> /app/.well-known/<type>[/rest]
RewriteRule "^/\.well-known/([^/]+)/app(/.*)?$" "http://localhost:8080/app/.well-known/$1$2" [P,L]

ProxyPreserveHost On
ProxyPass        /app http://localhost:8080/app
ProxyPassReverse /app http://localhost:8080/app
```

nginx:

```nginx
# RFC 8414 / RFC 9728: /.well-known/<type>/app[/rest] -> /app/.well-known/<type>[/rest]
location ~ ^/\.well-known/([^/]+)/app(/.*)?$ {
    proxy_pass http://127.0.0.1:8080/app/.well-known/$1$2$is_args$args;
    proxy_set_header Host $host;
    proxy_set_header X-Forwarded-Proto $scheme;
}

location /app/ {
    proxy_pass http://127.0.0.1:8080/app/;
    proxy_set_header Host $host;
    proxy_set_header X-Forwarded-Proto $scheme;
}
```

Both forward rather than redirect, so the client receives the document at the URL it asked for.
The documents name the issuer and the resource as the application sees its own URL, so the host
the client uses must reach the application unchanged (`ProxyPreserveHost`, `Host`), or the
application names its public URL itself with the alias `%HOST%`; otherwise the client's check
that the `issuer` equals the issuer it asked for fails.

## Authorizations in the user interface

A grant is a connection of its person: `OAuthGrant` implements the model interface
`tl.accounts:Connection` of `tl-element` and derives its attributes from its own ones - the name
of the client as `connectionName`, the owner, the creation time, the kind *Sign-in* and the stored
scope as `connectionPermissions` - and `revoke()` deletes it. So the grants appear without a view
of their own:

- *Settings → Connected applications* (tab `connections` of `settings-tabs.view.xml` in
  `tl-layout-view`): the access tokens and the clients the logged-in person allowed, with name,
  kind, created and the granted scopes by label, and the command *Revoke*
  (`connectionRevoke($connection)`).
- *Administration → Access control → OAuth authorizations* (`oauth/admin-grants.view.xml` of
  `tl-oauth-server-view`, an overlay of `admin/admin.view.xml`): every grant of every account,
  revoked through the TL-Script function `oauthRevoke($grant)`.

Revoking is allowed to the owner of the grant and to administrators. A person reads the own grants through the technical role
`OAuthGrantOwner`, derived per grant from its `owner` by a role rule
(`tl-oauth-server.grants.config.xml`); the other types of the model are marked `internal`.

## Settings

Configured on the service `com.top_logic.oauth.server.OAuthAuthorizationServer`:

| Setting | Default | Meaning |
|---------|---------|---------|
| `access-token-lifetime` | `1h` | How long an access token is accepted. |
| `refresh-token-lifetime` | `30d` | How long a refresh token can be exchanged; each exchange starts it anew. |
| `authorization-code-lifetime` | `1min` | How long an authorization code can be exchanged. |
| `consent-page` | none | Context-relative path of the page on which a person decides about a request; contributed by `tl-oauth-server-view`. |
| `refusal-page` | none | Context-relative path of the page telling the person why a request is refused, with the query parameters `reason` and `detail`; contributed by `tl-oauth-server-view` (`oauth-refused.view.xml`). Without it, the authorization endpoint answers with a plain page of its own. |
| `pending-authorization-lifetime` | `10min` | How long a person has to decide about a request, logging in included. |
| `dynamic-client-registration` | `true` | Whether `/oauth/register` accepts registrations. |
| `private-use-redirect-schemes` | `true` | Whether a redirect URI with a private-use scheme (`com.example.app:/cb`) is accepted, see [clients](#clients); variable `%OAUTH_PRIVATE_USE_REDIRECT_SCHEMES%`, environment variable `tl_oauth_private_use_redirect_schemes`. |
| `client-id-metadata-documents` | `true` | Whether an `https` URL is accepted as client ID. |
| `client-metadata-fetcher` | `HttpClientMetadataFetcher` | How a metadata document is fetched. |
| `client-metadata-cache-size` | `1000` | Number of fetched documents kept in memory. |
| `client-metadata-cache-lifetime` | `1h` | How long a fetched document is used. |
| `refusal-reason-lifetime` | `10min` | How long the reason why a document was rejected or could not be fetched is kept for the refusal page; at most `client-metadata-cache-size` reasons are kept. |
| `max-registered-clients` | `1000` | Number of dynamically registered clients beyond which registration is refused. |
| `unused-client-lifetime` | `1d` | How long a registered client nobody authorized is kept after its registration. |
| `abandoned-client-lifetime` | `90d` | How long a registered client without authorizations is kept after its last use. |

The default fetcher `com.top_logic.oauth.server.HttpClientMetadataFetcher` (Apache HttpClient)
follows no redirect, uses no proxy, gives up after `timeout` (`5s`) and reads at most `max-size`
bytes (`5120`). Unless `allow-private-network` is set, it resolves the host once, refuses it if any
of its addresses is a loopback, link-local, private or other non-public address, and connects to
exactly the checked addresses (`PublicAddressDnsResolver`), so a name that resolves differently
between check and connection (DNS rebinding) cannot reach the internal network. TLS server name
indication and host name verification use the host name as usual.

```xml
<config service-class="com.top_logic.oauth.server.OAuthAuthorizationServer">
	<instance class="com.top_logic.oauth.server.OAuthAuthorizationServer"
		access-token-lifetime="30min"
		dynamic-client-registration="false"
	>
		<client-metadata-fetcher class="com.top_logic.oauth.server.HttpClientMetadataFetcher"
			allow-private-network="true"
		/>
	</instance>
</config>
```

## Clean-up

The scheduler task `com.top_logic.oauth.server.OAuthCleanUpTask` (*Clean up OAuth
authorizations*, contributed by the configuration of the module, hourly, once per cluster) calls
`OAuthAuthorizationServer.cleanUp(Instant)`, which removes:

- pending authorizations and authorization codes whose lifetime ended,
- access and refresh tokens whose lifetime ended; an exchanged refresh token is kept until then,
  so that presenting it again still revokes its grant,
- grants without a valid token: neither the client nor anybody else can use them any more,
- dynamically registered clients without a grant: one that was never used after
  `unused-client-lifetime` from its registration, any other after `abandoned-client-lifetime` from
  its last use (an authorization or a token refresh).

## Stored data

The model `tl.oauth.server` holds:

- `OAuthClient` - a dynamically registered client with its metadata, registration time and last
  use.
- `OAuthGrant` - the permission a person gave a client for one resource: client, resource, the
  scope the person chose, created, last used, hash of the code it was created from; a
  `tl.accounts:Connection`. Deleting it
  (`OAuthAuthorizationServer.revoke`, TL-Script `oauthRevoke`) revokes all its tokens; deleting
  the person deletes it.
- `OAuthToken` - an access or refresh token of a grant: hash, expiry, whether it is an exchanged
  refresh token, and the hash of the refresh token it replaced.
- `OAuthPendingAuthorization` - an accepted authorization request waiting for the decision on the
  consent page: hash of its identifier, client, redirect URI, PKCE challenge, resource, scope,
  state, expiry.
- `OAuthAuthorizationCode` - an issued, not yet exchanged code: hash, person, client, redirect URI,
  PKCE challenge, resource, expiry.

## API for an authorization endpoint

The authorization endpoint and its consent dialog use the service:

- `validateAuthorizationRequest(AuthorizationRequest, DiscoveryContext)` checks client, redirect
  URI, response type, PKCE challenge and resource, and returns a `ValidatedAuthorization`. A
  refusal is an `OAuthException`; `isRedirectable()` tells whether it may be sent to the redirect
  URI or must be shown to the person.
- `createPendingAuthorization(ValidatedAuthorization)` stores the accepted request and returns the
  identifier for the consent page; `pendingAuthorization(String)` reads it back.
- `offeredScopes(String, Person)` returns the scopes the person may grant in a pending
  authorization.
- `approve(String, Person, Collection<String>)` issues the code for the logged-in person and the
  chosen scopes (only offered ones are granted) and `deny(String)` refuses; both end the pending
  authorization and return the URI to send the browser to, with `iss` (outside a request only with
  `%HOST%` configured, see [answers to the redirect URI](#answers-to-the-redirect-uri)).
- `revoke(TokenRevocationRequest)` answers a [revocation by the client](#revocation-by-the-client);
  `revoke(OAuthGrant)` deletes a grant with its tokens.
- `issueCode(ValidatedAuthorization, Person)` issues the code once the person agreed.
