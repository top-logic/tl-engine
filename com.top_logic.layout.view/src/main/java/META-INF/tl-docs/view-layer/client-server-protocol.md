---
description: Read before debugging why a React control does not update or does not react, or before writing a ReactControl whose state or commands go beyond putState and @ReactCommandHandler - the transport between browser and server (react-api/events SSE stream of SSEServlet, react-api/poll of PollServlet behind proxies, react-api/command and the other endpoints of ReactServlet), answering a command with a msgbuf reply or a failure (ReactCommandAnswer, the success / error fields, the answer promise of useTLCommand / useTLUpload), the SSEUpdateQueue of a window, StateEvent / PatchEvent and the other events of sse.proto, the Interaction and DeliveryScope that hold delivery back until a command is done, attach / detach / cleanupTree and which controls receive updates, the FIFO command channel of the client (command-channel.ts), the busy lock while a command runs (data-busy-delay, background commands, useGuardedCommand against double clicks), reconnects, stale UI and abandoned windows.
order: 105
---

# Client and server: how state and commands travel

A `ReactControl` lives on the server and holds the state its client component renders. The browser
never computes that state; it receives it, renders it and sends back the gestures of the user as
commands. This article describes the transport under `putState` and `@ReactCommandHandler` (see
[a new UIElement](doc:view-layer/new-ui-element) for writing a control): which requests exist, in
which order things happen, and what a control must observe so that its updates arrive.

All endpoints live below `react-api/` of the application (`web-fragment.xml` of
`com.top_logic.layout.react`) and address a **window** by its name: one browser tab (or a window
opened by the application) has one `SSEUpdateQueue`, kept in the `ReactWindowRegistry` of the HTTP
session.

## The page and its first state

The page of a window (rendered by `ViewServlet` for the view layer) writes the root control: a mount
point and a bootstrap script that calls `TLReact.mount(...)` with the component name and the full
state. Child controls are part of that state as child descriptors (`ChildControl` of `state.proto`:
`controlId`, `module`, `state`), which `TLChild` mounts on the client. Rendering a control -
into the page, or as a child of another control's state - **attaches** it and registers it with the
queue of its window under its ID; only a registered control can be addressed by a command.

Rendering the page starts a new page of the queue (`SSEUpdateQueue.beginPage()`): whatever was
queued or written for the previous page of the same window is dropped, since the rendered output
carries the full state.

## Updates: the event stream `react-api/events`

After mounting, the client opens an `EventSource` on `react-api/events?windowName=<name>`
(`SSEServlet`). The servlet never creates a window: a window the session does not know answers
`410 Gone`. On connecting, the queue sends the full state of every registered control, a first
heartbeat (so the client knows the stream arrives), and the events that were waiting for a
connection.

Every event is a msgbuf message of `sse.proto` (`com.top_logic.layout.react.protocol`), written as
JSON `[typeCode, {fields}]`. The events waiting when the queue writes - all an interaction produced -
go out as one message: one `data:` line holding the event, or the array of the events if there are
several, numbered by the SSE `id` of the last one. The client dispatches the events of a message in
one task, so that React renders what they change once.

| Event | Effect on the client |
|---|---|
| `StateEvent` | replaces the state of the control `controlId` |
| `PatchEvent` | replaces the top-level entries it names in the state of the control `controlId` - what `putState` produces |
| `ContentReplacement`, `ElementReplacement`, `PropertyUpdate`, `CssClassUpdate`, `FragmentInsertion`, `RangeReplacement`, `JSSnipplet`, `FunctionCall` | DOM updates of classic (non-React) controls in the same window, see below |
| `RouteChangeEvent`, `RouteResumeEvent` | updates the address bar, resumes a history move refused over unsaved changes |
| `PageNavigationEvent` | leaves the page: reload it, or load another address (login, logout) |
| `WindowOpenEvent`, `WindowCloseEvent`, `WindowFocusEvent` | manage windows the application opened, through the window that opened them. Asked to focus a window the user has closed without the server knowing yet, the opener opens it again and tells the server with the command `windowReopened`, so that the content is built anew |
| `DownloadEvent` | fetches a file a command prepared (`react-api/download`) |
| `OpenUrlEvent` | opens an address a command computed, in a window of its own or by leaving the page (`SSEUpdateQueue.openUrl`); a window the browser refuses is reported back with the command `openUrlRefused` and offered as a link (`SSEUpdateQueue.offerRefusedUrl`) |
| `CopyTextEvent` | copies a text a command computed to the clipboard (`SSEUpdateQueue.copyText`); the client reports the outcome with the command `copyTextOutcome` (a success only if it is to be confirmed), and the server confirms a success with a notice and offers a text the browser refused to copy in a dialog with a copy button (`SSEUpdateQueue.handleCopyOutcome`) |
| `PickEvent` | starts picking an element (UI inspector) |
| `I18NCacheInvalidation` | drops the client's cache of translations |

