# Legacy `tl-demo` triage for the React-only demo

This application (`tl-demo-react`) is a React-only demo built on the
`com.top_logic.layout.view` declarative `.view.xml` layer. It is the successor
test bed for UI-facing TopLogic features and a kitchen sink of React UI
elements. The legacy `com.top_logic.demo` (`tl-demo`) is left untouched and
serves as a reference.

This file triages legacy `tl-demo` view/model areas into **Migrate** (rebuild
here, clean), **Drop** (legacy-only or superseded), or **Defer** (valuable, but
later phase / needs an additional module). Only "Migrate now" rows are
implemented in the current deliverable.

## Implemented now

| Area | Verdict | Notes |
|------|---------|-------|
| `DemoTypes` attribute kinds | **Migrate now** | Folded into one flat, non-polymorphic, non-structured `demo.react:Demo` class. Shown in two presentation forms (wide table + detail dialog; selector table + form) under the **Attributes** entry, with real persistent CRUD. |
| Account / group / role administration | **Migrate now** | Reuses the shipped `admin/admin.view.xml` from `com.top_logic.layout.view`, gated by the `administration` security scope. |
| React login / logout | **Migrate now** | Reuses the shipped `login-page.view.xml` + `tl.login:Credentials`: the app configures it as the `login-view` of its `ViewConfig`, so a visitor sees the login page in place of the application and reaches the URL they asked for once logged in. |
| WYSIWYG HTML attribute (`tl.model.wysiwyg:Html`) | **Migrate now** | `html` attribute on `Demo`, edited by the React WYSIWYG control. Depends on `tl-model-wysiwyg` (the type) + `tl-layout-react-wysiwyg` (the control, which registers a `FieldControlService` provider for the type). |
| Charts | **Migrated** | `demo/chart-demo.view.xml` (bar/doughnut/line/combined, click-to-drill dialog). Depends on `tl-layout-react-chartjs`; `demo.charts` model + seed data. |
| Flow diagram + Gantt | **Migrated** | `demo/flow-diagram-demo.view.xml` (build-plan tree) and `demo/gantt-demo.view.xml` (axis LOD, spans/edges/decorations). Depend on `tl-react-flow-server`; flow uses the `test.flowchart` model + seed data. |
| PDF viewer | **Migrated** | `demo/pdf-demo.view.xml` — document list beside a preview pane with one panel per kind of document - a picture in the `<image>` element, a PDF in the `<pdf>` viewer, an HTML file as `<html display="document">` - chosen by a `<switch>` on the content type that stands directly in the split pane; documents are uploaded and deleted in the toolbar of the list. |
| Config editor | **Migrated** | `demo/config-editor-demo.view.xml` + `DemoConfigEditorElement`, over a self-contained `DemoEditorConfig` (not the legacy `TypeDemos`). Depends on `tl-layout-configedit`. |
| TL-Script editor | **Migrated** | `demo/tlscript-editor-demo.view.xml` via the `<tlscript-editor>` element (`tl-model-search-react`). |
| Constraint test + composition table | **Migrated** | `demo/constraint-test.view.xml` (+ create / edit-item dialogs) over the `test.constraints` model, exercising mandatory/size/range/warning/expression constraints and an in-form `<attribute-table>`; the dialog of an item edits it on top of the form, and its computed total follows the numbers while they are typed (`debounce` of a `<field>`). |
| Table editing the parts of an object | **Migrated** | `demo/parts-table-demo.view.xml` (+ create dialog) over the `demo.racks` model: the devices of a rack in a `<table row-edit>` that creates its rows in the rack (`create-container`, `create-reference`) and presets their position (`<on-create>`), with a unique name, and a read-only display of the selected device below the table; the create dialog edits the devices of a rack that is not stored yet. |
| Fields depending on an overridden attribute | **Migrated** | `demo/document-templates-demo.view.xml` (+ create dialogs) over the `demo.templates` model: the create dialog edits a transient `DocumentDraft`, which overrides the reference `kind` of the class `DocumentBase`. The offered templates, the visibility of the approver, the derived heading and the constraint of the validity read `DocumentBase#kind` and follow the overriding field. |
| Several objects in a form | **Migrated** | `demo/courses-demo.view.xml` (+ create dialog) over the `demo.courses` model + seed data: the form of a course edits, saves and locks the booking rules of all courses with it, an object it computes (`<object-fields object>`), and the trainer the course refers to (`<object-fields attribute>`), whose fields follow a change of the reference in the form. |
| Tiles + multi-tab tiles | **Migrated** | `demo/tiles-demo.view.xml` and `demo/tiles-multi-demo.view.xml` (drill-down tile stacks with app-bar breadcrumb). |
| Responsive master-detail | **Migrated** | `demo/responsive-md-demo.view.xml` (`<adaptive-detail>`, cascading scopes → milestones) over the `tl.demo.projectManagement` model + seed data (+ create dialogs). |
| Detail drawer | **Migrated** | `demo/detail-drawer-demo.view.xml` (`<adaptive-detail detail-display="drawer">`, a full-width ticket table whose detail overlays it from the right edge) over the `tl.demo.projectManagement` model + seed data. |
| Error handling | **Migrated** | `demo/error-handling-demo.view.xml` — `TopLogicException` and wrapped KB errors. |
| Repeater (`<object-list>`) | **Migrated** | `demo/repeater-demo.view.xml` — a grid of cards computed from a search field (capped at three columns, each card a view of its own with a lazily loaded thumbnail) and an input-less list, over the `test.flowchart` model + seed data. The staggered entrance of the cards is application CSS over the item wrapper's `--item-index` (`style/tl-demo-react.css`). |
| Pictures (`<image>`, `<overlay>`, `<avatar>`) | **Migrated** | `demo/image-demo.view.xml` — a picture from a channel with a placeholder resource, badge and caption layers stacked over it, an avatar cropping the same picture, a static resource of the web application, and a picture loaded from an address typed into a field. The badge and the caption are application CSS over the layer classes (`style/tl-demo-react.css`). |
| Long-running jobs | **Migrated** | `demo/long-job-demo.view.xml` — `<start-job>` (three declared phases, determinate and indeterminate progress, message, cancel) with `<job-status>` following it on a channel, the result written to a second channel and shown by `<text>`, a close button on the display of an ended job, a failing job, a job whose step "Save" is its point of no return (`jobUncancelable`), a job catching the cancel whose `<on-cancel>` reports its partial result, a job in a dialog that closes the dialog from its `<with-result>`, and a standalone indeterminate `<progress>`. A chunked import over the ticket model adds the transactional frame: `<body class="…ChunkedScriptJobBody" chunk-size="50">` creates 500 tickets in a first pass, closes every second of them in a second pass, skips the items that refuse to be created, and a second button removes them again. |
| Wizard (`<wizard>`) | **Migrated** | `demo/wizard-demo.view.xml` — an onboarding flow mixing written-out `<step>`s with `<dynamic-steps>` over a growing list channel, the step in the URL, and the Back/Next footer composed from the scope commands into a `<slot name="wizard-actions"/>`. |
| Page form (`<form>` in the fill contract) | **Migrated** | `demo/form-fill-demo.view.xml` — a selector table beside a page-spanning `<form>` around a nested `<split-panel>`: the form follows the fill contract, so the inner panes are sized by the frame, each area (a `<panel>` per pane) lays its fields out in a `<fields>` grid that follows the form's edit mode, and one Edit/Save/Cancel set in the panel toolbar edits the whole right side. |
| Styling options | **Migrated** | `demo/styling-demo.view.xml` — the text variants and tones, the pill appearance (from the tone and from the colour a classifier carries in the model), a hero band and a glass card reached through their `css-class` from `style/tl-demo-react.css`, the arrangement options of `<stack>` and `<grid>` (wrapping, justification, bounded width), the panel as a card (`<title-content>`, `<header-content>` and toolbar in its head, `elevated-card`, `inset-size="compact"`), a search `<value-input>` with icon, clear button and debounce, and number and duration inputs whose debounce lets the rest of a distributed amount follow the typing. The "Glass" theme of this application turns on the `surface-blur` and `shadow-glow` tokens the shipped themes leave without effect. |
| Tree (`<tree>`) | **Migrated** | `demo/tree-demo.view.xml` - a tree over the `tl.demo.projectManagement` model (scopes, milestones, tickets) exercising selection vs. activation, multi-selection gestures, and following the model: `observed-types` plus a `parents` expression let the toolbar's create (dialog and dialog-less), detach and delete commands change the tree in place - the new object is revealed and selected, a removed one loses its node, and the opened subtrees stay open. |
| Table Excel export + file download | **Migrated** | **Attributes** → *Table*: `<export>` on the table (with `export="false"` on the contact columns and an `<export-renderer>` on the amount) offers "Export to Excel" in the panel's *Export* menu, followed by "Priority summary (Excel)", a separate report built by a TL-Script `excelFile(...)` and handed to the browser by `<download/>`. **Attributes** → *Editable table*: the same `<export>` on a `row-edit` table, exporting the edited values. |
| Dropping files (`<file-drop>`, `<upload-command drop="true">`) | **Migrated** | `demo/file-drop-demo.view.xml` over the `demo.files` model + seed data (`Z19-file-drop-demo.objects.xml`) - *Folders*: a tree of folders taking files on its nodes (a locked folder and an empty file are refused with a reason) beside the documents of the selected folder in a panel whose upload command takes dropped files, an upload entry in the menus of a folder and a document; *Board*: a data grid creating a document in the folder and the status of the cell; *Pinboard*: a list and a flow diagram taking pictures only, the diagram at the point of the drop. |
| Order of several values | **Migrated** | **Attributes**: *Phases* (classifiers, in the order of the enumeration), *Prerequisites* and *Checks* (an unordered reference and composition, by name), *Work sequence* (an ordered reference, as arranged by the user) and the computed *Open checks* - in the forms, the table columns and the Excel export. Seed data: `Z15-value-order-demo.objects.xml`. |
| Database columns from the model | **Added** | `demo/database-columns-demo.view.xml` (**Demos** → *Database columns*) over the `demo.library` model + seed data: books and their chapters in tables of their own, whose columns and index follow from `<with-db-columns/>` and `<with-db-index/>` in the model, without a `*Meta.xml` declaration. |
| Green-field table filtering | **Migrated** | Per-column `RegexpOptionsFilter` (facets) and model/script-defined `ScriptedFilter` (over `demo.filter:LongRange`) folded into the **Attributes** table. |

