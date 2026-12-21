---
description: Read when working on the TopLogic engine itself - creating engine modules, build/CI conformance, local build pitfalls, JavaDoc doclet warnings, the DeepL glossaries of the build, the dependency report (SBOM), known vulnerabilities of libraries (Dependency-Track), msgbuf, the demo apps.
order: 90
---

# Extending the engine

The articles of this chapter concern the development of the engine repository itself rather than applications built on it. They describe what a new engine module needs, which CI gates a local build does not reveal, when a successful local build still runs old code or misses messages, how to fix the warnings of the TLDoclet, how msgbuf message classes are generated, how the resource bundles are merged, how the build's DeepL glossaries are maintained, how the report on all third-party libraries is created and published, how known vulnerabilities in third-party libraries are found and resolved, and how to run the demo applications for a manual check.
