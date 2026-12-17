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

**IMPORTANT**: Always build from the project root using `-pl <module-dir>`, never by `cd`-ing into a module directory. The build uses a workspace-local Maven repository; generate it once per workspace with `.claude/scripts/local-m2.sh`. Never use the global Maven repository (`~/.m2/repository`) and never pass `-Dmaven.repo.local=$HOME/.m2/repository` — each workspace has its own local repo.

**Merge driver for resource bundles**: register the driver `tl-properties` once per clone (`git config include.path ../tools/git/gitconfig` in the main checkout, see [engine/git-merge-driver.md](com.top_logic.basic/src/main/java/META-INF/tl-docs/engine/git-merge-driver.md)). It merges `messages_*.properties` and `WEB-INF/conf/resources/*.properties` key by key, so two branches that add different keys no longer conflict.

### Refreshing the Workspace After a Branch Switch

Switching branches or pulling can leave stale jars in the local Maven repo (installed artifacts older than — or built from a different branch than — the current sources). A full rebuild is expensive; detect and rebuild only the stale modules:

```bash
.claude/scripts/rebuild-stale.sh            # detect + rebuild stale modules
.claude/scripts/rebuild-stale.sh --dry-run  # only list them
```

**Run it after every pull or branch switch, not just when something looks broken** — it is the cheap step that reconciles the local repo with the working tree, including newly registered modules (flagged `[no jar]`). The one case it cannot catch is a module present in the source tree but not yet registered in any aggregator's `<modules>` list. The script's header comment documents the staleness rules (source-, dependency-, and branch-state-stale) and why each is needed.

### Running Tests

Tests are **skipped by default** (`skipTests=true` in tl-parent-all). To run tests:

```bash
# Run tests in specific module (from project root)
mvn test -DskipTests=false -pl com.top_logic.basic

# Run single test class — -Dtest MUST be the fully qualified class name
mvn test -DskipTests=false -pl com.top_logic.basic -Dtest=test.com.top_logic.basic.SomeTest
```

The `-Dtest` value **must be the fully qualified class name** — a simple class name does not work because `tl-parent-core` configures Surefire with `<include>test/TestAll.java</include>`, which only an FQN overrides. Running a single method (`-Dtest=Class#method`) does **not** work for tests with a `suite()` method: the suite setup (XMLProperties init, service startup) is skipped and the test fails with "Cannot start configuration service".

**Important**: Tests require database configuration. Many tests use H2 in-memory databases, but some require specific database drivers (MySQL, Oracle, PostgreSQL, DB2, MS SQL Server).

**Stale dependency jars**: If compilation fails with "cannot find symbol" for classes that DO exist in the source tree, the local Maven repository has outdated jars. Fix: run `mvn install` on the dependency modules, then recompile the failing module.

**Build pitfalls**:
- **Use `mvn install`, not just `compile`**, when building dependent modules in sequence — downstream modules need the updated artifacts in the local Maven repository.
- **To force recompilation without clean**: `touch` the changed `.java` files, then run `mvn compile`.
- **Piping Maven output**: Always use `mvn -B` (batch mode) when piping output to `grep`, `tail`, etc. Without `-B`, Maven emits ANSI color codes that prevent text matching (e.g. `grep 'BUILD'` fails because the actual string is `[1;32mBUILD SUCCESS[m`).
- **Always preserve full build output**: Use `tee` to save output to a log file while still seeing it live: `mvn -B install -pl com.top_logic.basic 2>&1 | tee com.top_logic.basic/target/mvn-build.log`. This way you can search the full output afterwards without having to re-run the build.
- **GWT client → server WAR dependency**: `tl-react-flow-server` packages the GWT JavaScript from `tl-react-flow-client` as a WAR overlay. The Jetty server serves GWT files from the server's web-fragment.war, NOT from the client's. **Always rebuild `com.top_logic.react.flow.server` after changing `com.top_logic.react.flow.client`**, otherwise the app serves stale JavaScript. Full rebuild command: `mvn install -pl com.top_logic.react.flow.common,com.top_logic.react.flow.client,com.top_logic.react.flow.server,com.top_logic.demo`.
- **Never call `javac` directly** — always build through Maven (`mvn compile` / `mvn install`), which handles the classpath, dependency resolution, and source encoding.
- **Do not use the `-am` (also-make) flag** when verifying your own changes. List every module you modified explicitly on `-pl` (comma-separated, in dependency order). `-am` drags in the whole upstream dependency closure, hides which modules you actually touched, and slows every iteration down.

