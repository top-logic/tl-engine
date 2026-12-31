---
description: Read before configuring a <tree-table> in a .view.xml - a table whose rows form a tree (root and children functions, columns, selection, selecting a node with its subtree in selection-mode="multi" (the checkbox cycle, the header checkbox, <subtree-selection-filter> and <subtree-selection-stop>, rows that cannot be selected at all: <selectable>), expansion and initial-expansion-depth, row-role and row-class, showing a node in the tree column with a display), editing its rows in a <form> (row-edit="ALL|SELECTED", rows joining the edit when displayed, the tree showing the edited state, adding a child of the selected row with <add-child create-type="..." insert="..."> and parent-as / child-as, copying a row as its next sibling with Copy, deleting rows with on-remove="DELETE") - or drag and drop on it (<drag>, <drop target="ordered"> with the arguments objects / parent / before and as / parent-as / before-as) or files from the desktop (<file-drop>), and before touching TreeTableElement, AbstractTableElement, TreeFunctions, RowTree, TreeRowArrangement, TreePlaces, ChildRowCreation, RowCreation, RowHierarchy, SubtreeSelection or TreeDropPlace.
order: 65
---

# Tree tables

A `<tree-table>` is a table whose rows form a tree: each object is a row with the columns of a [table](doc:view-layer/tables), its children are the rows below it, indented and opened by the toggle in front of the first column. The tree is computed exactly as a `<tree>` computes it, the table around it is configured exactly as a `<table>` is.

```xml
<tree-table
    root="all(`demo.tickets:Project`).firstElement()"
    children="$node.get(`demo.tickets:Item#children`)"
    parents="$node.get(`demo.tickets:Item#parent`)"
    observed-types="demo.tickets:Item"
    selection="selectedItem" selection-mode="multi"
    types="demo.tickets:Item" personalization-key="project-items"
>
    <columns>
        <column attribute="name"/>
        <column attribute="dueDate"/>
    </columns>