The queue sends a heartbeat every 15 seconds. After a connection error the `EventSource`
reconnects by itself, and a reconnect sends the full state again; a stream that stays silent for 45
seconds makes the client poll instead (see [below](#when-the-stream-does-not-arrive-react-apipoll)).

**What a control sends.** `putState(key, value)` of a control that has been rendered and is attached
sends a `PatchEvent`; before the first rendering it only fills the initial state.
`beginUpdate()` / `commitUpdate(token)` collect several `putState` calls into one patch. The queue
merges a patch into one of the same control that is still waiting, so a control receives one patch
per interaction, however often it changed; a `StateEvent` of the control ends the merging. A value
that describes a change rather than a state is sent with `sendTransientState(key, value)`, whose
patch is never merged.

**Changes from another thread.** A control showing what a process on another thread does - an agent
run streaming its answer, a long import reporting progress - gets each change from that thread with
`sendTransientStateAsync(key, value)`. It needs no request of the window: the patch is enqueued
separately (`SSEUpdateQueue.enqueueSeparately`, thread-safe) and, outside an interaction, written at
once. It is sent only while the control is rendered and attached, and answers whether it was; a
producer keeps what it could not send, or gives it up, and the next full state of the control must
contain it. The value is serialized on the calling thread, so it holds plain data (maps, lists,
strings, numbers, msgbuf messages), no model objects. The client must not read such values through
`useTLState`: the patches a message brings are merged into the state before the component renders,
so of two values under one key the component sees the last. It reads them from the patches of its
control as they arrive, with `subscribe(controlId, listener)` / `unsubscribe` of `tl-react-bridge`
(the listener gets every `StateEvent` and `PatchEvent` of the control, in order), subscribed in a
layout effect so that no patch after the mounting render is missed. A change carrying a sequence
number lets the client tell a gap - a value it missed while the control was not displayed - and
wait for the full state, which the queue sends after a reconnect and the poll fallback after missed
events.
`putStateIfChanged(key, value)` sends nothing where the state already holds an equal value: for a
value only the server sets (whether a control is hidden, the message a field shows), so that a
control recomputing its whole display does not make the client render it again for nothing - not
for a value the client changes itself, such as the value of an input.
`updateStateSilently(...)` records a change without an event, for a value the client sent itself
(echoing a typed value back would overwrite newer keystrokes); when the same handler runs from a
script replay, the framework resends the state after the command. It does the same for a command of the
client where the state of the control was written into the update of another control before the silent
change: the client has replaced what it showed by that older state then.

**A child written into the update of its parent.** The descriptor of a child in the state of its parent
carries the full state of the child, which the client applies in place of what it holds. The updates a
control sends while such a descriptor is being written - displaying one child makes it contribute commands
to the toolbar written a moment before - therefore reach the client after the update being written
(`SSEUpdateQueue.enqueuePatch`).

**A value replaced before it is sent never reaches the client.** An interaction may compute a value before
it finds out that the user must not see it, e.g. the count shown by a badge. At the end of the interaction,
every waiting update that holds a value replaced since - of its own control, or of a control whose descriptor
it contains - is written anew with the current values (`SSEUpdateQueue.refresh`). A control therefore only
puts the current value into its state, and need not mind the order. Writing runs code of the
application, so the queue is not locked meanwhile: another thread sending to the window does not wait. A
control whose state is written this way after it sent a change with `sendTransientState(...)` sends the state
without that change, since the state contains it; a list the control modifies in place without putting it
again is not noticed. What is sent outside an interaction is written at once.

## Commands: `react-api/command`

A command is a `POST` of JSON `{controlId, command, windowName, arguments}` to
`react-api/command` (`ReactServlet`). The servlet resolves the window and its sub-session (the
acting user belongs to the window), looks up the control in the window's queue and calls its
`@ReactCommandHandler` method by the command name. It then forwards side effects - messages of the
`InfoService`, repaints of classic controls whose model the command changed - and answers
`{"success": true}`; a failing command is shown in the snackbar of the window (`CommandErrors`)
instead of failing the request.

**One command at a time, in order.** On the client, every command goes through one FIFO chain
(`command-channel.ts`): a command is sent only after the answer to the previous one has arrived. A
field holding a debounced value registers a pending flush, and every action command flushes those
values first, so the action always sees the complete input (pressing Enter in a login dialog right
after typing the password). A background command (see below), e.g. the rows a table reports to show,
does not finish the edit of a number input with a `debounce`: such an input only reports the number
typed so far before it. On the server, every command runs in an `Interaction`
(`ReactWindowRegistry.beginInteraction()`), which holds the session's request lock, so a second
request waits until the control trees are consistent again.

**The page is locked while the user waits.** The channel counts the commands the user waits for,
from the moment one is enqueued until its answer has arrived. Once such commands have been
outstanding without a break for longer than the delay the page names in the attribute
`data-busy-delay` of its `<body>` (milliseconds, `busy.ts`; `ViewServlet` writes it from the
setting `busy-delay` of `ViewConfig`, `500ms` by default, `0` locks at once), the busy overlay (`busy-overlay.tsx`)
locks the page: a transparent layer above every surface shows the part `Spinner` at its centre
and the `progress` cursor, drops the presses and keystrokes of the page, and the `<body>` is marked
`aria-busy`. The lock is lifted as soon as no such command is outstanding; a command answered within
the delay shows nothing. A page without the attribute - React controls embedded in a classic page,
which has a wait pane of its own - is never locked. A command the user does not wait for is sent
with the option `background` (`CommandOptions`, `BACKGROUND_COMMAND`): a query the user keeps
typing beside (the suggestions of a text field, the objects of a mention), a report of what the
client did on its own (the scroll position of a table, a size the user dragged, the display class),
a load that shows a loading state of its own (the options of a drop-down). It travels the FIFO chain like any other command but never
starts the delay; a command the user waits for that is enqueued behind it counts from the moment it
is enqueued.

**A second press is ignored while the first is processed.** A button and a menu entry send their
command through `useGuardedCommand`, which ignores every call while a command it sent still awaits
its answer, before the delay has passed as well. A control with an action of its own that must not
run twice sends it the same way. A command offered at several places - a `<command-ref>`, a context
menu beside the toolbar - is one command: button and menu entry carry the same `commandId`
(`CommandIds`), and while the command is processed, its activation at any of these places is ignored.
This holds for the page; another browser window or another user is not affected.

**The answer comes before the events.** An interaction opens a `DeliveryScope`: events enqueued
within it are only queued, and delivered when the outermost interaction closes. Before delivery,
`SSEUpdateQueue.settle()` drops `StateEvent`s and `PatchEvent`s addressed to controls the
interaction stopped displaying - a control patched by one listener of a channel while a container
listening later on the same channel replaces it. Nothing is lost by that: a control that becomes
displayed again is serialized with its full state. Events enqueued outside an interaction (a
reconnect, background activity) are written at once.

**A command for a control that is gone.** The error answers of `ReactServlet` carry a
machine-readable `errorCode` the command channel dispatches on:

- `control-gone` (`ReactServlet.ERROR_CODE_CONTROL_GONE`): `404`, the addressed control is not
  displayed in a window that still has its controls - it left the display before the command
  arrived, or while the window caught up with the model before the command ran. The same answer is
  given to the state request of such a control and to an upload whose control left the display.
  The page is still valid, so the client does not reload it; it logs the command as failed.
- `stale-ui` (`ReactServlet.ERROR_CODE_STALE_UI`): the server no longer knows the page - no
  session, a window the session does not know, or a window without any control (the session was
  replaced by a login or logout underneath the open page). The client reloads the page.

A `valueChanged` of a field whose control left the display is answered with success instead (the
edit was abandoned, e.g. the dialog was cancelled). A command sent with the option `ignoreStaleUi`
(`CommandOptions`) drops both answers silently and resolves with `undefined`: a report a control
sends on its own about its own state (`BACKGROUND_REPORT` - the rows a table shows, the sizes of the
panes of a split panel) means nothing once the control is gone.

## Answering a command

The outcome of a command normally reaches the client as state: the handler changes the state of
its control, and the component renders it. A caller that must know the outcome of its very
command before it goes on - the identifier of an object the command created, the reason it
refused to act, how much it changed - reads it from the answer instead. A `@ReactCommandHandler`
returns `void` or such a reply: a msgbuf message, declared in a `.proto` file next to the control
(see [the msgbuf article](doc:engine/msgbuf)), so that the shape of the answer is in the handler's
signature. `ReactServlet` writes the properties of the reply into the JSON answer of the command,
next to `success` (`ReactCommandAnswer`):

```proto
/** Reply to the command creating an item. */
message CreatedReply {
	/** The identifier of the created item. Must match FIELD_ID in MyWidget.tsx. */
	string id;
}
```

```java
@ReactCommandHandler(CMD_CREATE)
CreatedReply handleCreate(Map<String, Object> arguments) {
	Item item = createItem((String) arguments.get(ARG_NAME));
	return CreatedReply.create().setId(item.getId());
}
```

The command is answered with `{"success": true, "id": "…"}`. The function `useTLCommand()` returns
(as well as `useChildCommand()`) gives a promise that resolves with this answer as
`CommandResponse`, a type `tl-react-bridge` exports:

```tsx
/** Name of the reply field with the identifier of the created item. Must match CreatedReply.id. */
const FIELD_ID = 'id';

const sendCommand = useTLCommand();
const answer = await sendCommand(CMD_CREATE, { [ARG_NAME]: name });
const id = answer?.[FIELD_ID] as string | undefined;
```

- A handler returning `null` replies nothing: the answer is `{"success": true}`. A property
  declared `@Nullable` that is not set is left out of the answer.
- The reply is written without the type tag of a message type hierarchy: its properties are the
  fields of the answer.
- `success`, `error` and `errorCode` belong to the answer itself; a reply type with a property of
  one of these names is refused when the control class is resolved.
- A handler fails by throwing: a `TopLogicException` for a failure the user can act on (a refusal
  included, see `CommandErrors.notExecutable(ExecutableState)`), any other `RuntimeException` for
  an internal problem. `ReactServlet` shows the failure in the window and logs it
  (`CommandErrors`), and answers `{"success": false, "error": "…"}` with the message the window
  shows - no error status, no reply. A request the server cannot process at all (unknown control,
  refused upload) is answered with an error status, possibly an `errorCode`, and the promise
  resolves with `undefined`.
- An upload answers the same way: `UploadHandler.handleUpload` returns its reply or `null`, and the
  promise of `useTLUpload()` (and of `upload` from `useUpload()`) resolves with the answer - e.g.
  the identifiers of the received files.
- The script recorder ignores the reply; a headless caller finds it as `reply` in the answer of
  `/act` of the agent access (`tl-layout-view-agent`) and in Java as the return value of
  `ScriptingSession.act`, which throws the failure of the command.

## The other endpoints of `ReactServlet`

| Request | Purpose |
|---|---|
| `POST react-api/state?controlId=…&windowName=…` | the current full state of one control as JSON |
| `POST react-api/upload` | multipart upload to a control implementing `UploadHandler`, answered like a command (including its [reply](#answering-a-command)); a file over its `maxUploadSize()` or refused by a content checker is answered with an error and a message in the window |
| `GET react-api/data?controlId=…` | binary data served by a control implementing `DataProvider` (images, audio) - the window-bound way to deliver user-dependent content; `DataProvider.isAttachment` has the browser save an item instead of displaying it, e.g. an HTML page a user uploaded |
| `GET react-api/download?key=…` | a file a command handed out with `SSEUpdateQueue.deliverDownload(BinaryData)`; served once |
| `GET react-api/tooltip`, `GET react-api/i18n` | lazy tooltips, translations of the window's locale |

## When the stream does not arrive: `react-api/poll`

A proxy that inspects content may hold a `text/event-stream` response back, forward it in large
blocks, or refuse it. The queue therefore keeps what it wrote (up to `MAX_RETAINED_CHARS`) until the
client has read it, and the client switches to polling (`PollServlet`) when the stream brings
nothing within three seconds, is refused, or falls behind: every command answer carries the number
of the last event written (header `X-TL-Last-Event`), and a stream that has not delivered it shortly
after makes the client poll. A tab that had to poll keeps polling, also after a reload.

`GET react-api/poll?after=<n>` answers the events after number `n`, waiting up to
`POLL_HOLD_MILLIS` for one. The first poll sends the session cookie and asks for the full state
(`full=true`); later polls carry the window's token instead of the cookie, so that polling does not
keep the session alive. `401` and `410` mean the session or window is gone (the client reloads),
`409` that events were dropped before they were read (the client asks for the full state again).

## Attached, detached, disposed

Whether a control's update reaches the client is decided by its lifecycle, not by the caller:

- **Attached** - rendered and displayed. Registered with the queue, addressable by commands, its
  `putState` sends patches. Attaching is implicit: rendering a control attaches it, and the attach
  listeners (`addAttachListener`) are the place to register model listeners.
- **Detached** - in memory, not displayed: the inactive child of a tab bar, a deck, a sidebar.
  Detaching is explicit: the container that stops displaying a child detaches it (`detach()`, which
  propagates to its children). A detached control records `putState` without an event and is
  serialized with its full state when it is displayed again.
- **Disposed** - `cleanupTree()`: detached for good, never registered again. A handler that still
  holds the control within the running interaction may call `putState`; it is dropped, not an
  error.

A control that fails while it is detached or disposed - in `onDetach()`, `onCleanup()`, a listener or
a cleanup action - keeps neither its own remaining steps nor the rest of the tree from being done, and
is not disposed a second time. The first failure is thrown when the whole tree is done, with the
others as suppressed exceptions. A container that replaces its content outside of its own disposal
wraps the replacement in `TeardownScope.run(…)`, so that all of the old content is disposed and the
new content is displayed before a failure is thrown.

A control that renders controls it does not own - a slot placeholder showing the controls of a
`<slot-content>` - declares the state property with `borrowedState(name)`, so that its disposal does
not dispose them.

## Windows that go away

Closing a tab reports `windowClosed` (with `unload=true` on `beforeunload`, which fires for a reload
as well): the window keeps its state for a grace period, so that a reload finds it. A client that
vanishes without a report - a killed tab, a lost network - is noticed by the heartbeat, and the
registry tears the window down once its client has been gone for
`ReactWindowRegistry.DISCONNECT_GRACE_MILLIS`. A request of a session restarts its inactivity
timeout (`SessionActivityFilter`); a poll by token does not.

A client that closes its connection is no error. The servlet container reports the lost connection to
the listeners of the asynchronous request and renders the application's error page - which logs an
error - unless one of them completes the request. `AsyncRequestListener` does so for the event stream
and for a poll: a lost connection (an `IOException`) leaves no error in the log, any other failure of
the request is logged as one. A servlet of this module that starts an asynchronous request registers
this listener.

`ReactWindowRegistry.windowClosed` runs the close callback, disposes the tree, shuts the queue down
and releases the model scope and the sub-session. A step that fails is logged and does not keep the
following ones from being done. This happens in the sub-session of the window; without one, in the
context of the caller, or in a system context if the thread has none, as the heartbeat.

The end of the session - timeout, logout, termination by an administrator - releases all its windows
(`ReactWindowRegistry.valueUnbound`). Each tree is disposed in the sub-session of its window, or in a
system context if the session no longer has it, so a control may read the model in `onDetach()` and
`onCleanup()`. If a request still works on the trees after
`ReactWindowRegistry.SESSION_END_WAIT_MILLIS`, that request releases the windows when its interaction
closes. A control that fails is logged and does not keep the other windows from being released. The
browsers are told to reload, also when the session is ended by a command: the shutdown of a queue
delivers what the interaction still holds back.

## Classic controls in the same window

`ReactServlet` runs a command inside the window's classic layout engine as well, when the window has
one (`SubsessionWindow`). A classic control whose model the command changed is repainted, and the
repaint reaches the browser as one of the DOM events above, on the same stream - no separate AJAX
round trip.

## Pitfalls

- **Two tabs, one window name** share one queue: the second event stream replaces the first, and
  the first tab stops receiving updates although its commands still arrive (logged as "SSE
  connection REPLACED").
- **State changed outside an interaction is written at once.** A background thread that changes a
  displayed control enters an interaction (`beginInteraction()` or `tryBeginInteraction(timeout)`)
  so that its updates are consistent with the display.
- **A control the client never received cannot be addressed.** IDs are known to the client only
  through serialization; a control created but not put into any rendered state is not registered.
- **Do not dispose a subtree from inside the notification of a channel its controls listen to.**
  `ViewChannel.set()` notifies a snapshot of its listeners. A control that rebuilds its children in
  a value listener and calls `cleanupTree()` on the old subtree at once lets the disposed children
  still run their listeners on a torn-down control (no update queue, no model scope). Collect the
  old subtree and dispose it after `set()` has returned.
- **The acting user belongs to the window, not to the HTTP session.** One session can hold windows
  of different users, so `TLSessionContext.getOriginalUser()` is not "the user of a request".
  Deliver user-dependent content through a window-bound route - `react-api/data` with a
  `DataProvider`, or a `ContentHandler` of the window - never through a default sub-session of the
  session.