### Other Useful Commands

```bash
# Check for dependency issues
mvn dependency:tree

# Check for plugin updates (from tl-parent-all)
mvn -N versions:display-plugin-updates

# Run SpotBugs static analysis
mvn clean verify spotbugs:spotbugs

# Check for security vulnerabilities
mvn dependency-check:check

# Generate JavaDoc
mvn javadoc:javadoc
```

## Architecture & Module Layout

TopLogic is a layered Maven reactor of 110+ modules. Name prefixes:

- **`com.top_logic.*`** — framework and feature modules
- **`tl-*`** — build tooling, parent POMs, infrastructure
- **`ext.*`** — repackaged external libraries (CKEditor, Font Awesome, BPMN.js, …)
- **`test.*`** — test-only modules

Most modules are library-JAR *fragments* composed into applications: fragments use parent `tl-parent-core`, runnable apps use `tl-parent-app`. Projects outside the engine can instead use the packagings `tl-app` / `tl-fragment` of `tl-maven-plugin` with the BOM `tl-bom` and the feature starters `tl-starter-*`, see [application-project.md](com.top_logic/src/main/java/META-INF/tl-docs/application-project.md).

**Dependency direction is strictly bottom-up and must stay acyclic:** `com.top_logic.basic` (utilities, no other TL deps) → `basic.db` → `dob` / `dsa` (data access) → `com.top_logic` (knowledge base, model, layout) → feature modules → application modules. In particular, `basic.*` must never depend on a higher layer.

To find the module that owns a class or feature, use the `tl-mcp` tools (`module_of`) or the "Repository Structure" section below.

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

### No Almost-Duplicate Implementations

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

### Coding Conventions

**Member Variable Naming:**
- All member variables (instance fields) must start with an underscore `_` prefix
- This convention makes using `this.` unnecessary and clearly distinguishes member variables from local variables and parameters

```java
public class MyClass {
    private final int _widthMm;
    private String _name;

    public MyClass(int widthMm, String name) {
        _widthMm = widthMm;  // No need for this.widthMm
        _name = name;         // No need for this.name
    }

    public int getWidth() {
        return _widthMm;      // Clearly a member variable
    }
}
```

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

UI is assembled declaratively in `*.layout.xml` files under `WEB-INF/layouts/`. See the `tl-layout` skill for the template-call pattern, channel binding, and the component catalog.

### React Controls (`com.top_logic.layout.react`)

