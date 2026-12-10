---
description: Read before giving agents a real web browser - the module tl-ai-browser with the tools web-browser.* (browserNavigate, browserSnapshot, browserClick, browserType, browserBack, browserScreenshot, browserSaveCookies, browserUseCookies), the skill tl-web-browser, BrowserToolsService and the labels of its form in the service editor (domain lists and their precedence, checking loaded content, timeouts and the settle after a load, session pool, headless, sandbox modes, bot detection), the Chromium that Playwright provisions, and the encrypted cookie pools of CookiePools (tl.ai.cookiepool:CookiePool).
order: 67
---

# The browser tools

`webFetch` and `webSearch` of `tl-ai-core` read the web without running a page's JavaScript. The optional module `tl-ai-browser` gives agents a real Chromium in addition: it reads pages that are rendered in the browser, and it clicks, types, logs in and walks multi-step flows. It is a module of its own because the browser comes with Playwright, whose driver bundle is a large part of an application's size; an application without the module has no browser and no Playwright on its class path.

## Adding it to an application

The application depends on the module:

```xml
<dependency>
	<groupId>com.top-logic</groupId>
	<artifactId>tl-ai-browser</artifactId>
</dependency>
```

That is all the configuration it needs. The module's `tl-ai-browser.conf.config.xml` adds, to the services `tl-ai-core` configures:

| What | Where |
|---|---|
| the service `BrowserToolsService` (the sessions) and the `EncryptionService` of the platform (encrypts the saved logins) | `ModuleSystem` |
| the tool factory `web-browser` with the tools `browserNavigate`, `browserSnapshot`, `browserClick`, `browserType`, `browserBack`, `browserScreenshot`, `browserSaveCookies`, `browserUseCookies` | `ToolRegistryService` |
| the skill `tl-web-browser`, which carries the browser tools and `view-document.viewDocument`, and gives it to the shipped chat agent `TL_SingleAgent` beside `tl-web-access` | `AgentService` |
| the model `tl.ai.cookiepool` and its table `CookiePool` | `ModelService`, `ApplicationTypes` |
| the migration module `tl-ai-browser` (`WEB-INF/kbase/migration/tl-ai-browser/`) | `MigrationService` |

An application's own agent gets the browser with `<skill name="tl-web-browser"/>` in its `<skills>`, the same way it names `tl-web-access` for `webFetch` and `webSearch`.

## The browser

Playwright provisions the Chromium it needs on first use, into its own browser cache (`~/.cache/ms-playwright` on Linux). It must be the **full** Chromium build, not the stripped `chrome-headless-shell`, because the guard against WebRTC traffic past the filtering proxy depends on it; `playwright install chromium` supplies both. A host that may not download at run time provides the cache in advance.

`BrowserToolsService` holds the settings; the comment above its configuration in `tl-ai-browser.conf.config.xml` describes each of them. The service editor displays the service as *Browser tools service*. Its form has two groups, *Allowed websites* and *Stored sign-ins*, and the closed group *Advanced* with everything else:

