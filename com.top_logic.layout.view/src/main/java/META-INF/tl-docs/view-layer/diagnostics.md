---
description: Read when inspecting a running React view-layer UI or writing UI diagnostics and assertions (UI inspector), when working with the script recorder side-window, or with the View Designer - <open-designer> on the application's view files (available in development and test mode only, the rule <development-only/>), <open-view-designer attribute> editing a view stored in a model attribute (tl.view:ViewDefinition), DesignSession / DesignSource (FileDesignSource, AttributeDesignSource) and saving with <save-design>.
order: 90
---

# UI inspector, diagnostics and assertions

## UI inspector, diagnostics and assertions

The UI inspector is a side-window that shows the control behind an element of the application window as the *headless projection* sees it — the same view of the display the agent API observes and a recorded assertion is verified against. It is opened by a command running the generic action `<open-window>` configured with its view, gated by `<inspect-enabled/>`:

```xml
<generic-command
  image="css:bi bi-search"
  placement="TOOLBAR"
>
  <label><en>Inspect</en></label>
  <executability><inspect-enabled/></executability>
  <open-window
    height="640"
    singleton-key="ui-inspector"
    view="ui-inspector.view.xml"
    width="720"
  >
    <title><en>UI inspector</en></title>
  </open-window>
</generic-command>
```

`InspectEnabled` (`com.top_logic.layout.view.command`) asks `GuiInspectorUtil.isGuiInspectorEnabled()`, so the command appears under exactly the configuration that enables the inspection of the classic UI: `DebuggingConfig.inspectEnabled`, wired in `top-logic.config.xml` to the `%tl_enable_debug%` alias (the `tl_enable_debug` environment variable, `false` unless `enable-debug.xml` is in effect), or an enabled scripting recorder. That is a deployment switch, not a permission — whoever works on a system that has it on sees the tooling regardless of their roles. The app bar of `com.top_logic.demo.react` carries it beside the script recorder (`script-recorder.view.xml`, the side-window that starts and stops a recording, lists its steps live and replays them one by one).

The script recorder, in contrast, is gated by a permission: its entry in `dev-menu.view.xml` carries `<authenticated-only/>` and `<root-only-in-production/>`. `RootOnlyInProduction` (`com.top_logic.layout.view.login`) lets every user record outside production mode - a scripted test often has to be recorded with a non-administrator account - and only administrators in a production install. It asks `DeveloperTools.isDeveloperCommandAllowed()`, as the rule of the same name of the classic UI does (`com.top_logic.tool.execution.RootOnlyInProduction`), so both UIs open the recorder under the same conditions.

The View Designer is not available in a production install at all, for administrators neither: it changes the definition of the application, which belongs to its development. `<open-designer>` brings the rule `<development-only/>` (`DevelopmentOnly`, `com.top_logic.layout.view.command`) as the rule it brings of its own (`ViewCommand#getIntrinsicRule()`), so the command is hidden in production wherever it is placed, and its execution refuses to open the designer there. `<development-only/>` is a rule for any command: it lets the command execute in development and test mode - a scripted test can exercise it - and hides it in production mode, asking `IDEOnly.isAllowed()`, the rule of the IDE commands of the classic UI. The mode is the one of the `OperationModeService` (`tl_operation_mode`, production when unset).

**Picking and navigating.** *Pick element* starts a pick on the window that opened the side-window (`ElementPicker`, `PickKind.CONTROL`): the user's next click in the application window reports the control that was hit, the inspector comes back to the front, and its `node` channel holds an `InspectedNode` — the window, the control's semantic address (`/appShell/panel/table[Demo]`) and the projection taken at it. *Parent* inspects the enclosing element (the address without its last segment), *Refresh* takes the same address anew, which is what shows a state that changed meanwhile: the projection is a snapshot, not a live binding.

**What the state table shows.** The header names the address and the control's role, name and React module; the table below lists the projected state flattened to one row per leaf value, addressed by the dotted path an assertion names it by (`diagnostics.hiddenByAccess.count`). It is the projection, not the React props: the keys a control declares as presentation-only are omitted, and a nested object contributes its leaves rather than one opaque row. The second table lists the actions the control offers — the commands a script may dispatch at that address, with their argument schema.

**Diagnostics never reach the browser.** `ReactControl.putDiagnostic(key, value)` records an observation *about* a control — how the displayed state came about, where the display itself cannot say so. Such observations appear in the projection under the `diagnostics` key (hence in the inspector, and capturable by an assertion) and never in the state sent to the client, because they are information for whoever inspects the UI, not for whoever uses it. The value is plain data (string, number, boolean, list or map of those), so it serializes as JSON like any projected state.

**`hiddenByAccess`.** A `<table>` records what the current user's read rights removed from its rows: `{count, byType}` under `diagnostics.hiddenByAccess`, absent when nothing was removed. The rows expression runs through a `QueryExecutor`, whose *result* is filtered for read rights — `TableElement` attaches a `SecurityFilterReport` to the `EvalContext` (`EvalContext.setSecurityReport`), which makes the filter record what it drops instead of dropping it silently. The filter sits on the value leaving the execution, not on every value an expression touches: a `get()` inside the expression yields what it yields, and only the result is filtered. A table showing fewer rows than its query found is therefore explained in the inspector, while the user sees only the rows.

