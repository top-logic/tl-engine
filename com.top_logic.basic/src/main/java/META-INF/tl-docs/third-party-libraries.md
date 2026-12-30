---
description: Read when adding an NPM package, GWT code or copied third-party code (a class, script, font, style sheet, schema) to a module, when a library in the About dialog, license/version.json or license/bom.cdx.json has a missing or wrong license, or when an overview of all libraries with their licenses is needed - the lists META-INF/tl-libraries/*.cdx.json, scripts from webjars (org.webjars.npm, package.json), the goals npm-libraries, gwt-libraries, overlay-libraries and dependency-report of tl-maven-plugin, toplogic:undetermined, license-corrections, license-categories, undeliveredModules, the comparison with an earlier SBOM, and the published SBOMs of an engine release (tl-dependency-report).
order: 70
---

# Third-party libraries and their licenses

Whoever delivers an application must know the third-party libraries it contains and their licenses.
The build collects them: Maven dependencies on its own, everything else from lists the modules
ship in their jars. The result is available in two forms:

- **Each application** contains the list of its libraries, without any configuration.
- **A report on a whole project**, with all its modules and the tools of its build, is created on demand
  by the goal `dependency-report`.

Both use CycloneDX, a standard format for a software bill of materials (SBOM), which tools for
license and vulnerability checks read.

## What an application contains

The packaging of an application (`tl-app`, or the parent `tl-parent-app`) writes two files into its
WAR:

| File | Content |
|---|---|
| `license/version.json` | Version of the application and its libraries. The *About* dialog displays it. |
| `license/bom.cdx.json` | SBOM of the application: the same libraries with package URLs, licenses and the dependencies between them. |

They contain the Maven dependencies in the scopes `compile` and `runtime`, and the libraries listed by
the modules among them. An application started in development mode has not been packaged, so the files
are missing there.

## Listing the libraries of a module

Maven knows nothing about libraries that are not Maven dependencies: packages bundled into a script,
code compiled to a script, or files copied into the sources. A module lists them in files
`META-INF/tl-libraries/<name>.cdx.json` of its jar. The build creates the lists of packages and
compiled code, the list of copied code is maintained by hand. A module without such libraries needs
no list.

### NPM packages

A module that builds its scripts with the `frontend-maven-plugin` adds the goal `npm-libraries`. It
runs after the installation of the packages and lists those required at runtime (`dependencies` of the
`package.json` with everything they require, but no `devDependencies`):

```xml
<plugin>
	<groupId>com.top-logic</groupId>
	<artifactId>tl-maven-plugin</artifactId>
	<executions>
		<execution>
			<id>npm-libraries</id>
			<goals>
				<goal>npm-libraries</goal>
			</goals>
		</execution>
	</executions>
</plugin>
```

A package whose code ends up in the bundle therefore belongs to the `dependencies` of the
`package.json`. If the `package.json` is not in the root directory of the module, set the same
`workingDirectory` as for the `frontend-maven-plugin`; a second `package.json` needs a second execution
with its own `listName`.

The `package.json` needs a `version`, because `npm sbom`, which the goal runs, fails without one (`Purl can
only be generated for "version" types`). The number has no meaning for a package that is never published: use
`0.0.0` and leave it unchanged. The versions of the libraries listed come from the installed packages.

How to add or update a package (`package-lock.json`, waiting time for new versions, approval of install
scripts) is described in the article `engine/new-react-module`, section "Changing an NPM dependency".

### Scripts from a webjar

A script or style sheet that a module uses unchanged comes from a webjar, a Maven dependency that
serves the files of an npm package (referenced as `webjar:<groupId>/<artifactId>:/webjars/<name>:<file>`).
The module needs no list for it: the build reads the description of the package in the webjar and lists
the package under its npm name and version (`pkg:npm/jquery@3.8.0`) in addition to the webjar, because
the advisories of known vulnerabilities name the npm package, not the webjar.

Take the webjar of the group `org.webjars.npm`, which contains the `package.json` of the package, and
reference its files with the paths of the npm package (e.g. `dist/jquery.min.js`). The classic webjars of
the group `org.webjars` contain no description, their package is not listed. A package that only exists as
a Bower webjar (`org.webjars.bower`) is listed from its `bower.json`.

The packages bundled into a prebuilt script of a package (e.g. the bundle of `swagger-ui-dist`) are not
visible this way; only the package itself is listed.

### Scripts compiled with GWT

A module compiled with the `gwt-maven-plugin` adds the goal `gwt-libraries` in the same way. It reads the
symbol maps of the compiler and lists the Maven dependencies whose code is part of the scripts, such as
the GWT runtime, which has the scope `provided` and would be missing otherwise.

A module that packs the scripts of another one as an overlay (dependency of type `war` with the
classifier `web-fragment`) adds the goal `overlay-libraries`, which takes over the lists of that module.

### Third-party code copied into the sources

Whoever copies third-party code into a module (a class, a script, a font, a style sheet, icons, a
schema) adds an entry to a list in its sources: `src/main/java/META-INF/tl-libraries/<name>.cdx.json`.
The name describes the content, e.g. `java-sources`, `scripts` or `fonts`. The names `npm` and `gwt` are
used by the goals above. A complete list with one library:

```json
{
  "$schema": "http://cyclonedx.org/schema/bom-1.7.schema.json",
  "bomFormat": "CycloneDX",
  "specVersion": "1.7",
  "version": 1,
  "components": [
    {
      "type": "library",
      "bom-ref": "pkg:npm/fotorama@4.6.4",
      "authors": [
        {
          "name": "Artem Polikarpov"
        }
      ],
      "name": "fotorama",
      "version": "4.6.4",
      "description": "Image gallery, script/fotorama.js.",
      "licenses": [
        {
          "license": {
            "id": "MIT"
          }
        }
      ],
      "copyright": "Copyright (c) Artem Polikarpov",
      "purl": "pkg:npm/fotorama@4.6.4",
      "externalReferences": [
        {
          "type": "website",
          "url": "https://fotorama.io/"
        }
      ]
    }
  ]
}
```

- `name`, `version` and `purl` identify the library. The package URL (`purl`) has the form
  `pkg:<type>/<namespace>/<name>@<version>`: `pkg:npm/...` or `pkg:maven/<groupId>/<artifactId>@...` if
  the library is published there, `pkg:github/<owner>/<repository>@<tag or commit>` for code from a
  repository, `pkg:generic/<name>@<version>` for anything else.
- `licenses` has the [SPDX identifier](https://spdx.org/licenses/) as `id`, or a `name` for a license
  without identifier, optionally with `url` and `text`. Take it from the copied file or its repository,
  not from memory.
- `bom-ref` is any identifier unique in the file.
- `description` says where the code is in the module, and whether it was modified.
- A library contained in another one is listed in the `components` of that one.

If something cannot be found out, leave it out and say so in a property. Never guess a version or a license:

```json
"properties": [
  {
    "name": "toplogic:undetermined",
    "value": "Version: the header of the file names none."
  }
]
```

The report lists such a library under *To be examined* together with this text.

The test `TestLibraryLists` of the engine checks these lists in all engine modules: without
`toplogic:undetermined`, an entry needs a version, a package URL with version, and a license.

## Correcting a license

Some libraries name a wrong or imprecise license in their metadata, or none. The plugin ships corrections
for the libraries the engine uses. A project adds its own ones in a file:

```xml
<license-corrections>
	<!-- LICENSE in the jar: "Apache License, Version 2.0". The POM names none. -->
	<library purl="pkg:maven/com.example/some-library">
		<license id="Apache-2.0"/>
	</library>
	<library purl="pkg:npm/%40my-scope/my-lib@1.2.3">
		<license name="My License" url="https://example.com/license"/>
	</library>
</license-corrections>
```

An entry without version applies to all versions of the library, one with version takes precedence. The
licenses given replace all licenses the library declares. Each entry needs evidence from the library
itself, which a comment names.

The property `tl.licenseCorrections` names the file, for the files in the application as well as for the
report. In a project with several modules, set it in the root POM relative to the root directory:

```xml
<tl.licenseCorrections>${maven.multiModuleProjectDirectory}/license-corrections.xml</tl.licenseCorrections>
```

## The report on a project

Build the project, then run the goal in its root directory:

```bash
mvn install
mvn com.top-logic:tl-maven-plugin:dependency-report
```

The second command takes the version of the plugin from the root POM. If this is a mere aggregator without
the plugin, Maven takes the latest version it finds. Name the version then, e.g. `com.top-logic:tl-maven-plugin:8.1.0:dependency-report`. The modules must
be built before, because the report reads the lists from their `target/classes`.

The goal writes to `target/dependency-report`:

| File | Content |
|---|---|
| `dependency-report.html` | The report to read, a single file without external resources. |
| `dependency-report.csv` | All libraries, for a spreadsheet. |
| `production.cdx.json` | SBOM of the libraries delivered. |
| `build.cdx.json` | SBOM of the libraries only used to build and test. |

### Areas: production and build

- **Production** is what the delivered modules ship: their dependencies in the scopes `compile` and
  `runtime`, NPM packages, and the libraries in their lists.
- **Build** is what is only used to build and test: dependencies in other scopes, Maven plugins, development
  packages of NPM, Node.

A library used for both counts as production. By default, all modules are delivered. Name those that are
not, e.g. tests and demo applications, in the root POM:

```xml
<tl.dependencyReport.undeliveredModules>my-app-test, my-demo-*</tl.dependencyReport.undeliveredModules>
```

A pattern has the form `artifactId` or `groupId:artifactId`, with `*` for any characters. What an
undelivered module requires counts as build, unless a delivered module requires it, too.

### Reading the report

1. **Problems** says what is missing in the report, e.g. a module that was not built. Resolve these first.
2. **To be examined** has the production libraries with a license of the categories `strong-copyleft`,
   `other` or `undetermined`, and those marked with `toplogic:undetermined`.
3. **Changes** compares with an earlier state, see below.
4. The remaining sections show the licenses, libraries present in several versions, the modules with their
   classification, and all libraries with the modules using them.

### License categories

| Category | Meaning |
|---|---|
| `permissive` | Use in any software, only notices are required. |
| `weak-copyleft` | Modifications of the library itself must be published under its license. |
| `strong-copyleft` | Software containing the library must be published under its license. |
| `other` | Proprietary licenses, and those restricting the use of the software. |
| `undetermined` | No license, or one without assignment to a category. |

If a library offers several licenses, the most permissive one counts; if all of them apply, the strictest
one. The categories are a technical classification to find the libraries to examine, no legal advice.

A project assigns further licenses, or assigns a license differently, in a file named by the property
`tl.licenseCategories`:

```xml
<license-categories>
	<category id="other">
		<license id="EUPL-1.2"/>
	</category>
	<category id="permissive">
		<license name="My License"/>
	</category>
</license-categories>
```

The TopLogic modules offer the licenses `BOS-TopLogic-1.0` and `AGPL-3.0-only`. Without further information, the
report of an application therefore assigns them to `strong-copyleft`. A project that delivers TopLogic under the
commercial license states this by assigning that license to a category it accepts:

```xml
<license-categories>
	<category id="permissive">
		<!-- Accepted: we have a commercial license of TopLogic. -->
		<license name="BOS-TopLogic-1.0"/>
	</category>
</license-categories>
```

### Failing the build

With `failOnLicenseCategories`, the goal fails if a production library has a license of one of the categories
named. The report is written nevertheless:

```bash
mvn com.top-logic:tl-maven-plugin:dependency-report -Dtl.dependencyReport.failOnLicenseCategories=strong-copyleft,undetermined
```

### Comparing with an earlier state

`previousProduction` and `previousBuild` name the SBOMs of an earlier state. The section *Changes* then lists
libraries added, removed, and those with another version or license. The value is a file, or the coordinates of
an artifact in a Maven repository (`groupId:artifactId:json:classifier:version`):

```bash
mvn com.top-logic:tl-maven-plugin:dependency-report -Dtl.dependencyReport.previousProduction=com.example:my-app-report:json:production:1.0.0 -Dtl.dependencyReport.previousBuild=com.example:my-app-report:json:build:1.0.0
```

If there is no such file or artifact, e.g. at the first release, the report is created without changes and
notes this under *Problems*. A file that is no valid SBOM fails the build.

### Parameters

Each parameter is a property on the command line or in the root POM:

| Property | Default | Meaning |
|---|---|---|
| `tl.dependencyReport.outputDirectory` | `target/dependency-report` | Directory of the files. |
| `tl.dependencyReport.undeliveredModules` | none | Modules that are not delivered, comma-separated patterns. |
| `tl.licenseCorrections` | none | File with license corrections. |
| `tl.licenseCategories` | none | File with license categories. |
| `tl.dependencyReport.failOnLicenseCategories` | none | Categories that fail the build, comma-separated. |
| `tl.dependencyReport.previousProduction` | none | Earlier SBOM of the area production. |
| `tl.dependencyReport.previousBuild` | none | Earlier SBOM of the area build. |
| `tl.dependencyReport.csvSeparator` | `;` | Separator of the CSV file. |
| `tl.dependencyReport.attach` | `false` | Attach the files as artifacts, see below. |
| `project.build.outputTimestamp` | none | Creation time noted in the files. Without it, they have none. |

`mvn help:describe -Dplugin=com.top-logic:tl-maven-plugin -Dgoal=dependency-report -Ddetail` prints their
documentation.

### Publishing the report with a release

With `attach`, the files are installed and deployed as artifacts of the module the goal is bound to. This
must be a module of its own that Maven builds last. Give it the packaging `pom` and dependencies on the modules
no other module requires; they only determine the order and are no part of the report:

```xml
<artifactId>my-app-report</artifactId>
<packaging>pom</packaging>

<dependencies>
	<dependency>
		<groupId>com.example</groupId>
		<artifactId>my-app</artifactId>
		<version>${project.version}</version>
	</dependency>
</dependencies>

<build>
	<plugins>
		<plugin>
			<groupId>com.top-logic</groupId>
			<artifactId>tl-maven-plugin</artifactId>
			<version>${tl.version}</version>
			<executions>
				<execution>
					<phase>package</phase>
					<goals>
						<goal>dependency-report</goal>
					</goals>
					<configuration>
						<attach>true</attach>
					</configuration>
				</execution>
			</executions>
		</plugin>
	</plugins>
</build>
```

The build fails if a module is not built yet at that point, and names the missing dependencies.

## The libraries of an engine release

The report on the engine itself is published with each release whose version contains the module
`tl-dependency-report`, in the same Maven repository as its modules:

| Coordinates | Content |
|---|---|
| `com.top-logic:tl-dependency-report:json:production:<version>` | SBOM of the libraries delivered |
| `com.top-logic:tl-dependency-report:json:build:<version>` | SBOM of the libraries only used to build and test |
| `com.top-logic:tl-dependency-report:html:<version>` | Report |
| `com.top-logic:tl-dependency-report:csv:<version>` | All libraries |

To fetch one of them into the current directory, run in a project with access to that repository:

```bash
mvn dependency:copy -Dartifact=com.top-logic:tl-dependency-report:8.1.0:html -DoutputDirectory=.
```

With a classifier, the order of this goal is `groupId:artifactId:version:type:classifier`, e.g.
`com.top-logic:tl-dependency-report:8.1.0:json:production`.

The report covers all engine modules. What a certain application contains is in its own
`license/bom.cdx.json`.
