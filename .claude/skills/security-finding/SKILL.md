---
name: security-finding
description: Resolve the Trac tickets with the keyword SecurityFinding that the CI files for a vulnerable third-party library of the engine found by Dependency-Track - query the open tickets, analyse each advisory against the artifact actually shipped, and resolve it autonomously, by a pull request (version pin in tl-bom, updated webjar or vendored copy, removal of unused files) or by an analysis recorded in Dependency-Track (false positive, not affected), or hand it back to a human with NeedsTriage. Use when asked to "process the security findings", "work through the SecurityFinding tickets", or to analyse one such ticket.
allowed-tools: Bash, Read, Write, Edit, Grep, Agent
---

# Resolve security findings

The workflow, the ticket format and the outcomes are described in the article
`engine/known-vulnerabilities`
(`com.top_logic.basic/src/main/java/META-INF/tl-docs/engine/known-vulnerabilities.md`). Read it
first. This skill works **without asking a human**: every decision is written into the ticket, and
lands either as a pull request, where a human reviews it, or as an analysis in Dependency-Track,
whose audit trail shows it.

## Access to Dependency-Track

The environment provides `DEPENDENCY_TRACK_URL` (e.g. `http://docker:8089`) and
`DEPENDENCY_TRACK_API_KEY`, the key of a team with the permissions `VIEW_PORTFOLIO`,
`VIEW_VULNERABILITY` and `VULNERABILITY_ANALYSIS`. If one is missing or the server refuses the key,
stop and report it; never take another key.

Pass the key without showing it, e.g.

```bash
dt() { curl -sS --config <(printf 'header = "X-Api-Key: %s"\n' "$DEPENDENCY_TRACK_API_KEY") "$@"; }
dt "$DEPENDENCY_TRACK_URL/api/v1/project/latest/<project name>"         # project of the latest version
dt "$DEPENDENCY_TRACK_URL/api/v1/finding/project/<uuid>?suppressed=false" # its findings
```

Each finding carries the UUIDs of `component` and `vulnerability`; with the project UUID they
identify the finding for `GET` / `PUT /api/v1/analysis`.

## 1. Pick the tickets

`search_tickets` with `keywords~=SecurityFinding`, then drop the closed tickets and those that
also carry `NeedsTriage` (waiting for a human). Process them one after another. A ticket that needs a
change of the engine gets its own branch `CWS/CWS_<ticket>_security_<package>` from `origin/master`.

Claim the ticket first: owner `claude.code`, workflow action `approval_direct`.

## 2. Establish the facts

For each advisory of the ticket (the description lists them with their aliases):

1. **What is affected.** Read the advisory from OSV (`curl -s https://api.osv.dev/v1/vulns/<id>`),
   the GitHub Advisory Database (`https://api.github.com/advisories/<GHSA-id>`) and, for a CVE
   only known to NVD, its CPE configuration
   (`https://services.nvd.nist.gov/rest/json/cves/2.0?cveId=<CVE>`). Note the package names, the
   ecosystem and the affected version ranges.
2. **What is shipped.** The finding in Dependency-Track names the component. Find out which module
   brings it in: build the SBOM (`mvn -B com.top-logic:tl-maven-plugin:dependency-report` in the
   root after an `install`, see `engine/dependency-report`) and follow the `dependencies` entries of
   the component in `target/dependency-report/production.cdx.json`; for a Maven artifact,
   `mvn dependency:tree -pl <module> -Dincludes=<groupId>:<artifactId>` shows the path. A package
   of a webjar or a vendored script needs the file itself: unpack the jar into the scratchpad and
   read the shipped file.
3. **Is there a fix.** Maven Central (`https://repo1.maven.org/maven2/<group path>/<artifact>/maven-metadata.xml`),
   the npm registry (`https://registry.npmjs.org/<package>`), for a webjar also the versions of
   `org.webjars.npm:<package>`, the release notes of the library.
