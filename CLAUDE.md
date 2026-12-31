# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project Overview

TopLogic is an open-source, model-based, no-code web application platform (declarative UML/BPMN modeling + WYSIWYG UI, extensible with Java components). Maven build; dual-licensed AGPL-3.0 / BOS-TopLogic-1.0.

## Build Commands

### Building the Project

```bash
# Build entire engine from root (tl-parent-all)
mvn install

# Build specific module (path-based -pl, from project root)
mvn install -pl com.top_logic.basic
```

Tests are skipped by default (`skipTests=true` in tl-parent-all), so `-DskipTests=true` is not needed.

**IMPORTANT**: Always build from the project root using `-pl <module-dir>`, never by `cd`-ing into a module directory. The build uses a workspace-local Maven repository. Never use the global Maven repository (`~/.m2/repository`) and never pass `-Dmaven.repo.local=$HOME/.m2/repository` — each workspace has its own local repo.

**Merge driver for resource bundles**: register the driver `tl-properties` once per clone (`git config include.path ../tools/git/gitconfig` in the main checkout, see [engine/git-merge-driver.md](com.top_logic.basic/src/main/java/META-INF/tl-docs/engine/git-merge-driver.md)). It merges `messages_*.properties` and `WEB-INF/conf/resources/*.properties` key by key, so two branches that add different keys no longer conflict.

### Running Tests

Tests are **skipped by default** (`skipTests=true` in tl-parent-all). To run tests:

```bash
# Run the test classes of the change — -Dtest MUST be the fully qualified class name
mvn test -DskipTests=false -pl com.top_logic.basic -Dtest=test.com.top_logic.basic.SomeTest
```

**Never run all tests of a large core module locally — neither yourself nor through a sub-agent.** Without `-Dtest`, the `TestAll` of `com.top_logic`, `com.top_logic.element` or `com.top_logic.basic*` runs for hours; the full suites are the job of the Jenkins build. Run the test classes of the change (`-Dtest=<FQN>,...`); the whole suite of a small feature module (a few minutes) is acceptable. Write this limit into every sub-agent brief.

The `-Dtest` value **must be the fully qualified class name** — a simple class name does not work because `tl-parent-core` configures Surefire with `<include>test/TestAll.java</include>`, which only an FQN overrides. Running a single method (`-Dtest=Class#method`) does **not** work for tests with a `suite()` method: the suite setup (XMLProperties init, service startup) is skipped and the test fails with "Cannot start configuration service".

**Local runs: only the default database.** Tests of the persistency layer run once per supported database (H2, MySQL, MSSQL, Oracle, PostgreSQL). Where a database server is not reachable, its runs fail (`Dropping tables in knowledge base 'Default' failed`, `Connection refused`) and hide real failures. Restrict them to the default database (H2):

```bash
mvn test -DskipTests=false -Dtl_test_onlyDefaultDB=true -pl com.top_logic.element -Dtest=<FQN>,...
```

- `tl_test_onlyDefaultDB` also works as an environment variable; `tl_test_defaultDB` selects another default database.
- A test explicitly bound to another database still runs with that database.
- A change of generated SQL, a `DBHelper` or the schema is not verified by H2 alone: say in the PR that the other databases are left to Jenkins.

**Stale dependency jars**: If compilation fails with "cannot find symbol" for classes that DO exist in the source tree, the local Maven repository has outdated jars. Fix: run `mvn install` on the dependency modules, then recompile the failing module.

