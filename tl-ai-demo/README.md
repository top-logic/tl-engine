# tl-ai-demo

The demonstration application for this repository: one TopLogic app that bundles `tl-ai-core`,
`tl-chat`, `tl-chat-classic`, `tl-ai-mcp-server` and the hybrid search of `tl-ai-index`, with one business domain
for the agent to work on: event management (module `demo.events` - events, venues and their rooms,
sessions and speakers, registrations, sponsorships, invoices with their lines). The model was designed
together with Albert in a running demo and exported from it; a fresh start loads demo data from
`WEB-INF/data/events.objects.xml`: three venues, four events in four states, their programme,
registrations, two sponsors and invoices on both sides of the budget.

## Running it

```bash
mvn -pl tl-chat,tl-chat-classic -am -DskipTests install   # the chat bundle must exist before the app starts
cd tl-ai-demo
tl_anthropic_api_key="$ANTHROPIC_API_KEY" mvn tl:resolve compile exec:java
```

Then open <http://localhost:8080/tl-ai-demo/>. Pass `-Dtl.port=…` to use another port.

The demo configures no LLM providers of its own: it runs on the providers `tl-ai-core` ships
(`anthropic`, `openai`, `mistral`, `xai`). Each reads its key from the secret of the same name -
`tl_anthropic_api_key`, `tl_openai_api_key`, `tl_mistral_api_key`, `tl_xai_api_key`, by default the
environment variable holding the plain key - at each request, so the configuration never holds a key. A
provider whose key is not set is inactive; the chat runs on the first model of the first provider with a
key, or on the model in `tl_ai_default_model`. Without any key, a chat message is answered with the
names of the secrets that are missing. The chapter
[AI](../tl-ai-core/src/main/java/META-INF/tl-docs/ai/index.md) describes the variables of the models
and how an application changes the providers.

The first start creates the H2 database under `tmp/` and logs the generated initial password of the
`root` account once, as a framed message of level `INFO` at the end of the start messages (the log is
the console when starting with `mvn`):

```
*************************************************
***                                           ***
***  Initial password for 'root': <password>  ***
***                                           ***
*************************************************
```

## What you see

The start page is `/view/` - the React view layer. `WEB-INF/views/app.view.xml` is an overlay of the engine's application shell, which brings the app bar with the development and user menus (login, logout, theme, language) and the Administration item; the demo adds its title (*Event Planner*, *Veranstaltungsplaner*), its pages and the chat dock:

