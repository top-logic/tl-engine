---
description: Read before creating or restructuring the Maven project of a TopLogic application or fragment module - generating it with the archetype tl-archetype-app (the choice of the license, which the user decides: properties ProfessionalEdition and CopyrightHolder; ui, moduleType, useAI, useBPE, ... and their defaults), the copyright header of the Java files, its check and repair (copyright-header, TestComment.doRepair), the POM without parent (property tl.version, import of the BOM tl-bom, packaging tl-app / tl-fragment of tl-maven-plugin with extensions), depending on a preview version of the engine instead of a snapshot (tag PREVIEW/TL_<version>, change list, Renovate configuration), a company parent POM, the feature starters tl-starter-react / -classic / -ai / -ai-search and the single feature modules, the generic OpenID Connect login of useSSO (variables tl_pac_discovery_uri, tl_pac_client_id, tl_pac_secret, tl_pac_label, ...) and entering the application directly through the provider (pac4j-direct-login.config.xml), an application depending on a fragment, the start in development mode (properties tl.port, tl.contextPath, variable tl_host), the tl.deb.* properties of the Debian package, switching an existing project from the parent tl-parent-app to the packaging, and inheriting tl-parent-app instead.
order: 10
---

# Setting up an application or fragment project

A TopLogic project is a Maven project of one of two kinds:

- an **application**: a runnable web application (packaging `tl-app`), and
- a **fragment**: a library module contributing model, configuration and UI to the applications
  depending on it (packaging `tl-fragment`).

