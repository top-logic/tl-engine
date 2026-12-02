---
description: Read before configuring how an application authenticates its requests to an external HTTP service (the <credentials> of LLM providers, web search, MCP client, A2A remote agents, embedder, DeepL, OpenAPI client, Gitea tool), or before writing an own HTTP consumer - HeaderCredentials, BasicCredentials, NoCredentials, ClientCredentialsProvider of tl-credential-oauth on the Nimbus SDK (client_secret, private_key_jwt, Kubernetes service account token), ManagedIdentityCredentials of tl-credential-azure on the Azure SDK (App Service, AKS workload identity, instance metadata service), DeviceLoginProvider for developers, BasicCredentials with user name and password in one secret (user:password, BasicCredentials.userPasswordSecret), an access token of a token provider as secret (SecretSource) e.g. as basic authentication password (x-access-token), CredentialProvider.create, RequestAuthentication, 401 handling (invalidate), client TLS as the separate consumer property tls (ClientTLSConfig, HttpClients.newBuilder); personal credentials of the acting person (CredentialProvider.isPersonal, ActingPerson.require, when a request or a run has an acting person, AbstractPersonalCredentialProviderTest).
order: 20
---

# Credential providers

A `CredentialProvider` adds the credentials to each outgoing HTTP request of a consumer (`authenticate(RequestAuthentication)`). The consumer neither knows nor keeps the credentials, so the administrator decides per service whether it sends a static key, a short-lived token or nothing at all. The providers read their own secrets from [secret sources](doc:credentials/secret-sources).

## Static credentials

### HeaderCredentials

A secret in a request header, optionally preceded by a scheme. The header defaults to `Authorization`:

```xml
<credentials class="com.top_logic.basic.credential.HeaderCredentials" scheme="Bearer">
	<secret name="tl_mcp_token"/>
</credentials>
```

An API key in a service-specific header, here from a mounted file:

```xml
<credentials class="com.top_logic.basic.credential.HeaderCredentials" header="x-api-key">
	<secret class="com.top_logic.basic.credential.FileSecretSource" path="/run/secrets/anthropic-api-key"/>
</credentials>
```

Other schemes and headers in use: `scheme="DeepL-Auth-Key"`, `header="X-Subscription-Token"` (Brave), `header="api-key"` (Azure OpenAI).

### BasicCredentials

HTTP basic authentication (RFC 7617) with a user name and a password:

```xml
<credentials class="com.top_logic.basic.credential.BasicCredentials" user="service-user">
	<password name="SERVICE_PASSWORD"/>
</credentials>
```

Without `user`, the password secret holds user name and password together in the form `<user>:<password>` of RFC 7617, so that both are kept and rotated as one secret, e.g. the credentials of a service account:

```xml
<credentials class="com.top_logic.basic.credential.BasicCredentials">
	<password name="my_service_account"/>
</credentials>
```

