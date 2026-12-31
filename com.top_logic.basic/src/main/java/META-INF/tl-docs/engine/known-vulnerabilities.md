---
description: Read when a third-party library of the engine has a known vulnerability, when working on a ticket with the keyword SecurityFinding, or when changing how vulnerabilities are found - the SBOMs in Dependency-Track (projects "<name> - production" / "- build tools", uploaded by tl-ci-dependencies), what the SBOM covers (transitive dependencies, vendored copies, webjar packages, not the bundle of swagger-ui-dist), the finding tickets filed by the CI (reporter build, line "Finding: <purl>"), the division of work with Renovate, recording a decision as analysis in Dependency-Track (states, justification, suppression), and the skill security-finding that resolves the tickets.
order: 48
---

# Known vulnerabilities in third-party libraries

Renovate keeps the libraries the engine declares up to date and files a ticket and a pull request
for every security update. Everything else is found by Dependency-Track and resolved through a
ticket:

- libraries that no POM declares, because another library requests them (transitive dependencies),
- copies of third-party code in the repository, listed in `META-INF/tl-libraries/*.cdx.json`,
- npm packages served by a webjar,
- advisories published after a release, for the libraries of that release.

## What is checked

The CI creates the SBOMs of the engine with the goal `dependency-report` (see
[engine/dependency-report](doc:engine/dependency-report)) after each release and each preview and
uploads them to Dependency-Track: `production.cdx.json` into the project `<name> - production`,
`build.cdx.json` into `<name> - build tools`. A release gets its own version there, the previews of a
line update one version (e.g. `8.1.0-alpha`). Dependency-Track compares the components with the
advisories of OSV (GitHub Advisory Database, advisories of Maven and npm, NVD) by their package URL
and keeps doing so for every version it holds, also for advisories published later.

A vulnerability is only found for a component the SBOM lists under the name the advisory uses. The
SBOM contains:

- every Maven artifact of the delivery, transitive ones included,
- the libraries the modules list (see [third-party-libraries](doc:third-party-libraries)): npm
  packages of a frontend build, code compiled with GWT, copied code,
- the npm package of every webjar that describes it (`org.webjars.npm`, `org.webjars.bower`),
  under its npm package URL, see [Scripts from a webjar](doc:third-party-libraries#scripts-from-a-webjar).

Not visible are the packages bundled into a prebuilt script of a library, e.g. the 116 npm packages
inside the bundle of `swagger-ui-dist`. Only `swagger-ui-dist` itself is checked.

## Finding tickets

A job of the CI reads the findings of the production project of the latest version from
Dependency-Track and files a ticket for each package with a finding, unless

- the finding has an analysis that settles it (state `FALSE_POSITIVE`, `NOT_AFFECTED` or
  `RESOLVED`) or is suppressed,
- an open ticket of Renovate (reporter `renovate-bot`, summary `Update dependency <package> ...
  [SECURITY]`) concerns the same package, or
- an open finding ticket concerns the same package: then a new advisory is added to that ticket
  as a comment.

The tickets are reported by the account `build` and carry the keyword `SecurityFinding`; there is
one ticket per package, not per advisory. The description starts with the line

```
Finding: <package URL without version>
```

(e.g. `Finding: pkg:maven/org.apache.opennlp/opennlp-tools`), by which the job recognizes the ticket,
followed by a table of the advisories (identifier with aliases, severity), the versions found and the
link to the project in Dependency-Track.

## Resolving a finding

Each advisory gets exactly one outcome:

| Outcome | Change |
|---|---|
| False positive: the advisory does not cover the shipped artifact | analysis `FALSE_POSITIVE`, suppressed |
| Fixed version available | version managed in `tl-bom` (transitive dependency), updated declaration, webjar or vendored copy, or removal of shipped files that are not used |
| No fixed version, vulnerable code not reachable | analysis `NOT_AFFECTED` with justification `CODE_NOT_REACHABLE` or `CODE_NOT_PRESENT`, suppressed |
| Not decidable | analysis `IN_TRIAGE`, ticket keyword `NeedsTriage` for a human |

npm refuses a fixed version that is younger than seven days. The article `engine/new-react-module`, section
"Urgent security update", describes the exception.

A change of the engine goes through a pull request; its finding disappears with the next upload of
the SBOM. A decision without a change is recorded in Dependency-Track as the analysis of the finding
(`PUT /api/v1/analysis` with the UUIDs of project, component and vulnerability, or the tab *Audit
Vulnerabilities* of the project). The details of the analysis name the ticket and the evidence: the
real scope of the advisory, the shipped version, the call site that does not reach the vulnerable
code. A suppression never replaces an available update.

The analysis belongs to the project version it is recorded on. The CI creates a new version of a
project as a copy of the latest one with its analyses, so a decision recorded on the preview line
carries over to the release and the next line.

The skill `security-finding` of the repository (`.claude/skills/security-finding`) processes the
tickets with the keyword `SecurityFinding` without asking. The same steps apply when resolving a
finding by hand.