| Label in the form | Setting | Default | What it decides |
|---|---|---|---|
| *Allowed domains*, *Forbidden domains*, *Allow all websites* | `allowed-domains`, `blocked-domains`, `allow-any-domains` | empty, empty, `false` | which domains the browser may reach in this installation. A fresh installation browses **nothing** until an administrator names the domains. |
| *Agents may store sign-ins* | `cookie-pools-enabled` | `true` | whether `browserSaveCookies` and `browserUseCookies` work at all, see [cookie pools](#cookie-pools) |
| *Browsers at the same time*, *Close an unused browser after (seconds)*, *Wait for a free browser (seconds)* | `max-concurrent-sessions`, `session-idle-timeout-seconds`, `acquire-timeout-seconds` | `4`, `300`, `10` | how many browsers run at once, when an idle one is closed, and how long a tool call waits for a free one |
| *Wait for a page (seconds)*, *Wait for an action on a page (seconds)*, *Wait until a page is calm (milliseconds)* | `navigation-timeout-seconds`, `action-timeout-seconds`, `navigation-settle-millis` | `30`, `8`, `1500` | how long a page load, an action on an element and the settle after a load may take, see [waiting for a page](#waiting-for-a-page) |
| *Maximum page size (bytes)*, *Text per answer (characters)* | `max-page-bytes`, `max-page-chars` | `5000000`, `50000` | how much of the HTML of a page is converted to text, and how much text one tool answer carries |
| *Start browsers without a window* | `headless` | `true` | `false` opens a visible window on the application host, for local development. Without a local display the service then refuses to start. |
| *Isolate the browsers from the server* | `browser-sandbox` | `AUTO` | whether Chromium runs in its own OS-level sandbox, see [the sandbox](#the-sandbox) |
| *Bypass the bot protection of websites* | `evade-bot-detection` | `false` | whether the browser disguises its automation fingerprint, see [bot detection](#bot-detection) |
| *Also check loaded content* | `apply-allowlist-to-all-requests` | `false` | whether the allowed domains govern every connection of the browser, see [the domain lists](#the-domain-lists) |

The service clamps a value outside its range instead of refusing it: at least 1 browser, at least 5 seconds for an unused browser, at least 1 second for the three waits in seconds, at least 1024 bytes and 256 characters. The log line `Browser tool started: ...` at service start states the effective limits.

A browser belongs to a conversation: all runs of one chat share one browser with its history and cookies, and two conversations never see each other's cookies, pages or results. A live browser is its own Chromium process with its Playwright driver (roughly 200-400 MB), so `max-concurrent-sessions` is a memory bound. A request beyond it reclaims the idle browser that was used least recently, or fails after `acquire-timeout-seconds` with a "browser busy" answer the agent can retry.

### The domain lists

A host matches an entry of `allowed-domains` or `blocked-domains` if it equals the entry or is a sub-domain of it; the comparison ignores case and a trailing dot. For every navigation the order is fixed:

1. An address inside the own network is refused (`UrlSafety`), whatever is configured.
2. A host on `blocked-domains` is refused, in every mode, and for every connection of the browser: also for an image or a script a page loads.
3. Otherwise the host must be on `allowed-domains`, unless `allow-any-domains` is set. An empty list without `allow-any-domains` refuses every navigation. `allow-any-domains` relaxes only this step.

`allowed-domains` is a control of the address of the page: a page on an allowed domain may load fonts, scripts and images from any host that steps 1 and 2 do not refuse, as an ordinary browser does. `apply-allowlist-to-all-requests` (*Also check loaded content*) is for a locked-down installation: the filtering proxy then refuses every connection to a host that is not on `allowed-domains`. That also stops an allowed page from sending data to a third party, but a page whose assets live on other domains renders without them. It has no effect with `allow-any-domains`.

The domain lists of the installation compose with the per-role browsing policy of `WebToolsService` (its section *Allowed websites*) and with the check of internal addresses: the browser reaches a host only if all three permit it, and every connection of a browser session goes through a filtering proxy that applies them. See [browsing governance](doc:ai/security/browsing-governance).

### The sandbox

The sandbox of Chromium is the boundary between a renderer that runs the JavaScript of a foreign page and the host of the application: without it, an exploit of the renderer is code with the privileges of the application. It is not a performance setting.

| `browser-sandbox` | Label | Effect |
|---|---|---|
| `AUTO` (default) | *Automatic* | The sandbox is used, except inside a container. The service recognises a container by the marker files and the cgroup layout a container runtime leaves. The default seccomp profile of Docker and Podman denies the `clone` / `unshare` calls the sandbox needs, so a sandboxed launch fails there. |
| `ENABLED` | *Always* | The sandbox is used also inside a container. This is right for an image whose runtime profile permits those calls; without such a profile the browser does not start. |
| `DISABLED` | *Never* | No sandbox anywhere. Use it only for a short diagnosis. |

The log line at service start says whether Chromium runs with or without its sandbox.

### Bot detection

Without `evade-bot-detection` the browser is an out-of-the-box headless Chromium, and a site with a bot wall often answers it with an access-denied or challenge page. With the setting, each session looks like an ordinary desktop Chrome: the launch switch `--disable-blink-features=AutomationControlled`, a desktop Chrome user agent with a matching `Accept-Language`, and an init script that masks the usual automation signs (`navigator.webdriver`, empty `navigator.plugins`, `navigator.languages`, missing `window.chrome`).

The setting circumvents the protection of a site against automated access and can violate the terms of use of that site. Switch it on only for sites the operator owns or may automate. It changes nothing about the domain lists and the check of internal addresses.

### Waiting for a page

Three settings bound three different waits:

- `navigation-timeout-seconds` bounds a page load (`browserNavigate`, `browserBack`, a `browserClick` that navigated): reaching `domcontentloaded` and then the `load` event.
- `action-timeout-seconds` bounds acting on one element (`browserClick`, `browserType`, reading the accessibility snapshot). It is short on purpose: if the page has re-rendered the element away, more waiting does not help, and the tool answers with the instruction to take a new snapshot. It is never longer than the page-load timeout.
- `navigation-settle-millis` bounds the settle after a load, before the page is captured. It caps each of three waits separately: the commit of a navigation that a script of the page started after a click, the network falling quiet, and the DOM falling quiet (no mutation for about 500 ms and no running finite CSS animation). The settle lets a late cookie banner or lazy widget be part of the snapshot. A page that polls or streams never falls quiet, which is why this cap is small and not the page-load timeout. `0` captures the page as soon as it has loaded. `browserSnapshot` and `browserType` do not settle; a click that did not navigate waits only for the DOM.

## Cookie pools

`browserSaveCookies(pool)` stores the browser's login state under a name, `browserUseCookies(pool)` starts a later session from it. A pool is a `tl.ai.cookiepool:CookiePool`, private to the account that saved it unless it was saved as shared. With `cookie-pools-enabled="false"` (*Agents may store sign-ins* switched off) both tools refuse with a message, and no login state is stored or used; ordinary browsing is not affected. The state is encrypted at rest through the platform `EncryptionService`; without an installed encryption key, saving is refused rather than stored in plain text. The table `CookiePool` is unversioned: a pool has no history, and the regular cleanup of unversioned types removes the rows of a former state, so no outdated login state stays in the database.

Reading the stored state through `viewDocument` follows the read policy of `tl-ai-browser.binarySecurity.config.xml`: the owner and administrators, see [administration](doc:ai/security/administration). Selecting a shared pool to drive a browser with is not reading it, and is open to every account.

The module stores data in the table `CookiePool` of the model module `tl.ai.cookiepool`. To remove the module from an application with an existing database, see [removing a module with persistent types](doc:persistency/migrations#removing-a-module-with-persistent-types).

## Tests

The tests of the module that start a real Chromium are gated by `-Dtl.ai.browser.e2e=true`, see [testing](doc:ai/testing#opt-in-gates).