React controls MUST import `React` from `'tl-react-bridge'`, NEVER from `'react'` directly — importing from `'react'` bundles a duplicate React copy, causing "useState is null" runtime errors. The JS/TS build runs via `frontend-maven-plugin` during `mvn compile`; do not run `npx vite build` directly. The bundles it writes to `src/main/webapp/script/` are build products ignored by git, so a fresh checkout or branch switch needs a `mvn compile` of the React modules (Eclipse runs the build through m2e) before an app serves current client code. For setting up a React control module (vite / tsconfig / shims / wiring), see [engine/new-react-module.md](com.top_logic.layout.view/src/main/java/META-INF/tl-docs/engine/new-react-module.md). For the `.view.xml` composition layer and the `TableViewControl` React table, see the [React view layer chapter](com.top_logic.layout.view/src/main/java/META-INF/tl-docs/view-layer/index.md) and its [tables article](com.top_logic.layout.view/src/main/java/META-INF/tl-docs/view-layer/tables.md). Containers are flush and content owns its breathing room: flowing content in a `<panel>` gets `with-inset="true"` on the panel (see the "Spacing model" section of [view-layer/basics.md](com.top_logic.layout.view/src/main/java/META-INF/tl-docs/view-layer/basics.md#spacing-model)). For extending a view of another module with a same-path overlay (descending into nested lists by `id`, `config:position`, `config:override`, `config:index`, anonymous elements), see [view-layer/overlays.md](com.top_logic.layout.view/src/main/java/META-INF/tl-docs/view-layer/overlays.md). For adding a `UIElement` (with a client component of its own), see [new-ui-element.md](com.top_logic.layout.view/src/main/java/META-INF/tl-docs/view-layer/new-ui-element.md). For the theme tokens the stylesheets consume — the two radius tiers, the elevation scale, and the audit test enforcing them — see [theme-tokens.md](com.top_logic.layout.view/src/main/java/META-INF/tl-docs/view-layer/theme-tokens.md). For rendering the React UI with a customer's own React component library (theme, root wrappers, adapters for parts via `replacePart` and for whole controls via `replace`, the `state.proto` state contract) — see [view-layer/customer-component-library.md](com.top_logic.layout.view/src/main/java/META-INF/tl-docs/view-layer/customer-component-library.md); for the parts (atoms) the controls draw themselves with — the part registry, the list of parts, adding a part — see [view-layer/parts.md](com.top_logic.layout.view/src/main/java/META-INF/tl-docs/view-layer/parts.md). For an application in a customer's Material UI theme (the theme module calling `installMui`, restyled, replaced and additional MUI-based components) — see [view-layer/mui-customer-theme.md](com.top_logic.layout.view/src/main/java/META-INF/tl-docs/view-layer/mui-customer-theme.md).

### Model Definitions

Application data types are defined in `*.model.xml` files under `WEB-INF/model/`. See the `tl-model` skill for types, attributes, references, derived attributes, and wrapper generation.

### UI Labels and I18N

- English `messages_en.properties` (in `src/main/java/META-INF/`) are **generated during `mvn install`** from config-property names and JavaDoc — **never edit them by hand**; the next build overwrites them.
- German `messages_de.properties` are **hand-maintained**: the build seeds new keys via DeepL but never overwrites existing entries, so correcting a translation directly is the normal workflow.
- **Never pass `-Dmaven.javadoc.skip=true` when adding or renaming `I18NConstants`** — the `TLDoclet` runs in the javadoc lifecycle, so skipping it leaves the `messages_*.properties` stale.
- To change a label, add a `@Label` annotation (tooltip = getter JavaDoc), run `mvn install`, and commit both the Java change and the regenerated `messages_*.properties`.

See [the i18n article](com.top_logic.basic/src/main/java/META-INF/tl-docs/i18n.md) for the full workflow and examples.

### Exception Handling

Throw `com.top_logic.util.error.TopLogicException` for user-visible errors that need an internationalized message; use a plain `RuntimeException` for internal programming errors users cannot act on. User-facing messages are `ResKey` constants declared in an `I18NConstants` class with an `@en` JavaDoc default, named `ERROR_<DESCRIPTION>__<PARAM1>_<PARAM2>` (`ResKey`, `ResKey1`, … chosen by parameter count).

See [the i18n article](com.top_logic.basic/src/main/java/META-INF/tl-docs/i18n.md) for the `I18NConstants` pattern and a full example.

### TL-Script Builtin Functions

Adding a builtin function (expression) to TL-Script is described in the in-app Developer Guide page `com.top_logic.model.search/src/main/webapp/doc/{en,de}/DeveloperGuide/TLScript/TLScriptExtensions/`. There are **two** mechanisms — pick the simplest one that fits.

**Mechanism 1 — `MethodBuilder` (full control).** Implement a `GenericMethod` plus a `MethodBuilder`, register it as `<method>` in `SearchBuilder` configuration, name the arguments with a constant `ArgumentDescriptor`, keep the expression factory `getId()` unique when one class serves several `<method>` registrations, and **always** ship a documentation page (`index.html` + `page.properties`) under `.../doc/{en,de}/DeveloperGuide/TLScript/...` — a `MethodBuilder`-style expression without a help page is incomplete. Use this when you need custom argument evaluation, a computed/derived result type, lazy or context-dependent evaluation, or anything a plain static method signature cannot express.

**Mechanism 2 — subclass `TLScriptFunctions` (the easy path for plain functions).** Extend `com.top_logic.model.search.expr.config.operations.TLScriptFunctions` and add `public static` methods — **every** public static method automatically becomes a TL-Script function. No `MethodBuilder`, no `<method>` registration, no `ArgumentDescriptor`: the single `TLScriptMethodResolver` (already wired as a `<method-resolver>` in `modelSearchConf.config.xml`) discovers all subclasses at startup via the `TypeIndex` (`getSpecializations(TLScriptFunctions.class, …)`). A subclass placed in any module that depends on `com.top_logic.model.search` is picked up automatically. Rules:

- **Function name** = prefix + capitalized method name, joined with **no separator**. The prefix defaults to the class's simple name; override it with `@ScriptPrefix("…")` on the class. Override the per-method suffix with `@Name(…)`. Example: `@ScriptPrefix("math")` + `random()` → `mathRandom()`. **Always give the class a `@ScriptPrefix`** — a prefix namespaces the functions (e.g. `math…`), keeps names globally unique, and makes them discoverable by prefix in the editor's autocompletion; relying on the raw class simple name as the implicit prefix is discouraged.
- **Parameters** map to script parameters positionally. Mark required ones with `@Mandatory`; give a primitive default via the matching annotation (`@StringDefault`, `@LongDefault`, …); for a type TL-Script cannot convert natively, annotate the parameter with `@ScriptConversion(<ValueConverter>)`.
- **Docs/UI**: the method JavaDoc becomes the description and `@Label` overrides the generated UI label (auto-generated like other config labels — no separate HTML help page is required). Add `@SideEffectFree` to declare a pure function.
- Names must be globally unique across all subclasses; a clash is reported as a config error at startup.
- Canonical example: `com.top_logic.model.search/.../operations/MathFunctions.java` (`@ScriptPrefix("math")`); further real examples in `com.top_logic.react.flow.server` / `com.top_logic.graphic.blocks.server` (`FlowFactory`).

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
- Many base test classes exist for common scenarios (see `Abstract*Test.java` patterns)
- Tests requiring a knowledge base extend `AbstractDBKnowledgeBaseTest`
- Tests are JUnit 4 based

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

### Version Management

- Central version is defined in `tl-bom` — read it from there when needed.
- Use `${tl.version}` property for internal dependencies
- External dependencies versioned via properties of `tl-bom` (e.g., `${jetty.version}`), the parent of `tl-parent-all`

### New Module Setup

When creating a new TopLogic module:
- Use `tl-parent-core-internal` as the parent POM.
- Register the module in `tl-parent-engine/pom.xml`.
- `web-fragment.xml` goes in `src/main/java/META-INF/`.
- Configuration files go in `src/main/webapp/WEB-INF/conf/`.
- A module that is not delivered (demo, test, build tool), or that no other module requires, is registered for the dependency report, see [the engine's dependency report](com.top_logic.basic/src/main/java/META-INF/tl-docs/engine/dependency-report.md).

### Third-Party Code and NPM Packages

Whoever copies third-party code into a module (class, script, font, style sheet, schema) lists it with version, origin and license in `src/main/java/META-INF/tl-libraries/<name>.cdx.json`; a module shipping NPM packages or GWT output runs the goal `npm-libraries` or `gwt-libraries` of `tl-maven-plugin`. See [the article on third-party libraries](com.top_logic.basic/src/main/java/META-INF/tl-docs/third-party-libraries.md), also for license corrections and the report on all libraries (SBOM).

### Resource File Normalization

`.properties` files under `WEB-INF/conf/resources/` must be normalized. See the `tl-model` skill ("Normalizing resource files") for the command and the mandatory `-N` flag.


### Theme / CSS Reloading

To reload CSS changes at runtime: Use sidebar menu "Entwickleroptionen" (Developer Options) "Theme neu laden" (Reload Theme), then **reload the page** in the browser. The theme reload alone doesn't update the browser.

### View Configuration Reloading

Changes to `.view.xml` files take effect after a logout/login — no application restart is needed. Views are loaded per session, not cached globally at startup.


### Layout Normalization

XML layout files must be normalized using:

```bash
mvn exec:java@normalize-layouts
```

This runs `com.top_logic.basic.xml.XMLPrettyPrinter` on layout directories.

### Migration Tools

For upgrading an application from TL 7.11 to 8.0, see [the upgrade runbook](com.top_logic/src/main/java/META-INF/tl-docs/upgrade-7.11-to-8.0.md).

For layout migrations after API changes:

```bash
# Example: Migrate confirm messages (Ticket #28336)
mvn exec:java@migrate-ticket28336
```

## Repository Structure

- **./** - Root aggregator POM
- **tl-parent-engine/** - Aggregates all runtime modules
- **com.top_logic/** - Core engine (tl-core artifact)
- **com.top_logic.basic/** - Foundation utilities
- **com.top_logic.element/** - Element management
- **com.top_logic.demo/** - Legacy demo application (`tl-demo`) with the classic
  layout UI only. It does not depend on `com.top_logic.layout.react` /
  `com.top_logic.layout.view` and has no React view layer (removed in #29409), so
  neither the React UI nor services of those modules are available in it. Depends
  directly on the legacy `graphic.blocks.*` diagram stack, so it also serves those
  modules' webapp resources (e.g. `/style/tl-flow-core.css`).
- **com.top_logic.demo.react/** - React-only demo application (`tl-demo-react`),
  built purely on the `com.top_logic.layout.view` `.view.xml` layer and served at
  `/view/`. This is the successor test bed for React UI features (see its
  `TRIAGE.md`). It does **not** depend on the legacy `graphic.blocks.*` modules;
  the React flow diagram is provided by the copied, self-contained
  `com.top_logic.react.flow.*` modules. Verify React UI features in this app;
  `tl-demo` has no React UI.
- **tl-ai-\*/, tl-chat/, tl-chat-classic/** - The AI modules: `tl-ai-tool-api` (tool
  contracts), `tl-ai-core` (agent loop, LLM providers, tools, MCP client, delegation,
  TL-Script bindings, the section *AI* of the React administration and the `aiActivity...` /
  `aiToolAccess...` functions computing its reports), `tl-ai-classic` (the same administration in the
  classic UI: agent editor, agent activity monitor, agent security view with the matrix editor of the
  tool access policy), `tl-ai-mcp-server`, `tl-ai-a2a`, `tl-chat` (React chat UI),
  `tl-chat-classic` (the chat in a classic LayoutServlet tab), `tl-ai-views` (agents
  editing `.view.xml` views), `tl-ai-vector-index`, `tl-ai-index` / `tl-ai-index-onnx`
  (hybrid search), `tl-ai-eval` (model eval harness) and the demo application
  `tl-ai-demo`. All of them live in packages below `com.top_logic.ai` (`tl-ai-classic` in
  `com.top_logic.ai.classic`); their tests sit in the package of the tested class and run
  through the standard `TestAll`.
  The developer articles of the chapter `ai` (in `tl-ai-core`) describe them.
- **test-migrate-apps/** - Test applications for migration scenarios
- **bos-settings/** - Build settings and configuration
- **tl-doc/** - Documentation and JavaDoc output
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

Available tools include:
- `get_ticket` - Get complete ticket details
- `search_tickets` - Search for tickets using Trac query syntax
- `get_ticket_changelog` - Get ticket change history
- `create_ticket` / `update_ticket` - Create or update tickets
- `get_ticket_actions` / `close_ticket` - Inspect the workflow steps of a ticket, or walk it to `closed`
- `get_milestones` / `get_milestone` / `create_milestone` / `update_milestone` - Milestones

**Tickets for tl-engine always get the component `tl`.** Do not derive the component from the affected module (there is no component such as `tl-graphic-blocks`), even if an existing ticket carries a different value.

**`update_ticket` silently ignores top-level fields (status, owner, description, …) — nest them under `attributes`.** `{"ticket_id": N, "status": "accepted"}` returns "Updated ticket #N" but changes nothing (the Modified timestamp stays untouched, and a later push is rejected by the ticket-status hook). Use `{"ticket_id": N, "attributes": {"status": "accepted", "owner": "…"}}` and verify with `get_ticket`; a landed change is echoed in the answer (e.g. `description='...'`).

**Releases are not cut from this repository's tooling.** Building a release is the Jenkins job; the Trac bookkeeping around it (closing the release tickets, the milestone, the `relatedmilestones` marking, the migration keywords) is the `tl-release` command and the `tl-release` skill, both provided by the `tl-dev` plugin.

**Migration / upgrade instructions go into the ticket DESCRIPTION, not a comment.** The release changelog is generated from ticket descriptions only — comments, PR bodies, and commit messages do not reach it. Append a `== Migration ==` section to the existing description via `update_ticket` (with the full description text) and flag the ticket with the `RequiresMigration` keyword — that is the keyword the release milestones query, so a section without it never reaches the changelog.

The migration guide of a release (also of the nightly preview versions) is assembled from these sections without further editing, so each section has to be complete and follow this format:

- **English**, also in a German ticket: the section is copied unchanged into an English document.
- One `=== <what changes> ===` heading per step, named after what an application uses (tag, class, property); no text before the first step. Append `(optional)` to the title if an application keeps working without the step.
- A step is self-contained: who is affected, what to do, old and new form. No reference to other sections of the ticket, whose summary does not appear in the guide either.
- Each step ends with `'''Detect:'''`, which tells how to find out whether it applies: preferably a `grep` for the old form, run in the root of the application project, otherwise the compile error or log message. Test the command on a state before the change.

```
== Migration ==
=== `OldAction` is replaced by `NewAction` ===
Affects views using `<old-action>`. Use `<new-action>` instead; its properties are the same.

'''Detect:'''
{{{
grep -rn '<old-action' --include=*.view.xml .
}}}
```

Check the section with `tl-release migration-check <ticket>` (see the `tl-migration-guide` skill of the `tl-dev` plugin) before requesting the review of a PR.

**Important**: Trac uses WikiFormatting syntax (not Markdown) for ticket descriptions and comments. Key syntax:
- Headings: `= Title =`, `== Subtitle ==`
- Bold: `'''text'''`
- Code blocks: `{{{` ... `}}}` with optional syntax highlighting `{{{#!java`

See `mcp-servers/README.md` for setup instructions.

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

## msgbuf Library

The project uses the [msgbuf](https://github.com/msgbuf/msgbuf) library for type-safe protocol message generation from `.proto` files. For the `JsonWriter` writer-type pitfall and the generator-plugin invocation, see [the msgbuf article](com.top_logic.basic/src/main/java/META-INF/tl-docs/engine/msgbuf.md).


## Additional Resources

- **Main Repository**: https://github.com/top-logic/tl-engine
- **Developer Guide**: https://dev.top-logic.com/tl/content/docs/DeveloperGuide/
- **Tutorial**: https://dev.top-logic.com/tl/content/docs/Tutorial/
- **Discord Server**: https://discord.gg/XsNq9JXTe9
- **Organization**: Business Operation Systems GmbH (https://top-logic.com)
