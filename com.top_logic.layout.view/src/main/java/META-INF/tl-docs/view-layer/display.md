---
description: Read before showing text, pictures or values in a .view.xml - <text> variant/tone/appearance, <image>, <overlay>, <avatar>, <html>, the PDF viewer <pdf> and its annotation tools (editable), a document of a type annotated <document> with <document-view> (exports, edit mode, documentExport), colored values, tooltips on a touch screen, progress display, and where a multi-line value whose indentation matters (a stack trace) goes instead of a <text>.
order: 30
---

# Displaying values

## Text: variant, tone and appearance

A `<text>` says what it is *for* rather than which font and colour it is drawn in. Three properties
carry that, each one a role filled from the design tokens of the active theme, so a theme restyles
every text of a role at once — see
[Typography tokens](doc:view-layer/theme-tokens#typography-tokens) for the token per variant.

```xml
<stack>
	<text
		label="Quarterly report"
		variant="heading-lg"
	/>
	<text
		label="Figures as of yesterday."
		tone="helper"
		variant="label"
	/>
	<text
		appearance="pill"
		label="Overdue"
		tone="error"
	/>
</stack>
```

- **`variant`** — what the text is for, a role of the type scale of the design system: `display`
  (a key figure), the headings `heading-lg`, `heading-md` and `heading-sm`, `body` (the default) and
  `body-strong`, the small text `label` and `label-strong`, `overline` (a line above a heading, wide
  letter spacing) and `code` (fixed-width font). The family, size, weight, line height and letter
  spacing come from the tokens.
- **`tone`** — what its colour means: `primary` (the default), `secondary`, `helper`,
  `placeholder`, `success`, `warning`, `error`, `on-color`.
- **`appearance`** — the shape it is drawn in: `text` (the default) or `pill`.

Every text is a `tl-text` with the type class of its variant (`tl-type-<variant>`) and its tone
as the attribute `data-tl-tone` (`secondary`, `helper`, `placeholder`, `success`, `warning`, `error`,
`on-brand`); the primary tone carries no attribute and inherits the colour of its surroundings, which
is how text on the primary app bar reads in the bar's colour. A text that stands out is a role of its
own, `variant="body-strong"` or `variant="label-strong"`. A text without a value takes no room,
unless it carries a role (a live region). A text keeps the line breaks of its value: a `\n` in the value is a line break,
while runs of spaces collapse and the text wraps at the width available (`white-space: pre-line`). A
text with `overflow="ellipsis"` and a text in a table cell stay on one line. Indentation collapses
as well, so a multi-line value whose indentation matters (a stack trace, source code) is no
`<text>`: it is shown as a read-only multi-line field, preformatted (monospace, lines not wrapped)
where it is written for a fixed-width font, in a table cell by a one-line preview
opening the full value in a dialog, see
[Long values in a cell](doc:view-layer/tables#long-values-in-a-cell).

```html
<span class="tl-text tl-type-label" data-tl-tone="helper">Figures as of yesterday.</span>
```

## Pictures: `<image>`, `<overlay>`, `<avatar>`

`<image>` (`ImageElement`) shows one picture, and it takes that picture from either of two places.

- **From a channel** (`input`). The channel value is either **picture data** — a `BinaryData` whose content type starts with `image/`, e.g. the binary attribute of a model object or the result of an upload — or a **text naming an address**. Who serves the bytes differs: picture data is served by the control itself through its data endpoint (`ImageSource`, `hasData` plus a `dataRevision` the client appends so a replaced picture is not taken from the browser cache), while an address is loaded by the browser directly. Any other value — no value, binary data that is no picture, an unrelated object — shows no picture.
- **From a resource of the web application** (`resource`, e.g. `/images/logo.svg`, resolved against the context path). On its own it *is* the picture; together with `input` it is the placeholder shown as long as the channel holds no picture.

The box the picture is shown in is described by `aspect-ratio` (`16/9`, so a row of pictures of differing originals stays even), `width` and `height` (CSS lengths); with none of them the box takes the size of the picture, limited to the width available. `fit` decides what a picture whose proportions differ from the box does with it: `cover` (the default) crops it to fill the box, `contain` fits the whole picture into it. `lazy="true"` lets the browser postpone the loading until the box comes close to the visible part of the page — right for the thumbnails of a long card grid, wrong for a picture the user sees at once. `alt` says what the picture shows for a reader who cannot see it, and `css-class` adds a class to the box.

`<overlay>` stacks content over a base: its **first child is the base**, every further child is a layer over it. The base gives the overlay its height; its width is what the surrounding layout grants, and a base sized relative to it (`width="100%"`) fills it. A base of fixed width wants a container that does not stretch its items (`<stack align="start">`), or the overlay is stretched past the base and anchors its layers to the free space beside it. A `<layer position="fill|top-left|top|top-right|left|center|right|bottom-left|bottom|bottom-right" css-class="…">` brings the position its content takes and a class of its own; a child written without a layer covers the base as a whole. A layer passes the pointer through wherever it shows nothing (`.tl-overlay__layer` is `pointer-events: none`, its content `auto`), so the base stays usable below the free space of a layer that only anchors a badge. Placement comes from the element, the look from application CSS on the layer's class — a badge pill, a caption scrim.

`<avatar input="ch" image="photoCh" size="small|medium|large|x-large"/>` shows the picture of the `image` channel circle-cropped, and the initials of the `input` value's label while there is none, on one of the eight category roles of the design system (`data-tl-role="category-<n>"`, derived from the label, the same two tokens a pill of that category reads). The four sizes are words (`medium` when absent); the client maps them to the classes `tl-avatar--sm|lg|xl` and the tokens `size-avatar-sm` to `size-avatar-xl`, and they do not follow the density; the initials carry the type class of their size. The picture follows its channel, so a photo replaced elsewhere appears without the avatar being built anew. `badge`, `badge-role` and `badge-label` put a badge over the corner of the circle; the avatar is then named by its name and the badge, e.g. "Anna Meier, Open tickets: 3" (see [Badges](doc:view-layer/badges)).

```xml
<overlay>
	<image
		aspect-ratio="4/3"
		fit="cover"
		input="photo"
		resource="/images/no-picture.svg"
		width="20rem"
	/>
	<layer
		css-class="tlDemoBadge"
		position="top-left"
	>
		<text>
			<label>
				<en>Preview</en>
			</label>
		</text>
	</layer>
	<layer
		css-class="tlDemoCaption"
		position="bottom"
	>
		<text input="node"/>
	</layer>
</overlay>
```

The client classes an application styles against are `.tl-media` / `.tl-media--cover` / `.tl-media--contain` / `.tl-media__frame` (design system, `media.css`), `.tl-overlay` / `.tl-overlay__layer` / `.tl-overlay__layer--<anchor>` (design system, `overlay.css`) and `.tl-avatar` / `.tl-avatar--<size>` / `.tl-avatar[data-tl-role="category-<n>"]` / `.tl-avatar__image` (design system, `avatar.css`). The demo is `com.top_logic.demo.react`'s `WEB-INF/views/demo/image-demo.view.xml` with `style/tl-demo-react.css`.

## Recording, playback and download

Four elements work on `BinaryData` held by a [channel](doc:view-layer/channels), each through its `input` attribute:

- **`<audio-recorder input="ch">`** (`AudioRecorderElement`) records from the user's microphone; the recording is uploaded and written to the channel.
- **`<audio-player input="ch">`** (`AudioPlayerElement`) plays back the audio the channel holds.
- **`<photo-capture input="ch">`** (`PhotoCaptureElement`) takes a photo with the user's camera; the photo is uploaded and written to the channel.
- **`<download input="ch">`** (`DownloadElement`) shows the file name of the data the channel holds and downloads it on request.

All four are bound to their channel in both directions (`BinaryChannelBinding`): a new value of the channel reaches the element, and what the element produces is written to the channel. Elements that share a channel therefore share the data — a recorder, a player and a download on one channel play and offer the latest recording, and an `<image>` on the channel of a `<photo-capture>` shows the latest photo. A value that is no `BinaryData` counts as no data.

```xml
<view>
	<channels>
		<channel name="recording"/>
	</channels>
	<stack>
		<audio-recorder input="recording"/>
		<audio-player input="recording"/>
		<download input="recording"/>
	</stack>
</view>
```

The demo is `com.top_logic.demo.react`'s `WEB-INF/views/demo/media-demo.view.xml`.

## Ready-made HTML: `<html>`

`<html input="ch">` (`HtmlElement`) displays HTML the application did not compose itself — the answer of an agent, a generated exposé, an imported page. The channel carries that content in one of three shapes, and `HtmlValues` reduces all of them to the source text to display:

- a `String` holding the source,
- an `HTMLFragment` — what an HTML literal `{{{ … }}}` of a script expression evaluates to — rendered to its source,
- a `BinaryData` of content type `text/html`, read with the charset that content type declares. `binary('expose.html', $source, 'text/html')` builds one in TL-Script, and an uploaded file arrives as one anyway.

A value of any other type has no HTML representation; the element reports that in its place, the same way it reports content a check refuses. Nothing on the channel is no content and no failure.

`display` decides how the content is shown, and with it what stands between it and the reader.

**`inline`** (the default) inserts the fragment into the page where the element stands, after `SafeHTML` has checked it against the application's whitelist — a script, an attribute carrying one, anything else the check refuses is not inserted, and the message of the check takes its place. The fragment brings its structure and the page gives it typography: the design system's `.tl-prose` (`prose.css`) gives it the theme's text color and font and spaces the elements a fragment is made of, so an answer reads as a section of the page it lands in. `css-class` adds a class of the application's own beside it.

```xml
<html input="answer"/>
```

**`document`** shows the content as a page of its own, in a sandboxed frame filling the space the element is given. The frame is not handed the source: it fetches it from the control's data endpoint (`ReactHtmlControl` is the `DataProvider`), with the current `dataRevision` in its URL, so the document crosses the wire once and a replaced one is fetched rather than taken from the browser cache. The sandbox runs no script, which is why a document needs no whitelist check — it keeps the styles it brings along and takes none of the page's. `print="true"` puts a button on it that hands the frame to the browser's print dialog, which is also where the browser offers saving the document as a PDF file, with the document's own styles.

```xml
<html
	display="document"
	input="current"
	print="true"
/>
```

**`thumbnail`** shows that same isolated document as a picture of itself: a card-sized preview for a grid of documents. The frame is laid out at `thumbnail-width` × `thumbnail-height` CSS pixels — 800 × 1130 by default, a portrait page at that width — and scaled down to the width the preview box measures (a `ResizeObserver` on the box, `transform: scale(…)` from its top left corner), so the document appears in its own proportions instead of being reflowed into a small one. The box keeps the aspect ratio of the two sizes and cuts off what is taller, as a page does. A preview is looked at rather than used: it takes no clicks, no focus and no print button, and it is fetched only once it comes near the viewport, so a grid loads the previews the reader actually reaches. Selecting one is therefore the business of whatever carries it — a button in the card writing the element to a channel, for instance.

```xml
<object-list inputs="exposes" items="$exposes" layout="grid" max-columns="3">
	<item>
		<card padding="compact">
			<html display="thumbnail" input="element"/>
			<text input="element" variant="body-strong"/>
			<button appearance="link">
				<action class="com.top_logic.layout.view.command.GenericViewCommand" inputs="element">
					<label><en>Show</en></label>
					<write-channel name="expose"/>
				</action>
			</button>
		</card>
	</item>
</object-list>
```

The demo is `com.top_logic.demo.react`'s `WEB-INF/views/demo/html-demo.view.xml`: an inline agent answer and a refused fragment above, the three exposés as a grid of previews beside the selected one below.

**Links and resources of the content.** Content may name targets and files for the application rather than for the browser. A link carrying `data-tl-link` (`ReactHtmlControl.LINK_ATTRIBUTE`) runs the `<on-link>` command with the value of the attribute as `$link` instead of navigating, e.g. to select another article of a documentation. An element carrying `data-tl-resource="<key>"` (`ReactHtmlControl.RESOURCE_ATTRIBUTE`) - an image, a link to a file - refers to a resource the element serves itself: the control gives it the URL of its data endpoint for that key (`src`, for a link `href`), and the `<resource>` function delivers the content when the browser fetches it, with the key as `$key` and the element's `inputs` as variables. This works in every `display`. Without a `<resource>` function, such elements stay without URL. `docsHtml($doc)` writes both attributes for the links and images of a documentation page, `docsResource($doc, $key)` delivers its images:

```xml
<html
	input="docHtml"
	inputs="doc"
>
	<resource>docsResource($doc, $key)</resource>
</html>
```

**PDF, server-side.** The print dialog is the reader's way to a PDF. An application that produces the file itself — to store it, mail it, attach it — converts the HTML in TL-Script instead: `pdfFile($html, name: "expose.pdf")` yields a `BinaryData` that `<pdf input="ch"/>` displays and a download hands out. That conversion is Flying Saucer rather than a browser, so it takes well-formed XHTML and CSS 2.1 and renders a document written for it, not any page a browser shows.

## PDF documents: `<pdf>`

`<pdf input="ch"/>` (`PdfElement`, client `TLPdfViewer`) shows the PDF document of a channel — a `BinaryData`, e.g. the binary attribute of a model object, an upload or the result of `pdfFile(...)` — in the bundled PDF.js viewer, in a frame filling the space the element is given. The control serves the bytes through its data endpoint (`ReactPdfViewerControl` is the `DataProvider`), with a `dataRevision` in the URL, so a replaced document is fetched anew. Without a value, or with a value that is no `BinaryData`, the element shows a hint that no document is available.

The viewer only **displays** the document: paging, zoom, search, the sidebar, printing and downloading the original are there, the annotation tools of PDF.js (highlight, text, drawing, image) are not. `editable="true"` adds them. What a user annotates with them lives in the browser only — it is not stored with the document — but printing and downloading from the viewer include it, so switch the tools on only where annotating a copy is the purpose:

```xml
<pdf input="data" editable="true"/>
```

The client switches the tools off through PDF.js's public start hook: the viewer dispatches `webviewerloaded` on the embedding page before it reads its options, and `TLPdfViewer` sets the option `annotationEditorMode` of the viewer in its own frame to `-1` (disabled). The demo is `com.top_logic.demo.react`'s `WEB-INF/views/demo/pdf-demo.view.xml`.

## Documents: `<document-view>`

A document is a text source on an application object: Markdown, HTML or a TL-Script, written in an attribute of type `tl.core:Text` (or `tl.model.wysiwyg:Html`). For a text, files are exports of it, made when they are asked for. The type says where the parts are with the annotation `<document>`, which its subtypes inherit:

```xml
<class name="Briefing">
	<annotations>
		<document name="name" source="text" kind="markdown"/>
	</annotations>
	...
</class>
```

`name` is the attribute with the title, `source` the attribute with the text. `kind` names the kind for every object of the type; `kind-attribute` instead names a string attribute that holds the kind per object. The kinds are pluggable (`DocumentKinds` service of `tl-model-search`): `markdown` (exports `md`, `html`, `pdf`) and `html` (`html`, `pdf`) are shipped there.

The kind `script` (`ScriptKind`) has a TL-Script as its source whose result is a file (`BinaryData`), for example a deck of `pptDeck()` or a workbook of `excelFile()`. The file is stored with the source in the attribute that `file` names (type `tl.core:Binary`):

```xml
<document name="name" source="recipe" file="file" kind="script"/>
```

Every write of the source goes through `DocumentType#writeSource`: it runs the script read-only (a function that changes data is refused) with the rights of the current user and stores source and file in the same transaction. A script that fails, or whose result is no file, stores nothing. The agent's tools write through the rule, and so does application code that calls `writeSource`. A raw write of the source attribute (`set` in TL-Script, `changeData`, `tUpdate` in Java) bypasses it and leaves the stored file as it was; the model layer has no hook that catches it. Showing, downloading and exporting read the stored file and never run the script. The only format is the extension of the file name (`file` without one), and the export is the stored file. The view shows a file by its format: a `FileView` of the `DocumentKinds` service (`tl-presentation` adds one for `pptx`, the pictures of its slides), a `pdf` in the PDF viewer, any other file as a card with name, format and size, downloaded through the download command.

`<document-view input="ch"/>` (`DocumentViewElement`, module `tl-model-search-react`) shows the document on the channel:

- a title bar with the name (`show-name="false"` leaves it out where the surrounding names the document already), only for an account that may write the source attribute an edit switch, the download: for a sole format one button with the download icon that names the format ("Download PPTX"), for several formats the menu of the clique `download` (download icon, "Download") with one entry per format, and a full-size option. In a narrow title bar the download collapses first, to its icon with the label as tooltip, so the edit commands stay buttons;
- the rendering in a sandboxed frame, as [`<html display="document">`](#ready-made-html-html) shows it;
- in edit mode, the source in a Markdown or HTML code editor (a rich-text editor for `tl.model.wysiwyg:Html`) with save and cancel. A `script` document has no edit mode, because the save of the form cannot run the script; its source is changed through `writeSource`.

The view follows the object: a change made by another transaction (an agent editing the text) is shown at once. Without an object, or with an object whose type has no `<document>`, it shows nothing. In TL-Script, `documentExport(doc, format)` returns the export as `BinaryData` (without a format, the kind's first one), `documentFormats(doc)` the formats, and `markdownToHtml(text)` the HTML of a Markdown text.

## Colored values

A value's color is part of the model: two annotations say where it comes from, and one seam answers it.

- **`<color>`** on an enumeration literal (`TLColor`) gives that literal its color as a **role** of the design system (`<color role="success"/>`): `neutral`, `brand`, the four meanings `error`, `warning`, `success`, `info`, or one of eight categories `category-1` … `category-8` that only tell values apart. Neither a literal color value nor a token name is a valid specification; how a role looks, in each theme and mode, is the design system's decision. A literal without the annotation has no color.
- **`<dynamic-color>`** on a type (`TLDynamicColor`) holds the `ValueColorProvider` computing the color of its instances, in the shape `<dynamic-icon>` and `<label>` use for icons and labels. `ColorByExpression` states that algorithm as a TL-Script expression over the object: the demo ticket takes its color from its status, `<dynamic-color><color-by-expression color="t -> $t.get(`demo.tickets:Ticket#status`)"/></dynamic-color>`, so a ticket appears in the color of the status literal it holds. An enumeration literal as the result is colored by its own `<color>`, the name of a role (`x -> 'category-3'`) is that role, any other result — a `Color` value included — and `null` leave the object uncolored. Specializations inherit the annotation.
- **`AnnotationValueColorProvider.INSTANCE`** (a `ValueColorProvider`) answers both: `colorOf(value)` returns the `ValueColor` — the role — of a classifier or an object, and `null` for everything the model gives no color to. `ValueColor` is an `ExternallyNamed` enum; its external name is what reaches the client.

A colored value is displayed as a **pill** in its role, an uncolored one as plain text. The role travels as the single state / descriptor field `ReactValueColor.ROLE` (`colorRole`), filled by `ReactValueColor.putRole(descriptor, value)`; never CSS. The part `Chip` (see [Parts](doc:view-layer/parts)) draws it everywhere - in its TopLogic drawing as `tl-pill` with `data-tl-role="<role>"` and a `tl-pill__label`, nothing but that attribute set; a read-only value of a role is the part `FieldValue` holding that chip. The design-system stylesheet (`style/tl-design-system/components.css`, `src/components/pill/pill.css` in the module `tl-design-system`) gives each role its two tokens — the tinted surface and its line — per mode; the text on it is `text-primary`. Decision and reasoning: `docs/skalen.md`, "Pill: Rolle statt Farbe".

`<text appearance="pill">` asks for a pill whether or not the value carries a colour: a badge, a
status, a tag written as a text rather than read off the model. The colour then follows a
precedence — the colour of the value when the model gives it one, and the colour of the element's
`tone` otherwise — so a status that *is* an enumeration literal keeps the literal's colour, and a
text that is a badge of the application's own making takes its tone. `appearance="text"` (the
default) leaves it as it was: a pill for a value with a colour, plain text for one without. A pill
asked for by the element reads in the size of the text's own `variant`; one the value's colour
produced reads in the pill's own size.

A `tooltip` on `<text>` explains the value to the user pointing at it - what a status means, say.
It is a TL-Script expression. With an `input`, it sees the channel value as a variable named after
the channel, or by the name given with `as`, and is recomputed together with the text and the
colour, so it follows a new value on the channel and an edit of the object it holds. Without an
`input`, it is a constant, e.g. a text in the languages of the application. An empty result or
`null` leaves the text without a tooltip. On a touch screen, a tap on the text shows the tooltip; in
a cell of a table, whose row a tap selects, a tap selects and shows no tooltip (see
[tooltips on a touch screen](doc:view-layer/display#tooltips-on-a-touch-screen)).

```xml
<text
	appearance="pill"
	input="status as s"
	tooltip="#('Status {0}'@en, 'Status {0}'@de).fill($s)"
/>
<text
	label="Draft"
	tooltip="#('Not yet published'@en, 'Noch nicht veröffentlicht'@de)"
/>
```

The pill of a status in a [`<data-list>`](doc:view-layer/lists#the-entry) entry is a `<text>` in the
template of its `<trailing>` slot.

The sites that fill the field:

- **`ReactDropdownSelectControl`** — every option and every selected value passes through its one descriptor factory, so the pill appears in the read-only display of a reference or enumeration attribute (a `<table>` cell, a view-mode `<form>` field), on the chips of the selection while editing, and on the rows of the open dropdown.
- **`ReactResourceCellControl`** — resource cells and tree nodes, beside the type icon.
- **`ReactTextControl`** / `<text>` (`TextElement`) — a channel value rendered through `MetaLabelProvider`; `setText(text, cssColor)` updates both in one patch.

## Tooltips on a touch screen

A finger does not rest on an element, so a touch screen has no hover. In the React UI, a tap shows the tooltip there:

- **On by default, for each touch.** The rule applies to each touch (`pointerType` "touch"), not to a device: on a notebook with a touch screen and a mouse, a tap of the finger shows the tooltip and the mouse shows it on hover. There is no switch. Hover with a mouse or a pen does not change.
- **Which tap shows a tooltip.** A short tap (the finger does not move and lifts before a long press) on an element without an action of its own shows the tooltip that hover shows there, at once: an icon, a status pill, the full text of a cut-off text, a disabled button with the reason. A tap on an element that acts only does its action and shows no tooltip: a button, a link, a field, a field label, a tab, an entry of a tree, a row or an entry that a tap selects (also each cell of a table), and each element with the hand cursor (`cursor: pointer`).
- **When it closes.** After 5 seconds, on the next tap (a second tap on the same element only closes it), and when a scroll moves its element. An interactive tooltip (one with links) that the user touches or moves the focus into stays open while the user works in it, and closes on the next tap outside it or when a scroll moves its element.

**An application that does nothing** gets this for each tooltip that it declares already: the `tooltip` of a `<text>`, the label of an icon button, the reason of a disabled command, the `data-tooltip` of a React component of its own, and the full text of a cut-off text. There is no new attribute.

**To adapt it**, declare the tooltip as for hover. On a phone, an explanation in the tooltip of an element that acts (a button, a table row) is not visible: put it on an element without an action, for example an info icon, or into the visible text. A React component of the application that acts on a click, but is not a button, a link or a field, shows the hand cursor or has a role such as `button`; otherwise a tap on it also shows its tooltip:

```tsx
import { tooltipProps } from 'tl-react-bridge';

// No action of its own: a tap shows the hint.
<span className="bi bi-info-circle" {...tooltipProps(hint)} />
// Acts on a click: a tap opens it and shows no tooltip.
<div role="button" tabIndex={0} onClick={open} {...tooltipProps(hint)}>…</div>
```

**See it in a desktop browser**: in Chrome DevTools, switch on the device mode with a phone (for example "iPhone 12 Pro"). A click is then a touch. Click a status pill: its tooltip shows at once and closes after 5 seconds. Without the device mode, the mouse shows it on hover after a short time.

## Progress

A fraction between 0 and 1 is displayed as a bar with an optional label beside it. `ReactProgressControl` (`TLProgress`) holds the two state entries `FRACTION` and `LABEL` and nothing else - what the fraction counts is the caller's business. A number outside the range is drawn at the end it exceeds, so two counts that disagree give a full or an empty bar rather than one running past its track; `setProgress(fraction, label)` updates both in one patch.

`<progress>` (`ProgressElement`) states the bar one of two ways, never both:

- `<progress input="ch" fraction="…$ch…"/>` — the filled part directly. Such a bar carries no label unless `label="…"` gives it one.
  A fraction expression that answers nothing at all leaves the bar without a share: the client marks the bar `aria-busy` and the design-system stylesheet (`tl-progress`, `progress.css`) sweeps a partial fill over the track instead of filling a share of it, which is how a bar over an operation that does not know how far it has come is written — and an operation that learns its share later switches between the two displays by reporting a number again.
- `<progress input="ch" done="…" total="…"/>` — the two counts the fraction is the ratio of, which are also the label (`3 / 7`) unless `label=` replaces it. A total of zero leaves the bar empty.

Every expression sees the current value of the `input` channel as a variable named after the channel (`$ch`), or by the name given with `as` (`input="job as upload"` makes it `$upload`). The input is optional: a bar counting the model as a whole needs none, and its expressions then see no variable. The bar recomputes on a new channel value, on a change of the object the channel holds, and on a create / change / delete of an `observed-types` type — the last is what a bar counting all objects of a type needs, since no channel value changes when one is added. The observation is the shared `ChannelObjectObserver`, attached and detached with the control.

A table cell needs nothing new: a `CellRenderer` yields `new CellContent.Raw((CellControlFactory) ctx -> new ReactProgressControl(ctx, fraction, label))`, the escape hatch `CellContentReactAdapter` already resolves.