Neither needs a TopLogic parent POM. The project imports the versions from the BOM `tl-bom`, and
the build plugin `tl-maven-plugin` provides the packaging, which builds the project with the
configuration of the TopLogic parent POM `tl-parent-app` (application) or `tl-parent-core`
(fragment). Inheriting `tl-parent-app` directly works as well, see
[Inheriting tl-parent-app](#inheriting-tl-parent-app).

## Generating a project with the archetype

The archetype `tl-archetype-app` generates a ready-to-build project. Use a 3.x version of the
`maven-archetype-plugin`: it runs the post-generate script of the archetype, which checks the
property combination and removes the files not belonging to the chosen kind of project and user
interface.

**Whoever generates the project on behalf of a user asks the user for the license and the copyright
holder first, and does not decide this for them.** The property `ProfessionalEdition` selects the
license:

- `true`, the *Professional Edition*: the project is proprietary and uses TopLogic under the license
  `BOS-TopLogic-1.0`. Developing and testing is free of charge, running the application in production
  requires a license key, which is subject to a fee.
- `false`, the *OpenSource Edition*: the project uses TopLogic under the `AGPL-3.0-only` and is itself
  licensed under it, so whoever receives the application or uses it over a network has a right to
  its source code.

The property `CopyrightHolder` names the company or person owning the code of the project. The script
prints both at the end.

```bash
mvn org.apache.maven.plugins:maven-archetype-plugin:3.4.1:generate \
    -DarchetypeGroupId=com.top-logic \
    -DarchetypeArtifactId=tl-archetype-app \
    -DarchetypeVersion=8.0.0 \
    -DgroupId=com.example \
    -DartifactId=my-app \
    -Dversion=1.0-SNAPSHOT \
    -DProfessionalEdition=false \
    -DCopyrightHolder="My Company" \
    -Dui=react \
    -DuseAI=true \
    -DinteractiveMode=false
```

Without `-DinteractiveMode=false`, Maven asks for every property, proposing its default.

| Property | Default | Meaning |
|---|---|---|
| `moduleType` | `app` | `app` (packaging `tl-app`) or `fragment` (packaging `tl-fragment`). |
| `ui` | `react` | `react`: the views of `tl-layout-view`, entry point `/view/`. `classic`: the layouts of the `LayoutServlet`. `both`: the React entry point, with the classic UI reachable at `/servlet/LayoutServlet`. |
| `useChartJS` | `true` | Charts: `tl-layout-react-chartjs` (React), `tl-chart-chartjs` (classic). |
| `useSelfService` | `true` | Account self-service: `tl-layout-view-selfservice` (React), `tl-security-selfservice` (classic). |
| `useBPE` | `true` | The process engine: `tl-bpe-view` (React), `tl-bpe-app` (classic). `tl-bpe-view` adds no navigation item; the application places the task page `bpe/tasks.view.xml`, see the article `bpe/react-ui` of `tl-bpe-view`. |
| `useApiClient` | `true` | Calling REST services through OpenAPI definitions: `tl-service-openapi-client`, with `ui=classic` or `ui=both` also `tl-service-openapi-client-classic`. |
| `useApiServer` | `true` | Providing REST services through OpenAPI definitions: `tl-service-openapi-server`, with `ui=classic` or `ui=both` also `tl-service-openapi-server-classic`. |
| `useAI` | `false` | The AI agents: `tl-starter-ai`, with `ui=classic` or `ui=both` also the chat tab `tl-chat-classic`. |
| `useAISearch` | `false` | The hybrid (full-text and semantic) search: `tl-starter-ai-search`. Requires `useAI=true`. |
| `useSSO` | `false` | Single sign-on through pac4j (OpenID Connect, SAML, ...): `tl-security-auth-pac4j`. An application also gets the login through any OpenID Connect provider configured by environment variables, see [the generic OpenID Connect login](#the-generic-openid-connect-login). |
| `ProfessionalEdition` | `true` | `true`: license `BOS-TopLogic-1.0` in the POM and a copyright header with "All Rights Reserved". `false`: license `AGPL-3.0-only` in the POM and a copyright header naming this license. The header is written into the generated Java file and [checked in every Java file](#the-copyright-header-of-the-java-files). Applies to applications and fragments. An application also gets the dependency `tl-license-professional` (`true`), or the same dependency commented out (`false`). |
| `tlVersion` | the archetype version | The TopLogic version, written to the property `tl.version`. |
| `package` | `groupId` (`-` as `_`) + `.` + `artifactId` (`-` as `.`) | The Java package of the module. |
| `module` | `artifactId` (`-` as `.`) | The name of the model module (`WEB-INF/model/<module>.model.xml`). |
| `projectName` | `artifactId` without `-` | Prefix of the configuration and resource files (`WEB-INF/conf/<projectName>.conf.xml`). |
| `DisplayName` | the words of `artifactId`, capitalized | Name of the application and of the launch configurations. |
| `CopyrightHolder` | `My Company` | Holder in the copyright header of the Java files and in its check. |

The archetype rejects these combinations:

- a `ui` other than `react`, `classic` or `both`, and a `moduleType` other than `app` or
  `fragment`;
- `useAISearch=true` without `useAI=true`;
- a `ProfessionalEdition` other than `true` or `false`.

The generated application contains the model (`WEB-INF/model`), the knowledge base declarations
(`WEB-INF/kbase`), the configuration (`WEB-INF/conf`), the shell `WEB-INF/views/app.view.xml`
(React) and/or the folder `WEB-INF/layouts` (classic), the deployment configurations
`deploy/local` and `deploy/prod`, the Debian package sources `src/main/deb`, a Docker build in
`src/main/docker`, a test `TestApp`, Eclipse project files and launch configurations (*Start*,
*Setup*, *Test*, *Generate*, ...), and the developer overlay `.mvn/jvm.config`,
`local.conf.xml.template` for local secrets.

A fragment has no deployment, no start configuration and no shell of its own: `web.xml`,
`app.view.xml`, `deploy`, `src/main/deb`, `src/main/docker`, `local.conf.xml.template`,
`.mvn/jvm.config` and the *Start* / *Setup* launch configurations are left out; instead it has a
`META-INF/web-fragment.xml`, and its `metaConf.txt` lists only its own configuration.

### The copyright header of the Java files

The tests of the project (`test.TestAll`) check that every Java file starts with the copyright header
of the project. The header is configured in
`src/test/webapp/WEB-INF/conf/<projectName>.test.config.xml`, without the comment characters and with
`{year}` in place of the year:

```xml
<config config:interface="test.com.top_logic.basic.TestComment$Config">
	<copyright-header>
		SPDX-FileCopyrightText: {year} (c) My Company
		SPDX-License-Identifier: AGPL-3.0-only
	</copyright-header>
</config>
```

The Java binding generated for the model gets this header, too.

Each line must occur literally in the file; `{year}` stands for a year or a range of years
(`2021-2026`). The following command writes the header into all files without it. It keeps the year of
an existing header and otherwise inserts the current one:

```bash
mvn test -DskipTests=false -DTestComment.doRepair=true
```

To change the license or the copyright holder of a project, adapt `<licenses>` in the POM (in an
application also the dependency `tl-license-professional`) and `<copyright-header>`, then run this
command. It replaces the first comment of each file without the configured header, so list foreign
sources in `<ignore>` (`<entry value="..."/>` with the name of a class or package) before.

A regular expression in `<copyright-pattern>` is checked instead of a `<copyright-header>`. No header
can be derived from it, so files that do not match are reported, but not repaired. A project that
configures neither of them only needs some comment in each file; the repair then changes nothing and
asks for a `<copyright-header>`.

## The project POM

The POM of a generated application, reduced to the TopLogic parts:

```xml
<project>
	<modelVersion>4.0.0</modelVersion>

	<groupId>com.example</groupId>
	<artifactId>my-app</artifactId>
	<version>1.0-SNAPSHOT</version>

	<packaging>tl-app</packaging>

	<properties>
		<!-- The version of the BOM tl-bom and of the tl-maven-plugin. -->
		<tl.version>8.0.0</tl.version>
		<project.build.sourceEncoding>UTF-8</project.build.sourceEncoding>
	</properties>

	<dependencyManagement>
		<dependencies>
			<dependency>
				<groupId>com.top-logic</groupId>
				<artifactId>tl-bom</artifactId>
				<version>${tl.version}</version>
				<type>pom</type>
				<scope>import</scope>
			</dependency>
		</dependencies>
	</dependencyManagement>

	<dependencies>
		<dependency>
			<groupId>com.top-logic</groupId>
			<artifactId>tl-license-professional</artifactId>
		</dependency>
		<dependency>
			<groupId>com.top-logic</groupId>
			<artifactId>tl-starter-react</artifactId>
			<type>pom</type>
		</dependency>
		<!-- further features, test dependencies tl-basic / tl-core (test-jar) -->
	</dependencies>

	<build>
		<plugins>
			<plugin>
				<groupId>com.top-logic</groupId>
				<artifactId>tl-maven-plugin</artifactId>
				<version>${tl.version}</version>
				<!-- Provides the packaging of this project. -->
				<extensions>true</extensions>
			</plugin>
		</plugins>
	</build>

	<!-- repositories / pluginRepositories tl-releases and tl-snapshots -->
</project>
```

- **`tl.version`** is the single place naming the TopLogic version. Use it for both the BOM import
  and the plugin version: the packaging builds the project with the parent configuration of the
  plugin's own version, so BOM and plugin must not differ: the build stops with an error if the
  version of `tl-maven-plugin` managed by the imported BOM differs from the version of the plugin.
  Upgrading the engine means changing this property.
- **`tl-bom`** manages the versions of all TopLogic modules and of the libraries they are built and
  tested with, so dependencies are declared without `<version>`. The project must import it
  itself; the packaging contributes no `dependencyManagement`. An imported BOM is interpolated in
  its own context, so setting a version property of the BOM (e.g. `jetty.version`) in the project
  has no effect; to use another version of a library, declare that dependency with the version in
  the project's own `dependencyManagement`, which wins over the import.
- **`<packaging>tl-app</packaging>`** / **`tl-fragment`** together with the plugin declared with
  `<extensions>true</extensions>`: the plugin rebuilds the project as if `tl-parent-app` /
  `tl-parent-core` were the parent of the top-most POM of its parent chain. The project takes the
  build section (plugins, plugin management, resources), properties, dependencies, repositories,
  reporting and the profiles activated there; its own POM and its own parents override them as with
  inheritance. Group, artifact, version, name, licenses, SCM, distribution management and modules
  stay as the project declares them. The main artifact is a jar either way.
- **Repositories**: the generated POM declares the TopLogic repositories `tl-releases` and
  `tl-snapshots` for dependencies and plugins, so it builds without Maven settings, also against a
  TopLogic snapshot version.

## Building on the development state: preview versions

A project that needs engine changes not yet contained in a release depends on a **preview
version** instead of the snapshot `X.Y.Z-SNAPSHOT`. A snapshot changes with every build of the
engine's `master`, unnoticed and without a list of what changed; a preview version is fixed, and
moving to the next one is a deliberate step with a known list of tickets.

- **Publishing**: after every successful nightly build of the engine (all tests green), the release
  job publishes the built state to the release repository `tl-releases`, without a commit on
  `master`. The tag `PREVIEW/TL_<version>` of the engine repository contains exactly the published
  sources.
- **Version**: `X.Y.Z-alpha<n>`, where `X.Y.Z-SNAPSHOT` is the version of the development line.
- **Use**: set `tl.version` to the preview version. It is a release version, so the project needs
  no snapshot repository and no `mvn -U`.

  ```xml
  <tl.version>X.Y.Z-alpha<n></tl.version>
  ```

- **Change list**: each preview version has a pre-release in the engine repository,
  `https://git.top-logic.com/TopLogic/tl-engine-7/releases/tag/PREVIEW/TL_<version>`, listing the
  tickets since the previous preview version. The migration instructions of tickets that require
  changes in dependent projects (section *Migration* of the ticket) come first.
- **Retention**: preview versions, their tags and change lists are deleted after 8 weeks. Move on to
  a newer preview version or a release before that.
- **Renovate**: a project on a preview version gets the next one proposed. Since preview versions
  are pre-releases, Renovate proposes them only from a pre-release of the same `X.Y.Z` unless
  `ignoreUnstable` is switched off; the change list can be linked in the pull request:

  ```json
  {
    "packageRules": [{
      "matchPackageNames": ["com.top-logic:*"],
      "ignoreUnstable": false,
      "prBodyNotes": ["Changes: https://git.top-logic.com/TopLogic/tl-engine-7/releases/tag/PREVIEW/TL_{{{newVersion}}}"]
    }]
  }
  ```

## Using a company parent POM

Because the packaging needs no TopLogic parent, the project may inherit the parent POM of the
company (distribution management, company plugins, code-style checks, ...):

```xml
<parent>
	<groupId>com.example</groupId>
	<artifactId>company-parent</artifactId>
	<version>3</version>
</parent>
<packaging>tl-app</packaging>
```

The TopLogic configuration is placed above the top-most POM of the chain, so both the company
parent and the project override it. The project still declares `tl.version`, the BOM import and
the `tl-maven-plugin` with extensions. A project whose parent chain already contains a TopLogic
parent POM is built by plain inheritance; the packaging then adds nothing.

## Features: starters and single modules

A feature starter is a POM bundling the TopLogic modules of a feature. It is declared with
`<type>pom</type>` and without a version:

```xml
<dependency>
	<groupId>com.top-logic</groupId>
	<artifactId>tl-starter-ai</artifactId>
	<type>pom</type>
</dependency>
```

| Starter | Modules |
|---|---|
| `tl-starter-react` | `tl-layout-view`, `tl-layout-view-contact`, `tl-layout-react-codeedit`, `tl-layout-react-wysiwyg`, `tl-model-wysiwyg-core`, `tl-model-search-react`, `tl-react-flow-server`, `tl-dev-tools` |
| `tl-starter-classic` | `tl-core-classic`, `tl-themes-core`, `tl-layout-scripting-template`, `tl-layout-formeditor`, `tl-layout-themeedit`, `tl-graph-diagramjs-server`, `tl-graphic-blocks-server`, `tl-monitoring`, `tl-doc`, `tl-element-classic`, `tl-model-search`, `tl-model-search-classic`, `tl-contact`, `tl-contact-classic`, `tl-search-classic`, `tl-model-wysiwyg` |
| `tl-starter-ai` | `tl-ai-core`, `tl-chat`, `tl-ai-views`, `tl-ai-mcp-server`, `tl-ai-a2a`, `tl-layout-view-agent` |
| `tl-starter-ai-search` | `tl-search`, `tl-ai-index`, `tl-ai-index-onnx` |

The HTML attribute types `tl.model.wysiwyg:Html` and `tl.model.i18n:I18NHtml` are defined in
`tl-model-wysiwyg-core`, which contains no user interface and is shared by both starters. The
classic UI edits them with the CKEditor of `tl-model-wysiwyg` (in `tl-starter-classic`), the React
UI with the editor of `tl-layout-react-wysiwyg` (in `tl-starter-react`). A React-only application
therefore contains none of the classic modules `tl-layout-wysiwyg`, `tl-model-wysiwyg` and
`ext-com-ckeditor`.

The remaining features are single modules, declared like any other dependency (without version):

| Feature | React UI | Classic UI |
|---|---|---|
| Charts | `tl-layout-react-chartjs` | `tl-chart-chartjs` |
| Account self-service | `tl-layout-view-selfservice` | `tl-security-selfservice` |
| Process engine | `tl-bpe-view` (built on `tl-bpe`, the engine without user interface) | `tl-bpe-app` (built on `tl-bpe-classic`) |
| Chat tab of the AI agents | (part of `tl-starter-ai`) | `tl-chat-classic` |
| Browser tools of the AI agents (a real Chromium through Playwright) | `tl-ai-browser` | `tl-ai-browser` |
| Reports of the users to an issue tracker through the AI agents (article `ai/feedback`) | `tl-ai-feedback` and one of the `tl-tracker-*` modules | `tl-ai-feedback` and one of the `tl-tracker-*` modules |
| Mailboxes of the users for the AI agents (article `ai/mail`) | `tl-ai-mail` | `tl-ai-mail` |
| Single sign-on (pac4j) | `tl-security-auth-pac4j` | `tl-security-auth-pac4j` |
| Issues of an external issue tracker (article `issue-trackers`) | `tl-tracker-trac`, `tl-tracker-jira`, `tl-tracker-gitea`, `tl-tracker-github` | (the same, without user interface) |
| OpenAPI client / server | `tl-service-openapi-client` / `tl-service-openapi-server` | `tl-service-openapi-client-classic` / `tl-service-openapi-server-classic` (with the import and export in the service administration) |
| Components, layouts, commands and JSP pages, the `LayoutServlet` | (part of `tl-starter-react`) | `tl-core-classic` (part of `tl-starter-classic`) |
| Forms, tables and structures of model objects, model editor, administration pages | (part of `tl-starter-react`) | `tl-element-classic` (part of `tl-starter-classic`) |
| Commands, builders and tiles with TL-Script, search pages, TL-Script console | (part of `tl-starter-react`) | `tl-model-search-classic` (part of `tl-starter-classic`) |
| Contacts | (part of `tl-starter-react`) | `tl-contact-classic` (part of `tl-starter-classic`) |
| Mail folders | (none, `tl-mail` contains the service) | `tl-mail-classic` |
| Captcha in a form | `tl-security-captcha-view` | `tl-security-captcha-classic` |
| Kafka monitor | (none, `tl-kafka` contains the service) | `tl-kafka-classic` |

A feature is added later by adding its dependency and removed by deleting it; a module brings its
own configuration, model and views along. Switching the user interface also means
adding the UI files: the shell `WEB-INF/views/app.view.xml` for React, the folder
`WEB-INF/layouts` for the classic UI (generate a scratch project with the target `ui` to copy
them from).

An application using the AI agents must configure the LLM providers its agents use (API keys,
models); nothing is preconfigured. The services `LLMProviderService` and `AgentRuntimeService`
are described in the article `ai/providers` of `tl-ai-core`.

`tl-starter-ai` does not contain the browser tools: `tl-ai-browser` brings Playwright with its
browser driver, which makes the application considerably larger, so an application opts in with
that single module when its agents have to operate web pages (article `ai/browser` of
`tl-ai-browser`). Neither does it contain `tl-ai-feedback`, by which the agents file issues in the
issue tracker of the application: it needs the module connecting that kind of tracker as well. Nor
`tl-ai-mail`, by which the agents use the mailboxes of the users (article `ai/mail`).

## Fragment modules

A fragment is generated with `-DmoduleType=fragment` and declares its own TopLogic dependencies
(starters, single modules) exactly like an application, but no license module. An application uses
a fragment by an ordinary dependency on its jar; the fragment is not managed by `tl-bom`, so the
dependency carries a version:

```xml
<dependency>
	<groupId>com.example</groupId>
	<artifactId>my-fragment</artifactId>
	<version>1.0-SNAPSHOT</version>
</dependency>
```

The fragment's configuration, model and views are picked up from its jar through its
`META-INF/web-fragment.xml` and its `metaConf.txt`. Application and fragments can live in one
multi-module build with an aggregator POM listing them as modules; Maven builds each fragment
before the application depending on it.

## Starting the application in development mode

`mvn` without goal in the directory of an application builds it and starts it in an embedded Jetty
(the default goals of `tl-parent-app`, ending with `exec:java` running
`com.top_logic.ide.jetty.Bootstrap`); `/` of the server redirects to the application. Two
properties, set in the POM or on the command line, choose where it answers:

| Property | Default | Meaning |
|---|---|---|
| `tl.port` | `8080` | The HTTP port of the server. |
| `tl.contextPath` | `<artifactId>` | The context path of the application, with or without leading slash. It may have several segments, e.g. `-Dtl.contextPath=/preview/ws-1/my-app`; no segment may be `view` or `servlet`, and `/admin` is taken by the server. |

The server takes the external URL of the application (`%HOST%` of the configuration) from the
variable `tl_host`; without it, `http://localhost:<tl.port>`. On start, it requests
`http://localhost:<tl.port>/admin/stop` to stop an instance started before on the same port,
independent of `tl_host` (behind a reverse proxy, `tl_host` carries the host and port of the
proxy): any answer but `200` with the body `OK` counts as "nothing running", `200` with another
body ends the start with "Port is occupied". The server answers `/admin/stop` only for a request
from the local machine (a loopback address); a request from any other address gets `403` and the
server keeps running.

The first start on an empty database creates the account `root` with a generated password and logs
it once, as one framed message of level `INFO` at the end of the start messages (the log is the
console here):

```
*************************************************
***                                           ***
***  Initial password for 'root': <password>  ***
***                                           ***
*************************************************
```

The variable `tl_initial_password` (environment variable or system property) gives the password
instead; then the log contains only a line of level `INFO` saying that the password was set from
the variable, without the password.

## The generic OpenID Connect login

An application generated with `useSSO=true` logs in through any OpenID Connect provider: its own
`WEB-INF/conf/metaConf.txt` references the client configuration `pac4j-generic.xml` of
`tl-security-auth-pac4j`, before the application's own configuration file, so that file can
override the client. The client takes its settings from environment variables:

| Variable | Mandatory | Meaning |
|---|---|---|
| `tl_pac_discovery_uri` | yes | The discovery URI of the provider (`.../.well-known/openid-configuration`). |
| `tl_pac_client_id` | yes | The ID of the client registered for the application at the provider. |
| `tl_pac_secret` | yes | The secret of that client. |
| `tl_pac_label` | no | The name of the provider on the login button ("Sign in with <name>" / "Über <name> anmelden"). Default: `Single Sign-On`. |
| `tl_pac_scope` | no | The requested scopes. Default: pac4j's `openid profile email`. |
| `tl_pac_acr_values` | no | The requested authentication context class references. |
| `tl_pac_client_authentication_method` | no | How the client authenticates at the token endpoint. Default: `client_secret_basic`. |
| `tl_pac_callback_url` | no | The URL the provider redirects to after the login. Default: `/servlet/callback`, relative to the application. |
| `tl_pac_create_accounts` | no | `true` creates an account at the login of an unknown user, with name and e-mail address from the claims. Default: `false`, an unknown login name is refused. |
| `tl_pac_group_claim` | no | The claim whose values name the groups of the application an account is a member of, e.g. `groups`. Default: none, no groups are assigned. |

In the classic UI, `tl_external_login_for_links=true` additionally sends a user who opens a link
without being logged in directly to the provider, if the `loginPage` of the application is
`/servlet/openid`. To enter the application through the provider altogether, list
`pac4j-direct-login.config.xml` after `pac4j-generic.xml` in `metaConf.txt`. Both are described in
[Links and the external login](doc:authentication#links-and-the-external-login).

Without the mandatory variables, the application starts normally and its login page shows no
single sign-on button. How the login finds, creates and binds accounts and synchronizes their
groups is described in the section "The generic OpenID Connect client" of the article
`authentication/account-provisioning` of `tl-security-auth-pac4j`.
Since the reference is part of the application's `metaConf.txt`, the login
works alike in the development server and in the WAR. A fragment generated with `useSSO=true` only
depends on `tl-security-auth-pac4j`; enabling the login is the decision of the application.

The clients for a specific provider (Keycloak, Azure, Google) are enabled through the
`with-openid-*` profiles of the WAR (see
[Enabling LDAP and OpenID Connect in the WAR](#enabling-ldap-and-openid-connect-in-the-war)) or
through an entry of their configuration file in the application's own `metaConf.txt`.

## Debian package

An application builds a Debian package from `src/main/deb` (control scripts in
`src/main/deb/control`, the Tomcat context, the Apache site and the database setup script in
`src/main/deb/data`) in the phase `package`, and can upload it to an APT repository. Both are part
of the configuration of `tl-parent-app` and are switched off by default. The properties, set in the
application POM:

| Property | Default | Meaning |
|---|---|---|
| `tl.deb.skip` | `true` | `false` builds `target/<artifactId>_<version>_all.deb`. |
| `tl.deb.attach` | `false` | `true` attaches the package to the project artifacts. |
| `tl.deb.maintainer` | `info@<groupId>` | Field `Maintainer` of the package. |
| `tl.deb.section` | `misc` | Field `Section`. |
| `tl.deb.priority` | `optional` | Field `Priority`. |
| `tl.deb.distribution` | `development` | Field `Distribution`. |
| `tl.deb.installDir` | `/opt/<artifactId>` | Installation directory of the war and the configuration. |
| `tl.deb.contextName` | `<artifactId>` | Name of the Tomcat context and the Apache site. |
| `tl.deb.dbSchema` | `<artifactId>` | Database schema created by the setup script. |
| `tl.deb.dbUser` | `<artifactId>` | Database user created by the setup script. |
| `tl.deb.skipDeploy` | `true` | `false` uploads the package to the APT repository. |
| `tl.deb.repositoryUrl` | `Enter URL here.` | URL of the APT repository. |
| `tl.deb.repositoryPath` | `/` | Path within the repository. |
| `tl.deb.serverId` | `tl-deb` | ID of the `server` entry in the Maven settings holding the credentials. |

The package depends on `mariadb-server`, `tomcat10`, `libmariadb-java`, `apache2` and `apg`. An
application that configures the `jdeb` plugin with an execution without ID changes this execution
instead of adding a second one.

## Switching a project from tl-parent-app to the packaging

A project inheriting `tl-parent-app` (or, as a fragment, `tl-parent-core`) keeps building
unchanged; switching to the packaging is optional and is worthwhile when the project should get a
company parent or join an existing multi-module build. The steps, in the project POM:

1. **Parent**: remove the `<parent>` naming `tl-parent-app` / `tl-parent-core`. Declare
   `<groupId>` and `<version>` explicitly if they were inherited from the TopLogic parent so far.
2. **Packaging**: set `<packaging>tl-app</packaging>` (fragment: `tl-fragment`) and declare the
   `tl-maven-plugin` with `<version>${tl.version}</version>` and
   `<extensions>true</extensions>` in `<build><plugins>`, see [The project POM](#the-project-pom).
3. **Versions**: add the property `tl.version` with the former parent version and the import of
   `tl-bom` with `<version>${tl.version}</version>` in `dependencyManagement`. Dependencies on
   TopLogic modules and managed libraries stay without `<version>`.
4. **Version-property overrides**: a property such as `jetty.version` set in the project no longer
   changes the version of the library, because the imported BOM is interpolated in its own
   context. Declare each such library with its version in the project's own
   `dependencyManagement` instead; that entry wins over the import.
5. **Repositories**: the TopLogic parent POM was resolved through the Maven settings or the
   project's `repositories`. The BOM, the plugin and the modules need the same repositories:
   declare `tl-releases` and `tl-snapshots` both as `repository` and as `pluginRepository`
   (`https://dev.top-logic.com/nexus/repository/toplogic/` and
   `https://dev.top-logic.com/nexus/repository/toplogic-snapshots/`) unless the settings provide
   them.
6. **Debian package**: a project generated with an older archetype configures the plugins `jdeb`
   and `upload-maven-plugin` itself. Their executions merge with those of `tl-parent-app`, so the
   project keeps building one package, but the blocks are now redundant: delete them, and delete
   the `tl.deb.*` properties that equal the defaults in [Debian package](#debian-package).
7. **Starters** (optional): replace the single modules of a feature by its starter, see
   [Features: starters and single modules](#features-starters-and-single-modules). Fragments that
   do not depend on each other may change places in the module order if the project listed them
   in another order than the starter. This changes the order within merged files only
   (`metaConf.txt`, `theme.xml`, theme settings, the tabs of merged views).

To check the switch, compare the output of `mvn help:effective-pom` before and after: plugins,
properties and dependencies must be the same, apart from the removed parent. For an application,
compare the content of `target/<finalName>-app.war` as well.

## Inheriting tl-parent-app

An application may instead inherit the TopLogic parent POM, which carries the same configuration
and imports the versions itself:

```xml
<parent>
	<groupId>com.top-logic</groupId>
	<artifactId>tl-parent-app</artifactId>
	<version>8.0.0</version>
</parent>
```

Such a project uses the packaging `jar`, needs neither the BOM import nor the plugin declaration,
and may override the version properties of `tl-bom` (e.g. `jetty.version`), since it inherits
them. A fragment correspondingly inherits `tl-parent-core`. The project then cannot have a company
parent; without the version of its own it also inherits the TopLogic version as its own version.

## Enabling LDAP and OpenID Connect in the WAR

The login with an LDAP directory and with OpenID Connect providers is switched on when the
application WAR is built: the build adds the configuration of the feature to the `metaConf.txt` of
the WAR. `tl-parent-app` has a profile for each of them:

| Profile | Enables | Settings from the environment |
|---|---|---|
| `with-ldap` | `ldapConf.xml`: login with and user synchronization from an LDAP directory | required (the start fails without them): `ldap_url`, `ldap_principal`, `ldap_base_dn`; further: `ldap_credential`, `ldap_filter`, `ldap_group_1` ... `ldap_group_3`, `ldap_mapping_*` |
| `with-openid-keycloak` | `pac4j-keycloak.xml` | `tl_pac_keycloak_base_uri`, `tl_pac_keycloak_realm` |
| `with-openid-azure` | `pac4j-azure.xml` | `tl_pac_azure_tenant` |
| `with-openid-google` | `pac4j-google.xml` | - |
| `with-openid-generic` | `pac4j-generic.xml` | `tl_pac_discovery_uri` |

The OpenID Connect profiles also add the module `tl-security-auth-pac4j`, whose client reads
`tl_pac_client_id`, `tl_pac_secret` and further `tl_pac_*` settings. The profiles combine with
each other and with a database profile:

```bash
mvn package -P with-postgresql,with-ldap,with-openid-keycloak,with-openid-azure
```

Each profile sets a property of its own whose name starts with `tl.app.metaConfAddons.`: the
database profiles `tl.app.metaConfAddons.db` (default `db-jndi.xml`, one database at a time), the
profiles above e.g. `tl.app.metaConfAddons.ldap`. The packaging `tl-app` adds the comma-separated
references of `tl.app.metaConfAddons` - free for references of the application itself - and then
those of all prefixed properties in the order of their names. A project with the packaging `tl-app`
and without `tl-parent-app` defines such profiles itself, as can an application for configuration
of its own:

```xml
<profile>
	<id>with-ldap</id>
	<properties>
		<tl.app.metaConfAddons.ldap>ldapConf.xml</tl.app.metaConfAddons.ldap>
	</properties>
</profile>
```