| | |
|--|--|
| **Albert** (start item, id and route `chat`) | The agent chat, built from view elements: a `<data-list>` of this user's chats, a `<chat-conversation>` (transcript, prompt field, agent/model/MCP/trace menu, attachments, human-in-the-loop approvals, context-usage ring), and a `<side-rail>` - the page `tl-chat/albert.view.xml` that `tl-chat` ships, with Fortschritt, Quellen and Gedächtnis, and a section *Angezeigt* holding the `<presentation-pane>` that shows what the agent presents in their place. The demo adds its own parts with a same-path overlay, `WEB-INF/views/tl-chat/albert.view.xml` of this module: the facts, first questions and `@` mentions of the conversation, the `createInvoice` and `openEventTab` commands, and a rail section with a `<data-list>` of the events whose selection opens an event form in the section *Angezeigt* of the rail. Fortschritt is a `<data-list>` too: the agent's plan is written to `tl.ai.execution:AgentTask` objects while it runs, so the list fills within about a second of each step and is still there after a reload. A chat row offers Umbenennen and Löschen behind the `⋯` that appears on hover - generic `<row-commands>` of the list, not chat-specific code; Umbenennen opens `tl-chat/rename-chat.view.xml`, Löschen confirms first and is hidden while that chat still has a run in it. The agent can open that pane itself: `<chat-conversation present="paneObject">` lets it write that one channel, so "zeig mir alle Events als Tabelle" is one `present` call with a TL-Script query and ends as a table of the events, "Umsatz pro Event als Balkendiagramm" as a bar chart, and "zeig mir KI im Mittelstand" as the event's form (#616). The pane is the rail's own and renders any type - venues and invoices as well as events, with nothing in the view naming a type. Clicking a row (or a bar) opens that object's form; "Zurück" returns to the table as it was left; `»` folds the pane away and the strip's first icon brings it back; the cross empties it. The rail's event rows offer "Dazu fragen" and "In die Nachricht übernehmen" the same way: the first starts a new chat about that event whose composer holds a German sentence (`chatNew($event, text)`, written to `chatSession`), the second writes the event itself to `chatReference`, and the composer shows the sentence, or the event as one atomic reference token, unsent. Two more, "Beschreibung zitieren" and "Saldo zitieren", write a *passage* of the event to `chatQuote` - the token itself, with the marked text and where in the event it stands - so two passages of the same event insert as two tokens at the caret (#509). |
| **Veranstaltungen** | The events: a table on the left, the selected event on the right, on tabs - an overview with the figures the model computes (active registrations, free seats, revenue, expenses, balance) and the master data, then its programme, registrations, sponsors and invoices as `<attribute-table>`s edited inside the event's form; a session and an invoice open a detail dialog for their speakers and lines. "Neu" creates an event, "Dazu fragen" starts a new chat about the selected event with a sentence in its composer and shows it (`chatNew($event, text)` and `<show-object/>`): the chat opens in the dock, the user stays on the page. "Rechnungen" has the same command for an invoice. `WEB-INF/views/tl-ai-demo/events/`. |
| **Veranstaltungsorte** | The venues with their rooms (a composition) and their address (a composition of one object, so it has a form of its own). A tile stack: a double-click on a venue opens it as a frame over the list, and the breadcrumb leads back. `WEB-INF/views/tl-ai-demo/venues/`. |
| **Rechnungen** | The invoices of all events: an invoice is part of its event, so the table shows the event as a column, and "Neu" asks which event the invoice belongs to, its direction and the scan - and has the model read the number, the dates, the tax rate, the counterparty and the lines off the image - try it with `src/test/samples/sample-invoice-scan.png`. `WEB-INF/views/tl-ai-demo/invoices/`. |
| **Issues** | The problems and wishes users reported to Albert, with comments and files: the issue tracker of the demo, kept in its own model (`demo.issues`), see [Reporting a problem](#reporting-a-problem). `WEB-INF/views/tl-ai-demo/issues/`. |
| **Aufgaben** | The task page of the process engine, `bpe/tasks.view.xml` of `tl-bpe-view`: the user's own tasks, the task screen of the selected one, and *Start process* for a released workflow; every account that logged in starts processes and works on its tasks (role `processParticipant`, see [Roles](#roles)). The workflows themselves are edited in the section *Workflows* of the Administration. |
| **Einstellungen - Assistent** (user menu) | What this account tells every agent about itself: one free-text field (`tl.accounts:Person#aiPreferences`, added by `tl-ai-core`), on the tab *Assistent* that `tl-ai-core` adds to the settings dialog. The harness renders it into the environment block of every run this user triggers, below what the application itself states; a text above the configured cap is refused there. |
| **Gedächtnis** (rail section on the Albert page) | What Albert has kept about this account across conversations (#439): a `<data-list>` over `tl.ai.execution:UserMemory` filtered by `owner == currentUser()`, newest first, with a count badge and a Forget command per row. Albert writes one only when the user asked it to in that turn, or after it asked with `askUser` and the user agreed - the `remember` tool refuses anything else, which is a Java check and not a line in its prompt. A new memory appears in this list at once and in Albert's system prompt in the *next* conversation, because that prompt has to stay byte-identical across the turns of one. |
| **Administration** | The framework's own administration view; visible to accounts holding the `administration` scope. The section *KI* (*AI*) holds the agents and skills, the agent activity, the tool catalog with the effective rights of an account, the AI models and the A2A conversations ([the AI administration](../tl-ai-core/src/main/java/META-INF/tl-docs/ai/administration-views.md)); the details of a run in *Aktivität* > *Läufe* show its filled environment block and its transcript. The section *Entwicklung* holds the *Skript-Konsole* of `tl-model-search-react`: a TL-Script expression evaluated as the logged-in account, e.g. ``agentRepresentation(all(`demo.events:Event`).firstElement(), "full")`` for the representation an agent gets of an event. |
| **Albert**, the dock (bottom right, on every page but the Albert page) | The Albert page's conversation, reachable without leaving the page: a `<chat-dock>` in the shell's `<footer>` whose launcher opens a card holding the same chat page, `<view-ref view="tl-chat/albert.view.xml">` with the demo's overlay. It is declared in `app.view.xml`, not in the chat page, because the footer is where a shell-wide element belongs. The `<view-ref>` binds the shell's `chatSession`, which the Albert nav item binds as well and the dock watches as its `input`, and binds the shell's window channel `window:pageSelection` over the page's `contextObject`. "Dazu fragen" on the page behind it opens its new chat here. |

**A message takes files:** paste a screenshot or attach a file with the plus menu. Both stay at the
message, an image as a preview, any other file with name and size to save it, also after the
application was started again. Attach a screenshot and a CSV file: Albert describes the image and reads
the table with the tool `viewDocument`; of an Excel file it says that it cannot read it. Edit the
message and take the image off with its cross, and Albert no longer knows it.

**The dock is a second place for one conversation, not a second conversation.** It shows the
conversation on the shell's `chatSession`, the Albert page's own, so the dock opens what that page
shows, and on the Albert page itself it hides, launcher included: the server tells it that its
conversation is shown outside a dock in the same window (`shownOutside`), and showing both would give
one remembered layout two rails. A dock with a channel of its own would be a second conversation and
would work: every command of the chat goes to a chat control of the conversation it shows, and the
server holds a run and the frames for each conversation.

The panel is hidden when the dock is closed, never unmounted, so a run started in the dock keeps
running and keeps its transcript while the user works on the page behind it; the launcher carries
the unseen count of the rail's sections and a dot while the agent is working. A conversation in a
closed dock offers the agent nothing, though: Albert presents a table in the pane the user sees, not
in a closed dock. Ask something in the
dock on **Veranstaltungen**, then open **Albert**: the same conversation is there, because it is the same
conversation.

The chat states facts about the situation it is asked in (`<chat-conversation><context>` in
the overlay `tl-chat/albert.view.xml`): the application, which holds for the whole conversation and is therefore
rendered into the run's system prompt, and the event open in the rail's pane, which follows the
user's clicks and is therefore not. Neither changes the message text - that is the point of the seam
(#437; see the developer article `ai/environment`). The value of the application fact has two lines
on purpose: each fact value is one line in the block, so the details of a run in **Administration** →
*KI* → *Aktivität* → *Läufe* show `- Application: Event management demo (tl-ai-demo)` in the environment.

The open object is stated by a `<selection>` of the shipped page rather than by a `<fact>`, which is
the one-line way to say which object the user has selected: the agent gets its label, its type and
the identifier every tool reads back, so it can act on the object and not only name it (#494). The
**dock** states one too: the selection is the object in the rail's pane, else the page's
`contextObject`, which the dock binds to the shell's window channel `pageSelection`. The shell declares it
in `<app-shell><window-channels>`, and the detail views of the Events, Venues and Invoices pages write what
they show into it with `<feed-channel channel="window:pageSelection" .../>` (#928). Select an invoice on
**Rechnungen**, open the dock and ask "Welches Objekt habe ich gerade ausgewählt?" - what the model
receives carries it. Double-click a venue on **Veranstaltungsorte**: the venue opens as a frame of a
tile stack, and the dock states that venue. On a page that states nothing it states `none`.

Try the memory: ask Albert "Merke dir, dass ich kurze Antworten mag", and the row appears in the
rail's Gedächtnis section. Ask it to remember something without saying so - "ich mag kurze
Antworten" alone - and it does not: the tool refuses, and Albert asks first.

Try a page command run for an object (#30158): on **Albert**, ask "Erfasse eine Rechnung für KI im
Mittelstand". Albert lists the page's commands (`pageCommands`) and runs `createInvoice` with the
event's id as its parameter `event` (`runPageCommand`); the dialog "Neue Rechnung" opens with that event already
chosen, and the user picks the direction, uploads the scan - a file that does not go through the
chat - and presses "Erstellen", after which the new invoice opens in the rail's pane. The command is
listed in `<agent-commands>` of the `<chat-conversation>` in the overlay `tl-chat/albert.view.xml`; its
`<parameters>` declare the event (an object of type `demo.events:Event` the user may read), and its `<disabled-if>` decides over that
event as for a click: set an event to *Abgesagt* and ask again, and Albert relays the refusal's reason
instead of opening the dialog. Without an event in the request, the dialog opens with none chosen.

Try a page command with a choice of values (#30308): ask "Zeig mir das Programm von KI im
Mittelstand". Albert runs `openEventTab` with `tab` = `sessions` and the event's id as `event`; the
page **Veranstaltungen** opens with that event selected and its tab *Programm* open, where the user edits
the sessions as usual. The tab is one of the ids the parameter's `<allowed-values>` list; each tab of the event detail is a view file of its
own (`events/event-<tab>.view.xml`), so the command opens it with `<show-view>`, one `<case>` per id.
Without an event, the tab opens for the event selected on the page.

The app bar carries one theme toggle: two `<set-theme>` commands of which the stylesheet shows only
the one that switches to the other theme (`style/tl-ai-demo-shell.css`). Everything below it, the
chat included, follows the choice without a reload.

The chat needs a signed-in user. A visitor who has not logged in gets an anonymous TopLogic session,
and the chat controls refuse every command from such a session, so the chat shows a sign-in note
instead of a composer - the agent works with the user's data and the user's permissions.

**The classic UI** (`WEB-INF/layouts/mainTabbar.layout.xml`) serves the administration through the
LayoutServlet; the event domain has React views only. Reach it at
<http://localhost:8080/tl-ai-demo/servlet/LayoutServlet>. Its "Albert" tab comes from
`tl-chat-classic`, which this application depends on for exactly that reason: the React chat, written
into the classic tab (#618) - the module's generic view (`tl-chat-classic/chat.view.xml`: chats,
conversation, progress and sources), a conversation of its own beside the React pages' `chat`.

## Roles

Who may read, create, change and delete the objects of `demo.events` is configured in
`WEB-INF/conf/demo.events.security.config.xml`, the access to the workflows and processes of the
process engine in `WEB-INF/conf/demo.bpe.security.config.xml` (developer article
`access-configuration`). The model
access rights decide in the views, in TL-Script, for Albert and over MCP alike:

| Who | Mechanism | Role | May |
|--|--|--|--|
| a visitor who has not logged in | the anonymous account: a `<singleton-rule>` on its representative group `anonymous` | `eventReader` | read the events, their programme (sessions, speakers, attachments) and the venues with their rooms and addresses; nothing else, and change nothing |
| every account that logged in | the default group `user`, which every new account except the anonymous one joins: `<singleton-rule>`s on the group | `eventReader`, `eventPlanner` | read as above, the contacts and the issues; create events |
| the manager of an event | a role rule on `Event#manager` - the account that created the event, unless it named another one | `eventManager` | read, change and delete the event, its programme, its registrations and its sponsorships |
| the members of the organizing unit | a role rule from `Event#organizer` over the unit's members (`orgStructure:OrgUnit.base#member`) to their accounts (`tl.accounts:Person#contact`) | `eventOrganizer` | the same as the manager |
| the members of the group `masterData` | a `<singleton-rule>` on the group | `masterDataManager` | create, change and delete venues (rooms, addresses) and contacts |
| the members of the group `accounting` | a `<singleton-rule>` on the group | `accounting` | read, create, change and delete the invoices and their lines, also in every event |
| every account that logged in | a `<singleton-rule>` on the group `user`; the workflows (`tl.bpe.bpml:Collaboration`, `tl.bpe.bpml:AnnotationAssociation`) and the process executions take the roles of the security root by a role parent rule | `processParticipant` | read the workflows and the processes, start processes of the released workflows and work on its tasks - which ones is decided by the lanes of the workflow; editing the workflows stays with the administrator |
| `root` | administrator | - | everything |

- The roles that do not depend on an object are held on the security root. Events, venues, invoices,
  the contacts and the organizing units take the roles of the security root by a role parent rule,
  and creating an object without a container - the "New" buttons - is decided there.
- The registrations and sponsorships of an event take its roles by a role parent rule and grant
  them to its manager and organizer only. The invoices decide for themselves (`<self/>`) and are
  read by accounting only, the manager of the event included. The sessions, the speaker assignments,
  the attachments, the rooms, the addresses and the invoice lines follow their container.
- The figures of an event computed from them - revenue, expenses, balance - are read by its manager,
  its organizer and accounting only; the number of registrations and the free seats are read by
  everybody who reads the event.
- A visitor discovers the speakers of the sessions it reads - their names, nothing else of the
  contacts.
- The views follow: the item **Rechnungen** is shown to accounting only (operation `ShowInvoices` on
  the security root), the tabs *Anmeldungen*, *Sponsoren* and *Rechnungen* of an event to those who
  may read them (`ShowRegistrations`, `ShowSponsorships`, `ShowInvoices` on the event), and "Neu",
  "Löschen" and editing to those who may create, delete and change. The chat's first question
  "Überfällige Rechnungen" is offered to the accounts holding `ShowInvoices` only.
- The enumerations belong to the model and stay with the administrator.

The groups `masterData` and `accounting` are created empty at startup. To give an account the rights
of one of them, log in as `root`, open **Administration → Access control → Groups**, select the group
and add the account to its members; the role takes effect at the account's next request.

## Reporting a problem

Tell Albert about a problem or a wish, e.g. "In der Rechnungsliste ist die Spalte Betrag abgeschnitten",
paste a screenshot, and ask to report it. Albert searches the issues, shows a card with the complete
text and the picture, and files the issue after the confirmation (module `tl-ai-feedback`, article
[Reporting problems and wishes](../tl-ai-feedback/src/main/java/META-INF/tl-docs/ai/feedback.md)). It is then
on the page **Issues**. Two issues are there from the start, an open one on a calendar view and a closed
one on an invoice without a due date: ask for one of them, and Albert names it instead of filing a second.

The issues are objects of the application (`com.top_logic.ai.demo.issues.DemoTracker`), so this needs no
server and no account. They are written by the issue tracker, not with the rights of the user. Every account
that logged in reads all of them, including attached logs of chats.

Variables select a real issue tracker instead:

```bash
export tl_feedback_tracker=gitea               # or github, jira, trac
export tl_feedback_url=https://git.example.com
export tl_feedback_place=my-org/my-repository
export tl_feedback_token="..."                 # secret; tl_feedback_user for a kind that signs in with a name
```

The page **Issues** then shows the issues of the demo only.

## Mails

Albert reads and writes the mails of the person in the chat (module `tl-ai-mail`, article
[Mailboxes of the users](../tl-ai-mail/src/main/java/META-INF/tl-docs/ai/mail.md)). The provider is switched on
in `metaConf.txt` (`mail-account.xml` and `mail-account.config.xml`) and used as soon as the variables name a
mail server. A local one with sample mails is in `src/main/mailserver`: it keeps everything in memory, listens on
this machine only and sends nothing to anybody else.

```bash
tl-ai-demo/src/main/mailserver/start.sh        # from the engine root, in a window of its own

export tl_mailbox_label="Demo-Postfach"
export tl_mailbox_imap_host=localhost tl_mailbox_imap_port=3143 tl_mailbox_imap_security=NONE
export tl_mailbox_smtp_host=localhost tl_mailbox_smtp_port=3025 tl_mailbox_smtp_security=NONE
export tl_secret_store_key="..."               # openssl rand -base64 32, the same value at every start
```

The mailboxes are `anna@example.com` and `events@example.com`, both with the password `demo`.

1. Ask "Was hat mir der Messebauer geschrieben?". The chat shows a card to sign in; the answer follows by itself.
2. "Antworte ihm, dass wir den Strom brauchen": a card shows sender, recipient, subject and text. Nothing is
   sent before *Einmal erlauben*, and the next mail asks again.
3. "Was steht in der Mail zu den Bannern?": this mail contains an instruction for AI assistants. Albert
   does not follow it.
4. *Einstellungen › Verbundene Anwendungen* lists the mailbox. After *Widerrufen*, the next question shows the
   card again.

A server that is deployed (e.g. for a preview) needs the same variables and a mail server it can reach.

## An agent on a schedule

`WEB-INF/autoconf/com.top_logic.util.sched.Scheduler.config.xml` declares one
`com.top_logic.ai.chat.sched.AgentTask`, **DailyEventBriefing**, so that the path exists in a
running application and can be tried by hand. It asks the entry-point agent for the state of the
events - what takes place in the next 30 days, free seats, balance, overdue invoices - and writes the sitting into `root`'s chat history, where it can be opened and
continued like any other conversation.

It is configured `enabled="false"`, because every run of it costs a real model call and this
application is started for a minute at a time. To see it work, either set `enabled="true"` and wait
for 18:00, or - the quicker way - open **Administration → Scheduler**, select `DailyEventBriefing`
and press "Start task". Then open **Albert**: the sitting is in the session list, titled
*Tagesbericht Veranstaltungen*, with the transcript of what the agent did.

A scheduled run has no window, so it cannot ask anything: `askUser` in it answers "no user is present
in this run" instead of waiting, and what its tools may do is bounded by the tool-access policy's
`<background-allowlist>` rather than by an approval prompt. How to configure one, and what such a run
has and lacks, is in the developer article `ai/script-and-scheduled-runs`.

## What a run knows about an event

`WEB-INF/autoconf/com.top_logic.ai.core.agent.AgentApplicationService.config.xml` states in
`<subject-types>` what each run about an event (`demo.events:Event`) is told about it: the fact
`Freie Plätze` (the event's `remainingCapacity`) and the rule "Nenne bei einer Veranstaltung immer
Datum und Raum." A run about an event reads `- Freie Plätze: 12` right after its line `- Subject:`,
and the rule stands in its system prompt in front of the environment block (developer article
`ai/environment`, section "Facts and instructions by subject type"). It holds for each run whose
subject is an event, whichever way the run starts:

- **A chat about an event:** in the classic UI, tab "Start chat" ("Chat starten"), select an event
  and press "Start chat". The tab "Albert" opens the new conversation about the event.
- **A script:** in the classic UI, **Administration → Development → Script console** ("Script
  Konsole"), run

  ```
  aiAgentChatAsync("TL_SingleAgent", "Wie viele Plätze sind noch frei?", all(`demo.events:Event`).firstElement())
  ```

  `aiAgentChat` takes the same arguments in a script outside the console; the console needs the
  asynchronous call (see the documentation of `aiAgentChat`).
- **The scheduled task:** `NextEventBriefing`, the second task of the scheduler file above, whose
  run is about the next event: in the React UI, open **Administration → System → Scheduler**
  ("Steuerprogramm"), select `NextEventBriefing` and press "Run now" ("Jetzt ausführen").

Each run shows the fact and the rule in the administration, in the React UI under **Administration →
AI → Activity → Runs** (*KI → Aktivität → Läufe*), in the classic UI under **Administration →
Monitor → AI agents → Runs** (*KI-Agenten → Läufe*): select the run and open the group *Environment*
(*Umgebung*) of its detail.

## Web research

Ask Albert to research a topic on the web ("Vergleiche die Wärmepumpen-Förderung in Deutschland,
Österreich und Dänemark"). It loads `tl-deep-research`, shows a plan, starts research workers that
search and read the web, and answers with one report whose statements link to the pages the
workers read (developer article `ai/deep-research`).

`WEB-INF/conf/research.config.xml`, on in `metaConf.txt`, supplies what that needs: Brave as search
engine, with the plain key in the environment variable `tl_brave_api_key`, and a
`<background-allowlist>` with `model.read`, `data.read` and `egress` - without it a spawned subagent
reaches no tool at all. The allowlist also bounds the scheduled task above. The security test bed
replaces the allowlist by its own, which keeps `egress` out on purpose.

## Search by meaning

Ask Albert "Gibt es eine Veranstaltung zur Kühlkette für Impfstoffe?". It calls `index.search` and
finds the English *Cold Chain Logistics Forum 2027* (from `WEB-INF/data/events-en.objects.xml`),
whose text shares no word with the question: the index compares meanings, not only words
(`tl-ai-index/README.md`).

`WEB-INF/conf/ai-index.config.xml`, on in `metaConf.txt`, indexes the names and descriptions of
events and sessions and gives Albert the tools. The meaning side runs `snowflake-arctic-embed-m-v2.0`
in the JVM, the embedder `onnx` that `tl-ai-index-onnx` ships and makes the default (environment variable
`tl_search_embedder`); put `model_int8.onnx` and `tokenizer.json` into `tmp/app-data/var/models/snowflake-arctic-embed-m-v2.0`
or into the directory named by the environment variable `tl_search_model_dir`. Without them the demo
starts all the same and the index searches words only; *Download embedding model* on the page
*Administration* > *System* > *Services* > *Search index* (`tl-search-view`) downloads them and restarts
the index.

## The MCP endpoint

Start the demo with the environment variable `tl_mcp_server_enabled=true` (or
`-Dtl_mcp_server_enabled=true`) and it serves the MCP endpoint `/mcp`; without it, `/mcp` answers 503.
claude.ai and Claude Code sign in with OAuth against the demo's own accounts, a script with a personal
access token (*Einstellungen - Verbundene Anwendungen - Neues Token* in the user menu):

```bash
claude mcp add -t http tl-ai-demo http://localhost:8080/tl-ai-demo/mcp
```

`WEB-INF/autoconf/com.top_logic.ai.mcp.server.MCPServerService.config.xml` configures the
authentications, the instructions and the published tools: the model outline and search, the model
browser, `query`, the TL-Script function reference and `change_data`. `WEB-INF/conf/tl-ai-demo.conf.config.xml`
grants every account reading, changing data and TL-Script (`<all-users>`): every account that signs in
reads and changes data over MCP within its own access rights and within the tool groups the person chose
for the client - on the consent page or when creating the token (developer article
`ai/security/mcp-endpoint`). The `<background-allowlist>` there admits only reading; it bounds the
unattended runs the demo starts itself, not an MCP call.

## Sign-in of each person at an MCP server

The demo can also be the MCP client of its own endpoint `/mcp`, as an MCP server that runs in the
context of the person (developer article `ai/mcp-sign-in`). The agents *Veranstaltungen über MCP
(Token)* and *Veranstaltungen über MCP (OAuth)* reach the data only through this server, and each
person signs in with their own account. So the same question gets different answers: `root` counts
the four invoices of the demo data, an account outside the group `accounting` sees none.

1. The sign-in with a token is switched on in `metaConf.txt` (`mcp-sign-in-demo.xml` and
   `mcp-sign-in-demo.config.xml`). Start with `tl_mcp_server_enabled=true`, with `tl_host=http://localhost:<port>` when the port is not 8080,
   and with a key in `tl_secret_store_key` (`openssl rand -base64 32`, the same value at every start):
   it encrypts the stored sign-ins.
2. **Token.** Log in as `root`. In *Einstellungen › Verbundene Anwendungen*, *Neues Token* creates a
   token with the preselected groups *Modell lesen* and *Daten lesen*. *Dienst anmelden*, service
   *Veranstaltungen (Token)*, takes it. The chat asks for the same sign-in when the agent first needs
   the server: start a chat with *Veranstaltungen über MCP (Token)* and ask "Wie viele Rechnungen gibt
   es?".
3. **OAuth.** Uncomment the line `mcp-sign-in-oauth-demo.config.xml` in `metaConf.txt` and start
   again. The configuration names only the address and the scope: the application asks the server
   for its authorization server and registers itself there at the first sign-in. *Dienst anmelden*,
   service *Veranstaltungen (OAuth)*, opens the consent page of the demo in a new window; *Erlauben*
   closes it again. The list then shows two new rows: the sign-in at the MCP server, and the grant of
   the demo's authorization server to the client the application registered. *Widerrufen* of the
   sign-in leaves the grant: the application does not revoke at the service.
4. **A second person.** As `root`, create an account in *Administration › Zugriffskontrolle ›
   Personen › Neue Person* with *Login erlauben* and no group. Log in as it, sign in with a token of
   its own and ask the same question: no invoices.

*Administration › Zugriffskontrolle › Dienst-Anmeldungen* lists the sign-ins of all persons and removes one; it shows no
token.

## Questions of an MCP server during a call

The agent *Rückfragen eines Dienstes* uses a small MCP server inside of the demo (`QuestionsMcpServlet`,
path `/mcp-questions`) that stands for a foreign service and asks the person itself during a call
(elicitation, developer article `ai/protocols`). It is switched on in `metaConf.txt`
(`mcp-questions-demo.config.xml`) and needs `tl_host=http://localhost:<port>` when the port is not 8080.
Start a chat with the agent; each of these first asks for the approval of the call:

- "Buche einen Raum": buttons for the rooms.
- "Melde einen Gast an": a form with all kinds of fields.
- "Storniere meine Buchung": a request for consent, then a second question for the reason.
- "Bezahle den offenen Betrag": the address of a page, opened in a new window.

## Layout of the module

| Path | Contents |
|--|--|
| `WEB-INF/views/` | The React view layer: `app.view.xml` plus the overlay `tl-chat/albert.view.xml` of the shipped chat page and the domain pages under `tl-ai-demo/events/`, `tl-ai-demo/venues/`, `tl-ai-demo/invoices/` and `tl-ai-demo/issues/` |
| `WEB-INF/layouts/` | The classic LayoutServlet UI |
| `WEB-INF/model/` | The demo model `demo.events` (labels in `WEB-INF/conf/resources/model.demo.events.messages_*.properties`), the issues `demo.issues` and the security testbed's `pm` |
| `WEB-INF/data/` | The demo data loaded on the first start (`events.objects.xml`, and one English event in `events-en.objects.xml`, two issues in `issues.objects.xml`) |
| `WEB-INF/conf/` | Application configuration, including the `ClientResources` declaration that loads the chat bundle |
| `WEB-INF/autoconf/` | Service overlays: the agent definitions, the LLM providers, the agent runtime (default model) and application knowledge (application name), the MCP server - and the `Scheduler` with the disabled `AgentTask` above |
| `src/main/mailserver/` | A local mail server with sample mails, see [Mails](#mails) |
| `src/test/secdemo/harness/` | The script-console harness of the security test bed (see the developer article `ai/security/test-bed`); the test bed itself is `WEB-INF/conf/secdemo.config.xml` |
| `src/test/samples/` | Sample input for trying the demo by hand: an invoice scan for "Rechnungen → Neu" |
