---
description: Read before letting an application use an external service with the account of each person (tl-service-sign-in) - contributing a service (PersonalService, ServiceSignInService.register / unregister, one or several accounts per person, a shared account, the check of the credentials, SignInTarget), using the stored sign-in for a request (SignIn.credentials, requireCredentials, SignInRequiredException, KeyUnavailableException), keeping an open connection per person (PersonalConnectionPool), the ways to sign in (TokenSignIn, PasswordSignIn, OAuthSignIn; label, description, hint, issuer, client-id, scope, client-authentication, authorization-parameters), how the application finds its client (client metadata document /service-sign-in/client, dynamic client registration RFC 7591, configured client-id), the redirect URI /service-sign-in/callback to register at the service (%HOST% / tl_host behind a reverse proxy, the SameSite of the session cookie), the dialog "Sign in to service" under Connected applications, the administration view Service sign-ins, the encrypted storage (tl.service.signin:ServiceSignIn, ServiceSignInSecret, key-secret), and the limits.
order: 80
---

# Sign-in of each person at a service

An application calls an external service with one account for all persons
([credential providers](doc:credentials/credential-providers)), or with the account each person has
there. The module `tl-service-sign-in` holds the second way: the administrator sets up a service, each
person signs in there once with their own account, and the application then uses the service on behalf
of this person only. The service answers with the rights of this person.

A module contributes the services. `tl-ai-core` contributes the MCP servers that run in the context of
the person (article `ai/mcp-sign-in`), `tl-ai-mail` the mail providers (article `ai/mail`).

## Contributing a service

A service implements `PersonalService`. The managed class that reads its configuration adds it with
`ServiceSignInService.getInstance().register(service)` when it starts, and removes it with
`unregister(service)` when it stops. It declares `ServiceSignInService.Module` in its
`@ServiceDependencies`.

