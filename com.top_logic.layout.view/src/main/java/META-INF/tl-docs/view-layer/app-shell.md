---
description: Read before extending app.view.xml - the application shell, sidebar items, badges and the rail chrome, the account menu with its pages and <command-group>, the About dialog (ApplicationInfo, LibraryTable, version.json), login and anonymous sessions with the login view, the language of a session and the URL parameter lang that presets it (ContentHandlersRegistry.LANG_PARAMETER), answering the request of another servlet with an anonymous entry point (ViewServlet.forwardToView), the help button and help window of the shell with the help page a view names (<view help>, the lookup of a value anchored at the displayed controls with ReactControl.anchorValue, VisibleTree, SSEUpdateQueue.displayedValue and windowDisplayedValue), the safe areas of a phone screen (viewport-fit=cover, env(safe-area-inset-*)), the density a user starts with (default-density of UIThemeService), and the state marks for transitions.
order: 80
---

# The application shell

## The application shell: extending `app.view.xml`

`tl-layout-view` ships the shell an application is displayed in as `WEB-INF/views/app.view.xml` — the `default-view` of `ViewConfig`: an `<app-shell>` with the system notices (`<maintenance-notice/>`, `<session-timeout-notice/>`), a `<sidebar>` of two sections - `application`, left empty for the application, and `system` with the `administration` item - and an `<app-bar>` with the drawer-toggle slot `appbar-leading`, the projection slot `appbar-content` and the development menu plus the account area (`dev-menu.view.xml`, `user-menu.view.xml`) in its trailing area. An application does not copy it, it extends it with a **same-path overlay**: a `WEB-INF/views/app.view.xml` of its own module, which the `ViewLoader` merges onto the shipped one in dependency order. The general merge rules - keys, positions, overrides, anonymous elements - are described in [extending a view with a same-path overlay](doc:view-layer/overlays); what follows is what they mean for the shell.

