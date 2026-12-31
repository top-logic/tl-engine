---
description: Read before configuring a password, API key, client secret or token of a TopLogic service, or before letting an application call an external HTTP service with credentials - the rule that a configuration names its secrets and never holds one (an attribute value or text content of a secret property is a configuration error, no secret = omit the element), secret sources (NamedSecretSource resolved through the secret store of the installation, EnvironmentSecretSource, FileSecretSource, Azure Key Vault) and secret stores (SecretStoreService: environment, directory, chain, database, Key Vault) vs. credential providers (HeaderCredentials, ClientCredentialsProvider, DeviceLoginProvider, ManagedIdentityCredentials), the configuration forms, what the Service Editor writes, and why ${env:...} aliases for secrets are discouraged.
order: 40
---

# Secrets and credentials

An application holds secrets - database passwords, API keys of LLM and translation services, OAuth client secrets, mail passwords - and authenticates requests to external services with them. The engine keeps both apart in two concepts:

- A **secret source** (`com.top_logic.basic.credential.SecretSource`) delivers one secret. Any configuration property holding a password or key is a secret source. Usually it only names the secret (`<api-key name="tl_openai_api_key"/>`).
- A **secret store** (`com.top_logic.basic.credential.SecretStore`) holds the named secrets of an installation: environment variables, the files of a mounted directory, an Azure Key Vault. It is configured once per installation in the service `SecretStoreService` (also in the Service Editor), so the other service configurations are the same everywhere.
- A **credential provider** (`com.top_logic.basic.credential.CredentialProvider`) authenticates an outgoing HTTP request: with a static key from a secret source in a header, with HTTP basic authentication, with a short-lived OAuth access token, with the token of an Azure managed identity, or not at all when a gateway adds the credentials. Every HTTP consumer of the engine (web search, MCP client, A2A client, embedder, DeepL, OpenAPI client) takes a `<credentials>` element; the LLM providers take their whole authentication - API key, credential providers, client certificate - as one list `<authentication>` ([the authentication list](doc:credentials/credential-providers#the-authentication-list)).
  A service can instead be used with the account of each person, who signs in there once (article `credentials/service-sign-in` of tl-service-sign-in). An MCP server is such a service when its transport has a `<sign-in>` in place of `<credentials>`: each request then carries the token of the person the agent works for (article `ai/mcp-sign-in` of tl-ai-core).

A credential provider usually reads its own secrets from secret sources - the key of a `HeaderCredentials`, the client secret of a `ClientCredentialsProvider` - so one mechanism decides where every secret is kept.

## When a secret is read

A secret source is asked for the secret each time the consumer uses it; the consumer does not keep the value. The environment store looks the variable up on each call, a `FileSecretSource` re-reads its file when the file has been replaced, a Key Vault secret is fetched again after its cache time. A rotated secret therefore takes effect without a restart wherever the consumer reads it per use:

- HTTP consumers read their credentials for each request.
- The database pool reads a password for each new connection; the JMS clients and the mail receiver for each new connection to their server.
- The OIDC client secret of pac4j is read when a login with the client starts and before each token request, not at startup: the application starts without it. While it is missing, the login page does not offer the client, and a login started through its URL returns to the login page; once the secret is provided, the client is offered again without a restart. pac4j derives the authentication of its token requests from the secret and keeps it, so a changed secret makes the client load the provider metadata once more.
- A few consumers read the secret once when they start: the password pepper of `Argon2Hashing` and the Azure blob connection string. The documentation of each property says when it is read.

A credential provider that obtains tokens caches them until shortly before they expire. A request rejected with HTTP 401 makes the consumer drop the cached credentials and repeat the request once with fresh ones.

## Configuration forms

A secret property (declared with the `SecretSourceFormat`, see [secret sources](doc:credentials/secret-sources)) accepts these forms. The examples use the `api-key` of the embedder of `tl-ai-index`; every secret property works the same way, e.g. the `<secret>` of an `<api-key>` entry of an LLM provider.

| Form | Example | Secret kept |
|---|---|---|
| Named secret, short form | `<api-key name="tl_openai_api_key"/>` | in the [secret store](doc:credentials/secret-stores) of the installation, by default the variable of that name (system property, environment variable or JNDI value), plain |
| Environment variable, explicit class | `<api-key class="com.top_logic.basic.credential.EnvironmentSecretSource" name="tl_openai_api_key"/>` | in that variable, whatever the store of the installation |
| File | `<api-key class="com.top_logic.basic.credential.FileSecretSource" path="/run/secrets/openai-api-key"/>` | in the file, e.g. a Kubernetes or Docker secret |
| Azure Key Vault | `<api-key class="com.top_logic.credential.azure.KeyVaultSecretSource" vault-url="https://my-vault.vault.azure.net" secret-name="openai-api-key"/>` | in the key vault (module `tl-credential-azure`) |

An element without `class` attribute is a `NamedSecretSource`. The recommended form is the named secret: the installation decides once where its secrets live. An explicit source is the exception for a secret that lives apart from the others.

## No secret in the configuration

A configuration names its secrets, it never holds one. Every secret source is an element; the `SecretSourceFormat` of a secret property rejects a value:

- An attribute value (`api-key="sk-..."`) or a text content (`<api-key>sk-...</api-key>`) of a secret property - also an empty one - is a configuration error. The error names the property and the expected form `<api-key name="..."/>`, never the value.
- A secret is put into the [secret store](doc:credentials/secret-stores) of the installation - by default the environment variable named like the secret, holding the plain value - and referenced by that name.
- A property that has no secret, e.g. an optional key that is not used, omits the element.

The same holds for the application properties: an entry with `encrypt="true"` stops the start of the application with an error naming the key. A secret is referenced by name in the service configuration instead; any other value is written in plain text.

## The content of a variable or file

A variable or file read by a secret source or secret store holds the **plain secret**, without encryption. A variable may also hold the secret with the prefix `unencrypted:`; the prefix is stripped. A secret file may end with a line break; leading and trailing white space is not part of the secret.

The engine defines no alias holding a secret; its configurations reference every secret by name. An application that referenced a key through one of the former engine aliases (e.g. `%OPENAI_API_KEY%`) names the secret instead, see [migration](doc:credentials/migration#aliases-referencing-a-key).

## The Service Editor

The Service Editor stores the changes of a service configuration against the configuration files in a file of the application's `autoconf` folder; a property it does not change keeps following the configuration files. A secret property is written as element with the name, variable, path or vault secret of its source - the secret is never part of the file, so a stored configuration obeys the [rule above](#no-secret-in-the-configuration) like a hand-written one.

The editor preselects the named secret for a new mandatory secret and shows its name, not its value. A token the application itself defines (an API key of a client) is generated in the editor and written to the writable secret store of the installation under the configured name, see [generated tokens](doc:credentials/secret-sources#generated-tokens).

## Why secrets are not referenced by aliases

An alias defined as `<entry name="%MY_KEY%" value="${env:my_key}"/>` and used as `api-key="%MY_KEY%"` would read the same variable as `<api-key name="my_key"/>` with the default store. It is an attribute value of a secret property and therefore rejected (see [above](#no-secret-in-the-configuration)), for good reason:

- The alias is resolved once, when the configuration is loaded at startup. The secret would become part of the effective configuration, and a rotated key would need a restart.
- When the secret property is changed in the Service Editor, its effective value is written: the resolved key would end up in the `autoconf` file, which is often part of a deployment or of the source tree.

Aliases remain the right tool for non-secret values around a secret - the path of a secret file (`path="%SECRETS_DIR%/my-key"`), a token URL, a tenant id.

## The chapter

- [Secret sources](doc:credentials/secret-sources): each source, file reload, Key Vault, and how to declare a secret property in an own service.
- [Secret stores](doc:credentials/secret-stores): where the named secrets of an installation live, and how an installation configures it.
- [Credential providers](doc:credentials/credential-providers): each provider, the HTTP consumer pattern, OAuth client credentials, Azure managed identity, device login.
- [Credential gateway](doc:credentials/gateway): a central gateway holding the provider keys, so that neither developer machines nor application containers do.
- [Keycloak setup](doc:credentials/keycloak): the clients, roles and flows the gateway and the applications use.
- [Migration](doc:credentials/migration): what an application changes when it moves to secret sources and credential providers, and to configurations without secrets.
