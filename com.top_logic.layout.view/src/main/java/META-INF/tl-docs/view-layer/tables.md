---
description: Read before configuring a <table> (TableViewControl) or a <tree> (ReactTreeControl) in a .view.xml - column declarations (the columns offered in the column selection, the type of the row as a column: tType; cells staying empty because the script computes a value that does not fit the type, reported in the log; sortable, comparator, aggregate, tooltip, hide-when-compact leaving a column out on a phone), row and node selection, rows excluded from the selection by a condition (<selectable> on a <table>, <tree-table> or <tree>: no checkbox, no activation, taken off the selection channel), the levels of a tree open when it is displayed (initial-expansion-depth), a search above a <tree> showing its hits (filter), activation, grouping, color roles tinting rows and cells by their data (row-role on <table>, <tree-table> and <attribute-table>, cell-role on a column, header-role on a column heading, role on a display; a classifier with a <color role> annotation as a role; the role names error / warning / success / info / neutral / brand / category-1..8, ValueColor) and the CSS classes beside them as the application's own styling hook (row-class, cell-class, header-class; the <css-class> annotation of a model attribute - static and computed, TLCssClass, CssClassProvider - on the cells of its column, its override flag versus align, the side a column puts its content on, in <dynamic-columns> decided per column; the classes and roles of the cells of a row following the values while the row is edited), the kinds of filter a column offers by the type of its values (values, text, range; ColumnFilterState, inverting, the entry No value, max-value-options and the search of a long list of values, OptionsColumnFilter.occurring), the filter bar and its presets (with a row count and a CSS class of their own: count, css-class), the rows a table displays in display order (displayed-rows, the selection in display order), the label of the group of rows without a value (empty-group-label), the Excel export (<export> of a <table> or a <tree-table>, groups and tree levels as an outline, canExpandAll="false" exporting only the displayed rows, header, cell and row roles as cell fills), pinned columns, the table of an attribute (<attribute-table>, AttributeTableElement: a composition creating and deleting its parts, an ordinary reference choosing its rows with Add and unlinking them with Remove, field and table of one attribute editing one value, the title bar and the height of its rows, the columns from <main-properties>, the start order by <sort-columns>, reordering the rows of an ordered reference by drag or Alt + Up / Down, "Remove sorting by this column", the other attributes of the row type offered in the column selection and switched off with offer-columns="false" (OfferColumnsConfig) or per column with visible / readonly / exists-if, a table only displaying its rows while the form is edited with readonly="true", the column arrangement of the user kept under the attribute's key, copying a row with Copy and its icon (RowSetEditSession#copyRow, also in a row-editing <table> with a create-type, RowCreation#copyRow), creating the rows of a <table> in an object (create-container, create-reference, RowSetBinding#getRowPlace), filling a new row by a script (on-create), the rows of a <table> in a form over a new object, and switching Add, Delete, reordering and Copy off with the <row-object> annotation (TLRowObject)), editing rows with row-edit in a <form> (saved with the form, rows locked with the form object by a ConfiguredLockHandler with <tokens objects="...">) or without a form, row by row (RowByRowEdit: locked on the first input, a row someone else edits shown read-only with the holder, saved on leaving the row, Enter or "Save row", discarded with Escape or "Discard row", rows added and deleted after a question, composition columns, columns of an attribute with an <attribute-view> opening its view in a dialog, the focus kept in the row), the message the history shows for a saved row (<commitMessage> of a <table> or <tree-table>), the mode "Transfer values" of a table editing all its rows and its icon in a form setting the value of a cell into the same column of the selected rows (getTransferValuesCommand, ValueTransferHandler, skipped cells, copies of the parts of a composition column), and drag and drop of rows and tree nodes (<drag>, <drop target="ordered"> with its arguments objects / target / parent / before, as / target-as / parent-as / before-as / x-as / y-as, refuse-if) and of files from the desktop (<file-drop>), the unit of a number written in its cells and their search text (the <unit> annotation), the display of a cell or a tree node (display on a column, nodeContent on a <tree>, ResourceDisplayByExpression computing label / icon / role / css-class / tooltip, LinkDisplay showing a web address, an e-mail address or a phone number as a link, an attribute annotated input-type="URL" showing as a link without a display), the name of the activated row or node (activate-as), commands offered as a button on every row (<row-commands>), a command on the values of a column (<on-activate> on <column>, <computed-column> and <dynamic-columns>: a click on the value of a cell, with the row, the value and the column object as arguments, CellCommandConfig), long or multi-line values in a cell (a stack trace, a text area, code, HTML) shown by a one-line preview with a button opening a dialog (FieldSpec#isCompact, ReactCompactFieldControl), and the variables of the column, row-role / row-class and cell-role / cell-class scripts (row-as, column-as, value-as, $members, $left / $right).
order: 60
---

# Tables

## `TableViewControl` is the sole React table control

`TableViewControl` / `com.top_logic.table.TableView` (#29108) is the only React table control. Everything renders through this stack: the `<table>` element (`TableElement`; sort, per-column `<filter>`, type-derived default columns, width personalization, shared `ColumnsConfig` / `ColumnConfig`), the in-form `<attribute-table>` (`RowSetTableControl`), and the technical React-table demo (`DemoReactTableComponent`: flat `ListRowSource` + `TreeRowSource` tree).

- Each `TableViewControl` cell is a registered child control, so interactive cell controls work. Cell rendering (`CellContentReactAdapter`): `CellContent.Text` / `Labeled` → text; `CellContent.Editable` backed by a *boolean* `FieldModel` → interactive `ReactCheckboxControl` (other field types read-only); **`CellContent.Raw` whose payload is a `CellControlFactory` → whatever control the factory builds** — the escape hatch for bespoke cells. The composition table uses it to put typed field inputs (`FieldControlService.createFieldControl(part, fieldModel)`) and detail / delete action buttons in cells; a column's `value(R)=row` plus a renderer returning `Raw(ctx -> buildControl(ctx, row, …))` gives the factory the row.
- **`TLPanel` renders a single `toolbar` child control (a `ReactToolbarControl`), not a `toolbarButtons` list.** Push a panel toolbar via `putState("toolbar", new ReactToolbarControl(ctx))` + `addGroup(name, ToolbarGroupDisplay.INLINE, …, List.of(button))`.
- **A column's display width**: `<column width="220"/>` on a `<table>` or an `<attribute-table>` is the width in pixels a column is shown with until the user resizes it, from then on their own width is remembered; `0` (the default) keeps the width the column's type derives (`ColumnProviderService` config: boolean 80, number 100, date 150, time 140, date-time 220, enumeration 120, string and everything else 150, each retunable per application). The configured width is applied uniformly after the `ColumnBinding` built the column — `ColumnSetup.buildColumn()` wraps it through `DelegatingColumn.withDefaultWidth(…)`, the general `Column` decorator for overriding single aspects of a column — so no binding knows about widths.
- A table whose rows form a tree is a `<tree-table>`, see [Tree tables](doc:view-layer/tree-tables); it shares the configuration and the building code of a `<table>` through `AbstractTableElement`.
- Mutable rows: `ListRowSource.setElements(list)` then `TableViewControl.refreshData()`. `DefaultTableView.create(columns, source[, ViewStateStore, TableId])` — the 2-arg form skips personalization; pass a stable `TableId` to persist column width / order.

### Column declarations

The `<columns>` of a `<table>` (and of an `<attribute-table>`) is a list of column declarations (`ColumnsConfig` / `ColumnDeclaration` in `com.top_logic.layout.view.table`), tag-dispatched and resolved in display order. A row is any object a TL-Script expression yields — a model object, a transient one, a dictionary — so a declaration says what a cell holds rather than which attribute it reads. Four kinds:

- **`<column attribute="title"/>`** (`AttributeColumn`) — the attribute decides everything: display, sort, filter, search, width, header, and what an edited cell writes. The attribute is taken from the row's own type: in a table over rows of several types (listed in `types`), a row whose type does not hold the attribute has no cell in the column - it shows nothing at all, no empty input and no unchecked checkbox, in view and in edit mode - while a row holding the attribute shows its value, also an empty one (`ColumnSetup#cellExists()`, announced as the column's `Column#existence()`). Where several types have different attributes of that name, the header is the label of the attribute all of them override (the most specific one); without such an attribute it consists of their different labels in the order of `types` (`User Name / Name`). Display, sort and filter come from the attribute of the first of these types. An enumeration column sorts, and groups, in the enumeration's order — the declaration order of its classifiers; by label only for an enumeration annotated `<unordered-enum/>`. Its options filter offers the classifiers in declaration order.
- **`<computed-column name="total" type="tl.core:Double">`** (`ComputedColumn`) with `<value>$row…</value>` — a value computed per row. The declared `type` (plus `multiple`) gives the column the same type-derived display, sort, filter and width an attribute column gets; a column declaring no type shows its values by their display label. A value that is not of the declared type leaves its cell empty and is reported in the log, see [values that do not fit the type](#values-that-do-not-fit-the-type). `<update>$row.set(…, $value)</update>` makes the column editable and `<can-update>$row…</can-update>` decides per row whether the edit is offered (as on every column, see [which rows and cells are edited](#which-rows-and-cells-are-edited-row-editable-and-can-update)); an edited column must declare its type, because the type picks the input control. A value of a class or an enumeration is chosen in a select (several values with `multiple="true"`): from the instances of the class respectively the classifiers of the enumeration, or from what `<options>$row…</options>` computes for the row when its cell goes into editing - in the order it computes them, without deleted objects (`ValueCellEditing#options`, `FunctionSelectFieldModel`; the computation is the one of `<value-input>`, `AttributeOptions.optionsFor(TLType, Supplier)`). `<options>` at a column without `<update>`, or at one whose `type` is entered rather than chosen (e.g. `tl.core:String`), is a configuration error. `<aggregate>$members…</aggregate>` is what the column shows in a group header row.
- **`<embedded-columns reference="assignee">`** (`EmbeddedColumns`) — the columns of an object the row points to, shown as columns of the row. `reference` is a reference name or a dotted path (`milestone.tickets`), and a step holding several objects makes every embedded column collect the values of all of them; alternatively `<object>$row…</object>` plus `name`, `type` and `<label>` computes the embedded object. Nested declarations are of any kind and resolve against the embedded type; an embedding declaring nothing shows that type's main properties. Names are prefixed with the path (`assignee.name`) and labels with the reference labels (`Assignee / Name`, `I18NConstants.EMBEDDED_COLUMN_LABEL__PREFIX_COLUMN`), so a column of the row and one of the embedded object stay apart in the header and in the column selection. Embedded columns are read-only — an embedded object is changed where that object itself is edited.
- **`<dynamic-columns name="milestones" type="tl.core:Integer">`** (`DynamicColumns`) — one column per element of the set `<columns>…</columns>` computes, for a table of tasks with a column per milestone. `<value>$row… $column…</value>` fills a cell from the row and the object its column stands for; `<column-name>` and `<column-label>` name and label a column (default: the object's display label), `<column-type>` computes the type per column where `type` does not fit all of them, `width` is the column's display width in pixels - a number for all columns (`width="130"`) or an expression over `$column` giving each column its own (`` <width>$column.get(`my:Field#kind`) == `my:Kind#DATE` ? 130 : 260</width> ``; nothing or `0` keeps the width the type derives), `align` the side its content stands on, an expression in the same way ([column alignment](#column-alignment)) - and `<update>` / `<can-update>` / `<options>` / `<aggregate>` see the column object as well - so the options of a cell can depend on its column. A column's name is the declaration name, a dot and the column object's name, so a user's arrangement of it survives; the filter is the one the type derives, or a `<filter>` the declaration states for all of its columns, as on a single column. The columns are those the expression yields when the table is built - which of them currently exist may follow a channel through `column-exists-if` (see [columns that exist under a condition](#columns-that-exist-under-a-condition)); a table whose set of column objects follows a channel is placed in a `<switch input="…" rebuild="true">` over that channel, which builds it anew for every value (see [conditional content](doc:view-layer/layout#content-shown-under-one-condition-visible-if)).

Further rules that hold across the kinds:

- **Scripts see named variables, never declare parameters.** A column script is an expression over variables (`ColumnFunctions`, `InputEnvironment`); a lambda header (`row -> …`) is a configuration error. What a script sees (the names of every script of the view layer are listed in [which names a script sees](doc:view-layer/channels#which-names-a-script-sees)):

  | Script | Variables (default names) | Renamed by |
  |---|---|---|
  | `row-role`, `row-class`, `row-editable` and `selectable` (both not on `<attribute-table>`), `<value>`, `<can-update>`, `<options>`, `<object>` | `row` | `row-as` on the `<table>` / `<tree-table>` / `<attribute-table>` |
  | `<update>` | `row`, then the entered `value` | `value-as` on the column (`<computed-column>`, `<dynamic-columns>`) |
  | `<tooltip>` | `row`, then the cell `value` (in a group header row: no `row`, the `value` of the group); in `<dynamic-columns>` `row`, `column`, `value` | `row-as` on the table, `value-as` on the column |
  | `cell-role`, `cell-class` | `row`, then the cell `value`; in `<dynamic-columns>` `row`, `column`, `value` | `row-as` on the table, `value-as` on the column |
  | a `<display>`'s `label`, `icon`, `role`, `css-class`, `tooltip` | the cell `value` only, no inputs | `value-as` on the column |
  | `<dynamic-columns>`: `<columns>` | — | |
  | `<column-name>`, `<column-label>`, `<column-type>`, `<column-visible>`, `width`, `align`, `column-exists-if` | `column` | `column-as` on the `<dynamic-columns>` |
  | `exists-if`, `header-role`, `header-class` | — (the inputs only); in `<dynamic-columns>` `header-role` and `header-class` see `column` | `column-as` on the `<dynamic-columns>` |
  | `<dynamic-columns>`: `<value>`, `<can-update>`, `<options>` / `<update>` | `row`, `column` / `row`, `column`, `value` | as above |
  | `<aggregate>` | `members` (the rows of the group); in `<dynamic-columns>` also `column` | — |
  | `<comparator>` | `left`, `right` | — |
  | `<match>` of a `ScriptedFilter` | `params`, the cell `value`, `row` | `value-as` on its column, `row-as` on the table |

  The values of the inputs come first as further variables, named after their channels or by their `as` names: a declaration's own `<inputs><input channel="testInput" as="factor"/></inputs>` (`<value>$factor * $row…</value>`), and for a declaration without inputs of its own — a `<column>`'s `<aggregate>` and `<comparator>` — those of the table; `row-role` and `row-class` see the inputs of the `<table>` or `<tree-table>`, an `<attribute-table>` has none. The rename attributes sit on the element that supplies the value and reach the scripts of all nested declarations (column declarations are `ConfigPart`s of the table; `Supplies#renamedBy()`), so `<table row-as="contact">` names the row `$contact` in every column — inside `<embedded-columns>` the row of a nested column is the embedded object. An input named like a supplied value (an input channel `row`, say) is a configuration error naming both; rename the input with `as` or the supplied value with its `*-as` attribute (`InputScript.checkNames`). The table follows every channel its declarations read (`ColumnDeclaration#inputs()`), also one only a declaration lists and the table does not: a change of it builds the cells again and filters the rows anew, without querying the rows again (`AbstractTableElement.InputRoles#columnOnly()`, `RowSourceObserver#withCellInputs`).
- **Texts are ordered in the user's language.** Every column whose cells are ordered by a text - an attribute or a computed column of a text type, the label of an object, several values in a cell, a column with a `<display>` of its own - sorts by the rules of the language the user has chosen: in German, "Ärzte" stands next to "Arzt", and "apfel" before "Bank" (`TLCollator`). The groups of the column, the values its filter lists, the rows of a `<tree-table>`, a row that is added or renamed, and the exported file have the same order. Different texts are never equal in it, so "Arzt" and "Ärzte" stay two groups. The language is the one at the time of the sort: after the user switches the language, the table is in the order of the new one. TL-Script orders texts the same way in `sort`, `comparator`, `desc` and `compare`, so rows sorted in `<rows>` match a sorted column. The operators `<`, `<=`, `>`, `>=` and `==` compare the character codes instead, so that a condition or a filter script has the same result for every user.
  - *A stored or cached value depends on the user who caused it*: a list or a text computed with `sort()` and then stored in an attribute or kept in a cache holds the order in the language of that user, and everybody else sees it in this order. Store the values without relying on their order and sort them where they are displayed, or sort them by character code: `` $list.sort(x -> y -> if($x < $y, -1, if($x > $y, 1, 0))) ``.
- **A column may order its values itself.** `<column>`, `<computed-column>` and `<dynamic-columns>` take a `<comparator>`: an expression over two cell values `$left` and `$right` yielding a negative number, zero or a positive number — the result of TL-Script's `compare` function, so an order by a key is written `` <comparator>compare($left.get(`m:Page#position`), $right.get(`m:Page#position`))</comparator> ``. `compare` orders two texts in the user's language; a comparator built from `<` and `>` orders them by character code, the same for every user (`<comparator>if($left &lt; $right, -1, if($left &gt; $right, 1, 0))</comparator>`). A comparator is evaluated for every single comparison, which takes noticeably longer in a table of many thousand rows than the order a column has without one - declare it only for an order the column does not have by itself. The column sorts the rows by it and orders the groups it forms by it, instead of the order the type of its values derives (`ColumnSetup#comparator()`, applied as the column's `Column#sort()`). The values are never empty (no value, an empty collection) nor a cell the user may not read: in both sort directions, the rows and groups of such cells come after all values - an unreadable cell first, then an empty one (`Sort#isTrailing`). Every column of a `<dynamic-columns>` set shares the comparator. An embedded column keeps the comparator of the column it embeds; one collecting the values of several objects orders those collections element by element by the same comparator (`ColumnSetup.elementwise`).
- **The user sorts by a click on a heading**, which sorts by that column alone and switches its direction on every further click; with `Shift` the column becomes a further level of the sort (shown with its level as a badge, the first level also as `aria-sort`). The header menu of a sorted column offers "Remove sorting by this column": the column leaves the sort, the other levels stay (`TableViewControl.CMD_SORT` with `SortArguments.MODE_REMOVE`). With no column left, the rows stand in the order the table is defined with (`TableView#defaultSort()`): its default sort, or the order its rows are given in - in a table of an ordered reference the order of the reference, see below.
- **A column may not sort at all.** `sortable="false"` on a `<column>`, `<computed-column>` or `<dynamic-columns>` (default `true`) takes the column out of sorting: its header offers no sort, a stored sort on it is ignored, and a table grouped by it keeps its groups in the order of the rows it is given, whatever it is sorted by — a sort orders the rows within each group (`ColumnSetup#sortable()`, `DelegatingColumn.notSortable`: the column's `Column#sort()` is empty). Such a column has neither a `sort` direction nor a `<comparator>`; declaring one is a configuration error. An embedded column does not sort where the column it embeds does not.
- **Cell tooltips.** `<column>`, `<computed-column>` and `<dynamic-columns>` take a `<tooltip>`: an expression computing what the user reads when pointing at a cell, a text or an internationalized text (`#('…'@en, '…'@de)`); nothing at all leaves the cell without one. It sees the row and the cell value (table above) and the inputs of the column. The header row of a group formed by the column shows the tooltip computed for the group's value, with `row` unbound - a tooltip describing the value (`ServicesPage#categoryTooltip` in the services administration, a [static method](doc:tl-script-properties#a-static-method-as-implementation) instead of an expression) serves both. The tooltip travels as the cell's `CellContent#tooltip()` (`ColumnSetup#tooltip()`, `CellContent.withTooltip`); without one, a cell offers its own text where it does not fit.
- **Cell roles and classes.** `<column>`, `<computed-column>` (any declaration built on `AbstractColumnDeclaration`) and `<dynamic-columns>` take a `cell-role` and a `cell-class`; inside `<embedded-columns>` they see the embedded object as their row: expressions computing the color role a cell is tinted in and a CSS class for it from its row and value, as the [row role and row class](#row-and-cell-roles-marking-rows-and-cells-by-their-data) do. See there.
- **Header roles and classes.** `<column>`, `<computed-column>` and `<dynamic-columns>` take a `header-role` and a `header-class`: expressions over the inputs of the column (in `<dynamic-columns>` also `$column`) computing the color role the heading is tinted in and a CSS class put on the heading only - the data cells carry neither. The role is named as a [cell role](#row-and-cell-roles-marking-rows-and-cells-by-their-data) is, a classifier with a `<color role="…"/>` annotation included; `null`, an empty string and a classifier without a role leave the heading without one, any other text is an error. So a set of dynamic columns, one per phase, draws each heading in the role of its phase (`header-role="$column"`). When an input the expressions read takes a new value, the headings are computed and sent again, without building the columns or the rows again (`ColumnHeader`, `ColumnSetup#header()`, `ColumnHeader.observe`, `TableViewControl#refreshColumnHeaders()`). The Java seam is `Column#headerRole()` and `Column#headerClass()`, asked whenever the columns are sent, reaching the client as `headerRole` (the role's external name) and `headerClass` in the state of the column, beside the `cssClass` every cell of the column carries (`ColumnView`). The client puts the role on the header cell as `data-tl-role` and the class on it beside the column's `cssClass`; the design system draws the role as a tinted header cell with a stripe in the role's line (see [the header cell with a role](doc:view-layer/theme-tokens#coloring-a-value-in-a-model-configuration)). An embedded column keeps the heading of the column it embeds. Demo: *Demos* → *Table columns* → *Header roles* (`com.top_logic.demo.react`, `views/demo/table-columns.view.xml`).
- **Cell displays.** `<column>`, `<computed-column>` and `<dynamic-columns>` take a `<display>`: the control a cell shows its value with, in place of the display the type derives — see [displaying a cell or a node](#displaying-a-cell-or-a-node-display-and-nodecontent).
- **Editing cells in place.** A `<table edit-in-place="true">` (also a `<tree-table>`) edits the cells of every column declaring an `<update>` right in the displayed table, without a form: a cell of a row its `<can-update>` and the table's `row-editable` offer the edit on shows the control of its type, a cell of another row shows its value with the same control, read-only (an empty one as the column displays it), and an entered value is written by the `<update>` script as soon as the edit is finished, in a transaction of its own, after which the cells of the table are updated (`AbstractTableElement.Config#getEditInPlace()`, `ColumnSetup#buildInPlaceColumn`, `ValueCellEditing#createInPlaceModel`). An input stays in its cell across every update of the table - a value written in another cell, a change of an observed object, new rows, a sort or a filter -, as long as its row is displayed and offers the edit: it keeps the focus, a text typed but not yet sent and a rejected input, and otherwise shows the value stored now. All other cells are built again (`Column#updateCell`, the hook for a column whose cells hold something the user would lose). It suits a matrix of settings - a check box per row and column, every click a change of its own - such as the grants of the administration (see [administration of grants](doc:view-layer/access-control#administration-of-grants)). An attribute column is not edited in place, and a table with `row-edit` is not either: its rows are edited row by row, see [editing rows](#editing-rows-in-a-form-or-row-by-row).

  A typed value - a text, a number, a date typed segment by segment - is written when the user presses `Enter` or leaves the field, never in a typing pause; a value still held back is also written before a command runs, such as one in the toolbar of the table. A check box, a choice and a date picked in the calendar are written at once, a value edited in a dialog when the dialog is confirmed (`ReactFormFieldControl#setSendValueOnBlur`).

  While a value is written, the table locks the persistent object of the row through its `<lockHandler>`, configured like that of a [form](doc:view-layer/forms#locking-the-edited-object) (`DefaultLockHandler` by default, `NoTokenHandling` switches locking off), and releases the lock right after. Every displayed table creates a handler of its own. When someone else holds the lock - typically a form editing the object, beside the table or in a frame of a `<tile-stack>` -, nothing is written: the cell shows the stored value again, and the user is told in passing that the value was not saved, with the details of the conflict (`ValueCellEditing#createInPlaceModel`, `ViewMessages.lockConflict`).

  An input that cannot be stored stays in its cell, and the cell shows the reason: a value the commit rejects with a message for the user - typically a violated constraint of the attribute -, and a text that is no value of the column, such as a text that is no number ([rejected inputs](doc:view-layer/forms#inputs-a-field-rejects)). Nothing is written. The reason holds every message the commit reports, one per violated constraint, and no message is shown beside the cell. This applies to every kind of input: a text, a number, a check box, a choice, a value edited in a dialog. An internal error is reported as the failure of the command instead.

  The rejected input belongs to its row and its column: it stays when other cells are written, when the rows are sorted, filtered or scrolled, and when the rows change while the row remains among them - the row being the same object or, in a `<table>`, having the same [`row-key`](#selecting-rows-and-nodes). It ends when the user enters a value that can be stored or the stored value again, when the user presses Escape in the cell, which brings back the stored value and keeps the focus (an open list or dialog takes the key first), when the object takes the rejected value, when the user may no longer edit the cell, and when the row is gone (`CellRejections`, `FunctionFieldModel#getRejection()`). Without a rejected input, Escape is not handled by the cell. Demo: *Demos* → *Table columns* → *Rejected input* (`com.top_logic.demo.react`, `views/demo/table-columns.view.xml`).
- **Default columns.** A table without `<columns>` shows the main properties of its row type (`<main-properties properties="name, dueDate"/>` on the type), and all non-hidden attributes of that type when it names none. Rows of a type without attributes are shown themselves, by their labels, in one read-only column headed by the label of the type. The same holds for an `<attribute-table>` ([the table of an attribute](#the-table-of-an-attribute-attribute-table)) and for the dialog showing the parts of a composition cell, whether it edits them or displays them read-only; there the `<main-properties>` of the reference go before those of the type (`ColumnDeclarations#defaultColumns(TLStructuredTypePart, TLStructuredType)`).
- **The user's arrangement.** The columns the user shows, hides, moves, resizes or freezes, the sort order, the grouping and the filters are stored per user for a `<table>`, a `<tree-table>` and an `<attribute-table>`.
- **Offered columns.** Whatever the declared columns do not cover, the table offers in its column selection, hidden until the user picks it — the remaining attributes of the configured `types`, and the remaining attributes of an embedded type under their prefixed labels. Hidden attributes (`<visibility value="hidden"/>`) are not offered. Only explicitly stated `types` (or `types-expr`, below) produce this offering; a type guessed from the first row would vary with the data. An `<attribute-table>`, and the dialog showing the parts of a composition cell, offer the same for the type of their rows, which the reference states. `offer-columns="false"` on the `<table>`, `<tree-table>` or `<attribute-table>` switches the offering off: the table has its declared columns only (`OfferColumnsConfig`).
- **The type of the row.** Every object has the hidden attribute `tType` holding its type. A table offers it as a column, hidden until the user picks it, where its rows can be of more than one concrete type: the concrete ones among all its `types` and their specializations, counted together (one abstract type with two concrete specializations, or two unrelated types). Where only one concrete type can occur, the column says nothing and is not offered. The same holds for the values of the reference an `<attribute-table>` shows and for an embedded object (`ColumnDeclarations#offeredColumns`). To show the type from the start, declare `<column attribute="tType"/>` (with a `<label>` of its own, if "Type" does not fit), or name `tType` among the `<main-properties>` of the row type - or of the reference an `<attribute-table>` or the dialog of a composition cell shows - for the tables without `<columns>`; both work for rows of a single type, too. The column sorts and filters by the label of the type and is never edited.
- **Columns hidden at the start.** `visible="false"` on a `<column>` or `<computed-column>` (also inside `<embedded-columns>`) offers the column in the column selection only: the table starts out without it, and the user shows it from there. A `<dynamic-columns>` decides this per column object with `<column-visible>$column…</column-visible>`, a boolean expression (unset, or a `null` result, shows the column). A user's own arrangement of the table, once stored, takes precedence.
- **Columns left out on a phone.** `hide-when-compact="true"` on a `<column>` or `<computed-column>` (also inside `<embedded-columns>`) leaves the column out while the window is compact (the display class `compact`, a phone), so that a table whose columns do not fit shows the ones it cannot do without instead of scrolling sideways. The column comes back as soon as the window is wide enough. The arrangement of the table is one for both displays: the user's column choice, order and frozen columns stay as they are, and the client translates its counts of the displayed columns - the target of a moved column, the frozen columns - into counts of all of them (`compactColumns.ts`).
- **Columns that exist under a condition**, see [below](#columns-that-exist-under-a-condition).
- **Types known only at runtime.** `types-expr` computes the `types` from the inputs of the table - a model type, a list of them, or nothing - and they mean exactly what the same configured `types` mean: the first is the row type the default columns are derived from, the attributes of all of them are offered, and the table's identity, under which its personalization is stored, is built from their names (with a `personalization-key`, too), so the column choices of the user are kept per type. A table declares `types` or `types-expr`, not both (`AbstractTableElement#types(Object[])` is the one place the types of a build are resolved, `AbstractTableElement.RowTypes`). The expression is evaluated once per build of the table: an input change refreshes the rows, not the types; a table that is to follow a changing type sits in a `<switch rebuild="true">` over the input, which builds it again for every value. A result that is no type is an error naming `types-expr`.

  ```xml
  <switch input="selectedType" rebuild="true">
    <case test="$selectedType != null">
      <table inputs="selectedType as type" rows="all($type)" types-expr="$type"/>
    </case>
  </switch>
  ```
- **A row need not be a model object.** A table whose rows are dictionaries declares no `types` at all and computes every column (`$row["name"]`); transient objects are displayed by the same attribute columns persistent ones are, and are skipped when the table observes its row types for changes.
- `com.top_logic.demo.react` shows all of this under the *Table columns* nav item (`WEB-INF/views/demo/table-columns.view.xml`), one tab per kind.

### Values that do not fit the type

A column with a `type` of numbers, points in time, truth values or texts holds values of that type only. If the script of a `<computed-column>` or `<dynamic-columns>` computes another value - `value="toString($row)"` with `type="tl.core:Double"` -, the table is still displayed, the cell is empty, and the column sorts, filters, searches, groups and exports it as an empty one. The reason is in the log:

```
The column 'a' declared at my.view.xml line 12 column 5 has the type 'tl.core:Double', but computes a value of the Java class 'java.lang.String'. ...
```

- **Once per declaration.** The warning is logged for the first such value of a declaration in the loaded view, not per cell, per user or per opening; for `<dynamic-columns>` it names the first column concerned. A view loaded again after an edit reports again. It never contains the value, and no warning is logged for a value the user may not see.
- **A `<display>` of the column is given the value** and shows it; tooltip, cell role and cell class still see an empty cell. If the display fails for such a value, the cell stays empty, and a second warning has the class and the stack trace of the exception. Its messages are left out, since they may quote the value. For a value that fits the type, a failing display is an error of the view.
- **Also reported** is an `<aggregate>` of a group the type cannot display.
- **Not affected**: a column over several values per cell (`multiple="true"`), over objects or over classifiers shows every value.
- **Fix**: declare the type the script computes, convert the value in the script, or omit `type` to show every value by its label.

The report is `ValueMismatches`, a component of `ColumnSetup` (`ColumnSetup#mismatches()`) created with the declaration.

### Columns that exist under a condition

`exists-if` on a `<column>`, `<computed-column>` or `<embedded-columns>`, and `column-exists-if` on a `<dynamic-columns>` (per column object, seeing it as `$column`), is a boolean expression over the inputs - the declaration's own `inputs` for a `<computed-column>`, `<embedded-columns>` or `<dynamic-columns>`, the inputs of the table (or of the enclosing embedding) for a `<column>`, which declares none; it sees no row. A channel the condition reads has to be listed there: `inputs` on the `<table>` alone does not reach the condition of a `<computed-column>`. While it does not hold, the column **does not exist** for the table: it is neither displayed nor offered in the column selection, and a sort, a column filter or a grouping by it takes no effect. The condition is followed while the table exists: when one of the channels it reads takes a new value, the column appears or disappears in one update of the table, without the table being built again - also where the channel is an input of the column only, not of the table. Nothing at all counts as `false`.

This is no choice of the user, unlike `visible="false"` / `column-visible`, which only start a column hidden and still offer it in the column selection. The user's arrangement of an absent column - its place, its width, whether it is shown, whether it is frozen, a sort, a filter or a grouping by it - is kept and not persisted anew; it applies again as soon as the column exists again (`TableView#setAbsentColumns`). The condition of an `<embedded-columns>` applies to all its columns, the offered ones included; a nested declaration's own condition must hold in addition.

```xml
<table inputs="showCosts" rows="..." types="my:Project">
  <columns>
    <column attribute="name"/>
    <column attribute="budget" exists-if="$showCosts"/>
    <dynamic-columns name="milestones" inputs="showDone" columns="..." value="..."
      column-exists-if="$showDone || !$column.get(`my:Milestone#done`)"/>
  </columns>
</table>
```

The condition travels as `ColumnSetup#exists()` (a `ChannelCondition`); the table element evaluates the conditions of all columns before the first state is sent (`ColumnExistence`), and follows their channels until the control is disposed, handing the absent columns to `TableViewControl#setAbsentColumns`.

## Column alignment

Numeric model attributes align to the end of the cell automatically, so digits line up. Dates stay at the start, and so do attributes with multiple values. A column declaration overrides this with `align="start"` or `align="end"` (`align` of the column configuration):

```xml
<table>
  <columns>
    <column attribute="name"/>
    <column attribute="amount" align="end"/>
    <column attribute="zipCode" align="start"/>
  </columns>
</table>
```

The side a column puts its content on is its `align` and nothing else. A CSS class the model annotates to the attribute (`<css-class>`, see [the classes of a cell](#row-and-cell-roles-marking-rows-and-cells-by-their-data)) marks the cells of the column and does not move their content; the `override` flag of that annotation replaces the default classes of a classic table column, and a view has none of those. An attribute whose numbers are to start at the start of the cell in a view says so on its column: `<column attribute="amount" align="start"/>`.

In `<dynamic-columns>`, `align` is an expression over `$column` and the inputs, evaluated for each column, as `width` is. Its result is `'start'` or `'end'`; a constant is a text of TL-Script and stands in quotes:

```xml
<!-- Every column at the end: texts such as "12 / 20", or numbers shown by a <display>. -->
<dynamic-columns name="year" align="'end'" columns="$years" type="tl.core:String" value="…"/>

<!-- Decided for each column. -->
<dynamic-columns name="field" align="$column['numeric'] ? 'end' : 'start'" columns="$fields" value="…"/>
```

Where the expression yields nothing, or reads a value the user must not read, the type of the column decides as it does without `align`; any other result is an error naming the columns, the result and the allowed values. The heading and the aggregates in the header row of a group stand on the side of the cells, and an embedded column keeps the side of the column it embeds. Demo: *Demos* → *Table columns* → *Dynamic columns*.

## Columns and the look of tables

A React table shows a gear named *Columns* where it has something to offer: the column selection, or the reset of its columns. It opens a popover with:

- **Columns**: the columns in three sections, *Frozen*, *Movable* and *Hidden*: a click on a row shows or hides the column (the last shown column stays), the pin freezes it, and a toggle groups the rows by it. The handle drags a column to another place, and the section it is dropped into sets its state: dropped among the frozen columns it is frozen, among the movable ones released, in either case at the place it is dropped; dropped into *Hidden* it is hidden. An empty section stays in the list with a quiet row and takes a drop as well. *Alt* + arrow keys on the handle move a column the same way, one place at a time and across the lines between the sections. Every change applies to the table immediately; there is nothing to confirm.
- **Reset columns**, at the foot: restores the declared columns, order, widths, frozen columns, sorting and grouping of **this table only**. The entry exists only where the table persists its state. Filters stay, and so does the look of tables below.

A table without a column selection that persists its state shows the gear as well; the popover then holds **Reset columns** alone. A table with neither shows no gear.

How tables look is not a property of a table but of the person, and it holds for **all** tables. It is set in the user menu, not at the table:

- **Density** (the group *Density*): the density of the whole page, tables included (see [the two densities](doc:view-layer/theme-tokens#the-two-densities)). A table has no density of its own and follows the page. On a switch, a scrolled table or tree keeps its first visible row in view.
- **Striped rows** and **Column lines** (the group *Tables*): two switches, both off by default. A command source `<table-view-commands/>` offers them; the user menu of the application lists it on the page *Appearance*, after `<density-commands/>` (see [the account menu](doc:view-layer/app-shell#the-account-menu-preferences-as-pages)). A switch applies at once and leaves the menu open.

The two switches are stored in the person's configuration (`react.table.striped`, `react.table.columnLines`), and the page carries them as attributes of its root element (`data-tl-table-striped`, `data-tl-table-column-lines`, beside `data-tl-table-view`); the classic host of a React control on a classic page sets them as well. A switch applies at once to every table of the page. Other windows of the same person show it after they are reloaded. A table state stored before this change keeps its columns, widths and sorting; any view options it may still hold are ignored.

## Selecting rows and nodes

A `<table>` and a `<tree>` write what the user selects to the channel named by `selection`, and `selection-mode` says how much may be selected at a time — `single` (the default) or `multi`:

```xml
<table selection="selected" selection-mode="multi" types="demo.react:Demo">…</table>
<tree selection="selected" selection-mode="multi">…</tree>
```

- **A `single` table** replaces the selection with every click, and a click with `Ctrl` on the selected row gives it up again. **A `multi` table** puts a checkbox in front of every row and one in the header selecting and deselecting all of them; a click with `Ctrl` adds a row to the selection or takes it out again, a click with `Shift` selects the range from the row selected last, and `Ctrl+A` selects every row.
- **In a `multi` tree table** the checkbox of a row selects the row and its subtree in a cycle, the checkbox shows by its mark whether the row is selected and by its fill whether all rows below it are, and the checkbox of the header selects the subtrees of all top-level rows, also below closed rows; two scripts restrict which rows a subtree comprises, see [selecting subtrees](doc:view-layer/tree-tables#selecting-subtrees).
- **In a `multi` tree** a plain click still replaces the selection, a click with `Ctrl` adds a node or takes it out again, and a click with `Shift` selects the range from the node the selection started at; the keyboard gestures are described under [Row activation](#row-activation), where the cursor is.
- **The channel holds the selection, never a wrapper around it**: the selected object while exactly one row or node is selected, the `Set` of the selected objects while there are several, and `null` while there is none. A display or a command bound to the channel therefore works with either mode, and only one that is to show or process several objects at once has to expect a set. A tree writes the *business objects* of the selected nodes, not the nodes (`TreeSelectionBinding`). A table editing its rows writes their *stored objects*, not the buffers it edits them in, see [the selection of a table editing its rows](#the-selection-of-a-table-editing-its-rows).
- **A table also reads its channel** (`TableSelectionBinding`), and how it answers a collection depends on its mode: a `multi` table selects the rows it has for those objects, a `single` table cannot display such a value at all and shows no selection. Either way a value the table has no row for is "nothing selected here" and is **left alone** — clearing it would destroy what another writer put there, the row a second table over a different row set selected or the object a create command wrote before this table's rows caught up.
- **`<selectable>` excludes rows from the selection** (`AbstractTableElement.Config#getSelectable()` on `<table>` and `<tree-table>`), and nodes of a `<tree>` (`TreeElement.Config#getSelectable()`), see [rows that cannot be selected](#rows-that-cannot-be-selected-selectable).
- **An input change re-queries the rows**: a change of a channel among a `<table>`'s `<inputs>` computes the rows again (`RowSourceObserver`) and builds a `<tree-table>`'s tree anew (`ObservableTreeModel`). Rows equal to the displayed ones keep their cells, unless a column declaration names the changed channel among its own `inputs`: its cells follow that channel by being built again, so such a channel always rebuilds them (`ColumnDeclaration#inputs()`). The table's own `selection` channel among its inputs - read, say, by a preset's `<options selected="…">` or by a `row-role` or `row-class` - does not even query the rows again, since they cannot depend on it: a selection change only resolves the presets again and pushes the rows again for their row role and class, with the cells they have (`RowSourceObserver#withRowIndependentInputs`, `TableViewControl#repaintRows()`). A column reading the selection makes it an input like any other — and a column without inputs of its own reads all inputs of the table as soon as it computes its `<aggregate>`, `<comparator>`, `<tooltip>`, `cell-role` or `cell-class` with a script, since the script sees them: such a column makes every input of the table a cell input.
- **Rows computed anew keep their selection by a `row-key`**: a `<table>` whose rows are values - dictionaries a `<rows>` script assembles, say - gets new row objects with every update, and a selected row whose values changed is no longer among the rows, so it would leave the selection. `row-key` computes what identifies a row (seeing `$row`, or the name `row-as` gives it, and the table's inputs); after an update, a selected row that is gone is replaced by the new row of the same key, and the selection channel, if there is one, receives that new row object, so a detail bound to it shows the fresh values (`RowKeyConfig`, `RowKeys#follow`). A selected row whose key no row has any more leaves the selection. Without a `row-key`, a row is identified by its object, which suits model objects. A `<data-list>` takes the same `row-key`, see [lists](doc:view-layer/lists). A table computes its rows anew also each time it is displayed again, so without a `row-key` such a table loses its selection when the user leaves its page or tab and returns. A row that is a transient object created by the `<rows>` script (`new(…, transient: true)`) is a new object each time as well: a key carries the selection over, but not what was entered into the former object; keep such objects in a channel if they are to last. `tl-ai-a2a/admin/a2a.view.xml` keys its conversations and tasks this way: `<table row-key="$row['id']" selection="task">`.
- **A tree reads its channel too** (`TreeSelectionBinding`, which a `<tree-table>` shares, see [tree tables](doc:view-layer/tree-tables)): the node of an object another writer puts on it is looked for, the subtrees above it are opened so that it is visible, and it becomes the selection. A collection is answered by mode as in a table — a `multi` tree selects the nodes it has for those objects, a `single` tree cannot display such a value and shows no selection — and an object the tree has no node for is "nothing selected here": the channel **and** the tree's own selection are left alone, since that object may well get a node in a moment. A selected node that vanishes - its object deleted, or taken out of the child list it hung in - hands its place to the node it hung in. The channel announcing the deletion of a selected object (it drops the object, see [deleted objects on a channel](doc:view-layer/channels#deleted-objects-on-a-channel)) does not clear the tree's selection; the tree answers when its node is removed: where nothing of the selection survives, that node is revealed and selected and its object written to the channel (the nearest node above it the tree still holds, where its parent is gone too; the root only where the tree displays it, otherwise the channel is cleared). Surviving nodes of a `multi` selection simply stay the selection. A selected node that survives a change of the tree is revealed where its position changed - its chain of nodes above it is another one, after an input built the tree anew with another structure or a drop moved the object, also into a node that had no children before - and where the tree was built anew with a node above it closed that was open before (an input naming another root starts the tree afresh); a node that stayed where the user saw it is neither opened to nor scrolled to, so a node above it the user closed stays closed (`TreeSelectionBinding#structureChanged`, `ObservableTreeModel#addRebuildListener`). Finding the node means searching the tree, which computes the child list of every node it passes; a large or unbounded tree therefore declares `parents` — `<tree parents="$node.get(\`my:Type#parent\`)">`, the node being `$node` (renamed by `node-as`) beside the inputs — and the tree walks from the object up to its root and descends along that chain instead, computing only the child lists on the way. An object displayed at several places has several parents: `parents` returns all of them as a list — ``parents="$node.get(`my:Part#usedIn`)"`` — and the tree selects the object below the first one that leads to a place in the tree. A parent leads nowhere where the tree does not contain it, or where the objects above it only hold each other.
- **A tree follows the model it displays** (`ObservableTreeModel`, the tree's counterpart of the row observation a `<table>` does over its `observed-types`): a change reconciles the child lists in place, so a node whose object is still there is the node the display was working with and the subtrees the user opened stay open, a deleted object loses its node, and an object that appeared gets one. A selected node that loses its place this way makes the node it hung in the selection, as described above, so the user stays where the change happened instead of on an empty detail. An object of an `observed-types` type that is created or changed while the tree has no node for it is placed through the tree's `parents` expression: the node of what holds it now has its child list reconciled when that node is open, and a closed node computes it when it is opened — so `observed-types` requires `parents`, and the tree is never reconciled as a whole. Where `parents` returns a list, this is done for every parent in it, so the object appears at each of its places. A `parents` naming only one parent of an object with several leaves the object missing below the others when their `children` are computed from the side of the child, e.g. by a backwards reference: no change of the other parents tells the tree about it. The selection is re-applied after every such change, which is what a create command needs: it writes the new object to the selection channel before the tree has a node for it, and the object is revealed and selected as soon as the node exists. An input naming another root builds the tree anew and opens it as it does when it is displayed (see below); an input change keeping the root builds it anew and opens the subtrees that were open again.
- **The rows and the cells may read different channels.** Often the rows come from one `<derived-channel>` and the values of a column from another one, both computed from the same objects. When one of the objects is deleted, the channels change one after the other, and the display may have to draw its cells anew before the channel of its rows, or the deletion itself, is reported. A table, a tree and every other display observing its rows this way (`<tree-table>`, `<data-list>`, `<object-list>`, `<data-grid>`, `<calendar>`, the options of a select) therefore takes the rows of deleted objects out before it draws its cells for the changed channel, and their objects out of the selection. The same holds for a channel that decides which columns exist (`exists-if`), how a table is filtered (`search-term`, `active-preset`), or whether its rows can be dragged (`TableViewControl#setRowCheck`). So the order in which a view declares the channels does not matter. The rows of a running edit session are an exception: they stay until the session gives them up, see [editing rows without a form](doc:view-layer/tables#without-a-form-row-by-row). Where the root object of a tree is deleted, the nodes of deleted objects below it - its parts, say - are taken out as well, and the `children` expression is not asked about the deleted object: the nodes whose own objects live stay until the input names another root and the tree is built anew. A row that merely contains a deleted object, such as a dictionary, is a value of the view and stays: what is in it is up to the script computing it.
- **A tree opens its top levels when it is displayed**: `initial-expansion-depth` (default `1`) says how many levels of a `<tree>` or a `<tree-table>` are open - `0` shows the top-level nodes closed, `1` opens them so that their children are displayed, `2` opens these children as well. It applies when the tree is built and when an input names another root - the tree then starts afresh, whatever the user opened or closed before. A tree built anew from the same root, and every other update, keeps the nodes the user opened or closed as they were: an object displayed at two places stays open at one and closed at the other, and an object that moved to another parent takes along what is open below it (`TreeExpansion`). Only nodes of objects the tree had no node for are opened down to the depth (`TreeNodes#openToDepth`).
- **A `<tree>` shows its selected node when it is displayed for the first time**: it scrolls to it as soon as its height is known, without taking the focus and without scrolling the page around it. Once the user does anything on the page, the tree stays where the user has it.
- **A search above a `<tree>` is declared as its `filter`**: `<tree filter="search" inputs="search">` names the input that narrows the tree. The `children` expression decides what a hit is - it returns the children that match or have a match below them -, the tree shows the hits: while the channel holds a value (a text that is not blank, a collection with elements, any other value but `false`), the tree is open completely; a node the user closes meanwhile stays closed until the value changes; once the channel is empty again, the tree is open as it was before the search, also below a closed node, and the selected node is scrolled into view (`ObservableTreeModel#withFilter`). A tree without nodes shows *No entries*, a narrowed one *No matching entries.* A tree with `canExpandAll="false"` is not opened. A `<tree-table>` has a search and column filters of its own, which show their hits in the same way. The trees of the help and the documentation window (`app-help-contents.view.xml`, `dev-docs-contents.view.xml`) work this way.
- **A command working on one object binds to a derived channel rather than to the selection**, since the selection may be several: `<derived-channel name="selectedSingle" inputs="selected" expr="if($selected.size() == 1, $selected.singleElement(), null)"/>` is the selection while it consists of exactly one object and nothing otherwise — `size()` counts nothing as zero, a single object as one and a set as the number of its elements. With `<null-input-disabled/>` that is the whole of "enabled for one selected object". A command working on the whole selection needs nothing: `delete()` and the other collection-valued script functions accept a single object as well as a set of them.
- Demos in `com.top_logic.demo.react`: the *Attributes* table (`views/attributes.view.xml`) selects several rows — Delete works on all of them, Edit on the single selection through such a derived channel — and *Tree Demo* (`views/demo/tree-demo.view.xml`) shows the selected nodes and the activated one side by side, and creates, detaches and deletes nodes in place: a milestone created through a dialog and a ticket created without one are revealed and selected as soon as their node exists, detaching a ticket from its milestone takes the node out of the child list without deleting anything, attaching a free ticket to the selected milestone places the ticket that had no node under that open milestone and selects it, and a delete works on the whole selection - in each case the opened subtrees stay open.

### Rows that cannot be selected: `selectable`

`<selectable>` decides for each row of a `<table>` or a `<tree-table>` whether it can be selected. The script sees the row as `$row` (renamed by `row-as`) and the inputs of the table; a row for which it does not yield `true` is locked. Without it, every row can be selected:

```xml
<table selection="selected" selection-mode="multi" types="demo.tickets:Ticket">
	<selectable>$row.get(`demo.tickets:Ticket#status`) != `demo.tickets:TicketStatus#closed`</selectable>
	<columns>…</columns>
</table>
```

- **A locked row is not selected in any way**, in a `single` and a `multi` table alike: it has no checkbox, a click and the keyboard do not select it, and the checkbox of the header, `Ctrl+A`, a range and the selection of a subtree skip it. The selectable rows below a locked row of a tree are reached.
- **A locked row is not activated**: a double-click and `Enter` do nothing, and it shows no [activation button](#row-activation). Its [row commands](#row-commands) stay; they leave the selection alone and have `<executability>` rules of their own.
- **The channel never keeps a locked row.** An object another writer puts there is taken off again when its row is locked - a single object leaves `null`, a set loses exactly the locked objects. An object the table has no row for stays, since it may belong to another display on the channel. A channel that cannot be written, or that refuses the change because of unsaved changes, keeps its value; the table shows the locked row unselected nevertheless.
- **The condition is asked again** when the rows or an input change. A selected row that is locked then leaves the selection and the channel; a row that is unlocked can be selected again, but is not selected by itself. In a `<table>`, an input read only by the condition does not build the cells anew.
- **In a tree table**, a selected node that vanishes hands the selection to the nearest node above it that can be selected; where there is none, nothing is selected.
- **While rows are edited**, the condition sees the edited values. A new row can be selected until it is saved, whatever the condition says, and so can a row with unsaved changes under `row-edit="SELECTED"` or in a table saving row by row - an input could otherwise lock the user out of the row being edited. Once saved, the condition applies.
- **A `<tree>`** takes the same `<selectable>`; its script sees the object of the node as `$node` (renamed by `node-as`) and the inputs of the tree: `<selectable>$node.instanceOf(`demo.tickets:Ticket`)</selectable>` selects the tickets of a tree of folders and tickets, but no folder. A locked node can still be opened, closed, dragged and asked for its context menu. The keyboard cursor reaches it: in a `single` tree nothing is selected while the arrow keys rest on it, a click on it leaves the selection as it is. An input read only by the condition builds the tree anew, as every input of a `<tree>` does; the open nodes stay open.
- **A `<data-list>`** takes a function of the row, like its other functions: `selectable="row -> …"`, see [lists](doc:view-layer/lists#selection-and-commands). **A `<calendar>`** takes `<selectable>` over the object of the event as `$entry` (renamed by `entry-as`); a locked event can still be moved and resized where its `movable` and `resizable` allow it.
- **An `<object-list>` and a `<data-grid>`** take the same `<selectable>`, their script sees the object as `$element` (renamed by `element-as`), see [object lists](doc:view-layer/layout#repeating-a-template-over-a-computed-list-object-list) and [boards](doc:view-layer/layout#cards-in-columns-and-rows-data-grid). Every change of an input evaluates it again; the contents of the elements and cards are kept.
- **The Java seam** is `TableViewControl#setSelectable(Predicate)` and `RowSetTableControl#setSelectable(Predicate)`, with `RowSetTableControl#setRowInputs(List)` naming the inputs it reads; in a `ReactTreeControl` it is the selection filter of its `SelectionModel` (`AbstractRestrainedSelectionModel#setSelectionFilter(Filter)`), in a `ReactLayoutControl` and a `ReactDataGridControl` `setSelectable(Predicate)`, kept by their `ItemSelection`, in a `CalendarViewControl` `setSelectable(Predicate)`. A selector of another kind bound to a channel reports the elements it refuses through `SelectionChannelBinding#refusedKeys(Set)`, a tree through `TreeSelectionDisplay#selectable()`.

## The displayed rows: `displayed-rows`

The `selection` channel says which objects are selected, not which rows the user sees nor their order. A `<table>` and a `<tree-table>` publish that on the channel named by `displayed-rows` (`DisplayedRowsBinding`):

```xml
<channels>
	<channel name="selected"/>
	<channel name="rows"/>
</channels>
…
<panel>
	<commands>
		<generic-command inputs="selected as selection, rows" placement="TOOLBAR">
			<label><en>Print preview</en><de>Druckvorschau</de></label>
			<execute-script function="$rows.filter(r -> $selection.containsElement($r))">
				<with-result>
					<open-dialog bind-input-to="model" dialog-view="print-preview.view.xml"/>
				</with-result>
			</execute-script>
		</generic-command>
	</commands>
	<table selection="selected" selection-mode="multi" displayed-rows="rows" types="demo.react:Demo">…</table>
</panel>
```

- **The channel holds a list of exactly the rows the user sees**, as their row objects, in display order: the rows the column filters, the search and the active preset let pass, sorted as the table is sorted. Of a `<tree-table>` or a grouped table it holds the rows below an expanded node or group and none below a collapsed one; a group header stands for no object and is left out.
- **A table editing its rows publishes their stored objects**, as on the [selection channel](#the-selection-of-a-table-editing-its-rows), so both channels name a row by the same object. A row being added is displayed but not on the list; it joins the list once it is saved.
- **It follows every change of the table** — filtering, searching, applying a preset, sorting, expanding, collapsing, and a refresh of the rows after an input or the model changed. Every such change reaches the table as a change of its rows, after which the list is computed again; the channel notifies its listeners only when the displayed objects or their order differ from what it holds.
- **It is output only**: the table never reads it, and a table without `displayed-rows` computes nothing.
- **The selection in display order** is the displayed rows filtered by the selection: `$rows.filter(r -> $selection.containsElement($r))`. `containsElement` takes a single selected object as well as a set of them, and nothing as no selection at all. A selected row the table does not display — hidden by a filter or below a collapsed node — drops out, so the command acts on what the user sees selected.
- **The export is a different set**: an [`<export>`](#exporting-a-table-to-excel-export) writes the members of collapsed groups and tree nodes as well (`TableView.allRows()`), as an outline the reader folds in the spreadsheet; only a tree table declared `canExpandAll="false"` exports just the rows it displays.

## Row activation

A `<table>` and a `<tree>` open a row / node on a **double-click**, and on **Enter** while the row or node carries the keyboard cursor. The gesture is one command, `activate`, carrying the row index (the node id):

```xml
<table selection="selected" types="demo.react:Demo">
	<columns>…</columns>
	<rows>all(`demo.react:Demo`)</rows>
	<on-activate class="com.top_logic.layout.view.command.GenericViewCommand">
		<open-dialog bind-input-to="model" dialog-view="attributes-detail.view.xml"/>
	</on-activate>
</table>
```

- `<on-activate>` holds an ordinary `ViewCommand` configuration — the same thing `<button><action>` holds, hence the `class=` form. The server selects the activated row first (so the table's `selection` channel holds it), then runs the command **with that row as its main argument**, named `row` in a table and a tree table and `node` in a tree; `activate-as="ticket"` on the element names it otherwise (see [named arguments](doc:view-layer/commands#a-command-is-a-chain-of-actions-over-named-arguments)). The command's own `inputs` are available beside it, and its `<executability>` rules decide over the row, so a row the rules reject activates nothing. An action processing one value — the `<open-dialog>` above — takes the row by default; a script names it: ``<execute-script function="$row.get(`demo.react:Demo#name`)">``.
- The element instantiates the configured command in its constructor (with the element's `InstantiationContext`, so a bad configuration is reported at load time) and keeps command plus config, exactly as `ButtonElement` does. `ViewCommandModel.forCommand(context, command, config, trigger)` then builds the model for it — resolve the input channels, take the name of the trigger's value (`trigger`, the `activate-as` name), build the executability rule, pick the matching model — and is the single construction path shared by `ButtonElement`, `TableElement`, `TreeElement`, `CommandCarrierElement` (panels, menus) and `AppBarElement`. `ViewCommandModel.execute(context, input)` runs the command with an input the caller supplies instead of the channel value; that is the one path for "run this configured command with this value".
- The control-level seam is `TableViewControl.setActivationHandler(…)` / `ReactTreeControl.setActivationHandler(…)` — one handler, called with the row business object (the tree node) after the row became the selection; a failure it throws is the failure of the gesture. Without a handler, activating a row only selects it.
- **Where selecting the row asks about unsaved input**, *Discard* and *Save* select the row and open it, wherever it is displayed then; after *Cancel* it is neither selected nor opened. The same holds for a node of a tree and for an [opened element](doc:view-layer/layout#repeating-a-template-over-a-computed-list-object-list) of an `<object-list>`. A mouse double-click selects with its first click: if the question is on screen before the second click, only the selection is asked about, and the row is opened by another double-click.
- An activation is recorded for scripted tests the way a selection is: `activate` names the row by the id the table displays it under, which the recorder replaces by the key of the row's business object, so the step survives sorting, filtering and a fresh session (see [object ids and keys](doc:view-layer/headless-interface#object-ids-and-keys)).
- A click on a link in a cell is the link's alone, whatever key is held: it neither selects nor opens the row, see [where an object is no link](doc:view-layer/navigation#where-an-object-is-no-link).
- A double-click inside an interactive cell element (a text input of an editable cell) belongs to that element and opens nothing; Enter is likewise declined while the focus sits in a cell input or action button.
- **In a `<tree>` the selection follows the keyboard cursor.** A single-selection tree selects the node that the up/down arrows, `Home` and `End` move the cursor onto; a multi-selection tree moves the cursor alone, selects exactly the range from its anchor up to the cursor with `Shift` and an arrow (it shrinks when the cursor goes back, as in a table), and adds the cursor node to the selection or takes it out again with `Space`. The right and left arrows expand and collapse the cursor node, stepping to its first child and back to its parent where there is nothing to open or close, and `Enter` activates it in either mode. The cursor stays on its object when an input builds the tree anew, e.g. a search.
- **A table with an `<on-activate>` offers the same command as a button on every row**, in a pinned column at the right edge — the gestures are invisible, and a touch device has neither of them. Each button is icon-only (the command's `<image>`, else a chevron), takes the command's label as its tooltip, and follows the command's executability *for its own row*: a row the rules reject shows a disabled button naming the reason as tooltip, a row they hide shows an empty cell, and so does a row that is not [selectable](#rows-that-cannot-be-selected-selectable). Pressing the button activates its row exactly like the gesture: the row becomes the selection first, then the command runs — so a command reading the selection channel (a `<frame-label inputs="…">` breadcrumb, a `<bind>`, an `<execute-script><inputs>`) sees that row. `<table activation-button="false">` opts out, for a table whose rows are opened another way.
- The column itself is general, not an activation column: `RowCommandColumn.columns(List.of(command))` builds one pinned column per `RowCommand` a caller wants to offer per row. A `RowCommand` pairs a `ViewCommandModel` — whose `executability(row)`, icon and label decide the button — with the action a press runs for the row; `RowCommand.of(model, image, label)` makes the action run the model with the row as input. `AbstractTableElement` feeds the [row commands](#row-commands) and then the activation command into it, in one call so the column names stay unique, the activation command with `TableViewControl.activate(row)` (`RowSetTableControl.activate(row)` for the editable variant) as the action — one model serving both the gesture and the buttons — and `RowSetTableControl.setTrailingColumns(…)` is where the editable variant appends them, behind the columns it builds itself.
- Demos in `com.top_logic.demo.react`: the *Attributes* table opens the object's detail dialog, *Tree Demo* (`demo/tree-demo.view.xml`) writes the activated node to a channel displayed next to the selected one, and the *Tiles Demo* account tables (`demo/tiles-demo/overview.view.xml`, `demo/tiles-demo/person-detail.view.xml`) carry an `<on-activate class="…NavigatePushCommand">` that drills into the activated person.

### Values that open something: `<on-activate>` on a column

A `<column>`, a `<computed-column>` and a `<dynamic-columns>` take an `<on-activate>` of their own, one command on the values of their cells. It answers what the row activation cannot: what the pressed *cell* stands for.

```xml
<dynamic-columns name="milestones" column-as="milestone" type="tl.core:String">
	…
	<on-activate class="com.top_logic.layout.view.command.GenericViewCommand">
		<executability>
			<disabled-if expr="…"/>
		</executability>
		<execute-script function="{'contact': $row, 'milestone': $milestone}">
			<with-result>
				<open-dialog bind-input-to="clicked" dialog-view="demo/milestone-tickets-dialog.view.xml"/>
			</with-result>
		</execute-script>
	</on-activate>
</dynamic-columns>
```

- **Gesture.** The value looks like a link and runs the command on a single click, and on Enter or Space while it has the focus. The button is as wide as the value, not as the cell. The selection stays as it is, whatever key is held. A double-click on the value runs the command once and does not open the row; a double-click beside it does, where the table has an `<on-activate>`.
- **Arguments.** The value of the cell is the main argument (`value`, renamed by `value-as` on the column). The row is `row` (`row-as` on the table), and in `<dynamic-columns>` the object of the column is `column` (`column-as`): the names the other scripts of the column use. The `inputs` of the command are available beside them. In `<embedded-columns>` the row is the embedded object, as for the `value` of the column.
- **Executability** is decided per cell. Where the rules hide the command, the cell shows its plain value; where they disable it, the button is disabled and gives the reason as its tooltip, in place of the tooltip of the column. The decision follows channels, objects and `observed-types` as for [row commands](#row-commands). A press is checked again on the server.
- **No command** is offered by a cell without a value (also an empty text or list), a cell whose value the user may not read, a cell that does not exist in its row, and the header row of a group.
- **Editing.** A cell that shows an input shows only the input; the other cells of the column keep their button. A press that ends the input in another cell writes that input first and then runs the command, with the value its own cell has after that: a cell offering the command keeps its button when the table is updated (`CellControlFactory#update(ReactControl)`), as the buttons of the [row commands](#row-commands) do.
- **Only the display changes.** Alignment, sorting, filtering, searching and the export are those of the column. A display of the column (`display`, a pill, an icon) is shown as before, but a link or a control inside it is not operable: the press belongs to the command.
- Assistive technologies read a button named by the value and the heading of the column (*2 / 5, M1*).
- Demo in `com.top_logic.demo.react`: *Table columns*, tab *Dynamic columns* (`demo/table-columns.view.xml`): a value of a milestone column opens the tickets it counts.

## Row commands

`<row-commands>` offers further commands on every row of a `<table>` or a `<tree-table>`, each as an icon button in a column of its own, pinned to the right edge:

```xml
<table types="demo.react:Demo" selection="selected">
	<columns>…</columns>
	<rows>all(`demo.react:Demo`)</rows>
	<row-commands>
		<command class="com.top_logic.layout.view.command.GenericViewCommand" image="css:bi bi-plus-circle">
			<label>…</label>
			<executability>
				<disabled-if expr="if($row.get(`demo.react:Demo#active`) != true, #('Only active objects can be counted up.'@en, 'Nur aktive Objekte können hochgezählt werden.'@de), null)"/>
			</executability>
			<with-transaction>
				<execute-script function="$row.set(`demo.react:Demo#count`, $row.get(`demo.react:Demo#count`) + 100)"/>
			</with-transaction>
		</command>
		<command class="com.top_logic.layout.view.command.GenericViewCommand" image="css:bi bi-arrow-counterclockwise">
			<label>…</label>
			<confirm expr="#('Reset the amount of {0} to 0?'@en, 'Betrag von {0} auf 0 zurücksetzen?'@de).fill($row.get(`demo.react:Demo#name`))"/>
			<with-transaction>
				<execute-script function="$row.set(`demo.react:Demo#amount`, 0.0)"/>
			</with-transaction>
		</command>
	</row-commands>
</table>
```

- Each `<command>` is an ordinary `ViewCommand` configuration, the same as `<on-activate>` holds. It runs with the row of the pressed button as its main argument, named by `activate-as` (`row` by default, see [row activation](#row-activation)); the values of its own `inputs` are available beside it.
- **A row command leaves the selection as it is** - unlike the activation button, it does not select its row first. A command that needs the row reads it from its argument, not from the selection channel.
- The command's `<executability>` rules decide for each row: a row the rules reject shows a disabled button whose tooltip is the reason the rule gives, a row they hide shows an empty cell.
- **The rules decide again** when an object of the `observed-types` of the command changes, and when a rule reports a change of its own (`<delete-veto-disabled/>`, which `<delete-object/>` brings along, after every commit), for as long as the table is displayed (`RowCommands`). Only the rows that have cells are asked - at most 200 displayed ones and 20 kept ready above and below -, and only the buttons with another result are built again. Such a rule therefore runs up to 240 times per commit: a constraint searching a large set of objects belongs on an index or a reference (`referers`), not on `all(...).filter(...)`.
- The button shows the command's `<image>`, else a neutral icon (`Icons.TABLE_ROW_COMMAND`), and the command's label as tooltip.
- The columns stand in the order of the configuration, in front of the activation button, which is always the last column. The row commands are offered with `activation-button="false"` and without `<on-activate>` as well.
- The columns are no data: they are neither offered by the column selection nor [exported](#exporting-a-table-to-excel-export).
- When a command removes its row, the focus goes to the table, whose arrow keys continue among the remaining rows. After a question answered with "No", it is back on the button, and the table keeps its scroll position.
- A menu of commands opened from the row is what `<data-list>` offers with its own `<row-commands>`; a table offers one button per command.
- Demo in `com.top_logic.demo.react`: *Attributes → Table* (`attributes.view.xml`) counts an active object up (disabled with a reason for an inactive one) and resets the amount after a confirmation (hidden for an amount of zero).

## Grouping

A `<table>` buckets its rows by the value of a column: one collapsible header row per value, showing that value, how many rows it holds, and what every other column aggregates over them. The value runs on across the columns after the first one, as in a spreadsheet, up to the first column with an `<aggregate>` - so a column that aggregates keeps its place in the header row, and the columns in front of it give the value their room. A table grouped by several columns nests a level of header rows per column: the groups of the second column are formed within each group of the first one, and so on; each header is indented by its level, shows the value of its own column, the number of its rows and the aggregates over them, and collapses on its own - a collapsed group hides everything below it, and the groups within it keep whether they are expanded.

`<table group-by="status, assignee">` is the grouping a table *starts* with, a comma-separated list of column names, outermost level first; a single name groups by one column. The user regroups the table from a column header's context menu or from the column selection, and that choice - all its levels - is kept under the table's personalization key exactly like the sort order:

- The header menu of an ungrouped table offers "Group by this column". In a grouped table, a column the rows are not grouped by offers "Additionally group by this column", which adds it as the innermost level; a grouping column offers "Remove grouping by this column", which removes its level alone; "Remove grouping" removes all levels. The levels are not reordered: to group by another column first, remove the grouping and group anew.
- The column selection has a group toggle on each row of the dialog, applied together with the columns. It follows the same rules - grouping, adding the innermost level, removing the level of its column - and it also groups by a hidden column, which the header menu cannot offer. The toggle of every grouping column stays visible and pressed.

- **Not every column groups.** A column that is not `Column#groupable()` - one pinned to the end of the table, one of [content computed per row](#column-filters-kinds-of-filter-per-type) - offers no grouping in its header menu nor a toggle in the column selection; `TableView.group(GroupSpec)` naming it leaves the grouping as it is, and a `group-by` or a stored grouping naming it is dropped when the table is built. `DefaultColumn.Builder#groupable(boolean)` switches it off for a column of its own.
- **The model does the grouping** (`com.top_logic.table`): `TableView.group(GroupSpec)` sets `TableViewState.getGrouping()`, persists it and hands it to `RowSource.withGrouping`. `ListRowSource` filters, then sorts, then buckets — so a filter decides what a group holds and the sort decides the order *within* it — and emits a `GroupRow` (`RowKind.GROUP_HEADER`, `expandable()`, `depth()` its level, starting at 0) followed by the groups of the next level or, at the innermost level, by its members at `depth()` the number of grouping columns. A group is keyed by the `GroupKey` of the values of all levels down to its own, so the expansion state of a nested group survives collapsing the group above it. The groups of each level are ordered by that level's grouping column's own comparator (`Column#sort()`, a `null` group value last) — the `<comparator>` the column declares, else the one the type of its values derives; a grouping column that cannot sort keeps its groups in the order of the given rows — the order the first rows of the groups have in the row source's backing list, whatever the table is sorted by (`ListRowSource`, ranked before sorting); the sort then only orders the rows within each group. The direction of the group order of a level is that of its grouping column's own sort, else that of the sort of the first displayed column (the one showing the group values in the header rows of every level), else ascending: `DefaultTableView` derives this by putting the grouping columns in front of the order it hands to the row source, while `TableViewState.getSort()` keeps the user's sort. `DefaultTableView.cell(row, column)` renders the value of the header's own level in the first column and the column's `Aggregator` result in the others.
- **The group of the rows without a value.** Rows that have no value in the grouping column (nothing at all, or an empty collection of a column over several values, `Column.isNoValue`) form a group of their own, ordered after all others. Its header row does not show an empty cell but a text set apart from a value (`CellContent.Placeholder`, drawn as `tl-table__no-value`: secondary text color, not bold): "(empty)" by default (`com.top_logic.table.I18NConstants.EMPTY_GROUP`), or what the column declares as `empty-group-label` where the missing value means something to the user. The headless projection and the Excel export write the same text (`TableView#groupText`):

  ```xml
  <column attribute="assignee">
    <empty-group-label>
      <en>Not assigned</en>
      <de>Nicht zugewiesen</de>
    </empty-group-label>
  </column>
  ```

  `empty-group-label` is taken by `<column>` and `<computed-column>`; an embedded column keeps the label of the column it embeds (`ColumnSetup#emptyGroupLabel()`, applied as the column's `Column#emptyGroupLabel()`).
- **Groups of a value without an order of its own.** A column computing a text (a page's title) orders its groups alphabetically, and rows with the same text land in one group. Three ways to put the groups in the order the data has:
  - Group by the object, not its label: a `<computed-column>` whose `<value>` is the object (`` $row.get(`m:Section#page`) ``, shown by its label) instead of its title — objects with the same label stay apart. Such a column still orders by the label (`ColumnProviderService.label(Object)`), but its `<comparator>` compares the objects and can read their position (`` compare($left.get(`m:Page#position`), $right.get(`m:Page#position`)) ``).
  - Order the groups by a `<comparator>` that uses the inputs of the table: with `$pages` an input holding the ordered list, `<comparator>compare($pages.elementIndex($left), $pages.elementIndex($right))</comparator>` orders the groups by the position of their object in that list (TL-Script `elementIndex`).
  - `sortable="false"` on the grouping column keeps the groups in the order of the rows the table is given, whatever the user sorts it by — rows that `<rows>` sorts by the page's position come in groups by that position, and a sort by another column only orders the rows within each group.
- **The UI follows that representation**: `TableViewControl` pushes the group rows through the same `treeMode` / `treeDepth` / `expandable` / `expanded` state the tree table already uses, plus a `groupCount` present exactly on a group header, so collapsing a group *is* collapsing a node (`expand` command) and needs no second mechanism; the levels are indented like the levels of a tree. A table becomes `treeMode` while it is grouped, whatever it was built as. The state `grouping` lists the grouping columns, outermost first, and the `group` command (`GroupArguments`) takes the whole resulting list as its argument `columns`, also from the column selection.
- **A group header stands for no object**: the gesture that would select it (a click, or `Enter`) collapses or expands it instead, the selection channel never receives a group, and range selection, select-all and keyboard navigation only ever collect `RowKind.DATA` rows. Changing the grouping clears the selection, since the rows it named are gone.
- Grouping is offered for the columns the user may choose at all (the `columnOptions()`, i.e. the selectable ones): an action column carries the row itself and would yield one group per row. A tree table (`TableViewControl` built in `treeMode` over a `TreeRowSource`) offers no grouping at all: its rows are structured by their nodes already.
- **Many presets.** Presets that do not fit in one line move behind a "+ n more" chip. The active preset always stays visible. A user's own presets can be removed from that menu (Delete or Backspace on the entry). The footer names the active preset, or the number of active filters when none matches.
- Demo: *Object list* (`tickets.view.xml`) groups its first ticket list by status and leaves the second flat; *Attributes → Table* starts ungrouped and is grouped from the header menu.

## Row and cell roles: marking rows and cells by their data

`row-role` tints each row in a color role computed from the row's object — the way to show the failed jobs of a list in the error color or mark the overdue tickets. It is the same property on `<table>`, `<tree-table>` and `<attribute-table>`:

```xml
<table group-by="status" observed-types="demo.tickets:Ticket">
	<inputs>
		<input channel="state"/>
	</inputs>
	<rows>… $state …</rows>
	<row-role>$row.get(`demo.tickets:Ticket#status`) == `demo.tickets:TicketStatus#inProgress` ? 'info' : null</row-role>
</table>

<attribute-table attribute="parts"
	row-role="$row.get(`demo.react:DemoPart#amount`) > 100 ? 'warning' : null"
/>
```

- **Variables as in every column script**: the row object as `$row` (or the `row-as` name of the table), and the values of the `<table>`'s or `<tree-table>`'s `<inputs>` by their names. An `<attribute-table>` has no inputs, so there the row object is the only variable.
- **The result names a role** (`ValueColor`, `com.top_logic.model.annotate.ui`): `error`, `warning`, `success` and `info` mark a state, `brand` sets a row apart, `neutral` names the role without a tint, `category-1` to `category-8` tell rows apart whose meaning the application defines (a project, a division). A classifier of an enumeration names the role of its `<color role="…"/>` annotation (`TLColor`, see [coloring a value in a model configuration](doc:view-layer/theme-tokens#coloring-a-value-in-a-model-configuration)), so ``$row.get(`…#status`)`` tints a row in the role of its status; a classifier without one names none. `null` or an empty string gives the row none. Any other text is an error naming the value and the valid names (`AbstractColumnDeclaration.valueColor(Object)`, `I18NConstants.ERROR_UNKNOWN_COLOR_ROLE__VALUE_ROLES`), so a misspelled role does not leave the row uncolored without notice. A `ValueColor` handed to the script by a Java function is taken as it is.
- **The design system draws the role**: the client puts it on the row as `data-tl-role` and tints the row with the subtle background of that role, frozen and pinned cells included. A selected row shows its selection instead. A cell with a role of its own is drawn in its own role.
- **Only data rows get a role**: a group header and an aggregate row stand for no object and carry none.
- **The role follows the row's data**: it is evaluated whenever the control pushes a row to the client, so it is computed again with every push of the rows — after a change of an object of the `observed-types`, after an input channel changed, and when an `<attribute-table>`, a row-editing `<table>` or a row-editing `<tree-table>` switches between view and edit mode (on save, say) or a row is added or removed.
- **A single cell is tinted by its column's `cell-role`**, an expression over the row (`$row`, or the `row-as` name) and the cell value (`$value`, or the column's `value-as` name), seeing the inputs of the column or, for a column without inputs of its own, those of the table. Its result names a role as the row role does, and tints the cell alone. It is evaluated when the cell is built, together with its tooltip — when the row is pushed for the first time and whenever its cells are built again (after a change of an observed object or of an input the script sees) - and, in a row being edited, with every value entered in the row, see below. A cell the user may not read and the header row of a group get none. It works in `<table>`, `<tree-table>` and `<attribute-table>` alike:

  ```xml
  <column attribute="dueDate" cell-role="$value != null &amp;&amp; $value &lt; today() ? 'error' : null"/>
  ```
- **The CSS classes beside them are the application's own hook**: `row-class` and a column's `cell-class` take the same variables and put a CSS class on the row or the cell: `null` or an empty string none, a list all of its members (joined with spaces), any other value its text — the conversion the classic table's `RowClassProviderByExpression` applies, `ToCssClass`. The theme gives no class a meaning; the application styles its classes in its own stylesheet. A class is evaluated exactly when the role next to it is.
- **A column decides itself which control shows its values**: an `<input-control>` among the `<annotations>` of a `<column>` takes the place of the one at the attribute or its type, in the cells of an attribute and of a computed column alike, whether displayed or edited in the row. A column of texts written by others names their invisible characters this way:

  ```xml
  <column attribute="title">
    <annotations>
      <input-control>
        <impl class="com.top_logic.layout.view.form.TextInputControlProvider" mark-invisible="true"/>
      </input-control>
    </annotations>
  </column>
  ```
- **The class the model annotates to an attribute is on the cells of its column**: a `<css-class>` annotation (`TLCssClass`) of the attribute a `<column attribute="…">` shows - of the attribute itself, of the attribute it overrides, or of the type of its values; a `<css-class>` among the column's own `<annotations>` takes its place - puts its static class (`value`) on every cell of the column and the class its algorithm (`dynamic-css-class`, a `CssClassProvider` such as `<cell-class-by-expression>`) computes for the row object and the value of the cell. A cell carries all of them, in this order: the static class, the computed class, the class of the column's `cell-class`. A column the table derives for an attribute and a column of `<embedded-columns>` carry them as a declared one does - the algorithm of an embedded column is handed the embedded object. A form field of the same attribute carries the same classes, see [the CSS class of a field](doc:view-layer/forms#the-css-class-of-a-field).

  ```xml
  <property name="amount" type="tl.core:Double">
    <annotations>
      <css-class value="tlDemoNumber">
        <cell-class-by-expression css-classes="value -> $value > 50 ? 'tlDemoAmountHigh' : null"/>
      </css-class>
    </annotations>
  </property>
  ```

- **In a row being edited, the classes and the roles of the cells follow the values as they are entered**: a value entered in a cell of a row-editing `<table>`, `<tree-table>` or `<attribute-table>` computes the classes (annotation and `cell-class`) and the roles (`cell-role`) of all cells of that row again, from the values the row is edited to, before anything is saved - so a class computed from another cell of the row follows as well. The inputs of the row stay the controls they are, with their focus and what is being typed (`TableViewControl#refreshCellStyling(Collection)`, called by `RowSetTableControl` in place of building the cells of the row again).
- **The Java seam** (`com.top_logic.table`): `TableView#rowColor(Row)` and `TableView#cellColor(Row, String)` answer the role of a row and of one cell, `TableView#rowCssClass(Row)` and `TableView#cellCssClass(Row, String)` their classes; `TableViewControl` sends all of them, and the client puts them on the row and cell elements. `DefaultTableView#setRowColor(Function)` and `#setRowCssClass(Function)` install a function over the row object (applied to data rows only), and a column's per-cell role and class are `Column#color(row)` and `Column#cssClass(row)`, set with `DefaultColumn.Builder#color(Function)` and `#css(Function)`. `RowRoleConfig` and `RowClassConfig` are the configuration mixins the three elements extend; `RowFunction` compiles each function once per element (`RowFunction.rowRole`, `RowFunction.rowClass`) and binds it to the input channels of each table built — `TableElement` and `TreeTableElement` install them on their `DefaultTableView` (`AbstractTableElement.createTable`), the row-editing `<table row-edit="…">` and `<tree-table row-edit="…">` and the `<attribute-table>` through `RowSetTableControl#setRowColor(Function)` and `#setRowCssClass(Function)`, which apply them to every table it (re-)builds on an edit-mode switch. A column's `cell-role` and `cell-class` are compiled by `AbstractColumnDeclaration` (by `DynamicColumns` as `DynamicColumnSet#cellRole(Object)` and `#cellClass(Object)`), handed on as `ColumnSetup#cellRole()` and `#cellClass()`, and `ColumnSetup#buildColumn()` puts them on the built column as its `Column#color(row)` - the role the column has itself where the script computes none - and its `Column#cssClass(row)`, joined with any class the column has itself. The class of the attribute's `<css-class>` annotation is part of `ColumnSetup#cellClass()`: `AbstractColumnDeclaration` puts the function `AnnotationCssClassProvider.forAttribute(…)` answers for the attribute of the column in front of the one of its `cell-class` (`AnnotationCssClassProvider.join`).
- Demos in `com.top_logic.demo.react`: *Object list* (`tickets.view.xml`) tints the tickets in progress of its Open list; *Attributes* (`attributes.view.xml`) marks the parts of an object with an amount above 100 in its *Parts* composition table.

## Displaying a cell or a node: `display` and `nodeContent`

A cell of a column shows its value as the type of the value derives: a text, a date, an object by its icon and label linking to where the application shows it. A `<display>` on the column replaces that with a `ReactControlProvider` (`com.top_logic.layout.react.controlprovider`) - the same contract a `<tree>` shows its nodes with in `<nodeContent>`. So one display serves a table column and a tree node alike:

- `MetaResourceControlProvider` shows an object by its icon and label as its type registers them (`MetaResourceProvider`), with the switches `image`, `label` and `link`. It is the display of a tree node by default (`TreeElement.NodeDisplay`, with `link="false"`: a click on a node selects it).
- **`ResourceDisplayByExpression`** (`com.top_logic.layout.view.element`) computes the parts itself: `label`, `icon`, `role`, `css-class` and `tooltip` are TL-Script expressions over the displayed object `$value` (renamed by the `value-as` of the column holding it). Every part it does not compute is the object's own, so a display computing just the label keeps the icon of the type and the color its model gives the object. A `label`, `icon` or `role` computed as nothing is the object's own too. The `role` names a color role as a [row role](#row-and-cell-roles-marking-rows-and-cells-by-their-data) does and draws the value as a pill of that role (`ResourceDisplayByExpression` is the `ValueColorProvider` of its `ReactResourceCellControl`); without one, the value keeps the color its model gives it (`AnnotationValueColorProvider`). A `css-class` (converted as a [row class](#row-and-cell-roles-marking-rows-and-cells-by-their-data), a hook for the application's own stylesheet) or a `tooltip` (a text or an internationalized text) computed as nothing is none. An `icon` is an icon value (`tl.core:Icon`), the text of an icon resource (`"css:fas fa-car-side"`) or image data (`tl.core:Binary` with an image content type, at most 32 KB); any other result is no icon (`ThemeImage.fromValue`). `image` (default `true`) shows the icon, `link` (default `false`) lets the display lead to the place the application shows the object at. A display gets no channels, so its expressions see no inputs.

```xml
<computed-column name="device" value="$row">
	<display class="com.top_logic.layout.view.element.ResourceDisplayByExpression"
		label="$value.get(`my:Device#name`) + ' (' + $value.get(`my:Device#address`) + ')'"
		icon="$value.get(`my:Device#icon`)"
		role="$value.get(`my:Device#active`) ? null : 'warning'"
	/>
</computed-column>

<tree root="…" children="…">
	<nodeContent class="com.top_logic.layout.view.element.ResourceDisplayByExpression"
		label="$value.get(`my:Device#name`) + ' (' + $value.get(`my:Device#address`) + ')'"
	/>
</tree>
```

- **`LinkDisplay`** (`com.top_logic.layout.view.element`) shows a value holding an address as a link opening it. `kind` says what the address is: `url` (the default) opens it as it is, `email` writes an e-mail to it (`mailto:`), `tel` calls it (`tel:`). Unset, the value is the address and the link shows it as it is written; `href` computes the address and `label` the shown text from the displayed value `$value`, `tooltip` a tooltip (a text or an internationalized text, nothing for none). `new-window` (default `true`) opens a web address in a browser window (or tab) of its own. A value without an address - an empty one, or an address of a scheme that runs script (`javascript:`, `vbscript:`, `data:`) - is shown without a link. The search of the table finds the cell by the text the link shows, the computed `label` where there is one.

```xml
<column attribute="contactEmail">
	<display class="com.top_logic.layout.view.element.LinkDisplay" kind="email"/>
</column>

<computed-column name="webSearch" value="$row">
	<label><en>Web search</en><de>Websuche</de></label>
	<display class="com.top_logic.layout.view.element.LinkDisplay"
		href="'https://www.google.com/search?q=' + regex(' ').regexReplace($value.get(`my:Device#name`), '+')"
		label="$value.get(`my:Device#name`)"
	/>
</computed-column>
```

- **An attribute that is an address needs no display.** A column of an attribute whose input control is a text field for addresses - one of the types `tl.util:URL`, `tl.util:EMail` and `tl.util:Phone`, or a string attribute annotated with `<input-control><impl class="com.top_logic.layout.view.form.TextInputControlProvider" input-type="URL"/></input-control>` - shows its value as a link already, since a read-only cell is displayed by the control of its field (`FieldControlService.createDisplayControl` honours the `TLInputControl` annotation). A command opening an address computed from the selection, instead of a link in a cell, is the action [`<open-url>`](doc:view-layer/commands#opening-a-web-address-open-url).
- Demo: *Attributes → Table* (`views/attributes.view.xml` in `com.top_logic.demo.react`) - the columns *Homepage* (a string annotated as a web address, no display), *Contact e-mail* (a plain string shown by `LinkDisplay kind="email"`) and *Web search* (a link computed from the row's name), and the toolbar command *Open homepage* (`<open-url>`); the objects *Link demo 1* and *Link demo 2* carry addresses, and *Generate samples* creates further ones.
- **Only a value is displayed this way.** An empty cell, a cell the user may not read and a cell being edited keep the display of the type. The header row of a group formed by the column and the column's `<aggregate>` show their value through the display as well. A value that does not fit the `type` of the column is given to the display as well, see [values that do not fit the type](#values-that-do-not-fit-the-type).
- **Several values are displayed one by one.** A cell holding a collection - a multi-valued column, an embedded column collecting the values of several objects - shows each value through the display, arranged as the read-only `ReactValueListControl` arranges the values of any multi-valued field; the search text joins the labels of the values with the separator of every multi-valued cell (`ColumnProviderService.VALUE_SEPARATOR`).
- **Row-editing tables render read-only cells as every table does.** A cell of a row-editing `<table>` or `<tree-table>` or an `<attribute-table>` that is not being edited is the content the column built from its `ColumnSetup` renders (`RowSetTableControl.EditAwareColumn` delegates to it, the edit falling back to it through `CellContentReactAdapter`), so its display, its tooltip and its cell class are the same as in a plain table.
- **A read-only cell shows the other rows as edited.** While the table is edited, a read-only cell of a row-editing table is built in a `TracingScope` over the overlays of the form (`RowSetTableControl#renderAsEdited`): an object it shows that is edited in the same form - a part listed in the cell of its container, both being rows of the table - is read from its buffer, so the cell shows the pending changes before the form is saved. The attribute values the cell read are recorded, and a change of one of them through the cell of another row (`RowSetEditSession.Listener#onRowValueChanged`) builds the cells of the rows depending on it again, once the interaction has completed (`DeliveryScope#afterInteraction`), so the input the value was entered in already holds it when the rows are pushed; the cells of rows being edited keep their inputs.
- **An edited container shows its parts as edited.** A part that is a row of the same table keeps one buffer: the composition cell of its container, when that row is edited, lists the part through the buffer of the part's row (`EditLevel#current(TLObject)`, read by `DialogCellModel`), the dialog of the parts edits on top of that buffer, and OK writes its changes into it. The row of the part then reads its cells again and is built anew, together with the rows built from the changed values (`EditLevel.Listener#onBufferChanged`, `RowSetEditSession.Listener#onRowChanged`).
- **The tooltip, the cell role and the cell class of the column stay**: a column's `<tooltip>` wraps what the display shows, its `cell-role` and `cell-class` mark the cell around it, beside the class the display puts on its own control.
- **Search**: a display that is a `LabelProvider` - `ResourceDisplayByExpression` and `LinkDisplay` are - gives the free-text search of the table the text it finds the cell by, so the search finds what the cell shows (`Column#searchText`). Other displays leave the search on the text of the type.
- **Filter, sort and export follow the label in a column of objects.** In a label column - one over objects, values of no known type or several values in a cell (`ColumnProviderService#isLabelColumn`) - the label of such a display is also the text the column's text filter matches, the order it sorts in without a `comparator` (`ColumnSetup#text()`), and the text an export writes; for a cell holding several values the export is given the labels one by one and joins them like those of every other column, with `; `. What the column shows is what is filtered, sorted and exported: a column showing an object by its code, `value="$row"` with a `label` computing the code, filters and sorts by the code and exports it. A declared `comparator` sorts as it says; a declared `<filter>` matching a text (e.g. `RegexpOptionsFilter`) matches the label, a `ScriptedFilter` decides by its script; a declared `export-renderer` is given the value. A column of typed values - numbers, dates, truth values, texts, classifiers - keeps sorting and filtering by its type, whatever its display shows.
- **The display follows its object**: `ResourceDisplayByExpression` renders a `ReactResourceCellControl`, which observes the displayed object and resolves label, icon, class and tooltip again when it changes, taking back a class or an icon the object no longer has. `LinkDisplay` likewise computes address, text and tooltip again when the object it shows changes.
- The display is a record component of `ColumnSetup` (`ColumnSetup#display()`), applied by `ColumnSetup#buildColumn()` as a `DelegatingColumn` rendering a data cell as a `CellContent.Raw` around a `CellControlFactory` - before the tooltip, which `CellContent.withTooltip` puts on that content. An embedded column keeps the display of the column it embeds.

## Units of numbers in cells

A column of a number attribute with a [`<unit>` annotation](doc:view-layer/forms#the-unit-and-the-format-of-a-number) writes the unit after the value of each cell, in the number format of the attribute: `120 min`. A unit computed by a function of the object is computed for each row, so two rows of one column may show `2,5 kg` and `750 g`.

- **The object owning the value.** The function is called with the row for a column of an attribute of the row, and with the referenced object for a column showing what an object referenced by the row holds (an embedded column, `ColumnType#reachedOver`). A cell collecting the values of several objects, and a value shown without a row - the header row of a group formed by the column - have no single owner: a function is not called there, a constant unit is still written.
- **Search.** The free-text search examines the text the cell shows, unit included (`ColumnProviderService.cellText`), so a search for `kg` finds the rows weighed in kilograms.
- **Filter and sort.** The range filter of the column compares numbers: its bounds are typed as numbers, without the unit, and the cells are sorted by their values. No value is converted between units, so rows with different units are compared by their bare numbers.
- A column with a scripted filter (`ScriptedFilter`) shows and searches its cells the same way.

Demo: *Attributes → Table* (`views/attributes.view.xml` in `com.top_logic.demo.react`) - the columns *Processing time* (a constant unit with the format `0.###`) and *Weight* (the unit of each row read from its attribute *Unit of the weight*).

## Editing rows: in a form or row by row

A `<table row-edit="...">` or `<tree-table row-edit="...">` edits the cells of its rows: `SELECTED` the selected row, `ALL` every row. Where the table stands decides how the edits are saved; there is no option of its own for it.

A cell of an attribute [with a fallback](doc:view-layer/forms#fields-with-a-fallback) shows the inherited value in its empty input as the field of a form does. The value is computed over the values entered in the row and follows them: entering another value in the cell of the fallback attribute changes it at once. A mandatory attribute that inherits a value needs none of its own for the row to be saved.

### In a form: saved with the form

Inside a `<form>`, the rows are editable while the form is in edit mode. The edits are buffered on the rows and saved together with the form, in its transaction; Cancel drops them. The form locks as its `<lockHandler>` says (see [locking the edited object](doc:view-layer/forms#locking-the-edited-object)): by default the object of the form, not the rows. A form that edits the rows of its object locks them as well with a lock strategy computing them from the object (`ConfiguredLockHandler` with a `LockStrategyByExpression`, `<tokens objects="...">`):

```xml
<form input="scope">
	<lockHandler class="com.top_logic.base.locking.handler.ConfiguredLockHandler">
		<local kind="exclusive" aspect="values"/>
		<tokens kind="exclusive" aspect="values" objects="scope -> $scope.get(`my:Scope#items`)"/>
	</lockHandler>
	<table rows="$scope.get(`my:Scope#items`)" row-edit="SELECTED" types="my:Item"/>
</form>
```

Edit of the form puts the cursor into its first input field. Where that field lies in the table - a form showing nothing but the table, or the table before its other fields - the first editor of the selected row takes the focus, also under `row-edit="ALL"`, where every row shows editors; without a selected row, the first editor shown. A field in front of the table keeps the focus, and an `<edit-action>` of the form names another element (see [forms](doc:view-layer/forms#saving-with-an-action-chain)).

**Tab goes on over the end of a row.** Under `row-edit="SELECTED"`, Tab behind the last control of a row selects the next row and goes to its first editor, Shift+Tab in front of the first control selects the row before and goes to its last control. A row that shows no editors when it is selected - another user holds the lock, or `row-editable` refuses it - has the focus on its buttons, or is passed if it has none. In every other table, Tab leaves the selection alone and goes to the next control in the rows, also to one in a row that has to be scrolled into view first. Behind the last row, Tab leaves the table.

The aspect `values` is the one the default lock strategy uses for editing an object, so this form and a form editing one of the items on its own - beside the table, or in another session - exclude each other.

### Without a form: row by row

A table that is in no form edits its rows itself, each row as an edit of its own (`RowByRowEdit`, `RowSetTableControl.forTable(...)`, the owner of its session `RowSetOwner.ofTable(...)`). Several users edit different rows of the same table at the same time:

```xml
<table rows="all(`my:Item`)" types="my:Item" observed-types="my:Item"
	row-edit="SELECTED" create-type="my:Item" on-remove="DELETE" selection-mode="multi">
	<columns>
		<column attribute="name"/>
		<column attribute="dueDate"/>
	</columns>
</table>
```

- **Entering a row only checks.** Selecting a row (under `ALL`: moving the focus into a cell of the row, which selects it) asks whether someone else holds a lock standing in the way of editing it (`TokenService#getConflictingLock(Collection)` over the tokens `LockHandler#createLock(Object)` builds without acquiring them). If so, the row is shown read-only, and the user is told in passing who holds the lock - as far as `report-lock-owner-details` of the `TokenService` reports it. Selecting a row locks nothing. The message for a lock of the user's own says that they are editing the object somewhere else.
- **Locks of other editors in the session.** While the table is displayed, a selected row becomes read-only as soon as another editor in a window of the same session - a form on the same object, say - locks its object, and is editable again when the lock is released (`TokenService#addLockListener(LockListener)`). The lock of another session is noticed when the user clicks the row, also the one selected already, or makes the first input in it.
- **The first input locks.** The first value entered in a row - in a cell, or by OK of the dialog of a composition column or of an attribute with an attribute view - locks the object of the row through the `<lockHandler>` of the table, configured like that of a form. A further input renews the lock (`LockHandler#updateLock()`). When someone else has locked the row since it was entered, the input is discarded, the row shows the stored values and becomes read-only, and the user is told once that the value was not saved, with the holder of the lock. A new row is not locked: nobody else sees it.
- **Leaving the row saves it.** Selecting another row, `Enter` in an editor of the row, and the command *Save row* save the row in a transaction of its own, after checking its values and the right to write them (`RowSetEditSession#saveRow(TLObject, WithCommitMessage)`), and release its lock. A row with errors is not left: the save is refused with its errors, the focus goes to the first cell with an error, and the row keeps its changes and its lock. Moving the focus out of the table saves nothing; the row keeps its changes until it is left, saved or discarded.
- **Discarding.** `Escape` in an editor of the row and the command *Discard row* drop the changes of the row and release its lock.
- **Losing the right to write.** The rights and the [approval rules](doc:view-layer/access-control#approval-rules-commandapprovalservice) are checked again after every commit. When the edited row may not be written any longer, its input is discarded, the row shows the stored values read-only, its lock is released, and the user is told what was discarded and why, see [attributes in forms and tables](doc:view-layer/access-control#attributes-in-forms-and-tables).
- **The commands.** *Save row* and *Discard row* are executable while a row holds unsaved changes or is new. A table that offers neither rows nor *Add* - without the object its rows belong to, say - shows none of the three. They stand next to *Add* and *Delete selected*: a frameless table contributes them to the enclosing command scope, a framed table shows them in its toolbar. Apart from its delete button, a row carries no buttons.
- **Adding a row.** *Add* (with `create-type`) adds a row that is edited right away; its object is created when the row is saved, [in the object](#creating-rows-in-an-object-create-container-and-create-reference) the table names for its new rows. *Discard row* and `Escape` drop it without creating anything, and the rows selected before are selected again. A new row counts as unsaved input only once the user has entered something in it; a copied row does from the start.
- **Deleting rows** (`on-remove="DELETE"`): the delete button of a row and *Delete selected* ask first - except for a new row nothing was entered in -, then check the `Delete` right on the rows, lock them and delete them at once, in a transaction of their own; a row the user may not delete has no delete button, as in a form. A row whose object must not be deleted - a constraint of the annotation `<delete-constraints>` of its type forbids it, or its `TLObject#tDeleteVeto()` - has a disabled button with the reason as tooltip, and *Delete selected* is disabled with this reason, naming the row if several are selected (without a selection, it says that there is none); both decide again after every commit, by the stored values and not by what is entered in the row (`RowByRowEdit#deleteVeto(Object)`). A row someone else edits is not deleted: the deletion is refused with the holder of the lock, before the question; of several rows, the message names the locked one.
- **Composition columns.** A column over a composition of the row opens the parts in a dialog, as in a form; OK writes the parts into the row, which is an input in the row, and they are stored when the row is saved.
- **Columns of an attribute with an attribute view.** A column over an attribute annotated with `<attribute-view view="..."/>` (`TLAttributeView`) shows a preview of the value and opens the view in a dialog (`AttributeViewEditing`), sized by the `width` and `height` of the annotation. The view is built in a `FormControl` over the buffer of the row that edits on a level of its own on top of the level of the row (`FormControl#setParentLevel(EditLevel)`); its composition tables buffer their rows on that level (`RowSetOwner#level()`). OK validates the form and transfers its level into the buffer of the row (`EditLevel#commit(TLObjectOverlay, Collection)`), which is an input in the row in every row-editing table, with or without form; Cancel drops the level. The fields of an object a reference of the row points to (`<object-fields>` in the view) edit that object on the level of the dialog as well: OK transfers its changes into a buffer of the level of the row, which the table stores with the row - with the form, or when the row is saved on its own (`FormParticipant#levelBuffers()`, `EditLevel.Listener#onBufferAdded`, `RowSetEditSession#rowEditing(TLObject)`). Where the attribute cannot be changed, and in a table that only displays its rows, the dialog shows the view in view mode. A composition with an attribute view opens its view, not the generic table of its parts. The annotation and the view are described in [the view of an attribute](doc:view-layer/forms#the-view-of-an-attribute-attribute-view).
- **The rows follow the model and the inputs.** After a save, a discard or a deletion, and when the model or an input of the table changes, the table reads its rows anew (`RowArrangement#followModel(Display)`). A change of the model waits until no row is edited, so a row being edited stays as it is. A change of an input asks about the row first, see the last point.
- **A row deleted elsewhere.** When a script or another session deletes the object of a row, the row leaves the table and the other selected rows stay selected. Unsaved input in the row is discarded, as there is nothing left to save: its lock is released, no container asks about it, and the user is told once that the input is lost. So is input typed into the row before the table has noticed the deletion. In a form, the deleted rows take no part in the save, the other rows are saved, and the user is told once per save when input was lost with the deleted rows (`RowSetOwner#inputLost()`). The same holds for a part changed in the dialog of a composition column and for an object edited in the dialog of an attribute view: when it is deleted before the row is saved, the other changes of the row are saved.
- **The focus stays where the user works.** After a save or a discard by `Enter`, `Escape` or the commands, the focus is back in the editor of the row; after leaving a row, in the row selected; after *Add*, in the first editor of the new row, so typing enters its first value (`TableViewControl#focusRow(Object, boolean, String)`).
- **Unsaved changes are asked.** A row with unsaved input blocks the write of every channel the rows depend on - the `inputs` of the table and its `create-container` - as a form blocks the write of its input (`RowByRowEdit#addInput(ViewChannel)`): selecting another object in the list on the left, or going back to it on a phone, asks whether to save or discard the row. If the row cannot be saved, the channel keeps its value and the errors are shown at the row. A new row nothing was entered in is dropped without a question. The `selection` channel of the table is excepted: selecting another row saves the row, whether the user does it in the table or a command writes the channel. If the row cannot be saved, the write of the command fails with the reason and the channel keeps its value (`RowByRowEdit#setSelection(ViewChannel, Predicate)`). A container hiding the table - a tab switched, a view left - asks to save or discard a row with unsaved changes first, like a form does ([unsaved changes](doc:view-layer/forms#unsaved-changes-are-asked-before-a-channel-write-transitively)); either answer releases the lock.

Demo in `com.top_logic.demo.react`: *Table columns*, tab *Edited row by row* (`demo/table-columns.view.xml`).

### The selection of a table editing its rows

The `selection` channel of a table with `row-edit` holds the stored objects of the selected rows - in a form and without one, in view mode and in edit mode, for a `<table>` and a `<tree-table>` (`RowChannelObjects`):

- **A display on the channel shows the stored values.** A detail or a chart bound to the selection does not see the unsaved input of the row; it follows the save.
- **A new row is not on the channel until it is saved.** The table selects and edits the row, but there is no object yet that a display or a command could work with: the channel is `null` while only the new row is selected, and names the other rows of a multiple selection. Once the row is saved, the channel holds its stored object; discarding the row leaves the channel without it.
- **A removed row leaves the channel at once**, before the form is saved: the channel names what is left of the selection, or is `null`; in a tree the row above takes over the selection. Cancelling the form brings the row back, but does not select it again.
- **A stored object written to the channel selects its row**, whether the row is being edited or not, and clearing the channel clears the selection.

**The table is the only editor of its objects.** Commands, dialogs and read-only displays hang on the selection of a table that edits its rows. An editable form on the same selection is a second editor of the same object, and the two lock each other out. For a list on the left and a form on the right, leave `row-edit` out: the table is read-only and the form edits the selected object.

## The commit message of an edited row

A table saving its rows itself, [row by row](#without-a-form-row-by-row), commits each row with the message "Updated object: {0}", filled with the label of the row. `<commitMessage>` on the `<table>` or `<tree-table>` replaces it with a message of the application:

```xml
<table rows="all(`my:Item`)" types="my:Item" observed-types="my:Item" row-edit="SELECTED">
	<commitMessage>
		<en>Item changed: {0}</en>
		<de>Position geändert: {0}</de>
	</commitMessage>
	...
</table>
```

The message applies to storing the values of a changed or new row, and to a value entered in a table with `edit-in-place="true"`. Each of these commits holds the changes of a single row - with the parts edited in its dialogs - and `{0}` names that row: by the label it has before the change, a new row by the values entered.

Inside a `<form>`, the rows are stored in the transaction of the form, whose `<commitMessage>` applies to all changes (see [the commit message of a form](doc:view-layer/forms#the-commit-message-of-a-form)). Deleting rows is committed with a message of its own, which tells the number of deleted rows.

## The table of an attribute: `<attribute-table>`

`<attribute-table attribute="…">` shows the values of a reference of the form object as the rows of a table and edits them with the form (`AttributeTableElement`, `RowSetTableControl` over an `AttributeRowSetBinding`). The same table stands in place of the `<field>` of a composition and of a reference displayed as table (`<reference-display value="table"/>` at the reference or its type, `display="table"` at the `SelectControlProvider` of the field, see [a reference as table](doc:view-layer/forms#display-variants-of-input-fields)).

```xml
<attribute-table attribute="workSequence">
	<columns>
		<column attribute="name"/>
		<column attribute="priority"/>
	</columns>
</attribute-table>
```

- **A composition creates its rows, any other reference chooses them** (`RowSetBinding#getAddMode()`). The rows of a composition are its parts: their cells are edited while the form is edited (as `row-edit="ALL"`), *Add* creates a part of the type of the reference ([the create type](#adding-rows-the-create-type-of-a-row-editing-table)), and a removed part is deleted when the form is saved. The rows of an ordinary reference are objects existing on their own: their cells are displayed read-only and carry no mandatory mark, *Add* is a button opening the options of the reference - the ones its select field offers, without the objects that are rows already - where a plain click adds one object and closes the list and marking adds several ([taking several options at once](doc:view-layer/forms#display-variants-of-input-fields)), and *Add* is hidden as soon as the reference takes no further value (`RowSetEditSession#offersChoice()`).
- **Delete or remove** (`RowSetBinding#getRemoveMode()`): the button of a part of a composition is *Delete*, the save deletes the part; the button of a row of an ordinary reference is *Remove* (*Remove selected* for the selected rows), the save takes the object out of the reference and keeps it. Both are applied with the form and dropped by Cancel, see [removing rows](#removing-rows-per-row-and-the-selected-rows-at-once).
- **All editors of an attribute edit one value.** A field and a table of the same attribute in one form, or two tables of it, edit the same editing buffer of the form object on the edit level of the form: a row added, removed or moved in one of them shows in the others at once, a table shown later in the edit starts with the rows as edited, the value is stored once with the form and Cancel restores it in all of them (`RowSetEditSession#followOwnerRows()`).
- **Title bar and height.** The table is framed: a title bar with the label of the attribute (or the `label` of the element), the commands of its toolbar and the explanation of the attribute as an info icon. Where the commands do not fit beside the title, they give way as in the title bar of a panel: they show their icons only, then move into an overflow menu. The tooltip of a disabled command gives the reason. It is as high as its rows (`TableViewControl#setNaturalHeight(boolean)`), in view and in edit mode, instead of filling the space of its container.
- **The columns.** Without `<columns>`, the table shows the properties the reference names in its `<main-properties>` annotation, else the default columns of the type of its values (`ColumnDeclarations#defaultColumns(TLStructuredTypePart, TLStructuredType)`).
- **Offered columns.** With and without `<columns>`, the column selection offers every attribute of the type of the rows that is not hidden and no column covers, and the type of the row where the values can be of more than one concrete type, hidden until the user shows them ([default and offered columns](#column-declarations)). Shown, such a column is edited while the form is edited like a declared one, as far as the model and the rights of the user allow; in the table of an ordinary reference it is read-only like every column there. The application sets this per column with the properties `<column>` has anyway, and for the whole table with `offer-columns="false"`, which leaves the declared columns only:

  | The application wants the attribute | Declaration |
  |---|---|
  | offered, but not editable | `<column attribute="price" visible="false" readonly="true"/>` |
  | neither shown nor offered | `<column attribute="internalNote" exists-if="false"/>` |
  | shown and not editable | `<column attribute="price" readonly="true"/>` |

  An attribute with the visibility `hidden` in the model is neither shown nor offered in any table.
- **The user's arrangement is kept.** The columns the user shows, hides, moves or resizes, the sort and the grouping are stored for the user as those of a `<table>` are (`PersonalConfigViewStateStore`), under the `personalization-key` of the element when it has one, else under a key built from the qualified name of the attribute and the names of the declared columns (`AttributeTableElement#tableIds(String, List)`). The arrangement stays the same in view and in edit mode, after Save and Cancel and in a new display of the form. The tables of two attributes keep theirs apart; the table an attribute is shown in as its `<field>` and an `<attribute-table>` of the attribute without `<columns>` are one table to the user, also in the dialog editing the parts of a composition.
- **The order of the rows.** The rows of an `ordered` reference stand in their stored order. The rows of any other reference start sorted by the `<sort-columns>` annotation of the reference, else of the type of its values (`TLSortColumns`) - a sort column the table does not show is offered in the column selection, hidden -, without one by their labels; while the form is edited, every row keeps its place and an added row follows at the end. The user's sort goes before this order, and "Remove sorting by this column" in the menu of a sorted heading takes a column out of it again ([sorting](#column-declarations)). `<sort-columns>` at an ordered reference is not applied: its order is the one the user gives it.
- **Reordering an ordered reference.** While the form is edited, the rows of an `ordered` reference - a composition or not - are dragged into another order within the table, or moved with Alt + Up / Down from the cursor row ([moving a row by the keyboard](#drag-and-drop-of-table-rows)). The new order is a change of the value like an added row: a field of the same attribute follows it, Save stores it, Cancel restores the stored one (`RowSetEditSession#moveRows(Collection, TLObject)`). While the table is sorted or grouped by a column, it does not show the order of the rows and refuses the move with a message saying so; removing the sort makes it possible again. The rows of a reference that is not ordered cannot be moved.
- **Copying a row.** While the form is edited, every row of a composition carries *Copy* next to *Delete* (`RowSetTableControl#COLUMN_COPY`). The copy is a new row holding the values of the row as they stand in the edit, the ones entered and not yet saved included; the parts of the row - its own compositions, at any depth - are copied as new objects of their own, a reference of the row points to the same object in the copy. In an `ordered` composition the copy stands directly below the row it was copied from, otherwise at the end; it is selected, and saved and cancelled with the form like a row added with *Add*. *Copy* is offered where a row of the type of the row may be added: not in a single-valued composition, not for a type the user may not create (`RowSetEditSession#offersCopy(TLObject)`, `RowSetEditSession#copyRow(TLObject)`). The rows of an ordinary reference, which are chosen, are not copied. The button shows the theme icon `com.top_logic.layout.view.form.Icons.ATTRIBUTE_TABLE_COPY`.
- **The commands of a composition by its annotation.** `<row-object>` at the composition (`TLRowObject`) switches commands of the table off: `creatable="false"` *Add*, `deletable="false"` *Delete* and *Delete selected*, `sortable="false"` reordering by drag and by Alt + Up / Down, `copyable="false"` *Copy*. The others stay. All of them are on without the annotation (`RowSetBinding#offersCreation()`, `#offersRemoval()`, `#offersReorder()`, `#offersCopy()`, read by `AttributeRowSetBinding`).

  ```xml
  <reference name="positions" type="my:Position" composite="true" multiple="true" ordered="true">
  	<annotations>
  		<row-object copyable="false" sortable="false"/>
  	</annotations>
  </reference>
  ```
- **A table that only displays the rows.** `readonly="true"` (`AttributeTableElement.Config#getReadonly()`) shows the rows without offering to change them, also while the form is edited: no *Add*, *Delete*, *Remove*, *Copy*, reordering or *Transfer values*, and no cell is an input. That holds for a composition and for any other reference. The title, the columns, the column selection, sorting and the button of the `<detail-dialog>` stay; the channel named by `edit-mode-channel` holds `false`. The table follows every change another field or table of the form makes to the attribute, before the form is saved. So a form can show the rows a second time, in other columns, beside the table editing them:

  ```xml
  <attribute-table attribute="positions"/>
  <attribute-table attribute="positions" readonly="true">
  	<columns>
  		<column attribute="name"/>
  		<column attribute="price"/>
  	</columns>
  </attribute-table>
  ```

  Use `readonly` on the table when one place of use only displays the attribute, `<row-object>` at the composition when its rows are fixed everywhere but their cells are edited, and `readonly="true"` on a `<column>` when only that column is not edited. A `<field readonly="true">` shown as table is the same table.
- **The displayed rows follow the model.** While the form is not edited, a change stored elsewhere - in another window, by another view, by a dialog storing on its own - shows without a reload: in the cells of the changed row, in every cell showing a value computed from the changed object (whether that object is a row or not), and in the rows themselves, also those of a computed reference. This needs no `observed-types`. A row-editing `<table>` or `<tree-table>` in a form that is not edited updates its cells in the same way; its rows are computed again as those of any other table, when a row, an input or an object of the `observed-types` changes. An attribute read this way is observed, the result of a search over all objects of a type is not. While the form is edited, the rows stay and the input is kept; saving or cancelling shows the stored state (`RowSetTableControl`).
- **The size of the detail dialog.** `width` and `height` of the `<detail-dialog>` (`AttributeTableElement.DetailDialogConfig`) are the size of the dialog in pixels. Without one of them, the dialog has the width or height of the `<window>` in its view. A size the user has given the dialog by dragging its edges takes precedence, and the dialog never grows beyond the browser window; on a phone it fills the screen.
- **The column selection in edit mode.** In edit mode the gear of the column selection stands in the heading of the action column at the end of the table; a table without such a column - with `deletable="false"` and `copyable="false"`, say - shows it beside the table as in view mode, with the same offered columns.
Demo in `com.top_logic.demo.react`: *Attributes*, group *References* (`attributes.view.xml`) - the watchers as table of a field, the prerequisites sorted by their `<sort-columns>`, the work sequence as field and table of one ordered reference; *Views on the model*, tab *In composition tables* (`demo/model-views/attribute-table-cells.view.xml`) - the ordered composition of the trips of a plan with the columns it offers and *Copy*, the trips once more in a table with `readonly="true"` following the edit, and the alternative trips, whose `<row-object>` switches copying and reordering off.

## Adding rows: the create type of a row-editing table

A row-editing `<table row-edit="…">` offers row creation - in a `<form>` in edit mode, without a form always - when it declares a `create-type`; an `<attribute-table attribute="…">` of a composition takes the type from its reference (one of an ordinary reference chooses its rows instead, see [the table of an attribute](#the-table-of-an-attribute-attribute-table)). In both, the type stands for its concrete types (a row-editing `<tree-table>` adds a child of the selected row through its `<add-child>` instead, whose `create-type` is computed from the parent, see [adding and removing rows of a tree table](doc:view-layer/tree-tables#adding-and-removing-rows)):

```xml
<table rows="$project.get(`my:Project#deliverables`)" row-edit="ALL" create-type="my:Deliverable"/>
<attribute-table attribute="deliverables"/>
```

- **A concrete type is created directly.** The add command creates a row of it.
- **An abstract type offers its concrete specializations** (`ModelAccessPolicy.concreteTypes(TLClass)`). With several of them, the add command opens a menu at its button, listing the types by their labels in alphabetical order; choosing one adds a row of that type.
- **Only the types the user may create are offered.** A type the current user may not create where the row is stored - in the [container](#creating-rows-in-an-object-create-container-and-create-reference) the table names, for an `<attribute-table>` in the form object - (in a persistent form object the check the save applies, including the [approval rules](doc:view-layer/access-control#approval-rules-commandapprovalservice) on the form object; in a transient one, whether the creation of the type is offered to the user at all) is left out. With a single type left, the add command creates it without a menu.
- **No type, no add command.** An abstract type without concrete specialization, or one whose concrete types the user may create none of, offers no row creation: the add command is hidden.
- **One command for both tables.** The add command is `RowSetTableControl#getAddRowCommand()`: a frameless row-editing `<table>` contributes it to the enclosing command scope (next to the save and cancel commands of the form), a framed `<attribute-table>` of a composition shows it as the Add button of its own toolbar. The menu is opened through the `ContextMenuOpener` of the frame, at the button the command was triggered from (`CommandTrigger`, announced by `ReactButtonControl` for the duration of a click); without a triggering button, it hangs off the table.
- **Copying a row.** A row-editing `<table>` with a `create-type` offers *Copy* on every row by the same rule as *Add*: the copy is a new row of the table holding the values of the row as they stand in the edit, see [copying a row](#the-table-of-an-attribute-attribute-table). In a table editing its rows one by one, the edited row is saved first and the copy becomes the edited row; it is created when it is saved. A row-editing `<tree-table>` copies a row as a sibling through its `<add-child>`, see [copying a row in a tree table](doc:view-layer/tree-tables#adding-and-removing-rows). The copy is created in the object a new row of its type is created in: the `RowCreation` of the table, which creates the rows of *Add*, creates the copies as well (`RowCreation#offersCopy(RowSetEditSession, TLObject, Object)`, `RowCreation#copyRow(RowSetEditSession, TLObject, Object)`; `RowCreation.BINDING` copies into the row set of the binding, `ChildRowCreation` into the parent of the row).
- **A create type known only at runtime.** `create-type-expr` computes the `create-type` from the inputs of the table - a model class, or nothing - and it means exactly what the same configured `create-type` means: a concrete class is created directly, an abstract one offers its concrete specializations; nothing offers no row creation. A table declares `create-type` or `create-type-expr`, not both (`TableElement#createType(Object[])`). Like `types-expr`, it is evaluated once per build of the table; a result that is no class is an error naming `create-type-expr`.

  ```xml
  <table inputs="selectedType as type" rows="all($type)" row-edit="ALL"
      types-expr="$type" create-type-expr="$type"/>
  ```
- **The Java seam**: `RowSetBinding#getCreateTypes()` are the concrete types of the binding (`AttributeRowSetBinding` from the reference, `QueryRowSetBinding` from `create-type` or `create-type-expr`), `RowSetEditSession#createTypes()` those the user may create, sorted by label, and `RowSetEditSession#addRow(TLClass, Consumer)` adds a row of a chosen one. The add command asks the `RowCreation` of the `RowSetTableControl` (`RowSetTableControl#setRowCreation`) which types it offers for the selected rows and adds the row: `RowCreation.BINDING` offers the create types of the binding whatever is selected, a tree table's `ChildRowCreation` the type computed for the selected parent.

### Creating rows in an object: `create-container` and `create-reference`

Without further configuration, a row added to a `<table>` is created without a container. A table showing the parts of an object names the object and the reference that receive its new rows, otherwise a saved row belongs to nothing and disappears from the table:

```xml
<table rows="$owner.get(`my:Owner#items`)" inputs="owner" types="my:Item" create-type="my:Item"
	create-container="owner" create-reference="my:Owner#items"
	row-edit="SELECTED" on-remove="DELETE" selection="item">
	<columns>
		<column attribute="name"/>
	</columns>
</table>
```

- **`create-container`** is a channel holding the object, **`create-reference`** a reference of its type - usually the composition the rows are taken from, a reference that is no composition receives the new object as well. A new row is created in that reference and inserted into it in the transaction that stores the row: when the row is saved, in a `<form>` when the form is saved. An `ordered` reference receives it at its end, a copy directly after its source. A row discarded, or a form cancelled, leaves the container unchanged.
- **Where the user may create.** The right to create and the [approval rules](doc:view-layer/access-control#approval-rules-commandapprovalservice) are checked for the reference of the container, when *Add* is offered and when the row is saved. *Add* is hidden while the user may not create there, and while the channel holds no object with that reference. It follows the channel.
- **The container of the moment *Add* is pressed** receives the row. In a table without a form, unsaved input in the row blocks a change of the channel until the row is saved or discarded. The container is not locked, unless code of the row writes into it. When it is deleted before the save, the row cannot be saved any more: it is dropped, and the user is told that the input is lost.
- **What code of the row writes into the container** - `on-create`, or a [value listener](doc:view-layer/forms#reacting-to-a-field-change-value-listeners) of the new row writing `$row.container()` - is not stored before the row. In a table without a form it is stored with the row, exactly the attributes and the entries changed, and taken back when the row is discarded. The container is locked at that moment, the right to write is checked then and when the row is saved, and the constraints of the attributes when it is saved. While someone else holds the lock, or without the right, a listener's changes of the container are taken back and the row stays, and `on-create` adds no row; the message about the lock names the container. In a form that edits the container, the values are changes of the form.
- **A single-valued reference** receives a row only while it is empty: *Add* is not offered while it holds a value. A value set by someone else since the row was added is not replaced, the save is refused. In a form, a row removed with `on-remove="DELETE"` makes room for a new one.
- **In a form that edits the container** the row is written into the buffer of the container at once, so the constraints of the reference and the other fields of the form see it. That includes a form over an object that is not stored yet, which takes the row along.
- **A copy of a row** is created in the same container and reference as a new row. In an `ordered` reference that holds the copied row, the copy is shown and stored directly after it, also when others have added objects meanwhile; if the copied row was deleted, after the nearest object before it that is left. In any other case it is added at the end.
- **In a `<tree-table>`**, `<add-child>` decides where a new row goes; its rows are saved the same way, see [a new child without a form](doc:view-layer/tree-tables#a-new-child-without-a-form).
- **A new row that the form [moves](doc:view-layer/forms#reacting-to-a-field-change-value-listeners)** into another composition is created there and not in the container.
- **A table closed while its form goes on being edited** (e.g. by a `<switch>`) takes its unsaved new rows along: the form does not create them.
- **Configuration errors**: one of the two properties without the other; both without `create-type` and `create-type-expr`; a reference that cannot hold the `create-type`, or that is computed (derived or backwards).
- **The Java seam** is `RowSetBinding#getRowPlace(TLObject)`, a `RowPlace` of container and reference; `RowSetEditSession` keeps the place of each new row until it is stored.

### Initial values of a new row: `on-create`

`<on-create>` is a TL-Script expression that fills a new row before the user sees it:

```xml
<table rows="$owner.get(`my:Owner#items`)" inputs="owner" types="my:Item" create-type="my:Item"
	create-container="owner" create-reference="my:Owner#items" row-edit="SELECTED">
	<on-create>$row.set(`my:Item#order`, $owner.get(`my:Owner#items`).size() + 1)</on-create>
	<columns>
		<column attribute="name"/>
		<column attribute="order"/>
	</columns>
</table>
```

- **The table creates the object**, the script only fills it. It gets the new object, not stored yet, as `$row` (or by the name in `row-as`) and the `inputs` of the table; its result is not used. With several types offered, `$row` is an object of the type the user chose. This differs from the `on-create` of a `<calendar>`, whose script creates the entry itself and returns it.
- **Objects are read as they are edited.** In a form, a script counting the rows of the container counts the new rows added before.
- **No input of the user.** The values belong to the new object like the defaults of its type: discarding the row loses nothing. The script runs with the rights of the user.
- **A script that fails** (e.g. with `throw(...)`) adds no row, and the user gets its message.
- **Not for a copy**: a copied row keeps the values of the row it is copied from.
- It works with and without `create-container`, and needs a `create-type` or `create-type-expr`.

Demo in `com.top_logic.demo.react`: *Table of parts* (`demo/parts-table-demo.view.xml`) - the devices of a rack edited row by row, with `create-container`, a preset position, the message of a `<unique/>` name at the row, and a read-only display of the selected device.

### Rows of a `<table>` in a form over a new object

In a `<form>` over an object that is not stored yet (the draft of a create dialog), the rows of a `<table>` are stored when the form is stored, as in a form over a stored object: new and changed rows, and the removal with `on-remove="DELETE"`. Rows that belong to the draft - created in it with `create-container`, or held in one of its compositions - stay with it and become persistent together with it.

- The rows are committed by the `<store-form-state/>` of the dialog. Put it into one `<with-transaction>` with the `<persist-transient>`, so that neither is stored without the other.
- The draft may refer to a new row: it then refers to the stored one.
- A row that refers to the draft cannot be stored before it; the save is refused with a message. Create such rows in a reference of the draft instead.

```xml
<generic-command inputs="model" placement="BUTTON_BAR">
	<with-transaction>
		<store-form-state/>
		<persist-transient/>
		<with-result>
			<write-channel name="selection"/>
		</with-result>
	</with-transaction>
	<close-dialog/>
</generic-command>
```

Demo in `com.top_logic.demo.react`: *Table of parts*, *New rack* (`demo/create-rack.view.xml`).

## Which rows and cells are edited: `row-editable` and `can-update`

A row-editing table edits every cell its columns can edit: an attribute column where the model and the access rights let the attribute be changed on the row, a computed column with an `<update>`. Two conditions over the row narrow this down - for a tree table whose container rows (a scope grouping milestones) hold attributes of the same name as the rows below them, say:

```xml
<tree-table row-edit="ALL" on-remove="DELETE" types="my:Scope, my:Milestone">
    <row-editable>$row.instanceOf(`my:Milestone`)</row-editable>
    <columns>
        <column attribute="name"/>
        <column attribute="dueDate">
            <can-update>!$row.get(`my:Milestone#approved`)</can-update>
        </column>
    </columns>
</tree-table>
```

- **`<can-update>` on every column** (`AbstractColumnDeclaration.Config#getCanUpdate()`): a cell of a row the condition refuses is read-only. It is declared on a `<column>` as on a `<computed-column>`; `<dynamic-columns>` has a `<can-update>` of its own, seeing `$column` too. On an attribute column it only restricts: what the model, the dynamic visibility of the attribute or the access rights do not let be edited stays read-only, whatever the condition says; `readonly="true"` makes the column read-only in any case.
- **`<row-editable>` on the table** (`AbstractTableElement.Config#getRowEditable()`, on `<table>` and `<tree-table>`): a row the condition refuses shows all of its cells read-only - under `row-edit="ALL"`, in computed columns with a `<can-update>` of their own, and in a table edited in place as well. Such a row cannot be removed: it has no delete button, and *Delete selected* is disabled while it is selected (`RowSetTableControl#isRemovable(Object)`). `<add-child>` still adds rows below it.
- **One mechanism.** Both conditions restrict the `CellEditing` of a column (`CellEditing#restrictedTo(Predicate)`, `ColumnSetup#restrictedTo(Predicate)`), the one thing every place asking whether a cell is edited consults - the cell model of the edit session, the edit offered in a cell, the edit in place. A cell is edited only where the column, its `<can-update>` and the table's `<row-editable>` all agree.
- **Variables.** Both see the row as `$row` (renamed by `row-as` on the table); `<can-update>` sees the inputs of the column, of the table for a column without inputs of its own, `<row-editable>` those of the table. A change of an input of a table with `<row-editable>` builds its cells again, except a change of the table's own selection channel.
- **The conditions follow the edited values.** While the table is edited, the decisions about a row - which of its cells are edited, whether it has a delete button - are taken again when a value they read changes, in a cell of the row or written to its buffer, and the cells of the row are built again when a decision turns out differently (`RowSetTableControl#decide`, the dependencies are recorded in a `TracingScope`); a change of a value no decision reads keeps the cells as they are.
- Without either condition every table edits as its columns offer. Demo in `com.top_logic.demo.react`: *Tree grid* (`demo/tree-grid-demo.view.xml`).

## Editing the selected row: a row with errors is not left

A row-editing `<table row-edit="SELECTED">` edits the selected row only; the other rows show their values. A cell shows its error only while its row is edited, so a row with errors cannot be left:

- **Leaving the row checks it.** Selecting another row - by a click, by a key, or by adding a row, which selects the new row - checks the edited row first (`RowSetEditSession#checkRowErrors(TLObject)`): the checks of its attributes run again and its cells show their errors, also those the user has not seen yet, such as an untouched mandatory cell of a new row.
- **A row with errors stays selected.** The change is refused with the errors of the row, each named by its column (`ValidationErrors#refusal`), the table keeps its selection and its cursor (`TableViewControl` restores them whenever a selection listener refuses a change), and the focus goes to the first cell showing an error (the answer of a refused command carries `ReactCommandAnswer#ERROR_CODE_INVALID_INPUT`, see `CommandErrors#invalidInput`).
- **Only the user's changes are checked.** Removing the row and cancelling the edit are always possible, and a selection the server sets (`TableViewControl#selectRows`, e.g. from the selection channel) is not checked (`TableViewControl#isUserSelectionChange()`).

## Removing rows: per row and the selected rows at once

A row-editing `<table row-edit="…">` with `on-remove="DELETE"` (or an `<attribute-table>`, whose rows are removed from its reference: deleted for a composition, unlinked for any other reference) offers the removal of rows in edit mode; so does a row-editing `<tree-table>` with `on-remove="DELETE"`, see [adding and removing rows of a tree table](doc:view-layer/tree-tables#adding-and-removing-rows):

```xml
<table rows="all(`my:Deliverable`)" row-edit="SELECTED" on-remove="DELETE"
    selection="selected" selection-mode="multi"/>
```

- **Per row.** Every row carries a delete button in an action column at its end (`RowSetTableControl#COLUMN_DELETE`), except a row the table's [`row-editable`](#which-rows-and-cells-are-edited-row-editable-and-can-update) refuses and a stored row the user may not delete: a removed row is deleted - when the form is saved, or at once in a table without a form -, which needs the `Delete` right on it. The row of an `<attribute-table>` of an ordinary reference carries *Remove* instead: the save only takes the object out of the reference (`RowSetEditSession#mayRemove(TLObject)`, `RowByRowEdit#mayDelete(Object)`, see [removing a part from a composition](doc:access-configuration#removing-a-part-from-a-composition)).
- **The selected rows at once.** A table with `selection-mode="multi"` also offers the command *Delete selected* (`RowSetTableControl#getRemoveSelectedRowsCommand()`), executable while rows are selected all of which have a delete button (`RowSetTableControl#isRemovable(Object)`); where the user may not delete one of them, its tooltip gives the reason. A constraint of the model that forbids the deletion of an object is checked when the form is saved, since it is about the state the whole form stores: the save is refused with the reason, and the form keeps its input. In a table without a form the button is disabled instead, see [row by row](#without-a-form-row-by-row). The checkbox in the header selects all rows the filter shows, so selecting all and deleting them is two clicks. A frameless row-editing `<table>` contributes the command to the enclosing command scope next to the add command, a framed table shows it in its own toolbar.
- **Removed is not deleted yet - in a form.** A removed row leaves the table at once, but the remove semantics of the binding are applied when the form is saved; cancelling the edit brings the rows back. A table editing its rows without a form deletes them at once, after asking, see [row by row](#without-a-form-row-by-row). All selected rows are removed in one change of the row set (`RowSetEditSession#removeRows(Collection)`).
- **A part of a deleted row leaves with it.** Deleting an object deletes the parts of its compositions. When such a part is itself a row of the table - the instances of a type composed of objects of the same type, say - removing the container in a table that deletes removed rows removes the rows of its parts, at any depth, as well: changes made to them are dropped instead of being stored into objects the same save deletes, and an object deleted with its container is not deleted a second time (`RowSetEditSession#removeRows(Collection)`, decided by the containers of the stored objects).

## Transferring a value to the selected rows

A table whose rows are all edited in a form - `<table row-edit="ALL">` or `<tree-table row-edit="ALL">` in a `<form>`, and an `<attribute-table>` of a composition - offers the toggle *Transfer values* while the form is edited. It needs no configuration; it stands next to *Add* and *Delete selected* (`RowSetTableControl#getTransferValuesCommand()`: a frameless table contributes it to the enclosing command scope, a framed one shows it in its own toolbar), disabled while the table has no rows. A table edited row by row without a form, a table editing only its selected row (`row-edit="SELECTED"`) and the `<attribute-table>` of an ordinary reference, whose cells are not edited, do not offer it. The toggle and the button of a cell show the same glyph, values going down into the rows (`com.top_logic.layout.view.form.Icons.TABLE_TRANSFER_VALUES` in the theme, `ICON_TRANSFER` of `tl-react-bridge` on the client), apart from the copy icon of *Copy*, which adds a row.

- **The mode.** Switched on, the table selects several rows - with the checkbox column, also where it selects a single row otherwise - and every editable cell carries a button behind its input; the cells stay editable. Switched off, the table shows neither, and its cells keep no room for the button. The mode ends with the edit mode of the form and is not stored.
- **Targets first, then the source.** The button of a cell sets its value into the same column of the selected rows the filter shows, the row of the cell excepted, as if the user had entered it there: through the cell model of the target row, so the target checks the value like an input (mandatory, constraints) and shows its errors at the cell. The selection stays, so further columns are transferred by one click each. Without a target row the button is disabled; its tooltip says how many rows it sets.
- **Every kind of value** - text, number, date, boolean, classifier, single and multiple reference - in every editable column: an attribute column, a column the user shows, a computed column with an `<update>`. A set or a list is copied, so the rows do not share one collection.
- **A composition column transfers copies of the parts.** Each target row gets new objects of its own, copied from the parts of the cell with the parts nested in them (`DialogCellModel#copyParts(Object)` through the `CopyOperation` of `tl-element`); a reference between copied parts refers to the copy. The parts are copied as edited, also before the form is saved: a change made in the dialog of the cell, a part that is a row of the same table edited there, also where it is nested deeper (`CopyOperation#setValueSource(Function)`). The copies replace the parts of the target, single-valued compositions included, and an empty cell empties the targets. In the target they behave like parts created in its dialog: the cell shows them and is changed, the dialog edits them without touching the parts they were copied from, Save stores them as parts of the target and deletes the parts they replaced, Cancel drops them.
- **Cells that do not take the value are skipped.** A target cell its row does not edit (access rights, the mode of the attribute, [`<can-update>` and `<row-editable>`](#which-rows-and-cells-are-edited-row-editable-and-can-update)) or whose options do not contain the value is left as it is. A message says how many cells were set and how many skipped. Which cells carry the button follows the edited values: a change in a row that changes whether one of its cells is edited updates the buttons of the row at once.
- **The selection channel is decoupled.** While the mode is on, the rows selected in the table are its targets and are not written to the table's `selection` channel; a command acting on the selection, *Delete selected* say, acts on the rows selected in the table. Switched off, the table selects the rows selected before the mode again, and its channel holds them.
- **Only the values of the form.** The transferred values are saved with the form; Cancel drops them like any other input.
- **The Java seam.** `TableViewControl#setValueTransferHandler(ValueTransferHandler)` turns the buttons on: the handler decides which cells offer the transfer and performs it on the command `TableViewControl#CMD_TRANSFER_VALUE`; `TableViewControl#setSelectionMode(SelectionMode)` switches the selection mode at runtime.

Demo in `com.top_logic.demo.react`: *Table columns*, tab *Transfer values* (`demo/table-columns.view.xml`, with the composition column *Tasks*), and the composition table of the deliverables of a project (`projects/deliverables.view.xml`).

## Long values in a cell

A value whose control needs more room than a row offers - a multi-line text, a code editor, an HTML or rich text, a field holding several values each in a control of its own - is displayed in a cell by a one-line preview (for a text its first line) and a button opening the full control in a dialog; a read-only value is just shown there, a multi-line text with its line breaks and indentation. A tooltip is not the way to show a long value.

- The mechanism: a cell's `FieldSpec` is `FieldSpec#isCompact()` (set by `FieldControlService.cellSpec`), and where its provider says `ReactFieldControlProvider#isLarge(FieldSpec)` (`FieldControlRegistry.TEXT` with more than one `setMultilineRows`; `AnnotationsFieldControlProvider` always, so the annotations of a model element are previewed by the names of their kinds and shown with their properties in the dialog - built around the row object, which `FieldSpec#getOwner()` hands to the provider since the dialog edits a copy of the value), `FieldControlRegistry#createControl` builds a `ReactCompactFieldControl` instead of the control itself. No button is offered for an empty value or when the preview shows everything.
- While the value is empty and [inherited](doc:view-layer/forms#fields-with-a-fallback), the preview shows the inherited value in the color of a placeholder, and so does the control in the dialog. OK accepts an empty mandatory value only when it is inherited.
- A field choosing several options from a list needs no dialog: in a cell it shows the chosen values as one line ending with an ellipsis, and its opened list shows all of them as chips above the search field, where they are removed and, in an ordered attribute, arranged.
- Columns of model attributes get it without further ado (`FieldControlService.createCellControl` / `createDisplayControl`).
- A column built in Java - a `UIElement` assembling `DefaultColumn`s, like `LogLineTable` showing the stack trace of a log entry - gets it with a `CellContent.Raw` around the control over a non-editable `AbstractFieldModel` holding the value, keeping sort, filter and `searchText` on the plain value. `FieldSpec#setPreformatted(boolean)` shows a text written for a fixed-width font - a stack trace, source, a log - as it is written: monospace, its lines not wrapped, with a button copying it (for a model attribute: `preformatted="true"` on its `<multi-line>` annotation):

  ```java
  FieldSpec spec = FieldControlService.cellSpec(
      FieldSpec.of(String.class, label).setMultilineRows(20).setPreformatted(true));
  new CellContent.Raw((CellControlFactory) ctx -> FieldControlRegistry.getInstance().createControl(ctx, spec, model, FieldControlRegistry.TEXT));
  ```

## Column filters: kinds of filter per type

A column's filter follows the type of its values, and a type may offer several **kinds of filter** (`Column#filters()`, each a `ColumnFilter` told apart by its `kind()`). The column is filtered by exactly one of them at a time; the `ColumnFilterState` of the column names the active kind, its state and whether it is **inverted** - an inverted filter selects exactly the rows the filter does not, empty cells included.

| Type of the values | Kinds, in this order |
|---|---|
| Enumeration (single- or multi-valued) | values: all classifiers |
| Object (reference, single- or multi-valued), any other label column | values, text (on the label) |
| Number | range, values |
| Date, date with time of day | range, values (by day) |
| Time of day | range, values (by exact time) |
| Text | text, values (exact, case-sensitive) |
| Content: text of several lines, rich text, script, JSON, file | text, values (only *No value*) |
| Graphic: color, icon | values |
| Truth value | yes / no |
| Content computed per row: macro, report | none |

Whether a list of values and a text filter make sense is a question of the type of the values, not of how many there are:

- **Content** is filtered by its text: two documents are hardly ever equal, and a list of them would show whole documents. Its list of values holds only *No value*, to find the empty cells. Content are the types listed in `content-types` of the `ColumnProviderService` (default: `tl.model.wysiwyg:Html`, `tl.model.i18n:I18NHtml`, `tl.model.search:Expr`, `Code`, `Template`, `tl.util:JSON`), every type or attribute annotated `<multi-line/>` (e.g. `tl.core:Text`, a multi-line `I18NString`) and binary data.
- **A graphic** is filtered by the list of its values only, drawn as the cells draw them: its text is a technical name the user never sees. Graphics are the types listed in `graphic-types` (default: `tl.util:Color`, `tl.core:Icon`).
- **Content computed per row** has no filter, no sort, no grouping and no search text: the value is only the recipe of the content - the TL-Script of a macro, the template of a report - and the cell shows what it computes for the object of the row. A search computes no content, and the recipe is not what the user reads, so the column takes no part in the free-text search (`ComputedContentColumn`; the search asks it for neither value nor text). The rows are not grouped by it either (`Column#groupable()` is `false`): a group would collect the rows sharing a recipe under that recipe. The column offers no grouping, and a grouping naming it - requested, configured or stored with the user's settings - has no effect. These are the types listed in `computed-content-types` of the `ColumnProviderService` (default: `tl.model.search:Macro`, `tl.model.search:Report`; `ColumnProviderService#isComputedContent(ColumnType)`). What a `<column>` declares explicitly still applies: a `<filter>` of its own (a value filter or a scripted filter) filters it, a `comparator` of its own sorts it; it stays unsearched and ungrouped either way. A `ColumnProvider` configured for such a type builds the column instead and decides all of this itself.

- **Values** (`OptionsColumnFilter.occurring`) are the values occurring in the rows of the table, regardless of any filter, in the order the column sorts them, with the number of rows the other criteria leave for each (`MatchCounts#values()`). A cell holding several values matches if one of them is selected. The last entry of every list is *No value* (`Option#NO_VALUE`), matching the cells without a value - empty, an empty text, no element -, whether or not a cell is currently empty (then with the count 0), so that a filter for the empty cells can be set up in advance; this holds for an enumeration after its classifiers and for a mandatory attribute alike. Only a list of a column whose cells always hold a value leaves it out (`OptionsColumnFilter#offersNoValue()`); a two-valued yes / no column has no list of values at all. *No value* inverted selects the rows with a value; *No value* together with a value selects the rows holding that value or none. The list of values is offered for every column. A column holding more than `max-value-options` distinct values (`ColumnProviderService`, default 15) shows a search field above the list (`OptionsColumnFilter#needsSearch`): the list shows the values whose label contains the search text, ignoring case, at most `max-value-options` of them at a time, and a hint below the values while further ones are left out (`OptionsColumnFilter#options(MatchCounts, OptionsFilterState, String)`); the selected values and *No value* always stay in the list, and a value checked stays selected while the search text changes. An enumeration offers all its classifiers whatever their number. A selection of objects is stored by the identities of the objects; one deleted in the meantime is dropped from it.
- **Text** searches anywhere, at a word start, for whole words or by a regular expression (`TextMatchMode`), case-sensitive or not.
- **Range** bounds are typed values of the column (`FilterField#valueCodec()` marks such a field). A bound that is a date or a point in time is stored as the column shows it, in the time zone of its format (`BoundCodec#dates`): the bound "24.12." stays this day. The list of the days occurring in a column of points in time names the days read in its cells. A new range filter starts with the operator *between*; the bound fields follow the operator (`FilterField#source()`): a comparison with a single value shows one field, the value, *between* the lower and the upper bound, *From* and *To*.
- **The filter dialog** of a column (`ColumnFilterDialog`, composed of the standard controls in `TableViewControl`) switches between the kinds with a segmented control above the form of the active kind; each kind keeps what was entered in it while another one is shown. A kind the column does not offer for its current values (`ColumnFilter#offered`, e.g. a list of the occurring values without *No value* of rows that are not counted) appears only while the column is filtered by it, marked as not available, with a notice above its form. A field whose value shapes the other fields - the search text of a list of values - stays in place while the fields following it are rebuilt (`FilterField#isRebuilding()`), so it keeps the focus; a hint is shown as a message (`FilterField#isNotice()`). Every kind but yes / no has the *invert* checkbox: a yes / no filter offers each of its values as an option of its own, so the inverse of a selection is the selection of the other options. A value of a list is a row of a checkbox, named by the label of the value and its count, the value drawn as a cell of the column draws it (color, icon, label) but [without its link](doc:view-layer/navigation#where-an-object-is-no-link), so that a click on it ticks the box, and the count; an option that is no value of the column - *No value*, a pattern of an application filter such as `RegexpOptionsFilter` - shows its label (`FilterField#isColumnValue()`); a bound of a range is entered as a form field of the column's type (date picker, number field). Both come from the `FilterFieldFactory` the table element sets (`ColumnFilterFieldFactory`, through `FieldControlService`); without one, the dialog shows labels and text inputs.
- A `ColumnProvider` of an application, and a column declaring a `<filter>` of its own, keep their single filter. A column offering several kinds overrides `Column#filters()`.
- A stored state or a saved filter without kind - written while the column had a single kind of filter - is read by the first kind of the column, in the column's order, that accepts it (`DefaultTableView`), so a text criterion of a column over objects stays a text criterion. A declared value criterion (`expr`) is expressed by the first kind of the column that can express it; the values kind expresses none, so such a criterion keeps matching the label.

## Filtering: the filter bar and its presets

`<table filter-bar="true">` puts a bar above the table: the named filters it offers as chips, a search field examining the displayed columns, and saving the criteria the table currently shows under a name of the user's own. A table declaring `<presets>` shows the bar in any case — that is where the presets are offered.

The search field and the buttons behind it (saving the criteria) stand as one group at the end of the bar (`.tl-table__search-group` of the design system): where the bar is too narrow, the group wraps to the next line as a whole, and a button never wraps without its search field.

```xml
<view>
    <channels>
        <channel name="activeFilter"/>
        <channel name="searchTerm"/>
    </channels>
    <query-bindings>
        <bind channel="activeFilter" query-param="filter"/>
        <bind channel="searchTerm" query-param="q"/>
    </query-bindings>
    <panel>
        <fields>
            <value-input type="tl.core:String" value="searchTerm">
                <label><en>Search</en></label>
            </value-input>
        </fields>
        <table active-preset="activeFilter" search-term="searchTerm"
            personalization-key="demo-tickets-open" types="demo.tickets:Ticket"
        >
            <presets initial="mine">
                <preset name="mine">
                    <label><en>Commented by me</en></label>
                    <criterion column="commentedByMe" expr="true"/>
                </preset>
                <preset name="discussed">
                    <label><en>Discussed</en></label>
                    <criterion column="comments"><range operator="GT" primary="0"/></criterion>
                </preset>
            </presets>
            <columns>…</columns>
            <rows>all(`demo.tickets:Ticket`)</rows>
        </table>
    </panel>
</view>
```

Such a page is linkable: `/view/tickets?filter=discussed` opens the list filtered by that preset, `?q=login` opens it searched for that text, and `?filter=discussed&q=login` opens it filtered by the preset *and* searched within it — the two parameters describe the displayed rows together, so every address the page leaves behind opens the rows it was taken from.

- **What the bar filters by.** The search is a plain case-insensitive substring over the **displayed** columns (`TableView.search`, `SearchSpec` over `TableViewState.getColumnOrder()`), so it finds what the user sees — a column they hide is no longer searched, one they show is — and it narrows the rows in addition to the per-column `<filter>`s. The matching flags of a column's own text filter stay that column's business.
- **`<presets>`** is a list of `<preset name="mine">` entries, each with a `<label>` and one `<criterion>` per column. `name` is the technical identity the user's choice is remembered — and linked — under, so it must not change once the table is in use. A criterion says what it selects in one of two ways, never both: `expr="currentUser()"` names a **value** the column's own filter translates (a text filter matches its text, a selection filter takes one value or a list of them, a boolean filter `true` / `false`, a range filter a single value as an exact match or a list of two as inclusive bounds), or it is written in the **form of that filter** — `<text pattern="'^Value [135]$'" regexp="true" case-sensitive="true" whole-field="true"/>`, `<range operator="GT" primary="0"/>`, `<options selected="$selected.get(\`demo.react:Demo#priority\`)"/>`, `<boolean accept="true"/>` — which is how a criterion says what a single value cannot. `inverted="true"` makes the column accept exactly the rows the criterion does not select.
- **Criteria follow the inputs.** Every value expression sees the table's `<inputs>` as variables named after their channels (or by their `as` names), the same ones the rows are computed from, is evaluated with their values and re-evaluated whenever one of them changes (`TableElement` then calls `DefaultTableView.setDeclaredFilters`) — so `currentUser()` yields a preset that means something different to every user, and an expression over an input yields one that follows what is displayed elsewhere. A chip the user has applied goes on being the active one and filters by what it now means.
- **A criterion that does not materialize** — an unknown column, a column that cannot be filtered, a form of another kind than the column's filter, a value the filter cannot express, a selected option the column does not offer — is a declaration error (`DeclaredFilters`): it is reported and *the whole preset* is not offered, rather than offered filtering by less than its name says. A criterion selecting **nothing** is no error but no criterion either (an input nothing is selected in leaves its column unfiltered); a preset whose every criterion selects nothing is withheld and offered again as soon as its inputs select something. A value criterion whose `expr` yields nothing (`null`) or an empty list selects nothing on every kind of column — the boolean one included. The cells *without* a value of a boolean column are selected in the form of its filter, `<boolean accept="null"/>`.
- **`count="true"`** on a `<preset>` shows the number of rows the preset selects after its label on the chip (`NamedFilter.counted()`, `TableView.matchCount(NamedFilter)`). It counts the data rows matching the preset's criteria *alone* — exactly the rows a click on the chip shows: the column filters and the search the table is filtered by right now do not change it, so every chip tells what it would show, whichever is active. The number follows the rows: it is computed again whenever the table pushes them again — after a commit touching its `observed-types`, after an input change re-resolving the criteria (`TableViewControl.refreshFilters()`) — without a reload. A table whose rows cannot be counted without loading them all (`RowSource.UNKNOWN_COUNT`) shows no number.
- **`css-class="…"`** on a `<preset>` puts that class on the preset's chip, active and inactive alike (`NamedFilter.cssClass()`), so an application can mark a preset of particular meaning — the items waiting for someone, the overdue ones — with a style of its own. A preset with neither `count` nor `css-class` looks like every other chip.
- **`initial="mine"`** on the `<presets>` container names the preset the table starts out filtered by. It is part of the table's *initial state*, like the sort order and the grouping, so it takes effect only as long as no personalization is stored for this table (`DefaultTableView.restore()`): a user who applied other criteria keeps them, one who cleared the filter keeps the table unfiltered — and so does one who merely resized a column, since the persisted state replaces the initial one as a whole. Applying it persists nothing itself, so it is what every fresh session of an unpersonalized table shows. A name none of the declared presets carries is a configuration error at startup; a preset that is withheld at runtime leaves the table unfiltered instead of failing. A table offering presets should carry a `personalization-key`, so that the choices made about it survive an edit of its columns.
- **`active-preset="ch"`** publishes the `NamedFilter.id()` of the named filter the table matches, and nothing while it matches none. That is a declared preset's `name` as well as the generated identifier (a UUID) of a filter the user saved on the bar, so a saved filter is linkable exactly like a preset. Which one is active is not a flag the table keeps but a comparison of its live criteria with the offered filters (`TableView.activeNamedFilter()`), so the channel follows every filter the user applies, edits or clears — from the bar, from a column's own filter dialog, or from the channel — and it follows a change of the filters the table *offers* as well.
- **`search-term="ch"`** publishes the text the table searches for, and nothing while it searches for none. The search narrows the rows *within* whatever the table is filtered by and says nothing about that filtering, so a preset the table matches stays the active one while the user searches — the chip keeps its mark, and `filter` and `q` stand in the address side by side.
- **Both are two-way** (`TableFilterBinding`). An identifier written to `active-preset` filters the table by that filter; a text written to `search-term` is searched for. What no offered filter carries leaves the table unfiltered, and the state the table ends up in is written back — so a stale link, a mistyped identifier, or a preset that has since been removed corrects itself instead of describing something nobody sees. At creation a channel holding nothing takes the table's state rather than unfiltering it (the `initial` preset survives a page that binds the channel), while a channel that does hold a value describes the table someone asked for and is applied.
- **A write to either channel applies both.** Every writer sets one channel at a time — `QueryBindingParticipant` writes one bound parameter after the other, in the order the `<bind>` elements are declared in — and applying a named filter replaces the whole filtering, the search term included. The binding therefore brings the table to what *both* channels say on every write: the preset first, then the term. That is order-independent and repeatable, so `?filter=mine&q=Export` opens the same rows whichever parameter is bound first; applying only the channel that changed would let the term be wiped by a preset arriving after it. Once the table and the channels are together, nothing on `active-preset` means "by no named filter" and leaves the term in effect, and nothing on `search-term` means "searched for nothing" and leaves the preset applied. A filter the user saved *with* a term is named by the two channels together, which is exactly what the binding publishes when it is applied.
- **Which term is compared** (`NamedFilter.matches`): a named filter's search term takes part in the match only when the filter *defines* one. A `<preset>` never does — `DeclaredFilters` builds every declaration with no term — so it matches on its column criteria alone and survives a search. A filter the *user* saved on the bar captures the text that was searched when they saved it, and therefore matches only while exactly that text is searched for again: the term is one of the things it was saved as. Both can match at once — saving "the preset, searched for X" yields a filter whose columns are the preset's — and then the one naming the term wins, because it describes the displayed rows completely while the preset describes only their columns; among equally specific matches the offered order decides, so a preset still wins over a saved filter with the same criteria and no term. The other way round, picking a preset replaces the whole filtering, the search term included — which for a preset means the search field is cleared. A preset declaring no criterion at all (the "All" chip) matches exactly while no column is filtered, whether or not a search is running.
- **The binding follows the `TableView`, not the bar**, so both channels work for a table that displays no bar at all: an input elsewhere — a `<value-input value="searchTerm" type="tl.core:String"/>` — searches it, and several tables bound to one search channel are searched together.
- Demo: *Object list* (`views/tickets.view.xml` in `com.top_logic.demo.react`) — the Open list declares three presets over its computed `comments` / `commentedByMe` columns, opens filtered by `initial="mine"`, and binds both channels to the query parameters `filter` and `q`; the Closed list beside it shows no bar and is searched through the same channel. *Attributes → Table* (`views/attributes.view.xml`) shows the criterion forms: a value, a case-sensitive regular expression, an inverted range, and a selection following the table's own selection channel.

## Exporting a table to Excel: `<export>`

`<table><export/></table>` - and in the same way `<tree-table><export/></tree-table>` - offers "Export to Excel" in the toolbar of the element the table is displayed in - the panel around it - as a command of the `export` clique, so it sits in the *Export* menu - first, ahead of whatever else the panel exports (`CommandScope.addCommandFirst`). A table without `<export>` offers no export; a table outside an element with a toolbar has nowhere to offer it (logged at info level).

```xml
<panel>
  <table types="demo.react:Demo" filter-bar="true">
    <columns>
      <column attribute="name"/>
      <column attribute="amount">
        <export-renderer class="com.top_logic.tool.export.FormattedValueExcelRenderer" format="#,##0.00 &quot;EUR&quot;"/>
      </column>
      <column attribute="email" export="false"/>
    </columns>
    <rows>all(`demo.react:Demo`)</rows>
    <export download-name="#('Demo objects'@en, 'Demo-Objekte'@de)">
      <sheet-name><en>Demo objects</en><de>Demo-Objekte</de></sheet-name>
    </export>
  </table>
</panel>
```

- **What is exported is what the user sees** (`TableViewExcelExport`, `com.top_logic.tool.export.tableview`): the displayed columns in their display order and the displayed rows - filtered, searched (the filter bar's term and its presets included) and sorted as the table is. Columns, rows and every cell value are read from the `TableView` when the command runs, in the request (`snapshot`), so a background export touches no row object - no row being edited, no overlay - and changing the table while it runs does not change the file.
- **Columns that are no data are never exported, by identity**, whatever their position: a column that is not `Column#exportable()` - by default every column that is not `selectable()`, i.e. the per-row actions (activation button, row commands, the detail and delete buttons of a row-edit table) - and every column declared `export="false"`. The selection checkbox and the drag handle are no columns at all.
- **A cell is written from the column's typed value** by an `ExcelCellRenderer` - the classic table export's renderers, run without a classic `TableModel` (`RenderContext.model()` / `modelColumn()` are `null`, `resourceProvider()` labels collection elements). The renderer is the declaration's `<export-renderer>`, otherwise the one of the value type in the order the classic generic columns use (`ColumnExport.rendererFor`): a `<column-info>` annotation's `excelRenderer`, for a text shown with `mark-invisible` one that names its invisible characters as the column does, the format a single primitive value is displayed in - a number with an annotated pattern (`FormattedValueExcelRenderer`), a date as its display format shows it (`DateExcelCellRenderer`: the displayed day without a time, Excel's built-in date-and-time format, the time of day alone, or the Excel equivalent of an annotated pattern) -, the renderer `LabelProviderService` registers for the type, and the default, which keeps numbers and dates typed and writes everything else as its label. `export="false"` and `<export-renderer>` are available on every column kind (`ColumnExportConfig`); embedded columns take them from their nested declarations, `<dynamic-columns>` for all of its columns.
- **Color roles become fills**: a heading is filled in its column's `header-role`, a data cell in its own `cell-role`, else in the `row-role` of its row - the cell's role wins, as in the table -, and a cell without a role is not filled (`TableViewExcelExport#setRoleFills`, `TableView#cellColor` / `#rowColor`, `ColumnView#headerRole`). The fill is the tinted surface of the role in the light default mode of the design system (a workbook has no dark mode): the design system's build writes it from its token definitions into `/style/tl-design-system/role-fills.properties`, read by `RoleFills` (`com.top_logic.layout.react.theme`); `neutral` has no fill. Cells of one role share one cell style of the workbook (the style cache of `POIExcelValueSetter`); a renderer's own background is kept.
- **The alignment of a column is kept** (`Column#alignment`: the declared [`align`](#column-alignment), else what the type decides): its heading, its cells and its aggregates stand on the same side in the sheet as in the table. A cell Excel aligns that way by itself gets no alignment - a number at the end, a text at the start -, a number or a date at the start and a text at the end do; an alignment set by an export renderer or a template is kept.
- **Grouping and trees become an outline of the sheet**: a group header is written as a bold row "value (count)" with the column aggregates beside it - each written like a data cell of its column (`Aggregator#exportValue`): a number as a number in the format of the column, a text as text, no aggregate as an empty cell -, its members grouped below it at outline level 1, and a tree node at the level of its depth. Nothing is left out for being collapsed: every row is written visible at its outline level, also the rows a collapsed group or tree node hides in the table (`TableView.allRows()`); no group of the outline is marked collapsed, the reader folds them with the outline buttons. (A tree whose node set cannot be enumerated - `TreeStructure.isFinite()` false - exports its displayed nodes.) The header row is frozen together with the table's fixed columns (`freeze-header`) and offers Excel's filter (`auto-filter`).
- **A `<tree-table>` exports its tree** as such an outline: every row visible at the level of its depth, also the rows below a closed row - the whole tree, so the export computes the children of every row, opened or not. A tree table declared `canExpandAll="false"` - a tree too large or unbounded to compute completely - is not finite: it exports only the rows it displays, the open ones at their depth. Sorting and filtering apply as displayed: siblings in the sorted order, a filter keeping the matching rows and their ancestors.
- **Options**: `download-name` (a TL-Script expression over the table's `inputs`, which it sees as variables like `<rows>` does; default "date Export data (application)", the classic default), `sheet-name`, `template` (a workbook in `WEB-INF/reportTemplates/excel`, filled into the named or first sheet; never streamed; it decides the format),  `autofit-columns` (otherwise the displayed column widths), `streaming` (SXSSF, constant memory, no rich text in cells), `progress-threshold` (default 1000) plus everything a view command has - `label`, `image`, `clique`, `executability`, ... The format comes from one source - the template where there is one, otherwise the download name (`.xls` for the legacy format) - and the file name is made to end in its extension, ignoring case (`POIUtil.withExcelExtension`). The config is typed, so the in-app view editor offers all of it. The export exists only as the `<export>` of a `<table>` or a `<tree-table>` (`AbstractTableElement.Config.getExport()`, contributed by `AbstractTableElement.contributeExportCommand`): configured as a command of its own, it is a configuration error.
- **Long exports run in the background**: from `progress-threshold` rows on, the file is written on a worker thread by a `JobRunner`, while a dialog shows a `ReactJobStatusControl` with the row count and a cancel button; the dialog closes and the browser saves the file once it is written, a failure stays visible in the dialog. Smaller tables are exported in the request.
- **The row-edit table** (`row-edit` inside a `<form>`, the successor of the classic `GridComponent`, also as a `<tree-table>`) offers the same export, in view and in edit mode. In edit mode the rows are the form's `TLObjectOverlay`s, so the file holds the values as currently edited, saved or not - what the classic grid exported from its form fields.
- **Delivering the file** goes through `SSEUpdateQueue.deliverDownload(BinaryData)`: the window keeps the file under a random key and sends a `DownloadEvent`, on which the client (`bridge/download.ts`) fetches `react-api/download` - once - as an attachment (`ContentDisposition`). A file the client does not fetch is given up after `DOWNLOAD_TIMEOUT` (5 minutes), and the oldest beyond `MAX_PENDING_DOWNLOADS` (10) per window; `deliverDownload(data, discard)` releases it then, or once it is sent - the export deletes its temporary file that way. Every command that produces a file for the user uses this path.

`<download/>` (`DownloadAction`) is the same delivery as an action of a command chain: it hands the value it processes - by default the result of the enclosing action, see [`value`](doc:view-layer/commands#actions-processing-one-value-value); a `BinaryData`, as `excelFile(...)`, a document template or a file attribute yields it - to the browser. `file-name` computes another name, a script over the arguments of the chain and the action's `inputs`; no file at all, or a value that is no file, ends the command with a message instead of doing nothing.

```xml
<generic-command clique="export" placement="TOOLBAR">
  <label><en>Priority summary (Excel)</en></label>
  <execute-script function="excelFile(name: 'summary', content: [excelSheet(content: [['Priority', 'Objects']])])">
    <with-result>
      <download/>
    </with-result>
  </execute-script>
</generic-command>
```

Demo: *Attributes* → *Table* (export with an export renderer and two suppressed columns, followed by a script-built "Priority summary (Excel)" report) and *Attributes* → *Editable table* (`com.top_logic.demo.react`, `views/attributes.view.xml`); a tree table: *Drag and drop* → *Tree table* (`views/demo/dnd-demo.view.xml`).

## Pinned columns

`Column.pinnedEnd()` keeps a column at the end of the table: it is rendered behind every other column and stays fixed to the right edge while the table scrolls horizontally — the place for what acts on a row (the per-row buttons) rather than for what the row *is*. `DefaultColumn.builder(name, value).pinnedEnd(true)` is how a column author asks for it; there is no `.view.xml` attribute.

- A pinned column is the table's own, not part of the arrangement the user makes: it is neither `frozenEligible()` nor `selectable()` (`DefaultColumn` enforces both, whatever they are set to), so the column selection does not offer it, `setColumnOrder` / `moveColumn` leave it where it is, `resizeColumn` and `setColumnVisible` decline it, the frozen prefix counts only the columns in front of it, and the rows cannot be grouped by it.
- `DefaultTableView` normalizes the column order whenever it is set — by the caller, by a restored personalization, by a column selection — so the pinned columns trail it. Every consumer sees that one order: `columns()` lists them last with `ColumnView.pinnedEnd()` set, and `frozenColumnCount()` never reaches into them.
- `TableViewControl` pushes the flag as the per-column `pinnedEnd` state. The client (`TLTableView.tsx`) renders such a cell `position: sticky` with a `right` offset of the widths of the pinned columns behind it plus the reserve the row ends with — in the header the measured scrollbar width, which the header has no vertical scrollbar of its own for, and where the table does not end in a pinned column the column button's width in header and body alike. A table ending in a pinned column has a heading without a label there, so the column selector's cog sits in that heading and the pinned column reaches the right edge. Rows and header row fill the table when the columns are narrower than it; the last *unpinned* column grows into the space left over, in the heading exactly as in the rows. A pinned cell keeps its width, offers no resize handle and no drag, and the header menu offers it neither the freeze boundary, nor a grouping, nor the fit to content.
- `Column.cssClass()` (`DefaultColumn.Builder.cssClass(String)`) names a class the client puts on every cell of the column, its heading included — how the column presents its cells, as opposed to the per-row `cssClass(R row)`. `RowCommandColumn` uses it to drop the text padding and center its frameless button.
- Every unpinned column can be fitted to its content: "Fit width to content" in the header menu, or a double-click on the column's resize handle, sets the width the heading and the rendered cells need and persists it through the same `columnResize` command a drag ends with. Only the rows currently in the DOM are measured, so the fit follows what is displayed, as the virtual scroller renders it.

## Fixed columns in a narrow table

`fixed-columns="1"` on a `<table>` or `<tree-table>` freezes its leading columns, here the first one: on a phone the column naming the row stays in view while the others are swiped sideways. The user changes the count in the column menu (*Freeze up to here*) or by dragging a heading across the frozen boundary. Only a count the user chose that differs from the configured one is stored with the table's personalization (`TableViewState#isFrozenCountPersonal()`): a user who never changed it follows the configuration, also when `fixed-columns` is changed later, and a user who set it back to the configured count, or reset the arrangement of the table, follows it again.

The frozen columns, the selection column in front of them and the pinned columns stay in place while the rest scrolls sideways. Together they take at most half of the table's width (`MAX_FIXED_SHARE` in `fixedColumns.ts`), so that the scrolling columns keep room - on a phone as in a narrow pane or window on the desktop. Where they would take more, the table releases columns from fixing until they fit: first the frozen columns, the last one first, then the pinned columns, the first one first. The last pinned column stays fixed, as its heading holds the column button, and so does the selection column. A released column scrolls with the others in its place; nothing of the arrangement changes, and the columns are fixed again as soon as the table is wide enough. The column menu and the column selection show the frozen columns as the user arranged them.

## Rearranging columns in the header

The user arranges the columns in the header itself, by mouse and by keyboard, and the same gesture freezes and releases a column: the frozen columns are the first ones of the table, so a position next to the freeze line can belong to either block.

- **Drag**: a heading is dragged onto another one and lands on the half of it the pointer is in. A drop behind the last frozen column freezes the dragged column; a drop in front of the first movable one releases it - the same place, a different state, told apart by the side of the drop. While the drop would change the freezing, the headings of the target block are highlighted (`data-tl-state~="drop-target"`); within its own block the column only shows the insertion mark. A drop at the column's own place in its own block sends nothing.
- **Keyboard**: Alt + Left / Right on the sort button, the filter button or the width handle of a heading moves the column by one place and announces it. At the freeze line the step changes the block and keeps the place: Alt + Left on the first movable column freezes it (also in a table with no frozen column), Alt + Right on the last frozen one releases it. Shift + F10 still opens the heading menu.
- **One command**: both gestures send `columnMove` (`column`, `targetIndex`, `locked`, `visible`) to the `TableViewControl`, which sets the position and the freezing in one step. `targetIndex` is the place in the displayed column list after the column has been taken out. The server declines the move of a pinned column, of one outside the user's arrangement (such as the detail column of a form row table) and of a hidden one; the client offers neither drag nor Alt + arrow for a column whose state says `reorderable: false`, and takes no step onto a pinned column. The former `columnReorder` command is gone.

## Drag and drop of table rows

A `<table>` declares that its rows may be dragged, and what it accepts a drop of. Both are declarations of the table, so a drag between two tables needs no code on either side:

```xml
<table rows="…" selection="ticket" types="demo.tickets:Ticket">
    <drag kind="ticket"/>
    <drop accept="ticket">
        <with-transaction>
            <execute-script function="$objects.foreach(t -> $t.set(`demo.tickets:Ticket#status`, `demo.tickets:TicketStatus#closed`))"/>
        </with-transaction>
    </drop>
</table>
<table rows="all(`tl.accounts:Person`)" types="tl.accounts:Person">
    <drop accept="ticket" target="row" as="tickets" target-as="person">
        <with-transaction>
            <execute-script function="$tickets.foreach(t -> … $person …)"/>
        </with-transaction>
    </drop>
</table>
```

- **`<drag/>`** makes the rows draggable. Dragging a selected row drags the whole selection, an unselected row drags itself — and the selection is read on the server, so a selection reaching beyond the rendered row window is dragged completely. `kind` classifies the drag with a free name the application chooses (`ticket`, `assignment`, …); without it, the drag has no kind. `row-executability` decides per row, with the row as the rules' input, which a script rule sees as `$row` (renamed by the table's `row-as`); the rules in the drag's own `executability` decide for the table as a whole. Both see the values of the drag's `inputs`, named after their channels (or their `as`), in the notation of a command: `inputs="sprint, editMode as editing"`. They are followed live: a new value of any input decides anew. Two inputs of the same name, or an input named like the row, are a configuration error.
- **`<drop>`** is a list, so a table can accept several kinds of drag, and accept one kind on its rows and another as a whole. `accept` lists the kinds it takes, comma-separated (`accept="ticket, milestone"`); a drag without a kind or of an unlisted kind is refused. Without `accept`, the drop takes every drag, of any kind or none. Kinds are compared literally, so a drag and the drops meant to take it agree on the spelling. What a drop takes beyond the kind — only objects of a certain model type, say — is decided by its `refuse-if`, e.g. ``refuse-if="$objects.filter(o -> !$o.instanceOf(`demo.tickets:Ticket`)).size() > 0"``. `target` is `table` (default), `row` or `ordered`, and decides which objects the drop refers to at its place — its *references*.

  **The arguments of a drop** are the list of dragged objects, named `objects` (renamed with `as`) and its main argument, their paths, named `paths` (renamed with `paths-as`), and the references of the drop, each named after the reference (renamed with `target-as`, `before-as`; see [named arguments](doc:view-layer/commands#a-command-is-a-chain-of-actions-over-named-arguments)). `refuse-if` and the action chain see the same arguments, as variables without declaring them (`DropArguments`):

  | `target` | applies | arguments | renamed by |
  |---|---|---|---|
  | `table` | anywhere on the table | `objects`, `paths`, `target` (always `null`), `x`, `y` (always `null`) | `as`, `paths-as`, `target-as`, `x-as`, `y-as` |
  | `row` | onto the row under the pointer | `objects`, `paths`, `target`: the row dropped on, `x`, `y` (always `null`) | `as`, `paths-as`, `target-as`, `x-as`, `y-as` |
  | `ordered` | between two rows (insertion line); beside the rows appends | `objects`, `paths`, `before`: the row to insert before, `null` at the end | `as`, `paths-as`, `before-as` |

  `paths` holds one list per dragged object, in the order of `objects`: the objects from the topmost displayed node of the tree it is dragged from down to the object itself. An object displayed at several places of a `<tree>` or a `<tree-table>` - a part used in two assemblies - is thereby known with the place the user dragged it from: `$paths.map(path -> $path[0])` are the top-level nodes, and the element before the last one of a path is the parent the user saw. A hidden root is not part of a path. An element without a tree - a `<table>`, a `<data-grid>` - has no parents to tell: each path is the object alone, so a drop treats all sources alike. Two arguments of the same name, the names of the `inputs` included, are a configuration error; a drop with another argument or an input called `paths` names the paths differently.

  `x` and `y` are the coordinates of the point a drop is made at, a part of the protocol every drop on an element as a whole or onto an item has. Only an element displaying its items on a surface reports a point — a `<flow-diagram>`: relative to the upper left corner of the node dropped on, or to the origin of the diagram for a drop on the diagram as a whole, in diagram units, independent of zoom and scrolling. A table, a tree and a data grid have no surface; there both are `null`.

  `refuse-if` computes why the drop must not be made: no value or `false` accepts the drop, `true` refuses it with a generic reason, a resource key or a text refuses it with that reason — the interpretation of `<disabled-if>`. A name for a reference the drop's target does not have — `before-as` on a `table` or `row` drop, `target-as`, `x-as` or `y-as` on an `ordered` drop, `parent-as` on any table drop (a flat list has no parent; see [tree nodes](#drag-and-drop-of-tree-nodes)) — is a configuration error, as is `target-executability` on anything but a `row` drop.

  **The state of the view**: a drop names any number of channels as its `inputs`, like a command. Their values are further arguments, after the references, each named after its channel (or its `as`: `inputs="shown as diagram, editMode"` makes them `$diagram` and `$editMode`). The `executability` rules decide over these values for the element as a whole, the `target-executability` rules see them beside the target, and `refuse-if` and the action chain next to the dragged objects, so a drop can refuse what the view already shows: ``<drop accept="ticket" inputs="pinned" refuse-if="$objects.containsSome($pinned)">``.

  The element content is the action chain, declared exactly as a `<generic-command>` declares its actions. Where the references are needed as channel state as well — a dialog the chain opens bound to the row dropped on, say — `target-channel` and `before-channel` write them to a channel *before* the actions run; the same restrictions by `target` apply to them. Nothing about a drop is implicit: a drop that changes persistent state wraps its script in `<with-transaction>`, as any other command does.
- **Which drop applies**: the declared drops are tried in declaration order, and the first one that accepts the drop where it was made applies it. A drop is skipped where it does not accept the drag's kind, where it has no location at the place of the drop — a `row` drop beside the rows, an `ordered` drop in the middle third of a row —, and where its `executability`, `target-executability` or `refuse-if` refuses; a refusal hands the drop on to the next declared one. So a `row` drop declared before a `table` drop takes a drop on a row and leaves a drop beside the rows, or one the row drop refuses, to the table drop; a `table` drop declared first takes every drop of its kinds, the rows included. Where no drop accepts, the first refusal is shown.

A **reorderable table** declares an `ordered` drop; next to a `row` drop, a row is split into thirds. Declared first, the `ordered` drop takes the upper and lower thirds and the place beside the rows, and the `row` drop the middle third — and every insertion the `ordered` drop refuses; a `row` drop declared first would take the whole row:

```xml
<table rows="$sprint.get(`demo.tickets:Sprint#tickets`)" types="demo.tickets:Ticket">
    <drag kind="ticket"/>
    <!-- Reorder within the list: insert the dragged tickets before the row `before`. -->
    <drop accept="ticket" target="ordered" as="tickets"
        refuse-if="$tickets.containsElement($before)">
        <with-transaction>
            <!-- Take the tickets out, then insert them at the index of `before`, at the end without one. -->
            <execute-script inputs="sprint" function="{
                $sprint.remove(`demo.tickets:Sprint#tickets`, $tickets);
                list = $sprint.get(`demo.tickets:Sprint#tickets`);
                $sprint.add(`demo.tickets:Sprint#tickets`, if($before == null, $list.size(), $list.elementIndex($before)), $tickets);
            }"/>
        </with-transaction>
    </drop>
    <!-- Drop onto a row: make the dragged tickets sub-tasks of the ticket dropped on. -->
    <drop accept="ticket" target="row" as="tickets" target-as="parentTicket">
        …
    </drop>
</table>
```

**Acceptance is decided twice, on purpose.** The server sends the client the kinds the table's enabled drops accept, or that it accepts any drag (`dropAcceptsAny`, `dropAccepts`). A drag carries its kind in its payload and as an empty `dataTransfer` entry `application/x-tl-drag-kind.<kind, lower-cased>`, the one part of a drag a `dragover` handler can read. While a drag moves, the client compares that entry against the accepted kinds alone — no round trip; a drag without a kind passes only a table accepting any drag — and asks the server for the verdict on the place under the pointer (`dropProbe`). The client reports that place only as the row and its zone (`zone`: `upper`, `middle`, `lower`, or `none` beside the rows); how it splits a row follows the modes the table's enabled drops announce (`dropModes`: `control` for a `table` drop, `onto` for a `row` drop, `ordered` for an `ordered` drop) — a row is a whole for `onto` and has no zones for `control` alone. The server resolves the place per mode into a location (`DropLocation`: `Control`, `Onto` the row, `Insert` before a row), picks the drop as above, and answers with the marker to draw (`marker`: `into` highlights a row, `control` the table, `before`/`after` draw an insertion line; `markerKey` names the row). When the drop arrives, the server matches the kind again, per declared drop, and the receiving table refuses a drop of a kind it never offered: the client-side check narrows the gesture for the user, it does not decide it. The dragged objects are resolved by the control the drag started in, from its own row keys, so no wire value can designate an object neither table displays.

**Recording**: a drop is recorded as the `drop` the client sent, the session-bound ids replaced: the control the drag started in by its address, the dragged rows by the keys of their objects in that control, the row dropped on by the key of its object, the zone as it was. A replay resolves them back to the ids of the replaying session, so it replays after sorting, filtering and in a fresh session, at the same row and zone; a dragged row or a target row that is not displayed then fails the replay. The replayed drop names its source control and is decided like a drop made by hand, see [object ids and keys](doc:view-layer/headless-interface#object-ids-and-keys).

**The protocol underneath** (`com.top_logic.layout.react.control.dnd`) has a mode per `target`: `DropMode.CONTROL` (`table`), `ONTO` (`row`) and `ORDERED` (`ordered`, an insertion among the rows); a `DropTarget` written in Java offers them to `TableViewControl.setDropTarget(…)`. In the view layer, a declared drop's `DropSignature` fixes its mode and its references (`DropReference.TARGET`, `DropReference.PARENT`, `DropReference.BEFORE`, and the coordinates `DropReference.X`, `DropReference.Y`, which have no channel; a table's `ordered` drop is `DropSignature.ORDERED_LIST`, a tree's `ORDERED_TREE`), which `DropBinding` reads from the location for the arguments of `refuse-if` and the actions, and for the channels. A target announces its modes (`DropTarget.dropModes()`), and the client splits a row accordingly: `ordered` alone into an upper and a lower half, `onto` alone not at all (the whole row is its middle), both together into thirds. A flat table resolves an insertion as in a flat list (`DropLocation.Insert(parent, before)` with `parent` null): the upper part of row X inserts before X, its lower part before the data row following X (`before` null below the last one), and a drop beside the rows at the end; the marker is a line before X, after X, or after the last row. `DropTarget.check(DropRequest)` picks the operation and returns `DropVerdict.accepted(location)`; `onDrop(DropEvent)` then receives that location. A client displaying its items on a surface adds the point of the drop to the arguments of the drop and of the probe (`x`, `y`, `DropArguments.getX()` / `getY()`; on the client `putDropPoint` of `tl-react-bridge`); `DropSupport` attaches it to the locations `Control` and `Onto` (`DropLocation.at(DropPoint)`, read by `DropLocation.point()`), an `Insert` has none.

A table whose rows form a tree resolves its drops by the rules of a tree instead, see [drag and drop on a tree table](doc:view-layer/tree-tables#drag-and-drop).

`<drag>` and `<drop>` apply to the read-only table. A table or tree table in edit mode (`row-edit`) renders through `RowSetTableControl`, a control of its own whose rows take part in no declared drag and drop, so declaring either there is reported as a configuration error. The one drag it offers is its own: the rows of an ordered reference are dragged into another order while they are edited (an `ordered` drop within the table, see [forms](doc:view-layer/forms)).

**Moving a row by the keyboard.** Alt + Up / Down on the grid moves the cursor row before the row above or behind the row below, in every table that drags its rows and takes their kind back in an `ordered` drop - a `<table>` with `<drag>` and a `<drop target="ordered">` of the same kind as well as the table of an ordered reference. The move is the drop the mouse would make there (`TableViewControl.CMD_MOVE_ROW`, `DropSupport#dropOwn`): the same check decides it and a refusal is reported with the same message; the cursor follows the row. Only there the overview of the keyboard shortcuts lists the keys ("Move the row"); a table without such a drop leaves them to the enclosing scope.

**Files from the desktop.** Beside `<drop>`, a `<table>` takes files dragged from outside the browser with `<file-drop>`, on the table as a whole, on a row or between the rows (`target` `table`, `row`, `ordered`); see [dropping files](doc:view-layer/file-drop).

## Drag and drop of tree nodes

A `<tree>` takes files from the desktop with `<file-drop>` on the same places as dragged objects: the tree as a whole, a node or a place among the nodes (`target` `tree`, `node`, `ordered`); see [dropping files](doc:view-layer/file-drop).

A `<tree>` declares `<drag>` and `<drop>` exactly as a table does, and takes part in the same protocol: a node dragged out of a tree is dropped on a table, a row dragged out of a table on a tree. What is dragged are the *business objects* of the nodes — the objects the tree's `children` function works on —, never the nodes.

```xml
<tree root="all(`demo.tickets:Project`).firstElement()"
    children="$node.get(`demo.tickets:Item#children`)"
    selection="selectedItem"
>
    <drag kind="item">
        <node-executability>
            <disabled-if expr="$node.get(`demo.tickets:Item#locked`)"/>
        </node-executability>
    </drag>
    <!-- Move nodes: insert the dragged items under `parent` before its child `before`. -->
    <drop accept="item" target="ordered" as="items"
        refuse-if="$parent.recursion(p -> $p.container()).containsSome($items) || $items.containsElement($before)"
    >
        <with-transaction>
            <!-- Take the items out of their containers, then insert them at the index of `before`, at the end without one. -->
            <execute-script function="{
                $items.foreach(i -> $i.container().remove(`demo.tickets:Item#children`, $i));
                children = $parent.get(`demo.tickets:Item#children`);
                $parent.add(`demo.tickets:Item#children`, if($before == null, $children.size(), $children.elementIndex($before)), $items);
            }"/>
        </with-transaction>
    </drop>
    <!-- Drop a ticket dragged out of a table onto a node: assign it to the node's item. -->
    <drop accept="ticket" target="node" as="tickets" target-as="item">
        …
    </drop>
</tree>
```

- **`<drag>`** makes the nodes draggable; dragging a selected node drags the whole selection, including selected nodes in collapsed subtrees. `node-executability` decides per node, over the node's object, which a script rule sees as `$node` (renamed by the tree's `node-as`), beside the values of the drag's `inputs` — a node the rules refuse offers no drag, and a selection including it is refused as a whole.
- **`<drop target="…">`** is `tree` (default), `node` or `ordered`:

  | `target` | applies | arguments | renamed by |
  |---|---|---|---|
  | `tree` | anywhere on the tree | `objects`, `paths`, `target` (always `null`), `x`, `y` (always `null`) | `as`, `paths-as`, `target-as`, `x-as`, `y-as` |
  | `node` | onto the node under the pointer, in any part of it | `objects`, `paths`, `target`: the object of the node dropped on, `x`, `y` (always `null`) | `as`, `paths-as`, `target-as`, `x-as`, `y-as` |
  | `ordered` | at a place among the nodes | `objects`, `paths`, `parent`: the object whose children the dropped objects become, `before`: the child they are inserted before, `null` for an insertion as the last children | `as`, `paths-as`, `parent-as`, `before-as` |

  `paths` are the places the dragged nodes were dragged from, see [the arguments of a drop](#drag-and-drop-of-table-rows). A drop works with the place where the object alone does not tell enough. Here a part used in several others is displayed below each of them, and dropping it orders its replacement at the place it was dragged from; a place inside a sealed part is refused, while the same part dragged from another place is accepted:

  ```xml
  <tree root="`demo.dnd:Part`" children="…" parents="…">
      <drag kind="part"/>
  </tree>
  <table rows="all(`demo.dnd:Replacement`)" types="demo.dnd:Replacement">
      <drop accept="part">
          <!-- The parts above the dragged one are its path without the last element. -->
          <refuse-if>{
              sealed = $paths.map(path -> $path.subList(0, $path.size() - 1)
                  .filter(p -> $p.get(`demo.dnd:Part#sealed`) == true)).flatten().firstElement();
              if($sealed != null, #('Nothing inside "{0}" is replaced on its own: it is sealed.'@en).fill($sealed.get(`demo.dnd:Part#name`)), null);
          }</refuse-if>
          <with-transaction>
              <!-- One replacement for each place dragged, also for two places of the same part. -->
              <execute-script function="$paths.foreach(path -> new(`demo.dnd:Replacement`).set(`demo.dnd:Replacement#path`, $path))"/>
          </with-transaction>
      </drop>
  </table>
  ```

  With the bearing dragged out of the pump's motor, `objects` is `[bearing]` and `paths` is `[[pump, motor, bearing]]`. The React demo shows it in "Drag and Drop", tab "Paths".

  The optional channels `target-channel`, `parent-channel` and `before-channel` publish the same references as channel state. Where a form with unsaved input depends on one of them, the user is asked first: the drop is made as a whole after *Discard* or *Save*, unless it is refused or one of its objects is deleted by then, and not at all after *Cancel*.

  For an `ordered` drop the client splits a node X into thirds: the **upper third** inserts before X among its siblings (`parent` = parent of X, `before` = X, an insertion line above X); the **middle third** inserts into X as its first children (`parent` = X, `before` = the first child of X or `null`, X highlighted); the **lower third** inserts as the first children of X where X is expanded and has children, and after X among its siblings otherwise (`before` = the sibling following X, `null` after the last one; an insertion line below X). **Beside the nodes** the drop appends to the top-level nodes (`parent` = the object the tree is built from, `before` = `null`; the tree as a whole highlighted). The parent of a top-level node is the object `root` computes; where that object is itself displayed as a node, its own parent is `null`. Children are taken in the order the `children` function returns them, so the action chain inserting before `before` changes exactly the list `children` reads. A collapsed node the drag rests on in its middle third is expanded after a moment, so a drop can reach into it.
- A `node` drop alone does not split a node; next to an `ordered` drop the declared order decides, as for a table: an `ordered` drop declared first takes the middle third as an insertion into the node and hands it to the `node` drop only where it refuses, a `node` drop declared first takes the whole node.
- `parent` belongs to a tree's `ordered` drop only: `parent-as` or `parent-channel` declared on a `tree` or `node` drop, or on any drop of a `<table>`, is a configuration error, as is `target-as` or `target-channel` on an `ordered` drop and `target-executability` on anything but a `node` drop.
- **The protocol underneath** is the table's: `ReactTreeControl.setDragSource(…)` / `setDropTarget(…)`, the client-side node id as the item key, `DropLocation.Insert(parent, before)` with business objects, the markers `before`/`after`/`into`/`control`, and drops recorded with the keys of the dragged and the target node. The place a drop is made at is resolved by the rules of a `TreeDropPlace`, which a [tree table](doc:view-layer/tree-tables#underneath) shares; applying and probing a drop is shared (`DropSupport`).
