# tl-chat-classic

The React chat in a classic LayoutServlet application - the **"Albert"** tab. A host opts into it by
depending on this module; depending on `tl-chat` alone gives the chat API and the React chat in
React pages only.

**A temporary bridge.** It gives agents to applications that keep the classic UI until they move to
the React view layer; everything named `LayoutComponent` is to leave tl-core. The engine lacks five
pieces for hosting React in a classic page, and this module works around each of them itself (see
[Temporary workarounds](#temporary-workarounds)). The hand-written `chat-client.js` control that
lived here from #398 to #618 is gone; there is one chat, the React one.

**Parent:** `tl-parent-core` | **Dependencies:** `tl-core`, `tl-layout-react`, `tl-layout-view`,
`tl-chat`

## How it works

A React control is an `HTMLFragment` like any classic control: it writes its root tag, and the
React bridge renders the rest on the client from the control's state. So a classic component can
write one.

1. `ReactViewComponent` (`com.top_logic.ai.chat.classic`) is a `LayoutComponent implements
   ControlRepresentable`. Its `view` attribute names a `.view.xml` below `/WEB-INF/views/`. When
   it is first validated as a visible component of a window (`doValidateModel`), it builds that view's
   control tree, as `ViewServlet` would. Validation is part of the command phase that precedes the
   rendering: building the tree may set the component's model (item 6), and a state change during
   rendering is an error ("State modification during rendering").
2. **The React window is the classic window.** The tree is registered in `ReactWindowRegistry`
   under the name of the classic window, which its sub-session is registered under in the session
   (`LayoutContext.getWindowId().getWindowName()` of the sub-session). That is what
   makes the two update paths meet in one page:
   - A React command (`/react-api/command`) carries that window name. `ReactServlet` resolves it to
     the classic sub-session *and* to the classic `MainLayout` (`ReactWindowReplay.installSubSession`
     returns its `SubsessionWindow`), so the classic repaints and `InfoService` messages a React
     command causes are forwarded to the page over the React event stream (`/react-api/events`).
   - Classic commands keep going through the AJAX servlet, which re-renders this component - and
     with it the React root tag, with the tree's current state - when its tab is shown.
   - The chat's commands are React commands of its chat controls, so they go the same way.
3. The tree gets the window chrome a React page has: the snackbar (the window's error sink, so an
   error of a React command is shown over the classic page), the context menu and the dialog
   manager.
4. The component writes a `div.tlReactHost` carrying the React theme's attributes (`data-theme`,
   `data-tl-mode`, `data-tl-density`), the root tag inside it, and a script that loads
   `script/tl-react-host.js` once per page. That script installs the React client resources and
   mounts the controls (E1, E3).
5. Lifecycle: the tree is built once per window and kept, so a tab switch or F5 of the classic page
   shows the same conversation. A tab that was never shown has no tree. Each validation of the visible
   component checks the tree: if the registry closed the window or requested a rebuild
   (`WindowEntry.requestRebuild()`), it builds another one and invalidates the component, so that the
   page is repainted. The rendering builds a tree only if the window was closed or marked for a rebuild
   after the validation. The tree is detached while the component is invisible and closed with the
   window (`notifyRemoveFromMainLayout`). It is written inside the registry's `Interaction`, because
   the React servlet and the agent refresher change the same tree from other threads.
6. `<view-bindings>` connects channels of the view with state of the window outside of it. Each entry
   is a `ViewBinding`: `bind(LayoutComponent, ViewContext)` is called once for each tree, after it is built and before
   it is displayed, and the returned `Registration` is disposed with the tree, not when the tab is
   hidden.

**`<model-channel>` connects the component's model with a channel of the view** (`ModelChannelBinding`),
in both directions. A `<chat-conversation>` shows only the chat of its `input` channel, and a classic
command cannot write a channel of the view; it can give the component a model. A model the classic UI
gives the component (`<showComponent>` with `<input/>`, a goto, a classic channel wired to its model)
is written to `channel` at once, also while the tab is hidden; a chat the user opens in the view
becomes the component's model. When the tree is built (item 1), a model the component has already is
written to the channel, otherwise the channel's value becomes the model (the new conversation the
shipped view opens with). A listener of the channel that
answers with another value wins, and the model follows it. While the view holds unsaved changes that
the switch would discard, the user is asked first and the model stays with what the view shows. A
change of the model - another model, a change or the deletion of the model object - does not repaint
the component (`invalidateForModel`): the view's controls follow the channels themselves, and a
repaint would mount the whole chat anew. A
classic command therefore starts a conversation with `chatStart(subject: …, text: …)` and shows it
with `<showComponent><input/><global-target name="tl-chat/chat/agent.xml#AgentContent"/></showComponent>`
(`tl-ai-demo`'s "Chat starten" tab does).

## The tab and the view

| File | Role |
|--|--|
| `WEB-INF/layouts/mainTabbar.layout.overlay.xml` | Prepends the Albert tab to a host's `mainTabbar`. |
| `WEB-INF/layouts/tl-chat/chat/tabLayout.layout.xml` | The tab. The reusable piece: a host that builds its own tab bar references it. |
| `WEB-INF/layouts/tl-chat/chat/agent.xml` | The `ReactViewComponent`, `view="tl-chat-classic/chat.view.xml"` with `<model-channel channel="chatSession"/>`, the only content of the tab. The tab is the one security node of the chat. |
| `WEB-INF/views/tl-chat-classic/chat.view.xml` | The default chat: the user's chats, the conversation, a rail with Progress, Sources and Documents (`tl-chat/chat-documents.view.xml`, shared with the React page), and the rail's pane, in which the agent's `present` shows a table, a chart, a form or a document (#649). Generic on purpose - no application facts. |

The layout paths stay `tl-chat/chat/…`: they are how a host's persisted layouts and its
`component-access` entries name these components (see `tl-ai-demo/src/main/webapp/WEB-INF/conf/secdemo.config.xml`).

**An application configures its chat by its own view.** The agent (`<chat-conversation agent=…>`),
facts about the situation (`<context>`, `<selection>`), the rail sections - everything the chat
elements offer - is written in a `.view.xml` of the application, and its tab points a
`ReactViewComponent` at it. `chat.view.xml` here is the example to start from. A layout of its own
also needs the `<model-channel>` entry with the `input` channel of its view. Without it, a chat
started by a classic command runs, but the tab does not open it.

**A copy keeps the pane's three parts together** (#649): the `paneObject` channel,
`present="paneObject"` on `<chat-conversation>` and `<presentation-pane input="paneObject">` in a
section of the `<side-rail>`. Without `present` the agent is not offered the `present` tool and answers
"show me all X as a table" in text; without the pane it puts the table on a channel nothing displays
and tells the user they see it. `<selection channel="paneObject">` belongs with them: it tells the agent which object the pane
shows. Since #30870 the pane is `detachable` with the channel `paneDetached`, which the rail sections
read in their visibility; `ReactViewComponent` puts an unlisted `DetachedPanels` into the view's scope,
so the pane (and a detachable `<panel>`) opens in a browser window of its own also in a classic tab,
where the window is the way back. A copy is a copy - a view overlay cannot change the `<chat-conversation>` element, because the
children of a view are an unkeyed list - so an application updates it when this file changes.

## Temporary workarounds

Each is marked in the code with "Temporary workaround for the classic-UI bridge (En)". Remove a
workaround when the engine provides the piece, and the whole module when the classic UI is gone.

| | What the engine lacks | What this module does instead | Where |
|--|--|--|--|
| **E1** | A style boundary between the classic theme and the React stylesheets. The React CSS assumes it owns the document (`.is-control { height: 100% }` - `is-control` is also the class of every classic control -, `html, body {…}`, `*`), and the classic theme's element rules (`button:not(.disabled, :disabled):focus { color: … }`) reach React controls. | `tl-react-host.js` loads every React stylesheet as a constructable sheet wrapped in `@layer tl-react { @scope (.tlReactHost, .tlReactPortal) {…} }`, with `:root` → the scope root, `html`/`body` → the host as scope root (`:scope.tlReactHost`) and a rule keyed on a theme attribute (`[data-theme=…]`, `[data-tl-mode=…]`, `[data-tl-density=…]`) given a `:scope[…]` variant. Both spell out `:scope` because inside `@scope` a selector that names none matches descendants of the root only: until #649 the dark theme's tokens and the page background, colour and font of a React page's body never reached the host, so the classic tab stayed light in the dark theme. `@font-face`/`@keyframes` and the page's layer order (`@layer tl, mui;`) stand beside the scope. A stylesheet the React page imports into a cascade layer (`<style>@import url(…) layer(tl);</style>`, every engine stylesheet since 8.0.0-alpha10) is fetched by the script - a constructable sheet ignores `@import` - and nested as that layer inside `tl-react`, so the engine's sheets rank below the unlayered ones as on a React page. One unlayered reset inside the scope (`all: revert-layer`, specificity above any classic rule) gives every React element the React layer's value. Elements React portals into `<body>` (tooltip host, menus, popovers, suggestion lists) are marked `.tlReactPortal` and get the theme attributes. Such an element is the popup's own surface (`.tl-menu`, `.tl-popover`), but a rule naming no `:scope` never matches the scope root, every compound of it included: the bridge's menus drew their rows on no surface, without background, shadow or width. Every selector item therefore gets a variant whose first compound is a portal root, `:where(:scope.tlReactPortal):is(<first compound>)<rest>` (same specificity; a pseudo-element of a one-compound item follows the `:is()`); the host gets none, it is the classic page's element. | `script/tl-react-host.js` (`scopedSelector`, `portalRootItem`) |
| **E6** | A key boundary between the classic page and the React controls in it. The classic key handler sits on the document (`BAL.installKeyBindingHandler`), sends Escape and Enter to the window control on the server, cancels them and stops their propagation; the bridge's keyboard dispatcher listens on the document after it and stands down for a cancelled key, so Escape closed no React menu or popover. | `tl-react-host.js` listens for keydown on `<html>`, after React's own handlers (on the host and on `<body>` for portals) and before the document: a key from a host or a portal root is stopped there and handed to `TLReact.dispatchKeydown`, as on a React page; the classic handler never sees it. | `script/tl-react-host.js` (`routeReactKeys`) |
| **E2** | A public way to build a React window's root tree: `ViewServlet.displayWindow` builds snackbar, context menu and dialog manager in private methods, and does the bookkeeping of the window it renders into. | Rebuilt the same way. That includes the handover: the window name is the browser tab's, so a tab that showed `/view/` before the classic UI hands this component the React page's window. The component releases the tree the window displayed before (or it lives on unseen, observing the model and offering its `present` channel to the classic run, #649), issues a new page-load token (so the React page's late unload report is ignored instead of detaching the classic tree) and records the classic view as what the tab renders (so `/view/` in the same tab builds the React page anew instead of rendering the classic tree). | `ReactViewComponent.windowRoot`, `releaseReplacedTree`, `takeOverPage` |
| **E3** | A way to load the React client resources (import map, module scripts, stylesheets, theme tokens) into a classic page: `ClientResources` writes them only into a React page's `<head>`, and `tl-react-bridge` discovers controls only on `window.load`. | The component renders that head markup into a string and writes the script `tl-react-host.js` with its content version (`ClientResources.getURL`, as the head markup's own resources are versioned), so a browser loads a changed script after a deployment; `tl-react-host.js` loads its classic scripts first (as a React page runs them before the import map), imports the modules as one module graph and calls `TLReact.discoverAndMount()`. The import map cannot be added then: Firefox ignores an import map added to a page that has one or has loaded a module script (#30508; only Chromium merges it). `ReactImportMapContribution`, an `import-map-contributions` entry of `JSFileCompiler`, therefore puts the React entries into the one import map of every classic page; the script imports a module with a specifier by that specifier and adds the head markup's import map only if the page's lacks an entry. | `ReactViewComponent.writeBootScript`, `ReactImportMapContribution`, `script/tl-react-host.js` |
| **E4** | A shared request lock: `ReactServlet` revalidates the classic `MainLayout` for a React command without entering the classic window's `RequestLock`, which `AJAXServlet` holds for every classic request. | `ReactCommandLockFilter` (`META-INF/web-fragment.xml`, `/react-api/command`) enters that lock as a reader. **Gap left:** `/react-api/upload` - its window name is in a multipart body a filter cannot read; per window only, a display glitch at worst. | `ReactCommandLockFilter` |
| **E5** | Start pages that stay where the application put them: `tl-layout-view`, which `tl-chat` depends on, sets `ApplicationPages` `startPage`, `loginPage`, `loginRetrySSO` and `logoutPage` to `/view/` and `unknownAccountPage` to `/view/unknown-account.view.xml` for every application that has it on the classpath. Up to 8.0.0-alpha9 a classic host had no `app.view.xml`, so its login failed; since alpha10 `tl-layout-view` ships a default one, and the login would land a classic host's users in the engine's empty React shell instead of the application. | `tl-chat-classic.conf.config.xml` sets the five pages back to the values of tl-core (`/servlet/LayoutServlet`, `/jsp/main/LoginErrorPage_unknownAccount.jsp`). The configuration of this module loads after `tl-layout-view`, and before the application's own files and its deploy aspects, so a host's `ApplicationPages` entry (an SSO `loginPage`, its own `logoutPage`, or `/view/` for a React-first host like `tl-ai-demo`) still wins. `TestClassicHostConfig` pins the values. | `WEB-INF/conf/tl-chat-classic.conf.config.xml` |

Known limits of the workarounds:

- An `!important` rule of the classic theme still wins over the E1 reset.
- React's own rules on `body` state (e.g. a class the drag shield sets on `<body>`) do not apply in
  the scope.
- Every classic re-rendering of the tab mounts the React root again, and the bridge then reopens its
  event stream: the server logs "SSE connection REPLACED" per tab switch. Harmless - the queue keeps
  its events - but it is log noise a React page does not make.
- The React chat follows the theme the user selected for the React UI, or the default one; it does
  not follow the operating system's dark mode, because the classic page around it does not either.

## Resources

- `WEB-INF/conf/tl-chat-classic.conf.config.xml` registers the `tl-chat-classic-messages` bundle,
  whose key `chat.layout.agent.title` is the `resPrefix` title of `agent.xml`, and sets the start
  and login pages back to the classic ones (E5).
- The chat's client bundle (`/script/tl-chat-ui.js`, `tl-chat-ui.css`) is registered on
  `ClientResources` by `tl-chat`. A host needs no entry of its own; see `tl-chat/CLAUDE.md`.
- `WEB-INF/themes/core/theme-settings.xml` declares the `TL_CHAT_AGENT` icon of the tab.
- `META-INF/web-fragment.xml` registers `ReactCommandLockFilter` (E4).

## Tests

- `mvn -pl tl-chat-classic test -DskipTests=false` runs the engine's generic suite over this
  module's files (layout normalization among them), `TestReactCommandLockFilter` and
  `TestClassicHostConfig` (what a classic host gets with no configuration of its own: the chat bundle and the classic start pages, E5).
- `TestModelChannelBinding` covers the binding (model to channel on a displayed and a hidden tab and
  before the first display, channel to model, a correcting listener, unsaved changes, a conversation
  started with `chatStart` and given as model, the end of the tree), and `TestAlbertTabModelChannel`
  that the shipped tab binds a channel its view shows the conversation on.
- `TestReactViewComponentValidation` validates and renders a real `MainLayout` with the shipped tab: the
  tree is built by the validation, not by the rendering, and only for a visible tab; a requested
  rebuild repaints it, a change of the model does not.
- The bridge itself is verified end to end in a browser against `tl-ai-demo`'s classic UI; there is
  no automated browser test of it in this repository.