| Method | Meaning |
|--|--|
| `name()` | The name in the configuration. The stored sign-ins belong to it. It is unique among all services of the application, whichever module contributes them: a second one of the same name is a configuration error. |
| `signIn()` | How a person signs in, a `SignIn` from the configuration, see [below](#ways-to-sign-in). |
| `kind()` | What kind of service it is, e.g. "MCP server", for the lists of sign-ins. |
| `address()` | The address the credentials are bound to. After a change the person signs in again, so credentials never go to another address. |
| `check(person, account, credentials)` | Tests new credentials at the service before they are stored: `ACCEPTED`, `REJECTED` or `FAILED` (no answer). |
| `disconnect(person, account)` | Closes what is open for the person, because the sign-in was removed or replaced. |
| `multipleAccounts()` | Whether a person can sign in with several accounts. The person then names the account, and each account is a sign-in of its own. |
| `sharedAccounts()` | Whether a person can use an account other than the one they sign in with, e.g. the mailbox of a team. The person signs in with their own account and names the shared one; the service decides whether they may use it. The sign-in belongs to the shared account, `credentials.user()` is the account that signs in. |
| `resource()` | The resource indicator (RFC 8707) of the token requests. Most authorization servers do not know it, so by default none is sent. |
| `discoverAuthorization()` | What the service says about its authorization server, for a sign-in without a configured `issuer` or `scope`. |

## Using a sign-in

`service.effectiveSignIn().credentials(person, service, account)` is a `CredentialProvider` that
authenticates each request with the stored sign-in of the person, and renews an OAuth access token when
it is due or was rejected. `ServiceSignInService.requireCredentials(person, SignInTarget.of(service, account))`
returns the credentials for a protocol other than HTTP. Both throw

- `SignInRequiredException`: the person has no usable sign-in. The person signs in (again). Remove the stored
  sign-in only if `isRejected()` says that the service rejected it: one that cannot be decrypted stays.
- `KeyUnavailableException`: the key of the sign-ins is missing. An administrator has to fix this; the
  sign-ins stay and work again once the key is back.

For a protocol other than HTTP, `signIn.usable(person, service, account, rejected)` returns credentials that
can be used now: it renews an OAuth access token that is due, or that is the `rejected` one. `secret()` is
the token, the access token or the password.

A service that keeps connections open keeps them in a `PersonalConnectionPool`: one connection per
person, service and account, opened when it is needed first, closed after a time without use, and at
most a given number of them. A connection carries the sign-in of one person only. It leaves the pool when
the service rejects the sign-in (`SignInRequiredException`), and `disconnect` closes it.

The service checks no rights. The caller asks for the sign-in of the person it works for, and never
shows or logs credentials.

## Ways to sign in

The configuration of a service holds a `<sign-in>`:

| Property | Meaning |
|--|--|
| `label` | The name of the service for the person. Without it, the person sees the name in the configuration. |
| `description` | What the service offers, in one sentence for a language model that uses it for a person. |
| `hint` | A note for the person who signs in, e.g. which account to use, or where to get a token. |

### Token

The person enters a token that the service issued to them, e.g. a personal access token:

```xml
<sign-in class="com.top_logic.service.signin.TokenSignIn">
	<hint>
		<en>In Gitea: Settings › Applications › Generate New Token</en>
		<de>In Gitea: Einstellungen › Anwendungen › Neues Token erzeugen</de>
	</hint>
</sign-in>
```

### Password

The person enters the name of their account at the service and its password, e.g. the address and the
password of a mailbox. The application signs in with them each time it opens a connection:

```xml
<sign-in class="com.top_logic.service.signin.PasswordSignIn">
	<hint>
		<en>Use the address and the password of your mailbox.</en>
		<de>Verwenden Sie die Adresse und das Passwort Ihres Postfachs.</de>
	</hint>
</sign-in>
```

### OAuth

The person signs in at the page of the service in a window of their own and agrees there. The
application uses the authorization code grant with PKCE (S256), a random `state`, and checks the `iss`
of the answer (RFC 9207).

| Property | Meaning |
|--|--|
| `issuer` | The authorization server. Without it, the one the service names. The endpoints come from the metadata of the authorization server (RFC 8414, else OpenID Connect Discovery), which must name the same issuer. |
| `scope` | What the sign-in asks for, split at spaces. Without it, what the service names. The token requests (the exchange of the code and the renewal) send no scope: the grant keeps the scope the person agreed to. |
| `client-id` | The client under which the application is registered at the authorization server. Needed only where the application cannot register itself, see below. |
| `client-authentication` | How the configured client authenticates, e.g. with a client secret, a named secret ([secret stores](doc:credentials/secret-stores)). Without it, the client is a public client, which PKCE alone protects. |
| `authorization-parameters` | Further parameters of the address of the sign-in page, for a service that asks for more than the protocol, e.g. `<parameter name="access_type" value="offline"/>`. A parameter that the sign-in sets itself (`client_id`, `redirect_uri`, `scope`, `state`, `response_type`, `code_challenge`, `code_challenge_method`, `resource`) is a configuration error. |

The application finds its client at the authorization server in this order:

1. The configured `client-id`.
2. Its client metadata document, when the metadata of the authorization server say
   `client_id_metadata_document_supported` and the address of the application is https. The client
   ID is the address of the document, `<address><context path>/service-sign-in/client`; the
   authorization server reads it without a session. It names the callback as the only redirect URI
   and a public client.
3. A dynamic registration (RFC 7591), when the metadata name a `registration_endpoint`. The
   application registers once per authorization server and redirect URI and keeps the client until
   it stops; each sign-in keeps the client it was issued to, with a secret the registration
   returned, so a renewal after a restart uses the same client. An authorization server that no
   longer knows the client (`invalid_client`) ends the sign-in like a refused refresh token.

Without any of these the sign-in fails with a message that asks for a `client-id`:

```xml
<sign-in class="com.top_logic.service.signin.OAuthSignIn"
	client-id="..."
	issuer="https://git.example.com/"
>
	<client-authentication class="com.top_logic.credential.oauth.ClientSecretAuthentication">
		<secret name="tl_gitea_oauth_client_secret"/>
	</client-authentication>
</sign-in>
```

A sign-in with `client-authentication` but without `client-id` is not set up yet (`isSetUp()`), e.g.
because the variable that holds the client ID has no value. A module does not register such a service,
so a shipped configuration can declare a service that an application switches on with a variable.

### The address to register at the service

For a configured `client-id`, the administrator registers the application at the service as an
OAuth application with the redirect URI

```
<address><context path>/service-sign-in/callback
```

for example `https://apps.example.com/my-app/service-sign-in/callback`. It is the same for all
services of the application. The address is the configured public address of the application, the alias
`%HOST%` (variable `tl_host`). Without it, the application takes scheme, host and port of the request
that starts the sign-in, after the proxy headers the servlet container applies. The address then always
holds the port, also the default one, e.g. `https://apps.example.com:443/my-app/service-sign-in/callback`.
Behind a reverse proxy that does not forward these headers, set `tl_host`: else the application sends a
redirect URI that the service does not know, and the service refuses the sign-in.

The return of the browser must reach the session of the person: the callback completes the sign-in
only for the person logged in to the session that started it. The return is a top-level `GET` from
the site of the service. The engine sets no `SameSite` on the session cookie, so the browser applies
its default (`Lax`) and sends the cookie. Keep it so: a container or proxy that sets
`SameSite=Strict` makes the callback arrive without the session, and the person sees the page "Nobody
is logged in".

## Connected applications

*Settings › Connected applications* lists the sign-ins of the person with the name (`label`, with the
account at a service that takes several), the kind of service with the sign-in method, and the time.
*Revoke* deletes the sign-in in the application and closes what is open at the service for the person.

The command *Sign in to service* offers the services at which the person has no usable sign-in, and
those that take several accounts. In its dialog the person picks the service, names the account where
the service takes several, and a shared account where the service allows one and the person wants to use
it, then enters the token or the password, or opens the page of the service. Until a service is picked,
the dialog shows only this choice; the `hint` shows when the service has one, the field of the token or
the password only for a sign-in that takes it. A service that takes no sign-in is not offered. An application without
such a service has no such command.

The credentials are tested at the service before they are stored. The dialog shows a refusal at the field
of the token or the password, which is empty then, and stays open.

With OAuth, the service sends the browser back to the callback, which exchanges the code for the
tokens. After a successful sign-in the window closes, else it shows the reason. The browser must allow
the pop-up.

## Storage and security

- A sign-in is an object of the type `tl.service.signin:ServiceSignIn`, a kind of
  `tl.accounts:Connection`. It holds the person, the service, the account there (`-` for a service with
  one sign-in per person), the method and the time. Deleting the person deletes the sign-in. A person
  sees only their own sign-ins.
- The credentials (the token; the password and the account that signs in; with OAuth: access token, refresh token, the time to renew them and the client they
  were issued to) are in the table `ServiceSignInSecret`, outside the model, encrypted with AES-GCM. The
  encryption binds the value to the person, the service, its address and the account: a copied value does
  not decrypt for another one.
- A changed address makes the stored sign-ins of the service unusable: the person is asked to sign in
  again. The new sign-in replaces the stored one. Until then, the stored one stays, *Connected
  applications* lists it, and it works again once the former address is back.
- The key is the named secret `key-secret` of `ServiceSignInService`, by default `tl_secret_store_key`,
  the key of the database secret store ([secret stores](doc:credentials/secret-stores)).
- A missing key, or one that cannot be read, deletes no sign-in. Until it is back, the services cannot be
  used on behalf of a person, and the log names the secret.
- A different key does not decrypt the stored credentials. As with a changed address, the persons sign in
  again, and the sign-ins not yet replaced work again once the former key is back.
- The log names each sign-in that does not decrypt once, and again only after a restart, or after it was
  replaced or worked in between.
- No script, view, export, agent or administrator reads credentials. No TL-Script function stores a
  sign-in: a script runs as the person, also the script of an agent, which could then store the
  credentials of an account of its choice.
- A sign-in starts only on input from the browser of the person. In the dialog, the fields of the token and the password take no
  input from a script or an agent, and the sign-in with OAuth starts only on a click that the browser
  sent. So an agent that operates the page can neither enter credentials nor start a sign-in with OAuth,
  which with a single sign-on at the service could complete without the person noticing.
- Credentials go into no log line and no message.

## Renewal of a sign-in with OAuth

- The application renews the access token with the refresh token shortly before it expires and after the
  service rejected it. One renewal at a time runs for each person, service and account on a cluster node.
  A new refresh token replaces the old one. A renewal that the authorization server refuses
  (`invalid_grant`) deletes the sign-in.
- A renewal changes the stored sign-in only while it is still the one the renewal started from. When the
  person signed in again meanwhile, or another node renewed the tokens, the newer sign-in stays and is
  used, also when the authorization server refuses the old refresh token.

## Administration

*Administration › Access control › Service sign-ins* lists the sign-ins of all persons (account, name and
kind of the service, its name in the configuration, the account there, time) and removes one, as *Revoke*
does for the person. It shows no credentials.

## Limits

- *Revoke* and the removal by an administrator delete the credentials in the application only. The
  application sends no revocation to the service (RFC 7009): the person revokes the access at the
  service.
- A started OAuth sign-in waits in the memory of the cluster node that started it, for ten minutes.
  The return of the browser must reach the same node (sticky sessions). A restart in between loses
  it: the person starts the sign-in again. A person has at most five started sign-ins at a time; a
  further one ends the oldest.
- Two cluster nodes can renew the tokens of one sign-in at the same time with the same refresh token.
  The store keeps the tokens of the renewal that commits first. The other node uses them, or, when
  both commits meet, its request fails once and the next one uses them. An authorization server that
  revokes all tokens of a sign-in when a used refresh token comes again (refresh token reuse
  detection) still ends the sign-in then: the person signs in again.
