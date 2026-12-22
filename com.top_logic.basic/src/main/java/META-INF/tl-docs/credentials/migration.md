---
description: Read when upgrading an application to the engine version with secret sources, secret stores and credential providers, or to the version without secrets in the configuration - a secret as attribute value or text content of a secret property rejected as configuration error (also in autoconf files of the Service Editor and for master-credential of LDAP), LiteralSecretSource, CryptSupportSecretSource, LiteralSecretStore / <literal-store> and the annotation @Encrypted removed, encrypt="true" in application properties as start error, {gcm} values in variables, system properties and JNDI to be replaced by the plain value, generated API keys (OpenAPI server, TokenEditor) stored in the writable secret store, h2_passwd for the existing development database ./tmp/h2, the datatype tl.admin:EncryptionFormat deleted by migration, the short form <api-key name="..."/> as NamedSecretSource resolved through the SecretStoreService (environment by default, @ServiceDependencies of an own service reading a named secret, explicit EnvironmentSecretSource where a variable is meant regardless of the store), the key variables tl_*_api_key and translation_api_key holding the plain key, the removed aliases %OPENAI_API_KEY%, %ANTHROPIC_API_KEY%, %MISTRAL_API_KEY%, %XAI_API_KEY%, %TRANSLATION_API_KEY%, the shipped configurations referencing the database, LDAP, mail, pac4j and blob storage secrets by name (h2_passwd, mysql_passwd, ..., ldap_credential, smtp_pass, imap_pass, tl_pac_secret, blob_connect) with the removed aliases %..._PASSWD%, %LDAP_CREDENTIAL%, %SMTP_PASS%, %IMAP_PASS%, %PAC_SECRET%, %BLOB_CONNECT%, development secrets of a local deployment (devel-secrets.xml in deploy/local/metaConf.txt: variables, files in ~/.top-logic/secrets), variables in plain form with the unencrypted: prefix still accepted, encrypted variable values decrypted only in the {gcm} format (the old unprefixed format is read as plain value), removed bearer-token-env-var (HttpMcpTransport) and token-env (A2A remote agent), vector index and search engine keys, and the Java API changes (getters returning PolymorphicConfiguration<? extends SecretSource>, DataSourceConfig#getDriverOptions, ServiceProviderInfo#createFromConfig, mcp-json-jackson3).
order: 50
---

# Migration

Every password, key and client secret of the engine is a [secret source](doc:credentials/secret-sources), named secrets live in the [secret store](doc:credentials/secret-stores) of the installation, and every HTTP consumer takes [credentials](doc:credentials/credential-providers). A configuration names its secrets and never holds one. What an application changes is collected here.

## No secret in the configuration

A configuration names its secrets and never holds one (see [the rule](doc:credentials#no-secret-in-the-configuration)). The forms that kept a secret in the configuration itself are gone; a configuration still using one of them stops the start of the application with an error naming the property or entry, never the value.

### A secret given as value of a secret property

An attribute value or text content of a secret property is a configuration error: a plain key (`api-key="unencrypted:sk-..."`), an encrypted value, an alias resolving to the secret (`api-key="%MY_KEY%"`), the `master-credential` of an LDAP server given as attribute, the `value` of an `<encrypted-option>` of a data source. The error reads, e.g.:

```
The property "api-key" must not hold a secret. Store the secret in the secret storage of the installation and reference it by its name: <api-key name="..."/>
```

Put the secret into the [secret store](doc:credentials/secret-stores) of the installation - by default the environment variable (or system property) of the same name, holding the plain value - and name it in the configuration:

```xml
<!-- Before -->
<provider class="com.top_logic.ai.core.provider.openai.ResponsesProviderConfig" name="openai"
	api-key="unencrypted:sk-..."
/>

<!-- After -->
<provider class="com.top_logic.ai.core.provider.openai.ResponsesProviderConfig" name="openai">
	<authentication>
		<api-key>
			<secret name="my_api_key"/>
		</api-key>
	</authentication>
</provider>
```

```bash
export my_api_key="sk-..."
```

The LDAP master credential:

```xml
<!-- Before -->
<security-device id="LdapSecurity" ... master-principal="cn=admin" master-credential="..."/>

<!-- After -->
<security-device id="LdapSecurity" ... master-principal="cn=admin">
	<master-credential name="ldap_credential"/>
</security-device>
```

A driver option of a data source:

```xml
<!-- Before -->
<encrypted-option name="password" value="..."/>

<!-- After -->
<encrypted-option name="password">
	<value name="my_db_password"/>
</encrypted-option>
```

A property that has no secret omits the element; an empty attribute value (`api-key=""`) is an error as well.

This also applies to the configurations the Service Editor stored in the `autoconf` folder of an installation (`WEB-INF/autoconf` or the folder named by `tl_autoconf_dir`): a file holding a secret as attribute value is edited by hand before the update - the secret moved to the store, the attribute replaced by the element naming it -, because the application does not start with it and the Service Editor is not available then. Search the `autoconf` files for the secret properties of the services (`api-key=`, `password=`, `secret=`, `master-credential=`, `<encrypted-option ... value=`).

### LiteralSecretSource and CryptSupportSecretSource

The secret sources keeping the secret in the configuration do not exist any more. An element with `class="com.top_logic.basic.credential.LiteralSecretSource"` (in a list of sources `<literal-secret>`) or `class="com.top_logic.base.security.util.CryptSupportSecretSource"` (`<crypt-support-secret>`) becomes a named secret:

```xml
<!-- Before -->
<password class="com.top_logic.basic.credential.LiteralSecretSource" value="..."/>
<master-credential class="com.top_logic.base.security.util.CryptSupportSecretSource" value="..."/>

<!-- After -->
<password name="smtp_pass"/>
<master-credential name="ldap_credential"/>
```

### LiteralSecretStore

The store `LiteralSecretStore` (`<literal-store>` in the `<stores>` of a `ChainSecretStore`) does not exist any more. Its secrets move to a store outside of the configuration, e.g. environment variables or the files of a directory:

```xml
<!-- Before -->
<store class="com.top_logic.basic.credential.ChainSecretStore">
	<stores>
		<env-store/>
		<literal-store>
			<secrets>
				<secret name="db_password" value="unencrypted:..."/>
			</secrets>
		</literal-store>
	</stores>
</store>

<!-- After -->
<store class="com.top_logic.basic.credential.ChainSecretStore">
	<stores>
		<directory-store id="directory" directory="/run/secrets"/>
	</stores>
</store>
```

with the file `/run/secrets/db_password` holding the plain password (or the variable `db_password`). The configuration changes the directory in the chain of the engine, which asks the variables first (see [changing the chain of the engine](doc:credentials/secret-stores#changing-the-chain-of-the-engine)).

### Encrypted application properties

An entry of the application properties marked with `encrypt="true"` stops the start with an error naming the key:

```
The entry 'my_db_password' ... is marked with encrypt='true'. A secret must not be part of the configuration: move it into the secret store of the installation and reference it by its name in the configuration of the service using it.
```

- An entry holding a secret is removed. The secret goes into the secret store, and the service configuration that used the entry names the secret instead (`<value name="my_db_password"/>`).
- An entry holding no secret keeps its value in plain text, without the attribute `encrypt`.

```xml
<!-- Before -->
<entry name="%MY_DB_PASSWORD%" value="{gcm}..." encrypt="true"/>
<entry name="%MY_DB_USER%" value="..." encrypt="true"/>

<!-- After: the password is the secret my_db_password (e.g. the variable of that name), the service names it -->
<entry name="%MY_DB_USER%" value="app"/>
```

### Encrypted values in the environment

An environment variable, system property or JNDI value holding a value encrypted with the configuration key (prefix `{gcm}`) is still decrypted, with a warning in the log (see [encrypted values in variables](#encrypted-values-in-variables)). Replace it by the plain value - as variable, container secret or file in the secret directory: the encryption only obscures the secret, since its key lies in the same installation, and the engine has no tool to produce such values any more. To find the plain value of an existing `{gcm}` value, decrypt it with the previous version of the application before the update (administration of the React UI, *System > Secrets*, *Decrypt value*).

### @Encrypted in own code

The annotation `@Encrypted` does not exist any more. An own configuration property holding a secret becomes a secret source property (see [secret sources](doc:credentials/secret-sources#a-secret-property-in-an-own-service)):

```java
// Before
@Encrypted
@Name(PASSWORD)
String getPassword();

// After
@Name(PASSWORD)
@Format(SecretSourceFormat.class)
PolymorphicConfiguration<? extends SecretSource> getPassword();
```

The service instantiates the source and asks it for the secret at each use, and declares the dependency on `SecretStoreService.Module`. Its configurations name the secret: `<password name="my_password"/>`.

### Generated API keys

A key generated in the Service Editor - the `api-key` of an `<api-key-server-secret>` of the OpenAPI server or of another property edited with the `TokenEditor` - was stored in the configuration. It is now stored in the writable secret store under a name, and the configuration names it:

```xml
<!-- Before -->
<api-key-server-secret domain="my-api" api-key="..."/>

<!-- After -->
<api-key-server-secret domain="my-api">
	<api-key name="my_api_key"/>
</api-key-server-secret>
```

Put the existing key into the secret store under that name (e.g. the variable `my_api_key`), so that the clients keep their key. The Service Editor generates a new key only if the installation has a writable store, e.g. a `<database-store/>` or a `<directory-store>` on a directory the application may write or create (see [secrets written by the application](doc:credentials/secret-stores#secrets-written-by-the-application)).

### The development database

The local development deployment (`devel-secrets.xml`) ships no password for the development database `./tmp/h2`. A database created with the former default password `password` needs the secret `h2_passwd` once: create the file `~/.top-logic/secrets/h2_passwd` containing `password`, or set the variable `h2_passwd=password`. Without the secret the database is opened without password; a new database is created without password.

### The datatype tl.admin:EncryptionFormat

The model datatype `tl.admin:EncryptionFormat` of the former encryption dialogs is deleted by the migration `Ticket_30335_delete_encryption_format` of `tl-element`. There is nothing to do.

## Named secrets and the secret store

An element without `class` attribute (`<api-key name="tl_openai_api_key"/>`) is a `NamedSecretSource`: it names the secret, and the secret store service of the installation (`SecretStoreService`) delivers it. The engine configures a store that first reads the system property or environment variable of that name - the same variable an element without `class` read before. A configuration using the short form therefore keeps working unchanged.

What changes:

- An installation that configures another store (a secret directory, Azure Key Vault) gets **all** named secrets from that store. A property that must keep reading a variable regardless of the store names its class: `<api-key class="com.top_logic.basic.credential.EnvironmentSecretSource" name="..."/>`, or the installation adds an override for that name.
- A configuration written by the Service Editor keeps the short form for a named secret; an `EnvironmentSecretSource` is written with its `class` attribute.
- A named secret is read through the started `SecretStoreService`. The services of the engine declare the dependency; an own service reading a secret adds `SecretStoreService.Module.class` to its `@ServiceDependencies`, and a test reading a named secret starts the service. Without it, reading the secret fails with "the secret store service is not started".
- Java code creating the configuration of an environment reference in code (`EnvironmentSecretSource.Config`) keeps reading that variable; code meaning a logical secret creates a `NamedSecretSource.Config` instead.

## Key variables hold the plain key

The engine configuration references the keys by secret name (`<api-key name="..."/>`); with the default store, the variable of that name holds the **plain key**. The form with the prefix `unencrypted:` that a variable read through one of the former aliases needed is still accepted - the prefix is stripped - so that existing environments keep working; an encrypted value is decrypted only in the authenticated format with the prefix `{gcm}` (see [encrypted values in variables](#encrypted-values-in-variables)):

| Variable | Read by |
|---|---|
| `tl_anthropic_api_key`, `tl_openai_api_key`, `tl_mistral_api_key`, `tl_xai_api_key`, `tl_qwen_api_key` | the LLM providers of the application (as configured in `tl-ai-demo`, `tl-ai-eval`), the vector index (`tl_mistral_api_key`) |
| `tl_brave_api_key`, `tl_tavily_api_key` | the search engines of `webSearch` |
| `translation_api_key` | `DeepLTranslationService` (`tl_basic.config.xml`) |

```bash
export tl_anthropic_api_key="sk-ant-..."                # documented form
export tl_anthropic_api_key="unencrypted:sk-ant-..."    # still accepted
```

The Eclipse launch `Start TL AI Demo.launch` passes the Eclipse variables `tl_*_api_key` on unchanged.

## Aliases referencing a key

The engine no longer defines the aliases `%OPENAI_API_KEY%`, `%ANTHROPIC_API_KEY%`, `%MISTRAL_API_KEY%`, `%XAI_API_KEY%` (formerly in `tl-ai-core.conf.xml`) and `%TRANSLATION_API_KEY%` (formerly in `tl_basic.xml`). A configuration using one of them (e.g. `api-key="unencrypted:%ANTHROPIC_API_KEY%"` or `api-key="%TRANSLATION_API_KEY%"`) names the secret instead, so that the key never becomes part of the configuration (see [why](doc:credentials#why-secrets-are-not-referenced-by-aliases)):

| Removed alias | Secret |
|---|---|
| `%OPENAI_API_KEY%` | `tl_openai_api_key` |
| `%ANTHROPIC_API_KEY%` | `tl_anthropic_api_key` |
| `%MISTRAL_API_KEY%` | `tl_mistral_api_key` |
| `%XAI_API_KEY%` | `tl_xai_api_key` |
| `%TRANSLATION_API_KEY%` | `translation_api_key` |

The variables of these names are unchanged; they hold the plain key.

Before:

```xml
<provider class="com.top_logic.ai.core.provider.anthropic.AnthropicProviderConfig" name="anthropic"
	api-key="unencrypted:%ANTHROPIC_API_KEY%"
/>
```

After:

```xml
<provider class="com.top_logic.ai.core.provider.anthropic.AnthropicProviderConfig" name="anthropic">
	<authentication>
		<api-key>
			<secret name="tl_anthropic_api_key"/>
		</api-key>
	</authentication>
</provider>
```

The same holds for DeepL:

```xml
<!-- Before -->
<instance class="com.top_logic.basic.translation.DeepLTranslationService" api-key="%TRANSLATION_API_KEY%" .../>

<!-- After -->
<instance class="com.top_logic.basic.translation.DeepLTranslationService" ...>
	<api-key name="translation_api_key"/>
</instance>
```

`tl-ai-demo` no longer defines `%BRAVE_API_KEY%`; a configuration copied from its `research.config.xml` uses `<api-key name="tl_brave_api_key"/>`.

An `autoconf` file the Service Editor wrote from such a configuration holds the resolved key as attribute value, which stops the start (see [a secret given as value](#a-secret-given-as-value-of-a-secret-property)). Replace it by the element naming the secret, or remove the property from the file when the configuration files name the same secret.

## A key given as element content

A value given as element content is a configuration error like an attribute value (see [a secret given as value](#a-secret-given-as-value-of-a-secret-property)), also when it is an alias:

```xml
<!-- Before -->
<secret>%MY_PAC_SECRET%</secret>

<!-- After -->
<secret name="tl_pac_secret"/>
```

The `api-key` of the search engines is no longer mandatory: a search engine may take `<credentials>` instead.

## Tokens of remote MCP servers and A2A agents

`HttpMcpTransport` no longer has `bearer-token-env-var`, a `<remote-agent>` of `A2AService` no longer has `token-env`. Both take credentials:

```xml
<!-- Before -->
<transport class="com.top_logic.ai.core.mcp.HttpMcpTransport" url="https://mcp.example.com/mcp"
	bearer-token-env-var="MY_MCP_TOKEN"
/>

<!-- After -->
<transport class="com.top_logic.ai.core.mcp.HttpMcpTransport" url="https://mcp.example.com/mcp">
	<credentials class="com.top_logic.basic.credential.HeaderCredentials" scheme="Bearer">
		<secret name="MY_MCP_TOKEN"/>
	</credentials>
</transport>
```

```xml
<!-- Before -->
<remote-agent name="other" card-url="https://other.example.com/a2a/agent/agent-card.json" token-env="OTHER_TOKEN"/>

<!-- After -->
<remote-agent name="other" card-url="https://other.example.com/a2a/agent/agent-card.json">
	<credentials class="com.top_logic.basic.credential.HeaderCredentials" scheme="Bearer">
		<secret name="OTHER_TOKEN"/>
	</credentials>
</remote-agent>
```

The MCP client of `tl-ai-core` needs the JSON mapper `io.modelcontextprotocol.sdk:mcp-json-jackson3` on the class path. `tl-ai-mcp-server` brings it; an application connecting to a remote MCP server without that module adds the dependency.

## Vector index

The vector index reads its key from the secret `tl_mistral_api_key`; neither `aiVectorIndexingConf.xml` nor `tl-ai-core.conf.xml` defines `%MISTRAL_API_KEY%` any more:

```xml
<!-- Before -->
<instance class="com.top_logic.ai.vector.index.VectorIndex" mistral-api-key="%MISTRAL_API_KEY%"/>

<!-- After -->
<instance class="com.top_logic.ai.vector.index.VectorIndex">
	<mistral-api-key name="tl_mistral_api_key"/>
</instance>
```

Without a key, the vector index is disabled with a warning instead of aborting the start of the application.

## Secrets of the shipped configurations

The configurations shipped with the engine reference their secrets by name and contain no default for them. The secret names are the names of the variables the aliases read before:

| Configuration | Property | Secret | Removed alias |
|---|---|---|---|
| `db-h2.config.xml`, `db-mysql.config.xml`, `db-postgresql.config.xml`, `db-oracle.config.xml`, `db-mssql.config.xml`, `db-db2.config.xml` | `<encrypted-option name="password">` of the pool `default` | `h2_passwd`, `mysql_passwd`, `postgresql_passwd`, `oracle_passwd`, `mssql_passwd`, `db2_passwd` | `%H2_PASSWD%`, `%MYSQL_PASSWD%`, `%POSTGRESQL_PASSWD%`, `%ORACLE_PASSWD%`, `%MSSQL_PASSWD%`, `%DB2_PASSWD%` |
| `devel-oracle.config.xml`, `devel-oracle-19.config.xml` | the same | `oracle_passwd`, `oracle19_passwd` | `%ORACLE_PASSWD%`, `%ORACLE19_PASSWD%` |
| `db-mssql.config.xml` | `<encrypted-option name="trustStorePassword">` | `mssql_trust_store_passwd` | `%MSSQL_TRUST_STORE_PASSWD%` |
| `db-mysql.config.xml` | `<encrypted-option name="clientCertificateKeyStorePassword">`, `<encrypted-option name="trustCertificateKeyStorePassword">` | `mysql_client_certificate_key_store_password`, `mysql_trust_certificate_key_store_password` | `%MYSQL_CLIENT_CERTIFICATE_KEY_STORE_PASSWORD%`, `%MYSQL_TRUST_CERTIFICATE_KEY_STORE_PASSWORD%` |
| `ldapConf.config.xml` | `master-credential` | `ldap_credential` | `%LDAP_CREDENTIAL%` |
| `tl-mail-smtp.config.xml` | `password` of `MailSenderService` | `smtp_pass` | `%SMTP_PASS%` |
| `MailConf.config.xml` | `password` of `MailReceiverService` | `imap_pass` | `%IMAP_PASS%` |
| `pac4j-azure`, `pac4j-generic`, `pac4j-google`, `pac4j-keycloak` (`.config.xml`) | `secret` of the OIDC client | `tl_pac_secret` | `%PAC_SECRET%` |
| configuration of the application | `connection-string` of the `AzureRepositoryContentReader` reading a former Azure document repository | `blob_connect` | `%BLOB_CONNECT%`, `%BLOB_USER%`, `%BLOB_PASS%` |

A missing `tl_pac_secret` does not prevent the start of the application: the OIDC client reads its secret when a login with it starts, and the login page does not offer the client while its secret is missing.

### The variables hold the plain value

With the default store, each secret is read from the variable (or system property) of its name. The variable holds the **plain** value; the form with the prefix `unencrypted:`, which a variable read through the aliases needed, is still accepted and the prefix is stripped, so that existing environments - containers, start scripts, `.mvn/jvm.config`, Eclipse launch configurations, JNDI entries, the site configuration of a build server - keep working unchanged:

```bash
export h2_passwd="my-password"                # documented form
export h2_passwd="unencrypted:my-password"    # still accepted
```

Files read by a `FileSecretSource` or `DirectorySecretStore` hold the plain value only.

### Encrypted values in variables

Before, the value of the variable was put into the attribute through the alias and decrypted there if it was encrypted. The default store decrypts a value in the authenticated format with the prefix `{gcm}` only:

- A value with the prefix `{gcm}` is decrypted, with a warning in the log once per variable. A value that cannot be decrypted is an error naming the variable; the overview of the secrets (*System > Secrets*) shows it as error.
- A value in the old encrypted format without prefix cannot be told apart from a plain value. It is passed on unchanged, e.g. as database password, and the login fails. Replace it with the plain value or keep the secret in a store for secrets (directory, key vault).

A `{gcm}` value is to be replaced by the plain value as well, see [encrypted values in the environment](#encrypted-values-in-the-environment).

### No default in a production installation

The aliases had defaults, e.g. `theautomatedappengine` for the H2 password of `db-h2.xml`, `your-password` for the LDAP credential, a placeholder connection string for the blob storage. The secrets have none: an installation that relied on such a default sets the secret (e.g. `h2_passwd=theautomatedappengine` for an H2 database created with the old default), otherwise the database refuses the login, the LDAP bind or the blob storage connection fails. *System > Secrets* lists which secrets are missing.

Secrets that are not set are left out where the consumer can do without them:

- An `encrypted-option` of a data source whose secret source does not hold the secret (`SecretSource#lookup()` answers `null`, e.g. an unset named secret) is left out of the driver options; the driver behaves as without the option. A warning in the log names the option and the secret, e.g. `Driver option 'password' is left out: its secret is not set (h2_passwd).` This makes the trust and key store passwords of `db-mssql.config.xml` and `db-mysql.config.xml` optional, as their empty aliases did before. The database password is left out the same way - the database then refuses the login, and the warning tells why. A secret that is present but cannot be read (an empty secret file, a vault denying access) still fails the connection.
- The SMTP and IMAP passwords: a password the store does not hold is sent empty, for a mail server without login, as the empty default of the alias did before.

### Development secrets of an application

The engine ships no secrets, neither for a production nor for a development deployment. A local development deployment lists `devel-secrets.xml` in the `metaConf.txt` of `deploy/local`, after `devel-h2.xml`; a secret is then read from a variable, otherwise from the file named like the secret in `~/.top-logic/secrets` (see [secret stores](doc:credentials/secret-stores#development-secrets)). The password `h2_passwd` of the development database `./tmp/h2` is one of them, see [the development database](#the-development-database). All applications of the engine and every application created by the archetype list it.

An application created before this version adds the line to its `deploy/local/webapp/WEB-INF/conf/metaConf.txt`; without it, its local deployment reads `h2_passwd` and all other secrets from the environment only. A developer keeps own keys formerly given as variables - e.g. `translation_api_key` for DeepL - in `~/.top-logic/secrets` or still as variables. The test configuration of the engine (`testingConnectionPool.config.xml`) holds the passwords of the test databases in a store of the tests.

### An application redefining one of the removed aliases

An application that set one of the removed aliases in its own configuration (e.g. `<entry name="%H2_PASSWD%" value="..."/>` in a deployment file) no longer reaches the password, because the shipped configuration does not read the alias any more. It removes the entry and provides the secret instead: as variable holding the plain value, in the store of its installation, or - for a development deployment - as file in `~/.top-logic/secrets` described above. An application that copied one of the shipped configurations with the alias switches the copy to the named form (`<value name="h2_passwd"/>`): an alias in a secret property is a value in the configuration and rejected (see [a secret given as value](#a-secret-given-as-value-of-a-secret-property)).

## Other passwords

The other secrets of the engine are secret source properties as well and take only the element forms: the `value` of an `<encrypted-option>` of a data source (`<value name="db_password"/>`), the `password` of `MailSenderService` and `MailReceiver`, the `secret` of the pac4j OIDC client, the `pepper` of `Argon2Hashing`, the Kafka SSL and SASL settings, the JMS passwords, the passwords and client secrets of the OpenAPI client and server. An attribute value of one of them is rejected, see [a secret given as value](#a-secret-given-as-value-of-a-secret-property).

## Java API

- A getter of a converted secret property returns `PolymorphicConfiguration<? extends SecretSource>` instead of `String`. Code reading the value instantiates the source once and asks it at each use:

  ```java
  // Before
  String password = config.getPassword();

  // After
  SecretSource password = context.getInstance(config.getPassword());   // null if not configured
  ...
  String value = password.getSecret();
  ```

  A setter takes the configuration of a source, e.g. a `NamedSecretSource.Config` naming the secret.
- `DataSourceConfig.getDriverOptions()` returns `Map<String, AbstractDriverOption>`; an entry is a `DriverOption` (`getValue()` as `String`) or an `EncryptedDriverOption` (`getValue()` as secret source).
- `ServiceProviderInfo.createFromConfig(Config)` takes no device id any more and holds no credential; `LDAPAccessService` reads the master credential when it opens a context and adds it with `withCredentials(String)`.
- `ReflectiveToolFactory` takes the tool as `<tool class="..."/>` element besides the `tool-class` attribute, so that a tool gets a configuration of its own - e.g. the `<credentials>` of `GiteaIssueTool`.
- The OpenAPI client authenticates through credential providers (`CredentialEnhancer`); `HTTPAuthenticationEnhancer`, `ClientCredentialEnhancer` and `TokenBasedEnhancer` no longer exist.
- An own HTTP consumer takes `credentials` (and an `api-key` shorthand) as described in [credential providers](doc:credentials/credential-providers#a-consumer-of-an-http-service); an own secret property as described in [secret sources](doc:credentials/secret-sources#a-secret-property-in-an-own-service).
