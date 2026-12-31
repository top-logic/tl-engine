---
description: Read before letting the user drag files from the desktop onto a page of a .view.xml, or when dropped files are refused or land in the wrong place - <file-drop> on a <tree>, <table>, <tree-table>, <data-grid>, <flow-diagram>, <panel> or <data-list> (accept, multiple, as, paths-as, refuse-if with $file being null while dragging, target-executability, the target as argument) and <upload-command drop="true"> on a <panel>, <window>, <data-list> or <button>; which of the two to use, which target gets the files where targets are nested, how files are shared out among several drops and commands, the file types and the size limit max-upload-size, dropped folders, and how a drop is recorded.
order: 55
---

# Dropping files from the desktop

A user drags files from a file manager onto the page. An element takes them where it declares a `<file-drop>` or carries an `<upload-command drop="true">`; everywhere else the page refuses them, so a file dropped beside a target never replaces the application in the browser window.

## `<file-drop>` or `<upload-command drop="true">`

- **`<upload-command drop="true">`** is the choice where the files belong to a surface as a whole: the documents of the selected folder in a panel, the attachments in a dialog. The user finds a button and can drop the files as well, and both run the same actions under the same rules.
- **`<file-drop>`** is the choice where it matters *what* the files are dropped on: the folder in a tree, the row of a table, the cell of a board, the point of a diagram. The actions get this target as argument.

