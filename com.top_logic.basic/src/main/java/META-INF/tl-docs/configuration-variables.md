---
description: Read before defining or setting a configuration variable (alias such as %STORAGE_PATH%) - the alias section of the XML configuration, ${env:NAME:default} references, the implicit environment name tl_<name> of an alias without such a reference, values stored in the application (variables.properties in the autoconf folder), the order of precedence, and the AliasManager API (getDefinition, AliasDefinition with its defining configuration file, AliasSource, storeValue), and the administration view Configuration and environment showing them.
order: 35
---

# Configuration variables (aliases)

A configuration variable (alias) is a name like `%STORAGE_PATH%` that is replaced by its value wherever it occurs in the configuration. Aliases are defined in the `alias` section of an XML configuration file under `WEB-INF/conf/`:

```xml
<alias>
	<entry name="%STORAGE_PATH%" value="${env:tl_storage_path:%APP_ROOT%/WEB-INF/app-data}"/>
	<entry name="%LDAP_URL%" value="ldap://localhost:389"/>
</alias>
```

The value of an alias may reference other aliases (`%APP_ROOT%/...`), independent of the order of definition. The programmatic aliases `%APP_ROOT%`, `%APP_CONTEXT%` and `%LOCAL_HOST_NAME%` are provided by the `AliasManager` itself and are no configured aliases.

## Setting a variable for an installation

An installation sets an alias without changing the configuration in one of these ways:

- **Environment names.** Each environment name of an alias is looked up as JNDI value `tl/<name>` of the application context, as system property and as environment variable, in this order.
  - An alias whose definition contains `${env:NAME:default}` references is set through the referenced names. When one of them is set, each reference is replaced by its value, or by its default (the empty string without default) if that name is not set.
  - An alias without `${env:...}` reference has the implicit environment name `tl_<name>`: the alias name without the `%`, lower-cased, with every character other than `a-z`, `0-9` and `_` replaced by `_` (`%STORAGE_PATH%` → `tl_storage_path`, `%LDAP_URL%` → `tl_ldap_url`). Its value replaces the whole definition. An alias with `${env:...}` references has no implicit name.
- **Stored value.** A value set in the application (view *Administration → System → Configuration and environment* of the React UI) is stored in the file `variables.properties` of the `autoconf` folder of the installation (`tl_autoconf_dir`, otherwise `WEB-INF/autoconf` of the top-level webapp). It is a UTF-8 properties file keyed by the alias name including the `%`. The stored value replaces the whole definition, also the defaults of its `${env:...}` references.

## Order of precedence

The first origin that delivers a value determines the value of an alias:

1. JNDI value, system property, environment variable of an environment name (for several `${env:...}` references, the first one set in definition order names the origin),
2. the stored value,
3. the definition with the defaults of its `${env:...}` references.

So an environment setting always wins over a value set in the application. A stored value is used only while none of the alias' environment names is set.

## Changing a stored value

The configuration is resolved once at startup. A value stored or removed while the application runs takes effect after a restart. The stored values belong to the `autoconf` folder of one node: in a cluster, each node has its own.

The view *Administration → System → Configuration and environment* (`admin/system/environment.view.xml` in `com.top_logic.layout.view`, TL-Script functions `environment...` of `EnvironmentFunctions` over the rows, `configVariable...` of `ConfigVariableFunctions` over a variable) lists the configured aliases in one table with the environment of the server: the environment variables of the process, the JNDI values below `tl/`, the system properties and the VM arguments, each row in its section. For each alias it shows the effective value with all references to other aliases expanded, the origin of the value - the environment name that set it, the stored value, or for a value of the definition the configuration file of the effective definition (`AliasDefinition.getDefinitionFileName()`, e.g. *Definition in top-logic.xml*) -, the environment names, the definition, the default and the stored value, and marks a variable whose value changes on the next restart. It sets and removes stored values. A variable set by one of its environment names cannot be set there, since the environment takes precedence; its stored value can still be removed. The value of a name that matches a `protected-alias` pattern of the system environment configuration (`com.top_logic.util.monitor.ProtectedNames.Config`, by default e.g. `%DB_PASSWORD%` or `%CLIENT_SECRET%`) is never displayed in any section, and such a variable is neither set nor removed in the view. An environment variable or JNDI value is listed by name, but its value is displayed only if it is an environment name of an alias, so the view shows which entry of the environment sets which alias without revealing other values of the environment.

## API

`AliasManager` is the only place that interprets `${env:...}` references; consumers never parse definitions themselves.

- `getDefinition(name)` / `getDefinitions()` describe each configured alias as an `AliasDefinition`: the raw definition and the configuration file it was read from (`getDefinitionSource()`, `getDefinitionFileName()` for its name without path; when several files define the alias, the file loaded last, whose definition is effective), the environment names and whether the name is implicit, the default value, the `AliasSource` of the running value (`JNDI`, `SYSTEM_PROPERTY`, `ENVIRONMENT`, `STORED`, `DEFINITION`) with the environment name that delivered it, the value before and after expanding other aliases, and the stored value as currently in the file. `isChangePending()` tells that the stored value was changed after startup in a way that changes the value after a restart. A programmatic alias has no description.
- `canStoreValues()` tells whether the file can be written: its folder is a writable directory, or does not exist and can be created in a writable parent directory.
- `storeValue(name, value)` and `removeValue(name)` replace the file atomically. Storing for a name that is no configured alias (or a programmatic one) is refused with an `I18NRuntimeException`.
- `implicitEnvironmentName(name)` computes the implicit environment name.

Values of aliases may be sensitive. The `AliasManager` never logs them. A secret does not belong in an alias at all, see [credentials](doc:credentials).
