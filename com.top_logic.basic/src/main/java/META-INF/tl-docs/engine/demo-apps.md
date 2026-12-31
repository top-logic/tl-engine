---
description: Read before starting or testing in a demo application - URLs and login of tl-demo (classic UI), tl-demo-react (/view/) and tl-ai-demo (React and classic UI), the mui profile, running a scripted test (*.script.xml) with test.TestAll and TestAll.target, what to do when it fails with 'No alias available or value empty', and notes for scripted tests of the classic UI.
order: 50
---

# Demo apps — URLs and login

Three demo applications exist (see the "Repository Structure" section of the root `CLAUDE.md`). Each is served below its artifact ID as context path, e.g. `/tl-demo/`:

- **`tl-demo`** (`com.top_logic.demo`) — the classic layout UI only (Strukturen / Tabellen / … tabs, classic tree / table / grid components), at **`/tl-demo/servlet/LayoutServlet`**. It does not depend on `tl-layout-react` / `tl-layout-view`, so it has no React UI and none of the services of these modules.
- **`tl-demo-react`** (`com.top_logic.demo.react`) — the React-only demo, served at `/view/`. This is the successor test bed for React UI features.
  Built with the Maven profile `mui` (`mvn install -pl com.top_logic.layout.react.mui,com.top_logic.demo.react.mui,com.top_logic.demo.react -P mui`, started with the same profile, e.g. `MAVEN_ARGS=-Pmui`), it renders all replaceable components with Material UI: the profile adds `com.top_logic.demo.react.mui`, which installs the Material UI module `com.top_logic.layout.react.mui` with the theme of the demo (see the article `view-layer/customer-component-library` of `tl-layout-view`).
- **`tl-ai-demo`** (`tl-ai-demo`) — the demo application of the AI modules (see the chapter `ai` of `tl-ai-core`). It has both UIs: it starts and logs in on its React UI at `/view/` (the `ApplicationPages` configuration in `tl-ai-demo.conf.config.xml`); the classic UI, with the chat tab of `tl-chat-classic`, stays reachable at `/servlet/LayoutServlet`. Problems reported to Albert are filed in the application itself, on the page *Issues* (`/view/issues`); the variables `tl_feedback_*` select a real issue tracker.

Each needs its own `root` / `root1234` login. `tl-demo-react` requires it before anything is shown: it configures `login-view="demo-login-page.view.xml"` in its `ViewConfig`, so an anonymous session sees the login page whatever URL it asks for, and the requested URL is the one it lands on after the login.

## Running a scripted test

A scripted test is a recorded sequence of UI actions in a file `Test<Something>.script.xml` below `src/test/java` of an application module. The `TestAll` of the module runs it without a browser; `TestAll.target` names the file relative to the module:

```bash
mvn -B test -DskipTests=false -pl com.top_logic.demo -Dtest=test.TestAll \
  -DTestAll.target=src/test/java/test/com/top_logic/demo/scripted/TestAttributeCreation.script.xml
```

The target may also be a directory, to run all its tests; `-DTestAll.recursive=true` includes the sub-directories. In Eclipse, select the file or directory and start the launch configuration `<App> - Test selection` (e.g. `Demo - Test selection` from `com.top_logic.demo/bin/launch`).

- **Keep the complete output.** The test starts the whole application and stops it again, which is logged at length. The failure and the messages the script itself logs stand before the log of the shutdown, so the last lines of the output do not show them. Write the output to a file and search there.
- **The test writes files** (database, temporary files) in the module directory and needs write access there; it fails in a read-only or sandboxed environment.
- **`No alias available or value empty: ...`** means that the script refers to an alias that has no value on this machine, e.g. the address of an external system. Search the alias in the configuration of the application (`src/main/webapp/WEB-INF/conf/`): its value names the environment variable to set (`value="${env:tl_test_testopenapi_url}"`). For an alias without such a mapping, see [configuration variables](doc:configuration-variables).

## Scripted-test notes (classic UI)

- `LabeledButtonActionOp` with only `component-name` + `label` (no `<business-object>`) clicks a component command button such as `invalidate`; adding a `<business-object>` restricts it to table-data buttons.
- Fresh test DBs are empty — create data first (e.g. `script:/demo/create-A.xml`); do not assume `NodeA` / `NodeB` / `NodeC` exist.
- A command chosen from the context menu of a table row (also in a grid or tree table) or of a tree node is recorded as a `CommandExecutionOp` naming the table or tree, the row or node, and the label of the entry (`PopupCommandNaming$Name` with an `ElementContextMenuNaming$ContextMenuName` as `popup`; example: `TestTreeTableSubtreeSelection.script.xml` of `tl-demo`). Replaying opens the menu as the user of the script: an entry that is hidden or disabled for this user fails. The entry is found by its label, so the script depends on the language it was recorded in. With several selected rows, the command works on the selection existing at replay. In a tree table, expand the parents of the row first: a row below a collapsed node is not part of the table.
- The confirmation of a command chosen from a context menu is neither recorded nor asked on replay: do not add a step pressing "Ok" / "Ja" for it.
