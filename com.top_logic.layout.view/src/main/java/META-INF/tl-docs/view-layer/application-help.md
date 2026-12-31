---
description: Read before writing or translating the end-user help of a React application - the Markdown pages under WEB-INF/help/<lang>/ (index.md start page and chapters, front matter order and description, doc: links with sections, relative links, images and tables), attaching a page to a view with <view help>, which displayed view or dialog decides the page, the help button of the app bar (help-button.view.xml) and moving or removing it with an overlay of app.view.xml, the help button in the title bar of a dialog naming a page (the dialog-title-views of the ViewConfig, dialog-title-view view requires), the per-file fallback to the default language, overriding a page of a module, the build goal translate-help (DeepL, the translated-from marker, taking a page over by hand, its properties), the test TestHelpPages, the chapter admin of the administration views the engine ships, and checking the help in the running application.
order: 82
---

# The application help

A React application ships an online help for its users: Markdown pages in the web application,
shown in a help window of its own that opens on the page describing what the user sees. This
article covers writing the pages, attaching them to views, their languages and their machine
translation. The help window and the button of the shell, and the lookup behind them, are part of
the shell, see [the application help in the shell](doc:view-layer/app-shell#the-application-help-help-and-the-help-window).

## Folder layout and file format

The help of a language is the folder `WEB-INF/help/<language>/` of the web application, e.g.
`src/main/webapp/WEB-INF/help/en/` for English and `.../help/de/` for German:

```
WEB-INF/help/en/
	index.md                 start page of the help
	orders/
		index.md             chapter "orders", its introduction
		editing.md           page "orders/editing"
		order-form.png       image shown by editing.md
	settings.md              page "settings"
```

- A page is a Markdown file. Its path relative to the language folder without `.md` is its name:
  `orders/editing` for `orders/editing.md`.
- A folder is a chapter. Its `index.md` gives its title and introduction, and the chapter is
  named by its folder (`orders`). The `index.md` of the language folder itself is the start page: the
  first entry of the tree of the help window, on the same level as the chapters, labeled with its
  heading. A help without this file has no entry for a start page.
- The first top-level heading (`# Title`) is the title shown in the tree of the help window.
- Each file starts with a front matter block. `description` says in one sentence what the page is
  about; `order` places the page or chapter among the others of its chapter (entries with an
  order come first, by order; the others follow sorted by title):

```markdown
---
description: Editing an order and its positions.
order: 20
---

# Editing an order
```

The body is CommonMark with GitHub tables. Headings of level 2 and 3 are the sections of a page;
each heading gets an anchor derived from its text (`## The list of orders` gets
`the-list-of-orders`).

## Links and images

- `[editing](doc:orders/editing)` links to another page by its name, relative to the root of the
  help, whatever folder the linking page is in. `doc:orders` links to a chapter.
- `[start page](doc:)` links to the start page, whose name is empty.
- `[the list](doc:orders#the-list-of-orders)` links to a section of a page, `[below](#details)`
  to a section of the page itself.
- A relative link to the Markdown file of a page (`[editing](editing.md#details)`) leads to that
  page as well.
- `![The order form](order-form.png)` shows an image stored next to the page; a relative path is
  resolved against the folder of the page (`../images/form.png` works, a path leaving the language
  folder does not). A relative link to another file (`[template](template.xlsx)`) lets the user
  open it. The content type comes from the file extension, so use a standard format (PNG, SVG,
  JPEG).
- `http(s)://` and `mailto:` links open outside the application.

A section anchor is derived from the heading text of the target page in the language it is shown
in, so a `#section` link in a German page names the German heading.

## Attaching a page to a view

A view names the page describing it with its attribute `help`, the page name as in a `doc:` link
without the scheme:

```xml
<view help="orders/editing">
	...
</view>
```

The help button opens the help on the page of the **most deeply nested displayed view** naming a
page:

- A view shown inside a view naming a page describes the display more closely and wins. A view
  without `help` leaves the decision to the view it is displayed in.
- Only displayed content counts: a tab that is not selected or a frame of a tile stack covered by
  another frame does not.
- An open dialog whose view names a page wins over the page it is shown on; of several open
  dialogs, the topmost one.
- Where no displayed view names a page, the help opens on its start page.
- A view that names the start page, e.g. to win over the page of the view around it, is written
  `help="doc:"`: an empty name names no page.

Give the top-level view of a sidebar entry a page, and a nested view or dialog a page of its own
only where it needs more than the page of the view around it.

## The help window

The help window (`app-help.view.xml`) shows the tree of the start page, the chapters and the pages
(`app-help-contents.view.xml`) beside the opened page, whose entry is marked. The search above the
tree keeps the pages whose title, description or text contains every word typed, and the chapters
above them; the start page stays only if it contains the words itself. While something is searched,
all chapters are open, so that every page found is visible; once the search is cleared, the chapters
are open as they were before.

The opened page is part of the address of the window (`view/doc/orders~editing`, the start page is
`view/doc/~`), so Back, forward and a reload lead to it. An address without a page (`view/doc/`)
chooses none: a wide window then shows the start page and marks its entry. On a phone, the window
shows the opened page alone, with a link back to the tree; an address without a page shows the tree,
where no entry is marked. In the address, `~` stands
for the `/` of a page name, `~~0` for a `~` of the name itself. While the search hides the entry of
the opened page, the page stays open and no entry is marked. A window becoming narrow or wide keeps
the tree with its opened chapters, the search and the pages found.

An application showing such a tree in a view of its own gets its top level with
`docsContents(root, search)` and the entries of a chapter with `docsChildren(chapter, search)`.
`<tree>` does not display the object it is built from, therefore the tree of
`app-help-contents.view.xml` is built from a fixed value above the start page.

## The help button

The help button (a question mark) is the view `help-button.view.xml`. The shell (`app.view.xml`)
places it in the trailing area of its app bar, `<view-ref id="help" view="help-button.view.xml"/>`,
before the development menu and the account area. It is shown to a logged-in user only, and only
while the application has a help in the user's language or the default language (`docsHasHelp()`).
Pressed while the help window is open, it moves that window to the page of what is displayed then.

A modal dialog covers the app bar. A dialog therefore shows the same button in the title bar of its
window while its displayed content names a page - the view of the dialog or a view displayed in it,
such as the selected tab -, and the button opens the help on the page of the dialog. The button
appears and disappears as the user moves through the dialog (`AnchoredValueVisibility`). Which views a dialog shows in its title bar is the list
`dialog-title-views` of the `ViewConfig` (`com.top_logic.layout.view.ViewConfig`): each entry names
a view and the key of a value the content of the dialog must anchor for it, here
`<dialog-title-view view="help-button.view.xml" requires="help"/>`. An application adds a view of
its own to every dialog with an entry of its own in its configuration.

An application moves the button of the app bar with a same-path overlay of `app.view.xml`, written
directly in its `<view>`:

```xml
<view-ref config:ref="help" config:position="after" config:reference="dev-menu"/>
```

and removes it with `<view-ref config:ref="help" config:operation="remove"/>`, see
[overlays](doc:view-layer/overlays). An element the application adds to the trailing area is placed
against the button with `config:reference="help"`.

## Languages and fallback

A user reads the help in the language of the user's locale. Each file - page, chapter introduction
or image - missing in that language is taken from the folder of the default language of the
application, file by file. A translation may therefore leave out pages, and an image that shows no
text is stored only once, in the folder of the default language. An image showing text is stored
in each language folder under the same name.

When the user changes the language of the application, an open help window shows the same page in the
new language, see [the language of a session](doc:view-layer/app-shell#the-language-of-a-session).

## Overriding a page of a module

The pages are read through the `FileManager`, like every web application resource: the help of an
application is the union of the `WEB-INF/help/` folders of the application and the modules it
uses, and a file of the application replaces the file of the same path of a module. To change a
page a module ships, copy it to the same path in the application and edit it there; to add a page
to a chapter of a module, put it into a folder of the same path.

## The help of the administration

The modules of the engine that contribute to the *Administration* (`admin/admin.view.xml`) ship the
help of their views: the chapter `admin` with a page per view, in English and German. `tl-layout-view`
holds the chapter with its sections `admin/access-control`, `admin/monitoring` and `admin/system`;
a module adding a view puts its page into the same folders (e.g. `admin/monitoring/dashboard` of
`tl-monitoring-view`), a module adding a section a page of its own (`admin/model`,
`admin/workflows`, ...). The chapter has the `order` 900, so it follows the chapters of the
application. The pages are part of the help of every application using these modules; to word a
page differently, override it at the same path (see above). A view an application adds to the
administration names a page of the application, placed into the same folders.

## Machine translation: the goal translate-help

The build translates the help with DeepL. The goal `translate-help` of `tl-maven-plugin` is bound
in `tl-parent-build` (so it runs for every module built on the engine's parent POMs, including the
packagings `tl-app` and `tl-fragment`) in the phase `generate-resources`, and translates each page
of the source language folder to the file of the same path in each target language folder:

| Target page | What the goal does |
|-------------|-------------------|
| missing | translates the page and writes it |
| with `translated-from` of the current source page | leaves it |
| with `translated-from` of another version of the source page | translates the page again |
| without `translated-from` | leaves it - it is maintained by hand |

A generated page carries the SHA-256 digest of the source page it was translated from in its front
matter, `translated-from: <digest>`. A `#section` link is fitted to the translated heading of its
target, so a page linking to a section of a retranslated page is translated again as well. Images
and other files are not copied; the language fallback shows them.

To take over a generated page by hand, remove the line `translated-from` from its front matter and
edit it; the goal never touches it again, also when the source page changes. Conversely, deleting
a target page (or giving it an outdated `translated-from`) has it translated anew. Commit the
generated pages with the sources: the build writes them into `src/main/webapp`.

| Property | Default | Meaning |
|----------|---------|---------|
| `tl.help.dir` | `${project.basedir}/src/main/webapp/WEB-INF/help` | the folder of the language folders |
| `tl.help.sourceLanguage` | `en` | the language translated from |
| `tl.javadoc.targetLanguages` | `de` | comma-separated languages translated to, shared with the translation of the message resources |
| `tl.javadoc.skipTranslate` | `false` | `true` switches all translations of the build off |
| `tl.javadoc.glossaries` | empty | DeepL glossaries, `source:target:name;...` or `source:target:file.tsv;...`, see [DeepL glossaries](doc:engine/deepl-glossaries) |
| `tl.deepl.glossaryMaxAgeDays` | `30` | days after which the glossary of an earlier contents of a glossary file is deleted at DeepL |

The DeepL API key is taken from the `passphrase` of the server `deepl` of the Maven
`settings.xml` (another server with `tl.deepl.serverId`) or from `tl.deepl.apiKey`. Without a key the goal logs the pages that need a translation
(`Skipping help translation, no API key provided. ...`) and leaves them out; the build goes on.
With everything translated it logs `Help translations of ... are up to date.` and calls no
service. A module without a source language folder is skipped silently.

## Checking the help

The test `TestHelpPages` of the test jar of `tl-layout-view` checks the help of a module once per
language folder: each page has a description, each link and image leads somewhere (in the help
as the application shows it, with the language fallback), and each `help` attribute of the
module's views names an existing page. A module runs it from its test suite with a class of its
own:

```java
public class TestMyAppHelp {
	public static Test suite() {
		return TestHelpPages.suite(TestMyAppHelp.class);
	}
}
```

In the running application, press the help button on the page in question. The help reads the
files again when one of them changed, at most every two seconds, so an edited page of an
application started from its workspace shows without a restart: edit, wait a moment, then reload
the help window, or select another page and the edited one again. The titles in the tree follow with
the next search or when the help window is opened anew. A view's new `help` attribute shows after logging in again, like
any change to a `.view.xml`.

The React demo `com.top_logic.demo.react` ships a small help in English and German
(`WEB-INF/help/`) with pages attached to its *Projects* and *Object list* pages, the project
cockpit and the dialogs creating a project and a ticket.