4. **Is it already handled.** An open Renovate ticket (`reporter=renovate-bot`, summary
   `Update dependency <package> ... [SECURITY]`) or an open pull request for the package: then
   comment the ticket with the reference and close it as `duplicate`; Renovate resolves it.

## 3. Decide and act

Exactly one outcome per advisory; a ticket may mix outcomes.

**False positive** - the advisory's affected package or version range does not cover the shipped
artifact (e.g. a range that ends below the shipped version, or an advisory of another package of
the same vendor). Record the analysis: state `FALSE_POSITIVE`, `suppressed: true`, details with the
ticket, the advisory's real scope and its source.

**Real, fixed version available.**
- Transitive Maven dependency: manage the fixed version in the dependency management of `tl-bom`,
  next to the library that requests it, with the comment
  `<!-- Note: Overrides the vulnerable version requested by <library> (<advisory>). -->`.
  Check with `dependency:tree` that the managed version wins.
- Direct dependency or webjar: update its version where it is declared, and the paths of its files
  where they changed.
- NPM package of a frontend build: follow the article `engine/new-react-module`, section "Changing an
  NPM dependency", and for a fixed version younger than seven days its section "Urgent security update".
- Vendored copy (listed in `META-INF/tl-libraries/*.cdx.json`): replace the files and update the
  list, see `third-party-libraries`.
- Files that the engine ships without using them (samples, demos, tests of a vendored library):
  remove them and their components from the list instead of updating them.

**Real, no fixed version.** Analyse whether the vulnerable code is reachable in the engine: which
API or option the advisory names, and whether the engine or the library calls it with that option
(grep the engine, read the call sites in the shipped script). Only if it is provably not reachable,
record the analysis: state `NOT_AFFECTED`, justification `CODE_NOT_REACHABLE` (or
`CODE_NOT_PRESENT` if the vulnerable code is not shipped at all), `suppressed: true`, details with
the ticket and the call site and why it does not hit the vulnerable path.

**Unclear** - reachability cannot be decided from code and advisory, or the fix needs a migration
(a major version, a replacement library). Record the analysis `IN_TRIAGE` with the analysis as
details, write the analysis into the ticket as a comment, add the keyword `NeedsTriage` (keep
`SecurityFinding`), and stop working on the ticket. Never suppress a finding to make it disappear.

An analysis is recorded with

```bash
dt -X PUT -H 'Content-Type: application/json' "$DEPENDENCY_TRACK_URL/api/v1/analysis" --data @analysis.json
```

where `analysis.json` holds `project`, `component`, `vulnerability` (UUIDs), `analysisState`,
`analysisJustification`, `analysisDetails`, `comment` and `suppressed`. Write the file into the
scratchpad. Record it on the latest version of the production project, and on the build-tools
project if the finding is reported there as well. Read it back with `GET /api/v1/analysis` to
check it landed.

## 4. Verify a change

- Build the changed modules (`mvn -B install -pl <modules>`) and, if a library version changed,
  the modules using it; run their tests as described in the repository `CLAUDE.md` (test classes
  of the module, never the `TestAll` of a core module). A changed webjar or script needs a check in
  the browser of a demo application that uses it.
- Rebuild the SBOM and check that the component has the fixed version, e.g. by asking OSV
  (`curl -s -d '{"package":{"purl":"<purl with version>"}}' https://api.osv.dev/v1/query`): the
  advisories of the ticket must be gone.

## 5. Deliver

- A change: commit `Ticket #<n>: <what was resolved>.`, push, open the pull request with the same
  title, and request the review of `jenkins` (see the repository `CLAUDE.md`).
- Comment the ticket with the analysis per advisory (outcome, evidence: advisory scope, shipped
  version, call site) and the pull request or the recorded analysis. Technical content only.
- A ticket settled only by analyses in Dependency-Track is closed as `fixed` after the comment.
- Never name an application built on the engine, in code, analyses or tickets.