**Recording an assertion.** The state table is multi-select, and the selected paths reach the view's `selection` channel (one path as that path, several as the set of them, none as `null`). *Record assertion* (`RecordAssertionAction`) turns them into a step of the recording running on the inspected window: it takes the part of the projected state those paths address (`InspectedNode.stateSubset`, which keeps the shape of the state, so paths sharing a prefix contribute to one nested object and a path the state no longer has is skipped) and appends an `AssertCommand` through `ScriptRecorder.recordAssertion` — the one place an assertion step is built, shared with the agent endpoint's `record/assert`. The step appears in the recorder side-window as `Check state of '<address>'`, between the interaction steps it belongs between. Without a running recording nothing is recorded and the inspector says to start the recorder first: an assertion is a step of a script.

On replay — the recorder's *Step* button (`ReactWindowReplay.verify`) or the agent's replay endpoint — such a step is verified rather than dispatched. `AssertCommand.mismatchingKeys(expected, actual)` compares the recorded entries against the node's live state as a *subset*: state the assertion does not name is ignored, values are compared by canonical JSON, and where both sides hold a map the expected map is compared entry by entry, so an assertion on `diagnostics.hiddenByAccess.count` still holds when a sibling entry of that group changes. The paths it reports are the ones the inspector showed, so a failure names the row the user selected.

## The script recorder side-window

`script-recorder.view.xml` is the side-window the *Record* entry of the development menu opens (the action `<open-window singleton-key="script-recorder">`). It drives the `ScriptRecorder` of the window that opened it, not its own: `RecorderAccess` reaches the opener's `SSEUpdateQueue` through `ReactContext.getOpenerWindowName()`, so the side-window's own clicks are never part of the script. How steps are captured, made replay-stable and verified is described with the [headless interface](doc:view-layer/headless-interface).

- *Start* / *Stop* (`RecorderAction`, `mode="START"` / `"STOP"`) start a fresh recording, discarding the previous steps, and end it. The boolean `recording` channel and `<visible-if>` show one of the two at a time.
- `RecordedStepsTable` lists the steps - number, description, address, command, arguments - and listens to the opener's recorder, so a step appears while the user works in the main window, without a refresh. The description is rendered from the recorded item in the locale of the request.
- *Step* (`StepReplayAction`) replays the selected step on the opener window (`ReactWindowReplay.act`) - an assertion step is verified - and moves the selection to the next step. A step that fails is reported with error severity in the side-window's snackbar, and the selection stays on it, so the step debugger stops where the script does.
- The assertions of the UI inspector (above) are appended to the recording running on the inspected window.

A recording lives in the opener window's memory; it ends with that window.

## The View Designer side-window

`designer.view.xml` is the side-window that edits views as a tree of their configuration: the *Designer* entry of the development menu opens it with `<open-designer>` (`OpenDesignerCommand`) on the application's root view. The window holds a `DesignSession` in its channel `designSession`: the views opened in it, each with its tree, and the trail of views from the one it was opened on to the one shown, in the channel `designPath` that the breadcrumb displays. A `<view-ref>` in the tree is a link: selecting it opens the referenced file and appends it to the trail. *Apply* (`<save-design>`) stores every modified view of the session, the ones not shown included, after checking that each of them can be loaded again; *Revert* (`<revert-design>`) discards all unsaved edits; *Select view* opens the file of a view picked in the application window.

What a view is stored in is a `DesignSource`: a `.view.xml` file (`FileDesignSource`, written to the IDE workspace, shown anew in the application window right away) or an attribute of a model object holding a view configuration (`AttributeDesignSource`, e.g. of the datatype `tl.view:ViewDefinition` that `<dynamic-view>` shows, see [a view stored on a model object](doc:view-layer/channels#a-view-stored-on-a-model-object-dynamic-view)). The action `<open-view-designer attribute="…"/>` (`OpenViewDesignerAction`) opens the designer on the view stored in that attribute of the object it processes - the default argument of the chain, or the argument its `value` names (see [commands](doc:view-layer/commands#actions-processing-one-value-value)):

```xml
<button>
	<action class="com.top_logic.layout.view.command.GenericViewCommand"
		inputs="task"
	>
		<open-view-designer attribute="my.app:Task#view"/>
	</action>
</button>
```

An object without a stored view starts with an empty `<view>`, to which the content is added in the tree. The tree edits a copy of the stored configuration; *Apply* stores a configuration of its own in the attribute, in a transaction of its own, and the `<dynamic-view>` displaying the attribute follows the change of the object. Writing the attribute needs the right to write it on the object, checked like a write of TL-Script (`Update.checkWritePermission`); opening the designer is decided by the executability of the command alone. A view-ref of a stored view names a file, so the session of a stored view continues with view files, and *Apply* saves the stored view and the modified files together. A designer window already open on the same view is brought to the front.