Dropping needs a mouse. Beside a `<file-drop>`, offer an upload command for the same purpose, for example in the [context menu](doc:view-layer/commands#an-upload-in-a-menu-on-a-row-or-a-tile) of the target.

## Files on a target: `<file-drop>`

```xml
<tree
	observed-types="demo.files:Folder"
	selection="folder"
>
	<root>`demo.files:Folder`</root>
	<children>if($node == `demo.files:Folder`, all(`demo.files:Folder`).filter(f -&gt; $f.container() == null), $node.get(`demo.files:Folder#folders`))</children>
	<file-drop
		target="node"
		target-as="folder"
	>
		<target-executability>
			<disabled-if expr="if($folder.get(`demo.files:Folder#locked`) == true, #&quot;demo.fileDrop.folderLocked&quot;.fill($folder.get(`demo.files:Folder#name`)), null)"/>
		</target-executability>
		<with-transaction>
			<execute-script>
				<function><![CDATA[{ document = new(`demo.files:Document`, $folder); $document.set(`demo.files:Document#name`, label($file)); $document.set(`demo.files:Document#data`, $file); $folder.add(`demo.files:Folder#documents`, $document); $document; }]]></function>
			</execute-script>
		</with-transaction>
	</file-drop>
</tree>
```

The actions run **once per file**, one file after the other, with the file as argument `file` (renamed by `as`) and the target beside it. The argument `paths` (renamed by `paths-as`), which tells [where dragged objects come from](doc:view-layer/tables#drag-and-drop-of-table-rows), holds one path consisting of the file alone: `[[file]]`. A question of the chain, a `<confirm>`, is asked for each file, the next file waiting for the answer. A file that is refused, or whose actions fail, is reported by its name with the reason, and the remaining files are processed.

Where a form with unsaved input depends on the `target-channel` of the drop, the user is asked before a file is processed, and the files are kept until the answer. After *Discard* or *Save* the drop goes on, after *Cancel* this file and those after it are given up.

The places are those the element offers to a `<drop>` of dragged objects, and so are the names of the arguments:

| element | `target` | arguments beside `file` and `paths` |
|---|---|---|
| `<tree>` | `tree`, `node`, `ordered` | `target`, or `parent` and `before`, see [tree nodes](doc:view-layer/tables#drag-and-drop-of-tree-nodes) |
| `<table>` | `table`, `row`, `ordered` | `target`, or `before`, see [table rows](doc:view-layer/tables#drag-and-drop-of-table-rows) |
| `<tree-table>` | `table`, `row`, `ordered` | `target`, or `parent` and `before`, see [tree tables](doc:view-layer/tree-tables#drag-and-drop) |
| `<data-grid>` | - | `column` and `row` of the cell, see [data grids](doc:view-layer/layout#cards-in-columns-and-rows-data-grid) |
| `<data-list>`, inside `<drops>` | `list`, `row` | `target` |
| `<flow-diagram>` | `diagram`, `node` | `target`, the point `x` and `y`, and the names in `parameters`, see the article `view-layer/flow-diagrams` of `tl-react-flow-server` |
| `<panel>`, inside `<drops>` | - | none, the files belong to the panel as a whole |

`<file-drop>` and `<drop>` stand side by side and never compete: a `<drop>` gets the objects dragged within the application, whatever kinds it accepts, and never a file; a `<file-drop>` gets files only.

### Refusing files

- **`target-executability`** decides over the target with [executability rules](doc:view-layer/commands): a rule sees the target, not the file. `executability` switches the drop as a whole; a disabled drop is as if it was not declared.
- **`refuse-if`** is a script over all arguments. It returns the reason for refusing, `null` to accept. It is asked **twice**: while the files are dragged over the target, and once for each file after the drop. The browser hands out the files only when they are dropped, so **`$file` is `null` while dragging**, and `$paths` is an empty list. A script testing the file says so, and leaves the decision to the drop:

```xml
<refuse-if><![CDATA[if($file != null && $file.binarySize() == 0, #"demo.fileDrop.fileEmpty".fill(label($file)), null)]]></refuse-if>
```

A refusal while dragging is shown at the pointer, before the user lets go. One that needs the file is a message after the drop.

## Files on a surface: `<upload-command drop="true">`

```xml
<panel>
	<commands>
		<upload-command
			drop="true"
			inputs="folder"
			placement="TOOLBAR"
		>
			<executability>
				<disabled-if expr="if($folder == null, #&quot;demo.fileDrop.noFolder&quot;, null)"/>
			</executability>
			<with-transaction>…</with-transaction>
		</upload-command>
	</commands>
	<table>…</table>
</panel>
```

The surface is the element that carries the command: the `<panel>`, the `<window>` of a dialog or the `<data-list>`, all of it, also its title bar and the empty space below its content. A command the content contributes to the toolbar of the panel belongs to the panel. As action of a `<button>` outside of such a surface, the button itself takes the files:

```xml
<button>
	<action class="com.top_logic.layout.view.command.UploadCommand"
		drop="true"
	>
		<with-transaction>…</with-transaction>
	</action>
</button>
```

While the command is disabled, dragged files are refused with the reason its button shows as tooltip. While it is hidden, it takes none.

## Several drops and commands on one element

Each file goes to the first operation accepting it: the `<file-drop>`s of the element in their order, then its upload commands in theirs. Operations for different types therefore share the files of one drop, e.g. pictures and documents:

```xml
<panel>
	<drops>
		<file-drop accept="image/*">…</file-drop>
		<file-drop accept=".pdf">…</file-drop>
	</drops>
	…
</panel>
```

The operations run one after the other. A file none of them accepts is reported, the others are processed.

## Targets within targets

Where targets are nested - a tree with a `<file-drop target="node">` in a panel with an upload command - the inner one decides first:

- it takes the files, or refuses them with a reason, and then the outer one is not asked: files dragged over a locked folder are refused, they do not end up in the panel;
- where it offers nothing at the pointer - beside the nodes, or on an element without a drop of files -, the files belong to the outer one.

## File types and size

- **`accept`** lists the accepted types of a `<file-drop>` as of an [upload command](doc:view-layer/commands#uploading-files-upload-command): MIME types, MIME patterns and file extensions, separated by commas; the default `*` accepts every file. While dragging, the browser tells the MIME type of the files, but not their names. Files that cannot be of an accepted type are refused at the pointer; where the type leaves it open - it is unknown, and the list names extensions -, the file is checked after the drop.
- **`multiple="false"`** takes a single file. This operation refuses several files dropped at once, each of them. Another operation of the element that takes several files may take them; a file it refuses is reported with the reason of that operation. Where no operation takes several files, the drop is refused with one message.
- **The size** of each file is limited by `max-upload-size` of the application configuration, by default 50 MB, `0` for no limit. A drop holding a larger file is refused as a whole with a message naming the limit:

```xml
<config config:interface="com.top_logic.layout.react.control.upload.UploadConfig"
	max-upload-size="10m"
/>
```

- **A folder** of the desktop is no file. It is refused with a message naming it, the files dropped together with it are processed. The user opens the folder and drags the files in it.

## Recording

A drop is recorded as step `upload` of the element with the files and the target, and replays in another session, see "Uploads" in the article `view-layer/headless-interface`.

## Demo

The page "File drop" of `com.top_logic.demo.react` (`WEB-INF/views/demo/file-drop-demo.view.xml`) shows a tree of folders with a locked one, a panel with an upload command, upload entries in menus, a data grid, a data list and a flow diagram.

An element of your own takes files in the same way, see [files dropped on a control](doc:engine/new-react-module#files-dropped-on-a-control).