The secret is separated at its first `:`, so the password may contain `:`, the user name may not. A secret without `:` is reported as error when a request is authenticated; the message does not contain the secret. Code that writes such a secret, e.g. into a [writable secret store](doc:credentials/secret-stores#secrets-written-by-the-application), builds its content with `BasicCredentials.userPasswordSecret(user, password)`, which rejects a user name containing `:`.

The password may also be an access token, see [an access token as secret](#an-access-token-as-secret).

### NoCredentials

Sends the request without credentials - for a service without authentication, or behind a gateway on the same trusted network that adds them:

```xml
<credentials class="com.top_logic.basic.credential.NoCredentials"/>
```

A consumer with neither `credentials` nor an `api-key` uses `NoCredentials`.

## The api-key shorthand

Consumers whose service expects a static key in a known header accept an `api-key` next to `credentials`: the LLM providers, the search engines, the embedder of `tl-ai-index` and DeepL. The key is sent in the header the service expects (`x-api-key` for Anthropic, `api-key` for Azure OpenAI with `auth-scheme="API_KEY"`, `DeepL-Auth-Key` for DeepL, `Authorization: Bearer` otherwise):

```xml
<provider class="com.top_logic.ai.core.provider.anthropic.AnthropicProviderConfig" name="anthropic">
	<api-key name="tl_anthropic_api_key"/>
</provider>
```

is the same as

```xml
<provider class="com.top_logic.ai.core.provider.anthropic.AnthropicProviderConfig" name="anthropic">
	<credentials class="com.top_logic.basic.credential.HeaderCredentials" header="x-api-key">
		<secret name="tl_anthropic_api_key"/>
	</credentials>
</provider>
```

Configuring both is an error; the consumer does not start.

## OAuth client credentials

The OAuth providers `ClientCredentialsProvider` and `DeviceLoginProvider` live in the module `tl-credential-oauth` (`com.top-logic:tl-credential-oauth`, package `com.top_logic.credential.oauth`), which an application adds as dependency. The protocol is implemented by the [Nimbus OAuth 2.0 SDK](https://connect2id.com/products/nimbus-oauth-openid-connect-sdk): token requests, client authentication, signed assertions and discovery are Nimbus classes; the module adds the configuration, the token cache and the refresh token store.

`ClientCredentialsProvider` obtains an access token with the client credentials grant (RFC 6749 §4.4) and sends it as bearer token. The token is cached and renewed `renewal-margin` (default `30s`, at most half the lifetime) before it expires; a token without announced lifetime is assumed to live `default-token-lifetime` (default `5min`).

The authorization server is given by its `issuer` (the token endpoint is read from `<issuer>/.well-known/openid-configuration`) or directly by `token-url`. `scope` and additional `<parameters>` (e.g. `audience`, `resource`) select what the token is for. How the client proves its identity is its `client-authentication`, which the grant requires.

### With a client secret

```xml
<credentials class="com.top_logic.credential.oauth.ClientCredentialsProvider"
	issuer="https://login.example.com/realms/my-realm"
	client-id="my-app"
>
	<client-authentication class="com.top_logic.credential.oauth.ClientSecretAuthentication" method="basic">
		<secret class="com.top_logic.basic.credential.FileSecretSource" path="/run/secrets/my-app-client-secret"/>
	</client-authentication>
</credentials>
```

`method="basic"` (default, `client_secret_basic`) sends the secret as HTTP basic authentication, `method="post"` (`client_secret_post`) in the request body.

### With a private key (private_key_jwt)

The client signs a short-lived assertion with its private key (RFC 7523); only the public key is registered at the server, the private key never leaves the application:

```xml
<credentials class="com.top_logic.credential.oauth.ClientCredentialsProvider"
	issuer="https://login.example.com/realms/my-realm"
	client-id="my-app"
>
	<client-authentication class="com.top_logic.credential.oauth.PrivateKeyJwtAuthentication"
		algorithm="ES256"
		key-id="my-app-2026"
	>
		<private-key class="com.top_logic.basic.credential.FileSecretSource" path="/run/secrets/my-app-key.pem"/>
	</client-authentication>
</credentials>
```

The key is PKCS#8 PEM (`-----BEGIN PRIVATE KEY-----`) or a JSON web key (JWK) with its private part. `algorithm` is `RS256` (default) or another JWS algorithm matching the key type (`RS384`, `RS512`, `PS256`, `PS384`, `PS512`, `ES256`, `ES384`, `ES512`); `key-id` lets the server pick the key during a rotation; without it, the `kid` of a JWK is sent. A key pair:

```bash
openssl genpkey -algorithm EC -pkeyopt ec_paramgen_curve:P-256 -out my-app-key.pem   # ES256
openssl pkey -in my-app-key.pem -pubout                                               # public key to register
```

### With a Kubernetes service account token (workload identity)

The pod authenticates with its projected service account token, which the kubelet renews in a file; the application owns no secret at all. The authorization server trusts the cluster's token issuer for this client (see [Keycloak setup](doc:credentials/keycloak#kubernetes-workload-identity)):

```xml
<credentials class="com.top_logic.credential.oauth.ClientCredentialsProvider"
	issuer="https://login.example.com/realms/my-realm"
	client-id="my-app"
>
	<client-authentication class="com.top_logic.credential.oauth.ClientAssertionAuthentication">
		<assertion class="com.top_logic.basic.credential.FileSecretSource" path="/var/run/secrets/tokens/keycloak"/>
	</client-authentication>
</credentials>
```

The token file comes from a projected volume whose audience is the realm:

```yaml
spec:
  serviceAccountName: my-app
  containers:
    - name: app
      volumeMounts:
        - name: keycloak-token
          mountPath: /var/run/secrets/tokens
          readOnly: true
  volumes:
    - name: keycloak-token
      projected:
        sources:
          - serviceAccountToken:
              path: keycloak
              audience: https://login.example.com/realms/my-realm
              expirationSeconds: 3600
```

The assertion is read from the file for each token request, so the renewed token is used. `assertion-type` defaults to `urn:ietf:params:oauth:client-assertion-type:jwt-bearer`.

## Azure managed identity

Module `tl-credential-azure`, based on the Azure SDK for Java: `ManagedIdentityCredentials` requests the token with the `ManagedIdentityCredential` of `azure-identity`, which finds the identity of the platform from the environment variables Azure sets:

- App Service, Functions, Container Apps: `IDENTITY_ENDPOINT` / `IDENTITY_HEADER`.
- AKS with workload identity: `AZURE_TENANT_ID`, `AZURE_CLIENT_ID`, `AZURE_FEDERATED_TOKEN_FILE`, set by the workload identity webhook in the pod; the pod's service account token is exchanged at Microsoft Entra ID (`AZURE_AUTHORITY_HOST` selects another cloud).
- Otherwise (virtual machines, scale sets): the instance metadata service at `169.254.169.254`, or the host in `AZURE_POD_IDENTITY_AUTHORITY_HOST`.

The SDK reads these as environment variables (the AKS variables also as Java system properties), so the configuration names only the resource:

```xml
<credentials class="com.top_logic.credential.azure.ManagedIdentityCredentials"
	resource="https://cognitiveservices.azure.com"
/>
```

- `resource` is the service the token is for; the token is requested for the scope `<resource>/.default`.
- `client-id` selects a user-assigned identity; in AKS it overrides `AZURE_CLIENT_ID`.
- Access is granted in Azure by a role assignment, e.g. *Cognitive Services OpenAI User* for Azure OpenAI.
- Transient answers of the endpoint (404/410 during updates, 429, 5xx) are retried `max-attempts` times (default 3), starting with `retry-delay` (default `1s`) and doubling; an unreachable endpoint is reported at once. `connect-timeout` and `request-timeout` limit each request.
- The SDK caches the token, for the managed identity shared by all instances in the JVM, and renews it five minutes before it expires. `invalidate()` after a 401 rebuilds the SDK credential, which drops the token of the workload identity; a token of the metadata service or an App Service stays until its renewal, since these endpoints cache it themselves and never revoke it early.
- Error messages name the endpoint, the HTTP status and the error code and description of the response, never other content. The SDK's own log messages (logger `com.microsoft.aad.msal4j`) may quote a failed response.

## Device login for developers

`DeviceLoginProvider` authenticates with a personal access token of the developer, obtained by the device authorization grant (RFC 8628). It is meant for a developer's application calling the [credential gateway](doc:credentials/gateway) instead of holding a provider key:

```xml
<credentials class="com.top_logic.credential.oauth.DeviceLoginProvider"
	issuer="https://login.example.com/realms/my-realm"
	client-id="dev-gateway"
	scope="openid offline_access"
>
	<refresh-token-store class="com.top_logic.credential.oauth.FileRefreshTokenStore"/>
</credentials>
```

- The first request without a usable token starts the login and fails with a message - also logged as warning - naming the URL to open and the code to confirm. After the developer has confirmed in the browser, the next request is authenticated.
- The refresh token is kept in `~/.config/toplogic/oauth/<server>__<client>.json`, readable only by its owner (0600, directories 0700), replaced atomically. All applications of the developer against the same client share it, so one login serves all of them and a restart needs no new login.
- With the scope `offline_access`, the server issues an offline token that survives the end of the browser session; without it, the refresh token ends with the developer's login session at the server.
- A refresh token the server rejects is removed and a new device login starts.
- Neither the device code nor any token appears in a log or exception message.

## An access token as secret

The token providers `ClientCredentialsProvider`, `DeviceLoginProvider` and `ManagedIdentityCredentials` are also [secret sources](doc:credentials/secret-sources), whose secret is the current access token (without scheme), taken from the same cache and renewed in the same way as the token they send themselves. They can stand wherever a secret source is expected - as `password` of `BasicCredentials`, as `secret` of `HeaderCredentials` or as secret of an own service - with the configuration they have as credential provider.

A server that accepts a short-lived token as basic authentication password, e.g. git over HTTPS or a container registry (GitHub expects the user name `x-access-token`):

```xml
<credentials class="com.top_logic.basic.credential.BasicCredentials" user="x-access-token">
	<password class="com.top_logic.credential.oauth.ClientCredentialsProvider"
		token-url="https://auth.example.com/oauth/token"
		client-id="my-app"
	>
		<client-authentication class="com.top_logic.credential.oauth.ClientSecretAuthentication">
			<secret name="my_app_client_secret"/>
		</client-authentication>
	</password>
</credentials>
```

- `invalidate()` of `BasicCredentials` and `HeaderCredentials` is passed on to their secret source (`SecretSource#invalidate()`), so a request rejected with 401 drops the cached token and the repeated request obtains a new one. Static sources (variable, file, literal, named secret) ignore it. A token of the Azure instance metadata service or of an App Service is the exception, as for `ManagedIdentityCredentials` itself: the Azure SDK keeps it in its cache shared by the whole JVM until shortly before it expires (see [Azure managed identity](#azure-managed-identity)).
- Asking whether the secret is present (`SecretSource#lookup()`) answers only from the cache and never contacts the authorization server or starts a device login.
- The [secret overview](doc:credentials/secret-stores#checking-the-secrets-of-an-installation) lists the secrets a token provider uses, e.g. its client secret, not the provider itself.

## Client certificate (mutual TLS)

A client certificate secures the connection, not a single request, so it is not a credential provider: a consumer configures it in its property `<tls>` next to its `<credentials>`. The property is declared by the configuration mixin `ClientTLSConfig` and holds a `ClientTLS`, which hands over the TLS settings as an `SSLContext`. `SecretClientTLS` of the module `tl-credential-tls` takes the CA certificate, the client certificate and its key from secrets; the module documents it in its article `credentials/client-tls`.

## Personal credentials: the acting person

The providers above send credentials of the application: all persons use the same account in the other system. A personal provider sends the credentials of the person for whom the call acts, the acting person. `CredentialProvider.isPersonal()` tells which kind a provider is. The default is `false`, and the providers above are not personal.

A personal provider asks `ActingPerson.require()` (package `com.top_logic.util` of `tl-core`) for the acting person. The engine names an acting person in three cases only:

1. The person is present: a request from the browser window of a signed-in person. This is a command, the load of a view and the change of a field, in the React and in the classic user interface. A script that runs within such a request belongs to it, for example `aiAgentChat`.
2. A present person started the run: a chat run with a message of the person, an `aiAgentChatAsync` run and an `aiResearch` run started in a request of the person, a background job that a request of the person starts in its window (a job of a view with the work that follows it, the task of the progress dialog of the classic user interface), a detached subagent of such a run, and the turn that a finished subagent starts for its lead. This turn acts for the person of the last message in the window only if each subagent whose news it reads was started for this person.
3. A connector of the application proved the person for this message: a run that the connector started for the person with `ConnectorRun` (package `com.top_logic.ai.core.connector` of `tl-ai-core`), and a detached subagent of such a run. The engine trusts the proof of the connector: the connector proves the person for each message and never takes an identity from the text of a message.

A run takes over the acting person of the place that starts it. If that place has no acting person, the run has none.

The second and the third case end:

- with the end of the run. The run acts for the person also in the background: after the window is closed, after a sign-out and after the session timed out. The person stops the run with the stop button of the chat, with `aiAgentRunCancel`, with the cancel button of a job, or in the channel of a connector (`ConnectorRun.stop`).
- when the account of the person is locked or deleted. `require()` reads the newest committed version of the account at each call, so the next call of the run has no acting person. On another node of a cluster, a lock or delete takes effect after the next refetch of that node.

No acting person exists:

- in a system context,
- in a scheduled task, also with `approval-mode="MANUAL"`,
- in a request to the MCP, A2A or OpenAPI endpoint of the application,
- in each run that one of these starts, for example an `aiResearch` run of a scheduled script task or a subagent of a scheduled run,
- for the anonymous account, because all visitors share it.

A call in which another account acts than the acting person gets no credentials of the person, for example a step of a command in a system context or in `TLContextManager.inPersonContext`. Without an acting person, `require()` throws a `TopLogicException` with one of three reasons: no account acts; no present person started the run, or the account is locked or deleted; another account acts than the acting person.

### Rules of a personal provider

- It asks for the acting person at each call, also in `invalidate()`. It never keeps the person of an earlier call.
- Without an acting person, it refuses the call, also a call of `invalidate()`, with the `I18NRuntimeException` that `authenticate` declares, and adds nothing to the request. The message names the reason and the place where the person connects the account.
- It never falls back to a credential of the application or of another person.
- It never does its work on a background thread of a library: the engine knows the acting person only on its own threads. A worker thread of the engine gets the acting person with the other thread bindings (`BindingSnapshot`).

The test base class `test.com.top_logic.util.AbstractPersonalCredentialProviderTest` in the tests of `tl-core` checks these rules. The test of a provider extends it and implements `createProvider()` and `connect(Person)`.

### Consumers of a personal provider

A consumer can use a personal provider if it authenticates each request on the thread of its caller and never sends the credentials of one request with another request.

Another consumer must read `isPersonal()` and refuse a personal provider with a `ConfigurationError` when it is created, so that the application reports the misconfiguration at startup. These parts of the engine refuse a personal provider:

- the embedder, which computes the vectors of the search for all persons,
- the DeepL translation service,
- the client of an Azure Key Vault, whose secrets are secrets of the application,
- the MCP client (`HttpMcpTransport`). One connection to an MCP server serves all persons, and a request that the MCP library sends by itself carries the credentials of the last call. Personal credentials for an MCP server need one connection for each person. This is a separate change.

The message names the service.

### Use it in an application

There is no switch, and an application configures nothing for the acting person: the engine sets it in each request of a browser window and hands it over to the runs that it starts. An application that does nothing gets no change. `isPersonal()` is `false` by default, no provider of the engine is personal, and each consumer sends the credentials of the application as before.

To send the credentials of the person, an application writes a personal provider:

```java
public class PersonalTokenCredentials extends AbstractConfiguredInstance<PersonalTokenCredentials.Config>
		implements CredentialProvider {

	/** Configuration of {@link PersonalTokenCredentials}. */
	public interface Config extends PolymorphicConfiguration<PersonalTokenCredentials> {
		// No properties.
	}

	// Kept in memory for the example. A real provider keeps the tokens in a secure store.
	private final Map<Person, String> _tokens = new ConcurrentHashMap<>();

	/** Creates a {@link PersonalTokenCredentials} from configuration. */
	public PersonalTokenCredentials(InstantiationContext context, Config config) {
		super(context, config);
	}

	/** Called by the view in which a person connects the account of the other system. */
	public void connect(Person person, String token) {
		_tokens.put(person, token);
	}

	@Override
	public boolean isPersonal() {
		return true;
	}

	@Override
	public void authenticate(RequestAuthentication request) {
		// Refuses the call, with the reason, when no person acts.
		Person person = ActingPerson.require();
		String token = _tokens.get(person);
		if (token == null) {
			throw new I18NRuntimeException(I18NConstants.CONNECT_YOUR_ACCOUNT);
		}
		request.setHeader(AUTHORIZATION, BEARER + " " + token);
	}

	@Override
	public void invalidate() {
		_tokens.remove(ActingPerson.require());
	}
}
```

The application configures it as the `<credentials>` of a consumer that authenticates each request on the thread of its caller, for example a provider of `LLMProviderService`:

```xml
<provider class="com.top_logic.ai.core.provider.openai.OpenAICompatibleProviderConfig"
	base-url="https://llm.example.com"
	models="team-model"
	name="team"
>
	<credentials class="my.module.PersonalTokenCredentials"/>
</provider>
```

Its test extends `AbstractPersonalCredentialProviderTest` ([rules](#rules-of-a-personal-provider)).

### See it

The difference between the two cases shows in `tl-ai-demo` with a language model:

1. Write a personal provider in `tl-ai-demo` like the example above, but let `authenticate` send the key of the model for each person, after the call of `ActingPerson.require()`. Configure it as the `<credentials>` of the model provider in place of its `<api-key>`.
2. As `root`, send a message in the chat. The model answers: the chat run acts for `root`, and the provider adds the key.
3. As `root`, start the task `DailyEventBriefing` with *Run now* in the scheduler of the administration. The task acts as the agent account `agent-TL_SingleAgent`, and no person started it. The conversation of the task shows `No credentials available: This call needs the own account of a person, but no person started it, or the account of that person is locked or deleted.` No request goes to the model.

## A consumer of an HTTP service

An own consumer declares `credentials` and, if its service takes a static key in a known header, the `api-key` shorthand:

```java
/** @see #getApiKey() */
String API_KEY = "api-key";

/** @see #getCredentials() */
String CREDENTIALS = "credentials";

/**
 * The API key of the service, sent as bearer token. Configuring both an API key and
 * credentials is an error.
 */
@Name(API_KEY)
@Format(SecretSourceFormat.class)
PolymorphicConfiguration<? extends SecretSource> getApiKey();

/**
 * How the requests are authenticated, if not with an API key.
 */
@Name(CREDENTIALS)
@Nullable
PolymorphicConfiguration<? extends CredentialProvider> getCredentials();
```

`CredentialProvider.create` resolves the combination: the configured credentials, otherwise `HeaderCredentials` with the API key in the given header and scheme, otherwise `NoCredentials`; both together raise a configuration error naming the consumer:

```java
_credentials = CredentialProvider.create(context, "My service", config.getCredentials(), config.getApiKey(),
	CredentialProvider.AUTHORIZATION, CredentialProvider.BEARER);
```

The consumer builds its HTTP client once. If its configuration inherits `ClientTLSConfig`, it opens the connections with the configured client TLS (see [client certificate](#client-certificate-mutual-tls)):

```java
ClientTLS tls = context.getInstance(config.getTls());
_client = HttpClients.newBuilder(tls).build();
```

Each request is authenticated right before it is sent. `RequestAuthentication` adapts the request of the HTTP client: `RequestAuthentication.of(HttpRequest.Builder)` and `RequestAuthentication.of(HttpURLConnection)` for the JDK clients, a method reference such as `request::setHeader` for others. A 401 answer means the credentials were rejected - a cached token may have been revoked before its end - so the consumer invalidates them and repeats the request once:

```java
HttpResponse<String> response = send(uri, body);
if (response.statusCode() == HttpURLConnection.HTTP_UNAUTHORIZED) {
	_credentials.invalidate();
	response = send(uri, body);
	if (response.statusCode() == HttpURLConnection.HTTP_UNAUTHORIZED) {
		_credentials.invalidate();
	}
}

private HttpResponse<String> send(URI uri, String body) throws IOException, InterruptedException {
	HttpRequest.Builder builder = HttpRequest.newBuilder(uri).POST(BodyPublishers.ofString(body));
	_credentials.authenticate(RequestAuthentication.of(builder));
	return _client.send(builder.build(), BodyHandlers.ofString());
}
```

Repeat only a request that has had no effect yet - a streaming request before anything was streamed, an idempotent request. A provider without cache ignores `invalidate()`.