</tree-table>
```

- **The tree**: `root`, `children`, `parents`, `node-as` and `canExpandAll` are the properties of a `<tree>` (`TreeStructureConfig`), compiled and evaluated by the same `TreeFunctions`. Its scripts see the inputs, and `children` and `parents` the object of the node as `$node` (renamed by `node-as`), while the scripts of the columns see the same object as the row, `$row` (renamed by `row-as`; see [which names a script sees](doc:view-layer/channels#which-names-a-script-sees)). The object `root` computes is not displayed; the objects `children` returns for it are the top-level rows, and the rows are the objects `children` returns - so a cell, the selection channel, a drag and a drop all see business objects, never nodes. A row's children are computed when it is opened (and to tell whether it has any). The top-level rows are open when the tree table is displayed: `initial-expansion-depth` (default `1`) says how many levels are, `0` shows the top-level rows closed, `2` opens their children as well. It applies when the tree is built and when an input names another root, which starts the tree afresh; on every other update a row the user opened or closed keeps its state, and only rows of objects the tree had no row for are opened down to the depth.
- **Following the model** is that of a `<tree>`: the tree is held in a `DefaultTreeUINodeModel` kept in sync by the same `ObservableTreeModel` (through its `Display` seam), so a deleted object loses its row (also where a channel only the cells read changes first, see [selecting rows and nodes](doc:view-layer/tables#selecting-rows-and-nodes)), an object that appeared in a child list gets one, the rows the user opened stay open, and an input naming another root builds the tree anew. An object of an `observed-types` type that is created or changed while the tree table has no row for it is placed through `parents`: the row of what holds it now has its children computed again when that row is open, and a closed row computes them when it is opened (`parents` returns the list of all parents of an object with several, and each of them is treated so) - so `observed-types` requires `parents` (see [a tree follows the model it displays](doc:view-layer/tables#selecting-rows-and-nodes)). A row keeps its expansion and its selection through a rebuild, a sort, a filter and a move of its object to another parent, and its client-side id as long as it is displayed.
- **A row stands for a place, not for an object.** An object `children` returns for several parents has a row below each of them, as it has a node in a `<tree>`: each row is opened, selected and dragged on its own. The selection channel holds the object once, however many of its rows are selected. An object written to the channel keeps the row of it that is selected already, otherwise one of its rows is selected: the one below the first of its `parents` that leads to a place in the tree. A change of the object updates all its rows, its deletion removes all of them. The keys are managed by `TreePlaces`: the key of a row is its object, and a further row of the same object has a key of its own that follows the row when the tree changes. Java code takes the object of a key from `TreePlaces.object(key)`, never from the key itself.
- **The table**: `types` (or `types-expr`, see [types known only at runtime](doc:view-layer/tables#column-declarations)), `<columns>` (whose scripts see the row as `$row`, or by the name `row-as` gives it), `fixed-columns`, `selection`, `selection-mode`, `<on-activate>`, `activation-button`, `filter-bar`, `<presets>`, `active-preset`, `search-term`, `displayed-rows` (see [the displayed rows](doc:view-layer/tables#the-displayed-rows-displayed-rows)), `row-role` and `row-class` (with the `cell-role` and `cell-class` of its columns, see [marking rows and cells](doc:view-layer/tables#row-and-cell-roles-marking-rows-and-cells-by-their-data)) `<drag>` and `<export>` (the tree written as an outline, see [the export](doc:view-layer/tables#exporting-a-table-to-excel-export)) are those of a `<table>` (`AbstractTableElement.Config`), built by the same code (`AbstractTableElement.createTable`). Sorting orders siblings; a filter keeps the rows that match and their ancestors, all opened. A tree table has no `rows` and no `group-by`; its `row-edit` is described under [editing rows](#editing-rows).
- **Showing a node in the tree column**: the toggle stands in front of the first column, which shows what its declaration says. A node shown by its icon, a label of its own and a color role is a column over the row object with a [display](doc:view-layer/tables#displaying-a-cell-or-a-node-display-and-nodecontent) computing these parts - no column class of the application's own:

  ```xml
  <columns>
  	<computed-column name="device" value="$row">
  		<display class="com.top_logic.layout.view.element.ResourceDisplayByExpression"
  			label="$value.get(`my:Device#name`) + ' (' + $value.get(`my:Device#address`) + ')'"
  			role="$value.get(`my:Device#active`) ? null : 'warning'"
  		/>
  	</computed-column>
  	…
  </columns>
  ```

  The display leaves the click to the row (`link` is off by default), and the search of the tree table finds the row by the computed label.
- **Selection** works as in a `<tree>` (`TreeSelectionBinding`, shown on the rows through `TreeSelectionDisplay.of(TableViewControl, …)`): the channel holds the selected object, a set of them, or nothing, and an object written to it is revealed - the rows above it are opened (`TableViewControl#expandRows`), it is selected and its row scrolled into view; its row is found through `parents` where the tree table declares it, and by searching otherwise. When the selected object loses its row - deleted, or taken out of the child list it hung in, also while the tree table was off screen - the nearest remaining row above it becomes the selection and is written to the channel; where no row above it is left, the channel is cleared (see [selecting rows and nodes](doc:view-layer/tables#selecting-rows-and-nodes)).
- The control is the `TableViewControl` in tree mode, fed by a `TreeRowSource`; the source is the table's `RowHierarchy` (`TableView.hierarchy()`): which row holds a row, and the children of a row in display order, whether it is open or not.

## Selecting subtrees

A `<tree-table selection-mode="multi">` selects a node together with the nodes below it, as the tree table of the classic UI does. There is no switch for it: every multi-selecting tree table offers it.

- **The checkbox of a row cycles through four steps**: the first click selects the row, the second its subtree, the third deselects the row, the fourth everything below it. A row whose subtree has no node besides itself - a leaf, a stop row, see below - is selected completely with the first click and deselected with the second. Where only some of the nodes below a row are selected, a click toggles the row itself. A click into the row, `Ctrl`/`Shift` clicks and the keyboard select single rows as in every table.
- **The checkbox shows two facts.** Its mark tells about the row: a tick while the row is selected, a dash while it is not but some node below it is, nothing while neither is. Its fill tells about the nodes below the row: the box is filled while all of them are selected, and only outlined - border and mark in the colour of a ticked box - while not all are. So a row selected alone shows an outlined tick, a row selected with its whole subtree a filled tick, a row whose subtree below it is selected without the row a filled dash. A row without nodes below it shows an ordinary checkbox. The part `Checkbox` draws the outline (`outlined`, see [parts](doc:view-layer/parts)).
- **The checkbox of the header** selects the subtrees of all top-level rows and deselects every row of the tree, in both cases also the rows below closed rows; it is checked while the subtrees of all top-level rows are selected completely. `Ctrl+A` selects as the header does.
- **The channel** holds the set of the selected objects as for any selection, the objects below closed rows included.