- The overlay addresses the shell's sidebar and app bar by their ids, wherever the shell keeps them: `<sidebar config:ref="sidebar">` and `<app-bar config:ref="app-bar">`, written directly in the `<view>`; the two slots of the app bar by their names, e.g. `<slot config:ref="appbar-content">` to give it an `<empty>` fallback (see [the slots](doc:view-layer/layout#content-shown-in-an-enclosing-region-slot-and-slot-content)). (The slots of `<app-shell>` — `header`, `notices`, `content`, `footer` — hold **at most one element of a kind**, the slot lists being keyed by the configuration interface of their entries, so an overlay that writes the path, `<app-shell><content><sidebar>`, extends the same sidebar; two elements of the same kind in one slot are rejected.)
- Single-valued properties written in the overlay replace the shell's: the `<title>` of the app bar, the `active-item` of the sidebar.
- The rail chrome (`<header>`, `<footer>`, … of the sidebar) is a list of arbitrary elements; the overlay marks its list with `config:override="true"` to replace the shell's neutral texts instead of adding to them.
- Sidebar items are keyed by `id`, the items of a section as well. The application writes its items into the shell's section `application`, which the overlay reaches by naming its id among the items of the sidebar: `<section id="application">…</section>`. The section stands before the `system` section, and both are set off from each other by a divider that disappears with a section none of whose items is shown — for a user without the Administration right, the system section and its divider are gone. An item written directly into the items of the sidebar, without a position, is appended after the system section.
- Channels the items read go in the `<channels>` of the overlay's `<view>`; they are added to the (empty) channels of the shell.
- Channels every view of the browser window reaches - also a page behind a `<view-ref>` and a tile-stack frame - are window channels in `<app-shell><window-channels>`, keyed by name like the channels of a view and referenced as `window:<name>`, see [window channels](doc:view-layer/channels#window-channels).

```xml
<view xmlns:config="http://www.top-logic.com/ns/config/6.0">
    <sidebar config:ref="sidebar" active-item="home">
        <header config:override="true">
            <text><label><en>My App</en></label></text>
        </header>
        <section id="application">
            <nav-item id="home">
                <view-ref view="home.view.xml"/>
                <label><en>Home</en></label>
            </nav-item>
        </section>
    </sidebar>
    <app-bar config:ref="app-bar">
        <title><en>My App</en></title>
    </app-bar>
</view>
```

`<session-timeout-notice/>` counts down to the end of the session and warns `lead-seconds` (300) before it. Every request that carries the session restarts the container's inactivity timeout, whatever servlet answers it - a React command, a page, a stylesheet, an application's own servlet - and the `SessionActivityFilter` of `tl-layout-react`, mapped to every request, tells the notice about each of them (`ReactWindowRegistry.noteActivity`). A servlet of an application therefore needs nothing of its own for the notice to count from its requests.

An application that defines its whole shell itself writes `<app-shell config:override="true">` in its copy; the copy then takes the place of the shipped shell as a whole (channels of its `<view>` are still added to the shell's, which has none). `com.top_logic.demo.react`'s `app.view.xml` is a complete overlay example; `TestAppShellOverlay` pins the merge behavior.

### The screen of a phone: safe areas

The page fills the whole screen of a phone, also behind the notch and the home indicator: `ViewServlet` writes `viewport-fit=cover` into the viewport meta tag. The browser then gives the areas where text and controls must not be as `env(safe-area-inset-top)`, `-right`, `-bottom` and `-left`. The stylesheets of the design system keep text and controls out of these areas, and the backgrounds go to the edge of the screen:

- the app bar at the top and at its sides, the bottom bar at the bottom and at its sides, the notices at their sides;
- the content of the shell at its sides, and at the bottom when the shell has no footer; the shell at the top when it has no header. A sidebar that is the content of the shell extends its rail into this area, so that the rail goes to the edge and its items do not;
- a drawer at the edge of the browser window, a maximized window, the margin of a window that is not maximized, a window that the user moves or resizes (it stops at the safe areas; on a desktop it moves up to the edge of the browser window), the snackbar, a floating action button at the browser window, the full-screen image view and the login backdrop.

**On by default.** This is on for each application that shows the React UI through `ViewServlet`. There is no configuration and no switch. Only a browser that reports safe areas gives values that are not 0, for example Safari on an iPhone and Chrome on an Android phone with a camera cutout in the screen. On a desktop and on a device without such areas, all values are 0 and nothing changes. The classic UI keeps its own viewport meta tag and does not change.

**An application that does nothing** gets pages that fill the whole screen, and the shipped elements of the list above keep the safe areas free. The Material UI renderer (`com.top_logic.layout.react.mui`) keeps the areas free in its app bar, its windows (maximized, moved and resized), snackbar and floating action button in the same way.

**An element of the application at an edge of the screen** can be below the notch or the home indicator: a bar of its own with `position: fixed`, or an element in the `header` or `footer` slot of the shell that is not the app bar or the bottom bar. Its stylesheet keeps the area free with `env()`, and its background can go to the edge. There is no design token for the insets. `max()` keeps the usual padding where an inset is 0:

```css
.my-app-toolbar {
	position: fixed;
	inset-inline: 0;
	bottom: 0;
	padding-bottom: max(var(--tl-space-sm), env(safe-area-inset-bottom));
	padding-left: max(var(--tl-space-md), env(safe-area-inset-left));
	padding-right: max(var(--tl-space-md), env(safe-area-inset-right));
}
```

**See it in a desktop browser.** The device mode of Chrome DevTools (for example "iPhone 12 Pro") sets the size of the screen, but no safe areas. Set them with the protocol of DevTools: open the command menu (Ctrl+Shift+P, on macOS Cmd+Shift+P), run "Show Protocol monitor", and send the command `Emulation.setSafeAreaInsetsOverride` with the parameters `{"insets": {"top": 47, "bottom": 34}}` (an iPhone held upright) or `{"insets": {"left": 47, "right": 47, "bottom": 21}}` (held sideways). The app bar then has 47 px more at the top, and its buttons start below that area. The parameters `{"insets": {}}` remove the areas again. On a Mac with Xcode, Safari in the iOS Simulator shows the real areas.

## The sidebar: item kinds, badges and the rail chrome

`<sidebar>` (`SidebarElement`) is the navigation rail of an application shell. It holds a list of items and the chrome of the rail itself; the items are keyed by their `id`, so a configuration fragment of another module adds, repositions (`config:position`) or overrides a single item.

Four kinds of item:

- `<nav-item id icon route badge badge-role badge-label hidden>` leads to a page. Its content — written directly inside it, usually a `<view-ref>` — is built when the item is first selected, and its `id` is the route segment it contributes (see [URL routing](doc:view-layer/navigation#url-routing-what-ends-up-in-the-address-bar)).
- `<group id icon expanded>` gathers further items under a heading the user folds away. A group holds items, not content: the navigation items inside it lead to the same places and are addressed at the sidebar itself, so a group nests inside a group without changing where anything is displayed. Whether it is folded is remembered per user under the group's `id` (`PersonalizingExpandable`, the states stored as one JSON map beside the rail's own collapsed state), and applied to a group at any depth when the item list is pushed. Selecting an item - by a click, an address, the back button or `<show-view>` - expands the groups around it without changing what is remembered; a reload of the item displayed leaves the groups as the user has them. On a folded rail a group opens as a flyout listing its items.
- `<section id icon>` sets the items written inside it off from the ones around it by a divider and heads them by its `label` where it has one. A section does not fold: its items stand in the rail as if they were written at the level of the section, all of them visible, where a group would fold them away. Which dividers and headings are drawn follows from the sections that currently show something: a divider stands between two neighbouring entries of which at least one is a section, never at the start of a list, and a section none of whose items is drawn — every item denied, hidden or not written yet — is left out together with its heading and its divider. A section nests in a section and in a group; on a folded rail only its icon stays of the heading, and in the flyout of a group it is drawn under its label between dividers. Like the menu groups of a `<menu>` (see [commands](doc:view-layer/commands)), a section is how an extensible list offers its contributors a place: a fragment names the section's `id` and adds its items to it.
- `<command-item id>` runs a command instead of leading somewhere. The `<action>` it hosts is a `ViewCommand`, whose label, image and [badge](doc:view-layer/badges) the item displays, so the item reads like the button of the same command elsewhere. The item follows the command's executability for as long as the rail stands: invisible is not displayed, not executable is displayed out of reach (greyed), and the item takes its place back as soon as the rules allow it. The reason a rule gives for disabling the command (the text of a `<disabled-if>` expression, say) is what the item shows when the pointer rests on it, as the button of the same command does. The control refuses an activation of an item in either state, so a client addressing the command directly does not bypass the rules.

`<nav-item>`, `<group>` and `<section>` take an `<access-control operation="…"/>` (see [access control of UI units](doc:view-layer/access-control)): the entry of an item the current user can never reach is not drawn and its content is not created, a group or section whose access is denied withholds everything inside it, and the check of a group or section applies to the content of every item in it. A `<visibility>` condition shows an item, group or section only for some objects (see [showing a unit only for some objects](doc:view-layer/access-control#showing-a-unit-only-for-some-objects-visibility)).

`active-item` names the navigation item the sidebar opens with; without it, the first navigation item. The sidebar opens it only for a user who sees it: an item withheld by its `<access-control>` or its `<visibility>` (or by that of a group or section around it) when the sidebar is built is replaced by the first navigation item the user sees, in the order the items are listed. An application shell whose start page is meant for accounts - a chat, say - therefore needs no second shell for anonymous visitors: their sidebar opens the first page they may see. This decides the start only; an item that is open when its entry is withheld later stays open.

`<empty>` holds what the sidebar shows beside its items while the user sees no navigation item, e.g. whom to ask for access. No item is open then, no content of a withheld item is created, and the sidebar contributes nothing to the URL. As soon as a navigation item is shown, the sidebar opens it in place of the empty content: the `active-item` if the user sees it, otherwise the first item the user sees. Empty content in which the user entered something stays until the user chooses an item. Without `<empty>`, the area beside the items is blank. A `<tab-bar>` behaves the same way, see [no visible entry](doc:view-layer/access-control#no-visible-entry-empty).

```xml
<sidebar active-item="plans">
    <empty>
        <inset>
            <alert severity="info">
                <message>
                    <en>No area has been released for your account yet.</en>
                    <de>Für Ihr Konto ist noch kein Bereich freigegeben.</de>
                </message>
            </alert>
        </inset>
    </empty>
    ...
</sidebar>
```

An item whose entry is withheld is not opened at all while it is: a URL naming it is taken up like a URL naming nothing (the sidebar keeps the item it shows, and the address bar is corrected to it), and the select command of the client and a `<show-view>` leading through it are refused with the message that the view is not available - the show stops there and writes no channel of the view behind the item. Its route stays declared, so the same URL opens the item once its entry is drawn again.

```xml
<sidebar active-item="attributes">
    <header>
        <text>
            <label>
                <en>Application</en>
                <de>Anwendung</de>
            </label>
        </text>
    </header>
    <header-collapsed>
        <text>
            <label>
                <en>A</en>
                <de>A</de>
            </label>
        </text>
    </header-collapsed>
    <items>
        <section id="data">
            <label>
                <en>Data</en>
                <de>Daten</de>
            </label>
            <nav-item id="attributes" icon="css:bi bi-card-list">
                <view-ref view="attributes.view.xml"/>
                <label>
                    <en>Attributes</en>
                    <de>Attribute</de>
                </label>
            </nav-item>
            <nav-item id="tickets" badge="ticketCount" icon="css:bi bi-chat-left-text">
                <view-ref view="tickets.view.xml"/>
                <label>
                    <en>Tickets</en>
                    <de>Tickets</de>
                </label>
            </nav-item>
        </section>
        <group id="demos" expanded="false" icon="css:bi bi-collection">
            <label>
                <en>Demos</en>
                <de>Demos</de>
            </label>
            <nav-item id="charts" icon="css:bi bi-bar-chart-line">
                <view-ref view="demo/chart-demo.view.xml"/>
                <label>
                    <en>Charts</en>
                    <de>Diagramme</de>
                </label>
            </nav-item>
        </group>
        <nav-item id="print-view" hidden="true">
            <view-ref view="print.view.xml"/>
            <label>
                <en>Print view</en>
                <de>Druckansicht</de>
            </label>
        </nav-item>
        <section id="info">
            <command-item id="about">
                <action class="com.top_logic.layout.view.command.GenericViewCommand"
                    image="css:bi bi-info-circle" inputs="ticketCount"
                >
                    <label>
                        <en>About</en>
                        <de>Info</de>
                    </label>
                    <executability>
                        <null-input-disabled/>
                    </executability>
                    <notify expr="#('{0} tickets.'@en, '{0} Tickets.'@de).fill($ticketCount)"/>
                </action>
            </command-item>
        </section>
    </items>
    <footer>
        <view-ref view="user-menu.view.xml"/>
    </footer>
    <footer-collapsed>
        <text>
            <label>
                <en>A</en>
                <de>A</de>
            </label>
        </text>
    </footer-collapsed>
</sidebar>
```

A label is written as a `<label><en>…</en><de>…</de></label>` child; the `label="…"` attribute of the same property names a resource *key*, which an application that keeps its texts in the view file does not have — such a key shows up in the rail as `[TL]`.

**`hidden`** withholds a `<nav-item>` from the rail while leaving it reachable by its route: the page a URL leads to directly, which has no place of its own in the navigation. Routing, content creation and `getChildGroups()` are untouched by it, so a deep link and `<show-object>` reach such a page exactly as they reach a listed one; what is refused is a *selection* sent by the client, which would otherwise switch to a view the user interface does not present.

**`badge`** names a channel whose value is displayed beside the item's label — the number of things waiting in the page it leads to; on the folded rail it stands over the corner of the icon, and the entry is named by its label and its badge. `badge-role` chooses its color role and `badge-label` names a dot for a screen reader. A `<command-item>` shows the badge of its command, an `<item>` of a `<bottom-bar>` takes the same three attributes. The value rules - `null`, `false` and `0` show nothing, above 99 shows `99+`, `true` a dot - and how a badge follows the model are described in [Badges](doc:view-layer/badges). A count over a whole type reads no channel at all, and therefore names the type it counts as an `observed-types` of its `<derived-channel>` — without that, a channel with no inputs is computed once when the view is built and never again:

```xml
<derived-channel name="ticketCount"
    expr="{ tickets = all(`demo.tickets:Ticket`).size(); if($tickets == 0, null, $tickets); }"
    observed-types="demo.tickets:Ticket"
/>
```

**The chrome of the rail** is four lists of view elements outside the item list: `<header>` and `<footer>` stand above and below the items for as long as the rail is on screen, and `<header-collapsed>` / `<footer-collapsed>` replace them while the rail is folded to a narrow strip — room for an abbreviation or an avatar, not for a name and a search field. Each list is created eagerly with the sidebar and may hold any element, a `<view-ref>` included; the views written there are addressed at the sidebar without a key, since whoever reaches them reaches them by opening the rail and nothing else. Left empty, the rail begins with its first item and ends with its last.

The text of the rail - header, footer, items and the headings of sections - starts `--tl-space-sm`
from its edge in both densities: the items are rows, not fields, and the inset of a field
(`--tl-space-control-x`, 4px in the compact density) does not apply to them.

**`SidebarItemElement` is the extension point** for an item kind the configuration does not cover — items computed from the model, say, one per project of the current user. An implementation answers two things:

- `createSidebarItem(ViewContext, ItemSite)` builds the `SidebarItem` (`NavigationItem`, `GroupItem`, `SectionItem`, `CommandItem`), or `null` for an item that must be omitted, e.g. because access is denied. The item is built *before* the control that displays it exists, so whatever the item has to say to that control — a badge to keep up to date, an executability to follow — is registered through `ItemSite.addBinding(Consumer<ReactSidebarControl>)` and run as soon as the control is there. Inside such a binding, `addAttachListener` / `addDetachListener` start and stop model observation, `addCleanupAction` removes listeners again, and `updateBadge(id, text)` / `refreshItems()` push a changed item list to the client (items are held as objects and serialized as a whole, so a change to one of them reaches the display only with the list it belongs to). The content of a navigation item is built later still, in `ItemSite.contentContext(context, key)` — the context that says where that content will sit, which is what makes an item's page revealable before it has ever been selected.
- `getChildGroups()` reports the content the item holds, keyed by the id of the item displaying it. An item displaying no content of its own holds nothing; an item holding further items (a group, a section) answers what those hold, so that every navigation item of a sidebar — nested or not — is addressed at the sidebar itself. An element that holds content and does not report it hides every view below it from navigation (see [Where a view is mounted is known statically](doc:view-layer/navigation#where-a-view-is-mounted-is-known-statically)).

Build the items of a nested list with `SidebarElement.createItems(elements, context, site)`, passing the site on unchanged: an item then behaves the same wherever it is written.

## The account menu: preferences as pages

The `<menu id="account-menu">` of `user-menu.view.xml` is composed in this order, each part set off from the one before by a separator: the **head** naming who is logged in, the one-decision preferences of the person from `<command-sources>` (`<language-commands/>`, `<theme-commands/>`, `<density-commands/>`, `<table-view-commands/>`, `<start-page-commands/>`), the commands of its `<groups>` (the group `account`: *Settings*, *My latest changes*, *Session log*, and what a module adds), and last the `<commands>` of the menu itself (*Logout*). Every menu is composed that way: sources, then groups, then `<commands>`. Leaving the session stays behind every group, also behind one a module contributes without a position, and is not the entry the keyboard lands on when the menu opens.

**The head** is an avatar with the name and, under it, the login name. It is configured on the menu: `identity-name` names the channel carrying the account (its label is the name, and the avatar's initials), `identity-login` the channel carrying the login name. Both are read each time the menu opens, so a change is current; without `identity-name` the menu has no head. The login line is left out where the login name equals the name. The head is no entry: it cannot be chosen, takes no focus, and the arrows pass over it. `user-menu.view.xml` takes `accountName` for the name - an overlay redefines that channel to name the account differently - and its own channel `accountLogin` for the login name.

Each preference source offers a choice among alternatives (or, for the tables, switches). Listed one under the other they would make the menu as long as the number of alternatives, so the menu shows a source as a **page**: one row that names the preference and shows the choice in force, and that opens the alternatives in the same menu.

```xml
<menu id="account-menu">
    <command-sources>
        <page image="css:bi bi-translate"><language-commands/></page>
        <page image="css:bi bi-palette"><theme-commands/></page>
        <page image="css:bi bi-display">
            <label><en>Appearance</en><de>Darstellung</de></label>
            <density-commands/>
            <table-view-commands/>
        </page>
        <start-page-commands/>
    </command-sources>
</menu>
```

- **The row** reads *Theme  System ›*: the title of the page, the label of the alternative in force as its value, and a chevron. The value is the label of the first entry on the page that is in force and not a switch; a page offering switches only (the tables) shows no value.
- **The icon** of the row is the `image` of the `<page>`, as on a command.
- **The title** is the `label` of the `<page>`; without one it is the label of the page's only source (*Language*, *Theme*). A page with several sources and no `label` is a configuration error. A page does not nest in a page.
- **A page without entries is left out together with its row**: a language source with a single language, a theme source with a single theme. The rows of consecutive pages stand together as one section, without a heading.
- **On the page**, the way back (*‹ Title*) comes first, then the groups of its sources with their headings and entries as they would stand in the first level. A page with one source shows no heading of its own, since the title names it.
- **A source outside a `<page>`** keeps its heading and entries in the first level, as before. A [same-path overlay](doc:view-layer/overlays) of a module can contribute a source either way, e.g. a `<page>` of its own next to the three above.
- **A `<command-group>`** is a group of commands written in the view, like a `<group>` of `<groups>`, that stands among the sources where it is written. The groups of a menu always precede its sources, so a group that belongs after the rows of the pages is written as the last `<command-group>` of `<command-sources>`. Like a group, it is set off by a separator, headed by its `label` where it has one, and left out while none of its commands is available; its commands follow their input while the menu is displayed. Like the other sources it carries no `id`: an overlay contributes a `<command-group>` of its own beside it.

**The start page** is a switch, `<start-page-commands/>`, in the first level between the preferences and the account's entries, and not on a page: it is on while the page in view is the stored start page, and running it remembers the page or forgets it again. Whether it is on is read each time the menu opens - after a navigation, too - and the menu stays open on a switch. A page without an address of its own is not offered it. The action `<remember-start-page/>` stays for other uses.

**An entry with a description** shows a second line under its label (`CommandModel#getDescription()`, `SimpleCommandModel#setDescription`). The theme page uses it for its first entry, *System*, which follows the operating system and is set off from the themes by a separator (it has no clique, the themes share the clique `themes`): *Follows the operating system · Dark*, naming the theme the system's appearance selects. The server does not know which appearance the operating system prefers, so it sends both (`description`, `descriptionDark`) and the client shows the one that applies, following the system's `prefers-color-scheme` - not the mode of the page, which a chosen dark theme sets on a light system.

**Resetting the personal settings** is no entry of the menu: it discards a lot and would stand beside the entries it discards. It is a section at the end of the *Account* tab of the settings dialog (`settings-tabs.view.xml`), with a sentence saying what is lost and the same confirmation.

Choosing an entry on a page - an alternative (language, theme, density) or a switch (the *Tables* group: striped rows, column lines) - applies it at once and **leaves the menu open** on its page, showing the choice in force; a choice that reloads the window (the language) ends the menu with the reload. A switch leaves the menu open in every menu. A page carries only choices; a command that opens something belongs on the first level, where choosing it closes the menu. Opening a page puts the focus on the alternative in force. A choice row shows the `image` of its `<page>` like any entry; the value and the chevron set it apart. A row without one keeps an empty icon space where the first level has icons, so that the titles align. The menu opens on the first level each time, keeps its width while it is open, and goes back with *Escape*, the left arrow or a click on the way back; *Escape* on the first level closes it. Which page is shown is the client's alone: the server never learns of it.

## The density of the application

The page *Appearance* of the account menu offers the two densities of the UI, *Normal* and
*Compact* (`<density-commands/>`, see [the two densities](doc:view-layer/theme-tokens#the-two-densities)
for what they change). The choice is stored in the user's personal configuration
(`UIThemeService.PERSONAL_DENSITY_KEY`) and applies at once, without a reload
(`tlTheme.density(…)`).

A user who has chosen no density sees the application's default: the property `default-density`
of the `UIThemeService` configuration, `normal` (the default) or `compact`. An application whose
users work all day with long tables and trees makes the compact density its default:

```xml
<config service-class="com.top_logic.layout.react.theme.UIThemeService">
	<instance default-density="compact"/>
</config>
```

- The default holds on every device, a phone included, and on the pages before the login (the
  login view). A user who wants the other density chooses it in the menu; the choice wins from then
  on, in both directions.
- The menu marks the density in effect, also when it is the default.
- Another value than `normal` or `compact` is a configuration error at the start of the
  application, naming the two allowed values.
- The server writes the density into the first HTML (`data-tl-density` on `<html>`), so the page is
  in its density from the first paint. A React view in a tab of the classic UI (`ReactViewComponent`
  of `tl-chat-classic`) is in the user's density as well.

## The About dialog

The last entry of the account menu, after a separator, is *About <application>*: a `<command-group>` at the end of `<command-sources>` whose command opens `about.view.xml`. The entry and the title of the dialog name the application by its title (`tl.title`, the name its windows carry): *About My App*. Version and licenses are no information to protect, so the entry is there for everybody: an anonymous session, which has no account menu but a Login button, finds it in the small menu `anonymous-menu` beside that button - an icon whose tooltip names it, with the same entry as its only one.

The dialog shows

- the title of the application and its version number (*My App 1.1*, *My App 1.1-SNAPSHOT* for a development build) - never the time of the build,
- the description, the manufacturer linked to its home page and the licenses linked to their texts (`ApplicationInfo`),
- under the heading *Licenses used*, a table of the libraries the application uses, with name (linked to the home page of the library, with group and artifact ID, version and description as tooltip), version, licenses and manufacturer, each linked as above - several licenses on one line, all of them in the tooltip of the cell. The table sorts by the texts it shows, and its filter bar finds a library by them (`LibraryTable`, the libraries of the version table of the administration without the application itself, which heads the dialog). Every link opens in a new window.

Everything comes from the version data the build writes into the application, `/license/version.json`, read once by `Version.getApplicationVersion()`. The build takes it from the project model (`pom.xml`) of the application and of each of its dependencies: `<name>` (the artifact ID where there is none; a library is shown by it, the application by its title), `<version>`, `<description>`, `<url>`, `<organization>` with its `<name>` and `<url>` (the reversed group ID where there is none), and `<licenses>` with the `<name>` and `<url>` of each license. An application that wants a meaningful dialog fills in these elements of its own `pom.xml`. An application built without version data shows its title with a message saying so, and lists no libraries.

`ApplicationInfo` and `LibraryTable` (package `com.top_logic.layout.view.version`) are elements of their own, written as `<child class="..."/>`, so that an application can show the same information on a page of its own.

## The application help: `help` and the help window

The app bar of the shell carries a help button (`<view-ref id="help" view="help-button.view.xml"/>`, icon `bi-question-circle`, also shown in the title bar of a dialog naming a help page) that opens the help of the application in a window of its own (`app-help.view.xml`): a tree of the start page, the chapters and the pages beside the selected page, a search narrowing the tree to the pages containing every word typed, and a Back command. It opens on the page the most deeply nested displayed view - or the topmost open dialog - names with its attribute `help`, else on the start page; pressed while the help window is open, it moves that window to the page of the current display, which the user leaves again with Back or the back button of the browser. Writing the pages, attaching them to views, which view decides, moving or removing the button and the translation of the help are described in [the application help](doc:view-layer/application-help).

How it is wired, for an application that offers the same for something else:

- The view **anchors** the name of the page at its control (`ReactControl.anchorValue(key, value)`, the key `ViewElement.HELP_KEY`). Any element may anchor a value under a key of its own this way.
- The window **looks up** the anchored value of its display: `SSEUpdateQueue.displayedValue(key)` walks the visible tree (`VisibleTree.lookup`) - the same walk that composes the URL of the window from its routing participants - and picks the most deeply nested value, the topmost dialog with a value first. A script asks the window it works for with `windowDisplayedValue("help")`.
- The button runs the action `<open-window>`, whose `<channel-values>` compute the page in the window the button is pressed in, and write it into the channel `doc` of the help window, see [the values of a window](doc:view-layer/channels):

```xml
<generic-command name="help" image="css:bi bi-question-circle">
	<label><en>Help</en><de>Hilfe</de></label>
	<open-window view="app-help.view.xml" singleton-key="app-help">
		<channel-values>
			<channel-value channel="doc" value="docsGet(windowDisplayedValue('help'), docsHelpRoot())"/>
		</channel-values>
	</open-window>
</generic-command>
```

## Login, anonymous sessions and the login view

Every visitor reaches the application under an anonymous session, so who is let in is a question the application answers rather than one the servlet refuses. An application that shows itself to visitors offers the login from its account area: `user-menu.view.xml` offers an anonymous session (`<case test="$currentUser.accountIsAnonymous()">` over the channel `currentUser`) a Login button that opens `login.view.xml` as a dialog, and the parts that are not for visitors are gated in place — `<access-control operation="Administration"/>` on a `<nav-item>`, `<authenticated-only/>` in a command's `<executability>`.

An application that has nothing to show a visitor names a login view in its `ViewConfig` instead: `<config config:interface="com.top_logic.layout.view.ViewConfig" login-view="login-page.view.xml">`. `ViewServlet` then renders that view for every request of a session that belongs to no account, whatever the URL names — a route, the default view, an entry point, or a view that is none of them — so the visitor sees the login and nothing else. `login-page.view.xml` is what the framework ships for this: the credentials form on a centered `<panel appearance="card" width="380px">` and nothing else, where `width` is the general option of `<panel>` for a panel that is not to take the width it is offered. An application with a login display of its own names that one. Both displays reference the same `login-form.view.xml` — the fields, the login action, the `<login-commands/>` a feature module contributes to and the `<login-methods/>` buttons of the configured SSO providers — so the dialog and the page offer the same login.

`<login-backdrop>` draws the halftone background in the brand color behind its content and shows above it the name of the application (`title`, by default the application title `tl.title`, `com.top_logic.layout.I18NConstants.APPLICATION_TITLE`), or a logo in its place (`logo`, `logo-dark`, `logo-alt`; a theme image such as `/images/logo.svg` or `theme:IMAGES_APP_LOGO`). The framework's `login-page.view.xml` and the demo login page of `com.top_logic.demo.react` use it. The content stands in the middle of the backdrop; several children belong into a `<stack>`. At the bottom stands "Powered by TopLogic", linked to the web site of TopLogic, and behind it the edition the license tool names (`LicenseTool.edition()`, e.g. "open-source"); a license tool that names none leaves only the link.

**The requested URL survives the login.** The login page is not the application the URL addresses, so it takes the URL up not at all: the route manager *holds* the requested route (`RouteManager.holdUrl`) instead of adopting it. Nothing is composed from the display and nothing is corrected, so the address bar keeps showing `/view/my-refunds` while the form is displayed. The login logs the user in within the window and reloads it (`LoginAction`), and the reload carries that same URL into the application: a URL that names a route always gets that page, and the personal start page (`StartPage`, written by the user menu's "Start on this page") applies only to a URL that names no route. The redirects that establish the session in the first place — the cookie check, the anonymous login — return to the page that was asked for as well (`ViewServlet.requestedPage`), and an SSO button hands its provider the held route as the return path, so an external login lands on the requested page too.

**A page for a visitor without an account.** An entry point marked `<entry-point view="unknown-account.view.xml" anonymous="true"/>` is the one exception to the login view: a URL naming it shows that view to an anonymous session, and because the page is the one the URL addresses, its route is adopted like any other (`ViewServlet.resolveView` decides view and login-view flag together). `tl-layout-view` ships `unknown-account.view.xml` for exactly this and points the `unknownAccountPage` of `ApplicationPages` at it: the external authentication servlet sends a visitor whose identity an SSO provider confirmed but for whom the application has no account there, with the authenticated name in the `login` query parameter, which the view's `<query-bindings>` put on a channel and its message names.

Leaving works the other way round: `<logout-command>` swaps the session back and sends the browser to the root of the view application (`ViewServlet.ROOT_PATH`), because the page the departing user was on is theirs and not the landing page of whoever sits down at the browser next. `com.top_logic.demo.react` configures a login view, `com.top_logic.demo` does not — its React view is browsed anonymously and logged into through the account area.

### The language of a session

A user whose account has a language sees the application in it. Every other session — the anonymous one above all — uses the language the browser asks for (`Accept-Language`), matched against the `supported-locales` of the application (`TLSessionContext.getLocale`).

The user changes the language in the account menu (`<language-commands/>`). It is stored on the account and applies to every window of the session the user works in: further browser tabs, the help window, each window opened with [`<open-window>`](doc:view-layer/commands#opening-a-window-of-a-view-open-window) (`ReactWindowRegistry.applyRegionalSettings`). A control resolves its labels when it is created, so each window builds its page anew:

- **The window shows the page its address names**, with what is stored for the user (column widths, sort order, folded groups). Bind what is to be found again - the selected object, the search - to the address, see [URL routing](doc:view-layer/navigation#url-routing-what-ends-up-in-the-address-bar). The title of the window follows as well. A panel [detached](doc:view-layer/layout) into a window of its own comes back to its place.
- **Unsaved changes are asked about.** In the window the language is chosen in, the question comes before anything changes. Another window with unsaved changes asks when it is to be built anew. Until the user has saved or discarded, it keeps its page and goes on in its former language, number and date formats included; after a *Cancel* it follows with the next reload.
- **A window showing a running job waits.** The page holds the progress and the message about the result, so a window in which a [job](doc:view-layer/commands#long-running-jobs-start-job-and-job-status) was started keeps its page and its language until the job has ended, its dialog is closed and its message is gone (a `<job-status>` with a close button counts as such a message); then it is built anew by itself. When the user reloads the page meanwhile, the running job stays; after the end of the job the reload shows the new language at once. If the language is chosen in the window of the job, a notice says that it follows after the job. A job that has not reported anything for ten minutes (`JobRunner.SILENCE_LIMIT`) no longer keeps the window. A window detached from a page keeps that page as well, since it is closed with it.
- **Other sessions keep their language**: another browser of the same user, and a window of the session in which somebody else is logged in.

**Country and time zone** follow the same way. The country of the account decides on the formats of numbers and dates, also for an account without an own language, which uses the one of the browser; the time zone decides on the points in time displayed. The *Account* tab of the settings dialog (`settings-tabs.view.xml`) and the account administration store them and then run the action [`<apply-regional-settings/>`](doc:view-layer/commands#applying-the-language-country-and-time-zone-of-the-user-apply-regional-settings), which builds the windows of the user anew whose settings have changed.

A link can name the language instead: the query parameter `lang` (`ContentHandlersRegistry.LANG_PARAMETER`), as in `/view/unknown-account.view.xml?lang=de`, takes the place of the language the browser asks for. Use it in a link sent to somebody without an account, so that the page speaks the language of the mail.

- **It applies to the session**: the browser tab the link is opened in switches to the language, also one that shows a page of the session already, and tabs opened later follow. A login keeps the session, so an account without a language continues in it; a logout starts a new session in the language of the browser.
- **An account's own language takes precedence**; the parameter changes nothing for such a user.
- **The value is a language tag** (`de`, `de-AT`), matched like the header of the browser: `de-AT` finds the supported locale `de`, but `de` does not find a supported `de_AT`. A value that matches no supported locale is ignored.
- **Every way to a page honors it**: the redirects that establish the session and the bootstrap page keep the parameter, and a servlet calling `ViewServlet.forwardToView` needs not pass it on, because the parameter is read from the URL the browser requested.

### Showing a view as the answer of another servlet

A servlet of the application that has to answer a request with a page — a permalink that leads to no object, an external link with an invalid token — shows a view of its own instead of redirecting the browser to one: `ViewServlet.forwardToView(request, response, viewFile, status, parameters)` forwards the request to the view application (`RequestDispatcher.forward` to `ViewServlet.ROOT_PATH`), which renders the view into this very response.

- **Only an anonymous entry point.** The view must be registered as `<entry-point view="…" anonymous="true"/>`; any other view, an entry point without the mark included, is refused with an `IllegalArgumentException`. The view is shown in the session of the request, whether it belongs to an account or not, and a visitor without a session is logged in anonymously first, as on every first visit — the anonymous session is the same as that of any other visitor, so every other URL shows the login view of an application that has one. The forwarded request needs neither the cookie check nor the bootstrap page that names the browser tab: the server assigns the window name itself.
- **The status of the response.** `status` is set with `HttpServletResponse.setStatus`, not with `sendError`, which would make the servlet container answer with its own error page instead of the view. So a page saying that an object does not exist is delivered with `404`, one about a malformed link with `400`.
- **The parameters are the query of the view.** `parameters` reach the view as if they were the query of its URL: its `<query-bindings>` write them into its channels (see [query parameters](doc:view-layer/navigation#url-routing-what-ends-up-in-the-address-bar)), so the view needs nothing to know that it was forwarded to.
- **The address bar keeps the servlet's URL.** The page leaves the address bar and the history of the browser unchanged (the body attribute `data-fixed-url`, `ViewServlet.FIXED_URL_ATTR`): navigating inside it writes no URL and no history entry, and a reload asks the servlet again, which decides anew. A link from such a page into the application leads to `/view/`, where the browser tab gets a window of its own.

```java
public class MyLinkServlet extends HttpServlet {

	/** Parameter of the link and of the error view: the identifier the link names. */
	public static final String ID_PARAM = "id";

	/** The page explaining that the link leads nowhere, an anonymous entry point. */
	public static final String ERROR_VIEW = "my-error.view.xml";

	@Override
	protected void doGet(HttpServletRequest request, HttpServletResponse response)
			throws ServletException, IOException {
		String id = request.getParameter(ID_PARAM);
		if (!exists(id)) {
			ViewServlet.forwardToView(request, response, ERROR_VIEW, HttpServletResponse.SC_NOT_FOUND,
				Map.of(ID_PARAM, id == null ? "" : id));
			return;
		}
		response.sendRedirect(request.getContextPath() + ViewServlet.ROOT_PATH + "my-route/" + id);
	}
}
```

```xml
<config config:interface="com.top_logic.layout.view.ViewConfig">
	<entry-points>
		<entry-point
			anonymous="true"
			view="my-error.view.xml"
		/>
	</entry-points>
</config>
```

`my-error.view.xml` declares `<query-bindings><bind channel="id" query-param="id"/></query-bindings>` and shows a message composed from the channel. The demo `com.top_logic.demo.react` has a working example: `/servlet/ticket-link?nr=<number>` (`TicketLinkServlet`), the permalink of a ticket by its number that the ticket view of the demo shows to copy, redirects to the page of an existing ticket and answers any other link with `ticket-link-error.view.xml`, with `400` for a link without a number and `404` for a number no ticket carries.

## Transitions: the state marks an application animates

Three displays change what they show rather than only how it looks: a wizard moves to another step, a dialog opens and closes, a tile stack pushes and pops a frame. Each change is marked in the DOM with `data-tl-state` words, and which animation runs — or whether one runs at all — is the application stylesheet's decision. The states are the API. Each display animates by default on the motion tokens: the design system package slides the wizard step and the tile frame (`tl-slide-*`, `--tl-duration-slow`, offset `--tl-space-md`), and fades the dialog (`--tl-duration-base`). A theme changes or switches off the movement through the tokens (a zero duration ends the change at once); an application overrides it with rules on the same marks, and `animation: none` drops it.

| Display | While it arrives | While it leaves | Direction on the root |
| --- | --- | --- | --- |
| `<wizard>` | `.tl-wizard__step[data-tl-state~="entering"]` | `.tl-wizard__step[data-tl-state~="exiting"]` | `.tl-wizard[data-tl-state~="backward"]` |
| dialog | `.tl-dialog[data-tl-state~="entering"]` | `.tl-dialog[data-tl-state~="exiting"]` | — |
| `<tile-stack>` | `.tl-tile-stack__frame[data-tl-state~="entering"]` | `.tl-tile-stack__frame[data-tl-state~="exiting"]` | `.tl-tile-stack[data-tl-state~="backward"]` |

The wizard takes its direction from the server (state key `direction`); the tile stack derives it from the position it displays, deeper into the stack being forward.

**What leaves is a copy.** The control of a step left behind, of a dialog closed or of a frame popped is disposed on the server the moment the display moves, so there is nothing left to render — what can still be animated out is a picture of it. The element marked `exiting` is therefore an inert `cloneNode` copy of what left: `aria-hidden`, `inert`, without the ids of what it copied (so that nothing addresses it) and without pointer input. There is one copy per key at a time, and a copy is dropped when its `animationend` or `transitionend` arrives or when the same key is displayed again. Where the stylesheet animates nothing, mark and copy go at once, before the browser paints; an animation that never reports its end is cut off after one second. The enter mark stays while the element arrives even if the element's own renderer rewrites the attribute carrying it. Besides the default animations, the design system package ships the structural rules that make a copy a picture: absolutely positioned over the stack for a tile frame, `pointer-events: none` for the dialog scrim (`tl-dialog`, in the package), whose copy covers the page and therefore has to let both the page and a dialog still open below it through.

**Reduced motion is decided before the stylesheet.** Where `(prefers-reduced-motion: reduce)` matches, no state is set and no copy is made at all, so the change is instantaneous whatever an application animates. Neither the design system package nor an application's stylesheet needs a `prefers-reduced-motion` block for these marks.

**One hook does this for all three.** `useKeyedTransition` (`com.top_logic.layout.react/react-src/bridge/transition.ts`, exported from `tl-react-bridge`) takes the keys of what is displayed now, a way to resolve the element of a key, the container the copies are shown in, and how to mark: the words `entering` and `exiting` in `data-tl-state`; it notices which keys appeared and which disappeared, marks the DOM before the browser paints, and takes the marks away again. It writes the marks (the words `entering`/`exiting` in `data-tl-state`) onto the DOM rather than handing them back for rendering, so the element marked may be rendered anywhere below the component that notices the change — a dialog's scrim belongs to the dialog, while its opening and closing is the dialog manager's news. A display that newly wants a transition uses this hook rather than a mechanism of its own.

**Restyling a change.** An application redefines the rules of the marks in its own stylesheet: for the tile frame `.tl-tile-stack__frame[data-tl-state~="entering"]` and `~="exiting"` (with `.tl-tile-stack[data-tl-state~="backward"]` for the other direction), for the dialog `.tl-dialog[data-tl-state~="entering"]` and `~="exiting"`.
