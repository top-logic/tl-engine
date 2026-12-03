---
description: Read before deciding where the named secrets of an installation live (<api-key name="..."/> = NamedSecretSource) or checking which of them are missing (System > Secrets in the React admin, SecretReferences) - the service SecretStoreService (editable in the Service Editor) with its store (EnvironmentSecretStore default, DirectorySecretStore, LiteralSecretStore, ChainSecretStore, KeyVaultSecretStore of tl-credential-azure, the writable DatabaseSecretStore of com.top_logic with its key secret tl_secret_store_key), writing secrets from the application (WritableSecretStore, canStore, SecretStoreService#getWritableStore() / canStore / canRemove / store / remove, the writable DirectorySecretStore on a directory the application may write, shadowing by the stores in front of the writable store of a ChainSecretStore), prefix and per-secret overrides, development secrets (devel-secrets.xml / devel-secrets.config.xml of com.top_logic.basic: ChainSecretStore of env-store, directory-store on ~/.top-logic/secrets and literal-store with h2_passwd), putting its configuration into an installation-specific overlay (tl_config, autoconf), the @ServiceDependencies a service reading a named secret declares, and writing an own SecretStore.
order: 15
---

# Secret stores

A secret property of a service names its secret, it does not say where the secret is kept:

```xml
<api-key name="tl_openai_api_key"/>
```

An element without `class` attribute is a `NamedSecretSource`. Where the named secrets live differs between installations - environment variables on a developer machine, mounted files in a container, a vault in production - and is decided **once per installation** in the configuration of the service `SecretStoreService`, not in each secret property. The service configurations are therefore the same in every installation; only the configuration of the secret store service changes. It is edited in the Service Editor like any other service.

Names are written in snake case (`tl_openai_api_key`, `db_password`), the form environment variables use.

## Resolving a named secret

A `NamedSecretSource` asks the running `SecretStoreService` each time the secret is used:

1. If the service has an **override** for the name, its secret source delivers the secret.
2. Otherwise the **store** of the installation delivers it.

The engine configures the service in `tl_basic.config.xml` with the environment store:

```xml
<config service-class="com.top_logic.basic.credential.SecretStoreService">
	<instance class="com.top_logic.basic.credential.SecretStoreService">
		<store class="com.top_logic.basic.credential.EnvironmentSecretStore"/>
	</instance>
</config>
```

## A service reading a named secret

A named secret is read through the started `SecretStoreService`; while it is not started, reading the secret fails with an error naming the secret and the missing service - there is no fallback to the environment. A service whose configuration holds a secret - directly or nested, e.g. the `<credentials>` of an HTTP consumer - therefore declares a dependency on it, so that the secret store is started before and stopped after the service:

```java
@ServiceDependencies({
	ThreadContextManager.Module.class,
	SecretStoreService.Module.class
})
public class MyService extends ConfiguredManagedClass<MyService.Config<?>> {
```

The services of the engine reading secrets declare it: the connection pools, the translation service, the mail services, the LLM providers and the other HTTP consumers of the AI modules, the OpenAPI client and server, JMS, Kafka, pac4j, LDAP, the password hashing and the data access service (blob storage). A test reading a named secret starts the service, e.g. with `AbstractTypedConfigurationTestCase.suite(MyTest.class, SecretStoreService.Module.INSTANCE)`.

A secret that is not available fails its use with a message naming the secret and where it was looked for (the variable, the file, the vault), never the secret. The start of the application is not affected; only the consumer of the secret fails while it is missing.

## The stores

All stores are in `com.top_logic.basic.credential`, the Key Vault store in `tl-credential-azure`. Each store looks the secret up at the moment of use, so a rotated secret takes effect without a restart. Every store works in any thread, also in one without a context of its caller (a thread pool, a background thread); a caller opens no context of its own for reading, storing or removing a secret.

### EnvironmentSecretStore

The default. Reads the system property or environment variable named like the secret - a JNDI value of the application context first, then a system property, then an environment variable, the order of the `${env:...}` aliases. An empty variable counts as not set. The variable holds the plain secret; a value with the prefix `unencrypted:` is accepted as well and the prefix is stripped:

```bash
export tl_openai_api_key="sk-..."
```

A value encrypted with the configuration key in the authenticated format (prefix `{gcm}`, as written by the maintenance page `EncodeConfigurationValues.jsp`) is decrypted. The encryption only obscures the secret - the key is part of the application - so the application writes a warning to the log once per variable that holds an encrypted value; the plain value or a store for secrets (directory, key vault) is recommended. A `{gcm}` value that cannot be decrypted (modified, encrypted with another key) is an error naming the variable, not the value. A value in the old unauthenticated format without prefix cannot be told apart from a plain value and is read as plain secret.

### DirectorySecretStore

Reads each secret from the file named like the secret in one directory, e.g. a Kubernetes secret volume or Docker secrets under `/run/secrets`:

```xml
<store class="com.top_logic.basic.credential.DirectorySecretStore" directory="/run/secrets"/>
```

The secret `db_password` is the content of `/run/secrets/db_password`. The file is read like the file of a `FileSecretSource` (see [secret sources](doc:credentials/secret-sources#filesecretsource)): UTF-8, without surrounding white space, cached and read again when the file has been replaced. A missing file means that the store does not hold the secret; an empty or unreadable file is an error. A name that would leave the directory (`../x`) is rejected. A directory starting with `~/` lies in the home directory of the user running the application.

The store is writable (see [secrets written by the application](#secrets-written-by-the-application)) while the application may write the directory - the folder `~/.top-logic/secrets` of a developer, a directory of a Tomcat or Debian installation. A secret volume mounted read-only into a container (`/run/secrets` of Kubernetes or Docker) is not writable, so no secret can be written there. The decision follows the file system permissions at the moment of each call; there is no configuration option for it.

- `store` writes the secret as UTF-8 to a temporary file in the directory, created readable and writable for the owner only (`rw-------`, where the file system has POSIX permissions), and moves it over the file of the secret atomically, so a reader never sees a partial file.
- `remove` deletes the file.
- `canStore(name)` is `true` for a valid file name whose file is writable, or, if the file does not exist yet, whose directory is writable. A read-only file in a writable directory cannot be stored.
- The prefix of the store is part of the file name.

With Kubernetes, the keys of the secret object are the secret names:

```yaml
volumes:
  - name: app-secrets
    secret:
      secretName: app-secrets   # keys: tl_openai_api_key, db_password
```

### LiteralSecretStore

Keeps the secrets in the configuration itself, for a test system without secret infrastructure. Each value is an encrypted configuration value (or a plain value with the prefix `unencrypted:`) and is written encrypted:

```xml
<store class="com.top_logic.basic.credential.LiteralSecretStore">
	<secrets>
		<secret name="db_password" value="unencrypted:test-password"/>
	</secrets>
</store>
```

### ChainSecretStore

Asks several stores in turn; the first store holding the secret delivers it. A store that holds the secret but cannot deliver it - an empty file, a vault denying access - is an error and does not fall through to the next store. If no store holds it, the error names the secret.

```xml
<store class="com.top_logic.basic.credential.ChainSecretStore">
	<stores>
		<directory-store directory="/run/secrets"/>
		<env-store/>
	</stores>
</store>
```

Inside `<stores>` the tag names are `env-store`, `directory-store`, `literal-store`, `chain-store`, `database-store` and `azure-key-vault-store`.

### KeyVaultSecretStore (Azure)

Module `tl-credential-azure`. Keeps all named secrets in one Azure Key Vault:

```xml
<store class="com.top_logic.credential.azure.KeyVaultSecretStore"
	vault-url="https://my-vault.vault.azure.net"
/>
```

- Key Vault names allow only letters, digits and dashes, so the store replaces each underscore by a dash: the secret `tl_openai_api_key` is the vault secret `tl-openai-api-key`. A name that still contains other characters is rejected.
- The requests are authenticated with the managed identity of the machine, container app or pod; the identity needs the role *Key Vault Secrets User* on the vault. `<credentials>` selects another identity, exactly as for the `KeyVaultSecretSource` (see [secret sources](doc:credentials/secret-sources#keyvaultsecretsource-azure)); a request rejected with 401 is repeated once with fresh credentials.
- `cache-time` (default `5min`) is how long a read secret - and the absence of a secret - is kept. A rotated or newly created secret is seen after this time at the latest.
- A secret that does not exist in the vault (HTTP 404) is not held by the store, so a `ChainSecretStore` asks its next store. Any other failure (403, vault unreachable) is an error naming the vault and the secret.
- `connect-timeout` and `request-timeout` limit the requests to the vault.

## Secrets written by the application

A secret that the application itself receives - an access token a user enters in the UI - is written to a `WritableSecretStore`. It is a `SecretStore` with two more operations:

- `store(name, secret)` stores the secret under the name, replacing a secret of that name.
- `remove(name)` removes it and answers whether the store held it.
- `canStore(name)` answers whether a secret of this name can be written and is then delivered under the name, e.g. `false` for a read-only file of a `DirectorySecretStore`. The answer reflects the current state; the default is `true`.

A written secret is read like every other named secret, through a `NamedSecretSource` or `SecretStoreService#getSecret(name)`; a consumer cannot tell where it lives. The plain secret is never cached, logged or put into an exception message.

The writable store of the installation is `SecretStoreService.writableSecretStore()` (instance method `getWritableStore()`): the configured store if it is writable, the first writable store of a `ChainSecretStore` otherwise, with the prefix of the chain applied to the names. It is `null` if the installation has no writable store; a feature writing secrets reports that as a configuration error. An override of the service for a name takes precedence over a written secret of that name.

The writable store of a `ChainSecretStore` is looked for on each call, so a `DirectorySecretStore` that becomes writable is used from then on. A store in front of it in the chain takes precedence for the names it holds: a secret written under such a name would never be delivered, so `canStore(name)` of the chain's writable store answers `false` for it. A store in front that fails to look the name up (an empty file, a vault denying access) counts as holding it.

A feature writing secrets goes through the service, which applies all of these rules:

- `SecretStoreService#canStore(name)` is `false` if an override is configured for the name, if there is no writable store, or if the writable store cannot store the name. A UI offers to set a secret only for such a name.
- `SecretStoreService#storeProblem(name)` (static `storeSecretProblem(name)` for the started service) is the reason why `canStore(name)` is `false`, as message key, or `null`; a UI shows it as tooltip of its disabled command, e.g. the `TokenEditor` (see [generated tokens](doc:credentials/secret-sources#generated-tokens)).
- `SecretStoreService#canRemove(name)` additionally requires the writable store to hold the secret. A secret delivered by a store behind the writable store (e.g. a value in the configuration behind a writable directory) can be overwritten but not removed. A UI offers to remove a secret only for such a name.
- `SecretStoreService#store(name, secret)` and `remove(name)` refuse a name `canStore` rejects with an error naming the reason (override, no writable store, not storable), and otherwise write to the writable store.
- The static accessors `SecretStoreService.canStoreSecret(name)`, `canRemoveSecret(name)`, `storeSecret(name, secret)` and `removeSecret(name)` do the same on the started service.

### DatabaseSecretStore

Module `com.top_logic`. Keeps the written secrets in the database of the application, so they are shared by the nodes of a cluster and backed up with the database:

```xml
<config service-class="com.top_logic.basic.credential.SecretStoreService">
	<instance class="com.top_logic.basic.credential.SecretStoreService">
		<store class="com.top_logic.basic.credential.ChainSecretStore">
			<stores>
				<env-store/>
				<directory-store directory="/run/secrets"/>
				<database-store key-secret="tl_secret_store_key"/>
			</stores>
		</store>
	</instance>
</config>
```

- Each secret is a row of the table `StoredSecret` (name and cipher text). The table is declared in `SecretMeta.xml` of the type system `Default`; on an existing database the knowledge base creates it at startup, no migration is needed. The table is not versioned, so a replaced or removed secret leaves no cipher text behind. Its rows are no model objects: they have no model type and cannot be reached through TL-Script, the model or the generic UI.
- The secret is encrypted with `AuthenticatedEncryption` (AES/GCM); the cipher text is bound to the name of the secret. A cipher text that does not authenticate - modified, written with another key, copied from another row - is an error naming the secret.
- The key is the named secret `key-secret` (default `tl_secret_store_key`), the Base64 encoding of an AES key of 128, 192 or 256 bits (`openssl rand -base64 32`). It is never stored in the database: the other stores of the chain or an override deliver it. The store never holds its own key and holds no secret while it fetches the key. A missing or invalid key is an error naming the key secret. Losing the key makes all written secrets unreadable.
- While the knowledge base is not started the store holds no secrets, so it is placed last in the chain, behind the stores delivering the key and the secrets needed at startup (the database password).
- Each `store` and `remove` runs in a transaction of its own.

## Prefix

Every store takes a `prefix` put in front of the name, so that several installations can share one store:

```xml
<store class="com.top_logic.basic.credential.EnvironmentSecretStore" prefix="prod_"/>
```

The secret `db_password` is then read from the variable `prod_db_password` (in Key Vault: `prod-db-password`). The prefix of a `ChainSecretStore` is put in front of the name before its stores (with their own prefixes) are asked.

## Overrides

A single secret that lives apart from the others gets an override with any secret source:

```xml
<config service-class="com.top_logic.basic.credential.SecretStoreService">
	<instance class="com.top_logic.basic.credential.SecretStoreService">
		<store class="com.top_logic.basic.credential.DirectorySecretStore" directory="/run/secrets"/>
		<overrides>
			<override name="db_password">
				<source class="com.top_logic.basic.credential.FileSecretSource" path="/etc/db/password"/>
			</override>
			<override name="translation_api_key" source="unencrypted:test-key"/>
		</overrides>
	</instance>
</config>
```

The `source` takes all forms of a secret property; `<source name="other_secret"/>` makes the name an alias of another named secret. An override referring back to itself is reported as error.

## Development secrets

The configurations shipped with an application contain no secrets, not even defaults, so that an installation without a secret notices it. A local development deployment reads its secrets through `devel-secrets.config.xml` of `com.top_logic.basic`, which the `metaConf.txt` of `deploy/local` lists as `devel-secrets.xml`:

```xml
<config service-class="com.top_logic.basic.credential.SecretStoreService">
	<instance class="com.top_logic.basic.credential.SecretStoreService">
		<store class="com.top_logic.basic.credential.ChainSecretStore">
			<stores>
				<env-store/>
				<directory-store directory="%DEVEL_SECRETS_DIR%"/>
				<literal-store>
					<secrets>
						<secret name="h2_passwd" value="unencrypted:password"/>
					</secrets>
				</literal-store>
			</stores>
		</store>
	</instance>
</config>
```

- A system property or environment variable named like the secret takes precedence.
- Otherwise the file named like the secret in the folder `~/.top-logic/secrets` of the developer delivers it (alias `%DEVEL_SECRETS_DIR%` in `devel-secrets.xml`; the variable `tl_devel_secrets_dir` moves it). The folder is shared by all workspaces and applications of the developer and lies outside every project, so a real key never ends up in a repository:

  ```
  ~/.top-logic/secrets/translation_api_key    <DeepL API key>
  ~/.top-logic/secrets/tl_pac_secret          <client secret of the Keycloak demo client>
  ```

  A missing folder is no error; its secrets are then missing.
- Otherwise the value in the configuration: only the password `password` of the development database `./tmp/h2`, so that a fresh checkout starts without any setup.
- Files named `devel-*` are not packaged into the web application, and a production deployment (`deploy/prod`) does not list them.
- The configuration is the only `SecretStoreService` fragment of the deployment: two fragments both configuring a `ChainSecretStore` would append their stores to one chain.

Applications created by the archetype list `devel-secrets.xml` in the `metaConf.txt` of `deploy/local`.

## The configuration in an installation

The configuration of the secret store service belongs to the installation, not to the application:

- **Service Editor**: the administrator edits the *Secret storage* service like any other service; the editor stores the configuration in the `autoconf` folder of the installation (see below). The service is restarted to apply it; the services depending on it are restarted with it.
- **`tl_config`**: the system property (or JNDI value) `tl_config` names an additional configuration file, loaded last. A file whose name ends with `.config.xml` is a typed configuration and may hold the service configuration directly. A file `local.conf.xml` (aliases, as generated by the application archetype with `-Dtl_config=local.conf.xml` in `.mvn/jvm.config`) brings a typed companion `local.conf.config.xml` from the same directory. The property may also be given per context path as `<context>_tl_config` (`ROOT_tl_config` for the root context).
- **`autoconf`**: every `*.config.xml` of the folder named by `tl_autoconf_dir` (or of `WEB-INF/autoconf`) is loaded.

The fragment is an ordinary typed configuration:

```xml
<?xml version="1.0" encoding="utf-8" ?>

<application config:interface="com.top_logic.basic.config.ApplicationConfig$Config"
	xmlns:config="http://www.top-logic.com/ns/config/6.0"
>
	<services>
		<config service-class="com.top_logic.basic.credential.SecretStoreService">
			<instance class="com.top_logic.basic.credential.SecretStoreService">
				<store class="com.top_logic.credential.azure.KeyVaultSecretStore"
					vault-url="https://my-vault.vault.azure.net"
				/>
			</instance>
		</config>
	</services>
</application>
```

The `store` of the fragment replaces the environment store of the engine; its overrides are added to those of the engine configuration.

## Checking the secrets of an installation

The administration of the React UI lists all secrets the configurations of the running services refer to under *System > Secrets*: per service the property holding the secret (`providers[anthropic] / credentials / secret`), the kind of source, how it identifies the secret (the name, the variable, the file, the vault secret; a secret kept in the configuration only as such), for a named secret the override or the store delivering it, and whether it is available. A secret is *missing* when its source does not hold it - an undefined variable, a file that does not exist, a name neither an override nor the store knows - and an *error* when it is present but cannot be read, e.g. an empty file. The secret itself is never shown.

`SecretReferences.ofServices()` collects these `SecretReference`s, walking the configuration each service was started with through all nested items, lists and maps; `SecretReferences.of(service, config)` does the same for one configuration. It tells a missing secret from an unreadable one by `SecretSource#lookup()`, which answers `null` for an absent secret (for a named secret through `SecretStoreService#lookup(String)`), and describes the source by `SecretSource#reference()`. An own source overrides both, so that its secrets are reported precisely; without them, any failure counts as error and the reference stays empty. A source that is itself a `CredentialProvider`, e.g. a token provider used as [secret](doc:credentials/credential-providers#an-access-token-as-secret), is not listed: it issues its secret from other secrets, which are listed on their own.

## Explicit sources as the exception

An element with `class` attribute selects a secret source for this one property, regardless of the store: an `EnvironmentSecretSource` reads a variable on purpose, a `FileSecretSource` a given file, a `KeyVaultSecretSource` one secret of a particular vault, an attribute value is a secret kept in the configuration (see [secret sources](doc:credentials/secret-sources)). Prefer the named form and an override in the secret store service: the service configuration then stays the same in every installation.

## An own store

A store implements `SecretStore`: `lookup(name)` returns the secret, or `null` if the store does not hold it, and throws an `I18NRuntimeException` if it holds the secret but cannot deliver it; `getSecret(name)` turns `null` into an error. Deriving from `AbstractSecretStore` adds the `prefix`: the subclass implements `lookupKey(key)` and `missing(key)` (the error for a secret it does not hold). A store asking a remote service caches the secrets itself, like `KeyVaultSecretStore` does with `KeyVaultClient`. A store the application writes to implements `WritableSecretStore` and overrides `canStore(name)` if writing can fail for some names or at some times; a store that is writable only under some condition returns a writable view from `SecretStore#getWritableStore()`, or `null`, like `DirectorySecretStore` does. A store composed of other stores overrides `SecretStore#getWritableStore()` to expose a writable one of them, like `ChainSecretStore` does.
