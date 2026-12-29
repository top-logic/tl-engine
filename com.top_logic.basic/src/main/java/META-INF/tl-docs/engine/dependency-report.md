---
description: Read when creating the dependency report (SBOM, licenses) of the engine itself, when adding an engine module that is not delivered (demo, test, build tool) or that no other module requires, or when the release publishes no or an incomplete report - the property tl.engine.undeliveredModules, the module tl-dependency-report with the profile dependency-report activated by the maven-release-plugin in release:prepare and release:perform, TestDependencyReportModule, and the license-corrections.xml and license-categories.xml of tl-maven-plugin.
order: 47
---

# The dependency report of the engine

The article [third-party-libraries](doc:third-party-libraries) describes how modules list the third-party code
they ship and how the report is created and read. This article has what only applies to the engine.

## Creating the report

After a build of all modules, in the root directory:

```bash
mvn install
mvn com.top-logic:tl-maven-plugin:dependency-report
```

The files are in `target/dependency-report`. The section *Problems* names modules that were not built.

## Adding a module

- **A module that is not delivered** (a tool of the build, a demo application, a test) must match a pattern of the
  property `tl.engine.undeliveredModules` in the root POM. Otherwise, everything it requires is reported as
  delivered.
- **A module no other module requires** gets a dependency in the profile `dependency-report` of
  `tl-dependency-report/pom.xml`, see below. `TestDependencyReportModule` in `tl-maven-plugin` fails with the
  names of the missing modules. It also fails for a dependency of the profile on a module that is not part of the
  build, since the release cannot resolve it.
- **An execution of the goals `npm-libraries`, `gwt-libraries` or `overlay-libraries`** names its `<phase>`:
  `process-classes` for `gwt-libraries`, `process-resources` for the others. Without it, Maven loads the plugin to find
  out the default phase, even for `mvn validate`, which fails as long as the plugin itself is not built. The same test
  checks this.

## Corrections and categories

The files for all projects are in `tl-maven-plugin`, below
`src/main/resources/com/top_logic/build/maven/sbom`:

- `license-corrections.xml`: licenses of libraries whose metadata is wrong or imprecise. An entry requires
  evidence from the library itself, which its comment names. If the evidence is ambiguous, the library stays
  undetermined.
- `report/license-categories.xml`: categories of licenses. A license is added after reading its text.

They are shipped to applications with the plugin, so they contain only what is right for every project.

## Publishing with a release

The module `tl-dependency-report` publishes the report. Its profile `dependency-report` runs the goal and attaches
the files. The root POM configures the `maven-release-plugin` to activate this profile in both steps of a release:

- **`release:prepare`** (`preparationProfiles`) creates the report as a check. It builds all modules before it commits
  and tags the release version, and uploads nothing. If the report fails, the release stops there.
- **`release:perform`** (`releaseProfiles`) creates the report again from the tagged sources and uploads it, once,
  together with the modules.

The check is necessary because `release:perform` uploads each module as soon as it is built, and the report comes last.
If it failed only there, all other modules would already be in the repository, which refuses a second upload of the same
version: the version would be lost.

Without the profile, the module does nothing. It is nevertheless part of each build, because
`release:prepare` sets the version of a release only in the modules of its build.

The dependencies of the profile lead to all other modules, so that Maven builds this one last, also in a parallel
build. The goal fails if a module is not finished at that point.

To test the publication without a repository server, deploy to a local directory:

```bash
mvn deploy -P dependency-report -DaltDeploymentRepository=test::file:/tmp/deploy-test
```

To compare a release with its predecessor, pass the coordinates of the earlier SBOMs in `arguments`. The builds the
`maven-release-plugin` starts receive no other `-D` options of the calling Maven. The published report is the one of
`release:perform`:

```bash
mvn release:perform "-Darguments=-Dtl.dependencyReport.previousProduction=com.top-logic:tl-dependency-report:json:production:8.1.0 -Dtl.dependencyReport.previousBuild=com.top-logic:tl-dependency-report:json:build:8.1.0"
```