**Build pitfalls**:
- **Use `mvn install`, not just `compile`**, when building dependent modules in sequence — downstream modules need the updated artifacts in the local Maven repository.
- **To force recompilation without clean**: `touch` the changed `.java` files, then run `mvn compile`.
- **Piping Maven output**: Always use `mvn -B` (batch mode) when piping output to `grep`, `tail`, etc. Without `-B`, Maven emits ANSI color codes that prevent text matching (e.g. `grep 'BUILD'` fails because the actual string is `[1;32mBUILD SUCCESS[m`).
- **Always preserve full build output**: Use `tee` to save output to a log file while still seeing it live: `mvn -B install -pl com.top_logic.basic 2>&1 | tee com.top_logic.basic/target/mvn-build.log`. This way you can search the full output afterwards without having to re-run the build.
- **GWT client → server WAR dependency**: `tl-react-flow-server` packages the GWT JavaScript from `tl-react-flow-client` as a WAR overlay. The Jetty server serves GWT files from the server's web-fragment.war, NOT from the client's. **Always rebuild `com.top_logic.react.flow.server` after changing `com.top_logic.react.flow.client`**, otherwise the app serves stale JavaScript. Full rebuild command: `mvn install -pl com.top_logic.react.flow.common,com.top_logic.react.flow.client,com.top_logic.react.flow.server,com.top_logic.demo`.
- **Never call `javac` directly** — always build through Maven (`mvn compile` / `mvn install`), which handles the classpath, dependency resolution, and source encoding.
- **Do not use the `-am` (also-make) flag** when verifying your own changes. List every module you modified explicitly on `-pl` (comma-separated, in dependency order). `-am` drags in the whole upstream dependency closure, hides which modules you actually touched, and slows every iteration down.

## Architecture & Module Layout

TopLogic is a layered Maven reactor of 110+ modules. Name prefixes:

- **`com.top_logic.*`** — framework and feature modules
- **`tl-*`** — build tooling, parent POMs, infrastructure
- **`ext.*`** — repackaged external libraries (CKEditor, Font Awesome, BPMN.js, …)
- **`test.*`** — test-only modules

Most modules are library-JAR *fragments* composed into applications: fragments use parent `tl-parent-core`, runnable apps use `tl-parent-app`. Projects outside the engine can instead use the packagings `tl-app` / `tl-fragment` of `tl-maven-plugin` with the BOM `tl-bom` and the feature starters `tl-starter-*`, see [application-project.md](com.top_logic/src/main/java/META-INF/tl-docs/application-project.md).

**Dependency direction is strictly bottom-up and must stay acyclic:** `com.top_logic.basic` (utilities, no other TL deps) → `basic.db` → `dob` / `dsa` (data access) → `com.top_logic` (knowledge base, model, layout) → feature modules → application modules. In particular, `basic.*` must never depend on a higher layer.

To find the module that owns a class or feature, use the `tl-mcp` tools (`module_of`).

## File Locations

Standard Maven layout, plus these TopLogic conventions:

- **Tests** live in `src/test/java`. New tests go into the package of the tested class (Maven standard, access to package-private members); most existing tests use the extra `test.` package prefix (`src/test/java/test/com/top_logic/...`), which stays allowed.
- **Webapp config** (web modules) under `src/main/webapp/WEB-INF/`: `layouts/` (layout XML), `model/` (model XML), `conf/` (app config), `kbase/` (kbase definitions).
- Model types are also declared in `*.type.xml`.

### Designs and Implementation Plans

