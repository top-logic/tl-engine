---
description: Read when a third-party library of the engine has a known vulnerability, when working on a ticket with the keyword SecurityFinding, or when changing the check for known vulnerabilities - the scan with dependency-check-maven (NVD, RetireJS, Sonatype OSS Index, property tl.dependencyCheck.ossIndex) and osv-scanner on the SBOM, the suppression files tools/security/dependency-check-suppressions.xml and tools/security/osv-scanner.toml, the format of the finding tickets filed by the CI, the division of work with Renovate, and the skill security-finding that resolves the tickets.
order: 48
---

# Known vulnerabilities in third-party libraries

Renovate keeps the libraries the engine declares up to date and files a ticket and a pull request
for every security update. What Renovate cannot update is found by a scan of the CI and resolved
through a ticket:

- libraries that no POM declares, because another library requests them (transitive dependencies),
- copies of third-party code in the repository, listed in `META-INF/tl-libraries/*.cdx.json`
  (see [third-party-libraries](doc:third-party-libraries)),
- scripts bundled inside a jar, e.g. in a webjar,
- advisories that no package database maps to a version range of a package.

## The scan

The scan uses two tools, because neither finds everything:

| Tool | Data | Matches by | Finds in addition |
|---|---|---|---|
| `dependency-check-maven` | NVD, RetireJS, optionally Sonatype OSS Index | CPE (vendor, product, version) guessed from the jar | scripts bundled inside a jar, advisories only known by CPE |
| `osv-scanner` | OSV.dev: GitHub Advisory Database, NVD, advisories of npm, Maven, ... | package URL | vendored copies listed in the SBOM, precise version ranges |

The CPE matching of NVD produces false positives: an advisory for one artifact of a vendor's SDK
is reported against every artifact of that SDK. These are suppressed, see below.

The CI runs the scan daily, in the root directory after an `install` of all modules:

```bash
mvn dependency-check:aggregate
mvn com.top-logic:tl-maven-plugin:dependency-report
osv-scanner scan -L target/dependency-report/production.cdx.json \
    --config=tools/security/osv-scanner.toml --format=json --output=target/osv-scanner.json
```

`dependency-check` writes its reports to `target/dependency-check-report.*`; the CI reads
`dependency-check-report.json`. `osv-scanner` exits with code 1 when it reports findings; only a
higher code is an error. The dependency report is described in
[engine/dependency-report](doc:engine/dependency-report).

The Sonatype OSS Index charges its lookups by credits. Its analyzer is therefore off by default and
switched on by the CI in one run a week with `-Dtl.dependencyCheck.ossIndex=true`. Its credentials
come from the environment variables `TL_OSS_INDEX_USERNAME` and `TL_OSS_INDEX_PASSWORD`, the key of
the NVD API from `TL_NVD_API_KEY`; the CI job binds them from its credentials, so they appear neither
on the command line nor in the log. When the OSS Index refuses a request, the scan only logs a
warning.

The configuration of `dependency-check-maven` in `tl-parent-all` is not inherited: it only applies
to the scan of the engine, not to an application whose POM inherits from `tl-parent-app`.

## Suppressions

A finding that needs no change is suppressed in the repository, so that every suppression is
reviewed in a pull request:

- `tools/security/dependency-check-suppressions.xml` for `dependency-check-maven`
  ([format](https://jeremylong.github.io/DependencyCheck/general/suppression.html)): a `suppress`
  element with `notes`, the `packageUrl` of the reported artifacts and the identifier of the
  advisory, `cve` for a CVE, `vulnerabilityName` for another identifier (e.g. a GHSA).
- `tools/security/osv-scanner.toml` for `osv-scanner`: an `IgnoredVulns` entry with `id`,
  `effectiveUntil` and `reason`.

Every entry names the ticket and the reason, and expires (`until`, `effectiveUntil`): a false
positive at most a year ahead, an unreachable vulnerability without a fix at most six months ahead.
After the expiry date, the finding is reported again and checked anew. An entry is only allowed for
a false positive (the advisory does not cover the shipped artifact) or for a vulnerability whose
code the engine provably does not reach. It never replaces an update that is available.

## Finding tickets

For each finding the CI files a ticket, unless

- a suppression covers it,
- an open ticket of Renovate (reporter `renovate-bot`, summary `Update dependency <package> ...
  [SECURITY]`) concerns the same package, or
- an open finding ticket concerns the same package: then a new advisory is added to that ticket
  as a comment.

The tickets are reported by the account `build` and carry the keyword `SecurityFinding`; there is
one ticket per package, not per advisory. The description starts with the line

```
Finding: <package URL without version>
```

(e.g. `Finding: pkg:maven/org.apache.opennlp/opennlp-tools`), by which the next scan recognizes the
ticket, followed by a table of the advisories (identifier with aliases, severity, source of the
finding), the versions found and the modules through which the package is used.

## Resolving a finding

The skill `security-finding` of the repository (`.claude/skills/security-finding`) processes the
tickets with the keyword `SecurityFinding` without asking. For each advisory it establishes what the
advisory affects, what the engine ships and whether a fix exists, and resolves the ticket by a pull
request:

| Outcome | Change |
|---|---|
| False positive | suppression with the real scope of the advisory |
| Fixed version available | version managed in `tl-bom` (transitive dependency), updated declaration or vendored copy, or removal of shipped files that are not used |
| No fixed version, code not reachable | suppression with the analysis and an expiry date |
| Not decidable | analysis as ticket comment, keyword `NeedsTriage` for a human |

The same steps apply when resolving a finding by hand.
