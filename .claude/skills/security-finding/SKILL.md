---
name: security-finding
description: Resolve the Trac tickets with the keyword SecurityFinding that the dependency check of the CI files for a vulnerable third-party library of the engine - query the open tickets, analyse each advisory against the artifact actually shipped, and resolve it autonomously by a pull request (suppression of a false positive, version pin in tl-bom, update of a vendored copy, suppression with expiry of an unreachable vulnerability without fix) or hand it back to a human with NeedsTriage. Use when asked to "process the security findings", "work through the SecurityFinding tickets", or to analyse one such ticket.
allowed-tools: Bash, Read, Write, Edit, Grep, Agent
---

# Resolve security findings

The workflow, the ticket format and the suppression files are described in the article
`engine/dependency-check` (`com.top_logic.basic/src/main/java/META-INF/tl-docs/engine/dependency-check.md`).
Read it first. This skill works **without asking a human**: every decision is written into the
ticket and lands as a pull request, where a human reviews it.

## 1. Pick the tickets

`search_tickets` with `keywords~=SecurityFinding`, then drop the closed tickets and those that
also carry `NeedsTriage` (waiting for a human). Process them one after another, each on its own
branch `CWS/CWS_<ticket>_security_<package>` from `origin/master`.

Claim the ticket before the first push: owner `claude.code`, workflow action `approval_direct`.

## 2. Establish the facts

For each advisory of the ticket (the description lists them with their aliases):

1. **What is affected.** Read the advisory from OSV (`curl -s https://api.osv.dev/v1/vulns/<id>`),
   the GitHub Advisory Database (`https://api.github.com/advisories/<GHSA-id>`) and, for a CVE
   only known to NVD, its CPE configuration
   (`https://services.nvd.nist.gov/rest/json/cves/2.0?cveId=<CVE>`). Note the package names, the
   ecosystem and the affected version ranges.
2. **What is shipped.** Build the SBOM (`mvn -B com.top-logic:tl-maven-plugin:dependency-report`
   after an `install` of the changed modules, see `engine/dependency-report`) and find the
   component in `target/dependency-report/production.cdx.json`; its `dependencies` entries name the
   module or library that brings it in. For a Maven artifact, `mvn dependency:tree -pl <module>
   -Dincludes=<groupId>:<artifactId>` shows the path. A finding inside a jar (RetireJS: a script
   bundled in a webjar) needs the jar itself: unpack it into the scratchpad and look at the
   bundled file.
3. **Is there a fix.** Maven Central (`https://repo1.maven.org/maven2/<group path>/<artifact>/maven-metadata.xml`),
   the npm registry (`https://registry.npmjs.org/<package>`), the release notes of the library.
4. **Is it already handled.** An open Renovate ticket (`reporter=renovate-bot`, summary
   `Update dependency <package> ... [SECURITY]`) or an open pull request for the package: then
   comment the ticket with the reference and close it as `duplicate`; Renovate resolves it.

## 3. Decide and act

Exactly one outcome per advisory; a ticket may mix outcomes.

**False positive** - the advisory's affected package or version range does not cover the shipped
artifact (typically NVD's CPE matching every artifact of a vendor's SDK, or a range that ends below
the shipped version). Add a suppression (format in `engine/dependency-check`) naming the ticket,
the advisory's real scope and its source, with `until` / `effectiveUntil` at most one year ahead.
Match the package as narrowly as possible: the package URL of the reported artifacts, never a
regular expression over all packages.

**Real, fixed version available.**
- Transitive Maven dependency: manage the fixed version in the dependency management of `tl-bom`,
  next to the library that requests it, with the comment
  `<!-- Note: Overrides the vulnerable version requested by <library> (<advisory>). -->`.
  Check with `dependency:tree` that the managed version wins.
- Direct dependency: update its version where it is declared.
- Vendored copy (listed in `META-INF/tl-libraries/*.cdx.json`): replace the files and update the
  list, see `third-party-libraries`.
- Files that the engine ships without using them (samples, demos, tests of a vendored library):
  remove them and their components from the list instead of updating them.

**Real, no fixed version.** Analyse whether the vulnerable code is reachable in the engine: which
API or option the advisory names, and whether the engine or the library calls it with that option
(grep the engine, read the call sites in the bundled script). Only if it is provably not reachable,
add a suppression with this analysis (the call site and why it does not hit the vulnerable path)
and an expiry date at most six months ahead.

**Unclear** - reachability cannot be decided from code and advisory, or the fix needs a migration
(a major version, a replacement library). Write the analysis into the ticket as a comment, add the
keyword `NeedsTriage` (keep `SecurityFinding`), and stop working on the ticket. Never suppress a
finding to make it disappear.

## 4. Verify

- Build the changed modules (`mvn -B install -pl <modules>`) and, if a library version changed,
  the modules using it; run their tests as described in the repository `CLAUDE.md` (test classes
  of the module, never the `TestAll` of a core module).
- Rebuild the SBOM and run `osv-scanner scan -L target/dependency-report/production.cdx.json
  --config=tools/security/osv-scanner.toml`: the advisories of the ticket must be gone (exit code
  0 means no finding at all, 1 means other findings remain).
- A suppression file must stay valid: the `dependency-check` file against its schema
  `https://jeremylong.github.io/DependencyCheck/dependency-suppression.1.3.xsd`.

## 5. Deliver

- Commit `Ticket #<n>: <what was resolved>.`, push, open the pull request with the same title, and
  request the review of `jenkins` (see the repository `CLAUDE.md`).
- Comment the ticket with the analysis per advisory (outcome, evidence: advisory scope, shipped
  version, call site) and the pull request. Technical content only.
- Never name an application built on the engine, in code, suppression notes or tickets.