What the subtree of a row is, two optional scripts decide. Both see the row as `$row` (renamed by `row-as`) beside the inputs of the tree table:

```xml
<tree-table selection="selected" selection-mode="multi" types="demo.assembly:Assembly"
    root="`demo.assembly:Assembly`"
    children="if($node == `demo.assembly:Assembly`, all(`demo.assembly:Assembly`).filter(a -> $a.container() == null), $node.get(`demo.assembly:Assembly#parts`))"
>
    <!-- An excluded assembly is skipped when the assembly above it is selected with its parts. -->
    <subtree-selection-filter>$row.get(`demo.assembly:Assembly#excluded`) != true</subtree-selection-filter>
    <!-- The selection of an assembly with its parts does not descend into a packaged unit. -->
    <subtree-selection-stop>$row.get(`demo.assembly:Assembly#packaged`) == true</subtree-selection-stop>
    <columns>…</columns>
</tree-table>
```

- **`<subtree-selection-filter>`**: a row for which it does not yield `true` is skipped by a subtree selection - it is not selected -, the rows below it are reached nevertheless.
- **`<subtree-selection-stop>`**: a row for which it yields `true` is a stop row. A subtree selection reaching it treats the row itself as the filter says, but does not descend into its children.
- **The subtree of a row X** consists of X and of all rows below X reachable from X without passing a stop row, as far as the filter accepts them. Without the scripts, every row counts. The stop is relative to the row the selection starts at: the subtree of a stop row is the stop row alone, and below a stop row a subtree is selected as anywhere else.
- **The two scripts do not restrict the selection of a single row**: the first click on its checkbox, a click into the row and the keyboard select a row on its own, also one the filter rejects and one below a stop row. A row that must not be selected at all is excluded by `<selectable>`: it has no checkbox, no gesture selects it, and a subtree selection skips it like a row the filter rejects, reaching the rows below it, see [rows that cannot be selected](doc:view-layer/tables#rows-that-cannot-be-selected-selectable).
- **Deselecting a subtree** deselects the row and every row below it, also rows the filter rejects and rows below stop rows that were selected on their own.
- **"Completely selected"** refers to the subtree in this sense: a row whose subtree is selected completely is checked, so that the next click deselects. A row without counting rows below it is completely selected as soon as it is selected itself, and a row selected outside the subtree of a row - one the filter rejects, one below a stop row - does not change what the checkbox of that row shows.
- **A tree whose nodes cannot all be enumerated** (`canExpandAll="false"`) is selected as far as it is loaded and opened: in it, a closed row counts as a leaf for a subtree selection, for the checkbox of a row and for the header, since the rows below it may be unbounded. Opening the row makes its children part of the subtree.
- **Underneath**: the rules are `SubtreeSelection` (`com.top_logic.table`) over the `RowHierarchy` of the table; `TableViewControl` sends the state of each row as `subtreeSelection` and receives a subtree selection as `CMD_SELECT_SUBTREE`. A row-editing tree table selects subtrees in view and in edit mode.
- Demo in `com.top_logic.demo.react`: *Demos → Subtree selection* (`demo/subtree-selection-demo.view.xml`) selects bicycle assemblies, with an excluded assembly and a packaged unit, and lists the selected objects beside the tree table. Its [context menu](doc:view-layer/commands#context-menus-context-menu) selects and deselects the subtree of the row it was opened on.

## Editing rows

A `<tree-table row-edit="ALL">` inside a `<form>` edits the values of its rows as a row-editing `<table>` does (see [tables](doc:view-layer/tables)): while the form is in edit mode, the cells show the inputs of their columns, the changes are buffered in the form and stored by its *Save*, discarded by its *Cancel*.

```xml
<form input="editAnchor">
    <tree-table row-edit="SELECTED" selection="selected"
        types="demo.tickets:Project,demo.tickets:Item"
        root="all(`demo.tickets:Project`).firstElement()"
        children="$node.get(`demo.tickets:Item#children`)"
        parents="$node.get(`demo.tickets:Item#parent`)"
    >
        <columns>
            <column attribute="name"/>
            <column attribute="dueDate"/>
        </columns>
    </tree-table>