Design specs and implementation plans are working documents and **never** go into the repository
(`docs/` was deleted for that reason in #29767). Write them to the git-ignored folder
`.superpowers/` (e.g. `.superpowers/specs/`, `.superpowers/plans/`), also when a skill suggests
`docs/superpowers/` or `docs/plans/`. A design to be shared goes as an attachment to the Trac ticket.
What lasts beyond the implementation ends up elsewhere:

- How a feature works and is used → a developer article under `META-INF/tl-docs/` (or a TL-Script
  help page, JavaDoc).
- Behaviour changes an application must react to → the `== Migration ==` section of the ticket
  description.
- Open items of an unfinished design → their own Trac tickets.

## Development Patterns

### Reuse First, No Almost-Duplicate Implementations

Before writing a new class, rule, control or command, search for an existing mechanism (grep and the
`tl-mcp` type-graph tools `query_types subtype_of`, `references_to`, `list_members`); before claiming a
framework limitation ("no channel for X"), search for the mechanism that already does it. If nothing
can be reused, build a reusable abstraction, never a bespoke one-off: new code is general and
parameterized by configuration, not welded to its one caller. A class named after its single use site
is the smell; two features needing the same bridge get one bridge serving both.

When an existing mechanism does nearly what is needed but treats some detail differently (e.g. an
odd input value), use it and change its behavior if the change is an improvement. Never copy part
of it into a parallel variant just to keep a questionable subtle difference alive; two converters,
parsers or resolvers for the same thing drift apart with every extension. If the difference really
matters, ask instead of deciding it by duplication.

### No Customer-Application Details in the Engine

The engine is used by many applications. Its code, JavaDoc, TL-Script help pages, `messages_*.properties`,
`tl-docs` articles, test data, configuration examples, commit messages, PR texts, and the summary and
description of Trac tickets **never** mention a customer application, nor a variable, type, module, view
or term of one, even if that application motivated the change. TopLogic is open source, so everybody
can read the commit history, and the release notes are generated from ticket summaries and
descriptions. A ticket *comment* may name the customer application and its details (e.g. to record
where a problem occurred and how it was worked around). Examples use only what the engine itself ships (its own aliases such as `%TRANSLATION_ENABLED%`,
types of the demo applications) or neutral placeholders (`%MY_SWITCH%`, `my.module:MyType`). A ticket
plan that names a customer detail is rewritten with an engine example before implementing; grep the
diff for such names before committing.

### Engineering Rules

- **Protocols and vendor APIs come from established libraries, never from hand-written clients**
  (OAuth/OIDC, JWT/JWS, cloud SDKs, mail). Check what is already on the classpath
  (`mvn dependency:tree -Dincludes=…`) and use it. "Avoid a dependency in a low layer" is no reason to
  reimplement a protocol — put the integration into its own module. Never replace library-based code
  with an own implementation.
- **Never document a gap as behavior.** A JavaDoc or article saying "X ignores this setting" / "not
  supported for Y" for something that should work is a missing feature dressed up as a contract.
  Implement it; when triaging, treat such a sentence as a defect, not as the specification.
- **Never offer "restrict the feature" as an option.** A configuration element (annotation, property,
  tag) may stand everywhere it fits and is honored there — e.g. a model annotation also among the
  `<annotations>` of a table column. When a test or a mechanism trips over such a place, make it work
  there instead of forbidding it or excluding it from the test.
- **Comments describe the present, not the past or the future.** No backward pointers ("unlike the
  legacy X", "replaces Z"; a forward pointer from old code to its replacement is fine), no
  "new"-labelling ("the new UI"), no reference to unbuilt work and no scaffolding (a property, field or
  method whose only rationale is work that does not exist yet).
- **Never mix natural languages in one text, and never put translations into code.** Text handed to a
  model is either English or a structured result (e.g. JSON) whose prose fields are in the language of
  the user — never an English sentence wrapping a German message. Tests use real `ResKey`s from a
  resource bundle, never `@en`/`@de` text pairs as Java or TL-Script literals.
- **No magic-string literals for command names, argument keys or map/JSON field keys.** One
  `static final String` constant, defined the first time the name appears and referenced from every
  site (the `@ReactCommand` / `@ReactParam` value, the `arguments.get(...)` of the handler, recorder
  code). JavaDoc references it with `{@link #CONST}` or `{@value}` instead of quoting the literal.
- **A feature an operator switches on or off gets a configuration variable**: an alias with an
  environment variable in the `*.conf.xml` of the module (pattern
  `<entry name="%AI_DEFAULT_MODEL%" value="${env:tl_ai_default_model:}"/>`), used in the service
  configuration and listed in the documentation of the module — not only a `@BooleanDefault` an
  application has to override in XML.

### Coding Conventions

**Member Variable Naming:**
- All member variables (instance fields) must start with an underscore `_` prefix
- This convention makes using `this.` unnecessary and clearly distinguishes member variables from local variables and parameters

### Configuration Framework

TopLogic uses a typed configuration system: config classes are annotated `ConfigurationItem` / `PolymorphicConfiguration` interfaces (properties declared via `@Name`, `@Mandatory`, …), loaded from XML via `InstantiationContext`.

**TypedConfiguration pitfalls:**
- `@ClassDefault(MyClass.class)` is REQUIRED on Config interfaces extending `PolymorphicConfiguration<T>` — otherwise the framework tries to instantiate the base interface.
- `@TagName("name")` only works in **list-typed** `PolymorphicConfiguration` properties. For single-valued properties, tag names do NOT work — the parser interprets child elements as property names. Fix: use a `List<>` property and extract the first element, or use `@DefaultContainer`.
- `@Mandatory` is at `com.top_logic.basic.config.annotation.Mandatory` (not `com.top_logic.basic.config`).
- Tests using TypedConfiguration need `TypeIndex.Module.INSTANCE` in their service setup.

### Knowledge Base Access

Objects are read/written through `PersistencyLayer.getKnowledgeBase()`. Wrap every mutation in a transaction: `kb.beginTransaction()`, perform the changes, `tx.commit()`, with `tx.rollback()` in a `finally` (a no-op after a successful commit).

### Access Control

Whether a user may perform an operation on an object is decided by two independent definitions: the grants of the object's type (`SecurityConfigurationService`) and the roles the user holds on the object (rules of the `AccessManager`). A security parent inherits roles, not grants. See [the access configuration article](com.top_logic/src/main/java/META-INF/tl-docs/access-configuration.md) for the check, the configuration syntax, the `internal` / `without-security` marks and the coverage check.

### Layout Components

The classic UI is assembled declaratively in `*.layout.xml` files under `WEB-INF/layouts/`. Its components, commands and layouts are in `tl-core-classic`, `tl-element-classic` and `tl-model-search-classic` (see the section "Repository Structure"); the core modules contain no classic UI. See the `tl-layout` skill for the template-call pattern, channel binding, and the component catalog.

### React Controls (`com.top_logic.layout.react`)

React controls MUST import `React` from `'tl-react-bridge'`, NEVER from `'react'` directly — importing from `'react'` bundles a duplicate React copy, causing "useState is null" runtime errors. The JS/TS build runs via `frontend-maven-plugin` during `mvn compile`; do not run `npx vite build` directly. The bundles it writes to `src/main/webapp/script/` are build products ignored by git, so a fresh checkout or branch switch needs a `mvn compile` of the React modules (Eclipse runs the build through m2e) before an app serves current client code. Containers are flush and content owns its breathing room: flowing content in a `<panel>` gets `with-inset="true"` on the panel. Everything else — the `.view.xml` layer, tables, overlays, a new `UIElement`, a React control module, theme tokens, parts, a customer's component library — is described in the articles of the chapter `view-layer` and in `engine/new-react-module`; find the one for the task with the `tl-mcp` tool `list_docs`.

### Model Definitions

Application data types are defined in `*.model.xml` files under `WEB-INF/model/`. See the `tl-model` skill for types, attributes, references, derived attributes, and wrapper generation.

### UI Labels and I18N

- English `messages_en.properties` (in `src/main/java/META-INF/`) are **generated during `mvn install`** from config-property names and JavaDoc — **never edit them by hand**; the next build overwrites them.
- German `messages_de.properties` are **hand-maintained**: the build seeds new keys via DeepL but never overwrites existing entries, so correcting a translation directly is the normal workflow.
- **Never pass `-Dmaven.javadoc.skip=true` when adding or renaming `I18NConstants`** — the `TLDoclet` runs in the javadoc lifecycle, so skipping it leaves the `messages_*.properties` stale.
- To change a label, add a `@Label` annotation (tooltip = getter JavaDoc), run `mvn install`, and commit both the Java change and the regenerated `messages_*.properties`.
- A user-visible error is a `com.top_logic.util.error.TopLogicException` with a `ResKey` constant of an `I18NConstants` class (`@en` JavaDoc default, name `ERROR_<DESCRIPTION>__<PARAM1>_<PARAM2>`); an internal programming error is a plain `RuntimeException`.

See [the i18n article](com.top_logic.basic/src/main/java/META-INF/tl-docs/i18n.md) for the full workflow and examples, and [local build pitfalls](com.top_logic.basic/src/main/java/META-INF/tl-docs/engine/local-build-pitfalls.md) when messages are missing after a build.

### TL-Script Builtin Functions

A TL-Script function is a `public static` method of a class extending `TLScriptFunctions` with a `@ScriptPrefix`. Its JavaDoc is the only source of its help: the script editors, the AI tool and the online documentation show the description, the `@param` and `@return` texts, and the examples in `<pre>`; the German texts are maintained in `messages_de.properties`. Refer to another function with `{@link OtherFunctions#method label}`, which becomes a link in the help (in German texts `<a class="tlObject" href="?page=functionName">…</a>`). Never write an `index.html` for a function; a folder `webapp/doc/<lang>/DeveloperGuide/TLScript/<Section>/<functionName>` with a `page.properties` gives it a place in the online documentation. `TestScriptFunctionInventory` records arguments, side effects, required operation and security of all functions: a changed line in its resource must be intended. See the JavaDoc of `TLScriptFunctions` for the annotations and the help page `TLScriptExtensions` for examples.

### JavaDoc Conventions

**Reference members, methods, and types with `{@link}`, not `{@code}`.** A `{@link #getScrollX()}`
is checked by the compiler/doclet, so a later rename breaks the build instead of silently leaving
stale documentation (`{@code scrollX}` would rot unnoticed). Reserve `{@code ...}` for things that
are not resolvable symbols: literals (`{@code null}`, `{@code true}`), expressions
(`{@code end >= start}`), method parameter names (JavaDoc has no link syntax for parameters), and
external/JS identifiers.

- In `*.proto` files, reference a field by its **proto field name**, not the generated getter:
  `{@link #strokeColor}` (same message) or `{@link OtherMessage#fieldName}` (another message). The
  msgbuf generator rewrites field links to the correct getter — do NOT guess `getStrokeColor()`.
- The `TLDoclet` "Invalid camel case word" warning flags bare `camelCase` words in JavaDoc — wrap
  them in a `{@link}` (preferred) or, only for non-symbols, `{@code}`.
- **Never downgrade a `{@link}` to `{@code}` to silence a doclet warning** — relocate the link (e.g.
  into `@implNote`, or link the class instead of the member) so it stays a checked reference. See
  [the JavaDoc warnings article](com.top_logic.basic/src/main/java/META-INF/tl-docs/engine/javadoc-warnings.md) for the full set of TLDoclet warnings
  and their fixes.

## Testing Conventions

- The module's `TestAll` (`AbstractBasicTestAll`) collects every test of the whole test source tree `src/test/java`: a public `TestCase` or a class with a static `suite()` method, named `Test<Something>` or `<Something>Test`. Put a new test into the package of the tested class; the `test.` package prefix of the existing tests (e.g., `test.com.top_logic.basic.GenericTest`) stays allowed. A module needs no surefire includes of its own.
- A test whose precondition the build may lack (a key, a browser, a network) calls `org.junit.Assume`; the `TestAll` reports a violated assumption as skipped (`AssumptionAwareRunner`).
- Tests requiring a knowledge base extend `AbstractDBKnowledgeBaseTest`

**A green local `mvn install` is not a green CI build** (tests are skipped locally). Before pushing a branch that adds or edits source or layouts: every new `.java` needs an SPDX header + class doc comment, every new/edited `*.xml` layout must be `XMLPrettyPrinter`-normalized, and `-DskipTests=true` even skips test *compilation* so broken test code can pass a local build. See [the build conformance article](com.top_logic.basic/src/main/java/META-INF/tl-docs/engine/build-conformance.md).

### Manual Verification with Playwright

After implementing a UI feature or fix, always verify it manually in a running application using Playwright before reporting the work as done:

1. **Ensure the feature is accessible in a demo app** — `com.top_logic.demo` for a feature of the classic UI, `com.top_logic.demo.react` for a feature of the React UI (`tl-demo` has no React UI). If it is not already wired into the demo app, add the necessary configuration (layouts, views, model entries) so it can be reached in the browser.
2. **Start the demo app** using the `tl-app` skill.
3. **Verify the feature** by navigating to it, interacting with it, and checking it behaves as expected. **Delegate the browser interaction loop to a sub-agent** so its hundreds of round-trips don't re-bill the main thread's context on every turn — see the `tl-app` skill's "Verifying in the browser" section for the sub-agent brief and the snapshot-vs-screenshot guidance.
4. **Only then report the work as complete.**

## Important Notes

### Demo App Credentials

The demo application's default developer login is `root` / `root1234`. For the demo app URLs (the classic `tl-demo` UI is at `/tl-demo/servlet/LayoutServlet`, the React demo `tl-demo-react` at `/view/`) and scripted-test notes, see [the demo apps article](com.top_logic.basic/src/main/java/META-INF/tl-docs/engine/demo-apps.md).

### New Module Setup

A new module uses the parent POM `tl-parent-core-internal` and is registered in `tl-parent-engine/pom.xml`; see [the new module checklist](com.top_logic.basic/src/main/java/META-INF/tl-docs/engine/new-module-checklist.md) for the rest, and [the engine's dependency report](com.top_logic.basic/src/main/java/META-INF/tl-docs/engine/dependency-report.md) for a module that is not delivered or that no other module requires.

### Third-Party Code and NPM Packages

Whoever copies third-party code into a module (class, script, font, style sheet, schema) lists it with version, origin and license in `src/main/java/META-INF/tl-libraries/<name>.cdx.json`; a module shipping NPM packages or GWT output runs the goal `npm-libraries` or `gwt-libraries` of `tl-maven-plugin`. See [the article on third-party libraries](com.top_logic.basic/src/main/java/META-INF/tl-docs/third-party-libraries.md), also for license corrections and the report on all libraries (SBOM).

### Resource File Normalization

`.properties` files under `WEB-INF/conf/resources/` must be normalized. See the `tl-model` skill ("Normalizing resource files") for the command and the mandatory `-N` flag.

### Layout Normalization

XML layout files must be normalized using:

```bash
mvn exec:java@normalize-layouts
```

This runs `com.top_logic.basic.xml.XMLPrettyPrinter` on layout directories.

## Repository Structure

- **tl-core-classic/, tl-element-classic/, tl-model-search-classic/** - The classic UI of the core
  modules `com.top_logic`, `com.top_logic.element` and `com.top_logic.model.search`: components
  (`LayoutComponent`), form fields, controls, commands (`CommandHandler`, `ExecutabilityRule`),
  layouts, JSP pages, the `LayoutServlet`, the script recorder. Java packages are the same as in the
  core module. Further classic UI is in the other modules named `*-classic`. A neutral module or a
  module of the React UI never depends on one of them; the enforcer rule `bannedDependencies` in the
  POMs of `com.top_logic.demo.react`, `tl-starter-ai` and `tl-starter-ai-search`, and `TestNoClassicUI`
  in `com.top_logic.demo.react` check this.
- **com.top_logic.demo/** - Demo application `tl-demo` with the classic layout UI only: no React
  view layer and none of the services of `com.top_logic.layout.react` / `com.top_logic.layout.view`
  (checked by the enforcer rule `bannedDependencies` in its POM).
  It depends on the legacy `graphic.blocks.*` diagram stack and serves its webapp resources.
- **com.top_logic.demo.react/** - React-only demo application `tl-demo-react` on the `.view.xml`
  layer, the test bed for React UI features (see its `TRIAGE.md`). It does not depend on the legacy
  `graphic.blocks.*` modules; its flow diagram comes from the `com.top_logic.react.flow.*` modules.
- **tl-ai-\*/, tl-chat/, tl-chat-classic/** - The AI modules and their demo application `tl-ai-demo`,
  in packages below `com.top_logic.ai`. The developer articles of the chapter `ai` (in `tl-ai-core`)
  describe them.
- **`<module>/src/main/java/META-INF/tl-docs/**/*.md`** - developer articles that also apply when building
  an application on the engine. They ship in the module's jar, so an application workspace finds them
  through the `tl-mcp` tools `list_docs` / `read_doc`, and a running React application shows them in the
  *Documentation* window of its development menu (`dev-docs.view.xml`, shown while UI inspection is on).
  - The path without `.md` is the article name (`view-layer/tables`). A folder is a chapter, described by
    its `index.md`; folders of the same path in several modules form one chapter.
  - Each file starts with a front matter block: `description` says when to read it (worded as a trigger
    for an agent, naming the concrete tags / classes it covers), optional `order` places it in its chapter.
  - A link to another article uses the `doc:` scheme with the article name relative to the `tl-docs` root:
    `[spacing](doc:view-layer/basics#spacing-model)`, also across modules. `TestDocumentation` (run by
    every module's `TestAll`) checks descriptions and links of the module's articles, see
    [build-conformance.md](com.top_logic.basic/src/main/java/META-INF/tl-docs/engine/build-conformance.md).
  - Keep an article to one theme (a few hundred lines); split a growing one into a chapter.
  - An article that only matters for engine development belongs in the `engine/` chapter (in `com.top_logic.basic`).

## Trac Ticket System

This project uses **Trac** for issue tracking. Tickets are referenced using the format `#<number>` (e.g., `#29053`).

### MCP Server Integration

A Trac MCP server (provided by the `tl-dev` Claude Code plugin, installed once per machine) lets Claude Code interact with tickets at `http://tl/trac/`. See `mcp-servers/README.md` for the one-step setup.

**When discussing "tickets" in this project, always use the Trac MCP server tools to retrieve ticket information.**

**Issue tracking is maintained in Trac, PR review comments are maintained in Gitea.** When asked for "issue comments" for a PR, automatically derive the ticket number from the PR title and look it up in Trac (e.g. via `get_ticket_changelog`) — do not use Gitea issue APIs for this.

**Tickets for tl-engine always get the component `tl`.** Do not derive the component from the affected module (there is no component such as `tl-graphic-blocks`), even if an existing ticket carries a different value.

**`update_ticket` silently ignores top-level fields (status, owner, description, …) — nest them under `attributes`.** `{"ticket_id": N, "status": "accepted"}` returns "Updated ticket #N" but changes nothing (the Modified timestamp stays untouched, and a later push is rejected by the ticket-status hook). Use `{"ticket_id": N, "attributes": {"status": "accepted", "owner": "…"}}` and verify with `get_ticket`; a landed change is echoed in the answer (e.g. `description='...'`).

**Conventions the tools do not enforce:**
- `cc` = `framework` on every ticket.
- A follow-up ticket — one that fixes what another, not yet released ticket broke, so that the fix gets no release-notes entry of its own — gets the keyword `FollowUp` and names the ticket that introduced the defect in `relatedproblems` (`#29552, #29561`), not the ticket during which the defect was noticed. A released origin (check its milestone) makes it an ordinary defect ticket. Set both with `update_ticket` `attributes` after creation; `get_ticket` does not display them.
- The push hook refuses a branch whose ticket is still `new`: accept the ticket (owner `claude.code`, `approval_direct`) before the first push.
- Closing as duplicate, invalid or wontfix: run the workflow action `rejectnew` on the `new` ticket (`attributes: {"action": "rejectnew", "action_rejectnew_resolve_resolution": "invalid"}`) — never accept it first; `close_ticket` offers no closing step for a `new` ticket.
- Ticket comments carry technical content only; process and housekeeping remarks belong in the chat response.

**Search before filing a ticket.** Before every `create_ticket`, run `search_tickets` with one filter at a time over the key terms of the symptom (`summary~=<key term>`, `description~=<class, method or element name>`, German and English), closed tickets included. An open match gets a comment with the new case instead of a new ticket; a closed one (especially `wontfix`) is reopened or referenced, never silently filed again; a related one is named in the new ticket. Name the search and its result when reporting the filed ticket. This also holds where a skill says filing "needs no question".

**Fix related problems, never file tickets for them.** Every defect, gap or rough edge found during a work line and related to it (same class, same feature, hit by its demo or its tests, also if it existed before) is fixed in the same branch — neither a new ticket nor "mentioned in the PR" is an option. Only for a problem that has nothing to do with the work, ask before filing a ticket.

**One problem, one ticket.** Preparatory changes, engine extensions and the view that uses them belong into the one ticket (and PR) of the problem they solve; never file several tickets for the steps of one solution.

**Releases are not cut from this repository's tooling.** Building a release is the Jenkins job; the Trac bookkeeping around it (closing the release tickets, the milestone, the `relatedmilestones` marking, the migration keywords) is the `tl-release` command and the `tl-release` skill, both provided by the `tl-dev` plugin.

**Migration / upgrade instructions go into the ticket DESCRIPTION, not a comment.** The release changelog is generated from ticket descriptions only — comments, PR bodies, and commit messages do not reach it. Append a `== Migration ==` section to the existing description via `update_ticket` (with the full description text) and flag the ticket with the `RequiresMigration` keyword — that is the keyword the release milestones query, so a section without it never reaches the changelog.

Write and check the section with the `tl-migration-guide` skill of the `tl-dev` plugin before requesting the review of a PR.

**Important**: Trac uses WikiFormatting syntax (not Markdown) for ticket descriptions and comments. Key syntax:
- Headings: `= Title =`, `== Subtitle ==`
- Bold: `'''text'''`
- Code blocks: `{{{` ... `}}}` with optional syntax highlighting `{{{#!java`

## VCS

TopLogic uses Git as Version Control System

### Git Commit Message Convention

Commit messages in this project must follow a specific format:

- **Format**: `Ticket #<number>: <description>`
- **Example**: `Ticket #28934: Add data URI SVG support to SVGReplacedElementFactory.`
- **Never amend commits** unless explicitly asked to do so. Always create new commits.
- Keep the message plain and focused on describing the change.
- **Commit completed work at the end of each turn** without waiting to be asked, so every step of
  work lands as its own commit. Group unrelated changes into separate commits.
- **A merge commit is accepted by the push hook only as `Merge remote-tracking branch 'origin/master'
  into ...`.** Merging another CWS branch needs an explicit message
  (`git merge -m "Ticket #<n>: Merge ..." origin/CWS/CWS_<m>_...`); the default message is refused as
  "missing ticket".

### Git PR Conventions

**Branch naming:**
- Format: `CWS/CWS_<ticket-number>_<short-description>` (e.g., `CWS/CWS_28934_svg_data_uri`)
- The short description is optional but recommended

**PR title:**
- Must start with `Ticket #<number>: <description>` (same format as commit messages)
- Example: `Ticket #28934: Add data URI SVG support to SVGReplacedElementFactory.`
- To get the correct issue/ticket for a PR it must be determined from the PR title. In rare cases, when the title is wrong, the correct issue can be determined from the commit messages.

**CI:** Jenkins builds a PR only when a review is requested from the Gitea user `jenkins` — opening a PR or pushing to it
starts nothing. Request it right after creating the PR and again after every push to its branch (Gitea MCP
`pull_request_write method=add_reviewers reviewers=["jenkins"]`). Only a *new* request triggers a build: if a `jenkins`
request is still pending, remove it (`remove_reviewers`) and add it again. Jenkins posts the result as a review
(APPROVED on success, REQUEST_CHANGES on failure).

**After merge:** The source branch is deleted automatically.

**A defect a reviewer finds is fixed in the reviewed PR, even if another open PR already fixes it.**
Never answer "pre-existing, handled by !N" and leave the PR unchanged. When the fix lives in another
open branch, stack the PR on it instead of duplicating the fix: merge that branch in (explicit
message, see above), say "stacked on !N, merge it first" in the PR body, and fix any combination issue
in the stacked branch.

**A PR that contains the branch of another open PR targets that branch** (`base=<branch>` at creation,
`pull_request_write method=update base=<branch>` later), so that Gitea shows only its own diff; Gitea
retargets it to master when the parent is merged.

## msgbuf Library

The project uses the [msgbuf](https://github.com/msgbuf/msgbuf) library for type-safe protocol message generation from `.proto` files. For the `JsonWriter` writer-type pitfall and the generator-plugin invocation, see [the msgbuf article](com.top_logic.basic/src/main/java/META-INF/tl-docs/engine/msgbuf.md).
