---
description: Read before pushing an engine branch that adds or edits source or layouts - the CI gates a local mvn install misses - SPDX header and class comment (TestComment), XMLPrettyPrinter-normalized layouts (TestLayoutsNormalized), which tests the TestAll collects (whole src/test/java, package of the tested class, Assume counts as skipped, TestAll.target), and -DskipTests=true skipping test compilation.
order: 20
---

# Build conformance & CI gates

A green local `mvn install` does **not** prove a branch will pass CI. Tests are skipped by default locally, and several conformance checks run only per-module via `TestAll` (plus TLDoclet warnings that make the Jenkins build UNSTABLE). Before pushing a branch that adds or edits source or layout files, check the following.

## New `.java` files: SPDX header + class comment

Every new `.java` file needs an SPDX copyright header **and** a class-level `/** … */` doc comment, or `test.com.top_logic.basic.TestComment.testSourceFiles` fails with *"Could not find class comment."* Its `classPattern` matches `class` / `interface` / `enum` / `record` / `@interface`.

The modules of the engine (Maven group `com.top-logic`) have the header defined in `CopyrightHeader` (`com.top_logic.basic.generate`), which the generators of Java sources write as well. A module with another header sets `<copyright-header>` of `TestComment$Config` in its test configuration; `test-proprietary-license.config.xml` contains the one for a module that is not dual licensed. Running the `TestAll` with `-DTestComment.doRepair=true` writes the header into the files without it, with the year of the existing header or the current one.

## New / edited layouts: must be normalized

Every new or edited `*.xml` layout must be byte-identical to `XMLPrettyPrinter` output — in particular **no trailing newline** after the root element — or `TestLayoutsNormalized.testLayouts` fails with *"… : Not normalized."*

Normalize a **single file** with the generic exec goal:

```bash
mvn -B exec:java -pl com.top_logic.basic \
    -Dexec.mainClass=com.top_logic.basic.xml.XMLPrettyPrinter \
    -Dexec.args="<abs-path-to-file-or-dir>"
```

It prints `Updating: <file>` when it actually rewrites. The named `exec:java@normalize-layouts` execution ignores a `-Dtl.layoutDir` override (the argument is bound from the POM), so it silently no-ops on an arbitrary path — use it only for the whole-tree normalize (`mvn exec:java@normalize-layouts`).

## Developer documentation: `TestDocumentation`

`test.com.top_logic.basic.TestDocumentation` runs in every module's `TestAll` (like `TestComment`) and checks the
articles the module ships below `src/main/java/META-INF/tl-docs/` against the module's class path:

- every chapter and article has a `description` in its front matter;
- every `doc:` link names an article on the class path, so an article links only to articles of its own module and of
  the modules it depends on, and a section it names is a heading of that article;
- every `#section` link names a heading of the article itself;
- a relative link or image names a file of the documentation (a link to an `.md` file leads to that article, so
  it must exist like a `doc:` target); a link to a file outside of it (e.g. `../../docs/faq/other.md`) leads nowhere
  in the application;
- no Markdown file is left in the workspace folder `docs/faq/`.

A link in code (a code span or block) is text and is not checked.

## Tests run only through `TestAll`

Surefire runs a single class in every module: the engine's generic suite `test/TestAll.java` (include in `tl-parent-core`). It collects the tests of the module's whole test source tree `src/test/java` - every public `TestCase` or class with a static `suite()` method whose simple name is `Test<Something>` or `<Something>Test` - and adds the module-independent checks of this article. A test that the `TestAll` does not collect is never run by CI, so check name and visibility of a new test class; a module needs no surefire includes of its own.

- A new test lives in the package of the class it tests (`com.top_logic.foo.TestBar` in `src/test/java`), so it can reach package-private members. The package prefix `test` of most existing tests (`test.com.top_logic.foo.TestBar`) stays allowed; a test helper that could be mistaken for a production class of the same package (e.g. an `I18NConstants` with the keys of a test model) belongs below it.
- A test whose precondition the build may lack (a key, a browser, a network) calls `org.junit.Assume`. The `TestAll` runs with `AssumptionAwareRunner` and reports a violated assumption as skipped, not as an error.
- The test classes of a module share one JVM and, when their setups are equal, one knowledge base. A test must not expect that the knowledge base holds only its own objects - count or filter its own objects instead of all instances of a type.
- `-DTestAll.target=<path>` (a test file or directory relative to the module, with `-DTestAll.recursive=true` for subdirectories) runs a part of the tests through the `TestAll`.

## `-DskipTests=true` also skips test *compilation*

Skipping tests in this reactor also skips compiling the test sources, so a green `mvn install -DskipTests=true` can hide broken test code — an API change (e.g. changing a config-getter's type, deleting a class) can leave test files that no longer compile while the build still reports BUILD SUCCESS.

Skipping the *execution* of the multi-hour core suites (`com.top_logic`, …) is fine, but after touching a module's public API, run at least a test-compile for that module before calling it done:

```bash
mvn test -DskipTests=false -pl <module>     # small/new module with a fast suite
mvn test-compile -pl <module>               # at minimum, prove the test code compiles
```