</form>
```

- **Rows join the edit when they are displayed.** The edit session of the table reads no rows when the form enters edit mode. A row joins it when the table computes it - the top-level rows and those below open rows at once, the children of a row when it is opened in edit mode, also in a tree declared `canExpandAll="false"`: the row object of a node is then the buffer the session edits the node's object through (`RowSetEditSession#adoptRows`). A row that joins is no change: the form does not become dirty by opening rows, and saving stores the changes of the rows, nothing else - no row is written into the object holding it.
- **One attribute, resolved per row.** An attribute column (`<column attribute="…">`) is resolved against the `types` of the table, and each cell edits the attribute of its own row's type (`AttributeCellEditing`): a row whose type lacks the attribute shows an empty cell without input. A table over rows of several types therefore lists them all in `types`.
- **The tree shows the edited state.** In edit mode the tree is not observed: a change of the model or of an input made elsewhere does not change its rows, so the rows being edited stay where they are. Instead the tree follows the edits of the form: the `children` function is evaluated over the buffers of the form, so a row added to the buffered composition of its parent appears under it, and a removed row disappears (see [the tree in edit mode](#the-tree-in-edit-mode)). After *Save* or *Cancel* the tree follows the model again and takes up what changed meanwhile.
- **The place survives the switch.** Each switch between view and edit mode builds the table anew over the same tree: the rows keep their keys, made from the stored objects, the rows that were open stay open, and the selection channel is applied to the new table, so the selected row stays selected.
- **Selection** is that of a tree table, in both modes. The channel holds the stored objects of the selected rows, in view and in edit mode, as that of a row-editing `<table>` does (`RowChannelObjects`): a new row is selected in the table but not on the channel until it is saved, see [the selection of a table editing its rows](doc:view-layer/tables#the-selection-of-a-table-editing-its-rows). An object written to the channel is revealed and selected. With `row-edit="SELECTED"` exactly the selected rows are editable.
- **Adding and removing rows** is configured by `<add-child>` and `on-remove="DELETE"`, see [below](#adding-and-removing-rows); without them, the tree table edits the values of its rows only.
- **An object with several rows is edited once.** All its rows show the same buffer: a value entered in one row appears in the others, `row-edit="SELECTED"` edits all of them while one is selected, and deleting one removes the object with all its rows. *Copy* and *Add* act at the row the user chose: the parent is the one above exactly this row.
- **Without a form**, the rows are edited and saved one by one, as those of a [`<table>` without a form](doc:view-layer/tables#without-a-form-row-by-row); what this means for a new child is described [below](#a-new-child-without-a-form).
- **Configuration errors** as for a `<table>`: `row-edit` together with `edit-in-place`, a `<drag>` or a `<drop>` is reported (`AbstractTableElement#checkRowEdit`).
- **Underneath**, the table is the `RowSetTableControl` of a row-editing `<table>` (built by `AbstractTableElement#createRowEditControl`), which arranges its rows through a `RowArrangement`: a flat table through `ListRowArrangement`, a tree table through `TreeRowArrangement` over the `RowTree` the read-only tree table is built on as well. The arrangement creates the `TreeRowSource` of each table it builds with the expanded rows of the one before (`TreeRowSource#expandedKeys()`), maps a node to the buffer of its object while the session runs, and suspends the observation of the tree in edit mode (`ObservableTreeModel` catches up when it is attached again). The binding is a `QueryRowSetBinding` reading no rows and offering no create types, with the remove mode of `on-remove`; rows are created by the `ChildRowCreation` of `<add-child>` (`RowSetTableControl#setRowCreation`).
- **Container rows read-only.** `<row-editable>` on the tree table restricts the edit to the rows it accepts - the milestones below a scope, not the scope whose `name` the same column shows -, and a refused row cannot be removed; `<can-update>` on a column restricts one column. See [which rows and cells are edited](doc:view-layer/tables#which-rows-and-cells-are-edited-row-editable-and-can-update).
- Demo in `com.top_logic.demo.react`: *Tree grid* (`demo/tree-grid-demo.view.xml`) edits the milestones, deliverables and tickets of the project scopes - not the scopes themselves (`<row-editable>`), the due date of a milestone only until it is approved (`<can-update>`) -, once with `row-edit="ALL"` - adding milestones to a scope and deleting rows - and once with `row-edit="SELECTED"` - adding deliverables of a chosen type to a scope. Its tab *Row by row* edits the same rows without a form.

### Adding and removing rows

```xml
<form input="editAnchor">
    <tree-table row-edit="ALL" on-remove="DELETE" selection="selected"
        types="demo.tickets:Project,demo.tickets:Item"
        root="$project"
        children="$node.get(`demo.tickets:Item#children`)"
    >
        <inputs><input channel="project"/></inputs>
        <add-child
            create-type="if($parent.instanceOf(`demo.tickets:Item`) || $parent.instanceOf(`demo.tickets:Project`), `demo.tickets:Item`, null)"
            insert="$parent.add(`demo.tickets:Item#children`, $child)"
        />
        <columns>…</columns>
    </tree-table>
</form>
```

- **`<add-child>` adds a child of the selected row.** In edit mode, the *Add* command of the form (`RowSetTableControl#COMMAND_ADD_ROW`, contributed to the enclosing command scope as for a frameless row-editing `<table>`) adds a row below the selected row, its *parent*. While no row is selected, the parent is the object the tree's `root` function computes, and the new row is a top-level row. With more than one selected row, nothing is added.
- **`create-type`** computes the type of the new row from the parent - the variable `$parent`, renamed by `parent-as`, beside the inputs of the table: a concrete class is created directly; an abstract one stands for its concrete specializations the user may create in the parent, which the *Add* button offers in a menu (as the `create-type` of a row-editing `<table>`); nothing means the parent gets no child - the command is offered but not executable while it is selected. The same holds for a type that none of the compositions of the parent it fits into takes, because the user may not create it there or an [approval rule](doc:view-layer/access-control#approval-rules-commandapprovalservice) refuses it. The right in the parent decides, as it does for the save, not the right to create the type at all; only for a type that no composition of the parent can hold, the right to create it without a container decides (`RowSetEditSession#createTypes(Collection, TLObject)`). Anything else is an error naming `create-type`.
- **`insert`** puts the new row where the `children` function finds it: it sees the parent as `$parent` and the new row as `$child` (renamed by `child-as`), and typically adds the child to a composition of the parent. Both are buffers of the form - the parent the buffer its row is edited through, the child the buffer of the new transient object -, so the write is an edit like a [value listener's](doc:view-layer/forms#reacting-to-a-field-change-value-listeners) `$object.set(...)`: nothing is stored before *Save*, *Cancel* discards it. Both scripts read the objects as they are edited (they run in a `TracingScope` over the form's overlays).
- **After the insert** the children of the parent are computed again, the parent is opened, and the new row is selected - and edited, also under `row-edit="SELECTED"`. It is keyed by its new object until it is saved.
- **Saving** stores the new row once, as a part of the composition it was inserted into and in the context of the parent (`BufferSave`: a new object reached through a composition is created in it, whichever buffer reaches it first), together with the changed rows and the changed compositions of their parents. A parent that is no row - the object the tree is built from - is edited through `RowSetEditSession#editObject(TLObject)`: the object of the form through the form's own buffer, which the form stores, any other object through a buffer the session stores with its rows. The form and the session store through the one `BufferSave` of the form's save (`FormParticipant#announceBuffers(BufferSave)`, `BufferSave#store(List, TLObject, TLReference)`), so a new row that both hold is created once and written by both as the same stored object. The buffers keep the new rows until the transaction is committed, see [saving with an action chain](doc:view-layer/forms#saving-with-an-action-chain). After the save the saved row stays selected and open rows stay open, now keyed by the stored object (`RowSetEditSession#savedObject(TLObject)`).
- **Copying a row.** In edit mode, a row carries *Copy* (`RowSetTableControl#COLUMN_COPY`) where its parent may get a new child of the type of the row: `create-type` computes that type, or an abstract type it specializes, for the parent of the row - for a top-level row the object the `root` function computes -, and the user may create it there, the same rule by which *Add* offers types with the parent selected. The copy is a sibling of the row: it is created within the parent and inserted by `insert` as a new child of the parent is, so the configured insert decides where it is stored, and *Save* stores it and *Cancel* drops it like an added child; where the insert puts it at the end of an `ordered` reference of the parent that holds the row as well, it is moved to directly after the row; any other position the insert has chosen stands. It holds the values of the row as they stand in the edit, the ones entered and not yet saved included, and is selected and edited. The parts of the row are copied with it as new objects, decided by the model as in a flat table ([copying a row](doc:view-layer/tables#the-table-of-an-attribute-attribute-table)): a child the tree shows because it is a value of a composition of the row is copied, and the copy shows the copied child below it; a child the tree shows through any other reference - the tickets a milestone shows through a backwards reference, say - is not copied, and a reference of the copy points to the same object as the row's (`ChildRowCreation#copyRow`, `RowSetEditSession#copyRow(TLObject, TLObject, Collection)`).
- **`on-remove="DELETE"`** offers the removal of rows as in a row-editing `<table>`: a delete button at the end of every row in edit mode (`RowSetTableControl#COLUMN_DELETE`) and, with `selection-mode="multi"`, *Delete selected* - not for a row `<row-editable>` refuses, below which `<add-child>` still adds rows, nor for a row the user may not delete. A removed row disappears at once with the rows below it; it is deleted on *Save*, and *Cancel* brings it back. Deleting an object deletes the parts of its compositions, so the rows that are parts of a removed row are removed with it (`RowSetEditSession#removeRows`). A row that the edit has moved from a composition of one row to a composition of another one is part of the row it was moved to: *Save* moves it without deleting it, also when the row it came from is removed, and does not ask for the right to delete it. A row displayed below a removed row through a reference that is no composition - the tickets a milestone shows through a backwards reference, say - only disappears from the display with its parent: it is not deleted, and changes made to it are still saved. A new row removed again is taken out of the compositions it was inserted into and is not stored. `on-remove="UNLINK"` is a configuration error: a tree table has no row set to unlink from.
- **`<add-child>` and `on-remove` require `row-edit`**; `<add-child>` without it is reported.

### A new child without a form

In a tree table without a form, a child added by `<add-child>` or copied is stored when its row is saved, in a transaction of its own ([row by row](doc:view-layer/tables#without-a-form-row-by-row)):

- **Only the child is entered into its parent.** `insert` writes the buffer of the parent, as in a form, so the tree shows the child. The save does not store that buffer as a whole: it creates the child and enters it into the reference that holds it in the buffer, in the way a row of a `<table>` gets into its [`create-container`](doc:view-layer/tables#creating-rows-in-an-object-create-container-and-create-reference) (`RowSetEditSession#saveRow`). Children others have added to or removed from the parent meanwhile stay as they are.
- **Other values `insert` writes** into the parent - a counter, a date, another reference - are stored in the same transaction, exactly the attributes the function changed. The user needs the right to write them, checked when the child is added and when it is saved, and they must satisfy the constraints of the attributes. The parent is locked from the moment the child is added until it is saved or discarded; while someone else holds the lock, the child is not added, and the user is told who holds it. A discard takes the values back.
- **Other children `insert` takes out or reorders** in the reference receiving the child are such a change of the parent as well: it needs the lock of the parent and the right to write the reference. The save applies it to the children stored then: those taken out are removed - from a composition they are deleted, as by the save of a form, which needs the right to delete them, unless `insert` has put them into another composition -, the known ones get the new order, and children others have added meanwhile stay. A child the user may not discover stays as well: a script reading the reference does not find it.
- **Code that runs while the child is edited** - a [value listener](doc:view-layer/forms#reacting-to-a-field-change-value-listeners) of the child, or a script writing the reference that holds it - may change the parent as `insert` does: what it writes there is stored with the child by the same rules, and taken back by a discard. The parent is locked at that moment. While someone else holds the lock, or the user may not write the value, only the changes of the parent are taken back, and the user is told; the child stays in the edit with its input. Code that merely moves the child needs no lock.
- **The position.** In an `ordered` reference, a copy is entered directly after the row it was copied from, also when others have added children behind that one meanwhile. A new child that stands last is entered at the end. A child standing between others, and a copy whose source was deleted, is entered after the nearest child before it that still exists, or else before the nearest one after it.
- **Adding is no input in the parent.** Where `insert` does nothing but enter the child, at whatever position, the parent is not locked, and a lock someone else holds on it does not refuse the child. After the save or a discard, the buffer of the parent reads the stored values again.
- **The checks are those of the place the child is in when it is saved**, also when a script has moved it to another parent since: the right to create it there and the approval rules. A refusal stores nothing and leaves the row in the edit. The right to create the child where `insert` has put it is checked when it is added as well. A single-valued reference that holds a value refuses the child when it is added, and when it is saved if the value was set meanwhile.
- **A deleted parent.** When the parent the child is in is deleted before the save, the child cannot be saved any more: it is dropped, and the user is told that the input is lost. A child moved to another parent lives as long as that one, whatever happens to the parent it was added to.
- **A child of a new row.** Adding a child to a new row saves that row first.

### The tree in edit mode

- **The children are computed over the buffers.** While the edit session runs, `TreeRowArrangement` installs a `TreeFunctions.ChildList` on the `RowTree`: the `children` function is evaluated with the stored object of the node (the new object of a new row) in a `TracingScope` over the overlays of the form (`RowSetEditSession#overlays()`), which reads an object edited in the form from its buffer. The objects it returns are the children, buffers replaced by the objects they edit, the rows the session removed left out (`RowSetEditSession#isRemoved(TLObject)`).
- **Only the child lists that read a changed value are computed again.** Each computation of a child list records the attribute values it read. A value written into a buffer of the session - by a cell, by `insert`, by a value listener, by a dialog - is announced by `RowSetEditSession.Listener#onValueWritten`; the child lists that read it are computed again when the interaction has completed (`DeliveryScope#afterInteraction`), keeping the nodes of the children that stay, with their expansion and selection (`ObservableTreeModel#reconcileChildren(DefaultTreeUINode, TreeBuilder)`). A change of any other value computes nothing again. When the session begins, the child lists computed so far are computed once more, to record what they read.
- **What the buffers do not hold is not seen.** The values a child list reads are those of the buffers, and stored values for everything else. A backwards reference (`kind="backwards"`) is answered from the stored objects referring to the object (its `ReverseStorage` reads `tReferers`, which the database answers, also for a buffer, `TLObjectOverlay#tReferers`), never from buffered forward values: a new ticket whose buffered `milestone` is a milestone does not appear in that milestone's backwards `tickets` before it is saved. A `children` function listing rows through such a reference therefore does not show a child added there; add children through a forward reference - a composition - of the parent.
- **After the session** the child lists are computed from the stored objects again: saved new rows appear as their stored objects, discarded ones and deleted rows are gone.

## Drag and drop

A `<tree-table>` declares `<drag>` and `<drop>` with the vocabulary of a table — `row-executability` decides per row, `target` is `table`, `row` or `ordered` — but an insertion is made among the children of a row, as in a [tree](doc:view-layer/tables#drag-and-drop-of-tree-nodes). A `<file-drop>` takes files from the desktop on the same places, see [dropping files](doc:view-layer/file-drop).

| `target` | applies | arguments of `refuse-if` and the actions | renamed by |
|---|---|---|---|
| `table` | anywhere on the table | `objects`, `paths`, `target` (always `null`) | `as`, `paths-as`, `target-as` |
| `row` | onto the row under the pointer, in any part of it | `objects`, `paths`, `target`: the object of the row dropped on | `as`, `paths-as`, `target-as` |
| `ordered` | at a place among the rows | `objects`, `paths`, `parent`: the object whose children the dropped objects become, `before`: the child they are inserted before, `null` for an insertion as the last children | `as`, `paths-as`, `parent-as`, `before-as` |

`paths` tells for each dragged object the place it was dragged from, see [the arguments of a drop](doc:view-layer/tables#drag-and-drop-of-table-rows). Two rows of the same object dragged together give the object twice in `objects`, with the path of each row; an example is in [drag and drop of tree nodes](doc:view-layer/tables#drag-and-drop-of-tree-nodes). The scripts use the arguments as variables without declaring them (see [named arguments](doc:view-layer/commands#scripts-use-the-arguments-as-variables)); `target-channel`, `parent-channel` and `before-channel` additionally publish the references as channel state where a view needs them there.

```xml
<tree-table root="$project" children="$node.get(`demo.tickets:Item#children`)"
    selection="selectedItem" types="demo.tickets:Item"
>
    <inputs><input channel="project"/></inputs>
    <drag kind="item">
        <row-executability>
            <disabled-if expr="$row.get(`demo.tickets:Item#locked`)"/>
        </row-executability>
    </drag>
    <!-- Move items: insert the dragged items under `parent` before its child `before`. -->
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
    <!-- Drop a ticket dragged out of a table onto a row: assign it to the row's item. -->
    <drop accept="ticket" target="row" as="tickets" target-as="item">
        …
    </drop>
    <columns>…</columns>
</tree-table>
```

- **Where an insertion goes** — the rules of a tree: the **upper third** of row X inserts before X among its siblings (`parent` = the object of the row holding X, `before` = X; a line above X); the **middle third** inserts into X as its first children (`parent` = X, `before` = the first child of X or `null`; X highlighted), computing the children of a row that is not open; the **lower third** inserts as the first children of X where X is open and has children, and after X among its siblings otherwise (`before` = the next sibling, `null` after the last one; a line below X); **beside the rows** appends to the top-level rows (`parent` = the object `root` computes, `before` = `null`; the table highlighted). Siblings are taken in the order the rows are displayed in, so an insertion meant to follow the order of the `children` function is made while the table is not sorted.
- **Declared order and fall-through** as in a table: an `ordered` drop declared before a `row` drop takes the middle third as an insertion into the row and hands it to the `row` drop only where it refuses; a `row` drop declared first takes the whole row.
- `parent` belongs to the `ordered` drop of a tree table (`DropTargetMode.treeSignature()` is `DropSignature.ORDERED_TREE`, where a flat table's `signature()` is `ORDERED_LIST`); `parent-as` or `parent-channel` on a `table` or `row` drop is a configuration error, as is `target-as` or `target-channel` on an `ordered` drop. The drops are `TableDropConfig`s.
- **Activation**: `<on-activate>` runs its command with the activated row as the argument `row`, as in a table; `activate-as` names it otherwise.
- **A command on the values of a column**: `<on-activate>` on a column runs its command with the pressed value, its row and the object of the column, see [values that open something](doc:view-layer/tables#values-that-open-something-on-activate-on-a-column). The expander and the checkbox of the tree column stay outside the button.
- Dragging a selected row drags the whole selection, an unselected row drags itself. Rows and nodes move between tree tables, tables and trees in either direction, since all of them take part in the same protocol.

## Underneath

- **One set of tree rules.** `TreeDropPlace` (`com.top_logic.layout.react.control.dnd`) resolves a node and a zone into the location of each mode and the marker to draw, over a `DropTreeNavigation` - top-level nodes and their parent object, the parent of a node, its children in display order, whether it is expanded. `ReactTreeControl` implements the navigation over its tree model, `TableViewControl` over the `RowHierarchy` of its view; both resolve and probe drops through `DropSupport`.
- **Zones on the client.** A table whose rows form a tree (it has a hierarchy and is not grouped) sends `dropTreeZones` (`TableViewControl.DROP_TREE_ZONES`), and `TLTableView.tsx` splits its rows with `treeZoneSplit` instead of `flatZoneSplit`: an `ordered` drop needs the upper, middle and lower third of a row.
- **Recording**: a drop is recorded with the keys of the dragged and the target row, exactly as for a tree; a replay onto a row inside a collapsed row fails.
