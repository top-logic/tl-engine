---
description: Read before configuring how an application authenticates its requests to an external HTTP service (the <credentials> of web search, MCP client, A2A remote agents, embedder, DeepL, OpenAPI client, Gitea tool), or before writing an own HTTP consumer - HeaderCredentials, BasicCredentials, NoCredentials, ClientCredentialsProvider of tl-credential-oauth on the Nimbus SDK (client_secret, private_key_jwt, Kubernetes service account token), ManagedIdentityCredentials of tl-credential-azure on the Azure SDK (App Service, AKS workload identity, instance metadata service), DeviceLoginProvider for developers, BasicCredentials with user name and password in one secret (user:password, BasicCredentials.userPasswordSecret), an access token of a token provider as secret (SecretSource) e.g. as basic authentication password (x-access-token), CredentialProvider.create, RequestAuthentication, 401 handling (invalidate), client TLS as the separate consumer property tls (ClientTLSConfig, HttpClients.newBuilder), the authentication list of a consumer such as the LLM providers (AuthenticationConfig, <authentication> with api-key, header-credentials, basic-credentials, client-credentials, azure-managed-identity, client-tls entries, ApiKey, CombinedCredentials, Authentications.create).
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

Consumers whose service expects a static key in a known header accept an `api-key` next to `credentials`: the search engines, the embedder of `tl-ai-index` and DeepL. The key is sent in the header the service expects (`X-Subscription-Token` for Brave, `DeepL-Auth-Key` for DeepL, `Authorization: Bearer` otherwise):

```xml
<search-engine class="com.top_logic.ai.core.tools.web.BraveSearchEngine">
	<api-key name="tl_brave_api_key"/>
</search-engine>
```

is the same as

```xml
<search-engine class="com.top_logic.ai.core.tools.web.BraveSearchEngine">
	<credentials class="com.top_logic.basic.credential.HeaderCredentials" header="X-Subscription-Token">
		<secret name="tl_brave_api_key"/>
	</credentials>
</search-engine>
```

Configuring both is an error; the consumer does not start.

The LLM providers take the key as `<api-key>` entry of their [authentication list](#the-authentication-list) instead, sent in the header of their API (`x-api-key` for Anthropic, `api-key` for Azure OpenAI with `auth-scheme="API_KEY"`, `Authorization: Bearer` otherwise).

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
- The service `AzureRuntime` of the module (active with the module, no settings) owns the HTTP clients and thread pools of the Azure SDK and ends them when the application stops. It starts directly after the `SecretStoreService`, so a service depending on the secret store can request a token or read a Key Vault secret in its own start. A request while the service is not running is refused with an error.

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

- `invalidate()` of `BasicCredentials` and `HeaderCredentials` is passed on to their secret source (`SecretSource#invalidate()`), so a request rejected with 401 drops the cached token and the repeated request obtains a new one. Static sources (variable, file, named secret) ignore it. A token of the Azure instance metadata service or of an App Service is the exception, as for `ManagedIdentityCredentials` itself: the Azure SDK keeps it in its cache shared by the whole JVM until shortly before it expires (see [Azure managed identity](#azure-managed-identity)).
- Asking whether the secret is present (`SecretSource#lookup(phase)`) answers only from the cache and never contacts the authorization server or starts a device login.
- The [secret overview](doc:credentials/secret-stores#checking-the-secrets-of-an-installation) lists the secrets a token provider uses, e.g. its client secret, not the provider itself.

## Client certificate (mutual TLS)

A client certificate secures the connection, not a single request, so it is not a credential provider: a consumer configures it in its property `<tls>` next to its `<credentials>`. The property is declared by the configuration mixin `ClientTLSConfig` and holds a `ClientTLS`, which hands over the TLS settings as an `SSLContext`. `SecretClientTLS` of the module `tl-credential-tls` takes the CA certificate, the client certificate and its key from secrets; the module documents it in its article `credentials/client-tls`. A consumer with an [authentication list](#the-authentication-list) takes it as entry `<client-tls>` of that list.

## The authentication list

A consumer may take its whole authentication as one list `<authentication>` instead of separate `credentials`, `api-key` and `tls` properties; the LLM providers of `tl-ai-core` do. Its configuration inherits the mixin `AuthenticationConfig`. Each entry is one kind of authentication (`Authentication`, the common super type of `CredentialProvider` and `ClientTLS`) with its own options:

| Entry | Type | What it adds |
|---|---|---|
| `<api-key>` | `ApiKey` | The key in the header the service expects; the entry names only the secret. |
| `<header-credentials>` | `HeaderCredentials` | A secret in a header of its own choice. |
| `<basic-credentials>` | `BasicCredentials` | HTTP basic authentication. |
| `<client-credentials>`, `<device-login>` | OAuth providers of `tl-credential-oauth` | An access token. |
| `<azure-managed-identity>` | `ManagedIdentityCredentials` of `tl-credential-azure` | The token of the managed identity. |
| `<client-tls>` | `SecretClientTLS` of `tl-credential-tls` | A client certificate for the connection. |

A client certificate together with an API key:

```xml
<authentication>
	<client-tls>
		<cert name="my_service_cert"/>
		<key name="my_service_key"/>
	</client-tls>
	<api-key>
		<secret name="my_service_api_key"/>
	</api-key>
</authentication>
```

- An empty list sends the requests without authentication.
- All entries are applied together: the credentials of all entries are added to each request in their order, e.g. an API key and a gateway token in another header, or two `header-credentials` for two headers. A later entry setting the same header replaces the value of an earlier one.
- At most one entry may be a client TLS, since a connection presents one client certificate; a second one is a configuration error naming the consumer.

The consumer instantiates the list with `Authentications.create`, passing the header and scheme in which its service expects an API key (scheme `null` for the bare key). The result holds the credentials - `NoCredentials` for none, the one provider, or a `CombinedCredentials` asking all of them, which also passes `invalidate()` on to all and is available only if all are - and the client TLS, `null` if there is none:

```java
Authentications.Resolved authentication = Authentications.create(context, "My service",
	config.getAuthentication(), CredentialProvider.AUTHORIZATION, CredentialProvider.BEARER);
_credentials = authentication.credentials();
_client = HttpClients.newBuilder(authentication.tls()).build();
```

`Resolved.isAvailable()` tells whether the credentials and the client TLS material are available, see [a consumer of an HTTP service](#a-consumer-of-an-http-service) for their use per request.

In the editor, `<api-key>` is offered first among the types of a new entry (`@ImplementationClassDefault` of the property). The configuration of a consumer in a module that sees `com.top_logic` re-declares the property with the option function `AuthenticationImplementations`, which offers all entry types except `NoCredentials` - an empty list already means no authentication:

```java
@Override
@Options(fun = AuthenticationImplementations.class)
List<PolymorphicConfiguration<? extends Authentication>> getAuthentication();
```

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