## Folded out (deliberately not reproduced as standalone demos)

| Area | Verdict | Notes |
|------|---------|-------|
| `DemoTypes` tree / structure (composite refs, `CyclicDemoTreeBuilder`) | **Drop here** | Structure is a separate concern from attribute kinds. A dedicated structure/tree demo belongs to a later phase, not on the attribute-kind type. |
| `DemoTypes` polymorphism (A/B/C/L/X inheritance, security P/PP/PX) | **Drop here** | Inheritance is a separate concern; not mixed into the flat `Demo` type. |
| Isolated common-UI-element demos (split-panel, tabs, channels, dialog, context-menu, open-window, dashboard + layout, scroll repro, commands display, command-security/theme settings) | **Drop** | These compositions appear naturally inside the real feature views; standalone pages add no value. |
| Standalone input-controls and green-field table demos | **Drop** | Redundant with the **Attributes** demo (field controls + green-field table); the table's distinct filtering capability was folded into Attributes instead. |
| Static graph layout and live module graph diagrams | **Drop** | The module graph was only the model-editor seed; the static graph layout is a subset of it. Flow + Gantt already cover the `tl-react-flow` capability. |

## Deferred (later phases — value + the dependency they need)

| Area | Verdict | Needs |
|------|---------|-------|
| Grant editor per type (operations of the `<security-config>`) | **Defer** | An editor for the grants of the `SecurityConfigurationService`, see #29856. |
| BPE (business process) | **Defer** | `tl-bpe-app`. |
| Reporting / office (Word/PowerPoint export, report templates) | **Defer** | `tl-reporting`, `tl-reporting-office`. The Excel export of tables is migrated (see above). |
| Search | **Defer** | `tl-search-*`. |
| Mail folders | **Defer** | `tl-mail`. |
| Import / export (CSV / Excel importers) | **Defer** | `tl-importer`. |
